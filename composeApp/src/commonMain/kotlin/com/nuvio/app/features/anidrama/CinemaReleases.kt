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
 *   season details. Anime and Asian dramas have their own calendars; Western cartoons stay here.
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

    /** Your country (Settings › Streaming services, else the phone's); release dates are per country. */
    private fun region(): String = com.nuvio.app.mugi.MugiServices.region()

    /** Which releases the Movies / TV calendar shows. */
    enum class Kind(val label: String) { ALL("All releases"), THEATRICAL("In theaters"), DIGITAL("Digital / streaming"), TV("TV networks"), STREAMING("Streaming") }

    /** Networks that are streaming services (from the show's own TMDB network list). */
    private val streamingNetworks = setOf(
        "netflix", "hulu", "disney+", "prime video", "amazon", "amazon prime video", "apple tv+", "apple tv", "max", "hbo max",
        "peacock", "paramount+", "paramount plus", "crunchyroll", "youtube premium", "starz", "mgm+", "amc+", "shudder",
        "britbox", "acorn tv", "tubi", "the roku channel", "pluto tv", "freevee", "crave", "stan", "binge", "now", "viaplay",
    )

    /** Your country's theatrical (or limited) release date for a movie, from TMDB release_dates. */
    private suspend fun regionalDate(id: Int, region: String, types: Set<Int> = setOf(2, 3)): String? = permits.withPermit {
        runCatching {
            val text = get("movie/$id/release_dates", "", 3 * AniDramaDiskCache.DAY) ?: return@runCatching null
            val dates = json.decodeFromString<ReleaseDates>(text).results
                .firstOrNull { it.country == region }?.dates.orEmpty()
                .filter { it.type in types }
                .mapNotNull { it.date?.take(10)?.takeIf { d -> d.length == 10 } }
            dates.minOrNull()
        }.getOrNull()
    }

    suspend fun movies(startIso: String, days: Int, kind: Kind = Kind.ALL): List<AniDramaScheduleEntry> = coroutineScope {
        val end = AniDramaTime.addDays(startIso, days - 1)
        val region = region()
        val services = com.nuvio.app.mugi.MugiServices.selected.value
        // Picked services: only digital releases of titles that already stream on them (never guessed)
        val theatrical = services.isEmpty() && kind != Kind.DIGITAL && kind != Kind.STREAMING
        val digital = kind == Kind.ALL || kind == Kind.DIGITAL || kind == Kind.STREAMING || services.isNotEmpty()
        suspend fun discover(types: String) = (1..2).map { page ->
            async {
                permits.withPermit {
                    runCatching {
                        val text = get("discover/movie", "&sort_by=popularity.desc&include_adult=false&region=$region&with_release_type=$types&release_date.gte=$startIso&release_date.lte=$end&page=$page", AniDramaDiskCache.DAY)
                            ?: return@runCatching emptyList()
                        json.decodeFromString<Page<Movie>>(text).results
                    }.getOrDefault(emptyList())
                }
            }
        }.awaitAll().flatten().distinctBy { it.id }
        val out = ArrayList<AniDramaScheduleEntry>()
        fun item(m: Movie, date: String) = AniDramaItem(
            key = "$MOVIE_KEY_PREFIX${m.id}", title = m.title ?: "", poster = img(m.posterPath),
            backdrop = img(m.backdropPath), source = AniDramaSource.Tmdb(m.id), caption = "Release",
            year = date.take(4), matchIds = setOf("tmdb:${m.id}"),
        )
        if (theatrical) {
            // theatrical (3) or limited (2) in your country; never the earliest worldwide date
            val found = discover("2%7C3")
            found.map { m -> async { m to regionalDate(m.id, region) } }.awaitAll().forEach { (m, d) ->
                val date = d?.takeIf { it in startIso..end } ?: return@forEach
                if (m.title != null) out += entry(item(m, date), date, 0, "In theaters", premiere = true)
            }
        }
        if (digital) {
            // digital (4) release dates in your country, from TMDB
            val found = discover("4")
            val names = com.nuvio.app.mugi.MugiServices.known.value
            found.map { m ->
                async {
                    val d = regionalDate(m.id, region, setOf(4))
                    val on = if (services.isEmpty()) emptySet() else permits.withPermit {
                        com.nuvio.app.mugi.MugiServices.streamingIds("movie", m.id)
                    }
                    Triple(m, d, on)
                }
            }.awaitAll().forEach { (m, d, on) ->
                val date = d?.takeIf { it in startIso..end } ?: return@forEach
                if (m.title == null) return@forEach
                if (services.isNotEmpty()) {
                    val match = on.intersect(services)
                    if (match.isEmpty()) return@forEach
                    val service = match.mapNotNull { names[it]?.name }.firstOrNull()
                    out += entry(item(m, date), date, 0, "Digital release" + (service?.let { " · on $it now" } ?: ""), premiere = true)
                } else {
                    out += entry(item(m, date), date, 0, "Digital release", premiere = false)
                }
            }
        }
        out.distinctBy { it.item.key + it.dateIso }
    }

    suspend fun shows(startIso: String, days: Int, kind: Kind = Kind.ALL): List<AniDramaScheduleEntry> = coroutineScope {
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
        val noise = "10763,10764,10766,10767" // animation is allowed: the shared rule keeps cartoons, drops anime

        suspend fun discover(extra: String, page: Int) = permits.withPermit {
            runCatching {
                get("discover/tv", "&sort_by=popularity.desc&without_genres=$noise&air_date.gte=$startIso&air_date.lte=$end$extra&page=$page", AniDramaDiskCache.DAY)
                    ?.let { json.decodeFromString<Page<Show>>(it).results.map { s -> s.id } }.orEmpty()
            }.getOrDefault(emptyList())
        }
        val local = (1..3).map { p -> async { discover("&with_origin_country=$region&vote_count.gte=20", p) } }
        val global = (1..2).map { p -> async { discover("&vote_count.gte=200", p) } }
        val popular = (local + global).awaitAll().flatten()
        val services = com.nuvio.app.mugi.MugiServices.selected.value
        (mine + popular).distinct().take(90).map { id ->
            async { runCatching { showEntries(id, startIso, end, kind, services) }.getOrDefault(emptyList()) }
        }.awaitAll().flatten()
    }

    private suspend fun showEntries(id: Int, start: String, end: String, kind: Kind = Kind.ALL, services: Set<Int> = emptySet()): List<AniDramaScheduleEntry> {
        val tv = json.decodeFromString<ShowDetails>(permits.withPermit { get("tv/$id", "", AniDramaDiskCache.DAY) } ?: return emptyList())
        // TV Shows only: anime and Asian dramas have their own calendars (one shared rule, MediaClassifier)
        if (MediaClassifier.classifyTv(tv.originCountry, tv.originalLanguage, tv.genres.map { it.id }) != MediaClass.TV) return emptyList()
        // TV network vs streaming service, from the show's own network list
        val network = tv.networks.firstOrNull()?.name
        val isStreaming = tv.networks.any { it.name.lowercase() in streamingNetworks }
        if (kind == Kind.TV && isStreaming) return emptyList()
        if (kind == Kind.STREAMING && !isStreaming) return emptyList()
        // picked services: only shows streaming on them in your country right now (TMDB / JustWatch)
        var serviceName: String? = null
        if (services.isNotEmpty()) {
            val on = permits.withPermit { com.nuvio.app.mugi.MugiServices.streamingIds("series", id) }.intersect(services)
            if (on.isEmpty()) return emptyList()
            serviceName = on.mapNotNull { com.nuvio.app.mugi.MugiServices.known.value[it]?.name }.firstOrNull()
        }
        val where = serviceName ?: network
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
                    date, e.episodeNumber, "S${n} E${e.episodeNumber}" + (where?.let { " · $it" } ?: ""), premiere = e.episodeNumber == 1,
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
    @Serializable private data class Network(val name: String = "")
    @Serializable private data class ShowDetails(
        val name: String? = null,
        val networks: List<Network> = emptyList(),
        val genres: List<Genre> = emptyList(),
        @SerialName("poster_path") val posterPath: String? = null,
        @SerialName("backdrop_path") val backdropPath: String? = null,
        @SerialName("last_episode_to_air") val lastEpisode: EpisodeRef? = null,
        @SerialName("next_episode_to_air") val nextEpisode: EpisodeRef? = null,
        @SerialName("origin_country") val originCountry: List<String> = emptyList(),
        @SerialName("original_language") val originalLanguage: String? = null,
    )
    @Serializable private data class Season(val episodes: List<Episode> = emptyList())
    @Serializable private data class Episode(
        @SerialName("episode_number") val episodeNumber: Int = 0,
        @SerialName("air_date") val airDate: String? = null,
    )
}
