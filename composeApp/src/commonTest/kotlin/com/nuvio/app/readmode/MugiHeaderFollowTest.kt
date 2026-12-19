package com.nuvio.app.readmode

import kotlin.test.Test
import androidx.compose.ui.unit.dp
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

    @Test
    fun aLateDisposeKeepsTheNewPageListDriven() {
        // Home → Asian Drama: the new page claims before the old one lets go (r719 emulator return-to-top failure)
        val home = Any(); val drama = Any()
        MugiHeaderScroll.claimListDriven(home)
        MugiHeaderScroll.claimListDriven(drama)
        MugiHeaderScroll.releaseListDriven(home)
        assertEquals(true, MugiHeaderScroll.listDriven)
        MugiHeaderScroll.releaseListDriven(drama)
        assertEquals(false, MugiHeaderScroll.listDriven)
    }

    @Test
    fun aBackgroundHomeTabDoesNotOwnTheHeaderOnMyList() {
        // owner 39547 (Dec 19): Home stays composed behind My List; its claim must not place My List under the header
        val home = Any()
        MugiHeaderScroll.claimListDriven(home)
        MugiHeaderScroll.listPageShown = false
        assertEquals(false, MugiHeaderScroll.listDriven)
        MugiHeaderScroll.listPageShown = true
        assertEquals(true, MugiHeaderScroll.listDriven)
        MugiHeaderScroll.releaseListDriven(home)
    }

    @Test
    fun spotlightArtworkGivesWayOnShortWindows() {
        // room = window - header room - dock - tab (36) - footer (84) - 8, never under 110 dp
        assertEquals(400.dp, spotlightImageMax(800.dp, 172.dp, 100.dp))
        assertEquals(110.dp, spotlightImageMax(400.dp, 172.dp, 100.dp))
    }

    @Test
    fun listStoppedInsideTheHeaderRoomSettlesToTheNearerSide() {
        val room = 400f
        assertEquals(0, MugiHeaderScroll.snapTarget(0, 60, room)) // the r720 "stuck 56–70 dp in" case → fully open
        assertEquals(400, MugiHeaderScroll.snapTarget(0, 260, room)) // mostly away → fully away
        assertEquals(null, MugiHeaderScroll.snapTarget(0, 0, room)) // already open
        assertEquals(null, MugiHeaderScroll.snapTarget(2, 30, room)) // past the header: nothing to do
        // direction wins (r722 emulator: a fast return to the top rested half-open under the slim bar)
        assertEquals(0, MugiHeaderScroll.snapTarget(0, 260, room, towardTop = true))
        assertEquals(400, MugiHeaderScroll.snapTarget(0, 60, room, towardTop = false))
    }

    @Test
    fun slimBarAndHeaderNeverTogether() {
        val f = MugiHeaderScroll::collapseUnderSlim
        assertEquals(-100f, f(-100f, 300f, 56f))   // plenty of header left: follows the list
        assertEquals(-300f, f(-250f, 300f, 56f))   // 50 px left ≤ slim bar: fully away
        assertEquals(-250f, f(-250f, 300f, 0f))    // no slim bar: unchanged
    }
}
