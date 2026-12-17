package com.movieboxbd.app

import android.Manifest
import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 🚀 অ্যাপ আপডেট চেকার — অ্যাডমিন প্যানেলে নতুন ভার্সন দিলে অ্যাপ নিজেই ধরে ফেলে।
 *
 * সার্ভার: GET {ADMIN_API}/api/app/latest →
 *   {"code": 7, "name": "2.6", "url": "https://github.com/.../MovieBoxBD.apk", "msg": "..."}
 *
 * অ্যাপের versionCode যার চেয়ে কম → নতুন আপডেট আছে:
 *   ① হোম খুললেই 🪟 পপআপ (ক্লোজ বাটনসহ — আপডেট না করা পর্যন্ত প্রতিবার অ্যাপ খুললেই আসবে)
 *   ② হোমের উপরে ব্যানার (ট্যাপ করলে APK ডাউনলোড)
 *   ③ 🔔 নোটিফিকেশন (প্রতি নতুন versionCode-এ একবারই)
 *
 * 🛠 v2.6 ফিক্স (v2.5-এর "নোটিফিকেশন আসতেছে না" বাগ):
 *   আগে নোটিফিকেশন আসলে পাঠানোর *আগেই* "পাঠানো হয়ে গেছে" মার্ক হয়ে যেত —
 *   ইউজার পারমিশন Allow চাপার আগে চেক হয়ে গেলে নোটিফিকেশন আর কখনোই আসত না।
 *   এখন: পারমিশন না থাকলে মার্ক হবে না (পরের চেকে আবার চেষ্টা হবে),
 *   আর আসল নোটিফিকেশন সফলভাবে পাঠানোর *পরেই* মার্ক হবে।
 */
object Updater {

    /* ts = প্যানেলে ঘোষণাটা কখন দেওয়া হলো — প্রতিবার নতুন ঘোষণায় বদলায় */
    data class Info(val code: Int, val name: String, val url: String, val msg: String, val ts: Long = 0)

    private const val CH_ID = "app_update"
    private const val NOTIF_ID = 1002

    /* ── 🆕 ওয়ান-ট্যাপ আপডেট-ফ্লো ── */
    private var pendingId: Long = -1
    private var dlRc: BroadcastReceiver? = null
    private var pendingUrl: String = "" 

