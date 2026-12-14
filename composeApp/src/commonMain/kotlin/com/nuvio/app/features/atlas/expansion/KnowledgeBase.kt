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
 * Client for the MugiVerse Knowledge Base (github.com/fenrirfen-cell/mugiverse-kb): public, versioned
 * story metadata that improves Atlas, Story Bridge and Story Memory without an app update.
 *
 * - Downloads only public files; sends nothing about the user (no ids from history, no query parameters).
 * - Index checked at most every 12 h, only when a Story screen asks for data (never at start, Home, player
 *   or reader). Shards are fetched only when their sha256 changed, verified, then kept offline.
 * - Rollback protection: an index with a lower version than the one already accepted is ignored.
 * - A shard that fails verification is not used (the feature says "unknown" instead).
 */
object KnowledgeBase {
    const val BASE = "https://raw.githubusercontent.com/fenrirfen-cell/mugiverse-kb/main/dist/v1/"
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

    /** The copy shipped inside the app (assets/mugi_kb/v1/<name>), set on Android; works offline from the first launch. */
    var bundled: ((String) -> String?)? = null

    /** When an update from the repository was last accepted (epoch ms), or null when only the shipped copy was used. */
    val updatedAt: Long? get() = read?.invoke("kb2_ok_at")?.toLongOrNull()

