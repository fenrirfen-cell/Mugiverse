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
    /** Where each id came from ("ARM id map", "TMDB external ids", "TVmaze lookup"). */
    val provenance: Map<String, String> = emptyMap(),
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

    /**
     * MugiVerse's own reviewed dataset (in this repository): continuation points with citations. Adding an
     * entry there extends coverage without an app update. Empty until entries are reviewed.
     */
    const val CURATED_URL = "https://raw.githubusercontent.com/fenrirfen-cell/Mugiverse/read-mode/docs/story-intel/continuations.json"

    /** Every source considered (Dec 2026 review). The UI shows this list so missing data is never a mystery. */
    val registry: List<IntelSource> = listOf(
        IntelSource("tmdb", "TMDB", "Episode and movie summaries, seasons, external ids", IntelState.CONNECTED, "Already used by the app"),
        IntelSource("anilist", "AniList", "Relations: sequels, source works, adaptations", IntelState.CONNECTED, "Already used by the app"),
        IntelSource("arm", "ARM id map (arm.haglund.dev)", "AniList ↔ Kitsu / MAL / TheTVDB / IMDb ids", IntelState.CONNECTED, "Already used by Ani-Drama and Atlas"),
        IntelSource("tvmaze", "TVmaze", "Episode summaries when TMDB has none", IntelState.CONNECTED, "Free API, CC BY-SA 4.0, credited where shown"),
        IntelSource("curated", "MugiVerse Story Intelligence dataset", "Cited continuation points (episode → chapter)", IntelState.CONNECTED, "Our own reviewed file; empty until entries are added with citations"),
        IntelSource("mangaupdates", "MangaUpdates", "Anime start / end chapter (community-edited)", IntelState.NOT_CONNECTED, "Free API with credit, but no stated id link to AniList — matching by title isn't allowed"),
        IntelSource("anibridge", "AniBridge mappings", "Episode-range mappings across AniList / TMDB / TVDB", IntelState.AWAITING_APPROVAL, "Dataset licence not stated (code is MIT); upstream sources have their own terms"),
        IntelSource("kitsu", "Kitsu", "Episode synopses for Kitsu ids", IntelState.AWAITING_APPROVAL, "Free to read, but no data licence or terms for reuse found"),
        IntelSource("jikan", "Jikan (MyAnimeList)", "Episode synopses", IntelState.NOT_CONNECTED, "Unofficial scraper of MyAnimeList; MyAnimeList's terms restrict this use"),
        IntelSource("wdtalo", "WhereDoesTheAnimeLeaveOff / AfterTheAnime / Kitanime", "Where the anime ends in the manga", IntelState.NOT_CONNECTED, "Websites without an API or data licence; their content isn't copied"),
        IntelSource("dango", "Dango community mapping", "Anime ↔ manga mapping", IntelState.NOT_CONNECTED, "No public repository or licence could be found"),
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
        return CrossIds(aniList = aniListId, mal = malId, kitsu = kitsu, tmdbTv = tmdb, tvdb = tvdb, imdb = imdb, provenance = prov)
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

    @Serializable private data class Curated(val version: Int = 1, val entries: List<CuratedEntry> = emptyList())
    @Serializable private data class CuratedEntry(
        val anilist: Int,
        val afterEpisode: Int? = null,
        val continuesIn: Int,
        val chapter: String? = null,
        val volume: String? = null,
        val confidence: String = "Community",
        val citations: List<String> = emptyList(),
    )

    /**
     * Cited continuation points for an AniList anime from the reviewed dataset (cached 1 day; offline: the
     * saved copy). An entry without at least one citation is ignored. Nothing is ever inferred from
     * episode or chapter counts.
     */
    suspend fun continuations(aniListAnime: Int): List<Continuation> = runCatching {
        val text = AniDramaDiskCache.text("storyintel|curated", AniDramaDiskCache.DAY, survivesRefresh = true) { httpGetText(CURATED_URL) }
        json.decodeFromString<Curated>(text).entries
            .filter { it.anilist == aniListAnime && it.citations.isNotEmpty() }
            .map { Continuation(it.anilist, it.afterEpisode, it.continuesIn, it.chapter, it.volume, it.confidence, it.citations, "MugiVerse Story Intelligence dataset") }
    }.getOrDefault(emptyList())

    /** Reverse direction (Reading side): where an anime adaptation of [aniListWork] stops, if cited. */
    suspend fun adaptationsOf(aniListWork: Int): List<Continuation> = runCatching {
        val text = AniDramaDiskCache.text("storyintel|curated", AniDramaDiskCache.DAY, survivesRefresh = true) { httpGetText(CURATED_URL) }
        json.decodeFromString<Curated>(text).entries
            .filter { it.continuesIn == aniListWork && it.citations.isNotEmpty() }
            .map { Continuation(it.anilist, it.afterEpisode, it.continuesIn, it.chapter, it.volume, it.confidence, it.citations, "MugiVerse Story Intelligence dataset") }
    }.getOrDefault(emptyList())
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
    if (open) StoryIntel.registry.filter { it.key in keys }.forEach { s ->
        Note("${s.name} — ${s.state.label}: ${s.note}", color = if (s.state == IntelState.CONNECTED) X.Muted else X.Warn)
    }
}
