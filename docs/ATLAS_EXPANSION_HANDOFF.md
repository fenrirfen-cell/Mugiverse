# Atlas Expansion — handoff (second developer, Dec 8 2026)

Branch **`feature/atlas-expansion`** in both repositories (separate worktrees; never pushed to `read-mode` or
`nuvio-embed`). App base: `read-mode` @ `50f973ba`. Read side base: `nuvio-embed` @ `cc4da0b37`.
**Not merged, not released.** The owner reviews look and behaviour first; integration is the main Claude's job.

Status words: IMPLEMENTED (code) · INTEGRATED (reachable where asked) · TESTED (unit / emulator) · COMPLETE (user's device).

## The seven features

| Feature | Where it opens | Status |
|---|---|---|
| Universe Explorer | Atlas franchise cards (Unexplored / Story Paths / Following) · details page "Story tools" | Integrated, unit-tested (links, inversion). Emulator screens in `mugi-screens-atlas-expansion` |
| Story Bridge | Atlas anime cards · details "Story tools" (AniList / MAL / Kitsu ids) · Reading Atlas book → "Story Bridge" | Integrated, unit-tested. Shows a continuation point only when a cited source states it |
| Catch-Up Planner | Atlas franchise cards "Plan" · details "Story tools → Plan" · Reading Atlas book → "Plan" | Integrated, unit-tested (budget, totals, deadline, split / longer, skips) |
| Smart Rediscovery | Cinema Home (Movies / TV) shelf under Continue Watching · Library: "Rediscover (n) ›" beside History | Integrated, unit-tested both sides; hide/restore in Settings (Cinema) and Reading Atlas (Library) |
| Story Memory | Atlas cards · details "Story tools" · Reading Atlas book → "Story Memory" | Integrated; TV + movies with TMDB/TVmaze summaries; anime only when episodes provably line up |
| Media DNA | Captain's Log (after Top genre), Modern and Voyage | Integrated, unit-tested (privacy, reconciliation); hide in place or in Settings |
| Release Radar | Calendar header · Alerts menu · Atlas Following cards ("Radar") · Reading Atlas "Radar" tab | Integrated, unit-tested (date precision, followed only) |

Modern and Voyage: same functions (no `modern` gates on the expansion; Atlas itself is still reached from the
Modern compass — that entry point belongs to the main Claude). Expansion pages use the Modern smoked-glass look in both.

## Story Intelligence (shared foundation) — `features/atlas/expansion/StoryIntel.kt`
- Cross-provider ids: AniList → Kitsu / MAL / TheTVDB / IMDb through **ARM** (already used), TheTVDB → TMDB via
  TMDB `find`, TMDB → TheTVDB / IMDb via `external_ids`. Every id carries its provenance. **No title matching anywhere.**
- Summaries: TMDB first, **TVmaze** for episodes TMDB has no text for (CC BY-SA 4.0, credited on each summary).
- Continuation points: **MugiVerse Story Intelligence dataset** `docs/story-intel/continuations.json` (read from
  `read-mode` on GitHub, cached 1 day, offline copy). Entries need ≥1 citation; empty today, so Bridge says
  "continuation point unknown". Both sides read it (Reading Atlas shows the reverse: "the anime covers up to …").
  Grows without app updates; rules in `docs/story-intel/README.md`.
- Source registry (shown under "Sources checked" in Bridge and Memory):

| Source | Decision | Why |
|---|---|---|
| TMDB, AniList, ARM | Connected | already used by the app |
| TVmaze | **Connected (new)** | free, keyless, CC BY-SA 4.0 (commercial use with attribution), ~20 calls/10 s; exact TheTVDB/IMDb lookup |
| MugiVerse dataset | Connected (new, ours) | own file, citations required |
| MangaUpdates | Not connected | free API with credit (AUP), has community "anime start/end chapter", but **no stated id link to AniList** → would need title matching |
| AniBridge mappings | **Awaiting approval** | episode-range mappings (AniList ↔ TMDB/TVDB seasons) would unlock anime recaps for later seasons; **dataset licence not stated** (code MIT; upstream sources have own terms) |
| Kitsu | **Awaiting approval** | free reads with episode synopses for Kitsu ids (common in history); no data licence / reuse terms found |
| Jikan (MAL) | Not connected | unofficial scraper of MyAnimeList |
| WhereDoesTheAnimeLeaveOff, AfterTheAnime, Kitanime | Not connected | websites with no API or data licence; nothing copied |
| Dango community mapping | Not connected | no public repository or licence found |

Anime Story Memory rule: summaries only when (a) ARM states a TheTVDB id → TMDB show, (b) the AniList entry is the
first of its story line (no prequel), and (c) its episode count equals TMDB season 1 (or it's still airing). Otherwise
the reason is shown. Reading Story Memory: last chapter read from the book's chapters on the phone; chapter recaps
unavailable (no licensed chapter-summary source found). No character lists anywhere (no source limits them to progress).

## Privacy
- Cinema code never reads the Library. Reading progress of manga nodes is never shown in Cinema.
- Media DNA drops private books by `VoyageBridge.isPrivateBook` (even while the Secret Library is unlocked) and drops all
  reading when Captain's Log may not show reading.
- Library Rediscover and Reading Atlas extras: `Vault.isPrivate` filter at the query; never shown in Secret Reading.
- "Watch the adaptation" sends only a public AniList id to Cinema (`EmbeddedHost.openWatchTitle`); "Find in Library"
  opens the Library's own search (its locks apply).
- Notifications: no new alert system. Radar mutes/dismissals and opt-in planner reminders feed `AtlasStore.alerts`
  through one builder (`AtlasAlerts`), scheduled by `EpisodeReleaseNotificationsRepository`. Reading Radar has no
  reminders (library updates already notify chapters; Secret books never).

## Performance
No new request at app start, Home, playback or reading. Rediscovery = local data (+ Atlas cache already in memory).
Details "Story tools" fetch nothing until tapped. Media DNA computes off the main thread. Universe BFS ≤ 10 AniList
requests (2 at a time), cached 3 days. TVmaze 1–2 requests per show, cached. Not measured on a device yet.

## Files
App (`composeApp/.../features/atlas/expansion/`): AtlasExpansion (model, store, nav), AtlasUniverseRepository,
UniverseExplorer, StoryBridge, CatchUpPlan (engine), CatchUpPlanner (UI), AtlasAlerts, SmartRediscovery, StoryMemory,
MediaDna, ReleaseRadar, StoryIntel, AtlasXHost, AtlasXUi, AtlasExpansionSettings. Tests: `commonTest/.../AtlasExpansionTest.kt`.
Android: `readmode/AtlasExpansionWiring.kt` (store prefs `mugi_atlas_x`, hand-offs).
Read side: `presentation/more/MugiAtlasPlus.kt`, `presentation/library/components/MugiRediscoverRead.kt`,
test `app/src/test/.../ReadRediscoverTest.kt`.

## Edits to shared files (merge-conflict watch list)
| File | Change |
|---|---|
| `AtlasGraph.kt` | `AtlasEntry.unitsLeft`, `unitMinutes` (defaults null) |
| `AtlasRepository.kt` | sets those two fields (movies, TV seasons, anime ×3) |
| `AtlasScreen.kt` | alert builder → `AtlasAlerts.publish()`; `AtlasFranchiseActions` on three card types |
| `MainTabsDestination.kt` | `AtlasExpansionHost` after Atlas |
| `MetaDetailsScreen.kt` | `AtlasStoryTools` after both AvailabilityCard calls |
| `HomeScreen.kt` | Rediscover item after Continue Watching |
| `CinemaCalendar.kt` | Release Radar button in the header row |
| `MugiShell.kt` | Release Radar row in the Alerts menu |
| `VoyageScreens.kt` | Media DNA item in Captain's Log |
| `SettingsRootPage.kt` | `AtlasExpansionSettings()` under Streaming services |
| `NuvioReadApplication.kt` | `AtlasExpansionWiring.install` |
| `.github/workflows/fenrir-build.yml` | feature/* skip upstream merges, own concurrency group |
| `.github/workflows/mugi-screens.yml` + `mugi_screens.py` | feature/* screenshots branch; `atlasx` flow |
| tsundoku `EmbeddedHost.kt` | `openWatchTitle` hook |
| tsundoku `MugiReadingAtlas.kt` | Radar tab, per-book actions, richer AniList fields, `v2` cache keys |
| tsundoku `MugiReadingCard.kt` | "Rediscover ›" beside History |

**Known conflicts (checked Dec 8):**
- tsundoku `nuvio-embed` @ `ec74a3762` also changed `MugiReadingAtlas.kt` (refresh button, tracking status,
  `load(force)`). Resolution: keep both — Book gets `tracking` **and** my `mangaId/works/aniListId`; the library loop
  fills both `trackingOf` and `mangaIds`; freshness check = `!force && …` with my `v2t/v2m` keys; tabs keep my "Radar".
- App `modern/glass2` (@ `ad6156fa`): only the `tsundoku` gitlink conflicts; Kotlin files merge cleanly.

## Unfinished / next
- Episode-level anime mapping for later seasons (needs AniBridge or similar **after licence approval**).
- Kitsu episode synopses (needs approval). Chapter summaries for reading (no licensed source found).
- First dataset entries (each with citations) — none added to avoid unreviewed claims.
- Rediscovery "forgotten favourite" (no favourite/rating signal on Cinema yet); Anime / Drama home shelf.
- Device testing on the Galaxy Z Fold 8 (cover + unfolded), TalkBack pass, font scale 1.3×.
- Media DNA optional recommendations (left out; no service added).

## Testing done
- CI build compiles (run 48062383661); unit tests: AtlasExpansionTest (planner, memory boundary, bridge, rediscovery,
  Media DNA privacy, radar) and ReadRediscoverTest pass. Other failures in that run were the known Robolectric
  `MavenArtifactFetcher` download flake.
- Emulator flow `MUGI_ONLY=atlasx` (phone, fold cover, fold inner, tablet): screenshots on branch
  `mugi-screens-atlas-expansion`, results in `*/feature_results.txt`. See the latest run for pass/fail.
