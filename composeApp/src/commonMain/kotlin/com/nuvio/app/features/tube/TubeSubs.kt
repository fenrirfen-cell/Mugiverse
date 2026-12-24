package com.nuvio.app.features.tube

import com.nuvio.app.voyage.VoyageBridge
import com.nuvio.app.voyage.nowMs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The channels you follow on YouTube and their new videos, while you're signed in (owner's wish, Dec 24). Only reads:
 * following or leaving a channel in MugiTube doesn't change your YouTube. The channels you follow in MugiTube itself stay
 * in [TubeStore]; the Following tab shows both.
 */
object TubeSubs {
    data class State(
        val channels: List<TubeChannel> = emptyList(),
        /** Every channel is in the list, so a video of any other one is only a suggestion. */
        val whole: Boolean = false,
        val videos: List<TubeVideo> = emptyList(),
        val more: String? = null,
        val loading: Boolean = false,
        /** The videos, or everything, didn't load; [why] in a few words. */
        val failed: Boolean = false,
        val why: String = "",
        val asked: Boolean = false,
    ) {
        fun follows(url: String): Boolean = url.isNotEmpty() && TubeRules.channelKey(url).let { k -> channels.any { it.key == k } }
    }

    /** As it was, so it's there at once the next time. */
    @Serializable
    data class Kept(val channels: List<TubeChannel> = emptyList(), val whole: Boolean = false, val videos: List<TubeVideo> = emptyList())

    private const val KEY = "mugi_tube_subs"
    private const val FRESH = 10 * 60_000L
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val turn = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loaded = false
    private var at = 0L
    /** Goes up when you sign out: an answer for the account before that is thrown away. */
    private var round = 0

    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        runCatching { VoyageBridge.load(KEY)?.let { json.decodeFromString(Kept.serializer(), it) } }.getOrNull()
            ?.let { k -> _state.value = State(k.channels, k.whole, k.videos) }
    }

    /** Goes on when you leave the page, so coming back finds it ready. */
    suspend fun refresh(force: Boolean = false) = scope.launch { load(force) }.join()

    private suspend fun load(force: Boolean) = turn.withLock {
        val ask = TubeBridge.mine ?: return@withLock
        ensureLoaded()
        val s = _state.value
        if (!force && s.asked && !s.failed && nowMs() - at in 0..FRESH) return@withLock
        val mine = round
        var problem = ""
        fun change(block: (State) -> State) { if (mine == round) _state.update(block) }
        change { it.copy(loading = true, failed = false) }
        // next to each other; each shows as soon as it's here, and one can fail without the other
        val news = coroutineScope {
            launch {
                try {
                    val (channels, whole) = channels(ask)
                    if (channels.isNotEmpty() || whole) change { it.copy(channels = channels, whole = whole) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    problem = e.message.orEmpty().take(60)
                }
            }
            try {
                val p = ask(TubeMine.SUBS, null).also { if (!it.signedIn) throw IllegalStateException("Signed out") }
                change { it.copy(videos = p.rows.map { r -> r.video }.distinctBy { v -> v.id }, more = p.more) }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = e.message.orEmpty().take(60)
                false
            }
        }
        if (mine != round) return@withLock
        change { it.copy(loading = false, failed = !news, why = problem, asked = true) }
        at = nowMs()
        val now = _state.value
        if (now.channels.isNotEmpty() || now.videos.isNotEmpty() || news) keep(Kept(now.channels, now.whole, now.videos.take(60)))
    }

    /** All of them, page by page. False when it stopped before the end. */
    private suspend fun channels(ask: suspend (String, String?) -> TubeMinePage): Pair<List<TubeChannel>, Boolean> {
        val out = LinkedHashMap<String, TubeChannel>()
        var more: String? = null
        repeat(30) {
            val p = try {
                ask(TubeMine.CHANNELS, more)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (out.isEmpty()) throw e
                return out.values.toList() to false
            }
            if (!p.signedIn) throw IllegalStateException("Signed out")
            val before = out.size
            p.channels.forEach { c -> if (c.key !in out) out[c.key] = c }
            more = p.more?.takeIf { out.size > before } ?: return out.values.toList() to (out.isNotEmpty() && p.more == null)
        }
        return out.values.toList() to false
    }

    /** Older videos. */
    suspend fun more() = turn.withLock {
        val ask = TubeBridge.mine ?: return@withLock
        val s = _state.value
        val from = s.more ?: return@withLock
        val mine = round
        val p = orNull { ask(TubeMine.SUBS, from) }
        if (mine != round) return@withLock
        _state.update {
            if (p == null) return@update it.copy(failed = true, why = "")
            val all = (it.videos + p.rows.map { r -> r.video }).distinctBy { v -> v.id }
            it.copy(videos = all, more = p.more?.takeIf { _ -> all.size > s.videos.size && all.size < 600 }, failed = false)
        }
    }

    private fun keep(k: Kept) { runCatching { VoyageBridge.save(KEY, json.encodeToString(Kept.serializer(), k)) } }

    /** Signed out: what that account follows doesn't stay on the phone. */
    fun forget() {
        ensureLoaded()
        round++
        at = 0L
        if (_state.value == State()) return
        _state.value = State()
        keep(Kept())
    }

    /**
     * The channels you follow here, then the ones from YouTube. When their list didn't come, the makers of the new videos
     * stand in for it.
     */
    fun all(here: List<TubeChannel>, s: State): List<TubeChannel> {
        val theirs = s.channels.ifEmpty { s.videos.filter { it.channelUrl.isNotEmpty() && it.channel.isNotEmpty() }.map { TubeChannel(it.channelUrl, it.channel, it.face) } }
        return (here + theirs).distinctBy { it.key }
    }

    /** New videos of all of them, newest first. */
    fun videos(here: List<TubeVideo>, s: State, channels: List<TubeChannel>): List<TubeVideo> {
        val known = channels.map { it.key }.toSet()
        val theirs = if (!s.whole) s.videos else s.videos.filter { it.channelUrl.isEmpty() || TubeRules.channelKey(it.channelUrl) in known }
        // YouTube's own list comes in order; a date it didn't give is taken from the video before it
        var last = Long.MAX_VALUE
        val dated = theirs.map { v -> (if (v.at > 0) v.at else last).also { last = it } to v }
        return (here.map { it.at to it } + dated).distinctBy { it.second.id }.sortedByDescending { it.first }.map { it.second }
    }
}
