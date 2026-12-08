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

## Story Intelligence Engine — `StoryIntel.kt`, `KnowledgeBase.kt` (+ Read side `MugiKnowledge` in `MugiAtlasPlus.kt`)
- **Ids**: Knowledge Base (Wikidata, CC0) first, ARM (already used) fills gaps; agreeing ids name both sources,
  disagreeing ids are dropped and listed as conflicts (never used). TMDB `find` / `external_ids` bridge TVDB ↔ TMDB.
  **No title matching anywhere** (pipeline or app).
- **Summaries**: TMDB, then **TVmaze** (CC BY-SA 4.0, credited per summary). Anime recaps only when the AniList entry
  is the first of its story line and its episode count equals TMDB season 1 (or it's airing); otherwise the reason is shown.
- **Characters**: TMDB guest casts of watched episodes only, behind "Show characters" (main cast never listed: it can
  include later arrivals). Anime/manga: none (no source ties characters to episodes/chapters).
- **Continuation points / episode types / placements**: reviewed Knowledge Base entries only (citations required;
  "Conflicting" when reviewed entries disagree). Empty today → Bridge says "continuation point unknown".
- **Bridge extras**: Wikidata "based on" corroborates AniList's source link ("stated by AniList and Wikidata");
  MangaUpdates "anime covers start – end" notes (community-edited, season not stated) on both sides; Dango volume of
  a chapter in Reading Story Memory.
- **On-device AI (optional, off by default, implemented last)**: Settings → "On-device AI recaps". Story Memory →
  "Condense with on-device AI" on a revealed recap (≥ 400 chars). Gemini Nano via ML Kit GenAI Summarization
  (`com.google.mlkit:genai-summarization:1.0.0-beta1`, androidApp) on the phone only; the result is discarded unless
  every name and number in it appears in the source summaries (`condensedIsGrounded`, unit-tested). ML Kit GenAI has
  Google's additional terms; no data leaves the phone. Not available on unsupported phones (says so).

## MugiVerse Knowledge Base — github.com/fenrirfen-cell/mugiverse-kb
**PRIVATE until the owner approves publication.** The old `mugiverse-knowledge` repo stays private and unused: its
history contains a personal email and its PR #1 held MangaUpdates text we may not republish. `mugiverse-kb` was
rebuilt from approved files only (no old history, no old PR commits), commits use GitHub no-reply addresses.
The app reads `raw.githubusercontent.com/fenrirfen-cell/mugiverse-kb/main/dist/v1/` (needs the repo public; until
then every feature falls back to "unknown" exactly as before). Client keys were renamed (`kb2_*`, `mugi_kb2`) so
nothing from the old repo is reused.
- `tools/`: `wikidata.py` (SPARQL; properties found by label), `dango.py` (master YAML; ids + volume boundaries,
  titles not imported), `validate.py`, `build.py`, `quality.py` (measured coverage + Wikidata/Dango cross-check +
  gate: schema, >10 % shrink, agreement < 95 % → no pull request).
- **MangaUpdates text is never stored in the KB.** The app reads a series' "anime covers X–Y" note from MangaUpdates
  itself, only when "MangaUpdates notes" is on (off by default, Settings on Cinema / Story Bridge page on Library),
  sends only the public series id (from Wikidata), caches 7 days, loads after Story Bridge is already showing.
- `dist/v1/index.json`: `schema`, `version` + sha256/bytes/count per shard. Clients accept a new index only when
  well-formed and not older; a shard only when sha256 + shape check out; otherwise the **last verified copy** keeps
  working (offline too).
- Workflows (minimal permissions): weekly `Refresh knowledge base` → quality gate → **pull request** (never pushes to
  main, never approves or merges); `Validate` on every PR/push (`contents: read`). `.github/CODEOWNERS` = owner.
  Owner still needs to enable "Allow GitHub Actions to create … pull requests" and, once public, branch protection
  (require Code Owner review) — Actions/branch settings can't be changed from this session.
- First measured numbers (v4): 7,148 anime and 10,082 manga with ids; 2,435 anime with based-on links; 2,811 works
  with volume boundaries; Wikidata vs Dango MAL ids agree on 5,647 of 5,651 manga (99.93 %), 4 listed in
  `reports/disagreements.json`; 315 ambiguous Wikidata items left out.
- Reviewed entries: `reviewed/continuations.json`, `episodes.json` (canon / filler / mixed / recap), `placements.json`.
  "High confidence"/"Verified" need two different citation sites.

### Sources decided (Dec 8)
| Source | Status | Notes |
|---|---|---|
| Wikidata | Connected via KB | CC0. Coverage measured by the refresh PR (`stats.json`) |
| MangaUpdates | Ids via Wikidata (KB); notes fetched by the app, opt-in | AUP: credit, spacing, caching. Text never republished |
| Dango community-mapping | Connected via KB | MIT; 22,996 works with one AniList id, 2,811 with volume boundaries (master YAML, Dec 6). Data is community-contributed; titles snapshot not used |
| TVmaze | Connected (app) | CC BY-SA 4.0 |
| AniBridge mappings | **Permission requested** | Repo is MIT, but releases merge upstream data under other terms: Anime-Lists/anime-lists has **no licence file**, the anime-offline-database fork is AGPL/ODbL-style, TVDB/MAL API metadata have their own terms. MIT on the repo can't relicense those. Draft below |
| Kitsu extra data | Off until reuse terms are confirmed | Kitsu tracking unchanged |
| AniDB | Not connected | Free HTTP API needs a registered client, ~1 request / 2 s, flood bans, **non-commercial**; not suited to an app used by many people. Registration would bind MugiVerse to non-commercial use → not recommended |
| Jikan, WDTALO / AfterTheAnime / Kitanime | Not connected | scraping / no data licence (reviewers may read them; entries need their own citations) |

### Draft — AniBridge permission request (to send from your GitHub account as an issue on anibridge/anibridge-mappings)
> Hi! I maintain MugiVerse, a free Android app that helps people continue stories across anime, manga and novels.
> We'd like to use the episode-range mappings from your releases (`mappings.min.json`) to match AniList entries to
> TMDB/TVDB seasons on the user's phone, with attribution to AniBridge in the app and in our public knowledge base.
> The repository is MIT-licensed; could you confirm that the published mappings may be reused and redistributed under
> MIT, and whether any upstream source (for example Anime-Lists/anime-lists, the anime-offline-database fork, or
> TVDB-derived metadata) requires different terms or should be excluded? We'd only use the mapping ranges, not
> provenance data, and we're happy to send corrections upstream. Thank you!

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
| `androidApp/build.gradle.kts` | `com.google.mlkit:genai-summarization:1.0.0-beta1` (optional on-device AI) |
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
- **Reading Assistant** (assigned Dec 8): plan sent, waiting for approval. Coordination with the main Claude:
  the Library-header Assistant tile should call the Read-side entry point (to be added) — no header changes from me.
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
