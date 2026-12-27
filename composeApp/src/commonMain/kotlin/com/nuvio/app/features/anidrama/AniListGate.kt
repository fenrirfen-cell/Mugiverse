package com.nuvio.app.features.anidrama

import com.nuvio.app.features.addons.httpRequestRaw
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Every request to AniList goes through here (Dec 27). AniList counts them per connection, whoever in the app asks, and
 * shuts the door for a minute after too many: Atlas could use up what the Anime page needed. Its guide says 30 a minute;
 * other apps see about 15.
 */
internal object AniListGate {
    private const val URL = "https://graphql.anilist.co"
    private val pace = AniListPace()

    /** It will be a while: better show what's saved. */
    fun busy(): Boolean = pace.waitFor(AniDramaTime.nowEpochMs(), background = false) > 2_000

    /** [background]: nobody is waiting for it, so it leaves room for what you tap. */
    suspend fun post(body: String, background: Boolean = false): String {
        var refused = 0
        while (true) {
            while (true) {
                val wait = pace.reserve(AniDramaTime.nowEpochMs(), background)
                if (wait <= 0) break
                delay(wait)
            }
            val answer = httpRequestRaw("POST", URL, mapOf("Accept" to "application/json", "Content-Type" to "application/json"), body)
            if (answer.status == 429) {
                val seconds = answer.headers.entries.firstOrNull { it.key.equals("Retry-After", ignoreCase = true) }?.value?.trim()?.toIntOrNull()
                pace.refused(AniDramaTime.nowEpochMs(), seconds)
                if (++refused < 2) continue
            }
            if (answer.status !in 200..299) error("AniList answered ${answer.status}")
            return answer.body
        }
    }
}

/** Who may ask when. No clock of its own, so it can be tested. */
internal class AniListPace(private val perMinute: Int = 14, private val keptForTaps: Int = 6) {
    private val lock = Mutex()
    // replaced as a whole, so it can be read without the lock
    private var sent: List<Long> = emptyList()
    private var closedUntil = 0L

    /** Milliseconds until the next one may go. */
    fun waitFor(now: Long, background: Boolean): Long {
        val recent = sent.filter { now - it < WINDOW }
        val room = if (background) perMinute - keptForTaps else perMinute
        val full = if (recent.size >= room) recent[recent.size - room] + WINDOW - now else 0L
        return maxOf(full, closedUntil - now, 0L)
    }

    /** 0 = go, and it's counted; else how long to wait before asking again. */
    suspend fun reserve(now: Long, background: Boolean): Long = lock.withLock {
        val wait = waitFor(now, background)
        if (wait <= 0) sent = sent.filter { now - it < WINDOW } + now
        wait
    }

    suspend fun refused(now: Long, seconds: Int?) = lock.withLock {
        closedUntil = maxOf(closedUntil, now + (seconds?.coerceIn(1, 120) ?: 60) * 1_000L)
    }

    private companion object { const val WINDOW = 61_000L }
}
