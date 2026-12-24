package com.nuvio.app.features.tube

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.mugi.MugiBarSpace
import com.nuvio.app.mugi.MugiModern
import com.nuvio.app.voyage.VoyageBridge
import com.nuvio.app.voyage.nowMs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal object TubeColors {
    val Orange = Color(0xFFFF9A6B)
    val Ink = Color(0xFF0B0B0D)
    val Page = Color(0xFF070709)
    val Panel = Color(0xFF16171D)
    val Soft = Color(0xFFC6C8D0)
    /** Buttons and boxes that let the colors behind them through. */
    val Glass = Color(0x24FFFFFF)
}

/** Which of Tube's own pages shows. The bottom bar's Home, Search and My List drive it while you're in Tube. */
object TubeNav {
    enum class Page { HOME, SEARCH, LIST }

    val page = MutableStateFlow(Page.HOME)
    val toTop = MutableStateFlow(0)

    /** Tapping the page you're on goes back to its top. */
    fun go(to: Page) { if (page.value == to) toTop.value++ else page.value = to }
}

/** Tube, in its premium look (owner-approved mockup "Premium look", Dec 24). */
@Composable
fun TubeScreen(modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { TubeStore.ensureLoaded(); TubeFeed.ensureLoaded() }
    val page by TubeNav.page.collectAsState()
    PlatformBackHandler(enabled = page != TubeNav.Page.HOME) { TubeNav.page.value = TubeNav.Page.HOME }
    Box(modifier.fillMaxSize().background(tubePage())) {
        when (page) {
            TubeNav.Page.HOME -> TubeHome()
            TubeNav.Page.SEARCH -> TubeSearch()
            TubeNav.Page.LIST -> TubeList()
        }
    }
}

/** Search and My List: a list on the colors of [tint], with the clock always readable. */
@Composable
private fun Page(tint: String?, content: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(Unit) {
        val seen = TubeNav.toTop.value
        TubeNav.toTop.collect { if (it != seen) list.animateScrollToItem(0) }
    }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxSize()) {
        TubeWash(tint, Modifier.fillMaxWidth().fillMaxHeight(0.6f))
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().padding(top = top),
            contentPadding = PaddingValues(top = 8.dp, bottom = MugiBarSpace.height.value + 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@Composable
private fun TubeSearch() {
    val data by TubeStore.state.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf(lastResults) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var asked by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val go: () -> Unit = {
        val q = text.trim()
        if (q.isNotEmpty()) {
            focus.clearFocus()
            job?.cancel()
            busy = true
            problem = null
            asked = q
            job = scope.launch {
                try {
                    val link = TubeRules.videoId(q)
                    val found = if (link != null) TubeBridge.video?.invoke(link)?.let { TubeResults(emptyList(), listOf(it)) } else TubeBridge.search?.invoke(q)
                    results = found
                    lastResults = found
                    if (found != null && found.channels.isEmpty() && found.videos.isEmpty()) problem = "Nothing found for \"$q\"."
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    problem = "YouTube didn't answer. Check your connection and try again."
                }
                busy = false
            }
        }
    }
    Page(results?.videos?.firstOrNull()?.tint) {
        item(key = "title") { Heading("Search", 28) }
        item(key = "field") {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                placeholder = { Text("Videos, channels, or a YouTube link", color = TubeColors.Soft, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = TubeColors.Orange) },
                trailingIcon = if (text.isEmpty()) null else ({
                    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { text = "" }.semantics { contentDescription = "Clear" }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, null, tint = MugiModern.Text)
                    }
                }),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { go() }),
                shape = RoundedCornerShape(26.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TubeColors.Orange, cursorColor = TubeColors.Orange, unfocusedBorderColor = Color(0x66FFFFFF),
                    focusedTextColor = MugiModern.Text, unfocusedTextColor = MugiModern.Text,
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
        if (busy) item(key = "busy") { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = TubeColors.Orange) } }
        problem?.let { p -> item(key = "problem") { Note(p, site = TubeRules.searchPage(asked)) } }
        if (!busy && problem == null) results?.let { r ->
            items(r.channels, key = { "c" + it.key }) { c -> ChannelRow(c, data.follows(c.url)) }
            items(r.videos, key = { it.id }) { v -> VideoCard(v) }
        }
    }
}

