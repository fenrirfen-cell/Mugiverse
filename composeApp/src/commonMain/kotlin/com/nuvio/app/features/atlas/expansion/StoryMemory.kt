package com.nuvio.app.features.atlas.expansion

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.rounded.Person
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nuvio.app.features.anidrama.AniDramaDiskCache
import com.nuvio.app.features.anidrama.AniDramaTime
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.watched.WatchedRepository
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/* ───────────── pure helpers (unit-tested) ───────────── */

data class EpisodeInfo(
    val season: Int, val episode: Int, val name: String, val overview: String?, val airDate: String?, val source: String? = null,
    /** Reviewed canon / filler / mixed / recap mark from the Knowledge Base (null = not reviewed). */
    val kind: String? = null,
    /** Characters in this episode's guest cast (TMDB), only ever shown for episodes inside your progress. */
    val guests: List<String> = emptyList(),
    /** The same guest roles with who plays them (character → actor). */
    val guestActors: List<Pair<String, String?>> = emptyList(),
)

/** The furthest regular episode you've watched (specials don't move the boundary). */
fun memoryBoundary(watched: Set<Pair<Int, Int>>): Pair<Int, Int>? =
    watched.filter { it.first > 0 }.maxWithOrNull(compareBy({ it.first }, { it.second }))

/**
 * The episodes your history confirms you watched (season > 0), in order. Gaps stay gaps: an episode before your
 * furthest one that isn't in your history is NOT counted as seen (recaps, credits and characters use this).
 */
fun watchedOnly(eps: List<EpisodeInfo>, watched: Set<Pair<Int, Int>>): List<EpisodeInfo> =
    eps.filter { it.season > 0 && (it.season to it.episode) in watched }.sortedWith(compareBy({ it.season }, { it.episode }))

/**
 * Credited characters of [eps] (episode order), de-duplicated by normalised name in one pass (was quadratic):
 * name → where you first met them.
 */
fun firstCredits(eps: List<EpisodeInfo>, movies: Boolean): LinkedHashMap<String, String> {
    val byKey = HashMap<String, String>()
    val out = LinkedHashMap<String, String>()
    eps.forEach { e ->
        e.guests.flatMap { StoryCharacters.creditNames(it) }.forEach { n ->
            val k = StoryCharacters.nameKey(n)
            if (k.isNotEmpty() && byKey.putIfAbsent(k, n) == null) out[n] = if (movies) e.name else "Season ${e.season} · Episode ${e.episode}"
        }
    }
    return out
}

/** One credited role: the character (what's shown) and who plays them (shown as "Played by", never as a portrait). */
data class CastCredit(
    val character: String, val actor: String?, val season: Int, val episode: Int, val at: String,
    /** Episodes this character is credited in, among the ones you've met (whole seasons: TMDB's count for the role). */
    val episodes: Int = 1,
    /** Billing order (0 = top-billed; series regulars credited in an episode keep theirs; guests come after). */
    val billing: Int = Int.MAX_VALUE,
)

/** How central a character is, from credits only (never guessed): Main · Recurring · Supporting · Guest. */
enum class CastTier(val label: String) { MAIN("Main"), RECURRING("Recurring"), SUPPORTING("Supporting"), GUEST("Guest") }

/**
 * Pure (tested): a TMDB character's tier. TV: by the share of episodes they're credited in (relative to the
 * most-credited character you've met) — half or more is Main, three or more Recurring, otherwise a billed regular is
 * Supporting and anyone else a Guest. Movies: by billing order.
 */
fun castTier(episodes: Int, maxEpisodes: Int, billing: Int, movies: Boolean): CastTier = when {
    movies -> when { billing < 6 -> CastTier.MAIN; billing < 15 -> CastTier.SUPPORTING; else -> CastTier.GUEST }
    maxEpisodes >= 4 && episodes * 2 >= maxEpisodes -> CastTier.MAIN
    maxEpisodes < 4 && billing < 6 -> CastTier.MAIN
    episodes >= 3 -> CastTier.RECURRING
    billing < 20 -> CastTier.SUPPORTING
    else -> CastTier.GUEST
}

/**
 * Pure (tested): the order characters are shown in — main cast first, then recurring, supporting and guests; within a
 * tier the most-credited, then the best-billed, then the earliest met. Before this the episode guests of your first
 * watched episodes filled the first cards (Modern Family: Dr. Miura and Jenkins before the family).
 */
fun <T> rankCast(items: List<T>, key: (T) -> String, weights: Map<String, CastCredit>, movies: Boolean): List<Pair<T, CastTier>> {
    val max = weights.values.maxOfOrNull { it.episodes } ?: 1
    return items.withIndex().map { (i, c) ->
        val w = weights[key(c)]
        Triple(c, castTier(w?.episodes ?: 1, max, w?.billing ?: Int.MAX_VALUE, movies), i)
    }.sortedWith(
        compareBy<Triple<T, CastTier, Int>> { it.second.ordinal }
            .thenByDescending { weights[key(it.first)]?.episodes ?: 1 }
            .thenBy { weights[key(it.first)]?.billing ?: Int.MAX_VALUE }
            .thenBy { it.third },
    ).map { it.first to it.second }
}

/**
 * Pure (tested): where you first met each character, in story order (season, then episode; a whole finished
 * season counts as its episode 0), de-duplicated by name; unnamed extras and groups dropped. Input order inside the
 * same episode is kept (callers pass the most-credited first).
 */
fun firstMet(credits: List<CastCredit>): List<CastCredit> {
    val at = HashMap<String, Int>()
    val out = ArrayList<CastCredit>()
    credits.sortedWith(compareBy({ it.season }, { it.episode })).forEach { c ->
        StoryCharacters.creditNames(c.character).forEach { n ->
            if (StoryCharacters.isGroup(n) || StoryCharacters.isRoleDescription(n)) return@forEach
            val k = StoryCharacters.nameKey(n)
            if (k.isEmpty()) return@forEach
            val i = at[k]
            // first meeting kept; credits from later seasons / episodes add up (how central the character is)
            if (i == null) { at[k] = out.size; out += c.copy(character = n) }
            else out[i] = out[i].copy(episodes = out[i].episodes + c.episodes, billing = minOf(out[i].billing, c.billing))
        }
    }
    return out
}

/**
 * Pure (tested): seasons whose whole cast counts as met — only seasons where every aired episode is in your viewing
 * history. A season you skipped or only partly watched (earlier or current) is never assumed watched: its cast
 * counts episode by episode, from the episodes your history confirms. [b] is kept for callers; it adds nothing.
 */
@Suppress("UNUSED_PARAMETER")
fun wholeSeasonsMet(eps: List<EpisodeInfo>, watched: Set<Pair<Int, Int>>, b: Pair<Int, Int>): Set<Int> =
    eps.filter { it.season > 0 }.groupBy { it.season }
        .filter { (season, l) -> l.isNotEmpty() && l.all { (season to it.episode) in watched } }.keys

/**
 * Pure (tested): an anime's watched episodes for recaps. With episode-by-episode history, only those episodes (gaps
 * stay unseen). When the history holds a single progress mark at episode N > 1 (a tracker's progress count rather
 * than per-episode history), that count is the source of truth: episodes 1..N.
 */
fun animeWithin(eps: List<EpisodeInfo>, watchedEps: Set<Int>, lastEp: Int): List<EpisodeInfo> =
    if (watchedEps.size >= 2 || lastEp <= 1) eps.filter { it.episode in watchedEps }.sortedBy { it.episode }
    else eps.filter { it.episode in 1..lastEp }.sortedBy { it.episode }

