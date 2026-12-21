package com.nuvio.app.features.atlas.expansion

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Where Atlas does its work. Screens start loads from Compose effects, which run on the main thread; network and disk
 * calls already switch away, but JSON decoding, graph building and list merging used to run right there (the
 * SpongeBob Story Memory ANR: 17 seasons of episode JSON plus a quadratic credit merge on the main thread).
 * Every Atlas load goes through [run]: background thread, a time limit (a slow provider can't hang a screen; the
 * caller shows its error/retry state), cancelled with the screen that started it.
 */
internal object AtlasWork {
    const val DEFAULT_TIMEOUT_MS = 30_000L

    suspend fun <T> run(timeoutMs: Long = DEFAULT_TIMEOUT_MS, block: suspend () -> T): T? =
        withTimeoutOrNull(timeoutMs) { withContext(Dispatchers.Default) { block() } }
}

/**
 * Page state that must survive a page being hidden while a details page is on top (scroll position, chosen view):
 * kept per page and name while the app runs, the 48 most recent only.
 */
internal object AtlasKept {
    private val values = object : LinkedHashMap<String, Any>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Any>?): Boolean = size > 160
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(page: Any, name: String, init: () -> T): T = synchronized(values) {
        values.getOrPut("$page|$name") { init() } as T
    }

    fun list(page: Any, name: String = "list"): androidx.compose.foundation.lazy.LazyListState =
        get(page, name) { androidx.compose.foundation.lazy.LazyListState() }

    /** A small value holder that survives (use as `var x by AtlasKept.value(page, "view") { 0 }`). */
    fun <T> value(page: Any, name: String, init: () -> T): androidx.compose.runtime.MutableState<T> =
        get(page, name) { androidx.compose.runtime.mutableStateOf(init()) }
}
