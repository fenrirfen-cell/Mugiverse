package com.nuvio.app.readmode

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

/**
 * Checks whether plugin sources (CloudStream, Aniyomi) actually work: loads the site's home page, and if that gives
 * nothing, tries a search. Working / Slow / Not working, per source — ONE store for every Cinema screen.
 *
 * - Kept on this phone ([install]): each source's status, when it was last checked, failed checks in a row, and when
 *   the last full check finished. Results older than a day show as not checked.
 * - Manual: [checkAll] with [progress]. Background: [refreshIfStale] (when the Sources sheet opens; at most every
 *   6 hours; only old results), plus [recheckTurnedOff].
 * - Temporary problems aren't failures: a run where most sources fail (3+ sources, 80 %+) looks like your internet
 *   and is thrown away; network errors, timeouts and "too many requests" (429) never count toward turning a source
 *   off. A source is turned off only after TWO checks in a row found it not working while others worked; it comes
 *   back on by itself (with its old settings, pin and place in the pinned order) once it works again.
 * - Sources you turned off yourself are never turned back on automatically ([FenrirSourceFlags] clears the
 *   automatic mark on any change you make).
 */
object FenrirSourceHealth {
    enum class Status { Checking, Working, Slow, Broken }

    /** Kind of failure for one source in one check. */
    enum class Failure { NONE, SOURCE, NETWORK, RATE_LIMIT }

    data class Entry(val status: Status, val at: Long, val strikes: Int)
    data class Progress(val running: Boolean, val done: Int, val total: Int, val background: Boolean)

    private const val STALE_MS = 24 * 60 * 60 * 1000L

    private val _status = MutableStateFlow<Map<String, Status>>(emptyMap())
    /** Keyed by the home source id ("Anichi", "ay:123…"). Fresh results only (a day). */
    val status: StateFlow<Map<String, Status>> = _status.asStateFlow()

    private val _entries = MutableStateFlow<Map<String, Entry>>(emptyMap())
    /** Every saved result with its own time (also old ones), for "checked 3 h ago" per source. */
    val entries: StateFlow<Map<String, Entry>> = _entries.asStateFlow()

    /** When the last full check finished (epoch ms, kept across restarts); null = never. */
    private val _lastChecked = MutableStateFlow<Long?>(null)
    val lastChecked: StateFlow<Long?> = _lastChecked.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _progress = MutableStateFlow(Progress(false, 0, 0, false))
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    /** The last run was thrown away because most sources failed at once (likely no internet). */
    private val _outage = MutableStateFlow(false)
    val lastRunWasOutage: StateFlow<Boolean> = _outage.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var persist: ((String) -> Unit)? = null
    private var lastBackground: Long = 0

    private fun now() = kotlin.time.Clock.System.now().toEpochMilliseconds()

    // ---------------------------------------------------------------- saving
    // One line per source: id \t status \t at \t strikes; "#last" \t epoch; "#bg" \t epoch

    fun install(saved: String?, persist: (String) -> Unit) {
        this.persist = persist
        val map = HashMap<String, Entry>()
        saved.orEmpty().lineSequence().forEach { line ->
            val p = line.split('\t')
            when {
                p.firstOrNull() == "#last" -> _lastChecked.value = p.getOrNull(1)?.toLongOrNull()
                p.firstOrNull() == "#bg" -> lastBackground = p.getOrNull(1)?.toLongOrNull() ?: 0
                p.size >= 4 -> {
                    val st = runCatching { Status.valueOf(p[1]) }.getOrNull() ?: return@forEach
                    if (st != Status.Checking) map[p[0]] = Entry(st, p[2].toLongOrNull() ?: 0, p[3].toIntOrNull() ?: 0)
                }
            }
        }
        _entries.value = map
        publish()
    }

    private fun save() {
        val text = buildString {
            _entries.value.forEach { (k, e) -> append(k).append('\t').append(e.status.name).append('\t').append(e.at).append('\t').append(e.strikes).append('\n') }
            _lastChecked.value?.let { append("#last\t").append(it).append('\n') }
            append("#bg\t").append(lastBackground).append('\n')
        }
        persist?.invoke(text)
    }

