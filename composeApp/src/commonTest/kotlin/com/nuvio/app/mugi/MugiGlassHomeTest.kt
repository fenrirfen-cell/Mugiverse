package com.nuvio.app.mugi

import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.HomeUiState
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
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
        assertEquals(380.dp, mugiPopularHeight(900.dp, 190.dp, 96.dp, 1f))
    }

    private fun title(id: String, type: String) = MetaPreview(id = id, type = type, name = id, poster = "p")

    @Test
    fun enoughTitlesOnEveryTab() {
        val mixed = (1..40).map { title("$it", if (it % 5 == 0) "movie" else "series") }
        val kept = MugiWatch.enoughOfEach(mixed, 12)
        assertEquals(8, kept.count { it.type == "movie" })
        assertEquals(12, kept.count { it.type == "series" })
        assertEquals(8, MugiWatch.featured(kept, emptyList(), WatchKind.MOVIES).size)
        assertEquals(10, MugiWatch.featured(kept, emptyList(), WatchKind.TV_SHOWS).size)
        // this week's ranking comes first, in its own order, and never on the other tab
        val top = (1..10).map { title("top$it", "movie") }
        assertEquals(top, MugiWatch.featured(kept, emptyList(), WatchKind.MOVIES, top))
        assertEquals(10, MugiWatch.featured(kept, emptyList(), WatchKind.TV_SHOWS, top).count { it.type == "series" })
    }

    @Test
    fun rowsFillTheBigCardWhenItsListsHaveTooFew() {
        fun row(key: String, vararg items: MetaPreview) = HomeCatalogSection(
            key = key, title = key, subtitle = "", addonName = "a", target = CatalogTarget.Addon(manifestUrl = "a", contentType = "movie", catalogId = key), items = items.toList(),
        )
        val rows = listOf(row("x", title("a", "movie"), title("b", "movie")), row("y", title("c", "movie"), title("s", "series")))
        assertEquals(listOf("1", "a", "c", "b"), MugiWatch.featured(listOf(title("1", "movie")), rows, WatchKind.MOVIES).map { it.id })
        // the big card is switched off: it stays off
        assertTrue(MugiWatch.featured(emptyList(), rows, WatchKind.MOVIES).isEmpty())
    }

    @Test
    fun whatIsLeftInWords() {
        assertEquals("7% watched", MugiWatch.left(0, 0, 0.07f, upNext = false))
        assertEquals("Up next", MugiWatch.left(0, 0, 0f, upNext = true))
        assertEquals("", MugiWatch.left(0, 0, 0f, upNext = false))
        assertEquals("1h 5m left", MugiWatch.left(9_300_000, 5_400_000, 0.58f, upNext = false))
    }

    @Test
    fun smallTrailersAreNotPlayed() {
        assertTrue(MugiTrailerPreview.tooSmall(360))
        assertFalse(MugiTrailerPreview.tooSmall(720))
        assertFalse(MugiTrailerPreview.tooSmall(0))
    }

    @Test
    fun thisTabsOwnComeFirstInContinueWatching() {
        fun going(id: String, type: String) = ContinueWatchingItem(
            parentMetaId = id, parentMetaType = type, videoId = id, title = id, subtitle = "", imageUrl = null, resumePositionMs = 0, durationMs = 0, progressFraction = 0f,
        )
        val all = listOf(going("t1", "series"), going("m1", "movie"), going("t2", "series"))
        assertEquals(listOf("m1", "t1", "t2"), MugiWatch.resumeHere(all, WatchKind.MOVIES).map { it.parentMetaId })
        assertEquals(listOf("t1", "t2", "m1"), MugiWatch.resumeHere(all, WatchKind.TV_SHOWS).map { it.parentMetaId })
    }
}
