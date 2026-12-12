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
import android.os.Build
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * 🔄 v6.3 — পোস্ট-আপডেট ডিটেক্টর (মালিকের নির্দেশ):
 *
 * ব্লগের পুরনো পোস্টে পরে নতুন এপিসোড/লিংক যোগ করলে (পোস্ট এডিট) আগে কিছুই হতো না —
 * কারণ অ্যাপ শুধু পোস্টের `published` (প্রকাশের তারিখ) দেখত; এডিট করলে সেটা বদলায় না।
 *
 * এখন থেকে:
 *  ① 🔔 ইউজার নোটিফিকেশন পায় — "নতুন এপিসোড যোগ হয়েছে (+Nটা)" — ক্লিকে সরাসরি মুভি
 *  ② 🏠 হোমে "🔄 Recently Updated" রো-তে মুভিটা ওঠে
 *  ③ 🟠 পোস্টারে ছোট কমলা "আপডেট" ব্যাজ বসে (Config.UPDATE_BADGE_DAYS দিন)
 *
 * কীভাবে ধরা পড়ে:
 *  — Blogger-এর প্রতিটা পোস্টে `updated` টাইমস্ট্যাম্প থাকে — পোস্ট এডিট করলেই সেটা বদলায়
 *  — /feeds/posts/default?orderby=updated ফিড = সবশেষে এডিট-হওয়া পোস্টগুলো আগে আসে —
 *    তাই পুরনো (মাস-পুরনো) পোস্ট এডিট করলেও এক কলেই ধরা পড়ে
 *  — আগেরবার দেখা লিংক-লিস্টের সাথে তুলনা করে সত্যিকারের "নতুন এপিসোড যোগ" বোঝা যায় —
 *    শুধু টাইটেল ঠিক করা/ছবি বদলানো হলে নোটিফিকেশন যায় না
 */
object UpdateTracker {

    private const val PREFS = "mbx_updates"
    private const val SCAN_MAX = 20
    /* প্রথম স্ক্যানে (ফাইল নতুন ইনস্টলের পরে) মাস-পুরনো এডিটের নোটিফিকেশন-ঝড় যেন না হয় —
       এর চেয়ে তাজা এডিট হলেই তখন "আপডেট" ধরা হবে (স্টেট না থাকলে) */
    private const val FRESH_EDIT_MS = 24L * 60 * 60 * 1000
    private const val EVENT_KEY = "event_"
    private const val STATE_KEY = "state_"

    /* ══════════════ 🔍 স্ক্যান + নোটিফিকেশন (ব্যাকগ্রাউন্ড ওয়ার্কার থেকে ডাকা হয়) ══════════════ */

    fun scanAndNotify(ctx: Context) {
        if (!Config.NOTIFY_POST_UPDATES) return
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val body = fetch(
            Config.SITE.trimEnd('/') +
                "/feeds/posts/default?alt=json&orderby=updated&max-results=$SCAN_MAX"
        ) ?: return
        try {
            val entries = JSONObject(body).optJSONObject("feed")?.optJSONArray("entry")
                ?: return
            val now = System.currentTimeMillis()
            for (i in 0 until entries.length()) {
                try {
                    val e = entries.getJSONObject(i)
                    handleEntry(ctx, p, e, now)
                } catch (_: Exception) {
                    /* একটা পোস্ট খারাপ থাকলে বাকিগুলো চলবে */
                }
            }
            pruneEvents(p, now)
        } catch (_: Exception) {
        }
    }

