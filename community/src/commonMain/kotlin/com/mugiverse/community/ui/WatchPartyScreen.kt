package com.mugiverse.community.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
internal fun WatchPartyTab(controller: CommunityController, open: (Screen) -> Unit, nested: Boolean = false) {
    var code by remember { mutableStateOf("") }
    var parties by remember { mutableStateOf<List<PartyInfo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { parties = runCatching { controller.call { it.myParties() } }.getOrDefault(emptyList()) }
    // inside the Friends "Watch Party" tab (which already scrolls) it must not scroll by itself: a scroll inside a
    // scroll crashed the app (owner crash log, Dec 18)
    Column(
        (if (nested) Modifier.fillMaxWidth() else Modifier.fillMaxSize().verticalScroll(rememberScrollState())).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
    var friends by remember { mutableStateOf<List<com.mugiverse.community.model.Friend>>(emptyList()) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var laterHours by remember { mutableStateOf(0) }
    val privateOnly = controller.privateOnly()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { friends = runCatching { controller.call { it.friends() }.friends }.getOrDefault(emptyList()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
            Text("Watch together", color = CommunityGlass.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        Text(entry.title, color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        entry.season?.let { s -> entry.episode?.let { e -> Text("Season $s, episode $e", color = CommunityGlass.TextMuted) } }
        Notice("Friends only, up to 8 people. Each person plays the title with their own source; nobody's source, links, files or accounts are shared. Personal files, cloud storage and media servers can't be synced.")
        if (me.matureEligible && !privateOnly) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = mature, onCheckedChange = { mature = it }, colors = SwitchDefaults.colors(checkedTrackColor = CommunityGlass.IceBlue))
                Text("  Mature party (18+ members only)", color = CommunityGlass.Text)
            }
        }
        Text("When", color = CommunityGlass.TextMuted, fontSize = 13.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0 to "Now", 1 to "In 1 h", 3 to "In 3 h", 24 to "Tomorrow", 72 to "In 3 days").forEach { (h, label) -> GlassPill(label, laterHours == h) { laterHours = h } }
        }
        Text("Invite friends", color = CommunityGlass.TextMuted, fontSize = 13.sp)
        FriendPicker(friends, chosen, 7) { chosen = it }
        error?.let { Text(it, color = CommunityGlass.Danger) }
        GlassButton(if (busy) "Starting…" else if (laterHours == 0) "Start party" else "Schedule party", Modifier.fillMaxWidth(), enabled = !busy) {
            busy = true
            scope.launch {
                try {
                    val episode = if (entry.season != null && entry.episode != null) PartyEpisode(entry.season, entry.episode) else null
                    val at = if (laterHours == 0) null else nowMs() + laterHours * 3_600_000L
                    val created = controller.call { it.createParty(entry.mediaKey, entry.mediaType, entry.title, if (mature) "mature" else "general", episode, chosen.toList(), at) }
                    at?.let { controller.remindParty(created.party.id, it) }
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
    var inviting by remember { mutableStateOf(false) }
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
                item { Notice("Invitation code for your friends (works only for your MugiVerse friends): $c") }
            }
            p.scheduledAt?.let { at -> if (at > nowMs()) item { Notice("Scheduled: starts ${whenLabel(at)}. You'll get a reminder on this device.") } }
            if (!view.ended && !view.removed) {
                item {
                    Column(Modifier.fillMaxWidth().smokedGlass().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Your sync: ${view.syncStatus.label}", color = if (view.syncStatus == com.mugiverse.community.party.SyncStatus.InSync) CommunityGlass.IceBlue else CommunityGlass.Warning, fontWeight = FontWeight.SemiBold)
                        view.unsupported?.let { Text(it.message + " You're still in the party and its chat.", color = CommunityGlass.TextMuted, fontSize = 13.sp) }
                        if (view.syncStatus == com.mugiverse.community.party.SyncStatus.DifferentVersion) {
                            Text("Your video's length differs from the host's (another cut or version). Adjust the timing if scenes don't line up.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                        }
                        if (view.unsupported == null) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                GlassPill("−5 s", false) { session.adjustTiming(view.offsetMs - 5_000) }
                                GlassPill("−1 s", false) { session.adjustTiming(view.offsetMs - 1_000) }
                                Text(if (view.offsetMs == 0L) "Auto" else "${if (view.offsetMs > 0) "+" else ""}${view.offsetMs / 1000.0} s", color = CommunityGlass.Text)
                                GlassPill("+1 s", false) { session.adjustTiming(view.offsetMs + 1_000) }
                                GlassPill("+5 s", false) { session.adjustTiming(view.offsetMs + 5_000) }
                                if (view.offsetMs != 0L) GlassPill("Reset", false) { session.adjustTiming(0) }
                                GlassPill("Resync", false) { session.resync() }
                            }
                        }
                    }
                }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        WatchPartySession.REACTIONS.forEach { r ->
                            Text(PARTY_EMOJI[r] ?: r, fontSize = 24.sp, modifier = Modifier.clip(RoundedCornerShape(50)).clickable { session.react(r) }.padding(8.dp).semantics { contentDescription = "React $r" })
                        }
                    }
                }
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
                                presence.status == "unsupported" -> "Chatting (source can't be synced)"
                                presence.version == "different" -> "${presence.status.replaceFirstChar { it.uppercase() }} · different version"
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
                        GlassPill("Invite friends", false) { inviting = true }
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
    if (inviting && p != null) {
        var friends by remember { mutableStateOf<List<com.mugiverse.community.model.Friend>>(emptyList()) }
        var chosen by remember { mutableStateOf(setOf<String>()) }
        LaunchedEffect(Unit) {
            val already = (p.members + p.invited.map { it.id }).toSet()
            friends = runCatching { controller.call { it.friends() }.friends.filter { it.id !in already } }.getOrDefault(emptyList())
        }
        AlertDialog(
            onDismissRequest = { inviting = false },
            containerColor = CommunityGlass.Background,
            title = { Text("Invite friends", color = CommunityGlass.Text) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { FriendPicker(friends, chosen, (p.maxMembers - p.members.size - p.invited.size).coerceAtLeast(0)) { chosen = it } } },
            confirmButton = {
                TextButton(onClick = {
                    inviting = false
                    act { party = controller.call { it.inviteToParty(partyId, chosen.toList()) } }
                }) { Text("Invite", color = CommunityGlass.IceBlue) }
            },
            dismissButton = { TextButton(onClick = { inviting = false }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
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

private val PARTY_EMOJI = mapOf("like" to "👍", "love" to "❤️", "laugh" to "😂", "wow" to "😮", "sad" to "😢", "fire" to "🔥", "clap" to "👏", "think" to "🤔")

/**
 * For the app's player screen: a small status pill over the video (the six sync statuses, or
 * "Behind 10 s · Rejoin"), the ready-check prompt, floating reactions and a chat button. The main
 * app places it inside the player's Box when a party is active. On large screens the app can show
 * the party chat beside the video instead (see [WatchPartySideChat]); on phones chat is collapsible.
 */
@Composable
fun BoxScope.WatchPartyOverlay(session: WatchPartySession, onOpenChat: () -> Unit) {
    val view by session.view.collectAsState()
    var expanded by remember { mutableStateOf(true) }
    Column(Modifier.align(Alignment.TopEnd).padding(12.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val text = when {
            view.ended -> "Party ended"
            !view.connected -> "Reconnecting…"
            view.behindMs != null -> "Behind ${view.behindMs!! / 1000}s"
            view.state?.hostAway == true -> "Host disconnected"
            view.state?.readyCheck != null -> "Ready check"
            else -> view.syncStatus.label
        }
        GlassPill(text, false) { if (view.behindMs != null) session.rejoin() else expanded = !expanded }
        if (expanded) {
            if (view.behindMs != null) GlassPill("Rejoin", true) { session.rejoin() }
            view.state?.readyCheck?.let { check ->
                if (view.you !in check.ready) GlassPill("I'm ready", false) { session.answerReady(true) }
            }
            // Timing in the player (private beta): a fixed difference between two versions is set once with
            // the offset (±60 s); different scenes or edits drift, so Resync is always one tap away.
            val offsetS = view.offsetMs / 1000
            Text(
                if (view.offsetMs == 0L) "Timing: automatic" else "Timing: ${if (offsetS > 0) "+" else ""}${offsetS} s",
                color = CommunityGlass.IceBlue, fontSize = 12.sp,
                modifier = Modifier.semantics { contentDescription = "Timing offset ${offsetS} seconds" },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                GlassPill("−5 s", false) { session.adjustTiming(view.offsetMs - 5_000) }
                GlassPill("−1 s", false) { session.adjustTiming(view.offsetMs - 1_000) }
                GlassPill("+1 s", false) { session.adjustTiming(view.offsetMs + 1_000) }
                GlassPill("+5 s", false) { session.adjustTiming(view.offsetMs + 5_000) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (view.offsetMs != 0L) GlassPill("Reset timing", false) { session.adjustTiming(0) }
                GlassPill("Resync", view.syncStatus == com.mugiverse.community.party.SyncStatus.TimingUncertain || view.syncStatus == com.mugiverse.community.party.SyncStatus.DifferentVersion) { session.resync() }
            }
            GlassPill("Chat", false) { onOpenChat() }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                listOf("laugh", "love", "wow", "fire").forEach { r ->
                    Text(PARTY_EMOJI[r] ?: r, fontSize = 22.sp, modifier = Modifier.clip(RoundedCornerShape(50)).clickable { session.react(r) }.padding(6.dp).semantics { contentDescription = "React $r" })
                }
            }
        }
    }
    // Recent reactions float briefly at the bottom left (emoji only).
    Row(Modifier.align(Alignment.BottomStart).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        view.reactions.takeLast(5).forEach { r -> Text(PARTY_EMOJI[r.emoji] ?: "", fontSize = 26.sp) }
    }
}

/**
 * Large screens (tablets, unfolded Folds, landscape): the party chat beside the video. The app
 * decides the split; this is the chat column (collapsible to a thin bar).
 */
@Composable
fun WatchPartySideChat(chat: @Composable () -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(true) }
    Column(modifier.fillMaxHeight().then(if (open) Modifier.width(360.dp) else Modifier.width(48.dp)).smokedGlass(RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp))) {
        TextButton(onClick = { open = !open }) { Text(if (open) "Hide chat" else "💬", color = CommunityGlass.IceBlue) }
        if (open) chat()
    }
}
