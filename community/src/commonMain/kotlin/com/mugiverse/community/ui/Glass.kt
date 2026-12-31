package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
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
    val skin = LocalFriendsSkin.current
    if (skin != null) {
        Box(
            modifier.heightIn(min = 40.dp).then(if (selected) Modifier.clip(CommunityGlass.Pill).background(skin.main) else skin.key(CommunityGlass.Pill))
                .clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) { Text(label, color = if (selected) skin.onMain else skin.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
        return
    }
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
    if (LocalFriendsSkin.current != null && !danger) {
        MainButton(label, modifier, enabled = enabled, onClick = onClick)
        return
    }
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

internal fun presetTint(id: String): Color {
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

// ------------------------------------------------------------------ Friends redesign (owner-approved mockup, Dec 21)
// "MugiVerse phone: Friends redesign": deep navy, ice-blue glass cards with a bright rim, gradient main buttons,
// soft pill buttons, small spaced section labels, one row pattern (icon tile · title + one line · one action).

object FriendsLook {
    // the Library's colors (owner-approved mockups, Dec 24): navy lit teal and violet, bright blue for what you tap
    val Page = Color(0xFF0B1324)
    val Accent = Color(0xFF19F4FF)
    val AccentSoft = Color(0xFFBFEFFF)
    val Muted = Color(0xFFB4C3D3)
    val Ink = Color(0xFF03203A)
    val Online = Color(0xFF4ADE80)
    val OnlineText = Color(0xFF86EFAC)
    val Divider = Color(0x12FFFFFF)
    val MainButton = Brush.verticalGradient(listOf(Color(0xFF19F4FF), Color(0xFF19F4FF)))
    val HeroFill = Brush.linearGradient(listOf(Color(0xFF144A5B), Color(0xFF23406A), Color(0xFF3B3670)))
    val HeroRim = Brush.linearGradient(listOf(Color(0x59A0DCF0), Color(0x40A0DCF0), Color(0x59A293FF)))
    val CardFill = Color(0x12FFFFFF)
    val CardRim = Color(0x3DA0DCF0)
    val TileFill = Brush.linearGradient(listOf(Color(0xFF1A4378), Color(0xFF0B1C36)))
    val TileRim = Color(0x4DA6EBFF)
    val RingOnline = Brush.linearGradient(listOf(Color(0xFFA6EBFF), Color(0xFF3F8CFF)))
    val Hero = RoundedCornerShape(20.dp)
    val Group = RoundedCornerShape(20.dp)
    val Tile = RoundedCornerShape(12.dp)
}

/** The page: the same navy as the Library, lit teal on the left and violet on the right. */
fun Modifier.friendsPage(): Modifier = this.background(FriendsLook.Page).drawBehind {
    fun glow(x: Float, y: Float, r: Float, c: Color) {
        val at = Offset(size.width * x, size.height * y)
        val radius = size.width * r
        drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), center = at, radius = radius), radius = radius, center = at)
    }
    val teal = Color(0xFF19F4FF)
    val violet = Color(0xFFA293FF)
    glow(-0.05f, 0.30f, 0.85f, teal.copy(alpha = 0.16f))
    glow(1.05f, 0.55f, 0.95f, violet.copy(alpha = 0.20f))
    glow(0.30f, 0.98f, 0.80f, teal.copy(alpha = 0.10f))
    glow(0.90f, 0.12f, 0.55f, violet.copy(alpha = 0.08f))
}

/** The highlighted card (friends list, chats list, an invitation). */
fun Modifier.heroCard(): Modifier = this.clip(FriendsLook.Hero).background(FriendsLook.HeroFill).border(1.dp, FriendsLook.HeroRim, FriendsLook.Hero)

/** A plain grouped card. */
fun Modifier.groupCard(): Modifier = this.clip(FriendsLook.Group).background(FriendsLook.CardFill).border(1.dp, FriendsLook.CardRim, FriendsLook.Group)

/** A soft dashed card for invitations and tips. */
fun Modifier.dashedCard(): Modifier = this.clip(FriendsLook.Group).background(Color(0x0A7FDBFF)).drawBehind {
    val stroke = 1.5.dp.toPx()
    drawRoundRect(
        color = Color(0x4D7FDBFF), cornerRadius = CornerRadius(24.dp.toPx()),
        topLeft = Offset(stroke / 2, stroke / 2), size = Size(size.width - stroke, size.height - stroke),
        style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
    )
}

