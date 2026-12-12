package com.movieboxbd.app

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * 🛡 AdGuard — ইন-অ্যাপ অ্যাড-স্ক্রিন (v6.2, মালিকের নির্দেশ):
 *  v6.1: অ্যাড অ্যাপের ভেতরেই চলে (মিনি-ব্রাউজার) — ডিফল্ট-ব্রাউজারের টং-সাউন্ড-যুগ শেষ।
 *  🆕 v6.2 (মালিকের নির্দেশ):
 *  ① ⏱ ঘড়ি অ্যাড লোড হওয়ার পরেই শুরু — লোডিং-সময় CPM-এ গোনা হয় না। পেজ লোড শেষ না
 *     হওয়া পর্যন্ত উপরের ঘড়ির জায়গায় "লোড হচ্ছে…" — onPageFinished হলেই ১০/৫ সেকেন্ড
 *     (যেটা প্যানেল থেকে সেট করা) গোনা শুরু হয়।
 *  ② 🚫 অ্যাড-ব্লক-প্রুফ — ওয়েবভিউ এখন আসল ক্রোম-ব্রাউজারের মতোই পরিচয় দেয় ("wv" UA-টোকেন
 *     বাদ), থার্ড-পার্টি কুকি অন, মিক্সড-কনটেন্ট অন — অ্যাড-নেটওয়ার্ক ওয়েবভিউ চিনে
 *     ব্লক করতে পারে না (অনেক সময় অ্যাড হতে চায় না/ব্লক হয় — ওই সমস্যারই ফিক্স)।
 *  ③ 🔄 লিংক লোড ব্যর্থ (এরর/১০ সেকেন্ড টাইমআউট) হলে পুলের অন্য লিংকে অটো-রোটেশন —
 *     সর্বোচ্চ ৩ চেষ্টা; সব ব্যর্থ হলেও (নেট নেই) ঘড়ি তবু চলে — ইউজার কখনো আটকে থাকে না।
 *  • উপরের বারে Ad-ব্যাজ + আমাদের লোগো + ব্র্যান্ড + বাকি সেকেন্ড + লাল ✕ (আগের মতোই)
 *  • কাউন্টডাউন শুধু এই স্ক্রিন সামনে থাকার সময়েই এগোয় — অ্যাপ লুকিয়ে বসলে ঘড়ি থামে
 *    (রিয়েল-কোয়ালিটি গেট অক্ষত)
 *  • শূন্যে নামলেই স্ক্রিন নিজে থেকেই বন্ধ → প্লে/ডাউনলোড/পরের এপিসোড সাথে সাথে চালু
 *  • ✕ সময়ের আগে চাপলে গেট আগের নিয়মেই আংশিক — বাকি সেকেন্ডের সতর্কবার্তা দেখাবে
 *  • গেটের সেকেন্ড, কুলডাউন, লিংক-রোটেশন, ওপেন-মোড (মিনি-ব্রাউজার/ডিফল্ট-ব্রাউজার) —
 *    সব অ্যাডমিন প্যানেল থেকে চলে
 */
class AdGuardActivity : AppCompatActivity() {

    private val ui = Handler(Looper.getMainLooper())
    private var remainMs = 0L
    private var pageReady = false        /* 🆕 v6.2: অ্যাড-পেজ লোড শেষ — এখন থেকেই ঘড়ি */
    private var started = false          /* কাউন্টডাউন একবারই শুরু হয় */
    private var attempts = 0             /* 🔄 কয়টা লিংকে চেষ্টা হলো (১ম = মূল লিংক) */
    private var loadAt = 0L              /* এই লিংক কবে লোড শুরু হলো (টাইমআউট-যাচাই) */
    private var lastRotateAt = 0L        /* দুই-কলব্যাক ডিবাউন্স — একই ফেইলে একবারই রোটেশন */
    private var failedUrl: String? = null /* যে লিঙ্কে লোড-ফেইল — ওই এরর-পেজের onPageFinished ঘড়ি চালু করবে না */
    private var currentUrl: String? = null
    private var adult = false
    private lateinit var adCount: TextView
    private lateinit var wv: WebView

