package com.nuvio.app.features.atlas

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AtlasGraphTest {
    private fun e(key: String, role: AtlasRole, status: AtlasStatus) = AtlasEntry(
        key = key, title = key, poster = null, date = null, relation = AtlasRelation.SEQUEL, role = role,
        status = status, source = AtlasSource.ANILIST, openId = key, openType = "series",
    )

    private val f = AtlasFranchise(
        key = "x", title = "X", kind = "Anime", poster = null, gaps = emptyList(), fromCache = false,
        entries = listOf(
            e("s1", AtlasRole.MAIN, AtlasStatus.WATCHED),
            e("s2", AtlasRole.MAIN, AtlasStatus.NOT_STARTED),
            e("s3", AtlasRole.MAIN, AtlasStatus.UPCOMING),
            e("ova", AtlasRole.OPTIONAL, AtlasStatus.NOT_STARTED),
            e("recap", AtlasRole.SKIPPABLE, AtlasStatus.NOT_STARTED),
            e("nodate", AtlasRole.MAIN, AtlasStatus.UNKNOWN),
        ),
    )

    @Test
    fun mainAndOptionalCountedSeparatelyAndUpcomingNeverCounts() {
        assertEquals(AtlasProgress(1, 2), f.main) // upcoming + unknown-date excluded
        assertEquals(AtlasProgress(0, 1), f.optional) // recaps aren't extras
    }

    @Test
    fun unexploredListsUnwatchedAndUpcomingButNotUnknown() {
        val keys = f.unexplored.map { it.key }
        // announced entries without a confirmed date come last (their order isn't known yet)
        assertEquals(listOf("s2", "ova", "recap", "s3"), keys)
        assertTrue("nodate" !in keys)
    }

    // Haikyu!!-shaped franchise: extras placed after the entry they're linked to, not at the end
    private fun d(key: String, date: String?, role: AtlasRole = AtlasRole.MAIN, status: AtlasStatus = AtlasStatus.NOT_STARTED,
                  anchor: String? = null, alt: List<String> = emptyList(), dateText: String? = null) = AtlasEntry(
        key = key, title = key, poster = null, date = date, relation = AtlasRelation.STORY, role = role, status = status,
        source = AtlasSource.ANILIST, openId = key, openType = "series", anchor = anchor, altAnchors = alt, dateText = dateText,
    )

    private val h = AtlasFranchise(
        key = "h", title = "H", kind = "Anime", poster = null, gaps = emptyList(), fromCache = false,
        entries = listOf(
            d("s1", "2014-04-06"), d("s2", "2015-10-04"), d("s3", "2016-10-08"), d("s4", "2020-01-11"),
            d("lev", "2014-12-01", AtlasRole.OPTIONAL, anchor = "s1", alt = listOf("s2")),
            d("marks", "2016-05-01", AtlasRole.OPTIONAL, anchor = "s2"),
            d("landair", "2020-01-10", AtlasRole.OPTIONAL, anchor = "s3"),
            d("recap", "2017-01-01", AtlasRole.SKIPPABLE, anchor = "s2"),
            d("monsters", null, AtlasRole.OPTIONAL, AtlasStatus.UPCOMING, anchor = "s4", dateText = "2027"),
        ),
        tracks = listOf(AtlasTrack("Story order", AtlasConfidence.COMMUNITY, listOf("AniList"), listOf("s1", "s2", "s3", "s4"))),
    )

    @Test
    fun completeStoryPlacesExtrasAfterTheirEntryNotAtTheEnd() {
        val p = h.path(AtlasView.COMPLETE, recaps = false)
        assertEquals(listOf("s1", "lev", "s2", "marks", "s3", "landair", "s4"), p.placed.map { it.key })
        // announced with only a year: kept apart with its partial date, never placed
        assertEquals(listOf("monsters"), p.announced.map { it.key })
        assertEquals("2027", p.announced.single().dateText)
    }

    @Test
    fun recapsAreIndependentlyToggleable() {
        val with = h.path(AtlasView.COMPLETE, recaps = true).placed.map { it.key }
        assertEquals(listOf("s1", "lev", "s2", "marks", "recap", "s3", "landair", "s4"), with)
    }

    @Test
    fun mainStoryAndReleaseOrderViews() {
        assertEquals(listOf("s1", "s2", "s3", "s4"), h.path(AtlasView.MAIN, recaps = true).placed.map { it.key })
        assertEquals(
            listOf("s1", "lev", "s2", "marks", "s3", "landair", "s4"),
            h.path(AtlasView.RELEASE, recaps = false).placed.map { it.key },
        )
    }

    @Test
    fun startedEntriesCountedApartFromCompleted() {
        val g = f.copy(entries = f.entries + e("s4", AtlasRole.MAIN, AtlasStatus.STARTED))
        assertEquals(AtlasProgress(1, 3, started = 1), g.main) // episode 1 watched is "in progress", never "completed"
    }
}
