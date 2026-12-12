package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.addons.httpPostJson
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import com.nuvio.app.features.anidrama.AniDramaTime
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import com.nuvio.app.features.watched.WatchedRepository
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Builds a franchise "universe" on demand (Explorer / Bridge / Radar), only when one of those screens
 * is opened. AniList relations (anime + manga + novels) and TMDB collections / seasons, through the
 * same disk cache as Atlas (offline: the saved answers). Identity is always by provider id: nothing is
 * merged across providers by title, and a TMDB title is never matched to AniList by name.
 */
object AtlasUniverseRepository {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private const val ANILIST = "https://graphql.anilist.co"
    private const val TMDB = "https://api.themoviedb.org/3/"
    private const val ID_MAP_URL = "https://arm.haglund.dev/api/v2/ids?include=anilist,kitsu"

    /** Bounds: at most this many AniList entries are fetched per universe (others are shown as leaves). */
    private const val MAX_FETCH = 10
    private const val MAX_DEPTH = 3
    private val aniListPermits = Semaphore(2)

    private val memory = HashMap<String, Universe>()

    private const val QUERY = """
        query (${'$'}id: Int, ${'$'}idMal: Int, ${'$'}type: MediaType) {
          Media(id: ${'$'}id, idMal: ${'$'}idMal, type: ${'$'}type) {
            id idMal type format status source episodes chapters volumes duration isAdult countryOfOrigin
            title { english romaji } coverImage { large } startDate { year month day }
            relations { edges { relationType node {
              id idMal type format status source episodes chapters volumes duration isAdult countryOfOrigin
              title { english romaji } coverImage { large } startDate { year month day }
            } } }
          }
        }
    """

    // ------------------------------------------------------------------ resolving a seed

    /** The AniList id behind a seed, when there's a reliable id link (never by title). */
    suspend fun aniListIdOf(seed: AtlasSeed): Int? {
        val id = seed.franchiseKey ?: seed.id
        val parts = id.split(':')
        return when (parts.firstOrNull()) {
            "anilist" -> parts.getOrNull(1)?.toIntOrNull()
            "mal" -> parts.getOrNull(1)?.toIntOrNull()?.let { mal -> media(null, mal)?.id }
            "kitsu" -> parts.getOrNull(1)?.toIntOrNull()?.let { k -> runCatching { kitsuToAniList(listOf(k))[k] }.getOrNull() }
            else -> null
        }
    }

    /**
     * Story Bridge: the AniList universe behind a seed — directly, or for a TMDB / IMDb title through the Wikidata
     * id link in the Knowledge Base (one-to-one, never by title). Falls back to [universe] (TMDB) when there's none.
     */
    suspend fun bridgeUniverse(seed: AtlasSeed): Universe? {
        val u = universe(seed)
        if (u?.rootKey?.startsWith("anilist:") == true) return u
        val id = seed.franchiseKey ?: seed.id
        val al = runCatching {
            when {
                u?.rootKey?.startsWith("tmdb:tv:") == true -> KnowledgeBase.aniListForExternal("tmdbTv", u.rootKey.removePrefix("tmdb:tv:"))
                id.startsWith("tmdb:tv:") -> KnowledgeBase.aniListForExternal("tmdbTv", id.removePrefix("tmdb:tv:"))
                id.startsWith("tmdb:movie:") -> KnowledgeBase.aniListForExternal("tmdbMovie", id.removePrefix("tmdb:movie:"))
                id.startsWith("tmdb:") && seed.type == "movie" -> KnowledgeBase.aniListForExternal("tmdbMovie", id.removePrefix("tmdb:"))
                id.startsWith("tmdb:") -> KnowledgeBase.aniListForExternal("tmdbTv", id.removePrefix("tmdb:"))
                id.startsWith("tt") -> KnowledgeBase.aniListForExternal("imdb", id.substringBefore(':'))
                else -> null
            }
        }.getOrNull() ?: return u
        val key = "bridge|anilist:$al"
        memory[key]?.let { return it }
        return (runCatching { aniList(al) }.getOrNull() ?: return u).also { memory[key] = it }.let { withAtlasProgress(it) }
    }

