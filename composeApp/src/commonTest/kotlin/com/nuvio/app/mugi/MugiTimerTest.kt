package com.nuvio.app.mugi

import com.nuvio.app.mugi.timer.MugiTimerSky
import com.nuvio.app.mugi.timer.TimerKind
import com.nuvio.app.mugi.timer.TimerPlace
import com.nuvio.app.mugi.timer.TimerState
import com.nuvio.app.mugi.timer.TimerText
import com.nuvio.app.mugi.timer.TimerWheel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MugiTimerTest {
    @Test
    fun countsDownPausesAndCarriesOn() {
        val s = TimerState.timer(600_000, now = 1_000)
        assertEquals("10:00", s.shownAt(1_000))
        assertEquals("7:12", s.shownAt(1_000 + 168_000))
        val p = s.pause(1_000 + 168_000)
        assertEquals("7:12", p.shownAt(999_999_999))
        val r = p.resume(5_000_000)
        assertEquals(5_000_000 + 432_000, r.endsAt)
        assertEquals(0, r.leftAt(9_000_000))
    }

    @Test
    fun moreTimeWorksWhileRunningAndPaused() {
        val s = TimerState.timer(60_000, 0).add(60_000, 30_000)
        assertEquals(90_000, s.leftAt(30_000))
        assertEquals(120_000, s.total)
        val p = TimerState.timer(60_000, 0).pause(30_000).add(60_000, 700_000)
        assertEquals(90_000, p.leftAt(9_000_000))
        assertTrue(TimerState.timer(TimerText.MOST, 0).add(600_000, 0).leftAt(0) <= TimerText.MOST)
    }

    @Test
    fun stopwatchKeepsItsLaps() {
        val s = TimerState.watch(0).lap(80_700).lap(139_630).pause(150_000)
        assertEquals(TimerKind.WATCH, s.kind)
        assertEquals(listOf(80_700L, 58_930L), s.lapTimes())
        assertEquals("2:30", s.shownAt(999_999))
        assertEquals(s, s.lap(160_000))
        assertEquals(151_000, s.resume(1_000_000).countedAt(1_001_000))
    }

    @Test
    fun wordsAndClocks() {
        assertEquals("1:00:05", TimerText.clock(3_605))
        assertEquals("0:01", TimerText.left(1))
        assertEquals("0:00", TimerText.left(0))
        assertEquals("30 minutes", TimerText.words(1_800_000))
        assertEquals("1 hour 1 minute", TimerText.words(3_660_000))
        assertEquals("45 seconds", TimerText.words(45_000))
        assertEquals(".28", TimerText.hundredths(276_280))
    }

    @Test
    fun theSkyFollowsTheClock() {
        assertEquals(MugiTimerSky.Day, MugiTimerSky.at(12f))
        assertEquals(MugiTimerSky.Night, MugiTimerSky.at(23.5f))
        assertEquals(MugiTimerSky.Night, MugiTimerSky.at(2f))
        assertEquals(MugiTimerSky.Morning, MugiTimerSky.at(7f))
        assertEquals(MugiTimerSky.Sunset, MugiTimerSky.at(18.5f))
        assertTrue(MugiTimerSky.at(20f).stars in 0.4f..0.6f)
        assertTrue(MugiTimerSky.isNight(21f)); assertFalse(MugiTimerSky.isNight(6f))
    }

    @Test
    fun theButtonStartsLowForReadingAndHighForWatching() {
        assertEquals(0.75f, TimerPlace.start(reading = true, room = 800f, menu = 200f, top = 80f))
        assertEquals(0.1f, TimerPlace.start(reading = false, room = 800f, menu = 200f, top = 80f))
        assertTrue(TimerPlace.right(300f, 60f, 400f)); assertFalse(TimerPlace.right(20f, 60f, 400f))
    }

    @Test
    fun theWheelNeverGetsTallerThanItsRoom() {
        for (room in listOf(90f, 177f, 236f, 299f, 300f, 700f)) {
            val rows = TimerWheel.rows(room, 60f)
            assertTrue(rows % 2 == 1)
            assertTrue(rows * TimerWheel.row(room, 60f) <= room + 0.01f, "room $room")
        }
        assertEquals(3, TimerWheel.rows(236f, 60f))
        assertEquals(5, TimerWheel.rows(300f, 60f))
    }
}
