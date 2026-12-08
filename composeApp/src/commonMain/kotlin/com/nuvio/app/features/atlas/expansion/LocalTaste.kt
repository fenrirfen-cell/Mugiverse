package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.voyage.ReadBook
import com.nuvio.app.voyage.ReadHistoryRow

/*
 * Media DNA picks and Forgotten Favourites: pure, local, unit-tested. Only data already on the phone is used
 * (My List, watch history and progress, tracker scores already synced, the regular Library); no request is made.
 */

private const val DAY = 86_400_000L

private fun agoText(now: Long, then: Long): String {
    val days = ((now - then) / DAY).coerceAtLeast(0)
    return when {
        days < 60 -> "${days / 7} weeks ago"
        days < 730 -> "${days / 30} months ago"
        else -> "${days / 365} years ago"
    }
}

/* ───────────── Media DNA picks ───────────── */

data class DnaPick(
    val key: String,
    val title: String,
    val poster: String?,
    /** Why it's suggested, always shown. */
    val why: String,
    val openId: String? = null,
    val openType: String? = null,
    val mangaId: Long? = null,
)

/**
 * Things you already have but haven't started — My List titles and regular-Library books — ranked by how well their
 * genres match your Media DNA genre shares. Titles without genre data are never suggested (no guessing).
 */
fun dnaPicks(
    genres: List<DnaShare>,
    saved: List<LibraryItem>,
    touched: Set<String>,
    books: List<ReadBook>,
    isPrivateBook: (Long) -> Boolean,
    excluded: (String) -> Boolean,
    now: Long,
    savedAt: (LibraryItem) -> Long = { 0L },
    limit: Int = 8,
): List<DnaPick> {
    val weight = genres.filter { it.label != "Other" && it.percent > 0 }.associate { it.label.lowercase() to it.percent }
    if (weight.isEmpty()) return emptyList()
    fun score(g: List<String>): Pair<Int, List<String>> {
        val hits = g.map { it.trim() }.filter { it.lowercase() in weight }.distinctBy { it.lowercase() }
            .sortedByDescending { weight[it.lowercase()] }
        return hits.sumOf { weight[it.lowercase()] ?: 0 } to hits
    }
    val out = ArrayList<Pair<Int, DnaPick>>()
    saved.filter { it.id !in touched && !excluded(it.id) && it.genres.isNotEmpty() }.forEach { s ->
        val (sc, hits) = score(s.genres)
        if (sc < 10 || hits.isEmpty()) return@forEach
        val when_ = savedAt(s).takeIf { it > 0 }?.let { " · saved " + agoText(now, it) } ?: " · on My List"
        out += sc to DnaPick("w:" + s.id, s.name, s.poster, "Matches your top genres: " + hits.take(3).joinToString(", ") + when_, openId = s.id, openType = s.type)
    }
    books.filter { it.favorite && it.readCount == 0L && !isPrivateBook(it.mangaId) && it.genres.isNotEmpty() }.forEach { b ->
        val (sc, hits) = score(b.genres)
        if (sc < 10 || hits.isEmpty()) return@forEach
        out += sc to DnaPick("r:" + b.mangaId, b.title, b.coverUrl, "Matches your top genres: " + hits.take(3).joinToString(", ") + " · in your Library, not started", mangaId = b.mangaId)
    }
    return out.sortedWith(compareByDescending<Pair<Int, DnaPick>> { it.first }.thenBy { it.second.title.lowercase() }).take(limit).map { it.second }
}

/* ───────────── Forgotten Favourites ───────────── */

data class FavouriteSignals(val points: Int, val reasons: List<String>, val lastActivity: Long)

/**
 * What makes a title a favourite: a high score (8+/10), watching again, a long run of episodes. Finishing something
 * is counted but is never enough on its own, and a low score (under 6) rules it out. Nothing touched in the last
 * 180 days is "forgotten".
 */
