package com.mugiverse.community

import com.mugiverse.community.model.Post
import com.mugiverse.community.model.SpoilerScope
import com.mugiverse.community.spoiler.SpoilerShield
import com.mugiverse.community.spoiler.SpoilerShield.Verdict
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SpoilerShieldTest {
    private fun post(scope: SpoilerScope, body: String = "Kairo dies in the finale") =
        Post(id = "p", seq = 1, author = "a", body = body, spoiler = scope, createdAt = 0)

    @Test
    fun noSpoilerShows() {
        assertEquals(Verdict.Show, SpoilerShield.decide(SpoilerScope.None, null))
    }

    @Test
    fun unknownAlwaysHidesUntilRevealed() {
        assertIs<Verdict.Hide>(SpoilerShield.decide(SpoilerScope.Unknown, ConfirmedProgress(finished = true)))
        assertEquals(Verdict.Show, SpoilerShield.decide(SpoilerScope.Unknown, null, revealed = true))
    }

    @Test
    fun unknownProgressHidesBoundedSpoilers() {
        assertIs<Verdict.Hide>(SpoilerShield.decide(SpoilerScope.episode(1, 2), null))
        assertIs<Verdict.Hide>(SpoilerShield.decide(SpoilerScope.chapter(10.0), null))
        assertIs<Verdict.Hide>(SpoilerShield.decide(SpoilerScope.whole(), null))
    }

    @Test
    fun episodesCompareSeasonThenEpisode() {
        val scope = SpoilerScope.episode(2, 5)
        assertIs<Verdict.Hide>(SpoilerShield.decide(scope, ConfirmedProgress(season = 2, episode = 4)))
        assertEquals(Verdict.Show, SpoilerShield.decide(scope, ConfirmedProgress(season = 2, episode = 5)))
        assertEquals(Verdict.Show, SpoilerShield.decide(scope, ConfirmedProgress(season = 3, episode = 1)))
        assertIs<Verdict.Hide>(SpoilerShield.decide(scope, ConfirmedProgress(season = 1, episode = 12)))
    }

    @Test
    fun chaptersAndFinishedTitles() {
        val scope = SpoilerScope.chapter(1100.5)
        assertIs<Verdict.Hide>(SpoilerShield.decide(scope, ConfirmedProgress(chapter = 1100.0)))
        assertEquals(Verdict.Show, SpoilerShield.decide(scope, ConfirmedProgress(chapter = 1101.0)))
        assertEquals(Verdict.Show, SpoilerShield.decide(SpoilerScope.whole(), ConfirmedProgress(finished = true)))
        assertIs<Verdict.Hide>(SpoilerShield.decide(SpoilerScope.whole(), ConfirmedProgress(season = 9, episode = 9)))
    }

    @Test
    fun differentVersionsStayHidden() {
        val scope = SpoilerScope.episode(1, 3, version = "Director's Cut")
        assertIs<Verdict.Hide>(SpoilerShield.decide(scope, ConfirmedProgress(version = "Theatrical", season = 1, episode = 9)))
        assertEquals(Verdict.Show, SpoilerShield.decide(scope, ConfirmedProgress(version = "director's cut", season = 1, episode = 3)))
        assertIs<Verdict.Hide>(SpoilerShield.decide(scope, ConfirmedProgress(season = 1, episode = 9))) // version unknown
    }

    @Test
    fun previewsNeverLeakHiddenText() {
        val hidden = post(SpoilerScope.episode(3, 1))
        assertEquals(SpoilerShield.PLACEHOLDER, SpoilerShield.safePreview(hidden, ConfirmedProgress(season = 1, episode = 1)))
        assertEquals(SpoilerShield.PLACEHOLDER, SpoilerShield.safePreview(post(SpoilerScope.Unknown), ConfirmedProgress(finished = true)))
        assertEquals("Kairo dies in the finale", SpoilerShield.safePreview(hidden, ConfirmedProgress(season = 3, episode = 1)))
        assertEquals("Message removed", SpoilerShield.safePreview(post(SpoilerScope.None).copy(removed = "removed: rules", body = null), null))
    }

    @Test
    fun labelsNeverContainPostText() {
        assertEquals("Spoilers up to S2 E5", SpoilerShield.label(SpoilerScope.episode(2, 5)))
        assertEquals("Spoilers up to Vol. 3 Ch. 21", SpoilerShield.label(SpoilerScope.chapter(21.0, volume = 3)))
        assertEquals("Spoilers up to Ch. 1100.5", SpoilerShield.label(SpoilerScope.chapter(1100.5)))
    }
}