    private fun handleEntry(ctx: Context, p: android.content.SharedPreferences, e: JSONObject, now: Long) {
        val m = BloggerApi.parseEntry(e) ?: return   /* টাইটেল/লিংক-পার্সসহ পুরো মুভি */
        if (m.pid.isBlank() || m.links.isEmpty()) return
        val updated = e.optJSONObject("updated")?.optString("\$t").orEmpty()
        if (updated.isEmpty()) return
        val updatedMs = tsMillis(updated)

        val keys = m.links.map { it.streamUrl.ifBlank { it.tgUrl } }.filter { it.isNotBlank() }
        val raw = p.getString(STATE_KEY + m.pid, null)
        val st = raw?.let { parseState(it) }

        if (st == null) {
            /* প্রথমবার দেখা — বেসলাইন মনে রাখো; তবে এডিটটা খুব তাজা হলে (২৪ ঘণ্টার ভেতরে)
               এবং প্রকাশের পরে ঘটা হলে সেটা আসলে "নতুন এপিসোড যোগ"-ই — নোটিফিকেশন দাও */
            storeState(p, m.pid, updated, updatedMs, keys)
            val published = e.optJSONObject("published")?.optString("\$t").orEmpty()
            val isEditAfterPublish = published.isNotEmpty() &&
                (updatedMs - tsMillis(published)) > 5L * 60 * 1000
            if ((now - updatedMs) <= FRESH_EDIT_MS && isEditAfterPublish) {
                storeEvent(p, m.pid, now)
                notifyUpdate(ctx, m, 0, generic = true)
            }
            return
        }

        /* আগে দেখা পোস্ট — এডিট হয়েছে কি না দেখো */
        if (updatedMs <= st.ms) return
        val keySet = keys.toSet()
        val added = keySet.count { it !in st.keys }
        val removed = st.keys.count { it !in keySet }
        storeState(p, m.pid, updated, updatedMs, keys)
        val net = added - removed
        if (net > 0) {
            /* 🎉 সত্যিকারের নতুন এপিসোড/লিংক যোগ — নোটিফিকেশন + ব্যাজ + Recently Updated */
            storeEvent(p, m.pid, now)
            notifyUpdate(ctx, m, net, generic = false)
        }
        /* net <= 0 → শুধু লিংক বদল/সরানো — নোটিফিকেশন দরকার নেই */
    }

    /* ══════════════ 🟠 ব্যাজ + Recently Updated রো-র জন্য কোয়েরি ══════════════ */

    /** এই মুভির পোস্টারে "আপডেট" ব্যাজ দেখাবে কি না (সর্বশেষ ইভেন্টের N দিনের ভেতরে হলে) */
    fun isFresh(ctx: Context, pid: String): Boolean {
        if (pid.isBlank()) return false
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val t = p.getLong(EVENT_KEY + pid, 0L)
        if (t <= 0L) return false
        val window = Config.UPDATE_BADGE_DAYS.coerceAtLeast(1).toLong() * 24 * 60 * 60 * 1000
        return System.currentTimeMillis() - t <= window
    }

    /** সব তাজা-আপডেট হওয়া পোস্টের pid-লিস্ট (হোমের "🔄 Recently Updated" রো-তে ফিল্টার) */
    fun freshPids(ctx: Context): Set<String> {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val window = Config.UPDATE_BADGE_DAYS.coerceAtLeast(1).toLong() * 24 * 60 * 60 * 1000
        val now = System.currentTimeMillis()
        val out = HashSet<String>()
        for (k in p.all.keys) {
            if (k.startsWith(EVENT_KEY)) {
                val t = p.getLong(k, 0L)
                if (t > 0L && now - t <= window) out.add(k.removePrefix(EVENT_KEY))
            }
        }
        return out
    }

    /** ৭ দিনের পুরনো ইভেন্ট-রেকর্ড মুছে ফেলা (স্টোরেজ ছোট রাখতে) */
    private fun pruneEvents(p: android.content.SharedPreferences, now: Long) {
        try {
            val ed = p.edit()
            var removed = false
            for (k in p.all.keys) {
                if (k.startsWith(EVENT_KEY) && now - p.getLong(k, 0L) > 30L * 24 * 60 * 60 * 1000) {
                    ed.remove(k)
                    removed = true
                }
            }
            if (removed) ed.apply()
        } catch (_: Exception) {
        }
    }

    /* ══════════════ 💾 স্টেট ══════════════ */

    private class State(val ms: Long, val keys: Set<String>)

    private fun parseState(raw: String): State? {
        return try {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("k") ?: JSONArray()
            val ks = HashSet<String>()
            for (i in 0 until arr.length()) ks.add(arr.optString(i))
            State(o.optLong("ms", 0L), ks)
        } catch (_: Exception) {
            null
        }
    }

