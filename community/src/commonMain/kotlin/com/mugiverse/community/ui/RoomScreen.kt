package com.mugiverse.community.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.mugiverse.community.model.TitleCard
import com.mugiverse.community.state.CHAT_PAGE
import com.mugiverse.community.state.connects
import com.mugiverse.community.state.mergeNewest
import com.mugiverse.community.state.placeOf
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.ConfirmedProgress
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.CommunityConfig
import com.mugiverse.community.model.ConversationInfo
import com.mugiverse.community.model.EvidenceItem
import com.mugiverse.community.model.Me
import com.mugiverse.community.model.ReportSnapshot
import com.mugiverse.community.model.NewPost
import com.mugiverse.community.model.Post
import com.mugiverse.community.model.PublicProfile
import com.mugiverse.community.model.ReportRequest
import com.mugiverse.community.model.RoomInfo
import com.mugiverse.community.model.SpoilerScope
import com.mugiverse.community.spoiler.SpoilerShield
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.launch
import kotlinx.serialization.json.put

internal val REACTION_EMOJI = mapOf(
    "like" to "👍", "love" to "❤️", "laugh" to "😂", "wow" to "😮", "sad" to "😢", "fire" to "🔥", "clap" to "👏", "think" to "🤔",
)

@Composable
internal fun RoomScreen(
    controller: CommunityController,
    room: RoomInfo,
    me: Me,
    config: CommunityConfig,
    open: (Screen) -> Unit,
    back: () -> Unit,
    /** Private chats (DMs, groups, Story Rooms, Reading Together): members only; no staff tools. */
    conversation: ConversationInfo? = null,
    onConversationChanged: (ConversationInfo) -> Unit = {},
    /** Something went wrong while opening the chat around these messages. */
    openError: String? = null,
) {
    val cached = remember(room.id) { if (conversation != null) controller.chats.chat(room.id) else null }
    val posts = remember(room.id) { mutableStateListOf<Post>().apply { cached?.posts?.let { addAll(it) } } }
    val authors = remember(room.id) { mutableStateMapOf<String, PublicProfile>().apply { cached?.authors?.let { putAll(it) } } }
    val revealed = remember(room.id) { mutableStateMapOf<String, Boolean>() }
    var loading by remember(room.id) { mutableStateOf(true) }
    var loadingOlder by remember(room.id) { mutableStateOf(false) }
    // Nothing older than what's shown: a page that isn't full is the whole chat.
    var reachedEnd by remember(room.id) { mutableStateOf((cached?.posts?.size ?: 0) < CHAT_PAGE) }
    var error by remember(room.id) { mutableStateOf<String?>(null) }
    var replyTo by remember(room.id) { mutableStateOf<Post?>(null) }
    var reporting by remember(room.id) { mutableStateOf<Post?>(null) }
    var progress by remember(room.id) { mutableStateOf<ConfirmedProgress?>(null) }
    var pickingProgress by remember { mutableStateOf(false) }
    var following by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val story = room.kind == "story"
    // Spoiler Shield works per story, on this device. Originals without a catalog id use the chat.
    val mediaKey = room.mediaKey ?: if (conversation != null && story) room.id else null
    val strict = conversation?.spoilerMode == "strict"
    var pinsOpen by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    val selected = remember(room.id) { mutableStateListOf<String>() }
    // press and hold: the message and where its top edge was on this screen
    var held by remember(room.id) { mutableStateOf<Pair<String, Float>?>(null) }
    var sendingExtensions by remember { mutableStateOf(false) }
    var sendingTitle by remember { mutableStateOf(false) }
    var watching by remember { mutableStateOf(false) }
    var startingShare by remember { mutableStateOf(false) }
    // refreshes can overlap (opening, live pings): an older answer never replaces a newer one
    val order = remember(room.id) { longArrayOf(0L, 0L) }

    fun remember50() {
        if (conversation != null) controller.chats.update(room.id) { it.copy(posts = posts.take(CHAT_PAGE), authors = authors.toMap()) }
    }

    fun show(next: List<Post>) {
        if (posts.toList() != next) {
            posts.clear()
            posts.addAll(next)
        }
        remember50()
    }

    fun merge(page: List<Post>, people: List<PublicProfile>) {
        people.forEach { authors[it.id] = it }
        val byId = posts.associateBy { it.id }.toMutableMap()
        page.forEach { byId[it.id] = it }
        show(byId.values.sortedByDescending { it.seq })
    }

    fun markRead() {
        if (conversation == null) return
        controller.chats.markRead(room.id)
        scope.launch {
            runCatching { controller.call { it.markRead(room.id) } }
            controller.refreshUnread()
        }
    }

    suspend fun loadNewest() {
        val ticket = ++order[0]
        val newestBefore = posts.firstOrNull()?.seq ?: -1L
        try {
            val page = controller.call { it.posts(room.id, limit = CHAT_PAGE) }
            if (ticket < order[1]) return
            val replaceAll = order[1] == 0L
            order[1] = ticket
            page.authors.forEach { authors[it.id] = it }
            if (page.posts.size < CHAT_PAGE) reachedEnd = true
            else if (replaceAll || !connects(posts, page.posts)) reachedEnd = false
            val changed = page.posts.firstOrNull()?.seq != newestBefore
            show(mergeNewest(posts.toList(), page.posts, newestBefore, replaceAll))
            error = null
            if (replaceAll || changed) markRead()
        } catch (e: CommunityException) {
            error = e.message
        } finally {
            loading = false
        }
    }

    suspend fun loadOlder() {
        if (loadingOlder) return
        loadingOlder = true
        try {
            val page = controller.call { it.posts(room.id, before = posts.lastOrNull()?.seq, limit = CHAT_PAGE) }
            merge(page.posts, page.authors)
            if (page.posts.size < CHAT_PAGE) reachedEnd = true
        } catch (e: CommunityException) {
            error = e.message
        } finally {
            loadingOlder = false
        }
    }

    fun act(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CommunityException) {
                error = e.message
            }
        }
    }

    fun sendCard(card: TitleCard) = act {
        val page = controller.call { it.post(room.id, NewPost(body = "", card = card, spoiler = if (story) SpoilerScope.None else null)) }
        merge(page.posts, page.authors)
        error = null
    }

    LaunchedEffect(room.id, mediaKey) { if (mediaKey != null) progress = controller.progressFor(mediaKey) }
    LaunchedEffect(room.id) { loadNewest() }
    androidx.compose.runtime.DisposableEffect(room.id) {
        controller.openChat = room.id
        onDispose { if (controller.openChat == room.id) controller.openChat = null }
    }

    // Live updates: each ping (and each reconnect) re-reads the newest messages through the API.
    LaunchedEffect(room.id) {
        // At most one refresh every 3 seconds, however busy the room is (free-plan requests).
        controller.roomUpdates(room.id).collect {
            loadNewest()
            kotlinx.coroutines.delay(3_000)
        }
    }

    // A quiet safety net for the live connection: read again every 25 s while the chat is open.
    LaunchedEffect(room.id) {
        while (true) {
            kotlinx.coroutines.delay(25_000)
            loadNewest()
        }
    }

    val dm = conversation?.kind == "dm"
    val friend = if (dm) conversation?.members?.firstOrNull { it.id != me.id } else null
    // Active status comes from the friends list; asked for only when what we have is old.
    var active by remember(friend?.id) { mutableStateOf(controller.chats.friendsFresh() && controller.chats.friends?.friends?.firstOrNull { it.id == friend?.id }?.activeRecently == true) }
    LaunchedEffect(friend?.id) {
        if (friend != null && !controller.chats.friendsFresh()) {
            runCatching { controller.call { it.friends() } }.onSuccess { o ->
                controller.chats.friends = o
                active = o.friends.firstOrNull { it.id == friend.id }?.activeRecently == true
            }
        }
    }

    fun verdictOf(post: Post): SpoilerShield.Verdict =
        if (strict && post.author != me.id && revealed[post.id] != true && post.removed == null) SpoilerShield.Verdict.Hide("Strict spoiler protection")
        else SpoilerShield.decide(post.spoiler, progress, revealed[post.id] == true)

    fun quoteOf(post: Post, length: Int): Quote =
        Quote(if (post.author == me.id) "You" else authors[post.author]?.handle ?: "member", if (post.body.isNullOrEmpty() && post.card != null && post.removed == null) when (post.card.kind) {
            "extensions" -> "Extensions"
            "party" -> "Watch Party invitation"
            "screen" -> "Screen sharing"
            else -> "Shared title"
        } else SpoilerShield.safePreview(post, progress, length))

    // Invitation cards: where each party stands for you, checked again while one is still open
    val partyStates = remember(room.id) { mutableStateMapOf<String, String>() }
    val partyIds = posts.filter { it.removed == null && it.card?.kind == "party" }.mapNotNull { it.card?.partyId }.distinct().take(20)
    LaunchedEffect(room.id, partyIds) {
        while (partyIds.any { partyStates[it] != "ended" }) {
            runCatching { controller.call { it.partyStatuses(partyIds.filter { id -> partyStates[id] != "ended" }) } }.onSuccess { partyStates.putAll(it) }
            kotlinx.coroutines.delay(30_000)
        }
    }
    val partyCards = remember(room.id, friend?.handle) {
        PartyCards(
            states = partyStates, nameOf = { authors[it]?.handle ?: "A friend" }, friend = friend?.handle,
            onAnswered = { id, state -> partyStates[id] = state },
        )
    }
    // Screen sharing: asked again while a card in view may still be live, and when a new one arrives
    val myShare = controller.screenShare?.mine?.collectAsState()?.value
    var liveShare by remember(room.id) { mutableStateOf<String?>(null) }
    val openShare = posts.firstOrNull { it.removed == null && it.card?.kind == "screen" }?.takeIf { it.card?.minutes == null }?.card?.shareId
    LaunchedEffect(room.id, openShare, myShare?.shareId) {
        liveShare = null
        while (openShare != null) {
            runCatching { controller.call { it.shareNow(room.id) } }.onSuccess { liveShare = it?.id ?: "" }
            if (liveShare == "") break
            kotlinx.coroutines.delay(20_000)
        }
    }
    val shareCards = remember(room.id, liveShare) { ShareCards(room.id, liveShare) { authors[it]?.handle ?: "A friend" } }
    val others = conversation?.members.orEmpty().filter { it.id != me.id }

    val root = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val keyboard = LocalSoftwareKeyboardController.current
    CompositionLocalProvider(LocalPartyCards provides partyCards, LocalShareCards provides shareCards) { Box(Modifier.fillMaxSize().friendsPage().onGloballyPositioned { root[0] = it }) {
        Column(Modifier.fillMaxSize().imePadding()) {
            ChatHeader(
                title = room.title,
                subtitle = when {
                    room.kind == "party" -> "Watch Party chat"
                    conversation == null -> "${room.followers} following"
                    dm -> if (active) "Active recently" else "Private chat"
                    else -> "${conversation.members.size} people"
                },
                active = active,
                avatar = if (dm) friend?.avatar ?: "avatar_01" else null,
                story = story,
                back = back,
                onDetails = if (conversation != null) ({ open(Screen.ConversationDetails(room.id)) }) else null,
                onRefresh = { scope.launch { loadNewest() } },
                onWatch = if (others.isNotEmpty()) ({ watching = true }) else null,
            ) {
                if (conversation == null && room.kind != "party") {
                    GlassPill(if (following) "Following" else "Follow", following) {
                        scope.launch {
                            runCatching { controller.call { it.follow(room.id, !following) } }.onSuccess { following = !following }
                        }
                    }
                }
            }
            if (myShare != null && myShare.roomId == room.id) ShareBanner(myShare, nameOf = { id -> others.firstOrNull { it.id == id }?.handle ?: "A friend" }, onPick = { controller.pickShow?.invoke() }) { controller.screenShare?.stop() }
            if (conversation != null && conversation.pins.isNotEmpty()) {
                Text(
                    "📌 ${conversation.pins.size} pinned",
                    color = FriendsLook.Accent, fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button) { pinsOpen = true }.padding(8.dp),
                )
            }
            if (conversation != null && (conversation.kind == "story" || conversation.kind == "reading")) {
                ReadingBar(controller, conversation, me, onChanged = onConversationChanged, onError = { error = it })
            }
            if (selecting) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().smokedGlass(RoundedCornerShape(14.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${selected.size} extra selected (up to 9)", color = CommunityGlass.Text, modifier = Modifier.weight(1f))
                    TextButton(onClick = { selecting = false }) { Text("Done", color = CommunityGlass.IceBlue) }
                }
            }
            if (story) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().smokedGlass(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button) { pickingProgress = true }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = CommunityGlass.IceBlue)
                    Column(Modifier.weight(1f)) {
                        Text("Spoiler Shield: ON", color = CommunityGlass.IceBlue, fontWeight = FontWeight.SemiBold)
                        Text(
                            progress?.let { "Showing spoilers up to ${progressLabel(it)}. Tap to change (stays on this phone)." }
                                ?: "Spoilers are hidden. Tap to set how far you are (stays on this phone).",
                            color = CommunityGlass.TextMuted,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
            if (room.locked) Notice("This room is locked by the moderators.", warning = true)
            (error ?: openError)?.let { Notice(it, warning = true) }

            val listState = rememberLazyListState()
            // A new message is shown right away unless you scrolled up to read (your own always is).
            LaunchedEffect(posts.firstOrNull()?.id) {
                if (posts.isNotEmpty() && (posts.first().author == me.id || listState.firstVisibleItemIndex <= 2)) listState.animateScrollToItem(0)
            }
            val now = nowMs()
            Refreshable(controller, Modifier.weight(1f).fillMaxWidth(), onRefresh = { loadNewest() }) { LazyColumn(Modifier.fillMaxSize(), state = listState, reverseLayout = true, contentPadding = PaddingValues(top = 8.dp, bottom = 10.dp)) {
                if (posts.isEmpty() && (loading || (error == null && openError == null))) item(key = "empty") { EmptyChat(room.title, if (dm) friend?.avatar ?: "avatar_01" else null, loading, Modifier.fillParentMaxSize()) }
                itemsIndexed(posts, key = { _, p -> p.id }) { index, post ->
                    val place = placeOf(posts, index, ::localDay)
                    Column(Modifier.fillMaxWidth()) {
                        if (place.newDay) DayPill(dayLabel(post.createdAt, now))
                        MessageRow(
                            controller = controller,
                            post = post,
                            place = place,
                            author = authors[post.author],
                            mine = post.author == me.id,
                            showName = !dm,
                            quote = post.replyTo?.let { id -> posts.firstOrNull { it.id == id } }?.let { quoteOf(it, 80) },
                            verdict = verdictOf(post),
                            pinned = conversation?.pins?.contains(post.id) == true,
                            selectable = selecting && reporting != null && post.id != reporting?.id,
                            selected = post.id in selected,
                            open = open,
                            onSelect = { if (post.id in selected) selected.remove(post.id) else if (selected.size < 9) selected.add(post.id) },
                            onReveal = { revealed[post.id] = true },
                            onReact = { reaction, on -> act { merge(listOf(controller.call { it.react(room.id, post.id, reaction, on) }), emptyList()) } },
                            onHold = { at ->
                                keyboard?.hide()
                                val r = root[0]
                                val y = if (r != null && at != null && r.isAttached && at.isAttached) r.localPositionOf(at, Offset.Zero).y else 0f
                                held = post.id to y
                            },
                        )
                    }
                }
                if (posts.isNotEmpty() && !reachedEnd) {
                    item(key = "older") {
                        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                            SoftButton(if (loadingOlder) "Loading…" else "Load earlier messages") { scope.launch { loadOlder() } }
                        }
                    }
                }
            } }

            ChatComposer(
                room = room,
                config = config,
                replyTo = replyTo?.let { quoteOf(it, 60) },
                onCancelReply = { replyTo = null },
                onSendExtensions = if (conversation?.kind == "dm" || conversation?.kind == "group") ({ sendingExtensions = true }) else null,
                onSendTitle = if (conversation != null) ({ sendingTitle = true }) else null,
                onParty = if (others.isNotEmpty()) ({ watching = true }) else null,
                partyHint = "Pick a title, invite ${friend?.handle ?: "this chat"}",
                onShareScreen = if (controller.screenShare != null && myShare == null && (dm || conversation?.kind == "group") && others.isNotEmpty()) ({ keyboard?.hide(); startingShare = true }) else null,
                onSend = { body, tags, spoiler, done ->
                    scope.launch {
                        try {
                            val page = controller.call { it.post(room.id, NewPost(body = body, replyTo = replyTo?.id, tags = tags, spoiler = spoiler)) }
                            merge(page.posts, page.authors)
                            replyTo = null
                            error = if (page.posts.firstOrNull()?.pendingReview == true) "Your message is waiting for a moderator to review it." else null
                            done(true)
                        } catch (e: CommunityException) {
                            // Blocked slurs: only the sender is told; the text stays in the box to edit.
                            error = e.message
                            done(false)
                        }
                    }
                },
            )
        }

        val hold = held
        val post = hold?.let { h -> posts.firstOrNull { it.id == h.first } }
        if (hold != null && post != null && post.removed == null) {
            val mine = post.author == me.id
            val pinned = conversation?.pins?.contains(post.id) == true
            fun relation(kind: String) = act {
                controller.call { it.setRelation(post.author, kind, true) }
                show(posts.filter { it.author != post.author })
            }
            fun close(then: () -> Unit): () -> Unit = { held = null; then() }
            HoldMenu(
                anchorY = hold.second,
                mine = mine,
                reactions = config.reactions,
                yours = post.mine,
                actions = holdActions(
                    mine = mine, name = authors[post.author]?.handle ?: "member", pinned = pinned,
                    canPin = conversation != null && (conversation.isAdmin || dm),
                    onReply = close { replyTo = post },
                    onPin = close {
                        act {
                            val pins = controller.call { it.pin(room.id, post.id, !pinned) }
                            conversation?.let { onConversationChanged(it.copy(pins = pins)) }
                        }
                    },
                    onMute = close { relation("mute") },
                    onReport = close { reporting = post },
                    onBlock = close { relation("block") },
                    onDelete = close {
                        act {
                            controller.call { it.deletePost(room.id, post.id) }
                            loadNewest()
                        }
                    },
                ),
                onReact = { reaction, on ->
                    held = null
                    act { merge(listOf(controller.call { it.react(room.id, post.id, reaction, on) }), emptyList()) }
                },
                onDismiss = { held = null },
            ) {
                MessageBubble(controller, post, mine, last = true, quote = null, verdict = verdictOf(post), open = open)
            }
        }
    } }

    if (sendingExtensions) SendExtensionsDialog(controller, room.title, onDismiss = { sendingExtensions = false }) { sendingExtensions = false; sendCard(it) }
    if (sendingTitle) SendTitleDialog(onDismiss = { sendingTitle = false }) { sendingTitle = false; sendCard(it) }
    if (startingShare) StartShareSheet(friend?.handle ?: room.title, onDismiss = { startingShare = false }) { choice ->
        startingShare = false
        controller.screenShare?.start(room.id, friend?.handle ?: room.title, choice) { controller.pickShow?.invoke() }
    }
    if (watching) ChatPartySheet(
        controller, room.id, others.map { PublicProfile(it.id, it.handle, it.avatar) }, group = !dm,
        open = { watching = false; open(it) }, onSent = { watching = false; scope.launch { loadNewest() } }, onDismiss = { watching = false },
    )

    reporting?.let { target ->
        if (conversation != null) {
            if (!selecting) {
                EvidenceReportDialog(
                    controller, config.reportCategories, room.id, target, posts, selected.toList(),
                    onPickMore = { selecting = true },
                    onDismiss = { reporting = null; selected.clear() },
                    onSent = { message -> error = message; reporting = null; selected.clear() },
                )
            }
        } else {
            ReportDialog(config.reportCategories, onDismiss = { reporting = null }) { category, note ->
                scope.launch {
                    try {
                        controller.call { it.report(ReportRequest(category = category, roomId = room.id, postId = target.id, note = note)) }
                        error = "Thanks. A moderator will review it."
                    } catch (e: CommunityException) {
                        error = e.message
                    }
                    reporting = null
                }
            }
        }
    }
    if (pinsOpen && conversation != null) PinsDialog(controller, room.id, conversation.pins, progress) { pinsOpen = false }
    if (pickingProgress && mediaKey != null) {
        ProgressPicker(room.mediaType, controller.localProgress(mediaKey), onDismiss = { pickingProgress = false }) { picked ->
            controller.setLocalProgress(mediaKey, picked)
            scope.launch { progress = controller.progressFor(mediaKey) }
            pickingProgress = false
        }
    }
}

