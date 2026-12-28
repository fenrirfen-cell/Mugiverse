package com.nuvio.app.features.atlas

import com.nuvio.app.mugi.mugiPage
import com.nuvio.app.features.atlas.expansion.seed
import com.nuvio.app.features.atlas.expansion.xGlass
import com.nuvio.app.features.atlas.expansion.XGlass
import com.nuvio.app.mugi.mugiGlassCover
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.mugi.MugiAether
import com.nuvio.app.mugi.MugiModern
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Opened by the compass in Cinema (Modern). */
object AtlasNav {
    val open = MutableStateFlow(false)

    /** Atlas (and its pages) were put away only to show a title: bring them back once the main tabs are on top. */
    private var resumeAtlas = false

    /** Opening a title from Atlas or one of its pages: hide them (they come back with Back), never close them. */
    fun putAwayForDetails() {
        if (open.value) { resumeAtlas = true; open.value = false }
        com.nuvio.app.features.atlas.expansion.AtlasXNav.hideForDetails()
    }

    /** The main tabs are the top screen again (a details page was closed). */
    fun onTabsOnTop() {
        if (com.nuvio.app.features.atlas.expansion.AtlasXNav.consumeDetailsReturn()) {
            // the Library sent you to that page: back to the Library (its own screens are kept)
            com.nuvio.app.features.atlas.expansion.AtlasXNav.showAgain()
            com.nuvio.app.features.atlas.expansion.AtlasXHooks.returnToLibrary?.invoke()
            return
        }
        if (resumeAtlas) { resumeAtlas = false; open.value = true }
        com.nuvio.app.features.atlas.expansion.AtlasXNav.showAgain()
    }

    /** You closed Atlas yourself: don't bring it back later. */
    fun closedByUser() { resumeAtlas = false; open.value = false }
}

/**
 * What Atlas was showing (tab, category, Story Paths choices, expanded card, scroll of each tab). Kept while the app
 * runs — Atlas is a dialog that goes away while a details page is on top — so Back returns to the same place.
 * Reset when the profile changes.
 */
internal object AtlasViewState {
    private var profile: Any? = null
    var tab by mutableStateOf(0)
    var category by mutableStateOf("All")
    var order by mutableStateOf(PathOrder.STORY)
    var extras by mutableStateOf(true)
    var recaps by mutableStateOf(RecapMode.HIDE)
    var expanded by mutableStateOf<String?>(null)
    var communityPick by mutableStateOf(mapOf<String, Int>())
    private val lists = HashMap<Int, androidx.compose.foundation.lazy.LazyListState>()

    fun list(tab: Int): androidx.compose.foundation.lazy.LazyListState = lists.getOrPut(tab) { androidx.compose.foundation.lazy.LazyListState() }

    fun ensureProfile(id: Any?) {
        if (id == profile) return
        profile = id
        tab = 0; category = "All"; order = PathOrder.STORY; extras = true; recaps = RecapMode.HIDE
        expanded = null; communityPick = emptyMap(); lists.clear()
    }
}

private val OnAccent = Color(0xFF1A0A33)

/**
 * Atlas (Phase 1): Unexplored. Built on demand from what you've watched; Story Paths and Following
 * arrive in later phases. No synopses or episode titles (spoiler protection).
 */
@Composable
fun AtlasScreen(onDismiss: () -> Unit, onOpen: ((MetaPreview) -> Unit)?) {
    // Atlas is hidden for now (AppFeaturePolicy.atlasEnabled): never show it, and drop the open request
    if (!com.nuvio.app.core.build.AppFeaturePolicy.atlasEnabled) {
        androidx.compose.runtime.LaunchedEffect(Unit) { AtlasNav.closedByUser() }
        return
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val state by AtlasRepository.state.collectAsState()
        val scope = rememberCoroutineScope()
        AtlasViewState.ensureProfile(com.nuvio.app.features.profiles.ProfileRepository.activeProfileId)
        var tab by AtlasViewState::tab
        var category by AtlasViewState::category
        val store by AtlasStore.data.collectAsState()
        LaunchedEffect(Unit) {
            AtlasStore.ensureProfile(com.nuvio.app.features.profiles.ProfileRepository.activeProfileId)
            AtlasRepository.load()
        }
        // release alerts: dated upcoming entries of followed franchises, handed to the existing
        // release-notification scheduler (same setting / permission); nothing without a full date
        LaunchedEffect(state.franchises, store.follows) {
            if (state.franchises.isEmpty()) return@LaunchedEffect
            // one shared builder (Atlas expansion): follows minus muted Radar entries, plus opt-in plan reminders
            com.nuvio.app.features.atlas.expansion.AtlasAlerts.publish()
        }
        // categories stay separate in the view; the graph underneath is shared
        val kinds = mapOf("Movies" to "Movies", "TV Shows" to "TV", "Anime" to "Anime", "Asian Drama" to "Asian Drama")
        val shownState = state.copy(franchises = state.franchises.filter { category == "All" || it.kind == kinds[category] })
        val open: (AtlasEntry) -> Unit = { e ->
            val preview = if (e.aniListId != null) {
                com.nuvio.app.features.anidrama.atlasAniListPreview(e.aniListId, e.malId, e.openType == "movie", e.title, e.poster)
            } else {
                MetaPreview(id = e.openId, type = e.openType, name = e.title, poster = e.poster)
            }
            // hidden, not closed: Back from the details page returns to Atlas exactly as it was
            AtlasNav.putAwayForDetails()
            onOpen?.invoke(preview)
        }
        com.nuvio.app.mugi.ToTopHost(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().mugiPage(MugiModern.Background).padding(
                top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ),
        ) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = MugiModern.Text) }
                Text("Atlas", color = MugiModern.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = { scope.launch { AtlasRepository.load(force = true) } }, enabled = !state.loading) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Atlas", tint = MugiModern.Muted)
                }
            }
            if (state.loading && state.franchises.isNotEmpty()) {
                androidx.compose.material3.LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp), color = MugiAether.Accent, trackColor = Color.Transparent,
                )
                Text("Refreshing…", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
            }
            Tabs(tab) { tab = it }
            CategoryChips(listOf("All") + kinds.keys, category) { category = it }
            when (tab) {
                0 -> Unexplored(shownState, open, store)
                1 -> StoryPaths(shownState, open, store)
                else -> Following(shownState, open, store)
            }
        }
        }
    }
}

