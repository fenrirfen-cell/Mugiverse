package com.nuvio.app.features.atlas.expansion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Characters for regular TV, movies, Western animation and Asian dramas (TMDB credits): series regulars of seasons
 * that count as met, the cast of watched episodes and movies, first meeting only, actors never as portraits.
 */
class CastMetTest {

    private fun ep(s: Int, e: Int) = EpisodeInfo(s, e, "S${s}E$e", null, null)

    @Test fun onlyFinishedSeasonsCountWhole_skippedOrPartlyWatchedNever() {
        val eps = (1..3).flatMap { s -> (1..4).map { e -> ep(s, e) } }
        val watched = setOf(1 to 1, 3 to 1, 3 to 2) // season 1 barely watched, season 2 skipped, in season 3
        assertEquals(emptySet(), wholeSeasonsMet(eps, watched, 3 to 2))
        assertEquals(setOf(1), wholeSeasonsMet(eps, watched + (1..4).map { 1 to it }, 3 to 2))
        val allOfThree = watched + (1..4).map { 3 to it }
        assertEquals(setOf(3), wholeSeasonsMet(eps, allOfThree, 3 to 4))
        assertEquals(emptySet(), wholeSeasonsMet(eps.filter { it.season == 1 }, setOf(1 to 1), 1 to 1))
    }

    @Test fun firstMeetingWinsAndKeepsTheActorAsText() {
        val out = firstMet(listOf(
            CastCredit("Yoon Eun-seong", "Actor B", 2, 3, "Season 2 · Episode 3"),
            CastCredit("Baek Hyun-woo", "Actor A", 1, 0, "Season 1"),
            CastCredit("Hong Hae-in", "Actor B", 1, 0, "Season 1"),
            CastCredit("Hyun-woo Baek", "Actor A", 2, 1, "Season 2 · Episode 1"),
        ))
        assertEquals(listOf("Baek Hyun-woo", "Hong Hae-in", "Yoon Eun-seong"), out.map { it.character })
        assertEquals("Season 1", out[0].at)
        assertEquals("Actor A", out[0].actor)
    }

    @Test fun extrasSelfRolesAndGroupsAreDropped_severalRolesSplit() {
        val out = firstMet(listOf(
            CastCredit("Self", "Host", 1, 1, "x"),
            CastCredit("Himself", "Guest", 1, 1, "x"),
            CastCredit("Police Officer #2", null, 1, 1, "x"),
            CastCredit("Crystal Gems", null, 1, 1, "x"),
            CastCredit("SpongeBob SquarePants / Narrator", "Tom Kenny", 1, 1, "x"),
            CastCredit("Patrick Star (voice)", "Bill Fagerbakke", 1, 1, "x"),
        ))
        assertTrue(out.any { it.character == "SpongeBob SquarePants" })
        assertTrue(out.any { it.character == "Patrick Star" })
        assertFalse(out.any { it.character in setOf("Self", "Himself", "Narrator") })
    }

    @Test fun manyCreditsStayFast() {
        val many = (1..20).flatMap { s -> (1..300).map { i -> CastCredit("Character $i", "Actor $i", s, i % 20, "S$s") } }
        assertEquals(300, firstMet(many).size)
    }
}

class AnimeRecapWithinTest {
    private fun ep(e: Int) = EpisodeInfo(1, e, "E$e", "s", null)
    private val eps = (1..12).map { ep(it) }

    @kotlin.test.Test fun perEpisodeHistoryKeepsGaps() {
        kotlin.test.assertEquals(listOf(1, 2, 7), animeWithin(eps, setOf(1, 2, 7), 7).map { it.episode })
    }

    @kotlin.test.Test fun aSingleProgressMarkCountsAsOneToN() {
        kotlin.test.assertEquals((1..5).toList(), animeWithin(eps, setOf(5), 5).map { it.episode })
        kotlin.test.assertEquals(listOf(1), animeWithin(eps, setOf(1), 1).map { it.episode })
    }
}

class HistoryNoteTest {
    @kotlin.test.Test fun trackerCountIsLabelledApartFromVerifiedHistory() {
        kotlin.test.assertTrue("tracker" in historyNote(setOf(12), 12))
        kotlin.test.assertTrue("episode-by-episode" in historyNote(setOf(1, 2, 5), 5))
    }
}

class PlaceholderInitialsTest {
    @kotlin.test.Test fun initials() {
        kotlin.test.assertEquals("HH", initialsOf("Hong Hae-in"))
        kotlin.test.assertEquals("S", initialsOf("Squidward"))
        kotlin.test.assertEquals("?", initialsOf("#2"))
    }
}

class RoleDescriptionAndArmTest {
    @kotlin.test.Test fun roleDescriptionsAreNotCharacters() {
        // seen in the populated emulator run: Frieren's "characters" were TMDB guest roles
        kotlin.test.assertTrue(StoryCharacters.isRoleDescription("King"))
        kotlin.test.assertTrue(StoryCharacters.isRoleDescription("Magic Shop Owner"))
        kotlin.test.assertTrue(StoryCharacters.isRoleDescription("Funeral Attendee"))
        kotlin.test.assertTrue(StoryCharacters.isRoleDescription("Old Man's Wife"))
        kotlin.test.assertTrue(!StoryCharacters.isRoleDescription("Frieren"))
        kotlin.test.assertTrue(!StoryCharacters.isRoleDescription("King Bumi"))
        kotlin.test.assertTrue(!StoryCharacters.isRoleDescription("Hong Hae-in"))
        val met = firstMet(listOf(CastCredit("King", null, 1, 1, "x"), CastCredit("Fern", "Kana Ichinose", 1, 1, "x")))
        kotlin.test.assertEquals(listOf("Fern"), met.map { it.character })
    }

    @kotlin.test.Test fun armAnswerGivesAniListIdsSmallestFirst() {
        kotlin.test.assertEquals(listOf(154587, 182255), StoryIntel.parseArmAniLists("""[{"anilist":182255,"themoviedb":209867},{"anilist":154587}]"""))
        kotlin.test.assertEquals(listOf(5), StoryIntel.parseArmAniLists("""{"anilist":5}"""))
        kotlin.test.assertEquals(emptyList(), StoryIntel.parseArmAniLists("""{"message":"not found"}"""))
    }
}
