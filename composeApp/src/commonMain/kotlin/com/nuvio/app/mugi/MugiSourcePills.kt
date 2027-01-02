package com.nuvio.app.mugi

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.anidrama.AniDramaRegion
import com.nuvio.app.features.anidrama.AniDramaRows
import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.HomeRepository
import com.nuvio.app.features.home.HomeUiState
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.buildHomeCatalogDefinitions
import com.nuvio.app.readmode.FenrirPluginHost
import com.nuvio.app.readmode.FenrirPlugins
import com.nuvio.app.readmode.FenrirSourceFlags
import com.nuvio.app.readmode.FenrirSourceHealth
import com.nuvio.app.readmode.FenrirSourceHome
import com.nuvio.app.readmode.FenrirSourceSections
import com.nuvio.app.readmode.FenrirSourcesHub
import com.nuvio.app.voyage.VoyageBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.app_aniyomi
import nuvio.composeapp.generated.resources.app_cloudstream
import nuvio.composeapp.generated.resources.app_stremio
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** The three places shows come from, each with its own pill under the tabs. */
enum class MugiSourceKind(val label: String, val icon: DrawableResource) {
    STREMIO("Stremio", Res.drawable.app_stremio),
    CLOUDSTREAM("CloudStream", Res.drawable.app_cloudstream),
    ANIYOMI("Aniyomi", Res.drawable.app_aniyomi),
}

/** Home with one Stremio add-on only (null: all of them together, as before). Kept on this phone. */
object MugiStremioHome {
    private const val KEY = "mugi_stremio_home"
    private val _picked = MutableStateFlow<String?>(null)
    val picked: StateFlow<String?> = _picked.asStateFlow()

    /** The picked add-on's own page: every list it has, also the ones that are off on Home. */
    data class Page(val url: String, val loading: Boolean, val sections: List<HomeCatalogSection>)
    private val _page = MutableStateFlow<Page?>(null)
    val page: StateFlow<Page?> = _page.asStateFlow()
    private val kept = HashMap<String, List<HomeCatalogSection>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    fun load() { _picked.value = VoyageBridge.load(KEY)?.takeIf { it.isNotBlank() } }

    fun pick(manifestUrl: String?) {
        if (_picked.value == manifestUrl) return
        _picked.value = manifestUrl
        VoyageBridge.save(KEY, manifestUrl.orEmpty())
        if (manifestUrl != null) open(manifestUrl)
    }

    /** Loads the page; the lists from last time show until the new ones are in. */
    fun open(manifestUrl: String, force: Boolean = false) {
        if (!force && _page.value?.url == manifestUrl) return
        job?.cancel()
        _page.value = Page(manifestUrl, loading = true, sections = kept[manifestUrl].orEmpty())
        job = scope.launch {
            // right after the app starts the add-on itself may still be loading
            val addon = withTimeoutOrNull(20_000) {
                AddonRepository.uiState.mapNotNull { s -> s.addons.firstOrNull { it.manifestUrl == manifestUrl && it.isActive } }.first()
            }
            val rows = ArrayList<HomeCatalogSection>()
            addon?.let { buildHomeCatalogDefinitions(listOf(it)) }.orEmpty().take(40).chunked(4).forEach { few ->
                rows += few.map { d -> async { runCatching { HomeRepository.sectionOf(d, force) }.getOrNull() } }.awaitAll().filterNotNull().filter { it.items.isNotEmpty() }
                // one after another, so what you're looking at doesn't move
                if (rows.size > _page.value?.sections.orEmpty().size) _page.value = Page(manifestUrl, loading = true, sections = rows.toList())
            }
            if (rows.isNotEmpty()) kept[manifestUrl] = rows
            _page.value = Page(manifestUrl, loading = false, sections = rows.ifEmpty { kept[manifestUrl].orEmpty() })
        }
    }

    /** Home with only this add-on's lists, and the big card from its own titles (unit-tested). */
    fun only(state: HomeUiState, manifestUrl: String?, page: Page?): HomeUiState {
        if (manifestUrl == null) return state
        val rows = page?.takeIf { it.url == manifestUrl }?.sections.orEmpty()
        // a few of each kind, so Movies and TV Shows both have a card
        val titles = rows.flatMap { it.items }.filter { !it.poster.isNullOrBlank() || !it.banner.isNullOrBlank() }.distinctBy { "${it.type}:${it.id}" }
        fun lead(list: List<MetaPreview>) = (list.filter { !it.banner.isNullOrBlank() } + list).distinct().take(6)
        val (movies, shows) = titles.partition { MugiWatch.matches(it.type, WatchKind.MOVIES) }
        return state.copy(isLoading = page == null || page.url != manifestUrl || page.loading, sections = rows, heroItems = lead(movies) + lead(shows))
    }

