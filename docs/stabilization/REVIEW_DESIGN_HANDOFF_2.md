# Review of "MugiVerse Claude Design Handoff 2" against the code (read-only)

Date: 2026-12-13. App: `feature/atlas-3` (r701 code). Reader: tsundoku `9e30e0d` (pinned by that branch).
KB: `mugiverse-kb`. No code was changed for this review. **Wait for the owner's approval before building.**
Paths: `cm/` = `composeApp/src/commonMain/kotlin/com/nuvio/app/`, `rd/` = tsundoku `app/src/main/java/eu/kanade/`.

## Decisions since the handoff was written
- **Tracker keys: "use your own key", not GitHub.** The owner doesn't want their Trakt/Simkl/MDBList keys inside public
  APKs. Leave them out of the `LOCAL_PROPERTIES` secret; add a Settings field instead (see 1). Keep the Nuvio Supabase lines.
- My earlier claim that r701 "has the tracker keys" was wrong: the strings I compared are present even in r700
  (built with no keys). Page 16 is right: no build has Trakt/Simkl/MDBList configured.

## Verdict table

| Area | Verdict | Where (reuse) | Gap / risk |
|---|---|---|---|
| Tracker keys (BYO) | Needs work, small | `composeApp/build.gradle.kts` `GenerateRuntimeConfigsTask` → `TraktConfig`, `SimklConfig`, `MdbListConfig`; status strings `settings_*_missing_credentials` shown by `TrackingProviderCard` (`cm/features/settings/TrackingProviderCards.kt`); `SettingsSecretTextField.kt` exists | Constants are read directly in `TraktAuthRepository`, `TraktPublicListSourceResolver`, `SimklAuthRepository`, `SimklApiMetadata`, `player/skip/SimklIdResolver`; MDBList already takes `MdbListConfiguration` (easiest). Add one runtime provider (user value → build value). Changing a key must sign that tracker out. Store keys encrypted (Simkl/MDBList already use AES-GCM Keystore); **Trakt tokens are plain JSON in `nuvio_trakt_auth`** – encrypt while there. composeApp has no backup skip list; keep keys out of any backup. |
| Shared AniList/MAL sign-in | Needs dependency/device test | Reader: `TrackerManager`, `Anilist.kt`, `MyAnimeListApi` (built-in client IDs, `TrackPreferences` private keys, `TrackLoginActivity`, `tsundoku://` redirects). Cinema has **no** AniList/MAL account code. | One process (`androidApp` hosts both), so a bridge in `androidApp/.../readmode` (like `AtlasExpansionWiring`) can hand Cinema the reader's token. New code; anime list writes need building. Not first release. |
| Shared Trackers screen | Needs work | Cinema: `TrackingSettingsPage.kt` (+ Library Source / Watch Progress pickers, keep them); reader tracker list | Two separate UIs today; one screen = Cinema screen + a reader section via the same bridge. |
| Settings double header | Needs work, small | `NuvioScreenHeader` (`cm/core/ui/Components.kt:137`) is the reusable single header | `MobileSettingsScreen` (~613–640) still draws the sticky "Settings" header when a Modern group is open, and `MugiSettingsTitle` (`SettingsRootPage.kt:541`) draws a second one. Drop one. |
| Island over Settings content | Needs work + device test | `nuvioSafeBottomPadding` (`core/ui/PlatformInsets.kt`), overlay padding from `MugiBarSpace.height` (`mugi/MugiClearWater.kt:348`, set in `MainTabsDestination.kt:342-366`) | Likely: 126 dp fallback before first measure, and full-screen pages in `SettingsFullScreenPages.kt` get 0 overlay padding. Confirm on the Fold. |
| Startup (Last used/Cinema/Library) | Reusable now | `cm/mugi/MugiStartup.kt`, `ReadModeController.redirectLaunchIfNeeded` | Secret Library cannot auto-open (lock + `forgetSecret`). Keep. |
| One mode-switch target per mode | Reusable now | Swipe in `ClearWaterReadBar` (`rd/presentation/components/MugiReadClearWater.kt:338`) / `ClearWaterBar`; switch via `ReadModeController` (two activities, `REORDER_TO_FRONT`); `EmbeddedHost.swipeModes` already turns the swipe off | Add the round Watch/Library button; set swipe off. **Conflict with "return to the same spot":** Read jumps back to the Novels tab after 60 s away (`HomeScreen` ON_RESUME, `EmbeddedHost.leftReadAt`) and Cinema returns to the home tab unless `mugiBackSoon` – remove both rules for the button switch. |
| Compass hold / tap | Reusable now | `ReadEternalLens` (~480 ms hold, slop cancels) | Tap must do nothing: today Cinema's compass tap opens Atlas (`MugiClearWater.kt:537`). |
| Thumbwheel | Needs work, small | `FenrirScrollingHeader.grids[page]` `LazyGridState`; list from `getItemsForCategory` sorted by `applySort`; item i = grid index i+1 | Pagination mode only has loaded pages in memory (wheel should page in or be off there). Start-only-on-grip isolation needs a device test. |
| Scroll compaction | Reusable now | `FenrirScrollingHeader`, `MugiCompactLibraryBar`, `FenrirBars.shown` | Freeze during wheel drag; animate size/opacity only. |
| Library grid 3:4 covers | Needs work, small | `FenrirLibraryGridItem` (`FenrirLibraryParts.kt:693`) | Covers use `FenrirTomeRatio = 640/700` (nearly square) – that's why they look square. Change to 3:4; collector shelf puts the title only on the cover. |
| Bottom inset for last row | Reusable now | `mugiIslandBottomInset()`, `LocalMugiIslandInset + 12dp` | – |
| Private + Undo from grid | Reusable now | `MugiLibrarySelectionBar` (Private), `Vault.makePrivate/undo`, `MugiCollectionMove.undo`, `MugiPrivacyUndoBar` | Undo memory: last 8, lost if the process dies. Message must omit the title (check text). |
| Secret Library exclusion | Reusable now | `LibraryView.filter`, `readRediscover`, `FenrirReadForYou.publicLibrary`, `MugiBookIdentity.regularLibrary()` | New surfaces (shelves, chips, Read the story) must go through `regularLibrary()`. |
| Smart Shelves data | Reusable now | `LibraryManga` (totalChapters, readCount, unreadCount, latestUpload, lastRead, downloadCount), `Manga.nextUpdate/fetchInterval` | Pure local queries; compute off the main thread. |
| Reading For You / Rediscover | Reusable now | `readRediscover()` (local), `FenrirReadForYou` (30 min memory), `MugiDiscovery.refresh` (1-day file cache) | Persist For You to disk so it shows instantly; openable-only filter. |
| **Shared media classifier** | Needs work | 6 rules today: `CinemaCalendar`/`CinemaReleases`, `DramaRepository.schedule`/`regionOf` (two versions disagree: country AND vs OR language), `AtlasRepository.tvKind` + `AtlasUniverseRepository.tvKind`, `LibraryItem.mugiKind()` + `VoyageDramas`, `SurpriseScreen`/`toCandidate`, `voyageModeForWatch`/`watchModeOf` | One `classify(type,id,genres,originCountry,lang,mediaCategory)` + cached TMDB lookup (extend `regionOf` to movies). Today: JP animated films and Asian live-action films are always Movies; Western cartoons vanish from the TV calendar; K-dramas can appear in TV Shows. |
| Calendar → Following | Needs work | `CinemaCalendar` (4 categories + K/C/J), `AtlasStore.follows`, `ReleaseRadar.kt`, `AtlasAlerts` → `EpisodeReleaseNotificationsRepository` | Following only covers franchises from watch history; a title-page Follow needs a franchise-key resolver (`AtlasUniverseRepository.universe(seed)`). Merge `AniDramaReminders` alerts. |
| Title page cleanup | Reusable now | `MetaDetailsScreen.kt:1225-1227` (tablet), `:2407-2411` (phone): `AvailabilityCard` (`mugi/MugiServices.kt:359`), `AtlasStoryTools` (`AtlasXHost.kt`), `FenrirFoundInRow` "Plugins" badge (`FenrirFoundIn.kt:141,192`) | No "Where to watch" link exists in code (only the JustWatch line). Follow and Characters buttons are new: Characters = `CharacterGallery` (`StoryMemory.kt:721`). |
| Hide Atlas | Reusable now, needs a flag | Entries: compass tap (`MugiClearWater.kt:537`), `RadarAlertsRow` (`MugiShell.kt:403`), Story tools on details, Rediscover shelf host | No flag in `AppFeaturePolicy`; add `atlasEnabled` and guard those sites. |
| Cinema Home For You / Rediscover | Needs work | `RediscoveryShelf` (`SmartRediscovery.kt:173`), `FenrirForYou.kt` (dialog) | **Slow by design today:** For You fans out 8 seeds × 25 s (Cinemeta search + full meta + related); Rediscover recomputes over 9 flows on every change with per-item rating calls, nothing persisted. Precompute in background, persist, show cached. |
| Read the story (anime → book) | Needs dependency/device test | KB `basedOn.json` (2,435 anime → 1,443 manga, 469 novels, 586 unknown type), `ids.json` (7,148 anime), `types.json`; AniList SOURCE relations in `AtlasRepository` Crossroads (manga only), `AtlasUniverseRepository` (3-day cache); `MugiSourceFind` (pinned sources ranked first, 15 s/search, semaphore 3, file cache `mugi_find`) | **No drama coverage** in the KB. Sequel/continuation data empty (`continuations.json` etc.). Needs a 5 s total budget + cancel on leave (today 15 s per search). |
| Has an anime (book page) | Needs work | `MugiBookIdentity.Match` (trusted/usable), `BookMatchRules.Verdict`, KB `basedOn` reverse, `EmbeddedHost.openWatchIds` | Show only for `trusted` matches. |

