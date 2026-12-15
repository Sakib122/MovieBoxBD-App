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
 * 🛡 AdGuard — ইন-অ্যাপ অ্যাড-স্ক্রিন (v7.1 "Chrome-Clone Instant" ইঞ্জিন, মালিকের নির্দেশ):
 *
 *  💰 মালিকের নতুন নির্দেশ (v7.1) — "এত লোডিং-মোডিং দরকার নেই; ক্লিক করলেই অ্যাড চলবে আর
 *     সেকেন্ড ডাইরেক্ট শুরু হবে; ক্রোমের মতো সেম-টু-সেম করে ফেলো; রোটেশন র্যান্ডমলি ঘুরবে"।
 *
 *  ① ⏱ ক্লিকেই ঘড়ি — স্ক্রিন খোলার মুহূর্তেই কাউন্টডাউন চালু; অ্যাড-পেজ ঘড়ি চলাকালীনই লোড
 *     হয়ে ডার্ক-এরিয়ায় বসে। ঘড়ি স্ক্রিন লুকালে থামে (রিয়েল-ওয়াচ নিয়ম অক্ষত) — আটকায় না।
 *  ② 🕵 Chrome-Clone শিম — প্রতিটা প্রক্সি-করা ডকুমেন্টের <head>-এ JS-শিম: window.chrome,
 *     navigator.plugins/mimeTypes (Chrome PDF প্লাগইন), WebGL-এর UNMASKED vendor/renderer
 *     ("Google Inc. (Qualcomm)" / Adreno), navigator.webdriver=false — ওয়েবভিউর সবচেয়ে
 *     বড় JS-ফিঙ্গারপ্রিন্টগুলো এখন ক্রোমের হুবহু।
 *  ③ 🌐 সবসময় ক্লিন-প্রক্সি — সব ডকুমেন্ট-রিকোয়েস্ট X-Requested-With ছাড়া + কুকি-জার +
 *     রিডাইরেক্ট-চেইন; ঘড়ি চলুক-না-চলুক প্রক্সি বন্ধ হয় না (একসাথে ৩-র ক্যাপ আছে)।
 *  ④ 🧼 স্ক্রিন-খোলায় একবার ফ্রেশ-পরিচয় — কুকি+স্টোরেজ+ক্যাশ মুছা প্রতি গেট-ক্লিকে; রোটেশনের
 *     মাঝে কুকি বাঁচে (চেইন ভাঙে না)। UA এখন স্থায়ী এক Chrome-পরিচয় (প্রতি-ক্লিক রোলেট বাদ —
 *     একই ডিভাইস প্রতিবার ভিন্ন মডেল দাবি করলে বট-সিগন্যাল হয়)।
 *  ⑤ 🔄 সিম্পল রোটেশন — খালি-শেল/লোড-ফেইল/৮সে-টাইমআউটে পুলের পরের লিঙ্ক (এই সেশনে
 *     ব্যর্থগুলো বাদ); দুই-ধাপ native/proxy আর কনটেন্ট-গেটেড ঘড়ি সম্পূর্ণ বাদ।
 *  ⑥ 🍭 সাদা-পেজ অসম্ভব — ওয়েবভিউর ব্যাকগ্রাউন্ড ডার্ক (#0A0F18); ফেইল-বক্স নেই; ঘড়ি শেষে
 *     স্ক্রিন নিজেই বন্ধ।
 *
 *  🛡 নতুন (v7.4 মালিকের "ফুল-অ্যাড বাধ্যতামূলক" নির্দেশ) — মাঝপথে ✕/ব্যাক দিলে যতটুকু
 *  দেখা হলো সব বাতিল: জমা-সেকেন্ড শূন্য, Chrome-ফেরতে ঘড়িও পুরো N সেকেন্ডে রিসেট।
 *  অ্যাড শূন্য (০) থেকে পুরোটা দেখা না হওয়া পর্যন্ত মুভি/ডাউনলোড কিছুই চলবে না —
 *  ফিরে-এলেই "বিজ্ঞাপন বাতিল — আবার দেখুন" পপআপ।
 *
 *  🚀 নতুন (v7.5 মালিকের "১০০% ইন-অ্যাপ" চূড়ান্ত নির্দেশ) — Chrome Custom Tab সম্পূর্ণ
 *  বাদ: অ্যাড এখন সবসময় এই স্ক্রিনের WebView-ইঞ্জিনেই (v7.1 Chrome-Clone ইঞ্জিন) চলবে —
 *  অ্যাপের ভেতরে, ডার্ক-ব্যাকগ্রাউন্ড, কালো/সাদা স্কিন নেই, বাফারিং নেই। টাইম-শেষে
 *  🔊 টং-সাউন্ড + অটো-গেট-পাস। MBXApp-এ WebView-ওয়ার্ম-আপ — প্রথম গেট-ক্লিকেই স্মুথ।
 *
 *  🚨 নতুন (v7.6 "Unlimited Sequential Ad Loading" — ২য়/৩য় ক্লিকে কালো-স্ক্রিন বাগ ফিক্স):
 *  রুট-কজ: onDestroy-এর pauseTimers() প্রসেস-গ্লোবাল — প্রথম অ্যাড বন্ধ করাই অ্যাপের
 *  সব WebView-এর JS/মিডিয়া-টাইমার চিরতরে ফ্রিজ করত → পরের ক্লিকে পেজ খালি শেল (কালো)।
 *  ফিক্স: ① pauseTimers() সম্পূর্ণ বাদ ② প্রতি স্ক্রিনে ডিফেন্সিভ resumeTimers() ③ রোটেশন
 *  অসীম-চক্র (পুল শেষ → tried-রিসেট → আবার; এক-লিংক পুলে রিবাস্ট-রিলোড) ④ লোড-দশায়
 *  ব্র্যান্ডেড "বিজ্ঞাপন লোড হচ্ছে…" স্ট্যাটাস — খালি কালো/সাদা এরিয়া অসম্ভব।
 *  প্রতি ক্লিকে অ্যাড-লোড সম্পূর্ণ স্বাধীন — ১ম, ২য়, ৩য়… সব ক্লিকে নতুন অ্যাড।
 *
 *  আগের নিয়ম অক্ষত: Ad-বার, ✕/ব্যাকে আগে-গেলে পপআপ + শূন্য-থেকে-রিস্টার্ট, নরমাল/১৮+
 *  লিঙ্ক-পুল কখনো মেশে না, জীবিত স্ক্রিনে দ্বিতীয় অ্যাড-স্ক্রিন খোলে না।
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
    private var startedAtMs = 0L         /* ⏱ এই অ্যাড-স্ক্রিন মোট কবে খুললো */
    private var loadAt = 0L              /* এই লিঙ্ক কবে লোড শুরু হলো (টাইমআউট-যাচাই) */
    private var lastRotateAt = 0L        /* দুই-কলব্যাক ডিবাউন্স — একই ফেইলে একবারই রোটেশন */
    private var failedUrl: String? = null /* যে লিঙ্কে লোড-ফেইল — ওই এরর-পেজের onPageFinished ঘড়ি চালু করবে না */
    private var currentUrl: String? = null
    private var adult = false
    private val triedLinks = HashSet<String>()   /* এই স্ক্রিন-সেশনে যেগুলো ব্যর্থ হয়েছে — আর ফেরে না */
    private var cleanUa: String = ""     /* ক্লিন-প্রক্সির ক্রোম-মতো UA */
    private var pm: PowerManager? = null /* স্ক্রিন-অন/অফ যাচাই */
    /* 🌐 প্রক্সি-সমান্তরাল-ক্যাপ — একসাথে ৩-এর বেশি ক্লিন-ফেচ নয় (নেট/ব্যাকএন্ড চাপ বাঁচে) */
    private val fetchBusy = AtomicInteger(0)
    private lateinit var adCount: TextView
    private lateinit var wv: WebView
    /* 🚀 (v7.3) Chrome Custom Tab মোড — অ্যাড Chrome-এর আসল ইঞ্জিনে চলে (মালিকের টেস্ট-প্রমাণ:
       আসল ব্রাউজারে প্রতিবারই অ্যাড আসে, WebView-মিনিব্রাউজারে কালো-পেজ)। আর Ad-বার + ঘড়ি
       (MovieBoxBD লোগো + "Close in Ns") এই স্ক্রিনেই ফেরত — মালিকের "টাইমিং + টাইম-শেষে
       অটো-গেট-পাস" নির্দেশ। ঘড়ি চলে শুধু অ্যাড (CT) সামনে থাকার সময়; আগে ফিরে এলে বাকি-সময়
       দেখায় + "আবার খুলুন" বাটন = টাটকা লিঙ্কে টাটকা ইমপ্রেশন। */
    private var ctMode = false          /* ইনটেন্ট-এক্সট্রা "ct" — ইন-অ্যাপ মোডের নতুন ইঞ্জিন */
    private var ctUp = false            /* Chrome Custom Tab এখন উপরে (অ্যাড চোখের সামনে) */
    private var settled = false         /* গেট-ফলাফল লেখা হয়ে গেছে (complete / aborted) */
    private var ctUrl: String? = null   /* CT-তে যে লিঙ্ক খোলা */
    private lateinit var adReopen: TextView
    private lateinit var adStatus: TextView   /* 🎬 (v7.6) লোড-দশার ব্র্যান্ডেড স্ট্যাটাস */

    companion object {
        @Volatile var live: AdGuardActivity? = null

        /* ⏱ গেট-কনস্ট্যান্ট (v6.9 — মালিকের "১০ সেকেন্ডে অ্যাড" নির্দেশ অনুযায়ী টাইট) */
        private const val LOAD_TIMEOUT_MS = 8_000L          /* এক লিংকে সর্বোচ্চ ৮ সেকেন্ড */
        /* ♾️ (v7.6) MAX_ROTATE_ATTEMPTS বাদ — রোটেশন এখন অসীম-চক্র; খালি পুলে
           tried-রিসেট করে আবার ঘোরা হয়, তাই চেষ্টা-ক্যাপ আর দরকার নেই */
        private const val PROBE_FIRST_MS = 700L             /* 🔍 প্রথম প্রোব */
        private const val PROBE_INTERVAL_MS = 700L          /* 🔍 পরের প্রতিটা প্রোব */
        private const val PROBE_MAX = 4                     /* 🔍 মোট ৪ বার (~২.৮ সে) — ধীর অ্যাড-পেজও বাঁচে */
        /* 🕵 (v7.1) Chrome-Clone শিম — ওয়েবভিউর JS-ফিঙ্গাপ্রিনট ক্রোমের হুবহৃ
           window.chrome + navigator.plugins/mimeTypes + WebGL vendor/renderer + webdriver=false.
           ক্লিন-প্রক্সির সব ডকুমেন্টে <head> এর শুরুতেই বসে — অ্যাড-নেটওয়ার্ক ওয়েবভিউ চিনতে পারে না */
        private const val CHROME_SHIM = "(function(){if(window.__mbxShim)return;window.__mbxShim=1;" +
            "try{if(!window.chrome||!window.chrome.runtime){window.chrome=window.chrome||{};window.chrome.runtime=window.chrome.runtime||{connect:function(){},sendMessage:function(){},id:undefined};window.chrome.app={isInstalled:false,InstallState:{DISABLED:'DISABLED',INSTALLED:'INSTALLED',NOT_INSTALLED:'NOT_INSTALLED'},RunningState:{CANNOT_RUN:'CANNOT_RUN',READY_TO_RUN:'READY_TO_RUN',RUNNING:'RUNNING'},getDetails:function(){return null},getIsInstalled:function(){return false},installState:function(){return 'disabled'},runningState:function(){return 'cannot_run'}};window.chrome.csi=function(){return{startE:Date.now(),onloadT:Date.now(),pageT:Math.round(performance.now()),tran:15}};window.chrome.loadTimes=function(){return{}};}}catch(e){}" +
            "try{Object.defineProperty(navigator,'webdriver',{get:function(){return false}});}catch(e){}" +
            "try{var P=function(n){this.name=n;this.description=n+' PDF Plugin';this.filename=n.toLowerCase().replace(/ /g,'')+'.pdf';this.length=1;this.item=function(i){return this};this.namedItem=function(x){return this}};" +
            "var PL=[new P('Chrome PDF Viewer'),new P('Chromium PDF Viewer'),new P('Microsoft Edge PDF Viewer'),new P('PDF Viewer'),new P('WebKit built-in PDF')];" +
            "Object.defineProperty(navigator,'plugins',{get:function(){var a={length:PL.length,item:function(i){return PL[i]||null},namedItem:function(x){for(var i=0;i<PL.length;i++)if(PL[i].name===x)return PL[i];return null},refresh:function(){}};for(var i=0;i<PL.length;i++){a[i]=PL[i];a[PL[i].name]=PL[i];}return a;}});}catch(e){}" +
            "try{var MT=[{type:'application/pdf',suffixes:'pdf',description:'Portable Document Format'}];Object.defineProperty(navigator,'mimeTypes',{get:function(){var a={length:MT.length,item:function(i){return MT[i]||null},namedItem:function(x){for(var i=0;i<MT.length;i++)if(MT[i].type===x)return MT[i];return null}};for(var i=0;i<MT.length;i++){a[MT[i].type]=MT[i];}return a;}});}catch(e){}" +
            "try{var V='Google Inc. (Qualcomm)',R='ANGLE (Qualcomm, Adreno (TM), OpenGL ES 3.2)';var gp=WebGLRenderingContext.prototype.getParameter;WebGLRenderingContext.prototype.getParameter=function(p){try{if(p===37445)return V;if(p===37446)return R;}catch(e){}return gp.call(this,p)};" +
            "if(window.WebGL2RenderingContext){var gp2=WebGL2RenderingContext.prototype.getParameter;WebGL2RenderingContext.prototype.getParameter=function(p){try{if(p===37445)return V;if(p===37446)return R;}catch(e){}return gp2.call(this,p)};}}catch(e){}" +
            "})();"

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
                /* 🚀 (v7.5) টাইম-শেষ = 🔊 টং-সাউন্ড + অটো-গেট-পাস — ইউজার অ্যাপের ভেতরেই
                   দেখছে, ঘড়ি শূন্যে নামলেই টং বাজবে + এক বিট পরে স্ক্রিন নিজে বন্ধ,
                   গেট পাস — ইউজার সরাসরি ভিডিও। (আগে টং শুধু বাইরের-ব্রাউজার-যুগে ছিল,
                   v7.3-এ শিডিউল-কল বাদ পড়ে মরা কোড হয়ে গিয়েছিল — এখন আবার জীবন্ত) */
                settled = true
                try { GateSignal.fire(this@AdGuardActivity) } catch (_: Exception) { }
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
            /* (v7.1) ঘড়ি চলুক-না-চলুক, ৮ সেকেন্ডে লোড না হলে পরের লিঙ্কে */
            if (System.currentTimeMillis() - loadAt > LOAD_TIMEOUT_MS) {
                rotate(currentUrl)
                return
            }
            ui.postDelayed(this, 1000)
        }
    }

    private val blankProbe: Runnable = Runnable { probeBlank() }

    /* 🔍 (v7.1) দৃশ্যমান-কনটেন্ট প্রোব — ঘড়ির গেট নয় (ঘড়ি তো চলছেই), শুধু রোটেশনের সিদ্ধান্ত:
       ১ৗ1 পিক্সেল/লুকানো iframe আর "কনটেন্ট" গণ্য নয়; অন্তত একটা চোখে দেখা (≥40px)
       ছবি/iframe/ভিডিও বা যথেষ্ট লেখা = পেজ জীবন্ত। ৪ প্রোবেও খালি → পরের লিঙ্ক। */
    private fun probeBlank() {
        if (currentUrl == null) return
        val js = "(function(){try{var b=document.body;if(!b)return 1;" +
                "var t=(b.innerText||'').trim().length;" +
                "var m=0;var el=b.querySelectorAll('img,iframe,canvas,video,embed,object,svg');" +
                "for(var i=0;i<el.length;i++){try{var e=el[i];var w=e.offsetWidth,h=e.offsetHeight;" +
                "if(w>=40&&h>=40&&e.offsetParent!==null){m++;}}catch(x){}}" +
                "var n=b.querySelectorAll('*').length;" +
                "return (t<12&&m<1&&n<15)?1:0;}catch(e){return 2;}})()"
        try {
            wv.evaluateJavascript(js) { v ->
                if (v != "1") {
                    /* 0 = কনটেন্ট আছে, 2 = যাচাই সম্ভব নয় — দুটোই "সত্যিকারের পেজ" গণ্য */
                    contentOk = true
                } else {
                    probesLeft--
                    if (probesLeft > 0) {
                        ui.postDelayed(blankProbe, PROBE_INTERVAL_MS)
                    } else {
                        /* 🔄 (v7.6) খালি-শেল নিশ্চিত — পরের লিঙ্কে; ক্যাপ নেই, ঘড়ি চলেই থাকে */
                        rotate(currentUrl, true)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    /* 🔄 (v7.1) সিমপল রোটেশন — এই সেষনে ব্যর্থ লিঙ্ক বাদ দিয়ে পুলের পরের লিঙ্ক;
       ঘড়ি থামায় না, ইউজার দেখবে ডার্ক-এরিয়া নয় তো নতুন অ্যাড; নরমাল/১৮+ পুল কখনো মেশে না। */
    private fun rotate(failed: String?, blankButLoaded: Boolean = false) {
        if (currentUrl == null) return
        val now = System.currentTimeMillis()
        if (now - lastRotateAt < 400) return
        lastRotateAt = now
        val cur = stripBust(currentUrl)?.trim().orEmpty()
        triedLinks.add(cur)
        var next = RemoteAds.nextDirectLink(adult, cur, triedLinks)
        /* ♾️ (v7.6) পুল শেষ — চক্র শুরু থেকে আবার: tried-তালিকা পুরো খালি করে নতুন রাউন্ড
           (নতুন cb= ট্যাগে টাটকা রিকোয়েস্ট; ব্যর্থ লিঙ্কও দ্বিতীয় রাউন্ডে ফিরে পারে)।
           এক-লিংক পুলে ওই লিঙ্কই রিবাস্ট-রিলোড — রোটেশন কখনো হাল ছাড়ে না। */
        if (next.isBlank()) {
            triedLinks.clear()
            next = RemoteAds.nextDirectLink(adult, cur, triedLinks)
            if (next.isBlank() && cur.isNotBlank()) next = cur   /* পুল = শুধু এই লিঙ্ক */
        }
        if (next.isBlank()) return   /* পুল একদম খালি (প্যানেল-কনফিগ নেই) — ঘড়ি তো চলছেই */
        failedUrl = (failed ?: "").trim().ifEmpty { currentUrl?.trim() }
        loadNewLink(next)
    }

    private fun loadNewLink(next: String) {
        /* 👮 (v7.1) প্রতি লোডে আর পরিচয়-মুছা নয় — কুকি/স্টোরেজ স্ক্রিন-খোলায় একবারই ফ্রেশ;
           রোটেশনের মাঝে সেশন-কুকি বাঁচে — অ্যাড-নেটওয়ার্কের রিডাইরেক্ট/কুকি-চেইন ভাঙে না */
        val load = bust(next)
        currentUrl = load
        loadAt = System.currentTimeMillis()
        finishedOk = false
        finishedAt = 0L
        contentOk = false
        probesLeft = 0
        progressNow = 0
        /* 🎬 (v7.6) লোড-দশা স্পষ্ট — অ্যাড নেটওয়ার্ক থেকে আসার মুহূর্ত পর্যন্ত ব্র্যান্ডেড
           স্ট্যাটাস দেখাও; খালি কালো/সাদা এরিয়া অসম্ভব। রেন্ডার শুরু হলেই লুকায় (নিচে)। */
        try { adStatus.visibility = View.VISIBLE } catch (_: Exception) { }
        wv.loadUrl(load)
        ui.removeCallbacks(loadGuard)
        ui.removeCallbacks(blankProbe)
        ui.postDelayed(loadGuard, 1000)
    }

    /* ⏱ (v7.1) ক্লিকের মুহূর্তেই ঘড়ি চালু — "অ্যাড আসবে, সেকেন্ড ডাইরেক্ট শুরু" (মালিকের নির্দেশ)।
       অ্যাড-পেজ ঘড়ি চলাকালীনই লোড হতে থাকে; স্ক্রিন লুকালে ঘড়ি থামে (রিয়েল-ওয়াচ অক্ষত)। */
    private fun startCountdown() {
        if (started) return
        started = true
        if (!ctMode) Ads.adScreenResume(this)   /* 🚀 CT-মোডে ঘড়ি এখানেই (remainMs) — Ads-জোড়া দরকার নেই */
        paint()
        ui.removeCallbacks(loadGuard)
        ui.removeCallbacks(blankProbe)
        ui.postDelayed(tick, 250)
    }

    /* 🚀 (v7.3) অ্যাড Chrome Custom Tab-এ খোলো — ক্লিকের ~৩০০ms পরেই Chrome উপরে উঠে
       আসল অ্যাড দেখায় (এক-লোড, সাথে সাথে)। ব্রাউজার না থাকলে (বিরল) v7.1-এর
       WebView-ইঞ্জিনই ফলব্যাক — loadNewLink সব পুরনো নিয়মসহ। */
    private fun openCt() {
        if (isFinishing || isDestroyed) return
        val target = ctUrl ?: return
        if (CtAds.open(this, target)) {
            ctUp = true
            adReopen.visibility = View.GONE
            /* Chrome এখন স্ক্রিন ঢেকে দিয়েছে — ঘড়ি চলতেই থাকবে (CT-মোডে onPause থামায় না);
               শূন্যে নামলেই tick নিজেই গেট পাস করে স্ক্রিন বন্ধ করবে */
            ui.removeCallbacks(tick)
            ui.postDelayed(tick, 250)
        } else {
            loadNewLink(target)   /* ব্রাউজার নেই — WebView-ফলব্যাক */
        }
    }

    /* 🔁 আগে ফিরে এসে বাকি-সময় বাকি — "আবার খুলুন" = টাটকা লিঙ্কে টাটকা ইমপ্রেশন (পুল-রোটেশন);
       প্লে-গেটে জমা-কন্টিনিউ (v5.2 নিয়ম) — ঘড়ি শূন্য থেকে নয়, বাকি-সেকেন্ড থেকেই চলবে */
    private fun reopenCt() {
        val prev = ctUrl.orEmpty()
        val next = RemoteAds.nextDirectLink(adult, prev, setOf(prev))
        if (next.isNotBlank()) ctUrl = next
        openCt()
    }

    /* 🛡 জীবিত স্ক্রিনেই নতুন লিঙ্ক — Ads.openDirectLink ডাকে (দ্বিতীয় স্ক্রিন স্ট্যাক বন্ধ) */
    fun swapLink(url: String) {
        /* 🚀 (v7.3) CT-মোডে জীবিত স্ক্রিন = টাটকা লিঙ্কে টাটকা CT */
        if (ctMode) {
            ctUrl = url
            if (!ctUp) openCt()
            return
        }
        /* (v7.1) ঘড়ি চলতেই থাকে — শুধু নতুন লিঙ্ক বসে; প্রোব/চেষ্টা-রাজ্য ফ্রেশ */
        lastRotateAt = 0L
        finishedOk = false
        finishedAt = 0L
        contentOk = false
        probesLeft = 0
        progressNow = 0
        failedUrl = null
        triedLinks.clear()
        loadNewLink(url)
    }

    /* ✕/ব্যাক — ঘড়ি শুরুর আগে বেরিয়ে গেলে জমা-সেকেন্ড শূন্য: পরেরবার পুরো সেকেন্ড
       নতুন করে দেখতেই হবে (বাইপাস-বন্ধ) */
    private fun earlyExit() {
        if (!started) {
            settled = true
            Ads.adScreenAborted(this)
        }
        finish()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ad_guard)
        live = this

        remainMs = Ads.gateRemainingSec(this).coerceIn(1, 60) * 1000L
        adult = intent.getBooleanExtra("adult", Ads.adultNow)
        /* 🚀 (v7.3) CT-মোড — ইন-অ্যাপ মোডের অ্যাড এখন Chrome Custom Tab-এ (openDirectLink পাঠায়) */
        ctMode = intent.getBooleanExtra("ct", false)
        adCount = findViewById(R.id.adCount)
        findViewById<TextView>(R.id.adBrand).text = Config.BRAND
        findViewById<ImageButton>(R.id.adCloseBtn).setOnClickListener { earlyExit() }
        /* 🔁 (v7.3) "আবার খুলুন" — আগে ফিরে এসে বাকি-সময় বাকি থাকলে বোতামটা দেখা যাবে */
        adReopen = findViewById(R.id.adReopen)
        adReopen.setOnClickListener { reopenCt() }
        /* 🎬 (v7.6) লোড-স্ট্যাটাস — অ্যাড রেন্ডার হওয়া পর্যন্ত "বিজ্ঞাপন লোড হচ্ছে…" বসে থাকে */
        adStatus = findViewById(R.id.adStatus)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = earlyExit()
        })
        pm = try { getSystemService(POWER_SERVICE) as? PowerManager } catch (_: Exception) { null }
        adCount.text = "লোড হচ্ছে…"

        wv = findViewById(R.id.adWeb)
        /* 🚨 (v7.6 রুট-কজ ফিক্স) ডিফেন্সিভ resumeTimers() — পুরনো v7.4/v7.5-এর pauseTimers()
           প্রসেস-গ্লোবাল ফ্রিজ বসিয়ে দিয়েছিল; আপগ্রেড করা ফোনে প্রথম অ্যাড-ক্লিকেই ওই ফ্রিজ
           তুলে দিচ্ছি — জেএস/মিডিয়া/রেন্ডার-টাইমার স্বাভাবিক গতিতে ফেরে, অ্যাড লোড হয়।
           (নতুন ইনস্টলে ক্ষতি নেই — resumeTimers আন-ফ্রিজড অবস্থায় no-op) */
        try { wv.resumeTimers() } catch (_: Exception) { }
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

            /* 🌐 (v7.1) ক্রোম-মতো ক্লিন-প্রক্সি — এখন সবসময় চালৃ (ঘড়ি তো ক্লিকেই চলে):
               পেজের সব ডকুমেন্ট-রিকোয়েস্ট (মূল-পেজ + অ্যাড-iframe) X-Requested-With ছাড়া
               ক্লিন-হেডারে আনা হয় + Chrome-Clone শিম বসে। একসাথে ৩-র বেশি নয়;
               ব্যর্থ হলে null — WebView স্বাভাবিক নিয়মেই লোড করবে (কোনোভাবেই আটকায় না)। */
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val req = request ?: return null
                val url = req.url?.toString() ?: return null
                if (!url.startsWith("http://") && !url.startsWith("https://")) return null
                if (req.method != "GET") return null
                val accept = req.requestHeaders?.get("Accept") ?: ""
                val isDocument = req.isForMainFrame || accept.contains("text/html")
                if (!isDocument) return null
                if (fetchBusy.get() >= 3) return null
                return cleanFetch(url, req.requestHeaders)
            }

            /* নতুন নেভিগেশন শুরু = প্রোব-রাজ্য রিসেট (রিডাইরেক্ট-চেইনের মাঝের পেজে পুরনো প্রোব নয়) */
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                contentOk = false
                probesLeft = 0
                finishedOk = false
                ui.removeCallbacks(blankProbe)
            }

            /* 🔍 (v7.1) পেজ লোড শেষ = শুধু প্রোব (রোটেশনের সিদ্ধান্ত) — ঘড়ির সাথে সম্পর্ক নেই,
               ঘড়ি তো ক্লিকেই চলে। খালি-শেল ধরা পড়লে rotate() পরের লিঙ্কে যায়। */
            override fun onPageFinished(view: WebView?, url: String?) {
                if (url != null && failedUrl?.isNotEmpty() == true &&
                    url.trim().equals(failedUrl, ignoreCase = true)
                ) return   /* ইয়র-পেজের ফিনিশ — রোটেশন ইতিমধ্যে চলছে */
                finishedOk = true
                finishedAt = System.currentTimeMillis()
                probesLeft = PROBE_MAX
                ui.removeCallbacks(blankProbe)
                ui.postDelayed(blankProbe, PROBE_FIRST_MS)
            }

            /* 🔄 মূল পেজ লোড ব্যর্থ (নেট-ইয়র/৮্৯্৯) = পরের লিঙ্কে অটো-রোটেশন — ঘড়ি চলতেই থাকে;
               সাব-ফ্রেম (ব্যানার) ইয়রে কিছু হয় না — পেজ চলতেই থাকে */
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true) rotate(request.url.toString())
            }

            @Deprecated("Deprecated in Java")
            @Suppress("DEPRECATION")
            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                /* Android 5.x–6.x: পুরনো কলব্যাক — শুধু মূল-পেজের ফেইলেই */
                if (failingUrl != null && failingUrl.trim().equals((currentUrl ?: "").trim(), ignoreCase = true)) {
                    rotate(failingUrl)
                }
            }

            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                if (request?.isForMainFrame == true) rotate(request.url.toString())
            }

            /* 🛡 SSL-ইয়র — অ্যাড-রিডাইরেক্ট-চেইনে সার্ট-ঝামেলা কমন; মিনি-ব্রাউজারে ইউজার-ডেটা
               নেই — এগিয়ে যাওয়াই ঠিক */
            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: android.net.http.SslError?) {
                try { handler?.proceed() } catch (_: Exception) { }
            }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressNow = newProgress   /* রেন্ডার-গেটের যাচাইয়ে লাগবে */
                findViewById<ProgressBar>(R.id.adProgress).progress = newProgress
                /* 🎬 (v7.6) পেজ আসতে শুরু করেছে (≥৪০%) — লোড-স্ট্যাটাস সরিয়ে দাও;
                   এরপর খালি শেল ধরা পড়লে probeBlank রোটেশনে আবার বসিয়ে দেবে */
                if (newProgress >= 40) {
                    try { adStatus.visibility = View.GONE } catch (_: Exception) { }
                }
            }
        }
        intent.getStringExtra("url")?.let { first ->
            startedAtMs = System.currentTimeMillis()
            triedLinks.clear()
            if (ctMode) {
                /* 🚀 (v7.3) CT-মোড — WebView লোড নয়; ~৩০০ms পরেই Chrome Custom Tab উপরে
                   (Ad-বার + ঘড়ি ততক্ষণে সামনে), টাইম-শেষে অটো-গেট-পাস */
                ctUrl = first
                ui.postDelayed({ openCt() }, 300)
            } else {
                freshScreen()
                loadNewLink(first)
            }
        }
        /* 🆕 (v7.1) ক্লিকের মুহূর্তেই ঘড়ি — অ্যাড আসবে, সেকেন্ড ডাইরেক্ট শুরু (মালিকের নির্দেশ) */
        startCountdown()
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
            val out = injectHead(html, target)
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

    /* ══════════ 🧼 ফ্রেশ-আইডেন্টিটি — স্ক্রিন-খোলায় একবারই (v7.1) ॐ═════════
       অ্যাড-নেটওয়ার্কের ক্যাপ-কুকি/ডিভাইস-ফ্ল্যাগ যেন আগের ইমপ্রেশন থেকে না আসে — প্রতিটা
       অ্যাড-স্ক্রিন খোলার সময় একবার কুকি+স্টোরেজ+ক্যাশ মুছে নতুন ভিজিটর-পরিচয়; রোটেশনের
       মাঝে আর মুছা হয় না — চেইন ভাঙলে অ্যাড আরও ভাঙে (v7.0-ের শিক্ষা)।
       🎭 UA-রোলেট বাদ — একই ডিভাইস প্রতি ক্লিকে ভিন্ন মডেল দাবি করলে বট-সিগন্যাল হয়;
       এখন স্থায়ী এক Chrome-পরিচয় (অন-লোডের WebView-UA থেকে "; wv)" বাদ করা অবস্থ)। */
    private fun freshScreen() {
        try {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            try { cm.setAcceptThirdPartyCookies(wv, true) } catch (_: Exception) { }
            cm.removeAllCookies(null)
            cm.removeSessionCookies(null)
            cm.flush()
        } catch (_: Exception) { }
        try { WebStorage.getInstance().deleteAllData() } catch (_: Exception) { }
        try {
            wv.clearCache(true)
            wv.clearHistory()
            wv.clearFormData()
        } catch (_: Exception) { }
    }

    /* 🎲 ইয়েন্ট্রি-লিঙ্কে ইুনিক cb= ট্যাগ — মাঝের ক্যাশ/নেটওয়ার্ক-ডিডুপ পুরনো খালি-উত্তর দিতে পারে না */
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

    /* <head> ইনজেকশন — <base href> + Chrome-Clone শিম (প্রতিটা প্রক্সি-করা ডকুমেন্টে) */
    private fun injectHead(html: String, baseUrl: String): String {
        val shim = "<script>" + CHROME_SHIM + "</script>"
        val baseTag = "<base href=\"$baseUrl\">"
        val inject = (if (html.contains("<base", ignoreCase = true)) "" else baseTag) + shim
        val m = Regex("(?i)<head[^>]*>").find(html)
        return if (m != null) {
            html.substring(0, m.range.last + 1) + inject + html.substring(m.range.last + 1)
        } else inject + html
    }

    private fun paint() {
        adCount.text = "Close in ${((remainMs + 999) / 1000)}s"
    }

    override fun onResume() {
        super.onResume()
        if (ctUp) {
            /* 🛡 (v7.4 মালিকের ফুল-অ্যাড নিয়ম) Chrome থেকে সময়ের আগে ফিরে এসেছি = রুল-ব্রেক:
               যতটুকু অ্যাড দেখা হলো সব বাতিল — ঘড়ি আবার পুরো N সেকেন্ড (০ থেকে) বসে যাবে।
               "আবার খুলুন" চাপলে টাটকা লিঙ্কে টাটকা অ্যাড, শূন্য থেকে পুরোটা দেখতেই হবে। */
            ctUp = false
            ui.removeCallbacks(tick)
            ui.removeCallbacks(loadGuard)
            if (started && remainMs > 0) {
                remainMs = Ads.gateRemainingSec(this).coerceIn(1, 60) * 1000L
                adReopen.visibility = View.VISIBLE
                adCount.text = "বাতিল! আবার দিলে ${RemoteAds.watchSeconds()} সেকেন্ড ০ থেকে"
            }
            return
        }
        if (started) {
            if (!ctMode) Ads.adScreenResume(this)   /* ⏱ WebView-ফলব্যাকের আগের নিয়ম */
            ui.removeCallbacks(tick)
            ui.postDelayed(tick, 250)
        }
    }

    override fun onPause() {
        super.onPause()
        if (ctUp) return   /* 🚀 CT-মোডে Chrome উপরে = অ্যাড দেখার সময় — ঘড়ি চলতেই থাকবে */
        ui.removeCallbacks(tick)
        ui.removeCallbacks(loadGuard)
        if (!ctMode) Ads.adScreenPause(this)   /* স্ক্রিন লুকালে ঘড়ি থামে — লুকানো সময় গোনা হয় না */
    }

    override fun onDestroy() {
        super.onDestroy()
        if (live === this) live = null   /* মরলেই ট্র্যাকিং খালি */
        /* 🛡 (v7.4 মালিকের ফুল-অ্যাড নিয়ম) গেট-ফলাফল ছাড়াই স্ক্রিন মরলে (✕/ব্যাক/সিস্টেম) —
           যতটুকু অ্যাড দেখা হলো সব বাতিল: জমা-সেকেন্ড শূন্য। পরেরবার অ্যাড শূন্য (০) থেকে
           পুরো N সেকেন্ড নতুন করে দেখতেই হবে — মাঝপথে ব্যাক দিয়ে বাকি-সময় থেকে চালানোর
           বাইপাস এখন সম্পূর্ণ বন্ধ (CT + WebView-ফলব্যাক দুই মোডেই)। */
        if (started && !settled) {
            Ads.adScreenAborted(this)
        }
        ui.removeCallbacks(tick)
        ui.removeCallbacks(loadGuard)
        ui.removeCallbacks(blankProbe)
        /* 🔇 স্ক্রিন বন্ধ হলেই ওয়েবভিউয়ের সব মিডিয়া জোর করে থামাও:
           ① ব্ল্যাঙ্ক-লোড + পজ ② ভিউ-ট্রি থেকে বাদ দিয়ে ডেস্ট্রয় — অ্যাডের কোনো শব্দ
           পেছনে টিকে থাকতে পারবে না।
           🚨 (v7.6 রুট-কজ ফিক্স) pauseTimers() এখন এখানে সম্পূর্ণ বাদ — ওটা প্রসেস-গ্লোবাল:
           এক অ্যাড-স্ক্রিন বন্ধ হলে অ্যাপের সব WebView-এর JS/মিডিয়া/রেন্ডার-টাইমার চিরতরে
           ফ্রিজ হয়ে যেত → পরের ক্লিকে অ্যাড-পেজ খালি শেল (কালো স্ক্রিন)। onPause()+destroy
           এই স্ক্রিনের মিডিয়া থামানোর জন্য যথেষ্ট; গ্লোবাল সুইচ আর ছোঁয়া হয় না। */
        try {
            wv.loadUrl("about:blank")
            wv.onPause()
        } catch (_: Exception) {
        }
        try {
            (wv.parent as? android.view.ViewGroup)?.removeView(wv)
            wv.destroy()
        } catch (_: Exception) {
        }
    }

}
