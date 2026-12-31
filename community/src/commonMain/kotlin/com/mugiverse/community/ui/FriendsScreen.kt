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
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import com.mugiverse.community.model.PartyInfo
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ChatBubbleOutline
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

private enum class FriendsTab(val label: String) { Chats("Chats"), People("People"), Parties("Party"), Settings("Settings") }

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
internal fun FriendsHome(controller: CommunityController, me: Me, config: CommunityConfig, open: (Screen) -> Unit, back: () -> Unit, bar: (@Composable () -> Unit)? = null) {
    var tab by rememberSaveable { mutableStateOf(FriendsTab.Chats) }
    /** For the line under the title: people online, and waiting invitations. */
    var online by remember { mutableStateOf(controller.chats.friends?.friends.orEmpty().count { it.activeRecently }) }
    var invites by remember { mutableStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val unread by controller.unread.collectAsState()
    LaunchedEffect(Unit) {
        // Light background check while Friends is open (no push service).
        while (true) {
            controller.refreshUnread()
            delay(60_000)
        }
    }
    val skin = LocalFriendsSkin.current
    BoxWithConstraints(Modifier.fillMaxSize().then(skin?.page() ?: Modifier)) {
        val wide = maxWidth >= 840.dp
        val list: @Composable (Modifier) -> Unit = { modifier ->
            // owner Dec 20: the title sat under the status bar (clock, notifications); it starts below it now
            var barHeight by remember { mutableStateOf(0) }
            val above = with(androidx.compose.ui.platform.LocalDensity.current) { barHeight.toDp() }
            ToTopHost(if (skin != null) modifier else modifier.friendsPage(), if (bar != null) above + 12.dp else 28.dp) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars)) {
                Row(Modifier.fillMaxWidth().padding(start = if (bar == null) 4.dp else 17.dp, end = 14.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    // the Library's bar has the way back in it
                    if (bar == null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = inkNow) }
                    Column(Modifier.weight(1f)) {
                        Text("Friends", color = inkNow, fontSize = if (skin != null) 32.sp else 27.sp, lineHeight = if (skin != null) 37.sp else 31.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(
                            when (tab) {
                                FriendsTab.Chats -> if (unread.chats == 0) "No new messages" else if (unread.chats == 1) "1 new message" else "New messages in ${unread.chats} chats"
                                FriendsTab.People -> if (unread.requests == 1) "1 friend request" else if (unread.requests > 1) "${unread.requests} friend requests" else if (online == 0) "Nobody online right now" else "$online online now"
                                FriendsTab.Parties -> if (invites == 0) "Watch together" else if (invites == 1) "1 invite" else "$invites invites"
                                FriendsTab.Settings -> "Yours to change"
                            },
                            color = softNow, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (skin != null) Box(Modifier.clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Your account") { open(Screen.Account) }) {
                        SkinFace(skin, me.avatar, 48.dp, online = false, ring = true)
                    } else Box(Modifier.clip(CircleShape).background(FriendsLook.Accent).padding(2.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Your account") { open(Screen.Account) }) {
                        PresetAvatar(me.avatar, 40.dp)
                    }
                }
                val tabs = FriendsTab.entries
                FriendsTabs(tabs.map { it.label }, tab.ordinal, listOf(unread.chats, unread.requests, invites, 0)) { tab = tabs[it] }
                val room = if (bar != null) 118.dp else 28.dp
                when (tab) {
                    FriendsTab.Chats -> ChatsPane(controller, selected, room) { id -> if (wide) selected = id else open(Screen.Conversation(id)) }
                    FriendsTab.People -> PeoplePane(controller, open, me, room) { online = it }
                    FriendsTab.Parties -> PartiesPane(controller, open, onAddFriend = { tab = FriendsTab.People }, room = room) { invites = it }
                    FriendsTab.Settings -> SettingsPane(controller, open, room, me)
                }
            }
            if (bar != null) Box(Modifier.align(Alignment.BottomCenter).onSizeChanged { barHeight = it.height }) { bar() }
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                list(Modifier.width(380.dp).fillMaxHeight())
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    val id = selected
                    if (id == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Choose a chat", color = skin?.soft ?: CommunityGlass.TextMuted) }
                    } else {
                        OwnColors { ConversationScreen(controller, id, me, config, open, back = { selected = null }) }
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

/** What a chat is, or that something new is in it. */
private fun chatLine(c: ConversationSummary, fresh: Boolean) = buildString {
    append(if (fresh) "New message" else kindLabel(c.kind))
    if (!fresh) c.story?.let { append(" · ${formatLabel(it.format)}") }
    if (c.muted) append(" · muted")
    if (c.paused) append(" · paused for now")
}

@Composable
private fun ChatsPane(controller: CommunityController, selected: String?, room: androidx.compose.ui.unit.Dp, onOpen: (String) -> Unit) {
    // what was last seen shows at once (coming back from a chat), then it refreshes
    var chats by remember { mutableStateOf(controller.chats.conversations) }
    var error by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    suspend fun reload() {
        try {
            chats = controller.call { it.conversations() }
            controller.chats.conversations = chats
            error = null
        } catch (e: CommunityException) {
            error = e.message
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            reload()
            delay(20_000)
        }
    }
    val skin = LocalFriendsSkin.current
    if (skin != null) {
        // the faces above the chats; they also say who is here
        var friends by remember { mutableStateOf(controller.chats.friends?.friends.orEmpty()) }
        LaunchedEffect(Unit) { runCatching { controller.call { it.friends() } }.onSuccess { controller.chats.friends = it; friends = it.friends } }
        val scope = rememberCoroutineScope()
        Refreshable(controller, Modifier.fillMaxSize(), onRefresh = { reload() }) { LazyColumn(Modifier.fillMaxSize(), state = androidx.compose.foundation.lazy.rememberLazyListState().withToTop(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = room), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            error?.let { item(key = "error") { Text(it, color = warnNow, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 5.dp)) } }
            item(key = "faces") { SkinFaces(skin, friends, { f -> scope.launch { openChatWith(controller, f.id, onOpen) { error = it } } }) { writing = true } }
            item(key = "title") { FriendsPart("Your chats", "+ New chat") { writing = true } }
            val list = chats
            if (list != null && list.isEmpty()) item(key = "none") {
                Text("No chats yet. Write to a friend, or start a group.", color = skin.soft, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 6.dp))
            }
            if (!list.isNullOrEmpty()) item(key = "chats") {
                SkinPanel(skin) {
                    list.forEach { c ->
                        val fresh = c.unread && !c.muted
                        val who = c.with.firstOrNull()?.id
                        androidx.compose.runtime.key(c.id) { SkinChat(skin, controller, c, chatTitle(c), chatLine(c, fresh), fresh, c.id == selected, friends.any { it.id == who && it.activeRecently }) { onOpen(c.id) } }
                    }
                }
            }
            item(key = "start") { SkinPanel(skin) { SkinChoice(skin, Icons.Rounded.Groups, "Start a group or room", "Group, Story Room or Read Together", { creating = true }) } }
        } }
    } else Column(Modifier.fillMaxSize()) {
        error?.let { Notice(it, warning = true) }
        Refreshable(controller, Modifier.weight(1f), onRefresh = { reload() }) { LazyColumn(Modifier.fillMaxSize(), state = androidx.compose.foundation.lazy.rememberLazyListState().withToTop(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = room), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val list = chats
            item(key = "title") { FriendsPart("Your chats", "+ New chat") { writing = true } }
            if (list != null && list.isEmpty()) item(key = "none") {
                Text("No chats yet. Write to a friend, or start a group.", color = FriendsLook.Muted, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 6.dp))
            }
            // no message previews: nothing slips past Spoiler Shield
            items(list.orEmpty(), key = { it.id }) { c ->
                val fresh = c.unread && !c.muted
                val person = c.with.firstOrNull()?.avatar ?: "avatar_01"
                val story = c.story
                TintCard(presetTint(if (c.kind == "dm") person else c.id), onClick = { onOpen(c.id) }, selected = c.id == selected) {
                    when {
                        c.kind == "dm" -> PresetAvatar(person, 50.dp)
                        story != null -> Poster(controller, story.title, story.mediaKey, 50.dp, 50.dp)
                        else -> ColorTile(Icons.Rounded.Groups, presetTint(c.id), 50.dp)
                    }
                    CardWords(
                        chatTitle(c),
                        chatLine(c, fresh),
                    )
                    if (fresh) Box(Modifier.padding(end = 10.dp).size(22.dp).background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(FriendsLook.Accent.copy(alpha = 0.5f), Color.Transparent))), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(11.dp).clip(CircleShape).background(FriendsLook.Accent))
                    }
                }
            }
            item(key = "start") {
                Row(
                    Modifier.fillMaxWidth().glassCard().clickable(role = Role.Button) { creating = true }.heightIn(min = 52.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Add, null, tint = CommunityGlass.Text, modifier = Modifier.size(22.dp))
                    Text("Start a group or room", color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = FriendsLook.Muted)
                }
            }
        } }
    }
    if (writing) OwnColors { WriteToDialog(controller, onDismiss = { writing = false }) { writing = false; onOpen(it) } }
    if (creating) OwnColors { NewChatDialog(controller, preset = null, onDismiss = { creating = false }) { info ->
        creating = false
        controller.chats.update(info.id) { it.copy(info = info) }
        onOpen(info.id)
    } }
}

@Composable
private fun PeoplePane(controller: CommunityController, open: (Screen) -> Unit, me: Me, room: androidx.compose.ui.unit.Dp, onOnline: (Int) -> Unit) {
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
            onOnline(data?.friends.orEmpty().count { it.activeRecently })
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

    val tv = rememberTvLink(controller, onError = { error = it }, onInfo = { info = it })
    val scan = rememberQrScanner { scanned ->
        when {
            scanned == null -> Unit
            // a TV's code works here too
            scanned.trim().uppercase().startsWith("MUGILINK:") -> tv.preview(scanned.trim())
            else -> lookup(scanned)
        }
    }
    LaunchedEffect(Unit) { reload() }

    // owner-approved mockup, Dec 24: your code first (hidden until you show it), then your friends
    var adding by rememberSaveable { mutableStateOf(false) }
    var showCode by rememberSaveable { mutableStateOf(false) }
    Refreshable(controller, Modifier.fillMaxSize(), onRefresh = { reload() }) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState().withToTop()).padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = room), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        error?.let { Text(it, color = warnNow, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 5.dp)) }
        info?.let { Text(it, color = noteNow, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 5.dp)) }
        val d = data

        val toggle: () -> Unit = { showCode = !showCode; if (!showCode) showQr = false }
        val codeDetails: @Composable () -> Unit = {
            if (showCode && d != null) Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(d.code, color = inkNow, fontSize = 27.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, maxLines = 1)
                Text("Give it only to people you know. It works only inside MugiVerse.", color = softNow, fontSize = 14.sp)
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
        val skin = LocalFriendsSkin.current
        val hero = if (skin != null) d?.friends.orEmpty().firstOrNull { it.watching != null } else null

        if (skin == null) Column(Modifier.fillMaxWidth().heroCard()) {
            Row(Modifier.fillMaxWidth().padding(start = 11.dp, end = 9.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ColorTile(Icons.Rounded.QrCode2, Color(0xFF3A5FA3), 48.dp)
                CardWords("My friend code", "So friends can add you")
                WordPill(if (showCode) "Hide" else "Show", toggle)
            }
            codeDetails()
        }
        if (skin != null && hero != null) FriendRow(controller, hero, open, onChanged = { scope.launch { reload() } }, onError = { error = it }) { more, message ->
            SkinPictureCard(skin, controller, hero.watching?.mediaKey, null, tall = 190.dp, onClick = more) { on ->
                Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    SkinFace(on, hero.avatar, 50.dp, online = true)
                    Column(Modifier.weight(1f)) {
                        Text("${hero.handle} is watching", color = on.ink, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(hero.watching?.title.orEmpty(), color = on.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    SkinRound(on, "Message ${hero.handle}", message)
                }
            }
        }

        if (d != null && d.incoming.isNotEmpty()) {
            if (skin == null) FriendsPart(if (d.incoming.size == 1) "Friend request" else "Friend requests")
            d.incoming.forEach { r ->
                PersonCard(r.from?.avatar ?: "avatar_01", r.from?.handle ?: "member", "Wants to be friends") {
                    MainButton("Accept", compact = true) { scope.launch { runCatching { controller.call { it.answerFriendRequest(r.id, true) } }.onFailure { error = it.message }; reload() } }
                    IconButton(onClick = { scope.launch { runCatching { controller.call { it.answerFriendRequest(r.id, false) } }; reload() } }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Decline", tint = softNow)
                    }
                }
            }
        }

        FriendsPart("Your friends", if (adding) "Close" else "+ Add") { adding = !adding }
        if (adding) Row(Modifier.fillMaxWidth().panelNow(Modifier.glassCard()).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = code, onValueChange = { code = it.take(40) }, singleLine = true, shape = CommunityGlass.Pill,
                placeholder = { Text("Friend's code") }, colors = glassFieldColors(), modifier = Modifier.weight(1f),
                trailingIcon = { IconButton(onClick = scan) { Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan a QR code (asks for the camera)", tint = noteNow) } },
            )
            MainButton("Find", enabled = code.isNotBlank()) { lookup(code) }
        }
        d?.outgoing.orEmpty().forEach { r ->
            PersonCard(r.to?.avatar ?: "avatar_01", r.to?.handle ?: "member", "Request sent") {
                SoftButton("Cancel") { scope.launch { runCatching { controller.call { it.cancelFriendRequest(r.id) } }; reload() } }
            }
        }
        if (d != null && d.friends.isEmpty()) Text("No friends yet. Tap + Add and type their code.", color = softNow, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp))
        // online first, then by name
        val sorted = d?.friends.orEmpty().sortedWith(compareByDescending<Friend> { it.activeRecently }.thenBy { it.handle.lowercase() })
        if (skin == null) {
            sorted.forEach { f -> FriendRow(controller, f, open, onChanged = { scope.launch { reload() } }, onError = { error = it }) }
            if (d != null) InviteFriendCard(controller, me)
        } else {
            val rest = sorted.filter { it.id != hero?.id }
            if (rest.isNotEmpty()) SkinPanel(skin) {
                rest.forEach { f -> androidx.compose.runtime.key(f.id) {
                    FriendRow(controller, f, open, onChanged = { scope.launch { reload() } }, onError = { error = it }) { more, message ->
                        SkinLine(more) {
                            SkinFace(skin, f.avatar, 50.dp, f.activeRecently || f.watching != null, ring = false)
                            val lately = f.lately.takeIf { it.isNotEmpty() }?.joinToString(prefix = "Lately: ") { it.title }
                            val state = f.watching?.let { "Watching ${it.title}" } ?: if (f.activeRecently) "Online" else "Not online"
                            // the green dot says "online" already
                            SkinWords(skin, f.handle, if (lately != null && f.activeRecently && f.watching == null) lately else state, extra = lately.takeIf { !f.activeRecently || f.watching != null })
                            SkinRound(skin, "Message ${f.handle}", message)
                        }
                    }
                } }
            }
            SkinPanel(skin) {
                SkinChoice(skin, Icons.Rounded.QrCode2, "My friend code", "So friends can add you", toggle, end = { SkinKey(skin, if (showCode) "Hide" else "Show", toggle) }, below = codeDetails)
                if (d != null) InviteFriendCard(controller, me)
            }
        }
    } }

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

/** Someone you aren't friends with yet, and what you can do about it. */
@Composable
private fun PersonCard(avatar: String, name: String, line: String, actions: @Composable () -> Unit) {
    val skin = LocalFriendsSkin.current
    if (skin != null) SkinPanel(skin) {
        SkinLine(null) {
            PresetAvatar(avatar, 50.dp)
            SkinWords(skin, name, line)
            actions()
        }
    } else TintCard(presetTint(avatar)) {
        PresetAvatar(avatar, 50.dp)
        CardWords(name, line)
        actions()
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

/** Linking a TV: from a scanned or typed code, with a question before it signs in as you. */
private class TvLink(val devices: List<LinkedDevice>, val preview: (String) -> Unit, val reload: () -> Unit)

@Composable
private fun rememberTvLink(controller: CommunityController, onError: (String?) -> Unit, onInfo: (String) -> Unit, onLinked: () -> Unit = {}): TvLink {
    var devices by remember { mutableStateOf<List<LinkedDevice>>(emptyList()) }
    var linkConfirm by remember { mutableStateOf<Pair<String, String>?>(null) } // code to label
    val scope = rememberCoroutineScope()
    fun reload() { scope.launch { runCatching { devices = controller.call { it.devices() }.devices } } }
    fun preview(raw: String) {
        scope.launch {
            try {
                linkConfirm = raw to controller.call { it.previewLink(raw) }.label
                onError(null)
            } catch (e: CommunityException) {
                onError(e.message)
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
                            onInfo("${done.label} is linked. It signs in by itself in a few seconds.")
                            onLinked()
                            onError(null)
                        } catch (e: CommunityException) {
                            onError(e.message)
                        }
                        linkConfirm = null
                    }
                }) { Text("Link", color = CommunityGlass.IceBlue) }
            },
            dismissButton = { TextButton(onClick = { linkConfirm = null }) { Text("Cancel", color = CommunityGlass.TextMuted) } },
        )
    }

    return TvLink(devices, ::preview, ::reload)
}

