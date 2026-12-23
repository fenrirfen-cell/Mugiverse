package com.nuvio.app.features.shorts

import android.content.Context
import android.content.Intent
import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Connects Shorts to Android: opening a drama page inside MugiVerse, and the quick check before a site is added. */
object ShortsAndroid {
    /** [start] opens a screen from whatever is showing now. */
    fun install(context: Context, start: (Intent) -> Unit) {
        val app = context.applicationContext
        ShortsBridge.open = { url, site ->
            if (ShortsRules.checkLink(url) is ShortsRules.LinkCheck.Ok) {
                start(Intent(app, ShortsWatchActivity::class.java).putExtra(ShortsWatchActivity.URL, url).putExtra(ShortsWatchActivity.SITE, site))
            }
        }
        ShortsBridge.prepare = { ShortsLists.prepare(app) }
        ShortsBridge.clearBrowsing = { done -> ShortsBrowsing.clear(app, done) }
        ShortsBridge.clearSite = { url, done -> ShortsBrowsing.clearSite(url, done) }
        ShortsBridge.probe = { url -> withContext(Dispatchers.IO) { probe(url) } }
    }

    private fun probe(first: String): ShortsProbe {
        var url = first
        repeat(6) {
            // every step of a forward is checked, so a link can't be bounced to a phone or home-network address
            url = (ShortsRules.checkLink(url) as? ShortsRules.LinkCheck.Ok)?.url ?: return ShortsProbe(true, null, url)
            val c = URL(url).openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 12_000
                c.readTimeout = 12_000
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36")
                c.setRequestProperty("Accept", "text/html")
                val code = c.responseCode
                val next = c.getHeaderField("Location")
                if (code in 300..399 && next != null) {
                    url = URL(URL(url), next).toString()
                    return@repeat
                }
                // 401 / 403 / 429 / 503: the site is there but wants a real browser, which is what opens it later
                if (code in setOf(401, 403, 429, 503)) return ShortsProbe(true, null, url)
                if (code !in 200..299) return ShortsProbe(false, null, url)
                val html = c.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8_192)
                    while (out.size() < 160_000) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                    }
                    out.toString("UTF-8")
                }
                return ShortsProbe(true, siteName(html), url)
            } finally {
                c.disconnect()
            }
        }
        return ShortsProbe(false, null, url)
    }

    private val metaTag = Regex("<meta\\b[^>]*og:site_name[^>]*>", RegexOption.IGNORE_CASE)
    private val content = Regex("content\\s*=\\s*(?:\"([^\"]{1,80})\"|'([^']{1,80})')", RegexOption.IGNORE_CASE)

    /** The site's own name for itself, when it gives one. */
    private fun siteName(html: String): String? {
        val m = metaTag.find(html)?.value?.let { content.find(it) } ?: return null
        val raw = m.groupValues[1].ifEmpty { m.groupValues[2] }
        return Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().trim().take(40).takeIf { it.isNotEmpty() }
    }
}
