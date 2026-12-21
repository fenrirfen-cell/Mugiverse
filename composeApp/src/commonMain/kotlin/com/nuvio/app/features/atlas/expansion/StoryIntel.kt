package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.addons.httpPostJson
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * MugiVerse Story Intelligence: one place for cross-provider ids, episode summaries, continuation points
 * (episode → chapter), their evidence, confidence and caching. Story Bridge and Story Memory ask it;
 * they never compute a continuation point or write a summary themselves.
 *
 * Every source is listed in [StoryIntel.registry] with its licence status. Only sources that are free,
 * openly usable and already approved or openly licensed are connected; the rest are listed as "not
 * connected" with the reason, so coverage can grow later by switching a provider on (no redesign).
 */

enum class IntelState(val label: String) { CONNECTED("Connected"), AWAITING_APPROVAL("Awaiting approval"), NOT_CONNECTED("Not connected") }

data class IntelSource(val key: String, val name: String, val use: String, val state: IntelState, val note: String)

/** Ids of one title across providers, each from a stated mapping (never from a title match). */
data class CrossIds(
    val aniList: Int? = null,
    val mal: Int? = null,
    val kitsu: Int? = null,
    val tmdbTv: Int? = null,
    val tvdb: Int? = null,
    val imdb: String? = null,
    val tvmaze: Int? = null,
    /** Where each id came from ("Wikidata", "ARM id map", "TMDB external ids"). */
    val provenance: Map<String, String> = emptyMap(),
    /** Ids two sources disagree on (shown; such an id is never used). */
    val conflicts: List<String> = emptyList(),
)

/** A summary text and who wrote it (shown with it, as the licence asks). */
data class Attributed(val text: String, val source: String, val license: String?)

/** A stated continuation point (from a cited dataset or your own note). Null fields = not stated. */
data class Continuation(
    val fromAniList: Int,
    val afterEpisode: Int?,
    val toAniList: Int,
    val chapter: String?,
    val volume: String?,
    val confidence: String,
    val citations: List<String>,
    val source: String,
)

object StoryIntel {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private const val ARM = "https://arm.haglund.dev/api/v2/ids?include=anilist,kitsu,myanimelist,themoviedb,thetvdb,imdb"
    private const val TVMAZE = "https://api.tvmaze.com/"

    /** Every source considered (Dec 2026 review). The UI shows this list so missing data is never a mystery. */
    val registry: List<IntelSource> = listOf(
        IntelSource("tmdb", "TMDB", "Episode and movie summaries, seasons, guest cast, external ids", IntelState.CONNECTED, "Already used by the app"),
        IntelSource("anilist", "AniList", "Relations: sequels, source works, adaptations", IntelState.CONNECTED, "Already used by the app"),
        IntelSource("arm", "ARM id map (arm.haglund.dev)", "AniList ↔ Kitsu / MAL / TheTVDB / IMDb ids", IntelState.CONNECTED, "Already used by Ani-Drama and Atlas"),
        IntelSource("tvmaze", "TVmaze", "Episode summaries when TMDB has none", IntelState.CONNECTED, "Free API, CC BY-SA 4.0, credited where shown"),
        IntelSource("kb", "MugiVerse Knowledge Base", "Reviewed continuation points, episode types, placements", IntelState.CONNECTED, "Our public, versioned repository; every entry cites its sources"),
        IntelSource("wikidata", "Wikidata (via the Knowledge Base)", "Cross-provider ids, \"based on\" links", IntelState.CONNECTED, "CC0"),
        IntelSource("mangaupdates", "MangaUpdates (via the Knowledge Base)", "\"Anime covers start – end\" notes for manga", IntelState.CONNECTED, "Community-edited; credited; linked to AniList through Wikidata ids only"),
        IntelSource("dango", "Dango community mapping (via the Knowledge Base)", "Volume → chapter boundaries", IntelState.CONNECTED, "MIT; community data"),
        IntelSource("anibridge", "AniBridge mappings", "Episode-range mappings across AniList / TMDB / TVDB", IntelState.AWAITING_APPROVAL, "Permission requested: the MIT code licence doesn't clearly cover upstream data (e.g. Anime-Lists has no licence)"),
        IntelSource("kitsu", "Kitsu", "Episode synopses for Kitsu ids", IntelState.AWAITING_APPROVAL, "No reuse terms found; Kitsu tracking itself is unchanged"),
        IntelSource("anidb", "AniDB", "Episode types", IntelState.NOT_CONNECTED, "Non-commercial API with strict per-client limits; not suited to an app"),
        IntelSource("jikan", "Jikan (MyAnimeList)", "Episode synopses", IntelState.NOT_CONNECTED, "Unofficial scraper of MyAnimeList; MyAnimeList's terms restrict this use"),
        IntelSource("wdtalo", "WhereDoesTheAnimeLeaveOff / AfterTheAnime / Kitanime", "Where the anime ends in the manga", IntelState.NOT_CONNECTED, "Websites without an API or data licence; their content isn't copied"),
    )

