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
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {
                val wasBg = resumedCount == 0
                resumedCount++
                appForeground = true
                /* 🛡 (v7.2) ব্যাকগ্রাউন্ড → সামনে ফিরত — গেট-ক্রেডিট ফ্রেশ:
                   ইউজার অ্যাপ ছেড়ে ফিরলে পরের ক্লিকে আবার অ্যাড (বাইপাস-বন্ধ)।
                   সদ্য অ্যাড-ভিজিট (Chrome Custom Tab) থাকলে Ads নিজেই ছাড় দেবে। */
                if (wasBg) Ads.onAppForeground(this@MBXApp)
            }
            override fun onActivityPaused(activity: Activity) {
                resumedCount = (resumedCount - 1).coerceAtLeast(0)
                if (resumedCount == 0) appForeground = false
            }
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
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
