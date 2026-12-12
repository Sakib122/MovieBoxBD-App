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
 * 💬 Admin Chat (v6.0.3) — একদম Telegram-এর মতো (মালিকের নির্দেশ):
 *
 *  • প্রথমবার খুললে নাম চাইবে ("আপনার নাম লিখুন") — নামটাই সার্ভারে চ্যাটের চাবি
 *  • ইউজার পাঠাতে পারে: টেক্সট + 📷 ছবি + 🎤 ভয়েস + লিংক
 *  • 🎤 ভয়েস এখন **Telegram-স্টাইল**: মাইক **চেপে ধরো** → উপরে টানলে **লক** 🔒 →
 *    আঙুল তুলে দিলেও রেকর্ডিং চলতে থাকবে → ✓ পাঠাও বা ✕ বাতিল; লক না করে
 *    ছেড়ে দিলে সাথে সাথে সেন্ড (WhatsApp-স্টাইলটাও আছে)
 *  • অ্যাডমিনের উত্তর ৪ সেকেন্ড পোলিংয়ে এসে বসে + অ্যাপ বন্ধ থাকলে
 *    NotifyService সাথে সাথে নোটিফিকেশন দেয়
 *  • 🛠 v6.0.3 ডুপ্লিকেট-ফিক্স: সার্ভারের unique mid দেখে dedupe — একই মেসেজ
 *    পোলে বারবার এলেও লিস্টে একবারই বসে; after-ও এখন পুরো প্রিসিশনে যায়
 */
class AdminChatActivity : AppCompatActivity() {

    companion object {
        /* 🔔 NotifyService এটা দেখে বোঝে — চ্যাট খোলা থাকলে আলাদা নোটিফিকেশন দেয় না */
        @Volatile var chatVisible = false
    }

    private lateinit var chatList: RecyclerView
    private lateinit var chatInput: EditText
    private lateinit var btnSend: ImageButton
    private lateinit var btnPick: ImageButton
    private lateinit var btnVoice: ImageButton
    private lateinit var chatUserName: TextView
    private lateinit var recBar: View
    private lateinit var recTimer: TextView
    private lateinit var recHint: TextView
    private lateinit var recSend: TextView
    private lateinit var recCancel: TextView
    private val msgs = ArrayList<AdminChat.Msg>()
    private val seenKeys = HashSet<String>()   /* 🛠 dedupe: mid/লোকাল-কী */
    private lateinit var adapter: MsgAdapter

    private var name = ""
    private var lastSec = 0.0                  /* 🛠 সেকেন্ড-ফ্লোট (পুরো প্রিসিশন) */
    private var localSeq = 0                   /* optimistic মেসেজের লোকাল-কী */
    private val ui = Handler(Looper.getMainLooper())
    private var pollerRunning = false

    /* 🎤 হোল্ড-টু-রেকর্ড (Telegram-স্টাইল) */
    private var recorder: MediaRecorder? = null
    private var voiceFile: File? = null
    private var recActive = false
    private var recLocked = false
    private var recStartMs = 0L
    private var recStartY = 0f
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
        recSend = findViewById(R.id.recSend)
        recCancel = findViewById(R.id.recCancel)

        adapter = MsgAdapter()
        val lm = LinearLayoutManager(this)
        lm.stackFromEnd = true
        chatList.layoutManager = lm
        chatList.adapter = adapter

