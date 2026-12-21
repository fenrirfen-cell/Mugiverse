package com.mugiverse.community.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.graphics.Color
import com.mugiverse.community.model.PartyInfo
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.api.LinkedDevice
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.CommunityConfig
import com.mugiverse.community.model.ConversationInfo
import com.mugiverse.community.model.ConversationSummary
import com.mugiverse.community.model.Friend
import com.mugiverse.community.model.FriendLookup
import com.mugiverse.community.model.FriendsOverview
import com.mugiverse.community.model.Me
import com.mugiverse.community.model.NewConversation
import com.mugiverse.community.model.NewPost
import com.mugiverse.community.model.PartyInvitation
import com.mugiverse.community.model.ReadingGoal
import com.mugiverse.community.model.StoryIdentity
import com.mugiverse.community.model.TitleCard
import com.mugiverse.community.qr.FriendQrCode
import com.mugiverse.community.qr.friendCodeFrom
import com.mugiverse.community.qr.rememberQrScanner
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

// MugiVerse Friends: chats, friends (codes and QR), Watch Party invitations, new chats, chat
// details, and sharing titles inside MugiVerse. Nothing here shares anything outside the app:
// no share sheet, links, social accounts or contacts.

private enum class FriendsTab(val label: String) { Chats("Chats"), People("Friends"), Parties("Watch Party") }

/** Story formats a member can pick for Story Rooms and shared titles. */
internal val STORY_FORMATS = listOf(
    "movie" to "Movie", "tv" to "TV show", "anime" to "Anime", "asian_drama" to "Asian drama", "manga" to "Manga", "manhwa" to "Manhwa",
    "manhua" to "Manhua", "webtoon" to "Webtoon", "light_novel" to "Light novel", "web_novel" to "Web novel", "novel" to "Novel",
    "comic" to "Comic", "original_web_novel" to "Original web novel", "other" to "Other",
)

internal fun formatLabel(format: String) = STORY_FORMATS.firstOrNull { it.first == format }?.second ?: format

@OptIn(ExperimentalTime::class)
internal fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

/** "today", "yesterday", "5 days ago" for past times. */
internal fun agoLabel(at: Long): String {
    val days = (nowMs() - at) / 86_400_000L
    return when {
        days < 1 -> "today"
        days < 2 -> "yesterday"
        else -> "$days days ago"
    }
}

internal fun whenLabel(at: Long): String {
    val minutes = (at - nowMs()) / 60_000
    return when {
        minutes < -1 -> "started"
        minutes < 1 -> "now"
        minutes < 60 -> "in ${minutes} min"
        minutes < 48 * 60 -> "in ${minutes / 60} h"
        else -> "in ${minutes / (24 * 60)} days"
    }
}

internal fun chatTitle(c: ConversationSummary): String = when {
    c.kind == "dm" -> c.with.firstOrNull()?.handle ?: "Chat"
    !c.title.isNullOrBlank() -> c.title
    c.story != null -> c.story.title
    else -> c.with.joinToString(", ") { it.handle }.ifBlank { "Group" }
}

internal fun chatTitle(c: ConversationInfo, me: Me): String = when {
    c.kind == "dm" -> c.members.firstOrNull { it.id != me.id }?.handle ?: "Chat"
    !c.title.isNullOrBlank() -> c.title
    c.story != null -> c.story.title
    else -> "Group"
}

private fun kindLabel(kind: String) = when (kind) {
    "dm" -> "Message"
    "group" -> "Group"
    "story" -> "Story Room"
    "reading" -> "Reading Together"
    else -> kind
}

/**
 * Friends home. On wide screens (tablets, unfolded Folds, landscape) chats and the open chat sit
 * side by side; on phones the chat opens full screen.
 */
@Composable
internal fun FriendsHome(controller: CommunityController, me: Me, config: CommunityConfig, open: (Screen) -> Unit, back: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(FriendsTab.Chats) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val unread by controller.unread.collectAsState()
    LaunchedEffect(Unit) {
        // Light background check while Friends is open (no push service).
        while (true) {
            controller.refreshUnread()
            delay(60_000)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        val list: @Composable (Modifier) -> Unit = { modifier ->
            // owner Dec 20: the title sat under the status bar (clock, notifications); it starts below it now
            Column(modifier.friendsPage().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars)) {
                // Friends redesign (owner-approved mockup, Dec 21): MugiVerse wordmark, round icon buttons, segmented tabs
                Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            append("Mugi")
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = FriendsLook.Accent)); append("Verse"); pop()
                        },
                        color = CommunityGlass.Text, fontSize = 25.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                    )
                    HeaderIcon(Icons.Rounded.IosShare, "Send my extensions") { open(Screen.ShareExtensions) }
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.clip(CircleShape).background(FriendsLook.RingOnline).padding(2.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Your Friends account") { open(Screen.Account) }) {
                        PresetAvatar(me.avatar, 38.dp)
                    }
                }
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(CommunityGlass.Pill).background(FriendsLook.CardFill)
                        .border(1.dp, FriendsLook.CardRim, CommunityGlass.Pill).padding(5.dp),
                ) {
                    FriendsTab.entries.forEach { t ->
                        val badge = when (t) {
                            FriendsTab.Chats -> unread.chats
                            FriendsTab.People -> unread.requests
                            FriendsTab.Parties -> 0
                        }
                        val on = t == tab
                        Row(
                            Modifier.weight(1f).heightIn(min = 42.dp).clip(CommunityGlass.Pill)
                                .then(if (on) Modifier.background(FriendsLook.MainButton) else Modifier)
                                .clickable(role = Role.Tab) { tab = t },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                if (badge > 0) "${t.label} · $badge" else t.label, maxLines = 1,
                                color = if (on) FriendsLook.Ink else Color(0xFF9DB2CC), fontSize = 14.sp,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
                when (tab) {
                    FriendsTab.Chats -> ChatsPane(controller, config, selected, me) { id -> if (wide) selected = id else open(Screen.Conversation(id)) }
                    FriendsTab.People -> PeoplePane(controller, open, me)
                    FriendsTab.Parties -> PartiesPane(controller, open)
                }
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                list(Modifier.width(380.dp).fillMaxHeight())
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    val id = selected
                    if (id == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Choose a chat", color = CommunityGlass.TextMuted) }
                    } else {
                        ConversationScreen(controller, id, me, config, open, back = { selected = null })
                    }
                }
            }
        } else {
            list(Modifier.fillMaxSize())
        }
    }
}

@Composable
internal fun HeaderIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(Color(0x0DFFFFFF)).border(1.dp, Color(0x1AFFFFFF), CircleShape)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = description, tint = CommunityGlass.Text, modifier = Modifier.size(19.dp)) }
}