    /** Builds (or reuses this session's copy of) the universe around a seed; null = no reliable id. */
    suspend fun universe(seed: AtlasSeed, force: Boolean = false): Universe? {
        val cacheKey = seed.franchiseKey ?: seed.id
        if (!force) memory[cacheKey]?.let { return withAtlasProgress(it) }
        val built = aniListIdOf(seed)?.let { aniList(it) } ?: tmdb(seed)
        if (built != null) memory[cacheKey] = built
        return built?.let { withAtlasProgress(it) }
    }

    /** The Atlas graph's progress for the same entries (one answer per entry on every screen). */
    private fun withAtlasProgress(u: Universe): Universe = overlayProgress(
        u, com.nuvio.app.features.atlas.AtlasRepository.state.value.franchises.flatMap { it.entries }.associateBy { it.key },
    )

    // ------------------------------------------------------------------ AniList

    private suspend fun media(id: Int?, idMal: Int? = null): AniMedia? {
        // a MAL id is only unique within anime (or manga): Cinema ids are anime
        val vars = if (id != null) """{"id":$id}""" else """{"idMal":$idMal,"type":"ANIME"}"""
        val body = json.encodeToString(Req.serializer(), Req(QUERY.trimIndent(), json.parseToJsonElement(vars)))
        val key = "atlasx|anilist|" + (id?.let { "id:$it" } ?: "mal:$idMal")
        val text = aniListPermits.withPermit {
            AniDramaDiskCache.text(key, 3 * AniDramaDiskCache.DAY, survivesRefresh = true) { httpPostJson(ANILIST, body) }
        }
        return json.decodeFromString<Resp>(text).data?.media
    }

    /**
     * Watched episodes per AniList / MAL id from Cinema history (AniList, MAL and Kitsu ids), counted the same way
     * as the Atlas graph (AtlasProgressRules: per episode; a tracker's single mark N = episodes 1..N).
     */
    private suspend fun watchedByAniList(): Pair<Map<Int, Int>, Map<Int, Int>> {
        val items = WatchedRepository.uiState.value.items
        val kitsuIds = items.mapNotNull { w -> w.id.takeIf { it.startsWith("kitsu:") }?.split(':')?.getOrNull(1)?.toIntOrNull() }.distinct()
        val kitsuMap = if (kitsuIds.isEmpty()) emptyMap() else runCatching { kitsuToAniList(kitsuIds) }.getOrDefault(emptyMap())
        val (ani, mal) = com.nuvio.app.features.atlas.AtlasProgressRules.animeEpisodes(items, kitsuMap)
        return ani.mapValues { com.nuvio.app.features.atlas.AtlasProgressRules.knownEpisodes(it.value) } to
            mal.mapValues { com.nuvio.app.features.atlas.AtlasProgressRules.knownEpisodes(it.value) }
    }

    private fun AniMedia.kind(): MediaKind = when {
        type == "ANIME" -> MediaKind.ANIME
        format == "NOVEL" -> MediaKind.NOVEL
        format == "ONE_SHOT" -> MediaKind.ONE_SHOT
        countryOfOrigin == "KR" -> MediaKind.MANHWA
        countryOfOrigin == "CN" || countryOfOrigin == "TW" -> MediaKind.MANHUA
        else -> MediaKind.MANGA
    }

