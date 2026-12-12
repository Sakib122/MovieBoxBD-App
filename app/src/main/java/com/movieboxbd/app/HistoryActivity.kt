package com.movieboxbd.app

import android.content.Context
import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * 🕐 দেখা হিস্ট্রি (v6.1) — শেষ ৭ দিনে ইউজার যা দেখেছে (মালিকের নির্দেশ):
 *  • "Last 24 hours"-এর মতো কিছু নেই — সরাসরি পুরো ৭ দিনের হিস্ট্রি (আগেরগুলো
 *    WatchHistory নিজে থেকেই মুছে দেয়)
 *  • উপরে চিপ: সব / মুভি / ওয়েব সিরিজ / ১৮+ — রেফারেন্স-অ্যাপের মতো
 *  • পোস্টারসহ লিস্ট — "২ ঘণ্টা আগে · MOVIE" + নাম + শেষ চলা এপিসোড
 *  • যেকোনো পোস্টারে ক্লিক → হুবহু আগের মতো ডিটেইল-পেজ খুলে প্লে শুরু (অটোপ্লে)
 *  • উপরের ডানে "সব মুছুন" — পুরো হিস্ট্রি একসাথে খালি (কনফার্মসহ)
 */
class HistoryActivity : AppCompatActivity() {

    private val all = ArrayList<WatchHistory.Entry>()
    private val rows = ArrayList<WatchHistory.Entry>()
    private lateinit var adapter: HAdapter
    private lateinit var emptyBox: TextView
    private var filter = "all"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        findViewById<ImageButton>(R.id.btnHistBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btnHistClear).setOnClickListener { confirmClear() }

        emptyBox = findViewById(R.id.histEmpty)
        adapter = HAdapter(rows)
        val rv = findViewById<RecyclerView>(R.id.histList)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter

        buildChips()
        reload()
    }

    /* ── চিপস: সব / মুভি / ওয়েব সিরিজ / ১৮+ ── */
    private fun buildChips() {
        val wrap = findViewById<LinearLayout>(R.id.histChips)
        wrap.removeAllViews()
        val items = listOf(
            "all" to "সব",
            WatchHistory.TYPE_MOVIE to "মুভি",
            WatchHistory.TYPE_SERIES to "ওয়েব সিরিজ",
            WatchHistory.TYPE_ADULT to "১৮+"
        )
        for ((k, label) in items) {
            val tv = TextView(this)
            tv.text = label
            tv.textSize = 13f
            tv.setPadding(dp(16), dp(8), dp(16), dp(8))
            val sel = filter == k
            tv.background = ContextCompat.getDrawable(
                this, if (sel) R.drawable.bg_chip_watched else R.drawable.bg_chip
            )
            tv.setTextColor(if (sel) 0xFF22C55E.toInt() else 0xFFFFFFFF.toInt())
            if (sel) tv.setTypeface(tv.typeface, android.graphics.Typeface.BOLD)
            tv.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
            tv.setOnClickListener {
                filter = k
                buildChips()
                applyFilter()
            }
            wrap.addView(tv)
        }
    }

    private fun reload() {
        all.clear()
        all.addAll(WatchHistory.all(this))
        applyFilter()
    }

    private fun applyFilter() {
        rows.clear()
        rows.addAll(all.filter { filter == "all" || it.type == filter })
        adapter.notifyDataSetChanged()
        emptyBox.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        findViewById<RecyclerView>(R.id.histList).visibility =
            if (rows.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun confirmClear() {
        if (all.isEmpty()) {
            Toast.makeText(this, "হিস্ট্রি তো এখনই খালি 🙂", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("সব হিস্ট্রি মুছে ফেলবে?")
            .setMessage("শেষ ৭ দিনে দেখা সবকিছুর খোঁজ মুছে যাবে — ফেরানো যাবে না।")
            .setPositiveButton("হ্যাঁ, মুছে দাও") { _, _ ->
                WatchHistory.clear(this)
                reload()
                Toast.makeText(this, "হিস্ট্রি খালি 🧹", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("না", null)
            .show()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    /* ── সারি: পোস্টার + "২ ঘণ্টা আগে · MOVIE" + নাম + শেষ চলা এপিসোড ── */
    private inner class HAdapter(val items: List<WatchHistory.Entry>) :
        RecyclerView.Adapter<HAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val poster: ImageView = v.findViewById(R.id.histPoster)
            val meta: TextView = v.findViewById(R.id.histMeta)
            val title: TextView = v.findViewById(R.id.histTitle)
            val ep: TextView = v.findViewById(R.id.histEp)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(layoutInflater.inflate(R.layout.item_history, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val e = items[pos]
            ImageLoader.load(h.poster, e.poster)
            h.meta.text = "${ago(e.ts)} · ${typeLabel(e.type)}"
            h.title.text = e.title
            h.ep.text = if (e.ep.isBlank()) "" else "চলছিল: ${e.ep}"
            h.ep.visibility = if (e.ep.isBlank()) View.GONE else View.VISIBLE
            h.itemView.setOnClickListener {
                /* হিস্ট্রি থেকে ক্লিক = সরাসরি প্লে (আগের মতো গেট-নিয়ম চলবেই);
                   সব লিংকসহ MovieItem জমা থাকে, তাই কোনো রিফেচ লাগে না */
                DetailActivity.autoplayEp = e.ep   /* 📜 শেষ যে EP চলছিল — খুললেই সেটা চালু হবে */
                DetailActivity.autoplayPending = e.item.links.isNotEmpty()
                startActivity(DetailActivity.intent(this@HistoryActivity, e.item))
            }
        }
    }

    private fun typeLabel(t: String) = when (t) {
        WatchHistory.TYPE_SERIES -> "WEB SERIES"
        WatchHistory.TYPE_ADULT -> "18+"
        else -> "MOVIE"
    }

    private fun ago(ts: Long): String {
        if (ts <= 0) return "এখনই"
        val diff = System.currentTimeMillis() - ts
        return when {
            diff < DateUtils.MINUTE_IN_MILLIS -> "এখনই"
            diff < DateUtils.HOUR_IN_MILLIS ->
                "${diff / DateUtils.MINUTE_IN_MILLIS} মিনিট আগে"
            diff < DateUtils.DAY_IN_MILLIS ->
                "${diff / DateUtils.HOUR_IN_MILLIS} ঘণ্টা আগে"
            else -> "${diff / DateUtils.DAY_IN_MILLIS} দিন আগে"
        }
    }
}
