package com.movieboxbd.admin

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File

/**
 * 💬 অ্যাডমিনের ইনবক্স (v6.0) — Messenger-স্টাইল নেটিভ চ্যাট:
 *  • ইউজারের মেসেজ সাথে সাথে এসে বসে (৪ সেকেন্ড পোলিং) + পড়া-মার্ক অটো
 *  • উত্তর: টেক্সট + 📷 ছবি/স্ক্রিনশট + 🎤 ভয়েস — ইউজারের অ্যাপে নোটিফিকেশন যায়
 *  • ওয়েব প্যানেলের চ্যাটের সাথে একই সার্ভার — দুই জায়গা থেকেই একই ইনবক্স
 */
class ChatActivity : AppCompatActivity() {

    private lateinit var list: RecyclerView
    private lateinit var input: EditText
    private lateinit var btnSend: ImageButton
    private lateinit var btnPick: ImageButton
    private lateinit var btnVoice: ImageButton
    private lateinit var peerName: TextView

    private val msgs = ArrayList<AdminApi.Msg>()
    private lateinit var adapter: MsgAdapter
    private var name = ""
    private var lastTs = 0L

    private val ui = Handler(Looper.getMainLooper())
    private val poll = object : Runnable {
        override fun run() {
            fetch()
            ui.postDelayed(this, 4000L)
        }
    }

    /* 🎤 হোল্ড-টু-রেকর্ড (WhatsApp-স্টাইল) + ▶ প্লে-ব্যাক */
    private var recorder: MediaRecorder? = null
    private var voiceFile: File? = null
    private var recActive = false
    private var recCancelFlag = false
    private var recStartMs = 0L
    private var player: MediaPlayer? = null
    private var playingMid = ""
    private val recUi = Handler(Looper.getMainLooper())
    private var recTimer: TextView? = null
    private var recHint: TextView? = null
    private var recBar: View? = null
    private val recTick = object : Runnable {
        override fun run() {
            val s = ((System.currentTimeMillis() - recStartMs) / 1000).toInt()
            recTimer?.text = (s / 60).toString() + ":" + String.format("%02d", s % 60)
            recUi.postDelayed(this, 250L)
        }
    }

    companion object {
        fun intent(ctx: Context, chatName: String): Intent =
            Intent(ctx, ChatActivity::class.java).putExtra("name", chatName)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_inbox)
        name = intent?.getStringExtra("name").orEmpty()
        peerName = findViewById(R.id.inboxName)
        peerName.text = name

        list = findViewById(R.id.inboxList)
        input = findViewById(R.id.inboxInput)
        btnSend = findViewById(R.id.btnInboxSend)
        btnPick = findViewById(R.id.btnInboxPick)
        btnVoice = findViewById(R.id.btnInboxVoice)
        recBar = findViewById(R.id.recBar)
        recTimer = findViewById(R.id.recTimer)
        recHint = findViewById(R.id.recHint)

        adapter = MsgAdapter()
        val lm = LinearLayoutManager(this)
        lm.stackFromEnd = true
        list.layoutManager = lm
        list.adapter = adapter

        findViewById<ImageButton>(R.id.btnInboxBack).setOnClickListener { finish() }
        /* 🔄 হাতে রিলোড — অটো-পোলিং ছাড়াও সাথে সাথে টাটকা মেসেজ */
        findViewById<ImageButton>(R.id.btnInboxReload).setOnClickListener {
            fetch(full = true)
            toast("চ্যাট রিফ্রেশ হয়েছে 🔄")
        }
        findViewById<TextView>(R.id.recCancel)?.setOnClickListener {
            recCancelFlag = true
            endHold()
        }
        btnSend.setOnClickListener { sendText() }
        btnPick.setOnClickListener { pickImage() }

