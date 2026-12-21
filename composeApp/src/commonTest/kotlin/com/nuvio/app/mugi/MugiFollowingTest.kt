package com.nuvio.app.mugi

import kotlin.test.Test
import kotlin.test.assertEquals

/** PDF p.8: one classification for Calendar, Following, My List and Surprise Me. */
class MugiFollowingTest {
    private fun cat(id: String, type: String, genres: List<String> = emptyList(), country: String? = null, language: String? = null) =
        MugiFollowing.categoryOf(id, type, genres, country, language)

    @Test fun animeIdsAreAnime() = assertEquals(MugiFollowing.ANIME, cat("kitsu:1376", "series"))
    @Test fun japaneseAnimationIsAnime() = assertEquals(MugiFollowing.ANIME, cat("tt5311514", "movie", listOf("Animation", "Drama"), "Japan"))
    @Test fun westernAnimationStaysTv() = assertEquals(MugiFollowing.TV, cat("tt11126994", "series", listOf("Animation"), "United States"))
    @Test fun westernAnimatedFilmIsMovie() = assertEquals(MugiFollowing.MOVIES, cat("tt2380307", "movie", listOf("Animation"), "United States"))
    @Test fun koreanLiveActionIsAsianDrama() = assertEquals(MugiFollowing.DRAMA, cat("tt10850932", "series", listOf("Drama"), "South Korea"))
    @Test fun thaiLiveActionIsAsianDrama() = assertEquals(MugiFollowing.DRAMA, cat("tmdb:1", "series", listOf("Romance"), "TH"))
    @Test fun usSitcomIsTv() = assertEquals(MugiFollowing.TV, cat("tt1442437", "series", listOf("Comedy"), "United States"))
    @Test fun missingMetadataFallsBackByType() {
        assertEquals(MugiFollowing.MOVIES, cat("tt0000001", "movie"))
        assertEquals(MugiFollowing.TV, cat("tt0000002", "series"))
    }

    @Test fun splitThisWeekAndLater() {
        val t = FollowedTitle("a", "series", "A", null, MugiFollowing.TV, "2026-12-01")
        val e = listOf(
            FollowingEntry(t, "2026-12-16", label = "S1 E2"),
            FollowingEntry(t, "2027-01-05", label = "S1 E5"),
            FollowingEntry(t, null, yearOnly = "2027", label = "Premiere · 2027"),
            FollowingEntry(t, "2026-11-01", label = "old"),
        )
        val (week, later) = MugiFollowing.split(e, "2026-12-14")
        assertEquals(listOf("S1 E2"), week.map { it.label })
        assertEquals(listOf("S1 E5", "Premiere · 2027"), later.map { it.label })
    }
}
