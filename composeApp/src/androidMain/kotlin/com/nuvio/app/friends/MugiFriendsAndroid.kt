package com.nuvio.app.friends

import android.app.Activity
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.mugiverse.community.ui.CommunityEntry
import com.mugiverse.community.ui.CommunityRoot
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mugiverse.community.CommunityHost
import com.mugiverse.community.ConfirmedProgress
import com.mugiverse.community.LocalStore
import com.mugiverse.community.PublicTitle
import com.mugiverse.community.keys.AndroidCommunityKeysFactory
import com.mugiverse.community.model.PartyEpisode
import com.mugiverse.community.party.CheckedSource
import com.mugiverse.community.party.PlayerCommand
import com.mugiverse.community.party.PlayerSnapshot
import com.mugiverse.community.party.SourceEligibility
import com.mugiverse.community.party.SourceFacts
import com.mugiverse.community.party.SourceKind
import com.mugiverse.community.ui.ShareHostOverlay
import com.mugiverse.community.ui.WatchPartyOverlay
import com.mugiverse.community.party.WatchPartyPlayer
import com.mugiverse.community.state.CommunityController
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * MugiVerse Friends on Android (private beta). Installed only when this build was made with a Friends server
 * (MUGI_FRIENDS_SERVER_URL); otherwise nothing here runs and no network call is made.
 */
object MugiFriendsAndroid {
    private var activityRef: WeakReference<Activity>? = null
    lateinit var controller: CommunityController
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** The title (public id) and episode the current party plays: set when a party asks the app to play. */
    internal val partyMedia = MutableStateFlow<Pair<String, PartyEpisode?>?>(null)

