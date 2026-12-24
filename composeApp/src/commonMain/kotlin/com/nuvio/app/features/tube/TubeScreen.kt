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
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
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
import com.nuvio.app.voyage.nowMs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal object TubeColors {
    val Orange = Color(0xFFFF9A6B)
    val Ink = Color(0xFF331005)
    val Page = Color(0xFF180A05)
    val Panel = Color(0xFF3A1B10)
    val Soft = Color(0xFFDCC9BF)
}

/** Which of Tube's own pages shows. The bottom bar's Home, Search and My List drive it while you're in Tube. */
object TubeNav {
    enum class Page { HOME, SEARCH, LIST }

    val page = MutableStateFlow(Page.HOME)
    val toTop = MutableStateFlow(0)

    /** Tapping the page you're on goes back to its top. */
    fun go(to: Page) { if (page.value == to) toTop.value++ else page.value = to }
}

/** Tube (owner-approved mockup "Tube: home", Dec 23): what you were watching, your channels, and what's new on them. */
@Composable
fun TubeScreen(modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) { TubeStore.ensureLoaded(); TubeFeed.ensureLoaded() }
    val page by TubeNav.page.collectAsState()
    PlatformBackHandler(enabled = page != TubeNav.Page.HOME) { TubeNav.page.value = TubeNav.Page.HOME }
    val ground = tubePage()
    Box(
        modifier.fillMaxSize().drawBehind {
            drawRect(ground)
            if (ground == Color.Black) return@drawBehind
            fun glow(x: Float, y: Float, r: Float, c: Color) {
                val at = Offset(size.width * x, size.height * y)
                val radius = minOf(size.width, size.height) * r
                drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), at, radius), radius, at)
            }
            glow(0.86f, 0.08f, 1.1f, Color(0x52FF7038))
            glow(0f, 0.82f, 1f, Color(0x52AA3A1E))
        },
    ) {
        when (page) {
            TubeNav.Page.HOME -> TubeHome()
            TubeNav.Page.SEARCH -> TubeSearch()
            TubeNav.Page.LIST -> TubeList()
        }
    }
}

@Composable
private fun Page(onTopAgain: () -> Unit = {}, content: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    val again by androidx.compose.runtime.rememberUpdatedState(onTopAgain)
    LaunchedEffect(Unit) {
        val seen = TubeNav.toTop.value
        TubeNav.toTop.collect {
            if (it == seen) return@collect
            // already at the top: look for something new
            if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) again() else list.animateScrollToItem(0)
        }
    }
    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 14.dp,
            bottom = MugiBarSpace.height.value + 20.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

private const val FOR_YOU = "For you"
private const val FOLLOWING = "Following"
private const val MUSIC = "Music"
private const val GAMING = "Gaming"

