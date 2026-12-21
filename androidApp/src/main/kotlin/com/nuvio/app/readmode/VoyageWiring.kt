package com.nuvio.app.readmode

import android.app.Application
import android.content.Context
import android.content.Intent
import com.nuvio.app.voyage.OfflineItemState
import com.nuvio.app.voyage.ReadBook
import com.nuvio.app.voyage.ReadContinue
import com.nuvio.app.voyage.ReadDownload
import com.nuvio.app.voyage.ReadHistoryRow
import com.nuvio.app.voyage.ReadSnapshot
import com.nuvio.app.voyage.VoyageActivityLog
import com.nuvio.app.voyage.VoyageBridge
import com.nuvio.app.voyage.VoyageNav
import com.nuvio.app.voyage.VoyageRange
import com.nuvio.app.voyage.VoyageScreen
import eu.kanade.tachiyomi.EmbeddedHost
import eu.kanade.tachiyomi.voyage.VoyageRead
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.TimeZone

/** Connects the MugiVerse voyage screens (Watch side) to the Read side's real data. */
internal object VoyageWiring {
    fun install(app: Application, modes: ReadModeController) {
        // MugiVerse profiles: the owner keeps "mugi_voyage"; other profiles have their own (log, bounties, appearance…)
        val activeProfile = eu.kanade.tachiyomi.mugi.MugiProfileStore.activeId(app)
        val prefs = app.getSharedPreferences(
            if (activeProfile == eu.kanade.tachiyomi.mugi.MugiProfileStore.OWNER_ID) "mugi_voyage" else "mugi_voyage_p_$activeProfile",
            Context.MODE_PRIVATE,
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, _ -> })
        com.nuvio.app.mugi.mugiBlurSupported = android.os.Build.VERSION.SDK_INT >= 31

