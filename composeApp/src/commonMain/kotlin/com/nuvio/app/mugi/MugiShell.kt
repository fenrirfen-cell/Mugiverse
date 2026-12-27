package com.nuvio.app.mugi

import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.mugi_compass
import nuvio.composeapp.generated.resources.mugi_launcher_icon
import nuvio.composeapp.generated.resources.mugi_chest_icon
import nuvio.composeapp.generated.resources.mugi_log_ship
import nuvio.composeapp.generated.resources.mugi_walnut_panel
import nuvio.composeapp.generated.resources.mugi_library_cabin
import nuvio.composeapp.generated.resources.mugi_logo
import nuvio.composeapp.generated.resources.mugi_logo_modern
import nuvio.composeapp.generated.resources.mugi_intro_hat_modern
import nuvio.composeapp.generated.resources.mugi_intro_hat
import nuvio.composeapp.generated.resources.mugi_mode_anidrama
import nuvio.composeapp.generated.resources.mugi_mode_read
import nuvio.composeapp.generated.resources.mugi_mode_watch
import nuvio.composeapp.generated.resources.mugi_parchment
import nuvio.composeapp.generated.resources.mugi_reading_frame
import nuvio.composeapp.generated.resources.mugi_rope_frame
import nuvio.composeapp.generated.resources.mugi_shelf_row
import org.jetbrains.compose.resources.painterResource

/**
 * MugiVerse look (on by default in the Android app; Settings → "MugiVerse look" turns it off and
 * brings back the Fenrir style). Only the look changes; every screen and feature stays.
 */
object MugiStyle {
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    private var persist: ((Boolean) -> Unit)? = null
    var isAvailable: Boolean = false
        private set

    /** Set by the Android app: true when the phone's animations are turned off. */
    var systemReduceMotion: () -> Boolean = { false }

    /** True when motion should be skipped (the phone's setting or MugiVerse's Appearance & Motion). */
    fun reduceMotion(): Boolean = MugiMotion.reduceMotion()

    fun install(enabled: Boolean, persist: (Boolean) -> Unit) {
        this.persist = persist
        isAvailable = true
        _enabled.value = enabled
    }

    fun setEnabled(enabled: Boolean) {
        _enabled.value = enabled
        persist?.invoke(enabled)
    }
}

@Composable
fun rememberMugiArt(): MugiArt = MugiArt(
    logo = painterResource(if (MugiLookChoice.current.value == MugiLook.MODERN) Res.drawable.mugi_logo_modern else Res.drawable.mugi_logo),
    compass = painterResource(Res.drawable.mugi_compass),
    watch = painterResource(Res.drawable.mugi_mode_watch),
    aniDrama = painterResource(Res.drawable.mugi_mode_anidrama),
    read = painterResource(Res.drawable.mugi_mode_read),
    parchment = painterResource(Res.drawable.mugi_parchment),
    ropeFrame = painterResource(Res.drawable.mugi_rope_frame),
    readingFrame = painterResource(Res.drawable.mugi_reading_frame),
    libraryCabin = painterResource(Res.drawable.mugi_library_cabin),
    shelfRow = painterResource(Res.drawable.mugi_shelf_row),
)

/**
 * The header for Watch and Ani-Drama: the MugiVerse logo with the mode ribbon (tap it to choose
 * what Home shows, as the old wordmark did), then [trailing] and the bell (app updates live there now
 * that the header has no mode switch).
 */
