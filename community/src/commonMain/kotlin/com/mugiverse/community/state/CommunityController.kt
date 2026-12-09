package com.mugiverse.community.state

import com.mugiverse.community.CommunityHost
import com.mugiverse.community.ConfirmedProgress
import com.mugiverse.community.api.CommunityApi
import com.mugiverse.community.api.CommunityException
import com.mugiverse.community.keys.CommunityKeys
import com.mugiverse.community.keys.CommunityKeysFactory
import com.mugiverse.community.model.CommunityConfig
import com.mugiverse.community.model.Me
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

sealed interface CommunityState {
    /** Switched off, not configured, or private content is open: Community shows nothing. */
    data class Hidden(val privateContext: Boolean) : CommunityState
    data object Loading : CommunityState
    /** No Community account on this profile yet (or signed out). */
    data class SignedOut(val config: CommunityConfig) : CommunityState
    data class Ready(val me: Me, val config: CommunityConfig) : CommunityState
    /** The owner paused Community. */
    data object Paused : CommunityState
    /** Free daily limit reached or offline: try again later. Nothing else in MugiVerse is affected. */
    data class Resting(val message: String) : CommunityState
}

/**
 * Community's state for the active local profile. Everything is per profile: switching profiles
 * drops the session, caches and key; nothing about one profile reaches another.
 * The session token is kept in memory only; signing in again uses the device key silently.
 */
