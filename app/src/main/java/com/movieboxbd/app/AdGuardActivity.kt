package com.movieboxbd.app

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.View
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/**
 * 🛡 AdGuard — ইন-অ্যাপ অ্যাড-স্ক্রিন (v6.9 "Always-Show" ইঞ্জিন, মালিকের নির্দেশ):
 *
 *  💰 মালিকের শেষ নির্দেশ — "ক্লিক করলেই অ্যাড চলে আসবে; ১০০/১০০০ বার ক্লিক করলেও অ্যাড
 *     আসবে; ১০ সেকেন্ডের মধ্যে লোড; সাদা পেজ কখনোই দেখা যাবে না; 'আবার দেখুন / বাতিল'
 *     জাতীয় কোনো লেখা আসবে না; লোডিং-পেজ লাগবে না"। এই ইঞ্জিন ঠিক সেটাই করে:
 *
 *  ① 🎨 সাদা পেজ এখন অসম্ভব — ওয়েবভিউর নিজের ব্যাকগ্রাউন্ডই এখন অ্যাপের ডার্ক রং
 *     (#0A0F18)। অ্যাড-পেজ রেন্ডার হওয়ার আগে যা-ই হোক, স্ক্রিনে সাদা নয় — ডার্ক
 *     ব্র্যান্ড-এরিয়া দেখা যায়; অ্যাড এসে সেখানেই বসে (ক্রোম-এর মতো: নতুন পেজ
 *     আঁকা না হওয়া পর্যন্ত পুরনো/ডার্ক ক্যানভাসই থাকে)।
 *  ② 🔍 কনটেন্ট-ভেরিফাইড ঘড়ি — পেজ লোড শেষ হলে ভেতরে JS-প্রোব চলে (৭০০ms পরপর ৪ বার):
 *     সত্যিই কনটেন্ট আছে → ঘড়ি। খালি-শেল (সাদা/ফাঁকা) → অন্য লিংকে অটো-রোটেশন।
 *     আগে প্রথম প্রোবেই রায় হতো — ধীর অ্যাড-পেজ ভুল করে "খালি" গণ্য হয়ে রোটেট হতো;
 *     এখন ৪ বার সুযোগ — আসল অ্যাড কখনো ভুলে বাদ পড়ে না।
 *  ③ ⏱ ≤১০ সেকেন্ড — প্রতি লিংকের টাইমআউট ৮ সেকেন্ড; মোট রোটেশন-বাজেট ১৫ সেকেন্ড।
 *     বাজেট শেষেও কিছু এলে গ্রেস-ঘড়ি (রিকোয়েস্ট নেটওয়ার্কে গেছেই) — ইউজার আটকায় না।
 *     গ্রেস-ঘড়ি চলাকালীনও অ্যাড এলে চোখের সামনে বসে (রিয়েল ইমপ্রেশন)।
 *  ④ 🚫 ফেইল-বক্স সম্পূর্ণ বাদ — "অ্যাড লোড হয়নি / আবার চেষ্টা করো" স্ক্রিন আর নেইই।
 *     সব ব্যর্থতার শেষ গন্তব্য এখন গ্রেস-কাউন্টডাউন — কোনো প্রম্পট নেই, কেউ আটকায় না।
 *  ⑤ 🌐 ক্রোম-মতো মিনি-ব্রাউজার — শুধু এন্ট্রি-লিংক নয়, পেজের ভেতরের সব ডকুমেন্ট
 *     রিকোয়েস্ট (মূল-পেজ + অ্যাড-iframe-সহ) এখন ক্লিন-প্রক্সি দিয়ে যায়: X-Requested-With
 *     হেডার ছাড়া, কুকি-জার বহন করে, রিডাইরেক্ট-চেইন ফলো করে। অ্যাড-নেটওয়ার্ক আর
 *     ওয়েবভিউ-অ্যাপ চিনতে পারে না — ১৮+ অ্যাডসহ সব অ্যাড ক্রোমের মতোই আসে।
 *     (স্ট্যাটিক রিসোর্স যেমন ছবি/স্ক্রিপ্ট স্বাভাবিক নিয়মেই লোড হয়; ঘড়ি চলা অবস্থায়
 *     প্রক্সি বন্ধ — ব্যাকএন্ড/নেটওয়ার্ক চাপ বাঁচে।)
 *  ⑥ 🍭 ফ্রেশ-আইডেন্টিটি অক্ষত — প্রতি লিংক-লোডের আগে কুকি + DOM-স্টোরেজ + ক্যাশ মুছে
 *     ভিন্ন Chrome-UA (ফ্রিকোয়েন্সি-ক্যাপ বাইপাস) + ইউনিক cb= ট্যাগ।
 *
 *  আগের নিয়ম অক্ষত: Ad-বার (Ad ব্যাজ + লোগো + MovieBoxBD.xyz + "Close in Ns" + ✕),
 *  স্ক্রিন লুকালে ঘড়ি থামে, ✕/ব্যাকে আগে গেলে জমা-সেকেন্ড শূন্য, নরমাল/১৮+ লিংক-পুল
 *  কখনো মেশে না, জীবিত স্ক্রিনে দ্বিতীয় অ্যাড-স্ক্রিন খোলে না।
 */
