package com.mugiverse.community.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.ConfirmedProgress
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.model.CommunityConfig
import com.mugiverse.community.model.Me
import com.mugiverse.community.model.NewPost
import com.mugiverse.community.model.Post
import com.mugiverse.community.model.PublicProfile
import com.mugiverse.community.model.ReportRequest
import com.mugiverse.community.model.RoomInfo
import com.mugiverse.community.model.SpoilerScope
import com.mugiverse.community.spoiler.SpoilerShield
import com.mugiverse.community.state.CommunityController
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

private val REACTION_EMOJI = mapOf(
    "like" to "👍", "love" to "❤️", "laugh" to "😂", "wow" to "😮", "sad" to "😢", "fire" to "🔥", "clap" to "👏", "think" to "🤔",
)

@Composable
internal fun RoomScreen(controller: CommunityController, room: RoomInfo, me: Me, config: CommunityConfig, open: (Screen) -> Unit, back: () -> Unit) {
    val posts = remember(room.id) { mutableStateListOf<Post>() }
    val authors = remember(room.id) { mutableStateMapOf<String, PublicProfile>() }
    val revealed = remember(room.id) { mutableStateMapOf<String, Boolean>() }
    var loading by remember { mutableStateOf(true) }
    var reachedEnd by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var replyTo by remember { mutableStateOf<Post?>(null) }
    var reporting by remember { mutableStateOf<Post?>(null) }
    var progress by remember { mutableStateOf<ConfirmedProgress?>(null) }
    var pickingProgress by remember { mutableStateOf(false) }
    var following by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val story = room.kind == "story"
    val mediaKey = room.mediaKey

    fun merge(page: List<Post>, people: List<PublicProfile>) {
        people.forEach { authors[it.id] = it }
        val byId = posts.associateBy { it.id }.toMutableMap()
        page.forEach { byId[it.id] = it }
        posts.clear()
        posts.addAll(byId.values.sortedByDescending { it.seq })
    }

    suspend fun load(older: Boolean) {
        try {
            val page = controller.call { it.posts(room.id, before = if (older) posts.lastOrNull()?.seq else null) }
            if (older && page.posts.isEmpty()) reachedEnd = true
            merge(page.posts, page.authors)
            error = null
        } catch (e: CommunityException) {
            error = e.message
        } finally {
            loading = false
        }
    }

    LaunchedEffect(room.id) {
        if (mediaKey != null) progress = controller.progressFor(mediaKey)
        load(older = false)
    }

    // Live updates: each ping (and each reconnect) re-reads the newest messages through the API.
    LaunchedEffect(room.id) {
        // At most one refresh every 3 seconds, however busy the room is (free-plan requests).
        controller.roomUpdates(room.id).collect {
            load(older = false)
            kotlinx.coroutines.delay(3_000)
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = CommunityGlass.Text) }
            Column(Modifier.weight(1f)) {
                Text(room.title, color = CommunityGlass.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${room.followers} following", color = CommunityGlass.TextMuted, fontSize = 13.sp)
            }
            IconButton(onClick = { scope.launch { load(older = false) } }) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = CommunityGlass.Text) }
            GlassPill(if (following) "Following" else "Follow", following) {
                scope.launch {
                    runCatching { controller.call { it.follow(room.id, !following) } }.onSuccess { following = !following }
                }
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
        error?.let { Notice(it, warning = true) }

        val listState = rememberLazyListState()
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState, reverseLayout = true, contentPadding = PaddingValues(vertical = 8.dp)) {
            if (posts.isEmpty() && !loading) item { Notice("No messages yet. Say hello!") }
            items(posts, key = { it.id }) { post ->
                val parent = post.replyTo?.let { id -> posts.firstOrNull { it.id == id } }
                PostItem(
                    post = post,
                    author = authors[post.author],
                    parentPreview = parent?.let { "@${authors[it.author]?.handle ?: "member"}: " + SpoilerShield.safePreview(it, progress, 80) },
                    mine = post.author == me.id,
                    reactions = config.reactions,
                    verdict = SpoilerShield.decide(post.spoiler, progress, revealed[post.id] == true),
                    onReveal = { revealed[post.id] = true },
                    onReply = { replyTo = post },
                    onReact = { reaction, on ->
                        scope.launch {
                            try {
                                val updated = controller.call { it.react(room.id, post.id, reaction, on) }
                                merge(listOf(updated), emptyList())
                            } catch (e: CommunityException) {
                                error = e.message
                            }
                        }
                    },
                    onReport = { reporting = post },
                    onRelation = { kind ->
                        scope.launch {
                            try {
                                controller.call { it.setRelation(post.author, kind, true) }
                                posts.removeAll { it.author == post.author }
                            } catch (e: CommunityException) {
                                error = e.message
                            }
                        }
                    },
                    onDelete = {
                        scope.launch {
                            try {
                                controller.call { it.deletePost(room.id, post.id) }
                                load(older = false)
                            } catch (e: CommunityException) {
                                error = e.message
                            }
                        }
                    },
                )
            }
            if (posts.isNotEmpty() && !reachedEnd) {
                item {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = { scope.launch { load(older = true) } }) { Text("Load earlier messages", color = CommunityGlass.IceBlue) }
                    }
                }
            }
        }

        Composer(
            room = room,
            config = config,
            replyTo = replyTo,
            replyPreview = replyTo?.let { SpoilerShield.safePreview(it, progress, 60) },
            onCancelReply = { replyTo = null },
            onSend = { body, tags, spoiler, done ->
                scope.launch {
                    try {
                        val page = controller.call { it.post(room.id, NewPost(body = body, replyTo = replyTo?.id, tags = tags, spoiler = spoiler)) }
                        merge(page.posts, page.authors)
                        replyTo = null
                        error = when {
                            page.posts.firstOrNull()?.pendingReview == true -> "Your message is waiting for a moderator to review it."
                            page.censored -> "Some words were hidden because they break the hate-speech rules."
                            else -> null
                        }
                        done(true)
                    } catch (e: CommunityException) {
                        error = e.message
                        done(false)
                    }
                }
            },
        )
    }

    reporting?.let { target ->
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
    if (pickingProgress && mediaKey != null) {
        ProgressPicker(room.mediaType, controller.localProgress(mediaKey), onDismiss = { pickingProgress = false }) { picked ->
            controller.setLocalProgress(mediaKey, picked)
            scope.launch { progress = controller.progressFor(mediaKey) }
            pickingProgress = false
        }
    }
}

