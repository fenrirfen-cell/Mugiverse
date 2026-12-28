package com.nuvio.app.features.home

import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.readmode.FenrirHomeFilter
import kotlin.test.Test
import kotlin.test.assertEquals

/** Rows that show the same thing twice, whichever add-on, plugin or extension sent them (owner, Dec 27). */
class RowRepeatsTest {
    private fun show(id: String, name: String = "Show $id", year: String? = "2026", type: String = "series") = MetaPreview(id = id, type = type, name = name, releaseInfo = year)
    private fun row(key: String, items: List<MetaPreview>, title: String = "Row $key") = HomeCatalogSection(
        key = key, title = title, subtitle = "", addonName = "", items = items,
        target = CatalogTarget.Addon(manifestUrl = "https://example.com/manifest.json", contentType = "series", catalogId = key, supportsPagination = false),
    )
    private fun left(vararg rows: HomeCatalogSection, pinned: Set<String> = emptySet()) =
        FenrirHomeFilter.apply(HomeUiState(sections = rows.toList()), pinned).state.sections.map { it.key }
    private fun shows(r: IntRange) = r.map { show("$it") }

    @Test fun aRowWithTheSameShowsGoesAndTheFirstStays() = assertEquals(listOf("a"), left(row("a", shows(1..12)), row("b", shows(1..12).reversed())))

    @Test fun otherShowsStay() = assertEquals(listOf("a", "b"), left(row("a", shows(1..12)), row("b", shows(20..32))))

    @Test fun aFewSharedShowsAreFine() = assertEquals(listOf("a", "b"), left(row("a", shows(1..12)), row("b", shows(9..20))))

    /** Tantara, Gift and Sacred Jewel opened both rows. */
    @Test fun rowsThatLookTheSameNeedLessInCommon() {
        val b = shows(1..4) + shows(30..36)
        assertEquals(listOf("a"), left(row("a", shows(1..12)), row("b", b)))
        assertEquals(listOf("a", "b"), left(row("a", shows(1..12)), row("b", b.reversed())))
        assertEquals(listOf("a", "b"), left(row("a", shows(1..12)), row("b", shows(1..3) + shows(30..37))))
    }

    @Test fun theSameNameNeedsLessInCommonToo() {
        val b = shows(30..35) + shows(1..4)
        assertEquals(listOf("a"), left(row("a", shows(1..12), "Popular"), row("b", b, "Popular")))
        assertEquals(listOf("a", "b"), left(row("a", shows(1..12), "Popular"), row("b", b, "New")))
    }

    @Test fun halfTheSameIsARepeatUnlessTheListsAreOfAnotherKind() {
        val half = shows(30..34) + shows(1..5)
        assertEquals(listOf("a"), left(row("a", shows(1..12), "Kdrama Movies (Netflix)"), row("b", half, "Kdrama Movies (All Popular)")))
        assertEquals(listOf("a", "b"), left(row("a", shows(1..12), "Popular"), row("b", half, "Trending")))
        assertEquals(listOf("a", "b"), left(row("a", shows(1..12)), row("b", shows(30..35) + shows(1..4))))
    }

    @Test fun aTopListSharingWithSeveralRowsStays() =
        assertEquals(listOf("a", "b", "top"), left(row("a", shows(1..10)), row("b", shows(11..20)), row("top", shows(4..7) + shows(14..17) + shows(40..41))))

    @Test fun otherIdsMatchByName() {
        val other = (1..10).map { show("tmdb:$it", "SHOW $it!", null) }
        assertEquals(listOf("a"), left(row("a", shows(1..10)), row("b", other)))
    }

    /** Every Korean name used to turn into the same empty one, so two different rows counted as the same. */
    @Test fun koreanNamesAreRead() {
        val a = listOf("언더독", "선물", "거짓말", "괴담", "사랑").mapIndexed { i, n -> show("a$i", n) }
        val b = listOf("도깨비", "시그널", "미생", "비밀", "나무").mapIndexed { i, n -> show("b$i", n) }
        assertEquals(listOf("a", "b"), left(row("a", a), row("b", b)))
        assertEquals(listOf("a"), left(row("a", a), row("b", a.mapIndexed { i, m -> m.copy(id = "x$i") })))
    }

