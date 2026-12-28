package com.nuvio.app.features.atlas.expansion

import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.anidrama.AniDramaTime
import com.nuvio.app.features.home.MetaPreview

/** What the Bridge found for one screen entry: works to continue in, and other adaptations. */
/**
 * Story Bridge groups (data for Claude 1's cards): the original manga / novel first, then the main-story anime,
 * continuation films, recap films, OVAs and specials, alternative versions, and anything else adapted from the same
 * source. Only relationships a catalog states; release status per entry (Follow when unreleased).
 */
internal data class BridgeGroups(
    val original: List<UNode>,
    val mainStory: List<UNode>,
    val continuationFilms: List<UNode>,
    val recapFilms: List<UNode>,
    val ovasAndSpecials: List<UNode>,
    val alternatives: List<UNode>,
    val otherAdaptations: List<UNode>,
)

internal fun bridgeGroups(u: Universe, r: BridgeResult): BridgeGroups {
    // the story line (the entry and its sequels / prequels)
    val line = LinkedHashSet<String>().apply { add(r.from.key) }
    val q = ArrayDeque(listOf(r.from.key))
    while (q.isNotEmpty()) {
        val k = q.removeFirst()
        u.neighbours(k).filter { (l, n) -> (l.type == LinkType.SEQUEL || l.type == LinkType.PREQUEL) && !n.kind.reading }
            .forEach { (_, n) -> if (line.add(n.key)) q.addLast(n.key) }
    }
    val lineNodes = line.mapNotNull { u.nodes[it] }
    fun film(n: UNode) = n.format.equals("MOVIE", true) || n.format.equals("Movie", true)
    fun extra(n: UNode) = n.format?.uppercase()?.let { it == "OVA" || it == "SPECIAL" || it == "TV_SHORT" || it == "ONA" && (n.episodes ?: 99) <= 3 } == true
    val recaps = LinkedHashMap<String, UNode>()
    val alternatives = LinkedHashMap<String, UNode>()
    val extras = LinkedHashMap<String, UNode>()
    line.forEach { k ->
        u.neighbours(k).forEach { (l, n) ->
            if (n.kind.reading || n.key in line) return@forEach
            // a recap link counts in either direction (catalogs state it from the film or from the series)
            if (u.links.any { it.type == LinkType.RECAP && ((it.from == n.key && it.to in line) || (it.to == n.key && it.from in line)) }) {
                recaps[n.key] = n
                return@forEach
            }
            when (l.type) {
                LinkType.RECAP -> recaps[n.key] = n
                LinkType.ALTERNATIVE -> alternatives[n.key] = n
                LinkType.SIDE_STORY, LinkType.SPECIALS, LinkType.SPIN_OFF -> extras[n.key] = n
                else -> Unit
            }
        }
    }
    val placed = line + recaps.keys + alternatives.keys + extras.keys
    val others = r.otherAdaptations.filter { it.key !in placed }
    // recap films also reach here as "adaptations of the source": a recap link to the line decides
    val recapOthers = others.filter { o -> u.links.any { it.type == LinkType.RECAP && ((it.from == o.key && it.to in line) || (it.to == o.key && it.from in line)) } }
    val rest = others - recapOthers.toSet()
    val byDate = compareBy<UNode> { it.date ?: it.dateText ?: "9999" }
    return BridgeGroups(
        original = r.targets.sortedWith(byDate),
        mainStory = lineNodes.filter { !film(it) && !extra(it) }.sortedWith(byDate),
        continuationFilms = lineNodes.filter { film(it) }.sortedWith(byDate),
        recapFilms = (recaps.values + recapOthers).distinctBy { it.key }.sortedWith(byDate),
        ovasAndSpecials = (extras.values + lineNodes.filter { extra(it) } + rest.filter { extra(it) }).distinctBy { it.key }.sortedWith(byDate),
        alternatives = alternatives.values.sortedWith(byDate),
        otherAdaptations = rest.filter { !extra(it) }.sortedWith(byDate),
    )
}

internal data class BridgeResult(
    val from: UNode,
    /** Anime story entries of this line that you've watched (for "where you are"). */
    val watchedStory: List<UNode>,
    val targets: List<UNode>,
    val otherAdaptations: List<UNode>,
    val original: Boolean,
)

/**
 * Pure: the adaptation links the universe states around [fromKey]. Only explicit SOURCE / ADAPTATION
 * links count (AniList); nothing is inferred from episode or chapter counts, and no continuation
 * point is ever computed.
 */
