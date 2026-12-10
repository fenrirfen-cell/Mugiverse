package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.atlas.AtlasConfidence
import com.nuvio.app.features.atlas.AtlasEntry
import com.nuvio.app.features.atlas.AtlasFranchise
import com.nuvio.app.features.atlas.AtlasTrack
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Reference orders: whole-franchise watch orders that a named source publishes (a community list,
 * or an order a verified source states). General, not tied to one franchise.
 *
 * - Hybrid: a copy ships inside the app (works offline); the Knowledge Base `orders.json` shard
 *   replaces an order with the same id when it is valid and its revision is not older.
 * - Kept apart: a reference order is its own labelled track ([AtlasTrack.reference]). It never feeds
 *   the story order, the release order or progress; "community" orders are always shown as user-made.
 * - Matched by ids only (IMDb, TMDB, AniList), never by title. A work that can't be matched is still
 *   listed, marked as not found, so the order is shown whole and honestly.
 */
internal object ReferenceOrders {

    @Serializable
    data class Work(
        val n: Int,
        val title: String,
        val years: String = "",
        val generation: String = "",
        val imdb: String? = null,
        val aniList: Int? = null,
        val tmdbTv: Int? = null,
        val tmdbMovie: Int? = null,
    )

    @Serializable
    data class Order(
        val id: String,
        val name: String,
        /** "community" (user-made) or "verified" (stated by an official / verified source). */
        val kind: String = "community",
        val source: String,
        val sourceUrl: String? = null,
        val revision: Int = 1,
        val groups: List<String> = emptyList(),
        val works: List<Work> = emptyList(),
    )

    @Serializable
    data class File(val version: Int = 1, val orders: List<Order> = emptyList())

    private val json = Json { ignoreUnknownKeys = true; isLenient = false }

    /** Pure: an order is usable only when it is whole and unambiguous. */
    fun valid(o: Order): Boolean =
        o.id.isNotBlank() && o.name.isNotBlank() && o.source.isNotBlank() && o.kind in setOf("community", "verified") &&
            o.works.size >= 2 && o.works.map { it.n } == (1..o.works.size).toList() &&
            o.works.all { w -> w.title.isNotBlank() && (w.imdb != null || w.aniList != null || w.tmdbTv != null || w.tmdbMovie != null) } &&
            o.works.all { w -> w.imdb == null || Regex("tt\\d{5,10}").matches(w.imdb) } &&
            o.works.mapNotNull { it.imdb }.let { it.size == it.toSet().size } &&
            (o.groups.isEmpty() || o.works.all { it.generation.isBlank() || it.generation in o.groups })

    fun parse(text: String?): List<Order> = text?.let { t ->
        runCatching { json.decodeFromString<File>(t).orders }.getOrNull()
    }.orEmpty().filter(::valid)

    /** Pure: the shipped copy, with Knowledge Base orders replacing same-id ones (never an older revision) and adding new ones. */
    fun merge(bundled: List<Order>, kb: List<Order>): List<Order> {
        val out = LinkedHashMap<String, Order>()
        bundled.forEach { out[it.id] = it }
        kb.forEach { k -> val b = out[k.id]; if (b == null || k.revision >= b.revision) out[k.id] = k }
        return out.values.toList()
    }

    val bundled: List<Order> by lazy { parse(BUNDLED) }

    /** The ids an Atlas entry is known by (from its key and AniList id). */
    fun idsOf(e: AtlasEntry): Set<String> = buildSet {
        e.aniListId?.let { add("anilist:$it") }
        val k = e.key
        when {
            k.startsWith("anilist:") -> add(k)
            k.startsWith("tmdb:tv:") -> k.removePrefix("tmdb:tv:").substringBefore(':').toIntOrNull()?.let { add("tmdbTv:$it") }
            k.startsWith("tmdb:movie:") -> k.removePrefix("tmdb:movie:").toIntOrNull()?.let { add("tmdbMovie:$it") }
        }
    }

    /** The ids a work is stated or resolved to (resolved = from TMDB find / the KB id map, keyed by work number). */
    fun idsOf(w: Work, resolved: Map<Int, Set<String>>): Set<String> = buildSet {
        w.aniList?.let { add("anilist:$it") }
        w.tmdbTv?.let { add("tmdbTv:$it") }
        w.tmdbMovie?.let { add("tmdbMovie:$it") }
        w.imdb?.let { add("imdb:$it") }
        addAll(resolved[w.n].orEmpty())
    }

