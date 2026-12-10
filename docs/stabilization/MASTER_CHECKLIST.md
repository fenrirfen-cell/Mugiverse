# Atlas stabilization pass — master checklist (Claude 4, from Dec 10 12:32)

Spec: owner's "Mandatory Atlas Stabilization and Quality Pass" + recordings 35200.mp4 / 35201.mp4 (reviewed frame by
frame, 3-second contact sheets + 0.5 s around key moments). Branches: app + tsundoku `feature/chapter-ending`
(on Claude 1's reviewed `integrate/atlas`). Nothing merged to read-mode, nothing released.

Status words: CODE (implemented) · UNIT (automated test) · CI (combined build + all tests green) · EMU (emulator
checked) · DEVICE (owner's phone). Only what is marked is claimed.

| # | Item | Status |
|---|---|---|
| 1 | ANR — SpongeBob Story Memory | CODE+UNIT+CI |
| 2 | Compass returns to Cinema | CODE+CI |
| 3 | Back loses place (Atlas, expansion pages, Library→Cinema) | CODE+UNIT+CI |
| 3b | Scroll glitch at page top (Cinema header) | NOT STARTED — needs device recording of the glitch alone |
| 4 | Reading Atlas Discovery cold load | CODE+CI (partial results per batch) |
| 5 | App-wide performance measurements | NOT STARTED (needs device/emulator profiling) |
| 6 | Beyblade order — general reference-order engine | CODE+UNIT (hybrid shipped + KB `orders.json`; KB PR #7 awaits owner) |
| 7 | Complete Franchise redesign | CODE+UNIT (seasons under series, orderings, counts) — visual check pending |
| 8 | Universe Explorer / Story Paths | CODE+UNIT (membership vs sequel labels, kept zoom, reviewed marks) |
| 9 | Story Memory characters | CODE+UNIT (all categories: TMDB regulars of met seasons, episode/movie casts, Played by; anime via AniList) |
| 10 | Recaps follow verified history | CODE+UNIT (TV and anime: watched episodes only; a single tracker progress mark counts as 1..N) |
| 11 | Progress / planner numbering | CODE+UNIT+CI (real S/E numbers, gaps, no date with unknown lengths, entries vs episodes) |
| 12 | Discovery / From Page to Screen | CODE+UNIT (uncrowded cards, one work once, kinds alternate) |
| 13 | Reading Story Paths | CODE (book counted in its main story, cover art, searchable picker, kept selection/scroll) — Confirm/Fix wording not yet |
| 14 | Adaptation / source search by every title | CODE+UNIT (MugiTitleQueries + Find-this-work screen) |
| 15 | Story Detective / Expedition | CODE+UNIT (MangaUpdates title search as evidence; genre-only results dropped, clue prompts) — combined benchmark NOT run (needs network device run) |
| 16 | Companion for previously read chapters | CODE+UNIT (backfill: read chapters only, offline first, source on request, pause/resume/cancel/retry; OCR not available) |
| 17 | Visual pass | NOT STARTED |
| 18 | Chapter ending (Phase 6) | CODE+UNIT+CI (earlier batches) — label fit fix CODE |

## 1. ANR — SpongeBob Story Memory
- Repro: Cinema → SpongeBob (22 episodes watched, furthest S17 E16) → Story Memory → "isn't responding" (35200 @ ~1:51).
- Root cause (code): `CharacterGallery` built the credit list in `remember(d)` ON THE MAIN THREAD over `d.within`,
  which held every episode up to S17 E16 (~640, not the 22 watched); each credit was compared with every name so far
  through `sameName` → `key()` with a regex (quadratic: thousands of credits × hundreds of names × regex). Also on the
  main thread: TMDB season JSON decoding in `StoryMemoryRepository.load` (17 seasons), KB shard parse + sha256
  (`ids.json` 1.2 MB), `isUnnamed` compiling a Regex per call.
- Same pattern found in: Universe Explorer, Complete Franchise, Story Bridge (+ its KB lookups), Planner-for-seed
  (all called repository code from Compose effects on Main).
- Fix: `AtlasWork.run` (Dispatchers.Default + 30 s timeout → screens show their error/retry) at every expansion load;
  `KnowledgeBase.shard` always on Default; credits built off-main in one pass (`firstCredits`, HashMap by normalised
  key); regexes precompiled; recaps/credits from watched episodes only (`watchedOnly`).
- Tests: `StoryMemoryStabilityTest` (660 episodes × 6 credits under 2 s and de-duplicated; gaps; specials).
- Limit: no trace from the device (no ANR file in the recording); cause identified by code inspection + the matching
  timing in the recording. Verify on device.

## 2. Compass
- Root causes: (a) Secret Library island: a TAP fell through to "switch to Cinema" (no Reading Atlas there) — only
  the swipe should switch; (b) regular Library: the Reading Atlas gate used `Vault.unlocked`, which is also true when
  the vault simply isn't protected → "Hide private books" toast instead of Atlas for unprotected users.
- Fix: tap never switches mode (message: swipe to switch); gate = private books actually on screen
  (`currentView().secret`) or Read locked. Swipe and Silent Reveal hold untouched; locks still apply.
- Tests: none automated (UI gesture) — EMU/DEVICE pending.

## 3. Back navigation
- Root causes: (a) `AtlasScreen` is a dialog; opening a title called `onDismiss()` → Back from details landed on
  Cinema Home with Atlas closed and its tab/filters/scroll lost; (b) expansion pages used ONE slot (no stack):
  Universe → Story Memory → Back → nothing; (c) pages opened a title by closing themselves; (d) Library → "Watch the
  adaptation"/Franchise/Radar → Back left you on Cinema Home (35201 @ ~1:24: failed adaptation page → Back → Cinema).
- Fix: `AtlasNav.putAwayForDetails()` hides Atlas + expansion pages and `onTabsOnTop()` (observes the nav back stack
  in MainAppContent) restores them; `AtlasViewState` keeps tab, category, Story Paths choices, expanded card, scroll
  per tab (reset on profile change); `AtlasXNav` is a stack (`AtlasXStack`, tested) with a Library return ticket
  (back to ReadActivity via `openReadFromCurrentActivity`, so Library locks still apply); `AtlasKept` keeps each
  page's scroll/view (bounded 48).
- Tests: `AtlasXStackTest`. Fold/rotation/system Back: EMU/DEVICE pending.

## 4. Discovery
- Already cache-first; slow case = cold start: the screen waited for ALL AniList batches (25 books each, ~2.2 s
  pacing) before showing anything. Fix: `MugiDiscovery.refresh(onPartial)` emits after each batch (creators only in
  the final pass); the model shows partial results when nothing was cached.
- Not done: per-section independent loading/retry, measurements (cold/warm/refresh).

## 6. Beyblade
- The owner's link was NOT in project history/handoffs before today (searched git log + docs). Now saved:
  `docs/stabilization/beyblade_reference.json` (22 entries, 4 generations, IMDb ids). It is a user-made IMDb list →
  must be labelled Community, not verified. IMDb mis-types several entries as "Video Game" → match by id/title.

## 9–11 (done parts)
- Haikyuu: MAIN characters of seasons you've started count as met (`mainCastMet`), started seasons tracked
  (`startedEntries`), finished entries up to 8; groups ("Karasuno Girls' Volleyball Club") filtered (`isGroup`).
- Beyblade: TMDB-opened anime → AniList entry via the KB's exact TMDB id link (never by title) → AniList cast.
- Planner: tasks show real numbers ("S1 E31–E32"), gaps split tasks, no catch-up date while lengths are unknown;
  Atlas card says "entries finished", not "completed" (episodes are a different measure).
- Tests: `CatchUpNumbersTest`, `StoryMemoryStabilityTest`.

## Builds
- Run 48608140573 (batch 1, publish=false): composeApp 2303 tests / 0 failures (16 new), tsundoku 861 / 0 failures.
  APK artifact `MugiVerse-apk` on that run. Not released.


## 6. Reference orders (Beyblade) — engine
- Owner's rule: hybrid; bundle the approved order offline, maintain it in the KB, keep community order apart from
  release / story order, all 22 entries, a general engine (no Beyblade-only code).
- `ReferenceOrders.kt`: validated model (numbering 1..N, ids, kind community|verified, generations, no duplicate IMDb
  id); shipped copy (`BUNDLED`, all 22 works from `docs/stabilization/beyblade_reference.json`); KB `orders.json`
  replaces an order with the same id when valid and its revision is not older.
- Matching by ids only: stated AniList/TMDB ids, KB id map (IMDb → AniList), TMDB `find` by IMDb id (one-to-one answers
  only, cached 30 days, only for franchises the order already touches through stated ids). Works that can't be
  matched stay listed as "not found in this franchise".
- `AtlasTrack.reference` + `outlineKeys`: shown under Story Paths → Community orders with the source and
  "community, user-made · separate from release and story order"; matched works open their details. Never used by
  `path()` (story/main/complete) or progress.
- KB: `fenrirfen-cell/mugiverse-kb` PR #7 (`reviewed/orders.json`, `tools/reference_orders.py` validator, index v19,
  no other shard changed). **Not merged — owner approval needed.** The app works offline without it.
- Tests: `ReferenceOrderTest` (22 works in order, generations, labelled community, story/release unaffected, id-only
  matching, no double match, KB override rules, TMDB find parsing).
- Limit: only 4 of 22 works carry stated ids offline; the rest resolve at runtime through TMDB find (needs a TMDB key).

## 7. Complete Franchise
- Root cause of "seasons as optional side stories": TMDB shows link seasons with SEASON (+ "TMDB season order" SEQUEL);
  the main-line walk stops at the fork, and `roleOf` fell through to EXTRA for SEASON. Now `Role.SEASON`, `parentKey`.
- AniList TV entries the KB maps to one TMDB show are grouped under the earliest (season 1); side stories never folded.
- Orderings: Story (numbered, seasons under series), Release (by year), Watch guide (numbered main, optional extras
  after their part), Generations (Wikidata, per-group progress), Related (movies/specials/recaps/spin-offs/alternates/
  adaptations/members/your grouping). Scrolling chip row instead of a 5-way segmented bar (overlap fixed).
- Counts: series container not counted on top of its seasons (`watchedCount`, `countShows`).
- Tests: `FranchiseViewsTest` (+3).

## 8. Universe Explorer
- "Sequel" between TMDB seasons came from TMDB's season numbering links; labels now "Next/Previous season", "Part of
  series", "Season". Zoom/pan kept per page+focus (AtlasKept). ✓ on KB-reviewed links; source in a11y labels.
- Tests: `UniverseLabelsTest`.

## 9. Characters — every Cinema category
- Regular TV / Western animation / Asian dramas (TMDB TV): regulars from season `aggregate_credits` for seasons that
  count as met (finished, or before the season you're in); the current season only episode by episode (episode
  credits of watched episodes, ≤ 40 lookups, cached 30 days); guests of watched episodes. Movies: cast of watched
  movies (`movie/{id}/credits`). Anime: AniList as before (+ TMDB→AniList link).
- Character vs actor: the character is the card; the actor only as "Played by"; no actor photo is used (letter
  placeholder). Self/host/guest/extras/groups dropped.
- Tests: `CastMetTest`.

## 13. Reading Story Paths
- "Main Story · 0": `mainAndExtras` lists only *other* works; the book itself is now shown (and counted) between its
  prequels and sequels. Chain cards use covers. Picker: search + All/Novels/Manga & comics, recently read first.
- Kept place: `Atlas2Model.shared()` keeps one model per profile for the app's run (selection, `pathsList` scroll);
  the Library list reloads on each visit.

## 14. Finding a catalog work in your sources
- Root cause: "Find in Library" with an AniList id fell back to a global search with one (usually long English)
  title. Now `MugiFindWorkScreen` lists the work's own names from AniList (English, romanized, original, alternates)
  plus shortened long titles; each runs the source search. Results are labelled unverified. Tests: `MugiTitleQueriesTest`.
- Limits: plugin results are not ranked by us (Mihon's global search); verification happens on the work's page.

## 16. Companion for books already being read
- Root cause: Companion only processed text while you read with it on; 84 read chapters gave nothing.
- `MugiCompanionBackfill`: chapters marked read (and the read part of a started one) — never "everything below the
  latest"; downloaded / local novels first, offline; the book's own source only when asked; skips processed chapters;
  progress, pause/resume, cancel, retry failed; stops on profile switch / Secret Library / incognito. Turning
  Companion on for a book with read chapters starts the offline pass. First/last meeting now order-independent.
- Image books (manga/manhwa/manhua/webtoons): no OCR in this build → reported, not processed.
- Picker: searchable, Novels/All, recently read first. Tests: `MugiCompanionBackfillTest`.
