package com.nuvio.app.features.home

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A row that isn't shown because it repeats [sameAs]. */
data class HiddenRow(val key: String, val title: String, val sameAs: String, val posters: List<String>)

/**
 * "Hide repeat rows" (owner, Dec 27: people get the option, and can undo it). On to begin with, as Home always did this.
 * [shownAnyway] are rows brought back one by one; they stay where they are (a pin would move them to the top).
 */
object RepeatRows {
    data class Saved(val on: Boolean = true, val told: Boolean = false, val shownAnyway: Map<String, String> = emptyMap())

    private val _on = MutableStateFlow(true)
    val on: StateFlow<Boolean> = _on.asStateFlow()

    /** Row key to its name. */
    private val _shownAnyway = MutableStateFlow<Map<String, String>>(emptyMap())
    val shownAnyway: StateFlow<Map<String, String>> = _shownAnyway.asStateFlow()

    /** The "rows hidden · Undo" message was seen once; it never comes back. */
    private val _told = MutableStateFlow(true)
    val told: StateFlow<Boolean> = _told.asStateFlow()

    /** What each page hides right now. */
    private val _hidden = MutableStateFlow<Map<String, List<HiddenRow>>>(emptyMap())
    val hidden: StateFlow<Map<String, List<HiddenRow>>> = _hidden.asStateFlow()

    private var save: ((Saved) -> Unit)? = null

    fun install(saved: Saved, save: (Saved) -> Unit) {
        this.save = save
        _on.value = saved.on
        _told.value = saved.told
        _shownAnyway.value = saved.shownAnyway
    }

    fun setOn(on: Boolean) { _on.value = on; _told.value = true; persist() }
    fun setTold() { if (!_told.value) { _told.value = true; persist() } }
    fun show(row: HiddenRow) { _shownAnyway.value += row.key to row.title; _told.value = true; persist() }
    fun hideAgain(key: String) { _shownAnyway.value -= key; persist() }

    fun report(page: String, rows: List<HiddenRow>) {
        if (_hidden.value[page].orEmpty() != rows) _hidden.value += page to rows
    }

    /** Every page's hidden rows, each once. */
    fun all(byPage: Map<String, List<HiddenRow>>): List<HiddenRow> = byPage.values.flatten().distinctBy { it.key }

    private fun persist() { save?.invoke(Saved(_on.value, _told.value, _shownAnyway.value)) }
}
