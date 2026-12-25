package com.mugiverse.community.share

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import androidx.annotation.RequiresApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonObject
import org.webrtc.CapturerObserver
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.MediaConstraints
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoFrame
import org.webrtc.audio.JavaAudioDeviceModule
import java.nio.ByteBuffer

/** This phone's screen (and what it plays), sent to each friend watching. Main thread only. */
internal class ScreenSource(
    private val context: Context,
    permission: Intent,
    private var quality: ShareQuality,
    sound: Boolean,
    /** Android ended it (its own Stop button, the screen was locked, another app started sharing). */
    private val onStopped: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    // first: everything after it needs the native library
    private val egl = run { Rtc.init(context); EglBase.create() }
    private var closed = false
    @Volatile private var lastFrameAt = 0L
    /** Sharing one app: its size, which isn't the screen's. */
    private var content: Pair<Int, Int>? = null
    private var size = 0 to 0
    /** MugiVerse isn't on the screen: nothing leaves this phone. */
    @Volatile var hidden = false
        set(on) { field = on; phoneSound?.hidden = on }
    /** Android's word on whether what is shared can be seen now (null: it didn't say). */
    @Volatile var shown: Boolean? = null
        private set
    private val senders = mutableMapOf<Peer, org.webrtc.RtpSender>()

    private val projectionEvents = object : MediaProjection.Callback() {
        override fun onStop() { main.post { if (!closed) onStopped() } }
        override fun onCapturedContentVisibilityChanged(isVisible: Boolean) { shown = isVisible }
        override fun onCapturedContentResize(width: Int, height: Int) { main.post { content = width to height; resize() } }
    }
    private val capturer = ScreenCapturerAndroid(permission, projectionEvents)
    private val phoneSound = if (sound && android.os.Build.VERSION.SDK_INT >= 29) PhoneSound { capturer.mediaProjection } else null
    private val audio = JavaAudioDeviceModule.builder(context).apply {
        if (phoneSound != null) {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setUseHardwareAcousticEchoCanceler(false)
            setUseHardwareNoiseSuppressor(false)
            setAudioBufferCallback(phoneSound)
        }
    }.createAudioDeviceModule()
    private val factory: PeerConnectionFactory
    private val helper = SurfaceTextureHelper.create("mugi-share", egl.eglBaseContext)

    init {
        factory = PeerConnectionFactory.builder()
            .setAudioDeviceModule(audio)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
    }

    // "not a screencast": keeps the movement smooth and lowers the sharpness when the connection is slow
    private val videoSource = factory.createVideoSource(false)
    private val videoTrack = factory.createVideoTrack("screen", videoSource)
    private val audioSource = phoneSound?.let {
        factory.createAudioSource(
            MediaConstraints().apply {
                // made for voices; music and films need the sound untouched
                for (name in listOf("googEchoCancellation", "googAutoGainControl", "googNoiseSuppression", "googHighpassFilter")) mandatory.add(MediaConstraints.KeyValuePair(name, "false"))
            },
        )
    }
    private val audioTrack = audioSource?.let { factory.createAudioTrack("sound", it) }

    private val displays = context.getSystemService(DisplayManager::class.java)
    private val displayEvents = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) { if (id == Display.DEFAULT_DISPLAY) resize() }
    }

    /** Starts capturing; throws when Android refuses. */
    fun start() {
        size = wanted()
        videoSource.adaptOutputFormat(size.first, size.second, quality.fps)
        capturer.initialize(helper, context, object : CapturerObserver {
            override fun onCapturerStarted(success: Boolean) = videoSource.capturerObserver.onCapturerStarted(success)
            override fun onCapturerStopped() = videoSource.capturerObserver.onCapturerStopped()
            override fun onFrameCaptured(frame: VideoFrame?) {
                if (hidden) return
                lastFrameAt = SystemClock.elapsedRealtime()
                videoSource.capturerObserver.onFrameCaptured(frame)
            }
        })
        capturer.startCapture(size.first, size.second, quality.fps)
        displays.registerDisplayListener(displayEvents, main)
    }

    @Suppress("DEPRECATION")
    private fun wanted(): Pair<Int, Int> {
        content?.let { return quality.fit(it.first, it.second) }
        val m = DisplayMetrics()
        displays.getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(m)
        return quality.fit(m.widthPixels, m.heightPixels)
    }

    /** Sharper for one friend, a bit smaller for more. */
    fun use(next: ShareQuality) {
        if (closed || next == quality) return
        quality = next
        senders.forEach { (peer, sender) -> runCatching { limit(sender, next.maxBitsPerSecond); peer.expect(next.maxBitsPerSecond) } }
        resize()
    }

    fun forget(peer: Peer) { senders.remove(peer) }

    private fun resize() {
        if (closed) return
        val next = wanted()
        if (next == size) return
        size = next
        videoSource.adaptOutputFormat(next.first, next.second, quality.fps)
        capturer.changeCaptureFormat(next.first, next.second, quality.fps)
    }

    /**
     * Android draws a picture only when something on the screen moves, so someone joining a still screen would see
     * nothing: ask for one more picture when none came for a while.
     */
    fun refreshIfStill() {
        if (!closed && SystemClock.elapsedRealtime() - lastFrameAt > 1_500) runCatching { capturer.changeCaptureFormat(size.first, size.second, quality.fps) }
    }

    /** Back in front: a new picture right away, also when nothing moves. */
    fun again() {
        if (!closed) runCatching { capturer.changeCaptureFormat(size.first, size.second, quality.fps) }
    }

    /** A connection to one friend, sending only (nothing of theirs is ever played here). */
    fun connect(ice: List<IceServer>, scope: CoroutineScope, send: (JsonObject) -> Unit, onState: (PeerConnection.PeerConnectionState) -> Unit): Peer {
        val peer = Peer(factory, ice, scope, send, onState)
        senders[peer] = add(peer, videoTrack, quality.maxBitsPerSecond)
        peer.expect(quality.maxBitsPerSecond)
        audioTrack?.let { add(peer, it, 96_000) }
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
        if (sender.track()?.kind() == MediaStreamTrack.VIDEO_TRACK_KIND) p.degradationPreference = org.webrtc.RtpParameters.DegradationPreference.BALANCED
        sender.parameters = p
    }

    /** Close every [Peer] first. */
    fun close() {
        if (closed) return
        closed = true
        displays.unregisterDisplayListener(displayEvents)
        hidden = true
        senders.clear()
        Rtc.later(
            { capturer.stopCapture() }, { phoneSound?.close() }, { capturer.dispose() }, { videoTrack.dispose() }, { videoSource.dispose() }, { audioTrack?.dispose() },
            { audioSource?.dispose() }, { helper.dispose() }, { factory.dispose() }, { audio.release() }, { egl.release() },
        )
    }
}

