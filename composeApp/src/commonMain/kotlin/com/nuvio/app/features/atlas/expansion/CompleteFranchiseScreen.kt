package com.nuvio.app.features.atlas.expansion

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.addons.httpPostJson
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import com.nuvio.app.features.home.MetaPreview
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private class FranchiseData(
    val universe: Universe,
    val main: List<String>,
    val items: List<FranchiseViews.Item>,
    val label: String,
    val aniListId: Int?,
    val shows: Int,
    val correction: String?,
)

private object FranchiseLoader {
    private val json = Json { ignoreUnknownKeys = true }

    /** AniList titles / covers / formats for franchise members outside the story Universe (cached 7 days). */
    suspend fun titles(ids: List<Int>): Map<Int, Triple<String, String?, String?>> {
        val ok = ids.filter { it > 0 }.distinct().take(50)
        if (ok.isEmpty()) return emptyMap()
        val q = "query(\$ids:[Int]){Page(perPage:50){media(id_in:\$ids){id format title{english romaji} coverImage{medium}}}}"
        val body = buildJsonObject { put("query", q); put("variables", buildJsonObject { putJsonArray("ids") { ok.forEach { add(it) } } }) }.toString()
        val text = runCatching {
            AniDramaDiskCache.text("atlasx|titles|${ok.sorted().joinToString(",").hashCode()}", 7 * AniDramaDiskCache.DAY, survivesRefresh = true) {
                httpPostJson("https://graphql.anilist.co", body)
            }
        }.getOrNull() ?: return emptyMap()
        val media = ((((json.parseToJsonElement(text) as? JsonObject)?.get("data") as? JsonObject)?.get("Page") as? JsonObject)?.get("media") as? JsonArray).orEmpty()
        return media.mapNotNull { m ->
            val o = m as? JsonObject ?: return@mapNotNull null
            val id = (o["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            val t = o["title"] as? JsonObject
            fun s(x: JsonObject?, k: String) = (x?.get(k) as? JsonPrimitive)?.takeIf { it.isString }?.content
            val title = s(t, "english") ?: s(t, "romaji") ?: return@mapNotNull null
            id to Triple(title, s(o["coverImage"] as? JsonObject, "medium"), s(o, "format"))
        }.toMap()
    }

    suspend fun load(seed: AtlasSeed, force: Boolean): FranchiseData? {
        val raw = AtlasUniverseRepository.universe(seed, force) ?: return null
        val fixes = runCatching { KbCorrections.current() }.getOrNull()
        val u = KbCorrections.apply(raw, fixes, kotlin.time.Clock.System.now().toEpochMilliseconds())
        val al = runCatching { AtlasUniverseRepository.aniListIdOf(seed) }.getOrNull()
        val wiki = KbCorrections.apply(al?.let { runCatching { KnowledgeBase.franchiseOf(it) }.getOrNull() }, fixes)
        val personal = al?.let { CompleteFranchise.personalFor(it) }.orEmpty()
        val inUniverse = u.nodes.values.mapNotNull { it.aniListId }.toSet()
        val titles = titles((wiki?.members.orEmpty().map { it.aniListId } + personal).filter { it !in inUniverse })
        val raw0 = FranchiseViews.items(u, u.rootKey, wiki, personal, titles)
        val tmdb = HashMap<Int, Int?>()
        raw0.mapNotNull { it.aniListId }.distinct().take(80).forEach { a -> tmdb[a] = runCatching { KnowledgeBase.animeIds(a)?.tmdbTv }.getOrNull() }
        // AniList seasons that are one TMDB show go under that series (counted once)
        val items = FranchiseViews.groupSeasons(raw0) { tmdb[it] }
        return FranchiseData(
            u, FranchiseViews.mainLine(u, u.rootKey), items, wiki?.label ?: u.title, al,
            FranchiseViews.countShows(items) { tmdb[it] }, KbCorrections.status,
        )
    }
}

/**
 * Complete Franchise (Cinema): every work around a title from AniList relations, TMDB collections and seasons,
 * Wikidata franchise membership, signed KB corrections and your own groupings — each with its source. Seasons are
 * shown under their series and counted once with it; only stated relations decide order; Wikidata membership is never
 * shown as a sequel. Each ordering has its own presentation (numbered story, years, watch guide with optional extras,
 * generations, related works by kind).
 */
@Composable
internal fun CompleteFranchiseScreen(seed: AtlasSeed, onBack: () -> Unit, onOpen: (MetaPreview) -> Unit) {
    var data by remember(seed) { mutableStateOf<FranchiseData?>(null) }
    var loading by remember(seed) { mutableStateOf(true) }
    var reload by remember(seed) { mutableIntStateOf(0) }
    var view by AtlasKept.value(seed, "franchise.view") { 0 }
    LaunchedEffect(seed, reload) {
        loading = true
        data = runCatching { AtlasWork.run { FranchiseLoader.load(seed, force = reload > 0) } }.getOrNull() ?: data
        loading = false
    }
    val d = data
    XPage("Complete Franchise", onBack, subtitle = d?.label ?: seed.name, onRefresh = { reload++ }, refreshing = loading) {
        when {
            d == null && loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = X.Accent) }
            d == null -> Note("No stated relations for this title (AniList / TMDB / Wikidata), so there's no franchise to show. Titles are never matched by name.", Modifier.padding(top = 16.dp))
            else -> {
                // a scrolling row of orderings: never squeezed or overlapping on narrow screens or large fonts
                ChipRow { FRANCHISE_VIEWS.forEachIndexed { i, (label, _) -> XChip(label, view == i) { view = i } } }
                Note(FRANCHISE_VIEWS[view.coerceIn(0, FRANCHISE_VIEWS.lastIndex)].second)
                val (watched, screen) = FranchiseViews.watchedCount(d.items)
                val byKey = d.items.associateBy { it.key }
                val row: @Composable (FranchiseViews.Item, Int?, List<FranchiseViews.Item>) -> Unit = { i, n, kids ->
                    FranchiseCard(i, n, kids, byKey, onOpen, onBack)
                }
                LazyColumn(state = AtlasKept.list(seed, "franchise.list"), contentPadding = PaddingValues(bottom = 32.dp)) {
                    item(key = "head") { FranchiseHeader(d, watched, screen) }
                    when (view) {
                        0 -> {
                            val story = FranchiseViews.storyOrder(d.items, d.main)
                            if (story == null) item(key = "nostory") { Note("No source states a story order (prequel / sequel chain) for this title. Release order and the Watch guide still list everything.", Modifier.padding(top = 8.dp)) }
                            else {
                                val nested = FranchiseViews.nest(story, d.items.filter { it.key in story.map { s -> s.key }.toSet() })
                                itemsIndexed(nested, key = { _, p -> "s-" + p.first.key }) { i, (top, kids) -> row(top, i + 1, kids) }
                            }
                        }
                        1 -> FranchiseViews.releaseOrder(d.items.filter { !it.container }).groupBy { it.sortDate.take(4) }.forEach { (year, list) ->
                            item(key = "y-$year") { YearHeader(if (year == "9999") "Date not stated" else year, list.size) }
                            items(list, key = { "r-" + it.key }) { row(it, null, emptyList()) }
                        }
                        2 -> {
                            var n = 0
                            val nested = FranchiseViews.nest(FranchiseViews.recommended(d.universe, d.items, d.main), d.items)
                            items(nested.map { (top, kids) -> Triple(top, kids, if (top.role.optional) null else ++n) }, key = { "c-" + it.first.key }) { (top, kids, num) -> row(top, num, kids) }
                        }
                        3 -> {
                            val gens = FranchiseViews.generations(d.items)
                            if (gens.size == 1 && gens.first().first == "Not grouped by a source") item(key = "nogen") {
                                Note("No source (Wikidata via the Knowledge Base) states generations for this franchise yet, so everything is in one group.", Modifier.padding(top = 4.dp))
                            }
                            gens.forEach { (g, list) ->
                                val done = list.count { !it.container && it.progress == NodeProgress.WATCHED }
                                val countable = list.count { !it.container && it.kind?.reading == false && it.progress != NodeProgress.UPCOMING && it.progress != NodeProgress.NOT_TRACKED_HERE && it.progress != null }
                                item(key = "g-$g") { YearHeader(g, list.size, if (countable > 0) "$done of $countable watched" else null) }
                                items(FranchiseViews.nest(list, list), key = { "g-$g-" + it.first.key }) { (top, kids) -> row(top, null, kids) }
                            }
                        }
                        else -> {
                            val related = FranchiseViews.related(d.items)
                            if (related.isEmpty()) item(key = "norel") { Note("Nothing outside the main story is stated for this title.", Modifier.padding(top = 4.dp)) }
                            related.forEach { (label, list) ->
                                item(key = "o-$label") { YearHeader(label, list.size) }
                                items(list, key = { "o-$label-" + it.key }) { item ->
                                    val me = d.aniListId
                                    val other = item.aniListId
                                    FranchiseCard(
                                        item, null, emptyList(), byKey, onOpen, onBack,
                                        onRemove = if (item.role == FranchiseViews.Role.PERSONAL && me != null && other != null) ({ CompleteFranchise.setPersonal(me, other, false); CompleteFranchise.setPersonal(other, me, false); reload++ }) else null,
                                    )
                                }
                            }
                        }
                    }
                    if (d.aniListId != null) item(key = "group") { PersonalGrouping(d.aniListId) { reload++ } }
                    item(key = "src") {
                        Note(
                            "Sources: AniList relations, TMDB collections and seasons, Wikidata (CC0) franchise membership" +
                                (if (d.correction == null) ", MugiVerse KB corrections" else "") + ". Each work names its source in its accessibility label; " +
                                "works that come only from Wikidata or your grouping say so on the card. Watched marks come from your Cinema history; " +
                                "reading progress stays in the Library. KB corrections: " + (d.correction ?: "active") + ".",
                        )
                        val off = AtlasXStore.data.value.correctionsOff
                        GhostButton(if (off) "Turn KB corrections on" else "Turn KB corrections off", Modifier.padding(horizontal = 16.dp)) {
                            AtlasXStore.update { it.copy(correctionsOff = !off) }; reload++
                        }
                    }
                }
            }
        }
    }
}

