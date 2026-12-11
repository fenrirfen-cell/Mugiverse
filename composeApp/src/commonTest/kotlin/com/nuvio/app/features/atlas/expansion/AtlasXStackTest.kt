package com.nuvio.app.features.atlas.expansion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Back navigation of the Atlas expansion pages (owner's recordings: Back used to jump to the start / to Cinema). */
class AtlasXStackTest {

    @Test fun backReturnsToThePreviousPageNotTheStart() {
        val s = AtlasXStack<String>()
        s.push("universe"); s.push("memory")
        assertEquals("memory", s.top)
        assertFalse(s.pop())
        assertEquals("universe", s.top)
        assertFalse(s.pop())
        assertNull(s.top)
        assertFalse(s.pop()) // empty: nothing happens
    }

    @Test fun pagesTheLibraryOpenedReturnToTheLibrary() {
        val s = AtlasXStack<String>()
        s.pushFromLibrary("franchise")
        s.push("universe")
        assertFalse(s.pop()) // back to Complete Franchise
        assertTrue(s.pop()) // backing out of what the Library opened: return to the Library
        assertNull(s.top)
    }

    @Test fun cinemaPagesNeverSendYouToTheLibrary() {
        val s = AtlasXStack<String>()
        s.push("memory")
        assertFalse(s.pop())
    }

    @Test fun aLibraryStartClearsOldCinemaPages() {
        val s = AtlasXStack<String>()
        s.push("old")
        s.pushFromLibrary("radar")
        assertEquals(1, s.size)
        assertTrue(s.pop())
    }

    @Test fun detailsTicketFiresOnlyAfterThePageWasShown() {
        val s = AtlasXStack<String>()
        s.armDetailsTicket()
        assertFalse(s.consumeDetailsTicket()) // tabs on top before the details page opened: stay
        s.detailsShown()
        assertTrue(s.consumeDetailsTicket()) // details closed: back to the Library
        assertFalse(s.consumeDetailsTicket()) // once only
    }

    @Test fun noTicketNoReturn() {
        val s = AtlasXStack<String>()
        s.detailsShown()
        assertFalse(s.consumeDetailsTicket())
    }

    /** "Open" on the title the details page already shows closes the pages onto it (owner's Universe report). */
    @Test fun openingTheSameTitleClosesThePagesOntoIt() {
        val nav = AtlasXNav
        assertTrue(nav.isSameTitle("tt22248376", "Frieren: Beyond Journey's End", "tt22248376", null))
        assertTrue(nav.isSameTitle("tmdb:209867", "Frieren: Beyond Journey's End", "tt22248376", "Frieren: Beyond Journey’s End"))
        assertFalse(nav.isSameTitle("tmdb:1", "The Legend of Korra", "tt0417299", "Avatar: The Last Airbender"))
        assertFalse(nav.isSameTitle("tmdb:1", "", "tt1", null))
        nav.open(AtlasXScreen.Universe(AtlasSeed("tmdb:209867", "series", "Frieren", null)))
        nav.open(AtlasXScreen.Memory(AtlasSeed("tmdb:209867", "series", "Frieren", null)))
        nav.closeAll()
        assertNull(nav.screen.value)
        nav.close() // empty: nothing happens
        assertNull(nav.screen.value)
    }

    /** A different title opened from a page hides the pages; showAgain brings back the same page. */
    @Test fun aTitleOpenedFromAPageBringsThePageBack() {
        val nav = AtlasXNav
        nav.open(AtlasXScreen.Universe(AtlasSeed("tt0417299", "series", "Avatar", null)))
        nav.hiddenFor = "tt0417299"
        nav.hideForDetails()
        assertNull(nav.screen.value)
        nav.onDetailsOnTop("tt15239678") // the film opened from Universe: still hidden
        assertNull(nav.screen.value)
        nav.onDetailsOnTop("tt0417299")  // Back: the page it was opened from
        assertTrue(nav.screen.value is AtlasXScreen.Universe)
        assertNull(nav.hiddenFor)
        nav.closeAll()
    }
}