@Composable
private fun Tabs(selected: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().height(42.dp).clip(shape)
                .background(com.nuvio.app.mugi.MugiGlass.Smoke).border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, shape).padding(3.dp),
        ) {
            listOf("Unexplored", "Story Paths", "Following").forEachIndexed { i, l ->
                val on = i == selected
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(shape).background(if (on) MugiAether.Accent else Color.Transparent)
                        .clickable(role = Role.Tab, onClickLabel = l) { onSelect(i) }.semantics { this.selected = on },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(l, color = if (on) OnAccent else MugiModern.Text, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Unexplored(state: AtlasRepository.State, open: (AtlasEntry) -> Unit, store: AtlasStore.Data) {
    when {
        state.loading && state.franchises.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MugiAether.Accent)
        }
        state.franchises.none { it.unexplored.isNotEmpty() } -> Text(
            state.error ?: "Nothing left to explore yet. Watch a movie or show and Atlas finds its sequels, missing seasons, specials and more.",
            color = MugiModern.Muted, fontSize = 14.sp, modifier = Modifier.padding(24.dp),
        )
        else -> LazyColumn(state = AtlasViewState.list(0).also { com.nuvio.app.mugi.ReturnToTop(it) }, contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                val note = buildList {
                    if (state.error != null) add("Showing saved results — Atlas couldn't refresh.")
                    if (state.unlinked > 0) add(
                        "Couldn't link to TMDB or AniList yet: " + state.unlinkedTitles.take(5).joinToString(", ") +
                            (if (state.unlinkedTitles.size > 5) " and ${state.unlinkedTitles.size - 5} more" else ""),
                    )
                    state.builtAtEpochMs?.let { t ->
                        val mins = ((com.nuvio.app.features.anidrama.AniDramaTime.nowEpochMs() - t) / 60_000).coerceAtLeast(0)
                        add(if (mins < 1) "Updated just now" else "Updated $mins min ago")
                    }
                    add("Sources: TMDB, AniList. Only relationships they state are shown.")
                }.joinToString("\n")
                Text(note, color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            items(state.franchises.filter { it.unexplored.isNotEmpty() }, key = { it.key }) { f -> FranchiseCard(f, open, f.key in store.follows) }
        }
    }
}


@Composable
private fun EntryCard(e: AtlasEntry, onClick: () -> Unit) {
    val (chip, chipColor) = when {
        e.status == AtlasStatus.UPCOMING -> "Upcoming" to Color(0xFF8E8E99)
        e.role == AtlasRole.SKIPPABLE -> "Skippable recap" to Color(0xFF8E8E99)
        e.role == AtlasRole.OPTIONAL -> "Extra" to Color(0xFFB9BEC9)
        else -> "Main story" to MugiAether.Accent
    }
    Column(
        Modifier.width(118.dp).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Open ${e.title}", onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(MugiModern.SurfaceHigh)) {
            if (e.poster != null) AsyncImage(model = e.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().mugiGlassCover(com.nuvio.app.mugi.MugiAppStyle.modern, 10.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(chip, color = chipColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(e.title, color = MugiModern.Text, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(
                if (e.role == AtlasRole.MAIN) e.relation.label else "Optional · ${e.relation.label}",
                e.date?.let { if (e.status == AtlasStatus.UPCOMING) it else it.take(4) } ?: e.dateText ?: "Date not announced",
                e.detail,
            ).joinToString(" · "),
            color = MugiModern.Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
    }
}









/**
 * Remaining main-story time (known lengths only) and, when something is coming with a date, the
 * catch-up planner. Hidden when nothing is known; lengths are never estimated.
 */
@Composable
private fun TimeLeftLine(f: AtlasFranchise) {
    val (minutes, unknown) = f.mainTimeLeft
    val next = f.nextUpcoming
    val left = when {
        minutes > 0 && unknown > 0 -> "${atlasDuration(minutes)} left (+$unknown without a length)"
        minutes > 0 -> "${atlasDuration(minutes)} left"
        else -> null
    }
    val text = when {
        next != null && left != null -> "Catch up before ${next.title} (${next.date}): $left"
        next != null && f.main.complete -> "Caught up · ${next.title} on ${next.date}"
        left != null -> "Main story: $left"
        else -> null
    } ?: return
    Text(text, color = MugiAether.Accent, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

// ───────────── Modern Atlas presentation (owner's mockup 01 + approved corrections) ─────────────
// Layout and material only: every order, filter, follow, alert and expansion action is the same
// data as before. Nothing here invents dates, numbers, episodes or confidence.

private val AtlasCardShape = RoundedCornerShape(18.dp)

private fun Modifier.atlasGlass(shape: androidx.compose.ui.graphics.Shape = AtlasCardShape): Modifier =
    this.clip(shape).background(com.nuvio.app.mugi.MugiGlass.Smoke).border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, shape)

/** The next entry to watch: the first released, unfinished main-story entry in story order. */
private fun AtlasFranchise.nextEntry(): AtlasEntry? =
    unexplored.firstOrNull { it.role == AtlasRole.MAIN && it.status != AtlasStatus.UPCOMING }
        ?: unexplored.firstOrNull { it.status != AtlasStatus.UPCOMING }

@Composable
private fun FranchiseCard(f: AtlasFranchise, open: (AtlasEntry) -> Unit, followed: Boolean) {
    var showGaps by com.nuvio.app.features.atlas.expansion.AtlasKept.value(f.key, "atlas.gaps") { false }
    // featured franchise: frosted glass (Atlas reference)
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp).then(Modifier.xGlass(XGlass.Frosted, 22.dp))) {
        // artwork band with the franchise name over it (the franchise's own poster; nothing generated)
        Box(Modifier.fillMaxWidth().height(200.dp)) {
            if (f.poster != null) {
                AsyncImage(
                    model = f.poster, contentDescription = null, contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter, modifier = Modifier.matchParentSize(),
                )
            } else Box(Modifier.matchParentSize().background(MugiModern.SurfaceHigh))
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xF2101216))))
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(f.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 29.sp)
                Text(f.kind, color = Color(0xFFD5D9E0), fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            if (f.main.total > 0) {
                // finished entries, entries in progress and episodes apart (AtlasProgressRules): six episodes of a
                // season are never shown as plain "0 finished"; the bar follows episodes when they're known
                val s = f.progress
                val pct = (s.fraction * 100).toInt()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(AtlasProgressRules.line(s), color = MugiModern.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Text("$pct%", color = MugiModern.Text, fontSize = 15.sp)
                }
                AtlasProgressBar(s.fraction, Modifier.padding(top = 6.dp))
                if (f.optional.total > 0) Text("Extras ${f.optional.done} / ${f.optional.total}", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
            TimeLeftLine(f)
            f.communityOrdersLine?.let { Text(it, color = MugiModern.Muted, fontSize = 11.sp, maxLines = 2) }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigFollowButton(f.key, followed, Modifier.weight(1f))
                val next = f.nextEntry()
                if (next != null) {
                    Row(
                        Modifier.weight(1f).height(52.dp).atlasGlass(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button, onClickLabel = "Open next entry ${next.title}") { open(next) }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(androidx.compose.material.icons.Icons.Rounded.PlayArrow, contentDescription = null, tint = MugiModern.Text, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Next entry", color = MugiModern.Muted, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(next.title, color = MugiModern.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        AtlasToolTiles(f)
        if (f.gaps.isNotEmpty()) {
            Text(
                if (showGaps) f.gaps.joinToString("\n") { "• $it" } else "ⓘ Timeline incomplete · details",
                color = Color(0xFFFFB547), fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(6.dp))
                    .clickable(onClickLabel = "Show what's missing") { showGaps = !showGaps },
            )
        }
        if (f.unexplored.isNotEmpty()) {
            Text("Still to explore in this universe", color = MugiModern.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 6.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(f.unexplored, key = { it.key }) { e -> EntryCard(e) { open(e) } }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AtlasProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Color(0x26FFFFFF))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(50)).background(MugiAether.Accent))
    }
}

@Composable
private fun BigFollowButton(key: String, followed: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier.height(52.dp).clip(shape)
            .then(if (followed) Modifier.background(Color(0x297DD3FC)).border(1.dp, MugiAether.Accent, shape) else Modifier.background(MugiAether.Accent))
            .clickable(role = Role.Switch, onClickLabel = if (followed) "Stop following" else "Follow") { AtlasStore.setFollowed(key, !followed) }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            if (followed) androidx.compose.material.icons.Icons.Rounded.Check else androidx.compose.material.icons.Icons.Rounded.Add,
            contentDescription = null, tint = if (followed) MugiAether.Accent else OnAccent, modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(if (followed) "Following" else "Follow", color = if (followed) MugiAether.Accent else OnAccent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** The four confidence labels (owner's definitions); [None] = Unconfirmed. Never a percentage. */
@Composable
private fun ConfidenceChip(c: AtlasConfidence?) {
    val (label, color) = when (c) {
        AtlasConfidence.VERIFIED -> "Verified" to Color(0xFF4CD787)
        AtlasConfidence.HIGH -> "High Confidence" to MugiAether.Accent
        AtlasConfidence.COMMUNITY -> "Community" to Color(0xFFB9A4FF)
        AtlasConfidence.CUSTOM -> "Your order" to MugiModern.Text
        null -> "Unconfirmed" to MugiModern.Muted
    }
    Text(
        label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun ConfidenceLegend() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp).atlasGlass(RoundedCornerShape(12.dp))
            .horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Order confidence:", color = MugiAether.Accent, fontSize = 11.sp)
        ConfidenceChip(AtlasConfidence.VERIFIED)
        ConfidenceChip(AtlasConfidence.HIGH)
        ConfidenceChip(AtlasConfidence.COMMUNITY)
        ConfidenceChip(null)
    }
}

/** Story order (+ extras switch = Main / Complete story), Release order, or a Community order. */
internal enum class PathOrder(val label: String) { STORY("Story order"), RELEASE("Release order"), COMMUNITY("Community orders") }
internal enum class RecapMode(val label: String) { HIDE("Hide recaps"), INCLUDE("Include recaps"), ONLY("Recaps only") }

@Composable
private fun StoryPaths(state: AtlasRepository.State, open: (AtlasEntry) -> Unit, store: AtlasStore.Data) {
    var order by AtlasViewState::order
    var extras by AtlasViewState::extras
    var recaps by AtlasViewState::recaps
    var expanded by AtlasViewState::expanded
    var editing by remember { mutableStateOf<String?>(null) }
    // which community order each franchise shows (several can exist; shown separately, never merged)
    var communityPick by AtlasViewState::communityPick
    val hasCommunity = state.franchises.any { f -> f.tracks.any { it.outline.isNotEmpty() } }
    if (state.franchises.isEmpty()) {
        Unexplored(state, open, store)
        return
    }
    LazyColumn(state = AtlasViewState.list(1).also { com.nuvio.app.mugi.ReturnToTop(it) }, contentPadding = PaddingValues(bottom = 24.dp)) {
        item { PathControls(order, { order = it }, hasCommunity, extras, { extras = it }, recaps, { recaps = it }) }
        items(state.franchises, key = { "path-" + it.key }) { f ->
            val isOpen = expanded == f.key || (expanded == null && f == state.franchises.first())
            val custom = store.orders[f.key]
            val story = f.tracks.firstOrNull { !it.reference && it.keys.isNotEmpty() && it.outline.isEmpty() }
            val outlines = f.tracks.filter { it.outline.isNotEmpty() }
            val community = outlines.getOrNull(communityPick[f.key] ?: 0) ?: outlines.firstOrNull()
            val confidence: AtlasConfidence? = when {
                custom != null -> AtlasConfidence.CUSTOM
                order == PathOrder.COMMUNITY && community != null -> community.confidence
                order == PathOrder.STORY -> story?.confidence
                else -> null
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).atlasGlass()) {
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = if (isOpen) "Close path" else "Open path") { expanded = if (isOpen) "" else f.key }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(64.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(MugiModern.SurfaceHigh)) {
                        if (f.poster != null) AsyncImage(model = f.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().mugiGlassCover(true, 10.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.title, color = MugiModern.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            buildList {
                                add(f.kind)
                                if (f.main.total > 0) add(AtlasProgressRules.line(f.progress))
                                if (f.optional.total > 0) add("Extras ${f.optional.done}/${f.optional.total}")
                            }.joinToString(" · "),
                            color = MugiModern.Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        if (order != PathOrder.RELEASE || custom != null) Box(Modifier.padding(top = 4.dp)) { ConfidenceChip(confidence) }
                    }
                    FollowButton(f.key, f.key in store.follows)
                    Icon(
                        if (isOpen) androidx.compose.material.icons.Icons.Rounded.KeyboardArrowUp else androidx.compose.material.icons.Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null, tint = MugiModern.Muted,
                    )
                }
                if (isOpen) {
                    LaunchedEffect(f.key) { AtlasRepository.expandAnime(f.key); AtlasRepository.loadEpisodeGroups(f.key); AtlasRepository.attachReferenceOrders(f.key) }
                    com.nuvio.app.features.atlas.expansion.AtlasFranchiseActions(f)
                    if (f.key in state.expanding) {
                        Text("Loading the full story line…", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp, bottom = 6.dp))
                    }
                    val view = when {
                        order == PathOrder.RELEASE -> AtlasView.RELEASE
                        extras -> AtlasView.COMPLETE
                        else -> AtlasView.MAIN
                    }
                    val path = f.path(view, recaps != RecapMode.HIDE)
                    fun List<AtlasEntry>.shaped() = filter { e ->
                        (extras || e.role != AtlasRole.OPTIONAL) && (recaps != RecapMode.ONLY || e.role == AtlasRole.SKIPPABLE)
                    }
                    val titles = f.entries.associate { it.key to it.title }
                    // provenance: where the order comes from, never a stronger claim than the data allows
                    val provenance = when {
                        custom != null -> "Your own order"
                        order == PathOrder.COMMUNITY && community != null -> community.name + " · " + community.sources.joinToString(", ") +
                            (if (community.confidence == AtlasConfidence.VERIFIED) "" else " · user-made, not verified") +
                            (if (community.reference) " · separate from release and story order" else "")
                        order == PathOrder.COMMUNITY -> "No community order for this one — showing the story order"
                        view == AtlasView.RELEASE -> "Release dates from " + f.entries.map { it.source.label }.distinct().joinToString(" and ")
                        story != null -> buildString {
                            append("Source: ").append(story.sources.joinToString(", ")).append(" (one source)")
                            if (view == AtlasView.COMPLETE) append(" · extras sit after the entry they're linked to")
                            if (story.branched) append(" · the story branches; alternatives are listed")
                        }
                        else -> "No source gives a story order yet — shown by release date"
                    }
                    Text(provenance, color = MugiModern.Muted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp))
                    if (custom == null && order == PathOrder.COMMUNITY && community != null) {
                        if (outlines.size > 1) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                outlines.forEachIndexed { i, t ->
                                    val on = t == community
                                    Text(
                                        t.name, fontSize = 12.sp, maxLines = 1, color = if (on) OnAccent else MugiModern.Text,
                                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) MugiAether.Accent else Color.Transparent)
                                            .border(1.dp, if (on) androidx.compose.ui.graphics.SolidColor(MugiAether.Accent) else com.nuvio.app.mugi.MugiGlass.Edge, RoundedCornerShape(50))
                                            .clickable(role = Role.Tab) { communityPick = communityPick + (f.key to i) }
                                            .padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                            Text("Several community orders exist for this show; they're shown separately, never merged.", color = MugiModern.Muted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp))
                        }
                        // episode-level community order: the source's own sections, names only (spoiler-safe)
                        // a reference order lists every work in its own order; works found in this franchise open their details
                        val byKey = f.entries.associateBy { it.key }
                        community.outline.forEachIndexed { i, line ->
                            val e = community.outlineKeys.getOrNull(i)?.let { byKey[it] }
                            TimelineRow(e, i + 1, line, null, open, titles, last = i == community.outline.lastIndex)
                        }
                    } else {
                        val ordered = if (custom != null) {
                            val pos = custom.withIndex().associate { it.value to it.index }
                            f.entries.filter { recaps != RecapMode.HIDE || it.role != AtlasRole.SKIPPABLE }
                                .sortedWith(compareBy<AtlasEntry>({ pos[it.key] ?: Int.MAX_VALUE }, { it.date ?: "9999" })).shaped()
                        } else path.placed.shaped()
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Spacer(Modifier.weight(1f))
                            Text(
                                if (editing == f.key) "Done" else "Edit order", color = MugiAether.Accent, fontSize = 12.sp,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) {
                                    if (editing == f.key) editing = null else {
                                        if (custom == null) AtlasStore.setOrder(f.key, ordered.map { it.key } + path.unplaced.map { it.key })
                                        editing = f.key
                                    }
                                }.padding(4.dp),
                            )
                            if (custom != null) Text(
                                "Reset", color = MugiModern.Muted, fontSize = 12.sp,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { AtlasStore.setOrder(f.key, null); editing = null }.padding(4.dp),
                            )
                        }
                        if (ordered.isEmpty()) Text(
                            if (recaps == RecapMode.ONLY) "No recaps in this story." else "Nothing to show with these settings.",
                            color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(14.dp),
                        )
                        ordered.forEachIndexed { i, e ->
                            if (editing == f.key) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) { TimelineRow(e, i + 1, e.title, null, open, titles, last = i == ordered.lastIndex) }
                                    val keys = ordered.map { it.key }
                                    IconButton(onClick = { AtlasStore.setOrder(f.key, AtlasStore.moved(custom ?: keys, keys, i, up = true)) }, enabled = i > 0) {
                                        Icon(androidx.compose.material.icons.Icons.Rounded.KeyboardArrowUp, contentDescription = "Move ${e.title} up", tint = MugiModern.Text)
                                    }
                                    IconButton(onClick = { AtlasStore.setOrder(f.key, AtlasStore.moved(custom ?: keys, keys, i, up = false)) }, enabled = i < ordered.size - 1) {
                                        Icon(androidx.compose.material.icons.Icons.Rounded.KeyboardArrowDown, contentDescription = "Move ${e.title} down", tint = MugiModern.Text)
                                    }
                                }
                            } else TimelineRow(e, i + 1, e.title, null, open, titles, last = i == ordered.lastIndex)
                        }
                        if (custom == null) {
                            val unplaced = path.unplaced.shaped()
                            val announced = path.announced.shaped()
                            if (unplaced.isNotEmpty()) {
                                Text("Not placed (no reliable link or date)", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 2.dp))
                                unplaced.forEach { e -> TimelineRow(e, null, e.title, null, open, titles, last = true) }
                            }
                            if (announced.isNotEmpty()) {
                                Text("Announced · order not confirmed yet", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp, top = 8.dp, bottom = 2.dp))
                                announced.forEach { e -> TimelineRow(e, null, e.title, null, open, titles, last = true) }
                            }
                        }
                    }
                    if (f.basedOn.isNotEmpty()) Text(
                        "Crossroads · Based on " + f.basedOn.joinToString("; ") + " (AniList)",
                        color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp),
                    )
                    if (f.gaps.isNotEmpty()) Text(f.gaps.joinToString("\n") { "• $it" }, color = Color(0xFFFFB547), fontSize = 12.sp, modifier = Modifier.padding(14.dp))
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        item { ConfidenceLegend() }
    }
}