    fun install(activity: Activity) {
        activityRef = WeakReference(activity)
        if (FriendsConfig.SERVER_URL.isBlank() || FriendsBridge.hook != null) return
        // Experimental and off by default: nothing starts (no network) until it's switched on
        if (!FriendsSwitch.enabled.value) return
        val host = MugiCommunityHost(activity.applicationContext) { activityRef?.get() }
        controller = CommunityController(host, AndroidCommunityKeysFactory { activityRef?.get() }, HttpClient(OkHttp), scope)
        controller.screenShare = com.mugiverse.community.share.AndroidScreenShare(activity.applicationContext, controller, { activityRef?.get() }, com.nuvio.app.R.drawable.ic_notification_small)
        controller.start()
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onStart(owner: androidx.lifecycle.LifecycleOwner) { controller.appOnScreen(); lookNow.trySend(Unit) }
            override fun onStop(owner: androidx.lifecycle.LifecycleOwner) = MugiFriendsNews.soon(activity.applicationContext)
        })
        FriendsBridge.hook = MugiWatchHook(controller, scope)
        FriendsBridge.join = ::joinInvite
        watchForNews(activity.applicationContext)
        watchForJoins()
    }

    private val lookNow = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    /**
     * The Profile dot, the Friends row's counts and the island invite. Asks the server for counts and invitations
     * every 15 s while the app is on screen and you're signed in to Friends, and right away when you open the app.
     * What's new also becomes a normal notification ([MugiFriendsNews.whileOpen]).
     */
    private fun watchForNews(context: Context) {
        scope.launch { controller.state.collect { if (it is com.mugiverse.community.state.CommunityState.Ready) lookNow.trySend(Unit) } }
        val seen = context.getSharedPreferences("mugi_friends_seen", Context.MODE_PRIVATE)
        // reading a chat recounts right away: the next message in it is news again, also for the background check
        scope.launch {
            controller.unread.drop(1).collect { u ->
                if (controller.state.value !is com.mugiverse.community.state.CommunityState.Ready) return@collect
                FriendsBridge.badge.value = FriendsBridge.badge.value.copy(requests = u.requests, chats = u.chats)
                MugiFriendsNews.onCounted(context, "p${com.nuvio.app.features.profiles.ProfileRepository.activeProfileId}", FriendsBridge.badge.value)
            }
        }
        scope.launch {
            while (true) {
                val foreground = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState
                    .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
                if (!FriendsSwitch.enabled.value) {
                    FriendsBridge.badge.value = FriendsBadge()
                    FriendsBridge.islandInvite.value = null
                    MugiFriendsNews.stop(context, null)
                } else if (foreground && controller.state.value is com.mugiverse.community.state.CommunityState.Ready) {
                    runCatching {
                        controller.refreshUnread()
                        val invites = controller.call { it.partyInvitations() }
                        val u = controller.unread.value
                        FriendsBridge.badge.value = FriendsBadge(requests = u.requests, chats = u.chats, invites = invites.size)
                        val profile = "p${com.nuvio.app.features.profiles.ProfileRepository.activeProfileId}"
                        val chats = if (u.chats > 0) controller.call { it.conversations() }.filter { it.unread && !it.muted && it.id != controller.openChat } else emptyList()
                        val waiting = chats.map { FriendsWaiting("chat:${it.id}", it.lastActivity) } + invites.map { FriendsWaiting("party:${it.partyId}", it.invitedAt) }
                        launch { MugiFriendsPush.keepUp(context, profile, controller) } // Google may take its time
                        // Google usually brings it first, with the words: give that a moment before saying it from here
                        if (MugiFriendsPush.works(context) && MugiFriendsNews.hasNews(context, profile, FriendsBridge.badge.value, waiting)) kotlinx.coroutines.delay(4_000)
                        val news = MugiFriendsNews.whileOpen(context, profile, FriendsBridge.badge.value, waiting)
                        news.forEach { n ->
                            chats.firstOrNull { "chat:${it.id}" == n.key }?.let { c -> tellChat(context, c) }
                            invites.firstOrNull { "party:${it.partyId}" == n.key }?.let { i ->
                                MugiFriendsNotes.party(context, i.partyId, i.host?.handle ?: "A friend", i.title, i.scheduledAt)
                            }
                        }
                        // each invitation shows on the island once per profile; the Friends row keeps counting it
                        val fresh = invites.sortedByDescending { it.invitedAt }.firstOrNull { !seen.getBoolean("$profile:${it.partyId}", false) }
                        if (fresh != null) {
                            seen.edit().putBoolean("$profile:${fresh.partyId}", true).apply()
                            FriendsBridge.islandInvite.value = FriendsInvite(fresh.partyId, fresh.host?.handle ?: "A friend", fresh.title)
                        }
                    }
                } else if (controller.state.value !is com.mugiverse.community.state.CommunityState.Ready) {
                    FriendsBridge.badge.value = FriendsBadge()
                    if (controller.state.value is com.mugiverse.community.state.CommunityState.SignedOut) {
                        MugiFriendsNews.stop(context, "p${com.nuvio.app.features.profiles.ProfileRepository.activeProfileId}")
                    }
                }
                kotlinx.coroutines.withTimeoutOrNull(15_000) { lookNow.receive() }
            }
        }
    }

    /** A message Google didn't bring (or not yet): its words, read now that the app is open anyway. */
    private suspend fun tellChat(context: Context, chat: com.mugiverse.community.model.ConversationSummary) {
        val page = runCatching { controller.call { it.posts(chat.id, limit = 10) } }.getOrNull()
        val me = (controller.state.value as? com.mugiverse.community.state.CommunityState.Ready)?.me?.id
        val last = page?.posts?.filter { it.author != me && it.removed == null }?.maxByOrNull { it.seq }
        if (last?.card?.kind == "party") return // the invitation itself says it
        val name = page?.authors?.firstOrNull { it.id == last?.author }?.handle ?: chat.with.firstOrNull()?.handle ?: "A friend"
        MugiFriendsNotes.message(
            context, chat.id, last?.id, name, chat.title?.takeIf { chat.kind != "dm" } ?: if (chat.kind == "dm") null else "Group chat",
            MugiFriendsNotes.words(last?.body, last?.card?.kind, last?.card?.titles?.firstOrNull()?.title, last?.sticker != null, last != null && last.spoiler != com.mugiverse.community.model.SpoilerScope.None),
            last?.createdAt ?: chat.lastActivity,
        )
    }

    /** "Join" on a notification may start the app: wait until you're in, past "Who's watching?", with the player ready to start. */
    private fun watchForJoins() {
        scope.launch {
            FriendsBridge.pendingJoin.collect { invite ->
                if (invite == null) return@collect
                val ready = kotlinx.coroutines.withTimeoutOrNull(120_000) {
                    val state = controller.state.first { it is com.mugiverse.community.state.CommunityState.Ready || it is com.mugiverse.community.state.CommunityState.SignedOut }
                    if (state !is com.mugiverse.community.state.CommunityState.Ready) return@withTimeoutOrNull false
                    FriendsBridge.appShowing.first { it }
                    while (com.nuvio.app.assistant.AssistantPlayback.launcher == null) kotlinx.coroutines.delay(200)
                    true
                }
                FriendsBridge.pendingJoin.value = null
                if (ready == true) joinInvite(invite) else FriendsBridge.pendingOpen.value = FriendsEntry.Home
            }
        }
    }

    /** Join from the island or a notification: accept, then straight to finding your own video for it (owner-approved, Dec 25). */
    private fun joinInvite(invite: FriendsInvite) {
        FriendsBridge.islandInvite.value = null
        activity()?.applicationContext?.let { MugiFriendsNotes.cancel(it, "party:${invite.partyId}") }
        scope.launch {
            try {
                val party = try {
                    controller.call { it.acceptPartyInvite(invite.partyId) }
                } catch (e: com.mugiverse.community.api.CommunityException) {
                    // tapped twice, or joined on the other screen: you're in it already
                    controller.call { it.party(invite.partyId) }
                }
                val b = FriendsBridge.badge.value
                FriendsBridge.badge.value = b.copy(invites = (b.invites - 1).coerceAtLeast(0))
                if ((party.scheduledAt ?: 0L) > System.currentTimeMillis() + 60_000) {
                    FriendsBridge.open?.invoke(FriendsEntry.Party(party.id)) // planned for later: nothing to watch yet
                    return@launch
                }
                val view = controller.enterParty(party.id)?.view?.value
                if (view == null || view.ended || view.removed) {
                    FriendsBridge.open?.invoke(FriendsEntry.Party(party.id))
                    return@launch
                }
                controller.openByItself(party.id, view.state?.episode) // the party page doesn't open the player a second time
                controller.watchTogether(party, view.state?.episode)
            } catch (e: Exception) {
                // gone or already full: Friends shows the current invitations
                com.nuvio.app.core.ui.NuvioToastController.show("That invitation isn't open anymore.")
                FriendsBridge.open?.invoke(FriendsEntry.Home)
            }
        }
    }

    fun activity(): Activity? = activityRef?.get()

    /** That chat is open on the screen right now. */
    fun reading(chatId: String): Boolean = ::controller.isInitialized && controller.openChat == chatId && !MugiFriendsNews.closed()

    /** Something arrived: the counts and the island look right away. */
    fun lookSoon() { if (!MugiFriendsNews.closed()) lookNow.trySend(Unit) }

    /** After leaving Friends: chats were read there, so recount now instead of waiting for the next check. */
    fun refreshBadgeSoon() {
        if (FriendsBridge.hook == null) return
        scope.launch {
            runCatching {
                controller.refreshUnread()
                val invites = controller.call { it.partyInvitations() }
                val u = controller.unread.value
                FriendsBridge.badge.value = FriendsBadge(requests = u.requests, chats = u.chats, invites = invites.size)
                activity()?.let {
                    MugiFriendsNews.onCounted(it.applicationContext, "p${com.nuvio.app.features.profiles.ProfileRepository.activeProfileId}", FriendsBridge.badge.value)
                }
            }
        }
    }

    private var adding = false

    /**
     * Adds a friend's extensions after the yes. It runs on Friends' own scope: tied to the question box, closing the
     * box cancelled it before anything was added (owner's report, Dec 21).
     */
    internal fun addExtensions(pack: String) {
        val toast = com.nuvio.app.core.ui.NuvioToastController
        if (adding) return toast.show("Still adding the last list. Try again in a moment.")
        adding = true
        toast.show("Adding extensions. This can take a few minutes, so keep MugiVerse open.", 6_000)
        scope.launch {
            val result = try {
                FriendsBridge.applyExtensions?.invoke(pack) ?: "Extensions can't be added here."
            } catch (e: Exception) {
                "Couldn't add them: ${e.message ?: "unknown problem"}"
            } finally {
                adding = false
            }
            toast.show(result, 7_000)
        }
    }
}

