package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.buildAddonResourceUrl
import com.nuvio.app.features.addons.enabledAddons
import com.nuvio.app.features.addons.fetchAddonResponseText
import com.nuvio.app.features.addons.supportsResource
import com.nuvio.app.features.trakt.TraktPlatformClock
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * Reading Atlas 2.0 watch states — four different facts, never merged into one "available":
 * 1. Released: the catalog says it has aired (AniList status) — shown by the caller.
 * 2. Add-on coverage: an enabled add-on declares streams for one of the work's exact ids ([com.nuvio.app.features.anidrama.atlasWatchAccess]).
 * 3. Streams found: on request only, the covering add-ons are asked for that exact id (episode 1 for a series); the
 *    count is kept 30 minutes in memory; nothing is opened or played.
 * 4. Verified playback: Cinema's own playback progress has a position for one of the work's ids (it really played).
 */
object AtlasWatchStates {

    data class Streams(val found: Int, val asked: Int, val failed: Int, val at: Long)

    private val cache = kotlinx.coroutines.flow.MutableStateFlow<Map<String, Streams>>(emptyMap())
    private const val TTL_MS = 30 * 60_000L
    private val json = Json { ignoreUnknownKeys = true }

    /** Pure (tested): the work's ids as Cinema ids ("anilist:1", "kitsu:2", "mal:3", "tt…", "tmdb:4"). */
    fun candidates(ids: Map<String, String>): List<String> = listOfNotNull(
        ids["al"]?.let { "anilist:$it" }, ids["kitsu"]?.let { "kitsu:$it" }, ids["mal"]?.let { "mal:$it" }, ids["imdb"],
        ids["tmdbTv"]?.let { "tmdb:$it" }, ids["tmdbMovie"]?.let { "tmdb:$it" },
    )

    /** Pure (tested): the stream id an add-on is asked for — the work itself for a movie, its first episode for a series. */
    fun streamId(id: String, isMovie: Boolean): String = when {
        isMovie -> id
        id.startsWith("tt") || id.startsWith("tmdb:") -> "$id:1:1"
        else -> "$id:1"
    }

    /** Pure (tested): a playback progress entry belongs to the work when its parent id is one of the work's ids. */
    fun belongs(parentMetaId: String, candidates: List<String>): Boolean = candidates.any { parentMetaId == it || parentMetaId.startsWith("$it:") }

    /** Verified playback: a saved position for one of these ids in Cinema's playback progress (this profile). */
    fun verified(ids: Map<String, String>): Boolean {
        val c = candidates(ids)
        if (c.isEmpty()) return false
        return WatchProgressRepository.uiState.value.entries.any { it.lastPositionMs > 0 && belongs(it.parentMetaId, c) }
    }

    fun cached(ids: Map<String, String>, isMovie: Boolean): Streams? {
        val k = key(ids, isMovie)
        return cache.value[k]?.takeIf { TraktPlatformClock.nowEpochMs() - it.at < TTL_MS }
    }

    private fun key(ids: Map<String, String>, isMovie: Boolean) = candidates(ids).sorted().joinToString(",") + if (isMovie) "|m" else "|s"

    /**
     * Streams found (on request): at most 4 covering add-ons, 12 s each, the first matching exact id per add-on.
     * Only counts what the add-ons answer; never opens a stream.
     */
    suspend fun findStreams(ids: Map<String, String>, isMovie: Boolean): Streams {
        cached(ids, isMovie)?.let { return it }
        val c = candidates(ids)
        val types = if (isMovie) listOf("movie", "anime") else listOf("anime", "series")
        val addons = AddonRepository.uiState.value.addons.enabledAddons().mapNotNull { a ->
            val m = a.manifest ?: return@mapNotNull null
            val hit = c.firstNotNullOfOrNull { id -> types.firstOrNull { t -> m.supportsResource("stream", t, id) }?.let { t -> t to id } } ?: return@mapNotNull null
            Triple(a, hit.first, hit.second)
        }.take(4)
        var found = 0
        var failed = 0
        addons.forEach { (a, type, id) ->
            val body = withTimeoutOrNull(12_000) {
                runCatching { fetchAddonResponseText(buildAddonResourceUrl(a.manifestUrl, "stream", type, streamId(id, isMovie))) }.getOrNull()
            }
            if (body == null) { failed++; return@forEach }
            found += runCatching { ((json.parseToJsonElement(body) as? JsonObject)?.get("streams") as? JsonArray)?.size ?: 0 }.getOrDefault(0)
        }
        val r = Streams(found, addons.size, failed, TraktPlatformClock.nowEpochMs())
        val k = key(ids, isMovie)
        cache.update { (it + (k to r)).entries.toList().takeLast(200).associate { e -> e.key to e.value } }
        return r
    }

    /** Pure (tested): the label for a Streams answer. */
    fun label(s: Streams?): String = when {
        s == null -> "Streams not checked"
        s.asked == 0 -> "No add-on to ask"
        s.found > 0 -> "Streams found (${s.found})"
        s.failed == s.asked -> "Add-ons didn't answer"
        else -> "No streams found"
    }
}
