package com.nuvio.app.mugi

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
import nuvio.composeapp.generated.resources.mugi_chest_icon
import nuvio.composeapp.generated.resources.mugi_log_ship
import nuvio.composeapp.generated.resources.mugi_walnut_panel
import nuvio.composeapp.generated.resources.mugi_library_cabin
import nuvio.composeapp.generated.resources.mugi_logo
import nuvio.composeapp.generated.resources.mugi_logo_modern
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
                    // Final Modern order: Log · Assistant · Surprise · Alerts (same 24dp boxes, white)
        MugiHeaderTile("Log", narrow, compact = compact, onClick = { com.nuvio.app.voyage.VoyageNav.open(com.nuvio.app.voyage.VoyageScreen.LOG) }) {
            Icon(Icons.Outlined.MenuBook, null, tint = MugiModern.Text, modifier = Modifier.size(24.dp))
        }
        if (MugiAether.on && com.nuvio.app.readmode.ReadModeBridge.isAvailable) {
            MugiHeaderTile("Assistant", narrow, compact = compact, onClick = { com.nuvio.app.assistant.AssistantController.show() }) {
                Icon(MugiAether.AssistantIcon, null, tint = MugiModern.Text, modifier = Modifier.size(24.dp))
            }
        }
        MugiHeaderTile("Surprise", narrow, compact = compact, onClick = { com.nuvio.app.voyage.VoyageNav.open(com.nuvio.app.voyage.VoyageScreen.SURPRISE) }) {
            Icon(Icons.Outlined.CardGiftcard, null, tint = MugiModern.Text, modifier = Modifier.size(24.dp))
        }
        MugiBell(narrow, compact)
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
        val ink = if (mode == MugiMode.READ) Color.Black else Color.White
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
