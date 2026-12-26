package com.nuvio.app.features.tube

import com.nuvio.app.voyage.VoyageBridge
import com.nuvio.app.voyage.nowMs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A video you started, and the second you stopped at. */
@Serializable
data class TubeWatched(
    val video: TubeVideo,
    val position: Long = 0,
    val length: Long = 0,
    /** When you last watched it; 0 = before Tube kept that. */
    val at: Long = 0,
    /** Taken off the Resume card. It stays in History. */
    val put: Boolean = false,
) {
    val unfinished: Boolean get() = TubeRules.unfinished(position, length)

    /** How much of its picture gets the orange line. */
    val part: Float get() = if (!unfinished && position >= 10) 1f else if (length <= 0) 0.04f else (position.toFloat() / length).coerceIn(0.04f, 1f)
}

@Serializable
data class TubeData(
    val channels: List<TubeChannel> = emptyList(),
    val saved: List<TubeVideo> = emptyList(),
    /** Newest first, one entry per video. */
    val watched: List<TubeWatched> = emptyList(),
    /** "Just listen": the sound goes on when you leave the app or turn the screen off. On from the start (owner, Dec 24). */
    val listen: Boolean = true,
    /** Playlists you kept, newest first. */
    val playlists: List<TubePlaylist> = emptyList(),
    val autoplay: Boolean = true,
    val skipSponsors: Boolean = true,
    val dislikes: Boolean = true,
    /** Leaves videos for paying members out of the lists. Off: they have a label. */
    val hideMembers: Boolean = false,
    /** Off: Tube's own dark brown. */
    val black: Boolean = false,
    /** Notifications: new videos, live, as soon as the YouTube app gets one, and that one put away. */
    val alerts: Boolean = true,
    val alertsLive: Boolean = true,
    val alertsNow: Boolean = false,
    val alertsHide: Boolean = false,
    /** What you searched for in MugiTube, newest first: Home learns from it. */
    val searched: List<String> = emptyList(),
) {
    val carryOn: TubeWatched? get() = watched.firstOrNull { it.unfinished && !it.put }

    fun follows(channelUrl: String): Boolean = channelUrl.isNotEmpty() && TubeRules.channelKey(channelUrl).let { k -> channels.any { it.key == k } }

    fun withChannel(c: TubeChannel): TubeData = if (follows(c.url)) withDetails(c) else copy(channels = channels + c)

    /** A newer name or picture of a channel you follow; its place stays. */
    fun withDetails(c: TubeChannel): TubeData =
        copy(channels = channels.map { if (it.key == c.key) it.copy(name = c.name.ifBlank { it.name }, image = c.image ?: it.image) else it })

    fun withoutChannel(url: String): TubeData = TubeRules.channelKey(url).let { k -> copy(channels = channels.filterNot { it.key == k }) }

    fun isSaved(id: String): Boolean = saved.any { it.id == id }

    fun toggled(v: TubeVideo): TubeData = if (isSaved(v.id)) copy(saved = saved.filterNot { it.id == v.id }) else copy(saved = (listOf(v) + saved).take(500))

    fun keeps(url: String): Boolean = playlists.any { it.url == url }

    fun kept(p: TubePlaylist): TubeData = if (keeps(p.url)) copy(playlists = playlists.filterNot { it.url == p.url }) else copy(playlists = listOf(p) + playlists)

    fun positionOf(id: String): Long = watched.firstOrNull { it.video.id == id }?.takeIf { it.unfinished }?.position ?: 0

    fun at(v: TubeVideo, position: Long, length: Long, now: Long = 0): TubeData =
        copy(watched = (listOf(TubeWatched(v.copy(seconds = if (length > 0) length else v.seconds), position, length, now)) + watched.filterNot { it.video.id == v.id }).take(300))

    fun lookedFor(words: String): TubeData = words.trim().take(80).let { w -> if (w.isEmpty()) this else copy(searched = (listOf(w) + searched.filterNot { it.equals(w, ignoreCase = true) }).take(30)) }

    /** What the video's own page says now: one saved long ago gets its label, one that opened to everyone loses it. */
    fun withMembers(which: String, on: Boolean): TubeData {
        fun TubeVideo.wrong() = id == which && members != on
        if (saved.none { it.wrong() } && watched.none { it.video.wrong() }) return this
        return copy(
            saved = saved.map { if (it.wrong()) it.copy(members = on) else it },
            watched = watched.map { if (it.video.wrong()) it.copy(video = it.video.copy(members = on)) else it },
        )
    }

    fun withoutResume(id: String): TubeData = copy(watched = watched.map { if (it.video.id == id) it.copy(put = true) else it })

    fun withoutWatched(id: String): TubeData = copy(watched = watched.filterNot { it.video.id == id })
}