private fun progressLabel(p: ConfirmedProgress): String = when {
    p.finished -> "the end"
    p.episode != null -> "S${p.season ?: 1} E${p.episode}"
    p.chapter != null -> "Ch. ${if (p.chapter % 1.0 == 0.0) p.chapter.toLong() else p.chapter}"
    else -> "where you are"
}


private fun isReading(mediaType: String?) = mediaType in setOf("manga", "manhwa", "manhua", "webtoon", "light_novel", "web_novel", "novel", "comic")

/** Where does this post's spoiler stop? Required in story rooms. */
@Composable
internal fun SpoilerScopePicker(mediaType: String?, onDismiss: () -> Unit, onPick: (SpoilerScope) -> Unit) {
    var kind by remember { mutableStateOf("none") }
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val reading = isReading(mediaType)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CommunityGlass.Background,
        title = { Text("Spoilers in this message", color = CommunityGlass.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val options = listOf(
                    "none" to "No spoilers",
                    "point" to if (reading) "Up to a chapter" else "Up to an episode",
                    "whole" to "The ending",
                    "unknown" to "Not sure (stays hidden for everyone)",
                )
                options.forEach { (key, label) ->
                    Row(Modifier.fillMaxWidth().clickable { kind = key }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = kind == key, onClick = { kind = key }, colors = RadioButtonDefaults.colors(selectedColor = CommunityGlass.IceBlue))
                        Text(label, color = CommunityGlass.Text)
                    }
                }
                if (kind == "point") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (reading) {
                            NumberField("Chapter", a, 5, Modifier.weight(1f)) { a = it }
                        } else {
                            NumberField("Season", a, 3, Modifier.weight(1f)) { a = it }
                            NumberField("Episode", b, 4, Modifier.weight(1f)) { b = it }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val scope: SpoilerScope? = when (kind) {
                "none" -> SpoilerScope.None
                "whole" -> SpoilerScope.whole()
                "unknown" -> SpoilerScope.Unknown
                else -> if (reading) a.toIntOrNull()?.let { SpoilerScope.chapter(it.toDouble()) }
                else a.toIntOrNull()?.let { s -> b.toIntOrNull()?.let { e -> SpoilerScope.episode(s, e) } }
            }
            TextButton(enabled = scope != null, onClick = { scope?.let(onPick) }) { Text("Done", color = CommunityGlass.IceBlue) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = CommunityGlass.TextMuted) } },
    )
}

