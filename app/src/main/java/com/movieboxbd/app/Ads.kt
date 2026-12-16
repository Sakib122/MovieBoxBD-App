package com.movieboxbd.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper

/**
 * 💰 অ্যাড-গেট v5.3 — সব কন্ট্রোল অ্যাডমিন প্যানেল থেকে (RemoteAds)।
 *
 * ▶ ফ্লো (মালিকের নির্দেশ):
 *   ১. ▶ প্লে / ⏮⏭ এপিসোড-সুইচ — প্লে-সেক্টর: শেষ প্লে-গেটের কুলডাউন (ডিফল্ট ২ মিনিট)
 *      পার হলে গেট, ভেতরে থাকলে অ্যাড-ফ্রি।
 *      🆕 (v5.3) 🔞 নরমাল আর ১৮+ প্লে আলাদা ঘড়িতে গোনা হয় — নরমালের ফ্রি-উইন্ডো
 *      ১৮+ প্লেতে চলে না; ১৮+ নিজের গেট দেখে নিজের ২ মিনিট পায় (উল্টোটাও তাই)।
 *   ২. 🆕 (v5.3) ⬇ ডাউনলোড / ✈ টেলিগ্রাম / 🌐 ব্রাউজার — আলাদা সেক্টর, আলাদা নিয়ম:
 *      কুলডাউন নেইই — যতবারই ক্লিক, ততবারই গেট (প্লে-গেটের ২-মিনিট ফ্রি এখানে চলে না)।
 *      আর প্রতিবারই ফ্রেশ — পুরো ১০ সেকেন্ড এক নিঃশ্বাসে দেখতে হবে; মাঝপথে ব্যাক করলে
 *      ওই চেষ্টার সেকেন্ড জমা থাকে না, পরের ক্লিকে আবার শূন্য থেকে পুরো ১০। পুরোটা
 *      দেখানো হলেই ওই কাজটা সাথে সাথে হয়ে যায়।
 *   ৩. গেটে র‍্যান্ডম Direct Link ব্রাউজারে — সর্বশেষ দেখানোটা পরপর দুইবার আসে না;
 *      নরমাল মুভি → নরমাল পুল, ১৮+ মুভি → ১৮+ পুল (কখনো মেশে না)।
 *   ৪. 🛡 রিয়েল-কোয়ালিটি গেট (movieboxx-bot-এর মতো): সময় শুধু অ্যাড-পেজে থাকার
 *      সময়ই গোনা হয় (onPause ↔ onResume) — অ্যাপে ফিরে বসে থাকলে টাইমার এগোয় না।
 *      সময়ের আগে ফিরে এলে সতর্কবার্তা: "আরও X সেকেন্ড বাকি ছিল" → আবার অ্যাড দেখে
 *      ফিরতে হবে; পুরো সেকেন্ড পূর্ণ হলে ফিরেই কাজটা সাথে সাথে হয়।
 *      ▶ প্লে-গেটে (v5.2 নিয়ম) আংশিক দেখা সেকেন্ড জমা থাকে — বাকিটুকু দেখলেই প্লে;
 *      ⬇ ডাউনলোড-সেক্টরে (v5.3) জমা নেইই — প্রতিবার পুরো ১০।
 *   ৫. 🆕 (v5.3) 🔄 রিফ্রেশ — হোমের রিফ্রেশ চাপলেই প্লে-ফ্রি-উইন্ডো শূন্য (নরমাল +
 *      ১৮+ দুটোই): আবার পুরো ১০ সেকেন্ড গেট দেখে তবেই নতুন ২ মিনিটের ফ্রি।
 *   ৬. 🚫 ব্যানার সম্পূর্ণ বাদ (v5.0) — মৃত ইমপ্রেশন CPM নামাত; ইনকাম এখন শুধু রিয়েল গেট-ভিউতে।
 *   ৭. গেট চালু/বন্ধ, সেকেন্ড, কুলডাউন, লিংক পুল — সব প্যানেল থেকে রিমোটলি বদলায়।
 *   ৮. 🎬 পোস্টার-ক্লিক অ্যাড (v5.1) — প্যানেল থেকে চালু করলে প্রতি N-তম পোস্টার-ক্লিকে
 *      একটা লিংক; ডিফল্ট বন্ধ। গেটের কুলডাউন টাইমারের সাথে জড়ায় না — গেটের রিয়েল-ওয়াচ
 *      যাচাই আগের মতোই চলে, কেউ পোস্টার-অ্যাড দেখে গেট স্কিপ করতে পারে না।
 *   ৯. 🆕 (v6.1) 🛡 AdGuard — সব গেটের অ্যাড এখন অ্যাপের ভেতরেই চলে (AdGuardActivity):
 *      আগে ডিফল্ট ব্রাউজার খুলত + টং-সাউন্ডে ব্যাক করতে বলত (বিরক্তিকর) — এখন অ্যাপের
 *      ভেতরে Ad-বার (Ad ব্যাজ + লোগো + MovieBoxBD.xyz + "Close in Ns" + ✕) দেখিয়ে
 *      ওয়েবভিউতে অ্যাড চালানো হয়; সেকেন্ড শুধু অ্যাড-স্ক্রিন সামনে থাকার সময়েই এগোয়,
 *      শূন্যে নামলেই নিজে বন্ধ হয়ে কাজটা (প্লে/ডাউনলোড/পরের EP) সাথে সাথে হয়ে যায়।
 *      টং-সিগন্যাল (v5.7) আর দরকার নেই — কাউন্টডাউন চোখের সামনেই চলে।
 *      কুলডাউন, দুই সেক্টরের নিয়ম, আংশিক সেকেন্ড-জমা — সব আগের মতোই অক্ষত।
 * ১০. 🆕 (v6.2) ⏱ ঘড়ি অ্যাড-লোডের পরেই + 🌐 ব্রাউজার-সুইচ:
 *      • AdGuard-স্ক্রিনে কাউন্টডাউন অ্যাড-পেজ লোড শেষ হওয়ার পরই শুরু — লোডিং-সময় CPM-এ
 *        গোনা হয় না (মালিকের নির্দেশ); লিংক লোড হতে ব্যর্থ হলে পুলের অন্য লিংকে অটো-রোটেশন।
 *      • প্যানেলে নতুন সুইচ: অ্যাড অ্যাপের মিনি-ব্রাউজারে চালানো না ফোনের ডিফল্ট
 *        ব্রাউজারে সরাসরি — মালিক যেকোনো মুহূর্তে বদলাতে পারেন (open_mode)।
 */
