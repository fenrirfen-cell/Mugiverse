package com.nuvio.app.readmode

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where each plugin source is used (Settings → Sources → a plugin → "Where to use it"):
 * - home: listed in the FENRIR WATCH ▾ menu so its rows can be shown on Home
 * - pinned: at the top of that menu, in the order the user set
 * - search: its results show in Search
 * - streams: used when finding links to play a title
 * Keyed by "<host id>:<source name>" (e.g. "cloudstream:Anichi", "aniyomi:Some site").
 */
object FenrirSourceFlags {
    data class Flags(
        val home: Boolean,
        val pinned: Boolean = false,
        val search: Boolean = true,
        val streams: Boolean = true,
    )

    private val _flags = MutableStateFlow<Map<String, Flags>>(emptyMap())
    val flags: StateFlow<Map<String, Flags>> = _flags.asStateFlow()

    /** Pinned keys in the user's order. */
    private val _pinOrder = MutableStateFlow<List<String>>(emptyList())
    val pinOrder: StateFlow<List<String>> = _pinOrder.asStateFlow()

    private var persist: ((String) -> Unit)? = null

    /**
     * Sources the checker turned off, with the settings they had before. A later check that finds
     * one working turns it back on with those settings. Any change you make yourself clears the mark.
     */
    private val _autoOff = MutableStateFlow<Map<String, Flags>>(emptyMap())
    val autoOff: StateFlow<Map<String, Flags>> = _autoOff.asStateFlow()

    /** Where an automatically turned-off source sat in your pinned order, to put it back in the same place. */
    private val autoPinIndex = HashMap<String, Int>()

    /** Checker: turn [key] off everywhere, remembering how it was. */
    fun autoTurnOff(key: String) {
        if (key in _autoOff.value) return
        val before = get(key)
        _pinOrder.value.indexOf(key).takeIf { it >= 0 }?.let { autoPinIndex[key] = it }
        _autoOff.value = _autoOff.value + (key to before)
        set(key, Flags(home = false, pinned = false, search = false, streams = false), keepAuto = true)
    }

    /** Checker: a source it turned off works again; restore it. Returns false if it wasn't auto-off. */
    fun autoTurnBackOn(key: String): Boolean {
        val before = _autoOff.value[key] ?: return false
        _autoOff.value = _autoOff.value - key
        set(key, before, keepAuto = true)
        // back in its old place among your pins (not at the end)
        autoPinIndex.remove(key)?.let { idx ->
            val order = _pinOrder.value - key
            if (before.pinned) {
                _pinOrder.value = order.toMutableList().apply { add(idx.coerceIn(0, size), key) }
                save()
            }
        }
        return true
    }

    /**
     * Sources that need a login / verification: held back from automatic searches and stream lookups until the time
     * given (they are NOT turned off; their settings, pins and order are untouched). Released as soon as one works,
     * or when you change the source yourself.
     */
    private val _loginHold = MutableStateFlow<Map<String, Long>>(emptyMap())
    val loginHold: StateFlow<Map<String, Long>> = _loginHold.asStateFlow()

    fun holdForLogin(key: String, until: Long) {
        _loginHold.value = _loginHold.value + (key to until)
        save()
    }

    /** Returns true if it was held. */
    fun releaseLogin(key: String): Boolean {
        if (key !in _loginHold.value) return false
        _loginHold.value = _loginHold.value - key
        save()
        return true
    }

    fun isHeldForLogin(key: String, now: Long = kotlin.time.Clock.System.now().toEpochMilliseconds()): Boolean =
        (_loginHold.value[key] ?: 0L) > now

    fun key(hostId: String, sourceName: String) = "$hostId:$sourceName"

    /** CloudStream sources were all in the menu before, so they stay on Home unless turned off. */
    /** New sources (CloudStream and Aniyomi) show on Home right away; hide them from the menu. */
    private fun defaults(key: String) = Flags(home = true)

    fun get(key: String): Flags = _flags.value[key] ?: defaults(key)
    fun get(hostId: String, sourceName: String): Flags = get(key(hostId, sourceName))