/**
 * Pure (tested): how the watched episodes are known, said plainly — episode-by-episode history, or a tracker's
 * progress count read as episodes 1..N (the tracker's own statement, not individually verified viewing).
 */
fun historyNote(watchedEps: Set<Int>, lastEp: Int): String =
    if (watchedEps.size >= 2 || lastEp <= 1) " · from your episode-by-episode history"
    else " · episodes 1–$lastEp from your tracker's progress count (not individually verified)"

/** Only episodes up to and including the boundary: nothing after it can appear in a recap. */
fun withinBoundary(eps: List<EpisodeInfo>, b: Pair<Int, Int>): List<EpisodeInfo> =
    eps.filter { it.season > 0 && (it.season < b.first || (it.season == b.first && it.episode <= b.second)) }
        .sortedWith(compareBy({ it.season }, { it.episode }))

enum class RecapScope(val label: String) { LAST("Last episode"), LAST3("Last 3"), SEASON("This season so far"), ALL("Everything so far") }

fun recapFor(within: List<EpisodeInfo>, scope: RecapScope, b: Pair<Int, Int>): List<EpisodeInfo> = when (scope) {
    RecapScope.LAST -> within.takeLast(1)
    RecapScope.LAST3 -> within.takeLast(3)
    RecapScope.SEASON -> within.filter { it.season == b.first }
    RecapScope.ALL -> within
}

/* ───────────── data ───────────── */

internal data class MemoryData(
    val title: String,
    val poster: String?,
    val kindLabel: String,
    /** "Up to S2 · E5 'Name'" / "Last watched: Episode 7" / null. */
    val lastText: String?,
    /** watched, total released (for the bar) when known. */
    val progress: Pair<Int, Int>?,
    val boundary: Pair<Int, Int>?,
    /** Episodes (or watched movies as season 0 items) inside the boundary, with their source summaries. */
    val within: List<EpisodeInfo>,
    val recapSource: String?,
    /** Why there's no recap (shown instead), null when one is available. */
    val unavailable: String?,
    val open: MetaPreview?,
    val movies: Boolean = false,
    /** The anime entry (AniList) the characters come from; null for TMDB-only titles. */
    val aniListId: Int? = null,
    /** AniList entries of this story you've finished (id → title): their casts count as met. */
    val finishedEntries: List<Pair<Int, String>> = emptyList(),
    /** AniList entries you've started (current one first): their MAIN characters count as met. */
    val startedEntries: List<Pair<Int, String>> = emptyList(),
    /**
     * TMDB cast you've met (series regulars of seasons you've finished, the cast of episodes and movies you've
     * watched), first meeting only, in story order. Character names; actors only as "Played by".
     */
    val cast: List<CastCredit> = emptyList(),
    /**
     * TMDB pages with this title's WHOLE cast ("movie/X/credits" for each movie, "tv/X/aggregate_credits"), used only
     * after you choose "Show all characters" (may spoil; owner request Dec 18).
     */
    val fullCastPaths: List<String> = emptyList(),
)

internal object StoryMemoryRepository {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    suspend fun load(seed: AtlasSeed): MemoryData? {
        // anime with an AniList id: local progress only (AniList has no per-episode summaries)
        AtlasUniverseRepository.aniListIdOf(seed)?.let { id -> return anime(seed, id) }
        val key = seed.franchiseKey
        val movie = key?.startsWith("tmdb:collection:") == true || (key == null && seed.type == "movie")
        return if (movie) movies(seed) else tv(seed)
    }

    /**
     * Anime: where you stopped comes from your history (AniList, MAL or Kitsu ids of this entry). Summaries
     * only when a stated id link reaches TMDB / TVmaze AND the episodes provably line up: the entry must be
     * the first of its story line and its episode count must match that show's season 1. Otherwise the recap
     * is unavailable and the reason is shown (no guessing).
     */
    private suspend fun anime(seed: AtlasSeed, id: Int): MemoryData? {
        val u = AtlasUniverseRepository.universe(seed) ?: return null
        val root = u.nodes["anilist:$id"] ?: u.nodes[u.rootKey] ?: return null
        val ids = StoryIntel.crossIdsForAniList(id, root.malId)
        val prefixes = listOfNotNull("anilist:$id", root.malId?.let { "mal:$it" }, ids.kitsu?.let { "kitsu:$it" })
        val items = WatchedRepository.uiState.value.items.filter { w -> prefixes.any { p -> w.id == p || w.id.startsWith("$p:") } }
        val watchedEps = items.mapNotNull { it.episode }.toSet()
        val lastEp = watchedEps.maxOrNull()
        val last = when {
            root.progress == NodeProgress.WATCHED && lastEp == null -> "Finished ${root.title}"
            lastEp != null -> "Last watched: episode $lastEp"
            root.watchedUnits > 0 -> "${root.watchedUnits} ${if (root.watchedUnits == 1) "episode" else "episodes"} watched"
            else -> null
        }
        val open = com.nuvio.app.features.anidrama.atlasAniListPreview(id, root.malId, root.openType == "movie", root.title, root.cover)
        val base = MemoryData(
            title = root.title, poster = root.cover, kindLabel = listOfNotNull(root.kind.label, root.format).distinct().joinToString(" · "),
            lastText = last, progress = root.episodes?.let { (lastEp ?: root.watchedUnits).coerceAtMost(it) to it }, boundary = null, within = emptyList(),
            recapSource = null, unavailable = null, open = open,
            aniListId = id,
            finishedEntries = u.nodes.values.filter { it.progress == NodeProgress.WATCHED && it.key.startsWith("anilist:") }
                .mapNotNull { n -> n.key.removePrefix("anilist:").toIntOrNull()?.let { it to n.title } }.take(8),
            // seasons you've started (this one first): their main characters are people you've met — a new season
            // never "forgets" the cast of the earlier ones you watched
            startedEntries = (listOf(root) + u.nodes.values.filter { it.progress == NodeProgress.STARTED && it.key.startsWith("anilist:") && it.key != root.key })
                .mapNotNull { n -> n.key.removePrefix("anilist:").toIntOrNull()?.let { it to n.title } }.take(6),
        )
        val first = u.neighbours(root.key).none { it.first.type == LinkType.PREQUEL }
        val tmdb = ids.tmdbTv
        val reason = when {
            lastEp == null -> "No episode numbers for this anime in your history, so there's no point to recap up to."
            "tmdbTv" in ids.conflicts || "tvdb" in ids.conflicts -> "Recap unavailable: Wikidata and the ARM id map name different shows for this anime, so neither is used."
            tmdb == null -> "Recap unavailable: no stated id link from AniList to TMDB / TheTVDB for this anime, and AniList has no episode summaries."
            else -> null
        }
        if (reason != null) return base.copy(unavailable = reason)
        // a later season (or counts that don't line up): match by original air date, used only when verified
        if (!first) return byAirDate(base, id, tmdb!!, lastEp!!, ids, root.episodes, root.releaseStatus == "RELEASING", watchedEps)
        val today = AniDramaTime.todayIso()
        val s1 = runCatching {
            json.decodeFromString<TSeasonDetail>(AtlasUniverseRepository.tmdbText("tv/$tmdb/season/1", 7 * AniDramaDiskCache.DAY) ?: return base.copy(unavailable = "Couldn't load episode summaries right now."))
        }.getOrNull() ?: return base.copy(unavailable = "Couldn't load episode summaries right now.")
        // the episodes must line up: same count (a finished entry) or the entry is still airing
        val countOk = root.episodes == null || root.episodes == s1.episodes.size || root.releaseStatus == "RELEASING"
        if (!countOk) return byAirDate(base, id, tmdb!!, lastEp!!, ids, root.episodes, root.releaseStatus == "RELEASING", watchedEps).let { r ->
            if (r.unavailable == null) r else r.copy(unavailable = "AniList lists ${root.episodes} episodes, TMDB's season 1 has ${s1.episodes.size}. " + r.unavailable)
        }
        val maze = StoryIntel.tvmazeSummaries(ids)
        val kinds = runCatching { KnowledgeBase.episodeKinds(id) }.getOrDefault(emptyMap())
        val eps = s1.episodes.filter { it.airDate == null || it.airDate <= today }.map { e ->
            val tm = e.overview?.takeIf { it.isNotBlank() }
            val alt = if (tm == null) maze[1 to e.episodeNumber] else null
            EpisodeInfo(
                1, e.episodeNumber, e.name ?: "Episode ${e.episodeNumber}", tm ?: alt?.text, e.airDate, if (tm != null) "TMDB" else alt?.source,
                kind = kinds[e.episodeNumber], guests = e.guests.mapNotNull { g -> g.character?.takeIf { it.isNotBlank() } },
            )
        }
        val b = 1 to lastEp!!
        val within = animeWithin(eps.filter { it.season == 1 }, watchedEps, lastEp).map { it.copy(season = 1) }
        return base.copy(
            boundary = b, within = within,
            recapSource = "Episode summaries: " + within.mapNotNull { it.source }.distinct().joinToString(" and ") { if (it == "TVmaze") "TVmaze (CC BY-SA 4.0)" else it } +
                " · matched through ARM id map → TMDB (first season, ${s1.episodes.size} episodes on both)" +
                historyNote(watchedEps, lastEp),
            unavailable = if (within.none { it.overview != null }) "No summaries exist for the episodes you've watched." else null,
        )
    }