@OptIn(ExperimentalTime::class)
private fun ago(at: Long): String {
    val minutes = (Clock.System.now().toEpochMilliseconds() - at) / 60_000
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "${minutes}m ago"
        minutes < 24 * 60 -> "${minutes / 60}h ago"
        else -> "${minutes / (24 * 60)}d ago"
    }
}

private fun progressLabel(p: ConfirmedProgress): String = when {
    p.finished -> "the end"
    p.episode != null -> "S${p.season ?: 1} E${p.episode}"
    p.chapter != null -> "Ch. ${if (p.chapter % 1.0 == 0.0) p.chapter.toLong() else p.chapter}"
    else -> "where you are"
}

@Composable
private fun PostItem(
    post: Post,
    author: PublicProfile?,
    parentPreview: String?,
    mine: Boolean,
    reactions: List<String>,
    verdict: SpoilerShield.Verdict,
    onReveal: () -> Unit,
    onReply: () -> Unit,
    onReact: (String, Boolean) -> Unit,
    onReport: () -> Unit,
    onRelation: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    var reacting by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PresetAvatar(author?.avatar ?: "avatar_01", 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(author?.handle ?: "member", color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
                Text("  ${ago(post.createdAt)}", color = CommunityGlass.TextMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More options", tint = CommunityGlass.TextMuted)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (mine) {
                            DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                        } else {
                            DropdownMenuItem(text = { Text("Report") }, onClick = { menu = false; onReport() })
                            DropdownMenuItem(text = { Text("Mute this member") }, onClick = { menu = false; onRelation("mute") })
                            DropdownMenuItem(text = { Text("Block this member") }, onClick = { menu = false; onRelation("block") })
                        }
                    }
                }
            }
            parentPreview?.let {
                Text("↪ $it", color = CommunityGlass.TextMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val bubble = Modifier.smokedGlass(RoundedCornerShape(16.dp)).padding(12.dp)
            when {
                post.removed != null -> Text("Message removed", color = CommunityGlass.TextMuted, modifier = bubble)
                verdict is SpoilerShield.Verdict.Hide -> Column(
                    // The hidden text is not composed at all (no blur), so it can't leak to screen readers.
                    Modifier.smokedGlass(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onReveal).padding(12.dp)
                        .semantics { contentDescription = "${SpoilerShield.PLACEHOLDER}. ${verdict.reason}. Double tap to reveal." },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("🔒 ${SpoilerShield.PLACEHOLDER}", color = CommunityGlass.Text, fontWeight = FontWeight.SemiBold)
                    Text("${verdict.reason} · Tap to reveal", color = CommunityGlass.TextMuted, fontSize = 13.sp)
                }
                else -> Column(bubble) {
                    Text(post.body.orEmpty(), color = CommunityGlass.Text)
                    if (post.spoiler.kind != "none") Text(SpoilerShield.label(post.spoiler), color = CommunityGlass.TextMuted, fontSize = 12.sp)
                }
            }
            if (post.pendingReview) Text("Waiting for moderator review", color = CommunityGlass.Warning, fontSize = 12.sp)
            if (post.tags.isNotEmpty()) Text(post.tags.joinToString("  ") { "#$it" }, color = CommunityGlass.IceBlue, fontSize = 12.sp)
            if (post.removed == null) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onReply) {
                        Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = null, tint = CommunityGlass.TextMuted, modifier = Modifier.size(18.dp))
                        Text(" Reply", color = CommunityGlass.TextMuted)
                    }
                    post.reactions.forEach { (reaction, count) ->
                        val on = reaction in post.mine
                        GlassPill("${REACTION_EMOJI[reaction] ?: reaction} $count", on) { onReact(reaction, !on) }
                    }
                    TextButton(onClick = { reacting = !reacting }) { Text(if (reacting) "Close" else "React", color = CommunityGlass.TextMuted) }
                }
                if (reacting) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        reactions.forEach { reaction ->
                            Text(
                                REACTION_EMOJI[reaction] ?: reaction,
                                fontSize = 22.sp,
                                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { reacting = false; onReact(reaction, true) }.padding(8.dp)
                                    .semantics { contentDescription = "React $reaction" },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Composer(
    room: RoomInfo,
    config: CommunityConfig,
    replyTo: Post?,
    replyPreview: String?,
    onCancelReply: () -> Unit,
    onSend: (String, List<String>, SpoilerScope?, (Boolean) -> Unit) -> Unit,
) {
    var text by remember(room.id) { mutableStateOf("") }
    var tags by remember(room.id) { mutableStateOf(setOf<String>()) }
    var spoiler by remember(room.id) { mutableStateOf<SpoilerScope?>(null) }
    var picking by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val story = room.kind == "story"
    val roomTags = config.tags[room.kind].orEmpty()
    Column(Modifier.fillMaxWidth().padding(8.dp).smokedGlass(RoundedCornerShape(20.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (replyTo != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Replying: ${replyPreview.orEmpty()}", color = CommunityGlass.TextMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = onCancelReply, modifier = Modifier.size(40.dp)) { Icon(Icons.Rounded.Close, contentDescription = "Cancel reply", tint = CommunityGlass.TextMuted) }
            }
        }
        if (roomTags.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                roomTags.forEach { tag ->
                    GlassPill("#$tag", tag in tags) { tags = if (tag in tags) tags - tag else if (tags.size < 3) tags + tag else tags }
                }
            }
        }
        if (story) {
            GlassPill(spoiler?.let { SpoilerShield.label(it) } ?: "Mark spoilers (required)", spoiler != null) { picking = true }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(config.limits.postChars) },
                placeholder = { Text("Message ${room.title}…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = glassFieldColors(),
                maxLines = 5,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            )
            val canSend = text.isNotBlank() && !sending && (!story || spoiler != null)
            IconButton(
                enabled = canSend,
                onClick = {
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
            ) { Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = if (canSend) CommunityGlass.IceBlue else CommunityGlass.TextMuted) }
        }
    }
    if (picking) {
        SpoilerScopePicker(room.mediaType, onDismiss = { picking = false }) { scope ->
            spoiler = scope
            picking = false
        }
    }
}

private fun isReading(mediaType: String?) = mediaType in setOf("manga", "manhwa", "manhua", "webtoon", "light_novel", "web_novel", "novel", "comic")

/** Where does this post's spoiler stop? Required in story rooms. */
@Composable
private fun SpoilerScopePicker(mediaType: String?, onDismiss: () -> Unit, onPick: (SpoilerScope) -> Unit) {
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
