package com.nuvio.app.mugi

import com.nuvio.app.mugi.mugiGlassCover
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Theaters
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Movies / TV Shows Browse ▾ + Genres (Modern only). "Home" shows nothing extra: the add-on catalogs
 * below are never replaced, reordered or filtered. Genres come from your add-ons' manifests (TMDB's
 * list only if none offer any). A TMDB list (or a genre) shows as an extra grid on top: lists are
 * filtered by the matching TMDB genre; Home + genre uses the add-on's own catalog for that genre.
 * Fetched only when picked (TMDB cached 6 hours). Anime is left out of TV, like Top 10.
 */
object MugiDiscover {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    private class Feed(
        val label: String,
        val endpoint: String?,
        val query: String = "",
        /** discover sort used when services are picked (trending/top lists have no provider filter) */
        val servicesSort: String = "&sort_by=popularity.desc",
        /** theatrical lists: a streaming-service filter doesn't apply */
        val servicesApply: Boolean = true,
    )

    private val movieFeeds = listOf(
        Feed("Home", null),
        Feed("Trending", "trending/movie/week"),
        Feed("Popular", "movie/popular"),
        Feed("In theaters", "movie/now_playing", "&region=@R", servicesApply = false),
        Feed("Coming soon", "movie/upcoming", "&region=@R", servicesApply = false),
        Feed("Top rated", "movie/top_rated", servicesSort = "&sort_by=vote_average.desc&vote_count.gte=300"),
    )
    private val tvFeeds = listOf(
        Feed("Home", null),
        Feed("Trending", "trending/tv/week"),
        Feed("Popular", "tv/popular"),
        Feed("Airing today", "tv/airing_today", servicesSort = "&sort_by=popularity.desc&air_date.gte=@T&air_date.lte=@T"),
        Feed("On the air", "tv/on_the_air", servicesSort = "&sort_by=popularity.desc&air_date.gte=@T&air_date.lte=@W"),
        Feed("Top rated", "tv/top_rated", servicesSort = "&sort_by=vote_average.desc&vote_count.gte=300"),
    )
    private val movieGenres = listOf(
        "All genres" to 0, "Action" to 28, "Adventure" to 12, "Animation" to 16, "Comedy" to 35, "Crime" to 80,
        "Documentary" to 99, "Drama" to 18, "Family" to 10751, "Fantasy" to 14, "History" to 36, "Horror" to 27,
        "Music" to 10402, "Mystery" to 9648, "Romance" to 10749, "Sci-Fi" to 878, "Thriller" to 53, "War" to 10752,
        "Western" to 37,
    )
    private val tvGenres = listOf(
        "All genres" to 0, "Action & Adventure" to 10759, "Comedy" to 35, "Crime" to 80, "Documentary" to 99,
        "Drama" to 18, "Family" to 10751, "Kids" to 10762, "Mystery" to 9648, "Reality" to 10764,
        "Sci-Fi & Fantasy" to 10765, "War & Politics" to 10768, "Western" to 37,
    )

    /** (feed index, picked genre name or null) per kind; kept for the session. */
    private val movieSel = MutableStateFlow<Pair<Int, String?>>(0 to null)
    private val tvSel = MutableStateFlow<Pair<Int, String?>>(0 to null)

    /** Where a plugin genre comes from: the first enabled add-on catalog of that type offering it. */
    private class GenreSource(val manifestUrl: String, val type: String, val catalogId: String)

