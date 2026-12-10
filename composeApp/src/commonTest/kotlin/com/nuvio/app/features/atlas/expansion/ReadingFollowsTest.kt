package com.nuvio.app.features.atlas.expansion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReadingFollowsTest {

    private fun f(ref: String, status: String?, date: String?, anime: Boolean = true) =
        AtlasXStore.ReadingFollow(ref = ref, title = "T $ref", status = status, dateText = date, isAnime = anime)

    @Test
    fun readingFollowsKeepTheStatedDatePrecision() {
        val out = radarFromReading(
            listOf(
                f("al:1", "NOT_YET_RELEASED", "2027-03-14"),
                f("al:2", "NOT_YET_RELEASED", "Mar 2027"),
                f("al:3", "NOT_YET_RELEASED", "2027"),
                f("al:4", "NOT_YET_RELEASED", null),
                f("al:5", "RELEASING", "2026-10-01"),
            ),
            today = "2026-12-10",
        ).associateBy { it.key }
        assertEquals(RadarWhen.EXACT, out.getValue("read:al:1").whenKind)
        assertEquals(RadarWhen.MONTH, out.getValue("read:al:2").whenKind)
        assertEquals(RadarWhen.YEAR, out.getValue("read:al:3").whenKind)
        assertEquals(RadarWhen.ANNOUNCED, out.getValue("read:al:4").whenKind)
        assertEquals(RadarWhen.AVAILABLE, out.getValue("read:al:5").whenKind)
        assertEquals(1, out.getValue("read:al:1").aniListId)
    }

    @Test
    fun releasedBooksLeaveTheRadarAndBooksOpenInTheLibrary() {
        val out = radarFromReading(listOf(f("al:9", "RELEASING", null, anime = false), f("mu:abc", "NOT_YET_RELEASED", "2027", anime = false)), "2026-12-10")
        assertEquals(listOf("read:mu:abc"), out.map { it.key })
        assertEquals("book", out[0].openType)
        assertEquals("mu:abc", out[0].openId)
        assertNull(out[0].aniListId)
    }

    @Test
    fun watchStateHelpers() {
        val ids = mapOf("al" to "21", "mal" to "21")
        assertEquals(listOf("anilist:21", "mal:21"), AtlasWatchStates.candidates(ids))
        assertEquals("kitsu:7:1", AtlasWatchStates.streamId("kitsu:7", isMovie = false))
        assertEquals("tt123:1:1", AtlasWatchStates.streamId("tt123", isMovie = false))
        assertEquals("tt123", AtlasWatchStates.streamId("tt123", isMovie = true))
        assertTrue(AtlasWatchStates.belongs("anilist:21:5", listOf("anilist:21")))
        assertFalse(AtlasWatchStates.belongs("anilist:210", listOf("anilist:21")))
        assertEquals("Streams not checked", AtlasWatchStates.label(null))
        assertEquals("Streams found (3)", AtlasWatchStates.label(AtlasWatchStates.Streams(3, 2, 0, 0)))
        assertEquals("Add-ons didn't answer", AtlasWatchStates.label(AtlasWatchStates.Streams(0, 2, 2, 0)))
        assertEquals("No add-on to ask", AtlasWatchStates.label(AtlasWatchStates.Streams(0, 0, 0, 0)))
    }
}
