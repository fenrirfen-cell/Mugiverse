package com.nuvio.app.readmode

import kotlin.test.Test
import kotlin.test.assertEquals

/** A plugin's or extension's own page. */
class FenrirSourceRepeatRowsTest {
    private fun row(title: String, r: IntRange, badge: String? = null) =
        FenrirHomeRow(title, title, "", r.map { FenrirHomeItem(FenrirPluginHit("Site|$it", "Site", "Show $it", null), badge = badge) })

    @Test fun theSameListUnderTwoHeadingsShowsOnce() = assertEquals(
        listOf("Latest", "Movies"),
        FenrirSourceHome.split("Site", listOf(row("Latest", 1..12), row("New today", 1..12), row("Movies", 40..50))).kept.map { it.title },
    )

    @Test fun subAndDubStay() = assertEquals(2, FenrirSourceHome.split("Site", listOf(row("Latest", 1..12, "SUB"), row("New", 1..12, "DUB"))).kept.size)
}
