# MugiVerse — current handoff (Dec 7, 2026)

> **Dec 20 (Claude 4): BIG UPDATE on `feature/big-update` (app + tsundoku), branched from `feature/chapter-ending`.
> Not merged, publish=false.** Done: 7 Nuvio fixes ported (`git log feature/chapter-ending..feature/big-update`;
> skipped as entangled with newer Nuvio code: resume-first-frame 770e68c, watched-resume aaceeca, RTL subtitles
> c63cbe0/294e2e7, streams-before-badges eff8ea2, torrent wait 4a0dd83, debrid order 35cf0a2 — take them with the
> stable Nuvio 1.1.0 merge); mid-play stall → next source (`FenrirSourceFallback.STALL_SECONDS`); source sections
> (`readmode/FenrirSourceSections.kt`) + Sources sheet filter + header stays on Home with a picked source (stuck fix);
> reading-extension notification: count only + "Update all" (tsundoku `ExtensionUpdateNotifier`, `NotificationReceiver`);
> backups verified before adding, broken ones flagged/skipped (`MugiAltSources.firstVerified/recheckBackups`);
> chapter-ending text shrinks to fit. **Left for the next session** (owner: leave what can't be finished):
> Cinema plugin (CloudStream/Aniyomi) update notification — there's no background update check in androidApp yet;
> one-tap "Read #N from …" (the owner's toast "The selected source does not have #42" is not in this branch's code —
> find which build it came from); same-scanlator preference, chapter map, source priority order; Stremio add-on rows
> by manifest idPrefixes; "Go back" on a switched link. Read-mode: Nuvio beta.3 recorded as merged and the build
> follows stable Nuvio releases only (Dec 20). **Build 50642177315** (publish=false): composeApp 2360 / 0 failures,
> tsundoku 876 / 0. Emulator (atlasx 50646822594, reader 50646833096): all Atlas checks pass on Fold cover, Fold inner,
> tablet; phone all but "Story Memory opens from details" (passed in earlier runs, likely flaky); reader all pass on
> phone / Fold cover / Fold inner (tablet harness still can't reach the Library). Not emulator-testable (no sources /
> real links there): source sections + stuck fix, stall switching, extension "Update all", backup verification → owner's device.

> **Dec 15: chapter ending — what's left (handed to the next session, owner's call).** The feature itself is done
> and emulator-verified (phone, Fold cover, Fold inner: labels, Next cue, edge taps; see `docs/CHAPTER_ENDING.md` and
> the checklist). Left: (1) **real character animation** — paused by the owner and needs real frame-sequence art;
> static art stays until those assets exist, don't fake it; (2) vertical pager + very large font in landscape can
> still clip — owner: do it in the next big update (listed in `docs/plans/SOURCE_SECTIONS.md`); (3) tablet reader modes not emulator-verified (test harness couldn't reach
> the Library there) and the device checklist in `docs/CHAPTER_ENDING.md` → owner's Fold. Rule from the owner: work
> only inside the chapter-ending code; don't change other parts of the app.

> **Dec 13: OWNER-REPORTED BUG (not investigated on a device yet) — stuck on a CloudStream/Aniyomi source.** Once a
> source/plugin is picked as Home, the owner can't switch back to the Stremio add-on home ("Nuvio Home").
> Leads: the picker (`readmode/FenrirSourceHomeUi.kt` → `FenrirSourcePickerPanel`) does have a "Nuvio Home · Stremio
> add-on catalogs" row that calls `select(null)`, so the likely problem is reaching the picker or that row in
> MugiVerse: check how the picker opens once a source is selected (`MainTabsDestination.kt`: `showKind` hides the
> Movies/TV selector when `FenrirSourceHome.selected != null`; `aetherSources` → `FenrirSourceSheet`), whether the
> row is visible/tappable in the MugiVerse sheet, and that the pick isn't restored again from the saved setting
> (`FenrirSourceHome.install`). Fix with the source-sections work below (same picker); verify on the emulator: pick a
> CloudStream source, then return to Nuvio Home, on all four sizes.

> **Dec 13: planned, NOT STARTED — anime/drama sources in the Ani-Drama section** (CloudStream, Aniyomi, Stremio):
> `docs/plans/SOURCE_SECTIONS.md`. The owner wants it in the next big update, not as its own build.

> **Dec 11 evening: latest APK = build run 48875838154 (not published)** — Universe/Franchise/Radar → title → Back
> fixed and emulator-verified; results at the end of `docs/stabilization/MASTER_CHECKLIST.md`.

> **Dec 10 evening: final stabilization APK = build run 48668660497 (not published).** Results, emulator checks and known
> issues: end of `docs/stabilization/MASTER_CHECKLIST.md`. KB PR #7 reviewed, awaits the owner.

> **Dec 10 afternoon (Claude 4): Atlas stabilization pass** on the same `feature/chapter-ending` branches. The live
> status of every item (CODE / UNIT / CI / EMU / DEVICE) is `docs/stabilization/MASTER_CHECKLIST.md` — read it first.
> KB PR `mugiverse-kb#7` (reference orders, Beyblade) is open and **awaits the owner**. Nothing merged, nothing
> published; the owner verifies the build on the Fold before anything ships. Chapter-ending art/animation is paused
> by the owner. To continue: pick the next NOT STARTED / partial row in the checklist, focused tests while coding,
> then one combined `fenrir-build.yml` run (publish=false) and the `mugi-screens.yml only=reader` run on that APK.

> **Dec 10 (Claude 4, taking over from Claude 2): chapter-ending redesign** on `feature/chapter-ending` (app +
> tsundoku), branched from `engine/combined`; Claude 1's branches untouched. Details, integration notes for
> Claude 1 and limits: `docs/CHAPTER_ENDING.md`. Not merged, not released.

> **Dec 9 (Claude 3): Library fixes after r634** on `fix/library-r634` (app + tsundoku). Summary and limits in
> `docs/AUDIT_r630.md` → "Library fixes after r634". Friends/Community/new Watch Party stay paused; legacy Nuvio
> Watch Party stays disabled; Voyage stays locked.

**Start here.** Then read `docs/atlas/ATLAS_HANDOFF.md`, `docs/ATLAS_FEASIBILITY.md` (v3 = binding), `docs/AETHER_HANDOFF.md` (checkpoints 1–8).
Repo `fenrirfen-cell/Mugiverse`, branch `read-mode`. Read engine submodule `tsundoku` → `fenrirfen-cell/tsundoku1.0.0` `nuvio-embed`.
Rules: Modern first, Voyage stays "under construction", Kids security stays postponed, no new APIs without licence check,
whats-new ≤ 4 bullets, commits/PRs end with the Claude attribution lines. Build/test/release workflow: see ATLAS_HANDOFF "Workflow".
Robolectric `MavenArtifactFetcher` assertion failures are a download flake → `rerun-failed-jobs`.

## Dec 9 — Library reliability (Claude 3), branch `feature/library-reliability` — NOT merged, NOT released
Safe migration (preview, one DB transaction, Secret Library kept private or refused), per-profile personal
data with quarantine for ambiguous old entries, Mugi data in backups, encrypted Secret Library backup, novel
slider jumps back. Details, integration rules and the list of Claude 2's stores still shared between profiles:
`docs/LIBRARY_RELIABILITY.md`. Claude 2: replacements from Find / Lost Stories should go through
`MigrationPreviewDialog` / `MigrateMangaUseCase`, not direct writes.
Dec 9 evening, round 2 (same branch): download/queue/cover isolation, bulk-migration review, all-profiles
backup, owner-only set-aside review, real-device checklist. **Claude 2: the exact list of your stores still shared
between profiles and the agreed isolation convention are in `docs/LIBRARY_RELIABILITY.md`.**
Round 3: cross-profile audit of all jobs/caches. **Claude 2, action needed before final device testing:** scope
the stores in "Request to Claude 2" (incl. `mugi_discovery.json` on `engine/atlas2`); `ProfileStoreGuardTest`
tracks what's left. Claude 1: one combined phone/foldable/tablet pass after that, checklist in the same doc.
CI note (run 48459305569): all 789 Read-side tests pass; one Watch-side test failed,
`ExternalPlaybackProgressTest.infuseReturnIsSavedForItsOriginalProfile` (composeApp, untouched by this branch;
it passed in the two previous runs on the same base, so it looks order-dependent). Owner of the Watch side, please check.
Round 4 (Claude 3): per-process profile identity, safe backup writes, chooser/PIN gate for outside entry points
(androidApp NuvioReadApplication + composeApp MugiProfileUnlock: Claude 1, please keep when integrating), retired
profile ids, and a fix for that Watch test's cross-test bleed (WatchProgressRepository.awaitBackgroundWorkForTests).
**Claude 2 now owns Reading Atlas 2.0 incl. frontend: please confirm in this file when the stores listed in
LIBRARY_RELIABILITY.md "Request to Claude 2" are per profile and ProfileStoreGuardTest's pending list is empty.**
Integration plan once both are ready: rebase both branches on the same nuvio-embed, one CI run, then one combined
automated + real-device session (phone, Fold folded/unfolded, tablet) using the checklist; no merge without owner OK.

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
| Movies/TV "Home ▾" + Filters row | Done (PR #131, `mugi/MugiDiscover.kt`): list ▾ + genre ▾, TMDB grid on top, catalogs untouched. Not yet device-tested | |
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

## Released in r540 (PRs #131, #132)
- Atlas remaining main-story time + catch-up planner.
- Calendar fix: movie dates now use the device country's theatrical/limited date (TMDB `movie/{id}/release_dates`,
  types 2/3); user saw Dune 3 on Dec 15 and Avengers: Doomsday on Dec 16 vs real US Dec 18. Titles with no date in
  your country are skipped (never the worldwide date).
