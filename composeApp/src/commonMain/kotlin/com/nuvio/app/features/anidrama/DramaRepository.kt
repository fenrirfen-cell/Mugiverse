package com.nuvio.app.features.anidrama

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import com.nuvio.app.features.tmdb.buildTmdbUrl
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

/** K-, C- and J-drama side of the Ani-drama tab, from TMDB (filtered by country and language). */
internal object DramaRepository {
    private val log = Logger.withTag("AniDramaDrama")
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private const val POSTER = "https://image.tmdb.org/t/p/w500"
    private const val BACKDROP = "https://image.tmdb.org/t/p/w780"

    /** Animation, news, reality and talk shows are left out so the lists stay dramas. */
    private const val EXCLUDED_GENRES = "16,10763,10764,10767"

    private val pageCache = HashMap<String, AniDramaPage>()
    private val genreNames = HashMap<String, Map<Int, String>>()
    private val keywordIds = HashMap<String, Int?>()
    private val detailCache = HashMap<Int, TvDetails>()
    // Dec 17 (dramas slow to load): the week and month shelves load at the same time and ask for the same shows.
    // One download per show / season is shared by everyone asking, and the caches are only touched under this lock.
    private val sharedMutex = Mutex()
    private val detailsInFlight = HashMap<Int, kotlinx.coroutines.Deferred<TvDetails?>>()
    private val seasonsInFlight = HashMap<String, kotlinx.coroutines.Deferred<List<Episode>>>()
    private val sharedScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    private val airingMutex = Mutex()
    private val airingCache = HashMap<AniDramaRegion, List<TvDetails>>()

    /** Fenrir: forget the lists and airing details so the next load fetches them fresh. */
    fun clearLists() {
        pageCache.clear()
        detailCache.clear()
        airingCache.clear()
        latestCache.clear()
        scheduleCache.clear()
        seasonCache.clear()
    }

    data class Filter(
        val chip: DramaChip,
        val genreId: Int? = null,
        val keywordId: Int? = null,
        val networkId: Int? = null,
        /** Genres / Networks: newest premiere first instead of most popular. */
        val newest: Boolean = false,
    )

    private val AniDramaRegion.country: String
        get() = when (this) {
            AniDramaRegion.KDrama -> "KR"
            AniDramaRegion.CDrama -> "CN"
            AniDramaRegion.JDrama -> "JP"
            AniDramaRegion.Anime -> "JP"
        }

    private val AniDramaRegion.languageCode: String
        get() = when (this) {
            AniDramaRegion.KDrama -> "ko"
            AniDramaRegion.CDrama -> "zh"
            AniDramaRegion.JDrama -> "ja"
            AniDramaRegion.Anime -> "ja"
        }

    /** Extra "genres" that TMDB only has as keywords (it has no Romance genre for TV). */
    private fun keywordGenres(region: AniDramaRegion): List<Pair<String, List<String>>> = buildList {
        add("Romance" to listOf("romance"))
        add("Historical" to listOf("historical drama", "period drama", "costume drama"))
        add("School" to listOf("high school", "school life"))
        if (region == AniDramaRegion.CDrama) {
            add("Wuxia" to listOf("wuxia"))
            add("Xianxia" to listOf("xianxia"))
        }
        if (region == AniDramaRegion.KDrama) add("Revenge" to listOf("revenge"))
    }

    private fun language(): String = TmdbSettingsRepository.snapshot().language.ifBlank { "en" }

    private fun apiKey(): String = TmdbSettingsRepository.effectiveApiKey()

