# MugiVerse — current handoff (Dec 7, 2026)

**Start here.** Then read `docs/atlas/ATLAS_HANDOFF.md`, `docs/ATLAS_FEASIBILITY.md` (v3 = binding), `docs/AETHER_HANDOFF.md` (checkpoints 1–8).
Repo `fenrirfen-cell/Mugiverse`, branch `read-mode`. Read engine submodule `tsundoku` → `fenrirfen-cell/tsundoku1.0.0` `nuvio-embed`.
Rules: Modern first, Voyage stays "under construction", Kids security stays postponed, no new APIs without licence check,
whats-new ≤ 4 bullets, commits/PRs end with the Claude attribution lines. Build/test/release workflow: see ATLAS_HANDOFF "Workflow".
Robolectric `MavenArtifactFetcher` assertion failures are a download flake → `rerun-failed-jobs`.

## Status by area (inspected in code, not just "released")

| Area | Status | Where |
|---|---|---|
| Atlas graph + Unexplored | **Done** (TMDB collections + seasons incl. specials, AniList direct relations, Kitsu→AniList via arm.haglund.dev, cache w/ offline fallback, unlinked titles named, auto-rebuild >10 min, Refreshing bar) | `features/atlas/AtlasRepository.kt`, `AtlasGraph.kt` |
| Atlas categories (All/Movies/TV/Anime/Asian Drama) | **Done** (TV kind from TMDB genre 16 / origin country) | `AtlasScreen.kt` CategoryChips, `tvKind()` |
| Story Paths – release order | **Done** (main + indented extras, Main story only, Not placed, incomplete flag, spoiler-safe titles only) | `AtlasScreen.kt` StoryPaths |
| Story Paths – full anime line | **Done** on demand (SEQUEL/PREQUEL BFS ≤15) | `expandAnime()` |
| Story Paths – custom order | **Done** (Edit order / Reset, per profile, device-only) | `AtlasStore.kt` |
| Story Paths – chronological / community + evidence labels (Verified / High confidence / Community) | **Not started** | design: FEASIBILITY v3 R1–R3, R5 |
| Following + suggested follows | **Done (in-app)**: Coming (dated) / Out now / caught up; suggestions with Not now | `AtlasScreen.kt` Following |
| Following – release alerts | **Done**: dated upcoming entries of followed franchises saved per profile (`AtlasStore.alerts`) and scheduled by `EpisodeReleaseNotificationsRepository` (same setting/permission) | `AtlasStore.kt` |
| Catch-up planner / remaining watch time | **Not started** (needs runtimes: TMDB `runtime`/`episode_run_time`, AniList `duration`) | |
| Crossroads (Cinema side) | **Done**: AniList SOURCE manga/novel as a public fact in Story Paths; no Library data. Library-side = Reading Atlas (not started) | `AtlasRepository.kt` basedOn |
| Reading Atlas (tsundoku) | **Not started** — inside unlocked regular Library only; never Secret | tsundoku `data/library/MugiMetadata.kt` (relations query) |
| Trakt in Atlas | Phase 1 uses local synced history only (no new calls). Lists/calendars endpoints **not wired** (flags planned) | ATLAS_HANDOFF "Trakt in Atlas" |
| Compass → Atlas | **Done** (tap in Cinema; swipe/tab = Library; Library hold = Secret unchanged) | `mugi/MugiClearWater.kt` |
| Cinema header scroll glitch | **Fixed at root** (fixed-size page placement, collapse stops at slim bar, top from real list state) | `MainTabsDestination.kt`, `readmode/ModeBarLayout.kt` |
| Catalog organizer + jump | **Done** (jump cancel bug fixed; lands under slim bar) — rows near list end can't go higher | `mugi/MugiCatalogs.kt`, `HomeScreen.kt` |
| Drama release shelves dedupe | **Done** (Today / Earlier this week / Earlier this month / Recently premiered) | `AniDramaScreen.kt` |
| Anime overview shelf dedupe | Not needed (no duplicate auto shelves found) | |
| Movies / TV release calendar | **Done** (Movies: TMDB discover by release date; TV: Library + popular airing shows, episode dates from season details; no animation) — not verified with data on emulator | `features/anidrama/CinemaReleases.kt`, `CinemaCalendar.kt` |
| Anime / Drama calendars | **Done** (Cinema Calendar, any category) | `CinemaCalendar.kt` |
| Sources sheet + real health | **Done** (status right, last checked, plugin search, auto-off until working again) | `readmode/FenrirSourceHomeUi.kt`, `FenrirSourceHealth.kt`, `FenrirSourceFlags.kt` |
| Header spacing / icon alignment | **Done** (Log·Assistant·Surprise·Alerts, responsive tile width) | `mugi/MugiShell.kt` |
| Spotlight sizing | OK (cards sized by width; 1 / 2 / 3 across) — no change needed | `readmode/FenrirHomeParts.kt` |
| Continue Watching sizing | **Done in code** (300–360dp × font scale, 1+peek on phones) — **not verified on device with history** | `mugi/MugiVerseScreens.kt` |
| Search / Discover redesign (4 categories, genre cards, View All) | **Not started** | `features/search/*` |
| My List by category | **Already existed** (Cinema: All/Movies/Series; Anime/Drama: All/Anime/Drama, TMDB-classified) | `features/library/LibraryScreen.kt`, `MugiLibrary.kt` |
| Movies/TV "Home ▾" + Filters row | **Not started** | |
| White-on-accent text audit | Partly (theme onPrimary dark; App Style chips fixed) — full sweep pending | |
| Library header | No collapsing code → root cause doesn't apply | tsundoku |

