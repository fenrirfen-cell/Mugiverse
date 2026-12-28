package com.nuvio.app.features.home

/** One title of a row, whichever add-on, plugin or extension it came from. [movie] is null when the source doesn't say. */
class RowTitle(val ids: Set<String>, val name: String, val year: Int?, val movie: Boolean?, val badge: String? = null)

/** A row to compare. [keep]: never skipped (pinned or shown anyway), though later rows can still repeat it. */
class RowToCompare<T>(val row: T, val title: String, val titles: List<RowTitle>, val keep: Boolean = false)

/**
 * One rule for "that row is already here" (owner, Dec 27), used by Home, Anime / Asian Drama and a plugin's own page.
 * The first row in the user's order stays; a later one that mostly repeats it is skipped.
 * Rows are compared one by one, so a "Top" list sharing a few titles with several rows stays.
 */
object RowRepeats {
    private const val FRONT = 10
    private const val DEPTH = 20
    private const val ON_SCREEN = 3
    private const val SHORTEST = 4

    /** [above] are MugiVerse's own rows on the same page: compared with, never skipped. */
    fun <T> split(rows: List<RowToCompare<T>>, above: List<RowToCompare<*>> = emptyList(), onScreen: (T) -> Boolean = { false }): Split<T> {
        val shown = above.mapTo(mutableListOf()) { Shown(it) }
        val same = arrayOfNulls<String>(rows.size)
        // rows already on screen first: they stay, and a slow row that arrives above them is the repeat instead
        val (there, new) = rows.indices.partition { onScreen(rows[it].row) }
        for (i in there) shown += Shown(rows[i])
        for (i in new) {
            val row = rows[i]
            same[i] = if (row.keep) null else shown.firstOrNull { repeats(row, it) }?.title
            if (same[i] == null) shown += Shown(row)
        }
        return Split(rows.indices.filter { same[it] == null }.map { rows[it].row }, rows.indices.mapNotNull { i -> same[i]?.let { rows[i].row to it } })
    }

    /**
     * One page's rows while they load: a row you can already see never goes away because another one came in late. A new
     * load (pull to refresh), another order or another choice in the settings starts over.
     */
    class Page {
        private var seen = emptyList<String>()
        private var choices: Any? = null
        private var wasLoading = false

        fun <T> split(rows: List<RowToCompare<T>>, above: List<RowToCompare<*>>, choices: Any?, loading: Boolean, key: (T) -> String): Split<T> {
            val order = rows.map { key(it.row) }
            val moved = seen.filter { it in order } != order.filter { it in seen }
            if (choices != this.choices || moved || (loading && !wasLoading)) seen = emptyList()
            this.choices = choices
            wasLoading = loading
            val now = seen.toSet()
            return split(rows, above) { key(it) in now }.also { s -> seen = s.kept.map(key) }
        }
    }

    /** [hidden] rows come with the name of the row they repeat. */
    class Split<T>(val kept: List<T>, val hidden: List<Pair<T, String>>)

    private fun repeats(row: RowToCompare<*>, above: Shown): Boolean {
        // "Latest" and "Latest (Dub)" hold the same shows on purpose
        if (variant(row.title) != above.variant) return false
        val front = row.titles.take(FRONT)
        val sameName = above.name.isNotEmpty() && letters(row.title) == above.name
        if (front.isEmpty() || (front.size < SHORTEST && !sameName)) return false
        val same = front.count { above.has(it, DEPTH) }
        val looksTheSame = front.size >= ON_SCREEN && front.take(ON_SCREEN).all { above.has(it, ON_SCREEN) }
        // "Trending" and "Popular" naturally share a lot: two different kinds of list need more in common
        val kinds = kind(row.title) to above.kind
        val enough = if (kinds.first != null && kinds.second != null && kinds.first != kinds.second) 7 else 5
        return same * 10 >= front.size * enough || ((looksTheSame || sameName) && same * 10 >= front.size * 4)
    }

    internal class Shown(row: RowToCompare<*>) {
        val title = row.title
        val name = letters(row.title)
        val variant = variant(row.title)
        val kind = kind(row.title)
        private val byId = HashMap<String, MutableList<Pair<Int, RowTitle>>>()
        private val byName = HashMap<String, MutableList<Pair<Int, RowTitle>>>()

        init {
            row.titles.take(DEPTH).forEachIndexed { i, t ->
                t.ids.forEach { byId.getOrPut(it) { mutableListOf() } += i to t }
                letters(t.name).takeIf { it.isNotEmpty() }?.let { n -> byName.getOrPut(n) { mutableListOf() } += i to t }
            }
        }

        /** Is [t] among this row's first [depth]? By id, or by name because every add-on has its own ids. */
        fun has(t: RowTitle, depth: Int): Boolean =
            t.ids.any { id -> byId[id].orEmpty().any { (i, o) -> i < depth && sameKind(t, o) } } ||
                byName[letters(t.name)].orEmpty().any { (i, o) -> i < depth && sameKind(t, o) && sameYear(t, o) }
    }

    private fun sameKind(a: RowTitle, b: RowTitle) = (a.movie == null || b.movie == null || a.movie == b.movie) && a.badge == b.badge

    /** A remake has another year; one year apart is only two sites disagreeing. */
    private fun sameYear(a: RowTitle, b: RowTitle) = a.year == null || b.year == null || a.year - b.year in -1..1

    /** Letters and digits of any language: "a-z" only turned every Korean name into the same empty one. */
    internal fun letters(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

    private val variants = mapOf(
        "dub" to "dub", "dubs" to "dub", "dubbed" to "dub", "dublado" to "dub", "dublados" to "dub",
        "sub" to "sub", "subs" to "sub", "subbed" to "sub", "raw" to "raw", "4k" to "4k", "uhd" to "4k",
    )

    private fun kind(title: String): String? {
        val words = title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).toSet()
        return when {
            "trending" in words -> "trending"
            "popular" in words -> "popular"
            "top" in words || "best" in words || "rated" in words -> "top"
            words.any { it in setOf("new", "newest", "latest", "recent", "recently", "airing") } -> "new"
            else -> null
        }
    }

    private fun variant(title: String): Set<String> =
        title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).mapNotNullTo(HashSet()) { variants[it] }
}

/** What the Repeats list shows about a hidden row. */
fun RowRepeats.Split<HomeCatalogSection>.hiddenRows(): List<HiddenRow> =
    hidden.map { (row, same) -> HiddenRow(row.key, row.title, same, row.items.mapNotNull { it.poster }.take(3)) }

/** This row for [RowRepeats]; rows in [pinned] (pinned or shown anyway) and the user's own server libraries always stay. */
fun HomeCatalogSection.toCompare(pinned: Set<String> = emptySet()): RowToCompare<HomeCatalogSection> = RowToCompare(
    row = this,
    title = title,
    // nothing to compare for your own server: it never goes, and no add-on row goes because of it
    titles = if (target !is com.nuvio.app.features.catalog.CatalogTarget.Addon) emptyList()
        else items.take(20).map { it.rowTitle() },
    keep = key in pinned,
)
