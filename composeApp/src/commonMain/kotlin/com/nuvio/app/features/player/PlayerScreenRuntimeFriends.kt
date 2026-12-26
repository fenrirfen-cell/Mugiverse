package com.nuvio.app.features.player

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import com.nuvio.app.friends.FriendsBridge
import com.nuvio.app.friends.FriendsPlayer
import com.nuvio.app.friends.FriendsSourceFacts

/**
 * MugiVerse Friends — Watch Together in the real player (private beta).
 *
 * Each person plays the title with their own source, audio and subtitles; only position / play / pause / seek are
 * synced. The source is checked on the device (Friends' rules) and re-checked whenever it changes; nothing about it
 * is sent. Audio and subtitle choices never touch the party.
 */

/** The public catalog id + TMDB adult flag for what's playing (null id = no public title: never synced). */
internal suspend fun PlayerScreenRuntime.friendsCatalog(): Pair<String?, Boolean?> {
    val id = parentMetaId.trim()
    val type = parentMetaType
    // anime trackers: a public id the server accepts; their adult flag isn't checked here yet (→ unverified)
    listOf("anilist:", "mal:", "kitsu:").firstOrNull { id.startsWith(it) }?.let { prefix ->
        val n = id.removePrefix(prefix).substringBefore(':').takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
        return (n?.let { "$prefix$it" }) to null
    }
    val checked = runCatching { com.nuvio.app.features.tmdb.TmdbService.publicCatalogCheck(id, type) }.getOrNull()
    if (checked != null) return checked.first to checked.second
    val imdb = id.substringBefore(':').takeIf { it.startsWith("tt") }
    return (imdb?.let { "imdb:$it" }) to null
}

private fun hostOf(url: String?): String? =
    url?.substringAfter("://", "")?.substringBefore('/')?.substringBefore('?')?.substringAfterLast('@')?.lowercase()?.takeIf { it.isNotBlank() }

private fun pathOf(url: String?): String? =
    url?.substringAfter("://", "")?.let { rest -> rest.indexOf('/').takeIf { it >= 0 }?.let { rest.substring(it) } }?.lowercase()

/** Facts about the stream playing now. Checked on the device only. */
internal fun PlayerScreenRuntime.friendsSourceFacts(catalogId: String?, catalogAdult: Boolean?): FriendsSourceFacts {
    val url = activeSourceUrl
    val stream = activeStream
    val scheme = url.substringBefore("://", "").lowercase()
    val kind = when {
        stream?.serverTarget != null -> "server"
        !activeTorrentInfoHash.isNullOrBlank() -> "torrent"
        scheme == "file" || scheme == "content" -> "local"
        stream != null || !activeProviderAddonId.isNullOrBlank() -> "plugin"
        else -> "unknown"
    }
    return FriendsSourceFacts(
        kind = kind,
        providerAdult = null, // Nuvio / Stremio add-ons carry no adult flag here; the catalog flag does the work
        catalogId = catalogId,
        catalogAdult = catalogAdult,
        requestedHost = hostOf(url),
        resolvedHost = hostOf(p2pResolvedSourceUrl ?: url),
        resolvedPath = pathOf(p2pResolvedSourceUrl ?: url),
        debridResolved = stream?.debridResolved == true,
        personalLibrary = false,
    )
}

private class RuntimeFriendsPlayer(private val runtime: PlayerScreenRuntime) : FriendsPlayer {
    override fun positionMs() = runtime.currentPlaybackPositionMs()
    override fun isPlaying() = runtime.playbackSnapshot.isPlaying
    override fun isLoading() = runtime.playbackSnapshot.isLoading
    override fun durationMs() = runtime.playbackSnapshot.durationMs
    override fun speed() = runtime.playbackSnapshot.playbackSpeed
    // opaque: which exact stream is playing (changes with another stream, quality, mirror or episode)
    override fun sourceKey(): String? = runtime.activeSourceIdentityKey?.let { "${it.hashCode()}:${runtime.activeSeasonNumber}:${runtime.activeEpisodeNumber}" }
    override fun quality(): String? = runtime.activeStream?.let { com.nuvio.app.friends.partyQuality(com.nuvio.app.features.streams.mugiStreamFacts(it).resolution) }
    override fun copyFacts(): List<String> = runtime.activeStream.let { s ->
        com.nuvio.app.friends.PartyCopy.facts(s?.behaviorHints?.filename ?: runtime.activeSourceFilename, s?.behaviorHints?.videoSize, s?.p2pInfoHash, s?.p2pFileIdx)
    }
    override fun copyFamily(): String? = com.nuvio.app.friends.PartyCopy.family(runtime.activeStream?.behaviorHints?.filename ?: runtime.activeSourceFilename)
    // party commands go straight to the engine (not through the person's own controls, so nothing echoes back)
    override fun play() { runtime.shouldPlay = true; runtime.playerController?.play() }
    override fun pause() { runtime.shouldPlay = false; runtime.playerController?.pause() }
    override fun seekTo(positionMs: Long) { runtime.playerController?.seekTo(positionMs.coerceAtLeast(0L)) }
    override fun setSpeed(rate: Float) { runtime.playerController?.setPlaybackSpeed(rate) }
    override fun listen(ear: ((Double, FloatArray, Int, Int) -> Unit)?) { runtime.friendsEar = ear; runtime.playerController?.listen(ear) }
}