/** Your channels, what you saved and where you stopped. On this phone, separately for each profile. */
object TubeStore {
    private const val KEY = "mugi_tube"
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(TubeData())
    val state: StateFlow<TubeData> = _state.asStateFlow()
    /** By video: how far you got, for the orange line. */
    val parts = MutableStateFlow<Map<String, Float>>(emptyMap())
    private var loaded = false

    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        runCatching { VoyageBridge.load(KEY)?.let { json.decodeFromString(TubeData.serializer(), it) } }.getOrNull()?.let { _state.value = it; count(it) }
    }

    private fun count(d: TubeData) { parts.value = d.watched.associate { it.video.id to it.part } }

    private fun change(block: (TubeData) -> TubeData) {
        ensureLoaded()
        val next = block(_state.value)
        if (next == _state.value) return
        val seen = next.watched !== _state.value.watched
        _state.value = next
        if (seen) count(next)
        runCatching { VoyageBridge.save(KEY, json.encodeToString(TubeData.serializer(), next)) }
    }

    fun follow(c: TubeChannel) = change { it.withChannel(c) }
    fun details(c: TubeChannel) = change { it.withDetails(c) }
    fun unfollow(url: String) = change { it.withoutChannel(url) }
    fun toggleSaved(v: TubeVideo) = change { it.toggled(v) }
    fun at(v: TubeVideo, position: Long, length: Long) = change { it.at(v, position, length, nowMs()) }
    fun forget(id: String) = change { it.withoutWatched(id) }
    fun putAway(id: String) = change { it.withoutResume(id) }
    fun listen(on: Boolean) = change { it.copy(listen = on) }
    fun keep(p: TubePlaylist) = change { it.kept(p) }
    fun autoplay(on: Boolean) = change { it.copy(autoplay = on) }
    fun skipSponsors(on: Boolean) = change { it.copy(skipSponsors = on) }
    fun dislikes(on: Boolean) = change { it.copy(dislikes = on) }
    fun members(id: String, on: Boolean) = change { it.withMembers(id, on) }
    fun hideMembers(on: Boolean) = change { it.copy(hideMembers = on) }
    fun lookedFor(words: String) = change { it.lookedFor(words) }
    fun alerts(on: Boolean) = change { it.copy(alerts = on) }
    fun alertsLive(on: Boolean) = change { it.copy(alertsLive = on) }
    fun alertsNow(on: Boolean) = change { it.copy(alertsNow = on) }
    fun alertsHide(on: Boolean) = change { it.copy(alertsHide = on) }
    fun black(on: Boolean) = change { it.copy(black = on) }
}

@Serializable
data class TubeChannelPage(val channel: TubeChannel, val videos: List<TubeVideo>, val loadedAt: Long = 0)

data class TubeResults(val channels: List<TubeChannel>, val videos: List<TubeVideo>)

/** Filled in by the Android app. Without it (iOS, desktop) Tube isn't offered. */
object TubeBridge {
    var open: ((TubeVideo) -> Unit)? = null
    var search: (suspend (String) -> TubeResults)? = null
    /** A channel's name, picture and newest videos. */
    var channel: (suspend (String) -> TubeChannelPage)? = null
    /** What a pasted link is. */
    var video: (suspend (String) -> TubeVideo)? = null

    // the full page around a video, a channel or a playlist (owner's OK, Dec 24)
    var details: (suspend (String) -> TubeDetails)? = null
    var comments: (suspend (String) -> TubeComments)? = null
    var moreComments: (suspend (String) -> TubePage<TubeComment>)? = null
    var moreVideos: (suspend (String) -> TubePage<TubeVideo>)? = null
    var about: (suspend (String) -> TubeChannelAbout)? = null
    var live: (suspend (String) -> TubePage<TubeVideo>)? = null
    var playlists: (suspend (String) -> List<TubePlaylist>)? = null
    var playlist: (suspend (String) -> TubePlaylistPage)? = null
    /** "music" or "gaming": what's popular now. */
    var popular: (suspend (String) -> List<TubeVideo>)? = null
    var sponsors: (suspend (String) -> List<TubeSkip>)? = null
    var dislikes: (suspend (String) -> Long?)? = null
    var openChannel: ((TubeChannel) -> Unit)? = null
    var openPlaylist: ((TubePlaylist) -> Unit)? = null
    /** The kinds ("music", "gaming") YouTube gave a real chart for; only those get numbers. */
    val charts = mutableSetOf<String>()
    /** Opens these videos as one list on YouTube, to save there (owner's OK, Dec 24). */
    var openList: ((List<TubeVideo>) -> Unit)? = null

