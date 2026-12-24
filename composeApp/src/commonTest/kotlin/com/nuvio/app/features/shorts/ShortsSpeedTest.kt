package com.nuvio.app.features.shorts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShortsSpeedTest {
    @Test fun labels() {
        assertEquals(listOf("1×", "1.25×", "1.5×", "2×", "3×"), ShortsSpeed.speeds.map(ShortsSpeed::label))
    }

    @Test fun readsOnlyItsOwnWords() {
        assertEquals(ShortsSpeed.Said.Hello, ShortsSpeed.read("hi"))
        assertEquals(ShortsSpeed.Said.Tapped(speed = true, skip = false), ShortsSpeed.read("tap:10"))
        assertEquals(ShortsSpeed.Said.Allows(speed = false, skip = true), ShortsSpeed.read("caps:01"))
        assertEquals(ShortsSpeed.Said.Holding(true), ShortsSpeed.read("hold:1"))
        assertEquals(ShortsSpeed.Said.Playing(false), ShortsSpeed.read("play:0"))
        assertEquals(ShortsSpeed.Said.Here(true), ShortsSpeed.read("here:1"))
        assertEquals(ShortsSpeed.Said.Full(true), ShortsSpeed.read("full:1"))
        assertEquals(ShortsSpeed.Said.Moved(-24), ShortsSpeed.read("moved:-24"))
        listOf(null, "", "moved:", "moved:x", "moved:99999999", "tap:", "tap:1", "tap:12", "caps:0x", "open:11", "full:2", "https://a.com").forEach { assertNull(ShortsSpeed.read(it), it) }
    }

    @Test fun stripSnapsToTheNearestSideOrTucksAway() {
        fun drop(left: Boolean, x: Float, y: Float = 100f) = ShortsStrip.drop(left, x, y, 50f, 200f, 400f, 600f, 20f)
        assertEquals(ShortsStrip.Spot(left = false, down = 0.25f, tucked = false), drop(false, 350f))
        assertEquals(true, drop(false, 120f).left)
        assertEquals(false, drop(true, 240f).left)
        assertEquals(ShortsStrip.Spot(left = false, down = 0.25f, tucked = true), drop(false, 372f))
        assertEquals(ShortsStrip.Spot(left = true, down = 1f, tucked = true), drop(true, -25f, 900f))
        // pushed past the other edge: it only changes sides
        assertEquals(ShortsStrip.Spot(left = true, down = 0.25f, tucked = false), drop(false, -30f))
        assertEquals(0.5f, ShortsStrip.drop(true, 0f, 0f, 50f, 200f, 400f, 150f, 20f).down)
    }

    @Test fun scriptUsesTheDoor() {
        val s = ShortsSpeed.script("mugi12-3'")
        assertTrue("window['mugi123']" in s)
        assertFalse("@" in s)
    }
}
