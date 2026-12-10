package com.nuvio.app.features.atlas.expansion

import androidx.compose.foundation.clickable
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
        val items = FranchiseViews.items(u, u.rootKey, wiki, personal, titles)
        val tmdb = HashMap<Int, Int?>()
        items.mapNotNull { it.aniListId }.distinct().take(80).forEach { a -> tmdb[a] = runCatching { KnowledgeBase.animeIds(a)?.tmdbTv }.getOrNull() }
        return FranchiseData(
            u, FranchiseViews.mainLine(u, u.rootKey), items, wiki?.label ?: u.title, al,
            FranchiseViews.countShows(items) { tmdb[it] }, KbCorrections.status,
        )
    }
}

/**
 * Complete Franchise 2.0 (Cinema): every work around a title from AniList relations, TMDB collections, Wikidata
 * franchise membership, signed KB corrections and your own groupings — each with its source. Five views; only stated
 * relations decide order; Wikidata membership is never shown as a sequel.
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
                val views = listOf("Story", "Release", "Recommended", "Generations", "Other")
                XSegmented(views, view) { view = it }
                val (watched, screen) = FranchiseViews.watchedCount(d.items)
                LazyColumn(state = AtlasKept.list(seed, "franchise.list"), contentPadding = PaddingValues(bottom = 32.dp)) {
                    item(key = "sum") {
                        Note(
                            listOfNotNull(
                                "${d.items.size} works",
                                d.shows.takeIf { it > 0 }?.let { "$it ${if (it == 1) "show / film" else "shows / films"} (seasons of one show counted once)" },
                                if (screen > 0) "watched $watched of $screen on screen" else null,
                            ).joinToString(" · "),
                        )
                    }
                    when (view) {
                        0 -> {
                            val story = FranchiseViews.storyOrder(d.items, d.main)
                            if (story == null) item(key = "nostory") { Note("No sources state a story order (prequel / sequel chain) for this title. Use Release order instead.", Modifier.padding(top = 8.dp)) }
                            else items(story, key = { "s-" + it.key }) { FranchiseRow(it, onOpen, onBack) }
                        }
                        1 -> items(FranchiseViews.releaseOrder(d.items), key = { "r-" + it.key }) { FranchiseRow(it, onOpen, onBack) }
                        2 -> {
                            item(key = "rnote") { Note("Main story first; side stories and recaps right after the part they belong to (optional). Only stated relations decide this.") }
                            items(FranchiseViews.recommended(d.universe, d.items, d.main), key = { "c-" + it.key }) { FranchiseRow(it, onOpen, onBack) }
                        }
                        3 -> FranchiseViews.generations(d.items).forEach { (g, list) ->
                            item(key = "g-$g") { SectionTitle(g) }
                            items(list, key = { "g-$g-" + it.key }) { FranchiseRow(it, onOpen, onBack) }
                        }
                        else -> listOf(FranchiseViews.Role.ALTERNATE, FranchiseViews.Role.SPIN_OFF, FranchiseViews.Role.ADAPTATION, FranchiseViews.Role.MEMBER, FranchiseViews.Role.PERSONAL).forEach { r ->
                            val list = d.items.filter { it.role == r }
                            if (list.isNotEmpty()) {
                                item(key = "o-$r") { SectionTitle(r.label) }
                                items(list.sortedBy { it.sortDate }, key = { "o-$r-" + it.key }) { item ->
                                    val me = d.aniListId
                                    val other = item.aniListId
                                    FranchiseRow(
                                        item, onOpen, onBack,
                                        onRemove = if (r == FranchiseViews.Role.PERSONAL && me != null && other != null) ({ CompleteFranchise.setPersonal(me, other, false); CompleteFranchise.setPersonal(other, me, false); reload++ }) else null,
                                    )
                                }
                            }
                        }
                    }
                    if (d.aniListId != null) item(key = "group") { PersonalGrouping(d.aniListId) { reload++ } }
                    item(key = "src") {
                        Note(
                            "Sources: AniList relations, TMDB collections, Wikidata (CC0) franchise membership" +
                                (if (d.correction == null) ", MugiVerse KB corrections" else "") + ". Watched marks come from your Cinema history; " +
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

@Composable
private fun FranchiseRow(i: FranchiseViews.Item, onOpen: (MetaPreview) -> Unit, close: () -> Unit, onRemove: (() -> Unit)? = null) {
    val canOpen = i.kind?.reading != true && (i.aniListId != null || i.openId != null)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).xGlass(radius = 16.dp)
            .then(
                if (canOpen) Modifier.clickable(role = Role.Button, onClickLabel = "Open ${i.title}") {
                    val p = if (i.openId != null) MetaPreview(id = i.openId, type = i.openType ?: "series", name = i.title, poster = i.cover)
                    else com.nuvio.app.features.anidrama.atlasAniListPreview(i.aniListId!!, i.malId, i.format == "MOVIE", i.title, i.cover)
                    close(); com.nuvio.app.features.atlas.AtlasNav.putAwayForDetails(); onOpen(p)
                } else if (i.kind?.reading == true && i.aniListId != null) Modifier.clickable(role = Role.Button, onClickLabel = "Find ${i.title} in Library") {
                    AtlasXHooks.findInLibraryIds?.invoke(i.title, mapOf("al" to i.aniListId.toString()))
                } else Modifier,
            ).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        XArt(i.cover, Modifier.size(width = 52.dp, height = 74.dp), radius = 10.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(i.title, color = X.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(i.kind?.label, i.format?.lowercase()?.replace('_', ' '), i.dateText).joinToString(" · "), color = X.Muted, fontSize = 12.sp, maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tag(i.role.label, if (i.role == FranchiseViews.Role.MAIN) X.Accent else if (i.role == FranchiseViews.Role.PERSONAL || i.role == FranchiseViews.Role.MEMBER) X.Warn else X.Muted)
                if (i.progress == NodeProgress.WATCHED) Tag("✓ Watched", X.Good)
                else if (i.progress == NodeProgress.STARTED) Tag("Started", X.Accent)
            }
            Text("Source: " + i.sources.joinToString(), color = X.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onRemove != null) Text(
            "Remove", color = X.Accent, fontSize = 13.sp,
            modifier = Modifier.clickable(role = Role.Button, onClickLabel = "Remove ${i.title} from your grouping", onClick = onRemove).padding(10.dp),
        )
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
