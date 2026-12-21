package com.nuvio.app.features.atlas.expansion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.measureTime

/**
 * Stabilization pass (owner's Dec 10 recordings): SpongeBob Story Memory froze the app (ANR), Haikyuu's spoiler-safe
 * gallery hid the main characters, groups were listed as characters.
 */
class StoryMemoryStabilityTest {

    private fun ep(s: Int, e: Int, guests: List<String> = emptyList()) = EpisodeInfo(s, e, "S${s}E$e", "summary", null, guests = guests)

    @Test fun recapsUseOnlyWatchedEpisodesGapsStayUnseen() {
        val eps = (1..3).flatMap { s -> (1..10).map { e -> ep(s, e) } }
        val watched = setOf(1 to 1, 1 to 2, 3 to 5) // a gap: season 2 never watched
        val w = watchedOnly(eps, watched)
        assertEquals(listOf(1 to 1, 1 to 2, 3 to 5), w.map { it.season to it.episode })
        // the old rule counted everything up to S3 E5 (25 episodes) as seen
        assertEquals(25, withinBoundary(eps, 3 to 5).size)
    }

    @Test fun specialsNeverCountAsWatchedProgress() {
        assertTrue(watchedOnly(listOf(ep(0, 1)), setOf(0 to 1)).isEmpty())
    }

    @Test fun creditsAreDeduplicatedInOnePass() {
        // ~SpongeBob scale: 660 episodes × 6 credits, many repeats (was quadratic, on the main thread)
        val names = (1..300).map { "Character $it" } + listOf("SpongeBob SquarePants", "Patrick Star (voice)", "Squidward Tentacles")
        val eps = (1..660).map { i -> ep(1 + i / 30, 1 + i % 30, List(6) { k -> names[(i * 7 + k * 13) % names.size] }) }
        lateinit var out: Map<String, String>
        val took = measureTime { out = firstCredits(eps, movies = false) }
        assertEquals(names.size, out.size)
        assertTrue(took.inWholeMilliseconds < 2_000, "took $took")
        // first appearance wins, in episode order
        assertTrue(out.values.first().startsWith("Season 1 · Episode"))
    }

    @Test fun sameNameInDifferentOrderIsOnePerson() {
        val out = firstCredits(listOf(ep(1, 1, listOf("Hinata Shouyou")), ep(1, 2, listOf("Shouyou Hinata"))), movies = false)
        assertEquals(1, out.size)
    }

    @Test fun mainCharactersOfAStartedSeasonAreMet() {
        val cast = listOf(
            StoryCharacters.StoryCharacter(1, "Shouyou Hinata", role = "MAIN"),
            StoryCharacters.StoryCharacter(2, "Tobio Kageyama", role = "MAIN"),
            StoryCharacters.StoryCharacter(3, "Kenjirou Shirabu", role = "SUPPORTING"),
        )
        assertEquals(listOf(1, 2), StoryCharacters.mainCastMet(cast))
        val merged = StoryCharacters.merge(cast, emptyMap(), mapOf(1 to "Main character · HAIKYU!! 3rd Season", 2 to "Main character · HAIKYU!! 3rd Season"))
        val safe = merged.filter { it.visibleIn(StoryCharacters.SpoilerMode.SPOILER_SAFE) }.map { it.name }
        assertEquals(listOf("Shouyou Hinata", "Tobio Kageyama"), safe)
    }

    @Test fun groupsAreNotCharacters() {
        assertTrue(StoryCharacters.isGroup("Karasuno Girls' Volleyball Club"))
        assertTrue(StoryCharacters.isGroup("Shiratorizawa Cheering Section"))
        assertFalse(StoryCharacters.isGroup("Shouyou Hinata"))
        assertFalse(StoryCharacters.isGroup("Highland"))
    }
}
