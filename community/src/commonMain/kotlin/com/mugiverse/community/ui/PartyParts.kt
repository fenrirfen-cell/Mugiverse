package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.PartyTitle
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.Friend
import com.mugiverse.community.model.PartyEpisode
import com.mugiverse.community.model.PartyInfo
import com.mugiverse.community.model.PartyInvitation
import com.mugiverse.community.model.PublicProfile
import com.mugiverse.community.model.TitleCard
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Watch Party (owner-approved mockups, Dec 21): pick friends, pick a title, start; invitations also land in the chat.

/** Draws a poster from its web address; given by the app, which owns image loading. */
internal val LocalArtwork = staticCompositionLocalOf<@Composable (String, Modifier) -> Unit> { { _, _ -> } }

/** A title's poster, or its first letter while there is none. */
@Composable
internal fun Poster(controller: CommunityController, title: String, mediaKey: String?, width: Dp, height: Dp, url: String? = null) {
    val found by produceState(url, mediaKey, url) {
        if (url == null && mediaKey != null) value = runCatching { controller.publicTitle(mediaKey)?.artworkUrl }.getOrNull()
    }
    val shape = RoundedCornerShape(if (width > 70.dp) 16.dp else 11.dp)
    Box(
        Modifier.size(width, height).clip(shape).background(Brush.linearGradient(listOf(Color(0xFF1E5C8E), Color(0xFF081A33)))).border(1.dp, Color(0x1FFFFFFF), shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(title.take(1).uppercase(), color = FriendsLook.AccentSoft, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        found?.let { LocalArtwork.current(it, Modifier.fillMaxSize()) }
    }
}

private fun episodeLabel(season: Int?, episode: Int?): String? = if (season != null && episode != null) "Season $season, episode $episode" else null

/** "Live now", or when it starts. */
private fun partyTime(scheduledAt: Long?): String = if (scheduledAt == null || scheduledAt <= nowMs()) "Live now" else "Starts ${whenLabel(scheduledAt)}"

/** One friend to tap. */
@Composable
private fun FriendChoice(f: Friend, on: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(68.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Checkbox, onClick = onClick).semantics { selected = on }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val skin = LocalFriendsSkin.current
        if (skin != null) {
            SkinPick(skin, f.handle, on, { SkinFace(skin, f.avatar, 60.dp, f.activeRecently, ring = on) }) { Icon(Icons.Rounded.Check, contentDescription = null, tint = skin.onMain, modifier = Modifier.size(14.dp)) }
            return@Column
        }
        Box {
            FriendAvatar(f.avatar, active = f.activeRecently, size = 56.dp, dimmed = !on)
            if (on) Box(
                Modifier.align(Alignment.TopEnd).offset(3.dp, (-3).dp).size(22.dp).clip(CircleShape).background(Color(0xFF0C1F3D)).padding(2.5.dp).clip(CircleShape).background(FriendsLook.Accent),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Check, contentDescription = null, tint = FriendsLook.Ink, modifier = Modifier.size(13.dp)) }
        }
        Text(f.handle, color = if (on) CommunityGlass.Text else Color(0xFFA9BBD2), fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Friends as tappable faces: active first. */
@Composable
private fun FriendChoices(friends: List<Friend>, chosen: Set<String>, onChange: (Set<String>) -> Unit, onAdd: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        friends.sortedWith(compareByDescending<Friend> { it.activeRecently }.thenBy { it.handle.lowercase() }).forEach { f ->
            val on = f.id in chosen
            FriendChoice(f, on) { onChange(if (on) chosen - f.id else if (chosen.size < PARTY_GUESTS) chosen + f.id else chosen) }
        }
        if (onAdd != null) Column(
            Modifier.width(68.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = "Add a friend", onClick = onAdd).padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val skin = LocalFriendsSkin.current
            Box(if (skin != null) Modifier.size(60.dp).then(skin.key(CircleShape)) else Modifier.size(56.dp).clip(CircleShape).background(Color(0x147FDBFF)).border(1.5.dp, Color(0x807FDBFF), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = skin?.ink ?: FriendsLook.AccentSoft)
            }
            Text("Add", color = skin?.soft ?: Color(0xFFA9BBD2), fontSize = 13.sp)
        }
    }
}

/** 8 people watch together: you and 7 friends. */
internal const val PARTY_GUESTS = 7

// ------------------------------------------------------------------ the Watch Party tab

@Composable
internal fun PartiesPane(controller: CommunityController, open: (Screen) -> Unit, onAddFriend: () -> Unit, room: Dp, onInvites: (Int) -> Unit) {
    var invitations by remember { mutableStateOf<List<PartyInvitation>>(emptyList()) }
    var parties by remember { mutableStateOf<List<PartyInfo>>(emptyList()) }
    var friends by remember { mutableStateOf(controller.chats.friends?.friends.orEmpty()) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var code by rememberSaveable { mutableStateOf("") }
    var codeOpen by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var starting by remember { mutableStateOf(false) }
    var inviting by remember { mutableStateOf<PartyInfo?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun reload() {
        try {
            invitations = controller.call { it.partyInvitations() }
            onInvites(invitations.size)
            parties = controller.call { it.myParties() }
            error = null
        } catch (e: CommunityException) {
            error = e.message
        }
    }
    LaunchedEffect(Unit) {
        launch {
            runCatching { controller.call { it.friends() } }.onSuccess { controller.chats.friends = it; friends = it.friends }
        }
        while (true) {
            reload()
            delay(20_000)
        }
    }
    fun act(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CommunityException) {
                reload()
                error = e.message
            }
        }
    }
    Refreshable(controller, Modifier.fillMaxSize(), onRefresh = { reload() }) { Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState().withToTop()).padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = room).imePadding(),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        error?.let { Text(it, color = warnNow, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp)) }
        invitations.forEach { inv ->
            Column(Modifier.fillMaxWidth().panelNow(Modifier.heroCard()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${inv.host?.handle ?: "A friend"} invited you", color = LocalFriendsSkin.current?.ink ?: FriendsLook.Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    Poster(controller, inv.title, inv.mediaKey, 50.dp, 70.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(inv.title, color = inkNow, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(partyTime(inv.scheduledAt), color = LocalFriendsSkin.current?.soft ?: Color(0xFFE3E9F1), fontSize = 15.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MainButton("Join", Modifier.weight(1f)) {
                        act {
                            val party = controller.call { it.acceptPartyInvite(inv.partyId) }
                            inv.scheduledAt?.let { at -> if (at > nowMs()) controller.remindParty(party.id, at) }
                            open(Screen.Party(party.id))
                        }
                    }
                    SoftButton("Not now", Modifier.weight(1f).heightIn(min = 48.dp)) { act { controller.call { it.declinePartyInvite(inv.partyId) }; reload() } }
                }
            }
        }

        val skin = LocalFriendsSkin.current
        if (skin != null) {
            // the picture is the one you watched last, which is also what the sheet starts with
            var last by remember { mutableStateOf<PartyTitle?>(null) }
            LaunchedEffect(Unit) { last = runCatching { controller.recentTitles() }.getOrNull()?.firstOrNull() }
            SkinPictureCard(skin, controller, last?.mediaKey, last?.artworkUrl, tall = 430.dp) { on ->
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Start a party", color = on.ink, fontSize = 29.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                        Text(if (friends.isEmpty()) "Add a friend to watch with" else "Tap who you want to watch with", color = on.soft, fontSize = 15.sp)
                    }
                    FriendChoices(friends, chosen, { chosen = it }, onAddFriend)
                    MainButton("Pick something to watch", Modifier.fillMaxWidth()) { starting = true }
                }
            }
        } else Column(Modifier.fillMaxWidth().heroCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Start a party", color = CommunityGlass.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(if (friends.isEmpty()) "Add a friend to watch with" else "Tap who you want to watch with", color = Color(0xFFE3E9F1), fontSize = 15.sp)
            }
            FriendChoices(friends, chosen, { chosen = it }, onAddFriend)
            MainButton("Pick something to watch", Modifier.fillMaxWidth()) { starting = true }
        }

        if (parties.isNotEmpty()) {
            FriendsPart("Your parties")
            parties.forEach { p ->
                Column(Modifier.fillMaxWidth().panelNow(Modifier.groupCard()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                        Poster(controller, p.title, p.mediaKey, 48.dp, 68.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(p.title, color = inkNow, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(partyTime(p.scheduledAt) + if (p.youAreHost) ", you host" else "", color = LocalFriendsSkin.current?.soft ?: Color(0xFFE3E9F1), fontSize = 15.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy((-9).dp)) { p.profiles.take(3).forEach { PresetAvatar(it.avatar, 28.dp) } }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (p.youAreHost) SoftButton("Invite", Modifier.weight(1f).heightIn(min = 48.dp)) { inviting = p }
                        MainButton("Open", Modifier.weight(1f)) { open(Screen.Party(p.id)) }
                    }
                }
            }
        }

        Column(Modifier.fillMaxWidth().panelNow(Modifier.glassCard())) {
            if (skin != null) SkinChoice(skin, Icons.Rounded.Key, "Join with a code", "A friend gives you the code", { codeOpen = !codeOpen }) else Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { codeOpen = !codeOpen }.heightIn(min = 52.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Rounded.Key, null, tint = CommunityGlass.Text, modifier = Modifier.size(22.dp))
                Text("Join with a code", color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = FriendsLook.Muted)
            }
            if (codeOpen) Row(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = code, onValueChange = { code = it.uppercase().take(24) }, singleLine = true, shape = CommunityGlass.Pill,
                    placeholder = { Text("Invitation code", color = softNow) }, colors = glassFieldColors(), modifier = Modifier.weight(1f),
                )
                MainButton("Join", enabled = code.length >= 10) { act { open(Screen.Party(controller.call { it.joinParty(code.trim()) }.id)) } }
            }
        }
        Text("Everyone uses their own source. Links, files and accounts are never shared.", color = softNow, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
    } }
    if (starting) OwnColors { StartPartySheet(controller, friends, chosen, chatId = null, hosting = parties.firstOrNull { it.youAreHost }, onDismiss = { starting = false }) { starting = false; open(it) } }
    inviting?.let { p -> OwnColors { InviteToPartyDialog(controller, p, null, onDismiss = { inviting = null }) { inviting = null; scope.launch { reload() } } } }
}

