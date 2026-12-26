package com.nuvio.app.features.tube

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.text.format.DateFormat
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.nuvio.app.features.notifications.EpisodeReleaseNotificationPlatform
import com.nuvio.app.voyage.VoyageBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * MugiTube's notifications (owner-approved mockup, Dec 24). Android looks about every 15 minutes, its shortest interval, at
 * the list behind the bell on YouTube: one question for all channels. "Right away" is [TubeHearing]. What is new and what
 * it says is decided in [TubeAlerts] (tested).
 */
object TubeNotices : TubeAlertsPhone {
    private const val WORK = "mugi_tube_alerts"
    private const val CHANNEL = "mugi_tube_videos"
    private const val KEY = "mugi_tube_alerts"
    private const val HOUR = 3_600_000L

    private lateinit var app: Context
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _kept = MutableStateFlow(TubeAlerts.Kept())
    override val kept: StateFlow<TubeAlerts.Kept> = _kept
    private var loaded = false
    private val turn = Mutex()

    fun install(context: Context) {
        app = context.applicationContext
        TubeBridge.phone = this
    }

    @Synchronized
    private fun ensureLoaded() {
        TubeStore.ensureLoaded()
        if (loaded) return
        loaded = true
        runCatching { VoyageBridge.load(KEY)?.let { json.decodeFromString(TubeAlerts.Kept.serializer(), it) } }.getOrNull()?.let { _kept.value = it }
    }

    private fun keep(k: TubeAlerts.Kept) {
        _kept.value = k
        runCatching { VoyageBridge.save(KEY, json.encodeToString(TubeAlerts.Kept.serializer(), k)) }
    }

    private fun wanted(d: TubeData): Boolean = TubeBridge.available && (d.alerts || d.alertsLive)

    override fun sync() {
        ensureLoaded()
        val d = TubeStore.state.value
        val on = wanted(d)
        runCatching {
            val work = WorkManager.getInstance(app)
            if (on && (TubeBridge.signedIn.value || d.channels.isNotEmpty())) {
                val request = PeriodicWorkRequestBuilder<TubeNoticesWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setInitialDelay(1, TimeUnit.MINUTES)
                    .build()
                work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
            } else {
                work.cancelUniqueWork(WORK)
            }
        }
        listen(on && d.alertsNow)
    }

    /** Another account, or none: what it had behind its bell says nothing about the next one. */
    fun forget() {
        app.getSharedPreferences("mugi_tube_bell", Context.MODE_PRIVATE).edit().clear().apply()
        ensureLoaded()
        keep(_kept.value.copy(started = false, looked = 0, good = 0, problem = ""))
        sync()
    }

    // --- looking

    private class Look(val items: List<TubeAlert>, val before: Set<String>, val shown: Set<String>, val read: Boolean)

    /** Asks YouTube, and shows what is new. */
    suspend fun look() { ensureLoaded(); if (wanted(TubeStore.state.value)) search() }

    private suspend fun search(): Look = turn.withLock {
        val now = System.currentTimeMillis()
        val was = _kept.value
        var problem = ""
        val signedIn = withContext(Dispatchers.Main) { TubeAccount.look() }
        val list = if (!signedIn) null else try {
            val answer = TubeReader.alerts(app)
            withContext(Dispatchers.Default) { TubeNext.alerts(answer, now) }.also { if (!it.signedIn) problem = "signed out" }.takeIf { it.signedIn }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TubeNotices", "The list behind the bell didn't come", e)
            problem = e.message.orEmpty().take(80).ifEmpty { "no answer" }
            null
        }
        val new: List<TubeAlert>
        if (list != null) {
            new = TubeAlerts.fresh(list.items, was, now)
            keep(was.with(list.items.map { it.video.id }).copy(started = true, looked = now, good = now, problem = ""))
        } else {
            // the backup: the channels you follow in MugiTube, one by one. Not for one bad moment: that has no bells
            new = if (!signedIn || now - was.good > 2 * HOUR) channels(now) else emptyList()
            keep(_kept.value.copy(looked = now, problem = problem))
        }
        val shown = new.sortedBy { it.at }.takeLast(12).filter { show(it) }.map { it.video.id }.toSet()
        Look(list?.items.orEmpty(), was.known.toSet(), shown, list != null)
    }