@Composable
private fun ChatsPane(controller: CommunityController, config: CommunityConfig, selected: String?, me: Me, onOpen: (String) -> Unit) {
    // what was last seen shows at once (coming back from a chat), then it refreshes
    var chats by remember { mutableStateOf(controller.chats.conversations) }
    var error by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            try {
                chats = controller.call { it.conversations() }
                controller.chats.conversations = chats
                error = null
            } catch (e: CommunityException) {
                error = e.message
            }
            delay(30_000)
        }
    }
    Column(Modifier.fillMaxSize()) {
        error?.let { Notice(it, warning = true) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val list = chats
            item {
                // Friends redesign: the chats in one highlighted card (no message previews: nothing slips past Spoiler Shield)
                Column(Modifier.fillMaxWidth().heroCard().padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
                    val unreadCount = list.orEmpty().count { it.unread && !it.muted }
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CardTitle("Chats", list?.size, Modifier.weight(1f))
                        if (unreadCount > 0) StatusChip("$unreadCount unread", green = false)
                        RoundAddButton("New chat") { creating = true }
                    }
                    if (list != null && list.isEmpty()) {
                        Text(
                            "No chats yet. Message a friend, or start a group, a Story Room or Reading Together.",
                            color = FriendsLook.Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp),
                        )
                    }
                    list.orEmpty().forEachIndexed { i, c ->
                        if (i > 0) RowDivider(start = 68.dp)
                        val fresh = c.unread && !c.muted
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .then(if (c.id == selected) Modifier.background(Color(0x14FFFFFF)) else Modifier)
                                .clickable(role = Role.Button) { onOpen(c.id) }.padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (c.kind == "dm") FriendAvatar(c.with.firstOrNull()?.avatar ?: "avatar_01", active = false, dimmed = false)
                            else IconTile(if (c.story != null) Icons.Rounded.AutoStories else Icons.Rounded.Groups, size = 52.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(chatTitle(c), color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = if (fresh) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    buildString {
                                        append(kindLabel(c.kind))
                                        c.story?.let { append(" · ${formatLabel(it.format)}") }
                                        if (c.muted) append(" · muted")
                                        if (c.paused) append(" · paused for now")
                                    },
                                    color = if (fresh) Color(0xFFD6E1EE) else FriendsLook.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (fresh) Box(Modifier.size(10.dp).clip(CircleShape).background(FriendsLook.MainButton))
                        }
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().dashedCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Start something", color = CommunityGlass.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("A group, a Story Room or Reading Together", color = FriendsLook.Muted, fontSize = 12.sp)
                    }
                    SoftButton("New chat or room", Modifier.fillMaxWidth()) { creating = true }
                }
            }
            item { InviteFriendCard(controller, me) }
        }
    }
    if (creating) NewChatDialog(controller, preset = null, onDismiss = { creating = false }) { info ->
        creating = false
        controller.chats.update(info.id) { it.copy(info = info) }
        onOpen(info.id)
    }
}

