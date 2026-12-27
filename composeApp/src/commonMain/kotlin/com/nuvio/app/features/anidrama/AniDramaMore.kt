package com.nuvio.app.features.anidrama

import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.voyage.VoyageData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Rows further down the Anime page (owner, Dec 27: "anime and drama have few rows"; shown as a mockup first). */
internal enum class AnimeMore(val title: String) {
    Season("New this season"),
    Starter("Good first anime"),
    Weekend("Done in a weekend"),
    Movies("Anime movies"),
    ;

    /** AniList's own arguments. */
    fun filter(): String = when (this) {
        Season -> seasonOf(AniDramaTime.todayIso()).let { (season, year) -> "season: ${season.aniListName}, seasonYear: $year, status_not: NOT_YET_RELEASED, sort: [POPULARITY_DESC]" }
        // finished, liked, and not hundreds of episodes
        Starter -> "status: FINISHED, format_in: [TV], episodes_lesser: 65, averageScore_greater: 79, sort: [POPULARITY_DESC]"
        Weekend -> "status: FINISHED, format_in: [TV, ONA, OVA], episodes_greater: 1, episodes_lesser: 14, averageScore_greater: 74, sort: [POPULARITY_DESC]"
        Movies -> "status: FINISHED, format: MOVIE, sort: [POPULARITY_DESC]"
    }

    /** The full list behind "See all" (and the line under each title). */
    fun query(): AniListClient.MediaQuery = when (this) {
        Season -> seasonOf(AniDramaTime.todayIso()).let { (season, year) -> AniListClient.MediaQuery(sort = "POPULARITY_DESC", season = season, seasonYear = year) }
        Movies -> AniListClient.MediaQuery(sort = "POPULARITY_DESC", status = "FINISHED", format = "MOVIE")
        else -> AniListClient.MediaQuery(sort = "POPULARITY_DESC", status = "FINISHED")
    }

    companion object {
        /** The season whose shows are out now: they start in January, April, July and October. Pure (unit-tested). */
        fun seasonOf(iso: String): Pair<AnimeSeason, Int> {
            val year = iso.take(4).toIntOrNull() ?: 2026
            val month = iso.drop(5).take(2).toIntOrNull() ?: 1
            return AnimeSeason.entries[((month - 1) / 3).coerceIn(0, 3)] to year
        }
    }
}

/** Rows further down the K-, C- and J-Drama pages. */
internal enum class DramaMore {
    Starter, Romance, Crime, TopRated;

    fun title(region: AniDramaRegion): String = when (this) {
        Starter -> "Good first ${region.label}s".replace("-Drama", "-drama")
        Romance -> "Romance"
        Crime -> "Crime & mystery"
        TopRated -> "Top rated"
    }
}

/** The rows further down, kept while the app runs (until a refresh). */
internal object AniDramaKept {
    private const val EMPTY_MS = 60_000L
    private val rows = HashMap<String, Pair<Long, List<AniDramaItem>>>()

    /** Null = not loaded yet. One that came back empty (no connection, too busy) may be tried again after a minute. */
    fun row(key: String): List<AniDramaItem>? =
        rows[key]?.takeIf { (at, items) -> items.isNotEmpty() || AniDramaTime.nowEpochMs() - at < EMPTY_MS }?.second

    fun steps(key: String, load: suspend () -> List<AniDramaItem>): Flow<List<AniDramaItem>> = flow {
        emit(row(key) ?: load().also { rows[key] = AniDramaTime.nowEpochMs() to it })
    }

    fun clear() = rows.clear()
}

/** The show "Because you watched" is about. */
internal data class LastWatched(val id: String, val name: String)

internal object AniDramaSeed {
    /** The newest show you watched that belongs on [region]'s page. */
    suspend fun of(region: AniDramaRegion): LastWatched? {
        val going = VoyageData.watchContinue.value.filter { !it.isReleaseAlert }.map { Triple(it.parentMetaId, it.parentMetaType, it.title) }
        // everything finished: then the last one you marked or finished
        val seen = WatchedRepository.uiState.value.items.sortedByDescending { it.markedAtEpochMs }
            .filter { it.season == null && it.episode == null }.map { Triple(it.id, it.type, it.name) }
        return (going + seen).filter { it.third.isNotBlank() }.distinctBy { it.first }.take(24)
            .firstOrNull { (id, type, _) -> regionOf(id, type) == region }
            ?.let { LastWatched(it.first, it.third) }
    }

