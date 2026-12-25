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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.model.TitleCard
import com.mugiverse.community.share.MyShare
import com.mugiverse.community.share.ShareChoice
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.delay

private val Live = Color(0xFFFF5D73)
private val OnLive = Color(0xFF2A0309)
private val Soft = Color(0xFFA9BBD2)

/** What screen sharing cards in a chat need: the share that's on ("" = none, null = not known yet). */
internal class ShareCards(val roomId: String, val live: String?, val nameOf: (String) -> String)

internal val LocalShareCards = staticCompositionLocalOf { ShareCards("", null) { "A friend" } }

/** "Share your screen" (owner-approved mockup, Dec 21). */
@Composable
internal fun StartShareSheet(to: String, canShareSound: Boolean, onDismiss: () -> Unit, onStart: (ShareChoice) -> Unit) {
    var smooth by remember { mutableStateOf(true) }
    var sound by remember { mutableStateOf(canShareSound) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0C1D3A), contentColor = CommunityGlass.Text,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Share your screen", color = CommunityGlass.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Live to $to, only while you share", color = Soft, fontSize = 14.sp)
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QualityOption("Smooth", "Best for video. About 2 GB an hour with one person watching", smooth, Modifier.weight(1f)) { smooth = true }
                QualityOption("Data saver", "Less sharp. About 400 MB an hour for each", !smooth, Modifier.weight(1f)) { smooth = false }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                IconTile(Icons.AutoMirrored.Rounded.VolumeUp, size = 42.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Share sound", color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (canShareSound) "What the phone plays, not your voice" else "Needs Android 10 or newer", color = Soft, fontSize = 13.sp)
                }
                Switch(
                    checked = sound, onCheckedChange = { sound = it }, enabled = canShareSound,
                    colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF5CC4F5), checkedThumbColor = Color.White, uncheckedTrackColor = Color(0x24FFFFFF), uncheckedBorderColor = Color.Transparent, uncheckedThumbColor = Color.White),
                )
            }
            val shape = RoundedCornerShape(18.dp)
            Text(
                "If you share the whole screen, they see your notifications too. Netflix and similar apps show up black." +
                    if (sound) " Android asks for the microphone so it can share sound. Your voice is never sent." else "",
                color = Color(0xFFFFE1B0), fontSize = 14.sp, lineHeight = 20.sp,
                modifier = Modifier.fillMaxWidth().clip(shape).background(Color(0x1AFFC46B)).border(1.dp, Color(0x4DFFC46B), shape).padding(horizontal = 15.dp, vertical = 13.dp),
            )
            MainButton("Start sharing", Modifier.fillMaxWidth()) { onStart(ShareChoice(smooth, sound)) }
        }
    }
}

