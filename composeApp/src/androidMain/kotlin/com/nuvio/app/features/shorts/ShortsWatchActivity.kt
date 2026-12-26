package com.nuvio.app.features.shorts

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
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
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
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

/**
 * The Shorts screen: a tab for every drama you have open (owner, Dec 23), one of them in front. Only that one plays; the
 * others wait at the second you left them. The pages themselves are [ShortsPage]s.
 */
class ShortsWatchActivity : ComponentActivity() {
    private var page by mutableStateOf<ShortsPage?>(null)
    private var choosing by mutableStateOf(false)
    private var addressing by mutableStateOf(false)
    private var adding by mutableStateOf(false)
    /** The list of tabs, from the number over a full screen video. */
    private var listing by mutableStateOf(false)
    private var fullscreen by mutableStateOf<View?>(null)
    private var fullscreenDone: WebChromeClient.CustomViewCallback? = null
    private var crashedAt = 0L
    /** The three dots are open; and how often the bars at the top were touched. */
    private var topMenu by mutableStateOf(false)
    private var topTouched by androidx.compose.runtime.mutableIntStateOf(0)

    internal fun shows(p: ShortsPage) = page === p

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(URL).orEmpty()
        if (!ShortsBridge.available || ShortsRules.checkLink(url) !is ShortsRules.LinkCheck.Ok) { finish(); return }
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
        ShortsStore.ensureLoaded()
        ShortsLists.prepare(this)
        // Android made this screen again (it needed the memory): the tab you were on, not the one you started with
        val tab = ShortsStore.state.value.tabInFront?.takeIf { savedInstanceState != null }
            ?: ShortsStore.openTab(url, intent.getStringExtra(SITE)?.takeIf { it.isNotBlank() } ?: ShortsRules.siteName(ShortsRules.hostOf(url).orEmpty()))
        if (!show(tab)) return
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val w = page?.web
                when {
                    fullscreen != null -> leaveFullscreen()
                    page?.held != null -> page?.held = null
                    addressing -> addressing = false
                    adding -> adding = false
                    choosing -> choosing = false
                    listing -> listing = false
                    page?.speed?.big == true -> page?.speed?.leaveBig()
                    w != null && w.canGoBack() -> w.goBack()
                    else -> finish()
                }
            }
        })
        setContent { page?.let { Screen(it) } }
    }

    /** Puts [tab] in front; the one before it pauses where it is. */
    private fun show(tab: ShortTab): Boolean {
        choosing = false
        listing = false
        addressing = false
        adding = false
        page?.held = null
        val before = page
        if (before?.id == tab.id && !before.gone) return true
        leaveFullscreen()
        before?.rest()
        val next = runCatching { ShortsTabs.page(this, tab) }.getOrNull()
        if (next == null) {
            Toast.makeText(this, "Android System WebView is missing or updating. Try again in a moment.", Toast.LENGTH_LONG).show()
            finish()
            return false
        }
        ShortsStore.switchTab(tab.id)
        page = next
        next.wake()
        return true
    }

    /** A site or drama in a tab of its own. */
    private fun open(url: String, site: String) {
        val tab = ShortsStore.openTab(url, site)
        // it can be a tab that was open already, on another page of that site
        if (show(tab) && tab.url != url && tab.title.isEmpty()) page?.go(url)
    }

    /** An address you typed or pasted: on this site in the same tab, anywhere else in a new one. Says what's wrong with it, if anything. */
    private fun goTo(text: String): String? = when (val link = ShortsRules.checkLink(text)) {
        is ShortsRules.LinkCheck.Stop -> link.reason
        is ShortsRules.LinkCheck.Ok -> {
            val here = page
            addressing = false
            if (here != null && ShortsRules.sameSite(here.host, link.host)) here.go(link.url) else open(link.url, link.name)
            null
        }
    }

    private fun copy(text: String) {
        (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Address", text))
        // newer phones show it themselves
        if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
    }

    private fun pasted(): String =
        runCatching { (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim() }.getOrNull().orEmpty().take(2_000)

    private fun close(tab: ShortTab) {
        val front = page?.id == tab.id
        ShortsStore.closeTab(tab.id)
        val next = ShortsStore.state.value.tabInFront
        if (next == null) finish() else if (front) show(next)
        // after the picture of it has left the screen
        window.decorView.postDelayed({ ShortsTabs.close(tab.id) }, 100)
    }

    /** The page in front, or one behind it, stopped working. */
    internal fun pageGone(p: ShortsPage) {
        if (isFinishing || page !== p) return
        val now = SystemClock.elapsedRealtime()
        val tab = ShortsStore.state.value.tabs.firstOrNull { it.id == p.id }
        if (tab == null || now - crashedAt < 20_000) {
            Toast.makeText(this, "${p.name} stopped working. Open it again to resume.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        crashedAt = now
        show(tab)
    }

    internal fun enterFullscreen(p: ShortsPage, view: View, callback: WebChromeClient.CustomViewCallback): Boolean {
        if (page !== p || fullscreen != null) return false
        fullscreen = view
        fullscreenDone = callback
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        return true
    }

    internal fun leaveFullscreen() {
        if (fullscreen == null) return
        fullscreen = null
        val callback = fullscreenDone
        fullscreenDone = null
        if (page?.speed?.big != true) WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        runCatching { callback?.onCustomViewHidden() }
    }

    /** Home: the top of your Shorts page, which is right behind this screen. */
    private fun goHome() {
        com.nuvio.app.mugi.MugiWorlds.show(com.nuvio.app.mugi.MugiWorld.SHORTS)
        ShortsNav.page.value = ShortsNav.Page.HOME
        ShortsNav.toTop.value++
        finish()
    }

    override fun onPause() {
        val p = page
        when {
            p == null || p.gone -> Unit
            // back to the Shorts page: this tab waits with the others
            isFinishing -> p.rest()
            p.speed.playing && ShortsStore.state.value.listenAway && ShortsListenService.start(this, p.listener) -> {
                // a full screen video is a window of its own, and that one would stop
                leaveFullscreen()
                p.web.keepPlaying()
            }
            else -> p.web.onPause()
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        val p = page?.takeUnless { it.gone } ?: return
        ShortsListenService.stop(this, p.listener)
        p.web.ordinary(gone = false)
        p.web.onResume()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // leaving the app (UI_HIDDEN, BACKGROUND) alone is no reason to lose your place
        if (level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW || level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE) page?.let { ShortsTabs.sleepOthers(it.id) }
    }

    override fun onDestroy() {
        page?.let { ShortsListenService.stop(this, it.listener) }
        fullscreen = null
        ShortsTabs.leave(this)
        super.onDestroy()
    }

    @Composable
    private fun Screen(page: ShortsPage) {
        val data by ShortsStore.state.collectAsState()
        val d = page.drama
        val view = page.web
        // a playing video fills the screen: the page lies under everything, and the bars come over it when you tap
        val big = page.speed.big && !page.failed && fullscreen == null
        val density = LocalDensity.current
        var barsTall by remember { mutableStateOf(112.dp) }
        // the picture makes room for our buttons where they couldn't go into the site's own row
        var strip by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        val speed = page.speed
        val up by androidx.compose.animation.core.animateIntAsState(if (speed.here && speed.shown && speed.bar != 2 && (big || fullscreen != null)) strip else 0, label = "up")
        // over a full screen video the bars at the top leave by themselves, also while it's paused (owner, Dec 24); a tap
        // on the video brings them back, touching them keeps them
        var top by remember { mutableStateOf(false) }
        LaunchedEffect(page, big, page.speed.shown, page.speed.taps, topTouched, topMenu) {
            top = page.speed.shown || topMenu
            if (top && !topMenu) { kotlinx.coroutines.delay(4_000); top = false }
        }
        LaunchedEffect(big, fullscreen != null) {
            if (fullscreen != null) return@LaunchedEffect
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (big) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
            }
        }
        Box(Modifier.fillMaxSize().background(if (big) Color.Black else Color(0xFF12040C))) {
            Box(if (big) Modifier.fillMaxSize() else Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(top = barsTall)) {
                Box(Modifier.fillMaxSize()) {
                    key(page) { AndroidView(factory = { view.also { (it.parent as? ViewGroup)?.removeView(it) } }, modifier = Modifier.fillMaxSize().offset { androidx.compose.ui.unit.IntOffset(0, -up) }) }
                    if (page.failed) Column(
                        Modifier.fillMaxSize().background(Color(0xFF12040C)).padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text("${page.name} didn't load", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(6.dp))
                        Text("Check your connection, then try again.", color = Color(0xFFDDCBD5), fontSize = 15.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(18.dp))
                        RosePill("Try again", null, { page.failed = false; view.reload() })
                    }
                    if (fullscreen == null && !page.failed) key(page) { ShortsSpeedLayer(page.speed, wide = false) { strip = it } }
                    if (fullscreen == null) PullToRefresh(view, Modifier.align(Alignment.TopCenter))
                    StoppedNote(page, Modifier.align(Alignment.BottomCenter))
                    // only while a timer is on: this page has no menu that comes and goes
                    if (fullscreen == null) com.nuvio.app.mugi.timer.MugiTimerFloat(menuVisible = false, reading = false)
                }
            }
            AnimatedVisibility(visible = !big || top, enter = fadeIn(), exit = fadeOut()) {
                Column(
                    Modifier.fillMaxWidth().then(if (big) Modifier.background(Brush.verticalGradient(listOf(Color(0xD9000000), Color(0x99000000), Color.Transparent))).displayCutoutPadding().padding(bottom = 24.dp) else Modifier.statusBarsPadding())
                        .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial); topTouched++ } } }
                        .onSizeChanged { if (!big) barsTall = with(density) { it.height.toDp() } },
                ) {
                    if (big) VideoRow(data, d, page)
                    else {
                        TopRow(saved = data.isSaved(d), canSave = d != null, onSave = { d?.let(ShortsStore::toggleSaved) }, page = page)
                        ShortsTabStrip(data, page.id, { show(it) }, ::close) { choosing = true }
                    }
                    Box(Modifier.fillMaxWidth().height(2.dp)) {
                        if (page.loading in 1..99) Box(Modifier.fillMaxWidth(page.loading / 100f).fillMaxHeight().background(ShortsColors.Rose))
                    }
                }
            }
            fullscreen?.let { v ->
                AndroidView(
                    factory = { v.also { (it.parent as? ViewGroup)?.removeView(it) } },
                    modifier = Modifier.fillMaxSize().background(Color.Black).offset { androidx.compose.ui.unit.IntOffset(0, -up) },
                )
                ShortsSpeedLayer(page.speed, wide = true, onSmall = { page.speed.leaveForGood(); leaveFullscreen() }) { strip = it }
            }
            ShortsOpenAnother(data, choosing, onOpen = { url, site -> show(ShortsStore.openTab(url, site)) }, onAdd = { choosing = false; adding = true }) { choosing = false }
            ShortsSheet(listing, { listing = false }) { ShortsTabList(data, page.id, { show(it) }, ::close) { listing = false; choosing = true } }
            ShortsSheet(adding, { adding = false }) { AddSiteForm(onAdded = { url, name -> open(url, name) }) { adding = false } }
            ShortsSheet(addressing, { addressing = false }) { ShortsAddress(view.url.orEmpty().ifEmpty { "https://${page.host}" }, ::copy, ::pasted, ::goTo) }
            ShortsSheet(page.held != null, { page.held = null }) {
                var last by remember { mutableStateOf("") }
                page.held?.let { last = it }
                val link = ShortsRules.checkLink(last)
                ShortsHeld(
                    last,
                    onOpen = if (link is ShortsRules.LinkCheck.Ok && !ShortsGuard.isPopupAdHost(link.host) && !ShortsRules.opensStoreOrApp(link.url)) ({
                        page.held = null
                        open(link.url, if (ShortsRules.sameSite(link.host, page.host)) data.tabs.firstOrNull { it.id == page.id }?.site ?: link.name else link.name)
                    }) else null,
                    onCopy = { page.held = null; copy(last) },
                )
            }
        }
    }

    /** Over a full screen video: one slim row without a box, as little over the picture as can be (owner's pick "A", Dec 26). */
    @Composable
    private fun VideoRow(data: ShortsData, d: ShortDrama?, page: ShortsPage) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BarIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to Shorts") { finish() }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(d?.title ?: page.name, color = Color.White, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (d == null) page.host else listOfNotNull(d.episode, page.name).joinToString(" \u00b7 "), color = Color(0xFFE0E0E0), fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (d != null) data.isSaved(d).let { saved ->
                BarIcon(if (saved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder, if (saved) "Remove from Saved" else "Save this drama", if (saved) ShortsColors.Rose else Color.White) { ShortsStore.toggleSaved(d) }
            }
            val open = data.tabs.size
            Box(
                Modifier.size(width = 43.dp, height = 48.dp).clip(CircleShape).clickable(role = Role.Button) { listing = true }.semantics(mergeDescendants = true) { contentDescription = if (open == 1) "1 open tab" else "$open open tabs" },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(22.dp).border(2.dp, Color.White, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                    Text("$open", color = Color.White, fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
            MoreMenu(data, page, all = true)
        }
    }

    @Composable
    private fun TopRow(saved: Boolean, canSave: Boolean, onSave: () -> Unit, page: ShortsPage) {
        val view = page.web
        val host = page.host
        val data by ShortsStore.state.collectAsState()
        val shape = RoundedCornerShape(50)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp).clip(shape).background(Color(0xFF2A1424)).border(1.dp, Color(0x33FFFFFF), shape).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to Shorts") { finish() }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Copy, paste or change the address") { addressing = true }.padding(vertical = 6.dp)) {
                Text(page.name, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(host, color = Color(0xFFCDBBC6), fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (page.stopped > 0) Row(
                Modifier.heightIn(min = 40.dp).clip(shape).background(Color(0x2BFF9DB4))
                    .clickable(role = Role.Button) { page.note = if (page.note == null) page.lastStopped else null }
                    .padding(horizontal = 12.dp)
                    .semantics { contentDescription = "${page.stopped} pop-ups and jumps stopped. Show the last one" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(Icons.Outlined.Shield, null, tint = ShortsColors.Rose, modifier = Modifier.size(18.dp))
                Text("${page.stopped}", color = ShortsColors.Rose, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            if (canSave) BarIcon(if (saved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder, if (saved) "Remove from Saved" else "Save this drama", if (saved) ShortsColors.Rose else Color.White, onSave)
            BarIcon(Icons.Rounded.Home, "Shorts home") { goHome() }
            // while the page loads it's a stop button, like in a browser
            val busy = page.loading in 1..99
            BarIcon(if (busy) Icons.Rounded.Close else Icons.Rounded.Refresh, if (busy) "Stop loading" else "Refresh the page") {
                if (busy) { view.stopLoading(); page.loading = 100 } else page.reloadPage()
            }
            MoreMenu(data, page)
        }
    }

    /** The three dots. [all]: also what has no button of its own over a full screen video. */
    @Composable
    private fun MoreMenu(data: ShortsData, page: ShortsPage, all: Boolean = false) {
        val view = page.web
        val host = page.host
        Box {
            BarIcon(Icons.Rounded.MoreVert, "More") { topMenu = true }
            DropdownMenu(expanded = topMenu, onDismissRequest = { topMenu = false }, containerColor = ShortsColors.Panel) {
                if (all) {
                    DropdownMenuItem(text = { Text("Shorts home", color = Color.White) }, onClick = { topMenu = false; goHome() })
                    DropdownMenuItem(text = { Text("Refresh", color = Color.White) }, onClick = { topMenu = false; page.reloadPage() })
                    DropdownMenuItem(text = { Text("Address", color = Color.White) }, onClick = { topMenu = false; addressing = true })
                    if (page.stopped > 0) DropdownMenuItem(text = { Text(if (page.stopped == 1) "1 pop-up stopped: show it" else "${page.stopped} pop-ups stopped: show the last", color = Color.White) }, onClick = { topMenu = false; page.note = page.lastStopped })
                }
                if (data.blockAds) {
                    val blocked = data.blocksAdsOn(host)
                    DropdownMenuItem(text = { Text(if (blocked) "Video won't play? Allow ads here" else "Block ads here again", color = Color.White) }, onClick = {
                        topMenu = false
                        ShortsStore.allowAdsOn(host, blocked)
                        view.reload()
                    })
                }
                DropdownMenuItem(text = { Text(if (data.listenAway) "Background listening: on" else "Background listening: off", color = Color.White) }, onClick = {
                    topMenu = false
                    ShortsStore.listenAway(!data.listenAway)
                })
                DropdownMenuItem(text = { Text("Open in browser", color = Color.White) }, onClick = {
                    topMenu = false
                    view.url?.takeIf(ShortsRules::isWeb)?.let { u -> runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } }
                })
            }
        }
    }

    /** The circle that comes down with your finger. */
    @Composable
    private fun PullToRefresh(web: ShortsWebView, modifier: Modifier) {
        val pull = web.pull
        if (pull <= 0f) return
        val ready = pull >= 1f
        Box(
            modifier.graphicsLayer { translationY = (pull * 84f - 52f).dp.toPx(); alpha = (pull * 2f).coerceAtMost(1f); rotationZ = pull * 270f }
                .size(48.dp).clip(CircleShape).background(if (ready) ShortsColors.Rose else Color(0xFF3A1628)).border(1.dp, Color(0x55FF9DB4), CircleShape)
                .semantics { contentDescription = if (ready) "Let go to refresh" else "Pull to refresh" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Refresh, null, tint = if (ready) ShortsColors.Ink else ShortsColors.Rose, modifier = Modifier.size(26.dp)) }
    }

    @Composable
    private fun BarIcon(icon: ImageVector, label: String, tint: Color = Color.White, onClick: () -> Unit) {
        Box(
            Modifier.size(width = 43.dp, height = 48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = tint, modifier = Modifier.size(23.dp)) }
    }

    @Composable
    private fun StoppedNote(page: ShortsPage, modifier: Modifier) {
        val current = page.note
        var last by remember(page) { mutableStateOf<ShortsPage.Note?>(null) }
        if (current != null) last = current
        LaunchedEffect(current) {
            if (current != null) {
                kotlinx.coroutines.delay(5_000)
                if (page.note === current) page.note = null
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
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Open it") { page.openStopped(n.target) }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Open it", color = ShortsColors.Rose, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }

    companion object {
        const val URL = "url"
        const val SITE = "site"
    }
}
