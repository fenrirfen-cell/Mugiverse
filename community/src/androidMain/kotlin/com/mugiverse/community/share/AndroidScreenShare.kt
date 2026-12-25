package com.mugiverse.community.share

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.state.CommunityController
import com.mugiverse.community.ui.PARTY_EMOJI
import com.mugiverse.community.ui.watchingText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.webrtc.PeerConnection

/**
 * Screen sharing on Android: asks for permission, then shares from [ScreenShareService], so it keeps going when the
 * person leaves the app. It ends with Stop (in the chat or the notification) or when the app is closed for good.
 */
class AndroidScreenShare(
    private val context: Context,
    internal val controller: CommunityController,
    private val activity: () -> Activity?,
    private val smallIcon: Int,
) : ScreenShareDevice {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _mine = MutableStateFlow<MyShare?>(null)
    override val mine: StateFlow<MyShare?> = _mine.asStateFlow()
    override val canShareSound: Boolean get() = Build.VERSION.SDK_INT >= 29

    private class Running(val share: MyShare, val title: String, val choice: ShareChoice, val permission: Intent) {
        var source: ScreenSource? = null
        var link: ShareLink? = null
        var ice: List<IceServer> = emptyList()
        /** By connection: who it is, and their phone-to-phone connection. */
        val peers = mutableMapOf<String, Pair<String, Peer>>()
        var refresher: Job? = null
        var guard: Job? = null
        /** Friends were told MugiVerse isn't in front. */
        var told = false
        var service: ScreenShareService? = null
    }

    private var running: Running? = null
    /** While Android's questions are open. They can vanish without an answer, so it only counts for a minute. */
    private var askedAt: Long? = null
    private var asking: Boolean
        get() = askedAt.let { it != null && android.os.SystemClock.elapsedRealtime() - it < 60_000 }
        set(on) { askedAt = if (on) android.os.SystemClock.elapsedRealtime() else null }

    init {
        current = this
    }

    override fun start(roomId: String, title: String, choice: ShareChoice) {
        if (running != null || asking) return
        val a = activity() as? ComponentActivity ?: return
        asking = true
        val needed = buildList {
            if (choice.sound && canShareSound) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { !has(it) }
        val next = {
            val sound = choice.sound && canShareSound && has(Manifest.permission.RECORD_AUDIO)
            if (choice.sound && canShareSound && !sound) controller.notice("Sharing without sound. Allow the microphone to share what the phone plays.")
            askForScreen(a, roomId, title, choice.copy(sound = sound))
        }
        if (needed.isEmpty()) next() else ask(a, ActivityResultContracts.RequestMultiplePermissions(), needed.toTypedArray()) { next() }
    }

    private fun askForScreen(a: ComponentActivity, roomId: String, title: String, choice: ShareChoice) {
        val manager = context.getSystemService(MediaProjectionManager::class.java)
        ask(a, ActivityResultContracts.StartActivityForResult(), manager.createScreenCaptureIntent()) { result ->
            asking = false
            val permission = result.data
            if (result.resultCode == Activity.RESULT_OK && permission != null) begin(roomId, title, choice, permission)
        }
    }

    private fun begin(roomId: String, title: String, choice: ShareChoice, permission: Intent) {
        asking = true
        scope.launch {
            try {
                val started = controller.call { it.startShare(roomId, choice.sound) }
                val share = MyShare(roomId, started.id, System.currentTimeMillis(), choice.sound)
                running = Running(share, title, choice, permission)
                context.startForegroundService(Intent(context, ScreenShareService::class.java))
            } catch (e: CommunityException) {
                controller.notice(e.message)
            } catch (e: Exception) {
                // Android wouldn't start it (the app was left in the meantime)
                stop("Couldn't share your screen. Please try again.")
            } finally {
                asking = false
            }
        }
    }

    /** The service is up (Android requires it before the screen can be read). */
    internal fun onServiceReady(service: ScreenShareService) {
        val r = running ?: return service.stopSelf()
        if (r.source != null) return
        r.service = service
        try {
            val source = ScreenSource(context, r.permission, ShareQuality.of(r.choice), r.share.sound) { stop("Screen sharing stopped.") }
            r.source = source
            source.start()
        } catch (e: Throwable) {
            return stop("Couldn't share your screen. Please try again.")
        }
        _mine.value = r.share
        r.link = controller.shareLink(r.share.roomId, r.share.shareId, host = true, onMessage = { onMessage(r, it) }) { stop("Screen sharing ended.") }.also { it.start() }
        watchScreens(r)
        r.refresher = scope.launch {
            while (true) {
                delay(2_000)
                if (r.peers.isNotEmpty()) r.source?.refreshIfStill()
            }
        }
    }

    private fun onMessage(r: Running, m: ShareMessage) {
        if (running !== r) return
        when (m.t) {
            "welcome" -> {
                r.ice = m.ice
                val here = m.viewers.map { it.conn }.toSet()
                (r.peers.keys - here).toList().forEach { drop(r, it) }
                m.viewers.forEach { if (it.conn !in r.peers) connect(r, it.conn, it.id) }
            }
            "viewer" -> m.conn?.let { conn -> if (m.on) connect(r, conn, m.id ?: "") else drop(r, conn) }
            "rtc" -> {
                val (id, peer) = r.peers[m.from] ?: return
                val data = m.data ?: return
                if (data.text("kind") != "react") return peer.receive(data)
                val emoji = data.text("emoji")?.takeIf { it in PARTY_EMOJI } ?: return
                _mine.value = _mine.value?.copy(reaction = id to emoji)
                r.peers.keys.filter { it != m.from }.forEach { to -> r.link?.send(to, buildJsonObject { put("kind", "react"); put("emoji", emoji) }) }
            }
        }
        update(r)
    }

    private fun connect(r: Running, conn: String, id: String) {
        val source = r.source ?: return
        drop(r, conn)
        val peer = runCatching {
            source.connect(r.ice, scope, send = { r.link?.send(conn, it) }) { state ->
                when (state) {
                    PeerConnection.PeerConnectionState.CONNECTED -> {
                        // what the others were told; before, someone who connected at the wrong moment kept reading "left" over a live picture
                        r.link?.send(conn, awayMessage(r.told))
                        source.refreshIfStill()
                    }
                    // their phone asks again when it can
                    PeerConnection.PeerConnectionState.FAILED -> { drop(r, conn); update(r) }
                    else -> {}
                }
            }
        }.getOrNull() ?: return
        r.peers[conn] = id to peer
    }

    private fun drop(r: Running, conn: String) {
        r.peers.remove(conn)?.second?.let { r.source?.forget(it); it.close() }
    }

    private fun update(r: Running) {
        val watching = r.peers.values.map { it.first }.distinct()
        r.source?.use(ShareQuality.of(r.choice, r.peers.size))
        val before = _mine.value ?: return
        if (before.watching == watching) return
        _mine.value = before.copy(watching = watching)
        r.service?.refresh()
    }

    private var watcher: Application.ActivityLifecycleCallbacks? = null

    private fun awayMessage(on: Boolean) = buildJsonObject { put("kind", "away"); put("on", on.toString()) }

    /** Something of MugiVerse itself has the touch focus: not the recent apps, the notification shade or another app. */
    private fun ours(front: Set<Activity>): Boolean =
        if (Build.VERSION.SDK_INT >= 29) runCatching { android.view.inspector.WindowInspector.getGlobalWindowViews().any { it.hasWindowFocus() } }.getOrDefault(false)
        else front.any { it.hasWindowFocus() }

    /**
     * Friends only ever see MugiVerse, also when the whole screen is shared. The picture stops as soon as MugiVerse loses
     * the focus: the recent apps, the shade and the home screen take that while MugiVerse still counts as open (owner's
     * photo, Dec 25: his recent apps stood still on the other tablet). It comes back once MugiVerse is really there again,
     * after Android's own animation. A moment later friends read why.
     */
    private fun watchScreens(r: Running) {
        val front = mutableSetOf<Activity>()
        activity()?.let { front += it }
        fun here() = front.isNotEmpty() && front.none { it.isInMultiWindowMode && !it.isInPictureInPictureMode } && ours(front)
        val events = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) { front += activity }
            override fun onActivityPaused(activity: Activity) { front -= activity; if (front.isEmpty()) r.source?.hidden = true }
            override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) { front -= activity }
        }
        watcher = events
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(events)
        r.source?.hidden = true
        r.guard = scope.launch {
            var hereSince = 0L
            var awaySince = 0L
            var elsewhere = 0L
            while (running === r) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (here()) {
                    awaySince = 0L
                    if (hereSince == 0L) hereSince = now
                    if (r.source?.hidden == true && now - hereSince >= SETTLE_MS) {
                        r.source?.hidden = false
                        r.source?.again()
                    }
                    // "one app" was chosen, and it isn't this one
                    if (r.source?.shown == false && now - hereSince > 3_000) {
                        if (elsewhere == 0L) elsewhere = now
                        if (now - elsewhere > 2_000) { stop("That was another app. Share again and choose MugiVerse."); return@launch }
                    } else elsewhere = 0L
                } else {
                    hereSince = 0L
                    if (awaySince == 0L) awaySince = now
                    r.source?.hidden = true
                }
                // going from one MugiVerse screen to the next takes a moment too
                val away = if (awaySince > 0L) r.told || now - awaySince >= 700 else r.source?.hidden == true && r.told
                if (r.told != away) {
                    r.told = away
                    r.peers.keys.forEach { r.link?.send(it, awayMessage(away)) }
                }
                delay(60)
            }
        }
    }

    override fun stop() = stop(null)

    internal fun stop(notice: String?) {
        val r = running ?: return
        running = null
        _mine.value = null
        r.refresher?.cancel()
        r.guard?.cancel()
        watcher?.let { (context.applicationContext as Application).unregisterActivityLifecycleCallbacks(it) }
        watcher = null
        r.source?.hidden = true
        // say it first, then close: before, friends were left with the last picture
        val link = r.link
        r.peers.keys.forEach { link?.send(it, buildJsonObject { put("kind", "bye") }) }
        val peers = r.peers.values.map { it.second }
        r.peers.clear()
        scope.launch {
            delay(if (peers.isEmpty()) 0 else 400)
            link?.stop()
            peers.forEach { it.close() }
            r.source?.close()
            // a new share may have started in the meantime, in the same service
            if (running == null) r.service?.finish()
        }
        if (notice != null) controller.notice(notice)
        scope.launch {
            repeat(3) {
                if (runCatching { controller.call { it.stopShare(r.share.roomId, r.share.shareId) } }.isSuccess) return@launch
                delay(3_000)
            }
        }
    }

    override fun watch(roomId: String, shareId: String, name: String) {
        val from: Context = activity() ?: return
        from.startActivity(
            Intent(from, ScreenWatchActivity::class.java)
                .putExtra(ScreenWatchActivity.ROOM, roomId).putExtra(ScreenWatchActivity.SHARE, shareId).putExtra(ScreenWatchActivity.NAME, name),
        )
    }

    internal val sharingSound: Boolean get() = running?.share?.sound == true

    internal fun notification(service: Service): Notification {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Screen sharing", NotificationManager.IMPORTANCE_LOW).apply { description = "While you share your screen with friends" })
        val stop = PendingIntent.getService(service, 1, Intent(service, ScreenShareService::class.java).setAction(ScreenShareService.STOP), PendingIntent.FLAG_IMMUTABLE)
        val r = running
        val names = r?.let { controller.chats.chat(it.share.roomId)?.info?.members }.orEmpty().associate { it.id to it.handle }
        return Notification.Builder(service, CHANNEL)
            .setSmallIcon(smallIcon)
            .setContentTitle("Sharing your screen" + (r?.let { " with ${it.title}" } ?: ""))
            .setContentText(watchingText(_mine.value?.watching.orEmpty().map { names[it] ?: "A friend" }))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setUsesChronometer(true)
            .setWhen(r?.share?.startedAtMs ?: System.currentTimeMillis())
            .setCategory(Notification.CATEGORY_SERVICE)
            .apply {
                if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { setContentIntent(PendingIntent.getActivity(service, 2, it, PendingIntent.FLAG_IMMUTABLE)) }
            }
            .addAction(Notification.Action.Builder(Icon.createWithResource(service, smallIcon), "Stop", stop).build())
            .build()
    }

    private fun has(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun <I, O> ask(a: ComponentActivity, contract: ActivityResultContract<I, O>, input: I, then: (O) -> Unit) {
        val launcher = arrayOfNulls<androidx.activity.result.ActivityResultLauncher<I>>(1)
        launcher[0] = a.activityResultRegistry.register("mugi-share-${System.nanoTime()}", contract) { result ->
            launcher[0]?.unregister()
            then(result)
        }
        runCatching { launcher[0]?.launch(input) }.onFailure {
            asking = false
            controller.notice("This phone can't share its screen.")
        }
    }

    companion object {
        private const val CHANNEL = "mugi_screen_share"
        /** Android's animation back into the app shows other apps too. */
        private const val SETTLE_MS = 700L
        internal const val NOTIFICATION = 41_207

        /** Set while the app runs; the service and the watching screen find it here. */
        internal var current: AndroidScreenShare? = null
            private set
    }
}

/** Keeps a share going while other apps are open, with its Stop button in the notification. */
class ScreenShareService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val device = AndroidScreenShare.current
        if (intent?.action == STOP) {
            device?.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        if (device == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                if (Build.VERSION.SDK_INT >= 30 && device.sharingSound) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                startForeground(AndroidScreenShare.NOTIFICATION, device.notification(this), type)
            } else {
                startForeground(AndroidScreenShare.NOTIFICATION, device.notification(this))
            }
        } catch (e: Exception) {
            device.stop("Couldn't share your screen. Please try again.")
            stopSelf()
            return START_NOT_STICKY
        }
        device.onServiceReady(this)
        return START_NOT_STICKY
    }

    internal fun refresh() {
        val device = AndroidScreenShare.current ?: return
        getSystemService(NotificationManager::class.java).notify(AndroidScreenShare.NOTIFICATION, device.notification(this))
    }

    internal fun finish() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** The app was swiped away: that ends the share. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        AndroidScreenShare.current?.stop()
        stopSelf()
    }

    companion object {
        internal const val STOP = "com.mugiverse.community.share.STOP"
    }
}
