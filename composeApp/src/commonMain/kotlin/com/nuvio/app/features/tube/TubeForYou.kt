package com.nuvio.app.features.tube

import com.nuvio.app.voyage.nowMs
import com.nuvio.app.voyage.VoyageBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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

    /** Goes on when you leave Home, so coming back finds it ready. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private const val KEY = "mugi_tube_home"
    private val json = Json { ignoreUnknownKeys = true }

    /** Home as it was, so it's there at once the next time. */
    @Serializable
    data class Kept(val videos: List<TubeVideo> = emptyList(), val yours: Boolean = false, val music: Boolean = false)

    /** Newer picks that came while you were scrolling. They wait until you're back at the top, or at the end of the list. */
    private val later = MutableStateFlow<Pair<State, String?>?>(null)
    private var atTop = true

    fun top(on: Boolean) {
        atTop = on
        if (on) later.getAndUpdate { null }?.let { (s, more) -> rest = more; _state.value = s }
    }

    private fun place(s: State, more: String?) {
        if (atTop || _state.value.videos.isEmpty()) { later.value = null; rest = more; _state.value = s }
        else { later.value = s.copy(loading = false) to more; _state.value = _state.value.copy(loading = false, failed = false) }
    }

    private fun restore(signedIn: Boolean) {
        val kept = runCatching { VoyageBridge.load(KEY)?.let { json.decodeFromString(Kept.serializer(), it) } }.getOrNull() ?: return
        // the picks of an account are only for while it's signed in
        if (kept.videos.isNotEmpty() && (signedIn || !kept.yours)) { rest = null; _state.value = State(kept.videos, yours = kept.yours, music = kept.music) }
    }

    private fun keep(s: State) { runCatching { VoyageBridge.save(KEY, json.encodeToString(Kept.serializer(), Kept(s.videos.take(60), s.yours, s.music))) } }

    /** YouTube answered just now. */
    fun justNow(): Boolean = at > 0 && nowMs() - at in 0..30_000L

    suspend fun start(force: Boolean = false) = scope.launch { load(force) }.join()

    private suspend fun load(force: Boolean) = turn.withLock {
        val data = TubeStore.state.value
        val seeds = seeds(data).take(6)
        val signedIn = TubeBridge.signedIn.value
        // the first videos you watch say a lot; after that it may stay the same for a while
        val news = (from.size < 2 && seeds != from) || signedIn != signed
        if (!force && !news && _state.value.videos.isNotEmpty() && nowMs() - at in 0..FRESH) return@withLock
        // signed out: the picks of that account don't stay on the screen
        if (signedIn != signed && _state.value.yours) { later.value = null; _state.value = State(); keep(State()) }
        if (_state.value.videos.isEmpty()) restore(signedIn)
        val had = _state.value.videos.isNotEmpty()
        _state.value = _state.value.copy(loading = true, failed = false)
        val taste = TubeTaste.of(data)
        val watched = data.watched.take(4).map { it.video }
        val known = data.watched.map { it.video.id }.toSet()
        val seen = data.watched.filterNot { it.unfinished }.map { it.video.id }.toSet() + setOfNotNull(data.carryOn?.video?.id)
        fun because(lists: List<List<TubeVideo>>, without: Set<String>) =
            rows(watched, watched.map { v -> seeds.indexOf(v.id).let { i -> if (i < 0) emptyList() else lists[i].filter(taste::fits) } }, known + without)
        fun done(s: State) {
            asked.clear()
            asked += seeds
            from = seeds
            signed = signedIn
            at = nowMs()
            keep(s)
        }
        /** YouTube's picks as soon as they're here; the rows about what you watched follow by themselves. */
        suspend fun yours(page: TubeMinePage, near: Deferred<List<List<TubeVideo>>>) {
            val s = State(TubeRules.mix(listOf(page.rows.map { it.video }), seen), yours = true, music = taste.music)
            place(s, page.more)
            done(s)
            val rows = because(near.await(), s.videos.map { it.id }.toSet())
            if (rows.isEmpty()) return
            later.update { it?.copy(first = it.first.copy(because = rows)) }
            if (later.value == null) _state.update { if (it.yours) it.copy(because = rows) else it }
        }
        coroutineScope {
            val asking = if (signedIn) async { orNull { TubeBridge.mine?.invoke(TubeMine.HOME, null) }?.takeIf { it.signedIn && it.rows.isNotEmpty() } } else null
            val near = async { seeds.map { id -> async { near(id) } }.awaitAll() }
            // with something on the screen there's time; an empty page gets the phone's own picks after a moment
            val first = asking?.let { a -> withTimeoutOrNull(if (had) 25_000L else 4_000L) { a.await() } }
            if (first != null) { yours(first, near); return@coroutineScope }
            if (!(had && _state.value.yours)) {
                val lists = near.await()
                val rows = because(lists, emptySet())
                val mine = TubeFeed.state.value.videos(data.channels, null).take(20)
                val popular = if (seeds.size >= 2) emptyList() else listOf("music", "gaming").map { k -> async { orNull { TubeBridge.popular?.invoke(k)?.take(20) }.orEmpty() } }.awaitAll()
                val videos = TubeRules.mix(listOf(mine) + lists.map(taste::best) + popular, seen + rows.flatMap { b -> b.videos.map { it.id } })
                if (videos.isNotEmpty() || rows.isNotEmpty()) {
                    val s = State(videos, rows, music = taste.music)
                    place(s, null)
                    done(s)
                } else if (asking?.isActive != true) _state.value = _state.value.copy(loading = false, failed = true)
            }
            val late = asking?.await()
            if (late != null) yours(late, near)
            // your account's list didn't come: what was there stays, and the next time you open Home it asks again
            else if (signedIn) { at = 0L; signed = true; _state.value = _state.value.copy(loading = false, failed = _state.value.videos.isEmpty() && _state.value.because.isEmpty()) }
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
        // newer picks were waiting: they go on from here
        later.getAndUpdate { null }?.let { (new, token) ->
            val old = _state.value
            val shown = old.videos.map { it.id }.toSet()
            rest = token
            _state.value = old.copy(videos = old.videos + new.videos.filter { it.id !in shown }, because = old.because.ifEmpty { new.because }, yours = new.yours, end = false)
            return@withLock
        }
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
    suspend fun shelf(kind: String, force: Boolean = false): List<TubeVideo> {
        if (!force) shelves[kind]?.let { (t, v) -> if (nowMs() - t in 0..FRESH) return v }
        val videos = TubeBridge.popular?.invoke(kind).orEmpty()
        if (videos.isNotEmpty()) shelves[kind] = nowMs() to videos
        return videos
    }
}
