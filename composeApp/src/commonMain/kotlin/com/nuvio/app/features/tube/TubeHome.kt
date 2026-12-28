package com.nuvio.app.features.tube

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.nuvio.app.core.build.AppFeaturePolicy
import com.nuvio.app.mugi.MugiBarSpace
import com.nuvio.app.mugi.MugiModern
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.shorts.RosePill
import com.nuvio.app.features.shorts.UpdateSheet
import com.nuvio.app.features.shorts.label
import com.nuvio.app.features.updater.AppUpdaterPlatform
import com.nuvio.app.readmode.FenrirAppUpdates
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val FOR_YOU = "For you"
private const val FOLLOWING = "Following"
private const val MUSIC = "Music"
private const val GAMING = "Gaming"

/** The sharpest picture YouTube has: older and smaller videos only have the ordinary one. */
@Composable
internal fun SharpPicture(v: TubeVideo, modifier: Modifier, otherwise: String = v.picture) {
    var plain by remember(v.id) { mutableStateOf(false) }
    AsyncImage(model = if (plain) otherwise else v.sharp, contentDescription = null, contentScale = ContentScale.Crop, onError = { plain = true }, modifier = modifier)
}

/**
 * The colors of a picture, spread softly over the page behind it and fading out at the bottom. The picture is loaded
 * very small, so it costs next to nothing and has no shapes left, also on phones that can't blur.
 */
@Composable
internal fun TubeWash(picture: String?, modifier: Modifier = Modifier, fade: Boolean = true, dim: Float = 0.42f) {
    val data by TubeStore.state.collectAsState()
    if (data.black || picture == null) return
    val context = LocalPlatformContext.current
    Box(modifier) {
        Crossfade(picture, Modifier.fillMaxSize(), animationSpec = tween(900), label = "wash") { p ->
            val small = remember(p) { ImageRequest.Builder(context).data(p).size(24, 14).memoryCacheKey("$p#wash").build() }
            AsyncImage(model = small, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(44.dp))
        }
        val page = TubeColors.Page
        Box(Modifier.matchParentSize().background(if (fade) Brush.verticalGradient(0f to page.copy(alpha = dim), 0.45f to page.copy(alpha = dim + 0.13f), 1f to page) else Brush.verticalGradient(listOf(page.copy(alpha = dim), page.copy(alpha = dim)))))
    }
}

