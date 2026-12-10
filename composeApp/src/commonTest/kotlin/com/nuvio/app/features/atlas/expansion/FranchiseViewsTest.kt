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
}