@Composable
private fun PathControls(
    order: PathOrder, onOrder: (PathOrder) -> Unit, hasCommunity: Boolean,
    extras: Boolean, onExtras: (Boolean) -> Unit,
    recaps: RecapMode, onRecaps: (RecapMode) -> Unit,
) {
    var orderMenu by remember { mutableStateOf(false) }
    var recapMenu by remember { mutableStateOf(false) }
    val pill = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Row(
                Modifier.height(42.dp).atlasGlass(pill).clickable(role = Role.DropdownList, onClickLabel = "Choose order") { orderMenu = true }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(order.label, color = MugiModern.Text, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Icon(androidx.compose.material.icons.Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = MugiModern.Text, modifier = Modifier.size(20.dp))
            }
            androidx.compose.material3.DropdownMenu(
                expanded = orderMenu, onDismissRequest = { orderMenu = false },
                shape = RoundedCornerShape(14.dp), containerColor = com.nuvio.app.mugi.MugiGlass.Panel,
                border = androidx.compose.foundation.BorderStroke(1.dp, com.nuvio.app.mugi.MugiGlass.Edge),
            ) {
                PathOrder.entries.filter { it != PathOrder.COMMUNITY || hasCommunity }.forEach { o ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text((if (o == order) "✓ " else "    ") + o.label, color = if (o == order) MugiAether.Accent else MugiModern.Text) },
                        onClick = { onOrder(o); orderMenu = false },
                    )
                }
            }
        }
        // Optional extras: off = main story only; on = complete story (extras in their story positions)
        Row(
            Modifier.height(42.dp).padding(horizontal = 4.dp).clickable(role = Role.Switch, onClickLabel = "Optional extras") { onExtras(!extras) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Optional extras", color = MugiModern.Text, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Spacer(Modifier.width(8.dp))
            androidx.compose.material3.Switch(
                checked = extras, onCheckedChange = onExtras,
                colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = MugiAether.Accent, checkedThumbColor = OnAccent),
            )
        }
        Box {
            Row(
                Modifier.height(42.dp).atlasGlass(pill).clickable(role = Role.DropdownList, onClickLabel = "Recaps") { recapMenu = true }.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(recaps.label, color = MugiModern.Text, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Icon(androidx.compose.material.icons.Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = MugiModern.Text, modifier = Modifier.size(20.dp))
            }
            androidx.compose.material3.DropdownMenu(
                expanded = recapMenu, onDismissRequest = { recapMenu = false },
                shape = RoundedCornerShape(14.dp), containerColor = com.nuvio.app.mugi.MugiGlass.Panel,
                border = androidx.compose.foundation.BorderStroke(1.dp, com.nuvio.app.mugi.MugiGlass.Edge),
            ) {
                RecapMode.entries.forEach { r ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text((if (r == recaps) "✓ " else "    ") + r.label, color = if (r == recaps) MugiAether.Accent else MugiModern.Text) },
                        onClick = { onRecaps(r); recapMenu = false },
                    )
                }
            }
        }
    }
}

