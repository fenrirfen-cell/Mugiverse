package com.nuvio.app.readmode

import com.nuvio.app.readmode.FenrirSourceHealth.Failure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FenrirSourceHealthTest {
    @Test
    fun mostSourcesFailingAtOnceIsAnOutage() {
        assertTrue(FenrirSourceHealth.looksLikeOutage(List(9) { Failure.NETWORK } + Failure.NONE))
        assertFalse(FenrirSourceHealth.looksLikeOutage(List(3) { Failure.SOURCE } + List(7) { Failure.NONE }))
        assertFalse(FenrirSourceHealth.looksLikeOutage(listOf(Failure.SOURCE, Failure.SOURCE)))
    }

    @Test
    fun onlyRealSourceFailuresCount() {
        assertEquals(Failure.NETWORK, FenrirSourceHealth.failureOf(null, timedOut = true, gotNothing = true))
        assertEquals(Failure.RATE_LIMIT, FenrirSourceHealth.failureOf(Exception("HTTP 429 Too Many Requests"), false, true))
        assertEquals(Failure.NETWORK, FenrirSourceHealth.failureOf(Exception("Unable to resolve host example.com"), false, true))
        assertEquals(Failure.SOURCE, FenrirSourceHealth.failureOf(IllegalStateException("parse error"), false, true))
        assertEquals(Failure.SOURCE, FenrirSourceHealth.failureOf(null, false, gotNothing = true))
        assertEquals(Failure.NONE, FenrirSourceHealth.failureOf(null, false, gotNothing = false))
        assertEquals(1, FenrirSourceHealth.strikesAfter(0, Failure.SOURCE))
        assertEquals(1, FenrirSourceHealth.strikesAfter(1, Failure.NETWORK))
        assertEquals(1, FenrirSourceHealth.strikesAfter(1, Failure.RATE_LIMIT))
        assertEquals(0, FenrirSourceHealth.strikesAfter(1, Failure.NONE))
    }

    @Test
    fun autoOffKeepsPinPositionAndNeverTouchesYourOwnChoice() {
        FenrirSourceFlags.install(null) {}
        listOf("h:A", "h:B", "h:C").forEach { FenrirSourceFlags.set(it, FenrirSourceFlags.Flags(home = true, pinned = true, search = true, streams = true)) }
        assertEquals(listOf("h:A", "h:B", "h:C"), FenrirSourceFlags.pinOrder.value)
        FenrirSourceFlags.autoTurnOff("h:B")
        assertTrue(FenrirSourceFlags.autoTurnBackOn("h:B"))
        assertEquals(listOf("h:A", "h:B", "h:C"), FenrirSourceFlags.pinOrder.value)
        // your own change ends automatic handling: it's never turned back on by a check
        FenrirSourceFlags.autoTurnOff("h:C")
        FenrirSourceFlags.set("h:C", FenrirSourceFlags.Flags(home = false, pinned = false, search = false, streams = false))
        assertFalse(FenrirSourceFlags.autoTurnBackOn("h:C"))
    }
}
