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
            Column(modifier.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
                    Text("Friends", color = CommunityGlass.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Box(Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button) { open(Screen.Account) }.padding(4.dp)) {
                        PresetAvatar(me.avatar, 36.dp)
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FriendsTab.entries.forEach { t ->
                        val badge = when (t) {
                            FriendsTab.Chats -> unread.chats
                            FriendsTab.People -> unread.requests
                            FriendsTab.Parties -> 0
                        }
                        GlassPill(if (badge > 0) "${t.label} · $badge" else t.label, t == tab) { tab = t }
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
private fun ChatsPane(controller: CommunityController, config: CommunityConfig, selected: String?, me: Me, onOpen: (String) -> Unit) {
    var chats by remember { mutableStateOf<List<ConversationSummary>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            try {
                chats = controller.call { it.conversations() }
                error = null
            } catch (e: CommunityException) {
                error = e.message
            }
            delay(30_000)
        }
    }
    Column(Modifier.fillMaxSize()) {
        SectionTitle("Chats", "New") { creating = true }
        error?.let { Notice(it, warning = true) }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            val list = chats
            if (list != null && list.isEmpty()) {
                item { Notice("No chats yet. Add a friend, then message them, start a group, a Story Room or Reading Together.") }
                // while there are no chats: the small invite row (gone once you have chats)
                item { InviteFriendCard(controller, me) }
            }
            items(list.orEmpty(), key = { it.id }) { c ->
                // No message previews here (nothing to leak past Spoiler Shield).
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                        .then(if (c.id == selected) Modifier.smokedGlass(RoundedCornerShape(16.dp)) else Modifier)
                        .clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { onOpen(c.id) }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PresetAvatar(c.with.firstOrNull()?.avatar ?: "avatar_01", 44.dp)
                    Column(Modifier.weight(1f)) {
                        Text(chatTitle(c), color = CommunityGlass.Text, fontWeight = if (c.unread && !c.muted) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            buildString {
                                append(kindLabel(c.kind))
                                c.story?.let { append(" · ${formatLabel(it.format)}") }
                                if (c.muted) append(" · muted")
                                if (c.paused) append(" · paused for now")
                            },
                            color = CommunityGlass.TextMuted, fontSize = 13.sp,
                        )
                    }
                    if (c.unread && !c.muted) Box(Modifier.size(10.dp).clip(CircleShape).background(CommunityGlass.IceBlue))
                }
            }
        }
    }
    if (creating) NewChatDialog(controller, preset = null, onDismiss = { creating = false }) { info ->
        creating = false
        onOpen(info.id)
    }
}

