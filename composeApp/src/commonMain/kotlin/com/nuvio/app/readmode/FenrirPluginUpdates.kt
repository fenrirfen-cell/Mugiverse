package com.nuvio.app.readmode

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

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

    /** "Update all" from Alerts: [done] of [total] handled so far; [failed] are the names that didn't update. */
    data class Progress(val done: Int, val total: Int, val failed: List<String>, val running: Boolean) {
        val title: String
            get() = when {
                running -> "Updating ${(done + 1).coerceAtMost(total)} of $total"
                failed.isEmpty() -> if (total == 1) "Plugin updated" else "All plugins updated"
                failed.size == 1 -> "Couldn't update ${failed[0]}"
                else -> "Couldn't update ${failed.size} plugins"
            }
        val hint: String
            get() = when {
                running -> "You can keep using the app"
                failed.isEmpty() -> "You're all caught up"
                failed.size == 1 -> "Tap to try again"
                else -> "${failed.joinToString(", ")} · tap to try again"
            }
    }

    private val _progress = MutableStateFlow<Progress?>(null)
    /** The last "Update all" from Alerts; null until one is started or after it was seen. */
    val progress: StateFlow<Progress?> = _progress
    // the app's own scope: closing the Alerts menu never stops an update halfway
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** One tap in Alerts (owner, Dec 21): updates every CloudStream plugin and Aniyomi extension, right there. */
    fun updateEverything() {
        if (_progress.value?.running == true) return
        _progress.value = Progress(0, FenrirPlugins.all.sumOf { it.updates.size }.coerceAtLeast(1), emptyList(), running = true)
        scope.launch { updateAll(FenrirPlugins.all) { _progress.value = it } }
    }

    /** Forgets a finished run, so Alerts goes back to normal. */
    fun seen() {
        if (_progress.value?.running == false) _progress.value = null
    }

    /** One after another; one that fails never stops the rest (unit-tested). */
    internal suspend fun updateAll(hosts: List<FenrirPluginHost>, report: (Progress) -> Unit) {
        val todo = hosts.flatMap { h -> h.updates.map { h to it } }
        val failed = mutableListOf<String>()
        report(Progress(0, todo.size, emptyList(), running = todo.isNotEmpty()))
        todo.forEachIndexed { i, (host, plugin) ->
            val ok = try {
                host.updateNow(plugin.id, automatic = false)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            // the first try can say no although the new version is in (it was already being updated)
            if (!ok && host.updates.any { it.id == plugin.id }) failed += plugin.name
            report(Progress(i + 1, todo.size, failed.toList(), running = i + 1 < todo.size))
        }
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