    suspend fun page(region: AniDramaRegion, filter: Filter, page: Int): AniDramaPage? {
        val cacheKey = "$region|$filter|$page|${language()}"
        sharedMutex.withLock { pageCache[cacheKey] }?.let { return it }
        val today = AniDramaTime.todayIso()
        val query = linkedMapOf(
            "language" to language(),
            "page" to page.toString(),
            "include_adult" to "false",
            "with_origin_country" to region.country,
            "with_original_language" to region.languageCode,
            "without_genres" to EXCLUDED_GENRES,
            "sort_by" to "popularity.desc",
        )
        when (filter.chip) {
            DramaChip.AiringNow, DramaChip.Calendar -> {
                query["air_date.gte"] = AniDramaTime.addDays(today, -7)
                query["air_date.lte"] = AniDramaTime.addDays(today, 7)
            }
            DramaChip.New -> {
                // Since the 1st of last month, newest premiere first.
                query["first_air_date.gte"] = startOfMonthOffset(today, -1)
                query["first_air_date.lte"] = today
                query["sort_by"] = "first_air_date.desc"
            }
            DramaChip.Upcoming -> {
                // From tomorrow to the end of the third month ahead, soonest first.
                query["first_air_date.gte"] = AniDramaTime.addDays(today, 1)
                query["first_air_date.lte"] = AniDramaTime.addDays(startOfMonthOffset(today, 4), -1)
                query["sort_by"] = "first_air_date.asc"
            }
            DramaChip.Popular -> Unit
            DramaChip.TopRated -> {
                query["sort_by"] = "vote_average.desc"
                query["vote_count.gte"] = if (region == AniDramaRegion.KDrama) "150" else "60"
            }
            DramaChip.Genres -> {
                filter.genreId?.let { query["with_genres"] = it.toString() }
                filter.keywordId?.let { query["with_keywords"] = it.toString() }
            }
            DramaChip.Networks -> filter.networkId?.let { query["with_networks"] = it.toString() }
        }
        val newestBrowse = filter.newest && (filter.chip == DramaChip.Genres || filter.chip == DramaChip.Networks)
        if (newestBrowse) {
            query["sort_by"] = "first_air_date.desc"
            query["first_air_date.lte"] = today
        }
        val response = fetch<DiscoverResponse>("discover/tv", query) ?: return null
        val names = genreNames(region)
        val dateSorted = filter.chip == DramaChip.New || filter.chip == DramaChip.Upcoming || newestBrowse
        val ranked = filter.chip == DramaChip.Popular || filter.chip == DramaChip.TopRated
        // Sorting by date alone pulls in tiny listings; skip ones without a poster.
        val results = if (dateSorted) response.results.filter { it.posterPath != null } else response.results
        val items = response.results.mapIndexedNotNull { index, show ->
            if (show !in results) return@mapIndexedNotNull null
            val date = show.firstAirDate?.takeIf { it.length >= 10 }
            show.toItem(
                caption = if (dateSorted) date?.let(AniDramaSections::dateCaption) else show.firstAirDate?.take(4),
                genreNames = show.genreIds.mapNotNull { names[it] },
            ).copy(
                groupDate = if (dateSorted) date else null,
                rank = if (ranked) (page - 1) * 20 + index + 1 else null,
            )
        }
        val result = AniDramaPage(items, hasMore = response.page < response.totalPages)
        sharedMutex.withLock { pageCache[cacheKey] = result }
        return result
    }

    /**
     * MugiVerse Ani-Drama search: TV shows matching [text] that are Korean, Chinese or Japanese
     * live-action dramas (animation, news, reality and talk shows left out), by region.
     */
    suspend fun search(text: String): Map<AniDramaRegion, List<AniDramaItem>>? {
        val response = fetch<DiscoverResponse>(
            "search/tv",
            mapOf("language" to language(), "query" to text, "include_adult" to "false", "page" to "1"),
        ) ?: return null
        val excluded = EXCLUDED_GENRES.split(",").mapNotNull { it.toIntOrNull() }.toSet()
        val names = genreNames(AniDramaRegion.KDrama)
        // the shared rule (MediaClassifier); search results here are dramas only, never anime
        fun regionOf(show: TvResult): AniDramaRegion? =
            MediaClassifier.classifyTv(show.originCountry, show.originalLanguage, show.genreIds)
                .takeIf { it.isDrama }?.aniDramaRegion
        return response.results
            .filter { show -> show.genreIds.none { it in excluded } && show.posterPath != null }
            .mapNotNull { show -> regionOf(show)?.let { it to show } }
            .groupBy({ it.first }, { (_, show) -> show.toItem(caption = show.firstAirDate?.take(4), genreNames = show.genreIds.mapNotNull { names[it] }) })
    }

