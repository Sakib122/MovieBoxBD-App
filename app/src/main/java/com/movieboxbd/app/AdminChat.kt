package com.movieboxbd.app

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * 💬 Admin Chat (v6.0.3) — Messenger-স্টাইল চ্যাটের API:
 *
 *   POST {ADMIN_API}/api/chat/send      → মেসেজ পাঠানো (multipart: name, text, image, voice)
 *   GET  {ADMIN_API}/api/chat/messages  → মেসেজ-লিস্ট (?name=X&after=ts)
 *   POST {ADMIN_API}/api/chat/seen      → অ্যাডমিনের মেসেজ পড়া হলো
 *   GET  {ADMIN_API}/api/chat/unread    → অ্যাডমিনের আনরিড
 *   GET  {ADMIN_API}/api/notify/poll    → 🔔 সার্ভিসের ইনস্ট্যান্ট-নোটিফিকেশন পোল (নতুন)
 *
 * 🛠 v6.0.3 ডুপ্লিকেট-ফিক্স:
 *   • প্রতিটা মেসেজে সার্ভার unique mid দেয় — ক্লায়েন্ট এটা দেখে একই মেসেজ
 *     দুইবার বসায় না (আগে after-এর সাব-সেকেন্ড অংশ হারিয়ে যাওয়ায় প্রতি পোলে
 *     একই মেসেজ বারবার এসে লিস্ট ভরে যাচ্ছিল)
 *   • after এখন পুরো প্রিসিশনের সেকেন্ড-ফ্লোট (sec) — ms-এ গুলিয়ে ফেলা হয় না
 *   • send-উত্তরে ts+mid ফেরত দেয় — optimistic কপি এর সাথে মিলিয়ে ফেলা হয়
 */
object AdminChat {

    private const val PREFS = "mbx_chat_prefs"

    data class Msg(
        val from: String,   // "u" = আমি, "a" = অ্যাডমিন
        val type: String,   // text | img | voice
        val text: String,
        val media: String,
        val ts: Long,       // দেখানোর জন্য (মিলিসেকেন্ড)
        val sec: Double,    // 🛠 সার্ভারের after-ফিল্টারের জন্য পুরো প্রিসিশন
        val mid: String,    // 🛠 সার্ভারের unique আইডি (ডুপ্লিকেট-চেকের চাবি)
        val dur: Int = 0,   // 🆕 ভয়েসের দৈর্ঘ্য (সেকেন্ড) — বাবলে ⏱ 0:12
        val rh: String = "" // 🆕 রিকোয়েস্ট-রিপ্লাই হেডলাইন (কোন রিকোয়েস্টের উত্তর)
    )

    data class SendResult(val ok: Boolean, val tsMs: Long, val mid: String)

    fun mediaUrl(mid: String): String =
        Config.ADMIN_API.trimEnd('/') + "/media/" + mid

    /* ── নাম একবারই (v6.0.5): চ্যাট আর রিকোয়েস্ট দুই জায়গায় একই নাম চলে ──
       রিকোয়েস্টে নাম দিয়ে থাকলে চ্যাট আর নাম চাইবে না (উল্টোটাও সেই-সেই)।
       পুরনো ইউজারদের জন্য mbx_requests-এর নামও ফলব্যাক হিসেবে চেনা হয়। */
    fun savedName(ctx: Context): String {
        val own = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("name", "").orEmpty()
        if (own.isNotBlank()) return own
        return ctx.getSharedPreferences("mbx_requests", Context.MODE_PRIVATE)
            .getString("name", "").orEmpty()
    }

    fun saveName(ctx: Context, name: String) {
        val n = name.take(40)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("name", n).apply()
        ctx.getSharedPreferences("mbx_requests", Context.MODE_PRIVATE)
            .edit().putString("name", n).apply()
    }

    /* ── 🎤 ভয়েস ফাইল সেভ করার জায়গা ── */
    fun newVoiceFile(ctx: Context): File =
        File(ctx.cacheDir, "voice_" + System.currentTimeMillis() + ".m4a")