@Composable
private fun PeoplePane(controller: CommunityController, open: (Screen) -> Unit, me: Me) {
    var data by remember { mutableStateOf(controller.chats.friends) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var code by rememberSaveable { mutableStateOf("") }
    var showQr by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<String, FriendLookup>?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun reload() {
        try {
            data = controller.call { it.friends() }
            controller.chats.friends = data
            error = null
            controller.refreshUnread()
        } catch (e: CommunityException) {
            error = e.message
        }
    }

    fun lookup(raw: String) {
        val normalized = friendCodeFrom(raw)
        if (normalized == null) {
            error = "That doesn't look like a friend code."
            return
        }
        scope.launch {
            try {
                confirm = normalized to controller.call { it.lookupFriend(normalized) }
                error = null
            } catch (e: CommunityException) {
                error = e.message
            }
        }
    }

    // Linked TVs
    var devices by remember { mutableStateOf<List<LinkedDevice>>(emptyList()) }
    var tvCode by rememberSaveable { mutableStateOf("") }
    var linkConfirm by remember { mutableStateOf<Pair<String, String>?>(null) } // code to label
    suspend fun reloadDevices() { runCatching { devices = controller.call { it.devices() }.devices } }
    fun previewTv(raw: String) {
        scope.launch {
            try {
                linkConfirm = raw to controller.call { it.previewLink(raw) }.label
                error = null
            } catch (e: CommunityException) {
                error = e.message
            }
        }
    }
    val scan = rememberQrScanner { scanned ->
        when {
            scanned == null -> Unit
            scanned.trim().uppercase().startsWith("MUGILINK:") -> previewTv(scanned.trim())
            else -> lookup(scanned)
        }
    }
    LaunchedEffect(Unit) { reload(); reloadDevices() }

    // Friends redesign (owner-approved mockup, Dec 21): Friends first (with requests, and "+" to add), an invite card
    // while the list is short, then one "Settings & sharing" card: active status, TVs, and the friend code (hidden).
    var adding by rememberSaveable { mutableStateOf(false) }
    var showCode by rememberSaveable { mutableStateOf(false) }
    var tvsOpen by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        error?.let { Text(it, color = CommunityGlass.Warning, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp)) }
        info?.let { Text(it, color = FriendsLook.AccentSoft, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp)) }
        val d = data

        Column(Modifier.fillMaxWidth().heroCard().padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
            val online = d?.friends.orEmpty().count { it.activeRecently }
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CardTitle("Friends", d?.friends?.size, Modifier.weight(1f))
                if (online > 0) StatusChip("$online online", green = true)
                RoundAddButton(if (adding) "Close add a friend" else "Add a friend") { adding = !adding }
            }
            if (adding) {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x38000000)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = code, onValueChange = { code = it.take(40) }, singleLine = true, shape = CommunityGlass.Pill,
                            placeholder = { Text("Friend's code") }, colors = glassFieldColors(), modifier = Modifier.weight(1f),
                            trailingIcon = { IconButton(onClick = scan) { Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan a QR code (asks for the camera)", tint = FriendsLook.AccentSoft) } },
                        )
                        MainButton("Find", enabled = code.isNotBlank()) { lookup(code) }
                    }
                }
            }
            if (d != null && d.incoming.isNotEmpty()) {
                Text("REQUESTS", color = FriendsLook.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp))
                d.incoming.forEach { r ->
                    CardPersonRow(r.from?.handle ?: "member", r.from?.avatar ?: "avatar_01", "Wants to be friends", active = false) {
                        MainButton("Accept", compact = true) { scope.launch { runCatching { controller.call { it.answerFriendRequest(r.id, true) } }.onFailure { error = it.message }; reload() } }
                        IconButton(onClick = { scope.launch { runCatching { controller.call { it.answerFriendRequest(r.id, false) } }; reload() } }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Decline", tint = FriendsLook.Muted)
                        }
                    }
                }
                RowDivider(start = 4.dp)
            }
            if (d != null && d.outgoing.isNotEmpty()) {
                d.outgoing.forEach { r ->
                    CardPersonRow(r.to?.handle ?: "member", r.to?.avatar ?: "avatar_01", "Request sent", active = false) {
                        SoftButton("Cancel") { scope.launch { runCatching { controller.call { it.cancelFriendRequest(r.id) } }; reload() } }
                    }
                }
                RowDivider(start = 4.dp)
            }
            if (d != null && d.friends.isEmpty()) {
                Text("No friends yet. Press + to add one with their code or QR.", color = FriendsLook.Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 10.dp))
            }
            // online first, then by name
            d?.friends.orEmpty().sortedWith(compareByDescending<Friend> { it.activeRecently }.thenBy { it.handle.lowercase() }).forEachIndexed { i, f ->
                if (i > 0) RowDivider(start = 68.dp)
                FriendRow(controller, f, open, onChanged = { scope.launch { reload() } }, onError = { error = it })
            }
        }

        // While the list is short: invite people (goes away from 3 friends on)
        if (d != null && d.friends.size < 3) InviteFriendCard(controller, me, promo = true)

        GroupLabel("Settings & sharing")
        Column(Modifier.fillMaxWidth().groupCard()) {
            SettingRow(
                "Show when I'm active", "Friends see only \"active recently\"",
                tile = { IconTile(Icons.Rounded.Shield) },
            ) {
                Switch(
                    checked = d?.showActivity == true, enabled = d != null,
                    onCheckedChange = { on -> scope.launch { runCatching { controller.call { it.setPresence(on) } }; reload() } },
                    colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF5CC4F5), checkedThumbColor = Color.White, uncheckedTrackColor = Color(0x1AFFFFFF), uncheckedBorderColor = Color(0x24FFFFFF)),
                )
            }
            RowDivider()
            SettingRow(
                "Your TVs",
                if (devices.isEmpty()) "Watch with friends on a TV" else devices.joinToString { it.label } + " · linked",
                tile = { IconTile(Icons.Rounded.Tv) },
            ) { SoftButton(if (tvsOpen) "Close" else "Link TV") { tvsOpen = !tvsOpen } }
            if (tvsOpen) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    devices.forEach { tv ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0x38000000)).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(tv.label, color = CommunityGlass.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Last used ${agoLabel(tv.lastSeenAt)}", color = FriendsLook.Muted, fontSize = 12.sp, maxLines = 1)
                            }
                            // "Send my extensions" to this TV: it shows them within a minute while MugiVerse TV is open.
                            SoftButton("Send extensions") {
                                scope.launch {
                                    val pack = runCatching { controller.extensionsPack() }.getOrNull()
                                    if (pack == null) { info = "This phone has no extensions to send yet."; return@launch }
                                    runCatching { controller.call { it.sendExtensionsToDevice(tv.id, pack) } }
                                        .onSuccess { info = "Sent to ${tv.label}. Open MugiVerse TV there: your extensions show up within a minute." }
                                        .onFailure { error = it.message }
                                }
                            }
                            TextButton(onClick = {
                                scope.launch {
                                    runCatching { controller.call { it.unlinkDevice(tv.id) } }.onFailure { error = it.message }
                                    info = "${tv.label} was unlinked and signed out."
                                    reloadDevices()
                                }
                            }) { Text("Unlink", color = FriendsLook.Muted, fontSize = 13.sp) }
                        }
                    }
                    Text("On the TV: MugiVerse TV → Social → Link this TV. Scan its QR or type the code.", color = FriendsLook.Muted, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = tvCode, onValueChange = { tvCode = it.take(20) }, singleLine = true, shape = CommunityGlass.Pill,
                            placeholder = { Text("TV code") }, colors = glassFieldColors(), modifier = Modifier.weight(1f),
                            trailingIcon = { IconButton(onClick = scan) { Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan the TV's QR code (asks for the camera)", tint = FriendsLook.AccentSoft) } },
                        )
                        MainButton("Link", enabled = tvCode.isNotBlank()) { previewTv(tvCode) }
                    }
                }
            }
            RowDivider()
            SettingRow(
                "Your friend code", if (showCode) "Share it only with people you know" else "Hidden until you show it",
                tile = { IconTile(letter = "M") },
                onClick = { showCode = !showCode; if (!showCode) showQr = false },
            ) { SoftButton(if (showCode) "Hide" else "Show") { showCode = !showCode; if (!showCode) showQr = false } }
            if (showCode && d != null) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp).fillMaxWidth().heroCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(d.code, color = CommunityGlass.Text, fontSize = 27.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, maxLines = 1)
                    Text("Give it only to people you know. It works only inside MugiVerse.", color = FriendsLook.Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MainButton(if (showQr) "Hide QR" else "Show QR", Modifier.weight(1f)) { showQr = !showQr }
                        SoftButton("New code", Modifier.weight(1f).heightIn(min = 48.dp)) {
                            scope.launch {
                                try {
                                    controller.call { it.rotateFriendCode() }
                                    info = "Your old code stopped working."
                                    reload()
                                } catch (e: CommunityException) {
                                    error = e.message
                                }
                            }
                        }
                    }
                    if (showQr) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { FriendQrCode(d.code) }
                }
            }
        }
    }

    linkConfirm?.let { (rawCode, label) ->
        AlertDialog(
            onDismissRequest = { linkConfirm = null },
            title = { Text("Link \"$label\"?") },
            text = { Text("This TV will sign in as you: your friends, chats and Watch Together. You can unlink it here any time.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        try {
                            val done = controller.call { it.approveLink(rawCode) }
                            devices = done.devices
                            info = "${done.label} is linked. It signs in by itself in a few seconds."
                            tvCode = ""
                            error = null
                        } catch (e: CommunityException) {
                            error = e.message
                        }
                        linkConfirm = null
                    }
                }) { Text("Link", color = CommunityGlass.IceBlue) }
            },
            dismissButton = { TextButton(onClick = { linkConfirm = null }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    }

    confirm?.let { (normalized, found) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Add ${found.profile.handle}?") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PresetAvatar(found.profile.avatar, 48.dp)
                    Text(
                        when {
                            found.alreadyFriends -> "You're already friends."
                            found.pending -> "You already sent a request."
                            else -> "They'll get a friend request. You can chat once they accept."
                        },
                    )
                }
            },
            confirmButton = {
                if (!found.alreadyFriends && !found.pending) {
                    TextButton(onClick = {
                        scope.launch {
                            try {
                                val status = controller.call { it.sendFriendRequest(normalized) }
                                info = if (status == "friends") "You're now friends with ${found.profile.handle}." else "Request sent."
                                code = ""
                                reload()
                            } catch (e: CommunityException) {
                                error = e.message
                            }
                            confirm = null
                        }
                    }) { Text("Send request") }
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun PersonRow(name: String, avatar: String, subtitle: String?, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PresetAvatar(avatar, 40.dp)
        Column(Modifier.weight(1f)) {
            Text(name, color = CommunityGlass.Text, fontWeight = FontWeight.Medium)
            subtitle?.let { Text(it, color = CommunityGlass.TextMuted, fontSize = 13.sp) }
        }
        actions()
    }
}

/** Friends redesign: a person in a card (ring + green dot while active, dimmed when offline). */
@Composable
private fun CardPersonRow(name: String, avatar: String, subtitle: String?, active: Boolean, subtitleGreen: Boolean = false, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FriendAvatar(avatar, active)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(name, color = if (active) CommunityGlass.Text else Color(0xFFD6E1EE), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, color = if (subtitleGreen) FriendsLook.OnlineText else FriendsLook.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        actions()
    }
}

@Composable
private fun FriendRow(controller: CommunityController, f: Friend, open: (Screen) -> Unit, onChanged: () -> Unit, onError: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    CardPersonRow(f.handle, f.avatar, if (f.activeRecently) "Active recently" else "Offline", active = f.activeRecently, subtitleGreen = f.activeRecently) {
        SoftButton("Message", onClick = {
            scope.launch {
                try {
                    val c = controller.call { it.createConversation(NewConversation(kind = "dm", with = f.id)) }
                    controller.chats.update(c.id) { it.copy(info = c) }
                    open(Screen.Conversation(c.id))
                } catch (e: CommunityException) {
                    onError(e.message)
                }
            }
        })
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More for ${f.handle}", tint = FriendsLook.Muted) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Mute") }, onClick = {
                    menu = false
                    scope.launch { runCatching { controller.call { it.setRelation(f.id, "mute", true) } }.onFailure { onError(it.message ?: "") } }
                })
                DropdownMenuItem(text = { Text("Remove friend") }, onClick = {
                    menu = false
                    scope.launch { runCatching { controller.call { it.removeFriend(f.id) } }; onChanged() }
                })
                DropdownMenuItem(text = { Text("Block") }, onClick = { menu = false; confirmBlock = true })
            }
        }
    }
    if (confirmBlock) {
        AlertDialog(
            onDismissRequest = { confirmBlock = false },
            title = { Text("Block ${f.handle}?") },
            text = { Text("You'll stop being friends, they can't message you or find you by your code, and you won't see their messages.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmBlock = false
                    scope.launch { runCatching { controller.call { it.setRelation(f.id, "block", true) } }; onChanged() }
                }) { Text("Block", color = CommunityGlass.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmBlock = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PartiesPane(controller: CommunityController, open: (Screen) -> Unit) {
    var invitations by remember { mutableStateOf<List<PartyInvitation>?>(null) }
    var parties by remember { mutableStateOf<List<PartyInfo>?>(null) }
    var code by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun reload() {
        invitations = try {
            controller.call { it.partyInvitations() }
        } catch (e: CommunityException) {
            error = e.message
            emptyList()
        }
        parties = runCatching { controller.call { it.myParties() } }.getOrDefault(emptyList())
    }
    LaunchedEffect(Unit) { reload() }
    // Friends redesign: invitations as highlighted cards, your parties and the join code in one card, a tip at the end
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        error?.let { Text(it, color = CommunityGlass.Warning, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp)) }
        invitations.orEmpty().forEach { inv ->
            Column(Modifier.fillMaxWidth().heroCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    ("Invitation" + (inv.scheduledAt?.let { " · starts ${whenLabel(it)}" } ?: "")).uppercase(),
                    color = FriendsLook.Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    FriendAvatar(inv.host?.avatar ?: "avatar_01", active = false, dimmed = false)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${inv.host?.handle ?: "A friend"} invited you", color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(inv.title, color = Color(0xFF9DB2CC), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MainButton("Join", Modifier.weight(1f)) {
                        scope.launch {
                            try {
                                val party = controller.call { it.acceptPartyInvite(inv.partyId) }
                                inv.scheduledAt?.let { at -> if (at > nowMs()) controller.remindParty(party.id, at) }
                                open(Screen.Party(party.id))
                            } catch (e: CommunityException) {
                                error = e.message
                                reload()
                            }
                        }
                    }
                    SoftButton("Not now", Modifier.weight(1f).heightIn(min = 48.dp)) { scope.launch { runCatching { controller.call { it.declinePartyInvite(inv.partyId) } }; reload() } }
                }
            }
        }

        GroupLabel("Your parties")
        Column(Modifier.fillMaxWidth().groupCard()) {
            val list = parties
            if (list == null) Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = FriendsLook.Accent) }
            if (list != null && list.isEmpty()) {
                Text(
                    if (invitations.isNullOrEmpty()) "No parties or invitations right now." else "No parties yet.",
                    color = FriendsLook.Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                )
            }
            list.orEmpty().forEach { p ->
                SettingRow(
                    p.title, "${p.members.size} of ${p.maxMembers}" + if (p.youAreHost) " · you host" else "",
                    tile = { IconTile(Icons.Rounded.Star, size = 44.dp) }, onClick = { open(Screen.Party(p.id)) },
                ) { SoftButton("Open") { open(Screen.Party(p.id)) } }
                RowDivider(start = 71.dp)
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Have an invitation code?", color = FriendsLook.Muted, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = code, onValueChange = { code = it.uppercase().take(24) }, singleLine = true, shape = CommunityGlass.Pill,
                        placeholder = { Text("Invitation code") }, colors = glassFieldColors(), modifier = Modifier.weight(1f),
                    )
                    MainButton("Join", enabled = code.length >= 10) {
                        scope.launch {
                            try {
                                val party = controller.call { it.joinParty(code.trim()) }
                                open(Screen.Party(party.id))
                            } catch (e: CommunityException) {
                                error = e.message
                            }
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().dashedCard().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Rounded.Shield, contentDescription = null, tint = FriendsLook.Accent, modifier = Modifier.size(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Start a party from any title", color = CommunityGlass.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Open a title and choose Watch together. Everyone uses their own source; only play, pause, position and chat are shared, never links, files or accounts.",
                    color = FriendsLook.Muted, fontSize = 12.sp,
                )
            }
        }
    }
}

