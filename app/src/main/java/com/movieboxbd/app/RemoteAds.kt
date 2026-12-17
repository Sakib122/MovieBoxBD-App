package com.movieboxbd.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * ☁️ রিমোট অ্যাড-কনফিগ (v5.1) — অ্যাডমিন প্যানেল থেকেই সব অ্যাড-কন্ট্রোল:
 *
 *   GET {ADMIN_API}/api/app/ads-config →
 *   {"ok":true,"gate_enabled":true,"gate_seconds":10,"cooldown_seconds":120,
 *    "normal_links":["…"],"adult_links":["…"],
 *    "poster_ad_enabled":false,"poster_ad_every_n":5,"ts":…}
 *
 * • অ্যাপ খুললেই ব্যাকগ্রাউন্ডে ফেচ → SharedPreferences-এ ক্যাশ → রানিং অ্যাপে সাথে সাথে বসে
 * • সার্ভার বন্ধ / ইন্টারনেট নেই / প্রথমবার চালু → Config.kt-র বিল্ট-ইন ডিফল্টই চলে, কিছুই আটকায় না
 * • 🔞 নরমাল আর ১৮+ লিংক পুল সবসময় আলাদা — নরমাল মুভিতে অ্যাডাল্ট লিংক যাওয়ার কোনো পথ নেই
 *   (১৮+ পুল খালি হলে সাধারণ লিংক চলে — উল্টো দিকটা কখনোই নয়)
 * • ♾ v5.1: আনলিমিটেড লিংক — প্যানেলে যতগুলো চাও ততগুলো (স্যানিটি-ক্যাপ ২০০), রোটেশনে চলে
 * • 🎬 v5.1: পোস্টার-ক্লিক অ্যাড — প্যানেল থেকে চালু/বন্ধ + ফ্রিকোয়েন্সি; ডিফল্ট বন্ধ
 *   GET {ADMIN_API}/api/app/ads-config →
 *   {"ok":true,"gate_enabled":true,"gate_seconds":10,"cooldown_seconds":120,
 *    "normal_links":["…"],"adult_links":["…"],
 *    "poster_ad_enabled":false,"poster_ad_every_n":5,
 *    "open_mode":"inapp","ts":…}          ← 🛡 v6.2: "inapp"=মিনি-ব্রাউজার, "browser"=ডিফল্ট ব্রাউজার
 */
object RemoteAds {

    private const val PREFS = "mbx_remote_ads"

    /* ── চলতি ভ্যালু (মেমোরি — অ্যাপ খুললে ক্যাশ থেকে লোড, নেট থেকে আপডেট) ── */
    @Volatile private var gateEnabled = true
    @Volatile private var gateSeconds = Config.AD_WATCH_SECONDS          /* ডিফল্ট ১০ সেকেন্ড */
    @Volatile private var cooldownSeconds = Config.AD_COOLDOWN_SECONDS   /* ডিফল্ট ১২০ সেকেন্ড */

    /* 🎲 লিংক পুল — প্যানেল খালি দিলে বিল্ট-ইন ডিফল্ট চলে */
    @Volatile private var normalLinks: List<String> = Config.NORMAL_DIRECT_LINKS
    @Volatile private var adultLinks: List<String> = Config.ADULT_DIRECT_LINKS

    /* 🎬 (v5.1) পোস্টার-ক্লিক অ্যাড — প্যানেল থেকে চালু/বন্ধ + ফ্রিকোয়েন্সি; ডিফল্ট বন্ধ */
    @Volatile private var posterAdEnabled = false
    @Volatile private var posterEveryN = Config.POSTER_AD_EVERY_N_DEFAULT

    /* 🛡 (v6.2) অ্যাড-ওপেন মোড — মালিকের সুইচ:
       "inapp"   = অ্যাপের ভেতরের মিনি-ব্রাউজারে (AdGuardActivity) অ্যাড চলবে (ডিফল্ট)
       "browser" = ফোনের ডিফল্ট ব্রাউজারে সরাসরি খুলবে (v5.x-যুগের নিয়ম)
       প্যানেলের ads-config-এ "open_mode" ফিল্ড আসে — বদলালে চলমান অ্যাপেও সাথে সাথে বসে */
    @Volatile private var openMode = Config.AD_OPEN_MODE

