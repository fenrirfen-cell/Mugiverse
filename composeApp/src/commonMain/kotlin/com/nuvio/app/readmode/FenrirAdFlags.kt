package com.nuvio.app.readmode

import com.nuvio.app.voyage.VoyageBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Plugins caught showing ads. Nothing here runs while you watch or read: the only signal is the
 * pop-up guard, which already stops a plugin's own windows (ads and pop-ups) and, when it does,
 * says which plugin's code tried. That plugin gets a "Shows ads" mark in its list with a button to
 * turn it off (it then stays out of Home, Search and stream finding, so it can't slow others).
 * Nothing is turned off by itself.
 */
object FenrirAdFlags {
    @Serializable
    data class Flag(
        val hostId: String,
        val pluginId: String,
        val name: String,
        val count: Int = 1,
        val lastEpochMs: Long = 0L,
        /** You chose "Keep": no more nagging about it. */
        val kept: Boolean = false,
    )

    /** Each host says which of its plugins a piece of code belongs to: (hostId, pluginId, name). */
    fun interface Resolver { fun pluginOf(className: String): Triple<String, String, String>? }

    private const val KEY = "fenrir_ad_flags"
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), Flag.serializer())
    private var resolvers: List<Resolver> = emptyList()
    private var loaded = false
    private val _flags = MutableStateFlow<Map<String, Flag>>(emptyMap())
    val flags: StateFlow<Map<String, Flag>> = _flags.asStateFlow()

    fun register(resolver: Resolver) { resolvers = resolvers + resolver }

    fun key(hostId: String, pluginId: String) = "$hostId:$pluginId"

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        runCatching { VoyageBridge.load(KEY)?.let { _flags.value = json.decodeFromString(serializer, it) } }
    }

    /** The plugin flagged for showing ads, if any (and not kept on purpose). */
    fun flagFor(hostId: String, pluginId: String): Flag? {
        ensureLoaded()
        return _flags.value[key(hostId, pluginId)]?.takeIf { !it.kept }
    }

    /** Called by the pop-up guard with the class that tried to open a window. */
    fun reportCode(className: String, nowMs: Long) {
        ensureLoaded()
        val hit = resolvers.firstNotNullOfOrNull { r -> runCatching { r.pluginOf(className) }.getOrNull() } ?: return
        val (hostId, pluginId, name) = hit
        _flags.update { m ->
            val k = key(hostId, pluginId)
            val old = m[k]
            m + (k to (old?.copy(count = old.count + 1, lastEpochMs = nowMs, name = name) ?: Flag(hostId, pluginId, name, 1, nowMs)))
        }
        save()
    }

    /** Turns the plugin's sites off everywhere (Home, Search, streams). It stays installed. */
    fun turnOff(host: FenrirPluginHost, pluginId: String) {
        host.sourceNamesOf(pluginId).forEach { site ->
            FenrirSourceFlags.set(
                FenrirSourceFlags.key(host.id, site),
                FenrirSourceFlags.Flags(home = false, pinned = false, search = false, streams = false),
            )
        }
    }

    /** True when every site of the plugin is already off. */
    fun isOff(host: FenrirPluginHost, pluginId: String): Boolean {
        val sites = host.sourceNamesOf(pluginId)
        return sites.isNotEmpty() && sites.all { site ->
            val f = FenrirSourceFlags.get(host.id, site)
            !f.home && !f.search && !f.streams
        }
    }

    /** "Keep it on": stop showing the mark. */
    fun keep(hostId: String, pluginId: String) {
        _flags.update { m -> m[key(hostId, pluginId)]?.let { m + (key(hostId, pluginId) to it.copy(kept = true)) } ?: m }
        save()
    }

    /** Gone (uninstalled): forget it. */
    fun forget(hostId: String, pluginId: String) {
        _flags.update { it - key(hostId, pluginId) }
        save()
    }

    private fun save() {
        runCatching { VoyageBridge.save(KEY, json.encodeToString(serializer, _flags.value)) }
    }
}
