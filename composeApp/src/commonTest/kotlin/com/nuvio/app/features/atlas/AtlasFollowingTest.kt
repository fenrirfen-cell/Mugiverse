package com.nuvio.app.features.atlas

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Owner's recording: The Rookie's Seasons 1, 2, 3… each listed as "Now available". */
class AtlasFollowingTest {

    private fun s(n: Int, date: String?, status: AtlasStatus, watched: Int = 0) = AtlasEntry(
        key = "tmdb:tv:7:s$n", title = "Season $n", poster = null, date = date, relation = AtlasRelation.SEASON,
        role = AtlasRole.MAIN, status = status, source = AtlasSource.TMDB, openId = "tmdb:7", openType = "series",
        seasonNumber = n, unitsWatched = watched.takeIf { it > 0 }, unitsTotal = 20,
    )

    private fun rookie(vararg e: AtlasEntry) = AtlasFranchise("tmdb:tv:7", "The Rookie", "TV", null, e.toList(), emptyList(), false)

    @Test
    fun oneContinueRow_oneCatalogLine_upcomingApart() {
        val f = rookie(
            s(1, "2018-10-16", AtlasStatus.STARTED, 4), s(2, "2019-09-29", AtlasStatus.NOT_STARTED),
            s(3, "2021-01-03", AtlasStatus.NOT_STARTED), s(4, "2021-09-26", AtlasStatus.NOT_STARTED),
            s(9, "2027-01-06", AtlasStatus.UPCOMING),
        )
        val rows = AtlasFollowing.rows(listOf(f), today = "2026-12-11")
        assertEquals(listOf(AtlasFollowing.Bucket.CONTINUE, AtlasFollowing.Bucket.UPCOMING, AtlasFollowing.Bucket.CATALOG), rows.map { it.bucket })
        assertEquals("4 of 20 episodes", rows[0].label)
        assertEquals("Release: 2027-01-06", rows[1].label)
        assertEquals("3 seasons not watched", rows[2].label)
        assertTrue(rows.none { it.bucket == AtlasFollowing.Bucket.NEW }) // old seasons are never "newly released"
    }

    @Test
    fun nextAfterTheLastFinished_andRecentReleasesAreNew() {
        val f = rookie(
            s(1, "2018-10-16", AtlasStatus.WATCHED, 20), s(2, "2019-09-29", AtlasStatus.NOT_STARTED),
            s(8, "2026-11-20", AtlasStatus.NOT_STARTED),
        )
        val rows = AtlasFollowing.rows(listOf(f), today = "2026-12-11")
        assertEquals("Season 2", rows.first { it.bucket == AtlasFollowing.Bucket.NEXT }.entry.title)
        assertEquals("Season 8", rows.first { it.bucket == AtlasFollowing.Bucket.NEW }.entry.title)
        assertNull(rows.firstOrNull { it.bucket == AtlasFollowing.Bucket.CATALOG })
    }

    @Test
    fun epochDays() {
        assertEquals(0L, AtlasFollowing.epochDay("1970-01-01"))
        assertEquals(20_798L, AtlasFollowing.epochDay("2026-12-11"))
        assertEquals(45L, AtlasFollowing.epochDay("2026-12-11")!! - AtlasFollowing.epochDay("2026-10-27")!!)
        assertNull(AtlasFollowing.epochDay("2027"))
    }
}
