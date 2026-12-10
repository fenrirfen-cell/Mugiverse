package com.nuvio.app.readmode

import android.app.Application
import android.content.Context
import android.content.Intent
import com.nuvio.app.features.atlas.expansion.AtlasXHooks
import com.nuvio.app.features.atlas.expansion.AtlasXNav
import com.nuvio.app.features.atlas.expansion.AtlasXStore
import eu.kanade.tachiyomi.EmbeddedHost

/**
 * Atlas expansion wiring: its small per-profile store (this device only) and the two hand-offs
 * between Cinema and Library. Neither hand-off reads the other side's data: "Find in Library" opens
 * the Library's own source search (its lock rules apply), and "Watch the adaptation" opens a Cinema
 * details page for a public AniList id.
 */
internal object AtlasExpansionWiring {
    fun install(app: Application, modes: ReadModeController) {
        // per MugiVerse profile (the owner keeps the original file): Atlas notes, plans, Radar choices and Reading Atlas
        // follows never mix between local profiles even when their Cinema profile ids are equal
        val prefs = app.getSharedPreferences(eu.kanade.tachiyomi.mugi.MugiProfileStore.scopedPrefsName(app, "mugi_atlas_x"), Context.MODE_PRIVATE)
        AtlasXStore.install(
            read = { k -> prefs.getString(k, null) },
            write = { k, v -> prefs.edit().putString(k, v).apply() },
        )
        // Knowledge Base: the accepted index (rollback protection); global, never per profile, no personal data
        val kb = app.getSharedPreferences("mugi_kb_cinema", Context.MODE_PRIVATE)
        com.nuvio.app.features.atlas.expansion.KnowledgeBase.install(
            read = { k -> kb.getString(k, null) },
            write = { k, v -> kb.edit().putString(k, v).apply() },
        )
        // the Knowledge Base copy shipped in the app (tsundoku assets/mugi_kb/v1, merged into this APK): offline from day one
        com.nuvio.app.features.atlas.expansion.KnowledgeBase.bundled = { name ->
            runCatching { app.assets.open("mugi_kb/v1/$name").bufferedReader().use { it.readText() } }.getOrNull()
        }
        AtlasXHooks.findInLibrary = { title ->
            modes.startFromCurrent(
                modes.readActivityIntent(app)
                    .setAction("eu.kanade.tachiyomi.SEARCH")
                    .putExtra("query", title)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }
        // same, with the work's exact public catalog ids: your identified copy opens directly, else the search
        AtlasXHooks.findInLibraryIds = { title, ids ->
            modes.startFromCurrent(
                modes.readActivityIntent(app)
                    .setAction("eu.kanade.tachiyomi.SEARCH")
                    .putExtra("query", title)
                    .putExtra("mugi_ids", ids.entries.joinToString(",") { "${it.key}:${it.value}" })
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }
        // Cinema assistant → Library's Reading Assistant (only the typed/spoken request is passed; switch on tap)
        com.nuvio.app.assistant.AssistantLibraryBridge.askLibrary = { query ->
            modes.startFromCurrent(
                modes.readActivityIntent(app)
                    .setAction("eu.kanade.tachiyomi.ASSISTANT")
                    .putExtra("query", query)
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }
        runCatching { OnDeviceCondenser.install(app) }
        EmbeddedHost.openWatchTitle = { activity, aniListId, malId, isMovie, title, cover ->
            AtlasXNav.pendingOpen.value = com.nuvio.app.features.anidrama.atlasAniListPreview(aniListId, malId, isMovie, title, cover)
            modes.openWatch(activity)
        }
        // Reading Atlas: can your add-ons play this anime? (released ≠ available)
        EmbeddedHost.watchAccess = { ids, isMovie -> com.nuvio.app.features.anidrama.atlasWatchAccess(ids, isMovie).label }
        // Reading Atlas 2.0: one following system — follows from the Library live in Release Radar (and its alerts)
        EmbeddedHost.followWork = { f, on ->
            val ref = f["ref"]
            if (ref != null) {
                AtlasXStore.update { d ->
                    d.copy(
                        readingFollows = if (on) d.readingFollows + (ref to AtlasXStore.ReadingFollow(
                            ref = ref, title = f["title"] ?: ref, cover = f["cover"], kind = f["kind"], status = f["status"],
                            dateText = f["dateText"], isAnime = f["isAnime"] == "true", isMovie = f["isMovie"] == "true",
                            malId = f["malId"]?.toIntOrNull(), followedAt = System.currentTimeMillis(),
                        )) else d.readingFollows - ref,
                    )
                }
                runCatching { com.nuvio.app.features.atlas.expansion.AtlasAlerts.publish() }
            }
        }
        EmbeddedHost.followedWorks = { AtlasXStore.data.value.readingFollows.keys }
        EmbeddedHost.openRadar = { activity ->
            AtlasXNav.open(com.nuvio.app.features.atlas.expansion.AtlasXScreen.Radar())
            modes.openWatch(activity)
        }
        // watch states: verified playback (this profile's playback progress) and streams found on request
        EmbeddedHost.verifiedPlayback = { ids -> com.nuvio.app.features.atlas.expansion.AtlasWatchStates.verified(ids) }
        EmbeddedHost.findStreams = { ids, isMovie ->
            com.nuvio.app.features.atlas.expansion.AtlasWatchStates.label(com.nuvio.app.features.atlas.expansion.AtlasWatchStates.findStreams(ids, isMovie))
        }
        // Reading Atlas: an anime AniList doesn't list, by its exact catalog ids (MyAnimeList / Kitsu / TMDB / IMDb)
        EmbeddedHost.openWatchIds = { activity, ids, isMovie, title, cover ->
            com.nuvio.app.features.anidrama.atlasCatalogPreview(ids, isMovie, title, cover)?.let { preview ->
                AtlasXNav.pendingOpen.value = preview
                modes.openWatch(activity)
            }
        }
    }
}
