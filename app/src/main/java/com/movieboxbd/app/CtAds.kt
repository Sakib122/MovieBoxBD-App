package com.movieboxbd.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent

/** 🚀 (v7.2) Chrome Custom Tab — ইন-অ্যাপ মোডের অ্যাড এখন ক্রোমের আসল ইঞ্জিনে চলবে।
 *
 *  মালিকের টেস্ট-প্রমাণ (v7.1-এর শিক্ষা): একই ডাইরেক্ট-লিঙ্ক ফোনের ব্রাউজারে
 *  "যতবার দিই ততবার অ্যাড চলে", কিন্তু অ্যাপের WebView-মিনিব্রাউজারে কালো-পেজ —
 *  অ্যাড-নেটওয়ার্ক ওয়েবভিউ-পরিবেশ সার্ভার-সাইডেও চিনে ফেলে। তাই ইন-অ্যাপ মোডের
 *  অ্যাড এখন Custom Tab-এ খোলে = হুবহু Chrome-ইঞ্জিন + Chrome-পরিচয় + Chrome-কুকি:
 *  ① এক-লোড, সাথে সাথে (প্রি-ওয়ার্মড সেশন — লোডিং-স্ক্রিনের দরকার নেই)
 *  ② টুলবার অ্যাপের ব্র্যান্ড-রঙে, শিরোনামসহ — অ্যাপের ভেতরের মতোই দেখায়
 *  ③ ব্যাক চাপলে সরাসরি অ্যাপে ফেরা (অ্যাপ-সুইচিংয়ের ঝামেলা নেই)
 *  ④ গেট-হিসাব = ব্রাউজার-মোডের প্রমাণিত নিয়ম: অ্যাড-পেজে কাটানো সময়ই ক্রেডিট
 *     (Ads.onGatePause ↔ onGateResume), ফিরে এসে আগে-ফেরত হলে সতর্কবার্তা-পপআপ।
 *  ফোনে কোনো ব্রাউজার না থাকলে false — ডাকাঁরা তখন AdGuard-WebView ফলব্যাক খোলে। */
object CtAds {

    /** true = অ্যাড খুলেছে (Custom Tab বা সাধারণ ব্রাউজার); false = কোনো ব্রাউজারই নেই */
    fun open(ctx: Context, url: String): Boolean {
        if (url.isBlank()) return false
        val uri = try {
            Uri.parse(url)
        } catch (_: Exception) {
            return false
        }
        val params = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(Color.parseColor("#0A0F18"))
            .setSecondaryToolbarColor(Color.parseColor("#101826"))
            .build()
        val intent = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(params)
            .setShowTitle(true)
            .setUrlBarHidingEnabled(false)
            .build()
        /* অ্যাপের টাস্কের উপরেই খুলুক — ব্যাকে ফিরলে ইউজার সরাসরি অ্যাপে */
        intent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            intent.launchUrl(ctx, uri)
            true
        } catch (_: ActivityNotFoundException) {
            /* CT-সাপোর্ট করে এমন ব্রাউজার নেই — যে-ব্রাউজারই আছে সেটাতেই */
            try {
                val i = Intent(Intent.ACTION_VIEW, uri)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
                true
            } catch (_: Exception) {
                false   /* কোনো ব্রাউজার নেই — ডাকাঁরা AdGuard-WebView ফলব্যাক খুলবে */
            }
        } catch (_: Exception) {
            false
        }
    }
}