    // ------------------------------------------------------------------ ids

    /** AniList → Kitsu / MAL / TheTVDB / IMDb via ARM (cached 7 days), then TheTVDB → TMDB via TMDB's own find. */
    suspend fun crossIdsForAniList(aniListId: Int, mal: Int? = null): CrossIds {
        val body = "[{\"anilist\":$aniListId}]"
        val text = runCatching {
            AniDramaDiskCache.text("$ARM|$body", 7 * AniDramaDiskCache.DAY, survivesRefresh = true) { httpPostJson(ARM, body) }
        }.getOrNull()
        val o = (runCatching { json.parseToJsonElement(text ?: "[]") }.getOrNull() as? JsonArray)?.firstOrNull() as? JsonObject
        fun int(k: String) = (o?.get(k) as? JsonPrimitive)?.content?.toIntOrNull()
        fun str(k: String) = (o?.get(k) as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
        val prov = HashMap<String, String>()
        val kitsu = int("kitsu")?.also { prov["kitsu"] = "ARM id map" }
        val malId = (mal ?: int("myanimelist"))?.also { prov["mal"] = if (mal != null) "AniList" else "ARM id map" }
        val tvdb = int("thetvdb")?.also { prov["tvdb"] = "ARM id map" }
        val imdb = str("imdb")?.also { prov["imdb"] = "ARM id map" }
        val tmdb = tvdb?.let { tmdbFromTvdb(it) }?.also { prov["tmdbTv"] = "TMDB find (TheTVDB id)" }
        val arm = CrossIds(aniList = aniListId, mal = malId, kitsu = kitsu, tmdbTv = tmdb, tvdb = tvdb, imdb = imdb, provenance = prov)
        val kb = runCatching { KnowledgeBase.animeIds(aniListId) }.getOrNull() ?: return arm
        return merge(kb, arm)
    }

    /**
     * TMDB show → its AniList entries through the ARM id map (ids only; cached 7 days). A long anime is one TMDB show
     * but several AniList entries (one per season), so this can return more than one; the Knowledge Base's
     * one-to-one map skips such shows (Frieren: no AniList link, so Story Memory had no portraits).
     */
    suspend fun aniListsForTmdbTv(tmdbId: String): List<Int> {
        val id = tmdbId.filter { it.isDigit() }.ifEmpty { return emptyList() }
        val url = "https://arm.haglund.dev/api/v2/themoviedb?id=$id&include=anilist"
        val text = runCatching {
            AniDramaDiskCache.text("arm|tmdb|$id", 7 * AniDramaDiskCache.DAY, survivesRefresh = true) { httpGetText(url) }
        }.getOrNull() ?: return emptyList()
        return parseArmAniLists(text)
    }

    /** Pure (tested): AniList ids from an ARM answer (an array of {anilist: n}, or one object), smallest first. */
    internal fun parseArmAniLists(text: String): List<Int> = runCatching {
        val el = json.parseToJsonElement(text)
        val objs = (el as? JsonArray)?.mapNotNull { it as? JsonObject } ?: listOfNotNull(el as? JsonObject)
        objs.mapNotNull { (it["anilist"] as? JsonPrimitive)?.content?.toIntOrNull() }.filter { it > 0 }.distinct().sorted()
    }.getOrDefault(emptyList())

    /** Two id sources: agreeing ids are kept (both named), missing ones filled, disagreeing ones dropped and listed. */
    internal fun merge(a: CrossIds, b: CrossIds): CrossIds {
        val conflicts = ArrayList<String>()
        val prov = HashMap<String, String>()
        fun <T> pick(k: String, x: T?, y: T?): T? = when {
            x != null && y != null && x != y -> { conflicts += k; null }
            x != null -> { prov[k] = listOfNotNull(a.provenance[k], if (y != null) b.provenance[k] else null).distinct().joinToString(" + "); x }
            y != null -> { prov[k] = b.provenance[k] ?: ""; y }
            else -> null
        }
        return CrossIds(
            aniList = a.aniList ?: b.aniList, mal = pick("mal", a.mal, b.mal), kitsu = pick("kitsu", a.kitsu, b.kitsu),
            tmdbTv = pick("tmdbTv", a.tmdbTv, b.tmdbTv), tvdb = pick("tvdb", a.tvdb, b.tvdb), imdb = pick("imdb", a.imdb, b.imdb),
            tvmaze = pick("tvmaze", a.tvmaze, b.tvmaze), provenance = prov, conflicts = conflicts + a.conflicts + b.conflicts,
        )
    }

    @Serializable private data class Find(@SerialName("tv_results") val tv: List<FindHit> = emptyList())
    @Serializable private data class FindHit(val id: Int)

    private suspend fun tmdbFromTvdb(tvdb: Int): Int? = runCatching {
        json.decodeFromString<Find>(AtlasUniverseRepository.tmdbTextWith("find/$tvdb", "external_source=tvdb_id", 30 * AniDramaDiskCache.DAY) ?: return null).tv.singleOrNull()?.id
    }.getOrNull()

    @Serializable private data class Ext(@SerialName("tvdb_id") val tvdb: Int? = null, @SerialName("imdb_id") val imdb: String? = null)

    /** A TMDB show's TheTVDB / IMDb ids (TMDB's own external ids). */
    suspend fun externalIds(tmdbTv: Int): CrossIds = runCatching {
        val e = json.decodeFromString<Ext>(AtlasUniverseRepository.tmdbText("tv/$tmdbTv/external_ids", 30 * AniDramaDiskCache.DAY) ?: return CrossIds(tmdbTv = tmdbTv))
        CrossIds(tmdbTv = tmdbTv, tvdb = e.tvdb, imdb = e.imdb?.takeIf { it.isNotBlank() }, provenance = mapOf("tvdb" to "TMDB external ids", "imdb" to "TMDB external ids"))
    }.getOrDefault(CrossIds(tmdbTv = tmdbTv))

    // ------------------------------------------------------------------ TVmaze (CC BY-SA 4.0)

    @Serializable private data class MazeShow(val id: Int)
    @Serializable private data class MazeEp(
        val season: Int = 0,
        val number: Int? = null,
        val name: String? = null,
        val summary: String? = null,
        val airdate: String? = null,
    )

    /** TVmaze show id from an exact TheTVDB or IMDb id (TVmaze's lookup; no title search). */
    private suspend fun tvmazeId(ids: CrossIds): Int? {
        ids.tvmaze?.let { return it }
        val q = ids.tvdb?.let { "thetvdb=$it" } ?: ids.imdb?.let { "imdb=$it" } ?: return null
        return runCatching {
            val text = AniDramaDiskCache.text("tvmaze|lookup|$q", 30 * AniDramaDiskCache.DAY, survivesRefresh = true) { httpGetText("${TVMAZE}lookup/shows?$q") }
            json.decodeFromString<MazeShow>(text).id
        }.getOrNull()
    }

    /** TVmaze episode summaries (season, episode) → text, HTML removed. Cached 3 days. */
    suspend fun tvmazeSummaries(ids: CrossIds): Map<Pair<Int, Int>, Attributed> {
        val id = tvmazeId(ids) ?: return emptyMap()
        val eps = runCatching {
            val text = AniDramaDiskCache.text("tvmaze|episodes|$id", 3 * AniDramaDiskCache.DAY, survivesRefresh = true) { httpGetText("${TVMAZE}shows/$id/episodes") }
            json.decodeFromString<List<MazeEp>>(text)
        }.getOrDefault(emptyList())
        return eps.mapNotNull { e ->
            val n = e.number ?: return@mapNotNull null
            val s = e.summary?.let(::stripHtml)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            (e.season to n) to Attributed(s, "TVmaze", "CC BY-SA 4.0")
        }.toMap()
    }

    internal fun stripHtml(s: String): String =
        s.replace(Regex("<[^>]+>"), "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").trim()

    // ------------------------------------------------------------------ continuation points

    /** Reviewed continuation points for an AniList anime (Knowledge Base; never inferred from counts). */
    suspend fun continuations(aniListAnime: Int): List<Continuation> =
        runCatching { KnowledgeBase.continuations().filter { it.fromAniList == aniListAnime && it.citations.isNotEmpty() } }.getOrDefault(emptyList())
}

/** "Sources checked" under Story Bridge / Story Memory: what was used and what isn't connected (and why). */
@androidx.compose.runtime.Composable
internal fun IntelSourcesNote(keys: Set<String>) {
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.material3.Text(
        if (open) "Hide sources checked" else "Sources checked", color = X.Accent, fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp),
        modifier = androidx.compose.ui.Modifier.padding(horizontal = 8.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
            .clickable(role = androidx.compose.ui.semantics.Role.Button) { open = !open }.padding(10.dp),
    )
    if (open) {
        val upd = KnowledgeBase.updatedAt?.let { at ->
            val days = ((kotlin.time.Clock.System.now().toEpochMilliseconds() - at) / 86_400_000L).coerceAtLeast(0)
            if (days == 0L) "updated today" else "updated $days day" + (if (days == 1L) "" else "s") + " ago"
        } ?: "copy included with the app"
        Note(
            (if (KnowledgeBase.version > 0) "Knowledge Base v${KnowledgeBase.version}, $upd. " else "Knowledge Base not loaded yet (it loads with Story screens). ") +
                "Ids: Wikidata (CC0). Volumes and work types: dango-service/community-mapping (MIT, © 2026 community-mapping contributors). " +
                    "Anime ids and episode counts: anime-offline-database (manami-project), ODbL v1.0.",
        )
    }
    if (open) StoryIntel.registry.filter { it.key in keys }.forEach { s ->
        Note("${s.name} — ${s.state.label}: ${s.note}", color = if (s.state == IntelState.CONNECTED) X.Muted else X.Warn)
    }
}
