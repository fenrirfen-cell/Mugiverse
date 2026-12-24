package com.nuvio.app.features.tube

import com.nuvio.app.voyage.nowMs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The playlist you pressed "Play all" on. Opening any other video ends it. */
object TubeQueue {
    var videos: List<TubeVideo> = emptyList()
}

internal suspend fun <T> orNull(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/**
 * Home without an account: videos that go with what you watched last and saved, new ones from your channels, and what's
 * popular as long as Tube doesn't know you yet. Scrolling on asks what goes with the videos already shown, so it doesn't end.
 */
object TubeForYou {
    data class Because(val video: TubeVideo, val videos: List<TubeVideo>)

    data class State(val videos: List<TubeVideo> = emptyList(), val because: List<Because> = emptyList(), val loading: Boolean = false, val failed: Boolean = false, val end: Boolean = false)

    private const val FRESH = 30 * 60_000L
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val turn = Mutex()
    private val asked = mutableSetOf<String>()
    private var at = 0L
    private var from: List<String> = emptyList()

    suspend fun start(force: Boolean = false) = turn.withLock {
        val data = TubeStore.state.value
        val seeds = (data.watched.take(4).map { it.video.id } + data.saved.take(2).map { it.id }).distinct()
        val s = _state.value
        // the first videos you watch say a lot; after that it may stay the same for a while
        val news = from.size < 2 && seeds != from
        if (!force && !news && s.videos.isNotEmpty() && nowMs() - at in 0..FRESH) return@withLock
        _state.value = s.copy(loading = true, failed = false)
        try {
            val lists = coroutineScope {
                val near = seeds.map { id -> async { orNull { TubeBridge.details?.invoke(id)?.related } } }
                val popular = if (seeds.size >= 2) emptyList() else listOf("music", "gaming").map { k -> async { orNull { TubeBridge.popular?.invoke(k)?.take(20) } } }
                (near + popular).awaitAll().map { it.orEmpty() }
            }
            val mine = TubeFeed.state.value.videos(data.channels, null).take(20)
            val seen = data.watched.map { it.video.id }.toSet()
            val because = rows(data.watched.take(4).map { it.video }, lists, seen)
            val videos = TubeRules.mix(listOf(mine) + lists, seen + because.flatMap { b -> b.videos.map { it.id } })
            if (videos.isEmpty()) {
                _state.value = s.copy(loading = false, failed = true)
            } else {
                asked.clear()
                asked += seeds
                from = seeds
                at = nowMs()
                _state.value = State(videos, because)
            }
        } catch (e: CancellationException) {
            _state.value = _state.value.copy(loading = false)
            throw e
        }
    }

    /** "Because you watched": two rows at most, without a video twice, and only rows worth having. */
    fun rows(watched: List<TubeVideo>, near: List<List<TubeVideo>>, seen: Set<String>): List<Because> {
        val used = seen.toMutableSet()
        val out = mutableListOf<Because>()
        for ((v, list) in watched.zip(near)) {
            if (out.size == 2) break
            // the other half stays for "For you"
            val row = list.filter { it.id !in used }.distinctBy { it.id }.take(10)
            if (row.size < 4) continue
            used += row.map { it.id }
            out += Because(v, row)
        }
        return out
    }

    suspend fun more() = turn.withLock {
        val s = _state.value
        if (s.videos.isEmpty() || s.end) return@withLock
        _state.value = s.copy(loading = true, failed = false)
        try {
            val seen = (s.videos.map { it.id } + TubeStore.state.value.watched.map { it.video.id }).toSet()
            var wrong = 0
            repeat(4) {
                val seed = s.videos.firstOrNull { it.id !in asked } ?: return@repeat
                asked += seed.id
                val next = orNull { TubeBridge.details?.invoke(seed.id)?.related }
                if (next == null) wrong++
                val fresh = next.orEmpty().filter { it.id !in seen }.distinctBy { it.id }
                if (fresh.isNotEmpty()) {
                    _state.value = State(s.videos + fresh, s.because, end = s.videos.size + fresh.size > 600)
                    return@withLock
                }
            }
            _state.value = s.copy(loading = false, failed = wrong > 0, end = wrong == 0)
        } catch (e: CancellationException) {
            _state.value = _state.value.copy(loading = false)
            throw e
        }
    }

    private val shelves = mutableMapOf<String, Pair<Long, List<TubeVideo>>>()

    /** Music or Gaming. Throws when YouTube doesn't answer. */
    suspend fun shelf(kind: String): List<TubeVideo> {
        shelves[kind]?.let { (t, v) -> if (nowMs() - t in 0..FRESH) return v }
        val videos = TubeBridge.popular?.invoke(kind).orEmpty()
        if (videos.isNotEmpty()) shelves[kind] = nowMs() to videos
        return videos
    }
}
