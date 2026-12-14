package com.nuvio.app.mugi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Gold-hat menu "Trackers" row (design handoff p.6): the real number of connected trackers, and a request to open
 * the Trackers settings (Integrations page: Trakt, Simkl, MDBList) that MainAppContent carries out.
 */
object MugiTrackersRow {
    /** A settings page the app should open (by SettingsPage name); MainAppContent clears it once done. */
    val settingsRequest = MutableStateFlow<String?>(null)

    fun open() { settingsRequest.value = "Integrations" }

    @Composable
    fun connectedCount(): Int {
        val trakt by com.nuvio.app.features.trakt.TraktAuthRepository.isAuthenticated.collectAsState()
        val simkl by com.nuvio.app.features.simkl.SimklAuthRepository.isAuthenticated.collectAsState()
        val mdb by com.nuvio.app.features.mdblist.MdbListTracker.isAuthenticated.collectAsState()
        return listOf(trakt, simkl, mdb).count { it }
    }
}
