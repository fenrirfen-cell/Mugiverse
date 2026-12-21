package com.nuvio.app.features.notifications

import com.nuvio.app.core.deeplink.buildMetaDeepLinkUrl
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.core.time.EpisodeReleaseDatePlatform
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import com.nuvio.app.mugi.MugiServices
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Optional "now streaming" alerts for titles saved in your Cinema Library (movies and shows):
 * when TMDB / JustWatch first lists one on a streaming service you picked (any service if none
 * picked), you get one notification. Never a predicted date: only a change already listed.
 * Own switch (independent of release notifications); runs when My List loads/changes, at most every
 * 12 hours, up to 40 titles, using the 1-day availability cache. The first look at a title only
 * records it, so titles already streaming never cause a flood; each title+service alerts once.
 */
object MugiServiceAlerts {
    val enabled = MutableStateFlow(false)
    private var read: ((String) -> String?)? = null
    private var write: ((String, String) -> Unit)? = null

    fun install(read: (String) -> String?, write: (String, String) -> Unit) {
        this.read = read; this.write = write
        enabled.value = read("alerts") == "1"
    }

    fun setEnabled(on: Boolean) { enabled.value = on; write?.invoke("alerts", if (on) "1" else "0") }

    /** Turning alerts on asks for Android's notification permission if needed; false = not granted. */
    suspend fun enable(): Boolean {
        val granted = runCatching {
            EpisodeReleaseNotificationPlatform.notificationsAuthorized() || EpisodeReleaseNotificationPlatform.requestAuthorization()
        }.getOrDefault(false)
        setEnabled(granted)
        if (granted) runIfDue()
        return granted
    }

    /** Runs a check when it's on and permitted (independent of release notifications). */
    suspend fun runIfDue() {
        if (!enabled.value) return
        if (!runCatching { EpisodeReleaseNotificationPlatform.notificationsAuthorized() }.getOrDefault(false)) return
        runCatching { check(EpisodeReleaseDatePlatform.nowEpochMs(), CurrentDateProvider.todayIsoDate()) }
    }

    internal suspend fun check(nowMs: Long, today: String) {
        if (!enabled.value) return
        val last = read?.invoke("alerts_last")?.toLongOrNull() ?: 0L
        if (nowMs - last < 12 * 3_600_000L) return
        write?.invoke("alerts_last", nowMs.toString())
        val seen = read?.invoke("alerts_seen").orEmpty().lines().mapNotNull { l ->
            val p = l.split('\t'); if (p.size < 2) null else p[0] to p[1].split(',').mapNotNull { it.toIntOrNull() }.toSet()
        }.toMap().toMutableMap()
        val wanted = MugiServices.selected.value
        val region = MugiServices.region()
        val items = LibraryRepository.uiState.value.items.filter { it.type == "movie" || it.type == "series" }.take(40)
        for (item in items) {
            val id = runCatching {
                com.nuvio.app.features.tmdb.TmdbService.ensureTmdbId(item.id, if (item.type == "movie") "movie" else "tv")
            }.getOrNull()?.toIntOrNull() ?: continue
            val offers = MugiServices.availability(item.type, id, region)
                .filter { it.kind == "Subscription" || it.kind == "Free" || it.kind == "With ads" }
            val now = offers.map { it.provider.id }.toSet()
            val before = seen[item.id]
            seen[item.id] = now
            if (before == null) continue // first look: record only
            val added = (now - before).filter { wanted.isEmpty() || it in wanted }
            if (added.isEmpty()) continue
            val service = offers.first { it.provider.id == added.first() }.provider.name
            runCatching {
                EpisodeReleaseNotificationPlatform.showTestNotification(
                    EpisodeReleaseNotificationRequest(
                        requestId = "mugi-now-streaming-${item.id}-${added.first()}",
                        notificationTitle = "Now on $service",
                        notificationBody = "${item.name} is now streaming on $service in $region · JustWatch",
                        releaseDateIso = today,
                        deepLinkUrl = buildMetaDeepLinkUrl(type = item.type, id = item.id),
                        backdropUrl = item.banner ?: item.poster,
                    ),
                )
            }
        }
        write?.invoke("alerts_seen", seen.entries.joinToString("\n") { "${it.key.replace('\t', ' ')}\t${it.value.joinToString(",")}" })
    }
}
