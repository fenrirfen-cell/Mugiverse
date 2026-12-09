package com.mugiverse.community.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.CommunityConfig
import com.mugiverse.community.model.Me
import com.mugiverse.community.model.MyAction
import com.mugiverse.community.model.PasskeyInfo
import com.mugiverse.community.model.PublicProfile
import com.mugiverse.community.model.RecoveryStatus
import com.mugiverse.community.state.CommunityController
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountScreen(controller: CommunityController, me: Me, config: CommunityConfig, open: (Screen) -> Unit, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var newHandle by remember { mutableStateOf("") }
    var actions by remember { mutableStateOf<List<MyAction>>(emptyList()) }
    var hidden by remember { mutableStateOf<List<PublicProfile>>(emptyList()) }
    var appealing by remember { mutableStateOf<MyAction?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var claiming by remember { mutableStateOf(false) }
    var enrolling by remember { mutableStateOf(false) }
    var recovering by remember { mutableStateOf(false) }
    var matureDialog by remember { mutableStateOf(false) }
    var passkeys by remember { mutableStateOf<List<PasskeyInfo>>(emptyList()) }
    var recovery by remember { mutableStateOf<RecoveryStatus?>(null) }
    val ownerCode by controller.pendingOwnerRecoveryCode.collectAsState()

    LaunchedEffect(Unit) {
        runCatching { actions = controller.call { it.myActions() } }
        runCatching { hidden = controller.call { it.hiddenMembers() } }
        runCatching { recovery = controller.call { it.ownerRecoveryStatus() } }
        if (me.role != "member") runCatching { passkeys = controller.call { it.passkeys() } }
    }
    fun act(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CommunityException) {
                message = e.message
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
            Text("Your Community profile", color = CommunityGlass.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            PresetAvatar(me.avatar, 64.dp)
            Column(Modifier.padding(start = 14.dp)) {
                Text("@${me.handle}", color = CommunityGlass.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    when (me.status) {
                        "active" -> "Active"
                        "muted" -> "Muted: you can read but not post for now"
                        "suspended", "protective" -> "Suspended"
                        else -> me.status.replaceFirstChar { it.uppercase() }
                    },
                    color = if (me.status == "active") CommunityGlass.TextMuted else CommunityGlass.Warning,
                )
            }
        }
        message?.let { Notice(it, warning = true) }

        SectionTitle("Avatar")
        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            config.avatars.forEach { id ->
                Column(Modifier.clip(CircleShape).clickable { act { controller.updateMe(controller.call { it.setAvatar(id) }) } }) {
                    PresetAvatar(id, 44.dp, selected = id == me.avatar)
                }
            }
        }

        SectionTitle("Username")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = newHandle,
                onValueChange = { newHandle = it.take(20) },
                label = { Text("New username") },
                prefix = { Text("@") },
                singleLine = true,
                colors = glassFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            Text("You can change it once every 30 days. Others never see your old names.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
            GlassButton("Change username", enabled = newHandle.length >= 3) {
                act {
                    controller.updateMe(controller.call { it.rename(newHandle) })
                    newHandle = ""
                    message = "Username changed."
                }
            }
        }

        if (actions.isNotEmpty()) {
            SectionTitle("Moderation decisions about you")
            actions.forEach { a ->
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().smokedGlass().padding(14.dp)) {
                    Text(a.kind.replaceFirstChar { it.uppercase() } + if (a.reversed) " (reversed)" else "", color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
                    Text(a.reason, color = CommunityGlass.TextMuted)
                    when {
                        a.appeal != null -> Text("Appeal: ${a.appeal}", color = CommunityGlass.IceBlue, fontSize = 13.sp)
                        !a.reversed -> TextButton(onClick = { appealing = a }) { Text("Appeal", color = CommunityGlass.IceBlue) }
                    }
                }
            }
        }

        if (hidden.isNotEmpty()) {
            SectionTitle("Muted and blocked")
            hidden.forEach { p ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().smokedGlass().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PresetAvatar(p.avatar, 32.dp)
                    Text("@${p.handle}", color = CommunityGlass.Text, modifier = Modifier.padding(start = 10.dp).weight(1f))
                    TextButton(onClick = {
                        act {
                            controller.call { it.setRelation(p.id, "mute", false) }
                            controller.call { it.setRelation(p.id, "block", false) }
                            hidden = hidden - p
                        }
                    }) { Text("Undo", color = CommunityGlass.IceBlue) }
                }
            }
        }

        SectionTitle("Mature Community (18+)")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val m = me.mature
            when {
                m.eligible -> {
                    Text("You've confirmed you're 18 or older. Mature rooms are separate and never appear in general search or previews.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                    GlassButton("Leave Mature Community", Modifier.fillMaxWidth()) { act { controller.leaveMature() } }
                }
                "stronger_check" in m.missing -> Text("Mature Community is closed for now.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                "restricted" in m.missing -> Text("Not available while your account has an active restriction.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                "account_age" in m.missing -> Text("Available once your account is 7 days old.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                else -> {
                    Text("For non-explicit discussion of mature-rated stories. Explicit sexual content, links and uploads aren't allowed here either.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                    GlassButton("Join Mature Community", Modifier.fillMaxWidth()) { matureDialog = true }
                }
            }
        }

        if (me.role != "member") {
            SectionTitle("Moderation")
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                me.staffAlias?.let { Text("Staff name: $it (moderation records use this, never your username)", color = CommunityGlass.TextMuted, fontSize = 13.sp) }
                if (me.passkeys == 0 && me.role == "moderator") {
                    GlassButton("Set up my passkey", Modifier.fillMaxWidth()) { enrolling = true }
                } else {
                    GlassButton("Open Moderation Center", Modifier.fillMaxWidth()) { open(Screen.Moderation) }
                }
                if (passkeys.isNotEmpty()) {
                    passkeys.forEach { k ->
                        Row(Modifier.fillMaxWidth().smokedGlass().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(k.label + if (k.synced) " · synced" else "", color = CommunityGlass.Text, modifier = Modifier.weight(1f))
                            if (passkeys.size > 1) {
                                TextButton(onClick = {
                                    act {
                                        if (!controller.stepUp()) return@act
                                        passkeys = controller.call { it.removePasskey(k.id) }
                                    }
                                }) { Text("Remove", color = CommunityGlass.Danger) }
                            }
                        }
                    }
                    GlassButton("Add a backup passkey", Modifier.fillMaxWidth()) {
                        act {
                            if (!controller.stepUp()) return@act
                            message = if (controller.addBackupPasskey("Backup passkey")) "Backup passkey added." else "Cancelled."
                            passkeys = controller.call { it.passkeys() }
                        }
                    }
                }
                if (me.role == "owner") {
                    GlassButton("Replace owner recovery code", Modifier.fillMaxWidth()) {
                        act { if (controller.stepUp()) controller.newOwnerRecoveryCode() }
                    }
                }
            }
        } else if (controller.passkeysAvailable) {
            Row(Modifier.padding(horizontal = 8.dp)) {
                TextButton(onClick = { claiming = true }) { Text("Owner setup", color = CommunityGlass.TextMuted, fontSize = 13.sp) }
                TextButton(onClick = { recovering = true }) { Text("Owner recovery", color = CommunityGlass.TextMuted, fontSize = 13.sp) }
            }
            recovery?.takeIf { it.pending }?.let { r ->
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Notice("Owner recovery is waiting. It can be finished after the 72-hour safety wait.", warning = false)
                    GlassButton("Finish owner recovery", Modifier.fillMaxWidth()) {
                        act { message = if (controller.completeOwnerRecovery()) "Owner access recovered." else "Cancelled." }
                    }
                    r.readyAt?.let { Text("Ready after the waiting period ends.", color = CommunityGlass.TextMuted, fontSize = 13.sp) }
                }
            }
        }

        SectionTitle("Your data")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Download my Community data", Modifier.fillMaxWidth()) { act { controller.exportData(); message = "Your data is ready to save." } }
            Text("Your account, posts, reactions, follows, blocks, reports you sent and moderation decisions about you. Up to 3 times a day.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
        }

        SectionTitle("Account")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Sign out", Modifier.fillMaxWidth()) { act { controller.signOut(everywhere = false) } }
            GlassButton("Sign out on all phones", Modifier.fillMaxWidth()) { act { controller.signOut(everywhere = true) } }
            GlassButton("Delete my Community account", Modifier.fillMaxWidth(), danger = true) { confirmDelete = true }
            Text("Deleting removes your username and the text of your posts. MugiVerse itself isn't affected.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
        }
    }

    appealing?.let { action ->
        var text by remember(action.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { appealing = null },
            containerColor = CommunityGlass.Background,
            title = { Text("Appeal this decision", color = CommunityGlass.Text) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(config.limits.appealChars) },
                    label = { Text("Why should it be reviewed?") },
                    minLines = 4,
                    colors = glassFieldColors(),
                )
            },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    act {
                        controller.call { it.appeal(action.id, text.trim()) }
                        actions = controller.call { it.myActions() }
                        message = "Appeal sent."
                    }
                    appealing = null
                }) { Text("Send", color = CommunityGlass.IceBlue) }
            },
            dismissButton = { TextButton(onClick = { appealing = null }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = CommunityGlass.Background,
            title = { Text("Delete your Community account?", color = CommunityGlass.Text) },
            text = {
                Text(
                    "This can't be undone. Your username is released, your posts' text is removed and every phone is signed out. " +
                        "If your account is restricted, a minimal record of the restriction is kept until it would have ended.",
                    color = CommunityGlass.TextMuted,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; act { controller.deleteAccount() } }) { Text("Delete", color = CommunityGlass.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    }

    if (claiming) {
        CodeDialog(
            title = "Owner setup",
            text = "Enter the one-time owner code from the server setup. Your phone will then create a passkey; the server checks it every time you open the Moderation Center.",
            label = "Owner code",
            upper = false,
            onDismiss = { claiming = false },
        ) { code -> act { message = if (controller.claimOwner(code)) "Owner access is set up." else "Cancelled." } }
    }

    if (enrolling) {
        CodeDialog(
            title = "Set up your passkey",
            text = "Enter the enrollment code the owner gave you privately. It works once, for 24 hours.",
            label = "Enrollment code",
            onDismiss = { enrolling = false },
        ) { code -> act { message = if (controller.enrollModerator(code)) "Passkey set up." else "Cancelled." } }
    }

    if (recovering) {
        CodeDialog(
            title = "Owner recovery",
            text = "Enter the offline owner recovery code. Nothing changes for 72 hours; the owner is alerted and can cancel it.",
            label = "Owner recovery code",
            onDismiss = { recovering = false },
        ) { code ->
            act {
                controller.call { it.startOwnerRecovery(code) }
                recovery = controller.call { it.ownerRecoveryStatus() }
                message = "Owner recovery started. Come back after 72 hours to finish it."
            }
        }
    }

    if (matureDialog) {
        var adult by remember { mutableStateOf(false) }
        var understood by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { matureDialog = false },
            containerColor = CommunityGlass.Background,
            title = { Text("Join Mature Community", color = CommunityGlass.Text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(adult, { adult = it }, colors = CheckboxDefaults.colors(checkedColor = CommunityGlass.IceBlue))
                        Text("I am 18 or older.", color = CommunityGlass.Text)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(understood, { understood = it }, colors = CheckboxDefaults.colors(checkedColor = CommunityGlass.IceBlue))
                        Text("I understand Mature rooms discuss mature-rated stories and that explicit sexual content isn't allowed.", color = CommunityGlass.Text)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = adult && understood, onClick = { matureDialog = false; act { controller.confirmMature() } }) { Text("Join", color = CommunityGlass.IceBlue) }
            },
            dismissButton = { TextButton(onClick = { matureDialog = false }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    }

    ownerCode?.let { code ->
        AlertDialog(
            onDismissRequest = {},
            containerColor = CommunityGlass.Background,
            title = { Text("Save your owner recovery code", color = CommunityGlass.Text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Write this down and keep it offline. It's shown only once. It's the only way to recover owner access if you lose your passkeys.", color = CommunityGlass.TextMuted)
                    Text(code, color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            confirmButton = { TextButton(onClick = { controller.ownerCodeSaved() }) { Text("I saved it", color = CommunityGlass.IceBlue) } },
        )
    }
}

@Composable
private fun CodeDialog(title: String, text: String, label: String, upper: Boolean = true, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CommunityGlass.Background,
        title = { Text(title, color = CommunityGlass.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text, color = CommunityGlass.TextMuted)
                OutlinedTextField(value = code, onValueChange = { code = it.trim().let { v -> if (upper) v.uppercase() else v }.take(80) }, label = { Text(label) }, singleLine = true, colors = glassFieldColors())
            }
        },
        confirmButton = {
            TextButton(enabled = code.length >= 6, onClick = { onDismiss(); onConfirm(code) }) { Text("Confirm", color = CommunityGlass.IceBlue) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = CommunityGlass.TextMuted) } },
    )
}
