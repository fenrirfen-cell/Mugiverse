package com.nuvio.app.readmode

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

/**
 * Checks whether plugin sources (CloudStream, Aniyomi) actually work: loads the site's home page, and if that gives
 * nothing, tries a search. Working / Slow / Not working, per source — ONE store for every Cinema screen.
 *
 * - Kept on this phone ([install]): per source the most recent ATTEMPT (status, time, how long) and, separately, the
 *   last SUCCESS; real failures in a row; temporary problems in a row; and when the last full check finished. Old
 *   results are never hidden: [info] marks them stale and keeps their real time.
 * - Statuses ([Health]) match the Library's: Online · Slow · Checking · Timed out · No connection · Rate limited ·
 *   Authentication required · Unavailable · Manually disabled · Never checked.
 * - Recovery without opening Sources: [startRecovery] (from the app) re-checks automatically turned-off sources at
 *   most every 6 hours, never while the player is open ([playerOpened]/[playerClosed]), one at a time.
 * - Manual: [checkAll] with [progress]. Background: [refreshIfStale] (when the Sources sheet opens; at most every
 *   6 hours; only old results), plus [recheckTurnedOff].
 * - Temporary problems aren't failures: a run where most sources fail (3+ sources, 80 %+) looks like your internet
 *   and is thrown away; network errors, timeouts and "too many requests" (429) never count toward turning a source
 *   off. A source is turned off only after TWO checks in a row found it not working while others worked; it comes
 *   back on by itself (with its old settings, pin and place in the pinned order) once it works again.
 * - Sources you turned off yourself are never turned back on automatically ([FenrirSourceFlags] clears the
 *   automatic mark on any change you make).
 */
object FenrirSourceHealth {
    /** Older, simpler view still read by some rows: Checking / Working / Slow / Broken. Prefer [info]. */
    enum class Status { Checking, Working, Slow, Broken }

    enum class Health(val label: String, val temporary: Boolean = false) {
        ONLINE("Online"), SLOW("Slow"), CHECKING("Checking"),
        TIMED_OUT("Timed out", true), NO_CONNECTION("No connection", true), RATE_LIMITED("Rate limited", true),
        AUTH_REQUIRED("Authentication required"), VERIFICATION_REQUIRED("Verification required"), ACCESS_BLOCKED("Access blocked"), UNAVAILABLE("Unavailable"),
        MANUALLY_DISABLED("Manually disabled"), NEVER_CHECKED("Never checked"),
    }

    /** Kind of failure for one source in one check. */
    enum class Failure { NONE, SOURCE, NETWORK, TIMEOUT, RATE_LIMIT, AUTH, VERIFICATION, BLOCKED }

    /** Login, human check or refused access: never broken, only held back for a while. */
    private val LOGIN_KIND = setOf(Failure.AUTH, Failure.VERIFICATION, Failure.BLOCKED)
    private val LOGIN_HEALTH = setOf(Health.AUTH_REQUIRED, Health.VERIFICATION_REQUIRED, Health.ACCESS_BLOCKED)

    /**
     * Saved per source. [health]/[at]/[ms] = most recent attempt; [lastOk] = last success (0 = never); [strikes] = real
     * failures in a row; [temp] = temporary problems in a row.
     */
    data class Entry(val health: Health, val at: Long, val strikes: Int, val ms: Long = 0, val lastOk: Long = 0, val temp: Int = 0) {
        val status: Status get() = when (health) {
            Health.ONLINE -> Status.Working
            Health.SLOW -> Status.Slow
            else -> Status.Broken
        }
    }

    /** What every screen shows for a source (same fields as the Library's MugiSourceHealth.Info). */
    data class Info(
        val id: String,
        val health: Health,
        val stale: Boolean,
        val lastAttemptAt: Long?,
        val lastSuccessAt: Long?,
        val ms: Long?,
        val failuresInARow: Int,
        val temporaryInARow: Int,
        /** turned off automatically after real failures (comes back on by itself when it works) */
        val autoDisabled: Boolean,
        val lastStatus: Health?,
        /** held back from automatic searches / stream lookups because it needs a login (not broken, not turned off) */
        val needsLogin: Boolean = false,
    )
    data class Progress(val running: Boolean, val done: Int, val total: Int, val background: Boolean)