    private fun linkType(relation: String?): LinkType? = when (relation) {
        "SEQUEL" -> LinkType.SEQUEL
        "PREQUEL" -> LinkType.PREQUEL
        "PARENT" -> LinkType.PARENT
        "SIDE_STORY" -> LinkType.SIDE_STORY
        "SPIN_OFF" -> LinkType.SPIN_OFF
        "ALTERNATIVE" -> LinkType.ALTERNATIVE
        "ADAPTATION" -> LinkType.ADAPTATION
        "SOURCE" -> LinkType.SOURCE
        "SUMMARY", "COMPILATION" -> LinkType.RECAP
        else -> null // CHARACTER / OTHER / CONTAINS are not franchise links
    }

    private fun AniMedia.node(watched: Map<Int, Int>, watchedMal: Map<Int, Int>): UNode {
        val k = kind()
        val seen = (watched[id] ?: 0).coerceAtLeast(idMal?.let { watchedMal[it] } ?: 0)
        val progress = when {
            k.reading -> NodeProgress.NOT_TRACKED_HERE
            seen > 0 && (format == "MOVIE" || (episodes != null && seen >= episodes)) -> NodeProgress.WATCHED
            seen > 0 -> NodeProgress.STARTED
            status == "NOT_YET_RELEASED" -> NodeProgress.UPCOMING
            else -> NodeProgress.NOT_STARTED
        }
        val d = startDate
        return UNode(
            key = "anilist:$id", provider = "AniList", providerId = id.toString(), kind = k,
            format = format?.pretty(), title = title?.best() ?: "Untitled", cover = coverImage?.large,
            date = d?.iso(), dateText = d?.text(), precision = d?.precision() ?: DatePrecision.NONE,
            releaseStatus = status, episodes = episodes, chapters = chapters, volumes = volumes,
            unitMinutes = duration, progress = progress, watchedUnits = seen,
            openId = if (k.reading) null else "anilist:$id", openType = if (format == "MOVIE") "movie" else "series",
            aniListId = id, malId = idMal, sourceMaterial = source,
        )
    }

    /**
     * BFS from the root over AniList's own relations: story links first, at most $MAX_FETCH entries
     * fetched and $MAX_DEPTH steps deep; entries beyond that appear as leaves (their own links unknown).
     * A visited set guards against cycles. Adult entries are left out.
     */
    suspend fun aniList(rootId: Int): Universe? {
        val (watched, watchedMal) = watchedByAniList()
        val now = AniDramaTime.nowEpochMs()
        val fetched = LinkedHashMap<Int, AniMedia>()
        val leaves = HashMap<Int, AniMedia>()
        val links = ArrayList<ULink>()
        val gaps = ArrayList<String>()
        val depth = HashMap<Int, Int>().apply { put(rootId, 0) }
        val queue = ArrayDeque(listOf(rootId))
        var failed = false
        while (queue.isNotEmpty() && fetched.size < MAX_FETCH) {
            val id = queue.removeFirst()
            if (id in fetched) continue
            val m = runCatching { media(id) }.getOrNull()
            if (m == null) { failed = true; if (id == rootId) return null; continue }
            if (m.isAdult == true) continue
            fetched[id] = m
            val d = depth[id] ?: 0
            m.relations?.edges.orEmpty().forEach { e ->
                val n = e.node ?: return@forEach
                if (n.isAdult == true) return@forEach
                val type = linkType(e.relationType) ?: return@forEach
                links += ULink("anilist:${m.id}", "anilist:${n.id}", type, "AniList relations", retrievedAtMs = now)
                if (n.id !in fetched) leaves[n.id] = n
                if (n.id !in depth && d + 1 <= MAX_DEPTH) {
                    depth[n.id] = d + 1
                    // story links first, so the main line is complete before side branches
                    if (type.story) queue.addFirst(n.id) else queue.addLast(n.id)
                }
            }
        }
        if (queue.any { it !in fetched }) gaps += "Explored the closest ${fetched.size} entries; more links exist further out"
        if (failed) gaps += "Some entries couldn't be loaded right now (saved answers are used when offline)"
        val all = leaves + fetched
        val nodes = all.values.associate { m -> "anilist:${m.id}" to m.node(watched, watchedMal) }
        val root = nodes["anilist:$rootId"] ?: return null
        val noDate = nodes.values.count { it.precision == DatePrecision.NONE && it.progress != NodeProgress.WATCHED }
        if (noDate > 0) gaps += "$noDate ${if (noDate == 1) "entry has" else "entries have"} no date yet"
        return Universe(
            rootKey = root.key, title = root.title, nodes = nodes,
            links = links.distinctBy { Triple(it.from, it.to, it.type) }, gaps = gaps, fromCache = false,
        )
    }

