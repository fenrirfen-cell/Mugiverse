# MugiVerse Friends: integration guide for the main app (for the main Claude)

Branch `feature/private-social`. Written from `read-mode` at c1e5995d (read only; nothing on that
branch was changed). App class names may have moved since: adapt them, keep the rules. Do this
only after Jose approves. Public Community is paused; the module now ships **MugiVerse Friends**
(private social only) with the same `:community` module and `CommunityHost` contract.

## Rules

- Friends stays **off in public builds**: no server URL, setting default `false`. Turn it on only
  in a private test build. A Friends account is fully optional; Cinema and Library work the same
  without it, and restrictions never affect them.
- Friends never receives stream URLs, hosts, request headers, file names, torrent hashes, plugin or
  add-on names or settings, Debrid accounts or tokens, Secret Library content or local profile
  data. Only public catalog ids (`tmdb:movie:603`, `anilist:21`…), titles, formats and episode or
  chapter numbers.
- Hide Friends completely while the Secret Library is open (`privateContextActive`).
- **No external sharing** for Friends content (section 15): no Android share sheet, no links, no
  social accounts, no contacts. The data export is saved as a local file (`ACTION_CREATE_DOCUMENT`).
- Don't touch the island, compass, logo or gestures. Entry points live in Profile and title pages.
- Don't change source-health checks, auto-disable/recovery, plugin settings or Smart Sort.
- Disable the legacy Nuvio Watch Party in **all** builds (see `FRIENDS_MAIN_APP_CHANGES.md` §A).
- Drive/personal-storage policy and its source-health rules: `FRIENDS_MAIN_APP_CHANGES.md` §B.

## 1. Gradle

```kotlin
// settings.gradle.kts: include(":community")
implementation(project(":community"))
```

`:community` adds ZXing (`com.google.zxing:core`, `com.journeyapps:zxing-android-embedded`,
Apache-2.0) for friend QR codes. The scanner's manifest merges the `CAMERA` permission, which is
requested only when the member taps "Scan"; typing the code always works without it. Optional, for
a portrait scanner, add to the app manifest:

```xml
<activity android:name="com.journeyapps.barcodescanner.CaptureActivity"
    android:screenOrientation="fullSensor" tools:replace="screenOrientation" />
```

## 2. CommunityHost (androidMain)

```kotlin
class MugiCommunityHost(...) : CommunityHost {
    override val enabled = settings.friendsEnabled                 // StateFlow<Boolean>, default false
    override val serverUrl = BuildConfig.COMMUNITY_SERVER_URL.ifBlank { null }
    override val localProfileKey = settings.activeProfileOpaqueKey // per-profile accounts and sessions
    override val privateContextActive = secretLibrary.isOpen
    override suspend fun confirmedProgress(mediaKey: String) = cinema.progressForPublicId(mediaKey) // null if private
    override suspend fun publicTitle(mediaKey: String) = catalog.publicTitle(mediaKey)
    override fun localStore(profileKey: String) = CommunityLocalStore(settings, profileKey)
    override fun openTitle(mediaKey: String) = nav.openDetails(mediaKey)
    override suspend fun turnstileToken(siteKey: String) = activity()?.let { AndroidTurnstile.token(it, siteKey, BuildConfig.COMMUNITY_RULES_URL) }
    // Local file only (Storage Access Framework). Never ACTION_SEND.
    override fun saveExport(fileName: String, json: String) = createDocument(activity(), fileName, "application/json", json)
    override fun watchTogether(mediaKey: String, mediaType: String, title: String, episode: PartyEpisode?) =
        nav.openStreamsForParty(mediaKey, episode)       // the normal source picker, the viewer's own sources
    // Friends extras (all optional):
    override fun saveTitle(story: StoryIdentity) = library.saveToMyList(story)          // catalog titles; originals by title/format
    override fun findInMySources(story: StoryIdentity) = nav.searchMySources(story.title, story.mediaKey)
    override fun readTogether(story: StoryIdentity) = nav.openReaderFor(story)
    override fun scheduleReminder(id: String, atMs: Long, text: String) = reminders.schedule(id, atMs, text) // AlarmManager/WorkManager, no Firebase
    override fun cancelReminder(id: String) = reminders.cancel(id)
}
```

## 3. Entry points (Profile on Cinema and Library; title pages)

| Where | Call |
|---|---|
| Profile → "Friends" (Cinema and Library) | `CommunityRoot(community, CommunityEntry.Home, onExit = back)` |
| Title page → "Share with friends" / "Discuss with friends" | `CommunityEntry.ShareTitle(StoryIdentity(format, title, author, year, mediaKey), mediaType)` |
| Title page → "Watch together" (movies, TV, anime, Asian dramas) | `CommunityEntry.StartWatchParty(mediaKey, mediaType, title, season, episode)` |
| Reader → "Read together" | `CommunityEntry.ShareTitle(story)` (the member picks "Start Reading Together") |

`StoryIdentity.mediaKey` is the public catalog id when there is one and `null` for originals
(original web novels get a placeholder cover). Never offer these entries for local files,
downloads or Secret Library items. Hide all entries while `community.state` is `Hidden`.

`CommunityEntry.StoryRoom` (public rooms) now opens sharing instead; public rooms are off on the server.

## 4. Watch Party player adapter and source eligibility

### 4a. Player

