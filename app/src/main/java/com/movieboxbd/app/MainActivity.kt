package com.movieboxbd.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 🏠 হোম v6.0.1 — নতুন ডিজাইন (মালিকের নির্দেশ):
 *  ⬆ হেডার: 🅼 আসল লোগো + MovieBoxBD + 🔞 18+ (গেটসহ) + ✈️ + 🔄
 *  🔍 সার্চ-বার: MovieBox-এর মতো — ভেতরে সব-মুভি থেকে র‍্যান্ডম নাম অটো-স্লাইড (২ সেকেন্ড);
 *     সার্চ খুললেই স্লাইড-হওয়া নামটা **প্রথমে** দেখায়, তারপর বাকিগুলো; ছোট/আংশিক
 *     কুয়েরিতেও ("কেজি", "kg") আমাদের লাইব্রেরি থেকে ম্যাচ চলে আসে
 *  🧭 নেভ-চিপ: Home · Movies · Web Series · 🔞 18+ (ওয়েবসাইট চিপের জায়গায়)
 *  🎬💬 হোমের নিচে Movie Request + Admin Chat — **সবসময় লক-হয়ে থাকে**
 */
class MainActivity : AppCompatActivity() {

    /* ── ভিউ ── */
    private lateinit var homeList: RecyclerView
    private lateinit var homePane: View
    private lateinit var homeSpinner: ProgressBar
    private lateinit var homeEmpty: View
    private lateinit var paneGrid: View
    private lateinit var chipsWrap: View
    private lateinit var chips: ChipGroup
    private lateinit var recycler: RecyclerView
    private lateinit var spinner: ProgressBar
    private lateinit var emptyBox: View
    private lateinit var emptyText: TextView
    private lateinit var searchPane: View
    private lateinit var searchInput: EditText
    private lateinit var searchGrid: RecyclerView
    private lateinit var searchSpinner: ProgressBar
    private lateinit var searchEmpty: View
    private lateinit var searchHint: TextView
    private lateinit var actionsBar: View
    private lateinit var noticeBar: View          /* 📣 (v7.2) হোমের নোটিশ-বার — প্যানেল-নিয়ন্ত্রিত */
    private lateinit var noticeText: TextView

    /* ── অবস্থা ── */
    private val items = ArrayList<MovieItem>()
    private val searchItems = ArrayList<MovieItem>()
    private lateinit var adapter: MovieAdapter
    private lateinit var searchAdapter: SearchRowAdapter
    private var currentLabel: String? = null
    private var nextIndex = 1
    private var loading = false
    private var endReached = false
    private var tab = NAV_HOME
    private var homeLoaded = false
    private var homeAdapter: HomeAdapter? = null   /* 🎬 হিরো স্লাইডার থামানো/চালানোর জন্য */

    /* ── 🔍 অটো-স্লাইড সার্চ-হিন্ট (সব-মুভি থেকে র‍্যান্ডম — ঘুরতেই থাকে) ── */
    private var suggests: List<MovieItem> = emptyList()
    private var currentHint: MovieItem? = null     /* 📌 এই মুহূর্তে সার্চ-বারে যেটা দেখাচ্ছে — সার্চ খুললে এটাই প্রথমে */
    private var hintIdx = -1
    private val hintUi = Handler(Looper.getMainLooper())
    private val hintTick = object : Runnable {
        override fun run() {
            rotateHint()
            hintUi.postDelayed(this, 2000L)   /* ⏱ মালিকের নির্দেশ: ২ সেকেন্ড পরপর */
        }
    }