@Composable
private fun QualityOption(title: String, text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.fillMaxHeight().clip(shape).background(if (on) Color(0x247FDBFF) else Color(0x0DFFFFFF)).border(if (on) 2.dp else 1.dp, if (on) FriendsLook.Accent else Color(0x1FFFFFFF), shape)
            .clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = on }.padding(horizontal = 15.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(title, color = CommunityGlass.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(text, color = Soft, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

/** At the top of the chat while you share. */
@Composable
internal fun ShareBanner(share: MyShare, nameOf: (String) -> String, onStop: () -> Unit) {
    var now by remember { mutableLongStateOf(nowMs()) }
    LaunchedEffect(share.shareId) { while (true) { now = nowMs(); delay(1_000) } }
    // a reaction shows for a few seconds
    var reaction by remember(share.shareId) { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(share.reaction) {
        reaction = share.reaction
        delay(4_000)
        reaction = null
    }
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(shape).background(FriendsLook.HeroFill).border(1.dp, Color(0x59A6EBFF), shape).padding(start = 16.dp, end = 11.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(Color(0x33FF5D73)).padding(5.dp).clip(CircleShape).background(Live))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("You're sharing your screen", color = CommunityGlass.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val r = reaction
            Text(
                if (r != null) "${nameOf(r.first)} reacted ${PARTY_EMOJI[r.second] ?: ""}" else "${watchingText(share.watching.map(nameOf))} · ${clockTime((now - share.startedAtMs).coerceAtLeast(0))}",
                color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier.height(44.dp).clip(CommunityGlass.Pill).background(Live).clickable(role = Role.Button, onClick = onStop).padding(horizontal = 19.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Stop", color = OnLive, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
    }
}

/** "testluffy is watching" (also used in the notification). */
fun watchingText(names: List<String>): String = when (names.size) {
    0 -> "Nobody is watching yet"
    1 -> "${names[0]} is watching"
    2 -> "${names[0]} and ${names[1]} are watching"
    else -> "${names.size} people are watching"
}

internal fun shareLength(minutes: Int): String = when {
    minutes < 1 -> "Less than a minute"
    minutes == 1 -> "1 minute"
    minutes < 60 -> "$minutes minutes"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

/** A screen share in the chat: Watch while it's on, how long it ran afterwards. */
@Composable
internal fun ScreenCardView(controller: CommunityController, card: TitleCard, author: String, mine: Boolean) {
    val cards = LocalShareCards.current
    val id = card.shareId ?: return
    val live = card.minutes == null && cards.live == id
    val over = card.minutes != null || (cards.live != null && cards.live != id)
    val name = cards.nameOf(author)
    Column(Modifier.width(250.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(Icons.Rounded.ScreenShare, size = 42.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    when {
                        over -> if (mine) "You shared your screen" else "$name shared their screen"
                        mine -> "You're sharing your screen"
                        else -> "$name is sharing their screen"
                    },
                    color = CommunityGlass.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 20.sp,
                )
                if (live) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("Live", color = OnLive, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CommunityGlass.Pill).background(Live).padding(horizontal = 9.dp, vertical = 2.dp))
                    Text(if (card.sound) "With sound" else "No sound", color = Color(0xFF9DB2CC), fontSize = 13.sp)
                } else Text(card.minutes?.let { shareLength(it) } ?: if (over) "Ended" else "Checking…", color = Color(0xFF9DB2CC), fontSize = 13.sp)
            }
        }
        if (live && !mine) MainButton("Watch", Modifier.fillMaxWidth()) {
            val device = controller.screenShare
            if (device != null) device.watch(cards.roomId, id, name)
        }
    }
}

// ------------------------------------------------------------------ watching

enum class WatchState { Connecting, Live, Away, Waiting, CantConnect, Full, OtherPhone, Ended }

/** Over a friend's screen (owner-approved mockup, Dec 21): their name, and one slim bar. Tap the picture to hide it. */
@Composable
fun BoxScope.ShareWatchOverlay(
    name: String,
    state: WatchState,
    hasSound: Boolean,
    soundOn: Boolean,
    /** Reactions from everyone, newest last (shown briefly). */
    reactions: List<Pair<Long, String>>,
    onReact: (String) -> Unit,
    onChat: () -> Unit,
    onSound: () -> Unit,
    onRetry: () -> Unit,
    onLeave: () -> Unit,
) {
    var shown by remember { mutableStateOf(true) }
    var reacting by remember { mutableStateOf(false) }
    LaunchedEffect(shown, reacting, state) {
        if (shown && !reacting && state == WatchState.Live) {
            delay(4_000)
            shown = false
        }
    }
    val visible = shown || state != WatchState.Live
    Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Show or hide the buttons") { shown = !shown; reacting = false })
    Box(Modifier.matchParentSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        AnimatedVisibility(visible, Modifier.align(Alignment.TopStart).padding(start = 24.dp, top = 16.dp), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier.height(44.dp).clip(CommunityGlass.Pill).background(BarGlass).border(1.dp, BarRim, CommunityGlass.Pill).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("$name’s screen", color = CommunityGlass.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
                if (state == WatchState.Live) Box(Modifier.size(8.dp).clip(CircleShape).background(Live))
            }
        }
        if (state != WatchState.Live) Column(
            Modifier.align(Alignment.Center).padding(horizontal = 90.dp).widthIn(max = 340.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state == WatchState.Connecting || state == WatchState.Waiting) CircularProgressIndicator(color = FriendsLook.Accent, modifier = Modifier.size(30.dp))
            val (title, text) = when (state) {
                WatchState.Connecting -> "Connecting…" to null
                WatchState.Waiting -> "Waiting for $name" to "Their phone lost its connection for a moment."
                WatchState.Away -> "$name left MugiVerse" to "The picture comes back when they do."
                WatchState.CantConnect -> "Couldn't connect directly" to "Some networks block it. Try again with both phones on Wi-Fi. It doesn’t have to be the same Wi-Fi."
                WatchState.Full -> "This share is full" to "Up to 3 people can watch at once."
                WatchState.OtherPhone -> "You're watching on another phone" to null
                else -> "$name stopped sharing" to "Taking you back to the chat."
            }
            Text(title, color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (text != null) Text(text, color = Soft, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
            when (state) {
                WatchState.CantConnect, WatchState.Full -> MainButton("Try again") { onRetry() }
                WatchState.Ended, WatchState.OtherPhone -> MainButton("Back to the chat") { onLeave() }
                else -> {}
            }
        }
        AnimatedVisibility(visible, Modifier.align(Alignment.CenterEnd).padding(end = 18.dp), enter = fadeIn(), exit = fadeOut()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (reacting) Row(Modifier.clip(CommunityGlass.Pill).background(BarGlass).border(1.dp, BarRim, CommunityGlass.Pill).padding(5.dp)) {
                    listOf("laugh", "love", "wow", "fire").forEach { r ->
                        Box(
                            Modifier.size(46.dp).clip(CircleShape).clickable(role = Role.Button) { onReact(r); reacting = false }.semantics { contentDescription = "React $r" },
                            contentAlignment = Alignment.Center,
                        ) { Text(PARTY_EMOJI[r] ?: r, fontSize = 25.sp) }
                    }
                }
                val shape = RoundedCornerShape(30.dp)
                Column(Modifier.clip(shape).background(BarGlass).border(1.dp, BarRim, shape).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (state == WatchState.Live) RailButton(Icons.Rounded.SentimentSatisfied, "React", on = reacting) { reacting = !reacting }
                    RailButton(Icons.Rounded.ChatBubbleOutline, "Chat, and keep watching in a small window", onClick = onChat)
                    if (hasSound) RailButton(if (soundOn) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff, if (soundOn) "Turn sound off" else "Turn sound on", onClick = onSound)
                    Box(Modifier.width(26.dp).height(1.dp).background(Color(0x29FFFFFF)))
                    Box(Modifier.size(46.dp).clip(CircleShape).background(Live).clickable(role = Role.Button, onClick = onLeave), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Close, contentDescription = "Leave", tint = OnLive, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = if (visible) 96.dp else 34.dp, bottom = 58.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            reactions.takeLast(4).forEachIndexed { i, r -> Text(PARTY_EMOJI[r.second] ?: "", fontSize = (24 + i * 3).sp, modifier = Modifier.offset(x = if (i % 2 == 0) (-8).dp else 8.dp)) }
        }
    }
}
