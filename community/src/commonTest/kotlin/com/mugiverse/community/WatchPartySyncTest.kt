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
        val commands = driver.step(playing, PlayerSnapshot(positionMs = 10_000, isPlaying = false), 1_000_000, null)
        assertEquals(listOf(PlayerCommand.Play, PlayerCommand.SeekTo(60_000)), commands)
        // Same state again: nothing to do while in step.
        assertTrue(driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, 5_000).isEmpty())
    }

    /** The app looks four times a second; [off] is how far this video is from the party. */
    private fun SyncDriver.looks(from: Long, off: Long, times: Int = PartySync.MEASURES, leads: Boolean = false, lead: Long = 0L): List<PlayerCommand> =
        (0 until times).flatMap { step(playing, PlayerSnapshot(60_000 + from + it * 250 + off, true), 1_000_000 + from + it * 250, 5_000, leads = leads, seekLeadMs = lead) }

    @Test
    fun smallGapsGetASlightlyOtherSpeedForExactlyAsLongAsNeeded() {
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null)
        assertTrue(driver.looks(250, 50).isEmpty()) // together: left alone
        driver.reset()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null)
        assertEquals(listOf<PlayerCommand>(PlayerCommand.SetSpeed(0.96f)), driver.looks(250, 100))
        // 100 ms at 4 % takes 2.5 s
        assertTrue(driver.step(playing, PlayerSnapshot(62_900, true), 1_002_900, 9_000).isEmpty())
        assertEquals(listOf<PlayerCommand>(PlayerCommand.SetSpeed(1f)), driver.step(playing, PlayerSnapshot(63_000, true), 1_003_000, 9_000))
        // one odd measurement changes nothing
        val d = SyncDriver()
        d.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null)
        d.looks(250, 0, 4)
        assertTrue(d.looks(1_250, 400, 1).isEmpty())
    }

    @Test
    fun bigGapsJump() {
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null)
        assertEquals(listOf<PlayerCommand>(PlayerCommand.SeekTo(60_500)), driver.looks(250, 3_000, 2))
        // Right after a seek, nothing happens until the player has settled.
        assertTrue((1..9).all { driver.step(playing, PlayerSnapshot(63_500 + it * 100L, true), 1_000_500 + it * 100L, it * 100L).isEmpty() })
    }

    @Test
    fun onPauseEveryoneStandsOnTheSamePicture() {
        val paused = playing.copy(playing = false, seq = 6)
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null)
        assertEquals(listOf(PlayerCommand.Pause, PlayerCommand.SeekTo(60_000)), driver.step(paused, PlayerSnapshot(60_120, true), 1_000_100, null))
        // a video that can only stop near it isn't moved again and again
        assertTrue((1..20).all { driver.step(paused, PlayerSnapshot(60_090, false), 1_000_100 + it * 250L, 2_000L + it * 250).isEmpty() })
        assertEquals(listOf<PlayerCommand>(PlayerCommand.SeekTo(60_000)), driver.step(paused, PlayerSnapshot(61_000, false), 1_009_000, 9_000))
    }

    @Test
    fun viewerWithoutControlCanFallBehindAndRejoin() {
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null)
        driver.goBehind()
        assertTrue(driver.step(playing, PlayerSnapshot(50_000, false), 1_000_000, 5_000).none { it is PlayerCommand.Play })
        assertTrue(driver.behind)
        driver.rejoin()
        assertEquals(listOf(PlayerCommand.Play, PlayerCommand.SeekTo(60_000)), driver.step(playing, PlayerSnapshot(50_000, false), 1_000_000, 5_000))
    }

    @Test
    fun endedPartyPauses() {
        assertEquals(listOf(PlayerCommand.Pause), SyncDriver().step(playing.copy(ended = true), PlayerSnapshot(1, true), 1_000_000, null))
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
    fun theEndOfTheVideoIsLeftAlone() {
        val driver = SyncDriver()
        val end = playing.copy(positionMs = 1_399_000)
        driver.step(end, PlayerSnapshot(1_399_000, true, durationMs = 1_400_000), 1_000_000, null)
        assertTrue((0..40).flatMap { driver.step(end, PlayerSnapshot(1_400_000, false, durationMs = 1_400_000), 1_002_000 + it * 250L, 9_000) }.isEmpty())
    }

    @Test
    fun pausingYourselfDoesNotMoveYourPicture() {
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null, leads = true)
        val paused = playing.copy(playing = false, positionMs = 65_000, seq = 6, by = "h")
        // the video stops a few frames after the tap
        assertTrue((0..12).flatMap { driver.step(paused, PlayerSnapshot(65_090, false), 1_005_000 + it * 250L, 9_000, leads = true, mine = true) }.isEmpty())
    }

    @Test
    fun theHostIsNeverMovedThePartyFollowsThem() {
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null, leads = true)
        assertNull(driver.alignTo)
        // four seconds lost to loading: before, the host jumped ahead and had to load again
        assertTrue(driver.step(playing, PlayerSnapshot(66_000, true, isLoading = true), 1_010_000, 9_000, leads = true).isEmpty())
        assertTrue(driver.looks(10_000, -4_000, leads = true).isEmpty())
        assertEquals(67_000, driver.alignTo)
        // their own correction comes back: nothing to do
        val moved = playing.copy(positionMs = 67_000, at = 1_011_000, seq = 6, by = "h")
        assertTrue((0..8).all { driver.step(moved, PlayerSnapshot(67_000 + it * 250L, true), 1_011_000 + it * 250L, 9_000, leads = true, mine = true).isEmpty() })
        assertNull(driver.alignTo)
    }

    @Test
    fun aHostWhoJustJoinedGoesToThePartyInsteadOfDraggingItBack() {
        val driver = SyncDriver()
        val later = playing.copy(positionMs = 600_000)
        assertEquals(PlayerCommand.SeekTo(600_000), driver.step(later, PlayerSnapshot(5_000, true), 1_000_000, null, leads = true, mine = true).last())
        val after = (0..1).flatMap { driver.step(later, PlayerSnapshot(6_000 + it * 250L, true), 1_004_000 + it * 250L, 4_000, leads = true, mine = true) }
        assertEquals(listOf<PlayerCommand>(PlayerCommand.SeekTo(604_250)), after)
        assertNull(driver.alignTo)
    }

    @Test
    fun othersJumpAheadByTheirOwnLoadingTime() {
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null)
        assertEquals(listOf<PlayerCommand>(PlayerCommand.SeekTo(72_750)), driver.looks(10_000, -10_000, 2, lead = 2_500))
    }

    @Test
    fun jumpsWhenChangingTheSpeedDoesNotHelp() {
        val driver = SyncDriver()
        driver.step(playing, PlayerSnapshot(60_000, true), 1_000_000, null)
        val done = driver.looks(250, -400, 200)
        assertEquals(PartySync.NUDGE_TRIES, done.takeWhile { it !is PlayerCommand.SeekTo }.count { it == PlayerCommand.SetSpeed(1.1f) })
        assertTrue(done.any { it is PlayerCommand.SeekTo })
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
