package com.nuvio.app.mugi.timer

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.format.DateFormat
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.lang.ref.WeakReference
import java.util.Calendar
import java.util.Date

/**
 * The timer outside the app: an exact alarm for its end, a quiet notification while it counts, and a ringing one when it
 * ends. While you're reading or watching in MugiVerse it only buzzes once and the page shows a small line instead.
 */
object MugiTimerAndroid {
    private const val COUNTING = "mugi_timer"
    private const val OVER = "mugi_timer_over"
    private const val COUNTING_ID = 47_311
    private const val OVER_ID = 47_312
    internal const val END = "com.fenrirread.timer.END"
    internal const val PAUSE = "com.fenrirread.timer.PAUSE"
    internal const val RESUME = "com.fenrirread.timer.RESUME"
    internal const val MORE = "com.fenrirread.timer.MORE"
    internal const val STOP = "com.fenrirread.timer.STOP"

    private lateinit var app: Application
    private var started = 0
    private var asked = false
    private var front = WeakReference<Activity>(null)

    fun install(application: Application) {
        app = application
        val store = app.getSharedPreferences("mugi_timer", Context.MODE_PRIVATE)
        MugiTimerBridge.load = { store.getString(it, null) }
        MugiTimerBridge.save = { k, v -> store.edit().putString(k, v).apply() }
        MugiTimerBridge.clock = { DateFormat.getTimeFormat(app).format(Date(it)) }
        MugiTimerBridge.hour = { Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) + it.get(Calendar.MINUTE) / 60f } }
        MugiTimerBridge.changed = { s -> runCatching { apply(s) } }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) { started++ }
            override fun onActivityStopped(a: Activity) { started = (started - 1).coerceAtLeast(0) }
            override fun onActivityResumed(a: Activity) { front = WeakReference(a) }
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
        MugiTimer.restore()
    }

    private fun act(action: String): PendingIntent = PendingIntent.getBroadcast(
        app, action.hashCode(), Intent(app, MugiTimerReceiver::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openApp(): PendingIntent? = app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
        PendingIntent.getActivity(app, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun apply(s: TimerState) {
        val alarms = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val end = act(END)
        if (s.kind == TimerKind.TIMER && s.running) {
            val exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
            if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s.endsAt, end) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, s.endsAt, end)
        } else {
            alarms.cancel(end)
        }
        if (!s.done) NotificationManagerCompat.from(app).cancel(OVER_ID)
        if (s.on) { askOnce(); show(COUNTING_ID, counting(s)) } else NotificationManagerCompat.from(app).cancel(COUNTING_ID)
    }

    /** Android asks for notifications once; without them the timer still works inside the app. */
    private fun askOnce() {
        if (asked || Build.VERSION.SDK_INT < 33 || allowed()) return
        val a = front.get()?.takeIf { !it.isFinishing } ?: return
        asked = true
        runCatching { ActivityCompat.requestPermissions(a, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 47_313) }
    }

    private fun allowed() = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @android.annotation.SuppressLint("MissingPermission")
    private fun show(id: Int, n: Notification) { if (allowed()) runCatching { NotificationManagerCompat.from(app).notify(id, n) } }

    private fun channels() {
        val m = app.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel(COUNTING, "Timer running", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        m.createNotificationChannel(NotificationChannel(OVER, "Time is up", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 400, 500)
        })
    }

    private fun counting(s: TimerState): Notification {
        channels()
        val now = System.currentTimeMillis()
        val watch = s.kind == TimerKind.WATCH
        val b = NotificationCompat.Builder(app, COUNTING).setSmallIcon(com.nuvio.app.R.drawable.ic_notification_small)
            .setContentTitle(if (watch) "Stopwatch" else "Timer").setOngoing(true).setSilent(true).setOnlyAlertOnce(true)
            .setCategory(if (watch) NotificationCompat.CATEGORY_STOPWATCH else NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setContentIntent(openApp())
        if (s.paused) {
            b.setShowWhen(false).setContentText((if (watch) TimerText.count(s.counted) else TimerText.left(s.left) + " left") + " · paused").addAction(0, "Carry on", act(RESUME))
        } else {
            b.setUsesChronometer(true).setShowWhen(true)
            if (watch) b.setWhen(now - s.countedAt(now)) else b.setWhen(s.endsAt).setChronometerCountDown(true).setContentText("Rings at ${MugiTimerBridge.clock?.invoke(s.endsAt).orEmpty()}")
            b.addAction(0, "Pause", act(PAUSE))
        }
        if (!watch) b.addAction(0, "+ 1 minute", act(MORE))
        return b.addAction(0, if (watch) "Stop" else "Cancel", act(STOP)).build()
    }

    internal fun ended() {
        val total = MugiTimer.state.value.total
        val before = MugiTimer.ended.value
        MugiTimer.finish()
        // already noticed by the page itself: it only needs its buzz
        val over = MugiTimer.state.value.done || MugiTimer.ended.value != before
        if (!over) return
        if (started > 0 && MugiTimer.hosts > 0) { buzz(); return }
        channels()
        val n = NotificationCompat.Builder(app, OVER).setSmallIcon(com.nuvio.app.R.drawable.ic_notification_small)
            .setContentTitle("Time is up").setContentText("${TimerText.words(total)} timer").setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setAutoCancel(true)
            .setContentIntent(openApp()).setDeleteIntent(act(STOP)).setTimeoutAfter(60_000)
            .addAction(0, "Stop", act(STOP)).addAction(0, "+ 1 minute", act(MORE)).build()
        // keeps ringing until you stop it, a minute at most
        n.flags = n.flags or Notification.FLAG_INSISTENT
        show(OVER_ID, n)
    }

    private fun buzz() = runCatching {
        val v = app.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        v.vibrate(VibrationEffect.createOneShot(350, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}

class MugiTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            MugiTimerAndroid.END -> MugiTimerAndroid.ended()
            MugiTimerAndroid.PAUSE -> MugiTimer.pause()
            MugiTimerAndroid.RESUME -> MugiTimer.resume()
            MugiTimerAndroid.MORE -> MugiTimer.add(60_000)
            MugiTimerAndroid.STOP -> MugiTimer.stop()
        }
    }
}
