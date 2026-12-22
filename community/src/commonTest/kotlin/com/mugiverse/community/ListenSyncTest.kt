package com.mugiverse.community

import com.mugiverse.community.audio.ListenSync
import com.mugiverse.community.audio.TvClock
import com.mugiverse.community.audio.TvState
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ListenSyncTest {
    @Test
    fun theQuickestAnswerSetsTheClock() {
        val clock = TvClock()
        clock.add(1_000, 501_300, 1_400) // slow and lopsided: 200 ms wrong
        clock.add(2_000, 502_005, 2_010)
        assertEquals(503_000, clock.nowMs(3_000))
    }

    @Test
    fun theTvsPlaceMovesOnlyWhileItPlays() {
        assertEquals(12_000, TvState(10_000, 500, true).positionAt(2_500))
        assertEquals(13_000, TvState(10_000, 500, true, 1.5f).positionAt(2_500))
        assertEquals(10_000, TvState(10_000, 500, false).positionAt(2_500))
    }

    /** A pretend phone player: jumps cost [seekCost] of silence, and its place reads a few ms unevenly. */
    private fun run(start: Double, seekCost: Long, seconds: Int, jitter: Long = 4, wobble: Double = 1.0): Triple<Double, Int, ListenSync> {
        val sync = ListenSync()
        var position = start
        var rate = 1.0
        var silentUntil = 0L
        var seeks = 0
        var now = 0L
        while (now < seconds * 1_000L) {
            val target = 100_000 + now
            val loading = now < silentUntil
            val seen = position.toLong() + (now / 100 % 3 - 1) * jitter
            when (val s = sync.step(now, target, seen, loading)) {
                is ListenSync.Step.Seek -> { position = s.toMs.toDouble(); silentUntil = now + seekCost; seeks++ }
                is ListenSync.Step.Speed -> rate = s.rate.toDouble()
                ListenSync.Step.None -> {}
            }
            now += 100
            if (now > silentUntil) position += 100 * rate * wobble
        }
        return Triple(position - (100_000 + now), seeks, sync)
    }

    @Test
    fun landsOnThePictureAfterStartingFarAway() {
        val (off, seeks, _) = run(start = 40_000.0, seekCost = 1_500, seconds = 30)
        assertTrue(abs(off) < 25, "off by $off")
        assertTrue(seeks <= 2, "$seeks jumps")
    }

    @Test
    fun aLittleOffIsFixedWithoutAJump() {
        listOf(-250.0, -40.0, 40.0, 300.0).forEach { start ->
            val (off, seeks, _) = run(start = 100_000 + start, seekCost = 1_500, seconds = 20)
            assertTrue(abs(off) < 25, "$start ended at $off")
            assertEquals(0, seeks)
        }
    }

    @Test
    fun staysOnThePictureWhenTheHeadphonesClockDrifts() {
        // 0.02 % is a lot for a sound clock: 1.4 s over a two-hour film
        val (off, seeks, _) = run(start = 100_000.0, seekCost = 1_500, seconds = 3_600, wobble = 1.0002)
        assertTrue(abs(off) < 30, "off by $off")
        assertEquals(0, seeks)
    }

    @Test
    fun followsTheTvsSpeed() {
        val sync = ListenSync()
        assertEquals(ListenSync.Step.Speed(1.5f), sync.step(0, 1_000, 1_000, loading = false, tvSpeed = 1.5f))
        assertEquals(ListenSync.Step.None, sync.step(100, 1_150, 1_150, loading = false, tvSpeed = 1.5f))
    }
}
