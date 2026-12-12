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
import android.view.MotionEvent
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
 * 💬 অ্যাডমিনের ইনবক্স (v6.0.3) — Telegram-স্টাইল নেটিভ চ্যাট:
 *  • ইউজারের মেসেজ সাথে সাথে এসে বসে (৪ সেকেন্ড পোলিং) + পড়া-মার্ক অটো
 *  • উত্তর: টেক্সট + 📷 ছবি/স্ক্রিনশট + 🎤 ভয়েস — ইউজারের অ্যাপে সাথে সাথে
 *    নোটিফিকেশন যায় (ইউজার-অ্যাপের NotifyService)
 *  • 🎤 ভয়েস Telegram-স্টাইল: চেপে ধরো → উপরে টানলে লক 🔒 → ✓ পাঠাও / ✕ বাতিল;
 *    লক না করে ছেড়ে দিলে সাথে সাথে সেন্ড
 *  • 🛠 v6.0.3 ডুপ্লিকেট-ফিক্স: সার্ভারের unique mid দেখে dedupe + after পুরো
 *    প্রিসিশনে (আগে প্রতি পোলে একই মেসেজ বারবার বসে যাচ্ছিল)
 */
class ChatActivity : AppCompatActivity() {

    companion object {
        /* 🔔 AdminNotifyService এটা দেখে বোঝে — ইনবক্স খোলা থাকলে আলাদা নোটিফিকেশন দেয় না */
        @Volatile var inboxVisible = false

        fun intent(ctx: Context, chatName: String): Intent =
            Intent(ctx, ChatActivity::class.java).putExtra("name", chatName)

        /* 🆕 ফিক্স-প্যাক: রিকোয়েস্ট থেকে খুললে মুভির নামও যায় — এখানকার সব উত্তর
           "আপনার রিকোয়েস্ট মুভির আপডেট" হেডলাইনসহ ইউজারের চ্যাটে পৌঁছাবে */
        fun intent(ctx: Context, chatName: String, reqMovie: String): Intent =
            Intent(ctx, ChatActivity::class.java)
                .putExtra("name", chatName)
                .putExtra("reqMovie", reqMovie)
    }

    private lateinit var list: RecyclerView
    private lateinit var input: EditText
    private lateinit var btnSend: ImageButton
    private lateinit var btnPick: ImageButton
    private lateinit var btnVoice: ImageButton
    private lateinit var peerName: TextView
    private lateinit var recSend: TextView
    private lateinit var recCancel: TextView

    private val msgs = ArrayList<AdminApi.Msg>()
    private val seenKeys = HashSet<String>()   /* 🛠 dedupe: mid/লোকাল-কী */
    private lateinit var adapter: MsgAdapter
    private var name = ""
    private var replyMovie = ""               /* 🆕 রিপ্লাই-মোড — খালি না হলে সব উত্তর হেডলাইনসহ যাবে */
    private var lastSec = 0.0                  /* 🛠 সেকেন্ড-ফ্লোট (পুরো প্রিসিশন) */
    private var localSeq = 0

    private val ui = Handler(Looper.getMainLooper())
    private val poll = object : Runnable {
        override fun run() {
            fetch()
            ui.postDelayed(this, 4000L)
        }
    }