    // Signing in to YouTube on Google's own page, so that YouTube's player knows you (owner's OK, Dec 24)
    var signIn: (() -> Unit)? = null
    var signOut: (() -> Unit)? = null
    /** Looks again whether you're signed in, for [signedIn]. */
    var checkSignIn: (() -> Unit)? = null
    val signedIn = MutableStateFlow(false)

    /** Your own page on YouTube ([TubeMine.HOME] and the others) while you're signed in, or what comes after a page of it. Only reads (owner's OK, Dec 24). */
    var mine: (suspend (what: String, more: String?) -> TubeMinePage)? = null

    /** Notifications for new videos (owner-approved mockup, Dec 24). */
    var phone: TubeAlertsPhone? = null

    /** YouTube's own website inside Tube, for when a list doesn't load (owner's OK, Dec 24). */
    var openSite: ((String) -> Unit)? = null

    /** All of YouTube, so never for Kids profiles (the same rule as Shorts). */
    val available: Boolean
        get() = open != null && !com.nuvio.app.mugi.MugiLocalProfiles.isKids &&
            runCatching { com.nuvio.app.mugi.MugiLocalProfiles.active()?.isKids }.getOrNull() != true
}

@Serializable
data class TubeFeedData(val pages: Map<String, TubeChannelPage> = emptyMap()) {
    /** New videos of the channels you follow, newest first; of [only] one when you tapped it. */
    fun videos(channels: List<TubeChannel>, only: String?): List<TubeVideo> =
        channels.filter { only == null || it.key == only }.flatMap { pages[it.key]?.videos.orEmpty() }
            .distinctBy { it.id }.sortedByDescending { it.at }.take(60)

    /** Under a video: the rest of the playlist you're playing, what YouTube puts next to it, then your channels. */
    fun upNext(video: TubeVideo, channels: List<TubeChannel>, related: List<TubeVideo>, queue: List<TubeVideo> = emptyList()): List<TubeVideo> {
        val here = queue.indexOfFirst { it.id == video.id }
        val rest = if (here < 0) emptyList() else queue.drop(here + 1)
        return (rest + related + videos(channels, null)).filterNot { it.id == video.id }.distinctBy { it.id }.take(maxOf(60, rest.size))
    }
}

/** What's new on your channels. The last lists are kept, so the page opens at once and works through a short outage. */
object TubeFeed {
    private const val KEY = "mugi_tube_feed"
    private const val FRESH = 15 * 60_000L
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(TubeFeedData())
    val state: StateFlow<TubeFeedData> = _state.asStateFlow()
    val loading = MutableStateFlow(false)
    /** Channels that didn't load the last time. */
    val failed = MutableStateFlow<Set<String>>(emptySet())
    private var loaded = false
    private val turn = Mutex()

    fun ensureLoaded() {
        if (loaded) return
        loaded = true
        runCatching { VoyageBridge.load(KEY)?.let { json.decodeFromString(TubeFeedData.serializer(), it) } }.getOrNull()?.let { _state.value = it }
    }

    suspend fun refresh(channels: List<TubeChannel>, force: Boolean = false) {
        val ask = TubeBridge.channel ?: return
        ensureLoaded()
        turn.withLock {
            val now = nowMs()
            val due = channels.filter { force || now - (_state.value.pages[it.key]?.loadedAt ?: 0) !in 0..FRESH }
            if (due.isEmpty()) return
            loading.value = true
            try {
                val gate = Semaphore(3)
                val wrong = coroutineScope {
                    due.map { c ->
                        async {
                            gate.withPermit {
                                try {
                                    val page = ask(c.url)
                                    _state.update { d -> d.copy(pages = d.pages + (c.key to page.copy(videos = page.videos.take(20), loadedAt = nowMs()))) }
                                    TubeStore.details(page.channel.copy(url = c.url))
                                    null
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    c.key
                                }
                            }
                        }
                    }.awaitAll().filterNotNull().toSet()
                }
                failed.value = wrong
            } finally {
                loading.value = false
            }
            // also what you just looked at from your YouTube
            val mine = (TubeStore.state.value.channels + TubeSubs.state.value.channels + channels).map { it.key }.toSet()
            _state.update { d -> d.copy(pages = d.pages.filterKeys { it in mine }) }
            runCatching { VoyageBridge.save(KEY, json.encodeToString(TubeFeedData.serializer(), _state.value)) }
        }
    }
}
