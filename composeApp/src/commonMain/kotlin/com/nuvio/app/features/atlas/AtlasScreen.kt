package com.nuvio.app.features.atlas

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
        LaunchedEffect(Unit) { AtlasRepository.load() }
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
            when (tab) {
                0 -> Unexplored(state, open)
                1 -> StoryPaths(state, open)
                else -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                    Text(
                        "Following franchises and new-release discovery is coming in a later Atlas update.",
                        color = MugiModern.Muted, fontSize = 14.sp,
                    )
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
                .background(MugiModern.Surface).border(1.dp, MugiModern.Border, shape).padding(3.dp),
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
private fun Unexplored(state: AtlasRepository.State, open: (AtlasEntry) -> Unit) {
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
            items(state.franchises.filter { it.unexplored.isNotEmpty() }, key = { it.key }) { f -> FranchiseCard(f, open) }
        }
    }
}

@Composable
private fun FranchiseCard(f: AtlasFranchise, open: (AtlasEntry) -> Unit) {
    var showGaps by remember(f.key) { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp))
            .background(MugiModern.Surface).border(1.dp, MugiModern.Border, RoundedCornerShape(14.dp)).padding(vertical = 12.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.title, color = MugiModern.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val parts = buildList {
                    add(f.kind)
                    if (f.main.total > 0) add("Main story ${f.main.done}/${f.main.total}")
                    if (f.optional.total > 0) add("Extras ${f.optional.done}/${f.optional.total}")
                }
                Text(parts.joinToString(" · "), color = MugiModern.Muted, fontSize = 12.sp, maxLines = 1)
            }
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
            if (e.poster != null) AsyncImage(model = e.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(6.dp))
        Text(chip, color = chipColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(e.title, color = MugiModern.Text, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(e.relation.label, e.date?.let { if (e.status == AtlasStatus.UPCOMING) it else it.take(4) } ?: "Date unknown", e.detail).joinToString(" · "),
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
private fun StoryPaths(state: AtlasRepository.State, open: (AtlasEntry) -> Unit) {
    var mainOnly by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf<String?>(null) }
    if (state.franchises.isEmpty()) {
        Unexplored(state, open)
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Release order", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(
                    if (mainOnly) "✓ Main story only" else "Main story only",
                    color = if (mainOnly) MugiAether.Accent else MugiModern.Text, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, MugiModern.Border, RoundedCornerShape(50))
                        .clickable(role = Role.Switch, onClickLabel = "Main story only") { mainOnly = !mainOnly }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        items(state.franchises, key = { "path-" + it.key }) { f ->
            val isOpen = expanded == f.key
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).clip(RoundedCornerShape(14.dp))
                    .background(MugiModern.Surface).border(1.dp, MugiModern.Border, RoundedCornerShape(14.dp)),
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
                            }.joinToString(" · "),
                            color = if (f.gaps.isNotEmpty()) Color(0xFFFFB547) else MugiModern.Muted, fontSize = 12.sp, maxLines = 1,
                        )
                    }
                    Text(if (isOpen) "Hide" else "Path", color = MugiAether.Accent, fontSize = 13.sp)
                }
                if (isOpen) {
                    LaunchedEffect(f.key) { AtlasRepository.expandAnime(f.key) }
                    if (f.key in state.expanding) {
                        Text("Loading the full story line…", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp, bottom = 6.dp))
                    }
                    val shown = f.entries.filter { !mainOnly || it.role == AtlasRole.MAIN }
                    val placed = shown.filter { it.date != null }.sortedBy { it.date }
                    val unplaced = shown.filter { it.date == null }
                    placed.forEachIndexed { i, e -> PathRow(e, i + 1, open) }
                    if (unplaced.isNotEmpty()) {
                        Text("Not placed (no reliable date)", color = MugiModern.Muted, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp))
                        unplaced.forEach { e -> PathRow(e, null, open) }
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
private fun PathRow(e: AtlasEntry, n: Int?, open: (AtlasEntry) -> Unit) {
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
                    when (e.role) { AtlasRole.MAIN -> e.relation.label; AtlasRole.OPTIONAL -> "Extra · ${e.relation.label}"; AtlasRole.SKIPPABLE -> "Skippable recap" },
                    e.date ?: "Date unknown",
                    e.detail,
                ).joinToString(" · "),
                color = MugiModern.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
