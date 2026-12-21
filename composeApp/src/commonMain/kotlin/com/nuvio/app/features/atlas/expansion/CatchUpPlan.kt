package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.anidrama.AniDramaTime
import com.nuvio.app.features.atlas.AtlasEntry
import com.nuvio.app.features.atlas.AtlasFranchise
import com.nuvio.app.features.atlas.AtlasStatus
import com.nuvio.app.features.atlas.AtlasView
import com.nuvio.app.features.atlas.path

/*
 * Catch-Up Planner engine (pure, unit-tested): turns what's left of a franchise into day-by-day
 * sessions that never exceed your daily minutes unless you allow longer sessions. Lengths come only
 * from the sources (TMDB runtimes, AniList episode durations); unknown lengths are listed, not guessed.
 */

/** One thing left to watch, in story order. [unitMinutes] null = length unknown. */
data class PlanItem(
    val key: String,
    val title: String,
    /** Episodes left (1 for a movie); null = unknown count. */
    val units: Int?,
    val unitMinutes: Int?,
    val movie: Boolean,
    /** The real episode numbers left (TV seasons), so tasks say "S1 · E31–E32", not "episodes 1–2 of 22 left". */
    val episodeNumbers: List<Int>? = null,
    val season: Int? = null,
)

data class PlanSlot(
    val key: String,
    val text: String,
    /** Minutes this slot takes; null = length unknown (not counted). */
    val minutes: Int?,
    /** Longer than your daily time (you allowed longer sessions). */
    val longer: Boolean = false,
)

data class PlanDay(val iso: String, val weekday: Int, val slots: List<PlanSlot>) {
    val minutes: Int get() = slots.sumOf { it.minutes ?: 0 }
}

data class PlanResult(
    val days: List<PlanDay>,
    /** Sum of every known length left (what the plan has to fit). */
    val totalKnownMinutes: Int,
    /** Sum of the scheduled slots (equals [totalKnownMinutes] unless the plan is blocked or capped). */
    val scheduledMinutes: Int,
    /** Entries without a known length (listed, never counted). */
    val unknown: List<String>,
    /** The plan stops before this entry: it's longer than your daily time (allow longer sessions or splitting). */
    val blockedBy: String?,
    val blockedMinutes: Int?,
    val finishIso: String?,
    val deadline: String?,
    val fitsDeadline: Boolean?,
    /** Smallest daily time (15-min steps) that meets the deadline, when the current one doesn't. */
    val neededPerDay: Int?,
    val capped: Boolean,
)

private data class PUnit(
    val key: String, val title: String, val index: Int, val of: Int, var minutes: Int?, val movie: Boolean,
    var part: Int = 0, val last: Boolean = false,
    /** The real episode number (TV seasons), when known. */
    val ep: Int? = null, val season: Int? = null,
)

/** "S1 E31" / "E31" (no season) — the numbers the details page uses. */
internal fun episodeLabel(season: Int?, ep: Int, toEp: Int? = null): String {
    val range = if (toEp != null && toEp != ep) "E$ep–E$toEp" else "E$ep"
    return if (season != null && season > 0) "S$season $range" else range
}

private const val HORIZON_DAYS = 730

fun buildPlan(items: List<PlanItem>, s: AtlasXStore.PlanSettings, todayIso: String, withNeeded: Boolean = true): PlanResult {
    val units = ArrayDeque<PUnit>()
    val unknown = ArrayList<String>()
    items.forEach { it ->
        val n = it.units
        when {
            it.unitMinutes == null || n == null -> { unknown += it.title; units.addLast(PUnit(it.key, it.title, 1, 1, null, it.movie)) }
            n <= 0 -> {}
            else -> (1..n).forEach { i -> units.addLast(PUnit(it.key, it.title, i, n, it.unitMinutes, it.movie, ep = it.episodeNumbers?.getOrNull(i - 1), season = it.season)) }
        }
    }
    val total = units.sumOf { it.minutes ?: 0 }
    val budget = s.minutesPerDay.coerceIn(5, 24 * 60)
    val days = ArrayList<PlanDay>()
    var blocked: PUnit? = null
    val start = AniDramaTime.epochDay(todayIso) ?: 0L
    var offset = 0
    while (units.isNotEmpty() && offset < HORIZON_DAYS && blocked == null) {
        val iso = AniDramaTime.isoFromEpochDay(start + offset)
        val wd = AniDramaTime.weekdayOfEpochDay(start + offset)
        offset++
        if (wd !in s.days || iso in s.skipDates) continue
        val raw = ArrayList<Pair<PUnit, Int?>>() // unit, minutes used today
        var used = 0
        var longer = false
        while (units.isNotEmpty()) {
            val u = units.first()
            val m = u.minutes
            if (m == null) { raw += u to null; units.removeFirst(); continue }
            if (used + m <= budget) {
                raw += (if (u.part > 0) u.copy(part = u.part + 1, last = true) else u) to m
                used += m; units.removeFirst(); continue
            }
            if (used > 0) break // the day is full; carry on tomorrow
            // a fresh day and this one alone is longer than your daily time
            when {
                s.splitLong -> {
                    // video resumes where you stopped: watch part of it today, the rest on the next plan day
                    raw += u.copy(part = u.part + 1) to budget
                    u.minutes = m - budget
                    u.part += 1
                    used = budget
                }
                s.allowLonger -> { raw += u to m; used = m; longer = true; units.removeFirst() }
                else -> blocked = u
            }
            break
        }
        if (raw.isNotEmpty()) days += PlanDay(iso, wd, merge(raw, longer))
    }
    val scheduled = days.sumOf { it.minutes }
    val finish = days.lastOrNull { it.minutes > 0 }?.iso ?: days.lastOrNull()?.iso
    val deadline = s.deadline
    val fits = when {
        deadline == null -> null
        blocked != null || units.isNotEmpty() -> false
        else -> finish == null || finish <= deadline
    }
    val needed = if (withNeeded && deadline != null && fits == false && blocked == null) {
        (budget + 15..600 step 15).firstOrNull { mins ->
            buildPlan(items, s.copy(minutesPerDay = mins), todayIso, withNeeded = false).let { it.fitsDeadline == true }
        }
    } else null
    return PlanResult(
        days = days, totalKnownMinutes = total, scheduledMinutes = scheduled, unknown = unknown.distinct(),
        blockedBy = blocked?.let { label(it) }, blockedMinutes = blocked?.minutes,
        finishIso = finish, deadline = deadline, fitsDeadline = fits, neededPerDay = needed,
        capped = units.isNotEmpty() && blocked == null,
    )
}

