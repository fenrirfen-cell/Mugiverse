package com.nuvio.app.features.anidrama

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.nuvio.app.features.library.toLibraryItem
import com.nuvio.app.features.addons.enabledAddons
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nuvio.app.core.ui.nuvioSafeBottomPadding
import com.nuvio.app.mugi.aniDramaPremiumBackground
import com.nuvio.app.mugi.mugi
import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.HomeRepository
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.RepeatRows
import com.nuvio.app.features.home.RowRepeats
import com.nuvio.app.features.home.hiddenRows
import com.nuvio.app.features.home.rowTitle
import com.nuvio.app.features.home.components.HomeCatalogRowSection

/**
 * The Ani-drama tab: Otaku-style anime browsing (AniList) and K-/C-/J-drama browsing (TMDB),
 * plus the anime and drama rows from your add-ons that used to sit on Home.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AniDramaScreen(
    modifier: Modifier = Modifier,
    onPosterClick: ((MetaPreview) -> Unit)? = null,
    onPosterLongClick: ((MetaPreview) -> Unit)? = null,
    onCatalogClick: ((HomeCatalogSection) -> Unit)? = null,
    onContinueWatchingClick: ((com.nuvio.app.features.watchprogress.ContinueWatchingItem) -> Unit)? = null,
) {
    androidx.compose.runtime.CompositionLocalProvider(LocalAniContinueClick provides onContinueWatchingClick) {
        AniDramaScreenBody(modifier, onPosterClick, onPosterLongClick, onCatalogClick)
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AniDramaScreenBody(
    modifier: Modifier,
    onPosterClick: ((MetaPreview) -> Unit)?,
    onPosterLongClick: ((MetaPreview) -> Unit)?,
    onCatalogClick: ((HomeCatalogSection) -> Unit)?,
) {
    // MugiVerse: violet for every chosen control, purple-navy page.
    val mugi = com.nuvio.app.mugi.mugiOn()
    // MugiVerse picks the category from the header ("Anime ▾"), so it lives outside this screen.
    val mugiRegion by com.nuvio.app.mugi.MugiAniState.region.collectAsStateWithLifecycle()
    var localRegion by rememberSaveable { mutableIntStateOf(0) }
    val regionIndex = (if (mugi) mugiRegion else localRegion).coerceIn(0, AniDramaRegion.entries.lastIndex)
    val aetherRail = mugi && com.nuvio.app.mugi.MugiAether.on
    var animeChipIndex by rememberSaveable { mutableIntStateOf(if (aetherRail) com.nuvio.app.mugi.MugiAether.AniRail.animeChip.value else 0) }
    var dramaChipIndex by rememberSaveable { mutableIntStateOf(if (aetherRail) com.nuvio.app.mugi.MugiAether.AniRail.dramaChip.value else 0) }
    var audioIndex by rememberSaveable { mutableIntStateOf(if (aetherRail) com.nuvio.app.mugi.MugiAether.AniRail.audio.value else AnimeAudioFilter.Both.ordinal) }
    // Aether: the Cinema bar's Calendar button opens this category's calendar
    val regionNow by androidx.compose.runtime.rememberUpdatedState(regionIndex)
    LaunchedEffect(Unit) {
        var seen = com.nuvio.app.mugi.MugiAether.calendarRequest.value
        com.nuvio.app.mugi.MugiAether.calendarRequest.collect { n ->
            if (n != seen) {
                seen = n
                if (regionNow == 0) animeChipIndex = AnimeChip.Calendar.ordinal else dramaChipIndex = DramaChip.Calendar.ordinal
            }
        }
    }
    var airingExpanded by rememberSaveable { mutableStateOf(false) }
    // Aether (handoff p.5): the Cinema header rail (Airing | region / audio | sliders) drives these lists
    if (aetherRail) {
        val rail = com.nuvio.app.mugi.MugiAether.AniRail
        LaunchedEffect(Unit) {
            launch { rail.animeChip.collect { if (it != animeChipIndex) { animeChipIndex = it; airingExpanded = false } } }
            launch { rail.dramaChip.collect { if (it != dramaChipIndex) { dramaChipIndex = it; airingExpanded = false } } }
            launch { rail.audio.collect { audioIndex = it } }
        }
        // local changes (e.g. the Calendar request) flow back to the rail
        LaunchedEffect(animeChipIndex) { rail.animeChip.value = animeChipIndex }
        LaunchedEffect(dramaChipIndex) { rail.dramaChip.value = dramaChipIndex }
        LaunchedEffect(audioIndex) { rail.audio.value = audioIndex }
    }

    val region = AniDramaRegion.entries[regionIndex]
    // Owner (Dec 14 17:56 ET): Modern opens full lists from the overview's shelf headings (every list is in the header's Airing menu);
    // Back returns to the overview (the p.5 top bar stays as it is)
    val openList: ((Int) -> Unit)? = if (!aetherRail) null else ({ index: Int ->
        airingExpanded = false
        if (region == AniDramaRegion.Anime) animeChipIndex = index else dramaChipIndex = index
    })
    val inList = aetherRail && (if (region == AniDramaRegion.Anime) animeChipIndex !in setOf(AnimeChip.Airing.ordinal, AnimeChip.Calendar.ordinal) else dramaChipIndex !in setOf(DramaChip.AiringNow.ordinal, DramaChip.Calendar.ordinal))
    com.nuvio.app.core.ui.PlatformBackHandler(enabled = inList) {
        if (region == AniDramaRegion.Anime) animeChipIndex = AnimeChip.Airing.ordinal else dramaChipIndex = DramaChip.AiringNow.ordinal
    }
    val animeChip = AnimeChip.entries[animeChipIndex]
    val dramaChip = DramaChip.entries[dramaChipIndex]
    val audio = AnimeAudioFilter.entries[audioIndex]

    val openItem: (AniDramaItem) -> Unit = { item -> onPosterClick?.invoke(item.toMetaPreview()) }
    val longPressItem: (AniDramaItem) -> Unit = { item -> onPosterLongClick?.invoke(item.toMetaPreview()) }

    // a new category (from either picker) closes the expanded Airing list, as before
    var shownRegion by rememberSaveable { mutableIntStateOf(regionIndex) }
    LaunchedEffect(regionIndex) {
        if (shownRegion != regionIndex) {
            shownRegion = regionIndex
            airingExpanded = false
        }
    }
    val baseScheme = MaterialTheme.colorScheme
    MaterialTheme(
        colorScheme = if (mugi) baseScheme.mugi(com.nuvio.app.mugi.MugiMode.ANI_DRAMA) else baseScheme,
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
    ) {
    val mugiArt = if (mugi) com.nuvio.app.mugi.rememberMugiArt() else null
    Column(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (mugi) {
                    Modifier // the chart is drawn once behind the whole screen
                } else {
                    Modifier.background(MaterialTheme.colorScheme.background)
                },
            ),
    ) {
        // Room for the Watch / Ani-drama / Read switch drawn above this screen.
        if (com.nuvio.app.readmode.ReadModeBridge.isAvailable) {
            Spacer(Modifier.height(com.nuvio.app.readmode.modeBarContentRoom()))
        } else {
            Spacer(Modifier.height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp))
            Text(
                text = AniDramaBridge.TAB_LABEL,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        val pickRegion: (Int) -> Unit = { index ->
            if (index != regionIndex) {
                if (AniDramaRegion.entries[index].isDrama) com.nuvio.app.mugi.MugiAniState.lastDrama = index
                if (mugi) com.nuvio.app.mugi.MugiAniState.region.value = index else localRegion = index
            }
        }
        if (mugiArt == null) AniDramaSegmented(
            options = AniDramaRegion.entries.map { it.label },
            selectedIndex = regionIndex,
            onSelect = pickRegion,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        )
        // (none in Modern: the page fades out right under the bar; a gap here cut the posters off in a hard line)
        if (!com.nuvio.app.mugi.mugiModern()) Spacer(Modifier.height(if (mugiArt != null) 6.dp else 10.dp))
        // MugiVerse: the filters scroll with the page (first thing in the list, not pinned over it)
        // Aether: the filters moved into the Cinema header rail (handoff p.5), so nothing in the page
        val mugiFilters: (@Composable () -> Unit)? = if (mugiArt != null && com.nuvio.app.mugi.MugiAether.on) null else if (false) { {
            // Aether: compact dropdowns (every discovery option, region / audio) instead of chip rows
            val dramaRegions = AniDramaRegion.entries.filter { it.isDrama }
            com.nuvio.app.mugi.MugiAether.DiscoveryRow(
                listOfNotNull(
                    com.nuvio.app.mugi.MugiAether.Choice(
                        Icons.Outlined.Explore,
                        if (region == AniDramaRegion.Anime) AnimeChip.entries.map { it.label } else DramaChip.entries.map { it.label },
                        if (region == AniDramaRegion.Anime) animeChipIndex else dramaChipIndex,
                    ) { index ->
                        airingExpanded = false
                        if (region == AniDramaRegion.Anime) animeChipIndex = index else dramaChipIndex = index
                    },
                    if (region.isDrama) com.nuvio.app.mugi.MugiAether.Choice(
                        Icons.Outlined.Public,
                        dramaRegions.map { it.label },
                        dramaRegions.indexOf(region).coerceAtLeast(0),
                    ) { i -> pickRegion(dramaRegions[i].ordinal) } else com.nuvio.app.mugi.MugiAether.Choice(
                        Icons.Outlined.Translate,
                        AnimeAudioFilter.entries.map { it.label },
                        audioIndex,
                    ) { audioIndex = it },
                ),
            )
        } } else if (mugiArt != null) { { com.nuvio.app.mugi.MugiAniFilterRow(
            labels = if (region == AniDramaRegion.Anime) AnimeChip.entries.map { it.label } else DramaChip.entries.map { it.label },
            selected = if (region == AniDramaRegion.Anime) animeChipIndex else dramaChipIndex,
            onSelect = { index ->
                airingExpanded = false
                if (region == AniDramaRegion.Anime) animeChipIndex = index else dramaChipIndex = index
            },
            audioLabels = if (region == AniDramaRegion.Anime) AnimeAudioFilter.entries.map { it.label } else null,
            audioSelected = audioIndex,
            onAudioSelect = { audioIndex = it },
            // Asian Drama: K-Drama · C-Drama · J-Drama first in the row
            regionLabels = if (region.isDrama) AniDramaRegion.entries.filter { it.isDrama }.map { it.label } else null,
            regionSelected = AniDramaRegion.entries.filter { it.isDrama }.indexOf(region).coerceAtLeast(0),
            onRegionSelect = { i -> pickRegion(AniDramaRegion.entries.filter { it.isDrama }[i].ordinal) },
        ) } } else null
        if (mugiArt == null) ChipRows(
            labels = if (region == AniDramaRegion.Anime) AnimeChip.entries.map { it.label } else DramaChip.entries.map { it.label },
            selectedIndex = if (region == AniDramaRegion.Anime) animeChipIndex else dramaChipIndex,
            onSelect = { index ->
                airingExpanded = false
                if (region == AniDramaRegion.Anime) animeChipIndex = index else dramaChipIndex = index
            },
        )
        if (region == AniDramaRegion.Anime && mugiArt == null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                AniDramaSegmented(
                    options = AnimeAudioFilter.entries.map { it.label },
                    selectedIndex = audioIndex,
                    onSelect = { audioIndex = it },
                    compact = true,
                )
            }
        }
        if (!com.nuvio.app.mugi.mugiModern()) Spacer(Modifier.height(6.dp))

        // Fenrir: pull down to reload (and it reloads by itself after a while away).
        val refreshGen by AniDramaRefresh.generation.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) { AniDramaRefresh.refreshIfStale() }
        var refreshing by remember { mutableStateOf(false) }
        val refreshScope = rememberCoroutineScope()
        val pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                if (!refreshing) {
                    refreshing = true
                    AniDramaRefresh.refresh()
                    // the add-on anime / drama rows come from Home's catalogs
                    HomeRepository.refresh(
                        com.nuvio.app.features.addons.AddonRepository.uiState.value.addons.enabledAddons(),
                        force = true,
                    )
                    refreshScope.launch {
                        kotlinx.coroutines.delay(1_200)
                        refreshing = false
                    }
                }
            },
            state = pullState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            indicator = {
                androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                    state = pullState,
                    isRefreshing = refreshing,
                    containerColor = androidx.compose.ui.graphics.Color(0xFF2A1E44),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            },
        ) {
        androidx.compose.runtime.key(refreshGen) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAniTopHeader provides mugiFilters) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (region == AniDramaRegion.Anime) {
                AnimeContent(
                    openList = openList,
                    chip = animeChip,
                    audio = audio,
                    airingExpanded = airingExpanded,
                    onExpandAiring = { airingExpanded = it },
                    onItemClick = openItem,
                    onItemLongClick = longPressItem,
                    onPosterClick = onPosterClick,
                    onPosterLongClick = onPosterLongClick,
                    onCatalogClick = onCatalogClick,
                )
            } else {
                DramaContent(
                    openList = openList,
                    region = region,
                    chip = dramaChip,
                    airingExpanded = airingExpanded,
                    onExpandAiring = { airingExpanded = it },
                    onItemClick = openItem,
                    onItemLongClick = longPressItem,
                    onPosterClick = onPosterClick,
                    onPosterLongClick = onPosterLongClick,
                    onCatalogClick = onCatalogClick,
                )
            }
        }
        }
        }
        }
    }
    }
}

/** MugiVerse: the filter rows, drawn as the first item of whichever list is showing (so they scroll with it). */
internal val LocalAniTopHeader = androidx.compose.runtime.staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/** The filters above a screen that isn't a list (loading, error). */
@Composable
private fun AniTopHeaderStatic() {
    LocalAniTopHeader.current?.let { Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp)) { it() } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRows(labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        labels.forEachIndexed { index, label ->
            AniDramaChip(label = label, selected = index == selectedIndex, onClick = { onSelect(index) })
        }
    }
}

