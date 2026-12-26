@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mugiverse.community.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.model.PublicProfile
import com.mugiverse.community.party.OnBack
import com.mugiverse.community.party.PartyTyping
import com.mugiverse.community.party.SyncStatus
import com.mugiverse.community.party.WatchPartySession
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.delay

internal val BarGlass = Color(0xD608142A)
internal val BarRim = Color(0x42A6EBFF)

fun clockTime(ms: Long): String {
    val s = ms / 1000
    val tail = "${(s / 60 % 60).toString().padStart(2, '0')}:${(s % 60).toString().padStart(2, '0')}"
    return if (s >= 3600) "${s / 3600}:$tail" else tail
}

/**
 * Watch Party over the video (owner-approved mockup, Dec 21): one slim bar at the right with the people and their sync
 * dot, reactions and chat. It comes and goes with the player's own controls; while you just watch there are only short
 * notes ("testluffy paused") and floating reactions. Tapping the people opens timing.
 *
 * The chat button opens the ready answers (PartyTalk.kt); [onTalk] tells the player how much room chatting needs.
 */
@Composable
fun BoxScope.WatchPartyOverlay(controller: CommunityController, session: WatchPartySession, controlsVisible: Boolean, picture: PartyPictureChoice? = null, onTalk: (PartyTalkRoom, Float) -> Unit, onLeave: () -> Unit = {}) {
    val view by session.view.collectAsState()
    var people by remember(session) { mutableStateOf<Map<String, PublicProfile>>(emptyMap()) }
    var panel by remember(session) { mutableStateOf(false) }
    var reacting by remember(session) { mutableStateOf(false) }
    var note by remember(session) { mutableStateOf<Pair<PublicProfile?, String>?>(null) }
    // with the party, not with this screen: what you send goes out even when you leave the player right after
    val talk = remember(session) { session.talk as? PartyTalkState ?: PartyTalkState(controller, "party:${session.partyId}", session.scope).also { session.talk = it } }
    val link = remember(session) { PartyLink(session) }
    var mode by remember(session) { mutableStateOf(TalkMode.Off) }
    var look by remember(session) { mutableStateOf(controller.chatLook()) }
    var wide by remember { mutableStateOf(800f) }
    var high by remember { mutableStateOf(360f) }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val upright = !PartyTyping.beside(wide, high)
    val camera = WindowInsets.safeDrawing.getTop(androidx.compose.ui.platform.LocalDensity.current) / density
    var listening by remember(session) { mutableStateOf(false) }
    val room = when {
        listening -> PartyTalkRoom.Listening
        mode == TalkMode.Off -> PartyTalkRoom.None
        mode == TalkMode.Thumbs -> if (upright) PartyTalkRoom.ChatBelow else PartyTalkRoom.Keys
        mode == TalkMode.Keyboard -> PartyTalkRoom.Keyboard
        mode == TalkMode.Chat -> if (upright) PartyTalkRoom.ChatBelow else PartyTalkRoom.ChatBeside
        else -> PartyTalkRoom.Side
    }
    // how much of the screen the chat takes; the show fits in the rest
    val chatSize = when (room) {
        PartyTalkRoom.ChatBeside -> (wide * 0.4f).coerceIn(270f, 400f)
        PartyTalkRoom.ChatBelow -> PartyTyping.below(wide, high, camera)
        else -> 0f
    }
    val tell by rememberUpdatedState(onTalk)
    LaunchedEffect(room, chatSize) { tell(room, chatSize) }
    DisposableEffect(session) { onDispose { tell(PartyTalkRoom.None, 0f) } }
    LaunchedEffect(session, view.chatVersion, view.connected, view.you) { if (view.connected && view.you != null) talk.refresh(view.you) }
    LaunchedEffect(view.ended) { if (view.ended) mode = TalkMode.Off }
    LaunchedEffect(view.hostLeft) { if (view.hostLeft) { mode = TalkMode.Off; panel = false; reacting = false } }
    // this device's own sound and screen delay stays the same: what you set by ear is kept for the next party
    LaunchedEffect(view.offsetMs) { controller.savePartyTiming(view.offsetMs) }
    val ids = view.presence.map { it.id }.toSet()
    LaunchedEffect(session, ids) {
        if (ids.any { it !in people }) runCatching { controller.call { it.party(session.partyId) } }.onSuccess { p -> people = p.profiles.associateBy { it.id } }
    }

    // What someone else just did, for three seconds
    val state = view.state
    var before by remember(session) { mutableStateOf<com.mugiverse.community.model.PartyState?>(null) }
    LaunchedEffect(session, state?.seq) {
        val now = state ?: return@LaunchedEffect
        val old = before
        before = now
        if (old == null || now.by == null || now.by == view.you) return@LaunchedEffect
        val who = people[now.by]
        val name = who?.handle ?: "Your friend"
        val said = when {
            now.episode != old.episode -> "$name changed the episode"
            old.playing && !now.playing -> "$name paused"
            !old.playing && now.playing -> "$name pressed play"
            // the party's clock following the host after a pause to load isn't a skip
            (now.positionMs - com.mugiverse.community.party.PartySync.expectedPositionMs(old, now.at)) in -8_000L..2_500L -> return@LaunchedEffect
            now.positionMs != old.positionMs -> "$name skipped to ${clockTime(now.positionMs)}"
            else -> return@LaunchedEffect
        }
        note = who to said
        delay(3_000)
        note = null
    }

    // a short word from the chat ("Asked the host to pause")
    var said by remember(session) { mutableStateOf<String?>(null) }
    LaunchedEffect(said) {
        if (said == null) return@LaunchedEffect
        delay(3_000)
        said = null
    }
    LaunchedEffect(view.ask?.id) {
        val ask = view.ask ?: return@LaunchedEffect
        delay(10_000)
        session.dropAsk(ask.id)
    }

    val others = view.presence.filter { it.id != view.you }
    val hostName = state?.host?.let { people[it]?.handle }
    val synced = view.connected && view.behindMs == null && view.syncStatus == SyncStatus.InSync
    val problem = when {
        view.ended -> "The party has ended"
        !view.connected -> "Reconnecting…"
        view.behindMs != null -> "You're ${view.behindMs!! / 1000} s behind"
        view.waitingForHost -> "Waiting for ${hostName ?: "the host"}, their video is loading"
        state?.hostAway == true -> "The host is away, so it's paused"
        view.unsupported != null -> "This source can't be synced"
        view.syncStatus != SyncStatus.InSync -> view.syncStatus.label
        else -> null
    }
    // the bar stays while its panel is open, so the player hiding its controls doesn't take it away
    val show = (controlsVisible || panel || reacting) && !view.ended && !view.hostLeft && mode == TalkMode.Off

    // back closes the chat, not the show
    if (mode != TalkMode.Off) OnBack { mode = TalkMode.Off }
    Box(Modifier.matchParentSize().onSizeChanged { wide = it.width / density; high = it.height / density })
    if (mode == TalkMode.Chat) PartyChat(
        link, talk, people, view.typing, look, onLook = { look = it; controller.saveChatLook(it) }, onClose = { session.markChatSeen(); mode = TalkMode.Off }, onCopy = { controller.copyText(it); said = "Copied" }, heightDp = if (room == PartyTalkRoom.ChatBelow) chatSize else high,
        modifier = if (room == PartyTalkRoom.ChatBelow) Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(chatSize.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
        else Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(chatSize.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)),
    )
    val nextUp = state?.next?.takeIf { !view.ended && view.waitingFor == null && it.let { n -> n.season to n.episode } != state.episode?.let { e -> e.season to e.episode } }
    val nextBar = room == PartyTalkRoom.None || room == PartyTalkRoom.ChatBeside
    Box(Modifier.matchParentSize().padding(end = if (room == PartyTalkRoom.ChatBeside) chatSize.dp else 0.dp).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))) {
        // while the player's own title and buttons show, the messages sit below them
        val besideRoom = mode != TalkMode.Off // the answers, the mic and the keys sit at the right
        LaunchedEffect(look.over) { talk.quiet = !look.over }
        if (mode != TalkMode.Chat) PartyMessages(
            talk, people, look, if (look.over) view.typing else emptyList(), hold = state?.playing == false || besideRoom, right = look.right && !besideRoom && !show,
            top = if (controlsVisible && !besideRoom) 108 else if (mode == TalkMode.Thumbs) (if (upright) (wide * 9f / 16f + 8f).toInt() else 70) else 16,
        ) { session.markChatSeen(); mode = TalkMode.Answers }
        PartyTalk(link, talk, mode, onMode = { mode = it }, canControl = view.canControl, playing = state?.playing == true, onNote = { said = it }, onListening = { listening = it }, widthDp = wide, upright = upright, keysDark = look.keys)
        // top: something to decide, else what just happened
        val check = state?.readyCheck
        Column(Modifier.align(Alignment.TopCenter).padding(top = if (mode == TalkMode.Thumbs && !upright) 124.dp else 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                check != null && view.you !in check.ready && !view.ended -> TopNote(null, "Ready to watch?") { MainButton("I'm ready", compact = true) { session.answerReady(true) } }
                view.behindMs != null && view.unsupported == null -> TopNote(null, problem ?: "") { MainButton("Catch up", compact = true) { session.rejoin() } }
                view.waitingFor?.isNotEmpty() == true -> TopNote(people[view.waitingFor!!.first()], "Waiting for ${view.waitingFor!!.map { people[it]?.handle ?: "your friend" }.joinToString(" and ")}…") {
                    MainButton("Resume now", compact = true) { session.startNow() }
                }
                // typing, or the chat below: a line at the top; else the bar at the bottom
                nextUp != null && !nextBar -> TopNote(null, "Up next: ${nextUp.title(state.episode?.season)}") {
                    if (view.you !in nextUp.ready) MainButton("I'm ready", compact = true) { session.readyForNext(true) }
                    else if (view.isHost) MainButton("Start now", compact = true) { session.nextNow() }
                }
                view.ask != null -> view.ask?.let { a ->
                    TopNote(people[a.from], "${people[a.from]?.handle ?: "Your friend"} wants to ${if (a.what == WatchPartySession.ASK_PAUSE) "pause" else "go back 10 sec"}") {
                        MainButton(if (a.what == WatchPartySession.ASK_PAUSE) "Pause" else "Go back", compact = true) { session.grantAsk() }
                    }
                }
                said != null -> TopNote(null, said ?: "")
                note != null -> note?.let { (who, text) -> TopNote(who, text) }
                !view.connected || view.ended || view.waitingForHost -> TopNote(null, problem ?: "")
            }
        }

        if (nextUp != null && nextBar) NextUpBar(
            nextUp, state.episode?.season, view.presence.filter { it.status != "away" && it.status != "unsupported" }.map { it.id }.distinct(), session.nextWaitsFor(view), people, view.you, view.isHost,
            onReady = { session.readyForNext(it) }, onNow = { session.nextNow() },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (controlsVisible) 112.dp else 22.dp, start = 12.dp, end = 12.dp),
        )

        AnimatedVisibility(show, Modifier.align(Alignment.CenterEnd).padding(end = 18.dp), enter = fadeIn(), exit = fadeOut()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (panel) TimingPanel(session, view, problem, hostName, others.mapNotNull { people[it.id]?.handle }, picture) { panel = false }
                if (reacting) androidx.compose.foundation.layout.FlowRow(Modifier.clip(RoundedCornerShape(30.dp)).background(BarGlass).border(1.dp, BarRim, RoundedCornerShape(30.dp)).padding(6.dp), maxItemsInEachRow = 4) {
                    WatchPartySession.REACTIONS.forEach { r ->
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { session.react(r); reacting = false }.semantics { contentDescription = "React $r" },
                            contentAlignment = Alignment.Center,
                        ) { Text(PARTY_EMOJI[r] ?: r, fontSize = 25.sp) }
                    }
                }
                val shape = RoundedCornerShape(30.dp)
                Column(Modifier.clip(shape).background(BarGlass).border(1.dp, BarRim, shape).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        Modifier.width(46.dp).clip(RoundedCornerShape(23.dp)).clickable(role = Role.Button) { panel = !panel; reacting = false }.padding(vertical = 5.dp)
                            .semantics { contentDescription = "Watching together: ${problem ?: "in sync"}. Timing" },
                        contentAlignment = Alignment.Center,
                    ) {
                        val faces = (others.map { it.id } + listOfNotNull(view.you)).distinct().take(3)
                        Column(verticalArrangement = Arrangement.spacedBy((-9).dp)) { faces.forEach { PresetAvatar(people[it]?.avatar ?: "avatar_01", 32.dp) } }
                        Box(
                            Modifier.align(Alignment.BottomEnd).offset(x = (-3).dp, y = 2.dp).size(13.dp).clip(CircleShape).background(Color(0xFF0A1830)).padding(2.5.dp).clip(CircleShape)
                                .background(if (synced) FriendsLook.Online else CommunityGlass.Warning),
                        )
                    }
                    Box(Modifier.width(26.dp).height(1.dp).background(Color(0x29FFFFFF)))
                    RailButton(Icons.Rounded.SentimentSatisfied, "React", on = reacting) { reacting = !reacting; panel = false }
                    Box {
                        RailButton(Icons.Rounded.ChatBubbleOutline, if (talk.missed > 0) "Party chat, ${talk.missed} new" else "Party chat") { session.markChatSeen(); panel = false; reacting = false; mode = TalkMode.Answers }
                        if (talk.missed > 0) Box(
                            Modifier.align(Alignment.TopEnd).heightIn(min = 20.dp).widthIn(min = 20.dp).clip(CommunityGlass.Pill).background(FriendsLook.Accent).padding(horizontal = 5.dp), contentAlignment = Alignment.Center,
                        ) { Text(if (talk.missed > 9) "9+" else "${talk.missed}", color = FriendsLook.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }

        if (view.hostLeft && !view.ended) HostLeftCard(people[state?.host], Modifier.align(Alignment.Center), onKeep = { session.goOnAlone(); controller.quitParty(session.partyId) }, onLeave = onLeave)

        // reactions float next to the bar for three seconds, the newest at the bottom, with who it was
        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = if (show) 96.dp else 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!reacting && (mode == TalkMode.Off || mode == TalkMode.Chat)) view.reactions.takeLast(3).forEach { r ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(PARTY_EMOJI[r.emoji] ?: "", fontSize = 34.sp)
                    val who = if (r.from == view.you) "You" else people[r.from]?.handle
                    if (who != null) Text(who, color = CommunityGlass.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, style = NameOverVideo)
                }
            }
        }
    }
}

