package com.mugiverse.community.party

import com.mugiverse.community.model.PartyState
import kotlin.math.abs
import kotlin.time.TimeMark
import kotlin.time.TimeSource

// Playback synchronization for Community Watch Party.
//
// Adapted from the existing MugiVerse/Nuvio party code (composeApp features/party: PartySync.kt
// and PartyClock.kt, GPL-3.0 like the rest of this repository). The drift thresholds, the gentle
// speed "nudge" and the seek fallback are the same; the state now comes from the Community
// server (server-authoritative) instead of the Nuvio party service, and nothing about the
// stream, its source or the participant's profile is ever sent.

/** What the app's player reports. Positions are local only; only rounded gaps reach others. */
data class PlayerSnapshot(
    val positionMs: Long,
    val isPlaying: Boolean,
    val isLoading: Boolean = false,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    /**
     * Opaque local key of the source playing right now (for example a hash the app makes of the
     * stream it opened). Never sent. Sync runs only while it matches the source that was checked.
     */
    val sourceKey: String? = null,
    /** "1080p" and so on, when the source says so: friends' phones look for the same quality. */
    val quality: String? = null,
    /** Scrambled marks of the exact file and of its release, so friends' phones can find the very same one. Never its name, size or link. */
    val copy: List<String> = emptyList(),
    val family: String? = null,
)

/** What the sync engine asks the player to do. */
sealed interface PlayerCommand {
    data object Play : PlayerCommand
    data object Pause : PlayerCommand
    data class SeekTo(val positionMs: Long) : PlayerCommand
    data class SetSpeed(val rate: Float) : PlayerCommand
}

/**
 * The host app's player, implemented by the app (the main MugiVerse player). Each participant
 * plays the title from their own authorized source; Watch Party never asks for or shares it.
 */
interface WatchPartyPlayer {
    fun snapshot(): PlayerSnapshot
    /** The sound the video plays, from the video itself (never a microphone), with the video's own time; null = stop. */
    fun listen(ear: SoundEar?) = Unit
    fun apply(command: PlayerCommand)
}

object PartySync {
    /** Closer than this is together: nobody hears or sees it, and correcting all the time would be noticed. */
    const val NUDGE_FROM_MS = 60L
    /** Further off than this: jump. Up to here a slightly different speed gets there without a break. */
    const val SEEK_THRESHOLD_MS = 700L
    /** Measurements that count together, so one odd one changes nothing. */
    const val MEASURES = 5
    /** Right after a play, a jump or a new place: fewer, to be together sooner. */
    const val MEASURES_FIRST = 2
    /** On pause everyone stands on the same picture. */
    const val PAUSED_EXACT_MS = 30L
    /** Still this far off after that: a few more tries, then leave it. */
    const val PAUSED_NEAR_MS = 150L
    const val PAUSED_TOLERANCE_MS = 500L
    const val REJOIN_GAP_MS = 2_000L
    const val SEEK_SETTLE_MS = 1_500L
    /** The host is this far from the party's clock: the clock moves, not the host. */
    const val HOST_ALIGN_MS = 40L
    /** Further than this the host isn't "a bit behind": they just joined, or opened another part of the video. */
    const val HOST_ALIGN_MAX_MS = 30_000L
    /** Speed changes in a row that didn't help: some players or sound systems can't, so jump instead. */
    const val NUDGE_TRIES = 3
    const val MAX_SEEK_LEAD_MS = 5_000L

    fun expectedPositionMs(state: PartyState, serverNowMs: Long, durationMs: Long = 0L): Long {
        val position = if (!state.playing) state.positionMs else state.positionMs + ((serverNowMs - state.at).coerceAtLeast(0L) * state.rate).toLong()
        val clamped = position.coerceAtLeast(0L)
        return if (durationMs > 0L) clamped.coerceAtMost(durationMs) else clamped
    }

    /** How much faster or slower, for a gap of [offMs]: a voice keeps its pitch, and it lasts a few seconds at most. */
    fun nudgeFor(offMs: Long): Float = if (abs(offMs) > 200L) 0.1f else 0.04f
}

/** Estimates the server clock from round trips (keeps the sample with the shortest round trip). */
class PartyClock(private val timeSource: TimeSource = TimeSource.Monotonic) {
    private var anchorServerMs: Long? = null
    private var anchorMark: TimeMark? = null
    private var bestRoundTripMs = Long.MAX_VALUE

    val isSynced: Boolean get() = anchorServerMs != null

    /** About how long a message takes to the server. */
    val oneWayMs: Long get() = if (isSynced) (bestRoundTripMs / 2).coerceIn(0L, 1_000L) else 0L

