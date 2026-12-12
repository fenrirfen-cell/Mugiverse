package com.nuvio.app.features.atlas

/**
 * Atlas franchise graph (Phase 1). Nodes are keyed by external IDs (TMDB / AniList), never by
 * title. Relationship edges always carry the source that stated them. Relationships say what is
 * connected; they do not place anything on a timeline (order tracks come in Phase 2).
 */

enum class AtlasSource(val label: String) { TMDB("TMDB"), ANILIST("AniList") }

enum class AtlasRelation(val label: String) {
    COLLECTION_PART("Part of the collection"),
    SEASON("Season"),
    SPECIALS("Specials"),
    SEQUEL("Sequel"),
    PREQUEL("Prequel"),
    SIDE_STORY("Side story"),
    SPIN_OFF("Spin-off"),
    ALTERNATIVE("Alternate version"),
    RECAP("Recap / compilation"),
    STORY("Story entry"),
}

/** Main story, optional extras, or explicitly skippable (recaps). */
enum class AtlasRole { MAIN, OPTIONAL, SKIPPABLE }

enum class AtlasStatus { WATCHED, STARTED, NOT_STARTED, UPCOMING, UNKNOWN }

data class AtlasEntry(
    /** Stable id: "tmdb:movie:123", "tmdb:tv:456:s2", "anilist:789". */
    val key: String,
    val title: String,
    val poster: String?,
    /** Full date (yyyy-MM-dd) when known; null = no reliable date. */
    val date: String?,
    val relation: AtlasRelation,
    val role: AtlasRole,
    val status: AtlasStatus,
    val source: AtlasSource,
    /** Short facts only (format, episode count) — never synopses (spoiler protection). */
    val detail: String? = null,
    /** What to open: an id + type the existing details screen understands. */
    val openId: String,
    val openType: String,
    val aniListId: Int? = null,
    val malId: Int? = null,
    /** Minutes left to watch this entry (null = length unknown; never estimated). */
    val minutesLeft: Int? = null,
    /** A confirmed partial date ("2027", "Mar 2027") when there's no full day; never a made-up day. */
    val dateText: String? = null,
    /**
     * Where an extra belongs in the story: the key of the entry it's linked to (it comes after it).
     * Only from a stated relationship; null = no evidence, placed by date or listed as not placed.
     */
    val anchor: String? = null,
    /** Other entries it's also linked to (alternative placements, shown, never hidden). */
    val altAnchors: List<String> = emptyList(),
    /**
     * Atlas expansion (planner): how many watchable units are left (episodes, or 1 for a movie) and
     * the source's length of one unit in minutes. Null = not known; never estimated.
     */
    val unitsLeft: Int? = null,
    val unitMinutes: Int? = null,
    /** TV seasons: the actual episode numbers your history doesn't have (gaps included), in order. Null = unknown. */
    val remainingEpisodes: List<Int>? = null,
    /** TV seasons: the season number (0 = specials). */
    val seasonNumber: Int? = null,
    /** Episodes you've watched of this entry (history, or a tracker's count — see AtlasProgressRules); null = none known. */
    val unitsWatched: Int? = null,
    /** Episodes in this entry as the catalog lists them (1 for a movie); null = unknown. */
    val unitsTotal: Int? = null,
) {
    companion object {
        /** Pure (tested): episodes 1..[count] minus the ones in your history. */
        fun remaining(count: Int, watched: Set<Int>): List<Int> = (1..count).filter { it !in watched }
    }
}

/** Community episode orders (TV), named and labelled; never "verified". Empty = none known. */
val AtlasFranchise.communityOrdersLine: String?
    get() = tracks.filter { it.outline.isNotEmpty() }.takeIf { it.isNotEmpty() }?.let { t ->
        "Community orders: " + t.joinToString(", ") { it.name } + " (TMDB, user-made, not verified)"
    }

/** The three ways to read a franchise. */
enum class AtlasView(val label: String) { MAIN("Main story"), COMPLETE("Complete story"), RELEASE("Release order") }