internal val NameOverVideo = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 8f))

private fun com.mugiverse.community.model.PartyNext.title(now: Int?): String = if (now == null || season == now) "Episode $episode" else "Season $season, episode $episode"

/** The host closed the show (owner's request, Dec 25): it stopped here too, and you choose. */
@Composable
private fun HostLeftCard(host: PublicProfile?, modifier: Modifier, onKeep: () -> Unit, onLeave: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier.padding(16.dp).widthIn(max = 400.dp).clip(shape).background(Color(0xF508142A)).border(1.dp, BarRim, shape).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PresetAvatar(host?.avatar ?: "avatar_01", 56.dp)
        Text("${host?.handle ?: "The host"} left the show", color = CommunityGlass.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text("Keep watching on your own from here?", color = FriendsLook.Muted, fontSize = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MainButton("Keep watching", Modifier.weight(1f)) { onKeep() }
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(CommunityGlass.Pill).background(Color(0x1CFFFFFF)).border(1.dp, Color(0x30FFFFFF), CommunityGlass.Pill).clickable(role = Role.Button, onClick = onLeave),
                contentAlignment = Alignment.Center,
            ) { Text("Leave", color = CommunityGlass.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/** The episode ends: who is ready for the next one. It starts by itself when everyone watching is. */
@Composable
private fun NextUpBar(
    next: com.mugiverse.community.model.PartyNext, season: Int?, watching: List<String>, waiting: List<String>, people: Map<String, PublicProfile>, you: String?, host: Boolean,
    onReady: (Boolean) -> Unit, onNow: () -> Unit, modifier: Modifier,
) {
    val ready = you in next.ready
    val late = waiting.filter { it != you }.map { people[it]?.handle ?: "your friend" }
    val shape = RoundedCornerShape(34.dp)
    Row(
        modifier.widthIn(max = 560.dp).clip(shape).background(Color(0xF208142A)).border(1.dp, BarRim, shape).padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            watching.take(4).forEach { id ->
                val isReady = id !in waiting
                Box(Modifier.semantics { contentDescription = "${if (id == you) "You" else people[id]?.handle ?: "Friend"}: ${if (isReady) "ready" else "not ready yet"}" }) {
                    Box(Modifier.alpha(if (isReady) 1f else 0.45f)) { PresetAvatar(people[id]?.avatar ?: "avatar_01", 38.dp) }
                    if (isReady) Box(Modifier.align(Alignment.BottomEnd).size(17.dp).clip(CircleShape).background(FriendsLook.Online), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = FriendsLook.Ink, modifier = Modifier.size(13.dp))
                    }
                }
            }
        }
        Column(Modifier.weight(1f, fill = false)) {
            Text("Up next: ${next.title(season)}", color = CommunityGlass.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (late.isEmpty()) (if (ready) "Starting…" else if (watching.size > 1) "Everyone is ready but you" else "Starts when you're ready") else "Waiting for ${late.joinToString(" and ")}",
                color = FriendsLook.Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            !ready -> MainButton("I'm ready") { onReady(true) }
            host && late.isNotEmpty() -> GlassPill("Start now", false) { onNow() }
            else -> GlassPill("Not yet", false) { onReady(false) }
        }
    }
}

/** How much of the player chatting needs right now. */
enum class PartyTalkRoom { None, Side, Listening, Keys, Keyboard, ChatBeside, ChatBelow }

@Composable
internal fun RailButton(icon: ImageVector, label: String, on: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp).clip(CircleShape).then(if (on) Modifier.background(FriendsLook.MainButton) else Modifier).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = if (on) FriendsLook.Ink else CommunityGlass.Text, modifier = Modifier.size(24.dp)) }
}