- Modern Movies/TV Home ▾ + genre row (above Spotlight).
- TV calendar: watched shows (history) + Library, then popular shows from device country (vote_count≥20, 3 pages)
  and big international ones (vote_count≥200); genres 16/10763/10764/10766/10767 excluded.
- Search: Modern Cinema "Browse by genre" cards + View All sheet (`mugi/MugiGenreBrowse.kt`). Still TODO for the
  full redesign: one Search across all four categories (Anime/Drama search lives in Ani-Drama mode today).

## Merged after r540 (not released; user wants ONE release after the full test pass)
- PR browse-genres: compact Browse menu (`MugiAether.CompactMenu`), Genres sheet (plugin genres from add-on manifests,
  TMDB list only as fallback), arrows rotate 180°.
- PR services (user's final design, Dec 7 picture "Cinema / Services / Calendar / Details"):
  - Header order: Cinema|Library → categories → Calendar/Catalogs/Sources (`MainTabsDestination`).
  - Unified bar `MugiDiscover.FilterBar`: Home (Browse menu) | Genres (sheet) | Services icon (ice blue when picked).
  - `mugi/MugiServices.kt`: TMDB watch providers (JustWatch credit), country + picked services saved in
    SharedPreferences "mugi_services" (installed in NuvioReadApplication); Sheet, Chips, AvailabilityCard; Settings row.
  - Browse with services: TMDB discover `with_watch_providers` + `watch_region`; theatrical lists ignore services.
  - Calendar (`CinemaReleases.Kind`): movies All / In theaters / Digital (TMDB release type 4); TV All / TV networks /
    Streaming (from the show's TMDB networks). With services: only titles that stream on them NOW (never inferred dates).
  - Details: "Official streaming availability" card under the hero (Modern), separate from playback sources.
  - Reading notifications (tsundoku 97e05dc1b): Secret Library never in system notifications (no name/cover/count);
    regular Library shows names/chapters/covers unless Mihon's "Hide notification content" is on. Quiet hours and
    Upcoming reminders follow the same rule.
- NOT done: optional availability alerts for tracked titles (needs a periodic check; design: reuse
  EpisodeReleaseNotificationsRepository scheduler, compare streamingIds day to day, notify only on change).
- Known: the details availability card appears after its (cached) lookup, so content below moves once on first open.

## Dec 7 evening (branch `modern/finish`, NOT released — user: one release only after full testing)
- Availability card: fixed-height body (placeholder tiles while loading) → no layout jump.
- Browse: shows a note when services don't apply (In theaters / Coming soon) or a plugin-only genre can't combine
  with services. Calendar: note "titles on your services right now; future streaming dates never guessed";
  movie entries say "Digital release · on Netflix now".
- Unified Search (Modern): Movies / TV Shows / Anime / Asian Drama selector inside Search (local state, doesn't change
  Home's category); Anime/Drama use AniDramaSearch, results filtered to the picked category.
- On-accent contrast: `mugiOnFill()` (dark ink on light fills) in MugiSearch segmented, MugiAni chips, MugiLoading
  action, FenrirSourcesHub kind chips. tsundoku side NOT re-audited this pass.
- Now-streaming alerts (`features/notifications/MugiServiceAlerts.kt`): Settings switch under Streaming services;
  runs inside EpisodeReleaseNotificationsRepository refresh (needs release notifications ON + permission), ≤ every
  12h, ≤40 My List titles; first look only records.
- Atlas Phase 2b (part): `AtlasTrack` + `AtlasConfidence`; anime "Story order" track from AniList SEQUEL/PREQUEL
  links (Community, one source, branches flagged, "same as release order" noted). Story Paths has Release / Story
  chips + evidence line. TODO: TMDB episode groups for TV (Community, named group), second independent source for
  High confidence, curated overrides file for Verified, "Sources disagree" UI.

## Dec 8 16:30 — Modern clear glass cover (branch modern/covers, not merged)
Owner's glass-cover reference (ModernGlassCover.kt) adapted: `mugiGlassCover(enabled, radius)` (composeApp) and
`mugiReadGlassCover` (tsundoku) — diagonal rim, inner depth rim, corner glint; cached brushes, no blur. Stops are tokens
CoverRim / CoverInner / CoverGlint (parity-checked). Applied: tsundoku MangaCover (all Library covers, details, Continue
Reading hinged cover — callers pass their real shape), Cinema NuvioPosterCard, Discover / genre grids, My List, Atlas
entry posters, Top 10. Replaces the old single PosterEdge border there (no double rims). Spotlight keeps its own rim.

## Dec 8 14:05 — INTEGRATION PLAN (main Claude ↔ expansion Claude) — owner-approved
Owner's decisions (14:01): the expansion Claude owns functionality (book identification — option A with safeguards,
Story Intelligence, Knowledge Base, Media DNA, Forgotten Favourite, Assistant). The main Claude owns the VISUAL
redesign of Cinema Atlas and Reading Atlas and does the integration.

Sequence:
1. Expansion Claude finishes the current batch and sets the lock box in `docs/ATLAS_EXPANSION_HANDOFF.md` to
   **UNLOCKED — READY FOR INTEGRATION** (with the final commit ids of both repos). The main Claude waits for that.
2. Main Claude merges `feature/atlas-expansion` (app + tsundoku) with `modern/glass6` (post-r584 fixes, below) onto
   `read-mode` / `nuvio-embed`, resolves conflicts keeping both sides, compiles, runs unit tests.
3. Main Claude redesigns both Atlas screens on top (layout + material only; all expansion entry points kept), wires
   the Library header Assistant tile to `MugiReadingAssistant.open`, compiles, targeted checks, shows the owner the
   status, then publishes ONE combined beta. No two-hour emulator run.

Please DON'T restyle Atlas layouts on the expansion branch (the main Claude does that after integration), and DON'T
touch the glass files listed below. Book identification output the redesign will consume: per book — AniList id,
how it was identified (tracker / Smart Sort id / source metadata / KB / title match), and strong vs needs-confirmation.
Confirmation UI will be styled by the main Claude; a plain version on your side is fine.

`modern/glass6` (not merged yet) — fixes the expansion branch also needs:
- **Crash** (owner's Fold, r584): `MugiReadingAtlasScreen` kept `private val json = Json {…}` on the Screen; Voyager
  saves screens with the app state → NotSerializableException when leaving the app. Fix: the Json lives in a top-level
  `private val MugiReadingAtlasJson`; the screen reads it via a getter. Your branch still has the field (line ~212).
- Cinema header: opaque, clipped at the status bar, compact bar takes over with no gap (MainTabsDestination).
- Library: no blank Continue Reading slot while a category loads; filter chips never clip (MugiModernFilterRow).
- Library Calendar + comic reader bars in the shared glass (Calendar.kt, UpcomingMugi.kt, UpcomingItem.kt,
  ReaderAppBars.kt, ChapterNavigator.kt).

Expected conflicts at integration (main Claude resolves; noted so nobody "fixes" them twice):
- tsundoku `MugiReadingCard.kt`: your "Rediscover ›" beside History ↔ History moved into `MugiContinueUtilityRow`
  (Continue Reading ⟳ | Sources ▾ | History ›). Rediscover will be added to that row.
- tsundoku `MugiReadingAtlas.kt`: crash fix + your Radar tab / per-book actions / v2 keys → keep both.
- app `AtlasScreen.kt`: FranchiseCard glass backdrop ↔ `AtlasFranchiseActions` → keep both (then redesigned).
- tsundoku `EmbeddedModeSwitch.kt`: Assistant tile placeholder → replaced by `MugiReadingAssistant.open`.

## Dec 8 (late morning) — Modern Liquid Glass corrections (branch modern/glass5)
After the user's r576 review (screenshots + recording). Status words: IMPLEMENTED · INTEGRATED · VISUALLY CHECKED
(emulator screenshots vs references) · DEVICE (user's Fold). Fill in honestly.

One material: `MugiGlass` (composeApp MugiVerseDesign.kt) and `MugiReadGlass` (tsundoku MugiReadClearWater.kt)
hold identical tokens between GLASS-TOKENS-BEGIN/END; `.github/scripts/glass_parity.py` runs in fenrir-build and
fails the build if they differ (tsundoku is a separate included build and cannot import composeApp).
Helpers: `mugiGlassPanel` / `mugiReadGlassPanel` (smoked), `mugiCoverEdge` / `mugiReadCoverEdge` (clear rim),
`ArtBackdrop(model, even)` (adaptive glass: tiny cached image + blur ≥ Android 12 + tint).

Changed: unified header (Library uses Cinema's geometry: +2 dp, 76 dp row in a 70 dp slot, same tile widths, Log ·
Assistant · Surprise · Alerts); "Library ⟳ Sources" row removed → `MugiContinueUtilityRow` (Continue Reading ⟳ |
Sources ▾ | History ›); curved horizon + count (MugiHorizon `count`, Modern only); `MugiModernFilterRow` (glass
capsules, divider, current sort pill → existing Sort sheet, counts under); compact header: Tune icon, per-kind
category icons, opaque band, unrolls (expandVertically) instead of fading, takes over when ≤ 56 dp of header is
left; Cinema slim bar: same transition, opaque band; islands use `Island` token; capsule has its own lighter glass
body + bright rim, 18×5 lights with soft glow; Continue Reading/Watching, Atlas featured cards use ArtBackdrop +
reflection + rim; Spotlight gets the cover rim; book cover: Modern spring turn to −104°, camera 13, turning shade,
glass spine with knuckles, glass reverse showing the art, Collections panel in smoked glass, sized labels, slim Close
cover; theme surfaceContainer* = glass average in both apps; reader floating panel uses the shared glass.

**Assistant tile in the Library (user decision):** present for identical header alignment, disabled — shows
"Reading Assistant — coming soon" (stateDescription "Coming soon"). It must NOT switch to Cinema.
→ Owner now: the THIRD Claude (temporarily on `feature/atlas-expansion`, incl. Story Intelligence Engine, Knowledge
Base and Reading Assistant), until the second Claude returns (~12:30) and they hand over between themselves.
Entry point to wire: `MugiReadModernTile("Assistant", MugiReadAssistantIcon, …)` in tsundoku
`presentation/components/EmbeddedModeSwitch.kt` (MugiReadModernHeader). Replace only the Toast + `stateText =
"Coming soon"`; keep the tile's size, order (Log · Assistant · Surprise · Alerts) and position so it stays aligned
with Cinema. Keep the placeholder until the Reading Assistant is ready. In the Secret Library, follow the existing
privacy rules (no private titles/art to the assistant). This branch does not touch feature/atlas-expansion.
Glass for any new Modern surface: `MugiReadGlass` / `MugiGlass` (identical tokens, parity-checked in CI).

Fixed during the visual check: the Collections menu (small covers, e.g. book details on phones) crashed — a
BoxWithConstraints inside a DropdownMenu (intrinsic measurement). ShelfControls now takes its width from the caller.
Not done / known gaps: Library Upcoming calendar keeps theme colours (no panel glass); comic reader top/bottom bars
use the theme's glass colours, not the full material; Library Assistant disabled (above).

## Dec 8 — Modern Glass third pass (branch modern/glass3)
User spec (08:56, island ref + original ZIP). Status: Impl = code written, Integr = wired in app, Auto = compiled/emulator, Device = real phone.
| Item | Impl | Integr | Auto | Device |
|---|---|---|---|---|
| Mode capsule under compass (≈50×12 dp smoked glass, left bar Cinema / right bar Library, ice blue lit, charcoal off, light follows the swipe; 240 ms) — `MugiGlass.ModeCapsule` (composeApp) and `MugiModeCapsule` (tsundoku MugiReadClearWater.kt). Lives inside the islands, so it hides with them in fullscreen; compass, tap, swipe, Secret hold and TalkBack actions untouched | ✔ | ✔ | compile pending | ✘ |
| Adaptive glass on Continue Reading card (own cover blurred 30 dp + dark tint; Secret Library card never uses its art) and Atlas featured franchise cards | ✔ | ✔ | pending | ✘ |
| Glass on Library settings panels/shortcut cards, Sort chip and sheet, Continue Reading sheets, shelf menu; Captain's Log & Voyage-family panels in Modern (woodPanel/ParchmentPanel/brassFrame Modern branches) | ✔ | ✔ | pending | ✘ |
| Book-cover flip (ref 02): smoked-glass inside page with a glass hinge strip, glass reverse side; motion, actions, sorting and privacy unchanged | ✔ | ✔ | pending | ✘ |
| Library compact scrolling header | ✘ — waiting on the user's answer about the slim-bar contents | | | |
Reader floating panels were already glass (`fenrirReaderGlass`) — not changed.
Second Claude / Reading Atlas: no Reading Atlas files changed in this pass. Shared tokens: use `MugiGlass` (composeApp) / `MugiReadGlass` (tsundoku) for any new Modern surface.

## Dec 8 — Modern Glass ZIP, second pass (branch modern/glass2; tsundoku ec74a3762)
Status per item (IMPLEMENTED / INTEGRATED / AUTO-TESTED = compile+unit / DEVICE = user's Fold):
| Item | Impl | Integr | Auto | Device |
|---|---|---|---|---|
| Library header: shared Cinema · Library tabs, READ ▾ pill removed (logo still opens the library menu) — `EmbeddedModeSwitch.kt` `MugiEnvironmentTabs` | yes | yes | build | no |
| Accessible switch on both islands (TalkBack custom action "Switch to Cinema/Library") | yes | yes | build | no |
| Two-dot mode indicator | NO — no free space under the compass lens without overlapping it; needs a design decision | — | — | — |
| Glass tokens `MugiGlass` (Smoke / Edge / PosterEdge / Panel) on Cinema menus, sheets, filter bar, tool buttons, Atlas rows, Calendar, services, catalogs | yes | yes | build | no |
| Clear poster/cover edges (Cinema discover/genre/Top 10; Library `MangaCover` in Modern) | yes | yes | build | no |
| Adaptive glass (blurred cached artwork) on Continue Reading/Watching + featured cards | NO | — | — | — |
| Smoked glass on reader/player controls, Captain's Log, settings | NO | — | — | — |
| Library header collapse | EXISTING (header scrolls away, returns at the very top via `followBar`); Cinema keeps a slim bar, Library has none — not changed | | | |
| Book-flip polish (ref 02) | NO | — | — | — |
| Reading Atlas refresh (↻ asks AniList again) + AniList tracking status per book (from your tracker: status · chapter) | yes | yes | build | no |

Four earlier items (behaviour confirmed by the user Dec 8 07:40) — IMPLEMENTED + INTEGRATED, build-checked:
- Now-streaming alerts: own switch (Settings → Streaming services → Now streaming alerts; turning on asks for
  Android's notification permission), independent of release notifications (`MugiServiceAlerts.runIfDue` from
  EpisodeReleaseNotificationsRepository's Library collector). Country + picked services respected; all services if
  none picked; first look only records (no flood); one alert per title+service; ≤ every 12 h; JustWatch credit.
- Unified Search: Movies / TV Shows / Anime / Asian Drama in BOTH Modern and Voyage (same engine:
  SearchRepository + AniDramaSearch; Voyage keeps red/navy). Library search untouched.
- Accent contrast (Modern): reader accent `FenrirAccent` ice blue + `FenrirOnAccent` dark ink; Library Upcoming
  calendar (`MugiUpcoming`, `MugiCalendarColors`) ice blue/near-black with dark ink, Voyage keeps gold/planks;
  Cinema plugin pill/wide buttons use `mugiOnFill`. Semantic colours (errors, warnings, Secret red) untouched.
  Sweep method: grep for filled accent backgrounds with white text nearby; remaining hits were false positives.
- TV community orders: loaded for every TV franchise in the background after Atlas shows (cached 7 days);
  `AtlasFranchise.communityOrdersLine` shown on Unexplored cards and Following; Story Paths chips as before.
  Always "Community · TMDB, user-made, not verified".

For the second Claude (separate branch/worktree, seven new features): this branch touched
`EmbeddedModeSwitch.kt` (Modern header), `MugiReadClearWater.kt` + `MugiClearWater.kt` (island semantics),
`MugiReadingAtlas.kt`, `MangaCover.kt`, `MugiVerseDesign.kt` (+MugiGlass), and glass replacements in MugiAether,
MugiDiscover, MugiServices, MugiCatalogs, MugiGenreBrowse, AtlasScreen, CinemaCalendar, FenrirHomeParts.
Rebase onto read-mode after this merges; use `MugiGlass` for new Modern surfaces instead of new colours.

## Dec 8 (19:15+) — Final Modern Polish on integrate/atlas (NOT merged, NOT released)

Owner's 19:13 message. Implemented on `integrate/atlas` (app + tsundoku):
- **Browse (Modern)**: Discover = frosted discovery panel (mugi_compass art at 32 %, search, Manga/Novels), shortcuts
  Pinned (filters to pinned) / Popular / Latest (which list a source opens on; Latest only where the source has it),
  glass recent searches, "All sources" health summary (tap = All sources page, ↻ = check), source rows with the
  original icon in clear glass + status + checked time. Sources tab: "Sources health" summary replaces the old
  Check-sources line (Modern only), glass rows with status (Latest stays inside each source's Popular/Latest switch).
  Library Sources popup: health summary on top, same status words. Browse tabs + Manga/Novels: smoked glass, dark
  text on selected ice blue (`MugiBrowse.OnIce`), red update badge.
- **Three materials**: tokens `Frost` + `FrostSheen` added to both glass blocks (parity script: 16 tokens);
  helpers `mugiFrostPanel` / `mugiReadFrostPanel`. Clear = covers/posters/avatars/source icons (`mugiGlassCover`,
  `MugiSourceIconGlass`); Frosted = Continue Reading/Watching (art backdrop + FrostSheen), Discover panel, Reading Atlas
  featured card; Smoked = islands, headers, menus, dialogs, control panels (`Smoke`/`Island`/`Panel`).
- **Book matches** (Modern): "Review matches" page — summary, Suggested / Ambiguous / Unmatched tabs, your book beside
  the AniList entry (format, author, year, evidence), Confirm / Not this / Correct, bulk confirm strong only.
- **Reading Atlas**: per-book AniList tracking line restored ("AniList · Reading · ch 42", from tracker data).

### For the second Claude (source health checker = yours)
UI reads only: `MugiSourceHealth.results` / `.checking` / `check(ids)` and `MugiSourcePause.pausedIds()` / `.version`,
plus `SourcePreferences.disabledSources`. Mapping lives in `tsundoku/.../presentation/browse/MugiSourceStatusUi.kt`
(`MugiSourceStatusUi.of`): Working/Slow → Online, Unavailable/Offline → Offline, result older than 24 h → Stale,
none → Never checked, paused → Offline + "Auto-disabled", disabled → Disabled. If your checker changes or adds data,
change `of()` (or tell me) — no other UI file needs to know. I did not change any checker code.
FenrirReadHealth (old "Check sources") is still called for its startup restore; its card shows only in Voyage.

### Knowledge Base bundle
Still waiting for the owner's dataset approval. After approval the second Claude runs `scripts/refresh_kb_bundle.py`
on his branch; I bring in that commit only (no re-integration) before the combined beta.

## Dec 8 (evening) — integrate/atlas: Atlas + Profiles redesign (NOT merged, NOT released)

Branch `integrate/atlas` (app + tsundoku) = read-mode + glass covers + feature/atlas-expansion + feature/atlas-expansion-2.
Owner approvals 17:30 followed. Status: implemented + integrated; compile pending; no device test yet.

- Cinema Atlas (`features/atlas/AtlasScreen.kt`): hero franchise cards (artwork, x/y + %, Follow, Next entry,
  expansion actions, gaps); Story Paths controls = order selector (Story / Release / Community orders — the
  last only when a franchise has one; several shown separately), Optional extras switch (Story+off = MAIN,
  on = COMPLETE), Recaps Hide / Include / Recaps only; numbered visual timeline with artwork and real status;
  confidence chip Verified / High Confidence / Community / Unconfirmed (no story track) + "Your order";
  legend. Edit order, Not placed, Announced, Crossroads kept. Following = followed cards + Upcoming (no play,
  date/partial/TBA only) + Out now (not watched) + Radar card. AtlasAlerts.publish unchanged.
- Reading Atlas (`more/MugiReadingAtlas.kt`): tabs Discovery / Story Paths (Main story · Extras) / Following
  (Release Radar). Matched / Needs review / Unmatched summary → MugiBookMatchesScreen. ↻ refresh skips the
  1-day cache; offline banner + Retry; skeletons only before anything is saved. Local covers via GetManga
  (regular Library only — identity already excludes the Secret Library).
- Profiles (Modern only): `mugi/MugiProfileGlass.kt` + chooser / Manage / Add / Edit glass pages. Same
  functions (PIN, recovery code, delete rules); Voyage keeps the old dialogs. Manage gained an "Add profile"
  row that opens the existing Add flow (owner PIN already checked).
- Not done here: MugiBookMatches review page restyle; KB bundle (waits for owner's KB PR approval, then the
  second Claude runs scripts/refresh_kb_bundle.py).

## Dec 8 — Modern Glass handoff ZIP (first pass) + status vocabulary
Status words used from now on: IMPLEMENTED (code exists) · INTEGRATED (reachable from the UI the user asked for) ·
TESTED (emulator/unit check passed) · COMPLETE (tested on the user's device).

Done in this pass (implemented + integrated, compiled; NOT tested on device):
- Library compass tap (Modern) → Reading Atlas (`ClearWaterReadBar(onAtlas)` from HomeScreen MugiNavBar). Blocked
  with a short message while private books are shown (`Vault.unlocked` / `secretView`); the Secret Library's own
  island (PrivateLibrary.kt) keeps its old behaviour (tap → Cinema). Cinema compass → Cinema Atlas (unchanged).
- Island swipe is directional in Modern: Cinema swipe left → Library; Library swipe right → Cinema; the other
  direction bounces (no wraparound). Existing slop / 2× horizontal dominance / scroll guard / flick rules kept;
  Silent Reveal hold untouched. (`mugiNeighbour` in MugiClearWater.kt; `target` rule in MugiReadClearWater.kt.)
- Smoked glass island (both sides, Modern): translucent vertical gradient + light top edge, static (no blur).
- Spacing: Cinema | Library now at status+72 (`MugiAether.environmentTop`); Home page top padding 0 in Modern so
  the filter bar sits under Calendar/Catalogs/Sources.

ZIP items NOT done yet (next account):
- Shared Cinema/Library top tabs on the Library side + removing the old READ ▾ selector.
- Two-dot mode indicator on the island; accessibility custom actions "Switch to Library/Cinema".
- Glass materials: adaptive glass on Continue Reading/Watching + featured cards, clear edges on covers/posters,
  smoked glass on menus/sheets/Atlas rows/Calendar/Captain's Log/settings/reader controls.
- Library header collapse parity with Cinema; book-flip polish per ref 02; Reading Atlas refresh + tracking status.

Honest history (user asked): Reading Atlas was IMPLEMENTED on Dec 7 as a screen reachable only from Library
settings (Profile → "Reading Atlas"); it was never connected to the Library compass, whose Modern tap still had
the placeholder "until Atlas ships, a tap goes back to Cinema". It was reported as done without that caveat.
Other items reported done that were implemented but not fully integrated or verified at the time:
now-streaming alerts (only run when release notifications are on), unified Search (Modern Cinema only),
on-accent contrast audit (Cinema side only; Library side not swept), Atlas TV community orders (load only when a
show's path is opened).

## Dec 8 Atlas ordering rework (user's Haikyu!! report + screen recording)
- One ordering engine for all tabs: `AtlasFranchise.path(view, recaps)` in AtlasGraph.kt. Views: Main story,
  Complete story (default), Release order; recaps toggle. Unexplored (`unexplored`), Story Paths and Following
  all use it. Custom order and TV community episode orders still available.
- Extras are placed right after the entry they're linked to (`AtlasEntry.anchor`, from AniList relation edges;
  other links kept as `altAnchors` and shown as "also fits after …"). Optional ≠ last. Chain OVAs/specials/music
  (format) are optional but keep their chain position (anchor = previous chain entry).
- Partial dates kept (`dateText`, e.g. "2027"); upcoming entries without a full date go to "Announced · order not
  confirmed yet" in every view (never placed).
- Anime franchises: named after the chain's root, merged when another seed is part of the same chain (follows
  carried over); after the list shows, each anime franchise is completed in the background (cached AniList).
- TMDB animation is "Anime" only when Japanese (origin JP or language ja); western animation (SpongeBob) = TV.
- Labels: all orders are Community (AniList relations / TMDB groups; one source). No Verified / High claims.
- Not done: episode-level placements (no reliable source wired), cross-source dedupe of a show seen both via
  TMDB and AniList, a second independent source for High confidence.
- Haikyu expectations to verify on device: Lev Appears after Season 1 (alternatives listed), VS Failing Marks
  near Season 2, Land vs Air between 3 and 4 (2 ep), Where Monsters Go / VS The Little Giant under Announced (2027).

## Dec 8 morning fixes (released right after compiling, per user: release first, test after)
- Cinema polish: header Cinema|Library at status+80 (was 84), 4dp gap to categories (was 8), tools row 50dp with
  5dp padding (buttons 40, were 44), filter bar 38dp (was 44). All header numbers live in `MugiAether`
  (`environmentTop`, `categoryGap`, `toolsRowHeight/Pad`, `extraHeight`, `logoExtra`); `modeBarHeight` uses them so
  the reserved space equals what's drawn. Spotlight (Modern): artwork Crop at 1.85:1 on phones (no side bars),
  dark ink on the ice-blue Trending badge and Play (`mugiOnFill`).
- Library locks (tsundoku `Vault.kt`): two independent timers — `lockTimeout` (Library) and `vaultTimeout`
  (Secret Library, pref "vault_timeout", default Immediately) — choices Immediately, 1, 5, 10, 15, 30 min, 1, 2,
  4 h, Manually only (old 30 s / 2 min saved values move up to 1 / 5 min). One rule for every way of leaving:
  `markAway()` on screen off, app background and Cinema switch (first time kept, never restarted; only
  "Immediately" locks at once); `checkReturn()` on entering the Library / foreground / reader resume locks each
  level whose own timer ran out. Manually only never auto-locks. The old "Switching worlds uses the timer" and
  "Lock while reading" switches were removed (the timers now cover both).
- Reader (`ReaderActivity`): no longer closes on a lock. It shows a full cover ("Library locked · Unlock / Back to
  Library") and unlocks in place (Library, then Secret Library if the book is private), keeping chapter, page and
  scroll. A reader recreated by Android keeps its session (only a fresh launch of a locked book redirects).
- Modern book page / reader accent: `MugiBook.Amber` is ice blue (#7DD3FC) with dark ink in Modern (was gold);
  Voyage/pirate keeps gold. Covers Start/Continue buttons, chapter checks, source picks, reading-time text.
- NOT TESTED yet (released for device testing first): all of the above.

## Dec 8 test pass (emulator) — RELEASED as r551 (fenrir-1.1.0-beta.3-r551) for real-device checks on the Galaxy Z Fold 8
Library test script fixed for the Aether nav (enter Library via Cinema Home's "Cinema | Library"; tap only clear of
the floating bar; close stray covers / collections sheet; verify the opened book is the one asked for). Assertions
were made STRICTER, never weaker. New on-screen feature checks (`feature_checks`, `reading_atlas_check`).
- PASS (emulator, phone): all Library move checks My Library ↔ Secret Library both directions, smart sort on/off,
  folder picker rules, Webtoon folder, survives 2 restarts, reading progress kept — 18/18 PASS (run 48017328921).
- PASS 11/11 (emulator, phone): Browse menu items; Trending grid; Genres sheet + genre applied; Services sheet (country,
  logos, JustWatch credit); Netflix pick → chip + "on your services"; Clear all; details "Official streaming
  availability" card; Search shows Movies/TV Shows/Anime/Asian Drama and Anime search finds Frieren; Reading Atlas
  opens and explains AniList-linked books only.
- PASS (emulator layout): phone, tablet, unfolded fold. Fold cover emulator stops at launch (emulator limitation).
- NOT TESTED automatically (need the real device, user has a Galaxy Z Fold 8): header slow/short swipes; Fold cover
  screen; notification privacy (Regular names vs Secret nothing) — needs real chapter updates; now-streaming alert
  (needs a title to change availability); Atlas with real watch history (anime Story order labels, TV community
  orders); calendar with services picked; Reading Atlas with AniList-tracked books.

## Remaining (priority order for the next account)
Development requested on Dec 7 is DONE except where noted. NOT RELEASED (user: one release after full testing).
- Done late Dec 7: Reading Atlas (tsundoku `MugiReadingAtlas.kt`, Read settings → "Reading Atlas"; regular
  Library only via Vault.isPrivate filter; AniList-tracked books only; ≤25 per request; 1-day cache, offline copy).
  Atlas TV community orders (`AtlasRepository.loadEpisodeGroups`, TMDB episode groups, Community, shown separately).
- Atlas labels status: Community used everywhere real data exists. "High confidence" needs a second INDEPENDENT
  source (AniList relations partly derive from MAL, so MAL/Jikan doesn't count; Trakt lists need a terms check).
  "Verified" needs a curated override file (none written yet; would need citations). Neither is claimed anywhere.
1. Full test pass (emulator done for layout; still needs a real device):
   services pick / multi-select / clear; Browse + Genres + Services together; calendar filters; availability card;
   now-streaming alert; Regular vs Secret notification privacy; Atlas (anime story order, TV community orders,
   spoiler-safe); Reading Atlas; unified Search; header slow/short swipes on phone; Fold cover (emulator only
   reaches the launch screen — known emulator issue).
2. Then ONE release (`fenrir-build.yml`, force+beta) for real-device verification.

## Atlas Compose kit — visual layer (integrate/atlas, 2026-12-09) — note for the second Claude

Owner approved (06:49): this Claude does the visual design of the Atlas screens; the second Claude owns the
data, matching engine, metadata and story-intelligence logic. Please read before editing these files:

- Touched (presentation only): `features/atlas/expansion/AtlasXUi.kt` (new `xGlass`, `XGlass`, `XArt`, `XHero`,
  `XSegmented`, `XProgress`, `XCredits`, `XBigAction`; AccentButton/GhostButton/XChip restyled),
  `StoryMemory.kt`, `StoryBridge.kt`, `CatchUpPlanner.kt`, `UniverseExplorer.kt`, `AtlasXHost.kt` (Planner gets
  `onOpen`), `features/atlas/AtlasScreen.kt` (frosted featured card, `AtlasToolTiles`, "Still to explore"),
  tsundoku `more/MugiAtlasPlus.kt` (`plusGlass`, tool tiles, page header, rows, Story Memory hero).
- Not touched: AtlasRepository / ordering engine / CatchUpPlan.kt / Universe graph building / Story Memory and
  Bridge data loading / spoiler rules / IntelSourcesNote text / KB. All composables still read the same models.
- Artwork: only public catalog URLs already in the models (AtlasEntry.poster, UNode.cover, AniList covers),
  through the existing Coil loader (`XArt` = AsyncImage). No stream URLs, credentials or Secret Library data.
- Universe map: fitted view at scale 1; pinch to zoom (1–2.5×), bounded pan only once zoomed; one-finger drags
  at fitted size go to the page. Planner: a slot opens its title (same preview route as the Atlas cards).
- If you change a data class these screens read, keep the field names or tell me in this file; I'll adapt the UI.

### Emulator capture finding (2026-12-09)
- With the default `swiftshader_indirect` renderer the emulator process itself died at random points (same APK:
  tablet/Fold cover right after seeding books, phone ~60 shots later). No app crash in logcat, no host/kernel OOM
  (~13 GB free); SystemUI frame times of ~39 s just before. Drawn island shadow / no 3D at rest made no difference.
- With `-f gpu=swangle_indirect` (new workflow input) all four sizes ran the whole visual flow (run 48303696902).
  Use that renderer for captures. No app feature was removed or downgraded for the emulator.
- Atlas kit screens (Universe, Story Memory, Story Bridge, Planner) can't be captured on the emulator: it has no
  watch history, so Atlas shows its empty state and the tool tiles never appear. These need a real device.

## Engine round after r634 (second Claude, 2026-12-09) — branch `engine/r634` (app) / `engine/r634` (tsundoku)
Data/engine only; no layouts changed. Details and your guards: docs/BOOK_IDENTITY.md ("For Claude 1").
- Live catalog verification: all 9 catalogs answered with every parsed field (GitHub runner probe).
- Doujinshi never matched as the work; novel identification through installed Novel Updates / Webnovel / Royal Road
  plugins (paced 3 s, cached, background only); novel order by flavour (translated / English original / web / light).
- Books without AniList in Reading Atlas: related works, adaptations (exact AniList anime ids via MyAnimeList ids),
  publication info (`MugiWorkInfo`, async, cached two weeks). `MugiReadingAtlas.kt`: `Book.ids`, `bookFromCatalogs`,
  Confirm via `confirmIds` when `aniListId == 0`; related-manga items have **negative ids** — guard `id > 0` before
  opening AniList pages.
- Not implemented, awaiting the owner: Knowledge Base PRs #1–#4 bundle; optional tracker sign-in (read-only lists).


### Engine round 2 after r634 (Claude 2, Dec 9) — for Claude 1
- Read-only tracker list matching (`MugiTrackerLists`; MAL, AniList, Kitsu, MangaUpdates, Novel Updates through the
  existing sign-ins; phone-only cache; skipped in incognito; nothing written to trackers).
- Provider-qualified identities: `AtlasPlusWork.ref` + `aniListId` (null when not on AniList), `Item.ref`; AniList
  calls and KB look-ups refuse ids ≤ 0; `watch()` needs a real AniList id. No layout change in your screens.
- Artwork fallback data: `MugiWorkInfo.artwork(banner, info, ownCover)` (banner → catalog cover → own cover →
  placeholder). Not wired into your UI — use it where you want.
- KB bundle waits for the owner's merge of mugiverse-kb #1 → #4. Details in docs/BOOK_IDENTITY.md.

### Engine round 3 (Claude 2, Dec 9 afternoon) — exact commits
- tsundoku `engine/r634`: 11bff5d23 round 2 (tracker lists / qualified ids / artwork), e3e1b5978 (compile fix),
  **46b429676 KB v16 data-only bundle** (mugiverse-kb main c12c3e7, PRs #1–#4 merged with merge commits),
  95815796b story connections without AniList.
- App `engine/r634`: composeApp `atlasCatalogPreview`, `KnowledgeBase.aniListForExternal`,
  `AtlasUniverseRepository.bridgeUniverse` (Story Bridge only), `AtlasXHooks.findInLibraryIds`, `openNode` ids;
  androidApp `AtlasExpansionWiring` wires `findInLibraryIds` and `EmbeddedHost.openWatchIds`. No visual change.
- **Claude 3's Library fixes** (tsundoku `fix/library-r634` a68279ecc + b9802c082; app `feature/library-r634`
  91666620): no file overlap with engine/r634 in tsundoku (git merge-tree: clean). On the app side only the tsundoku
  gitlink and this handoff conflict — integrate by merging both tsundoku branches and pointing the gitlink at that
  merge; keep both handoff sections.
- Outstanding limits: accuracy and speed not yet measured on the real library with this engine (owner's r634 run:
  36 matched / 16 source-only / 77 uncertain / 10 not found of 139, older engine); still up to 10 look-ups per
  uncertain book (paced, cached); Novel Updates list reading is best effort; no character portraits or banners for
  books without AniList (covers / placeholders); MAL-only anime open only if an installed addon serves MAL/Kitsu ids
  (otherwise a "mal:" page Cinema may not resolve); Universe view for TMDB anime stays TMDB-based; search-engine
  fallback (Tavily / Exa) not implemented — decision after real results.
- **Unresolved (recorded at the owner's request):** `ExternalPlaybackProgressTest.infuseReturnIsSavedForItsOriginalProfile`
  failed once in run 48382244273 (AssertionError at line 75) and passed on the rerun of the same commit. Intermittent;
  not caused by the engine changes; still needs a real fix.

### Claude 2 final checkpoint (Dec 9, 15:00) — for Claude 1
- Engine work is complete and paused. Final heads: app `engine/r634` (this commit), tsundoku `engine/r634` 95815796b
  (KB v16 data-only commit 46b429676 included). Last combined build 48382244273: 2,263 Cinema + 725 Library tests, 0 failures
  (after one rerun; Infuse test recorded as unresolved above). Branches preserved; nothing merged into read-mode or main.
- Please integrate per "Engine round 3" above (merge tsundoku `engine/r634` + `fix/library-r634`, point the gitlink at
  that merge, keep both handoff sections) together with your owner PIN fix and Modern security dialogs.
- Next for Claude 2: wait for the owner's matching report (139 books) from the combined beta. Tavily / Exa search
  fallback and further speed work are NOT implemented and wait for that report.

## Reading Atlas 2.0 — engine round (Claude 2, Dec 9 evening; branch `engine/atlas2`, based on read-mode ef6e01b2)
Owner approved: four tabs (Discovery / Story Paths / Expedition / Companion), Following → Calendar, spoiler modes,
the seven additions (Wikipedia search, optional Tavily/Exa with the user's own key, wiki debuts/adapted chapters,
cover similarity, Korean/Chinese KB titles, franchise model, spoiler data model). Order: 1 Find → 2 Discovery →
3 Story Memory/Bridge → 4 Franchise → 5 Companion → 6 Expedition/Detective → 7 Calendar. Claude 1 may start UI work
whenever his usage allows; nothing below needs him now.

### Done: 1. Source-aware Find (tsundoku 95d6b809f)
- `MugiSourceFind` (tsundoku `presentation/more`): `check(context, work, deep)`, `cached(context, work)`,
  `openableMangaId(result)`, `State` with labels: In your Library · Found in your sources · Possible match ·
  Not checked · Not found after searching · Sources temporarily unavailable · Coming soon.
- `sourceWork(context, title, aniListId, ref, novel, releaseStatus)` builds the work (KB + AniList names, authors);
  `findInSources(scope, context, navigator, …)` is the Find action (Reading Atlas rows/cards already use it).
- For status labels on cards (UI, Claude 1): `MugiSourceFind.cached(context, work)` is instant (null = Not checked);
  `check(deep = false)` is the capped background check (call from a LaunchedEffect for visible cards only).
- Never changes source health or pausing; cache in files/mugi_find, invalidated when extensions/versions/languages/
  disabled sources change.

### Investigations (measured)
- Shiratorizawa (Haikyu!! S3E1): TMDB guest casts are per-episode voice credits; S3E1 introduces both starting
  lineups, so those names are correct, not a leak. Credits miss silent appearances; used as supporting evidence.
- Wikidata franchises (probe on mugiverse-kb `probe-catalogs`, no data changes): membership found for Beyblade (14
  main works), Pokémon (93), Digimon (25), Gundam (55), Yu-Gi-Oh! (38). Generations partly grouped (Yu-Gi-Oh! fully;
  Beyblade partly — Metal Masters/Fury/Shogun Steel and Beyblade X missing; Gundam ungrouped). Random 300 AniList
  anime: 32% have any series/franchise/follows statement. Model: generations = AniList story groups, franchise =
  Wikidata umbrella, reboots only from AniList "alternate version"; user groupings marked personal.

### For Claude 1 (when convenient) — Story Memory / Story Bridge split
- UI: Story Bridge cards print `n.kind.label` ("Anime") instead of the title; "Other adaptations" is plain text;
  unreleased entries should show Follow, not Open; character cards need a detail page.
- Engine (Claude 2, step 3): AniList characters with images/roles/aliases, "(voice)" removed, unnamed extras hidden,
  dedupe; spoiler data model (`establishedAt` per fact; modes Spoiler-safe / Reveal one / Full story, reset on
  leaving; spoiler-safe data only in notifications, previews, recommendations, accessibility text); Bridge groups:
  original first, main-series adaptations, continuation films, recap films (AniList SUMMARY), OVAs/specials,
  alternate versions; cited continuation points with source count.

### Done: 2. Discovery data + Find refinements (tsundoku f2b7af549)
- `MugiDiscovery.cached(context)` (instant) / `refresh(context)` (daily, background, after identification) /
  `ordered(context, d)` (what your sources can open first). `Discovery` has four lists of `Card`:
  adaptations, missing, recommended, creators. Card: aniListId, malId, title, cover, banner, format, kind
  (Anime/Manga/Manhwa/Manhua/Light novel/One-shot), status, dateText, units, relation, **reason** (ready to show),
  because (your manga ids), genres, isAnime, `canWatch` (released anime → Watch/Open), `canFollow` (announced).
  Standalone books produce no cards (they still shape recommendations). Diagnostics stay out of Discovery.
- Find: `MugiSourceFind.checkFlow(context, work)` emits partial answers while sources reply (for a progressive
  Find sheet — UI is yours, with a preview to the owner first); taps try up to 10 titles; title-only matches with a
  competitor become "Possible match".

### Done: 3. Story Memory / Story Bridge data (app)
- `StoryCharacters` (composeApp atlas/expansion): `aniListCast(mediaId)` (portraits = character images, never
  voice actors), `merge(aniList, credited, finished)` → `StoryCharacter` with role, aliases, spoilerAliases,
  description (marked spoilers removed — reveal only), fullDescription (Full story only), `established`
  (EPISODE / FINISHED_ENTRY / UNKNOWN), `establishedAt`, `visibleIn(SpoilerMode)`. `SpoilerMode`: SPOILER_SAFE
  (default; reset when leaving the story), REVEAL_INDIVIDUAL, FULL_STORY. Notifications, previews,
  recommendations and accessibility text must use spoiler-safe data only.
- Story Memory now cleans credits in place (no "(voice)", unnamed extras hidden, one entry per person). The gallery
  with portraits and the detail page are yours: feed it `merge(...)` with credits from watched episodes and the
  casts of finished seasons.
- `bridgeGroups(universe, bridgeFor(...))` → original, mainStory, continuationFilms, recapFilms, ovasAndSpecials,
  alternatives, otherAdaptations (UNode: title, cover, format, dateText, releaseStatus → Follow when unreleased).
  The Bridge cards should print `n.title`, not `n.kind.label`.

### Measured: search benchmark (mugiverse-kb probe-catalogs, run 48441640793)
- Wikipedia keyword search: title → right work 8/10 (top 1), plot description → 1/10 (top 5), median ~0.25 s.
  Plot search needs a semantic provider; Tavily/Exa need the owner's keys as repo secrets TAVILY_API_KEY /
  EXA_API_KEY on mugiverse-kb, then the same benchmark compares them.

### Done: 4–6 (Claude 2, Dec 9 night; tsundoku 16f9633ba) — data for the four tabs
- **Complete Franchise** (app): `KnowledgeBase.franchiseOf(aniListId)` (needs KB PR #6 merged + bundled),
  `CompleteFranchise.forWork(aniListId, storyIds, personalIds, label)` → generations (Wikidata series) + "Other works"
  + personal groupings (`personalFor` / `setPersonal`, AtlasXStore.franchiseGroups, labelled "Your grouping (not
  verified)") + `releaseOrder`. Story continuity stays the AniList universe; generations are never shown as sequels.
- **Companion** (tsundoku `MugiCompanion`): `setEnabled` (opt-in per book), `load`, `directory(data, kind)`,
  `recent`, `mentionedWith` (counts, not relationships), `search` (chapter id + paragraph), `edit` (confirm /
  dismiss / alias / notes / glossary), `clear`, `sizeBytes`. Status labels must be shown (extracted / uncertain /
  your edit / catalog). "First recorded in your reading", never "first appearance".
- **Expedition** (`MugiExpedition`): `explore(filters)`, `preset(mode)`, `similarTo`, `byCreator`, `compare`.
  Web novels: through novel plugins / Novel Updates, not AniList filters.
- **Story Detective** (`MugiExpedition.detective(clues)`): candidates with evidence; label "Possible match" always.
- **Released vs playable**: `MugiDiscovery.watchAccess(card)` → "Your add-ons can play this" / "None of your
  add-ons cover this" / "Not checked" (add-on declares streams for the anime's ids; streams themselves not opened).

### Limits found (measured / confirmed)
- Fandom wikis: text CC BY-SA, but Fandom's terms forbid automated retrieval → not integrated. Character debuts
  come from episode credits; continuation points stay KB + MangaUpdates notes until another permitted source exists.
- Wikidata Korean/Chinese works without AniList: only 70; Wikidata has no Novel Updates property.
- Franchise index (KB PR #6): 343 franchises, 1,959 works, 510 with a stated series; Beyblade 9 works (Metal Saga
  and Beyblade X not linked in Wikidata).
- Search providers: benchmark ready (mugiverse-kb probe-catalogs, `tools/search_benchmark.py`); needs the owner's
  keys as repo secrets TAVILY_API_KEY / EXA_API_KEY. App integration waits for that comparison.
- Intermittent `ExternalPlaybackProgressTest.infuseReturnIsSavedForItsOriginalProfile` failed again in run
  48452995925 (engine/atlas2; no playback code changed) — second occurrence, still unresolved.

## Ownership change (owner, Dec 9 21:45 ET)
Claude 2 now owns Reading Atlas 2.0 end to end (backend, frontend, design implementation, integration), phases A–F
approved, continuing automatically. Full plan and status: **docs/ATLAS2_PLAN.md** (approved mockup:
docs/atlas2/approved-four-tab-mockup.png). Claude 1: no Atlas UI work needed from you; Claude 2 will touch only the
character section of StoryMemory.kt in the Cinema code and will note every change to your files here.

## Reading Atlas 2.0 — Phase A done (Claude 2, Dec 10; branch `engine/atlas2`, tsundoku fc5a941c1)
Not compiled yet (owner: one combined build at the very end, now after the Library reliability work too).
- **New screen** `eu.kanade.presentation.more.atlas2.MugiAtlas2Screen` (tsundoku): header (back, ↻ refreshes the open
  tab only), segmented tabs Discovery · Story Paths · Expedition · Companion, crossfade between tabs, both themes
  (`A2` palette in `Atlas2Ui.kt`: Modern reuses `plusGlass`/MugiReadGlass; Voyage = wood + gold edge + Playfair).
  Adaptive: compact (phones, fold cover; tab labels shrink under 380 dp), medium (fold inner: 760 dp column, 3 tiles
  per row), expanded (tablets: two panes in every tab).
- **Entry points**: HomeScreen, Read settings and Reading Assistant open Atlas 2.0; Read settings keeps
  **"Classic Atlas"** (`MugiReadingAtlasScreen`) until the owner approves. `MugiReadingAtlasScreen.load/Book/Item/
  Result` became `internal` so Story Paths reuses the same loader (no second AniList path).
- `Atlas2Model`: one state holder; each tab loads the first time it's opened; saved answers first, banners for
  offline / partial / error with Retry; skeletons while loading; empty states are invitations.
- **Discovery**: poster carousel of adaptations (Watch only when released and your add-ons cover it, otherwise
  "Details"; Follow for announced works), Recommended / Missing / Creators rows with reasons and saved Find states,
  "Related reading" → Expedition, "Matching & sources" (MugiBookMatchesScreen) + data sources at the bottom only.
  Runs Discovery's own capped prefetch (8 cards, steps aside while reading/searching) once per screen.
- **Story Paths**: book picker (chips / left pane), hero, progress from your own chapters ("Read N of M chapters on
  this phone"), Story Relationship chain (stated Source/Adaptation relations only, stated sizes only, "+N more"),
  Main Story / Extras, tiles Universe · Story Bridge · Planner (existing `ReadingAtlasToolPage`); unconfirmed books
  get Confirm / Fix instead of tools.
- **Expedition**: search (genre → explore, otherwise Story Detective with the text as clue), 8 tiles (Similar
  stories, Similar length, Short, Long, Completed, Theme explorer, Story Detective form, Lost Stories = books whose
  source is unavailable/auto-paused, read from Source Health only), format chips, Source availability toggle (capped
  `check(deep=false)` of 6 results one at a time, stops when `MugiSourceHealth.busy()`).
- **Companion**: novels of the regular Library, opt-in switch per book, tiles (Characters & aliases, World &
  factions, Glossary with your definitions, Chapter search → opens the chapter, Story Memory = names per recent
  chapter, Notes), detail page (status label, "First recorded: Chapter N", suggested aliases → Confirm, "often
  mentioned with" counts, note, Confirm / Not a name), Recently encountered, Resume reading, storage size + Clear.
- **Follows**: `MugiAtlasFollows` (per profile, files/mugi_atlas_follows/<profile>.json) — Phase B migrates it into
  Calendar / Release Radar.
- **Privacy fix**: `MugiDiscovery` cache is now per profile (`mugi_discovery_<profile>.json`; owner keeps the old name).
- **Tests**: `Atlas2RulesTest` (breakpoints, units, chain, main/extras, card actions, availability filter, Companion
  wording, progress, shield reset).
- **For Claude 1 (your files, character section only)**: composeApp `StoryMemory.kt` — the "Characters you've met"
  block is now `CharacterGallery` (AniList portraits via `StoryCharacters.aniListCast` + `merge`, credits only from
  watched episodes, casts of finished entries, unnamed extras hidden, Spoiler-safe default reset per story, Full story
  behind a warning, detail sheet with Reveal biography). `MemoryData` gained `aniListId` and `finishedEntries`.
  `StoryBridge.kt`: Bridge cards print the work's title (kind/format/size below) instead of "Anime".
- Spoiler modes: data in Companion never passes your read boundary, so its tab shows the Shield pill only; the
  three-mode switch lives where catalog data can run ahead (Story Memory characters).
- **Next**: Phase B step 1. Owner added (Dec 10): after Phase F, take over the four Library edge cases in
  `docs/LIBRARY_RELIABILITY.md` (branch `feature/library-reliability`) — see ATLAS2_PLAN.md §7. Final combined build
  after that.

## Reading Atlas 2.0 — Phase B done (Claude 2, Dec 10; tsundoku b71abf091)
- **One following system**: follows from Reading Atlas live in Cinema's Release Radar (`AtlasXStore.Data.readingFollows`,
  `ReadingFollow`). `radarFromReading` (pure, tested) turns them into Radar entries with the stated precision (exact /
  month / year / announced; released anime = Available now; released books drop off — they're in your sources).
  Books open in the Library by exact id (`AtlasXHooks.findInLibraryIds`), anime in Cinema. `AtlasAlerts` adds
  exact-date anime follows to the existing release-notification scheduler (no second scheduler; books rely on the
  Library's chapter alerts). Radar empty state and the Alerts count include reading follows.
- tsundoku `MugiAtlasFollows` is now a client: inside MugiVerse every toggle goes to `EmbeddedHost.followWork`;
  any Library-only follows saved in Phase A are moved into Release Radar once (lossless, skipping ones already there)
  and the local file is removed. Discovery shows "Following · N → Release Radar" (`EmbeddedHost.openRadar`). Atlas 2.0
  has no Following tab; the Classic Atlas still has its read-only list until it is retired. Existing Radar mute/hide
  sets are unchanged and apply to reading follows too (keys `read:<ref>`).
- **Watch states** (four separate facts): Released (catalog) · Add-on coverage (`atlasWatchAccess`, label now
  "Your add-ons cover this") · Streams found (on request, "Check streams": ≤ 4 covering add-ons, 12 s each, exact id,
  episode 1 for series, 30 min in-memory cache; nothing opened or played — `AtlasWatchStates.findStreams`) ·
  Verified playback ("Played in Cinema": this profile's WatchProgress has a position for one of the ids).
- **Profile isolation fix**: `AtlasExpansionWiring` stores AtlasXStore in `MugiProfileStore.scopedPrefsName(app,
  "mugi_atlas_x")` (owner keeps the old file). Before, non-owner MugiVerse profiles whose Cinema profile id matched the
  owner's shared Atlas notes/plans/Radar choices. Non-owner profiles start clean (their old entries were mixed).
- Tests: composeApp `ReadingFollowsTest` (radar precision, books vs anime, watch-state helpers); tsundoku follow fields.
- Next: Phase C step 1.

## Reading Atlas 2.0 — Phase C done (Claude 2, Dec 10)
- **Complete Franchise 2.0** (composeApp): `FranchiseViews` (pure, tested) builds one list from the story Universe
  (AniList relations + TMDB collections — the only continuity), Wikidata franchise membership + series (generations;
  "Franchise member — not a sequel"), signed KB corrections and your groupings ("Your grouping — not verified"). Every
  item keeps its sources. Views: Story (stated prequel/sequel/season chain only, forks stop the walk), Release,
  Recommended (main line; side stories / recaps right after their part, optional; then spin-offs, alternates,
  adaptations, members, yours), Generations, Other (alternates, spin-offs, adaptations, members, yours). Shows count
  seasons of one TMDB show once (KB AniList→tmdbTv). Watched marks = Cinema history; reading progress stays in the
  Library (existing rule: no reading progress on the Cinema side) — Library works offer "Find in Library" instead.
- Screen `CompleteFranchiseScreen` (`AtlasXScreen.Franchise`): Atlas franchise cards get a "Franchise" chip; Story Paths
  (Library) has a "Complete Franchise" row through `EmbeddedHost.openFranchise`. Personal grouping: add by AniList
  link/id, remove both directions. Wikidata members outside the Universe get titles from AniList (batched, 7-day cache).
- **KB corrections** (`KbCorrections`): `corrections.json` + `corrections.json.sig` next to the KB (`dist/v1/`), at most
  daily, Ed25519 verified by the system (Android 13+; older = off), overlay for links (only between works already in
  the Universe) and franchise membership; never touches your groupings / hidden / muted choices; switch in the screen
  (`AtlasXStore.correctionsOff`). **Owner action needed**: run `scripts/kb_corrections_sign.py keygen`, keep the private
  key (mugiverse-kb secret), paste the public key into `KB_CORRECTIONS_PUBLIC_KEY` (AtlasExpansionWiring.kt). Until then
  corrections stay off ("No signing key configured yet"). Note: mugiverse-kb is private, so raw downloads (KB updates
  and corrections) only work once it (or its dist) is public — the bundled KB keeps working offline.
- Limits: KB PR #6 (franchise index) is still open, so `franchises.json` isn't bundled yet → franchise membership and
  generations appear only after it's merged + bundled (owner approval). MyAnimeList / MangaUpdates relations are used
  on the Library side (MugiWorkInfo), not in Cinema's franchise view. Tracker statuses are not shown in Cinema.
- Tests: `FranchiseViewsTest` (main line, forks, roles, views, membership, show counting, corrections parse/apply).

## Reading Atlas 2.0 — Phase D done (Claude 2, Dec 10; tsundoku 9dd3a309b)
- **Reading position (viewport dwell)**: `MugiCompanionText.Dwell` (pure, tested). The textview `NovelViewer` reports
  the exact visible part of the current chapter (from its block's top/bottom and the scroll view height); the
  `NovelWebViewViewer` reports its live ratio with an estimated window (view height ÷ loaded content height, or one
  page in paged mode — conservative). Time between reports is credited to the paragraphs that were on screen, in
  reading order, each up to words/4 s (min 2 s); flings and jumps get no credit; TTS chunks count as spoken. Confirmed
  position advances only through an unbroken run from where this reading started (a jump into the middle doesn't make
  the skipped part read). UI thread cost: one bounded channel offer (`MugiCompanion.onViewport`); parsing and
  processing run on one background worker; disabled books are skipped from a 30 s cache. The old 12 s rule stays only
  as a fallback for chapters no viewer reports (`onReadProgress`). Reader behaviour unchanged (hook only, never in
  incognito: `ReaderViewModel.reportNovelViewport`).
- **Data** (per book, per profile, on the phone): appearances per chapter (read chapters only), relationships only
  from evidence sentences ("X's sister, Y", "X, the master of Y"; both names already met; short quote + chapter kept;
  Confirm / Not right), glossary term suggestions (definitions only from you), extractive recaps (≤ 3 sentences per
  read chapter, last 60 chapters, labelled "extracted"), notes with tags / search / edit (old notes migrated),
  catalog verification (weekly, AniList character list of novels identified on AniList: names you met become
  "catalog"; the list itself is never shown), backup / restore (system file picker; merge — your edits win, nothing
  deleted; Secret Library books never exported or imported).
- **Not done (honest)**: D.6 backfill (already-read downloaded chapters while charging + idle) — needs reading a
  downloaded novel chapter outside the reader (`DownloadPageLoader` path); next step: a WorkManager job (charging +
  idle constraints) that loads `page.text` through `DownloadProvider` for read chapters of opted-in books and feeds
  `MugiCompanion.process` with target 1.0. D.3 on-device AI summary: not integrated — ML Kit GenAI (Gemini Nano)
  availability on the owner's Galaxy Z Fold couldn't be checked from here (no device); extractive recaps are used.
  Character "co-occurrence" stays "often mentioned with" (counts only).
- Tests: `MugiCompanionTextTest` (dwell, fling, jump, TTS, relations, terms, recap, catalog verification, backup
  merge, notes migration).

## Reading Atlas 2.0 — Phase E done (Claude 2, Dec 10; tsundoku 52eece77c)
- **Natural language** (`MugiExpedition.parse`, pure, tested): a sentence → formats, length (short/long/under/over N
  chapters), status, AniList genres, themes (a small dictionary of real AniList tag names), years / decades, "has an
  anime", hidden gems, "like X and Y". Shown as chips under the results ("tap to remove" → `without`), plus what wasn't
  understood. Likes → AniList recommendations for each (KB title index first, then AniList search), merged and ranked
  by how many of your titles recommend them ("Because you liked A, B"), then the stated filters checked locally
  (`matchesLocally`; an unknown length never passes a limit; themes / anime are only applied in catalog searches).
  Sentences with nothing understood go to Story Detective.
- **Personal**: "For you" tile = Discovery's recommendations (multi-book reasons), "Hidden gems" tile (score ≥ 75,
  popularity ≤ 15 000). Works on your tracker lists are left out of Expedition results (`MugiTrackerLists.knownIds`).
- **Story Detective 2.0** (`detective2`): one ranked list from KB titles (trigram fuzzy over every known name,
  romanisation variants), AniList characters / genres / tags, Wikipedia keywords, and — only with your own key —
  Tavily or Exa (`MugiSearchKeys`: AES key in the Android Keystore, ciphertext in prefs, per device, never synced or
  logged; only the typed words are sent). Confidence High / Medium / Low with the rule shown; "Possible match" always;
  follow-up questions when the top candidates disagree on format, era or anime ("Refine" reopens the form).
- **Lost Stories 2.0**: per lost book, "Look in working sources" (every known title, deep check, the broken source left
  out; edition check: same work checked / author matches or differs / source language) and "Preview migration"
  (the app's own `MigrateSearchScreen`: chapters side by side, you confirm). Never automatic; Source Health only read.
- **Privacy fix**: `MugiTrackerLists` file is per profile now (owner keeps `mugi_tracker_lists.json`).
- **Not done (documented)**: plugin popular lists cross-checked with catalogs for hidden gems (needs a capped
  popular-list crawl per plugin; left out to protect source load); image identification (no permitted reverse-image
  provider without an account; documented limitation); the Exa/Tavily benchmark still needs the owner's keys as
  repo secrets (Phase F).
- Tests: `MugiExpedition2Test` (parsing, chip removal, local checks, fuzzy, confidence, follow-ups, provider JSON).

## Phase F + Library reliability edge cases + combined branch (Claude 2, Dec 10) — for Claude 1 / Claude 3
**Branches (nothing merged into main / read-mode, nothing released):**
- `engine/atlas2` (app + tsundoku): Reading Atlas 2.0 phases A–F.
- tsundoku `engine/reliability` = Claude 3's `fix/library-reliability` + the four edge cases + pending isolation
  (Claude 3's branch itself is untouched).
- `engine/combined` (app = `feature/library-reliability` + `engine/atlas2`; tsundoku = `engine/reliability` +
  `engine/atlas2`): the branch for the final combined build and tests. Only conflict: `MugiTrackerLists.file()` →
  Claude 3's `MugiProfileData.trackerListsFile` kept, my `knownIds` added.

**Phase F (Atlas)**
- Search benchmark dataset (mugiverse-kb `probe-catalogs`, never merged): `tools/search_benchmark_data.py`, 5
  formats × 20 titles + 20 descriptions; `tools/search_benchmark.py` FULL mode: providers KB titles (offline index,
  as the app), AniList, MangaUpdates, Wikipedia (+ Tavily / Exa when the repo secrets exist); each task's answer must
  be confirmed by AniList or MangaUpdates first (unconfirmed tasks are reported and left out); top-1, top-5, coverage,
  median / p95 latency, requests per query, per format. Workflow: refresh.yml `probe=true, full=true`.
- Measured locally (KB title index only, accepted names of the dataset, not yet catalog-confirmed, Python on the
  build box — not the phone): top-1 manga 19/20, manhwa 14/20, manhua 2/20, light novel 18/20, web novel 2/20;
  median 0.11 s, p95 0.16 s per query. Live run: see "Benchmark results" below when it finished.
- Installed plugins can't be benchmarked on a runner (on-device only). Identification benchmark on the owner's 139
  books needs the phone (Book matches → Matching report); not measured here.
- Performance: `Atlas2PerformanceTest` (Dwell.report on a 1 500-paragraph chapter, sentence parsing) — numbers in the
  test log of the final build. Startup: nothing new runs at start (Atlas tabs load when opened; Companion's worker
  starts on the first viewport report of an opted-in book; KB corrections only when the franchise view opens).
  Bounded caches: reports queue 64 (drop oldest), Dwell trackers 4 chapters, streams cache 200 entries / 30 min,
  recaps 60 chapters, relations 300, terms 200, appearances 200 per name, AniList titles 7-day disk cache.

**Library edge cases (from LIBRARY_RELIABILITY.md "Remaining edge cases")**
1. *Sensitive download / backup storage*: `.nomedia` now on `profiles/`, every profile's downloads and automatic
   backup folders (gallery and media apps don't index pages, covers or backups). Still outside the app's control: a
   file manager (or an app with all-files access) can open the storage folder — the only full fix is app-private
   storage, which would lose downloads / backups on uninstall; left for the owner to decide.
2. *Removed profiles' retained data*: Settings → Data → "Removed profiles' data" (`MugiRetainedDataPanel`,
   `MugiRetainedData`): owner profile only, screen lock + PIN, shows sizes only (downloads, automatic backups,
   settings/database files), frees one removed profile at a time after a confirmation; only retired ids, never an
   existing, the owner's or the running profile (`mayFree`, tested).
3. *Safe profile matching on restore*: a matching name no longer decides. Same id → that profile; otherwise a new
   profile (named "<name> (restored)" if the name exists) unless the owner ticks "It's the same person as your profile
   X" in the restore preview (`nameMatches`, `mapTo(…, chosen)`; can't target the owner or two parts into one).
   Claude 3's test updated accordingly.
4. *Duplicate merge progress*: `MugiAltSources.merge` uses `mergePlan` (MigrationAlignment): read / bookmark /
   in-chapter position move only through aligned chapters (exact, split, merged, renumbered, matching titles); never
   "≤ highest read", nothing unmarked. Tests: `ReliabilityEdgeCasesTest`.

**Profile isolation (Claude 3's request table — done)**
- Per profile now (owner keeps the old names): `mugi_kb2`, `mugi_reading_atlas`, `mugi_metadata` (prefs and
  `mugi_metadata-p-<id>.db`), `mugi_atlas_x_read`, `mugi_work_info`, `mugi_versions`, `mugi_smart_categories`;
  Smart Sort reads `MugiProfileData.defaultPrefs`. All added to `ALL_SCOPED`; `pendingClaude2` now only holds
  `mugi_catalogs`, kept global on purpose (catalog host health, no personal data).
- One-time sorting `attributed_v4` of the owner's old entries: reading plans / Bridge notes (your choices) move to the
  profile whose book they are, otherwise set aside; work-info cache and Smart Sort rows move or are dropped (caches),
  manual Smart Sort kinds that can't be attributed are set aside (`mugi_metadata.db:<id>` → kind only).
- Atlas 2.0 side: Discovery cache, Find answers (`mugi_find_p_<id>`), Companion, follows, tracker-list snapshot and
  web-search keys are per profile; AtlasXStore (Cinema side) per MugiVerse profile.
- Known limit: Smart Sort picks and folder types other profiles saved before today lived in the owner's main settings
  file; they stay there (no reliable owner by source+link) — those profiles re-pick once.

**Final combined build**: `engine/combined`, results below. Next: Claude 1 reviews `engine/combined` and coordinates
integration; owner approves the Atlas 2.0 switch (Classic Atlas still in settings), KB PR #6, the KB corrections key.

### Benchmark results (measured: mugiverse-kb run 48520786806, probe-catalogs, Dec 10)
Ground truth: 131 works, 122 confirmed by AniList or MangaUpdates; 9 left out (Western web serials neither lists:
A Practical Guide to Evil, Azarinth Healer, Beware of Chicken, He Who Fights with Monsters, Mother of Learning,
Shadow Slave, Super Supportive, The Wandering Inn, Worm). Titles = source-style / romanised / misspelled names.

| Provider | Titles top-1 | top-5 | Plot top-1 | top-5 | median / p95 |
|---|---|---|---|---|---|
| KB title index (offline, as the app) | 55/92 (manga 19/20, manhwa 14/20, manhua 2/20, LN 18/20, web 2/12) | 55/92 | — | — | 126 / 134 ms (runner) |
| AniList search | 75/92 | 76/92 | 0/91 | 0/91 | 2.3 s (includes our 2.2 s pacing) |
| MangaUpdates search | 87/92 | 90/92 | 0/91 | 0/91 | 262 / 406 ms (plots 788 / 1277 ms) |
| Wikipedia search | 60/92 | 61/92 | 22/91 | 23/91 | 283 / 401 ms |
Tavily / Exa: not measured (no TAVILY_API_KEY / EXA_API_KEY secrets on mugiverse-kb). One request per query for all
online providers. Recommendation (not implemented yet, needs a build): add MangaUpdates title search to Story
Detective 2.0 — it is the strongest title provider measured, notably for manhua and web novels where the KB is weak.

### Final combined build
- Run 48521967343: attempt 1 runner out of memory (composeApp compile, unrelated file) → rerun; attempt 2 compiled
  everything; tests: composeApp 2283 / 0 failures (Infuse test passed), tsundoku 841 / 1 failure — my own new test
  `aRenumberedDuplicateStillLinesUp` assumed one alignment strategy; replaced by a safety-property test.
- Run 48530231973 (after the test fix): **success** — composeApp 2283 tests / 0 failures, tsundoku 841 / 0 failures;
  publish=false (APK kept with the run, not released). Next: Claude 1 reviews `engine/combined` and coordinates
  integration; real-device checks (Atlas 2.0 tabs on phone / Fold inner + cover / tablet, Companion dwell while
  reading, Release Radar follows, restore preview choices, removed-profile panel).
