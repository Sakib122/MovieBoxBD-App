package com.movieboxbd.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject

/**
 * 🔔 ব্লগে নতুন মুভি দিলে অ্যাপ নিজে থেকেই নোটিফিকেশন দেখায় (সম্পূর্ণ ফ্রি)।
 *
 * v2.5:
 *  — 🖼 নোটিফিকেশনে এখন মুভির পোস্টারও থাকে (ছোট করে নাম + ছবি —
 *    স্ক্রিনে টানলে বড় ছবিসহ খুলে) — ইউজার দেখেই বুঝে কোন মুভি এসেছে
 *  — 🚀 অ্যাডমিন প্যানেলে নতুন আপডেট দিলে সেটারও নোটিফিকেশন যায় (প্রতি ভার্সনে একবার)
 *
 * v6.0 (মালিকের নির্দেশ):
 *  — 🎬 Movie Request: ইউজারের রিকোয়েস্ট করা মুভি ব্লগে আপলোড হলে (অটো-ম্যাচ /
 *    অ্যাডমিন-মার্ক) ইউজারের নাম ধরে নোটিফিকেশন — "ইয়াসিন, আপনার মুভি চলে এসেছে!"
 *    পোস্টারসহ, ক্লিক করলে সরাসরি মুভিতে
 *  — 💬 Admin Chat: অ্যাডমিন উত্তর দিলে নোটিফিকেশন — ক্লিক করলে সরাসরি চ্যাটে
 *
 * v7.9 (মালিকের নির্দেশ — ফ্রেন্ডের অ্যাপের মতো):
 *  — 🔔 নতুন-মুভি নোটিফিকেশন এখন রিচ-কার্ড — বাঁয়ে পোস্টার, সায়ান
 *    "NEW ON MOVIEBOXBD" লেবেল, বোল্ড মুভি-টাইটেল, সাবটেক্সট (পোস্ট-লেবেল থেকে
 *    "Hindi Dubbed · Movie"-জাতীয়) আর ফুল-উইডথ সায়ান "▶ Watch now" পিল-বাটন;
 *    ট্যাপ/বাটনে সরাসরি মুভিতে (এডাল্ট হলে আগে ১৮+ গেট)। হেডারে
 *    "MovieBoxBD • New for you • সময়"।
 */
