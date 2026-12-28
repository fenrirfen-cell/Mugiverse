package com.nuvio.app.mugi

import com.nuvio.app.readmode.heroTag
import kotlin.test.Test
import kotlin.test.assertEquals

class MugiHeroTest {
    @Test fun everyHeroLabelReadsTheSame() {
        assertEquals("#1 trending", heroTag("#1 TRENDING"))
        assertEquals("#2 popular", heroTag("Popular #2"))
        assertEquals("#1 kdrama movies", heroTag("#1 \u00b7 KDRAMA MOVIES"))
        assertEquals("New", heroTag("New"))
        assertEquals("#3", heroTag("#3"))
    }

    @Test fun picturesMeltIntoEachOtherOnASwipe() {
        assertEquals(1f, MugiHeroBackdrop.strength(2, 2f))
        assertEquals(0.5f, MugiHeroBackdrop.strength(2, 2.5f))
        assertEquals(0.5f, MugiHeroBackdrop.strength(3, 2.5f))
        assertEquals(0f, MugiHeroBackdrop.strength(0, 2f))
    }
}
