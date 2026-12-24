package com.nuvio.app.features.shorts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ServiceCompat

/**
 * The page of a drama site. A site stops its video as soon as the page is off the screen; while you're [listening] with
 * the screen off or in another app, the page isn't told that it left.
 */
internal class ShortsWebView(context: Context) : WebView(context) {
    var listening = false
        private set

    fun keepPlaying() { listening = true }

    // --- pull down at the top of a page to refresh it, like in a browser (owner, Dec 24)

    /** How far you've pulled: 1 = let go and it refreshes. */
    var pull by mutableFloatStateOf(0f)
        private set
    var pullable: () -> Boolean = { false }
    var refresh: () -> Unit = {}
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var downX = 0f
    /** Where the page had no more to scroll and the pull began; below 0 = not pulling. */
    private var pullFrom = -1f
    private var single = false

    /** Only when the page itself didn't use the movement: a list inside it or a player that you swipe keeps working. */
    override fun onOverScrolled(scrollX: Int, scrollY: Int, clampedX: Boolean, clampedY: Boolean) {
        super.onOverScrolled(scrollX, scrollY, clampedX, clampedY)
        val down = lastY - downY
        if (clampedY && scrollY <= 0 && single && pullFrom < 0 && down > 0 && down > kotlin.math.abs(lastX - downX) && pullable()) pullFrom = lastY
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { downX = event.x; downY = event.y; lastX = event.x; lastY = event.y; single = true; stopPull() }
            android.view.MotionEvent.ACTION_POINTER_DOWN -> { single = false; stopPull() }
            android.view.MotionEvent.ACTION_MOVE -> {
                lastX = event.x
                lastY = event.y
                if (pullFrom >= 0) pull = ((event.y - pullFrom) / (130 * resources.displayMetrics.density)).coerceIn(0f, 1.25f)
            }
            android.view.MotionEvent.ACTION_UP -> {
                val go = pull >= 1f && pullable()
                stopPull()
                if (go) { performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK); refresh() }
            }
            android.view.MotionEvent.ACTION_CANCEL -> stopPull()
        }
        return super.onTouchEvent(event)
    }

    private fun stopPull() { pullFrom = -1f; pull = 0f }

    /** [gone]: you're still away, so the page has to know now; otherwise it's simply back on the screen. */
    fun ordinary(gone: Boolean) {
        if (!listening) return
        listening = false
        if (gone) super.onWindowVisibilityChanged(View.GONE)
    }

    override fun onWindowVisibilityChanged(visibility: Int) = super.onWindowVisibilityChanged(if (listening) View.VISIBLE else visibility)
}

/** What the notification needs from the page that plays. */
internal interface ShortsListener {
    val title: String
    val site: String
    val playing: Boolean
    val maySkip: Boolean
    /** The screen a tap on the notification goes back to (Tube has its own). */
    val opens: Class<out android.app.Activity> get() = ShortsWatchActivity::class.java
    fun toggle()
    fun skip(seconds: Int)
    /** Closed from the notification, or paused for a long time. */
    fun stopListening()
}

/**
 * Background listening (owner, Dec 23): a drama goes on as sound when you leave MugiVerse or turn the screen off, with a
 * player in the notifications and on the lock screen. It only runs while you're away; coming back ends it.
 */