    /** The 1st of the month [months] months from [iso]'s month (negative = back), yyyy-MM-dd. */
    private fun startOfMonthOffset(iso: String, months: Int): String {
        val year = iso.take(4).toInt()
        val month = iso.substring(5, 7).toInt() - 1 + months
        val y = year + month.floorDiv(12)
        val m = month.mod(12) + 1
        return AniDramaTime.firstOfMonth(y, m)
    }

    private val latestMutex = Mutex()
    private val latestCache = HashMap<String, AniDramaPage>()

    /**
     * Shows that aired an episode in the last three weeks, newest episode first, each with its
     * latest episode number and date (for This week / Last week / Earlier).
     */
    suspend fun airingLatest(region: AniDramaRegion): AniDramaPage? = latestMutex.withLock {
        val today = AniDramaTime.todayIso()
        val cacheKey = "$region|$today|${language()}"
        latestCache[cacheKey]?.let { return@withLock it }
        val query = linkedMapOf(
            "language" to language(),
            "include_adult" to "false",
            "with_origin_country" to region.country,
            "with_original_language" to region.languageCode,
            "without_genres" to EXCLUDED_GENRES,
            "sort_by" to "popularity.desc",
            "air_date.gte" to AniDramaTime.addDays(today, -21),
            "air_date.lte" to today,
        )
        val pages = coroutineScope {
            (1..3).map { number -> async { fetch<DiscoverResponse>("discover/tv", query + ("page" to "$number")) } }.awaitAll()
        }
        if (pages.all { it == null }) return@withLock null
        // owner Dec 20 (K-Drama slower than Anime): anime comes from one AniList request; dramas need a TMDB details
        // call per show, so ask more at once (as the schedule does) and only for the 45 most popular
        val ids = pages.flatMap { it?.results.orEmpty() }.map { it.id }.distinct().take(45)
        val permits = Semaphore(14)
        val shows = coroutineScope {
            ids.map { id -> async { permits.withPermit { details(id) } } }.awaitAll()
        }.filterNotNull()
        val items = shows.mapNotNull { show ->
            val last = show.lastEpisode ?: return@mapNotNull null
            val date = last.airDate?.takeIf { it.length >= 10 && it <= today } ?: return@mapNotNull null
            show.toItem(
                badge = show.networks.firstOrNull()?.name,
                caption = "EP ${last.episodeNumber} · ${AniDramaTime.shortDayLabel(date)}",
            ).copy(groupDate = date)
        }.sortedByDescending { it.groupDate }
        val result = AniDramaPage(items, hasMore = false)
        if (items.isNotEmpty()) latestCache[cacheKey] = result
        result
    }

    /** TMDB TV genres (minus excluded ones) plus keyword-based ones like Romance. Keyword ids are negative. */
    suspend fun genres(region: AniDramaRegion): List<AniDramaNamedId> {
        val base = genreNames(region)
            .filterKeys { it.toString() !in EXCLUDED_GENRES.split(',') && it != 10762 && it != 10766 }
            .map { (id, name) -> AniDramaNamedId(id, name) }
        val extras = coroutineScope {
            keywordGenres(region).map { (label, candidates) ->
                async { keywordId(candidates)?.let { AniDramaNamedId(-it, label) } }
            }.awaitAll().filterNotNull()
        }
        return (extras + base).distinctBy { it.name.lowercase() }
    }

    /** Networks of the shows airing now, most common first. */
    suspend fun networks(region: AniDramaRegion): List<AniDramaNamedId> =
        airingDetails(region)
            .flatMap { it.networks }
            .groupBy { it.id }
            .entries
            .sortedByDescending { it.value.size }
            .take(14)
            .map { (id, list) -> AniDramaNamedId(id, list.first().name) }

    /** Episodes airing this week (Monday to Sunday). */
    suspend fun weekSchedule(region: AniDramaRegion): List<AniDramaScheduleEntry> =
        schedule(region, AniDramaTime.mondayOfThisWeek(), 7)

