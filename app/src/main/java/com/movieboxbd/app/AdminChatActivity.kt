package com.movieboxbd.app

import android.Manifest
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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File

/**
 * 💬 Admin Chat (v6.0.1) — একদম Messenger-এর মতো (মালিকের নির্দেশ):
 *
 *  • প্রথমবার খুললে নাম চাইবে ("আপনার নাম লিখুন") — নামটা সার্ভারেই চ্যাটের চাবি
 *  • ইউজার পাঠাতে পারবে: টেক্সট + 📷 ছবি + 🎤 ভয়েস + লিংক
 *  • 🎤 ভয়েস এখন WhatsApp/Telegram-স্টাইল: **মাইক চেপে ধরে রাখো** → উপরে টাইমার
 *    (0:01, 0:02…) চলতে থাকে → ছেড়ে দিলেই **অটো সেন্ড**; বাঁ দিকে টানলে বাতিল
 *  • অ্যাডমিন প্যানেল/APK থেকে উত্তর দিলে এখানে সাথে সাথে এসে বসবে (৪ সেকেন্ড পোলিং)
 *    + অ্যাপ না খোলা থাকলে নোটিফিকেশন (UploadCheckWorker)
 *  • অ্যাডমিনের মেসেজ দেখা মাত্রই "পড়া হয়েছে" মার্ক হয় — প্যানেলের আনরিড ব্যাজ নামে
 */
class AdminChatActivity : AppCompatActivity() {

    private lateinit var chatList: RecyclerView
    private lateinit var chatInput: EditText
    private lateinit var btnSend: ImageButton
    private lateinit var btnPick: ImageButton
    private lateinit var btnVoice: ImageButton
    private lateinit var chatUserName: TextView
    private lateinit var recBar: View
    private lateinit var recTimer: TextView
    private lateinit var recHint: TextView
    private val msgs = ArrayList<AdminChat.Msg>()
    private lateinit var adapter: MsgAdapter

    private var name = ""
    private var lastTs = 0L
    private val ui = Handler(Looper.getMainLooper())
    private var pollerRunning = false

    /* 🎤 হোল্ড-টু-রেকর্ড */
    private var recorder: MediaRecorder? = null
    private var voiceFile: File? = null
    private var recActive = false
    private var recCancelFlag = false
    private var recStartMs = 0L
    private val recUi = Handler(Looper.getMainLooper())
    private val recTick = object : Runnable {
        override fun run() {
            val s = ((System.currentTimeMillis() - recStartMs) / 1000).toInt()
            recTimer.text = (s / 60).toString() + ":" + String.format("%02d", s % 60)
            recUi.postDelayed(this, 250L)
        }
    }

    /* ▶ ভয়েস প্লে-ব্যাক */
    private var player: MediaPlayer? = null
    private var playingMid = ""

