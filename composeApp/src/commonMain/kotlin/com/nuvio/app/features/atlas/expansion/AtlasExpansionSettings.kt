package com.nuvio.app.features.atlas.expansion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

/** Settings rows (Modern, under Streaming services): bring back the Rediscover shelf or Media DNA. */
@Composable
fun AtlasExpansionSettings() {
    if (!com.nuvio.app.mugi.mugiOn()) return
    val x by AtlasXStore.data.collectAsState()
    ToggleRow("Rediscover shelf on Home", "Unfinished, saved-but-not-started and new-season picks from your history", !x.rediscoverShelfOff) {
        AtlasXStore.update { it.copy(rediscoverShelfOff = !it.rediscoverShelfOff) }
    }
    ToggleRow("Media DNA in Captain's Log", "Your local taste profile (nothing leaves this phone)", !x.dnaHidden) {
        AtlasXStore.update { it.copy(dnaHidden = !it.dnaHidden) }
    }
    ToggleRow(
        "On-device AI recaps", "Story Memory can condense revealed source summaries on this phone (Gemini Nano, if supported). Never adds facts; off by default.",
        x.aiCondense,
    ) { AtlasXStore.update { it.copy(aiCondense = !it.aiCondense) } }
    ToggleRow(
        "MangaUpdates notes in Story Bridge",
        "Looks up \"the anime covers chapters X–Y\" notes from MangaUpdates, one series at a time. Only the public series ID is sent, " +
            "but each request tells MangaUpdates which title you opened. Off by default; everything else uses the general data download shared by all users.",
        x.mangaUpdatesLookups,
    ) { AtlasXStore.update { it.copy(mangaUpdatesLookups = !it.mangaUpdatesLookups) } }
}