// ---------------------------------------------------------------- Anime

@Composable
private fun AnimeContent(
    openList: ((Int) -> Unit)?,
    chip: AnimeChip,
    audio: AnimeAudioFilter,
    airingExpanded: Boolean,
    onExpandAiring: (Boolean) -> Unit,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
    onPosterClick: ((MetaPreview) -> Unit)?,
    onPosterLongClick: ((MetaPreview) -> Unit)?,
    onCatalogClick: ((HomeCatalogSection) -> Unit)?,
) {
    var seeRow by rememberSaveable { mutableStateOf<AnimeMore?>(null) }
    com.nuvio.app.core.ui.PlatformBackHandler(enabled = chip == AnimeChip.Airing && seeRow != null) { seeRow = null }
    when (chip) {
        AnimeChip.Airing -> if (seeRow != null) {
            val row = seeRow ?: AnimeMore.Season
            AnimeGrid(query = remember(row) { row.query() }, audio = audio, title = row.title, onBack = { seeRow = null }, onItemClick = onItemClick, onItemLongClick = onItemLongClick)
        } else if (airingExpanded) {
            AnimeGrid(
                query = AniListClient.MediaQuery(sort = "LATEST_EPISODE", status = "RELEASING"),
                audio = audio,
                grouping = AniDramaGrouping.Week,
                loader = { page -> if (page == 1) AnimeRepository.airingLatest() else AniDramaPage(emptyList(), false) },
                title = "Airing now · latest episode first",
                onBack = { onExpandAiring(false) },
                onItemClick = onItemClick,
                onItemLongClick = onItemLongClick,
            )
        } else {
            AnimeOverview(
                openList = openList,
                audio = audio,
                onSeeAllAiring = { onExpandAiring(true) },
                onSeeRow = { seeRow = it },
                onItemClick = onItemClick,
                onItemLongClick = onItemLongClick,
                onPosterClick = onPosterClick,
                onPosterLongClick = onPosterLongClick,
                onCatalogClick = onCatalogClick,
            )
        }
        AnimeChip.Trending -> AnimeGrid(AniListClient.MediaQuery(sort = "TRENDING_DESC"), audio, onItemClick = onItemClick, onItemLongClick = onItemLongClick)
        AnimeChip.Popular -> AnimeGrid(AniListClient.MediaQuery(sort = "POPULARITY_DESC", ranked = true), audio, onItemClick = onItemClick, onItemLongClick = onItemLongClick)
        AnimeChip.Top100 -> AnimeGrid(AniListClient.MediaQuery(sort = "SCORE_DESC", ranked = true), audio, maxItems = 100, onItemClick = onItemClick, onItemLongClick = onItemLongClick)
        AnimeChip.Upcoming -> AnimeGrid(
            AniListClient.MediaQuery(sort = "START_DATE", status = "NOT_YET_RELEASED", startGreater = AnimeRepository.fuzzyToday()),
            audio,
            grouping = AniDramaGrouping.MonthSoonest,
            onItemClick = onItemClick, onItemLongClick = onItemLongClick)
        AnimeChip.Seasons -> AnimeSeasons(audio, onItemClick, onItemLongClick)
        AnimeChip.Genres -> AnimeGenres(audio, onItemClick, onItemLongClick)
        AnimeChip.Calendar -> AniDramaCalendarView(
            key = "anime-calendar",
            loader = { start, days -> AnimeRepository.schedule(start, days) },
            filter = { AnimeRepository.applyAudioFilter(listOf(it.item), audio).isNotEmpty() },
            showDubBadge = true,
            onItemClick = onItemClick,
            onItemLongClick = onItemLongClick,
        )
    }
}

