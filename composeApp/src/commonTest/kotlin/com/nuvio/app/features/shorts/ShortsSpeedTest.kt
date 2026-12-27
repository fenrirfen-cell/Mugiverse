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
        assertEquals(ShortsSpeed.Said.Bar(2), ShortsSpeed.read("bar:2"))
        assertEquals(ShortsSpeed.Said.Small, ShortsSpeed.read("small:1"))
        assertEquals(ShortsSpeed.Said.Picked(1.5f), ShortsSpeed.read("pick:1.5"))
        assertEquals(ShortsSpeed.Said.Picked(2f), ShortsSpeed.read("pick:2"))
        listOf(null, "", "bar:3", "bar:", "pick:", "pick:9", "pick:x", "moved:", "moved:x", "moved:99999999", "tap:", "tap:1", "tap:12", "caps:0x", "open:11", "full:2", "https://a.com").forEach { assertNull(ShortsSpeed.read(it), it) }
    }

    @Test fun theSliderKnowsTheTime() {
        assertEquals(ShortsSpeed.Said.Time(43, 120), ShortsSpeed.read("time:43/120"))
        assertEquals(ShortsSpeed.Said.Time(120, 120), ShortsSpeed.read("time:121/120"))
        listOf("time:", "time:4", "time:4/0", "time:-4/9", "time:a/9", "time:1/2/3", "time:1111111111/2222222222").forEach { assertNull(ShortsSpeed.read(it), it) }
        assertEquals(listOf("0:00", "0:43", "2:00", "1:02:05"), listOf(-3, 43, 120, 3725).map(ShortsSpeed::clock))
    }

    @Test fun scriptUsesTheDoor() {
        val s = ShortsSpeed.script("mugi12-3'")
        assertTrue("window['mugi123']" in s)
        assertTrue("PACES=[1,1.25,1.5,2,3]" in s)
        assertFalse("@" in s)
    }

    /** Dec 27: Next went to another show whose page the site had kept, hidden; and the site showed between two episodes. */
    @Test fun nextLeavesHiddenPagesAloneAndTheSiteStaysCovered() {
        val s = ShortsSpeed.script("mugi")
        assertTrue("&&!off(e)" in s)
        assertTrue("if(!full||!v)return;cover(1)" in s)
        assertTrue("asked=false;cover(0)" in s)
        // never over the video itself
        assertTrue("}peek();tellUp(1)" in s)
    }
}