    private fun bundledIndex(): JsonObject? = bundled?.invoke("index.json")?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }

    /** Version of the knowledge base in use (0 = none yet), for "Sources checked". */
    var version: Int = 0
        private set

    private suspend fun currentIndex(): JsonObject? {
        index?.let { return it }
        val saved = read?.invoke("kb2_index")?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
        val shipped = bundledIndex()
        val savedVersion = saved?.get("version")?.jsonPrimitive?.intOrNull ?: 0
        val shippedVersion = shipped?.get("version")?.jsonPrimitive?.intOrNull ?: 0
        // the newer of the saved index and the copy shipped with the app
        val accepted = if (saved != null && savedVersion >= shippedVersion) saved else shipped ?: saved
        val acceptedVersion = maxOf(savedVersion, shippedVersion)
        val fresh = runCatching {
            json.parseToJsonElement(AniDramaDiskCache.text("kb2|index", 12 * AniDramaDiskCache.HOUR, survivesRefresh = true) { httpGetText(BASE + "index.json") }).jsonObject
        }.getOrNull()
        val freshVersion = fresh?.get("version")?.jsonPrimitive?.intOrNull ?: -1
        // a new index is used only when it is the supported schema, not older than the last one accepted, and lists
        // every shard with a sha256; otherwise the last known good index stays in use (and keeps working offline)
        val wellFormed = fresh != null && fresh["schema"]?.jsonPrimitive?.intOrNull == 1 &&
            (fresh["files"] as? JsonObject)?.values?.all { (it as? JsonObject)?.get("sha256")?.jsonPrimitive?.contentOrNull?.length == 64 } == true
        val use = if (wellFormed && freshVersion >= acceptedVersion) {
            if (freshVersion > savedVersion) write?.invoke("kb2_index", fresh.toString())
            write?.invoke("kb2_ok_at", kotlin.time.Clock.System.now().toEpochMilliseconds().toString())
            fresh
        } else accepted
        index = use
        version = use?.get("version")?.jsonPrimitive?.intOrNull ?: 0
        return use
    }

    /** One verified shard, parsed (kept in memory while the app runs; a few hundred KB at most each). */
    private suspend fun shard(name: String): JsonElement? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { shardHere(name) }

    // reading, hashing and parsing shards (ids.json is ~1.2 MB) never on the main thread
    private suspend fun shardHere(name: String): JsonElement? = lock.withLock {
        parsed[name]?.let { return@withLock it }
        val idx = currentIndex() ?: return@withLock null
        val meta = (idx["files"] as? JsonObject)?.get(name) as? JsonObject ?: return@withLock null
        val sha = meta["sha256"]?.jsonPrimitive?.contentOrNull ?: return@withLock null
        val shippedSha = ((bundledIndex()?.get("files") as? JsonObject)?.get(name) as? JsonObject)?.get("sha256")?.jsonPrimitive?.contentOrNull
        val text = runCatching {
            AniDramaDiskCache.text("kb2|shard|$name|$sha", 365 * AniDramaDiskCache.DAY, survivesRefresh = true) {
                // the shipped copy when it is this exact file (no download needed), otherwise the repository
                if (shippedSha == sha) bundled?.invoke(name) ?: httpGetText(BASE + name) else httpGetText(BASE + name)
            }
        }.getOrNull()
        val el = text?.takeIf { com.nuvio.app.features.profiles.ProfilePinCrypto.sha256Hex(it) == sha }
            ?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() }
            ?.takeIf { shapeOk(name, it) }
        if (el != null) {
            write?.invoke("kb2_good_$name", sha)
            parsed[name] = el
            return@withLock el
        }
        // corrupted, mismatched, wrong-shaped or offline: the last verified copy of this shard, else the shipped copy
        val goodSha = read?.invoke("kb2_good_$name")
        val good = goodSha?.let { gs ->
            runCatching { AniDramaDiskCache.text("kb2|shard|$name|$gs", 365 * AniDramaDiskCache.DAY, survivesRefresh = true) { error("offline") } }.getOrNull()
                ?.takeIf { com.nuvio.app.features.profiles.ProfilePinCrypto.sha256Hex(it) == gs }
                ?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() }
        } ?: shippedSha?.let { ss ->
            bundled?.invoke(name)?.takeIf { com.nuvio.app.features.profiles.ProfilePinCrypto.sha256Hex(it) == ss }
                ?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() }?.takeIf { shapeOk(name, it) }
        } ?: return@withLock null
        parsed[name] = good
        good
    }

    private fun shapeOk(name: String, el: JsonElement): Boolean = when (name) {
        "ids.json" -> (el as? JsonObject)?.let { it["anime"] is JsonObject && it["manga"] is JsonObject } == true
        "continuations.json", "episodes.json", "placements.json" -> el is JsonArray
        else -> el is JsonObject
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

    /** One work of a franchise, as Wikidata states it (CC0). */
    data class FranchiseMember(val aniListId: Int, val anime: Boolean, val series: String?, val seriesLabel: String?, val year: String?)
    data class FranchiseInfo(val id: String, val label: String, val members: List<FranchiseMember>)

    private var franchiseIndex: Map<Int, String>? = null

    /**
     * The media franchise an AniList work belongs to (Wikidata "media franchise", directly or through its series),
     * with every AniList work of it and the series ("generation") each is stated to belong to. Null when Wikidata
     * states none — never guessed from names.
     */
    suspend fun franchiseOf(aniListId: Int): FranchiseInfo? {
        if (aniListId <= 0) return null
        val all = shard("franchises.json") as? JsonObject ?: return null
        val index = franchiseIndex ?: franchiseIndexOf(all).also { franchiseIndex = it }
        return franchiseFrom(all, index, aniListId)
    }

    /**
     * Pure (tested against the shipped format): AniList id → franchise Q-id. The file's keys are sorted, so a work
     * Wikidata puts in two franchises always resolves to the same (first) one.
     */
    internal fun franchiseIndexOf(all: JsonObject): Map<Int, String> = HashMap<Int, String>().also { idx ->
        all.keys.sorted().forEach { q -> ((all[q] as? JsonObject)?.get("members") as? JsonArray)?.forEach { m ->
            (m as? JsonObject)?.get("al")?.let { (it as? JsonPrimitive)?.intOrNull }?.let { idx.putIfAbsent(it, q) }
        } }
    }

    /** Pure: one franchise with its members, as `franchises.json` states them (shape: {Q: {label, members: [{al, type, series?, seriesLabel?, date?}]}}). */
    internal fun franchiseFrom(all: JsonObject, index: Map<Int, String>, aniListId: Int): FranchiseInfo? {
        if (aniListId <= 0) return null
        val q = index[aniListId] ?: return null
        val e = all[q] as? JsonObject ?: return null
        val members = (e["members"] as? JsonArray).orEmpty().mapNotNull { m ->
            val o = m as? JsonObject ?: return@mapNotNull null
            fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
            FranchiseMember((o["al"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null, str("type") == "anime", str("series"), str("seriesLabel"), str("date"))
        }
        return FranchiseInfo(q, (e["label"] as? JsonPrimitive)?.contentOrNull ?: q, members)
    }

    private var externalIndex: Map<String, Int>? = null

    /**
     * The AniList anime behind a TMDB show / movie or an IMDb title, per Wikidata (CC0): [kind] is "tmdbTv",
     * "tmdbMovie" or "imdb". One-to-one links only (a TMDB show Wikidata splits over several AniList entries gives
     * null): never by title.
     */
    /** Reference orders (orders.json), as text for ReferenceOrders to validate; null when the KB has none. */
    suspend fun ordersText(): String? = (shard("orders.json") as? JsonObject)?.toString()

    suspend fun aniListForExternal(kind: String, value: String): Int? {
        val index = externalIndex ?: run {
            val anime = (shard("ids.json") as? JsonObject)?.get("anime") as? JsonObject ?: return null
            val all = HashMap<String, MutableSet<Int>>()
            anime.forEach { (al, e) ->
                val a = al.toIntOrNull() ?: return@forEach
                val o = e as? JsonObject ?: return@forEach
                o.ints("tmdbTv").forEach { all.getOrPut("tmdbTv:$it") { HashSet() } += a }
                o.ints("tmdbMovie").forEach { all.getOrPut("tmdbMovie:$it") { HashSet() } += a }
                o.strs("imdb").forEach { all.getOrPut("imdb:$it") { HashSet() } += a }
            }
            all.filterValues { it.size == 1 }.mapValues { it.value.first() }.also { externalIndex = it }
        }
        return index["$kind:$value"]
    }

    private var kitsuIndex: Map<Int, Int>? = null

    /**
     * Kitsu → AniList ids for anime from anime-offline-database (aod.json, ODbL v1.0; credited in Sources checked).
     * One-to-one links only. Empty until that shard is published.
     */
    suspend fun aniListForKitsu(): Map<Int, Int> {
        kitsuIndex?.let { return it }
        val o = shard("aod.json") as? JsonObject ?: return emptyMap()
        val all = HashMap<Int, MutableSet<Int>>()
        o.forEach { (al, e) -> val a = al.toIntOrNull() ?: return@forEach; (e as? JsonObject)?.ints("kitsu")?.forEach { all.getOrPut(it) { HashSet() } += a } }
        return all.filterValues { it.size == 1 }.mapValues { it.value.first() }.also { kitsuIndex = it }
    }

    /** anime-offline-database's episode count and type for an AniList anime (ODbL), or null. */
    suspend fun aodFacts(aniList: Int): Pair<Int?, String?>? {
        val e = (shard("aod.json") as? JsonObject)?.get(aniList.toString()) as? JsonObject ?: return null
        return (e["episodes"] as? JsonPrimitive)?.intOrNull to (e["type"] as? JsonPrimitive)?.contentOrNull
    }

    /** Works an anime is based on, per Wikidata (P144), as AniList ids. */
    suspend fun basedOn(animeAniList: Int): List<Int> =
        ((shard("basedOn.json") as? JsonObject)?.get(animeAniList.toString()) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }.orEmpty()

    /** A reading work's kind (manga, manhwa, manhua, novel, oneshot) from types.json, else titles.json; null if unknown. */
    suspend fun workKind(work: Int): String? {
        val key = work.toString()
        ((shard("types.json") as? JsonObject)?.get(key) as? JsonPrimitive)?.contentOrNull?.let { return it }
        return (titlesWork(key)?.get("k") as? JsonPrimitive)?.contentOrNull
    }

    /** A reading work's main title from titles.json (first listed name); null if unknown. */
    suspend fun workTitle(work: Int): String? = titlesWork(work.toString())?.strs("n")?.firstOrNull()

    private suspend fun titlesWork(key: String): JsonObject? =
        ((shard("titles.json") as? JsonObject)?.get("works") as? JsonObject)?.get(key) as? JsonObject

    data class Coverage(val start: String?, val end: String?, val url: String?, val retrieved: String?)

    /** MangaUpdates series id of a manga (AniList id), as Wikidata states it (one value only). */
    suspend fun mangaUpdatesId(mangaAniList: Int): Long? {
        val e = ((shard("ids.json") as? JsonObject)?.get("manga") as? JsonObject)?.get(mangaAniList.toString()) as? JsonObject ?: return null
        val v = e.strs("mu").singleOrNull()?.trim() ?: return null
        return v.toLongOrNull() ?: runCatching { v.lowercase().toLong(36) }.getOrNull()
    }

    /**
     * MangaUpdates' community-edited "the anime covers start – end" note, read from MangaUpdates itself (never
     * republished by us): only when a Story screen asks, only the public series id is sent, cached 7 days, credited.
     */
    suspend fun coverage(mangaAniList: Int): Coverage? {
        if (!AtlasXStore.data.value.mangaUpdatesLookups) return null
        val mu = mangaUpdatesId(mangaAniList) ?: return null
        val text = runCatching {
            AniDramaDiskCache.text("mu|series|$mu", 7 * AniDramaDiskCache.DAY, survivesRefresh = true) { httpGetText("https://api.mangaupdates.com/v1/series/$mu") }
        }.getOrNull() ?: return null
        val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        val a = o["anime"] as? JsonObject ?: return null
        fun s(k: String) = (a[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
        return Coverage(s("start"), s("end"), (o["url"] as? JsonPrimitive)?.contentOrNull, null).takeIf { it.start != null || it.end != null }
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