    // r734 handoff p.2: no single lock around whole schedule loads any more. Before, "Released today" (week) waited
    // behind the month load (up to 70 shows + their seasons) and the Calendar. Now each range loads on its own;
    // the same range asked twice shares one load, and a finished range is kept (with its time) for later visits.
    private val scheduleMutex = Mutex()
    private val scheduleCache = HashMap<String, List<AniDramaScheduleEntry>>()
    private val scheduleCachedAt = HashMap<String, Long>()
    private val scheduleInFlight = HashMap<String, kotlinx.coroutines.Deferred<List<AniDramaScheduleEntry>>>()
    private const val SCHEDULE_FRESH_MS = 30 * 60 * 1000L

    private fun scheduleKey(region: AniDramaRegion, startIso: String, days: Int) = "$region|$startIso|$days|${language()}"

    /** The last loaded entries for this range (possibly older than [SCHEDULE_FRESH_MS]), shown while refreshing. */
    fun cachedSchedule(region: AniDramaRegion, startIso: String, days: Int): List<AniDramaScheduleEntry>? =
        scheduleCache[scheduleKey(region, startIso, days)]

    suspend fun schedule(region: AniDramaRegion, startIso: String, days: Int): List<AniDramaScheduleEntry> {
        val cacheKey = scheduleKey(region, startIso, days)
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        val job = scheduleMutex.withLock {
            val cached = scheduleCache[cacheKey]
            if (cached != null && now - (scheduleCachedAt[cacheKey] ?: 0L) < SCHEDULE_FRESH_MS) return cached
            scheduleInFlight[cacheKey] ?: kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
                .async { loadSchedule(region, startIso, days) }
                .also { scheduleInFlight[cacheKey] = it }
        }
        val entries = try { job.await() } finally { scheduleMutex.withLock { if (scheduleInFlight[cacheKey] === job) scheduleInFlight.remove(cacheKey) } }
        if (entries.isNotEmpty()) scheduleMutex.withLock {
            scheduleCache[cacheKey] = entries
            scheduleCachedAt[cacheKey] = kotlin.time.Clock.System.now().toEpochMilliseconds()
        }
        return entries.ifEmpty { scheduleCache[cacheKey] ?: entries }
    }
    private val seasonCache = HashMap<String, List<Episode>>()

    /**
     * Episodes over [days] days from [startIso]: every show with an episode in that range (most
     * popular first) plus shows premiering in it, with dates from each show's season list.
     */
    private suspend fun loadSchedule(region: AniDramaRegion, startIso: String, days: Int): List<AniDramaScheduleEntry> =
        run {
            val startDay = AniDramaTime.epochDay(startIso) ?: return@run emptyList()
            val endIso = AniDramaTime.addDays(startIso, days - 1)
            val base = linkedMapOf(
                "language" to language(),
                "include_adult" to "false",
                "with_origin_country" to region.country,
                "with_original_language" to region.languageCode,
                "without_genres" to EXCLUDED_GENRES,
                "sort_by" to "popularity.desc",
            )
            // r736 (first visit to K-Drama was slow): the five discover pages load together, not one after another
            val (airingIds, premiereIds) = coroutineScope {
                val airing = (1..3).map { page ->
                    async {
                        fetch<DiscoverResponse>(
                            "discover/tv",
                            base + mapOf("page" to "$page", "air_date.gte" to startIso, "air_date.lte" to endIso),
                        )?.results.orEmpty()
                    }
                }
                val premieres = (1..2).map { page ->
                    async {
                        fetch<DiscoverResponse>(
                            "discover/tv",
                            base + mapOf("page" to "$page", "first_air_date.gte" to startIso, "first_air_date.lte" to endIso),
                        )?.results.orEmpty()
                    }
                }
                airing.awaitAll().flatten().map { it.id } to premieres.awaitAll().flatten().map { it.id }
            }
            val ids = (airingIds + premiereIds).distinct().take(70)
            // owner Dec 18: more shows at once (TMDB allows far more; each answer is small)
            val permits = Semaphore(14)
            val shows = coroutineScope {
                ids.map { id -> async { permits.withPermit { details(id) } } }.awaitAll()
            }.filterNotNull()
            val entries = coroutineScope {
                shows.map { show ->
                    async {
                        if (!mayAirInRange(show.lastEpisode?.airDate, show.nextEpisode?.airDate, startIso, endIso)) return@async emptyList()
                        permits.withPermit {
                            val seasons = listOfNotNull(show.lastEpisode?.seasonNumber, show.nextEpisode?.seasonNumber)
                                .ifEmpty { listOf(1) }
                                .distinct()
                            seasons.flatMap { season -> seasonEpisodes(show.id, season) }
                                .mapNotNull { episode -> show.entryFor(episode, startDay, days) }
                        }
                    }
                }.awaitAll().flatten()
            }
            entries
        }

