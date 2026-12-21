@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.CommunityConfig
import com.mugiverse.community.model.ConversationInfo
import com.mugiverse.community.model.PartyInfo
import com.mugiverse.community.model.Post
import com.mugiverse.community.model.PublicProfile
import com.mugiverse.community.model.RoomInfo
import com.mugiverse.community.model.SpoilerScope
import com.mugiverse.community.model.StoryIdentity
import com.mugiverse.community.model.TitleCard
import com.mugiverse.community.spoiler.SpoilerShield
import com.mugiverse.community.state.CommunityController
import com.mugiverse.community.state.MessagePlace
import kotlinx.coroutines.launch

// The chat screen's pieces (owner-approved mockup, Dec 21: "Inside a chat" and "Press and hold a message").

private val ThemBubble = Color(0xFF10213C)
private val ThemRim = Color(0x24A6EBFF)
private val MineFill = Brush.verticalGradient(listOf(Color(0xFF8FE2FF), Color(0xFF5CC4F5)))
private val BarFill = Color(0xF0071226)
private val BarLine = Color(0x247FDBFF)

// ------------------------------------------------------------------ top bar

@Composable
internal fun ChatHeader(
    title: String,
    subtitle: String,
    active: Boolean,
    avatar: String?,
    story: Boolean,
    back: () -> Unit,
    onDetails: (() -> Unit)?,
    onRefresh: () -> Unit,
    onWatch: (() -> Unit)?,
    trailing: @Composable () -> Unit = {},
) {
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(BarFill).windowInsetsPadding(WindowInsets.statusBars)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 6.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                    .then(if (onDetails != null) Modifier.clickable(role = Role.Button, onClickLabel = "Chat details", onClick = onDetails) else Modifier),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                if (avatar != null) FriendAvatar(avatar, active = active, size = 44.dp, dimmed = false)
                else IconTile(if (story) Icons.Rounded.AutoStories else Icons.Rounded.Groups, size = 44.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(title, color = CommunityGlass.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitle, color = if (active) FriendsLook.OnlineText else FriendsLook.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (onWatch != null) {
                Spacer(Modifier.width(6.dp))
                HeaderIcon(Icons.Rounded.OndemandVideo, "Watch together", onWatch)
            }
            trailing()
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More", tint = CommunityGlass.Text) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (onDetails != null) DropdownMenuItem(text = { Text("Chat details") }, onClick = { menu = false; onDetails() })
                    DropdownMenuItem(text = { Text("Refresh") }, onClick = { menu = false; onRefresh() })
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(BarLine))
    }
}

@Composable
internal fun DayPill(text: String) {
    Box(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
        Text(
            text, color = Color(0xFFA9BBD2), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(CommunityGlass.Pill).background(Color(0x0FFFFFFF)).padding(horizontal = 13.dp, vertical = 5.dp),
        )
    }
}

// ------------------------------------------------------------------ a message

/** What a reply answers: who, and a preview that already went through Spoiler Shield. */
internal data class Quote(val name: String, val text: String)

private fun bubbleShape(mine: Boolean, last: Boolean) = when {
    !last -> RoundedCornerShape(20.dp)
    mine -> RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)
    else -> RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
}

