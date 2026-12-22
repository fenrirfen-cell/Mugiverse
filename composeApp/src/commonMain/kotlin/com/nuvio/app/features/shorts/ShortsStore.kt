package com.nuvio.app.features.shorts

import com.nuvio.app.voyage.VoyageBridge
import com.nuvio.app.voyage.nowMs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ShortSite(val url: String, val name: String)

@Serializable
data class ShortDrama(
    val url: String,
    val title: String,
    val site: String,
    val episode: String? = null,
    val image: String? = null,
    val at: Long = 0,
) {
    fun sameAs(other: ShortDrama): Boolean = site.equals(other.site, true) && title.equals(other.title, true)
}

@Serializable
data class ShortsData(
    val sites: List<ShortSite> = emptyList(),
    val saved: List<ShortDrama> = emptyList(),
    val last: ShortDrama? = null,
) {
    fun withSite(site: ShortSite): ShortsData {
        val host = ShortsRules.hostOf(site.url)
        return copy(sites = sites.filterNot { ShortsRules.sameSite(ShortsRules.hostOf(it.url), host) } + site)
    }

    fun withoutSite(site: ShortSite): ShortsData = copy(sites = sites - site)

    /** You're on [drama] now: it's what "Carry on" opens, and a saved drama remembers the newest episode. */
    fun opened(drama: ShortDrama): ShortsData {
        val image = drama.image ?: listOfNotNull(last).plus(saved).firstOrNull { it.sameAs(drama) }?.image
        val now = drama.copy(image = image)
        return copy(last = now, saved = saved.map { if (it.sameAs(now)) now else it })
    }

    fun isSaved(drama: ShortDrama?): Boolean = drama != null && saved.any { it.sameAs(drama) }

    fun toggled(drama: ShortDrama): ShortsData =
        if (isSaved(drama)) copy(saved = saved.filterNot { it.sameAs(drama) }) else copy(saved = (listOf(drama) + saved).take(200))
}

/** Your drama sites, saved dramas and where you stopped. Kept on this phone, separately for each profile. */
object ShortsStore {
    private const val KEY = "mugi_shorts"
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(ShortsData())
    val state: StateFlow<ShortsData> = _state.asStateFlow()
    private var loaded = false

    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        runCatching { VoyageBridge.load(KEY)?.let { json.decodeFromString(ShortsData.serializer(), it) } }.getOrNull()?.let { _state.value = it }
    }

    private fun change(block: (ShortsData) -> ShortsData) {
        ensureLoaded()
        val next = block(_state.value)
        if (next == _state.value) return
        _state.value = next
        runCatching { VoyageBridge.save(KEY, json.encodeToString(ShortsData.serializer(), next)) }
    }

    fun addSite(url: String, name: String) = change { it.withSite(ShortSite(url, name.take(40))) }
    fun removeSite(site: ShortSite) = change { it.withoutSite(site) }
    fun opened(drama: ShortDrama) = change { it.opened(drama.copy(at = nowMs())) }
    fun toggleSaved(drama: ShortDrama) = change { it.toggled(drama) }
    fun forgetLast() = change { it.copy(last = null) }
}

data class ShortsProbe(val opens: Boolean, val name: String?, val url: String)

/** Filled in by the Android app. Without it (iOS, desktop) Shorts isn't offered. */
object ShortsBridge {
    var open: ((url: String, site: String) -> Unit)? = null
    /** Opens the page quietly once to see that it works and what it calls itself. */
    var probe: (suspend (url: String) -> ShortsProbe)? = null

    /** Shorts opens web pages, so it's never offered to Kids profiles. */
    val available: Boolean
        get() = open != null && !com.nuvio.app.mugi.MugiLocalProfiles.isKids &&
            runCatching { com.nuvio.app.mugi.MugiLocalProfiles.active()?.isKids }.getOrNull() != true
}
