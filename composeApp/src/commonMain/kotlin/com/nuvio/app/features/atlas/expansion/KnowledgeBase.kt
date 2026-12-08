package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Client for the MugiVerse Knowledge Base (github.com/fenrirfen-cell/mugiverse-knowledge): public, versioned
 * story metadata that improves Atlas, Story Bridge and Story Memory without an app update.
 *
 * - Downloads only public files; sends nothing about the user (no ids from history, no query parameters).
 * - Index checked at most every 12 h, only when a Story screen asks for data (never at start, Home, player
 *   or reader). Shards are fetched only when their sha256 changed, verified, then kept offline.
 * - Rollback protection: an index with a lower version than the one already accepted is ignored.
 * - A shard that fails verification is not used (the feature says "unknown" instead).
 */
object KnowledgeBase {
    const val BASE = "https://raw.githubusercontent.com/fenrirfen-cell/mugiverse-knowledge/main/dist/v1/"
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var read: ((String) -> String?)? = null
    private var write: ((String, String) -> Unit)? = null
    private val parsed = HashMap<String, JsonElement>()
    private var index: JsonObject? = null

    /** The Android app installs a small key-value store (accepted index; global, not per profile). */
    fun install(read: (String) -> String?, write: (String, String) -> Unit) {
        this.read = read
        this.write = write
    }

    /** Version of the knowledge base in use (0 = none yet), for "Sources checked". */
    var version: Int = 0
        private set

    private suspend fun currentIndex(): JsonObject? {
        index?.let { return it }
        val accepted = read?.invoke("kb_index")?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
        val acceptedVersion = accepted?.get("version")?.jsonPrimitive?.intOrNull ?: 0
        val fresh = runCatching {
            json.parseToJsonElement(AniDramaDiskCache.text("kb|index", 12 * AniDramaDiskCache.HOUR, survivesRefresh = true) { httpGetText(BASE + "index.json") }).jsonObject
        }.getOrNull()
        val freshVersion = fresh?.get("version")?.jsonPrimitive?.intOrNull ?: -1
        val use = if (fresh != null && fresh["schema"]?.jsonPrimitive?.intOrNull == 1 && freshVersion >= acceptedVersion) {
            if (freshVersion > acceptedVersion) write?.invoke("kb_index", fresh.toString())
            fresh
        } else accepted
        index = use
        version = use?.get("version")?.jsonPrimitive?.intOrNull ?: 0
        return use
    }

    /** One verified shard, parsed (kept in memory while the app runs; a few hundred KB at most each). */
    private suspend fun shard(name: String): JsonElement? = lock.withLock {
        parsed[name]?.let { return@withLock it }
        val idx = currentIndex() ?: return@withLock null
        val meta = (idx["files"] as? JsonObject)?.get(name) as? JsonObject ?: return@withLock null
        val sha = meta["sha256"]?.jsonPrimitive?.contentOrNull ?: return@withLock null
        val text = runCatching {
            AniDramaDiskCache.text("kb|shard|$name|$sha", 365 * AniDramaDiskCache.DAY, survivesRefresh = true) { httpGetText(BASE + name) }
        }.getOrNull() ?: return@withLock null
        if (com.nuvio.app.features.profiles.ProfilePinCrypto.sha256Hex(text) != sha) return@withLock null
        val el = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return@withLock null
        parsed[name] = el
        el
    }

    // ------------------------------------------------------------------ lookups

