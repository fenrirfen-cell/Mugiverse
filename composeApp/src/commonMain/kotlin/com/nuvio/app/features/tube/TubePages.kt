package com.nuvio.app.features.tube

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.mugi.MugiModern
import com.nuvio.app.voyage.nowMs
import kotlinx.coroutines.launch

/** Tube's nearly black, or real black for screens that turn black pixels off. */
@Composable
internal fun tubePage(): Color {
    val data by TubeStore.state.collectAsState()
    return if (data.black) Color.Black else TubeColors.Page
}

@Composable
internal fun Chips(names: List<String>, on: String, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        names.forEach { n ->
            val here = n == on
            Column(
                Modifier.width(IntrinsicSize.Max).heightIn(min = 48.dp).clickable(interactionSource = null, indication = null, role = Role.Tab) { onPick(n) }.semantics { selected = here },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Text(n, color = if (here) Color.White else Color(0xD1FFFFFF), fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(3.dp).clip(CircleShape).background(if (here) TubeColors.Orange else Color.Transparent))
            }
        }
    }
}

/** Some lists only say "49K". */
internal fun viewsOf(v: TubeVideo): String = if (v.views.lastOrNull()?.let { it.isDigit() || it in "KMB" } == true) v.views + " views" else v.views

/** "31K likes · 3 days ago", without the parts we don't know. */
internal fun dots(vararg parts: String): String = parts.filter { it.isNotBlank() }.joinToString(" · ")

/** A line under a video, with when it came out in white so you see at once what's new (owner, Dec 24). */
@Composable
internal fun Posted(channel: String, views: String, at: Long, modifier: Modifier = Modifier, lines: Int = 1) {
    val before = dots(channel, views)
    val ago = TubeRules.ago(at, nowMs())
    if (before.isEmpty() && ago.isEmpty()) { Spacer(modifier); return }
    Text(
        buildAnnotatedString {
            append(before)
            if (before.isNotEmpty() && ago.isNotEmpty()) append(" · ")
            withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) { append(ago) }
        },
        color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp, maxLines = lines, overflow = TextOverflow.Ellipsis, modifier = modifier,
    )
}

/** On videos that came out less than a day ago. */
@Composable
internal fun NewTag(at: Long, modifier: Modifier = Modifier) {
    if (TubeRules.isNew(at, nowMs())) Text(
        "New", color = TubeColors.Ink, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(TubeColors.Orange).padding(horizontal = 9.dp, vertical = 2.dp),
    )
}

/** On videos only paying members of the channel can play, so you know before you tap. Green, as on YouTube. */
@Composable
internal fun MembersTag(modifier: Modifier = Modifier) {
    Text(
        "\u2605 Members only", color = Color(0xFF7BE495), fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xE6070709)).padding(horizontal = 9.dp, vertical = 2.dp).semantics { contentDescription = "Members only" },
    )
}