@Composable
private fun AnimeOverview(
    openList: ((Int) -> Unit)?,
    audio: AnimeAudioFilter,
    onSeeAllAiring: () -> Unit,
    onSeeRow: (AnimeMore) -> Unit,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
    onPosterClick: ((MetaPreview) -> Unit)?,
    onPosterLongClick: ((MetaPreview) -> Unit)?,
    onCatalogClick: ((HomeCatalogSection) -> Unit)?,
) {
    val airing = rememberAniDramaPagedList(key = "anime-overview-airing") { page ->
        AnimeRepository.page(AniListClient.MediaQuery(sort = "POPULARITY_DESC", status = "RELEASING"), page)
    }
    val (schedule, _) = rememberAniDramaLoad("anime-overview-schedule") { AnimeRepository.schedule(AniDramaTime.todayIso(), 1) }
    // owner Dec 20: the Anime section felt small (two rows): more AniList shelves, one small request each
    val upcoming = rememberAniDramaPagedList(key = "anime-overview-upcoming") { page ->
        AnimeRepository.page(AniListClient.MediaQuery(sort = "POPULARITY_DESC", status = "NOT_YET_RELEASED"), page)
    }
    val topRated = rememberAniDramaPagedList(key = "anime-overview-top") { page ->
        AnimeRepository.page(AniListClient.MediaQuery(sort = "SCORE_DESC"), page)
    }
    val allTime = rememberAniDramaPagedList(key = "anime-overview-popular") { page ->
        AnimeRepository.page(AniListClient.MediaQuery(sort = "POPULARITY_DESC"), page)
    }
    val todayIndex = remember { AniDramaTime.weekdayOfIso(AniDramaTime.todayIso()) ?: 0 }
    val todayItems = remember(schedule.value, audio) {
        schedule.value.orEmpty()
            .filter { it.weekday == todayIndex }
            .sortedBy { it.sortKey }
            .map { entry -> entry.item.copy(caption = entry.episodeLabel.substringBefore(" ·")) }
            .let { AnimeRepository.applyAudioFilter(it, audio) }
            .distinctBy { it.key }
    }

    val (trending, _) = rememberAniDramaLoad("anime-spotlight") {
        if (com.nuvio.app.mugi.MugiStyle.enabled.value) {
            AnimeRepository.page(AniListClient.MediaQuery(sort = "TRENDING_DESC", status = "RELEASING"), 1)
        } else {
            null
        }
    }
    val because = rememberBecause(AniDramaRegion.Anime)
    OverviewColumn(
        region = AniDramaRegion.Anime,
        onPosterClick = onPosterClick,
        onPosterLongClick = onPosterLongClick,
        onCatalogClick = onCatalogClick,
        spotlight = {
            AniSpotlight(AnimeRepository.applyAudioFilter(trending.value?.items.orEmpty(), audio), "Trending", onItemClick)
        },
        because = because?.let { { BecauseYouWatched(it, onItemClick, onItemLongClick, showDubBadge = true) { items -> AnimeRepository.applyAudioFilter(items, audio) } } },
        own = listOf("Airing now" to airing.items, "Airing today" to todayItems, "Coming soon" to upcoming.items, "Top rated" to topRated.items, "Most popular of all time" to allTime.items)
            .map { (title, items) -> title to AnimeRepository.applyAudioFilter(items.toList(), audio) },
        ownReady = listOf(airing, upcoming, topRated, allTime).all { it.items.isNotEmpty() || it.failed } && (schedule.value != null || schedule.failed),
    ) {
        item(key = "airing") {
            AniDramaShelf(
                title = "Airing now",
                hideWhenEmpty = false,
                items = AnimeRepository.applyAudioFilter(airing.items, audio),
                loading = airing.loading,
                showDubBadge = true,
                onSeeAll = onSeeAllAiring,
                onItemClick = onItemClick,
                onItemLongClick = onItemLongClick,
            )
        }
        item(key = "today") {
            AniDramaShelf(
                title = "Airing today",
                items = todayItems,
                loading = schedule.loading,
                showDubBadge = true,
                onSeeAll = openList?.let { { it(AnimeChip.Calendar.ordinal) } },
                onItemClick = onItemClick,
                onItemLongClick = onItemLongClick,
            )
        }
        item(key = "more-season") {
            MoreShelf(
                "anime-more-Season", AnimeMore.Season.title, onItemClick, onItemLongClick, showDubBadge = true, onSeeAll = { onSeeRow(AnimeMore.Season) },
                show = { AnimeRepository.applyAudioFilter(it, audio) },
            ) { AnimeRepository.more(AnimeMore.Season) }
        }
        item(key = "upcoming") {
            AniDramaShelf(
                title = "Coming soon", items = AnimeRepository.applyAudioFilter(upcoming.items, audio), loading = upcoming.loading,
                showDubBadge = true, onSeeAll = null, onItemClick = onItemClick, onItemLongClick = onItemLongClick,
            )
        }
        item(key = "more-starter") {
            MoreShelf(
                "anime-more-Starter", AnimeMore.Starter.title, onItemClick, onItemLongClick, showDubBadge = true,
                show = { AnimeRepository.applyAudioFilter(it, audio) },
            ) { AnimeRepository.more(AnimeMore.Starter) }
        }
        item(key = "more-weekend") {
            MoreShelf(
                "anime-more-Weekend", AnimeMore.Weekend.title, onItemClick, onItemLongClick, showDubBadge = true,
                show = { AnimeRepository.applyAudioFilter(it, audio) },
            ) { AnimeRepository.more(AnimeMore.Weekend) }
        }
        item(key = "more-movies") {
            MoreShelf(
                "anime-more-Movies", AnimeMore.Movies.title, onItemClick, onItemLongClick, showDubBadge = true, onSeeAll = { onSeeRow(AnimeMore.Movies) },
                show = { AnimeRepository.applyAudioFilter(it, audio) },
            ) { AnimeRepository.more(AnimeMore.Movies) }
        }
        item(key = "top") {
            AniDramaShelf(
                title = "Top rated", items = AnimeRepository.applyAudioFilter(topRated.items, audio), loading = topRated.loading,
                showDubBadge = true, onSeeAll = null, onItemClick = onItemClick, onItemLongClick = onItemLongClick,
            )
        }
        item(key = "popular") {
            AniDramaShelf(
                title = "Most popular of all time", items = AnimeRepository.applyAudioFilter(allTime.items, audio), loading = allTime.loading,
                showDubBadge = true, onSeeAll = null, onItemClick = onItemClick, onItemLongClick = onItemLongClick,
            )
        }
    }
}

