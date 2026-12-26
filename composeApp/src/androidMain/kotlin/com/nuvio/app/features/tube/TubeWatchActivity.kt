package com.nuvio.app.features.tube

import android.animation.ValueAnimator
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import com.nuvio.app.mugi.goToWorld
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nuvio.app.features.shorts.ShortsListenService
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** Watching a video in Tube (owner-approved mockup "Tube: watching", Dec 23). */
class TubeWatchActivity : ComponentActivity() {
    private var player by mutableStateOf<TubePlayer?>(null)
    private var small by mutableStateOf(false)
    private var full by mutableStateOf<View?>(null)
    private var fullDone: WebChromeClient.CustomViewCallback? = null
    /** "Up next" as it was last on the screen. */
    private var line: List<TubeVideo> = emptyList()

    /** What plays by itself when this video is over. With the screen off the list isn't drawn again, so it goes on from its place in it. */
    private fun after(): TubeVideo? = player?.video.let { v -> TubeRules.after(v, line) }

    private var sheet by mutableStateOf<Sheet?>(null)

    private enum class Sheet { COMMENTS, PARTS }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val video = read(savedInstanceState?.getString(VIDEO) ?: intent.getStringExtra(VIDEO))
        if (video == null || !TubeBridge.available) { finish(); return }
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
        TubeStore.ensureLoaded()
        TubeFeed.ensureLoaded()
        // you picked a video while another one was in the small window: this one takes its place
        current?.get()?.takeIf { it !== this && it.inSmall }?.let { it.player?.keep(); it.finish() }
        current = java.lang.ref.WeakReference(this)
        player = runCatching { TubePlayer(this, video, TubeStore.state.value.positionOf(video.id), screen) }.getOrNull()
        if (player == null) {
            Toast.makeText(this, "Android System WebView is missing or updating. Try again in a moment.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        ContextCompat.registerReceiver(this, control, IntentFilter().apply { addAction(TOGGLE); addAction(NEXT) }, ContextCompat.RECEIVER_NOT_EXPORTED)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (full != null) leaveFullscreen() else if (sheet != null) sheet = null else finish() }
        })
        setContent { player?.let { Content(it) } }
    }

    /** Opened again from Tube while this screen was in its small window. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val next = read(intent.getStringExtra(VIDEO)) ?: return
        if (next.id != player?.video?.id) change(next)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        player?.let { it.keep(); outState.putString(VIDEO, json.encodeToString(TubeVideo.serializer(), it.video)) }
    }

    private fun change(to: TubeVideo) { sheet = null; player?.play(to, TubeStore.state.value.positionOf(to.id)) }

    // --- the player's own full screen

    private val screen = object : TubePlayer.Screen {
        override fun fullscreen(view: View, callback: WebChromeClient.CustomViewCallback) = enterFullscreen(view, callback)
        override fun leaveFullscreen() = this@TubeWatchActivity.leaveFullscreen()
        override fun gone() = stopped()
        override fun ended() { if (TubeStore.state.value.autoplay) after()?.let { change(it) } }
        override fun skipped() = Toast.makeText(this@TubeWatchActivity, "Skipped a sponsor", Toast.LENGTH_SHORT).show()
        override fun turned() = buttons()
    }

    private fun enterFullscreen(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (full != null) { callback.onCustomViewHidden(); return }
        full = view
        fullDone = callback
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun leaveFullscreen() {
        if (full == null) return
        full = null
        val callback = fullDone
        fullDone = null
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        runCatching { callback?.onCustomViewHidden() }
    }

    private fun stopped() {
        player = null
        if (isFinishing) return
        Toast.makeText(this, "The video stopped working. Open it again to go on.", Toast.LENGTH_LONG).show()
        finish()
    }

    // --- small window, and listening while you're away

    private val canShrink by lazy { Build.VERSION.SDK_INT >= 26 && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }

    /** How far the video is pulled down now, in pixels. */
    private var pulled by mutableFloatStateOf(0f)
    private var back: ValueAnimator? = null

    /** Pulled down: the video goes on in the small window, over the page you came from. One that doesn't play just closes. */
    private fun pulledDown(p: TubePlayer) {
        if (!canShrink || p.trouble != null || (p.video.members && !p.playing)) finish() else if (!shrink()) settle()
    }

    private fun settle() {
        back?.cancel()
        back = ValueAnimator.ofFloat(pulled, 0f).apply { duration = 180; addUpdateListener { pulled = it.animatedValue as Float }; start() }
    }

    /** The buttons in the small window: the player's own can't be reached there. */
    private val control = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                TOGGLE -> player?.listener?.toggle()
                NEXT -> after()?.let { change(it) }
            }
        }
    }

    @RequiresApi(26)
    private fun actions(): List<RemoteAction> {
        fun action(icon: Int, label: String, what: String) = RemoteAction(
            android.graphics.drawable.Icon.createWithResource(this, icon), label, label,
            PendingIntent.getBroadcast(this, what.hashCode(), Intent(what).setPackage(packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
        )
        val on = player?.playing == true
        return listOfNotNull(
            if (on) action(android.R.drawable.ic_media_pause, "Pause", TOGGLE) else action(android.R.drawable.ic_media_play, "Play", TOGGLE),
            if (after() != null) action(android.R.drawable.ic_media_next, "Next video", NEXT) else null,
        )
    }

    /** Play becomes pause, and the other way around. */
    private fun buttons() {
        if (Build.VERSION.SDK_INT >= 26 && inSmall) runCatching { setPictureInPictureParams(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).setActions(actions()).build()) }
    }

    private fun shrink(): Boolean {
        if (Build.VERSION.SDK_INT < 26) return false
        // where the video is on the screen, so it shrinks from there
        val place = Rect().takeIf { player?.web?.getGlobalVisibleRect(it) == true }
        val ok = runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).setSourceRectHint(place).setActions(actions()).build()) }.getOrDefault(false)
        if (!ok) Toast.makeText(this, "Android didn't allow a small window. Check Picture-in-picture for MugiVerse in your phone's settings.", Toast.LENGTH_LONG).show()
        return ok
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        small = isInPictureInPictureMode
        back?.cancel()
        pulled = 0f
    }

    private val inSmall: Boolean get() = Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode

    override fun onPause() {
        val p = player
        if (p != null && !inSmall) {
            p.keep()
            if (!isFinishing && p.playing && TubeStore.state.value.listen && ShortsListenService.start(this, p.listener)) {
                // a full screen video is a window of its own, and that one would stop
                leaveFullscreen()
                p.web.keepPlaying()
            } else {
                p.pause()
            }
        }
        super.onPause()
    }

    override fun onStop() {
        // the small window was closed
        player?.takeIf { !it.web.listening }?.let { it.keep(); it.pause() }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        val p = player ?: return
        ShortsListenService.stop(this, p.listener)
        p.web.ordinary(gone = false)
        p.web.onResume()
        p.back()
    }

    override fun onDestroy() {
        player?.let { ShortsListenService.stop(this, it.listener); it.destroy() }
        player = null
        full = null
        back?.cancel()
        // not there when it closed before it began
        runCatching { unregisterReceiver(control) }
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    // --- the page

    @Composable
    private fun Content(p: TubePlayer) {
        val data by TubeStore.state.collectAsState()
        val feed by TubeFeed.state.collectAsState()
        val v = p.video
        var info by remember(v.id) { mutableStateOf<TubeDetails?>(null) }
        var tried by remember(v.id) { mutableStateOf(false) }
        var comments by remember(v.id) { mutableStateOf<TubeComments?>(null) }
        var noComments by remember(v.id) { mutableStateOf(false) }
        var dislikes by remember(v.id) { mutableStateOf<Long?>(null) }
        var series by remember(v.id) { mutableStateOf<List<TubePart>>(emptyList()) }
        LaunchedEffect(v.id) {
            launch { if (data.skipSponsors) orNull { TubeBridge.sponsors?.invoke(v.id) }?.let { p.jumpPast(v.id, it) } }
            launch { if (data.dislikes) dislikes = orNull { TubeBridge.dislikes?.invoke(v.id) } }
            info = orNull { TubeBridge.details?.invoke(v.id) } ?: v.channelUrl.takeIf { it.isNotEmpty() }?.let { url ->
                // without that page: at least the channel and its own videos
                orNull { TubeBridge.channel?.invoke(url) }?.let { TubeDetails(channel = it.channel, related = it.videos) }
            }
            info?.members?.let { p.members(v.id, it); TubeStore.members(v.id, it) }
            tried = true
            launch {
                // a link or an old list may know less about it than its own page
                val self = v.copy(title = v.title.ifBlank { info?.title.orEmpty() }, channel = v.channel.ifBlank { info?.channel?.name.orEmpty() }, channelUrl = v.channelUrl.ifEmpty { info?.channel?.url.orEmpty() })
                val near = info?.related.orEmpty()
                series = TubeSeries.parts(self, near)
                TubeSeries.search(self)?.let { words ->
                    val found = orNull { TubeBridge.search?.invoke(words) }?.videos.orEmpty()
                    val newest = self.channelUrl.takeIf { it.isNotEmpty() }?.let { url -> orNull { TubeBridge.channel?.invoke(url) } }?.videos.orEmpty()
                    series = TubeSeries.parts(self, near + found + newest)
                }
            }
            comments = orNull { TubeBridge.comments?.invoke(v.id) }
            noComments = comments == null
        }
        val known = data.channels.firstOrNull { v.isFrom(it) }
        val channel = info?.channel?.let { c -> if (known != null) known.copy(image = c.image ?: known.image) else c } ?: known ?: TubeChannel(v.channelUrl, v.channel, v.face)
        val parts = remember(series, data.hideMembers) { if (data.hideMembers) series.filter { !it.video.members || it.video.id == v.id } else series }
        val next = remember(feed, data.channels, info, v.id, data.hideMembers, parts) {
            // the next part first, unless you're playing a list of your own
            val part = if (TubeQueue.videos.any { it.id == v.id }) null else TubeSeries.next(v, parts)
            (listOfNotNull(part) + feed.upNext(v, data.channels, info?.related.orEmpty(), TubeQueue.videos)).distinctBy { it.id }.unlocked(data.hideMembers)
        }
        SideEffect { line = next }

        val list = rememberLazyListState()
        Box(Modifier.fillMaxSize().background(if (small) Color.Black else tubePage())) {
            Column(if (small) Modifier.fillMaxSize() else Modifier.fillMaxSize().statusBarsPadding().graphicsLayer { translationY = pulled }) {
                if (!small) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { finish() }.semantics { contentDescription = "Back to MugiTube" },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White) }
                    Text("MugiTube", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Box((if (small) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f)).background(Color.Black)) {
                    AndroidView(
                        factory = { c ->
                            TubeSwipeDown(c, may = { !small && full == null && sheet == null }, moved = { back?.cancel(); pulled = it }) { away -> if (away) pulledDown(p) else settle() }
                                .apply { addView(p.web.also { (it.parent as? ViewGroup)?.removeView(it) }) }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    p.trouble?.let { Trouble(it, p) }
                }
                if (!small) Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - pulled / (320.dp.toPx())).coerceIn(0f, 1f) }) {
                    // the light of the video on the page under it
                    TubeWash(v.tint, Modifier.fillMaxWidth().fillMaxHeight(0.75f))
                    // the list goes on behind the phone's own bar at the bottom; stopping above it cut the page in half there
                    val bar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    LazyColumn(
                        Modifier.fillMaxSize(), state = list,
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = bar + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (v.members) item(key = "members") {
                            val free = next.firstOrNull { !it.members }
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                MembersTag()
                                Text("Only paying members of this channel can play this video.", color = Color.White, fontSize = 15.sp, lineHeight = 21.sp)
                                if (free != null) Pill("Play the next free video", icon = true) { change(free) }
                            }
                        }
                        item(key = "title") { About(v, info, dislikes.takeIf { data.dislikes }) }
                        if (channel.name.isNotBlank()) item(key = "channel") {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(enabled = channel.url.isNotEmpty(), role = Role.Button, onClickLabel = "Open channel") { startActivity(TubePageActivity.intent(this@TubeWatchActivity, channel)) },
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    ChannelFace(channel.name, channel.image, 44.dp)
                                    Column {
                                        Text(channel.name, color = Color.White, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        info?.followers?.takeIf { it.isNotEmpty() }?.let { Text("$it followers", color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp) }
                                    }
                                }
                                if (channel.url.isNotEmpty()) FollowButton(data.follows(channel.url)) {
                                    if (data.follows(channel.url)) TubeStore.unfollow(channel.url) else TubeStore.follow(channel)
                                }
                            }
                        }
                        // with a fourth button, the last two are only their pictures: all of them fit
                        val many = parts.size > 1
                        item(key = "actions") {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Action(Icons.Rounded.Headphones, if (data.listen) "Listening" else "Just listen", data.listen) {
                                    TubeStore.listen(!data.listen)
                                    if (!data.listen) Toast.makeText(this@TubeWatchActivity, "The sound keeps playing when you leave or turn the screen off", Toast.LENGTH_LONG).show()
                                }
                                if (many) Action(Icons.AutoMirrored.Rounded.List, "${parts.size} parts", false) { sheet = Sheet.PARTS }
                                val saved = data.isSaved(v.id)
                                Action(if (saved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder, if (saved) "Saved" else "Save", saved, short = many) { TubeStore.toggleSaved(v) }
                                if (canShrink) Action(Icons.Rounded.PictureInPictureAlt, "Small window", false, short = many) { shrink() }
                            }
                        }
                        comments?.let { c ->
                            item(key = "comments") {
                                Card(
                                    if (c.count > 0) "Comments · ${TubeRules.short(c.count.toLong())}" else "Comments",
                                    if (c.off) "Turned off for this video" else c.page.items.firstOrNull()?.let { "${it.name}: ${it.text.replace('\n', ' ')}" } ?: "No comments yet",
                                ) { sheet = Sheet.COMMENTS }
                            }
                        }
                        val site = "https://m.youtube.com/watch?v=${v.id}"
                        if (noComments && next.isNotEmpty()) item(key = "no-comments") {
                            Door("Comments didn't load", "See them on YouTube's website") { p.pause(); TubeBridge.openSite?.invoke(site) }
                        }
                        item(key = "next") {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Up next", color = Color.White, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() })
                                Text("Autoplay", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp))
                                TubeSwitch(data.autoplay, TubeStore::autoplay)
                            }
                        }
                        if (!tried && next.isEmpty()) item(key = "busy") { Busy() }
                        if (tried && next.isEmpty()) item(key = "no-next") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("YouTube didn't answer.", color = TubeColors.Soft, fontSize = 15.sp)
                                SiteButton(site) { p.pause() }
                            }
                        }
                        items(next, key = { it.id }) { n -> ShortRow(n, dots(n.channel, viewsOf(n), TubeRules.ago(n.at, System.currentTimeMillis()))) { change(n) } }
                    }
                    // fades out before it, so no words run into the phone's buttons
                    val page = tubePage()
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bar + 16.dp).background(Brush.verticalGradient(0f to page.copy(alpha = 0f), 16.dp / (bar + 16.dp) to page.copy(alpha = 0.97f), 1f to page)))
                    when (sheet) {
                        Sheet.COMMENTS -> comments?.let { TubeCommentsSheet(it) { sheet = null } }
                        Sheet.PARTS -> TubePartsSheet(parts, v.id, { if (it.id == v.id) sheet = null else change(it) }) { sheet = null }
                        null -> Unit
                    }
                }
            }
            if (!small && full == null && sheet == null) com.nuvio.app.mugi.MugiWorldBubble(
                com.nuvio.app.mugi.MugiWorld.TUBE, TubeColors.Orange, busy = list.isScrollInProgress, topGap = 52.dp, modifier = Modifier.systemBarsPadding(),
            ) { goToWorld(it) }
            full?.let { f -> AndroidView(factory = { f.also { (it.parent as? ViewGroup)?.removeView(it) } }, modifier = Modifier.fillMaxSize().background(Color.Black)) }
            if (!small) Box(Modifier.fillMaxSize().systemBarsPadding()) { com.nuvio.app.mugi.timer.MugiTimerFloat(menuVisible = false, reading = false) }
        }
    }

    /** The title, and under it the numbers; tap them for what the maker wrote. */
    @Composable
    private fun About(v: TubeVideo, info: TubeDetails?, dislikes: Long?) {
        var open by remember(v.id) { mutableStateOf(false) }
        val facts = dots(
            info?.views?.ifEmpty { null } ?: v.views,
            info?.likes?.takeIf { it.isNotEmpty() }?.let { "$it likes" }.orEmpty(),
            dislikes?.let { "${TubeRules.short(it)} dislikes" }.orEmpty(),
            info?.date?.ifEmpty { null } ?: TubeRules.ago(v.at, com.nuvio.app.voyage.nowMs()),
        )
        val text = info?.description.orEmpty()
        Column {
            Text(v.title.ifBlank { info?.title.orEmpty() }, color = Color.White, fontSize = 23.sp, lineHeight = 29.sp, letterSpacing = (-0.4).sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            if (facts.isNotEmpty() || text.isNotEmpty()) Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(enabled = text.isNotEmpty(), role = Role.Button) { open = !open }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(facts, color = Color(0xFFD3D5DC), fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f, fill = false))
                if (text.isNotEmpty()) Text(if (open) "Hide" else "Description", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            if (open) Column(Modifier.padding(top = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(TubeColors.Glass).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Description", color = Color.White, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                SelectionContainer { Text(text, color = Color(0xFFE6E7EC), fontSize = 15.sp, lineHeight = 22.sp) }
            }
        }
    }

    /** Like [Door], but the one that should stand out: the comments. */
    @Composable
    private fun Card(title: String, text: String, onTap: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(TubeColors.Glass).clickable(role = Role.Button, onClick = onTap).padding(start = 14.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(text, color = Color(0xFFE6E7EC), fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Color.White)
        }
    }

    /** Opens a page of its own over what's under the video. */
    @Composable
    private fun Door(title: String, text: String, onTap: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onTap).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                Text(text, color = Color(0xFFD3D5DC), fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = TubeColors.Soft)
        }
    }

    @Composable
    private fun Trouble(t: TubePlayer.Trouble, p: TubePlayer) {
        Column(
            Modifier.fillMaxSize().background(Color(0xFF0B0B0D)).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Text(
                when (t) {
                    TubePlayer.Trouble.ELSEWHERE_ONLY -> "This video can only be watched on YouTube itself"
                    TubePlayer.Trouble.REMOVED -> "This video was removed or is private"
                    TubePlayer.Trouble.NO_ANSWER -> "The video didn't load"
                },
                color = Color.White, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
            if (t != TubePlayer.Trouble.REMOVED && !small) {
                Spacer(Modifier.height(12.dp))
                if (t == TubePlayer.Trouble.NO_ANSWER) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Try again") { p.retry() }
                    SiteButton("https://m.youtube.com/watch?v=${p.video.id}") { p.pause() }
                } else Pill("Open YouTube") { p.openOutside() }
            }
        }
    }

    @Composable
    private fun Action(icon: ImageVector, text: String, on: Boolean, short: Boolean = false, onTap: () -> Unit) {
        Row(
            Modifier.heightIn(min = 48.dp).clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onTap).semantics(mergeDescendants = true) { selected = on; if (short) contentDescription = text }.padding(vertical = 3.dp)
                .clip(CircleShape).background(if (on) Color.White else TubeColors.Glass).heightIn(min = 42.dp).padding(start = 13.dp, end = if (short) 13.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val ink = if (on) TubeColors.Ink else Color.White
            Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp))
            if (!short) Text(text, color = ink, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }

    companion object {
        private const val VIDEO = "video"
        private const val TOGGLE = "com.nuvio.app.tube.TOGGLE"
        private const val NEXT = "com.nuvio.app.tube.NEXT"
        /** The one that's open, perhaps in the small window. */
        private var current: java.lang.ref.WeakReference<TubeWatchActivity>? = null
        private val json = Json { ignoreUnknownKeys = true }

        private fun read(text: String?): TubeVideo? = text?.let { runCatching { json.decodeFromString(TubeVideo.serializer(), it) }.getOrNull() }

        fun intent(context: Context, video: TubeVideo): Intent =
            Intent(context, TubeWatchActivity::class.java).putExtra(VIDEO, json.encodeToString(TubeVideo.serializer(), video))
    }
}
