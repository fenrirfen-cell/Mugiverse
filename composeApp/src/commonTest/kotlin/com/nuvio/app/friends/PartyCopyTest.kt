package com.nuvio.app.friends

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PartyCopyTest {
    private val mark = { fact: String -> PartyCopy.mark("party1", fact) { it.hashCode().toString(16).padStart(12, '0') } }
    private fun marksOf(name: String?, size: Long? = null) =
        PartyCopyMarks(PartyCopy.facts(name, size, null, null).map(mark).toSet(), PartyCopy.family(name)?.let(mark), mark)

    @Test
    fun theSameFileIsFoundUnderAnotherSpellingOfItsName() {
        val host = marksOf("Some Show S01E02 The Start 1080p WEB-DL x264-GRP.mkv")
        assertEquals(2, host.match("pack/Some.Show.S01E02.The.Start.1080p.WEB-DL.x264-GRP.mkv", null, null, null))
        assertEquals(0, host.match("Some.Show.S01E02.The.Start.1080p.BluRay.x265-OTHER.mkv", null, null, null))
    }

    @Test
    fun theExactSizeIsEnoughButARoundOneIsNot() {
        assertEquals(2, marksOf(null, 734_003_201L).match(null, 734_003_201L, null, null))
        assertTrue(PartyCopy.facts(null, 1_400_000_000L, null, null).isEmpty())
        assertTrue(PartyCopy.facts(null, 1_073_741_824L, null, null).isEmpty())
    }

    @Test
    fun aNameThatSaysTooLittleIsNoProof() {
        assertTrue(PartyCopy.facts("Some Show - Episode 2.mp4", null, null, null).isEmpty())
        assertTrue(PartyCopy.facts("master.m3u8", null, null, null).isEmpty())
        assertEquals(0, marksOf("master.m3u8").match("master.m3u8", null, null, null))
    }

    @Test
    fun theNextEpisodeOfTheSameReleaseIsKnownBeforeTheHostOpenedIt() {
        val host = marksOf("Some.Show.S01E02.The.Start.1080p.WEB-DL.x264-GRP.mkv")
        assertEquals(1, host.match("Some.Show.S01E03.A.New.Day.1080p.WEB-DL.x264-GRP.mkv", null, null, null))
        val anime = marksOf("[Makers] Some Show - 05 (1080p) [ABCD1234].mkv")
        assertEquals(1, anime.match("[Makers] Some Show - 06 (1080p) [0F0F0F0F].mkv", null, null, null))
        assertEquals(0, anime.match("[Others] Some Show - 06 (1080p) [0F0F0F0F].mkv", null, null, null))
    }

    @Test
    fun marksDifferFromPartyToParty() {
        val sha = { s: String -> s.hashCode().toString(16).padStart(12, '0') }
        assertNotEquals(PartyCopy.mark("a", "s:1", sha), PartyCopy.mark("b", "s:1", sha))
    }
}
