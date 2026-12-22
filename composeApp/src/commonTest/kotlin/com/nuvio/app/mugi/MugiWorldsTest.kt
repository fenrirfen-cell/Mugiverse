package com.nuvio.app.mugi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MugiWorldsTest {
    @Test
    fun threeCardsGoRoundInARing() {
        assertEquals(0f, MugiWorlds.offset(0, 0f, 3))
        assertEquals(1f, MugiWorlds.offset(1, 0f, 3))
        assertEquals(-1f, MugiWorlds.offset(2, 0f, 3))
        assertEquals(2, MugiWorlds.front(-1f, 3))
        assertEquals(0, MugiWorlds.front(3f, 3))
        assertEquals(1f, MugiWorlds.visibility(1f, 3))
        assertEquals(0f, MugiWorlds.visibility(1.5f, 3))
    }

    @Test
    fun twoCardsSitSideBySide() {
        assertEquals(1f, MugiWorlds.offset(1, 0f, 2))
        assertEquals(-1f, MugiWorlds.offset(0, 1f, 2))
        assertEquals(1f, MugiWorlds.visibility(1f, 2))
    }

    @Test
    fun moreWorldsStillFit() {
        for (n in 3..7) for (front in 0 until n) {
            assertEquals(front, MugiWorlds.front(front.toFloat(), n))
            assertEquals(1, (0 until n).count { MugiWorlds.offset(it, front.toFloat(), n) == 0f })
        }
    }

    @Test
    fun withoutShortsOrTheLibraryOnlyCinemaIsLeft() {
        // no Android hooks in tests: Shorts isn't offered
        assertFalse(MugiWorld.SHORTS in MugiWorlds.available(readAvailable = true))
        assertTrue(MugiWorlds.available(readAvailable = false) == listOf(MugiWorld.WATCH))
    }

    @Test
    fun theCardsOpenOnTheWorldYouLeft() {
        MugiWorlds.openDeck(MugiWorld.READ)
        val first = MugiWorlds.deck.value
        assertEquals(MugiWorld.READ, first?.front)
        // opened again before the first set was cleared (the frozen "Read" page of Dec 22): it's a new set of cards
        MugiWorlds.openDeck(MugiWorld.READ)
        assertTrue(first?.id != MugiWorlds.deck.value?.id)
        MugiWorlds.closeDeck()
        assertEquals(null, MugiWorlds.deck.value)
    }

    @Test
    fun crossFadesStartAndEndExactly() {
        assertEquals(0f, MugiWorlds.between(0.1f, 0.2f, 0.75f))
        assertEquals(1f, MugiWorlds.between(1f, 0.2f, 0.75f))
        assertTrue(MugiWorlds.between(0.5f, 0.2f, 0.75f) in 0.4f..0.7f)
    }
}