/** The reader's own progress for this title. Kept on this phone only. */
@Composable
private fun ProgressPicker(mediaType: String?, current: ConfirmedProgress?, onDismiss: () -> Unit, onSave: (ConfirmedProgress?) -> Unit) {
    val reading = isReading(mediaType)
    var a by remember { mutableStateOf(((if (reading) current?.chapter?.toInt() else current?.season) ?: "").toString()) }
    var b by remember { mutableStateOf((current?.episode ?: "").toString()) }
    var finished by remember { mutableStateOf(current?.finished == true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CommunityGlass.Background,
        title = { Text("How far are you?", color = CommunityGlass.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Used only on this phone to decide which spoilers to show. It's never sent anywhere.", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (reading) {
                        NumberField("Chapter", a, 5, Modifier.weight(1f)) { a = it }
                    } else {
                        NumberField("Season", a, 3, Modifier.weight(1f)) { a = it }
                        NumberField("Episode", b, 4, Modifier.weight(1f)) { b = it }
                    }
                }
                Row(Modifier.clickable { finished = !finished }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = finished, onClick = { finished = !finished }, colors = RadioButtonDefaults.colors(selectedColor = CommunityGlass.IceBlue))
                    Text("I've finished it", color = CommunityGlass.Text)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    when {
                        finished -> ConfirmedProgress(finished = true)
                        reading -> a.toIntOrNull()?.let { ConfirmedProgress(chapter = it.toDouble()) }
                        else -> a.toIntOrNull()?.let { s -> b.toIntOrNull()?.let { e -> ConfirmedProgress(season = s, episode = e) } }
                    },
                )
            }) { Text("Save", color = CommunityGlass.IceBlue) }
        },
        dismissButton = {
            TextButton(onClick = { onSave(null) }) { Text("Clear", color = CommunityGlass.TextMuted) }
        },
    )
}