object Ads {

    /* ── গেটের অ্যাকশন টাইপ ── */
    const val ACT_PLAY = 0
    const val ACT_DOWNLOAD = 1
    const val ACT_TELEGRAM = 2
    const val ACT_BROWSER = 3

    private const val PREF = "mbx_ad"
    private const val K_PEND = "gate_pending"
    private const val K_TYPE = "gate_type"
    private const val K_URL = "gate_url"
    private const val K_EXTRA = "gate_extra"
    private const val K_TITLE = "gate_title"
    private const val K_TS = "gate_ts"                    /* গেট শুরুর সময় */
    /* ⏱ প্লে-সেক্টরের কুলডাউন ঘড়ি — নরমাল আর ১৮+ আলাদা (v5.3):
       নরমাল মুভির গেট পার হলে শুধু নরমাল প্লে ফ্রি; ১৮+ নিজের ঘড়িতে নিজের ২ মিনিট */
    private const val K_LAST_GATE = "last_play_gate_ts"       /* ▶ প্লে কুলডাউন (নরমাল) */
    private const val K_LAST_GATE_AD = "last_adult_gate_ts"   /* ▶ প্লে কুলডাউন (১৮+) */

    /* 🛡 রিয়েল-কোয়ালিটি গেটের হিসাব:
       K_WATCH = অ্যাড-পেজে কাটানো মোট মিলিসেকেন্ড (অ্যাপে ফিরে বসা সময় গোনা হয় না)
       K_AWAY  = অ্যাপ শেষ কবে লুকালো (onPause) — 0 মানে এখন অ্যাপে ফিরে আছে */
    private const val K_WATCH = "gate_watch_ms"
    private const val K_AWAY = "gate_away_ts"
    private const val K_PCLICKS = "poster_click_count"   /* 🎬 v5.1: পোস্টার-ক্লিক কাউন্টার */
    /* 🛡 (v7.2) বাইপাস-ফিক্সের স্ট্যাম্প:
       K_ADVISIT    = শেষ কবে অ্যাড খোলা হলো — ৫ মিনিটের ভেতরে অ্যাপে ফিরলে সেটা
                      অ্যাড-ভিজিট-ফেরত গণ্য (ক্রেডিট মোছে না); তার পরে ফিরলে ক্রেডিট ফ্রেশ
       K_LASTADOPEN = শেষ অ্যাড-ওপেন কল — ডাবল-ট্যাপ গার্ডের ডিবাউন্স */
    private const val K_ADVISIT = "last_ad_visit_ts"
    private const val K_LASTADOPEN = "last_ad_open_ts"

    /* 🚀 (v7.2) Custom Tab / ব্রাউজারে অ্যাড এখন খোলা আছে — বাইরে-কাটা সময় এখন অ্যাড-ভিউ।
       openDirectLink সেট করে, onGateResume প্রসেস করে ভাঙে (AdGuard-WebView ফলব্যাকে অপ্রাসঙ্গিক) */
    @Volatile var ctAdUp: Boolean = false
        private set

    /** 🚀 (v7.2) CT-ভিজিটের হিসাব শেষ — ফ্ল্যাগ ভাঙো (PlayerActivity-র এপিসোড-গেটও ডাকে:
     *  ওর নিজের epWatchMs-হিসাব আলাদা; ফ্ল্যাগ জীবিত থাকলে পরের সাধারণ লুকানো-সময়ও
     *  ভুল করে অ্যাড-ভিউ গণ্য হতো) */
    fun markAdVisitResolved() {
        ctAdUp = false
    }

    /* 🔞 এখন যে মুভির পেজ খোলা সেটা ১৮+ কি না — DetailActivity সেট করে */
    var adultNow: Boolean = false

    /* 🆕 (v6.6) এপিসোড-গেটের অটো-সুইচ সিগন্যাল — AdGuard-ঘড়ি সত্যিই শূন্যে নামলে ডাকা হয়।
       আগে এপিসোড-সুইচ হতো PlayerActivity-র onPause/onResume-হিসাবে — অ্যাড-লোডিং-সময় আর
       স্ক্রিন-অফ-সময়ও "অ্যাড দেখা সময়" হিসেবে জমত (ফেক-ইমপ্রেশন), আর ঘড়ি শেষ হয়ে গেলেও
       ইউজার ফিরে না আসা পর্যন্ত পরের এপিসোড চালু হতো না। এখন ঘড়ি শূন্য হলেই সুইচ। */
    @Volatile var epGateDone: (() -> Unit)? = null
    private val mainUi = Handler(Looper.getMainLooper())

