package com.nuvio.app.features.shorts

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The lists VPNs use against pop-up ads and scam sites: HaGeZi's DNS blocklists (GPL-3.0, github.com/hagezi/dns-blocklists).
 * Fetched when Shorts is opened, kept on the phone and renewed every 3 days. Nothing about you or your sites is sent.
 * Without them (first moments, no connection) the short built-in list in [ShortsGuard] still works.
 */
internal object ShortsLists {
    private const val FROM = "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/wildcard/"
    /** File name to the fewest addresses a complete copy has. */
    private val lists = listOf("popupads-onlydomains.txt" to 10_000, "fake-onlydomains.txt" to 1_000)
    private const val FRESH_MS = 3L * 24 * 60 * 60 * 1000
    private const val RETRY_MS = 60L * 60 * 1000
    private const val MOST_BYTES = 12_000_000
    private val busy = AtomicBoolean(false)
    @Volatile private var tried = 0L

    fun prepare(context: Context) {
        val dir = File(context.applicationContext.filesDir, "shorts-lists")
        val now = System.currentTimeMillis()
        val old = lists.any { (name, _) -> File(dir, name).let { !it.exists() || now - it.lastModified() !in 0..FRESH_MS } } && now - tried !in 0..RETRY_MS
        if (!old && ShortsGuard.list != null) return
        if (!busy.compareAndSet(false, true)) return
        Thread({
            try {
                if (ShortsGuard.list == null) read(dir)
                if (old) {
                    tried = now
                    dir.mkdirs()
                    val changed = lists.map { (name, least) -> runCatching { fetch(File(dir, name), least) }.getOrDefault(false) }
                    if (changed.any { it }) read(dir)
                }
            } catch (_: Exception) {
                // the built-in list stays in use
            } finally {
                busy.set(false)
            }
        }, "shorts-lists").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    private fun read(dir: File) {
        val files = lists.map { File(dir, it.first) }.filter { it.exists() }
        if (files.isEmpty()) return
        val list = DomainList.of(files.asSequence().flatMap { it.readLines().asSequence() })
        if (list.size > 0) ShortsGuard.list = list
    }

    /** A half or wrong answer never replaces a good copy. */
    private fun fetch(to: File, least: Int): Boolean {
        val part = File(to.path + ".part")
        val c = URL(FROM + to.name).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            if (c.responseCode != 200) return false
            var total = 0
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(16_384)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        if (total > MOST_BYTES) return false
                        out.write(buffer, 0, n)
                    }
                }
            }
            if (part.useLines { DomainList.of(it).size } < least) return false
            return part.renameTo(to)
        } finally {
            c.disconnect()
            part.delete()
        }
    }
}
