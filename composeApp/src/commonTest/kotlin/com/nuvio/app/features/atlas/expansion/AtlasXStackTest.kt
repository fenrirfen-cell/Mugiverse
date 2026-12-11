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

    /** "Open" on the page you're already on (same route, same composition): Back to that depth shows Universe again. */
    @Test fun backToTheDepthATitleWasOpenedFromShowsThePageAgain() {
        val nav = AtlasXNav
        nav.open(AtlasXScreen.Universe(AtlasSeed("tmdb:209867", "series", "Frieren", null)))
        nav.openedFromDepth(3)
        nav.hideForDetails()
        assertNull(nav.screen.value)
        assertFalse(nav.returnedTo(4)) // the title opened above
        assertTrue(nav.returnedTo(3))  // Back: the page it was opened from
        nav.showAgain()
        assertTrue(nav.screen.value is AtlasXScreen.Universe)
        assertFalse(nav.returnedTo(3)) // once
        assertFalse(nav.returnedTo(-1)) // the tabs never use it
        nav.close()
    }
}
