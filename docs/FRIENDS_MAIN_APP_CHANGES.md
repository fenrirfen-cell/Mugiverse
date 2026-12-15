# Main-app changes requested by MugiVerse Friends (for the main Claude)

Prepared on `feature/private-social`, read-only against the app code (`read-mode` at c1e5995d;
names may have moved). **Nothing in `composeApp/` or `androidApp/` was changed from this branch.**
These are recommendations to implement on the main Claude's branch after Jose approves. Don't
touch the Atlas redesign or book identification work for any of this.

---

## A. Disable the legacy Nuvio Watch Party in **all** builds (Jose's decision)

### Why
`features/party` talks to Nuvio's party service and sends `p_device_id`, profile linking
(`linkProfile(deviceId, profileIndex, memberId)`), and, when the host shares, a `PartyStream` with
the stream `url`, request `headers`, `response_headers`, `addon_name`/`addon_id`, `filename` and
`video_size`. None of that may leave the device under the Friends rules.

### What to change (keep the code; make it unreachable)
1. Add one constant, e.g. `object LegacyWatchParty { const val ENABLED = false }` (commonMain), not a
   setting, so no build or user can turn it back on by accident.
2. `PartyRepository`:
   - `available` → `MutableStateFlow(false)` when `!ENABLED` (ignore `server.capabilities.watchParty`).
   - Guard every entry (`start`, `join`, `rejoin`, `startSession`, `sendStream`, heartbeat,
     `linkProfile`, chat send/list) with `if (!LegacyWatchParty.ENABLED) return` **before** any
     network call or identity lookup.
   - On app start, clear any persisted active party / resume state so nothing reconnects.
3. Entry points:
   - Settings → Watch Party row (`SettingsScreen`, `SettingsDestinations`): hide.
   - `onWatchPartySettingsClick` in `MainAppContent`: remove from the UI.
   - Deep link `AppDeepLink.Party`: consume it and do nothing (optionally a toast "Watch Party now
     lives in Friends"). Don't navigate to `PartyRoute`.
   - `entry<PartyRoute>`: render a small "moved to Friends" screen instead of `PartyScreen`.
   - `StreamDestination`: `PartyRepository.isHostSharedUrl`/`sharedStream` become inert (always
     false/null), so no shared host link is ever played.
4. Keep every file in `features/party` and its tests. Delete them only after Friends' Watch Party
   has been verified on real devices and Jose approves.

### Tests to add (host tests)
- `PartyRepository.available.value == false` in every flavor.
- With a mock HTTP engine, calling each public `PartyRepository` entry makes **zero** requests.
- The party deep link doesn't navigate to `PartyRoute` and doesn't start a session.
- `StreamDestination` never treats a URL as host-shared.

---

## B. Drive and personal-storage sources: stream-level policy

### Findings
- There is no "Drive plugin" type. Drive, OneDrive, MEGA etc. reach the app as ordinary Nuvio,
  Stremio, Aniyomi or CloudStream plugins. Some exist only to browse the user's own storage, while
  many mixed-source anime and drama plugins return some file-hosted streams among others.
- `FenrirSourceHealth` checks a plugin by loading its home page and search. It doesn't look at
  individual streams, so a stream-level policy after resolution doesn't affect it as long as policy
  results are never fed into it.
- What each stream already carries: `url`, `externalUrl`, `infoHash`, `addonId/addonName`,
  `serverTarget` (media servers), `debridResolved`, `behaviorHints`, plus the player's final URL
  after redirects.

### Recommended implementation
1. **One classifier, shared with Friends.** Use `com.mugiverse.community.party.SourceEligibility`
   (already in `:community`, unit-tested): `isFileHost(host)`, the mirror path patterns, and
   `isDedicatedStoragePlugin(StoragePluginSignals)`. Don't write a second copy.
2. **Plugin level: dedicated personal-storage plugins only.** Per installed plugin, keep
   `StoragePluginSignals` on the device:
   - `requiresStorageCredential`: its config asks for a storage sign-in/token/folder id
     (Stremio `behaviorHints.configurable` fields, Nuvio/Aniyomi preference keys; read the keys only,
     never their values);
   - `catalogUsesPrivateIds`: its catalog items aren't public ids (`tmdb:`, `tt…`, `anilist:`, `kitsu:`…);
   - `recentStreams` / `recentFileHostStreams`: counted locally as streams resolve;
   - `userMarkedPersonal`: a "This is my personal storage" switch in the plugin's settings.
   The classifier calls a plugin dedicated only when the member marked it, or it needs a storage
   sign-in **and** lists private items, or it lists private items **and** ≥90% of ≥10 recent
   streams are file-hosted. Names and domains alone never decide.
3. **Stream level for everything else.** Mixed plugins keep their eligible streams; a single
   stream is excluded when its requested or resolved host is a file host, its path matches a mirror
   pattern, it is a `serverTarget`, a cloud-library item, a download, a local file, a custom URL or
   a playlist.
4. **Debrid.** Ordinary `debridResolved` streams from catalog results stay supported. Debrid
   "my files"/cloud-library items (`features/cloud`) are personal storage and stay excluded.
5. **Where it applies.**
   - **Watch Party (required):** build `SourceFacts` (see `COMMUNITY_INTEGRATION.md` §4b) and call
     `SourceEligibility.checkSource(key, facts)` before attaching and on every source change. `key`
     is an opaque local id for exactly that stream (e.g. a hash of addonId + final URL, computed on
     the device and never sent); pass the same key in `PlayerSnapshot.sourceKey`.
   - **App-wide (optional, Jose's call):** show a neutral "Personal storage" label on such streams
     in the stream list, with an optional setting to hide them. Default: label only. Nothing is
     blocked app-wide without Jose's approval.
6. **Never a plugin failure.** A policy exclusion returns its own result (`Excluded(reason)`), not an
   error. It must not:
   - increment failure counters or mark a plugin Slow/Broken in `FenrirSourceHealth`;
   - trigger auto-disable, or count against recovery;
   - change Smart Sort scores (filter or label after sorting, don't reorder);
   - appear in playback error logs as a failure.
   Add a host test: resolving 20 file-hosted streams from a plugin leaves its health status,
   auto-disable state and Smart Sort order exactly as before.
7. **Privacy.** The classifier runs on the device. Hosts, paths, keys, plugin ids and signals are
   never sent to Friends, never logged, and never stored outside the device's own plugin settings.

### Limits to tell users
Plugins describe themselves (Nuvio has no adult flag); file hosts can sit behind proxies, workers
and CDNs; HLS segments can come from other hosts than the playlist; a modified app can skip all
client checks. This reduces misuse; it is not complete protection.

---

## C. Friends integration (summary; details in `COMMUNITY_INTEGRATION.md`)
- Friends optional and off by default; public Community stays disabled (the server runs
  `privateOnly`; the app shows Friends instead of Community).
- Profile → Friends on Cinema and Library; title pages: "Share with friends" (any story, including
  originals without a catalog id) and "Watch together".
- Host hooks: `saveTitle` (Library/My List), `findInMySources`, `readTogether`, `scheduleReminder`,
  `saveExport` (Storage Access Framework only).
- Hide Friends while the Secret Library is open; never offer sharing for Secret Library items,
  local files or downloads; never pass URLs or source details into `StoryIdentity`.
- Player: `RuntimePartyPlayer` reporting `sourceKey`; `attachPlayer(player, checkSource(key, facts))`;
  `updateSource(...)` on every source change.
