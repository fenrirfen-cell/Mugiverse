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
| Following – release alerts (notifications) | **Not started** — reuse `features/notifications/EpisodeReleaseNotificationsRepository` scheduler; daily on-demand refresh only | |
| Catch-up planner / remaining watch time | **Not started** (needs runtimes: TMDB `runtime`/`episode_run_time`, AniList `duration`) | |
| Crossroads (Cinema↔reading facts) | **Not started** — AniList ADAPTATION/SOURCE; Cinema may show public "based on manga" only; never ownership/progress (R8) | |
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
