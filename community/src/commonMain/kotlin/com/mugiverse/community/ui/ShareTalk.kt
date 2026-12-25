package com.mugiverse.community.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.model.PublicProfile
import com.mugiverse.community.party.OnBack
import com.mugiverse.community.party.PartyTyping
import com.mugiverse.community.party.WatchPartySession
import com.mugiverse.community.share.ShareReaction
import com.mugiverse.community.state.CommunityController
import com.mugiverse.community.state.CommunityState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Everyone in this chat, by id. */
@Composable
internal fun roomPeople(controller: CommunityController, roomId: String): Map<String, PublicProfile> {
    fun known() = controller.chats.chat(roomId)?.info?.members.orEmpty().associate { it.id to PublicProfile(it.id, it.handle, it.avatar) }
    var people by remember(roomId) { mutableStateOf(known()) }
    LaunchedEffect(roomId) {
        while (people.isEmpty()) {
            try {
                val c = controller.call { it.conversation(roomId) }
                controller.chats.update(roomId) { it.copy(info = c) }
                people = known()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                delay(5_000)
            }
        }
    }
    return people
}

/**
 * Talking over a shared show, on both sides (owner-approved mockup, Dec 25): the same chat as in a Watch Party, but in the
 * chat you share in. [rail]: this side's own buttons under React and Chat. [onTalk] says how much room chatting needs.
 */