    /** Shows premiering in the next 90 days (most talked-about first), soonest date first. */
    suspend fun comingSoon(region: AniDramaRegion): List<AniDramaItem> {
        val today = AniDramaTime.todayIso()
        val query = linkedMapOf(
            "language" to language(),
            "include_adult" to "false",
            "with_origin_country" to region.country,
            "with_original_language" to region.languageCode,
            "without_genres" to EXCLUDED_GENRES,
            "sort_by" to "popularity.desc",
            "first_air_date.gte" to AniDramaTime.addDays(today, 1),
            "first_air_date.lte" to AniDramaTime.addDays(today, 90),
        )
        val (shows, names) = coroutineScope {
            val pages = (1..2).map { page -> async { fetch<DiscoverResponse>("discover/tv", query + ("page" to "$page"))?.results.orEmpty() } }
            val names = async { genreNames(region) }
            pages.awaitAll().flatten().distinctBy { it.id } to names.await()
        }
        return shows
            .filter { !it.firstAirDate.isNullOrBlank() }
            .sortedBy { it.firstAirDate }
            .map { show ->
                show.toItem(
                    caption = "Starts ${AniDramaTime.shortDayLabel(show.firstAirDate!!)}",
                    genreNames = show.genreIds.mapNotNull { names[it] },
                )
            }
    }

    /** The next episode (number, local noon of its air date in epoch ms) of a show, or null. */
    suspend fun nextEpisode(tmdbId: Int): Pair<Int, Long>? {
        sharedMutex.withLock { detailCache.remove(tmdbId) }
        val next = details(tmdbId)?.nextEpisode ?: return null
        val date = next.airDate ?: return null
        return next.episodeNumber to (AniDramaTime.localStartOfDayMs(date) + NOON_MS)
    }

    private const val NOON_MS = 12 * 60 * 60 * 1000L

    private fun TvDetails.entryFor(episode: Episode, startDay: Long, days: Int): AniDramaScheduleEntry? {
        val date = episode.airDate ?: return null
        val day = AniDramaTime.epochDay(date) ?: return null
        val offset = (day - startDay).toInt()
        if (offset !in 0 until days) return null
        val network = networks.firstOrNull()?.name
        val premiere = episode.episodeNumber == 1
        // r736: an older episode dated in this range while a newer one already aired before it = a rerun / re-air listing
        val rerun = isRerun(episode.seasonNumber, episode.episodeNumber, date, lastEpisode?.seasonNumber, lastEpisode?.episodeNumber, lastEpisode?.airDate)
        val item = toItem(
            badge = network,
            caption = (if (rerun) "Rerun · " else "") + "EP ${episode.episodeNumber} · ${AniDramaTime.weekdayShort[AniDramaTime.weekdayOfEpochDay(day)]}",
        )
        return AniDramaScheduleEntry(
            item = item,
            weekday = AniDramaTime.weekdayOfEpochDay(day),
            dateIso = date,
            episode = episode.episodeNumber,
            isPremiere = premiere && !rerun,
            rerun = rerun,
            airEpochMs = AniDramaTime.localStartOfDayMs(date) + NOON_MS,
            network = network,
            timeLabel = null,
            episodeLabel = listOfNotNull(
                if (rerun) "Rerun" else if (premiere) "Premiere" else null,
                "EP ${episode.episodeNumber}",
                network,
                genres.firstOrNull()?.name,
            ).joinToString(" · "),
            sortKey = day * 1000 + (1000 - (popularity ?: 0.0).coerceAtMost(999.0).roundToInt()),
            genres = genres.map { it.name },
        )
    }

