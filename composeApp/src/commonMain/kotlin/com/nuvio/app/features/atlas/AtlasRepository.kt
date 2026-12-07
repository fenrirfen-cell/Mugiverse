package com.nuvio.app.features.atlas

import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.addons.httpPostJson
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import com.nuvio.app.features.anidrama.AniDramaTime
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watched.WatchedRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Builds Atlas "Unexplored" on demand (only when Atlas is opened; never at startup, Home,
 * playback or reading). Seeds come from the local watched state, which already includes the
 * Trakt / Simkl sync, so Atlas adds no tracker traffic. TMDB and AniList answers go through the
 * shared disk cache: fresh copies are reused, and when a service can't be reached the saved copy
 * is used (offline Atlas).
 */
object AtlasRepository {
    data class State(
        val loading: Boolean = false,
        val franchises: List<AtlasFranchise> = emptyList(),
        val error: String? = null,
        val builtAtEpochMs: Long? = null,
        /** Watched titles that couldn't be linked to TMDB / AniList (e.g. Kitsu-only ids). */
        val unlinked: Int = 0,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private const val TMDB = "https://api.themoviedb.org/3/"
    private const val ANILIST = "https://graphql.anilist.co"
    private const val MAX_MOVIES = 40
    private const val MAX_SHOWS = 30
    private const val MAX_ANIME = 30

    // AniList asks for ≤ 90 requests/min (currently 30): keep Atlas well under that.
    private val aniListPermits = Semaphore(2)
    private val tmdbPermits = Semaphore(4)
    private var lastSignature: Int? = null

    /** Builds (or reuses) Unexplored for the active profile's watched titles. */
    suspend fun load(force: Boolean = false) {
        val watched = WatchedRepository.uiState.value
        val signature = watched.items.hashCode()
        if (!force && signature == lastSignature && _state.value.franchises.isNotEmpty()) return
        // a different history (e.g. another profile): never show the old results while rebuilding
        _state.value = if (signature != lastSignature) State(loading = true) else _state.value.copy(loading = true, error = null)
        try {
            val result = withContext(Dispatchers.Default) { build(watched.items) }
            lastSignature = signature
            _state.value = result
        } catch (e: CancellationException) {
            _state.value = _state.value.copy(loading = false)
            throw e
        } catch (e: Throwable) {
            _state.value = _state.value.copy(loading = false, error = "Atlas couldn't load right now. Try again later.")
        }
    }

    /** Forget results (profile switch): Atlas never shows another profile's history. */
    fun clear() {
        lastSignature = null
        _state.value = State()
    }

    private fun isAnimeId(id: String) = id.startsWith("anilist:") || id.startsWith("mal:") || id.startsWith("kitsu:")

    private suspend fun build(items: List<WatchedItem>): State = coroutineScope {
        val today = AniDramaTime.todayIso()
        val byRecent = items.sortedByDescending { it.markedAtEpochMs }
        val movieSeeds = byRecent.filter { it.type == "movie" && it.season == null && !isAnimeId(it.id) }
            .distinctBy { it.id }.take(MAX_MOVIES)
        val showItems = byRecent.filter { it.season != null && !isAnimeId(it.id) }
        val showSeeds = showItems.map { it.id }.distinct().take(MAX_SHOWS)
        val animeSeeds = byRecent.filter { isAnimeId(it.id) }.distinctBy { it.id.split(':').take(2).joinToString(":") }
            .take(MAX_ANIME)
        // Kitsu-only anime can't be linked to AniList without a licensed id mapping: counted, never guessed
        var unlinked = animeSeeds.count { it.id.startsWith("kitsu:") }

        // movies: watched TMDB ids (also used to mark collection parts as watched)
        val movieTmdb = movieSeeds.map { seed ->
            async { tmdbPermits.withPermit { seed to runCatching { TmdbService.ensureTmdbId(seed.id, "movie") }.getOrNull() } }
        }.awaitAll()
        val watchedMovieIds = movieTmdb.mapNotNull { it.second }.toSet()
        unlinked += movieTmdb.count { it.second == null }

        val movieFranchises = movieTmdb.mapNotNull { it.second }.distinct().map { id ->
            async { tmdbPermits.withPermit { runCatching { movieCollection(id, watchedMovieIds, today) }.getOrNull() } }
        }.awaitAll().filterNotNull().distinctBy { it.key }

        val showFranchises = showSeeds.map { showId ->
            async {
                tmdbPermits.withPermit {
                    runCatching {
                        val tmdbId = TmdbService.ensureTmdbId(showId, "tv") ?: return@runCatching null
                        val watchedEpisodes = showItems.filter { it.id == showId }
                            .groupBy { it.season ?: -1 }.mapValues { (_, v) -> v.mapNotNull { it.episode }.toSet().size }
                        showSeasons(tmdbId, watchedEpisodes, today)
                    }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull()

        val watchedAniList = animeSeeds.mapNotNull { it.id.removePrefix("anilist:").takeIf { _ -> it.id.startsWith("anilist:") }?.substringBefore(':')?.toIntOrNull() }.toSet()
        val watchedMal = animeSeeds.mapNotNull { it.id.removePrefix("mal:").takeIf { _ -> it.id.startsWith("mal:") }?.substringBefore(':')?.toIntOrNull() }.toSet()
        val animeFranchises = animeSeeds.filter { !it.id.startsWith("kitsu:") }.map { seed ->
            async {
                aniListPermits.withPermit {
                    runCatching { animeRelations(seed.id, watchedAniList, watchedMal, today) }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull().distinctBy { it.key }

        // every franchise with more than one entry (Story Paths shows finished ones too; Unexplored filters)
        val all = (movieFranchises + showFranchises + animeFranchises)
            .filter { it.entries.size > 1 }
            // most to explore in the main story first, then optional
            .sortedWith(compareByDescending<AtlasFranchise> { it.main.total - it.main.done }.thenByDescending { it.optional.total - it.optional.done })
        State(loading = false, franchises = all, builtAtEpochMs = AniDramaTime.nowEpochMs(), unlinked = unlinked)
    }

    // ------------------------------------------------------------------ TMDB

    private suspend fun tmdbText(endpoint: String, maxAgeMs: Long): String? {
        val key = TmdbSettingsRepository.effectiveApiKey().takeIf { it.isNotBlank() } ?: return null
        val url = "$TMDB$endpoint?api_key=$key&language=en-US"
        // cache key without the API key
        return AniDramaDiskCache.text("atlas|tmdb|$endpoint", maxAgeMs, survivesRefresh = true) { httpGetText(url) }
    }

    private fun img(path: String?, size: String = "w342") = path?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/$size$it" }

    private fun statusFor(date: String?, watched: Boolean, today: String): AtlasStatus = when {
        watched -> AtlasStatus.WATCHED
        date.isNullOrBlank() -> AtlasStatus.UNKNOWN
        date > today -> AtlasStatus.UPCOMING
        else -> AtlasStatus.NOT_STARTED
    }

    private suspend fun movieCollection(tmdbId: String, watched: Set<String>, today: String): AtlasFranchise? {
        val movie = json.decodeFromString<TmdbMovie>(tmdbText("movie/$tmdbId", 14 * AniDramaDiskCache.DAY) ?: return null)
        val collectionId = movie.collection?.id ?: return null
        val col = json.decodeFromString<TmdbCollection>(tmdbText("collection/$collectionId", 7 * AniDramaDiskCache.DAY) ?: return null)
        val gaps = mutableListOf<String>()
        val entries = col.parts.sortedWith(compareBy({ it.releaseDate.isNullOrBlank() }, { it.releaseDate })).map { p ->
            val date = p.releaseDate?.takeIf { it.isNotBlank() }
            if (date == null) gaps += "No release date for ${p.title ?: "an entry"}"
            AtlasEntry(
                key = "tmdb:movie:${p.id}",
                title = p.title ?: "Untitled",
                poster = img(p.posterPath),
                date = date,
                relation = AtlasRelation.COLLECTION_PART,
                role = AtlasRole.MAIN,
                status = statusFor(date, p.id.toString() in watched, today),
                source = AtlasSource.TMDB,
                openId = "tmdb:${p.id}", openType = "movie",
            )
        }
        return AtlasFranchise(
            key = "tmdb:collection:$collectionId", title = col.name ?: "Collection", kind = "Movies",
            poster = img(col.posterPath), entries = entries, gaps = gaps, fromCache = false,
        )
    }

    private suspend fun showSeasons(tmdbId: String, watchedEpisodes: Map<Int, Int>, today: String): AtlasFranchise? {
        val tv = json.decodeFromString<TmdbTv>(tmdbText("tv/$tmdbId", 2 * AniDramaDiskCache.DAY) ?: return null)
        val gaps = mutableListOf<String>()
        val entries = tv.seasons.sortedBy { if (it.seasonNumber == 0) Int.MAX_VALUE else it.seasonNumber }.map { s ->
            val seen = watchedEpisodes[s.seasonNumber] ?: 0
            val date = s.airDate?.takeIf { it.isNotBlank() }
            val status = when {
                s.episodeCount > 0 && seen >= s.episodeCount -> AtlasStatus.WATCHED
                seen > 0 -> AtlasStatus.STARTED
                date.isNullOrBlank() -> AtlasStatus.UNKNOWN
                date > today -> AtlasStatus.UPCOMING
                else -> AtlasStatus.NOT_STARTED
            }
            if (date == null && s.seasonNumber > 0) gaps += "No air date for ${s.name ?: "Season ${s.seasonNumber}"}"
            AtlasEntry(
                key = "tmdb:tv:$tmdbId:s${s.seasonNumber}",
                title = s.name ?: if (s.seasonNumber == 0) "Specials" else "Season ${s.seasonNumber}",
                poster = img(s.posterPath) ?: img(tv.posterPath),
                date = date,
                relation = if (s.seasonNumber == 0) AtlasRelation.SPECIALS else AtlasRelation.SEASON,
                role = if (s.seasonNumber == 0) AtlasRole.OPTIONAL else AtlasRole.MAIN,
                status = status,
                source = AtlasSource.TMDB,
                detail = if (s.episodeCount > 0) "${s.episodeCount} episodes" + (if (seen in 1 until s.episodeCount) " · $seen watched" else "") else null,
                openId = "tmdb:$tmdbId", openType = "series",
            )
        }
        return AtlasFranchise(
            key = "tmdb:tv:$tmdbId", title = tv.name ?: "Show", kind = "TV",
            poster = img(tv.posterPath), entries = entries, gaps = gaps, fromCache = false,
        )
    }

    // --------------------------------------------------------------- AniList

    private const val RELATIONS_QUERY = """
        query (${'$'}id: Int, ${'$'}idMal: Int) {
          Media(id: ${'$'}id, idMal: ${'$'}idMal, type: ANIME) {
            id idMal format status episodes title { english romaji } coverImage { large }
            startDate { year month day }
            relations { edges { relationType node {
              id idMal type format status episodes isAdult
              title { english romaji } coverImage { large } startDate { year month day }
            } } }
          }
        }
    """

    private suspend fun animeRelations(seedId: String, watchedAniList: Set<Int>, watchedMal: Set<Int>, today: String): AtlasFranchise? {
        val parts = seedId.split(':')
        val num = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val vars = if (parts[0] == "anilist") """{"id":$num}""" else """{"idMal":$num}"""
        val body = json.encodeToString(AniListRequest.serializer(), AniListRequest(RELATIONS_QUERY.trimIndent(), json.parseToJsonElement(vars)))
        val text = AniDramaDiskCache.text("atlas|anilist|$seedId", 3 * AniDramaDiskCache.DAY, survivesRefresh = true) { httpPostJson(ANILIST, body) }
        val media = json.decodeFromString<AniListResponse>(text).data?.media ?: return null
        val gaps = mutableListOf<String>()
        fun watched(id: Int, mal: Int?) = id in watchedAniList || (mal != null && mal in watchedMal)
        val seed = AtlasEntry(
            key = "anilist:${media.id}", title = media.title?.best() ?: "Anime", poster = media.coverImage?.large,
            date = media.startDate?.iso(), relation = AtlasRelation.SEQUEL, role = AtlasRole.MAIN,
            status = AtlasStatus.WATCHED, source = AtlasSource.ANILIST,
            detail = media.format?.pretty(), openId = "anilist:${media.id}", openType = "series",
            aniListId = media.id, malId = media.idMal,
        )
        val related = media.relations?.edges.orEmpty().mapNotNull { e ->
            val n = e.node ?: return@mapNotNull null
            if (n.type != "ANIME" || n.isAdult == true) return@mapNotNull null
            // only relationships AniList states explicitly; CHARACTER / OTHER are not franchise links
            val (relation, role) = when (e.relationType) {
                "SEQUEL" -> AtlasRelation.SEQUEL to AtlasRole.MAIN
                "PREQUEL" -> AtlasRelation.PREQUEL to AtlasRole.MAIN
                "SIDE_STORY" -> AtlasRelation.SIDE_STORY to AtlasRole.OPTIONAL
                "SPIN_OFF" -> AtlasRelation.SPIN_OFF to AtlasRole.OPTIONAL
                "ALTERNATIVE" -> AtlasRelation.ALTERNATIVE to AtlasRole.OPTIONAL
                "SUMMARY", "COMPILATION" -> AtlasRelation.RECAP to AtlasRole.SKIPPABLE
                else -> return@mapNotNull null
            }
            val date = n.startDate?.iso()
            val status = when {
                watched(n.id, n.idMal) -> AtlasStatus.WATCHED
                n.status == "NOT_YET_RELEASED" -> AtlasStatus.UPCOMING
                date == null -> AtlasStatus.UNKNOWN
                date > today -> AtlasStatus.UPCOMING
                else -> AtlasStatus.NOT_STARTED
            }
            if (date == null && status != AtlasStatus.WATCHED) gaps += "No start date for ${n.title?.best() ?: "an entry"}"
            AtlasEntry(
                key = "anilist:${n.id}", title = n.title?.best() ?: "Untitled", poster = n.coverImage?.large,
                date = date, relation = relation, role = role, status = status, source = AtlasSource.ANILIST,
                detail = listOfNotNull(n.format?.pretty(), n.episodes?.let { "$it ep" }).joinToString(" · ").ifBlank { null },
                openId = "anilist:${n.id}", openType = if (n.format == "MOVIE") "movie" else "series",
                aniListId = n.id, malId = n.idMal,
            )
        }
        if (related.isEmpty()) return null
        // Phase 1 looks one step around what you watched; deeper links come with Story Paths
        gaps += "Only direct links shown (more may exist further along)"
        return AtlasFranchise(
            key = "anilist:${media.id}", title = seed.title, kind = "Anime", poster = seed.poster,
            entries = listOf(seed) + related, gaps = gaps.distinct(), fromCache = false,
        )
    }

    // ------------------------------------------------------------------ DTOs

    @Serializable private data class TmdbMovie(@SerialName("belongs_to_collection") val collection: TmdbRef? = null)
    @Serializable private data class TmdbRef(val id: Int? = null)
    @Serializable private data class TmdbCollection(
        val name: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
        val parts: List<TmdbPart> = emptyList(),
    )
    @Serializable private data class TmdbPart(
        val id: Int,
        val title: String? = null,
        @SerialName("release_date") val releaseDate: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
    )
    @Serializable private data class TmdbTv(
        val name: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
        val seasons: List<TmdbSeason> = emptyList(),
    )
    @Serializable private data class TmdbSeason(
        @SerialName("season_number") val seasonNumber: Int = 0,
        @SerialName("episode_count") val episodeCount: Int = 0,
        @SerialName("air_date") val airDate: String? = null,
        val name: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
    )

    @Serializable private data class AniListRequest(val query: String, val variables: kotlinx.serialization.json.JsonElement)
    @Serializable private data class AniListResponse(val data: AniListData? = null)
    @Serializable private data class AniListData(@SerialName("Media") val media: AniMedia? = null)
    @Serializable private data class AniMedia(
        val id: Int,
        val idMal: Int? = null,
        val type: String? = null,
        val format: String? = null,
        val status: String? = null,
        val episodes: Int? = null,
        val isAdult: Boolean? = null,
        val title: AniTitle? = null,
        val coverImage: AniCover? = null,
        val startDate: AniDate? = null,
        val relations: AniRelations? = null,
    )
    @Serializable private data class AniRelations(val edges: List<AniEdge> = emptyList())
    @Serializable private data class AniEdge(val relationType: String? = null, val node: AniMedia? = null)
    @Serializable private data class AniTitle(val english: String? = null, val romaji: String? = null) {
        fun best() = english?.takeIf { it.isNotBlank() } ?: romaji
    }
    @Serializable private data class AniCover(val large: String? = null)
    @Serializable private data class AniDate(val year: Int? = null, val month: Int? = null, val day: Int? = null) {
        /** Full date only; partial dates aren't turned into made-up days. */
        fun iso(): String? = if (year != null && month != null && day != null)
            "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}" else null
    }

    private fun String.pretty(): String = when (this) {
        "TV" -> "TV"; "TV_SHORT" -> "TV short"; "MOVIE" -> "Movie"; "SPECIAL" -> "Special"
        "OVA" -> "OVA"; "ONA" -> "ONA"; "MUSIC" -> "Music"; else -> lowercase().replaceFirstChar { it.uppercase() }
    }
}
