package com.mugiverse.community.share

import com.mugiverse.community.party.PartySocketOpener
import io.ktor.http.encodeURLPathPart
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Screen sharing in a private chat (owner-approved, Dec 21). The picture and sound go from phone to phone, encrypted;
// the server only introduces the phones to each other. Only the show in the app's own player is shared (Dec 25): never the
// screen, and never the microphone.

/** What the person picked before sharing. */
data class ShareChoice(val smooth: Boolean = true, val sound: Boolean = true)

/** Picture size and data limit for a choice (unit-tested): the longer side at most [longSide], even numbers only. */
data class ShareQuality(val longSide: Int, val fps: Int, val maxBitsPerSecond: Int) {
    fun fit(width: Int, height: Int): Pair<Int, Int> {
        val long = maxOf(width, height).coerceAtLeast(1)
        val scale = if (long > longSide) longSide.toDouble() / long else 1.0
        fun even(v: Int) = ((v * scale).toInt() / 2 * 2).coerceAtLeast(2)
        return even(width) to even(height)
    }

    companion object {
        /** One friend watching: full HD, about 2 GB an hour. */
        val Best = ShareQuality(1920, 30, 5_000_000)
        /** Two or three: each gets their own copy, so a bit smaller. About 1 GB an hour for each. */
        val Smooth = ShareQuality(1280, 30, 2_500_000)
        /** About 400 MB an hour. */
        val DataSaver = ShareQuality(854, 24, 800_000)
        fun of(choice: ShareChoice, watching: Int = 1) = if (!choice.smooth) DataSaver else if (watching <= 1) Best else Smooth
    }
}

/** The show you share: what the card in the chat and the notification say. */
data class ShareShow(val mediaKey: String?, val mediaType: String?, val title: String, val season: Int? = null, val episode: Int? = null)

/** One reaction over the show; [from] = who (public id), null = you. */
data class ShareReaction(val id: Long, val from: String?, val emoji: String)

/** Your own share, while it runs. */
data class MyShare(
    val roomId: String,
    /** The friend's (or the group's) name. */
    val with: String,
    val shareId: String,
    val startedAtMs: Long,
    val sound: Boolean,
    /** Members watching right now (public ids). */
    val watching: List<String> = emptyList(),
    /** Everyone's reactions of the last few seconds, newest last. */
    val reactions: List<ShareReaction> = emptyList(),
    /** A show is open and they see it; false while you're picking one. */
    val showing: Boolean = false,
)

/** The phone's side of screen sharing; the Android app plugs it in (null = not on this device). */
interface ScreenShareDevice {
    val mine: StateFlow<MyShare?>
    /**
     * Shares the shows you play in MugiVerse in [roomId], and nothing else on the phone. [title] is the chat's name.
     * [started] runs once it's on: play [show], or go and pick one.
     */
    fun start(roomId: String, title: String, choice: ShareChoice, show: ShareShow? = null, started: () -> Unit = {})
    fun stop()
    /** Your own reaction, for everyone watching. */
    fun react(emoji: String)
    /** Opens the watching screen for a friend's share (or brings its small window back). */
    fun watch(roomId: String, shareId: String, name: String)
}

@Serializable
data class IceServer(val urls: List<String>, val username: String? = null, val credential: String? = null)

@Serializable
data class ShareViewer(val conn: String, val id: String)

/** Everything the server sends on a share connection (one shape, told apart by [t]). */
@Serializable
data class ShareMessage(
    val t: String,
    val ice: List<IceServer> = emptyList(),
    val viewers: List<ShareViewer> = emptyList(),
    val host: Boolean = false,
    val on: Boolean = false,
    val conn: String? = null,
    val id: String? = null,
    val from: String? = null,
    val data: JsonObject? = null,
)

/**
 * One phone's connection to a share: passes connection messages, pings, and connects again by itself after a drop.
 * [onMessage] gets every message; [onGone] is called once when the share is over or can't be joined.
 */
class ShareLink(
    private val roomId: String,
    private val shareId: String,
    private val host: Boolean,
    private val opener: PartySocketOpener,
    /** Is the share still on? null when the server can't be reached. */
    private val stillOn: suspend () -> Boolean?,
    private val scope: CoroutineScope,
    private val onMessage: (ShareMessage) -> Unit,
    private val onGone: (Gone) -> Unit,
) {
    enum class Gone { Ended, Refused, OtherDevice }

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val out = Channel<String>(256)
    private var job: Job? = null

    fun start() {
        if (job == null) job = scope.launch { loop() }
    }

    fun stop() {
        job?.cancel()
    }

    /** To the person sharing, or from them to the viewer [to]. */
    fun send(to: String?, data: JsonObject) {
        out.trySend(buildJsonObject { put("t", "rtc"); if (to != null) put("to", to); put("data", data) }.toString())
    }

    private suspend fun loop() {
        val path = "/v1/rooms/${roomId.encodeURLPathPart()}/share/live?id=$shareId&host=${if (host) 1 else 0}"
        var failures = 0
        while (currentCoroutineContext().isActive) {
            var ended = false
            var code: Short? = null
            try {
                opener.open(path) {
                    val ws = this
                    // meant for the connection before this one
                    while (out.tryReceive().isSuccess) Unit
                    var heard = kotlin.time.TimeSource.Monotonic.markNow()
                    val sender = ws.launch { for (text in out) ws.send(text) }
                    val pinger = ws.launch {
                        while (isActive) {
                            ws.send("ping")
                            delay(20_000)
                            if (heard.elapsedNow().inWholeMilliseconds > 50_000) ws.cancel()
                        }
                    }
                    try {
                        for (frame in ws.incoming) {
                            heard = kotlin.time.TimeSource.Monotonic.markNow()
                            val text = (frame as? Frame.Text)?.readText() ?: continue
                            if (text == "pong") continue
                            val message = runCatching { json.decodeFromString(ShareMessage.serializer(), text) }.getOrNull() ?: continue
                            failures = 0
                            if (message.t == "ended") ended = true else onMessage(message)
                        }
                        code = withTimeoutOrNull(500) { ws.closeReason.await() }?.code
                    } finally {
                        sender.cancel()
                        pinger.cancel()
                    }
                }
            } catch (e: CancellationException) {
                if (!currentCoroutineContext().isActive) throw e
            } catch (_: Exception) {
                // dropped or refused: see below
            }
            if (ended) return onGone(Gone.Ended)
            // the same account opened it on another phone: that one keeps it
            if (code == 4002.toShort()) return onGone(Gone.OtherDevice)
            failures++
            val on = stillOn()
            if (on == false) return onGone(Gone.Ended)
            // the server answers but keeps saying no: the share is full
            if (on == true && failures >= 4) return onGone(Gone.Refused)
            delay(minOf(10_000L, 500L shl minOf(failures, 5)))
        }
    }
}

/** A film has a left and a right: without these words in the connection text the sound arrives as one (unit-tested). */
fun stereo(sdp: String): String {
    val opus = Regex("a=rtpmap:(\\d+) opus/48000/2", RegexOption.IGNORE_CASE).find(sdp)?.groupValues?.get(1) ?: return sdp
    val line = Regex("a=fmtp:$opus ([^\\r\\n]*)")
    val wanted = "stereo=1;sprop-stereo=1;maxaveragebitrate=128000"
    val old = line.find(sdp) ?: return sdp.replace(Regex("a=rtpmap:$opus [^\\r\\n]*")) { "${it.value}\r\na=fmtp:$opus $wanted" }
    if ("stereo=1" in old.value) return sdp
    return sdp.replace(old.value, "${old.value};$wanted")
}
