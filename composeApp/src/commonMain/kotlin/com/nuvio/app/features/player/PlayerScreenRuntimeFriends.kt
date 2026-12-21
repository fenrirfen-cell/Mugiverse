package com.nuvio.app.features.player

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
private suspend fun PlayerScreenRuntime.friendsCatalog(): Pair<String?, Boolean?> {
    val id = parentMetaId.trim()
    val type = parentMetaType
    // anime trackers: a public id the server accepts; adult from AniList / Kitsu (null if they can't be reached → unverified)
    listOf("anilist:", "mal:", "kitsu:").firstOrNull { id.startsWith(it) }?.let { prefix ->
        val n = id.removePrefix(prefix).substringBefore(':').takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
            ?: return null to null
        return "$prefix$n" to com.nuvio.app.friends.AnimeAdultCheck.isAdult(prefix.removeSuffix(":"), n)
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
    // party commands go straight to the engine (not through the person's own controls, so nothing echoes back)
    override fun play() { runtime.shouldPlay = true; runtime.playerController?.play() }
    override fun pause() { runtime.shouldPlay = false; runtime.playerController?.pause() }
    override fun seekTo(positionMs: Long) { runtime.playerController?.seekTo(positionMs.coerceAtLeast(0L)) }
    override fun setSpeed(rate: Float) { runtime.playerController?.setPlaybackSpeed(rate) }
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

/** Attaches the player to the party while the party's title / episode is the one playing. */
@Composable
internal fun PlayerScreenRuntime.BindFriendsEffects() {
    val hook = FriendsBridge.hook ?: return
    val inParty by hook.inParty.collectAsState()
    if (!inParty) return
    val catalog by produceState<Pair<String?, Boolean?>?>(null, parentMetaId, parentMetaType) { value = friendsCatalog() }
    val c = catalog ?: return
    val matches = hook.matches(c.first, activeSeasonNumber, activeEpisodeNumber)
    DisposableEffect(matches, c) {
        if (matches) hook.attach(RuntimeFriendsPlayer(this@BindFriendsEffects), friendsSourceFacts(c.first, c.second))
        else hook.attach(null, null)
        onDispose { hook.attach(null, null) }
    }
    // another stream, quality, mirror or episode: checked again before it can sync
    LaunchedEffect(activeSourceIdentityKey, activeSeasonNumber, activeEpisodeNumber, p2pResolvedSourceUrl) {
        if (matches) hook.sourceChanged(friendsSourceFacts(c.first, c.second))
    }
}

/** Status, ±60 s timing and Resync over the video, while in a party. */
@Composable
internal fun BoxScope.RenderFriends() {
    val hook = FriendsBridge.hook ?: return
    val inParty by hook.inParty.collectAsState()
    if (inParty) hook.Overlay(Modifier.fillMaxSize())
}
