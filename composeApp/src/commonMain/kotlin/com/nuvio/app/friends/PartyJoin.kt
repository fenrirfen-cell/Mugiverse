package com.nuvio.app.friends

import com.nuvio.app.features.streams.StreamItem

/**
 * Joining a Watch Party: the person's own best source is picked by itself (owner-approved mockup, Dec 22). The host's
 * link is never used or known; only the quality ("1080p"), whether the lengths match and scrambled marks of the file
 * (see [PartyCopy]) come from the party.
 */
class PartyJoin(
    val host: String,
    val hostAvatar: String?,
    val title: String,
    val metaId: String,
    val season: Int?,
    val episode: Int?,
    val hostQuality: () -> String?,
    val positionMs: () -> Long?,
    val hostCopy: () -> PartyCopyMarks? = { null },
    /** Your picture against the host's when they differ: ask, or do as you set in Friends › Settings. */
    val ask: Boolean = true,
    /** You chose the same as the host (in Settings, on the way in, or while watching). */
    var same: Boolean = false,
) {
    /** Your own best source, and everything your sources offered. */
    var mine: StreamItem? = null
    var all: List<StreamItem> = emptyList()

    /** What would play without the party: your own usual wishes. */
    fun myBest(): StreamItem? = com.nuvio.app.assistant.AssistantStreamRanker.rank(
        startsNow(all), com.nuvio.app.assistant.AssistantStreamRequest(com.nuvio.app.assistant.AssistantSettings.prefs.value.copy(cachedOnly = false, addonHint = null), relaxLanguage = false, season = season, episode = episode, hostCopy = hostCopy),
    ).firstOrNull()

    /** The best of your own sources that is like the host's: their very file if you have it, else their quality. Null when you have none. */
    fun theirs(): StreamItem? {
        val quality = hostQuality() ?: return null
        val request = com.nuvio.app.assistant.AssistantStreamRequest(
            com.nuvio.app.assistant.AssistantSettings.prefs.value.let { it.copy(language = "any", cachedOnly = false, maxSizeGb = null, skipLowQuality = false, addonHint = null, qualityOrder = (listOf(quality) + it.qualityOrder).distinct()) },
            relaxLanguage = true, season = season, episode = episode, hostCopy = hostCopy, hostFirst = true,
        )
        return com.nuvio.app.assistant.AssistantStreamRanker.rank(startsNow(all), request).firstOrNull()?.takeIf { isHostsFile(it) || qualityOf(it) == quality }
    }

    /** What you gain or lose by choosing: only worth asking when the two pictures aren't equally sharp. */
    fun differs(theirs: StreamItem?): Boolean = theirs != null && mine != null && qualityOf(theirs) != qualityOf(mine!!)

    /** The next best sources, tried when the first one turns out to be another cut (another length). */
    var next: List<StreamItem> = emptyList()
    var picked: StreamItem? = null

    fun isHostsFile(s: StreamItem?): Boolean =
        s != null && hostCopy()?.match(s.behaviorHints.filename, s.behaviorHints.videoSize, s.p2pInfoHash, s.p2pFileIdx) == 2

    fun matches(parentMetaId: String?, s: Int?, e: Int?): Boolean = parentMetaId == metaId && s == season && e == episode

    companion object {
        const val MAX_TRIES = 3

        fun qualityOf(s: StreamItem): String? = com.nuvio.app.assistant.AssistantStreamRanker.quality(s)
        fun label(quality: String?): String = when (quality) { null -> "Unknown"; "2160p" -> "4K"; else -> quality }

        /** Worth trying after [picked]: plays right away, and isn't the same release again. */
        fun fallbacks(picked: StreamItem, candidates: List<StreamItem>): List<StreamItem> =
            startsNow(candidates).filter { it != picked && qualityOf(it) == qualityOf(picked) }
                .distinctBy { it.release() }.filter { it.release() != picked.release() }.take(MAX_TRIES)

        fun startsNow(candidates: List<StreamItem>): List<StreamItem> =
            candidates.filter { it.playableDirectUrl != null || it.isCachedDebridTorrentStream || it.isDirectDebridStream }

        fun same(a: StreamItem?, b: StreamItem?): Boolean = a != null && b != null && a.addonId == b.addonId && a.release() == b.release()

        private fun StreamItem.release(): String = behaviorHints.filename?.takeIf { it.isNotBlank() } ?: "$streamLabel|$streamSubtitle"
    }
}

/** What the "Joining …" screen shows. */
sealed interface PartyJoinView {
    data class Finding(val found: Int, val progress: Float) : PartyJoinView
    data class Found(val facts: List<String>, val positionMs: Long?) : PartyJoinView
    /** Both can play, but not equally sharp: your own best (picked for you) or like the host. */
    class Choice(val mine: String, val theirs: String, val sharper: Boolean, val sameCopy: Boolean, val onStart: (same: Boolean) -> Unit) : PartyJoinView
    class NoMatch(val sources: List<Source>) : PartyJoinView
    class Source(val name: String, val detail: String, val onPick: () -> Unit)
}

/** Your picture while you watch with someone: which of the two plays now. */
data class PartyPicture(val mine: String, val theirs: String, val host: String, val same: Boolean)

/** "4K" and "2160p" are the same thing; anything unknown stays unknown. */
internal fun partyQuality(label: String?): String? = when (label) {
    "4K", "2160p" -> "2160p"
    "1440p", "1080p", "720p", "480p" -> label
    else -> null
}
