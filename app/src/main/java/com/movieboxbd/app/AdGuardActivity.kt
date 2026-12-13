package com.movieboxbd.app

import android.annotation.SuppressLint
import android.content.Intent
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

/**
 * 🛡 AdGuard — ইন-অ্যাপ অ্যাড-স্ক্রিন (v6.6, মালিকের নির্দেশ):
 *
 *  💰 (v6.6) "মিনি-ব্রাউজারে অ্যাড লোড হচ্ছে না" — আসল ৪টা কারণ আর ওদের ফিক্স:
 *  ① 🕵️ X-Requested-With ফাঁস — ওয়েবভিউ প্রতিটা রিকোয়েস্টে "X-Requested-With:
 *     com.movieboxbd.app" হেডার পাঠায়; অ্যাড-নেটওয়ার্ক এই হেডার দেখেই ওয়েবভিউ-অ্যাপ
 *     চিনে ফেলে আর অ্যাড দেখায় না (UA ঠিক করলেও এই হেডার বাদ দেওয়া যায় না)।
 *     ফিক্স: অ্যাডের এন্ট্রি-লিংকটা এখন অ্যাপ নিজে ক্লিন-হেডারে (X-Requested-With ছাড়া,
 *     ক্রোম-মতো UA) এনে ওয়েবভিউকে দেয় — অ্যাড-নেটওয়ার্ক আর ওয়েবভিউ চিনতে পারে না।
 *  ② 🚫 Safe Browsing ব্লক — ওয়েবভিউর Safe Browsing অ্যাড-ডোমেইনকে "বিপজ্জনক সাইট"
 *     মেরে লোড আটকে দেয়; মিনি-ব্রাউজারে এখন অফ।
 *  ③ 🔐 SSL-এরর — অ্যাড-রিডাইরেক্ট-চেইনে সার্টিফিকেট-ঝামেলা খুব কমন; আগে এখানেই লোড
 *     নীরবে বাতিল হয়ে সাদা-খালি স্ক্রিন হতো — এখন এগিয়ে যায়।
 *  ④ ⏱ রেন্ডার-গেট বেশি কড়া ছিল — অ্যাড-পেজ অনেক সময় প্রগ্রেস ৬০–৯৫-এ আটকে থাকে
 *     (ট্র্যাকার লোডিং), তখন ঘড়ি কোনোদিন চালু হতো না → ১০ সেকেন্ডে রোটেশন → ৩ চেষ্টা
 *     শেষে "লোড হয়নি"। এখন: পেজ সত্যিই রেন্ডার হলে (onPageCommitVisible) প্রগ্রেস ৬০+
 *     হলেই, অথবা লোড-শেষ হয়ে ৩ সেকেন্ড স্থির থাকলে ঘড়ি চালু হয়। সাদা-খালি/এরর-পেজে
 *     আজও ঘড়ি চলে না — ফেক-ইমপ্রেশন ঠিক আগের মতোই অসম্ভব।
 *     সাথে: লোড-টাইমআউট ১০→১৫ সেকেন্ড, রোটেশন ৩→৫ চেষ্টা (মালিকের রোটেশন-লিঙ্ক সব
 *     না খুলে যাওয়ার ঝুঁকি কমলো)।
 *
 *  🆕 (v6.6) বাকি ফিক্স:
 *  ⑤ 🛑 স্ক্রিন-অফ থাকলে সেকেন্ড আর গোনা হয় না — অ্যাড চোখে না দেখলে সময় জমবে না।
 *  ⑥ 🧱 জীবিত স্ক্রিন থাকলে দ্বিতীয় অ্যাড-স্ক্রিন খোলা হয় না — দুই অ্যাড স্ট্যাক হয়ে
 *     ফেক-ইমপ্রেশন/গেট-হিসাব ভাঙার পথ বন্ধ (Ads.openDirectLink/requestAction-ও এটা মানে)।
 *  ⑦ 🔄 ঘড়ি শূন্যে নামলে এখন Ads.notifyAdWatchComplete()-ও ডাকে — এপিসোড-গেট
 *     ফিরে-আসার অপেক্ষা না করেই সাথে সাথে পরের এপিসোড চালু করতে পারে।
 *
 *  💸 (v6.7) "১ম অ্যাডের পরে সবসময় সাদা-পেজ" — মালিকের রিপোর্ট: ১ম মুভিতে অ্যাড
 *     আসে, তারপর অ্যাপ বন্ধ করে/কয়েক মিনিট পরে আবার দেখতে গেলে আর কখনোই অ্যাড
 *     নেই — শুধু সাদা পেজ, ঘড়ি শেষ হলে ভিডিও। আনইনস্টল→ইনস্টল করলে আবার ঠিক ১টা
 *     অ্যাড। আসল কারণ: অ্যাড-নেটওয়ার্ক ১ম ইমপ্রেশনের পরে ফ্রিকোয়েন্সি-ক্যাপ কুকি +
 *     DOM-স্টোরেজ বসিয়ে দেয় — ওয়েবভিউয়ের এই স্টোর অ্যাপ-ডেটায় ডিস্কেই থাকে বলে
 *     পরের সব রিকোয়েস্টে নেটওয়ার্ক "আগে দেখা হয়ে গেছে" ভেবে খালি-শেল (সাদা পেজ)
 *     পাঠায়; আনইনস্টলে স্টোর মুছে যায় বলেই ঠিক ১টা অ্যাড আবার আসে। ফিক্স —
 *     "প্রতি ইমপ্রেশনে ফ্রেশ-আইডেন্টিটি":
 *     ⑧ 🍪 প্রতিটা অ্যাড-লোডের আগেই কুকি + DOM-স্টোরেজ + ক্যাশ/হিস্ট্রি সব মুছে ফেলা —
 *        নেটওয়ার্ক প্রতিবার নতুন ভিজিটর ভাবে, প্রতিবার সত্যিকারের অ্যাড দেয়।
 *     ⑨ 🎭 প্রতি লোডে ভিন্ন Chrome-অ্যান্ড্রয়েড UA — ফিঙ্গারপ্রিন্ট-রোটেশন।
 *     ⑩ 🎲 এন্ট্রি-লিংকে ইউনিক cb= ট্যাগ — URL-কীড ক্যাশ/ডিডুপ বাইপাস।
 *     ⑪ 🔎 সাদা-পেজ ডিটেক্টর — লোড-শেষ হওয়া পেজের ভেতরে JS দিয়ে কনটেন্ট যাচাই;
 *        খালি-শেল পেলে ঘড়ি শুরুর আগেই অটো-রোটেশন (৫ লিংক পর্যন্ত), সবাই খালি
 *        দিলে গ্রেস-ঘড়ি — রিকোয়েস্ট অবশ্যই নেটওয়ার্কে গেছে, ইউজার আটকানো যাবে না।
 *
 *  আগের নিয়ম অক্ষত: Ad-বার (Ad ব্যাজ + লোগো + MovieBoxBD.xyz + "Close in Ns" + ✕),
 *  ঘড়ি লোড-শেষে শুরু, স্ক্রিন লুকালে ঘড়ি থামে, শূন্যে নিজেই বন্ধ, ✕/ব্যাকে আগে গেলে
 *  জমা-সেকেন্ড শূন্য, সব-ফেইলে "⚠️ অ্যাড লোড হয়নি" + 🔄 আবার-চেষ্টা।
 */
