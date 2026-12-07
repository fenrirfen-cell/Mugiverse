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
        assertEquals(listOf("s2", "s3", "ova", "recap"), keys)
        assertTrue("nodate" !in keys)
    }
}
