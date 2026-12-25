package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.Tune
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
import com.mugiverse.community.party.PartyTyping
import com.mugiverse.community.party.WatchPartySession

private val PanelFill = Brush.linearGradient(listOf(Color(0xFF103A55), Color(0xFF17224A), Color(0xFF2A2360)))

/** The chat beside the show (below it on a phone held upright): read back, answer, react (owner-approved mockup, Dec 25). */
@Composable
internal fun PartyChat(
    session: WatchPartySession, talk: PartyTalkState, people: Map<String, PublicProfile>, typing: List<String>,
    look: ChatLook, onLook: (ChatLook) -> Unit, onClose: () -> Unit, onCopy: (String) -> Unit, modifier: Modifier,
) {
    // where you left off: the messages after this one are new
    val newFrom = remember(talk) { talk.history.getOrNull(talk.history.size - talk.missed)?.key?.takeIf { talk.missed > 0 } }
    var looks by remember { mutableStateOf(false) }
    var emoji by remember { mutableStateOf(false) }
    DisposableEffect(talk) {
        talk.chatOpen = true
        talk.missed = 0
        talk.shown.clear()
        onDispose { talk.chatOpen = false }
    }
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.padding(8.dp).clip(shape).background(PanelFill).border(1.dp, BarRim, shape).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
        if (talk.history.isEmpty()) Text("Say hi. Only people in this party see it.", color = FriendsLook.Muted, fontSize = 15.sp)
        typingLine(typing.map { people[it]?.handle ?: "Your friend" })?.let { Text(it, color = FriendsLook.AccentSoft, fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp)) }
        if (emoji) FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = 4, horizontalArrangement = Arrangement.SpaceBetween) {
            WatchPartySession.REACTIONS.forEach { r ->
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { session.react(r); emoji = false }.semantics { contentDescription = "React $r" },
                    contentAlignment = Alignment.Center,
                ) { Text(PARTY_EMOJI[r] ?: r, fontSize = 26.sp) }
            }
        }
        val send = { if (talk.draft.isNotBlank()) { talk.send(talk.draft); talk.draft = "" } }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicTextField(
                value = talk.draft, onValueChange = { talk.draft = it.take(PartyTyping.MAX_LINE); if (it.isNotEmpty()) session.typing() }, maxLines = 3,
                textStyle = TextStyle(color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold), cursorBrush = SolidColor(FriendsLook.Accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
                modifier = Modifier.weight(1f).semantics { contentDescription = "Message" },
                decorationBox = { field ->
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CommunityGlass.Pill).background(Color(0x66000000)).border(1.dp, BarRim, CommunityGlass.Pill).padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                        if (talk.draft.isEmpty()) Text("Message", color = FriendsLook.Muted, fontSize = 16.sp)
                        field()
                    }
                },
            )
            if (talk.draft.isBlank()) RoundKey(Icons.Rounded.SentimentSatisfied, "React", 48) { emoji = !emoji } else RoundKey(Icons.AutoMirrored.Rounded.Send, "Send", 48) { send() }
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
