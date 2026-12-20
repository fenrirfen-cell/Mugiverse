package com.nuvio.app.readmode

import com.nuvio.app.readmode.FenrirSourceSections.Section
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FenrirSourceSectionsTest {
    private val auto = FenrirSourceSections::auto

    @Test fun aniyomiIsAlwaysAnime() = assertEquals(Section.ANIME, auto("Whatever", emptySet(), true))

    @Test fun cloudStreamByDeclaredTypes() {
        assertEquals(Section.ANIME, auto("Site", setOf("Anime", "AnimeMovie", "OVA"), false))
        assertEquals(Section.DRAMA, auto("Site", setOf("AsianDrama"), false))
        assertEquals(Section.CINEMA, auto("Site", setOf("Movie", "TvSeries"), false))
        // general sites that also list anime stay in Cinema
        assertEquals(Section.CINEMA, auto("HiAnime", setOf("Movie", "TvSeries", "Anime"), false))
    }

    @Test fun noTypesFallsBackToTheName() {
        assertEquals(Section.ANIME, auto("Aniwatch", emptySet(), false))
        assertEquals(Section.DRAMA, auto("KissKH", emptySet(), false))
        assertEquals(Section.CINEMA, auto("SuperStream", emptySet(), false))
    }

    @Test fun pickerSectionsGroupAnimeWithDrama() {
        assertTrue(FenrirSourceSections.matches(Section.DRAMA, Section.ANIME))
        assertTrue(FenrirSourceSections.matches(Section.ANIME, Section.ANIME))
        assertFalse(FenrirSourceSections.matches(Section.ANIME, Section.CINEMA))
        assertTrue(FenrirSourceSections.matches(Section.CINEMA, null))
    }

    @Test fun ownersChoiceWins() {
        val src = FenrirHomeSource(id = "x", name = "Aniwatch", subtitle = "")
        FenrirSourceSections.set("k", Section.CINEMA)
        assertEquals(Section.CINEMA, FenrirSourceSections.of("k", src, false))
        FenrirSourceSections.set("k", null)
        assertEquals(Section.ANIME, FenrirSourceSections.of("k", src, false))
    }
}