/** Settings: everything that's yours to change (owner-approved mockup, Dec 24). */
@Composable
private fun SettingsPane(controller: CommunityController, open: (Screen) -> Unit, room: androidx.compose.ui.unit.Dp, me: Me) {
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var tvsOpen by rememberSaveable { mutableStateOf(false) }
    var tvCode by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val tv = rememberTvLink(controller, onError = { error = it }, onInfo = { info = it }, onLinked = { tvCode = "" })
    val scan = rememberQrScanner { scanned -> scanned?.trim()?.let { tv.preview(it) } }
    LaunchedEffect(Unit) { tv.reload() }
    Refreshable(controller, Modifier.fillMaxSize(), onRefresh = { tv.reload() }) { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState().withToTop(careful = true)).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = room), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        error?.let { Text(it, color = warnNow, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 5.dp)) }
        info?.let { Text(it, color = noteNow, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 5.dp)) }
        val skin = LocalFriendsSkin.current
        if (skin != null) Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SkinFace(skin, me.avatar, 84.dp, online = false, ring = true)
            Text(me.handle, color = skin.ink, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            Text("Name and picture", color = skin.soft, fontSize = 14.sp)
            SkinKey(skin, "Your account") { open(Screen.Account) }
        }
        SettingsGroup {
        if (skin == null) ChoiceCard(Icons.Rounded.Person, Color(0xFF5B4A9A), "Your account", "Name and picture", { open(Screen.Account) })
        SettingChoice(Icons.Rounded.Shield, Color(0xFF2B6F7E), "Privacy", "Who sees what you do", { open(Screen.Privacy) })
        SettingChoice(Icons.Rounded.IosShare, Color(0xFF8A5B3C), "Send my extensions", "Share your list with a friend", { open(Screen.ShareExtensions) })
        var pictureOpen by rememberSaveable { mutableStateOf(false) }
        var picture by remember { mutableStateOf(controller.partyPicture()) }
        SettingChoice(
            Icons.Rounded.HighQuality, Color(0xFF3E5FA8), "Watch Party picture", picture.title, { pictureOpen = !pictureOpen },
            below = if (!pictureOpen) null else ({
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                    com.mugiverse.community.party.PictureChoice.entries.forEach { c ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.RadioButton) { picture = c; controller.savePartyPicture(c) }.heightIn(min = 60.dp).padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(c.title, color = inkNow, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                Text(c.text, color = softNow, fontSize = 15.sp)
                            }
                            androidx.compose.material3.RadioButton(selected = c == picture, onClick = null, colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = skin?.ink ?: FriendsLook.Accent, unselectedColor = skin?.soft ?: Color(0xFF7D8CA6)))
                        }
                    }
                }
            }),
        )
        SettingChoice(
            Icons.Rounded.Tv, Color(0xFF3F7D56), "Link a TV", if (tv.devices.isEmpty()) "Use Friends on your TV" else tv.devices.joinToString { it.label } + " linked", { tvsOpen = !tvsOpen },
            below = if (!tvsOpen) null else ({
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    tv.devices.forEach { device ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (skin?.light == true) Color(0x66FFFFFF) else Color(0x38000000)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(device.label, color = inkNow, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Last used ${agoLabel(device.lastSeenAt)}", color = softNow, fontSize = 14.sp, maxLines = 1)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                // "Send my extensions" to this TV: it shows them within a minute while MugiVerse TV is open.
                                SoftButton("Send extensions") {
                                    scope.launch {
                                        val pack = runCatching { controller.extensionsPack() }.getOrNull()
                                        if (pack == null) { info = "This phone has no extensions to send yet."; return@launch }
                                        runCatching { controller.call { it.sendExtensionsToDevice(device.id, pack) } }
                                            .onSuccess { info = "Sent to ${device.label}. Open MugiVerse TV there: your extensions show up within a minute." }
                                            .onFailure { error = it.message }
                                    }
                                }
                                SoftButton("Unlink", danger = true) {
                                    scope.launch {
                                        runCatching { controller.call { it.unlinkDevice(device.id) } }
                                            .onSuccess { info = "${device.label} was unlinked and signed out." }.onFailure { error = it.message }
                                        tv.reload()
                                    }
                                }
                            }
                        }
                    }
                    Text("On the TV: MugiVerse TV → Social → Link this TV. Scan its QR or type the code.", color = softNow, fontSize = 14.sp, lineHeight = 19.sp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = tvCode, onValueChange = { tvCode = it.take(20) }, singleLine = true, shape = CommunityGlass.Pill,
                            placeholder = { Text("TV code") }, colors = glassFieldColors(), modifier = Modifier.weight(1f),
                            trailingIcon = { IconButton(onClick = scan) { Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan the TV's QR code (asks for the camera)", tint = noteNow) } },
                        )
                        MainButton("Link", enabled = tvCode.isNotBlank()) { tv.preview(tvCode) }
                    }
                }
            }),
        )
        }
    } }
}

