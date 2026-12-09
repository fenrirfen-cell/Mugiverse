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
import com.mugiverse.community.model.PublicProfile
import com.mugiverse.community.state.CommunityController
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

    LaunchedEffect(Unit) {
        runCatching { actions = controller.call { it.myActions() } }
        runCatching { hidden = controller.call { it.hiddenMembers() } }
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

        if (me.role != "member") {
            SectionTitle("Moderation")
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!me.hasStepUpKey && me.role == "moderator") {
                    GlassButton("Set up my confirmation key", Modifier.fillMaxWidth()) {
                        act { message = if (controller.registerModeratorKey()) "Confirmation key set up." else "Not available on this phone." }
                    }
                }
                GlassButton("Open Moderation Center", Modifier.fillMaxWidth()) { open(Screen.Moderation) }
            }
        } else if (controller.keysForStepUp != null) {
            TextButton(onClick = { claiming = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text("Owner setup", color = CommunityGlass.TextMuted, fontSize = 13.sp)
            }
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
            text = { Text("This can't be undone. Your username is released and your posts' text is removed.", color = CommunityGlass.TextMuted) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; act { controller.deleteAccount() } }) { Text("Delete", color = CommunityGlass.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    }

    if (claiming) {
        var code by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { claiming = false },
            containerColor = CommunityGlass.Background,
            title = { Text("Owner setup", color = CommunityGlass.Text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the one-time owner code from the server setup. Your phone will ask for your screen lock to create a confirmation key.", color = CommunityGlass.TextMuted)
                    OutlinedTextField(value = code, onValueChange = { code = it.trim() }, label = { Text("Owner code") }, singleLine = true, colors = glassFieldColors())
                }
            },
            confirmButton = {
                TextButton(enabled = code.isNotEmpty(), onClick = {
                    claiming = false
                    act { message = if (controller.claimOwner(code)) "Owner access is set up." else "Cancelled." }
                }) { Text("Confirm", color = CommunityGlass.IceBlue) }
            },
            dismissButton = { TextButton(onClick = { claiming = false }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    }
}
