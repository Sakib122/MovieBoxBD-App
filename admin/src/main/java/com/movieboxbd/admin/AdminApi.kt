package com.movieboxbd.admin

import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * 🔌 AdminApi (v6.0) — অ্যাডমিন প্যানেলের নতুন API-গুলোর ক্লায়েন্ট:
 *
 *   GET  /admin/api/verify          → পাসওয়ার্ড/সেশন ঠিক আছে কি না
 *   GET  /admin/api/requests        → সব মুভি-রিকোয়েস্ট (অটো-ম্যাচ স্ক্যানসহ)
 *   POST /admin/api/requests/act    → done | pending | delete
 *   GET  /admin/api/chats           → চ্যাট-লিস্ট (নাম, শেষ মেসেজ, আনরিড)
 *   GET  /admin/api/chat/messages   → ইনবক্স (টানলেই ইউজারের মেসেজ পড়া-মার্ক)
 *   POST /admin/api/chat/send       → উত্তর (টেক্সট + 📷 + 🎤)
 *   GET  /admin/api/unread-total    → সব চ্যাট মিলিয়ে আনরিড (ব্যাজ/নোটিফিকেশন)
 *
 * সব কলে Cookie: mbx_admin=<token> যায় — ওয়েবসাইটের লগইনের সাথেই এক।
 */
object AdminApi {

    data class Req(
        val id: String, val name: String, val movie: String, val year: String,
        val status: String, val auto: Boolean, val movieTitle: String, val ts: Long
    )

    data class ChatRow(
        val name: String, val lastType: String, val lastText: String,
        val lastFrom: String, val unread: Int, val ts: Long
    )

    data class Msg(
        val from: String, val type: String, val text: String, val media: String, val ts: Long
    )

    private fun get(path: String, timeout: Int = 12000): Pair<Int, String?> {
        var c: HttpURLConnection? = null
        return try {
            c = URL(ACfg.base() + path).openConnection() as HttpURLConnection
            c.connectTimeout = timeout
            c.readTimeout = timeout
            c.setRequestProperty("Cookie", "mbx_admin=${ACfg.token}")
            c.setRequestProperty("User-Agent", "MovieBoxBDAdmin/1.0")
            if (c.responseCode in 200..299)
                c.responseCode to c.inputStream.bufferedReader(Charsets.UTF_8).readText()
            else c.responseCode to null
        } catch (_: Exception) {
            -1 to null
        } finally {
            c?.disconnect()
        }
    }

    private fun postJson(path: String, body: JSONObject): Int {
        var c: HttpURLConnection? = null
        return try {
            c = URL(ACfg.base() + path).openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 12000
            c.readTimeout = 12000
            c.doOutput = true
            c.setRequestProperty("Cookie", "mbx_admin=${ACfg.token}")
            c.setRequestProperty("Content-Type", "application/json")
            OutputStreamWriter(c.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            c.responseCode
        } catch (_: Exception) {
            -1
        } finally {
            c?.disconnect()
        }
    }

    /* ── 🔐 লগইন যাচাই ── */
    fun verify(): Boolean {
        val (code, body) = get("/admin/api/verify")
        if (code !in 200..299) return false
        return try { JSONObject(body ?: "").optBoolean("ok", false) } catch (_: Exception) { false }
    }

    /* ── 🎬 রিকোয়েস্ট লিস্ট ── */
    fun requests(): List<Req> {
        val (code, body) = get("/admin/api/requests", 20000)
        if (code !in 200..299) return emptyList()
        val out = ArrayList<Req>()
        try {
            val arr = JSONObject(body ?: "").optJSONArray("items") ?: return emptyList()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    Req(
                        o.optString("id"), o.optString("name"), o.optString("movie"),
                        o.optString("year"), o.optString("status", "pending"),
                        o.optBoolean("auto", false), o.optString("movie_title"),
                        (o.optDouble("ts", 0.0) * 1000).toLong()
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    /* ── 🎬 রিকোয়েস্ট অ্যাকশন — done / pending / delete ── */
    fun requestAct(id: String, action: String, movieTitle: String = ""): Boolean =
        postJson(
            "/admin/api/requests/act",
            JSONObject().put("id", id).put("action", action)
                .put("movie_title", movieTitle)
        ) in 200..299

    /* ── 💬 চ্যাট-লিস্ট ── */
    fun chats(): List<ChatRow> {
        val (code, body) = get("/admin/api/chats")
        if (code !in 200..299) return emptyList()
        val out = ArrayList<ChatRow>()
        try {
            val arr = JSONObject(body ?: "").optJSONArray("items") ?: return emptyList()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val last = o.optJSONObject("last") ?: JSONObject()
                out.add(
                    ChatRow(
                        o.optString("name"), last.optString("t", "text"),
                        last.optString("x"), last.optString("f", "u"),
                        o.optInt("unread", 0), (o.optDouble("ts", 0.0) * 1000).toLong()
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    /* ── 💬 ইনবক্স — after-এর পরের মেসেজ; টানলেই ইউজারের মেসেজ পড়া-মার্ক হয় ── */
    fun messages(name: String, after: Long): List<Msg> {
        val (code, body) = get(
            "/admin/api/chat/messages?after=$after&name=" +
                java.net.URLEncoder.encode(name, "UTF-8")
        )
        if (code !in 200..299) return emptyList()
        val out = ArrayList<Msg>()
        try {
            val arr = JSONObject(body ?: "").optJSONArray("msgs") ?: return emptyList()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    Msg(
                        o.optString("f", "u"), o.optString("t", "text"),
                        o.optString("x"), o.optString("m"),
                        (o.optDouble("ts", 0.0) * 1000).toLong()
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    /* ── 💬 উত্তর পাঠানো (টেক্সট / ছবি / ভয়েস — multipart) ── */
    fun send(name: String, text: String, image: File? = null, voice: File? = null): Boolean {
        if (text.isBlank() && image == null && voice == null) return false
        var c: HttpURLConnection? = null
        return try {
            val boundary = "----mbxadm" + System.currentTimeMillis()
            c = URL(ACfg.base() + "/admin/api/chat/send").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.doOutput = true
            c.setRequestProperty("Cookie", "mbx_admin=${ACfg.token}")
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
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
            image?.let { fileField("image", it, "image/jpeg") }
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

    fun markSeen(name: String): Boolean =
        postJson("/admin/api/chat/seen", JSONObject().put("name", name)) in 200..299

    /* ── 🔔 সব চ্যাটের মিলিত আনরিড (নোটিফিকেশনের জন্য) ── */
    fun unreadTotal(): Int {
        val (code, body) = get("/admin/api/unread-total")
        if (code !in 200..299) return 0
        return try { JSONObject(body ?: "").optInt("n", 0) } catch (_: Exception) { 0 }
    }

    fun mediaUrl(mid: String): String = ACfg.base() + "/media/" + mid
}
