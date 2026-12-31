package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mugiverse.community.model.ConversationSummary
import com.mugiverse.community.model.Friend
import com.mugiverse.community.state.CommunityController

/**
 * How the Friends page looks when it opens from the reading side (owner-approved pictures, Dec 30): glass over the book
 * being read, or the picked theme. The colors and the glass are the Library's own; this module can't see them, so the
 * app hands them in. Without one (opened from movies and shows) Friends looks the way it always did.
 */
interface FriendsSkin {
    /** The page's background. */
    @Composable
    fun page(): Modifier

    val light: Boolean
    val ink: Color
    val soft: Color
    val main: Color
    val onMain: Color
    /** The small red things: a new message, a number. */
    val mark: Color
    val line: Color

    fun glass(shape: Shape): Modifier
    /** The quieter glass of buttons that lie on glass already. */
    fun key(shape: Shape): Modifier
}

/** Words and buttons that lie on a picture: white, whatever the theme is. */
private class OnPicture(private val from: FriendsSkin) : FriendsSkin {
    @Composable
    override fun page(): Modifier = Modifier
    override val mark get() = from.mark
    override fun glass(shape: Shape): Modifier = from.glass(shape)
    override val light get() = false
    override val ink get() = Color.White
    override val soft get() = Color(0xD9FFFFFF)
    override val main get() = Color(0xFFF5F6F8)
    override val onMain get() = Color(0xFF141416)
    override val line get() = Color(0x26FFFFFF)
    override fun key(shape: Shape): Modifier = Modifier.clip(shape).background(Color(0x33FFFFFF)).border(1.dp, Color(0x40FFFFFF), shape)
}

internal val LocalFriendsSkin = staticCompositionLocalOf<FriendsSkin?> { null }

/** Dialogs and sheets bring their own dark background, so they keep their own colors. */
@Composable
internal fun OwnColors(content: @Composable () -> Unit) = CompositionLocalProvider(LocalFriendsSkin provides null, content = content)

internal val inkNow: Color @Composable get() = LocalFriendsSkin.current?.ink ?: CommunityGlass.Text
internal val softNow: Color @Composable get() = LocalFriendsSkin.current?.soft ?: FriendsLook.Muted

/** What just happened ("Request sent."), and what went wrong. */
internal val noteNow: Color @Composable get() = LocalFriendsSkin.current?.ink ?: FriendsLook.AccentSoft
internal val warnNow: Color @Composable get() = if (LocalFriendsSkin.current?.light == true) Color(0xFF8A3A00) else CommunityGlass.Warning

private val PanelShape = RoundedCornerShape(26.dp)
private val Pill = CommunityGlass.Pill

@Composable
internal fun Modifier.panelNow(old: Modifier): Modifier = this.then(LocalFriendsSkin.current?.glass(PanelShape) ?: old)

@Composable
internal fun SkinPanel(skin: FriendsSkin, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().then(skin.glass(PanelShape)).padding(vertical = 5.dp)) { content() }

@Composable
internal fun SkinTabs(skin: FriendsSkin, labels: List<String>, on: Int, badges: List<Int>, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).height(48.dp).then(skin.glass(Pill)).padding(4.dp)) {
        labels.forEachIndexed { i, label ->
            val here = i == on
            val n = badges.getOrElse(i) { 0 }
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(Pill).then(if (here) Modifier.background(skin.main) else Modifier)
                    .clickable(role = Role.Tab) { onSelect(i) }.semantics { selected = here; contentDescription = if (n > 0) "$label, $n new" else label },
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    label, style = TextStyle(color = if (here) skin.onMain else skin.soft, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                    maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 15.sp),
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = if (n > 0) 20.dp else 4.dp),
                )
                if (n > 0) Text(
                    if (n > 99) "99+" else "$n", color = if (skin.light) Color.White else Color(0xFF2A0508), fontSize = 10.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp).clip(CircleShape).background(skin.mark).widthIn(min = 15.dp).padding(horizontal = 3.dp),
                )
            }
        }
    }
}

/** "Your chats" with a glass button at the end. */
@Composable
internal fun SkinPart(skin: FriendsSkin, text: String, action: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 5.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = skin.ink, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f).semantics { heading() })
        if (action != null) SkinKey(skin, action, onAction)
    }
}