/** Home (owner-approved mockup "Premium look", Dec 24): the page takes on the colors of the videos you're looking at. */
@Composable
internal fun TubeHome() {
    val data by TubeStore.state.collectAsState()
    val feed by TubeFeed.state.collectAsState()
    val feedLoading by TubeFeed.loading.collectAsState()
    val failed by TubeFeed.failed.collectAsState()
    val picks by TubeForYou.state.collectAsState()
    val hide = data.hideMembers
    val forYou = remember(picks, hide) { if (!hide) picks else picks.copy(videos = picks.videos.unlocked(true), because = picks.because.map { it.copy(videos = it.videos.unlocked(true)) }.filter { it.videos.isNotEmpty() }) }
    var chip by rememberSaveable { mutableStateOf(FOR_YOU) }
    var only by rememberSaveable { mutableStateOf<String?>(null) }
    var again by remember { mutableIntStateOf(0) }
    var asking by remember { mutableStateOf<Ask?>(null) }
    var options by remember { mutableStateOf(false) }
    var alerts by rememberSaveable { mutableStateOf(false) }
    var shelf by remember { mutableStateOf<Pair<String, List<TubeVideo>?>?>(null) }
    var music by remember { mutableStateOf<List<TubeVideo>>(emptyList()) }
    val signedIn by TubeBridge.signedIn.collectAsState()
    val subs by TubeSubs.state.collectAsState()
    val round by TubeForYou.round.collectAsState()
    val scope = rememberCoroutineScope()
    val keys = data.channels.map { it.key }
    // the first two videos you watch or save change what Home shows
    val known = minOf(2, data.watched.size + data.saved.size)
    LaunchedEffect(keys, again, known, signedIn) {
        TubeBridge.checkSignIn?.invoke()
        if (TubeBridge.signedIn.value) TubeSubs.ensureLoaded() else TubeSubs.forget()
        // YouTube's own picks don't have to wait for your channels
        if (TubeBridge.signedIn.value || TubeForYou.state.value.videos.isEmpty()) TubeForYou.start(force = again > 0)
        TubeFeed.refresh(data.channels, force = again > 0)
        if (!TubeForYou.state.value.yours) TubeForYou.start(force = again > 0 && !TubeBridge.signedIn.value)
    }
    LaunchedEffect(signedIn, keys.isEmpty()) {
        val phone = TubeBridge.phone ?: return@LaunchedEffect
        phone.sync()
        if (signedIn && (data.alerts || data.alertsLive) && !phone.allowed() && phone.firstTime()) phone.ask()
    }
    LaunchedEffect(again, forYou.music) { if (forYou.music) music = orNull { TubeForYou.shelf("music") }.orEmpty() }
    LaunchedEffect(chip, again) {
        val kind = when (chip) { MUSIC -> "music"; GAMING -> "gaming"; else -> null }
        if (kind != null) {
            shelf = null
            shelf = chip to orNull { TubeForYou.shelf(kind) }
        }
    }
    // the channels you follow here and on YouTube
    val following = remember(data.channels, subs) { TubeSubs.all(data.channels, subs) }
    val picked = following.firstOrNull { it.key == only }
    val forced = remember { mutableIntStateOf(0) }
    LaunchedEffect(chip, again, signedIn) {
        if (chip != FOLLOWING || !signedIn) return@LaunchedEffect
        val force = again != forced.intValue
        forced.intValue = again
        TubeSubs.refresh(force)
    }
    // one from YouTube only: its own videos are read when you tap it
    LaunchedEffect(picked?.key, again) { picked?.takeIf { it.key !in keys }?.let { TubeFeed.refresh(listOf(it)) } }
    val mine = remember(feed, following, picked, subs, hide) {
        val faces = following.associate { it.key to it.image }
        val list = if (picked == null) TubeSubs.videos(feed.videos(data.channels, null), subs, following)
        else (feed.videos(following, picked.key) + subs.videos.filter { it.isFrom(picked) }).distinctBy { it.id }.sortedByDescending { it.at }
        list.unlocked(hide).map { v -> if (v.face != null || v.channelUrl.isEmpty()) v else v.copy(face = faces[TubeRules.channelKey(v.channelUrl)]) }
    }
    val now = remember(shelf, chip, hide) { shelf?.takeIf { it.first == chip }?.let { (kind, videos) -> kind to videos?.unlocked(hide) } }
    val resume = data.carryOn
    val large = forYou.videos.take(if (resume == null) 5 else 4)
    val rest = forYou.videos.drop(large.size)

    val list = rememberLazyListState()
    val renew = rememberTubeRefresh()
    val looking by rememberUpdatedState(chip to picked)
    val refresh: () -> Unit = {
        renew.go {
            val (here, one) = looking
            TubeBridge.checkSignIn?.invoke()
            val account = TubeBridge.signedIn.value
            when (here) {
                FOR_YOU -> coroutineScope {
                    val before = TubeForYou.state.value.videos
                    val job = launch {
                        // without an account the picks also come from your channels
                        if (!account) TubeFeed.refresh(TubeStore.state.value.channels, force = true)
                        TubeForYou.start(force = true)
                    }
                    // the circle goes as soon as there's something new; the rows about what you watched follow by themselves
                    while (job.isActive && TubeForYou.state.value.videos === before) delay(150)
                    val news = TubeForYou.state.value.videos !== before
                    job.cancel()
                    news || TubeForYou.justNow()
                }
                FOLLOWING -> coroutineScope {
                    val mineToo = if (account) launch { TubeSubs.refresh(force = true) } else null
                    val asked = (TubeStore.state.value.channels + listOfNotNull(one)).distinctBy { it.key }
                    TubeFeed.refresh(asked, force = true)
                    mineToo?.join()
                    (account && !TubeSubs.state.value.failed) || asked.isEmpty() || asked.any { it.key !in TubeFeed.failed.value }
                }
                else -> orNull { TubeForYou.shelf(if (here == MUSIC) "music" else "gaming", force = true) }?.takeIf { it.isNotEmpty() }?.also { if (looking.first == here) shelf = here to it } != null
            }
        }
    }
    LaunchedEffect(Unit) {
        val seen = TubeNav.toTop.value
        TubeNav.toTop.collect {
            if (it == seen) return@collect
            // already at the top: look for something new
            if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) refresh() else list.animateScrollToItem(0)
        }
    }
    LaunchedEffect(chip) { list.scrollToItem(0) }
    // newer picks only take the place of what you see while you're at the top
    LaunchedEffect(Unit) { snapshotFlow { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < 60 }.collect { TubeForYou.top(it) } }

    // the picture whose colors the page has: what's on top of the screen
    val songs = remember(forYou.music, music, hide) { if (forYou.music) music.unlocked(hide) else emptyList() }
    val tints = remember(chip, resume, forYou, mine, now, songs) {
        val out = mutableMapOf<Any, String>()
        fun add(videos: List<TubeVideo>) = videos.forEach { out[it.id] = it.tint; out["r" + it.id] = it.tint }
        when (chip) {
            FOR_YOU -> {
                (resume?.video ?: large.firstOrNull())?.let { out["large"] = it.tint }
                rest.firstOrNull()?.let { out["you"] = it.tint }
                forYou.because.forEach { out["b" + it.video.id] = it.video.tint }
                songs.firstOrNull()?.let { out["music"] = it.tint }
                add(rest)
            }
            FOLLOWING -> { mine.firstOrNull()?.let { out["channels"] = it.tint }; add(mine) }
            else -> add(now?.second.orEmpty())
        }
        out
    }
    var tint by remember { mutableStateOf<String?>(null) }
    val current by rememberUpdatedState(tints)
    LaunchedEffect(tints) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.let { all -> (all.drop(if (list.firstVisibleItemScrollOffset > 260) 1 else 0) + all).firstNotNullOfOrNull { current[it.key] } } }.collectLatest {
            if (tint != null) delay(220) // not for every card you fly past
            if (it != null) { tint = it; TubeNav.tint.value = it }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // two next to each other on a wide screen (unfolded, tablet)
        val across = if (maxWidth >= 600.dp) 2 else 1
        val cardWidth = minOf(340.dp, maxWidth * 0.8f)
        TubeWash(tint, Modifier.fillMaxSize())
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        TubePull(renew, top + 104.dp, refresh) {
        LazyColumn(
            state = list.also { com.nuvio.app.mugi.ReturnToTop(it) }, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = top + 112.dp, bottom = MugiBarSpace.height.value + 20.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            when (chip) {
                FOR_YOU -> {
                    if (resume != null || large.isNotEmpty()) item(key = "large") {
                        val row = rememberLazyListState()
                        LazyRow(state = row, flingBehavior = rememberSnapFlingBehavior(row), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (resume != null) item(key = "resume") {
                                LargeCard(resume.video, Modifier.width(cardWidth), resume) { asking = Ask("Take \"${resume.video.title}\" off this card? It stays in History.", "Take off") { TubeStore.putAway(resume.video.id) } }
                            }
                            items(large, key = { it.id }) { v -> LargeCard(v, Modifier.width(cardWidth), null, null) }
                        }
                    }
                    if (rest.isNotEmpty()) item(key = "you") { Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        if (forYou.yours) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Heading("From your YouTube", 24)
                            Text("Picked by YouTube for your account", color = Color(0xFFD6D8DE), fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 16.dp))
                        } else Heading(FOR_YOU, 24)
                        if (across == 1) {
                            FeedCard(rest.first())
                            if (rest.size >= 3) TwoVideos(rest[1], rest[2])
                        } else {
                            TwoVideos(rest.first(), rest.getOrNull(1))
                            if (rest.size >= 4) TwoVideos(rest[2], rest[3])
                        }
                    } }
                    forYou.because.firstOrNull()?.let { b -> item(key = "b" + b.video.id) { BecauseRow(b) } }
                    if (songs.size >= 3) item(key = "music") { MusicRow(songs.take(10), numbers = "music" in TubeBridge.charts) }
                    forYou.because.getOrNull(1)?.let { b -> item(key = "b" + b.video.id) { BecauseRow(b) } }
                    val more = rest.drop(if (across == 1) 3 else 4)
                    if (more.isNotEmpty()) {
                        item(key = "more-title") { Heading("More for you", 24) }
                        cards(more, across)
                    }
                    when {
                        forYou.failed -> item(key = "more-failed") {
                            Note("YouTube didn't answer. Check your connection.", "Try again", TubeRules.SITE) { if (picks.videos.isEmpty()) again++ else scope.launch { TubeForYou.more() } }
                        }
                        picks.videos.isEmpty() && picks.because.isEmpty() -> item(key = "busy") { Busy() }
                        !forYou.end && picks.videos.isNotEmpty() -> item(key = "more-${picks.videos.size}-$round") { LaunchedEffect(Unit) { TubeForYou.more() }; Busy() }
                    }
                }
                FOLLOWING -> {
                    if (signedIn && subs.failed && !subs.loading) item(key = "subs-failed") {
                        Note("The channels you follow on YouTube didn't load." + if (subs.why.isEmpty()) "" else "\nReason: ${subs.why}", "Try again", TubeMine.page(TubeMine.SUBS)) { again++ }
                    }
                    if (following.isEmpty() && signedIn && !subs.asked) item(key = "subs-busy") { Busy() }
                    else if (following.isEmpty()) { if (!subs.failed) item(key = "first") { FirstCard(signedIn) } }
                    else {
                        item(key = "channels") {
                            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(following, key = { it.key }) { c ->
                                    ChannelTile(c, on = c.key == picked?.key, onTap = { only = if (only == c.key) null else c.key }) {
                                        asking = if (c.key in keys) Ask("Stop following ${c.name}?", "Stop following") { TubeStore.unfollow(c.url) } else askOnYouTube(c)
                                    }
                                }
                                item(key = "add") { AddTile { TubeNav.go(TubeNav.Page.SEARCH) } }
                            }
                        }
                        item(key = "new-title") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f, fill = false)) { Heading(picked?.let { "New from ${it.name}" } ?: "New videos", 24) }
                                if (feedLoading || subs.loading) CircularProgressIndicator(Modifier.size(20.dp), color = TubeColors.Orange, strokeWidth = 2.dp)
                            }
                        }
                        val missing = failed.any { k -> if (picked != null) k == picked.key else k in keys }
                        if (missing && !feedLoading) item(key = "failed") {
                            Note(if (mine.isEmpty()) "YouTube didn't answer. Check your connection." else "Some channels didn't load just now.", "Try again", picked?.url ?: TubeRules.SITE) { again++ }
                        }
                        if (mine.isEmpty() && !missing && !feedLoading && !subs.loading) item(key = "none") { Note("No videos here yet.") }
                        cards(mine, across)
                        if (signedIn && picked == null && subs.more != null && !subs.failed && !subs.loading) item(key = "subs-more-${subs.videos.size}") { LaunchedEffect(Unit) { TubeSubs.more() }; Busy() }
                    }
                }
                else -> when {
                    now == null -> item(key = "busy") { Busy() }
                    now.second.isNullOrEmpty() -> item(key = "shelf-failed") { Note("YouTube didn't answer. Check your connection.", "Try again", TubeRules.searchPage(chip)) { again++ } }
                    else -> cards(now.second.orEmpty(), across)
                }
            }
        }
        }
        // the name goes away when you scroll; the tabs and the clock stay readable
        val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 40 } }
        Column(Modifier.fillMaxWidth().then(if (scrolled) Modifier.background(Brush.verticalGradient(0f to Color(0xF2070709), 0.8f to Color(0xD9070709), 1f to Color.Transparent)) else Modifier).padding(top = top + 6.dp, bottom = if (scrolled) 12.dp else 0.dp)) {
            if (!scrolled) Row(Modifier.fillMaxWidth().height(48.dp).padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("MugiTube", color = Color.White, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.6).sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 16.dp).semantics { heading() })
                TubeUpdateButton()
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { options = true }.semantics { contentDescription = "MugiTube settings" }, contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(40.dp).clip(CircleShape).background(TubeColors.Glass), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Settings, null, tint = Color.White, modifier = Modifier.size(21.dp)) } }
            }
            Chips(listOf(FOR_YOU, FOLLOWING, MUSIC, GAMING), chip) { chip = it; only = null }
        }
    }
    asking?.let { AskDialog(it) { asking = null } }
    if (options) TubeOptions(onAlerts = { alerts = true }) { options = false }
    if (alerts) TubeBridge.phone?.let { TubeAlertsPage(it) { alerts = false } }
}