@Composable
fun MugiTopBar(
    mode: MugiMode,
    art: MugiArt,
    modifier: Modifier = Modifier,
    onSourcePicked: () -> Unit = {},
    // kept for callers; the Movies / TV and category pickers now sit in their own row below
    trailing: @Composable RowScope.() -> Unit = {},
    onSettings: (() -> Unit)? = null,
) {
    if (MugiAppStyle.modern) {
        MugiModernHeader(mode, modifier, onSourcePicked, onSettings = onSettings)
        return
    }
    // One walnut header for every mode: logo + ribbon on the left, Log · Surprise · Alerts on the right.
    val panel = RoundedCornerShape(14.dp)
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier
            .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.displayCutout.only(androidx.compose.foundation.layout.WindowInsetsSides.Horizontal))
            .fillMaxWidth(),
    ) {
        // wide window: one row with Settings beside Alerts; otherwise two rows with a gear on top
        val compact = mugiHeaderCompact(maxWidth, 176.dp + 64.dp * 5 + 48.dp)
        MugiHeaderSpace.report(if (compact) 22.dp else 0.dp)
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(if (compact) 106.dp else 84.dp)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        val narrow = false
        Box(
            Modifier
                .matchParentSize()
                .clip(panel)
                .border(1.dp, Brush.verticalGradient(listOf(Color(0xFFF1CF7E), Color(0xFF8A6526))), panel),
        ) {
            Image(painterResource(Res.drawable.mugi_walnut_panel), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0x14FFFFFF), Color(0x33000000)))))
        }
        Row(
            Modifier.matchParentSize().padding(start = 6.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                val scale = (maxWidth / 176.dp).coerceIn(0.6f, 1f)
                Box(
                    Modifier.graphicsLayer {
                        scaleX = scale; scaleY = scale
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                    },
                ) {
                    // the logo opens the same source menu on Watch and Ani-Drama
                    com.nuvio.app.readmode.FenrirWordmarkSourceButton(onPicked = onSourcePicked, label = { _ -> MugiLogoWithRibbon(mode, art.logo, dropdown = true) })
                }
            }
            // the chosen Watch profile: tap to switch (the usual profile chooser), as in the Modern look
            if (MugiProfileSwitch.open != null) MugiProfileAvatar(mode, voyage = true)
            Box(Modifier.width(1.dp).height(40.dp).background(MugiPalette.Gold.copy(alpha = 0.45f)))
            Column(horizontalAlignment = Alignment.End) {
                if (compact && onSettings != null) MugiGear(voyage = true, onClick = onSettings)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp)) {
                    MugiHeaderTile("Log", narrow, compact = compact, onClick = { com.nuvio.app.voyage.VoyageNav.open(com.nuvio.app.voyage.VoyageScreen.LOG) }) {
                        Image(painterResource(Res.drawable.mugi_log_ship), null, Modifier.size(width = 38.dp, height = 30.dp), contentScale = ContentScale.Fit)
                    }
                    MugiHeaderTile("Surprise", narrow, compact = compact, onClick = { com.nuvio.app.voyage.VoyageNav.open(com.nuvio.app.voyage.VoyageScreen.SURPRISE) }) {
                        Image(painterResource(Res.drawable.mugi_chest_icon), null, Modifier.size(width = 38.dp, height = 30.dp), contentScale = ContentScale.Fit)
                    }
                    MugiBell(narrow, compact)
                    if (!compact && onSettings != null) {
                        MugiHeaderTile("Settings", narrow, onClick = onSettings) {
                            Icon(Icons.Outlined.Settings, null, tint = Color(0xFFE9BE5A), modifier = Modifier.size(28.dp))
                        }
                    }
                }
            }
        }
    }
    }
}

/**
 * The header's two-row (compact) layout: below 600dp of window width, or when the one-row header
 * wouldn't comfortably fit at this font size.
 */
@Composable
fun mugiHeaderCompact(width: androidx.compose.ui.unit.Dp, oneRowNeeds: androidx.compose.ui.unit.Dp): Boolean {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
    return !(width >= 600.dp && width >= oneRowNeeds * fontScale)
}

/** How much taller the two-row header is, so the content below it moves down to match. */
object MugiHeaderSpace {
    val extra = androidx.compose.runtime.mutableStateOf(0.dp)

    @Composable
    fun report(value: androidx.compose.ui.unit.Dp) {
        androidx.compose.runtime.SideEffect { if (extra.value != value) extra.value = value }
    }
}

/** Compact header: the Settings gear on its own, top right (Modern: clean; Voyage: antique brass). */
@Composable
fun MugiGear(voyage: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = "Settings", onClick = onClick)
            .semantics { contentDescription = "Settings" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.Settings, null, tint = if (voyage) Color(0xFFE9BE5A) else MugiModern.Text, modifier = Modifier.size(if (voyage) 26.dp else 24.dp))
    }
}