@Composable
internal fun BoxScope.ShareTalk(
    controller: CommunityController, roomId: String, shareId: String, buttons: Boolean, lowTop: Boolean, reactions: List<ShareReaction>, onReact: (String) -> Unit,
    onTalk: (PartyTalkRoom, Float) -> Unit, onReacting: (Boolean) -> Unit = {}, canReact: Boolean = true, head: (@Composable ColumnScope.() -> Unit)? = null, rail: @Composable ColumnScope.() -> Unit,
) {
    val people = roomPeople(controller, roomId)
    val me = (controller.state.collectAsState().value as? CommunityState.Ready)?.me?.id
    val talk = remember(shareId) { controller.shareTalk(roomId, shareId) }
    val react by rememberUpdatedState(onReact)
    val link = remember(shareId) { object : TalkLink { override fun react(emoji: String) = react(emoji) } }
    var mode by remember(shareId) { mutableStateOf(TalkMode.Off) }
    var look by remember { mutableStateOf(controller.chatLook()) }
    var reacting by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    var listening by remember { mutableStateOf(false) }
    var wide by remember { mutableStateOf(800f) }
    var high by remember { mutableStateOf(360f) }
    val density = LocalDensity.current
    val upright = !PartyTyping.beside(wide, high)
    val room = when {
        listening -> PartyTalkRoom.Listening
        mode == TalkMode.Off -> PartyTalkRoom.None
        mode == TalkMode.Thumbs -> if (upright) PartyTalkRoom.ChatBelow else PartyTalkRoom.Keys
        mode == TalkMode.Keyboard -> PartyTalkRoom.Keyboard
        mode == TalkMode.Chat -> if (upright) PartyTalkRoom.ChatBelow else PartyTalkRoom.ChatBeside
        else -> PartyTalkRoom.Side
    }
    val size = when (room) {
        PartyTalkRoom.ChatBeside -> (wide * 0.4f).coerceIn(270f, 400f)
        PartyTalkRoom.ChatBelow -> PartyTyping.below(wide, high, WindowInsets.safeDrawing.getTop(density) / density.density)
        else -> 0f
    }
    val tell by rememberUpdatedState(onTalk)
    LaunchedEffect(room, size) { tell(room, size) }
    DisposableEffect(shareId) { onDispose { tell(PartyTalkRoom.None, 0f) } }
    val tellReacting by rememberUpdatedState(onReacting)
    LaunchedEffect(reacting, mode) { tellReacting(reacting || mode != TalkMode.Off) }
    // these messages show here: no notification for them on top
    DisposableEffect(roomId) {
        val before = controller.openChat
        controller.openChat = roomId
        onDispose { if (controller.openChat == roomId) controller.openChat = before.takeIf { it != roomId } }
    }
    LaunchedEffect(talk, me) { if (me != null) controller.roomUpdates(roomId).collect { talk.refresh(me) } }
    LaunchedEffect(said) {
        if (said == null) return@LaunchedEffect
        delay(3_000)
        said = null
    }
    LaunchedEffect(mode == TalkMode.Chat, talk.history.size) { if (mode == TalkMode.Chat) runCatching { controller.call { it.markRead(roomId) } } }

    if (mode != TalkMode.Off) OnBack { mode = TalkMode.Off }
    Box(Modifier.matchParentSize().onSizeChanged { wide = it.width / density.density; high = it.height / density.density })
    if (mode == TalkMode.Chat) PartyChat(
        link, talk, people, emptyList(), look, onLook = { look = it; controller.saveChatLook(it) }, onClose = { mode = TalkMode.Off }, onCopy = { controller.copyText(it); said = "Copied" },
        heightDp = if (room == PartyTalkRoom.ChatBelow) size else high, empty = "Say hi. It goes to your chat.",
        modifier = if (room == PartyTalkRoom.ChatBelow) Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(size.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
        else Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(size.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)),
    )
    Box(Modifier.matchParentSize().padding(end = if (room == PartyTalkRoom.ChatBeside) size.dp else 0.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))) {
        val busy = mode != TalkMode.Off
        val show = (buttons || reacting) && !busy
        LaunchedEffect(look.over) { talk.quiet = !look.over }
        if (mode != TalkMode.Chat) PartyMessages(
            talk, people, look, emptyList(), hold = busy, right = look.right && !busy && !show,
            top = if (lowTop && !busy) 108 else if (mode == TalkMode.Thumbs) (if (upright) (wide * 9f / 16f + 8f).toInt() else 70) else 16,
        ) { mode = TalkMode.Answers }
        PartyTalk(link, talk, mode, onMode = { mode = it }, canControl = false, playing = false, onNote = { said = it }, onListening = { listening = it }, widthDp = wide, upright = upright, keysDark = look.keys)
        said?.let { Box(Modifier.align(Alignment.TopCenter).padding(top = 14.dp)) { TopNote(null, it) } }
        AnimatedVisibility(show, Modifier.align(Alignment.CenterEnd).padding(end = 18.dp), enter = fadeIn(), exit = fadeOut()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (reacting) androidx.compose.foundation.layout.FlowRow(Modifier.clip(RoundedCornerShape(30.dp)).background(BarGlass).border(1.dp, BarRim, RoundedCornerShape(30.dp)).padding(6.dp), maxItemsInEachRow = 4) {
                    WatchPartySession.REACTIONS.forEach { r ->
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { react(r); reacting = false }.semantics { contentDescription = "React $r" },
                            contentAlignment = Alignment.Center,
                        ) { Text(PARTY_EMOJI[r] ?: r, fontSize = 25.sp) }
                    }
                }
                val shape = RoundedCornerShape(30.dp)
                Column(Modifier.clip(shape).background(BarGlass).border(1.dp, BarRim, shape).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (head != null) {
                        head()
                        Box(Modifier.width(26.dp).height(1.dp).background(Color(0x29FFFFFF)))
                    }
                    if (canReact) RailButton(Icons.Rounded.SentimentSatisfied, "React", on = reacting) { reacting = !reacting }
                    Box {
                        RailButton(Icons.Rounded.ChatBubbleOutline, if (talk.missed > 0) "Chat, ${talk.missed} new" else "Chat") { reacting = false; mode = TalkMode.Answers }
                        if (talk.missed > 0) Box(
                            Modifier.align(Alignment.TopEnd).heightIn(min = 20.dp).widthIn(min = 20.dp).clip(CommunityGlass.Pill).background(FriendsLook.Accent).padding(horizontal = 5.dp), contentAlignment = Alignment.Center,
                        ) { Text(if (talk.missed > 9) "9+" else "${talk.missed}", color = FriendsLook.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }
                    rail()
                }
            }
        }
        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = if (show) 96.dp else 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!reacting && (mode == TalkMode.Off || mode == TalkMode.Chat)) reactions.takeLast(3).forEach { r ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(PARTY_EMOJI[r.emoji] ?: "", fontSize = 34.sp)
                    Text(if (r.from == null) "You" else people[r.from]?.handle ?: "Your friend", color = CommunityGlass.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, style = NameOverVideo)
                }
            }
        }
    }
}

