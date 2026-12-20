package com.nuvio.app.features.anidrama

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnimeManifestTest {
    @Test fun animeIdsWithoutImdbIsAnime() = assertTrue(AniDramaRows.isAnimeManifest(listOf("series", "movie"), listOf("kitsu:", "mal:")))
    @Test fun mixedWithImdbStays() = assertFalse(AniDramaRows.isAnimeManifest(listOf("movie", "series"), listOf("tt", "kitsu:")))
    @Test fun onlyAnimeTypeIsAnime() = assertTrue(AniDramaRows.isAnimeManifest(listOf("anime"), emptyList()))
    @Test fun generalAddonStays() = assertFalse(AniDramaRows.isAnimeManifest(listOf("movie", "series"), listOf("tt")))
}
