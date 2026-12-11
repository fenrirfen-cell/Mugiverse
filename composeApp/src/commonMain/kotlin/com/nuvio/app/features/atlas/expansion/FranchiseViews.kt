package com.nuvio.app.features.atlas.expansion

/**
 * Complete Franchise 2.0 — one list of works from every source we have, each keeping where it came from:
 * - AniList relations and TMDB collections (the story Universe: stated links, the only source of continuity),
 * - Wikidata media-franchise membership and series ("generations"; membership is never continuity),
 * - Knowledge Base corrections (signed overlay; see [KbCorrections]),
 * - your own groupings (always "Your grouping — not verified").
 * MyAnimeList / MangaUpdates relations are used on the Library side (MugiWorkInfo); Cinema keeps to the above.
 *
 * Views: story order (only the stated prequel/sequel chain), release order, recommended order (main story first, extras
 * marked optional, only from stated relations), generations, and alternates / spin-offs / adaptations.
 */
object FranchiseViews {

    enum class Role(val label: String, val optional: Boolean = false) {
        MAIN("Main story"),
        /** A season of a series: part of that series' main story, shown under it (never a "side story" or a sequel). */
        SEASON("Season"),
        EXTRA("Side story / special · optional", true),
        RECAP("Recap · optional", true),
        ALTERNATE("Alternate version / continuity"),
        SPIN_OFF("Spin-off", true),
        ADAPTATION("Adaptation"),
        MEMBER("Franchise member — not a sequel"),
        PERSONAL("Your grouping — not verified"),
    }

    data class Item(
        val key: String,
        val title: String,
        val cover: String?,
        val kind: MediaKind?,
        val format: String?,
        val dateText: String?,
        /** For sorting: full date, or "YYYY-99" for a year, "9999" when unknown. */
        val sortDate: String,
        val role: Role,
        /** Who states it: "AniList", "TMDB collection", "Wikidata", "MugiVerse KB correction", "You". */
        val sources: List<String>,
        val progress: NodeProgress?,
        val aniListId: Int?,
        val generation: String? = null,
        val openId: String? = null,
        val openType: String? = null,
        val malId: Int? = null,
        /** The series this season belongs to (shown under it; counted once with it). */
        val parentKey: String? = null,
        /** A series entry whose seasons carry the progress (TMDB show): not counted as a work of its own. */
        val container: Boolean = false,
        /** Season number when stated (TMDB), for ordering seasons under their series. */
        val seasonNo: Int? = null,
    )

    private val continuity = setOf(LinkType.SEQUEL, LinkType.SEASON, LinkType.COLLECTION)

    private fun sortDateOf(date: String?, dateText: String?): String =
        date ?: dateText?.let { t -> Regex("\\d{4}").find(t)?.value?.let { "$it-99" } } ?: "9999"

    /**
     * Pure (tested): the stated main line through [root] — back through prequels, forward through sequels / seasons /
     * collection order — staying in the root's medium (screen or page). A fork (two stated sequels) stops the walk:
     * nothing is guessed. Returns keys in story order.
     */
    fun mainLine(u: Universe, root: String): List<String> {
        val rootNode = u.nodes[root] ?: return emptyList()
        val reading = rootNode.kind.reading
        fun next(k: String, back: Boolean): String? {
            val c = u.neighbours(k).filter { (l, n) ->
                n.kind.reading == reading && if (back) l.type == LinkType.PREQUEL else l.type in continuity
            }.map { it.second.key }.distinct()
            return c.singleOrNull()
        }
        val before = ArrayList<String>()
        var k = root
        val seen = hashSetOf(root)
        while (true) { val p = next(k, true) ?: break; if (!seen.add(p)) break; before.add(0, p); k = p }
        val after = ArrayList<String>()
        k = root
        while (true) { val n = next(k, false) ?: break; if (!seen.add(n)) break; after += n; k = n }
        return before + root + after
    }

    /** Pure (tested): how a work relates to the main line, from stated links only. */
    fun roleOf(u: Universe, key: String, main: Set<String>): Role {
        if (key in main) return Role.MAIN
        // a season of a series (stated by TMDB's season list): part of the series, never a side story or a sequel
        if (u.links.any { it.type == LinkType.SEASON && it.to == key }) return Role.SEASON
        val types = u.links.filter { (it.from == key && it.to in main) || (it.to == key && it.from in main) || it.from == key || it.to == key }.map { it.type }.toSet()
        return when {
            LinkType.ALTERNATIVE in types -> Role.ALTERNATE
            LinkType.SPIN_OFF in types -> Role.SPIN_OFF
            LinkType.RECAP in types -> Role.RECAP
            LinkType.ADAPTATION in types || LinkType.SOURCE in types -> Role.ADAPTATION
            LinkType.SIDE_STORY in types || LinkType.SPECIALS in types || LinkType.PARENT in types -> Role.EXTRA
            else -> Role.EXTRA
        }
    }