/** Called wherever the person's own controls change playback (the same points the old party used). */
internal fun PlayerScreenRuntime.publishFriendsPlayback(positionMs: Long) {
    val hook = FriendsBridge.hook ?: return
    if (!hook.inParty.value) return
    val before = friendsLastPlaying
    friendsLastPlaying = shouldPlay
    when {
        before == null || before != shouldPlay -> if (shouldPlay) hook.onLocalPlay(positionMs) else hook.onLocalPause(positionMs)
        else -> hook.onLocalSeek(positionMs)
    }
}

/**
 * "Watching now" for the friends you chose (Friends › Privacy): 45 s after it starts, then every few minutes while it
 * plays, and only when someone may see it. Never adult titles (or ones that can't be checked) or kids' profiles, and
 * never the source.
 */
private suspend fun PlayerScreenRuntime.shareWatching(hook: com.nuvio.app.friends.FriendsWatchHook) {
    var said = false
    try {
        while (true) {
            kotlinx.coroutines.delay(if (said) 4 * 60_000L else 45_000L)
            if (!playbackSnapshot.isPlaying || com.nuvio.app.mugi.MugiLocalProfiles.isKids) continue
            val (key, adult) = friendsCatalog()
            if (key == null || adult != false) continue
            // the catalog's own name: the player's title can be a file or a source name
            val name = com.nuvio.app.features.tmdb.TmdbService.publicCatalogName(key) ?: continue
            val type = if (key.startsWith("tmdb:movie:")) "movie" else "tv"
            said = try {
                hook.nowWatching(key, type, name.take(120))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            // nobody may see it, or the server said no: look again much later
            if (!said) kotlinx.coroutines.delay(10 * 60_000L)
        }
    } finally {
        if (said) hook.stoppedWatching()
    }
}

/** Your source was picked by itself and is another file than the host's: take theirs if you have it. Of another length: try the next best ones, then say so. */
private suspend fun PlayerScreenRuntime.tryAnotherLength(hook: com.nuvio.app.friends.FriendsWatchHook) {
    val join = FriendsBridge.partyJoin?.takeIf { it.matches(parentMetaId, activeSeasonNumber, activeEpisodeNumber) } ?: return
    var looked = false
    while (true) {
        kotlinx.coroutines.delay(2_000)
        val now = playbackSnapshot
        // you both opened it at the same moment: the host's phone says only now which file it plays
        if (!looked && !now.isLoading && now.durationMs > 0L && join.hostCopy()?.exact?.isNotEmpty() == true) {
            looked = true
            if (!com.nuvio.app.friends.PartyJoin.same(activeStream, join.picked)) return
            val theirs = if (join.isHostsFile(activeStream)) null else join.theirs()?.takeIf(join::isHostsFile)
            // never a lower quality because of a friend, unless you chose theirs
            if (theirs != null && (join.same || !join.differs(theirs))) {
                join.picked = theirs
                com.nuvio.app.core.ui.NuvioToastController.show("Changing to the same file as ${join.host}")
                switchToSource(theirs, saveForReuse = false)
                kotlinx.coroutines.delay(8_000)
                continue
            }
        }
        if (now.isLoading || now.durationMs <= 0L || hook.versionMatch() != "different") continue
        // the server hears about a new source a moment later: look twice
        kotlinx.coroutines.delay(2_500)
        if (hook.versionMatch() != "different" || playbackSnapshot.isLoading) continue
        // you picked another source yourself: that one stays
        if (!com.nuvio.app.friends.PartyJoin.same(activeStream, join.picked)) return
        val another = join.next.firstOrNull()
        if (another == null) {
            com.nuvio.app.core.ui.NuvioToastController.show("No exact match for ${join.host}'s video. Timing may be a little off.", 6_000)
            return
        }
        join.next = join.next.drop(1)
        join.picked = another
        com.nuvio.app.core.ui.NuvioToastController.show("That one has another length. Trying your next source.")
        switchToSource(another, saveForReuse = false)
        kotlinx.coroutines.delay(8_000)
    }
}

/** "Your picture" in the party's panel: your best or the same as the host, and changing it keeps your place. */
private suspend fun PlayerScreenRuntime.offerPicture() {
    try {
        while (true) {
            val join = FriendsBridge.partyJoin?.takeIf { it.matches(parentMetaId, activeSeasonNumber, activeEpisodeNumber) && it.mine != null }
            val theirs = join?.theirs()
            FriendsBridge.picture.value = if (join == null || theirs == null || !join.differs(theirs)) null else com.nuvio.app.friends.PartyPicture(
                com.nuvio.app.friends.PartyJoin.label(join.mine?.let(com.nuvio.app.friends.PartyJoin::qualityOf)), com.nuvio.app.friends.PartyJoin.label(com.nuvio.app.friends.PartyJoin.qualityOf(theirs)), join.host, join.same,
            )
            FriendsBridge.choosePicture = { same ->
                val to = if (same) join?.theirs() else join?.mine
                if (join != null && to != null && same != join.same) {
                    join.same = same
                    join.picked = to
                    join.next = com.nuvio.app.friends.PartyJoin.fallbacks(to, join.all)
                    FriendsBridge.picture.value = FriendsBridge.picture.value?.copy(same = same)
                    switchToSource(to, saveForReuse = false)
                }
            }
            kotlinx.coroutines.delay(2_500)
        }
    } finally {
        FriendsBridge.picture.value = null
        FriendsBridge.choosePicture = null
    }
}

/** The party is at another episode: your own source for it, found like "next episode" does. */
private suspend fun PlayerScreenRuntime.followPartyEpisode(season: Int, episode: Int) {
    val next = nextEpisodeInfo
    com.nuvio.app.core.ui.NuvioToastController.show("The party goes on to episode $episode")
    if (next != null && next.hasAired && next.season == season && next.episode == episode) {
        // your own "next episode" may have started looking already
        if (!nextEpisodeAutoPlaySearching && nextEpisodeAutoPlayCountdown == null) playNextEpisode()
        return
    }
    if (playerMetaVideos.isEmpty()) playerMetaVideos = com.nuvio.app.features.details.MetaDetailsRepository.fetch(parentMetaType, parentMetaId)?.videos ?: emptyList()
    val video = playerMetaVideos.firstOrNull { it.season == season && it.episode == episode } ?: return
    PlayerStreamsRepository.loadEpisodeStreams(type = contentType ?: parentMetaType, videoId = video.id, season = season, episode = episode)
    episodeStreamsPanelState = EpisodeStreamsPanelState(showStreams = true, selectedEpisode = video)
    showEpisodesPanel = true
}

/** Attaches the player to the party while the party's title / episode is the one playing. */
@Composable
internal fun PlayerScreenRuntime.BindFriendsEffects() {
    val hook = FriendsBridge.hook ?: return
    LaunchedEffect(hook, parentMetaId, parentMetaType) { shareWatching(hook) }
    val mayInvite by hook.mayInvite.collectAsState()
    LaunchedEffect(hook, parentMetaId, parentMetaType, mayInvite) {
        friendsPublic = null
        if (!mayInvite || com.nuvio.app.mugi.MugiLocalProfiles.isKids) return@LaunchedEffect
        val (key, adult) = friendsCatalog()
        // the same rule as for syncing: a title that can't be checked can't be watched together
        if (key == null || adult != false) return@LaunchedEffect
        // the catalog's own name: the player's title can be a file or a source name
        val name = runCatching { com.nuvio.app.features.tmdb.TmdbService.publicCatalogName(key) }.getOrNull() ?: title
        friendsPublic = Triple(key, if (key.startsWith("tmdb:movie:") || parentMetaType == "movie") "movie" else "tv", name.take(120))
    }
    val inParty by hook.inParty.collectAsState()
    if (!inParty) return
    val catalog by produceState<Pair<String?, Boolean?>?>(null, parentMetaId, parentMetaType) { value = friendsCatalog() }
    val c = catalog ?: return
    val partyEpisode by hook.episode.collectAsState()
    val matches = hook.matches(c.first, activeSeasonNumber, activeEpisodeNumber) // looked at again when partyEpisode changes
    val company by hook.company.collectAsState()
    DisposableEffect(matches) {
        friendsMatches = matches
        onDispose { friendsMatches = false }
    }
    // nobody else is watching: the next episode comes by itself, as always. A short drop-out doesn't count as leaving
    LaunchedEffect(matches, company) {
        if (matches && !company && friendsTogether) kotlinx.coroutines.delay(20_000)
        friendsTogether = matches && company
    }
    DisposableEffect(Unit) { onDispose { friendsTogether = false } }
    val upNext = nextEpisodeInfo?.takeIf { friendsAtNext }?.let { it.season to it.episode }
    LaunchedEffect(hook, matches, upNext) {
        if (!matches) return@LaunchedEffect
        // loading for a moment, or skipping about in the credits, takes nobody's "ready" away
        if (upNext == null) kotlinx.coroutines.delay(4_000)
        hook.upNext(upNext)
    }
    // which episode this player and the party were last on together: null = they never were
    var together by androidx.compose.runtime.remember(parentMetaId) { androidx.compose.runtime.mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(matches, partyEpisode, activeSeasonNumber, activeEpisodeNumber) {
        val mine = activeSeasonNumber?.let { s -> activeEpisodeNumber?.let { e -> s to e } } ?: return@LaunchedEffect
        val party = partyEpisode ?: return@LaunchedEffect
        if (matches) {
            together = mine
            return@LaunchedEffect
        }
        val last = together ?: return@LaunchedEffect
        when {
            // you went on: takes the party along if you're the host
            mine != last && party == last -> {
                together = null
                hook.hostWentTo(mine.first, mine.second)
                kotlinx.coroutines.delay(3_000)
                together = last // it didn't come along (you aren't the host): still follow the party later
            }
            // the host went on: find that episode here
            mine == last && party != last -> {
                together = null
                followPartyEpisode(party.first, party.second)
            }
        }
    }
    DisposableEffect(matches, c) {
        if (matches) hook.attach(RuntimeFriendsPlayer(this@BindFriendsEffects), friendsSourceFacts(c.first, c.second))
        else hook.attach(null, null)
        onDispose { hook.attach(null, null) }
    }
    LaunchedEffect(matches) { if (matches) tryAnotherLength(hook) }
    LaunchedEffect(matches) { if (matches) offerPicture() }
    // another stream, quality, mirror or episode: checked again before it can sync
    LaunchedEffect(activeSourceIdentityKey, activeSeasonNumber, activeEpisodeNumber, p2pResolvedSourceUrl) {
        if (matches) hook.sourceChanged(friendsSourceFacts(c.first, c.second))
    }
}

/** Chatting over the video: the player's own buttons go away, and the show is quiet while the mic listens. */
private fun PlayerScreenRuntime.onFriendsTalk(talk: com.nuvio.app.friends.FriendsTalk, size: Float) {
    val chat = talk == com.nuvio.app.friends.FriendsTalk.ChatBeside || talk == com.nuvio.app.friends.FriendsTalk.ChatBelow
    friendsChatDp = if (chat) size else 0f
    FriendsBridge.mayTurn = chat || talk == com.nuvio.app.friends.FriendsTalk.Keys || talk == com.nuvio.app.friends.FriendsTalk.Keyboard
    val listening = talk == com.nuvio.app.friends.FriendsTalk.Listening
    if (listening != FriendsBridge.listening) {
        FriendsBridge.listening = listening
        playerController?.setMuted(listening)
    }
    if (talk != com.nuvio.app.friends.FriendsTalk.None && !chat) controlsVisible = false
    friendsTalk = talk
}

/** Subtitles above the thumb keys while typing (the person's own setting isn't changed). */
internal fun PlayerScreenRuntime.subtitleStyleNow(): SubtitleStyleState =
    if (friendsTalk == com.nuvio.app.friends.FriendsTalk.Keys) subtitleStyle.copy(bottomOffset = maxOf(subtitleStyle.bottomOffset, 460)) else subtitleStyle

/** People, reactions, chat and timing over the video, while in a party. */
@Composable
internal fun BoxScope.RenderFriends(runtime: PlayerScreenRuntime, controlsVisible: Boolean) {
    val hook = FriendsBridge.hook ?: return
    val inParty by hook.inParty.collectAsState()
    val sharing by hook.sharing.collectAsState()
    if (sharing && !inParty) hook.ShareOverlay(Modifier.fillMaxSize(), controlsVisible) { talk, size -> runtime.onFriendsTalk(talk, size) }
    if (inParty) hook.Overlay(Modifier.fillMaxSize(), controlsVisible, { talk, size -> runtime.onFriendsTalk(talk, size) }, { runtime.leavePlayer() })
}