private val FRANCHISE_VIEWS = listOf(
    "Story order" to "As the story is told: the stated prequel / sequel chain, each series with its seasons.",
    "Release order" to "When each work came out, by year.",
    "Watch guide" to "Main story numbered; side stories, specials and recaps marked optional after the part they belong to.",
    "Generations" to "The franchise's generations as Wikidata states them (membership, not a story order).",
    "Related" to "Movies, specials, spin-offs, alternate versions, adaptations and other franchise works.",
)

@Composable
private fun FranchiseHeader(d: FranchiseData, watched: Int, screen: Int) {
    val root = d.universe.nodes[d.universe.rootKey]
    val top = d.items.count { it.parentKey == null && it.role != FranchiseViews.Role.PERSONAL }
    // seasons only — specials are counted with the optional works, not as a season
    val seasons = FranchiseViews.seasonCount(d.items)
    val optional = d.items.count { it.role.optional }
    // approved mockup: a wide art hero with the title over it, "X of N" and a progress bar with its percent
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).height(176.dp).xGlass(XGlass.Frosted, 20.dp)) {
        if (root?.cover != null) coil3.compose.AsyncImage(
            model = root.cover, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)), alpha = 0.55f,
        )
        Box(
            Modifier.fillMaxSize().clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)).background(
                androidx.compose.ui.graphics.Brush.verticalGradient(0f to androidx.compose.ui.graphics.Color(0x330D0F12), 1f to androidx.compose.ui.graphics.Color(0xF20D0F12)),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(d.label, color = X.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 30.sp)
            Text(
                listOfNotNull(
                    "$top ${if (top == 1) "title" else "titles"}",
                    seasons.takeIf { it > 0 }?.let { "$it ${if (it == 1) "season" else "seasons"} under their series" },
                    optional.takeIf { it > 0 }?.let { "$it optional" },
                ).joinToString(" · "),
                color = X.Text.copy(alpha = 0.85f), fontSize = 13.sp,
            )
            if (screen > 0) {
                val f = watched.toFloat() / screen
                XProgress(f, Modifier.padding(top = 2.dp), label = "${(f * 100).toInt()}%")
                Text("$watched of $screen seasons and films finished · episode progress is on each title", color = X.Muted, fontSize = 11.sp)
            }
        }
    }
}