    /** ব্লকিং কল — ব্যাকগ্রাউন্ড থ্রেড থেকেই ডাকো */
    fun fetch(): Info? {
        val api = Config.ADMIN_API.trimEnd('/')
        if (api.isBlank()) return null
        var c: HttpURLConnection? = null
        return try {
            /* 🆕 নিজের versionCode পাঠাই — সার্ভার তখন বোঝে নতুন অ্যাপ ডাকছে, APK-লিঙ্ক দেয়।
               পুরনো অ্যাপ (২.x–৪.২) প্যারাম পাঠায় না — ওদের সার্ভার গাইড-পেজ দেয় */
            val conn = URL("$api/api/app/latest?code=${BuildConfig.VERSION_CODE}").openConnection() as HttpURLConnection
            c = conn
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("User-Agent", "MovieBoxBD/${BuildConfig.VERSION_NAME}")
            if (conn.responseCode !in 200..299) return null
            val j = JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).readText())
            val code = j.optInt("code", 0)
            if (code <= 0) return null
            Info(code, j.optString("name", ""), j.optString("url", ""), j.optString("msg", ""),
                (j.optDouble("ts", 0.0) * 1000).toLong())   /* 🆕 ঘোষণার সময় (মিলিসেকেন্ড) */
        } catch (_: Exception) {
            null
        } finally {
            c?.disconnect()
        }
    }

    /** versionCode তুলনা করে আপডেট আছে কি না */
    fun isNewer(info: Info?): Boolean =
        info != null && info.code > BuildConfig.VERSION_CODE

    /* 🆕 আপডেট-ফাইল কোথায় বসবে (FileProvider-ও এই পথটাই চেনে) */
    private fun apkFile(ctx: Context): File {
        val dir = File(ctx.getExternalFilesDir(null), "update").apply { mkdirs() }
        return File(dir, "movieboxbd-update.apk")
    }

    /**
     * 🚀 ওয়ান-ট্যাপ আপডেট: ট্যাপ করলেই ব্যাকগ্রাউন্ডে ডাউনলোড (প্রোগ্রেস-নোটিফিকেশনসহ),
     * শেষ হলে সিস্টেম-ইনস্টলার নিজেই খুলবে → Install → **Open/Done**।
     * ব্রাউজারে গিয়ে ফাইল খোঁজার ঝামেলা নেই। একই সাইনিং-কি হলে সরাসরি বসে যায়।
     * কোনো কারণে ডাউনলোড শুরু/সম্পন্ন না হলে আগের পথ: ব্রাউজারে APK-লিঙ্ক।
     * 🆕 (v7.8) এনকিউ-করা ডাউনলোডের id রিটার্ন — UpdateActivity এই id দিয়েই রিয়েল
     *    প্রগ্রেস-পোলিং করে; -1 = শুরুই হয়নি (ব্রাউজার-ফলব্যাক খুলে গেছে)।
     */
    fun downloadAndInstall(ctx: Context, info: Info): Long {
        val app = ctx.applicationContext
        try {
            val url = info.url.trim()
            if (url.isBlank()) return -1L
            apkFile(app).delete()   /* আগের ডাউনলোড মুছে ফেলো */
            val dm = app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle("MovieBoxBD ${info.name}")
                .setDescription("আপডেট ডাউনলোড হচ্ছে…")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(app, null, "update/movieboxbd-update.apk")
            pendingUrl = url
            pendingId = dm.enqueue(req)
            registerDlReceiver(app)
            return pendingId
        } catch (_: Exception) {
            /* ডাউনলোড-ম্যানেজার না চললে আগের নিয়ম: ব্রাউজার */
            openBrowser(app, info.url)
        }
        return -1L
    }

    /* ডাউনলোড-শেষ হলে ইনস্টলার খোলা */
    private fun registerDlReceiver(app: Context) {
        if (dlRc != null) return
        val rc = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val id = i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
                if (id != pendingId) return
                try {
                    val dm = c.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                    dm.query(DownloadManager.Query().setFilterById(id)).use { cur ->
                        if (cur.moveToFirst() &&
                            cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) ==
                            DownloadManager.STATUS_SUCCESSFUL
                        ) {
                            val f = apkFile(c)
                            if (f.exists() && f.length() > 0) {
                                /* 🔐 (v7.8) ইনস্টলার খোলার আগে APK-সাইন SHA-256 যাচাই —
                                   প্যানেল-লিঙ্ক কখনো হাতবদল/ভুল হলে ভুল APK ইনস্টল হবে না */
                                when (verifyApkSignature(c, f)) {
                                    false -> {
                                        try { f.delete() } catch (_: Exception) {}
                                        try {
                                            Toast.makeText(
                                                c.applicationContext,
                                                "⚠ আপডেট-ফাইলের সাইন মেলেনি — ইনস্টল বন্ধ করা হলো",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        } catch (_: Exception) {}
                                    }
                                    else -> openInstaller(c, f)   /* true=মিলেছে, null=যাচাই-অসম্ভব — দুটোতেই ইনস্টল */
                                }
                            } else openBrowser(c, pendingUrl)
                        } else openBrowser(c, pendingUrl)
                    }
                } catch (_: Exception) {
                    openBrowser(c, pendingUrl)
                }
            }
        }
        dlRc = rc
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= 33)
            app.registerReceiver(rc, filter, Context.RECEIVER_NOT_EXPORTED)
        else app.registerReceiver(rc, filter)
    }

    private fun openInstaller(ctx: Context, f: File) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK
                )
        )
    }

    /* (v7.8) UpdateActivity-ও ফাইলটা পড়বে (সাইন-ভেরিফাই) — তাই পাবলিক র‍্যাপার */
    fun downloadedFile(ctx: Context): File? =
        try { apkFile(ctx).takeIf { it.exists() && it.length() > 0 } } catch (_: Exception) { null }

    /* 🆕 (v7.8) পাবলিক — ডাউনলোড-ব্যর্থতায় UpdateActivity-র "ব্রাউজারে ডাউনলোড" ফলব্যাক */
    fun openBrowser(ctx: Context, url: String) {
        if (url.isBlank()) return
        try {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url.trim()))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {}
    }

    /** 🔔 নোটিফিকেশন দেখানোর অনুমতি আছে কি না (Android 13+ এ রানটাইম পারমিশন লাগে) */
    fun hasPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /* এই ঘোষণার (code+ts) নোটিফিকেশন আগে দেখানো হয়েছে কি না (মার্ক করে না)।
       🆕 ts থাকলে প্রতিটা নতুন ঘোষণাই নতুন পিং — একই code আবার দিলেও সবাই আবার পাবে।
       ts না থাকলে (পুরনো সার্ভার) আগের নিয়ম: এক code = একবার। */
    fun wasNotified(ctx: Context, info: Info): Boolean {
        val p = ctx.getSharedPreferences("mbx_notify", Context.MODE_PRIVATE)
        if (info.ts > 0) return p.getLong("notified_update_ts", 0L) == info.ts
        return p.getInt("notified_update_code", 0) >= info.code
    }

    /* নোটিফিকেশন সফলভাবে দেখানোর পরেই ডাকব — তার আগে কখনো না */
    fun markNotified(ctx: Context, info: Info) {
        ctx.getSharedPreferences("mbx_notify", Context.MODE_PRIVATE)
            .edit()
            .putInt("notified_update_code", info.code)
            .putLong("notified_update_ts", info.ts)   /* 🆕 */
            .apply()
    }

    /** 🚀 আপডেট নোটিফিকেশন বানিয়ে দেখায়। সফল হলে true, ব্যর্থ হলে false (পরে আবার চেষ্টা হবে)। */
    fun postUpdateNotification(ctx: Context, info: Info): Boolean {
        return try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(CH_ID, "অ্যাপ আপডেট", NotificationManager.IMPORTANCE_HIGH)
                )
            }
            if (!hasPermission(ctx)) return false

            /* 🆕 নোটিফিকেশন ট্যাপ করলে অ্যাপ খুলবে — হোম খুলতেই পপআপ আবার আসবে,
               বাটনে ট্যাপ করলেই ডাউনলোড+ইনস্টলার (ব্রাউজার-ঝামেলা নেই) */
            val target = Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val pi = PendingIntent.getActivity(
                ctx, 2, target,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = NotificationCompat.Builder(ctx, CH_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("🚀 MovieBoxBD-এর নতুন আপডেট এসেছে!")
                .setContentText("নতুন ভার্সন ${info.name} — ট্যাপ করে আপডেট করো")
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText(
                            "নতুন ভার্সন ${info.name} এসেছে।\n" +
                                (if (info.msg.isNotBlank()) info.msg + "\n" else "") +
                                "ট্যাপ করলেই আপডেট ফাইল ডাউনলোড হবে।"
                        )
                )
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(NOTIF_ID, n)
            true
        } catch (_: Exception) {
            false
        }
    }

    /* ── 🆕 (v7.8) ফ্রেন্ড-স্টাইল আপডেট-শিটের ইঞ্জিন-পার্টস: প্রগ্রেস-পোলিং + ──
       ── সাইন-ভেরিফাই (SHA-256) + APK-সাইজ (HEAD) ─────────────────────────── */

    /* 🔐 একমাত্র বিশ্বস্ত সাইনিং-কি (keystore/movieboxbd.keystore) — এই SHA-256 ছাড়া
       অন্য যে-কোনো APK ইনস্টল-ব্লক হবে (verifyApkSignature) */
    const val TRUSTED_CERT = "0a94a41cf33dbce601419de6b986eba241e1cf6760d496ff58cc952d2cc193a5"

    /**
     * 📊 চলমান ডাউনলোডের রিয়েল প্রগ্রেস — UpdateActivity ৪০০ms পরপর ডাকে।
     * রিটার্ন: [percent, bytesSoFar, totalBytes, status] বা null (কার্সর নেই)।
     * percent = -1 → সাইজ অজানা (শিটে ইনডিটারমিনেট দেখায়)।
     */
    fun downloadProgress(ctx: Context, id: Long): IntArray? {
        if (id <= 0) return null
        return try {
            val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.query(DownloadManager.Query().setFilterById(id)).use { cur ->
                if (!cur.moveToFirst()) return@use null
                val so = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val tot = cur.getLong(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                val st = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val pct = if (tot > 0) ((so * 100) / tot).toInt().coerceIn(0, 100) else -1
                intArrayOf(pct, so.coerceAtLeast(0).toInt(), tot.coerceAtLeast(0).toInt(), st)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 🔐 আর্কাইভ-APK-র সাইনিং-সার্টিফিকেটের SHA-256 বিশ্বস্ত-কি-র সাথে মেলানো।
     * true = মিলেছে | false = **ভিন্ন কি — ইনস্টল বন্ধ** | null = যাচাই-অসম্ভব (ইনস্টল দাও,
     * আগের আচরণ — কিছু OEM-এ getPackageArchiveInfo কাঁপতে পারে, তখন আপডেট আটকাবে না)।
     */
    fun verifyApkSignature(ctx: Context, f: File): Boolean? {
        return try {
            val pm = ctx.applicationContext.packageManager
            val pi = if (Build.VERSION.SDK_INT >= 28)
                pm.getPackageArchiveInfo(f.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            else
                pm.getPackageArchiveInfo(f.absolutePath, PackageManager.GET_SIGNATURES)
            if (pi == null) return null
            val sig = if (Build.VERSION.SDK_INT >= 28 && pi.signingInfo != null)
                pi.signingInfo!!.apkContentsSigners.firstOrNull()
            else
                @Suppress("DEPRECATION") pi.signatures?.firstOrNull()
            if (sig == null) return null
            val hex = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                .joinToString("") { "%02x".format(it) }
            hex == TRUSTED_CERT
        } catch (_: Exception) {
            null
        }
    }

    /**
     * 📦 APK-সাইজ আগেই জেনে রাখা (শিটে "ভার্সন 7.8 • 10.4 MB") — HEAD রিকোয়েস্ট,
     * GitHub-রিলিজের রিডাইরেক্ট (≤৫ ধাপ) অনুসরণ করে Content-Length; ফেল হলে -1।
     * কলব্যাক মেইন-থ্রেডে।
     */
    fun apkSizeBytes(url: String, cb: (Long) -> Unit) {
        Thread {
            var n = -1L
            try {
                var u = url.trim()
                var hops = 0
                while (u.isNotBlank() && hops++ < 5) {
                    val c = URL(u).openConnection() as HttpURLConnection
                    c.instanceFollowRedirects = false
                    c.requestMethod = "HEAD"
                    c.connectTimeout = 8000
                    c.readTimeout = 8000
                    c.setRequestProperty("User-Agent", "MovieBoxBD/head-check")
                    val code = c.responseCode
                    val loc = c.getHeaderField("Location")
                    if (code in 300..399 && !loc.isNullOrBlank()) { c.disconnect(); u = loc; continue }
                    if (code in 200..299) n = c.contentLengthLong
                    c.disconnect()
                    break
                }
            } catch (_: Exception) {
            }
            Handler(Looper.getMainLooper()).post {
                try { cb(n) } catch (_: Exception) {}
            }
        }.start()
    }
}
