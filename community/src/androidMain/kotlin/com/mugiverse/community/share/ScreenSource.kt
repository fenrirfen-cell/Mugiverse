package com.mugiverse.community.share

import android.content.Context
import android.media.MediaRecorder
import android.os.SystemClock
import android.view.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.MediaConstraints
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RendererCommon
import org.webrtc.RtpTransceiver
import org.webrtc.SurfaceTextureHelper
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoFrame
import org.webrtc.audio.JavaAudioDeviceModule
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * What a friend sees: the picture and the sound straight from the app's own player ([ShowStage]), and nothing else. The
 * phone's screen is never read, so no other app, message or notification can ever be in it. Main thread only.
 */
internal class ScreenSource(private val context: Context, private var quality: ShareQuality, sound: Boolean, private val scope: CoroutineScope) {
    // first: everything after it needs the native library
    private val egl = run { Rtc.init(context); EglBase.create() }
    private var closed = false
    @Volatile private var lastFrameAt = 0L
    @Volatile private var lastStamp = 0L
    @Volatile private var showing = false
    @Volatile private var still = false
    private var size = 0 to 0
    private val senders = mutableMapOf<Peer, org.webrtc.RtpSender>()

    private val showSound = if (sound) SentSound() else null
    private val audio = JavaAudioDeviceModule.builder(context).apply {
        if (showSound != null) {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setInputSampleRate(48_000)
            setUseStereoInput(true)
            setUseHardwareAcousticEchoCanceler(false)
            setUseHardwareNoiseSuppressor(false)
            setAudioBufferCallback(showSound)
        }
    }.createAudioDeviceModule()
    private val factory: PeerConnectionFactory = PeerConnectionFactory.builder()
        .setAudioDeviceModule(audio)
        // the plain kind of H.264: the finer kind makes many phones hold pictures back before showing them
        .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, false))
        .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
        .createPeerConnectionFactory()
    private val helper = SurfaceTextureHelper.create("mugi-share", egl.eglBaseContext)
    private val surface = Surface(helper.surfaceTexture)
    private val videoSource = factory.createVideoSource(false)
    private val videoTrack = factory.createVideoTrack("screen", videoSource)
    private val audioSource = showSound?.let {
        factory.createAudioSource(
            MediaConstraints().apply {
                // made for voices; music and films need the sound untouched
                for (name in listOf("googEchoCancellation", "googAutoGainControl", "googNoiseSuppression", "googHighpassFilter")) mandatory.add(MediaConstraints.KeyValuePair(name, "false"))
            },
        )
    }
    private val audioTrack = audioSource?.let { factory.createAudioTrack("sound", it) }
    /** Stands in the player in place of its own picture: both phones show the very same pictures. */
    private var mirror: SurfaceViewRenderer? = null
    private var player: ShowPlayer? = null
    private var watching: Job? = null

    /** [onShow]: a show is open (or not anymore); [onWords]: its subtitles. */
    fun start(onShow: (Boolean) -> Unit, onWords: (String) -> Unit) {
        videoSource.capturerObserver.onCapturerStarted(true)
        helper.startListening(::onFrame)
        watching = scope.launch {
            ShowStage.player.collectLatest { p ->
                take(p)
                onShow(p != null)
                onWords("")
                if (p == null) return@collectLatest
                launch { p.size.collect { fit(it) } }
                p.subtitles.collect { onWords(it) }
            }
        }
    }

    private fun take(next: ShowPlayer?) {
        if (next === player) return
        player?.let { letGo(it) }
        player = next
        showSound?.player = next
        if (next == null || closed) return
        val view = SurfaceViewRenderer(context).apply {
            init(egl.eglBaseContext, null)
            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
            setEnableHardwareScaler(true)
        }
        mirror = view
        val s = next.size.value.takeIf { it.first > 0 && it.second > 0 } ?: (1920 to 1080)
        fit(s)
        showing = true
        next.drawOn(surface, s.first, s.second, view)
    }

    private fun letGo(p: ShowPlayer) {
        showing = false
        mirror?.let { view ->
            mirror = null
            p.drawNormally(view)
            // let go of the last picture off the main thread
            Rtc.later({ view.release() })
        }
    }

    private fun fit(show: Pair<Int, Int>) {
        if (closed || show.first <= 0 || show.second <= 0) return
        helper.setTextureSize(show.first, show.second)
        val next = quality.fit(show.first, show.second)
        if (next != size) {
            size = next
            videoSource.adaptOutputFormat(next.first, next.second, quality.fps)
        }
    }

    /** The video library's own thread. */
    private fun onFrame(frame: VideoFrame) {
        if (!showing) return
        mirror?.onFrame(frame)
        lastFrameAt = SystemClock.elapsedRealtime()
        // the player says when each picture belongs on the screen; one that is sent again needs a new time
        val now = System.nanoTime()
        val own = frame.timestampNs
        val at = maxOf(if (still || own - now > 500_000_000 || now - own > 500_000_000) now else own, lastStamp + 1_000)
        still = false
        lastStamp = at
        frame.buffer.retain()
        val sent = VideoFrame(frame.buffer, frame.rotation, at)
        videoSource.capturerObserver.onFrameCaptured(sent)
        sent.release()
    }

    /** Sharper for one friend, a bit smaller for more. */
    fun use(next: ShareQuality) {
        if (closed || next == quality) return
        quality = next
        senders.forEach { (peer, sender) -> runCatching { limit(sender, next.maxBitsPerSecond); peer.expect(next.maxBitsPerSecond) } }
        size = 0 to 0
        player?.let { fit(it.size.value) }
    }

    fun forget(peer: Peer) { senders.remove(peer) }

    /** A paused show draws nothing new: whoever joins gets the same picture once more. */
    fun refreshIfStill() {
        if (!closed && showing && SystemClock.elapsedRealtime() - lastFrameAt > 900) again()
    }

    fun again() {
        if (closed || !showing || lastFrameAt == 0L) return
        still = true
        runCatching { helper.forceFrame() }
    }

    /** A connection to one friend, sending only (nothing of theirs is ever played here). */
    fun connect(ice: List<IceServer>, scope: CoroutineScope, send: (JsonObject) -> Unit, onNote: (JsonObject) -> Unit, onState: (PeerConnection.PeerConnectionState) -> Unit): Peer {
        val peer = Peer(factory, ice, scope, send, onState, onNote = onNote)
        peer.openNotes()
        senders[peer] = add(peer, videoTrack, quality.maxBitsPerSecond)
        peer.expect(quality.maxBitsPerSecond)
        audioTrack?.let { add(peer, it, 128_000) }
        peer.offer()
        return peer
    }

    private fun add(peer: Peer, track: MediaStreamTrack, maxBits: Int): org.webrtc.RtpSender {
        val t = peer.pc.addTransceiver(track, RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_ONLY, listOf("share")))
        if (track === videoTrack) runCatching {
            // the video chip of nearly every phone makes H.264: sharper, cooler, and it doesn't stutter
            val all = factory.getRtpSenderCapabilities(MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO).codecs
            t.setCodecPreferences(all.sortedBy { if (it.name.equals("H264", ignoreCase = true)) 0 else 1 })
        }
        limit(t.sender, maxBits)
        return t.sender
    }

    private fun limit(sender: org.webrtc.RtpSender, maxBits: Int) {
        val p = sender.parameters
        p.encodings.forEach { it.maxBitrateBps = maxBits }
        // a slow connection makes the picture softer, never jerky
        if (sender.track()?.kind() == MediaStreamTrack.VIDEO_TRACK_KIND) p.degradationPreference = org.webrtc.RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
        sender.parameters = p
    }

    /** The show goes on here as if nothing happened. Close every [Peer] after this and before [close]. */
    fun quiet() {
        watching?.cancel()
        take(null)
    }

    fun close() {
        if (closed) return
        quiet()
        closed = true
        senders.clear()
        Rtc.later(
            { helper.stopListening() }, { videoTrack.dispose() }, { videoSource.dispose() }, { audioTrack?.dispose() }, { audioSource?.dispose() },
            { surface.release() }, { helper.dispose() }, { factory.dispose() }, { audio.release() }, { egl.release() },
        )
    }
}