class AdGuardActivity : AppCompatActivity() {

    private val ui = Handler(Looper.getMainLooper())
    private var remainMs = 0L
    private var started = false          /* কাউন্টডাউন একবারই শুরু হয় */
    private var progressNow = 0          /* লোড-প্রগ্রেস (0–100) */
    private var renderSeen = false       /* পেজ আসলে কিছু রেন্ডার করেছে (সাদা-খালি না) */
    private var finishedOk = false       /* 🆕 v6.6 মূল-পেজের লোড শেষ হয়েছে (এরর-পেজ নয়) */
    private var finishedAt = 0L          /* 🆕 v6.6 লোড-শেষের সময় (স্থির-যাচাইয়ে লাগবে) */
    private var attempts = 0             /* 🔄 কয়টা লিংকে চেষ্টা হলো (১ম = মূল লিংক) */
    private var loadAt = 0L              /* এই লিঙ্ক কবে লোড শুরু হলো (টাইমআউট-যাচাই) */
    private var lastRotateAt = 0L        /* দুই-কলব্যাক ডিবাউন্স — একই ফেইলে একবারই রোটেশন */
    private var failedUrl: String? = null /* যে লিঙ্কে লোড-ফেইল — ওই এরর-পেজের onPageFinished ঘড়ি চালু করবে না */
    private var currentUrl: String? = null
    private var adult = false
    private var cleanUa: String = ""     /* 🆕 v6.6 ক্লিন-প্রক্সির ক্রোম-মতো UA */
    private var pm: PowerManager? = null /* 🆕 v6.6 স্ক্রিন-অন/অফ যাচাই */
    private val uaRnd = java.util.Random()   /* 🎭 v6.7 UA-রোলেটের সিড */
    private lateinit var adCount: TextView
    private lateinit var wv: WebView