/** A video on Home: a large picture, the channel's face under it. */
@Composable
internal fun FeedCard(v: TubeVideo, modifier: Modifier = Modifier, side: Dp = 16.dp) {
    Column(modifier.padding(horizontal = side)) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClickLabel = "Play") { TubeBridge.open?.invoke(v) }) { VideoPicture(v, Modifier.fillMaxWidth().aspectRatio(16f / 9f), 24.dp, large = true) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val channel = TubeChannel(v.channelUrl, v.channel, v.face)
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .then(if (v.channelUrl.isEmpty()) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = "Open ${v.channel}") { TubeBridge.openChannel?.invoke(channel) }.semantics { contentDescription = v.channel }),
                contentAlignment = Alignment.Center,
            ) { ChannelFace(v.channel, v.face, 40.dp) }
            Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Play") { TubeBridge.open?.invoke(v) }.padding(top = 4.dp, bottom = 6.dp)) {
                Text(v.title, color = MugiModern.Text, fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Posted(v.channel, viewsOf(v), v.at, lines = 2)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlaylistRow(p: TubePlaylist, onHold: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).combinedClickable(onClickLabel = "Open", onLongClickLabel = if (onHold != null) "Remove" else null, onLongClick = onHold) { TubeBridge.openPlaylist?.invoke(p) },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(138.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(TubeColors.Panel)) {
            if (p.image != null) AsyncImage(model = p.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (p.count > 0) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(46.dp).background(Color(0xB8000000)), contentAlignment = Alignment.Center) {
                Text("${p.count}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(p.name, color = MugiModern.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(dots(p.channel, countOf(p.count)), color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun countOf(n: Long) = when {
    n <= 0 -> ""
    n == 1L -> "1 video"
    else -> "$n videos"
}

@Composable
internal fun Busy() {
    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = TubeColors.Orange) }
}

/** A list that asks for more when you reach its end. */
private class Endless<T>(private val key: (T) -> Any, private val ask: suspend (String) -> TubePage<T>) {
    var items by mutableStateOf<List<T>>(emptyList())
        private set
    var next by mutableStateOf<String?>(null)
        private set
    var failed by mutableStateOf(false)
    private var busy = false

    fun first(page: TubePage<T>) { items = page.items.distinctBy(key); next = page.more; failed = false }

    suspend fun more() {
        val from = next ?: return
        if (busy) return
        busy = true
        failed = false
        try {
            val page = orNull { ask(from) }
            if (page == null) failed = true
            // refreshed meanwhile: this was the end of the old list
            else if (next == from) {
                items = (items + page.items).distinctBy(key)
                next = page.more?.takeIf { page.items.isNotEmpty() }
            }
        } finally {
            busy = false
        }
    }
}

@Composable
private fun <T> End(list: Endless<T>) {
    if (list.failed) {
        val scope = rememberCoroutineScope()
        Note("YouTube didn't answer.", "Try again") { scope.launch { list.more() } }
    } else if (list.next != null) {
        LaunchedEffect(list.next) { list.more() }
        Busy()
    }
}

/** A channel's own page (owner-approved mockup "Channel page", Dec 24). */
@Composable
fun TubeChannelScreen(start: TubeChannel, onBack: () -> Unit, onVideo: (TubeVideo) -> Unit) {
    val data by TubeStore.state.collectAsState()
    var again by remember { mutableIntStateOf(0) }
    var about by remember { mutableStateOf<TubeChannelAbout?>(null) }
    var failed by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(VIDEOS) }
    val videos = remember { Endless<TubeVideo>({ it.id }) { TubeBridge.moreVideos!!(it) } }
    val live = remember { Endless<TubeVideo>({ it.id }) { TubeBridge.moreVideos!!(it) } }
    var lists by remember { mutableStateOf<List<TubePlaylist>?>(null) }
    var busy by remember { mutableStateOf(true) }
    LaunchedEffect(tab, again) {
        val url = about?.channel?.url ?: start.url
        failed = false
        val done = when (tab) {
            VIDEOS -> about != null
            LIVE -> live.items.isNotEmpty()
            else -> lists != null
        }
        if (done) { busy = false; return@LaunchedEffect }
        busy = true
        failed = when (tab) {
            VIDEOS -> orNull { TubeBridge.about?.invoke(url) }?.also { about = it; videos.first(it.videos) } == null
            LIVE -> orNull { TubeBridge.live?.invoke(url) }?.also { live.first(it) } == null
            else -> orNull { TubeBridge.playlists?.invoke(url) }?.also { lists = it } == null
        }
        busy = false
    }
    val c = about?.channel ?: start
    // the way it's written where you follow it stays the same
    val mine = c.copy(url = data.channels.firstOrNull { it.key == start.key }?.url ?: c.url.ifEmpty { start.url })
    val renew = rememberTubeRefresh()
    val refresh: () -> Unit = {
        renew.go {
            val on = tab
            val url = mine.url
            val page = orNull { TubeBridge.about?.invoke(url) }
            if (page != null) { about = page; videos.first(page.videos) }
            val rest = when (on) {
                LIVE -> orNull { TubeBridge.live?.invoke(url) }?.also { live.first(it) } != null
                LISTS -> orNull { TubeBridge.playlists?.invoke(url) }?.also { lists = it } != null
                else -> true
            }
            (page != null && rest).also { if (it) { failed = false; busy = false } }
        }
    }
    com.nuvio.app.mugi.ToTopHost(Modifier.fillMaxSize(), fill = TubeColors.Panel, arrow = TubeColors.Orange) {
    TubePull(renew, WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 4.dp, refresh) {
    LazyColumn(
        Modifier.fillMaxSize().background(tubePage()), state = com.nuvio.app.mugi.rememberToTopList(),
        contentPadding = PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "top") {
            Box(Modifier.fillMaxWidth()) {
                val banner = about?.banner
                Box(Modifier.fillMaxWidth().height(150.dp).background(Brush.horizontalGradient(listOf(TubeColors.Panel, Color(0xFF343747))))) {
                    if (banner != null) AsyncImage(model = banner, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Box(
                    Modifier.statusBarsPadding().padding(start = 10.dp, top = 4.dp).size(48.dp).clip(CircleShape).background(Color(0x99000000)).clickable(role = Role.Button, onClick = onBack).semantics { contentDescription = "Back" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White) }
            }
        }
        item(key = "who") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ChannelFace(c.name, c.image ?: start.image, 68.dp)
                Column(Modifier.weight(1f)) {
                    Text(c.name, color = Color.White, fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                    about?.followers?.takeIf { it.isNotEmpty() }?.let { Text("$it followers", color = TubeColors.Soft, fontSize = 14.sp, lineHeight = 19.sp) }
                }
                FollowOf(mine)
            }
        }
        val tabs = listOfNotNull(VIDEOS, LIVE.takeIf { about?.live == true }, LISTS.takeIf { about?.playlists == true })
        if (tabs.size > 1) item(key = "tabs") { Chips(tabs, tab) { tab = it } }
        if (failed) item(key = "failed") { Note("YouTube didn't answer. Check your connection.", "Try again", mine.url) { again++ } }
        else if (busy) item(key = "busy") { Busy() }
        else if (tab == LISTS) {
            if (lists?.isEmpty() == true) item(key = "none") { Note("No playlists here.") }
            items(lists.orEmpty(), key = { it.url }) { p -> Box(Modifier.padding(horizontal = 16.dp)) { PlaylistRow(p) } }
        } else {
            val list = if (tab == LIVE) live else videos
            val shown = list.items.unlocked(data.hideMembers)
            if (list.items.isEmpty()) item(key = "none") { Note("No videos here yet.", site = mine.url) }
            else if (shown.isEmpty() && list.next == null) item(key = "none") { Note("Only videos for members here. They're hidden in MugiTube's settings.") }
            items(shown, key = { it.id }) { v -> Box(Modifier.padding(horizontal = 16.dp)) { ShortRow(v, dots(viewsOf(v), TubeRules.ago(v.at, nowMs()))) { onVideo(v) } } }
            item(key = "end-$tab") { End(list) }
        }
    }
    }
    }
}