/** One panel for all of them in the glass look, cards of their own otherwise. */
@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    val skin = LocalFriendsSkin.current
    if (skin != null) SkinPanel(skin, content) else Column(verticalArrangement = Arrangement.spacedBy(9.dp)) { content() }
}

@Composable
private fun SettingChoice(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, name: String, line: String?, onClick: () -> Unit, below: (@Composable () -> Unit)? = null) {
    val skin = LocalFriendsSkin.current
    if (skin != null) SkinChoice(skin, icon, name, line, onClick, below = below) else ChoiceCard(icon, color, name, line, onClick, below)
}

/** "+ New chat": who do you want to write to? */
@Composable
private fun WriteToDialog(controller: CommunityController, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    var friends by remember { mutableStateOf(controller.chats.friends?.friends) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { runCatching { controller.call { it.friends() } }.onSuccess { controller.chats.friends = it; friends = it.friends }.onFailure { if (friends == null) error = it.message } }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF122038), titleContentColor = CommunityGlass.Text, textContentColor = CommunityGlass.Text,
        title = { Text("Write to", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                error?.let { Text(it, color = CommunityGlass.Warning) }
                if (friends?.isEmpty() == true) Text("No friends yet. Add them under People.", color = FriendsLook.Muted, fontSize = 15.sp)
                friends.orEmpty().sortedBy { it.handle.lowercase() }.forEach { f ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) {
                            scope.launch { openChatWith(controller, f.id, onOpen) { error = it } }
                        }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PresetAvatar(f.avatar, 42.dp)
                        Text(f.handle, color = CommunityGlass.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = FriendsLook.Accent) } },
    )
}