/** The last search stays while you watch something from it. */
private var lastResults: TubeResults? = null

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TubeList() {
    val data by TubeStore.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(SAVED) }
    var asking by remember { mutableStateOf<Ask?>(null) }
    val today = VoyageBridge.localDay(nowMs())
    val days = remember(data.watched, today) { data.watched.groupBy { if (it.at <= 0) "Earlier" else TubeRules.heading(VoyageBridge.localDay(it.at), today) } }
    val sendable = days["Today"].orEmpty().map { it.video }
    Page(if (tab == SAVED) data.saved.firstOrNull()?.tint else data.watched.firstOrNull()?.video?.tint) {
        item(key = "title") { Heading("My List", 28) }
        item(key = "tabs") { Chips(listOf(SAVED, HISTORY), tab) { tab = it } }
        if (tab == SAVED) {
            if (data.saved.isEmpty()) item(key = "none") { Note("Nothing saved yet. Tap My List under a video to keep it here.") }
            items(data.saved, key = { it.id }) { v -> VideoCard(v) { asking = Ask("Remove \"${v.title}\" from My List?") { TubeStore.toggleSaved(v) } } }
            if (data.playlists.isNotEmpty()) item(key = "lists-title") { Heading("Playlists", 22) }
            items(data.playlists, key = { it.url }) { p ->
                Box(Modifier.padding(horizontal = 16.dp)) { PlaylistRow(p) { asking = Ask("Remove \"${p.name}\" from My List?") { TubeStore.keep(p) } } }
            }
        } else {
            if (data.watched.isEmpty()) item(key = "none") { Note("What you watch in MugiTube shows up here.") }
            if (sendable.isNotEmpty() && TubeBridge.openList != null) item(key = "send") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Pill("Send today's list to YouTube") { TubeBridge.openList?.invoke(sendable) }
                    Text("Opens ${if (sendable.size == 1) "this video" else "these ${minOf(sendable.size, 50)} videos"} as one list on YouTube. Save it there to see it on your TV and computer.", color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
            for ((day, seen) in days) {
                item(key = "day-$day") { Heading(day, 20) }
                items(seen, key = { "h" + it.video.id }) { w ->
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        ShortRow(w.video, dots(w.video.channel, if (w.unfinished) TubeRules.left(w.position, w.length) else ""), onHold = { asking = Ask("Remove \"${w.video.title}\" from History?") { TubeStore.forget(w.video.id) } }) { TubeBridge.open?.invoke(w.video) }
                    }
                }
            }
        }
    }
    asking?.let { AskDialog(it) { asking = null } }
}

private const val SAVED = "Saved"
private const val HISTORY = "History"

internal class Ask(val question: String, val yes: String = "Remove", val action: () -> Unit)

@Composable
internal fun AskDialog(ask: Ask, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDone,
        containerColor = TubeColors.Panel,
        text = { Text(ask.question, color = MugiModern.Text, fontSize = 16.sp, lineHeight = 22.sp) },
        confirmButton = { TextButton(onClick = { onDone(); ask.action() }) { Text(ask.yes, color = TubeColors.Orange, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDone) { Text("Keep", color = MugiModern.Text) } },
    )
}

@Composable
internal fun Heading(text: String, size: Int) {
    Text(
        text, color = MugiModern.Text, fontSize = size.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
    )
}

@Composable
internal fun Note(text: String, action: String? = null, site: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(22.dp)).background(TubeColors.Glass).padding(16.dp)) {
        Text(text, color = MugiModern.Text, fontSize = 15.sp, lineHeight = 21.sp)
        if (action != null) {
            Spacer(Modifier.height(10.dp))
            Pill(action, onClick = onAction)
        }
        if (site != null) {
            Spacer(Modifier.height(10.dp))
            SiteButton(site)
        }
    }
}

