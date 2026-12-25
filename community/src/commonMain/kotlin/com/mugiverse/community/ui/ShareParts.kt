package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.Friend
import com.mugiverse.community.model.NewConversation
import com.mugiverse.community.share.ShareShow
import com.mugiverse.community.state.CommunityState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

internal val Live = Color(0xFFFF5D73)
internal val OnLive = Color(0xFF2A0309)
internal val ShareSoft = Color(0xFFA9BBD2)

/** What screen sharing cards in a chat need: the share that's on ("" = none, null = not known yet). */
internal class ShareCards(val roomId: String, val live: String?, val nameOf: (String) -> String)

internal val LocalShareCards = staticCompositionLocalOf { ShareCards("", null) { "A friend" } }

/** "Share your screen" from a chat (owner-approved mockup, Dec 25): one button, straight to Watch. */
@Composable
internal fun StartShareSheet(to: String, onDismiss: () -> Unit, onStart: (ShareChoice) -> Unit) {
    var sound by remember { mutableStateOf(true) }
    ShareSheet("Share your screen", "$to sees only the show you play.", onDismiss) {
        SoundRow(sound) { sound = it }
        MainButton("Pick a show", Modifier.fillMaxWidth()) { onStart(ShareChoice(sound = sound)) }
    }
}

@Composable
private fun ShareSheet(title: String, text: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0C1D3A), contentColor = CommunityGlass.Text,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, color = CommunityGlass.Text, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(text, color = ShareSoft, fontSize = 16.sp, lineHeight = 22.sp)
            }
            content()
        }
    }
}

@Composable
private fun SoundRow(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Switch) { onChange(!on) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Share sound", color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("What the show plays, not your voice", color = ShareSoft, fontSize = 15.sp)
        }
        Switch(
            checked = on, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF5CC4F5), checkedThumbColor = Color.White, uncheckedTrackColor = Color(0x24FFFFFF), uncheckedBorderColor = Color.Transparent, uncheckedThumbColor = Color.White),
        )
    }
}

