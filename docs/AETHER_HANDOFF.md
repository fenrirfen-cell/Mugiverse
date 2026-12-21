# MugiVerse Aether — handoff checkpoint

Written by Claude (session 01HSnMtVrysQLkf7EkGeR9ae), 2026-12-06. Read this before editing. Do not
repeat completed work or re-run completed expensive tests.

## Repositories and branches

| Repo | Branch | Purpose |
|---|---|---|
| fenrirfen-cell/Mugiverse (app) | `read-mode` | Main line; releases are built from here (fenrir-build.yml) |
| | `rollback/pre-aether-r495` | Rollback point = r495 (tags can't be pushed from Claude's proxy) |
| | `aether/nav` | Aether navigation (this checkpoint) — see "Status" for merge state |
| fenrirfen-cell/tsundoku1.0.0 (Read engine, submodule `tsundoku`) | `nuvio-embed` | Main line for the Read side |
| | `rollback/pre-aether-r495` | Rollback point |
| | `aether/nav` | Library compass tap / swipe back to Cinema |

Release flow: merge tsundoku PR into `nuvio-embed` (merge commit) → bump `tsundoku` submodule on an
app branch → set `whats-new.md` (≤4 bullets) → squash-merge into `read-mode` → dispatch
`fenrir-build.yml` on `read-mode` with `force=true`, `beta=true`. Test-only builds: dispatch on the
branch with `publish=false`. Emulator screenshots: dispatch `mugi-screens.yml` with
`inputs[run_id]=<build run id>`; results are force-pushed to the `mugi-screens` branch (artifact
downloads are blocked by the proxy). Phone results: job log lines starting `move:`.

## Releases

- r495 — last pre-Aether beta (known good).
- r499 — Aether phase 1 (Cinema bar, categories, Anime/Drama dropdowns).
- Next: Aether navigation (see Status).

## Done (Aether)

1. **Phase 1a — Cinema bar (Modern)**: `composeApp/.../mugi/MugiAether.kt` (new),
   `MainTabsDestination.kt` (bar placement), `readmode/ModeBarLayout.kt` (+100 dp content offset),
   `features/anidrama/AniDramaScreen.kt` (Calendar request). Cinema | Library, Calendar | Sources,
   Movies · TV Shows · Anime · Asian Drama. Movies/TV = Watch Home with `MugiWatch.kind`;
   Anime/Drama = Ani-Drama tab with `MugiAniState.region`. Calendar: Ani-Drama calendar chip
   (Movies/TV: "not available yet" dialog). Sources: `FenrirSourcesHub.open()`. Library:
   `ReadModeBridge.openRead` (Read lock unchanged).
2. **Phase 1b — compact discovery dropdowns** for Anime (discovery + Dub/Sub/Both) and Asian Drama
   (discovery + K/C/J single-select). All existing options kept. `MugiAether.DiscoveryRow`.
3. **Navigation**: compass tap and full-island swipe switch Cinema <-> Library (Modern only;
   Voyage unchanged). `MugiAether.lastCinema` remembers Watch vs Ani-Drama; Read side reads it via
   `EmbeddedHost.aetherCinemaIsAniDrama` (set in `androidApp/.../NuvioReadApplication.kt`).
   App: `mugiNeighbour` + lens `onTap` in `MugiClearWater.kt`. Read: `aetherCinema()` +
   `onTap` in `tsundoku/.../MugiReadClearWater.kt`. Compass hold in Read still reveals Secret.
   Assistant moved into the Modern header (`MugiShell.kt`, `MugiModernHeader`), since the compass
   popover (its old home) no longer opens in Aether.
4. Screenshot script: `go_mode()` now switches through the Cinema bar.

## Remaining (in order)

1. **Startup setting**: Last used (default) / Cinema / Library. Restore last permitted environment
   and its category; if Library is locked show its door first; never auto-enter Secret. Persist
   `MugiAether.lastCinema` and the category (it is in-memory today).
