package com.nuvio.app.mugi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.Edit

/**
 * Owner-only profile management: rename, colour, PIN, adult-only sources per profile, delete.
 * Opened from "Manage profiles" on the chooser or Profile → Privacy & Safety, always after the
 * owner PIN. If the profile in use changes its Safe Browse setting, the app restarts to apply it.
 */
@Composable
fun MugiManageProfilesDialog(activeId: String?, onChanged: () -> Unit, onDismiss: () -> Unit, onAdd: (() -> Unit)? = null, refresh: Int = 0) {
    var profiles by remember { mutableStateOf(MugiLocalProfiles.list?.invoke().orEmpty()) }
    // a profile added from here (Add profile row) shows up in the list
    androidx.compose.runtime.LaunchedEffect(refresh) { profiles = MugiLocalProfiles.list?.invoke().orEmpty() }
    var editing by remember { mutableStateOf<MugiLocalProfiles.Profile?>(null) }
    var pinFor by remember { mutableStateOf<MugiLocalProfiles.Profile?>(null) }
    var deleting by remember { mutableStateOf<MugiLocalProfiles.Profile?>(null) }
    var needsRestart by remember { mutableStateOf(false) }
    var removingOwnerPin by remember { mutableStateOf<MugiLocalProfiles.Profile?>(null) }
    var ownerAsks by remember { mutableStateOf(MugiLocalProfiles.ownerAsksToOpen?.invoke() ?: true) }
    val kidsExist = profiles.any { it.isKids }
    fun toggleOwnerAsks() {
        ownerAsks = !ownerAsks
        MugiLocalProfiles.setOwnerAsksToOpen?.invoke(ownerAsks)
    }

    fun reload() {
        profiles = MugiLocalProfiles.list?.invoke().orEmpty()
        onChanged()
    }

    val close: () -> Unit = {
        onDismiss()
        if (needsRestart) MugiLocalProfiles.restart?.invoke()
    }

    val modern = MugiLookChoice.isModern()
    if (modern) {
        val accent = MugiAccent.current()
        ProfileGlassPage("Manage profiles", onBack = close) {
            Column(Modifier.fillMaxWidth().profileGlass()) {
                profiles.forEachIndexed { i, p ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 14.dp).background(Color(0x1FFFFFFF)))
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Edit ${p.name}") { editing = p }.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ProfileAvatar(p.name, p.colorHex, 52.dp, picture = MugiProfilePictures.of(p.id, profiles))
                        ProfileRowSpacer()
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, maxLines = 1)
                            Text(
                                buildString {
                                    append(if (p.isOwner) "Owner" else if (p.isKids) "Kids" else "Profile")
                                    if (p.hasPin) append(" · PIN")
                                },
                                color = ProfileMuted, fontSize = 13.sp,
                            )
                        }
                        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Edit, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        ProfileRowSpacer(14.dp)
                        // the profile in use (display only)
                        Box(
                            Modifier.size(24.dp).clip(CircleShape).border(2.dp, if (p.id == activeId) accent else Color(0x66FFFFFF), CircleShape).padding(5.dp)
                                .clip(CircleShape).background(if (p.id == activeId) accent else Color.Transparent),
                        )
                    }
                }
                if (onAdd != null && profiles.size < 6) {
                    Box(Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 14.dp).background(Color(0x1FFFFFFF)))
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Add profile") { onAdd() }.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(52.dp).clip(CircleShape).border(1.5.dp, Color(0x66FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
                            Text("+", color = Color.White, fontSize = 26.sp)
                        }
                        ProfileRowSpacer()
                        Text("Add profile", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Text(
                "Kids profiles never show adult-only sources, add-ons, plugins, extensions or web pages. " +
                    "Sources can't always be checked reliably, so for Kids they're blocked rather than guessed.",
                color = ProfileMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp),
            )
            if (needsRestart) ProfileButton("Done (restarts)", onClick = close)
        }
    } else AlertDialog(
        onDismissRequest = close,
        title = { Text("Manage profiles") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                profiles.forEachIndexed { i, p ->
                    if (i > 0) Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(hexColor(p.colorHex)), contentAlignment = Alignment.Center) {
                            Text(p.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
                            Text(
                                buildString {
                                    append(if (p.isOwner) "Owner" else "Profile")
                                    if (p.hasPin) append(" · PIN")
                                    if (p.id == activeId) append(" · in use")
                                },
                                fontSize = 13.sp,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        SmallAction("Edit") { editing = p }
                        if (p.isOwner && p.hasPin) {
                            SmallAction("New recovery code") {
                                MugiLocalProfiles.createRecoveryCode?.invoke()?.let { MugiLocalProfiles.pendingRecoveryCode.value = it }
                            }
                        }
                        if (!p.isKids) SmallAction(if (p.hasPin) "Change PIN" else "Set PIN") { pinFor = p }
                        // a grown-up profile keeps its PIN while Kids use the phone; the owner always keeps one
                        if (p.hasPin && !p.isOwner && !(kidsExist && !p.isKids)) {
                            SmallAction("Remove PIN") { MugiLocalProfiles.setPin?.invoke(p.id, null); reload() }
                        }
                        if (MugiLocalProfiles.ownerAsksToOpen != null && p.isOwner && p.hasPin) {
                            SmallAction(if (ownerAsks) "PIN to open: On" else "PIN to open: Off") { toggleOwnerAsks(); reload() }
                        }
                        if (com.nuvio.app.mugi.MugiProfileUnlock.ownerMayRemovePin(p.isOwner, p.hasPin, kidsExist)) {
                            SmallAction("Remove PIN") { removingOwnerPin = p }
                        }
                        if (!p.isOwner && p.id != activeId) SmallAction("Delete") { deleting = p }
                    }
                    // the adult-content filter is off (every grown-up profile sees all its sources)
                    if (false && !p.isKids) {
                        val adult = MugiLocalProfiles.adultContent?.invoke(p.id) == true
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Adult-only sources", fontSize = 14.sp)
                                Text(if (adult) "Shown for ${p.name}" else "Hidden (family friendly)", fontSize = 12.sp)
                            }
                            Switch(
                                checked = adult,
                                onCheckedChange = { on ->
                                    MugiLocalProfiles.setAdultContent?.invoke(p.id, on)
                                    if (p.id == activeId) needsRestart = true
                                    reload()
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Kids profiles never show adult-only sources, add-ons, plugins, extensions or web pages. " +
                        "Sources can't always be checked reliably, so for Kids they're blocked rather than guessed.",
                    fontSize = 12.sp,
                )
            }
        },
        confirmButton = { TextButton(onClick = close, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (needsRestart) "Done (restarts)" else "Done") } },
    )

    removingOwnerPin?.let { p ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { removingOwnerPin = null },
            title = { Text("Remove the owner PIN?") },
            text = {
                Text(
                    "Anyone holding this phone could then open your profile, add or delete profiles and change these " +
                        "settings. You can set a PIN again any time. A Kids profile can't be added while your profile has no PIN.",
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    MugiLocalProfiles.setOwnerChoseNoPin?.invoke(true)
                    MugiLocalProfiles.setPin?.invoke(p.id, null)
                    removingOwnerPin = null
                    editing = null
                    reload()
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove PIN") }
            },
            dismissButton = { TextButton(onClick = { removingOwnerPin = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Keep PIN") } },
        )
    }

    editing?.takeIf { modern }?.let { p ->
        ProfileGlassPage("Edit profile", onBack = { editing = null }) {
            var name by remember(p.id) { mutableStateOf(p.name) }
            var color by remember(p.id) { mutableStateOf(p.colorHex) }
            var picture by remember(p.id) { mutableStateOf(MugiProfilePictures.of(p.id, profiles)) }
            ProfileAvatarHeader(name, color, picture)
            ProfileSectionLabel("Picture")
            ProfilePictureChoices(picture, color) { picture = it }
            ProfileSectionLabel("Profile name")
            ProfileNameField(name) { name = it }
            ProfileSectionLabel("Profile color")
            ProfileColorSwatches(color) { color = it }
            ProfileSectionLabel("PIN")
            Column(Modifier.fillMaxWidth().profileGlass().padding(horizontal = 12.dp)) {
                if (!p.isKids) ProfileQuietAction(if (p.hasPin) "Change PIN" else "Set PIN") { pinFor = p }
                if (p.hasPin && !p.isOwner && !(kidsExist && !p.isKids)) {
                    ProfileQuietAction("Remove PIN") { MugiLocalProfiles.setPin?.invoke(p.id, null); reload(); editing = profiles.firstOrNull { it.id == p.id } }
                }
                if (MugiLocalProfiles.ownerAsksToOpen != null && p.isOwner && p.hasPin) {
                    ProfileQuietAction(if (ownerAsks) "Ask for PIN when opening: On" else "Ask for PIN when opening: Off") { toggleOwnerAsks(); reload() }
                }
                if (com.nuvio.app.mugi.MugiProfileUnlock.ownerMayRemovePin(p.isOwner, p.hasPin, kidsExist)) {
                    ProfileQuietAction("Remove PIN") { removingOwnerPin = p }
                }
                if (p.isOwner && p.hasPin) ProfileQuietAction("New recovery code") {
                    MugiLocalProfiles.createRecoveryCode?.invoke()?.let { MugiLocalProfiles.pendingRecoveryCode.value = it }
                }
            }
            ProfileSpacer(20.dp)
            ProfileButton("Save changes", enabled = name.isNotBlank()) {
                MugiLocalProfiles.rename?.invoke(p.id, name, color)
                MugiProfilePictures.set(p.id, picture)
                editing = null
                reload()
            }
            if (!p.isOwner && p.id != activeId) ProfileButton("Delete profile", danger = true) { deleting = p }
        }
    }
    editing?.takeIf { !modern }?.let { p ->
        EditProfileDialog(
            profile = p,
            startPicture = MugiProfilePictures.of(p.id, profiles),
            onDismiss = { editing = null },
            onSave = { name, color, picture ->
                MugiLocalProfiles.rename?.invoke(p.id, name, color)
                MugiProfilePictures.set(p.id, picture)
                editing = null
                reload()
            },
        )
    }
    pinFor?.let { p ->
        NewPinDialog(
            title = "PIN for ${p.name}",
            message = if (p.isOwner) "The owner PIN protects your profile and every family control." else "Asked when someone opens ${p.name}.",
            onDismiss = { pinFor = null },
            onSet = { pin ->
                if (p.isOwner) MugiLocalProfiles.setOwnerPin(p.id, pin) else MugiLocalProfiles.setPin?.invoke(p.id, pin)
                pinFor = null
                reload()
                if (editing?.id == p.id) editing = profiles.firstOrNull { it.id == p.id }
            },
        )
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${p.name}?") },
            text = { Text("This removes the profile with its Watch and Read library, history and settings on this phone. It can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    MugiLocalProfiles.delete?.invoke(p.id)
                    deleting = null
                    if (editing?.id == p.id) editing = null
                    reload()
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Delete", color = Color(0xFFFF8A80)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(label, fontSize = 13.sp) }
}

@Composable
private fun EditProfileDialog(profile: MugiLocalProfiles.Profile, startPicture: String, onDismiss: () -> Unit, onSave: (String, String, String) -> Unit) {
    var picture by remember { mutableStateOf(startPicture) }
    var name by remember { mutableStateOf(profile.name) }
    var color by remember { mutableStateOf(profile.colorHex) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit profile") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(24) }, label = { Text("Name") }, singleLine = true)
                Spacer(Modifier.height(10.dp))
                ProfilePictureChoices(picture, color) { picture = it }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AvatarColors.forEach { hex ->
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(hexColor(hex))
                                .border(3.dp, if (hex.equals(color, ignoreCase = true)) Color.White else Color.Transparent, CircleShape)
                                .clickable(onClickLabel = "Colour") { color = hex },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onSave(name, color, picture) }, enabled = name.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp)) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") } },
    )
}

/**
 * Profile → Privacy & Safety → Safe Browse. Kids see that it's locked on. Everyone else sees this
 * profile's setting; changing anything needs the owner PIN.
 */
@Composable
fun MugiSafeBrowseSection(cardColor: Color, textColor: Color, secondaryColor: Color, accent: Color) {
    if (!MugiLocalProfiles.available) return
    val active = remember { MugiLocalProfiles.active() }
    var askPin by remember { mutableStateOf(false) }
    var settingOwnerPin by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf(false) }
    // re-read after every change: a remembered copy kept hasPin = false after the owner PIN was set, so the
    // section asked to "set an owner PIN first" again and again
    var refresh by remember { mutableStateOf(0) }
    val owner = remember(refresh) { MugiLocalProfiles.list?.invoke()?.firstOrNull { it.isOwner } }
    var adding by remember { mutableStateOf(false) }
    val kids = MugiLocalProfiles.isKids
    @Suppress("UNUSED_VARIABLE") val adult = active?.let { MugiLocalProfiles.adultContent?.invoke(it.id) } == true

    Column(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardColor)
            .border(1.dp, accent.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text("Profiles & PINs", color = textColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Add or remove profiles and change PINs (needs the owner PIN).",
            color = secondaryColor,
            fontSize = 13.sp,
        )
        if (!kids && owner != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Manage profiles",
                color = accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(role = Role.Button, onClickLabel = "Open family controls") {
                        if (owner.hasPin) askPin = true else settingOwnerPin = true
                    }
                    .padding(vertical = 12.dp),
            )
        }
    }

    if (askPin && owner != null) {
        PinDialog(
            title = "Owner PIN",
            onDismiss = { askPin = false },
            canRecover = true,
            onPin = { pin ->
                val ok = MugiLocalProfiles.checkPin?.invoke(owner.id, pin) == true
                if (ok) { askPin = false; managing = true }
                ok
            },
        )
    }
    if (settingOwnerPin && owner != null) {
        NewPinDialog(
            title = "Set an owner PIN first",
            message = "Family controls are protected by the owner PIN.",
            onDismiss = { settingOwnerPin = false },
            onSet = { pin ->
                MugiLocalProfiles.setOwnerPin(owner.id, pin)
                settingOwnerPin = false
                refresh++
                managing = true
            },
        )
    }
    if (managing) {
        MugiManageProfilesDialog(
            activeId = active?.id, onChanged = { refresh++ }, onDismiss = { managing = false; refresh++ },
            // the owner PIN was checked (or just set) to get here: Add profile is offered here too
            onAdd = if (MugiLocalProfiles.create != null) ({ adding = true }) else null,
            refresh = refresh,
        )
    }
    if (adding) {
        AddProfileDialog(
            profiles = MugiLocalProfiles.list?.invoke().orEmpty(),
            onDismiss = { adding = false },
            onAdd = { name, color, kids, pin, picture ->
                val id = MugiLocalProfiles.create?.invoke(name, color, kids)
                if (id != null) MugiProfilePictures.set(id, picture)
                if (id != null && !pin.isNullOrBlank()) MugiLocalProfiles.setPin?.invoke(id, pin)
                adding = false
                refresh++
            },
        )
    }
    // last, so the one-time recovery code shows above any page opened right after setting the PIN
    MugiRecoveryCodeHost()
}
