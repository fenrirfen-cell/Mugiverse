package com.nuvio.app.friends

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * MugiVerse Friends (private beta) as seen from the shared app code. The Android app plugs the `:community` module in
 * through [FriendsBridge.hook]; when it's null (other platforms, or no server configured) nothing here does anything.
 *
 * Only public facts cross this line: a public catalog id, season / episode, and playback position. Each person plays
 * with their own source, audio and subtitles; source details are checked on the device and never leave it.
 */
object FriendsBridge {
    /**
     * Set by the Android app when Friends starts. Kept as Compose state: when Friends is switched on while the app
     * is open, the hook arrives after the screens have drawn, and they must redraw (the Friends layer included,
     * or the Together button and the Settings row would do nothing until the app was restarted).
     */
    private val hookState = androidx.compose.runtime.mutableStateOf<FriendsWatchHook?>(null)
    var hook: FriendsWatchHook?
        get() = hookState.value
        set(v) { hookState.value = v }

    /**
     * Friends is on: this build knows the Friends server and you switched it on under Settings › Advanced › Experimental
     * (owner decision, Dec 18: shipped in the normal app through the updater, off until you turn it on).
     */
    val available: Boolean get() = FriendsConfig.SERVER_URL.isNotBlank() && hook != null && FriendsSwitch.enabled.value

    /** The party chat is open: the player may also be held upright (it's locked sideways otherwise). */
    var mayTurn by androidx.compose.runtime.mutableStateOf(false)

    /** You're talking into the mic: it takes the sound for a moment, and the show must not stop for that. */
    @kotlin.concurrent.Volatile
    var listening = false

    /** Opens Friends at a starting point (set by the Android app; the shared UI only calls it). */
    var open: ((FriendsEntry) -> Unit)? = null

    /** The Friends screen asked the app to play a title for a Watch Together party. */
    val pendingWatch = MutableStateFlow<FriendsWatchRequest?>(null)

    /** You're joining a party: your source is picked by itself for this title / episode. */
    @kotlin.concurrent.Volatile var partyJoin: PartyJoin? = null

    /** My best / Same as my friend, in the party's panel; null when there is nothing to choose. */
    val picture = MutableStateFlow<PartyPicture?>(null)
    var choosePicture: ((same: Boolean) -> Unit)? = null

    /** New things in Friends (friend requests + unread chats + party invitations): the Profile dot and the Friends row. */
    val badge = MutableStateFlow(FriendsBadge())

    /** A new party invitation shown on the Cinema island for a few seconds (null = the island shows its tabs). */
    val islandInvite = MutableStateFlow<FriendsInvite?>(null)

    /** "Join" on a notification: once the app is ready, straight to your own video for that party. */
    val pendingJoin = MutableStateFlow<FriendsInvite?>(null)

    /** Where leaving the party's player brings you: the chat or page in Friends you came from. */
    @kotlin.concurrent.Volatile var afterPlayer: FriendsEntry? = null

    /** The player closed. [party]: what played there was the party's. */
    fun playerLeft(party: Boolean) {
        val back = afterPlayer ?: return
        afterPlayer = null
        if (party) open?.invoke(back)
    }

    /** "Pick a show" while sharing: straight to Watch's own home (set by the app's main screen). */
    var goWatch: (() -> Unit)? = null

    /** Accepts an invitation and opens its party (set by the Android app). */
    var join: ((FriendsInvite) -> Unit)? = null

    // ---------------------------------------------------------------- reading with friends + "Send my extensions"

    /** Friends asked from outside Cinema (the Library's book page): shown as soon as Cinema is up. */
    val pendingOpen = MutableStateFlow<FriendsEntry?>(null)

    /** Past the profile chooser: Friends never opens over it (a notification can start the app there). */
    val appShowing = MutableStateFlow(true)

    /** That request came from the Library: Back from Friends goes back there. */
    var openedFromLibrary: Boolean = false
    var returnToLibrary: (() -> Unit)? = null