2. **Movies/TV discovery dropdown** (Trending, Popular, New, Top Rated, Upcoming) as an optional
   TMDB supplement above the add-on catalogs (do not replace add-on rows). No Movies/TV type
   dropdown (the category is the type).
3. **Anime format filters** (provider-supported formats) and **season/year** in the compact row
   (today Seasons is inside the Seasons discovery option); Drama Genres/Networks stay options.
4. **Search and Discover** per 01_AETHER.md "Search and Discover" (four categories, genre cards,
   View All sheet, per-category state). Not started.
5. **My List** separated by category. Not started.
6. **Voyage** version of the Cinema bar and navigation (currently Modern only).
7. **Foldables**: the Fold-outer and Fold-inner emulator runs stop early in the screenshot script
   (script issue, pre-existing); verify header height on the Fold outer screen.
8. Then Atlas feasibility report (02_ATLAS.md) — no implementation before approval.

## Known issues

- Screenshot script: after the Smart Categories toggles in `move_checks`, the script loses track of
  whether the Secret Library is revealed, so the last 6 `move:` lines FAIL. App behaviour verified
  manually in the screenshots (books in the right collection). Script fix: re-read the reveal
  state from the UI (crimson "Secret" header) before each step instead of toggling blindly.
- Fold outer / Fold inner script runs stop after the first shots (pre-existing).
- Movies/TV Calendar not available (no data source yet), shown honestly in a dialog.

## Test status

See the bottom of this file (updated at each checkpoint).

### Test status (checkpoint 1, aether/nav build 47687789716, emulator run 53)

PASS: compile + all automated tests (fenrir-build test-only); startup; profile chooser; add-on setup;
Cinema bar and four categories (phone, tablet; run 51); Anime dropdowns render (Airing / Both);
Assistant in header; Library opens from the Cinema bar; compass hold in Library reveals Secret
(screenshot blank = FLAG_SECURE, as designed) and locks again; compass tap in Library returns to the
last Cinema side (Ani-Drama). Library smart-sort moves / restart / Secret contents: PASS on the
phase 1a build (run 51 log, `move:` lines).

NOT RUN / PENDING: Library moves on this build (script left the app at `40_back_to_watch` — its
Back presses reach the launcher now that Read is entered from Cinema; fix the script to re-launch
the app before `real_books`); "lock all of Read" (timeout / background / while reading) — never
covered by the script, verify manually or add a script step with `locksettings` PIN; playback;
Fold outer/inner; Voyage; RTL; font scaling; reduced motion; Android Back behaviour review.

### Checkpoint 1 — final state (2026-12-06)

- Released: **r501** https://github.com/fenrirfen-cell/Mugiverse/releases/tag/fenrir-1.1.0-beta.3-r501
  (build run 47693217218). Contains Aether phase 1a/1b + navigation + Assistant in header.
- App `read-mode` HEAD: `13c423b74f73` (before this doc-only commit). Read submodule (`nuvio-embed`): `9a4e6a5f6e03`.
- Working trees clean; no uncommitted changes; no locks. Feature branches `aether/phase1`,
  `aether/fix1`, `aether/nav` are merged (squash) and can be ignored.
- No emulator run has been made on r501 itself: the last run (53) was on the identical code except
  the screen-reader labels and the Read submodule merge commit.
- Next recommended task: fix the screenshot script's `real_books` entry (re-launch app / go to
  Library via the Cinema bar), re-run `mugi-screens.yml` on build 47693217218 to cover Library moves
  on r501, then Remaining item 1 (startup setting).