internal val CATEGORY_LABELS = mapOf(
    "spam" to "Spam", "harassment" to "Harassment or bullying", "hate" to "Hate speech & discrimination", "spoiler_untagged" to "Untagged spoiler",
    "spoiler_mislabeled" to "Wrongly marked spoiler", "sexual_content" to "Sexual content", "violence_gore" to "Graphic violence",
    "self_harm" to "Self-harm", "links_or_sources" to "Links or sources", "personal_info" to "Personal information",
    "impersonation" to "Impersonation", "underage" to "Member may be under 18", "exploitation" to "Child exploitation",
    "grooming" to "Grooming", "threat" to "Threat of violence", "doxxing" to "Sharing someone's private details", "other" to "Something else",
)

@Composable
private fun ReportDialog(categories: List<String>, onDismiss: () -> Unit, onSend: (String, String?) -> Unit) {
    var category by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CommunityGlass.Background,
        title = { Text("Report this message", color = CommunityGlass.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                categories.forEach { key ->
                    Row(Modifier.fillMaxWidth().clickable { category = key }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = category == key, onClick = { category = key }, colors = RadioButtonDefaults.colors(selectedColor = CommunityGlass.IceBlue))
                        Text(CATEGORY_LABELS[key] ?: key, color = CommunityGlass.Text)
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(500) },
                    label = { Text("Anything else? (optional)") },
                    colors = glassFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("If someone is in immediate danger, contact local emergency services.", color = CommunityGlass.TextMuted, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(enabled = category != null, onClick = { category?.let { onSend(it, note.ifBlank { null }) } }) { Text("Send report", color = CommunityGlass.IceBlue) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = CommunityGlass.TextMuted) } },
    )
}