@Composable
internal fun RedRound(label: String, onClick: () -> Unit) {
    Box(Modifier.size(46.dp).clip(CircleShape).background(Live).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Close, contentDescription = label, tint = OnLive, modifier = Modifier.size(24.dp))
    }
}

/** Over your own player while you share: who watches, reactions, the chat, and Stop. Only you see it. */
@Composable
fun BoxScope.ShareHostOverlay(controller: CommunityController, controlsVisible: Boolean, onTalk: (PartyTalkRoom, Float) -> Unit) {
    val device = controller.screenShare ?: return
    val share = device.mine.collectAsState().value ?: return
    val people = roomPeople(controller, share.roomId)
    ShareTalk(
        controller, share.roomId, share.shareId, buttons = controlsVisible, lowTop = controlsVisible, reactions = share.reactions, onReact = device::react, onTalk = onTalk,
        head = {
            Box(Modifier.width(46.dp).padding(vertical = 5.dp).semantics { contentDescription = watchingText(share.watching.map { people[it]?.handle ?: "Your friend" }) }, contentAlignment = Alignment.Center) {
                val faces = share.watching.take(3)
                if (faces.isEmpty()) Text("0", color = CommunityGlass.Warning, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                else Column(verticalArrangement = Arrangement.spacedBy((-9).dp)) { faces.forEach { PresetAvatar(people[it]?.avatar ?: "avatar_01", 32.dp) } }
                Box(Modifier.align(Alignment.BottomEnd).size(13.dp).clip(CircleShape).background(Color(0xFF0A1830)).padding(2.5.dp).clip(CircleShape).background(if (faces.isEmpty()) CommunityGlass.Warning else FriendsLook.Online))
            }
        },
    ) {
        Box(Modifier.width(26.dp).height(1.dp).background(Color(0x29FFFFFF)))
        RedRound("Stop sharing") { device.stop() }
    }
    if (share.watching.isEmpty()) ShortNote("Waiting for ${share.with} to tap Watch", share.shareId)
}

/** Shows for a few seconds. */
@Composable
private fun BoxScope.ShortNote(text: String, key: String) {
    var on by remember(key) { mutableStateOf(true) }
    LaunchedEffect(key) { delay(6_000); on = false }
    if (on) Box(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 14.dp)) { TopNote(null, text) }
}

enum class WatchState { Connecting, Live, Away, Waiting, CantConnect, Full, OtherPhone, Ended }