    @Serializable private data class AiringResp(val data: AiringData? = null)
    @Serializable private data class AiringData(@SerialName("Media") val media: AiringMedia? = null)
    @Serializable private data class AiringMedia(val airingSchedule: AiringNodes? = null)
    @Serializable private data class AiringNodes(val nodes: List<AiringNode> = emptyList())
    @Serializable private data class AiringNode(val episode: Int = 0, val airingAt: Long = 0)
    @Serializable private data class TTvSeasons(val seasons: List<TSeasonRef> = emptyList())
    @Serializable private data class TSeasonRef(@SerialName("season_number") val number: Int = 0, @SerialName("air_date") val airDate: String? = null)

    /**
     * Episodes of an AniList entry matched to TMDB by original air date (AirDateMatch): AniList's airing schedule
     * (Japan dates) against TMDB's episode dates in the seasons around it. Used only when the match is verified, and
     * only up to the episode you last watched; otherwise the recap stays unavailable and says why.
     */
    private suspend fun byAirDate(base: MemoryData, id: Int, tmdb: Int, lastEp: Int, ids: CrossIds, episodes: Int?, stillAiring: Boolean, watched: Set<Int> = emptySet()): MemoryData {
        // AniList's count must agree with anime-offline-database's when both state one (otherwise no count to rely on)
        val aodEpisodes = runCatching { KnowledgeBase.aodFacts(id)?.first }.getOrNull()
        val expected = if (episodes != null && aodEpisodes != null && aodEpisodes != episodes) null else episodes
        val now = AniDramaTime.nowEpochMs() / 1000
        val body = """{"query":"query(${'$'}id:Int){Media(id:${'$'}id,type:ANIME){airingSchedule(perPage:200){nodes{episode airingAt}}}}","variables":{"id":$id}}"""
        val airing = runCatching {
            json.decodeFromString<AiringResp>(
                AniDramaDiskCache.text("atlasx|airing|$id", 3 * AniDramaDiskCache.DAY, survivesRefresh = true) {
                    com.nuvio.app.features.anidrama.AniListGate.post(body)
                },
            ).data?.media?.airingSchedule?.nodes.orEmpty()
        }.getOrNull() ?: return base.copy(unavailable = "Couldn't load air dates right now.")
        val al = airing.filter { it.episode > 0 && it.airingAt in 1..now }.map { AirDateMatch.AlEp(it.episode, AirDateMatch.japanDay(it.airingAt)) }
        if (al.size < 3) return base.copy(unavailable = "Recap unavailable: this is a later season, and too few air dates are known to match it to TMDB safely.")
        val seasons = runCatching { json.decodeFromString<TTvSeasons>(AtlasUniverseRepository.tmdbText("tv/$tmdb", 7 * AniDramaDiskCache.DAY) ?: "{}").seasons }.getOrDefault(emptyList())
        val lastDay = al.maxOf { it.day }
        // the seasons that premiered before this entry's last air date (the latest few): few requests, all cached
        val candidates = seasons.filter { it.number > 0 && (AirDateMatch.epochDay(it.airDate) ?: Long.MAX_VALUE) <= lastDay + 14 }.takeLast(3)
        val details = candidates.mapNotNull { sr ->
            runCatching { json.decodeFromString<TSeasonDetail>(AtlasUniverseRepository.tmdbText("tv/$tmdb/season/${sr.number}", 7 * AniDramaDiskCache.DAY) ?: return@mapNotNull null) }
                .getOrNull()?.let { sr.number to it }
        }
        val tvEps = details.flatMap { (sn, d) -> d.episodes.map { AirDateMatch.TvEp(sn, it.episodeNumber, AirDateMatch.epochDay(it.airDate)) } }
        val m = AirDateMatch.match(al, tvEps, expectedEpisodes = expected, airing = stillAiring)
        if (!m.verified) return base.copy(unavailable = "Recap unavailable: ${m.note}.")
        val target = m.mapping[lastEp] ?: return base.copy(unavailable = "Recap unavailable: your last episode ($lastEp) couldn't be matched by air date (${m.note}).")
        val maze = StoryIntel.tvmazeSummaries(ids)
        val kinds = runCatching { KnowledgeBase.episodeKinds(id) }.getOrDefault(emptyMap())
        val byKey = details.flatMap { (sn, d) -> d.episodes.map { (sn to it.episodeNumber) to it } }.toMap()
        // watched episodes only (a single tracker progress mark counts as 1..N, see animeWithin)
        val eps = m.mapping.filterKeys { if (watched.size >= 2) it in watched else it <= lastEp }.entries.sortedBy { it.key }.mapNotNull { (alNo, t) ->
            val e = byKey[t] ?: return@mapNotNull null
            val tm = e.overview?.takeIf { it.isNotBlank() }
            val alt = if (tm == null) maze[t] else null
            EpisodeInfo(
                t.first, t.second, e.name ?: "Episode $alNo", tm ?: alt?.text, e.airDate, if (tm != null) "TMDB" else alt?.source,
                kind = kinds[alNo], guests = e.guests.mapNotNull { g -> g.character?.takeIf { it.isNotBlank() } },
            )
        }
        return base.copy(
            boundary = target, within = eps,
            recapSource = "Episode summaries: " + eps.mapNotNull { it.source }.distinct().joinToString(" and ") { if (it == "TVmaze") "TVmaze (CC BY-SA 4.0)" else it } +
                " · matched to TMDB by original air date (${m.note})" + historyNote(watched, lastEp),
            unavailable = if (eps.none { it.overview != null }) "No summaries exist for the episodes you've watched." else null,
        )
    }