/** Your chat with this friend, made when there is none yet. */
private suspend fun openChatWith(controller: CommunityController, friend: String, onOpen: (String) -> Unit, onError: (String) -> Unit) {
    try {
        val c = controller.call { it.createConversation(NewConversation(kind = "dm", with = friend)) }
        controller.chats.update(c.id) { it.copy(info = c) }
        onOpen(c.id)
    } catch (e: CommunityException) {
        onError(e.message)
    }
}

@Composable
private fun FriendRow(controller: CommunityController, f: Friend, open: (Screen) -> Unit, onChanged: () -> Unit, onError: (String) -> Unit, look: (@Composable (more: () -> Unit, message: () -> Unit) -> Unit)? = null) {
    var menu by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val watching = f.watching
    val online = f.activeRecently || watching != null
    // tap the card for the rest (mute, remove, block)
    Box {
        if (look != null) look({ menu = true }) { scope.launch { openChatWith(controller, f.id, { open(Screen.Conversation(it)) }, onError) } }
        else TintCard(presetTint(f.avatar), onClick = { menu = true }) {
            PresetAvatar(f.avatar, 50.dp)
            CardWords(
                f.handle, if (watching != null) "Watching ${watching.title}" else if (online) "Online" else "Not online",
                dot = if (online) FriendsLook.Online else null, extra = f.lately.takeIf { it.isNotEmpty() }?.joinToString(prefix = "Lately: ") { it.title },
            )
            RoundGlassButton(Icons.Rounded.ChatBubbleOutline, "Message ${f.handle}") { scope.launch { openChatWith(controller, f.id, { open(Screen.Conversation(it)) }, onError) } }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Message") }, onClick = {
                menu = false
                scope.launch { openChatWith(controller, f.id, { open(Screen.Conversation(it)) }, onError) }
            })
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

/** Pick friends (multi-select), used for groups, Story Rooms, Reading Together and party invites. */
@Composable
internal fun FriendPicker(friends: List<Friend>, chosen: Set<String>, max: Int, onChange: (Set<String>) -> Unit) {
    if (friends.isEmpty()) {
        Text("No friends yet. Add them under People, then you can invite them here.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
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
                Poster(controller, t.title, t.mediaKey, 48.dp, 68.dp)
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
    val skin = LocalFriendsSkin.current
    if (!expanded) {
        if (skin != null) {
            SkinChoice(skin, Icons.Rounded.Share, "Invite a friend", "Send them MugiVerse", { expanded = true }, end = { SkinKey(skin, "Invite") { expanded = true } })
            return
        }
        Row(Modifier.fillMaxWidth().glassCard()) {
            SettingRow("Invite a friend", "Send them MugiVerse through any app", tile = { IconTile(Icons.Rounded.Share) }, onClick = { expanded = true }) {
                MainButton("Invite", compact = true) { expanded = true }
            }
        }
        return
    }
    Column(
        Modifier.fillMaxWidth().then(if (skin == null) Modifier.heroCard() else Modifier).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Invite a friend", color = inkNow, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                "Close", color = skin?.soft ?: CommunityGlass.TextMuted, fontSize = 13.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { expanded = false; qr = false }.padding(6.dp),
            )
        }
        Text(
            if (owner) "Sends them the download link and a one-time invite code in one message."
            else "Send them the link to download MugiVerse. Invite codes come from the owner.",
            color = skin?.soft ?: CommunityGlass.TextMuted, fontSize = 13.sp,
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
        note?.let { Text(it, color = skin?.soft ?: CommunityGlass.TextMuted, fontSize = 12.sp) }
    }
}
