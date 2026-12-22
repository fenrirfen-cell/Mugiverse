package com.mugiverse.community

import com.mugiverse.community.model.PartyState
import com.mugiverse.community.party.PartyClock
import com.mugiverse.community.party.PartySocketOpener
import com.mugiverse.community.party.PartySync
import com.mugiverse.community.party.PlayerCommand
import com.mugiverse.community.party.PlayerSnapshot
import com.mugiverse.community.party.SyncDriver
import com.mugiverse.community.party.WatchPartySession
import kotlinx.coroutines.test.TestScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

class WatchPartySyncTest {
    private val playing = PartyState(playing = true, positionMs = 60_000, at = 1_000_000, seq = 5, host = "h")

    @Test
    fun expectedPositionAdvancesOnlyWhilePlaying() {
        assertEquals(70_000, PartySync.expectedPositionMs(playing, 1_010_000))
        assertEquals(60_000, PartySync.expectedPositionMs(playing.copy(playing = false), 1_010_000))
        assertEquals(65_000, PartySync.expectedPositionMs(playing, 1_010_000, durationMs = 65_000))
    }

    @Test
    fun newStateAppliesPlayAndSeeksWhenFarAway() {
        val driver = SyncDriver()
        val commands = driver.step(playing, PlayerSnapshot(positionMs = 10_000, isPlaying = false), 1_000_000, null, null)
        assertEquals(listOf(PlayerCommand.Play, PlayerCommand.SeekTo(60_000)), commands)
        // Same state again: nothing to do while in step.
        assertTrue(driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, 5_000, 5_000).isEmpty())
    }

    @Test
    fun smallDriftNudgesSpeedLargeDriftSeeks() {
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null, null)
        val nudge = driver.step(playing, PlayerSnapshot(60_600, true), 1_000_000, 5_000, 5_000)
        assertEquals(listOf(PlayerCommand.SetSpeed(0.95f)), nudge)
        val seek = driver.step(playing, PlayerSnapshot(63_000, true), 1_000_000, 5_000, 5_000)
        assertEquals(PlayerCommand.SetSpeed(1f), seek.first()) // stop nudging first
        assertEquals(PlayerCommand.SeekTo(60_000), seek.last())
        // Right after a seek, nothing happens until the player has settled.
        assertTrue(driver.step(playing, PlayerSnapshot(63_000, true), 1_000_000, 200, 5_000).isEmpty())
    }

    @Test
    fun viewerWithoutControlCanFallBehindAndRejoin() {
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null, null)
        driver.goBehind()
        assertTrue(driver.step(playing, PlayerSnapshot(50_000, false), 1_000_000, 5_000, 5_000).none { it is PlayerCommand.Play })
        assertTrue(driver.behind)
        driver.rejoin()
        assertEquals(listOf(PlayerCommand.Play, PlayerCommand.SeekTo(60_000)), driver.step(playing, PlayerSnapshot(50_000, false), 1_000_000, 5_000, 5_000))
    }

    @Test
    fun endedPartyPauses() {
        assertEquals(listOf(PlayerCommand.Pause), SyncDriver().step(playing.copy(ended = true), PlayerSnapshot(1, true), 1_000_000, null, null))
    }

    @Test
    fun clockKeepsTheFastestRoundTrip() {
        val time = TestTimeSource()
        val clock = PartyClock(time)
        assertFalse(clock.isSynced)
        val slow = clock.mark()
        time += 400.milliseconds
        clock.addSample(serverMs = 10_000, sentAt = slow)
        assertEquals(10_200, clock.nowMs(0))
        val fast = clock.mark()
        time += 40.milliseconds
        clock.addSample(serverMs = 20_000, sentAt = fast)
        assertEquals(20_020, clock.nowMs(0))
        time += 1_000.milliseconds
        assertEquals(21_020, clock.nowMs(0))
    }

    @Test
    fun sessionReadsServerMessagesAndIgnoresStaleState() {
        val session = WatchPartySession("p1", PartySocketOpener { _, _ -> }, TestScope())
        session.handle("""{"t":"hello","you":"me","state":{"playing":false,"positionMs":0,"at":1,"seq":3,"host":"me"},"presence":[{"id":"me","status":"ready","behindS":0}],"serverMs":1}""")
        assertTrue(session.view.value.isHost)
        assertEquals(1, session.view.value.presence.size)
        session.handle("""{"t":"state","action":"play","state":{"playing":true,"positionMs":5000,"at":2,"seq":4,"host":"me"},"serverMs":2}""")
        assertTrue(session.view.value.state!!.playing)
        session.handle("""{"t":"state","action":"pause","state":{"playing":false,"positionMs":1,"at":1,"seq":2,"host":"me"},"serverMs":3}""")
        assertTrue(session.view.value.state!!.playing) // older seq ignored
        session.handle("""{"type":"changed"}""")
        assertEquals(1, session.view.value.chatVersion)
        session.handle("""{"t":"state","action":"host","state":{"playing":true,"positionMs":5000,"at":2,"seq":5,"host":"other"},"serverMs":4}""")
        assertFalse(session.view.value.canControl)
        session.handle("""{"t":"kicked"}""")
        assertTrue(session.view.value.removed)
        assertNull(session.view.value.behindMs)
        session.handle("not json")
    }

    @Test
    fun theHostIsNeverMovedThePartyFollowsThem() {
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null, null, leads = true)
        assertNull(driver.alignTo)
        // four seconds lost to loading: before, the host jumped ahead and had to load again
        assertTrue(driver.step(playing, PlayerSnapshot(66_000, true, isLoading = true), 1_010_000, 9_000, 9_000, leads = true).isEmpty())
        assertNull(driver.alignTo)
        assertTrue(driver.step(playing, PlayerSnapshot(66_000, true), 1_010_000, 9_000, 9_000, leads = true).isEmpty())
        assertEquals(66_000, driver.alignTo)
        // their own correction comes back: nothing to do
        val moved = playing.copy(positionMs = 66_100, at = 1_010_100, seq = 6, by = "h")
        assertTrue(driver.step(moved, PlayerSnapshot(66_600, true), 1_010_600, 9_000, 9_000, leads = true, mine = true).isEmpty())
        assertTrue(driver.step(moved, PlayerSnapshot(67_100, true), 1_011_100, 9_000, 9_000, leads = true, mine = true).isEmpty())
        assertNull(driver.alignTo)
    }

    @Test
    fun aHostWhoJustJoinedGoesToThePartyInsteadOfDraggingItBack() {
        val driver = SyncDriver()
        val later = playing.copy(positionMs = 600_000)
        assertEquals(PlayerCommand.SeekTo(600_000), driver.step(later, PlayerSnapshot(5_000, true), 1_000_000, null, null, leads = true, mine = true).last())
        assertEquals(listOf<PlayerCommand>(PlayerCommand.SeekTo(604_000)), driver.step(later, PlayerSnapshot(6_000, true), 1_004_000, 4_000, 4_000, leads = true, mine = true))
        assertNull(driver.alignTo)
    }

    @Test
    fun othersJumpAheadByTheirOwnLoadingTime() {
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null, null)
        assertEquals(listOf<PlayerCommand>(PlayerCommand.SeekTo(72_500)), driver.step(playing, PlayerSnapshot(60_000, true), 1_010_000, 9_000, 9_000, seekLeadMs = 2_500))
    }

    @Test
    fun jumpsWhenChangingTheSpeedDoesNotHelp() {
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null, null)
        assertEquals(listOf<PlayerCommand>(PlayerCommand.SetSpeed(1.05f)), driver.step(playing, PlayerSnapshot(59_000, true), 1_000_000, 9_000, 9_000))
        val later = (1..PartySync.NUDGE_TRIES).map { driver.step(playing, PlayerSnapshot(59_000, true), 1_000_000, 9_000, 9_000) }
        assertTrue(later.dropLast(1).all { it.isEmpty() })
        assertEquals(listOf(PlayerCommand.SetSpeed(1f), PlayerCommand.SeekTo(60_000)), later.last())
    }

    @Test
    fun someoneJoiningKnowsWhereToStartAndWhatToLookFor() {
        val session = WatchPartySession("p1", PartySocketOpener { _, _ -> }, TestScope())
        assertNull(session.positionNow())
        assertNull(session.hostQuality())
        assertEquals("unknown", session.myVersion())
        session.handle("""{"t":"hello","you":"me","state":{"playing":false,"positionMs":724000,"at":1,"seq":3,"host":"h"},"presence":[{"id":"h","status":"playing","behindS":0,"quality":"1080p"},{"id":"me","status":"playing","behindS":0,"version":"different"}],"serverMs":1}""")
        assertEquals(724_000, session.positionNow())
        assertEquals("1080p", session.hostQuality())
        assertEquals("different", session.myVersion())
    }
}
