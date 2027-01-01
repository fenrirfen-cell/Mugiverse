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
/**
 * The owner's Ed25519 public key for signed Knowledge Base corrections (base64 of the raw 32 bytes). Empty = corrections
 * stay off. Generate the pair with scripts/kb_corrections_sign.py (the private key stays with the owner / KB CI secret).
 */
internal const val KB_CORRECTIONS_PUBLIC_KEY = ""

internal object AtlasExpansionWiring {
    fun install(app: Application, modes: ReadModeController) {
        // per MugiVerse profile (the owner keeps the original file): Atlas notes, plans, Radar choices and Reading Atlas
        // follows never mix between local profiles even when their Cinema profile ids are equal
        val prefs = app.getSharedPreferences(eu.kanade.tachiyomi.mugi.MugiProfileStore.scopedPrefsName(app, "mugi_atlas_x"), Context.MODE_PRIVATE)
        AtlasXStore.install(
            read = { k -> prefs.getString(k, null) },
            write = { k, v -> prefs.edit().putString(k, v).apply() },
        )
        // Cinema For You: saved rows per MugiVerse profile (and keyed by Cinema profile inside), so it opens instantly
        val forYou = app.getSharedPreferences(eu.kanade.tachiyomi.mugi.MugiProfileStore.scopedPrefsName(app, "mugi_foryou"), Context.MODE_PRIVATE)
        com.nuvio.app.readmode.FenrirForYou.install(
            read = { k -> forYou.getString(k, null) },
            write = { k, v -> forYou.edit().putString(k, v).apply() },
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
        // Shared Trackers (PDF p.17, ROUND 8b host wiring): the reader's trackers with their real status in the one
        // Cinema Trackers screen; sign-in opens the reader's own tracking settings (its login dialogs / OAuth); the
        // Library's Trackers entries open the shared screen on the Cinema side.
        com.nuvio.app.mugi.MugiTrackersRow.refreshReader = {
            com.nuvio.app.mugi.MugiTrackersRow.readerTrackers.value = runCatching {
                eu.kanade.presentation.more.settings.screen.MugiSharedTrackers.snapshot().associate {
                    it.id to com.nuvio.app.mugi.MugiTrackersRow.ReaderTracker(it.id, it.name, it.loggedIn, it.account)
                }
            }.getOrNull()
        }
        com.nuvio.app.mugi.MugiTrackersRow.readerSignIn = { _ ->
            modes.startFromCurrent(
                modes.readActivityIntent(app)
                    .setAction("eu.kanade.tachiyomi.TRACKERS")
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }
        eu.kanade.presentation.more.settings.screen.MugiSharedTrackers.openShared = {
            modes.openWatchFromCurrent()
            com.nuvio.app.mugi.MugiTrackersRow.open()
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
        // back to the Library after backing out of something it opened on the Cinema side
        com.nuvio.app.features.atlas.expansion.AtlasXHooks.returnToLibrary = { modes.openReadFromCurrentActivity() }
        EmbeddedHost.openWatchTitle = { activity, aniListId, malId, isMovie, title, cover ->
            // Back out of that details page returns to the Library (Reading Atlas stays where it was)
            AtlasXNav.openDetailsFromLibrary(com.nuvio.app.features.anidrama.atlasAniListPreview(aniListId, malId, isMovie, title, cover))
            modes.openWatch(activity)
        }
        // a book's page: how far you are in its anime, and playing the next episode
        fun parts(all: List<EmbeddedHost.AnimePart>) = all.map { com.nuvio.app.features.anidrama.MugiAnimeLink.Part(it.aniList, it.mal, it.title, it.cover, it.episodes) }
        fun cinemaProfile(): Int = com.nuvio.app.core.storage.MugiLocalProfileGate.localSlot ?: runCatching {
            org.json.JSONObject(app.getSharedPreferences("nuvio_profile_cache", Context.MODE_PRIVATE).getString("profile_payload", null).orEmpty()).optInt("activeProfileIndex", 1)
        }.getOrDefault(1)
        com.nuvio.app.features.anidrama.MugiAnimeLink.savedWatched = { app.getSharedPreferences("nuvio_watched", Context.MODE_PRIVATE).getString("watched_payload_${cinemaProfile()}", null) }
        com.nuvio.app.features.anidrama.MugiAnimeLink.savedProgress = { app.getSharedPreferences("nuvio_watch_progress", Context.MODE_PRIVATE).getString("watch_progress_payload_${cinemaProfile()}", null) }
        EmbeddedHost.animeProgress = { all ->
            com.nuvio.app.features.anidrama.MugiAnimeLink.progress(parts(all))?.let { r ->
                EmbeddedHost.AnimeProgress(
                    r.episodes.map { EmbeddedHost.AnimeEpisode(it.n, it.name, it.picture, it.story, it.date, it.watched, it.fraction, it.minutesLeft) },
                    r.touchedAt,
                )
            }
        }
        EmbeddedHost.playAnime = { activity, all, n ->
            com.nuvio.app.features.anidrama.MugiAnimeLink.open(parts(all), n)?.let { AtlasXNav.openDetailsFromLibrary(it) }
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
            // Atlas is hidden (AppFeaturePolicy.atlasEnabled = false): Library's Radar link just switches to Cinema
            if (com.nuvio.app.core.build.AppFeaturePolicy.atlasEnabled) AtlasXNav.openFromLibrary(com.nuvio.app.features.atlas.expansion.AtlasXScreen.Radar())
            modes.openWatch(activity)
        }
        // watch states: verified playback (this profile's playback progress) and streams found on request
        EmbeddedHost.verifiedPlayback = { ids -> com.nuvio.app.features.atlas.expansion.AtlasWatchStates.verified(ids) }
        EmbeddedHost.findStreams = { ids, isMovie ->
            com.nuvio.app.features.atlas.expansion.AtlasWatchStates.label(com.nuvio.app.features.atlas.expansion.AtlasWatchStates.findStreams(ids, isMovie))
        }
        // Complete Franchise from the Library (Story Paths): opens Cinema's franchise view for an AniList work
        EmbeddedHost.openFranchise = { activity, aniListId, title ->
            if (com.nuvio.app.core.build.AppFeaturePolicy.atlasEnabled) AtlasXNav.openFromLibrary(com.nuvio.app.features.atlas.expansion.AtlasXScreen.Franchise(
                com.nuvio.app.features.atlas.expansion.AtlasSeed(id = "anilist:$aniListId", type = "anime", name = title),
            ))
            modes.openWatch(activity)
        }
        // KB corrections: Ed25519 signature check by the system (Android 13+); older systems keep the overlay off
        com.nuvio.app.features.atlas.expansion.KbCorrections.publicKeyB64 = KB_CORRECTIONS_PUBLIC_KEY
        com.nuvio.app.features.atlas.expansion.KbCorrections.verifier = { data, sig, key ->
            if (android.os.Build.VERSION.SDK_INT < 33) false else runCatching {
                // X.509 SubjectPublicKeyInfo prefix for a raw 32-byte Ed25519 key
                val spki = byteArrayOf(0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00) + key
                val pk = java.security.KeyFactory.getInstance("Ed25519").generatePublic(java.security.spec.X509EncodedKeySpec(spki))
                java.security.Signature.getInstance("Ed25519").run { initVerify(pk); update(data); verify(sig) }
            }.getOrDefault(false)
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