    /**
     * Pure: the reference track for a franchise, or null when no work of the order is in it.
     * [AtlasTrack.outline] lists every work (whole order, matched or not); [AtlasTrack.outlineKeys]
     * holds the franchise entry for each line when one matches (null = not found in this franchise).
     */
    fun trackFor(f: AtlasFranchise, o: Order, resolved: Map<Int, Set<String>>): AtlasTrack? {
        val byId = HashMap<String, AtlasEntry>()
        // the first entry wins for an id: a TV show's season entries share the show's TMDB id
        f.entries.forEach { e -> idsOf(e).forEach { id -> byId.getOrPut(id) { e } } }
        val used = HashSet<String>()
        val matches = o.works.map { w ->
            idsOf(w, resolved).firstNotNullOfOrNull { id -> byId[id]?.takeIf { it.key !in used } }?.also { used += it.key }
        }
        if (matches.all { it == null }) return null
        val outline = o.works.mapIndexed { i, w ->
            listOfNotNull(w.title, w.years.ifBlank { null }, w.generation.ifBlank { null }, if (matches[i] == null) "not found in this franchise" else null)
                .joinToString(" · ")
        }
        return AtlasTrack(
            name = o.name,
            confidence = if (o.kind == "verified") AtlasConfidence.VERIFIED else AtlasConfidence.COMMUNITY,
            sources = listOf(o.source + if (o.kind == "community") " (community, user-made)" else " (verified)"),
            keys = matches.mapNotNull { it?.key },
            outline = outline,
            outlineKeys = matches.map { it?.key },
            reference = true,
        )
    }

    // ------------------------------------------------------------------ runtime

    private var kbOrders: List<Order>? = null
    private val resolvedCache = HashMap<String, Map<Int, Set<String>>>()

    /** Shipped orders merged with the Knowledge Base copy (once per run; offline = shipped only). */
    suspend fun orders(): List<Order> {
        val kb = kbOrders ?: (runCatching { KnowledgeBase.ordersText() }.getOrNull().let(::parse)).also { kbOrders = it }
        return merge(bundled, kb)
    }

    /**
     * Ids for works stated only by IMDb id: the KB id map first (offline), then TMDB find (cached 30 days).
     * Only one-to-one answers are kept; nothing is guessed from titles.
     */
    suspend fun resolve(o: Order): Map<Int, Set<String>> {
        resolvedCache[o.id + "#" + o.revision]?.let { return it }
        val out = HashMap<Int, Set<String>>()
        o.works.forEach { w ->
            val ids = HashSet<String>()
            val imdb = w.imdb
            if (imdb != null && w.aniList == null) KnowledgeBase.aniListForExternal("imdb", imdb)?.let { ids += "anilist:$it" }
            if (imdb != null && w.tmdbTv == null && w.tmdbMovie == null) {
                val text = runCatching { AtlasUniverseRepository.tmdbTextWith("find/$imdb", "external_source=imdb_id", 30 * 86_400_000L) }.getOrNull()
                val found = text?.let { findIds(it) }.orEmpty()
                ids += found
                found.forEach { id ->
                    val (kind, v) = id.split(':', limit = 2)
                    KnowledgeBase.aniListForExternal(kind, v)?.let { ids += "anilist:$it" }
                }
            }
            if (ids.isNotEmpty()) out[w.n] = ids
        }
        return out.also { resolvedCache[o.id + "#" + o.revision] = it }
    }

    /** Pure: TMDB find answer -> "tmdbTv:id" / "tmdbMovie:id" (only when exactly one result of a kind). */
    fun findIds(text: String): Set<String> = runCatching {
        val o = json.parseToJsonElement(text).jsonObject
        buildSet {
            o["tv_results"]?.jsonArray?.takeIf { it.size == 1 }?.let { add("tmdbTv:" + it[0].jsonObject["id"]!!.jsonPrimitive.int) }
            o["movie_results"]?.jsonArray?.takeIf { it.size == 1 }?.let { add("tmdbMovie:" + it[0].jsonObject["id"]!!.jsonPrimitive.int) }
            // an episode/season hit names its show: the work is part of that show
            o["tv_episode_results"]?.jsonArray?.mapNotNull { (it as? JsonObject)?.get("show_id")?.jsonPrimitive?.int }?.distinct()
                ?.takeIf { it.size == 1 && none { s -> s.startsWith("tmdbTv:") } }?.let { add("tmdbTv:" + it[0]) }
        }
    }.getOrDefault(emptySet())

    /** Reference tracks for a franchise (all orders that touch it). */
    suspend fun tracksFor(f: AtlasFranchise): List<AtlasTrack> = orders().mapNotNull { o ->
        // network lookups only for franchises the order already touches through its stated ids
        if (trackFor(f, o, emptyMap()) == null) null else trackFor(f, o, resolve(o))
    }

    internal fun resetForTests() { kbOrders = null; resolvedCache.clear() }

