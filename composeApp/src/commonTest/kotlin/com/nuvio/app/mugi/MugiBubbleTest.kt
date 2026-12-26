package com.nuvio.app.mugi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MugiBubbleTest {
    @Test
    fun theSpotIsKeptAndNonsenseIsNot() {
        assertEquals(MugiBubble.Spot(0.25f, 0.5f), MugiBubble.read("0.25 0.5"))
        listOf(null, "", "x y", "0.5", "2 0.5", "0.1 0.2 0.3").forEach { assertEquals(MugiBubble.first, MugiBubble.read(it)) }
    }

    private fun plan(y: Float, count: Int = 4, x: Float = 350f) = MugiBubble.plan(count, x, y, width = 412f, height = 600f, size = 50f, step = 62f, column = 160f)

    @Test
    fun halfGoAboveAndHalfBelow() {
        val p = plan(200f)
        assertEquals(2, p.above)
        assertTrue(p.left)
        assertEquals(listOf(76f, 138f, 262f, 324f), (0..3).map(p::iconY))
        assertEquals(listOf(3, 4), listOf(plan(250f, 6).above, plan(280f, 8).above))
        assertFalse(plan(200f, x = 12f).left)
    }

    @Test
    fun whatDoesNotFitGoesToTheOtherSide() {
        val top = plan(70f)
        assertEquals(1, top.above)
        assertEquals(listOf(8f, 132f, 194f, 256f), (0..3).map(top::iconY))
        assertEquals(0, plan(10f).above)
        assertEquals(4, plan(545f).above)
        // every world stays on the screen, wherever the bubble is
        (0..550 step 5).forEach { y -> val p = plan(y.toFloat()); (0..3).forEach { assertTrue(p.iconY(it) >= 0f && p.iconY(it) + 50f <= 600f, "$y") } }
    }

    @Test
    fun tooManyForOneColumn() {
        val p = plan(280f, 10)
        assertEquals(350f, p.iconX(7))
        assertEquals(190f, p.iconX(8))
        assertEquals(p.iconY(0), p.iconY(8))
    }

    @Test
    fun theFingerFindsTheIconAndItsName() {
        val p = plan(200f)
        assertEquals(1, p.at(375f, 150f, 4))
        assertEquals(2, p.at(260f, 280f, 4))
        assertNull(p.at(100f, 150f, 4))
        // on the bubble itself, and past the last world
        assertNull(p.at(375f, 225f, 4))
        assertNull(p.at(375f, 420f, 4))
    }
}
