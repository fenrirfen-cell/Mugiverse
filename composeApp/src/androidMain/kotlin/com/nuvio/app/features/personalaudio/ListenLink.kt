package com.nuvio.app.features.personalaudio

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.mugiverse.community.audio.TvClock
import com.mugiverse.community.audio.TvState
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The video the TV is playing. [local] = the TV plays it from itself (a torrent, a file): the phone can't open it. */
internal data class TvMedia(val url: String, val headers: Map<String, String>, val title: String, val mime: String?, val local: Boolean)

/**
 * The phone's connection to the TV over the home Wi-Fi: one line of JSON per message. The code on the TV is never sent;
 * the phone proves it knows it. Connects again by itself until [close]. Callbacks come on the main thread.
 */
internal class ListenLink(
    private val host: String,
    private val port: Int,
    private val code: String,
    private val name: String,
    private val clock: TvClock,
    private val on: Events,
) {
    interface Events {
        fun connected()
        fun media(media: TvMedia)
        fun state(state: TvState)
        fun dropped()
        /** Over for good: "code" = wrong code, "off" = turned off on the TV. */
        fun over(why: String)
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var closed = false
    @Volatile private var socket: Socket? = null

    fun start() {
        Thread({ loop() }, "mugi-listen").start()
    }

    fun close() {
        closed = true
        val s = socket
        Thread { runCatching { s?.close() } }.start()
    }

    private fun tell(block: () -> Unit) {
        main.post { if (!closed) block() }
    }

    private fun loop() {
        while (!closed) {
            val why = runCatching { once() }.getOrNull()
            if (closed) return
            if (why != null) {
                tell { on.over(why) }
                return
            }
            tell { on.dropped() }
            Thread.sleep(1_500)
        }
    }

    private fun once(): String? {
        Socket().use { s ->
            socket = s
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(host, port), 5_000)
            s.soTimeout = 8_000
            val input = BufferedInputStream(s.getInputStream())
            val out = s.getOutputStream()
            fun send(o: JSONObject) = synchronized(out) { out.write((o.toString() + "\n").toByteArray()); out.flush() }
            val hello = JSONObject(readLine(input) ?: return null)
            val mine = java.util.UUID.randomUUID().toString()
            send(JSONObject().put("t", "auth").put("nonce", mine).put("proof", proof(code, hello.getString("nonce"), mine)).put("name", name))
            main.post { clock.reset() }
            var pinger: Thread? = null
            try {
                while (!closed) {
                    val o = JSONObject(readLine(input) ?: return null)
                    val received = SystemClock.elapsedRealtime()
                    when (o.optString("t")) {
                        "ok" -> {
                            tell { on.connected() }
                            pinger = Thread {
                                runCatching {
                                    var n = 0
                                    while (!closed && !s.isClosed) {
                                        send(JSONObject().put("t", "ping").put("sent", SystemClock.elapsedRealtime()))
                                        // a few quick ones first, for a good clock right away
                                        Thread.sleep(if (n++ < 10) 80 else 1_000)
                                    }
                                }
                            }.also { it.isDaemon = true; it.start() }
                        }
                        "no", "off" -> return if (o.optString("t") == "no") "code" else "off"
                        "pong" -> main.post { clock.add(o.getLong("sent"), o.getLong("at"), received) }
                        "s" -> {
                            val state = TvState(o.getLong("p"), o.getLong("at"), o.getBoolean("on"), o.optDouble("v", 1.0).toFloat())
                            tell { on.state(state) }
                        }
                        "media" -> {
                            val h = o.optJSONObject("headers")
                            val headers = if (h == null) emptyMap() else h.keys().asSequence().toList().associateWith { h.getString(it) }
                            val media = TvMedia(o.optString("url"), headers, o.optString("title"), o.optString("mime").ifBlank { null }, o.optBoolean("local"))
                            tell { on.media(media) }
                        }
                    }
                }
            } finally {
                pinger?.interrupt()
            }
        }
        return null
    }

    companion object {
        const val SERVICE = "_mugilisten._tcp."

        /** The same on the TV (`MugiListenHost`). */
        fun proof(code: String, tvNonce: String, phoneNonce: String): String =
            Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(code.toByteArray(), "HmacSHA256")) }
                .doFinal("$tvNonce|$phoneNonce".toByteArray()).joinToString("") { "%02x".format(it) }

        fun readLine(input: InputStream, most: Int = 64 * 1024): String? {
            val line = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b < 0) return null
                if (b == '\n'.code) return line.toString("UTF-8")
                line.write(b)
                if (line.size() > most) return null
            }
        }
    }
}