    private suspend fun tv(seed: AtlasSeed): MemoryData? {
        val tmdbId = seed.franchiseKey?.removePrefix("tmdb:tv:")?.takeIf { seed.franchiseKey.startsWith("tmdb:tv:") }
            ?: runCatching { TmdbService.ensureTmdbId(seed.id, "tv") }.getOrNull() ?: return null
        val show = json.decodeFromString<TShow>(AtlasUniverseRepository.tmdbText("tv/$tmdbId", 2 * AniDramaDiskCache.DAY) ?: return null)
        val watched = AtlasUniverseRepository.watchedEpisodeSet(tmdbId)
        val b = memoryBoundary(watched)
        val open = MetaPreview(id = "tmdb:$tmdbId", type = "series", name = show.name ?: seed.name, poster = poster(show.posterPath) ?: seed.poster)
        val aired = show.seasons.filter { it.seasonNumber > 0 }.sumOf { it.episodeCount }
        if (b == null) return MemoryData(
            show.name ?: seed.name, open.poster, "TV", null, null, null, emptyList(), null,
            "No watched episodes in your history yet, so there's nothing to recap.", open,
            fullCastPaths = listOf("tv/$tmdbId/aggregate_credits"),
        )
        val today = AniDramaTime.todayIso()
        val eps = (1..b.first).flatMap { n ->
            runCatching {
                // finished seasons hardly change: keep them longer
                val age = if (n < b.first) 30 * AniDramaDiskCache.DAY else 3 * AniDramaDiskCache.DAY
                json.decodeFromString<TSeasonDetail>(AtlasUniverseRepository.tmdbText("tv/$tmdbId/season/$n", age) ?: return@runCatching emptyList())
                    .episodes.filter { it.airDate == null || it.airDate <= today }
                    .map { EpisodeInfo(n, it.episodeNumber, it.name ?: "Episode ${it.episodeNumber}", it.overview?.takeIf { o -> o.isNotBlank() }, it.airDate, guests = it.guests.mapNotNull { g -> g.character?.takeIf { c -> c.isNotBlank() } }, guestActors = it.guests.mapNotNull { g -> g.character?.takeIf { c -> c.isNotBlank() }?.let { c -> c to g.name } }) }
            }.getOrDefault(emptyList())
        }
        // TMDB first; TVmaze (exact TheTVDB / IMDb id from TMDB) only for episodes TMDB has no summary for
        val filled = if (eps.any { it.overview == null }) {
            val maze = tmdbId.toIntOrNull()?.let { StoryIntel.tvmazeSummaries(StoryIntel.externalIds(it)) } ?: emptyMap()
            eps.map { e -> if (e.overview != null) e.copy(source = "TMDB") else maze[e.season to e.episode]?.let { e.copy(overview = it.text, source = it.source) } ?: e }
        } else eps.map { it.copy(source = "TMDB") }
        // recaps and credits only from episodes your history confirms (gaps before your furthest episode stay unseen)
        val within = watchedOnly(filled, watched)
        val lastEp = within.lastOrNull { it.season == b.first && it.episode == b.second }
        // an anime opened through TMDB (e.g. Beyblade): its AniList entry by the exact TMDB id link in the Knowledge
        // Base, so characters come from AniList too (TMDB has no character credits for many anime). Never by title.
        // the AniList entry for an anime TMDB show: the KB's one-to-one link, else the ARM id map (a show split into
        // several AniList seasons links to its first — the one whose main cast you met first)
        val linkedAniList = runCatching { KnowledgeBase.aniListForExternal("tmdbTv", tmdbId) }.getOrNull()?.takeIf { it > 0 }
            ?: runCatching { StoryIntel.aniListsForTmdbTv(tmdbId).firstOrNull() }.getOrNull()
        val cast = AtlasWork.run(60_000L) { tvCast(tmdbId, filled, within, watched, b) }.orEmpty()
        return MemoryData(
            title = show.name ?: seed.name, poster = open.poster, kindLabel = "TV",
            lastText = "Up to season ${b.first} · episode ${b.second}" + (lastEp?.name?.let { " “$it”" } ?: ""),
            progress = watched.count { it.first > 0 } to aired, boundary = b, within = within,
            aniListId = linkedAniList,
            startedEntries = listOfNotNull(linkedAniList?.let { it to (show.name ?: seed.name) }),
            recapSource = "Episode summaries: " + within.mapNotNull { it.source }.distinct().joinToString(" and ") { if (it == "TVmaze") "TVmaze (CC BY-SA 4.0)" else it }.ifBlank { "TMDB" },
            unavailable = when {
                eps.isEmpty() -> "Couldn't load episode summaries right now (no saved copy)."
                within.none { it.overview != null } -> "TMDB has no summaries for the episodes you've watched."
                else -> null
            },
            open = open,
            cast = cast,
            fullCastPaths = listOf("tv/$tmdbId/aggregate_credits"),
        )
    }

    /**
     * Series regulars and guests you've met: the whole cast of seasons you finished (every aired episode in your
     * history; TMDB aggregate credits, most-credited first); for every other season only the cast of each episode
     * your history confirms (episode credits, at most [MAX_EPISODE_CREDITS] lookups, cached). Skipped seasons are
     * never assumed watched; nothing from an episode you haven't watched.
     */
    private suspend fun tvCast(tmdbId: String, eps: List<EpisodeInfo>, within: List<EpisodeInfo>, watched: Set<Pair<Int, Int>>, b: Pair<Int, Int>): List<CastCredit> {
        val whole = wholeSeasonsMet(eps, watched, b)
        val out = ArrayList<CastCredit>()
        whole.sorted().forEach { s ->
            val agg = runCatching {
                json.decodeFromString<TAggregate>(AtlasUniverseRepository.tmdbText("tv/$tmdbId/season/$s/aggregate_credits", 30 * AniDramaDiskCache.DAY) ?: return@runCatching null)
            }.getOrNull() ?: return@forEach
            agg.cast.sortedByDescending { it.totalEpisodes }.forEachIndexed { billing, p ->
                p.roles.sortedByDescending { it.episodes }.forEach { r ->
                    r.character?.takeIf { it.isNotBlank() }?.let { out += CastCredit(it, p.name, s, 0, "Season $s", episodes = r.episodes.coerceAtLeast(1), billing = billing) }
                }
            }
        }
        within.filter { it.season !in whole }.take(MAX_EPISODE_CREDITS).forEach { e ->
            val at = "Season ${e.season} · Episode ${e.episode}"
            val c = runCatching {
                json.decodeFromString<TEpisodeCredits>(
                    AtlasUniverseRepository.tmdbText("tv/$tmdbId/season/${e.season}/episode/${e.episode}/credits", 30 * AniDramaDiskCache.DAY) ?: return@runCatching null,
                )
            }.getOrNull()
            // series regulars credited in this episode keep their billing; guests come after them
            c?.cast.orEmpty().sortedBy { it.order }.forEach { p ->
                p.character?.takeIf { it.isNotBlank() }?.let { out += CastCredit(it, p.name, e.season, e.episode, at, billing = p.order) }
            }
            c?.guests.orEmpty().forEach { p ->
                p.character?.takeIf { it.isNotBlank() }?.let { out += CastCredit(it, p.name, e.season, e.episode, at, billing = 100 + p.order) }
            }
            // without the episode lookup, the guest roles the season listing already gave
            if (c == null) e.guestActors.forEach { (ch, actor) -> out += CastCredit(ch, actor, e.season, e.episode, at) }
        }
        within.filter { it.season in whole }.forEach { e ->
            e.guestActors.forEach { (ch, actor) -> out += CastCredit(ch, actor, e.season, e.episode, "Season ${e.season} · Episode ${e.episode}") }
        }
        return firstMet(out)
    }

