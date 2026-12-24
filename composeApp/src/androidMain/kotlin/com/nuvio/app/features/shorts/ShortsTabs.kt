package com.nuvio.app.features.shorts

import android.app.ActivityManager
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/**
 * The pages behind the tabs (which tabs there are is in [ShortsData.tabs]). Open pages cost memory, so only as many stay
 * open as the phone can carry; the others remember their address and load again when you tap them. After Shorts is closed
 * they wait a few minutes. Main thread only.
 */
internal object ShortsTabs {
    private val live = LinkedHashMap<String, ShortsPage>()
    /** Closed to save memory: where they were, with the way back. */
    private val asleep = HashMap<String, Bundle>()
    private val main = Handler(Looper.getMainLooper())
    private val nap = Runnable { live.keys.toList().forEach(::sleep) }

    /** The page of [tab], loading if it has to. Throws when Android's WebView is missing. */
    fun page(screen: ShortsWatchActivity, tab: ShortTab): ShortsPage {
        main.removeCallbacks(nap)
        // tabs of somebody else on this phone, or closed ones
        val known = ShortsStore.state.value.tabs.map { it.id }.toSet() + tab.id
        (live.keys + asleep.keys).filterNot { it in known }.forEach(::close)
        val page = live[tab.id] ?: ShortsPage(screen, tab).also { p ->
            live[tab.id] = p
            val before = asleep.remove(tab.id)
            if (before == null || p.web.restoreState(before) == null) p.web.loadUrl(tab.url)
        }
        page.attach(screen)
        val used = ShortsStore.state.value.tabs.associate { it.id to it.used }
        live.keys.filter { it != tab.id }.sortedByDescending { used[it] ?: 0 }.drop(most(screen) - 1).forEach(::sleep)
        return page
    }

    private fun most(context: Context): Int {
        val m = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(m)
        val gb = m.totalMem / 1_073_741_824f
        return if (m.lowMemory || gb < 3.5f) 2 else if (gb < 5.5f) 3 else ShortsData.TABS
    }

    private fun sleep(id: String) {
        val p = live.remove(id) ?: return
        val state = Bundle()
        if (p.web.saveState(state) != null) asleep[id] = state
        p.destroy()
    }

    fun close(id: String) {
        live.remove(id)?.destroy()
        asleep.remove(id)
    }

    /** The phone runs low: only the one you're watching stays. */
    fun sleepOthers(id: String) = live.keys.filter { it != id }.forEach(::sleep)

    /** Shorts closes. The pages wait for you, still, for a few minutes. */
    fun leave(screen: ShortsWatchActivity) {
        live.values.forEach { it.detach(screen) }
        if (live.values.any { it.screen != null }) return
        main.removeCallbacks(nap)
        main.postDelayed(nap, 5 * 60_000L)
    }

    /** Browsing data is about to be cleared: pages of [host] (or all) must not keep any of it. */
    fun forget(host: String? = null) {
        val urls = ShortsStore.state.value.tabs.associate { it.id to it.url }
        (live.keys + asleep.keys).filter { host == null || ShortsRules.sameSite(ShortsRules.hostOf(urls[it].orEmpty()), host) }.forEach(::close)
    }

    fun crashed(page: ShortsPage) {
        if (page.gone) return
        val screen = page.screen
        live.remove(page.id)
        page.destroy()
        screen?.pageGone(page)
    }
}