/** Home (owner-approved mockup "Home that never runs out", Dec 24). What was here before is still on top. */
@Composable
private fun TubeHome() {
    val data by TubeStore.state.collectAsState()
    val feed by TubeFeed.state.collectAsState()
    val feedLoading by TubeFeed.loading.collectAsState()
    val failed by TubeFeed.failed.collectAsState()
    val forYou by TubeForYou.state.collectAsState()
    var chip by rememberSaveable { mutableStateOf(FOR_YOU) }
    var only by rememberSaveable { mutableStateOf<String?>(null) }
    var again by remember { mutableIntStateOf(0) }
    var asking by remember { mutableStateOf<Ask?>(null) }
    var options by remember { mutableStateOf(false) }
    var shelf by remember { mutableStateOf<Pair<String, List<TubeVideo>?>?>(null) }
    val scope = rememberCoroutineScope()
    val keys = data.channels.map { it.key }
    // the first two videos you watch or save change what Home shows
    val known = minOf(2, data.watched.size + data.saved.size)
    LaunchedEffect(keys, again, known) {
        TubeFeed.refresh(data.channels, force = again > 0)
        TubeForYou.start(force = again > 0)
    }
    // not kept waiting by your channels the very first time
    LaunchedEffect(Unit) { if (TubeForYou.state.value.videos.isEmpty()) TubeForYou.start() }
    LaunchedEffect(chip, again) {
        val kind = when (chip) { MUSIC -> "music"; GAMING -> "gaming"; else -> null }
        if (kind != null) {
            shelf = null
            shelf = chip to orNull { TubeForYou.shelf(kind) }
        }
    }
    val picked = data.channels.firstOrNull { it.key == only }
    val mine = remember(feed, keys, picked) { feed.videos(data.channels, picked?.key) }
    val following = chip == FOLLOWING || (chip == FOR_YOU && picked != null)

    androidx.compose.foundation.layout.BoxWithConstraints {
        // two next to each other on a wide screen (unfolded, tablet)
        val across = if (maxWidth >= 600.dp) 2 else 1
        Page(onTopAgain = { again++ }) {
            item(key = "title") {
                Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Heading("Tube", 26) }
                    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { options = true }.semantics { contentDescription = "Tube settings" }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Settings, null, tint = MugiModern.Text)
                    }
                }
            }
            item(key = "chips") { Chips(listOf(FOR_YOU, FOLLOWING, MUSIC, GAMING), chip) { chip = it; only = null } }
            if (chip == FOR_YOU) data.carryOn?.let { w ->
                item(key = "resume") { ResumeCard(w, { TubeBridge.open?.invoke(w.video) }) { asking = Ask("Take \"${w.video.title}\" off this card?") { TubeStore.forget(w.video.id) } } }
            }
            if (data.channels.isEmpty() && chip == FOLLOWING) {
                item(key = "first") { FirstCard() }
                return@Page
            }
            if (data.channels.isNotEmpty() && (chip == FOR_YOU || chip == FOLLOWING)) {
                item(key = "channels-title") { Heading("Your channels", 20) }
                item(key = "channels") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(data.channels, key = { it.key }) { c ->
                            ChannelTile(c, on = c.key == picked?.key, onTap = { only = if (only == c.key) null else c.key }) {
                                asking = Ask("Stop following ${c.name}?", "Stop following") { TubeStore.unfollow(c.url) }
                            }
                        }
                        item(key = "add") { AddTile { TubeNav.go(TubeNav.Page.SEARCH) } }
                    }
                }
            }
            if (following) {
                item(key = "new-title") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f, fill = false)) { Heading(picked?.let { "New from ${it.name}" } ?: "New videos", 20) }
                        if (feedLoading) CircularProgressIndicator(Modifier.size(20.dp), color = TubeColors.Orange, strokeWidth = 2.dp)
                    }
                }
                val missing = failed.any { k -> if (picked != null) k == picked.key else k in keys }
                if (missing && !feedLoading) item(key = "failed") {
                    Note(if (mine.isEmpty()) "YouTube didn't answer. Check your connection." else "Some channels didn't load just now.", "Try again", picked?.url ?: TubeRules.SITE) { again++ }
                }
                if (mine.isEmpty() && !missing && !feedLoading) item(key = "none") { Note("No videos here yet.") }
                cards(mine.map { v -> if (v.face != null) v else v.copy(face = data.channels.firstOrNull { v.isFrom(it) }?.image) }, across)
            } else if (chip == FOR_YOU) {
                cards(forYou.videos, across)
                when {
                    forYou.failed -> item(key = "more-failed") {
                        Note("YouTube didn't answer. Check your connection.", "Try again", TubeRules.SITE) { if (forYou.videos.isEmpty()) again++ else scope.launch { TubeForYou.more() } }
                    }
                    forYou.videos.isEmpty() -> item(key = "busy") { Busy() }
                    !forYou.end -> item(key = "more-${forYou.videos.size}") { LaunchedEffect(Unit) { TubeForYou.more() }; Busy() }
                }
            } else {
                val now = shelf?.takeIf { it.first == chip }
                when {
                    now == null -> item(key = "busy") { Busy() }
                    now.second.isNullOrEmpty() -> item(key = "shelf-failed") { Note("YouTube didn't answer. Check your connection.", "Try again", TubeRules.searchPage(chip)) { again++ } }
                    else -> cards(now.second.orEmpty(), across)
                }
            }
        }
    }
    asking?.let { AskDialog(it) { asking = null } }
    if (options) TubeOptions { options = false }
}