/** Pick friends (multi-select), used for groups, Story Rooms, Reading Together and party invites. */
@Composable
internal fun FriendPicker(friends: List<Friend>, chosen: Set<String>, max: Int, onChange: (Set<String>) -> Unit) {
    if (friends.isEmpty()) {
        Text("No friends yet. Add them on the Friends tab, then you can invite them here.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
        return
    }
    friends.forEach { f ->
        val on = f.id in chosen
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Checkbox) { onChange(if (on) chosen - f.id else if (chosen.size < max) chosen + f.id else chosen) }.padding(6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Checkbox(checked = on, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = CommunityGlass.IceBlue))
            PresetAvatar(f.avatar, 32.dp)
            Text(f.handle, color = CommunityGlass.Text)
        }
    }
}

/** Story fields: format, title and (optional) author. Works for originals with no catalog entry. */
@Composable
internal fun StoryFields(story: StoryIdentity, onChange: (StoryIdentity) -> Unit) {
    Text("Format", color = CommunityGlass.TextMuted, fontSize = 13.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        STORY_FORMATS.forEach { (id, label) -> GlassPill(label, story.format == id) { onChange(story.copy(format = id)) } }
    }
    OutlinedTextField(story.title, { onChange(story.copy(title = it.take(120))) }, label = { Text("Title") }, singleLine = true, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
    OutlinedTextField(story.author.orEmpty(), { onChange(story.copy(author = it.take(80).ifBlank { null })) }, label = { Text("Author (optional)") }, singleLine = true, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
}

/**
 * New group, Story Room or Reading Together. [preset] fills in the story when started from a
 * title page ("Discuss with friends" / "Start Reading Together").
 */
@Composable
internal fun NewChatDialog(controller: CommunityController, preset: Pair<String, StoryIdentity>?, onDismiss: () -> Unit, onCreated: (ConversationInfo) -> Unit) {
    var kind by remember { mutableStateOf(preset?.first ?: "group") }
    var title by remember { mutableStateOf("") }
    var story by remember { mutableStateOf(preset?.second ?: StoryIdentity(format = "original_web_novel", title = "")) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var friends by remember { mutableStateOf<List<Friend>>(emptyList()) }
    var goalOn by remember { mutableStateOf(kind == "reading") }
    var goalUnit by remember { mutableStateOf("chapter") }
    var goalTarget by remember { mutableStateOf("1") }
    var strict by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { friends = runCatching { controller.call { it.friends() }.friends }.getOrDefault(emptyList()) }
    // dark glass like the rest of Friends (owner report Dec 18: the light default dialog looked out of place and
    // "Reading Together" was cut off): one segmented row that always fits, and a line saying what each one is
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = androidx.compose.ui.graphics.Color(0xFF141922),
        titleContentColor = CommunityGlass.Text,
        textContentColor = CommunityGlass.Text,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.border(1.dp, CommunityGlass.Rim, RoundedCornerShape(24.dp)),
        title = { Text("Start something", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth().smokedGlass(CommunityGlass.Pill).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("group" to "Group", "story" to "Story Room", "reading" to "Read Together").forEach { (k, label) ->
                        val on = kind == k
                        Box(
                            Modifier.weight(1f).heightIn(min = 44.dp).clip(CommunityGlass.Pill)
                                .background(if (on) CommunityGlass.IceBlue else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable(role = Role.Tab) { kind = k; if (k == "reading") goalOn = true }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label, color = if (on) CommunityGlass.OnIce else CommunityGlass.Text,
                                fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 2,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
                Text(
                    when (kind) {
                        "group" -> "A private chat with the friends you pick."
                        "story" -> "Talk about one story with friends, spoiler-safe."
                        else -> "Read the same story together, with a shared goal."
                    },
                    color = CommunityGlass.TextMuted, fontSize = 13.sp,
                )
                if (kind == "group") {
                    OutlinedTextField(title, { title = it.take(80) }, label = { Text("Group name") }, singleLine = true, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                } else {
                    StoryFields(story) { story = it }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(goalOn, { goalOn = it }, colors = CheckboxDefaults.colors(checkedColor = CommunityGlass.IceBlue))
                        Text("Reading goal", color = CommunityGlass.Text)
                    }
                    if (goalOn) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            listOf("chapter" to "Chapter", "volume" to "Volume", "episode" to "Episode").forEach { (u, l) -> GlassPill(l, goalUnit == u) { goalUnit = u } }
                        }
                        OutlinedTextField(goalTarget, { goalTarget = it.filter(Char::isDigit).take(6) }, label = { Text("Up to number") }, singleLine = true, colors = glassFieldColors())
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(strict, { strict = it }, colors = CheckboxDefaults.colors(checkedColor = CommunityGlass.IceBlue))
                        Text("Strict spoiler protection", color = CommunityGlass.Text)
                    }
                }
                Text("Invite friends", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                FriendPicker(friends, chosen, if (kind == "group") 19 else 29) { chosen = it }
                error?.let { Text(it, color = CommunityGlass.Warning) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val goal = if (kind != "group" && goalOn) goalTarget.toIntOrNull()?.let { ReadingGoal(goalUnit, it) } else null
                        val created = controller.call {
                            it.createConversation(
                                NewConversation(
                                    kind = kind, title = if (kind == "group") title else null, story = if (kind == "group") null else story,
                                    members = chosen.toList(), goal = goal, spoilerMode = if (strict) "strict" else null,
                                ),
                            )
                        }
                        onCreated(created)
                    } catch (e: CommunityException) {
                        error = e.message
                    }
                    busy = false
                }
            }, colors = androidx.compose.material3.ButtonDefaults.textButtonColors(containerColor = CommunityGlass.IceBlue, contentColor = CommunityGlass.OnIce),
                shape = CommunityGlass.Pill, modifier = Modifier.heightIn(min = 44.dp)) { Text(if (busy) "Creating…" else "Create", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = CommunityGlass.TextMuted)) { Text("Cancel") }
        },
    )
}

/**
 * Opens a private chat. It shows at once from what the phone already knows (the chat list, or the last visit), while
 * its details, its room and its messages load side by side. Groups and Story Rooms wait for their details the first
 * time, so Spoiler Shield always knows its settings before any message shows.
 */
@Composable
internal fun ConversationScreen(controller: CommunityController, conversationId: String, me: Me, config: CommunityConfig, open: (Screen) -> Unit, back: () -> Unit) {
    val known = remember(conversationId) { controller.chats.chat(conversationId) }
    var info by remember(conversationId) {
        mutableStateOf(known?.info ?: controller.chats.conversations?.firstOrNull { it.id == conversationId }?.takeIf { it.kind == "dm" }?.let { provisional(it, me) })
    }
    var room by remember(conversationId) { mutableStateOf(known?.room) }
    var error by remember(conversationId) { mutableStateOf<String?>(null) }
    var gone by remember(conversationId) { mutableStateOf(false) }
    fun failed(e: CommunityException) {
        error = e.message
        if (e.status == 403 || e.status == 404) {
            gone = true
            controller.chats.remove(conversationId)
        }
    }
    LaunchedEffect(conversationId) {
        launch {
            try {
                val fresh = controller.call { it.conversation(conversationId) }
                info = fresh
                controller.chats.update(conversationId) { it.copy(info = fresh) }
            } catch (e: CommunityException) {
                failed(e)
            }
        }
        launch {
            try {
                val fresh = controller.call { it.room(conversationId) }
                room = fresh
                controller.chats.update(conversationId) { it.copy(room = fresh) }
            } catch (e: CommunityException) {
                failed(e)
            }
        }
    }
    val i = info
    val r = room ?: i?.takeIf { it.kind == "dm" || it.kind == "group" }?.let {
        com.mugiverse.community.model.RoomInfo(id = conversationId, kind = it.kind, area = "general", title = "")
    }
    if (gone || i == null || r == null) {
        Box(Modifier.fillMaxSize().friendsPage()) {
            if (error != null) Message(error ?: "", back)
            else Column(Modifier.fillMaxSize()) {
                Row(Modifier.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars).padding(8.dp)) {
                    IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = FriendsLook.Accent) }
            }
        }
        return
    }
    RoomScreen(
        controller, r.copy(title = chatTitle(i, me)), me, config, open, back,
        conversation = i,
        onConversationChanged = { changed ->
            info = changed
            controller.chats.update(conversationId) { it.copy(info = changed) }
        },
        openError = error,
    )
}