class AdGuardActivity : AppCompatActivity() {

    private val ui = Handler(Looper.getMainLooper())
    private var remainMs = 0L
    private var started = false          /* কাউন্টডাউন একবারই শুরু হয় */
    private var progressNow = 0          /* লোড-প্রগ্রেস (0–100) */
    private var contentOk = false        /* 🔍 প্রোব নিশ্চিত করেছে — পেজে সত্যিই কনটেন্ট আছে */
    private var probesLeft = 0           /* 🔍 এই পেজে আর কতবার প্রোব করা যাবে */
    private var finishedOk = false       /* মূল-পেজের লোড শেষ হয়েছে (এরর-পেজ নয়) */
    private var finishedAt = 0L          /* লোড-শেষের সময় (স্থির-যাচাইয়ে লাগবে) */
    private var attempts = 0             /* 🔄 কয়টা লিংকে চেষ্টা হলো (১ম = মূল লিংক) */
    private var startedAtMs = 0L         /* ⏱ এই অ্যাড-স্ক্রিন মোট কবে খুললো (রোটেশন-বাজেট) */
    private var loadAt = 0L              /* এই লিঙ্ক কবে লোড শুরু হলো (টাইমআউট-যাচাই) */
    private var lastRotateAt = 0L        /* দুই-কলব্যাক ডিবাউন্স — একই ফেইলে একবারই রোটেশন */
    private var failedUrl: String? = null /* যে লিঙ্কে লোড-ফেইল — ওই এরর-পেজের onPageFinished ঘড়ি চালু করবে না */
    private var currentUrl: String? = null
    private var adult = false
    /* 🆕 (v7.0) দুই-ধাপ লোডার — প্রতি লিঙ্কে আগে নেটিভ (WebView স্বাভাবিক নিয়মে — ক্রোমের
       মতোই সব JS চলে), খালি এলে সেই লিঙ্ক আবার ক্লিন-প্রক্সি দিয়ে (X-Requested-With ছাড়া)।
       দুই-ই ফেল হলে পুলের পরের লিঙ্ক — এভাবেই অ্যাড কখনো ফাঁকা থাকে না। */
    private var useProxy = false
    private val triedLinks = HashSet<String>()   /* এই স্ক্রিন-সেশনে যেগুলো ব্যর্থ হয়েছে — আর ফেরে না */
    private var cleanUa: String = ""     /* ক্লিন-প্রক্সির ক্রোম-মতো UA */
    private var pm: PowerManager? = null /* স্ক্রিন-অন/অফ যাচাই */
    private val uaRnd = java.util.Random()   /* 🎭 UA-রোলেটের সিড */
    /* 🌐 প্রক্সি-সমান্তরাল-ক্যাপ — একসাথে ৩-এর বেশি ক্লিন-ফেচ নয় (নেট/ব্যাকএন্ড চাপ বাঁচে) */
    private val fetchBusy = AtomicInteger(0)
    private lateinit var adCount: TextView
    private lateinit var wv: WebView