    /**
     * Pure (unit-tested): this episode is a rerun when the show's newest aired episode is a later one (later season, or
     * a later number in the same season) that aired BEFORE this episode's date.
     */
    internal fun isRerun(season: Int, episode: Int, dateIso: String, lastSeason: Int?, lastEpisode: Int?, lastDateIso: String?): Boolean {
        if (lastSeason == null || lastEpisode == null || lastDateIso.isNullOrBlank()) return false
        val later = lastSeason > season || (lastSeason == season && lastEpisode > episode)
        return later && lastDateIso < dateIso
    }

    private suspend fun seasonEpisodes(showId: Int, season: Int): List<Episode> {
        val key = "$showId/$season"
        val job = sharedMutex.withLock {
            seasonCache[key]?.let { return it }
            seasonsInFlight[key] ?: sharedScope.async {
                // owner Dec 18 (dramas still slow): a season's episode list (air dates are set ahead) is kept for a day
                fetch<SeasonDetails>("tv/$showId/season/$season", mapOf("language" to language()), AniDramaDiskCache.DAY)?.episodes.orEmpty()
            }.also { seasonsInFlight[key] = it }
        }
        val episodes = try { job.await() } finally { sharedMutex.withLock { if (seasonsInFlight[key] === job) seasonsInFlight.remove(key) } }
        if (episodes.isNotEmpty()) sharedMutex.withLock { seasonCache[key] = episodes }
        return episodes
    }

    /**
     * Pure (unit-tested): false when the show's last aired and next episode dates prove that none of its episodes falls
     * between [startIso] and [endIso] (it ended before the range, or its next episode is after it with nothing aired in
     * it), so its season list doesn't need downloading for that range.
     */
    internal fun mayAirInRange(lastAirIso: String?, nextAirIso: String?, startIso: String, endIso: String): Boolean {
        val last = lastAirIso?.takeIf { it.length >= 10 }
        val next = nextAirIso?.takeIf { it.length >= 10 }
        if (last == null && next == null) return true
        if (last != null && last >= startIso) return true
        if (next != null && next <= endIso) return true
        return false
    }

    /** Details (network, episodes) for the ~60 most popular shows airing around this week. */
    private suspend fun airingDetails(region: AniDramaRegion): List<TvDetails> = airingMutex.withLock {
        airingCache[region]?.let { return@withLock it }
        val ids = coroutineScope {
            (1..3).map { pageNumber -> async { page(region, Filter(DramaChip.AiringNow), pageNumber)?.items.orEmpty() } }.awaitAll().flatten()
        }.mapNotNull { (it.source as? AniDramaSource.Tmdb)?.tmdbId }.distinct()
        val permits = Semaphore(6)
        val details = coroutineScope {
            ids.map { id -> async { permits.withPermit { details(id) } } }.awaitAll()
        }.filterNotNull()
        if (details.isNotEmpty()) airingCache[region] = details
        details
    }

    @Serializable
    private data class OriginInfo(
        @SerialName("origin_country") val originCountry: List<String> = emptyList(),
        @SerialName("original_language") val originalLanguage: String? = null,
        val genres: List<Named> = emptyList(),
    )

    @Serializable
    private data class FindResult(
        @SerialName("tv_results") val tvResults: List<FindTv> = emptyList(),
        @SerialName("movie_results") val movieResults: List<FindTv> = emptyList(),
    )

    @Serializable
    private data class MovieOrigin(
        @SerialName("origin_country") val originCountry: List<String> = emptyList(),
        @SerialName("production_countries") val production: List<Country> = emptyList(),
        @SerialName("original_language") val originalLanguage: String? = null,
        val genres: List<Named> = emptyList(),
    )

    @Serializable
    private data class Country(@SerialName("iso_3166_1") val code: String = "")

