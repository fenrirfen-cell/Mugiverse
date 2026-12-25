package com.mugiverse.community.share

import android.app.ActivityManager
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.util.Rational
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import com.mugiverse.community.state.CommunityController
import com.mugiverse.community.ui.PARTY_EMOJI
import com.mugiverse.community.ui.PartyTalkRoom
import com.mugiverse.community.ui.ShareWatchOverlay
import com.mugiverse.community.ui.WatchState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.webrtc.AudioTrack
import org.webrtc.EglBase
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule

/** Watching a friend's show, with the chat over it. Leaving the app keeps it in a small window. */
class ScreenWatchActivity : ComponentActivity() {
    private var session by mutableStateOf<WatchSession?>(null)
    private var small by mutableStateOf(false)
    private var chat by mutableStateOf(PartyTalkRoom.None to 0f)
    private var typing = false
    private var shape = 16 to 9
    private var focus: AudioFocusRequest? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        volumeControlStream = AudioManager.STREAM_MUSIC
        if (!open(intent)) return
        val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(media).build().also { getSystemService(AudioManager::class.java).requestAudioFocus(it) }
        setContent {
            val s = session ?: return@setContent
            val ui by s.ui.collectAsState()
            // back to the chat by itself, after a moment to read why
            androidx.compose.runtime.LaunchedEffect(ui.state) {
                if (ui.state == WatchState.Ended) {
                    delay(2_500)
                    leave()
                }
            }
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                // the show makes room for the chat, it's never covered
                val beside = if (!small && chat.first == PartyTalkRoom.ChatBeside) chat.second else 0f
                val below = if (!small && chat.first == PartyTalkRoom.ChatBelow) chat.second else 0f
                key(s) { AndroidView(factory = { s.view(it) }, modifier = Modifier.fillMaxSize().padding(end = beside.dp, bottom = below.dp)) }
                // whatever came last must not stand there while nothing is shown
                if (ui.state != WatchState.Live) Box(Modifier.fillMaxSize().background(Color(0xFF0B1324)))
                if (!small) ShareWatchOverlay(
                    controller = s.controller, roomId = s.roomId, shareId = s.shareId, name = s.name, state = ui.state, words = ui.words, hasSound = ui.hasSound, soundOn = ui.soundOn, reactions = ui.reactions, numbers = ui.numbers,
                    onReact = s::react, onSound = s::toggleSound, onRetry = s::retry, onLeave = ::leave,
                    onTalk = { room, size ->
                        chat = room to size
                        // you talk into the mic: the show is quiet for a moment
                        s.listening(room == PartyTalkRoom.Listening)
                        val open = room == PartyTalkRoom.ChatBeside || room == PartyTalkRoom.ChatBelow || room == PartyTalkRoom.Keys || room == PartyTalkRoom.Keyboard
                        // typing: the phone may be held upright too
                        if (open != typing) { typing = open; turn() }
                    },
                )
            }
        }
    }

    /** Starts watching what [intent] asks for; the same share just comes back to full size. */
    private fun open(intent: Intent?): Boolean {
        val controller = AndroidScreenShare.current?.controller
        val room = intent?.getStringExtra(ROOM)
        val share = intent?.getStringExtra(SHARE)
        if (controller == null || room == null || share == null) {
            finish()
            return false
        }
        session?.let { old ->
            if (old.shareId == share && !old.over) return true
            old.close()
        }
        session = WatchSession(this, controller, room, share, intent.getStringExtra(NAME) ?: "Your friend", onSize = ::onSize) { live -> applyPip(live) }.also { it.start() }
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        open(intent)
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }

    /** Turns with the friend's phone: a wide picture is watched sideways, a tall one upright. */
    private fun onSize(width: Int, height: Int) {
        shape = width to height
        turn()
        applyPip(session?.ui?.value?.state == WatchState.Live)
    }

    private fun turn() {
        requestedOrientation = if (typing) ActivityInfo.SCREEN_ORIENTATION_FULL_USER else if (shape.first > shape.second) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    }

    // ---------------------------------------------------------------- small window

    private val canPip get() = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun pip(live: Boolean): PictureInPictureParams {
        // Android allows shapes between 1:2.39 and 2.39:1
        val ratio = (shape.first.toFloat() / shape.second.coerceAtLeast(1)).coerceIn(0.42f, 2.38f)
        return PictureInPictureParams.Builder().setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
            .apply { if (Build.VERSION.SDK_INT >= 31) setAutoEnterEnabled(live) }.build()
    }

    private fun applyPip(live: Boolean) {
        if (canPip && !isDestroyed) runCatching { setPictureInPictureParams(pip(live)) }
    }

    private fun shrink(): Boolean = canPip && runCatching { enterPictureInPictureMode(pip(true)) }.getOrDefault(false)

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 31 && session?.ui?.value?.state == WatchState.Live) shrink()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        small = isInPictureInPictureMode
        // the small window was closed, not made big again
        if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) finish()
    }

    /** The chat this was opened from; after a trip through the small window it can be behind another app. */
    private fun showApp() {
        val mine = ScreenWatchActivity::class.java.name
        runCatching {
            getSystemService(ActivityManager::class.java).appTasks.firstOrNull { it.taskInfo?.baseActivity?.className != mine }?.moveToFront()
        }
    }

    private fun leave() {
        showApp()
        finish()
    }

    override fun onStart() {
        super.onStart()
        session?.pause(false)
    }

    override fun onStop() {
        super.onStop()
        if (isInPictureInPictureMode) return
        // the screen went off: stay, quietly. Left without a small window: done watching.
        session?.pause(true)
        if (getSystemService(PowerManager::class.java).isInteractive && !isChangingConfigurations) finish()
    }

    override fun onDestroy() {
        session?.close()
        session = null
        focus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        super.onDestroy()
    }

    companion object {
        internal const val ROOM = "room"
        internal const val SHARE = "share"
        internal const val NAME = "name"
    }
}