class ShortsListenService : Service() {
    private var session: MediaSession? = null
    private val main = Handler(Looper.getMainLooper())
    private val pausedTooLong = Runnable { close() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = this
        session = MediaSession(this, "MugiVerse listening").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { page?.let { if (!it.playing) it.toggle() } }
                override fun onPause() { page?.let { if (it.playing) it.toggle() } }
                override fun onFastForward() { page?.skip(ShortsSpeed.SKIP) }
                override fun onRewind() { page?.skip(-ShortsSpeed.SKIP) }
                override fun onStop() = close()
            }, main)
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val p = page
        if (p == null) { stopSelf(); return START_NOT_STICKY }
        when (intent?.action) {
            TOGGLE -> p.toggle()
            BACK -> p.skip(-ShortsSpeed.SKIP)
            FORWARD -> p.skip(ShortsSpeed.SKIP)
            CLOSE -> { close(); return START_NOT_STICKY }
        }
        // Android can refuse (for example when it already counts us as away): then the drama pauses, as it always did
        val shown = runCatching { ServiceCompat.startForeground(this, ID, card(p), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) }.isSuccess
        if (shown) watch(p) else close()
        return START_NOT_STICKY
    }

    private fun refresh() {
        val p = page ?: return
        runCatching { getSystemService(NotificationManager::class.java).notify(ID, card(p)) }
        watch(p)
    }

    private fun watch(p: ShortsListener) {
        main.removeCallbacks(pausedTooLong)
        if (!p.playing) main.postDelayed(pausedTooLong, PAUSED_FOR)
    }

    private fun close() {
        page?.stopListening()
        stopSelf()
    }

    private fun act(action: String): PendingIntent = PendingIntent.getService(
        this, action.hashCode(), Intent(this, ShortsListenService::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun button(icon: Int, label: String, action: String) = Notification.Action.Builder(Icon.createWithResource(this, icon), label, act(action)).build()

    private fun card(p: ShortsListener): Notification {
        val s = session
        s?.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, p.title).putString(MediaMetadata.METADATA_KEY_ARTIST, p.site).build())
        var can = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
        if (p.maySkip) can = can or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND
        s?.setPlaybackState(
            PlaybackState.Builder().setActions(can)
                .setState(if (p.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (p.playing) 1f else 0f, SystemClock.elapsedRealtime())
                .build(),
        )
        val b = if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Background listening", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
            Notification.Builder(this, CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, p.opens).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        b.setSmallIcon(com.nuvio.app.R.drawable.ic_notification_small).setContentTitle(p.title).setContentText(p.site)
            .setContentIntent(open).setDeleteIntent(act(CLOSE)).setOngoing(p.playing).setShowWhen(false).setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_TRANSPORT).setVisibility(Notification.VISIBILITY_PUBLIC)
        if (p.maySkip) b.addAction(button(android.R.drawable.ic_media_rew, "Back 10 seconds", BACK))
        b.addAction(if (p.playing) button(android.R.drawable.ic_media_pause, "Pause", TOGGLE) else button(android.R.drawable.ic_media_play, "Play", TOGGLE))
        if (p.maySkip) b.addAction(button(android.R.drawable.ic_media_ff, "Forward 10 seconds", FORWARD))
        b.addAction(button(android.R.drawable.ic_menu_close_clear_cancel, "Stop", CLOSE))
        val style = Notification.MediaStyle()
        s?.let { style.setMediaSession(it.sessionToken) }
        if (p.maySkip) style.setShowActionsInCompactView(0, 1, 2) else style.setShowActionsInCompactView(0, 1)
        return b.setStyle(style).build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) = close()

    override fun onDestroy() {
        if (running === this) running = null
        main.removeCallbacksAndMessages(null)
        session?.run { isActive = false; release() }
        session = null
        super.onDestroy()
    }

    internal companion object {
        private const val ID = 47_321
        private const val CHANNEL = "mugi_shorts_listening"
        private const val TOGGLE = "com.fenrirread.shorts.TOGGLE"
        private const val BACK = "com.fenrirread.shorts.BACK"
        private const val FORWARD = "com.fenrirread.shorts.FORWARD"
        private const val CLOSE = "com.fenrirread.shorts.CLOSE"
        /** Paused this long while you're away: the page and the notification rest. */
        private const val PAUSED_FOR = 10 * 60_000L

        private var page: ShortsListener? = null
        private var running: ShortsListenService? = null

        /** Call while the page is still on the screen. False: it can't, so the page should pause. */
        fun start(context: Context, listener: ShortsListener): Boolean {
            page = listener
            // not startForegroundService: coming back at once would end it before it could show its notification, and Android punishes that
            val ok = runCatching { context.startService(Intent(context, ShortsListenService::class.java)) }.getOrNull() != null
            if (!ok) page = null
            return ok
        }

        fun changed() { running?.refresh() }

        fun stop(context: Context, listener: ShortsListener) {
            if (page !== listener) return
            page = null
            runCatching { context.stopService(Intent(context, ShortsListenService::class.java)) }
        }
    }
}