/** A chat as the list knows it, until its details arrive a moment later. */
private fun provisional(c: ConversationSummary, me: Me) = ConversationInfo(
    id = c.id, kind = c.kind, title = c.title, story = c.story, myRole = c.myRole, muted = c.muted, lastActivity = c.lastActivity,
    members = c.with.map { com.mugiverse.community.model.ConversationMember(it.id, it.handle, it.avatar) } + com.mugiverse.community.model.ConversationMember(me.id, me.handle, me.avatar, c.myRole),
)

/** Members, roles, pins, goals, spoiler mode, mute, leave and delete. */
@Composable
internal fun ConversationDetails(controller: CommunityController, conversationId: String, me: Me, open: (Screen) -> Unit, back: () -> Unit, onGone: () -> Unit) {
    var info by remember { mutableStateOf(controller.chats.chat(conversationId)?.info) }
    var error by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    suspend fun reload() {
        try {
            info = controller.call { it.conversation(conversationId) }
        } catch (e: CommunityException) {
            error = e.message
        }
    }
    fun act(block: suspend () -> ConversationInfo?) {
        scope.launch {
            try {
                block()?.let { info = it }
                error = null
            } catch (e: CommunityException) {
                error = e.message
            }
        }
    }
    LaunchedEffect(conversationId) { reload() }
    LaunchedEffect(info) { info?.let { i -> controller.chats.update(conversationId) { it.copy(info = i) } } }
    val c = info
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
            Text(c?.let { chatTitle(it, me) } ?: "Chat", color = CommunityGlass.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        error?.let { Notice(it, warning = true) }
        if (c == null) return@Column
        Notice("Messages aren't end-to-end encrypted: they're processed on MugiVerse's server so the rules can be applied. Staff can't open your chats; they see a message only if someone reports it.")
        c.deletesAt?.let { Notice("No messages for almost a year: this Story Room will be deleted ${whenLabel(it)} unless someone posts.", warning = true) }
        c.story?.let { s ->
            SectionTitle("Story")
            Text("${s.title} · ${formatLabel(s.format)}" + (s.author?.let { " · $it" } ?: ""), color = CommunityGlass.Text, modifier = Modifier.padding(horizontal = 16.dp))
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassPill("Read in my app", false) { controller.readTogether(s) }
                s.mediaKey?.let { key -> GlassPill("Details", false) { controller.openTitle(key) } }
            }
        }
        if (c.kind == "story" || c.kind == "reading") {
            val mine = c.members.firstOrNull { it.id == me.id }
            Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Share my progress", color = CommunityGlass.Text)
                    Text("Only your chapter/volume number, only with this chat. Off by default.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                }
                Switch(
                    checked = mine?.progress != null,
                    onCheckedChange = { on -> act { controller.call { it.setReading(conversationId, buildJsonObject { put("share", on) }) } } },
                    colors = SwitchDefaults.colors(checkedTrackColor = CommunityGlass.IceBlue),
                )
            }
        }
        SectionTitle("People", if (c.isAdmin && c.kind != "dm") "Add" else null) { adding = true }
        c.members.forEach { m ->
            var menu by remember(m.id) { mutableStateOf(false) }
            PersonRow(m.handle, m.avatar, buildString {
                if (m.role != "member") append(m.role.replaceFirstChar { it.uppercase() })
                m.progress?.let { if (isNotEmpty()) append(" · "); append("at ${c.goal?.unit ?: "chapter"} $it") }
            }.ifBlank { null }) {
                if (c.isAdmin && m.id != me.id && c.kind != "dm") {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "Manage ${m.handle}", tint = CommunityGlass.TextMuted) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (c.myRole == "owner") {
                                DropdownMenuItem(text = { Text(if (m.role == "admin") "Make member" else "Make admin") }, onClick = {
                                    menu = false
                                    act { controller.call { it.setMemberRole(conversationId, m.id, if (m.role == "admin") "member" else "admin") } }
                                })
                                DropdownMenuItem(text = { Text("Make owner") }, onClick = { menu = false; act { controller.call { it.setMemberRole(conversationId, m.id, "owner") } } })
                            }
                            DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; act { controller.call { it.removeMember(conversationId, m.id) } } })
                        }
                    }
                }
            }
        }
        SectionTitle("Settings")
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Mute notifications", color = CommunityGlass.Text, modifier = Modifier.weight(1f))
            Switch(c.muted, { on -> act { controller.call { it.muteConversation(conversationId, on) }; controller.call { it.conversation(conversationId) } } }, colors = SwitchDefaults.colors(checkedTrackColor = CommunityGlass.IceBlue))
        }
        if (c.isAdmin && (c.kind == "story" || c.kind == "reading")) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Strict spoiler protection", color = CommunityGlass.Text, modifier = Modifier.weight(1f))
                Switch(c.spoilerMode == "strict", { on ->
                    act { controller.call { it.updateConversation(conversationId, buildJsonObject { put("spoilerMode", if (on) "strict" else "tagged") }) } }
                }, colors = SwitchDefaults.colors(checkedTrackColor = CommunityGlass.IceBlue))
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton(if (c.kind == "dm") "Leave chat" else "Leave", Modifier.fillMaxWidth(), danger = true) {
                scope.launch {
                    try {
                        controller.call { it.leaveConversation(conversationId) }
                        onGone()
                    } catch (e: CommunityException) {
                        error = e.message
                    }
                }
            }
            if (c.myRole == "owner" && c.kind != "dm") GlassButton("Delete for everyone", Modifier.fillMaxWidth(), danger = true) { confirmDelete = true }
        }
    }
    if (adding && c != null) {
        var friends by remember { mutableStateOf<List<Friend>>(emptyList()) }
        var chosen by remember { mutableStateOf(setOf<String>()) }
        LaunchedEffect(Unit) {
            val inChat = c.members.map { it.id }.toSet()
            friends = runCatching { controller.call { it.friends() }.friends.filter { it.id !in inChat } }.getOrDefault(emptyList())
        }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Add friends") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { FriendPicker(friends, chosen, 29) { chosen = it } } },
            confirmButton = { TextButton(onClick = { adding = false; act { controller.call { it.addMembers(conversationId, chosen.toList()) } } }) { Text("Add") } },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete for everyone?") },
            text = { Text("All messages in this chat are deleted for everyone. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        try {
                            controller.call { it.deleteConversation(conversationId) }
                            onGone()
                        } catch (e: CommunityException) {
                            error = e.message
                        }
                    }
                }) { Text("Delete", color = CommunityGlass.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/**
 * Sharing a title inside MugiVerse only: send to a friend, a group or a Story Room, recommend it,
 * start a Watch Party, start Reading Together, or discuss it with friends. Metadata only.
 */
@Composable
internal fun ShareTitleScreen(controller: CommunityController, story: StoryIdentity, mediaType: String?, open: (Screen) -> Unit, back: () -> Unit, startWith: String? = null) {
    var chats by remember { mutableStateOf<List<ConversationSummary>>(emptyList()) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var recommend by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var discussing by remember { mutableStateOf(startWith) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { chats = runCatching { controller.call { it.conversations() } }.getOrDefault(emptyList()).filter { !it.paused } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
            Text("Share with friends", color = CommunityGlass.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.padding(16.dp)) { TitleCardView(controller, TitleCard(if (recommend) "recommend" else "share", listOf(story)), postId = null, mine = true, open = open) }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassPill("Share", !recommend) { recommend = false }
            GlassPill("Recommend", recommend) { recommend = true }
        }
        OutlinedTextField(note, { note = it.take(500) }, label = { Text("Add a note (optional)") }, colors = glassFieldColors(), modifier = Modifier.padding(16.dp).fillMaxWidth())
        SectionTitle("Send to")
        if (chats.isEmpty()) Notice("No chats yet. Message a friend first, or start a Story Room below.")
        chats.forEach { c ->
            val on = c.id in chosen
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Checkbox) { chosen = if (on) chosen - c.id else chosen + c.id }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Checkbox(on, null, colors = CheckboxDefaults.colors(checkedColor = CommunityGlass.IceBlue))
                Text(chatTitle(c), color = CommunityGlass.Text, modifier = Modifier.weight(1f))
                Text(kindLabel(c.kind), color = CommunityGlass.TextMuted, fontSize = 13.sp)
            }
        }
        status?.let { Notice(it) }
        GlassButton("Send", Modifier.padding(16.dp).fillMaxWidth(), enabled = chosen.isNotEmpty()) {
            scope.launch {
                var sent = 0
                for (id in chosen) {
                    try {
                        val story0 = story
                        val needsSpoiler = chats.firstOrNull { it.id == id }?.kind.let { it == "story" || it == "reading" }
                        controller.call {
                            it.post(id, NewPost(body = note.trim(), card = TitleCard(if (recommend) "recommend" else "share", listOf(story0)), spoiler = if (needsSpoiler) com.mugiverse.community.model.SpoilerScope.None else null))
                        }
                        sent++
                    } catch (e: CommunityException) {
                        status = e.message
                    }
                }
                if (sent > 0) status = "Sent to $sent ${if (sent == 1) "chat" else "chats"}."
                chosen = emptySet()
            }
        }
        SectionTitle("Or")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassPill("Discuss with friends (Story Room)", false) { discussing = "story" }
            GlassPill("Start Reading Together", false) { discussing = "reading" }
            val key = story.mediaKey
            if (key != null && mediaType != null && story.format in setOf("movie", "tv", "anime", "asian_drama")) {
                GlassPill("Start a Watch Party", false) {
                    open(Screen.StartParty(CommunityEntry.StartWatchParty(key, mediaType, story.title)))
                }
            }
        }
    }
    discussing?.let { kind ->
        NewChatDialog(controller, preset = kind to story, onDismiss = { discussing = null }) { created ->
            discussing = null
            open(Screen.Conversation(created.id))
        }
    }
}

