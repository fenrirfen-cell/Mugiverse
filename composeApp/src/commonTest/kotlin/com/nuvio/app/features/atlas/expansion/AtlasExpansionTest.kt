package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.atlas.AtlasConfidence
import com.nuvio.app.features.atlas.AtlasEntry
import com.nuvio.app.features.atlas.AtlasFranchise
import com.nuvio.app.features.atlas.AtlasRelation
import com.nuvio.app.features.atlas.AtlasRole
import com.nuvio.app.features.atlas.AtlasSource
import com.nuvio.app.features.atlas.AtlasStatus
import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.voyage.ReadBook
import com.nuvio.app.voyage.ReadHistoryRow
import com.nuvio.app.voyage.ReadSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AtlasExpansionTest {
    private val today = "2026-12-07" // a Monday

    // ───────────── Catch-Up Planner ─────────────

    private val show = PlanItem("s2", "Season 2", units = 8, unitMinutes = 24, movie = false)
    private val film = PlanItem("m", "The Movie", units = 1, unitMinutes = 110, movie = true)

    @Test
    fun planNeverExceedsDailyTimeAndTotalsAddUp() {
        val s = AtlasXStore.PlanSettings(minutesPerDay = 50)
        val p = buildPlan(listOf(show), s, today)
        assertTrue(p.days.all { it.minutes <= 50 })
        assertEquals(8 * 24, p.totalKnownMinutes)
        assertEquals(p.totalKnownMinutes, p.scheduledMinutes)
        assertEquals(p.scheduledMinutes, p.days.sumOf { it.minutes })
        assertEquals(4, p.days.size) // 2 episodes (48 min) a day
        assertEquals("2026-12-10", p.finishIso)
    }

    @Test
    fun aMovieLongerThanTheDayStopsThePlanUnlessAllowed() {
        val s = AtlasXStore.PlanSettings(minutesPerDay = 60)
        val blocked = buildPlan(listOf(show, film), s, today)
        assertEquals("The Movie", blocked.blockedBy)
        assertEquals(8 * 24, blocked.scheduledMinutes) // everything before it is still planned, in order
        val longer = buildPlan(listOf(show, film), s.copy(allowLonger = true), today)
        assertNull(longer.blockedBy)
        assertEquals(8 * 24 + 110, longer.scheduledMinutes)
        assertTrue(longer.days.last().slots.single().longer)
        val split = buildPlan(listOf(film), s.copy(splitLong = true), today)
        assertEquals(110, split.scheduledMinutes)
        assertTrue(split.days.all { it.minutes <= 60 })
        assertEquals(2, split.days.size)
    }

    @Test
    fun unknownLengthsAreListedNotCounted() {
        val p = buildPlan(listOf(PlanItem("x", "Ova", null, null, false), show), AtlasXStore.PlanSettings(minutesPerDay = 120), today)
        assertEquals(listOf("Ova"), p.unknown)
        assertEquals(8 * 24, p.totalKnownMinutes)
        assertTrue(p.days.first().slots.first().minutes == null)
    }

    @Test
    fun daysSkipsAndDeadlineAreRespected() {
        val weekends = AtlasXStore.PlanSettings(minutesPerDay = 48, days = setOf(5, 6), skipDates = setOf("2026-12-12"))
        val p = buildPlan(listOf(show), weekends, today)
        assertTrue(p.days.all { it.weekday >= 5 && it.iso != "2026-12-12" })
        val tight = AtlasXStore.PlanSettings(minutesPerDay = 24, deadline = "2026-12-09")
        val late = buildPlan(listOf(show), tight, today)
        assertEquals(false, late.fitsDeadline)
        val needed = assertNotNull(late.neededPerDay)
        // the suggested daily time really makes it
        assertEquals(true, buildPlan(listOf(show), tight.copy(minutesPerDay = needed), today).fitsDeadline)
    }

    // ───────────── Story Memory ─────────────

    @Test
    fun recapNeverGoesPastWhatYouWatched() {
        val eps = (1..3).flatMap { s -> (1..4).map { e -> EpisodeInfo(s, e, "S${s}E$e", "o", null) } } + EpisodeInfo(0, 1, "Special", "o", null)
        val b = memoryBoundary(setOf(1 to 1, 2 to 3, 0 to 9))!!
        assertEquals(2 to 3, b) // specials don't move the boundary
        val within = withinBoundary(eps, b)
        assertEquals(7, within.size)
        assertTrue(within.none { it.season == 3 || (it.season == 2 && it.episode > 3) || it.season == 0 })
        assertEquals(listOf("S2E3"), recapFor(within, RecapScope.LAST, b).map { it.name })
        assertEquals(3, recapFor(within, RecapScope.SEASON, b).size)
    }

    // ───────────── Universe / Story Bridge ─────────────

    private fun node(key: String, kind: MediaKind, progress: NodeProgress = NodeProgress.NOT_STARTED, source: String? = null) = UNode(
        key = key, provider = "AniList", providerId = key, kind = kind, format = null, title = key, cover = null, date = null, dateText = null,
        precision = DatePrecision.NONE, releaseStatus = null, progress = progress, sourceMaterial = source,
    )

    private fun link(a: String, b: String, t: LinkType) = ULink(a, b, t, "AniList relations", AtlasConfidence.COMMUNITY, 0)

    @Test
    fun neighboursTurnOneSidedLinksAround() {
        val u = Universe("s1", "X", listOf(node("s1", MediaKind.ANIME), node("s2", MediaKind.ANIME)).associateBy { it.key }, listOf(link("s2", "s1", LinkType.PREQUEL)), emptyList(), false)
        assertEquals(LinkType.SEQUEL, u.neighbours("s1").single().first.type)
    }

    @Test
    fun bridgeFindsTheSourceFromALaterSeasonAndNeverInventsAPoint() {
        val nodes = listOf(
            node("s1", MediaKind.ANIME, NodeProgress.WATCHED, "MANGA"), node("s2", MediaKind.ANIME, NodeProgress.STARTED),
            node("m", MediaKind.MANGA, NodeProgress.NOT_TRACKED_HERE), node("remake", MediaKind.ANIME),
        ).associateBy { it.key }
        val links = listOf(link("s1", "s2", LinkType.SEQUEL), link("s1", "m", LinkType.SOURCE), link("m", "remake", LinkType.ADAPTATION))
        val r = bridgeFor(Universe("s2", "X", nodes, links, emptyList(), false), "s2")!!
        assertEquals(listOf("m"), r.targets.map { it.key })
        assertEquals(listOf("remake"), r.otherAdaptations.map { it.key })
        assertFalse(r.original)
        val original = bridgeFor(Universe("o", "O", mapOf("o" to node("o", MediaKind.ANIME, source = "ORIGINAL")), emptyList(), emptyList(), false), "o")!!
        assertTrue(original.original && original.targets.isEmpty())
    }

    // ───────────── Smart Rediscovery ─────────────

    private val day = 86_400_000L
    private val now = 1_800_000_000_000L

    private fun progress(id: String, pct: Float, ageDays: Int, type: String = "series") = WatchProgressEntry(
        contentType = type, parentMetaId = id, parentMetaType = type, videoId = "$id:1:2", title = id,
        lastPositionMs = (pct * 10).toLong(), durationMs = 1000, lastUpdatedEpochMs = now - ageDays * day,
        seasonNumber = 1, episodeNumber = 2,
    )

    @Test
    fun rediscoveryDedupesContinueWatchingAndRespectsHiding() {
        val items = rediscover(
            progress = listOf(progress("tt1", 40f, 30), progress("tt2", 40f, 30), progress("tt3", 40f, 5), progress("tt4", 99f, 40), progress("anilist:5", 40f, 30), progress("tt6", 40f, 30)),
            watched = emptyList(),
            saved = listOf(LibraryItem(id = "tt7", type = "series", name = "Saved", savedAtEpochMs = now - 40 * day), LibraryItem(id = "tt8", type = "series", name = "New", savedAtEpochMs = now - 2 * day)),
            franchises = emptyList(), inContinue = setOf("tt2"), excluded = { it.startsWith("anilist:") },
            hidden = mapOf("tt6" to Long.MAX_VALUE), now = now, today = today, kind = "series",
        )
        assertEquals(listOf("tt1", "tt7"), items.map { it.key })
        assertEquals(RediscoverReason.PAUSED, items[0].reason)
        assertEquals(RediscoverReason.SAVED, items[1].reason)
    }

    @Test
    fun rediscoveryFindsANewSeasonFromAtlasData() {
        fun season(n: Int, status: AtlasStatus, date: String) = AtlasEntry(
            key = "tmdb:tv:9:s$n", title = "Season $n", poster = null, date = date, relation = AtlasRelation.SEASON, role = AtlasRole.MAIN,
            status = status, source = AtlasSource.TMDB, openId = "tmdb:9", openType = "series",
        )
        val f = AtlasFranchise("tmdb:tv:9", "Show", "TV", null, listOf(season(1, AtlasStatus.WATCHED, "2024-01-01"), season(2, AtlasStatus.NOT_STARTED, "2026-11-20")), emptyList(), false)
        val items = rediscover(emptyList(), emptyList(), emptyList(), listOf(f), emptySet(), { false }, emptyMap(), now, today, "series")
        assertEquals(RediscoverReason.NEW_SEASON, items.single().reason)
    }

    // ───────────── Media DNA ─────────────

    @Test
    fun mediaDnaNeverCountsPrivateBooksAndReconciles() {
        val read = ReadSnapshot(
            history = listOf(ReadHistoryRow(1, 10, now - day, 600_000, true), ReadHistoryRow(2, 20, now - day, 900_000, true)),
            books = listOf(
                ReadBook(1, "Public", null, false, true, 10, 1, now, listOf("Fantasy"), "en", 0),
                ReadBook(2, "Private", null, false, true, 10, 1, now, listOf("Romance"), "en", 0),
            ),
            continueReading = emptyList(), downloadedChapters = 0,
        )
        val dna = mediaDna(
            watched = listOf(WatchedItem(id = "tt1", type = "movie", name = "M", markedAtEpochMs = now - day)),
            progress = emptyList(), watchLog = mapOf((now / day) - 1 to (90L to 0L)),
            library = listOf(LibraryItem(id = "tt1", type = "movie", name = "M", genres = listOf("Fantasy"), savedAtEpochMs = 0)),
            read = read, isPrivateBook = { it == 2L }, isAnime = { _, _ -> false }, isDrama = { false },
            range = DnaRange.ALL, now = now, localDay = { it / day }, hourOf = { 20 },
        )
        assertTrue(dna.genres.none { it.label == "Romance" })
        assertEquals(10L, dna.readMinutes) // only the public book's 10 minutes
        assertEquals(90L, dna.watchMinutes)
        assertEquals(1, dna.formats.first { it.label == "Manga chapters" }.count)
        assertEquals(100, dna.formats.sumOf { it.percent }.coerceAtLeast(99).coerceAtMost(100))
        val noReading = mediaDna(listOf(), emptyList(), emptyMap(), emptyList(), null, { false }, { _, _ -> false }, { false }, DnaRange.M3, now, { it / day }, { 1 })
        assertEquals(0L, noReading.readMinutes)
        assertEquals(0, noReading.events)
    }

    // ───────────── Release Radar ─────────────

    @Test
    fun radarKeepsDatePrecisionAndOnlyFollowedFranchises() {
        fun e(key: String, status: AtlasStatus, date: String?, text: String?) = AtlasEntry(
            key = key, title = key, poster = null, date = date, relation = AtlasRelation.SEQUEL, role = AtlasRole.MAIN,
            status = status, source = AtlasSource.ANILIST, openId = key, openType = "series", dateText = text,
        )
        val f = AtlasFranchise(
            "anilist:1", "F", "Anime", null,
            listOf(
                e("exact", AtlasStatus.UPCOMING, "2027-04-01", null), e("month", AtlasStatus.UPCOMING, null, "Mar 2027"),
                e("year", AtlasStatus.UPCOMING, null, "2027"), e("ann", AtlasStatus.UPCOMING, null, null),
                e("out", AtlasStatus.NOT_STARTED, "2026-12-01", null), e("old", AtlasStatus.NOT_STARTED, "2025-01-01", null),
            ),
            emptyList(), false,
        )
        val other = f.copy(key = "anilist:2")
        val r = radarFromAtlas(listOf(f, other), setOf("anilist:1"), today).associateBy { it.key }
        assertEquals(RadarWhen.EXACT, r.getValue("exact").whenKind)
        assertEquals(RadarWhen.MONTH, r.getValue("month").whenKind)
        assertEquals(RadarWhen.YEAR, r.getValue("year").whenKind)
        assertEquals(RadarWhen.ANNOUNCED, r.getValue("ann").whenKind)
        assertEquals(RadarWhen.AVAILABLE, r.getValue("out").whenKind)
        assertTrue("old" !in r)
        assertTrue(r.values.all { it.franchiseKey == "anilist:1" })
        assertEquals("Mar 2027", r.getValue("month").dateText) // never turned into a day
    }
}

