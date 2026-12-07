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
 * Checks whether plugin sources (CloudStream, Aniyomi) actually work: loads the site's home page,
 * and if that gives nothing, tries a search. Working / Slow / Not working, per source.
 */
object FenrirSourceHealth {
    enum class Status { Checking, Working, Slow, Broken }

    private val _status = MutableStateFlow<Map<String, Status>>(emptyMap())
    /** Keyed by the home source id ("Anichi", "ay:123…"). */
    val status: StateFlow<Map<String, Status>> = _status.asStateFlow()

    /** When the last full check finished (epoch ms, this session); null = not checked yet. */
    private val _lastChecked = MutableStateFlow<Long?>(null)
    val lastChecked: StateFlow<Long?> = _lastChecked.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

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

    private var lastRecheck: kotlin.time.TimeMark? = null

    /**
     * Quietly rechecks only the sources the checker turned off (at most every 6 hours, never at app
     * start: called when the Sources sheet opens). Ones that work again are turned back on.
     */
    fun recheckTurnedOff() {
        if (_running.value || FenrirSourceFlags.autoOff.value.isEmpty()) return
        if (lastRecheck?.let { it.elapsedNow() < kotlin.time.Duration.parse("6h") } == true) return
        lastRecheck = TimeSource.Monotonic.markNow()
        _running.value = true
        scope.launch {
            try {
                val off = FenrirSourceFlags.autoOff.value.keys
                val targets = FenrirPlugins.all.flatMap { host -> host.homeSources().map { host to it } }
                    .filter { (host, source) -> FenrirSourceFlags.key(host.id, source.name) in off }
                _status.update { old -> old + targets.associate { it.second.id to Status.Checking } }
                val permits = Semaphore(4)
                targets.map { (host, source) -> async { permits.withPermit { check(host, source) } } }.awaitAll()
                _turnedBackOn.value = targets.filter {
                    val st = _status.value[it.second.id]
                    st == Status.Working || st == Status.Slow
                }.mapNotNull { (host, source) ->
                    if (FenrirSourceFlags.autoTurnBackOn(FenrirSourceFlags.key(host.id, source.name))) source.name else null
                }
            } finally {
                _running.value = false
            }
        }
    }

    fun checkAll() {
        if (_running.value) return
        _running.value = true
        scope.launch {
            try {
                val targets = FenrirPlugins.all.flatMap { host -> host.homeSources().map { host to it } }
                _status.update { old -> old + targets.associate { it.second.id to Status.Checking } }
                val permits = Semaphore(4)
                targets.map { (host, source) ->
                    async { permits.withPermit { check(host, source) } }
                }.awaitAll()
                // Not working: turned off everywhere (Home, Search, streams) until a later check finds it
                // working again, then it's turned back on with its old settings. Undo restores it now.
                val off = targets.filter { _status.value[it.second.id] == Status.Broken }.mapNotNull { (host, source) ->
                    val key = FenrirSourceFlags.key(host.id, source.name)
                    if (key in FenrirSourceFlags.autoOff.value) return@mapNotNull null // already off
                    val before = FenrirSourceFlags.get(key)
                    FenrirSourceFlags.autoTurnOff(key)
                    TurnedOff(key, source.name, before)
                }
                val back = targets.filter {
                    val st = _status.value[it.second.id]
                    st == Status.Working || st == Status.Slow
                }.mapNotNull { (host, source) ->
                    val key = FenrirSourceFlags.key(host.id, source.name)
                    if (FenrirSourceFlags.autoTurnBackOn(key)) source.name else null
                }
                _turnedOff.value = off
                _turnedBackOn.value = back
                _lastChecked.value = kotlin.time.Clock.System.now().toEpochMilliseconds()
            } finally {
                _running.value = false
            }
        }
    }

    private suspend fun check(host: FenrirPluginHost, source: FenrirHomeSource) {
        val started = TimeSource.Monotonic.markNow()
        val works = withTimeoutOrNull(20_000) {
            val rows = runCatching { host.homeRows(source.id) }.getOrNull().orEmpty()
            if (rows.any { it.items.isNotEmpty() }) {
                true
            } else {
                runCatching { host.searchSource(source.id, "the") }.getOrNull().orEmpty().isNotEmpty()
            }
        } ?: false
        val seconds = started.elapsedNow().inWholeMilliseconds / 1000.0
        val result = when {
            !works -> Status.Broken
            seconds > 8 -> Status.Slow
            else -> Status.Working
        }
        _status.update { it + (source.id to result) }
    }
}