    private const val STALE_MS = 24 * 60 * 60 * 1000L

    private val _status = MutableStateFlow<Map<String, Status>>(emptyMap())
    /** Keyed by the home source id ("Anichi", "ay:123…"). Fresh results only (a day). */
    val status: StateFlow<Map<String, Status>> = _status.asStateFlow()

    private val _entries = MutableStateFlow<Map<String, Entry>>(emptyMap())
    /** Every saved result with its own time (also old ones), for "checked 3 h ago" per source. */
    val entries: StateFlow<Map<String, Entry>> = _entries.asStateFlow()

    /** When the last full check finished (epoch ms, kept across restarts); null = never. */
    private val _lastChecked = MutableStateFlow<Long?>(null)
    val lastChecked: StateFlow<Long?> = _lastChecked.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _progress = MutableStateFlow(Progress(false, 0, 0, false))
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    /** The last run was thrown away because most sources failed at once (likely no internet). */
    private val _outage = MutableStateFlow(false)
    val lastRunWasOutage: StateFlow<Boolean> = _outage.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var persist: ((String) -> Unit)? = null
    private var lastBackground: Long = 0

    private fun now() = kotlin.time.Clock.System.now().toEpochMilliseconds()

    // ---------------------------------------------------------------- saving
    // One line per source: id \t health \t at \t strikes \t ms \t lastOk \t temp; "#last" \t epoch; "#bg" \t epoch

    fun install(saved: String?, persist: (String) -> Unit) {
        this.persist = persist
        val map = HashMap<String, Entry>()
        saved.orEmpty().lineSequence().forEach { line ->
            val p = line.split('\t')
            when {
                p.firstOrNull() == "#last" -> _lastChecked.value = p.getOrNull(1)?.toLongOrNull()
                p.firstOrNull() == "#bg" -> lastBackground = p.getOrNull(1)?.toLongOrNull() ?: 0
                p.size >= 4 -> {
                    // older saves used Working / Slow / Broken
                    val h = when (p[1]) {
                        "Working" -> Health.ONLINE
                        "Slow" -> Health.SLOW
                        "Broken" -> Health.UNAVAILABLE
                        "Checking" -> null
                        else -> runCatching { Health.valueOf(p[1]) }.getOrNull()
                    } ?: return@forEach
                    val at = p[2].toLongOrNull() ?: 0
                    map[p[0]] = Entry(
                        h, at, p[3].toIntOrNull() ?: 0, p.getOrNull(4)?.toLongOrNull() ?: 0,
                        p.getOrNull(5)?.toLongOrNull() ?: (if (h == Health.ONLINE || h == Health.SLOW) at else 0), p.getOrNull(6)?.toIntOrNull() ?: 0,
                    )
                }
            }
        }
        _entries.value = map
        publish()
    }

    private fun save() {
        val text = buildString {
            _entries.value.forEach { (k, e) ->
                append(k).append('\t').append(e.health.name).append('\t').append(e.at).append('\t').append(e.strikes)
                    .append('\t').append(e.ms).append('\t').append(e.lastOk).append('\t').append(e.temp).append('\n')
            }
            _lastChecked.value?.let { append("#last\t").append(it).append('\n') }
            append("#bg\t").append(lastBackground).append('\n')
        }
        persist?.invoke(text)
    }

    private val _checkingIds = MutableStateFlow<Set<String>>(emptySet())
    val checkingIds: StateFlow<Set<String>> = _checkingIds.asStateFlow()

    private fun publish(checking: Set<String> = emptySet()) {
        _checkingIds.value = checking
        // old results are not hidden; temporary problems and login / refused answers aren't shown as "broken" in this older view
        _status.value = _entries.value.filterValues {
            !it.health.temporary && it.health !in LOGIN_HEALTH
        }.mapValues { it.value.status } + checking.associateWith { Status.Checking }
    }

