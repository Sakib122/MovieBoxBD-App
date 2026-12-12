package com.movieboxbd.admin

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * 🛠 অ্যাডমিন হোম (v6.0) — তিন ট্যাব:
 *  📊 ড্যাশবোর্ড — ওয়েবসাইটের /admin প্যানেল পুরোটাই (স্ট্যাট, মুভি-টেবিল, 📌 পিন,
 *     💰 অ্যাড, 🚀 আপডেট-ব্রডকাস্ট + নতুন Movie Request/চ্যাট সেকশন)
 *  💬 চ্যাট — ইউজারের নামের লিস্ট → ক্লিকে নেটিভ ইনবক্স (Messenger-স্টাইল)
 *  🎬 রিকোয়েস্ট — নতুন নেটিভ লিস্ট: ✅ হয়ে-গেছে মার্ক / ↩ / 🗑
 *
 * ওয়েবসাইট আর এই অ্যাপ দুই জায়গা থেকেই পুরো কন্ট্রোল — একই সার্ভার।
 */
class MainActivity : AppCompatActivity() {

    private lateinit var paneDash: View
    private lateinit var paneChats: View
    private lateinit var paneReqs: View
    private lateinit var webView: WebView
    private lateinit var chatList: RecyclerView
    private lateinit var reqList: RecyclerView
    private lateinit var unreadBadge: TextView
    private lateinit var reqBadge: TextView

    private val chats = ArrayList<AdminApi.ChatRow>()
    private val reqs = ArrayList<AdminApi.Req>()
    private lateinit var chatAdapter: ChatRowAdapter
    private lateinit var reqAdapter: ReqRowAdapter
    private var curTab = 0   /* 🔄 ০=ড্যাশবোর্ড, ১=চ্যাট, ২=রিকোয়েস্ট — রিলোড কোনটা করবে */

    companion object {
        /* 🔔 AdminNotifyService এটা দেখে বোঝে — অ্যাপ সামনে খোলা থাকলে আলাদা নোটিফিকেশন বন্ধ */
        @Volatile var uiVisible = false
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    /* ══════════ 🗑 v6.0.5 শুধু-অ্যাডমিন চ্যাট-ম্যানেজমেন্ট ══════════ */

    /** চ্যাট-লিস্টের রো 🗑 — ইউজারকে তালিকা থেকেই মুছে ফেলা (মেসেজসহ পুরো এন্ট্রি) */
    private fun confirmDeleteChat(name: String) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("🗑 $name-কে তালিকা থেকে মুছে ফেলবে?")
            .setMessage("$name-এর সব মেসেজ (ইউজারের + তোমার উত্তর) মুছে যাবে এবং " +
                "সে চ্যাট-তালিকা থেকেও সরে যাবে — ফেরানো যাবে না।")
            .setPositiveButton("হ্যাঁ, মুছে দাও") { _, _ ->
                Thread {
                    val ok = AdminApi.deleteChat(name)
                    runOnUiThread {
                        if (ok) {
                            toast("$name তালিকা থেকে মুছে হয়ে গেছে 🗑")
                            refreshChats()
                        } else toast("মুছে ফেলা যায়নি — আবার চেষ্টা করো")
                    }
                }.start()
            }
            .setNegativeButton("না", null)
            .show()
    }

    /** চ্যাট-প্যানের হেডার 🧹 — সব ইউজারের সব চ্যাট টোটালি ক্লিন (ডাবল-কনফার্ম) */
    private fun confirmClearAllChats() {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("⚠️ সব ইউজারের সব চ্যাট মুছবে?")
            .setMessage("এটা সব ইউজারের চ্যাট একসাথে খালি করবে — একটা মেসেজও থাকবে না, ফেরানো যাবে না।")
            .setPositiveButton("না, থাক", null)
            .setNegativeButton("হ্যাঁ, সব মুছে দাও") { _, _ ->
                Thread {
                    val ok = AdminApi.clearAllChats()
                    runOnUiThread {
                        if (ok) {
                            toast("সব চ্যাট খালি — টোটালি ক্লিন 🧹")
                            refreshChats()
                        } else toast("ক্লিন করা যায়নি — আবার চেষ্টা করো")
                    }
                }.start()
            }
            .show()
    }