/**
 * A shared title as a Liquid Glass card: artwork (from the member's own public catalog lookup;
 * a placeholder for originals), title and format, with what the recipient can do with it.
 */
@Composable
internal fun TitleCardView(controller: CommunityController, card: TitleCard, postId: String?, mine: Boolean, open: (Screen) -> Unit) {
    var state by remember(postId) { mutableStateOf(postId?.let { controller.recommendationState(it) }) }
    if (card.kind == "extensions") {
        ExtensionsCardView(controller, card.pack, mine)
        return
    }
    Column(Modifier.fillMaxWidth().frostedGlass().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (card.kind == "recommend") Text("Recommended", color = CommunityGlass.IceBlue, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        card.titles.forEach { t ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // Placeholder cover (artwork is looked up by the app; originals keep the placeholder).
                Box(Modifier.size(width = 48.dp, height = 68.dp).clearGlass(RoundedCornerShape(8.dp)).background(CommunityGlass.Smoke), contentAlignment = Alignment.Center) {
                    Text(t.title.take(1).uppercase(), color = CommunityGlass.IceBlue, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                }
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(formatLabel(t.format), t.year?.toString(), t.author).joinToString(" · "), color = CommunityGlass.TextMuted, fontSize = 13.sp)
                }
            }
            if (!mine || postId == null) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    t.mediaKey?.let { key -> GlassPill("Details", false) { controller.openTitle(key) } }
                    GlassPill("Save", false) { controller.saveTitle(t) }
                    GlassPill("Find in my sources", false) { controller.findInMySources(t) }
                    GlassPill("Discuss", false) { open(Screen.ShareTitle(t, null)) }
                }
            }
        }
        if (card.kind == "recommend" && !mine && postId != null) {
            when (state) {
                null -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassPill("Accept", false) { controller.setRecommendationState(postId, "accepted"); state = "accepted" }
                    GlassPill("Dismiss", false) { controller.setRecommendationState(postId, "dismissed"); state = "dismissed" }
                }
                "accepted" -> Text("Added to your recommendations (on this device).", color = CommunityGlass.TextMuted, fontSize = 12.sp)
                else -> Text("Dismissed.", color = CommunityGlass.TextMuted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
internal fun AddChatButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.Rounded.Add, contentDescription = "New chat", tint = CommunityGlass.IceBlue) }
}