    /** Colour for a status (ARGB), same as the Library's. */
    fun color(h: Health): Long = when (h) {
        Health.ONLINE -> 0xFF4CD787
        Health.SLOW -> 0xFFFFB547
        Health.CHECKING -> 0xFF8E8E99
        Health.TIMED_OUT, Health.NO_CONNECTION, Health.RATE_LIMITED -> 0xFFB39DDB
        Health.AUTH_REQUIRED, Health.VERIFICATION_REQUIRED, Health.ACCESS_BLOCKED -> 0xFFFF9F43
        Health.UNAVAILABLE -> 0xFFFF4D57
        Health.MANUALLY_DISABLED, Health.NEVER_CHECKED -> 0xFF6E6E78
    }

    /** Everything a screen needs for one source. [flagKey] = FenrirSourceFlags key (for "Manually disabled"). */
    fun info(sourceId: String, flagKey: String?): Info {
        val f = flagKey?.let { FenrirSourceFlags.get(it) }
        val auto = flagKey != null && flagKey in FenrirSourceFlags.autoOff.value
        val manual = f != null && !auto && !f.home && !f.search && !f.streams
        val held = flagKey != null && FenrirSourceFlags.isHeldForLogin(flagKey, now())
        return infoFrom(sourceId, _entries.value[sourceId], manual, sourceId in _checkingIds.value, auto, now(), held)
    }

    /** What you can do about it, in plain words (same wording as the Library's MugiSourceHealth.advice). */
    fun advice(i: Info): String? = when {
        i.health == Health.MANUALLY_DISABLED -> null
        i.health == Health.VERIFICATION_REQUIRED ->
            "The site wants a quick check that you're human (Cloudflare or a captcha). Open it in WebView and complete " +
                "the check, then search again. It isn't broken: it's only skipped in searches for a few hours and " +
                "comes back on its own as soon as it answers."
        i.health == Health.ACCESS_BLOCKED ->
            "The site refused access (HTTP 403). It may want you to sign in or pass a check: try opening it in WebView. " +
                "If that doesn't help, the site may be blocking the app or your region. It isn't counted as broken: " +
                "it's only skipped in searches for a few hours and comes back on its own as soon as it answers."
        i.health == Health.AUTH_REQUIRED || i.needsLogin ->
            "This source needs you to sign in. Open it and use WebView to log in to the site, " +
                "then search again. It isn't broken: it's only skipped in searches for a few hours and comes " +
                "back on its own as soon as it answers."
        i.autoDisabled ->
            "Turned off after repeated errors. It's retried automatically and comes back with its old settings as " +
                "soon as it works; updating the plugin often fixes it."
        i.health == Health.RATE_LIMITED -> "The site asked to slow down. Nothing to do: it's tried again later."
        i.health == Health.TIMED_OUT || i.health == Health.NO_CONNECTION ->
            "Couldn't reach it last time. Usually your connection or a short outage; it doesn't count against the source."
        else -> null
    }

    /** Pure (tested): manual off wins, then Checking, then the last attempt; old results stay with [Info.stale]. */
    internal fun infoFrom(id: String, e: Entry?, manual: Boolean, checking: Boolean, auto: Boolean, now: Long, needsLogin: Boolean = false): Info = Info(
        id,
        when {
            manual -> Health.MANUALLY_DISABLED
            checking -> Health.CHECKING
            e == null -> Health.NEVER_CHECKED
            else -> e.health
        },
        stale = e != null && now - e.at >= STALE_MS,
        lastAttemptAt = e?.at, lastSuccessAt = e?.lastOk?.takeIf { it > 0 }, ms = e?.ms,
        failuresInARow = e?.strikes ?: 0, temporaryInARow = e?.temp ?: 0, autoDisabled = auto, lastStatus = e?.health,
        needsLogin = needsLogin,
    )

    /** What the last check turned off: flag key, name, and its settings before (for Undo). */
    data class TurnedOff(val key: String, val name: String, val before: FenrirSourceFlags.Flags)

    private val _turnedOff = MutableStateFlow<List<TurnedOff>>(emptyList())
    val turnedOff: StateFlow<List<TurnedOff>> = _turnedOff.asStateFlow()

