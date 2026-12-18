package com.nuvio.app.readmode

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * MugiVerse plugin updates (Round 16 later round): CloudStream plugins and Aniyomi extensions.
 * - "Update all" in Settings → Sources and in each plugin list.
 * - A daily background check that notifies about new versions (on by default; [enabled]).
 * - Optional auto-update per repository the user trusts; Aniyomi extensions only when the new file has the same signer.
 * The Android app plugs in the storage and the background job ([onChange], [checkNow]).
 */
object FenrirPluginUpdates {
    /** Daily check + notification on/off. */
    val enabled = MutableStateFlow(true)
    /** Saves [enabled] and reschedules the background check (set by the Android app). */
    var onChange: (() -> Unit)? = null
    /** Runs the check right away in the background (set by the Android app). */
    var checkNow: (() -> Unit)? = null

    fun setEnabled(on: Boolean) {
        enabled.value = on
        onChange?.invoke()
    }

    /** What one daily check did. */
    data class Summary(val updated: List<String>, val waiting: List<String>, val failed: List<String>) {
        val isEmpty: Boolean get() = updated.isEmpty() && waiting.isEmpty() && failed.isEmpty()
    }

    /**
     * Pure (unit-tested): which [updates] update by themselves (their repository is in [autoRepos]) and which wait for
     * the user. A plugin whose repository is unknown always waits.
     */
    fun split(updates: List<FenrirPluginItem>, autoRepos: Set<String>): Pair<List<FenrirPluginItem>, List<FenrirPluginItem>> =
        updates.partition { p -> p.repoUrl?.let { it in autoRepos } == true }

    /** The daily check: refresh each kind's repositories, auto-update where allowed, report the rest. */
    suspend fun check(hosts: List<FenrirPluginHost> = FenrirPlugins.all): Summary {
        val updated = mutableListOf<String>()
        val waiting = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (host in hosts) {
            runCatching { host.refreshAndWait() }
            val (auto, manual) = split(host.updates, host.autoUpdateRepos())
            waiting += manual.map { it.name }
            for (p in auto) {
                val ok = runCatching { host.updateNow(p.id, automatic = true) }.getOrDefault(false)
                if (ok) updated += p.name else failed += p.name
            }
        }
        return Summary(updated, waiting, failed)
    }

    /** Pure (unit-tested): the notification's title and text, or null when there's nothing to say. */
    fun notificationText(s: Summary): Pair<String, String>? {
        if (s.isEmpty) return null
        val waitingAll = s.waiting + s.failed
        val title = when {
            waitingAll.isEmpty() -> if (s.updated.size == 1) "1 plugin updated" else "${s.updated.size} plugins updated"
            waitingAll.size == 1 -> "1 plugin update"
            else -> "${waitingAll.size} plugin updates"
        }
        val lines = buildList {
            if (waitingAll.isNotEmpty()) add(waitingAll.joinToString(", "))
            if (s.failed.isNotEmpty()) add("Couldn't update by itself: ${s.failed.joinToString(", ")}")
            if (s.updated.isNotEmpty() && waitingAll.isNotEmpty()) add("Updated by itself: ${s.updated.joinToString(", ")}")
            if (s.updated.isNotEmpty() && waitingAll.isEmpty()) add(s.updated.joinToString(", "))
        }
        return title to lines.joinToString("\n")
    }
}