/** A brass-edged header button: icon with a small label (icon only on narrow screens). */
@Composable
fun MugiHeaderTile(
    label: String,
    narrow: Boolean,
    onClick: () -> Unit,
    badge: Boolean = false,
    compact: Boolean = false,
    width: androidx.compose.ui.unit.Dp? = null,
    icon: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(11.dp)
    if (MugiAppStyle.modern) {
        // Modern: a plain icon over a small label, no frame (width shared by the header so labels breathe)
        Box(
            Modifier
                .size(width = width ?: if (compact) 52.dp else if (narrow) 48.dp else 58.dp, height = if (compact) 48.dp else 56.dp)
                .clip(shape)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(if (compact) 20.dp else 24.dp), contentAlignment = Alignment.Center) { icon() }
                if (!narrow) Spacer(Modifier.height(3.dp))
                // design handoff (Aether): plain icons, no labels (the label stays as the button's accessible name)
                if (!narrow && !MugiAether.on) Text(label, color = MugiModern.Text, fontSize = if (compact) 10.sp else 12.sp, maxLines = 1, lineHeight = if (compact) 12.sp else 14.sp)
            }
            if (badge) Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 8.dp).size(8.dp).clip(CircleShape).background(MugiMode.WATCH.accent))
        }
        return
    }
    Box(
        Modifier
            .size(width = if (compact) 54.dp else if (narrow) 48.dp else 60.dp, height = if (compact) 48.dp else if (narrow) 56.dp else 64.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF3A2414), Color(0xFF1C110A))))
            .border(1.dp, Brush.verticalGradient(listOf(Color(0xFFF1CF7E), Color(0xFF7A5520))), shape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (compact) Box(Modifier.size(width = 30.dp, height = 22.dp), contentAlignment = Alignment.Center) { icon() } else icon()
            if (!narrow) {
                Text(label, color = MugiPalette.Ivory, fontFamily = MugiPlayfair, fontWeight = FontWeight.Bold, fontSize = if (compact) 10.sp else 12.sp, maxLines = 1, lineHeight = if (compact) 11.sp else 13.sp)
            }
        }
        if (badge) Box(Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 5.dp).size(8.dp).clip(CircleShape).background(Color(0xFFE44349)))
    }
}

/** What the Search tab in the bottom bar does: search the picked source if there is one, else Search. */
fun mugiSearch(onSearchTab: () -> Unit, inWatch: Boolean, onWatchHome: () -> Unit) {
    if (inWatch && com.nuvio.app.readmode.FenrirSourceHome.selected.value != null) {
        onWatchHome()
        com.nuvio.app.readmode.FenrirSourceHomeUi.searching.value = true
    } else {
        onSearchTab()
    }
}

@Composable
fun MugiLogoWithRibbon(mode: MugiMode, logo: Painter, dropdown: Boolean = false) {
    Box(Modifier.width(176.dp).height(70.dp)) {
        Image(logo, "MugiVerse", Modifier.width(172.dp).height(46.dp), contentScale = ContentScale.Fit)
        // the mode on a glossy pill under the logo (Watch crimson, Ani-Drama purple)
        val shape = RoundedCornerShape(50)
        Text(
            mode.title.uppercase() + if (dropdown) " ▾" else "",
            color = Color.White,
            fontFamily = MugiPlayfair,
            fontWeight = FontWeight.Bold,
            // sized so the longest mode ("ANI-DRAMA ▾") always fits under the logo
            fontSize = 13.sp,
            letterSpacing = 0.3.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = 14.dp, y = (-2).dp)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(mode.accent.copy(red = (mode.accent.red * 1.15f).coerceAtMost(1f)), mode.accent, mode.accent.copy(red = mode.accent.red * 0.6f, green = mode.accent.green * 0.6f, blue = mode.accent.blue * 0.6f))))
                .border(0.8.dp, Color(0x66FFE2A8), shape)
                .padding(horizontal = 12.dp, vertical = 2.dp),
        )
    }
}