internal fun bridgeFor(u: Universe, fromKey: String): BridgeResult? {
    val from = u.nodes[fromKey] ?: return null
    // the anime story line around the entry (sequels / prequels), so a season-2 seed still finds the source
    val line = LinkedHashSet<String>().apply { add(fromKey) }
    val q = ArrayDeque(listOf(fromKey))
    while (q.isNotEmpty()) {
        val k = q.removeFirst()
        u.neighbours(k).filter { (l, n) -> (l.type == LinkType.SEQUEL || l.type == LinkType.PREQUEL) && !n.kind.reading }
            .forEach { (_, n) -> if (line.add(n.key)) q.addLast(n.key) }
    }
    val targets = line.flatMap { k ->
        u.neighbours(k).filter { (l, n) -> (l.type == LinkType.SOURCE || l.type == LinkType.ADAPTATION) && n.kind.reading }.map { it.second }
    }.distinctBy { it.key }
    val others = targets.flatMap { t ->
        u.neighbours(t.key).filter { (l, n) -> l.type == LinkType.ADAPTATION && !n.kind.reading && n.key !in line }.map { it.second }
    }.distinctBy { it.key }
    val original = from.sourceMaterial == "ORIGINAL" && targets.isEmpty()
    val watched = line.mapNotNull { u.nodes[it] }.filter { it.progress == NodeProgress.WATCHED || it.progress == NodeProgress.STARTED }
        .sortedBy { it.date ?: it.dateText ?: "9999" }
    return BridgeResult(from, watched, targets, others, original)
}

/**
 * Story Bridge: "Continue in the manga" / "Watch the adaptation". Shows source and target, where you
 * are on screen, and the continuation point only when a reliable source gives it — none is connected
 * yet, so it says "continuation point unknown" and lets you keep your own note (marked as yours, never
 * marking progress).
 */