/** The bubble itself (also shown again above the menu while a message is held). */
@Composable
internal fun MessageBubble(
    controller: CommunityController,
    post: Post,
    mine: Boolean,
    last: Boolean,
    quote: Quote?,
    verdict: SpoilerShield.Verdict,
    open: (Screen) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hidden = verdict is SpoilerShield.Verdict.Hide
    val card = post.card.takeIf { post.removed == null && !hidden }
    // cards keep the dark glass on both sides: their text is light
    val bright = mine && card == null && !hidden && post.removed == null
    val ink = if (bright) FriendsLook.Ink else CommunityGlass.Text
    val soft = if (bright) FriendsLook.Ink else FriendsLook.Muted
    val shape = bubbleShape(mine, last)
    Column(
        Modifier.widthIn(max = 290.dp).clip(shape)
            .then(if (bright) Modifier.background(MineFill) else Modifier.background(ThemBubble).border(1.dp, ThemRim, shape))
            .then(modifier)
            .padding(horizontal = if (card != null) 12.dp else 15.dp, vertical = if (card != null) 12.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        if (quote != null && post.removed == null) {
            Column(
                Modifier.clip(RoundedCornerShape(12.dp)).background(if (bright) Color(0x2103203A) else Color(0x177FDBFF)).padding(horizontal = 11.dp, vertical = 7.dp),
            ) {
                Text(quote.name, color = if (bright) FriendsLook.Ink else FriendsLook.Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(quote.text, color = ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        when {
            post.removed != null -> Text("Message removed", color = FriendsLook.Muted, fontSize = 15.sp)
            // The hidden text is not composed at all (no blur), so it can't leak to screen readers.
            verdict is SpoilerShield.Verdict.Hide -> Column(
                Modifier.semantics(mergeDescendants = true) { contentDescription = "${SpoilerShield.PLACEHOLDER}. ${verdict.reason}. Double tap to reveal." },
            ) {
                Text("🔒 ${SpoilerShield.PLACEHOLDER}", color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
                Text("${verdict.reason} · Tap to reveal", color = FriendsLook.Muted, fontSize = 13.sp)
            }
            else -> {
                if (!post.body.isNullOrEmpty()) Text(post.body, color = ink, fontSize = 16.sp, lineHeight = 22.sp)
                if (card != null) {
                    if (card.kind == "extensions") ExtensionsBubble(controller, card.pack, mine) else TitleCardView(controller, card, post.id, mine, open)
                }
                if (post.spoiler.kind != "none") Text(SpoilerShield.label(post.spoiler), color = soft, fontSize = 12.sp)
            }
        }
    }
}

/** A friend's extension list as a message. The app shows what's in it and asks before adding anything. */
@Composable
private fun ExtensionsBubble(controller: CommunityController, pack: String?, mine: Boolean) {
    val summary = remember(pack) { pack?.let { controller.describeExtensions(it) } }
    Column(Modifier.width(250.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            IconTile(Icons.Rounded.Download, size = 40.dp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (mine) "Your extensions" else "Extensions", color = CommunityGlass.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(summary ?: "This list can't be read by this version of MugiVerse.", color = Color(0xFF9DB2CC), fontSize = 13.sp)
            }
        }
        if (!mine && pack != null && summary != null) {
            MainButton("Add all", Modifier.fillMaxWidth(), compact = true) { controller.importExtensions(pack, "a friend") }
        }
    }
}

/** One message in the list: avatar at the end of a group, the bubble, reactions on its edge, and the time after a pause. */
@Composable
internal fun MessageRow(
    controller: CommunityController,
    post: Post,
    place: MessagePlace,
    author: PublicProfile?,
    mine: Boolean,
    showName: Boolean,
    quote: Quote?,
    verdict: SpoilerShield.Verdict,
    pinned: Boolean,
    selectable: Boolean,
    selected: Boolean,
    open: (Screen) -> Unit,
    onSelect: () -> Unit,
    onReveal: () -> Unit,
    onReact: (String, Boolean) -> Unit,
    onHold: (LayoutCoordinates?) -> Unit,
) {
    val where = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = if (place.first) 12.dp else 3.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        if (!mine) {
            if (place.last) PresetAvatar(author?.avatar ?: "avatar_01", 32.dp) else Spacer(Modifier.width(32.dp))
            Spacer(Modifier.width(8.dp))
        }
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            if (showName && !mine && place.first) {
                Text(author?.handle ?: "member", color = FriendsLook.AccentSoft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
            }
            val hidden = verdict is SpoilerShield.Verdict.Hide && post.removed == null
            MessageBubble(
                controller, post, mine, place.last, quote, verdict, open,
                Modifier.onGloballyPositioned { where[0] = it }
                    .then(
                        if (post.removed != null) Modifier else Modifier.combinedClickable(
                            interactionSource = remember { MutableInteractionSource() }, indication = null,
                            onClickLabel = if (hidden) "Reveal" else null,
                            onLongClickLabel = "React, reply and more",
                            onLongClick = { onHold(where[0]) },
                            onClick = { if (hidden) onReveal() },
                        ),
                    ),
            )
            if (post.removed == null && post.reactions.isNotEmpty()) {
                Row(
                    Modifier.offset(y = (-9).dp).padding(horizontal = 10.dp).widthIn(max = 270.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    post.reactions.forEach { (reaction, count) ->
                        val on = reaction in post.mine
                        Text(
                            "${REACTION_EMOJI[reaction] ?: reaction} $count",
                            color = CommunityGlass.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(CommunityGlass.Pill).background(FriendsLook.Page).padding(2.dp).clip(CommunityGlass.Pill)
                                .background(if (on) Color(0xFF1D4A78) else Color(0xFF12294A))
                                .clickable(role = Role.Button, onClickLabel = if (on) "Remove your reaction" else "React too") { onReact(reaction, !on) }
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            if (pinned) Small("📌 Pinned", FriendsLook.Accent)
            if (post.tags.isNotEmpty()) Small(post.tags.joinToString("  ") { "#$it" }, FriendsLook.Accent)
            if (post.pendingReview) Small("Waiting for moderator review", CommunityGlass.Warning)
            if (selectable) GlassPill(if (selected) "Included in report" else "Include in report", selected, Modifier.padding(top = 4.dp), onClick = onSelect)
            if (place.showTime) Small(clockLabel(post.createdAt), FriendsLook.Muted)
        }
    }
}

@Composable
private fun Small(text: String, color: Color) = Text(text, color = color, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp))

// ------------------------------------------------------------------ press and hold

internal data class HoldAction(val label: String, val icon: ImageVector, val danger: Boolean = false, val run: () -> Unit)

internal fun holdActions(
    mine: Boolean, name: String, pinned: Boolean, canPin: Boolean,
    onReply: () -> Unit, onPin: () -> Unit, onMute: () -> Unit, onReport: () -> Unit, onBlock: () -> Unit, onDelete: () -> Unit,
): List<HoldAction> = buildList {
    add(HoldAction("Reply", Icons.AutoMirrored.Rounded.Reply, run = onReply))
    if (canPin) add(HoldAction(if (pinned) "Unpin" else "Pin", Icons.Rounded.PushPin, run = onPin))
    if (mine) {
        add(HoldAction("Delete", Icons.Rounded.Delete, danger = true, run = onDelete))
    } else {
        add(HoldAction("Mute $name", Icons.AutoMirrored.Rounded.VolumeOff, run = onMute))
        add(HoldAction("Report", Icons.Rounded.Flag, danger = true, run = onReport))
        add(HoldAction("Block", Icons.Rounded.Block, danger = true, run = onBlock))
    }
}

/** Dims the chat and shows reactions above the held message and its actions below, where the message already is. */
@Composable
internal fun HoldMenu(
    anchorY: Float,
    mine: Boolean,
    reactions: List<String>,
    yours: List<String>,
    actions: List<HoldAction>,
    onReact: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
    message: @Composable () -> Unit,
) {
    val phoneBack = LocalPhoneBack.current
    phoneBack(true, onDismiss)
    val bars = WindowInsets.systemBars
    Layout(
        modifier = Modifier.fillMaxSize().background(Color(0xBD02060E))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close", onClick = onDismiss),
        content = {
            Row(
                Modifier.clip(CommunityGlass.Pill).background(Color(0xFF12294A)).border(1.dp, Color(0x47A6EBFF), CommunityGlass.Pill)
                    .horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                reactions.forEach { reaction ->
                    val on = reaction in yours
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(if (on) Color(0x3D7FDBFF) else Color.Transparent)
                            .clickable(role = Role.Button) { onReact(reaction, !on) }
                            .semantics { contentDescription = if (on) "Remove $reaction" else "React $reaction" },
                        contentAlignment = Alignment.Center,
                    ) { Text(REACTION_EMOJI[reaction] ?: reaction, fontSize = 23.sp) }
                }
            }
            // a picture of the message: its own buttons don't work here
            Box {
                message()
                Box(Modifier.matchParentSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss))
            }
            val shape = RoundedCornerShape(22.dp)
            Column(
                Modifier.width(250.dp).clip(shape).background(FriendsLook.HeroFill).border(1.dp, Color(0x47A6EBFF), shape).verticalScroll(rememberScrollState()),
            ) {
                actions.forEachIndexed { i, a ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(FriendsLook.Divider))
                    val c = if (a.danger) Color(0xFFFF9DAC) else CommunityGlass.Text
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable(role = Role.Button, onClick = a.run).padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(a.icon, contentDescription = null, tint = c, modifier = Modifier.size(20.dp))
                        Text(a.label, color = c, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
    ) { parts, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val side = 12.dp.roundToPx()
        val gap = 10.dp.roundToPx()
        val indent = 52.dp.roundToPx()
        val top = bars.getTop(this) + gap
        val room = (h - top - bars.getBottom(this) - gap).coerceAtLeast(0)
        val wide = (w - side * 2).coerceAtLeast(0)
        val strip = parts[0].measure(Constraints(maxWidth = wide, maxHeight = room))
        val body = parts[1].measure(Constraints(maxWidth = (w - indent - side).coerceAtLeast(0), maxHeight = room / 3))
        val menu = parts[2].measure(Constraints(maxWidth = wide, maxHeight = (room - strip.height - body.height - gap * 2).coerceAtLeast(0)))
        val total = strip.height + body.height + menu.height + gap * 2
        layout(w, h) {
            val y = (anchorY.toInt() - strip.height - gap).coerceIn(top, maxOf(top, top + room - total))
            fun x(width: Int, start: Int) = if (mine) w - side - width else start
            strip.place(x(strip.width, side), y)
            body.place(x(body.width, indent), y + strip.height + gap)
            menu.place(x(menu.width, indent), y + strip.height + body.height + gap * 2)
        }
    }
}

// ------------------------------------------------------------------ typing box

@Composable
internal fun ChatComposer(
    room: RoomInfo,
    config: CommunityConfig,
    replyTo: Quote?,
    onCancelReply: () -> Unit,
    /** "+": null hides it (public rooms). */
    onSendExtensions: (() -> Unit)?,
    onSendTitle: (() -> Unit)?,
    onSend: (String, List<String>, SpoilerScope?, (Boolean) -> Unit) -> Unit,
) {
    var text by rememberSaveable(room.id) { mutableStateOf("") }
    var tags by remember(room.id) { mutableStateOf(setOf<String>()) }
    var spoiler by remember(room.id) { mutableStateOf<SpoilerScope?>(null) }
    var picking by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val story = room.kind == "story"
    val roomTags = config.tags[room.kind].orEmpty()
    Column(Modifier.fillMaxWidth().background(BarFill)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(BarLine))
        Column(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (replyTo != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = null, tint = FriendsLook.Accent, modifier = Modifier.padding(start = 8.dp).size(19.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Replying to ${replyTo.name}", color = FriendsLook.Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(replyTo.text, color = Color(0xFFC7D6E8), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onCancelReply, modifier = Modifier.size(40.dp)) { Icon(Icons.Rounded.Close, contentDescription = "Cancel reply", tint = FriendsLook.Muted) }
                }
            }
            if (roomTags.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    roomTags.forEach { tag ->
                        GlassPill("#$tag", tag in tags) { tags = if (tag in tags) tags - tag else if (tags.size < 3) tags + tag else tags }
                    }
                }
            }
            if (story) GlassPill(spoiler?.let { SpoilerShield.label(it) } ?: "Mark spoilers (required)", spoiler != null) { picking = true }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                if (onSendExtensions != null || onSendTitle != null) Box {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(Color(0x1F7FDBFF)).border(1.dp, Color(0x4D7FDBFF), CircleShape)
                            .clickable(role = Role.Button) { adding = true },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Add, contentDescription = "Send extensions or a title", tint = FriendsLook.AccentSoft, modifier = Modifier.size(24.dp)) }
                    DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
                        if (onSendTitle != null) DropdownMenuItem(text = { Text("Share a title") }, onClick = { adding = false; onSendTitle() })
                        if (onSendExtensions != null) DropdownMenuItem(text = { Text("Send my extensions") }, onClick = { adding = false; onSendExtensions() })
                    }
                }
                val shape = RoundedCornerShape(24.dp)
                BasicTextField(
                    value = text,
                    onValueChange = { text = it.take(config.limits.postChars) },
                    textStyle = TextStyle(color = CommunityGlass.Text, fontSize = 16.sp, lineHeight = 21.sp),
                    cursorBrush = SolidColor(FriendsLook.Accent),
                    maxLines = 5,
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Message ${room.title}" },
                    decorationBox = { field ->
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).background(Color(0x52000000)).border(1.dp, Color(0x3DA6EBFF), shape)
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (text.isEmpty()) Text("Message ${room.title}", color = FriendsLook.Muted, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            field()
                        }
                    },
                )
                val canSend = text.isNotBlank() && !sending && (!story || spoiler != null)
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(if (canSend) FriendsLook.MainButton else SolidColor(Color(0x337DD3FC)))
                        .clickable(enabled = canSend, role = Role.Button) {
                            sending = true
                            onSend(text.trim(), tags.toList(), if (story) spoiler else null) { ok ->
                                sending = false
                                if (ok) {
                                    text = ""
                                    tags = emptySet()
                                    spoiler = null
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Send", tint = if (canSend) FriendsLook.Ink else FriendsLook.Muted, modifier = Modifier.size(24.dp)) }
            }
        }
    }
    if (picking) {
        SpoilerScopePicker(room.mediaType, onDismiss = { picking = false }) { scope ->
            spoiler = scope
            picking = false
        }
    }
}

// ------------------------------------------------------------------ "+" and watch together

/** Shows what's in your extension list, then sends it to this chat only. */
@Composable
internal fun SendExtensionsDialog(controller: CommunityController, title: String, onDismiss: () -> Unit, onSend: (TitleCard) -> Unit) {
    var pack by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { pack = runCatching { controller.extensionsPack() }.getOrNull(); loaded = true }
    val p = pack
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CommunityGlass.Background,
        title = { Text("Send my extensions", color = CommunityGlass.Text) },
        text = {
            val summary = remember(p) { p?.let { controller.describeExtensions(it) } }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(summary ?: if (loaded) "You haven't added any extension repositories yet." else "Gathering your extensions…", color = CommunityGlass.Text)
                if (p != null) Text("Goes to $title only. Repository addresses and extension names, never accounts, logins or Debrid. Stremio add-ons aren't included.", color = FriendsLook.Muted, fontSize = 13.sp)
            }
        },
        confirmButton = { TextButton(enabled = p != null, onClick = { p?.let { onSend(TitleCard("extensions", emptyList(), it)) } }) { Text("Send", color = if (p != null) CommunityGlass.IceBlue else FriendsLook.Muted) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = CommunityGlass.TextMuted) } },
    )
}

@Composable
internal fun SendTitleDialog(onDismiss: () -> Unit, onSend: (TitleCard) -> Unit) {
    var title by remember { mutableStateOf("") }
    var format by remember { mutableStateOf("anime") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CommunityGlass.Background,
        title = { Text("Share a title", color = CommunityGlass.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(title, { title = it.take(120) }, label = { Text("Title") }, singleLine = true, colors = glassFieldColors(), modifier = Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    STORY_FORMATS.forEach { (id, label) -> GlassPill(label, format == id) { format = id } }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = { onSend(TitleCard("share", listOf(StoryIdentity(format = format, title = title.trim())))) }) {
                Text("Send", color = if (title.isNotBlank()) CommunityGlass.IceBlue else FriendsLook.Muted)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = CommunityGlass.TextMuted) } },
    )
}

/** Invites this friend to a Watch Party you host, or says how to start one. */
@Composable
internal fun WatchTogetherDialog(controller: CommunityController, friend: PublicProfile, open: (Screen) -> Unit, onDismiss: () -> Unit) {
    var parties by remember { mutableStateOf<List<PartyInfo>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        try {
            parties = controller.call { it.myParties() }.filter { it.youAreHost }
        } catch (e: CommunityException) {
            error = e.message
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CommunityGlass.Background,
        title = { Text("Watch together", color = CommunityGlass.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val list = parties
                when {
                    list == null -> if (error == null) Text("Looking for your parties…", color = FriendsLook.Muted)
                    list.isEmpty() -> Text("Open any title and choose Watch together to start a party, then invite ${friend.handle}.", color = CommunityGlass.Text)
                    else -> list.forEach { p ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(p.title, color = CommunityGlass.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            MainButton("Invite", compact = true, enabled = !busy) {
                                busy = true
                                scope.launch {
                                    try {
                                        controller.call { it.inviteToParty(p.id, listOf(friend.id)) }
                                        onDismiss()
                                        open(Screen.Party(p.id))
                                    } catch (e: CommunityException) {
                                        error = e.message
                                    }
                                    busy = false
                                }
                            }
                        }
                    }
                }
                error?.let { Text(it, color = CommunityGlass.Warning, fontSize = 13.sp) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = CommunityGlass.IceBlue) } },
    )
}

/** Before the first message. */
@Composable
internal fun EmptyChat(title: String, avatar: String?, loading: Boolean, modifier: Modifier) {
    Column(modifier.padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (loading) {
            androidx.compose.material3.CircularProgressIndicator(color = FriendsLook.Accent, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
        } else {
            if (avatar != null) FriendAvatar(avatar, active = false, size = 72.dp, dimmed = false)
            Text("No messages yet", color = CommunityGlass.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
            Text(if (avatar != null) "Say hello to $title" else "Be the first to say hello", color = FriendsLook.Muted, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