    @Test fun aRemakeOrAMovieIsNotTheSameShow() {
        assertEquals(listOf("a", "b"), left(row("a", shows(1..10)), row("b", (1..10).map { show("x$it", "Show $it", "2010") })))
        assertEquals(listOf("a"), left(row("a", shows(1..10)), row("b", (1..10).map { show("x$it", "Show $it", "2025") })))
        assertEquals(listOf("a", "b"), left(row("a", shows(1..10)), row("b", (1..10).map { show("$it", type = "movie") })))
    }

    @Test fun dubAndSubRowsBothStay() =
        assertEquals(listOf("a", "b"), left(row("a", shows(1..10), "Latest anime"), row("b", shows(1..10), "Latest anime (Dub)")))

    @Test fun aPinnedRowAlwaysStays() = assertEquals(listOf("a", "b"), left(row("a", shows(1..10)), row("b", shows(1..10)), pinned = setOf("b")))

    /** Pinning a row used to bring its copies back. */
    @Test fun aPinnedRowStillHidesItsCopies() = assertEquals(listOf("a", "c"), left(row("a", shows(1..10)), row("b", shows(1..10)), row("c", shows(20..30)), pinned = setOf("a")))

    @Test fun yourOwnServerIsLeftAlone() {
        val server = row("s", shows(1..10), "Popular").copy(target = CatalogTarget.Server("c", "l", "series"))
        assertEquals(listOf("s", "a"), left(server, row("a", shows(1..10), "Popular")))
        assertEquals(listOf("a", "s"), left(row("a", shows(1..10), "Popular"), server))
    }

    /** A slow add-on's row arrives above one you're looking at: yours stays, the late one is the copy. */
    @Test fun aRowOnScreenNeverGoesWhileLoading() {
        val page = RowRepeats.Page()
        val a = row("a", shows(1..10)); val b = row("b", shows(1..10)); val c = row("c", shows(20..30))
        fun now(loading: Boolean, vararg rows: HomeCatalogSection) = FenrirHomeFilter.apply(HomeUiState(sections = rows.toList(), isLoading = loading), emptySet(), page).state.sections.map { it.key }
        assertEquals(listOf("b"), now(true, b))
        assertEquals(listOf("b", "c"), now(true, a, b, c))
        assertEquals(listOf("b", "c"), now(false, a, b, c))
        // moved below by you, or loaded again: the first one in your order again
        assertEquals(listOf("c", "a"), now(false, c, a, b))
        assertEquals(listOf("a", "c"), now(true, a, b, c))
    }

    @Test fun shortRowsStay() = assertEquals(listOf("a", "b", "c"), left(row("a", shows(1..10)), row("b", shows(1..2)), row("c", emptyList())))

    @Test fun ourOwnRowsCountButAreNeverSkipped() {
        val own = RowToCompare("own", "Airing now", (1..10).map { RowTitle(setOf("tmdb:$it"), "Show $it", 2026, null) })
        assertEquals(listOf("b"), RowRepeats.split(listOf(row("a", shows(1..10)), row("b", shows(20..30))).map { it.toCompare() }, listOf(own)).kept.map { it.key })
    }

    @Test fun aHiddenRowSaysWhichRowItRepeats() {
        val hidden = FenrirHomeFilter.apply(HomeUiState(sections = listOf(row("a", shows(1..10), "Kdrama Series"), row("b", shows(1..10), "K-dramas - Latest")))).hidden
        assertEquals(listOf(HiddenRow("b", "K-dramas - Latest", "Kdrama Series", emptyList())), hidden)
    }

    /** Undo and Show are kept for the next start; the message is only for the first time. */
    @Test fun choicesAreSaved() {
        var saved = RepeatRows.Saved()
        RepeatRows.install(saved) { saved = it }
        val row = HiddenRow("b", "Latest", "Series", emptyList())
        RepeatRows.show(row)
        assertEquals(RepeatRows.Saved(on = true, told = true, shownAnyway = mapOf("b" to "Latest")), saved)
        assertEquals(listOf("a", "b"), left(row("a", shows(1..10)), row("b", shows(1..10)), pinned = RepeatRows.shownAnyway.value.keys))
        RepeatRows.hideAgain("b")
        RepeatRows.setOn(false)
        assertEquals(RepeatRows.Saved(on = false, told = true), saved)
        RepeatRows.report("home", listOf(row)); RepeatRows.report("anidrama", listOf(row))
        assertEquals(listOf(row), RepeatRows.all(RepeatRows.hidden.value))
        RepeatRows.report("home", emptyList()); RepeatRows.report("anidrama", emptyList())
        RepeatRows.install(RepeatRows.Saved()) {}
    }
}