    private suspend fun kitsuToAniList(kitsuIds: List<Int>): Map<Int, Int> {
        if (kitsuIds.isEmpty()) return emptyMap()
        val out = HashMap<Int, Int>()
        // the general Knowledge Base download first (anime-offline-database, ODbL): no per-title request
        val local = runCatching { KnowledgeBase.aniListForKitsu() }.getOrDefault(emptyMap())
        kitsuIds.forEach { k -> local[k]?.let { out[k] = it } }
        kitsuIds.distinct().filter { it !in out }.sorted().chunked(100).forEach { chunk ->
            val body = chunk.joinToString(",", "[", "]") { "{\"kitsu\":$it}" }
            // same cache key as Atlas and Ani-Drama, so the answer is shared
            val text = AniDramaDiskCache.text("$ID_MAP_URL|$body", 7 * AniDramaDiskCache.DAY, survivesRefresh = true) { httpPostJson(ID_MAP_URL, body) }
            val arr = json.parseToJsonElement(text) as? JsonArray ?: return@forEach
            arr.forEachIndexed { i, el ->
                val ani = ((el as? JsonObject)?.get("anilist") as? JsonPrimitive)?.content?.toIntOrNull()
                val k = chunk.getOrNull(i)
                if (ani != null && k != null) out[k] = ani
            }
        }
        return out
    }

    // ------------------------------------------------------------------ TMDB

    internal suspend fun tmdbText(endpoint: String, maxAgeMs: Long): String? {
        val key = TmdbSettingsRepository.effectiveApiKey().takeIf { it.isNotBlank() } ?: return null
        val url = "$TMDB$endpoint?api_key=$key&language=en-US"
        // the same cache key Atlas uses, so answers are shared (and the key never lands in it)
        return AniDramaDiskCache.text("atlas|tmdb|$endpoint", maxAgeMs, survivesRefresh = true) { httpGetText(url) }
    }

    /** Same, with extra query parameters (e.g. TMDB find's external_source). */
    internal suspend fun tmdbTextWith(endpoint: String, query: String, maxAgeMs: Long): String? {
        val key = TmdbSettingsRepository.effectiveApiKey().takeIf { it.isNotBlank() } ?: return null
        val url = "$TMDB$endpoint?api_key=$key&language=en-US&$query"
        return AniDramaDiskCache.text("atlas|tmdb|$endpoint?$query", maxAgeMs, survivesRefresh = true) { httpGetText(url) }
    }

    private fun img(path: String?) = path?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w342$it" }

    private fun dateOf(s: String?): Triple<String?, String?, DatePrecision> {
        val d = s?.takeIf { it.isNotBlank() } ?: return Triple(null, null, DatePrecision.NONE)
        return if (Regex("\\d{4}-\\d{2}-\\d{2}").matches(d)) Triple(d, d, DatePrecision.DAY) else Triple(null, d, DatePrecision.YEAR)
    }

