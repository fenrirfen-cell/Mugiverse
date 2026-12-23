package com.nuvio.app.mugi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/*
 * Modern profile pages (owner's four-screen reference): the same glass as Library / Cinema.
 * Layout and material only — every action below calls the existing profile functions.
 */

internal val ProfileGlassBg = Color(0xFF0F0A1A)
internal val ProfileMuted = Color(0xFFB9BEC9)
internal val ProfileDanger = Color(0xFFFF8A80)

internal fun Modifier.profileGlass(shape: Shape = RoundedCornerShape(18.dp)): Modifier =
    this.clip(shape).background(MugiGlass.Smoke).border(1.dp, MugiGlass.Edge, shape)

/** The existing avatar: the profile's colour with its initial; optional edit badge (decoration only). */
@Composable
internal fun ProfileAvatar(name: String, colorHex: String, size: Dp, ring: Color = Color.Transparent, badge: Boolean = false, picture: String? = null) {
    Box(Modifier.size(size)) {
        Box(
            Modifier.size(size).clip(CircleShape)
                .background(Brush.verticalGradient(listOf(hexColor(colorHex), hexColor(colorHex).copy(alpha = 0.78f))))
                // clear glass rim (same material as covers and posters); the in-use ring on top
                .mugiGlassCover(true, size / 2)
                .then(if (ring == Color.Transparent) Modifier else Modifier.border(2.5.dp, ring, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            if (picture != null) MugiProfilePicture(picture, colorHex, Modifier.fillMaxSize())
            else Text(name.take(1).uppercase().ifBlank { "?" }, color = Color.White, fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Bold)
        }
        if (badge) Box(
            Modifier.align(Alignment.BottomEnd).size(size * 0.3f).clip(CircleShape).background(MugiGlass.Panel).border(1.dp, MugiGlass.Edge, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Edit, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.16f)) }
    }
}

/** Full-screen glass page with the back arrow and a title (Manage / Add / Edit). */
@Composable
internal fun ProfileGlassPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(ProfileGlassBg).safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White) }
                    Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), content = content)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileColorSwatches(selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AvatarColors.forEach { hex ->
            val on = hex.equals(selected, ignoreCase = true)
            Box(
                Modifier.size(44.dp).clip(CircleShape).border(2.dp, if (on) Color.White else Color.Transparent, CircleShape).padding(4.dp)
                    .clip(CircleShape).background(hexColor(hex))
                    .clickable(role = Role.RadioButton, onClickLabel = "Colour") { onPick(hex) },
            )
        }
    }
}

@Composable
internal fun ProfileSectionLabel(text: String) {
    Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
}

@Composable
internal fun profileFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
    focusedBorderColor = MugiAccent.current(), unfocusedBorderColor = Color(0x40FFFFFF),
    focusedContainerColor = Color(0x14FFFFFF), unfocusedContainerColor = Color(0x14FFFFFF),
    focusedLabelColor = MugiAccent.current(), unfocusedLabelColor = ProfileMuted, cursorColor = MugiAccent.current(),
)

@Composable
internal fun ProfileNameField(name: String, onName: (String) -> Unit) {
    OutlinedTextField(
        value = name, onValueChange = { onName(it.take(24)) }, singleLine = true,
        placeholder = { Text("Profile name", color = ProfileMuted) },
        shape = RoundedCornerShape(14.dp), colors = profileFieldColors(), modifier = Modifier.fillMaxWidth(),
    )
}

/** Primary (accent) or quiet (glass / danger) full-width button. */
@Composable
internal fun ProfileButton(label: String, enabled: Boolean = true, danger: Boolean = false, primary: Boolean = true, onClick: () -> Unit) {
    val accent = MugiAccent.current()
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(vertical = 5.dp).clip(shape)
            .then(
                when {
                    danger -> Modifier.border(1.dp, ProfileDanger.copy(alpha = 0.7f), shape)
                    primary -> Modifier.background(if (enabled) accent else accent.copy(alpha = 0.35f))
                    else -> Modifier.profileGlass(shape)
                },
            )
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            color = when { danger -> ProfileDanger; primary -> Color(0xFF1A0A33); else -> Color.White },
            modifier = Modifier.padding(vertical = 14.dp),
        )
    }
}

/** Big avatar preview, centred, used by Add and Edit. */
@Composable
internal fun ProfileAvatarHeader(name: String, colorHex: String, picture: String? = null) {
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
        ProfileAvatar(name.ifBlank { "+" }, colorHex, 112.dp, badge = true, picture = picture)
    }
}

@Composable
internal fun ProfileQuietAction(label: String, color: Color = Color.White, onClick: () -> Unit) {
    Text(
        label, color = color, fontSize = 15.sp,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick).padding(horizontal = 4.dp, vertical = 14.dp),
    )
}

@Composable
internal fun ProfileSpacer(h: Dp = 8.dp) = Spacer(Modifier.height(h))

@Composable
internal fun ProfileRowSpacer(w: Dp = 12.dp) = Spacer(Modifier.width(w))
