package com.nuvio.app.mugi

import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.HomeUiState
import com.nuvio.app.features.home.MetaPreview
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MugiGlassHomeTest {
    private fun source(name: String, pin: Int = Int.MAX_VALUE) = MugiPillSource(name, name, null, MugiSourceKind.CLOUDSTREAM, null, null, pin)

    @Test
    fun pinnedThenMostUsedThenByName() {
        val list = listOf(source("Zeta"), source("alpha"), source("Beta"), source("Pin", pin = 0))
        assertEquals(listOf("Pin", "Zeta", "alpha", "Beta"), MugiSourcePills.order(list, mapOf("Zeta" to 4)).map { it.name })
    }

    @Test
    fun threeOnTheSmallScreenMoreWhenOpened() {
        assertEquals(3, MugiSourcePills.atOnce(296f))
        assertEquals(5, MugiSourcePills.atOnce(700f))
    }

    @Test
    fun savedUseIsReadBack() {
        assertEquals(mapOf("Harbor" to 3, "ay:12" to 1), MugiSourceUse.read("3\tHarbor\nbroken\n1\tay:12\n"))
        assertEquals(emptyMap(), MugiSourceUse.read(null))
    }

    @Test
    fun oneAddonShowsOnlyItsRows() {
        fun row(url: String, id: String, type: String) = HomeCatalogSection(
            key = "$url:$id", title = id, subtitle = "", addonName = url,
            target = CatalogTarget.Addon(manifestUrl = url, contentType = type, catalogId = id),
            items = listOf(MetaPreview(id = id, type = type, name = id, poster = "p")),
        )
        val all = HomeUiState(sections = listOf(row("b", "2", "movie")))
        val one = MugiStremioHome.only(all, "a", MugiStremioHome.Page("a", loading = false, sections = listOf(row("a", "1", "movie"), row("a", "3", "series"))))
        assertEquals(listOf("a:1", "a:3"), one.sections.map { it.key })
        assertEquals(listOf("1", "3"), one.heroItems.map { it.id })
        assertEquals(all, MugiStremioHome.only(all, null, null))
        // another add-on's page is still there for a moment: nothing of it shows
        val late = MugiStremioHome.only(all, "a", MugiStremioHome.Page("b", loading = false, sections = all.sections))
        assertTrue(late.isLoading && late.sections.isEmpty())
    }

    @Test
    fun trailersOnlyWhereAllowed() {
        assertTrue(MugiTrailerPreview.allowed(on = true, onMobileData = false, metered = false, reduceMotion = false, supported = true))
        assertFalse(MugiTrailerPreview.allowed(on = true, onMobileData = false, metered = true, reduceMotion = false, supported = true))
        assertTrue(MugiTrailerPreview.allowed(on = true, onMobileData = true, metered = true, reduceMotion = false, supported = true))
        assertFalse(MugiTrailerPreview.allowed(on = false, onMobileData = true, metered = false, reduceMotion = false, supported = true))
        assertFalse(MugiTrailerPreview.allowed(on = true, onMobileData = true, metered = false, reduceMotion = true, supported = true))
    }

    @Test
    fun longNamesGetSmallerLetters() {
        assertTrue(mugiTitleSize("Dune") > mugiTitleSize("The Lord of the Rings"))
        assertTrue(mugiTitleSize("The Lord of the Rings") > mugiTitleSize("The Lord of the Rings: The Return of the King"))
    }

    @Test
    fun starterAddonsOnlyForNewPeople() {
        assertTrue(MugiStarterAddons.wanted(due = true, addons = 0, plugins = 0))
        assertFalse(MugiStarterAddons.wanted(due = false, addons = 0, plugins = 0))
        assertFalse(MugiStarterAddons.wanted(due = true, addons = 1, plugins = 0))
        assertFalse(MugiStarterAddons.wanted(due = true, addons = 0, plugins = 2))
    }

    @Test
    fun continueWatchingShowsUnderTheBigCard() {
        // the closed Fold: header, card, space and the next card's name end above the bottom bar
        val card = mugiPopularHeight(573.dp, 190.dp, 96.dp, 1f)
        assertTrue(190.dp + card + MugiGlassCards.gap + 46.dp <= 573.dp - 96.dp)
        assertEquals(320.dp, mugiPopularHeight(900.dp, 190.dp, 96.dp, 1f))
    }
}
