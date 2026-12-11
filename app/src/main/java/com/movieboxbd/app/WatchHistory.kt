package com.movieboxbd.app

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

/**
 * 🕐 দেখা হিস্ট্রি (v6.1) — ইউজার আসলে কী দেখলো তার তালিকা (মালিকের নির্দেশ):
 *  • রেকর্ড হয় আসল প্লে শুরুর মুহূর্তে (DetailActivity.startMini) — মুভির পোস্টার,
 *    লেবেল আর সব লিংকসহ পুরো MovieItem সিরিয়ালাইজ করে জমা হয়; তাই হিস্ট্রির
 *    পোস্টারে ক্লিক করলেই হুবহু আগের মতো ডিটেইল-পেজ খুলে প্লে শুরু হয়
 *  • একই মুভি আবার দেখলে ডুপ্লিকেট হয় না — আগের এন্ট্রি সবার উপরে উঠে আসে
 *  • মালিকের নিয়ম: **শেষ ৭ দিনের** হিস্ট্রি — প্রতিবার পড়া/লেখার সময় ৭ দিনের
 *    পুরনো এন্ট্রি অটোমেটিক মুছে যায় (কোনো বাটন চাপা লাগে না)
 *  • ক্যাটাগরি: মুভি / ওয়েব সিরিজ / ১৮+ — পোস্টের লেবেল থেকেই ঠিক হয়
 *  • পুরোটা ডিভাইসেই থাকে (SharedPreferences) — কোনো সার্ভার/অ্যাকাউন্ট লাগে না
 */
object WatchHistory {

    const val TYPE_MOVIE = "movie"
    const val TYPE_SERIES = "series"
    const val TYPE_ADULT = "adult"

    private const val PREFS = "mbx_history"
    private const val KEY = "items"
    private const val MAX_ITEMS = 200
    private const val KEEP_MS = 7L * 24 * 60 * 60 * 1000L   /* ⏳ মালিকের নিয়ম: ৭ দিন */

    data class Entry(
        val ts: Long,          /* শেষ কখন দেখা হয়েছিল */
        val type: String,      /* movie | series | adult */
        val title: String,
        val poster: String,
        val ep: String,        /* শেষ যে লিংক/এপিসোড চলছিল */
        val item: MovieItem    /* পুরো মুভি — লিংকসহ (হিস্ট্রি থেকে সরাসরি প্লে) */
    )

    /* ── ক্যাটাগরি চেনা — পোস্টের লেবেল থেকে ── */
    fun typeOf(labels: List<String>): String {
        val low = labels.map { it.trim().lowercase() }
        if (low.any { it.contains("18+") || it.contains("adult") }) return TYPE_ADULT
        if (low.any { it.contains("series") || Config.WEB_SERIES_LABELS.any { w -> it.contains(w.lowercase()) } })
            return TYPE_SERIES
        return TYPE_MOVIE
    }

    /** আসল প্লে শুরু হলে ডাকো — একই মুভি হলে পুরনো এন্ট্রি উঠে গিয়ে নতুন সময় বসে */
    fun record(ctx: Context, movie: MovieItem, playingEp: String) {
        try {
            val arr = rawArr(ctx)
            val out = JSONArray()
            val key = keyOf(movie)
            out.put(makeEntry(movie, playingEp))
            val now = System.currentTimeMillis()
            var count = 1
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (now - o.optLong("ts", 0L) > KEEP_MS) continue   /* ⏳ ৭ দিন পার → অটো-মুছে যাক */
                if (keyOfRow(o) == key) continue                    /* একই মুভি — নতুনটাই থাকবে */
                if (count >= MAX_ITEMS) break
                out.put(o)
                count++
            }
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, out.toString()).apply()
        } catch (_: Exception) {
        }
    }

    /** সব হিস্ট্রি (নতুন আগে) — পড়ার সময়ও ৭-দিনের পুরনো ফেলে দেওয়া হয় */
    fun all(ctx: Context): List<Entry> {
        val out = ArrayList<Entry>()
        try {
            val arr = rawArr(ctx)
            val now = System.currentTimeMillis()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (now - o.optLong("ts", 0L) > KEEP_MS) continue
                val item = decode(o.optString("blob"))
                    ?: continue
                out.add(
                    Entry(
                        ts = o.optLong("ts", 0L),
                        type = o.optString("type", TYPE_MOVIE),
                        title = o.optString("title", item.title),
                        poster = o.optString("poster", item.poster ?: ""),
                        ep = o.optString("ep", ""),
                        item = item
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    /** "সব মুছুন" বাটনের জন্য */
    fun clear(ctx: Context) {
        try {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
        } catch (_: Exception) {
        }
    }

    /* ── ভেতরের রান্নাবাড়ি ── */

    private fun makeEntry(movie: MovieItem, ep: String): JSONObject = JSONObject()
        .put("ts", System.currentTimeMillis())
        .put("type", typeOf(movie.labels))
        .put("title", movie.title)
        .put("poster", movie.poster ?: "")
        .put("ep", ep)
        .put("pid", movie.pid)
        .put("pl", movie.permalink)
        .put("blob", encode(movie))

    private fun keyOf(movie: MovieItem): String = movie.pid.ifBlank { movie.permalink }
    private fun keyOfRow(o: JSONObject): String =
        o.optString("pid").ifBlank { o.optString("pl") }

    private fun rawArr(ctx: Context): JSONArray = try {
        JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]")
    } catch (_: Exception) {
        JSONArray()
    }

    /* MovieItem (MediaLink-সহ) সিরিয়ালাইজ — ছোট বাইনারি ব্লব হয়ে জমা থাকে */
    private fun encode(item: MovieItem): String = try {
        val bos = ByteArrayOutputStream()
        ObjectOutputStream(bos).use { it.writeObject(item) }
        Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    } catch (_: Exception) {
        ""
    }

    private fun decode(s: String): MovieItem? = try {
        ObjectInputStream(ByteArrayInputStream(Base64.decode(s, Base64.NO_WRAP))).use {
            it.readObject() as MovieItem
        }
    } catch (_: Exception) {
        null
    }
}