    @Serializable
    private data class FindTv(val id: Int)

    private val regionCache = mutableMapOf<String, AniDramaRegion?>()
    private val filmCache = mutableMapOf<String, Boolean?>()

    /**
     * Is this film an anime film (Japanese animation)? Takes a TMDB movie id or an IMDb id. Null when it can't be told
     * (offline, no data). Uses the movie's origin country, else its production countries.
     */
    suspend fun isAnimeFilm(tmdbId: Int?, imdbId: String?): Boolean? {
        val cacheKey = tmdbId?.let { "movie:$it" } ?: imdbId ?: return null
        if (filmCache.containsKey(cacheKey)) return filmCache[cacheKey]
        val id = tmdbId ?: imdbId?.takeIf { it.startsWith("tt") }?.let { imdb ->
            fetch<FindResult>("find/$imdb", mapOf("external_source" to "imdb_id"))?.movieResults?.firstOrNull()?.id
        } ?: return null
        val info = fetch<MovieOrigin>("movie/$id", mapOf("language" to "en-US")) ?: return null
        val countries = info.originCountry.ifEmpty { info.production.map { it.code } }
        val result = MediaClassifier.isAnimeFilm(countries, info.originalLanguage, info.genres.map { it.id })
        filmCache[cacheKey] = result
        return result
    }

    /**
     * Which Ani-Drama shelf a TV show belongs to, from TMDB's country and language: Anime
     * (Japanese animation), K-, C- or J-drama, or null for everything else. Takes a TMDB id, or an
     * IMDb id when that's all a saved show has. Null when it can't be told (no data, offline).
     */
    suspend fun regionOf(tmdbId: Int?, imdbId: String?): AniDramaRegion? {
        val cacheKey = tmdbId?.let { "tmdb:$it" } ?: imdbId ?: return null
        if (regionCache.containsKey(cacheKey)) return regionCache[cacheKey]
        val id = tmdbId ?: imdbId?.takeIf { it.startsWith("tt") }?.let { imdb ->
            fetch<FindResult>("find/$imdb", mapOf("external_source" to "imdb_id"))?.tvResults?.firstOrNull()?.id
        } ?: return null
        val info = fetch<OriginInfo>("tv/$id", mapOf("language" to "en-US")) ?: return null
        val region = MediaClassifier.classifyTv(info.originCountry, info.originalLanguage, info.genres.map { it.id }).aniDramaRegion
        regionCache[cacheKey] = region
        return region
    }

    private suspend fun details(id: Int): TvDetails? {
        val job = sharedMutex.withLock {
            detailCache[id]?.let { return it }
            detailsInFlight[id] ?: sharedScope.async {
                fetch<TvDetails>("tv/$id", mapOf("language" to language(), "append_to_response" to "external_ids"), 12 * AniDramaDiskCache.HOUR)
            }.also { detailsInFlight[id] = it }
        }
        val result = try { job.await() } finally { sharedMutex.withLock { if (detailsInFlight[id] === job) detailsInFlight.remove(id) } }
        if (result != null) sharedMutex.withLock { detailCache[id] = result }
        return result
    }

    private suspend fun genreNames(region: AniDramaRegion): Map<Int, String> {
        val lang = language()
        sharedMutex.withLock { genreNames[lang] }?.let { return it }
        val result = fetch<GenreList>("genre/tv/list", mapOf("language" to lang))
            ?.genres?.associate { it.id to it.name }.orEmpty()
        if (result.isNotEmpty()) sharedMutex.withLock { genreNames[lang] = result }
        return result
    }

    private suspend fun keywordId(candidates: List<String>): Int? {
        for (name in candidates) {
            val known = sharedMutex.withLock { if (keywordIds.containsKey(name)) Result.success(keywordIds[name]) else null }
            if (known != null) {
                known.getOrNull()?.let { return it } ?: continue
            }
            val found = fetch<KeywordSearch>("search/keyword", mapOf("query" to name.replace(" ", "%20")))
                ?.results?.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
            sharedMutex.withLock { keywordIds[name] = found }
            if (found != null) return found
        }
        return null
    }

