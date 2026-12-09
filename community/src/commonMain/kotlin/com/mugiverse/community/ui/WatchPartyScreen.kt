package com.mugiverse.community.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.Me
import com.mugiverse.community.model.PartyEpisode
import com.mugiverse.community.model.PartyInfo
import com.mugiverse.community.party.WatchPartySession
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.launch

/** Home tab: join with a private code, or reopen a party you're in. */
@Composable
internal fun WatchPartyTab(controller: CommunityController, open: (Screen) -> Unit) {
    var code by remember { mutableStateOf("") }
    var parties by remember { mutableStateOf<List<PartyInfo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { parties = runCatching { controller.call { it.myParties() } }.getOrDefault(emptyList()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Notice("Private Watch Parties: everyone watches with their own source. Only play, pause, position and chat are shared, never links, files or accounts.")
        OutlinedTextField(
            value = code, onValueChange = { code = it.uppercase().take(24) }, label = { Text("Invitation code") }, singleLine = true,
            colors = glassFieldColors(), modifier = Modifier.fillMaxWidth(),
        )
        error?.let { Text(it, color = CommunityGlass.Danger) }
        GlassButton("Join party", Modifier.fillMaxWidth(), enabled = code.length >= 10) {
            scope.launch {
                try {
                    val party = controller.call { it.joinParty(code.trim()) }
                    open(Screen.Party(party.id))
                } catch (e: CommunityException) {
                    error = e.message
                }
            }
        }
        Text("To start a party, open a title's details and choose Watch together.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
        val list = parties
        if (list == null) CircularProgressIndicator(color = CommunityGlass.IceBlue)
        if (!list.isNullOrEmpty()) SectionTitle("Your parties")
        list.orEmpty().forEach { p ->
            Row(Modifier.fillMaxWidth().smokedGlass().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.title, color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
                    Text("${p.members.size} of ${p.maxMembers}" + if (p.youAreHost) " · You're the host" else "", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                }
                TextButton(onClick = { open(Screen.Party(p.id)) }) { Text("Open", color = CommunityGlass.IceBlue) }
            }
        }
    }
}

/** Starts a party for a public title; the invitation code is shown once. */
@Composable
internal fun StartPartyScreen(
    controller: CommunityController,
    entry: CommunityEntry.StartWatchParty,
    me: Me,
    onStarted: (partyId: String, code: String) -> Unit,
    back: () -> Unit,
) {
    var mature by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
            Text("Watch together", color = CommunityGlass.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Text(entry.title, color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        entry.season?.let { s -> entry.episode?.let { e -> Text("Season $s, episode $e", color = CommunityGlass.TextMuted) } }
        Notice("Up to 8 people, invitation code only. Each person plays the title with their own source; nobody's source, links or files are shared.")
        if (me.matureEligible) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = mature, onCheckedChange = { mature = it }, colors = SwitchDefaults.colors(checkedTrackColor = CommunityGlass.IceBlue))
                Text("  Mature party (18+ members only)", color = CommunityGlass.Text)
            }
        }
        error?.let { Text(it, color = CommunityGlass.Danger) }
        GlassButton(if (busy) "Starting…" else "Start party", Modifier.fillMaxWidth(), enabled = !busy) {
            busy = true
            scope.launch {
                try {
                    val episode = if (entry.season != null && entry.episode != null) PartyEpisode(entry.season, entry.episode) else null
                    val created = controller.call { it.createParty(entry.mediaKey, entry.mediaType, entry.title, if (mature) "mature" else "general", episode) }
                    onStarted(created.party.id, created.code)
                } catch (e: CommunityException) {
                    error = e.message
                } finally {
                    busy = false
                }
            }
        }
    }
}

@Composable
internal fun WatchPartyScreen(controller: CommunityController, partyId: String, newCode: String?, me: Me, open: (Screen) -> Unit, back: () -> Unit) {
    val session = remember(partyId) { controller.watchParty(partyId) }
    val view by session.view.collectAsState()
    var party by remember { mutableStateOf<PartyInfo?>(null) }
    var code by remember { mutableStateOf(newCode) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmEnd by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun act(block: suspend () -> Unit) = scope.launch {
        try {
            block()
            error = null
        } catch (e: CommunityException) {
            error = e.message
        }
    }
    LaunchedEffect(partyId, view.presence.size, view.state?.host) { runCatching { party = controller.call { it.party(partyId) } } }
    DisposableEffect(partyId) { onDispose { if (view.ended || view.removed) controller.closeParty(partyId) } }

    val p = party
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
            Column(Modifier.weight(1f)) {
                Text(p?.title ?: "Watch Party", color = CommunityGlass.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        view.ended -> "This party has ended"
                        view.removed -> "You were removed from this party"
                        !view.connected -> "Reconnecting…"
                        view.state?.hostAway == true -> "Host disconnected · paused"
                        view.state?.playing == true -> "Playing together"
                        else -> "Paused"
                    },
                    color = if (view.connected) CommunityGlass.IceBlue else CommunityGlass.Warning, fontSize = 13.sp,
                )
            }
        }
        if (p == null) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = CommunityGlass.IceBlue) }
            return@Column
        }
        LazyColumn(Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            code?.let { c ->
                item { Notice("Invitation code (shown once, share it privately): $c") }
            }
            view.notice?.let { n -> item { Notice(n) } }
            error?.let { e -> item { Notice(e, warning = true) } }
            view.state?.episode?.let { e -> item { Text("Season ${e.season}, episode ${e.episode}", color = CommunityGlass.TextMuted) } }
            item {
                GlassButton("Open the player", Modifier.fillMaxWidth(), enabled = !view.ended) { controller.watchTogether(p, view.state?.episode) }
                Text("Uses your own source. The party only keeps play, pause and position in step.", color = CommunityGlass.TextMuted, fontSize = 12.sp)
            }
            view.state?.readyCheck?.let { check ->
                item {
                    Column(Modifier.fillMaxWidth().smokedGlass().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Ready check: ${check.ready.size} ready, ${check.notReady.size} not yet", color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassPill("I'm ready", view.you in check.ready) { session.answerReady(true) }
                            GlassPill("Not yet", view.you in check.notReady) { session.answerReady(false) }
                        }
                    }
                }
            }
            if (view.canControl && !view.ended) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassPill(if (view.state?.playing == true) "Pause" else "Play", false) {
                            if (view.state?.playing == true) session.pause() else session.play()
                        }
                        if (view.isHost) GlassPill("Ready check", false) { session.startReadyCheck() }
                    }
                }
            }
            item { SectionTitle("People (${p.members.size}/${p.maxMembers})") }
            items(p.profiles, key = { it.id }) { member ->
                val presence = view.presence.firstOrNull { it.id == member.id }
                Row(Modifier.fillMaxWidth().smokedGlass().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PresetAvatar(member.avatar, 32.dp)
                    Column(Modifier.weight(1f)) {
                        Text("@${member.handle}" + if (member.id == view.state?.host) " · host" else "", color = CommunityGlass.Text)
                        Text(
                            when {
                                presence == null -> "Offline"
                                presence.behindS > 0 -> "${presence.status.replaceFirstChar { it.uppercase() }} · ${presence.behindS}s behind"
                                else -> presence.status.replaceFirstChar { it.uppercase() }
                            },
                            color = CommunityGlass.TextMuted, fontSize = 12.sp,
                        )
                    }
                    if (view.isHost && member.id != view.you) {
                        TextButton(onClick = { act { controller.call { it.partyHost(partyId, "transfer", member.id) } } }) { Text("Make host", color = CommunityGlass.IceBlue, fontSize = 12.sp) }
                        TextButton(onClick = { act { controller.call { it.partyHost(partyId, "kick", member.id) } } }) { Text("Remove", color = CommunityGlass.Danger, fontSize = 12.sp) }
                    }
                }
            }
            if (view.isHost && !view.ended) {
                item { SectionTitle("Host controls") }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = view.state?.everyoneControls == true,
                            onCheckedChange = { session.setEveryoneControls(it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = CommunityGlass.IceBlue),
                        )
                        Text("  Let everyone play, pause and seek", color = CommunityGlass.Text)
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassPill(if (p.locked) "Unlock party" else "Lock party", p.locked) {
                            act {
                                controller.call { it.partyHost(partyId, if (p.locked) "unlock" else "lock") }
                                party = controller.call { it.party(partyId) }
                            }
                        }
                        GlassPill("New invitation code", false) { act { code = controller.call { it.partyHost(partyId, "new_code") } } }
                    }
                }
                view.state?.episode?.let { e ->
                    item { GlassPill("Next episode", false) { session.setEpisode(e.season, e.episode + 1) } }
                }
                item { GlassButton("End party", Modifier.fillMaxWidth(), danger = true) { confirmEnd = true } }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton("Party chat", Modifier.weight(1f), enabled = !view.ended && !view.removed) {
                        act { open(Screen.Room(controller.call { it.room(p.roomId) })) }
                    }
                    GlassButton("Leave", Modifier.weight(1f)) {
                        act {
                            controller.call { it.leaveParty(partyId) }
                            controller.closeParty(partyId)
                            back()
                        }
                    }
                }
            }
        }
    }
    if (confirmEnd) {
        AlertDialog(
            onDismissRequest = { confirmEnd = false },
            containerColor = CommunityGlass.Background,
            title = { Text("End this party?", color = CommunityGlass.Text) },
            text = { Text("Everyone is disconnected. Party chat is deleted a day later.", color = CommunityGlass.TextMuted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmEnd = false
                    act {
                        controller.call { it.partyHost(partyId, "end") }
                        controller.closeParty(partyId)
                        back()
                    }
                }) { Text("End party", color = CommunityGlass.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmEnd = false }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    }
}

/**
 * For the app's player screen: a small status pill over the video ("In sync", "Host paused",
 * "Behind 10 s · Rejoin"), the ready-check prompt and a chat button. The main app places it
 * inside the player's Box when a party is active.
 */
@Composable
fun BoxScope.WatchPartyOverlay(session: WatchPartySession, onOpenChat: () -> Unit) {
    val view by session.view.collectAsState()
    Column(Modifier.align(Alignment.TopEnd).padding(12.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val text = when {
            view.ended -> "Party ended"
            !view.connected -> "Reconnecting…"
            view.behindMs != null -> "Behind ${view.behindMs!! / 1000}s"
            view.state?.hostAway == true -> "Host disconnected"
            view.state?.readyCheck != null -> "Ready check"
            else -> "Watching together"
        }
        GlassPill(text, false) { if (view.behindMs != null) session.rejoin() else onOpenChat() }
        if (view.behindMs != null) GlassPill("Rejoin", true) { session.rejoin() }
        view.state?.readyCheck?.let { check ->
            if (view.you !in check.ready) GlassPill("I'm ready", false) { session.answerReady(true) }
        }
        GlassPill("Chat", false) { onOpenChat() }
    }
}
