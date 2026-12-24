package com.nuvio.app.features.tube

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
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
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    private fun after(): TubeVideo? = player?.video?.id.let { id -> line.getOrNull(line.indexOfFirst { it.id == id } + 1) }

    private var sheet by mutableStateOf<Sheet?>(null)

    private enum class Sheet { COMMENTS, CHAPTERS }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val video = read(savedInstanceState?.getString(VIDEO) ?: intent.getStringExtra(VIDEO))
        if (video == null || !TubeBridge.available) { finish(); return }
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
        TubeStore.ensureLoaded()
        TubeFeed.ensureLoaded()
        player = runCatching { TubePlayer(this, video, TubeStore.state.value.positionOf(video.id), screen) }.getOrNull()
        if (player == null) {
            Toast.makeText(this, "Android System WebView is missing or updating. Try again in a moment.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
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

    private fun shrink() {
        if (Build.VERSION.SDK_INT < 26) return
        val ok = runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()) }.getOrDefault(false)
        if (!ok) Toast.makeText(this, "Android didn't allow a small window. Check Picture-in-picture for MugiVerse in your phone's settings.", Toast.LENGTH_LONG).show()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        small = isInPictureInPictureMode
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
        LaunchedEffect(v.id) {
            launch { if (data.skipSponsors) orNull { TubeBridge.sponsors?.invoke(v.id) }?.let { p.jumpPast(v.id, it) } }
            launch { if (data.dislikes) dislikes = orNull { TubeBridge.dislikes?.invoke(v.id) } }
            info = orNull { TubeBridge.details?.invoke(v.id) } ?: v.channelUrl.takeIf { it.isNotEmpty() }?.let { url ->
                // without that page: at least the channel and its own videos
                orNull { TubeBridge.channel?.invoke(url) }?.let { TubeDetails(channel = it.channel, related = it.videos) }
            }
            tried = true
            comments = orNull { TubeBridge.comments?.invoke(v.id) }
            noComments = comments == null
        }
        val known = data.channels.firstOrNull { v.isFrom(it) }
        val channel = info?.channel?.let { c -> if (known != null) known.copy(image = c.image ?: known.image) else c } ?: known ?: TubeChannel(v.channelUrl, v.channel, v.face)
        val next = remember(feed, data.channels, info, v.id) { feed.upNext(v, data.channels, info?.related.orEmpty(), TubeQueue.videos) }
        SideEffect { line = next }

        Box(Modifier.fillMaxSize().background(if (small) Color.Black else tubePage())) {
            Column(if (small) Modifier.fillMaxSize() else Modifier.fillMaxSize().statusBarsPadding()) {
                if (!small) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { finish() }.semantics { contentDescription = "Back to MugiTube" },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White) }
                    Text("MugiTube", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Box((if (small) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f)).background(Color.Black)) {
                    AndroidView(factory = { p.web.also { (it.parent as? ViewGroup)?.removeView(it) } }, modifier = Modifier.fillMaxSize())
                    p.trouble?.let { Trouble(it, p) }
                }
                if (!small) Box(Modifier.fillMaxSize()) {
                    // the light of the video on the page under it
                    TubeWash(v.tint, Modifier.fillMaxWidth().fillMaxHeight(0.75f))
                    LazyColumn(
                        Modifier.fillMaxSize().navigationBarsPadding(),
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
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
                        item(key = "actions") {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Action(Icons.Rounded.Headphones, if (data.listen) "Listening" else "Just listen", data.listen, Modifier.weight(1f)) {
                                    TubeStore.listen(!data.listen)
                                    if (!data.listen) Toast.makeText(this@TubeWatchActivity, "The sound keeps playing when you leave or turn the screen off", Toast.LENGTH_LONG).show()
                                }
                                val saved = data.isSaved(v.id)
                                Action(if (saved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder, if (saved) "Saved" else "Save", saved, Modifier.weight(1f)) { TubeStore.toggleSaved(v) }
                                if (canShrink) Action(Icons.Rounded.PictureInPictureAlt, "Small window", false, Modifier.weight(1f)) { shrink() }
                            }
                        }
                        val chapters = info?.chapters.orEmpty()
                        if (chapters.isNotEmpty()) item(key = "chapters") {
                            Door("Chapters", chapters.lastOrNull { it.at <= p.position }?.let { "Now: ${it.title}" } ?: "${chapters.size} parts") { sheet = Sheet.CHAPTERS }
                        }
                        comments?.let { c ->
                            item(key = "comments") {
                                val first = c.page.items.firstOrNull()
                                Door(
                                    if (c.count > 0) "Comments · ${TubeRules.short(c.count.toLong())}" else "Comments",
                                    if (c.off) "Turned off for this video" else first?.let { "${it.name}: ${it.text.replace('\n', ' ')}" } ?: "No comments yet",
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
                    when (sheet) {
                        Sheet.COMMENTS -> comments?.let { TubeCommentsSheet(it) { sheet = null } }
                        Sheet.CHAPTERS -> TubeChaptersSheet(info?.chapters.orEmpty(), p.position, { p.seek(it.at) }) { sheet = null }
                        null -> Unit
                    }
                }
            }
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
                if (text.isNotEmpty()) Text(if (open) "less" else "more", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            if (open) SelectionContainer { Text(text, color = Color(0xFFE6E7EC), fontSize = 14.sp, lineHeight = 21.sp) }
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
    private fun Action(icon: ImageVector, text: String, on: Boolean, modifier: Modifier, onTap: () -> Unit) {
        Column(
            modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClick = onTap).semantics { selected = on }.padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(if (on) Color.White else TubeColors.Glass), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = if (on) TubeColors.Ink else Color.White, modifier = Modifier.size(23.dp))
            }
            Text(text, color = Color.White, fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center, maxLines = 2)
        }
    }

    companion object {
        private const val VIDEO = "video"
        private val json = Json { ignoreUnknownKeys = true }

        private fun read(text: String?): TubeVideo? = text?.let { runCatching { json.decodeFromString(TubeVideo.serializer(), it) }.getOrNull() }

        fun intent(context: Context, video: TubeVideo): Intent =
            Intent(context, TubeWatchActivity::class.java).putExtra(VIDEO, json.encodeToString(TubeVideo.serializer(), video))
    }
}
