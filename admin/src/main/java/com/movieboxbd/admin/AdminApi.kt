package com.movieboxbd.admin

import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * 🔌 AdminApi (v6.0.3) — অ্যাডমিন প্যানেলের নতুন API-গুলোর ক্লায়েন্ট:
 *
 *   GET  /admin/api/verify          → পাসওয়ার্ড/সেশন ঠিক আছে কি না
 *   GET  /admin/api/requests        → সব মুভি-রিকোয়েস্ট (অটো-ম্যাচ স্ক্যানসহ)
 *   POST /admin/api/requests/act    → done | pending | delete
 *   GET  /admin/api/chats           → চ্যাট-লিস্ট (নাম, শেষ মেসেজ, আনরিড)
 *   GET  /admin/api/chat/messages   → ইনবক্স (টানলেই ইউজারের মেসেজ পড়া-মার্ক)
 *   POST /admin/api/chat/send       → উত্তর (টেক্সট + 📷 + 🎤)
 *   GET  /admin/api/unread-total    → সব চ্যাট মিলিয়ে আনরিড (ব্যাজ/নোটিফিকেশন)
 *   GET  /admin/api/notify/poll     → 🔔 সার্ভিসের ইনস্ট্যান্ট-পোল (নতুন)
 *
 * সব কলে Cookie: mbx_admin=<token> যায় — ওয়েবসাইটের লগইনের সাথেই এক।
 *
 * 🛠 v6.0.3 ডুপ্লিকেট-ফিক্স: সার্ভার এখন প্রতিটা মেসেজে unique mid দেয় —
 * ক্লায়েন্ট mid দেখে dedupe করে; after-ও পুরো প্রিসিশনের সেকেন্ড-ফ্লোট যায়।
 */
object AdminApi {

    data class Req(
        val id: String, val name: String, val movie: String, val year: String,
        val status: String, val auto: Boolean, val movieTitle: String, val ts: Long
    )

    data class ChatRow(
        val name: String, val lastType: String, val lastText: String,
        val lastFrom: String, val unread: Int, val ts: Long,
        val lastDur: Int = 0   /* 🆕 শেষ মেসেজ ভয়েস হলে দৈর্ঘ্য (সেকেন্ড) — লিস্টে 🎤 0:12 */
    )

    data class Msg(
        val from: String, val type: String, val text: String, val media: String,
        val ts: Long,       /* দেখানোর জন্য (ms) */
        val sec: Double,    /* 🛠 after-ফিল্টারের পুরো প্রিসিশন */
        val mid: String,    /* 🛠 সার্ভারের unique আইডি */
        val dur: Int = 0,   /* 🆕 ভয়েসের দৈর্ঘ্য (সেকেন্ড) — বাবলে ⏱ 0:12 */
        val rh: String = "" /* 🆕 রিকোয়েস্ট-রিপ্লাই হেডলাইন (মুভির নাম) */
    )

