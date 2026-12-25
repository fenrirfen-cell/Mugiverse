package com.mugiverse.community.party

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// Lining up by the show's own sound (owner, Dec 25). Two copies of one episode often start a second or two apart, and some
// players report a wrong place after a jump: no clock can see that. So the host's device describes what its video sounds
// like, 16 yes-or-no marks every 20 ms, and a friend's device finds the same moment in its own video. The marks come from
// the video itself, never from a microphone, and can't be turned back into sound.

/** What the video played: [at] = its own time (ms) of the first sample. One channel. */
typealias SoundEar = (at: Double, samples: FloatArray, count: Int, rate: Int) -> Unit

/** Makes the marks. [onFrame] gets the time of each 20 ms step and how strongly each mark says yes (> 0) or no. */
class SoundMarks(private val onFrame: (at: Double, marks: FloatArray) -> Unit) {
    private val window = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / (SIZE - 1))).toFloat() }
    private val ring = FloatArray(SIZE * 4)
    private var filled = 0
    /** Time of ring[0]. */
    private var start = Double.NaN
    private var bandOf = IntArray(0)
    private val before = Array(LAG) { FloatArray(BITS) }
    private var seen = 0
    private val re = FloatArray(SIZE)
    private val im = FloatArray(SIZE)
    // from the video's own rate down to RATE: the average of what falls into each step
    private var phase = 0.0
    private var sum = 0f
    private var part = 0.0

    fun reset() {
        filled = 0
        seen = 0
        start = Double.NaN
        phase = 0.0; sum = 0f; part = 0.0
    }

    fun hear(at: Double, samples: FloatArray, count: Int, rate: Int) {
        if (count <= 0 || rate < 8_000) return
        val expected = if (start.isNaN()) Double.NaN else start + (filled + phase) * 1000.0 / RATE
        // a jump, a gap or another video: begin again
        if (start.isNaN() || abs(at - expected) > 45.0) { reset(); start = at }
        val step = RATE.toDouble() / rate
        for (i in 0 until count) {
            var left = step
            val x = samples[i]
            while (left > 0.0) {
                val room = 1.0 - phase
                val take = if (left < room) left else room
                sum += (x * take).toFloat(); part += take
                phase += take; left -= take
                if (phase >= 1.0 - 1e-9) {
                    push(if (part > 0.0) (sum / part).toFloat() else 0f)
                    phase = 0.0; sum = 0f; part = 0.0
                }
            }
        }
    }

    private fun push(x: Float) {
        ring[filled++] = x
        if (filled < ring.size) return
        drainFrames()
    }

    /** Frames that are complete by now. */
    private fun drainFrames() {
        var from = 0
        while (from + SIZE <= filled) {
            frame(from)
            from += HOP
        }
        ring.copyInto(ring, 0, from, filled)
        filled -= from
        start += from * 1000.0 / RATE
    }

    private fun frame(from: Int) {
        for (i in 0 until SIZE) { re[i] = ring[from + i] * window[i]; im[i] = 0f }
        fft(re, im)
        if (bandOf.isEmpty()) {
            val edges = DoubleArray(BITS + 2) { LOW * (HIGH / LOW).pow(it / (BITS + 1.0)) }
            bandOf = IntArray(SIZE / 2 + 1) { k ->
                val f = k * RATE.toDouble() / SIZE
                if (f < LOW || f >= HIGH) -1 else (0..BITS).first { f < edges[it + 1] || it == BITS }
            }
        }
        val e = DoubleArray(BITS + 1)
        for (k in bandOf.indices) { val b = bandOf[k]; if (b >= 0) e[b] += (re[k] * re[k] + im[k] * im[k]).toDouble() }
        val now = FloatArray(BITS)
        var last = ln(e[0] + QUIET)
        for (b in 0 until BITS) { val next = ln(e[b + 1] + QUIET); now[b] = (next - last).toFloat(); last = next }
        val old = before[seen % LAG]
        if (seen >= LAG) { // silence says nothing: no marks at all
            val loud = e.sum() > SILENT
            onFrame(start + from * 1000.0 / RATE, FloatArray(BITS) { if (loud) now[it] - old[it] else 0f })
        }
        now.copyInto(old)
        seen++
    }

    companion object {
        const val RATE = 16_000
        const val SIZE = 1024
        const val HOP = 320
        const val STEP_MS = 20.0
        const val BITS = 16
        private const val LAG = 2
        private const val LOW = 150.0
        private const val HIGH = 6_000.0
        /** Below this it's silence (samples are -1..1). */
        private const val QUIET = 1e-6
        /** All bands together, about -55 dB. */
        private const val SILENT = 0.5

        private val turn = Array(2) { p -> FloatArray(SIZE / 2) { (if (p == 0) cos(2 * PI * it / SIZE) else -sin(2 * PI * it / SIZE)).toFloat() } }

        /** In place, [SIZE] long. */
        internal fun fft(re: FloatArray, im: FloatArray) {
            var j = 0
            for (i in 1 until SIZE) {
                var bit = SIZE shr 1
                while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
                j = j or bit
                if (i < j) { val t = re[i]; re[i] = re[j]; re[j] = t; val u = im[i]; im[i] = im[j]; im[j] = u }
            }
            var len = 2
            while (len <= SIZE) {
                val half = len / 2
                val jump = SIZE / len
                var i = 0
                while (i < SIZE) {
                    for (k in 0 until half) {
                        val c = turn[0][k * jump]; val s = turn[1][k * jump]
                        val a = i + k; val b = a + half
                        val x = re[b] * c - im[b] * s; val y = re[b] * s + im[b] * c
                        re[b] = re[a] - x; im[b] = im[a] - y; re[a] += x; im[a] += y
                    }
                    i += len
                }
                len = len shl 1
            }
        }
    }
}