        VoyageBridge.load = { key -> prefs.getString(key, null) }
        VoyageBridge.save = { key, value -> prefs.edit().putString(key, value).apply() }
        com.nuvio.app.mugi.MugiMotion.load()
        VoyageBridge.localDay = { ms -> Math.floorDiv(ms + TimeZone.getDefault().getOffset(ms), 86_400_000L) }
        VoyageBridge.rangeStartDay = { range ->
            val now = System.currentTimeMillis()
            val today = VoyageBridge.localDay(now)
            val cal = Calendar.getInstance()
            when (range) {
                VoyageRange.WEEK -> today - ((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7) // Monday first
                VoyageRange.MONTH -> today - (cal.get(Calendar.DAY_OF_MONTH) - 1)
                VoyageRange.YEAR -> today - (cal.get(Calendar.DAY_OF_YEAR) - 1)
                VoyageRange.ALL -> null
            }
        }
        // Captain's Quarters: reading disappears from Watch the moment Read locks, and comes back on unlock
        eu.kanade.tachiyomi.vault.Vault.onReadLockChanged = { locked ->
            if (locked) com.nuvio.app.voyage.VoyageData.readSnapshot.value = null else com.nuvio.app.voyage.VoyageData.refreshRead()
        }
        // "Download over Wi-Fi only": one setting for both sides (Read's own preference)
        VoyageBridge.wifiOnly = { VoyageRead.wifiOnly() }
        VoyageBridge.setWifiOnly = { on -> VoyageRead.setWifiOnly(on) }
        com.nuvio.app.features.downloads.DownloadsRepository.networkAllowsDownload = {
            val metered: Boolean = runCatching {
                val cm: android.net.ConnectivityManager = app.getSystemService(android.net.ConnectivityManager::class.java)
                cm.isActiveNetworkMetered
            }.getOrDefault(false)
            !(VoyageRead.wifiOnly() && metered)
        }
        VoyageBridge.freeBytes = { runCatching { android.os.StatFs(app.filesDir.path).availableBytes }.getOrNull() }

        VoyageBridge.isPrivateBook = { id -> runCatching { eu.kanade.tachiyomi.vault.Vault.isPrivate(id) }.getOrDefault(true) }
        VoyageBridge.readSnapshot = {
            withContext(Dispatchers.IO) {
                val s = VoyageRead.snapshot()
                ReadSnapshot(
                    history = s.history.map { ReadHistoryRow(it.mangaId, it.chapterId, it.readAt, it.durationMs, it.chapterRead) },
                    books = s.books.map {
                        ReadBook(it.mangaId, it.title, it.coverUrl, it.isNovel, it.favorite, it.totalChapters, it.readCount, it.lastRead, it.genres, it.language, it.downloadCount)
                    },
                    continueReading = s.continueReading.map {
                        ReadContinue(it.mangaId, it.chapterId, it.title, it.coverUrl, it.isNovel, it.chapterNumber, it.readAt, it.totalChapters, it.readCount)
                    },
                    downloadedChapters = s.downloadedChapters,
                )
            }
        }
        VoyageBridge.resumeRead = { mangaId, chapterId ->
            scope.launch {
                val target = withContext(Dispatchers.IO) { runCatching { VoyageRead.resumeChapterId(mangaId, chapterId) }.getOrDefault(chapterId) }
                modes.startFromCurrent(eu.kanade.tachiyomi.ui.reader.ReaderActivity.newIntent(app, mangaId, target))
            }
        }
        VoyageBridge.openReadBook = { mangaId ->
            modes.startFromCurrent(
                modes.readActivityIntent(app)
                    .setAction("eu.kanade.tachiyomi.SHOW_MANGA")
                    .putExtra("manga", mangaId)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }
        VoyageBridge.openReadDownloadQueue = {
            modes.startFromCurrent(
                modes.readActivityIntent(app)
                    .setAction("eu.kanade.tachiyomi.SHOW_DOWNLOADS")
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }
        VoyageBridge.readDownloads = flow {
            emitAll(
                VoyageRead.downloads().map { list ->
                    list.map {
                        ReadDownload(
                            chapterId = it.chapterId,
                            mangaId = it.mangaId,
                            title = it.title,
                            chapterName = it.chapterName,
                            state = when (it.state) {
                                VoyageRead.DlState.QUEUED -> OfflineItemState.QUEUED
                                VoyageRead.DlState.DOWNLOADING -> OfflineItemState.DOWNLOADING
                                VoyageRead.DlState.PAUSED -> OfflineItemState.PAUSED
                                VoyageRead.DlState.COMPLETED -> OfflineItemState.COMPLETED
                                VoyageRead.DlState.FAILED -> OfflineItemState.FAILED
                            },
                            progress = it.progress,
                        )
                    }
                },
            )
        }
        VoyageBridge.downloadNextChapters = { mangaId, count -> withContext(Dispatchers.IO) { VoyageRead.downloadNext(mangaId, count) } }
        VoyageBridge.pauseReadDownloads = { runCatching { VoyageRead.pause() } }
        VoyageBridge.resumeReadDownloads = { runCatching { VoyageRead.resume() } }
        VoyageBridge.cancelReadDownload = { id -> runCatching { VoyageRead.cancel(id) } }

        // From the Read side: open a voyage screen on the Watch side; closing it comes back to Read.
        EmbeddedHost.openVoyage = { activity, screen ->
            val target = runCatching { VoyageScreen.valueOf(screen) }.getOrNull()
            if (target != null) {
                VoyageNav.open(target, fromRead = true)
                modes.openWatch(activity)
            }
        }

        // Fingerprint / PIN / pattern: the phone's own prompt (never stored, never skipped)
        VoyageBridge.authenticate = { title ->
            val activity = modes.current()
            if (activity == null) {
                "Unlocking isn't available right now."
            } else {
                withContext(Dispatchers.Main) { eu.kanade.tachiyomi.vault.Vault.authenticateFrom(activity, title) }
            }
        }
        // Lock again when MugiVerse goes to the background (reading privacy and the Private Library)
        app.registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            private var started = 0
            override fun onActivityStarted(a: android.app.Activity) {
                if (started == 0) runCatching { eu.kanade.tachiyomi.vault.Vault.onAppForeground() }
                started++
            }
            override fun onActivityStopped(a: android.app.Activity) {
                started = (started - 1).coerceAtLeast(0)
                if (started == 0 && !a.isChangingConfigurations) {
                    com.nuvio.app.voyage.ReadingPrivacy.onAppBackground()
                    runCatching { eu.kanade.tachiyomi.vault.Vault.onAppBackground() }
                }
            }
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) = Unit
            override fun onActivityResumed(a: android.app.Activity) = Unit
            override fun onActivityPaused(a: android.app.Activity) = Unit
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) = Unit
            override fun onActivityDestroyed(a: android.app.Activity) = Unit
        })
        runCatching { com.nuvio.app.voyage.ReadingPrivacy.ensureLoaded() }
        // the phone's screen locking always locks Read and the Private Library (no timeout)
        runCatching {
            app.registerReceiver(
                object : android.content.BroadcastReceiver() {
                    override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                        runCatching { eu.kanade.tachiyomi.vault.Vault.onScreenOff() }
                    }
                },
                android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF),
            )
        }

        runCatching { VoyageActivityLog.start() }
    }
}
