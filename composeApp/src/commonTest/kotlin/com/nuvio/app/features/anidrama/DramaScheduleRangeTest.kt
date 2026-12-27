package com.nuvio.app.features.anidrama

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Dec 17 (dramas slow to load): a show's season list is only downloaded when an episode can fall in the range. */
class DramaScheduleRangeTest {
    private val start = "2026-12-14"
    private val end = "2026-12-20"

    @Test fun endedBeforeTheRangeIsSkipped() =
        assertFalse(DramaRepository.mayAirInRange("2026-11-30", null, start, end))

    @Test fun nextEpisodeAfterTheRangeWithNothingAiredInItIsSkipped() =
        assertFalse(DramaRepository.mayAirInRange("2026-12-10", "2026-12-27", start, end))

    @Test fun premieringAfterTheRangeIsSkipped() =
        assertFalse(DramaRepository.mayAirInRange(null, "2026-12-21", start, end))

    @Test fun airedInTheRangeIsKept() =
        assertTrue(DramaRepository.mayAirInRange("2026-12-16", "2026-12-23", start, end))

    @Test fun nextEpisodeInTheRangeIsKept() =
        assertTrue(DramaRepository.mayAirInRange("2026-12-10", "2026-12-19", start, end))

    @Test fun unknownDatesAreKept() {
        assertTrue(DramaRepository.mayAirInRange(null, null, start, end))
        assertTrue(DramaRepository.mayAirInRange("", "bad", start, end))
    }

    // Dec 26: the overview rows use the show's own newest / next episode, and only ask for the season list when they must
    @Test fun todaysEpisodeNeedsNoSeasonList() =
        assertFalse(DramaRepository.needsSeasonList("2026-12-26", "2026-12-27", "2026-12-26"))

    @Test fun notStartedYetNeedsNoSeasonList() =
        assertFalse(DramaRepository.needsSeasonList(null, "2026-12-30", "2026-12-26"))

    @Test fun lastEpisodeAlreadyTomorrowNeedsTheSeasonList() =
        assertTrue(DramaRepository.needsSeasonList("2026-12-27", "2027-01-02", "2026-12-26"))

    @Test fun noDatesNeedsTheSeasonList() =
        assertTrue(DramaRepository.needsSeasonList(null, "", "2026-12-26"))
}