/** Bell: a red dot when a new app version is ready; tap for Update (moved from the old mode pill). */
@Composable
private fun MugiBell(narrow: Boolean = false, compact: Boolean = false, width: androidx.compose.ui.unit.Dp? = null) {
    var open by remember { mutableStateOf(false) }
    // straight from the updater: the hook for the Library is set after this is first drawn, so it could be missed until
    // you went to another world and back
    val updater = com.nuvio.app.readmode.FenrirAppUpdates.controller.uiState.collectAsStateWithLifecycle().value
    // the cross only takes the red dot away: the version stays listed here, so "all caught up" is always true
    val update = updater.update
    // owner Dec 20: CloudStream plugin / Aniyomi extension updates show in Alerts too
    val pluginHosts = remember { com.nuvio.app.readmode.FenrirPlugins.all }
    val pluginStates = pluginHosts.map { it.state.collectAsStateWithLifecycle().value }
    val pluginUpdates = remember(pluginStates) { pluginHosts.sumOf { it.updates.size } }
    val updating by com.nuvio.app.readmode.FenrirPluginUpdates.progress.collectAsStateWithLifecycle()
    // back in the app after a while; and when you open Alerts, or your plugins just finished updating
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        com.nuvio.app.readmode.FenrirAppUpdates.onResume()
        onPauseOrDispose { }
    }
    val pluginsDone = updating?.running == false
    androidx.compose.runtime.LaunchedEffect(open, pluginsDone) {
        if (open) com.nuvio.app.readmode.FenrirAppUpdates.checkIfOld(if (pluginsDone) 60_000L else 3 * 60_000L)
    }
    Box {
        MugiHeaderTile("Alerts", narrow, compact = compact, width = width, onClick = { open = true }, badge = (update != null && updater.showDialog) || pluginUpdates > 0) {
            if (MugiAppStyle.modern) Icon(Icons.Outlined.Notifications, contentDescription = null, tint = MugiModern.Text, modifier = Modifier.size(24.dp))
            else Icon(Icons.Rounded.Notifications, contentDescription = null, tint = Color(0xFFF2C14E), modifier = Modifier.size(30.dp))
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false; com.nuvio.app.readmode.FenrirPluginUpdates.seen() },
            modifier = Modifier.width(240.dp).padding(horizontal = 6.dp),
            shape = RoundedCornerShape(18.dp),
            containerColor = if (MugiAppStyle.modern) MugiGlass.Panel else Color(0xFF0E1822),
            border = if (MugiAppStyle.modern) BorderStroke(1.dp, MugiGlass.Edge) else BorderStroke(1.dp, MugiPalette.Gold),
        ) {
            if (update != null) {
                val ready = updater.downloadedApkPath != null
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !updater.isDownloading) {
                            if (ready) {
                                open = false
                                com.nuvio.app.readmode.FenrirAppUpdates.controller.installDownloadedUpdate()
                            } else {
                                com.nuvio.app.readmode.FenrirAppUpdates.controller.downloadUpdate()
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Download, null, tint = MugiMode.WATCH.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                updater.errorMessage != null -> "Update failed · tap to retry"
                                updater.isDownloading -> "Downloading ${((updater.downloadProgress ?: 0f) * 100).toInt().coerceIn(0, 100)}%"
                                ready -> "Install update"
                                else -> "Update to ${update.tag.substringAfterLast("-")}"
                            },
                            color = MugiPalette.Ivory, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        )
                        Text(if (ready) "Ready to install" else "New version ready", color = MugiPalette.Muted, fontSize = 11.sp, maxLines = 1)
                    }
                    if (!updater.isDownloading && updater.showDialog) {
                        Text(
                            "✕", color = MugiPalette.Muted, fontSize = 13.sp,
                            modifier = Modifier.clip(CircleShape).clickable { open = false; com.nuvio.app.readmode.FenrirAppUpdates.controller.dismissDialog() }.padding(6.dp),
                        )
                    }
                }
            }
            // one tap updates everything here; it never leaves the page (owner, Dec 21)
            val run = updating
            if (pluginUpdates > 0 || run != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = run?.running != true && pluginUpdates > 0) { com.nuvio.app.readmode.FenrirPluginUpdates.updateEverything() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Download, null, tint = MugiMode.WATCH.accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            run?.title ?: if (pluginUpdates == 1) "1 plugin update" else "$pluginUpdates plugin updates",
                            color = MugiPalette.Ivory, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = if (run == null) 1 else 2,
                        )
                        // "all caught up" is only true when there's no new MugiVerse either
                        val pluginsFine = run != null && !run.running && run.failed.isEmpty()
                        Text(
                            when {
                                pluginsFine && update != null -> "MugiVerse has an update too, just above"
                                pluginsFine && updater.isChecking -> "Checking for a MugiVerse update"
                                pluginsFine && updater.checkFailed -> "Your plugins are fine. Couldn't check for a MugiVerse update"
                                else -> run?.hint ?: "Tap to update now"
                            },
                            color = MugiPalette.Muted, fontSize = 11.sp, maxLines = 3)
                    }
                }
            }
            if (update == null && pluginUpdates <= 0 && run == null) {
                Text(
                    if (updater.isChecking) "Checking for updates" else if (updater.checkFailed) "Couldn't check for updates. Try again in a moment" else "You're all caught up",
                    color = MugiPalette.Muted,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
            // Atlas expansion: Release Radar (followed franchises; same alerts, no second system).
            // Atlas is hidden for now (owner, Dec 13): the entry stays off until Atlas comes back.
            // TODO(lead): switch to AppFeaturePolicy.atlasEnabled once that flag is merged.
            if (com.nuvio.app.core.build.AppFeaturePolicy.atlasEnabled) com.nuvio.app.features.atlas.expansion.RadarAlertsRow { open = false }
        }
    }
}