    data class SendResult(val ok: Boolean, val tsMs: Long, val mid: String)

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
                        o.optInt("unread", 0), (o.optDouble("ts", 0.0) * 1000).toLong(),
                        last.optInt("d", 0)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    /* ── 💬 ইনবক্স — afterSec (সেকেন্ড-ফ্লোট)-এর পরের মেসেজ; টানলেই ইউজারের মেসেজ পড়া-মার্ক ── */
    fun messages(name: String, afterSec: Double): List<Msg> {
        val afterStr = if (afterSec <= 0.0) "0"
        else java.math.BigDecimal(afterSec).stripTrailingZeros().toPlainString()
        val (code, body) = get(
            "/admin/api/chat/messages?after=$afterStr&name=" +
                java.net.URLEncoder.encode(name, "UTF-8")
        )
        if (code !in 200..299) return emptyList()
        val out = ArrayList<Msg>()
        try {
            val arr = JSONObject(body ?: "").optJSONArray("msgs") ?: return emptyList()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val sec = o.optDouble("ts", 0.0)
                out.add(
                    Msg(
                        o.optString("f", "u"), o.optString("t", "text"),
                        o.optString("x"), o.optString("m"),
                        (sec * 1000).toLong(), sec, o.optString("mid", ""),
                        o.optInt("d", 0), o.optString("rh", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    /* ── 💬 উত্তর পাঠানো (টেক্সট / ছবি / ভয়েস — multipart) → SendResult(ok, tsMs, mid)
       🆕 dur = ভয়েসের দৈর্ঘ্য (সেকেন্ড) · rh = রিকোয়েস্ট-রিপ্লাই হেডলাইন (মুভির নাম) ── */
    fun send(
        name: String, text: String, image: File? = null, voice: File? = null,
        dur: Int = 0, rh: String = ""
    ): SendResult {
        if (text.isBlank() && image == null && voice == null) return SendResult(false, 0, "")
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
            if (dur > 0) field("dur", dur.toString())           /* 🆕 ভয়েস-দৈর্ঘ্য */
            if (rh.isNotBlank()) field("rh", rh.take(120))      /* 🆕 রিকোয়েস্ট-রিপ্লাই হেডলাইন */
            image?.let { fileField("image", it, "image/jpeg") }
            voice?.let { fileField("voice", it, "audio/mp4") }
            out.write("--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            out.flush()
            if (c.responseCode !in 200..299) return SendResult(false, 0, "")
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

    fun markSeen(name: String): Boolean =
        postJson("/admin/api/chat/seen", JSONObject().put("name", name)) in 200..299

    /* ── 🔔 সব চ্যাটের মিলিত আনরিড (ব্যাজের জন্য) ── */
    fun unreadTotal(): Int {
        val (code, body) = get("/admin/api/unread-total")
        if (code !in 200..299) return 0
        return try { JSONObject(body ?: "").optInt("n", 0) } catch (_: Exception) { 0 }
    }

    /* ══ 🔔 v6.0.3 — অ্যাডমিন-সার্ভিসের এক-পোল নোটিফিকেশন স্টেট ══
       🛠 v6.0.5 — newReqTs: নতুন রিকোয়েস্টের ts (সেকেন্ড) — এই পোল-রেসপন্সটাই
       ওয়াটারমার্ক, আলাদা requests()-কল ছাড়াই একবার নোটিফাই → একবারই কনজিউম */
    data class AdminNotify(
        val ok: Boolean,
        val unreadN: Int,
        val newReqN: Int,
        val newReqName: String,
        val newReqMovie: String,
        val newReqTs: Double = 0.0
    )

    fun notifyPoll(afterReqSec: Double): AdminNotify {
        val afterStr = if (afterReqSec <= 0.0) "0"
        else java.math.BigDecimal(afterReqSec).stripTrailingZeros().toPlainString()
        val (code, body) = get("/admin/api/notify/poll?after_req=$afterStr")
        if (code !in 200..299) return AdminNotify(false, 0, 0, "", "")
        return try {
            val j = JSONObject(body ?: "")
            val nr = j.optJSONObject("new_req")
            AdminNotify(
                ok = j.optBoolean("ok", false),
                unreadN = j.optInt("unread_n", 0),
                newReqN = j.optInt("new_req_n", 0),
                newReqName = nr?.optString("name") ?: "",
                newReqMovie = nr?.optString("movie") ?: "",
                newReqTs = nr?.optDouble("ts", 0.0) ?: 0.0
            )
        } catch (_: Exception) {
            AdminNotify(false, 0, 0, "", "")
        }
    }

    /* ══ 🗑 v6.0.4 — শুধু-অ্যাডমিন মেসেজ-ডিলিট / চ্যাট-ক্লিন ══
       ইউজারের কোনো ডিলিট-অনুমতি নেই — সার্ভারে তিনটা রুটই কুকি-গার্ডেড */
    fun deleteMsg(name: String, mid: String): Boolean =
        postJson(
            "/admin/api/chat/msg/delete",
            JSONObject().put("name", name.take(40)).put("mid", mid)
        ) in 200..299

    fun clearChat(name: String): Boolean =
        postJson("/admin/api/chat/clear", JSONObject().put("name", name.take(40))) in 200..299

    /* 🗑 v6.0.5 — ইউজারকে চ্যাট-তালিকা থেকেই মুছে ফেলা (মেসেজসহ পুরো এন্ট্রি) */
    fun deleteChat(name: String): Boolean =
        postJson("/admin/api/chat/delete", JSONObject().put("name", name.take(40))) in 200..299

    fun clearAllChats(): Boolean =
        postJson("/admin/api/chats/clear-all", JSONObject()) in 200..299

    fun mediaUrl(mid: String): String = ACfg.base() + "/media/" + mid
}
