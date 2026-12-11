package com.nuvio.app.features.atlas.expansion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FranchiseViewsTest {

    private fun node(id: Int, date: String?, kind: MediaKind = MediaKind.ANIME, progress: NodeProgress = NodeProgress.NOT_STARTED) = UNode(
        key = "anilist:$id", provider = "anilist", providerId = "$id", kind = kind, format = "TV", title = "W$id", cover = null,
        date = date, dateText = date, precision = if (date == null) DatePrecision.NONE else DatePrecision.DAY, releaseStatus = "FINISHED",
        progress = progress, aniListId = id,
    )

    private fun link(a: Int, b: Int, t: LinkType) = ULink("anilist:$a", "anilist:$b", t, "AniList relations", retrievedAtMs = 0)

    // 1 → 2 → 3 main line (2 is root), 4 side story of 2, 5 alternative of 1, 6 manga source of 1
    private val u = Universe(
        rootKey = "anilist:2", title = "Story",
        nodes = listOf(
            node(1, "2010-01-01", progress = NodeProgress.WATCHED), node(2, "2012-01-01"), node(3, "2014-01-01"),
            node(4, "2013-01-01"), node(5, "2016-01-01"), node(6, "2008-01-01", MediaKind.MANGA, NodeProgress.NOT_TRACKED_HERE),
        ).associateBy { it.key },
        links = listOf(
            link(2, 1, LinkType.PREQUEL), link(2, 3, LinkType.SEQUEL), link(2, 4, LinkType.SIDE_STORY),
            link(1, 5, LinkType.ALTERNATIVE), link(1, 6, LinkType.SOURCE),
        ),
        gaps = emptyList(), fromCache = false,
    )

    @Test
    fun mainLineFollowsStatedLinksInOneMedium() {
        assertEquals(listOf("anilist:1", "anilist:2", "anilist:3"), FranchiseViews.mainLine(u, "anilist:2"))
    }

    @Test
    fun forksStopTheWalk() {
        val forked = u.copy(links = u.links + link(2, 7, LinkType.SEQUEL), nodes = u.nodes + ("anilist:7" to node(7, "2015-01-01")))
        assertEquals(listOf("anilist:1", "anilist:2"), FranchiseViews.mainLine(forked, "anilist:2"))
    }

    @Test
    fun rolesViewsAndMembership() {
        val wiki = KnowledgeBase.FranchiseInfo("Q1", "Story franchise", listOf(KnowledgeBase.FranchiseMember(1, true, "Q9", "First generation", "2010"), KnowledgeBase.FranchiseMember(99, true, null, null, "2020")))
        val items = FranchiseViews.items(u, "anilist:2", wiki, personal = listOf(77))
        val byKey = items.associateBy { it.key }
        assertEquals(FranchiseViews.Role.EXTRA, byKey.getValue("anilist:4").role)
        assertEquals(FranchiseViews.Role.ALTERNATE, byKey.getValue("anilist:5").role)
        assertEquals(FranchiseViews.Role.ADAPTATION, byKey.getValue("anilist:6").role)
        assertEquals(FranchiseViews.Role.MEMBER, byKey.getValue("anilist:99").role) // membership is not continuity
        assertEquals(FranchiseViews.Role.PERSONAL, byKey.getValue("anilist:77").role)
        assertEquals("First generation", byKey.getValue("anilist:1").generation)
        val main = FranchiseViews.mainLine(u, "anilist:2")
        assertEquals(listOf("anilist:1", "anilist:2", "anilist:3"), FranchiseViews.storyOrder(items, main)!!.map { it.key })
        assertEquals("anilist:6", FranchiseViews.releaseOrder(items).first().key)
        // recommended: the side story right after the part it belongs to
        val rec = FranchiseViews.recommended(u, items, main).map { it.key }
        assertEquals(listOf("anilist:1", "anilist:2", "anilist:4", "anilist:3"), rec.take(4))
        assertEquals(1 to 5, FranchiseViews.watchedCount(items))
    }

    @Test
    fun seasonsOfOneShowCountOnce() {
        val items = FranchiseViews.items(u, "anilist:2", null, emptyList())
        assertEquals(3, FranchiseViews.countShows(items) { if (it in 1..3) 500 else null })
    }

    @Test
    fun noStoryOrderWithoutAChain() {
        assertNull(FranchiseViews.storyOrder(emptyList(), listOf("anilist:2")))
    }

    @Test
    fun correctionsAreParsedAndAppliedOnlyBetweenKnownWorks() {
        val c = KbCorrections.parse(
            """{"schema":1,"version":2,"links":[{"op":"remove","from":"anilist:2","to":"anilist:4","type":"SIDE_STORY"},
               {"op":"add","from":"anilist:3","to":"anilist:5","type":"SEQUEL"},{"op":"add","from":"anilist:3","to":"anilist:404","type":"SEQUEL"},
               {"op":"zap","from":"anilist:1","to":"anilist:2","type":"SEQUEL"}],"franchise":[{"op":"remove","franchise":"Q1","al":99}]}""",
        )
        assertNotNull(c)
        assertEquals(3, c.links.size) // unknown op dropped
        val fixed = KbCorrections.apply(u, c)
        assertTrue(fixed.links.none { it.from == "anilist:2" && it.to == "anilist:4" })
        assertTrue(fixed.links.any { it.from == "anilist:3" && it.to == "anilist:5" && it.source == KbCorrections.SOURCE })
        assertTrue(fixed.links.none { it.to == "anilist:404" })
        val wiki = KnowledgeBase.FranchiseInfo("Q1", "S", listOf(KnowledgeBase.FranchiseMember(99, true, null, null, null)))
        assertEquals(0, KbCorrections.apply(wiki, c)!!.members.size)
        assertNull(KbCorrections.parse("""{"schema":2}"""))
    }

    // A TMDB show: the series and its seasons (stated by TMDB's season list), plus specials
    private fun tv(n: Int?, progress: NodeProgress) = UNode(
        key = if (n == null) "tmdb:tv:9" else "tmdb:tv:9:s$n", provider = "TMDB", providerId = "9", kind = MediaKind.TV,
        format = when (n) { null -> "Series"; 0 -> "Specials"; else -> "Season $n" }, title = if (n == null) "Show" else "Season $n", cover = null,
        date = n?.takeIf { it > 0 }?.let { "20${10 + it}-01-01" }, dateText = n?.takeIf { it > 0 }?.let { "20${10 + it}-01-01" },
        precision = DatePrecision.DAY, releaseStatus = null, progress = progress, openId = "tmdb:9", openType = "series",
    )
    private val show = Universe(
        rootKey = "tmdb:tv:9", title = "Show",
        nodes = listOf(tv(null, NodeProgress.STARTED), tv(1, NodeProgress.WATCHED), tv(2, NodeProgress.WATCHED), tv(3, NodeProgress.STARTED), tv(0, NodeProgress.NOT_STARTED)).associateBy { it.key },
        links = (1..3).map { ULink("tmdb:tv:9", "tmdb:tv:9:s$it", LinkType.SEASON, "TMDB seasons", retrievedAtMs = 0) } +
            ULink("tmdb:tv:9", "tmdb:tv:9:s0", LinkType.SPECIALS, "TMDB seasons", retrievedAtMs = 0) +
            listOf(1 to 2, 2 to 3).map { (a, b) -> ULink("tmdb:tv:9:s$a", "tmdb:tv:9:s$b", LinkType.SEQUEL, "TMDB season order", retrievedAtMs = 0) },
        gaps = emptyList(), fromCache = false,
    )

    @Test
    fun seasonsAreSeasonsOfTheirSeries_notSideStoriesOrSequels() {
        val items = FranchiseViews.items(show, show.rootKey, null, emptyList())
        val byKey = items.associateBy { it.key }
        (1..3).forEach { assertEquals(FranchiseViews.Role.SEASON, byKey.getValue("tmdb:tv:9:s$it").role) }
        (1..3).forEach { assertEquals("tmdb:tv:9", byKey.getValue("tmdb:tv:9:s$it").parentKey) }
        assertEquals(FranchiseViews.Role.EXTRA, byKey.getValue("tmdb:tv:9:s0").role) // specials stay optional
        assertTrue(byKey.getValue("tmdb:tv:9").container)
        assertEquals(3, FranchiseViews.seasonCount(items)) // Specials are not a season
        // story: the series, then its numbered seasons (no specials)
        val story = FranchiseViews.storyOrder(items, FranchiseViews.mainLine(show, show.rootKey))!!.map { it.key }
        assertEquals(listOf("tmdb:tv:9", "tmdb:tv:9:s1", "tmdb:tv:9:s2", "tmdb:tv:9:s3"), story)
        // counted once: one show; watched counts seasons, never the series on top of them
        assertEquals(1, FranchiseViews.countShows(items) { null })
        assertEquals(2 to 3, FranchiseViews.watchedCount(items.filter { it.role != FranchiseViews.Role.EXTRA }))
        // nested: one card with three seasons under it; every work once
        val storyItems = FranchiseViews.storyOrder(items, listOf("tmdb:tv:9"))!!
        val nested = FranchiseViews.nest(storyItems, storyItems)
        assertEquals(1, nested.size)
        assertEquals(listOf("tmdb:tv:9:s1", "tmdb:tv:9:s2", "tmdb:tv:9:s3"), nested.single().second.map { it.key })
        // the watch guide keeps every season
        val guide = FranchiseViews.recommended(show, items, FranchiseViews.mainLine(show, show.rootKey)).map { it.key }
        assertTrue(guide.containsAll(listOf("tmdb:tv:9:s1", "tmdb:tv:9:s2", "tmdb:tv:9:s3", "tmdb:tv:9:s0")))
        assertEquals(guide.size, guide.toSet().size)
    }

    @Test
    fun aniListSeasonsOfOneTmdbShowGoUnderTheEarliest() {
        val items = FranchiseViews.items(u, "anilist:2", null, emptyList())
        val grouped = FranchiseViews.groupSeasons(items) { if (it in 1..3) 500 else null }
        val byKey = grouped.associateBy { it.key }
        assertNull(byKey.getValue("anilist:1").parentKey)
        assertEquals("anilist:1", byKey.getValue("anilist:2").parentKey)
        assertEquals("anilist:1", byKey.getValue("anilist:3").parentKey)
        assertNull(byKey.getValue("anilist:4").parentKey) // a side story is never folded into the series
        val nested = FranchiseViews.nest(FranchiseViews.storyOrder(grouped, listOf("anilist:1", "anilist:2", "anilist:3"))!!, grouped)
        assertEquals(1, nested.size)
        assertEquals(2, nested.single().second.size)
    }

    @Test
    fun relatedGroupsWorksByKindOnce() {
        val wiki = KnowledgeBase.FranchiseInfo("Q1", "Story franchise", listOf(KnowledgeBase.FranchiseMember(99, true, null, null, "2020")))
        val related = FranchiseViews.related(FranchiseViews.items(u, "anilist:2", wiki, personal = listOf(77)))
        val labels = related.map { it.first }
        assertEquals(listOf("Specials & side stories", "Alternate versions", "Adaptations", "Franchise members — not sequels", "Your grouping — not verified"), labels)
        val all = related.flatMap { it.second }.map { it.key }
        assertEquals(all.size, all.toSet().size)
        assertTrue("anilist:2" !in all)
    }
}
