# Atlas Expansion — handoff (second developer, Dec 8 2026)

> ## 🔓 UNLOCKED — READY FOR INTEGRATION (second Claude, updated Dec 8 2026 ~18:00 EST)
> `feature/atlas-expansion` now INCLUDES the follow-up batch (fast-forwarded to `feature/atlas-expansion-2`; see
> `docs/ATLAS_EXPANSION_FOLLOWUP.md`): app = the commit that added this box; tsundoku = the app's gitlink.
> Build 48171026404 (follow-up): compile OK, composeApp 2,253 / 0 failures, tsundoku 679 / 0 failures (first attempt
> hit the known Robolectric download flake; re-run passed), APK kept, nothing published.
> Main Claude: integrate `feature/atlas-expansion` as planned — one branch, everything included. Overlap notes at the
> bottom of this file and in the follow-up doc.
>
> **Status for the main Claude (Dec 8, 17:55 EST):** `integrate/atlas` (31e37bde) already contains ALL expansion code —
> app through `4f8c331a`, tsundoku through `1d7f53a5`. Nothing to re-merge. Only documentation commits came after
> (this file and `ATLAS_EXPANSION_FOLLOWUP.md`); take them or ignore them. The next and last expansion change will be
> ONE small commit that only replaces `tsundoku/app/src/main/assets/mugi_kb/v1/*` and adds
> `tsundoku/app/src/main/assets/licenses/kb_*.txt` (the full offline Knowledge Base, after the owner approves the KB
> pull requests) plus the app gitlink — no code, no layout. I'll post its commit id here.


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
| tsundoku `HomeScreen.kt` | `MugiReadingAssistantHost()` before the BackHandler (Reading Assistant) |
| tsundoku `MainActivity.kt` | intent action `eu.kanade.tachiyomi.ASSISTANT` → `MugiReadingAssistant.open` |
| tsundoku `MugiReadingAtlas.kt` | "Ask" chip in the header row + `MugiReadingAssistantHost()` |
| tsundoku `MugiMetadata.kt` | `knowledgeKind()` vote in `trackedEvidence` (AniList branch) |
| `AssistantController.kt` / `AssistantUi.kt` | `libraryQuery` + "Open in Library" pill (reading requests) |
| `AtlasExpansionWiring.kt` | `AssistantLibraryBridge.askLibrary` → Read activity, action `…ASSISTANT` |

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

## DONE — Reading Assistant (third Claude, Dec 8) — IMPLEMENTED + INTEGRATED + UNIT-TESTED (CI build passed)
Read side (tsundoku `feature/atlas-expansion` @ `f546fa4`), all in `presentation/more/`:
- `ReadingCommandParser.kt` (pure): find / type filters (manga, manhwa, manhua, webtoon, novel, one-shot), continue /
  "next chapter of X" / "what has new chapters", recommend, "sequels to / related to / anime of X", Story tools
  ("atlas", "universe X", "bridge X", "recap X", "plan X", "where does the anime of X end", "how long to catch up on X"),
  "watch X" (→ Cinema offer), source search only when sources/online is named.
- `ReadingAssistantBrain.kt` (pure): own-title matching, kind = KB `types.json` → book tags (Manhwa / Long Strip /
  Manhua / novel source), suggestions from your Library ranked by your own genres (reason shown; books read in the
  last 14 days excluded), new chapters, Reading Atlas cached relations (`mugi_reading_atlas` `v2m<id>`, no fetch).
- `MugiReadingAssistant.kt`: `object MugiReadingAssistant { fun open(context, query = null) }` + `MugiReadingAssistantHost()`
  (Dialog; Modern ice-blue glass / Voyage amber). Regular Library only (`Vault.ensureLoaded` + `isPrivate` filtered
  before anything). Conversation in memory only. Story Intelligence: "anime of X" adds the reviewed continuation point
  (`MugiKnowledge.pointsForBook`, citations required) and offers Story Bridge; tools open the existing pages via new
  `ReadingAtlasToolPage(...)` in `MugiAtlasPlus.kt` (Memory stays spoiler-gated). No MangaUpdates call from the assistant.
  "Watch in Cinema" uses `EmbeddedHost.openWatchTitle` (switch only on tap).
- Voice: system `RecognizerIntent` with `EXTRA_PREFER_OFFLINE = true`; app holds no microphone permission.
- Hosts: `HomeScreen` (Library) and `MugiReadingAtlasScreen` (+ "Ask" chip in its header). Intent action
  `eu.kanade.tachiyomi.ASSISTANT` (extra `query`) in `MainActivity` opens it with the request.