## Checkpoint 2 (2026-12-06)
Done:
- Header: Calendar/Sources without arrows; Calendar opens existing calendar; Sources opens `FenrirSourceSheet` (bottom sheet reusing `FenrirSourcePickerPanel(sheet=true)`, same checker/cached health, Manage Sources / Add Extensions kept).
- Assistant tile next to Alerts in Modern header.
- Voyage marked "under construction" in both settings screens (nothing removed). Do not spend work on Voyage.
- Compile fix: tsundoku MugiReadSettings.kt label uses `Color(0xFF91A0AE)` (`C.Muted` does not exist).
Remaining (in order):
1. Emulator re-run on new build; fix `mugi_screens.py` real_books/move checks (script exits to launcher at 40_back_to_watch).
2. Startup setting (Last used / Cinema / Library), persist `MugiAether.lastCinema` + category. Never auto-enter Secret; locked Library shows door first.
3. Movies/TV "Home ▾" discovery selector + Filters; anime format/season filters.
4. Search/Discover redesign (4 categories, genre cards, View All sheet); My List split by category.
5. Fold cover/inner polish for Modern.
6. Atlas feasibility report only.
Rollback: branch `rollback/pre-aether-r495` in both repos.

## Checkpoint 3 (2026-12-06) — Modern catalog organizer
read-mode squash 767946e1. Files: mugi/MugiCatalogs.kt (new), mugi/MugiAether.kt (ToolsRow onCatalogs),
MainTabsDestination.kt (sheet, slim bar, header backdrop), features/home/HomeScreen.kt (renderedKeys + jump),
features/home/HomeCatalogSettingsRepository.kt (local `pinned`, `type`, `setPinned`), readmode/ModeBarLayout.kt
(MugiHeaderScroll: quickReturn, collapse, pageScrolled, vertical-only), .github/scripts/mugi_screens.py
(`catalog_checks`, workflow input `only=catalogs`).
Reused: HomeCatalogSettingsRepository (per profile, synced; key manifestId:type:catalogId). Hide = existing
`enabled`; reorder = existing moveByIndex; pin = local flag (kept through account sync, not pushed) + a reorder.
No new network calls; See All, pagination, Spotlight, Continue Watching untouched.
Tested (emulator, catalogs flow): phone, Fold inner, tablet PASS (slim bar, sheet, order mode, jump, quick return).
Fold cover NOT TESTED (emulator stopped at launch). Profile switch / private isolation NOT TESTED (organizer only
reads Home catalog settings, no titles). Benchmarks NOT TESTED.
Gaps / next:
- Catalogs only for Movies/TV (Nuvio Home add-on catalogs). Anime/Drama use Ani-Drama's own discovery; not wired.
- Catalogs sits on the Calendar/Sources row (icon-only under 380dp); Movies/TV still has no "Home ▾"/Filters row.
- Reorder = up/down buttons in edit mode (no drag handles); long-press on row heading not added.
- Jump to an unloaded row shows a "still loading" note instead of a placeholder; no focus cue.
- Quick-return header fades in mid-slide (alpha); check it on device.
- Remaining earlier list: startup setting, Search/Discover, My List by category, Atlas feasibility.

## Checkpoint 4 (2026-12-06) — Modern corrections
read-mode squash cd129c06 (release after r505).
- Accent: Modern uses ice blue #7DD3FC everywhere. `MugiMode.modernAccent` for WATCH/ANI_DRAMA/READ = #7DD3FC
  (Voyage colours unchanged); `ColorScheme.mugi` onPrimary dark #06222E; default theme FENRIR -> `ThemeColors.ModernIce`
  in Modern (other picked themes unchanged, but `ColorScheme.mugi` still sets primary to the mode accent, so a
  picked theme does not override the Mugi screens — follow-up if the user wants theme choice to win).
  Also: compass rim (MugiCompassDial), Spotlight Play pill (FenrirHeroCard), HomeRed/ForYouRed getters,
  pull-to-refresh indicators. Semantic health colours untouched.
- Sources sheet (Modern): `pickerColors()` returns a Modern palette on the compact (non-Voyage) layout; `Red`/`RedSoft`
  in FenrirSourceHomeUi are getters -> accent in Modern; "+ Add extensions" uses `onPrimary` (dark ink).