@Composable
internal fun StoryBridge(seed: AtlasSeed, onBack: () -> Unit, onOpen: (MetaPreview) -> Unit) {
    var universe by remember(seed) { mutableStateOf<Universe?>(null) }
    var loading by remember(seed) { mutableStateOf(true) }
    var points by remember(seed) { mutableStateOf<List<Continuation>>(emptyList()) }
    var coverage by remember(seed) { mutableStateOf<Map<Int, KnowledgeBase.Coverage>>(emptyMap()) }
    var corroborated by remember(seed) { mutableStateOf<Set<Int>>(emptySet()) }
    LaunchedEffect(seed) {
        // AniList directly, or a TMDB / IMDb anime through its Wikidata id link (KB; one-to-one, never by title)
        universe = runCatching { AtlasWork.run { AtlasUniverseRepository.bridgeUniverse(seed) } }.getOrNull()
        loading = false
        val u0 = universe ?: return@LaunchedEffect
        // everything below fills in after the page is already showing (no extra wait to open Story Bridge)
        launch {
            // stated continuation points (cited dataset only; one cached file)
            points = u0.nodes.values.filter { it.kind == MediaKind.ANIME && it.aniListId != null }
                .flatMap { n -> runCatching { StoryIntel.continuations(n.aniListId!!) }.getOrDefault(emptyList()) }
        }
        launch {
            // Wikidata "based on" agreeing with AniList's source link: a second, independent statement
            corroborated = runCatching {
                u0.nodes.values.filter { it.kind == MediaKind.ANIME && it.aniListId != null }.flatMap { KnowledgeBase.basedOn(it.aniListId!!) }.toSet()
            }.getOrDefault(emptySet())
        }
        launch {
            u0.nodes.values.filter { it.kind.reading && it.aniListId != null }.forEach { n ->
                runCatching { KnowledgeBase.coverage(n.aniListId!!) }.getOrNull()?.let { coverage = coverage + (n.aniListId!! to it) }
            }
        }
    }
    XPage("Story Bridge", onBack, subtitle = universe?.title ?: seed.name) {
        val u = universe
        val result = u?.let { bridgeFor(it, it.rootKey.takeIf { k -> k.startsWith("anilist:") } ?: return@let null) }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = X.Accent) }
            u == null || !u.rootKey.startsWith("anilist:") -> Note(
                "Adaptations come from AniList, and this title has no reliable AniList link (Atlas never matches titles by name). " +
                    "Open it from Ani-Drama or an anime entry to see its source work.",
                Modifier.padding(top = 16.dp),
            )
            result == null -> Note("Nothing to show.")
            else -> LazyColumn(state = AtlasKept.list(seed, "bridge.list").also { com.nuvio.app.mugi.ReturnToTop(it) }, contentPadding = PaddingValues(bottom = 32.dp)) {
                // hero: the line you're on, with its own art
                item(key = "hero") {
                    XHero(result.from.cover, u.title, "Compare the same story across formats")
                }
                // adaptation comparison: the line you're on, then its source work(s) and other adaptations, as AniList links them
                val tiles = listOf(result.from) + result.targets + result.otherAdaptations
                if (tiles.size > 1) item(key = "compare") {
                    SectionTitle("Adaptation comparison")
                    androidx.compose.foundation.lazy.LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(tiles.distinctBy { it.key }, key = { "c-" + it.key }) { n ->
                            val isFrom = n.key == result.from.key
                            Box(
                                Modifier.width(118.dp).height(150.dp).then(if (isFrom) Modifier.border(2.dp, X.Accent, RoundedCornerShape(16.dp)) else Modifier)
                                    .clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Open ${n.title}") { if (!isFrom) openNode(n, onOpen, onBack) },
                            ) {
                                XArt(n.cover, Modifier.matchParentSize(), radius = 16.dp)
                                Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xE6121519))))
                                if (isFrom) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(RoundedCornerShape(50)).background(X.Accent), contentAlignment = Alignment.Center) {
                                    Text("✓", color = X.OnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Column(Modifier.align(Alignment.BottomStart).padding(8.dp)) {
                                    // the work's own title (Atlas 2.0); its kind and size underneath
                                    Text(n.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(listOfNotNull(n.kind.label, n.format, unitsText(n)).distinct().joinToString(" · "), color = Color(0xFFD5D9E0), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                // continuation: verified (a cited source states the point) or plainly not verified
                if (!result.original && result.targets.isNotEmpty()) item(key = "verified") {
                    val order = result.watchedStory.mapNotNull { it.aniListId }
                    val stated = result.targets.firstNotNullOfOrNull { t -> points.filter { it.toAniList == t.aniListId }.maxByOrNull { order.indexOf(it.fromAniList) } }
                    val warn = stated == null
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).xGlass(radius = 18.dp)
                            .border(1.dp, (if (warn) X.Warn else X.Good).copy(alpha = 0.45f), RoundedCornerShape(18.dp)).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (warn) "⚠" else "✓", color = if (warn) X.Warn else X.Good, fontSize = 24.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (warn) "Continuation not verified" else "Continuation verified", color = X.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (warn) "No cited source states where the story continues after what you've watched."
                                else "Continue from " + listOfNotNull(stated!!.volume?.let { "Vol. $it" }, stated.chapter?.let { "Ch. $it" }).joinToString(", ").ifBlank { "the stated point" } +
                                    " · ${stated.confidence} · ${stated.source}",
                                color = X.Muted, fontSize = 13.sp,
                            )
                        }
                    }
                }
                item(key = "from") { FromCard(result) }
                when {
                    result.original -> item(key = "original") {
                        Note("AniList lists this as an original story: there's no source work to continue in.", Modifier.padding(top = 8.dp))
                    }
                    result.targets.isEmpty() -> item(key = "none") {
                        Note("AniList doesn't list a source work or adaptation for this line yet.", Modifier.padding(top = 8.dp))
                    }
                    else -> {
                        item(key = "title") { SectionTitle(if (result.targets.all { it.kind == MediaKind.NOVEL }) "Continue the story in the novel" else "Continue the story in print") }
                        items(result.targets, key = { "t-" + it.key }) { t ->
                            // the point after the latest anime entry you've watched, when a cited source states it
                            val order = result.watchedStory.mapNotNull { it.aniListId }
                            val p = points.filter { it.toAniList == t.aniListId }.maxByOrNull { order.indexOf(it.fromAniList) }
                            TargetCard(result.from, t, onOpen, onBack, p, u.nodes["anilist:${p?.fromAniList}"]?.title, coverage[t.aniListId], t.aniListId in corroborated)
                        }
                    }
                }
                if (result.otherAdaptations.isNotEmpty()) item(key = "others") {
                    SectionTitle("Other adaptations of the same source")
                    result.otherAdaptations.forEach { o ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${o.title} · ${o.format ?: o.kind.label} · ${o.dateText ?: "no date"}", color = X.Text, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                "Open", color = X.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { openNode(o, onOpen, onBack) }.padding(12.dp),
                            )
                        }
                    }
                    Note("Adaptations can cover different parts, cut or reorder material, or add original episodes, so one may not line up with another.")
                }
                item(key = "evidence") {
                    Note(
                        "Links: AniList relations · Community (one source). A continuation point is shown only when a cited source " +
                            "states it; otherwise it says unknown. No plot details are shown here.",
                        Modifier.padding(top = 8.dp),
                    )
                    IntelSourcesNote(setOf("anilist", "kb", "wikidata", "mangaupdates", "dango", "anibridge", "wdtalo"))
                }
            }
        }
    }
}

