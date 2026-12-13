package com.movieboxbd.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * 🔔 NotifyService (v6.0.3) — ইনস্ট্যান্ট-নোটিফিকেশনের হালকা ফোরগ্রাউন্ড সার্ভিস।
 *
 * আগে শুধু UploadCheckWorker (১৫ মিনিট পরপর WorkManager) ছিল — অ্যাডমিনের রিপ্লাই
 * বা 'হয়ে-গেছে' রিকোয়েস্টের নোটিফিকেশন ঘণ্টার পর ঘণ্টা দেরিতে যেত। মালিকের
 * নির্দেশ: **সাথে সাথে পপআপ নোটিফিকেশন যাবে।**
 *
 * এই সার্ভিস চুপচাপ পোল দেয় — 🛡 (v6.9) ব্যাকএন্ড (কোয়েবের) চাপ বাঁচাতে অ্যাডাপটিভ:
 *   অ্যাপ সামনে (ইউজার দেখছে) → ১৫ সেকেন্ড পরপর (সাথে সাথে নোটিফিকেশন)
 *   অ্যাপ পেছনে (ইউজার অন্য কাজ করছে) → ২ মিনিট পরপর (চাপ ~৯০% কম)
 *   GET /api/notify/poll?name=X&after_chat=ts&after_req=ts
 *  ① অ্যাডমিনের আনরিড মেসেজ → "💬 নাম, অ্যাডমিন আপনাকে মেসেজ দিয়েছে" (ট্যাপে চ্যাট)
 *  ② রিকোয়েস্ট 'done' → "🎬 নাম, আপনার মুভি চলে এসেছে!" (পোস্টারসহ, ট্যাপে মুভিতে)
 *
 * • চ্যাট-স্ক্রিন খোলা থাকলে (AdminChatActivity.chatVisible) চ্যাট-নোটিফিকেশন দেয় না —
 *   স্ক্রিনেই মেসেজ এসে বসে
 * • WorkManager-ওয়ার্কারের সাথে একই seen_ids শেয়ার করে — একই মুভিতে দুইবার
 *   নোটিফিকেশন যায় না
 * • নোটিফিকেশন-পারমিশন না থাকলে চুপ করে থাকে — মেইন অ্যাক্টিভিটি পারমিশন চায়
 */
class NotifyService : android.app.Service() {

    private val ui = Handler(Looper.getMainLooper())
    private var running = false

