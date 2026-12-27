package com.nuvio.app.features.anidrama

import com.nuvio.app.features.trakt.TraktCommentsRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Dec 27: reviews on anime pages (AniList), and the rows further down the Anime and drama pages. */
class AnimeReviewsTest {
    @Test fun anotherSitesNumberIsNeverTakenForTmdbs() {
        assertNull(TraktCommentsRepository.tmdbIdIn("kitsu:7442"))
        assertNull(TraktCommentsRepository.tmdbIdIn("mal:16498:1:2"))
        assertEquals(1429, TraktCommentsRepository.tmdbIdIn("tmdb:1429"))
        assertEquals(1429, TraktCommentsRepository.tmdbIdIn("1429"))
    }

    @Test fun knowsWhereToAskForTheAniListNumber() {
        assertEquals("anilist" to "154587", AniListIds.lookup("anilist:154587"))
        assertEquals("mal" to "52991", AniListIds.lookup("mal:52991"))
        assertTrue("source=kitsu&id=46474" in AniListIds.lookup("kitsu:46474:1:3")!!.second)
        assertTrue("/imdb?id=tt22248376" in AniListIds.lookup("tt22248376:1:1")!!.second)
        assertTrue("/themoviedb?id=209867" in AniListIds.lookup("tmdb:209867")!!.second)
        listOf("", "tt", "ttabcdefg", "kitsu:", "other:12", "name").forEach { assertNull(AniListIds.lookup(it), it) }
    }

    @Test fun readsTheAnswers() {
        assertEquals(listOf(154587, 182255), AniListIds.read("""[{"anilist":154587},{"anilist":182255},{"kitsu":3},{"anilist":null}]"""))
        assertEquals(listOf(154587), AniListIds.read("""{"anilist":154587}"""))
        listOf("[]", "null", "", "<html>").forEach { assertEquals(emptyList(), AniListIds.read(it), it) }
    }

    @Test fun onlyAsksForAnime() {
        assertTrue(AnimeReviews.mayBeAnime("kitsu:1", "series", emptyList()))
        assertTrue(AnimeReviews.mayBeAnime("tt22248376", "series", listOf("Animation", "Drama")))
        assertFalse(AnimeReviews.mayBeAnime("tt0903747", "series", listOf("Crime", "Drama")))
    }

    @Test fun reviewsBecomePlainText() {
        assertEquals("Great show\n\nSee more", AnimeReviews.plain("~~~img300(https://a.b/c.png)~~~\n# **Great** show\n\n\n\n[See more](https://x.y)"))
        assertEquals("It's <3 & more", AnimeReviews.plain("<i>It&#039;s</i> &lt;3 &amp; __more__"))
    }

    @Test fun aHiddenPartHidesTheReview() {
        with(AnimeReviews) {
            val r = AniListReview(id = 1, summary = "Good", body = "It was ~!all a dream!~ in the end", score = 87, rating = -3).toReview()!!
            assertTrue(r.hasSpoilerContent)
            assertEquals("It was all a dream in the end", r.comment)
            assertEquals(9, r.rating)
            assertEquals(0, r.likes)
            assertFalse(AniListReview(id = 2, summary = "Good", body = "Fine").toReview()!!.hasSpoilerContent)
            assertNull(AniListReview(id = 3, body = " ").toReview())
        }
    }

    @Test fun newThisSeasonIsTheOneThatIsOut() {
        assertEquals(AnimeSeason.Fall to 2026, AnimeMore.seasonOf("2026-12-27"))
        assertEquals(AnimeSeason.Winter to 2027, AnimeMore.seasonOf("2027-01-05"))
        assertEquals(AnimeSeason.Spring to 2027, AnimeMore.seasonOf("2027-04-01"))
    }

    @Test fun theHeadingFitsOnOneLine() {
        assertEquals("Because you watched Frieren", AniDramaSeed.heading("Frieren"))
        assertEquals("More like Crash Landing on You", AniDramaSeed.heading("Crash Landing on You"))
        assertTrue(AniDramaSeed.heading("Fullmetal Alchemist: Brotherhood").endsWith("…"))
        assertTrue(AniDramaSeed.heading("x".repeat(90)).length <= 32)
    }

    @Test fun aRowThatScrolledAwayComesBackWithoutLoading() = kotlinx.coroutines.test.runTest {
        AniDramaKept.clear()
        val item = AniDramaItem("k", "T", null, null, AniDramaSource.Tmdb(1))
        var loads = 0
        assertNull(AniDramaKept.row("a"))
        repeat(3) { AniDramaKept.steps("a") { loads++; listOf(item) }.collect { assertEquals(listOf(item), it) } }
        assertEquals(1, loads)
        assertEquals(listOf(item), AniDramaKept.row("a"))
        AniDramaKept.clear()
        assertNull(AniDramaKept.row("a"))
    }
}