@Composable
internal fun QrIcon() = Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = CommunityGlass.IceBlue)

@Composable
internal fun Gap(h: Int = 8) = Spacer(Modifier.size(h.dp))

/**
 * A friend's extension list inside a chat (owner decision, Dec 18). Your app shows what's in it and asks before adding
 * anything; nothing installs from the card itself.
 */
@Composable
internal fun ExtensionsCardView(controller: CommunityController, pack: String?, mine: Boolean) {
    val summary = remember(pack) { pack?.let { controller.describeExtensions(it) } }
    Column(Modifier.fillMaxWidth().frostedGlass().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (mine) "Your extensions" else "Extensions from a friend", color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
        Text(summary ?: "This list can't be read by this version of MugiVerse.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
        Text("Repository addresses and extension names only. No accounts, logins or Debrid.", color = CommunityGlass.TextMuted, fontSize = 12.sp)
        if (!mine && pack != null && summary != null) {
            GlassButton("Add all", Modifier.fillMaxWidth()) { controller.importExtensions(pack, "a friend") }
        }
    }
}

/** "Send my extensions": pick Friends chats, or send a link through any chat app, or show a QR code. */
@Composable
internal fun ShareExtensionsScreen(controller: CommunityController, back: () -> Unit) {
    var pack by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { pack = runCatching { controller.extensionsPack() }.getOrNull(); loaded = true }
    var chats by remember { mutableStateOf<List<ConversationSummary>>(emptyList()) }
    var chosen by remember { mutableStateOf(setOf<String>()) }
    var status by remember { mutableStateOf<String?>(null) }
    var showQr by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { chats = runCatching { controller.call { it.conversations() } }.getOrDefault(emptyList()).filter { !it.paused && (it.kind == "dm" || it.kind == "group") } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
            Text("Send my extensions", color = CommunityGlass.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        val pack = pack
        if (pack == null) {
            Notice(if (loaded) "You haven't added any extension repositories yet." else "Gathering your extensions…")
            return@Column
        }
        Box(Modifier.padding(16.dp)) { ExtensionsCardView(controller, pack, mine = true) }
        Notice("Stremio add-ons aren't included: their links often hold your Debrid key. Your friend's app asks before adding anything.")
        SectionTitle("Any chat app")
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassPill("Share link", false) { controller.shareExtensionsLink(pack) }
            GlassPill(if (showQr) "Hide QR" else "QR code", showQr) { showQr = !showQr }
        }
        if (showQr) {
            val link = remember(pack) { controller.extensionsLink(pack) }
            val modules = remember(link) { link?.let { com.mugiverse.community.qr.qrModules(it) } }
            if (modules != null) {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Canvas(Modifier.size(240.dp)) {
                        drawRect(androidx.compose.ui.graphics.Color.White)
                        val quiet = 2
                        val n = modules.size + quiet * 2
                        val cell = size.minDimension / n
                        modules.forEachIndexed { y, row ->
                            row.forEachIndexed { x, dark ->
                                if (dark) drawRect(
                                    androidx.compose.ui.graphics.Color.Black,
                                    topLeft = androidx.compose.ui.geometry.Offset((x + quiet) * cell, (y + quiet) * cell),
                                    size = androidx.compose.ui.geometry.Size(cell, cell),
                                )
                            }
                        }
                    }
                }
                Notice("Your friend scans it with their phone's camera.")
            } else {
                Notice("This list is too long for a QR code. Use Share link instead.")
            }
        }
        SectionTitle("Friends chats")
        if (chats.isEmpty()) Notice("No chats yet. Message a friend first.")
        chats.forEach { c ->
            val on = c.id in chosen
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Checkbox) { chosen = if (on) chosen - c.id else chosen + c.id }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Checkbox(on, null, colors = CheckboxDefaults.colors(checkedColor = CommunityGlass.IceBlue))
                Text(chatTitle(c), color = CommunityGlass.Text, modifier = Modifier.weight(1f))
            }
        }
        status?.let { Notice(it) }
        GlassButton("Send", Modifier.padding(16.dp).fillMaxWidth(), enabled = chosen.isNotEmpty()) {
            scope.launch {
                var sent = 0
                for (id in chosen) {
                    try {
                        controller.call { it.post(id, NewPost(body = "", card = TitleCard("extensions", emptyList(), pack))) }
                        sent++
                    } catch (e: CommunityException) {
                        status = e.message
                    }
                }
                if (sent > 0) status = "Sent to $sent ${if (sent == 1) "chat" else "chats"}."
                chosen = emptySet()
            }
        }
    }
}


