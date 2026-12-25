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
) {
    /** The next best sources, tried when the first one turns out to be another cut (another length). */
    var next: List<StreamItem> = emptyList()
    var picked: StreamItem? = null
    /** Every source that could start, to find the host's very file once their phone has said which one it is. */
    var playable: List<StreamItem> = emptyList()

    fun isHostsFile(s: StreamItem?): Boolean =
        s != null && hostCopy()?.match(s.behaviorHints.filename, s.behaviorHints.videoSize, s.p2pInfoHash, s.p2pFileIdx) == 2

    fun matches(parentMetaId: String?, s: Int?, e: Int?): Boolean = parentMetaId == metaId && s == season && e == episode

    companion object {
        const val MAX_TRIES = 3

        /** Worth trying after [picked]: plays right away, and isn't the same release again. */
        fun fallbacks(picked: StreamItem, candidates: List<StreamItem>): List<StreamItem> =
            startsNow(candidates).filter { it != picked }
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
    class NoMatch(val sources: List<Source>) : PartyJoinView
    class Source(val name: String, val detail: String, val onPick: () -> Unit)
}

/** "4K" and "2160p" are the same thing; anything unknown stays unknown. */
internal fun partyQuality(label: String?): String? = when (label) {
    "4K", "2160p" -> "2160p"
    "1440p", "1080p", "720p", "480p" -> label
    else -> null
}
