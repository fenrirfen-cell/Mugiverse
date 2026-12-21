package com.nuvio.app.mugi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Shared Trackers (design handoff p.6 / p.17): ONE Trackers screen for Cinema and Library.
 * - Cinema: gold-hat "Trackers" row → [open] → Settings page TraktAuthentication (the tracking page), which in Modern
 *   draws the shared list (features/settings/MugiSharedTrackersPage.kt).
 * - Library: the reader's Trackers entry asks the host to open the same page (reader side:
 *   eu.kanade.presentation.more.settings.screen.MugiSharedTrackers.openShared, wired by the app host).
 * - Reader trackers (AniList, MyAnimeList, Kitsu, MangaUpdates, NovelUpdates, MangaBaka, NovelList, RanobeDB,
 *   Shikimori, Hikka, Bangumi, Komga, Kavita, Suwayomi) come from the reader through [readerTrackers] and sign in
 *   through [readerSignIn]; both are set by the app host (androidApp ReadModeController). Until they are set, those
 *   rows say "Unavailable" (never a guessed status).
 */
object MugiTrackersRow {
    /** A settings page the app should open (by SettingsPage name); MainAppContent clears it once done. */
    val settingsRequest = MutableStateFlow<String?>(null)

    /** The tracking page (Trakt / Simkl / MDBList + reader trackers, Library Source, Watch Progress). */
    const val TRACKERS_PAGE = "TraktAuthentication"

    fun open() { settingsRequest.value = TRACKERS_PAGE }

    /** One reader tracker's real state, by the reader's tracker id. */
    data class ReaderTracker(val id: Long, val name: String, val loggedIn: Boolean, val account: String?)

    /** Reader trackers by id; null = the reader hasn't reported (bridge not wired / Read side unavailable). */
    val readerTrackers = MutableStateFlow<Map<Long, ReaderTracker>?>(null)

    /** Opens the reader's sign-in (or account) flow for one tracker id; set by the app host. */
    var readerSignIn: ((Long) -> Unit)? = null

    /** Asks the reader to report its trackers again (e.g. when the Trackers page opens); set by the app host. */
    var refreshReader: (() -> Unit)? = null

    @Composable
    fun connectedCount(): Int {
        val trakt by com.nuvio.app.features.trakt.TraktAuthRepository.isAuthenticated.collectAsState()
        val simkl by com.nuvio.app.features.simkl.SimklAuthRepository.isAuthenticated.collectAsState()
        val mdb by com.nuvio.app.features.mdblist.MdbListTracker.isAuthenticated.collectAsState()
        val reader by readerTrackers.collectAsState()
        return listOf(trakt, simkl, mdb).count { it } + (reader?.values?.count { it.loggedIn } ?: 0)
    }
}
