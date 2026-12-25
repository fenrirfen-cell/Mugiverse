package com.nuvio.app.features.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.rounded.PeopleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.ui.PlatformBackHandler
import com.nuvio.app.friends.FriendsBridge
import com.nuvio.app.friends.FriendsWatchRequest

/**
 * MugiVerse's own buttons at the start of the player's top row (owner-approved mockup, Dec 25): friends ("Watch this
 * together") and the timer, which used to float where the friends bar is.
 */
internal class PlayerTopExtra(val icon: ImageVector, val label: String, val text: String? = null, val on: Boolean = false, val onClick: () -> Unit)

internal val LocalPlayerTopExtras = compositionLocalOf<List<PlayerTopExtra>> { emptyList() }

/** Drawn the same in every version of the player's controls; [size] and [glass] match the buttons next to it. */
@Composable
internal fun PlayerTopExtras(size: Dp, glass: Color = Color.Transparent) {
    LocalPlayerTopExtras.current.forEach { extra ->
        Row(
            Modifier.height(size).widthIn(min = size).clip(CircleShape).background(if (extra.on) Color(0xFF19F4FF) else glass)
                .clickable(role = Role.Button, onClickLabel = extra.label, onClick = extra.onClick)
                .semantics { contentDescription = extra.label + (extra.text?.let { ", $it" } ?: "") }
                .padding(horizontal = if (extra.text != null) 12.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            val color = if (extra.on) Color(0xFF03203A) else Color.White
            Icon(extra.icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
            extra.text?.let { Text(it, color = color, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, style = TextStyle(fontFeatureSettings = "tnum")) }
        }
    }
}

@Composable
internal fun PlayerScreenRuntime.playerTopExtras(): List<PlayerTopExtra> {
    val timer = com.nuvio.app.mugi.timer.mugiTimerText()
    val friends = friendsInviteTitle()
    return listOfNotNull(
        friends?.let {
            PlayerTopExtra(Icons.Rounded.PeopleOutline, "Watch this together", on = friendsInviteOpen) {
                timerPanel.value = false
                friendsInviteOpen = !friendsInviteOpen
                controlsActivityTick += 1
            }
        },
        if (!com.nuvio.app.mugi.timer.MugiTimerBridge.available) null
        else PlayerTopExtra(Icons.Outlined.Timer, "Timer", text = timer, on = timerPanel.value) {
            friendsInviteOpen = false
            timerPanel.value = !timerPanel.value
            controlsActivityTick += 1
        },
    )
}

/** What's on now, when a friend can watch it too: a public title (never an adult one) you may invite people for. */
@Composable
private fun PlayerScreenRuntime.friendsInviteTitle(): FriendsWatchRequest? {
    val hook = FriendsBridge.hook ?: return null
    if (!FriendsBridge.available) return null
    val may by hook.mayInvite.collectAsState()
    val (key, type, name) = friendsPublic ?: return null
    val guest by hook.guest.collectAsState()
    // the host does the inviting for what you watch together; anything else you watch is yours to share
    if (!may || guest && friendsMatches) return null
    val season = activeSeasonNumber.takeIf { type != "movie" }
    val episode = activeEpisodeNumber.takeIf { type != "movie" }
    if (type != "movie" && (season == null || episode == null)) return null
    return FriendsWatchRequest(key, type, name, season, episode)
}

/** The card behind the friends button; the show goes on under it. */
@Composable
internal fun BoxScope.RenderFriendsInvite(runtime: PlayerScreenRuntime) {
    if (!runtime.friendsInviteOpen) return
    val title = runtime.friendsInviteTitle() ?: return
    PlatformBackHandler(enabled = true) { runtime.friendsInviteOpen = false }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { runtime.friendsInviteOpen = false } })
    FriendsBridge.hook?.InviteCard(
        Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 66.dp, end = 16.dp, start = 16.dp, bottom = 8.dp),
        title, runtime.playbackSnapshot.positionMs,
    ) { runtime.friendsInviteOpen = false }
}