class CommunityController(
    private val host: CommunityHost,
    private val keysFactory: CommunityKeysFactory,
    private val http: HttpClient,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<CommunityState>(CommunityState.Hidden(false))
    val state: StateFlow<CommunityState> = _state.asStateFlow()

    private var profileKey: String = ""
    private var api: CommunityApi? = null
    private var keys: CommunityKeys? = null
    private var config: CommunityConfig? = null
    private val authLock = Mutex()
    private var watcher: Job? = null

    /** The recovery phrase from sign-up or recovery, shown once and then cleared. */
    private val _pendingPhrase = MutableStateFlow<String?>(null)
    val pendingRecoveryPhrase: StateFlow<String?> = _pendingPhrase.asStateFlow()

    fun start() {
        if (watcher != null) return
        watcher = scope.launch {
            combine(host.enabled, host.localProfileKey, host.privateContextActive) { enabled, profile, hidden -> Triple(enabled, profile, hidden) }
                .distinctUntilChanged()
                .collect { (enabled, profile, hidden) ->
                    if (profile != profileKey) switchProfile(profile)
                    when {
                        hidden -> _state.value = CommunityState.Hidden(privateContext = true)
                        !enabled || host.serverUrl == null -> _state.value = CommunityState.Hidden(privateContext = false)
                        _state.value is CommunityState.Hidden -> refresh()
                    }
                }
        }
    }

    private fun switchProfile(profile: String) {
        profileKey = profile
        api = host.serverUrl?.let { CommunityApi(it, http) }
        keys = keysFactory.forProfile(profile)
        config = null
        _pendingPhrase.value = null
        _state.value = CommunityState.Hidden(false)
    }

    /** (Re)loads config and signs in silently with this profile's device key if it has an account. */
    fun refresh() {
        scope.launch {
            _state.value = CommunityState.Loading
            _state.value = try {
                val api = api ?: return@launch
                if (api.status().paused) {
                    CommunityState.Paused
                } else {
                    val cfg = api.config().also { config = it }
                    if (silentSignIn()) CommunityState.Ready(api.me(), cfg) else CommunityState.SignedOut(cfg)
                }
            } catch (e: CommunityException) {
                failureState(e)
            }
        }
    }

    private fun failureState(e: CommunityException): CommunityState = when {
        e.paused -> CommunityState.Paused
        else -> CommunityState.Resting(if (e.code == "offline") e.message else "Community is resting right now. Please try again later.")
    }

    private suspend fun silentSignIn(): Boolean = authLock.withLock {
        val api = api ?: return false
        val keys = keys ?: return false
        try {
            val challenge = api.challenge("login")
            val result = api.login(challenge.id, keys.publicKey(), keys.sign(challenge.message))
            api.token = result.token
            true
        } catch (e: CommunityException) {
            if (e.code == "no_account") false else throw e
        }
    }

    /**
     * Runs a Community call, signing in again once if the 12-hour session expired. Paused and
     * resting states are reflected in [state]; other refusals are rethrown for the screen to show.
     */
    suspend fun <T> call(block: suspend (CommunityApi) -> T): T {
        val api = api ?: throw CommunityException(0, "offline", "Community isn't set up.")
        return try {
            block(api)
        } catch (e: CommunityException) {
            when {
                e.signedOut && silentSignIn() -> block(api)
                e.paused || e.resting -> {
                    _state.value = failureState(e)
                    throw e
                }
                else -> throw e
            }
        }
    }

    suspend fun handleAvailable(handle: String) = call { it.handleAvailable(handle) }

    /** Sign-up. Birth year and month are sent once for the age check and not kept by the app. */
    suspend fun register(handle: String, avatar: String, birthYear: Int, birthMonth: Int) {
        val cfg = config ?: throw CommunityException(0, "offline", "Community isn't ready.")
        val api = api ?: return
        val keys = keys ?: return
        val turnstile = host.turnstileToken() ?: throw CommunityException(403, "turnstile", "Please complete the check.")
        val challenge = api.challenge("register")
        val result = api.register(challenge.id, keys.publicKey(), keys.sign(challenge.message), handle, avatar, birthYear, birthMonth, cfg.versions, turnstile)
        api.token = result.token
        _pendingPhrase.value = result.recoveryPhrase
        _state.value = CommunityState.Ready(result.me, cfg)
    }

    /** Moves an existing account to this profile's key using its recovery phrase. */
    suspend fun recover(phrase: String) {
        val cfg = config ?: throw CommunityException(0, "offline", "Community isn't ready.")
        val api = api ?: return
        val keys = keys ?: return
        val turnstile = host.turnstileToken() ?: throw CommunityException(403, "turnstile", "Please complete the check.")
        val challenge = api.challenge("recover")
        val result = api.recover(challenge.id, keys.publicKey(), keys.sign(challenge.message), phrase, turnstile)
        api.token = result.token
        _pendingPhrase.value = result.recoveryPhrase
        _state.value = CommunityState.Ready(result.me, cfg)
    }

    fun recoveryPhraseSaved() {
        _pendingPhrase.value = null
    }

    fun updateMe(me: Me) {
        val cfg = config ?: return
        _state.value = CommunityState.Ready(me, cfg)
    }

    suspend fun signOut(everywhere: Boolean) {
        runCatching { call { if (everywhere) it.revokeAll() else it.logout() } }
        api?.token = null
        config?.let { _state.value = CommunityState.SignedOut(it) }
    }

    suspend fun deleteAccount() {
        call { it.deleteAccount() }
        api?.token = null
        keys?.reset()
        config?.let { _state.value = CommunityState.SignedOut(it) }
    }

    // ------------------------------------------------------------ Spoiler Shield progress (device only)

    /** Cinema progress from the app first; otherwise the reader's own local picker value. Never uploaded. */
    suspend fun progressFor(mediaKey: String): ConfirmedProgress? =
        host.confirmedProgress(mediaKey) ?: localProgress(mediaKey)

    fun localProgress(mediaKey: String): ConfirmedProgress? {
        val raw = host.localStore(profileKey).get("progress:$mediaKey") ?: return null
        return runCatching { localJson.decodeFromString(StoredProgress.serializer(), raw).toProgress() }.getOrNull()
    }

    fun setLocalProgress(mediaKey: String, progress: ConfirmedProgress?) {
        host.localStore(profileKey).put("progress:$mediaKey", progress?.let { localJson.encodeToString(StoredProgress.serializer(), StoredProgress.of(it)) })
    }

    // ------------------------------------------------------------ owner/moderator confirmation

    val keysForStepUp get() = keys?.stepUp

    suspend fun stepUp(): Boolean {
        val step = keys?.stepUp ?: return false
        return call { api ->
            val challenge = api.challenge("step_up")
            val signature = step.sign(challenge.message, "Confirm it's you", "Opening the Moderation Center") ?: return@call false
            api.stepUp(challenge.id, signature)
            true
        }
    }

    suspend fun claimOwner(code: String): Boolean {
        val step = keys?.stepUp ?: return false
        return call { api ->
            val challenge = api.challenge("owner_claim")
            val key = step.publicKey()
            val signature = step.sign(challenge.message, "Confirm it's you", "Setting up owner access") ?: return@call false
            updateMe(api.claimOwner(code, challenge.id, key, signature))
            true
        }
    }

    suspend fun registerModeratorKey(): Boolean {
        val step = keys?.stepUp ?: return false
        return call { api ->
            val challenge = api.challenge("step_up_key")
            val key = step.publicKey()
            val signature = step.sign(challenge.message, "Confirm it's you", "Setting up your moderator key") ?: return@call false
            api.registerStepUpKey(challenge.id, key, signature)
            true
        }
    }

    private val localJson = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class StoredProgress(
        val version: String? = null, val season: Int? = null, val episode: Int? = null,
        val volume: Int? = null, val chapter: Double? = null, val finished: Boolean = false,
    ) {
        fun toProgress() = ConfirmedProgress(version, season, episode, volume, chapter, finished)
        companion object {
            fun of(p: ConfirmedProgress) = StoredProgress(p.version, p.season, p.episode, p.volume, p.chapter, p.finished)
        }
    }
}
