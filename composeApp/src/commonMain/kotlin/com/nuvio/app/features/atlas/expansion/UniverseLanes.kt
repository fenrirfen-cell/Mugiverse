package com.nuvio.app.features.atlas.expansion

/**
 * Pure (tested): the whole universe grouped into lanes for the map, so every entry is visible at once instead of
 * only the focus's direct neighbours. Each entry is in exactly one lane; series containers (a show above its
 * seasons) are not tiles of their own; the same work listed twice (same kind, title and year) is shown once.
 */
enum class UniverseLane(val title: String) {
    MAIN("Main story"),
    SEASONS("Seasons"),
    EXTRAS("Side stories & extras"),
    FORMATS("Source & other formats"),
}

data class LaneGroup(val lane: UniverseLane, val nodes: List<UNode>) {
    /** Watched / started counts for the lane header (reading works are never counted on the Cinema side). */
    val finished: Int get() = nodes.count { it.progress == NodeProgress.WATCHED }
    val inProgress: Int get() = nodes.count { it.progress == NodeProgress.STARTED }
    val screen: Int get() = nodes.count { !it.kind.reading }
}

private val EXTRA_LINKS = setOf(LinkType.SIDE_STORY, LinkType.SPIN_OFF, LinkType.RECAP, LinkType.SPECIALS, LinkType.ALTERNATIVE)

/** The lane a node gets when reached from a node in [from] over a link of [type]. */
private fun step(from: UniverseLane, type: LinkType, n: UNode): UniverseLane = when {
    n.kind.reading -> UniverseLane.FORMATS
    type in EXTRA_LINKS -> UniverseLane.EXTRAS
    type == LinkType.SEASON -> UniverseLane.SEASONS
    type == LinkType.ADAPTATION || type == LinkType.SOURCE -> if (from == UniverseLane.FORMATS) UniverseLane.MAIN else UniverseLane.FORMATS
    else -> from
}

fun universeLanes(u: Universe): List<LaneGroup> {
    val containers = u.links.filter { it.type == LinkType.SEASON || it.type == LinkType.SPECIALS }.map { it.from }.toSet()
    val root = u.nodes[u.rootKey] ?: return emptyList()
    val lane = HashMap<String, UniverseLane>()
    lane[root.key] = if (root.kind.reading) UniverseLane.FORMATS else if (root.key in containers) UniverseLane.SEASONS else UniverseLane.MAIN
    // relax until stable: a node takes the best (lowest) lane any linked node gives it, so a sequel reached
    // through a side story first still lands on the main story
    var changed = true
    var rounds = 0
    while (changed && rounds++ <= u.nodes.size) {
        changed = false
        for (k in lane.keys.toList()) {
            val from = lane.getValue(k)
            for ((l, n) in u.neighbours(k)) {
                val to = step(from, l.type, n)
                val old = lane[n.key]
                if (old == null || to.ordinal < old.ordinal) { lane[n.key] = to; changed = true }
            }
        }
    }
    // a work the main story calls a side story / spin-off / recap stays an extra, even when it also states a
    // sequel link into the main story (AniList OVAs often do)
    lane.filterValues { it == UniverseLane.MAIN }.keys.toList().forEach { k ->
        u.neighbours(k).forEach { (l, n) ->
            if (l.type in EXTRA_LINKS && n.key != u.rootKey && !n.kind.reading) lane[n.key] = UniverseLane.EXTRAS
        }
    }
    // a season is always in Seasons and specials always in extras, however they were reached
    u.links.forEach { l ->
        if (l.type == LinkType.SEASON && u.nodes[l.to]?.kind?.reading == false) lane[l.to] = UniverseLane.SEASONS
        if (l.type == LinkType.SPECIALS && u.nodes[l.to]?.kind?.reading == false) lane[l.to] = UniverseLane.EXTRAS
    }
    val tiles = u.nodes.values
        .filter { it.key !in containers }
        .groupBy { Triple(it.kind, it.title.trim().lowercase(), (it.date ?: it.dateText)?.take(4)) }
        .map { (_, same) -> same.maxWith(compareBy<UNode>({ rank(it.progress) }, { it.watchedUnits }, { if (it.key == u.rootKey) 1 else 0 })) }
    return UniverseLane.entries.mapNotNull { ln ->
        val ns = tiles.filter { (lane[it.key] ?: UniverseLane.EXTRAS) == ln }
            .sortedWith(compareBy<UNode>({ it.date ?: it.dateText ?: "9999" }, { it.title }))
        if (ns.isEmpty()) null else LaneGroup(ln, ns)
    }
}

private fun rank(p: NodeProgress) = when (p) { NodeProgress.WATCHED -> 2; NodeProgress.STARTED -> 1; else -> 0 }
