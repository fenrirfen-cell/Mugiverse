package com.nuvio.app.readmode

import com.nuvio.app.readmode.FenrirSourceHealth.Failure
import com.nuvio.app.readmode.FenrirSourceHealth.Health
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FenrirSourceHealthTest {
    @Test
    fun mostSourcesUnreachableAtOnceIsAnOutage() {
        assertTrue(FenrirSourceHealth.looksLikeOutage(List(5) { Failure.NETWORK } + List(4) { Failure.TIMEOUT } + Failure.NONE))
        assertFalse(FenrirSourceHealth.looksLikeOutage(List(9) { Failure.SOURCE } + Failure.NONE)) // real failures aren't an outage
        assertFalse(FenrirSourceHealth.looksLikeOutage(listOf(Failure.NETWORK, Failure.NETWORK)))
    }

    @Test
    fun eachKindOfProblemHasItsOwnStatusAndOnlyRealFailuresCount() {
        assertEquals(Failure.TIMEOUT, FenrirSourceHealth.failureOf(null, timedOut = true, gotNothing = true))
        assertEquals(Failure.RATE_LIMIT, FenrirSourceHealth.failureOf(Exception("HTTP 429 Too Many Requests"), false, true))
        assertEquals(Failure.NETWORK, FenrirSourceHealth.failureOf(Exception("Unable to resolve host example.com"), false, true))
        assertEquals(Failure.AUTH, FenrirSourceHealth.failureOf(Exception("HTTP 401 Unauthorized"), false, true))
        assertEquals(Failure.SOURCE, FenrirSourceHealth.failureOf(IllegalStateException("parse error"), false, true))
        assertEquals(Failure.SOURCE, FenrirSourceHealth.failureOf(null, false, gotNothing = true))
        assertEquals(Failure.NONE, FenrirSourceHealth.failureOf(null, false, gotNothing = false))
        assertEquals(Health.TIMED_OUT, FenrirSourceHealth.healthOf(Failure.TIMEOUT, 20_000))
        assertEquals(Health.NO_CONNECTION, FenrirSourceHealth.healthOf(Failure.NETWORK, 100))
        assertEquals(Health.AUTH_REQUIRED, FenrirSourceHealth.healthOf(Failure.AUTH, 100))
        assertEquals(Health.SLOW, FenrirSourceHealth.healthOf(Failure.NONE, 9_000))
        assertEquals(1, FenrirSourceHealth.strikesAfter(0, Failure.SOURCE))
        listOf(Failure.NETWORK, Failure.TIMEOUT, Failure.RATE_LIMIT, Failure.AUTH).forEach { assertEquals(1, FenrirSourceHealth.strikesAfter(1, it)) }
        assertEquals(0, FenrirSourceHealth.strikesAfter(1, Failure.NONE))
    }

    @Test
    fun oldResultsStayVisibleAndManualOffWins() {
        val day = 24 * 60 * 60 * 1000L
        val e = FenrirSourceHealth.Entry(Health.ONLINE, 1_000, 0, 300, 1_000, 0)
        val i = FenrirSourceHealth.infoFrom("s", e, manual = false, checking = false, auto = false, now = 1_000 + 2 * day)
        assertEquals(Health.ONLINE, i.health)
        assertTrue(i.stale)
        assertEquals(1_000L, i.lastSuccessAt)
        assertEquals(Health.MANUALLY_DISABLED, FenrirSourceHealth.infoFrom("s", e, manual = true, checking = true, auto = false, now = 2_000).health)
        assertEquals(Health.CHECKING, FenrirSourceHealth.infoFrom("s", e, manual = false, checking = true, auto = false, now = 2_000).health)
        val never = FenrirSourceHealth.infoFrom("t", null, false, false, false, 2_000)
        assertEquals(Health.NEVER_CHECKED, never.health)
        assertNull(never.lastAttemptAt)
    }

    @Test
    fun autoOffKeepsPinPositionAndNeverTouchesYourOwnChoice() {
        FenrirSourceFlags.install(null) {}
        listOf("h:A", "h:B", "h:C").forEach { FenrirSourceFlags.set(it, FenrirSourceFlags.Flags(home = true, pinned = true, search = true, streams = true)) }
        assertEquals(listOf("h:A", "h:B", "h:C"), FenrirSourceFlags.pinOrder.value)
        FenrirSourceFlags.autoTurnOff("h:B")
        assertTrue(FenrirSourceFlags.autoTurnBackOn("h:B"))
        assertEquals(listOf("h:A", "h:B", "h:C"), FenrirSourceFlags.pinOrder.value)
        FenrirSourceFlags.autoTurnOff("h:C")
        FenrirSourceFlags.set("h:C", FenrirSourceFlags.Flags(home = false, pinned = false, search = false, streams = false))
        assertFalse(FenrirSourceFlags.autoTurnBackOn("h:C"))
    }

    @Test
    fun loginPromptsAreNeverBrokenAndOnlyHoldASourceBack() {
        // a bare 403 only says "refused": Access blocked, never broken, held back like a login prompt
        assertEquals(Failure.BLOCKED, FenrirSourceHealth.failureOf(Exception("HTTP 403 Forbidden"), false, true))
        assertEquals(Health.ACCESS_BLOCKED, FenrirSourceHealth.healthOf(Failure.BLOCKED, 100))
        assertEquals(0, FenrirSourceHealth.strikesAfter(0, Failure.BLOCKED))
        assertTrue(FenrirSourceHealth.shouldHoldForLogin(Health.ACCESS_BLOCKED, Failure.BLOCKED))
        assertEquals(Failure.AUTH, FenrirSourceHealth.failureOf(Exception("HTTP 403: please log in"), false, true))
        assertEquals(Failure.VERIFICATION, FenrirSourceHealth.failureOf(Exception("Failed to bypass Cloudflare"), false, true))
        assertEquals(Failure.VERIFICATION, FenrirSourceHealth.failureOf(Exception("HTTP 403: captcha"), false, true))
        assertEquals(Health.VERIFICATION_REQUIRED, FenrirSourceHealth.healthOf(Failure.VERIFICATION, 100))
        assertEquals(0, FenrirSourceHealth.strikesAfter(0, Failure.VERIFICATION))
        assertTrue(FenrirSourceHealth.shouldHoldForLogin(Health.VERIFICATION_REQUIRED, Failure.AUTH))
        assertEquals(Failure.SOURCE, FenrirSourceHealth.failureOf(Exception("ReferenceError: login is not defined"), false, true))
        assertEquals(0, FenrirSourceHealth.strikesAfter(0, Failure.AUTH))
        // one prompt: shown, not held; two in a row: held back from automatic searches
        assertFalse(FenrirSourceHealth.shouldHoldForLogin(Health.ONLINE, Failure.AUTH))
        assertTrue(FenrirSourceHealth.shouldHoldForLogin(Health.AUTH_REQUIRED, Failure.AUTH))

        val key = "h:LoginSite"
        // not pinned here: the flags are shared with the pin-order test
        FenrirSourceFlags.set(key, FenrirSourceFlags.Flags(home = true, pinned = false, search = true, streams = true))
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        FenrirSourceFlags.holdForLogin(key, now + FenrirSourceHealth.LOGIN_HOLD_MS)
        assertFalse(FenrirSourceFlags.usedInSearch("h", "LoginSite"))
        assertFalse(FenrirSourceFlags.usedForStreams("h", "LoginSite"))
        // not turned off: settings and pin are untouched
        assertEquals(FenrirSourceFlags.Flags(home = true, pinned = false, search = true, streams = true), FenrirSourceFlags.get(key))
        assertFalse(key in FenrirSourceFlags.autoOff.value)
        // works again -> back in searches
        assertTrue(FenrirSourceFlags.releaseLogin(key))
        assertTrue(FenrirSourceFlags.usedInSearch("h", "LoginSite"))

        val info = FenrirSourceHealth.infoFrom("x", null, manual = false, checking = false, auto = false, now = now, needsLogin = true)
        assertTrue(FenrirSourceHealth.advice(info)!!.contains("sign in"))
        assertNull(FenrirSourceHealth.advice(FenrirSourceHealth.infoFrom("x", null, true, false, false, now, true)))
    }
}