    private suspend fun movies(seed: AtlasSeed): MemoryData? {
        val watchedIds = AtlasUniverseRepository.watchedTmdb("movie")
        val u = AtlasUniverseRepository.universe(seed) ?: return null
        val parts = u.nodes.values.filter { it.kind == MediaKind.MOVIE }.sortedBy { it.date ?: "9999" }
        val seen = parts.filter { it.providerId in watchedIds }
        if (seen.isEmpty()) return MemoryData(
            u.title, parts.firstOrNull()?.cover, "Movies", null, null, null, emptyList(), null,
            "You haven't watched any of these yet, so there's nothing to recap.", null, movies = true,
            fullCastPaths = parts.take(20).map { "movie/${it.providerId}/credits" },
        )
        // the cast of the movies you've watched (each character met in the first of them they're credited in)
        val cast = AtlasWork.run(60_000L) {
            firstMet(seen.take(20).flatMapIndexed { i, n ->
                val c = runCatching {
                    json.decodeFromString<TEpisodeCredits>(AtlasUniverseRepository.tmdbText("movie/${n.providerId}/credits", 30 * AniDramaDiskCache.DAY) ?: return@runCatching null)
                }.getOrNull()
                c?.cast.orEmpty().sortedBy { it.order }.take(30).mapNotNull { p -> p.character?.takeIf { it.isNotBlank() }?.let { CastCredit(it, p.name, 1, i + 1, n.title, billing = p.order) } }
            })
        }.orEmpty()
        val summaries = seen.mapIndexed { i, n ->
            val overview = runCatching {
                json.decodeFromString<TMovieDetail>(AtlasUniverseRepository.tmdbText("movie/${n.providerId}", 14 * AniDramaDiskCache.DAY) ?: return@runCatching null).overview
            }.getOrNull()
            EpisodeInfo(1, i + 1, n.title, overview?.takeIf { it.isNotBlank() }, n.date)
        }
        val last = seen.last()
        return MemoryData(
            title = u.title, poster = last.cover, kindLabel = "Movies", lastText = "Last watched in order: ${last.title}",
            progress = seen.size to parts.count { it.progress != NodeProgress.UPCOMING }, boundary = 1 to summaries.size, within = summaries,
            recapSource = "Movie summaries: TMDB (only the ones you've watched)",
            unavailable = if (summaries.none { it.overview != null }) "TMDB has no summaries for these." else null,
            open = MetaPreview(id = last.openId ?: "tmdb:${last.providerId}", type = "movie", name = last.title, poster = last.cover), movies = true,
            fullCastPaths = parts.take(20).map { "movie/${it.providerId}/credits" },
            cast = cast,
        )
    }

    private fun poster(p: String?) = p?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w342$it" }

    @Serializable private data class TShow(
        val name: String? = null,
        @SerialName("poster_path") val posterPath: String? = null,
        val seasons: List<TSeason> = emptyList(),
    )
    @Serializable private data class TSeason(
        @SerialName("season_number") val seasonNumber: Int = 0,
        @SerialName("episode_count") val episodeCount: Int = 0,
    )
    @Serializable internal data class TSeasonDetail(val episodes: List<TEpisode> = emptyList())
    @Serializable internal data class TEpisode(
        @SerialName("episode_number") val episodeNumber: Int = 0,
        val name: String? = null,
        val overview: String? = null,
        @SerialName("air_date") val airDate: String? = null,
        @SerialName("guest_stars") val guests: List<TGuest> = emptyList(),
    )
    @Serializable internal data class TGuest(val character: String? = null, val name: String? = null)
    @Serializable private data class TCredit(val character: String? = null, val name: String? = null, val order: Int = 999)
    @Serializable private data class TEpisodeCredits(val cast: List<TCredit> = emptyList(), @SerialName("guest_stars") val guests: List<TCredit> = emptyList())
    @Serializable private data class TAggregate(val cast: List<TAggPerson> = emptyList())
    @Serializable private data class TAggPerson(
        val name: String? = null,
        val roles: List<TRole> = emptyList(),
        @SerialName("total_episode_count") val totalEpisodes: Int = 0,
    )
    @Serializable private data class TRole(val character: String? = null, @SerialName("episode_count") val episodes: Int = 0)

    private const val MAX_EPISODE_CREDITS = 40

    /** The whole cast from [MemoryData.fullCastPaths] (main billing first, each character once). Spoilers: opt-in only. */
    suspend fun fullCast(paths: List<String>): List<CastCredit> = AtlasWork.run(60_000L) {
        val out = ArrayList<CastCredit>()
        paths.forEachIndexed { i, path ->
            val text = runCatching { AtlasUniverseRepository.tmdbText(path, 30 * AniDramaDiskCache.DAY) }.getOrNull() ?: return@forEachIndexed
            if (path.endsWith("aggregate_credits")) {
                val agg = runCatching { json.decodeFromString<TAggregate>(text) }.getOrNull() ?: return@forEachIndexed
                agg.cast.sortedByDescending { it.totalEpisodes }.take(60).forEachIndexed { billing, p ->
                    p.roles.sortedByDescending { it.episodes }.firstOrNull()?.character?.takeIf { it.isNotBlank() }
                        ?.let { out += CastCredit(it, p.name, 0, 0, "Whole series", episodes = p.totalEpisodes.coerceAtLeast(1), billing = billing) }
                }
            } else {
                val c = runCatching { json.decodeFromString<TEpisodeCredits>(text) }.getOrNull() ?: return@forEachIndexed
                c.cast.sortedBy { it.order }.take(30).forEach { p ->
                    p.character?.takeIf { it.isNotBlank() }?.let { out += CastCredit(it, p.name, 1, i + 1, "Movie ${i + 1}", billing = p.order) }
                }
            }
        }
        firstMet(out)
    }.orEmpty()
    @Serializable private data class TMovieDetail(val overview: String? = null)
}

/* ───────────── UI ───────────── */

/**
 * Story Memory: a spoiler-safe refresher. Shows where you stopped; recaps are the source's own episode
 * (or movie) summaries, only up to what you've watched, and stay hidden until you pick how much to
 * reveal. Never changes progress; no character lists (no source limits them to what you've seen).
 */