    /**
     * Pure (tested): every work once. Universe nodes keep their stated role and sources; Wikidata members not in the
     * Universe come in as franchise members (with [titles] from AniList), your groupings as personal.
     */
    fun items(
        u: Universe,
        root: String,
        wikidata: KnowledgeBase.FranchiseInfo?,
        personal: List<Int>,
        titles: Map<Int, Triple<String, String?, String?>> = emptyMap(),
    ): List<Item> {
        val main = mainLine(u, root).toSet()
        val generationOf = wikidata?.members.orEmpty().associate { it.aniListId to it.seriesLabel }
        val out = LinkedHashMap<String, Item>()
        val seasonParent = u.links.filter { it.type == LinkType.SEASON || it.type == LinkType.SPECIALS }.associate { it.to to it.from }
        val parents = seasonParent.values.toSet()
        u.nodes.values.forEach { n ->
            val srcs = u.links.filter { it.from == n.key || it.to == n.key }.map { it.source }.distinct().ifEmpty { listOf(n.provider) }
            val role = roleOf(u, n.key, main)
            out[n.key] = Item(
                n.key, n.title, n.cover, n.kind, n.format, n.dateText, sortDateOf(n.date, n.dateText), role,
                srcs + listOfNotNull(n.aniListId?.takeIf { it in generationOf }?.let { "Wikidata" }), n.progress, n.aniListId,
                n.aniListId?.let { generationOf[it] }, n.openId, n.openType, n.malId,
                parentKey = seasonParent[n.key],
                container = n.key in parents && n.provider == "TMDB",
                seasonNo = n.format?.removePrefix("Season ")?.toIntOrNull(),
            )
        }
        val inUniverse = u.nodes.values.mapNotNull { it.aniListId }.toSet()
        wikidata?.members.orEmpty().filter { it.aniListId !in inUniverse }.distinctBy { it.aniListId }.forEach { m ->
            val t = titles[m.aniListId]
            out["anilist:${m.aniListId}"] = Item(
                "anilist:${m.aniListId}", t?.first ?: "AniList entry ${m.aniListId}", t?.second, if (m.anime) MediaKind.ANIME else MediaKind.MANGA, t?.third,
                m.year, sortDateOf(null, m.year), Role.MEMBER, listOf("Wikidata"), null, m.aniListId, m.seriesLabel,
            )
        }
        personal.filter { "anilist:$it" !in out }.distinct().forEach { id ->
            val t = titles[id]
            out["anilist:$id"] = Item("anilist:$id", t?.first ?: "AniList entry $id", t?.second, null, t?.third, null, "9999", Role.PERSONAL, listOf("You"), null, id)
        }
        return out.values.toList()
    }

    fun releaseOrder(items: List<Item>): List<Item> = items.sortedBy { it.sortDate }

    /**
     * Story order: the stated main line, each series followed by its numbered seasons (specials left out; they're
     * optional). Null when no chain is stated.
     */
    fun storyOrder(items: List<Item>, main: List<String>): List<Item>? {
        val byKey = items.associateBy { it.key }
        val out = LinkedHashMap<String, Item>()
        main.forEach { k ->
            byKey[k]?.let { out[k] = it }
            items.filter { it.parentKey == k && it.role == Role.SEASON && it.seasonNo != null }.sortedBy { it.seasonNo }.forEach { out[it.key] = it }
        }
        return out.values.toList().takeIf { it.size >= 2 }
    }

    /**
     * Pure (tested): AniList TV entries that the Knowledge Base maps to one TMDB show are seasons of one series —
     * the earliest is the series (season 1), the rest are shown under it. Only main-story TV entries are grouped;
     * movies, specials and side stories stay where they are.
     */
    fun groupSeasons(items: List<Item>, tmdbOf: (Int) -> Int?): List<Item> {
        val tvFormats = setOf("TV", "TV_SHORT", "ONA")
        val groups = items.filter { it.parentKey == null && it.role == Role.MAIN && it.format in tvFormats && it.aniListId != null }
            .groupBy { tmdbOf(it.aniListId!!) }.filterKeys { it != null }.filterValues { it.size >= 2 }
        val parentOf = HashMap<String, String>()
        groups.values.forEach { g -> val sorted = g.sortedBy { it.sortDate }; sorted.drop(1).forEach { parentOf[it.key] = sorted.first().key } }
        return items.map { i -> parentOf[i.key]?.let { i.copy(parentKey = it) } ?: i }
    }

    /**
     * Pure (tested): a list with each series' seasons under it. A season whose series isn't in [list] stays on its
     * own (so nothing disappears); every work appears exactly once.
     */
    fun nest(list: List<Item>, all: List<Item>): List<Pair<Item, List<Item>>> {
        val shown = list.map { it.key }.toSet()
        val children = all.filter { it.parentKey != null && it.parentKey in shown }.groupBy { it.parentKey!! }
        return list.filter { it.parentKey == null || it.parentKey !in shown }.map { top ->
            top to children[top.key].orEmpty().sortedWith(compareBy({ it.seasonNo ?: Int.MAX_VALUE }, { it.sortDate }))
        }
    }

