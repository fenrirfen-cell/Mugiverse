package com.nuvio.app.features.atlas.expansion

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.home.MetaPreview
import kotlinx.coroutines.launch

/**
 * Universe Explorer: one franchise as a navigable relationship map around a focus entry (tap an entry
 * to explore from it), plus an accessible list. Links are only the ones a source states (AniList
 * relations, TMDB collection / seasons); a relationship map is not a viewing order.
 */
@Composable
internal fun UniverseExplorer(seed: AtlasSeed, onBack: () -> Unit, onOpen: (MetaPreview) -> Unit) {
    var universe by remember(seed) { mutableStateOf<Universe?>(null) }
    var loading by remember(seed) { mutableStateOf(true) }
    var failed by remember(seed) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    suspend fun load(force: Boolean) {
        loading = true
        val u = runCatching { AtlasWork.run { AtlasUniverseRepository.universe(seed, force) } }.getOrNull()
        if (u != null) universe = u
        failed = u == null
        loading = false
    }
    LaunchedEffect(seed) { load(false) }
    val trail = AtlasKept.get(seed, "universe.trail") { mutableStateListOf<String>() }
    var mapMode by AtlasKept.value(seed, "universe.map") { true }
    XPage(
        "Universe Explorer", onBack, subtitle = universe?.title ?: seed.name,
        onRefresh = { scope.launch { load(true) } }, refreshing = loading && universe != null,
    ) {
        val u = universe
        when {
            u == null && loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = X.Accent) }
            u == null -> Note(
                if (failed) "No reliable link to AniList or TMDB for this title, so its universe can't be mapped. Atlas never matches titles by name."
                else "Nothing to show.",
                Modifier.padding(top = 16.dp),
            )
            else -> {
                val focusKey = trail.lastOrNull() ?: u.rootKey
                val focus = u.nodes[focusKey] ?: u.nodes.getValue(u.rootKey)
                LazyColumn(state = AtlasKept.list(seed, "universe.list").also { com.nuvio.app.mugi.ReturnToTop(it) }, contentPadding = PaddingValues(bottom = 32.dp)) {
                    item(key = "hero") { UniverseHero(u, focus) }
                    item(key = "mode") {
                        XSegmented(listOf("⟜  Map", "☰  List"), if (mapMode) 0 else 1) { mapMode = it == 0 }
                        if (trail.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                            GhostButton("‹ Back to ${u.nodes[trail.getOrNull(trail.size - 2) ?: u.rootKey]?.title ?: "start"}") { trail.removeAt(trail.lastIndex) }
                        }
                    }
                    if (mapMode) item(key = "map") {
                        UniverseMap(u, focus, seed, onFocus = { k -> if (k != focusKey) trail += k }, onOpen = { openNode(it, onOpen, onBack) })
                    } else {
                        val rows = listRows(u)
                        items(rows, key = { "l-" + it.first.key }) { (n, how) ->
                            ListNode(n, how, focused = n.key == focusKey, onFocus = { if (n.key != focusKey) trail += n.key; mapMode = true }, onOpen = { openNode(n, onOpen, onBack) })
                        }
                    }
                    item(key = "legend") { RelationLegend() }
                    item(key = "evidence") {
                        val sources = u.links.map { it.source }.distinct()
                        Note(
                            buildList {
                                if (sources.isNotEmpty()) add("Links: " + sources.joinToString(", ") + " · Community (one source, not independently verified).")
                                add("A relationship map isn't a viewing or reading order — Story Paths shows orders.")
                                if (u.nodes.values.any { it.kind.reading }) add("Reading progress isn't shown here: your Library stays separate from Cinema.")
                            }.joinToString("\n"),
                            Modifier.padding(top = 8.dp),
                        )
                        if (u.gaps.isNotEmpty()) Note(u.gaps.joinToString("\n") { "• $it" }, color = X.Warn)
                    }
                }
            }
        }
    }
}

