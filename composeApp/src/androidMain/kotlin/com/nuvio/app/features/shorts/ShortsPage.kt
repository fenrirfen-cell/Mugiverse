package com.nuvio.app.features.shorts

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONTokener

/**
 * One tab of Shorts: a drama site with its own page, player and shield. Pop-ups and jumps to other apps are stopped (with
 * a short note and an "Open it" for when you did want to go), and so are fake alert boxes inside the page ([ShortsGuard]).
 * With "Block all ads" on, ad companies aren't loaded either; off, the site's own video ads still play.
 *
 * It outlives the screen it's shown on for a while ([ShortsTabs]), so it's still at the same second when you come back.
 */
internal class ShortsPage(start: Context, tab: ShortTab) {
    class Note(val title: String, val text: String, val target: String?)

    val id = tab.id
    /** The screen that has this tab, also while another tab is in front; null while Shorts is closed. */
    var screen: ShortsWatchActivity? = null
        private set
    private val context = MutableContextWrapper(start)

    var host by mutableStateOf(ShortsRules.hostOf(tab.url).orEmpty())
        private set
    private val site = tab.site.ifBlank { ShortsRules.siteName(host) }
    val name = ShortsStore.state.value.labelOn(tab.url, site)
    var stopped by mutableIntStateOf(0)
        private set
    var note by mutableStateOf<Note?>(null)
    var lastStopped: Note? = null
        private set
    var loading by mutableIntStateOf(0)
    var failed by mutableStateOf(false)
    var drama by mutableStateOf<ShortDrama?>(null)
        private set
    var gone = false
        private set
    private val main = Handler(Looper.getMainLooper())

    /** Only this page knows the word the guard uses to say "stopped one". */
    private val guardWord = "mugi" + java.util.UUID.randomUUID().toString().filter { it.isLetterOrDigit() }
    private val guardScript = ShortsGuard.script(guardWord)
    val speed = ShortsSpeedControl()
    private var toldFake = false
    /** The drama you really watched here (its video played), not one you only passed by. */
    private var watched = ""
    /** You held a link on the page: what to do with it is asked on the screen. */
    var held by mutableStateOf<String?>(null)
    /** You opened this address yourself and the page isn't there yet: it may still forward to the site's real address. */
    private var arriving = true
    private var pending: Runnable? = null

    val web: ShortsWebView = newWeb()

    // --- in front, behind another tab, and with Shorts closed

    private var resting = false
    /** It was playing when you left it, so it goes on when you come back. */
    private var again = false

    fun attach(to: ShortsWatchActivity) {
        screen = to
        context.baseContext = to
    }

    /** The screen closes. Another one may have taken this page already. */
    fun detach(from: ShortsWatchActivity) {
        if (screen !== from) return
        screen = null
        context.baseContext = from.applicationContext
        (web.parent as? ViewGroup)?.removeView(web)
    }

    fun rest() {
        if (gone || resting) return
        resting = true
        again = speed.playing
        if (speed.playing) speed.toggle()
        // a moment for the page to pause its video itself, so it stays at that second
        main.postDelayed({ if (!gone && resting) web.onPause() }, 300)
    }

    fun wake() {
        if (gone) return
        val was = resting
        resting = false
        web.onResume()
        speed.catchUp()
        if (!was) return
        if (again) main.postDelayed({ if (!gone && !resting && !speed.playing) speed.toggle() }, 250)
        again = false
        noteDrama(web, 300)
    }

    fun destroy() {
        if (gone) return
        gone = true
        main.removeCallbacksAndMessages(null)
        (web.parent as? ViewGroup)?.removeView(web)
        web.stopLoading()
        web.destroy()
        screen = null
    }