/** Atlas entries in the shell (Release Radar row). Off while Atlas is hidden. */

/** An extra button in the compass menu (e.g. Assistant), shown above the three modes. */
class MugiMenuAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

class MugiNavItem(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
    val icon: ImageVector? = null,
    val painter: Painter? = null,
    /** Shows Friends' "something new" dot (the Profile tab, private beta builds only). */
    val friendsDot: Boolean = false,
)

/**
 * The bottom bar: the existing tabs split around the compass (2 left, the rest right). The
 * compass only opens the mode menu; while it's open the other tabs don't react.
 */
@Composable
fun MugiBottomBar(
    mode: MugiMode,
    art: MugiArt,
    items: List<MugiNavItem>,
    menuOpen: Boolean,
    onCompass: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val left = items.take(2)
    val right = items.drop(2)
    Box(
        modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(Modifier.widthIn(max = 520.dp).fillMaxWidth().height(86.dp), contentAlignment = Alignment.BottomCenter) {
            // Watch #06141E, Ani-Drama #110C19, Read #19120E
            val navColor = when (mode) {
                MugiMode.WATCH -> Color(0xF206141E)
                MugiMode.ANI_DRAMA -> Color(0xF2110C19)
                MugiMode.READ -> Color(0xF219120E)
            }
            MugiNavSurface(Modifier.height(74.dp), color = navColor) {
                left.forEach { MugiTab(it, mode, enabled = !menuOpen) }
                Spacer(Modifier.width(74.dp))
                right.forEach { MugiTab(it, mode, enabled = !menuOpen) }
            }
            MugiCompassButton(art, menuOpen, onCompass, Modifier.align(Alignment.TopCenter).size(74.dp))
        }
    }
}

@Composable
private fun RowScope.MugiTab(item: MugiNavItem, mode: MugiMode, enabled: Boolean) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val tint = if (item.selected) mode.accent else MugiPalette.Ivory.copy(alpha = 0.85f)
    Column(
        Modifier
            .weight(1f)
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, role = Role.Tab, onClickLabel = item.label, onClick = { MugiMotion.tap(haptic); item.onClick() }),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            item.icon != null -> Icon(item.icon, null, tint = tint, modifier = Modifier.size(24.dp))
            item.painter != null -> Icon(item.painter, null, tint = tint, modifier = Modifier.size(24.dp))
        }
        Text(item.label, color = tint, fontSize = 11.5.sp, fontFamily = MugiPlayfair, maxLines = 1)
    }
}

/**
 * The compass menu over the whole screen (dim, three medallions with lines, parchment labels).
 * [onPick] runs once for a different mode; Back, the compass or a tap outside closes it.
 */
@Composable
fun MugiModeMenu(
    mode: MugiMode,
    art: MugiArt,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onPick: (MugiMode) -> Unit,
    available: (MugiMode) -> Boolean = { true },
    extras: List<MugiMenuAction> = emptyList(),
) {
    MugiModeShell(
        mode = mode,
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        onModeChange = { if (available(it)) onPick(it) },
        art = art,
        extras = extras,
        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
        navigation = { _, _ -> },
        content = {},
    )
}