@Composable
private fun AnimeGrid(
    query: AniListClient.MediaQuery,
    audio: AnimeAudioFilter,
    maxItems: Int = 600,
    grouping: AniDramaGrouping = AniDramaGrouping.None,
    loader: (suspend (Int) -> AniDramaPage?)? = null,
    title: String? = null,
    onBack: (() -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
) {
    val list = rememberAniDramaPagedList(key = query, maxItems = maxItems) { page ->
        loader?.invoke(page) ?: AnimeRepository.page(query, page)
    }
    val visible = AnimeRepository.applyAudioFilter(list.items, audio)
    AniDramaGrid(
        items = visible,
        list = list,
        stateKey = query,
        grouping = grouping,
        showDubBadge = true,
        title = title,
        onBack = onBack,
        header = header,
        onItemClick = onItemClick,
        onItemLongClick = onItemLongClick,
    )
}

@Composable
private fun AnimeSeasons(
    audio: AnimeAudioFilter,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
) {
    val current = remember { AniDramaTime.currentAnimeSeason() }
    var seasonIndex by rememberSaveable { mutableIntStateOf(current.first.ordinal) }
    var year by rememberSaveable { mutableIntStateOf(current.second) }
    val season = AnimeSeason.entries[seasonIndex]
    AnimeGrid(
        query = AniListClient.MediaQuery(sort = "POPULARITY_DESC", season = season, seasonYear = year),
        audio = audio,
        header = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepButton(left = true) { year-- }
                    Text(
                        text = "${season.label} $year",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    StepButton(left = false) { if (year < current.second + 1) year++ }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AnimeSeason.entries.forEach { option ->
                        AniDramaChip(option.label, option == season, onClick = { seasonIndex = option.ordinal })
                    }
                }
            }
        },
        onItemClick = onItemClick,
        onItemLongClick = onItemLongClick,
    )
}

@Composable
private fun AnimeGenres(
    audio: AnimeAudioFilter,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
) {
    var genre by rememberSaveable { mutableStateOf(AniListClient.genres.first()) }
    var newest by rememberSaveable { mutableStateOf(true) }
    AnimeGrid(
        query = if (newest) {
            AniListClient.MediaQuery(sort = "START_DATE_DESC", genre = genre, startLesser = AnimeRepository.fuzzyToday(1))
        } else {
            AniListClient.MediaQuery(sort = "POPULARITY_DESC", genre = genre)
        },
        audio = audio,
        grouping = if (newest) AniDramaGrouping.MonthNewest else AniDramaGrouping.None,
        header = {
            BrowseHeader(
                labels = AniListClient.genres,
                selected = genre,
                onSelect = { genre = it },
                newest = newest,
                onNewestChange = { newest = it },
            )
        },
        onItemClick = onItemClick,
        onItemLongClick = onItemLongClick,
    )
}

// ---------------------------------------------------------------- Dramas

@Composable
private fun DramaContent(
    openList: ((Int) -> Unit)?,
    region: AniDramaRegion,
    chip: DramaChip,
    airingExpanded: Boolean,
    onExpandAiring: (Boolean) -> Unit,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
    onPosterClick: ((MetaPreview) -> Unit)?,
    onPosterLongClick: ((MetaPreview) -> Unit)?,
    onCatalogClick: ((HomeCatalogSection) -> Unit)?,
) {
    var seeRow by rememberSaveable(region) { mutableStateOf<DramaMore?>(null) }
    com.nuvio.app.core.ui.PlatformBackHandler(enabled = chip == DramaChip.AiringNow && seeRow != null) { seeRow = null }
    when (chip) {
        DramaChip.AiringNow -> if (seeRow != null) {
            val row = seeRow ?: DramaMore.TopRated
            val (filter, _) = rememberAniDramaLoad("drama-see-$row") { DramaRepository.moreFilter(row) }
            val list = filter.value
            if (list != null) DramaGrid(region = region, filter = list, title = row.title(region), onBack = { seeRow = null }, onItemClick = onItemClick, onItemLongClick = onItemLongClick)
            else Column { AniTopHeaderStatic(); AniDramaLoading(Modifier.fillMaxWidth().height(200.dp)) }
        } else if (airingExpanded) {
            DramaGrid(
                region = region,
                filter = DramaRepository.Filter(DramaChip.AiringNow),
                grouping = AniDramaGrouping.Week,
                title = "Airing now · latest episode first",
                onBack = { onExpandAiring(false) },
                onItemClick = onItemClick,
                onItemLongClick = onItemLongClick,
            )
        } else {
            DramaOverview(region, { onExpandAiring(true) }, onItemClick, onItemLongClick, onPosterClick, onPosterLongClick, onCatalogClick, openList) { seeRow = it }
        }
        DramaChip.New, DramaChip.Upcoming, DramaChip.Popular, DramaChip.TopRated -> DramaGrid(
            region = region,
            filter = DramaRepository.Filter(chip),
            grouping = when (chip) {
                DramaChip.New -> AniDramaGrouping.MonthNewest
                DramaChip.Upcoming -> AniDramaGrouping.MonthSoonest
                else -> AniDramaGrouping.None
            },
            onItemClick = onItemClick,
            onItemLongClick = onItemLongClick,
        )
        DramaChip.Genres -> DramaGenres(region, onItemClick, onItemLongClick)
        DramaChip.Networks -> DramaNetworks(region, onItemClick, onItemLongClick)
        DramaChip.Calendar -> AniDramaCalendarView(
            key = "drama-calendar-$region",
            loader = { start, days -> DramaRepository.schedule(region, start, days) },
            filter = { true },
            showDubBadge = false,
            onItemClick = onItemClick,
            onItemLongClick = onItemLongClick,
        )
    }
}