class UploadCheckWorker(context: Context, params: WorkerParameters) :
    Worker(context, params) {

    override fun doWork(): Result {
        try { Stats.beat(applicationContext) } catch (_: Exception) {}   /* 💓 ১৫ মিনিট পরপর ব্যাকগ্রাউন্ড হার্টবিট */
        try {
            if (Config.NOTIFY_NEW_UPLOADS) checkAndNotify(applicationContext)
        } catch (_: Exception) {
        }
        try {
            UpdateTracker.scanAndNotify(applicationContext)   /* 🔄 v6.3: পোস্ট-এডিট → নতুন এপিসোড নোটিফিকেশন */
        } catch (_: Exception) {
        }
        try {
            checkAppUpdate(applicationContext)
        } catch (_: Exception) {
        }
        /* 🎬 v6.0 — রিকোয়েস্ট ফুলফিল + অ্যাডমিন-চ্যাট নোটিফিকেশন */
        try {
            checkMovieRequests(applicationContext)
        } catch (_: Exception) {
        }
        try {
            checkAdminChat(applicationContext)
        } catch (_: Exception) {
        }
        return Result.success()
    }

    /* ── 🎬 নতুন মুভি চেক + রিচ নোটিফিকেশন ─────────────────── */

    private fun checkAndNotify(ctx: Context) {
        val p = ctx.getSharedPreferences("mbx_notify", Context.MODE_PRIVATE)
        val raw = fetchLatest() ?: return
        try {
            val feed = JSONObject(raw)
            val entry = feed.optJSONObject("feed")?.optJSONArray("entry")?.optJSONObject(0)
                ?: return
            val title = entry.optJSONObject("title")?.optString("\$t") ?: return
            val content = entry.optJSONObject("content")?.optString("\$t").orEmpty()
            val published = entry.optJSONObject("published")?.optString("\$t") ?: ""
            if (published.isEmpty()) return

            /* 🔞 এই পোস্টটা কি এডাল্ট? (পোস্টের লেবেল দেখে) */
            val labels = entry.optJSONArray("category")?.let { arr ->
                (0 until arr.length()).map { arr.optJSONObject(it)?.optString("term").orEmpty() }
            } ?: emptyList()
            val isAdult = labels.any { l -> Config.ADULT_LABELS.any { a -> l.equals(a, true) } }

            val last = p.getString("last_post", "") ?: ""
            if (last.isEmpty()) {
                /* প্রথমবার — শুধু মনে রাখবে, নোটিফিকেশন দেবে না */
                p.edit().putString("last_post", published).apply()
            } else if (published > last) {
                p.edit().putString("last_post", published).apply()
                val poster = findPoster(content)
                notifyNew(ctx, title, poster, isAdult, labels)
            }
        } catch (_: Exception) {
        }
    }

    private fun fetchLatest(): String? {
        var c: java.net.HttpURLConnection? = null
        return try {
            val url = java.net.URL(
                Config.SITE.trimEnd('/') +
                    "/feeds/posts/default?alt=json&max-results=1&orderby=published"
            )
            val conn = url.openConnection() as java.net.HttpURLConnection
            c = conn
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 MovieBoxBD/2.5")
            if (conn.responseCode in 200..299)
                conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
            else null
        } catch (_: Exception) {
            null
        } finally {
            c?.disconnect()
        }
    }

    /** পোস্টের HTML থেকে প্রথম ছবিটা (পোস্টার) */
    private fun findPoster(html: String): String? {
        if (html.isEmpty()) return null
        val m = Regex("<img[^>]+src=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(html)
            ?: return null
        var u = m.groupValues[1].trim()
        u = u.replace("&amp;", "&")
        /* Blogger-এর ছবি ছোট ভার্সনে চাই — =w250 জাতীয় সাফিক্স থাকলে বড় করে নিই */
        u = Regex("=w\\d+-h\\d+.*$").replace(u, "=w600")
        return u
    }

    /** URL থেকে বিটম্যাপ (maxDim-এর চেয়ে বড় হলে ছোট করে) */
    private fun loadBitmap(urlStr: String, maxDim: Int): Bitmap? {
        var c: java.net.HttpURLConnection? = null
        return try {
            val conn = java.net.URL(urlStr).openConnection() as java.net.HttpURLConnection
            c = conn
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.instanceFollowRedirects = true
            if (conn.responseCode !in 200..299) return null
            val raw = BitmapFactory.decodeStream(conn.inputStream) ?: return null
            val big = maxOf(raw.width, raw.height)
            if (big <= maxDim) raw
            else {
                val k = big.toFloat() / maxDim
                Bitmap.createScaledBitmap(
                    raw,
                    (raw.width / k).toInt().coerceAtLeast(1),
                    (raw.height / k).toInt().coerceAtLeast(1),
                    true
                )
            }
        } catch (_: Exception) {
            null
        } finally {
            c?.disconnect()
        }
    }

    private fun notifyNew(
        ctx: Context, title: String, posterUrl: String?, isAdult: Boolean,
        labels: List<String> = emptyList()
    ) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        "new_upload", "নতুন মুভি",
                        NotificationManager.IMPORTANCE_DEFAULT
                    )
                )
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) return

            /* ▶ (v7.9) ফ্রেন্ড-স্টাইল "Watch now" — ট্যাপ/বাটনে সরাসরি মুভি খুলবে;
               মুভি খুঁজে না পেলে বা এডাল্ট হলে আগের ফলব্যাক (হোম / ১৮+ গেট) */
            val movie = try {
                resolveMovie(ctx, title, "")
            } catch (_: Exception) {
                null
            }
            val intent: Intent = if (movie != null && !isAdult) {
                Intent(ctx, DetailActivity::class.java).putExtra("item", movie)
            } else {
                Intent(ctx, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    if (isAdult) putExtra("open_adult", true)
                }
            }
            val pi = PendingIntent.getActivity(
                ctx, 1001, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val head = if (isAdult) "নতুন 18+ আপলোড এসেছে!" else "নতুন মুভি এসেছে!"

            /* 🏷 সাবটেক্সট — পোস্টের লেবেল থেকে "Hindi Dubbed · Movie"-জাতীয় জোড়া */
            val sub = labels.asSequence()
                .filter { l -> Config.ADULT_LABELS.none { it.equals(l, true) } }
                .take(2)
                .joinToString(" · ")
                .ifBlank { "MovieBoxBD • New for you" }

            val b = NotificationCompat.Builder(ctx, "new_upload")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(head)
                .setContentText(title)
                .setSubText("New for you")   /* হেডার: "MovieBoxBD • New for you • now" */
                .setColor(0xFF3BD6E8.toInt())
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())

            /* 🔔 (v7.9) রিচ-কার্ড — notif_new_upload.xml লেআউট (পোস্টার+লেবেল+টাইটেল+বাটন) */
            val rv = RemoteViews(ctx.packageName, R.layout.notif_new_upload)
            rv.setTextViewText(R.id.nlabel, "NEW ON MOVIEBOXBD")
            rv.setTextViewText(R.id.ntitle, title)
            rv.setTextViewText(R.id.nsub, sub)
            rv.setOnClickPendingIntent(R.id.nbtn, pi)
            val poster = if (!posterUrl.isNullOrBlank()) loadBitmap(posterUrl, 512) else null
            if (poster != null) rv.setImageViewBitmap(R.id.npost, poster)
            else rv.setViewVisibility(R.id.npost, View.GONE)
            b.setCustomContentView(rv)
            b.setCustomBigContentView(rv)

            nm.notify(1001, b.build())
        } catch (_: Exception) {
        }
    }

    /* ── 🚀 অ্যাপ আপডেট নোটিফিকেশন (অ্যাডমিন প্যানেল কন্ট্রোলড) ──
       🛠 v2.6 ফিক্স: আগে পারমিশন না থাকলেও "পাঠানো হয়েছে" মার্ক হয়ে যেত —
       ফলে নোটিফিকেশন কখনোই আসত না। এখন: পারমিশন না থাকলে মার্ক ছাড়াই ফেরত
       (পরের চেকে আবার চেষ্টা হবে), আর আসলেই পাঠানোর পরে মার্ক হয়। */

    private fun checkAppUpdate(ctx: Context) {
        val info = Updater.fetch() ?: return
        if (!Updater.isNewer(info)) return
        if (!Updater.hasPermission(ctx)) return          /* পরের চেকে আবার চেষ্টা হবে */
        if (Updater.wasNotified(ctx, info)) return
        if (Updater.postUpdateNotification(ctx, info)) {
            Updater.markNotified(ctx, info)
        }
    }

    /* ════════════════ 🎬 v6.0 — Movie Request ফুলফিল-নোটিফিকেশন ════════════════
       ইউজার যে নামে রিকোয়েস্ট করেছে, সেই নামের সব রিকোয়েস্ট সার্ভার থেকে চেক করে —
       "done" হয়ে গেলে (অটো-ম্যাচ বা অ্যাডমিনের মার্ক) "ইয়াসিন, আপনার মুভি চলে এসেছে!"
       নোটিফিকেশন — পোস্টারসহ, ক্লিক করলে সরাসরি মুভিতে। যে-গুলোর নোটিফিকেশন দেওয়া
       হয়ে গেছে সেগুলোর আইডি মনে রাখা থাকে — দুইবার আসে না। */
    private fun checkMovieRequests(ctx: Context) {
        val p = ctx.getSharedPreferences("mbx_req_notify", Context.MODE_PRIVATE)
        val name = MovieRequest.savedName(ctx)
        if (name.isBlank()) return
        val done = MovieRequest.fetchMine(name).filter { it.status == "done" }
        if (done.isEmpty()) return
        val seen = p.getStringSet("seen_ids", emptySet()) ?: emptySet()
        val fresh = done.filter { it.id.isNotBlank() && it.id !in seen }
        if (fresh.isEmpty()) return
        val newSeen = HashSet(seen)
        for (r in fresh.take(4)) {   /* একবারে সর্বোচ্চ ৪টা — নোটিফিকেশন-ঝড় যেন না হয় */
            val display = if (r.movieTitle.isNotBlank()) r.movieTitle else r.movie
            val movie = resolveMovie(ctx, display, r.pid)
            notifyRequestDone(ctx, name, display, movie)
            newSeen.add(r.id)
        }
        p.edit().putStringSet("seen_ids", newSeen).apply()
    }

    /** ব্লগ থেকে মুভিটা খুঁজে বের করা (ক্লিকে সরাসরি মুভি খোলার জন্য) — না পেলে null */
    private fun resolveMovie(ctx: Context, title: String, pid: String): MovieItem? {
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

    private fun notifyRequestDone(ctx: Context, userName: String, movieTitle: String, movie: MovieItem?) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel("movie_request", "Movie Request উত্তর",
                        NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) return

            /* 🔞 এডাল্ট মুভি হলে আগে ১৮+ গেট (হোম খুলে) — নরমাল হলে সরাসরি মুভি */
            val intent: Intent
            val isAdult = movie != null && BloggerApi.isAdult(movie)
            if (movie != null && !isAdult) {
                intent = Intent(ctx, DetailActivity::class.java)
                intent.putExtra("item", movie)   /* DetailActivity-র আসল এক্সট্রা-কী */
            } else {
                intent = Intent(ctx, MainActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (isAdult) intent.putExtra("open_adult", true)
            }
            val pi = PendingIntent.getActivity(
                ctx, (1100 + movieTitle.hashCode()).let { if (it < 0) -it else it }, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val title = "🎬 $userName, আপনার মুভি চলে এসেছে!"
            val body = "$movieTitle — এখনই দেখে নাও!"

            val b = NotificationCompat.Builder(ctx, "movie_request")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))

            /* 🖼 পোস্টার থাকলে নোটিফিকেশনেও ছবিটা */
            val posterUrl = movie?.poster
            if (!posterUrl.isNullOrBlank()) {
                val big = loadBitmap(posterUrl, 640)
                if (big != null) {
                    val small = if (maxOf(big.width, big.height) > 160)
                        Bitmap.createScaledBitmap(big, 160, 160 * big.height / big.width, true)
                    else big
                    b.setLargeIcon(small)
                    b.setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(big)
                            .setBigContentTitle(title)
                            .setSummaryText("MovieBoxBD — ${movieTitle.take(60)}")
                    )
                }
            }
            nm.notify((1100 + movieTitle.hashCode()).let { if (it < 0) -it else it }, b.build())
        } catch (_: Exception) {
        }
    }

    /* ════════════════ 💬 v6.0 — অ্যাডমিন-চ্যাট নোটিফিকেশন ════════════════
       অ্যাডমিন উত্তর দিলে (আনরিড আছে + নতুন মেসেজ আগের নোটিফিকেশনের পরের) —
       "নাম, অ্যাডমিন আপনাকে মেসেজ দিয়েছে" → ক্লিক করলে সরাসরি চ্যাট খুলবে */
    private fun checkAdminChat(ctx: Context) {
        val p = ctx.getSharedPreferences("mbx_chat_notify", Context.MODE_PRIVATE)
        val name = AdminChat.savedName(ctx)
        if (name.isBlank()) return
        val u = AdminChat.unread(name)
        if (u.n <= 0) return
        val lastNotif = p.getLong("last_notif", 0L)
        if (u.lastTs <= lastNotif) return   /* এই মেসেজের নোটিফিকেশন আগেই দেওয়া হয়েছে */
        p.edit().putLong("last_notif", u.lastTs).apply()
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel("admin_chat", "অ্যাডমিন চ্যাট",
                        NotificationManager.IMPORTANCE_HIGH)
                )
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) return
            val intent = Intent(ctx, MainActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            intent.putExtra("open_chat", true)
            val pi = PendingIntent.getActivity(
                ctx, 1200, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val b = NotificationCompat.Builder(ctx, "admin_chat")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("💬 $name, অ্যাডমিন আপনাকে মেসেজ দিয়েছে")
                .setContentText("ট্যাপ করে চ্যাট খোলো — উত্তর অপেক্ষা করছে!")
                .setContentIntent(pi)
                .setAutoCancel(true)
            nm.notify(1200, b.build())
        } catch (_: Exception) {
        }
    }
}
