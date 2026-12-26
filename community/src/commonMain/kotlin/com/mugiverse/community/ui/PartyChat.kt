@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.model.PublicProfile
import com.mugiverse.community.party.ChatLook
import com.mugiverse.community.party.KeyTouch
import com.mugiverse.community.party.PartyTyping
import com.mugiverse.community.party.WatchPartySession
import com.mugiverse.community.party.rememberSpellings

private val PanelFill = Brush.linearGradient(listOf(Color(0xFF103A55), Color(0xFF17224A), Color(0xFF2A2360)))

/** The chat beside the show (below it on a phone held upright): read back, answer, react (owner-approved mockup, Dec 25). */
@Composable
internal fun PartyChat(
    link: TalkLink, talk: PartyTalkState, people: Map<String, PublicProfile>, typing: List<String>,
    look: ChatLook, onLook: (ChatLook) -> Unit, onClose: () -> Unit, onCopy: (String) -> Unit, heightDp: Float, modifier: Modifier,
    empty: String = "Say hi. Only people in this party see it.",
) {
    // where you left off: the messages after this one are new
    val newFrom = remember(talk) { talk.history.getOrNull(talk.history.size - talk.missed)?.key?.takeIf { talk.missed > 0 } }
    var looks by remember { mutableStateOf(false) }
    var emoji by remember { mutableStateOf(false) }
    /** Our small keys are open; [own] = use those, not the phone's keyboard. */
    var keys by remember { mutableStateOf(false) }
    var own by remember { mutableStateOf(true) }
    DisposableEffect(talk) {
        talk.chatOpen = true
        talk.missed = 0
        talk.shown.clear()
        onDispose { talk.chatOpen = false }
    }
    // a phone on its side is low: while the keys are open the title makes room for the messages
    val low = heightDp < 440f
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.padding(8.dp).clip(shape).background(PanelFill).border(1.dp, BarRim, shape).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!(low && keys && own) || looks) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (looks) "How messages look" else "Chat", Modifier.weight(1f).padding(start = 6.dp), color = CommunityGlass.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!looks) RoundKey(Icons.Rounded.Tune, "How messages look", 40) { looks = true }
            RoundKey(Icons.Rounded.Close, if (looks) "Back to the chat" else "Close the chat", 40) { if (looks) looks = false else onClose() }
        }
        if (looks) {
            ChatLooks(look, onLook, Modifier.weight(1f))
            return@Column
        }
        val list = rememberLazyListState()
        var first by remember { mutableStateOf(true) }
        // follows new messages, but not while you read back
        LaunchedEffect(talk.history.size) {
            val last = talk.history.lastIndex
            if (last < 0) return@LaunchedEffect
            if (first) {
                first = false
                val at = talk.history.indexOfFirst { it.key == newFrom }
                list.scrollToItem(if (at >= 0) at else last)
                return@LaunchedEffect
            }
            val seenTo = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: last
            if (seenTo >= last - 2 || talk.history[last].from == null) list.scrollToItem(last)
        }
        // the keys take room from below: keep the newest message in sight
        LaunchedEffect(keys, own) { if (!first && talk.history.isNotEmpty()) list.scrollToItem(talk.history.lastIndex) }
        val several = remember(talk.history.size) { talk.history.mapNotNull { it.from }.distinct().size > 1 }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(talk.history, key = { it.key }) { m ->
                val mine = m.from == null
                if (m.key == newFrom) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f).height(1.dp).background(FriendsLook.Accent))
                    Text("New", color = FriendsLook.Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Box(Modifier.weight(1f).height(1.dp).background(FriendsLook.Accent))
                }
                Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                    if (several && !mine) Text(people[m.from]?.handle ?: "Friend", color = FriendsLook.Muted, fontSize = 13.sp, modifier = Modifier.padding(start = 10.dp))
                    Text(
                        m.text, color = if (mine) FriendsLook.Ink else CommunityGlass.Text, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp)).background(if (mine) Color(0xFF7FE3F2) else Color(0xCC0D1C3D))
                            .combinedClickable(onLongClickLabel = "Copy", onLongClick = { onCopy(m.text) }) { if (m.failed) talk.retry(m) }.padding(horizontal = 13.dp, vertical = 8.dp),
                    )
                    if (m.failed) Text(m.problem(), color = CommunityGlass.Warning, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (talk.history.isEmpty()) Text(empty, color = FriendsLook.Muted, fontSize = 15.sp)
        typingLine(typing.map { people[it]?.handle ?: "Your friend" })?.let { Text(it, color = FriendsLook.AccentSoft, fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp)) }
        if (emoji) FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = 4, horizontalArrangement = Arrangement.SpaceBetween) {
            WatchPartySession.REACTIONS.forEach { r ->
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { link.react(r); emoji = false }.semantics { contentDescription = "React $r" },
                    contentAlignment = Alignment.Center,
                ) { Text(PARTY_EMOJI[r] ?: r, fontSize = 26.sp) }
            }
        }
        val send = { if (talk.draft.isNotBlank()) { talk.send(talk.draft); talk.draft = "" } }
        if (keys) Spellings(rememberSpellings(PartyTyping.wordAtEnd(talk.draft))) { talk.draft = PartyTyping.swapWord(talk.draft, it) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val box = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CommunityGlass.Pill).background(Color(0x66000000)).border(1.dp, BarRim, CommunityGlass.Pill)
            if (own) Row(
                Modifier.weight(1f).then(box).clickable(role = Role.Button, onClickLabel = "Write a message") { keys = true; emoji = false }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(talk.draft.ifEmpty { "Message" }, Modifier.weight(1f, fill = false), color = if (talk.draft.isEmpty()) FriendsLook.Muted else CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.StartEllipsis)
                if (keys && talk.draft.isNotEmpty()) Box(Modifier.padding(start = 2.dp).size(2.dp, 20.dp).background(FriendsLook.Accent))
            } else {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                BasicTextField(
                    value = talk.draft, onValueChange = { talk.draft = it.take(PartyTyping.MAX_LINE); if (it.isNotEmpty()) link.typing() }, maxLines = 3,
                    textStyle = TextStyle(color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold), cursorBrush = SolidColor(FriendsLook.Accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Message" },
                    decorationBox = { field ->
                        Box(box.padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                            if (talk.draft.isEmpty()) Text("Message", color = FriendsLook.Muted, fontSize = 16.sp)
                            field()
                        }
                    },
                )
            }
            if (low && keys && own) RoundKey(Icons.Rounded.Close, "Close the keys", 48) { keys = false }
            if (keys || !own) RoundKey(Icons.Rounded.Keyboard, if (own) "Your own keyboard" else "Small keys", 48) { own = !own; keys = own }
            if (own && !keys || !own) {
                if (talk.draft.isBlank()) RoundKey(Icons.Rounded.SentimentSatisfied, "React", 48) { emoji = !emoji } else RoundKey(Icons.AutoMirrored.Rounded.Send, "Send", 48) { send() }
            }
        }
        // our own small keys: your big keyboard would take half the screen and shrink the show
        if (own && keys) BoxWithConstraints(Modifier.fillMaxWidth()) {
            var signs by remember { mutableStateOf(false) }
            val l = if (signs) PartyTyping.SIGNS_LEFT else PartyTyping.LETTERS_LEFT
            val r = if (signs) PartyTyping.SIGNS_RIGHT else PartyTyping.LETTERS_RIGHT
            KeyPad(
                listOf(KeyTouch.row(l[0] + r[0]), KeyTouch.row(l[1] + r[1]), KeyTouch.row(l[2] + r[2]) + (PartyTyping.ERASE to 1f), listOf((if (signs) KeyTouch.LETTERS else KeyTouch.SIGNS) to 1.6f, KeyTouch.SPACE to 4f, KeyTouch.SEND to 1.8f)),
                maxWidth.value, if (low) 36f else 42f, { talk.draft.lastOrNull() },
                onKey = { k ->
                    when (k) {
                        KeyTouch.SIGNS -> signs = true
                        KeyTouch.LETTERS -> signs = false
                        KeyTouch.SEND -> send()
                        PartyTyping.ERASE -> talk.draft = PartyTyping.erase(talk.draft)
                        else -> { talk.draft = PartyTyping.type(talk.draft, if (k == KeyTouch.SPACE) " " else k); link.typing() }
                    }
                },
            )
        }
    }
}