    /** Whether [addon] has a list for [category]; told from the lists' names, so nothing is loaded for it. */
    internal fun has(addon: ManagedAddon, category: MugiAether.Category, region: AniDramaRegion): Boolean = addon.manifest?.catalogs.orEmpty().any { c ->
        if (c.extra.any { it.isRequired }) return@any false
        val at = AniDramaRows.regionOf(
            HomeCatalogSection(key = "", title = c.name, subtitle = "", addonName = addon.manifest?.name.orEmpty(), target = CatalogTarget.Addon(addon.manifestUrl, c.type, c.id), items = emptyList()),
        )
        when (category) {
            MugiAether.Category.MOVIES -> at == null && MugiWatch.matches(c.type, WatchKind.MOVIES)
            MugiAether.Category.TV -> at == null && !MugiWatch.matches(c.type, WatchKind.MOVIES)
            else -> at == region
        }
    }
}

/** How often you opened each source: the ones you use most come first. */
object MugiSourceUse {
    private const val KEY = "mugi_source_use"
    private val _times = MutableStateFlow<Map<String, Int>>(emptyMap())
    val times: StateFlow<Map<String, Int>> = _times.asStateFlow()

    fun load() { _times.value = read(VoyageBridge.load(KEY)) }

    fun used(id: String) {
        _times.value = _times.value + (id to (_times.value[id] ?: 0) + 1)
        VoyageBridge.save(KEY, _times.value.entries.joinToString("\n") { "${it.value}\t${it.key}" })
    }

    /** Unit-tested. */
    internal fun read(saved: String?): Map<String, Int> = saved.orEmpty().lineSequence().mapNotNull { line ->
        val n = line.substringBefore('\t').toIntOrNull() ?: return@mapNotNull null
        line.substringAfter('\t', "").takeIf { it.isNotBlank() }?.let { it to n }
    }.toMap()
}

/** One source in an open pill. [trouble]: a colored dot, null while it works. */
internal class MugiPillSource(val id: String, val name: String, val icon: String?, val kind: MugiSourceKind, val trouble: Color?, val troubleText: String?, val pin: Int = Int.MAX_VALUE)

object MugiSourcePills {
    /** The pill that's open, if any. */
    val open = mutableStateOf<MugiSourceKind?>(null)

    /** Your pinned ones in your order, then the ones you open most, then by name (unit-tested). */
    internal fun order(sources: List<MugiPillSource>, times: Map<String, Int>): List<MugiPillSource> =
        sources.sortedWith(compareBy<MugiPillSource>({ it.pin }, { -(times[it.id] ?: 0) }, { it.name.lowercase() }))

    /** Whole sources only: how many stand side by side in [room] (unit-tested). */
    internal fun atOnce(room: Float): Int = if (room < 420f) 3 else (room / 128f).toInt().coerceIn(3, 9)
}

private const val RED = 0xFFFF8A8A
private const val YELLOW = 0xFFFFD27A

