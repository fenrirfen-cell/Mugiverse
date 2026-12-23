package com.nuvio.app.mugi.timer

import com.nuvio.app.voyage.nowMs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class TimerKind { NONE, TIMER, WATCH }

/** One timer or one stopwatch at a time, in clock time so it keeps counting while the app is closed. */
@Serializable
data class TimerState(
    val kind: TimerKind = TimerKind.NONE,
    val paused: Boolean = false,
    /** Timer: how long it was set for, when it ends, and what was left when it was paused. */
    val total: Long = 0,
    val endsAt: Long = 0,
    val left: Long = 0,
    /** Stopwatch: when it (would have) started, and what it had counted when it was paused. */
    val from: Long = 0,
    val counted: Long = 0,
    /** Stopwatch laps, as the time on the clock at each one. */
    val laps: List<Long> = emptyList(),
    /** "Time is up" is on screen; [total] is the timer that ended. */
    val done: Boolean = false,
) {
    val on: Boolean get() = kind != TimerKind.NONE
    val running: Boolean get() = on && !paused

    fun leftAt(now: Long): Long = if (paused) left else (endsAt - now).coerceAtLeast(0)
    fun countedAt(now: Long): Long = if (paused) counted else (now - from).coerceAtLeast(0)
    /** What the floating button shows. */
    fun shownAt(now: Long): String = if (kind == TimerKind.WATCH) TimerText.count(countedAt(now)) else TimerText.left(leftAt(now))

    fun pause(now: Long): TimerState = if (!running) this else copy(paused = true, left = leftAt(now), counted = countedAt(now))
    fun resume(now: Long): TimerState = if (!on || !paused) this else copy(paused = false, endsAt = now + left, from = now - counted)
    fun add(ms: Long, now: Long): TimerState = if (kind != TimerKind.TIMER) this else {
        val more = (leftAt(now) + ms).coerceAtMost(TimerText.MOST)
        val grown = more - leftAt(now)
        copy(total = total + grown, endsAt = if (paused) endsAt else now + more, left = if (paused) more else left)
    }
    fun lap(now: Long): TimerState = if (kind != TimerKind.WATCH || paused || laps.size >= 99) this else copy(laps = laps + countedAt(now))

    /** Lap lengths, first lap first. */
    fun lapTimes(): List<Long> = laps.mapIndexed { i, t -> t - (laps.getOrNull(i - 1) ?: 0L) }

    companion object {
        fun timer(ms: Long, now: Long) = ms.coerceIn(1_000, TimerText.MOST).let { TimerState(TimerKind.TIMER, total = it, endsAt = now + it) }
        fun watch(now: Long) = TimerState(TimerKind.WATCH, from = now)
    }
}

object TimerText {
    /** 23:59:59 */
    const val MOST = 86_399_000L

    private fun two(n: Long) = n.toString().padStart(2, '0')

    fun clock(seconds: Long): String {
        val h = seconds / 3600; val m = seconds / 60 % 60; val s = seconds % 60
        return if (h > 0) "$h:${two(m)}:${two(s)}" else "$m:${two(s)}"
    }

    /** Counting down: "0:01" stays until the last moment. */
    fun left(ms: Long): String = clock((ms + 999) / 1000)
    fun count(ms: Long): String = clock(ms / 1000)
    fun hundredths(ms: Long): String = "." + two(ms / 10 % 100)

    /** "30 minutes", "1 hour", "1 hour 5 minutes", "45 seconds". */
    fun words(ms: Long): String {
        val s = (ms + 500) / 1000
        fun part(n: Long, word: String) = if (n == 0L) null else "$n $word" + if (n == 1L) "" else "s"
        return listOfNotNull(part(s / 3600, "hour"), part(s / 60 % 60, "minute"), if (s < 600) part(s % 60, "second") else null).joinToString(" ").ifEmpty { "0 seconds" }
    }
}

/** Where the floating button was left: which side, and how far down (0..1). */
@Serializable
data class TimerSpot(val right: Boolean = true, val down: Float = 0f)

@Serializable
data class TimerChoices(
    /** How visible the button is while you read or watch with the menu hidden (owner picked the middle one, Dec 22). */
    val seeThrough: Float = 0.45f,
    val pauseShow: Boolean = false,
    val reading: TimerSpot? = null,
    val watching: TimerSpot? = null,
)

/** Filled in by the Android app: storage for the whole phone, the alarm and the notification. */
object MugiTimerBridge {
    var load: ((key: String) -> String?)? = null
    var save: ((key: String, value: String) -> Unit)? = null
    /** The timer changed: set or cancel the alarm and the notification. */
    var changed: ((TimerState) -> Unit)? = null
    /** "9:52 PM", the way the phone writes it. */
    var clock: ((Long) -> String)? = null
    /** The hour here, 0..24 with a fraction. */
    var hour: (() -> Float)? = null

    val available: Boolean get() = changed != null
}

object MugiTimer {
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(TimerState())
    val state: StateFlow<TimerState> = _state.asStateFlow()
    private val _choices = MutableStateFlow(TimerChoices())
    val choices: StateFlow<TimerChoices> = _choices.asStateFlow()

    /** Goes up by one each time a timer runs out (the player listens, for "Also pause my show"). */
    private val _ended = MutableStateFlow(0)
    val ended: StateFlow<Int> = _ended.asStateFlow()

    /** The full timer page over the main app, opened from "Where to?". */
    val page = MutableStateFlow(false)

    /** Screens now showing that can say "Time is up" themselves. */
    var hosts = 0

    fun restore() {
        runCatching { MugiTimerBridge.load?.invoke("choices")?.let { _choices.value = json.decodeFromString(TimerChoices.serializer(), it) } }
        val s = runCatching { MugiTimerBridge.load?.invoke("state")?.let { json.decodeFromString(TimerState.serializer(), it) } }.getOrNull() ?: return
        // one that ran out while the phone was off is simply over
        val over = s.kind == TimerKind.TIMER && !s.paused && s.endsAt < nowMs() - 60_000
        change(if (over || s.done) TimerState() else s)
    }

    private fun change(s: TimerState) {
        if (s == _state.value) return
        _state.value = s
        runCatching { MugiTimerBridge.save?.invoke("state", json.encodeToString(TimerState.serializer(), s)) }
        MugiTimerBridge.changed?.invoke(s)
    }

    fun start(ms: Long) = change(TimerState.timer(ms, nowMs()))
    fun startWatch() = change(TimerState.watch(nowMs()))
    fun pause() = change(_state.value.pause(nowMs()))
    fun resume() = change(_state.value.resume(nowMs()))
    fun lap() = change(_state.value.lap(nowMs()))
    fun stop() = change(TimerState())

    /** More time, also after it has ended. */
    fun add(ms: Long) = change(if (_state.value.done) TimerState.timer(ms, nowMs()) else _state.value.add(ms, nowMs()))

    /** Time is up. Safe to call twice: the alarm and an open screen may both notice. */
    fun finish(): Boolean {
        val s = _state.value
        if (s.kind != TimerKind.TIMER || s.paused || s.endsAt > nowMs() + 500) return false
        change(TimerState(total = s.total, done = true))
        _ended.value++
        return true
    }

    fun choose(block: (TimerChoices) -> TimerChoices) {
        _choices.value = block(_choices.value)
        runCatching { MugiTimerBridge.save?.invoke("choices", json.encodeToString(TimerChoices.serializer(), _choices.value)) }
    }
}
