package com.nuvio.app.readmode

import com.nuvio.app.features.updater.AppUpdaterController
import kotlinx.coroutines.plus

/**
 * One app-wide updater, shared by Watch and Read. Before, the updater only existed once the Watch
 * side had been opened, so opening straight on Read never found updates.
 */
object FenrirAppUpdates {
    val controller: AppUpdaterController by lazy { AppUpdaterController(kotlinx.coroutines.MainScope() + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }) }

    private var lookedAt = 0L

    /** Pure (unit-tested). */
    internal fun isOld(lookedAt: Long, now: Long, gapMs: Long): Boolean = now - lookedAt >= gapMs || now < lookedAt

    /**
     * Looks for a new version quietly, unless it did so less than [gapMs] ago. The app only looked when it started, so with
     * MugiVerse left open, Alerts said "all caught up" while a new beta was out (owner's report, Dec 27).
     */
    fun checkIfOld(gapMs: Long) {
        val policy = com.nuvio.app.core.build.AppFeaturePolicy.inAppUpdaterEnabled
        if (!policy || !com.nuvio.app.features.updater.AppUpdaterPlatform.isSupported || com.nuvio.app.features.updater.AppUpdaterPlatform.isDebugBuild) return
        val state = controller.uiState.value
        if (state.isChecking || state.isDownloading || state.showUnknownSourcesDialog) return
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        if (!isOld(lookedAt, now, if (state.checkFailed) minOf(gapMs, 15_000L) else gapMs)) return
        lookedAt = now
        controller.checkForUpdates(force = false, showNoUpdateFeedback = false, keepPutAway = true)
    }

    /** Back in the app: a look now and then. Not at the start (the app does that itself). A version put away with the cross stays away. */
    fun onResume() {
        if (lookedAt == 0L) { lookedAt = kotlin.time.Clock.System.now().toEpochMilliseconds(); return }
        checkIfOld(30 * 60_000L)
    }

    /** Point the Read side's hooks at the shared updater (safe to call more than once). */
    fun wire() {
        val c = controller
        FenrirPullRefresh.checkForUpdates = { c.checkForUpdates(force = false, showNoUpdateFeedback = false) }
        FenrirPullRefresh.updaterState = c.uiState
        FenrirPullRefresh.downloadUpdate = c::downloadUpdate
        FenrirPullRefresh.installUpdate = c::installDownloadedUpdate
        FenrirPullRefresh.dismissUpdate = c::dismissDialog
    }
}
