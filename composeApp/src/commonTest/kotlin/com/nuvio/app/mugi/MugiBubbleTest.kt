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

    @Test
    fun yourWorldIsNearest() {
        assertEquals(listOf(MugiWorld.SHORTS, MugiWorld.TUBE, MugiWorld.READ, MugiWorld.WATCH), MugiBubble.order(MugiWorld.entries, MugiWorld.SHORTS))
        assertEquals(listOf(MugiWorld.WATCH), MugiBubble.order(listOf(MugiWorld.WATCH), MugiWorld.TUBE))
    }

    @Test
    fun itOpensToWhereThereIsRoom() {
        val low = MugiBubble.plan(x = 350f, y = 500f, width = 412f, height = 600f, size = 50f, step = 62f, column = 160f)
        assertTrue(low.up && low.left)
        assertEquals(8, low.rows)
        assertEquals(438f, low.iconY(0))
        assertEquals(350f, low.iconX(7))
        // a ninth world starts a second column on the inner side
        assertEquals(190f, low.iconX(8))
        assertEquals(438f, low.iconY(8))
        val high = MugiBubble.plan(12f, 40f, 412f, 600f, 50f, 62f, 160f)
        assertFalse(high.up || high.left)
        assertEquals(102f, high.iconY(0))
    }

    @Test
    fun theFingerFindsTheIconAndItsName() {
        val p = MugiBubble.plan(350f, 500f, 412f, 600f, 50f, 62f, 160f)
        assertEquals(0, p.at(375f, 460f, 4))
        assertEquals(1, p.at(260f, 400f, 4))
        assertNull(p.at(100f, 460f, 4))
        // on the bubble itself, and past the last world
        assertNull(p.at(375f, 525f, 4))
        assertNull(p.at(375f, 200f, 4))
    }
}
