package com.mugiverse.community.turnstile

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Cloudflare Turnstile (free) shown in a small dialog before Community sign-up or recovery.
 *
 * The widget runs on a page whose address is the Community rules site ([hostUrl], the free
 * Cloudflare Pages domain registered for the site key). Nothing is stored; the token is used once
 * by the server, which verifies it without sending the member's IP address.
 */
object AndroidTurnstile {
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun token(activity: Activity, siteKey: String, hostUrl: String): String? = withContext(Dispatchers.Main) {
        require(siteKey.matches(Regex("^[0-9A-Za-z_-]{1,100}$"))) { "bad site key" }
        suspendCancellableCoroutine { continuation ->
            val dialog = Dialog(activity)
            val web = WebView(activity)
            val main = Handler(Looper.getMainLooper())
            fun finish(token: String?) = main.post {
                if (continuation.isActive) continuation.resume(token)
                runCatching { dialog.dismiss() }
                web.destroy()
            }
            web.settings.javaScriptEnabled = true
            web.settings.domStorageEnabled = false
            web.settings.allowFileAccess = false
            web.settings.allowContentAccess = false
            web.webViewClient = object : WebViewClient() {
                // Stay on the widget: don't open other pages inside this dialog.
                override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?) = true
            }
            web.addJavascriptInterface(object {
                @JavascriptInterface fun done(token: String) = finish(token.takeIf { it.isNotBlank() && it.length < 4096 })
                @JavascriptInterface fun fail() = finish(null)
            }, "MugiTurnstile")
            val page = """
                <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                <script src="https://challenges.cloudflare.com/turnstile/v0/api.js" async defer></script>
                <style>body{margin:0;display:flex;align-items:center;justify-content:center;min-height:90px;background:transparent}</style>
                </head><body>
                <div class="cf-turnstile" data-sitekey="$siteKey" data-callback="ok" data-error-callback="bad" data-expired-callback="bad"></div>
                <script>function ok(t){MugiTurnstile.done(t)} function bad(){MugiTurnstile.fail()}</script>
                </body></html>
            """.trimIndent()
            web.loadDataWithBaseURL(hostUrl, page, "text/html", "utf-8", null)
            dialog.setContentView(web, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            dialog.setOnCancelListener { finish(null) }
            dialog.show()
            continuation.invokeOnCancellation { finish(null) }
        }
    }
}