// ------------------------------------------------------------------ start and invite

/** When a party starts. [at] null = now. */
private data class StartTime(val label: String, val at: Long?)

/**
 * What to watch, when, and who's invited, in one sheet. [chatId]: opened from that chat, so its invitation card goes
 * there; otherwise every invited friend gets it in their own chat with you.
 */
@Composable
internal fun StartPartySheet(
    controller: CommunityController,
    friends: List<Friend>,
    chosenAtFirst: Set<String>,
    chatId: String?,
    hosting: PartyInfo?,
    onDismiss: () -> Unit,
    onStarted: (Screen) -> Unit,
) {
    var chosen by remember { mutableStateOf(chosenAtFirst) }
    var changing by remember { mutableStateOf(false) }
    var recent by remember { mutableStateOf<List<PartyTitle>?>(null) }
    var results by remember { mutableStateOf<List<PartyTitle>?>(null) }
    var query by remember { mutableStateOf("") }
    var pick by remember { mutableStateOf<PartyTitle?>(null) }
    var season by remember { mutableStateOf(1) }
    var episode by remember { mutableStateOf(1) }
    var time by remember { mutableStateOf(StartTime("Now", null)) }
    var pickingTime by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun choose(t: PartyTitle) {
        pick = t
        season = t.season ?: 1
        episode = t.episode ?: 1
    }
    LaunchedEffect(Unit) {
        val list = runCatching { controller.recentTitles() }.getOrDefault(emptyList())
        recent = list
        if (pick == null && query.isBlank()) list.firstOrNull()?.let(::choose)
    }
    LaunchedEffect(query) {
        if (query.isBlank()) {
            results = null
            return@LaunchedEffect
        }
        delay(400)
        results = runCatching { controller.searchTitles(query.trim()) }.getOrDefault(emptyList())
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0C1D3A), contentColor = CommunityGlass.Text,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(start = 18.dp, end = 18.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("What are you watching?", color = CommunityGlass.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = query, onValueChange = { query = it.take(80) }, singleLine = true, shape = CommunityGlass.Pill, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search movies, shows, anime", color = FriendsLook.Muted) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = FriendsLook.Muted) },
            )
            val searching = query.isNotBlank()
            val shown = if (searching) results else recent
            Text(if (searching) "Results" else "Continue watching", color = Color(0xFFDCE8F7), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            when {
                shown == null -> Box(Modifier.fillMaxWidth().heightIn(min = 150.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = FriendsLook.Accent, modifier = Modifier.size(28.dp)) }
                shown.isEmpty() -> Text(if (searching) "Nothing found. Check the spelling, or try another name." else "Nothing here yet. Search for a title above.", color = FriendsLook.Muted, fontSize = 14.sp)
                else -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    shown.forEach { t -> TitleChoice(controller, t, on = pick?.mediaKey == t.mediaKey) { choose(t) } }
                }
            }
            // keeps the choice in view while the list shows something else
            pick?.let { p ->
                if (shown != null && shown.none { it.mediaKey == p.mediaKey }) Text("Picked: ${p.title}", color = FriendsLook.AccentSoft, fontSize = 14.sp)
                if (p.mediaType != "movie") Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Stepper("Season", season, Modifier.weight(1f)) { season = it }
                    Stepper("Episode", episode, Modifier.weight(1f)) { episode = it }
                }
            }
            Text("When", color = Color(0xFFDCE8F7), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val now = remember { nowMs() }
                val tonight = remember { localTimeAt(0, 20, 0) }
                val options = listOfNotNull(StartTime("Now", null), StartTime("In 1 hour", now + 3_600_000), StartTime("Tonight, ${clockLabel(tonight)}", tonight).takeIf { tonight > now + 3_600_000 })
                options.forEach { o -> GlassPill(o.label, time == o) { time = o } }
                val own = time !in options
                GlassPill(if (own) time.label else "Pick a time", own) { pickingTime = true }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0x127FDBFF)).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val names = friends.filter { it.id in chosen }.map { it.handle }
                    Text(
                        when (names.size) {
                            0 -> "Nobody invited yet"
                            1 -> "${names[0]} gets an invitation"
                            2 -> "${names[0]} and ${names[1]} get an invitation"
                            else -> "${names[0]}, ${names[1]} and ${names.size - 2} more get an invitation"
                        },
                        color = Color(0xFFDCE8F7), fontSize = 14.sp, modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { changing = !changing }) { Text(if (changing) "Done" else "Change", color = FriendsLook.Accent, fontWeight = FontWeight.SemiBold) }
                }
                if (changing) FriendChoices(friends, chosen, { chosen = it }, null)
            }
            if (hosting != null) Text("Starting a new party ends your party for ${hosting.title}.", color = CommunityGlass.Warning, fontSize = 13.sp)
            error?.let { Text(it, color = CommunityGlass.Warning, fontSize = 13.sp) }
            val guests = chosen.size
            MainButton(
                when {
                    busy -> "Starting…"
                    guests == 0 -> if (time.at == null) "Start party" else "Plan party"
                    else -> (if (time.at == null) "Start" else "Plan") + " and invite $guests " + if (guests == 1) "friend" else "friends"
                },
                Modifier.fillMaxWidth(), enabled = pick != null && !busy,
            ) {
                val p = pick ?: return@MainButton
                busy = true
                scope.launch {
                    try {
                        val ep = if (p.mediaType == "movie") null else PartyEpisode(season, episode)
                        val created = controller.call { it.createParty(p.mediaKey, p.mediaType, p.title, "general", ep, chosen.toList(), time.at) }
                        time.at?.let { controller.remindParty(created.party.id, it) }
                        controller.sendInviteCards(created.party.id, ep, chosen.toList(), chatId)
                        onStarted(Screen.Party(created.party.id, created.code))
                    } catch (e: CommunityException) {
                        error = e.message
                        busy = false
                    }
                }
            }
        }
    }
    if (pickingTime) PartyTimeDialog(onDismiss = { pickingTime = false }) { pickingTime = false; time = it }
}

