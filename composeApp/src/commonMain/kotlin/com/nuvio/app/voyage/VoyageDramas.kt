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
    private const val CHECKED_KEY = "voyage_drama_checked"
    private val mutex = Mutex()
    private var loaded = false
    private val checked = HashSet<String>()
    private val _ids = MutableStateFlow<Set<String>>(emptySet())
    val ids: StateFlow<Set<String>> = _ids.asStateFlow()

    /** True if this show is known to be a drama (from an earlier lookup). */
    fun isDrama(id: String): Boolean { ensureLoaded(); return id in _ids.value }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        runCatching {
            VoyageBridge.load(KEY)?.split('\n')?.filter { it.isNotBlank() }?.toSet()?.let { _ids.value = it }
            VoyageBridge.load(CHECKED_KEY)?.split('\n')?.filter { it.isNotBlank() }?.let { checked.addAll(it) }
        }
    }

    /** Looks up shows not checked yet (a few dozen at a time). */
    suspend fun learn(watched: List<WatchedItem>) = mutex.withLock {
        ensureLoaded()
        val shows = watched
            .filter { !it.type.equals("movie", true) && voyageModeForWatch(it.id, it.type) == VoyageMode.WATCH && it.id !in checked }
            .distinctBy { it.id }
            .take(60)
        if (shows.isEmpty()) return@withLock
        val found = _ids.value.toMutableSet()
        shows.forEach { w ->
            val tmdb = w.id.removePrefix("tmdb:").takeIf { w.id.startsWith("tmdb:") }?.toIntOrNull()
            val imdb = w.id.takeIf { it.startsWith("tt") }
            val region = runCatching { com.nuvio.app.features.anidrama.DramaRepository.regionOf(tmdb, imdb) }.getOrNull()
            // only remember a "no" when the lookup really answered (offline stays unchecked)
            if (region != null) {
                checked += w.id
                if (region.isDrama) found += w.id
            } else if (tmdb == null && imdb == null) {
                checked += w.id
            }
        }
        _ids.value = found
        runCatching {
            VoyageBridge.save(KEY, found.joinToString("\n"))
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
    val anime = rows.filter { voyageModeForWatch(it.id, it.type) == VoyageMode.ANI_DRAMA }
    val drama = rows.filter { it.id in dramaIds }
    val watch = rows.filter { voyageModeForWatch(it.id, it.type) == VoyageMode.WATCH && it.id !in dramaIds }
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