internal fun openNode(n: UNode, onOpen: (MetaPreview) -> Unit, close: () -> Unit) {
    if (n.kind.reading) {
        val ids = listOfNotNull(n.aniListId?.let { "al" to it.toString() }, n.malId?.let { "mal" to it.toString() }).toMap()
        val byIds = AtlasXHooks.findInLibraryIds
        if (ids.isNotEmpty() && byIds != null) byIds(n.title, ids) else AtlasXHooks.findInLibrary?.invoke(n.title)
        return
    }
    val preview = if (n.aniListId != null) {
        com.nuvio.app.features.anidrama.atlasAniListPreview(n.aniListId, n.malId, n.openType == "movie", n.title, n.cover)
    } else MetaPreview(id = n.openId ?: return, type = n.openType ?: "series", name = n.title, poster = n.cover)
    // hide (not close) this page and Atlas: Back from the details page returns here. It used to call close()
    // first, which emptied the page stack, so there was nothing left to bring back (emulator log, Dec 11).
    com.nuvio.app.features.atlas.AtlasNav.putAwayForDetails()
    onOpen(preview)
}

@Composable
private fun UniverseHero(u: Universe, focus: UNode) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).height(130.dp).xGlass(XGlass.Frosted, 20.dp)) {
        // cached artwork, dimmed once (no live blur)
        if (focus.cover != null) AsyncImage(model = focus.cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), alpha = 0.35f)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0xF00D0F12), Color(0x990D0F12)))))
        Column(Modifier.align(Alignment.CenterStart).padding(16.dp)) {
            Text(u.title, color = X.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                u.formats.joinToString(" · ") { it.label } + " · ${u.nodes.size} ${if (u.nodes.size == 1) "entry" else "entries"}",
                color = X.Accent, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            // finished entries, entries in progress and episodes apart: "0 finished" never hides episodes you've watched
            val sp = u.screenProgress
            if (sp.entries > 0) Text(
                buildList {
                    add("${sp.finished} of ${sp.entries} finished")
                    if (sp.inProgress > 0) add("${sp.inProgress} in progress")
                    if (sp.episodesTotal > 0 && sp.episodesWatched > 0) add("${sp.episodesWatched} of ${sp.episodesTotal} episodes")
                }.joinToString(" · "),
                color = X.Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The whole universe at once, grouped into lanes (main story, seasons, side stories, other formats), with the
 * focus entry in a compact panel above. Tap a tile to focus it; the panel opens it. Each lane keeps its scroll
 * position, and wide screens (Fold unfolded, tablets) wrap the lanes so nothing hides off-screen.
 * Pinch (two fingers) zooms and moves; one finger is left to the page and the lanes.
 */
@Composable
private fun UniverseMap(u: Universe, focus: UNode, keep: Any, onFocus: (String) -> Unit, onOpen: (UNode) -> Unit) {
    val lanes = remember(u) { universeLanes(u) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        val wide = maxWidth >= 600.dp
        val tileW = when { maxWidth >= 840.dp -> 116.dp; wide -> 104.dp; else -> 88.dp }
        var scale by AtlasKept.value(keep, "universe.zoom") { 1f }
        var offset by AtlasKept.value(keep, "universe.pan") { androidx.compose.ui.geometry.Offset.Zero }
        var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
        fun clampOffset(o: androidx.compose.ui.geometry.Offset, sc: Float): androidx.compose.ui.geometry.Offset {
            val mx = box.width * (sc - 1f) / 2f
            val my = box.height * (sc - 1f) / 2f
            return androidx.compose.ui.geometry.Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
        }
        Column(Modifier.fillMaxWidth()) {
            FocusPanel(u, focus, onFocus, onOpen)
            Box(
                Modifier.fillMaxWidth().clipToBounds()
                    .onSizeChanged { box = it }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            do {
                                val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                if (ev.changes.count { it.pressed } >= 2) {
                                    val ns = (scale * ev.calculateZoom()).coerceIn(1f, 2.5f)
                                    offset = clampOffset(offset + ev.calculatePan(), ns)
                                    scale = ns
                                    ev.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (ev.changes.any { it.pressed })
                        }
                    },
            ) {
                Column(
                    Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }
                        .padding(top = 44.dp),
                ) {
                    lanes.forEach { g -> LaneBlock(g, focus.key, keep, wide, tileW, onFocus) }
                    if (lanes.isEmpty()) Note("No linked entries are stated for this one.", Modifier.padding(top = 8.dp))
                }
                Row(
                    Modifier.align(Alignment.TopEnd).padding(end = 10.dp, top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (scale > 1.01f) Text("${(scale * 100).toInt()}%", color = X.Muted, fontSize = 11.sp)
                    listOf(
                        Triple("−", "Zoom out") { scale = (scale - 0.5f).coerceAtLeast(1f); offset = clampOffset(offset, scale) },
                        Triple("+", "Zoom in") { scale = (scale + 0.5f).coerceAtMost(2.5f) },
                        Triple("⤢", "Fit to screen") { scale = 1f; offset = androidx.compose.ui.geometry.Offset.Zero },
                    ).forEach { (sym, label, go) ->
                        Box(
                            Modifier.size(36.dp).xGlass(radius = 18.dp).clickable(role = Role.Button, onClickLabel = label, onClick = go)
                                .semantics { contentDescription = label },
                            contentAlignment = Alignment.Center,
                        ) { Text(sym, color = X.Text, fontSize = 16.sp) }
                    }
                }
                Text(
                    "${lanes.sumOf { it.nodes.size }} entries · tap one to focus",
                    color = X.Muted, fontSize = 11.sp, maxLines = 1,
                    modifier = Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 12.dp),
                )
            }
        }
    }
}

/** The focus entry: compact, with what it's linked to (tap a link to move there) and Open. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FocusPanel(u: Universe, n: UNode, onFocus: (String) -> Unit, onOpen: (UNode) -> Unit) {
    val near = remember(u, n.key) { u.neighbours(n.key).sortedBy { it.second.date ?: it.second.dateText ?: "9999" } }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).xGlass(XGlass.Frosted, 18.dp).padding(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.width(72.dp).aspectRatio(0.7f).border(1.5.dp, X.Accent, RoundedCornerShape(12.dp))) {
            XArt(n.cover, Modifier.matchParentSize(), radius = 12.dp)
            ProgressBadge(n, Modifier.align(Alignment.TopEnd).padding(3.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(n.title, color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(n.kind.label, n.format?.takeIf { it != n.kind.label }, n.dateText, unitsText(n)).joinToString(" · "),
                color = X.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            NodeProgressLine(n, Modifier.padding(top = 4.dp))
            if (near.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(
                Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                near.take(6).forEach { (l, m) ->
                    val label = relationLabel(u, l)
                    Text(
                        "$label · ${m.title}", color = X.Text, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 200.dp).clip(RoundedCornerShape(50))
                            .border(1.dp, relationColor(label).copy(alpha = 0.7f), RoundedCornerShape(50))
                            .clickable(role = Role.Button, onClickLabel = "Focus ${m.title}") { onFocus(m.key) }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (near.size > 6) Text("+${near.size - 6} more below", color = X.Muted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 3.dp))
            }
            Row(Modifier.padding(top = 6.dp)) {
                if (n.kind.reading) GhostButton("Find in Library", enabled = AtlasXHooks.findInLibrary != null) { onOpen(n) }
                else if (n.openId != null || n.aniListId != null) AccentButton("Open") { onOpen(n) }
            }
        }
    }
}

/** One lane: a header with its progress, then its entries (scrolling on phones, wrapping on wide screens). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LaneBlock(g: LaneGroup, focusKey: String, keep: Any, wide: Boolean, tileW: Dp, onFocus: (String) -> Unit) {
    val color = when (g.lane) {
        UniverseLane.MAIN -> relationColor("Main story")
        UniverseLane.SEASONS -> relationColor("Series / season")
        UniverseLane.EXTRAS -> relationColor("Extras")
        UniverseLane.FORMATS -> relationColor("Adaptation")
    }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(color))
        Text(" ${g.lane.title}", color = X.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "  " + when {
                g.screen == 0 -> "${g.nodes.size} · reading progress stays in your Library"
                else -> buildList {
                    add("${g.finished} of ${g.screen} finished")
                    if (g.inProgress > 0) add("${g.inProgress} in progress")
                }.joinToString(" · ")
            },
            color = X.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
    val chain = g.lane == UniverseLane.MAIN || g.lane == UniverseLane.SEASONS
    if (wide) {
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            g.nodes.forEachIndexed { i, n -> LaneTile(n, n.key == focusKey, tileW, chain && i > 0, color) { onFocus(n.key) } }
        }
    } else {
        val scroll = AtlasKept.get(keep, "universe.lane." + g.lane.name) { androidx.compose.foundation.ScrollState(0) }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            g.nodes.forEachIndexed { i, n -> LaneTile(n, n.key == focusKey, tileW, chain && i > 0, color) { onFocus(n.key) } }
        }
    }
}

@Composable
private fun LaneTile(n: UNode, focused: Boolean, width: Dp, joined: Boolean, laneColor: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier.width(width).clip(shape).clickable(role = Role.Button, onClickLabel = "Focus ${n.title}", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "${n.title}, ${n.kind.label}, ${progressText(n)}" + if (focused) ", in focus" else "" },
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.7f)
                .then(if (focused) Modifier.border(2.dp, X.Accent, shape) else Modifier.border(1.dp, laneColor.copy(alpha = 0.25f), shape)),
        ) {
            XArt(n.cover, Modifier.matchParentSize().padding(if (focused) 2.dp else 0.dp), radius = 10.dp)
            if (n.cover == null) Text(
                n.title, color = X.Muted, fontSize = 11.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(6.dp),
            )
            ProgressBadge(n, Modifier.align(Alignment.TopEnd).padding(3.dp))
            if (joined) Text("›", color = laneColor, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.TopStart).padding(start = 4.dp))
        }
        // progress bar: full when watched, watched/total episodes when started
        val frac = when {
            n.progress == NodeProgress.WATCHED -> 1f
            n.progress == NodeProgress.STARTED && (n.episodes ?: 0) > 0 -> (n.watchedUnits.toFloat() / n.episodes!!).coerceIn(0.05f, 1f)
            n.progress == NodeProgress.STARTED -> 0.15f
            else -> 0f
        }
        Box(Modifier.fillMaxWidth().padding(top = 3.dp).height(3.dp).clip(RoundedCornerShape(50)).background(X.Glass)) {
            if (frac > 0f) Box(Modifier.fillMaxWidth(frac).height(3.dp).background(X.Accent))
        }
        Text(n.title, color = if (focused) X.Accent else X.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 14.sp, modifier = Modifier.padding(top = 3.dp))
        Text(tileMeta(n), color = X.Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun tileMeta(n: UNode): String = listOfNotNull(
    n.dateText?.take(4),
    when {
        n.progress == NodeProgress.STARTED && n.episodes != null && n.watchedUnits > 0 -> "${n.watchedUnits}/${n.episodes} ep"
        n.progress == NodeProgress.UPCOMING -> "Upcoming"
        else -> unitsText(n)
    },
).joinToString(" · ").ifEmpty { n.kind.label }

@Composable
private fun NodeProgressLine(n: UNode, modifier: Modifier) {
    Text(
        progressText(n).replaceFirstChar { it.uppercase() },
        color = if (n.progress == NodeProgress.WATCHED || n.progress == NodeProgress.STARTED) X.Accent else X.Muted,
        fontSize = 11.sp, maxLines = 1, modifier = modifier,
    )
}

@Composable
private fun ProgressBadge(n: UNode, modifier: Modifier) {
    val (text, color) = when (n.progress) {
        NodeProgress.WATCHED -> "✓" to X.Accent
        NodeProgress.STARTED -> "◐" to X.Accent
        NodeProgress.UPCOMING -> "◷" to X.Muted
        else -> return
    }
    Text(text, color = X.OnAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 6.dp, vertical = 1.dp))
}

internal fun progressText(n: UNode): String = when (n.progress) {
    NodeProgress.WATCHED -> "finished"
    NodeProgress.STARTED -> when {
        n.watchedUnits > 0 && n.episodes != null -> "in progress, ${n.watchedUnits} of ${n.episodes} episodes"
        n.watchedUnits > 0 -> "in progress, ${n.watchedUnits} episodes watched"
        else -> "in progress"
    }
    NodeProgress.UPCOMING -> "upcoming"
    NodeProgress.NOT_STARTED -> "not started"
    NodeProgress.NOT_TRACKED_HERE -> "reading progress not shown in Cinema"
}

internal fun unitsText(n: UNode): String? = when {
    n.episodes != null -> "${n.episodes} ep"
    n.chapters != null -> "${n.chapters} ch"
    n.volumes != null -> "${n.volumes} vol"
    else -> null
}

/** List view: every entry, with how it's linked to the start (breadth-first from the root, cycle-safe). */
private fun listRows(u: Universe): List<Pair<UNode, String>> {
    val how = LinkedHashMap<String, String>()
    how[u.rootKey] = "Start"
    val queue = ArrayDeque(listOf(u.rootKey))
    while (queue.isNotEmpty()) {
        val k = queue.removeFirst()
        val name = u.nodes[k]?.title ?: continue
        u.neighbours(k).forEach { (l, n) ->
            if (n.key !in how) {
                how[n.key] = if (k == u.rootKey) relationLabel(u, l) else "${relationLabel(u, l)} · via $name"
                queue.addLast(n.key)
            }
        }
    }
    u.nodes.keys.filter { it !in how }.forEach { how[it] = "Linked indirectly" }
    return how.mapNotNull { (k, v) -> u.nodes[k]?.let { it to v } }
        .sortedWith(compareBy({ it.first.kind.ordinal }, { it.first.date ?: it.first.dateText ?: "9999" }))
}

@Composable
private fun ListNode(n: UNode, how: String, focused: Boolean, onFocus: () -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Show ${n.title} on the map", onClick = onFocus).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 44.dp, height = 64.dp).clip(RoundedCornerShape(8.dp)).background(X.Glass)) {
            if (n.cover != null) AsyncImage(model = n.cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(n.title, color = if (focused) X.Accent else X.Text, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(how, n.kind.label, n.dateText ?: "No date", unitsText(n)).joinToString(" · "), color = X.Muted, fontSize = 11.sp, maxLines = 2)
            Text(progressText(n).replaceFirstChar { it.uppercase() }, color = if (n.progress == NodeProgress.WATCHED) X.Accent else X.Muted, fontSize = 11.sp)
        }
        Text(
            if (n.kind.reading) "Find" else "Open", color = X.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onOpen).padding(12.dp),
        )
    }
}