    private val pollLoop = object : Runnable {
        override fun run() {
            pollOnce()
            /* 🛡 (v6.9) অ্যাডাপটিভ পোল — অ্যাপ সামনে থাকলে ১৫সে, পেছনে থাকলে ২ মিনিট:
               হাজার-হাজার ইউজারের ফোন থেকে আর কোনোদিন ব্যাকএন্ড ভরা যাবে না,
               তবুও নোটিফিকেশন ইনস্ট্যান্ট-জাতীয় অনুভূতি অক্ষত (ইউজার অ্যাপ চালালেই দ্রুত) */
            ui.postDelayed(this, if (MBXApp.appForeground) POLL_FOREGROUND_MS else POLL_BACKGROUND_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startInForeground()
        running = true
        ui.postDelayed(pollLoop, 1500L)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!running) {
            startInForeground()
            running = true
            ui.postDelayed(pollLoop, 1500L)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        running = false
        ui.removeCallbacks(pollLoop)
    }

    override fun onBind(intent: Intent?) = null

    /* ── ফোরগ্রাউন্ড-নোটিফিকেশন (নিচু-প্রায়োরিটি, চুপচাপ বসে থাকে) ── */
    private fun startInForeground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(
                    "notify_svc", "ব্যাকগ্রাউন্ড সার্ভিস",
                    NotificationManager.IMPORTANCE_MIN
                )
            )
        }
        val b = NotificationCompat.Builder(this, "notify_svc")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("MovieBoxBD চালু আছে")
            .setContentText("অ্যাডমিনের রিপ্লাই আর মুভি-আপডেটের নোটিফিকেশন সক্রিয় 🔔")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
        val type = if (Build.VERSION.SDK_INT >= 29)
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        try {
            ServiceCompat.startForeground(this, 1400, b.build(), type)
        } catch (_: Exception) {
        }
    }

    /* ── এক পোল: চ্যাট-নোটিফিকেশন + রিকোয়েস্ট-নোটিফিকেশন ── */
    private fun pollOnce() {
        val cn = AdminChat.savedName(this)
        val rn = MovieRequest.savedName(this)
        if (cn.isBlank() && rn.isBlank()) return

        val p = getSharedPreferences("mbx_notify_svc", Context.MODE_PRIVATE)
        val lastChatSec = p.getString("last_chat_sec", "0")?.toDoubleOrNull() ?: 0.0
        val lastReqSec = p.getString("last_req_sec", "0")?.toDoubleOrNull() ?: 0.0

        Thread {
            try {
                val HUGE = 1e15   /* 'এই অংশটা দরকার নেই' বোঝাতে */

                /* ① চ্যাট — চ্যাটের নাম দিয়ে */
                if (cn.isNotBlank()) {
                    val st = AdminChat.notifyPoll(cn, lastChatSec, HUGE)
                    if (st.ok) {
                        val notified = if (st.chatN > 0 && st.chatLastSec > lastChatSec &&
                            !AdminChatActivity.chatVisible && hasNotifPermission()
                        ) {
                            notifyChat(cn, st.chatLastType, st.chatLastText)
                            /* ১৫-মিনিট ওয়ার্কার (UploadCheckWorker) যেন একই মেসেজে
                               দ্বিতীয়বার নোটিফিকেশন না দেয় — ওর প্রেফেও মার্ক বসাই */
                            getSharedPreferences("mbx_chat_notify", Context.MODE_PRIVATE)
                                .edit()
                                .putLong("last_notif", (st.chatLastSec * 1000).toLong())
                                .apply()
                            true
                        } else false
                        p.edit()
                            .putString("last_chat_sec", st.chatLastSec.toString())
                            .apply()
                        if (notified) return@Thread
                    }
                }

                /* ② রিকোয়েস্ট — রিকোয়েস্টের নাম দিয়ে (একই নাম হলে ওই পোলেই কভার) */
                if (rn.isNotBlank()) {
                    val st2 = AdminChat.notifyPoll(
                        rn,
                        if (rn == cn) lastChatSec else HUGE,
                        lastReqSec
                    )
                    if (st2.ok && st2.done.isNotEmpty()) {
                        val seen = HashSet(
                            getSharedPreferences("mbx_req_notify", Context.MODE_PRIVATE)
                                .getStringSet("seen_ids", emptySet()) ?: emptySet()
                        )
                        val newSeen = HashSet(seen)
                        for (r in st2.done) {
                            if (r.id.isBlank() || r.id in seen) continue
                            if (hasNotifPermission()) {
                                val display = if (r.movieTitle.isNotBlank())
                                    r.movieTitle else r.movie
                                notifyRequestDone(rn, display, r.pid)
                            }
                            newSeen.add(r.id)
                        }
                        getSharedPreferences("mbx_req_notify", Context.MODE_PRIVATE)
                            .edit().putStringSet("seen_ids", newSeen).apply()
                    }
                    if (rn != cn) {
                        val maxDone = st2.done.maxOfOrNull { it.doneSec } ?: lastReqSec
                        p.edit().putString("last_req_sec", maxDone.toString()).apply()
                    }
                }
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun hasNotifPermission(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    /* 💬 অ্যাডমিনের নতুন মেসেজ — ট্যাপে সরাসরি চ্যাট */
    private fun notifyChat(name: String, type: String, text: String) {
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        "admin_chat", "অ্যাডমিন চ্যাট",
                        NotificationManager.IMPORTANCE_HIGH
                    )
                )
            }
            val intent = Intent(this, MainActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            intent.putExtra("open_chat", true)
            val pi = PendingIntent.getActivity(
                this, 1200, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val body = when (type) {
                "voice" -> "🎤 ভয়েস মেসেজ পাঠিয়েছে — ট্যাপ করে শোনো!"
                "img" -> "📷 একটা ছবি পাঠিয়েছে — ট্যাপ করে দেখো!"
                else -> if (text.isBlank()) "ট্যাপ করে চ্যাট খোলো!" else text.take(80)
            }
            val b = NotificationCompat.Builder(this, "admin_chat")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("💬 $name, অ্যাডমিন আপনাকে মেসেজ দিয়েছে")
                .setContentText(body)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
            nm.notify(1200, b.build())
        } catch (_: Exception) {
        }
    }

    /* 🎬 রিকোয়েস্ট হয়ে-গেছে — পোস্টার + ট্যাপে সরাসরি মুভিতে */
    private fun notifyRequestDone(userName: String, movieTitle: String, pid: String) {
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        "movie_request", "Movie Request উত্তর",
                        NotificationManager.IMPORTANCE_DEFAULT
                    )
                )
            }
            val movie = resolveMovie(movieTitle, pid)
            val intent: Intent = if (movie != null &&
                !BloggerApi.isAdult(movie)
            ) {
                Intent(this, DetailActivity::class.java).putExtra("item", movie)
            } else {
                val i = Intent(this, MainActivity::class.java)
                i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (movie != null) i.putExtra("open_adult", true)
                i
            }
            val reqCode = (1100 + movieTitle.hashCode()).let { if (it < 0) -it else it }
            val pi = PendingIntent.getActivity(
                this, reqCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val title = "🎬 $userName, আপনার রিকোয়েস্ট করা মুভি অ্যাপে যোগ হয়ে গেছে!"
            val body = "$movieTitle — এখনই দেখে নাও!"

            val b = NotificationCompat.Builder(this, "movie_request")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))

            val posterUrl = movie?.poster
            if (!posterUrl.isNullOrBlank()) {
                val big = loadBitmap(posterUrl, 640)
                if (big != null) {
                    val small = if (maxOf(big.width, big.height) > 160)
                        android.graphics.Bitmap.createScaledBitmap(
                            big, 160, 160 * big.height / big.width, true
                        ) else big
                    b.setLargeIcon(small)
                    b.setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(big)
                            .setBigContentTitle(title)
                            .setSummaryText("MovieBoxBD — ${movieTitle.take(60)}")
                    )
                }
            }
            nm.notify(reqCode, b.build())
        } catch (_: Exception) {
        }
    }

    /* ব্লগ থেকে মুভিটা খোঁজা (ট্যাপে সরাসরি খোলার জন্য) — UploadCheckWorker-এর মতোই */
    private fun resolveMovie(title: String, pid: String): MovieItem? {
        return try {
            val page = BloggerApi.load(null, title, 1)
            if (pid.isNotBlank()) page.items.firstOrNull { it.pid == pid }
                ?: page.items.firstOrNull { norm(it.title) == norm(title) }
            else page.items.firstOrNull { norm(it.title) == norm(title) }
        } catch (_: Exception) {
            null
        }
    }

    private fun norm(s: String): String =
        s.lowercase().replace(Regex("[^0-9a-z\\u0980-\\u09FF]+"), " ").trim()

    private fun loadBitmap(urlStr: String, maxDim: Int): android.graphics.Bitmap? {
        var c: java.net.HttpURLConnection? = null
        return try {
            val conn = java.net.URL(urlStr).openConnection() as java.net.HttpURLConnection
            c = conn
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.instanceFollowRedirects = true
            if (conn.responseCode !in 200..299) return null
            val raw = android.graphics.BitmapFactory.decodeStream(conn.inputStream) ?: return null
            val big = maxOf(raw.width, raw.height)
            if (big <= maxDim) raw
            else {
                val k = big.toFloat() / maxDim
                android.graphics.Bitmap.createScaledBitmap(
                    raw, (raw.width / k).toInt().coerceAtLeast(1),
                    (raw.height / k).toInt().coerceAtLeast(1), true
                )
            }
        } catch (_: Exception) {
            null
        } finally {
            c?.disconnect()
        }
    }

    /** 📱 ফোন রিস্টার্ট হলেও সার্ভিস আবার জেগে ওঠে */
    class Boot : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
                try {
                    ContextCompat.startForegroundService(ctx, Intent(ctx, NotifyService::class.java))
                } catch (_: Exception) {
                }
            }
        }
    }

    companion object {
        /* 🛡 (v6.9) অ্যাডাপটিভ পোল-ইন্টারভাল (MBXApp.appForeground দেখে বাছে) */
        private const val POLL_FOREGROUND_MS = 15_000L
        private const val POLL_BACKGROUND_MS = 120_000L

        /** অ্যাপ খুললেই সার্ভিস নিশ্চিত চালু (MBXApp + MainActivity থেকে ডাকা হয়) */
        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, NotifyService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
