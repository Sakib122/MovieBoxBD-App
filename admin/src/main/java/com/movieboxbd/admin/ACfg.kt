package com.movieboxbd.admin

import android.content.Context
import java.security.MessageDigest

/**
 * ⚙️ MovieBoxBD Admin (v6.0) — সার্ভার + পাসওয়ার্ড-সেশন হ্যান্ডলিং:
 *
 *  • সার্ভার = ওয়েবসাইটের অ্যাডমিন প্যানেলের সেই একই koyeb সার্ভার
 *  • পাসওয়ার্ড দিলেই লগইন — সার্ভারের TOKEN হিসাব একইভাবে করে কুকি বানানো হয়
 *    (কুকি-নাম: mbx_admin, মান: sha256("mbx-admin:"+পাসওয়ার্ড)-এর প্রথম ৪০ অক্ষর)
 *  • ওয়েবসাইটে যা করতে পারেন, এই অ্যাপেও সেম — ড্যাশবোর্ড (WebView) + নেটিভ চ্যাট/রিকোয়েস্ট
 */
object ACfg {

    private const val PREFS = "mbx_admin_prefs"

    /* ডিফল্ট সার্ভার (ইউজার-অ্যাপের ADMIN_API-এর সাথে এক) — লগইন-পেজে বদলানো যায় */
    const val DEFAULT_SERVER = "https://fit-orangutan-sakiblifestyle-f51d1556.koyeb.app"

    /* ── সেশন ── */
    var server: String = DEFAULT_SERVER
    var token: String = ""

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        server = p.getString("server", DEFAULT_SERVER).orEmpty().ifBlank { DEFAULT_SERVER }
        token = p.getString("token", "").orEmpty()
    }

    fun save(ctx: Context, serverUrl: String, password: String) {
        server = serverUrl.trim().trimEnd('/')
        token = computeToken(password)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("server", server)
            .putString("token", token)
            .apply()
    }

    fun loggedIn(): Boolean = token.isNotBlank()

    fun logout(ctx: Context) {
        token = ""
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("token", "").apply()
    }

    /* 🔐 সার্ভারের সাথে হুবহু একই হিসাব — web/stats_routes.py দেখো:
       TOKEN = sha256(("mbx-admin:" + ADMIN_PASSWORD).encode()).hexdigest()[:40] */
    fun computeToken(password: String): String {
        val d = MessageDigest.getInstance("SHA-256")
            .digest(("mbx-admin:" + password).toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }.take(40)
    }

    fun base(): String = server.trimEnd('/')
}