    /** Movies: the TMDB collection, in release order. TV: seasons and specials. No adaptations (TMDB doesn't state them). */
    private suspend fun tmdb(seed: AtlasSeed): Universe? {
        val now = AniDramaTime.nowEpochMs()
        val today = AniDramaTime.todayIso()
        val key = seed.franchiseKey
        val isMovie = key?.startsWith("tmdb:collection:") == true || (key == null && seed.type == "movie")
        if (isMovie) {
            val collectionId = key?.removePrefix("tmdb:collection:")?.toIntOrNull() ?: run {
                val tmdbId = runCatching { TmdbService.ensureTmdbId(seed.id, "movie") }.getOrNull() ?: return null
                val movie = json.decodeFromString<TMovie>(tmdbText("movie/$tmdbId", 14 * AniDramaDiskCache.DAY) ?: return null)
                movie.collection?.id ?: return singleMovie(seed, tmdbId, movie, now)
            }
            val col = json.decodeFromString<TCollection>(tmdbText("collection/$collectionId", 7 * AniDramaDiskCache.DAY) ?: return null)
            val watchedIds = watchedTmdb("movie")
            val parts = col.parts.sortedWith(compareBy({ it.releaseDate.isNullOrBlank() }, { it.releaseDate }))
            val nodes = parts.map { p ->
                val (d, t, prec) = dateOf(p.releaseDate)
                UNode(
                    key = "tmdb:movie:${p.id}", provider = "TMDB", providerId = p.id.toString(), kind = MediaKind.MOVIE,
                    format = "Movie", title = p.title ?: "Untitled", cover = img(p.posterPath), date = d, dateText = t, precision = prec,
                    releaseStatus = if (d != null && d > today) "NOT_YET_RELEASED" else null,
                    progress = when {
                        p.id.toString() in watchedIds -> NodeProgress.WATCHED
                        d == null || d > today -> NodeProgress.UPCOMING
                        else -> NodeProgress.NOT_STARTED
                    },
                    openId = "tmdb:${p.id}", openType = "movie",
                )
            }
            val links = nodes.zipWithNext { a, b -> ULink(a.key, b.key, LinkType.SEQUEL, "TMDB collection (release order)", retrievedAtMs = now) }
            val gaps = buildList {
                add("TMDB lists the collection in release order; it doesn't state story order or adaptations")
                val undated = nodes.count { it.precision == DatePrecision.NONE }
                if (undated > 0) add("$undated ${if (undated == 1) "part has" else "parts have"} no release date yet")
            }
            return Universe(nodes.firstOrNull()?.key ?: return null, col.name ?: seed.name, nodes.associateBy { it.key }, links, gaps, false)
        }
        val tmdbId = key?.removePrefix("tmdb:tv:")?.toIntOrNull()?.toString()
            ?: runCatching { TmdbService.ensureTmdbId(seed.id, "tv") }.getOrNull() ?: return null
        val tv = json.decodeFromString<TTv>(tmdbText("tv/$tmdbId", 2 * AniDramaDiskCache.DAY) ?: return null)
        val seen = watchedEpisodesOf(tmdbId)
        val kind = tvKind(tv)
        val rootKey = "tmdb:tv:$tmdbId"
        val root = UNode(
            key = rootKey, provider = "TMDB", providerId = tmdbId, kind = kind, format = "Series", title = tv.name ?: seed.name,
            cover = img(tv.posterPath), date = null, dateText = null, precision = DatePrecision.NONE, releaseStatus = tv.status,
            progress = if (seen.isEmpty()) NodeProgress.NOT_STARTED else NodeProgress.STARTED, openId = "tmdb:$tmdbId", openType = "series",
        )
        val seasons = tv.seasons.sortedBy { if (it.seasonNumber == 0) Int.MAX_VALUE else it.seasonNumber }.map { s ->
            val (d, t, prec) = dateOf(s.airDate)
            val watchedHere = seen[s.seasonNumber] ?: 0
            UNode(
                key = "$rootKey:s${s.seasonNumber}", provider = "TMDB", providerId = "$tmdbId/${s.seasonNumber}", kind = kind,
                format = if (s.seasonNumber == 0) "Specials" else "Season ${s.seasonNumber}", title = s.name ?: "Season ${s.seasonNumber}",
                cover = img(s.posterPath) ?: root.cover, date = d, dateText = t, precision = prec,
                releaseStatus = if (d == null || d > today) "NOT_YET_RELEASED" else null, episodes = s.episodeCount.takeIf { it > 0 },
                unitMinutes = tv.episodeRunTime.filter { it > 0 }.takeIf { it.isNotEmpty() }?.let { it.sum() / it.size },
                progress = when {
                    s.episodeCount > 0 && watchedHere >= s.episodeCount -> NodeProgress.WATCHED
                    watchedHere > 0 -> NodeProgress.STARTED
                    d == null || d > today -> NodeProgress.UPCOMING
                    else -> NodeProgress.NOT_STARTED
                },
                watchedUnits = watchedHere, openId = "tmdb:$tmdbId", openType = "series",
            )
        }
        val links = seasons.map { ULink(rootKey, it.key, if (it.format == "Specials") LinkType.SPECIALS else LinkType.SEASON, "TMDB seasons", retrievedAtMs = now) } +
            seasons.filter { it.format != "Specials" }.zipWithNext { a, b -> ULink(a.key, b.key, LinkType.SEQUEL, "TMDB season order", retrievedAtMs = now) }
        val gaps = listOf("TMDB lists seasons and specials; it doesn't state spin-offs, source works or adaptations")
        return Universe(rootKey, root.title, (listOf(root) + seasons).associateBy { it.key }, links, gaps, false)
    }