    private suspend inline fun <reified T> fetch(endpoint: String, query: Map<String, String>, maxAgeMs: Long = 3 * AniDramaDiskCache.HOUR): T? {
        val url = buildTmdbUrl(endpoint = endpoint, apiKey = apiKey(), query = query)
        return runCatching { json.decodeFromString<T>(AniDramaDiskCache.text(url, maxAgeMs) { httpGetText(url) }) }
            .onFailure { log.w { "TMDB $endpoint failed: ${it.message}" } }
            .getOrNull()
    }

    private fun TvResult.toItem(caption: String?, genreNames: List<String>): AniDramaItem = AniDramaItem(
        key = "tmdb:$id",
        title = name,
        poster = posterPath?.let { POSTER + it },
        backdrop = backdropPath?.let { BACKDROP + it },
        source = AniDramaSource.Tmdb(id),
        badge = voteAverage?.takeIf { it > 0 }?.let { ((it * 10).roundToInt() / 10.0).toString() },
        caption = caption,
        year = firstAirDate?.take(4),
        description = overview,
        genres = genreNames,
        matchIds = setOf("tmdb:$id"),
    )

    private fun TvDetails.toItem(badge: String?, caption: String?): AniDramaItem = AniDramaItem(
        key = "tmdb:$id",
        title = name,
        poster = posterPath?.let { POSTER + it },
        backdrop = backdropPath?.let { BACKDROP + it },
        source = AniDramaSource.Tmdb(id),
        badge = badge,
        caption = caption,
        year = firstAirDate?.take(4),
        description = overview,
        genres = genres.map { it.name },
        matchIds = setOfNotNull("tmdb:$id", externalIds?.imdbId?.takeIf { it.startsWith("tt") }),
    )

    private val monthNames = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    private fun String.shortDate(): String {
        val month = substring(5, 7).toIntOrNull()?.let { monthNames.getOrNull(it - 1) } ?: return this
        val day = substring(8, 10).toIntOrNull() ?: return this
        return "$month $day"
    }

    @Serializable
    private data class DiscoverResponse(
        val page: Int = 1,
        @SerialName("total_pages") val totalPages: Int = 1,
        val results: List<TvResult> = emptyList(),
    )

    @Serializable
    private data class TvResult(
        val id: Int,
        val name: String = "",
        @SerialName("poster_path") val posterPath: String? = null,
        @SerialName("backdrop_path") val backdropPath: String? = null,
        @SerialName("vote_average") val voteAverage: Double? = null,
        @SerialName("first_air_date") val firstAirDate: String? = null,
        val overview: String? = null,
        @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
        @SerialName("origin_country") val originCountry: List<String> = emptyList(),
        @SerialName("original_language") val originalLanguage: String? = null,
    )

    @Serializable
    private data class TvDetails(
        val id: Int,
        val name: String = "",
        @SerialName("poster_path") val posterPath: String? = null,
        @SerialName("backdrop_path") val backdropPath: String? = null,
        @SerialName("first_air_date") val firstAirDate: String? = null,
        val overview: String? = null,
        val popularity: Double? = null,
        val networks: List<Named> = emptyList(),
        val genres: List<Named> = emptyList(),
        @SerialName("last_episode_to_air") val lastEpisode: Episode? = null,
        @SerialName("next_episode_to_air") val nextEpisode: Episode? = null,
        @SerialName("external_ids") val externalIds: ExternalIds? = null,
    )

    @Serializable
    private data class ExternalIds(@SerialName("imdb_id") val imdbId: String? = null)

    @Serializable
    private data class SeasonDetails(val episodes: List<Episode> = emptyList())

    @Serializable
    private data class Episode(
        @SerialName("air_date") val airDate: String? = null,
        @SerialName("episode_number") val episodeNumber: Int = 0,
        @SerialName("season_number") val seasonNumber: Int = 0,
    )

    @Serializable
    private data class Named(val id: Int, val name: String = "")

    @Serializable
    private data class GenreList(val genres: List<Named> = emptyList())

    @Serializable
    private data class KeywordSearch(val results: List<Named> = emptyList())
}