/**
 * App updates without leaving MugiTube. A tap looks for one and shows it right away; when one is waiting, the button says
 * so. (The app's own message only shows in Watch, so a tap here seemed to do nothing: owner's report, Dec 24.)
 */
@Composable
private fun TubeUpdateButton() {
    if (!AppFeaturePolicy.inAppUpdaterEnabled || !AppUpdaterPlatform.isSupported) return
    val updater = FenrirAppUpdates.controller
    val state by updater.uiState.collectAsState()
    var tapped by remember { mutableStateOf(false) }
    var looking by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    val update = state.update
    LaunchedEffect(tapped, state.isChecking, update?.tag, state.errorMessage) {
        if (state.isChecking) { looking = tapped; return@LaunchedEffect }
        if (!looking) return@LaunchedEffect
        // the answer to your tap; when there's nothing new the updater says so itself
        looking = false
        tapped = false
        if (update != null) open = true
        else if (state.errorMessage != null) NuvioToastController.show("Couldn't look for an update. Check your internet and try again.")
    }
    if (update != null) {
        RosePill(state.label(), Icons.Rounded.SystemUpdate, { open = true }, Modifier.padding(end = 6.dp), color = TubeColors.Orange, ink = TubeColors.Ink)
        if (open) UpdateSheet(
            update, state, { if (state.downloadedApkPath != null) updater.installDownloadedUpdate() else updater.downloadUpdate() },
            color = TubeColors.Orange, ink = TubeColors.Ink, panel = TubeColors.Panel,
        ) { open = false }
        return
    }
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(enabled = !state.isChecking, role = Role.Button) { tapped = true; updater.checkForUpdates(force = true, showNoUpdateFeedback = true) }
            .semantics { contentDescription = "Update the app" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(TubeColors.Glass), contentAlignment = Alignment.Center) {
            if (state.isChecking) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
            else Icon(Icons.Rounded.SystemUpdate, null, tint = Color.White, modifier = Modifier.size(21.dp))
        }
    }
}