/** An ordered path: placed entries, announced ones without a confirmed date, and entries no source places. */
data class AtlasPath(val placed: List<AtlasEntry>, val announced: List<AtlasEntry>, val unplaced: List<AtlasEntry>)

/** Sort key for release order: full dates, then a partial year/month after that year's dated entries. */
private fun AtlasEntry.releaseKey(): String = date ?: dateText?.let { t ->
    val year = Regex("\\d{4}").find(t)?.value ?: return@let null
    "$year-99"
} ?: "9999"

/**
 * One ordering for every Atlas tab (Unexplored, Story Paths, Following):
 * - the story spine is the franchise's story track when a source gives one, else release dates;
 * - Main story = main entries only; Complete = the spine plus extras placed right after the entry
 *   they're linked to (optional never means "last"); Release = everything by date;
 * - announced entries without a confirmed full date are never placed (shown separately, with the
 *   partial date), since their viewing order isn't confirmed yet;
 * - recaps (skippable) show only when asked for.
 */
fun AtlasFranchise.path(view: AtlasView, recaps: Boolean): AtlasPath {
    val shown = entries.filter { recaps || it.role != AtlasRole.SKIPPABLE }
    val announced = shown.filter { it.status == AtlasStatus.UPCOMING && it.date == null }
        .filter { view != AtlasView.MAIN || it.role == AtlasRole.MAIN }
        .sortedBy { it.releaseKey() }
    val pool = shown - announced.toSet()
    if (view == AtlasView.RELEASE) {
        val dated = pool.filter { it.date != null || it.dateText != null }.sortedBy { it.releaseKey() }
        return AtlasPath(dated, announced, pool.filter { it.date == null && it.dateText == null })
    }
    val story = tracks.firstOrNull { !it.reference && it.keys.isNotEmpty() && it.outline.isEmpty() }
    val byKey = pool.associateBy { it.key }
    val spine: List<AtlasEntry> = if (story != null) {
        story.keys.mapNotNull { byKey[it] } +
            pool.filter { it.role == AtlasRole.MAIN && it.key !in story.keys && it.date != null }.sortedBy { it.releaseKey() }
    } else {
        pool.filter { it.role == AtlasRole.MAIN && it.date != null }.sortedBy { it.releaseKey() }
    }
    val spineKeys = spine.map { it.key }.toSet()
    if (view == AtlasView.MAIN) {
        val placed = spine.filter { it.role == AtlasRole.MAIN }
        return AtlasPath(placed, announced, pool.filter { it.role == AtlasRole.MAIN && it.key !in spineKeys })
    }
    // Complete: extras after the entry they're linked to; without a link, by date between spine entries
    val extras = pool.filter { it.key !in spineKeys }
    val out = spine.toMutableList()
    val unplaced = ArrayList<AtlasEntry>()
    extras.sortedBy { it.releaseKey() }.forEach { x ->
        val at = x.anchor?.let { a -> out.indexOfFirst { it.key == a } }?.takeIf { it >= 0 }
        if (at != null) {
            // after the anchor and after extras already attached to it
            var i = at + 1
            while (i < out.size && out[i].key !in spineKeys && out[i].anchor == x.anchor) i++
            out.add(i, x)
        } else {
            val d = x.date
            if (d != null) {
                val i = out.indexOfLast { (it.date ?: "0000") <= d }
                out.add(i + 1, x)
            } else unplaced += x
        }
    }
    return AtlasPath(out, announced, unplaced)
}

/** How sure an order track is (FEASIBILITY v3 R1). Two matching sources are not "verified" by themselves. */
enum class AtlasConfidence(val label: String) {
    VERIFIED("Verified"), HIGH("High confidence"), COMMUNITY("Community"), CUSTOM("Custom")
}

/**
 * An order track (R2): a named, sourced sequence. Relationship edges are only evidence for it.
 * [keys] = main-path order; [unplaced] = entries no source places; [branched] = a source shows
 * more than one continuation somewhere (the main path follows the earliest; the rest are listed).
 */
