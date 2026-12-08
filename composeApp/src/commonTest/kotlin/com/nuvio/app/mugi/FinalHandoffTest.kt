package com.nuvio.app.mugi

import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.library.MugiKind
import com.nuvio.app.features.library.isAniDrama
import com.nuvio.app.features.library.mugiKind
import com.nuvio.app.readmode.FenrirPluginItem
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Checks for the final hand-off: app style, world separation in My List, plugin origins. */
class FinalHandoffTest {

    @AfterTest
    fun reset() {
        MugiAppStyle.voyageLocked = true
        MugiAppStyle.install(AppStyle.MODERN) {}
    }

    @Test
    fun voyageIsLockedWhileModernIsTheOnlyTheme() {
        var saved: AppStyle? = null
        MugiAppStyle.install(AppStyle.VOYAGE) { saved = it }
        // an existing Voyage user runs on Modern; their saved choice isn't overwritten
        assertTrue(MugiAppStyle.modern)
        assertEquals(null, saved)
        // no entry point can turn it on
        MugiAppStyle.set(AppStyle.VOYAGE)
        assertTrue(MugiAppStyle.modern)
        assertEquals(null, saved)
    }

    @Test
    fun modernAccentsMatchTheSpec() {
        MugiAppStyle.install(AppStyle.MODERN) {}
        // Modern corrections (Dec 2026): one ice-blue accent for Cinema too
        assertEquals(0xFF7DD3FC.toInt(), MugiMode.WATCH.accent.value.toLong().shr(32).toInt())
        assertEquals(0xFF7DD3FC.toInt(), MugiMode.ANI_DRAMA.accent.value.toLong().shr(32).toInt())
        // Silent Reveal brief: Modern Read is ice blue throughout (READ pill included)
        assertEquals(0xFF7DD3FC.toInt(), MugiMode.READ.accent.value.toLong().shr(32).toInt())
        assertEquals(MugiModern.Background, paletteFor(MugiMode.ANI_DRAMA).background)
    }

    @Test
    fun switchingStyleOnlyChangesLookAndIsPersisted() {
        var saved: AppStyle? = null
        MugiAppStyle.voyageLocked = false // (Voyage itself still works once it's reopened)
        MugiAppStyle.install(AppStyle.MODERN) { saved = it }
        MugiAppStyle.set(AppStyle.VOYAGE)
        assertEquals(AppStyle.VOYAGE, saved)
        assertFalse(MugiAppStyle.modern)
        // Voyage keeps its own (darker) accents
        assertEquals(0xFFB82430.toInt(), MugiMode.WATCH.accent.value.toLong().shr(32).toInt())
    }

    @Test
    fun animeIsNeverPlainTv() {
        val kitsu = LibraryItem(id = "kitsu:123", type = "series", name = "Some Anime", savedAtEpochMs = 0L)
        val tagged = LibraryItem(id = "tt999", type = "series", name = "Tagged", savedAtEpochMs = 0L, mediaCategory = "anime")
        val show = LibraryItem(id = "tt111", type = "series", name = "A TV Show", savedAtEpochMs = 0L)
        val film = LibraryItem(id = "tt222", type = "movie", name = "A Film", savedAtEpochMs = 0L)
        assertEquals(MugiKind.ANIME, kitsu.mugiKind())
        assertEquals(MugiKind.ANIME, tagged.mugiKind())
        assertEquals(MugiKind.SERIES, show.mugiKind())
        assertEquals(MugiKind.MOVIES, film.mugiKind())
        assertTrue(kitsu.mugiKind().isAniDrama)
        assertFalse(show.mugiKind().isAniDrama)
        assertFalse(film.mugiKind().isAniDrama)
    }

    @Test
    fun pluginOriginIsNeverMadeUp() {
        val named = FenrirPluginItem(id = "a", name = "9anime", version = "1", lang = "en", repoName = "Some Repo", repoUrl = "https://example.org/repo.json")
        val urlOnly = FenrirPluginItem(id = "b", name = "9anime", version = "1", lang = "en", repoUrl = "https://example.org/repo.json")
        val unknown = FenrirPluginItem(id = "c", name = "9anime", version = "1", lang = "en")
        assertEquals("Some Repo", named.originLabel)
        assertEquals("https://example.org/repo.json", urlOnly.originLabel)
        assertEquals("Unknown repository", unknown.originLabel)
    }
}
