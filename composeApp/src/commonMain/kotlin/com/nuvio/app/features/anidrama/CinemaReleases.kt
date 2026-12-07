package com.nuvio.app.features.anidrama

import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Movies / TV Shows release calendar for the Cinema Calendar. Real dates from TMDB only (the
 * client and key the app already uses), fetched when the segment is opened and cached:
 * - Movies: TMDB discover by your country's theatrical/limited release date (most popular first),
 *   each date read from the movie's release_dates for your country (not the earliest worldwide date).
 * - TV Shows: shows you watch (history) and your Library, plus well-known shows airing in the window
 *   (your country first; talk/news/soap/reality left out); every episode date comes from TMDB
 *   season details. Animation is left to the Anime calendar.
 * Nothing is estimated: entries without a full date are skipped.
 */
internal object CinemaReleases {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private const val TMDB = "https://api.themoviedb.org/3/"
    private val permits = Semaphore(8)
    const val MOVIE_KEY_PREFIX = "tmdbmovie:"

    private suspend fun get(endpoint: String, query: String, maxAgeMs: Long): String? {
        val key = TmdbSettingsRepository.effectiveApiKey().takeIf { it.isNotBlank() } ?: return null
        val url = "$TMDB$endpoint?api_key=$key&language=en-US$query"
        return AniDramaDiskCache.text("cal|tmdb|$endpoint|$query", maxAgeMs, survivesRefresh = true) { httpGetText(url) }
    }

    private fun img(p: String?) = p?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w342$it" }

    private fun entry(item: AniDramaItem, dateIso: String, episode: Int, label: String, premiere: Boolean) =
        AniDramaScheduleEntry(
            item = item, weekday = AniDramaTime.weekdayOfIso(dateIso) ?: 0, dateIso = dateIso, episode = episode,
            isPremiere = premiere, airEpochMs = AniDramaTime.localStartOfDayMs(dateIso) + 12 * 3_600_000L,
            network = null, timeLabel = null, episodeLabel = label,
            sortKey = AniDramaTime.localStartOfDayMs(dateIso) + episode,
        )