/**
 * The show's sound instead of the microphone. The video library only knows how to record a microphone, so every piece it
 * records is overwritten here before it goes anywhere: with what the player plays at that moment, or with silence. The
 * voice is never sent.
 */
private class SentSound : JavaAudioDeviceModule.AudioBufferCallback {
    private val sound = ShowSound()
    private var pairs = FloatArray(0)
    @Volatile var player: ShowPlayer? = null
        set(p) {
            field?.listen(null)
            sound.clear()
            field = p
            p?.listen { at, samples, count, rate -> sound.hear(at, samples, count, rate) }
        }

    override fun onBuffer(into: ByteBuffer, audioFormat: Int, channelCount: Int, sampleRate: Int, bytesRead: Int, captureTimeNs: Long): Long {
        val out = into.duplicate().order(ByteOrder.nativeOrder())
        out.clear()
        val channels = channelCount.coerceAtLeast(1)
        val frames = out.capacity() / 2 / channels
        if (pairs.size != frames * 2) pairs = FloatArray(frames * 2)
        val p = player
        if (p == null) pairs.fill(0f) else sound.next(p.heardNow(), p.speed.toDouble(), pairs, frames, sampleRate)
        for (i in 0 until frames) {
            if (channels == 1) out.putShort(whole((pairs[i * 2] + pairs[i * 2 + 1]) / 2))
            else for (c in 0 until channels) out.putShort(if (c < 2) whole(pairs[i * 2 + c]) else 0)
        }
        return captureTimeNs
    }

    private fun whole(v: Float): Short = (v.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
}