/** One friend's share being watched. Main thread only. */
internal class WatchSession(
    private val context: Context,
    val controller: CommunityController,
    val roomId: String,
    val shareId: String,
    val name: String,
    private val onSize: (Int, Int) -> Unit,
    private val onLive: (Boolean) -> Unit,
) {
    data class Ui(
        val state: WatchState = WatchState.Connecting,
        val hasSound: Boolean = false,
        val soundOn: Boolean = true,
        val reactions: List<ShareReaction> = emptyList(),
        val words: String = "",
        val numbers: String? = null,
    )

    val ui = MutableStateFlow(Ui())
    val over: Boolean get() = ui.value.state.let { it == WatchState.Ended || it == WatchState.OtherPhone }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val egl = run { Rtc.init(context); EglBase.create() }
    private val audioModule = JavaAudioDeviceModule.builder(context.applicationContext)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
        .setUseStereoOutput(true)
        .setUseLowLatency(true)
        .createAudioDeviceModule()
    private val factory: PeerConnectionFactory
    private var renderer: SurfaceViewRenderer? = null
    private var link: ShareLink? = null
    private var ice: List<IceServer> = emptyList()
    private var peer: Peer? = null
    private var video: VideoTrack? = null
    private var audio: AudioTrack? = null
    private var connected = false
    private var seenPicture = false
    private var paused = false
    private var again = 0
    private var timer: Job? = null
    private var closed = false
    private var reactionId = 0L
    private var away = false
    private var blink: Job? = null

    init {
        factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(audioModule)
            .setVideoDecoderFactory(org.webrtc.QuickVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
    }

    fun view(context: Context): SurfaceViewRenderer = SurfaceViewRenderer(context).also { r ->
        r.init(egl.eglBaseContext, object : RendererCommon.RendererEvents {
            override fun onFirstFrameRendered() { scope.launch { seenPicture = true; settle() } }
            override fun onFrameResolutionChanged(width: Int, height: Int, rotation: Int) {
                scope.launch { if (rotation % 180 == 0) onSize(width, height) else onSize(height, width) }
            }
        })
        r.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        r.setEnableHardwareScaler(true)
        renderer = r
        video?.addSink(r)
    }

    fun start() {
        link?.stop()
        dropPeer()
        set(WatchState.Connecting)
        link = controller.shareLink(roomId, shareId, host = false, onMessage = ::onMessage) { gone ->
            // a picture that still arrives directly is only over when the share is
            dropPeer()
            blank()
            timer?.cancel()
            set(when (gone) { ShareLink.Gone.Ended -> WatchState.Ended; ShareLink.Gone.Refused -> WatchState.Full; ShareLink.Gone.OtherDevice -> WatchState.OtherPhone })
        }.also { it.start() }
        giveUpAfter(30_000)
    }

    fun retry() {
        again = 0
        start()
    }

    /** Not connected in time: say so instead of waiting forever. */
    private fun giveUpAfter(ms: Long) {
        timer?.cancel()
        timer = scope.launch {
            delay(ms)
            if (!connected) fail()
        }
    }

    private fun fail() {
        timer?.cancel()
        link?.stop()
        dropPeer()
        set(WatchState.CantConnect)
    }

    private fun onMessage(m: ShareMessage) {
        if (closed) return
        when (m.t) {
            "welcome" -> {
                ice = m.ice
                if (!m.host && !connected) waitForHost()
            }
            // while their connection to the server blinks, the picture can keep coming
            "host" -> if (m.on) { if (!connected) { set(WatchState.Connecting); giveUpAfter(30_000) } } else if (!connected) waitForHost()
            "rtc" -> {
                val data = m.data ?: return
                when (data.text("kind")) {
                    // they stopped: this comes before the connection closes, so no frozen last picture
                    "bye" -> { link?.stop(); dropPeer(); blank(); set(WatchState.Ended) }
                    // they left MugiVerse: nothing is sent until they're back
                    "away" -> { away = data.text("on") == "true"; if (away) blank(); settle() }
                    "react" -> data.text("emoji")?.let { showReaction(it, data.text("who") ?: "") }
                    "offer" -> {
                        dropPeer()
                        if (ui.value.state != WatchState.Live) set(WatchState.Connecting)
                        giveUpAfter(25_000)
                        peer = Peer(
                            factory, ice, scope, send = { link?.send(null, it) }, onState = ::onState,
                            onVideo = { track -> video = track; renderer?.let { track.addSink(it) } },
                            onNote = ::onNote,
                            onAudio = { track -> audio = track; ui.update { it.copy(hasSound = true) }; applySound() },
                        ).also { it.receive(data) }
                    }
                    else -> peer?.receive(data)
                }
            }
        }
    }

    private fun waitForHost() {
        timer?.cancel()
        set(WatchState.Waiting)
    }

    private fun onState(state: PeerConnection.PeerConnectionState) {
        when (state) {
            PeerConnection.PeerConnectionState.CONNECTED -> {
                connected = true
                again = 0
                timer?.cancel()
                blink?.cancel()
                settle()
            }
            // often back within a moment; if not, ask for a new connection instead of standing still
            PeerConnection.PeerConnectionState.DISCONNECTED -> {
                blink?.cancel()
                blink = scope.launch {
                    delay(6_000)
                    blank()
                    connected = false
                    if (again++ < 2) start() else fail()
                }
            }
            PeerConnection.PeerConnectionState.FAILED -> {
                val was = connected
                connected = false
                // it worked before (a phone changed networks): try once more by itself
                if (was && again++ < 2) start() else fail()
            }
            else -> {}
        }
    }

    private fun settle() {
        if (connected && away) set(WatchState.Away) else if (connected && seenPicture) set(WatchState.Live)
    }

    private fun blank() { renderer?.let { r -> runCatching { r.clearImage() } } }

    private fun set(state: WatchState) {
        if (closed) return
        ui.update { it.copy(state = state) }
        onLive(state == WatchState.Live)
    }

    private fun dropPeer() {
        connected = false
        val v = video
        val r = renderer
        if (v != null && r != null) Rtc.later({ v.removeSink(r) })
        video = null
        audio = null
        peer?.close()
        peer = null
        blink?.cancel()
        meter?.cancel()
        ui.update { it.copy(words = "", numbers = null) }
    }

    fun react(emoji: String) {
        link?.send(null, buildJsonObject { put("kind", "react"); put("emoji", emoji) })
        showReaction(emoji, null)
    }

    /** [who]: public id, null = you. */
    private fun showReaction(emoji: String, who: String?) {
        if (emoji !in PARTY_EMOJI) return
        val id = ++reactionId
        ui.update { it.copy(reactions = (it.reactions + ShareReaction(id, who, emoji)).takeLast(8)) }
        scope.launch {
            delay(3_000)
            ui.update { u -> u.copy(reactions = u.reactions.filter { it.id != id }) }
        }
    }

    // ---------------------------------------------------------------- notes straight from the other phone

    private var meter: Job? = null
    /** Their clock minus this phone's, from the quickest answer. */
    private var clock = 0L
    private var quickest = Long.MAX_VALUE

    private fun onNote(note: kotlinx.serialization.json.JsonObject) {
        when (note.text("k")) {
            "open" -> if (ShareTest.NUMBERS) startMeter()
            "sub" -> ui.update { it.copy(words = note.text("text").orEmpty()) }
            "pong" -> {
                val sent = note.text("t")?.toLongOrNull() ?: return
                val theirs = note.text("clock")?.toLongOrNull() ?: return
                val now = System.currentTimeMillis()
                val trip = now - sent
                if (trip in 0..quickest) { quickest = trip; clock = theirs + trip / 2 - now }
            }
        }
    }

    private fun startMeter() {
        meter?.cancel()
        quickest = Long.MAX_VALUE
        val reader = ShareNumbers()
        meter = scope.launch {
            var round = 0
            while (true) {
                val p = peer ?: break
                p.note(buildJsonObject { put("k", "ping"); put("t", System.currentTimeMillis().toString()) })
                delay(if (round++ < 5) 200 else 1_000)
                p.pc.getStats { report -> scope.launch { ui.update { it.copy(numbers = reader.read(report, clock, quickest)) } } }
            }
        }
    }

    private var listening = false
    fun listening(on: Boolean) { listening = on; applySound() }

    fun toggleSound() {
        ui.update { it.copy(soundOn = !it.soundOn) }
        applySound()
    }

    fun pause(on: Boolean) {
        paused = on
        applySound()
    }

    private fun applySound() {
        audio?.setEnabled(ui.value.soundOn && !paused && !listening)
    }

    fun close() {
        if (closed) return
        dropPeer()
        closed = true
        timer?.cancel()
        link?.stop()
        val r = renderer
        renderer = null
        Rtc.later({ r?.release() }, { factory.dispose() }, { audioModule.release() }, { egl.release() })
        scope.cancel()
    }
}
