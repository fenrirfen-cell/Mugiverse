package com.nuvio.app.features.anidrama

import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * How far you are in the anime of a book, for the book's page in Library. Only what this profile watched here is read,
 * and nothing is sent: the public ids of the anime come in, episodes go back. Seasons follow each other, so an episode
 * is counted from the very first one.
 */
object MugiAnimeLink {
    /** One season as AniList lists it. [episodes] is null while it's still airing. */
    data class Part(val aniList: Int, val mal: Int?, val title: String, val cover: String?, val episodes: Int?)

    data class Episode(
        val n: Int, val name: String?, val picture: String?, val story: String?, val date: String?,
        val watched: Boolean, val fraction: Float, val minutesLeft: Int?,
    )

    data class Result(val episodes: List<Episode>, val touchedAt: Long)

    /** An episode that Library asked to play; the app's own player flow picks it up. */
    val play = MutableStateFlow<ContinueWatchingItem?>(null)

    /**
     * The saved watch history as it lies on this phone, for when Library is open and Cinema hasn't started yet. Cinema's
     * own lists are never started from here: without its storage they would load empty and stay empty.
     */
    var savedWatched: () -> String? = { null }
    var savedProgress: () -> String? = { null }

    private fun watchedItems(): List<com.nuvio.app.features.watched.WatchedItem> {
        val live = WatchedRepository.uiState.value
        if (live.isLoaded) return live.items
        val p = savedWatched()?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString<com.nuvio.app.features.watched.StoredWatchedPayload>(it) }.getOrNull() } ?: return emptyList()
        return p.items + p.providerPayloads.values.flatMap { it.items + com.nuvio.app.features.watched.expandProviderWatchedItems(it.itemGroups) }
    }

    private fun progressEntries(): List<WatchProgressEntry> = WatchProgressRepository.uiState.value.entries.ifEmpty {
        savedProgress()?.takeIf { it.isNotBlank() }?.let { com.nuvio.app.features.watchprogress.WatchProgressCodec.decodeEntries(it) }.orEmpty()
    }

    internal data class Ids(val kitsu: String?, val mal: String?, val imdb: String?, val tmdb: String?)

    private val json = Json { ignoreUnknownKeys = true }

    private class Known(val ids: List<Ids>, val videos: List<MetaVideo>, val type: String?, val id: String?)
    private val known = HashMap<Int, Known>()

    /** Pure (tested): what an id map row says. */
    internal fun idsOf(row: JsonObject?): Ids {
        fun s(k: String) = (row?.get(k) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
        return Ids(s("kitsu"), s("myanimelist"), s("imdb")?.takeIf { it.startsWith("tt") }, s("themoviedb"))
    }

    /** Pure (tested): where season [i] starts, counted from the first episode of all. */
    internal fun offset(parts: List<Int?>, i: Int): Int = parts.take(i).sumOf { it ?: 0 }

    /**
     * Pure (tested): the episode a saved one is, counted from the very first. [parent] is its show's id; [shared] are the
     * ids that stand for all seasons together, [own] the ones of each season. [videos] are the (season, episode) pairs of
     * the shared show in order.
     */
    internal fun place(
        parent: String, season: Int?, episode: Int?, parts: List<Int?>, own: List<Set<String>>, shared: Set<String>, videos: List<Pair<Int, Int>>,
    ): Int? {
        val e = episode ?: return null
        if (e < 1 || season == 0) return null
        if (parent in shared) {
            val s = season ?: 1
            videos.indexOf(s to e).let { if (it >= 0) return it + 1 }
            if (videos.isNotEmpty()) return null
            return if (s <= parts.size || s == 1) offset(parts, s - 1) + e else null
        }
        val i = own.indexOfFirst { parent in it }
        if (i < 0) return null
        return offset(parts, i) + e
    }

    /** Pure (tested): the names and texts of a show may only be shown when its episodes are the same ones. */
    internal fun same(parts: List<Int?>, videos: Int): Boolean {
        if (videos == 0) return false
        val sure = parts.filterNotNull().sum()
        return if (parts.any { it == null }) videos >= sure else videos == sure
    }

    private suspend fun look(parts: List<Part>): Known {
        val key = parts.first().aniList
        synchronizedGet(key)?.let { if (it.ids.size == parts.size) return it }
        val body = parts.joinToString(",", "[", "]") { "{\"anilist\":${it.aniList}}" }
        val url = "https://arm.haglund.dev/api/v2/ids?include=anilist,kitsu,imdb,themoviedb,myanimelist"
        val rows = quiet {
            json.parseToJsonElement(
                AniDramaDiskCache.text("$url|$body", 7 * AniDramaDiskCache.DAY, survivesRefresh = true) { com.nuvio.app.features.addons.httpPostJson(url, body) },
            ) as? JsonArray
        }
        val ids = parts.mapIndexed { i, p -> idsOf(rows?.getOrNull(i) as? JsonObject).let { if (it.mal == null && p.mal != null) it.copy(mal = p.mal.toString()) else it } }
        // the whole show under one id: Cinemeta's public list, asked directly, so it works before Cinema has started too
        val imdb = ids.firstNotNullOfOrNull { it.imdb }
        val videos = if (imdb == null) emptyList() else quiet {
            val meta = "https://v3-cinemeta.strem.io/meta/series/$imdb.json"
            val root = json.parseToJsonElement(AniDramaDiskCache.text(meta, 2 * AniDramaDiskCache.DAY) { com.nuvio.app.features.addons.httpGetText(meta) }) as? JsonObject
            ((root?.get("meta") as? JsonObject)?.get("videos") as? JsonArray)?.mapNotNull(::video)
        }.orEmpty().distinctBy { it.season to it.episode }.sortedWith(compareBy({ it.season }, { it.episode }))
        val type = if (videos.isEmpty()) null else "series"
        val id = if (videos.isEmpty()) null else imdb
        return Known(ids, videos, type, id).also { if (rows != null && videos.isNotEmpty()) known[key] = it }
    }

    private fun synchronizedGet(key: Int): Known? = known[key]

    private suspend fun <T> quiet(run: suspend () -> T?): T? = try {
        run()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Pure (tested): one episode of a public list; specials aren't counted. */
    internal fun video(e: kotlinx.serialization.json.JsonElement): MetaVideo? {
        val o = e as? JsonObject ?: return null
        fun s(vararg k: String) = k.firstNotNullOfOrNull { (o[it] as? JsonPrimitive)?.contentOrNull?.takeIf { v -> v.isNotBlank() && v != "null" } }
        val season = s("season")?.toIntOrNull()?.takeIf { it >= 1 } ?: return null
        val episode = (s("episode") ?: s("number"))?.toIntOrNull()?.takeIf { it >= 1 } ?: return null
        return MetaVideo(
            id = s("id") ?: return null, title = s("name", "title").orEmpty(), released = s("released", "firstAired"), thumbnail = s("thumbnail"),
            season = season, episode = episode, overview = s("overview", "description"),
        )
    }

    private class Saved(val parents: List<Set<String>>, val shared: Set<String>, val order: List<Pair<Int, Int>>)

    private fun saved(parts: List<Part>, k: Known): Saved {
        val first = k.ids.first()
        // the list's own id counts for all seasons together, and so does the first season's
        val shared = setOfNotNull(k.id, first.imdb, first.tmdb?.let { "tmdb:$it" })
        val own = parts.mapIndexed { i, p ->
            val m = k.ids[i]
            setOfNotNull("anilist:${p.aniList}", m.kitsu?.let { "kitsu:$it" }, m.mal?.let { "mal:$it" }, m.imdb, m.tmdb?.let { "tmdb:$it" }) - shared
        }
        return Saved(own, shared, k.videos.map { it.season!! to it.episode!! })
    }

    suspend fun progress(parts: List<Part>): Result? {
        if (parts.isEmpty()) return null
        val k = look(parts)
        val s = saved(parts, k)
        val counts = parts.map { it.episodes }
        fun at(parent: String, season: Int?, episode: Int?) = place(parent, season, episode, counts, s.parents, s.shared, s.order)
        val seen = HashSet<Int>()
        var touched = 0L
        watchedItems().forEach { w -> at(w.id, w.season, w.episode)?.let { seen += it; touched = maxOf(touched, w.markedAtEpochMs) } }
        val open = HashMap<Int, WatchProgressEntry>()
        progressEntries().forEach { e ->
            val n = at(e.parentMetaId, e.seasonNumber, e.episodeNumber) ?: return@forEach
            touched = maxOf(touched, e.lastUpdatedEpochMs)
            if (e.isEffectivelyCompleted) seen += n else if (e.progressFraction > 0.02f) open[n] = e
        }
        val sure = same(counts, k.videos.size)
        val total = if (counts.any { it == null }) maxOf(k.videos.size, offset(counts, counts.size), seen.maxOrNull() ?: 0, open.keys.maxOrNull() ?: 0) else offset(counts, counts.size)
        val now = com.nuvio.app.features.trakt.TraktPlatformClock.nowEpochMs()
        val today = kotlin.time.Instant.fromEpochMilliseconds(now).toString().take(10)
        val list = (1..total).map { n ->
            val v = k.videos.getOrNull(n - 1)?.takeIf { sure }
            val p = open[n]
            Episode(
                n = n, name = v?.title?.takeIf { it.isNotBlank() }, picture = v?.thumbnail ?: p?.episodeThumbnail, story = v?.overview?.takeIf { it.isNotBlank() },
                date = v?.released?.take(10), watched = n in seen, fraction = if (n in seen) 0f else p?.progressFraction ?: 0f,
                minutesLeft = p?.takeIf { n !in seen && it.durationMs > 0 }?.let { ((it.durationMs - it.lastPositionMs) / 60_000L).toInt().coerceAtLeast(1) },
            )
        }.let { all -> if (counts.any { it == null }) all.filterNot { it.date != null && it.date > today && !it.watched } else all }
        return if (list.isEmpty()) null else Result(list, touched)
    }

    /** Plays episode [n] right where you left it, or opens the anime's page when the episode isn't known. */
    suspend fun open(parts: List<Part>, n: Int): com.nuvio.app.features.home.MetaPreview? {
        val k = look(parts)
        val s = saved(parts, k)
        val counts = parts.map { it.episodes }
        val e = progressEntries()
            .filter { place(it.parentMetaId, it.seasonNumber, it.episodeNumber, counts, s.parents, s.shared, s.order) == n }.maxByOrNull { it.lastUpdatedEpochMs }
        val v = k.videos.getOrNull(n - 1)
        if (e != null || (v != null && k.id != null && k.type != null)) {
            play.value = ContinueWatchingItem(
                parentMetaId = e?.parentMetaId ?: k.id!!, parentMetaType = e?.parentMetaType ?: k.type!!, videoId = e?.videoId ?: v!!.id,
                title = e?.title ?: parts.first().title, subtitle = "", imageUrl = e?.poster ?: parts.first().cover, logo = e?.logo, poster = e?.poster ?: parts.first().cover,
                background = e?.background, seasonNumber = e?.seasonNumber ?: v?.season, episodeNumber = e?.episodeNumber ?: v?.episode,
                episodeTitle = e?.episodeTitle ?: v?.title, episodeThumbnail = e?.episodeThumbnail ?: v?.thumbnail,
                resumePositionMs = if (e == null || e.isEffectivelyCompleted) 0L else e.lastPositionMs,
                durationMs = e?.durationMs ?: 0L, progressFraction = e?.progressFraction ?: 0f,
            )
            return null
        }
        var left = n
        val part = parts.firstOrNull { p -> (p.episodes == null || left <= p.episodes).also { if (!it) left -= p.episodes!! } } ?: parts.last()
        return atlasAniListPreview(part.aniList, part.mal, false, part.title, part.cover)
    }
}
