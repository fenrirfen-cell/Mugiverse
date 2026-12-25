package com.mugiverse.community.share

import android.Manifest
import android.app.Activity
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
 * Screen sharing on Android: the show in the app's own player, sent from [ScreenShareService], so it keeps going when the
 * person leaves the app. It ends with Stop (in the chat, on Watch or in the notification) or when the app is closed for
 * good. Android's own "share one app / entire screen" is never asked: the screen isn't read (owner, Dec 25).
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

    private class Running(val share: MyShare, val choice: ShareChoice) {
        var source: ScreenSource? = null
        var link: ShareLink? = null
        var ice: List<IceServer> = emptyList()
        /** By connection: who it is, and their phone-to-phone connection. */
        val peers = mutableMapOf<String, Pair<String, Peer>>()
        var refresher: Job? = null
        /** Friends were told you're picking something. */
        var told = true
        var words = ""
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

    override fun start(roomId: String, title: String, choice: ShareChoice, show: ShareShow?, started: () -> Unit) {
        if (running != null || asking) return
        val a = activity() as? ComponentActivity ?: return
        asking = true
        val needed = buildList {
            if (choice.sound) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { !has(it) }
        val next = {
            val sound = choice.sound && has(Manifest.permission.RECORD_AUDIO)
            if (choice.sound && !sound) controller.notice("Sharing without sound. Allow the microphone to share the show's sound. Your voice is never sent.")
            begin(roomId, title, choice.copy(sound = sound), show, started)
        }
        if (needed.isEmpty()) next() else ask(a, ActivityResultContracts.RequestMultiplePermissions(), needed.toTypedArray()) { next() }
    }

    private fun begin(roomId: String, title: String, choice: ShareChoice, show: ShareShow?, then: () -> Unit) {
        asking = true
        scope.launch {
            try {
                val started = controller.call { it.startShare(roomId, choice.sound, show) }
                running = Running(MyShare(roomId, title, started.id, System.currentTimeMillis(), choice.sound), choice)
                // before the player opens: it must be one that can be shared
                ShowStage.wanted.value = true
                context.startForegroundService(Intent(context, ScreenShareService::class.java))
                then()
            } catch (e: CommunityException) {
                controller.notice(e.message)
            } catch (e: Exception) {
                // Android wouldn't start it (the app was left in the meantime)
                stop("Couldn't start sharing. Please try again.")
            } finally {
                asking = false
            }
        }
    }

    /** The service is up: sharing keeps going when the app isn't in front. */
    internal fun onServiceReady(service: ScreenShareService) {
        val r = running ?: return service.stopSelf()
        if (r.source != null) return
        r.service = service
        try {
            r.source = ScreenSource(context, ShareQuality.of(r.choice), r.share.sound, scope)
        } catch (e: Throwable) {
            return stop("Couldn't start sharing. Please try again.")
        }
        _mine.value = r.share
        r.link = controller.shareLink(r.share.roomId, r.share.shareId, host = true, onMessage = { onMessage(r, it) }) { stop("Screen sharing ended.") }.also { it.start() }
        r.source?.start(
            onShow = { on ->
                if (running === r) {
                    _mine.value = _mine.value?.copy(showing = on)
                    r.told = !on
                    r.peers.keys.forEach { r.link?.send(it, awayMessage(!on)) }
                    if (on) r.source?.again()
                    r.service?.refresh()
                }
            },
            onWords = { words ->
                r.words = words
                r.peers.values.forEach { it.second.note(wordsNote(words)) }
            },
        )
        r.refresher = scope.launch {
            while (true) {
                delay(1_000)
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
                reacted(id, emoji)
                r.peers.keys.filter { it != m.from }.forEach { to -> r.link?.send(to, buildJsonObject { put("kind", "react"); put("emoji", emoji); put("who", id) }) }
            }
        }
        update(r)
    }

    private var reactionId = 0L

    private fun reacted(from: String?, emoji: String) {
        val one = ShareReaction(++reactionId, from, emoji)
        _mine.value = _mine.value?.let { it.copy(reactions = (it.reactions + one).takeLast(8)) }
        scope.launch {
            delay(3_500)
            _mine.value = _mine.value?.let { m -> m.copy(reactions = m.reactions.filter { it.id != one.id }) }
        }
    }

    override fun react(emoji: String) {
        val r = running ?: return
        if (emoji !in PARTY_EMOJI) return
        reacted(null, emoji)
        val me = (controller.state.value as? com.mugiverse.community.state.CommunityState.Ready)?.me?.id
        r.peers.keys.forEach { r.link?.send(it, buildJsonObject { put("kind", "react"); put("emoji", emoji); if (me != null) put("who", me) }) }
    }

    private fun connect(r: Running, conn: String, id: String) {
        val source = r.source ?: return
        drop(r, conn)
        val peer = runCatching {
            source.connect(r.ice, scope, send = { r.link?.send(conn, it) }, onNote = { note ->
                val to = r.peers[conn]?.second
                when (note.text("k")) {
                    "open" -> to?.note(wordsNote(r.words))
                    // how late the picture is, is worked out over there: it needs to know this phone's clock
                    "ping" -> to?.note(buildJsonObject { put("k", "pong"); put("t", note.text("t")); put("clock", System.currentTimeMillis().toString()) })
                }
            }) { state ->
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

    private fun awayMessage(on: Boolean) = buildJsonObject { put("kind", "away"); put("on", on.toString()) }
    private fun wordsNote(words: String) = buildJsonObject { put("k", "sub"); put("text", words) }

    override fun stop() = stop(null)

    internal fun stop(notice: String?) {
        val r = running ?: return
        running = null
        _mine.value = null
        r.refresher?.cancel()
        ShowStage.wanted.value = false
        // your own show plays on here without a hitch
        r.source?.quiet()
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
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Screen sharing", NotificationManager.IMPORTANCE_LOW).apply { description = "While you share a show with friends" })
        val stop = PendingIntent.getService(service, 1, Intent(service, ScreenShareService::class.java).setAction(ScreenShareService.STOP), PendingIntent.FLAG_IMMUTABLE)
        val r = running
        val names = r?.let { controller.chats.chat(it.share.roomId)?.info?.members }.orEmpty().associate { it.id to it.handle }
        val showing = _mine.value?.showing == true
        return Notification.Builder(service, CHANNEL)
            .setSmallIcon(smallIcon)
            .setContentTitle("Sharing with ${r?.share?.with ?: "a friend"}")
            .setContentText(if (showing) watchingText(_mine.value?.watching.orEmpty().map { names[it] ?: "A friend" }) else "Play something to start")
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
            controller.notice("Couldn't start sharing. Please try again.")
        }
    }

    companion object {
        private const val CHANNEL = "mugi_screen_share"
        internal const val NOTIFICATION = 41_207

        /** Set while the app runs; the service and the watching screen find it here. */
        internal var current: AndroidScreenShare? = null
            private set
    }
}

/** Keeps a share going while the app isn't in front, with its Stop button in the notification. */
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
                var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                if (Build.VERSION.SDK_INT >= 30 && device.sharingSound) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                startForeground(AndroidScreenShare.NOTIFICATION, device.notification(this), type)
            } else {
                startForeground(AndroidScreenShare.NOTIFICATION, device.notification(this))
            }
        } catch (e: Exception) {
            device.stop("Couldn't start sharing. Please try again.")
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
