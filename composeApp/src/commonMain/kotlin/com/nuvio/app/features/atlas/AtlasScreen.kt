package com.nuvio.app.features.atlas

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
}

private val OnAccent = Color(0xFF06222E)

/**
 * Atlas (Phase 1): Unexplored. Built on demand from what you've watched; Story Paths and Following
 * arrive in later phases. No synopses or episode titles (spoiler protection).
 */
@Composable
fun AtlasScreen(onDismiss: () -> Unit, onOpen: ((MetaPreview) -> Unit)?) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val state by AtlasRepository.state.collectAsState()
        val scope = rememberCoroutineScope()
        var tab by remember { mutableStateOf(0) }
        var category by remember { mutableStateOf("All") }
        val store by AtlasStore.data.collectAsState()
        LaunchedEffect(Unit) {
            AtlasStore.ensureProfile(com.nuvio.app.features.profiles.ProfileRepository.activeProfileId)
            AtlasRepository.load()
        }
        // release alerts: dated upcoming entries of followed franchises, handed to the existing
        // release-notification scheduler (same setting / permission); nothing without a full date
        LaunchedEffect(state.franchises, store.follows) {
            if (state.franchises.isEmpty()) return@LaunchedEffect
            val today = com.nuvio.app.features.anidrama.AniDramaTime.todayIso()
            val alerts = state.franchises.filter { it.key in store.follows }.flatMap { f ->
                f.entries.filter { it.status == AtlasStatus.UPCOMING && it.date != null && it.date > today }.map { e ->
                    AtlasStore.Alert(
                        id = "atlas:${e.key}", title = f.title, body = "${e.title} is out today",
                        dateIso = e.date!!, type = e.openType, metaId = e.openId,
                    )
                }
            }.take(30)
            if (AtlasStore.setAlerts(alerts)) com.nuvio.app.features.notifications.EpisodeReleaseNotificationsRepository.refreshAsync()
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
            onDismiss()
            onOpen?.invoke(preview)
        }
        Column(
            Modifier.fillMaxSize().background(MugiModern.Background).padding(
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
                    Text(l, color = if (on) OnAccent else MugiModern.Text, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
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
        else -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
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
private fun FranchiseCard(f: AtlasFranchise, open: (AtlasEntry) -> Unit, followed: Boolean) {
    var showGaps by remember(f.key) { mutableStateOf(false) }
    // featured franchise card: adaptive glass from its own (cached) poster, blurred and darkened
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp))
            .background(com.nuvio.app.mugi.MugiGlass.Smoke).border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, RoundedCornerShape(14.dp)),
    ) {
    if (f.poster != null) {
        // shared adaptive Liquid Glass (same as Continue Reading / Watching)
        com.nuvio.app.mugi.MugiGlass.ArtBackdrop(f.poster, Modifier.matchParentSize(), even = true)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color(0x24FFFFFF), 0.3f to Color.Transparent)))
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.title, color = MugiModern.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val parts = buildList {
                    add(f.kind)
                    if (f.main.total > 0) add("Main story ${f.main.done}/${f.main.total}")
                    if (f.optional.total > 0) add("Extras ${f.optional.done}/${f.optional.total}")
                }
                Text(parts.joinToString(" · "), color = MugiModern.Muted, fontSize = 12.sp, maxLines = 1)
                f.communityOrdersLine?.let { Text(it, color = MugiModern.Muted, fontSize = 11.sp, maxLines = 2) }
                TimeLeftLine(f)
            }
            FollowButton(f.key, followed)
        }
        if (f.gaps.isNotEmpty()) {
            Text(
                if (showGaps) f.gaps.joinToString("\n") { "• $it" } else "Timeline may be incomplete · details",
                color = Color(0xFFFFB547), fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(6.dp))
                    .clickable(onClickLabel = "Show what's missing") { showGaps = !showGaps },
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(f.unexplored, key = { it.key }) { e -> EntryCard(e) { open(e) } }
        }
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
        Text(chip, color = chipColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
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
 * Story Paths (Phase 2a): release order only — the one order every source states plainly. Main story
 * and extras are marked, undated entries are listed apart ("Not placed"), and nothing beyond the
 * titles is shown (spoiler-safe). Chronological / community orders come once the evidence engine
 * can label them (see docs/ATLAS_FEASIBILITY.md v3).
 */
@Composable
private fun StoryPaths(state: AtlasRepository.State, open: (AtlasEntry) -> Unit, store: AtlasStore.Data) {
    var recaps by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    // per franchise: 0 Main story, 1 Complete story (default), 2 Release order, 3.. community episode orders
    var viewPick by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    if (state.franchises.isEmpty()) {
        Unexplored(state, open, store)
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Main story, complete story, release or your own order", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(
                    if (recaps) "✓ Recaps" else "Recaps",
                    color = if (recaps) MugiAether.Accent else MugiModern.Text, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, RoundedCornerShape(50))
                        .clickable(role = Role.Switch, onClickLabel = "Show recaps") { recaps = !recaps }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        items(state.franchises, key = { "path-" + it.key }) { f ->
            val isOpen = expanded == f.key
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clip(RoundedCornerShape(14.dp))
                    .background(com.nuvio.app.mugi.MugiGlass.Smoke).border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, RoundedCornerShape(14.dp)),
            ) {
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = if (isOpen) "Close path" else "Open path") { expanded = if (isOpen) null else f.key }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(f.title, color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            buildList {
                                add(f.kind)
                                if (f.main.total > 0) add("Main story ${f.main.done}/${f.main.total}")
                                if (f.optional.total > 0) add("Extras ${f.optional.done}/${f.optional.total}")
                                if (f.gaps.isNotEmpty()) add("Incomplete timeline")
                                if (f.tracks.any { it.outline.isNotEmpty() }) add("Community orders")
                            }.joinToString(" · "),
                            color = if (f.gaps.isNotEmpty()) Color(0xFFFFB547) else MugiModern.Muted, fontSize = 12.sp, maxLines = 1,
                        )
                    }
                    FollowButton(f.key, f.key in store.follows)
                    Text(if (isOpen) "Hide" else "Path", color = MugiAether.Accent, fontSize = 13.sp)
                }
                if (isOpen) {
                    LaunchedEffect(f.key) { AtlasRepository.expandAnime(f.key); AtlasRepository.loadEpisodeGroups(f.key) }
                    if (f.key in state.expanding) {
                        Text("Loading the full story line…", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp, bottom = 6.dp))
                    }
                    val custom = store.orders[f.key]
                    val shown = f.entries.filter { recaps || it.role != AtlasRole.SKIPPABLE }
                    val outlines = f.tracks.filter { it.outline.isNotEmpty() }
                    val pick = viewPick[f.key] ?: 1
                    val view = AtlasView.entries.getOrElse(pick) { AtlasView.COMPLETE }
                    val track = if (custom != null) null else outlines.getOrNull(pick - 3)
                    // one shared order (the same Unexplored and Following use)
                    val path = f.path(view, recaps)
                    val ordered = if (custom != null) {
                        // Custom: your order (entries it doesn't know yet go after it, by release date)
                        val pos = custom.withIndex().associate { it.value to it.index }
                        shown.sortedWith(compareBy<AtlasEntry>({ pos[it.key] ?: Int.MAX_VALUE }, { it.date ?: "9999" }))
                    } else if (track != null) emptyList() else path.placed
                    val unplaced = if (custom != null || track != null) emptyList() else path.unplaced
                    val announced = if (custom != null || track != null) emptyList() else path.announced
                    val titles = f.entries.associate { it.key to it.title }
                    if (custom == null) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            (AtlasView.entries.map { it.label } + outlines.map { it.name }).forEachIndexed { i, label ->
                                val on = pick == i
                                Text(
                                    label, fontSize = 12.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (on) Color(0xFF06222E) else MugiModern.Text,
                                    modifier = Modifier.clip(RoundedCornerShape(50))
                                        .background(if (on) MugiAether.Accent else Color.Transparent)
                                        .border(1.dp, if (on) MugiAether.Accent else MugiModern.Border, RoundedCornerShape(50))
                                        .clickable(role = Role.Tab) { viewPick = viewPick + (f.key to i) }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                    // evidence: confidence + sources, never a stronger claim than the data allows
                    val story = f.tracks.firstOrNull { it.keys.isNotEmpty() && it.outline.isEmpty() }
                    val evidence = when {
                        custom != null -> null
                        track != null -> track.confidence.label + " · " + track.sources.joinToString(", ") + " (one source, not verified)"
                        view == AtlasView.RELEASE -> "Release dates from " + f.entries.map { it.source.label }.distinct().joinToString(" and ")
                        story != null -> buildString {
                            append(story.confidence.label).append(" · ").append(story.sources.joinToString(", ")).append(" (one source, not verified)")
                            if (view == AtlasView.COMPLETE) append(" · extras sit after the entry they're linked to")
                            if (story.branched) append(" · the story branches; alternatives are listed")
                        }
                        else -> "Release dates only: no source gives a story order for this one yet"
                    }
                    if (evidence != null) Text(evidence, color = MugiModern.Muted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
                    if (track != null && track.outline.isNotEmpty()) {
                        // episode-level community order: the source's sections, in its order (spoiler-safe: names only)
                        track.outline.forEachIndexed { i, line ->
                            Text("${i + 1}. $line", color = MugiModern.Text, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp))
                        }
                        if (f.tracks.count { it.outline.isNotEmpty() } > 1) Text(
                            "Several community orders exist for this show; they're shown separately, never merged.",
                            color = MugiModern.Muted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    } else Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (custom != null) "Custom order" else track?.name ?: view.label, color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(
                            if (editing == f.key) "Done" else "Edit order", color = MugiAether.Accent, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) {
                                if (editing == f.key) editing = null else {
                                    if (custom == null) AtlasStore.setOrder(f.key, ordered.map { it.key } + unplaced.map { it.key })
                                    editing = f.key
                                }
                            },
                        )
                        if (custom != null) Text(
                            "Reset", color = MugiModern.Muted, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { AtlasStore.setOrder(f.key, null); editing = null },
                        )
                    }
                    ordered.forEachIndexed { i, e ->
                        if (editing == f.key) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { PathRow(e, i + 1, open, titles) }
                                val keys = ordered.map { it.key }
                                IconButton(onClick = { AtlasStore.setOrder(f.key, keys.toMutableList().apply { if (i > 0) add(i - 1, removeAt(i)) }) }, enabled = i > 0) {
                                    Icon(androidx.compose.material.icons.Icons.Rounded.KeyboardArrowUp, contentDescription = "Move ${e.title} up", tint = MugiModern.Text)
                                }
                                IconButton(onClick = { AtlasStore.setOrder(f.key, keys.toMutableList().apply { if (i < size - 1) add(i + 1, removeAt(i)) }) }, enabled = i < ordered.size - 1) {
                                    Icon(androidx.compose.material.icons.Icons.Rounded.KeyboardArrowDown, contentDescription = "Move ${e.title} down", tint = MugiModern.Text)
                                }
                            }
                        } else PathRow(e, i + 1, open, titles)
                    }
                    if (unplaced.isNotEmpty()) {
                        Text("Not placed (no reliable link or date)", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp))
                        unplaced.forEach { e -> PathRow(e, null, open, titles) }
                    }
                    if (announced.isNotEmpty()) {
                        // announced without a confirmed day: the viewing order isn't known yet, so it isn't guessed
                        Text("Announced · order not confirmed yet", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp))
                        announced.forEach { e -> PathRow(e, null, open, titles) }
                    }
                    if (f.basedOn.isNotEmpty()) {
                        // Crossroads (Cinema side): public "based on" facts only — nothing from your Library
                        Text(
                            "Crossroads · Based on " + f.basedOn.joinToString("; ") + " (AniList)",
                            color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp),
                        )
                    }
                    if (f.gaps.isNotEmpty()) {
                        Text(f.gaps.joinToString("\n") { "• $it" }, color = Color(0xFFFFB547), fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun PathRow(e: AtlasEntry, n: Int?, open: (AtlasEntry) -> Unit, titles: Map<String, String> = emptyMap()) {
    val indent = if (e.role == AtlasRole.MAIN) 12.dp else 32.dp
    val mark = when (e.status) {
        AtlasStatus.WATCHED -> "✓"
        AtlasStatus.STARTED -> "◐"
        AtlasStatus.UPCOMING -> "◷"
        else -> "○"
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Open ${e.title}") { open(e) }.padding(start = indent, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(mark, color = if (e.status == AtlasStatus.WATCHED) MugiAether.Accent else MugiModern.Muted, fontSize = 14.sp, modifier = Modifier.width(22.dp))
        Column(Modifier.weight(1f)) {
            Text((n?.let { "$it. " } ?: "") + e.title, color = MugiModern.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    when (e.role) {
                        AtlasRole.MAIN -> e.relation.label
                        AtlasRole.OPTIONAL -> "Optional · ${e.relation.label}"
                        AtlasRole.SKIPPABLE -> "Skippable recap"
                    },
                    // a confirmed partial date stays partial ("2027"); nothing is made up
                    e.date ?: e.dateText ?: "Date not announced",
                    e.detail,
                ).joinToString(" · "),
                color = MugiModern.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            // where an extra belongs, and any other placement its links allow
            val after = e.anchor?.let { titles[it] }
            val also = e.altAnchors.mapNotNull { titles[it] }
            if (e.role != AtlasRole.MAIN && (after != null || also.isNotEmpty())) Text(
                listOfNotNull(after?.let { "After $it" }, also.takeIf { it.isNotEmpty() }?.let { "also fits after " + it.joinToString(", ") })
                    .joinToString(" · ") + " (AniList links, Community)",
                color = MugiModern.Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}


@Composable
private fun CategoryChips(labels: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(labels, key = { it }) { l ->
            val on = l == selected
            Text(
                l, color = if (on) OnAccent else MugiModern.Text, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) MugiAether.Accent else MugiModern.Surface)
                    .border(1.dp, if (on) Color.Transparent else MugiModern.Border, RoundedCornerShape(50))
                    .clickable(role = Role.Tab, onClickLabel = l) { onSelect(l) }.semantics { this.selected = on }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun FollowButton(key: String, followed: Boolean) {
    Text(
        if (followed) "✓ Following" else "Follow",
        color = if (followed) OnAccent else MugiAether.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(end = 8.dp).clip(RoundedCornerShape(50))
            .background(if (followed) MugiAether.Accent else Color.Transparent)
            .border(1.dp, MugiAether.Accent, RoundedCornerShape(50))
            .clickable(role = Role.Switch, onClickLabel = if (followed) "Stop following" else "Follow") { AtlasStore.setFollowed(key, !followed) }
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

/**
 * Following: franchises you follow, with what's coming (dates from TMDB / AniList; none invented)
 * and what's out that you haven't watched; plus suggested follows (franchises you've finished at
 * least one entry of). Nothing is followed without your tap.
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
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        if (followed.isEmpty()) item {
            Text("You're not following anything yet. Follow a franchise to keep its new and upcoming entries here.", color = MugiModern.Muted, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
        }
        items(followed, key = { "f-" + it.key }) { f ->
            // the same shared order as Story Paths (complete story), announced entries last
            val p = f.path(AtlasView.COMPLETE, recaps = false)
            val inOrder = p.placed + p.unplaced
            val upcoming = inOrder.filter { it.status == AtlasStatus.UPCOMING } + p.announced
            val out = inOrder.filter { it.status == AtlasStatus.NOT_STARTED || it.status == AtlasStatus.STARTED }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clip(RoundedCornerShape(14.dp))
                    .background(com.nuvio.app.mugi.MugiGlass.Smoke).border(1.dp, com.nuvio.app.mugi.MugiGlass.Edge, RoundedCornerShape(14.dp)).padding(vertical = 10.dp),
            ) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.title, color = MugiModern.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        f.communityOrdersLine?.let { Text(it, color = MugiModern.Muted, fontSize = 11.sp, maxLines = 2) }
                        Text(
                            buildList {
                                add(f.kind)
                                if (f.main.total > 0) add(if (f.main.complete) "Main story complete" else "Main story ${f.main.done}/${f.main.total}")
                                if (f.optional.total > 0) add("Extras ${f.optional.done}/${f.optional.total}")
                            }.joinToString(" · "),
                            color = MugiModern.Muted, fontSize = 12.sp, maxLines = 1,
                        )
                    }
                    FollowButton(f.key, true)
                }
                Box(Modifier.padding(horizontal = 12.dp)) { TimeLeftLine(f) }
                if (upcoming.isNotEmpty()) {
                    Text("Coming", color = MugiAether.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp, top = 8.dp))
                    upcoming.forEach { PathRow(it, null, open) }
                }
                if (out.isNotEmpty()) {
                    Text("Out now, not watched", color = MugiModern.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp, top = 8.dp))
                    out.take(4).forEach { PathRow(it, null, open) }
                }
                if (upcoming.isEmpty() && out.isEmpty()) {
                    Text("All caught up. Nothing announced with a date yet.", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                }
            }
        }
        if (suggested.isNotEmpty()) {
            item { Text("Suggested follows", color = MugiModern.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp)) }
            items(suggested, key = { "s-" + it.key }) { f ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.title, color = MugiModern.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${f.kind} · you've watched part of it", color = MugiModern.Muted, fontSize = 11.sp, maxLines = 1)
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
