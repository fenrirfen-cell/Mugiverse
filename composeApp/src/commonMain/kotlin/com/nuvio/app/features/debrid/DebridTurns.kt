package com.nuvio.app.features.debrid

import com.nuvio.app.core.sync.SyncClientIdentity
import com.nuvio.app.features.addons.httpPostJson
import com.nuvio.app.features.addons.httpRequestRaw
import com.nuvio.app.features.profiles.ProfilePinCrypto
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.epochMs
import com.nuvio.app.friends.FriendsConfig
import com.nuvio.app.voyage.VoyageBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Plain rules, no network: which service a link plays with, and the fingerprint your own devices share for it. */
object DebridTurnRules {
    private val glyph = "[+⚡✅☁⬇]"
    private val services = listOf(
        Triple(DebridProviders.REAL_DEBRID_ID, "RD", "real-?debrid"),
        Triple(DebridProviders.TORBOX_ID, "TB", "torbox"),
        Triple(DebridProviders.PREMIUMIZE_ID, "PM", "premiumize"),
    ).map { (id, short, full) ->
        // "[RD+] Torrentio", "[RD⚡] Comet", "RD ⚡ MediaFusion", "⚡RD", "Real-Debrid 4K"; never a bare "RD" inside a file name
        id to Regex("(?i)\\[\\s*$short(?![a-z0-9])[^\\]]{0,14}\\]|(?:^|[\\s|(])$short\\s?$glyph|$glyph\\uFE0F?\\s?$short(?![a-z0-9])|(?<![a-z0-9])$full(?![a-z0-9])")
    }
    private val addresses = listOf(
        DebridProviders.REAL_DEBRID_ID to Regex("(?i)[/.=]real-?debrid(?:[/.=]|$)"),
        DebridProviders.TORBOX_ID to Regex("(?i)[/.=]torbox(?:[/.=]|$)|\\.tb-cdn\\."),
        DebridProviders.PREMIUMIZE_ID to Regex("(?i)[/.=]premiumize(?:[/.=]|$)|\\.energycdn\\."),
    )

    /** From what the link says about itself; null when it doesn't say, or names more than one service. */
    fun fromText(text: String?): String? {
        val t = text?.takeIf { it.isNotBlank() } ?: return null
        return services.filter { it.second.containsMatchIn(t) }.singleOrNull()?.first
    }

    fun fromUrl(url: String?): String? {
        val u = url?.takeIf { it.startsWith("http", true) }?.substringBefore('?') ?: return null
        val from = "." + u.substringAfter("://")
        return addresses.filter { it.second.containsMatchIn(from) }.singleOrNull()?.first
    }

    fun serviceOf(stream: StreamItem, activeResolver: String?): String? =
        DebridProviders.byId(stream.clientResolve?.service)?.id
            ?: activeResolver?.takeIf { stream.needsLocalDebridResolve && stream.isInstalledAddonStream }
            ?: fromText(stream.name) ?: fromText(stream.title) ?: fromUrl(stream.url)

    /** "https://site/config/manifest.json" and "stremio://site/config" are the same add-on. */
    fun addonKey(manifestUrl: String): String =
        manifestUrl.trim().replaceFirst(Regex("^(?i)stremio://"), "https://").substringBefore("/manifest.json").trimEnd('/')

    /** The phone's add-on ids end with the add-on's address. */
    fun addonUrl(addonId: String?): String? =
        addonId?.takeIf { it.startsWith("addon:") }?.let { id -> Regex("(?i)(https?|stremio)://").find(id)?.let { id.substring(it.range.first) } }

    // One-way fingerprints: the server can't learn an address, key or account from them.
    fun addonPrint(provider: String, manifestUrl: String): String = print("addon", provider, addonKey(manifestUrl))
    fun accountPrint(provider: String, account: String): String = print("account", provider, account.trim().lowercase())
    private fun print(kind: String, provider: String, what: String) = ProfilePinCrypto.sha256Hex("mugi-debrid|1|$kind|$provider|$what")
}

/**
 * Debrid at home (owner-approved mockup, Dec 22): your own devices tell each other which debrid service is playing, so a
 * second one doesn't start the same service from another internet connection (Real-Debrid can block an account for that).
 * Links of a service that's in use are greyed out and auto-play skips them. Only fingerprints and this device's name are
 * sent; never a key, an address or a title.
 */
object DebridTurns {
    /** Who is playing with a service: [away] = on another internet connection, [here] = on this one (no problem). */
    data class InUse(val away: String? = null, val here: String? = null)
    /** Off until switched on: nothing is sent before that. */
    data class Choice(val on: Boolean = false, val guarded: Set<String> = setOf(DebridProviders.REAL_DEBRID_ID))

