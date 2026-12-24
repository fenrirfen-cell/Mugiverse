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
 * Home. Signed in: what YouTube itself picks for you ([TubeMine]). Otherwise, or when that doesn't load: what goes with
 * the videos you watched and saved, kept to your taste ([TubeTaste]). Scrolling on goes back through your own videos and
 * searches, never through what's merely on the screen: that way one odd video brings a hundred (owner, Dec 24).
 */
object TubeForYou {
    data class Because(val video: TubeVideo, val videos: List<TubeVideo>)

    data class State(
        val videos: List<TubeVideo> = emptyList(), val because: List<Because> = emptyList(), val loading: Boolean = false, val failed: Boolean = false, val end: Boolean = false,
        /** Picked by YouTube for your account. */
        val yours: Boolean = false,
        /** You play music in MugiTube, so its row makes sense on Home. */
        val music: Boolean = false,
    )

    private const val FRESH = 30 * 60_000L
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val turn = Mutex()
    private val asked = mutableSetOf<String>()
    private var at = 0L
    private var from: List<String> = emptyList()
    private var signed = false
    /** What comes after YouTube's own picks. */
    private var rest: String? = null

    suspend fun start(force: Boolean = false) = turn.withLock {
        val data = TubeStore.state.value
        val seeds = seeds(data).take(6)
        val s = _state.value
        val signedIn = TubeBridge.signedIn.value
        // the first videos you watch say a lot; after that it may stay the same for a while
        val news = (from.size < 2 && seeds != from) || signedIn != signed
        if (!force && !news && s.videos.isNotEmpty() && nowMs() - at in 0..FRESH) return@withLock
        // signed out: the picks of that account don't stay on the screen
        _state.value = (if (signedIn != signed && s.yours) State() else s).copy(loading = true, failed = false)
        try {
            val taste = TubeTaste.of(data)
            val (page, lists) = coroutineScope {
                val yours = async { if (signedIn) orNull { TubeBridge.mine?.invoke(TubeMine.HOME, null) }?.takeIf { it.signedIn && it.rows.isNotEmpty() } else null }
                val near = seeds.map { id -> async { near(id) } }
                yours.await() to near.awaitAll()
            }
            val seen = data.watched.filterNot { it.unfinished }.map { it.video.id }.toSet() + setOfNotNull(data.carryOn?.video?.id)
            val watched = data.watched.take(4).map { it.video }
            val because = rows(watched, watched.map { v -> seeds.indexOf(v.id).let { i -> if (i < 0) emptyList() else lists[i].filter(taste::fits) } }, data.watched.map { it.video.id }.toSet())
            val without = seen + because.flatMap { b -> b.videos.map { it.id } }
            val videos = if (page != null) TubeRules.mix(listOf(page.rows.map { it.video }), without) else {
                val mine = TubeFeed.state.value.videos(data.channels, null).take(20)
                val popular = if (seeds.size >= 2) emptyList() else coroutineScope { listOf("music", "gaming").map { k -> async { orNull { TubeBridge.popular?.invoke(k)?.take(20) }.orEmpty() } }.awaitAll() }
                TubeRules.mix(listOf(mine) + lists.map(taste::best) + popular, without)
            }
            if (videos.isEmpty() && because.isEmpty()) {
                _state.value = _state.value.copy(loading = false, failed = true)
            } else {
                asked.clear()
                asked += seeds
                from = seeds
                signed = signedIn
                rest = page?.more
                at = nowMs()
                _state.value = State(videos, because, yours = page != null, music = taste.music)
            }
        } catch (e: CancellationException) {
            _state.value = _state.value.copy(loading = false)
            throw e
        }
    }

    /** Your own videos, the ones that say most about you first: what you watched (not what you left at once), then what you saved. */
    fun seeds(data: TubeData): List<String> {
        val liked = data.watched.filter { TubeTaste.weight(it) >= 0.2f }.map { it.video.id }
        return (liked.take(4) + data.saved.take(2).map { it.id } + liked.drop(4) + data.saved.drop(2).map { it.id }).distinct()
    }

    private suspend fun near(id: String): List<TubeVideo> = orNull { TubeBridge.details?.invoke(id)?.related }.orEmpty()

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
            val data = TubeStore.state.value
            val seen = (s.videos.map { it.id } + s.because.flatMap { b -> b.videos.map { it.id } } + data.watched.filterNot { it.unfinished }.map { it.video.id }).toSet()
            fun show(fresh: List<TubeVideo>, last: Boolean = false) { _state.value = s.copy(videos = s.videos + fresh, loading = false, end = last || s.videos.size + fresh.size > 600) }
            if (s.yours) {
                var token = rest ?: run { show(emptyList(), last = true); return@withLock }
                repeat(3) {
                    val page = orNull { TubeBridge.mine?.invoke(TubeMine.HOME, token) }
                    if (page == null) { _state.value = s.copy(loading = false, failed = true); return@withLock }
                    rest = page.more
                    val fresh = page.rows.map { it.video }.filter { it.id !in seen }.distinctBy { it.id }
                    if (fresh.isNotEmpty()) { show(fresh); return@withLock }
                    token = page.more ?: run { show(emptyList(), last = true); return@withLock }
                }
                show(emptyList(), last = true)
                return@withLock
            }
            val taste = TubeTaste.of(data)
            var tries = 0
            var answers = 0
            while (tries < 4) {
                val id = seeds(data).take(60).firstOrNull { it !in asked }
                val words = if (id == null) taste.searches(data).firstOrNull { "?$it" !in asked } else null
                if (id == null && words == null) { show(emptyList(), last = true); return@withLock }
                tries++
                asked += id ?: "?$words"
                val found = orNull { if (id != null) TubeBridge.details?.invoke(id)?.related else TubeBridge.search?.invoke(words!!)?.videos } ?: continue
                answers++
                val fresh = taste.best(found).filter { it.id !in seen }.distinctBy { it.id }
                if (fresh.isNotEmpty()) { show(fresh); return@withLock }
            }
            if (answers == 0) _state.value = s.copy(loading = false, failed = true)
            // nothing new this time; the next round asks about the next four
            else show(emptyList(), last = false).also { round.value++ }
        } catch (e: CancellationException) {
            _state.value = _state.value.copy(loading = false)
            throw e
        }
    }

    /** Goes up when [more] found nothing yet and may be asked again. */
    val round = MutableStateFlow(0)

    private val shelves = mutableMapOf<String, Pair<Long, List<TubeVideo>>>()

    /** Music or Gaming. Throws when YouTube doesn't answer. */
    suspend fun shelf(kind: String): List<TubeVideo> {
        shelves[kind]?.let { (t, v) -> if (nowMs() - t in 0..FRESH) return v }
        val videos = TubeBridge.popular?.invoke(kind).orEmpty()
        if (videos.isNotEmpty()) shelves[kind] = nowMs() to videos
        return videos
    }
}
