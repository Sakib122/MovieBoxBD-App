package com.movieboxbd.app

import android.media.audiofx.LoudnessEnhancer
import androidx.media3.exoplayer.ExoPlayer

/**
 * 🔊 ভিডিও-সাউন্ড বুস্টার (v8.0 — ডাইনামিক) — LoudnessEnhancer দিয়ে অ্যাপের ভেতরের
 * প্লেয়ারের অডিও-সেশনে গেইন বসায় (কম-ভলিউম ফোনেও মুভির শব্দ স্পষ্ট)।
 *
 * v7.9-তে গেইন ফিক্সড +6 dB ছিল; v8.0 (মালিকের নির্দেশ) থেকে:
 *  — 🎚 ফুলস্ক্রিন প্লেয়ারের "⚡ Booster" বাটনে স্লাইডার — ইউজার 0 → ম্যাক্স dB
 *    যা খুশি বাড়াতে/কমাতে পারে (সেটিং মনে রাখা হয়)
 *  — ☁️ ম্যাক্স সীমাটা অ্যাডমিন-প্যানেলের ads-config-এর "booster_max" ফিল্ড কন্ট্রোল করে
 *    (RemoteAds.boosterMax(); প্যানেলে ফিল্ড না থাকলে Config.BOOSTER_MAX_DB ডিফল্ট)
 *  — হেডফোন/স্পিকার/ব্লুটুথ-সহ সব আউটপুটেই কাজ করে; হ্যান্ডঅফ (ফুলস্ক্রিন ↔ মিনি)
 *    হলেও বুস্ট থেকে যায় (একই অডিও-সেশন), বাটনে বদলালে চলমান প্লেব্যাকেই বসে
 *
 * সেফটি: ইফেক্ট-ইঞ্জিন না থাকা কিছু ডিভাইসে LoudnessEnhancer এক্সেপশন ছোঁড়তে পারে —
 * তাই পুরো জিনিসটা try/catch-এ; বুস্ট না বসলে আগের মতোই সাধারণ ভলিউমে চলে, ক্র্যাশ নেই।
 */
object VolumeBoost {

    /* ডিফল্ট বুস্ট (এক্সট্রা-সেটিং না দিলেও কম-সাউন্ড ফোনে শব্দ স্পষ্ট থাকে)।
       ইউজার বুস্টার-বাটন থেকে বদলালে চলতি ভ্যালু এখানেই বসে। */
    const val DEFAULT_DB = 6f

    /* LoudnessEnhancer-এর একক মিলিবেল (১ dB = ১০০ মি.বেল)। ২০ dB-এর ওপরে গেলে
       খসখস শব্দ (ক্লিপিং) প্রায় নিশ্চিত — তাই স্লাইডার-ম্যাক্সও প্যানেলে ২০-তে ক্যাপড। */
    const val ABSOLUTE_MAX_DB = 20f

    /* 🎚 চলতি গেইন (dB) — Booster-ডায়ালগ এটাই বদলায়; attach নতুন প্লেয়ারেও এটাই বসায় */
    @Volatile var currentDb = DEFAULT_DB
        private set

    private var fx: LoudnessEnhancer? = null
    private var attachedSid = -1

    /**
     * বুস্ট-লেভেল বদলাও (dB) — চলমান প্লেব্যাকে সাথে সাথে বসে; পরে বানানো প্লেয়ারেও
     * attach() এই মানটাই দেবে। রেঞ্জ: 0 (বন্ধ) → প্যানেল-ম্যাক্স (সর্বোচ্চ ২০)।
     */
    fun setGain(db: Float) {
        val max = try {
            RemoteAds.boosterMax().coerceIn(0, 20).toFloat()
        } catch (_: Exception) {
            ABSOLUTE_MAX_DB
        }
        currentDb = db.coerceIn(0f, max)
        try {
            fx?.setTargetGain((currentDb * 100).toInt())
        } catch (_: Exception) {
        }
    }

    /**
     * প্লেয়ারে বুস্ট বসাও — বারবার ডাকা নিরাপদ (একই সেশনে একবারই লাগে)।
     * প্লে-শুরুর আগে সেশন-আইডি অসেট (0) থাকতে পারে — তখন no-op;
     * STATE_READY-তে আবার ডাকলে লেগে যাবে।
     */
    fun attach(player: ExoPlayer?) {
        if (player == null) return
        try {
            val sid = player.audioSessionId
            if (sid <= 0 || (sid == attachedSid && fx != null)) return
            detach()
            val e = LoudnessEnhancer(sid)
            e.setTargetGain((currentDb * 100).toInt())
            e.enabled = true
            fx = e
            attachedSid = sid
        } catch (_: Exception) {
            /* এই ডিভাইসে ইফেক্ট-ইঞ্জিন নেই — বুস্ট ছাড়াই আগের মতো চলবে */
            fx = null
            attachedSid = -1
        }
    }

    /** প্লেয়ার রিলিজের ঠিক আগে ডাকো — ইফেক্ট-অবজেক্ট লিক বন্ধ করতে। */
    fun detach() {
        try {
            fx?.enabled = false
            fx?.release()
        } catch (_: Exception) {}
        fx = null
        attachedSid = -1
    }
}