    /** Names of sources the last check turned back on because they work again. */
    private val _turnedBackOn = MutableStateFlow<List<String>>(emptyList())
    val turnedBackOn: StateFlow<List<String>> = _turnedBackOn.asStateFlow()

    fun undo() {
        _turnedOff.value.forEach { FenrirSourceFlags.set(it.key, it.before) }
        _turnedOff.value = emptyList()
    }

    fun dismiss() {
        _turnedOff.value = emptyList()
        _turnedBackOn.value = emptyList()
    }

    // ---------------------------------------------------------------- rules (pure, unit-tested)

    /** A run where most sources failed looks like your internet, not the sources. */
    internal fun looksLikeOutage(failures: List<Failure>): Boolean =
        failures.size >= 3 && failures.count { it == Failure.NETWORK || it == Failure.TIMEOUT || it == Failure.RATE_LIMIT } * 10 >= failures.size * 8

    /** Kind of failure from what went wrong (null error and something came back = it answered). */
    internal fun failureOf(error: Throwable?, timedOut: Boolean, gotNothing: Boolean): Failure {
        if (timedOut) return Failure.TIMEOUT
        val name = error?.let { it::class.simpleName.orEmpty() }.orEmpty().lowercase()
        val msg = error?.message.orEmpty().lowercase()
        return when {
            error == null && !gotNothing -> Failure.NONE
            "timeout" in name || "timed out" in msg -> Failure.TIMEOUT
            "429" in msg || "too many requests" in msg -> Failure.RATE_LIMIT
            verificationMessage(msg) -> Failure.VERIFICATION
            blockedMessage(msg) -> Failure.BLOCKED
            authMessage(msg) -> Failure.AUTH
            "unknownhost" in name || "connect" in name || "socket" in name || "unresolved" in msg ||
                "unable to resolve host" in msg || "network" in msg -> Failure.NETWORK
            else -> Failure.SOURCE
        }
    }

    /** Login / verification answers (same rule as the Library): 401 / 403 / 407, Cloudflare, captcha, log in. */
    internal fun authMessage(m: String): Boolean {
        if ("referenceerror" in m || "typeerror" in m || "syntaxerror" in m || "is not defined" in m) return false
        val http = Regex("""\b(401|403|407)\b""").containsMatchIn(m)
        return http || "unauthorized" in m || "forbidden" in m || "cloudflare" in m || "captcha" in m ||
            "login" in m || "log in" in m || "sign in" in m || "verify you are human" in m
    }

    /** A human check (Cloudflare, captcha), as opposed to an account login (same rule as the Library). */
    internal fun verificationMessage(m: String): Boolean {
        if ("referenceerror" in m || "typeerror" in m || "syntaxerror" in m || "is not defined" in m) return false
        return "cloudflare" in m || "captcha" in m || "verify you are human" in m || "challenge" in m
    }

    /** A bare 403 / "forbidden" without login words: the site refused access, cause unknown ("Access blocked"). */
    internal fun blockedMessage(m: String): Boolean {
        if ("referenceerror" in m || "typeerror" in m || "syntaxerror" in m || "is not defined" in m) return false
        val loginWords = "unauthorized" in m || "cloudflare" in m || "captcha" in m || "login" in m || "log in" in m ||
            "sign in" in m || "verify you are human" in m
        return !loginWords && (Regex("""\b403\b""").containsMatchIn(m) || "forbidden" in m)
    }

    /** Held back from automatic searches after this many login prompts in a row, for [LOGIN_HOLD_MS]. */
    internal fun shouldHoldForLogin(previous: Health?, failure: Failure): Boolean =
        failure in LOGIN_KIND && previous in LOGIN_HEALTH
    internal const val LOGIN_HOLD_MS = 6 * 60 * 60 * 1000L