/** Main action: ice-blue gradient pill with dark text. */
@Composable
fun MainButton(label: String, modifier: Modifier = Modifier, compact: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val skin = LocalFriendsSkin.current
    if (skin != null) {
        Box(
            modifier.heightIn(min = if (compact) 40.dp else 50.dp).clip(CommunityGlass.Pill).background(skin.main.copy(alpha = if (enabled) 1f else 0.45f))
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = if (compact) 17.dp else 20.dp),
            contentAlignment = Alignment.Center,
        ) { Text(label, color = skin.onMain, fontWeight = FontWeight.Bold, fontSize = if (compact) 14.5.sp else 16.sp, maxLines = 1) }
        return
    }
    Box(
        modifier.heightIn(min = if (compact) 38.dp else 48.dp).clip(CommunityGlass.Pill)
            .background(if (enabled) FriendsLook.MainButton else Brush.linearGradient(listOf(Color(0x337DD3FC), Color(0x337DD3FC))))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 16.dp else 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = FriendsLook.Ink, fontWeight = FontWeight.Bold, fontSize = if (compact) 14.sp else 15.sp, maxLines = 1)
    }
}

/** Secondary action: a soft ice-blue pill. */
@Composable
fun SoftButton(label: String, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    val skin = LocalFriendsSkin.current
    if (skin != null) {
        Box(
            modifier.heightIn(min = 40.dp).then(skin.key(CommunityGlass.Pill)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { Text(label, color = if (!danger) skin.ink else if (skin.light) Color(0xFFA3162A) else CommunityGlass.Danger, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1) }
        return
    }
    val color = if (danger) CommunityGlass.Danger else FriendsLook.AccentSoft
    Box(
        modifier.heightIn(min = 38.dp).clip(CommunityGlass.Pill).background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.32f), CommunityGlass.Pill)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = color, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
    }
}

/** Small spaced label above a group card ("SETTINGS & SHARING"). */
@Composable
fun GroupLabel(text: String) {
    Text(
        text.uppercase(), color = FriendsLook.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 6.dp, bottom = 2.dp),
    )
}

/** Icon tile at the start of a row. */
@Composable
fun IconTile(icon: ImageVector? = null, letter: String? = null, size: Dp = 38.dp) {
    Box(
        Modifier.size(size).clip(FriendsLook.Tile).background(FriendsLook.TileFill).border(1.dp, FriendsLook.TileRim, FriendsLook.Tile),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = FriendsLook.AccentSoft, modifier = Modifier.size(size * 0.5f))
        else Text(letter ?: "", color = CommunityGlass.Text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
    }
}

/** One row: tile · title + one line · one trailing action. */
@Composable
fun SettingRow(
    title: String,
    subtitle: String?,
    tile: @Composable () -> Unit,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 62.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        tile()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = CommunityGlass.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, color = FriendsLook.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        trailing()
    }
}

/** Thin inset divider between rows in a card. */
@Composable
fun RowDivider(start: Dp = 65.dp) {
    Box(Modifier.padding(start = start, end = 14.dp).fillMaxWidth().height(1.dp).background(FriendsLook.Divider))
}

/** A person's avatar: a bright ring and a green dot while they're active, dimmed otherwise. */
@Composable
fun FriendAvatar(avatar: String, active: Boolean, size: Dp = 52.dp, dimmed: Boolean = !active) {
    Box(Modifier.size(size)) {
        Box(
            Modifier.fillMaxSize().clip(CircleShape).background(if (!dimmed) FriendsLook.RingOnline else Brush.linearGradient(listOf(Color(0x24FFFFFF), Color(0x24FFFFFF))))
                .padding(2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.alpha(if (dimmed) 0.75f else 1f)) { PresetAvatar(avatar, size - 4.dp) }
        }
        if (active) {
            Box(Modifier.align(Alignment.BottomEnd).size(14.dp).clip(CircleShape).background(Color(0xFF0B1A33)).padding(2.5.dp).clip(CircleShape).background(FriendsLook.Online))
        }
    }
}