- Cinema Calendar: `features/anidrama/CinemaCalendar.kt` (Dialog, Anime | Asian Drama + K/C/J), reuses
  `AniDramaCalendarView` (same loaders/caches/reminders/week-month/My shows). Opens from Calendar in any category;
  category unchanged (emulator verified). Reading calendar untouched.
- Movies/TV release calendar (future, no dates invented): candidates are TMDB /movie/upcoming, /tv/on_the_air and
  season air_date (TMDB already used by DramaRepository/collections), `features/watchprogress/AirDateUtils.kt` for
  followed shows, and Trakt calendars if a Trakt tracker is connected. Needs a loader returning
  AniDramaScheduleEntry-like rows, then a "Movies / TV" segment in CinemaCalendar.
Tested: phone emulator — Sources sheet Modern, Calendar (anime + K-drama), category kept, catalogs organizer.
NOT TESTED: Fold cover (emulator stops at launch for that size), white-on-accent text audit on every screen.
Remaining Voyage-colour audit: grep `Color(0xFFFF4D57)`, `0xFFDE3038`, `MugiPalette.Gold` under mugi/ readmode/ features/.

## Checkpoint 5 (2026-12-06) — final Modern package + audits
Released from read-mode 79b7a6fb: responsive Continue Watching (MugiResumeRail: card 300–360dp × fontScale,
count from width; phone = 1 + peek), header Log · Assistant · Surprise · Alerts with the supplied Assistant vector
(MugiAether.AssistantIcon), AniDramaColors PurpleDark/Gold follow the Modern accent, equal centred
Calendar | Catalogs | Sources. CW sizing NOT TESTED on device (the emulator has no watch history).

### Sources health (branch aether/sources-health)
Existing: FenrirSourceHealth (Checking/Working/Slow/Broken, 4 at a time, 20 s timeout, home rows then search
"the"), status kept in memory for the session, Check sources wired, per-row hide (visibility) and Show hidden.
Added (UI only): lastChecked time, "Checked Xm ago", Modern status dot + label on the right ("Not checked" until
a check ran), local "Find a plugin…" search when a group has > 6 sources.
User decision (Dec 6): auto turn-off is OFF until the checker is fixed — checkAll() now only records status
(turnedOff stays empty). Re-enable only if the user asks.
Results are not persisted across app restarts (session cache only). Playback-only sources aren't checked or listed.

### Movies / TV calendar audit (no code yet)
- Followed TV shows: EpisodeReleaseNotificationsRepository already builds per-episode release dates from
  add-on meta (`episode.released`) for library shows → real "My shows" TV calendar, no new API.