    /**
     * Recommended order: the main line; after each main entry, the extras / recaps stated against it (optional);
     * then spin-offs, alternates, adaptations, franchise members and your groupings, each by release date.
     */
    fun recommended(u: Universe, items: List<Item>, main: List<String>): List<Item> {
        val byKey = items.associateBy { it.key }
        val placed = LinkedHashSet<String>()
        main.forEach { m ->
            placed += m
            items.filter { it.parentKey == m && it.role == Role.SEASON }.sortedWith(compareBy({ it.seasonNo ?: Int.MAX_VALUE }, { it.sortDate })).forEach { placed += it.key }
            u.neighbours(m).map { it.second.key }.filter { k -> byKey[k]?.role?.let { it == Role.EXTRA || it == Role.RECAP } == true }
                .sortedBy { byKey[it]?.sortDate }.forEach { placed += it }
        }
        val rest = listOf(Role.MAIN, Role.SEASON, Role.EXTRA, Role.RECAP, Role.SPIN_OFF, Role.ALTERNATE, Role.ADAPTATION, Role.MEMBER, Role.PERSONAL)
            .flatMap { r -> items.filter { it.role == r && it.key !in placed }.sortedBy { it.sortDate } }
        return placed.mapNotNull { byKey[it] } + rest
    }

    /** Pure (tested): seasons shown under a series — specials and other optional works are not seasons. */
    fun seasonCount(items: List<Item>): Int = items.count { it.parentKey != null && !it.role.optional }

    /**
     * Pure (tested): works outside the main story, by what they are — movies, specials / side stories, recaps,
     * spin-offs, alternate versions, adaptations, Wikidata franchise members, your grouping. Each work once; empty
     * groups left out. Seasons stay under their series.
     */
    fun related(items: List<Item>): List<Pair<String, List<Item>>> {
        val rest = items.filter { it.role != Role.MAIN && it.role != Role.SEASON && it.parentKey == null }
        fun movie(i: Item) = i.format == "MOVIE" || i.kind == MediaKind.MOVIE
        val used = HashSet<String>()
        fun take(label: String, f: (Item) -> Boolean) = label to rest.filter { it.key !in used && f(it) }.sortedBy { it.sortDate }.also { l -> l.forEach { used += it.key } }
        return listOf(
            take("Your grouping — not verified") { it.role == Role.PERSONAL },
            take("Franchise members — not sequels") { it.role == Role.MEMBER },
            take("Adaptations") { it.role == Role.ADAPTATION },
            take("Movies") { movie(it) },
            take("Specials & side stories") { it.role == Role.EXTRA },
            take("Recaps") { it.role == Role.RECAP },
            take("Spin-offs") { it.role == Role.SPIN_OFF },
            take("Alternate versions") { it.role == Role.ALTERNATE },
        ).filter { it.second.isNotEmpty() }.sortedBy { order.indexOf(it.first) }
    }

    private val order = listOf("Movies", "Specials & side stories", "Recaps", "Spin-offs", "Alternate versions", "Adaptations", "Franchise members — not sequels", "Your grouping — not verified")

    /** Generations as Wikidata states them; works with no stated series under "Not grouped by a source". */
    fun generations(items: List<Item>): List<Pair<String, List<Item>>> =
        items.groupBy { it.generation }.entries.sortedWith(compareBy({ it.key == null }, { e -> e.value.minOf { it.sortDate } }))
            .map { (g, list) -> (g ?: "Not grouped by a source") to list.sortedBy { it.sortDate } }

    /**
     * Pure (tested): how many shows these anime entries are — AniList entries that share one TMDB show (seasons of a
     * parent series) count once. [tmdbOf] = the KB's AniList → TMDB TV map.
     */
    fun countShows(items: List<Item>, tmdbOf: (Int) -> Int?): Int {
        val screen = items.filter { it.kind?.reading == false && it.role != Role.PERSONAL }
        val groups = screen.map { i -> i.parentKey ?: i.aniListId?.let { a -> tmdbOf(a)?.let { "tmdb:$it" } } ?: i.key }
        return groups.distinct().size
    }

    /** Watched / missing on the screen side, from Cinema's history (reading progress stays in the Library). */
    fun watchedCount(items: List<Item>): Pair<Int, Int> {
        // a series whose seasons are listed is not counted again on top of its seasons
        val screen = items.filter { !it.container && it.kind?.reading == false && it.progress != null && it.progress != NodeProgress.UPCOMING && it.progress != NodeProgress.NOT_TRACKED_HERE }
        return screen.count { it.progress == NodeProgress.WATCHED } to screen.size
    }
}