    private fun publish(checking: Set<String> = emptySet()) {
        val t = now()
        _status.value = _entries.value.filterValues { t - it.at < STALE_MS }.mapValues { it.value.status } + checking.associateWith { Status.Checking }
    }

    /** What the last check turned off: flag key, name, and its settings before (for Undo). */
    data class TurnedOff(val key: String, val name: String, val before: FenrirSourceFlags.Flags)

    private val _turnedOff = MutableStateFlow<List<TurnedOff>>(emptyList())
    val turnedOff: StateFlow<List<TurnedOff>> = _turnedOff.asStateFlow()

    /** Names of sources the last check turned back on because they work again. */
    private val _turnedBackOn = MutableStateFlow<List<String>>(emptyList())
    val turnedBackOn: StateFlow<List<String>> = _turnedBackOn.asStateFlow()

    fun undo() {
        _turnedOff.value.forEach { FenrirSourceFlags.set(it.key, it.before) }
        _turnedOff.value = emptyList()
    }

    fun dismiss() {
        _turnedOff.value = emptyList()
        _turnedBackOn.value = emptyList()
    }

    // ---------------------------------------------------------------- rules (pure, unit-tested)

    /** A run where most sources failed looks like your internet, not the sources. */
    internal fun looksLikeOutage(failures: List<Failure>): Boolean =
        failures.size >= 3 && failures.count { it != Failure.NONE } * 10 >= failures.size * 8

    /** Kind of failure from what went wrong (null = it answered with something). */
    internal fun failureOf(error: Throwable?, timedOut: Boolean, gotNothing: Boolean): Failure {
        if (timedOut) return Failure.NETWORK
        val name = error?.let { it::class.simpleName.orEmpty() }.orEmpty().lowercase()
        val msg = error?.message.orEmpty().lowercase()
        return when {
            error == null && !gotNothing -> Failure.NONE
            "429" in msg || "too many requests" in msg -> Failure.RATE_LIMIT
            "unknownhost" in name || "connect" in name || "timeout" in name || "socket" in name || "unresolved" in msg ||
                "unable to resolve host" in msg || "timed out" in msg || "network" in msg -> Failure.NETWORK
            else -> Failure.SOURCE
        }
    }

    /** Strikes after a check: only real source failures count; two in a row turn a source off. */
    internal fun strikesAfter(previous: Int, failure: Failure): Int = when (failure) {
        Failure.NONE -> 0
        Failure.SOURCE -> previous + 1
        else -> previous
    }

    // ---------------------------------------------------------------- checks

    private var lastRecheck: kotlin.time.TimeMark? = null

    /**
     * Quietly rechecks only the sources the checker turned off (at most every 6 hours, never at app
     * start: called when the Sources sheet opens). Ones that work again are turned back on.
     */
    fun recheckTurnedOff() {
        if (_running.value || FenrirSourceFlags.autoOff.value.isEmpty()) return
        if (lastRecheck?.let { it.elapsedNow() < kotlin.time.Duration.parse("6h") } == true) return
        lastRecheck = TimeSource.Monotonic.markNow()
        val off = FenrirSourceFlags.autoOff.value.keys
        val targets = FenrirPlugins.all.flatMap { host -> host.homeSources().map { host to it } }
            .filter { (host, source) -> FenrirSourceFlags.key(host.id, source.name) in off }
        launchRun(targets, background = true, full = false)
    }

    /** Background refresh when the Sources sheet opens: only if the results are older than a day; at most every 6 h. */
    fun refreshIfStale() {
        if (_running.value) return
        val t = now()
        if (t - lastBackground < 6 * 60 * 60 * 1000L) return
        if ((_lastChecked.value ?: 0) > t - STALE_MS) return
        lastBackground = t
        save()
        launchRun(FenrirPlugins.all.flatMap { host -> host.homeSources().map { host to it } }, background = true, full = true)
    }

