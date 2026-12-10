package com.movieboxbd.app

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * 💬 Admin Chat (v6.0) — Messenger-স্টাইল চ্যাটের API:
 *
 *   POST {ADMIN_API}/api/chat/send      → মেসেজ পাঠানো (multipart: name, text, image, voice)
 *   GET  {ADMIN_API}/api/chat/messages  → মেসেজ-লিস্ট (?name=X&after=ts)
 *   POST {ADMIN_API}/api/chat/seen      → অ্যাডমিনের মেসেজ পড়া হলো
 *   GET  {ADMIN_API}/api/chat/unread    → অ্যাডমিনের আনরিড (ওয়ার্কার নোটিফিকেশনে ব্যবহার করে)
 *
 * মেসেজ ফরম্যাট: {"f":"u|a","t":"text|img|voice","x":"লেখা","m":"media-id","ts":…}
 * ছবি/ভয়েস দেখতে: {ADMIN_API}/media/<m>
 */
object AdminChat {

    private const val PREFS = "mbx_chat_prefs"

    data class Msg(
        val from: String,   // "u" = আমি, "a" = অ্যাডমিন
        val type: String,   // text | img | voice
        val text: String,
        val media: String,
        val ts: Long
    )

    fun mediaUrl(mid: String): String =
        Config.ADMIN_API.trimEnd('/') + "/media/" + mid

    /* ── চ্যাটের নাম (প্রথমবার ইউজার নিজে দেবে) ── */
    fun savedName(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("name", "").orEmpty()

    fun saveName(ctx: Context, name: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("name", name.take(40)).apply()
    }

    /* ── 🎤 ভয়েস ফাইল সেভ করার জায়গা ── */
    fun newVoiceFile(ctx: Context): File =
        File(ctx.cacheDir, "voice_" + System.currentTimeMillis() + ".m4a")

    /* ── মেসেজ পাঠানো — টেক্সট / ছবি / ভয়েস যেকোনো একটা বা কয়েকটা ──
       ব্যাকগ্রাউন্ড থ্রেড থেকে ডাকতে হবে। ফেরত: true = চলে গেছে */
    fun send(
        ctx: Context,
        name: String,
        text: String,
        image: File? = null,
        voice: File? = null
    ): Boolean {
        val api = Config.ADMIN_API.trimEnd('/')
        if (api.isBlank() || name.isBlank()) return false
        if (text.isBlank() && image == null && voice == null) return false
        var c: HttpURLConnection? = null
        return try {
            val boundary = "----mbx" + System.currentTimeMillis()
            c = URL("$api/api/chat/send").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.doOutput = true
            c.setRequestProperty(
                "Content-Type", "multipart/form-data; boundary=$boundary"
            )
            c.setRequestProperty("User-Agent", "MovieBoxBD/${BuildConfig.VERSION_NAME}")
            val out = c.outputStream
            fun field(k: String, v: String) {
                out.write(
                    ("--$boundary\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n")
                        .toByteArray(Charsets.UTF_8)
                )
            }
            fun fileField(k: String, f: File, mime: String) {
                out.write(
                    ("--$boundary\r\nContent-Disposition: form-data; name=\"$k\"; " +
                        "filename=\"${f.name}\"\r\nContent-Type: $mime\r\n\r\n")
                        .toByteArray(Charsets.UTF_8)
                )
                FileInputStream(f).use { it.copyTo(out, 8192) }
                out.write("\r\n".toByteArray(Charsets.UTF_8))
            }
            field("name", name.take(40))
            if (text.isNotBlank()) field("text", text.take(2000))
            image?.let { fileField("image", it, guessImageMime(it)) }
            voice?.let { fileField("voice", it, "audio/mp4") }
            out.write("--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            out.flush()
            c.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            c?.disconnect()
        }
    }

    private fun guessImageMime(f: File): String = when {
        f.name.endsWith(".png", true) -> "image/png"
        f.name.endsWith(".webp", true) -> "image/webp"
        f.name.endsWith(".gif", true) -> "image/gif"
        else -> "image/jpeg"
    }

    /* ── মেসেজ টানা — after-এর পরের মেসেজগুলো (ব্যাকগ্রাউন্ড থ্রেড থেকে ডাকতে হবে) ── */
    fun messages(name: String, after: Long): List<Msg> {
        val api = Config.ADMIN_API.trimEnd('/')
        if (api.isBlank() || name.isBlank()) return emptyList()
        var c: HttpURLConnection? = null
        return try {
            val url = "$api/api/chat/messages?after=$after&name=" +
                java.net.URLEncoder.encode(name.take(40), "UTF-8")
            c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "MovieBoxBD/${BuildConfig.VERSION_NAME}")
            if (c.responseCode !in 200..299) return emptyList()
            val j = JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).readText())
            val arr = j.optJSONArray("msgs") ?: return emptyList()
            val out = ArrayList<Msg>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    Msg(
                        from = o.optString("f", "u"),
                        type = o.optString("t", "text"),
                        text = o.optString("x", ""),
                        media = o.optString("m", ""),
                        ts = (o.optDouble("ts", 0.0) * 1000).toLong()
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

    /* ── অ্যাডমিনের মেসেজ "পড়া হলো" মার্ক (ব্যাকগ্রাউন্ড থ্রেড) ── */
    fun markSeen(name: String) {
        val api = Config.ADMIN_API.trimEnd('/')
        if (api.isBlank() || name.isBlank()) return
        var c: HttpURLConnection? = null
        try {
            val body = JSONObject().put("name", name.take(40))
            c = URL("$api/api/chat/seen").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            OutputStreamWriter(c.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            c.responseCode
        } catch (_: Exception) {
        } finally {
            c?.disconnect()
        }
    }

    data class Unread(val n: Int, val lastTs: Long)

    /* ── অ্যাডমিনের আনরিড সংখ্যা (ওয়ার্কারের নোটিফিকেশনের জন্য) ── */
    fun unread(name: String): Unread {
        val api = Config.ADMIN_API.trimEnd('/')
        if (api.isBlank() || name.isBlank()) return Unread(0, 0)
        var c: HttpURLConnection? = null
        return try {
            val url = "$api/api/chat/unread?name=" +
                java.net.URLEncoder.encode(name.take(40), "UTF-8")
            c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            if (c.responseCode !in 200..299) return Unread(0, 0)
            val j = JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).readText())
            Unread(j.optInt("n", 0), (j.optDouble("last_ts", 0.0) * 1000).toLong())
        } catch (_: Exception) {
            Unread(0, 0)
        } finally {
            c?.disconnect()
        }
    }
}
