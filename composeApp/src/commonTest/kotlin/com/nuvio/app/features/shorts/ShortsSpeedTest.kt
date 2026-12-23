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
        listOf(null, "", "tap:", "tap:1", "tap:12", "caps:0x", "open:11", "https://a.com").forEach { assertNull(ShortsSpeed.read(it), it) }
    }

    @Test fun scriptUsesTheDoor() {
        val s = ShortsSpeed.script("mugi12-3'")
        assertTrue("window['mugi123']" in s)
        assertFalse("@" in s)
    }
}