private const val VIDEOS = "Videos"
private const val LIVE = "Live"
private const val LISTS = "Playlists"

/** A video in a list: a small picture with its length, and one line of facts. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShortRow(v: TubeVideo, facts: String, onHold: (() -> Unit)? = null, part: Float? = null, onTap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).combinedClickable(onClickLabel = "Play", onLongClickLabel = if (onHold != null) "Remove" else null, onLongClick = onHold, onClick = onTap),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        VideoPicture(v, Modifier.width(150.dp).aspectRatio(16f / 9f), 14.dp, seen = part)
        Column(Modifier.weight(1f)) {
            Text(v.title, color = MugiModern.Text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (facts.isNotEmpty()) Text(facts, color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A playlist (owner-approved mockup "A playlist", Dec 24). */
@Composable
fun TubePlaylistScreen(start: TubePlaylist, onBack: () -> Unit, onVideo: (TubeVideo, List<TubeVideo>) -> Unit) {
    val data by TubeStore.state.collectAsState()
    var list by remember { mutableStateOf(start) }
    var again by remember { mutableIntStateOf(0) }
    var state by remember { mutableIntStateOf(0) } // 0 loading, 1 there, 2 failed
    val videos = remember { Endless<TubeVideo>({ it.id }) { TubeBridge.moreVideos!!(it) } }
    val shown = videos.items.unlocked(data.hideMembers)
    LaunchedEffect(again) {
        if (state == 1) return@LaunchedEffect
        state = 0
        val page = orNull { TubeBridge.playlist?.invoke(start.url) }
        if (page != null) {
            list = page.list.copy(url = start.url, name = page.list.name.ifBlank { start.name }, channel = page.list.channel.ifBlank { start.channel }, image = start.image ?: page.list.image)
            videos.first(page.videos)
        }
        state = if (page == null) 2 else 1
    }
    com.nuvio.app.mugi.ToTopHost(Modifier.fillMaxSize(), fill = TubeColors.Panel, arrow = TubeColors.Orange) {
    Column(Modifier.fillMaxSize().background(tubePage())) {
        Box(
            Modifier.statusBarsPadding().padding(start = 8.dp).size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onBack).semantics { contentDescription = "Back" },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = Color.White) }
        LazyColumn(
            Modifier.fillMaxSize(), state = com.nuvio.app.mugi.rememberToTopList(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "top") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.width(140.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(TubeColors.Panel)) {
                        (list.image ?: videos.items.firstOrNull()?.picture)?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(list.name, color = Color.White, fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                        Text(dots(list.channel, countOf(list.count)), color = TubeColors.Soft, fontSize = 14.sp, lineHeight = 19.sp)
                    }
                }
            }
            item(key = "buttons") {
                val keeps = data.keeps(list.url)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (shown.isNotEmpty()) Pill("Play all", icon = true) { onVideo(shown.firstOrNull { !it.members } ?: shown.first(), shown) }
                    Box(
                        Modifier.heightIn(min = 46.dp).clip(CircleShape).background(TubeColors.Glass)
                            .clickable(role = Role.Button) { TubeStore.keep(list) }.padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(if (keeps) "In Saved" else "Keep it", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                }
            }
            when (state) {
                0 -> item(key = "busy") { Busy() }
                2 -> item(key = "failed") { Note("YouTube didn't answer. Check your connection.", "Try again", start.url) { again++ } }
                else -> {
                    if (videos.items.isEmpty()) item(key = "none") { Note("No videos here.", site = start.url) }
                    else if (shown.isEmpty() && videos.next == null) item(key = "none") { Note("Only videos for members here. They're hidden in MugiTube's settings.") }
                    items(shown, key = { it.id }) { v -> ShortRow(v, dots(v.channel, viewsOf(v), TubeRules.ago(v.at, nowMs()))) { onVideo(v, shown) } }
                    item(key = "end") { End(videos) }
                }
            }
        }
    }
    }
}