    /* ── মেসেজ পাঠানো — টেক্সট / ছবি / ভয়েস যেকোনো একটা ──
       ব্যাকগ্রাউন্ড থ্রেড থেকে ডাকতে হবে। ফেরত: SendResult(ok, tsMs, mid)
       🆕 dur = ভয়েসের দৈর্ঘ্য (সেকেন্ড) — বাবলে ⏱ দেখাবে */
    fun send(
        ctx: Context,
        name: String,
        text: String,
        image: File? = null,
        voice: File? = null,
        dur: Int = 0
    ): SendResult {
        val api = Config.ADMIN_API.trimEnd('/')
        if (api.isBlank() || name.isBlank()) return SendResult(false, 0, "")
        if (text.isBlank() && image == null && voice == null) return SendResult(false, 0, "")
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
            if (dur > 0) field("dur", dur.toString())   /* 🆕 ভয়েস-দৈর্ঘ্য */
            image?.let { fileField("image", it, guessImageMime(it)) }
            voice?.let { fileField("voice", it, "audio/mp4") }
            out.write("--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            out.flush()
            val good = c.responseCode in 200..299
            if (!good) return SendResult(false, 0, "")
            val j = JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).readText())
            SendResult(
                j.optBoolean("ok", false),
                (j.optDouble("ts", 0.0) * 1000).toLong(),
                j.optString("mid", "")
            )
        } catch (_: Exception) {
            SendResult(false, 0, "")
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

    /* ── মেসেজ টানা — afterSec (সেকেন্ড, পুরো প্রিসিশন)-এর পরের মেসেজগুলো ── */
    fun messages(name: String, afterSec: Double): List<Msg> {
        val api = Config.ADMIN_API.trimEnd('/')
        if (api.isBlank() || name.isBlank()) return emptyList()
        var c: HttpURLConnection? = null
        return try {
            val afterStr = if (afterSec <= 0.0) "0"
            else java.math.BigDecimal(afterSec).stripTrailingZeros().toPlainString()
            val url = "$api/api/chat/messages?after=$afterStr&name=" +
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
                val sec = o.optDouble("ts", 0.0)
                out.add(
                    Msg(
                        from = o.optString("f", "u"),
                        type = o.optString("t", "text"),
                        text = o.optString("x", ""),
                        media = o.optString("m", ""),
                        ts = (sec * 1000).toLong(),
                        sec = sec,
                        mid = o.optString("mid", ""),
                        dur = o.optInt("d", 0),
                        rh = o.optString("rh", "")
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

    /* ══ 🔔 v6.0.3 — সার্ভিসের এক-পোল নোটিফিকেশন স্টেট ══
       এক কলেই: অ্যাডমিনের আনরিড মেসেজ + 'হয়ে-গেছে' রিকোয়েস্ট (NotifyService ব্যবহার করে) */
    data class NotifyState(
        val ok: Boolean,
        val chatN: Int,
        val chatLastSec: Double,
        val chatLastType: String,
        val chatLastText: String,
        val done: List<DoneReq>
    )

    data class DoneReq(val id: String, val movie: String, val movieTitle: String,
                       val pid: String, val doneSec: Double)

    fun notifyPoll(name: String, afterChatSec: Double, afterReqSec: Double): NotifyState {
        val api = Config.ADMIN_API.trimEnd('/')
        if (api.isBlank() || name.isBlank())
            return NotifyState(false, 0, 0.0, "", "", emptyList())
        var c: HttpURLConnection? = null
        return try {
            val f = { d: Double ->
                if (d <= 0.0) "0" else java.math.BigDecimal(d).stripTrailingZeros().toPlainString()
            }
            val url = "$api/api/notify/poll?name=" +
                java.net.URLEncoder.encode(name.take(40), "UTF-8") +
                "&after_chat=" + f(afterChatSec) + "&after_req=" + f(afterReqSec)
            c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "MovieBoxBD/${BuildConfig.VERSION_NAME}")
            if (c.responseCode !in 200..299)
                return NotifyState(false, 0, 0.0, "", "", emptyList())
            val j = JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).readText())
            val done = ArrayList<DoneReq>()
            val arr = j.optJSONArray("req_done")
            if (arr != null) for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                done.add(
                    DoneReq(
                        o.optString("id"), o.optString("movie"),
                        o.optString("movie_title"), o.optString("pid"),
                        o.optDouble("done_ts", 0.0)
                    )
                )
            }
            val last = j.optJSONObject("chat_last")
            NotifyState(
                ok = j.optBoolean("ok", false),
                chatN = j.optInt("chat_n", 0),
                chatLastSec = j.optDouble("chat_last_ts", 0.0),
                chatLastType = last?.optString("t", "text") ?: "text",
                chatLastText = last?.optString("x", "") ?: "",
                done = done
            )
        } catch (_: Exception) {
            NotifyState(false, 0, 0.0, "", "", emptyList())
        } finally {
            c?.disconnect()
        }
    }
}