## Known bugs / risks
- **FIXED (Dec 7, padding/placement read the header range at different times):** Fold cover Movies home showed an empty gap (~1 row) between the category selector
  and Spotlight. Asian Drama is fine. Suspect: compact header (MugiModernHeader `compact` < 360dp) is shorter than
  `modeBarHeight()` assumes, or an empty Continue Watching item on narrow width. Screens: branch `mugi-screens`,
  `fold_cover/01_watch_home.png`. Atlas + catalogs jumps pass on all four sizes.
- Atlas never seen with real history on emulator (no history there); verify on device: SpongeBob example worked for the user.
- `arm.haglund.dev` terms not reviewed (already used by Ani-Drama before Atlas).
- Quick-return mid-page is deliberately OFF (user choice): full header only at the very top.

## Outstanding tests (comprehensive pass still to do)
Atlas with real history (movies, TV, anime incl. Kitsu, drama), profile switch isolation (AtlasStore per profile),
offline Atlas (saved results), Cinema categories scroll on phone/unfolded/tablet/landscape/font 1.3×, catalogs jump with
many catalogs incl. personalised/duplicate names, Sources check + auto-off/back-on, Library lock + Secret reveal + FLAG_SECURE,
plugins playback, trackers sync (Trakt/Simkl/MDBList/AniList/MAL), downloads, calendars reminders.

## Reference pictures
`docs/atlas/references/` (Aether Cinema/Library, Atlas Story Paths, Unified Modern). Earlier packages (catalog organizer,
Modern final) were reviewed and implemented; their key rules are captured above.

## Dec 7 afternoon — RELEASED as r535 (user asked to release)
- Header top-return (from the user's recording): the jump was a 220 ms auto-animation moving the page by the header
  height, plus pull-to-refresh taking the leftover pull. Now the header opens 1:1 with finger/fling: outer pre-scroll when
  `listAtTop` (`!canScrollBackward`) + `MugiHeaderScroll.innerConnection` on the Home / Ani-Drama lists inside
  pull-to-refresh; a half-open header only finishes the remaining distance. Emulator `top_return_check`: tablet/unfolded
  smooth; phone returns with normal flings (06g/09e) but short slow drags at the very top didn't open it — verify on device.
- Launch gap above Spotlight fixed (padding/placement computed together).
- Top 10 (Modern Cinema): TMDB weekly trending (6 h cache, `mugi/MugiTop10.kt`), fallback to the first-catalog Top 10;
  large accent numerals. Provider catalogs untouched (no reorder/dedupe).
- Movies / TV calendar: `features/anidrama/CinemaReleases.kt` + segments in `CinemaCalendar.kt`.
- Atlas: release alerts via the existing scheduler; Crossroads facts; dark ink on the accent in several switches.
Next: merge `modern/cover-gap` into read-mode with the remaining work, then the comprehensive pass and ONE release.
Still not started: chronological/community tracks + evidence labels, catch-up planner, Reading Atlas, Search/Discover
redesign, Movies/TV "Home ▾" + Filters row.

## Open branch: `atlas/time` (not merged yet)
Atlas remaining main-story time + catch-up planner (`AtlasGraph.mainTimeLeft/nextUpcoming`, `atlasDuration`,
`TimeLeftLine` in AtlasScreen; runtimes from cached TMDB movie details, TV `episode_run_time` × unwatched episodes,
AniList `episodes × duration`; unknown lengths counted, never estimated). Test build was queued when this was written:
check run on branch `atlas/time`; if green, merge with the next release.

## Remaining (priority order for the next account)
1. Verify on device: header top-return on phone (slow short drags), Movies/TV calendar with data, Atlas with history.
2. Atlas Phase 2b: chronological / community tracks with evidence + labels (FEASIBILITY v3 R1–R3, R5); start with
   TMDB episode groups (TV) and AniList chain (anime); Trakt lists behind a flag after terms check.
3. Movies/TV "Home ▾" discovery selector + Filters row (match Anime/Drama DiscoveryRow; TMDB lists on top of add-on
   catalogs, never replacing them).
4. Search / Discover redesign (4 categories, genre cards, View All sheet).
5. Reading Atlas in tsundoku (inside unlocked regular Library only; never Secret).
6. Comprehensive regression pass, then one release.
