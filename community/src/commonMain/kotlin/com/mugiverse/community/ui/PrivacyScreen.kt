package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.Friend
import com.mugiverse.community.model.Me
import com.mugiverse.community.model.PrivacySettings
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val WHO = listOf("nobody", "chosen", "friends")

/** Friends › Privacy (owner-approved mockup, Dec 22): who can see or do what. The same settings as on your TVs. */
@Composable
internal fun PrivacyScreen(controller: CommunityController, me: Me, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf<PrivacySettings?>(null) }
    var friends by remember { mutableStateOf(controller.chats.friends?.friends.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var choosing by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        try {
            settings = controller.call { it.privacy() }
            error = null
            friends = controller.call { it.friends() }.friends
        } catch (e: CommunityException) {
            error = e.message
        }
    }
    fun save(block: suspend (PrivacySettings) -> PrivacySettings) {
        val now = settings ?: return
        if (saving) return
        saving = true
        scope.launch {
            try {
                settings = block(now)
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = (e as? CommunityException)?.message ?: "That didn't save. Try again."
            } finally {
                saving = false
            }
        }
    }
    fun pick(what: String, who: String) {
        if (who == "chosen") choosing = what else save { controller.call { it.setPrivacy(what, who) } }
    }

    Column(Modifier.fillMaxSize().friendsPage().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
            Text("Privacy", color = CommunityGlass.Text, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            error?.let { Text(it, color = CommunityGlass.Warning, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp)) }
            val s = settings
            if (s == null) {
                if (error != null) SoftButton("Try again") { error = null; reload++ }
                else Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = FriendsLook.Accent) }
            } else {
                WhatTheySee(me, friends.firstOrNull(), s)
                Column(Modifier.fillMaxWidth().groupCard()) {
                    Setting("When you're active", "Only \"active recently\", never a time", listOf("nobody", "friends"), if (s.active) "friends" else "nobody", 0) { who ->
                        save { now -> now.copy(active = controller.call { it.setPresence(who == "friends") }) }
                    }
                    RowDivider(start = 14.dp)
                    Setting("What you're watching now", "The title only, never the source", WHO, s.watching.who, s.watching.chosen.size) { pick("watching", it) }
                    RowDivider(start = 14.dp)
                    Setting("What you watched lately", "Your last few titles", WHO, s.lately.who, s.lately.chosen.size) { pick("lately", it) }
                    RowDivider(start = 14.dp)
                    Setting("Invites to watch together", "Who can send you a party invite", WHO, s.invites.who, s.invites.chosen.size) { pick("invites", it) }
                }
                Text(
                    "Adult titles and your Secret Library are never shown to anyone. These settings are the same on your TVs.",
                    color = FriendsLook.Muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
        }
    }

    val s = settings
    val what = choosing
    if (what != null && s != null) {
        val before = when (what) { "watching" -> s.watching; "lately" -> s.lately; else -> s.invites }.chosen
        ChooseFriendsSheet(
            when (what) { "watching" -> "Who sees what you're watching"; "lately" -> "Who sees what you watched"; else -> "Who can invite you" },
            friends, before, onDismiss = { choosing = null },
        ) { ids ->
            choosing = null
            save { controller.call { it.setPrivacy(what, "chosen", ids) } }
        }
    }
}

@Composable
private fun WhatTheySee(me: Me, friend: Friend?, s: PrivacySettings) {
    val watching = s.watching.allows(friend?.id)
    Column(Modifier.fillMaxWidth().heroCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("What ${friend?.handle ?: "a friend"} sees", color = FriendsLook.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            FriendAvatar(me.avatar, active = s.active || watching, size = 50.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(me.handle, color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when { watching -> "Watching, with the title"; s.active -> "Active recently"; else -> "Offline" },
                    color = if (watching || s.active) FriendsLook.OnlineText else FriendsLook.Muted, fontSize = 14.sp,
                )
                if (s.lately.allows(friend?.id)) Text("Lately: your last few titles", color = FriendsLook.Muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Setting(title: String, text: String, options: List<String>, selected: String, chosen: Int, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 15.dp, bottom = 15.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(text, color = FriendsLook.Muted, fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth().clip(CommunityGlass.Pill).background(Color(0x66000000)).padding(4.dp)) {
            options.forEach { o ->
                val on = o == selected
                Box(
                    Modifier.weight(1f).heightIn(min = 44.dp).clip(CommunityGlass.Pill)
                        .then(if (on) Modifier.background(FriendsLook.MainButton) else Modifier)
                        // "Chosen" opens the list again, to change who
                        .clickable(role = Role.RadioButton) { if (!on || o == "chosen") onPick(o) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        when (o) { "nobody" -> "Nobody"; "friends" -> "Friends"; else -> if (on && chosen > 0) "Chosen, $chosen" else "Chosen" },
                        color = if (on) FriendsLook.Ink else Color(0xFF9DB2CC), fontSize = 14.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChooseFriendsSheet(title: String, friends: List<Friend>, before: List<String>, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    var picked by remember { mutableStateOf(before.toSet()) }
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0C1D3A), contentColor = CommunityGlass.Text,
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, color = CommunityGlass.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text(if (friends.isEmpty()) "No friends yet. Add one on the Friends tab first." else "Only the friends you pick", color = FriendsLook.Muted, fontSize = 14.sp)
            }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                friends.forEach { f ->
                    val on = f.id in picked
                    val shape = RoundedCornerShape(20.dp)
                    Row(
                        Modifier.fillMaxWidth().clip(shape).background(if (on) Color(0x337DD3FC) else Color(0x0DFFFFFF))
                            .border(if (on) 1.5.dp else 1.dp, if (on) FriendsLook.Accent else FriendsLook.CardRim, shape)
                            .clickable(role = Role.Checkbox) { picked = if (on) picked - f.id else picked + f.id }.padding(horizontal = 13.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
                    ) {
                        FriendAvatar(f.avatar, active = false, size = 42.dp, dimmed = !on)
                        Text(f.handle, color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Box(
                            Modifier.size(26.dp).clip(CircleShape).then(if (on) Modifier.background(FriendsLook.Accent) else Modifier.border(1.5.dp, Color(0x59FFFFFF), CircleShape)),
                            contentAlignment = Alignment.Center,
                        ) { if (on) Icon(Icons.Rounded.Check, contentDescription = "Picked", tint = FriendsLook.Ink, modifier = Modifier.size(17.dp)) }
                    }
                }
            }
            MainButton("Save", Modifier.fillMaxWidth(), enabled = picked.isNotEmpty()) { onSave(friends.map { it.id }.filter { it in picked }) }
        }
    }
}