/** Reading goal, ready check and next-part coordination. Everyone reads at their own pace in their own app. */
@Composable
private fun ReadingBar(controller: CommunityController, c: ConversationInfo, me: Me, onChanged: (ConversationInfo) -> Unit, onError: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    fun act(block: suspend () -> ConversationInfo) {
        scope.launch {
            try {
                onChanged(block())
            } catch (e: CommunityException) {
                onError(e.message)
            }
        }
    }
    val goal = c.goal
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().smokedGlass(RoundedCornerShape(14.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(goal?.let { "Goal: up to ${it.unit} ${it.target}" } ?: "No reading goal yet", color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
        val shared = c.members.mapNotNull { m -> m.progress?.let { "${m.handle}: $it" } }
        if (shared.isNotEmpty()) Text(shared.joinToString(" · "), color = CommunityGlass.TextMuted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (c.readyCheck) {
            val ready = c.members.count { it.ready == true }
            Text("Ready check: $ready of ${c.members.size} ready", color = CommunityGlass.IceBlue, fontSize = 13.sp)
            val mine = c.members.firstOrNull { it.id == me.id }?.ready == true
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlassPill("I'm ready", mine) { act { controller.call { it.setReading(c.id, kotlinx.serialization.json.buildJsonObject { put("ready", true) }) } } }
                GlassPill("Not yet", !mine) { act { controller.call { it.setReading(c.id, kotlinx.serialization.json.buildJsonObject { put("ready", false) }) } } }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            c.story?.let { s -> GlassPill("Read in my app", false) { controller.readTogether(s) } }
            if (c.isAdmin) {
                if (!c.readyCheck) GlassPill("Ready check", false) { act { controller.call { it.readingControl(c.id, "ready_check") } } }
                if (goal != null) GlassPill("Next ${goal.unit}", false) { act { controller.call { it.readingControl(c.id, "next") } } }
            }
        }
    }
}

@Composable
private fun PinsDialog(controller: CommunityController, roomId: String, pins: List<String>, progress: ConfirmedProgress?, onDismiss: () -> Unit) {
    var posts by remember { mutableStateOf<List<Post>?>(null) }
    LaunchedEffect(pins) { posts = runCatching { controller.call { it.postsById(roomId, pins) }.posts }.getOrDefault(emptyList()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CommunityGlass.Background,
        title = { Text("Pinned", color = CommunityGlass.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Previews go through Spoiler Shield like everywhere else.
                posts?.forEach { p -> Text(SpoilerShield.safePreview(p, progress, 160), color = CommunityGlass.Text, modifier = Modifier.smokedGlass(RoundedCornerShape(12.dp)).padding(10.dp)) }
                if (posts?.isEmpty() == true) Text("Nothing pinned.", color = CommunityGlass.TextMuted)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = CommunityGlass.IceBlue) } },
    )
}

/**
 * Reporting in a private chat: the reported message only (default), plus messages the reporter
 * picks, or (only if they explicitly agree) the messages between two points. They see exactly
 * what will be sent before sending. Moderators get nothing else from the chat, now or later.
 */
@Composable
private fun EvidenceReportDialog(
    controller: CommunityController,
    categories: List<String>,
    roomId: String,
    target: Post,
    loaded: List<Post>,
    extra: List<String>,
    onPickMore: () -> Unit,
    onDismiss: () -> Unit,
    onSent: (String) -> Unit,
) {
    var category by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    var range by remember { mutableStateOf(0) }
    var authorized by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<List<EvidenceItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // "Messages before it": the reporter chooses how many (up to 30), counted in the loaded feed.
    val chronological = loaded.sortedBy { it.seq }
    val index = chronological.indexOfFirst { it.id == target.id }
    val from = if (range > 0 && index >= 0) chronological[(index - range).coerceAtLeast(0)].id else null
    fun request(cat: String) = ReportRequest(
        category = cat, roomId = roomId, postId = target.id, note = note.ifBlank { null }, extra = extra,
        snapshot = if (from != null && authorized) ReportSnapshot(from = from, to = target.id, authorized = true) else null,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CommunityGlass.Background,
        title = { Text(if (preview == null) "Report this message" else "This is what will be sent", color = CommunityGlass.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val p = preview
                if (p == null) {
                    categories.forEach { key ->
                        Row(Modifier.fillMaxWidth().clickable { category = key }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = category == key, onClick = { category = key }, colors = RadioButtonDefaults.colors(selectedColor = CommunityGlass.IceBlue))
                            Text(CATEGORY_LABELS[key] ?: key, color = CommunityGlass.Text)
                        }
                    }
                    OutlinedTextField(note, { note = it.take(500) }, label = { Text("Anything else? (optional)") }, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                    Text("What to include", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                    Text("Only this message is sent, unless you add more.", color = CommunityGlass.Text, fontSize = 13.sp)
                    TextButton(onClick = onPickMore) { Text(if (extra.isEmpty()) "Pick other messages to include" else "${extra.size} other messages picked · change", color = CommunityGlass.IceBlue) }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0, 5, 10, 30).forEach { n -> GlassPill(if (n == 0) "No earlier messages" else "$n before it", range == n) { range = n } }
                    }
                    if (range > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(authorized, { authorized = it }, colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = CommunityGlass.IceBlue))
                            Text("I agree to send these messages from this chat to the moderators.", color = CommunityGlass.Text, fontSize = 13.sp)
                        }
                    }
                    Text("Moderators see only what you send, never the rest of the chat. If someone is in immediate danger, contact local emergency services.", color = CommunityGlass.TextMuted, fontSize = 12.sp)
                } else {
                    p.forEach { item ->
                        Text(
                            (if (item.reported) "Reported: " else "") + (item.text ?: item.removed?.let { "Message removed" } ?: item.sticker?.let { "Sticker" } ?: "Shared title"),
                            color = CommunityGlass.Text,
                            modifier = Modifier.fillMaxWidth().smokedGlass(RoundedCornerShape(12.dp)).padding(10.dp),
                        )
                    }
                }
                error?.let { Text(it, color = CommunityGlass.Warning) }
            }
        },
        confirmButton = {
            val cat = category
            if (preview == null) {
                TextButton(enabled = cat != null && (range == 0 || authorized), onClick = {
                    scope.launch {
                        try {
                            preview = controller.call { it.reportPreview(request(cat!!)) }.evidence
                        } catch (e: CommunityException) {
                            error = e.message
                        }
                    }
                }) { Text("Preview", color = CommunityGlass.IceBlue) }
            } else {
                TextButton(onClick = {
                    scope.launch {
                        try {
                            controller.call { it.report(request(cat!!)) }
                            onSent("Thanks. A moderator will review it.")
                        } catch (e: CommunityException) {
                            error = e.message
                        }
                    }
                }) { Text("Send report", color = CommunityGlass.IceBlue) }
            }
        },
        dismissButton = { TextButton(onClick = { if (preview != null) preview = null else onDismiss() }) { Text(if (preview != null) "Back" else "Cancel", color = CommunityGlass.TextMuted) } },
    )
}