private const val MUGIVERSE_SITE = "https://fenrirfen-cell.github.io/Mugiverse/"

/**
 * "Invite a friend" (owner-approved mockup, Dec 19): one message with the download link and, for the owner, a fresh
 * single-use invite code. Everyone else can copy the link only (invites are owner-made during testing).
 */
@Composable
private fun InviteFriendCard(controller: CommunityController, me: Me, promo: Boolean = false) {
    val owner = me.role == "owner"
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var qr by remember { mutableStateOf(false) }
    // owner Dec 20: one small row; tap it for the full invite options
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (!expanded) {
        if (promo) {
            // Friends redesign: while the list is short, a soft "Watch together" invite card
            Row(
                Modifier.fillMaxWidth().dashedCard().clickable(role = Role.Button, onClickLabel = "Show invite options") { expanded = true }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(width = 58.dp, height = 34.dp)) {
                    listOf(Color(0xFF3F8CFF), Color(0xFF2B5A7A), Color(0xFF1C3E6E)).forEachIndexed { i, c ->
                        Box(Modifier.padding(start = (24 - i * 12).dp).size(34.dp).clip(CircleShape).background(Color(0xFF071226)).padding(2.dp).clip(CircleShape).background(c))
                    }
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = CommunityGlass.Text, modifier = Modifier.padding(start = 9.dp, top = 9.dp).size(16.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Watch together", color = CommunityGlass.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text("Invite your friends", color = FriendsLook.Muted, fontSize = 12.sp, maxLines = 1)
                }
                MainButton("Invite", compact = true) { expanded = true }
            }
        } else {
            Row(Modifier.fillMaxWidth().groupCard()) {
                SettingRow("Invite a friend", "Send them MugiVerse through any app", tile = { IconTile(Icons.Rounded.Share) }, onClick = { expanded = true }) {
                    MainButton("Invite", compact = true) { expanded = true }
                }
            }
        }
        return
    }
    Column(
        Modifier.fillMaxWidth().heroCard().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Invite a friend", color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                "Close", color = CommunityGlass.TextMuted, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { expanded = false; qr = false }.padding(6.dp),
            )
        }
        Text(
            if (owner) "Sends them the download link and a one-time invite code in one message."
            else "Send them the link to download MugiVerse. Invite codes come from the owner.",
            color = CommunityGlass.TextMuted, fontSize = 13.sp,
        )
        if (owner) GlassButton(if (busy) "Making a code…" else "Share invite", Modifier.fillMaxWidth(), enabled = !busy) {
            busy = true
            note = null
            scope.launch {
                try {
                    // owner actions need a recent passkey: ask for it right here (fingerprint / screen lock), then retry
                    val make = suspend { controller.call { it.createInvite(uses = 1, days = 7) } }
                    val created = try {
                        make()
                    } catch (e: CommunityException) {
                        if ((e.code != "step_up" && e.code != "fresh_auth") || !controller.stepUp()) throw e
                        make()
                    }
                    controller.shareText(
                        "Join me on MugiVerse!\n1. Download: $MUGIVERSE_SITE\n2. Open Friends and use invite code ${created.code}\n(code works for 7 days)",
                        "Invite a friend",
                    )
                    note = "Code ${created.code} made (works once, for 7 days)."
                } catch (e: CommunityException) {
                    note = e.message
                }
                busy = false
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassPill("Copy link only", false) { controller.copyText(MUGIVERSE_SITE); note = "Link copied." }
            GlassPill(if (qr) "Hide QR code" else "Show QR code", qr) { qr = !qr }
        }
        if (qr) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { com.mugiverse.community.qr.TextQrCode(MUGIVERSE_SITE, 180.dp) }
        note?.let { Text(it, color = CommunityGlass.TextMuted, fontSize = 12.sp) }
    }
}
