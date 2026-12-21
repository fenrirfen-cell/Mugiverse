package com.nuvio.app.readmode

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/**
 * MugiVerse: the context CloudStream add-ons are given. It is the app's own context, except that
 * add-on code can't open other screens or apps with it: an ad trying to open the browser (or
 * another app) is dropped and a short notice shows. Reported to the ad flags like the pop-up
 * guard does, so you can see which add-on it was. CloudStream add-ons only.
 */
internal class CloudStreamSafeContext(private val base: Application) : ContextWrapper(base) {
    private var lastNotice = 0L

    // add-ons that ask for the app context get this same guarded one
    override fun getApplicationContext(): Context = this

    override fun startActivity(intent: Intent?) = blocked(intent)
    override fun startActivity(intent: Intent?, options: Bundle?) = blocked(intent)
    override fun startActivities(intents: Array<out Intent>?) = blocked(intents?.firstOrNull())
    override fun startActivities(intents: Array<out Intent>?, options: Bundle?) = blocked(intents?.firstOrNull())

    private fun blocked(intent: Intent?) {
        val culprit = Thread.currentThread().stackTrace.firstOrNull { f ->
            val n = f.className
            !n.startsWith("android.") && !n.startsWith("java.") && !n.startsWith("kotlin") && !n.startsWith("dalvik.") &&
                !n.startsWith("com.android.") && !n.startsWith("androidx.") && !n.startsWith("com.nuvio.") &&
                runCatching { Class.forName(n, false, base.classLoader) }.isFailure
        }?.className
        if (culprit != null) {
            Thread {
                runCatching { FenrirAdFlags.reportCode(culprit, System.currentTimeMillis()) }
            }.apply { isDaemon = true }.start()
        }
        val now = System.currentTimeMillis()
        if (now - lastNotice < 4000) return
        lastNotice = now
        Handler(Looper.getMainLooper()).post {
            runCatching { Toast.makeText(base, "Blocked an ad from a CloudStream add-on", Toast.LENGTH_SHORT).show() }
        }
    }
}
