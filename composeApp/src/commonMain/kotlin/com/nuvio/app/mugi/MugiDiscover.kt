package com.nuvio.app.mugi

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
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Movies / TV Shows "Home ▾" + genre filter (Modern only), matching the Anime / Asian Drama
 * discovery row. "Home" shows nothing extra: the add-on catalogs below are never replaced,
 * reordered or filtered. Picking a TMDB list (or a genre) shows that list as an extra grid on top.
 * Fetched only when picked, cached 6 hours. Animation (anime) is left out of TV, like Top 10.
 */
object MugiDiscover {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    private class Feed(val label: String, val endpoint: String?, val query: String = "")

    private val movieFeeds = listOf(
        Feed("Home", null),
        Feed("Trending", "trending/movie/week"),
        Feed("Popular", "movie/popular"),
        Feed("In theaters", "movie/now_playing", "&region=@R"),
        Feed("Coming soon", "movie/upcoming", "&region=@R"),
        Feed("Top rated", "movie/top_rated"),
    )
    private val tvFeeds = listOf(
        Feed("Home", null),
        Feed("Trending", "trending/tv/week"),
        Feed("Popular", "tv/popular"),
        Feed("Airing today", "tv/airing_today"),
        Feed("On the air", "tv/on_the_air"),
        Feed("Top rated", "tv/top_rated"),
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

    /** (feed index, genre index) per kind; kept for the session. */
    private val movieSel = MutableStateFlow(0 to 0)
    private val tvSel = MutableStateFlow(0 to 0)

    private fun region(): String =
        runCatching { androidx.compose.ui.text.intl.Locale.current.region }.getOrNull()
            ?.uppercase()?.takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } } ?: "US"

    private suspend fun page(endpoint: String, query: String): List<Result> {
        val key = TmdbSettingsRepository.effectiveApiKey().takeIf { it.isNotBlank() } ?: return emptyList()
        val q = query.replace("@R", region())
        val text = AniDramaDiskCache.text("discover|$endpoint|$q", 6 * AniDramaDiskCache.HOUR, survivesRefresh = true) {
            httpGetText("https://api.themoviedb.org/3/$endpoint?api_key=$key&language=en-US$q")
        }
        return json.decodeFromString<Page>(text).results
    }

    private suspend fun load(kind: WatchKind, feedIndex: Int, genreIndex: Int): List<MetaPreview> = runCatching {
        val movies = kind == WatchKind.MOVIES
        val feed = (if (movies) movieFeeds else tvFeeds).getOrNull(feedIndex) ?: return emptyList()
        val genre = (if (movies) movieGenres else tvGenres).getOrNull(genreIndex)?.second ?: 0
        val results = if (feed.endpoint == null) {
            if (genre == 0) return emptyList()
            // Home + a genre: TMDB's most popular in that genre
            val media = if (movies) "movie" else "tv"
            (1..2).flatMap { p -> page("discover/$media", "&sort_by=popularity.desc&include_adult=false&with_genres=$genre&page=$p") }
        } else {
            val pages = (1..2).flatMap { p -> page(feed.endpoint, "${feed.query}&page=$p") }
            if (genre == 0) pages else pages.filter { genre in it.genreIds }
        }
        results
            .filter { r -> movies || 16 !in r.genreIds }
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
        val index = (if (kind == WatchKind.MOVIES) movieGenres else tvGenres).indexOfFirst { it.second == genreId }
        return if (index <= 0) emptyList() else load(kind, 0, index)
    }

    @Composable
    fun Section(kind: WatchKind, horizontalPadding: Dp, onOpen: (MetaPreview) -> Unit) {
        val movies = kind == WatchKind.MOVIES
        val selFlow = if (movies) movieSel else tvSel
        val sel by selFlow.collectAsState()
        val feeds = if (movies) movieFeeds else tvFeeds
        val genres = if (movies) movieGenres else tvGenres
        MugiAether.DiscoveryRow(
            listOf(
                MugiAether.Choice(Icons.Outlined.Explore, feeds.map { it.label }, sel.first) { selFlow.value = it to sel.second },
                MugiAether.Choice(Icons.Outlined.Category, genres.map { it.first }, sel.second) { selFlow.value = sel.first to it },
            ),
        )
        if (sel.first == 0 && sel.second == 0) return
        val items by produceState<List<MetaPreview>?>(null, kind, sel) { value = load(kind, sel.first, sel.second) }
        var expanded by remember(kind, sel) { mutableStateOf(false) }
        val title = buildString {
            append(if (sel.first == 0) "Popular" else feeds[sel.first].label)
            if (sel.second != 0) append(" · ").append(genres[sel.second].first)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = MugiModern.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                Text("TMDB", color = MugiModern.Muted, fontSize = 11.sp)
            }
            Spacer(Modifier.height(8.dp))
            val list = items
            when {
                list == null -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    Text("Loading…", color = MugiModern.Muted, fontSize = 13.sp)
                }
                list.isEmpty() -> Text(
                    "Nothing found. Your catalogs below are unchanged.",
                    color = MugiModern.Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp),
                )
                else -> BoxWithConstraints(Modifier.fillMaxWidth()) {
                    // posters stay ~110dp wide however wide the screen is
                    val gap = 10.dp
                    val columns = ((maxWidth + gap) / (110.dp + gap)).toInt().coerceIn(3, 9)
                    val rows = list.chunked(columns)
                    val shown = if (expanded) rows else rows.take(2)
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        shown.forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                                row.forEach { m -> Poster(m, Modifier.weight(1f)) { onOpen(m) } }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                        if (rows.size > 2) Text(
                            if (expanded) "Show less" else "Show all ${list.size}",
                            color = Color(0xFF7DD3FC), fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { expanded = !expanded }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                        )
                    }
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
                AsyncImage(model = m.poster, contentDescription = m.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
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