    /* ⏱ ২৫০ms পরপর — শূন্যে নামলেই অটো-ফিনিশ (গেট পূর্ণ করে দিয়ে) */
    private val tick = object : Runnable {
        override fun run() {
            remainMs -= 250
            if (remainMs <= 0) {
                Ads.adScreenComplete(this@AdGuardActivity)
                finish()
                return
            }
            paint()
            ui.postDelayed(this, 250)
        }
    }

    /* ⏱ v6.2 লোড-প্রহরী — প্রতি সেকেন্ডে দেখে পেজ আটকে আছে কি না; ১০ সেকেন্ডেও লোড
       শেষ না হলে সেটাও ব্যর্থ গণ্য হবে → অন্য লিংকে রোটেশন (অ্যাড হতে না চাইলেও স্ক্রিন ফাঁকা ঝুলবে না) */
    private val loadGuard = object : Runnable {
        override fun run() {
            if (pageReady || started) return
            if (System.currentTimeMillis() - loadAt > LOAD_TIMEOUT_MS) {
                rotate(currentUrl)
                return
            }
            ui.postDelayed(this, 1000)
        }
    }

    /* 🔄 লিংক ব্যর্থ → ওই পুল থেকেই (নরমাল/১৮+ কখনো মেশে না) অন্য লিংক; ৩ চেষ্টার পরও
       সব ব্যর্থ হলে গ্রেস-ফলব্যাক: ঘড়ি চালু দিয়ে দাও — ইউজার আটকে রাখা যাবে না। */
    private fun rotate(failed: String?) {
        if (started || pageReady) return
        val now = System.currentTimeMillis()
        if (now - lastRotateAt < 400) return   /* একই ফেইলের ডাবল-কলব্যাক — একবারই যাক */
        lastRotateAt = now
        attempts++
        val next = if (attempts > MAX_ROTATE_ATTEMPTS) "" else RemoteAds.nextDirectLink(adult, failed)
        if (next.isBlank()) {
            /* 🛟 সব লিংক ব্যর্থ — ঘড়ি তবু চলুক (নেট নেই = ইমপ্রেশনও নেই, কিন্তু ইউজার মুক্ত) */
            pageReady = true
            startCountdown()
            return
        }
        failedUrl = (failed ?: "").trim().ifEmpty { currentUrl?.trim() }
        currentUrl = next
        loadAt = System.currentTimeMillis()
        wv.loadUrl(next)
        ui.removeCallbacks(loadGuard)
        ui.postDelayed(loadGuard, 1000)
    }

    /* ⏱ অ্যাড-পেজ লোড শেষ — এখন থেকেই ঘড়ি (মালিকের নির্দেশ v6.2):
       adScreenResume এখানেই ডাকা হয় — লোডিং-সময় রিয়েল-ওয়াচ হিসাবে ঢুকবেই না। */
    private fun startCountdown() {
        if (started) return
        started = true
        pageReady = true
        Ads.adScreenResume(this)
        paint()
        ui.removeCallbacks(loadGuard)
        ui.postDelayed(tick, 250)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ad_guard)

        remainMs = Ads.gateRemainingSec(this).coerceIn(1, 60) * 1000L
        adult = intent.getBooleanExtra("adult", Ads.adultNow)
        adCount = findViewById(R.id.adCount)
        findViewById<TextView>(R.id.adBrand).text = Config.BRAND
        findViewById<ImageButton>(R.id.adCloseBtn).setOnClickListener { finish() }
        /* 🆕 v6.2: ঘড়ি লোডের পরেই — ততক্ষণ লোডিং-লেখা */
        adCount.text = "লোড হচ্ছে…"

