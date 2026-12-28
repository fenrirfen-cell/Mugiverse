package com.nuvio.app.features.home

/**
 * Every row opens with something new (owner, Dec 27: hiding whole rows left Squid Game leading two of them). A title that
 * already leads another row moves back in this one; nothing is taken out. One per page.
 *
 * A row's order is settled once and stays while you're there, whatever loads later. Rows where the order says something
 * ("Top rated", "Latest", numbered ones) keep theirs, and other rows make way for them.
 */
class FreshLeads {
    private class Lead(val front: List<String>, val picked: List<Int>, val shown: RowRepeats.Shown)

    private val leads = LinkedHashMap<String, Lead>()

    fun <T> order(key: String, title: String, items: List<T>, keep: Boolean = false, titleOf: (T) -> RowTitle): List<T> {
        if (items.isEmpty()) return items
        val front = items.take(REACH).map(titleOf)
        val ids = front.map { it.ids.sorted().joinToString("|") + "/" + it.name }
        val settled = leads[key]?.takeIf { it.front == ids }
        val picked = settled?.picked ?: run {
            val own = front.indices.take(LEAD)
            if (keep || inOrder(title) || items.size <= LEAD) own
            else {
                val others = leads.filterKeys { it != key }.values
                val fresh = front.indices.filter { i -> others.none { it.shown.has(front[i], LEAD) } }
                (fresh + (front.indices - fresh.toSet())).take(LEAD)
            }
        }
        if (settled == null) leads[key] = Lead(ids, picked, RowRepeats.Shown(RowToCompare(Unit, title, picked.map { front[it] })))
        if (picked == front.indices.take(LEAD)) return items
        val first = picked.toSet()
        return picked.map { items[it] } + items.filterIndexed { i, _ -> i !in first }
    }

    companion object {
        /** Posters across a phone. */
        private const val LEAD = 3
        /** How far down a row a new lead may come from, so it's still one of its best. */
        private const val REACH = 12

        private val ordered = setOf(
            "top", "best", "rated", "ranked", "ranking", "charts", "chart", "new", "newest", "latest", "recent", "recently", "today", "week", "month",
            "soon", "upcoming", "premiered", "released", "releases", "schedule", "calendar", "airing today", "history", "continue", "watchlist",
        )

        /** The order of a row called [title] means something. */
        internal fun inOrder(title: String): Boolean = title.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).any { it in ordered }
    }
}

fun MetaPreview.rowTitle() = RowTitle(setOf(id), name, releaseInfo?.take(4)?.toIntOrNull(), type.lowercase() == "movie")