    companion object {
        @Volatile var live: AdGuardActivity? = null

        /* ⏱ গেট-কনস্ট্যান্ট (v6.9 — মালিকের "১০ সেকেন্ডে অ্যাড" নির্দেশ অনুযায়ী টাইট) */
        private const val LOAD_TIMEOUT_MS = 8_000L          /* এক লিংকে সর্বোচ্চ ৮ সেকেন্ড */
        private const val ROTATION_BUDGET_MS = 15_000L      /* মোট রোটেশন-বাজেট ১৫ সে — শেষে গ্রেস-ঘড়ি */
        private const val MAX_ROTATE_ATTEMPTS = 8           /* পুলের ৫টা লিংক পর্যন্ত */
        private const val RENDER_SETTLE_MS = 800L           /* কনটেন্ট-ভেরিফাইড হলে ০.৮ সে স্থির হোক → ঘড়ি */
        private const val RENDER_PROGRESS_MIN = 50          /* প্রগ্রেস ৫০+ মানে পেজ প্রায় রেডি */
        private const val FINAL_SETTLE_MS = 2_500L          /* প্রগ্রেস আটকে থাকলেও কনটেন্ট + ২.৫সে স্থির = ঘড়ি */
        private const val PROBE_FIRST_MS = 700L             /* 🔍 প্রথম প্রোব */
        private const val PROBE_INTERVAL_MS = 700L          /* 🔍 পরের প্রতিটা প্রোব */
        private const val PROBE_MAX = 4                     /* 🔍 মোট ৪ বার (~২.৮ সে) — ধীর অ্যাড-পেজও বাঁচে */

        /* 🎭 UA-পুল — প্রতি ইমপ্রেশনে ভিন্ন সাধারণ Chrome-অ্যান্ড্রয়েড পরিচয়:
           নেটওয়ার্ক একই ফিঙ্গারপ্রিন্টে ক্যাপ-কুকি মিলিয়ে ফেলতে পারে না */
        private val UA_POOL = arrayOf(
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.6367.201 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android 13; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.6312.118 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android 13; SM-A546B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.6261.119 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android 14; V2304A) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/121.0.6167.144 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android 12; 2201123G) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.6099.230 Mobile Safari/537.36",
            "Mozilla/5.0 (Linux; Android 13; CPH2451) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/119.0.6045.163 Mobile Safari/537.36"
        )
    }

    /* 🛡 true মানে কাউন্টডাউন এখন চলছে — নতুন লিঙ্ক/স্ক্রিন এখন খোলা যাবে না */
    val isCounting: Boolean get() = started

    /* ⏱ ২৫০ms পরপর — শূন্যে নামলেই অটো-ফিনিশ (গেট পূর্ণ করে দিয়ে) */
    private val tick = object : Runnable {
        override fun run() {
            /* 🛑 স্ক্রিন অফ থাকলে সেকেন্ড জমবে না — অ্যাড চোখে না দেখলে সময় জমে না */
            val screenOn = try { pm?.isInteractive ?: true } catch (_: Exception) { true }
            if (!screenOn) {
                ui.postDelayed(this, 500)
                return
            }
            remainMs -= 250
            if (remainMs <= 0) {
                Ads.adScreenComplete(this@AdGuardActivity)
                Ads.notifyAdWatchComplete()   /* এপিসোড-গেটের অটো-সুইচ সিগন্যাল */
                finish()
                return
            }
            paint()
            ui.postDelayed(this, 250)
        }
    }

    /* ⏱ লোড-প্রহরী — প্রতি সেকেন্ডে দেখে পেজ আটকে আছে কি না; ৮ সেকেন্ডেও লোড শেষ না
       হলে অন্য লিংকে রোটেশন */
    private val loadGuard = object : Runnable {
        override fun run() {
            if (started) return
            if (System.currentTimeMillis() - loadAt > LOAD_TIMEOUT_MS) {
                ui.removeCallbacks(startCheck)
                rotate(currentUrl)
                return
            }
            ui.postDelayed(this, 1000)
        }
    }

    /* 🔍 + ⏱ ঘড়ি-প্রহরী — কনটেন্ট ভেরিফাইড হলে ঘড়ি; মোট-বাজেট শেষ হলে গ্রেস-ঘড়ি।
       দুই ক্ষেত্রেই ইউজার সামনে এগিয়ে যায় — "আবার দেখুন"-জাতীয় কিছু নেই। */
    private val startCheck = object : Runnable {
        override fun run() {
            if (started) return
            if (contentOk) {
                val settled = progressNow >= RENDER_PROGRESS_MIN ||
                    (finishedOk && System.currentTimeMillis() - finishedAt >= FINAL_SETTLE_MS)
                if (settled) {
                    startCountdown()
                    return
                }
            }
            if (System.currentTimeMillis() - startedAtMs >= ROTATION_BUDGET_MS) {
                startCountdown()   /* 🛟 গ্রেস — রিকোয়েস্ট নেটওয়ার্কে গেছেই, ইউজার আটকাবে না */
                return
            }
            ui.postDelayed(this, 400)
        }
    }

    /* 🔍 সাদা-পেজ প্রোব — লোড-শেষ হওয়া পেজের ভেতরে সত্যিই কনটেন্ট আছে কি না।
       প্রতিবার রায় না হলে আরেকবার (৪ বার পর্যন্ত) — ধীর JS-অ্যাড-পেজ ভুলে বাদ পড়ে না। */
    private val blankProbe: Runnable = Runnable { probeBlank() }

    private fun probeBlank() {
        if (started || currentUrl == null) return
        /* 🔍 (v7.0) দৃশ্যমান-কনটেন্ট প্রোব — ১×১ পিক্সেল/লুকানো iframe আর "কনটেন্ট" গণ্য হয় না;
           অন্তত একটা চোখে দেখা (≥40px) ছবি/iframe/ভিডিও বা যথেষ্ট লেখা থাকলেই পেজ জীবন্ত।
           ফলে খালি-শেল পেজে ঘড়ি নয় — সাথে সাথেই পরের স্ট্র্যাটেজি/লিঙ্কে রোটেশন। */
        val js = "(function(){try{var b=document.body;if(!b)return 1;" +
                "var t=(b.innerText||'').trim().length;" +
                "var m=0;var el=b.querySelectorAll('img,iframe,canvas,video,embed,object,svg');" +
                "for(var i=0;i<el.length;i++){try{var e=el[i];var w=e.offsetWidth,h=e.offsetHeight;" +
                "if(w>=40&&h>=40&&e.offsetParent!==null){m++;}}catch(x){}}" +
                "var n=b.querySelectorAll('*').length;" +
                "return (t<12&&m<1&&n<15)?1:0;}catch(e){return 2;}})()"
        try {
            wv.evaluateJavascript(js) { v ->
                if (started) return@evaluateJavascript
                if (v != "1") {
                    /* 0 = কনটেন্ট আছে, 2 = যাচাই সম্ভব নয় — দুটোই "সত্যিকারের পেজ" গণ্য */
                    contentOk = true
                } else {
                    probesLeft--
                    if (probesLeft > 0) {
                        ui.postDelayed(blankProbe, PROBE_INTERVAL_MS)
                    } else if (attempts < MAX_ROTATE_ATTEMPTS) {
                        /* খালি-শেল নিশ্চিত — পরের স্ট্র্যাটেজি/লিঙ্কে অটো-রোটেশন (ইউজার দেখবে ডার্ক-এরিয়া, সাদা নয়) */
                        rotate(currentUrl, true)
                    } else {
                        startCountdown()   /* 🛟 গ্রেস — সব লিঙ্ক খালি দিলেও ইউজার আটকাবে না */
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    /* 🔄 লিংক ব্যর্থ → ওই পুল থেকেই (নরমাল/১৮+ কখনো মেশে না) অন্য লিংক; ৫ চেষ্টার পরও
       সব ব্যর্থ হলে গ্রেস-ঘড়ি — কোনো এরর-বক্স নেই, ইউজার কখনো আটকায় না।
       blankButLoaded = পেজ লোড হয়েছে ঠিকই কিন্তু ভেতরে কনটেন্ট নেই (খালি-শেল)। */
    private fun rotate(failed: String?, blankButLoaded: Boolean = false) {
        if (started) return
        val now = System.currentTimeMillis()
        if (now - lastRotateAt < 400) return
        val cur = stripBust(currentUrl)?.trim().orEmpty()
        /* v7.0 step-1: native load came out blank -> SAME link via clean-proxy
           (X-Requested-With stripped); the impression is not wasted */
        if (!useProxy && cur.isNotBlank()) {
            attempts++
            useProxy = true
            failedUrl = (failed ?: "").trim().ifEmpty { currentUrl?.trim() }
            loadNewLink(cur)
            return
        }
        /* v7.0 step-2: proxy also blank -> next link from the same pool
           (normal/adult never mix); links already failed this session are excluded */
        attempts++
        triedLinks.add(cur)
        val next = if (attempts > MAX_ROTATE_ATTEMPTS) ""
        else RemoteAds.nextDirectLink(adult, cur, triedLinks)
        if (next.isBlank()) {
            startCountdown()   /* pool exhausted -> grace countdown, nobody stuck */
            return
        }
        useProxy = false
        failedUrl = (failed ?: "").trim().ifEmpty { currentUrl?.trim() }
        loadNewLink(next)
    }

    /* fresh load of a link: all flags reset, guards re-armed */
    private fun loadNewLink(next: String) {
        val load = freshIdentity(next)
        currentUrl = load
        loadAt = System.currentTimeMillis()
        finishedOk = false
        finishedAt = 0L
        contentOk = false
        probesLeft = 0
        progressNow = 0
        wv.loadUrl(load)
        ui.removeCallbacks(loadGuard)
        ui.removeCallbacks(startCheck)
        ui.removeCallbacks(blankProbe)
        ui.postDelayed(loadGuard, 1000)
        ui.postDelayed(startCheck, 1200)
    }

    /* ⏱ অ্যাড-পেজ কনটেন্ট ভেরিফাইড হলো / বাজেট শেষ — এখন থেকেই ঘড়ি:
       adScreenResume এখানেই ডাকা হয় — লোডিং-সময় রিয়েল-ওয়াচ হিসাবে ঢুকবেই না। */
    private fun startCountdown() {
        if (started) return
        started = true
        Ads.adScreenResume(this)
        paint()
        ui.removeCallbacks(loadGuard)
        ui.removeCallbacks(startCheck)
        ui.removeCallbacks(blankProbe)
        ui.postDelayed(tick, 250)
    }

    /* 🛡 জীবিত স্ক্রিনেই নতুন লিঙ্ক — Ads.openDirectLink ডাকে (দ্বিতীয় স্ক্রিন স্ট্যাক বন্ধ) */
    fun swapLink(url: String) {
        started = false
        attempts = 0
        lastRotateAt = 0L
        finishedOk = false
        finishedAt = 0L
        contentOk = false
        probesLeft = 0
        progressNow = 0
        failedUrl = null
        useProxy = false
        triedLinks.clear()
        startedAtMs = System.currentTimeMillis()
        adCount.text = "লোড হচ্ছে…"
        loadNewLink(url)
    }

    /* ✕/ব্যাক — ঘড়ি শুরুর আগে বেরিয়ে গেলে জমা-সেকেন্ড শূন্য: পরেরবার পুরো সেকেন্ড
       নতুন করে দেখতেই হবে (বাইপাস-বন্ধ) */
    private fun earlyExit() {
        if (!started) Ads.adScreenAborted(this)
        finish()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ad_guard)
        live = this

        remainMs = Ads.gateRemainingSec(this).coerceIn(1, 60) * 1000L
        adult = intent.getBooleanExtra("adult", Ads.adultNow)
        adCount = findViewById(R.id.adCount)
        findViewById<TextView>(R.id.adBrand).text = Config.BRAND
        findViewById<ImageButton>(R.id.adCloseBtn).setOnClickListener { earlyExit() }
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = earlyExit()
        })
        pm = try { getSystemService(POWER_SERVICE) as? PowerManager } catch (_: Exception) { null }
        adCount.text = "লোড হচ্ছে…"

        wv = findViewById(R.id.adWeb)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.mediaPlaybackRequiresUserGesture = false
        wv.settings.loadsImagesAutomatically = true
        wv.settings.allowFileAccess = false
        /* ① 🎨 সাদা-পেজ-নিষেধ — ওয়েবভিউর নিজের ব্যাকগ্রাউন্ড অ্যাপের ডার্ক রং:
           অ্যাড রেন্ডার হওয়ার আগে স্ক্রিনে সাদা আসার পথই নেই */
        wv.setBackgroundColor(Color.parseColor("#0A0F18"))
        /* 🚫 অ্যাড-ব্লক-প্রুফ — ওয়েবভিউ আসল ব্রাউজারের মতোই পরিচয় দেয়:
           UA থেকে "; wv)" টোকেন বাদ — অ্যাড-নেটওয়ার্ক ওয়েবভিউ চিনে ব্লক করতে পারে না */
        wv.settings.userAgentString = WebSettings.getDefaultUserAgent(this)
            .replace("; wv)", ")").replace(" Version/4.0", "")
        cleanUa = wv.settings.userAgentString
        /* https-পেজের ভেতরের http-ব্যানার/স্ক্রিপ্টও চলবে (মিক্সড-কনটেন্ট ব্লক বন্ধ) */
        wv.settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        /* target=_blank লিঙ্কও এই মিনি-ব্রাউজারেই খুলুক — অ্যাড বাইরে পালাবে না */
        wv.settings.setSupportMultipleWindows(false)
        wv.settings.javaScriptCanOpenWindowsAutomatically = true
        wv.settings.useWideViewPort = true
        wv.settings.loadWithOverviewMode = true
        /* থার্ড-পার্টি কুকি অন — Adsterra-জাতীয় নেটওয়ার্ক কুকি ছাড়া প্রায়ই অ্যাড আটকে দেয় */
        try {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        } catch (_: Exception) {
        }
        /* ওয়েবভিউর Safe Browsing অ্যাড-ডোমেইনকে "বিপজ্জনক সাইট" মেরে লোড আটকে দেয় —
           মিনি-ব্রাউজারে অফ (অ্যাপ-ডেটা নেই, শুধু অ্যাড-পেজ চলে) */
        if (Build.VERSION.SDK_INT >= 26) {
            try { wv.settings.setSafeBrowsingEnabled(false) } catch (_: Exception) { }
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                val s = url.trim()
                /* http(s) — অ্যাপের ভেতরেই চলবে; অন্য স্কিম (intent/market/tel) বাইরে পাঠাও */
                if (s.startsWith("http://") || s.startsWith("https://")) return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s)))
                } catch (_: Exception) {
                }
                return true
            }

            /* 🌐 ক্রোম-মতো ক্লিন-প্রক্সি — এখন শুধু এন্ট্রি-লিংক নয়, পেজের সব ডকুমেন্ট
               রিকোয়েস্ট (মূল-পেজ + অ্যাড-iframe) X-Requested-With ছাড়া আনা হয়।
               ডকুমেন্ট-চেনা যায় Accept-হেডারে "text/html" থেকে; ছবি/স্ক্রিপ্ট/সিএসএস
               স্বাভাবিক নিয়মেই লোড হয়। ঘড়ি চলা অবস্থায় প্রক্সি বন্ধ (চাপ বাঁচে),
               একসাথে ৩-এর বেশি প্রক্সি নয়, ব্যর্থ হলে null — WebView স্বাভাবিক নিয়মেই
               লোড করবে (কোনোভাবেই আটকায় না)। */
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val req = request ?: return null
                val url = req.url?.toString() ?: return null
                if (started || !useProxy) return null   /* ⏱ ঘড়ি চলছে — আর প্রক্সি দরকার নেই */
                if (!url.startsWith("http://") && !url.startsWith("https://")) return null
                if (req.method != "GET") return null
                val accept = req.requestHeaders?.get("Accept") ?: ""
                val isDocument = req.isForMainFrame || accept.contains("text/html")
                if (!isDocument) return null
                if (fetchBusy.get() >= 3) return null
                return cleanFetch(url, req.requestHeaders)
            }

            /* নতুন নেভিগেশন শুরু = রেন্ডার-যাচাই রিসেট (রিডাইরেক্ট-চেইনের মাঝের
               খালি শেলে ঘড়ি কোনোদিন চালু হবে না) */
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                if (!started) {
                    contentOk = false
                    probesLeft = 0
                    finishedOk = false
                    ui.removeCallbacks(startCheck)
                    ui.removeCallbacks(blankProbe)   /* নতুন পেজে পুরনো প্রোব আর নয় */
                }
            }

            /* ⏱ পেজ লোড শেষ — সাথে সাথে ঘড়ি নয়: 🔍 মাল্টি-প্রোব কনটেন্ট যাচাই,
               ভেরিফাইড হলে স্থির-হয়ে ঘড়ি; খালি-শেল হলে অন্য লিংকে রোটেশন। */
            override fun onPageFinished(view: WebView?, url: String?) {
                if (started) return
                if (url != null && failedUrl?.isNotEmpty() == true &&
                    url.trim().equals(failedUrl, ignoreCase = true)
                ) return   /* এরর-পেজের ফিনিশ — রোটেশন ইতিমধ্যে চলছে */
                finishedOk = true
                finishedAt = System.currentTimeMillis()
                probesLeft = PROBE_MAX
                ui.removeCallbacks(blankProbe)
                ui.removeCallbacks(startCheck)
                ui.postDelayed(blankProbe, PROBE_FIRST_MS)
                ui.postDelayed(startCheck, RENDER_SETTLE_MS)
            }

            /* 🔄 মূল পেজ লোড ব্যর্থ (অ্যাড-ব্লক/নেট-এরর) = অন্য লিংকে অটো-রোটেশন;
               সাব-ফ্রেম (ব্যানার) এররে কিছু হয় না — পেজ চলতেই থাকে */
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true && !started) rotate(request.url.toString())
            }

            @Deprecated("Deprecated in Java")
            @Suppress("DEPRECATION")
            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                /* Android 5.x–6.x: পুরনো কলব্যাক — শুধু মূল-পেজের ফেইলেই */
                if (!started && failingUrl != null && failingUrl.trim().equals((currentUrl ?: "").trim(), ignoreCase = true)) {
                    rotate(failingUrl)
                }
            }

            /* 🔄 মূল-পেজের HTTP-এরর (৪xx/৫xx) = অন্য লিংকে রোটেশন */
            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                if (request?.isForMainFrame == true && !started) rotate(request.url.toString())
            }

            /* 🛡 SSL-এরর — অ্যাড-রিডাইরেক্ট-চেইনে সার্ট-ঝামেলা কমন; আগে এখানেই
               লোড নীরবে বাতিল হয়ে সাদা-খালি স্ক্রিন হতো। মিনি-ব্রাউজারে ইউজার-ডেটা
               নেই — এগিয়ে যাওয়াই ঠিক। */
            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: android.net.http.SslError?) {
                try { handler?.proceed() } catch (_: Exception) { }
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressNow = newProgress   /* রেন্ডার-গেটের যাচাইয়ে লাগবে */
                findViewById<ProgressBar>(R.id.adProgress).progress = newProgress
            }
        }
        intent.getStringExtra("url")?.let { first ->
            startedAtMs = System.currentTimeMillis()
            useProxy = false
            triedLinks.clear()
            loadNewLink(first)
        }
    }

    /* 🛡 ক্লিন-ফেচ — ডকুমেন্ট-রিকোয়েস্ট X-Requested-With ছাড়া আনা। রিডাইরেক্ট-চেইনের
       প্রতিটা হপও ক্লিন-হেডারেই ফলো করা হয় (সর্বোচ্চ ৪ হপ); কুকি-জারের কুকি সাথে
       যায়, প্রতি হপের Set-Cookie জারে ফেরত বসে — অ্যাড-নেটওয়ার্কের কুকি-ফ্লো অক্ষত।
       ফাইনাল পেজে <base href> বসিয়ে রিলেটিভ-লিংক ঠিক থাকে। ব্যর্থ হলে null —
       মানে WebView স্বাভাবিক নিয়মেই লোড করবে (কোনোভাবেই আটকায় না)। */
    private fun cleanFetch(url: String, headers: Map<String, String>?): WebResourceResponse? {
        var c: HttpURLConnection? = null
        var target = url
        var code = 0
        var hops = 0
        fetchBusy.incrementAndGet()
        try {
            while (hops <= 4) {
                c = URL(target).openConnection() as HttpURLConnection
                c.connectTimeout = 8_000
                c.readTimeout = 10_000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", cleanUa)
                c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                c.setRequestProperty("Accept-Language", "en-US,en;q=0.9,bn;q=0.8")
                /* 🍪 কুকি-জারের কুকি সাথে যায় — অ্যাড-নেটওয়ার্কের কুকি-ভিত্তিক ফ্লো চলে */
                try {
                    CookieManager.getInstance().getCookie(target)?.takeIf { it.isNotBlank() }
                        ?.let { c?.setRequestProperty("Cookie", it) }
                } catch (_: Exception) { }
                if (hops == 0) {
                    headers?.get("Referer")?.takeIf { it.isNotBlank() }?.let { c?.setRequestProperty("Referer", it) }
                }
                /* 🚫 ইচ্ছাকৃতভাবে X-Requested-With পাঠানো হয় না — এইজন্যই অ্যাড-নেটওয়ার্ক
                   ওয়েবভিউ চিনে অ্যাড আটকে দিত */
                code = c.responseCode
                /* প্রতি হপের কুকিগুলো ওয়েবভিউর জারে বসাও — অ্যাড-নেটওয়ার্কের কুকি-ফ্লো অক্ষত */
                try {
                    c.headerFields?.forEach { (k, v) ->
                        if (k != null && k.equals("Set-Cookie", ignoreCase = true)) {
                            for (ck in v) {
                                try { CookieManager.getInstance().setCookie(target, ck) } catch (_: Exception) { }
                            }
                        }
                    }
                    CookieManager.getInstance().flush()
                } catch (_: Exception) { }
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location")
                    try { c.disconnect() } catch (_: Exception) { }
                    c = null
                    if (loc.isNullOrBlank()) return null
                    target = URL(URL(target), loc).toString()
                    hops++
                    continue
                }
                break
            }
            val cur = c ?: return null
            if (code !in 200..299) {
                try { cur.disconnect() } catch (_: Exception) { }
                return null
            }
            val ctype = (cur.contentType ?: "text/html").lowercase()
            val mime = ctype.split(";").firstOrNull()?.trim().takeIf { !it.isNullOrBlank() } ?: "text/html"
            val charset = ctype.split("charset=").getOrNull(1)
                ?.trim()?.trimEnd(';')?.takeIf { it.isNotBlank() }
            /* রিডাইরেক্ট হয়নি — স্ট্রিম সরাসরি দাও (কোনো হেরফের নেই, সবচেয়ে নিরাপদ পথ) */
            if (hops == 0) {
                return WebResourceResponse(mime, charset, cur.inputStream)
            }
            /* রিডাইরেক্ট হয়েছে — ফাইনাল পেজটা পড়ে <base href> বসিয়ে দাও, নইলে
               পেজের রিলেটিভ-লিংক/রিসোর্স পুরনো ডোমেইনে চেঁচিয়ে ৪০৪ খাবে */
            if (!mime.startsWith("text/html") && !mime.contains("xhtml")) {
                try { cur.disconnect() } catch (_: Exception) { }
                return null
            }
            val bytes = try { cur.inputStream.use { it.readBytes() } } catch (_: Exception) { return null }
            if (bytes.isEmpty() || bytes.size > 2_000_000) {
                try { cur.disconnect() } catch (_: Exception) { }
                return null
            }
            val enc = charset ?: "utf-8"
            val html = try { String(bytes, charsetOf(enc)) } catch (_: Exception) { return null }
            val out = injectBase(html, target)
            try { cur.disconnect() } catch (_: Exception) { }
            return WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(out.toByteArray(Charsets.UTF_8)))
        } catch (_: Exception) {
            try { c?.disconnect() } catch (_: Exception) { }
            return null
        } finally {
            fetchBusy.decrementAndGet()
        }
    }

    /* এনকোডিং-নাম নিরাপদ করে চারসেট অবজেক্ট */
    private fun charsetOf(name: String): java.nio.charset.Charset =
        try { java.nio.charset.Charset.forName(name) } catch (_: Exception) { Charsets.UTF_8 }

    /* ══════════ 💸 ফ্রেশ-আইডেন্টিটি — প্রতি ইমপ্রেশনে ══════════
       অ্যাড-নেটওয়ার্ক ১ম ইমপ্রেশনের পর ফ্রিকোয়েন্সি-ক্যাপ কুকি/DOM-স্টোরেজ বসায় — তারপর
       সব রিকোয়েস্টে খালি-শেল দেয়; আনইনস্টলে স্টোর মুছে যায় বলে ঠিক ১টা অ্যাড আবার আসে
       (ইউজারের রিপোর্টেরই হুবহু ছবি)। তাই প্রতিটা অ্যাড-লোডের আগেই ওয়েবভিউর পুরো
       "পরিচয়" মুছে ফ্রেশ বানানো হয় — নেটওয়ার্ক প্রতিবার নতুন ভিজিটর ভাবে বলে প্রতিবার
       সত্যিকারের অ্যাড দেয়। (ইমপ্রেশনের মাঝে নেটওয়ার্ক নিজে যা বসাতে চায় বসায়;
       স্টোরেজ-মুছত শুধু নতুন লোডের ঠিক আগে — অ্যাড-স্ক্রিনে ইউজার-ডেটা এমনিতেই নেই।) */
    private fun freshIdentity(entryUrl: String): String {
        /* 🍪 কুকি-জার খালি — ক্যাপ-কুকি যেন পরের ইমপ্রেশনে না যায় */
        try {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            try { cm.setAcceptThirdPartyCookies(wv, true) } catch (_: Exception) { }
            cm.removeAllCookies(null)
            cm.removeSessionCookies(null)
            cm.flush()
        } catch (_: Exception) { }
        /* 🗄 DOM-স্টোরেজ — নেটওয়ার্ক অনেক সময় ডিভাইস-ফ্ল্যাগ এখানেই রাখে */
        try { WebStorage.getInstance().deleteAllData() } catch (_: Exception) { }
        /* 🧹 ক্যাশ + হিস্ট্রি + ফর্ম — কোনো পুরনো খালি-পেজ বসে থাকবে না */
        try {
            wv.clearCache(true)
            wv.clearHistory()
            wv.clearFormData()
        } catch (_: Exception) { }
        /* 🎭 UA-রোলেট — প্রতি ইমপ্রেশনে ভিন্ন Chrome-অ্যান্ড্রয়েড পরিচয় */
        try {
            val ua = UA_POOL[uaRnd.nextInt(UA_POOL.size)]
            wv.settings.userAgentString = ua
            cleanUa = ua
        } catch (_: Exception) { }
        /* 🎲 ক্যাশ-বাস্টার — প্রতিবার ইউনিক রিকোয়েস্ট-ইউআরএল */
        return bust(entryUrl)
    }

    /* 🎲 এন্ট্রি-লিংকে ইউনিক cb= ট্যাগ — মাঝের ক্যাশ/নেটওয়ার্ক-ডিডুপ পুরনো খালি-উত্তর দিতে পারবে না
       (cb-ট্যাগ অতিরিক্ত কোয়েরি — নেটওয়ার্ক এমনিতেই উপেক্ষা করে, ট্র্যাকিং অক্ষুণ্ণ) */
    private fun bust(u: String): String {
        if (u.isBlank()) return u
        val tag = "cb=" + System.nanoTime().toString(36)
        val h = u.indexOf('#')
        val base = if (h >= 0) u.substring(0, h) else u
        val frag = if (h >= 0) u.substring(h) else ""
        val sep = if (base.contains('?')) '&' else '?'
        return base + sep + tag + frag
    }

    /* cb-ট্যাগ ছাড়া মূল লিঙ্ক — nextDirectLink-এর failed-ফিল্টার পুলের লিঙ্কের সাথেই মেলবে */
    private fun stripBust(u: String?): String? {
        if (u.isNullOrBlank()) return u
        var s = u.replaceFirst(Regex("[?&]cb=[0-9a-zA-Z]{1,12}"), "")
        if (s.contains('&') && !s.contains('?')) {
            val i = s.indexOf('&')
            if (i >= 0) s = s.substring(0, i) + "?" + s.substring(i + 1)
        }
        return s
    }

    /* ফাইনাল-URL-এর <base href> বসানো — আগে <head> ট্যাগের পরে; <base> আগেই থাকলে কসরত নেই */
    private fun injectBase(html: String, baseUrl: String): String {
        if (html.contains("<base", ignoreCase = true)) return html
        val baseTag = "<base href=\"$baseUrl\">"
        val m = Regex("(?i)<head[^>]*>").find(html)
        return if (m != null) {
            html.substring(0, m.range.last + 1) + baseTag + html.substring(m.range.last + 1)
        } else baseTag + html
    }

    private fun paint() {
        adCount.text = "Close in ${((remainMs + 999) / 1000)}s"
    }

    override fun onResume() {
        super.onResume()
        if (started) {
            Ads.adScreenResume(this)     /* ⏱ ঘড়ি চালু থাকলে আবার গোনা শুরু */
            ui.removeCallbacks(tick)
            ui.postDelayed(tick, 250)
        } else if (currentUrl != null && !started) {
            /* লোড এখনো শেষ হয়নি — প্রহরীরাও ব্যাকে বসাও (ব্যাকগ্রাউন্ডে আটকে থাকবে না) */
            ui.removeCallbacks(loadGuard)
            ui.postDelayed(loadGuard, 1000)
            ui.removeCallbacks(startCheck)
            ui.postDelayed(startCheck, 800)
        }
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(tick)
        ui.removeCallbacks(loadGuard)
        Ads.adScreenPause(this)      /* স্ক্রিন লুকালে ঘড়ি থামে — লুকানো সময় গোনা হয় না */
    }

    override fun onDestroy() {
        super.onDestroy()
        if (live === this) live = null   /* মরলেই ট্র্যাকিং খালি */
        ui.removeCallbacks(tick)
        ui.removeCallbacks(loadGuard)
        ui.removeCallbacks(startCheck)
        ui.removeCallbacks(blankProbe)
        /* 🔇 স্ক্রিন বন্ধ হলেই ওয়েবভিউয়ের সব মিডিয়া জোর করে থামাও:
           ① ব্ল্যাঙ্ক-লোড + পজ ② pauseTimers (সব ওয়েবভিউয়ের মিডিয়া/জেএস টাইমার গ্লোবাল বন্ধ)
           ③ ভিউ-ট্রি থেকে বাদ দিয়ে ডেস্ট্রয় — অ্যাডের কোনো শব্দ পেছনে টিকে থাকতে পারবে না। */
        try {
            wv.loadUrl("about:blank")
            wv.onPause()
            wv.pauseTimers()
        } catch (_: Exception) {
        }
        try {
            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
            wv.destroy()
        } catch (_: Exception) {
        }
    }

}