    /**
     * Genres offered by your enabled add-ons for this type (read from manifests already loaded; no
     * request). Order is the add-ons' own. Year-only options (e.g. a "by year" catalog) are left out.
     */
    private fun pluginGenres(kind: WatchKind): LinkedHashMap<String, GenreSource> {
        val type = if (kind == WatchKind.MOVIES) "movie" else "series"
        val out = LinkedHashMap<String, GenreSource>()
        com.nuvio.app.features.addons.AddonRepository.uiState.value.addons
            .filter { it.enabled }
            .forEach { addon ->
                val manifest = addon.manifest ?: return@forEach
                manifest.catalogs.filter { it.type == type }.forEach { cat ->
                    if (cat.extra.any { it.name == "search" && it.isRequired }) return@forEach
                    if (cat.extra.any { it.isRequired && it.name != "genre" && it.name != "skip" }) return@forEach
                    cat.extra.firstOrNull { it.name == "genre" }?.options.orEmpty()
                        .filter { g -> g.isNotBlank() && !g.all { it.isDigit() } }
                        .forEach { g -> if (g !in out) out[g] = GenreSource(manifest.transportUrl, cat.type, cat.id) }
                }
            }
        return out
    }

    /** TMDB genre id for a plugin genre name (to filter the TMDB lists), if there is one. */
    private fun tmdbId(kind: WatchKind, name: String): Int? {
        val n = name.lowercase().replace("-", " ").replace("&", "and").trim()
        val alias = mapOf("sci fi" to "science fiction", "science fiction" to "sci fi", "sci fi and fantasy" to "sci fi and fantasy")
        val list = if (kind == WatchKind.MOVIES) movieGenres else tvGenres
        fun norm(x: String) = x.lowercase().replace("-", " ").replace("&", "and").trim()
        return list.drop(1).firstOrNull { norm(it.first) == n || norm(it.first) == alias[n] }?.second
            ?: if (kind == WatchKind.TV_SHOWS) when (n) {
                "action", "adventure" -> 10759
                "sci fi", "science fiction", "fantasy" -> 10765
                "war", "politics" -> 10768
                else -> null
            } else if (n == "science fiction") 878 else null
    }