private fun label(u: PUnit): String = when {
    u.movie -> u.title
    u.ep != null -> "${u.title} · ${episodeLabel(u.season, u.ep)}"
    u.of > 1 -> "${u.title} · episode ${u.index} of ${u.of} left"
    else -> u.title
}

/** Consecutive episodes of one entry become one slot ("Season 2 · episodes 3–4 of 10 left"). */
private fun merge(raw: List<Pair<PUnit, Int?>>, longer: Boolean): List<PlanSlot> {
    val out = ArrayList<PlanSlot>()
    var i = 0
    while (i < raw.size) {
        val (u, m) = raw[i]
        if (m == null) { out += PlanSlot(u.key, "${u.title} · length unknown (not counted)", null); i++; continue }
        if (u.part > 0) {
            out += PlanSlot(u.key, label(u) + if (u.last) " · finish it (part ${u.part})" else " · part ${u.part} (resume later)", m, longer = false)
            i++; continue
        }
        var j = i
        var sum = 0
        while (j < raw.size && raw[j].first.key == u.key && raw[j].second != null && raw[j].first.part == 0 &&
            (j == i || (raw[j].first.index == raw[j - 1].first.index + 1 &&
                // real numbers: a gap in your history splits the slot (E5, then E7–E8)
                (raw[j].first.ep == null || raw[j].first.ep == raw[j - 1].first.ep!! + 1)))
        ) { sum += raw[j].second!!; j++ }
        val last = raw[j - 1].first
        val text = when {
            u.movie -> u.title
            u.ep != null -> "${u.title} · ${episodeLabel(u.season, u.ep, last.ep)}"
            u.of <= 1 -> u.title
            j - i == 1 -> "${u.title} · episode ${u.index} of ${u.of} left"
            else -> "${u.title} · episodes ${u.index}–${last.index} of ${u.of} left"
        }
        out += PlanSlot(u.key, text, sum, longer = longer)
        i = j
    }
    return out
}

/** What's left of a franchise for the planner, in the shared Atlas order (released entries only). */
fun planItems(f: AtlasFranchise, s: AtlasXStore.PlanSettings): List<PlanItem> {
    val view = if (s.view == 1) AtlasView.COMPLETE else AtlasView.MAIN
    val p = f.path(view, s.recaps)
    return (p.placed + p.unplaced)
        .filter { it.status == AtlasStatus.NOT_STARTED || it.status == AtlasStatus.STARTED }
        .map { it.toPlanItem() }
}

private fun AtlasEntry.toPlanItem(): PlanItem = PlanItem(
    key = key, title = title,
    units = unitsLeft ?: if (openType == "movie") 1 else null,
    unitMinutes = unitMinutes ?: if (openType == "movie") minutesLeft else null,
    movie = openType == "movie" && (unitsLeft ?: 1) <= 1,
    episodeNumbers = remainingEpisodes?.takeIf { it.size == unitsLeft },
    season = seasonNumber,
)

/** The release to catch up before: the next dated upcoming entry (never a partial date). */
fun AtlasFranchise.nextRelease(): AtlasEntry? =
    entries.filter { it.status == AtlasStatus.UPCOMING && it.date != null }.minByOrNull { it.date!! }

/** Announced entries with only a partial date ("2027"): shown as such, never used as a deadline. */
fun AtlasFranchise.announcedPartial(): List<AtlasEntry> =
    entries.filter { it.status == AtlasStatus.UPCOMING && it.date == null && it.dateText != null }
