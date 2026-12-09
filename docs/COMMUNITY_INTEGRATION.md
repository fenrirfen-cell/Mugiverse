# MugiVerse Community: integration guide for the main app (for the main Claude)

Written from `read-mode` at c1e5995d (read only; nothing on that branch was changed). Names of
app classes may have moved since: adapt them, keep the rules. Do this only after Jose approves.

## Rules

- Community stays **off in public builds**: no server URL, setting default `false`. Turn it on only
  in a private test build (for example a `communityTest` build type signed with the test key).
- Community never receives stream URLs, request headers, file names, torrent hashes, add-on or
  source names, accounts, Secret Library content or private profile data. Only public catalog
  ids (`tmdb:movie:603`, `imdb:tt…`, `anilist:…` and so on), public titles and episode numbers.
- Hide Community completely while the Secret Library is open (`privateContextActive`).
- Keep the legacy Nuvio Watch Party (`PartyRoute`, `PartyRepository`) hidden in builds where
  Community is on. It sends profile names and device ids to `api.nuvio.tv` and can share stream
  addresses.

## 1. Gradle

```kotlin
// settings.gradle.kts (already on feature/community): include(":community")
// composeApp androidMain dependencies (or androidApp):
implementation(project(":community"))
```

## 2. CommunityHost (about 100 lines, androidMain)

```kotlin
class MugiCommunityHost(
    private val settings: Settings,               // the app's settings store
    private val activity: () -> Activity?,
    private val nav: AppNavigator,                // whatever opens app routes
) : CommunityHost {
    override val enabled = settings.communityEnabled            // StateFlow<Boolean>, default false
    override val serverUrl = BuildConfig.COMMUNITY_SERVER_URL.ifBlank { null } // "" in public builds
    override val localProfileKey = settings.activeProfileOpaqueKey // per-profile opaque id, not the name
    override val privateContextActive = secretLibrary.isOpen      // StateFlow<Boolean>
    override suspend fun confirmedProgress(mediaKey: String) = cinema.progressForPublicId(mediaKey) // null if private
    override fun publicTitle(mediaKey: String) = catalog.publicTitle(mediaKey)
    override fun localStore(profileKey: String) = CommunityLocalStore(settings, profileKey)
    override fun openTitle(mediaKey: String) = nav.openDetails(mediaKey)
    override suspend fun turnstileToken(siteKey: String): String? =
        activity()?.let { AndroidTurnstile.token(it, siteKey, BuildConfig.COMMUNITY_RULES_URL) }
    override fun saveExport(fileName: String, json: String) = shareAsFile(activity(), fileName, json)
    override fun watchTogether(mediaKey: String, mediaType: String, title: String, episode: PartyEpisode?) =
        nav.openStreamsForParty(mediaKey, episode)   // the normal source picker, viewer's own sources
}
```

Create one controller for the app:

```kotlin
val community = CommunityController(host, AndroidCommunityKeysFactory { currentActivity() }, httpClient, appScope)
```

## 3. Navigation entry points (no new island button, no compass change)

| Where | Call |
|---|---|
| Profile → "Community" | `CommunityRoot(community, CommunityEntry.Home, onExit = back)` |
| Public title details → "Story Room" | `CommunityEntry.StoryRoom(mediaKey, mediaType, title)` |
| Public title details → "Watch together" | `CommunityEntry.StartWatchParty(mediaKey, mediaType, title, season, episode)` |

Only show the title-details entries for public catalog titles, never for local files or Secret
Library items. Hide all entries while `community.state` is `Hidden`.

## 4. Player adapter (Watch Party)

On `read-mode`, the player exposes `PlayerEngineController` (`play`, `pause`, `seekTo`,
`setPlaybackSpeed`) and `PlayerScreenRuntime.playbackSnapshot` (`PlayerPlaybackSnapshot`:
`positionMs`, `isPlaying`, `isLoading`, `durationMs`, `playbackSpeed`).

```kotlin
class RuntimePartyPlayer(private val runtime: PlayerScreenRuntime) : WatchPartyPlayer {
    override fun snapshot() = runtime.playbackSnapshot.let {
        PlayerSnapshot(it.positionMs, it.isPlaying, it.isLoading, it.durationMs, it.playbackSpeed)
    }
    override fun apply(command: PlayerCommand) {
        val c = runtime.playerController ?: return
        when (command) {
            PlayerCommand.Play -> c.play()
            PlayerCommand.Pause -> c.pause()
            is PlayerCommand.SeekTo -> c.seekTo(command.positionMs)
            is PlayerCommand.SetSpeed -> c.setPlaybackSpeed(command.rate)
        }
    }
}
```

In the player screen:

```kotlin
val party by community.activeParty.collectAsState()
// Attach only when this playback is the party's public title (and episode). Compare public ids
// the app already knows for the current playback; never pass anything about the stream.
val matches = party != null && currentPublicMediaKey == partyInfo?.mediaKey && currentEpisode == partyEpisode
DisposableEffect(party, matches) {
    party?.attachPlayer(if (matches) RuntimePartyPlayer(runtime) else null)
    onDispose { party?.attachPlayer(null) }
}
```

Forward the viewer's own controls (play/pause button, seek bar, double-tap seek):

```kotlin
party?.onLocalPlay(positionMs)   // host: plays for everyone; others: rejoin
party?.onLocalPause(positionMs)  // host: pauses everyone; others: fall behind (can rejoin)
party?.onLocalSeek(positionMs)   // host: seeks everyone; others: fall behind
```

Draw the overlay inside the player's `Box`:

```kotlin
party?.let { WatchPartyOverlay(it, onOpenChat = { /* open CommunityRoot on the party */ }) }
```

The session handles everything else: the clock, drift (speed nudge ±5%, seek beyond 1.5 s),
reconnection, ready checks, host away and episodes.

## 5. Build configuration

```kotlin
// androidApp/build.gradle.kts
buildConfigField("String", "COMMUNITY_SERVER_URL", "\"\"")          // public builds
buildConfigField("String", "COMMUNITY_RULES_URL", "\"\"")
// private test build type only:
buildConfigField("String", "COMMUNITY_SERVER_URL", "\"https://mugiverse-community-test.<sub>.workers.dev\"")
buildConfigField("String", "COMMUNITY_RULES_URL", "\"https://<project>.pages.dev\"")
```

No permissions are needed beyond `INTERNET` (already present). Passkeys use Credential Manager
(`androidx.credentials`, already a dependency of `:community`), and work only in builds signed with
the key listed in the site's `assetlinks.json`.

## 6. Rollback

Set `enabled` to false, or remove the entry points. The server has its own emergency switch.
Removing `implementation(project(":community"))` removes everything.
