@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.NewPost
import com.mugiverse.community.model.PublicProfile
import com.mugiverse.community.party.ChatLook
import com.mugiverse.community.party.KeySpot
import com.mugiverse.community.party.KeyTouch
import com.mugiverse.community.party.PartyTyping
import com.mugiverse.community.party.WatchPartySession
import com.mugiverse.community.party.rememberPhoneEars
import com.mugiverse.community.party.rememberSpellings
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where the chat over the show goes: a Watch Party, or the chat you share a show in. */
internal interface TalkLink {
    fun typing() {}
    fun react(emoji: String)
    /** Asks the host to pause or go back; null = nobody to ask here. */
    val wish: ((String) -> Boolean)? get() = null
}

internal class PartyLink(private val session: WatchPartySession) : TalkLink {
    override fun typing() = session.typing()
    override fun react(emoji: String) = session.react(emoji)
    override val wish: (String) -> Boolean = { session.wish(it) }
}

/** What the chat over the show is doing. */
internal enum class TalkMode { Off, Answers, Mic, Thumbs, Keyboard, Chat }

/** One message over the show. */
internal class ShownMessage(val key: String, val from: String?, val text: String, failed: Boolean = false) {
    var failed by mutableStateOf(failed)
    /** The server's reason ("Links aren't allowed here"): sending the same again won't help. */
    var refused by mutableStateOf<String?>(null)
    /** Sent by you and seen back from the server. */
    var settled = false
}

/**
 * The party's messages while the show plays: new ones only (nothing old is played again when you join or come back), at
 * most three, gone by themselves. Sending shows at once and says so when it didn't arrive.
 */
internal class PartyTalkState(private val controller: CommunityController, private val roomId: String, private val scope: CoroutineScope) {
    val shown = mutableStateListOf<ShownMessage>()
    /** For the chat beside the show, oldest first. */
    val history = mutableStateListOf<ShownMessage>()
    /** Friends' messages since you last opened the chat. */
    var missed by mutableStateOf(0)
    var chatOpen = false
    /** What you're typing: the same in the thumb keys, your keyboard and the chat, and kept when you close them. */
    var draft by mutableStateOf("")
    var lastFromFriend by mutableStateOf<String?>(null)
        private set
    private var seen: Long? = null
    private var count = 0

