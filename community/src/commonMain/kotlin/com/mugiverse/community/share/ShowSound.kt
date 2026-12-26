package com.mugiverse.community.share

import kotlin.math.abs
import kotlin.math.floor

/**
 * The show's own sound on its way to a friend (unit-tested). The player hands it over a little before it's heard; the
 * video library asks for the next bit about a hundred times a second. This gives out what is heard on this phone at that
 * very moment, so it goes with the picture.
 */
class ShowSound {
    private var rate = 0
    private var ring = FloatArray(0)
    /** Pairs (left, right) in the ring, the video's time of the first one, and where it sits. */
    private var size = 0
    private var head = 0
    private var from = 0.0
    private var at = Double.NaN

    fun clear() = lock { size = 0; head = 0; at = Double.NaN }

    /** [pairs] left/right samples (-1..1) that will be heard from [atMs] of the video on. */
    fun hear(atMs: Double, samples: FloatArray, pairs: Int, newRate: Int) = lock {
        if (newRate != rate) { rate = newRate; ring = FloatArray(newRate * SECONDS * 2); size = 0; head = 0 }
        val end = from + size * 1000.0 / rate
        if (size == 0 || abs(atMs - end) > 30.0) { size = 0; head = 0; from = atMs }
        val room = ring.size / 2
        for (i in 0 until pairs) {
            if (size == room) { head = (head + 1) % room; size--; from += 1000.0 / rate }
            val p = (head + size) % room
            ring[p * 2] = samples[i * 2]; ring[p * 2 + 1] = samples[i * 2 + 1]
            size++
        }
    }

    /**
     * The next [frames] for [outRate]; [now] = the video's time heard right now (NaN = paused), [speed] of the video.
     * Fills [out] with left/right pairs, silence where there's nothing.
     */
    fun next(now: Double, speed: Double, out: FloatArray, frames: Int, outRate: Int) = lock {
        out.fill(0f)
        if (now.isNaN() || size < 2) { at = Double.NaN; return@lock }
        val off = if (at.isNaN()) Double.MAX_VALUE else now - at
        if (abs(off) > FAR_MS) at = now
        // a little ahead or behind is caught up without a click
        val step = 1000.0 / outRate * (speed + (if (abs(off) > FAR_MS) 0.0 else (off / 1000.0).coerceIn(-0.02, 0.02)))
        val room = ring.size / 2
        for (i in 0 until frames) {
            val x = (at - from) * rate / 1000.0
            val k = floor(x).toInt()
            if (k >= 0 && k + 1 < size) {
                val f = (x - k).toFloat()
                val a = (head + k) % room; val b = (head + k + 1) % room
                out[i * 2] = ring[a * 2] * (1 - f) + ring[b * 2] * f
                out[i * 2 + 1] = ring[a * 2 + 1] * (1 - f) + ring[b * 2 + 1] * f
            }
            at += step
        }
    }

    private val gate = SoundLock()
    private inline fun lock(block: () -> Unit) { gate.enter(); try { block() } finally { gate.leave() } }

    private companion object {
        const val SECONDS = 4
        const val FAR_MS = 90.0
    }
}

/** The player's thread writes, the video library's reads: a short wait at most. */
internal expect class SoundLock() {
    fun enter()
    fun leave()
}