private class MugiCommunityHost(private val context: Context, private val activity: () -> Activity?) : CommunityHost {
    private val prefs = context.getSharedPreferences("mugi_friends", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // the build carries the server only in the private beta; Friends is on there
    override val enabled: StateFlow<Boolean> = MutableStateFlow(true)
    override val serverUrl: String? = FriendsConfig.SERVER_URL.ifBlank { null }
    override val localProfileKey: StateFlow<String> = com.nuvio.app.features.profiles.ProfileRepository.state
        .map { "p${com.nuvio.app.features.profiles.ProfileRepository.activeProfileId}" }
        .stateIn(scope, SharingStarted.Eagerly, "p${com.nuvio.app.features.profiles.ProfileRepository.activeProfileId}")
    // Friends opens from Cinema only; it's never reachable from inside the Secret Library
    override val privateContextActive: StateFlow<Boolean> = MutableStateFlow(false)

    override suspend fun confirmedProgress(mediaKey: String): ConfirmedProgress? = null
    override suspend fun publicTitle(mediaKey: String): PublicTitle? =
        FriendsTitles.poster(mediaKey)?.let { PublicTitle(mediaKey, if (mediaKey.startsWith("tmdb:movie:")) "movie" else "tv", "", it) }
    override suspend fun recentTitles() = FriendsTitles.recent().map { it.toPartyTitle() }
    override suspend fun searchTitles(query: String) = FriendsTitles.search(query).map { it.toPartyTitle() }
    private fun FriendsTitle.toPartyTitle() = com.mugiverse.community.PartyTitle(mediaKey, mediaType, title, poster, season, episode)
    override fun scheduleReminder(id: String, atMs: Long, text: String) = MugiFriendsNews.remind(context, id, atMs, text)

    override fun localStore(profileKey: String): LocalStore = object : LocalStore {
        override fun get(key: String): String? = prefs.getString("$profileKey:$key", null)
        override fun put(key: String, value: String?) {
            prefs.edit().apply { if (value == null) remove("$profileKey:$key") else putString("$profileKey:$key", value) }.apply()
        }
    }

    override fun soundOutput(): String = runCatching { com.nuvio.app.features.player.currentSoundOutput(context) }.getOrDefault("")

    override fun openTitle(mediaKey: String) {
        scope.launch { FriendsNav.openTitle(mediaKey) }
    }

    private fun isBook(format: String) = format in setOf("manga", "manhwa", "manhua", "webtoon", "light_novel", "web_novel", "original_web_novel")

    /** Books: your own Library search (your copy opens directly). Shows and films: their Cinema page. */
    private fun findStory(story: com.mugiverse.community.model.StoryIdentity) {
        when {
            isBook(story.format) -> FriendsBridge.findBook?.invoke(story.title)
            story.mediaKey != null -> openTitle(story.mediaKey!!)
            else -> com.nuvio.app.core.ui.NuvioToastController.show("Search for \"${story.title}\" in Cinema.")
        }
    }

    override fun saveTitle(story: com.mugiverse.community.model.StoryIdentity) = findStory(story)
    override fun findInMySources(story: com.mugiverse.community.model.StoryIdentity) = findStory(story)
    override fun readTogether(story: com.mugiverse.community.model.StoryIdentity) = findStory(story)

    override suspend fun extensionsPack(): String? = FriendsBridge.extensionsPack?.invoke()
    override fun describeExtensions(pack: String): String? = FriendsBridge.describeExtensions?.invoke(pack)
    override fun importExtensions(pack: String, from: String) { FriendsBridge.pendingImport.value = pack to from }
    override fun extensionsLink(pack: String): String = FriendsBridge.extensionsLink(pack)
    override fun shareExtensionsLink(pack: String) {
        val a = activity() ?: return
        runCatching {
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, "My MugiVerse extensions — open this on your phone to add them:\n${FriendsBridge.extensionsLink(pack)}")
            a.startActivity(android.content.Intent.createChooser(send, "Send my extensions"))
        }
    }