@Composable
private fun TitleChoice(controller: CommunityController, t: PartyTitle, on: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.width(104.dp).clip(shape).clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box {
            Poster(controller, t.title, t.mediaKey, 104.dp, 150.dp, t.artworkUrl)
            if (on) {
                Box(Modifier.size(104.dp, 150.dp).border(2.5.dp, FriendsLook.Accent, shape))
                Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(26.dp).clip(CircleShape).background(FriendsLook.Accent), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = FriendsLook.Ink, modifier = Modifier.size(16.dp))
                }
            }
        }
        Text(t.title, color = CommunityGlass.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (t.mediaType == "movie") "Movie" else if (t.season != null && t.episode != null) "S${t.season}, episode ${t.episode}" else "Show", color = FriendsLook.Muted, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun Stepper(label: String, value: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    Row(
        modifier.heightIn(min = 48.dp).clip(CommunityGlass.Pill).background(Color(0x0DFFFFFF)).border(1.dp, Color(0x1FFFFFFF), CommunityGlass.Pill),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(onClick = { onChange((value - 1).coerceAtLeast(1)) }) { Icon(Icons.Rounded.Remove, contentDescription = "$label down", tint = FriendsLook.AccentSoft) }
        Text("$label $value", color = CommunityGlass.Text, fontSize = 14.sp, maxLines = 1)
        IconButton(onClick = { onChange((value + 1).coerceAtMost(if (label == "Season") 200 else 5000)) }) { Icon(Icons.Rounded.Add, contentDescription = "$label up", tint = FriendsLook.AccentSoft) }
    }
}

/** A day in the next week and a time. */
@Composable
private fun PartyTimeDialog(onDismiss: () -> Unit, onPick: (StartTime) -> Unit) {
    var day by remember { mutableStateOf(0) }
    val clock = rememberTimePickerState(initialHour = 20, initialMinute = 0)
    val at = localTimeAt(day, clock.hour, clock.minute)
    fun name(d: Int) = when (d) {
        0 -> "Today"
        1 -> "Tomorrow"
        else -> dateLabel(localTimeAt(d, 12, 0))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0C1D3A),
        title = { Text("When does it start?", color = CommunityGlass.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..7).forEach { d -> GlassPill(name(d), day == d) { day = d } }
                }
                TimePicker(clock)
                if (at <= nowMs()) Text("That time has passed. Pick a later one.", color = CommunityGlass.Warning, fontSize = 13.sp)
            }
        },
        confirmButton = {
            val ok = at > nowMs()
            TextButton(enabled = ok, onClick = { onPick(StartTime("${name(day)}, ${clockLabel(at)}", at)) }) { Text("Set time", color = if (ok) CommunityGlass.IceBlue else FriendsLook.Muted) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = CommunityGlass.TextMuted) } },
    )
}

