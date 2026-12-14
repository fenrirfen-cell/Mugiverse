package com.nuvio.app.mugi

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Owner decision (Dec 14 17:56 ET): the drawn dock compacts, tap cells never move. */
class MugiFoldGeometryTest {
    private fun near(a: Float, b: Float) = assertTrue(abs(a - b) < 0.01f, "$a != $b")

    @Test
    fun fullSizeHasNoOffset() {
        repeat(4) { near(MugiFold.cellTranslationX(it, 4, 400f, MugiFold.islandScale(0f), MugiFold.islandShift(0f, 56f)), 0f) }
    }

    @Test
    fun compactContentLandsInsideCompactGlass() {
        val w = 400f
        val s = MugiFold.islandScale(1f)
        val shift = MugiFold.islandShift(1f, 56f)
        repeat(4) { i ->
            val cx = (i + 0.5f) * w / 4
            val drawn = cx + MugiFold.cellTranslationX(i, 4, w, s, shift)
            // the compact glass spans [shift, shift + w*s]
            assertTrue(drawn > shift && drawn < shift + w * s)
            near(drawn, shift + cx * s)
        }
    }

    @Test
    fun compactScales() {
        assertEquals(MugiFold.CircleCompact, MugiFold.circleScale(1f))
        assertEquals(MugiFold.IslandCompact, MugiFold.islandScale(1f))
    }
}
