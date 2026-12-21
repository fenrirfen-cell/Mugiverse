package com.nuvio.app.features.atlas.expansion

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.atlas.AtlasFranchise
import com.nuvio.app.features.atlas.AtlasStatus
import com.nuvio.app.features.home.MetaPreview

/** Which host draws the expansion pages: the most recently composed one (a details page above the tabs wins). */
internal object AtlasXHosts {
    val owners = androidx.compose.runtime.mutableStateListOf<Any>()

    /** Hosts that sit on a details page (they know the page's id). */
    val onDetails = androidx.compose.runtime.mutableStateListOf<Any>()

    /** The host that draws: the newest details-page host, else the newest host (the tabs). A tabs host composed
     *  again after a details page (emulator, Dec 11) must not take the pages away from that details page. */
    fun drawer(): Any? = onDetails.lastOrNull() ?: owners.lastOrNull()
}

/**
 * The expansion pages on a details page: the tabs' host isn't drawn while a details page is on top, so a page opened
 * from the details "Story tools" showed nothing (emulator, Dec 10). When you come back to this details page from a
 * page opened above it, the expansion page you were on comes back too.
 */
@Composable
fun AtlasExpansionHostOnDetails(onOpen: ((MetaPreview) -> Unit)?, pageId: String? = null, pageTitle: String? = null) {
    var seen by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (seen) AtlasXNav.showAgain()
        seen = true
    }
    AtlasExpansionHost(onOpen, pageId, pageTitle)
}

/** Draws whichever expansion screen is open (above Atlas and details); in the main tabs and on details pages. */
@Composable
fun AtlasExpansionHost(onOpen: ((MetaPreview) -> Unit)?, pageId: String? = null, pageTitle: String? = null) {
    val me = androidx.compose.runtime.remember { Any() }
    androidx.compose.runtime.DisposableEffect(me) {
        AtlasXHosts.owners.add(me)
        if (pageId != null) AtlasXHosts.onDetails.add(me)
        onDispose { AtlasXHosts.owners.remove(me); AtlasXHosts.onDetails.remove(me) }
    }
    // a title opened from this details page has closed and this page is on top again: bring the expansion page
    // back. Matched by the page's id, not by this composable: the page can be rebuilt without its saved state
    // (emulator, Dec 11: Dune → Universe → Dune: Part Two → Back showed Dune without Universe)
    val onTop = AtlasXHosts.drawer() === me
    LaunchedEffect(onTop, pageId) { if (onTop && pageId != null && AtlasXNav.hiddenFor == pageId) AtlasXNav.showAgain() }
    if (!onTop) return
    val screen by AtlasXNav.screen.collectAsState()
    val pending by AtlasXNav.pendingOpen.collectAsState()
    // "Watch the adaptation" from the Read side: open its details page here
    LaunchedEffect(pending) {
        val p = pending ?: return@LaunchedEffect
        AtlasXNav.pendingOpen.value = null
        onOpen?.invoke(p)
        AtlasXNav.detailsShown()
    }
    // a title opened from any expansion page: the pages are hidden (kept), Back from details shows them again
    val open: (MetaPreview) -> Unit = { p ->
        if (pageId != null && AtlasXNav.isSameTitle(p.id, p.name, pageId, pageTitle)) {
            // "Open" on the title this details page already shows: close the expansion pages onto it (no second
            // copy of the page; Back then works as on that page — owner's Dec 11 Universe report)
            AtlasXNav.closeAll()
        } else {
            AtlasXNav.hiddenFor = pageId ?: AtlasXNav.topDetailsId
            com.nuvio.app.features.atlas.AtlasNav.putAwayForDetails(); onOpen?.invoke(p)
        }
    }
    val back = { AtlasXNav.close() }
    when (val s = screen) {
        is AtlasXScreen.Universe -> UniverseExplorer(s.seed, back, open)
        is AtlasXScreen.Bridge -> StoryBridge(s.seed, back, open)
        is AtlasXScreen.Memory -> StoryMemory(s.seed, back, open)
        is AtlasXScreen.Characters -> StoryCharactersPage(s.seed, back)
        is AtlasXScreen.Planner -> CatchUpPlanner(s.franchiseKey, back, open)
        is AtlasXScreen.PlannerFor -> PlannerForSeed(s.seed, back, open)
        is AtlasXScreen.Radar -> ReleaseRadar(s.franchiseKey, back, open)
        is AtlasXScreen.Franchise -> CompleteFranchiseScreen(s.seed, back, open)
        null -> {}
    }
}