## Recommended first Fold-tested release (small)
1. **Use-your-own tracker key** for Trakt / Simkl / MDBList (runtime provider, encrypted, sign out on change,
   "Unavailable · add your key" status). Then the r701 checks (Continue without account → Trakt → Continue Watching).
2. **Settings:** one header in nested pages; bottom padding so the last row clears the island.
3. **Title page:** remove `AvailabilityCard` and `AtlasStoryTools`; add a Characters button (Story Memory gallery);
   "Plugins · checking" only during a check.
4. **Hide Atlas** behind `atlasEnabled` (compass tap does nothing; Rediscover stays).
5. **Mode switch:** round Watch/Library button, island swipe off, no reset after 60 s.

Acceptance on the Fold (cover first): every Settings row reachable above the island; Trakt signs in with a pasted key and
restores Continue Watching; title page has no availability box or Story tools; compass tap does nothing, hold opens
Secret Library; Watch/Library tap returns to the same scroll position; Private + Undo still works.

## Next releases
- 2: Shared classifier + Calendar → Following + title-page Follow.
- 3: Library home (3:4 covers, chips, rail count/sort, thumbwheel), Smart Shelves, cached For You (both sides).
- 4: Read the story (5 s budget) + Has an anime; shared AniList/MAL sign-in bridge; shared Trackers screen.
- Later: Friends, Watch Party, TV.

## Parallel work for other sessions (no shared files)
- Session A (Cinema `composeApp`): items 1–4 of the first release.
- Session B (reader tsundoku + `androidApp/readmode`): item 5 and later the Library home / thumbwheel.
- Session C (later): shared classifier (touches `anidrama/`, `voyage/`, `features/library/`, `atlas/`).
Each on its own `feature/` branch; merge into one test build; Fold test before release.