    override fun shareText(text: String, title: String) {
        val a = activity() ?: return
        runCatching {
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
            a.startActivity(android.content.Intent.createChooser(send, title))
        }
    }
    override fun notice(text: String) = com.nuvio.app.core.ui.NuvioToastController.show(text, 6_000)
    override fun copyText(text: String) {
        val a = activity() ?: return
        runCatching {
            val cm = a.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("MugiVerse", text))
        }
    }

    /** Guests: straight to finding your own best source. False = open the title page as before (the host, or no episode known). */
    private suspend fun joinWithOwnSource(mediaKey: String, mediaType: String, title: String, episode: PartyEpisode?): Boolean {
        FriendsBridge.partyJoin = null
        val controller = MugiFriendsAndroid.controller
        val session = controller.activeParty.value ?: return false
        val view = session.view.value
        val hostId = view.state?.host
        if (view.you == null || hostId == null || view.isHost) return false
        val launcher = com.nuvio.app.assistant.AssistantPlayback.launcher ?: return false
        val (type, id) = FriendsNav.metaFor(mediaKey, mediaType) ?: return false
        val ep = view.state?.episode ?: episode
        if (type != "movie" && ep == null) return false
        val season = ep?.season.takeIf { type != "movie" }
        val number = ep?.episode.takeIf { type != "movie" }
        val host = runCatching { controller.call { it.party(session.partyId) }.profiles.firstOrNull { it.id == hostId } }.getOrNull()
        val meta = kotlinx.coroutines.withTimeoutOrNull(8_000) {
            runCatching { com.nuvio.app.features.details.MetaDetailsRepository.fetch(type, id) }.getOrNull()
        }
        val name = meta?.name?.takeIf { it.isNotBlank() } ?: title
        val launch = com.nuvio.app.assistant.AssistantLaunch(
            type = type, videoId = if (season == null) id else "$id:$season:$number", parentMetaId = id, parentMetaType = type,
            title = name, logo = meta?.logo, poster = meta?.poster, background = meta?.background, season = season, episode = number,
            resumePositionMs = session.positionNow(),
        )
        com.nuvio.app.assistant.AssistantSettings.ensureLoaded()
        val usual = com.nuvio.app.assistant.AssistantSettings.prefs.value
        val wanted = controller.partyPicture()
        val same = wanted == com.mugiverse.community.party.PictureChoice.Same
        val quality = session.hostQuality().takeIf { same }
        com.nuvio.app.assistant.AssistantPlayback.arm(
            launch,
            com.nuvio.app.assistant.AssistantStreamRequest(
                // your own best; the host's quality first only when you chose that in Friends › Settings
                prefs = usual.copy(qualityOrder = (listOfNotNull(quality) + usual.qualityOrder).distinct(), cachedOnly = false, addonHint = null),
                relaxLanguage = false, season = season, episode = number, party = true, hostCopy = { hostCopy(session) }, hostFirst = same,
            ),
        )
        FriendsBridge.partyJoin = PartyJoin(
            host = host?.handle ?: "your friend", hostAvatar = host?.avatar, title = name, metaId = id, season = season, episode = number,
            hostQuality = { session.hostQuality() }, positionMs = { session.positionNow() },
            hostCopy = { hostCopy(session) }, ask = wanted == com.mugiverse.community.party.PictureChoice.Ask, same = same,
        )
        launcher(launch)
        return true
    }

    /** "Play for the party": the person's own title page and source picker; the player then attaches. */
    override fun watchTogether(mediaKey: String, mediaType: String, title: String, episode: PartyEpisode?) {
        MugiFriendsAndroid.partyMedia.value = mediaKey to episode
        FriendsBridge.pendingWatch.value = FriendsWatchRequest(mediaKey, mediaType, title, episode?.season, episode?.episode)
        scope.launch {
            if (joinWithOwnSource(mediaKey, mediaType, title, episode)) return@launch
            FriendsNav.openTitle(mediaKey, mediaType)
            // only the party's own episode syncs, so say which one to play
            episode?.let { com.nuvio.app.core.ui.NuvioToastController.show("Play season ${it.season}, episode ${it.episode} to join the party.", 6_000) }
        }
    }

    override suspend fun turnstileToken(siteKey: String): String? {
        val a = activity() ?: return null
        return com.mugiverse.community.turnstile.AndroidTurnstile.token(a, siteKey, serverUrl ?: return null)
    }

    /** Local file only (app storage), never the share sheet. */
    override fun saveExport(fileName: String, json: String) {
        runCatching {
            val dir = context.getExternalFilesDir(null) ?: context.filesDir
            java.io.File(dir, fileName).writeText(json)
            com.nuvio.app.core.ui.NuvioToastController.show("Saved to the app's files: $fileName")
        }
    }
}

