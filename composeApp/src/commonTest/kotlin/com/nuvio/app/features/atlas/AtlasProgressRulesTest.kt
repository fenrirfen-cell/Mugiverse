package com.nuvio.app.features.atlas

import com.nuvio.app.features.atlas.expansion.DatePrecision
import com.nuvio.app.features.atlas.expansion.LinkType
import com.nuvio.app.features.atlas.expansion.MediaKind
import com.nuvio.app.features.atlas.expansion.NodeProgress
import com.nuvio.app.features.atlas.expansion.ULink
import com.nuvio.app.features.atlas.expansion.UNode
import com.nuvio.app.features.atlas.expansion.Universe
import com.nuvio.app.features.atlas.expansion.overlayProgress
import com.nuvio.app.features.watched.WatchedItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Owner's recording (Dec 11): SpongeBob "0 completed" with six Season 2 episodes watched, Beyblade "0 of 6" with 29
 * Metal Fusion episodes, Haikyuu Season 3 "Completed" in Story Paths but "In progress" in Story Memory.
 */
class AtlasProgressRulesTest {

    private fun season(n: Int, eps: Int, watched: Int, status: AtlasStatus, role: AtlasRole = AtlasRole.MAIN) = AtlasEntry(
        key = "tmdb:tv:1:s$n", title = "Season $n", poster = null, date = "2000-01-0${n.coerceIn(1, 9)}",
        relation = if (n == 0) AtlasRelation.SPECIALS else AtlasRelation.SEASON, role = role, status = status,
        source = AtlasSource.TMDB, openId = "tmdb:1", openType = "series", seasonNumber = n,
        unitsWatched = watched.takeIf { it > 0 }, unitsTotal = eps,
    )

    @Test
    fun spongeBob_sixEpisodesOfSeasonTwo_areNotZeroProgress() {
        val entries = listOf(
            season(1, 41, 0, AtlasStatus.NOT_STARTED), season(2, 36, 6, AtlasStatus.STARTED),
            season(3, 37, 0, AtlasStatus.NOT_STARTED), season(0, 113, 0, AtlasStatus.NOT_STARTED, AtlasRole.OPTIONAL),
        )
        val s = AtlasProgressRules.summary(entries)
        assertEquals(0, s.finished)
        assertEquals(1, s.inProgress)
        assertEquals(6, s.episodesWatched)
        assertEquals(41 + 36 + 37, s.episodesTotal) // specials are optional, not in the main count
        assertEquals("0 of 3 seasons finished · 1 in progress · 6 of 114 episodes", AtlasProgressRules.line(s))
        assertTrue(s.fraction > 0f)
    }

    @Test
    fun episodesFromHistory_orATrackersSingleMark() {
        assertEquals(29, AtlasProgressRules.knownEpisodes((1..29).toSet()))
        assertEquals(3, AtlasProgressRules.knownEpisodes(setOf(1, 5, 9))) // gaps stay gaps
        assertEquals(12, AtlasProgressRules.knownEpisodes(setOf(12))) // a tracker's count: episodes 1..12
        assertTrue(AtlasProgressRules.fromTrackerCount(setOf(12)))
        assertFalse(AtlasProgressRules.fromTrackerCount(setOf(1, 2)))
        assertEquals(1, AtlasProgressRules.knownEpisodes(setOf(1)))
    }

    @Test
    fun startedIsNotFinished_unknownLengthStaysInProgress() {
        assertEquals(AtlasStatus.STARTED, AtlasProgressRules.status(5, 10, false, AtlasStatus.NOT_STARTED))
        assertEquals(AtlasStatus.WATCHED, AtlasProgressRules.status(10, 10, false, AtlasStatus.NOT_STARTED))
        assertEquals(AtlasStatus.STARTED, AtlasProgressRules.status(30, null, false, AtlasStatus.NOT_STARTED))
        assertEquals(AtlasStatus.WATCHED, AtlasProgressRules.status(1, null, true, AtlasStatus.NOT_STARTED)) // a movie
        assertEquals(AtlasStatus.UPCOMING, AtlasProgressRules.status(0, 12, false, AtlasStatus.UPCOMING))
    }

    @Test
    fun animeEpisodesByIdIncludingKitsuAndMal() {
        fun w(id: String, ep: Int?) = WatchedItem(id = id, type = "series", name = "x", episode = ep, season = 1, markedAtEpochMs = 0)
        val (ani, mal) = AtlasProgressRules.animeEpisodes(
            listOf(w("anilist:20464", 1), w("anilist:20464", 2), w("kitsu:8671", 3), w("mal:20583", 7), w("tt123", 1)),
            kitsuToAniList = mapOf(8671 to 20464),
        )
        assertEquals(setOf(1, 2, 3), ani[20464])
        assertEquals(setOf(7), mal[20583])
        assertEquals(1, ani.size)
    }

