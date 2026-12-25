package com.mugiverse.community.share

import android.content.Context
import android.util.Log
import android.view.ViewGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.webrtc.EglBase
import org.webrtc.PeerConnectionFactory
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.audio.JavaAudioDeviceModule

/** Test only: shares to itself, and reads the counter in the picture and the beeps in the sound. */
class ShareBench(private val context: Context, private val scope: CoroutineScope) {
    private val source = ScreenSource(context, ShareQuality.Best, true, scope)
    private val egl = EglBase.create()
    private val adm = JavaAudioDeviceModule.builder(context).setUseStereoOutput(true).setUseLowLatency(true).createAudioDeviceModule()
    private val factory = PeerConnectionFactory.builder().setAudioDeviceModule(adm).setVideoDecoderFactory(org.webrtc.QuickVideoDecoderFactory(egl.eglBaseContext)).createPeerConnectionFactory()
    private var a: Peer? = null
    private var b: Peer? = null
    private lateinit var box: ViewGroup
    private val numbers = ShareNumbers()
    @Volatile private var frames = 0
    @Volatile private var counter = -1
    @Volatile private var counterAt = 0L
    @Volatile private var size = ""
    @Volatile private var trip = Long.MAX_VALUE
    @Volatile private var beepL = 0f
    @Volatile private var beepR = 0f
    @Volatile private var lastBeepFrame = ""
    @Volatile private var loudAt = 0L
    private var words = "-"
    private var showing = false

    fun start(into: ViewGroup) { box = into; source.start({ showing = it; Log.i("BENCH", "showing=$it") }, { w -> a?.note(buildJsonObject { put("k", "sub"); put("text", w) }) }); join() }

    fun rejoin() { a?.let { source.forget(it); it.close() }; b?.close(); counter = -1; frames = 0; join() }

    private fun join() {
        box.removeAllViews()
        val view = SurfaceViewRenderer(context).also { it.init(egl.eglBaseContext, null); it.setZOrderMediaOverlay(true); box.addView(it, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
        a = source.connect(emptyList(), scope, send = { m ->
            if (m.text("kind") == "offer") {
                b?.close()
                b = Peer(factory, emptyList(), scope, send = { a?.receive(it) }, onState = { Log.i("BENCH", "watcher $it") },
                    onVideo = { it.addSink(view); it.addSink(reader) }, onAudio = { t -> t.addSink { data, bits, rate, channels, count, _ -> hear(data, bits, rate, channels, count) } },
                    onNote = { n -> if (n.text("k") == "sub") words = n.text("text") ?: ""; if (n.text("k") == "pong") trip = 0 })
            }
            b?.receive(m)
        }, onNote = { n -> if (n.text("k") == "open") Log.i("BENCH", "notes open") }) { s -> Log.i("BENCH", "host $s"); if (s.name == "CONNECTED") source.refreshIfStill() }
    }

    private val reader = VideoSink { f: VideoFrame ->
        frames++
        size = "${f.rotatedWidth}x${f.rotatedHeight}"
        val y = f.buffer.toI420() ?: return@VideoSink
        var n = 0
        val w = y.width; val step = w * 100 / 1280; val row = y.height * 60 / 720
        for (i in 0 until 12) if ((y.dataY.get(row * y.strideY + i * step + step / 2).toInt() and 0xff) > 128) n = n or (1 shl i)
        y.release()
        counter = n; counterAt = System.nanoTime()
    }

    private fun hear(data: java.nio.ByteBuffer, bits: Int, rate: Int, channels: Int, count: Int) {
        if (bits != 16) return
        val s = data.duplicate().order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
        // 1000 Hz belongs on the left, 2000 Hz on the right: count the crossings
        var loud = 0; val cross = IntArray(2); val peak = IntArray(2)
        for (c in 0 until minOf(2, channels)) { var p = 0; for (i in 0 until count) { val v = s.get(i * channels + c).toInt(); peak[c] = maxOf(peak[c], kotlin.math.abs(v)); if ((v > 0) != (p > 0)) cross[c]++; p = v } }
        loud = maxOf(peak[0], peak[1])
        if (loud > 3000) {
            val now = System.nanoTime()
            if (now - loudAt > 400_000_000L) lastBeepFrame = "beep at picture ${counter / 24.0} s (ch $channels, $rate Hz, left ${cross[0] * rate / count / 2} Hz, right ${cross[1] * rate / count / 2} Hz)"
            loudAt = now
        }
    }

    fun line(step: String, position: Long) {
        val behind = if (counter >= 0) position - counter * 1000 / 24 - (System.nanoTime() - counterAt) / 1_000_000 else -1
        b?.note(buildJsonObject { put("k", "ping"); put("t", System.currentTimeMillis().toString()) })
        b?.pc?.getStats { r -> Log.i("BENCH", "$step pos=$position picture=${counter * 1000 / 24} late=$behind frames=$frames $size words=$words | $lastBeepFrame | " + numbers.read(r, 0, 0).replace("\n", " / ")); frames = 0 }
        source.refreshIfStill()
    }

    fun stop() { source.quiet(); a?.close(); b?.close(); source.close(); box.removeAllViews(); Rtc.later({ factory.dispose() }, { adm.release() }, { egl.release() }) }
}