        findViewById<ImageButton>(R.id.btnChatBack).setOnClickListener { finish() }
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
            .setMessage("অ্যাডমিন আপনাকে এই নামেই চিনবে — রিপ্লাই দিলে এই নাম ধরে সাথে সাথে নোটিফিকেশন যাবে।")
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
        chatVisible = true
        if (name.isNotBlank()) {
            fetchMessages(full = true)
            startPoller()
        }
    }

    override fun onPause() {
        super.onPause()
        chatVisible = false
        stopPoller()
    }

    override fun onDestroy() {
        super.onDestroy()
        chatVisible = false
        recUi.removeCallbacks(recTick)
        try { recorder?.release() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
    }

    /* ── 🛠 dedupe-সহ মেসেজ যোগ: mid এক হলে আর বসাবে না; ফেরত = কতটা নতুন বসল ── */
    private fun addFresh(fresh: List<AdminChat.Msg>): Int {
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

    /* ── সার্ভার থেকে নতুন মেসেজ টানা (থ্রেডে) — শেষে অ্যাডমিন-সিন মার্ক ── */
    private fun fetchMessages(full: Boolean = false) {
        val n = name
        /* 🛠 v6.0.3: after এখন সেকেন্ড-ফ্লোট, পুরো প্রিসিশনে — আগে ms/1000
           ইন্টিজার-ডিভিশনে সাব-সেকেন্ড হারাত, তাই প্রতি পোলে একই মেসেজ ফিরে আসত */
        val after = if (full) 0.0 else lastSec
        Thread {
            val fresh = AdminChat.messages(n, after)
            if (full && fresh.isNotEmpty()) AdminChat.markSeen(n)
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
                    chatList.scrollToPosition((msgs.size - 1).coerceAtLeast(0))
                    /* এই পেজ খোলা থাকলেই অ্যাডমিনের মেসেজ পড়া হয়ে গেল */
                    Thread { AdminChat.markSeen(n) }.start()
                }
            }
        }.start()
    }

    /* optimistic কপি তুলে ফেলা (সার্ভার-কপি এসে গেলে/পাঠানো ব্যর্থ হলে) */
    private fun dropLocal(key: String) {
        var idx = -1
        for (i in msgs.indices) if (msgs[i].mid == key) { idx = i; break }
        if (idx >= 0) {
            msgs.removeAt(idx)
            seenKeys.remove(key)
            adapter.notifyDataSetChanged()
        }
    }

    /* ── টেক্সট/লিংক পাঠানো ── */
    private fun sendText() {
        val text = chatInput.text?.toString()?.trim().orEmpty()
        if (text.isBlank()) return
        chatInput.setText("")
        /* সাথে সাথে নিজের মেসেজ বসিয়ে দিই — নেট ফেল হলেও চোখে দেখা যায়;
           সার্ভার-কপি এলে এই লোকাল কপিটা মিলিয়ে ফেলা হয় (ডুপ্লিকেট নয়) */
        localSeq++
        val key = "L$localSeq"
        msgs.add(AdminChat.Msg("u", "text", text, "", System.currentTimeMillis(), 0.0, key))
        seenKeys.add(key)
        adapter.notifyDataSetChanged()
        chatList.scrollToPosition(msgs.size - 1)
        val myKey = key
        Thread {
            val r = AdminChat.send(this, name, text)
            runOnUiThread {
                if (r.ok) dropLocal(myKey)
                else toast("পাঠানো যায়নি — নেট/সার্ভার চেক করে আবার দাও")
            }
            if (r.ok) fetchMessages()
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
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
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
                val r = AdminChat.send(this, name, "", image = f)
                runOnUiThread { if (!r.ok) toast("ছবি পাঠানো যায়নি — আবার চেষ্টা করো") }
            } catch (_: Exception) {
                runOnUiThread { toast("ছবি পাঠানো যায়নি") }
            } finally {
                f?.delete()
            }
            fetchMessages()
        }.start()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    /* ══════════ 🎤 হোল্ড-টু-রেকর্ড (Telegram-স্টাইল: হোল্ড → লক → সেন্ড/ক্যান্সেল) ══════════ */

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
        recLocked = false
        recBar.visibility = View.VISIBLE
        recSend.visibility = View.GONE
        recTimer.text = "0:00"
        recHint.text = "↕ উপরে টানলে লক হবে 🔒 · ছেড়ে দিলেই পাঠাবে"
        btnVoice.setImageResource(R.drawable.ic_close)
        btnVoice.setBackgroundResource(R.drawable.bg_adult_badge)
        recUi.removeCallbacks(recTick)
        recUi.postDelayed(recTick, 250L)
    }

    /** উপরে টেনে লক — আঙুল তুললেও রেকর্ডিং চলতে থাকবে */
    private fun lockRecording() {
        recSend.visibility = View.VISIBLE
        recHint.text = "🔒 লক হয়েছে — ✓ দিলে পাঠাবে, ✕ দিলে বাতিল"
        btnVoice.setImageResource(R.drawable.ic_mic)
        btnVoice.setBackgroundResource(R.drawable.bg_send_btn)
    }

    /** লক অবস্থায় ✓ — রেকর্ডিং শেষ করে পাঠাও */
    private fun finishLockedRecording() {
        if (!recActive) return
        recActive = false
        recLocked = false
        recUi.removeCallbacks(recTick)
        recBar.visibility = View.GONE
        recSend.visibility = View.GONE
        btnVoice.setImageResource(R.drawable.ic_mic)
        btnVoice.setBackgroundResource(R.drawable.bg_send_btn)
        val f = stopRecorder()
        if (f == null || f.length() < 1200) {
            f?.delete()
            toast("রেকর্ডিংটা খুব ছোট — আবার চেষ্টা করো 🎤")
            return
        }
        Toast.makeText(this, "ভয়েস পাঠানো হচ্ছে…", Toast.LENGTH_SHORT).show()
        /* 🆕 দৈর্ঘ্যও পাঠাও — অ্যাডমিনের ইনবক্সে ⏱ দেখাবে */
        sendVoiceFile(f, ((System.currentTimeMillis() - recStartMs) / 1000).toInt())
    }

    /** ✕ বাতিল — যে-কোনো সময়ে (লক হোক বা না হোক) */
    private fun cancelRecording() {
        if (!recActive) return
        recActive = false
        recLocked = false
        recUi.removeCallbacks(recTick)
        recBar.visibility = View.GONE
        recSend.visibility = View.GONE
        btnVoice.setImageResource(R.drawable.ic_mic)
        btnVoice.setBackgroundResource(R.drawable.bg_send_btn)
        val f = stopRecorder()
        f?.delete()
        toast("ভয়েস বাতিল হয়েছে")
    }

    /** লক ছাড়া ছেড়ে দিলে — সাথে সাথে সেন্ড (WhatsApp-স্টাইল) */
    private fun endHold() {
        if (!recActive) return
        recActive = false
        recLocked = false
        val dur = System.currentTimeMillis() - recStartMs
        recUi.removeCallbacks(recTick)
        recBar.visibility = View.GONE
        recSend.visibility = View.GONE
        btnVoice.setImageResource(R.drawable.ic_mic)
        btnVoice.setBackgroundResource(R.drawable.bg_send_btn)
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

    /* 🆕 dur = ভয়েসের দৈর্ঘ্য (সেকেন্ড) — সার্ভারে জমা হয়, দুই পক্ষেই ⏱ দেখাবে */
    private fun sendVoiceFile(f: File, dur: Int) {
        Thread {
            val r = AdminChat.send(this, name, "", voice = f, dur = dur)
            runOnUiThread { if (!r.ok) toast("ভয়েস পাঠানো যায়নি — আবার চেষ্টা করো") }
            f.delete()
            if (r.ok) fetchMessages()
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
            val voiceLabel: TextView = v.findViewById(R.id.voiceLabel)
            val text: TextView = v.findViewById(R.id.msgText)
            val time: TextView = v.findViewById(R.id.msgTime)
            val rhead: TextView = v.findViewById(R.id.replyHead)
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
                /* 🆕 ভয়েসের দৈর্ঘ্য — "🎤 ভয়েস মেসেজ ⏱ 0:12" (পুরনো মেসেজে নেই) */
                h.voiceLabel.text = if (m.dur > 0)
                    "🎤 ভয়েস মেসেজ ⏱ ${fmtDur(m.dur)}" else "🎤 ভয়েস মেসেজ"
                h.voicePlay.setOnClickListener { playVoice(m.media) }
            } else h.voiceRow.visibility = View.GONE

            /* 🆕 রিকোয়েস্ট-রিপ্লাই হেডলাইন — অ্যাডমিনের উত্তর কোন রিকোয়েস্টের,
               সেটা মেসেজের উপরেই সোনালি লাইনে বোঝা যাবে ("হঠাৎ কোথা থেকে আসলো" শেষ) */
            if (m.rh.isNotBlank()) {
                h.rhead.visibility = View.VISIBLE
                h.rhead.text = "🎬 আপনার রিকোয়েস্ট মুভির আপডেট — ${m.rh}"
            } else h.rhead.visibility = View.GONE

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

        /* 🆕 ফিক্স-প্যাক: ১২-ঘণ্টার টাইম (বাংলাদেশ রীতি — 15:57-এর বদলে 3:57 PM) */
        private fun formatTs(ts: Long): String {
            if (ts <= 0) return ""
            return java.text.SimpleDateFormat("h:mm a", java.util.Locale.US)
                .format(java.util.Date(ts))
        }

        /* 🆕 ভয়েস-দৈর্ঘ্য ফরম্যাট — 75 সেকেন্ড = "1:15" */
        private fun fmtDur(s: Int): String {
            val m = s / 60
            val r = s % 60
            return "$m:" + String.format("%02d", r)
        }
    }
}