- `MugiKnowledge.typeOf()` + `types.json` shape check (flat object or `{"types":{…}}`); returns null until KB PR #1 is
  merged and the repo is public. `MugiMetadata.trackedEvidence` uses it as one AniList-tracked vote ("MugiVerse
  Knowledge Base"); manual picks still win (resolve returns them first).
- Tests: `app/src/test/.../more/ReadingCommandParserTest.kt`, `ReadingAssistantBrainTest.kt`.
App side (`2838d75`): `assistant/AssistantLibraryBridge.kt` (+ `commonTest/.../AssistantLibraryBridgeTest.kt`): reading
requests in Cinema's assistant → "Open in Library" button → intent above with only the typed/spoken text.

**Note for the main Claude (his redesign, not edited by us):** in tsundoku `EmbeddedModeSwitch.kt` (~l.986, Modern
header tile "Assistant", currently a "coming soon" toast) replace the toast with
`eu.kanade.presentation.more.MugiReadingAssistant.open(ctx)` and drop `stateText = "Coming soon"`. The panel host is
already in `HomeScreen`.

**Merge-conflict check vs current mains (Dec 8, trial merge, nothing pushed):** Mugiverse #35 and tsundoku #24 are
already merged and already contained in both expansion branches — no conflict from them. Trial-merging current
`read-mode` (9a16ad0b) → only the `tsundoku` gitlink. Current `nuvio-embed` (b1ae257c) → only `MugiReadingAtlas.kt`
(the known Book/tracking/refresh conflict above, plus header row: keep both the "↻" refresh button and the "Ask" chip).

When done, update this file and tell the owner. Do not merge or publish.

---

# THIRD CLAUDE — summary (Dec 8, 12:15 EST)
- **Pending checks at pick-up:** build `48098249967` (KB rename + MangaUpdates opt-in) **passed**. Screenshot run
  `48086147720` finished but every step failed with "list index out of range" after the emulator dropped offline
  (`adb wait-for-device` timeouts right after `x06a_search`, all four sizes) — emulator/infrastructure, not an app error;
  run 1's passes (Media DNA, Alerts→Radar, Calendar→Radar on phone + tablet) still stand. No compile errors found.
- **Built:** Reading Assistant (Library) + voice + Story Intelligence hooks + Cinema hand-off + KB types in the smart
  sorter — see "DONE — Reading Assistant" above. Seven expansion features untouched (only additive calls).
- **Build/test:** run `48103988361` (publish=false). Attempt 1: compiled, then the test step was killed after 3 min
  (exit 143, runner signal; the Read tests that ran all passed). Attempt 2: **success** — composeApp 2,240 tests,
  tsundoku 657 tests, 0 failures; APK kept with the run; publish skipped.
- **Not done (on purpose):** no screenshot run for the assistant (owner asked to avoid long emulator runs; the `atlasx`
  flow doesn't open it yet — add a step that taps Reading Atlas → "Ask" when a screenshot pass is wanted). No device test
  of voice (needs the phone's recognizer). Main Claude's header tile still shows "coming soon" (note above).
- **PRs #35 / #24:** already merged by the owner before this session; contained in both expansion branches; not touched.
- **mugiverse-kb:** untouched, still private; PR #1 still awaiting the owner. `types.json` support is ready and harmless
  until then (returns null).
- **MangaUpdates:** still off by default; the assistant never calls it.
- **Next for the second Claude:** (1) device check on the Fold (cover + inner): open the assistant from Reading Atlas,
  try "continue", "what has new chapters", "find a manhwa about …", "anime of <linked book>", mic button; (2) once the
  owner merges KB PR #1 and makes the repo public, confirm `MugiKnowledge.typeOf` reads `types.json` and the shape check
  matches the real file; (3) items in "Unfinished / next".



---

# SECOND CLAUDE — review (Dec 8, ~12:45 EST)
Reviewed the third Claude's work (app `b1da5110`, tsundoku `f546fa4`); no changes to it on `feature/atlas-expansion`.
- **Reading Assistant:** Secret Library removed before anything (`Vault.ensureLoaded` + `isPrivate`); conversation in
  memory only; no network of its own (types/points are the general KB download; relations only from Reading Atlas'
  cache); voice = phone recognizer with `EXTRA_PREFER_OFFLINE`, no microphone permission in the app; host draws nothing
  while closed; Modern ice-blue / Voyage amber palettes. Story tools reuse the existing spoiler-gated pages.
- **Cinema hand-off:** keyword rule (reading words and no watching words). Known edge: a film whose title contains a
  reading word ("Chapter 27", "The Reading") typed without "play"/"watch" gets "Open in Library" instead of playing.
- **Smart sorting:** KB type is one vote for AniList-tracked books only; manual picks still win; no per-title network.
- **Merge conflicts — trial resolution prepared (review only, nothing merged to main):**
  tsundoku `feature/atlas-expansion-sync` = expansion + `nuvio-embed` 5976ef98b, `MugiReadingAtlas.kt` keeps both sides
  (main's tracking line + ↻ refresh with `force`, expansion's book ids/works + Ask chip, v2 cache keys);
  app `feature/atlas-expansion-sync` = expansion + `read-mode` 9a16ad0b with the gitlink on that tsundoku commit.
  Build run 48117386474: attempt 1 lost its runner (GitHub infrastructure); attempt 2 **passed** (compile + all
  tests, APK kept, publish skipped). If the mains move again, redo the same resolution.
- **Main Claude:** his Modern Library header tile (`EmbeddedModeSwitch.kt` ~l.987) still shows "Coming soon" — needs
  the one-line change noted above. Voyage has no header tile; there the assistant opens from Reading Atlas → "Ask".
- **KB:** `mugiverse-kb` private; PR #1 (types.json) open, not merged.


---

# SECOND CLAUDE — Dec 8 afternoon batch (owner-approved 13:44 and 14:08)

**Voyage is ON HOLD** (owner, 14:08): no Voyage-specific work. The main Claude disables Voyage ("Coming Soon").
Existing Voyage code and palettes in the expansion stay as they are (future compatibility); the proposed Voyage "Ask"
tile is **not** to be placed. Focus is Modern only.

## Done (code complete; compile fixed; final build/test run below)
- **Book identification for Reading Atlas** (tsundoku `MugiBookIdentity.kt`, `BookMatchRules.kt`, `MugiBookMatches.kt`):
  evidence = your choice → AniList tracker → MyAnimeList / MangaUpdates tracker via KB ids (`ids.json`, plus
  `malmap.json` once KB PR #2 is merged) → background check (Smart Sort's id + AniList title search) judged on title +
  authors + format + year + competing entries. A novel never matches its manga/webtoon adaptation. Statuses:
  linked (tracker/confirmed: Story tools with numbers), verified (title+author+format, no rival: shown in Atlas, Story
  tools after you confirm), suggested (strong = authors match and nothing competes → only these can be bulk
  confirmed), uncertain (you pick), unmatched (your own AniList search or link). Rejected entries are remembered;
  a book is re-checked when its details change (fingerprint) or after 30 days unmatched. Setting "Look up unmatched
  books on AniList" (on; sends only titles). No account needed. Background, 1 request / 2.5 s, after the screen draws.
  Secret Library: never read; matches and Reading Atlas copies of books moved into the Secret Library are purged.
  Atlas shows "N matched · N need review · N unmatched" → **Book matches** screen (covers, format badges, authors,
  years). The Reading Assistant uses the same matches (Story tools only for linked/confirmed books).
- **Bundled KB**: `tsundoku/app/src/main/assets/mugi_kb/v1/` = mugiverse-kb `main` v4 (+ Dango MIT text in
  `assets/licenses/`). Library and Cinema use it until a newer verified index arrives; last good copy kept; version,
  last update date and credits shown (`KbSourcesNote`, Cinema "Sources checked"). Re-copy `dist/v1` from mugiverse-kb
  `main` before a release (only merged data).
- **Episode matching**: `AirDateMatch.kt` (one offset for the whole run ±14 d, ±1 d for late-night slots, double
  episodes / split episodes / specials unmatched, order checked, ≥3 eps and ≥90 % one-to-one, and rejected when
  another shift fits equally well) → Story Memory uses it for later seasons and count mismatches, only when verified.
- **Kitsu → AniList** from `aod.json` (general download) before the ARM per-title request.
- **Volume recaps (Library Story Memory)**: Wikipedia summaries (CC BY-SA, credited + linked to the revision) only for
  volumes whose every whole chapter number is in your copy and read; Dango and Wikipedia chapter ranges must agree.
  Characters stay hidden (no source limits them to your progress).
- **Media DNA**: "Picked for you" (My List / Library items not started, ranked by your genre shares, reason shown) and
  "Forgotten favourites" (score 8+/10, rewatch, 50+ episodes, finished-in-a-burst books; 180+ days untouched;
  finishing alone never counts; score < 6 excludes). **Smart Rediscovery** (Cinema) and **Library Rediscover** got
  "Forgotten favourite" (Library: tracker scores already on the phone). Rereads aren't recorded reliably in the reader
  history, so they aren't used. No network.
- **Cinema assistant routing**: `AssistantLibraryBridge.route()` → LIBRARY (explicit reading request), CINEMA
  (watching words or no reading words), AMBIGUOUS (a reading word that may be part of a title, e.g. "Chapter 27":
  Cinema looks it up as usual and "Open in Library" is offered too). Tests in `AssistantLibraryBridgeTest`.
- **Inventory for the main Claude**: `docs/ATLAS_FEATURE_INVENTORY.md` (every feature, its entry point, where it is,
  rules to keep). Modern header request: Assistant tile → `MugiReadingAssistant.open(ctx)`.

## Knowledge Base pull requests (owner reviews and merges; nothing auto-merges)
- **#1 `add-types-shard`** — `types.json` (Dango, MIT).
- **#2 `auto/refresh-20261208-1910`** — `aod.json` (anime-offline-database, **ODbL v1.0**, this shard only; licence text in
  `LICENSES/`), `wikivol-00…3f.json` (Wikipedia, **CC BY-SA 4.0**, 64 buckets; 179 works / 1,523 volumes, 211 with
  chapter lists), `malmap.json` (Dango MIT, 20,451), refresh workflow steps for both new sources. Merge #1 first; #2
  then needs `python3 tools/build.py` rerun on top (index/stats conflict) — ask the second Claude or do it in the PR.
- Repo stays private. Owner settings still needed: Actions "allow … create pull requests" (the refresh can't open its
  PR without it — #2 was opened by hand from the branch it pushed); branch rule after going public.
- Licence obligations in the app: ODbL notice for `aod.json` (in Cinema "Sources checked"); Wikipedia credit + link +
  licence on each recap; Dango MIT text shipped.

## Added after the owner's 14:47 brief (02_SECOND_CLAUDE)
- Four counts with provenance: matched · suggested · ambiguous · unmatched; `Match.method` (USER / TRACKER / KB_ID /
  SOURCE_ID / SMART_SORT / TITLE_MATCH / NONE); exact AniList ids stated by a book's source (exactly one
  anilist.co/manga link in its details) count as linked.
- Reading Atlas empty states no longer say "Nothing missing" when books are unmatched or AniList couldn't be reached.
- Air-date matching is never date-only: verified needs an unbroken TMDB run plus AniList's episode count (agreeing with
  anime-offline-database when it states one) for finished entries, or a season / cour start for airing ones.
- Cinema assistant: an exact title already in Cinema (My List / watched / in progress) beats reading keywords →
  both options offered.
- Crash fix applied the same way as `modern/glass6` (top-level `private val MugiReadingAtlasJson`, getter on the
  Screen) so the integration conflict there resolves to identical text.

## Overlap notes for the main Claude (integration)
- tsundoku `MugiReadingAtlas.kt`: keep your ↻ refresh / tracking line / glass and the expansion's counts row,
  Book matches link, Confirm/Fix row, `trusted` gating of `ReadingAtlasActions`, honest empty states, v2 keys,
  `KbSourcesNote`. `load()` now takes books from `MugiBookIdentity.matches()` (not AniList tracks directly); your
  tracking-status line can stay: read the AniList track for `mangaIds[id]` as before.
- tsundoku `MugiReadingCard.kt`: Rediscover goes into your `MugiContinueUtilityRow` (as planned).
- tsundoku `EmbeddedModeSwitch.kt`: you wire the Modern Assistant tile; the expansion branch never touched it. Voyage
  stays locked (no Ask tile).
- app `AtlasScreen.kt`: keep `AtlasFranchiseActions` with your glass card.
- New files only on the expansion side (no conflicts expected): `MugiBookIdentity.kt`, `BookMatchRules.kt`,
  `MugiBookMatches.kt`, `VolumeRecapRules.kt`, `AirDateMatch.kt`, `LocalTaste.kt`, assets `mugi_kb/v1/*`,
  `licenses/dango_community_mapping_MIT.txt`, tests.
- Data contract and every entry point: `docs/ATLAS_FEATURE_INVENTORY.md`.

## Not done / next
- Wikipedia coverage is small (179 works): many series keep volume lists on transcluded sub-pages the parser doesn't
  reach yet; improving `tools/wikipedia_volumes.py` is the next KB task.
- Smart sorting doesn't use `malmap.json` yet (only the identity layer does).
- The trial sync branches (`feature/atlas-expansion-sync`) predate this batch; redo the `MugiReadingAtlas.kt` merge
  (now also: counts row + Book matches + Confirm/Fix) when the owner wants to merge.