- TMDB (needs the user's TMDB key in settings): already calls discover/movie|tv with primary_release_date /
  first_air_date ranges (TmdbCollectionSourceResolver), movie/{id}/release_dates, tv/{id}/season/{n}
  (episode air_date). Enough for "All" movie releases by date and TV premieres; regional dates via release_dates.
- Trakt: only sync/history/playback/ratings/comments/search used; /calendars/my/shows|movies would be a new
  endpoint on the existing login (optional, user's own list).
- Simkl: sync/library only; no calendar endpoint in use.
- Plan: a `CinemaCalendar` "Movies" and "TV Shows" segment feeding AniDramaCalendarView with
  AniDramaScheduleEntry rows (TMDB loader + followed-show loader), same caching, reminders, My shows filter.
  Fetch lazily when the segment opens (no startup cost). Reading calendar stays in Library.

## Checkpoint 6 (2026-12-06) — r515
- Catalog jump root cause: HomeScreen's LaunchedEffect(mugiJump) set jump=null, which restarted the effect and
  cancelled the scroll mid-way. Now keyed on nonce + MugiCatalogs.claim(); lands via scrollToItem + scrollBy(-bar).
  Emulator: each catalog lands on its own row; rows near the list end can't go higher than the end allows.
  NOT TESTED: personalized / duplicate-name catalogs (the test profile only has Cinemeta's 2 movie catalogs).
- Header: extraHeight 112dp, 8dp gap Cinema|Library -> buttons, header tiles 58–76dp wide by screen width.
- Catalogs sheet: removed duplicate nav-bar inset (M3 sheet already pads it).
- Source checker: status only (no auto turn-off) per user.
- Still open: Fold cover screenshots (emulator stops at launch for that size), CW sizing on a device with history,
  Movies/TV calendar implementation (see audit in checkpoint 5), white-on-accent text audit.

## Checkpoint 7 (2026-12-07) — Atlas Phase 1 + Cinema scroll fix
Releases: r519 = Atlas Phase 1; next release (read-mode 4df6c009) = scroll fix + drama shelves.
### Atlas Phase 1 (done)
`features/atlas/` AtlasGraph.kt (model, main/optional/skippable, completion over released only), AtlasRepository.kt
(on demand; seeds = local watched state incl. Trakt/Simkl sync, no new tracker calls; TMDB movie->collection, tv seasons
incl. specials; AniList direct relations by anilist:/mal: ids; Kitsu ids counted as "couldn't link"; AniDramaDiskCache with
saved-copy fallback offline; bounded concurrency), AtlasScreen.kt (Unexplored; Story Paths/Following placeholders),
`atlasAniListPreview` in AniDramaMeta.kt, compass tap -> AtlasNav.open (MugiClearWater), host in MainTabsDestination.
Unit test: commonTest/features/atlas/AtlasGraphTest. Emulator: Atlas opens (empty state: emulator has no history).
NOT TESTED with real history. Next: Phase 2 Story Paths (see docs/atlas/ATLAS_HANDOFF.md).
### Cinema scroll/header glitch (root cause fixed)
Was: page padded by (header height + offset) -> whole page re-measured every scroll frame while nested scroll consumed the
gesture (all categories). Now: fixed-size page, `.layout{}` placement follows `MugiHeaderScroll.offsetPx`; collapse stops at
the slim bar (56dp reserve); slim bar on all four categories (Catalogs only Movies/TV); header returns from the list's real
top (`MugiHeaderScroll.settleAtTop()` called by Home and the Ani-Drama overview from their LazyListState); no instant snap.
Library (tsundoku) header uses its own code — NOT inspected for the same issue yet.
### Asian Drama overview
Released today / Earlier this week / Earlier this month / Recently premiered; each show once (first shelf wins); empty hidden.
Anime overview not restructured (no duplicate shelves found there); Movies/TV use provider catalogs (untouched).
### Remaining from the "Modern 10/10" brief
- Premium polish: tighten space between category selector and filters, dropdown sizing, poster dimension/corner/spacing
  standardisation, title/episode/date/network alignment.
- Spotlight height reduction; single-item/empty rows spacing; CW verified only by code (no history on emulator).
- Device checks: Fold cover (emulator stops at launch), landscape, font scaling.
- Library header: check for the same scroll pattern.

## Checkpoint 8 (2026-12-07) — r525
- Atlas Story Paths (Phase 2a): release order per franchise, extras indented, Main story only switch, "Not placed" for
  undated entries, incomplete-timeline flag, titles only (spoiler-safe). Finished franchises kept for Story Paths.
- Anime full story line on demand: `AtlasRepository.expandAnime()` follows AniList SEQUEL/PREQUEL (max 15, cached 3 d,
  2 concurrent) when a path is opened; side stories/spin-offs/alternates/recaps attached as extras.
- Atlas names the watched titles it couldn't link (Kitsu-only anime ids; movies TMDB couldn't resolve).
- Ani-Drama overview top padding 2dp in Modern (filters closer to the category selector).
- Library (tsundoku) has no collapsing-header code -> the Cinema scroll root cause doesn't apply there.
Next for Atlas: Phase 2b evidence engine (chronological/community tracks with Verified/High confidence/Community labels),
custom order store, Kitsu->AniList id mapping (licence check first), then Phase 3 Following.