    private fun region(): String =
        runCatching { androidx.compose.ui.text.intl.Locale.current.region }.getOrNull()
            ?.uppercase()?.takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } } ?: "US"

    private suspend fun page(endpoint: String, query: String): List<Result> {
        val key = TmdbSettingsRepository.effectiveApiKey().takeIf { it.isNotBlank() } ?: return emptyList()
        val today = com.nuvio.app.features.anidrama.AniDramaTime.todayIso()
        val q = query.replace("@R", region()).replace("@T", today)
            .replace("@W", com.nuvio.app.features.anidrama.AniDramaTime.addDays(today, 6))
        val text = AniDramaDiskCache.text("discover|$endpoint|$q", 6 * AniDramaDiskCache.HOUR, survivesRefresh = true) {
            httpGetText("https://api.themoviedb.org/3/$endpoint?api_key=$key&language=en-US$q")
        }
        return json.decodeFromString<Page>(text).results
    }

    private suspend fun tmdbList(kind: WatchKind, feed: Feed, genreId: Int?): List<MetaPreview> {
        val movies = kind == WatchKind.MOVIES
        val media = if (movies) "movie" else "tv"
        val services = if (feed.servicesApply) MugiServices.discoverParams() else ""
        val results = if (services.isNotEmpty()) {
            // picked services: TMDB discover filtered by what streams on them in your country
            val g = genreId?.let { "&with_genres=$it" }.orEmpty()
            (1..2).flatMap { p -> page("discover/$media", "${feed.servicesSort}&include_adult=false$g$services&page=$p") }
        } else if (feed.endpoint == null) {
            (1..2).flatMap { p -> page("discover/$media", "&sort_by=popularity.desc&include_adult=false&with_genres=$genreId&page=$p") }
        } else {
            val pages = (1..2).flatMap { p -> page(feed.endpoint, "${feed.query}&page=$p") }
            if (genreId == null) pages else pages.filter { genreId in it.genreIds }
        }
        return results
            .filter { r -> movies || 16 !in r.genreIds }
            .distinctBy { it.id }
            .mapNotNull { r ->
                val name = r.title ?: r.name ?: return@mapNotNull null
                MetaPreview(
                    id = "tmdb:${r.id}", type = if (movies) "movie" else "series", name = name,
                    poster = r.posterPath?.let { "https://image.tmdb.org/t/p/w342$it" } ?: return@mapNotNull null,
                )
            }
    }

    private suspend fun load(kind: WatchKind, feedIndex: Int, genre: String?): List<MetaPreview> = runCatching {
        val feed = (if (kind == WatchKind.MOVIES) movieFeeds else tvFeeds).getOrNull(feedIndex) ?: return emptyList()
        val genreId = genre?.let { tmdbId(kind, it) }
        if (feed.servicesApply && MugiServices.selected.value.isNotEmpty()) return tmdbList(kind, feed, genreId)
        if (feed.endpoint == null || (genre != null && genreId == null)) {
            if (genre == null) return emptyList()
            // Home + genre (or a genre TMDB doesn't have): the add-on's own catalog for that genre
            val src = pluginGenres(kind)[genre]
            if (src != null) {
                return com.nuvio.app.features.catalog.fetchCatalogPage(
                    manifestUrl = src.manifestUrl, type = src.type, catalogId = src.catalogId, genre = genre,
                ).items.filter { it.poster != null }
            }
            if (genreId == null) return emptyList()
        }
        tmdbList(kind, feed, genreId)
    }.getOrDefault(emptyList())

    /**
     * Browse from = TMDB (owner decision Dec 14): TMDB's own Movies / TV search results for Search.
     * Anime (genre 16) is left out of TV like the other TMDB lists. Empty without a TMDB key or on error.
     */
    suspend fun tmdbSearch(kind: WatchKind, text: String, withAnime: Boolean = false): List<MetaPreview> = runCatching {
        val movies = kind == WatchKind.MOVIES
        val q = text.trim()
        if (q.isEmpty()) return emptyList()
        val encoded = q.encodeURLParameter()
        page(if (movies) "search/movie" else "search/tv", "&include_adult=false&query=$encoded&page=1")
            .filter { r -> movies || withAnime || 16 !in r.genreIds }
            .distinctBy { it.id }
            .mapNotNull { r ->
                val name = r.title ?: r.name ?: return@mapNotNull null
                MetaPreview(
                    id = "tmdb:${r.id}", type = if (movies) "movie" else "series", name = name,
                    poster = r.posterPath?.let { "https://image.tmdb.org/t/p/w342$it" } ?: return@mapNotNull null,
                )
            }
    }.getOrDefault(emptyList())

    /** Genres for Search's genre cards (without "All genres"). */
    fun genres(kind: WatchKind): List<Pair<String, Int>> = (if (kind == WatchKind.MOVIES) movieGenres else tvGenres).drop(1)

    /** Most popular titles in a genre (TMDB discover, 2 pages, cached 6 hours). */
    suspend fun genreTitles(kind: WatchKind, genreId: Int): List<MetaPreview> {
        if (genreId == 0) return emptyList()
        return runCatching { tmdbList(kind, (if (kind == WatchKind.MOVIES) movieFeeds else tvFeeds)[0], genreId) }.getOrDefault(emptyList())
    }

    private val feedIcons = listOf(
        Icons.Outlined.Home, Icons.Outlined.LocalFireDepartment, Icons.Outlined.BarChart,
        Icons.Outlined.Theaters, Icons.Outlined.CalendarMonth, Icons.Outlined.StarOutline,
    )

    /**
     * The header rail's sliders button (design handoff p.4): one menu with the Browse feeds (Home, Trending, Popular…)
     * and Genres. Tinted while anything other than Home / All genres is picked.
     */
    @Composable
    fun SlidersButton(kind: WatchKind, modifier: Modifier = Modifier, onSources: (() -> Unit)? = null) {
        val movies = kind == WatchKind.MOVIES
        val selFlow = if (movies) movieSel else tvSel
        val sel by selFlow.collectAsState()
        val feeds = if (movies) movieFeeds else tvFeeds
        var menu by remember { mutableStateOf(false) }
        Box(
            modifier.fillMaxHeight().clickable(role = Role.Button, onClickLabel = "Browse feed: ${feeds[sel.first].label}") { menu = true },
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.Icon(
                Icons.Outlined.Tune, contentDescription = "Browse feed: ${feeds[sel.first].label}",
                tint = if (sel.first != 0) MugiFold.Cyan else MugiModern.Text, modifier = Modifier.size(20.dp),
            )
            androidx.compose.material3.DropdownMenu(
                expanded = menu, onDismissRequest = { menu = false },
                shape = RoundedCornerShape(14.dp), containerColor = MugiGlass.Panel,
                border = androidx.compose.foundation.BorderStroke(1.dp, MugiGlass.Edge),
            ) {
                feeds.forEachIndexed { i, f ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(f.label, color = if (i == sel.first) MugiFold.Cyan else MugiModern.Text) },
                        leadingIcon = { androidx.compose.material3.Icon(feedIcons.getOrElse(i) { Icons.Outlined.Home }, null, tint = if (i == sel.first) MugiFold.Cyan else MugiModern.Text) },
                        onClick = { menu = false; selFlow.value = i to sel.second },
                    )
                }
                if (onSources != null) {
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Sources", color = MugiModern.Text) },
                        onClick = { menu = false; onSources() },
                    )
                }
            }
        }
    }

    /** The rail's "All genres" part (handoff p.4): shows the picked genre and opens the Genres sheet. */
    @Composable
    fun GenresPart(kind: WatchKind, modifier: Modifier = Modifier) {
        val movies = kind == WatchKind.MOVIES
        val selFlow = if (movies) movieSel else tvSel
        val sel by selFlow.collectAsState()
        val addons by com.nuvio.app.features.addons.AddonRepository.uiState.collectAsState()
        val genres = remember(kind, addons) {
            pluginGenres(kind).keys.toList().ifEmpty { (if (movies) movieGenres else tvGenres).drop(1).map { it.first } }
        }
        var sheet by remember { mutableStateOf(false) }
        Row(
            modifier.fillMaxHeight().clickable(role = Role.Button, onClickLabel = "Genres") { sheet = true },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            Text(sel.second ?: "All genres", color = if (sel.second != null) MugiFold.Cyan else MugiModern.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (sheet) GenreSheet(genres, sel.second, onDismiss = { sheet = false }) { g -> selFlow.value = sel.first to g }
    }

    @Composable
    fun Section(kind: WatchKind, horizontalPadding: Dp, onOpen: (MetaPreview) -> Unit) {
        val movies = kind == WatchKind.MOVIES
        val selFlow = if (movies) movieSel else tvSel
        val sel by selFlow.collectAsState()
        val feeds = if (movies) movieFeeds else tvFeeds
        val addons by com.nuvio.app.features.addons.AddonRepository.uiState.collectAsState()
        // plugin genres; TMDB's list only if no add-on offers genres for this type
        val genres = remember(kind, addons) {
            pluginGenres(kind).keys.toList().ifEmpty { (if (movies) movieGenres else tvGenres).drop(1).map { it.first } }
        }
        var sheet by remember { mutableStateOf(false) }
        var servicesOpen by remember { mutableStateOf(false) }
        val picked by MugiServices.selected.collectAsState()
        // design handoff (Aether): the filters live in the header's sliders button (SlidersButton); no bar here
        if (!MugiAether.on) FilterBar(
            horizontalPadding = horizontalPadding,
            browseLabel = feeds[sel.first].label,
            browseIndex = sel.first,
            browseOptions = feeds.map { it.label },
            genreLabel = sel.second ?: "All genres",
            genreActive = sel.second != null || sheet,
            servicesActive = picked.isNotEmpty() || servicesOpen,
            onBrowse = { selFlow.value = it to sel.second },
            onGenres = { sheet = true },
            onServices = { servicesOpen = true },
        )
        MugiServices.Chips(horizontalPadding)
        if (servicesOpen) MugiServices.Sheet(onDismiss = { servicesOpen = false })
        if (sheet) GenreSheet(genres, sel.second, onDismiss = { sheet = false }) { g -> selFlow.value = sel.first to g }
        if (sel.first == 0 && sel.second == null && picked.isEmpty()) return
        val items by produceState<List<MetaPreview>?>(null, kind, sel, picked) { value = load(kind, sel.first, sel.second) }
        var expanded by remember(kind, sel) { mutableStateOf(false) }
        val title = buildString {
            append(if (sel.first == 0) "Popular" else feeds[sel.first].label)
            if (sel.second != null) append(" · ").append(sel.second)
            if (picked.isNotEmpty() && feeds[sel.first].servicesApply) append(" · on your services")
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                if (picked.isNotEmpty() && feeds[sel.first].servicesApply) Text("JustWatch · TMDB", color = MugiModern.Muted, fontSize = 11.sp)
                else if (sel.first != 0 || sel.second?.let { tmdbId(kind, it) } != null) Text("TMDB", color = MugiModern.Muted, fontSize = 11.sp)
            }
            // say plainly when a picked filter isn't applied (never quietly)
            val note = when {
                picked.isNotEmpty() && !feeds[sel.first].servicesApply ->
                    "Streaming services don't apply to ${feeds[sel.first].label.lowercase()}: these are cinema releases."
                picked.isNotEmpty() && sel.second != null && tmdbId(kind, sel.second!!) == null ->
                    "\"${sel.second}\" can't be combined with streaming services, so it isn't applied here."
                else -> null
            }
            if (note != null) Text(note, color = MugiAether.Accent, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            Spacer(Modifier.height(8.dp))
            val list = items
            when {
                list == null -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    Text("Loading…", color = MugiModern.Muted, fontSize = 13.sp)
                }
                list.isEmpty() -> Text(
                    "Nothing found. Your catalogs below are unchanged.",
                    color = MugiModern.Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 10.dp),
                )
                else -> BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val gap = 10.dp
                    val columns = ((maxWidth + gap) / (110.dp + gap)).toInt().coerceIn(3, 9)
                    val rows = list.chunked(columns)
                    val shown = if (expanded) rows else rows.take(2)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        shown.forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                row.forEach { m -> Poster(m, Modifier.weight(1f)) { onOpen(m) } }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        if (rows.size > 2) Text(
                            if (expanded) "Show less" else "Show all ${list.size}",
                            color = Color(0xFFC9A7FF), fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { expanded = !expanded }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }

    /**
     * One continuous bar: Home (Browse menu) | Genres (sheet) | Services (sheet). Thin dividers, no
     * per-button borders or arrows; an active part gets a soft ice-blue tint, the Services icon turns
     * ice blue while a service is picked. Fixed height, so opening a panel never moves the page.
     */
    @Composable
    private fun FilterBar(
        horizontalPadding: Dp,
        browseLabel: String,
        browseIndex: Int,
        browseOptions: List<String>,
        genreLabel: String,
        genreActive: Boolean,
        servicesActive: Boolean,
        onBrowse: (Int) -> Unit,
        onGenres: () -> Unit,
        onServices: () -> Unit,
    ) {
        var menu by remember { mutableStateOf(false) }
        var homeWidth by remember { mutableStateOf(0) }
        val density = androidx.compose.ui.platform.LocalDensity.current
        val shape = RoundedCornerShape(14.dp)
        // ~15% slimmer than before (44 → 38 dp); each part still spans the full bar height and width
        Box(Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 3.dp), contentAlignment = Alignment.Center) {
            Row(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().height(38.dp).clip(shape)
                    .background(MugiGlass.Smoke).border(1.dp, MugiGlass.Edge, shape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // design handoff p.4: genres, then the sliders icon for the Browse feed (no "Home ▾" label, no
                // extra arrow, no Streaming services picker on Cinema Home)
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    BarPart(Icons.Outlined.Category, genreLabel, active = genreActive, label = "Genres", onClick = onGenres)
                }
                Divider()
                Box(
                    Modifier.width(56.dp).fillMaxHeight().onSizeChanged { homeWidth = it.width }
                        .background(if (browseIndex != 0 || menu) MugiAether.Accent.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable(role = Role.Button, onClickLabel = "Browse feed: $browseLabel") { menu = true },
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.compose.material3.Icon(
                        Icons.Outlined.Tune, contentDescription = "Browse feed: $browseLabel",
                        tint = if (browseIndex != 0) MugiAether.Accent else MugiModern.Text, modifier = Modifier.size(20.dp),
                    )
                    MugiAether.CompactMenu(menu, { menu = false }, browseOptions, feedIcons, browseIndex, 220.dp) { i ->
                        menu = false; onBrowse(i)
                    }
                }
            }
        }
    }

    @Composable
    private fun BarPart(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, active: Boolean, label: String, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxSize()
                .background(if (active) MugiAether.Accent.copy(alpha = 0.12f) else Color.Transparent)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            androidx.compose.material3.Icon(icon, contentDescription = null, tint = if (active) MugiAether.Accent else MugiModern.Text, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(text, color = MugiModern.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    @Composable
    private fun Divider() {
        Box(Modifier.width(1.dp).height(22.dp).background(MugiModern.Border))
    }

    /** Genres bottom sheet: chip grid (All genres first), Done applies. Width-capped on tablets. */
    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Composable
    private fun GenreSheet(genres: List<String>, current: String?, onDismiss: () -> Unit, onApply: (String?) -> Unit) {
        var pick by remember { mutableStateOf(current) }
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MugiGlass.Panel,
            contentColor = MugiModern.Text,
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Genres", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MugiModern.Text, modifier = Modifier.weight(1f))
                        androidx.compose.material3.IconButton(onClick = onDismiss) {
                            androidx.compose.material3.Icon(Icons.Outlined.Close, contentDescription = "Close", tint = MugiModern.Text)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Column(
                        Modifier.heightIn(max = 420.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),
                    ) {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val gap = 8.dp
                            val columns = ((maxWidth + gap) / (104.dp + gap)).toInt().coerceIn(3, 5)
                            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                                (listOf<String?>(null) + genres).chunked(columns).forEach { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                        row.forEach { g ->
                                            val sel = g == pick
                                            val shape = RoundedCornerShape(50)
                                            Box(
                                                Modifier.weight(1f).height(40.dp).clip(shape)
                                                    .background(if (sel) MugiAether.Accent else Color.Transparent)
                                                    .border(1.dp, if (sel) MugiAether.Accent else MugiModern.Border, shape)
                                                    .clickable { pick = g }
                                                    .padding(horizontal = 8.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    g ?: "All genres", fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (sel) Color(0xFF1A0A33) else MugiModern.Text,
                                                )
                                            }
                                        }
                                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Box(
                        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50)).background(MugiAether.Accent)
                            .clickable { onApply(pick); onDismiss() },
                        contentAlignment = Alignment.Center,
                    ) { Text("Done", color = Color(0xFF1A0A33), fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                }
            }
        }
    }

    @Composable
    private fun Poster(m: MetaPreview, modifier: Modifier, onClick: () -> Unit) {
        Column(modifier.clickable(onClick = onClick)) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(MugiModern.Surface),
            ) {
                AsyncImage(model = m.poster, contentDescription = m.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().mugiGlassCover(MugiAppStyle.modern, 10.dp))
            }
            Text(
                m.name, color = MugiModern.Text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
            )
        }
    }

    @Serializable private data class Page(val results: List<Result> = emptyList())
    @Serializable private data class Result(
        val id: Int,
        val title: String? = null,
        val name: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
        @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    )
}