    /** AdGuard-কাউন্টডাউন শূন্যে নামলে ডাকে — জমানো কলব্যাক মেইন-থ্রেডে চালায় */
    fun notifyAdWatchComplete() {
        val cb = epGateDone
        epGateDone = null
        if (cb != null) mainUi.post { try { cb() } catch (_: Exception) {} }
    }

    /* ══════════ 🛡 লাইফসাইকেল-হুক — অ্যাক্টিভিটি দুটোই ডাকবে ══════════ */

    /** অ্যাপ লুকালো (onPause) — 🛡 (v6.6) WebView-মিনিব্রাউজারে অ্যাঙ্কর নেই (ঘড়ি শুধু
     *  AdGuard-স্ক্রিনের নিজের জোড়া থেকে জমে)। 🚀 (v7.2) তবে Custom Tab/ব্রাউজারে অ্যাড
     *  খোলা থাকলে বাইরে-কাটা সময়টাই অ্যাড-ভিউ — অ্যাঙ্কর বাধ্যতামূলক। */
    fun onGatePause(ctx: Context) {
        try {
            if (!RemoteAds.opensInBrowser() && !ctAdUp) return
            val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            if (p.getBoolean(K_PEND, false) && p.getLong(K_AWAY, 0L) == 0L) {
                p.edit().putLong(K_AWAY, System.currentTimeMillis()).apply()
            }
        } catch (_: Exception) {
        }
    }

    /** গেটের রেজাল্ট — অ্যাপে ফিরে এসে (onResume) যাচাই */
    sealed class GateResume {
        object None : GateResume()                            /* কোনো চলমান গেট নেই */
        object Done : GateResume()                            /* অ্যাড পুরো দেখা হয়েছে — কাজটা এখনই করো */
        data class Early(val remaining: Int) : GateResume()   /* আগে ফিরে এসেছে — আরও remaining সেকেন্ড বাকি */
    }

    /** ফিরে-এসে গেট-যাচাই: অ্যাড-পেজে কাটানো সময় জমা করে প্রয়োজনের সাথে মেলায় */
    fun onGateResume(ctx: Context): GateResume {
        /* 💓 (v5.7) অ্যাপে ফিরে এসেছি — বাকি-সেকেন্ড টং-সিগন্যাল আর দরকার নেই
           (ঘড়ি এখন থেমে আছে); আবার অ্যাড খুললে requestAction/reopenGateLink নতুন করে শিডিউল করবে */
        GateSignal.cancel(ctx)
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (!p.getBoolean(K_PEND, false)) return GateResume.None
        val now = System.currentTimeMillis()
        val ts = p.getLong(K_TS, 0L)
        /* 🧹 ৩০ মিনিটের পুরনো গেট আর কার্যকর নয় — নাহলে অ্যাপ খুললেই দিন আগে
           ক্লিক করা মুভি হঠাৎ প্লে/ডাউনলোড হয়ে যেত */
        if (ts > 0 && now - ts > 30 * 60_000L) {
            clearPending(ctx)
            /* 🧹 (v5.2) পুরনো গেটের আংশিক সেকেন্ডও বাতিল — এত পরে ফিরে এলে পরেরবার ফ্রেশ শুরু */
            try {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                    .putLong(K_WATCH, 0L).putLong(K_AWAY, 0L).apply()
            } catch (_: Exception) {
            }
            return GateResume.None
        }
        /* ফিরে এসেছি — লুকানো-সময়টা এখনই অ্যাড-ভিউতে জমা করো
           🛡 (v6.6) WebView-মিনিব্রাউজারে বাইরে-কাটা সময় ক্রেডিট হয় না — ঘড়ি শুধু
           AdGuard-স্ক্রিনের নিজের জোড়া থেকেই জমে।
           🚀 (v7.2) তবে Custom Tab/ব্রাউজার-ভিজিটের সময় অ্যাড-ভিউ গণ্য — ক্যাপের ভেতরে
           (সর্বোচ্চ ২ মিনিট); অ্যাপ বন্ধ রেখে অনেক পরে ফিরে এলে = শূন্য ক্রেডিট। */
        val away = p.getLong(K_AWAY, 0L)
        var watch = p.getLong(K_WATCH, 0L)
        if (away > 0 && (RemoteAds.opensInBrowser() || ctAdUp)) {
            val cap = maxOf(120_000L, RemoteAds.watchSeconds() * 3000L)
            val delta = now - away
            if (delta in 1..cap) watch += delta
        }
        ctAdUp = false   /* ভিজিট প্রসেস হলো — ফ্ল্যাগ ভাঙো; পরের সাধারণ লুকানো-সময় আর ক্রেডিট পাবে না */
        val need = RemoteAds.watchSeconds() * 1000L
        /* 🆕 (v5.3) ⬇ ডাউনলোড-সেক্টর = প্রতিবার ফ্রেশ: শুধু এই চেষ্টার অ্যাড-টাইমই গোনা
           হয়, আগের চেষ্টার জমা যোগ হয় না; আবার বাকি থাকলে জমাও শূন্য — পরের ক্লিকে
           আবার পুরো ১০ সেকেন্ড দেখতেই হবে (মালিকের নির্দেশ)। */
        if (p.getInt(K_TYPE, ACT_PLAY) != ACT_PLAY) {
            val ok = watch >= need
            val left = ((need - watch + 999) / 1000L).toInt().coerceAtLeast(1)
            p.edit().putLong(K_WATCH, 0L).putLong(K_AWAY, 0L).apply()
            return if (ok) GateResume.Done else GateResume.Early(left)
        }
        p.edit().putLong(K_WATCH, watch).putLong(K_AWAY, 0L).apply()
        if (watch >= need) {
            /* 🆕 (v6.6) গেট পূর্ণ = ২-মিনিট ফ্রি-উইন্ডো এখন থেকে গোনা হবে — আগে ঘড়ি গেট-শুরুতেই
               বসে যেত, ফলে অ্যাড পুরো না দেখার আগেই ফ্রি-উইন্ডো চলে যেত */
            stampCooldown(ctx)
            return GateResume.Done
        }
        return GateResume.Early(((need - watch + 999) / 1000L).toInt())
    }