    /**
     * The Library's own bar for the Friends page (Friends is one of its buttons). Its argument closes Friends: true =
     * right now, false = once the Library covers it.
     */
    var libraryBar: (@androidx.compose.runtime.Composable ((Boolean) -> Unit) -> Unit)? = null
    /** Only the Modern look has that bar. */
    var libraryBarOn: () -> Boolean = { false }
    /** The Library's glass look (its colors and the page behind), for Friends opened from there. */
    var libraryLook: FriendsLibraryLook? = null

    /** A book from a chat: your own Library search for it (your book opens directly when you have it). */
    var findBook: ((String) -> Unit)? = null

    /** This phone's extension list, packed (repository addresses and plugin names only). Set by the Android app. */
    var extensionsPack: (suspend () -> String?)? = null
    var describeExtensions: ((String) -> String?)? = null
    /** Adds a friend's list after you said yes; returns what happened, for a short message. */
    var applyExtensions: (suspend (String) -> String)? = null

    /** A link or chat card asked to add a friend's extensions: Friends asks first ("They run on your phone"). */
    val pendingImport = MutableStateFlow<Pair<String, String>?>(null)

    const val LINK_HOST = "mugiverse-friends.pages.dev"

    /** The link anyone can open: the list rides after "#", so the website never receives it. */
    fun extensionsLink(pack: String): String = "https://$LINK_HOST/x#$pack"

    /** An incoming link: true when it was an extensions link (the "add these?" question is then shown). */
    fun handleLink(url: String): Boolean {
        val u = url.trim()
        val pack = when {
            u.startsWith("https://$LINK_HOST/x") -> u.substringAfter('#', "")
            u.startsWith("mugiverse://extensions") -> u.substringAfter("d=", "").substringBefore('&')
            else -> return false
        }
        if (pack.isNotBlank() && Regex("^[A-Za-z0-9_-]{16,12000}$").matches(pack)) pendingImport.value = pack to "a link"
        return true
    }
}

/** What Friends borrows from the Library's look; the app fills it in, since neither side can see the other's code. */
interface FriendsLibraryLook {
    /** Off while the Library itself doesn't use it. */
    @Composable
    fun on(): Boolean

    /** The page's background. */
    @Composable
    fun page(): Modifier

    val light: Boolean
    val ink: androidx.compose.ui.graphics.Color
    val soft: androidx.compose.ui.graphics.Color
    val main: androidx.compose.ui.graphics.Color
    val onMain: androidx.compose.ui.graphics.Color
    val mark: androidx.compose.ui.graphics.Color
    val line: androidx.compose.ui.graphics.Color

    fun glass(shape: androidx.compose.ui.graphics.Shape): Modifier
    fun key(shape: androidx.compose.ui.graphics.Shape): Modifier
}

data class FriendsBadge(val requests: Int = 0, val chats: Int = 0, val invites: Int = 0) {
    val total: Int get() = requests + chats + invites

    /** You read something: what's left counts as known, but nothing you haven't been told about does. */
    fun atMost(o: FriendsBadge) = FriendsBadge(minOf(requests, o.requests), minOf(chats, o.chats), minOf(invites, o.invites))

    /** Only what grew since [seen]: reading one chat while another one waits isn't news. */
    fun newSince(seen: FriendsBadge) = FriendsBadge(
        requests = (requests - seen.requests).coerceAtLeast(0),
        chats = (chats - seen.chats).coerceAtLeast(0),
        invites = (invites - seen.invites).coerceAtLeast(0),
    )

    /** The phone notification: counts only, never a name, a title or a message. [chats] counts chats, not messages. */
    val notificationText: String
        get() = listOfNotNull(
            chats.takeIf { it > 0 }?.let { if (it == 1) "New message" else "New messages in $it chats" },
            requests.takeIf { it > 0 }?.let { if (it == 1) "New friend request" else "$it friend requests" },
            invites.takeIf { it > 0 }?.let { if (it == 1) "Watch Party invitation" else "$it Watch Party invitations" },
        ).joinToString(" · ")