internal fun LazyListScope.cards(videos: List<TubeVideo>, across: Int) {
    if (across == 1) items(videos, key = { it.id }) { v -> FeedCard(v) }
    else items(videos.chunked(across), key = { "r" + it.first().id }) { row -> TwoVideos(row.first(), row.getOrNull(1), large = true) }
}

/** Two videos next to each other. */
@Composable
private fun TwoVideos(a: TubeVideo, b: TubeVideo?, large: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(if (large) 16.dp else 12.dp)) {
        listOf(a, b).forEach { v ->
            if (v == null) Spacer(Modifier.weight(1f))
            else if (large) FeedCard(v, Modifier.weight(1f), side = 0.dp)
            else Small(v, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Small(v: TubeVideo, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClickLabel = "Play") { TubeBridge.open?.invoke(v) }) {
        VideoPicture(v, Modifier.fillMaxWidth().aspectRatio(16f / 9f), 18.dp)
        Text(v.title, color = MugiModern.Text, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 9.dp))
        Text(v.channel, color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        Posted("", viewsOf(v), v.at, Modifier.padding(bottom = 9.dp))
    }
}

/** The big cards on top. The first is the video you were watching. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LargeCard(v: TubeVideo, modifier: Modifier, watched: TubeWatched?, onHold: (() -> Unit)?) {
    val shape = RoundedCornerShape(28.dp)
    val label = if (watched != null) "Resume" else "Play"
    Box(
        modifier.clip(shape).background(TubeColors.Panel).combinedClickable(onClickLabel = "$label ${v.title}", onLongClickLabel = if (onHold != null) "Take off" else null, onLongClick = onHold) { TubeBridge.open?.invoke(v) },
    ) {
        TubeWash(v.tint, Modifier.matchParentSize(), fade = false, dim = 0.5f)
        Column {
            Box {
                SharpPicture(v, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                val tag = Modifier.align(Alignment.TopStart).padding(12.dp)
                if (v.members) MembersTag(tag) else if (watched == null) NewTag(v.at, tag)
            }
            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 13.dp, bottom = 16.dp)) {
                Text(v.title, color = Color.White, fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = (-0.4).sp, fontWeight = FontWeight.Bold, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    dots(v.channel, watched?.let { TubeRules.left(it.position, it.length) }.orEmpty()), color = Color(0xFFE1E3E9), fontSize = 14.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp),
                )
                Row(Modifier.padding(top = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Pill(label, icon = true) { TubeBridge.open?.invoke(v) }
                    if (watched != null && watched.length > 0) Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(Color(0x47FFFFFF))) {
                        Box(Modifier.fillMaxWidth(watched.part).fillMaxHeight().background(TubeColors.Orange))
                    } else Posted("", viewsOf(v), v.at, Modifier.weight(1f), lines = 2)
                }
            }
        }
        Box(Modifier.matchParentSize().border(1.dp, Color(0x1FFFFFFF), shape))
    }
}

/** Videos that go with one you watched, with its name above them (owner's OK, Dec 24). */
@Composable
private fun BecauseRow(b: TubeForYou.Because) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AsyncImage(model = b.video.tint, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(60.dp).clip(RoundedCornerShape(17.dp)).background(TubeColors.Panel))
            Column(Modifier.weight(1f)) {
                Text("Because you watched", color = Color(0xFFD6D8DE), fontSize = 14.sp, lineHeight = 19.sp)
                Text(b.video.title, color = Color.White, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(b.videos, key = { it.id }) { v -> Small(v, Modifier.width(248.dp)) }
        }
    }
}