@Composable
internal fun SkinKey(skin: FriendsSkin, text: String, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).clip(Pill).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.height(36.dp).then(skin.key(Pill)).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(text, color = skin.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** Someone's own avatar: a ring around it and a green dot while they're here. */
@Composable
internal fun SkinFace(skin: FriendsSkin, avatar: String, size: Dp, online: Boolean, ring: Boolean = online) {
    Box(Modifier.size(size)) {
        Box(Modifier.fillMaxSize().then(if (ring) Modifier.border(2.dp, skin.ink, CircleShape) else Modifier), contentAlignment = Alignment.Center) { PresetAvatar(avatar, if (ring) size - 8.dp else size) }
        if (online) Box(Modifier.align(Alignment.BottomEnd).size(size * 0.26f).clip(CircleShape).background(if (skin.light) Color.White else Color(0xFF17151A)).padding(2.5.dp).clip(CircleShape).background(Color(0xFF3DD56D)))
    }
}

@Composable
internal fun RowScope.SkinWords(skin: FriendsSkin, name: String, line: String?, strong: Boolean = false, extra: String? = null) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(name, color = skin.ink, fontSize = 16.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (line != null) Text(line, color = if (strong) skin.ink else skin.soft, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = if (strong) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (extra != null) Text(extra, color = skin.soft, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A row in a panel. */
@Composable
internal fun SkinLine(onClick: (() -> Unit)?, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(start = 15.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp), content = content,
)

@Composable
internal fun SkinArrow(skin: FriendsSkin) = Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = skin.soft)

/** The glass square with a picture in it, at the start of a choice. */
@Composable
internal fun SkinTile(skin: FriendsSkin, icon: ImageVector, size: Dp = 44.dp) {
    Box(Modifier.size(size).then(skin.key(RoundedCornerShape(13.dp))), contentAlignment = Alignment.Center) { Icon(icon, null, tint = skin.ink, modifier = Modifier.size(size * 0.48f)) }
}

/** One choice: what it is, what it's for, and an arrow (or [end]). */
@Composable
internal fun SkinChoice(skin: FriendsSkin, icon: ImageVector, name: String, line: String?, onClick: () -> Unit, end: @Composable () -> Unit = { SkinArrow(skin) }, below: (@Composable () -> Unit)? = null) {
    SkinLine(onClick) {
        SkinTile(skin, icon)
        SkinWords(skin, name, line)
        end()
    }
    below?.invoke()
}

/** A round button at the end of a row. */
@Composable
internal fun SkinRound(skin: FriendsSkin, description: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = description, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(41.dp).then(skin.key(CircleShape)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.ChatBubble, contentDescription = description, tint = skin.ink, modifier = Modifier.size(18.dp)) }
    }
}

// ---------------------------------------------------------------- the four pages' own parts

/** Your friends' faces above the chats (who is here first), and New. */
@Composable
internal fun SkinFaces(skin: FriendsSkin, friends: List<Friend>, onFriend: (Friend) -> Unit, onNew: () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable
        fun Face(name: String, label: String, onClick: () -> Unit, face: @Composable () -> Unit) = Column(
            Modifier.width(72.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClickLabel = label, onClick = onClick).padding(vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            face()
            Text(name, color = skin.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        friends.sortedWith(compareByDescending<Friend> { it.activeRecently }.thenBy { it.handle.lowercase() }).forEach { f ->
            Face(f.handle, "Message ${f.handle}", { onFriend(f) }) { SkinFace(skin, f.avatar, 62.dp, f.activeRecently) }
        }
        Face("New", "New chat", onNew) {
            Box(Modifier.size(62.dp).then(skin.key(CircleShape)), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = skin.ink, modifier = Modifier.size(24.dp)) }
        }
    }
}

/** One chat in the panel; a new message lights its row. */
@Composable
internal fun SkinChat(skin: FriendsSkin, controller: CommunityController, c: ConversationSummary, title: String, line: String, fresh: Boolean, here: Boolean, online: Boolean, onClick: () -> Unit) {
    val lit = if (fresh || here) Modifier.padding(horizontal = 5.dp).then(skin.key(RoundedCornerShape(22.dp))) else Modifier.padding(horizontal = 5.dp).clip(RoundedCornerShape(22.dp))
    Row(
        lit.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(start = 10.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Box(Modifier.width(54.dp), contentAlignment = Alignment.Center) {
            val story = c.story
            when {
                c.kind == "dm" -> SkinFace(skin, c.with.firstOrNull()?.avatar ?: "avatar_01", 54.dp, online, ring = false)
                story != null -> Poster(controller, story.title, story.mediaKey, 40.dp, 57.dp)
                c.with.size > 1 -> Box(Modifier.size(54.dp)) {
                    PresetAvatar(c.with[0].avatar, 37.dp)
                    Box(Modifier.align(Alignment.BottomEnd)) { PresetAvatar(c.with[1].avatar, 37.dp) }
                }
                else -> SkinTile(skin, Icons.Rounded.Groups, 50.dp)
            }
        }
        SkinWords(skin, title, line, strong = fresh)
        if (fresh) Box(Modifier.padding(end = 8.dp).size(11.dp).clip(CircleShape).background(skin.mark)) else SkinArrow(skin)
    }
}

/** A title's picture from its web address, looked up when it isn't known. */
@Composable
private fun artOf(controller: CommunityController, mediaKey: String?, url: String?): String? {
    val found by produceState(url, mediaKey, url) {
        if (url == null && mediaKey != null) value = runCatching { controller.publicTitle(mediaKey)?.artworkUrl }.getOrNull()
    }
    return found
}

/** A big card with a title's own picture in it; plain glass while there is none. */
@Composable
internal fun SkinPictureCard(skin: FriendsSkin, controller: CommunityController, mediaKey: String?, url: String?, tall: Dp, onClick: (() -> Unit)? = null, content: @Composable BoxScope.(FriendsSkin) -> Unit) {
    val art = artOf(controller, mediaKey, url)
    val on = if (art != null) OnPicture(skin) else skin
    Box(
        Modifier.fillMaxWidth().then(skin.glass(PanelShape)).then(if (art != null) Modifier.heightIn(min = tall) else Modifier)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        contentAlignment = Alignment.BottomStart,
    ) {
        if (art != null) {
            LocalArtwork.current(art, Modifier.matchParentSize())
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color(0x33000000), 0.35f to Color(0x40000000), 0.65f to Color(0xB3000000), 1f to Color(0xE6000000))))
        }
        CompositionLocalProvider(LocalFriendsSkin provides on) { content(on) }
    }
}

/** A friend to tap for the party. */
@Composable
internal fun SkinPick(skin: FriendsSkin, name: String, on: Boolean, face: @Composable () -> Unit, check: @Composable () -> Unit) {
    Box {
        face()
        if (on) Box(Modifier.align(Alignment.TopEnd).offset(3.dp, (-3).dp).size(22.dp).clip(CircleShape).background(skin.main), contentAlignment = Alignment.Center) { check() }
    }
    Text(name, color = if (on) skin.ink else skin.soft, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