    fun mark(): TimeMark = timeSource.markNow()

    /** Server time now; falls back to the last value the server sent when not synced yet. */
    fun nowMs(fallback: Long): Long {
        val server = anchorServerMs ?: return fallback
        val mark = anchorMark ?: return fallback
        return server + mark.elapsedNow().inWholeMilliseconds
    }

    fun addSample(serverMs: Long, sentAt: TimeMark) {
        val roundTripMs = sentAt.elapsedNow().inWholeMilliseconds.coerceAtLeast(0L)
        val mark = anchorMark
        val server = anchorServerMs
        if (mark != null && server != null) {
            val age = mark.elapsedNow().inWholeMilliseconds
            // the two clocks drift apart a little (about 0.1 s in 20 minutes), so an old good answer slowly counts less
            val apart = abs(serverMs + roundTripMs / 2 - (server + age))
            val changed = apart > roundTripMs / 2 + bestRoundTripMs / 2 + 100L
            if (!changed && roundTripMs > bestRoundTripMs + age / 10_000L) return
        }
        bestRoundTripMs = roundTripMs
        anchorServerMs = serverMs + roundTripMs / 2
        anchorMark = timeSource.markNow()
    }

    /** After a reconnect, network conditions may differ: start measuring again. */
    fun reset() {
        anchorServerMs = null
        anchorMark = null
        bestRoundTripMs = Long.MAX_VALUE
    }
}

/**
 * Turns the party state and the local player into player commands. Deterministic: the caller
 * passes the server time and how long ago the last seek happened, so it's easy to test.
 *
 * "Behind" mode: a participant who isn't allowed to control can still pause for themselves; the
 * party carries on and they see "Behind by N s · Rejoin".
 *
 * The host leads (owner's report, Dec 22: the host lagged behind): when the host's video had to load, the party's clock ran
 * on without them, and every jump to catch up had to load again. Now the host is never moved for being a little off;
 * [alignTo] says where the party's clock should go instead, and everyone else follows it.
 */
class SyncDriver {
    private var lastSeq: Long? = null
    private var nudging: Float? = null
    /** Server time when the speed change has done its work. */
    private var nudgeUntil = 0L
    private val recent = ArrayDeque<Long>()
    private var quietUntil = 0L
    private var fresh = true
    /** The paused state this video was already put on the exact picture for. */
    private var pausedAt: Long? = null
    private var pausedTries = 0
    var behind: Boolean = false
        private set
    /** After [step], host only: the party's position should become this. */
    var alignTo: Long? = null
        private set
    private var nudges = 0
    private var nudgedFrom = 0L

    /** Currently nudging the speed or settling after a correction seek. */
    val correcting: Boolean get() = nudging != null

    /** Manual timing adjustment (e.g. a version with a longer intro): added to the party position. */
    var offsetMs: Long = 0L

    fun reset() {
        lastSeq = null
        nudging = null
        recent.clear()
        quietUntil = 0L
        pausedAt = null
        nudges = 0
        behind = false
    }

    /** A participant without control paused (or seeked back) themselves. */
    fun goBehind() {
        behind = true
    }

    fun rejoin() {
        behind = false
        lastSeq = null
    }