/**
 * Modern header: brand mark + wordmark with the world pill (opens the same source menu), then
 * Log · Surprise · Alerts as simple icons with labels. One compact row, never moves with scrolling.
 */
@Composable
fun MugiModernHeader(mode: MugiMode, modifier: Modifier = Modifier, onSourcePicked: () -> Unit = {}, more: (@Composable () -> Unit)? = null, onSettings: (() -> Unit)? = null) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier
            .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.displayCutout.only(androidx.compose.foundation.layout.WindowInsetsSides.Horizontal))
            .fillMaxWidth(),
    ) {
        // Approved compact header: logo + mode pill stacked left, Log · Surprise · Alerts right.
        // No avatar, gear or divider (Settings and Switch profile live under Profile).
        val compact = maxWidth < 360.dp
        // logo ≈ 140dp; the four tiles share the rest (never narrower than before, up to 76dp)
        // Friends (experimental, owner Dec 18: on the home screen of both sides) adds one tile while it's switched on
        val friendsOn by com.nuvio.app.friends.FriendsSwitch.enabled.collectAsState()
        val friends = friendsOn && com.nuvio.app.friends.FriendsBridge.available
        val tiles = if (friends) 5 else 4
        val tileW = if (MugiAether.on) 48.dp else if (compact) null else ((maxWidth - 24.dp - 150.dp) / tiles).coerceIn(if (friends) 50.dp else 58.dp, 76.dp)
        MugiHeaderSpace.report(0.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(76.dp)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val narrow = false
        Box(Modifier.weight(1f)) {
            if (MugiAether.on) {
                // design handoff p.4/p.6: the gold hat button opens the menu (Home, Sources…); the active source
                // shows under the header as "AniChan · CloudStream"
                com.nuvio.app.readmode.FenrirWordmarkSourceButton(onPicked = onSourcePicked, label = { _ -> MugiGoldHat() })
            } else {
                com.nuvio.app.readmode.FenrirWordmarkSourceButton(onPicked = onSourcePicked, label = { _ -> MugiModernBrand(mode, dropdown = true) })
            }
        }
        // Final Modern order: Log · Assistant · Surprise · Alerts (same 24dp boxes, white)
        MugiHeaderTile("Log", narrow, compact = compact, width = tileW, onClick = { com.nuvio.app.voyage.VoyageNav.open(com.nuvio.app.voyage.VoyageScreen.LOG) }) {
            // Captain's Log (stats): its own icon, so it never looks like another Library switch
            Icon(androidx.compose.material.icons.Icons.Outlined.Insights, null, tint = MugiModern.Text, modifier = Modifier.size(24.dp))
        }
        // design handoff p.4: Log · Surprise · Alerts (the Assistant stays in the compass menu)
        if (!MugiAether.on && com.nuvio.app.readmode.ReadModeBridge.isAvailable) {
            MugiHeaderTile("Assistant", narrow, compact = compact, width = tileW, onClick = { com.nuvio.app.assistant.AssistantController.show() }) {
                Icon(MugiAether.AssistantIcon, null, tint = MugiModern.Text, modifier = Modifier.size(24.dp))
            }
        }
        MugiHeaderTile("Surprise", narrow, compact = compact, width = tileW, onClick = { com.nuvio.app.voyage.VoyageNav.open(com.nuvio.app.voyage.VoyageScreen.SURPRISE) }) {
            Icon(Icons.Outlined.CardGiftcard, null, tint = MugiModern.Text, modifier = Modifier.size(24.dp))
        }
        if (friends) {
            val badge by com.nuvio.app.friends.FriendsBridge.badge.collectAsState()
            MugiHeaderTile("Friends", narrow, compact = compact, width = tileW, badge = badge.total > 0, onClick = {
                val opener = com.nuvio.app.friends.FriendsBridge.open
                if (opener != null) opener(com.nuvio.app.friends.FriendsEntry.Home)
                else com.nuvio.app.core.ui.NuvioToastController.show("Friends is still starting. Try again in a moment.")
            }) {
                Icon(androidx.compose.material.icons.Icons.Outlined.Groups, null, tint = MugiModern.Text, modifier = Modifier.size(24.dp))
            }
        }
        MugiBell(narrow, compact, width = tileW)
        more?.invoke()
    }
    }
}