/** The way out when a list doesn't load: the same page on YouTube's own website, still inside Tube. */
@Composable
internal fun SiteButton(site: String, before: () -> Unit = {}) {
    Box(
        Modifier.heightIn(min = 46.dp).clip(CircleShape).background(TubeColors.Glass)
            .clickable(role = Role.Button) { before(); TubeBridge.openSite?.invoke(site) }.padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { Text("Use YouTube's website", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
internal fun Pill(text: String, icon: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 46.dp).clip(CircleShape).background(Color.White).clickable(role = Role.Button, onClick = onClick).padding(start = if (icon) 14.dp else 18.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon) { Icon(Icons.Rounded.PlayArrow, null, tint = TubeColors.Ink, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = TubeColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
internal fun FirstCard() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(24.dp)).background(TubeColors.Glass).padding(20.dp)) {
        Text("Follow your first channel", color = MugiModern.Text, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("Search for a YouTube channel you like and tap Follow. Its new videos show up here.", color = MugiModern.Text, fontSize = 15.sp, lineHeight = 21.sp)
        Spacer(Modifier.height(14.dp))
        Pill("Search") { TubeNav.go(TubeNav.Page.SEARCH) }
    }
}

@Composable
internal fun ChannelFace(name: String, image: String?, size: Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Color(0xFF2B2D38)), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase(), color = Color.White, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold)
        if (image != null) AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChannelTile(c: TubeChannel, on: Boolean, onTap: () -> Unit, onHold: () -> Unit) {
    Column(
        Modifier.width(78.dp).clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClickLabel = if (on) "Show every channel" else "Show only ${c.name}", onLongClickLabel = "Stop following", onLongClick = onHold, onClick = onTap)
            .semantics { selected = on }.padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(62.dp).border(3.dp, if (on) TubeColors.Orange else Color(0x38FFFFFF), CircleShape), contentAlignment = Alignment.Center) { ChannelFace(c.name, c.image, 50.dp) }
        Text(c.name, color = MugiModern.Text, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun AddTile(onTap: () -> Unit) {
    Column(
        Modifier.width(78.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Find a channel", onClick = onTap).padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(62.dp).border(2.dp, TubeColors.Orange.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = TubeColors.Orange) }
        Text("Add", color = MugiModern.Text, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
internal fun FollowButton(on: Boolean, onTap: () -> Unit) {
    Box(
        Modifier.heightIn(min = 46.dp).clip(CircleShape).background(if (on) TubeColors.Glass else Color.White)
            .clickable(role = Role.Button, onClickLabel = if (on) "Stop following" else "Follow", onClick = onTap).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { Text(if (on) "Following" else "Follow", color = if (on) Color.White else TubeColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
private fun ChannelRow(c: TubeChannel, on: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Open channel") { TubeBridge.openChannel?.invoke(c) },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ChannelFace(c.name, c.image, 50.dp)
            Text(c.name, color = MugiModern.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        FollowButton(on) { if (on) TubeStore.unfollow(c.url) else TubeStore.follow(c) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VideoCard(v: TubeVideo, onHold: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(22.dp))
            .combinedClickable(onClickLabel = "Play", onLongClickLabel = if (onHold != null) "Remove" else null, onLongClick = onHold) { TubeBridge.open?.invoke(v) },
    ) {
        VideoPicture(v, Modifier.fillMaxWidth().aspectRatio(16f / 9f), 22.dp, large = true)
        Text(v.title, color = MugiModern.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 9.dp))
        val under = listOf(v.channel, TubeRules.ago(v.at, nowMs())).filter { it.isNotBlank() }.joinToString(", ")
        if (under.isNotEmpty()) Text(under, color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
    }
}

/** A video's picture with its length, and an orange line when you've watched some of it. */
@Composable
internal fun VideoPicture(v: TubeVideo, modifier: Modifier, corner: Dp, large: Boolean = false) {
    val parts by TubeStore.parts.collectAsState()
    val shape = RoundedCornerShape(corner)
    Box(modifier.clip(shape).background(TubeColors.Panel)) {
        if (large) SharpPicture(v, Modifier.fillMaxSize()) else AsyncImage(model = v.picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        val length = TubeRules.clock(v.seconds)
        val part = parts[v.id]
        if (length.isNotEmpty()) Text(
            length, color = Color.White, fontSize = if (large) 13.sp else 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.BottomEnd).padding(if (large) 11.dp else 7.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xA8070709)).padding(horizontal = 7.dp, vertical = 2.dp),
        )
        if (part != null) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x66FFFFFF)).semantics { contentDescription = "Watched" }) {
            Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(TubeColors.Orange))
        }
        // a thin light edge, so dark pictures don't melt into the page
        if (corner > 0.dp) Box(Modifier.matchParentSize().border(1.dp, Color(0x1AFFFFFF), shape))
    }
}
