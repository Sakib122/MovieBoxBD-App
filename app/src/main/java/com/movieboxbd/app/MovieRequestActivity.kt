package com.movieboxbd.app

import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * 🎬 Movie Request (v6.0) — মালিকের নির্দেশ অনুযায়ী ৩ ধাপ:
 *   ① আপনার নাম কি?  ② মুভির নাম লিখুন (গুগল থেকে সঠিক নাম)  ③ সাল (ঐচ্ছিক)
 *
 * জমা হলে সার্ভারে চলে যায় → অ্যাডমিন প্যানেলের "Movie Request" লেআউটে দেখা যায়।
 * মুভি আপলোড হলে (অটো-ম্যাচ বা অ্যাডমিনের মার্ক) ইউজার নিজের নাম ধরে
 * পোস্টারসহ নোটিফিকেশন পায় — UploadCheckWorker সেটা সামলায়।
 */
class MovieRequestActivity : AppCompatActivity() {

    private lateinit var step1: LinearLayout
    private lateinit var step2: LinearLayout
    private lateinit var step3: LinearLayout
    private lateinit var doneBox: LinearLayout
    private lateinit var inpName: EditText
    private lateinit var inpMovie: EditText
    private lateinit var inpYear: EditText
    private lateinit var spinner: ProgressBar
    private lateinit var myReqHead: TextView
    private lateinit var reqNameNote: TextView
    private lateinit var reqList: RecyclerView
    private lateinit var adapter: MyReqAdapter
    private val mine = ArrayList<MovieRequest.Req>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_movie_request)

        step1 = findViewById(R.id.step1Box)
        step2 = findViewById(R.id.step2Box)
        step3 = findViewById(R.id.step3Box)
        doneBox = findViewById(R.id.doneBox)
        inpName = findViewById(R.id.inpName)
        inpMovie = findViewById(R.id.inpMovie)
        inpYear = findViewById(R.id.inpYear)
        spinner = findViewById(R.id.reqSpinner)
        myReqHead = findViewById(R.id.myReqHead)
        reqNameNote = findViewById(R.id.reqNameNote)
        reqList = findViewById(R.id.reqList)

        findViewById<ImageButton?>(R.id.btnReqBack)?.let { it.setOnClickListener { finish() } }
        adapter = MyReqAdapter(mine)
        reqList.layoutManager = LinearLayoutManager(this)
        reqList.adapter = adapter

        /* আগে নাম দিয়ে থাকলে আগে-ভরা */
        val prev = MovieRequest.savedName(this)
        if (prev.isNotBlank()) {
            inpName.setText(prev)
            loadMine(prev)
            /* 👤 v6.0.5 — নাম একবারই: চ্যাট/আগের রিকোয়েস্টের নাম ধাপ ২-এ শো করে সরাসরি ঢোকানো */
            reqNameNote.text = "👤 নাম: $prev — চ্যাট/আগের রিকোয়েস্ট থেকে (বদলাতে ধাপ ১-এ যান)"
            reqNameNote.visibility = View.VISIBLE
        }

        findViewById<View>(R.id.btnNext1).setOnClickListener {
            if (inpName.text.isNullOrBlank()) {
                toast("আগে আপনার নামটা লিখুন 😊")
                return@setOnClickListener
            }
            show(2)
        }
        findViewById<View>(R.id.btnNext2).setOnClickListener {
            if (inpMovie.text.isNullOrBlank()) {
                toast("মুভির নামটা লিখুন")
                return@setOnClickListener
            }
            show(3)
        }
        findViewById<View>(R.id.btnBack2).setOnClickListener { show(1) }
        findViewById<View>(R.id.btnBack3).setOnClickListener { show(2) }
        findViewById<View>(R.id.btnSubmit).setOnClickListener { submit() }
        findViewById<View>(R.id.btnNewReq).setOnClickListener {
            doneBox.visibility = View.GONE
            show(1)
            inpMovie.setText("")
            inpYear.setText("")
        }
        show(if (prev.isBlank()) 1 else 2)
    }

    private fun show(step: Int) {
        step1.visibility = if (step == 1) View.VISIBLE else View.GONE
        step2.visibility = if (step == 2) View.VISIBLE else View.GONE
        step3.visibility = if (step == 3) View.VISIBLE else View.GONE
        if (step == 3) {
            /* ধাপ ৩-এ এলে ইনপুট-বক্সের নাম সাজিয়ে রাখি */
            if (inpName.text.isNullOrBlank()) inpName.setText(MovieRequest.savedName(this))
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun submit() {
        val name = inpName.text?.toString()?.trim().orEmpty()
        val movie = inpMovie.text?.toString()?.trim().orEmpty()
        val year = inpYear.text?.toString()?.trim().orEmpty()
        if (name.isBlank() || movie.isBlank()) {
            toast("নাম আর মুভির নাম দুটোই লাগবে")
            return
        }
        spinner.visibility = View.VISIBLE
        Thread {
            val ok = MovieRequest.submit(this, name, movie, year)
            val list = if (ok) MovieRequest.fetchMine(name) else emptyList()
            runOnUiThread {
                spinner.visibility = View.GONE
                if (ok) {
                    step1.visibility = View.GONE
                    step2.visibility = View.GONE
                    step3.visibility = View.GONE
                    doneBox.visibility = View.VISIBLE
                    toast("রিকোয়েস্ট জমা হয়েছে ✅")
                    paintMine(list)
                } else {
                    toast("জমা হয়নি — ইন্টারনেট দেখে আবার চেষ্টা করুন")
                }
            }
        }.start()
    }

    /* ── আমার রিকোয়েস্টের লিস্ট + স্টেটাস ── */
    private fun loadMine(name: String) {
        Thread {
            val list = MovieRequest.fetchMine(name)
            runOnUiThread { paintMine(list) }
        }.start()
    }

    private fun paintMine(list: List<MovieRequest.Req>) {
        mine.clear()
        mine.addAll(list)
        myReqHead.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        adapter.notifyDataSetChanged()
    }

    /* ── সারি: মুভির নাম + সাল + কত আগে + ⏳/✅ স্টেটাস ── */
    private inner class MyReqAdapter(val items: List<MovieRequest.Req>) :
        RecyclerView.Adapter<MyReqAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val movie: TextView = v.findViewById(R.id.reqMovie)
            val sub: TextView = v.findViewById(R.id.reqSub)
            val status: TextView = v.findViewById(R.id.reqStatus)
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH =
            VH(layoutInflater.inflate(R.layout.item_request, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val r = items[pos]
            val showName = if (r.status == "done" && r.movieTitle.isNotBlank()) r.movieTitle else r.movie
            h.movie.text = "🎬 $showName"
            val ago = when {
                r.ts <= 0 -> ""
                System.currentTimeMillis() / 1000 - r.ts < 3600 -> "এইমাত্র"
                else -> java.text.SimpleDateFormat("dd MMM", java.util.Locale.US)
                    .format(java.util.Date(r.ts * 1000))
            }
            h.sub.text = listOf(
                if (r.year.isNotBlank()) "সাল: " + r.year else "",
                if (r.status == "done" && r.movieTitle.isNotBlank() && r.movieTitle != r.movie)
                    "অনুরোধ: " + r.movie else "",
                ago
            ).filter { it.isNotBlank() }.joinToString(" · ")
            if (r.status == "done") {
                h.status.text = if (r.auto) "✅ হয়ে গেছে (অটো-ম্যাচ)" else "✅ হয়ে গেছে"
                h.status.setBackgroundResource(R.drawable.bg_req_status_done)
                h.status.setTextColor(0xFF7DEFB8.toInt())
            } else {
                h.status.text = "⏳ চলমান"
                h.status.setBackgroundResource(R.drawable.bg_req_status_pending)
                h.status.setTextColor(0xFFFFC24B.toInt())
            }
        }
    }
}
