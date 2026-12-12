package com.nuvio.app.features.atlas

import com.nuvio.app.features.watched.WatchedItem

/**
 * One progress vocabulary for every Atlas screen (cards, Story Paths, Following, Universe Explorer, Complete
 * Franchise). Before this each screen counted differently: Universe said "Watched 0 of 20 screen entries" for a
 * show with six episodes watched, and an anime you'd started was "Completed" in Story Paths but "In progress" in
 * Story Memory. Facts kept apart, never merged:
 * - finished entries (every episode, or the movie) · entries in progress · not started · upcoming · optional;
 * - episodes watched, counted from your history (per episode), or from a tracker's single progress mark N read as
 *   episodes 1..N (the tracker's own statement — labelled, never presented as individually verified viewing).
 */
object AtlasProgressRules {

    /**
     * Pure (tested): episodes known watched from a set of episode numbers. Per-episode history counts as it is (gaps
     * stay gaps). A single mark at episode N > 1 is a tracker's progress count: episodes 1..N.
     */
    fun knownEpisodes(watched: Set<Int>): Int {
        val last = watched.maxOrNull() ?: 0
        return if (watched.size >= 2 || last <= 1) watched.size else last
    }

    /** Pure (tested): true when [knownEpisodes] came from a tracker's count rather than per-episode history. */
    fun fromTrackerCount(watched: Set<Int>): Boolean = watched.size == 1 && (watched.maxOrNull() ?: 0) > 1

    /**
     * Pure (tested): an entry's status from what you've watched of it. [total] null = length unknown, so a started
     * series stays "in progress" (never assumed finished); a movie (or single-episode entry) is finished once watched.
     */
    fun status(watchedUnits: Int, total: Int?, isMovie: Boolean, released: AtlasStatus): AtlasStatus = when {
        watchedUnits <= 0 -> released
        isMovie || total == 1 -> AtlasStatus.WATCHED
        total != null && total > 0 && watchedUnits >= total -> AtlasStatus.WATCHED
        else -> AtlasStatus.STARTED
    }

    /**
     * Anime episodes per AniList / MAL id from Cinema history (ids "anilist:1", "mal:2", episode in the item; a movie
     * item without an episode counts as episode 1). Kitsu ids are mapped through [kitsuToAniList] (never by title).
     */
    fun animeEpisodes(items: List<WatchedItem>, kitsuToAniList: Map<Int, Int>): Pair<Map<Int, Set<Int>>, Map<Int, Set<Int>>> {
        val ani = HashMap<Int, MutableSet<Int>>()
        val mal = HashMap<Int, MutableSet<Int>>()
        items.forEach { w ->
            val parts = w.id.split(':')
            val n = parts.getOrNull(1)?.toIntOrNull() ?: return@forEach
            val ep = w.episode ?: 1
            when (parts[0]) {
                "anilist" -> ani.getOrPut(n) { HashSet() } += ep
                "mal" -> mal.getOrPut(n) { HashSet() } += ep
                "kitsu" -> kitsuToAniList[n]?.let { a -> ani.getOrPut(a) { HashSet() } += ep }
            }
        }
        return ani to mal
    }

    /** One franchise's progress, every measure kept apart. */
    data class Summary(
        val finished: Int,
        val inProgress: Int,
        val notStarted: Int,
        val upcoming: Int,
        /** Released main-story entries (finished + in progress + not started). */
        val released: Int,
        val optionalFinished: Int,
        val optionalReleased: Int,
        /** Episodes watched / known episodes across main-story entries with a known length. */
        val episodesWatched: Int,
        val episodesTotal: Int,
        /** What one entry is called here ("season", "entry", "movie"). */
        val unit: String,
    ) {
        val anyProgress: Boolean get() = finished > 0 || inProgress > 0 || episodesWatched > 0
        /** Episode share when episodes are known, else finished entries; 0..1. */
        val fraction: Float get() = when {
            episodesTotal > 0 -> episodesWatched.toFloat() / episodesTotal
            released > 0 -> finished.toFloat() / released
            else -> 0f
        }
    }

    private fun AtlasEntry.isReleased() = status != AtlasStatus.UPCOMING && status != AtlasStatus.UNKNOWN

    /** Pure (tested). */
    fun summary(entries: List<AtlasEntry>): Summary {
        val main = entries.filter { it.role == AtlasRole.MAIN }
        val released = main.filter { it.isReleased() }
        val optional = entries.filter { it.role == AtlasRole.OPTIONAL && it.isReleased() }
        val withLength = released.filter { (it.unitsTotal ?: 0) > 0 }
        val unit = when {
            main.isNotEmpty() && main.all { it.relation == AtlasRelation.SEASON } -> "season"
            main.isNotEmpty() && main.all { it.relation == AtlasRelation.COLLECTION_PART } -> "movie"
            else -> "entry"
        }
        return Summary(
            finished = released.count { it.status == AtlasStatus.WATCHED },
            inProgress = released.count { it.status == AtlasStatus.STARTED },
            notStarted = released.count { it.status == AtlasStatus.NOT_STARTED },
            upcoming = main.count { it.status == AtlasStatus.UPCOMING },
            released = released.size,
            optionalFinished = optional.count { it.status == AtlasStatus.WATCHED },
            optionalReleased = optional.size,
            episodesWatched = withLength.sumOf { (it.unitsWatched ?: 0).coerceAtMost(it.unitsTotal ?: 0) },
            episodesTotal = withLength.sumOf { it.unitsTotal ?: 0 },
            unit = unit,
        )
    }

    private fun plural(n: Int, unit: String) = if (n == 1) unit else when (unit) { "entry" -> "entries"; else -> unit + "s" }

    /**
     * Pure (tested): the one-line summary every screen shows, e.g. "0 of 13 seasons finished · 1 in progress ·
     * 6 of 263 episodes". Never "0 completed" alone when episodes are watched.
     */
    fun line(s: Summary): String = buildList {
        add("${s.finished} of ${s.released} ${plural(s.released, s.unit)} finished")
        if (s.inProgress > 0) add("${s.inProgress} in progress")
        if (s.episodesTotal > 0 && s.unit != "movie") add("${s.episodesWatched} of ${s.episodesTotal} episodes")
        if (s.upcoming > 0) add("${s.upcoming} upcoming")
    }.joinToString(" · ")

    /** Pure (tested): an entry's own progress text ("6 of 36 episodes", "Finished", "Not started"). */
    fun entryLine(e: AtlasEntry): String? = when (e.status) {
        AtlasStatus.WATCHED -> "Finished"
        AtlasStatus.STARTED -> e.unitsWatched?.let { w -> e.unitsTotal?.takeIf { it > 0 }?.let { "$w of $it episodes" } ?: "$w episodes watched" } ?: "In progress"
        AtlasStatus.NOT_STARTED -> "Not started"
        AtlasStatus.UPCOMING -> "Upcoming"
        AtlasStatus.UNKNOWN -> null
    }
}
