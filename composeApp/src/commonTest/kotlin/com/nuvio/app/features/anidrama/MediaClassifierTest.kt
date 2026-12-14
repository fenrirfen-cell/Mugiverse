package com.nuvio.app.features.anidrama

import kotlin.test.Test
import kotlin.test.assertEquals

class MediaClassifierTest {
    private fun tv(countries: List<String>, lang: String?, vararg genres: Int) = MediaClassifier.classifyTv(countries, lang, genres.toList())

    @Test
    fun japaneseAnimationIsAnimeOtherAnimationIsTv() {
        assertEquals(MediaClass.ANIME, tv(listOf("JP"), "ja", 16, 10759))
        assertEquals(MediaClass.TV, tv(listOf("US"), "en", 16, 35)) // SpongeBob stays on the TV calendar
        assertEquals(MediaClass.TV, tv(listOf("FR", "US"), "en", 16)) // Arcane
        assertEquals(MediaClass.ANIME, tv(emptyList(), "ja", 16))
    }

    @Test
    fun liveActionDramasByCountry() {
        assertEquals(MediaClass.K_DRAMA, tv(listOf("KR"), "ko", 18))
        assertEquals(MediaClass.C_DRAMA, tv(listOf("TW"), "zh", 18))
        assertEquals(MediaClass.C_DRAMA, tv(listOf("HK"), "cn", 18))
        assertEquals(MediaClass.J_DRAMA, tv(listOf("JP"), "ja", 18))
        assertEquals(MediaClass.OTHER_ASIAN_DRAMA, tv(listOf("TH"), "th", 18))
        assertEquals(MediaClass.K_DRAMA, tv(listOf("KR", "US"), "ko", 18)) // co-production with Korea
    }

    @Test
    fun languageOnlyWhenNoCountry() {
        assertEquals(MediaClass.TV, tv(listOf("US"), "ko", 18)) // a US show partly in Korean stays TV
        assertEquals(MediaClass.K_DRAMA, tv(emptyList(), "ko", 18))
        assertEquals(MediaClass.TV, tv(emptyList(), "en", 18))
        assertEquals(MediaClass.TV, tv(listOf("GB"), "en", 18))
    }

    @Test
    fun aniDramaShelves() {
        assertEquals(AniDramaRegion.KDrama, MediaClass.K_DRAMA.aniDramaRegion)
        assertEquals(null, MediaClass.OTHER_ASIAN_DRAMA.aniDramaRegion)
        assertEquals(null, MediaClass.TV.aniDramaRegion)
    }

    @Test
    fun animeFilms() {
        assertEquals(true, MediaClassifier.isAnimeFilm(listOf("JP"), "ja", listOf(16, 10749))) // Your Name
        assertEquals(false, MediaClassifier.isAnimeFilm(listOf("US"), "en", listOf(16))) // Toy Story stays a movie
        assertEquals(false, MediaClassifier.isAnimeFilm(listOf("KR"), "ko", listOf(18))) // Parasite stays a movie
        assertEquals(true, MediaClassifier.isAnimeFilm(emptyList(), "ja", listOf(16)))
    }
}