/** Music, with numbers when it's YouTube's own chart. */
@Composable
private fun MusicRow(videos: List<TubeVideo>, numbers: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Heading(MUSIC, 24)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            itemsIndexed(videos, key = { _, v -> v.id }) { i, v ->
                Box(Modifier.width(if (numbers) (if (i < 9) 196.dp else 236.dp) else 148.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClickLabel = "Play") { TubeBridge.open?.invoke(v) }) {
                    if (numbers) BasicText(
                        "${i + 1}", maxLines = 1, softWrap = false,
                        style = TextStyle(brush = Brush.verticalGradient(listOf(Color.White, Color(0x38FFFFFF))), fontSize = 118.sp, lineHeight = 118.sp, letterSpacing = (-8).sp, fontWeight = FontWeight.Bold),
                        modifier = Modifier.align(Alignment.TopStart).padding(top = 26.dp).clearAndSetSemantics { },
                    )
                    Column(Modifier.align(Alignment.TopEnd).width(142.dp)) {
                        // a square needs a picture without black edges
                        Box {
                            SharpPicture(v, Modifier.size(142.dp).clip(RoundedCornerShape(20.dp)).background(TubeColors.Panel).border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(20.dp)), otherwise = v.tint)
                            if (v.members) MembersTag(Modifier.align(Alignment.TopStart).padding(9.dp))
                        }
                        Text(v.title, color = Color.White, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                        Text(v.channel, color = TubeColors.Soft, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Posted("", "", v.at)
                    }
                }
            }
        }
    }
}
