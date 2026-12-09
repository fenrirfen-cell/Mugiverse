package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Community's Liquid Glass tokens. Values match the app's Modern glass (MugiGlass in composeApp);
 * docs/COMMUNITY_HANDOFF.md lists the parity check. Cheap to draw: gradients and thin rims only,
 * no live blur, no per-frame effects.
 */
object CommunityGlass {
    val IceBlue = Color(0xFF7DD3FC)
    /** Text on ice blue (selected) surfaces: dark for contrast. */
    val OnIce = Color(0xFF0B1220)
    val Background = Color(0xFF0A0D14)
    val Text = Color(0xFFF2F5FA)
    val TextMuted = Color(0xFFAAB4C3)
    val Warning = Color(0xFFF2B35C)
    val Danger = Color(0xFFF07178)

    /** Smoked glass: chat bubbles, controls, menus, dialogs. */
    val Smoke = Brush.verticalGradient(listOf(Color(0xE61C2230), Color(0xE6141922)))
    /** Frosted glass: featured and discovery cards. */
    val Frost = Brush.verticalGradient(listOf(Color(0x66B7C6DA), Color(0x33738299)))
    /** Clear glass: avatars and artwork (rim only). */
    val ClearRim = Brush.linearGradient(listOf(Color(0x9EFFFFFF), Color(0x4D7DD3FC), Color(0x29FFFFFF), Color(0x61000000)))
    val Rim = Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x14FFFFFF)))

    val Card = RoundedCornerShape(18.dp)
    val Pill = RoundedCornerShape(50)
}

fun Modifier.smokedGlass(shape: Shape = CommunityGlass.Card): Modifier =
    this.clip(shape).background(CommunityGlass.Smoke).border(1.dp, CommunityGlass.Rim, shape)

fun Modifier.frostedGlass(shape: Shape = CommunityGlass.Card): Modifier =
    this.clip(shape).background(CommunityGlass.Frost).border(1.dp, CommunityGlass.Rim, shape)

fun Modifier.clearGlass(shape: Shape): Modifier = this.clip(shape).border(1.dp, CommunityGlass.ClearRim, shape)

/** Ice-blue pill when selected (dark text), smoked when not. 48dp minimum touch target. */
@Composable
fun GlassPill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val base = modifier.sizeIn(minHeight = 40.dp).clip(CommunityGlass.Pill)
    Box(
        (if (selected) base.background(CommunityGlass.IceBlue) else base.background(CommunityGlass.Smoke).border(1.dp, CommunityGlass.Rim, CommunityGlass.Pill))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) CommunityGlass.OnIce else CommunityGlass.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
fun GlassButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val color = when {
        !enabled -> Color(0x337DD3FC)
        danger -> CommunityGlass.Danger
        else -> CommunityGlass.IceBlue
    }
    Box(
        modifier.heightIn(min = 48.dp).clip(CommunityGlass.Pill).background(color).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = CommunityGlass.OnIce, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
}

/**
 * Preset anonymous avatar. Until the original artwork arrives, a neutral silhouette in clear
 * glass stands in; ids stay the same so art can be dropped in without data changes.
 */
@Composable
fun PresetAvatar(id: String, size: Dp = 40.dp, selected: Boolean = false) {
    val tint = presetTint(id)
    Box(
        Modifier.size(size).clip(CircleShape).background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.55f), Color(0xFF111622))))
            .border(if (selected) 2.dp else 1.dp, if (selected) Brush.linearGradient(listOf(CommunityGlass.IceBlue, CommunityGlass.IceBlue)) else CommunityGlass.ClearRim, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Person, contentDescription = null, tint = Color(0xCCFFFFFF), modifier = Modifier.size(size * 0.62f))
    }
}

private fun presetTint(id: String): Color {
    val palette = listOf(0xFF5B7DB1, 0xFF7A5BB1, 0xFFB15B7D, 0xFF5BB19A, 0xFFB1925B, 0xFF5B9FB1, 0xFF8FB15B, 0xFFB16E5B)
    return Color(palette[(id.hashCode() and 0x7fffffff) % palette.size])
}

@Composable
fun SectionTitle(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text, color = CommunityGlass.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(action, color = CommunityGlass.IceBlue, fontSize = 14.sp, modifier = Modifier.clip(CommunityGlass.Pill).clickable(onClick = onAction).padding(8.dp))
        }
    }
}

@Composable
fun Notice(text: String, warning: Boolean = false, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 6.dp).smokedGlass(RoundedCornerShape(14.dp)).padding(14.dp)) {
        Text(text, color = if (warning) CommunityGlass.Warning else CommunityGlass.TextMuted, fontSize = 14.sp)
    }
}
