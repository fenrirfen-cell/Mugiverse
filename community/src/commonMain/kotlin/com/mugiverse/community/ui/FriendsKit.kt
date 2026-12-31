package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The pieces of the Friends page (owner-approved mockups, Dec 24). The Library has the same ones (MugiPageKit.kt), so both
// look alike: even tabs, big words, and cards in the person's color.

private val CardShape = RoundedCornerShape(20.dp)
private val GlassLine = Color(0x47A0DCF0)

/** The tabs: all the same width, the one you're on in a soft blue shape. */
@Composable
internal fun FriendsTabs(labels: List<String>, on: Int, badges: List<Int>, onSelect: (Int) -> Unit) {
    val skin = LocalFriendsSkin.current
    if (skin != null) {
        SkinTabs(skin, labels, on, badges, onSelect)
        return
    }
    val pill = CommunityGlass.Pill
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).height(48.dp).clip(pill).background(Color(0x12FFFFFF)).border(1.dp, GlassLine, pill).padding(4.dp)) {
        labels.forEachIndexed { i, label ->
            val here = i == on
            val n = badges.getOrElse(i) { 0 }
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(pill)
                    .then(if (here) Modifier.background(FriendsLook.Accent.copy(alpha = 0.18f)).border(1.dp, FriendsLook.Accent.copy(alpha = 0.6f), pill) else Modifier)
                    .clickable(role = Role.Tab) { onSelect(i) }.semantics { selected = here; contentDescription = if (n > 0) "$label, $n new" else label },
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    label, style = TextStyle(color = if (here) CommunityGlass.Text else FriendsLook.Muted, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                    maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 15.sp),
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = if (n > 0) 20.dp else 4.dp),
                )
                if (n > 0) Text(
                    if (n > 99) "99+" else "$n", color = FriendsLook.Ink, fontSize = 10.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).clip(CircleShape).background(FriendsLook.Accent).widthIn(min = 15.dp).padding(horizontal = 3.dp),
                )
            }
        }
    }
}

/** "Your friends" with blue words at the end. */
@Composable
internal fun FriendsPart(text: String, action: String? = null, onAction: () -> Unit = {}) {
    val skin = LocalFriendsSkin.current
    if (skin != null) {
        SkinPart(skin, text, action, onAction)
        return
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f).semantics { heading() })
        if (action != null) Box(Modifier.heightIn(min = 44.dp).clip(CommunityGlass.Pill).clickable(role = Role.Button, onClick = onAction).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(action, color = FriendsLook.Accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** A card with [tint] coming in from the left: a person's color. */
@Composable
internal fun TintCard(tint: Color, onClick: (() -> Unit)? = null, selected: Boolean = false, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(Color(0xCC14203A))
            .background(Brush.horizontalGradient(0f to tint.copy(alpha = 0.62f), 0.7f to Color(0x00141C34)))
            .border(if (selected) 2.dp else 1.dp, if (selected) FriendsLook.Accent else Color(0x29FFFFFF), CardShape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(start = 9.dp, end = 7.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = content,
    )
}

/** A quiet card for a choice ("Privacy", "Join with a code"). */
fun Modifier.glassCard(): Modifier = clip(CardShape).background(Color(0x12FFFFFF)).border(1.dp, Color(0x3DA0DCF0), CardShape)

/** A name and the line under it. */
@Composable
internal fun RowScope.CardWords(name: String, line: String?, dot: Color? = null, extra: String? = null) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(name, color = CommunityGlass.Text, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (line != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (dot != null) Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Text(line, color = Color(0xFFE3E9F1), fontSize = 15.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (extra != null) Text(extra, color = FriendsLook.Muted, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A colored square with a picture in it. */
@Composable
internal fun ColorTile(icon: ImageVector, color: Color, size: Dp = 46.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(13.dp)).background(color), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color(0xF2FFFFFF), modifier = Modifier.size(size * 0.5f))
    }
}

/** One big choice: a colored tile, its name, what it's for, and an arrow. */
@Composable
internal fun ChoiceCard(icon: ImageVector, color: Color, name: String, line: String?, onClick: () -> Unit, below: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().glassCard()) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(start = 11.dp, end = 10.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp),
        ) {
            ColorTile(icon, color)
            CardWords(name, line)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = FriendsLook.Muted)
        }
        below?.invoke()
    }
}

/** "Show" in a soft blue shape. */
@Composable
internal fun WordPill(text: String, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 44.dp).clip(CommunityGlass.Pill).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        Text(text, color = FriendsLook.Accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.clip(CommunityGlass.Pill).background(FriendsLook.Accent.copy(alpha = 0.16f)).padding(horizontal = 13.dp, vertical = 7.dp))
    }
}

/** A round button at the end of a card. */
@Composable
internal fun RoundGlassButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = description, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0x21FFFFFF)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, tint = CommunityGlass.Text, modifier = Modifier.size(21.dp))
        }
    }
}