/** Modern brand: a small ringed-planet mark, "MugiVerse", and the world pill under it. */
@Composable
fun MugiModernBrand(mode: MugiMode, dropdown: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        // the final straw-hat logo (Modern), never the planet mark
        Image(
            painterResource(Res.drawable.mugi_logo_modern),
            contentDescription = "MugiVerse",
            contentScale = ContentScale.Fit,
            modifier = Modifier.height(34.dp).aspectRatio(995f / 246f),
        )
        val ink = if (mode == MugiMode.READ || MugiAppStyle.modern) Color(0xFF1A0A33) else Color.White
        Row(
            Modifier
                .padding(start = 2.dp)
                .clip(RoundedCornerShape(50))
                .background(mode.accent)
                .padding(start = 18.dp, end = if (dropdown) 8.dp else 18.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(mode.title.uppercase(), color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp, maxLines = 1)
            if (dropdown) Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
        }
    }
}

/** The small brand mark: an orange planet with a ring (drawn, so it's crisp at any size). */
@Composable
fun MugiPlanetMark(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val r = size.minDimension * 0.30f
        val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2)
        drawCircle(Brush.linearGradient(listOf(Color(0xFFFFC24A), Color(0xFFE8562A)), start = c.copy(c.x - r, c.y - r), end = c.copy(c.x + r, c.y + r)), r, c)
        rotate(-18f, c) {
            drawOval(
                Color(0xFFFFD27A),
                topLeft = androidx.compose.ui.geometry.Offset(c.x - r * 1.65f, c.y - r * 0.42f),
                size = androidx.compose.ui.geometry.Size(r * 3.3f, r * 0.84f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = size.minDimension * 0.06f),
            )
        }
    }
}


/** Opens the existing profile chooser (set by the app gate). */
object MugiProfileSwitch {
    // observable, so the header shows the button as soon as the app gate provides it
    private val state = androidx.compose.runtime.mutableStateOf<(() -> Unit)?>(null)
    var open: (() -> Unit)?
        get() = state.value
        set(v) { state.value = v }
}

/** A small avatar with the profile's initial beside the logo. */
@Composable
fun MugiProfileAvatar(mode: MugiMode, voyage: Boolean = false) {
    val state by com.nuvio.app.features.profiles.ProfileRepository.state.collectAsState()
    // always shown (a plain "?" until the current profile is known), so switching is never hidden
    val profile = state.activeProfile
    val color = profile?.let { p -> runCatching { Color(("FF" + p.avatarColorHex.removePrefix("#")).toLong(16)) }.getOrNull() } ?: mode.accent
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .clickable(onClickLabel = "Switch profile" + (profile?.let { " (${it.name})" } ?: "")) { MugiProfileSwitch.open?.invoke() },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(if (voyage) 32.dp else 30.dp).clip(CircleShape).background(color)
                .border(if (voyage) 2.dp else 1.5.dp, if (voyage) MugiPalette.Gold else MugiModern.Text.copy(alpha = 0.8f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(profile?.name?.trim()?.take(1)?.uppercase()?.ifEmpty { "?" } ?: "?", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

/** The gold straw-hat emblem (design handoff p.4/p.6): the hat in a thin gold ring, 44 dp, opens the icon menu. */
@Composable
fun MugiGoldHat() {
    // the gold compass with the red-ribbon straw hat on top (handoff p.4/p.6), 52 dp so it reads at a glance
    Box(
        Modifier
            .size(52.dp)
            .semantics { contentDescription = "Menu: Home, Sources and Trackers" },
        contentAlignment = Alignment.Center,
    ) {
        // r734 handoff: the actual MugiVerse launcher icon artwork (androidApp ic_launcher_fenrir_round: straw hat over
        // the gold compass on its navy disc), not a cut-out redraw
        Image(painterResource(Res.drawable.mugi_launcher_icon), null, Modifier.size(48.dp).clip(CircleShape), contentScale = ContentScale.Fit)
    }
}