/**
 * What the phone plays, instead of the microphone. The video library only knows how to record a microphone, so every
 * piece it records is overwritten here before it goes anywhere: with the phone's own sound, or with silence. The voice
 * is never sent.
 */
@RequiresApi(29)
private class PhoneSound(private val projection: () -> MediaProjection?) : JavaAudioDeviceModule.AudioBufferCallback {
    private var recorder: AudioRecord? = null
    private var tried = false
    private var buffer: SoundBuffer? = null
    private var piece = ByteArray(0)
    private var incoming = ByteArray(0)
    @Volatile private var closed = false
    @Volatile var hidden = false

    override fun onBuffer(into: ByteBuffer, audioFormat: Int, channelCount: Int, sampleRate: Int, bytesRead: Int, captureTimeNs: Long): Long {
        val count = into.capacity()
        if (piece.size != count) {
            piece = ByteArray(count)
            incoming = ByteArray(count * 8)
            buffer = SoundBuffer(count)
        }
        piece.fill(0)
        if (!closed) runCatching {
            if (!tried) {
                tried = true
                recorder = open(audioFormat, channelCount, sampleRate, count)
            }
            val b = buffer
            val r = recorder
            if (r != null && b != null) {
                val got = r.read(incoming, 0, incoming.size, AudioRecord.READ_NON_BLOCKING)
                b.add(incoming, got)
                if (hidden) piece.fill(0) else b.next(piece)
            }
        }
        into.clear()
        into.put(piece)
        into.clear()
        return captureTimeNs
    }

    @SuppressLint("MissingPermission")
    private fun open(format: Int, channels: Int, rate: Int, count: Int): AudioRecord? {
        val p = projection() ?: return null
        val config = AudioPlaybackCaptureConfiguration.Builder(p)
            .addMatchingUid(android.os.Process.myUid()) // only MugiVerse, never another app's sound
            .build()
        val mask = if (channels == 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
        val r = AudioRecord.Builder()
            .setAudioFormat(AudioFormat.Builder().setEncoding(format).setSampleRate(rate).setChannelMask(mask).build())
            .setBufferSizeInBytes(maxOf(AudioRecord.getMinBufferSize(rate, mask, format) * 2, count * 10))
            .setAudioPlaybackCaptureConfig(config)
            .build()
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            r.release()
            return null
        }
        r.startRecording()
        return r
    }

    fun close() {
        closed = true
        recorder?.let { runCatching { it.stop() }; it.release() }
        recorder = null
    }
}