/** Invites more friends to a party you host; the card lands in their chats. */
@Composable
internal fun InviteToPartyDialog(controller: CommunityController, party: PartyInfo, episode: PartyEpisode?, onDismiss: () -> Unit, onInvited: (PartyInfo) -> Unit) {
    var friends by remember { mutableStateOf(controller.chats.friends?.friends) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { runCatching { controller.call { it.friends() } }.onSuccess { controller.chats.friends = it; friends = it.friends } }
    val already = (party.members + party.invited.map { it.id }).toSet()
    val left = (party.maxMembers - already.size).coerceAtLeast(0)
    val list = friends?.filter { it.id !in already }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0C1D3A),
        title = { Text("Invite friends", color = CommunityGlass.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    list == null -> Text("Loading your friends…", color = FriendsLook.Muted)
                    list.isEmpty() && !friends.isNullOrEmpty() -> Text("All your friends are already invited.", color = CommunityGlass.Text)
                    left == 0 -> Text("This party is full.", color = CommunityGlass.Text)
                    else -> FriendPicker(list, chosen, left) { chosen = it }
                }
                error?.let { Text(it, color = CommunityGlass.Warning, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            val ok = chosen.isNotEmpty() && !busy
            TextButton(enabled = ok, onClick = {
                busy = true
                scope.launch {
                    try {
                        val updated = controller.call { it.inviteToParty(party.id, chosen.toList()) }
                        controller.sendInviteCards(party.id, episode, chosen.toList(), null)
                        onInvited(updated)
                    } catch (e: CommunityException) {
                        error = e.message
                        busy = false
                    }
                }
            }) { Text("Invite", color = if (ok) CommunityGlass.IceBlue else FriendsLook.Muted) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = CommunityGlass.TextMuted) } },
    )
}