    private fun singleMovie(seed: AtlasSeed, tmdbId: String, movie: TMovie, now: Long): Universe {
        val node = UNode(
            key = "tmdb:movie:$tmdbId", provider = "TMDB", providerId = tmdbId, kind = MediaKind.MOVIE, format = "Movie",
            title = seed.name, cover = seed.poster, date = null, dateText = null, precision = DatePrecision.NONE, releaseStatus = null,
            progress = NodeProgress.NOT_STARTED, openId = "tmdb:$tmdbId", openType = "movie", unitMinutes = movie.runtime,
        )
        return Universe(node.key, seed.name, mapOf(node.key to node), emptyList(), listOf("TMDB doesn't list this movie in a collection, so no related entries are known"), false)
    }

    internal suspend fun watchedTmdb(type: String): Set<String> =
        WatchedRepository.uiState.value.items.filter { it.type == type && it.season == null }.map { it.id }.distinct().take(60)
            .mapNotNull { runCatching { TmdbService.ensureTmdbId(it, type) }.getOrNull() }.toSet()

    /** Watched episodes per season for one TMDB show (history ids are matched by TMDB id, never by name). */
    internal suspend fun watchedEpisodesOf(tmdbId: String): Map<Int, Int> = watchedEpisodeSet(tmdbId)
        .groupBy { it.first }.mapValues { it.value.size }

    /** (season, episode) pairs you've watched of one TMDB show. */
    internal suspend fun watchedEpisodeSet(tmdbId: String): Set<Pair<Int, Int>> {
        val items = WatchedRepository.uiState.value.items.filter { it.season != null && it.episode != null }
        // every show in your history (was the first 40 ids only, so a show further down counted as unwatched);
        // anime ids can't be this TMDB show, and the exact TMDB id needs no lookup
        val ids = items.map { it.id }.distinct().filter { !it.startsWith("anilist:") && !it.startsWith("mal:") && !it.startsWith("kitsu:") }.take(150)
        val matching = ids.filter { id -> id == "tmdb:$tmdbId" || runCatching { TmdbService.ensureTmdbId(id, "tv") }.getOrNull() == tmdbId }.toSet()
        return items.filter { it.id in matching }.map { it.season!! to it.episode!! }.toSet()
    }

