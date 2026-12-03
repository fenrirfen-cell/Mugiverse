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

/**
 * Owner-only profile management: rename, colour, PIN, adult-only sources per profile, delete.
 * Opened from "Manage profiles" on the chooser or Profile → Privacy & Safety, always after the
 * owner PIN. If the profile in use changes its Safe Browse setting, the app restarts to apply it.
 */
@Composable
fun MugiManageProfilesDialog(activeId: String?, onChanged: () -> Unit, onDismiss: () -> Unit) {
    var profiles by remember { mutableStateOf(MugiLocalProfiles.list?.invoke().orEmpty()) }
    var editing by remember { mutableStateOf<MugiLocalProfiles.Profile?>(null) }
    var pinFor by remember { mutableStateOf<MugiLocalProfiles.Profile?>(null) }
    var deleting by remember { mutableStateOf<MugiLocalProfiles.Profile?>(null) }
    var needsRestart by remember { mutableStateOf(false) }
    val kidsExist = profiles.any { it.isKids }

    fun reload() {
        profiles = MugiLocalProfiles.list?.invoke().orEmpty()
        onChanged()
    }

    val close: () -> Unit = {
        onDismiss()
        if (needsRestart) MugiLocalProfiles.restart?.invoke()
    }

    AlertDialog(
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
                                    append(if (p.isOwner) "Owner" else if (p.isKids) "Kids · Safe Browse locked" else "Adult")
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

    editing?.let { p ->
        EditProfileDialog(
            profile = p,
            onDismiss = { editing = null },
            onSave = { name, color ->
                MugiLocalProfiles.rename?.invoke(p.id, name, color)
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
private fun EditProfileDialog(profile: MugiLocalProfiles.Profile, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf(profile.name) }
    var color by remember { mutableStateOf(profile.colorHex) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit profile") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it.take(24) }, label = { Text("Name") }, singleLine = true)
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
            TextButton(onClick = { if (name.isNotBlank()) onSave(name, color) }, enabled = name.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp)) { Text("Save") }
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
    val owner = remember { MugiLocalProfiles.list?.invoke()?.firstOrNull { it.isOwner } }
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
        Text("Safe Browse", color = textColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                kids -> "On and locked for this Kids profile. Add-ons, plugins, extensions and web pages are off. Only the owner can change family controls."
                else -> "Off for grown-up profiles: all your sources show. Kids profiles stay locked."
            },
            color = secondaryColor,
            fontSize = 13.sp,
        )
        if (!kids && owner != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Family controls",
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

    MugiRecoveryCodeHost()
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
                managing = true
            },
        )
    }
    if (managing) {
        MugiManageProfilesDialog(activeId = active?.id, onChanged = {}, onDismiss = { managing = false })
    }
}