@Composable
private fun sourcesOf(kind: MugiSourceKind, category: MugiAether.Category): List<MugiPillSource> {
    val times by MugiSourceUse.times.collectAsStateWithLifecycle()
    val anime = category == MugiAether.Category.ANIME || category == MugiAether.Category.DRAMA
    if (kind == MugiSourceKind.STREMIO) {
        val addons by AddonRepository.uiState.collectAsStateWithLifecycle()
        val region by MugiAniState.region.collectAsStateWithLifecycle()
        return remember(addons, category, region, times) {
            val at = AniDramaRegion.entries.getOrElse(region) { AniDramaRegion.Anime }
            MugiSourcePills.order(
                // only the ones that have something for this tab, also when their lists are off on Home
                addons.addons.filter { it.isActive && MugiStremioHome.has(it, category, at) }.map { a ->
                    MugiPillSource(a.manifestUrl, a.displayTitle, a.manifest?.logoUrl, kind, a.errorMessage?.let { Color(RED) }, a.errorMessage?.let { "not answering" })
                },
                times,
            )
        }
    }
    // Aniyomi only has anime
    val host: FenrirPluginHost? = if (kind == MugiSourceKind.ANIYOMI) FenrirPlugins.aniyomi.takeIf { anime } else FenrirPlugins.cloudStream
    val loaded = host?.state?.collectAsStateWithLifecycle()?.value
    val flags by FenrirSourceFlags.flags.collectAsStateWithLifecycle()
    val pins by FenrirSourceFlags.pinOrder.collectAsStateWithLifecycle()
    val sections by FenrirSourceSections.overrides.collectAsStateWithLifecycle()
    val health by FenrirSourceHealth.entries.collectAsStateWithLifecycle()
    val picked by FenrirSourceHome.selected.collectAsStateWithLifecycle()
    return remember(host, loaded, flags, pins, sections, health, picked, category, times) {
        val want = if (anime) FenrirSourceSections.Section.ANIME else FenrirSourceSections.Section.CINEMA
        MugiSourcePills.order(
            host?.homeSources().orEmpty().mapNotNull { s ->
                val key = FenrirSourceFlags.key(host!!.id, s.name)
                val fits = FenrirSourceFlags.get(key).home && FenrirSourceSections.matches(FenrirSourceSections.of(key, s, kind == MugiSourceKind.ANIYOMI), want)
                if (!fits && s.id != picked) return@mapNotNull null
                val h = health[s.id]?.health
                MugiPillSource(
                    s.id, s.name, s.iconUrl, kind,
                    when (h) { FenrirSourceHealth.Health.UNAVAILABLE -> Color(RED); FenrirSourceHealth.Health.SLOW -> Color(YELLOW); else -> null },
                    when (h) { FenrirSourceHealth.Health.UNAVAILABLE -> "site is down"; FenrirSourceHealth.Health.SLOW -> "slow today"; else -> null },
                    pins.indexOf(key).let { if (it < 0) Int.MAX_VALUE else it },
                )
            },
            times,
        )
    }
}

/**
 * Movies, TV Shows, Anime and Asian Drama with the source pills under them, on one glass card (owner-approved, Jan 2).
 * Closed: the house and one pill for each app. Open: the house stays, the pill turns into a small white button, and its
 * sources stand beside it, always whole ones; swipe or press the arrow for the next.
 */
@Composable
fun MugiTabsCard(
    category: MugiAether.Category, onCategory: (MugiAether.Category) -> Unit,
    /** The CloudStream or Aniyomi source on the page now. */
    source: String?,
    onHome: () -> Unit, onPick: (MugiSourceKind, String) -> Unit, onAll: (MugiSourceKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = MugiGlassCards.side).height(MugiAether.tabsCard).mugiGlassBody().padding(horizontal = 8.dp)) {
        Tabs(category) { MugiSourcePills.open.value = null; onCategory(it) }
        Pills(category, source, onHome, onPick, onAll)
    }
}

/** The largest of [sizes] at which [text] fits. */
@Composable
private fun fitting(text: String, room: Dp, weight: FontWeight, sizes: List<Float>): Float {
    val measure = rememberTextMeasurer()
    val style = LocalTextStyle.current
    val density = LocalDensity.current
    val px = with(density) { room.toPx() }
    return remember(text, px, weight, density, style) {
        sizes.firstOrNull { measure.measure(text, style.merge(androidx.compose.ui.text.TextStyle(fontSize = it.sp, fontWeight = weight)), maxLines = 1, softWrap = false).size.width <= px } ?: sizes.last()
    }
}