/** Over a friend's show: their name, the chat, reactions, sound and Leave. Tap the picture to hide the buttons. */
@Composable
fun BoxScope.ShareWatchOverlay(
    controller: CommunityController,
    roomId: String,
    shareId: String,
    name: String,
    state: WatchState,
    /** The show's own subtitles. */
    words: String,
    hasSound: Boolean,
    soundOn: Boolean,
    reactions: List<ShareReaction>,
    /** Test version only: how late the picture is, and why. */
    numbers: String?,
    onReact: (String) -> Unit,
    onTalk: (PartyTalkRoom, Float) -> Unit,
    onSound: () -> Unit,
    onRetry: () -> Unit,
    onLeave: () -> Unit,
) {
    var shown by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var beside by remember { mutableStateOf(0f) }
    var below by remember { mutableStateOf(0f) }
    LaunchedEffect(shown, busy, state) {
        if (shown && !busy && state == WatchState.Live) {
            delay(4_000)
            shown = false
        }
    }
    val visible = shown || state != WatchState.Live
    val people = roomPeople(controller, roomId)
    Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Show or hide the buttons") { shown = !shown })
    Box(Modifier.matchParentSize().padding(end = beside.dp, bottom = below.dp)) {
        if (state != WatchState.Live) Column(
            Modifier.matchParentSize().background(Brush.linearGradient(listOf(Color(0xFF103A55), Color(0xFF0D1530), Color(0xFF2A2360)))).padding(horizontal = 90.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            if (state == WatchState.Connecting || state == WatchState.Waiting) CircularProgressIndicator(color = FriendsLook.Accent, modifier = Modifier.size(34.dp))
            else PresetAvatar(people.values.firstOrNull { it.handle == name }?.avatar ?: "avatar_01", 72.dp)
            val (title, text) = when (state) {
                WatchState.Connecting -> "Connecting…" to null
                WatchState.Waiting -> "Waiting for $name" to "Their phone lost its connection for a moment"
                WatchState.Away -> "$name is picking something" to "The show comes back when they play it"
                WatchState.CantConnect -> "Couldn't connect directly" to "Some networks block it. Try again with both phones on Wi-Fi. It doesn’t have to be the same Wi-Fi."
                WatchState.Full -> "This share is full" to "Up to 3 people can watch at once"
                WatchState.OtherPhone -> "You're watching on another phone" to null
                else -> "$name stopped sharing" to "Taking you back to the chat"
            }
            Text(title, color = CommunityGlass.Text, fontSize = 23.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (text != null) Text(text, color = ShareSoft, fontSize = 16.sp, lineHeight = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 380.dp))
            when (state) {
                WatchState.CantConnect, WatchState.Full -> MainButton("Try again") { onRetry() }
                WatchState.Ended, WatchState.OtherPhone -> MainButton("Back to the chat") { onLeave() }
                else -> {}
            }
        } else if (words.isNotBlank()) Text(
            words, color = Color.White, fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            style = TextStyle(shadow = Shadow(Color.Black, blurRadius = 9f)), modifier = Modifier.align(Alignment.BottomCenter).padding(start = 80.dp, end = 80.dp, bottom = 26.dp),
        )
        if (numbers != null) Text(
            numbers, color = Color.White, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 18.dp, bottom = 14.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xB0000000)).padding(horizontal = 11.dp, vertical = 7.dp),
        )
    }
    ShareTalk(
        controller, roomId, shareId, buttons = visible, lowTop = visible, reactions = reactions, onReact = onReact, canReact = state == WatchState.Live, onReacting = { busy = it },
        onTalk = { room, size ->
            beside = if (room == PartyTalkRoom.ChatBeside) size else 0f
            below = if (room == PartyTalkRoom.ChatBelow) size else 0f
            onTalk(room, size)
        },
    ) {
        if (hasSound) RailButton(if (soundOn) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff, if (soundOn) "Turn sound off" else "Turn sound on", onClick = onSound)
        Box(Modifier.width(26.dp).height(1.dp).background(Color(0x29FFFFFF)))
        RedRound("Leave", onLeave)
    }
    AnimatedVisibility(visible && !busy, Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 24.dp, top = 16.dp), enter = fadeIn(), exit = fadeOut()) {
        Row(
            Modifier.height(46.dp).clip(CommunityGlass.Pill).background(BarGlass).border(1.dp, BarRim, CommunityGlass.Pill).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("$name’s screen", color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 240.dp))
            if (state == WatchState.Live) Box(Modifier.size(9.dp).clip(CircleShape).background(Live))
        }
    }
}