/**
 * Pure (tested): the words for a link, as seen from its `from` side. Season membership is not a story order: a
 * season's link to its series reads "Part of series", and TMDB's season numbering reads "Next / Previous season" —
 * never "Sequel", which is kept for works a source states as sequels.
 */
internal fun relationLabel(u: Universe, l: ULink): String {
    fun seasonParent(k: String) = u.links.firstOrNull { (it.type == LinkType.SEASON || it.type == LinkType.SPECIALS) && it.to == k }?.from
    return when {
        l.type == LinkType.PARENT && seasonParent(l.from) == l.to -> "Part of series"
        l.type == LinkType.SEASON -> "Season"
        l.type == LinkType.SPECIALS -> "Specials"
        (l.type == LinkType.SEQUEL || l.type == LinkType.PREQUEL) && seasonParent(l.from) != null && seasonParent(l.from) == seasonParent(l.to) ->
            if (l.type == LinkType.SEQUEL) "Next season" else "Previous season"
        else -> l.type.label
    }
}

/** Relationship colours (Atlas reference legend). */
internal fun relationColor(label: String): Color = when {
    label.contains("season", true) || label.contains("series", true) -> Color(0xFF8FD3FF)
    label.contains("Main", true) || label.contains("Parent", true) -> Color(0xFF6EE7C8)
    label.contains("Sequel", true) -> Color(0xFFB9A4FF)
    label.contains("Prequel", true) -> Color(0xFFD7A8FF)
    label.contains("Adapt", true) || label.contains("Source", true) || label.contains("format", true) || label.contains("Alternative", true) -> Color(0xFF85E5AD)
    else -> Color(0xFFFFCF86)
}

@Composable
private fun RelationBadge(label: String, modifier: Modifier) {
    val c = relationColor(label)
    Text(
        label, color = Color(0xFF0E1216), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(c).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RelationLegend() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).xGlass(radius = 18.dp).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("ⓘ  Relationship legend", color = X.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(120.dp))
        androidx.compose.foundation.layout.FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("Main story", "Series / season", "Sequel", "Prequel", "Adaptation", "Extras", "✓ reviewed").forEach { l ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(RoundedCornerShape(50)).background(relationColor(l)))
                    Text(" $l", color = X.Text, fontSize = 11.sp)
                }
            }
        }
    }
}