    /* ── 🔍 লাইভ-সার্চ ডিবাউন্স ── */
    private val searchUi = Handler(Looper.getMainLooper())
    private val searchRun = Runnable { doSearch() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        /* ☁️ রিমোট অ্যাড-কনফিগ + পিন-লিস্ট — ক্যাশ আগে, টাটকা ব্যাকগ্রাউন্ডে */
        RemoteAds.loadCached(this)
        RemoteAds.refreshAsync(this)
        Pinned.loadCached(this)

        homePane = findViewById(R.id.homePane)
        homeList = findViewById(R.id.homeList)
        homeSpinner = findViewById(R.id.homeSpinner)
        homeEmpty = findViewById(R.id.homeEmpty)
        paneGrid = findViewById(R.id.paneGrid)
        chipsWrap = findViewById(R.id.chipsWrap)
        chips = findViewById(R.id.chips)
        recycler = findViewById(R.id.recycler)
        spinner = findViewById(R.id.spinner)
        emptyBox = findViewById(R.id.emptyBox)
        emptyText = findViewById(R.id.emptyText)
        searchPane = findViewById(R.id.searchPane)
        searchInput = findViewById(R.id.searchInput)
        searchGrid = findViewById(R.id.searchGrid)
        searchSpinner = findViewById(R.id.searchSpinner)
        searchEmpty = findViewById(R.id.searchEmpty)
        searchHint = findViewById(R.id.searchHint)
        actionsBar = findViewById(R.id.actionsBar)
        /* 📣 (v7.2) নোটিশ-বার — বাঁন্ধুন + প্রথম রেন্ডার (ক্যাশ-করা কনফিগ থেকেই) */
        noticeBar = findViewById(R.id.noticeBar)
        noticeText = findViewById(R.id.noticeText)
        noticeBar.setOnClickListener { openNoticeLink() }
        refreshNoticeBar()

        /* 🅼 MovieBoxBD — "BD" অংশ বেগুনি (নতুন ডিজাইন) */
        findViewById<TextView>(R.id.titleText).text = makeBrandTitle()

        adapter = MovieAdapter(items, blurAdult = true) { openMovie(it) }
        recycler.layoutManager = GridLayoutManager(this, 2)
        recycler.adapter = adapter
        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                val lm = rv.layoutManager as GridLayoutManager
                if (lm.findLastVisibleItemPosition() >= items.size - 4) loadMore()
            }
        })

        /* 🔍 সার্চ-রেজাল্ট — এখন MovieBox-এর মতো লিস্ট-স্টাইল */
        searchAdapter = SearchRowAdapter(searchItems) { openMovie(it) }
        searchGrid.layoutManager = LinearLayoutManager(this)
        searchGrid.adapter = searchAdapter

        homeList.layoutManager = LinearLayoutManager(this)

        /* 💰 ব্যানার-অ্যাড বন্ধ (v6.0) — স্লট লুকানো */
        findViewById<View>(R.id.adBox).visibility = View.GONE

        findViewById<View>(R.id.btnRetry).setOnClickListener { load(true) }
        findViewById<View>(R.id.btnRetryHome).setOnClickListener { loadHome(true) }
        findViewById<View>(R.id.btnRetrySearch).setOnClickListener { doSearch() }

        /* 🔍 সার্চ-বার — ক্লিক করলেই সার্চ-পেজ (হাতে লেখার সুবিধা) */
        findViewById<View>(R.id.searchPill).setOnClickListener { openSearch() }
        findViewById<View>(R.id.searchBtn).setOnClickListener { openSearch() }
        findViewById<ImageButton>(R.id.searchBack).setOnClickListener {
            hideKeyboard()
            showPane(homePane)
            startHint()
        }
        searchInput.setOnEditorActionListener { _, _, _ ->
            searchUi.removeCallbacks(searchRun)
            doSearch()
            hideKeyboard()
            true
        }
        searchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                searchUi.removeCallbacks(searchRun)
                val q = s?.toString()?.trim().orEmpty()
                if (q.isEmpty()) {
                    paintSuggests()   /* লেখা মুছলে আবার সাজেশন */
                } else {
                    searchUi.postDelayed(searchRun, 450L)   /* ⌨️ টাইপ থামলেই অটো-সার্চ */
                }
            }
        })

        /* 🧭 নেভ-চিপস */
        findViewById<TextView>(R.id.navHome).setOnClickListener { pickTab(NAV_HOME) }
        findViewById<TextView>(R.id.navMovies).setOnClickListener { pickTab(NAV_MOVIES) }
        findViewById<TextView>(R.id.navSeries).setOnClickListener { pickTab(NAV_SERIES) }
        /* 🔞 18+ — ওয়েবসাইট চিপের জায়গায়; চাপলেই আগে ১৮+ গেট */
        findViewById<TextView>(R.id.navAdult).setOnClickListener { openAdultGate() }

        /* 🎬💬 নিচের লক-বার — হোমে সবসময় দেখা যায় (মালিকের নির্দেশ v6.0.1) */
        findViewById<View>(R.id.btnMovieRequest).setOnClickListener {
            startActivity(Intent(this, MovieRequestActivity::class.java))
        }
        findViewById<View>(R.id.btnAdminChat).setOnClickListener {
            startActivity(Intent(this, AdminChatActivity::class.java))
        }

        /* ✈️ টেলিগ্রাম চ্যানেল */
        findViewById<ImageButton>(R.id.btnTgIcon).setOnClickListener {
            if (Config.TELEGRAM_URL.isBlank()) return@setOnClickListener
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Config.TELEGRAM_URL)))
                Toast.makeText(this, "টেলিগ্রাম চ্যানেল খুলছে", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
            }
        }
        /* 🕐 (v6.1) দেখা হিস্ট্রি — শেষ ৭ দিনে যা দেখা হয়েছে (রেফারেন্স-অ্যাপের মতো) */
        findViewById<ImageButton>(R.id.btnHistory).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        /* 🔞 হেডারের লাল 18+ ব্যাজ — একই গেট */
        findViewById<TextView>(R.id.btnAdult).setOnClickListener { openAdultGate() }

        /* 🔄 রিলোড — রিফ্রেশে প্লে-ফ্রি-উইন্ডোও শূন্য (v5.3-এর নিয়ম অক্ষত) */
        findViewById<ImageButton>(R.id.btnReload).setOnClickListener {
            Ads.resetPlayerWindows(this)
            Toast.makeText(this, "রিফ্রেশ করা হচ্ছে", Toast.LENGTH_SHORT).show()
            when (tab) {
                NAV_HOME -> { homeLoaded = false; loadHome(true) }
                NAV_MOVIES, NAV_SERIES -> load(true)
            }
        }

        /* 🆕 (v6.5 মালিকের স্ক্রিনশট-ফিক্স) অ্যাপ খুললেই হোম-চিপে হাইলাইট-কালার দেখাবে —
           আগে pickTab না ডাকায় ওপেনে চিপ ধূসরই থাকত, চাপ দিলে তবেই কালার আসত */
        findViewById<TextView>(R.id.navHome).isSelected = true

        showPane(homePane)
        handleOpenExtras(intent)   /* 🔔 নোটিফিকেশন থেকে এলে ১৮+ / চ্যাট / রিকোয়েস্ট */

        askNotificationPermission()
        scheduleUploadCheck()
        loadHome(true)

        /* 📊 অ্যাডমিন প্যানেল: অ্যাপ-ওপেন স্ট্যাট + নতুন আপডেট ব্যানার */
        Stats.appOpen(this)
        checkAppUpdate()
    }

    /* 🅼 "MovieBox" সাদা + "BD" বেগুনি */
    private fun makeBrandTitle(): CharSequence {
        val ss = android.text.SpannableString("MovieBoxBD")
        ss.setSpan(
            android.text.style.ForegroundColorSpan(0xFFB39DFF.toInt()),
            8, 10, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return ss
    }

    /* ── 🧭 ট্যাব-পিক — চিপ-সিলেকশন + পেন-সুইচ ── */
    private fun pickTab(t: Int) {
        tab = t
        findViewById<TextView>(R.id.navHome).isSelected = t == NAV_HOME
        findViewById<TextView>(R.id.navMovies).isSelected = t == NAV_MOVIES
        findViewById<TextView>(R.id.navSeries).isSelected = t == NAV_SERIES
        if (t == NAV_HOME) {
            stopHint()   /* হিন্ট হোমে থাকলেই ঘুরবে */
            showPane(homePane)
            loadHome(false)
            startHint()
        } else {
            currentLabel = if (t == NAV_SERIES) "Web Series" else null
            showPane(paneGrid)
            load(true)
        }
    }

    /* ── 🔞 ১৮+ গেট (হেডার ব্যাজ + নেভ-চিপ দুই জায়গা থেকেই) ── */
    private fun openAdultGate() {
        MaterialAlertDialogBuilder(this)
            .setTitle("18+ Adult Content")
            .setMessage("এই সেকশনে শুধু ১৮ বছরের ঊর্ধ্বেদের জন্য কনটেন্ট আছে।\n\nআপনি কি ১৮ বছর বা তার বেশি বয়সী?")
            .setPositiveButton("হ্যাঁ, আমি ১৮+") { _, _ ->
                startActivity(Intent(this, AdultActivity::class.java))
            }
            .setNegativeButton("না", null)
            .setCancelable(true)
            .show()
    }

    /* 🔔 নোটিফিকেশন/শর্টকাট থেকে এলে — ১৮+ গেট / চ্যাট / রিকোয়েস্ট */
    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleOpenExtras(intent)
    }

    private fun handleOpenExtras(intent: Intent?) {
        if (intent?.getBooleanExtra("open_adult", false) == true) {
            try { intent.removeExtra("open_adult") } catch (_: Exception) {}
            openAdultGate()
        }
        if (intent?.getBooleanExtra("open_chat", false) == true) {
            try { intent.removeExtra("open_chat") } catch (_: Exception) {}
            startActivity(Intent(this, AdminChatActivity::class.java))
        }
        if (intent?.getBooleanExtra("open_request", false) == true) {
            try { intent.removeExtra("open_request") } catch (_: Exception) {}
            startActivity(Intent(this, MovieRequestActivity::class.java))
        }
    }

    /* ── 🚀 অ্যাপ আপডেট — পপআপ + ব্যানার + নোটিফিকেশন (আগের সিস্টেম অক্ষত) ── */
    private fun checkAppUpdate() {
        Thread {
            val info = Updater.fetch() ?: return@Thread
            if (!Updater.isNewer(info)) return@Thread

            if (Updater.hasPermission(this) && !Updater.wasNotified(this, info)) {
                if (Updater.postUpdateNotification(this, info)) {
                    Updater.markNotified(this, info)
                }
            }

            runOnUiThread {
                val banner = findViewById<View>(R.id.updateBanner) ?: return@runOnUiThread
                banner.visibility = View.VISIBLE
                findViewById<TextView>(R.id.updateText).text =
                    "🚀 নতুন ভার্সন ${info.name} এসেছে — ট্যাপ করে আপডেট করো"
                banner.setOnClickListener {
                    openUpdateSheet(info)
                }

                val msg = if (info.msg.isNotBlank()) info.msg
                else "নতুন ভার্সন ${info.name} এসেছে — আপডেট করে সবচেয়ে ভালো অভিজ্ঞতা নাও।"
                MaterialAlertDialogBuilder(this)
                    .setTitle("🚀 নতুন ভার্সন ${info.name} এসেছে!")
                    .setMessage(msg)
                    .setPositiveButton("আপডেট করো") { _, _ ->
                        openUpdateSheet(info)
                    }
                    .setNegativeButton("পরে", null)
                    .setCancelable(true)
                    .show()
            }
        }.start()
    }

    /* 🆕 (v7.8) ফ্রেন্ড-স্টাইল আপডেট-শিট — এক ট্যাপে ইন-অ্যাপ ডাউনলোড-প্রগ্রেস + অটো-ইনস্টলার */
    private fun openUpdateSheet(info: Updater.Info) {
        try {
            startActivity(
                Intent(this, UpdateActivity::class.java)
                    .putExtra("code", info.code)
                    .putExtra("name", info.name)
                    .putExtra("url", info.url)
                    .putExtra("msg", info.msg)
                    .putExtra("ts", info.ts)
            )
        } catch (_: Exception) {
            /* শিট না খুললে আগের এক-ট্যাপ পথই */
            Updater.downloadAndInstall(this, info)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 && grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            checkAppUpdate()
        }
    }

    private fun showPane(pane: View) {
        homePane.visibility = if (pane === homePane) View.VISIBLE else View.GONE
        paneGrid.visibility = if (pane === paneGrid) View.VISIBLE else View.GONE
        searchPane.visibility = if (pane === searchPane) View.VISIBLE else View.GONE
        /* 🎬💬 লক-বার — শুধু হোমেই দেখা যায় (সবসময় নিচে লক) */
        actionsBar.visibility = if (pane === homePane) View.VISIBLE else View.GONE
        if (pane === paneGrid) {
            chipsWrap.visibility =
                if (tab == NAV_SERIES) View.GONE else View.VISIBLE
        }
        if (pane === homePane) startHint() else stopHint()
    }

    /* ── 🔍 সার্চ-পেজ খোলা — স্লাইড-হওয়া নামটা প্রথমে + বাকিগুলো সাজেশন ── */
    private fun openSearch() {
        stopHint()
        searchInput.setText("")
        paintSuggests()
        showPane(searchPane)
        searchInput.post { searchInput.requestFocus() }
        showKeyboard()
    }

    private fun hideKeyboard() {
        try {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(searchInput.windowToken, 0)
        } catch (_: Exception) {
        }
    }

    private fun showKeyboard() {
        try {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showSoftInput(searchInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        } catch (_: Exception) {
        }
    }

    /* ══════════ 🔍 অটো-স্লাইড হিন্ট (সাম্প্রতিক মুভি → ক্লিকে সরাসরি মুভি) ══════════ */

    private fun startHint() {
        hintUi.removeCallbacks(hintTick)
        hintUi.postDelayed(hintTick, 2000L)
    }

    private fun stopHint() {
        hintUi.removeCallbacks(hintTick)
    }

    /** সাজেশন-লিস্ট বসানো — হোম-লোড শেষে ডাকা হয় (৭ দিনের আপলোড, র‍্যান্ডম ঘুরে ঘুরে) */
    private fun setSuggests(list: List<MovieItem>) {
        suggests = list.shuffled()
        hintIdx = -1
        rotateHint(first = true)
    }

    /** ২ সেকেন্ড পরপর পরের নাম — ছোট উপর-থেকে-স্লাইড অ্যানিমেশনসহ */
    private fun rotateHint(first: Boolean = false) {
        if (searchPane.visibility == View.VISIBLE) return   /* সার্চ-পেজ খোলা থাকলে হিন্ট ঘুরবে না */
        if (suggests.isEmpty()) return
        hintIdx = (hintIdx + 1) % suggests.size
        val m = suggests[hintIdx]
        currentHint = m   /* 📌 সার্চ খুললে এই নামটাই লিস্টের প্রথমে বসবে */
        searchHint.animate().cancel()
        if (first) {
            searchHint.text = LangTags.display(m.title, m.labels)
            return
        }
        searchHint.translationY = 28f
        searchHint.alpha = 0f
        searchHint.text = LangTags.display(m.title, m.labels)
        searchHint.animate().translationY(0f).alpha(1f).setDuration(280L).start()
    }

    /* ══════════ 🏠 হোম (হিরো + পিন + রো + 🎬💬 অ্যাকশন-বাটন) ══════════ */

    /* ⚡ v6.7 ফাস্ট-লোড (মালিকের নির্দেশ) — হোম-স্ন্যাপশট:
       শেষ হোম-রেন্ডারের ডেটা JSON ফাইলে জমা থাকে (home_snapshot.json)। অ্যাপ খুললেই
       নেটওয়ার্কের অপেক্ষা ছাড়া পুরো হোম বসে যায়, তারপর নেপথ্যে ফ্রেশ-ডেটা এনে
       বদল থাকলে নীরবে আপডেট করে — ইউজার ঢোকার সাথে সাথেই সবকিছু লোড হয়ে থাকে। */
    private var lastHomeJson: String? = null
    private val HOME_SNAP_TTL_MS = 24L * 3600 * 1000   /* ২৪ ঘণ্টার মধ্যের স্ন্যাপশটই সাথে-সাথে দেখায় */

    private fun homeSnapFile() = java.io.File(filesDir, "home_snapshot.json")

    private class HomeSnap(
        val json: String,
        val fetchedAt: Long,
        val heroes: List<MovieItem>,
        val pins: List<MovieItem>,
        val sections: List<HomeAdapter.Section>,
        val pool: List<MovieItem>
    )

    private fun loadHome(force: Boolean) {
        if (homeLoaded && !force) return
        if (!force) {
            val snap = readHomeSnapshot()
            if (snap != null) {
                lastHomeJson = snap.json
                renderHome(snap.heroes, snap.pins, snap.sections, snap.pool)
                /* নেপথ্যে ফ্রেশ — বদল থাকলে নীরবে বসবে, স্পিনার/অপেক্ষা নেই */
                Thread { loadHomeNet(silent = true) }.start()
                return
            }
        }
        homeSpinner.visibility = View.VISIBLE
        homeEmpty.visibility = View.GONE
        Thread { loadHomeNet(silent = false) }.start()
    }

    /** ⚡ নেটওয়ার্ক থেকে হোম — silent=true মানে স্ন্যাপশট-দেখানোর পরে চুপিচুপি ফ্রেশ
        (স্পিনার নেই; ডেটায় আসল বদল থাকলেই শুধু নতুন করে বসে) */
    private fun loadHomeNet(silent: Boolean) {
        try {
            /* ⚡ সব-ফিড এখন আগেই সমান্তরালে শুরু — আগে p1→p2 শেষ হলে তবেই ৯টা ফিড শুরু হতো
               (দেরি দ্বিগুণ); এখন ৯টা ফিড p1/p2-এর সাথেই চলে, রেন্ডার কয়েক সেকেন্ড আগে হয় */
            var pins: List<Pinned.Pin> = emptyList()
            val tPin = Thread { pins = Pinned.fetchBlocking(this) }
            tPin.start()

            var seriesAll: List<MovieItem> = emptyList()
            val tWs = Thread { seriesAll = labelFeed2("Web Series") }

            /* 🔄 v6.3 — সবশেষে এডিট-হওয়া পোস্টগুলো (হোমের "Recently Updated" রো-র উৎস) */
            var updatedFeed: List<MovieItem> = emptyList()
            val tUp = Thread {
                updatedFeed = try {
                    BloggerApi.loadUpdated(1).items
                } catch (_: Exception) {
                    emptyList()
                }
            }

            var english: List<MovieItem> = emptyList()
            var horror: List<MovieItem> = emptyList()
            var korean: List<MovieItem> = emptyList()
            var anime: List<MovieItem> = emptyList()
            val tEn = Thread { english = labelFeed("English") }
            val tHo = Thread { horror = labelFeed("Horror") }
            val tKo = Thread { korean = labelFeed("Korean") }
            val tAn = Thread { anime = labelFeed("Anime") }
            var banglaFeed: List<MovieItem> = emptyList()
            var dubFeed: List<MovieItem> = emptyList()
            val tBl = Thread { banglaFeed = labelFeed(Config.BANGLA_MAIN_LABEL) }
            val tDb = Thread { dubFeed = labelFeed(Config.BANGLA_DUB_QUERY) }
            tEn.start(); tHo.start(); tKo.start(); tAn.start(); tBl.start(); tDb.start()
            tWs.start(); tUp.start()

            /* মূল লিস্ট — p2-এর স্টার্ট-ইনডেক্স p1-এর সাইজের ওপর নির্ভর করে, তাই এ দুটো
               একের পর এক (তবে বাকি ফিডগুলোর সাথে সমান্তরালেই চলে) */
            val p1 = BloggerApi.load(null, null, 1)
            val p2 = try { BloggerApi.load(null, null, 1 + p1.items.size) } catch (_: Exception) { FeedPage(emptyList(), 0) }
            val all = ArrayList(p1.items)
            all.addAll(p2.items)

            /* 🔍 সার্চ-হিন্টের পুল (v6.0.1 — মালিকের নির্দেশ): ৭ দিনের সীমাবদ্ধতা বাদ!
               ব্লগের **সব মুভির ভেতর থেকে র‍্যান্ডম** এক পেজ টেনে নেয় —
               রিলোড/প্রতিবার হোম-লোডে নতুন জায়গা থেকে, তাই নামগুলো ঘুরতেই থাকে
               ⚡ এই ফেচটাও এখন বাকি ফিডগুলোর সাথে সমান্তরালে (আগে সব-জয়েনের পরে সিরিয়াল
               চলত — রেন্ডার দেরিতে ফেলত) */
            val pool = ArrayList<MovieItem>()
            val tPool = Thread {
                try {
                    val total = maxOf(p1.total, all.size)
                    if (total > 10) {
                        val rnd = java.util.Random()
                        val start = 1 + rnd.nextInt(total - 9)   /* 1 .. total-9 → পেজ পুরোটা ব্লগের ভেতরে থাকে */
                        pool.addAll(BloggerApi.load(null, null, start).items)
                    }
                } catch (_: Exception) {
                }
                pool.removeAll { BloggerApi.isAdult(it) }        /* 🔞 সাজেশনে ১৮+ নেই */
            }
            tPool.start()

            tEn.join(8000); tHo.join(8000); tKo.join(8000); tAn.join(8000)
            tBl.join(8000); tDb.join(8000); tWs.join(8000); tPin.join(8000)
            tUp.join(8000); tPool.join(8000)
            val heroes = all.filter { !BloggerApi.isAdult(it) }.take(4)   /* 🎬 হিরো — সর্বশেষ ৪টা (এডাল্ট বাদ) */

                val series = if (seriesAll.size >= 4) seriesAll
                             else all.filter { BloggerApi.isWebSeries(it.title, it.labels) }
                val hindi = all.filter { !BloggerApi.isWebSeries(it.title, it.labels) &&
                        it.labels.any { l -> l.equals("Hindi", true) || l.equals("Hindi Dubbed", true) } }
                val bangla = (banglaFeed.filter { !BloggerApi.isWebSeries(it.title, it.labels) } +
                        all.filter { !BloggerApi.isWebSeries(it.title, it.labels) &&
                        it.labels.any { l -> Config.BANGLA_LABELS.any { b -> l.equals(b, true) } } })
                    .distinctBy { it.permalink }
                val dub = (dubFeed + all.filter { it.labels.any { l ->
                        Config.BANGLA_DUB_LABELS.any { b -> l.equals(b, true) } } })
                    .distinctBy { it.permalink }

                /* 📌 পিন রিজলভ — pid দিয়ে; না পেলে টাইটেল-সার্চ; কোনোভাবেই না পেলে স্কিপ */
                var pinnedRows: List<MovieItem> = emptyList()
                if (pins.isNotEmpty()) {
                    val byPid = HashMap<String, MovieItem>()
                    fun reg(l: List<MovieItem>) {
                        for (m in l) if (m.pid.isNotBlank()) byPid[m.pid] = m
                    }
                    reg(all); reg(seriesAll); reg(banglaFeed); reg(dubFeed)
                    reg(english); reg(horror); reg(korean); reg(anime)
                    val missing = pins.filter { byPid[it.pid] == null }
                    val found = HashMap<String, MovieItem>()
                    if (missing.isNotEmpty()) {
                        val ths = missing.map { p ->
                            Thread {
                                try {
                                    val pg = BloggerApi.load(null, p.title, 1)
                                    var hit = pg.items.firstOrNull { it.pid == p.pid }
                                    if (hit == null) {
                                        val want = normTitle(p.title)
                                        hit = pg.items.firstOrNull { normTitle(it.title) == want }
                                    }
                                    if (hit != null) synchronized(found) { found[p.pid] = hit }
                                } catch (_: Exception) {
                                }
                            }
                        }
                        ths.forEach { it.start() }
                        ths.forEach { it.join(9000) }
                    }
                    val seenPin = HashSet<String>()
                    pinnedRows = pins.mapNotNull { byPid[it.pid] ?: found[it.pid] }
                        .filter { it.permalink.isNotBlank() && seenPin.add(it.permalink) }
                        .take(10)
                }

                /* 🏠 সেকশন — "Recently Uploaded" এখন র‍্যাঙ্ক-ব্যাজসহ + View All (নতুন ডিজাইন) */
                val sections = ArrayList<HomeAdapter.Section>()
                sections.add(HomeAdapter.Section("Recently Uploaded", all.take(10), ranked = true, viewAll = true))

                /* 🔄 (v6.3) "Recently Updated" — পুরনো পোস্টে নতুন এপিসোড/লিংক যোগ হলে
                   মুভিটা এখানে ওঠে; পোস্টারে ছোট কমলা "আপডেট" ব্যাজও বসে (ব্যাজ-লজিক
                   HomeAdapter-এর রো-গুলোতে, UpdateTracker.isFresh দিয়ে) */
                val freshPids = UpdateTracker.freshPids(this)
                if (freshPids.isNotEmpty()) {
                    val upd = updatedFeed.filter { it.pid.isNotBlank() && it.pid in freshPids }
                        .distinctBy { it.pid }.take(10)
                    if (upd.isNotEmpty()) {
                        sections.add(HomeAdapter.Section("🔄 Recently Updated", upd))
                    }
                }
                if (series.isNotEmpty()) sections.add(HomeAdapter.Section("Web Series", series, viewAll = true))
                if (bangla.isNotEmpty()) sections.add(HomeAdapter.Section("🎬 বাংলা মুভি", bangla.take(10), viewAll = true))
                if (dub.isNotEmpty()) sections.add(HomeAdapter.Section("🎙️ বাংলা ডাব", dub.take(10), viewAll = true))
                if (hindi.isNotEmpty()) sections.add(HomeAdapter.Section("Hindi Movies", hindi.take(10), viewAll = true))
                if (english.isNotEmpty()) sections.add(HomeAdapter.Section("English Movies", english.take(10)))
                if (horror.isNotEmpty()) sections.add(HomeAdapter.Section("Horror Movies", horror.take(10)))
                if (korean.isNotEmpty()) sections.add(HomeAdapter.Section("Korean Movies", korean.take(10)))
                if (anime.isNotEmpty()) sections.add(HomeAdapter.Section("Anime", anime.take(10)))

                /* ⚡ v6.7 স্ন্যাপশট সেভ — পরের অ্যাপ-ওপেনে হোম সাথে সাথেই বসবে */
                val snapJson = buildHomeSnapshotJson(heroes, pinnedRows, sections, pool)
                try { homeSnapFile().writeText(snapJson) } catch (_: Exception) { }

                if (!silent || snapJson != lastHomeJson) {
                    runOnUiThread {
                        lastHomeJson = snapJson
                        renderHome(heroes, pinnedRows, sections, pool)
                    }
                }
            } catch (e: Exception) {
                if (!silent) {
                    runOnUiThread {
                        homeSpinner.visibility = View.GONE
                        if (!homeLoaded) homeEmpty.visibility = View.VISIBLE
                    }
                }
            }
    }

    /* ══════════ ⚡ v6.7 হোম-রেন্ডার + স্ন্যাপশট হেল্পার ══════════ */

    private fun renderHome(
        heroes: List<MovieItem>,
        pins: List<MovieItem>,
        sections: List<HomeAdapter.Section>,
        pool: List<MovieItem>
    ) {
        homeSpinner.visibility = View.GONE
        homeLoaded = true
        homeAdapter?.pauseHero()
        homeAdapter = HomeAdapter(
            heroes, pins, sections,
            { openMovie(it) },
            { label -> goViewAll(label) }
        )
        homeList.adapter = homeAdapter
        if (heroes.isEmpty() && sections.isEmpty()) homeEmpty.visibility = View.VISIBLE
        else homeEmpty.visibility = View.GONE
        /* 🔍 সার্চ-বারের অটো-স্লাইড + সার্চ-পেজের সাজেশন — একই র‍্যান্ডম পুল */
        setSuggests(pool)
        paintSuggests()
    }

    /** MovieItem → JSON (লিংকসহ — স্ন্যাপশট-মুভিও ডিটেইল-পেজে পুরো প্লে/ডাউনলোড দেখাক) */
    private fun miJson(m: MovieItem): JSONObject {
        val o = JSONObject()
        o.put("t", m.title)
        o.put("u", m.permalink)
        o.put("p", m.poster ?: "")
        o.put("d", m.date)
        o.put("id", m.pid)
        val lb = JSONArray()
        m.labels.forEach { lb.put(it) }
        o.put("lb", lb)
        val lk = JSONArray()
        for (l in m.links) {
            val lo = JSONObject()
            lo.put("n", l.name)
            lo.put("s", l.streamUrl)
            lo.put("pg", l.pageUrl)
            lo.put("tg", l.tgUrl)
            lk.put(lo)
        }
        o.put("lk", lk)
        return o
    }

    private fun miFromJson(o: JSONObject): MovieItem {
        val lb = ArrayList<String>()
        (o.optJSONArray("lb") ?: JSONArray()).let { a ->
            for (j in 0 until a.length()) lb.add(a.optString(j))
        }
        val lk = ArrayList<MediaLink>()
        (o.optJSONArray("lk") ?: JSONArray()).let { a ->
            for (j in 0 until a.length()) {
                val lo = a.getJSONObject(j)
                lk.add(MediaLink(lo.optString("n"), lo.optString("s"), lo.optString("pg"), lo.optString("tg")))
            }
        }
        return MovieItem(
            o.optString("t"), o.optString("u"),
            o.optString("p").ifEmpty { null }, lb, o.optString("d"), lk, o.optString("id")
        )
    }

    private fun miArr(items: List<MovieItem>): JSONArray {
        val a = JSONArray()
        items.forEach { a.put(miJson(it)) }
        return a
    }

    private fun buildHomeSnapshotJson(
        heroes: List<MovieItem>,
        pins: List<MovieItem>,
        sections: List<HomeAdapter.Section>,
        pool: List<MovieItem>
    ): String {
        val root = JSONObject()
        root.put("ts", System.currentTimeMillis())
        root.put("heroes", miArr(heroes))
        root.put("pins", miArr(pins))
        root.put("pool", miArr(pool))
        val secs = JSONArray()
        for (sec in sections) {
            val o = JSONObject()
            o.put("title", sec.title)
            o.put("ranked", sec.ranked)
            o.put("viewAll", sec.viewAll)
            o.put("items", miArr(sec.items))
            secs.put(o)
        }
        root.put("sections", secs)
        return root.toString()
    }

    private fun readHomeSnapshot(): HomeSnap? {
        return try {
            val f = homeSnapFile()
            if (!f.exists()) return null
            val json = f.readText()
            val root = JSONObject(json)
            if (System.currentTimeMillis() - root.optLong("ts", 0L) > HOME_SNAP_TTL_MS) return null
            fun items(name: String): List<MovieItem> {
                val a = root.optJSONArray(name) ?: JSONArray()
                val out = ArrayList<MovieItem>(a.length())
                for (i in 0 until a.length()) out.add(miFromJson(a.getJSONObject(i)))
                return out
            }
            val secs = ArrayList<HomeAdapter.Section>()
            val sa = root.optJSONArray("sections") ?: JSONArray()
            for (i in 0 until sa.length()) {
                val o = sa.getJSONObject(i)
                val a = o.optJSONArray("items") ?: JSONArray()
                val its = ArrayList<MovieItem>(a.length())
                for (j in 0 until a.length()) its.add(miFromJson(a.getJSONObject(j)))
                if (its.isNotEmpty()) secs.add(HomeAdapter.Section(o.optString("title"), its, o.optBoolean("ranked"), o.optBoolean("viewAll")))
            }
            val h = items("heroes")
            val p = items("pins")
            val pl = items("pool")
            if (h.isEmpty() || secs.isEmpty()) null
            else HomeSnap(json, root.optLong("ts", 0L), h, p, secs, pl)
        } catch (_: Exception) {
            null
        }
    }

    /** "View All →" — Recently Uploaded / বাংলা / হিন্দি রো-র সবগুলো মুভি-গ্রিডে খুলবে */
    private fun goViewAll(label: String) {
        when {
            label.startsWith("Web Series") -> pickTab(NAV_SERIES)
            label.startsWith("🎬 বাংলা") -> { pickTab(NAV_MOVIES); currentLabel = Config.BANGLA_MAIN_LABEL; load(true) }
            label.startsWith("🎙️ বাংলা") -> { pickTab(NAV_MOVIES); currentLabel = Config.BANGLA_DUB_QUERY; load(true) }
            label.startsWith("Hindi") -> { pickTab(NAV_MOVIES); currentLabel = "Hindi"; load(true) }
            label.startsWith("English") -> { pickTab(NAV_MOVIES); currentLabel = "English"; load(true) }
            label.startsWith("Horror") -> { pickTab(NAV_MOVIES); currentLabel = "Horror"; load(true) }
            label.startsWith("Korean") -> { pickTab(NAV_MOVIES); currentLabel = "Korean"; load(true) }
            label.startsWith("Anime") -> { pickTab(NAV_MOVIES); currentLabel = "Anime"; load(true) }
            else -> pickTab(NAV_MOVIES)
        }
    }

    /* 📌 টাইটেল-ম্যাচিং — ছোট হাতের + শুধু অক্ষর/সংখ্যা/বাংলা */
    private fun normTitle(s: String): String =
        s.lowercase().replace(Regex("[^0-9a-z\\u0980-\\u09FF]+"), " ").trim()

    /** 🏷️ এক লেবেলের সর্বশেষ পোস্টগুলা (হোম সেকশনের জন্য) */
    private fun labelFeed(label: String): List<MovieItem> = try {
        BloggerApi.load(label, null, 1).items
    } catch (_: Exception) {
        emptyList()
    }

    /** 🏷️ এক লেবেলের ২ পেজ পর্যন্ত পোস্ট (ওয়েব সিরিজের ফুল-লিস্টের জন্য) */
    private fun labelFeed2(label: String): List<MovieItem> = try {
        val p1 = BloggerApi.load(label, null, 1)
        val out = ArrayList(p1.items)
        try {
            val p2 = BloggerApi.load(label, null, 1 + p1.items.size)
            out.addAll(p2.items)
        } catch (_: Exception) {}
        out
    } catch (_: Exception) {
        emptyList()
    }

    /* ══════════ 🔍 সার্চ-পেজের সাজেশন (খালি লেখা হলে) ══════════
       📌 MovieBox-এর নিয়ম (v6.0.1): সার্চ-বারে যে নামটা স্লাইড হচ্ছিল — সেটাই
       লিস্টের **প্রথমে**, তারপর বাকি র‍্যান্ডম মুভিগুলো */
    private fun paintSuggests() {
        searchUi.removeCallbacks(searchRun)
        searchEmpty.visibility = View.GONE
        findViewById<View>(R.id.btnRetrySearch).visibility = View.GONE
        searchItems.clear()
        currentHint?.let { searchItems.add(it) }
        for (m in suggests.shuffled()) {
            if (searchItems.size >= 15) break
            if (currentHint != null && m.pid == currentHint?.pid) continue
            searchItems.add(m)
        }
        searchAdapter.notifyDataSetChanged()
    }

    /* ══════════ 🔍 লাইভ-সার্চ — লিখলেই লিস্ট চলে আসে (MovieBox-এর মতো) ══════════ */

    private fun doSearch() {
        val q = searchInput.text?.toString()?.trim().orEmpty()
        if (q.isEmpty()) {
            paintSuggests()
            return
        }
        searchSpinner.visibility = View.VISIBLE
        searchEmpty.visibility = View.GONE
        findViewById<View>(R.id.btnRetrySearch).visibility = View.GONE
        Thread {
            try {
                /* ① Blogger-এর ফুল-টেক্সট সার্চ */
                val page = BloggerApi.load(null, q, 1)
                var results = page.items

                /* ② ছোট/আংশিক কুয়েরি ("কেজি", "kg", "পার") — Blogger খুঁজে না পেলে
                   আমাদের লাইব্রেরির ৩ পেজ টেনে ক্লায়েন্ট-সাইডে টুকরো-ম্যাচ */
                if (results.size < 3) {
                    try {
                        val p1 = BloggerApi.load(null, null, 1)
                        val all = ArrayList(p1.items)
                        try { all.addAll(BloggerApi.load(null, null, 1 + p1.items.size).items) } catch (_: Exception) {}
                        try { all.addAll(BloggerApi.load(null, null, 1 + all.size).items) } catch (_: Exception) {}
                        val nq = normTitle(q)
                        val nqs = nq.replace(" ", "")
                        val extra = all.filter { m ->
                            val nt = normTitle(m.title)
                            nt.contains(nq) || (nqs.length >= 2 && nt.replace(" ", "").contains(nqs))
                        }
                        results = (results + extra).distinctBy { it.pid }
                    } catch (_: Exception) {
                    }
                }

                runOnUiThread {
                    searchSpinner.visibility = View.GONE
                    searchItems.clear()
                    searchItems.addAll(results)   /* 🔞 সার্চেও এডাল্ট আসবে — ঝাপসা + পপআপ গেট */
                    searchAdapter.notifyDataSetChanged()
                    if (searchItems.isEmpty()) searchEmpty.visibility = View.VISIBLE
                }
            } catch (e: Exception) {
                runOnUiThread {
                    searchSpinner.visibility = View.GONE
                    searchEmpty.visibility = View.VISIBLE
                    findViewById<View>(R.id.btnRetrySearch).visibility = View.VISIBLE
                }
            }
        }.start()
    }

    /* ══════════ 🎬 মুভি / 📺 ওয়েব সিরিজ গ্রিড ══════════ */

    private fun buildChips() {
        chips.removeAllViews()
        val names = ArrayList<String>()
        if (tab == NAV_SERIES) {
            names.add("Web Series")
            for (l in Config.WEB_SERIES_LABELS) if (!names.contains(l)) names.add(l)
        } else {
            names.add("All")
            for (l in Config.CATEGORY_LABELS) {
                if (!names.contains(l)) names.add(l)
            }
            /* 🎙️ (v4.3) বাংলা ডাব চিপ — "Bangla" চিপের ঠিক আগে */
            val bd = names.indexOfFirst { it.equals("Bangla", true) }
            if (bd >= 0) names.add(bd, Config.BANGLA_DUB_TAB_NAME) else names.add(Config.BANGLA_DUB_TAB_NAME)
        }
        for (name in names) {
            val chip = Chip(this)
            chip.text = if (name.equals("Bangla", true)) Config.BANGLA_TAB_NAME else name
            chip.isCheckable = true
            val isAll = name == "All" || name == "Web Series"
            val query = when {
                isAll -> if (tab == NAV_SERIES) "Web Series" else null
                name == Config.BANGLA_DUB_TAB_NAME -> Config.BANGLA_DUB_QUERY
                name.equals("Bangla", true) -> Config.BANGLA_MAIN_LABEL
                else -> name
            }
            chip.isChecked = when {
                tab == NAV_SERIES -> name == "Web Series" && currentLabel == "Web Series"
                isAll -> currentLabel == null
                else -> query == currentLabel
            }
            chip.setOnClickListener {
                currentLabel = query
                buildChips()
                load(true)
            }
            chips.addView(chip)
        }
    }

    private fun load(reset: Boolean) {
        if (loading || tab == NAV_HOME) return
        if (reset) {
            items.clear()
            adapter.notifyDataSetChanged()
            nextIndex = 1
            endReached = false
            buildChips()
        }
        loading = true
        spinner.visibility = View.VISIBLE
        emptyBox.visibility = View.GONE

        val label = currentLabel
        val start = nextIndex
        Thread {
            try {
                val page = BloggerApi.load(label, null, start)
                runOnUiThread {
                    loading = false
                    spinner.visibility = View.GONE
                    val fetched = page.items.size
                    items.addAll(page.items)   /* 🔞 এডাল্ট আর ডিলিট হয় না — ঝাপসা কার্ড + ১৮+ ব্যাজ */
                    nextIndex = start + fetched
                    if (fetched < 20) endReached = true
                    adapter.notifyDataSetChanged()
                    if (items.isEmpty()) {
                        emptyBox.visibility = View.VISIBLE
                        emptyText.text = "😕 কোনো মুভি লোড হয়নি"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    loading = false
                    spinner.visibility = View.GONE
                    if (items.isEmpty()) {
                        emptyBox.visibility = View.VISIBLE
                        emptyText.text = "📡 ইন্টারনেট সমস্যা — আবার চেষ্টা করো"
                    } else {
                        Toast.makeText(this, "লোডিং ব্যর্থ — আবার চেষ্টা করো", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }.start()
    }

    private fun loadMore() {
        if (loading || endReached || items.isEmpty() || tab == NAV_HOME) return
        load(false)
    }

    /* ── 🎬 মুভি-ক্লিক — এডাল্টে আগে ১৮+ পপআপ (আগের নিয়ম অক্ষত) ── */
    private fun openMovie(m: MovieItem) {
        if (BloggerApi.isAdult(m)) {
            MaterialAlertDialogBuilder(this)
                .setTitle("18+ Adult Content")
                .setMessage("এই কনটেন্ট শুধুমাত্র ১৮ বছর বা তার বেশি বয়সীদের জন্য।\n\nআপনি কি ১৮ বছর পার করেছেন?")
                .setPositiveButton("হ্যাঁ, আমি ১৮+") { _, _ ->
                    Ads.maybePosterAd(this, true)
                    startActivity(DetailActivity.intent(this, m))
                }
                .setNegativeButton("না", null)
                .setCancelable(true)
                .show()
            return
        }
        Ads.maybePosterAd(this, false)
        startActivity(DetailActivity.intent(this, m))
    }

    /* ══════════ 🔔 নোটিফিকেশন ══════════ */

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101
            )
        }
    }

    private fun scheduleUploadCheck() {
        try {
            val wm = WorkManager.getInstance(this)
            wm.enqueueUniquePeriodicWork(
                "mbx_upload_check",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequest.Builder(UploadCheckWorker::class.java, 15, TimeUnit.MINUTES).build()
            )
            wm.enqueueUniqueWork(
                "mbx_upload_now",
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequest.Builder(UploadCheckWorker::class.java).build()
            )
        } catch (_: Exception) {
        }
    }

    /* 💓 লাইভ হার্টবিট — ১ মিনিট পরপর */
    private val beatUi = Handler(Looper.getMainLooper())
    private val beatTick = object : Runnable {
        override fun run() {
            Stats.beat(this@MainActivity)
            beatUi.postDelayed(this, 60_000L)
        }
    }

    /* ── 📣 (v7.3) নোটিশ-বার — প্যানেল থেকে অন/অফ + মেসেজ + লিঙ্ক ──
       স্ট্যাটিক (মালিকের নির্দেশ: স্লাইডার নয়, লেখা এক জায়গায় থাকবে) —
       লম্বা মেসেজ ২-লাইনে পুরোটা দেখা যায়; লিঙ্ক দিলে ট্যাপেই খোলে
       (টেলিগ্রাম t.me লিঙ্ক হলে টেলিগ্রাম-অ্যাপ, না হলে ব্রাউজার)।
       প্যানেলে অফ বা মেসেজ খালি = বার হোম থেকে উঠে যায়। */
    private fun refreshNoticeBar() {
        try {
            val on = RemoteAds.noticeOn()
            noticeBar.visibility = if (on) View.VISIBLE else View.GONE
            if (on) {
                noticeText.text = RemoteAds.noticeText()
            }
        } catch (_: Exception) {
        }
    }

    private fun openNoticeLink() {
        val link = RemoteAds.noticeLink().trim()
        if (link.isBlank()) return
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(link))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
    }

    override fun onResume() {
        super.onResume()
        FloatPlayer.reattach(this)
        /* 🪟 (v6.9) মিনি-উইন্ডো → ফুলস্ক্রিন → ব্যাক দিয়ে হোমে ফিরে এলে — হস্তান্তর-করা
           প্লেয়ার হোমেই মিনি-উইন্ডো হয়ে বসে (অদৃশ্য-অডিও জম্বি বন্ধ);
           ডিটেইল-পেজের ব্যাক হলে ডিটেইলের onResume আগেই নিয়ে নেয় — এখানে তখন কিছু হয় না */
        FloatPlayer.restoreToWindow(this)
        Stats.beat(this)
        beatUi.removeCallbacks(beatTick)
        beatUi.postDelayed(beatTick, 60_000L)
        homeAdapter?.resumeHero()
        if (tab == NAV_HOME) startHint()
        /* 📣 (v7.2) প্যানেলে নোটিশ বদলালে হোমে ফিরতেই সেটা বসে */
        refreshNoticeBar()
        /* 🛡 ফিক্স-প্যাক (মালিকের অভিযোগ: প্যানেলে অ্যাড-সেটিং বদলালে অ্যাপে আসতে
           অনেক লেট হতো — আগে শুধু onCreate-এ টানা হতো) — হোমে ফিরলেই টাটকা
           অ্যাড-কনফিগ টানি: গেট-সেকেন্ড/কুলডাউন/মিনি-ব্রাউজার-সুইচ সব সেকেন্ডেই সেম */
        RemoteAds.refreshAsync(this)
    }

    override fun onPause() {
        super.onPause()
        beatUi.removeCallbacks(beatTick)
        stopHint()
        homeAdapter?.pauseHero()
    }

    override fun onDestroy() {
        FloatPlayer.onHostDestroyed(this)
        super.onDestroy()
    }

    companion object {
        const val NAV_HOME = 1
        const val NAV_MOVIES = 2
        const val NAV_SERIES = 3
    }
}
