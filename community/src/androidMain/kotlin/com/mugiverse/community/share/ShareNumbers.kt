package com.mugiverse.community.share

import org.webrtc.RTCStatsReport

/** The test version shows how late the picture is. Turned off before a release. */
internal object ShareTest {
    const val NUMBERS = true
}

/** "0.31 s late", and where the time goes: on the way, waiting, and unpacking. */
internal class ShareNumbers {
    private var before = emptyMap<String, Double>()

    fun read(report: RTCStatsReport, clock: Long, trip: Long): String {
        val all = report.statsMap.values
        val picture = all.firstOrNull { it.type == "inbound-rtp" && it.members["kind"] == "video" }?.members.orEmpty()
        val sound = all.firstOrNull { it.type == "inbound-rtp" && it.members["kind"] == "audio" }?.members.orEmpty()
        fun Map<String, Any>.n(key: String) = (this[key] as? Number)?.toDouble()
        val now = mapOf(
            "wait" to (picture.n("jitterBufferDelay") ?: 0.0), "out" to (picture.n("jitterBufferEmittedCount") ?: 0.0), "dec" to (picture.n("totalDecodeTime") ?: 0.0), "frames" to (picture.n("framesDecoded") ?: 0.0),
            "bytes" to (picture.n("bytesReceived") ?: 0.0), "swait" to (sound.n("jitterBufferDelay") ?: 0.0), "sout" to (sound.n("jitterBufferEmittedCount") ?: 0.0), "at" to System.currentTimeMillis() / 1000.0,
        )
        val old = before
        before = now
        fun since(key: String) = now.getValue(key) - (old[key] ?: 0.0)
        fun ms(total: String, count: String) = if (since(count) > 0) (since(total) / since(count) * 1000).toInt().toString() else "–"
        // when the picture on this screen left the other phone, on its clock (counted from 1900)
        fun late(m: Map<String, Any>) = m.n("estimatedPlayoutTimestamp")?.let { System.currentTimeMillis() + clock - (it - 2_208_988_800_000.0) }?.takeIf { it in -1_000.0..60_000.0 }?.let { "%.2f s".format(it / 1000) } ?: "–"
        val mbit = if (old.isEmpty()) "–" else "%.1f".format(since("bytes") * 8 / 1_000_000 / since("at").coerceAtLeast(0.1))
        return "Picture ${late(picture)} late · sound ${late(sound)}\n" +
            "Way ${if (trip == Long.MAX_VALUE) "–" else "${trip / 2}"} · wait ${ms("wait", "out")} · unpack ${ms("dec", "frames")} · sound wait ${ms("swait", "sout")} ms\n" +
            "${picture.n("frameWidth")?.toInt() ?: "–"}x${picture.n("frameHeight")?.toInt() ?: "–"} · ${picture.n("framesPerSecond")?.toInt() ?: "–"} a second · $mbit Mbit"
    }
}