@Composable
private fun PeoplePane(controller: CommunityController, open: (Screen) -> Unit, me: Me) {
    var data by remember { mutableStateOf<FriendsOverview?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var code by rememberSaveable { mutableStateOf("") }
    var showQr by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<String, FriendLookup>?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun reload() {
        try {
            data = controller.call { it.friends() }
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        // Friends tab only: a small invite row that scrolls away with the page (never covers the search box)
        InviteFriendCard(controller, me)
        error?.let { Notice(it, warning = true) }
        info?.let { Notice(it) }
        val d = data
        if (d != null) {
            Column(Modifier.padding(16.dp).fillMaxWidth().frostedGlass().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your friend code", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                Text(d.code, color = CommunityGlass.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Give it only to people you know. It works only inside MugiVerse.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassPill(if (showQr) "Hide QR" else "Show QR", showQr) { showQr = !showQr }
                    GlassPill("New code", false) {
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
        // "Send my extensions" (owner decision, Dec 18): so a friend can use the same sources
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            GlassPill("Send my extensions", false) { open(Screen.ShareExtensions) }
        }
        SectionTitle("Add a friend")
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = code, onValueChange = { code = it.take(40) }, singleLine = true,
                placeholder = { Text("XXXXX-XXXXX-XXXXX") }, colors = glassFieldColors(), modifier = Modifier.weight(1f),
            )
            IconButton(onClick = scan) { Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan a QR code (asks for the camera)", tint = CommunityGlass.IceBlue) }
        }
        GlassButton("Find", Modifier.padding(16.dp), enabled = code.isNotBlank()) { lookup(code) }

        if (d != null && d.incoming.isNotEmpty()) {
            SectionTitle("Requests")
            d.incoming.forEach { r ->
                PersonRow(r.from?.handle ?: "member", r.from?.avatar ?: "avatar_01", null) {
                    TextButton(onClick = { scope.launch { runCatching { controller.call { it.answerFriendRequest(r.id, true) } }.onFailure { error = it.message }; reload() } }) { Text("Accept", color = CommunityGlass.IceBlue) }
                    TextButton(onClick = { scope.launch { runCatching { controller.call { it.answerFriendRequest(r.id, false) } }; reload() } }) { Text("Decline", color = CommunityGlass.TextMuted) }
                }
            }
        }
        if (d != null && d.outgoing.isNotEmpty()) {
            SectionTitle("Waiting")
            d.outgoing.forEach { r ->
                PersonRow(r.to?.handle ?: "member", r.to?.avatar ?: "avatar_01", "Request sent") {
                    TextButton(onClick = { scope.launch { runCatching { controller.call { it.cancelFriendRequest(r.id) } }; reload() } }) { Text("Cancel", color = CommunityGlass.TextMuted) }
                }
            }
        }
        SectionTitle("Friends")
        if (d != null && d.friends.isEmpty()) Notice("No friends yet. Share your code or scan a friend's QR code.")
        d?.friends?.forEach { f -> FriendRow(controller, f, open, onChanged = { scope.launch { reload() } }, onError = { error = it }) }
        if (d != null) {
            Row(Modifier.padding(16.dp).fillMaxWidth().smokedGlass().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Show when I'm active", color = CommunityGlass.Text)
                    Text("Friends would see only \"active recently\". Off by default.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                }
                Switch(
                    checked = d.showActivity,
                    onCheckedChange = { on -> scope.launch { runCatching { controller.call { it.setPresence(on) } }; reload() } },
                    colors = SwitchDefaults.colors(checkedTrackColor = CommunityGlass.IceBlue),
                )
            }
        }

        // Link a TV: the TV shows a code and QR; confirming here signs the TV in to this account.
        SectionTitle("Your TVs")
        Text(
            "On the TV: MugiVerse TV → Social → Link this TV. Scan its QR or type the code.",
            color = CommunityGlass.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp),
        )
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = tvCode, onValueChange = { tvCode = it.take(20) }, singleLine = true,
                placeholder = { Text("XXXX-XXXX") }, colors = glassFieldColors(), modifier = Modifier.weight(1f),
            )
            IconButton(onClick = scan) { Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan the TV's QR code (asks for the camera)", tint = CommunityGlass.IceBlue) }
        }
        GlassButton("Link TV", Modifier.padding(horizontal = 16.dp), enabled = tvCode.isNotBlank()) { previewTv(tvCode) }
        devices.forEach { tv ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().smokedGlass().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tv.label, color = CommunityGlass.Text)
                    Text("Linked ${agoLabel(tv.createdAt)} · last used ${agoLabel(tv.lastSeenAt)}", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                }
                // "Send my extensions" to this TV: it shows them within a minute while MugiVerse TV is open.
                TextButton(onClick = {
                    scope.launch {
                        val pack = runCatching { controller.extensionsPack() }.getOrNull()
                        if (pack == null) { info = "This phone has no extensions to send yet."; return@launch }
                        runCatching { controller.call { it.sendExtensionsToDevice(tv.id, pack) } }
                            .onSuccess { info = "Sent to ${tv.label}. Open MugiVerse TV there: your extensions show up within a minute." }
                            .onFailure { error = it.message }
                    }
                }) { Text("Send extensions", color = CommunityGlass.IceBlue) }
                TextButton(onClick = {
                    scope.launch {
                        runCatching { controller.call { it.unlinkDevice(tv.id) } }.onFailure { error = it.message }
                        info = "${tv.label} was unlinked and signed out."
                        reloadDevices()
                    }
                }) { Text("Unlink", color = CommunityGlass.TextMuted) }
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

@Composable
private fun FriendRow(controller: CommunityController, f: Friend, open: (Screen) -> Unit, onChanged: () -> Unit, onError: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PersonRow(f.handle, f.avatar, if (f.activeRecently) "Active recently" else null) {
        TextButton(onClick = {
            scope.launch {
                try {
                    val c = controller.call { it.createConversation(NewConversation(kind = "dm", with = f.id)) }
                    open(Screen.Conversation(c.id))
                } catch (e: CommunityException) {
                    onError(e.message)
                }
            }
        }) { Text("Message", color = CommunityGlass.IceBlue) }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More for ${f.handle}", tint = CommunityGlass.TextMuted) }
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
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    suspend fun reload() {
        invitations = try {
            controller.call { it.partyInvitations() }
        } catch (e: CommunityException) {
            error = e.message
            emptyList()
        }
    }
    LaunchedEffect(Unit) { reload() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        error?.let { Notice(it, warning = true) }
        SectionTitle("Invitations")
        val list = invitations
        if (list != null && list.isEmpty()) Notice("No invitations right now. Start a Watch Party from a title's page and invite friends.")
        list?.forEach { inv ->
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().smokedGlass().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(inv.title, color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
                Text(
                    "${inv.host?.handle ?: "A friend"} invited you" + (inv.scheduledAt?.let { " · starts ${whenLabel(it)}" } ?: ""),
                    color = CommunityGlass.TextMuted, fontSize = 13.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton("Join") {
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
                    TextButton(onClick = { scope.launch { runCatching { controller.call { it.declinePartyInvite(inv.partyId) } }; reload() } }) { Text("Decline", color = CommunityGlass.TextMuted) }
                }
            }
        }
        SectionTitle("Your parties")
        WatchPartyTab(controller, open, nested = true)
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

/** Opens a private chat: loads its details, then the message list (shared with rooms). */
@Composable
internal fun ConversationScreen(controller: CommunityController, conversationId: String, me: Me, config: CommunityConfig, open: (Screen) -> Unit, back: () -> Unit) {
    var info by remember(conversationId) { mutableStateOf<ConversationInfo?>(null) }
    var room by remember(conversationId) { mutableStateOf<com.mugiverse.community.model.RoomInfo?>(null) }
    var error by remember(conversationId) { mutableStateOf<String?>(null) }
    LaunchedEffect(conversationId) {
        try {
            info = controller.call { it.conversation(conversationId) }
            room = controller.call { it.room(conversationId) }
            controller.call { it.markRead(conversationId) }
            controller.refreshUnread()
        } catch (e: CommunityException) {
            error = e.message
        }
    }
    val i = info
    val r = room
    if (i == null || r == null) {
        Message(error ?: "Opening…", back)
        return
    }
    RoomScreen(
        controller, r.copy(title = chatTitle(i, me)), me, config, open, back,
        conversation = i,
        onConversationChanged = { info = it },
    )
}

/** Members, roles, pins, goals, spoiler mode, mute, leave and delete. */
@Composable
internal fun ConversationDetails(controller: CommunityController, conversationId: String, me: Me, open: (Screen) -> Unit, back: () -> Unit, onGone: () -> Unit) {
    var info by remember { mutableStateOf<ConversationInfo?>(null) }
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
private fun InviteFriendCard(controller: CommunityController, me: Me) {
    val owner = me.role == "owner"
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var qr by remember { mutableStateOf(false) }
    // owner Dec 20: one small row; tap it for the full invite options
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (!expanded) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).smokedGlass(RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = "Show invite options") { expanded = true }
                .heightIn(min = 48.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Invite a friend", color = CommunityGlass.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text("Share", color = CommunityGlass.IceBlue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        return
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).smokedGlass(RoundedCornerShape(18.dp)).padding(16.dp),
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