    fun set(key: String, flags: Flags, keepAuto: Boolean = false) {
        // a change made by you (not the checker) ends automatic handling for this source
        if (!keepAuto && key in _autoOff.value) { _autoOff.value = _autoOff.value - key; autoPinIndex.remove(key) }
        if (!keepAuto && key in _loginHold.value) _loginHold.value = _loginHold.value - key
        _flags.value = _flags.value + (key to flags)
        val order = _pinOrder.value
        _pinOrder.value = when {
            flags.pinned && key !in order -> order + key
            !flags.pinned && key in order -> order - key
            else -> order
        }
        save()
    }

    fun setPinOrder(keys: List<String>) {
        _pinOrder.value = keys
        save()
    }

    fun setHome(key: String, home: Boolean) {
        val f = get(key)
        // Turning back on a source that was fully turned off (e.g. by Check sources) restores it everywhere.
        val revive = home && !f.search && !f.streams
        set(
            key,
            f.copy(
                home = home,
                pinned = if (home) f.pinned else false,
                search = if (revive) true else f.search,
                streams = if (revive) true else f.streams,
            ),
        )
    }

    fun usedInSearch(hostId: String, sourceName: String) = get(hostId, sourceName).search && !isHeldForLogin(key(hostId, sourceName))
    fun usedForStreams(hostId: String, sourceName: String) = get(hostId, sourceName).streams && !isHeldForLogin(key(hostId, sourceName))

    // ---------------------------------------------------------------- saving
    // One line per source: key \t home \t pinned \t search \t streams; then "#order" \t keys...

    fun install(saved: String?, persist: (String) -> Unit) {
        this.persist = persist
        if (saved.isNullOrBlank()) return
        val map = LinkedHashMap<String, Flags>()
        var order = emptyList<String>()
        val auto = LinkedHashMap<String, Flags>()
        val login = LinkedHashMap<String, Long>()
        saved.lineSequence().forEach { line ->
            val parts = line.split('\t')
            if (parts.firstOrNull() == "#login" && parts.size >= 3) {
                parts[2].toLongOrNull()?.let { login[parts[1]] = it }
            } else if (parts.firstOrNull() == "#order") {
                order = parts.drop(1).filter { it.isNotBlank() }
            } else if (parts.firstOrNull() == "#autopin" && parts.size >= 3) {
                parts[2].toIntOrNull()?.let { autoPinIndex[parts[1]] = it }
            } else if (parts.firstOrNull() == "#auto" && parts.size >= 6) {
                auto[parts[1]] = Flags(parts[2] == "1", parts[3] == "1", parts[4] == "1", parts[5] == "1")
            } else if (parts.size >= 5) {
                map[parts[0]] = Flags(parts[1] == "1", parts[2] == "1", parts[3] == "1", parts[4] == "1")
            }
        }
        _flags.value = map
        _pinOrder.value = order
        _autoOff.value = auto
        _loginHold.value = login
    }

    private fun save() {
        val text = buildString {
            _flags.value.forEach { (k, f) ->
                append(k).append('\t')
                    .append(if (f.home) "1" else "0").append('\t')
                    .append(if (f.pinned) "1" else "0").append('\t')
                    .append(if (f.search) "1" else "0").append('\t')
                    .append(if (f.streams) "1" else "0").append('\n')
            }
            _autoOff.value.forEach { (k, f) ->
                append("#auto").append('\t').append(k).append('\t')
                    .append(if (f.home) "1" else "0").append('\t')
                    .append(if (f.pinned) "1" else "0").append('\t')
                    .append(if (f.search) "1" else "0").append('\t')
                    .append(if (f.streams) "1" else "0").append('\n')
            }
            autoPinIndex.forEach { (k, i) -> append("#autopin").append('\t').append(k).append('\t').append(i).append('\n') }
            _loginHold.value.forEach { (k, t) -> append("#login").append('\t').append(k).append('\t').append(t).append('\n') }
            append("#order")
            _pinOrder.value.forEach { append('\t').append(it) }
        }
        persist?.invoke(text)
    }
}
