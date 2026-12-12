package com.nuvio.app.features.player

/**
 * How many player screens are open right now (normally 0 or 1). Read by the host app so background work in the
 * Library side (Companion processing) waits during playback. Only ever touched on the main thread.
 */
object PlayerPresence {
    var open: Int = 0
    val playing: Boolean get() = open > 0
}
