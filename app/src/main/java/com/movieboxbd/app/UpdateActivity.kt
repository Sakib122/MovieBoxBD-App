package com.movieboxbd.app

import android.app.Activity
import android.app.DownloadManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView

/**
 * 🚀 (v7.8) ফ্রেন্ড-স্টাইল আপডেট-শিট — স্ক্রিনের নিচে স্লিড-আপ কার্ড।
 *
 * ফ্লো: ট্যাপ "এখনই আপডেট করো" → DownloadManager ইন-অ্যাপ ডাউনলোড → শিটের ভেতরেই
 * রিয়েল প্রগ্রেস (৪০০ms পোলিং) → শেষ হলে APK-সাইন SHA-256 যাচাই (Updater.TRUSTED_CERT)
 * → ✓ সবুজ "সাইন-ভেরিফায়েড" → সিস্টেম-ইনস্টলার নিজেই খোলে (Updater-এর রিসিভার)
 * → শিট বন্ধ। সাইন না মিললে ইনস্টল বন্ধ + লাল সতর্কবার্তা।
 *
 * পুরনো ভার্সন (v4.3+) এই শিট ছাড়াই একই ইঞ্জিন দিয়ে আপডেট করে — ওরা একবার
 * v7.8-এ ঢুকলেই এই নতুন UI পায়; v2.x-যুগ (ভিন্ন-সাইনিং) প্যানেলের গাইড-পেজ পায়।
 */
class UpdateActivity : Activity() {

    private var info = Updater.Info(0, "", "", "")
    private var dlId = -1L
    private var downloading = false
    private var laterModeBrowser = false

    private lateinit var btn: Button
    private lateinit var later: TextView
    private lateinit var sub: TextView
    private lateinit var trust: TextView
    private lateinit var msg: TextView
    private lateinit var status: TextView
    private lateinit var note: TextView
    private lateinit var bar: ProgressBar

    private val ui = Handler(Looper.getMainLooper())

    /* 🔴 লাল / 🟢 সবুজ / 🟡 মিউটেড — স্ট্যাটাস-রঙ */
    private val RED = 0xFFF4511E.toInt()
    private val GREEN = 0xFF3DDC84.toInt()
    private val MUTED = 0xFF8FA3BF.toInt()

    private val poll = object : Runnable {
        override fun run() {
            if (!downloading || dlId <= 0) return
            val st = Updater.downloadProgress(this@UpdateActivity, dlId) ?: run {
                ui.postDelayed(this, 400L); return
            }
            val pct = st[0]; val so = st[1]; val tot = st[2]; val stat = st[3]
            when (stat) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    downloading = false
                    /* ইনস্টলার খোলা Updater-এর রিসিভারই করে (সাইন-ভেরিফাই-সহ); শিট শুধু দেখায় */
                    val file = Updater.downloadedFile(this@UpdateActivity)
                    val ok = file?.let { Updater.verifyApkSignature(this@UpdateActivity, it) }
                    if (ok == false) {
                        trust.setTextColor(RED)
                        trust.text = "⚠ সাইন-ভেরিফিকেশন ফেল — ইনস্টল বন্ধ করা হলো"
                        bar.visibility = View.GONE
                        status.setTextColor(RED)
                        status.text = "ফাইল মুছে ফেলা হয়েছে। প্যানেলের লিঙ্ক যাচাই করুন।"
                        btn.text = "আবার চেষ্টা করো"
                        dlId = -1
                        return
                    }
                    trust.setTextColor(GREEN)
                    trust.text = "✅ সাইন-ভেরিফায়েড • অফিশিয়াল আপডেট"
                    status.setTextColor(MUTED)
                    status.text = "✓ ডাউনলোড শেষ — ইনস্টলার খুলছে…"
                    btn.text = "ইনস্টলার খুলছে…"
                    ui.postDelayed({ finish() }, 1100L)
                    return
                }
                DownloadManager.STATUS_FAILED -> {
                    downloading = false
                    dlId = -1
                    bar.visibility = View.GONE
                    status.setTextColor(RED)
                    status.text = "⚠ ডাউনলোড ব্যর্থ হয়েছে — নেট চেক করুন"
                    btn.text = "আবার চেষ্টা করো"
                    later.text = "ব্রাউজারে ডাউনলোড করুন"
                    laterModeBrowser = true
                    return
                }
                else -> {
                    bar.visibility = View.VISIBLE
                    if (pct >= 0) bar.progress = pct else bar.isIndeterminate = true
                    val t = StringBuilder("ডাউনলোড হচ্ছে… ")
                    if (pct >= 0) t.append("$pct%")
                    val soMb = mb(so.toLong()); val totMb = mb(tot.toLong())
                    if (soMb != null && totMb != null) t.append(" • $soMb/$totMb")
                    else if (soMb != null) t.append(" • $soMb")
                    status.text = t.toString()
                    ui.postDelayed(this, 400L)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_update_sheet)
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.attributes = window.attributes.apply { dimAmount = 0.55f }

        btn = findViewById(R.id.uBtn)
        later = findViewById(R.id.uLater)
        sub = findViewById(R.id.uSub)
        trust = findViewById(R.id.uTrust)
        msg = findViewById(R.id.uMsg)
        status = findViewById(R.id.uStatus)
        note = findViewById(R.id.uNote)
        bar = findViewById(R.id.uBar)

        val code = intent.getIntExtra("code", 0)
        info = Updater.Info(
            code,
            intent.getStringExtra("name") ?: "",
            intent.getStringExtra("url") ?: "",
            intent.getStringExtra("msg") ?: "",
            intent.getLongExtra("ts", 0L)
        )
        if (info.url.isBlank()) { finish(); return }

        sub.text = "ভার্সন ${info.name}"
        msg.text = if (info.msg.isNotBlank()) info.msg
        else "নতুন ভার্সন ${info.name} এসেছে — আপডেট করে সবচেয়ে ভালো অভিজ্ঞতা নাও।"

        /* সাইজ HEAD দিয়ে আনা — GitHub-রিলিজ রিডাইরেক্ট অনুসরণ করে Content-Length */
        Updater.apkSizeBytes(info.url) { n ->
            if (n > 0 && !isFinishing) sub.text = "ভার্সন ${info.name} • ${mb(n)}"
        }

        /* Android 8+ — ইনস্টল-কনসেন্ট আগে থেকে জানিয়ে দেওয়া */
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls())
            note.visibility = View.VISIBLE

        btn.setOnClickListener {
            if (!downloading) startDownload()
        }
        later.setOnClickListener {
            if (laterModeBrowser) { Updater.openBrowser(this, info.url); finish() }
            else finish()
        }
    }

    private fun startDownload() {
        downloading = true
        btn.text = "আপডেট হচ্ছে…"
        status.setTextColor(MUTED)
        status.visibility = View.VISIBLE
        status.text = "ডাউনলোড শুরু হচ্ছে…"
        dlId = Updater.downloadAndInstall(this, info)
        if (dlId <= 0) {
            /* DownloadManager না চললে Updater নিজেই ব্রাউজার খুলেছে */
            downloading = false
            finish()
            return
        }
        ui.postDelayed(poll, 400L)
    }

    private fun mb(b: Long): String? =
        if (b <= 0) null else String.format("%.1f MB", b / 1048576.0)

    override fun onDestroy() {
        super.onDestroy()
        ui.removeCallbacksAndMessages(null)
    }
}
