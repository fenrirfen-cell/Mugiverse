package com.nuvio.app.features.atlas

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Atlas's own small local data, per profile: followed franchises and your custom orders.
 * Stored on the device only (the Android app installs the read/write functions); never synced,
 * never shared with Library or the Secret Library.
 */
object AtlasStore {
    @Serializable
    data class Data(
        val follows: Set<String> = emptySet(),
        /** franchise key -> entry keys in your order */
        val orders: Map<String, List<String>> = emptyMap(),
        /** franchises you said no to as suggestions */
        val dismissed: Set<String> = emptySet(),
        /** dated upcoming entries of followed franchises, for release alerts (kept across restarts) */
        val alerts: List<Alert> = emptyList(),
    )

    @Serializable
    data class Alert(val id: String, val title: String, val body: String, val dateIso: String, val type: String, val metaId: String)

    fun setAlerts(alerts: List<Alert>): Boolean {
        if (alerts == _data.value.alerts) return false
        save(_data.value.copy(alerts = alerts))
        return true
    }

    /** For the release-notification scheduler: this profile's Atlas alerts. */
    fun alertsFor(profileId: Int): List<Alert> {
        ensureProfile(profileId)
        return _data.value.alerts
    }

    private val json = Json { ignoreUnknownKeys = true }
    private var read: ((String) -> String?)? = null
    private var write: ((String, String) -> Unit)? = null
    private var profile: Int = -1

    private val _data = MutableStateFlow(Data())
    val data: StateFlow<Data> = _data.asStateFlow()

    fun install(read: (String) -> String?, write: (String, String) -> Unit) {
        this.read = read
        this.write = write
        profile = -1
    }

    /** Loads the active profile's data (called when Atlas opens; cheap). */
    fun ensureProfile(profileId: Int) {
        if (profileId == profile) return
        profile = profileId
        _data.value = read?.invoke(key())?.let { runCatching { json.decodeFromString(Data.serializer(), it) }.getOrNull() } ?: Data()
    }

    private fun key() = "atlas_$profile"

    private fun save(d: Data) {
        _data.value = d
        write?.invoke(key(), json.encodeToString(Data.serializer(), d))
    }

    fun setFollowed(franchiseKey: String, on: Boolean) {
        val d = _data.value
        save(d.copy(follows = if (on) d.follows + franchiseKey else d.follows - franchiseKey))
    }

    fun dismissSuggestion(franchiseKey: String) = save(_data.value.copy(dismissed = _data.value.dismissed + franchiseKey))

    fun setOrder(franchiseKey: String, keys: List<String>?) {
        val d = _data.value
        save(d.copy(orders = if (keys == null) d.orders - franchiseKey else d.orders + (franchiseKey to keys)))
    }

    /**
     * Pure (tested): your order after moving the visible entry at [index] one step up or down. Only the two visible
     * entries swap places in the full order, so entries hidden by a filter (recaps, optional) keep their positions.
     */
    fun moved(full: List<String>, visible: List<String>, index: Int, up: Boolean): List<String> {
        val other = visible.getOrNull(if (up) index - 1 else index + 1) ?: return full
        val me = visible.getOrNull(index) ?: return full
        val all = (full + visible.filter { it !in full }).toMutableList()
        val a = all.indexOf(me)
        val b = all.indexOf(other)
        all[a] = other
        all[b] = me
        return all
    }
}
