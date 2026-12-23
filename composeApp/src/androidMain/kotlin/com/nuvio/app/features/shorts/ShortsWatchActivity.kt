package com.nuvio.app.features.shorts

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONTokener

/**
 * A drama site, playing inside MugiVerse. Pop-ups and jumps to other apps are stopped (with a short note and an
 * "Open it" for when you did want to go), and so are fake alert boxes inside the page ([ShortsGuard]). With "Block all ads"
 * on, ad companies aren't loaded either; off, the site's own video ads still play.
 */
class ShortsWatchActivity : ComponentActivity() {
    private class Note(val title: String, val text: String, val target: String?)

    private var web: ShortsWebView? = null
    private var site = ""
    private var name by mutableStateOf("")
    private var host by mutableStateOf("")
    private var stopped by mutableIntStateOf(0)
    private var note by mutableStateOf<Note?>(null)
    private var lastStopped: Note? = null
    private var loading by mutableIntStateOf(0)
    private var failed by mutableStateOf(false)
    private var drama by mutableStateOf<ShortDrama?>(null)
    private var fullscreen by mutableStateOf<View?>(null)
    private var fullscreenDone: WebChromeClient.CustomViewCallback? = null
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(URL).orEmpty()
        if (!ShortsBridge.available || ShortsRules.checkLink(url) !is ShortsRules.LinkCheck.Ok) { finish(); return }
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
        ShortsStore.ensureLoaded()
        ShortsLists.prepare(this)
        host = ShortsRules.hostOf(url).orEmpty()
        site = intent.getStringExtra(SITE)?.takeIf { it.isNotBlank() } ?: ShortsRules.siteName(host)
        name = site
        val view = runCatching { newWeb() }.getOrNull()
        if (view == null) {
            Toast.makeText(this, "Android System WebView is missing or updating. Try again in a moment.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        web = view
        if (savedInstanceState == null || view.restoreState(savedInstanceState) == null) view.loadUrl(url)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val w = web
                when {
                    fullscreen != null -> leaveFullscreen()
                    w != null && w.canGoBack() -> w.goBack()
                    else -> finish()
                }
            }
        })
        setContent { Screen(view) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun newWeb(): ShortsWebView = ShortsWebView(this).apply {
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
        speed.changed = { ShortsListenService.changed() }
        webViewClient = Pages()
        webChromeClient = Chrome()
        setDownloadListener { _, _, _, _, _ -> stop("Download stopped", "This site tried to save a file on your phone", null) }
    }

    /** Only this screen knows the word the guard uses to say "stopped one". */
    private val guardWord = "mugi" + java.util.UUID.randomUUID().toString().filter { it.isLetterOrDigit() }
    private val speed = ShortsSpeedControl()
    private var toldFake = false
    /** You opened this address yourself and the page isn't there yet: it may still forward to the site's real address. */
    private var arriving = true
    private val guardScript = ShortsGuard.script(guardWord)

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
                main.post { if (!isFinishing && web === view && ShortsRules.hostOf(view.url.orEmpty()) == at) view.evaluateJavascript(js, null) }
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

        /** The page crashed on its own: close this screen, never the whole app. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (view === web) {
                Toast.makeText(this@ShortsWatchActivity, "$name stopped working. Open it again to carry on.", Toast.LENGTH_LONG).show()
                finish()
            }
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
            val peek = WebView(this@ShortsWatchActivity)
            var done = false
            fun answer(to: String?) {
                if (done) return
                done = true
                main.post { peek.stopLoading(); peek.destroy() }
                if (isFinishing) return
                if (to != null && ShortsRules.followsNewWindow(from, to, isUserGesture)) web?.loadUrl(to)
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
            if (fullscreen != null) { callback.onCustomViewHidden(); return }
            fullscreen = view
            fullscreenDone = callback
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }

        override fun onHideCustomView() = leaveFullscreen()
    }

    private fun leaveFullscreen() {
        if (fullscreen == null) return
        fullscreen = null
        val callback = fullscreenDone
        fullscreenDone = null
        WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        runCatching { callback?.onCustomViewHidden() }
    }

    private fun isStore(url: String) = url.startsWith("market:", true) || "play.google.com" in url || "com.android.vending" in url

    private fun stop(title: String, text: String, target: String?) {
        stopped++
        // quiet (owner, Dec 22): one note ever, then only the number on the shield goes up
        val first = !ShortsStore.state.value.knowsShield
        // no "Open it" for a known ad or scam address
        lastStopped = Note(title, if (first) "$text. From now on, tap the shield to see this." else text, target?.takeUnless { ShortsRules.isWeb(it) && ShortsGuard.isPopupAdHost(ShortsRules.hostOf(it)) })
        if (first) {
            note = lastStopped
            ShortsStore.shieldExplained()
        }
    }

    /** The site's own front page. */
    private fun goHome(view: WebView) {
        val to = ShortsStore.state.value.homeOf(host) ?: return
        failed = false
        // it may forward to its real address, like when you open the site from Shorts
        arriving = true
        view.loadUrl(to)
    }

    /** Only from your own tap on "Open it". */
    private fun openStopped(target: String) {
        note = null
        val w = web
        if (ShortsRules.isWeb(target) && !ShortsRules.opensStoreOrApp(target)) {
            if (ShortsRules.checkLink(target) is ShortsRules.LinkCheck.Ok) {
                arriving = true
                w?.loadUrl("https://" + target.substringAfter("://"))
            }
            else Toast.makeText(this, "That link doesn't look safe", Toast.LENGTH_SHORT).show()
            return
        }
        val opened = runCatching {
            val i = if (target.startsWith("intent:", true)) Intent.parseUri(target, Intent.URI_INTENT_SCHEME) else Intent(Intent.ACTION_VIEW, Uri.parse(target))
            // a page may only reach screens that other apps offer to browsers
            i.addCategory(Intent.CATEGORY_BROWSABLE)
            i.component = null
            i.selector = null
            i.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            startActivity(i)
        }.isSuccess
        if (!opened) Toast.makeText(this, "No app on this phone opens that", Toast.LENGTH_SHORT).show()
    }

    private var pending: Runnable? = null

    /** Notes the drama you're on (its name, episode and picture) a moment after the page settles. */
    private fun noteDrama(view: WebView, afterMs: Long) {
        pending?.let(main::removeCallbacks)
        val job = Runnable {
            val url = view.url ?: return@Runnable
            if (isFinishing || failed || view !== web || !ShortsRules.isDramaPage(url)) { drama = null; return@Runnable }
            val title = view.title.orEmpty()
            view.evaluateJavascript(PICTURE) { result ->
                if (isFinishing || view.url != url) return@evaluateJavascript
                val picture = runCatching { JSONTokener(result).nextValue() as? String }.getOrNull()?.takeIf { it.startsWith("https://") && it.length < 1_000 }
                val d = ShortDrama(url = url, title = ShortsRules.cleanTitle(title, site), site = site, episode = ShortsRules.episodeOf(title), image = picture)
                drama = d
                ShortsStore.opened(d)
                ShortsListenService.changed()
            }
        }
        pending = job
        main.postDelayed(job, afterMs)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web?.saveState(outState)
    }

    /** Background listening: only the sound of a video that is playing right now goes with you. */
    private val listener = object : ShortsListener {
        override val title get() = drama?.let { d -> listOfNotNull(d.title, d.episode).joinToString(" · ") } ?: name
        override val site get() = name
        override val playing get() = speed.playing
        override val maySkip get() = speed.maySkip
        override fun toggle() = speed.toggle()
        override fun skip(seconds: Int) = speed.skip(seconds)
        override fun stopListening() {
            val w = web ?: return
            if (!w.listening) return
            if (speed.playing) speed.toggle()
            // a moment for the page to pause its video itself, so it's still at that second when you come back
            main.postDelayed({ if (web === w && w.listening) { w.ordinary(gone = true); w.onPause() } }, 300)
        }
    }

    override fun onPause() {
        val w = web
        if (w != null && !isFinishing && speed.playing && ShortsStore.state.value.listenAway && ShortsListenService.start(this, listener)) {
            // a full screen video is a window of its own, and that one would stop
            leaveFullscreen()
            w.keepPlaying()
        } else {
            w?.onPause()
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        ShortsListenService.stop(this, listener)
        web?.ordinary(gone = false)
        web?.onResume()
    }

    override fun onDestroy() {
        ShortsListenService.stop(this, listener)
        main.removeCallbacksAndMessages(null)
        fullscreen = null
        web?.let { w -> (w.parent as? ViewGroup)?.removeView(w); w.stopLoading(); w.destroy() }
        web = null
        super.onDestroy()
    }

    @Composable
    private fun Screen(view: WebView) {
        val data by ShortsStore.state.collectAsState()
        val d = drama
        Box(Modifier.fillMaxSize().background(Color(0xFF12040C))) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                TopRow(saved = data.isSaved(d), canSave = d != null, onSave = { d?.let(ShortsStore::toggleSaved) }, view = view)
                Box(Modifier.fillMaxWidth().height(2.dp)) {
                    if (loading in 1..99) Box(Modifier.fillMaxWidth(loading / 100f).fillMaxHeight().background(ShortsColors.Rose))
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
                    if (failed) Column(
                        Modifier.fillMaxSize().background(Color(0xFF12040C)).padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text("$name didn't load", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(6.dp))
                        Text("Check your connection, then try again.", color = Color(0xFFDDCBD5), fontSize = 15.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(18.dp))
                        RosePill("Try again", null, { failed = false; view.reload() })
                    }
                    if (fullscreen == null && !failed) ShortsSpeedLayer(speed, wide = false)
                    StoppedNote(Modifier.align(Alignment.BottomCenter))
                    // only while a timer is on: this page has no menu that comes and goes
                    if (fullscreen == null) com.nuvio.app.mugi.timer.MugiTimerFloat(menuVisible = false, reading = false)
                }
            }
            fullscreen?.let { v ->
                AndroidView(
                    factory = { v.also { (it.parent as? ViewGroup)?.removeView(it) } },
                    modifier = Modifier.fillMaxSize().background(Color.Black),
                )
                ShortsSpeedLayer(speed, wide = true)
            }
        }
    }

    @Composable
    private fun TopRow(saved: Boolean, canSave: Boolean, onSave: () -> Unit, view: WebView) {
        var menu by remember { mutableStateOf(false) }
        val data by ShortsStore.state.collectAsState()
        val shape = RoundedCornerShape(50)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp).clip(shape).background(Color(0xFF2A1424)).border(1.dp, Color(0x33FFFFFF), shape).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to Shorts") { finish() }
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(name, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(host, color = Color(0xFFCDBBC6), fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (stopped > 0) Row(
                Modifier.heightIn(min = 40.dp).clip(shape).background(Color(0x2BFF9DB4))
                    .clickable(role = Role.Button) { note = if (note == null) lastStopped else null }
                    .padding(horizontal = 12.dp)
                    .semantics { contentDescription = "$stopped pop-ups and jumps stopped. Show the last one" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(Icons.Outlined.Shield, null, tint = ShortsColors.Rose, modifier = Modifier.size(18.dp))
                Text("$stopped", color = ShortsColors.Rose, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            if (canSave) BarIcon(if (saved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder, if (saved) "Remove from Saved" else "Save this drama", if (saved) ShortsColors.Rose else Color.White, onSave)
            BarIcon(Icons.Rounded.Home, "Home page of $name") { goHome(view) }
            // while the page loads it's a stop button, like in a browser
            val busy = loading in 1..99
            BarIcon(if (busy) Icons.Rounded.Close else Icons.Rounded.Refresh, if (busy) "Stop loading" else "Refresh the page") {
                if (busy) { view.stopLoading(); loading = 100 } else { failed = false; view.reload() }
            }
            Box {
                BarIcon(Icons.Rounded.MoreVert, "More") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = ShortsColors.Panel) {
                    if (data.blockAds) {
                        val blocked = data.blocksAdsOn(host)
                        DropdownMenuItem(text = { Text(if (blocked) "Video won't play? Allow ads here" else "Block ads here again", color = Color.White) }, onClick = {
                            menu = false
                            ShortsStore.allowAdsOn(host, blocked)
                            view.reload()
                        })
                    }
                    DropdownMenuItem(text = { Text(if (data.listenAway) "Background listening: on" else "Background listening: off", color = Color.White) }, onClick = {
                        menu = false
                        ShortsStore.listenAway(!data.listenAway)
                    })
                    DropdownMenuItem(text = { Text("Open in browser", color = Color.White) }, onClick = {
                        menu = false
                        view.url?.takeIf(ShortsRules::isWeb)?.let { u -> runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } }
                    })
                }
            }
        }
    }

    @Composable
    private fun BarIcon(icon: ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) {
        Box(
            Modifier.size(width = 43.dp, height = 48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = tint, modifier = Modifier.size(23.dp)) }
    }

    @Composable
    private fun StoppedNote(modifier: Modifier) {
        val current = note
        var last by remember { mutableStateOf<Note?>(null) }
        if (current != null) last = current
        LaunchedEffect(current) {
            if (current != null) {
                kotlinx.coroutines.delay(5_000)
                if (note === current) note = null
            }
        }
        AnimatedVisibility(visible = current != null, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }, modifier = modifier) {
            val n = last ?: return@AnimatedVisibility
            val shape = RoundedCornerShape(24.dp)
            Row(
                Modifier.padding(12.dp).fillMaxWidth().heightIn(min = 68.dp).clip(shape).background(Color(0xFA3A1628)).border(1.dp, Color(0x55FF9DB4), shape)
                    .padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                Icon(Icons.Outlined.Shield, null, tint = ShortsColors.Rose, modifier = Modifier.size(25.dp))
                Column(Modifier.weight(1f)) {
                    Text(n.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(n.text, color = Color(0xFFDDCBD5), fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (n.target != null) Box(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Open it") { openStopped(n.target) }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Open it", color = ShortsColors.Rose, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }

    companion object {
        const val URL = "url"
        const val SITE = "site"
        private const val PICTURE = "(function(){var m=document.querySelector('meta[property=\"og:image\"],meta[name=\"og:image\"],meta[name=\"twitter:image\"]');return m?m.content:''})()"
    }
}