    /* ⏱ কুলডাউন-ঘড়ি এখনই বসাও (চলমান মুভি নরমাল/১৮+ সেই ঘড়িতে) */
    private fun stampCooldown(ctx: Context) {
        try {
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putLong(lastGateKey(), System.currentTimeMillis()).apply()
        } catch (_: Exception) {
        }
    }

    /** 🆕 (v7.0 মালিকের নিয়ম) অ্যাপ নতুন করে খোলা = অ্যাড-গণনা নতুন করে।
     *  🛡 (v7.3 মালিকের "ঠান্ডা-মাথায়" চূড়ান্ত নিয়ম — রিফ্রেশের মতন):
     *  ① প্রসেস-স্টার্ট হোক বা সব-অ্যাক্টিভিটি বন্ধ (রিসেন্ট-থেকে-কিল / ব্যাক-আউট) —
     *     যতবারই হোক, জমা-ক্রেডিট + পেন্ডিং-গেট + ফ্রি-উইন্ডো সব শূন্য → ফিরে এসে
     *     প্রথম ক্লিকেই পুরো অ্যাড (MBXApp.onCreate + onActivityDestroyed দুই জায়গা থেকেই ডাকা)।
     *  ② মিনিমাইজ করে রেখে ফিরলে (অ্যাক্টিভিটি জীবিত) = ফ্রি-উইন্ডো চলতেই থাকে — ওটা দেওয়া যায়। */
    fun onAppColdStart(ctx: Context) {
        try {
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putLong(K_LAST_GATE, 0L).putLong(K_LAST_GATE_AD, 0L)
                .putLong(K_WATCH, 0L).putLong(K_AWAY, 0L)
                .putBoolean(K_PEND, false).putLong(K_ADVISIT, 0L)
                .apply()
            ctAdUp = false
        } catch (_: Exception) {
        }
    }

    /* ══════════ গেট চালু / কুলডাউন ══════════ */

    /* ⏱ প্লে-গেটের কুলডাউন-কী — এখন যে মুভির কাজ চলছে সেটা নরমাল না ১৮+ সেই ঘড়ি (v5.3) */
    private fun lastGateKey() = if (adultNow) K_LAST_GATE_AD else K_LAST_GATE

    /** ▶ শুধু প্লে-সেক্টরের ফ্রি-চেক — শেষ প্লে-গেটের কুলডাউনের ভেতরে হলে ফ্রি
     *  (প্যানেল থেকে গেট বন্ধ থাকলেও ফ্রি)। ⬇ ডাউনলোড / 🌐 ব্রাউজার / ✈ টেলিগ্রাম এই
     *  ঘড়িতে জড়ায় না — ওদের নিয়ম আলাদা: প্রতিবার ক্লিকেই গেট (v5.3)। */
    private fun playGateFree(ctx: Context): Boolean {
        if (!RemoteAds.gateOn()) return true   /* ☁️ প্যানেল থেকে গেট বন্ধ */
        val last = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getLong(lastGateKey(), 0L)
        return System.currentTimeMillis() - last < RemoteAds.cooldownSeconds() * 1000L
    }

    /** গেট বাতিল/ফেইল হলে কুলডাউন-ফাঁক বন্ধ — পরের ক্লিকে আবার গেট (বাইপাস-প্লাগ:
     *  আগে বাতিল করে সাথে সাথে আবার চাপলে অ্যাড-ছাড়া চলে যেত — ওই ফাঁকই এখন বন্ধ) */
    fun resetPlayGate(ctx: Context) {
        try {
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putLong(K_LAST_GATE, 0L).putLong(K_LAST_GATE_AD, 0L).apply()
        } catch (_: Exception) {
        }
    }

    /** 🆕 (v5.3) 🔄 রিফ্রেশ — নরমাল + ১৮+ দুই প্লে-ফ্রি-উইন্ডোই শূন্য। হোমের রিফ্রেশ
     *  বাটন চাপলেই ডাকা হয়: রিফ্রেশের পরের প্লে আবার পুরো ১০-সেকেন্ড গেট দেখে তবেই
     *  নতুন ২ মিনিটের ফ্রি পাবে। (ডাউনলোড-সেক্টরে ফ্রি-উইন্ডো নেইই — ওখানে লাগে না) */
    fun resetPlayerWindows(ctx: Context) {
        try {
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putLong(K_LAST_GATE, 0L).putLong(K_LAST_GATE_AD, 0L).apply()
        } catch (_: Exception) {
        }
    }

