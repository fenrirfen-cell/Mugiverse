package com.nuvio.app.features.shorts

import com.nuvio.app.voyage.VoyageBridge
import com.nuvio.app.voyage.nowMs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ShortSite(
    val url: String,
    /** The site's own name. Dramas are filed under it, so it never changes; your name for the site is [nick]. */
    val name: String,
    /** When it was pinned to the front of Your sites; 0 = not pinned. */
    val pinnedAt: Long = 0,
    val nick: String = "",
) {
    val pinned: Boolean get() = pinnedAt > 0
    val label: String get() = nick.ifBlank { name }
}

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

/** A drama (or a site's own page) that is open. [title] is empty while you're not on a drama. */
@Serializable
data class ShortTab(
    val id: String,
    val url: String,
    val site: String,
    val title: String = "",
    val episode: String? = null,
    val image: String? = null,
    /** When you last had it in front. */
    val used: Long = 0,
) {
    fun isOn(drama: ShortDrama): Boolean = title.isNotEmpty() && site.equals(drama.site, true) && title.equals(drama.title, true)
}

@Serializable
data class ShortsData(
    val sites: List<ShortSite> = emptyList(),
    val saved: List<ShortDrama> = emptyList(),
    val last: ShortDrama? = null,
    /** Recently watched, newest first: one entry per drama, at the episode you had last. */
    val recent: List<ShortDrama> = emptyList(),
    /** On: every ad company is blocked. Off: only pop-ups, scams and fake boxes. */
    val blockAds: Boolean = true,
    /** Sites (their base address) where you let the ads through, because the video needs them. */
    val adsOkOn: Set<String> = emptySet(),
    /** The "stopped" note was shown once; after that only the shield counts, and tapping it shows the last one. */
    val knowsShield: Boolean = false,
    /** A playing video fills the screen (owner, Dec 24). */
    val big: Boolean = true,
    /** Background listening: a playing drama goes on as sound when you leave the app or turn the screen off. */
    val listenAway: Boolean = true,
    /** What you have open, in the order you opened it, and which one is in front. */
    val tabs: List<ShortTab> = emptyList(),
    val front: String = "",
) {
    val tabInFront: ShortTab? get() = tabs.firstOrNull { it.id == front }

    /**
     * Opens [url]: in the tab that has it already (the same drama, or the same site's front page), else in a new one.
     * With all [TABS] in use, the one you haven't looked at for the longest time makes room.
     */
    fun withOpened(url: String, site: String, id: String, at: Long): ShortsData {
        val drama = (listOfNotNull(last) + recent + saved).firstOrNull { it.url == url }
        val same = tabs.firstOrNull { it.url == url }
            ?: drama?.let { d -> tabs.firstOrNull { it.isOn(d) } }
            ?: tabs.firstOrNull { !ShortsRules.isDramaPage(url) && it.title.isEmpty() && ShortsRules.sameSite(ShortsRules.hostOf(it.url), ShortsRules.hostOf(url)) }
        if (same != null) return withFront(same.id, at)
        val room = if (tabs.size < TABS) tabs else tabs - tabs.minBy { it.used }
        return copy(tabs = room + ShortTab(id, url, site, drama?.title.orEmpty(), drama?.episode, drama?.image)).withFront(id, at)
    }

    fun withFront(id: String, at: Long): ShortsData =
        // the one you leave was in use until now
        copy(front = id, tabs = tabs.map { if (it.id == id) it.copy(used = at) else if (it.id == front) it.copy(used = at - 1) else it })

    /**
     * The tab moved on: another episode, another drama, or back to the site's own page ([drama] = null).
     *
     * [keep]: you watched the drama that was in it, so when you go on to something else that one stays open as a tab of
     * its own with this id, right before this one (owner, Dec 24). Nothing ends up in two tabs.
     */
    fun withTabAt(id: String, url: String, drama: ShortDrama?, keep: String? = null): ShortsData {
        if (!ShortsRules.isWeb(url)) return this
        val old = tabs.firstOrNull { it.id == id } ?: return this
        val now = old.copy(url = url, title = drama?.title.orEmpty(), episode = drama?.episode, image = drama?.let { d -> d.image ?: old.image?.takeIf { old.isOn(d) } })
        val left = keep != null && old.title.isNotEmpty() && (drama == null || !old.isOn(drama))
        val all = tabs.flatMap { t ->
            when {
                t.id == id -> listOfNotNull(if (left) old.copy(id = keep!!, used = old.used - 1) else null, now)
                // the same drama is open in another tab already; or the site's own page, now that this tab shows it
                drama != null && t.isOn(drama) -> emptyList()
                left && drama == null && t.title.isEmpty() && ShortsRules.sameSite(ShortsRules.hostOf(t.url), ShortsRules.hostOf(url)) -> emptyList()
                else -> listOf(t)
            }
        }
        return copy(tabs = if (all.size > TABS) all - all.filterNot { it.id == id || it.id == keep || it.id == front }.minBy { it.used } else all)
    }

    /** Closing the one in front brings back the one you had before it. */
    fun withoutTab(id: String): ShortsData {
        val left = tabs.filterNot { it.id == id }
        return copy(tabs = left, front = if (front == id) left.maxByOrNull { it.used }?.id.orEmpty() else front)
    }

    fun blocksAdsOn(host: String?): Boolean = blockAds && (host == null || ShortsRules.baseDomain(host) !in adsOkOn)

    fun withAdsOn(host: String, ok: Boolean): ShortsData =
        ShortsRules.baseDomain(host).let { copy(adsOkOn = if (ok) adsOkOn + it else adsOkOn - it) }

    fun withSite(site: ShortSite): ShortsData {
        val host = ShortsRules.hostOf(site.url)
        val (same, others) = sites.partition { ShortsRules.sameSite(ShortsRules.hostOf(it.url), host) }
        // adding a site again keeps its pin and the name you gave it
        val pin = if (site.pinned) site.pinnedAt else same.maxOfOrNull { it.pinnedAt } ?: 0
        return copy(sites = others + site.copy(pinnedAt = pin, nick = site.nick.ifBlank { same.firstOrNull { it.nick.isNotBlank() }?.nick.orEmpty() }))
    }

    /** Pinned sites, in their order. */
    fun pins(): List<ShortSite> = sites.filter { it.pinned }.sortedBy { it.pinnedAt }

    /** [at] = when it was pinned, 0 to take the pin off. It stays in Your sites either way. */
    fun withPin(site: ShortSite, at: Long): ShortsData = copy(sites = sites.map { if (it.url == site.url) it.copy(pinnedAt = at) else it })

    /** Your sites as they're shown: pinned ones first. */
    fun shelf(): List<ShortSite> = pins() + sites.filterNot { it.pinned }

    /** The order you dragged them into ([urls], all of the shelf). Pinned sites always stay in front. */
    fun withOrder(urls: List<String>): ShortsData {
        val place = urls.withIndex().associate { (i, url) -> url to i }
        val ordered = sites.sortedBy { place[it.url] ?: Int.MAX_VALUE }
        val times = ordered.filter { it.pinned }.map { it.pinnedAt }.sorted().iterator()
        return copy(sites = ordered.map { if (it.pinned) it.copy(pinnedAt = times.next()) else it })
    }

    /** Your own name for a site; empty = the site's own name again. */
    fun withNick(site: ShortSite, nick: String): ShortsData {
        val clean = nick.trim().take(40).trim()
        return copy(sites = sites.map { if (it.url == site.url) it.copy(nick = if (clean == it.name) "" else clean) else it })
    }

    /** What to call the site a page is on: your name for it, else [own]. */
    fun labelOn(url: String, own: String): String {
        val host = ShortsRules.hostOf(url)
        return sites.firstOrNull { it.nick.isNotBlank() && ShortsRules.sameSite(ShortsRules.hostOf(it.url), host) }?.nick ?: own
    }

    fun withoutSite(site: ShortSite): ShortsData = copy(sites = sites.filterNot { it.url == site.url })

    /** You're on [drama] now: it's what "Resume" opens, and a saved drama remembers the newest episode. */
    fun opened(drama: ShortDrama): ShortsData {
        val image = drama.image ?: listOfNotNull(last).plus(saved).plus(recent).firstOrNull { it.sameAs(drama) && it.image != null }?.image
        val now = drama.copy(image = image)
        // the drama on Carry on from before there was a history joins it too
        val before = listOfNotNull(last?.takeIf { l -> recent.none { it.sameAs(l) } }) + recent
        return copy(last = now, saved = saved.map { if (it.sameAs(now)) now else it }, recent = (listOf(now) + before.filterNot { it.sameAs(now) }).take(RECENT))
    }

    /** History, newest first, under the day you watched it. [dayOf] = the day a moment falls on, [name] = what a day is called. */
    fun history(dayOf: (Long) -> Long, name: (Long) -> String): List<Pair<String, List<ShortDrama>>> {
        val all = listOfNotNull(last?.takeIf { l -> l.at > 0 && recent.none { it.sameAs(l) } }) + recent
        // from before the time was kept: at the end
        return all.sortedByDescending { it.at }.groupBy { if (it.at > 0) name(dayOf(it.at)) else "Earlier" }.toList()
    }

    /** The row under Carry on: without the drama that is on that card already. */
    fun recentRow(): List<ShortDrama> = recent.filterNot { r -> last?.sameAs(r) == true }

    fun withoutRecent(drama: ShortDrama): ShortsData = copy(recent = recent.filterNot { it.sameAs(drama) })

    fun isSaved(drama: ShortDrama?): Boolean = drama != null && saved.any { it.sameAs(drama) }

    fun toggled(drama: ShortDrama): ShortsData =
        if (isSaved(drama)) copy(saved = saved.filterNot { it.sameAs(drama) }) else copy(saved = (listOf(drama) + saved).take(200))

    companion object {
        const val RECENT = 100
        const val TABS = 8
    }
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
    fun rename(site: ShortSite, nick: String) = change { it.withNick(site, nick) }
    fun order(urls: List<String>) = change { it.withOrder(urls) }
    fun pin(site: ShortSite, on: Boolean) = change { it.withPin(site, if (on) nowMs() else 0) }
    fun removeSite(site: ShortSite) = change { it.withoutSite(site) }
    fun opened(drama: ShortDrama) = change { it.opened(drama.copy(at = nowMs())) }
    fun toggleSaved(drama: ShortDrama) = change { it.toggled(drama) }
    fun blockAds(on: Boolean) = change { it.copy(blockAds = on) }
    fun big(on: Boolean) = change { it.copy(big = on) }
    fun listenAway(on: Boolean) = change { it.copy(listenAway = on) }
    fun allowAdsOn(host: String, ok: Boolean) = change { it.withAdsOn(host, ok) }
    fun openTab(url: String, site: String): ShortTab {
        change { it.withOpened(url, site, id = newId(), at = nowMs()) }
        return _state.value.tabs.first { it.id == _state.value.front }
    }
    fun switchTab(id: String) = change { it.withFront(id, nowMs()) }
    fun closeTab(id: String) = change { it.withoutTab(id) }
    fun atTab(id: String, url: String, drama: ShortDrama?, keep: Boolean = false) = change { it.withTabAt(id, url, drama, if (keep) newId() else null) }
    private fun newId() = "t" + nowMs().toString(36) + kotlin.random.Random.nextInt(1_000)
    fun shieldExplained() = change { it.copy(knowsShield = true) }
    fun forgetLast() = change { it.copy(last = null) }
    fun forgetRecent(drama: ShortDrama) = change { it.withoutRecent(drama) }
    /** Gone from History: off the Resume card too, or it would still be there. */
    fun forgetWatched(drama: ShortDrama) = change { d -> d.withoutRecent(drama).let { if (it.last?.sameAs(drama) == true) it.copy(last = null) else it } }
    /** Only the row; the drama on Carry on stays until you take it off there. */
    fun clearRecent() = change { it.copy(recent = emptyList()) }
    fun clearHistory() = change { it.copy(recent = emptyList(), last = null) }
}

data class ShortsProbe(val opens: Boolean, val name: String?, val url: String)

/** Filled in by the Android app. Without it (iOS, desktop) Shorts isn't offered. */
object ShortsBridge {
    var open: ((url: String, site: String) -> Unit)? = null
    /** Shorts is on screen: load or renew the ad and scam lists. */
    var prepare: (() -> Unit)? = null
    /** Opens the page quietly once to see that it works and what it calls itself. */
    var probe: (suspend (url: String) -> ShortsProbe)? = null
    /** Clears cookies, sign-ins and saved pages of Shorts only; says whether it worked. */
    var clearBrowsing: (((Boolean) -> Unit) -> Unit)? = null
    /** The same for one site only. */
    var clearSite: ((url: String, done: (Boolean) -> Unit) -> Unit)? = null

    /** Shorts opens web pages, so it's never offered to Kids profiles. */
    val available: Boolean
        get() = open != null && !com.nuvio.app.mugi.MugiLocalProfiles.isKids &&
            runCatching { com.nuvio.app.mugi.MugiLocalProfiles.active()?.isKids }.getOrNull() != true
}