    /* 🛡 (v6.6) জীবিত স্ক্রিন-ট্র্যাকিং — Ads.openDirectLink/requestAction এটা দেখে
       দ্বিতীয় অ্যাড-স্ক্রিন/ডাবল-লিঙ্ক খোলা বন্ধ করে
       🛠 বিল্ড-ফিক্স: এক ক্লাসে একটাই companion object হতে পারে — আগে দুটো ছিল
       (একটা public-এ `live`, আরেকটা private-এ কনস্ট্যান্ট) → "Only one companion object
       is allowed per class" + "Conflicting declarations" বিল্ড-এরর। এখন দুটোই এক জায়গায়। */
    companion object {
        @Volatile var live: AdGuardActivity? = null

        /* 🆕 v6.6 গেট-কনস্ট্যান্ট */
        private const val LOAD_TIMEOUT_MS = 15_000L        /* ১০→১৫ সেকেন্ড (অ্যাড-চেইন ধীরগতি প্রচুর) */
        private const val MAX_ROTATE_ATTEMPTS = 5          /* ৩→৫ চেষ্টা (মালিকের রোটেশন-পুল পুরো ব্যবহার হবে) */
        private const val RENDER_SETTLE_MS = 1_200L        /* লোড-শেষে একটু স্থির হোক */
        private const val RENDER_PROGRESS_MIN = 60         /* ৯৫→৬০ (অ্যাড-পেজ অনেক সময় ৬০–৯৫-এ আটকে থাকে) */
        private const val FINAL_SETTLE_MS = 3_000L         /* লোড-শেষ + রেন্ডার-প্রমাণ + ৩ সেকেন্ড স্থির = ঘড়ি */
        private const val BLANK_PROBE_DELAY_MS = 700L      /* 🔎 v6.7 সাদা-পেজ যাচাই ঘড়ি-শুরুর (১.২সে) আগেই হবে */

        /* 🎭 (v6.7) UA-পুল — প্রতি ইমপ্রেশনে ভিন্ন সাধারণ Chrome-অ্যান্ড্রয়েড পরিচয়:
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

    /* 🛡 (v6.6) true মানে কাউন্টডাউন এখন চলছে — নতুন লিঙ্ক/স্ক্রিন এখন খোলা যাবে না */
    val isCounting: Boolean get() = started

    /* ⏱ ২৫০ms পরপর — শূন্যে নামলেই অটো-ফিনিশ (গেট পূর্ণ করে দিয়ে) */
    private val tick = object : Runnable {
        override fun run() {
            /* 🛑 (v6.6) স্ক্রিন অফ থাকলে সেকেন্ড জমবে না — অ্যাড চোখে দেখছে না */
            val screenOn = try { pm?.isInteractive ?: true } catch (_: Exception) { true }
            if (!screenOn) {
                ui.postDelayed(this, 500)
                return
            }
            remainMs -= 250
            if (remainMs <= 0) {
                Ads.adScreenComplete(this@AdGuardActivity)
                Ads.notifyAdWatchComplete()   /* 🆕 v6.6 এপিসোড-গেটের অটো-সুইচ সিগন্যাল */
                finish()
                return
            }
            paint()
            ui.postDelayed(this, 250)
        }
    }

    /* ⏱ লোড-প্রহরী — প্রতি সেকেন্ডে দেখে পেজ আটকে আছে কি না; ১৫ সেকেন্ডেও লোড
       শেষ না হলে সেটাও ব্যর্থ গণ্য হবে → অন্য লিংকে রোটেশন */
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

    /* রেন্ডার-প্রহরী — পেজ সত্যিই কিছু আঁকতে শুরু করেছে প্রমাণ ছাড়া ঘড়ি কোনোদিন চালু হয় না
       (ফেক-ইমপ্রেশন গার্ড), কিন্তু আর কড়া নয়: রেন্ডার-প্রমাণ + (প্রগ্রেস ৬০+ অথবা
       লোড-শেষ হয়ে ৩ সেকেন্ড স্থির) — দুটোর যেকোনো একটা মিললেই ঘড়ি।
       (আগে প্রগ্রেস ৯৫+ লাগত — অ্যাড-পেজ অনেক সময় ৬০–৯৫-এ আটকে থাকে, ফলে ঘড়ি চালুই হতো
       না → পালা লিংকে রোটেশন → সব শেষে "লোড হয়নি" — মালিকের "অ্যাড লোড হচ্ছে না"-এরই কারণ) */
    private val startCheck = object : Runnable {
        override fun run() {
            if (started) return
            val renderedOk = renderSeen || Build.VERSION.SDK_INT < 23
            if (!renderedOk) {
                ui.postDelayed(this, 400)
                return
            }
            val settledEnough = progressNow >= RENDER_PROGRESS_MIN ||
                (finishedOk && System.currentTimeMillis() - finishedAt >= FINAL_SETTLE_MS)
            if (settledEnough) {
                startCountdown()
                return
            }
            ui.postDelayed(this, 400)
        }
    }

    /* 🔎 (v6.7) সাদা-পেজ প্রোব — লোড-শেষ হওয়া পেজের ভেতরে সত্যিই কনটেন্ট আছে কি না */
    private val blankProbe: Runnable = Runnable { probeBlank() }

    private fun probeBlank() {
        if (started || currentUrl == null) return
        val js = "(function(){try{var b=document.body;if(!b)return 1;" +
                "var t=(b.innerText||'').trim().length;" +
                "var m=b.querySelectorAll('img,iframe,canvas,video,embed,object,svg').length;" +
                "var n=b.querySelectorAll('*').length;" +
                "return (t<12&&m<2&&n<25)?1:0;}catch(e){return 2;}})()"
        try {
            wv.evaluateJavascript(js) { v ->
                if (v == "1" && !started) rotate(currentUrl, true)
            }
        } catch (_: Exception) {
        }
    }

    /* 🔄 লিংক ব্যর্থ → ওই পুল থেকেই (নরমাল/১৮+ কখনো মেশে না) অন্য লিংক; ৫ চেষ্টার পরও
       সব ব্যর্থ হলে গ্রেস-ফলব্যাক। 🆕 (v6.7) প্রতিটা রোটেশনেই ফ্রেশ-আইডেন্টিটি —
       কুকি/স্টোরেজ মুছে নতুন UA, তাই নেটওয়ার্কের ক্যাপ-কুকি আর কোনো ইমপ্রেশন আটকায় না।
       blankButLoaded = পেজ লোড হয়েছে ঠিকই কিন্তু ভেতরে কনটেন্ট নেই (সাদা-শেল) —
       সব লিংকই খালি দিলে গ্রেস-ঘড়ি (রিকোয়েস্ট অবশ্যই গেছে, ইউজার আটকানো যাবে না)। */
    private fun rotate(failed: String?, blankButLoaded: Boolean = false) {
        if (started) return
        val now = System.currentTimeMillis()
        if (now - lastRotateAt < 400) return   /* একই ফেইলের ডাবল-কলব্যাক — একবারই যাক */
        lastRotateAt = now
        attempts++
        val next = if (attempts > MAX_ROTATE_ATTEMPTS) "" else RemoteAds.nextDirectLink(adult, stripBust(failed))
        if (next.isBlank()) {
            /* blank-শেল: রিকোয়েস্ট নেটওয়ার্কে গেছে — ঘড়ি চালু; আসল-এরর: ফেক-ইমপ্রেশন নেই — এরর-বক্স */
            if (blankButLoaded) startCountdown() else showFailState()
            return
        }
        failedUrl = (failed ?: "").trim().ifEmpty { currentUrl?.trim() }
        val load = freshIdentity(next)
        currentUrl = load
        loadAt = System.currentTimeMillis()
        finishedOk = false
        finishedAt = 0L
        renderSeen = false
        progressNow = 0
        wv.loadUrl(load)
        ui.removeCallbacks(loadGuard)
        ui.removeCallbacks(startCheck)
        ui.removeCallbacks(blankProbe)
        ui.postDelayed(loadGuard, 1000)
    }

    /* ⏱ অ্যাড-পেজ লোড শেষ — এখন থেকেই ঘড়ি (মালিকের নির্দেশ v6.2):
       adScreenResume এখানেই ডাকা হয় — লোডিং-সময় রিয়েল-ওয়াচ হিসাবে ঢুকবেই না। */
    private fun startCountdown() {
        if (started) return
        started = true
        Ads.adScreenResume(this)
        paint()
        ui.removeCallbacks(loadGuard)
        ui.removeCallbacks(startCheck)
        ui.postDelayed(tick, 250)
    }

    /* 🛟 সব লিংক ব্যর্থ — ফেক-ইমপ্রেশন নেই: এরর-বক্স + 🔄 আবার-চেষ্টা (ইউজার চাপলেই নতুন লিঙ্ক) */
    private fun showFailState() {
        ui.removeCallbacks(tick)
        ui.removeCallbacks(startCheck)
        ui.removeCallbacks(loadGuard)
        ui.removeCallbacks(blankProbe)
        adCount.text = "লোড হয়নি"
        try {
            wv.visibility = View.GONE
        } catch (_: Exception) {
        }
        try {
            findViewById<View>(R.id.adFailBox).visibility = View.VISIBLE
        } catch (_: Exception) {
        }
    }

    /* 🔄 ইউজারের হাতে আবার-চেষ্টা — নতুন র‍্যান্ডম লিংক, পুরো রোটেশন-হিসাব ফ্রেশ */
    private fun retryLoad() {
        try {
            findViewById<View>(R.id.adFailBox).visibility = View.GONE
            wv.visibility = View.VISIBLE
        } catch (_: Exception) {
        }
        attempts = 0
        lastRotateAt = 0L
        renderSeen = false
        finishedOk = false
        finishedAt = 0L
        progressNow = 0
        failedUrl = null
        val next = RemoteAds.directLinkNow(adult)
        if (next.isBlank()) {
            showFailState()
            return
        }
        val load = freshIdentity(next)
        currentUrl = load
        loadAt = System.currentTimeMillis()
        wv.loadUrl(load)
        adCount.text = "লোড হচ্ছে…"
        ui.removeCallbacks(tick)
        ui.removeCallbacks(startCheck)
        ui.removeCallbacks(blankProbe)
        ui.removeCallbacks(loadGuard)
        ui.postDelayed(loadGuard, 1000)
    }

    /* 🛡 (v6.6) জীবিত স্ক্রিনেই নতুন লিঙ্ক — Ads.openDirectLink ডাকে (দ্বিতীয় স্ক্রিন স্ট্যাক বন্ধ) */
    fun swapLink(url: String) {
        started = false
        attempts = 0
        lastRotateAt = 0L
        renderSeen = false
        finishedOk = false
        finishedAt = 0L
        progressNow = 0
        failedUrl = null
        try {
            findViewById<View>(R.id.adFailBox).visibility = View.GONE
            wv.visibility = View.VISIBLE
        } catch (_: Exception) {
        }
        val load = freshIdentity(url)
        currentUrl = load
        loadAt = System.currentTimeMillis()
        adCount.text = "লোড হচ্ছে…"
        ui.removeCallbacks(tick)
        ui.removeCallbacks(startCheck)
        ui.removeCallbacks(blankProbe)
        ui.removeCallbacks(loadGuard)
        wv.loadUrl(load)
        ui.postDelayed(loadGuard, 1000)
    }

    /* ✕/ব্যাক — ঘড়ি শুরুর আগে বেরিয়ে গেলে জমা-সেকেন্ড শূন্য: পরেরবার পুরো সেকেন্ড
       নতুন করে দেখতেই হবে (মালিকের বাইপাস-বন্ধ নির্দেশ v6.5) */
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
        /* ✕ — ঘড়ি শুরুর আগে বেরিয়ে গেলে জমা-সেকেন্ড শূন্য (বাইপাস-বন্ধ v6.5) */
        findViewById<ImageButton>(R.id.adCloseBtn).setOnClickListener { earlyExit() }
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = earlyExit()
        })
        /* 🔄 সব-ফেইল এরর-বক্সের আবার-চেষ্টা (btnAdRetry লেআউটে TextView) */
        findViewById<TextView>(R.id.btnAdRetry).setOnClickListener { retryLoad() }
        /* 🆕 v6.6 স্ক্রিন-অন/অফ যাচাইয়ের জন্য */
        pm = try { getSystemService(POWER_SERVICE) as? PowerManager } catch (_: Exception) { null }
        /* 🆕 v6.2: ঘড়ি লোডের পরেই — ততক্ষণ লোডিং-লেখা */
        adCount.text = "লোড হচ্ছে…"

        wv = findViewById(R.id.adWeb)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.mediaPlaybackRequiresUserGesture = false
        wv.settings.loadsImagesAutomatically = true
        wv.settings.allowFileAccess = false
        /* 🚫 অ্যাড-ব্লক-প্রুফ — ওয়েবভিউ আসল ব্রাউজারের মতোই পরিচয় দেয়:
           UA থেকে "; wv)" টোকেন বাদ — অ্যাড-নেটওয়ার্ক ওয়েবভিউ চিনে ব্লক করতে পারে না */
        wv.settings.userAgentString = WebSettings.getDefaultUserAgent(this)
            .replace("; wv)", ")").replace(" Version/4.0", "")
        cleanUa = wv.settings.userAgentString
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
        /* 🆕 (v6.6) ⑤ ওয়েবভিউর Safe Browsing অ্যাড-ডোমেইনকে "বিপজ্জনক সাইট" মেরে লোড আটকে
           দেয় — মিনি-ব্রাউজারে অফ (অ্যাপ-ডেটা নেই, শুধু অ্যাড-পেজ চলে)
           🛠 বিল্ড-ফিক্স (v6.6-fix3): setSafeBrowsingEnabled মেথডটা WebSettings-এর — WebView-এর
           নয়! ভুল অবজেক্টে ডাকার জন্যই GitHub-বিল্ডে "Unresolved reference:
           setSafeBrowsingEnabled" এরর আসছিল। এখন wv.settings দিয়ে ডাকা হচ্ছে (API 26+)। */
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

            /* 🆕 (v6.6) ① ক্লিন-প্রক্সি — অ্যাডের এন্ট্রি-লিংকটা X-Requested-With ছাড়া এনে দাও।
               ওয়েবভিউ প্রতিটা রিকোয়েস্টে নিজের প্যাকেজ-নামের X-Requested-With হেডার পাঠায় —
               অ্যাড-নেটওয়ার্ক ওই হেডার দেখেই ওয়েবভিউ-অ্যাপ চিনে অ্যাড না দেখিয়ে ব্লক করে।
               ওই হেডার ওয়েবভিউ দিয়ে বাদ দেওয়া যায় না — তাই এন্ট্রি-লিংকটা অ্যাপ নিজেই
               ক্লিন-হেডারে এনে ওয়েবভিউকে দেয়; রিডাইরেক্ট-চেইনের প্রতিটা হপও ক্লিন-হেডারেই
               ফলো করা হয় (cleanFetch), ফাইনাল পেজে <base href> বসিয়ে রিলেটিভ-লিংক ঠিক থাকে।
               বাকি সব রিসোর্স (ব্যানার/স্ক্রিপ্ট) স্বাভাবিক নিয়মেই লোড হয়। */
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val req = request ?: return null
                val url = req.url?.toString() ?: return null
                /* শুধু অ্যাডের এন্ট্রি-লিংক — বাকি সব রিসোর্স WebView নিজেই টানুক */
                if (!url.trim().equals((currentUrl ?: "").trim(), ignoreCase = true)) return null
                if (!url.startsWith("http://") && !url.startsWith("https://")) return null
                return cleanFetch(url, req.requestHeaders)
            }

            /* 🆕 v6.5 — নতুন নেভিগেশন শুরু = রেন্ডার-যাচাই রিসেট (রিডাইরেক্ট-চেইনের
               মাঝের সাদা-খালি শেলে ঘড়ি কোনোদিন চালু হবে না) */
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                if (!started) {
                    renderSeen = false
                    finishedOk = false
                    ui.removeCallbacks(startCheck)
                    ui.removeCallbacks(blankProbe)   /* 🔎 v6.7 — নতুন পেজে পুরনো প্রোব আর নয় */
                }
            }

            /* 🆕 v6.5 — পেজ সত্যিই কিছু আঁকতে শুরু করেছে (API 23+; আগের ফোনে প্রগ্রেস-যাচাইই যথেষ্ট) */
            override fun onPageCommitVisible(view: WebView?, url: String?) {
                if (!started) renderSeen = true
            }

            /* ⏱ পেজ লোড শেষ — সাথে সাথে ঘড়ি নয়: একটু স্থির হউক (রেন্ডার-গেট)।
               🔎 (v6.7) আগে সাদা-পেজ যাচাই (৭০০মিসে) — খালি-শেল পেলে ঘড়ি শুরুর
               আগেই অন্য লিংকে রোটেশন; সত্যিকারের কনটেন্ট পেলে আগের নিয়মেই ঘড়ি। */
            override fun onPageFinished(view: WebView?, url: String?) {
                if (started) return
                if (url != null && failedUrl?.isNotEmpty() == true &&
                    url.trim().equals(failedUrl, ignoreCase = true)
                ) return   /* এরর-পেজের ফিনিশ — রোটেশন ইতিমধ্যে চলছে */
                finishedOk = true
                finishedAt = System.currentTimeMillis()
                ui.removeCallbacks(startCheck)
                ui.removeCallbacks(blankProbe)
                ui.postDelayed(blankProbe, BLANK_PROBE_DELAY_MS)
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
                /* Android 5.x–6.x: পুরনো কলব্যাক — শুধু মূল-পেজের ফেইলেই (সাব-ফ্রেমের URL-ও মিলে যেতে পারে) */
                if (!started && failingUrl != null && failingUrl.trim().equals((currentUrl ?: "").trim(), ignoreCase = true)) {
                    rotate(failingUrl)
                }
            }

            /* 🔄 (v6.6) ③ মূল-পেজের HTTP-এরর (৪xx/৫xx) = অন্য লিংকে রোটেশন —
               আগে এই কলব্যাক ছিলই না, মৃত-লিঙ্কে ১৫ সেকেন্ড সাদা স্ক্রিন ঝুলে থাকত */
            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                if (request?.isForMainFrame == true && !started) rotate(request.url.toString())
            }

            /* 🛡 (v6.6) ④ SSL-এরর — অ্যাড-রিডাইরেক্ট-চেইনে সার্ট-ঝামেলা কমন; আগে এখানেই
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
            val load = freshIdentity(first)   /* 🍪 v6.7 — ১ম লোডেও ফ্রেশ-আইডেন্টিটি */
            currentUrl = load
            loadAt = System.currentTimeMillis()
            wv.loadUrl(load)
            ui.postDelayed(loadGuard, 1000)
        }
    }

    /* 🛡 (v6.6) ক্লিন-ফেচ — অ্যাডের এন্ট্রি-লিংক X-Requested-With ছাড়া আনা।
       রিডাইরেক্ট-চেইনের প্রতিটা হপও ক্লিন-হেডারেই ফলো করা হয় (সর্বোচ্চ ৪ হপ); ফাইনাল
       পেজের ভেতরে <base href> বসিয়ে রিলেটিভ-লিংকও ঠিক রাখা হয়। ব্যর্থ হলে null —
       মানে WebView স্বাভাবিক নিয়মেই লোড করবে (কোনোভাবেই আটকায় না)। */
    private fun cleanFetch(url: String, headers: Map<String, String>?): WebResourceResponse? {
        var c: HttpURLConnection? = null
        var target = url
        var code = 0
        var hops = 0
        try {
            while (hops <= 4) {
                c = URL(target).openConnection() as HttpURLConnection
                c.connectTimeout = 10_000
                c.readTimeout = 15_000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", cleanUa)
                c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                c.setRequestProperty("Accept-Language", "en-US,en;q=0.9,bn;q=0.8")
                if (hops == 0) {
                    /* 🛠 বিল্ড-ফিক্স: c একটা mutable var — ক্লোজারের ভেতরে smart-cast হয় না,
                       তাই সেফ-কল (c?.) ব্যবহার — কম্পাইল-এরর "smart cast impossible" বন্ধ */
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
        }
    }

    /* এনকোডিং-নাম নিরাপদ করে চারসেট অবজেক্ট */
    private fun charsetOf(name: String): java.nio.charset.Charset =
        try { java.nio.charset.Charset.forName(name) } catch (_: Exception) { Charsets.UTF_8 }

    /* ══════════ 💸 (v6.7) ফ্রেশ-আইডেন্টিটি — প্রতি ইমপ্রেশনে ══════════
       অ্যাড-নেটওয়ার্ক ১ম ইমপ্রেশনের পর ফ্রিকোয়েন্সি-ক্যাপ কুকি/DOM-স্টোরেজ বসায় — তারপর
       সব রিকোয়েস্টে খালি-শেল (সাদা পেজ) দেয়; আনইনস্টলে স্টোর মুছে যায় বলে ঠিক ১টা
       অ্যাড আবার আসে (ইউজারের রিপোর্টেরই হুবহু ছবি)। তাই প্রতিটা অ্যাড-লোডের আগেই
       ওয়েবভিউর পুরো "পরিচয়" মুছে ফ্রেশ বানানো হয় — নেটওয়ার্ক প্রতিবার নতুন ভিজিটর
       ভাবে বলে প্রতিবার সত্যিকারের অ্যাড দেয়। (কুকি শুধু মারার আগে-পরে আগে নয় —
       ইমপ্রেশনের মাঝে নেটওয়ার্ক নিজে যা বসাতে চায় বসায়; স্টোরেজ-মুছত শুধু নতুন
       লোডের ঠিক আগে, অ্যাড-স্ক্রিনে ইউজার-ডেটা এমনিতেই কিছুই নেই।) */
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
        if (live === this) live = null   /* 🛡 (v6.6) মরলেই ট্র্যাকিং খালি */
        ui.removeCallbacks(tick)
        ui.removeCallbacks(loadGuard)
        ui.removeCallbacks(startCheck)
        ui.removeCallbacks(blankProbe)
        /* 🔇 ফিক্স-প্যাক — স্ক্রিন বন্ধ হলেই ওয়েবভিউয়ের সব মিডিয়া জোর করে থামাও:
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
