package com.nuvio.app.mugi

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import coil3.compose.AsyncImage
import com.nuvio.app.core.auth.AuthStorage
import com.nuvio.app.features.addons.AddAddonResult
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.readmode.FenrirPlugins

/**
 * The three add-ons a brand-new person starts with (owner, Jan 2), so Home isn't empty: lists and subtitles only, no
 * video links. Only for an account made in this app just now that has no add-ons and no plugins. Signing in to an account
 * you already had, updating the app or removing an add-on never brings them in.
 */
object MugiStarterAddons {
    internal val urls = listOf(
        "https://v3-cinemeta.strem.io/manifest.json",
        "https://opensubtitles-v3.strem.io/manifest.json",
        "https://7a82163c306e-stremio-netflix-catalog-addon.baby-beamup.club/manifest.json",
    )
    private const val FLAG = "mugi_starter_addons_due"

    /** A new account was just made here, or "continue without an account" was picked. */
    fun newAccount() = AuthStorage.saveFlag(FLAG, true)

    /** Signed in to an account that was there already. */
    fun knownAccount() = AuthStorage.saveFlag(FLAG, false)

    /** Unit-tested. */
    internal fun wanted(due: Boolean, addons: Int, plugins: Int): Boolean = due && addons == 0 && plugins == 0

    private var running = false

    suspend fun addIfNew() {
        if (running || !AuthStorage.loadFlag(FLAG)) return
        running = true
        try {
            // an account's own list has to be read first
            if (!AddonRepository.awaitReadyForChanges(60_000)) return
            kotlinx.coroutines.delay(1_500)
            val plugins = FenrirPlugins.all.sumOf { it.state.value.installed.size }
            if (!wanted(AuthStorage.loadFlag(FLAG), AddonRepository.uiState.value.addons.size, plugins)) { knownAccount(); return }
            val added = urls.count { runCatching { AddonRepository.addAddon(it) }.getOrNull() is AddAddonResult.Success }
            // no internet: again the next time the app opens
            if (added > 0) knownAccount()
        } finally {
            running = false
        }
    }
}

/**
 * An add-on's or plugin's picture. The letter under it goes away once the picture is there (see-through logos showed it
 * behind them), and a wide logo is shown whole instead of its middle.
 */
@Composable
fun MugiSourceLogo(url: String?, letter: String, letterSize: TextUnit, letterColor: Color, weight: FontWeight = FontWeight.SemiBold) {
    var there by remember(url) { mutableStateOf(false) }
    var wide by remember(url) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (!there) Text(letter, color = letterColor, fontSize = letterSize, lineHeight = letterSize, fontWeight = weight, maxLines = 1)
        if (!url.isNullOrBlank()) AsyncImage(
            model = url, contentDescription = null, contentScale = if (wide) ContentScale.Fit else ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            onSuccess = { s ->
                val size = s.painter.intrinsicSize
                wide = size.width > 0f && size.height > 0f && size.width / size.height > 1.35f
                there = true
            },
        )
    }
}