    /** Device country (e.g. "US"); TMDB release dates are per country, so the calendar uses yours. */
    private fun region(): String =
        runCatching { androidx.compose.ui.text.intl.Locale.current.region }.getOrNull()
            ?.uppercase()?.takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } } ?: "US"

    /** Your country's theatrical (or limited) release date for a movie, from TMDB release_dates. */
    private suspend fun regionalDate(id: Int, region: String): String? = permits.withPermit {
        runCatching {
            val text = get("movie/$id/release_dates", "", 3 * AniDramaDiskCache.DAY) ?: return@runCatching null
            val dates = json.decodeFromString<ReleaseDates>(text).results
                .firstOrNull { it.country == region }?.dates.orEmpty()
                .filter { it.type == 3 || it.type == 2 }
                .mapNotNull { it.date?.take(10)?.takeIf { d -> d.length == 10 } }
            dates.minOrNull()
        }.getOrNull()
    }

    suspend fun movies(startIso: String, days: Int): List<AniDramaScheduleEntry> = coroutineScope {
        val end = AniDramaTime.addDays(startIso, days - 1)
        val region = region()
        // Regional filter: theatrical (3) or limited (2) releases in your country inside the window.
        val found = (1..2).map { page ->
            async {
                permits.withPermit {
                    runCatching {
                        val text = get("discover/movie", "&sort_by=popularity.desc&include_adult=false&region=$region&with_release_type=2%7C3&release_date.gte=$startIso&release_date.lte=$end&page=$page", AniDramaDiskCache.DAY)
                            ?: return@runCatching emptyList()
                        json.decodeFromString<Page<Movie>>(text).results
                    }.getOrDefault(emptyList())
                }
            }
        }.awaitAll().flatten().distinctBy { it.id }
        found.map { m -> async { m to regionalDate(m.id, region) } }.awaitAll().mapNotNull { (m, regional) ->
            // Never show the earliest worldwide date as "your" release; skip if your country has none.
            val date = regional?.takeIf { it in startIso..end } ?: return@mapNotNull null
            val item = AniDramaItem(
                key = "$MOVIE_KEY_PREFIX${m.id}", title = m.title ?: return@mapNotNull null, poster = img(m.posterPath),
                backdrop = img(m.backdropPath), source = AniDramaSource.Tmdb(m.id), caption = "Release",
                year = date.take(4), matchIds = setOf("tmdb:${m.id}"),
            )
            entry(item, date, 0, "Movie release", premiere = true)
        }
    }

    suspend fun shows(startIso: String, days: Int): List<AniDramaScheduleEntry> = coroutineScope {
        val end = AniDramaTime.addDays(startIso, days - 1)
        val region = region()
        // 1) shows you actually watch (history incl. Trakt/Simkl sync), most recent first, then your Library
        val watchedIds = com.nuvio.app.features.watched.WatchedRepository.uiState.value.items
            .filter { it.season != null && !it.id.startsWith("anilist:") && !it.id.startsWith("mal:") && !it.id.startsWith("kitsu:") }
            .sortedByDescending { it.markedAtEpochMs }.map { it.id }.distinct().take(40)
        val libraryIds = LibraryRepository.uiState.value.items.filter { it.type == "series" }.map { it.id }.take(40)
        val mine = (watchedIds + libraryIds).distinct()
            .map { id -> async { permits.withPermit { runCatching { TmdbService.ensureTmdbId(id, "tv") }.getOrNull() } } }
            .awaitAll().filterNotNull().mapNotNull { it.toIntOrNull() }
        // 2) well-known shows airing in the window: your country first, then big international ones.
        //    Talk, news, soaps and reality are left out (daily episodes crowd the calendar); anime has its own tab.
        val noise = "16,10763,10764,10766,10767"
        suspend fun discover(extra: String, page: Int) = permits.withPermit {
            runCatching {
                get("discover/tv", "&sort_by=popularity.desc&without_genres=$noise&air_date.gte=$startIso&air_date.lte=$end$extra&page=$page", AniDramaDiskCache.DAY)
                    ?.let { json.decodeFromString<Page<Show>>(it).results.map { s -> s.id } }.orEmpty()
            }.getOrDefault(emptyList())
        }
        val local = (1..3).map { p -> async { discover("&with_origin_country=$region&vote_count.gte=20", p) } }
        val global = (1..2).map { p -> async { discover("&vote_count.gte=200", p) } }
        val popular = (local + global).awaitAll().flatten()
        (mine + popular).distinct().take(90).map { id ->
            async { runCatching { showEntries(id, startIso, end) }.getOrDefault(emptyList()) }
        }.awaitAll().flatten()
    }

    private suspend fun showEntries(id: Int, start: String, end: String): List<AniDramaScheduleEntry> {
        val tv = json.decodeFromString<ShowDetails>(permits.withPermit { get("tv/$id", "", AniDramaDiskCache.DAY) } ?: return emptyList())
        if (tv.genres.any { it.id == 16 }) return emptyList()
        // seasons that can have episodes in the window: the last and next aired seasons
        val seasons = listOfNotNull(tv.lastEpisode?.seasonNumber, tv.nextEpisode?.seasonNumber).distinct()
        val item = AniDramaItem(
            key = "tmdb:$id", title = tv.name ?: return emptyList(), poster = img(tv.posterPath), backdrop = img(tv.backdropPath),
            source = AniDramaSource.Tmdb(id), matchIds = setOf("tmdb:$id"),
        )
        return seasons.flatMap { n ->
            val season = json.decodeFromString<Season>(permits.withPermit { get("tv/$id/season/$n", "", AniDramaDiskCache.DAY) } ?: return@flatMap emptyList())
            season.episodes.mapNotNull { e ->
                val date = e.airDate?.takeIf { it.length == 10 && it in start..end } ?: return@mapNotNull null
                entry(
                    item.copy(caption = "S${n} E${e.episodeNumber}"),
                    date, e.episodeNumber, "S${n} E${e.episodeNumber}", premiere = e.episodeNumber == 1,
                )
            }
        }
    }

    @Serializable private data class Page<T>(val results: List<T> = emptyList())
    @Serializable private data class Movie(
        val id: Int,
        val title: String? = null,
        @SerialName("release_date") val releaseDate: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
        @SerialName("backdrop_path") val backdropPath: String? = null,
    )
    @Serializable private data class ReleaseDates(val results: List<CountryDates> = emptyList())
    @Serializable private data class CountryDates(
        @SerialName("iso_3166_1") val country: String = "",
        @SerialName("release_dates") val dates: List<DatedRelease> = emptyList(),
    )
    @Serializable private data class DatedRelease(val type: Int = 0, @SerialName("release_date") val date: String? = null)
    @Serializable private data class Show(val id: Int)
    @Serializable private data class Genre(val id: Int = 0)
    @Serializable private data class EpisodeRef(@SerialName("season_number") val seasonNumber: Int? = null)
    @Serializable private data class ShowDetails(
        val name: String? = null,
        val genres: List<Genre> = emptyList(),
        @SerialName("poster_path") val posterPath: String? = null,
        @SerialName("backdrop_path") val backdropPath: String? = null,
        @SerialName("last_episode_to_air") val lastEpisode: EpisodeRef? = null,
        @SerialName("next_episode_to_air") val nextEpisode: EpisodeRef? = null,
    )
    @Serializable private data class Season(val episodes: List<Episode> = emptyList())
    @Serializable private data class Episode(
        @SerialName("episode_number") val episodeNumber: Int = 0,
        @SerialName("air_date") val airDate: String? = null,
    )
}