    private fun node(key: String, progress: NodeProgress, eps: Int? = null, watched: Int = 0, kind: MediaKind = MediaKind.ANIME) = UNode(
        key = key, provider = "AniList", providerId = key, kind = kind, format = "TV", title = key, cover = null,
        date = null, dateText = null, precision = DatePrecision.NONE, releaseStatus = null, episodes = eps,
        progress = progress, watchedUnits = watched,
    )

    @Test
    fun universeTakesTheAtlasAnswerForTheSameEntry() {
        // Haikyuu watched through ids the Universe repository can't read alone: the Atlas graph knows
        val u = Universe(
            "anilist:1", "Haikyu!!",
            listOf(node("anilist:1", NodeProgress.NOT_STARTED, 25), node("anilist:2", NodeProgress.NOT_STARTED, 25), node("anilist:3", NodeProgress.NOT_STARTED, 10), node("anilist:9", NodeProgress.NOT_TRACKED_HERE, kind = MediaKind.MANGA)).associateBy { it.key },
            listOf(ULink("anilist:1", "anilist:2", LinkType.SEQUEL, "AniList relations", retrievedAtMs = 0)), emptyList(), false,
        )
        fun e(key: String, st: AtlasStatus, w: Int?) = AtlasEntry(key, key, null, null, AtlasRelation.STORY, AtlasRole.MAIN, st, AtlasSource.ANILIST, openId = key, openType = "series", unitsWatched = w, unitsTotal = 25)
        val out = overlayProgress(u, mapOf("anilist:1" to e("anilist:1", AtlasStatus.WATCHED, 25), "anilist:2" to e("anilist:2", AtlasStatus.STARTED, 6)))
        assertEquals(NodeProgress.WATCHED, out.nodes["anilist:1"]!!.progress)
        assertEquals(NodeProgress.STARTED, out.nodes["anilist:2"]!!.progress)
        assertEquals(6, out.nodes["anilist:2"]!!.watchedUnits)
        assertEquals(NodeProgress.NOT_STARTED, out.nodes["anilist:3"]!!.progress)
        assertEquals(NodeProgress.NOT_TRACKED_HERE, out.nodes["anilist:9"]!!.progress) // reading stays apart
        val sp = out.screenProgress
        assertEquals(1, sp.finished); assertEquals(1, sp.inProgress); assertEquals(3, sp.entries)
        assertEquals(31, sp.episodesWatched)
    }

    @Test
    fun overlayNeverMovesProgressBackwards() {
        val u = Universe("a", "A", mapOf("a" to node("a", NodeProgress.WATCHED, 12, 12)), emptyList(), emptyList(), false)
        val e = AtlasEntry("a", "a", null, null, AtlasRelation.STORY, AtlasRole.MAIN, AtlasStatus.STARTED, AtlasSource.ANILIST, openId = "a", openType = "series", unitsWatched = 3, unitsTotal = 12)
        assertEquals(NodeProgress.WATCHED, overlayProgress(u, mapOf("a" to e)).nodes["a"]!!.progress)
    }

    @Test
    fun seriesContainerIsNotCountedAsAnEntry() {
        val show = node("tmdb:tv:1", NodeProgress.STARTED, kind = MediaKind.TV)
        val s1 = node("tmdb:tv:1:s1", NodeProgress.STARTED, 51, 29, MediaKind.TV)
        val s2 = node("tmdb:tv:1:s2", NodeProgress.NOT_STARTED, 51, 0, MediaKind.TV)
        val u = Universe("tmdb:tv:1", "Beyblade", listOf(show, s1, s2).associateBy { it.key },
            listOf(ULink("tmdb:tv:1", "tmdb:tv:1:s1", LinkType.SEASON, "TMDB seasons", retrievedAtMs = 0), ULink("tmdb:tv:1", "tmdb:tv:1:s2", LinkType.SEASON, "TMDB seasons", retrievedAtMs = 0)),
            emptyList(), false)
        val sp = u.screenProgress
        assertEquals(2, sp.entries)
        assertEquals(1, sp.inProgress)
        assertEquals(29, sp.episodesWatched)
        assertEquals(102, sp.episodesTotal)
    }
}
