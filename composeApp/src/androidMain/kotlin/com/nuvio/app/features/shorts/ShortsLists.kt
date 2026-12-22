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
    private val always = listOf("popupads-onlydomains.txt" to 10_000, "fake-onlydomains.txt" to 1_000)
    /** "Block all ads": HaGeZi's Multi PRO mini, made for phones and browsers. Only fetched while the switch is on. */
    private val allAds = "pro.mini-onlydomains.txt" to 20_000
    /** EasyList: which boxes on a page are ads (its own licence: GPL-3.0 or CC BY-SA 3.0). */
    private val hiding = "easylist.txt" to 5_000
    private const val FRESH_MS = 3L * 24 * 60 * 60 * 1000
    private const val RETRY_MS = 60L * 60 * 1000
    private const val MOST_BYTES = 12_000_000
    private val busy = AtomicBoolean(false)
    @Volatile private var tried = 0L
    @Volatile private var triedAll = false

    fun prepare(context: Context) {
        val dir = File(context.applicationContext.filesDir, "shorts-lists")
        val every = ShortsStore.state.value.blockAds
        val lists = if (every) always + allAds + hiding else always
        // switched on just now: don't wait for the next hour
        if (every && (!File(dir, allAds.first).exists() || !File(dir, hiding.first).exists()) && triedAll != every) tried = 0
        triedAll = every
        val now = System.currentTimeMillis()
        val old = lists.any { (name, _) -> File(dir, name).let { !it.exists() || now - it.lastModified() !in 0..FRESH_MS } } && now - tried !in 0..RETRY_MS
        val ready = ShortsGuard.list != null && (!every || (ShortsGuard.ads != null && ShortsGuard.hiding != null))
        if (!old && ready) return
        if (!busy.compareAndSet(false, true)) return
        Thread({
            try {
                if (!ready) read(dir, every)
                if (old) {
                    tried = now
                    dir.mkdirs()
                    val changed = lists.map { (name, least) -> runCatching { fetch(File(dir, name), least) }.getOrDefault(false) }
                    if (changed.any { it }) read(dir, every)
                }
            } catch (_: Exception) {
                // the built-in list stays in use
            } finally {
                busy.set(false)
            }
        }, "shorts-lists").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    private fun read(dir: File, every: Boolean) {
        load(dir, always.map { it.first })?.let { ShortsGuard.list = it }
        if (every) load(dir, listOf(allAds.first))?.let { ShortsGuard.ads = it }
        if (every) File(dir, hiding.first).takeIf { it.exists() }?.useLines { HidingRules.of(it) }?.takeIf { it.size > 0 }?.let { ShortsGuard.hiding = it }
    }

    private fun load(dir: File, names: List<String>): DomainList? {
        val files = names.map { File(dir, it) }.filter { it.exists() }
        if (files.isEmpty()) return null
        val readers = files.map { it.bufferedReader() }
        return try {
            DomainList.of(readers.asSequence().flatMap { it.lineSequence() }).takeIf { it.size > 0 }
        } finally {
            readers.forEach { it.close() }
        }
    }

    /** A half or wrong answer never replaces a good copy. */
    private fun fetch(to: File, least: Int): Boolean {
        val part = File(to.path + ".part")
        val c = URL(if (to.name == hiding.first) "https://easylist.to/easylist/" + to.name else FROM + to.name).openConnection() as HttpURLConnection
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
            val size = part.useLines { if (to.name == hiding.first) HidingRules.of(it).size else DomainList.of(it).size }
            if (size < least) return false
            return part.renameTo(to)
        } finally {
            c.disconnect()
            part.delete()
        }
    }
}
