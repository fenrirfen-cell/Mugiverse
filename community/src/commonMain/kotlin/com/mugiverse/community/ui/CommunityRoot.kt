package com.mugiverse.community.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mugiverse.community.model.RoomInfo
import com.mugiverse.community.state.CommunityController
import com.mugiverse.community.state.CommunityState

/** Where Community can be opened from (Profile, a title's details page, or Atlas). */
sealed interface CommunityEntry {
    data object Home : CommunityEntry
    /** Story Room for one public title (from title details or Atlas). */
    data class StoryRoom(val mediaKey: String, val mediaType: String, val title: String) : CommunityEntry

    /** "Watch together" from a public title's details (never from the Secret Library or local files). */
    data class StartWatchParty(val mediaKey: String, val mediaType: String, val title: String, val season: Int? = null, val episode: Int? = null) : CommunityEntry
}

internal sealed interface Screen {
    data object Home : Screen
    data class Room(val room: RoomInfo) : Screen
    data class OpenStory(val mediaKey: String, val mediaType: String, val title: String) : Screen
    data object Account : Screen
    data object Moderation : Screen
    data class Party(val partyId: String, val code: String? = null) : Screen
    data class StartParty(val entry: CommunityEntry.StartWatchParty) : Screen
}

/**
 * The whole Community UI. The app shows this full-screen from its entry points; [onExit] returns
 * to wherever the user came from (the existing back route). Uses no island or compass of its own.
 */
@Composable
fun CommunityRoot(controller: CommunityController, entry: CommunityEntry, onExit: () -> Unit) {
    val state by controller.state.collectAsState()
    val stack = remember(entry) {
        mutableStateListOf<Screen>(
            when (entry) {
                CommunityEntry.Home -> Screen.Home
                is CommunityEntry.StoryRoom -> Screen.OpenStory(entry.mediaKey, entry.mediaType, entry.title)
                is CommunityEntry.StartWatchParty -> Screen.StartParty(entry)
            },
        )
    }
    LaunchedEffect(Unit) { controller.start() }
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) else onExit() }
    val open: (Screen) -> Unit = { stack.add(it) }

    Box(Modifier.fillMaxSize().background(CommunityGlass.Background)) {
        when (val s = state) {
            is CommunityState.Hidden -> Message(
                if (s.privateContext) "Community is hidden while private content is open." else "Community isn't available right now.",
                onExit,
            )
            CommunityState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = CommunityGlass.IceBlue) }
            CommunityState.Paused -> Message("Community is paused by the moderators for now. The rest of MugiVerse works as usual.", onExit)
            is CommunityState.Resting -> Message(s.message, onExit, retry = { controller.refresh() })
            is CommunityState.SignedOut -> Onboarding(controller, s.config, onExit)
            is CommunityState.Ready -> {
                val phrase by controller.pendingRecoveryPhrase.collectAsState()
                val p = phrase
                if (p != null) {
                    RecoveryPhraseScreen(p) { controller.recoveryPhraseSaved() }
                } else {
                    when (val top = stack.last()) {
                        Screen.Home -> HomeScreen(controller, s.me, s.config, open, back)
                        is Screen.Room -> RoomScreen(controller, top.room, s.me, s.config, open, back)
                        is Screen.OpenStory -> OpenStoryRoom(controller, top, onOpened = { room -> stack[stack.lastIndex] = Screen.Room(room) }, back = back)
                        Screen.Account -> AccountScreen(controller, s.me, s.config, open, back)
                        Screen.Moderation -> ModerationCenter(controller, s.me, back)
                        is Screen.Party -> WatchPartyScreen(controller, top.partyId, top.code, s.me, open, back)
                        is Screen.StartParty -> StartPartyScreen(controller, top.entry, s.me, onStarted = { id, code -> stack[stack.lastIndex] = Screen.Party(id, code) }, back = back)
                    }
                }
            }
        }
    }
}

@Composable
internal fun Message(text: String, onExit: () -> Unit, retry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, color = CommunityGlass.Text, textAlign = TextAlign.Center)
        if (retry != null) {
            GlassButton("Try again", Modifier.padding(top = 20.dp), onClick = retry)
        }
        GlassButton("Back", Modifier.padding(top = 12.dp), onClick = onExit)
    }
}
