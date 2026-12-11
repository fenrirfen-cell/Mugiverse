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
                LazyColumn(state = AtlasKept.list(seed, "universe.list"), contentPadding = PaddingValues(bottom = 32.dp)) {
                    item(key = "hero") { UniverseHero(u, focus) }
                    item(key = "mode") {
                        XSegmented(listOf("⟜  Map", "☰  List"), if (mapMode) 0 else 1) { mapMode = it == 0 }
                        if (trail.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                            GhostButton("‹ Back to ${u.nodes[trail.getOrNull(trail.size - 2) ?: u.rootKey]?.title ?: "start"}") { trail.removeAt(trail.lastIndex) }
                        }
                    }
                    if (mapMode) item(key = "map-$focusKey") {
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
            val watched = u.nodes.values.count { it.progress == NodeProgress.WATCHED }
            val screen = u.nodes.values.count { !it.kind.reading }
            if (screen > 0) Text("Watched $watched of $screen screen entries", color = X.Muted, fontSize = 12.sp)
        }
    }
}

/** Groups around the focus, as the reference map: before above, after below, other formats left, extras right. */
@Composable
private fun UniverseMap(u: Universe, focus: UNode, keep: Any, onFocus: (String) -> Unit, onOpen: (UNode) -> Unit) {
    val near = u.neighbours(focus.key).map { (l, n) -> l to n }
    val before = near.filter { it.first.type == LinkType.PREQUEL || it.first.type == LinkType.PARENT }
    val after = near.filter { it.first.type == LinkType.SEQUEL || it.first.type == LinkType.COLLECTION }
    val formats = near.filter { it.first.type == LinkType.SOURCE || it.first.type == LinkType.ADAPTATION || it.first.type == LinkType.ALTERNATIVE }
    val extras = near.filter { it.first.type in setOf(LinkType.SIDE_STORY, LinkType.SPIN_OFF, LinkType.RECAP, LinkType.SEASON, LinkType.SPECIALS) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        val wide = maxWidth >= 600.dp
        // Starts fitted to the screen width (scale 1). Pinch to zoom; once zoomed, one finger pans within the
        // graph's bounds. At fitted size a one-finger drag is left to the page, so the page keeps scrolling.
        // kept per page and focus, so coming back from a details page restores the same zoom and position
        var scale by AtlasKept.value(keep, "universe.zoom." + focus.key) { 1f }
        var offset by AtlasKept.value(keep, "universe.pan." + focus.key) { androidx.compose.ui.geometry.Offset.Zero }
        var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
        fun clampOffset(o: androidx.compose.ui.geometry.Offset, sc: Float): androidx.compose.ui.geometry.Offset {
            val mx = box.width * (sc - 1f) / 2f
            val my = box.height * (sc - 1f) / 2f
            return androidx.compose.ui.geometry.Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
        }
        Box(
            Modifier.fillMaxWidth().clipToBounds()
                .onSizeChanged { box = it }
                .pointerInput(focus.key) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val ev = awaitPointerEvent()
                            val fingers = ev.changes.count { it.pressed }
                            if (fingers >= 2 || scale > 1.01f) {
                                val z = ev.calculateZoom()
                                val pan = ev.calculatePan()
                                val ns = (scale * z).coerceIn(1f, 2.5f)
                                offset = clampOffset(offset + pan, ns)
                                scale = ns
                                ev.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (ev.changes.any { it.pressed })
                    }
                }
                .pointerInput(focus.key) { detectTapGestures(onDoubleTap = { scale = 1f; offset = androidx.compose.ui.geometry.Offset.Zero }) },
        ) {
        Column(
            Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (before.isNotEmpty()) {
                NodeRow(u, before, onFocus)
                Connector(before.map { relationLabel(u, it.first) }.distinct().take(2).joinToString(" · "))
            }
            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    SideColumn(u, formats, onFocus, Modifier.weight(1f), alignEnd = true)
                    FocusCard(focus, onOpen)
                    SideColumn(u, extras, onFocus, Modifier.weight(1f), alignEnd = false)
                }
            } else FocusCard(focus, onOpen)
            if (after.isNotEmpty()) {
                Connector(after.map { relationLabel(u, it.first) }.distinct().take(2).joinToString(" · "))
                NodeRow(u, after, onFocus)
            }
            if (!wide) {
                if (formats.isNotEmpty()) { Connector("Other formats"); NodeRow(u, formats, onFocus) }
                if (extras.isNotEmpty()) { Connector(if (extras.all { it.first.type == LinkType.SEASON || it.first.type == LinkType.SPECIALS }) "Seasons of this series" else "Side stories & extras"); NodeRow(u, extras, onFocus) }
            }
            if (near.isEmpty()) Note("No linked entries are stated for this one.", Modifier.padding(top = 8.dp))
        }
        // zoom controls (labelled for TalkBack); "Fit" returns to the fitted view
        Row(Modifier.align(Alignment.TopEnd).padding(end = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                Triple("−", "Zoom out") { scale = (scale - 0.5f).coerceAtLeast(1f); offset = clampOffset(offset, scale) },
                Triple("+", "Zoom in") { scale = (scale + 0.5f).coerceAtMost(2.5f) },
                Triple("⤢", "Fit to screen") { scale = 1f; offset = androidx.compose.ui.geometry.Offset.Zero },
            ).forEach { (sym, label, go) ->
                Box(
                    Modifier.size(40.dp).xGlass(radius = 20.dp).clickable(role = Role.Button, onClickLabel = label, onClick = go)
                        .semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) { Text(sym, color = X.Text, fontSize = 18.sp) }
            }
        }
        }
    }
}