    /** "1 invite · 2 new messages" (empty when nothing is new). */
    val summary: String
        get() = listOfNotNull(
            invites.takeIf { it > 0 }?.let { if (it == 1) "1 invite" else "$it invites" },
            requests.takeIf { it > 0 }?.let { if (it == 1) "1 friend request" else "$it friend requests" },
            chats.takeIf { it > 0 }?.let { if (it == 1) "1 new message" else "$it new messages" },
        ).joinToString(" · ")
}

/** One thing waiting for you, while the app is open: a chat with something unread (again new with every message) or an invitation. */
data class FriendsWaiting(val key: String, val at: Long) {
    val mark: String get() = "$key@$at"

    companion object {
        /** What you haven't been told about: not in [told], and newer than the last notification while the app was closed. */
        fun news(items: List<FriendsWaiting>, told: Set<String>, toldAt: Long): List<FriendsWaiting> = items.filter { it.mark !in told && it.at > toldAt }
    }
}

/** Public facts only: who invited you and to which title. */
data class FriendsInvite(val partyId: String, val hostName: String, val title: String)

sealed interface FriendsEntry {
    data object Home : FriendsEntry
    data class Party(val partyId: String, val chat: Boolean = false) : FriendsEntry
    /** Friends as it was before the player opened. */
    data class Resume(val at: Long) : FriendsEntry
    /** One chat, from its notification; [at] makes every tap count. */
    data class Chat(val chatId: String, val at: Long) : FriendsEntry
    /** A book from the Library's book page: share it, or [readTogether] to start Reading Together. */
    data class ShareBook(val format: String, val title: String, val author: String?, val readTogether: Boolean) : FriendsEntry
    data object ShareExtensions : FriendsEntry
    data class WatchTogether(val mediaKey: String, val mediaType: String, val title: String, val season: Int?, val episode: Int?) : FriendsEntry
}

/** "Play this for the party": opens the person's own source picker for the title / episode. */
data class FriendsWatchRequest(val mediaKey: String, val mediaType: String, val title: String, val season: Int?, val episode: Int?)

/** What the player screen gives Watch Together: its state and controls. */
interface FriendsPlayer {
    fun positionMs(): Long
    fun isPlaying(): Boolean
    fun isLoading(): Boolean
    fun durationMs(): Long
    fun speed(): Float
    /** Opaque local key of the exact stream playing now (never sent). */
    fun sourceKey(): String?
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun setSpeed(rate: Float)
    /** Listens along with the sound: position (ms), one channel, how many, the rate. null = stop. */
    fun listen(ear: ((Double, FloatArray, Int, Int) -> Unit)?) {}
    /** "1080p" and so on, when the source says so. */
    fun quality(): String?
    /** What tells this exact file from another copy, and its release (see [PartyCopy]); only scrambled marks are ever sent. */
    fun copyFacts(): List<String> = emptyList()
    fun copyFamily(): String? = null
}

/** Your share as the rest of the app sees it; false where there's no Friends. */
@Composable
fun friendsSharing(): Boolean {
    val hook = FriendsBridge.hook ?: return false
    return hook.sharing.collectAsState().value
}

/** Facts about the stream playing now, checked on the device by Friends' source rules (never sent). */
data class FriendsSourceFacts(
    /** plugin, torrent, local, download, custom, playlist, cloud, server, unknown */
    val kind: String,
    val providerAdult: Boolean?,
    /** "tmdb:movie:603", "tmdb:tv:1399", "imdb:tt…", "anilist:21"… ; null = no public id */
    val catalogId: String?,
    val catalogAdult: Boolean?,
    val requestedHost: String?,
    val resolvedHost: String?,
    val resolvedPath: String?,
    val debridResolved: Boolean,
    val personalLibrary: Boolean,
    val externalPlayer: Boolean = false,
)

interface FriendsWatchHook {
    /** True while this person is in a Watch Together party. */
    val inParty: StateFlow<Boolean>