private fun LazyListScope.cards(videos: List<TubeVideo>, across: Int) {
    if (across == 1) items(videos, key = { it.id }) { v -> FeedCard(v) }
    else items(videos.chunked(across), key = { "r" + it.first().id }) { row ->
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { v -> FeedCard(v, Modifier.weight(1f)) }
            repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
        }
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
    Page {
        item(key = "title") { Heading("Search", 26) }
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

@Composable
private fun TubeList() {
    val data by TubeStore.state.collectAsState()
    var asking by remember { mutableStateOf<Ask?>(null) }
    Page {
        item(key = "title") { Heading("My List", 26) }
        if (data.saved.isEmpty()) item(key = "none") { Note("Nothing saved yet. Tap My List under a video to keep it here.") }
        items(data.saved, key = { it.id }) { v -> VideoCard(v) { asking = Ask("Remove \"${v.title}\" from My List?") { TubeStore.toggleSaved(v) } } }
        if (data.playlists.isNotEmpty()) item(key = "lists-title") { Heading("Playlists", 20) }
        items(data.playlists, key = { it.url }) { p ->
            Box(Modifier.padding(horizontal = 16.dp)) { PlaylistRow(p) { asking = Ask("Remove \"${p.name}\" from My List?") { TubeStore.keep(p) } } }
        }
    }
    asking?.let { AskDialog(it) { asking = null } }
}

private class Ask(val question: String, val yes: String = "Remove", val action: () -> Unit)

@Composable
private fun AskDialog(ask: Ask, onDone: () -> Unit) {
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(18.dp)).background(TubeColors.Orange.copy(alpha = 0.12f)).padding(16.dp)) {
        Text(text, color = Color(0xFFF0DCD1), fontSize = 15.sp, lineHeight = 21.sp)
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
        Modifier.heightIn(min = 46.dp).clip(CircleShape).border(1.dp, TubeColors.Orange, CircleShape)
            .clickable(role = Role.Button) { before(); TubeBridge.openSite?.invoke(site) }.padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { Text("Use YouTube's website", color = TubeColors.Orange, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
internal fun Pill(text: String, icon: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 46.dp).clip(CircleShape).background(TubeColors.Orange).clickable(role = Role.Button, onClick = onClick).padding(start = if (icon) 14.dp else 18.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon) { Icon(Icons.Rounded.PlayArrow, null, tint = TubeColors.Ink, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = TubeColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun FirstCard() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp)).background(TubeColors.Orange.copy(alpha = 0.12f)).padding(20.dp)) {
        Text("Follow your first channel", color = MugiModern.Text, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("Search for a YouTube channel you like and tap Follow. Its new videos show up here.", color = Color(0xFFF0DCD1), fontSize = 15.sp, lineHeight = 21.sp)
        Spacer(Modifier.height(14.dp))
        Pill("Search") { TubeNav.go(TubeNav.Page.SEARCH) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ResumeCard(w: TubeWatched, onOpen: () -> Unit, onHold: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val dark = Color(0xFF1C0B06)
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 220.dp).clip(shape).background(dark).border(1.dp, Color(0x33FFFFFF), shape)
            .combinedClickable(onClickLabel = "Resume ${w.video.title}", onLongClickLabel = "Remove", onLongClick = onHold, onClick = onOpen),
    ) {
        AsyncImage(model = w.video.picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0.26f to dark, 0.62f to dark.copy(alpha = 0.6f), 1f to dark.copy(alpha = 0.1f))))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(0.68f).padding(18.dp)) {
            Text(w.video.title, color = Color(0xFFFFF6EC), fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 29.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text(listOf(w.video.channel, TubeRules.left(w.position, w.length)).filter { it.isNotBlank() }.joinToString(", "), color = Color(0xFFF0DCD1), fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (w.length > 0) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth(0.8f).height(4.dp).clip(CircleShape).background(Color(0x3DFFFFFF))) {
                    Box(Modifier.fillMaxWidth((w.position.toFloat() / w.length).coerceIn(0.02f, 1f)).fillMaxHeight().background(TubeColors.Orange))
                }
            }
            Spacer(Modifier.height(12.dp))
            Pill("Resume", icon = true, onClick = onOpen)
        }
    }
}

@Composable
internal fun ChannelFace(name: String, image: String?, size: Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Color(0xFF6B2E18)), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase(), color = Color(0xFFFFE3D3), fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold)
        if (image != null) AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelTile(c: TubeChannel, on: Boolean, onTap: () -> Unit, onHold: () -> Unit) {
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
private fun AddTile(onTap: () -> Unit) {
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
        Modifier.heightIn(min = 46.dp).clip(CircleShape).background(if (on) Color.Transparent else TubeColors.Orange).border(1.dp, TubeColors.Orange, CircleShape)
            .clickable(role = Role.Button, onClickLabel = if (on) "Stop following" else "Follow", onClick = onTap).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { Text(if (on) "Following" else "Follow", color = if (on) TubeColors.Orange else TubeColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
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
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(18.dp))
            .combinedClickable(onClickLabel = "Play", onLongClickLabel = if (onHold != null) "Remove" else null, onLongClick = onHold) { TubeBridge.open?.invoke(v) },
    ) {
        VideoPicture(v, Modifier.fillMaxWidth().aspectRatio(16f / 9f), 18.dp)
        Text(v.title, color = MugiModern.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 9.dp))
        val under = listOf(v.channel, TubeRules.ago(v.at, nowMs())).filter { it.isNotBlank() }.joinToString(", ")
        if (under.isNotEmpty()) Text(under, color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
    }
}

@Composable
internal fun VideoPicture(v: TubeVideo, modifier: Modifier, corner: Dp) {
    Box(modifier.clip(RoundedCornerShape(corner)).background(TubeColors.Panel)) {
        AsyncImage(model = v.picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        val length = TubeRules.clock(v.seconds)
        if (length.isNotEmpty()) Text(
            length, color = Color.White, fontSize = 13.sp, lineHeight = 17.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xC7000000)).padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