    /** Reads what's new. The first time it only remembers where the chat is. */
    suspend fun refresh(you: String?) {
        val from = seen
        val page = try {
            controller.call { if (from == null) it.posts(roomId, limit = 40) else it.posts(roomId, after = from, limit = 20) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return // the next message tries again
        }
        val newest = page.posts.maxOfOrNull { it.seq }
        if (from == null) {
            seen = newest ?: 0L
            page.posts.sortedBy { it.seq }.forEach { p -> p.body?.takeIf { it.isNotBlank() && p.removed == null }?.let { keep(ShownMessage("p${p.id}", p.author.takeIf { a -> a != you }, it)) } }
            return
        }
        seen = maxOf(from, newest ?: from)
        page.posts.sortedBy { it.seq }.forEach { p ->
            val text = p.body?.takeIf { it.isNotBlank() && p.removed == null } ?: return@forEach
            if (p.author == you) {
                // shown when you sent it; from your other device it's new here
                val sent = history.firstOrNull { it.from == null && !it.settled && it.key.startsWith("m") && it.text == text }
                if (sent != null) sent.settled = true else keep(ShownMessage("p${p.id}", null, text))
                return@forEach
            }
            lastFromFriend = text
            val m = ShownMessage("p${p.id}", p.author, text)
            keep(m)
            if (!chatOpen) {
                missed++
                show(m)
            }
        }
        // a long time away: there can be more
        if (page.posts.size >= 20 && newest != null && newest > from) refresh(you)
    }

    private fun keep(m: ShownMessage) {
        history.add(m)
        while (history.size > 100) history.removeAt(0)
    }

    /** Messages over the show are switched off: only something that wasn't sent still shows. */
    var quiet = false
        set(on) { field = on; if (on) shown.removeAll { !it.failed } }

    private fun show(m: ShownMessage) {
        if (m in shown || quiet && !m.failed) return
        shown.add(m)
        while (shown.size > 3) shown.removeAt(0)
    }

    fun hide(m: ShownMessage) { shown.remove(m) }

    fun send(text: String) {
        val body = PartyTyping.toSend(text)
        if (body.isEmpty()) return
        missed = 0 // you answered, so you've seen them
        val m = ShownMessage("m${++count}", null, body)
        keep(m)
        if (!chatOpen) show(m)
        deliver(m)
    }

    /** Tries again, or gives a refused message back to change it. */
    fun retry(m: ShownMessage) {
        if (m.refused != null) {
            history.remove(m)
            shown.remove(m)
            draft = "$draft ${m.text}".trim().take(PartyTyping.MAX_LINE)
            return
        }
        m.failed = false
        deliver(m)
    }

    private fun deliver(m: ShownMessage) {
        scope.launch {
            try {
                try {
                    controller.call { it.post(roomId, NewPost(body = m.text)) }
                } catch (e: CommunityException) {
                    val wait = e.retryAfterMs
                    if (e.code != "slow_down" || wait == null || wait > 10_000) throw e
                    delay(wait + 100)
                    controller.call { it.post(roomId, NewPost(body = m.text)) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                m.refused = (e as? CommunityException)?.takeIf { it.status in 400..403 }?.message
                m.failed = true
                if (!chatOpen) show(m)
            }
        }
    }
}

/** Messages at the top left. Tapping one opens the ready answers. */
@Composable
internal fun BoxScope.PartyMessages(talk: PartyTalkState, people: Map<String, PublicProfile>, look: ChatLook, typing: List<String>, hold: Boolean, right: Boolean, top: Int, onTap: () -> Unit) {
    val size = when (look.size) { ChatLook.Size.Small -> 14.sp; ChatLook.Size.Normal -> 16.sp; ChatLook.Size.Big -> 20.sp }
    Column(
        Modifier.align(if (right) Alignment.TopEnd else Alignment.TopStart).padding(start = 18.dp, end = 18.dp, top = top.dp).widthIn(max = 330.dp),
        horizontalAlignment = if (right) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        talk.shown.forEach { m ->
            androidx.compose.runtime.key(m.key) {
                val waiting = hold || m.failed
                LaunchedEffect(waiting) {
                    if (waiting) return@LaunchedEffect
                    delay(PartyTyping.showsForMs(m.text))
                    talk.hide(m)
                }
                Row(
                    Modifier.clickable(role = Role.Button) { if (m.failed) talk.retry(m) else onTap() },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    m.from?.let { PresetAvatar(people[it]?.avatar ?: "avatar_01", 32.dp) }
                    Column(Modifier.clip(RoundedCornerShape(18.dp)).background(look.backFor(m.from == null)).padding(horizontal = 13.dp, vertical = 7.dp)) {
                        Text(m.text, color = CommunityGlass.Text, fontSize = size, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, style = OverVideo)
                        if (m.failed) Text(m.problem(), color = CommunityGlass.Warning, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        typingLine(typing.map { people[it]?.handle ?: "Your friend" })?.let { Text(it, color = CommunityGlass.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, style = OverVideo, modifier = Modifier.padding(horizontal = 6.dp)) }
    }
}

internal fun ShownMessage.problem(): String = refused?.let { "$it Tap to change it" } ?: "Not sent. Tap to try again"

private val OverVideo = TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 6f))

private fun ChatLook.backFor(mine: Boolean): Color = when (back) {
    ChatLook.Back.Clear -> Color.Transparent
    ChatLook.Back.Shade -> if (mine) Color(0xA6144A5B) else Color(0xA608142A)
    ChatLook.Back.Solid -> if (mine) Color(0xFF17566B) else Color(0xFF1C3A78)
}

/** "testluffy is typing…", or both names. */
internal fun typingLine(names: List<String>): String? = when (names.size) {
    0 -> null
    1 -> "${names[0]} is typing…"
    else -> "${names[0]} and ${names[1]} are typing…"
}

/** Chatting without the keyboard over the show (owner-approved mockup, Dec 25). */
@Composable
internal fun BoxScope.PartyTalk(
    link: TalkLink, talk: PartyTalkState, mode: TalkMode, onMode: (TalkMode) -> Unit, canControl: Boolean, playing: Boolean,
    onNote: (String) -> Unit, onListening: (Boolean) -> Unit, widthDp: Float, upright: Boolean, keysDark: Int,
) {
    var heard by remember(link) { mutableStateOf("") }
    var ready by remember(link) { mutableStateOf<String?>(null) } // heard, sent in a moment
    var touched by remember { mutableStateOf(0) }
    val now by rememberUpdatedState(mode)

    fun close() { ready = null; heard = ""; onMode(TalkMode.Off) }
    fun send(text: String) { talk.send(text); close() }

    val ears = rememberPhoneEars(
        onWords = { text, done ->
            if (now == TalkMode.Mic) {
                heard = PartyTyping.heard(text)
                if (done) { onListening(false); ready = heard }
            }
        },
        onProblem = { said ->
            onListening(false)
            heard = ""
            // can come in the same moment the mic was pressed, before the screen changed
            if (now == TalkMode.Mic || now == TalkMode.Answers) onMode(TalkMode.Answers)
            if (said.isNotEmpty()) onNote(said)
        },
    )
    DisposableEffect(ears) { onDispose { onListening(false) } }
    // closed with the back button while the mic was on: stop listening, send nothing, and give the show its sound back
    LaunchedEffect(mode) {
        if (mode == TalkMode.Mic) return@LaunchedEffect
        ears?.cancel()
        onListening(false)
        ready = null
        heard = ""
    }
    LaunchedEffect(ready) {
        val text = ready ?: return@LaunchedEffect
        delay(CANCEL_MS)
        ready = null
        send(text)
    }
    // the answers close by themselves; what you typed never does
    LaunchedEffect(mode, touched, talk.draft.isEmpty()) {
        if (mode == TalkMode.Answers || (mode == TalkMode.Thumbs || mode == TalkMode.Keyboard) && talk.draft.isEmpty()) {
            delay(if (mode == TalkMode.Answers) 7_000 else 12_000)
            close()
        }
    }

    // a tap next to the buttons: closes the answers, and does nothing between the keys (the player never gets it)
    if (mode != TalkMode.Off && mode != TalkMode.Chat) Box(Modifier.matchParentSize().pointerInput(mode) {
        awaitEachGesture {
            awaitFirstDown().consume()
            if (waitForUpOrCancellation() != null && mode == TalkMode.Answers) close()
        }
    })
    when (mode) {
        TalkMode.Off, TalkMode.Chat -> Unit // the chat beside the show: PartyChat.kt
        TalkMode.Answers, TalkMode.Mic -> {
            if (mode == TalkMode.Mic) Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 92.dp).widthIn(max = 460.dp).clip(CommunityGlass.Pill).background(Color(0xF208142A)).border(1.dp, BarRim, CommunityGlass.Pill)
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(heard.ifEmpty { "Listening…" }, Modifier.weight(1f, fill = false), color = CommunityGlass.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Box(
                    Modifier.heightIn(min = 44.dp).clip(CommunityGlass.Pill).background(Color(0x24FFFFFF)).clickable(role = Role.Button) { ears?.cancel(); onListening(false); close() }.padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Cancel", color = CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            }
            Column(Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, top = 14.dp, bottom = 14.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (mode == TalkMode.Answers) Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PartyTyping.answers(talk.lastFromFriend).forEach { a -> Answer(a, null) { send(a) } }
                    val ask = link.wish
                    fun wish(what: String, asked: String) {
                        val ok = ask?.invoke(what) == true
                        if (!canControl) onNote(if (ok) asked else "You just asked. Give them a moment")
                        close()
                    }
                    if (ask != null && playing) Answer("Pause", Icons.Rounded.Pause) { wish(WatchPartySession.ASK_PAUSE, "Asked the host to pause") }
                    if (ask != null) Answer("Back 10 sec", Icons.Rounded.Replay) { wish(WatchPartySession.ASK_BACK, "Asked the host to go back") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val still = if (mode == TalkMode.Answers) Modifier else Modifier.alpha(0f) // the mic mustn't move under the finger
                    Box(still) { RoundKey(Icons.Rounded.ChatBubbleOutline, "All messages") { if (mode == TalkMode.Answers) { ready = null; onMode(TalkMode.Chat) } } }
                    if (ears != null) Box(
                        Modifier.size(52.dp).clip(CircleShape).background(FriendsLook.MainButton)
                            .semantics { role = Role.Button; contentDescription = "Hold and talk" }
                            .pointerInput(ears) {
                                awaitEachGesture {
                                    awaitFirstDown().consume()
                                    ready = null
                                    heard = ""
                                    onMode(TalkMode.Mic)
                                    onListening(true)
                                    ears.start()
                                    // until the finger lifts, also when it slides off the button
                                    while (awaitPointerEvent().changes.any { it.pressed }) Unit
                                    ears.stop()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Mic, contentDescription = null, tint = FriendsLook.Ink, modifier = Modifier.size(26.dp)) }
                    Box(still) { RoundKey(Icons.Rounded.Keyboard, "Type") { if (mode == TalkMode.Answers) onMode(TalkMode.Thumbs) } }
                }
            }
        }
        TalkMode.Thumbs -> ThumbKeys(
            talk.draft, onLine = { talk.draft = it; touched++; if (it.isNotEmpty()) link.typing() }, onSend = { if (talk.draft.isNotBlank()) { talk.send(talk.draft); talk.draft = "" }; close() },
            onKeyboard = { onMode(TalkMode.Keyboard) }, onClose = { close() }, half = PartyTyping.halfOf(widthDp), upright = upright, dark = keysDark / 100f,
        )
        TalkMode.Keyboard -> {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            val done = { if (talk.draft.isNotBlank()) { talk.send(talk.draft); talk.draft = "" }; close() }
            Box(Modifier.align(Alignment.BottomCenter).imePadding().padding(horizontal = 18.dp, vertical = 8.dp).widthIn(max = 620.dp)) {
                TypedLine {
                    BasicTextField(
                        value = talk.draft, onValueChange = { talk.draft = it.take(PartyTyping.MAX_LINE); touched++; if (it.isNotEmpty()) link.typing() }, singleLine = true,
                        textStyle = TextStyle(color = CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold), cursorBrush = SolidColor(FriendsLook.Accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { done() }),
                        modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = "Message" },
                    )
                    RoundKey(Icons.Rounded.Close, "Close", 40) { close() }
                    RoundKey(Icons.AutoMirrored.Rounded.Send, "Send", 40) { done() }
                }
            }
        }
    }
}

private const val CANCEL_MS = 2_500L

@Composable
private fun TypedLine(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.heightIn(min = 52.dp).clip(CommunityGlass.Pill).background(Color(0xEE08142A)).border(1.dp, Color(0x55A6EBFF), CommunityGlass.Pill).padding(start = 20.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = content,
    )
}

@Composable
private fun Answer(text: String, icon: ImageVector?, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 46.dp).clip(CommunityGlass.Pill).background(Color(0xE608142A)).border(1.dp, if (icon != null) FriendsLook.Accent else BarRim, CommunityGlass.Pill)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = FriendsLook.Accent, modifier = Modifier.size(21.dp))
        Text(text, color = if (icon != null) FriendsLook.AccentSoft else CommunityGlass.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun RoundKey(icon: ImageVector, label: String, size: Int = 52, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Color(0xE608142A)).border(1.dp, BarRim, CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = CommunityGlass.Text, modifier = Modifier.size((size / 2).dp)) }
}

/** Half the keys for each thumb, see-through; the middle of the show stays open. */
@Composable
private fun BoxScope.ThumbKeys(line: String, onLine: (String) -> Unit, onSend: () -> Unit, onKeyboard: () -> Unit, onClose: () -> Unit, half: Float, upright: Boolean, dark: Float) {
    // always the newest text: two thumbs can press before the screen is drawn again
    var text by remember { mutableStateOf(line) }
    var signs by remember { mutableStateOf(false) }
    fun put(new: String) { text = new; onLine(new) }
    val spellings = rememberSpellings(PartyTyping.wordAtEnd(text))

    // upright: right above the keys, so it never covers the video
    Column(if (upright) Modifier.align(Alignment.BottomCenter).padding(bottom = 224.dp) else Modifier.align(Alignment.TopCenter).padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TypedLine {
            Text(text.ifEmpty { "Type with your thumbs" }, Modifier.widthIn(max = if (upright) 210.dp else 330.dp), color = if (text.isEmpty()) FriendsLook.Muted else CommunityGlass.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            if (text.isNotEmpty()) Box(Modifier.width(2.dp).height(22.dp).background(FriendsLook.Accent))
            RoundKey(Icons.Rounded.Keyboard, "Your own keyboard", 40, onKeyboard)
            RoundKey(Icons.Rounded.Close, "Close", 40, onClose)
        }
        Spellings(spellings) { put(PartyTyping.swapWord(text, it)) }
    }

    val press: (String) -> Unit = { k ->
        when (k) {
            KeyTouch.SIGNS -> signs = true
            KeyTouch.LETTERS -> signs = false
            KeyTouch.SEND -> onSend()
            KeyTouch.SPACE -> put(PartyTyping.type(text, " "))
            PartyTyping.ERASE -> put(PartyTyping.erase(text))
            else -> put(PartyTyping.type(text, k))
        }
    }
    val l = if (signs) PartyTyping.SIGNS_LEFT else PartyTyping.LETTERS_LEFT
    val r = if (signs) PartyTyping.SIGNS_RIGHT else PartyTyping.LETTERS_RIGHT
    KeyPad(
        l.map { KeyTouch.row(it) } + listOf(listOf((if (signs) KeyTouch.LETTERS else KeyTouch.SIGNS) to 1f, KeyTouch.SPACE to 1f)),
        half, 46f, { text.lastOrNull() }, press, Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 10.dp), glass = dark,
    )
    KeyPad(
        r.mapIndexed { i, it -> KeyTouch.row(it) + if (i == 1) listOf(PartyTyping.ERASE to 1f) else emptyList() } + listOf(listOf(KeyTouch.SPACE to 1f, KeyTouch.SEND to 1f)),
        half, 46f, { text.lastOrNull() }, press, Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 10.dp), glass = dark,
    )
}

/**
 * Keys on one surface: every tap counts, also between two keys, and two thumbs can press at the same time. A key types when
 * the finger lands, Send when it lifts; holding erase goes on erasing.
 */
@Composable
internal fun KeyPad(rows: List<List<Pair<String, Float>>>, widthDp: Float, keyDp: Float, before: () -> Char?, onKey: (String) -> Unit, modifier: Modifier = Modifier, glass: Float? = null) {
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val english = androidx.compose.ui.text.intl.Locale.current.language == "en"
    val spots = remember(rows, widthDp, keyDp) { KeyTouch.spots(rows, widthDp, keyDp, if (widthDp > 280f) 4f else 5f, 6f) }
    val now by rememberUpdatedState(spots)
    val press by rememberUpdatedState(onKey)
    val last by rememberUpdatedState(before)
    val down = remember { mutableStateListOf<String>() }
    Box(
        modifier.size(widthDp.dp, (spots.maxOf { it.y + it.h }).dp).pointerInput(Unit) {
            coroutineScope {
                val held = mutableMapOf<PointerId, String>()
                val repeats = mutableMapOf<PointerId, Job>()
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { c ->
                            if (c.changedToDown()) {
                                val key = KeyTouch.pick(now, c.position.x / density, c.position.y / density, last()?.takeIf { it.isLetter() }, english)?.id ?: return@forEach
                                held[c.id] = key
                                down += key
                                if (key != KeyTouch.SEND) press(key)
                                if (key == PartyTyping.ERASE) repeats[c.id] = launch {
                                    delay(400)
                                    while (true) { press(key); delay(60) }
                                }
                            } else if (!c.pressed) {
                                val key = held.remove(c.id)
                                repeats.remove(c.id)?.cancel()
                                if (key != null) {
                                    down.remove(key)
                                    if (key == KeyTouch.SEND) press(key)
                                }
                            }
                            c.consume()
                        }
                    }
                }
            }
        },
    ) { spots.forEach { k -> KeyFace(k, k.id in down, glass) { press(k.id) } } }
}

@Composable
private fun KeyFace(k: KeySpot, down: Boolean, glass: Float?, onPress: () -> Unit) {
    val main = k.id == KeyTouch.SEND
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.offset(k.x.dp, k.y.dp).size(k.w.dp, k.h.dp).clip(shape)
            // over the show: as dark as the person likes (null = on a panel, not over the show)
            .background(if (main) FriendsLook.Accent else if (down) Color(0xE6255C8A) else if (glass != null) Color(0xFF08142A).copy(alpha = glass) else Color(0x1FFFFFFF))
            .then(if (glass != null && !main) Modifier.border(1.dp, Color.White.copy(alpha = minOf(0.22f, glass * 0.5f)), shape) else Modifier)
            .semantics { role = Role.Button; contentDescription = if (k.id == PartyTyping.ERASE) "Erase" else k.id; onClick { onPress(); true } },
        contentAlignment = Alignment.Center,
    ) {
        if (k.id == PartyTyping.ERASE) Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = null, tint = CommunityGlass.Text, modifier = Modifier.size(21.dp))
        else Text(
            k.id, color = if (main) FriendsLook.Ink else CommunityGlass.Text, fontSize = if (k.id.length > 1) 15.sp else 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            style = if (glass != null && !main) OverVideo else TextStyle.Default,
        )
    }
}

/** Better spellings for the word being typed; the first one is the best guess. */
@Composable
internal fun Spellings(words: List<String>, onPick: (String) -> Unit) {
    if (words.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        words.forEachIndexed { i, w ->
            Box(
                Modifier.heightIn(min = 42.dp).clip(CommunityGlass.Pill).background(if (i == 0) FriendsLook.Accent else Color(0xD908142A)).border(1.dp, BarRim, CommunityGlass.Pill)
                    .clickable(role = Role.Button) { onPick(w) }.padding(horizontal = 15.dp),
                contentAlignment = Alignment.Center,
            ) { Text(w, color = if (i == 0) FriendsLook.Ink else CommunityGlass.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
        }
    }
}
