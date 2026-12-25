package com.mugiverse.community.share

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoTrack

internal object Rtc {
    private var ready = false
    /** Never let more than a moment pile up on the way out, and show each picture when it comes. */
    private const val QUICK = "WebRTC-Video-Pacing/max_delay:250ms/WebRTC-ForcePlayoutDelay/min_ms:0,max_ms:200/"
    /**
     * Closing a connection waits for the video library's own threads, sometimes for seconds. On the main thread that froze
     * the whole screen (owner's tablet, Dec 25), so everything is closed here, one after the other.
     */
    private val closing = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "mugi-share-close").apply { isDaemon = true } }

    fun later(vararg steps: () -> Unit) = closing.execute { steps.forEach { runCatching(it) } }

    fun init(context: Context) {
        if (ready) return
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context.applicationContext).setFieldTrials(QUICK).createInitializationOptions())
        ready = true
    }

    fun config(ice: List<IceServer>): PeerConnection.RTCConfiguration =
        PeerConnection.RTCConfiguration(
            ice.map { s ->
                val b = PeerConnection.IceServer.builder(s.urls)
                s.username?.let { b.setUsername(it) }
                s.credential?.let { b.setPassword(it) }
                b.createIceServer()
            },
        ).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            // sound that waits in line makes the picture wait too: catch up quickly after a hiccup
            audioJitterBufferMaxPackets = 25
            audioJitterBufferFastAccelerate = true
        }
}

internal fun JsonObject.text(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()

/**
 * One phone-to-phone connection (encrypted by WebRTC). Everything here runs on the main thread: what WebRTC reports on
 * its own threads is handed over first. [send] passes a connection message through the server to the other phone.
 */
internal class Peer(
    factory: PeerConnectionFactory,
    ice: List<IceServer>,
    private val scope: CoroutineScope,
    private val send: (JsonObject) -> Unit,
    private val onState: (PeerConnection.PeerConnectionState) -> Unit,
    private val onVideo: (VideoTrack) -> Unit = {},
    private val onAudio: (AudioTrack) -> Unit = {},
    /** Short notes straight from the other phone (subtitles, clocks). */
    private val onNote: (JsonObject) -> Unit = {},
) {
    private var closed = false
    private var described = false
    private val early = mutableListOf<IceCandidate>()

    private fun main(block: () -> Unit) {
        scope.launch { if (!closed) block() }
    }

    private val observer = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState?) = Unit
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) = Unit
        override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) = Unit
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
        override fun onAddStream(stream: MediaStream?) = Unit
        override fun onRemoveStream(stream: MediaStream?) = Unit
        override fun onDataChannel(channel: DataChannel?) { if (channel != null) main { hear(channel) } }
        override fun onRenegotiationNeeded() = Unit
        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
            if (newState != null) main { onState(newState) }
        }

        override fun onIceCandidate(candidate: IceCandidate?) {
            val c = candidate ?: return
            main { send(buildJsonObject { put("kind", "ice"); put("mid", c.sdpMid); put("line", c.sdpMLineIndex); put("c", c.sdp) }) }
        }

        override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
            val track = receiver?.track() ?: return
            main {
                when (track) {
                    is VideoTrack -> onVideo(track)
                    is AudioTrack -> onAudio(track)
                }
            }
        }
    }

    val pc: PeerConnection = factory.createPeerConnection(Rtc.config(ice), observer) ?: error("no connection")

    private var notes: DataChannel? = null

    /** The side that shares opens it, before [offer]. */
    fun openNotes() { runCatching { pc.createDataChannel("notes", DataChannel.Init()) }.getOrNull()?.let { hear(it) } }

    private fun hear(channel: DataChannel) {
        notes = channel
        channel.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previous: Long) = Unit
            override fun onStateChange() { main { if (runCatching { channel.state() }.getOrNull() == DataChannel.State.OPEN) onNote(buildJsonObject { put("k", "open") }) } }
            override fun onMessage(buffer: DataChannel.Buffer?) {
                val b = buffer?.data ?: return
                if (b.remaining() > 4_000) return
                val text = ByteArray(b.remaining()).also { b.get(it) }.decodeToString()
                val note = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return
                main { onNote(note) }
            }
        })
        if (runCatching { channel.state() }.getOrNull() == DataChannel.State.OPEN) onNote(buildJsonObject { put("k", "open") })
    }

    fun note(data: JsonObject) {
        val c = notes ?: return
        if (closed) return
        runCatching { if (c.state() == DataChannel.State.OPEN) c.send(DataChannel.Buffer(java.nio.ByteBuffer.wrap(data.toString().encodeToByteArray()), false)) }
    }

    /** Starts in the middle and climbs: too much at once makes a line on slow Wi-Fi, and a line is a delay. */
    fun expect(bits: Int) = runCatching { pc.setBitrate(100_000, minOf(1_000_000, bits), bits + 200_000) }

    /** Starts the introduction (the person sharing). */
    fun offer() = pc.createOffer(described { sdp -> setLocal(sdp, "offer") }, MediaConstraints())

    /** Messages from the other phone; anything unexpected is ignored. */
    fun receive(data: JsonObject) {
        if (closed) return
        when (data.text("kind")) {
            "offer" -> remote(SessionDescription.Type.OFFER, data) { pc.createAnswer(described { sdp -> setLocal(sdp, "answer") }, MediaConstraints()) }
            "answer" -> remote(SessionDescription.Type.ANSWER, data) {}
            "ice" -> {
                val candidate = IceCandidate(data.text("mid"), runCatching { data["line"]?.jsonPrimitive?.intOrNull }.getOrNull() ?: 0, data.text("c") ?: return)
                if (described) pc.addIceCandidate(candidate) else early += candidate
            }
        }
    }

    private fun remote(type: SessionDescription.Type, data: JsonObject, then: () -> Unit) {
        val sdp = data.text("sdp") ?: return
        pc.setRemoteDescription(
            done {
                described = true
                early.forEach { pc.addIceCandidate(it) }
                early.clear()
                then()
            },
            SessionDescription(type, sdp),
        )
    }

    private fun setLocal(made: SessionDescription, kind: String) {
        val sdp = SessionDescription(made.type, stereo(made.description))
        pc.setLocalDescription(done { send(buildJsonObject { put("kind", kind); put("sdp", sdp.description) }) }, sdp)
    }

    fun close() {
        if (closed) return
        closed = true
        val n = notes
        notes = null
        Rtc.later({ n?.unregisterObserver() }, { n?.dispose() }, { pc.dispose() })
    }

    private fun described(then: (SessionDescription) -> Unit) = object : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) { if (sdp != null) main { then(sdp) } }
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String?) = Unit
        override fun onSetFailure(error: String?) = Unit
    }

    private fun done(then: () -> Unit) = object : SdpObserver {
        override fun onCreateSuccess(sdp: SessionDescription?) = Unit
        override fun onSetSuccess() = main { then() }
        override fun onCreateFailure(error: String?) = Unit
        override fun onSetFailure(error: String?) = Unit
    }
}