    private suspend fun channels(now: Long): List<TubeAlert> {
        val ask = TubeBridge.channel ?: return emptyList()
        val out = mutableListOf<TubeAlert>()
        for (c in TubeStore.state.value.channels.take(30)) {
            val page = try {
                ask(c.url)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
            val k = _kept.value
            val items = page.videos.take(20).map { TubeAlert(it, at = it.at) }
            if (c.key in k.channels) out += TubeAlerts.fresh(items.filter { it.at > 0 }, k.copy(started = true), now)
            keep(k.with(items.map { it.video.id }).copy(channels = (k.channels + c.key).distinct().takeLast(200)))
        }
        return out.distinctBy { it.video.id }
    }

    /**
     * The YouTube app got a notification that says [words]. The list behind the bell knows which video it is; it can be a
     * moment later than the notification. True when MugiTube has shown the same one, so YouTube's may go.
     */
    suspend fun heard(words: List<String>): Boolean {
        ensureLoaded()
        for (wait in listOf(0L, 20_000L, 60_000L)) {
            delay(wait)
            if (!TubeStore.state.value.let { wanted(it) && it.alertsNow }) return false
            val l = search()
            val it = TubeAlerts.about(l.items, words)
            if (it != null) return it.video.id in l.shown || (if (it.video.id in l.before) wants(it) else show(it))
            if (!l.read && !TubeBridge.signedIn.value) break
        }
        return false
    }

    // --- showing

    private fun wants(a: TubeAlert): Boolean = TubeStore.state.value.let { if (a.live) it.alertsLive else it.alerts }

    private suspend fun show(alert: TubeAlert): Boolean {
        if (!wants(alert) || !allowed()) return false
        // the bell doesn't say it's only for paying members; the video's own page does
        val members = alert.video.members || withTimeoutOrNull(10_000) { orNull { TubeBridge.details?.invoke(alert.video.id) }?.members } == true
        if (members && TubeStore.state.value.hideMembers) return false
        val a = alert.copy(video = alert.video.copy(members = members))
        val picture = withContext(Dispatchers.IO) { picture(a.video.id, "hq720") ?: picture(a.video.id, "mqdefault") }
        val open = TubeWatchActivity.intent(app, a.video)
            // Android tells two of these apart by this, not by the video inside
            .setAction("com.nuvio.app.tube.OPEN." + a.video.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val text = TubeAlerts.line(a)
        channel()
        val note = NotificationCompat.Builder(app, CHANNEL)
            .setSmallIcon(com.nuvio.app.R.drawable.ic_notification_small)
            .setColor(0xFFFF9A6B.toInt())
            .setSubText("MugiTube")
            .setContentTitle(a.video.title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setAutoCancel(true)
            .setShowWhen(true)
            .setWhen(if (a.at > 0) a.at else System.currentTimeMillis())
            .setContentIntent(PendingIntent.getActivity(app, a.video.id.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        if (picture != null) {
            note.setLargeIcon(picture)
            note.setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as Bitmap?).setSummaryText(text))
        }
        return try {
            NotificationManagerCompat.from(app).notify("tube:" + a.video.id, 47_301, note.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun channel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        app.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "MugiTube", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "New videos and live, from your YouTube bells" },
        )
    }

    private fun picture(id: String, size: String): Bitmap? = runCatching {
        val c = URL("https://i.ytimg.com/vi/$id/$size.jpg").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 8_000
            if (c.responseCode != 200) return@runCatching null
            val whole = c.inputStream.use { BitmapFactory.decodeStream(it) } ?: return@runCatching null
            if (whole.width <= 640) whole else Bitmap.createScaledBitmap(whole, 640, 640 * whole.height / whole.width, true)
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    // --- Android's permissions

    override fun allowed(): Boolean {
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        return app.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    override suspend fun ask(): Boolean {
        runCatching { EpisodeReleaseNotificationPlatform.requestAuthorization() }
        return allowed()
    }

    override fun firstTime(): Boolean {
        val prefs = app.getSharedPreferences("mugi_tube_bell_asked", Context.MODE_PRIVATE)
        if (prefs.getBoolean("asked", false)) return false
        prefs.edit().putBoolean("asked", true).apply()
        return true
    }

    override fun openNotificationSettings() {
        start(Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", app.packageName)) || start(appInfo())
    }

    private val hearing: ComponentName get() = ComponentName(app, TubeHearing::class.java)

    /** Off, MugiVerse isn't even in Android's list of apps that can read notifications. */
    private fun listen(on: Boolean) {
        val want = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        runCatching {
            if (app.packageManager.getComponentEnabledSetting(hearing) != want) app.packageManager.setComponentEnabledSetting(hearing, want, PackageManager.DONT_KILL_APP)
            if (on && hears() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) NotificationListenerService.requestRebind(hearing)
        }
    }

    override fun hears(): Boolean = runCatching {
        Settings.Secure.getString(app.contentResolver, "enabled_notification_listeners").orEmpty().split(':').any { ComponentName.unflattenFromString(it) == hearing }
    }.getOrDefault(false)

    override fun openHearing() {
        listen(true)
        val one = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && start(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, hearing.flattenToString()),
        )
        if (!one) start(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
    }

    override fun openAppInfo() { start(appInfo()) }

    private fun appInfo() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null))

    private fun start(intent: Intent): Boolean = runCatching { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    override fun clock(at: Long): String = DateFormat.getTimeFormat(app).format(Date(at))
}

internal class TubeNoticesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            TubeNotices.look()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("TubeNotices", "This look failed", e)
        }
        // the next one comes in 15 minutes anyway
        return Result.success()
    }
}
