package com.nuvio.app.features.tube

import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.nuvio.app.mugi.MugiLocalProfiles

/**
 * Being signed in to YouTube in Tube's own web views (a test; owner's OK, Dec 24). You type your password on Google's page;
 * MugiVerse never reads it, and only looks whether a sign-in is there. Kept apart from Shorts and the Library, and
 * separate for each person. The web views say honestly what they are: if Google refuses them, there's no sign-in.
 */
internal object TubeAccount {
    private val apart: Boolean get() = runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)

    private fun name(): String = "tube-" + (MugiLocalProfiles.activeId?.invoke() ?: "me").filter { it.isLetterOrDigit() || it == '-' }.take(60)

    private fun cookies(): CookieManager = if (apart) ProfileStore.getInstance().getOrCreateProfile(name()).cookieManager else CookieManager.getInstance()

    /** Whose sign-in this is. */
    fun key(): String = name()

    /** Main thread only, before the page is used for anything else. YouTube's player sits inside a page of ours, so it needs [player] to know you. */
    fun use(view: WebView, player: Boolean) {
        if (apart) runCatching { WebViewCompat.setProfile(view, name()) }
        if (player && look()) runCatching { cookies().setAcceptThirdPartyCookies(view, true) }
    }

    /** Main thread only. */
    fun look(): Boolean {
        val on = runCatching { cookies().getCookie("https://www.youtube.com").orEmpty().split(';').any { it.trim().startsWith("LOGIN_INFO=") } }.getOrDefault(false)
        TubeBridge.signedIn.value = on
        return on
    }

    fun keep() { runCatching { cookies().flush() } }

    /** Main thread only. Takes the sign-in off this phone. */
    fun signOut() {
        runCatching {
            val cookies = cookies()
            if (apart) {
                // this store only holds Tube's own pages
                val storage = ProfileStore.getInstance().getOrCreateProfile(name()).webStorage
                storage.deleteAllData()
                cookies.removeAllCookies { cookies.flush(); look() }
                if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) WebStorageCompat.deleteBrowsingData(storage) { look() }
            } else {
                for (host in listOf("www.youtube.com", "m.youtube.com", "accounts.youtube.com", "accounts.google.com", "myaccount.google.com", "www.google.com")) {
                    val base = host.substringAfter('.')
                    cookies.getCookie("https://$host").orEmpty().split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.forEach { c ->
                        val gone = "$c=; Max-Age=0; Path=/; Secure"
                        cookies.setCookie("https://$host", gone)
                        cookies.setCookie("https://$host", "$gone; Domain=$host")
                        cookies.setCookie("https://$host", "$gone; Domain=$base")
                    }
                }
                cookies.flush()
                WebStorage.getInstance().deleteOrigin("https://www.youtube.com")
                WebStorage.getInstance().deleteOrigin("https://m.youtube.com")
            }
        }
        look()
    }
}
