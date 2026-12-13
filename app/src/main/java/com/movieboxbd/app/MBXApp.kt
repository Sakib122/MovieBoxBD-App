package com.movieboxbd.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 💥 ক্র্যাশ-লগার (v3.8): অ্যাপ কোথায় ভেঙে পড়ল সেটা ফাইলে জমা রাখে
 *  (files/crash_log.txt) — "ক্র্যাশ হচ্ছে" বললে এই ফাইলই আসল কারণ দেখিয়ে দেয়।
 *  ক্র্যাশের পর আগের মতোই সিস্টেম স্বাভাবিক কাজ করে।
 *
 *  🛡 (v6.9) ব্যাকএন্ড-চাপ বাঁচাতে অ্যাপ সামনে আছে কি না সেটাও এখানেই ট্র্যাক হয় —
 *  NotifyService সামনে থাকলে দ্রুত-পোল, পেছনে থাকলে ধীর-পোল করে (NotifyService.kt দেখো)। */
class MBXApp : Application() {

    companion object {
        /* 🛡 true = অ্যাপ এখন সামনে (স্ক্রিনে ইউজারের চোখের সামনে) */
        @Volatile var appForeground = false
    }

    private var resumedCount = 0
    private var startedCount = 0   /* 🛡 (v7.3) জীবিত-অ্যাক্টিভিটি গণক — রিসেন্ট-কিল ধরার জন্য */

    override fun onCreate() {
        super.onCreate()
        /* 💰 (v7.0) নতুন প্রোসেস-স্টার্ট = অ্যাড-কুলডাউন নতুন করে
           (অ্যাপ বেরিয়ে আবার ঢুকলে প্লে-ফ্রী-উইন্ডো শূন্য) */
        Ads.onAppColdStart(this)
        /* 🔔 v6.0.3 — ইনস্ট্যান্ট-নোটিফিকেশন সার্ভিস (অ্যাডমিন রিপ্লাই + রিকোয়েস্ট-উত্তর) */
        NotifyService.start(this)
        /* 🛡 (v6.9) ফোরগ্রাউন্ড-ট্র্যাকিং — ব্যাকএন্ড-চাপ-সচেতন পোলিং এর ভিত্তি */
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {
                startedCount++
            }
            override fun onActivityResumed(activity: Activity) {
                resumedCount++
                appForeground = true
            }
            override fun onActivityPaused(activity: Activity) {
                resumedCount = (resumedCount - 1).coerceAtLeast(0)
                if (resumedCount == 0) appForeground = false
            }
            override fun onActivityStopped(activity: Activity) {
                startedCount = (startedCount - 1).coerceAtLeast(0)
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {
                /* 🛡 (v7.3 মালিকের "ঠান্ডা-মাথায়" চূড়ান্ত নিয়ম — রিফ্রেশের মতন):
                   শেষ অ্যাক্টিভিটিটাও ধ্বংস = ইউজার রিসেন্ট-থেকে-কিল করেছে বা ব্যাক-দিয়ে
                   সম্পূর্ণ বেরিয়ে গেছে → অ্যাড-গণনা সম্পূর্ণ ফ্রেশ। প্রসেস বাঁচে থাকলেও
                   (swipe-কিলে প্রসেস অনেক সময় ক্যাশে থাকে) পরের ওপেনে ক্রেডিট ফেরত পাবে না —
                   প্রথম প্লেতেই পুরো অ্যাড। মিনিমাইজ (অ্যাক্টিভিটি জীবিত) হলে কিছু হয় না। */
                if (startedCount == 0 && resumedCount == 0) {
                    Ads.onAppColdStart(this@MBXApp)
                }
            }
        })
        val def = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                File(filesDir, "crash_log.txt").appendText(
                    "\n═══ $ts (thread: ${t.name}) ═══\n" + Log.getStackTraceString(e) + "\n"
                )
            } catch (_: Exception) {
            }
            def?.uncaughtException(t, e)
        }
    }
}
