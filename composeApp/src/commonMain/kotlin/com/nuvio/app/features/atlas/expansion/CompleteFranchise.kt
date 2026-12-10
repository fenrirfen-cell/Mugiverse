package com.nuvio.app.features.atlas.expansion

/**
 * Complete Franchise (data only; the screen is Claude 1's). Two levels, kept apart:
 * - Story Universe: the existing AniList story links around one work (sequels, prequels, adaptations, extras) —
 *   narrative continuity.
 * - Complete Franchise: every AniList work Wikidata says belongs to the same media franchise, grouped into the
 *   generations ("series") Wikidata states. Membership is not continuity: works of different generations are never
 *   shown as sequels unless a catalog links them. Release order is a separate sort.
 * - Personal groupings: works you add yourself, always labelled personal (never verified), stored on the phone.
 * Nothing is inferred from similar names; nothing is hard-coded per franchise.
 */
object CompleteFranchise {

    enum class Basis(val label: String) { STORY_LINK("Story link (AniList)"), FRANCHISE("Franchise member (Wikidata)"), PERSONAL("Your grouping (not verified)") }

    data class Entry(val aniListId: Int, val anime: Boolean, val year: String?, val basis: Basis, val inThisStory: Boolean)
    data class Generation(val id: String?, val label: String, val entries: List<Entry>)
    data class Franchise(
        val label: String,
        val wikidataId: String?,
        /** Generations as stated (series), then "Other works" for members with no stated series. */
        val generations: List<Generation>,
        val personal: List<Entry>,
    ) {
        /** Every entry once, in release order (a parent series and its seasons are separate AniList entries, each once). */
        val releaseOrder: List<Entry> get() = (generations.flatMap { it.entries } + personal).distinctBy { it.aniListId }.sortedBy { it.year ?: "9999" }
    }

    /**
     * Pure (tested): the franchise view from Wikidata's members, the AniList ids of the current story universe and
     * your own groupings. Null when there's neither a stated franchise nor a personal grouping.
     */
    fun build(info: KnowledgeBase.FranchiseInfo?, storyIds: Set<Int>, personalIds: List<Int>, label: String): Franchise? {
        if (info == null && personalIds.isEmpty()) return null
        val members = info?.members.orEmpty().distinctBy { it.aniListId }
        val grouped = members.groupBy { it.series }
        val gens = grouped.filterKeys { it != null }.map { (sid, ms) ->
            Generation(sid, ms.firstNotNullOfOrNull { it.seriesLabel } ?: "Series", ms.map { Entry(it.aniListId, it.anime, it.year, Basis.FRANCHISE, it.aniListId in storyIds) })
        }.sortedBy { g -> g.entries.minOfOrNull { it.year ?: "9999" } ?: "9999" }
        val loose = grouped[null].orEmpty().map { Entry(it.aniListId, it.anime, it.year, Basis.FRANCHISE, it.aniListId in storyIds) }
        val known = members.map { it.aniListId }.toSet()
        val personal = personalIds.filter { it !in known }.distinct().map { Entry(it, anime = true, year = null, basis = Basis.PERSONAL, inThisStory = it in storyIds) }
        return Franchise(
            label = info?.label ?: label,
            wikidataId = info?.id,
            generations = gens + listOfNotNull(loose.takeIf { it.isNotEmpty() }?.let { Generation(null, "Other works", it.sortedBy { e -> e.year ?: "9999" }) }),
            personal = personal,
        )
    }

    /** Your own groupings for a work (both directions). */
    fun personalFor(aniListId: Int): List<Int> {
        val g = AtlasXStore.data.value.franchiseGroups
        return (g[aniListId].orEmpty() + g.filterValues { aniListId in it }.keys).distinct().filter { it != aniListId }
    }

    /** Adds / removes a personal grouping (never sent anywhere; never shown as verified). */
    fun setPersonal(aniListId: Int, other: Int, grouped: Boolean) {
        AtlasXStore.update { d ->
            val cur = d.franchiseGroups[aniListId].orEmpty()
            val next = if (grouped) (cur + other).distinct() else cur - other
            d.copy(franchiseGroups = if (next.isEmpty()) d.franchiseGroups - aniListId else d.franchiseGroups + (aniListId to next))
        }
    }

    /** The franchise around an AniList work (offline: Knowledge Base + your groupings). */
    suspend fun forWork(aniListId: Int, storyIds: Set<Int>, personalIds: List<Int>, label: String): Franchise? =
        build(runCatching { KnowledgeBase.franchiseOf(aniListId) }.getOrNull(), storyIds, personalIds, label)
}