@Composable
private fun FromCard(r: BridgeResult) {
    Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 72.dp, height = 104.dp).clip(RoundedCornerShape(10.dp)).background(X.Glass)) {
                if (r.from.cover != null) AsyncImage(model = r.from.cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Tag(
                    when (r.from.progress) {
                        NodeProgress.WATCHED -> "✓ Watched"
                        NodeProgress.STARTED -> "Watching"
                        else -> r.from.progress.label
                    },
                )
                Text(r.from.title, color = X.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(r.from.kind.label, r.from.format).distinct().joinToString(" · "), color = X.Muted, fontSize = 12.sp)
                val where = when {
                    r.watchedStory.isEmpty() -> "No episodes of this line in your history yet"
                    else -> "Where you are: " + r.watchedStory.joinToString(", ") { n ->
                        if (n.progress == NodeProgress.WATCHED) "${n.title} ✓" else "${n.title} (${n.watchedUnits} ep watched)"
                    }
                }
                Text(where, color = X.Muted, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TargetCard(
    from: UNode, t: UNode, onOpen: (MetaPreview) -> Unit, close: () -> Unit, point: Continuation? = null, pointFrom: String? = null,
    coverage: KnowledgeBase.Coverage? = null, corroborated: Boolean = false,
) {
    val store by AtlasXStore.data.collectAsState()
    val noteKey = "${from.key}>${t.key}"
    val note = store.bridgeNotes[noteKey]
    var editing by remember(noteKey) { mutableStateOf(false) }
    var draft by remember(noteKey) { mutableStateOf(note?.text ?: "") }
    Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(width = 72.dp, height = 104.dp).clip(RoundedCornerShape(10.dp)).background(X.Glass)) {
                if (t.cover != null) AsyncImage(model = t.cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t.title, color = X.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(t.kind.label, unitsText(t), t.dateText, releaseText(t.releaseStatus)).joinToString(" · "),
                    color = X.Muted, fontSize = 12.sp, maxLines = 2,
                )
                if (point != null) {
                    Tag("Continue from " + listOfNotNull(point.volume?.let { "Vol. $it" }, point.chapter?.let { "Ch. $it" }).joinToString(", ").ifBlank { "the stated point" })
                    Text(
                        listOfNotNull(pointFrom?.let { "after $it" + (point.afterEpisode?.let { e -> " ep $e" } ?: "") }, "${point.confidence} · ${point.source}").joinToString(" · "),
                        color = X.Muted, fontSize = 11.sp,
                    )
                    point.citations.take(2).forEach { Text(it, color = X.Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                } else Tag("Adaptation found · continuation point unknown", X.Warn)
                Text(
                    if (corroborated) "Link stated by AniList and Wikidata" else "Link stated by AniList (one source)",
                    color = X.Muted, fontSize = 11.sp,
                )
                if (coverage != null) Text(
                    "MangaUpdates notes the anime covers " + listOfNotNull(coverage.start, coverage.end).joinToString(" – ") +
                        " (MangaUpdates, community-edited; which season isn't stated)",
                    color = X.Text, fontSize = 12.sp,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (note != null && !editing) {
            Text("Your note (not from a source): ${note.text}", color = X.Text, fontSize = 13.sp)
            Text("Saved ${AniDramaTime.localDayIsoOf(note.atMs)} · doesn't change any progress", color = X.Muted, fontSize = 11.sp)
        }
        if (editing) {
            OutlinedTextField(
                value = draft, onValueChange = { draft = it.take(120) }, singleLine = true,
                label = { Text("Where you'll continue (e.g. Vol. 7, Ch. 49)") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = X.Text, unfocusedTextColor = X.Text, focusedBorderColor = X.Accent, unfocusedBorderColor = X.Border,
                    focusedLabelColor = X.Accent, unfocusedLabelColor = X.Muted, cursorColor = X.Accent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (editing) {
                AccentButton("Save note", Modifier.weight(1f), enabled = draft.isNotBlank()) {
                    AtlasXStore.update { d -> d.copy(bridgeNotes = d.bridgeNotes + (noteKey to AtlasXStore.BridgeNote(draft.trim(), AniDramaTime.nowEpochMs()))) }
                    editing = false
                }
                GhostButton("Cancel", Modifier.weight(1f)) { editing = false; draft = note?.text ?: "" }
            } else {
                AccentButton("Find in Library", Modifier.weight(1f), enabled = AtlasXHooks.findInLibrary != null) { openNode(t, onOpen, close) }
                GhostButton(if (note == null) "Add your note" else "Edit note", Modifier.weight(1f)) { editing = true }
            }
        }
        if (note != null && !editing) RemoveNote(noteKey)
    }
}

@Composable
private fun RemoveNote(noteKey: String) {
    Text(
        "Remove note", color = X.Muted, fontSize = 12.sp,
        modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(6.dp))
            .clickable(role = Role.Button) { AtlasXStore.update { d -> d.copy(bridgeNotes = d.bridgeNotes - noteKey) } }
            .padding(8.dp),
    )
}

internal fun releaseText(status: String?): String? = when (status) {
    "FINISHED" -> "Finished"
    "RELEASING" -> "Ongoing"
    "NOT_YET_RELEASED" -> "Not released yet"
    "CANCELLED" -> "Cancelled"
    "HIATUS" -> "On hiatus"
    else -> null
}
