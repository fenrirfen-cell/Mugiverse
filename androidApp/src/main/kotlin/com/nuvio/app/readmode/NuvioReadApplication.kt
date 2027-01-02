package com.nuvio.app.readmode

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import android.content.Context
import coil3.ImageLoader
import com.nuvio.android.R
import com.nuvio.app.NuvioImageLoaderComponents
import com.nuvio.app.features.anidrama.AniDramaBridge
import eu.kanade.tachiyomi.App
import eu.kanade.tachiyomi.EmbeddedHost

/**
 * Application class for Nuvio with Read mode.
 *
 * An Android app can only have one Application class, so this one extends Tsundoku's [App]
 * (which sets up Tsundoku's database, sources, dependency injection, notifications and so on)
 * and adds what Nuvio's own `NuvioApplication` does: Nuvio's Coil components. Everything else
 * Nuvio needs is set up by its MainActivity, as before.
 */
class NuvioReadApplication : App() {

    // Fenrir: plugins (CloudStream, extensions) can hook into every screen of the app. Some are
    // written for the CloudStream app itself and break here (WatchParty looks for CloudStream's
    // own screen and crashed the app on every resume). Their hooks now run guarded: a failing
    // one is switched off instead of taking the app down.
    private val guardedCallbacks = java.util.WeakHashMap<ActivityLifecycleCallbacks, ActivityLifecycleCallbacks>()

    private fun fromOutside(cb: Any): Boolean {
        val loader = cb.javaClass.classLoader ?: return false
        return loader !== classLoader && loader !== android.app.Application::class.java.classLoader
    }