@Composable
internal fun StoryMemory(seed: AtlasSeed, onBack: () -> Unit, onOpen: (MetaPreview) -> Unit) {
    var data by remember(seed) { mutableStateOf<MemoryData?>(null) }
    var loading by remember(seed) { mutableStateOf(true) }
    var revealed by remember(seed) { mutableStateOf<RecapScope?>(null) }
    LaunchedEffect(seed) {
        data = runCatching { AtlasWork.run { StoryMemoryRepository.load(seed) } }.getOrNull()
        loading = false
    }
    var scope by AtlasKept.value(seed, "memory.scope") { RecapScope.ALL }
    XPage("Story Memory", onBack, subtitle = data?.title ?: seed.name) {
        val d = data
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = X.Accent) }
            d == null -> Note("This title has no reliable TMDB or AniList link, so there's nothing to recap. Atlas never matches titles by name.", Modifier.padding(top = 16.dp))
            else -> Column(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(1f), state = AtlasKept.list(seed, "memory.list").also { com.nuvio.app.mugi.ReturnToTop(it) }, contentPadding = PaddingValues(bottom = 16.dp)) {
                    // Your story so far: the title's own art, where you stopped, the bar, the spoiler shield
                    item(key = "hero") {
                        XHero(d.poster, "Your story so far", d.lastText ?: "Nothing watched yet") {
                            d.progress?.let { (done, total) ->
                                if (total > 0) {
                                    XProgress(done.toFloat() / total, label = "${(done * 100 / total)}%")
                                    Text("$done / $total ${if (d.movies) "movies" else "released episodes"} · ${d.kindLabel}", color = X.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                                }
                            }
                            Text("🛡 Spoiler Shield active · nothing beyond your progress", color = X.Good, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                    if (d.unavailable != null) item(key = "na") { Note(d.unavailable, Modifier.padding(top = 6.dp)) }
                    val b = d.boundary
                    if (d.unavailable == null && b != null) {
                        item(key = "scope") {
                            val scopes = if (d.movies) listOf(RecapScope.LAST, RecapScope.ALL) else listOf(RecapScope.LAST, RecapScope.ALL)
                            XSegmented(
                                scopes.map { if (d.movies && it == RecapScope.LAST) "Last movie" else if (it == RecapScope.ALL) "Story so far" else it.label },
                                scopes.indexOf(scope).coerceAtLeast(0),
                            ) { i -> scope = scopes[i]; revealed = null }
                            if (!d.movies) ChipRow {
                                // the finer choices stay available
                                listOf(RecapScope.LAST3, RecapScope.SEASON).forEach { sc -> XChip(sc.label, scope == sc) { scope = sc; revealed = null } }
                            }
                        }
                        val shown = revealed?.let { recapFor(d.within, it, b) }.orEmpty()
                        if (revealed == null) item(key = "hidden") {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).xGlass(radius = 20.dp).padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(52.dp).xGlass(radius = 14.dp), contentAlignment = Alignment.Center) { Text("◡◡", color = X.Text, fontSize = 18.sp) }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Recap hidden", color = X.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (d.movies) "Only the movies you've watched." else "Only up to season ${b.first} · episode ${b.second}.",
                                        color = X.Muted, fontSize = 13.sp,
                                    )
                                }
                                AccentButton("Reveal recap") { revealed = scope }
                            }
                        } else item(key = "hide") {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
                                Spacer(Modifier.weight(1f))
                                GhostButton("Hide recap") { revealed = null }
                            }
                        }
                        items(shown, key = { "e-${it.season}-${it.episode}" }) { e ->
                            Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                                Text(
                                    if (d.movies) e.name else "S${e.season} · E${e.episode} · ${e.name}",
                                    color = X.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                )
                                e.kind?.let { k ->
                                    Tag(if (k == "conflicting") "Sources disagree on canon / filler" else "${k.replaceFirstChar { it.uppercase() }} · reviewed", if (k == "conflicting") X.Warn else X.Accent)
                                }
                                Text(e.overview ?: "No summary for this one.", color = if (e.overview != null) X.Text else X.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                                // per-recap credit stays with the recap (licence)
                                if (e.overview != null && e.source != null) Text(
                                    "— " + (if (e.source == "TVmaze") "TVmaze (tvmaze.com), CC BY-SA 4.0" else e.source),
                                    color = X.Muted, fontSize = 11.sp,
                                )
                            }
                        }
                        if (shown.isNotEmpty()) item(key = "src") { Note(d.recapSource ?: "") }
                        if (shown.isNotEmpty()) item(key = "ai-${revealed}") { CondenseCard(shown.mapNotNull { it.overview }.joinToString("\n\n"), d.recapSource) }
                    }
                    item(key = "chars") { Column { CharacterGallery(seed, d) } }
                    // Your journey: seasons up to where you are (from your own progress)
                    if (!d.movies && b != null && b.first >= 1) item(key = "journey") {
                        val finished = d.progress?.let { (done, total) -> total > 0 && done >= total } ?: false
                        Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), padding = 14.dp) {
                            Text("⚑  Your journey", color = X.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 12.dp), verticalAlignment = Alignment.Top) {
                                val seasons = (1..b.first).toList().takeLast(6)
                                seasons.forEachIndexed { i, sn ->
                                    val done = sn < b.first || finished
                                    Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(
                                            Modifier.size(34.dp).clip(RoundedCornerShape(50)).border(2.dp, if (done) X.Good else X.Accent, RoundedCornerShape(50)),
                                            contentAlignment = Alignment.Center,
                                        ) { Text(if (done) "✓" else "▶", color = if (done) X.Good else X.Accent, fontSize = 14.sp) }
                                        Text("Season $sn", color = X.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                                        Text(if (done) "Completed" else "In progress", color = if (done) X.Muted else X.Accent, fontSize = 12.sp)
                                    }
                                    if (i < seasons.lastIndex) Box(Modifier.padding(top = 16.dp).width(24.dp).height(2.dp).background(X.Good.copy(alpha = 0.6f)))
                                }
                            }
                        }
                    }
                    item(key = "credits") {
                        XCredits { IntelSourcesNote(setOf("tmdb", "tvmaze", "arm", "wikidata", "kb", "kitsu", "jikan", "anibridge", "anidb")) }
                        Note("Progress comes from your watch history and is never changed here.")
                    }
                }
                if (d.open != null) XBigAction("▶  Resume watching") {
                    val p = d.open
                    com.nuvio.app.features.atlas.AtlasNav.putAwayForDetails()
                    onOpen(p)
                }
            }
        }
    }
}

/**
 * Details page "Characters": the Story Memory character gallery on its own page, with the same Spoiler
 * Shield (Spoiler-safe by default, Full story only after a warning). Same data as Story Memory.
 */
@Composable
internal fun StoryCharactersPage(seed: AtlasSeed, onBack: () -> Unit) {
    var data by remember(seed) { mutableStateOf<MemoryData?>(null) }
    var loading by remember(seed) { mutableStateOf(true) }
    LaunchedEffect(seed) {
        data = runCatching { AtlasWork.run { StoryMemoryRepository.load(seed) } }.getOrNull()
        loading = false
    }
    XPage("Characters", onBack, subtitle = data?.title ?: seed.name) {
        val d = data
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = X.Accent) }
            d == null -> Note("This title has no reliable TMDB or AniList link, so its characters can't be listed safely. Titles are never matched by name.", Modifier.padding(top = 16.dp))
            else -> LazyColumn(Modifier.fillMaxSize(), state = com.nuvio.app.mugi.rememberToTopList(), contentPadding = PaddingValues(bottom = 16.dp)) {
                item(key = "chars") { Column { CharacterGallery(seed, d) } }
                item(key = "credits") {
                    XCredits { IntelSourcesNote(setOf("tmdb", "wikidata", "kb", "anidb")) }
                }
            }
        }
    }
}

/**
 * Optional on-device condensing of the revealed summaries (Settings → On-device AI recaps). Only on tap; the
 * result is shown only if every name and number in it appears in the source summaries.
 */
@Composable
private fun CondenseCard(source: String, credit: String?) {
    val x by AtlasXStore.data.collectAsState()
    val condense = AtlasXHooks.condense
    if (!x.aiCondense || condense == null || source.length < 400) return
    var result by remember(source) { mutableStateOf<String?>(null) }
    var note by remember(source) { mutableStateOf<String?>(null) }
    var busy by remember(source) { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        val r = result
        if (r == null) {
            GhostButton(if (busy) "Condensing on this phone…" else "Condense with on-device AI", enabled = !busy) {
                busy = true
                scope.launch {
                    val out = condense(source)
                    busy = false
                    when {
                        out.text == null -> note = out.reason ?: "Couldn't condense right now."
                        condensedIsGrounded(source, out.text) -> result = out.text
                        else -> note = "The condensed version named something the summaries don't, so it was discarded."
                    }
                }
            }
            note?.let { Text(it, color = X.Muted, fontSize = 12.sp) }
        } else {
            Text("Condensed on this phone (AI) from the summaries below — may leave details out", color = X.Muted, fontSize = 11.sp)
            Text(r, color = X.Text, fontSize = 14.sp, lineHeight = 20.sp)
            Text("Based on: ${credit ?: "the summaries shown"}", color = X.Muted, fontSize = 11.sp)
        }
    }
}