    /**
     * One step, about four a second. [msSinceSeek] is the time since the engine's last seek (null = none yet). [leads] = this is the host; [mine] = the newest change was made
     * here; [seekLeadMs] = how long this person's video takes to start again after a jump.
     */
    fun step(
        state: PartyState, player: PlayerSnapshot, serverNowMs: Long, msSinceSeek: Long?,
        leads: Boolean = false, mine: Boolean = false, seekLeadMs: Long = 0L,
    ): List<PlayerCommand> {
        alignTo = null
        if (state.ended) return listOf(PlayerCommand.Pause)
        val expected = (PartySync.expectedPositionMs(state, serverNowMs, player.durationMs) + offsetMs).coerceAtLeast(0L)
            .let { if (player.durationMs > 0L) it.coerceAtMost(player.durationMs) else it }
        // a jump lands where the party will be once the video plays again
        val jump = if (state.playing) expected + seekLeadMs else expected
        val out = mutableListOf<PlayerCommand>()
        if (behind) {
            val gap = expected - player.positionMs
            if (state.playing && player.isPlaying && gap in -PartySync.REJOIN_GAP_MS..PartySync.REJOIN_GAP_MS) behind = false else return clearNudge(state, out)
        }
        if (state.seq != lastSeq) {
            val first = lastSeq == null
            lastSeq = state.seq
            pausedTries = 0
            recent.clear()
            fresh = true
            if (nudging != null && state.playing) {
                // the party moved a little: the old speed change was for the old place
                clearNudge(state, out)
                quietUntil = 0L
            }
            // your own play, pause or jump: the video is already there
            if (mine && !first) {
                pausedAt = state.seq // you paused it here: your own picture stays where it is
                return clearNudge(state, out)
            }
            if (!state.playing) clearNudge(state, out)
            out += if (state.playing) PlayerCommand.Play else PlayerCommand.Pause
            val far = abs(player.positionMs - expected)
            if (state.playing && far > PartySync.SEEK_THRESHOLD_MS) {
                clearNudge(state, out)
                out += PlayerCommand.SeekTo(jump)
            } else if (!state.playing && far > PartySync.PAUSED_EXACT_MS) {
                pausedAt = state.seq
                out += PlayerCommand.SeekTo(expected)
            }
            if (nudging == null && abs(player.speed - state.rate) > 0.01f && out.none { it is PlayerCommand.SetSpeed }) out += PlayerCommand.SetSpeed(state.rate)
            return out
        }
        if (player.isLoading) {
            recent.clear()
            return clearNudge(state, out)
        }
        // the end of the video: nothing to correct, and pressing play there could start it over
        if (state.playing && player.durationMs > 0L && expected >= player.durationMs - 300L && player.positionMs >= player.durationMs - 2_000L) {
            recent.clear()
            return clearNudge(state, out)
        }
        if (player.isPlaying != state.playing) {
            recent.clear()
            out += if (state.playing) PlayerCommand.Play else PlayerCommand.Pause
            return out
        }
        val settled = (msSinceSeek == null || msSinceSeek > PartySync.SEEK_SETTLE_MS) && (serverNowMs >= quietUntil || quietUntil - serverNowMs > 5_000L)
        if (!state.playing) {
            val far = abs(player.positionMs - expected)
            // once to the exact picture (some videos can only stop near it); after that only when really off
            val again = far > PartySync.PAUSED_TOLERANCE_MS || far > PartySync.PAUSED_NEAR_MS && pausedTries < 3
            if (settled && (again || far > PartySync.PAUSED_EXACT_MS && pausedAt != state.seq)) {
                pausedAt = state.seq
                pausedTries++
                clearNudge(state, out)
                out += PlayerCommand.SeekTo(expected)
            }
            return out
        }
        nudging?.let {
            // the end is known: exactly as long as the gap needs (the clock can move after a reconnect)
            if (serverNowMs < nudgeUntil && nudgeUntil - serverNowMs < 20_000L) return out
            clearNudge(state, out)
            quietUntil = serverNowMs + 400L
            return out
        }
        if (!settled) return out
        recent.addLast(player.positionMs - expected)
        if (recent.size < if (fresh) PartySync.MEASURES_FIRST else PartySync.MEASURES) return out
        fresh = false
        if (recent.size > PartySync.MEASURES) recent.removeFirst()
        val off = if (recent.size < 3) recent.minBy { abs(it) } else recent.sorted()[recent.size / 2]
        val distance = abs(off)
        if (leads && distance <= PartySync.HOST_ALIGN_MAX_MS) {
            nudges = 0
            if (distance > PartySync.HOST_ALIGN_MS) alignTo = (expected + off - offsetMs).coerceAtLeast(0L)
            return out
        }
        if (distance < PartySync.NUDGE_FROM_MS) {
            nudges = 0
            return out
        }
        // a speed change that brings nothing, a few times in a row: this player can't
        if (nudges > 0 && distance > nudgedFrom / 2) nudges++ else nudges = 1
        nudgedFrom = distance
        if (distance > PartySync.SEEK_THRESHOLD_MS || nudges > PartySync.NUDGE_TRIES && distance > 150L) {
            nudges = 0
            recent.clear()
            quietUntil = serverNowMs + 600L
            out += PlayerCommand.SeekTo(if (player.durationMs > 0L) jump.coerceAtMost(player.durationMs) else jump)
            return out
        }
        val by = PartySync.nudgeFor(off)
        val rate = state.rate * if (off > 0L) 1f - by else 1f + by
        nudging = rate
        nudgeUntil = serverNowMs + (distance / (by * state.rate)).toLong()
        recent.clear()
        out += PlayerCommand.SetSpeed(rate)
        return out
    }

    private fun clearNudge(state: PartyState, out: MutableList<PlayerCommand>): MutableList<PlayerCommand> {
        if (nudging != null) {
            nudging = null
            out += PlayerCommand.SetSpeed(state.rate)
        }
        return out
    }
}
