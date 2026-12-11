package com.movieboxbd.admin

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
 * 🔔 AdminNotifyService (v6.0.3) — অ্যাডমিন-অ্যাপের ইনস্ট্যান্ট-নোটিফিকেশন।
 *
 * অ্যাপ বন্ধ থাকলেও চুপচাপ ~১০ সেকেন্ড পরপর একটাই ছোট পোল:
 *   GET /admin/api/notify/poll?after_req=ts   (লগইন-কুকিসহ)
 *  ① ইউজারের নতুন মেসেজ → "💬 নতুন ইউজার-মেসেজ" (ট্যাপে 💬 চ্যাট-ট্যাব)
 *  ② নতুন মুভি-রিকোয়েস্ট → "🎬 নতুন রিকোয়েস্ট — নাম: মুভি" (ট্যাপে 🎬 ট্যাব)
 *
 * • অ্যাপ সামনে খোলা থাকলে (MainActivity.uiVisible) চ্যাট-নোটিফিকেশন দেয় না —
 *   মেইন-অ্যাক্টিভিটির নিজের পোল তখন ব্যাজ+নোটিফিকেশন সামলায়
 * • লগআউট করলে সার্ভিস নিজেই বন্ধ হয়ে যায়
 */
class AdminNotifyService : android.app.Service() {

    private val ui = Handler(Looper.getMainLooper())
    private var running = false
    private var lastUnread = 0

    private val pollLoop = object : Runnable {
        override fun run() {
            pollOnce()
            ui.postDelayed(this, POLL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        ACfg.load(this)
        startInForeground()
        running = true
        ui.postDelayed(pollLoop, 2000L)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!running) {
            startInForeground()
            running = true
            ui.postDelayed(pollLoop, 2000L)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        running = false
        ui.removeCallbacks(pollLoop)
    }

    override fun onBind(intent: Intent?) = null

    private fun startInForeground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(
                    "admin_svc", "ব্যাকগ্রাউন্ড সার্ভিস",
                    NotificationManager.IMPORTANCE_MIN
                )
            )
        }
        val b = NotificationCompat.Builder(this, "admin_svc")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("MovieBoxBD Admin চালু আছে")
            .setContentText("নতুন মেসেজ আর রিকোয়েস্টের নোটিফিকেশন সক্রিয় 🔔")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
        val type = if (Build.VERSION.SDK_INT >= 29)
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        try {
            ServiceCompat.startForeground(this, 1500, b.build(), type)
        } catch (_: Exception) {
        }
    }

    private fun pollOnce() {
        ACfg.load(this)
        if (!ACfg.loggedIn()) {
            stopSelf()
            return
        }
        val p = getSharedPreferences("mbx_admin_notify", Context.MODE_PRIVATE)
        val lastReqSec = p.getString("last_req_sec", "0")?.toDoubleOrNull() ?: 0.0
        Thread {
            try {
                val st = AdminApi.notifyPoll(lastReqSec)
                if (!st.ok) return@Thread

                /* ① নতুন ইউজার-মেসেজ (আনরিড বাড়লে) — অ্যাপ সামনে থাকলে মেইন-অ্যাক্টিভিটি সামলায় */
                if (st.unreadN > lastUnread && !MainActivity.uiVisible &&
                    !ChatActivity.inboxVisible && hasNotifPermission()
                ) {
                    notifyNewMsg(st.unreadN)
                }
                lastUnread = st.unreadN

                /* ② নতুন মুভি-রিকোয়েস্ট (new_req.ts = এই ব্যাচের সর্বোচ্চ ts;
                   ওয়াটারমার্ক এগিয়ে নিলে পরের পোলে একই রিকোয়েস্ট আর দেখাবে না) */
                if (st.newReqN > 0) {
                    notifyNewReq(st.newReqN, st.newReqName, st.newReqMovie)
                    val latestTs = fetchLatestReqSec()
                    if (latestTs > lastReqSec)
                        p.edit().putString("last_req_sec", latestTs.toString()).apply()
                }
            } catch (_: Exception) {
            }
        }.start()
    }

    /* রিকোয়েস্ট-লিস্টের সর্বোচ্চ ts নিয়ে আসা (ব্যাচ-কনজিউম) — এক ছোট কল */
    private fun fetchLatestReqSec(): Double {
        val items = AdminApi.requests()
        return items.maxOfOrNull { it.ts / 1000.0 } ?: 0.0
    }

    private fun hasNotifPermission(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun notifyNewMsg(n: Int) {
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        "admin_chat", "নতুন মেসেজ", NotificationManager.IMPORTANCE_HIGH
                    )
                )
            }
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
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .build()
            )
        } catch (_: Exception) {
        }
    }

    private fun notifyNewReq(n: Int, name: String, movie: String) {
        try {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        "admin_req", "নতুন Movie Request", NotificationManager.IMPORTANCE_HIGH
                    )
                )
            }
            val pi = PendingIntent.getActivity(
                this, 1,
                Intent(this, MainActivity::class.java).putExtra("tab", 2),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val body = buildString {
                if (name.isNotBlank()) append("$name: ")
                if (movie.isNotBlank()) append(movie)
                if (n > 1) append("  (মোট $n টা নতুন)")
                if (isEmpty()) append("নতুন রিকোয়েস্ট এসেছে")
            }
            nm.notify(
                910,
                NotificationCompat.Builder(this, "admin_req")
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("🎬 নতুন মুভি-রিকোয়েস্ট")
                    .setContentText(body)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .build()
            )
        } catch (_: Exception) {
        }
    }

    /** 📱 ফোন রিস্টার্ট হলেও সার্ভিস আবার জেগে ওঠে */
    class Boot : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
                try {
                    ContextCompat.startForegroundService(
                        ctx, Intent(ctx, AdminNotifyService::class.java)
                    )
                } catch (_: Exception) {
                }
            }
        }
    }

    companion object {
        private const val POLL_MS = 10_000L
    }
}
