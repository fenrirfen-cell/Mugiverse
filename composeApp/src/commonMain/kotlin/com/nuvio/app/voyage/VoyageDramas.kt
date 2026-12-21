package com.nuvio.app.voyage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.nuvio.app.features.watched.WatchedItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Which watched shows are K-, C- or J-dramas. An ID alone can't tell (they look like any TV show),
 * so each show is looked up once on TMDB and the answer is kept on the phone. Ani-Drama counts
 * these with anime; Watch leaves them out. Used by the map, Captain's Log, the recap and the
 * daily watch-time log.
 */
object VoyageDramas {
    private const val KEY = "voyage_drama_ids"
    private const val ANIME_KEY = "voyage_tmdb_anime_ids"
    // v2: the shared rule (MediaClassifier) judges by country first, so shows the old rule called "not a drama"
    // (Korean show, other original language) are asked again once
    private const val CHECKED_KEY = "voyage_drama_checked_v2"
    private val mutex = Mutex()
    private var loaded = false
    private val checked = HashSet<String>()
    private val _ids = MutableStateFlow<Set<String>>(emptySet())
    val ids: StateFlow<Set<String>> = _ids.asStateFlow()
    /** Shows with ordinary TMDB / IMDb ids that TMDB says are Japanese animation. */
    private val _animeIds = MutableStateFlow<Set<String>>(emptySet())
    val animeIds: StateFlow<Set<String>> = _animeIds.asStateFlow()

    /** True if this show is known to be a drama (from an earlier lookup). */
    fun isDrama(id: String): Boolean { ensureLoaded(); return id in _ids.value }

    /** True if TMDB said this show is anime (an id that doesn't say so itself). */
    fun isAnime(id: String): Boolean { ensureLoaded(); return id in _animeIds.value }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        runCatching {
            fun read(k: String) = VoyageBridge.load(k)?.split('\n')?.filter { it.isNotBlank() }
            read(KEY)?.toSet()?.let { _ids.value = it }
            read(ANIME_KEY)?.toSet()?.let { _animeIds.value = it }
            read(CHECKED_KEY)?.let { checked.addAll(it) }
        }
    }

    /** Looks up watched shows not checked yet (a few dozen at a time). */
    suspend fun learn(watched: List<WatchedItem>) =
        learnShows(watched.map { Triple(it.id, it.type, null) })

    /**
     * Looks up shows and films not checked yet: (id, type, tmdb id if known). Ids that already say "anime" are
     * skipped; films are only checked for "anime film". One small TMDB call per new show, done once and kept.
     */
    suspend fun learnShows(shows: List<Triple<String, String, Int?>>) = mutex.withLock {
        ensureLoaded()
        val todo = shows
            .filter { (id, type, _) -> voyageModeForWatch(id, type) == VoyageMode.WATCH && id !in checked }
            .distinctBy { it.first }
            .take(60)
        if (todo.isEmpty()) return@withLock
        val dramas = _ids.value.toMutableSet()
        val anime = _animeIds.value.toMutableSet()
        val asked = ArrayList<String>()
        var anyAnswer = false
        todo.forEach { (id, type, knownTmdb) ->
            val tmdb = knownTmdb ?: id.removePrefix("tmdb:").takeIf { id.startsWith("tmdb:") }?.toIntOrNull()
            val imdb = id.takeIf { it.startsWith("tt") }
            if (tmdb == null && imdb == null) { checked += id; return@forEach }
            // films: only "is it an anime film" (Asian live-action films stay Movies); shows: the full shared rule
            if (type.equals("movie", true)) {
                val isAnime = runCatching { com.nuvio.app.features.anidrama.DramaRepository.isAnimeFilm(tmdb, imdb) }.getOrNull()
                if (isAnime == true) anime += id
                if (isAnime != null) anyAnswer = true
            } else {
                val region = runCatching { com.nuvio.app.features.anidrama.DramaRepository.regionOf(tmdb, imdb) }.getOrNull()
                if (region == com.nuvio.app.features.anidrama.AniDramaRegion.Anime) anime += id
                else if (region?.isDrama == true) dramas += id
                if (region != null) anyAnswer = true
            }
            asked += id
        }
        // "no answer" means "not anime or a drama" when the phone is online; if nothing at all came
        // back for a bigger batch it was probably offline, so ask those again next time
        if (anyAnswer || asked.size < 4) checked += asked
        _ids.value = dramas
        _animeIds.value = anime
        runCatching {
            VoyageBridge.save(KEY, dramas.joinToString("\n"))
            VoyageBridge.save(ANIME_KEY, anime.joinToString("\n"))
            VoyageBridge.save(CHECKED_KEY, checked.joinToString("\n"))
        }
    }
}

/** The drama set for these inputs; starts with what's known and grows as lookups finish. */
@Composable
internal fun rememberDramaIds(inputs: VoyageInputs): Set<String> {
    val ids by VoyageDramas.ids.collectAsState()
    LaunchedEffect(inputs.watched.size) { runCatching { VoyageDramas.learn(inputs.watched) } }
    VoyageDramas.isDrama("") // loads what's saved
    return ids
}

/** Ani-Drama and Watch counts that know about dramas. */
data class WatchSplit(val movies: Int, val tvEpisodes: Int, val animeEpisodes: Int, val dramaEpisodes: Int, val titles: Int)

fun watchSplit(inputs: VoyageInputs, range: VoyageRange, dramaIds: Set<String>, mode: VoyageMode): WatchSplit {
    val day = VoyageBridge.localDay
    val start = VoyageBridge.rangeStartDay(range)
    val rows = inputs.watched.filter { it.markedAtEpochMs > 0 && (start == null || day(it.markedAtEpochMs) >= start) }
    fun ep(w: WatchedItem) = !w.type.equals("movie", true) && (w.season != null && w.episode != null || !w.videoId.isNullOrBlank())
    val anime = rows.filter { voyageModeForWatch(it.id, it.type) == VoyageMode.ANI_DRAMA || VoyageDramas.isAnime(it.id) }
    val drama = rows.filter { it.id in dramaIds }
    val watch = rows.filter { watchModeOf(it.id, it.type) == VoyageMode.WATCH && it.id !in dramaIds }
    val titles = when (mode) {
        VoyageMode.ANI_DRAMA -> (anime + drama).map { it.id }.distinct().size
        VoyageMode.WATCH -> watch.map { it.id }.distinct().size
        else -> rows.map { it.id }.distinct().size
    }
    return WatchSplit(
        movies = watch.count { it.type.equals("movie", true) },
        tvEpisodes = watch.count(::ep),
        animeEpisodes = anime.count(::ep),
        dramaEpisodes = drama.count(::ep),
        titles = titles,
    )
}

/** Watch or Ani-Drama for a watched / saved title, counting what TMDB told us (anime, Asian dramas). */
fun watchModeOf(id: String, type: String?, genres: List<String> = emptyList()): VoyageMode =
    if (voyageModeForWatch(id, type, genres) == VoyageMode.ANI_DRAMA || VoyageDramas.isAnime(id) || VoyageDramas.isDrama(id)) VoyageMode.ANI_DRAMA
    else VoyageMode.WATCH