    internal fun healthOf(failure: Failure, ms: Long): Health = when (failure) {
        Failure.NONE -> if (ms > 8_000) Health.SLOW else Health.ONLINE
        Failure.TIMEOUT -> Health.TIMED_OUT
        Failure.NETWORK -> Health.NO_CONNECTION
        Failure.RATE_LIMIT -> Health.RATE_LIMITED
        Failure.AUTH -> Health.AUTH_REQUIRED
        Failure.VERIFICATION -> Health.VERIFICATION_REQUIRED
        Failure.BLOCKED -> Health.ACCESS_BLOCKED
        Failure.SOURCE -> Health.UNAVAILABLE
    }

    /** Strikes after a check: only real source failures count; two in a row turn a source off. */
    internal fun strikesAfter(previous: Int, failure: Failure): Int = when (failure) {
        Failure.NONE -> 0
        Failure.SOURCE -> previous + 1
        else -> previous // timeouts, no connection, rate limits and log-in prompts never count
    }

    // ---------------------------------------------------------------- checks

    private var lastRecheck: kotlin.time.TimeMark? = null

    /**
     * Quietly rechecks only the sources the checker turned off (at most every 6 hours, never at app
     * start: called when the Sources sheet opens). Ones that work again are turned back on.
     */
    fun recheckTurnedOff() {
        if (_running.value || (FenrirSourceFlags.autoOff.value.isEmpty() && FenrirSourceFlags.loginHold.value.isEmpty())) return
        if (lastRecheck?.let { it.elapsedNow() < kotlin.time.Duration.parse("6h") } == true) return
        lastRecheck = TimeSource.Monotonic.markNow()
        val off = recoveryKeys()
        val targets = FenrirPlugins.all.flatMap { host -> host.homeSources().map { host to it } }
            .filter { (host, source) -> FenrirSourceFlags.key(host.id, source.name) in off }
        launchRun(targets, background = true, full = false)
    }

    /** Background refresh when the Sources sheet opens: only if the results are older than a day; at most every 6 h. */
    fun refreshIfStale() {
        if (_running.value) return
        val t = now()
        if (t - lastBackground < 6 * 60 * 60 * 1000L) return
        if ((_lastChecked.value ?: 0) > t - STALE_MS) return
        lastBackground = t
        save()
        launchRun(FenrirPlugins.all.flatMap { host -> host.homeSources().map { host to it } }, background = true, full = true)
    }

    fun checkAll() {
        if (_running.value) return
        launchRun(FenrirPlugins.all.flatMap { host -> host.homeSources().map { host to it } }, background = false, full = true)
    }

    private fun launchRun(targets: List<Pair<FenrirPluginHost, FenrirHomeSource>>, background: Boolean, full: Boolean) {
        if (_running.value || targets.isEmpty()) return
        _running.value = true
        scope.launch {
            try {
                run(targets, background, full)
            } finally {
                _running.value = false
                _progress.value = _progress.value.copy(running = false)
                publish()
            }
        }
    }

