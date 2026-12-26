@file:OptIn(UnstableApi::class)

package com.nuvio.app.features.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * The player's own sound, for a Watch Party (to line up two copies) and for sharing a show. It only listens along: what
 * comes out of the phone never changes. Nothing is read while nobody listens.
 */
internal class PlayerSound {
    /** One channel, with the position in the video in ms. */
    @Volatile var party: ((Double, FloatArray, Int, Int) -> Unit)? = null
    /** Left and right, with the sink's own time in ms (the same as [heardNow]). */
    @Volatile var share: ((Double, FloatArray, Int, Int) -> Unit)? = null

    // where the sound is, as the player last heard it
    @Volatile private var atUs = 0L
    @Volatile private var movedNs = 0L
    @Volatile private var playing = false
    @Volatile var speed = 1f
        private set
    /** The player counts from here instead of zero. */
    @Volatile private var zeroUs = START_US
    private var otherZero = 0

    private var channels = 0
    private var rate = 0
    private var encoding = C.ENCODING_INVALID
    private var pairs = FloatArray(0)
    private var one = FloatArray(0)

    fun wrap(sink: AudioSink): AudioSink = Tap(sink)

    /** The time that is heard at this moment, in ms; NaN while nothing moves. */
    fun heardNow(): Double {
        val moved = movedNs
        val since = System.nanoTime() - moved
        if (!playing || moved == 0L || since > 250_000_000L) return Double.NaN
        return (atUs + since / 1000 * speed) / 1000.0
    }

    /** Main thread, now and then: makes sure the sound's time and the player's position mean the same. */
    fun check(positionMs: Long) {
        if (party == null) return
        val heard = heardNow()
        if (heard.isNaN()) return
        val zero = ((heard - positionMs) * 1000).toLong()
        if (abs(zero - zeroUs) < 400_000) otherZero = 0 else if (++otherZero >= 4) { zeroUs = zero; otherZero = 0 }
    }

    private fun forget() { movedNs = 0L; atUs = Long.MIN_VALUE }

    private fun read(buffer: ByteBuffer, timeUs: Long) {
        val p = party
        val s = share
        val c = channels
        if (p == null && s == null || c <= 0 || rate <= 0) return
        val bytes = when (encoding) { C.ENCODING_PCM_16BIT -> 2; C.ENCODING_PCM_24BIT -> 3; C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4; else -> return }
        val from = buffer.duplicate().order(ByteOrder.nativeOrder())
        val start = from.position()
        val count = from.remaining() / (bytes * c)
        if (count <= 0) return
        if (pairs.size < count * 2) pairs = FloatArray(count * 2)
        val out = pairs
        fun at(frame: Int, channel: Int): Float {
            val i = start + (frame * c + channel) * bytes
            return when (encoding) {
                C.ENCODING_PCM_16BIT -> from.getShort(i) / 32768f
                C.ENCODING_PCM_FLOAT -> from.getFloat(i)
                C.ENCODING_PCM_32BIT -> from.getInt(i) / 2147483648f
                else -> ((from.get(i).toInt() and 0xff) or ((from.get(i + 1).toInt() and 0xff) shl 8) or (from.get(i + 2).toInt() shl 16)) / 8388608f
            }
        }
        for (f in 0 until count) {
            var l = at(f, 0)
            var r = if (c > 1) at(f, 1) else l
            if (c == 3 || c >= 5) {
                // the voices sit in the middle speaker, the room behind you
                val mid = at(f, 2) * 0.707f
                val back = if (c >= 6) 4 else 3
                l = (l + mid + if (c >= 5) at(f, back) * 0.6f else 0f) * 0.7f
                r = (r + mid + if (c >= 5) at(f, back + 1) * 0.6f else 0f) * 0.7f
            }
            out[f * 2] = l
            out[f * 2 + 1] = r
        }
        runCatching { s?.invoke(timeUs / 1000.0, out, count, rate) }
        if (p != null) {
            if (one.size < count) one = FloatArray(count)
            for (f in 0 until count) one[f] = (out[f * 2] + out[f * 2 + 1]) / 2
            runCatching { p((timeUs - zeroUs) / 1000.0, one, count, rate) }
        }
    }

    private inner class Tap(sink: AudioSink) : ForwardingAudioSink(sink) {
        /** Handed over, but not all of it taken yet: comes again, and counts once. */
        private var half: ByteBuffer? = null

        override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
            val plain = inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW
            channels = if (plain) inputFormat.channelCount else 0
            rate = inputFormat.sampleRate
            encoding = if (plain) inputFormat.pcmEncoding else C.ENCODING_INVALID
        }

        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            if (buffer !== half) read(buffer, presentationTimeUs)
            val done = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            half = if (done) null else buffer
            return done
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
            val at = super.getCurrentPositionUs(sourceEnded)
            if (at != AudioSink.CURRENT_POSITION_NOT_SET && at != atUs) {
                atUs = at
                movedNs = System.nanoTime()
            }
            return at
        }

        override fun play() { playing = true; super.play() }
        override fun pause() { playing = false; super.pause() }
        override fun setPlaybackParameters(playbackParameters: PlaybackParameters) { speed = playbackParameters.speed; super.setPlaybackParameters(playbackParameters) }
        override fun flush() { half = null; forget(); super.flush() }
        override fun reset() { half = null; forget(); playing = false; super.reset() }
    }

    private companion object {
        const val START_US = 1_000_000_000_000L
    }
}