/** Host: packs the marks of about a second for the server. */
class SoundSender(private val send: (atMs: Double, code: ByteArray) -> Unit) {
    private val out = ByteArray(FRAMES * 2)
    private var n = 0
    private var first = 0.0

    fun reset() { n = 0 }

    fun frame(at: Double, marks: FloatArray) {
        if (n > 0 && abs(at - (first + n * SoundMarks.STEP_MS)) > 10.0) n = 0
        if (n == 0) first = at
        var bits = 0
        for (i in marks.indices) if (marks[i] > 0f) bits = bits or (1 shl i)
        out[n * 2] = bits.toByte(); out[n * 2 + 1] = (bits shr 8).toByte()
        if (++n == FRAMES) { send(first, out.copyOf()); n = 0 }
    }

    companion object { const val FRAMES = 50 }
}

/**
 * Friend: how much later (ms) the same moment comes in this device's own video than in the host's. Compares everything
 * heard so far at every possible distance; [onFound] is called only when one distance stands out clearly, three times in a
 * row, and again whenever it changes (a copy with a break cut out).
 */
class SoundMatch(private val onFound: (laterMs: Double) -> Unit) {
    private class Heard(val at: Double, val marks: FloatArray)

    private val hosts = ArrayDeque<Heard>()
    private val mine = ArrayDeque<Heard>()
    private val score = DoubleArray(SPAN * 2 + 1)
    private val power = DoubleArray(SPAN * 2 + 1)
    private val count = IntArray(SPAN * 2 + 1)
    private val usual = FloatArray(SoundMarks.BITS) { 0f }
    private var mineAt = Double.NaN
    private var sinceLook = 0
    private var hits = 0
    private var lastBest = Int.MIN_VALUE
    private var slip = 0.0
    private var slips = 0

    fun reset() {
        hosts.clear(); mine.clear()
        mineAt = Double.NaN
        clearScores()
    }

    private fun clearScores() {
        score.fill(0.0); power.fill(0.0); count.fill(0)
        hits = 0; lastBest = Int.MIN_VALUE; slip = 0.0; slips = 0; sinceLook = 0
    }