    /* 🎤 হোল্ড-টু-রেকর্ড (Telegram-স্টাইল) + ▶ প্লে-ব্যাক */
    private var recorder: MediaRecorder? = null
    private var voiceFile: File? = null
    private var recActive = false
    private var recLocked = false
    private var recStartMs = 0L
    private var recStartY = 0f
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_inbox)
        name = intent?.getStringExtra("name").orEmpty()
        peerName = findViewById(R.id.inboxName)
        peerName.text = name

        /* 🆕 রিকোয়েস্ট-রিপ্লাই মোড — ব্যানার ফুটে উঠবে */
        replyMovie = intent?.getStringExtra("reqMovie").orEmpty()
        if (replyMovie.isNotBlank()) {
            findViewById<TextView>(R.id.inboxReplyBanner).apply {
                visibility = View.VISIBLE
                text = "🎬 রিপ্লাই মোড — \"$replyMovie\"-এর আপডেট-হেডলাইনে যাবে"
            }
        }

        list = findViewById(R.id.inboxList)
        input = findViewById(R.id.inboxInput)
        btnSend = findViewById(R.id.btnInboxSend)
        btnPick = findViewById(R.id.btnInboxPick)
        btnVoice = findViewById(R.id.btnInboxVoice)
        recBar = findViewById(R.id.recBar)
        recTimer = findViewById(R.id.recTimer)
        recHint = findViewById(R.id.recHint)
        recSend = findViewById(R.id.recSend)
        recCancel = findViewById(R.id.recCancel)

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
        /* 🗑 v6.0.4 — ওই ইউজারের পুরো চ্যাট একবারে খালি (শুধু অ্যাডমিনই পারে) */
        findViewById<ImageButton>(R.id.btnInboxClear).setOnClickListener { confirmClearChat() }
        recCancel.setOnClickListener { cancelRecording() }
        recSend.setOnClickListener { finishLockedRecording() }
        btnSend.setOnClickListener { sendText() }
        btnPick.setOnClickListener { pickImage() }

        /* 🎤 Telegram-স্টাইল: চেপে ধরো → (উপরে টানলে লক) → ছেড়ে দিলে:
             লক থাকলে রেকর্ডিং চলতেই থাকবে (✓ পাঠাও / ✕ বাতিল)
             লক না থাকলে সাথে সাথে সেন্ড */
        btnVoice.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (!recActive) {
                        recStartY = ev.rawY
                        beginHold()
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (recActive && !recLocked && (recStartY - ev.rawY) > 130f) {
                        recLocked = true
                        lockRecording()
                    }
                    true
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    if (recActive && !recLocked) endHold()   /* লক না থাকলে ছেড়ে দিলেই সেন্ড */
                    true
                }
                else -> false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        inboxVisible = true
        fetch(full = true)
        ui.postDelayed(poll, 4000L)
    }

    override fun onPause() {
        super.onPause()
        inboxVisible = false
        ui.removeCallbacks(poll)
    }

    override fun onDestroy() {
        super.onDestroy()
        inboxVisible = false
        recUi.removeCallbacks(recTick)
        try { recorder?.release() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
    }

    /* ── 🛠 dedupe-সহ মেসেজ যোগ: mid এক হলে আর বসাবে না ── */
    private fun addFresh(fresh: List<AdminApi.Msg>): Int {
        var added = 0
        for (m in fresh) {
            val key = if (m.mid.isNotBlank()) m.mid else "S" + m.sec
            if (key in seenKeys) continue
            seenKeys.add(key)
            msgs.add(m)
            added++
        }
        return added
    }

    /* ── মেসেজ টানা — টানলেই ইউজারের মেসেজ 'পড়া-মার্ক' হয় (আনরিড ব্যাজ নামবে) ── */
    private fun fetch(full: Boolean = false) {
        /* 🛠 v6.0.3: after এখন পুরো প্রিসিশনের সেকেন্ড-ফ্লোট */
        val after = if (full) 0.0 else lastSec
        Thread {
            val fresh = AdminApi.messages(name, after)
            runOnUiThread {
                if (full) {
                    msgs.clear()
                    seenKeys.clear()
                    lastSec = 0.0
                }
                val added = addFresh(fresh)
                for (m in fresh) if (m.sec > lastSec) lastSec = m.sec
                if (added > 0) {
                    adapter.notifyDataSetChanged()
                    list.scrollToPosition((msgs.size - 1).coerceAtLeast(0))
                }
            }
        }.start()
    }

    /* optimistic কপি তুলে ফেলা (সার্ভার-কপি এসে গেলে) */
    private fun dropLocal(key: String) {
        var idx = -1
        for (i in msgs.indices) if (msgs[i].mid == key) { idx = i; break }
        if (idx >= 0) {
            msgs.removeAt(idx)
            seenKeys.remove(key)
            adapter.notifyDataSetChanged()
        }
    }

    private fun sendText() {
        val text = input.text?.toString()?.trim().orEmpty()
        if (text.isBlank()) return
        input.setText("")
        localSeq++
        val key = "L$localSeq"
        msgs.add(AdminApi.Msg("a", "text", text, "", System.currentTimeMillis(), 0.0, key))
        seenKeys.add(key)
        adapter.notifyDataSetChanged()
        list.scrollToPosition(msgs.size - 1)
        val myKey = key
        Thread {
            /* 🆕 রিপ্লাই-মোড চালু থাকলে rh যাবে */
            val r = AdminApi.send(name, text, rh = replyMovie)
            runOnUiThread {
                if (r.ok) dropLocal(myKey)
                else toast("পাঠানো যায়নি — আবার চেষ্টা করুন")
            }
            if (r.ok) fetch()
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
                val r = AdminApi.send(name, "", image = f)
                runOnUiThread { if (!r.ok) toast("ছবি পাঠানো যায়নি") }
            } catch (_: Exception) {
                runOnUiThread { toast("ছবি পাঠানো যায়নি") }
            } finally {
                f?.delete()
            }
            fetch()
        }.start()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    /* ══════════ 🎤 হোল্ড-টু-রেকর্ড (Telegram-স্টাইল) ══════════ */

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
        recLocked = false
        recBar?.visibility = View.VISIBLE
        recSend.visibility = View.GONE
        recTimer?.text = "0:00"
        recHint?.text = "↕ উপরে টানলে লক হবে 🔒 · ছেড়ে দিলেই পাঠাবে"
        btnVoice.setImageResource(R.drawable.ic_close)
        recUi.removeCallbacks(recTick)
        recUi.postDelayed(recTick, 250L)
    }

    /** উপরে টেনে লক — আঙুল তুললেও রেকর্ডিং চলতে থাকবে */
    private fun lockRecording() {
        recSend.visibility = View.VISIBLE
        recHint?.text = "🔒 লক হয়েছে — ✓ দিলে পাঠাবে, ✕ দিলে বাতিল"
        btnVoice.setImageResource(R.drawable.ic_mic)
    }

    /** লক অবস্থায় ✓ — রেকর্ডিং শেষ করে পাঠাও */
    private fun finishLockedRecording() {
        if (!recActive) return
        recActive = false
        recLocked = false
        recUi.removeCallbacks(recTick)
        recBar?.visibility = View.GONE
        recSend.visibility = View.GONE
        btnVoice.setImageResource(R.drawable.ic_mic)
        val f = stopRecorder()
        if (f == null || f.length() < 1200) {
            f?.delete()
            toast("রেকর্ডিংটা খুব ছোট — আবার চেষ্টা করো 🎤")
            return
        }
        Toast.makeText(this, "ভয়েস পাঠানো হচ্ছে…", Toast.LENGTH_SHORT).show()
        sendVoiceFile(f, ((System.currentTimeMillis() - recStartMs) / 1000).toInt())
    }

    /** ✕ বাতিল — যে-কোনো সময়ে */
    private fun cancelRecording() {
        if (!recActive) return
        recActive = false
        recLocked = false
        recUi.removeCallbacks(recTick)
        recBar?.visibility = View.GONE
        recSend.visibility = View.GONE
        btnVoice.setImageResource(R.drawable.ic_mic)
        val f = stopRecorder()
        f?.delete()
        toast("ভয়েস বাতিল হয়েছে")
    }

    /** লক ছাড়া ছেড়ে দিলে — সাথে সাথে সেন্ড */
    private fun endHold() {
        if (!recActive) return
        recActive = false
        recLocked = false
        val dur = System.currentTimeMillis() - recStartMs
        recUi.removeCallbacks(recTick)
        recBar?.visibility = View.GONE
        recSend.visibility = View.GONE
        btnVoice.setImageResource(R.drawable.ic_mic)
        val f = stopRecorder()
        if (f == null || f.length() < 1200 || dur < 800) {
            f?.delete()
            toast("মাইক চেপে ধরে কথা বলো 🎤 — ছেড়ে দিলেই পাঠাবে")
            return
        }
        Toast.makeText(this, "ভয়েস পাঠানো হচ্ছে…", Toast.LENGTH_SHORT).show()
        sendVoiceFile(f, (dur / 1000).toInt())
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

    /* 🆕 dur = ভয়েসের দৈর্ঘ্য (সেকেন্ড) — রেকর্ডার থেকে মাপা; rh = রিপ্লাই-হেডলাইন */
    private fun sendVoiceFile(f: File, dur: Int) {
        Thread {
            val r = AdminApi.send(name, "", voice = f, dur = dur, rh = replyMovie)
            runOnUiThread { if (!r.ok) toast("ভয়েস পাঠানো যায়নি") }
            f.delete()
            if (r.ok) fetch()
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

    /* ══════════ 🗑 v6.0.4 শুধু-অ্যাডমিন ডিলিট/ক্লিন ══════════ */

    /** ইনবক্স-হেডারের 🧹 — এই ইউজারের পুরো চ্যাট খালি */
    private fun confirmClearChat() {
        MaterialAlertDialogBuilder(this)
            .setTitle("🗑 পুরো চ্যাট খালি করবে?")
            .setMessage("$name-এর সব মেসেজ (ইউজারের + তোমার উত্তর) মুছে যাবে — ফেরানো যাবে না।")
            .setPositiveButton("হ্যাঁ, খালি করো") { _, _ ->
                Thread {
                    val ok = AdminApi.clearChat(name)
                    runOnUiThread {
                        if (ok) {
                            toast("চ্যাট খালি হয়ে গেছে 🧹")
                            fetch(full = true)
                        } else toast("খালি করা যায়নি — আবার চেষ্টা করো")
                    }
                }.start()
            }
            .setNegativeButton("না", null)
            .show()
    }

    /** যে-কোনো মেসেজে লং-প্রেস — শুধু ওই একটা মেসেজ ডিলিট (unique mid ধরে) */
    private fun confirmDeleteMsg(m: AdminApi.Msg) {
        if (m.mid.isBlank()) {
            toast("এটা এখনো সার্ভারে পৌঁছায়নি — একটু পরে চেষ্টা করো")
            return
        }
        val preview = when (m.type) {
            "voice" -> "🎤 ভয়েস মেসেজ"
            "img" -> "📷 ছবি"
            else -> m.text.take(60)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("🗑 মেসেজ ডিলিট করবে?")
            .setMessage("দুই পক্ষের চ্যাট থেকেই এই মেসেজটা মুছে যাবে:\n\n\"$preview\"")
            .setPositiveButton("ডিলিট") { _, _ ->
                Thread {
                    val ok = AdminApi.deleteMsg(name, m.mid)
                    runOnUiThread {
                        if (ok) {
                            toast("মেসেজ ডিলিট হয়েছে 🗑")
                            fetch(full = true)
                        } else toast("ডিলিট হয়নি — আবার চেষ্টা করো")
                    }
                }.start()
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    /* ══════════ মেসেজ-বাবল অ্যাডাপ্টার (ডানে ইউজার, বাঁয়ে আমার উত্তর — উল্টো) ══════════ */
    private inner class MsgAdapter : RecyclerView.Adapter<MsgAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val bubble: LinearLayout = v.findViewById(R.id.msgBubble)
            val img: ImageView = v.findViewById(R.id.msgImg)
            val voiceRow: LinearLayout = v.findViewById(R.id.voiceRow)
            val voicePlay: TextView = v.findViewById(R.id.btnVoicePlay)
            val voiceLabel: TextView = v.findViewById(R.id.voiceLabel)
            val text: TextView = v.findViewById(R.id.msgText)
            val time: TextView = v.findViewById(R.id.msgTime)
            val rhead: TextView = v.findViewById(R.id.replyHead)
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
                /* 🆕 ভয়েসের দৈর্ঘ্য — "🎤 ভয়েস মেসেজ ⏱ 0:12" (পুরনো মেসেজে দৈর্ঘ্য নেই) */
                h.voiceLabel.text = if (m.dur > 0)
                    "🎤 ভয়েস মেসেজ ⏱ ${fmtDur(m.dur)}" else "🎤 ভয়েস মেসেজ"
                h.voicePlay.setOnClickListener { playVoice(m.media) }
            } else h.voiceRow.visibility = View.GONE

            /* 🆕 রিকোয়েস্ট-রিপ্লাই হেডলাইন — মেসেজের উপরে ছোট সোনালি লাইন */
            if (m.rh.isNotBlank()) {
                h.rhead.visibility = View.VISIBLE
                h.rhead.text = "🎬 আপনার রিকোয়েস্ট মুভির আপডেট — ${m.rh}"
            } else h.rhead.visibility = View.GONE

            if (m.text.isNotBlank()) {
                h.text.visibility = View.VISIBLE
                h.text.setTextColor(if (mine) 0xFFFFFFFF.toInt() else 0xFFE9EEFF.toInt())
                h.text.text = m.text
                android.text.util.Linkify.addLinks(h.text, android.text.util.Linkify.WEB_URLS)
                h.text.setLinkTextColor(if (mine) 0xFFFFE08A.toInt() else 0xFF9BF6C8.toInt())
                h.text.linksClickable = true
                h.text.movementMethod = android.text.method.LinkMovementMethod.getInstance()
            } else h.text.visibility = View.GONE

            /* 🆕 ফিক্স-প্যাক: ১২-ঘণ্টার টাইম (মালিকের নির্দেশ — বাংলাদেশ রীতি:
               ১৫:৫৭ না দেখিয়ে 3:57 PM দেখাবে) */
            h.time.text = if (m.ts > 0)
                java.text.SimpleDateFormat("dd MMM h:mm a", java.util.Locale.US)
                    .format(java.util.Date(m.ts)) else ""

            /* 🗑 v6.0.4 — যে-কোনো মেসেজে (নিজের/ইউজারের) লং-প্রেস = ডিলিট-অপশন */
            h.itemView.setOnLongClickListener { confirmDeleteMsg(m); true }
        }

        /* 🆕 ভয়েস-দৈর্ঘ্য ফরম্যাট — 75 সেকেন্ড = "1:15" */
        private fun fmtDur(s: Int): String {
            val m = s / 60
            val r = s % 60
            return "$m:" + String.format("%02d", r)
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
