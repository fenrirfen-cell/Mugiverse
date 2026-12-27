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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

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
        /** Their names, so you can see which ones (Kitsu-only anime, movies TMDB couldn't match). */
        val unlinkedTitles: List<String> = emptyList(),
        /** Anime franchises whose full story line is being loaded right now. */
        val expanding: Set<String> = emptySet(),
    )

    /** Episodes watched per AniList / MAL id (history; a tracker's single mark = 1..N, see AtlasProgressRules). */
    private var animeEps: Map<Int, Set<Int>> = emptyMap()
    private var malEps: Map<Int, Set<Int>> = emptyMap()

    private fun animeUnits(id: Int, mal: Int?): Int = maxOf(
        AtlasProgressRules.knownEpisodes(animeEps[id].orEmpty()),
        mal?.let { AtlasProgressRules.knownEpisodes(malEps[it].orEmpty()) } ?: 0,
    )

    /**
     * An anime entry's status from the episodes you've watched of it — not "any episode = watched" (that made an
     * anime you'd started "Completed" in Story Paths while Story Memory said "In progress").
     */
    private fun animeStatus(id: Int, mal: Int?, format: String?, episodes: Int?, released: AtlasStatus): AtlasStatus =
        AtlasProgressRules.status(animeUnits(id, mal), episodes, format == "MOVIE", released)
    private const val MAX_PATH = 15
    private const val DIRECT_ONLY = "Only direct links shown (open the path to load the full story line)"

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private const val TMDB = "https://api.themoviedb.org/3/"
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
        // reuse only fresh results (≤ 10 min, same history); answers are cached, so rebuilding is cheap
        val fresh = _state.value.builtAtEpochMs?.let { AniDramaTime.nowEpochMs() - it < 10 * 60_000L } == true
        if (!force && fresh && signature == lastSignature && _state.value.franchises.isNotEmpty()) return
        if (_state.value.loading) return
        // a different history (e.g. another profile): never show the old results while rebuilding
        _state.value = if (signature != lastSignature) State(loading = true) else _state.value.copy(loading = true, error = null)
        try {
            val result = withContext(Dispatchers.Default) { build(watched.items) }
            lastSignature = signature
            _state.value = result
            // then, without holding the list back, complete each anime's story (cached answers),
            // so Unexplored, Story Paths and Following all show the same franchise and order
            result.franchises.filter { it.kind == "Anime" && DIRECT_ONLY in it.gaps }.map { it.key }.forEach { key ->
                if (_state.value.franchises.any { it.key == key }) runCatching { expandAnime(key, background = true) }
            }
            // TV: community episode orders (TMDB episode groups) for every show, in the background and
            // cached (7 days), so Unexplored, Story Paths and Following all show the same orders
            result.franchises.filter { it.key.startsWith("tmdb:tv:") }.map { it.key }.forEach { key ->
                runCatching { loadEpisodeGroups(key) }
            }
            // whole-franchise reference orders (shipped + Knowledge Base), kept apart from story/release order
            _state.value.franchises.map { it.key }.forEach { key -> runCatching { attachReferenceOrders(key) } }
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
        // Kitsu-only anime: linked through the ID service Ani-Drama already uses (arm.haglund.dev, same
        // cache). Titles it can't match stay "couldn't link" — never guessed by name.
        val kitsuMap = runCatching { kitsuToAniList(animeSeeds.filter { it.id.startsWith("kitsu:") }.mapNotNull { it.id.split(':').getOrNull(1)?.toIntOrNull() }) }
            .getOrDefault(emptyMap())
        val linkedKitsu = animeSeeds.filter { it.id.startsWith("kitsu:") }.mapNotNull { seed ->
            val k = seed.id.split(':').getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
            kitsuMap[k]?.let { seed.copy(id = "anilist:$it") }
        }
        val unlinkedNames = animeSeeds.filter { it.id.startsWith("kitsu:") && it.id.split(':').getOrNull(1)?.toIntOrNull()?.let { k -> k in kitsuMap } != true }
            .map { it.name }.toMutableList()
        var unlinked = unlinkedNames.size

        // movies: watched TMDB ids (also used to mark collection parts as watched)
        val movieTmdb = movieSeeds.map { seed ->
            async { tmdbPermits.withPermit { seed to runCatching { TmdbService.ensureTmdbId(seed.id, "movie") }.getOrNull() } }
        }.awaitAll()
        val watchedMovieIds = movieTmdb.mapNotNull { it.second }.toSet()
        unlinked += movieTmdb.count { it.second == null }
        unlinkedNames += movieTmdb.filter { it.second == null }.map { it.first.name }

        val movieFranchises = movieTmdb.mapNotNull { it.second }.distinct().map { id ->
            async { tmdbPermits.withPermit { runCatching { movieCollection(id, watchedMovieIds, today) }.getOrNull() } }
        }.awaitAll().filterNotNull().distinctBy { it.key }

        val showFranchises = showSeeds.map { showId ->
            async {
                tmdbPermits.withPermit {
                    runCatching {
                        val tmdbId = TmdbService.ensureTmdbId(showId, "tv") ?: return@runCatching null
                        val watchedEpisodes = showItems.filter { it.id == showId }
                            .groupBy { it.season ?: -1 }.mapValues { (_, v) -> v.mapNotNull { it.episode }.toSet() }
                        showSeasons(tmdbId, watchedEpisodes, today)
                    }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull()

        val seedsLinked = animeSeeds.filter { !it.id.startsWith("kitsu:") } + linkedKitsu
        AtlasProgressRules.animeEpisodes(items, kitsuMap).let { (a, m) -> animeEps = a; malEps = m }
        prefetch(seedsLinked.map { it.id })
        val animeFranchises = seedsLinked.map { seed ->
            async {
                aniListPermits.withPermit {
                    runCatching { animeRelations(seed.id, today) }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull().distinctBy { it.key }

        // every franchise with more than one entry (Story Paths shows finished ones too; Unexplored filters)
        val all = (movieFranchises + showFranchises + animeFranchises)
            .filter { it.entries.size > 1 }
            // most to explore in the main story first, then optional
            .sortedWith(compareByDescending<AtlasFranchise> { it.main.total - it.main.done }.thenByDescending { it.optional.total - it.optional.done })
        State(loading = false, franchises = all, builtAtEpochMs = AniDramaTime.nowEpochMs(), unlinked = unlinked, unlinkedTitles = unlinkedNames.distinct())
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
        // runtimes for parts you still have to watch (cached movie details; a few requests per collection)
        val withRuntime = entries.map { e ->
            if (e.status != AtlasStatus.NOT_STARTED) e else {
                val id = e.key.removePrefix("tmdb:movie:")
                val rt = runCatching { tmdbText("movie/$id", 14 * AniDramaDiskCache.DAY)?.let { json.decodeFromString<TmdbMovie>(it).runtime } }.getOrNull()
                e.copy(minutesLeft = rt?.takeIf { it > 0 }, unitsLeft = 1, unitMinutes = rt?.takeIf { it > 0 })
            }
        }
        return AtlasFranchise(
            key = "tmdb:collection:$collectionId", title = col.name ?: "Collection", kind = "Movies",
            poster = img(col.posterPath), entries = withRuntime, gaps = gaps, fromCache = false,
        )
    }

    /** TMDB's own facts only: animation genre -> Anime; East/Southeast Asian origin -> Asian Drama. */
    private fun tvKind(tv: TmdbTv): String {
        val c = com.nuvio.app.features.anidrama.MediaClassifier.classifyTv(tv.originCountry, tv.originalLanguage, tv.genres.map { it.id })
        return when {
            c == com.nuvio.app.features.anidrama.MediaClass.ANIME -> "Anime"
            c.isDrama -> "Asian Drama"
            else -> "TV"
        }
    }

    private suspend fun showSeasons(tmdbId: String, watchedEpisodes: Map<Int, Set<Int>>, today: String): AtlasFranchise? {
        val tv = json.decodeFromString<TmdbTv>(tmdbText("tv/$tmdbId", 2 * AniDramaDiskCache.DAY) ?: return null)
        val gaps = mutableListOf<String>()
        val entries = tv.seasons.sortedBy { if (it.seasonNumber == 0) Int.MAX_VALUE else it.seasonNumber }.map { s ->
            // which episodes your history has (gaps stay gaps: nothing before your furthest episode is assumed)
            val seenSet = watchedEpisodes[s.seasonNumber].orEmpty().filter { it in 1..s.episodeCount.coerceAtLeast(0) }.toSet()
            val seen = seenSet.size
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
                // TMDB's typical episode length × episodes not yet watched (unknown when TMDB has no length)
                minutesLeft = tv.episodeRunTime.filter { it > 0 }.takeIf { it.isNotEmpty() }?.let { rt ->
                    (rt.sum() / rt.size) * (s.episodeCount - seen).coerceAtLeast(0)
                },
                unitsLeft = if (s.episodeCount > 0) (s.episodeCount - seen).coerceAtLeast(0) else null,
                remainingEpisodes = if (s.episodeCount > 0) AtlasEntry.remaining(s.episodeCount, seenSet) else null,
                seasonNumber = s.seasonNumber,
                unitsWatched = seen.takeIf { it > 0 },
                unitsTotal = s.episodeCount.takeIf { it > 0 },
                unitMinutes = tv.episodeRunTime.filter { it > 0 }.takeIf { it.isNotEmpty() }?.let { it.sum() / it.size },
            )
        }
        return AtlasFranchise(
            key = "tmdb:tv:$tmdbId", title = tv.name ?: "Show", kind = tvKind(tv),
            poster = img(tv.posterPath), entries = entries, gaps = gaps, fromCache = false,
        )
    }

    // --------------------------------------------------------------- AniList

    private const val RELATIONS_FIELDS = """
            id idMal format status episodes duration title { english romaji } coverImage { large }
            startDate { year month day }
            relations { edges { relationType node {
              id idMal type format status episodes duration isAdult
              title { english romaji } coverImage { large } startDate { year month day }
            } } }
    """

    private const val RELATIONS_QUERY = """
        query (${'$'}id: Int, ${'$'}idMal: Int) {
          Media(id: ${'$'}id, idMal: ${'$'}idMal, type: ANIME) { $RELATIONS_FIELDS }
        }
    """

    private suspend fun animeRelations(seedId: String, today: String): AtlasFranchise? {
        val media = media(seedId) ?: return null
        val gaps = mutableListOf<String>()
        fun watched(id: Int, mal: Int?) = animeUnits(id, mal) > 0
        val seed = AtlasEntry(
            key = "anilist:${media.id}", title = media.title?.best() ?: "Anime", poster = media.coverImage?.large,
            date = media.startDate?.iso(), relation = AtlasRelation.SEQUEL, role = AtlasRole.MAIN,
            // it's in your history, so at least started; finished only when every episode is
            status = animeStatus(media.id, media.idMal, media.format, media.episodes, AtlasStatus.STARTED), source = AtlasSource.ANILIST,
            detail = media.format?.pretty(), openId = "anilist:${media.id}", openType = "series",
            aniListId = media.id, malId = media.idMal,
            unitsWatched = animeUnits(media.id, media.idMal).takeIf { it > 0 }, unitsTotal = media.episodes,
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
            val status = animeStatus(
                n.id, n.idMal, n.format, n.episodes,
                when {
                    n.status == "NOT_YET_RELEASED" -> AtlasStatus.UPCOMING
                    date == null -> AtlasStatus.UNKNOWN
                    date > today -> AtlasStatus.UPCOMING
                    else -> AtlasStatus.NOT_STARTED
                },
            )
            if (date == null && status != AtlasStatus.WATCHED) gaps += "No start date for ${n.title?.best() ?: "an entry"}"
            AtlasEntry(
                key = "anilist:${n.id}", title = n.title?.best() ?: "Untitled", poster = n.coverImage?.large,
                date = date, relation = relation, role = role, status = status, source = AtlasSource.ANILIST,
                detail = listOfNotNull(n.format?.pretty(), n.episodes?.let { "$it ep" }).joinToString(" · ").ifBlank { null },
                openId = "anilist:${n.id}", openType = if (n.format == "MOVIE") "movie" else "series",
                aniListId = n.id, malId = n.idMal,
                minutesLeft = if (n.episodes != null && n.duration != null) (n.episodes - animeUnits(n.id, n.idMal)).coerceAtLeast(0) * n.duration else null,
                unitsLeft = n.episodes?.let { (it - animeUnits(n.id, n.idMal)).coerceAtLeast(0) }, unitMinutes = n.duration,
                unitsWatched = animeUnits(n.id, n.idMal).takeIf { it > 0 }, unitsTotal = n.episodes,
                dateText = n.startDate?.partial(),
                // side stories / recaps come after the entry they're linked from (the one you watched)
                anchor = if (role != AtlasRole.MAIN) "anilist:${media.id}" else null,
            )
        }
        // Crossroads: what AniList says this anime adapts (manga / novels); facts only
        val basedOn = media.relations?.edges.orEmpty().filter { it.relationType == "SOURCE" }
            .mapNotNull { e -> e.node?.takeIf { it.type == "MANGA" && it.isAdult != true }?.let { n -> "${n.format?.pretty() ?: "Manga"} · ${n.title?.best() ?: return@mapNotNull null}" } }
            .distinct().take(3)
        if (related.isEmpty() && basedOn.isEmpty()) return null
        // Phase 1 looks one step around what you watched; deeper links come with Story Paths
        gaps += DIRECT_ONLY
        return AtlasFranchise(
            key = "anilist:${media.id}", title = seed.title, kind = "Anime", poster = seed.poster,
            entries = listOf(seed) + related, gaps = gaps.distinct(), fromCache = false, basedOn = basedOn,
        )
    }

    private const val ID_MAP_URL = "https://arm.haglund.dev/api/v2/ids?include=anilist,kitsu"

    /** Kitsu id -> AniList id via the ID service Ani-Drama already uses (cached 7 days). */
    private suspend fun kitsuToAniList(kitsuIds: List<Int>): Map<Int, Int> {
        if (kitsuIds.isEmpty()) return emptyMap()
        val out = HashMap<Int, Int>()
        kitsuIds.distinct().sorted().chunked(100).forEach { chunk ->
            val body = chunk.joinToString(",", "[", "]") { "{\"kitsu\":$it}" }
            val text = AniDramaDiskCache.text("$ID_MAP_URL|$body", 7 * AniDramaDiskCache.DAY, survivesRefresh = true) { httpPostJson(ID_MAP_URL, body) }
            val arr = json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonArray ?: return@forEach
            arr.forEachIndexed { i, el ->
                val ani = ((el as? kotlinx.serialization.json.JsonObject)?.get("anilist") as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull()
                val k = chunk.getOrNull(i)
                if (ani != null && k != null) out[k] = ani
            }
        }
        return out
    }

    private fun mediaKey(kind: String, number: Int) = "atlas|anilist|$kind:$number"

    /**
     * Fetches the entries that aren't saved yet ten at a time and saves each one, so that [media] finds them: AniList
     * takes about 15 requests a minute, and a long history had one for every anime (Dec 27). What doesn't come back is
     * asked for alone, as before.
     */
    private suspend fun prefetch(seedIds: List<String>, background: Boolean = true) {
        for ((kind, argument, field) in listOf(Triple("anilist", "id_in", "id"), Triple("mal", "idMal_in", "idMal"))) {
            val missing = seedIds.filter { it.startsWith("$kind:") }.mapNotNull { it.split(':').getOrNull(1)?.toIntOrNull() }.distinct()
                .filter { !AniDramaDiskCache.isFresh(mediaKey(kind, it), 3 * AniDramaDiskCache.DAY) }
            if (missing.size < 2) continue
            for (some in missing.chunked(10)) {
                val query = "query { Page(perPage: 50) { media($argument: [${some.joinToString()}], type: ANIME) { $RELATIONS_FIELDS } } }"
                try {
                    val body = json.encodeToString(AniListRequest.serializer(), AniListRequest(query, JsonObject(emptyMap())))
                    val answer = json.parseToJsonElement(com.nuvio.app.features.anidrama.AniListGate.post(body, background)) as? JsonObject
                    val list = ((answer?.get("data") as? JsonObject)?.get("Page") as? JsonObject)?.get("media") as? JsonArray
                    list.orEmpty().forEach { entry ->
                        val number = ((entry as? JsonObject)?.get(field) as? JsonPrimitive)?.intOrNull ?: return@forEach
                        if (number in some) AniDramaDiskCache.save(mediaKey(kind, number), JsonObject(mapOf("data" to JsonObject(mapOf("Media" to entry)))).toString())
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    return // each one alone
                }
            }
        }
    }

    /** One AniList entry with its relations ("anilist:N" or "mal:N"), through the shared cache. */
    private suspend fun media(seedId: String, background: Boolean = true): AniMedia? {
        val parts = seedId.split(':')
        val num = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val vars = if (parts[0] == "anilist") """{"id":$num}""" else """{"idMal":$num}"""
        val body = json.encodeToString(AniListRequest.serializer(), AniListRequest(RELATIONS_QUERY.trimIndent(), json.parseToJsonElement(vars)))
        val text = AniDramaDiskCache.text(mediaKey(parts[0], num), 3 * AniDramaDiskCache.DAY, survivesRefresh = true) { com.nuvio.app.features.anidrama.AniListGate.post(body, background) }
        return json.decodeFromString<AniListResponse>(text).data?.media
    }

    /**
     * Loads an anime franchise's whole story line on demand (when its path is opened): follows
     * AniList SEQUEL / PREQUEL links (at most $MAX_PATH entries, cached), then attaches side stories,
     * spin-offs, alternate versions and recaps of those entries as extras. Links are AniList's own;
     * nothing is inferred. The order shown stays release order.
     */
    suspend fun expandAnime(franchiseKey: String, background: Boolean = false) {
        val f = _state.value.franchises.firstOrNull { it.key == franchiseKey && it.kind == "Anime" } ?: return
        if (DIRECT_ONLY !in f.gaps || franchiseKey in _state.value.expanding) return
        val start = franchiseKey.removePrefix("anilist:").toIntOrNull() ?: return
        _state.value = _state.value.copy(expanding = _state.value.expanding + franchiseKey)
        try {
            val today = AniDramaTime.todayIso()
            val visited = LinkedHashMap<Int, AniMedia>()
            val queue = ArrayDeque(listOf(start))
            var capped = false
            var failed = false
            while (queue.isNotEmpty()) {
                if (visited.size >= MAX_PATH) { capped = true; break }
                val id = queue.removeFirst()
                if (id in visited) continue
                if (queue.isNotEmpty()) prefetch((queue + id).filter { it !in visited }.map { "anilist:$it" }, background)
                // a path you opened doesn't wait behind the ones Atlas is filling in by itself
                val m = if (background) aniListPermits.withPermit { runCatching { media("anilist:$id") }.getOrNull() } else runCatching { media("anilist:$id", background = false) }.getOrNull()
                if (m == null) { failed = true; continue }
                visited[id] = m
                m.relations?.edges.orEmpty()
                    .filter { it.relationType == "SEQUEL" || it.relationType == "PREQUEL" }
                    .mapNotNull { it.node }
                    .filter { it.type == "ANIME" && it.isAdult != true && it.id !in visited }
                    .forEach { queue.addLast(it.id) }
            }
            fun watched(id: Int, mal: Int?) = animeUnits(id, mal) > 0
            fun status(m: AniMedia, date: String?) = animeStatus(
                m.id, m.idMal, m.format, m.episodes,
                when {
                    m.status == "NOT_YET_RELEASED" -> AtlasStatus.UPCOMING
                    date == null -> AtlasStatus.UNKNOWN
                    date > today -> AtlasStatus.UPCOMING
                    else -> AtlasStatus.NOT_STARTED
                },
            )
            val gaps = mutableListOf<String>()
            // Story order first (AniList SEQUEL / PREQUEL links among the story entries): it decides
            // where chain OVAs / specials sit and which entry each extra comes after
            val next = HashMap<Int, MutableSet<Int>>()
            val hasPrev = HashSet<Int>()
            visited.values.forEach { m ->
                m.relations?.edges.orEmpty().forEach { e ->
                    val n = e.node?.id ?: return@forEach
                    if (n !in visited) return@forEach
                    val (a, b) = when (e.relationType) { "SEQUEL" -> m.id to n; "PREQUEL" -> n to m.id; else -> return@forEach }
                    next.getOrPut(a) { mutableSetOf() }.add(b); hasPrev += b
                }
            }
            val dateOf = visited.mapValues { it.value.startDate?.iso() ?: it.value.startDate?.year?.let { y -> "$y-99" } ?: "9999" }
            val order = ArrayList<Int>(); val placed = HashSet<Int>(); var branched = false
            val prevOf = HashMap<Int, Int>()
            fun walk(id: Int, from: Int?) {
                if (!placed.add(id)) return
                order += id
                if (from != null) prevOf[id] = from
                val kids = next[id].orEmpty().filter { it !in placed }.sortedBy { dateOf[it] }
                if (kids.size > 1) branched = true
                kids.forEach { walk(it, id) }
            }
            visited.keys.filter { it !in hasPrev }.sortedBy { dateOf[it] }.forEach { walk(it, null) }
            val position = order.withIndex().associate { it.value to it.index }
            // OVAs / specials / music videos in the chain are optional, but keep their story position
            val optionalFormats = setOf("OVA", "SPECIAL", "MUSIC")
            val main = visited.values.map { m ->
                val date = m.startDate?.iso()
                val optional = m.format in optionalFormats
                if (date == null && m.startDate?.year == null && !watched(m.id, m.idMal)) gaps += "No start date for ${m.title?.best() ?: "an entry"}"
                AtlasEntry(
                    key = "anilist:${m.id}", title = m.title?.best() ?: "Untitled", poster = m.coverImage?.large, date = date,
                    relation = AtlasRelation.STORY, role = if (optional) AtlasRole.OPTIONAL else AtlasRole.MAIN,
                    status = status(m, date), source = AtlasSource.ANILIST,
                    detail = listOfNotNull(m.format?.pretty(), m.episodes?.let { "$it ep" }).joinToString(" · ").ifBlank { null },
                    openId = "anilist:${m.id}", openType = if (m.format == "MOVIE") "movie" else "series", aniListId = m.id, malId = m.idMal,
                    minutesLeft = if (m.episodes != null && m.duration != null) (m.episodes - animeUnits(m.id, m.idMal)).coerceAtLeast(0) * m.duration else null,
                    unitsLeft = m.episodes?.let { (it - animeUnits(m.id, m.idMal)).coerceAtLeast(0) }, unitMinutes = m.duration,
                    unitsWatched = animeUnits(m.id, m.idMal).takeIf { it > 0 }, unitsTotal = m.episodes,
                    dateText = m.startDate?.partial(),
                    anchor = if (optional) prevOf[m.id]?.let { "anilist:$it" } else null,
                )
            }
            val mainIds = visited.keys
            // every story entry an extra is linked from, earliest in the story first (alternatives kept)
            val linkedFrom = HashMap<Int, MutableList<Int>>()
            visited.values.forEach { m ->
                m.relations?.edges.orEmpty().forEach { e ->
                    val n = e.node?.id ?: return@forEach
                    if (n !in mainIds) linkedFrom.getOrPut(n) { mutableListOf() }.add(m.id)
                }
            }
            val extras = visited.values.flatMap { m -> m.relations?.edges.orEmpty() }.mapNotNull { e ->
                val n = e.node ?: return@mapNotNull null
                if (n.type != "ANIME" || n.isAdult == true || n.id in mainIds) return@mapNotNull null
                val (relation, role) = when (e.relationType) {
                    "SIDE_STORY" -> AtlasRelation.SIDE_STORY to AtlasRole.OPTIONAL
                    "SPIN_OFF" -> AtlasRelation.SPIN_OFF to AtlasRole.OPTIONAL
                    "ALTERNATIVE" -> AtlasRelation.ALTERNATIVE to AtlasRole.OPTIONAL
                    "SUMMARY", "COMPILATION" -> AtlasRelation.RECAP to AtlasRole.SKIPPABLE
                    else -> return@mapNotNull null
                }
                val date = n.startDate?.iso()
                val anchors = linkedFrom[n.id].orEmpty().distinct().sortedBy { position[it] ?: Int.MAX_VALUE }
                AtlasEntry(
                    key = "anilist:${n.id}", title = n.title?.best() ?: "Untitled", poster = n.coverImage?.large, date = date,
                    relation = relation, role = role, status = status(n, date), source = AtlasSource.ANILIST,
                    detail = listOfNotNull(n.format?.pretty(), n.episodes?.let { "$it ep" }).joinToString(" · ").ifBlank { null },
                    openId = "anilist:${n.id}", openType = if (n.format == "MOVIE") "movie" else "series", aniListId = n.id, malId = n.idMal,
                    minutesLeft = if (n.episodes != null && n.duration != null) (n.episodes - animeUnits(n.id, n.idMal)).coerceAtLeast(0) * n.duration else null,
                    unitsLeft = n.episodes?.let { (it - animeUnits(n.id, n.idMal)).coerceAtLeast(0) }, unitMinutes = n.duration,
                    unitsWatched = animeUnits(n.id, n.idMal).takeIf { it > 0 }, unitsTotal = n.episodes,
                    dateText = n.startDate?.partial(),
                    // placed after the story entry it's linked to; other links are alternative placements
                    anchor = anchors.firstOrNull()?.let { "anilist:$it" },
                    altAnchors = anchors.drop(1).map { "anilist:$it" },
                )
            }.distinctBy { it.key }
            if (capped) gaps += "Stopped after $MAX_PATH story entries (more exist)"
            if (failed) gaps += "Some entries couldn't be loaded right now"
            val storyKeys = order.map { "anilist:$it" }
            val releaseKeys = main.sortedWith(compareBy(nullsLast()) { it.date }).map { it.key }
            val tracks = if (storyKeys.size >= 2) listOf(
                AtlasTrack(
                    name = "Story order", confidence = AtlasConfidence.COMMUNITY,
                    sources = listOf("AniList sequel / prequel links"),
                    keys = storyKeys, unplaced = visited.keys.filter { it !in placed }.map { "anilist:$it" },
                    branched = branched, sameAsRelease = storyKeys == releaseKeys.filter { it in storyKeys },
                ),
            ) else emptyList()
            // the franchise is named after where its story starts (not the season you happened to watch)
            val root = order.firstOrNull()?.let { visited[it] }
            val updated = f.copy(
                title = root?.title?.best() ?: f.title, poster = root?.coverImage?.large ?: f.poster,
                entries = main + extras, gaps = gaps.distinct(), tracks = tracks,
            )
            // one franchise per story: other franchises found from another season of it are merged in
            val keys = updated.entries.map { it.key }.toSet()
            val merged = _state.value.franchises.filter { it.kind == "Anime" && it.key != franchiseKey && it.key in keys }
            merged.forEach { m -> if (m.key in AtlasStore.data.value.follows) AtlasStore.setFollowed(franchiseKey, true) }
            _state.value = _state.value.copy(
                franchises = _state.value.franchises.filter { it !in merged }.map { if (it.key == franchiseKey) updated else it },
            )
        } finally {
            _state.value = _state.value.copy(expanding = _state.value.expanding - franchiseKey)
        }
    }


    /**
     * TV: community episode orders from TMDB episode groups (e.g. "Chronological", "Story arcs").
     * Each named group is its own track, labelled Community (user-made, one source each); several
     * groups of the same kind are all offered — never merged. On demand when a show's path opens.
     */
    /** Attach (or refresh) reference-order tracks for one franchise; matched by ids only, off the main thread. */
    suspend fun attachReferenceOrders(franchiseKey: String) {
        val f = _state.value.franchises.firstOrNull { it.key == franchiseKey } ?: return
        val refs = com.nuvio.app.features.atlas.expansion.AtlasWork.run { com.nuvio.app.features.atlas.expansion.ReferenceOrders.tracksFor(f) } ?: return
        if (refs.isEmpty() && f.tracks.none { it.reference }) return
        _state.value = _state.value.copy(franchises = _state.value.franchises.map {
            if (it.key == franchiseKey) it.copy(tracks = it.tracks.filter { t -> !t.reference } + refs) else it
        })
    }

    suspend fun loadEpisodeGroups(franchiseKey: String) {
        val f = _state.value.franchises.firstOrNull { it.key == franchiseKey } ?: return
        if (!franchiseKey.startsWith("tmdb:tv:") || f.tracks.any { !it.reference }) return
        val id = franchiseKey.removePrefix("tmdb:tv:").toIntOrNull() ?: return
        val list = runCatching {
            json.decodeFromString<EpisodeGroups>(tmdbText("tv/$id/episode_groups", 7 * 86_400_000L) ?: return).results
        }.getOrNull() ?: return
        val typeName = mapOf(1 to "Original air date", 2 to "Absolute", 3 to "DVD", 4 to "Digital", 5 to "Story arc", 6 to "Production", 7 to "TV")
        val tracks = list.filter { it.type != 1 && it.groupCount > 0 }.take(4).mapNotNull { g ->
            val detail = runCatching {
                json.decodeFromString<EpisodeGroupDetail>(tmdbText("tv/episode_group/${g.id}", 7 * 86_400_000L) ?: return@mapNotNull null)
            }.getOrNull() ?: return@mapNotNull null
            val outline = detail.groups.sortedBy { it.order }.map { "${it.name.ifBlank { "Part ${it.order + 1}" }} · ${it.episodes.size} episodes" }
            if (outline.isEmpty()) null else AtlasTrack(
                name = g.name.ifBlank { typeName[g.type] ?: "Community order" },
                confidence = AtlasConfidence.COMMUNITY,
                sources = listOf("TMDB episode group (${typeName[g.type] ?: "custom"}, user-made)"),
                keys = emptyList(), outline = outline,
            )
        }
        if (tracks.isEmpty()) return
        _state.value = _state.value.copy(franchises = _state.value.franchises.map { if (it.key == franchiseKey) it.copy(tracks = tracks + it.tracks.filter { t -> t.reference }) else it })
    }

    @Serializable private data class EpisodeGroups(val results: List<EpisodeGroupRef> = emptyList())
    @Serializable private data class EpisodeGroupRef(
        val id: String, val name: String = "", val type: Int = 0,
        @kotlinx.serialization.SerialName("group_count") val groupCount: Int = 0,
    )
    @Serializable private data class EpisodeGroupDetail(val groups: List<EpisodeSection> = emptyList())
    @Serializable private data class EpisodeSection(val name: String = "", val order: Int = 0, val episodes: List<EpisodeStub> = emptyList())
    @Serializable private data class EpisodeStub(val id: Int = 0)

    // ------------------------------------------------------------------ DTOs

    @Serializable private data class TmdbMovie(
        @SerialName("belongs_to_collection") val collection: TmdbRef? = null,
        val runtime: Int? = null,
    )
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
    @Serializable private data class TmdbGenre(val id: Int = 0)
    @Serializable private data class TmdbTv(
        val name: String? = null,
        val genres: List<TmdbGenre> = emptyList(),
        @SerialName("origin_country") val originCountry: List<String> = emptyList(),
        @SerialName("original_language") val originalLanguage: String? = null,
        @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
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
        /** minutes per episode */
        val duration: Int? = null,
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
        /** A confirmed partial date as AniList states it ("2027", "Mar 2027"); null when full or none. */
        fun partial(): String? = when {
            iso() != null || year == null -> null
            month != null -> "${listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec").getOrElse(month - 1) { "" }} $year".trim()
            else -> year.toString()
        }
    }

    private fun String.pretty(): String = when (this) {
        "TV" -> "TV"; "TV_SHORT" -> "TV short"; "MOVIE" -> "Movie"; "SPECIAL" -> "Special"
        "OVA" -> "OVA"; "ONA" -> "ONA"; "MUSIC" -> "Music"; "NOVEL" -> "Light novel"; "ONE_SHOT" -> "One-shot"; "MANGA" -> "Manga"; else -> lowercase().replaceFirstChar { it.uppercase() }
    }
}
