package com.nuvio.app.features.atlas

/**
 * Following, organised (owner, Dec 11: The Rookie listed Seasons 1, 2, 3… each as "Now available"). Per followed
 * franchise, in story order:
 * - Continue: the entry you're in the middle of (one per franchise);
 * - Next: when nothing is in progress, the first main entry after the last one you finished;
 * - Newly released: released in the last [NEW_DAYS] days and not watched — old content is never called new;
 * - Upcoming: dated or announced entries still to come;
 * - Unwatched catalog: everything else you haven't watched, as ONE line per franchise ("5 more seasons"), not a row
 *   per season.
 */
object AtlasFollowing {

    const val NEW_DAYS = 45

    enum class Bucket(val title: String, val sub: String) {
        CONTINUE("Continue watching", "Where you are in each followed universe."),
        NEXT("Next up", "The next entry after the last one you finished."),
        NEW("Newly released", "Out in the last $NEW_DAYS days and not watched yet."),
        UPCOMING("Upcoming", "Followed entries that are on the way."),
        CATALOG("Not watched yet", "Older entries you haven't watched, one line per universe."),
    }

    data class Row(val franchise: AtlasFranchise, val entry: AtlasEntry, val bucket: Bucket, val label: String, val more: Int = 0)

    /** Pure (tested): days since 1970-01-01 for "yyyy-MM-dd"; null when it isn't a full date. */
    fun epochDay(iso: String?): Long? {
        val m = iso?.let { Regex("^(\\d{4})-(\\d{2})-(\\d{2})").find(it) } ?: return null
        var y = m.groupValues[1].toLong(); val mo = m.groupValues[2].toLong(); val d = m.groupValues[3].toLong()
        if (mo !in 1..12 || d !in 1..31) return null
        if (mo <= 2) y -= 1
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (mo + (if (mo > 2) -3 else 9)) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    private fun unitWord(f: AtlasFranchise, n: Int): String = AtlasProgressRules.summary(f.entries).unit.let { u ->
        if (n == 1) u else when (u) { "entry" -> "entries"; else -> u + "s" }
    }

    /** Pure (tested). */
    fun rows(followed: List<AtlasFranchise>, today: String): List<Row> {
        val todayDay = epochDay(today)
        val out = ArrayList<Row>()
        followed.forEach { f ->
            val p = f.path(AtlasView.COMPLETE, recaps = false)
            val inOrder = p.placed + p.unplaced
            val shown = HashSet<String>()
            val current = inOrder.firstOrNull { it.status == AtlasStatus.STARTED && it.role == AtlasRole.MAIN }
                ?: inOrder.firstOrNull { it.status == AtlasStatus.STARTED }
            if (current != null) {
                out += Row(f, current, Bucket.CONTINUE, AtlasProgressRules.entryLine(current) ?: "In progress")
                shown += current.key
            } else {
                val lastDone = inOrder.indexOfLast { it.status == AtlasStatus.WATCHED }
                val next = inOrder.drop(lastDone + 1).firstOrNull { it.role == AtlasRole.MAIN && it.status == AtlasStatus.NOT_STARTED }
                if (next != null && lastDone >= 0) { out += Row(f, next, Bucket.NEXT, "Next after what you finished"); shown += next.key }
            }
            // newly released: a full date within the window (a year alone is never "new")
            inOrder.filter { it.key !in shown && it.status == AtlasStatus.NOT_STARTED }.forEach { e ->
                val d = epochDay(e.date) ?: return@forEach
                if (todayDay != null && d <= todayDay && todayDay - d <= NEW_DAYS) {
                    out += Row(f, e, Bucket.NEW, "Released ${e.date}"); shown += e.key
                }
            }
            (inOrder.filter { it.status == AtlasStatus.UPCOMING } + p.announced).distinctBy { it.key }.forEach { e ->
                out += Row(f, e, Bucket.UPCOMING, "Release: " + (e.date ?: e.dateText ?: "TBA")); shown += e.key
            }
            val rest = inOrder.filter { it.key !in shown && it.status == AtlasStatus.NOT_STARTED }
            if (rest.isNotEmpty()) {
                val main = rest.count { it.role == AtlasRole.MAIN }
                val extra = rest.size - main
                val label = listOfNotNull(
                    main.takeIf { it > 0 }?.let { "$it ${unitWord(f, it)} not watched" },
                    extra.takeIf { it > 0 }?.let { "$it optional" },
                ).joinToString(" · ")
                out += Row(f, rest.first(), Bucket.CATALOG, label, more = rest.size)
            }
        }
        // upcoming soonest first (undated last); the rest keep the franchise order
        return out.sortedWith(compareBy<Row> { it.bucket.ordinal }.thenBy { if (it.bucket == Bucket.UPCOMING) (it.entry.date ?: it.entry.dateText ?: "9999") else "" })
    }
}