    private suspend fun run(targets: List<Pair<FenrirPluginHost, FenrirHomeSource>>, background: Boolean, full: Boolean) {
        val ids = targets.map { it.second.id }.toSet()
        publish(ids)
        _progress.value = Progress(true, 0, targets.size, background)
        val permits = Semaphore(if (background) 1 else 4)
        val outcomes = kotlinx.coroutines.coroutineScope {
            targets.map { (host, source) ->
                async {
                    permits.withPermit {
                        val r = check(host, source)
                        _progress.update { it.copy(done = it.done + 1) }
                        Triple(host, source, r)
                    }
                }
            }.awaitAll()
        }
        if (looksLikeOutage(outcomes.map { it.third.second })) {
            // most failed at once: likely your internet — keep the previous results, turn nothing off or on
            _outage.value = true
            return
        }
        _outage.value = false
        val t = now()
        val prev = _entries.value
        val next = prev.toMutableMap()
        outcomes.forEach { (_, source, r) ->
            val (ms, failure) = r
            val p = prev[source.id]
            val h = healthOf(failure, ms)
            next[source.id] = Entry(
                health = h, at = t, strikes = strikesAfter(p?.strikes ?: 0, failure), ms = ms,
                lastOk = if (failure == Failure.NONE) t else p?.lastOk ?: 0,
                temp = if (h.temporary) (p?.temp ?: 0) + 1 else 0,
            )
        }
        _entries.value = next
        // turned off only after two real failures in a row; back on as soon as it works (never your own choices)
        val off = outcomes.filter { (_, source, r) -> r.second == Failure.SOURCE && (next[source.id]?.strikes ?: 0) >= 2 }
            .mapNotNull { (host, source, _) ->
                val key = FenrirSourceFlags.key(host.id, source.name)
                if (key in FenrirSourceFlags.autoOff.value) return@mapNotNull null
                val before = FenrirSourceFlags.get(key)
                // only sources that are on: one you turned off yourself stays as you left it
                if (!before.home && !before.search && !before.streams) return@mapNotNull null
                FenrirSourceFlags.autoTurnOff(key)
                TurnedOff(key, source.name, before)
            }
        // needs a login: never turned off; after two in a row it's only held back from automatic searches for a while
        outcomes.forEach { (host, source, r) ->
            val key = FenrirSourceFlags.key(host.id, source.name)
            when {
                r.second == Failure.NONE -> FenrirSourceFlags.releaseLogin(key)
                shouldHoldForLogin(prev[source.id]?.health, r.second) -> FenrirSourceFlags.holdForLogin(key, t + LOGIN_HOLD_MS)
            }
        }
        val back = outcomes.filter { it.third.second == Failure.NONE }.mapNotNull { (host, source, _) ->
            if (FenrirSourceFlags.autoTurnBackOn(FenrirSourceFlags.key(host.id, source.name))) source.name else null
        }
        if (!background || off.isNotEmpty()) _turnedOff.value = off
        if (back.isNotEmpty() || !background) _turnedBackOn.value = back
        if (full) _lastChecked.value = t
        save()
    }

    private suspend fun check(host: FenrirPluginHost, source: FenrirHomeSource): Pair<Long, Failure> {
        val started = TimeSource.Monotonic.markNow()
        var error: Throwable? = null
        val works = withTimeoutOrNull(20_000) {
            val rows = runCatching { host.homeRows(source.id) }.onFailure { error = it }.getOrNull().orEmpty()
            if (rows.any { it.items.isNotEmpty() }) {
                true
            } else {
                runCatching { host.searchSource(source.id, "the") }.onFailure { error = it }.getOrNull().orEmpty().isNotEmpty()
            }
        }
        return started.elapsedNow().inWholeMilliseconds to failureOf(error, timedOut = works == null, gotNothing = works != true)
    }

    // ---------------------------------------------------------------- recovery without opening Sources

    /** Automatically turned-off sources plus those held back for a login (never ones you turned off yourself). */
    private fun recoveryKeys(): Set<String> = FenrirSourceFlags.autoOff.value.keys + FenrirSourceFlags.loginHold.value.keys

    private var players = 0
    fun playerOpened() { players++ }
    fun playerClosed() { players = maxOf(0, players - 1) }
    private var recoveryStarted = false

    /**
     * Called once by the app: every 6 hours (first after a few minutes), automatically turned-off sources get a quiet
     * recovery check, one at a time, never while the player is open. Sources you turned off yourself aren't in
     * [FenrirSourceFlags.autoOff], so they're never touched.
     */
    fun startRecovery() {
        if (recoveryStarted) return
        recoveryStarted = true
        scope.launch {
            kotlinx.coroutines.delay(3 * 60_000L)
            while (true) {
                var waited = 0
                while ((players > 0 || _running.value) && waited < 30) { kotlinx.coroutines.delay(60_000L); waited++ }
                if (players == 0 && !_running.value) {
                    val off = recoveryKeys()
                    val targets = runCatching { FenrirPlugins.all.flatMap { host -> host.homeSources().map { host to it } } }.getOrDefault(emptyList())
                        .filter { (host, source) -> FenrirSourceFlags.key(host.id, source.name) in off }
                    if (targets.isNotEmpty()) launchRun(targets, background = true, full = false)
                }
                kotlinx.coroutines.delay(6 * 60 * 60_000L)
            }
        }
    }

}