@Composable
internal fun TopNote(who: PublicProfile?, text: String, action: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.heightIn(min = 44.dp).clip(CommunityGlass.Pill).background(BarGlass).border(1.dp, BarRim, CommunityGlass.Pill)
            .padding(start = if (who != null) 6.dp else 18.dp, end = if (action != null) 6.dp else 18.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (who != null) PresetAvatar(who.avatar, 32.dp)
        Text(text, color = CommunityGlass.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        action?.invoke()
    }
}

/** My best or the same as the host; changing it keeps your place. */
class PartyPictureChoice(val mine: String, val theirs: String, val host: String, val same: Boolean, val onChoose: (same: Boolean) -> Unit)

@Composable
private fun PictureRow(name: String, quality: String, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CommunityGlass.Pill).background(if (on) Color(0xFF123A52) else Color(0x12FFFFFF)).then(if (on) Modifier.border(2.dp, FriendsLook.Accent, CommunityGlass.Pill) else Modifier)
            .clickable(enabled = !on, role = Role.RadioButton, onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(name, Modifier.weight(1f), color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(quality, color = Color(0xFFC7D6E8), fontSize = 16.sp)
    }
}

@Composable
private fun TimingPanel(session: WatchPartySession, view: WatchPartySession.View, problem: String?, host: String?, others: List<String>, picture: PartyPictureChoice?, onClose: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    val with = when (others.size) {
        0 -> null
        1 -> others[0]
        2 -> "${others[0]} and ${others[1]}"
        else -> "${others.size} friends"
    }
    Column(
        Modifier.widthIn(max = 306.dp).clip(shape).background(Color(0xF008142A)).border(1.dp, BarRim, shape).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Watching together", color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(problem ?: with?.let { "In sync with $it" } ?: "Waiting for your friends", color = if (problem == null) FriendsLook.OnlineText else CommunityGlass.Warning, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color(0xFFA9BBD2)) }
        }
        val blocked = view.unsupported
        if (blocked != null) {
            Text(blocked.message + " You're still in the party and its chat.", color = Color(0xFFDCE8F7), fontSize = 13.sp)
            return@Column
        }
        if (picture != null) {
            Text("Your picture", color = Color(0xFFA9BBD2), fontSize = 14.sp)
            PictureRow("My best", picture.mine, !picture.same) { picture.onChoose(false); onClose() }
            PictureRow("Same as ${picture.host}", picture.theirs, picture.same) { picture.onChoose(true); onClose() }
        }
        // another file often starts a second or two earlier or later, and no clock can know by how much
        val otherFile = view.presence.firstOrNull { it.id == view.you }?.sameCopy == false
        Text(if (otherFile) "Your file isn't the same as ${host ?: "the host"}'s, so it can be a little ahead or behind. Tap until it matches." else "If your video is ahead or behind", color = Color(0xFFA9BBD2), fontSize = 13.sp)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CommunityGlass.Pill).background(Color(0x12FFFFFF)),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = { session.adjustTiming(view.offsetMs - 100) }) { Icon(Icons.Rounded.Remove, contentDescription = "A tenth of a second earlier", tint = FriendsLook.AccentSoft) }
            val tenths = kotlin.math.abs(view.offsetMs) / 100
            Text(
                if (view.offsetMs == 0L) "Automatic" else "${if (view.offsetMs > 0) "+" else "−"}${tenths / 10}.${tenths % 10} sec · Reset", color = CommunityGlass.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(CommunityGlass.Pill).clickable(enabled = view.offsetMs != 0L, role = Role.Button) { session.adjustTiming(0) }.padding(horizontal = 10.dp, vertical = 8.dp),
            )
            IconButton(onClick = { session.adjustTiming(view.offsetMs + 100) }) { Icon(Icons.Rounded.Add, contentDescription = "A tenth of a second later", tint = FriendsLook.AccentSoft) }
        }
        if (view.isHost) Text("You host, so everyone follows your video.", color = Color(0xFFA9BBD2), fontSize = 13.sp)
        else MainButton("Match ${host ?: "the host"} now", Modifier.fillMaxWidth()) { session.resync(); onClose() }
    }
}
