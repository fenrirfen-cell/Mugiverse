package com.nuvio.app.features.home

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Loads rows in order, [window] at a time, starting the next as soon as one finishes (Dec 26: rows used to load in
 * groups of four, and one stuck add-on kept the next group from starting for up to a minute).
 *
 * - A row slower than [slowMs] gives its place to the next one, up to [maxActive] running at once.
 * - A finished row waits for the ones above it so the page doesn't jump, but not for the slow ones.
 *
 * [onReady] gets the rows that can be shown now, in order; every row is handed over exactly once.
 */
internal suspend fun <K, V> loadRowsRolling(
    requests: List<K>,
    window: Int,
    maxActive: Int,
    slowMs: Long,
    gatherMs: Long = 100,
    load: suspend (K) -> V,
    onReady: suspend (List<Pair<K, Result<V>>>) -> Unit,
) = coroutineScope {
    // Pair(index, result); a null result means "this one is slow"
    val events = Channel<Pair<Int, Result<V>?>>(Channel.UNLIMITED)
    val results = arrayOfNulls<Result<V>>(requests.size)
    val slow = BooleanArray(requests.size)
    val shown = BooleanArray(requests.size)
    var started = 0
    var finished = 0

    fun startMore() {
        while (started < requests.size) {
            val active = started - finished
            val quick = (0 until started).count { results[it] == null && !slow[it] }
            if (quick >= window || active >= maxActive) return
            val index = started++
            launch {
                val marker = launch {
                    delay(slowMs)
                    events.send(index to null)
                }
                val result = runCatching { load(requests[index]) }
                marker.cancel()
                events.send(index to result)
            }
        }
    }

    fun take(event: Pair<Int, Result<V>?>) {
        val (index, result) = event
        if (result == null) slow[index] = true else if (results[index] == null) {
            results[index] = result
            finished++
        }
    }

    startMore()
    var first = true
    while (finished < requests.size) {
        take(events.receive())
        startMore()
        // rows that finish close together are shown together
        if (!first && gatherMs > 0) delay(gatherMs)
        while (true) take(events.tryReceive().getOrNull() ?: break)
        startMore()
        val ready = buildList {
            for (index in 0 until started) {
                val result = results[index]
                if (result == null) {
                    if (slow[index]) continue else break
                }
                if (!shown[index]) {
                    shown[index] = true
                    add(requests[index] to result)
                }
            }
        }
        if (ready.isNotEmpty()) {
            first = false
            onReady(ready)
        }
    }
}