// --- under the player

@Composable
private fun SheetTop(title: String, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).semantics { heading() })
        Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = "Close" }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, null, tint = Color.White) }
    }
}

@Composable
private fun CommentRow(c: TubeComment, onReplies: (() -> Unit)?, open: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ChannelFace(c.name.removePrefix("@"), c.face, 38.dp)
        Column(Modifier.weight(1f)) {
            Text(dots(c.name, c.date), color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            var all by remember { mutableStateOf(false) }
            Text(c.text, color = Color(0xFFF5F7FA), fontSize = 15.sp, lineHeight = 21.sp, maxLines = if (all) Int.MAX_VALUE else 8, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { all = !all })
            Row(Modifier.heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (c.likes.isNotEmpty()) {
                    Icon(Icons.Outlined.ThumbUp, "Likes", tint = TubeColors.Soft, modifier = Modifier.size(16.dp))
                    Text(c.likes, color = TubeColors.Soft, fontSize = 13.sp)
                }
            }
            if (onReplies != null) Box(Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onReplies), contentAlignment = Alignment.CenterStart) {
                Text(if (open) "Hide replies" else if (c.replies == 1) "1 reply" else if (c.replies > 1) "${c.replies} replies" else "Replies", color = TubeColors.Orange, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Reading only: writing one needs a YouTube account. */
@Composable
fun TubeCommentsSheet(first: TubeComments, onClose: () -> Unit) {
    val list = remember(first) { Endless<TubeComment>({ it.name + it.text + it.date }) { TubeBridge.moreComments!!(it) }.also { it.first(first.page) } }
    com.nuvio.app.mugi.ToTopHost(Modifier.fillMaxSize(), fill = Color(0xFF24262F), arrow = TubeColors.Orange) {
    Column(Modifier.fillMaxSize().background(TubeColors.Panel)) {
        SheetTop(if (first.count > 0) "Comments · ${TubeRules.short(first.count.toLong())}" else "Comments", onClose)
        LazyColumn(
            Modifier.fillMaxSize(), state = com.nuvio.app.mugi.rememberToTopList(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (list.items.isEmpty()) item(key = "none") { Text(if (first.off) "Comments are turned off for this video." else "No comments yet.", color = TubeColors.Soft, fontSize = 15.sp) }
            itemsIndexed(list.items) { _, c ->
                Column {
                    var open by remember(c) { mutableStateOf(false) }
                    CommentRow(c, if (c.openReplies == null) null else ({ open = !open }), open)
                    val token = c.openReplies
                    if (open && token != null) {
                        val replies = remember(c) { Endless<TubeComment>({ it.name + it.text + it.date }) { TubeBridge.moreComments!!(it) }.also { it.first(TubePage(emptyList(), token)) } }
                        Column(Modifier.padding(start = 32.dp, top = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            replies.items.forEach { r -> CommentRow(r, null, false) }
                            // the first ones by themselves, more when you ask
                            if (replies.failed || (replies.items.isEmpty() && replies.next != null)) End(replies)
                            else if (replies.next != null) {
                                val scope = rememberCoroutineScope()
                                TextButton(onClick = { scope.launch { replies.more() } }) { Text("More replies", color = TubeColors.Orange, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }
            }
            item(key = "end") { End(list) }
        }
    }
    }
}

/** The parts of a series (owner-approved mockup, Dec 26). It opens at the one you're watching. */
@Composable
fun TubePartsSheet(parts: List<TubePart>, watching: String, onPick: (TubeVideo) -> Unit, onClose: () -> Unit) {
    val list = rememberLazyListState((parts.indexOfFirst { it.video.id == watching } - 1).coerceAtLeast(0))
    Column(Modifier.fillMaxSize().background(TubeColors.Panel)) {
        SheetTop("All ${parts.size} parts", onClose)
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp)) {
            items(parts, key = { it.video.id }) { part ->
                val here = part.video.id == watching
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (here) TubeColors.Orange.copy(alpha = 0.2f) else Color.Transparent).clickable(role = Role.Button, onClickLabel = "Play") { onPick(part.video) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AsyncImage(model = part.video.picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.width(108.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1C0B06)))
                    Column(Modifier.weight(1f)) {
                        Text(part.video.title, color = Color.White, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(dots(part.label, if (here) "playing now" else TubeRules.clock(part.video.seconds), if (part.video.members) "members only" else ""), color = Color(0xFFFFB08A), fontSize = 14.sp, lineHeight = 19.sp)
                    }
                }
            }
        }
    }
}

// --- Tube's own switches

@Composable
internal fun TubeOptions(onAlerts: () -> Unit, onDone: () -> Unit) {
    val data by TubeStore.state.collectAsState()
    AlertDialog(
        onDismissRequest = onDone,
        containerColor = TubeColors.Panel,
        title = { Text("MugiTube", color = MugiModern.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Option("Skip sponsors", "Jumps past paid parts that viewers marked", data.skipSponsors, TubeStore::skipSponsors)
                Option("Hide members-only videos", "In lists and notifications. Off: they have a green label", data.hideMembers, TubeStore::hideMembers)
                Option("Dislike count", "An estimate", data.dislikes, TubeStore::dislikes)
                Option("True black", "No colors behind the page. Easier on the battery", data.black, TubeStore::black)
                if (TubeBridge.phone != null) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button) { onDone(); onAlerts() }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Notifications", color = MugiModern.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                        Text("New videos and live, from your YouTube bells", color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                    Text("Open", color = TubeColors.Orange, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp, end = 8.dp))
                }
                Account(onDone)
                Spacer(Modifier.height(4.dp))
                Text("From SponsorBlock and Return YouTube Dislike, two free services. The second one is asked about each video you open.", color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp)
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Done", color = TubeColors.Orange, fontWeight = FontWeight.Bold) } },
    )
}

/** Signing in is Google's own page; Tube only shows it. Whether Google allows it here is up to Google. */
@Composable
private fun Account(onDone: () -> Unit) {
    val go = TubeBridge.signIn ?: return
    val on by TubeBridge.signedIn.collectAsState()
    LaunchedEffect(Unit) { TubeBridge.checkSignIn?.invoke() }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(18.dp)).background(TubeColors.Glass).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (on) "Signed in to YouTube" else "Your YouTube account", color = MugiModern.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
        Text(
            if (on) "Home shows what YouTube picks for you, and History shows your YouTube history. MugiTube only reads them. What you watch here should show up there too. Anyone who uses MugiTube in your profile counts as you. Reading your account like this isn't an official YouTube feature, so there's a small risk YouTube objects."
            else "Sign in on Google's own page to get your own YouTube picks and history here.",
            color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp,
        )
        if (on) Box(
            Modifier.heightIn(min = 46.dp).clip(CircleShape).background(TubeColors.Glass).clickable(role = Role.Button) { TubeBridge.signOut?.invoke() }.padding(horizontal = 18.dp), contentAlignment = Alignment.Center,
        ) { Text("Sign out", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        else Pill("Sign in to YouTube") { onDone(); go() }
    }
}

@Composable
private fun Option(name: String, about: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Switch) { set(!on) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, color = MugiModern.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
            Text(about, color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp)
        }
        TubeSwitch(on, set)
    }
}

@Composable
internal fun TubeSwitch(on: Boolean, set: (Boolean) -> Unit) {
    Switch(checked = on, onCheckedChange = set, colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFFE2703F), checkedThumbColor = Color.White, uncheckedTrackColor = Color(0x33FFFFFF), uncheckedThumbColor = Color.White, uncheckedBorderColor = Color(0x55FFFFFF)))
}