@Composable
private fun Tabs(category: MugiAether.Category, onSelect: (MugiAether.Category) -> Unit) {
    val measure = rememberTextMeasurer()
    val style = LocalTextStyle.current
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().height(44.dp)) {
        val wide = maxWidth >= 560.dp
        val room = with(density) { maxWidth.toPx() }
        // big letters in the phone's settings: all four still fit
        val scale = remember(category, room, density, style) {
            val full = MugiAether.Category.entries.sumOf { c ->
                val on = c == category
                measure.measure(c.label, style.merge(androidx.compose.ui.text.TextStyle(fontSize = if (on) 21.sp else 16.sp, fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold)), maxLines = 1, softWrap = false).size.width
            } + with(density) { (12 * 4).dp.toPx() }
            (room / full).coerceIn(0.6f, 1f)
        }
        Row(Modifier.fillMaxSize(), horizontalArrangement = if (wide) Arrangement.spacedBy(18.dp) else Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            MugiAether.Category.entries.forEach { c ->
                val on = c == category
                Box(
                    Modifier.fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Tab, onClickLabel = c.label) { onSelect(c) }
                        .semantics { selected = on }.padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        c.label, color = if (on) Color.White else Color(0xFFD3CCDF), fontSize = (if (on) 21f else 16f).times(scale).sp,
                        fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold, maxLines = 1, softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun Pills(category: MugiAether.Category, source: String?, onHome: () -> Unit, onPick: (MugiSourceKind, String) -> Unit, onAll: (MugiSourceKind) -> Unit) {
    val addon by MugiStremioHome.picked.collectAsStateWithLifecycle()
    val lists = MugiSourceKind.entries.associateWith { sourcesOf(it, category) }
    val shown = lists.filterValues { it.isNotEmpty() }
    val open = MugiSourcePills.open.value?.takeIf { it in shown }
    // what the page shows now
    val now: MugiPillSource? = when {
        source != null -> {
            val kind = if (FenrirSourceHome.isAniyomiSource(source)) MugiSourceKind.ANIYOMI else MugiSourceKind.CLOUDSTREAM
            lists[kind]?.firstOrNull { it.id == source } ?: FenrirSourceHome.sourceInfo(source).let { s -> MugiPillSource(source, s?.name ?: source.removePrefix("ay:"), s?.iconUrl, kind, null, null) }
        }
        addon != null -> lists[MugiSourceKind.STREMIO]?.firstOrNull { it.id == addon }
        else -> null
    }
    Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically) {
        // the house always stays
        Box(
            Modifier.width(38.dp).fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "Home") { MugiSourcePills.open.value = null; onHome() }
                .semantics { contentDescription = "Home, everything together"; selected = now == null },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(if (now == null) Color(0x52FFFFFF) else MugiGlassCards.pill).border(1.dp, if (now == null) Color(0x8CFFFFFF) else MugiGlassCards.pillEdge, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Home, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp)) }
        }
        val still = MugiMotion.reduceMotion()
        AnimatedContent(
            targetState = open, modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart, label = "pills",
            transitionSpec = {
                if (still) EnterTransition.None togetherWith ExitTransition.None
                else (fadeIn(tween(200)) + slideInHorizontally(tween(240)) { -it / 10 } togetherWith fadeOut(tween(90))) using SizeTransform(clip = false)
            },
        ) { kind ->
            val list = kind?.let { shown[it] }
            if (kind != null && list != null) OpenPill(kind, list, now?.id, { MugiSourcePills.open.value = null }, { onPick(kind, it) }, { onAll(kind) })
            else ClosedPills(shown.keys.toList(), now)
        }
    }
}