    override fun registerActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) {
        if (!fromOutside(callback)) return super.registerActivityLifecycleCallbacks(callback)
        val guarded = GuardedLifecycleCallbacks(callback)
        synchronized(guardedCallbacks) { guardedCallbacks[callback] = guarded }
        super.registerActivityLifecycleCallbacks(guarded)
    }

    override fun unregisterActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) {
        val guarded = synchronized(guardedCallbacks) { guardedCallbacks.remove(callback) }
        super.unregisterActivityLifecycleCallbacks(guarded ?: callback)
    }

    /**
     * Fenrir: checks add-ons, CloudStream plugins and Aniyomi extensions by themselves: when the
     * app opens (once the last check is over 4.5 hours old) and again every 4.5 hours while it runs.
     */
    private fun fenrirAutoChecks() {
        val prefs = getSharedPreferences("fenrir_auto_check", MODE_PRIVATE)
        com.nuvio.app.features.addons.FenrirAddonCheck.store = object : com.nuvio.app.features.addons.FenrirAddonCheck.Store {
            override fun get(key: String): String? = prefs.getString(key, null)
            override fun put(key: String, value: String?) {
                prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
            }
        }
        val every = 4L * 60 * 60 * 1000 + 30 * 60 * 1000
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default +
                kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> },
        ).launch {
            kotlinx.coroutines.delay(20_000) // let the app finish starting first
            while (true) {
                val now = System.currentTimeMillis()
                if (now - prefs.getLong("last_run", 0L) >= every) {
                    prefs.edit().putLong("last_run", now).apply()
                    runCatching { com.nuvio.app.features.addons.FenrirAddonCheck.runAutomatic() }
                    listOfNotNull(com.nuvio.app.readmode.FenrirPlugins.cloudStream, com.nuvio.app.readmode.FenrirPlugins.aniyomi).forEach { host ->
                        runCatching { host.test(host.state.value.installed.filter { !it.needsTrust }.map { it.id }) }
                    }
                }
                kotlinx.coroutines.delay(30L * 60 * 1000)
            }
        }
    }

    private class GuardedLifecycleCallbacks(private val inner: ActivityLifecycleCallbacks) : ActivityLifecycleCallbacks {
        @Volatile private var broken = false
        private inline fun safe(block: () -> Unit) {
            if (broken) return
            try {
                block()
            } catch (t: Throwable) {
                broken = true
                android.util.Log.w("FenrirPluginGuard", "A plugin's screen hook failed and was switched off", t)
            }
        }
        override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) = safe { inner.onActivityCreated(a, b) }
        override fun onActivityStarted(a: android.app.Activity) = safe { inner.onActivityStarted(a) }
        override fun onActivityResumed(a: android.app.Activity) = safe { inner.onActivityResumed(a) }
        override fun onActivityPaused(a: android.app.Activity) = safe { inner.onActivityPaused(a) }
        override fun onActivityStopped(a: android.app.Activity) = safe { inner.onActivityStopped(a) }
        override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) = safe { inner.onActivitySaveInstanceState(a, b) }
        override fun onActivityDestroyed(a: android.app.Activity) = safe { inner.onActivityDestroyed(a) }
        override fun onActivityPreCreated(a: android.app.Activity, b: android.os.Bundle?) = safe { inner.onActivityPreCreated(a, b) }
        override fun onActivityPostCreated(a: android.app.Activity, b: android.os.Bundle?) = safe { inner.onActivityPostCreated(a, b) }
        override fun onActivityPreResumed(a: android.app.Activity) = safe { inner.onActivityPreResumed(a) }
        override fun onActivityPostResumed(a: android.app.Activity) = safe { inner.onActivityPostResumed(a) }
    }

    override fun onCreate() {
        // MugiVerse profiles: decide before anything loads which profile this process runs as.
        // A non-owner local profile gets its own Watch data keys and no Nuvio account sync.
        val mugiProfile = eu.kanade.tachiyomi.mugi.MugiProfileStore.activeId(this)
        com.nuvio.app.core.storage.MugiLocalProfileGate.localSlot =
            if (mugiProfile == eu.kanade.tachiyomi.mugi.MugiProfileStore.OWNER_ID) null
            else com.nuvio.app.core.storage.MugiLocalProfileGate.slotFor(mugiProfile)
        // Safe Browse for this profile (Kids: no add-ons/plugins; adult-only hidden unless allowed)
        eu.kanade.tachiyomi.mugi.MugiProfileStore.active(this).let { prof ->
            // Safety features are off for now (no Kids limits, no adult filter); CloudStream ad blocking stays
            val kids = false
            com.nuvio.app.core.storage.MugiLocalProfileGate.isKids = kids
            // Safe Browse adult filtering is off: every non-Kids profile sees all of its add-ons and plugins
            com.nuvio.app.core.storage.MugiLocalProfileGate.adultAllowed = !kids
        }
        super.onCreate()

        val modes = ReadModeController(this)
        registerActivityLifecycleCallbacks(modes)

        ReadModeBridge.watchLabel = getString(R.string.read_mode_watch)
        ReadModeBridge.readLabel = getString(R.string.read_mode_read)
        ReadModeBridge.openRead = modes::openReadFromCurrentActivity

        EmbeddedHost.watchLabel = ReadModeBridge.watchLabel
        eu.kanade.presentation.library.components.MugiSourceHealth.playbackOpen = { com.nuvio.app.features.player.PlayerPresence.playing }
        EmbeddedHost.readLabel = ReadModeBridge.readLabel
        EmbeddedHost.openWatch = modes::openWatch
        EmbeddedHost.openAniDrama = modes::openAniDrama
        // Worlds (Dec 22): the round button on both sides opens Watch, Read and Shorts as cards
        EmbeddedHost.openWorlds = modes::openWorlds
        com.nuvio.app.mugi.timer.MugiTimerAndroid.install(this)
        EmbeddedHost.readerTimer = { menu -> com.nuvio.app.mugi.timer.MugiTimerFloat(menuVisible = menu, reading = true) }
        runCatching { com.nuvio.app.features.shorts.ShortsAndroid.install(this, modes::startFromCurrent) }
        runCatching { TubeWiring.install(this, modes::startFromCurrent) }
        // Debrid at home: how this phone is called on your other devices
        com.nuvio.app.features.debrid.DebridTurns.deviceName = {
            runCatching { android.provider.Settings.Global.getString(contentResolver, android.provider.Settings.Global.DEVICE_NAME) }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: android.os.Build.MODEL.orEmpty()
        }
        // MugiVerse voyage screens: Continue, Captain's Log, Bounties, Offline Voyage, Surprise Me.
        runCatching { VoyageWiring.install(this, modes) }
        // Atlas expansion: its store and the Cinema ↔ Library hand-offs
        runCatching { AtlasExpansionWiring.install(this, modes) }
        // MugiVerse Friends (private beta builds only): book page Friends, Library search for shared books, extension lists
        runCatching { FriendsWiring.install(this, modes) }

        MainActivityLaunchRedirect.handler = modes::redirectLaunchIfNeeded

        // Ani-drama tab: anime + K/C/J-drama browser. Remembers whether its rows also stay on Home.
        // Per profile (the owner keeps the existing file): Ani-Drama and source choices, looks
        val aniDramaPrefs = getSharedPreferences(eu.kanade.tachiyomi.mugi.MugiProfileStore.scopedPrefsName(this, "fenrir_anidrama"), MODE_PRIVATE)
        AniDramaBridge.install(
            keepRowsOnHome = aniDramaPrefs.getBoolean(KEY_KEEP_ROWS_ON_HOME, false),
        ) { keep -> aniDramaPrefs.edit().putBoolean(KEY_KEEP_ROWS_ON_HOME, keep).apply() }
        // Hide repeat rows (per profile): the switch, whether the message was seen, and rows brought back ("key\tname")
        com.nuvio.app.features.home.RepeatRows.install(
            com.nuvio.app.features.home.RepeatRows.Saved(
                on = aniDramaPrefs.getBoolean("hide_repeat_rows", true),
                told = aniDramaPrefs.getBoolean("repeat_rows_told", false),
                shownAnyway = aniDramaPrefs.getStringSet("repeat_rows_shown", emptySet()).orEmpty().associate { it.substringBefore('\t') to it.substringAfter('\t') },
            ),
        ) { s ->
            aniDramaPrefs.edit().putBoolean("hide_repeat_rows", s.on).putBoolean("repeat_rows_told", s.told)
                .putStringSet("repeat_rows_shown", s.shownAnyway.map { "${it.key}\t${it.value}" }.toSet()).apply()
        }

        // Ani-drama keeps its downloaded lists on the phone so the tab opens straight away.
        val aniDramaCacheDir = java.io.File(cacheDir, "anidrama").apply { mkdirs() }
        com.nuvio.app.features.anidrama.AniDramaDiskCache.install(
            read = { name ->
                val f = java.io.File(aniDramaCacheDir, name)
                if (f.isFile) f.lastModified() to f.readText() else null
            },
            write = { name, body ->
                val f = java.io.File(aniDramaCacheDir, name)
                val tmp = java.io.File(aniDramaCacheDir, "$name.tmp")
                tmp.writeText(body)
                if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
            },
        )

        // Which section each CloudStream / Aniyomi source shows in (owner's choices; automatic otherwise)
        com.nuvio.app.readmode.FenrirSourceSections.install(
            saved = aniDramaPrefs.getStringSet(KEY_SOURCE_SECTIONS, emptySet()).orEmpty()
                .mapNotNull { e -> e.split('\u0001').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap(),
        ) { map ->
            aniDramaPrefs.edit().putStringSet(KEY_SOURCE_SECTIONS, map.map { (k, v) -> k + '\u0001' + v.name }.toSet()).apply()
        }

        // Try the next source automatically when a link fails (on by default in Fenrir).
        com.nuvio.app.features.player.FenrirSourceFallback.install(
            enabled = aniDramaPrefs.getBoolean(KEY_SOURCE_FALLBACK, true),
        ) { on -> aniDramaPrefs.edit().putBoolean(KEY_SOURCE_FALLBACK, on).apply() }

        // Episode reminders from the Ani-drama calendar (notification + optional spoken alert).
        com.nuvio.app.features.anidrama.AniDramaRemindersAndroid.install(this)

        // In-app updates come from MugiVerse's own GitHub releases, compared by build number.
        FenrirUpdates.repo = "fenrirfen-cell/Mugiverse"
        FenrirUpdates.currentBuild = runCatching {
            FenrirUpdates.buildOf(packageManager.getPackageInfo(packageName, 0).versionName)
        }.getOrNull()
        fenrirWhatsNew()
        fenrirAutoChecks()
        // Background update check + "Update available" notifications (even with the app closed).
        runCatching { com.nuvio.app.readmode.FenrirUpdateNotifier.install(this) }
        EmbeddedHost.updateSettings = { com.nuvio.app.readmode.FenrirUpdateSettingsCard() }

        // Fenrir style (Zangetsu-like layout), on by default; the Read side follows it too.
        // two looks only (App Style: Modern or Voyage): the MugiVerse look and Fenrir style are always on
        FenrirStyle.install(enabled = true) { on ->
            aniDramaPrefs.edit().putBoolean(KEY_FENRIR_STYLE, on).apply()
        }
        EmbeddedHost.fenrirStyle = { FenrirStyle.enabled.value }
        // MugiVerse look (compass bar, header, Three Tides opening), on by default; both sides.
        com.nuvio.app.mugi.MugiStyle.install(enabled = true) { on ->
            aniDramaPrefs.edit().putBoolean("mugiverse_look", on).apply()
        }
        EmbeddedHost.mugi = { FenrirStyle.enabled.value && com.nuvio.app.mugi.MugiStyle.enabled.value }
        // App Style: Modern (default for new installs) or Voyage (the pirate artwork). Someone who
        // already used the app keeps the look they had (Voyage); a fresh install starts on Modern.
        val styleKey = "mugi_app_style"
        val savedStyle = aniDramaPrefs.getString(styleKey, null)
        val appStyle = when (savedStyle) {
            "voyage" -> com.nuvio.app.mugi.AppStyle.VOYAGE
            "modern" -> com.nuvio.app.mugi.AppStyle.MODERN
            else -> {
                val existingUser = aniDramaPrefs.contains("mugiverse_look") || aniDramaPrefs.contains(KEY_FENRIR_STYLE) ||
                    runCatching { packageManager.getPackageInfo(packageName, 0).let { it.firstInstallTime != it.lastUpdateTime } }.getOrDefault(false)
                val chosen = if (existingUser) com.nuvio.app.mugi.AppStyle.VOYAGE else com.nuvio.app.mugi.AppStyle.MODERN
                aniDramaPrefs.edit().putString(styleKey, chosen.name.lowercase()).apply()
                chosen
            }
        }
        com.nuvio.app.mugi.MugiAppStyle.install(appStyle) { style ->
            aniDramaPrefs.edit().putString(styleKey, style.name.lowercase()).apply()
        }
        // fresh installs skip Nuvio's sign-in page once (existing installs keep their current flow)
        run {
            val flags = getSharedPreferences("mugi_flags", MODE_PRIVATE)
            val freshInstall = runCatching { packageManager.getPackageInfo(packageName, 0).let { it.firstInstallTime == it.lastUpdateTime } }.getOrDefault(false)
            val done = flags.getBoolean("auto_local_account_done", !freshInstall)
            com.nuvio.app.MugiAutoLocalAccount.install(done) { flags.edit().putBoolean("auto_local_account_done", true).apply() }
        }
        EmbeddedHost.mugiModern = { com.nuvio.app.mugi.MugiAppStyle.modern }
        EmbeddedHost.aetherCinemaIsAniDrama = { com.nuvio.app.mugi.MugiAether.lastCinema == com.nuvio.app.mugi.MugiMode.ANI_DRAMA }
        EmbeddedHost.voyageLocked = { com.nuvio.app.mugi.MugiAppStyle.voyageLocked }
        EmbeddedHost.setMugiModern = { modern -> com.nuvio.app.mugi.MugiAppStyle.set(if (modern) com.nuvio.app.mugi.AppStyle.MODERN else com.nuvio.app.mugi.AppStyle.VOYAGE) }
        // the swipe tip: shown at most twice on its own (Watch and Read share the count)
        EmbeddedHost.swipeHintSeen = { !com.nuvio.app.mugi.MugiMotion.swipeHintEligible() }
        EmbeddedHost.markSwipeHintSeen = { com.nuvio.app.mugi.MugiMotion.dismissSwipeHint() }
        EmbeddedHost.countSwipeHint = { com.nuvio.app.mugi.MugiMotion.countSwipeHintImpression() }
        // compass and logo follow the same App Style
        EmbeddedHost.modernLookProvider = { com.nuvio.app.mugi.MugiAppStyle.modern }
        installMugiProfiles()
        val power = getSystemService(android.os.PowerManager::class.java)
        com.nuvio.app.mugi.MugiTrailerPreview.metered = {
            runCatching { (getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered }.getOrDefault(true)
        }
        com.nuvio.app.mugi.MugiStyle.systemReduceMotion = {
            // the phone's animations are off, or Battery Saver is on: the moving decorations rest
            runCatching {
                android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
            }.getOrDefault(false) || runCatching { power?.isPowerSaveMode == true }.getOrDefault(false)
        }
        // Appearance & Motion reaches the Read side too
        EmbeddedHost.reduceMotion = { com.nuvio.app.mugi.MugiMotion.reduceMotion() }
        EmbeddedHost.showDecorations = { com.nuvio.app.mugi.MugiMotion.showDecorations() }
        // the island swipe is off on both sides (round Watch / Library buttons switch instead)
        EmbeddedHost.swipeModes = { com.nuvio.app.mugi.MugiIslandSwipe && com.nuvio.app.mugi.MugiMotion.settings.value.swipeModes }
        EmbeddedHost.weekStartsSunday = { com.nuvio.app.mugi.MugiMotion.settings.value.weekStartsSunday }
        com.nuvio.app.mugi.MugiMotion.playClick = {
            runCatching {
                (getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager)
                    .playSoundEffect(android.media.AudioManager.FX_KEY_CLICK)
            }
        }
        // The opening animation also plays when the app opens straight on Read (once per start).
        EmbeddedHost.splash = {
            // starting straight into the locked Library: the lock is the gate; keep the active profile (r736)
            if (eu.kanade.tachiyomi.vault.Vault.readLockedFlow.value) com.nuvio.app.readmode.MugiQuietStart.requested = true
            com.nuvio.app.readmode.FenrirSplash()
            com.nuvio.app.readmode.FenrirWhatsNewCard()
        }
        com.nuvio.app.fenrirInstallHowl(this)
        // Pull to refresh on the Read side also checks quietly for a new MugiVerse version.
        // When there is one, the Read side shows a small pill with an Update button.
        val updateScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> })
        var mirrorJob: kotlinx.coroutines.Job? = null
        EmbeddedHost.checkAppUpdate = check@{ onFound ->
            // works even if the Watch side was never opened; never lets a check close the app
            if (runCatching { com.nuvio.app.readmode.FenrirAppUpdates.wire() }.isFailure) return@check
            val check = com.nuvio.app.readmode.FenrirPullRefresh.checkForUpdates
            val state = com.nuvio.app.readmode.FenrirPullRefresh.updaterState
            if (check != null && state != null) {
                runCatching { check() }
                mirrorJob?.cancel()
                mirrorJob = updateScope.launch {
                    kotlinx.coroutines.delay(400)
                    kotlinx.coroutines.withTimeoutOrNull(20_000) { state.first { !it.isChecking } } ?: return@launch
                    // Mirror the updater into the Read side until the pill is closed.
                    state.collect { s ->
                        val update = s.update
                        EmbeddedHost.appUpdate.value = if (s.showDialog && update != null) {
                            EmbeddedHost.AppUpdateInfo(
                                version = update.tag,
                                progress = s.downloadProgress,
                                downloading = s.isDownloading,
                                ready = s.downloadedApkPath != null,
                                error = s.errorMessage,
                            )
                        } else {
                            null
                        }
                        if (s.showDialog && update != null && !s.isDownloading) onFound(update.tag)
                    }
                }
            }
        }
        EmbeddedHost.startAppUpdate = {
            val ready = EmbeddedHost.appUpdate.value?.ready == true
            if (ready) {
                com.nuvio.app.readmode.FenrirPullRefresh.installUpdate?.invoke()
            } else {
                com.nuvio.app.readmode.FenrirPullRefresh.downloadUpdate?.invoke()
            }
        }
        EmbeddedHost.dismissAppUpdate = {
            com.nuvio.app.readmode.FenrirPullRefresh.dismissUpdate?.invoke()
            EmbeddedHost.appUpdate.value = null
        }

        // Settings → Sources: open the Read side's extensions and show how many are installed.
        FenrirSources.openReadExtensions = modes::openReadExtensions
        FenrirSources.mangaExtensionCount = EmbeddedHost::mangaExtensionCount
        FenrirSources.novelPluginCount = EmbeddedHost::novelPluginCount

        // Aniyomi extensions and CloudStream plugins (from the user's own repositories). Kids profiles
        // run no third-party code, so neither is started for them.
        if (com.nuvio.app.core.storage.MugiLocalProfileGate.pluginsAllowed) {
            FenrirPlugins.aniyomi = AniyomiPluginHost(this)
            FenrirPlugins.cloudStream = CloudStreamPluginHost(this)
            // Daily plugin update check + notification, optional auto-update per repository (Settings → Sources)
            runCatching { com.nuvio.app.readmode.FenrirPluginUpdateNotifier.install(this) }
        }
        // Backup of both (Downloads/Fenrir Vault, kept when the app is deleted; restore in Settings → Sources).
        com.nuvio.app.readmode.FenrirPluginBackup.files = com.nuvio.app.readmode.FenrirBackupFilesAndroid(this)
        // The backup file is the owner's; other profiles must never overwrite it
        if (!com.nuvio.app.core.storage.MugiLocalProfileGate.isLocalOnly) com.nuvio.app.readmode.FenrirPluginBackup.startAutoSave()
        // Which CloudStream source Home shows (picked from the FENRIR WATCH drop-down); none = Nuvio home.
        // Where each plugin source is used (Home menu, pinned, search, streams).
        // Atlas: follows and custom orders, per profile, on this device only
        run {
            val atlas = getSharedPreferences("mugi_atlas", MODE_PRIVATE)
            com.nuvio.app.features.atlas.AtlasStore.install(
                read = { k -> atlas.getString(k, null) },
                write = { k, v -> atlas.edit().putString(k, v).apply() },
            )
        }
        // Streaming services filter: country + picked services (this device)
        run {
            val svc = getSharedPreferences("mugi_services", MODE_PRIVATE)
            com.nuvio.app.mugi.MugiServices.install(
                read = { k -> svc.getString(k, null) },
                write = { k, v -> svc.edit().putString(k, v).apply() },
            )
            com.nuvio.app.features.notifications.MugiServiceAlerts.install(
                read = { k -> svc.getString(k, null) },
                write = { k, v -> svc.edit().putString(k, v).apply() },
            )
        }
        // "Open on start" (read by ReadModeController's launch redirect from the same preferences)
        run {
            val rm = getSharedPreferences("nuvio_read_mode", MODE_PRIVATE)
            com.nuvio.app.mugi.MugiStartup.install(rm.getString("startup", "last")) { v ->
                rm.edit().putString("startup", v).apply()
            }
        }
        com.nuvio.app.readmode.FenrirSourceFlags.install(aniDramaPrefs.getString(KEY_SOURCE_FLAGS, null)) { text ->
            aniDramaPrefs.edit().putString(KEY_SOURCE_FLAGS, text).apply()
        }
        // Source health results (status, when each source was checked, failures in a row, last full check)
        com.nuvio.app.readmode.FenrirSourceHealth.install(aniDramaPrefs.getString("fenrir_source_health", null)) { text ->
            aniDramaPrefs.edit().putString("fenrir_source_health", text).apply()
        }
        // automatically turned-off plugin sources recover without opening Sources (every 6 h, never during playback)
        com.nuvio.app.readmode.FenrirSourceHealth.startRecovery()
        // Profiles whose Home lists were already set to Fenrir's picks (then the user decides).
        com.nuvio.app.readmode.FenrirHomeFilter.installCurated(aniDramaPrefs.getString(KEY_CURATED_PROFILES, null)) { text ->
            aniDramaPrefs.edit().putString(KEY_CURATED_PROFILES, text).apply()
        }
        // "Links from" on show pages (All / Nuvio add-ons / Plugins), per title.
        com.nuvio.app.readmode.FenrirLinkChoice.install(aniDramaPrefs.getString(KEY_LINK_CHOICE, null)) { text ->
            aniDramaPrefs.edit().putString(KEY_LINK_CHOICE, text).apply()
        }
        com.nuvio.app.readmode.FenrirSourceHome.install(aniDramaPrefs.getString(KEY_HOME_SOURCE, null)) { id ->
            aniDramaPrefs.edit().apply { if (id == null) remove(KEY_HOME_SOURCE) else putString(KEY_HOME_SOURCE, id) }.apply()
        }
    }

    private companion object {
        const val KEY_KEEP_ROWS_ON_HOME = "keep_rows_on_home"
        const val KEY_SOURCE_FALLBACK = "source_fallback"
        const val KEY_SOURCE_SECTIONS = "source_sections"
        const val KEY_FENRIR_STYLE = "fenrir_style"
        const val KEY_HOME_SOURCE = "home_cloudstream_source"
        const val KEY_SOURCE_FLAGS = "fenrir_source_flags"
        const val KEY_LINK_CHOICE = "fenrir_link_choice"
        const val KEY_CURATED_PROFILES = "fenrir_curated_home_profiles"
    }

    /**
     * One image loader for both halves: Tsundoku's (network client, cover fetchers, memory cache,
     * AVIF/JXL decoder) plus Nuvio's artwork interceptors and GIF/SVG decoders. Nuvio's interceptors
     * only act on Nuvio's own requests, and Tsundoku's network fetcher serves plain image URLs for
     * both, so Nuvio's separate Ktor fetcher is not added.
     */
    override fun newImageLoader(context: Context): ImageLoader {
        val tsundokuLoader = super.newImageLoader(context)
        val components = tsundokuLoader.components.newBuilder().apply {
            NuvioImageLoaderComponents.addInterceptors(this)
            NuvioImageLoaderComponents.addDecoders(this)
        }.build()
        return tsundokuLoader.newBuilder()
            .components(components)
            .build()
    }

    /** After an update, fetch this build's "What's new" from its GitHub release (once). */
    private fun fenrirWhatsNew() {
        val build = FenrirUpdates.currentBuild ?: return
        val repo = FenrirUpdates.repo ?: return
        val prefs = getSharedPreferences("fenrir_vault", MODE_PRIVATE)
        com.nuvio.app.readmode.FenrirWhatsNew.markSeen = { b -> prefs.edit().putInt("whats_new_seen", b).apply() }
        val seen = prefs.getInt("whats_new_seen", -1)
        if (seen >= build) return
        val info = runCatching { packageManager.getPackageInfo(packageName, 0) }.getOrNull()
        // A fresh install isn't an update: nothing to announce.
        if (seen < 0 && info != null && info.firstInstallTime == info.lastUpdateTime) {
            prefs.edit().putInt("whats_new_seen", build).apply()
            return
        }
        Thread {
            runCatching {
                val conn = java.net.URL("https://api.github.com/repos/$repo/releases?per_page=10").openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 10_000
                conn.readTimeout = 10_000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = org.json.JSONArray(text)
                for (i in 0 until arr.length()) {
                    val rel = arr.getJSONObject(i)
                    if (FenrirUpdates.buildOf(rel.optString("tag_name")) == build) {
                        val bullets = com.nuvio.app.readmode.FenrirWhatsNew.parse(rel.optString("body"))
                        if (bullets.isEmpty()) {
                            prefs.edit().putInt("whats_new_seen", build).apply()
                        } else {
                            com.nuvio.app.readmode.FenrirWhatsNew.notes.value =
                                com.nuvio.app.readmode.FenrirWhatsNew.Notes(build, bullets)
                        }
                        break
                    }
                }
            }
        }.start()
    }

    /**
     * MugiVerse local profiles (stored by the Read side's MugiProfileStore). Switching profile
     * restarts the app so the new profile's library and settings load cleanly and nothing from
     * the previous profile stays in memory.
     */
    private fun installMugiProfiles() {
        val store = eu.kanade.tachiyomi.mugi.MugiProfileStore
        val app = this
        val flags = getSharedPreferences("mugi_profiles", MODE_PRIVATE)
        val p = com.nuvio.app.mugi.MugiLocalProfiles
        p.list = {
            store.profiles(app).map { com.nuvio.app.mugi.MugiLocalProfiles.Profile(it.id, it.name, it.colorHex, it.kind.name, it.hasPin) }
        }
        p.activeId = { store.activeId(app) }
        com.nuvio.app.mugi.MugiProfilePhotos.install(app)
        p.checkPin = { id, pin -> store.checkPin(app, id, pin) }
        p.lockedSeconds = { store.lockedForSeconds(app) }
        p.setPin = { id, pin -> store.setPin(app, id, pin) }
        // owner PIN choices (device-wide, owner only): ask it when opening the owner profile; removed on purpose
        p.ownerAsksToOpen = { flags.getBoolean("owner_pin_to_open", true) }
        p.setOwnerAsksToOpen = { on -> flags.edit().putBoolean("owner_pin_to_open", on).apply() }
        p.ownerChoseNoPin = { flags.getBoolean("owner_chose_no_pin", false) }
        p.setOwnerChoseNoPin = { on -> flags.edit().putBoolean("owner_chose_no_pin", on).apply() }
        // Each new profile: own Read library/settings, own Watch data keys, no account sync
        p.create = { name, color, kids ->
            store.create(app, name, color, if (kids) eu.kanade.tachiyomi.mugi.MugiProfileStore.Kind.KIDS else eu.kanade.tachiyomi.mugi.MugiProfileStore.Kind.ADULT).id
        }
        p.rename = { id, name, color -> store.rename(app, id, name, color) }
        p.delete = { id -> if (id != store.activeId(app)) { store.delete(app, id); com.nuvio.app.mugi.MugiProfilePictures.set(id, null) } }
        p.adultContent = { id -> store.profiles(app).firstOrNull { it.id == id }?.adultContent == true }
        p.setAdultContent = { id, on -> store.setAdultContent(app, id, on) }
        p.needsWelcome = { store.needsWelcome(app) }
        p.finishWelcome = { name, color -> store.finishWelcome(app, name, color) }
        p.createRecoveryCode = { store.createRecoveryCode(app) }
        p.hasRecoveryCode = { store.hasRecoveryCode(app) }
        p.recoverOwner = { code, pin -> store.recoverOwner(app, code, pin) }
        // applying a Safe Browse change needs a fresh start of the app
        p.restart = {
            flags.edit().putLong("skip_chooser_at", System.currentTimeMillis()).commit()
            val launch = packageManager.getLaunchIntentForPackage(packageName)
                ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
            if (launch != null) startActivity(launch)
            android.os.Process.killProcess(android.os.Process.myPid())
        }
        // The chooser is skipped only right after a PIN-verified switch or restart (within 30 s), so a
        // restart that never completed can't open a protected profile without its PIN later on.
        p.consumeSkipChooser = {
            val at = flags.getLong("skip_chooser_at", 0L)
            flags.edit().remove("skip_chooser_at").remove("skip_chooser_once").commit()
            val skip = com.nuvio.app.mugi.MugiProfileUnlock.skipStillValid(at, System.currentTimeMillis())
            if (skip) p.unlocked = true
            skip
        }
        // Screens opened from outside before the chooser was passed (deep links, notifications,
        // shortcuts, file opens) go back to the chooser when the open profile has a PIN.
        registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) {
                if (p.unlocked) return
                val launcher = packageManager.getLaunchIntentForPackage(packageName) ?: return
                if (a.componentName == launcher.component) return
                val active = store.profiles(app).firstOrNull { it.id == store.activeId(app) }
                val asks = active != null && com.nuvio.app.mugi.MugiProfileUnlock.pinToOpen(
                    active.kind == eu.kanade.tachiyomi.mugi.MugiProfileStore.Kind.OWNER, active.hasPin,
                    flags.getBoolean("owner_pin_to_open", true),
                )
                if (!com.nuvio.app.mugi.MugiProfileUnlock.mustSendToChooser(p.unlocked, asks)) return
                a.startActivity(launcher.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
                a.finish()
            }
            override fun onActivityStarted(a: android.app.Activity) {}
            override fun onActivityResumed(a: android.app.Activity) {}
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivityStopped(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: android.app.Activity) {}
        })
        p.showChooser = {
            flags.edit().putBoolean("skip_chooser_once", false).commit()
            val launch = packageManager.getLaunchIntentForPackage(packageName)
                ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
            if (launch != null) startActivity(launch)
            android.os.Process.killProcess(android.os.Process.myPid())
        }
        p.switchTo = { id ->
            store.setActive(app, id)
            flags.edit().putLong("skip_chooser_at", System.currentTimeMillis()).commit()
            val launch = packageManager.getLaunchIntentForPackage(packageName)
                ?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
            if (launch != null) startActivity(launch)
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }
}