/**
 * One numbered stop on the visual timeline: number on a vertical line, the entry's own artwork, title,
 * type facts, and its real status (completed / optional / recap / upcoming). Extras show where they belong.
 */
@Composable
private fun TimelineRow(e: AtlasEntry?, n: Int?, title: String, sub: String?, open: (AtlasEntry) -> Unit, titles: Map<String, String>, last: Boolean) {
    val done = e?.status == AtlasStatus.WATCHED
    Row(
        Modifier.fillMaxWidth().then(if (e != null) Modifier.clickable(onClickLabel = "Open ${e.title}") { open(e) } else Modifier)
            .padding(start = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // the line and the number
        Box(Modifier.width(30.dp).height(78.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(Color(0x407DD3FC)))
            Box(
                Modifier.size(26.dp).clip(RoundedCornerShape(50))
                    .background(if (done) MugiAether.Accent else Color(0xFF15181D))
                    .border(1.5.dp, MugiAether.Accent, RoundedCornerShape(50)),
                contentAlignment = Alignment.Center,
            ) { Text(n?.toString() ?: "•", color = if (done) OnAccent else MugiModern.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.weight(1f).padding(vertical = 4.dp).atlasGlass(RoundedCornerShape(12.dp)).padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (e != null) {
                Box(Modifier.width(44.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(MugiModern.SurfaceHigh)) {
                    if (e.poster != null) AsyncImage(model = e.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().mugiGlassCover(true, 8.dp))
                }
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = MugiModern.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val facts = sub ?: e?.let {
                    listOfNotNull(
                        it.relation.label, it.detail,
                        // a confirmed partial date stays partial; nothing is made up
                        if (it.status == AtlasStatus.UPCOMING) (it.date ?: it.dateText ?: "TBA") else (it.date?.take(4) ?: it.dateText),
                    ).joinToString(" · ")
                }
                if (!facts.isNullOrBlank()) Text(facts, color = MugiModern.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (e != null && e.role != AtlasRole.MAIN) {
                    val after = e.anchor?.let { titles[it] }
                    if (after != null) Text("After $after", color = MugiModern.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (e != null) {
                val (label, color) = when {
                    e.status == AtlasStatus.WATCHED -> "✓ Finished" to Color(0xFF4CD787)
                    // your progress first, also on optional entries; episodes when they're known
                    e.status == AtlasStatus.STARTED -> (e.unitsWatched?.let { w -> e.unitsTotal?.takeIf { it > 0 }?.let { "$w/$it ep" } } ?: "In progress") to MugiAether.Accent
                    e.status == AtlasStatus.UPCOMING -> "Upcoming" to MugiModern.Muted
                    e.role == AtlasRole.SKIPPABLE -> "Recap" to MugiModern.Muted
                    e.role == AtlasRole.OPTIONAL -> "Optional" to MugiModern.Text
                    else -> null to MugiModern.Muted
                }
                if (label != null) Text(
                    label, color = color, fontSize = 11.sp, maxLines = 1,
                    modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(50)).border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun CategoryChips(labels: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(labels, key = { it }) { l ->
            val on = l == selected
            Text(
                l, color = if (on) OnAccent else MugiModern.Text, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .then(if (on) Modifier.background(MugiAether.Accent) else Modifier.background(com.nuvio.app.mugi.MugiGlass.Smoke).border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, RoundedCornerShape(50)))
                    .clickable(role = Role.Tab, onClickLabel = l) { onSelect(l) }.semantics { this.selected = on }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun FollowButton(key: String, followed: Boolean) {
    Text(
        if (followed) "✓ Following" else "Follow",
        color = if (followed) MugiAether.Accent else OnAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50))
            .then(if (followed) Modifier.background(Color(0x297DD3FC)).border(1.dp, MugiAether.Accent, RoundedCornerShape(50)) else Modifier.background(MugiAether.Accent))
            .clickable(role = Role.Switch, onClickLabel = if (followed) "Stop following" else "Follow") { AtlasStore.setFollowed(key, !followed) }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

/**
 * Following: your followed universes (progress, time left, actions incl. Radar), then everything
 * Upcoming and everything Out now you haven't watched, across them. Upcoming entries never offer play.
 */
@Composable
private fun Following(state: AtlasRepository.State, open: (AtlasEntry) -> Unit, store: AtlasStore.Data) {
    val followed = state.franchises.filter { it.key in store.follows }
    val suggested = state.franchises.filter {
        it.key !in store.follows && it.key !in store.dismissed && it.entries.any { e -> e.status == AtlasStatus.WATCHED }
    }.take(8)
    if (state.loading && state.franchises.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MugiAether.Accent) }
        return
    }
    // Continue · Next · Newly released · Upcoming · Not watched yet (one line per universe), see AtlasFollowing
    val rows = remember(followed) { AtlasFollowing.rows(followed, com.nuvio.app.features.anidrama.AniDramaTime.todayIso()) }
    LazyColumn(state = AtlasViewState.list(2).also { com.nuvio.app.mugi.ReturnToTop(it) }, contentPadding = PaddingValues(bottom = 24.dp)) {
        if (followed.isEmpty()) item {
            Text("You're not following anything yet. Follow a universe to keep its new and upcoming entries here.", color = MugiModern.Muted, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
        }
        items(followed, key = { "f-" + it.key }) { f ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).atlasGlass()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(72.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(MugiModern.SurfaceHigh)) {
                        if (f.poster != null) AsyncImage(model = f.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().mugiGlassCover(true, 10.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.title, color = MugiModern.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(f.kind, color = MugiModern.Muted, fontSize = 12.sp)
                        if (f.main.total > 0) {
                            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { AtlasProgressBar(f.progress.fraction) }
                            }
                            Text(AtlasProgressRules.line(f.progress), color = MugiModern.Text, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        TimeLeftLine(f)
                        f.communityOrdersLine?.let { Text(it, color = MugiModern.Muted, fontSize = 11.sp, maxLines = 2) }
                        Box(Modifier.padding(top = 6.dp)) { FollowButton(f.key, true) }
                    }
                }
                com.nuvio.app.features.atlas.expansion.AtlasFranchiseActions(f, radar = true)
                Spacer(Modifier.height(8.dp))
            }
        }
        if (followed.isNotEmpty()) {
            AtlasFollowing.Bucket.entries.forEach { b ->
                val inB = rows.filter { it.bucket == b }
                if (inB.isEmpty()) return@forEach
                item(key = "h-" + b.name) { SectionTitle(b.title, b.sub) }
                items(inB, key = { "r-" + b.name + it.franchise.key + it.entry.key }) { r -> FollowingEntryCard(r, open = open) }
            }
            if (rows.none { it.bucket != AtlasFollowing.Bucket.UPCOMING }) item {
                Text("All caught up.", color = MugiModern.Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            item {
                // Release Radar: one tap from Following (all followed universes)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp).atlasGlass()
                        .clickable(role = Role.Button, onClickLabel = "Open Release Radar") {
                            com.nuvio.app.features.atlas.expansion.AtlasXNav.open(com.nuvio.app.features.atlas.expansion.AtlasXScreen.Radar(null))
                        }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(androidx.compose.material.icons.Icons.Rounded.Radar, contentDescription = null, tint = MugiAether.Accent, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Radar", color = MugiModern.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("New entries and release updates from your followed universes.", color = MugiModern.Muted, fontSize = 13.sp)
                    }
                    Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MugiModern.Text)
                }
            }
        }
        if (suggested.isNotEmpty()) {
            item { SectionTitle("Suggested follows", null) }
            items(suggested, key = { "s-" + it.key }) { f ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.title, color = MugiModern.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${f.kind} · you've watched part of it", color = MugiModern.Muted, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    FollowButton(f.key, false)
                    Text(
                        "Not now", color = MugiModern.Muted, fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { AtlasStore.dismissSuggestion(f.key) }.padding(6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String, sub: String?) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
        Text(title, color = MugiModern.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (sub != null) Text(sub, color = MugiModern.Muted, fontSize = 13.sp)
    }
}

@Composable
private fun FollowingEntryCard(r: AtlasFollowing.Row, open: (AtlasEntry) -> Unit) {
    val f = r.franchise
    val e = r.entry
    val upcoming = r.bucket == AtlasFollowing.Bucket.UPCOMING
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp).atlasGlass(RoundedCornerShape(16.dp))
            .clickable(onClickLabel = "Open ${e.title}") { open(e) }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(72.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(MugiModern.SurfaceHigh)) {
            val art = e.poster ?: f.poster
            if (art != null) AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().mugiGlassCover(true, 10.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // grouped by universe: the universe first, then the entry (a catalog line names the universe only)
            Text(f.title, color = MugiModern.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r.bucket != AtlasFollowing.Bucket.CATALOG) Text(e.title, color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // only what the source states: a full date, a partial one, or TBA; your progress; never "new" for old entries
            Text(r.label, color = if (r.bucket == AtlasFollowing.Bucket.CATALOG) MugiModern.Text else MugiAether.Accent, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            if (r.bucket != AtlasFollowing.Bucket.CATALOG) e.detail?.let { Text(it, color = MugiModern.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (!upcoming) {
            // available now: opens the entry (its page has the real play options)
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(50)).border(1.5.dp, MugiModern.Text, RoundedCornerShape(50))
                    .clickable(role = Role.Button, onClickLabel = "Open ${e.title}") { open(e) },
                contentAlignment = Alignment.Center,
            ) { Icon(androidx.compose.material.icons.Icons.Rounded.PlayArrow, contentDescription = null, tint = MugiModern.Text) }
        }
    }
}

/**
 * The four Atlas tools as glass tiles (Atlas reference): Universe, Story Memory, Story Bridge, Planner — each
 * shown only where the expansion offers it (same conditions as the chip row); 48dp+ targets, two per row.
 */
@Composable
private fun AtlasToolTiles(f: AtlasFranchise) {
    val left = f.entries.any { it.status == AtlasStatus.NOT_STARTED || it.status == AtlasStatus.STARTED }
    val watchedAny = f.entries.any { it.status == AtlasStatus.WATCHED || it.status == AtlasStatus.STARTED }
    val seed = f.seed()
    val nav = com.nuvio.app.features.atlas.expansion.AtlasXNav
    val tools = buildList {
        add(Triple("Universe", "Explore the full world") { nav.open(com.nuvio.app.features.atlas.expansion.AtlasXScreen.Universe(seed)) })
        if (watchedAny) add(Triple("Story Memory", "Your story so far") { nav.open(com.nuvio.app.features.atlas.expansion.AtlasXScreen.Memory(seed)) })
        if (f.key.startsWith("anilist:")) add(Triple("Story Bridge", "Compare adaptations") { nav.open(com.nuvio.app.features.atlas.expansion.AtlasXScreen.Bridge(seed)) })
        if (left) add(Triple("Planner", "Plan your catch-up") { nav.open(com.nuvio.app.features.atlas.expansion.AtlasXScreen.Planner(f.key)) })
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tools.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (title, sub, go) ->
                    Row(
                        Modifier.weight(1f).heightIn(min = 60.dp)
                            .then(Modifier.xGlass(radius = 16.dp))
                            .clickable(role = Role.Button, onClickLabel = "Open $title", onClick = go).padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, color = MugiModern.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(sub, color = MugiModern.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MugiModern.Text)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