@Composable
private fun ClosedPills(kinds: List<MugiSourceKind>, now: MugiPillSource?) {
    val all = (kinds + listOfNotNull(now?.kind)).distinct().sortedBy { it.ordinal }
    if (all.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "Add sources") { FenrirSourcesHub.openAdd() }, contentAlignment = Alignment.Center) { PillShape(false) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text("Add sources", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            } }
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gap = 6.dp
        // 15 for the icon, 5 beside it and 10 on each side of every pill
        val each = all.map { if (now?.kind == it) now.name else it.label }
        val size = fitting(each.joinToString(""), maxWidth - (40.dp + 2.dp) * all.size - gap * (all.size - 1), FontWeight.Bold, listOf(13f, 12.5f, 12f, 11.5f, 11f, 10.5f))
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
            all.forEachIndexed { i, kind ->
                val mine = now?.takeIf { it.kind == kind }
                Box(
                    // a long source name gives way, the other pills stay whole
                    (if (mine != null) Modifier.weight(1f, fill = false) else Modifier).fillMaxHeight()
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "Show ${kind.label} sources") { MugiSourcePills.open.value = kind }
                        .semantics(mergeDescendants = true) { contentDescription = if (mine != null) "${kind.label}, ${mine.name} is on" else kind.label; selected = mine != null },
                    contentAlignment = Alignment.Center,
                ) {
                    PillShape(mine != null) {
                        if (mine != null) SourceArt(mine, 18.dp) else KindArt(kind, 16.dp)
                        Spacer(Modifier.width(5.dp))
                        Text(each[i], color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun PillShape(on: Boolean, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.height(32.dp).clip(shape).background(if (on) Color(0x52FFFFFF) else MugiGlassCards.pill).border(1.dp, if (on) Color(0x8CFFFFFF) else MugiGlassCards.pillEdge, shape).padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
private fun OpenPill(kind: MugiSourceKind, list: List<MugiPillSource>, on: String?, onClose: () -> Unit, onPick: (String) -> Unit, onAll: () -> Unit) {
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(17.dp)
        Box(Modifier.fillMaxWidth().height(34.dp).clip(shape).background(Color(0x24FFFFFF)).border(1.dp, Color(0x8CFFFFFF), shape))
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(40.dp).fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "Close ${kind.label}", onClick = onClose)
                    .semantics { contentDescription = "${kind.label}, open" },
                contentAlignment = Alignment.CenterStart,
            ) { Box(Modifier.size(width = 36.dp, height = 34.dp).clip(shape).background(Color.White), contentAlignment = Alignment.Center) { KindArt(kind, 20.dp) } }
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                // null is the "+" at the very end: the full list
                val cells: List<MugiPillSource?> = list + null
                val atOnce = MugiSourcePills.atOnce(maxWidth.value)
                val sets = remember(list, atOnce) { cells.chunked(atOnce) }
                val latest by rememberUpdatedState(sets)
                // opens on the set with the source you're on
                val pager = rememberPagerState(initialPage = sets.indexOfFirst { s -> s.any { it != null && it.id == on } }.coerceAtLeast(0), pageCount = { latest.size })
                LaunchedEffect(sets.size) { if (pager.currentPage >= sets.size) pager.scrollToPage(sets.lastIndex) }
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxHeight(), key = { latest.getOrNull(it)?.firstOrNull()?.id ?: "set-$it" }) { page ->
                        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                            val set = latest.getOrNull(page).orEmpty()
                            set.forEach { s -> if (s == null) AllCell(onAll, Modifier.weight(1f)) else SourceCell(s, s.id == on, Modifier.weight(1f)) { onPick(s.id) } }
                            repeat(atOnce - set.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (sets.size > 1) {
                        val last = pager.currentPage >= sets.lastIndex
                        Box(
                            Modifier.width(30.dp).fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = if (last) "Back to the first sources" else "Next sources") {
                                scope.launch { pager.animateScrollToPage(if (last) 0 else pager.currentPage + 1) }
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (last) Icons.AutoMirrored.Rounded.KeyboardArrowLeft else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = if (last) "Back to the first sources" else "Next sources", tint = Color.White, modifier = Modifier.size(22.dp),
                            )
                        }
                    } else Spacer(Modifier.width(8.dp))
                }
            }
        }
    }
}

@Composable
private fun SourceCell(s: MugiPillSource, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    BoxWithConstraints(
        modifier.fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "Show ${s.name}", onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = s.name + (s.troubleText?.let { ", $it" } ?: ""); selected = on },
        contentAlignment = Alignment.Center,
    ) {
        val size = fitting(s.name, maxWidth - 32.dp, FontWeight.SemiBold, listOf(13f, 12.5f, 12f, 11.5f, 11f))
        Row(
            Modifier.height(28.dp).clip(RoundedCornerShape(14.dp)).background(if (on) Color(0x52FFFFFF) else Color.Transparent).padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            SourceArt(s, 20.dp)
            Spacer(Modifier.width(5.dp))
            Text(s.name, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AllCell(onClick: () -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxHeight().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "All sources", onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(4.dp))
        Text("All", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** The app's own icon. */
@Composable
private fun KindArt(kind: MugiSourceKind, size: Dp) {
    Image(painterResource(kind.icon), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)))
}

/** A source's icon, with a dot when its site is down or slow. CloudStream's are rounded squares, Aniyomi's circles. */
@Composable
private fun SourceArt(s: MugiPillSource, size: Dp) {
    Box(Modifier.size(size)) {
        Box(Modifier.fillMaxSize().clip(if (s.kind == MugiSourceKind.ANIYOMI) CircleShape else RoundedCornerShape(size * 0.3f)).background(Color(0xFF5A3F8C)), contentAlignment = Alignment.Center) {
            MugiSourceLogo(s.icon, s.name.take(1).uppercase(), (size.value * 0.55f).sp, Color.White, FontWeight.ExtraBold)
        }
        if (s.trouble != null) Box(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp).size(8.dp).clip(CircleShape).background(Color(0xFF3A2B52)).padding(1.dp).clip(CircleShape).background(s.trouble))
    }
}
