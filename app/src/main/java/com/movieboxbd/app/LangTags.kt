package com.movieboxbd.app

/**
 * 🏷️ v6.0 — মুভির "ডিসপ্লে-নাম" বানানো (MovieBox-এর মতো):
 *
 *   "Maartru Bhumi 2026 Hindi Full Movie HD" + লেবেল [Hindi Dubbed]
 *       → "Maartru Bhumi (Hindi)"
 *
 *  • সাল বাদ (মালিকের নির্দেশ: সাল দেখানোর দরকার নাই)
 *  • ভাষা অটোমেটিক ডিটেক্ট — লেবেল থেকে: হিন্দি হইলে (Hindi),
 *    বাংলা হইলে (Bangla), ডাব হইলে (Hindi Dubbed / Bangla Dub)…
 *  • সার্চ-বারের অটো-স্লাইড + সার্চ-রেজাল্ট দুই জায়গাতেই এই ফরম্যাট
 */
object LangTags {

    /* ── লেবেল → ব্র্যাকেট-ভাষা (প্রায়োরিটি ক্রমে) ── */
    private val RULES = listOf(
        Triple(Config.ADULT_LABELS, "18+", false),
        Triple(listOf("Hindi Dubbed", "Hindi Dub"), "Hindi Dubbed", false),
        Triple(Config.BANGLA_DUB_LABELS, "Bangla Dub", false),
        Triple(listOf("Hindi"), "Hindi", false),
        Triple(Config.BANGLA_LABELS, "Bangla", false),
        Triple(listOf("English"), "English", false),
        Triple(listOf("Korean"), "Korean", false),
        Triple(listOf("Anime"), "Anime", false),
        Triple(listOf("South Indian", "Tamil", "Telugu"), "South", false),
    )

    /* টাইটেল থেকে যা যা বাদ যাবে — সাল, কোয়ালিটি, ডাব-শব্দ, বাড়তি নয়েজ */
    private val NOISE = Regex(
        """(?i)\b(19|20)\d{2}\b""" +            // সাল
            """|\b(480p|720p|1080p|2160p|4k)\b""" +
            """|\b(web[- ]?dl|web[- ]?rip|hdrip|bluray|brrip|hdtv|hevc|h265|x264)\b""" +
            """|\b(full|movie|movies|film|hd|hq|dubbed|dub|dual\s?audio|org|original)\b""" +
            """|\b(season\s?\d{1,2}|s\d{1,2}\s?(full|complete)?)\b""" +
            """|\bep(isode)?\s?\d{1,4}(\s?[-–]\s?\d{1,4})?\b""" +
            """|\b\d+(\.\d+)?\s?(mb|gb)\b"""
    )

    /** টাইটেল পরিষ্কার — সাল/কোয়ালিটি/নয়েজ বাদ, শুধু আসল নাম */
    fun cleanTitle(title: String): String {
        var s = BloggerApi.scrub(title).trim()
        s = NOISE.replace(s, " ")
        s = s.replace(Regex("[(\\[【][^)\\]】]*[)\\]】]"), " ")      // ব্র্যাকেটের ভেতরের নয়েজ
        s = s.replace(Regex("[-–—|·]+\\s*$"), " ")                // শেষের ঝুলন্ত চিহ্ন
        s = s.replace(Regex("\\s{2,}"), " ").trim()
        if (s.length < 2) s = BloggerApi.scrub(title).trim()      // সব বাদ পড়লে আসলটাই
        return s.take(60)
    }

    /** লেবেল থেকে ব্র্যাকেট-ভাষা — না মিললে খালি */
    fun langOf(labels: List<String>, title: String = ""): String {
        for ((keys, tag, _) in RULES) {
            if (labels.any { l -> keys.any { k -> l.equals(k, true) } }) return tag
        }
        val t = title.lowercase()
        return when {
            t.contains("hind") -> "Hindi"
            t.contains("bangla") || t.contains("bengali") -> "Bangla"
            t.contains("korean") -> "Korean"
            else -> ""
        }
    }

    /** সার্চ-বার / রেজাল্টে দেখানোর নাম — "Fool Night (Hindi)" স্টাইল */
    fun display(title: String, labels: List<String>): String {
        val name = cleanTitle(title)
        val lang = langOf(labels, title)
        return if (lang.isBlank()) name else "$name ($lang)"
    }

    /** হিরোর জন্য — সাল আলাদা বের করা (টাইটেল বা পোস্ট-ডেট থেকে) */
    fun yearOf(title: String, date: String): String {
        val m = Regex("\\b(19|20)\\d{2}\\b").find(title)
        if (m != null) return m.value
        if (date.length >= 4) return date.substring(0, 4)
        return ""
    }

    /** হিরোর মেটা-লাইন: "Hindi Dubbed • 2026-12-10" */
    fun heroMeta(item: MovieItem): String {
        val lang = langOf(item.labels, item.title)
        val parts = ArrayList<String>()
        if (lang.isNotBlank() && lang != "18+") parts.add(lang)
        if (item.date.isNotBlank()) parts.add(item.date)
        return parts.joinToString(" • ")
    }
}
