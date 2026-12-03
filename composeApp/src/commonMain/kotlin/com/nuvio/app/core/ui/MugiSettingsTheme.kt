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
    private val modern: Boolean get() = com.nuvio.app.mugi.MugiLookChoice.isModern()
    // Modern look: black and graphite with white text and neutral edges; Voyage: navy and gold
    val Gold: Color get() = if (modern) Color(0x40FFFFFF) else Color(0xFFD4AF65)
    val BrightGold: Color get() = if (modern) Color(0xFFF5F7FA) else Color(0xFFF2D592)
    val Ivory: Color get() = if (modern) Color(0xFFF5F7FA) else Color(0xFFF5E8D0)
    val Navy: Color get() = if (modern) Color(0xFF101114) else Color(0xFF06141E)
    val Panel: Color get() = if (modern) Color(0xFF191D23) else Color(0xFF0B1E2C)
    val PanelRaised: Color get() = if (modern) Color(0xFF22262D) else Color(0xFF10283A)
    val Muted: Color get() = if (modern) Color(0xFFB4BCC8) else Color(0xFFBFAE8E)
    val WatchRed = Color(0xFFC92D35)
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
