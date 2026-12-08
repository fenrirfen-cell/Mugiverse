package com.nuvio.app.features.atlas.expansion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

/** Settings rows (Modern, under Streaming services): bring back the Rediscover shelf or Media DNA. */
@Composable
fun AtlasExpansionSettings() {
    if (!com.nuvio.app.mugi.mugiModern()) return
    val x by AtlasXStore.data.collectAsState()
    ToggleRow("Rediscover shelf on Home", "Unfinished, saved-but-not-started and new-season picks from your history", !x.rediscoverShelfOff) {
        AtlasXStore.update { it.copy(rediscoverShelfOff = !it.rediscoverShelfOff) }
    }
    ToggleRow("Media DNA in Captain's Log", "Your local taste profile (nothing leaves this phone)", !x.dnaHidden) {
        AtlasXStore.update { it.copy(dnaHidden = !it.dnaHidden) }
    }
}
