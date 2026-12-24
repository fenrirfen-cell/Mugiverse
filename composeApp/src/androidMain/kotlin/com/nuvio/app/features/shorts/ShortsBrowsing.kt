package com.nuvio.app.features.shorts

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.nuvio.app.mugi.MugiLocalProfiles

/**
 * Shorts' own browsing data (cookies, sign-ins, saved pages), kept apart from the Library's web pages and separate for
 * each person. "Clear browsing data" in Shorts empties exactly this and never signs you out of a reading source.
 */
object ShortsBrowsing {
    private val apart: Boolean get() = runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)

    private fun name(): String = "shorts-" + (MugiLocalProfiles.activeId?.invoke() ?: "me").filter { it.isLetterOrDigit() || it == '-' }.take(60)

    /** Must run before the page is used for anything else. */
    fun use(view: WebView) {
        if (apart) runCatching { WebViewCompat.setProfile(view, name()) }
    }

    /** Main thread only. [done] says whether it worked. */
    fun clear(context: Context, done: (Boolean) -> Unit) {
        runCatching {
            ShortsTabs.forget()
            if (apart) {
                val p = ProfileStore.getInstance().getOrCreateProfile(name())
                empty(p.cookieManager, p.webStorage, done)
            } else {
                // older WebViews share one store with the Library, so only the cookies of your Shorts sites go
                val cookies = CookieManager.getInstance()
                ShortsStore.ensureLoaded()
                val pages = ShortsStore.state.value.let { s -> s.sites.map { it.url } + s.saved.map { it.url } + listOfNotNull(s.last?.url) }
                pages.mapNotNull(ShortsRules::hostOf).toSet().forEach { forget(it, cookies, WebStorage.getInstance()) }
                cookies.flush()
                WebView(context).apply { clearCache(true); destroy() }
                done(true)
            }
        }.onFailure { done(false) }
    }

    /** One site only: its cookies, sign-in and saved pages. Main thread only. [done] says whether it worked. */
    fun clearSite(url: String, done: (Boolean) -> Unit) {
        runCatching {
            val host = requireNotNull(ShortsRules.hostOf(url))
            ShortsTabs.forget(host)
            val profile = if (apart) ProfileStore.getInstance().getOrCreateProfile(name()) else null
            val cookies = profile?.cookieManager ?: CookieManager.getInstance()
            val storage = profile?.webStorage ?: WebStorage.getInstance()
            if (runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA) }.getOrDefault(false)) {
                WebStorageCompat.deleteBrowsingDataForSite(storage, ShortsRules.baseDomain(host)) { done(true) }
            } else {
                // older WebViews can't empty one site, so its cookies and storage go one by one
                ShortsStore.ensureLoaded()
                val pages = ShortsStore.state.value.let { s -> s.saved.map { it.url } + s.recent.map { it.url } + listOfNotNull(s.last?.url) }
                val hosts = pages.mapNotNull(ShortsRules::hostOf).filter { ShortsRules.sameSite(it, host) }.toSet() + host
                hosts.forEach { forget(it, cookies, storage) }
                cookies.flush()
                done(true)
            }
        }.onFailure { done(false) }
    }

    private fun forget(host: String, cookies: CookieManager, storage: WebStorage) {
        val base = ShortsRules.baseDomain(host)
        cookies.getCookie("https://$host").orEmpty().split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.forEach { c ->
            val gone = "$c=; Max-Age=0; Path=/; Secure"
            cookies.setCookie("https://$host", gone)
            cookies.setCookie("https://$host", "$gone; Domain=$host")
            cookies.setCookie("https://$host", "$gone; Domain=$base")
        }
        storage.deleteOrigin("https://$host")
    }

    private fun empty(cookies: CookieManager, storage: WebStorage, done: (Boolean) -> Unit) {
        val all = runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA) }.getOrDefault(false)
        storage.deleteAllData()
        cookies.removeAllCookies {
            cookies.flush()
            if (all) WebStorageCompat.deleteBrowsingData(storage) { done(true) } else done(true)
        }
    }
}
