package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.atlas.expansion.AirDateMatch.AlEp
import com.nuvio.app.features.atlas.expansion.AirDateMatch.TvEp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AirDateMatchTest {
    private val start = AirDateMatch.epochDay("2024-01-07")!!
    private fun al(n: Int, extra: Int = 0) = (1..n).map { AlEp(it, start + (it - 1) * 7 + extra) }

    @Test
    fun splitSeasonWithContinuousNumbering() {
        // TMDB keeps the second cour as season 1 episodes 13–24 (first cour aired half a year earlier); AniList numbers it 1–12
        val tv = (1..12).map { TvEp(1, it, start - 182 + (it - 1) * 7) } + (13..24).map { TvEp(1, it, start + (it - 13) * 7) }
        val r = AirDateMatch.match(al(12), tv, expectedEpisodes = 12)
        assertTrue(r.verified)
        assertEquals(1 to 13, r.mapping[1])
        assertEquals(1 to 24, r.mapping[12])
    }

    @Test
    fun lateNightSlotAndRegionalOffset() {
        val tvNextDay = (1..12).map { TvEp(2, it, start + (it - 1) * 7 + 1) }
        assertTrue(AirDateMatch.match(al(12), tvNextDay, expectedEpisodes = 12).verified)
        val tvWeekLater = (1..12).map { TvEp(2, it, start + (it - 1) * 7 + 7) }
        val r = AirDateMatch.match(al(12), tvWeekLater)
        assertEquals(1 to 1, r.mapping[1])
        assertEquals(7, r.offsetDays)
    }

    @Test
    fun doubleEpisodeIsLeftUnmatched() {
        // AniList episodes 1 and 2 aired together; TMDB has them as one episode
        val alEps = listOf(AlEp(1, start), AlEp(2, start)) + (3..12).map { AlEp(it, start + (it - 2) * 7) }
        val tv = listOf(TvEp(1, 1, start)) + (3..12).map { TvEp(1, it - 1, start + (it - 2) * 7) }
        val r = AirDateMatch.match(alEps, tv)
        assertNull(r.mapping[1]); assertNull(r.mapping[2])
        assertFalse(r.verified) // 10 of 12 < 90 %
    }

    @Test
    fun specialsAreIgnored() {
        val tv = listOf(TvEp(0, 1, start)) + (2..12).map { TvEp(1, it - 1, start + (it - 1) * 7) }
        val r = AirDateMatch.match(al(12), tv)
        assertNull(r.mapping[1])
        assertEquals(1 to 1, r.mapping[2])
    }

    @Test
    fun weeklyRunThatFitsTwoWaysIsNotVerified() {
        // TMDB lists more weekly episodes on both sides: a one-week shift fits just as well
        val tv = (1..30).map { TvEp(1, it, start - 9 * 7 + (it - 1) * 7) }
        assertFalse(AirDateMatch.match(al(12), tv).verified)
    }

    @Test
    fun datesAloneNeverVerify() {
        val tv = (1..12).map { TvEp(2, it, start + (it - 1) * 7) }
        assertFalse(AirDateMatch.match(al(12), tv).verified) // finished, but no episode count to corroborate
        assertFalse(AirDateMatch.match(al(12), tv, expectedEpisodes = 13).verified) // count disagrees
        assertTrue(AirDateMatch.match(al(12), tv, expectedEpisodes = 12).verified)
        assertTrue(AirDateMatch.match(al(12), tv, airing = true).verified) // airing: the run starts season 2
    }

    @Test
    fun tooFewOrDisorderedIsNotVerified() {
        assertFalse(AirDateMatch.match(al(2), (1..2).map { TvEp(1, it, start + (it - 1) * 7) }).verified)
        val shuffled = (1..12).map { TvEp(1, 13 - it, start + (it - 1) * 7) }
        assertFalse(AirDateMatch.match(al(12), shuffled).verified)
    }

    @Test
    fun dates() {
        assertEquals(0L, AirDateMatch.epochDay("1970-01-01"))
        assertEquals(19820L, AirDateMatch.epochDay("2024-04-07"))
        assertEquals(AirDateMatch.epochDay("2024-04-08"), AirDateMatch.japanDay(1712505600L)) // 7 Apr 16:00 UTC = 8 Apr 01:00 JST
    }
}
