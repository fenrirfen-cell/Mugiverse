package com.mugiverse.community.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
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

    /**
     * "Share with friends" / "Discuss with friends" from a title page on Cinema or Library (any
     * story, including original web novels). Metadata only; never from the Secret Library.
     */
    data class ShareTitle(
        val story: com.mugiverse.community.model.StoryIdentity,
        val mediaType: String? = null,
        /** "reading": opens straight on starting Reading Together for this story (the book page's "Read together"). */
        val startWith: String? = null,
    ) : CommunityEntry

    /** "Send my extensions": to Friends chats, as a link through any chat app, or as a QR code. */
    data object ShareExtensions : CommunityEntry

    /** A party you just joined (Join on the island's invite): opens straight on the party. */
    data class OpenParty(val partyId: String, val chat: Boolean = false) : CommunityEntry

    /** Back from the player: the same chat or page as before it opened. [at] makes every return count. */
    data class Resume(val at: Long) : CommunityEntry

    /** One chat, from its notification. Back goes to the list. [at]: tapping another notification opens it again. */
    data class OpenChat(val chatId: String, val at: Long = 0) : CommunityEntry
}

internal sealed interface Screen {
    data object Home : Screen
    data class Room(val room: RoomInfo) : Screen
    data class OpenStory(val mediaKey: String, val mediaType: String, val title: String) : Screen
    data object Account : Screen
    data object Privacy : Screen
    data object Moderation : Screen
    data class Party(val partyId: String, val code: String? = null) : Screen
    /** A party's chat, straight from the player. */
    data class PartyChat(val partyId: String) : Screen
    data class StartParty(val entry: CommunityEntry.StartWatchParty) : Screen
    data class Conversation(val id: String) : Screen
    data class ConversationDetails(val id: String) : Screen
    data class ShareTitle(val story: com.mugiverse.community.model.StoryIdentity, val mediaType: String?, val startWith: String? = null) : Screen
    data object ShareExtensions : Screen
}

/** The phone's Back gesture, given by the app: (enabled, what Back does). Used by the screen stack and by open menus. */
internal val LocalPhoneBack = androidx.compose.runtime.staticCompositionLocalOf<@Composable (Boolean, () -> Unit) -> Unit> { { _, _ -> } }

/**
 * The whole Community UI. The app shows this full-screen from its entry points; [onExit] returns
 * to wherever the user came from (the existing back route). Uses no island or compass of its own.
 */
@Composable
fun CommunityRoot(
    controller: CommunityController,
    entry: CommunityEntry,
    onExit: () -> Unit,
    phoneBack: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> },
    artwork: @Composable (String, Modifier) -> Unit = { _, _ -> },
    /** The Library's bar, when Friends was opened from there: shown on the first page, where it's the way back. */
    bar: (@Composable () -> Unit)? = null,
    /** The Library's glass look for the first page, when Friends was opened from there. */
    skin: FriendsSkin? = null,
) {
    val state by controller.state.collectAsState()
    val stack = remember(entry) {
        mutableStateListOf<Screen>(
            when (entry) {
                CommunityEntry.Home -> Screen.Home
                is CommunityEntry.StoryRoom -> Screen.OpenStory(entry.mediaKey, entry.mediaType, entry.title)
                is CommunityEntry.StartWatchParty -> Screen.StartParty(entry)
                is CommunityEntry.ShareTitle -> Screen.ShareTitle(entry.story, entry.mediaType, entry.startWith)
                CommunityEntry.ShareExtensions -> Screen.ShareExtensions
                is CommunityEntry.OpenParty -> if (entry.chat) Screen.PartyChat(entry.partyId) else Screen.Party(entry.partyId)
                is CommunityEntry.OpenChat, is CommunityEntry.Resume -> Screen.Home
            },
        ).also { list ->
            val kept = controller.keptScreens.filterIsInstance<Screen>()
            if (entry is CommunityEntry.Resume && kept.isNotEmpty()) { list.clear(); list.addAll(kept) }
        }.also { if (entry is CommunityEntry.OpenChat) it.add(Screen.Conversation(entry.chatId)) }
    }
    LaunchedEffect(Unit) { controller.start() }
    androidx.compose.runtime.DisposableEffect(stack) { onDispose { controller.keptScreens = stack.toList() } }
    val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) else onExit() }
    val open: (Screen) -> Unit = { stack.add(it) }

    // Back steps out of a chat to the list first; only Back on the first screen closes Friends (the app handles that one).
    phoneBack(stack.size > 1, back)
    // Home keeps its tab (Chats, Friends, Watch Party) while a chat is open
    val saved = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    CompositionLocalProvider(LocalPhoneBack provides phoneBack, LocalArtwork provides artwork) { Box(Modifier.fillMaxSize().friendsPage()) {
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
                    val top = stack.last()
                    // Home and the chats draw behind the status bar themselves; the other screens start below it
                    val ownsBars = top == Screen.Home || top == Screen.Privacy || top is Screen.Conversation || top is Screen.Room
                    Box(if (ownsBars) Modifier.fillMaxSize() else Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) { when (top) {
                        // MugiVerse Friends (private-only): Friends replaces public Community.
                        Screen.Home -> saved.SaveableStateProvider("home") {
                            if (s.config.privateOnly) CompositionLocalProvider(LocalFriendsSkin provides skin) { FriendsHome(controller, s.me, s.config, open, back, bar) } else HomeScreen(controller, s.me, s.config, open, back)
                        }
                        is Screen.Room -> RoomScreen(controller, top.room, s.me, s.config, open, back)
                        // Public story rooms are off: "Discuss with friends" opens sharing instead.
                        is Screen.OpenStory -> if (s.config.privateOnly) {
                            ShareTitleScreen(controller, com.mugiverse.community.model.StoryIdentity(format = top.mediaType, title = top.title, mediaKey = top.mediaKey), top.mediaType, open, back)
                        } else {
                            OpenStoryRoom(controller, top, onOpened = { room -> stack[stack.lastIndex] = Screen.Room(room) }, back = back)
                        }
                        is Screen.Conversation -> ConversationScreen(controller, top.id, s.me, s.config, open, back)
                        is Screen.ConversationDetails -> ConversationDetails(controller, top.id, s.me, open, back, onGone = {
                            // Leaving or deleting: back past the chat itself.
                            controller.chats.remove(top.id)
                            while (stack.size > 1 && (stack.last() is Screen.ConversationDetails || stack.last() is Screen.Conversation)) stack.removeAt(stack.lastIndex)
                        })
                        is Screen.ShareTitle -> ShareTitleScreen(controller, top.story, top.mediaType, open, back, top.startWith)
                        Screen.ShareExtensions -> ShareExtensionsScreen(controller, back)
                        Screen.Account -> AccountScreen(controller, s.me, s.config, open, back)
                        Screen.Privacy -> PrivacyScreen(controller, s.me, back)
                        Screen.Moderation -> ModerationCenter(controller, s.me, back)
                        is Screen.Party -> WatchPartyScreen(controller, top.partyId, top.code, s.me, open, back)
                        is Screen.PartyChat -> {
                            LaunchedEffect(top) {
                                val room = runCatching { controller.call { it.room("party:" + top.partyId) } }.getOrNull()
                                stack[stack.lastIndex] = if (room != null) Screen.Room(room) else Screen.Party(top.partyId)
                            }
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = FriendsLook.Accent) }
                        }
                        is Screen.StartParty -> StartPartyScreen(controller, top.entry, s.me, onStarted = { id, code -> stack[stack.lastIndex] = Screen.Party(id, code) }, back = back)
                    } }
                }
            }
        }
    } }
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