    suspend fun regionOf(id: String, type: String): AniDramaRegion? {
        val anime = com.nuvio.app.voyage.voyageModeForWatch(id, type) == com.nuvio.app.voyage.VoyageMode.ANI_DRAMA || type.equals("anime", ignoreCase = true)
        if (anime) return AniDramaRegion.Anime
        if (type.equals("movie", ignoreCase = true)) return null
        val tmdb = id.removePrefix("tmdb:").takeIf { id.startsWith("tmdb:") }?.substringBefore(':')?.toIntOrNull()
        val imdb = id.substringBefore(':').takeIf { it.startsWith("tt") }
        return runCatching { DramaRepository.regionOf(tmdb, imdb) }.getOrNull()
    }

    suspend fun regionOf(item: ContinueWatchingItem): AniDramaRegion? = regionOf(item.parentMetaId, item.parentMetaType)

    /** Pure (unit-tested): the heading has one line, so a long name gets the shorter words and is cut with "…". */
    fun heading(name: String): String {
        val clean = name.trim()
        if (clean.length <= 13) return "Because you watched $clean"
        return "More like " + if (clean.length <= 22) clean else clean.take(21).trimEnd(' ', ':', ',', '-') + "…"
    }

    suspend fun recommended(region: AniDramaRegion, seed: LastWatched): List<AniDramaItem> {
        val items = if (region == AniDramaRegion.Anime) AniListIds.of(seed.id).firstOrNull()?.let { AnimeRepository.recommended(it) }
        else DramaRepository.recommended(region, seed.id)
        // two or three posters aren't a row
        return items.orEmpty().filter { seed.id !in it.matchIds }.takeIf { it.size >= 4 }.orEmpty()
    }
}

/** AniList's number for a show the app knows under another id. */
internal object AniListIds {
    private const val SERVER = "https://arm.haglund.dev/api/v2"
    private val json = Json { ignoreUnknownKeys = true }

    /** Where to ask, or the AniList / MyAnimeList number itself. Pure (unit-tested). */
    internal fun lookup(id: String): Pair<String, String>? {
        val parts = id.trim().split(':')
        val number = parts.drop(1).firstOrNull { p -> p.isNotEmpty() && p.all { it.isDigit() } }
        val head = parts.first().lowercase()
        return when {
            head.startsWith("tt") && head.length >= 7 && head.drop(2).all { it.isDigit() } -> "imdb" to "$SERVER/imdb?id=$head&include=anilist"
            number == null -> null
            head == "anilist" -> "anilist" to number
            head == "mal" || head == "myanimelist" -> "mal" to number
            head == "kitsu" -> "kitsu" to "$SERVER/ids?source=kitsu&id=$number&include=anilist"
            head == "anidb" -> "anidb" to "$SERVER/ids?source=anidb&id=$number&include=anilist"
            head == "tmdb" -> "tmdb" to "$SERVER/themoviedb?id=$number&include=anilist"
            else -> null
        }
    }

    /** One for each season where the other site has them together (the first season first); empty when it's not an anime. */
    suspend fun of(id: String): List<Int> {
        val (kind, value) = lookup(id) ?: return emptyList()
        if (kind == "anilist") return listOfNotNull(value.toIntOrNull())
        if (kind == "mal") return listOfNotNull(value.toIntOrNull()?.let { AniListClient.idOfMal(it) })
        val text = runCatching { AniDramaDiskCache.text(value, 7 * AniDramaDiskCache.DAY, survivesRefresh = true) { httpGetText(value) } }.getOrNull() ?: return emptyList()
        return read(text)
    }

    internal fun read(text: String): List<Int> {
        val found = runCatching { json.parseToJsonElement(text) }.getOrNull()
        val all = when (found) {
            is JsonArray -> found.toList()
            is JsonObject -> listOf(found)
            else -> emptyList()
        }
        return all.mapNotNull { runCatching { (it as? JsonObject)?.get("anilist")?.jsonPrimitive?.intOrNull }.getOrNull() }.distinct()
    }
}