data class AtlasTrack(
    val name: String,
    val confidence: AtlasConfidence,
    val sources: List<String>,
    val keys: List<String>,
    val unplaced: List<String> = emptyList(),
    val branched: Boolean = false,
    val sameAsRelease: Boolean = false,
    /** Episode-level orders (TV): the source's own sections, e.g. "Part 1 · 12 episodes", in order. */
    val outline: List<String> = emptyList(),
    /** Reference orders: the franchise entry for each [outline] line (null = that work isn't in this franchise). */
    val outlineKeys: List<String?> = emptyList(),
    /**
     * A whole-franchise reference order from a named source (see ReferenceOrders). Shown on its own,
     * labelled; never used as the story order, the release order or for progress.
     */
    val reference: Boolean = false,
)

data class AtlasProgress(val done: Int, val total: Int, /** Entries begun but not finished (shown apart from completed). */ val started: Int = 0) {
    val complete: Boolean get() = total > 0 && done >= total
}

data class AtlasFranchise(
    val key: String,
    val title: String,
    val kind: String,
    val poster: String?,
    val entries: List<AtlasEntry>,
    /** Why the timeline may be incomplete (shown to the user); empty = nothing known missing. */
    val gaps: List<String>,
    /** True when the data came from the saved copy because the service couldn't be reached. */
    val fromCache: Boolean,
    /**
     * Crossroads (public facts only): the works this franchise is based on, as AniList states them
     * (e.g. "Manga · <title>"). Never anything from your Library or reading history.
     */
    val basedOn: List<String> = emptyList(),
    /** Sourced order tracks besides release order (empty = only release order is known). */
    val tracks: List<AtlasTrack> = emptyList(),
) {
    private fun released(e: AtlasEntry) = e.status != AtlasStatus.UPCOMING && e.status != AtlasStatus.UNKNOWN

    /** Main-story completion over released entries only (upcoming never counts against you). */
    val main: AtlasProgress get() = entries.filter { it.role == AtlasRole.MAIN && released(it) }
        .let { l -> AtlasProgress(l.count { it.status == AtlasStatus.WATCHED }, l.size, l.count { it.status == AtlasStatus.STARTED }) }

    /** Optional extras (specials, OVAs, side stories, spin-offs) counted separately. */
    val optional: AtlasProgress get() = entries.filter { it.role == AtlasRole.OPTIONAL && released(it) }
        .let { l -> AtlasProgress(l.count { it.status == AtlasStatus.WATCHED }, l.size, l.count { it.status == AtlasStatus.STARTED }) }

    /** Every measure kept apart (finished / in progress / episodes / upcoming) — what each screen's summary line shows. */
    val progress: AtlasProgressRules.Summary get() = AtlasProgressRules.summary(entries)

    /** Released main-story entries you haven't finished. */
    private val mainLeft: List<AtlasEntry> get() = entries.filter {
        it.role == AtlasRole.MAIN && (it.status == AtlasStatus.NOT_STARTED || it.status == AtlasStatus.STARTED)
    }

    /** Remaining watch time for the released main story (known lengths only) and how many have no length. */
    val mainTimeLeft: Pair<Int, Int> get() = mainLeft.let { l -> l.sumOf { it.minutesLeft ?: 0 } to l.count { it.minutesLeft == null } }

    /** The next dated upcoming entry (for the catch-up planner). */
    val nextUpcoming: AtlasEntry? get() = entries.filter { it.status == AtlasStatus.UPCOMING && it.date != null }.minByOrNull { it.date!! }

    /** What's left to explore, in complete story order (the same order Story Paths shows), then announced ones. */
    val unexplored: List<AtlasEntry> get() = path(AtlasView.COMPLETE, recaps = true).let { p ->
        (p.placed + p.unplaced + p.announced).filter {
            it.status == AtlasStatus.NOT_STARTED || it.status == AtlasStatus.STARTED || it.status == AtlasStatus.UPCOMING
        }
    }
}


/** "7 h 40 m" style; null when nothing is known. */
fun atlasDuration(minutes: Int): String = when {
    minutes <= 0 -> "0 m"
    minutes < 60 -> "$minutes m"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} m"
}