internal fun AtlasFranchise.seed() = AtlasSeed(id = key, type = kind, name = title, poster = poster, franchiseKey = key)

/** Contextual actions on an Atlas franchise card (no new tabs): Universe, Story Memory, Bridge, Plan, Radar. */
@Composable
fun AtlasFranchiseActions(f: AtlasFranchise, radar: Boolean = false) {
    val left = f.entries.any { (it.status == AtlasStatus.NOT_STARTED || it.status == AtlasStatus.STARTED) }
    val watchedAny = f.entries.any { it.status == AtlasStatus.WATCHED || it.status == AtlasStatus.STARTED }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionChip("Universe") { AtlasXNav.open(AtlasXScreen.Universe(f.seed())) }
        ActionChip("Franchise") { AtlasXNav.open(AtlasXScreen.Franchise(f.seed())) }
        if (watchedAny) ActionChip("Story Memory") { AtlasXNav.open(AtlasXScreen.Memory(f.seed())) }
        if (f.key.startsWith("anilist:")) ActionChip("Story Bridge") { AtlasXNav.open(AtlasXScreen.Bridge(f.seed())) }
        if (left) ActionChip("Plan") { AtlasXNav.open(AtlasXScreen.Planner(f.key)) }
        if (radar) ActionChip("Radar") { AtlasXNav.open(AtlasXScreen.Radar(f.key)) }
    }
}

