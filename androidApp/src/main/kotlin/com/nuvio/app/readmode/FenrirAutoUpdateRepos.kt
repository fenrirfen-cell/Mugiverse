package com.nuvio.app.readmode

import android.content.Context

/**
 * MugiVerse plugin updates: the repositories whose plugins update by themselves during the daily check, per profile
 * and per kind ("aniyomi", "cloudstream"). Off for every repository until the user turns it on.
 */
internal class FenrirAutoUpdateRepos(private val app: Context, private val kind: String) {
    private fun prefs() = app.getSharedPreferences(
        eu.kanade.tachiyomi.mugi.MugiProfileStore.scopedPrefsName(app, "fenrir_plugin_updates"),
        Context.MODE_PRIVATE,
    )

    fun get(): Set<String> = prefs().getStringSet("auto_$kind", emptySet()).orEmpty()

    fun set(repo: String, on: Boolean) {
        val now = if (on) get() + repo else get() - repo
        prefs().edit().putStringSet("auto_$kind", now).apply()
    }
}
