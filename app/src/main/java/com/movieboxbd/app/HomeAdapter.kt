package com.movieboxbd.app

import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2

/**
 * 🏠 নেটফ্লিক্স স্টাইল হোম v6.0.1:
 *  — উপরে হিরো স্লাইডার: সর্বশেষ ৪টা আপলোড, ৩.৫ সেকেন্ড পরপর অটো-স্লাইড,
 *    নতুন ডিজাইন (নাম + হলুদ সাল + ভাষা • তারিখ + ▶ Watch Now)
 *  — 📌 পিন-রো: অ্যাডমিন প্যানেল থেকে ১–১০ নাম্বারে বসানো মুভি
 *  — ক্যাটাগরি রো: "Recently Uploaded" গোল্ড #১–#১০ র‍্যাঙ্ক-ব্যাজসহ + "View All →"
 *  — 🎬💬 Movie Request + Admin Chat এখন হোমের নিচে **লক-বার** হিসেবে সবসময়
 *    দেখা যায় (activity_main.xml-এ) — তাই এই অ্যাডাপ্টারে আর নেই
 */
class HomeAdapter(
    private val heroes: List<MovieItem>,
    private val pinned: List<MovieItem>,   /* 📌 প্যানেলের নাম্বার-অনুযায়ী সাজানো */
    private val sections: List<Section>,
    private val onClick: (MovieItem) -> Unit,
    private val onViewAll: (String) -> Unit   /* "View All →" — কোন রো */
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    data class Section(
        val title: String,
        val items: List<MovieItem>,
        val ranked: Boolean = false,   /* 🥇 গোল্ড #র‍্যাঙ্ক ব্যাজ (Recently Uploaded) */
        val viewAll: Boolean = false   /* "View All →" বাটন থাকবে কি না */
    )

    private val hasHero get() = heroes.isNotEmpty()
    private val hasPin get() = pinned.isNotEmpty()
    private val pinPos get() = if (hasHero) 1 else 0   /* 📌 রো-টা কোন পজিশনে বসবে */
    private val firstSectionPos: Int
        get() = (if (hasHero) 1 else 0) + (if (hasPin) 1 else 0)

    /* ── 🎬 হিরো অটো-স্লাইড ── */
    private val heroHandler = Handler(Looper.getMainLooper())
    private var autoRunnable: Runnable? = null
    private var heroHolder: HeroVH? = null

    inner class HeroVH(v: View) : RecyclerView.ViewHolder(v) {
        val pager: ViewPager2 = v.findViewById(R.id.heroPager)
        val dots: LinearLayout = v.findViewById(R.id.heroDots)
        val pageCb = object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                paintDots(dots, position)
            }
        }
    }

    /* 📌 পিন-রো */
    inner class PinVH(v: View) : RecyclerView.ViewHolder(v) {
        val list: RecyclerView = v.findViewById(R.id.pinList)
    }

    class SectionVH(v: View) : RecyclerView.ViewHolder(v) {
        val title: TextView = v.findViewById(R.id.secTitle)
        val viewAll: TextView = v.findViewById(R.id.secViewAll)
        val list: RecyclerView = v.findViewById(R.id.secList)
    }

    override fun getItemViewType(position: Int): Int {
        if (hasHero && position == 0) return 0
        if (hasPin && position == pinPos) return 2
        return 1
    }

    override fun getItemCount(): Int =
        sections.size + (if (hasHero) 1 else 0) + (if (hasPin) 1 else 0)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            0 -> HeroVH(
                LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_hero, parent, false)
            )
            2 -> PinVH(
                LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_section_pinned, parent, false)
            )
            else -> SectionVH(
                LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_section, parent, false)
            )
        }
    }

    override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
        if (h is HeroVH && hasHero) {
            h.pager.adapter = HeroPagerAdapter(heroes, onClick)
            buildDots(h)
            h.pager.unregisterOnPageChangeCallback(h.pageCb) /* দুবার রেজিস্টার যেন না হয় */
            h.pager.registerOnPageChangeCallback(h.pageCb)
            heroHolder = h
            resumeHero()
            return
        }
        if (h is PinVH && hasPin) {
            h.list.layoutManager =
                LinearLayoutManager(h.list.context, LinearLayoutManager.HORIZONTAL, false)
            h.list.adapter = PinRowAdapter(pinned, onClick)
            return
        }
        if (h is SectionVH) {
            val rowIdx = pos - firstSectionPos
            if (rowIdx < 0 || rowIdx >= sections.size) return
            val sec = sections[rowIdx]
            h.title.text = sec.title
            /* "View All →" — শুধু সেই রোগুলোতে যেখানে মালিকের অনুমতি আছে */
            if (sec.viewAll) {
                h.viewAll.visibility = View.VISIBLE
                h.viewAll.setOnClickListener { onViewAll(sec.title) }
            } else {
                h.viewAll.visibility = View.GONE
                h.viewAll.setOnClickListener(null)
            }
            h.list.layoutManager =
                LinearLayoutManager(h.list.context, LinearLayoutManager.HORIZONTAL, false)
            h.list.adapter = if (sec.ranked)
                RankRowAdapter(sec.items, onClick)
            else
                RowItemAdapter(sec.items, onClick)
        }
    }

    override fun onViewRecycled(h: RecyclerView.ViewHolder) {
        super.onViewRecycled(h)
        if (h is HeroVH && heroHolder === h) {
            pauseHero()
            h.pager.adapter = null
            heroHolder = null
        }
    }

    /* ── 🎬 ৩.৫ সেকেন্ড পরপর পরের স্লাইডে যাওয়া ── */
    fun resumeHero() {
        if (heroes.size < 2 || heroHolder == null) return
        pauseHero()
        val r = object : Runnable {
            override fun run() {
                val h = heroHolder ?: return
                if (heroes.isEmpty()) return
                h.pager.currentItem = (h.pager.currentItem + 1) % heroes.size
                heroHandler.postDelayed(this, 3500L)
            }
        }
        autoRunnable = r
        heroHandler.postDelayed(r, 3500L)
    }

    fun pauseHero() {
        autoRunnable?.let { heroHandler.removeCallbacks(it) }
        autoRunnable = null
    }

    /* ── নিচের সাদা গোল ডটগুলা ── */
    private fun buildDots(h: HeroVH) {
        h.dots.removeAllViews()
        h.dots.visibility = if (heroes.size < 2) View.GONE else View.VISIBLE
        val d = h.dots.context.resources.displayMetrics.density
        for (i in heroes.indices) {
            val v = View(h.dots.context)
            val bg = GradientDrawable()
            bg.shape = GradientDrawable.OVAL
            bg.setColor(if (i == 0) DOT_ON else DOT_OFF)
            v.background = bg
            val lp = LinearLayout.LayoutParams((7 * d).toInt(), (7 * d).toInt())
            lp.marginEnd = (5 * d).toInt()
            h.dots.addView(v, lp)
        }
    }

    private fun paintDots(dots: LinearLayout, active: Int) {
        for (i in 0 until dots.childCount) {
            (dots.getChildAt(i).background as? GradientDrawable)
                ?.setColor(if (i == active) DOT_ON else DOT_OFF)
        }
    }

    companion object {
        private val DOT_ON = 0xFFFFFFFF.toInt()
        private val DOT_OFF = 0x66FFFFFF.toInt()
    }

    /* ── 🎬 হিরোর এক একটা স্লাইড (v6.0 নতুন ডিজাইন) ── */
    private class HeroPagerAdapter(
        private val heroes: List<MovieItem>,
        private val onClick: (MovieItem) -> Unit
    ) : RecyclerView.Adapter<HeroPagerAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val img: ImageView = v.findViewById(R.id.heroImg)
            val title: TextView = v.findViewById(R.id.heroTitle)
            val year: TextView = v.findViewById(R.id.heroYear)
            val meta: TextView = v.findViewById(R.id.heroMeta)
            val play: View = v.findViewById(R.id.heroPlay)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(LayoutInflater.from(parent.context)
                .inflate(R.layout.item_hero_page, parent, false))

        override fun getItemCount() = heroes.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val m = heroes[pos]
            h.title.text = LangTags.cleanTitle(m.title)
            val yr = LangTags.yearOf(m.title, m.date)
            h.year.text = if (yr.isBlank()) "" else "($yr)"
            h.year.visibility = if (yr.isBlank()) View.GONE else View.VISIBLE
            h.meta.text = LangTags.heroMeta(m)
            ImageLoader.load(h.img, m.poster)
            val open = View.OnClickListener { onClick(m) }
            h.itemView.setOnClickListener(open)
            h.play.setOnClickListener(open)
        }
    }

    /* ── 📌 পিন-রোর পোস্টার — গোল্ড #নাম্বার ব্যাজ লাগানো (v5.4, অক্ষত) ── */
    private class PinRowAdapter(
        private val items: List<MovieItem>,
        private val onClick: (MovieItem) -> Unit
    ) : RecyclerView.Adapter<PinRowAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val img: ImageView = v.findViewById(R.id.smallImg)
            val name: TextView = v.findViewById(R.id.smallName)
            val scrim: View = v.findViewById(R.id.smallScrim)
            val badge: TextView = v.findViewById(R.id.smallBadge)
            val rank: TextView = v.findViewById(R.id.pinRank)
            val upd: TextView = v.findViewById(R.id.updateBadge)   /* 🔄 v6.3 আপডেট-ব্যাজ */
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_movie_pinned, parent, false)
            return VH(v)
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val m = items[pos]
            h.name.text = m.title
            h.rank.text = "#${pos + 1}"
            /* 🔞 এডাল্ট পিন হলেও একই নিয়ম — পোস্টার ঝাপসা + লাল ১৮+ ব্যাজ + ক্লিকে পপআপ গেট */
            if (BloggerApi.isAdult(m)) {
                h.scrim.visibility = View.VISIBLE
                h.badge.visibility = View.VISIBLE
                ImageLoader.load(h.img, m.poster, pixelate = true)
            } else {
                h.scrim.visibility = View.GONE
                h.badge.visibility = View.GONE
                ImageLoader.load(h.img, m.poster)
            }
            /* 🔄 (v6.3) পুরনো পোস্টে নতুন এপিসোড যোগ হলে পোস্টারে ছোট কমলা "আপডেট" ব্যাজ */
            h.upd.visibility =
                if (UpdateTracker.isFresh(h.itemView.context, m.pid)) View.VISIBLE else View.GONE
            h.itemView.setOnClickListener { onClick(m) }
        }
    }

    /* ── 🥇 র‍্যাঙ্ক-ব্যাজসহ রো ("Recently Uploaded" — #1 #2 #3 … নতুন ডিজাইন) ── */
    private class RankRowAdapter(
        private val items: List<MovieItem>,
        private val onClick: (MovieItem) -> Unit
    ) : RecyclerView.Adapter<RankRowAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val img: ImageView = v.findViewById(R.id.smallImg)
            val name: TextView = v.findViewById(R.id.smallName)
            val scrim: View = v.findViewById(R.id.smallScrim)
            val badge: TextView = v.findViewById(R.id.smallBadge)
            val rank: TextView = v.findViewById(R.id.pinRank)
            val upd: TextView = v.findViewById(R.id.updateBadge)   /* 🔄 v6.3 আপডেট-ব্যাজ */
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_movie_pinned, parent, false)
            return VH(v)
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val m = items[pos]
            /* 🏷️ MovieBox-এর মতো সুন্দর নাম — "Fool Night (Hindi)" (সাল ছাড়া) */
            h.name.text = LangTags.display(m.title, m.labels)
            h.rank.text = "#${pos + 1}"
            if (BloggerApi.isAdult(m)) {
                h.scrim.visibility = View.VISIBLE
                h.badge.visibility = View.VISIBLE
                ImageLoader.load(h.img, m.poster, pixelate = true)
            } else {
                h.scrim.visibility = View.GONE
                h.badge.visibility = View.GONE
                ImageLoader.load(h.img, m.poster)
            }
            /* 🔄 (v6.3) পুরনো পোস্টে নতুন এপিসোড যোগ হলে পোস্টারে ছোট কমলা "আপডেট" ব্যাজ */
            h.upd.visibility =
                if (UpdateTracker.isFresh(h.itemView.context, m.pid)) View.VISIBLE else View.GONE
            h.itemView.setOnClickListener { onClick(m) }
        }
    }

    /* ── রো-এর ভেতরের ছোট পোস্টার লিস্ট (বাকি সেকশনগুলো — আগের মতো) ── */
    private inner class RowItemAdapter(
        private val items: List<MovieItem>,
        private val onClick: (MovieItem) -> Unit
    ) : RecyclerView.Adapter<RowItemAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val img: ImageView = v.findViewById(R.id.smallImg)
            val name: TextView = v.findViewById(R.id.smallName)
            val scrim: View = v.findViewById(R.id.smallScrim)
            val badge: TextView = v.findViewById(R.id.smallBadge)
            val upd: TextView = v.findViewById(R.id.updateBadge)   /* 🔄 v6.3 আপডেট-ব্যাজ */
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_movie_small, parent, false)
            return VH(v)
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val m = items[pos]
            h.name.text = LangTags.display(m.title, m.labels)   /* 🏷️ সুন্দর ডিসপ্লে-নাম */
            /* 🔞 এডাল্ট হলে পোস্টার ঝাপসা + লাল ১৮+ ব্যাজ — ক্লিকে openMovie-এর পপআপ গেট */
            if (BloggerApi.isAdult(m)) {
                h.scrim.visibility = View.VISIBLE
                h.badge.visibility = View.VISIBLE
                ImageLoader.load(h.img, m.poster, pixelate = true)
            } else {
                h.scrim.visibility = View.GONE
                h.badge.visibility = View.GONE
                ImageLoader.load(h.img, m.poster)
            }
            /* 🔄 (v6.3) পুরনো পোস্টে নতুন এপিসোড যোগ হলে পোস্টারে ছোট কমলা "আপডেট" ব্যাজ */
            h.upd.visibility =
                if (UpdateTracker.isFresh(h.itemView.context, m.pid)) View.VISIBLE else View.GONE
            h.itemView.setOnClickListener { onClick(m) }
        }
    }
}