    /* 🔊 (v8.0) সাউন্ড-বুস্টারের ম্যাক্স-সীমা (dB) — প্যানেলের ads-config-এ "booster_max"
       ফিল্ড; ইউজার প্লেয়ারের Booster-স্লাইডার 0 → এই ম্যাক্স পর্যন্ত ঘুরাতে পারবে।
       ফিল্ড না দিলে Config.BOOSTER_MAX_DB ডিফল্ট; নিরাপদ-ক্যাপ ২০ dB। */
    @Volatile private var boosterMax = Config.BOOSTER_MAX_DB

    /* 📣 (v7.2) হোমের নোটিশ-বার — প্যানেল থেকে অন/অফ + মেসেজ + লিঙ্ক (মালিকের নির্দেশ);
       ডিফল্ট মান Config.kt-তে — প্রথম ফেচের আগেও নোটিশ দেখা যায় */
    @Volatile private var noticeOn = Config.NOTICE_ON
    @Volatile private var noticeText = Config.NOTICE_TEXT
    @Volatile private var noticeLink = Config.NOTICE_LINK

    /* 🎲 নো-রিপিট র‍্যান্ডম — শেষ দেখানো লিংক পরপর দুইবার আসে না (মালিকের র‍্যান্ডম সিস্টেম) */
    /* 🎲 True rotation (v7.0 — owner order): shuffled cursor, every click = next link,
       full cycle before any repeat; pool change (panel edit) = fresh shuffle. */
    private val orderCache = HashMap<String, List<String>>()
    private val cursor = HashMap<String, Int>()
    private val rnd = java.util.Random()

    /* ── অ্যাপ খুললেই ডাকো — ক্যাশ-করা সেটিং সাথে সাথে মেমোরিতে (নেট না থাকলেও চলে) ── */
    fun loadCached(ctx: Context) {
        try {
            val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            gateEnabled = p.getBoolean("gate_enabled", true)
            gateSeconds = p.getInt("gate_seconds", Config.AD_WATCH_SECONDS).coerceIn(5, 60)
            cooldownSeconds = p.getInt("cooldown_seconds", Config.AD_COOLDOWN_SECONDS).coerceIn(30, 3600)
            normalLinks = sanitize(split(p.getString("normal_links", "")))
                .ifEmpty { Config.NORMAL_DIRECT_LINKS }
            adultLinks = sanitize(split(p.getString("adult_links", "")))
                .ifEmpty { Config.ADULT_DIRECT_LINKS }
            posterAdEnabled = p.getBoolean("poster_ad_enabled", false)
            posterEveryN = p.getInt("poster_every_n", Config.POSTER_AD_EVERY_N_DEFAULT).coerceIn(2, 50)
            openMode = p.getString("open_mode", Config.AD_OPEN_MODE).orEmpty()
                .ifBlank { Config.AD_OPEN_MODE }
            noticeOn = p.getBoolean("notice_on", Config.NOTICE_ON)
            noticeText = p.getString("notice_text", Config.NOTICE_TEXT).orEmpty()
            noticeLink = p.getString("notice_link", Config.NOTICE_LINK).orEmpty()
            boosterMax = p.getInt("booster_max", Config.BOOSTER_MAX_DB).coerceIn(0, 20)
        } catch (_: Exception) {
        }
    }

    /* ── ব্যাকগ্রাউন্ড থ্রেডে প্যানেল থেকে টাটকা সেটিং — সফল হলে মেমোরি+ক্যাশ দুটোতেই বসে ──
       🛡 (v6.9) ব্যাকএন্ড-চাপ বাঁচাতে থ্রটল — সর্বশেষ ফেচের ৫ মিনিটের ভেতরে আর ফেচ নয়:
       আগে হোমের প্রতি onResume-এই একটা করে রিকোয়েস্ট যেত (বারবার হোমে ফিরলে ঝড়ঝড়
       রিকোয়েস্ট) — এখন হাজার ইউজার হলেও কনফিগ-ফেচ নেটওয়ার্ক-লোড নগণ্য */
    @Volatile private var lastFetchTs = 0L

