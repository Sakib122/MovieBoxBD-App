package com.movieboxbd.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.ImageView
import android.util.LruCache
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.net.HttpURLConnection
import java.net.URL

/** পোস্টার ছবি লোডার — মেমোরি + 💾 ডিস্ক ক্যাসহ (কোনো এক্সটার্নাল লাইব্রেরি লাগে না)
 *
 *  ⚡ v6.7 ফাস্ট-লোড (মালিকের নির্দেশ): আগে ছিল শুধু মেমোরি-ক্যাশ — অ্যাপ বন্ধ করে
 *  আবার খুললে প্রতিটা পোস্টার আবার নেট থেকে নামত (তাই হোম ভরতে অনেক সময় লাগত)।
 *  এখন পোস্টার ডিস্কেও (cacheDir/posters) জমা থাকে — অ্যাপ খোলার সাথে সাথেই
 *  সব পোস্টার নেটওয়ার্ক ছাড়াই দেখা যায়; নতুন/পুরনো (৩০ দিন+) পোস্টার তবেই নেট থেকে আসে। */
object ImageLoader {

    private const val POSTER_TTL_MS = 30L * 24 * 3600 * 1000L   /* ৩০ দিন পুরনো হলে নেট থেকে রিফ্রেশ */

    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8).toInt().coerceAtLeast(4 * 1024 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    @Synchronized
    private fun diskDir(ctx: Context): File? {
        return try {
            val d = File(ctx.applicationContext.cacheDir, "posters")
            if (!d.exists()) d.mkdirs()
            if (d.isDirectory) d else null
        } catch (_: Exception) {
            null
        }
    }

    /** URL → ডিস্ক-ফাইলনেম (MD5-হ্যাশ; pixelate-কি আলাদা, তাই ঝাপসা/স্পষ্ট আলাদা ফাইল) */
    private fun diskFile(ctx: Context, key: String): File? {
        val d = diskDir(ctx) ?: return null
        val h = try {
            val md = MessageDigest.getInstance("MD5")
            md.digest(key.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            return null
        }
        return File(d, "$h.jpg")
    }

    fun load(view: ImageView, url: String?, pixelate: Boolean = false) {
        if (url.isNullOrBlank()) return
        val key = if (pixelate) "$url|px" else url
        view.tag = key
        val hit = cache.get(key)
        if (hit != null) {
            view.setImageBitmap(hit)
            return
        }
        view.setImageDrawable(null)
        Thread {
            /* ⚡ আগে ডিস্ক-ক্যাশ দেখো — হিট পেলে নেটওয়ার্ক লাগেই না */
            val df = diskFile(view.context, key)
            var bmp: Bitmap? = null
            if (df != null && df.exists() &&
                System.currentTimeMillis() - df.lastModified() < POSTER_TTL_MS
            ) {
                bmp = try { BitmapFactory.decodeFile(df.absolutePath) } catch (_: Exception) { null }
            }
            if (bmp == null) {
                bmp = download(url) ?: return@Thread
                if (pixelate) bmp = pixelate(bmp)   /* 🔞 এডাল্ট — ঝাপসা */
                /* ফাইনাল ছবিটাই ডিস্কে জমাও — পরেরবার সাথে সাথে */
                if (df != null) try {
                    FileOutputStream(df).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 88, out) }
                } catch (_: Exception) { }
            }
            cache.put(key, bmp)
            val finalBmp = bmp
            view.post { if (view.tag == key) view.setImageBitmap(finalBmp) }
        }.start()
    }

    /* 🔞 এডাল্ট পোস্টার — পিক্সেল করে ঝাপসা, কেউ চিনতে পারবে না (কোনো লাইব্রেরি লাগে না) */
    private fun pixelate(src: Bitmap): Bitmap {
        val w = (src.width / 16).coerceIn(6, 40)
        val h = (src.height / 16).coerceIn(6, 40)
        val small = Bitmap.createScaledBitmap(src, w, h, true)
        return Bitmap.createScaledBitmap(small, src.width, src.height, true)
    }

    private fun download(url: String): Bitmap? {
        var conn: HttpURLConnection? = null
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            conn = c
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) MovieBoxBD/1.0")
            if (c.responseCode !in 200..299) return null
            /* BufferedInputStream mark/reset সাপোর্ট করে */
            val ins = java.io.BufferedInputStream(c.inputStream)
            /* প্রথমে সাইজ মেপে প্রয়োজনমতো ছোট করে ডিকোড (মেমোরি বাঁচায়) */
            val opt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ins.mark(1 shl 20)
            BitmapFactory.decodeStream(ins, null, opt)
            ins.reset()
            var sample = 1
            val target = 400
            while (opt.outWidth / (sample * 2) >= target) sample *= 2
            val real = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeStream(ins, null, real)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
