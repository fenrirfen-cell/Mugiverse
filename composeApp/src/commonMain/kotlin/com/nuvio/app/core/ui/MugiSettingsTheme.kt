package com.nuvio.app.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** True inside settings pages drawn in the MugiVerse look (gold headings, gold edges). */
val LocalMugiSettingsLook = staticCompositionLocalOf { false }

/** MugiVerse colours for settings pages. */
object MugiSettingsColors {
    // Modern: graphite panels, plain borders and the world's accent; Voyage: navy with gold edges
    private val modern get() = com.nuvio.app.mugi.MugiAppStyle.modern
    private val world get() = if (com.nuvio.app.mugi.MugiAniMode.on.value) com.nuvio.app.mugi.MugiMode.ANI_DRAMA else com.nuvio.app.mugi.MugiMode.WATCH
    val Gold get() = if (modern) com.nuvio.app.mugi.MugiModern.Border else Color(0xFFD4AF65)
    val BrightGold get() = if (modern) com.nuvio.app.mugi.MugiModern.Text else Color(0xFFF2D592)
    val Ivory get() = if (modern) com.nuvio.app.mugi.MugiModern.Text else Color(0xFFF5E8D0)
    val Navy get() = if (modern) com.nuvio.app.mugi.MugiModern.Background else Color(0xFF06141E)
    val Panel get() = if (modern) com.nuvio.app.mugi.MugiModern.Surface else Color(0xFF0B1E2C)
    val PanelRaised get() = if (modern) com.nuvio.app.mugi.MugiModern.SurfaceHigh else Color(0xFF10283A)
    val Muted get() = if (modern) com.nuvio.app.mugi.MugiModern.Muted else Color(0xFFBFAE8E)
    val WatchRed get() = if (modern) world.accent else Color(0xFFC92D35)
}

/**
 * Settings in the MugiVerse look: navy panels with a subtle gold edge, gold headings, ivory text
 * and the Watch red for switches and highlights. Every setting is unchanged; only colours differ.
 * With the MugiVerse look turned off (Settings → MugiVerse look) the Fenrir theme is used as before.
 */
@Composable
fun MugiSettingsTheme(content: @Composable () -> Unit) {
    val mugi by com.nuvio.app.mugi.MugiStyle.enabled.collectAsState()
    if (!com.nuvio.app.mugi.MugiStyle.isAvailable || !mugi) {
        content()
        return
    }
    val c = MugiSettingsColors
    val base = MaterialTheme.nuvio
    val colors = base.colors.copy(
        background = c.Navy,
        backgroundAmoled = c.Navy,
        surface = c.Panel,
        surfaceElevated = c.PanelRaised,
        surfaceCard = c.Panel,
        surfaceSheet = c.Panel,
        surfaceDialog = c.Panel,
        surfacePopover = c.PanelRaised,
        textPrimary = c.Ivory,
        textSecondary = c.Ivory.copy(alpha = 0.82f),
        textMuted = c.Muted,
        accent = c.WatchRed,
        accentStrong = c.WatchRed,
        onAccent = c.Ivory,
        focusRing = c.Gold,
        borderSubtle = c.Gold.copy(alpha = 0.28f),
        borderDefault = c.Gold.copy(alpha = 0.42f),
        borderStrong = c.Gold.copy(alpha = 0.7f),
        borderFocus = c.Gold,
        borderSelected = c.Gold,
    )
    val scheme = MaterialTheme.colorScheme.copy(
        primary = c.WatchRed,
        onPrimary = c.Ivory,
        background = c.Navy,
        onBackground = c.Ivory,
        surface = c.Panel,
        onSurface = c.Ivory,
        surfaceVariant = c.PanelRaised,
        onSurfaceVariant = c.Muted,
        surfaceContainer = c.Panel,
        surfaceContainerHigh = c.PanelRaised,
        surfaceContainerHighest = c.PanelRaised,
        outline = c.Gold.copy(alpha = 0.42f),
        outlineVariant = c.Gold.copy(alpha = 0.28f),
    )
    CompositionLocalProvider(
        LocalNuvioThemeTokens provides base.copy(colors = colors),
        LocalMugiSettingsLook provides true,
    ) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
            content()
        }
    }
}
