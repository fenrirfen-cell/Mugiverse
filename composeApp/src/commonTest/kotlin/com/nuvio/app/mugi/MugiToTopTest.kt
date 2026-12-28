package com.nuvio.app.mugi

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** "Return to top" shows after a screen and a half, whatever the rows look like (owner, Dec 27: every long page). */
class MugiToTopTest {
    private fun shows(line: Int, offset: Int, rows: List<Int>, screen: Int = 2000) = MugiToTop.far(MugiToTop.scrolled(line, offset, rows, screen), screen)

    @Test fun smallRowsNeedMoreOfThem() {
        assertFalse(shows(5, 0, List(20) { 100 }))
        assertTrue(shows(31, 0, List(20) { 100 }))
    }

    @Test fun bigRowsShowItSooner() {
        assertFalse(shows(2, 0, listOf(700, 700, 700)))
        assertTrue(shows(5, 0, listOf(700, 700, 700)))
    }

    /** A title page is one tall row of episodes: how far into it you are counts. */
    @Test fun insideOneTallRow() {
        assertFalse(shows(0, 1500, listOf(30_000)))
        assertTrue(shows(0, 9000, listOf(30_000)))
        assertFalse(shows(1, 0, listOf(30_000)))
    }

    @Test fun neverAtTheTopOrBeforeThePageIsMeasured() {
        assertFalse(shows(0, 0, listOf(700)))
        assertFalse(shows(9, 0, emptyList()))
        assertFalse(shows(9, 500, listOf(700), screen = 0))
    }
}
