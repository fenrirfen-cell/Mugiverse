package com.nuvio.app.features.shorts

import kotlin.test.Test
import kotlin.test.assertEquals

class ShortsUpdateTextTest {
    @Test
    fun takesTheShortPointsFromTheNotes() {
        val notes = "## Beta\n\nSome text\n- **One** thing\n* Two\n- `Three`\n- Four\n- Five"
        assertEquals(listOf("One thing", "Two", "Three", "Four"), ShortsUpdateText.points(notes))
        assertEquals(emptyList(), ShortsUpdateText.points("nothing here"))
    }

    @Test
    fun theButtonSaysWhatHappensNext() {
        assertEquals("Update", ShortsUpdateText.button(false, null, ready = false, failed = false))
        assertEquals("42%", ShortsUpdateText.button(true, 0.42f, ready = false, failed = false))
        assertEquals("Install", ShortsUpdateText.button(false, null, ready = true, failed = false))
        assertEquals("Try again", ShortsUpdateText.button(false, null, ready = false, failed = true))
    }
}
