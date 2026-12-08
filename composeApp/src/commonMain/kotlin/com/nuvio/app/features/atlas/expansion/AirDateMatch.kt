package com.nuvio.app.features.atlas.expansion

import kotlin.math.abs

/**
 * Matches an AniList anime's episodes to TMDB episodes by original air date (pure, unit-tested).
 *
 * Dates alone are not trusted:
 * - a regional listing can run a fixed number of days behind (a constant offset up to ±14 days is detected from all
 *   episodes together, never per episode), and late-night Japanese slots fall on the next calendar day (±1 day);
 * - double episodes (two AniList episodes on one TMDB episode, or one on two) are left unmatched;
 * - TMDB season 0 (specials) is ignored unless asked for;
 * - numbering may differ (split seasons, cours, continuous numbering), so the result is a mapping, not a renumbering,
 *   and it must keep the episode order;
 * - the mapping is VERIFIED only when at least 3 episodes aired, 90 % or more of them match one-to-one with a single
 *   offset, and the order holds. Anything less stays unverified and Story Memory doesn't use it.
 */
object AirDateMatch {
    data class AlEp(val number: Int, val day: Long)
    data class TvEp(val season: Int, val episode: Int, val day: Long?)

    data class Result(
        val mapping: Map<Int, Pair<Int, Int>>,
        val verified: Boolean,
        val offsetDays: Int,
        val matched: Int,
        val total: Int,
        val note: String,
    )

    fun match(al: List<AlEp>, tv: List<TvEp>, includeSpecials: Boolean = false): Result {
        val alEps = al.distinctBy { it.number }.sortedBy { it.number }
        val pool = tv.filter { it.day != null && (includeSpecials || it.season > 0) }
        if (alEps.isEmpty() || pool.isEmpty()) return Result(emptyMap(), false, 0, 0, alEps.size, "No air dates to compare.")

        fun near(e: AlEp, off: Int) = pool.filter { abs(it.day!! - (e.day + off)) <= 1 }

        fun mappingFor(off: Int): Map<Int, Pair<Int, Int>> {
            val claims = HashMap<TvEp, MutableList<Int>>()
            val single = HashMap<Int, TvEp>()
            alEps.forEach { e ->
                // the nearest date only; two TMDB episodes equally near (one AniList episode split in two) → not matched
                val best = near(e, off).groupBy { abs(it.day!! - (e.day + off)) }.minByOrNull { it.key }?.value.orEmpty()
                if (best.size == 1) { single[e.number] = best[0]; claims.getOrPut(best[0]) { ArrayList() } += e.number }
            }
            // two AniList episodes on one TMDB episode (a double episode) → neither is matched
            return single.entries.filter { (_, t) -> claims[t]?.size == 1 }.sortedBy { it.key }
                .associate { it.key to (it.value.season to it.value.episode) }
        }

        // one offset for the whole run: the one that lets the most episodes match (never chosen per episode)
        val byOffset = (-14..14).associateWith { mappingFor(it) }
        val top = byOffset.values.maxOf { it.size }
        val best = byOffset.filter { it.value.size == top }
        val dayOf = pool.associate { (it.season to it.episode) to it.day!! }
        val alDay = alEps.associate { it.number to it.day }
        fun error(off: Int, m: Map<Int, Pair<Int, Int>>) = m.entries.sumOf { (n, t) -> abs(dayOf.getValue(t) - (alDay.getValue(n) + off)) }
        val offset = best.keys.minWithOrNull(compareBy<Int> { error(it, best.getValue(it)) }.thenBy { abs(it) }) ?: 0
        val mapping = best[offset].orEmpty()
        // if different shifts fit equally well but give different episodes, the dates can't tell them apart
        val oneWay = best.values.all { it == mapping }
        val ordered = mapping.values.zipWithNext().all { (a, b) -> a.first < b.first || (a.first == b.first && a.second < b.second) }
        val ratio = mapping.size.toDouble() / alEps.size
        val verified = alEps.size >= 3 && ratio >= 0.9 && ordered && oneWay
        val note = buildString {
            append("${mapping.size} of ${alEps.size} episodes matched by air date")
            if (offset != 0) append(" (TMDB lists them $offset day${if (abs(offset) == 1) "" else "s"} ${if (offset > 0) "later" else "earlier"})")
            if (!ordered) append("; the order doesn't hold")
            if (!oneWay) append("; the dates fit more than one way")
            if (!verified) append(" — not enough to rely on")
        }
        return Result(mapping, verified, offset, mapping.size, alEps.size, note)
    }

    /** "2024-04-07" → days since 1970-01-01 (UTC calendar), or null. */
    fun epochDay(iso: String?): Long? {
        val p = iso?.split('-')?.takeIf { it.size == 3 } ?: return null
        val y = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        val d = p[2].toIntOrNull() ?: return null
        // days-from-civil (Howard Hinnant)
        val yy = if (m <= 2) y - 1 else y
        val era = (if (yy >= 0) yy else yy - 399) / 400
        val yoe = yy - era * 400
        val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468L
    }

    /** AniList's airingAt (unix seconds) → the Japan calendar day it aired. */
    fun japanDay(airingAtSeconds: Long): Long {
        val t = airingAtSeconds + 9 * 3600
        return if (t >= 0) t / 86_400L else -((-t + 86_399L) / 86_400L)
    }
}