    private fun JsonObject.ints(k: String): List<Int> = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull } ?: emptyList()
    private fun JsonObject.strs(k: String): List<String> = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()

    /** Wikidata ids for an AniList anime (CC0). Ids with more than one value are left out (ambiguous). */
    suspend fun animeIds(aniList: Int): CrossIds? {
        val e = ((shard("ids.json") as? JsonObject)?.get("anime") as? JsonObject)?.get(aniList.toString()) as? JsonObject ?: return null
        fun one(k: String) = e.ints(k).singleOrNull()
        val prov = HashMap<String, String>()
        val ids = CrossIds(
            aniList = aniList, mal = one("mal"), kitsu = one("kitsu"), tmdbTv = one("tmdbTv"), tvdb = one("tvdb"),
            imdb = e.strs("imdb").singleOrNull(), tvmaze = one("tvmaze"),
        )
        listOf("mal" to ids.mal, "kitsu" to ids.kitsu, "tmdbTv" to ids.tmdbTv, "tvdb" to ids.tvdb, "imdb" to ids.imdb, "tvmaze" to ids.tvmaze)
            .forEach { (k, v) -> if (v != null) prov[k] = "Wikidata" }
        return ids.copy(provenance = prov)
    }

    /** Works an anime is based on, per Wikidata (P144), as AniList ids. */
    suspend fun basedOn(animeAniList: Int): List<Int> =
        ((shard("basedOn.json") as? JsonObject)?.get(animeAniList.toString()) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }.orEmpty()

    data class Coverage(val start: String?, val end: String?, val url: String?, val retrieved: String?)

    /** MangaUpdates' community-edited "the anime covers start – end" note for a manga (AniList id). */
    suspend fun coverage(mangaAniList: Int): Coverage? {
        val o = (shard("coverage.json") as? JsonObject)?.get(mangaAniList.toString()) as? JsonObject ?: return null
        fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        return Coverage(s("start"), s("end"), s("url"), s("retrieved")).takeIf { it.start != null || it.end != null }
    }

    /** The volume a chapter is in, from Dango's volume → last chapter boundaries (community). */
    suspend fun volumeOf(workAniList: Int, chapter: Double): Int? {
        val o = (shard("volumes.json") as? JsonObject)?.get(workAniList.toString()) as? JsonObject ?: return null
        return o.entries.mapNotNull { (v, last) -> v.toIntOrNull()?.let { it to ((last as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null) } }
            .sortedBy { it.first }.firstOrNull { (_, last) -> chapter <= last }?.first
    }

    private suspend fun reviewed(name: String): List<JsonObject> = (shard(name) as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

    /** Reviewed continuation points (each with citations; "conflicting" when reviewed entries disagree). */
    suspend fun continuations(): List<Continuation> = reviewed("continuations.json").mapNotNull { o ->
        fun i(k: String) = o[k]?.jsonPrimitive?.intOrNull
        fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull
        Continuation(
            fromAniList = i("anilist") ?: return@mapNotNull null, afterEpisode = i("afterEpisode"), toAniList = i("continuesIn") ?: return@mapNotNull null,
            chapter = s("chapter"), volume = s("volume"),
            confidence = if (s("status") == "conflicting") "Conflicting" else s("confidence") ?: "Community",
            citations = o.strs("citations"), source = "MugiVerse Knowledge Base (reviewed)",
        )
    }

    /** Reviewed canon / filler / mixed / recap marks for an anime's episodes (episode → kind). */
    suspend fun episodeKinds(aniList: Int): Map<Int, String> = reviewed("episodes.json")
        .filter { it["anilist"]?.jsonPrimitive?.intOrNull == aniList }
        .mapNotNull { o ->
            val ep = o["episode"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val k = o["kind"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            ep to if (o["status"]?.jsonPrimitive?.contentOrNull == "conflicting") "conflicting" else k
        }.toMap()

    /** Reviewed placement of an OVA / special / movie: after which entry and episode. */
    suspend fun placement(aniList: Int): Pair<Int, Int?>? = reviewed("placements.json")
        .firstOrNull { it["anilist"]?.jsonPrimitive?.intOrNull == aniList && it["status"]?.jsonPrimitive?.contentOrNull != "conflicting" }
        ?.let { o -> (o["after"] as? JsonObject)?.let { a -> (a["anilist"]?.jsonPrimitive?.intOrNull ?: return null) to a["episode"]?.jsonPrimitive?.intOrNull } }
}
