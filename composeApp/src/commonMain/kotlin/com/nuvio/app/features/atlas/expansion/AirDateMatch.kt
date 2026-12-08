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
 * - dates are never enough on their own: the mapped TMDB episodes must be one unbroken run, and an independent fact
 *   must agree — AniList's own episode count for a finished entry (every episode matched), or, for one still airing,
 *   a TMDB run that starts a season or follows a break of 3+ weeks (a cour boundary);
 * - the mapping is VERIFIED only when at least 3 episodes aired, 90 % or more of them match one-to-one with a single
 *   offset, the order holds and the corroboration above holds. Anything less stays unverified and isn't used.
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

    /** [expectedEpisodes]: AniList's episode count (finished entries); [airing]: the entry is still airing. */
    fun match(al: List<AlEp>, tv: List<TvEp>, includeSpecials: Boolean = false, expectedEpisodes: Int? = null, airing: Boolean = false): Result {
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
        // corroboration: one unbroken TMDB run, plus AniList's count (finished) or a season/cour start (airing)
        val tvOrder = pool.sortedWith(compareBy({ it.season }, { it.episode })).map { it.season to it.episode }
        val pos = mapping.values.map { tvOrder.indexOf(it) }
        val unbroken = pos.isNotEmpty() && pos.zipWithNext().all { (a, b) -> b == a + 1 }
        val firstTv = pos.minOrNull()?.let { tvOrder[it] }
        val prev = pos.minOrNull()?.takeIf { it > 0 }?.let { tvOrder[it - 1] }
        val startsRun = firstTv != null && (firstTv.second == 1 || prev == null || prev.first != firstTv.first ||
            (pool.first { it.season to it.episode == firstTv }.day!! - pool.first { it.season to it.episode == prev }.day!!) >= 21)
        val counted = !airing && expectedEpisodes != null && expectedEpisodes == alEps.size && mapping.size == alEps.size
        val corroborated = unbroken && (counted || (airing && startsRun))
        val verified = alEps.size >= 3 && ratio >= 0.9 && ordered && oneWay && corroborated
        val note = buildString {
            append("${mapping.size} of ${alEps.size} episodes matched by air date")
            if (offset != 0) append(" (TMDB lists them $offset day${if (abs(offset) == 1) "" else "s"} ${if (offset > 0) "later" else "earlier"})")
            if (!ordered) append("; the order doesn't hold")
            if (!oneWay) append("; the dates fit more than one way")
            if (!corroborated) append(if (!unbroken) "; the TMDB episodes aren't one unbroken run" else "; nothing independent of the dates confirms it")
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