@Composable
private fun DramaOverview(
    region: AniDramaRegion,
    onSeeAllAiring: () -> Unit,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
    onPosterClick: ((MetaPreview) -> Unit)?,
    onPosterLongClick: ((MetaPreview) -> Unit)?,
    onCatalogClick: ((HomeCatalogSection) -> Unit)?,
    openList: ((Int) -> Unit)? = null,
    onSeeRow: (DramaMore) -> Unit,
) {
    val newest = openList?.let { { it(DramaChip.New.ordinal) } }
    val todayIso = remember { AniDramaTime.todayIso() }
    val weekStart = remember { AniDramaTime.mondayOfThisWeek() }
    val monthStart = remember { todayIso.take(8) + "01" }
    val monthDays = remember {
        AniDramaTime.daysInMonth(todayIso.take(4).toIntOrNull() ?: 2026, todayIso.substring(5, 7).toIntOrNull() ?: 1)
    }
    // Dec 26 (dramas still slow): saved rows show at once and refresh behind; one slow show no longer holds a row back,
    // and season lists are left to the Calendar. The week and the month load side by side and share each show's details.
    val schedule = rememberAniDramaSteps("drama-overview-schedule-$region-$weekStart", { DramaRepository.cachedOverview(region, weekStart, 7) }) {
        DramaRepository.overview(region, weekStart, 7)
    }
    val month = rememberAniDramaSteps("drama-overview-month-$region-$monthStart", { DramaRepository.cachedOverview(region, monthStart, monthDays) }) {
        DramaRepository.overview(region, monthStart, monthDays)
    }
    val (comingSoon, _) = rememberAniDramaLoad("drama-overview-soon-$region") { DramaRepository.comingSoon(region) }
    val airing = rememberAniDramaPagedList(key = "drama-overview-airing-$region") { page ->
        DramaRepository.page(region, DramaRepository.Filter(DramaChip.AiringNow), page)
    }

    /** Latest released episode per show, newest first, with the real air date on the poster. */
    fun released(entries: List<AniDramaScheduleEntry>?): List<AniDramaItem> =
        entries.orEmpty()
            .filter { it.dateIso <= todayIso }
            .sortedWith(compareByDescending<AniDramaScheduleEntry> { it.dateIso }.thenBy { it.sortKey })
            .distinctBy { it.item.key }
            .map { entry ->
                entry.item.copy(caption = (if (entry.rerun) "Rerun · " else "") + "EP ${entry.episode} · ${AniDramaTime.shortDayLabel(entry.dateIso)}", groupDate = entry.dateIso)
            }

    // App-made release shelves (not provider catalogs): each show once, in the first shelf that fits
    // (today → earlier this week → earlier this month → recently premiered). Latest episode per show.
    // the week rows and the month rows each appear as soon as their own data is in
    val weekData = schedule.value
    val monthData = month.value
    val weekLoading = schedule.loading && weekData == null
    val monthLoading = month.loading && monthData == null
    val shelves = remember(weekData, monthData) {
        val latestWeek = released(weekData)
        val today = latestWeek.filter { it.groupDate == todayIso }
        val shown = today.mapTo(HashSet()) { it.key }
        val week = latestWeek.filter { it.key !in shown }.also { l -> l.forEach { shown += it.key } }
        val monthItems = released(monthData).filter { it.key !in shown }.also { l -> l.forEach { shown += it.key } }
        val premiered = monthData.orEmpty()
            .filter { it.isPremiere && it.dateIso <= todayIso }
            .sortedByDescending { it.dateIso }
            .distinctBy { it.item.key }
            .filter { it.item.key !in shown }
            .map { it.item.copy(caption = "Premiered ${AniDramaTime.shortDayLabel(it.dateIso)}") }
        listOf(today, week, monthItems, premiered)
    }
    val (releasedToday, releasedThisWeek, releasedThisMonth, premieredThisMonth) = shelves

    val (popular, _) = rememberAniDramaLoad("drama-spotlight-$region") {
        if (com.nuvio.app.mugi.MugiStyle.enabled.value) DramaRepository.page(region, DramaRepository.Filter(DramaChip.Popular), 1) else null
    }
    val because = rememberBecause(region)
    OverviewColumn(
        region = region,
        onPosterClick = onPosterClick,
        onPosterLongClick = onPosterLongClick,
        onCatalogClick = onCatalogClick,
        spotlight = { AniSpotlight(popular.value?.items.orEmpty(), "Popular", onItemClick) },
        because = because?.let { { BecauseYouWatched(it, onItemClick, onItemLongClick) } },
        own = listOf(
            "Released today" to releasedToday, "Earlier this week" to releasedThisWeek, "Earlier this month" to releasedThisMonth,
            "Recently premiered" to premieredThisMonth, "Coming soon" to comingSoon.value.orEmpty(), "Airing now" to airing.items.toList(),
        ),
        ownReady = !weekLoading && !monthLoading && (comingSoon.value != null || comingSoon.failed) && (airing.items.isNotEmpty() || airing.failed),
    ) {
        // empty shelves are hidden (a loading shelf still shows its placeholder)
        if (weekLoading || releasedToday.isNotEmpty()) item(key = "released-today") {
            AniDramaShelf(title = "Released today", items = releasedToday, onSeeAll = newest, loading = weekLoading, onItemClick = onItemClick, onItemLongClick = onItemLongClick)
        }
        if (weekLoading || releasedThisWeek.isNotEmpty()) item(key = "released-week") {
            AniDramaShelf(title = "Earlier this week", items = releasedThisWeek, onSeeAll = newest, loading = weekLoading, onItemClick = onItemClick, onItemLongClick = onItemLongClick)
        }
        if (monthLoading || releasedThisMonth.isNotEmpty()) item(key = "released-month") {
            AniDramaShelf(title = "Earlier this month", items = releasedThisMonth, onSeeAll = newest, loading = monthLoading, onItemClick = onItemClick, onItemLongClick = onItemLongClick)
        }
        if (monthLoading || premieredThisMonth.isNotEmpty()) item(key = "premiered-month") {
            AniDramaShelf(title = "Recently premiered", items = premieredThisMonth, onSeeAll = newest, loading = monthLoading, onItemClick = onItemClick, onItemLongClick = onItemLongClick)
        }
        item(key = "coming-soon") {
            AniDramaShelf(
                title = "Coming soon",
                items = comingSoon.value.orEmpty(),
                loading = comingSoon.loading,
                onSeeAll = openList?.let { { it(DramaChip.Upcoming.ordinal) } },
                onItemClick = onItemClick,
                onItemLongClick = onItemLongClick,
            )
        }
        item(key = "airing") {
            AniDramaShelf(
                title = "Airing now",
                hideWhenEmpty = false,
                items = airing.items,
                loading = airing.loading,
                onSeeAll = onSeeAllAiring,
                onItemClick = onItemClick,
                onItemLongClick = onItemLongClick,
            )
        }
        item(key = "more-starter") {
            MoreShelf("drama-more-$region-Starter", DramaMore.Starter.title(region), onItemClick, onItemLongClick) { dramaRow(region, DramaMore.Starter) }
        }
        item(key = "more-romance") {
            MoreShelf("drama-more-$region-Romance", DramaMore.Romance.title(region), onItemClick, onItemLongClick, onSeeAll = { onSeeRow(DramaMore.Romance) }) { dramaRow(region, DramaMore.Romance) }
        }
        item(key = "more-crime") {
            MoreShelf("drama-more-$region-Crime", DramaMore.Crime.title(region), onItemClick, onItemLongClick, onSeeAll = { onSeeRow(DramaMore.Crime) }) { dramaRow(region, DramaMore.Crime) }
        }
        item(key = "more-toprated") {
            MoreShelf("drama-more-$region-TopRated", DramaMore.TopRated.title(region), onItemClick, onItemLongClick, onSeeAll = { onSeeRow(DramaMore.TopRated) }) { dramaRow(region, DramaMore.TopRated) }
        }
    }
}

/** Shows for one of the drama rows. */
private suspend fun dramaRow(region: AniDramaRegion, row: DramaMore): List<AniDramaItem> =
    DramaRepository.moreFilter(row)?.let { DramaRepository.page(region, it, 1)?.items }.orEmpty()

/** A row further down the page: it only loads when you come near it, and stays away when it has nothing. */
@Composable
private fun MoreShelf(
    key: String,
    title: String,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
    showDubBadge: Boolean = false,
    onSeeAll: (() -> Unit)? = null,
    show: (List<AniDramaItem>) -> List<AniDramaItem> = { it },
    load: suspend () -> List<AniDramaItem>,
) {
    // a row that scrolled away comes back as it was: no loading again, and the page keeps its place
    val row = rememberAniDramaSteps(key, { AniDramaKept.row(key) }) { AniDramaKept.steps(key, load) }
    AniDramaShelf(
        title = title, items = show(row.value.orEmpty()), loading = row.loading && row.value == null, showDubBadge = showDubBadge, onSeeAll = onSeeAll,
        onItemClick = onItemClick, onItemLongClick = onItemLongClick,
    )
}

/** What "Because you watched ..." shows; null until you've watched something of this page. Lives as long as the page, not the row. */
@Composable
private fun rememberBecause(region: AniDramaRegion): Pair<LastWatched, List<AniDramaItem>>? {
    val going by com.nuvio.app.voyage.VoyageData.watchContinue.collectAsStateWithLifecycle()
    val newest = going.firstOrNull()?.parentMetaId
    // back from an episode: the old row stays until the new one is here, so the page doesn't jump
    var row by remember(region) { mutableStateOf<Pair<LastWatched, List<AniDramaItem>>?>(null) }
    LaunchedEffect(region, newest) {
        val seed = AniDramaSeed.of(region)
        if (seed == null) row = null
        else if (seed != row?.first) AniDramaSeed.recommended(region, seed).let { if (it.isNotEmpty() || row != null) row = seed to it }
    }
    return row
}

/** The row under Continue Watching. */
@Composable
private fun BecauseYouWatched(
    row: Pair<LastWatched, List<AniDramaItem>>,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
    showDubBadge: Boolean = false,
    show: (List<AniDramaItem>) -> List<AniDramaItem> = { it },
) {
    AniDramaShelf(
        title = AniDramaSeed.heading(row.first.name), items = show(row.second), showDubBadge = showDubBadge,
        onItemClick = onItemClick, onItemLongClick = onItemLongClick,
    )
}