@Composable
private fun ChatLooks(look: ChatLook, onLook: (ChatLook) -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Switch) { onLook(look.copy(over = !look.over)) }.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Messages over the show", Modifier.weight(1f), color = CommunityGlass.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Switch(checked = look.over, onCheckedChange = { onLook(look.copy(over = it)) })
        }
        if (look.over) {
            Choice("Behind the words", ChatLook.Back.entries.map { it.name }, look.back.ordinal) { onLook(look.copy(back = ChatLook.Back.entries[it])) }
            Choice("Side", listOf("Left", "Right"), if (look.right) 1 else 0) { onLook(look.copy(right = it == 1)) }
            Choice("Size", ChatLook.Size.entries.map { it.name }, look.size.ordinal) { onLook(look.copy(size = ChatLook.Size.entries[it])) }
        } else Text("You still see a number on the chat button.", color = FriendsLook.Muted, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 6.dp))
        KeysLook(look.keys) { onLook(look.copy(keys = it)) }
    }
}

/** A piece of the keys over a dark and a bright scene, so you see what you pick. */
@Composable
private fun KeysLook(dark: Int, onDark: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("See-through keys", color = CommunityGlass.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))) {
            listOf("qwe" to Color(0xFF3A2F6B), "iop" to Color(0xFFBFE6FF)).forEach { (keys, scene) ->
                BoxWithConstraints(Modifier.weight(1f).background(scene).padding(8.dp)) { KeyPad(listOf(KeyTouch.row(keys)), maxWidth.value, 42f, { null }, onKey = {}, glass = dark / 100f) }
            }
        }
        // left = darker, right = clearer
        Slider(
            value = (ChatLook.DARKEST - dark).toFloat(), onValueChange = { onDark(ChatLook.DARKEST - it.toInt()) }, valueRange = 0f..ChatLook.DARKEST.toFloat(),
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = FriendsLook.Accent, inactiveTrackColor = Color(0x33FFFFFF)),
            modifier = Modifier.padding(horizontal = 6.dp).semantics { contentDescription = "See-through keys" },
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Darker", color = FriendsLook.Muted, fontSize = 14.sp)
            Text("Clearer", color = FriendsLook.Muted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun Choice(title: String, names: List<String>, on: Int, onPick: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = CommunityGlass.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp))
        Row(Modifier.fillMaxWidth().height(48.dp).clip(CommunityGlass.Pill).background(Color(0x1FFFFFFF)).padding(4.dp)) {
            names.forEachIndexed { i, n ->
                Box(
                    Modifier.weight(1f).height(40.dp).clip(CommunityGlass.Pill).background(if (i == on) FriendsLook.Accent else Color.Transparent).clickable(role = Role.RadioButton) { onPick(i) },
                    contentAlignment = Alignment.Center,
                ) { Text(n, color = if (i == on) FriendsLook.Ink else CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            }
        }
    }
}
