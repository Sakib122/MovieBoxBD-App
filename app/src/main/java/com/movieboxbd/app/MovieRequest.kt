package com.movieboxbd.app

import android.content.Context
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * 🎬 Movie Request (v6.0) — ইউজারের মুভির অনুরোধ সার্ভারে পাঠায়:
 *
 *   POST {ADMIN_API}/api/request              → নাম + মুভির নাম + সাল (ঐচ্ছিক)
 *   GET  {ADMIN_API}/api/app/requests/check   → নিজের রিকোয়েস্টের স্টেটাস
 *     {"ok":true,"items":[{"id","movie","year","status","auto","movie_title","pid",...}]}
 *
 * • নামটা SharedPreferences-এ মনে রাখা হয় — পরের রিকোয়েস্টে আগে-ভরা থাকে
 * • ব্যাকগ্রাউন্ড ওয়ার্কার (UploadCheckWorker) এই একই চেক-দিয়ে "হয়ে গেছে"
 *   রিকোয়েস্টের নোটিফিকেশন দেয় (নাম ধরে + পোস্টারসহ)
 */
object MovieRequest {

    private const val PREFS = "mbx_requests"

    data class Req(
        val id: String,
        val movie: String,
        val year: String,
        val status: String,      // pending | done
        val auto: Boolean,
        val movieTitle: String,
        val pid: String,
        val ts: Long
    )

    /* ── নাম একবারই (v6.0.5): চ্যাটে নাম দিলে রিকোয়েস্টে আর চাওয়া হবে না ──
       দুই ফ্লো এখন একই ভাণ্ডার শেয়ার করে (mbx_chat_prefs); পুরনো
       mbx_requests-এর নামও ফলব্যাক হিসেবে কাজ চালায়। */
    fun savedName(ctx: Context): String {
        val own = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("name", "").orEmpty()
        if (own.isNotBlank()) return own
        return ctx.getSharedPreferences("mbx_chat_prefs", Context.MODE_PRIVATE)
            .getString("name", "").orEmpty()
    }

    fun saveName(ctx: Context, name: String) {
        val n = name.take(40)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("name", n).apply()
        ctx.getSharedPreferences("mbx_chat_prefs", Context.MODE_PRIVATE)
            .edit().putString("name", n).apply()
    }

    /* ── রিকোয়েস্ট জমা দেওয়া — ok=true হলে সার্ভারে চলে গেছে ── */
    fun submit(ctx: Context, name: String, movie: String, year: String): Boolean {
        val api = Config.ADMIN_API.trimEnd('/')
        if (api.isBlank() || name.isBlank() || movie.isBlank()) return false
        var c: HttpURLConnection? = null
        return try {
            saveName(ctx, name)
            val body = JSONObject()
                .put("name", name.take(40))
                .put("movie", movie.take(120))
                .put("year", year.filter { it.isDigit() }.take(4))
                .put("id", ctx.getSharedPreferences("mbx_stats", Context.MODE_PRIVATE)
                    .getString("install_id", "").orEmpty())
            c = URL("$api/api/request").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 10000
            c.readTimeout = 10000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("User-Agent", "MovieBoxBD/${BuildConfig.VERSION_NAME}")
            OutputStreamWriter(c.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            c.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            c?.disconnect()
        }
    }

    /* ── আমার রিকোয়েস্টগুলোর স্টেটাস (ব্যাকগ্রাউন্ড থ্রেড থেকে ডাকতে হবে) ── */
    fun fetchMine(name: String): List<Req> {
        val api = Config.ADMIN_API.trimEnd('/')
        if (api.isBlank() || name.isBlank()) return emptyList()
        var c: HttpURLConnection? = null
        return try {
            val url = "$api/api/app/requests/check?name=" +
                java.net.URLEncoder.encode(name.take(40), "UTF-8")
            c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "MovieBoxBD/${BuildConfig.VERSION_NAME}")
            if (c.responseCode !in 200..299) return emptyList()
            val j = JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).readText())
            val arr = j.optJSONArray("items") ?: return emptyList()
            val out = ArrayList<Req>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    Req(
                        id = o.optString("id", ""),
                        movie = o.optString("movie", ""),
                        year = o.optString("year", ""),
                        status = o.optString("status", "pending"),
                        auto = o.optBoolean("auto", false),
                        movieTitle = o.optString("movie_title", ""),
                        pid = o.optString("pid", ""),
                        ts = o.optLong("ts", 0)
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        } finally {
            c?.disconnect()
        }
    }
}
