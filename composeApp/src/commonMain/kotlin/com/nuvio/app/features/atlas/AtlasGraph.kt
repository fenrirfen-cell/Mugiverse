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
)

data class AtlasProgress(val done: Int, val total: Int) {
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
) {
    private fun released(e: AtlasEntry) = e.status != AtlasStatus.UPCOMING && e.status != AtlasStatus.UNKNOWN

    /** Main-story completion over released entries only (upcoming never counts against you). */
    val main: AtlasProgress get() = entries.filter { it.role == AtlasRole.MAIN && released(it) }
        .let { l -> AtlasProgress(l.count { it.status == AtlasStatus.WATCHED }, l.size) }

    /** Optional extras (specials, OVAs, side stories, spin-offs) counted separately. */
    val optional: AtlasProgress get() = entries.filter { it.role == AtlasRole.OPTIONAL && released(it) }
        .let { l -> AtlasProgress(l.count { it.status == AtlasStatus.WATCHED }, l.size) }

    /** What's left to explore: released entries not watched, then upcoming ones. */
    val unexplored: List<AtlasEntry> get() = entries.filter {
        it.status == AtlasStatus.NOT_STARTED || it.status == AtlasStatus.STARTED || it.status == AtlasStatus.UPCOMING
    }
}
