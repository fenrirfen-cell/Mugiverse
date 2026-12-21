package com.nuvio.app.features.settings

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.LocalNuvioBottomNavigationOverlayPadding

/** Island height used before the bar has been measured (same fallback as the main tabs). */
internal val SettingsIslandFallbackHeight: Dp = 126.dp

/**
 * Space a settings list needs above the navigation bar inset so its last row clears the MugiVerse
 * island. [measuredBar] is the island's full measured height (navigation bar inset included, 0 while
 * not measured yet). Same formula as the main tabs' overlay padding.
 */
internal fun settingsIslandOverlayPadding(measuredBar: Dp, navInset: Dp): Dp =
    if (measuredBar > 0.dp) {
        // r736: the last row ends a comfortable gap above the island, not touching it (was 6 dp)
        (measuredBar - navInset + SettingsEndGap).coerceAtLeast(0.dp)
    } else {
        SettingsIslandFallbackHeight + SettingsEndGap
    }

/** Clear gap between the end of a settings list and the island (r736 handoff: end-of-list clearance). */
internal val SettingsEndGap: Dp = 28.dp

/**
 * Settings pages opened full screen (outside the main tabs) get no overlay padding from the tabs, so
 * their last row could end under the island. With MugiVerse on and no overlay padding provided, this
 * provides the island's height, which [com.nuvio.app.core.ui.nuvioSafeBottomPadding] (used by
 * NuvioScreen) adds to the list's bottom padding. Inside the main tabs it changes nothing.
 */
@Composable
internal fun ProvideSettingsIslandPadding(content: @Composable () -> Unit) {
    val current = LocalNuvioBottomNavigationOverlayPadding.current
    if (!com.nuvio.app.mugi.mugiOn() || current > 0.dp) {
        content()
        return
    }
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val measured = com.nuvio.app.mugi.MugiBarSpace.height.value
    CompositionLocalProvider(
        LocalNuvioBottomNavigationOverlayPadding provides settingsIslandOverlayPadding(measured, navInset),
        content = content,
    )
}