/* ───────────── Characters (Atlas 2.0, Claude 2 — character section only) ───────────── */

/**
 * Character gallery with portraits (AniList character images, never voice actors), most important first, unnamed
 * extras hidden. Spoiler Shield: Spoiler-safe (default; reset when you leave this story) shows only characters credited
 * in episodes you've watched or in the casts of entries you've finished; Reveal one shows a single character's
 * biography after a warning; Full story shows everything after a warning.
 */
@Composable
private fun CharacterGallery(seed: AtlasSeed, d: MemoryData) {
    // reset to Spoiler-safe whenever the story changes (remember(seed))
    var mode by remember(seed) { mutableStateOf(StoryCharacters.SpoilerMode.SPOILER_SAFE) }
    var confirmFull by remember(seed) { mutableStateOf(false) }
    var open by remember(seed) { mutableStateOf<StoryCharacters.StoryCharacter?>(null) }
    var all by remember(seed) { mutableStateOf(false) }
    var cast by remember(seed) { mutableStateOf<List<StoryCharacters.StoryCharacter>?>(null) }
    // "Show all characters" (owner request Dec 18): the whole TMDB cast, loaded only after the spoiler warning
    var fullExtra by remember(seed) { mutableStateOf<List<StoryCharacters.StoryCharacter>?>(null) }
    LaunchedEffect(mode, d.fullCastPaths) {
        if (mode == StoryCharacters.SpoilerMode.FULL_STORY && fullExtra == null && d.fullCastPaths.isNotEmpty()) {
            fullExtra = StoryMemoryRepository.fullCast(d.fullCastPaths)
                .filter { !StoryCharacters.isUnnamed(it.character) && !StoryCharacters.isGroup(it.character) && !StoryCharacters.isRoleDescription(it.character) }
                .map { c -> StoryCharacters.StoryCharacter(null, c.character, playedBy = c.actor, establishedAt = c.at, sources = listOf("TMDB credits")) }
        }
    }
    val showAllGate: @Composable () -> Unit = {
        if (confirmFull) Glass(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text("Show all characters?", color = X.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("Every listed character, their other names and biographies — including people and events you haven't reached yet.", color = X.Muted, fontSize = 13.sp)
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentButton("Show everything") { mode = StoryCharacters.SpoilerMode.FULL_STORY; confirmFull = false }
                GhostButton("Stay spoiler-safe") { confirmFull = false }
            }
        }
    }
    // credits only from episodes inside your progress
    var credited by remember(d) { mutableStateOf<Map<String, String>?>(null) }
    LaunchedEffect(seed, d.aniListId) {
        // everything below runs on a background thread (was on the main thread: the ANR)
        val creditsNow = AtlasWork.run {
            firstCredits(d.within, d.movies).also { m ->
                // regulars and movie casts (TMDB) — first meeting only, never from anything unwatched
                val keys = m.keys.mapTo(HashSet()) { StoryCharacters.nameKey(it) }
                d.cast.forEach { c -> if (keys.add(StoryCharacters.nameKey(c.character))) m[c.character] = c.at }
            }
        } ?: LinkedHashMap()
        credited = creditsNow
        val ids = (listOfNotNull(d.aniListId) + d.startedEntries.map { it.first } + d.finishedEntries.map { it.first }).distinct().take(8)
        val finished = HashMap<Int, String>()
        val casts = ids.flatMap { id ->
            val c = runCatching { StoryCharacters.aniListCast(id) }.getOrDefault(emptyList())
            d.finishedEntries.firstOrNull { it.first == id }?.let { (_, title) -> c.forEach { ch -> ch.aniListId?.let { finished[it] = title } } }
            d.startedEntries.firstOrNull { it.first == id }?.let { (_, title) ->
                StoryCharacters.mainCastMet(c).forEach { chId -> finished.putIfAbsent(chId, "Main character · $title") }
            }
            c
        }
        cast = AtlasWork.run {
            val played = d.cast.associate { StoryCharacters.nameKey(it.character) to it.actor }
            val wholeSeason = d.cast.filter { it.episode == 0 }.mapTo(HashSet()) { StoryCharacters.nameKey(it.character) }
            StoryCharacters.merge(casts, creditsNow, finished).filter { !StoryCharacters.isUnnamed(it.name) && !StoryCharacters.isGroup(it.name) }
                // TMDB-only credits that only describe a role ("King", "Magic Shop Owner") aren't characters you can follow
                .filter { it.aniListId != null || !StoryCharacters.isRoleDescription(it.name) }
                .map { c ->
                    val k = StoryCharacters.nameKey(c.name)
                    c.copy(
                        playedBy = c.playedBy ?: played[k],
                        established = if (c.aniListId == null && k in wholeSeason) StoryCharacters.Established.FINISHED_ENTRY else c.established,
                        sources = if (c.aniListId == null && d.cast.isNotEmpty()) listOf("TMDB credits") else c.sources,
                    )
                }
        }.orEmpty()
        // TMDB characters: main cast first (credits only), with their tier as the card label; AniList keeps its own roles
        cast = cast?.let { list ->
            if (list.any { it.aniListId != null }) list else {
                val weights = d.cast.associateBy { StoryCharacters.nameKey(it.character) }
                AtlasWork.run { rankCast(list, { StoryCharacters.nameKey(it.name) }, weights, d.movies).map { (c, tier) -> c.copy(role = c.role ?: tier.label.uppercase()) } } ?: list
            }
        }
        // TV / movies without AniList: the characters' own images from Wikidata / Commons (never an actor's photo)
        val tmdbId = d.open?.id?.takeIf { d.aniListId == null && it.startsWith("tmdb:") }?.removePrefix("tmdb:")
        val current = cast
        if (tmdbId != null && current != null && current.any { it.image == null }) {
            val portraits = AtlasWork.run { CharacterPortraits.forWork(if (d.movies) "movie" else "tv", tmdbId) }.orEmpty()
            if (portraits.isNotEmpty()) cast = current.map { c ->
                if (c.image != null) c else CharacterPortraits.match(portraits, c.name)?.let { p ->
                    c.copy(image = p.url, sources = c.sources + "Portrait: Wikimedia Commons via Wikidata")
                } ?: c
            }
        }
    }
    val credits = credited ?: run { Note("Loading characters…", Modifier.padding(top = 6.dp)); return }
    val list = cast
    if (list == null) {
        if (d.aniListId != null) Note("Loading characters…", Modifier.padding(top = 6.dp))
        else if (credits.isEmpty()) Note("Characters aren't listed: no connected source limits them to what you've watched here.", Modifier.padding(top = 6.dp))
        if (d.aniListId != null || credits.isEmpty()) return
    }
    val met = list ?: credits.map { (n, at) -> StoryCharacters.StoryCharacter(null, n, established = StoryCharacters.Established.EPISODE, establishedAt = at, sources = listOf("TMDB credits")) }
    val everyone = if (mode == StoryCharacters.SpoilerMode.FULL_STORY && fullExtra != null) {
        val keys = met.mapTo(HashSet()) { StoryCharacters.nameKey(it.name) }
        met + fullExtra.orEmpty().filter { keys.add(StoryCharacters.nameKey(it.name)) }
    } else met
    val visible = everyone.filter { it.visibleIn(mode) }
    val hidden = everyone.size - visible.size
    if (everyone.isEmpty()) {
        // spoiler-safe: characters come only from what you've watched, so say that instead of "none listed" (owner video Dec 18)
        val nothingWatched = d.within.isEmpty() && d.cast.isEmpty() && d.startedEntries.isEmpty() && d.finishedEntries.isEmpty()
        Note(
            when {
                nothingWatched && d.movies -> "Characters show up here once you've watched this movie, so nothing gets spoiled."
                nothingWatched -> "Characters show up here once you start watching, so nothing gets spoiled."
                else -> "No characters are listed for this title."
            },
            Modifier.padding(top = 6.dp),
        )
        // owner request Dec 18: a way to see them early anyway (warns first)
        if (d.fullCastPaths.isNotEmpty() || d.aniListId != null) {
            if (mode == StoryCharacters.SpoilerMode.FULL_STORY) Note(
                if (fullExtra == null && d.fullCastPaths.isNotEmpty()) "Loading all characters…" else "No source lists characters for this title yet.",
                Modifier.padding(top = 6.dp),
            )
            else if (!confirmFull) Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                AccentButton("Show all characters") { confirmFull = true }
            }
            showAllGate()
        }
        return
    }
    SectionTitle("Characters you've met") {
        if (visible.size > 6) Text(
            if (all) "Show less" else "See all ›", color = X.Accent, fontSize = 14.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { all = !all }.padding(8.dp),
        )
    }
    ChipRow {
        XChip("🛡 Spoiler-safe", mode != StoryCharacters.SpoilerMode.FULL_STORY) { mode = StoryCharacters.SpoilerMode.SPOILER_SAFE }
        XChip("Show all characters", mode == StoryCharacters.SpoilerMode.FULL_STORY) { if (mode != StoryCharacters.SpoilerMode.FULL_STORY) confirmFull = true }
    }
    showAllGate()
    (if (all) visible.take(60) else visible.take(6)).chunked(3).forEach { trio ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            trio.forEach { c ->
                Column(
                    Modifier.weight(1f).xGlass(radius = 16.dp).clickable(role = Role.Button, onClickLabel = "Open ${c.name}") { open = c }.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (c.image != null) XArt(c.image, Modifier.fillMaxWidth().height(104.dp), radius = 12.dp)
                    else CharacterPlaceholder(c.name, Modifier.fillMaxWidth().height(104.dp))
                    Text(c.name, color = X.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    val sub = c.role?.lowercase()?.replaceFirstChar { it.uppercase() } ?: c.playedBy?.let { "Played by $it" }
                    sub?.let { Text(it, color = X.Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            }
            repeat(3 - trio.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    Note(
        (if (hidden > 0 && mode != StoryCharacters.SpoilerMode.FULL_STORY) "$hidden more listed for this story aren't in your episodes yet — hidden by Spoiler Shield. " else "") +
            (if (everyone.any { it.aniListId != null }) "Portraits and names: AniList. "
            else "Character names: TMDB credits. Portraits only where the character has its own free image (Wikimedia Commons via Wikidata) — never an actor's photo. ") +
                "Met = credited in an episode or movie you've watched, or in a season you've finished.",
    )
    open?.let { c -> CharacterSheet(c, mode) { open = null } }
}

@Composable
private fun CharacterSheet(c: StoryCharacters.StoryCharacter, mode: StoryCharacters.SpoilerMode, onClose: () -> Unit) {
    // Reveal one: a single character's biography, after a warning; resets when the sheet closes
    var revealed by remember(c) { mutableStateOf(mode == StoryCharacters.SpoilerMode.FULL_STORY) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        Glass(Modifier.fillMaxWidth(), padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (c.image != null) XArt(c.image, Modifier.width(84.dp).height(118.dp), radius = 12.dp, contentDescription = c.name)
                else CharacterPlaceholder(c.name, Modifier.width(84.dp).height(118.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.name, color = X.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    c.nativeName?.let { Text(it, color = X.Muted, fontSize = 13.sp) }
                    c.role?.let { r -> Text(r.lowercase().replaceFirstChar { it.uppercase() } + " character", color = X.Muted, fontSize = 13.sp) }
                    c.playedBy?.let { Text("Played by $it", color = X.Muted, fontSize = 13.sp) }
                    Text(
                        when (c.established) {
                            StoryCharacters.Established.EPISODE -> "Met: " + (c.establishedAt ?: "an episode you've watched")
                            StoryCharacters.Established.FINISHED_ENTRY -> "Met in: " + (c.establishedAt ?: "an entry you've finished")
                            StoryCharacters.Established.UNKNOWN -> "Not in your episodes yet"
                        },
                        color = X.Accent, fontSize = 13.sp,
                    )
                }
            }
            if (c.aliases.isNotEmpty()) Text("Also known as: " + c.aliases.joinToString(), color = X.Text, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            if (mode == StoryCharacters.SpoilerMode.FULL_STORY && c.spoilerAliases.isNotEmpty()) Text("Spoiler names: " + c.spoilerAliases.joinToString(), color = X.Warn, fontSize = 13.sp)
            val bio = if (mode == StoryCharacters.SpoilerMode.FULL_STORY) c.fullDescription else c.description
            if (bio != null) {
                if (revealed) Text(bio.take(1200), color = X.Text, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
                else Column(Modifier.padding(top = 8.dp)) {
                    Text("The biography can mention later events.", color = X.Muted, fontSize = 13.sp)
                    AccentButton("Reveal biography", Modifier.padding(top = 6.dp)) { revealed = true }
                }
            }
            Text("Source: " + c.sources.joinToString(), color = X.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) { Spacer(Modifier.weight(1f)); GhostButton("Close") { onClose() } }
        }
    }
}


/** Pure (tested): up to two initials for a placeholder ("Hong Hae-in" → "HH", "Squidward" → "S"). */
internal fun initialsOf(name: String): String =
    name.split(' ', '-').filter { w -> w.firstOrNull()?.isLetter() == true }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }

private val PlaceholderTones = listOf(
    androidx.compose.ui.graphics.Color(0xFF1E3A4C) to androidx.compose.ui.graphics.Color(0xFF12202B),
    androidx.compose.ui.graphics.Color(0xFF2B2A4C) to androidx.compose.ui.graphics.Color(0xFF17162B),
    androidx.compose.ui.graphics.Color(0xFF1F3F38) to androidx.compose.ui.graphics.Color(0xFF122520),
    androidx.compose.ui.graphics.Color(0xFF3F2B3A) to androidx.compose.ui.graphics.Color(0xFF241722),
    androidx.compose.ui.graphics.Color(0xFF3A3424) to androidx.compose.ui.graphics.Color(0xFF221E14),
)

/**
 * A character without a reliable portrait: a calm tinted card (the tone follows the name, so it's stable) with the
 * initials and a faint figure — clearly "no portrait", never someone else's image.
 */
@Composable
internal fun CharacterPlaceholder(name: String, modifier: Modifier) {
    val (top, bottom) = PlaceholderTones[(name.hashCode() and 0x7fffffff) % PlaceholderTones.size]
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(top, bottom)))
            .border(1.dp, X.Accent.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
            .semantics { contentDescription = "$name, no portrait available" },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Rounded.Person, contentDescription = null,
            tint = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.07f), modifier = Modifier.fillMaxSize(0.9f),
        )
        Text(initialsOf(name), color = X.Accent.copy(alpha = 0.85f), fontSize = 28.sp, fontWeight = FontWeight.Bold)
    }
}
