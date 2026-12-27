package com.nuvio.app.features.anidrama

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Dec 27: AniList takes about 15 requests a minute from one phone, whoever in the app asks. */
class AniListPaceTest {
    @Test fun neverMoreThanTheLimitInAMinute() = runTest {
        val pace = AniListPace()
        repeat(14) { assertEquals(0, pace.reserve(1_000L + it, false)) }
        val wait = pace.reserve(2_000, false)
        assertTrue(wait in 59_000..61_000)
        assertEquals(0, pace.reserve(2_000 + wait, false))
    }

    @Test fun atlasLeavesRoomForWhatYouTap() = runTest {
        val pace = AniListPace()
        repeat(8) { assertEquals(0, pace.reserve(1_000L + it, true)) }
        assertTrue(pace.reserve(1_100, true) > 0)
        repeat(6) { assertEquals(0, pace.reserve(1_100L + it, false)) }
    }

    @Test fun afterARefusalEverybodyWaits() = runTest {
        val pace = AniListPace()
        pace.refused(1_000, 30)
        assertEquals(30_000, pace.reserve(1_000, false))
        assertEquals(0, pace.reserve(31_000, false))
        pace.refused(40_000, null)
        assertEquals(60_000, pace.waitFor(40_000, false))
    }
}