@Composable
private fun DramaGrid(
    region: AniDramaRegion,
    filter: DramaRepository.Filter,
    grouping: AniDramaGrouping = AniDramaGrouping.None,
    title: String? = null,
    onBack: (() -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
) {
    val key = "$region|$filter"
    val list = rememberAniDramaPagedList(key = "$key|$grouping") { page ->
        if (filter.chip == DramaChip.AiringNow && grouping == AniDramaGrouping.Week) {
            if (page == 1) DramaRepository.airingLatest(region) else AniDramaPage(emptyList(), false)
        } else {
            DramaRepository.page(region, filter, page)
        }
    }
    AniDramaGrid(
        items = list.items,
        list = list,
        stateKey = "$key|$grouping",
        grouping = grouping,
        showDubBadge = false,
        title = title,
        onBack = onBack,
        header = header,
        onItemClick = onItemClick,
        onItemLongClick = onItemLongClick,
    )
}

@Composable
private fun DramaGenres(
    region: AniDramaRegion,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
) {
    val (genres, retry) = rememberAniDramaLoad("drama-genres-$region") { DramaRepository.genres(region).takeIf { it.isNotEmpty() } }
    var selectedName by rememberSaveable(region) { mutableStateOf<String?>(null) }
    var newest by rememberSaveable(region) { mutableStateOf(true) }
    val options = genres.value.orEmpty()
    val selected = options.firstOrNull { it.name == selectedName } ?: options.firstOrNull()
    when {
        selected != null -> DramaGrid(
            region = region,
            filter = DramaRepository.Filter(
                chip = DramaChip.Genres,
                genreId = selected.id.takeIf { it > 0 },
                keywordId = (-selected.id).takeIf { it > 0 },
                newest = newest,
            ),
            grouping = if (newest) AniDramaGrouping.MonthNewest else AniDramaGrouping.None,
            header = {
                BrowseHeader(options.map { it.name }, selected.name, { selectedName = it }, newest, { newest = it })
            },
            onItemClick = onItemClick,
            onItemLongClick = onItemLongClick,
        )
        genres.loading -> Column { AniTopHeaderStatic(); AniDramaLoading(Modifier.fillMaxWidth().height(200.dp)) }
        else -> Column { AniTopHeaderStatic(); AniDramaMessage("Couldn't load genres.", Modifier.padding(horizontal = 16.dp), onRetry = retry) }
    }
}

@Composable
private fun DramaNetworks(
    region: AniDramaRegion,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
) {
    val (networks, retry) = rememberAniDramaLoad("drama-networks-$region") { DramaRepository.networks(region).takeIf { it.isNotEmpty() } }
    var selectedName by rememberSaveable(region) { mutableStateOf<String?>(null) }
    var newest by rememberSaveable(region) { mutableStateOf(true) }
    val options = networks.value.orEmpty()
    val selected = options.firstOrNull { it.name == selectedName } ?: options.firstOrNull()
    when {
        selected != null -> DramaGrid(
            region = region,
            filter = DramaRepository.Filter(chip = DramaChip.Networks, networkId = selected.id, newest = newest),
            grouping = if (newest) AniDramaGrouping.MonthNewest else AniDramaGrouping.None,
            header = {
                BrowseHeader(options.map { it.name }, selected.name, { selectedName = it }, newest, { newest = it })
            },
            onItemClick = onItemClick,
            onItemLongClick = onItemLongClick,
        )
        networks.loading -> Column { AniTopHeaderStatic(); AniDramaLoading(Modifier.fillMaxWidth().height(200.dp)) }
        else -> Column { AniTopHeaderStatic(); AniDramaMessage("Couldn't load networks.", Modifier.padding(horizontal = 16.dp), onRetry = retry) }
    }
}

// ---------------------------------------------------------------- Shared views

/** Overview layout: the region's own shelves, then add-on rows moved from Home, then the Home switch. */
@Composable
private fun OverviewColumn(
    region: AniDramaRegion,
    onPosterClick: ((MetaPreview) -> Unit)?,
    onPosterLongClick: ((MetaPreview) -> Unit)?,
    onCatalogClick: ((HomeCatalogSection) -> Unit)?,
    spotlight: (@Composable () -> Unit)? = null,
    because: (@Composable () -> Unit)? = null,
    own: List<Pair<String, List<AniDramaItem>>> = emptyList(),
    ownReady: Boolean = true,
    shelves: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val homeState by HomeRepository.uiState.collectAsStateWithLifecycle()
    val keepOnHome by AniDramaBridge.keepRowsOnHome.collectAsStateWithLifecycle()
    val settings by com.nuvio.app.features.home.HomeCatalogSettingsRepository.uiState.collectAsStateWithLifecycle()
    val pinned = remember(settings.items) { settings.items.filter { it.pinned }.mapTo(HashSet()) { it.key } }
    val hideRepeats by RepeatRows.on.collectAsStateWithLifecycle()
    val shownAnyway by RepeatRows.shownAnyway.collectAsStateWithLifecycle()
    // the add-on rows (last on the page) wait a moment for the rows they're compared with, so none shows up and goes again
    var waited by remember(region) { mutableStateOf(false) }
    LaunchedEffect(region) { kotlinx.coroutines.delay(4_000); waited = true }
    val ready = ownReady || waited || !hideRepeats
    val onlyAddon = com.nuvio.app.mugi.MugiStremioHome.picked.collectAsStateWithLifecycle().value?.takeIf { com.nuvio.app.mugi.MugiGlassCards.on() }
    val onlyPage by com.nuvio.app.mugi.MugiStremioHome.page.collectAsStateWithLifecycle()
    LaunchedEffect(onlyAddon) { onlyAddon?.let { com.nuvio.app.mugi.MugiStremioHome.open(it) } }
    val page = remember(region, onlyAddon) { RowRepeats.Page() }
    val split = remember(homeState.sections, homeState.isLoading, region, own, pinned, hideRepeats, shownAnyway, ready, onlyAddon) {
        if (hideRepeats && ready && onlyAddon == null) AniDramaRows.splitFor(page, homeState.isLoading, region, homeState.sections, own, pinned + shownAnyway.keys) else null
    }
    val addonSections = remember(split, homeState.sections, region, ready, onlyAddon, onlyPage) {
        if (onlyAddon != null) AniDramaRows.sectionsFor(region, onlyPage?.takeIf { it.url == onlyAddon }?.sections.orEmpty())
        else if (!ready) emptyList() else split?.kept ?: AniDramaRows.sectionsFor(region, homeState.sections)
    }
    val repeats = remember(split) { split?.hiddenRows().orEmpty() }
    androidx.compose.runtime.SideEffect { RepeatRows.report("anidrama", repeats) }
    val topHeader = LocalAniTopHeader.current

    val overviewListState = androidx.compose.foundation.lazy.rememberLazyListState()
    com.nuvio.app.mugi.ReturnToTop(overviewListState, homeTap = true)
    // MugiVerse: the header follows this list's real position (same model as Cinema Home: no page movement)
    if (com.nuvio.app.mugi.mugiOn()) {
        androidx.compose.runtime.DisposableEffect(Unit) {
            val owner = Any()
            com.nuvio.app.readmode.MugiHeaderScroll.claimListDriven(owner)
            onDispose { com.nuvio.app.readmode.MugiHeaderScroll.releaseListDriven(owner) }
        }
        LaunchedEffect(overviewListState) {
            androidx.compose.runtime.snapshotFlow { overviewListState.firstVisibleItemIndex to overviewListState.firstVisibleItemScrollOffset }
                .collect { (i, o) -> com.nuvio.app.readmode.MugiHeaderScroll.follow(i, o) }
        }
        com.nuvio.app.readmode.MugiHeaderSnap(overviewListState)
    }
    if (!com.nuvio.app.mugi.mugiOn()) LaunchedEffect(overviewListState) {
        // 'can't scroll further up' (a zero-height first item made index checks miss the top)
        androidx.compose.runtime.snapshotFlow { !overviewListState.canScrollBackward }
            .let { flow ->
                try { flow.collect { atTop -> com.nuvio.app.readmode.MugiHeaderScroll.listAtTop = atTop; if (atTop) com.nuvio.app.readmode.MugiHeaderScroll.settleAtTop() } }
                finally { com.nuvio.app.readmode.MugiHeaderScroll.listAtTop = false }
            }
    }
    // Modern: Calendar, the list menu and the region sit under the hero instead of over it
    val toolsOnPage = spotlight != null && com.nuvio.app.mugi.mugiOn() && com.nuvio.app.mugi.MugiAether.on
    if (toolsOnPage) com.nuvio.app.mugi.MugiPageTools.Claim()
    val leads = remember(region) { com.nuvio.app.features.home.FreshLeads() }.takeIf { hideRepeats }
    androidx.compose.runtime.CompositionLocalProvider(LocalFreshLeads provides leads) {
    LazyColumn(
        state = overviewListState,
        modifier = Modifier.fillMaxSize().then(
            if (com.nuvio.app.mugi.mugiOn()) Modifier.nestedScroll(com.nuvio.app.readmode.MugiHeaderScroll.innerConnection) else Modifier,
        ),
        // Modern: the filters sit right under the category selector
        contentPadding = PaddingValues(top = if (com.nuvio.app.mugi.MugiGlassCards.on()) 0.dp else if (com.nuvio.app.mugi.MugiAppStyle.modern) 2.dp else 12.dp, bottom = nuvioSafeBottomPadding(24.dp)),
        // Modern: tighter rows (no big gaps around Spotlight; an empty Continue Watching adds little)
        verticalArrangement = Arrangement.spacedBy(if (com.nuvio.app.mugi.MugiGlassCards.on()) 0.dp else if (com.nuvio.app.mugi.MugiAppStyle.modern) 8.dp else 18.dp),
    ) {
        // list-driven header: room for the full header at the top of the list
        item(key = "mugi-header-room") { com.nuvio.app.readmode.MugiListHeaderRoom() }
        // MugiVerse: the filters, then the Spotlight cards, then Continue Watching (this category's shows; hidden when empty)
        topHeader?.let { h -> item(key = "ani-filters") { h() } }
        // one add-on picked from the Stremio pill: only its own rows
        if (onlyAddon == null && spotlight != null) item(key = "spotlight-$region") { spotlight() }
        item(key = "continue-$region") { AniDramaContinueRow(region) }
        if (toolsOnPage) item(key = "mugi-tools") { com.nuvio.app.mugi.MugiPageTools.OnPage() }
        if (onlyAddon == null) {
            if (because != null) item(key = "because-$region") { because() }
            shelves()
        } else if (addonSections.isEmpty() && onlyPage?.let { it.url == onlyAddon && !it.loading } == true) item(key = "only-empty") { com.nuvio.app.mugi.MugiNothingHere() }
        if (addonSections.isNotEmpty()) {
            if (onlyAddon == null) item(key = "addons-title") {
                Text(
                    text = "From your add-ons",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            items(addonSections, key = { "addon-${it.key}" }) { section ->
                val row = remember(section, leads) {
                    leads?.let { l -> section.copy(items = l.order(section.key, section.title, section.items) { it.rowTitle() }) } ?: section
                }
                com.nuvio.app.mugi.MugiRowCard {
                    HomeCatalogRowSection(
                        section = row,
                        sectionPadding = if (com.nuvio.app.mugi.MugiGlassCards.on()) com.nuvio.app.mugi.MugiGlassCards.inner else null,
                        onViewAllClick = onCatalogClick?.let { open -> { open(section) } },
                        onPosterClick = onPosterClick,
                        onPosterLongClick = onPosterLongClick,
                    )
                }
            }
        }
        // only with add-on rows to talk about
        if (addonSections.isNotEmpty() || repeats.isNotEmpty()) item(key = "keep-on-home") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .clickable { AniDramaBridge.setKeepRowsOnHome(!keepOnHome) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Also show these rows on Home",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Anime and drama rows from your add-ons live here. Turn on to keep them on Home too.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = keepOnHome, onCheckedChange = { AniDramaBridge.setKeepRowsOnHome(it) })
            }
        }
    }
    }
    com.nuvio.app.mugi.RepeatRowsHost(count = repeats.size, loading = homeState.isLoading, page = "anidrama")
}

/** Poster grid that keeps loading as you scroll, with an optional title/back row and header. */
@Composable
private fun AniDramaGrid(
    items: List<AniDramaItem>,
    list: AniDramaPagedList,
    stateKey: Any,
    grouping: AniDramaGrouping = AniDramaGrouping.None,
    showDubBadge: Boolean,
    title: String?,
    onBack: (() -> Unit)?,
    header: (@Composable () -> Unit)?,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
) {
    val gridState: LazyGridState = remember(stateKey) { LazyGridState() }
    com.nuvio.app.mugi.ReturnToTop(gridState, homeTap = true)
    val nearEnd by remember(gridState) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= info.totalItemsCount - 9
        }
    }
    // Keep loading while near the bottom, or while a filter (Dub/Sub) hides most of a page.
    LaunchedEffect(list, nearEnd, items.size, list.loading) {
        if (!list.loading && list.hasMore && !list.failed && (nearEnd || items.size < 18)) list.loadMore()
    }

    val topHeader = LocalAniTopHeader.current
    // owner (39061): a list picked from Airing ▾ (Upcoming, New, …) ran under the Cinema header — it now leaves the
    // header's room at its top and drives the header like the overview does
    MugiAniListHeader(gridState.let { g -> { g.firstVisibleItemIndex to g.firstVisibleItemScrollOffset } })
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 104.dp),
        modifier = Modifier.fillMaxSize().then(
            if (com.nuvio.app.mugi.mugiOn()) Modifier.nestedScroll(com.nuvio.app.readmode.MugiHeaderScroll.innerConnection) else Modifier,
        ),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = nuvioSafeBottomPadding(24.dp)),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "mugi-header-room", span = { GridItemSpan(maxLineSpan) }) { com.nuvio.app.readmode.MugiListHeaderRoom() }
        topHeader?.let { h -> item(key = "ani-filters", span = { GridItemSpan(maxLineSpan) }) {
            // undo the grid's 16dp side padding so the filters line up with the other lists
            Box(Modifier.layout { m, c ->
                val extra = 32.dp.roundToPx()
                val p = m.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
                layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
            }) { h() }
        } }
        if (title != null) {
            item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.clip(CircleShape).clickable(onClick = onBack).padding(6.dp).size(22.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        if (header != null) {
            item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
        }
        if (grouping == AniDramaGrouping.None) {
            gridItems(items, showDubBadge, onItemClick, onItemLongClick)
        } else {
            AniDramaSections.build(items, grouping).forEach { section ->
                item(key = "section-${section.key}", span = { GridItemSpan(maxLineSpan) }) {
                    SectionHeader(section.title, section.note)
                }
                gridItems(section.items, showDubBadge, onItemClick, onItemLongClick)
            }
        }
        item(key = "footer", span = { GridItemSpan(maxLineSpan) }) {
            when {
                list.loading -> AniDramaLoading(Modifier.fillMaxWidth().height(80.dp))
                list.failed -> AniDramaMessage("Couldn't load this list.", onRetry = list::retry)
                items.isEmpty() && !list.hasMore -> AniDramaMessage("Nothing found.")
                else -> Spacer(Modifier.height(1.dp))
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.gridItems(
    posters: List<AniDramaItem>,
    showDubBadge: Boolean,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
) {
    items(count = posters.size, key = { index -> posters[index].key }) { index ->
        val item = posters[index]
        AniDramaPosterTile(
            item = item,
            onClick = { onItemClick(item) },
            onLongClick = { onItemLongClick(item) },
            showDubBadge = showDubBadge,
        )
    }
}

/** This week's schedule with a Mon–Sun day picker (today selected first). */
@Composable
private fun AniDramaScheduleView(
    key: String,
    loader: suspend () -> List<AniDramaScheduleEntry>,
    filter: (AniDramaScheduleEntry) -> Boolean,
    showDubBadge: Boolean,
    onItemClick: (AniDramaItem) -> Unit,
    onItemLongClick: (AniDramaItem) -> Unit,
    showGenreFilter: Boolean = false,
) {
    val (state, retry) = rememberAniDramaLoad(key) { loader() }
    val todayIndex = remember { AniDramaTime.weekdayOfIso(AniDramaTime.todayIso()) ?: 0 }
    var day by rememberSaveable(key) { mutableIntStateOf(todayIndex) }
    var genre by rememberSaveable(key) { mutableStateOf<String?>(null) }
    val dayEntries = state.value.orEmpty().filter { it.weekday == day && filter(it) }
    val genres = if (showGenreFilter) dayEntries.flatMap { it.genres }.distinct().sorted() else emptyList()
    val entries = dayEntries
        .filter { genre == null || genre in it.genres }
        .sortedBy { it.sortKey }
        .distinctBy { it.item.key + it.episodeLabel }

    val topHeader = LocalAniTopHeader.current
    val scheduleState = androidx.compose.foundation.lazy.rememberLazyListState()
    MugiAniListHeader({ scheduleState.firstVisibleItemIndex to scheduleState.firstVisibleItemScrollOffset })
    if (com.nuvio.app.mugi.mugiOn()) com.nuvio.app.readmode.MugiHeaderSnap(scheduleState)
    LazyColumn(
        state = scheduleState.also { com.nuvio.app.mugi.ReturnToTop(it) },
        modifier = Modifier.fillMaxSize().then(
            if (com.nuvio.app.mugi.mugiOn()) Modifier.nestedScroll(com.nuvio.app.readmode.MugiHeaderScroll.innerConnection) else Modifier,
        ),
        contentPadding = PaddingValues(top = 12.dp, bottom = nuvioSafeBottomPadding(24.dp)),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "mugi-header-room") { com.nuvio.app.readmode.MugiListHeaderRoom() }
        topHeader?.let { h -> item(key = "ani-filters") { h() } }
        item(key = "days") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AniDramaTime.weekdayShort.forEachIndexed { index, label ->
                    val selected = index == day
                    Text(
                        text = if (index == todayIndex) "$label•" else label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .then(if (selected) Modifier.background(MaterialTheme.colorScheme.primary) else Modifier)
                            .clickable { day = index; genre = null }
                            .padding(vertical = 6.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
        if (genres.isNotEmpty()) {
            item(key = "genres") {
                ScrollingChips(
                    labels = listOf("All") + genres,
                    selected = genre ?: "All",
                    horizontalPadding = 16.dp,
                    onSelect = { genre = it.takeIf { label -> label != "All" } },
                )
            }
        }
        when {
            state.loading -> item(key = "loading") { AniDramaLoading(Modifier.fillMaxWidth().height(160.dp)) }
            state.failed -> item(key = "failed") {
                AniDramaMessage("Couldn't load the schedule.", Modifier.padding(horizontal = 16.dp), onRetry = retry)
            }
            entries.isEmpty() -> item(key = "empty") {
                AniDramaMessage("Nothing airs on this day.", Modifier.padding(horizontal = 16.dp))
            }
            else -> items(entries, key = { it.item.key + it.episodeLabel + it.sortKey }) { entry ->
                ScheduleRow(entry, showDubBadge, onClick = { onItemClick(entry.item) }, onLongClick = { onItemLongClick(entry.item) })
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScheduleRow(
    entry: AniDramaScheduleEntry,
    showDubBadge: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(74.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            entry.item.poster?.let {
                AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.item.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.episodeLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showDubBadge && entry.item.hasEnglishDub) {
            Text(
                text = "DUB",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

/** A month / week header inside a grid: "November 2026 ........ 9 shows". */
@Composable
private fun SectionHeader(title: String, note: String?) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (note != null) {
                Text(
                    text = note,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Genre / network chips with a Newest | Popular switch under them. */
@Composable
private fun BrowseHeader(
    labels: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    newest: Boolean,
    onNewestChange: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ScrollingChips(labels = labels, selected = selected, onSelect = onSelect)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            AniDramaSegmented(
                options = listOf("Newest", "Popular"),
                selectedIndex = if (newest) 0 else 1,
                onSelect = { onNewestChange(it == 0) },
                compact = true,
            )
        }
    }
}

@Composable
private fun ScrollingChips(
    labels: List<String>,
    selected: String,
    horizontalPadding: androidx.compose.ui.unit.Dp = 0.dp,
    onSelect: (String) -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(horizontal = horizontalPadding),
    ) {
        items(labels, key = { it }) { label ->
            AniDramaChip(label = label, selected = label == selected, onClick = { onSelect(label) })
        }
    }
}

@Composable
private fun StepButton(left: Boolean, onClick: () -> Unit) {
    Icon(
        imageVector = if (left) Icons.Rounded.ChevronLeft else Icons.Rounded.ChevronRight,
        contentDescription = if (left) "Previous year" else "Next year",
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .clickable(onClick = onClick)
            .padding(6.dp)
            .size(20.dp),
    )
}

/**
 * MugiVerse Ani-Drama Spotlight: the shared Spotlight cards (purple Play) with real catalog
 * titles. Wide word-free TMDB backdrops when the show has a TMDB / IMDb id; otherwise the AniList
 * banner fills the card from its middle, or the poster is shown whole.
 */
@Composable
private fun AniSpotlight(items: List<AniDramaItem>, tag: String, onItemClick: (AniDramaItem) -> Unit) {
    if (!com.nuvio.app.mugi.mugiOn() || items.isEmpty()) return
    val scope = rememberCoroutineScope()
    val library by com.nuvio.app.features.library.LibraryRepository.uiState.collectAsStateWithLifecycle()
    val pages = remember(items, library) {
        items.take(6).mapIndexed { i, item ->
            val meta = item.toMetaPreview()
            val lookupId = when (val src = item.source) {
                is AniDramaSource.Tmdb -> "tmdb:${src.tmdbId}"
                else -> item.matchIds.firstOrNull { it.startsWith("tt") || it.startsWith("tmdb:") }
            }
            com.nuvio.app.readmode.FenrirHeroPage(
                key = if (lookupId != null) "series:$lookupId" else "${meta.type}:${meta.id}",
                image = item.backdrop ?: item.poster,
                poster = item.poster,
                logo = null,
                title = item.title,
                tag = "$tag #${i + 1}",
                // r734 handoff p.2: the caption often starts with the year too ("2000 · 2000") — show each value once
                meta = listOfNotNull(
                    item.caption?.substringBefore(" ·")?.trim()?.takeIf { it.isNotBlank() },
                    item.year?.trim()?.takeIf { it.isNotBlank() },
                    // r736: the first genre makes the line say what the show is (still one line)
                    item.genres.firstOrNull()?.trim()?.takeIf { it.isNotBlank() },
                ).distinctBy { it.lowercase() }.joinToString(" • "),
                rating = item.badge?.takeIf { it.firstOrNull()?.isDigit() == true },
                audio = null,
                onPlay = { onItemClick(item) },
                onInfo = { onItemClick(item) },
                saved = com.nuvio.app.features.library.LibraryRepository.isSaved(meta.id, meta.type),
                onToggleSave = {
                    scope.launch {
                        runCatching {
                            com.nuvio.app.features.library.LibraryRepository.toggleSaved(
                                meta.toLibraryItem(savedAtEpochMs = 0L),
                            )
                        }
                    }
                },
                textlessLookup = lookupId != null,
                fill = item.source is AniDramaSource.AniList && item.backdrop != null,
                compactMeta = true,
            )
        }
    }
    com.nuvio.app.readmode.MugiSpotlightCarousel(pages, purple = true)
}

/** A list shown in place of the overview claims the Cinema header the same way (room at its top, header follows it). */
@Composable
private fun MugiAniListHeader(position: () -> Pair<Int, Int>) {
    if (!com.nuvio.app.mugi.mugiOn()) return
    androidx.compose.runtime.DisposableEffect(Unit) {
        val owner = Any()
        com.nuvio.app.readmode.MugiHeaderScroll.claimListDriven(owner)
        onDispose { com.nuvio.app.readmode.MugiHeaderScroll.releaseListDriven(owner) }
    }
    val pos by androidx.compose.runtime.rememberUpdatedState(position)
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { pos() }.collect { (i, o) -> com.nuvio.app.readmode.MugiHeaderScroll.follow(i, o) }
    }
}