@Composable
private fun ActionChip(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        label, color = X.Text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1,
        modifier = Modifier.defaultMinSize(minHeight = 40.dp).clip(shape).background(X.Glass).border(1.dp, X.Edge, shape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

/**
 * Title page: one "Characters" button. Opens the Story Memory character gallery on its own page, keeping
 * its Spoiler Shield (Spoiler-safe by default). Nothing loads until tapped. Works with Atlas hidden.
 */
@Composable
fun DetailsCharactersButton(metaId: String, type: String, name: String, poster: String?, leading: @Composable () -> Unit = {}) {
    val seed = AtlasSeed(metaId, type, name, poster)
    // "Based on a manga/novel/…": from the Knowledge Base shipped in the app, offline; hidden when unknown
    var basedOn by androidx.compose.runtime.remember(metaId) { androidx.compose.runtime.mutableStateOf<BasedOnInfo?>(null) }
    LaunchedEffect(metaId, type) { basedOn = BasedOn.lookup(metaId, type) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            // PDF p.9: Follow beside the normal title actions
            leading()
            ActionChip("Characters") { AtlasXNav.open(AtlasXScreen.Characters(seed)) }
        }
        // PDF p.10 "Read the story": small portrait covers (title, role · format) replace the old Based-on chip.
        // Shown only when the Knowledge Base knows the source work; covers and relations come from the cached
        // universe after the page has loaded (never on the title page's load path).
        basedOn?.let { b -> ReadTheStoryShelf(seed, b) }
    }
}

internal data class StoryBook(val title: String, val cover: String?, val role: String, val format: String, val aniListId: Int?)

/** Pure (unit-tested): the books to show — the known source work first ("Original"), then other reading works. */
internal fun storyBooks(b: BasedOnInfo, nodes: List<UNode>, links: List<ULink>, formatOf: (UNode) -> String): List<StoryBook> {
    val reading = nodes.filter { it.kind.reading }
    val original = reading.firstOrNull { it.aniListId == b.workAniList }
    val first = StoryBook(
        original?.title ?: b.workTitle ?: "Source work", original?.cover, "Original",
        original?.let(formatOf) ?: b.label.removePrefix("Based on a ").replaceFirstChar { it.uppercase() }, b.workAniList,
    )
    val rest = reading.filter { it.aniListId != b.workAniList }.take(5).map { n ->
        val role = links.firstOrNull { (it.from == n.key || it.to == n.key) }?.type?.label ?: "Related"
        StoryBook(n.title, n.cover, role, formatOf(n), n.aniListId)
    }
    return listOf(first) + rest
}

@Composable
private fun ReadTheStoryShelf(seed: AtlasSeed, b: BasedOnInfo) {
    var books by androidx.compose.runtime.remember(seed.id) { androidx.compose.runtime.mutableStateOf(storyBooks(b, emptyList(), emptyList()) { it.kind.label }) }
    LaunchedEffect(seed.id) {
        val u = runCatching { AtlasUniverseRepository.universe(seed) }.getOrNull() ?: return@LaunchedEffect
        books = storyBooks(b, u.nodes.values.toList(), u.links) { n ->
            when (n.format?.uppercase()) { "NOVEL" -> if (n.kind == MediaKind.NOVEL) "Light novel" else "Novel"; else -> n.kind.label }
        }
    }
    val find = AtlasXHooks.findInLibraryIds
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text("Read the story", color = X.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            books.forEach { book ->
                Column(
                    Modifier.width(96.dp).clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = find != null, role = Role.Button, onClickLabel = "Find ${book.title} in Library") {
                            find?.invoke(book.title, book.aniListId?.let { mapOf("al" to it.toString()) } ?: emptyMap())
                        },
                ) {
                    androidx.compose.foundation.layout.Box(
                        Modifier.width(96.dp).height(136.dp).clip(RoundedCornerShape(8.dp)).background(X.Glass).border(1.dp, X.Edge, RoundedCornerShape(8.dp)),
                    ) {
                        if (book.cover != null) coil3.compose.AsyncImage(book.cover, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.matchParentSize())
                    }
                    Text(book.title, color = X.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, lineHeight = 15.sp, modifier = Modifier.padding(top = 5.dp))
                    Text("${book.role} · ${book.format}", color = X.Muted, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

/**
 * Details page (Modern): "Story tools" row under the availability card. Bridge only for titles with an
 * AniList-linked id (anime); nothing is fetched until you tap.
 */
@Composable
fun AtlasStoryTools(metaId: String, type: String, name: String, poster: String?) {
    // Not on the title page any more (Characters replaces it); hidden with Atlas
    if (!com.nuvio.app.core.build.AppFeaturePolicy.atlasEnabled) return
    val seed = AtlasSeed(metaId, type, name, poster)
    val anime = metaId.startsWith("anilist:") || metaId.startsWith("mal:") || metaId.startsWith("kitsu:")
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text("Story tools", color = X.Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ActionChip("Universe") { AtlasXNav.open(AtlasXScreen.Universe(seed)) }
            ActionChip("Franchise") { AtlasXNav.open(AtlasXScreen.Franchise(seed)) }
            ActionChip("Story Memory") { AtlasXNav.open(AtlasXScreen.Memory(seed)) }
            if (anime) ActionChip("Story Bridge") { AtlasXNav.open(AtlasXScreen.Bridge(seed)) }
            ActionChip("Plan") { AtlasXNav.open(AtlasXScreen.PlannerFor(seed)) }
        }
    }
}

/**
 * Finds the Atlas franchise holding a title (by provider id: AniList entry, TMDB show, TMDB movie in a
 * collection), loading Atlas if needed, then shows its planner. Atlas only knows titles from your history.
 */
@Composable
private fun PlannerForSeed(seed: AtlasSeed, onBack: () -> Unit, onOpen: ((MetaPreview) -> Unit)? = null) {
    val state by com.nuvio.app.features.atlas.AtlasRepository.state.collectAsState()
    var keys by androidx.compose.runtime.remember(seed) { androidx.compose.runtime.mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(seed) {
        val ani = runCatching { AtlasWork.run { AtlasUniverseRepository.aniListIdOf(seed) } }.getOrNull()
        val tmdb = if (ani == null) runCatching {
            com.nuvio.app.features.tmdb.TmdbService.ensureTmdbId(seed.id, if (seed.type == "movie") "movie" else "tv")
        }.getOrNull() else null
        keys = buildSet {
            ani?.let { add("anilist:$it") }
            tmdb?.let { if (seed.type == "movie") add("tmdb:movie:$it") else add("tmdb:tv:$it") }
        }
        if (state.franchises.isEmpty()) runCatching { com.nuvio.app.features.atlas.AtlasRepository.load() }
    }
    val k = keys
    val found = k?.let { ks -> state.franchises.firstOrNull { f -> f.key in ks || f.entries.any { it.key in ks } } }
    if (found != null) CatchUpPlanner(found.key, onBack, onOpen)
    else XPage("Catch-Up Planner", onBack, subtitle = seed.name) {
        if (k == null || state.loading) androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator(color = X.Accent)
        } else Note(
            "Atlas builds plans for franchises from your watch history, and this title isn't in it yet (or has no TMDB / AniList link). " +
                "Watch an episode or movie and it shows up here.",
            androidx.compose.ui.Modifier.padding(top = 16.dp),
        )
    }
}