@Composable
private fun Connector(label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(2.dp).height(14.dp).background(X.Accent.copy(alpha = 0.85f)))
        Box(Modifier.size(9.dp).clip(RoundedCornerShape(50)).background(X.Accent).border(2.dp, X.Accent.copy(alpha = 0.35f), RoundedCornerShape(50)))
        Text(label, color = relationColor(label), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 2.dp))
        Box(Modifier.width(2.dp).height(14.dp).background(X.Accent.copy(alpha = 0.85f)))
    }
}

@Composable
private fun NodeRow(u: Universe, nodes: List<Pair<ULink, UNode>>, onFocus: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        nodes.sortedBy { it.second.date ?: it.second.dateText ?: "9999" }.forEach { (link, n) -> NodeCard(n, relationLabel(u, link), link, nodeWidth()) { onFocus(n.key) } }
    }
}

@Composable
private fun SideColumn(u: Universe, nodes: List<Pair<ULink, UNode>>, onFocus: (String) -> Unit, modifier: Modifier, alignEnd: Boolean) {
    Column(modifier.padding(horizontal = 8.dp), horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        nodes.take(4).forEach { (link, n) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!alignEnd) { Box(Modifier.width(14.dp).height(2.dp).background(X.Accent.copy(alpha = 0.8f))) }
                NodeCard(n, relationLabel(u, link), link, 104.dp) { onFocus(n.key) }
                if (alignEnd) { Box(Modifier.width(14.dp).height(2.dp).background(X.Accent.copy(alpha = 0.8f))) }
            }
        }
        if (nodes.size > 4) Text("+${nodes.size - 4} more in List", color = X.Muted, fontSize = 11.sp)
    }
}

@Composable
private fun NodeCard(n: UNode, relation: String, link: ULink, width: Dp, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val reviewed = link.source == KbCorrections.SOURCE || link.confidence == com.nuvio.app.features.atlas.AtlasConfidence.VERIFIED
    Column(
        Modifier.width(width).clip(shape).clickable(role = Role.Button, onClickLabel = "Explore from ${n.title}", onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "$relation: ${n.title}, ${n.kind.label}, ${progressText(n)}. Link stated by ${link.source}" + if (reviewed) ", reviewed" else ", one source"
            },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.72f).xGlass(radius = 12.dp)) {
            XArt(n.cover, Modifier.matchParentSize(), radius = 12.dp)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xE6121519))))
            RelationBadge(if (reviewed) "$relation ✓" else relation, Modifier.align(Alignment.TopStart).padding(5.dp))
            ProgressBadge(n, Modifier.align(Alignment.TopEnd).padding(4.dp))
            Column(Modifier.align(Alignment.BottomStart).padding(6.dp)) {
                Text(n.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
                Text(listOfNotNull(n.kind.label, n.dateText?.take(4)).joinToString(" · "), color = Color(0xFFD5D9E0), fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun FocusCard(n: UNode, onOpen: (UNode) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.width(156.dp).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // the focus: frosted card with an ice outline glow
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.72f)
                .border(4.dp, X.Accent.copy(alpha = 0.18f), shape).padding(2.dp)
                .border(1.5.dp, X.Accent, shape).xGlass(XGlass.Frosted, 16.dp),
        ) {
            XArt(n.cover, Modifier.matchParentSize(), radius = 16.dp)
            RelationBadge("Main", Modifier.align(Alignment.TopStart).padding(6.dp))
            ProgressBadge(n, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(n.title, color = X.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(
            listOfNotNull(n.kind.label, n.format?.takeIf { it != n.kind.label }, n.dateText, unitsText(n)).joinToString(" · "),
            color = X.Muted, fontSize = 11.sp, maxLines = 2, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        if (n.kind.reading) GhostButton("Find in Library", enabled = AtlasXHooks.findInLibrary != null) { onOpen(n) }
        else if (n.openId != null) AccentButton("Open") { onOpen(n) }
    }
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
    NodeProgress.WATCHED -> "watched"
    NodeProgress.STARTED -> "started, ${n.watchedUnits} episodes watched"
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

/** Node size grows on Fold inner screens and tablets so the graph uses the space. */
@Composable
private fun nodeWidth(): androidx.compose.ui.unit.Dp {
    val w = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width
    val dp = with(androidx.compose.ui.platform.LocalDensity.current) { w.toDp() }
    return when { dp >= 840.dp -> 140.dp; dp >= 600.dp -> 120.dp; else -> 104.dp }
}
