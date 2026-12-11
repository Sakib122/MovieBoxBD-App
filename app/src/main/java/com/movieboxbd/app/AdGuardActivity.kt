package com.movieboxbd.app

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * 🛡 AdGuard — ইন-অ্যাপ অ্যাড-স্ক্রিন (v6.1, মালিকের নির্দেশ):
 *  আগে অ্যাড ফোনের ডিফল্ট ব্রাউজারে খুলত + "টং" সাউন্ডে ব্যাক করতে বলত — ইউজার বিরক্ত।
 *  এখন রেফারেন্স-অ্যাপের মতো অ্যাড অ্যাপের ভেতরেই চলে:
 *      [Ad]  (লোগো) MovieBoxBD.xyz    Close in Ns   (✕)
 *  • উপরের বারে Ad-ব্যাজ + আমাদের লোগো + সাইটের নাম + বাকি সেকেন্ড + লাল ✕
 *  • কাউন্টডাউন শুধু এই স্ক্রিন সামনে থাকার সময়েই এগোয় — অ্যাপ লুকিয়ে বসলে ঘড়ি থামে
 *    (ব্রাউজার-যুগের রিয়েল-কোয়ালিটি গেট অক্ষত)
 *  • শূন্যে নামলেই স্ক্রিন নিজে থেকেই বন্ধ → প্লে/ডাউনলোড/পরের এপিসোড সাথে সাথে চালু
 *  • ✕ সময়ের আগে চাপলে গেট আগের নিয়মেই আংশিক — বাকি সেকেন্ডের সতর্কবার্তা দেখাবে
 *  • গেটের সেকেন্ড, কুলডাউন, লিংক-রোটেশন — সব আগের মতোই অ্যাডমিন প্যানেল থেকে চলে
 */
class AdGuardActivity : AppCompatActivity() {

    private val ui = Handler(Looper.getMainLooper())
    private var remainMs = 0L
    private lateinit var adCount: TextView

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

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ad_guard)

        remainMs = Ads.gateRemainingSec(this).coerceIn(1, 60) * 1000L
        adCount = findViewById(R.id.adCount)
        findViewById<TextView>(R.id.adBrand).text = Config.BRAND
        findViewById<ImageButton>(R.id.adCloseBtn).setOnClickListener { finish() }

        val wv = findViewById<WebView>(R.id.adWeb)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.settings.mediaPlaybackRequiresUserGesture = false
        wv.settings.loadsImagesAutomatically = true
        wv.settings.allowFileAccess = false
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
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                findViewById<ProgressBar>(R.id.adProgress).progress = newProgress
            }
        }
        intent.getStringExtra("url")?.let { wv.loadUrl(it) }
        paint()
    }

    private fun paint() {
        adCount.text = "Close in ${((remainMs + 999) / 1000)}s"
    }

    override fun onResume() {
        super.onResume()
        Ads.adScreenResume(this)     /* ⏱ এখন থেকে আবার সময় গোনা হোক */
        ui.removeCallbacks(tick)
        ui.postDelayed(tick, 250)
    }

    override fun onPause() {
        super.onPause()
        ui.removeCallbacks(tick)
        Ads.adScreenPause(this)      /* স্ক্রিন লুকালে ঘড়ি থেমে যাক — লুকানো সময় গোনা হয় না */
    }
}