/** "Share screen" on a movie or show (owner-approved mockup, Dec 25): tap your friend, then Play and share. */
@Composable
fun ShareShowSheet(controller: CommunityController, show: ShareShow, onDismiss: () -> Unit, onStarted: () -> Unit) {
    var friends by remember { mutableStateOf<List<Friend>?>(null) }
    var chosen by remember { mutableStateOf<Friend?>(null) }
    var sound by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        try {
            val all = controller.call { it.friends() }.friends
            friends = all
            if (all.size == 1) chosen = all[0]
        } catch (e: CommunityException) {
            error = e.message
        }
    }
    val place = if (show.season != null && show.episode != null) "Season ${show.season}, episode ${show.episode}. " else ""
    ShareSheet("Share ${show.title}", "${place}They only see the show.", onDismiss) {
        val list = friends
        when {
            list == null && error == null -> Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), color = FriendsLook.Accent) }
            list != null && list.isEmpty() -> Text("No friends yet. Add them in Friends, under People.", color = CommunityGlass.Text, fontSize = 16.sp)
            list != null -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                list.forEach { f ->
                    val on = f.id == chosen?.id
                    Column(
                        Modifier.width(92.dp).clip(RoundedCornerShape(16.dp)).clickable(enabled = !busy, role = Role.RadioButton) { chosen = f }.semantics { selected = on; contentDescription = "Share with ${f.handle}" }.padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(66.dp).border(3.dp, if (on) FriendsLook.Accent else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) { PresetAvatar(f.avatar, 54.dp) }
                        Text(f.handle, color = CommunityGlass.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        SoundRow(sound) { sound = it }
        error?.let { Text(it, color = CommunityGlass.Danger, fontSize = 15.sp) }
        MainButton(if (busy) "Starting…" else "Play and share", Modifier.fillMaxWidth(), enabled = !busy && chosen != null) {
            val friend = chosen ?: return@MainButton
            busy = true
            error = null
            scope.launch {
                try {
                    val chat = controller.call { it.createConversation(NewConversation(kind = "dm", with = friend.id)) }
                    controller.chats.update(chat.id) { it.copy(info = chat) }
                    controller.screenShare?.start(chat.id, friend.handle, ShareChoice(sound = sound), show, onStarted)
                    onDismiss()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: CommunityException) {
                    error = e.message
                } finally {
                    busy = false
                }
            }
        }
    }
}

/** At the top of Watch while you share and nothing plays (owner-approved mockup, Dec 25). */
@Composable
fun ShareHomeBar(controller: CommunityController, modifier: Modifier = Modifier) {
    val share = controller.screenShare?.mine?.collectAsState()?.value ?: return
    val people = roomPeople(controller, share.roomId)
    val me = (controller.state.collectAsState().value as? CommunityState.Ready)?.me?.id
    val face = people.values.firstOrNull { it.id in share.watching } ?: people.values.firstOrNull { it.id != me }
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(Color(0xFF0C1D3A)).border(2.dp, FriendsLook.Accent, shape).padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        PresetAvatar(face?.avatar ?: "avatar_01", 46.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Sharing with ${share.with}", color = CommunityGlass.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (share.watching.isEmpty()) "Play something to start" else "They're waiting. Play something", color = ShareSoft, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        StopButton { controller.screenShare?.stop() }
    }
}

@Composable
private fun StopButton(onStop: () -> Unit) {
    Box(
        Modifier.height(46.dp).clip(CommunityGlass.Pill).background(Live).clickable(role = Role.Button, onClick = onStop).padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) { Text("Stop", color = OnLive, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
}

/** At the top of the chat while you share. */
@Composable
internal fun ShareBanner(share: MyShare, nameOf: (String) -> String, onPick: () -> Unit, onStop: () -> Unit) {
    var now by remember { mutableLongStateOf(nowMs()) }
    LaunchedEffect(share.shareId) { while (true) { now = nowMs(); delay(1_000) } }
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(shape).background(FriendsLook.HeroFill).border(1.dp, Color(0x59A6EBFF), shape).clickable(enabled = !share.showing, role = Role.Button, onClickLabel = "Pick a show", onClick = onPick)
            .padding(start = 16.dp, end = 11.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(Color(0x33FF5D73)).padding(5.dp).clip(CircleShape).background(Live))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("You're sharing", color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val r = share.reactions.lastOrNull { it.from != null }
            Text(
                when {
                    r != null -> "${nameOf(r.from ?: "")} reacted ${PARTY_EMOJI[r.emoji] ?: ""}"
                    !share.showing -> "Tap to pick a show"
                    else -> "${watchingText(share.watching.map(nameOf))} · ${clockTime((now - share.startedAtMs).coerceAtLeast(0))}"
                },
                color = ShareSoft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        StopButton(onStop)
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

/** A shared show in the chat: Watch while it's on, how long it ran afterwards. */
@Composable
internal fun ScreenCardView(controller: CommunityController, card: TitleCard, author: String, mine: Boolean) {
    val cards = LocalShareCards.current
    val id = card.shareId ?: return
    val live = card.minutes == null && cards.live == id
    val over = card.minutes != null || (cards.live != null && cards.live != id)
    val name = cards.nameOf(author)
    val show = card.titles.firstOrNull()
    val how = card.minutes?.let { shareLength(it) } ?: if (over) "Ended" else if (live) (if (card.sound) "With sound" else "No sound") else "Checking…"
    Column(Modifier.width(258.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (show != null) Poster(controller, show.title, show.mediaKey, 258.dp, 145.dp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (show == null) IconTile(Icons.Rounded.ScreenShare, size = 42.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    show?.title ?: when {
                        over -> if (mine) "You shared a show" else "$name shared a show"
                        mine -> "You're sharing"
                        else -> "$name is sharing a show"
                    },
                    color = CommunityGlass.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val place = if (card.season != null && card.episode != null) "Season ${card.season}, episode ${card.episode}" else null
                Text(if (show != null && !over && place != null) place else how, color = Color(0xFF9DB2CC), fontSize = 14.sp)
            }
            if (live) Text("LIVE", color = OnLive, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Live).padding(horizontal = 10.dp, vertical = 5.dp))
        }
        if (live && !mine) MainButton("Watch", Modifier.fillMaxWidth()) { controller.screenShare?.watch(cards.roomId, id, name) }
    }
}