/** Mockup status mark: ✓ filled (watched), half (in progress), empty ring (not yet). */
@Composable
private fun StatusMark(p: NodeProgress?) {
    val shape = androidx.compose.foundation.shape.CircleShape
    when (p) {
        NodeProgress.WATCHED -> Box(Modifier.size(24.dp).clip(shape).background(X.Accent), contentAlignment = Alignment.Center) {
            Text("✓", color = X.OnAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        NodeProgress.STARTED -> Box(Modifier.size(24.dp).clip(shape).border(2.dp, X.Accent, shape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(10.dp).clip(shape).background(X.Accent))
        }
        NodeProgress.NOT_STARTED -> Box(Modifier.size(24.dp).clip(shape).border(2.dp, X.Muted, shape))
        else -> {}
    }
}

@Composable
private fun YearHeader(title: String, count: Int, extra: String? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = X.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(listOfNotNull("$count", extra).joinToString(" · "), color = X.Muted, fontSize = 12.sp)
    }
}

private fun FranchiseViews.Item.open(onOpen: (MetaPreview) -> Unit, close: () -> Unit): (() -> Unit)? {
    val i = this
    return when {
        i.kind?.reading != true && i.openId != null -> ({
            com.nuvio.app.features.atlas.AtlasNav.putAwayForDetails() // hide, not close: Back returns to Franchise
            onOpen(MetaPreview(id = i.openId, type = i.openType ?: "series", name = i.title, poster = i.cover))
        })
        i.kind?.reading != true && i.aniListId != null -> ({
            com.nuvio.app.features.atlas.AtlasNav.putAwayForDetails() // hide, not close: Back returns to Franchise
            onOpen(com.nuvio.app.features.anidrama.atlasAniListPreview(i.aniListId, i.malId, i.format == "MOVIE", i.title, i.cover))
        })
        i.kind?.reading == true && i.aniListId != null -> ({ AtlasXHooks.findInLibraryIds?.invoke(i.title, mapOf("al" to i.aniListId.toString())); Unit })
        else -> null
    }
}

private fun FranchiseViews.Item.meta(): String = listOfNotNull(
    kind?.label,
    format?.lowercase()?.replace('_', ' ')?.takeIf { !it.startsWith("season") && it != "series" },
    dateText?.take(4),
).joinToString(" · ")

@Composable
private fun ProgressTag(p: NodeProgress?) {
    when (p) {
        NodeProgress.WATCHED -> Tag("✓ Finished", X.Good)
        NodeProgress.STARTED -> Tag("In progress", X.Accent)
        NodeProgress.UPCOMING -> Tag("Upcoming", X.Muted)
        else -> {}
    }
}

/**
 * One work: a numbered card (story / guide) or a plain one, its seasons listed under it. The role tag only appears
 * when it says something (not for the main story); the source shows on the card only when it's Wikidata membership,
 * a KB correction or your own grouping — every card's accessibility label names its sources.
 */
@Composable
private fun FranchiseCard(
    i: FranchiseViews.Item,
    number: Int?,
    seasons: List<FranchiseViews.Item>,
    byKey: Map<String, FranchiseViews.Item>,
    onOpen: (MetaPreview) -> Unit,
    close: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val tap = i.open(onOpen, close)
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)) {
        if (number != null) Box(Modifier.padding(top = 8.dp, end = 8.dp).size(28.dp).xGlass(XGlass.Selected, 14.dp), contentAlignment = Alignment.Center) {
            Text("$number", color = X.OnAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).xGlass(radius = 16.dp)) {
            Row(
                Modifier.fillMaxWidth()
                    .then(if (tap != null) Modifier.clickable(role = Role.Button, onClickLabel = "Open ${i.title}", onClick = tap) else Modifier)
                    .semantics(mergeDescendants = true) { contentDescription = i.title + ". " + i.role.label + ". Source: " + i.sources.joinToString() }
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                XArt(i.cover, Modifier.size(width = 60.dp, height = 86.dp), radius = 10.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    val parent = i.parentKey?.let { byKey[it] }
                    Text(i.title, color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (parent != null && seasons.isEmpty()) Text("Part of ${parent.title}", color = X.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val meta = i.meta()
                    if (meta.isNotBlank()) Text(meta, color = X.Muted, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (i.role != FranchiseViews.Role.MAIN && i.role != FranchiseViews.Role.SEASON) {
                            Tag(i.role.label, if (i.role == FranchiseViews.Role.PERSONAL || i.role == FranchiseViews.Role.MEMBER) X.Warn else X.Muted)
                        }
                        if (i.progress == NodeProgress.UPCOMING) ProgressTag(i.progress)
                    }
                    val notable = i.sources.filter { it == "Wikidata" && i.role == FranchiseViews.Role.MEMBER || it == "You" || it == KbCorrections.SOURCE }
                    if (notable.isNotEmpty()) Text("Source: " + notable.joinToString(), color = X.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!i.container && onRemove == null) StatusMark(i.progress)
                if (onRemove != null) Text(
                    "Remove", color = X.Accent, fontSize = 13.sp,
                    modifier = Modifier.clickable(role = Role.Button, onClickLabel = "Remove ${i.title} from your grouping", onClick = onRemove).padding(10.dp),
                )
            }
            // seasons under their series (one card, counted once)
            seasons.forEach { s ->
                val st = s.open(onOpen, close)
                Row(
                    Modifier.fillMaxWidth()
                        .then(if (st != null) Modifier.clickable(role = Role.Button, onClickLabel = "Open ${s.title}", onClick = st) else Modifier)
                        .semantics(mergeDescendants = true) { contentDescription = s.title + " of " + i.title + ". Source: " + s.sources.joinToString() }
                        .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    XArt(s.cover, Modifier.size(width = 36.dp, height = 52.dp), radius = 8.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, color = X.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val m = listOfNotNull(s.dateText?.take(4), s.role.takeIf { it.optional }?.label).joinToString(" · ")
                        if (m.isNotBlank()) Text(m, color = X.Muted, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    if (s.progress == NodeProgress.UPCOMING) ProgressTag(s.progress) else StatusMark(s.progress)
                }
            }
        }
    }
}

/** Your own grouping: add an AniList work by id or link (labelled "Your grouping — not verified"). */
@Composable
private fun PersonalGrouping(me: Int, onChanged: () -> Unit) {
    var text by remember { mutableStateOf("") }
    Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text("Your grouping", color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text("Add a work no source links here (an AniList link or id). It stays on this phone, marked \"not verified\".", color = X.Muted, fontSize = 12.sp)
        BasicTextField(
            text, { text = it }, singleLine = true, textStyle = TextStyle(color = X.Text, fontSize = 15.sp), cursorBrush = SolidColor(X.Accent),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).xGlass(radius = 12.dp).padding(12.dp),
        )
        val id = Regex("anilist\\.co/(?:anime|manga)/(\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: text.trim().toIntOrNull()
        AccentButton("Add to this franchise", enabled = id != null && id > 0 && id != me) {
            CompleteFranchise.setPersonal(me, id!!, true); text = ""; onChanged()
        }
    }
}