        /* 🎤 চেপে ধরলে রেকর্ড + টাইমার, ছাড়লেই সেন্ড, বাঁয়ে টানলে বাতিল (WhatsApp-স্টাইল) */
        btnVoice.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    if (!recActive) beginHold()
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (recActive) {
                        val cancelNow = ev.x < -90f
                        if (cancelNow != recCancelFlag) {
                            recCancelFlag = cancelNow
                            recHint?.text = if (cancelNow) "↩ ছাড়লে বাতিল হবে"
                            else "◀ বাঁ দিকে টানলে বাতিল · ছেড়ে দিলেই পাঠাবে"
                        }
                    }
                    true
                }
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_CANCEL -> {
                    if (recActive) endHold()
                    true
                }
                else -> false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        fetch(full = true)
        ui.postDelayed(poll, 4000L)
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(poll)
    }

    override fun onDestroy() {
        super.onDestroy()
        recUi.removeCallbacks(recTick)
        try { recorder?.release() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
    }

    /* ── মেসেজ টানা — টানলেই ইউজারের মেসেজ 'পড়া-মার্ক' হয় (আনরিড ব্যাজ নামবে) ── */
    private fun fetch(full: Boolean = false) {
        /* 🛠 ফিক্স: lastTs মিলিসেকেন্ডে, সার্ভার after সেকেন্ডে চেনে — /1000 করতে হবে */
        val after = if (full) 0L else lastTs / 1000
        Thread {
            val fresh = AdminApi.messages(name, after)
            runOnUiThread {
                if (fresh.isEmpty()) return@runOnUiThread
                if (full) {
                    msgs.clear()
                    lastTs = 0
                }
                msgs.addAll(fresh)
                for (m in fresh) if (m.ts > lastTs) lastTs = m.ts
                adapter.notifyDataSetChanged()
                list.scrollToPosition((msgs.size - 1).coerceAtLeast(0))
            }
        }.start()
    }

    private fun sendText() {
        val text = input.text?.toString()?.trim().orEmpty()
        if (text.isBlank()) return
        input.setText("")
        msgs.add(AdminApi.Msg("a", "text", text, "", System.currentTimeMillis()))
        adapter.notifyDataSetChanged()
        list.scrollToPosition(msgs.size - 1)
        Thread {
            val ok = AdminApi.send(name, text)
            runOnUiThread { if (!ok) toast("পাঠানো যায়নি — আবার চেষ্টা করুন") }
            fetch()
        }.start()
    }

    private fun pickImage() {
        val i = Intent(Intent.ACTION_GET_CONTENT)
        i.type = "image/*"
        i.addCategory(Intent.CATEGORY_OPENABLE)
        try {
            startActivityForResult(Intent.createChooser(i, "ছবি/স্ক্রিনশট বাছাই করুন"), 3301)
        } catch (_: Exception) {
            toast("ছবি-বাছাই খোলা যায়নি")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 3301 && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            sendImage(uri)
        }
    }

    private fun sendImage(uri: Uri) {
        Toast.makeText(this, "ছবি পাঠানো হচ্ছে…", Toast.LENGTH_SHORT).show()
        Thread {
            var f: File? = null
            try {
                f = File(cacheDir, "adm_img_" + System.currentTimeMillis() + ".jpg")
                contentResolver.openInputStream(uri)?.use { inp ->
                    f.outputStream().use { inp.copyTo(it, 8192) }
                }
                if (f.length() > 8 * 1024 * 1024) {
                    runOnUiThread { toast("ছবিটা অনেক বড় (সর্বোচ্চ ৮MB)") }
                    f.delete()
                    return@Thread
                }
                val ok = AdminApi.send(name, "", image = f)
                runOnUiThread { if (!ok) toast("ছবি পাঠানো যায়নি") }
            } catch (_: Exception) {
                runOnUiThread { toast("ছবি পাঠানো যায়নি") }
            } finally {
                f?.delete()
            }
            fetch()
        }.start()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    /* ══════════ 🎤 হোল্ড-টু-রেকর্ড ══════════ */

    private fun beginHold() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 202)
            toast("অনুমতি দিলে মাইক চেপে ধরে কথা বলবে 🎤")
            return
        }
        recStartMs = System.currentTimeMillis()
        if (!startRecorder()) return
        recActive = true
        recCancelFlag = false
        recBar?.visibility = View.VISIBLE
        recTimer?.text = "0:00"
        recHint?.text = "◀ বাঁ দিকে টানলে বাতিল · ছেড়ে দিলেই পাঠাবে"
        btnVoice.setImageResource(R.drawable.ic_close)
        recUi.removeCallbacks(recTick)
        recUi.postDelayed(recTick, 250L)
    }

    private fun endHold() {
        if (!recActive) return
        recActive = false
        val dur = System.currentTimeMillis() - recStartMs
        recUi.removeCallbacks(recTick)
        recBar?.visibility = View.GONE
        btnVoice.setImageResource(R.drawable.ic_mic)
        val f = stopRecorder()
        if (recCancelFlag) {
            f?.delete()
            toast("ভয়েস বাতিল হয়েছে")
            return
        }
        if (f == null || f.length() < 1200 || dur < 800) {
            f?.delete()
            toast("মাইক চেপে ধরে কথা বলো 🎤 — ছেড়ে দিলেই পাঠাবে")
            return
        }
        Toast.makeText(this, "ভয়েস পাঠানো হচ্ছে…", Toast.LENGTH_SHORT).show()
        sendVoiceFile(f)
    }

    private fun startRecorder(): Boolean {
        return try {
            voiceFile = File(cacheDir, "adm_voice_" + System.currentTimeMillis() + ".m4a")
            recorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this)
            else @Suppress("DEPRECATION") MediaRecorder()
            recorder?.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96000)
                setAudioSamplingRate(44100)
                setOutputFile(voiceFile?.absolutePath)
                prepare()
                start()
            }
            true
        } catch (_: Exception) {
            try { recorder?.release() } catch (_: Exception) {}
            recorder = null
            recActive = false
            toast("রেকর্ডিং শুরু করা যায়নি")
            false
        }
    }

    private fun stopRecorder(): File? {
        try { recorder?.stop() } catch (_: Exception) {}
        try { recorder?.release() } catch (_: Exception) {}
        recorder = null
        val f = voiceFile
        voiceFile = null
        return f
    }

    private fun sendVoiceFile(f: File) {
        Thread {
            val ok = AdminApi.send(name, "", voice = f)
            runOnUiThread { if (!ok) toast("ভয়েস পাঠানো যায়নি") }
            f.delete()
            fetch()
        }.start()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 202 && grantResults.isNotEmpty() &&
            grantResults[0] != PackageManager.PERMISSION_GRANTED
        ) toast("মাইক্রোফোনের অনুমতি ছাড়া ভয়েস পাঠানো যাবে না")
    }

    private fun playVoice(mid: String) {
        try {
            if (playingMid == mid) {
                player?.stop()
                player?.release()
                player = null
                playingMid = ""
                adapter.notifyDataSetChanged()
                return
            }
            player?.release()
            player = MediaPlayer()
            player?.setDataSource(AdminApi.mediaUrl(mid))
            player?.prepareAsync()
            player?.setOnPreparedListener { mp ->
                mp.start()
                playingMid = mid
                adapter.notifyDataSetChanged()
            }
            player?.setOnCompletionListener {
                playingMid = ""
                adapter.notifyDataSetChanged()
            }
        } catch (_: Exception) {
            toast("ভয়েস বাজানো যায়নি")
        }
    }

    /* ══════════ মেসেজ-বাবল অ্যাডাপ্টার (ডানে ইউজার, বাঁয়ে আমার উত্তর — উল্টো) ══════════ */
    private inner class MsgAdapter : RecyclerView.Adapter<MsgAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val bubble: LinearLayout = v.findViewById(R.id.msgBubble)
            val img: ImageView = v.findViewById(R.id.msgImg)
            val voiceRow: LinearLayout = v.findViewById(R.id.voiceRow)
            val voicePlay: TextView = v.findViewById(R.id.btnVoicePlay)
            val text: TextView = v.findViewById(R.id.msgText)
            val time: TextView = v.findViewById(R.id.msgTime)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(android.view.LayoutInflater.from(parent.context)
                .inflate(R.layout.item_admin_msg, parent, false))

        override fun getItemCount() = msgs.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val m = msgs[pos]
            val mine = m.from == "a"
            /* ডানে আমার (অ্যাডমিন) উত্তর, বাঁয়ে ইউজারের মেসেজ */
            (h.itemView as? LinearLayout)?.gravity =
                if (mine) android.view.Gravity.END else android.view.Gravity.START
            h.bubble.setBackgroundResource(
                if (mine) R.drawable.bg_chat_bubble_me else R.drawable.bg_chat_bubble_admin
            )

            if (m.type == "img" && m.media.isNotBlank()) {
                h.img.visibility = View.VISIBLE
                /* 🖼 ছবি — ছোট নেটিভ লোডার (ডাউনলোড করে দেখায়) */
                SimpleImage.load(h.img, AdminApi.mediaUrl(m.media))
                h.img.setOnClickListener {
                    try {
                        startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(AdminApi.mediaUrl(m.media)))
                        )
                    } catch (_: Exception) {
                    }
                }
            } else h.img.visibility = View.GONE

            if (m.type == "voice" && m.media.isNotBlank()) {
                h.voiceRow.visibility = View.VISIBLE
                h.voicePlay.text = if (playingMid == m.media) "⏸" else "▶"
                h.voicePlay.setOnClickListener { playVoice(m.media) }
            } else h.voiceRow.visibility = View.GONE

            if (m.text.isNotBlank()) {
                h.text.visibility = View.VISIBLE
                h.text.setTextColor(if (mine) 0xFFFFFFFF.toInt() else 0xFFE9EEFF.toInt())
                h.text.text = m.text
                android.text.util.Linkify.addLinks(h.text, android.text.util.Linkify.WEB_URLS)
                h.text.setLinkTextColor(if (mine) 0xFFFFE08A.toInt() else 0xFF9BF6C8.toInt())
                h.text.linksClickable = true
                h.text.movementMethod = android.text.method.LinkMovementMethod.getInstance()
            } else h.text.visibility = View.GONE

            h.time.text = if (m.ts > 0)
                java.text.SimpleDateFormat("dd MMM HH:mm", java.util.Locale.US)
                    .format(java.util.Date(m.ts)) else ""
        }
    }

    /* 🖼 ছোট ব্যাকগ্রাউন্ড-ইমেজ লোডার (অ্যাডমিন মডিউলে বাহিরা লাইব্রেরি নেই) */
    object SimpleImage {
        fun load(view: ImageView, url: String) {
            Thread {
                var c: java.net.HttpURLConnection? = null
                try {
                    c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                    c.connectTimeout = 10000
                    c.readTimeout = 10000
                    c.instanceFollowRedirects = true
                    if (c.responseCode in 200..299) {
                        val bmp = android.graphics.BitmapFactory.decodeStream(c.inputStream)
                        view.post { if (bmp != null) view.setImageBitmap(bmp) }
                    }
                } catch (_: Exception) {
                } finally {
                    c?.disconnect()
                }
            }.start()
        }
    }
}