    private fun tvKind(tv: TTv): MediaKind = when {
        tv.genres.any { it.id == 16 } && ("JP" in tv.originCountry || tv.originalLanguage == "ja") -> MediaKind.ANIME
        tv.genres.any { it.id == 16 } -> MediaKind.TV
        tv.originCountry.any { it in setOf("KR", "CN", "TW", "HK", "TH", "JP", "PH", "VN", "SG", "MY", "ID") } -> MediaKind.DRAMA
        else -> MediaKind.TV
    }

    // ------------------------------------------------------------------ DTOs

    @Serializable private data class Req(val query: String, val variables: kotlinx.serialization.json.JsonElement)
    @Serializable private data class Resp(val data: Data? = null)
    @Serializable private data class Data(@SerialName("Media") val media: AniMedia? = null)
    @Serializable internal data class AniMedia(
        val id: Int,
        val idMal: Int? = null,
        val type: String? = null,
        val format: String? = null,
        val status: String? = null,
        val source: String? = null,
        val episodes: Int? = null,
        val chapters: Int? = null,
        val volumes: Int? = null,
        val duration: Int? = null,
        val isAdult: Boolean? = null,
        val countryOfOrigin: String? = null,
        val title: AniTitle? = null,
        val coverImage: AniCover? = null,
        val startDate: AniDate? = null,
        val relations: AniRelations? = null,
    )
    @Serializable internal data class AniRelations(val edges: List<AniEdge> = emptyList())
    @Serializable internal data class AniEdge(val relationType: String? = null, val node: AniMedia? = null)
    @Serializable internal data class AniTitle(val english: String? = null, val romaji: String? = null) {
        fun best() = english?.takeIf { it.isNotBlank() } ?: romaji
    }
    @Serializable internal data class AniCover(val large: String? = null)
    @Serializable internal data class AniDate(val year: Int? = null, val month: Int? = null, val day: Int? = null) {
        fun iso(): String? = if (year != null && month != null && day != null)
            "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}" else null
        fun precision(): DatePrecision = when {
            iso() != null -> DatePrecision.DAY
            year != null && month != null -> DatePrecision.MONTH
            year != null -> DatePrecision.YEAR
            else -> DatePrecision.NONE
        }
        fun text(): String? = iso() ?: when {
            year == null -> null
            month != null -> "${MONTHS.getOrElse(month - 1) { "" }} $year".trim()
            else -> year.toString()
        }
    }

    @Serializable private data class TMovie(
        @SerialName("belongs_to_collection") val collection: TRef? = null,
        val runtime: Int? = null,
    )
    @Serializable private data class TRef(val id: Int? = null)
    @Serializable private data class TCollection(
        val name: String? = null,
        val parts: List<TPart> = emptyList(),
    )
    @Serializable private data class TPart(
        val id: Int,
        val title: String? = null,
        @SerialName("release_date") val releaseDate: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
    )
    @Serializable private data class TGenre(val id: Int = 0)
    @Serializable private data class TTv(
        val name: String? = null,
        val status: String? = null,
        val genres: List<TGenre> = emptyList(),
        @SerialName("origin_country") val originCountry: List<String> = emptyList(),
        @SerialName("original_language") val originalLanguage: String? = null,
        @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
        @SerialName("poster_path") val posterPath: String? = null,
        val seasons: List<TSeason> = emptyList(),
    )
    @Serializable private data class TSeason(
        @SerialName("season_number") val seasonNumber: Int = 0,
        @SerialName("episode_count") val episodeCount: Int = 0,
        @SerialName("air_date") val airDate: String? = null,
        val name: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
    )

    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    private fun String.pretty(): String = when (this) {
        "TV" -> "TV"; "TV_SHORT" -> "TV short"; "MOVIE" -> "Movie"; "SPECIAL" -> "Special"; "OVA" -> "OVA"; "ONA" -> "ONA"
        "MUSIC" -> "Music"; "NOVEL" -> "Light novel"; "ONE_SHOT" -> "One-shot"; "MANGA" -> "Manga"
        else -> lowercase().replaceFirstChar { it.uppercase() }
    }
}
