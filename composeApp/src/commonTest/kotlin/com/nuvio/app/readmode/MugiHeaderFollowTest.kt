package com.nuvio.app.readmode

import kotlin.test.Test
import kotlin.test.assertEquals

class MugiHeaderFollowTest {
    @Test
    fun headerFollowsTheListExactly() {
        val f = MugiHeaderScroll::headerOffsetFor
        assertEquals(0f, f(0, 0, 300f))          // at the top: fully shown
        assertEquals(-120f, f(0, 120, 300f))     // moves 1:1 with the list
        assertEquals(-300f, f(0, 900, 300f))     // never further than its range
        assertEquals(-300f, f(3, 0, 300f))       // past the first item: away
        assertEquals(0f, f(5, 40, 0f))           // no range: never moves
    }

    @Test
    fun scrollingBackUpReturnsTheSameWay() {
        // the same list position always gives the same header position (no drift, no animation at the top)
        val down = (0..300 step 30).map { MugiHeaderScroll.headerOffsetFor(0, it, 250f) }
        val up = (300 downTo 0 step 30).map { MugiHeaderScroll.headerOffsetFor(0, it, 250f) }.reversed()
        assertEquals(down, up)
    }
}