/**
 * Watch Party from inside a chat: the people in it who are your friends are already picked. While you host a party,
 * it first offers to invite them to that one.
 */
@Composable
internal fun ChatPartySheet(controller: CommunityController, chatId: String, people: List<PublicProfile>, group: Boolean, open: (Screen) -> Unit, onSent: () -> Unit, onDismiss: () -> Unit) {
    var friends by remember { mutableStateOf<List<Friend>?>(null) }
    var hosting by remember { mutableStateOf<PartyInfo?>(null) }
    var fresh by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        try {
            hosting = controller.call { it.myParties() }.firstOrNull { it.youAreHost }
            val overview = controller.call { it.friends() }
            controller.chats.friends = overview
            friends = overview.friends
        } catch (e: CommunityException) {
            error = e.message
        }
    }
    val f = friends
    val here = f.orEmpty().filter { x -> people.any { it.id == x.id } }.map { it.id }.take(PARTY_GUESTS).toSet()
    val h = hosting
    if (f == null || (h != null && !fresh)) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Color(0xFF0C1D3A),
            title = { Text("Watch Party", color = CommunityGlass.Text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (f != null && h != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Poster(controller, h.title, h.mediaKey, 44.dp, 62.dp)
                            Text("You're already hosting ${h.title}.", color = CommunityGlass.Text, modifier = Modifier.weight(1f))
                        }
                        MainButton(if (group) "Invite this chat" else "Invite ${people.firstOrNull()?.handle ?: "your friend"}", Modifier.fillMaxWidth(), enabled = !busy) {
                            busy = true
                            scope.launch {
                                try {
                                    val already = (h.members + h.invited.map { it.id }).toSet()
                                    val new = here.filter { it !in already }.take((h.maxMembers - already.size).coerceAtLeast(0))
                                    if (new.isNotEmpty()) controller.call { it.inviteToParty(h.id, new) }
                                    controller.postInviteCard(h.id, null, chatId)
                                    onSent()
                                } catch (e: CommunityException) {
                                    error = e.message
                                    busy = false
                                }
                            }
                        }
                        SoftButton("Start a new party instead", Modifier.fillMaxWidth().heightIn(min = 48.dp)) { fresh = true }
                    } else if (error == null) {
                        Text("One moment…", color = FriendsLook.Muted)
                    }
                    error?.let { Text(it, color = CommunityGlass.Warning, fontSize = 13.sp) }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    } else {
        StartPartySheet(controller, f, here, chatId, h, onDismiss, onStarted = open)
    }
}

