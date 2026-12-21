package com.nuvio.app.features.atlas.expansion

import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.voyage.ReadBook
import com.nuvio.app.voyage.ReadHistoryRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalTasteTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L

    @Test
    fun picksExplainAndSkipStartedOrGenrelessTitles() {
        val genres = listOf(DnaShare("Drama", 10, 40), DnaShare("Thriller", 5, 20), DnaShare("Other", 3, 12))
        val saved = listOf(
            LibraryItem(id = "a", type = "movie", name = "Drama thriller", genres = listOf("Thriller", "Drama"), savedAtEpochMs = now - 90 * day),
            LibraryItem(id = "b", type = "movie", name = "Started", genres = listOf("Drama"), savedAtEpochMs = now),
            LibraryItem(id = "c", type = "movie", name = "No genres", savedAtEpochMs = now),
            LibraryItem(id = "d", type = "movie", name = "Comedy", genres = listOf("Comedy"), savedAtEpochMs = now),
        )
        val books = listOf(
            ReadBook(1, "Unread drama", null, false, true, 10, 0, 0, listOf("Drama"), "en", 0),
            ReadBook(2, "Private drama", null, false, true, 10, 0, 0, listOf("Drama"), "en", 0),
        )
        val picks = dnaPicks(genres, saved, touched = setOf("b"), books = books, isPrivateBook = { it == 2L }, excluded = { false }, now = now, savedAt = { it.savedAtEpochMs })
        assertEquals(listOf("Drama thriller", "Unread drama"), picks.map { it.title })
        assertTrue(picks[0].why.startsWith("Matches your top genres: Drama, Thriller"))
    }

    @Test
    fun finishingAloneIsNotAFavourite() {
        assertNull(favouriteSignals(null, rewatched = false, episodes = 0, finishedMovie = true, lastActivity = now - 400 * day, now = now))
        assertNull(favouriteSignals(null, rewatched = false, episodes = 30, finishedMovie = false, lastActivity = now - 400 * day, now = now))
        assertNotNull(favouriteSignals(9.0, rewatched = false, episodes = 0, finishedMovie = true, lastActivity = now - 400 * day, now = now))
        assertNotNull(favouriteSignals(null, rewatched = true, episodes = 0, finishedMovie = true, lastActivity = now - 400 * day, now = now))
        // recent, or a low score: never
        assertNull(favouriteSignals(9.0, rewatched = true, episodes = 0, finishedMovie = true, lastActivity = now - 30 * day, now = now))
        assertNull(favouriteSignals(5.0, rewatched = true, episodes = 60, finishedMovie = false, lastActivity = now - 400 * day, now = now))
    }

    @Test
    fun rewatchedMovieIsFound() {
        val watched = listOf(WatchedItem(id = "tt1", type = "movie", name = "Loved", markedAtEpochMs = now - 500 * day))
        val progress = listOf(
            WatchProgressEntry(
                contentType = "movie", parentMetaId = "tt1", parentMetaType = "movie", videoId = "tt1", title = "Loved",
                lastPositionMs = 500, durationMs = 1000, lastUpdatedEpochMs = now - 300 * day, seasonNumber = null, episodeNumber = null,
            ),
        )
        val fav = forgottenFavourites(watched, progress, { null }, now, "movie", { true })
        assertEquals(listOf("tt1"), fav.map { it.key })
        assertTrue(fav[0].detail.contains("watched it again"))
    }

    @Test
    fun forgottenBooksNeedABurstAndSkipPrivate() {
        val books = listOf(
            ReadBook(1, "Binged", null, false, true, 40, 40, now - 300 * day, emptyList(), "en", 0),
            ReadBook(2, "Slow", null, false, true, 40, 40, now - 300 * day, emptyList(), "en", 0),
            ReadBook(3, "Private binge", null, false, true, 40, 40, now - 300 * day, emptyList(), "en", 0),
        )
        val hist = (1..40).map { ReadHistoryRow(1, it.toLong(), now - 320 * day + it * 3_600_000L, 0, true) } +
            (1..40).map { ReadHistoryRow(2, 100L + it, now - 700 * day + it * 10 * day, 0, true) } +
            (1..40).map { ReadHistoryRow(3, 200L + it, now - 320 * day + it * 3_600_000L, 0, true) }
        assertEquals(listOf("Binged"), forgottenBooks(books, hist, { it == 3L }, now).map { it.title })
    }
}