    fun refreshAsync(ctx: Context) {
        val api = Config.ADMIN_API.trimEnd('/')
        if (api.isBlank()) return
        val now = System.currentTimeMillis()
        if (now - lastFetchTs < 90_000L) return   /* 🆕 (v7.0) ৫ মিনিট → ৯০ সেকেন্ড — প্যানেল-সেভ অ্যাপে আরও দ্রুত */
        lastFetchTs = now
        Thread {
            var c: HttpURLConnection? = null
            try {
                val conn = URL("$api/api/app/ads-config").openConnection() as HttpURLConnection
                c = conn
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.setRequestProperty("User-Agent", "MovieBoxBD/${BuildConfig.VERSION_NAME}")
                if (conn.responseCode !in 200..299) return@Thread
                val j = JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).readText())
                if (!j.optBoolean("ok", false)) return@Thread
                val nLinks = sanitize(j.optJSONArray("normal_links"))
                val aLinks = sanitize(j.optJSONArray("adult_links"))
                val gOn = j.optBoolean("gate_enabled", true)
                val gSec = j.optInt("gate_seconds", Config.AD_WATCH_SECONDS).coerceIn(5, 60)
                val cSec = j.optInt("cooldown_seconds", Config.AD_COOLDOWN_SECONDS).coerceIn(30, 3600)
                val pOn = j.optBoolean("poster_ad_enabled", false)   /* 🎬 v5.1 */
                val pN = j.optInt("poster_ad_every_n", Config.POSTER_AD_EVERY_N_DEFAULT).coerceIn(2, 50)
                /* 🛡 v6.2: মালিকের সুইচ — মিনি-ব্রাউজার না ডিফল্ট-ব্রাউজার; অপরিচিত মান এলে inapp */
                val oMode = j.optString("open_mode", Config.AD_OPEN_MODE).trim()
                    .let { if (it == "browser") "browser" else "inapp" }
                /* 📣 (v7.2) নোটিশ — প্যানেলের অন/অফ + মেসেজ + লিঙ্ক */
                val nOn = j.optBoolean("notice_on", Config.NOTICE_ON)
                val nText = j.optString("notice_text", Config.NOTICE_TEXT).trim().take(200)
                val nLink = j.optString("notice_link", Config.NOTICE_LINK).trim().take(300)
                /* 🔊 (v8.0) বুস্টার-ম্যাক্স — প্যানেলের "booster_max" ফিল্ড (0–20 dB) */
                val bMax = j.optInt("booster_max", Config.BOOSTER_MAX_DB).coerceIn(0, 20)
                ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean("gate_enabled", gOn)
                    .putInt("gate_seconds", gSec)
                    .putInt("cooldown_seconds", cSec)
                    .putBoolean("poster_ad_enabled", pOn)
                    .putInt("poster_every_n", pN)
                    .putString("open_mode", oMode)
                    .putBoolean("notice_on", nOn)
                    .putString("notice_text", nText)
                    .putString("notice_link", nLink)
                    .putInt("booster_max", bMax)
                    .putString("normal_links", join(nLinks))
                    .putString("adult_links", join(aLinks))
                    .apply()
                /* ☁️ মেমোরিতেও — পরের যেকোনো গেট সাথে সাথে নতুন সেটিং মানবে */
                gateEnabled = gOn
                gateSeconds = gSec
                cooldownSeconds = cSec
                posterAdEnabled = pOn
                posterEveryN = pN
                openMode = oMode
                noticeOn = nOn
                noticeText = nText
                noticeLink = nLink
                boosterMax = bMax
                if (nLinks.isNotEmpty()) normalLinks = nLinks
                if (aLinks.isNotEmpty()) adultLinks = aLinks
            } catch (_: Exception) {
            } finally {
                c?.disconnect()
            }
        }.start()
    }

    /* ── getters — Ads.kt এগুলোই ব্যবহার করে ── */
    fun gateOn(): Boolean = gateEnabled
    fun watchSeconds(): Int = gateSeconds
    fun cooldownSeconds(): Int = cooldownSeconds
    fun posterAdOn(): Boolean = posterAdEnabled   /* 🎬 v5.1 */
    fun posterEveryN(): Int = posterEveryN        /* 🎬 v5.1 */
    /* 🛡 v6.2: true মানে মালিক প্যানেল থেকে "ডিফল্ট ব্রাউজারে অ্যাড" সুইচ অন করেছেন */
    /* 🛡 (v7.7) প্যানেল "inapp"/"browser" পাঠায়; বোনাস-এলিয়াস "default"-ও ব্রাউজার-মোড গণ্য —
   ভবিষ্যৎ প্যানেল-ভ্যালুতেও দুই-মোড সুইচ ভাঙবে না */
    fun opensInBrowser(): Boolean = openMode == "browser" || openMode == "default"

    /* 📣 (v7.2) নোটিশ-বার getters — MainActivity হোমে বসায়; মেসেজ খালি হলেও অফ গণ্য */
    fun noticeOn(): Boolean = noticeOn && noticeText.isNotBlank()
    fun noticeText(): String = noticeText
    fun noticeLink(): String = noticeLink

    /* 🔊 (v8.0) বুস্টার-ম্যাক্স getter — প্লেয়ারের Booster-ডায়ালগ এটাই পড়ে */
    fun boosterMax(): Int = boosterMax

    /* ── 🎲 র‍্যান্ডম ডিরেক্ট-লিংক — নরমাল আর ১৮+ পুল কখনো মেশে না ──
       নরমাল মুভি → শুধু normal_links; ১৮+ মুভি → শুধু adult_links।
       প্রতিবার র‍্যান্ডম পিক, তবে সর্বশেষ দেখানো লিংক পরপর দুইবার আসে না। */
    /* ── 🎲 ট্রু রোটেশন (v7.0): পুলটা একবার শাফল → কার্সার এক ঘর এগিয়ে পরের লিঙ্ক।
       সব লিঙ্ক ঘুরে আসার আগে একটাও রিপিট হয় না; পুল বদলালে আবার শাফল+কার্সার-রিসেট।
       নরমাল আর ১৮+ পুল আগের মতোই কখনো মেশে না। */
    private fun orderedPool(adult: Boolean): List<String> {
        val pool = (if (adult) adultLinks else normalLinks).filter { it.isNotBlank() }
        if (pool.size <= 1) return pool
        val key = if (adult) "adult" else "normal"
        var ord = orderCache[key]
        if (ord == null || ord.size != pool.size || ord.toSet() != pool.toSet()) {
            ord = pool.toMutableList().also { it.shuffle(rnd) }
            orderCache[key] = ord
            cursor[key] = 0
        }
        return ord
    }

    fun directLinkNow(adult: Boolean): String {
        val key = if (adult) "adult" else "normal"
        val ord = orderedPool(adult)
        if (ord.isEmpty()) return ""
        val i = (cursor[key] ?: 0) % ord.size
        cursor[key] = i + 1
        return ord[i]
    }

    /* 🛡 (v6.2) লোড-ফেইল রোটেশন — AdGuard-স্ক্রিনে একটা লিংক লোড হতে ব্যর্থ হলে
       failed লিঙ্কটা বাদ দিয়ে ওই পুল থেকেই (নরমাল বা ১৮+ — কখনো মেশে না) অন্য একটা।
       খালি রিটার্ন মানে পুলে আর কোনো বিকল্প লিঙ্ক নেই — ডাকার জায়গা থেকে গ্রেস-ফলব্যাক। */
    fun nextDirectLink(adult: Boolean, failed: String?, tried: Set<String> = emptySet()): String {
        val f = (failed ?: "").trim()
        val pool = (if (adult) adultLinks else normalLinks).filter {
            it.isNotBlank() && it != f && it !in tried
        }
        return if (pool.isEmpty()) "" else pool[rnd.nextInt(pool.size)]
    }

    /* ── স্যানিটাইজ: শুধু http(s) লিংক — ফাঁকা/ডুপ্লিকেট বাদ, সর্বোচ্চ ২০০টা (v5.1: আনলিমিটেড) ── */
    private fun sanitize(raw: List<String>): List<String> {
        val out = ArrayList<String>()
        for (u in raw) {
            val s = u.trim()
            if (s.length < 12) continue
            if (!s.startsWith("http://") && !s.startsWith("https://")) continue
            if (!out.contains(s)) out.add(s)
            if (out.size >= 200) break
        }
        return out
    }

    private fun sanitize(arr: JSONArray?): List<String> {
        val out = ArrayList<String>()
        if (arr == null) return out
        for (i in 0 until arr.length()) out.add(arr.optString(i, ""))
        return sanitize(out)
    }

    private fun split(s: String?): List<String> = (s ?: "").split("\n")
    private fun join(l: List<String>): String = l.joinToString("\n")
}