    /** A second from the host. */
    fun host(at: Double, code: ByteArray) {
        hosts.lastOrNull()?.let { if (at < it.at || at > it.at + 6_000.0) reset() }
        for (n in 0 until code.size / 2) {
            val bits = (code[n * 2].toInt() and 0xff) or ((code[n * 2 + 1].toInt() and 0xff) shl 8)
            if (bits == 0) continue // silence
            val h = Heard(at + n * SoundMarks.STEP_MS, FloatArray(SoundMarks.BITS) { if (bits shr it and 1 == 1) 1f else -1f })
            hosts.addLast(h)
            for (i in mine.indices.reversed()) { val m = mine[i]; if (!compare(h, m) && m.at < h.at - REACH) break }
        }
        while (hosts.size > KEEP) hosts.removeFirst()
        look()
    }

    fun mine(at: Double, marks: FloatArray) {
        if (!mineAt.isNaN() && (at < mineAt || at > mineAt + 1_500.0)) { mine.clear(); clearScores() }
        mineAt = at
        // how clear each mark is counts: a doubtful one says little
        val m = Heard(at, FloatArray(marks.size) {
            val size = abs(marks[it])
            if (size > 0f) usual[it] = if (usual[it] == 0f) size else usual[it] * 0.995f + size * 0.005f
            (marks[it] / (usual[it] + 1e-9f)).coerceIn(-2f, 2f)
        })
        if (m.marks.all { it == 0f }) return
        mine.addLast(m)
        for (i in hosts.indices.reversed()) { val h = hosts[i]; if (!compare(h, m) && h.at < m.at - REACH) break }
        while (mine.size > KEEP) mine.removeFirst()
        if (++sinceLook >= 25) { sinceLook = 0; look() }
    }

    private fun compare(h: Heard, m: Heard): Boolean {
        val far = (m.at - h.at) / SoundMarks.STEP_MS
        val k = floor(far + 0.5).toInt()
        if (k < -SPAN || k > SPAN) return false
        var s = 0f; var p = 0f
        for (i in h.marks.indices) { s += h.marks[i] * m.marks[i]; p += m.marks[i] * m.marks[i] }
        score[k + SPAN] += s.toDouble(); power[k + SPAN] += p.toDouble(); count[k + SPAN]++
        slip += far - k; slips++
        return true
    }

    private val rated = DoubleArray(SPAN * 2 + 1)

    private fun look() {
        var best = -1
        var most = 0
        for (c in count) if (c > most) most = c
        if (most < ENOUGH) return
        // every distance is judged by how much was heard there
        for (k in rated.indices) {
            rated[k] = if (count[k] < maxOf(ENOUGH, most / 2) || power[k] <= 0.0) Double.NaN else score[k] / sqrt(power[k])
            if (!rated[k].isNaN() && (best < 0 || rated[k] > rated[best])) best = k
        }
        if (best < 0) return
        var sum = 0.0; var squares = 0.0; var n = 0; var second = -1e9
        for (k in rated.indices) if (!rated[k].isNaN() && abs(k - best) > 8) { val r = rated[k]; sum += r; squares += r * r; n++; if (r > second) second = r }
        if (n < 100) return
        val mean = sum / n
        val spread = sqrt((squares / n - mean * mean).coerceAtLeast(1e-9))
        if ((rated[best] - mean) / spread > CLEAR && (rated[best] - second) / spread > LEAD) {
            hits = if (hits > 0 && abs(best - lastBest) <= 1) hits + 1 else 1
            lastBest = best
            if (hits >= 3) {
                val later = (best - SPAN + slip / slips) * SoundMarks.STEP_MS
                clearScores()
                onFound(later)
            }
        } else hits = 0
    }

    companion object {
        /** Copies up to this far apart are found: 15 seconds. */
        const val SPAN = 750
        private const val REACH = SPAN * SoundMarks.STEP_MS + 40.0
        private const val KEEP = 1_700
        private const val ENOUGH = 60
        private const val CLEAR = 6.5
        private const val LEAD = 2.5
    }
}
