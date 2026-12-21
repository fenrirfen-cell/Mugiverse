package com.nuvio.app.mugi

import androidx.compose.runtime.mutableStateOf

/**
 * Where the app opens from the home-screen icon: the last side used (default), Cinema, or Library.
 * Library always opens through its own lock (the door first when it's locked); the Secret Library
 * is never opened on start. Saved by the Android app (the launch redirect reads the same value).
 */
object MugiStartup {
    enum class Start(val id: String, val title: String) { LAST("last", "Last used"), CINEMA("cinema", "Cinema"), LIBRARY("library", "Library") }

    private val state = mutableStateOf(Start.LAST)
    private var persist: ((String) -> Unit)? = null

    val value: Start get() = state.value

    fun install(saved: String?, persist: (String) -> Unit) {
        this.persist = persist
        state.value = Start.entries.firstOrNull { it.id == saved } ?: Start.LAST
    }

    fun set(start: Start) {
        state.value = start
        persist?.invoke(start.id)
    }
}