        wv = findViewById(R.id.adWeb)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.mediaPlaybackRequiresUserGesture = false
        wv.settings.loadsImagesAutomatically = true
        wv.settings.allowFileAccess = false
        /* 🚫 v6.2 অ্যাড-ব্লক-প্রুফ — ওয়েবভিউ আসল ব্রাউজারের মতোই চলুক:
           ① UA থেকে "; wv)" টোকেন বাদ — অ্যাড-নেটওয়ার্ক ওয়েবভিউ চিনে ফেলে অনেক সময়
              সরাসরি ব্লক করে দেয়; ক্রোমের মতো UA দিলে সেই ব্লক আর আসে না */
        wv.settings.userAgentString = WebSettings.getDefaultUserAgent(this)
            .replace("; wv)", ")").replace(" Version/4.0", "")
        /* ② https-পেজের ভেতরের http-ব্যানার/স্ক্রিপ্টও চলবে (মিক্সড-কনটেন্ট ব্লক বন্ধ) */
        wv.settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        /* ③ target=_blank লিঙ্কও এই মিনি-ব্রাউজারেই খুলুক — অ্যাড বাইরে পালাবে না */
        wv.settings.setSupportMultipleWindows(false)
        wv.settings.javaScriptCanOpenWindowsAutomatically = true
        wv.settings.useWideViewPort = true
        wv.settings.loadWithOverviewMode = true
        /* ④ থার্ড-পার্টি কুকি অন — Adsterra-জাতীয় নেটওয়ার্ক কুকি ছাড়া প্রায়ই অ্যাড আটকে দেয় */
        try {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        } catch (_: Exception) {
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

            /* ⏱ v6.2 — পেজ লোড শেষ = এখনই ঘড়ি চালু (প্রথমবারেই; রিডাইরেক্টে ঘড়ি রিসেট হয় না)।
               তবে লোড-ফেইল হওয়া লিঙ্কের এরর-পেজের onPageFinished এখানে এলে ঘড়ি চালু হবে না —
               রোটেশনের নতুন লিঙ্ক লোড হলেই ঘড়ি শুরু হবে। */
            override fun onPageFinished(view: WebView?, url: String?) {
                if (started) return
                if (url != null && failedUrl?.isNotEmpty() == true &&
                    url.trim() == failedUrl
                ) return   /* এরর-পেজের ফিনিশ — রোটেশন ইতিমধ্যে চলছে */
                pageReady = true
                startCountdown()
            }

            /* 🔄 v6.2 — মূল পেজ লোড ব্যর্থ (অ্যাড-ব্লক/নেট-এরর) = অন্য লিংকে অটো-রোটেশন;
               সাব-ফ্রেম (ব্যানার) এররে কিছু হয় না — পেজ চলতেই থাকে */
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true && !started && !pageReady) rotate(request.url.toString())
            }

            @Deprecated("Deprecated in Java")
            @Suppress("DEPRECATION")
            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                /* Android 5.x–6.x: পুরনো কলব্যাক — শুধু মূল-পেজের ফেইলেই (সাব-ফ্রেমের URL-ও মিলে যেতে পারে) */
                if (!started && !pageReady && failingUrl != null && failingUrl.trim() == (currentUrl ?: "").trim()) {
                    rotate(failingUrl)
                }
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                findViewById<ProgressBar>(R.id.adProgress).progress = newProgress
            }
        }
        intent.getStringExtra("url")?.let { first ->
            currentUrl = first
            loadAt = System.currentTimeMillis()
            wv.loadUrl(first)
            ui.postDelayed(loadGuard, 1000)
        }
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
        } else if (currentUrl != null && !pageReady) {
            /* লোড এখনো শেষ হয়নি — লোড-প্রহরীও ব্যাকে বসাও (ব্যাকগ্রাউন্ডে আটকে থাকবে না) */
            ui.removeCallbacks(loadGuard)
            ui.postDelayed(loadGuard, 1000)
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
        ui.removeCallbacks(tick)
        ui.removeCallbacks(loadGuard)
        /* 🔇 ফিক্স-প্যাক (মালিকের অভিযোগ: গেট বন্ধ করার পরও অ্যাডের সাউন্ড ব্যাকগ্রাউন্ডে
           বাজতে থাকত, মুভি চলার সময়ও) — স্ক্রিন বন্ধ হলেই ওয়েবভিউয়ের সব মিডিয়া জোর
           করে থামাও: ① ব্ল্যাঙ্ক-লোড + পজ ② pauseTimers (সব ওয়েবভিউয়ের মিডিয়া/জেএস
           টাইমার গ্লোবাল বন্ধ) ③ ভিউ-ট্রি থেকে বাদ দিয়ে ডেস্ট্রয় — অ্যাডের কোনো শব্দ
           পেছনে টিকে থাকতে পারবে না। */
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

    private companion object {
        const val LOAD_TIMEOUT_MS = 10_000L    /* ১০ সেকেন্ডেও লোড শেষ না হলে = ব্যর্থ */
        const val MAX_ROTATE_ATTEMPTS = 3      /* মূল লিংক + সর্বোচ্চ ৩টা অন্য লিংক */
    }
}
