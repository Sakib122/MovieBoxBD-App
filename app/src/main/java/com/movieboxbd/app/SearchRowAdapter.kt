package com.movieboxbd.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/**
 * 🔍 v6.0 — সার্চ-রেজাল্ট / সাজেশনের লিস্ট-অ্যাডাপ্টার (MovieBox-এর মতো):
 * পোস্টার + "Fool Night (Hindi)" স্টাইলের নাম + ▶ — ট্যাপ করলেই মুভিতে।
 */
class SearchRowAdapter(
    private val items: List<MovieItem>,
    private val onClick: (MovieItem) -> Unit
) : RecyclerView.Adapter<SearchRowAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val img: ImageView = v.findViewById(R.id.rowImg)
        val title: TextView = v.findViewById(R.id.rowTitle)
        val scrim: View = v.findViewById(R.id.rowScrim)
        val badge: TextView = v.findViewById(R.id.rowBadge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context)
            .inflate(R.layout.item_search_row, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val m = items[pos]
        /* নাম + অটো-ডিটেক্ট ভাষা — "Fool Night (Hindi)" স্টাইল (সাল ছাড়া) */
        h.title.text = LangTags.display(m.title, m.labels)
        /* 🔞 এডাল্ট হলে পোস্টার ঝাপসা + লাল ১৮+ ব্যাজ — ক্লিকে পপআপ গেট */
        if (BloggerApi.isAdult(m)) {
            h.scrim.visibility = View.VISIBLE
            h.badge.visibility = View.VISIBLE
            ImageLoader.load(h.img, m.poster, pixelate = true)
        } else {
            h.scrim.visibility = View.GONE
            h.badge.visibility = View.GONE
            ImageLoader.load(h.img, m.poster)
        }
        h.itemView.setOnClickListener { onClick(m) }
    }
}