    /** The shipped copy (the owner-approved order); the Knowledge Base `orders.json` keeps it current. */
    internal const val BUNDLED: String = """
{
 "version": 1,
 "orders": [
  {
   "id": "beyblade-complete-zypheris",
   "name": "Beyblade complete watch order",
   "kind": "community",
   "source": "IMDb list by Zypheris",
   "sourceUrl": "https://www.imdb.com/list/ls4101322471/",
   "revision": 1,
   "groups": [
    "Original Series",
    "Metal Saga",
    "Burst Series",
    "Beyblade X"
   ],
   "works": [
    {
     "n": 1,
     "title": "Beyblade",
     "years": "2001–2005",
     "generation": "Original Series",
     "imdb": "tt0328733"
    },
    {
     "n": 2,
     "title": "Beyblade: The Movie - Fierce Battle",
     "years": "2002",
     "generation": "Original Series",
     "imdb": "tt0459080",
     "aniList": 1670,
     "tmdbMovie": 166823
    },
    {
     "n": 3,
     "title": "Beyblade G-Revolution",
     "years": "2004",
     "generation": "Original Series",
     "imdb": "tt15332686"
    },
    {
     "n": 4,
     "title": "Beyblade V-Force: Super Tournament Battle",
     "years": "2002",
     "generation": "Original Series",
     "imdb": "tt0389777"
    },
    {
     "n": 5,
     "title": "Beyblade VForce: Ultimate Blader Jam",
     "years": "2003",
     "generation": "Original Series",
     "imdb": "tt15332778"
    },
    {
     "n": 6,
     "title": "Beyblade: Metal Fusion",
     "years": "2009–2013",
     "generation": "Metal Saga",
     "imdb": "tt1674928",
     "aniList": 5962,
     "tmdbTv": 37807
    },
    {
     "n": 7,
     "title": "Beyblade Metal Fusion: Cyber Pegasus",
     "years": "2009",
     "generation": "Metal Saga",
     "imdb": "tt27586195"
    },
    {
     "n": 8,
     "title": "Beyblade: Metal Fusion - Battle Fortress",
     "years": "2009",
     "generation": "Metal Saga",
     "imdb": "tt27586192"
    },
    {
     "n": 9,
     "title": "Beyblade: Metal Masters",
     "years": "2010",
     "generation": "Metal Saga",
     "imdb": "tt27586204"
    },
    {
     "n": 10,
     "title": "Beyblade: Metal Fusion (2010 entry)",
     "years": "2010",
     "generation": "Metal Saga",
     "imdb": "tt27586203"
    },
    {
     "n": 11,
     "title": "Metal Fight Beyblade VS the Sun: Sol Blaze, the Scorching Hot Invader (film)",
     "years": "2010",
     "generation": "Metal Saga",
     "imdb": "tt6419640"
    },
    {
     "n": 12,
     "title": "Beyblade: Shogun Steel",
     "years": "2012–2013",
     "generation": "Metal Saga",
     "imdb": "tt3021606"
    },
    {
     "n": 13,
     "title": "Beyblade Burst",
     "years": "2016–2023",
     "generation": "Burst Series",
     "imdb": "tt6348126",
     "aniList": 21236,
     "tmdbTv": 67667
    },
    {
     "n": 14,
     "title": "Beyblade: Burst God",
     "years": "2017",
     "generation": "Burst Series",
     "imdb": "tt27586224"
    },
    {
     "n": 15,
     "title": "Beyblade Burst: Battle Zero",
     "years": "2018",
     "generation": "Burst Series",
     "imdb": "tt27586228"
    },
    {
     "n": 16,
     "title": "Beyblade Burst Rise",
     "years": "2020",
     "generation": "Burst Series",
     "imdb": "tt11916718"
    },
    {
     "n": 17,
     "title": "Beyblade Burst Surge",
     "years": "2020–2021",
     "generation": "Burst Series",
     "imdb": "tt18554728"
    },
    {
     "n": 18,
     "title": "Beyblade Burst QuadDrive",
     "years": "2021–2022",
     "generation": "Burst Series",
     "imdb": "tt16344002"
    },
    {
     "n": 19,
     "title": "Beyblade Burst QuadStrike",
     "years": "2023",
     "generation": "Burst Series",
     "imdb": "tt27452735"
    },
    {
     "n": 20,
     "title": "Beyblade X",
     "years": "2023–",
     "generation": "Beyblade X",
     "imdb": "tt27865962",
     "aniList": 165159,
     "tmdbTv": 226688
    },
    {
     "n": 21,
     "title": "Beyblade X: XONE",
     "years": "2024",
     "generation": "Beyblade X",
     "imdb": "tt32376768"
    },
    {
     "n": 22,
     "title": "Beyblade X: Evobattle",
     "years": "2025",
     "generation": "Beyblade X",
     "imdb": "tt36997839"
    }
   ]
  }
 ]
}
"""
}
