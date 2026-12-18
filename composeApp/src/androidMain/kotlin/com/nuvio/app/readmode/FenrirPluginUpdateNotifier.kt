package com.nuvio.app.readmode

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * MugiVerse plugin updates (Round 16 later round): once a day (only with internet, Android picks the moment) the
 * CloudStream plugin and Aniyomi extension repositories are checked. Plugins from repositories with auto-update on
 * are updated right away (Aniyomi only with the same signer); for the rest one notification lists what can be updated.
 * The same list is never announced twice. Settings → Sources → "Check for plugin updates every day" turns it off.
 */
object FenrirPluginUpdateNotifier {
    private const val PREFS = "fenrir_plugin_update_notify"
    private const val CHANNEL = "fenrir_plugin_updates"
    private const val WORK = "fenrir_plugin_update_check"
    private const val WORK_NOW = "fenrir_plugin_update_check_now"
    private const val NOTIF_ID = 47_102

    private lateinit var app: Context

    fun install(context: Context) {
        app = context.applicationContext
        FenrirPluginUpdates.enabled.value = prefs().getBoolean("enabled", true)
        FenrirPluginUpdates.onChange = {
            prefs().edit().putBoolean("enabled", FenrirPluginUpdates.enabled.value).apply()
            runCatching { schedule(replace = true) }
        }
        FenrirPluginUpdates.checkNow = {
            runCatching {
                WorkManager.getInstance(app).enqueueUniqueWork(
                    WORK_NOW,
                    ExistingWorkPolicy.KEEP,
                    OneTimeWorkRequestBuilder<FenrirPluginUpdateWorker>()
                        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                        .build(),
                )
            }
        }
        runCatching { schedule(replace = false) }
    }

    private fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun schedule(replace: Boolean) {
        val wm = WorkManager.getInstance(app)
        if (!FenrirPluginUpdates.enabled.value) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<FenrirPluginUpdateWorker>(24, TimeUnit.HOURS, 3, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .setInitialDelay(1, TimeUnit.HOURS)
            .build()
        wm.enqueueUniquePeriodicWork(WORK, if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, request)
    }

    internal fun notify(ctx: Context, summary: FenrirPluginUpdates.Summary) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val waitingKey = (summary.waiting + summary.failed).sorted().joinToString("|")
        // nothing new to update any more: forget the last list, so a later update is announced again
        if (waitingKey.isEmpty()) p.edit().remove("last_waiting").apply()
        // the same waiting list isn't announced twice (automatic updates are always reported)
        val shown = if (summary.updated.isEmpty() && waitingKey == p.getString("last_waiting", null)) null else summary
        val (title, text) = shown?.let { FenrirPluginUpdates.notificationText(it) } ?: return
        if (waitingKey.isNotEmpty()) p.edit().putString("last_waiting", waitingKey).apply()
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Plugin updates", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "New versions of your CloudStream plugins and Aniyomi extensions"
                    },
                )
            }
        }
        val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let {
            PendingIntent.getActivity(ctx, 4, it, PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0))
        }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(com.nuvio.app.R.drawable.ic_notification_small)
            .setColor(0xFF9650E6.toInt())
            .setContentTitle(title)
            .setContentText(text.substringBefore('\n'))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text + "\nOpen Settings → Sources to update."))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .apply { if (open != null) setContentIntent(open) }
        runCatching { NotificationManagerCompat.from(ctx).notify(NOTIF_ID, n.build()) }
    }
}

/** The daily plugin update check (see [FenrirPluginUpdateNotifier]). */
class FenrirPluginUpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (!FenrirPluginUpdates.enabled.value || FenrirPlugins.all.isEmpty()) return Result.success()
        val summary = runCatching { FenrirPluginUpdates.check() }.getOrNull()
            ?: return if (runAttemptCount < 2) Result.retry() else Result.success()
        runCatching { FenrirPluginUpdateNotifier.notify(applicationContext, summary) }
        return Result.success()
    }
}
