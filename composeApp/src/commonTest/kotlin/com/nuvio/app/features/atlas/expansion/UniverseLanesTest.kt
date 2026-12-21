package com.nuvio.app.features.atlas.expansion

import kotlin.test.Test
import kotlin.test.assertEquals

class UniverseLanesTest {
    private fun node(key: String, date: String?, kind: MediaKind = MediaKind.ANIME, title: String = key, progress: NodeProgress = NodeProgress.NOT_STARTED) = UNode(
        key = key, provider = "AniList", providerId = key, kind = kind, format = "TV", title = title, cover = null,
        date = date, dateText = date, precision = DatePrecision.DAY, releaseStatus = null, progress = progress,
    )

    private fun link(from: String, to: String, t: LinkType) = ULink(from, to, t, "AniList relations", retrievedAtMs = 0)

    @Test
    fun haikyuuSequelsAreTheMainStory_extrasAndMangaHaveTheirOwnLanes() {
        val nodes = listOf(
            node("s1", "2014-04-06"), node("s2", "2015-10-04"), node("s3", "2016-10-08"),
            node("ova", "2015-05-04"), node("manga", "2012-02-20", MediaKind.MANGA),
        ).associateBy { it.key }
        val u = Universe(
            "s2", "Haikyuu!!", nodes,
            listOf(
                link("s2", "s1", LinkType.PREQUEL), link("s2", "s3", LinkType.SEQUEL),
                link("s1", "ova", LinkType.SIDE_STORY), link("s1", "manga", LinkType.SOURCE),
                // the sequel is also reachable through the OVA: it still belongs to the main story
                link("ova", "s3", LinkType.SEQUEL),
            ),
            emptyList(), false,
        )
        val lanes = universeLanes(u).associate { it.lane to it.nodes.map { n -> n.key } }
        assertEquals(listOf("s1", "s2", "s3"), lanes[UniverseLane.MAIN])
        assertEquals(listOf("ova"), lanes[UniverseLane.EXTRAS])
        assertEquals(listOf("manga"), lanes[UniverseLane.FORMATS])
    }

    @Test
    fun aTvShowIsItsSeasons_theSeriesContainerIsNotATile() {
        val show = node("tmdb:tv:1", "2007-05-01", MediaKind.TV, "Modern Family")
        val s1 = node("tmdb:tv:1:s1", "2009-09-23", MediaKind.TV, "Season 1")
        val s2 = node("tmdb:tv:1:s2", "2010-09-22", MediaKind.TV, "Season 2")
        val sp = node("tmdb:tv:1:s0", "2010-01-01", MediaKind.TV, "Specials")
        val u = Universe(
            "tmdb:tv:1:s2", "Modern Family", listOf(show, s1, s2, sp).associateBy { it.key },
            listOf(
                link("tmdb:tv:1", "tmdb:tv:1:s1", LinkType.SEASON), link("tmdb:tv:1", "tmdb:tv:1:s2", LinkType.SEASON),
                link("tmdb:tv:1", "tmdb:tv:1:s0", LinkType.SPECIALS), link("tmdb:tv:1:s1", "tmdb:tv:1:s2", LinkType.SEQUEL),
            ),
            emptyList(), false,
        )
        val lanes = universeLanes(u).associate { it.lane to it.nodes.map { n -> n.key } }
        assertEquals(listOf("tmdb:tv:1:s1", "tmdb:tv:1:s2"), lanes[UniverseLane.SEASONS])
        assertEquals(listOf("tmdb:tv:1:s0"), lanes[UniverseLane.EXTRAS])
        assertEquals(null, lanes[UniverseLane.MAIN])
        assertEquals(3, universeLanes(u).sumOf { it.nodes.size })
    }

    @Test
    fun theSameWorkListedTwiceIsShownOnce_withItsProgress() {
        val a = node("anilist:1", "2010-04-05", title = "Beyblade: Metal Fusion")
        val b = node("anilist:2", "2010-04-05", title = "Beyblade: Metal Fusion ", progress = NodeProgress.STARTED)
        val u = Universe("anilist:1", "Beyblade", listOf(a, b).associateBy { it.key }, listOf(link("anilist:1", "anilist:2", LinkType.ALTERNATIVE)), emptyList(), false)
        val all = universeLanes(u).flatMap { it.nodes }
        assertEquals(listOf("anilist:2"), all.map { it.key })
    }
}