```kotlin
class RuntimePartyPlayer(private val runtime: PlayerScreenRuntime) : WatchPartyPlayer {
    // sourceKey: opaque local id of the exact stream playing now (e.g. hash of addonId + final URL).
    // Computed on the device, never sent. Sync only runs while it matches the checked source.
    override fun snapshot() = runtime.playbackSnapshot.let {
        PlayerSnapshot(it.positionMs, it.isPlaying, it.isLoading, it.durationMs, it.playbackSpeed, sourceKey = runtime.currentSourceKey)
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

### 4b. SourceFacts (checked on the device, never sent)

Build `SourceFacts` before synchronization starts **and every time the source changes** (another
stream, plugin, quality, mirror or episode), then:

```kotlin
val checked = SourceEligibility.checkSource(sourceKey, facts)
party?.attachPlayer(RuntimePartyPlayer(runtime), checked)   // first time
party?.updateSource(checked)                                 // on every source change
```

Safety rules built into the session (tested):
- `attachPlayer(player, null)` syncs nothing (fails closed).
- A result only applies to the source key it was made for. If the player reports another key (or
  none), sync stops at once, the person shows "Unsupported source" and no position is sent, until a
  check for the new key arrives. A late result for an old source can't re-enable sync.

Mapping from what the app already has (names from `read-mode`):

| SourceFacts | From |
|---|---|
| `kind` | `StreamItem`: plugin/add-on result → `PluginStream`; `infoHash` with built-in engine → `PluginTorrent`; `serverTarget` (Plex/Jellyfin/Emby, `features/servers`) → `MediaServer`; `features/cloud` items (Premiumize/TorBox cloud, Debrid "my files") → `PersonalCloud`; downloads → `Download`; local files → `LocalFile`; typed/imported links → `CustomUrl`; playlists → `Playlist`; anything else → `Unknown` |
| `providerAdult` | Stremio `manifest.behaviorHints.adult`; Aniyomi `ext.nsfw`; CloudStream `nsfw`; Fenrir `nsfw`; Nuvio → `null` (no flag) |
| `catalogId` | the public id the playback was opened for (`tmdb:movie:603`, `anilist:21`…), `null` if none |
| `catalogAdult` | TMDB `adult`, AniList `isAdult` for that id; `null` if it couldn't be fetched |
| `requestedHost` / `resolvedHost` / `resolvedPath` | host of the URL the plugin returned; host and path after redirects (player's final URL). Lower-case path only |
| `debridResolved` | `StreamItem.debridResolved` |
| `personalLibrary` | true for Debrid/cloud "my files", torrent-cloud folders and any source marked as the user's own library |
| `externalPlayer` | playback handed to another app |
| `dedicatedStoragePlugin` | `SourceEligibility.isDedicatedStoragePlugin(signals)` for the plugin (`FRIENDS_MAIN_APP_CHANGES.md` §B) |

Unsupported (sync stops for that person only; they stay in the party and chat): personal files,
downloads, custom links, playlists, personal cloud and Debrid cloud libraries, media servers,
file-sharing hosts (Drive, OneDrive, Dropbox, MEGA… and Drive index mirrors), external players,
titles without a public catalog id, titles the catalog marks adult, plugins that flag themselves
adult, and anything that can't be checked. Ordinary plugin and Debrid-resolved streams stay
supported. A plugin calling itself Nuvio, Stremio or Aniyomi gets no pass.

### 4c. Player screen

```kotlin
val party by community.activeParty.collectAsState()
val matches = party != null && currentPublicMediaKey == partyInfo?.mediaKey && currentEpisode == partyEpisode
DisposableEffect(party, matches) {
    party?.attachPlayer(if (matches) RuntimePartyPlayer(runtime) else null, SourceEligibility.checkSource(sourceKey, sourceFacts))
    onDispose { party?.attachPlayer(null, null) }
}
LaunchedEffect(sourceKey) { party?.updateSource(SourceEligibility.checkSource(sourceKey, sourceFacts)) }
party?.onLocalPlay(positionMs); party?.onLocalPause(positionMs); party?.onLocalSeek(positionMs)
party?.let { WatchPartyOverlay(it, onOpenChat = { /* phones: collapsible chat */ }) }
// Tablets, unfolded Folds, landscape: video and chat side by side
Row { Box(Modifier.weight(1f)) { /* player */ }; WatchPartySideChat({ /* party chat */ }) }
```

Statuses shown to each person: In sync, Buffering, Synchronizing, Different version (the server
compares video lengths, never sources), Timing uncertain, Unsupported source. Manual timing (±60 s)
and Resync are in the party screen; automatic sync is the default.

## 5. Legacy Nuvio Watch Party: disabled in all builds (coordination)

`features/party` sends device ids, profile links and (when sharing) stream URLs, request headers,
add-on names and file names. Disable it in **every** build, whether or not Friends is on, and keep
the code until Friends' Watch Party is verified. Exact steps and tests:
`FRIENDS_MAIN_APP_CHANGES.md` §A. **This is the main Claude's area**: nothing in `composeApp` was
changed from `feature/private-social`.

## 6. Build configuration

```kotlin
buildConfigField("String", "COMMUNITY_SERVER_URL", "\"\"")   // public builds: Friends stays hidden
buildConfigField("String", "COMMUNITY_RULES_URL", "\"\"")
```

Permissions: `INTERNET` (present); `CAMERA` (merged by the scanner, requested only on "Scan").
Passkeys (owner and moderators only) use Credential Manager and need the `assetlinks.json` key.

## 7. Notifications without Firebase

- While Friends is open: live updates (WebSocket pings with no content) and a 60-second unread poll.
- Optional light background check (WorkManager, ≥15 min, Wi-Fi/unmetered if the member wants):
  `GET /v1/unread` returns counts only. Show "You have new messages" with no names, titles or text.
- Scheduled Watch Parties: `scheduleReminder` with Friends' fixed text.

## 8. Rollback

Set `enabled` to false or remove the entry points. The owner can pause any feature on the server
(Moderation Center → Feature switches). Removing `implementation(project(":community"))` removes everything.