    fun checkAll() {
        if (_running.value) return
        launchRun(FenrirPlugins.all.flatMap { host -> host.homeSources().map { host to it } }, background = false, full = true)
    }

    private fun launchRun(targets: List<Pair<FenrirPluginHost, FenrirHomeSource>>, background: Boolean, full: Boolean) {
        if (_running.value || targets.isEmpty()) return
        _running.value = true
        scope.launch {
            try {
                run(targets, background, full)
            } finally {
                _running.value = false
                _progress.value = _progress.value.copy(running = false)
                publish()
            }
        }
    }

    private suspend fun run(targets: List<Pair<FenrirPluginHost, FenrirHomeSource>>, background: Boolean, full: Boolean) {
        val ids = targets.map { it.second.id }.toSet()
        publish(ids)
        _progress.value = Progress(true, 0, targets.size, background)
        val permits = Semaphore(if (background) 2 else 4)
        val outcomes = kotlinx.coroutines.coroutineScope {
            targets.map { (host, source) ->
                async {
                    permits.withPermit {
                        val r = check(host, source)
                        _progress.update { it.copy(done = it.done + 1) }
                        Triple(host, source, r)
                    }
                }
            }.awaitAll()
        }
        if (looksLikeOutage(outcomes.map { it.third.second })) {
            // most failed at once: likely your internet — keep the previous results, turn nothing off or on
            _outage.value = true
            return
        }
        _outage.value = false
        val t = now()
        val prev = _entries.value
        val next = prev.toMutableMap()
        outcomes.forEach { (_, source, r) ->
            val (st, failure) = r
            val strikes = strikesAfter(prev[source.id]?.strikes ?: 0, failure)
            // network problems and rate limits: keep the last real result, only its strikes stay as they were
            next[source.id] = when (failure) {
                Failure.NETWORK, Failure.RATE_LIMIT -> prev[source.id]?.copy(strikes = strikes) ?: return@forEach
                else -> Entry(st, t, strikes)
            }
        }
        _entries.value = next
        // turned off only after two real failures in a row; back on as soon as it works (never your own choices)
        val off = outcomes.filter { (_, source, r) -> r.second == Failure.SOURCE && (next[source.id]?.strikes ?: 0) >= 2 }
            .mapNotNull { (host, source, _) ->
                val key = FenrirSourceFlags.key(host.id, source.name)
                if (key in FenrirSourceFlags.autoOff.value) return@mapNotNull null
                val before = FenrirSourceFlags.get(key)
                // only sources that are on: one you turned off yourself stays as you left it
                if (!before.home && !before.search && !before.streams) return@mapNotNull null
                FenrirSourceFlags.autoTurnOff(key)
                TurnedOff(key, source.name, before)
            }
        val back = outcomes.filter { it.third.second == Failure.NONE }.mapNotNull { (host, source, _) ->
            if (FenrirSourceFlags.autoTurnBackOn(FenrirSourceFlags.key(host.id, source.name))) source.name else null
        }
        if (!background || off.isNotEmpty()) _turnedOff.value = off
        if (back.isNotEmpty() || !background) _turnedBackOn.value = back
        if (full) _lastChecked.value = t
        save()
    }

    private suspend fun check(host: FenrirPluginHost, source: FenrirHomeSource): Pair<Status, Failure> {
        val started = TimeSource.Monotonic.markNow()
        var error: Throwable? = null
        val works = withTimeoutOrNull(20_000) {
            val rows = runCatching { host.homeRows(source.id) }.onFailure { error = it }.getOrNull().orEmpty()
            if (rows.any { it.items.isNotEmpty() }) {
                true
            } else {
                runCatching { host.searchSource(source.id, "the") }.onFailure { error = it }.getOrNull().orEmpty().isNotEmpty()
            }
        }
        val failure = failureOf(error, timedOut = works == null, gotNothing = works != true)
        val seconds = started.elapsedNow().inWholeMilliseconds / 1000.0
        val result = when {
            works != true -> Status.Broken
            seconds > 8 -> Status.Slow
            else -> Status.Working
        }
        return result to failure
    }
}