    /** Background listening: only the sound of a video that is playing right now goes with you. */
    val listener = object : ShortsListener {
        override val title get() = drama?.let { d -> listOfNotNull(d.title, d.episode).joinToString(" · ") } ?: name
        override val site get() = name
        override val playing get() = speed.playing
        override val maySkip get() = speed.maySkip
        override fun toggle() = speed.toggle()
        override fun skip(seconds: Int) = speed.skip(seconds)
        override fun stopListening() {
            if (gone || !web.listening) return
            if (speed.playing) speed.toggle()
            // a moment for the page to pause its video itself, so it's still at that second when you come back
            main.postDelayed({ if (!gone && web.listening) { web.ordinary(gone = true); web.onPause() } }, 300)
        }
    }

    // --- the page itself

    @SuppressLint("SetJavaScriptEnabled")
    private fun newWeb(): ShortsWebView = ShortsWebView(context).apply {
        // first of all: Shorts has its own cookies, apart from the Library's
        ShortsBrowsing.use(this)
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setBackgroundColor(0xFF12040C.toInt())
        keepScreenOn = true
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            // new windows are reported to us (and stopped) instead of replacing the page
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = false
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        // in every part of the page, the video player included, before its own code runs (older WebViews: main page only)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) runCatching {
            WebViewCompat.addDocumentStartJavaScript(this, ShortsStandIns.popups(guardWord), setOf("*"))
            WebViewCompat.addDocumentStartJavaScript(this, guardScript, setOf("*"))
        }
        speed.listen(this)
        speed.changed = { if (speed.playing) drama?.let { watched = it.title }; ShortsListenService.changed() }
        pullable = { !speed.big && !failed }
        refresh = { reloadPage() }
        setOnLongClickListener {
            val kind = hitTestResult.type
            if (kind != WebView.HitTestResult.SRC_ANCHOR_TYPE && kind != WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) return@setOnLongClickListener false
            requestFocusNodeHref(Handler(Looper.getMainLooper()) { m -> m.data.getString("url")?.takeIf { !gone && ShortsRules.isWeb(it) }?.let { held = it }; true }.obtainMessage())
            true
        }
        webViewClient = Pages()
        webChromeClient = Chrome()
        setDownloadListener { _, _, _, _, _ -> stop("Download stopped", "This site tried to save a file on your phone", null) }
    }

    fun reloadPage() { failed = false; web.reload() }

    /** An address you typed, pasted or picked yourself. */
    fun go(url: String) {
        arriving = true
        failed = false
        web.loadUrl(url)
    }

    /** Tells the tabs where this page is. A drama you watched here stays open when you go on to something else. */
    private fun tell(url: String, d: ShortDrama?) {
        val before = ShortsStore.state.value.tabs.firstOrNull { it.id == id }?.title.orEmpty()
        ShortsStore.atTab(id, url, d, keep = before.isNotEmpty() && before == watched)
        if (d == null || d.title != watched) watched = if (d != null && speed.playing) d.title else ""
    }

    private inner class Pages : WebViewClient() {
        /** Pop-up ad companies are never loaded (called off the main thread). */
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            if (!request.isForMainFrame && !ShortsRules.sameSite(request.url.host, host) &&
                (ShortsGuard.isPopupAdHost(request.url.host) || (ShortsStore.state.value.blocksAdsOn(host) && ShortsGuard.isAdHost(request.url.host)))
            ) {
                val a = ShortsStandIns.answerFor(request.url.toString(), request.requestHeaders.entries.firstOrNull { it.key.equals("Accept", true) }?.value)
                // the page may look at the answer: an ordinary, allowed "OK"
                val from = request.requestHeaders.entries.firstOrNull { it.key.equals("Origin", true) }?.value
                val headers = if (from == null) mapOf("Access-Control-Allow-Origin" to "*") else mapOf("Access-Control-Allow-Origin" to from, "Access-Control-Allow-Credentials" to "true")
                WebResourceResponse(a.mime, "utf-8", 200, "OK", headers, java.io.ByteArrayInputStream(a.text.encodeToByteArray()))
            } else {
                null
            }

        override fun onPageCommitVisible(view: WebView, url: String?) {
            arriving = false
            view.evaluateJavascript(guardScript, null)
            hideAds(view)
        }

        /** Banners and empty ad boxes. */
        private fun hideAds(view: WebView) {
            val at = ShortsRules.hostOf(view.url.orEmpty()) ?: host
            if (!ShortsStore.state.value.blocksAdsOn(at)) return
            view.evaluateJavascript(ShortsGuard.TIDY, null)
            val rules = ShortsGuard.hiding ?: return
            Thread({
                val css = org.json.JSONObject.quote(rules.cssFor(at))
                val js = "(function(){var i='mugi-hide';if(document.getElementById(i)||!document.documentElement)return;var s=document.createElement('style');s.id=i;s.textContent=$css;(document.head||document.documentElement).appendChild(s)})()"
                main.post { if (!gone && web === view && ShortsRules.hostOf(view.url.orEmpty()) == at) view.evaluateJavascript(js, null) }
            }, "shorts-hide").start()
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val to = request.url.toString()
            if (!request.isForMainFrame) {
                // frames (players, ads) load normally, but can't open other apps
                val leaves = !ShortsRules.isWeb(to) && ShortsRules.move(null, to, arriving = false) == ShortsRules.Move.LEAVES_APP
                if (leaves) stop("Stayed in MugiVerse", "This site tried to open another app", null)
                return leaves
            }
            when (ShortsRules.move(view.url, to, arriving = arriving && request.isRedirect)) {
                ShortsRules.Move.LEAVES_APP -> stop("Stayed in MugiVerse", if (isStore(to)) "This site tried to open the Play Store" else "This site tried to open another app", to)
                ShortsRules.Move.OTHER_SITE -> stop("Stayed on $name", "This page tried to send you to ${ShortsRules.hostOf(to)}", to)
                ShortsRules.Move.STAY -> {
                    if (!to.startsWith("http://", true)) return false
                    view.loadUrl("https://" + to.substring(7))
                }
            }
            return true
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            host = ShortsRules.hostOf(view.url.orEmpty()) ?: host
            noteDrama(view, 1_500)
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) { failed = false; speed.newPage() }
        override fun onPageFinished(view: WebView, url: String?) {
            arriving = false
            view.evaluateJavascript(guardScript, null)
            hideAds(view)
            noteDrama(view, 600)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) failed = true
        }

        /** The page crashed on its own (often because the phone needed the memory): never the whole app. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (view === web) main.post { ShortsTabs.crashed(this@ShortsPage) }
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, progress: Int) { loading = progress }
        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
            if (message.message() == guardWord) {
                // said once; after that only the shield's number goes up (some pages try again every few seconds)
                if (toldFake) stopped++ else stop("Fake message stopped", "This page tried to show you a pretend alert or ad box", null)
                toldFake = true
            }
            // a pop-up the page thinks it opened
            message.message().takeIf { it.startsWith("$guardWord|") }?.substringAfter('|')?.let { to ->
                val url = to.takeIf { ShortsRules.isWeb(it) }
                stop("Pop-up stopped", url?.let(ShortsRules::hostOf)?.let { "It wanted to open $it" } ?: "This site tried to open a new window", url)
            }
            return true
        }
        override fun onReceivedTitle(view: WebView, title: String?) = noteDrama(view, 600)
        override fun onPermissionRequest(request: PermissionRequest) = request.deny()
        override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback) = callback.invoke(origin, false, false)

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            // a hidden page only learns where the new window wanted to go; nothing in it is ever shown
            val from = view.url
            val peek = WebView(context)
            var done = false
            fun answer(to: String?) {
                if (done) return
                done = true
                main.post { peek.stopLoading(); peek.destroy() }
                if (gone) return
                if (to != null && ShortsRules.followsNewWindow(from, to, isUserGesture)) web.loadUrl(to)
                else if (to != null && ShortsRules.opensStoreOrApp(to)) stop("Stayed in MugiVerse", if (isStore(to)) "This site tried to open the Play Store" else "This site tried to open another app", to)
                else stop("Pop-up stopped", to?.let(ShortsRules::hostOf)?.let { "It wanted to open $it" } ?: "This site tried to open a new window", to)
            }
            peek.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean { answer(request.url.toString()); return true }
                override fun onPageStarted(v: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                    if (!url.isNullOrBlank() && url != "about:blank") answer(url)
                }
                override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean { answer(null); return true }
            }
            val transport = resultMsg.obj as? WebView.WebViewTransport
            if (transport == null) { peek.destroy(); return false }
            transport.webView = peek
            resultMsg.sendToTarget()
            main.postDelayed({ answer(null) }, 4_000)
            return true
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            val s = screen
            if (s == null || !s.enterFullscreen(this@ShortsPage, view, callback)) callback.onCustomViewHidden()
        }

        override fun onHideCustomView() { screen?.leaveFullscreen() }
    }

    private fun isStore(url: String) = url.startsWith("market:", true) || "play.google.com" in url || "com.android.vending" in url

    private fun stop(title: String, text: String, target: String?) {
        stopped++
        // quiet (owner, Dec 22): one note ever, then only the number on the shield goes up
        val first = !ShortsStore.state.value.knowsShield
        // no "Open it" for a known ad or scam address
        lastStopped = Note(title, if (first) "$text. From now on, look in the three dots to see this." else text, target?.takeUnless { ShortsRules.isWeb(it) && ShortsGuard.isPopupAdHost(ShortsRules.hostOf(it)) })
        if (first) {
            note = lastStopped
            ShortsStore.shieldExplained()
        }
    }

    /** Only from your own tap on "Open it". */
    fun openStopped(target: String) {
        note = null
        if (ShortsRules.isWeb(target) && !ShortsRules.opensStoreOrApp(target)) {
            if (ShortsRules.checkLink(target) is ShortsRules.LinkCheck.Ok) {
                arriving = true
                web.loadUrl("https://" + target.substringAfter("://"))
            }
            else Toast.makeText(context, "That link doesn't look safe", Toast.LENGTH_SHORT).show()
            return
        }
        val opened = runCatching {
            val i = if (target.startsWith("intent:", true)) Intent.parseUri(target, Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW, Uri.parse(target))
            // a page may only reach screens that other apps offer to browsers
            i.addCategory(Intent.CATEGORY_BROWSABLE)
            i.component = null
            i.selector = null
            i.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            context.startActivity(i)
        }.isSuccess
        if (!opened) Toast.makeText(context, "No app on this phone opens that", Toast.LENGTH_SHORT).show()
    }

    /** Notes the drama you're on (its name, episode and picture) a moment after the page settles. */
    private fun noteDrama(view: WebView, afterMs: Long) {
        pending?.let(main::removeCallbacks)
        val job = Runnable {
            val url = view.url ?: return@Runnable
            if (gone || failed || view !== web) { drama = null; return@Runnable }
            if (!ShortsRules.isDramaPage(url)) { drama = null; tell(url, null); return@Runnable }
            val title = view.title.orEmpty()
            view.evaluateJavascript(PICTURE) { result ->
                if (gone || view.url != url) return@evaluateJavascript
                val picture = runCatching { JSONTokener(result).nextValue() as? String }.getOrNull()?.takeIf { it.startsWith("https://") && it.length < 1_000 }
                val d = ShortDrama(url = url, title = ShortsRules.cleanTitle(title, site), site = site, episode = ShortsRules.episodeOf(title), image = picture)
                drama = d
                tell(url, d)
                // only what you're looking at goes on the Resume card
                if (screen?.shows(this) == true) ShortsStore.opened(d)
                ShortsListenService.changed()
            }
        }
        pending = job
        main.postDelayed(job, afterMs)
    }

    private companion object {
        const val PICTURE = "(function(){var m=document.querySelector('meta[property=\"og:image\"],meta[name=\"og:image\"],meta[name=\"twitter:image\"]');return m?m.content:''})()"
    }
}