    private val poller = object : Runnable {
        override fun run() {
            fetchMessages()
            ui.postDelayed(this, 4000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_chat)

        chatList = findViewById(R.id.chatList)
        chatInput = findViewById(R.id.chatInput)
        btnSend = findViewById(R.id.btnSend)
        btnPick = findViewById(R.id.btnPick)
        btnVoice = findViewById(R.id.btnVoice)
        chatUserName = findViewById(R.id.chatUserName)
        recBar = findViewById(R.id.recBar)
        recTimer = findViewById(R.id.recTimer)
        recHint = findViewById(R.id.recHint)

        adapter = MsgAdapter()
        val lm = LinearLayoutManager(this)
        lm.stackFromEnd = true
        chatList.layoutManager = lm
        chatList.adapter = adapter

        findViewById<ImageButton>(R.id.btnChatBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.recCancel).setOnClickListener {
            recCancelFlag = true
            endHold()
        }
        btnSend.setOnClickListener { sendText() }
        btnPick.setOnClickListener { pickImage() }

        /* 🎤 WhatsApp/Telegram-স্টাইল: চেপে ধরলে রেকর্ড, ছাড়লেই সেন্ড, বাঁয়ে টানলে বাতিল */
        btnVoice.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    if (!recActive) beginHold()
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (recActive) {
                        val cancelNow = ev.x < -90f   /* বাঁ দিকে টানলে বাতিল-মোড */
                        if (cancelNow != recCancelFlag) {
                            recCancelFlag = cancelNow
                            recHint.text = if (cancelNow) "↩ ছাড়লে বাতিল হবে"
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

        name = AdminChat.savedName(this)
        if (name.isBlank()) askName() else start()
    }

    /* ── প্রথমবার: নাম চাওয়া (Messenger-স্টাইল শুরু) ── */
    private fun askName() {
        val box = LinearLayout(this)
        box.setPadding(48, 24, 48, 8)
        val input = EditText(this)
        input.hint = "যেমন: ইয়াসিন"
        input.inputType = android.text.InputType.TYPE_CLASS_TEXT or
            android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS
        box.addView(input)
        MaterialAlertDialogBuilder(this)
            .setTitle("আপনার নাম লিখুন")
            .setMessage("অ্যাডমিন আপনাকে এই নামেই চিনবে আর উত্তর দিলে এই নাম ধরে নোটিফিকেশন যাবে।")
            .setView(box)
            .setCancelable(false)
            .setPositiveButton("চ্যাট শুরু করো") { _, _ ->
                val n = input.text?.toString()?.trim().orEmpty()
                if (n.isBlank()) {
                    Toast.makeText(this, "নাম ছাড়া চ্যাট শুরু হবে না 😅", Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    name = n
                    AdminChat.saveName(this, name)
                    start()
                }
            }
            .setNegativeButton("বাতিল") { _, _ -> finish() }
            .show()
    }

    private fun start() {
        chatUserName.text = name
        fetchMessages(full = true)
        startPoller()
    }

    private fun startPoller() {
        if (pollerRunning) return
        pollerRunning = true
        ui.postDelayed(poller, 4000L)
    }

    private fun stopPoller() {
        pollerRunning = false
        ui.removeCallbacks(poller)
    }

    override fun onResume() {
        super.onResume()
        if (name.isNotBlank()) {
            fetchMessages(full = true)
            startPoller()
        }
    }

    override fun onPause() {
        super.onPause()
        stopPoller()
    }

    override fun onDestroy() {
        super.onDestroy()
        recUi.removeCallbacks(recTick)
        try { recorder?.release() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
    }

    /* ── সার্ভার থেকে নতুন মেসেজ টানা (থ্রেডে) — শেষে অ্যাডমিন-সিন মার্ক ── */
    private fun fetchMessages(full: Boolean = false) {
        val n = name
        /* 🛠 ফিক্স: lastTs মিলিসেকেন্ডে রাখা হয় (দেখানোর সময়ের জন্য), কিন্তু সার্ভার
           after সেকেন্ডে চেনে — /1000 না করলে প্রথম লোডের পর নতুন মেসেজ আর আসত না */
        val after = if (full) 0L else lastTs / 1000
        Thread {
            val fresh = AdminChat.messages(n, after)
            if (full && fresh.isNotEmpty()) AdminChat.markSeen(n)
            runOnUiThread {
                if (fresh.isEmpty()) return@runOnUiThread
                msgs.addAll(fresh)
                for (m in fresh) if (m.ts > lastTs) lastTs = m.ts
                adapter.notifyDataSetChanged()
                chatList.scrollToPosition((msgs.size - 1).coerceAtLeast(0))
                /* এই পেজ খোলা থাকলেই অ্যাডমিনের মেসেজ পড়া হয়ে গেল */
                Thread { AdminChat.markSeen(n) }.start()
            }
        }.start()
    }

    /* ── টেক্সট/লিংক পাঠানো ── */
    private fun sendText() {
        val text = chatInput.text?.toString()?.trim().orEmpty()
        if (text.isBlank()) return
        chatInput.setText("")
        /* সাথে সাথে নিজের মেসেজ বসিয়ে দিই — নেট ফেল হলেও চোখে দেখা যায় */
        val local = AdminChat.Msg("u", "text", text, "", System.currentTimeMillis())
        msgs.add(local)
        adapter.notifyDataSetChanged()
        chatList.scrollToPosition(msgs.size - 1)
        Thread {
            val ok = AdminChat.send(this, name, text)
            runOnUiThread {
                if (!ok) toast("পাঠানো যায়নি — সার্ভারের নতুন আপডেট (mbx_routes.py) বসিয়ে রিডিপ্লয় করেছো তো?")
            }
            fetchMessages()
        }.start()
    }

    /* ── 📷 ছবি বাছাই (গ্যালারি/ফাইল) ── */
    private fun pickImage() {
        val i = Intent(Intent.ACTION_GET_CONTENT)
        i.type = "image/*"
        i.addCategory(Intent.CATEGORY_OPENABLE)
        try {
            startActivityForResult(Intent.createChooser(i, "ছবি বাছাই করুন"), 2201)
        } catch (_: Exception) {
            Toast.makeText(this, "ছবি-বাছাই খোলা যায়নি", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 2201 && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            sendImage(uri)
        }
    }

    private fun sendImage(uri: Uri) {
        Toast.makeText(this, "ছবি পাঠানো হচ্ছে…", Toast.LENGTH_SHORT).show()
        Thread {
            var f: File? = null
            try {
                f = File(cacheDir, "img_" + System.currentTimeMillis() + ".jpg")
                contentResolver.openInputStream(uri)?.use { input ->
                    f.outputStream().use { input.copyTo(it, 8192) }
                }
                if (f.length() > 8 * 1024 * 1024) {
                    runOnUiThread { toast("ছবিটা অনেক বড় (সর্বোচ্চ ৮MB)") }
                    f.delete()
                    return@Thread
                }
                val ok = AdminChat.send(this, name, "", image = f)
                runOnUiThread {
                    if (!ok) toast("ছবি পাঠানো যায়নি — সার্ভারের নতুন আপডেট বসিয়েছো তো?")
                }
            } catch (_: Exception) {
                runOnUiThread { toast("ছবি পাঠানো যায়নি") }
            } finally {
                f?.delete()
            }
            fetchMessages()
        }.start()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    /* ══════════ 🎤 হোল্ড-টু-রেকর্ড (WhatsApp/Telegram স্টাইল) ══════════ */

    /** মাইক চাপা মাত্রই রেকর্ড শুরু + টাইমার */
    private fun beginHold() {
        if (Build.VERSION.SDK_INT >= 23 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 103)
            toast("অনুমতি দিলে মাইক চেপে ধরে কথা বলবে 🎤")
            return
        }
        recStartMs = System.currentTimeMillis()
        if (!startRecorder()) return
        recActive = true
        recCancelFlag = false
        recBar.visibility = View.VISIBLE
        recTimer.text = "0:00"
        recHint.text = "◀ বাঁ দিকে টানলে বাতিল · ছেড়ে দিলেই পাঠাবে"
        btnVoice.setImageResource(R.drawable.ic_close)
        btnVoice.setBackgroundResource(R.drawable.bg_adult_badge)
        recUi.removeCallbacks(recTick)
        recUi.postDelayed(recTick, 250L)
    }

    /** আঙুল তুললেই: বাতিল হলে মুছে ফেলা, না হলে অটো-সেন্ড */
    private fun endHold() {
        if (!recActive) return
        recActive = false
        val dur = System.currentTimeMillis() - recStartMs
        recUi.removeCallbacks(recTick)
        recBar.visibility = View.GONE
        btnVoice.setImageResource(R.drawable.ic_mic)
        btnVoice.setBackgroundResource(R.drawable.bg_send_btn)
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
            voiceFile = AdminChat.newVoiceFile(this)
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
            val ok = AdminChat.send(this, name, "", voice = f)
            runOnUiThread {
                if (!ok) toast("ভয়েস পাঠানো যায়নি — সার্ভারের নতুন আপডেট (mbx_routes.py) বসিয়ে রিডিপ্লয় করেছো তো?")
            }
            f.delete()
            fetchMessages()
        }.start()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 103 && grantResults.isNotEmpty() &&
            grantResults[0] != PackageManager.PERMISSION_GRANTED
        ) {
            toast("মাইক্রোফোনের অনুমতি ছাড়া ভয়েস পাঠানো যাবে না")
        }
    }

    /* ── ▶ ভয়েস বাজানো ── */
    private fun playVoice(mid: String) {
        try {
            if (playingMid == mid) {   /* একই ভয়েসে আবার চাপ = থামাও */
                player?.stop()
                player?.release()
                player = null
                playingMid = ""
                adapter.notifyDataSetChanged()
                return
            }
            player?.release()
            player = MediaPlayer()
            player?.setDataSource(AdminChat.mediaUrl(mid))
            player?.prepareAsync()
            player?.setOnPreparedListener { mp ->
                mp.start()
                playingMid = mid
                adapter.notifyDataSetChanged()
                toast("🔊 ভয়েস বাজছে")
            }
            player?.setOnCompletionListener {
                playingMid = ""
                adapter.notifyDataSetChanged()
            }
        } catch (_: Exception) {
            toast("ভয়েস বাজানো যায়নি")
        }
    }

    /* ══════════ মেসেজ-লিস্ট অ্যাডাপ্টার ══════════ */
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
            VH(layoutInflater.inflate(R.layout.item_chat_msg, parent, false))

        override fun getItemCount() = msgs.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val m = msgs[pos]
            val mine = m.from == "u"
            /* ডানে আমার মেসেজ, বাঁয়ে অ্যাডমিনের */
            (h.itemView as? LinearLayout)?.gravity =
                if (mine) android.view.Gravity.END else android.view.Gravity.START
            h.bubble.setBackgroundResource(
                if (mine) R.drawable.bg_chat_bubble_me else R.drawable.bg_chat_bubble_admin
            )

            /* ছবি */
            if (m.type == "img" && m.media.isNotBlank()) {
                h.img.visibility = View.VISIBLE
                ImageLoader.load(h.img, AdminChat.mediaUrl(m.media))
            } else h.img.visibility = View.GONE

            /* ভয়েস */
            if (m.type == "voice" && m.media.isNotBlank()) {
                h.voiceRow.visibility = View.VISIBLE
                h.voicePlay.text = if (playingMid == m.media) "⏸" else "▶"
                h.voicePlay.setOnClickListener { playVoice(m.media) }
            } else h.voiceRow.visibility = View.GONE

            /* টেক্সট (লিংক ক্লিকেবল) */
            if (m.text.isNotBlank()) {
                h.text.visibility = View.VISIBLE
                h.text.setTextColor(if (mine) 0xFFFFFFFF.toInt() else 0xFFE9EEFF.toInt())
                h.text.text = m.text
                android.text.util.Linkify.addLinks(
                    h.text, android.text.util.Linkify.WEB_URLS
                )
                h.text.setLinkTextColor(if (mine) 0xFFFFE08A.toInt() else 0xFF9BF6C8.toInt())
                h.text.linksClickable = true
                h.text.movementMethod = android.text.method.LinkMovementMethod.getInstance()
                h.text.highlightColor = 0
            } else h.text.visibility = View.GONE

            h.time.text = formatTs(m.ts)
        }

        private fun formatTs(ts: Long): String {
            if (ts <= 0) return ""
            return java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                .format(java.util.Date(ts))
        }
    }
}
