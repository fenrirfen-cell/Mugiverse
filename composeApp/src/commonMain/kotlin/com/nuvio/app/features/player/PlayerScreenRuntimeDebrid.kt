package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.debrid.DebridProviders
import com.nuvio.app.features.debrid.DebridTurnRules
import com.nuvio.app.features.debrid.DebridTurns

/** Debrid at home: while this plays, your other devices know its debrid service is in use. */
@Composable
internal fun PlayerScreenRuntime.BindDebridTurns() {
    val url = activeSourceUrl
    val service = activeStream?.takeIf { it.url == url || it.url == null }?.let(DebridTurns::serviceOf)
        ?: DebridTurnRules.fromText(activeStreamTitle) ?: DebridTurnRules.fromUrl(url)
    val addonId = activeProviderAddonId
    LaunchedEffect(url, service, addonId) {
        if (service == null || !url.startsWith("http", ignoreCase = true)) return@LaunchedEffect
        DebridTurns.hold(service, addonId) { device ->
            NuvioToastController.show("${DebridProviders.displayName(service)} is also playing on $device. That can get an account blocked.", 7_000)
        }
    }
}
