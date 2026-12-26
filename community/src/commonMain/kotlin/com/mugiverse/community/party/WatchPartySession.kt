package com.mugiverse.community.party

import com.mugiverse.community.model.PartyInfo
import com.mugiverse.community.model.PartyPresence
import com.mugiverse.community.model.PartyState
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.coroutines.sync.withLock
import kotlin.io.encoding.Base64
import kotlin.math.abs
import kotlin.random.Random
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Opens an authenticated WebSocket to a Community path (provided by CommunityController). */
fun interface PartySocketOpener {
    suspend fun open(path: String, block: suspend DefaultClientWebSocketSession.() -> Unit)
}

/**
 * One Watch Party connection: server clock, playback state, presence, chat pings and the sync
 * loop that drives the app's player. Reconnects automatically with growing, randomized delays.
 *
 * Sent to the server: control actions, ready answers, reactions, a status, the local position and
 * the video's length (the server shares only a rounded "behind by" and "same/different version"
 * with others). Never sources, hosts, URLs, request headers, file names, torrent hashes, plugin
 * or Debrid details, or profile information. Source eligibility is decided on the device; the
 * server only ever sees the status "unsupported".
 */
@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
class WatchPartySession(
    val partyId: String,
    private val opener: PartySocketOpener,
    internal val scope: CoroutineScope,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    data class View(
        val state: PartyState? = null,
        val presence: List<PartyPresence> = emptyList(),
        val you: String? = null,
        val connected: Boolean = false,
        val behindMs: Long? = null,
        val notice: String? = null,
        val ended: Boolean = false,
        val removed: Boolean = false,
        /** Increases whenever chat changed (the screen re-reads messages through the API). */
        val chatVersion: Int = 0,
        val syncStatus: SyncStatus = SyncStatus.Synchronizing,
        /** Why this person's source can't be synced (they stay in the party and chat). */
        val unsupported: Eligibility.Reason? = null,
        /** Manual timing adjustment in milliseconds (automatic sync is the default: 0). */
        val offsetMs: Long = 0L,
        /** The host's video is loading: yours waits for it, so nobody runs ahead. */
        val waitingForHost: Boolean = false,
        /** Recent emoji reactions (newest last), shown briefly over the video. */
        val reactions: List<PartyReaction> = emptyList(),
        /** A friend wants the host to pause or go back (only shown to someone who can). */
        val ask: PartyAsk? = null,
        /** Who is typing right now. */
        val typing: List<String> = emptyList(),
        /** Host only, after changing the episode: friends whose video isn't ready yet (null = not waiting). */
        val waitingFor: List<String>? = null,
        /** Lined up by the show's own sound. */
        val bySound: Boolean = false,
        /** The host was watching and closed the show: it stands still here until you choose. */
        val hostLeft: Boolean = false,
    ) {
        val isHost: Boolean get() = you != null && state?.host == you
        val canControl: Boolean get() = isHost || state?.everyoneControls == true
    }

    /** The chat over the show (ui/PartyTalk.kt): lives as long as the party, so the small window or another episode loses nothing. */
    internal var talk: Any? = null

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val _view = MutableStateFlow(View())
    val view: StateFlow<View> = _view.asStateFlow()

    /** The [View.chatVersion] this person has seen: anything newer shows a dot on the chat button. */
    private val _chatSeen = MutableStateFlow(0)
    val chatSeen: StateFlow<Int> = _chatSeen.asStateFlow()
    fun markChatSeen() { _chatSeen.value = _view.value.chatVersion }

    private val clock = PartyClock(timeSource)
    private val driver = SyncDriver()
    private val sendQueue = Channel<String>(capacity = 32)
    private val pendingSync = mutableMapOf<Int, TimeMark>()
    private var lastServerMs = 0L
    private var lastServerMark: TimeMark = timeSource.markNow()
    private var connection: Job? = null
    private var driving: Job? = null
    private var player: WatchPartyPlayer? = null
    /** The source that was checked, tied to its local key. Null = nothing checked: nothing syncs. */
    private var checked: CheckedSource? = null
    private val eligibility: Eligibility get() = checked?.eligibility ?: Eligibility.Unsupported(Eligibility.Reason.UnknownSource)

    /**
     * True only while the player is playing exactly the source that was checked and found
     * supported. A newly selected source (different key, or no key) never inherits an old result.
     */
    private fun verified(snapshot: PlayerSnapshot?): Boolean {
        val c = checked ?: return false
        return c.eligibility == Eligibility.Supported && snapshot?.sourceKey != null && snapshot.sourceKey == c.key
    }
    private var lastStatus: String? = null
    private var lastCopy: List<String> = emptyList()
    private var lastSeekMark: TimeMark? = null

    // ---- the show's own sound: a friend's copy can start earlier or later than the host's, see PartySound.kt
    private var soundOk = false
    private val soundOut = SoundSender { at, code -> scope.launch { saySound(at, code) } }
    private val soundMatch = SoundMatch { later -> scope.launch { foundBySound(later) } }
    private var listening = false
    @kotlin.concurrent.Volatile private var host = false
    /** Everything about the sound happens here, one after the other. */
    private val soundLock = kotlinx.coroutines.sync.Mutex()
    private val heard = Channel<Triple<Double, FloatArray, Int>>(capacity = 64, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    private var ears: Job? = null
    /** Found by the sound: this copy's time minus the party's. The person's own timing is added to it. */
    private var soundOffset = 0L
    private var newOffset: Long? = null
    /** The server understands when a position was measured (it says so when connecting). */
    private var stamps = false
    /** How long this device's video takes to play again after a jump: a usual one at first, then learned from the last ones. */
    private var seekLead = 450L
    private var leadLearned = false
    private var reactionSeq = 0L
    private var gathering: TimeMark? = null
    private var gatherFor: Pair<Int, Int>? = null
    private var askSeq = 0L
    private var lastAsk: TimeMark? = null

    fun start() {
        if (connection?.isActive == true) return
        connection = scope.launch { connectLoop() }
    }

    fun stop() {
        connection?.cancel()
        driving?.cancel()
        stopListening(player)
        player = null
        _view.update { it.copy(connected = false) }
    }

    // -------------------------------------------------------------- actions

    private fun send(message: JsonObject) {
        sendQueue.trySend(message.toString())
    }

    /** Tests: everything queued for the server so far. */
    internal fun drainOutgoing(): List<String> = buildList {
        while (true) add(sendQueue.tryReceive().getOrNull() ?: break)
    }

    internal fun connectedForTest() = _view.update { it.copy(connected = true) }

    /**
     * [moving]: the video plays on while this message travels. The server hears when the position was true ([serverNow]);
     * a server that doesn't know that yet gets the position it will have on arrival.
     */
    private fun control(action: String, positionMs: Long? = null, moving: Boolean = false) {
        onTheWay++
        send(buildJsonObject {
        put("t", "control"); put("action", action)
        val stamped = moving && stamps && clock.isSynced
        positionMs?.let { put("positionMs", if (moving && !stamped) it + clock.oneWayMs else it) }
        if (stamped) put("at", serverNow())
        })
    }

    /** Your changes the server hasn't answered: with two quick taps, the answer to the first says nothing about the second. */
    private var onTheWay = 0

    /** Joining a party that's already playing: where to start, and what to look for. */
    val hasPlayer: Boolean get() = player != null
    fun positionNow(): Long? = _view.value.state?.let { PartySync.expectedPositionMs(it, serverNow()) }
    fun hostPresence(): PartyPresence? = _view.value.let { v -> v.presence.firstOrNull { it.id == v.state?.host } }
    fun hostQuality(): String? = hostPresence()?.quality
    /** This person's video against the host's length: "same", "different" or "unknown". */
    fun myVersion(): String = _view.value.let { v -> v.presence.firstOrNull { it.id == v.you }?.version } ?: "unknown"

    // the video keeps moving while the message travels
    fun play(positionMs: Long? = null) = control("play", positionMs, moving = true)
    fun pause(positionMs: Long? = null) = control("pause", positionMs)
    fun seek(positionMs: Long) = control("seek", positionMs)
    fun startReadyCheck() = send(buildJsonObject { put("t", "ready_check") })
    fun answerReady(ready: Boolean) = send(buildJsonObject { put("t", "ready"); put("ready", ready) })
    fun setEpisode(season: Int, episode: Int) = send(buildJsonObject { put("t", "episode"); put("season", season); put("episode", episode) })

    /**
     * The host's player went on to another episode: the party goes along, and it starts when the others found theirs.
     * Only friends who were watching are waited for, not someone who is just chatting.
     */
    fun moveToEpisode(season: Int, episode: Int) {
        val v = _view.value
        if (!v.isHost || v.state?.episode.let { it == null || (it.season == season && it.episode == episode) }) return
        val watching = v.presence.filter { it.id != v.you && it.status != "away" && it.status != "unsupported" }.map { it.id }
        gathering = timeSource.markNow()
        gatherFor = season to episode
        _view.update { it.copy(waitingFor = watching) }
        setEpisode(season, episode)
    }

    /** Host: this episode is ending and [next] comes after it (null: not anymore, for example after going back). */
    fun offerNext(next: Pair<Int, Int>?) {
        val v = _view.value
        if (!v.isHost || !stamps || v.state?.episode == null) return
        val now = v.state.next?.let { it.season to it.episode }
        if (now == next || next != null && v.state.episode.let { it.season to it.episode } == next) return
        send(buildJsonObject { put("t", "next"); next?.let { put("season", it.first); put("episode", it.second) } })
    }

    fun readyForNext(ready: Boolean) = send(buildJsonObject { put("t", "next_ready"); put("ready", ready) })

    /** Who the next episode waits for: people whose video is open here, not someone who only chats. */
    fun nextWaitsFor(v: View = _view.value): List<String> {
        val ready = v.state?.next?.ready ?: return emptyList()
        return v.presence.filter { it.status != "away" && it.status != "unsupported" && it.id !in ready }.map { it.id }.distinct()
    }

    /** Host: go on now, ready or not. */
    fun nextNow() { _view.value.state?.next?.let { moveToEpisode(it.season, it.episode) } }

    /** The host's app starts the next episode when everyone watching said they're ready. */
    private fun startNextWhenReady() {
        val v = _view.value
        val next = v.state?.next ?: return
        if (!v.isHost || gathering != null || v.you !in next.ready || nextWaitsFor(v).isNotEmpty()) return
        nextNow()
    }

    /** Everyone is ready, it took too long, or the host doesn't want to wait. */
    fun startNow() {
        gathering = null
        val waiting = _view.value.waitingFor != null
        _view.update { it.copy(waitingFor = null) }
        val p = player ?: return
        if (!waiting || !_view.value.isHost || !verified(p.snapshot())) return
        acted()
        p.apply(PlayerCommand.Play)
        play(p.snapshot().positionMs)
    }

    private fun gather(state: PartyState, snapshot: PlayerSnapshot) {
        val since = gathering ?: return
        val v = _view.value
        // the server hasn't answered yet: this is still about the old episode
        if (v.isHost && state.episode?.let { it.season to it.episode } != gatherFor && since.elapsedNow().inWholeMilliseconds < 10_000L) return
        if (state.playing || !v.isHost) {
            // they pressed play themselves
            gathering = null
            _view.update { it.copy(waitingFor = null) }
            return
        }
        // right after the change everyone still says "paused" about the old episode
        val waited = since.elapsedNow().inWholeMilliseconds
        if (snapshot.isLoading || waited < 4_000L && v.waitingFor.orEmpty().isNotEmpty()) return
        val late = v.waitingFor.orEmpty().filter { id -> v.presence.firstOrNull { it.id == id }?.let { it.status != "paused" && it.status != "ready" && it.status != "unsupported" } == true }
        if (late.isEmpty() || waited > GATHER_MS) startNow() else if (late != v.waitingFor) _view.update { it.copy(waitingFor = late) }
    }
    fun setEveryoneControls(on: Boolean) = send(buildJsonObject { put("t", "settings"); put("everyoneControls", on) })

    /** Emoji reactions from the fixed set (no text, no images). */
    fun react(emoji: String) {
        if (emoji in REACTIONS) send(buildJsonObject { put("t", "react"); put("emoji", emoji) })
    }

    /**
     * "Pause" and "Back 10 sec" from the ready answers. With control it happens for everyone, this player included (a
     * change made here is otherwise taken as already done by the player's own buttons). Without control the host is asked.
     * Returns false when nothing was sent (asked a moment ago).
     */
    fun wish(what: String): Boolean {
        if (what != ASK_PAUSE && what != ASK_BACK) return false
        val v = _view.value
        if (v.ended || !v.connected) return false
        if (!v.canControl) {
            if (lastAsk?.elapsedNow()?.inWholeMilliseconds?.let { it < ASK_EVERY_MS } == true) return false
            if (!stamps) return false // an older server doesn't know this yet
            lastAsk = timeSource.markNow()
            send(buildJsonObject { put("t", "ask"); put("what", what) })
            return true
        }
        acted()
        val synced = verified(player?.snapshot())
        val at = (if (synced) player?.snapshot()?.positionMs?.minus(driver.offsetMs) else null) ?: positionNow() ?: return false
        if (what == ASK_PAUSE) {
            if (synced) player?.apply(PlayerCommand.Pause)
            pause(at.coerceAtLeast(0L))
        } else {
            val back = (at - 10_000L).coerceAtLeast(0L)
            if (synced) player?.apply(PlayerCommand.SeekTo((back + driver.offsetMs).coerceAtLeast(0L)))
            seek(back)
        }
        return true
    }

    private var typingSaid: TimeMark? = null
    private val typingSeen = mutableMapOf<String, TimeMark>()

    /** While you type, now and then (never what you type). */
    fun typing() {
        if (!stamps || typingSaid?.elapsedNow()?.inWholeMilliseconds?.let { it < 3_000L } == true) return
        typingSaid = timeSource.markNow()
        send(buildJsonObject { put("t", "typing") })
    }

    private fun stoppedTyping(who: String) {
        typingSeen.remove(who)
        _view.update { it.copy(typing = it.typing - who) }
    }

    /** The host says yes to what a friend asked. */
    fun grantAsk() {
        val ask = _view.value.ask ?: return
        dropAsk(ask.id)
        wish(ask.what)
    }

    fun dropAsk(id: Long) = _view.update { if (it.ask?.id == id) it.copy(ask = null) else it }

    /** Manual timing adjustment, ±60 s in small steps; 0 = automatic. */
    fun adjustTiming(offsetMs: Long) {
        val clamped = offsetMs.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)
        _view.update { it.copy(offsetMs = clamped) }
        driver.offsetMs = clamped + soundOffset
        driver.rejoin()
    }

    /** Listens while the video plays and someone else is there: the host tells how it sounds, a friend compares. */
    private fun listenOrNot() {
        val v = _view.value
        val p = player
        val want = soundOk && p != null && checked?.eligibility == Eligibility.Supported && v.connected && v.presence.size > 1
        if (host != v.isHost) {
            host = v.isHost
            scope.launch { soundLock.withLock { soundOut.reset(); soundMatch.reset() } }
        }
        if (want == listening) return
        listening = want
        if (!want) {
            p?.listen(null)
            ears?.cancel()
            ears = null
            return
        }
        ears = scope.launch(kotlinx.coroutines.Dispatchers.Default) {
            val marks = SoundMarks { at, m -> if (host) soundOut.frame(at, m) else soundMatch.mine(at, m) }
            for ((at, samples, rate) in heard) soundLock.withLock { marks.hear(at, samples, samples.size, rate) }
        }
        p?.listen { at, samples, count, rate -> heard.trySend(Triple(at, samples.copyOf(count), rate)) }
    }

    private fun stopListening(p: WatchPartyPlayer?) {
        if (!listening) return
        listening = false
        p?.listen(null)
        ears?.cancel()
        ears = null
    }

    /** Another video: what was found for the last one says nothing about it. */
    private fun forgetSound() {
        soundOffset = 0L
        newOffset = null
        driver.offsetMs = _view.value.offsetMs
        scope.launch { soundLock.withLock { soundOut.reset(); soundMatch.reset() } }
    }

    private fun saySound(at: Double, code: ByteArray) {
        val v = _view.value
        if (!v.isHost || !v.connected || !soundOk || v.state?.playing != true) return
        val party = at - driver.offsetMs
        if (party < 0) return
        send(buildJsonObject { put("t", "sound"); put("at", party.toLong()); put("code", Base64.encode(code)) })
    }

    internal fun foundBySound(later: Double) {
        if (_view.value.isHost) return
        val found = later.toLong()
        val off = abs(found - soundOffset)
        if (off < SOUND_CLOSE_MS) { newOffset = null; _view.update { it.copy(bySound = true) }; return }
        // the first one is taken at once; later ones only when they come twice, so one odd moment changes nothing
        val again = newOffset?.let { abs(it - found) < SOUND_CLOSE_MS } == true
        if (_view.value.bySound && !again) { newOffset = found; return }
        newOffset = null
        soundOffset = found
        driver.offsetMs = found + _view.value.offsetMs
        _view.update { it.copy(bySound = true) }
    }

    /** Resync: back to the party's position now (keeps any manual adjustment). */
    fun resync() {
        driver.rejoin()
        _view.update { it.copy(behindMs = null, notice = null) }
    }
    /**
     * You just used a button, and the server hasn't answered yet: until then the party's last word is older than yours.
     * Without this, a tap on pause was undone for a moment (the party was still "playing"), and the picture went on.
     */
    private var actedAt: TimeMark? = null
    private var actedSeq = 0L
    private var retold = false
    private var hangUp: (() -> Unit)? = null
    /** A party started from the player: it begins where the host's video is, not at the start. */
    private var fromHere: TimeMark? = null
    fun startFromHere() { fromHere = timeSource.markNow() }

    // ---- the host closes the show
    private var hostWatched = false
    private var hostGoneAt: TimeMark? = null
    private var lastAction: String? = null

    /** You host and close the player: the show stops for everyone, right where you are. */
    fun leaveShow() {
        val v = _view.value
        if (!v.isHost || v.state?.playing != true) return
        val at = player?.snapshot()?.takeIf { verified(it) }?.let { (it.positionMs - driver.offsetMs).coerceAtLeast(0L) } ?: positionNow() ?: return
        acted()
        pause(at)
    }

    /** "Keep watching": this player goes on by itself, out of the party. */
    fun goOnAlone() {
        val p = player
        attachPlayer(null, null)
        _view.update { it.copy(hostLeft = false) }
        p?.apply(PlayerCommand.SetSpeed(1f))
        p?.apply(PlayerCommand.Play)
    }

    /** Looked at a few times a second; true while the show has to stand still because the host is gone. */
    private fun hostGone(state: PartyState, p: WatchPartyPlayer): Boolean {
        val v = _view.value
        val host = v.presence.firstOrNull { it.id == state.host }
        val there = host != null && host.status != "away"
        if (there) hostWatched = true
        if (v.isHost || there || !hostWatched) {
            hostGoneAt = null
            if (v.hostLeft) {
                _view.update { it.copy(hostLeft = false) }
                driver.rejoin()
            }
            return false
        }
        val since = hostGoneAt ?: timeSource.markNow().also { hostGoneAt = it }
        val patience = when {
            lastAction == "episode" -> 60_000L // they're looking for their next episode
            host == null && !state.hostAway -> 15_000L // perhaps only their connection
            state.playing -> 5_000L
            else -> 1_500L
        }
        if (!v.hostLeft && since.elapsedNow().inWholeMilliseconds >= patience) {
            p.apply(PlayerCommand.Pause)
            _view.update { it.copy(hostLeft = true) }
        }
        return _view.value.hostLeft
    }
    private fun acted() {
        if (!_view.value.canControl) return
        actedAt = timeSource.markNow()
        actedSeq = _view.value.state?.seq ?: 0L
        retold = false
    }

    /** Connected again: what you did meanwhile, unless someone changed something since. */
    private fun tellAgain(state: PartyState?) {
        if (actedAt == null) return
        actedAt = timeSource.markNow()
        val snapshot = player?.snapshot()
        if (state == null || state.seq != actedSeq || !verified(snapshot) || snapshot == null || !_view.value.canControl) {
            actedAt = null
            return
        }
        val at = (snapshot.positionMs - driver.offsetMs).coerceAtLeast(0L)
        if (snapshot.isPlaying) play(at) else pause(at)
    }

    private fun answered(state: PartyState): Boolean {
        val at = actedAt ?: return true
        if (!_view.value.connected) return false
        if (onTheWay <= 0) actedAt = null
        else if (at.elapsedNow().inWholeMilliseconds > UNANSWERED_MS) {
            // no answer at all: this connection is dead, and what you did went nowhere. A new one, and tell it again (see hello)
            if (retold) { actedAt = null; retold = false } else { retold = true; hangUp?.invoke() }
        }
        return actedAt == null
    }

    /**
     * The app's player reports what the viewer did with its own controls. The host's actions go
     * to the party; a viewer without control simply falls behind and can rejoin.
     */
    fun onLocalPlay(positionMs: Long) {
        acted()
        val v = _view.value
        if (v.canControl) play(positionMs) else rejoin()
    }

    fun onLocalPause(positionMs: Long) {
        acted()
        val v = _view.value
        if (v.canControl) pause(positionMs) else driver.goBehind()
    }

    fun onLocalSeek(positionMs: Long) {
        acted()
        val v = _view.value
        if (v.canControl) seek(positionMs) else driver.goBehind()
    }

    fun rejoin() {
        driver.rejoin()
        _view.update { it.copy(behindMs = null) }
    }

    // -------------------------------------------------------------- player

    /**
     * Starts driving the app's player (call when the player opens; null when it closes) with the
     * source that was checked on the device by [SourceEligibility.checkSource]. Nothing is synced
     * unless that check said "supported" AND the player reports the same source key. An
     * unsupported source isn't synced at all: the player is left alone and the person stays in
     * the party and chat.
     */
    fun attachPlayer(player: WatchPartyPlayer?, source: CheckedSource?) {
        stopListening(this.player)
        if (source?.key != this.checked?.key) { forgetSound(); _view.update { it.copy(bySound = false) } }
        this.player = player
        this.checked = source
        driving?.cancel()
        if (_view.value.waitingForHost) _view.update { it.copy(waitingForHost = false) }
        driver.reset()
        driver.offsetMs = _view.value.offsetMs + soundOffset
        val unsupported = (eligibility as? Eligibility.Unsupported)?.reason
        _view.update { it.copy(unsupported = unsupported, syncStatus = if (unsupported != null) SyncStatus.UnsupportedSource else SyncStatus.Synchronizing, behindMs = null) }
        if (player == null || unsupported != null) {
            lastStatus = null
            reportStatus(force = true)
            return
        }
        driving = scope.launch {
            var lastSeek: TimeMark? = null
            var lastHeartbeat = timeSource.markNow()
            var holding = false
            var lastAlign: TimeMark? = null
            var seekStarted: TimeMark? = null
            var seekLoaded = false
            var hostLoadingSince: TimeMark? = null
            var released: Pair<TimeMark, Long>? = null
            while (isActive) {
                val state = _view.value.state
                val p = this@WatchPartySession.player ?: break
                if (state != null) {
                    val snapshot = p.snapshot()
                    if (!verified(snapshot)) {
                        // The player switched to a source that hasn't been checked (or the key is
                        // missing): stop syncing at once and wait for updateSource().
                        if (!holding) {
                            holding = true
                            if (driver.correcting) p.apply(PlayerCommand.SetSpeed(state.rate))
                            driver.reset()
                            _view.update { it.copy(syncStatus = SyncStatus.UnsupportedSource, unsupported = Eligibility.Reason.SourceChanged, behindMs = null) }
                            reportStatus(force = true)
                        }
                        delay(TICK_MS)
                        continue
                    }
                    if (holding) {
                        holding = false
                        _view.update { it.copy(unsupported = null) }
                        lastStatus = null
                    }
                    val since = fromHere
                    if (since != null) {
                        val v = _view.value
                        if (v.you != null && !v.isHost) fromHere = null
                        else {
                            // until the server knows this place, nothing may pull the host's video back to 0:00
                            if (v.connected && v.you != null && !snapshot.isLoading && (clock.isSynced || since.elapsedNow().inWholeMilliseconds > 3_000L)) {
                                fromHere = null
                                acted()
                                val at = (snapshot.positionMs - driver.offsetMs).coerceAtLeast(0L)
                                if (snapshot.isPlaying) play(at) else pause(at)
                            }
                            delay(TICK_MS / 2)
                            continue
                        }
                    }
                    if (hostGone(state, p)) {
                        delay(TICK_MS)
                        continue
                    }
                    if (!answered(state)) {
                        delay(TICK_MS / 2)
                        continue
                    }
                    startNextWhenReady()
                    gather(state, snapshot)
                    listenOrNot()
                    val v = _view.value
                    seekStarted?.let { mark ->
                        val took = mark.elapsedNow().inWholeMilliseconds
                        if (snapshot.isLoading) seekLoaded = true
                        else if (seekLoaded || took > 1_000L) {
                            val cost = if (seekLoaded) took.coerceAtMost(PartySync.MAX_SEEK_LEAD_MS) else 0L
                            seekLead = if (!leadLearned) cost else (seekLead + cost) / 2
                            leadLearned = true
                            seekStarted = null
                        }
                    }
                    // The host's video is loading: wait for it (20 s at most), then carry on from where the host is.
                    val hostLoading = !v.isHost && state.playing && !driver.behind && v.presence.firstOrNull { it.id == state.host }?.status == "buffering"
                    if (hostLoading) {
                        val since = hostLoadingSince ?: timeSource.markNow().also { hostLoadingSince = it }
                        val waited = since.elapsedNow().inWholeMilliseconds
                        if (waited in 700L..20_000L) {
                            if (!v.waitingForHost) {
                                p.apply(PlayerCommand.Pause)
                                _view.update { it.copy(waitingForHost = true) }
                            }
                            delay(TICK_MS)
                            continue
                        }
                    } else hostLoadingSince = null
                    if (v.waitingForHost) {
                        // the host says where the party is now right after loading: give that a moment to arrive
                        val r = released ?: (timeSource.markNow() to state.seq).also { released = it }
                        if (state.seq == r.second && r.first.elapsedNow().inWholeMilliseconds < 1_000L) {
                            delay(TICK_MS / 2)
                            continue
                        }
                        released = null
                        _view.update { it.copy(waitingForHost = false) }
                        driver.rejoin()
                    }
                    val now = serverNow()
                    val commands = driver.step(state, snapshot, now, lastSeek?.elapsedNow()?.inWholeMilliseconds, leads = v.isHost, mine = state.by != null && state.by == v.you, seekLeadMs = seekLead)
                    val align = driver.alignTo
                    val waited = lastAlign?.elapsedNow()?.inWholeMilliseconds ?: Long.MAX_VALUE
                    // a little: now and then. A lot (their video had to load): soon, so nobody waits in the wrong place
                    if (align != null && waited >= if (abs(align - PartySync.expectedPositionMs(state, now)) > 120L) 700L else 3_000L) {
                        lastAlign = timeSource.markNow()
                        control("seek", align, moving = true)
                    }
                    for (c in commands) {
                        p.apply(c)
                        if (c is PlayerCommand.SeekTo) {
                            lastSeek = timeSource.markNow()
                            lastSeekMark = lastSeek
                            if (state.playing) {
                                seekStarted = lastSeek
                                seekLoaded = false
                            }
                        }
                    }
                    val status = syncStatusFor(snapshot, state)
                    if (status != _view.value.syncStatus) _view.update { it.copy(syncStatus = status) }
                    val behindMs = if (driver.behind) (PartySync.expectedPositionMs(state, now, snapshot.durationMs) - snapshot.positionMs).coerceAtLeast(0L) else null
                    if (behindMs != _view.value.behindMs) _view.update { it.copy(behindMs = behindMs?.let { ms -> ms / 1000 * 1000 }) }
                    val heartbeat = lastHeartbeat.elapsedNow().inWholeMilliseconds >= HEARTBEAT_MS
                    if (reportStatus(force = heartbeat)) lastHeartbeat = timeSource.markNow()
                }
                delay(TICK_MS)
            }
        }
    }

    /** Sends the viewer's status when it changes (and as a slow heartbeat). Returns true if sent. */
    private fun reportStatus(force: Boolean): Boolean {
        val raw = player?.snapshot()
        // Position and length are only sent for the verified source.
        val snapshot = if (verified(raw)) raw else null
        val status = when {
            player != null && snapshot == null -> "unsupported"
            snapshot == null -> "away"
            snapshot.isLoading && _view.value.state?.playing == true -> "buffering"
            snapshot.isLoading -> "loading"
            snapshot.isPlaying -> "playing"
            else -> "paused"
        }
        val copy = snapshot?.copy.orEmpty()
        if (!force && status == lastStatus && copy == lastCopy) return false
        lastStatus = status
        lastCopy = copy
        send(buildJsonObject {
            put("t", "status"); put("status", status)
            snapshot?.let {
                put("positionMs", it.positionMs)
                if (it.durationMs > 0L) put("durationMs", it.durationMs)
                it.quality?.let { q -> put("quality", q) }
                if (copy.isNotEmpty()) put("copy", JsonArray(copy.map(::JsonPrimitive)))
                it.family?.let { f -> put("family", f) }
            }
        })
        return true
    }

    /**
     * The source changed (another stream, plugin, quality or episode): call with the new check
     * every time. Until it arrives, the loop above already holds sync because the player's source
     * key no longer matches. Switching to an unsupported source stops sync for this person only.
     */
    fun updateSource(source: CheckedSource) {
        if (source == checked) return
        val p = player
        if (p != null && eligibility == Eligibility.Supported && source.eligibility is Eligibility.Unsupported) {
            // Hand the player back in a normal state (no leftover speed nudge).
            p.apply(PlayerCommand.SetSpeed(_view.value.state?.rate ?: 1f))
        }
        attachPlayer(p, source)
    }

    private fun syncStatusFor(snapshot: PlayerSnapshot, state: PartyState): SyncStatus {
        val v = _view.value
        val mine = v.presence.firstOrNull { it.id == v.you }
        return when {
            eligibility is Eligibility.Unsupported -> SyncStatus.UnsupportedSource
            snapshot.isLoading -> SyncStatus.Buffering
            !clock.isSynced -> SyncStatus.TimingUncertain
            mine?.version == "different" -> SyncStatus.DifferentVersion
            driver.behind -> SyncStatus.Synchronizing
            driver.correcting || (lastSeekMark?.elapsedNow()?.inWholeMilliseconds ?: Long.MAX_VALUE) < PartySync.SEEK_SETTLE_MS -> SyncStatus.Synchronizing
            else -> SyncStatus.InSync
        }
    }

    private fun serverNow(): Long = clock.nowMs(lastServerMs + lastServerMark.elapsedNow().inWholeMilliseconds)

    // -------------------------------------------------------------- connection

    private suspend fun connectLoop() {
        var attempt = 0
        var steady = { false }
        while (scope.isActive) {
            try {
                opener.open("/v1/parties/$partyId/live") {
                    val opened = timeSource.markNow()
                    steady = { opened.elapsedNow().inWholeMilliseconds > 10_000L }
                    pendingSync.clear()
                    _view.update { it.copy(connected = true, notice = null) }
                    val ws = this
                    hangUp = { ws.cancel() }
                    // buttons used while offline: what they came to is told once connected (tellAgain), not each of them
                    val keep = generateSequence { sendQueue.tryReceive().getOrNull() }.filterNot { "\"t\":\"control\"" in it }.toList()
                    keep.forEach { sendQueue.trySend(it) }
                    onTheWay = 0
                    var heard = timeSource.markNow()
                    val sender = launch { for (text in this@WatchPartySession.sendQueue) send(Frame.Text(text)) }
                    val keepAlive = launch {
                        // Clock samples: a quick burst, then one every two minutes. Keep-alive pings are
                        // answered by Cloudflare without waking the party (no billed duration).
                        for (n in 1..10) {
                            sample(n)
                            delay(300)
                        }
                        var n = 11
                        while (isActive) {
                            delay(PING_MS)
                            val asked = timeSource.markNow()
                            send(Frame.Text("ping")) // answered by the server without waking the party
                            if (n % 12 == 0) sample(n)
                            n++
                            // a connection can die without a word (another Wi-Fi, a phone that slept): don't wait for minutes
                            delay(ANSWER_MS)
                            if (heard.elapsedNow() > asked.elapsedNow()) ws.cancel()
                        }
                    }
                    lastStatus = null
                    reportStatus(force = true)
                    try {
                        for (frame in incoming) {
                            heard = timeSource.markNow()
                            if (frame is Frame.Text) handle(frame.readText())
                        }
                    } finally {
                        sender.cancel()
                        keepAlive.cancel()
                    }
                }
            } catch (e: CancellationException) {
                // stopped by us, or only this connection (see keepAlive)
                if (!currentCoroutineContext().isActive) throw e
            } catch (_: Exception) {
                // dropped or refused; retry below
            }
            _view.update { it.copy(connected = false) }
            if (_view.value.ended || _view.value.removed) return
            // a server that lets us in and drops us right away gets longer and longer pauses too
            if (steady()) attempt = 0
            steady = { false }
            attempt++
            delay(minOf(10_000L, 300L shl minOf(attempt - 1, 6)) + Random.nextLong(0, 300))
        }
    }

    private fun sample(n: Int) {
        pendingSync[n] = timeSource.markNow()
        sendQueue.trySend(buildJsonObject { put("t", "sync"); put("n", n) }.toString())
    }

    internal fun handle(text: String) {
        if (text == "pong") return
        val msg = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        msg["serverMs"]?.jsonPrimitive?.long?.let {
            lastServerMs = it
            lastServerMark = timeSource.markNow()
        }
        if (msg["type"]?.jsonPrimitive?.content == "changed") {
            typingSeen.clear()
            _view.update { it.copy(chatVersion = it.chatVersion + 1, typing = emptyList()) }
            return
        }
        when (msg["t"]?.jsonPrimitive?.content) {
            "sync" -> {
                val n = msg["n"]?.jsonPrimitive?.content?.toIntOrNull() ?: return
                val sentAt = pendingSync.remove(n) ?: return
                msg["serverMs"]?.jsonPrimitive?.long?.let { clock.addSample(it, sentAt) }
            }
            "hello", "snapshot" -> {
                val state = msg["state"]?.let { json.decodeFromJsonElement(PartyState.serializer(), it) }
                val presence = presenceOf(msg)
                stamps = msg["stamps"]?.jsonPrimitive?.content == "true"
                soundOk = msg["sound"]?.jsonPrimitive?.content == "true"
                driver.reset()
                _view.update { it.copy(state = state, presence = presence ?: it.presence, you = msg["you"]?.jsonPrimitive?.content ?: it.you) }
                tellAgain(state)
            }
            "state" -> {
                val state = msg["state"]?.let { json.decodeFromJsonElement(PartyState.serializer(), it) } ?: return
                if (state.by == _view.value.you && msg["action"]?.jsonPrimitive?.content.let { it == "play" || it == "pause" || it == "seek" } && onTheWay > 0) onTheWay--
                val current = _view.value.state
                if (current != null && state.seq < current.seq) return
                val notice = when (msg["action"]?.jsonPrimitive?.content) {
                    "host_away" -> "The host disconnected. Playback paused."
                    "host_back" -> "The host is back."
                    "host" -> if (state.host == _view.value.you) "You're the host now." else "The host changed."
                    "ready_check" -> "Ready check: are you ready?"
                    "episode" -> state.episode?.let { "Next: season ${it.season}, episode ${it.episode}" }
                    else -> null
                }
                lastAction = msg["action"]?.jsonPrimitive?.content?.takeIf { it != "next" && it != "next_ready" && it != "settings" } ?: lastAction
                if (current != null && current.host != state.host) hostWatched = false
                _view.update { it.copy(state = state, notice = notice ?: it.notice) }
            }
            "presence" -> presenceOf(msg)?.let { p -> _view.update { it.copy(presence = p) } }
            "reaction" -> {
                val emoji = msg["emoji"]?.jsonPrimitive?.content?.takeIf { it in REACTIONS } ?: return
                val from = msg["from"]?.jsonPrimitive?.content ?: return
                val r = PartyReaction(++reactionSeq, from, emoji)
                _view.update { it.copy(reactions = (it.reactions + r).takeLast(12)) }
                scope.launch {
                    delay(REACTION_MS)
                    _view.update { v -> v.copy(reactions = v.reactions.filter { it.id != r.id }) }
                }
            }
            "ask" -> {
                val from = msg["from"]?.jsonPrimitive?.content ?: return
                val what = msg["what"]?.jsonPrimitive?.content?.takeIf { it == ASK_PAUSE || it == ASK_BACK } ?: return
                val ask = PartyAsk(++askSeq, from, what)
                _view.update { v ->
                    // your own wish, or one you can't grant, or the show is paused already
                    if (from == v.you || !v.canControl || (what == ASK_PAUSE && v.state?.playing != true)) v else v.copy(ask = ask)
                }
            }
            "sound" -> {
                if (_view.value.isHost || !listening) return
                val at = msg["at"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: return
                val code = runCatching { Base64.decode(msg["code"]?.jsonPrimitive?.content ?: return) }.getOrNull() ?: return
                scope.launch(kotlinx.coroutines.Dispatchers.Default) { soundLock.withLock { soundMatch.host(at, code) } }
            }
            "typing" -> {
                val from = msg["from"]?.jsonPrimitive?.content ?: return
                if (from == _view.value.you) return
                val mark = timeSource.markNow()
                typingSeen[from] = mark
                _view.update { v -> if (from in v.typing) v else v.copy(typing = v.typing + from) }
                // clears itself: the "stopped" could get lost
                scope.launch {
                    delay(5_000)
                    if (typingSeen[from] == mark) stoppedTyping(from)
                }
            }
            "error" -> {
                if (onTheWay > 0) onTheWay-- // refused: not coming
                _view.update { it.copy(notice = msg["message"]?.jsonPrimitive?.content) }
            }
            "ended" -> _view.update { it.copy(ended = true, state = it.state?.copy(ended = true, playing = false)) }
            "kicked" -> _view.update { it.copy(removed = true) }
        }
    }

    private fun presenceOf(msg: JsonObject): List<PartyPresence>? =
        (msg["presence"] ?: msg["members"])?.jsonArray?.mapNotNull {
            runCatching { json.decodeFromJsonElement(PartyPresence.serializer(), it) }.getOrNull()
        }

    companion object {
        val REACTIONS = listOf("like", "love", "laugh", "wow", "sad", "fire", "clap", "think")
        /** After this long the next episode starts anyway. */
        const val GATHER_MS = 45_000L
        const val REACTION_MS = 3_200L
        const val ASK_PAUSE = "pause"
        const val ASK_BACK = "back"
        const val ASK_EVERY_MS = 5_000L
        const val MAX_OFFSET_MS = 60_000L
        /** Nearer than this by sound is together. */
        const val SOUND_CLOSE_MS = 45L
        const val TICK_MS = 250L
        const val HEARTBEAT_MS = 120_000L
        const val PING_MS = 10_000L
        const val ANSWER_MS = 5_000L
        /** A change that got no answer after this long never arrived. */
        const val UNANSWERED_MS = 2_500L
    }
}

/** What each person sees about their own sync. */
enum class SyncStatus(val label: String) {
    InSync("In sync"),
    Buffering("Buffering"),
    Synchronizing("Synchronizing"),
    DifferentVersion("Different version"),
    TimingUncertain("Timing uncertain"),
    UnsupportedSource("Unsupported source"),
}

data class PartyReaction(val id: Long, val from: String, val emoji: String)