    /* 🔔 ব্যাকগ্রাউন্ড পোলিং — ইউজারের নতুন মেসেজে নোটিফিকেশন */
    private val ui = Handler(Looper.getMainLooper())
    private var lastUnread = 0
    private val poll = object : Runnable {
        override fun run() {
            Thread {
                val n = AdminApi.unreadTotal()
                runOnUiThread {
                    if (n > lastUnread) notifyNewMsg(n)
                    lastUnread = n
                    paintBadges()
                }
                refreshChats()
                refreshReqs()
            }.start()
            ui.postDelayed(this, 30_000L)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ACfg.load(this)
        if (!ACfg.loggedIn()) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        setContentView(R.layout.activity_main_admin)

        paneDash = findViewById(R.id.paneDash)
        paneChats = findViewById(R.id.paneChats)
        paneReqs = findViewById(R.id.paneReqs)
        webView = findViewById(R.id.webView)
        chatList = findViewById(R.id.chatList)
        reqList = findViewById(R.id.reqList)
        unreadBadge = findViewById(R.id.unreadBadge)
        reqBadge = findViewById(R.id.reqBadge)

        chatAdapter = ChatRowAdapter(
            chats,
            { row -> startActivity(ChatActivity.intent(this, row.name)) },
            { name -> confirmDeleteChat(name) }
        )
        chatList.layoutManager = LinearLayoutManager(this)
        chatList.adapter = chatAdapter

        reqAdapter = ReqRowAdapter(reqs)
        reqList.layoutManager = LinearLayoutManager(this)
        reqList.adapter = reqAdapter

        /* 📊 ড্যাশবোর্ড = ওয়েবসাইটের /admin — একই লগইন-কুকি বসিয়ে দিলেই চলে */
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setCookie(ACfg.base(), "mbx_admin=${ACfg.token}; Path=/")
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.cacheMode = WebSettings.LOAD_DEFAULT
        webView.settings.userAgentString =
            "Mozilla/5.0 (Linux; Android) MovieBoxBDAdmin/1.0 Mobile"
        webView.webViewClient = WebViewClient()
        webView.loadUrl(ACfg.base() + "/admin")

        findViewById<ImageButton>(R.id.btnReloadDash).setOnClickListener {
            /* 🔄 v6.0.1 — যে ট্যাব খোলা আছে সেটাই রিফ্রেশ (ক্রোমের রিলোডের মতো) */
            when (curTab) {
                1 -> {
                    refreshChats(); toast("চ্যাট-লিস্ট রিফ্রেশ হয়েছে 🔄")
                }
                2 -> {
                    refreshReqs(); toast("রিকোয়েস্ট-লিস্ট রিফ্রেশ হয়েছে 🔄")
                }
                else -> {
                    /* 🛠 v6.0.2 ফিক্স: আগে শুধু webView.reload() হতো — কোনো মেসেজ
                       আসত না, ক্যাশের পুরনো পেজই দেখাত। এখন ক্যাশ বাদ দিয়ে
                       /admin?refresh=1 লোড হয় (সার্ভার ব্লগ-লিস্টও জোর করে টানে)
                       + সাথে সাথে টোস্ট ফিডব্যাক। */
                    toast("ড্যাশবোর্ড রিফ্রেশ হচ্ছে 🔄")
                    webView.settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    webView.loadUrl(ACfg.base() + "/admin?refresh=1")
                    webView.settings.cacheMode = WebSettings.LOAD_DEFAULT
                }
            }
        }
        /* 🔄 প্রতিটা প্যানেলের নিজের কোণায় রিলোড-আইকন */
        findViewById<ImageButton>(R.id.btnReloadChats).setOnClickListener {
            refreshChats(); toast("চ্যাট-লিস্ট রিফ্রেশ হয়েছে 🔄")
        }
        /* 🗑 v6.0.4 — সব ইউজারের সব চ্যাট একসাথে টোটালি ক্লিন (শুধু অ্যাডমিন পারে) */
        findViewById<ImageButton>(R.id.btnClearAllChats).setOnClickListener {
            confirmClearAllChats()
        }
        findViewById<ImageButton>(R.id.btnReloadReqs).setOnClickListener {
            refreshReqs(); toast("রিকোয়েস্ট-লিস্ট রিফ্রেশ হয়েছে 🔄")
        }
        findViewById<ImageButton>(R.id.btnLogout).setOnClickListener {
            ACfg.logout(this)
            Toast.makeText(this, "লগআউট হয়েছে", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }

        findViewById<LinearLayout>(R.id.tabDash).setOnClickListener { show(0) }
        findViewById<LinearLayout>(R.id.tabChats).setOnClickListener { show(1) }
        findViewById<LinearLayout>(R.id.tabReqs).setOnClickListener { show(2) }
        /* 🔔 নোটিফিকেশনে "💬 চ্যাট" ট্যাবে ফিরে আসার নির্দেশ থাকলে */
        show(if (intent?.getIntExtra("tab", 0) == 1) 1 else 0)

        askNotifPermission()

        /* 🔔 v6.0.3 — ব্যাকগ্রাউন্ড ইনস্ট্যান্ট-নোটিফিকেশন সার্ভিস (অ্যাপ বন্ধ থাকলেও) */
        try {
            val svc = Intent(this, AdminNotifyService::class.java)
            ContextCompat.startForegroundService(this, svc)
        } catch (_: Exception) {
        }
    }

    private fun show(i: Int) {
        curTab = i
        paneDash.visibility = if (i == 0) View.VISIBLE else View.GONE
        paneChats.visibility = if (i == 1) View.VISIBLE else View.GONE
        paneReqs.visibility = if (i == 2) View.VISIBLE else View.GONE
        /* 🛠 (v6.1) ট্যাব-আইকনে রিয়েল ভেক্টর — বাছাই হলে আইকন+টাইটেল নীলচে, নাহলে ধূসর */
        val on = 0xFF8F7BFF.toInt()
        val off = 0xFF8B94B8.toInt()
        findViewById<android.widget.ImageView>(R.id.tabDashIcon).setColorFilter(if (i == 0) on else off)
        findViewById<android.widget.ImageView>(R.id.tabChatsIcon).setColorFilter(if (i == 1) on else off)
        findViewById<android.widget.ImageView>(R.id.tabReqsIcon).setColorFilter(if (i == 2) on else off)
        findViewById<TextView>(R.id.tabDashTitle).setTextColor(if (i == 0) on else off)
        findViewById<TextView>(R.id.tabChatsTitle).setTextColor(if (i == 1) on else off)
        findViewById<TextView>(R.id.tabReqsTitle).setTextColor(if (i == 2) on else off)
        findViewById<TextView>(R.id.tabDashTxt).setTextColor(
            if (i == 0) on else off
        )
        findViewById<TextView>(R.id.tabChatsTxt).setTextColor(
            if (i == 1) on else off
        )
        findViewById<TextView>(R.id.tabReqsTxt).setTextColor(
            if (i == 2) on else off
        )
        if (i == 1) refreshChats()
        if (i == 2) refreshReqs()
    }

    override fun onResume() {
        super.onResume()
        uiVisible = true
        refreshChats()
        refreshReqs()
        ui.postDelayed(poll, 1500L)
    }

    override fun onPause() {
        super.onPause()
        uiVisible = false
        ui.removeCallbacks(poll)
    }

    /* ── 💬 চ্যাট-লিস্ট টাটকা করা ── */
    private fun refreshChats() {
        Thread {
            val fresh = AdminApi.chats()
            runOnUiThread {
                chats.clear()
                chats.addAll(fresh)
                chatAdapter.notifyDataSetChanged()
                paintBadges()
            }
        }.start()
    }

    /* ── 🎬 রিকোয়েস্ট-লিস্ট টাটকা করা (সাথে সাথে অটো-ম্যাচ স্ক্যানও চলে) ── */
    private fun refreshReqs() {
        Thread {
            val fresh = AdminApi.requests()
            runOnUiThread {
                reqs.clear()
                reqs.addAll(fresh)
                reqAdapter.notifyDataSetChanged()
                paintBadges()
            }
        }.start()
    }

    private fun paintBadges() {
        val cu = chats.sumOf { it.unread }
        val cp = reqs.count { it.status == "pending" }
        unreadBadge.visibility = if (cu > 0) View.VISIBLE else View.GONE
        unreadBadge.text = cu.coerceAtMost(99).toString()
        reqBadge.visibility = if (cp > 0) View.VISIBLE else View.GONE
        reqBadge.text = cp.coerceAtMost(99).toString()
    }

    /* ── 🔔 ইউজারের নতুন মেসেজ → নোটিফিকেশন ── */
    private fun notifyNewMsg(n: Int) {
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel("admin_chat", "নতুন মেসেজ", NotificationManager.IMPORTANCE_HIGH)
                )
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) return
            val pi = PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java).putExtra("tab", 1),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            nm.notify(
                900,
                NotificationCompat.Builder(this, "admin_chat")
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("💬 নতুন ইউজার-মেসেজ")
                    .setContentText("মোট $n টা মেসেজ পড়া হয়নি — উত্তর দিয়ে দাও!")
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build()
            )
        } catch (_: Exception) {
        }
    }

    private fun askNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 201
            )
        }
    }

    /* ══════════ 💬 চ্যাট-লিস্টের সারি ══════════ */
    private class ChatRowAdapter(
        val items: List<AdminApi.ChatRow>,
        val onClick: (AdminApi.ChatRow) -> Unit,
        val onClearChat: (String) -> Unit
    ) : RecyclerView.Adapter<ChatRowAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val avatar: TextView = v.findViewById(R.id.chatAvatar)
            val name: TextView = v.findViewById(R.id.chatName)
            val last: TextView = v.findViewById(R.id.chatLast)
            val time: TextView = v.findViewById(R.id.chatTime)
            val badge: TextView = v.findViewById(R.id.chatUnread)
            val btnClear: TextView = v.findViewById(R.id.btnChatClear)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(android.view.LayoutInflater.from(parent.context)
                .inflate(R.layout.item_chat_row, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val c = items[pos]
            h.avatar.text = (c.name.trim().take(1).uppercase() + "").ifBlank { "?" }
            h.name.text = c.name
            h.last.text = when (c.lastType) {
                "img" -> "📷 ছবি"
                /* 🆕 ভয়েসে দৈর্ঘ্যও — 🎤 0:12 */
                "voice" -> if (c.lastDur > 0) "🎤 " + fmtDur(c.lastDur) else "🎤 ভয়েস"
                else -> (if (c.lastFrom == "a") "আপনি: " else "") + c.lastText
            }
            h.time.text = formatTs(c.ts)
            if (c.unread > 0) {
                h.badge.visibility = View.VISIBLE
                h.badge.text = c.unread.coerceAtMost(99).toString()
            } else h.badge.visibility = View.GONE
            h.itemView.setOnClickListener { onClick(c) }
            /* 🗑 v6.0.4 — লিস্টেই এই ইউজারের পুরো চ্যাট খালি (শুধু অ্যাডমিন পারে) */
            h.btnClear.setOnClickListener { onClearChat(c.name) }
        }

        /* 🆕 ফিক্স-প্যাক: ১২-ঘণ্টার টাইম (বাংলাদেশ রীতি — 15:57-এর বদলে 3:57 PM) */
        private fun formatTs(ts: Long): String {
            if (ts <= 0) return ""
            return java.text.SimpleDateFormat("dd MMM h:mm a", java.util.Locale.US)
                .format(java.util.Date(ts))
        }

        /* 🆕 ভয়েস-দৈর্ঘ্য ফরম্যাট — 75 সেকেন্ড = "1:15" */
        private fun fmtDur(s: Int): String {
            val m = s / 60
            val r = s % 60
            return "$m:" + String.format("%02d", r)
        }
    }

    /* ══════════ 🎬 রিকোয়েস্ট-লিস্টের সারি ══════════ */
    private inner class ReqRowAdapter(val items: List<AdminApi.Req>) :
        RecyclerView.Adapter<ReqRowAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val head: TextView = v.findViewById(R.id.reqHead)
            val sub: TextView = v.findViewById(R.id.reqSub)
            val status: TextView = v.findViewById(R.id.reqStatus)
            val btnReply: TextView = v.findViewById(R.id.btnReqReply)
            val btnDone: TextView = v.findViewById(R.id.btnReqDone)
            val btnUndo: TextView = v.findViewById(R.id.btnReqUndo)
            val btnDel: TextView = v.findViewById(R.id.btnReqDel)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(android.view.LayoutInflater.from(parent.context)
                .inflate(R.layout.item_request_admin, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val r = items[pos]
            h.head.text = "👤 " + r.name + "  ·  🎬 " +
                (if (r.status == "done" && r.movieTitle.isNotBlank()) r.movieTitle else r.movie)
            h.sub.text = listOf(
                if (r.year.isNotBlank()) "সাল: " + r.year else "",
                if (r.status == "done" && r.movieTitle.isNotBlank() && r.movieTitle != r.movie)
                    "অনুরোধ: " + r.movie else "",
                if (r.ts > 0) java.text.SimpleDateFormat("dd MMM h:mm a", java.util.Locale.US)
                    .format(java.util.Date(r.ts)) else ""
            ).filter { it.isNotBlank() }.joinToString(" · ")
            if (r.status == "done") {
                h.status.text = if (r.auto) "✅ অটো-ম্যাচ" else "✅ হয়ে গেছে"
                h.status.setBackgroundResource(R.drawable.bg_req_status_done)
                h.status.setTextColor(0xFF7DEFB8.toInt())
                h.btnDone.visibility = View.GONE
                h.btnUndo.visibility = View.VISIBLE
            } else {
                h.status.text = "⏳ চলমান"
                h.status.setBackgroundResource(R.drawable.bg_req_status_pending)
                h.status.setTextColor(0xFFFFC24B.toInt())
                h.btnDone.visibility = View.VISIBLE
                h.btnUndo.visibility = View.GONE
            }
            h.btnDone.setOnClickListener { act(r.id, "done", r, h) }
            h.btnUndo.setOnClickListener { act(r.id, "pending", r, h) }
            h.btnDel.setOnClickListener { act(r.id, "delete", r, h) }
            /* 💬 v6.0.3 — রিকোয়েস্টের পাশেই রিপ্লাই: চ্যাট খুলে যাবে, নাম আগেই জানা
               (ইউজারের অ্যাপে সাথে সাথে নোটিফিকেশন চলে যাবে)
               🆕 ফিক্স-প্যাক: মুভির নামও পাঠানো হয় — উত্তর "আপনার রিকোয়েস্ট মুভির
               আপডেট" হেডলাইনসহ যাবে (ইউজার বুঝবে কোন রিকোয়েস্টের উত্তর) */
            h.btnReply.setOnClickListener {
                val mv = if (r.status == "done" && r.movieTitle.isNotBlank()) r.movieTitle else r.movie
                startActivity(ChatActivity.intent(this@MainActivity, r.name, mv))
            }
        }

        private fun act(id: String, action: String, r: AdminApi.Req, h: VH) {
            h.itemView.isEnabled = false
            Toast.makeText(this@MainActivity, "কাজ করা হচ্ছে…", Toast.LENGTH_SHORT).show()
            Thread {
                AdminApi.requestAct(id, action, r.movieTitle)
                runOnUiThread {
                    h.itemView.isEnabled = true
                    refreshReqs()
                }
            }.start()
        }
    }
}
