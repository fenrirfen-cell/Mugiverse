package com.nuvio.app.features.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Each row opens with something the page doesn't already lead with (owner, Dec 27). */
class FreshLeadsTest {
    private fun FreshLeads.put(title: String, vararg names: String, keep: Boolean = false) = order(title, title, names.toList(), keep) { RowTitle(emptySet(), it, null, null) }

    @Test fun aShowThatLeadsAnotherRowMovesBackAndNothingIsLost() {
        val page = FreshLeads()
        assertEquals(listOf("Squid", "Goblin", "Beauty", "Vagabond"), page.put("Good first K-dramas", "Squid", "Goblin", "Beauty", "Vagabond"))
        assertEquals(listOf("Signal", "Taxi", "Mouse", "Squid", "Voice"), page.put("Crime & mystery", "Squid", "Signal", "Taxi", "Mouse", "Voice"))
    }

    @Test fun rowsInOrderKeepItAndOthersMakeWay() {
        val page = FreshLeads()
        assertEquals(listOf("A", "B", "C", "D"), page.put("Released today", "A", "B", "C", "D"))
        assertEquals(listOf("A", "B", "C", "D"), page.put("Top rated", "A", "B", "C", "D"))
        assertEquals(listOf("A", "B", "C", "D"), page.put("Numbered", "A", "B", "C", "D", keep = true))
        assertEquals(listOf("D", "E", "F", "A", "B", "C"), page.put("Airing now", "A", "B", "C", "D", "E", "F"))
    }

    /** A row above that loads later never shuffles the one you're looking at. */
    @Test fun aSettledRowStays() {
        val page = FreshLeads()
        val first = page.put("Romance", "A", "B", "C", "D", "E")
        assertEquals(listOf("D", "E", "F", "A", "B", "C"), page.put("Late row above", "A", "B", "C", "D", "E", "F"))
        assertEquals(first, page.put("Romance", "A", "B", "C", "D", "E"))
    }

    @Test fun withTooLittleNewItFillsUpInItsOwnOrder() {
        val page = FreshLeads()
        page.put("One", "A", "B", "C", "X")
        assertEquals(listOf("D", "A", "B", "C"), page.put("Two", "A", "B", "C", "D"))
        assertEquals(listOf("A", "B"), page.put("Short", "A", "B"))
        assertEquals(emptyList(), page.put("Empty"))
    }

    /** A new lead comes from the row's first dozen, not from its end. */
    @Test fun itDoesNotReachFarDown() {
        val page = FreshLeads()
        val names = (1..20).map { "S$it" }
        (0..3).forEach { i -> page.put("Row $i", *names.drop(i * 3).take(4).toTypedArray()) }
        assertEquals(names, page.put("Last", *names.toTypedArray()))
    }

    @Test fun namesThatMeanAnOrder() {
        listOf("MyDramaList - Top KDramas All Time", "DEL Kdrama Series (All Newest)", "K-dramas - Latest", "Coming soon").forEach { assertTrue(FreshLeads.inOrder(it), it) }
        listOf("DEL Kdrama Series (Netflix/Viu)", "Romance", "Crime & mystery", "Popular", "Newsroom dramas").forEach { assertFalse(FreshLeads.inOrder(it), it) }
    }

    /** A plugin's Top 10 is made from its first row, so that row opens with number 4. */
    @Test fun aPluginsFirstRowDoesNotRepeatItsTopTen() {
        val page = FreshLeads()
        assertEquals(listOf("A", "B", "C", "D"), page.put("Top 10 today", "A", "B", "C", "D", keep = true))
        assertEquals(listOf("D", "E", "F", "A", "B", "C"), page.put("Kdrama", "A", "B", "C", "D", "E", "F"))
    }
}