private fun copyMark(party: String, fact: String): String =
    com.nuvio.app.friends.PartyCopy.mark(party, fact, com.nuvio.app.features.profiles.ProfilePinCrypto::sha256Hex)

private fun hostCopy(session: com.mugiverse.community.party.WatchPartySession): PartyCopyMarks? =
    session.hostPresence()?.takeIf { it.copy.isNotEmpty() || it.family != null }?.let { p -> PartyCopyMarks(p.copy.toSet(), p.family) { copyMark(session.partyId, it) } }

/** Joins the app's player to the active party (see FriendsBridge / PlayerScreenRuntimeFriends). */
private class MugiWatchHook(private val controller: CommunityController, private val scope: CoroutineScope) : FriendsWatchHook {
    override val inParty: StateFlow<Boolean> = controller.activeParty.map { it != null }.stateIn(scope, SharingStarted.Eagerly, false)
    private var adapter: Adapter? = null

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val episode: StateFlow<Pair<Int, Int>?> = controller.activeParty
        .flatMapLatest { s -> s?.view?.map { v -> v.state?.episode?.let { it.season to it.episode } } ?: flowOf(null) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    override val mayInvite: StateFlow<Boolean> = controller.state.map { it is com.mugiverse.community.state.CommunityState.Ready }.stateIn(scope, SharingStarted.Eagerly, false)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val guest: StateFlow<Boolean> = controller.activeParty
        .flatMapLatest { s -> s?.view?.map { !it.ended && !it.removed && !it.isHost } ?: flowOf(false) }
        .stateIn(scope, SharingStarted.Eagerly, false)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override val company: StateFlow<Boolean> = controller.activeParty
        .flatMapLatest { s -> s?.view?.map { v -> v.presence.any { it.id != v.you && it.status != "away" } } ?: flowOf(false) }
        .stateIn(scope, SharingStarted.Eagerly, false)

    @Composable
    override fun InviteCard(modifier: Modifier, title: FriendsWatchRequest, positionMs: Long, onClose: () -> Unit) {
        val episode = title.season?.let { s -> title.episode?.let { e -> PartyEpisode(s, e) } }
        val session by controller.activeParty.collectAsState()
        val view = session?.view?.collectAsState()?.value
        // already hosting this very title: more people for the same party
        val here = session?.takeIf { view != null && view.isHost && !view.ended && matches(title.mediaKey, title.season, title.episode) }
        com.mugiverse.community.ui.PartyInviteCard(
            controller, com.mugiverse.community.ui.clockTime(positionMs), already = if (here == null) emptySet() else view?.presence.orEmpty().map { it.id }.toSet(), inParty = here != null,
            onInvite = { friends ->
                if (here != null) {
                    controller.call { it.inviteToParty(here.partyId, friends) }
                    controller.sendInviteCards(here.partyId, episode, friends, null)
                } else {
                    controller.startPartyHere(title.mediaKey, title.mediaType, title.title, episode, friends) {
                        // said before the party opens here: the player attaches as soon as it does
                        MugiFriendsAndroid.partyMedia.value = title.mediaKey to episode
                    }
                }
            },
            onClose = onClose, modifier = modifier,
        )
    }

    override fun upNext(next: Pair<Int, Int>?) { controller.activeParty.value?.offerNext(next) }

    override fun hostWentTo(season: Int, episode: Int) { controller.activeParty.value?.moveToEpisode(season, episode) }

    override fun matches(catalogId: String?, season: Int?, episode: Int?): Boolean {
        val (key, ep) = MugiFriendsAndroid.partyMedia.value ?: return false
        if (catalogId == null || catalogId != key) return false
        // the party's current episode (it can move on), else the one it was started for
        val partyEp = controller.activeParty.value?.view?.value?.state?.episode ?: ep
        return partyEp == null || (partyEp.season == season && partyEp.episode == episode)
    }

    override fun attach(player: FriendsPlayer?, source: FriendsSourceFacts?) {
        val session = controller.activeParty.value ?: return
        val a = player?.let { Adapter(it) }
        adapter = a
        session.attachPlayer(a, if (a != null && source != null) check(a, source) else null)
    }

    override fun sourceChanged(source: FriendsSourceFacts) {
        val a = adapter ?: return
        controller.activeParty.value?.updateSource(check(a, source))
    }

    override suspend fun nowWatching(mediaKey: String, mediaType: String, title: String): Boolean {
        if (!FriendsSwitch.enabled.value || controller.state.value !is com.mugiverse.community.state.CommunityState.Ready) return false
        return controller.call { it.setWatching(mediaKey, mediaType, title) }
    }

    override val sharing: StateFlow<Boolean> = controller.screenShare?.mine?.map { it != null }?.stateIn(scope, SharingStarted.Eagerly, false) ?: MutableStateFlow(false)

    @Composable
    override fun ShareOverlay(modifier: Modifier, controlsVisible: Boolean, onTalk: (FriendsTalk, Float) -> Unit) {
        Box(modifier) { ShareHostOverlay(controller, controlsVisible) { room, size -> onTalk(FriendsTalk.valueOf(room.name), size) } }
    }

    @Composable
    override fun ShareBar(modifier: Modifier) = com.mugiverse.community.ui.ShareHomeBar(controller, modifier)

    @Composable
    override fun ShareSheet(title: FriendsWatchRequest, onDismiss: () -> Unit, onPlay: () -> Unit) {
        com.mugiverse.community.ui.ShareShowSheet(
            controller, com.mugiverse.community.share.ShareShow(title.mediaKey.ifBlank { null }, title.mediaType, title.title, title.season, title.episode), onDismiss, onPlay,
        )
    }

    override fun leavingShow() { controller.activeParty.value?.leaveShow() }

    override fun versionMatch(): String = controller.activeParty.value?.myVersion() ?: "unknown"

    @Composable
    override fun JoinScreen(join: PartyJoin, step: PartyJoinView, artwork: @Composable (Modifier) -> Unit, onClose: () -> Unit, onPickMyself: () -> Unit) {
        com.mugiverse.community.ui.PartyJoinScreen(
            host = join.host, hostAvatar = join.hostAvatar, title = join.title, season = join.season, episode = join.episode,
            step = when (step) {
                is PartyJoinView.Finding -> com.mugiverse.community.ui.PartyJoinStep.Finding(step.found, step.progress)
                is PartyJoinView.Found -> com.mugiverse.community.ui.PartyJoinStep.Found(step.facts, step.positionMs)
                is PartyJoinView.Choice -> com.mugiverse.community.ui.PartyJoinStep.Choice(step.mine, step.theirs, step.sharper, step.sameCopy, step.onStart)
                is PartyJoinView.NoMatch -> com.mugiverse.community.ui.PartyJoinStep.NoMatch(step.sources.map { com.mugiverse.community.ui.PartyJoinSource(it.name, it.detail, it.onPick) })
            },
            artwork = artwork, onClose = onClose, onPickMyself = onPickMyself,
        )
    }

    override fun stoppedWatching() { scope.launch { runCatching { controller.call { it.stopWatching() } } } }

    override fun onLocalPlay(positionMs: Long) { controller.activeParty.value?.onLocalPlay(positionMs) }
    override fun onLocalPause(positionMs: Long) { controller.activeParty.value?.onLocalPause(positionMs) }
    override fun onLocalSeek(positionMs: Long) { controller.activeParty.value?.onLocalSeek(positionMs) }

    @Composable
    override fun Overlay(modifier: Modifier, controlsVisible: Boolean, onTalk: (FriendsTalk, Float) -> Unit, onLeave: () -> Unit) {
        val session = controller.activeParty.value ?: return
        Box(modifier) {
            val picture = FriendsBridge.picture.collectAsState().value
            WatchPartyOverlay(controller, session, controlsVisible, picture = picture?.let { p -> com.mugiverse.community.ui.PartyPictureChoice(p.mine, p.theirs, p.host, p.same) { FriendsBridge.choosePicture?.invoke(it) } }, onTalk = { room, size -> onTalk(FriendsTalk.valueOf(room.name), size) }, onLeave = onLeave)
        }
    }

    private fun check(a: Adapter, f: FriendsSourceFacts): CheckedSource =
        SourceEligibility.checkSource(
            a.player.sourceKey() ?: "",
            SourceFacts(
                kind = when (f.kind) {
                    "plugin" -> SourceKind.PluginStream
                    "torrent" -> SourceKind.PluginTorrent
                    "local" -> SourceKind.LocalFile
                    "download" -> SourceKind.Download
                    "custom" -> SourceKind.CustomUrl
                    "playlist" -> SourceKind.Playlist
                    "cloud" -> SourceKind.PersonalCloud
                    "server" -> SourceKind.MediaServer
                    else -> SourceKind.Unknown
                },
                providerAdult = f.providerAdult,
                catalogId = f.catalogId,
                catalogAdult = f.catalogAdult,
                requestedHost = f.requestedHost,
                resolvedHost = f.resolvedHost,
                resolvedPath = f.resolvedPath,
                debridResolved = f.debridResolved,
                personalLibrary = f.personalLibrary,
                externalPlayer = f.externalPlayer,
            ),
        )

    private inner class Adapter(val player: FriendsPlayer) : WatchPartyPlayer {
        /** Worked out once per file, not at every look. */
        private var marked: Triple<List<String>, String?, String?>? = null
        private var marks: Pair<List<String>, String?> = emptyList<String>() to null
        private fun marks(): Pair<List<String>, String?> {
            val party = controller.activeParty.value?.partyId ?: return emptyList<String>() to null
            val now = Triple(player.copyFacts(), player.copyFamily(), party)
            if (now != marked) {
                marks = now.first.map { copyMark(party, it) } to now.second?.let { copyMark(party, it) }
                marked = now
            }
            return marks
        }
        override fun snapshot() = PlayerSnapshot(
            positionMs = player.positionMs(), isPlaying = player.isPlaying(), isLoading = player.isLoading(),
            durationMs = player.durationMs(), speed = player.speed(), sourceKey = player.sourceKey(), quality = player.quality(),
            copy = marks().first, family = marks().second,
        )
        override fun apply(command: PlayerCommand) = when (command) {
            PlayerCommand.Play -> player.play()
            PlayerCommand.Pause -> player.pause()
            is PlayerCommand.SeekTo -> player.seekTo(command.positionMs)
            is PlayerCommand.SetSpeed -> player.setSpeed(command.rate)
        }
        override fun listen(ear: com.mugiverse.community.party.SoundEar?) = player.listen(ear)
    }
}

/** Friends as a full-screen layer over the app (opened from Settings or the player's Chat pill). */
@Composable
fun FriendsScreenHost() {
    val on by FriendsSwitch.enabled.collectAsState()
    if (FriendsBridge.hook == null || !on) return
    var entry by remember { mutableStateOf<FriendsEntry?>(null) }
    DisposableEffect(Unit) {
        FriendsBridge.open = { entry = it }
        // "Pick a show" in a chat: one tap, and you're on Watch
        MugiFriendsAndroid.controller.pickShow = {
            entry = null
            FriendsBridge.openedFromLibrary = false
            FriendsBridge.goWatch?.invoke()
        }
        onDispose { FriendsBridge.open = null; MugiFriendsAndroid.controller.pickShow = null }
    }
    // a Watch Together request opens the person's own title page: close Friends so they can pick a source there
    val pending by FriendsBridge.pendingWatch.collectAsState()
    LaunchedEffect(pending) {
        if (pending != null) {
            // Back from the player returns to this very chat or page; from a notification there was none, so to the party
            FriendsBridge.afterPlayer = if (entry != null) FriendsEntry.Resume(System.currentTimeMillis())
            else MugiFriendsAndroid.controller.activeParty.value?.let { FriendsEntry.Party(it.partyId) }
            entry = null
            FriendsBridge.pendingWatch.value = null
        }
    }
    // asked from the Library (book page): open it now that Cinema is showing
    val asked by FriendsBridge.pendingOpen.collectAsState()
    val appShowing by FriendsBridge.appShowing.collectAsState()
    LaunchedEffect(asked, appShowing) {
        if (appShowing) asked?.let { entry = it; FriendsBridge.pendingOpen.value = null }
    }
    FriendsImportQuestion()
    val e = entry ?: return
    val fromLibrary = remember(e, asked) { FriendsBridge.openedFromLibrary && FriendsBridge.libraryBarOn() }
    // signed in for the first time on this phone: Android asks whether Friends may send notifications
    val state by MugiFriendsAndroid.controller.state.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(state is com.mugiverse.community.state.CommunityState.Ready) {
        MugiFriendsNews.clear(context)
        if (state is com.mugiverse.community.state.CommunityState.Ready && MugiFriendsNews.shouldAsk(context)) {
            runCatching { com.nuvio.app.features.notifications.EpisodeReleaseNotificationPlatform.requestAuthorization() }
        }
    }
    val leaving = androidx.compose.runtime.rememberCoroutineScope()
    // going to the Library: Friends stays up until the Library covers it, so Watch doesn't flash in between
    fun closeForLibrary() {
        FriendsBridge.openedFromLibrary = false
        MugiFriendsAndroid.refreshBadgeSoon()
        leaving.launch {
            kotlinx.coroutines.delay(500)
            if (!FriendsBridge.openedFromLibrary) entry = null
        }
    }
    BackHandler {
        if (FriendsBridge.openedFromLibrary) {
            closeForLibrary()
            FriendsBridge.returnToLibrary?.invoke()
        } else {
            entry = null
        }
    }
    val libraryBar = FriendsBridge.libraryBar
    val bar: (@Composable () -> Unit)? = if (e != FriendsEntry.Home || !fromLibrary || libraryBar == null) null else ({
        libraryBar { now ->
            if (now) {
                FriendsBridge.openedFromLibrary = false
                MugiFriendsAndroid.refreshBadgeSoon()
                entry = null
            } else {
                closeForLibrary()
            }
        }
    })
    val look = FriendsBridge.libraryLook
    // opened from movies and shows, Friends keeps its own look
    val skin = if (fromLibrary && look != null && look.on()) remember(look) { LibrarySkin(look) } else null
    Box(Modifier.fillMaxSize()) {
        CommunityRoot(
            MugiFriendsAndroid.controller,
            when (e) {
                FriendsEntry.Home -> CommunityEntry.Home
                is FriendsEntry.WatchTogether -> CommunityEntry.StartWatchParty(e.mediaKey, e.mediaType, e.title, e.season, e.episode)
                is FriendsEntry.Party -> CommunityEntry.OpenParty(e.partyId, e.chat)
                is FriendsEntry.Chat -> CommunityEntry.OpenChat(e.chatId, e.at)
                is FriendsEntry.Resume -> CommunityEntry.Resume(e.at)
                is FriendsEntry.ShareBook -> CommunityEntry.ShareTitle(
                    com.mugiverse.community.model.StoryIdentity(format = e.format, title = e.title, author = e.author),
                    null,
                    startWith = if (e.readTogether) "reading" else null,
                )
                FriendsEntry.ShareExtensions -> CommunityEntry.ShareExtensions
            },
            onExit = {
                // opened from the Library: Back goes back there
                if (FriendsBridge.openedFromLibrary) {
                    closeForLibrary()
                    FriendsBridge.returnToLibrary?.invoke()
                } else {
                    entry = null
                    MugiFriendsAndroid.refreshBadgeSoon()
                }
            },
            // from the Library's bar: that bar stays, with Friends lit
            bar = bar,
            skin = skin,
            // the phone's Back inside Friends: out of a chat first, then out of Friends
            phoneBack = { enabled, onBack -> BackHandler(enabled = enabled, onBack = onBack) },
            artwork = { url, modifier ->
                coil3.compose.AsyncImage(model = url, contentDescription = null, modifier = modifier, contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            },
        )
        FriendsToast(Modifier.align(androidx.compose.ui.Alignment.TopCenter))
    }
}

/** The Library's look, handed on to Friends. */
private class LibrarySkin(private val from: FriendsLibraryLook) : com.mugiverse.community.ui.FriendsSkin {
    @Composable
    override fun page(): Modifier = from.page()
    override val light get() = from.light
    override val ink get() = from.ink
    override val soft get() = from.soft
    override val main get() = from.main
    override val onMain get() = from.onMain
    override val mark get() = from.mark
    override val line get() = from.line
    override fun glass(shape: androidx.compose.ui.graphics.Shape) = from.glass(shape)
    override fun key(shape: androidx.compose.ui.graphics.Shape) = from.key(shape)
}

/** The app's short messages, drawn above Friends (the app's own ones show underneath this layer). */
@Composable
private fun FriendsToast(modifier: Modifier) {
    val toast by com.nuvio.app.core.ui.NuvioToastController.currentToast.collectAsState()
    val t = toast ?: return
    LaunchedEffect(t.id) {
        kotlinx.coroutines.delay(t.durationMillis)
        com.nuvio.app.core.ui.NuvioToastController.dismiss(t.id)
    }
    val glass = com.mugiverse.community.ui.FriendsLook
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
    androidx.compose.material3.Text(
        t.message, color = com.mugiverse.community.ui.CommunityGlass.Text, fontSize = 14.sp,
        modifier = modifier.windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 20.dp, vertical = 10.dp)
            .clip(shape).background(glass.HeroFill).border(1.dp, glass.HeroRim, shape).padding(horizontal = 18.dp, vertical = 12.dp),
    )
}

/** "Add these extensions?" for a friend's link or chat card: they run on this phone, so nothing is added without a yes. */
@Composable
private fun FriendsImportQuestion() {
    val ask by FriendsBridge.pendingImport.collectAsState()
    val (pack, from) = ask ?: return
    val summary = androidx.compose.runtime.remember(pack) { FriendsBridge.describeExtensions?.invoke(pack) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { FriendsBridge.pendingImport.value = null },
        title = { androidx.compose.material3.Text("Add these extensions?") },
        text = {
            androidx.compose.material3.Text(
                (summary ?: "This list can't be read by this version of MugiVerse.") +
                    "\n\nSent by $from. Extensions run on your phone, so only add them if you trust who sent them. " +
                    "Nothing else comes with them: no accounts, logins or Debrid.",
            )
        },
        confirmButton = {
            if (summary != null) androidx.compose.material3.TextButton(onClick = {
                FriendsBridge.pendingImport.value = null
                MugiFriendsAndroid.addExtensions(pack)
            }) { androidx.compose.material3.Text("Add all") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { FriendsBridge.pendingImport.value = null }) { androidx.compose.material3.Text("Cancel") }
        },
    )
}