    /** You may invite people to watch along: signed in to Friends. */
    val mayInvite: StateFlow<Boolean>
    /** You're in someone else's party (perhaps one you joined earlier and never left). */
    val guest: StateFlow<Boolean>
    /** Someone else in the party has their player open right now. */
    val company: StateFlow<Boolean>

    /** The card behind the friends button. Inviting starts a party for [title] right where your video is. */
    @Composable
    fun InviteCard(modifier: Modifier, title: FriendsWatchRequest, positionMs: Long, onClose: () -> Unit)

    /** The party's title / episode is the one this player is playing (public id + episode). */
    fun matches(catalogId: String?, season: Int?, episode: Int?): Boolean

    /** The party's episode now (season, episode); changes when the host goes on. */
    val episode: StateFlow<Pair<Int, Int>?>

    /** The host's player went on to another episode of the same show: the party goes along. Does nothing for others. */
    fun hostWentTo(season: Int, episode: Int)

    /** The host's episode is ending and [next] (season, episode) comes after it; null = not anymore. Only the host's counts. */
    fun upNext(next: Pair<Int, Int>?)

    /** The player opened (or closed: null) for the party, with the checked source. */
    fun attach(player: FriendsPlayer?, source: FriendsSourceFacts?)

    /** Another stream, quality, mirror or episode: re-check before syncing again. */
    fun sourceChanged(source: FriendsSourceFacts)

    /** The person used the player's own controls. */
    fun onLocalPlay(positionMs: Long)
    fun onLocalPause(positionMs: Long)
    fun onLocalSeek(positionMs: Long)

    /** What's playing, for the friends you share it with (Friends › Privacy). True when someone may see it. */
    suspend fun nowWatching(mediaKey: String, mediaType: String, title: String): Boolean
    fun stoppedWatching()

    /** This person's video against the host's length: "same", "different" or "unknown". */
    fun versionMatch(): String

    /** "Joining …" while your source is found (see [PartyJoin]). */
    @Composable
    fun JoinScreen(join: PartyJoin, step: PartyJoinView, artwork: @Composable (Modifier) -> Unit, onClose: () -> Unit, onPickMyself: () -> Unit)

    /** The party's bar over the video; it comes and goes with the player's own controls. */
    @Composable
    fun Overlay(modifier: Modifier, controlsVisible: Boolean, onTalk: (FriendsTalk, Float) -> Unit, onLeave: () -> Unit)

    /** You're closing the player you watched the party's show in. */
    fun leavingShow()

    /** You're sharing the shows you play with a friend. */
    val sharing: StateFlow<Boolean>

    /** Over your player while you share: who watches, the chat, Stop. */
    @Composable
    fun ShareOverlay(modifier: Modifier, controlsVisible: Boolean, onTalk: (FriendsTalk, Float) -> Unit)

    /** At the top of Watch while you share and nothing plays. */
    @Composable
    fun ShareBar(modifier: Modifier)

    /** "Share screen" on a title page: pick who, then [onPlay]. */
    @Composable
    fun ShareSheet(title: FriendsWatchRequest, onDismiss: () -> Unit, onPlay: () -> Unit)
}

/** What chatting over the video needs: nothing, the side, the mic (the show goes quiet), the bottom corners, the keyboard, or a chat next to it. */
enum class FriendsTalk { None, Side, Listening, Keys, Keyboard, ChatBeside, ChatBelow }

/** Settings › Advanced › Experimental › Friends. Off by default; while off, Friends makes no network calls at all. */
/** Personal Audio, timing test: opens its plain test page (set by the Android app; null = not on this device). */
object PersonalAudioTest {
    var open: (() -> Unit)? = null
}

object FriendsSwitch {
    /** This build can have Friends (it knows the server). */
    val supported: Boolean get() = FriendsConfig.SERVER_URL.isNotBlank()
    val enabled = MutableStateFlow(false)
    /** Saves the choice and starts / stops Friends (set by the Android app). */
    var onChange: ((Boolean) -> Unit)? = null

    fun set(on: Boolean) {
        enabled.value = on
        onChange?.invoke(on)
    }
}