fun favouriteSignals(rating: Double?, rewatched: Boolean, episodes: Int, finishedMovie: Boolean, lastActivity: Long, now: Long): FavouriteSignals? {
    if (lastActivity <= 0 || now - lastActivity < 180 * DAY) return null
    if (rating != null && rating < 6.0) return null
    var p = 0
    val why = ArrayList<String>()
    if (rating != null && rating >= 9.0) { p += 4; why += "you rated it ${fmt(rating)}/10" }
    else if (rating != null && rating >= 8.0) { p += 3; why += "you rated it ${fmt(rating)}/10" }
    if (rewatched) { p += 3; why += "you watched it again" }
    when {
        episodes >= 50 -> { p += 3; why += "$episodes episodes watched" }
        episodes >= 24 -> { p += 2; why += "$episodes episodes watched" }
        episodes >= 10 -> { p += 1; why += "$episodes episodes watched" }
    }
    if (finishedMovie) { p += 1; why += "finished" }
    val strong = (rating != null && rating >= 8.0) || rewatched || episodes >= 50
    if (!strong || p < 3) return null
    why += "last seen " + agoText(now, lastActivity)
    return FavouriteSignals(p, why, lastActivity)
}

private fun fmt(r: Double) = if (r % 1.0 == 0.0) r.toInt().toString() else ((r * 10).toInt() / 10.0).toString()

/** Watch side: one entry per title (movies by id, series by series id). */
fun forgottenFavourites(
    watched: List<WatchedItem>,
    progress: List<WatchProgressEntry>,
    rating: (WatchedItem) -> Double?,
    now: Long,
    kind: String,
    ok: (String) -> Boolean,
    limit: Int = 2,
): List<RediscoverItem> {
    val progressBy = progress.groupBy { it.parentMetaId }
    return watched.filter { if (kind == "movie") it.type == "movie" else it.type != "movie" }.groupBy { it.id }.mapNotNull { (id, items) ->
        if (!ok(id)) return@mapNotNull null
        val first = items.minByOrNull { it.markedAtEpochMs } ?: return@mapNotNull null
        val prog = progressBy[id].orEmpty()
        val last = maxOf(items.maxOf { it.markedAtEpochMs }, prog.maxOfOrNull { it.lastUpdatedEpochMs } ?: 0L)
        val isMovie = first.type == "movie"
        val episodes = if (isMovie) 0 else items.mapNotNull { w -> if (w.season != null && w.episode != null) w.season to w.episode else null }.distinct().size
        val rewatched = if (isMovie) {
            prog.any { it.lastUpdatedEpochMs > first.markedAtEpochMs + DAY }
        } else {
            val markedAt = items.filter { it.season != null && it.episode != null }.associate { (it.season!! to it.episode!!) to it.markedAtEpochMs }
            prog.any { p -> p.seasonNumber != null && p.episodeNumber != null && (markedAt[p.seasonNumber!! to p.episodeNumber!!] ?: Long.MAX_VALUE) + DAY < p.lastUpdatedEpochMs }
        }
        val sig = favouriteSignals(rating(first), rewatched, episodes, isMovie, last, now) ?: return@mapNotNull null
        sig to RediscoverItem(
            key = id, title = first.name, poster = first.poster ?: prog.firstNotNullOfOrNull { it.poster }, reason = RediscoverReason.FAVOURITE,
            detail = sig.reasons.joinToString(" · ").replaceFirstChar { it.uppercase() }, openId = id, openType = first.type, saved = false,
        )
    }.sortedWith(compareByDescending<Pair<FavouriteSignals, RediscoverItem>> { it.first.points }.thenBy { it.first.lastActivity }).take(limit).map { it.second }
}

/**
 * Reading side, for Media DNA's Library view: a long book you finished and read in a burst (30+ chapters within 14
 * days), not opened for 180+ days. Finishing alone never counts. Private books never reach this.
 */
fun forgottenBooks(books: List<ReadBook>, history: List<ReadHistoryRow>, isPrivateBook: (Long) -> Boolean, now: Long, limit: Int = 2): List<DnaPick> {
    val byBook = history.filter { it.readAt > 0 }.groupBy { it.mangaId }
    return books.filter { !isPrivateBook(it.mangaId) && it.totalChapters >= 30 && it.readCount >= it.totalChapters && now - it.lastRead >= 180 * DAY }
        .mapNotNull { b ->
            val times = byBook[b.mangaId].orEmpty().map { it.readAt }.sorted()
            var burst = 0
            var j = 0
            for (i in times.indices) { while (times[i] - times[j] > 14 * DAY) j++; burst = maxOf(burst, i - j + 1) }
            if (burst < 30) return@mapNotNull null
            b to DnaPick("f:" + b.mangaId, b.title, b.coverUrl, "Finished all ${b.totalChapters} chapters · read $burst in two weeks · last read " + agoText(now, b.lastRead), mangaId = b.mangaId)
        }.sortedBy { it.first.lastRead }.take(limit).map { it.second }
}