class CondenseGuardTest {
    private val src = "Frieren and Fern travel north. They meet Stark in a village of 30 people and defeat a dragon."

    @kotlin.test.Test
    fun keepsResultsThatOnlyUseSourceFacts() {
        kotlin.test.assertTrue(condensedIsGrounded(src, "Frieren and Fern meet Stark. They defeat a dragon near a village of 30 people."))
    }

    @kotlin.test.Test
    fun dropsResultsThatAddNamesOrNumbers() {
        kotlin.test.assertFalse(condensedIsGrounded(src, "Frieren meets Himmel."))
        kotlin.test.assertFalse(condensedIsGrounded(src, "They defeat 3 dragons."))
    }
}

class IdMergeTest {
    @kotlin.test.Test
    fun disagreeingIdsAreDroppedAndListed() {
        val wd = CrossIds(aniList = 1, tvdb = 10, tmdbTv = 20, provenance = mapOf("tvdb" to "Wikidata", "tmdbTv" to "Wikidata"))
        val arm = CrossIds(aniList = 1, tvdb = 10, tmdbTv = 99, kitsu = 5, provenance = mapOf("tvdb" to "ARM id map", "tmdbTv" to "ARM id map", "kitsu" to "ARM id map"))
        val m = StoryIntel.merge(wd, arm)
        kotlin.test.assertEquals(10, m.tvdb)
        kotlin.test.assertEquals(null, m.tmdbTv)
        kotlin.test.assertEquals(listOf("tmdbTv"), m.conflicts)
        kotlin.test.assertEquals(5, m.kitsu)
        kotlin.test.assertEquals("Wikidata + ARM id map", m.provenance["tvdb"])
    }
}
