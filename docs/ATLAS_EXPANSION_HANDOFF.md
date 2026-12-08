# Atlas Expansion — handoff (second developer, Dec 8 2026)

> ## 🔒 BRANCH LOCK — third Claude is working on `feature/atlas-expansion` (both repos)
> Claimed Dec 8 2026, 11:10 EST, from app commit `5f44122` / tsundoku `0f48fcdc1`.
> **Second Claude: do not push to either `feature/atlas-expansion` branch while this lock is here.**
> Check `git log origin/feature/atlas-expansion` and this box first; when the third Claude stops it replaces this box
> with "UNLOCKED" and a summary at the bottom of this file.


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


---

# CONTINUE HERE (third Claude) — state at 11:10 Dec 8

**Rules still in force:** work only on `feature/atlas-expansion` (both repos) in the worktrees below; never touch
`read-mode` / `nuvio-embed` or the main Claude's redesign; separate commits per feature; no merge, no APK publish,
`mugiverse-kb` stays private until the owner approves; no cloud AI / telemetry / paid services; Secret Library never
read; never fabricate data; avoid repeated long emulator runs. Read the sections above first.

## Where things are
| | Repo / branch | Worktree (this session's container) | Latest commit |
|---|---|---|---|
| App | fenrirfen-cell/Mugiverse `feature/atlas-expansion` (base `50f973ba` on `read-mode`) | `/home/claude/atlas-wt` | this commit (see `git log -1`) |
| Read side | fenrirfen-cell/tsundoku1.0.0 `feature/atlas-expansion` (base `cc4da0b37` on `nuvio-embed`) | `/home/claude/atlas-wt-tsundoku` | `0f48fcdc1` (app's `tsundoku` gitlink points here) |
| Knowledge Base | fenrirfen-cell/mugiverse-kb `main` (PRIVATE) | `/home/claude/kb-clean` | `c002abf` (+ PR #1 branch `add-types-shard`) |
| Old KB | fenrirfen-cell/mugiverse-knowledge — **do not use or delete** (personal email in history, MangaUpdates text in its PR #1) | — | — |

A fresh container won't have these worktrees: clone the branches above. After changing tsundoku, push it and update
the app's gitlink: `git update-index --cacheinfo 160000,<tsundoku sha>,tsundoku` + commit (the build checks out the
pinned submodule commit).

**Build/test status:** build `48098249967` (KB rename + MangaUpdates opt-in) was running at hand-off — check it with
`gh run view 48098249967 -R fenrirfen-cell/Mugiverse`. Previous build `48078421487` passed fully. Screenshot run
`48086147720` (only=atlasx) was still running; run 1 passed Media DNA, Alerts→Radar, Calendar→Radar on phone +
tablet; fold cover/inner emulators stop at launch (known). Robolectric "MavenArtifactFetcher" failures are a
download flake → rerun.
Build: `gh workflow run fenrir-build.yml -R fenrirfen-cell/Mugiverse --ref feature/atlas-expansion -f force=true -f beta=true -f publish=false`.

## Done (all seven features + Story Intelligence) — see "The seven features" above
Universe Explorer, Story Bridge, Catch-Up Planner, Smart Rediscovery (Cinema + Library), Story Memory, Media DNA,
Release Radar; Story Intelligence Engine; KB client with integrity/rollback/last-known-good; on-device AI recaps
(optional, off); MangaUpdates notes opt-in (off by default; per-title request explained on screen).

## Knowledge Base — owner actions and open items
- **PR #1 `add-types-shard`** (awaiting owner review): `types.json` = AniList id → manga/manhwa/manhua/novel/oneshot
  (22,996 works, Dango MIT). Not merged by us. After merge the app can read `types.json` (add to `shapeOk` as object).
- Owner must: enable *Settings → Actions → General → Allow GitHub Actions to create and approve pull requests*
  (the workflow never approves); after going public add a `main` rule requiring PR + Code Owner review.
- Licences: Wikidata CC0; Dango MIT (full text in `LICENSES/`); MangaUpdates **not redistributable** → never commit
  its text; AniBridge awaiting permission (draft above); Kitsu extra data off; AniDB not connected.
- Clients: Cinema `KnowledgeBase.kt` (keys `kb2_*`), Library `MugiKnowledge` in `MugiAtlasPlus.kt` (prefs/dir
  `mugi_kb2`). Both fall back to "unknown" while the repo is private.

## NOT DONE — Reading Assistant (approved Dec 8, not started)
Owner decisions: plan approved; types file via PR (done, #1); **voice input yes**; MangaUpdates stays off.

**Findings:** Cinema Assistant = `composeApp/.../assistant/` (`AssistantCommandParser` rule-based, `AssistantResolver`,
`AssistantController` state, `AssistantUi` sheet; header tile in `MugiShell.kt` ~l.549 calls
`AssistantController.show()`). The Library (tsundoku module) can't call composeApp code; cross-side calls go through
hooks (`EmbeddedHost.openWatchTitle`, `AtlasXHooks.findInLibrary` = intent `eu.kanade.tachiyomi.SEARCH`).
Voice in Cinema: `MainActivity.kt` (composeApp androidMain ~l.145) launches the system
`RecognizerIntent.ACTION_RECOGNIZE_SPEECH`; the app holds no RECORD_AUDIO permission — the phone's speech service
handles the microphone and its permission. That service may be online (Google/Samsung) unless offline language packs
are installed. For the Library, reuse the same intent and add `EXTRA_PREFER_OFFLINE = true`; tell the owner it's the
phone's recognizer (local when offline packs exist, otherwise the phone vendor's service) — no new cloud processing.

**Build it in tsundoku** (`app/src/main/java/eu/kanade/presentation/more/MugiReadingAssistant.kt`):
1. `object MugiReadingAssistant { fun open(context, query: String? = null) }` + a Compose panel (chat bubbles, chips,
   text field, mic) in Modern glass (ice blue `0xFF7DD3FC`, smoked glass like `PlusPageFrame`) and Voyage (use the
   existing Voyage palette in `MugiReadClearWater.kt`). Same capabilities in both.
2. Rule parser `ReadingCommandParser` (pure, unit-tested) for: find "find/search X", type filters (manga, manhwa,
   manhua, webtoon, novel — `types.json` + book genre tags "Webtoon"/"Long Strip" as fallback); resume
   ("continue", "resume X", "next chapter of X", "what has new chapters"); recommend ("what should I read");
   related/adaptations ("sequels to X", "related to X", "anime of X"); tools ("atlas", "bridge X", "recap X", "plan X").
3. Resolver uses only local data: `GetLibraryManga` filtered by `Vault.isPrivate` (also filter history), next unread
   chapter like `MugiContinueReading.kt` (`ReaderActivity.newIntent`), `readRediscover()`, Reading Atlas cached
   relations (`mugi_reading_atlas` prefs `v2m<id>` — no new fetch), genre frequency of non-private books for ranking.
   Source search only when asked → `GlobalSearchScreen(query)`. Story tools → existing `ReadingAtlasActions` pages
   (Memory is already spoiler-gated by read progress). No synopses past progress.
4. Context: watching requests in Library → reply with "Watch in Cinema" button using `EmbeddedHost.openWatchTitle`
   (switch only on tap). Cinema side: in `AssistantController.submit`, detect reading intents (read/chapter/manga…)
   and answer with "Open in Library" → `AtlasXHooks.findInLibrary`-style intent carrying the query to
   `MugiReadingAssistant.open`. Conversation in memory only.
5. Entry point for the main Claude: his Library-header Assistant tile should call `MugiReadingAssistant.open(context)`.
   Leave him a note here; don't edit his header. Until then, add an "Ask" chip on Reading Atlas.
6. Automatic sorting (owner approved): `MugiSmartSorter.kt` may use `types.json` only for books without a
   user-set category; never change user categories; read the shard lazily (already cached) so loading isn't slowed.
7. Tests: parser + recommendation unit tests (like `ReadRediscoverTest`); one build; one screenshot pass at the end.

When done, update this file and tell the owner. Do not merge or publish.