// ------------------------------------------------------------------ the invitation inside a chat

/** What a chat's invitation cards need: where each party stands for you, and people's names. */
internal class PartyCards(
    val states: Map<String, String> = emptyMap(),
    val nameOf: (String) -> String = { "A friend" },
    /** The other person in a two-person chat. */
    val friend: String? = null,
    val onAnswered: (partyId: String, state: String) -> Unit = { _, _ -> },
)

internal val LocalPartyCards = staticCompositionLocalOf { PartyCards() }

@Composable
internal fun PartyCardView(controller: CommunityController, card: TitleCard, author: String, mine: Boolean, open: (Screen) -> Unit) {
    val cards = LocalPartyCards.current
    val id = card.partyId ?: return
    val title = card.titles.firstOrNull() ?: return
    val state = cards.states[id]
    var busy by remember(id) { mutableStateOf(false) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun act(block: suspend () -> Unit) {
        busy = true
        error = null
        scope.launch {
            try {
                block()
            } catch (e: CommunityException) {
                error = e.message
            }
            busy = false
        }
    }
    Column(Modifier.width(254.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (mine) cards.friend?.let { "You invited $it" } ?: "You started a party" else if (cards.friend != null) "${cards.nameOf(author)} invited you" else "${cards.nameOf(author)} started a party",
            color = FriendsLook.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Poster(controller, title.title, title.mediaKey, 50.dp, 70.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title.title, color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(episodeLabel(card.season, card.episode) ?: if (title.format == "movie") "Movie" else "Show", color = Color(0xFF9DB2CC), fontSize = 13.sp)
                if (state == "invited" || state == "joined") Text(partyTime(card.scheduledAt), color = FriendsLook.OnlineText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        when (state) {
            "invited" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MainButton("Join", Modifier.weight(1.3f), enabled = !busy) {
                    act {
                        controller.call { it.acceptPartyInvite(id) }
                        cards.onAnswered(id, "joined")
                        card.scheduledAt?.let { at -> if (at > nowMs()) controller.remindParty(id, at) }
                        open(Screen.Party(id))
                    }
                }
                SoftButton("Not now", Modifier.weight(1f).heightIn(min = 48.dp)) { if (!busy) act { controller.call { it.declinePartyInvite(id) }; cards.onAnswered(id, "closed") } }
            }
            "joined" -> MainButton("Open party", Modifier.fillMaxWidth()) { open(Screen.Party(id)) }
            "ended" -> Text("This party has ended", color = Color(0xFFA9BBD2), fontSize = 14.sp)
            "closed" -> Text("This invitation isn't open for you", color = Color(0xFFA9BBD2), fontSize = 14.sp)
            else -> {}
        }
        error?.let { Text(it, color = CommunityGlass.Warning, fontSize = 13.sp) }
    }
}