    /** 🆕 (v5.3) চলমান পেন্ডিং গেটটা ডাউনলোড-সেক্টরের (⬇/🌐/✈) কি না — সতর্কবার্তার
     *  লেখা সেক্টর-বুঝে দেখানোর জন্য (DetailActivity) */
    fun pendingIsDownloadSector(ctx: Context): Boolean {
        return try {
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(K_TYPE, ACT_PLAY) != ACT_PLAY
        } catch (_: Exception) {
            false
        }
    }

    /** 🛡 গেটের লিংক খোলা — 🚀 (v7.3) Ad-বার + রিয়েল-ক্রোম, একসাথে:
     *  • open_mode = "inapp"  → AdGuard-স্ক্রিন খোলে (Ad-ব্যাজ + MovieBoxBD লোগো + "Close in Ns"
     *    + ✕ — মালিকের চাওয়া Ad-বার), ঘড়ি ক্লিকেই চলে, ~৩০০ms পরেই Chrome Custom Tab উপরে
     *    উঠে আসল অ্যাড দেখায় (মালিকের টেস্ট-প্রমাণ: আসল ব্রাউজারেই প্রতিবার অ্যাড আসে,
     *    WebView-মিনিব্রাউজারে কালো-পেজ)। টাইম-শেষ = স্ক্রিন অটো-বন্ধ + গেট পাস → ইউজার
     *    ব্যাক দিলেই ভিডিও। আগে ফিরে এলে বাকি-সময় + "আবার খুলুন" (টাটকা লিঙ্কে টাটকা
     *    ইমপ্রেশন)। ফোনে ব্রাউজার না থাকলে AdGuard-এর WebView-ফলব্যাক (v7.1 ইঞ্জিন)।
     *  • open_mode = "browser" → ফোনের ডিফল্ট ব্রাউজারে সরাসরি (আগের মতোই, ফিরে-এসে
     *    onGateResume যাচাই)। */
    fun openDirectLink(ctx: Context, adult: Boolean = false): Boolean {
        val url = RemoteAds.directLinkNow(adult)
        if (url.isBlank()) return false
        return try {
            val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            /* 🚫 ডাবল-ট্যাপ গার্ড — আধা-সেকেন্ডের ভেতরের দ্বিতীয় কল জেনুইন নয় */
            if (now - p.getLong(K_LASTADOPEN, 0L) < 800L) return false
            /* 🛡 সদ্য-অ্যাড-ভিজিট স্ট্যাম্প — অ্যাড-ভিজিট-ফেরত ক্রেডিট যেন ভুল করে মুছে না যায় */
            p.edit().putLong(K_LASTADOPEN, now).putLong(K_ADVISIT, now).apply()
            /* 🛡 জীবিত AdGuard-স্ক্রিন থাকলে সেখানেই নতুন লিঙ্ক — দ্বিতীয় স্ক্রিন নয় */
            if (AdGuardActivity.live != null) {
                val live = AdGuardActivity.live!!
                if (live.isCounting) return false
                live.swapLink(url)
                return true
            }
            if (RemoteAds.opensInBrowser()) {
                /* 🌐 মালিকের সুইচ "ব্রাউজারে অ্যাড" — ডিফল্ট-ব্রাউজার-যুগ ফিরে এলো */
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                if (ctx !is Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
                ctAdUp = true
                /* 🔊 (v7.7 মালিকের Default-মোড নির্দেশ) ব্রাউজারে অ্যাড = অ্যাপের চোখে
                   ঘড়ি নেই — watchSeconds পরে 🔊 টং-সাউন্ড + 💓 ভাইব্রেট: "সময় শেষ,
                   এখন ব্যাক"। অ্যাপে ফিরলেই onGateResume/GateSignal.cancel বাতিল করে;
                   সামন্য গ্রেস (৪০০ms) — নেটওয়ার্ক-ল্যাগে টং আগে বাজার বিভ্রান্তি বন্ধ। */
                GateSignal.schedule(ctx, RemoteAds.watchSeconds() * 1000L + 400L)
            } else {
                /* 🚀 (v7.7) ইন-অ্যাপ মোড = AdGuard-স্ক্রিনের v7.6 WebView-ইঞ্জিন — Chrome
                   Custom Tab ("ct") সম্পূর্ণ বাদ: অ্যাড এখন সবসময় অ্যাপের ভেতরেই,
                   ডার্ক-ব্যাকগ্রাউন্ড + ব্র্যান্ডেড লোড-স্ট্যাটাস + অসীম রোটেশন।
                   (আগে ct=true দিয়ে Chrome খুলত — ZIP-বিল্ড "সরাসরি ক্রোমে যাচ্ছে"
                   বাগের মূল কারণ ছিল এই রাউটটাই) */
                val i = Intent(ctx, AdGuardActivity::class.java)
                    .putExtra("url", url)
                    .putExtra("adult", adult)
                if (ctx !is Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /* ── 🛡 AdGuard-স্ক্রিনের লাইফসাইকেল (v6.1) — রিয়েল-কোয়ালিটি গেট অক্ষত:
       সময় শুধু অ্যাড-স্ক্রিন সামনে থাকার সময়ই গোনা হয়; ইউজার অ্যাপ লুকিয়ে বসলে
       ঘড়ি থেমে থাকে — লুকানো সময় কোনোদিন জমা হয় না (ব্রাউজার-যুগের নিয়মই)। */

    /** অ্যাড-স্ক্রিন সামনে এলে — ঘড়ির কাঁটা আবার চালু (away-অ্যাঙ্কর বসাও) */
    fun adScreenResume(ctx: Context) {
        try {
            val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            if (p.getBoolean(K_PEND, false) && p.getLong(K_AWAY, 0L) == 0L)
                p.edit().putLong(K_AWAY, System.currentTimeMillis()).apply()
        } catch (_: Exception) {
        }
    }

    /** অ্যাড-স্ক্রিন লুকালে (অ্যাপ ব্যাকগ্রাউন্ডে গেল/বন্ধ হলো) — এখন পর্যন্ত কাটা সময় জমা */
    fun adScreenPause(ctx: Context) {
        try {
            val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            val away = p.getLong(K_AWAY, 0L)
            if (p.getBoolean(K_PEND, false) && away > 0)
                p.edit()
                    .putLong(K_WATCH, p.getLong(K_WATCH, 0L) + System.currentTimeMillis() - away)
                    .putLong(K_AWAY, 0L).apply()
        } catch (_: Exception) {
        }
    }

    /** কাউন্টডাউন শূন্যে নামলে — গেট পূর্ণ হিসেবে লিখে দাও; ফিরে এসে onGateResume()
     *  সাথে সাথে Done দেবে → প্লে/ডাউনলোড/পরের এপিসোড অটো-চালু */
    fun adScreenComplete(ctx: Context) {
        try {
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putLong(K_WATCH, RemoteAds.watchSeconds() * 1000L).putLong(K_AWAY, 0L).apply()
        } catch (_: Exception) {
        }
    }

    /* 🚀 (v7.3) CT-মোডে আংশিক-জমা — গেট পাস/বাতিল না হয়ে AdGuard-স্ক্রিন মরে গেলে (X/ব্যাক/
       সিস্টেম) যতটা অ্যাড দেখা হলো ততটাই K_WATCH-এ লিখে দাও: পরে ফিরে পপআপ "আরও X সেকেন্ড"
       ঠিক দেখাবে, প্লে-গেটে জমা-কন্টিনিউ (v5.2 নিয়ম)। */
    fun adScreenCreditPartial(ctx: Context, creditedMs: Long) {
        try {
            val need = RemoteAds.watchSeconds() * 1000L
            val v = creditedMs.coerceIn(0L, need)
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putLong(K_WATCH, v).putLong(K_AWAY, 0L).apply()
        } catch (_: Exception) {
        }
    }

    /* 🆕 (v6.5 মালিকের বাইপাস-বন্ধ নির্দেশ) গেট রুল-ব্রেক — ✕/ব্যাক দিয়ে ঘড়ি শেষের
       আগে বেরিয়ে গেলে জমা-সেকেন্ড শূন্য: পরের চেষ্টায় পুরো N সেকেন্ড নতুন করে দেখতেই
       হবে (আগে ৫ সেকেন্ড দেখে বাতিল করে "আবার খুলুন" চাপলে বাকি ৫-এই চলত — ওই ফাঁক
       এখন বন্ধ; রুল ব্রেক করার কোনো লাভ নেই) */
    fun adScreenAborted(ctx: Context) {
        try {
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putLong(K_WATCH, 0L).putLong(K_AWAY, 0L).apply()
        } catch (_: Exception) {
        }
    }

    /* ══════════ 🎬 পোস্টার-ক্লিক অ্যাড (v5.1) ══════════
       প্যানেল থেকে চালু করা থাকলে প্রতি N-তম পোস্টার-ক্লিকে একটা Direct Link খুলবে
       (নরমাল মুভি → নরমাল পুল, ১৮+ → ১৮+ পুল)। ডিফল্ট বন্ধ — বন্ধ থাকলে পোস্টার-ক্লিক
       সম্পূর্ণ অ্যাড-ফ্রি। চলমান গেট থাকলে পোস্টার-অ্যাড নয় — দুটো অ্যাড একসাথে জামা হবে না।
       গেটের কুলডাউন টাইমারের সাথে জড়ায় না — তাই পোস্টার-অ্যাড দেখে গেট স্কিপ করার পথ নেই। */

    /** true মানে পোস্টার-অ্যাড খুলেছে; false মানে কিছু খোলেনি (বন্ধ/কাউন্টার মেলেনি/গেট চলছে) */
    fun maybePosterAd(ctx: Context, adult: Boolean): Boolean {
        if (!RemoteAds.posterAdOn()) return false
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        /* চলমান গেট থাকলে পোস্টার-অ্যাড নয় — একসাথে দুটো অ্যাড ইউজার বিরক্ত করবে */
        if (p.getBoolean(K_PEND, false)) return false
        val n = RemoteAds.posterEveryN().coerceAtLeast(2)
        val clicks = p.getInt(K_PCLICKS, 0) + 1
        p.edit().putInt(K_PCLICKS, clicks).apply()
        if (clicks % n != 0) return false
        val opened = openDirectLink(ctx, adult)
        if (opened) Stats.posterAd(ctx)
        return opened
    }

    /* ── ⏮⏭ এপিসোড-সুইচের গেট (PlayerActivity) ──
       ইউজার যেন এপিসোড স্কিপ করে অ্যাড এড়াতে না পারে — ▶ প্লে-গেটের হুবহু নিয়ম:
       কুলডাউনের ভেতরে সুইচ = অ্যাড নেই; পার হলে রিয়েল ১০-সেকেন্ডের গেট + র‍্যান্ডম লিংক। */

    /** true মানে গেট দেখাতে হবে (কুলডাউন পার); false মানে অ্যাড ছাড়াই সুইচ করো */
    fun episodeGateNeeded(activity: Activity): Boolean {
        if (playGateFree(activity)) return false
        /* ⏱ এই মিনিটের অ্যাড গোনা হলো — নিজের (নরমাল/১৮+) ঘড়িতেই; পরের গেট এর কুলডাউন পরে */
        activity.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putLong(lastGateKey(), System.currentTimeMillis()).apply()
        return true
    }

    /** গেট দেখানোর সময় র‍্যান্ডম ডিরেক্ট-লিংক — 🆕 (v6.1) ব্রাউজারে নয়, অ্যাপের
     *  ভেতরের AdGuard-স্ক্রিনে; কাউন্টডাউন শেষ হলে ফিরে এসেই এপিসোড সুইচ */
    fun openEpisodeGateAd(activity: Activity) {
        openDirectLink(activity, adultNow)
    }

    /** 🛡 গেট চলাকালীন আবার অ্যাড দেখতে চাইলে — নতুন র‍্যান্ডম লিংক
     *  ▶ প্লে-গেট: আগের অ্যাড-ভিউ-প্রগ্রেস থাকে, নতুন করে শূন্য হয় না (v5.2)।
     *  ⬇ ডাউনলোড-সেক্টর: প্রতিবার ফ্রেশ — জমা শূন্য করে আবার পুরো ১০ সেকেন্ড (v5.3)। */
    fun reopenGateLink(activity: Activity) {
        try {
            val p = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            if (p.getInt(K_TYPE, ACT_PLAY) != ACT_PLAY)
                p.edit().putLong(K_WATCH, 0L).putLong(K_AWAY, 0L).apply()
        } catch (_: Exception) {
        }
        openDirectLink(activity, adultNow)
    }

    /** ▶ প্লে / ⬇ ডাউনলোড / ✈ টেলিগ্রাম / 🌐 ব্রাউজার — কাজের আগে অ্যাড-গেট।
     *  কাজ ফ্রি হলে true; নাহলে গেট শুরু + র‍্যান্ডম ডিরেক্ট-লিংক খোলে ও false দেয় —
     *  ফিরে এসে onGateResume() দেখে কাজটা করতে হবে।
     *  🆕 (v5.3) দুই সেক্টর, দুই নিয়ম:
     *  ▶ প্লে-সেক্টর (আগের মতোই): শেষ প্লে-গেটের কুলডাউনের ভেতরে হলে অ্যাড-ফ্রি; নরমাল
     *    আর ১৮+ আলাদা ঘড়িতে গোনা হয়। আংশিক দেখা সেকেন্ড জমা থাকে — বাকিটুকু দেখলেই প্লে।
     *  ⬇ ডাউনলোড-সেক্টর (ডাউনলোড • ব্রাউজার • টেলিগ্রাম): কুলডাউন নেইই — যতবারই ক্লিক,
     *    ততবারই গেট; প্লে-গেটের ২-মিনিট ফ্রি এখানে চলে না। আর প্রতিবারই ফ্রেশ — পুরো ১০
     *    সেকেন্ড এক নিঃশ্বাসে দেখতে হবে, আগের চেষ্টার সেকেন্ড কখনো জমা থাকে না (মালিকের নির্দেশ)।
     *  চলমান গেটের সেকেন্ডের মধ্যে দ্বিতীয় লিংক-ওপেন নয় (স্প্যাম-প্রোটেকশন)। */
    fun requestAction(activity: Activity, type: Int, url: String, title: String, extra: String = ""): Boolean {
        val dlSector = type != ACT_PLAY
        /* ⬇ ডাউনলোড-সেক্টরে কুলডাউন-চেকই নেই — প্রতিবার ক্লিকে গেট; ▶ প্লে: আগের মতো */
        if (!dlSector && playGateFree(activity)) return true
        val p = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val pendHad = p.getBoolean(K_PEND, false)
        /* 🛡 (v6.6) চলমান অ্যাড-স্ক্রিন জীবিত থাকলে আর কিছু খোলা হয় না — এক গেট = একটাই স্ক্রিন।
           স্ক্রিন মরে গিয়ে থাকলে (প্রসেস-মৃত্যু) নিচের হিল-লজিকই নতুন লিঙ্ক খুলে দেবে। */
        if (pendHad && AdGuardActivity.live != null) return false
        /* 💡 চলমান গেটের ভেতরে আরেকটা ক্লিক এলে নতুন লিংক খোলা হয় না —
           এক গেট = একটাই ওপেন (ইমপ্রেশন ফুলে যাওয়া বন্ধ) */
        val gateRunning = pendHad &&
            System.currentTimeMillis() - p.getLong(K_TS, 0L) < (RemoteAds.watchSeconds() + 3) * 1000L
        /* ▶ প্লে (v5.2): আংশিক জমা থাকলে সেটুকুই ধরে রাখা — বাকিটুকু দেখলেই প্লে।
           ⬇ ডাউনলোড-সেক্টর (v5.3): জমা রাখাই নেই — প্রতিবার ফ্রেশ পুরো ১০। */
        val needMs = RemoteAds.watchSeconds() * 1000L
        val watchSoFar = p.getLong(K_WATCH, 0L)
        val keepProgress = !dlSector && watchSoFar in 1L until needMs
        val now = System.currentTimeMillis()
        val ed = p.edit()
        /* ⏱ কুলডাউন-ঘড়ি শুধু ▶ প্লে-গেটেই বসে (নরমাল/১৮+ নিজের ঘড়িতে) — ডাউনলোড-গেট
           প্লেয়ারের ফ্রি-উইন্ডো ধরে না, প্লেয়ারের ফ্রি-উইন্ডও ডাউনলোড ধরে না */
        if (!dlSector) ed.putLong(lastGateKey(), now)
        ed.putLong(K_TS, now)
            .putBoolean(K_PEND, true)
            .putInt(K_TYPE, type)
            .putString(K_URL, url)
            .putString(K_EXTRA, extra)
            .putString(K_TITLE, title)
        if (!gateRunning && !keepProgress) ed.putLong(K_WATCH, 0L).putLong(K_AWAY, 0L)
        ed.apply()
        /* 🛡 (v6.6) খোলা-শর্ত: নতুন গেট, অথবা পেন্ডিং গেটের স্ক্রিন মরে গেছে (হিল) —
           দুই ক্ষেত্রেই একটাই লিঙ্ক খুলবে; জীবিত স্ক্রিন থাকলে আগেই উপরে return হয়ে গেছে */
        if (!gateRunning || AdGuardActivity.live == null) {
            /* খুলতে না পারলে গেট বাতিল — ইউজার আটকে থাকবে না */
            if (!openDirectLink(activity, adultNow)) {
                clearPending(activity)
                if (!dlSector) resetPlayGate(activity)   /* ▶ প্লে-গেটের ফাঁকই শুধু বন্ধ */
                return true
            }
            /* 🛡 (v6.1) অ্যাড এখন অ্যাপের ভেতরের AdGuard-স্ক্রিনে — কাউন্টডাউন চোখের
               সামনেই চলে, শূন্যে নামলেই নিজে বন্ধ হয়ে কাজ হয়ে যায়; টং-সিগন্যাল বাদ */
        }
        return false
    }

    /** 🆕 (v5.2) গেটে এখন আর কত সেকেন্ড বাকি — টোস্ট/ওভারলেতে দেখানোর জন্য
     *  (▶ প্লে-গেটে আগে কিছু দেখা জমা থাকলে ১০ না, বাকিটাই দেখাবে;
     *  ⬇ ডাউনলোড-সেক্টরে প্রতিবার ফ্রেশ — তাই সবসময় পুরোটাই দেখাবে) */
    fun gateRemainingSec(ctx: Context): Int {
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val needMs = RemoteAds.watchSeconds() * 1000L
        val watch = p.getLong(K_WATCH, 0L)
        val away = p.getLong(K_AWAY, 0L)
        val eff = if (away > 0) watch + (System.currentTimeMillis() - away) else watch
        return ((needMs - eff + 999) / 1000L).toInt().coerceAtLeast(1)
    }

    /* ══════════ পেন্ডিং অ্যাকশন ══════════ */

    /** গেট শেষ — যে কাজটার অপেক্ষায় ছিল সেটা */
    data class PendingAction(val type: Int, val url: String, val title: String, val extra: String)

    fun consume(activity: Activity): PendingAction? {
        val p = activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val type = p.getInt(K_TYPE, ACT_PLAY)
        val url = p.getString(K_URL, null) ?: return null
        val title = p.getString(K_TITLE, "MovieBoxBD") ?: "MovieBoxBD"
        val extra = p.getString(K_EXTRA, "") ?: ""
        clearPending(activity)
        /* 🆕 (v5.2) গেট পূর্ণ + কাজ বুঝে গেছে — জমা সেকেন্ডও শূন্য; পরের গেট ফ্রেশ শুরু হবে */
        try {
            activity.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putLong(K_WATCH, 0L).putLong(K_AWAY, 0L).apply()
        } catch (_: Exception) {
        }
        return PendingAction(type, url, title, extra)
    }

    /** ইউজার বাতিল করলে — পেন্ডিং মোছে; ▶ প্লে-গেট হলে কুলডাউন-ফাঁকও বন্ধ (পরের ক্লিকে
     *  আবার গেট)। ⬇ ডাউনলোড-সেক্টরে কুলডাউন জড়িতই না — প্লেয়ারের জেতা ফ্রি-উইন্ডো
     *  অক্ষত থাকবে (v5.3)। */
    fun cancelGate(activity: Activity) {
        val wasPlay = try {
            activity.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getInt(K_TYPE, ACT_PLAY) == ACT_PLAY
        } catch (_: Exception) {
            true
        }
        clearPending(activity)
        if (wasPlay) resetPlayGate(activity)
    }

    private fun clearPending(ctx: Context) {
        GateSignal.cancel(ctx)   /* 💓 (v5.7) গেট মুছলে বাকি-সেকেন্ড টং-সিগন্যালও বাতিল */
        try {
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean(K_PEND, false).remove(K_URL).remove(K_EXTRA).apply()
        } catch (_: Exception) {
        }
    }
}