    private fun storeState(
        p: android.content.SharedPreferences,
        pid: String, updated: String, updatedMs: Long, keys: List<String>
    ) {
        try {
            val o = JSONObject()
            o.put("u", updated)
            o.put("ms", updatedMs)
            o.put("n", keys.size)
            val arr = JSONArray()
            for (k in keys) arr.put(k)
            o.put("k", arr)
            p.edit().putString(STATE_KEY + pid, o.toString()).apply()
        } catch (_: Exception) {
        }
    }

    private fun storeEvent(p: android.content.SharedPreferences, pid: String, now: Long) {
        try {
            p.edit().putLong(EVENT_KEY + pid, now).apply()
        } catch (_: Exception) {
        }
    }

    /** Blogger-এর ISO টাইমস্ট্যাম্প → millis (অফসেট থাকলেও প্রথম ১৯ অক্ষর যথেষ্ট —
        তুলনাগুলো সব একই পদ্ধতিতে হয়, তাই সিস্টেমেটিক অফসেট কেটে যায়) */
    private fun tsMillis(ts: String): Long {
        return try {
            val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            f.timeZone = TimeZone.getTimeZone("UTC")
            f.parse(ts.take(19))?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    /* ══════════════ 🔔 নোটিফিকেশন ══════════════ */

    private fun notifyUpdate(ctx: Context, m: MovieItem, net: Int, generic: Boolean) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        "post_update", "আপডেট করা আপলোড",
                        NotificationManager.IMPORTANCE_DEFAULT
                    )
                )
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) return

            /* 🔞 এডাল্ট হলে ট্যাপে আগে ১৮+ গেট (হোম খুলে) — নরমাল হলে সরাসরি মুভি */
            val intent: Intent
            val isAdult = BloggerApi.isAdult(m)
            if (!isAdult) {
                intent = Intent(ctx, DetailActivity::class.java)
                intent.putExtra("item", m)   /* DetailActivity-র আসল এক্সট্রা-কী */
            } else {
                intent = Intent(ctx, MainActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                intent.putExtra("open_adult", true)
            }
            val reqCode = (2000 + (m.pid.hashCode()).let { if (it < 0) -it else it })
            val pi = PendingIntent.getActivity(
                ctx, reqCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title: String
            val body: String
            if (generic) {
                title = "🔄 ${LangTags.cleanTitle(m.title)} আপডেট হয়েছে!"
                body = "নতুন এপিসোড/লিংক যোগ করা হয়েছে — এখনই চেক করে দেখো!"
            } else {
                title = "🆕 ${LangTags.cleanTitle(m.title)}-এ নতুন এপিসোড যোগ হয়েছে!"
                body = "নতুন $net টা এপিসোড/লিংক — এখনই দেখে নাও!"
            }

            val b = NotificationCompat.Builder(ctx, "post_update")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(pi)
                .setAutoCancel(true)

            /* 🖼 পোস্টার — ছোট (লার্জ আইকন) + টানলে বড় (BigPicture) */
            if (!m.poster.isNullOrBlank()) {
                val big = loadBitmap(m.poster!!, 640)
                if (big != null) {
                    val small = if (maxOf(big.width, big.height) > 160)
                        Bitmap.createScaledBitmap(big, 160, 160 * big.height / big.width, true)
                    else big
                    b.setLargeIcon(small)
                    b.setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(big)
                            .setBigContentTitle(title)
                            .setSummaryText("MovieBoxBD — ${m.title.take(60)}")
                    )
                } else {
                    b.setStyle(NotificationCompat.BigTextStyle().bigText(body))
                }
            } else {
                b.setStyle(NotificationCompat.BigTextStyle().bigText(body))
            }

            nm.notify(reqCode, b.build())
        } catch (_: Exception) {
        }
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

    /* ══════════════ 🌐 HTTP ══════════════ */

    private fun fetch(url: String): String? {
        var conn: java.net.HttpURLConnection? = null
        return try {
            val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            conn = c
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 MovieBoxBD/6.3")
            if (c.responseCode in 200..299)
                c.inputStream.bufferedReader(Charsets.UTF_8).readText()
            else null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
