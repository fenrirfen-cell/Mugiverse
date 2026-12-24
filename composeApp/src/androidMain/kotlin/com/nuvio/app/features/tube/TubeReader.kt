package com.nuvio.app.features.tube

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Reads your own YouTube pages (Home, History and the channels you follow) in a web view nobody sees, with the sign-in from [TubeAccount]. Only
 * the page itself loads: no pictures, videos or programs of YouTube's, so nothing plays and nothing is marked as
 * watched. See [TubeMine.SCRIPT] for what it picks out.
 */
internal object TubeReader {
    // apart, so one doesn't wait for the other
    private val pages = listOf(TubeMine.HOME, TubeMine.HISTORY, TubeMine.SUBS, TubeMine.CHANNELS).associateWith { TubeReaderPage() }

    suspend fun read(context: Context, what: String, more: String?): TubeMinePage = pages.getValue(what).read(context, what, more)

    private val bell = TubeReaderPage()

    /**
     * The list behind the bell, as [TubeAlerts.SCRIPT] gives it. Looked at often, so usually on a page of a few hundred
     * bytes with what was kept from a full one; when that doesn't work, or once a day, with a full page.
     */
    suspend fun alerts(context: Context): String {
        val prefs = context.getSharedPreferences("mugi_tube_bell", Context.MODE_PRIVATE)
        val who = withContext(Dispatchers.Main) { TubeAccount.key() }
        val now = System.currentTimeMillis()
        val saved = prefs.getString("me", null)?.takeIf { prefs.getString("who", null) == who && now - prefs.getLong("at", 0) in 0..86_400_000L }
        if (saved != null) {
            val quick = try {
                bell.run(context, LIGHT, null, TubeAlerts.SCRIPT + "($saved)", light = true)
            } catch (e: IOException) {
                null
            }
            if (quick != null && JSONObject(quick).let { it.optString("error").isEmpty() && it.optString("signedIn") == "true" }) return quick
        }
        val full = bell.run(context, TubeMine.page(TubeMine.HISTORY), null, TubeAlerts.SCRIPT + "(null)")
        val answer = JSONObject(full)
        answer.optString("error").takeIf { it.isNotEmpty() }?.let { throw IOException(it) }
        answer.optJSONObject("me")?.let { prefs.edit().putString("me", it.toString()).putString("who", who).putLong("at", now).apply() }
        return full
    }

    private const val LIGHT = TubeRules.SITE + "robots.txt"

    /** Main thread only. */
    fun close() { bell.close(); pages.values.forEach { it.close() } }
}

private const val KEEP = 3 * 60_000L

private class TubeReaderPage {
    private val main = Handler(Looper.getMainLooper())
    private val turn = Mutex()
    private var web: WebView? = null
    private var loading: CompletableDeferred<Unit>? = null
    private val away = Runnable { close() }

    suspend fun read(context: Context, what: String, more: String?): TubeMinePage {
        val answer = run(context, TubeMine.page(what), more, TubeMine.SCRIPT + "(" + JSONObject.quote(what) + "," + (more?.let(JSONObject::quote) ?: "null") + ")")
        return withContext(Dispatchers.Default) {
            val problem = JSONObject(answer).optString("error")
            if (problem.isNotEmpty()) throw IOException("YouTube: $problem")
            TubeNext.mine(answer, System.currentTimeMillis())
        }
    }

    /** What [script] says in [page]; [light]: a page without YouTube's own things in it. */
    suspend fun run(context: Context, page: String, more: String?, script: String, light: Boolean = false): String {
        return withContext(Dispatchers.Main) {
            turn.withLock {
                main.removeCallbacks(away)
                try {
                    withTimeout(25_000) {
                        val view = web?.takeIf { more != null } ?: open(context.applicationContext, page, light)
                        ask(view, script)
                    }
                } catch (e: Exception) {
                    // also when you leave the page: the next question starts with a fresh one
                    close()
                    throw if (e is kotlinx.coroutines.TimeoutCancellationException) IOException("YouTube didn't answer") else e
                } finally {
                    main.removeCallbacks(away)
                    if (web != null) main.postDelayed(away, KEEP)
                }
            }
        }
    }

    private suspend fun open(context: Context, page: String, light: Boolean): WebView {
        close()
        val done = CompletableDeferred<Unit>()
        loading = done
        val view = make(context)
        web = view
        view.loadUrl(page)
        // the list is in the page long before the page says it's finished
        while (!done.isCompleted) {
            delay(120)
            if (web !== view) throw IOException("The page closed")
            if (!light && TubeRules.onSite(view.url.orEmpty()) && say(view, "!!(window.ytcfg&&window.ytInitialData)") == "true") return view.also { loading = null }
        }
        done.await()
        return view
    }

    private suspend fun ask(view: WebView, script: String): String {
        view.evaluateJavascript(script, null)
        while (true) {
            delay(150)
            if (web !== view) throw IOException("The page closed")
            val said = say(view, "window.__mugi||null")
            if (said != null && said != "null") return JSONArray("[$said]").getString(0)
        }
    }

    private suspend fun say(view: WebView, words: String): String? =
        suspendCancellableCoroutine { next -> view.evaluateJavascript(words) { if (next.isActive) next.resume(it) } }

    /** Main thread only. */
    fun close() {
        main.removeCallbacks(away)
        loading?.completeExceptionally(IOException("The page closed"))
        loading = null
        web?.let { it.stopLoading(); it.destroy() }
        web = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun make(context: Context) = WebView(context).apply {
        TubeAccount.use(this, player = false)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            blockNetworkImage = true
            mediaPlaybackRequiresUserGesture = true
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val wanted = request.isForMainFrame || (request.url.host.orEmpty().endsWith(".youtube.com") && request.url.path.orEmpty().let { it.startsWith("/youtubei/v1/browse") || it == "/youtubei/v1/notification/get_notification_menu" })
                return if (wanted) null else WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }

            /** Google may look at the sign-in for a moment on the way; anything else isn't followed. */
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                !(TubeRules.onSite(request.url.toString()) || TubeRules.onSignIn(request.url.toString()))

            override fun onPageFinished(view: WebView, url: String?) {
                if (view !== web || url == null) return
                if (TubeRules.onSite(url) && !TubeRules.onSignIn(url)) loading?.complete(Unit)
                // still at Google's page after a while: the sign-in is over
                else loading?.let { l -> main.postDelayed({ if (loading === l && view === web && !TubeRules.onSite(view.url.orEmpty())) l.completeExceptionally(IOException("Signed out")) }, 6_000) }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (view === web && request.isForMainFrame) loading?.completeExceptionally(IOException("YouTube didn't answer"))
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                view.post { if (view === web) close() }
                return true
            }
        }
    }
}