    private const val CHOICE_KEY = "mugi_debrid_turns"
    private const val PRINTS_KEY = "mugi_debrid_prints"
    private const val FRESH_MS = 8_000L
    private const val RENEW_MS = 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true }
    private val _inUse = MutableStateFlow<Map<String, InUse>>(emptyMap())
    val inUse: StateFlow<Map<String, InUse>> = _inUse.asStateFlow()
    private val _choice = MutableStateFlow(Choice())
    val choice: StateFlow<Choice> = _choice.asStateFlow()
    /** Service to the fingerprints of it that this device has seen (an account, or the add-ons that play with it). */
    private val prints = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    private val resolved = MutableStateFlow<Map<String, String>>(emptyMap())
    @kotlin.concurrent.Volatile private var loaded = false
    @kotlin.concurrent.Volatile private var asked = 0L
    @kotlin.concurrent.Volatile private var accountsAsked = 0L

    /** Set by the Android app ("Fenrir's Fold"). Without it nothing here runs and nothing is sent. */
    var deviceName: (() -> String)? = null
    val available: Boolean get() = FriendsConfig.SERVER_URL.isNotBlank() && deviceName != null
    private val device: String by lazy { ProfilePinCrypto.sha256Hex("mugi-debrid|" + SyncClientIdentity.currentClientId()).take(32) }

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        runCatching {
            VoyageBridge.load(CHOICE_KEY)?.let { raw ->
                val parts = raw.split('|')
                _choice.value = Choice(parts[0] == "1", parts.drop(1).filter { DebridProviders.isSupported(it) }.toSet())
            }
            VoyageBridge.load(PRINTS_KEY)?.let { raw ->
                prints.value = json.parseToJsonElement(raw).jsonObject.mapValues { (_, v) -> (v as JsonArray).mapNotNull { it.jsonPrimitive.contentOrNull }.toSet() }
            }
        }
    }

    fun setChoice(next: Choice) {
        ensureLoaded()
        _choice.value = next
        runCatching { VoyageBridge.save(CHOICE_KEY, (listOf(if (next.on) "1" else "0") + next.guarded).joinToString("|")) }
        refresh(force = true)
    }

    /** Services this device knows about, for the settings page. */
    fun known(settings: DebridSettings): List<DebridProvider> {
        ensureLoaded()
        return DebridProviders.all().filter { settings.apiKeyFor(it.id).isNotBlank() || it.id in prints.value }
    }

    fun serviceOf(stream: StreamItem): String? =
        stream.url?.let { resolved.value[it] } ?: DebridTurnRules.serviceOf(stream, DebridSettingsRepository.uiState.value.activeResolverProviderId)

    /** The name of the device that has [service] right now, when that means "don't play it here". */
    fun takenBy(service: String?, inUse: Map<String, InUse> = _inUse.value, choice: Choice = _choice.value): String? =
        service?.takeIf { available && choice.on && it in choice.guarded }?.let { inUse[it]?.away }

    /** Same, for a link. Also learns which add-on plays with which service. */
    fun takenBy(stream: StreamItem): String? {
        if (!available) return null
        val service = serviceOf(stream) ?: return null
        learn(service, stream.addonId)
        return takenBy(service)
    }

    fun learn(service: String, addonId: String?) {
        ensureLoaded()
        val url = DebridTurnRules.addonUrl(addonId) ?: return
        val print = seen[service + url] ?: DebridTurnRules.addonPrint(service, url).also { p -> seen = seen + (service + url to p) }
        addPrint(service, print)
    }

    @kotlin.concurrent.Volatile private var seen: Map<String, String> = emptyMap()

    private fun addPrint(service: String, print: String) {
        if (print in prints.value[service].orEmpty()) return
        // the newest few: an add-on set up again gets a new address
        prints.update { it + (service to (it[service].orEmpty() + print).toList().takeLast(4).toSet()) }
        runCatching { VoyageBridge.save(PRINTS_KEY, JsonObject(prints.value.mapValues { (_, v) -> JsonArray(v.map(::JsonPrimitive)) }).toString()) }
        refresh(force = true)
    }

    /** A link the app's own resolver made: its address doesn't always say which service it is. */
    fun resolvedWith(service: String, url: String) = resolved.update { (it + (url to service)).entries.toList().takeLast(60).associate { e -> e.key to e.value } }

    // ------------------------------------------------------------------ asking and telling

    fun refresh(force: Boolean = false) {
        ensureLoaded()
        if (!available || !_choice.value.on) { _inUse.value = emptyMap(); return }
        val now = epochMs()
        if (!force && now - asked in 0 until FRESH_MS) return
        asked = now
        scope.launch { runCatching { learnAccounts(); check() } }
    }

    /** Asks now and waits for the answer, but not for long (before a remembered link plays by itself). */
    suspend fun freshen() {
        ensureLoaded()
        if (!available || !_choice.value.on || prints.value.isEmpty()) return
        withTimeoutOrNull(1_500) { try { check() } catch (e: CancellationException) { throw e } catch (_: Exception) { } }
    }

    fun onProfileChanged() {
        loaded = false
        accountsAsked = 0
        prints.value = emptyMap()
        _choice.value = Choice()
        _inUse.value = emptyMap()
    }

    /** While a list of links is on screen. */
    suspend fun watch() {
        while (true) { refresh(); delay(FRESH_MS + 2_000) }
    }

    private suspend fun check() {
        val all = prints.value.flatMap { (service, ps) -> ps.map { it to service } }
        if (all.isEmpty()) return
        val answers = mutableMapOf<String, InUse>()
        all.chunked(4).forEach { some ->
            val body = buildJsonObject { put("device", device); put("ids", JsonArray(some.map { JsonPrimitive(it.first) })) }
            val got = json.parseToJsonElement(httpPostJson("${FriendsConfig.SERVER_URL}/v1/debrid/check", body.toString())).jsonObject["services"]?.jsonObject ?: return
            some.forEach { (print, service) ->
                val v = got[print]?.jsonObject ?: return@forEach
                val before = answers[service] ?: InUse()
                answers[service] = InUse(before.away ?: v["away"]?.jsonPrimitive?.contentOrNull, before.here ?: v["here"]?.jsonPrimitive?.contentOrNull)
            }
        }
        _inUse.value = answers
    }

    /** TorBox and Premiumize connected in the app: the account itself is the same on every device. */
    private suspend fun learnAccounts() {
        val now = epochMs()
        if (now - accountsAsked in 0 until 30 * 60_000L) return
        accountsAsked = now
        val settings = DebridSettingsRepository.snapshot()
        settings.torboxApiKey.trim().takeIf { it.isNotEmpty() }?.let { key ->
            account("https://api.torbox.app/v1/api/user/me", key) { root -> root["data"]?.jsonObject?.let { d -> listOfNotNull(d.text("id"), d.text("email")).takeIf { it.size == 2 }?.joinToString("|") } }
                ?.let { addPrint(DebridProviders.TORBOX_ID, DebridTurnRules.accountPrint(DebridProviders.TORBOX_ID, it)) }
        }
        settings.premiumizeApiKey.trim().takeIf { it.isNotEmpty() }?.let { key ->
            account("https://www.premiumize.me/api/account/info", key) { it.text("customer_id") }
                ?.let { addPrint(DebridProviders.PREMIUMIZE_ID, DebridTurnRules.accountPrint(DebridProviders.PREMIUMIZE_ID, it)) }
        }
    }

    private suspend fun account(url: String, key: String, read: (JsonObject) -> String?): String? = runCatching {
        val r = httpRequestRaw(method = "GET", url = url, headers = mapOf("Authorization" to "Bearer $key", "Accept" to "application/json"), body = "")
        if (r.status in 200..299) read(json.parseToJsonElement(r.body).jsonObject) else null
    }.getOrElse { if (it is CancellationException) throw it else null }

    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    /** Runs while the player plays with [service]; the note ends when the player closes (or by itself minutes later). */
    suspend fun hold(service: String, addonId: String?, onTaken: (String) -> Unit) {
        if (!available) return
        learn(service, addonId)
        if (!_choice.value.on) return
        var told = false
        try {
            while (true) {
                val taken = runCatching { tell("playing", service) }.getOrElse { if (it is CancellationException) throw it else null }
                if (taken != null && !told && service in _choice.value.guarded) { told = true; onTaken(taken) }
                delay(RENEW_MS)
            }
        } finally {
            scope.launch { runCatching { tell("stopped", service) } }
        }
    }

    private suspend fun tell(what: String, service: String): String? {
        var away: String? = null
        prints.value[service].orEmpty().forEach { print ->
            val body = buildJsonObject { put("device", device); put("id", print); if (what == "playing") put("name", deviceName?.invoke().orEmpty()) }
            val got = json.parseToJsonElement(httpPostJson("${FriendsConfig.SERVER_URL}/v1/debrid/$what", body.toString())).jsonObject
            away = away ?: (got["away"] as? JsonPrimitive)?.contentOrNull
        }
        return away
    }
}
