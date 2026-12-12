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
| 7 | Complete Franchise redesign | CODE+UNIT+CI+EMU (hero, orderings, season under series, ✓ marks) — header counts Specials as a season (fix next) |
| 8 | Universe Explorer / Story Paths | CODE+UNIT+CI+EMU (opens from details; "Season"/"Specials" badges, "Seasons of this series") |
| 9 | Story Memory characters | CODE+UNIT (all categories; only FINISHED seasons count whole, skipped/partly watched seasons only by watched episodes; portraits from Wikidata/Commons, never actor photos) |
| 10 | Recaps follow verified history | CODE+UNIT (TV and anime: watched episodes only; a single tracker progress mark counts as 1..N) |
| 11 | Progress / planner numbering | CODE+UNIT+CI (real S/E numbers, gaps, no date with unknown lengths, entries vs episodes) |
| 12 | Discovery / From Page to Screen | CODE+UNIT (uncrowded cards, one work once, kinds alternate; load timings shown + logged) |
| 13 | Reading Story Paths | CODE (book in its main story, covers, searchable picker, kept place, clearer Confirm/Fix) |
| 14 | Adaptation / source search by every title | CODE+UNIT (MugiTitleQueries + Find-this-work screen) |
| 15 | Story Detective / Expedition | CODE+UNIT (MangaUpdates title search as evidence; genre-only results dropped, clue prompts) — combined benchmark NOT run (needs network device run) |
| 16 | Companion for previously read chapters | CODE+UNIT (novels: text; manga/manhwa/manhua/webtoons: optional on-device OCR of downloaded read chapters via ML Kit/Play services) — DEVICE check needed |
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


## Owner's clarifications (Dec 10, 14:38) and how they're handled
- "Seasons you've finished or passed": changed. Only seasons where every aired episode is in your viewing history count
  as met whole. A season you skipped or partly watched — earlier or current — counts only through the episodes your
  history confirms (episode credits). Anime recaps: per-episode history; when the history holds a single tracker
  progress mark N (a tracker count, not a guess), episodes 1..N — that is the tracker's own statement.
- Character portraits (TV / movies / Western animation / dramas): `CharacterPortraits` — Wikidata by exact TMDB id,
  fictional-character items only, P18 image on Commons, rejected when the same image is any human's image (actor
  photo). Investigation: TMDB has no character images; Fandom is not permitted; most live-action characters have no
  free image → letter placeholder stays (honest). Anime: AniList character images.
- Beyblade: three copies checked identical (docs reference, shipped `BUNDLED`, KB `reviewed/orders.json`): 22 works,
  same order and IMDb ids; regression test pins all 22. IMDb is now blocked in this environment, so the live list
  could not be re-read today; the copy was taken from it earlier in this session.
- Companion OCR: `MugiOcr` (ML Kit via Google Play services, on-device; models downloaded by Play services on first
  use). Optional per run ("Recognise text in read chapters"), downloaded chapters only, all-caps bubbles normalised,
  tall strips sliced. Licence note for the owner: ML Kit is Google's SDK under the ML Kit terms (no API key, no data
  sent); please confirm it's acceptable.
- Story Detective combined benchmark: `mugiverse-kb` probe-catalogs, `combined` provider ranked like detective2;
  run 48633393535 (results added below when finished).
- Discovery measurements: each load records first content / complete / scenario (cold, warm, refresh, offline) /
  book count, shown in the tab and logged as `MugiPerf`. Large-library numbers need the owner's Fold (139 books).

## 15. Combined-provider benchmark (measured: mugiverse-kb run 48633393535, Dec 10 evening)
Same dataset as the earlier run (131 works, 122 confirmed by a catalog; 9 Western web serials left out). "combined"
= ranked like Story Detective 2.0 after today's change (KB titles + MangaUpdates; plots via Wikipedia → AniList).

| Provider | Titles top-1 (all / manga / manhwa / manhua / LN / web) | Plot top-1 (all / manga / manhwa / manhua / LN / web) | median |
|---|---|---|---|
| KB title index | 55/92 · 19 · 14 · 2 · 18 · 2/12 | — | 126 ms |
| AniList | 75/92 · 18 · 15 · 17 · 17 · 8/12 | 0/91 | 2.2 s (pacing) |
| MangaUpdates | 87/92 · 19 · 19 · 20 · 18 · 11/12 | 0/91 | 415 ms |
| Wikipedia | 58/92 · 17 · 13 · 7 · 17 · 4/12 | 22/91 · 11 · 3 · 1 · 6 · 1/11 | 252 ms |
| **combined (v1)** | **88/92 · 20 · 20 · 19 · 19 · 10/12** | 11/91 · 5 · 2 · 1 · 2 · 1/11 | 542 ms titles / 5.4 s plots |

- Titles: combined is the best measured (88/92 top-1), up from the app's previous KB-only 55/92 — MangaUpdates is what
  closes manhua (2 → 19) and web novels (2 → 10).
- Plots: v1 searched Wikipedia with a keyword list and lost half of Wikipedia's own hits (11 vs 22). Fixed in app and
  benchmark (v2: the description itself, titles verified via MangaUpdates then AniList); v2 run 48641852610.
- Still weak: plot descriptions for manhwa / manhua / web novels (Wikipedia rarely covers them). Tavily / Exa remain
  unmeasured (no keys). Installed plugins can't be benchmarked on a runner.

### Plot-description benchmark, corrected (combined v2 run 48641852610, v3 run 48646566679)
| combined version | Plot top-1 (all / manga / manhwa / manhua / LN / web) | Titles top-1 | plot median / p95 |
|---|---|---|---|
| v1 keyword list | 11/91 · 5 · 2 · 1 · 2 · 1 | 88/92 | 5.4 s / 8.1 s |
| v2 description + format word, strict title check | 12/91 · 5 · 3 · 1 · 2 · 1 | 88/92 | 3.0 s / 14.1 s |
| **v3 description alone, same-title check (shipped)** | **20/91 · 10 · 3 · 1 · 5 · 1** | **88/92** | 3.2 s / 13.7 s |
- v3 reaches Wikipedia's own 22/91 while every answer is confirmed by a catalog (MangaUpdates or AniList), which the
  raw Wikipedia row doesn't require. Manhwa / manhua / web-novel plots stay weak (1–3/20): Wikipedia rarely describes
  them; a semantic provider (Tavily / Exa, owner's keys) is the remaining option. Slow plots (p95 ~14 s) come from
  checking up to 5 articles; the app shows candidates as they're confirmed.

## Owner's 15:58 requirements — status
- ML Kit approved (on-device only). OCR runs in the background, caches per chapter per profile, waits while you read
  (`MugiSourceHealth.busy`), pause / resume / cancel / retry; not-downloaded image chapters only on explicit "fetch";
  no Play services / models missing / offline → plain message; profile-isolated cache cleared with Companion data.
  CODE (+ pure tests); DEVICE check needed (models, speed on the Fold).
- Tracker progress: a single progress count N → episodes 1..N, labelled "from your tracker's progress count (not
  individually verified)"; per-episode history with gaps is never filled in. CODE+UNIT.
- Portrait placeholders: tinted card with initials and a faint figure, "no portrait available" for TalkBack. CODE+UNIT.
- KB PR #7 reviewed (comment on the PR): validator green, 22 works identical to the pinned reference. Awaits owner.
- Navigation together: emulator flow `navigation` step (fling to top, Back from Universe, rotation, compass tap).


## FINAL build for the owner's Fold (Dec 10 evening)
- **APK: build run 48668660497** (`feature/chapter-ending`, app + tsundoku eda… → head at that run), beta, publish=false,
  APK kept with the run. composeApp **2325 tests / 0 failures**, tsundoku **876 / 0 failures**.
- Emulator, atlasx flow on that APK (run 48672400212; screenshots on branch `mugi-screens-chapter-ending`, run 104):
  - PASS on phone, Fold cover, tablet: Story tools → Universe, Franchise (all 5 orderings), Story Memory open from a
    details page (they opened NOTHING before this build — bug found and fixed today: the expansion host only lived
    in the main tabs); Back from each returns to the details page (the next chip is found and opens each time).
  - PASS: Reading Atlas four tabs open; tab kept through rotation (phone, Fold cover, tablet); compass tap in the
    Library opens Reading Atlas, never Cinema (all four sizes).
  - Emulator limits: library empty (Reading Atlas shows empty states), no watch history (Story Memory empty state),
    no Play services models for OCR; the scripted "fling to top" ran in the Library, so the scroll fix is DEVICE-only.
  - Fold inner emulator: the details step didn't reach Story tools and rotation failed there (flow timing on that
    size; not reproduced on the other three) — check on the real Fold.
  - Reader flow (run 48654503507, previous APK, same reader code): all pass on phone / Fold cover / tablet; Fold inner
    failed LTR labels and edge taps in that run (earlier runs passed there) — check on the Fold.
- Known, small, not in this APK: Complete Franchise header counts Specials as a season ("2 seasons" for Season 1 +
  Specials); long page titles truncate on the Fold cover ("Complete Franchi…").
- Still needs the owner's device: OCR (models download), Discovery timings with 139 books, scroll-at-top, Companion
  backfill on real read chapters, portraits on a TV show with Wikidata images.

## Round 3 (Dec 11) — owner's 10 items
Build: **run 48756821965** (app ce1f62e+, tsundoku round 3), composeApp 2325 / 0 failures, tsundoku 876 / 0 failures.

1. **Fold inner failures — root causes (from the job logs and screenshots, not assumed):**
   - Details step: the typed query reached the field as "Friere" (last character lost by the emulator's input
     injection on that size); the app searched "Friere" and found nothing. The app's search field is plain local
     state (no async round-trip), so this isn't the app dropping input. Script now verifies the typed text and
     retypes.
   - Reading Atlas / rotation: the "Reading Atlas" settings row was at y 1757–1782 under the floating bottom bar
     (1752–1941); the tap hit the bar, Reading Atlas never opened and the "rotation" check ran on Settings. Script
     now only taps rows above the bar.
   - Reader LTR "Next · Chapter 3" + edge taps (Fold inner Dec 10, phone Dec 11): the book reopened in chapter 3 at
     2/3 after the previous mode's run; the ending correctly said "No next chapter available", and the ending page
     has no page number for the edge-tap check. Not an app bug. Script starts every mode in chapter 2.
   - Reader "Local source not found" (Fold inner run 105): the opening upward scroll began on the Spotlight row and
     opened the "Show on home" sheet over the Library tab. Script closes sheets and uses the tab.
2. Reading Atlas tab: already in saved state (rememberSaveable); now also kept in the per-profile model so a screen
   recreated by a window change reopens the same tab. Emulator rotation PASS on phone / Fold cover / tablet (Dec 10);
   folding/unfolding is not reproducible on the emulator (wm-size override) → DEVICE.
3. Fold inner chapter-ending labels / edge taps: see 1 — the app behaved correctly; re-checked in round 3 run.
4. Complete Franchise: `seasonCount` excludes specials and optional works (unit test).
5. Fold cover titles: expansion page titles shrink 24 → 17 sp to stay on one line before ellipsis; header layout
   otherwise unchanged.
6. Cinema scroll test: go_mode swiped the island left (stays in Library); Library swipes RIGHT to Cinema. Fixed; the
   test now asserts it's on the Cinema home first.
7. Isolated test data (emulator only): `MUGI_ONLY=populated` marks an anime (Frieren) and a Western-animation show
   (Avatar: The Last Airbender) watched, and adds a 5-chapter local novel ("Ember Road") with chapters 1–3 marked
   read; Companion is then turned on (offline backfill) and must show names from chapters 1–3 but not "Mira Coll"
   (first appears in chapter 4).
8. Navigation: populated flow checks Back from Story Memory / Universe / Franchise to the same details page, and a
   title opened inside Universe → Back → Universe, on all four sizes.
9. **Secret Library review (code):**
   - Reading Atlas / Companion lists: `loadLibrary` filters `Vault.isPrivate` before anything else.
   - Companion processing (`process`, viewport, backfill) refuses private books; backfill re-checks before every
     chapter and stops if the book becomes private.
   - New: moving books to the Secret Library cancels their Companion runs and deletes their OCR text immediately
     (`Vault.makePrivate` → `MugiCompanionBackfill.onMadePrivate`); `MugiOcr.cached/store` refuse private books.
   - OCR / pages never leave the phone (ML Kit on-device); the only network use is the book's own source when you
     press "fetch", like the reader. Discovery timings count regular-Library books only.
   - Cinema has no Secret Library; Wikidata portrait lookups send only the public TMDB id.
   - Not device-verified: needs a private book on the Fold (Companion picker must not list it).
10. **OCR:** cache per profile per chapter (re-runs skip recognised chapters; Clear and Secret Library delete it);
    pause / resume / cancel now take effect between pages; waits while you read or search and while battery saver
    is on; one chapter at a time; bitmaps decoded in slices and recycled per slice. Pure parts unit-tested (slicing,
    paragraphs, case). Real recognition speed, memory and battery → DEVICE (the emulator has no Play-services models).

### Round 3 — final results (Dec 11, afternoon)
**Final APK: build run 48812382042** (publish=false). composeApp 2328 tests / 0 failures; tsundoku 876 / 0 failures.
Emulator regression on that APK: runs 48816614365 (populated), 48816629214 (reader), 48816643531 (atlasx).
EMU = verified on the emulator at the listed sizes. DEVICE = still needs the owner's Fold / phone.

Bugs found by the populated tests and fixed in this round:
- Companion backfill on local novels said "no text in the chapter" for every chapter: the page text loads only on
  demand and the backfill never asked for it. Fixed (tsundoku). EMU: Ember Road → "Processed 3 of 3", Kael Ardyn /
  Seris Vale first recorded in chapter 1, Mira Coll (chapter 4) not shown — tablet and Fold cover, build 48802311452
  (no Companion code changed after that build).
- Settings: Open on start, Streaming services / Now streaming alerts and the Atlas switches (Rediscover shelf, Media
  DNA, On-device AI recaps) were written but never placed on any Settings screen. Now in Appearance & Layout (phone,
  Fold cover) and in the Look category (tablet / Fold inner). EMU PASS: Fold cover, Fold inner, tablet (atlasx run);
  phone screenshot shows all three switches.
- Universe → "Open" on the same title → Back: a restore-by-depth was added (unit-tested), but the emulator still
  shows the details page instead of Universe after Back (the details navigator delegates to the app's outer stack,
  so its depth doesn't change). **Not fixed — known issue.** Effect: you land on the page you opened (correct
  content); the Universe overlay isn't brought back. Opening a *different* title and Back was not exercised (Frieren
  only has its own seasons).

| Item | Result |
|---|---|
| 1 Fold inner failures | Root causes found (script/input injection, taps under the bar, chapter-3 reopen, sheet) — see above |
| 2 Atlas tab through rotation | EMU PASS phone / Fold cover / tablet / Fold inner (atlasx). Fold/unfold → DEVICE |
| 3 Fold inner chapter endings + edge taps | EMU PASS RTL, LTR, Vertical (labels, cues, Next · Chapter 3, edge taps) in two runs; Webtoon PASS in run 115, failed to set its mode in the final run (flaky step) |
| 4 Specials not counted as seasons | Unit test; Franchise screen shows "1 season under their series · 1 optional" for Frieren (EMU) |
| 5 Fold cover titles | Auto-size 24→17 sp; Fold cover screenshots show single-line titles (EMU) |
| 6 Scroll test on Cinema | EMU PASS all sizes ("scroll test runs on the Cinema home") |
| 7 Populated test data | EMU: watch history (Frieren, Avatar) + Story Memory progress + portraits PASS all sizes in at least one run; test novel added + chapters marked read PASS all sizes in run 111, flaky in the final run (long-press) |
| 8 Navigation / Back | Back from Story Memory and Universe to details: EMU PASS (runs 110/113). Universe → same title → Back: known issue above. Tablet reader test never reached the Library (harness), so tablet reader is NOT verified |
| 9 Secret Library | Code review (see above) + OCR refuses private books; not device-tested → DEVICE |
| 10 OCR cache / pause / cancel / power | Code + unit tests; real ML Kit models, speed, battery → DEVICE |

Still needs the physical device: folding/unfolding (Atlas tab, layouts), OCR with real models (speed, memory,
battery, pause/resume during real use), Secret Library with a private book (Companion picker must not list it),
tablet reader modes, Universe → title → Back on real titles, Discovery timings with the real 139-book library,
scroll-at-top feel, portraits on live-action shows, Companion backfill on real downloaded books.

### Universe → title → Back (owner's follow-up, Dec 11 evening) — FIXED
**Final APK: build run 48875838154** (publish=false), composeApp 2329 / 0 failures, tsundoku 876 / 0 failures.
- Cause (found from an emulator log, after three wrong guesses): Universe, Complete Franchise and Release Radar called
  close() before hiding themselves when you opened a title, so the page stack was empty and Back had nothing to
  bring back. They now only hide. Also: "Open" on the title you're already on closes onto that page (no duplicate).
- EMU PASS on all four sizes (run 48879704377): Dune → Universe → Dune: Part Two → its own page → Back → Universe →
  Back → Dune; "Open" on the same title (Frieren, Avatar) closes Universe onto its page.
- Same run: the Library seeding step ("Local novels source found") failed on all sizes after the new Dune step, so
  Companion/Reading Atlas populated checks didn't run on this APK; they passed on builds 48802311452 / 48812382042 and
  no Library or Companion code changed since. Fold cover: the Franchise chip tap didn't open Franchise (script).
- Back from a title opened in Complete Franchise / Release Radar: same fix, not separately tested → DEVICE.

## Round 4 (Dec 11) — Atlas stabilization (`stabilize/atlas-3`, both repos)
From the owner's 5:42 Fold recording (35232.mp4) and the 13-section spec. Status: CODE = written and unit-tested,
DEVICE = still needs the Fold.

| # | Problem (recording time) | Root cause | Fix | Status |
|---|---|---|---|---|
| 1 | Story Paths skeleton ~20 s (0:40–0:59) | Every tab switch rebuilt the atlas from the network; the saved copy wasn't shown first | Cache-first (`load(cacheOnly)`), no rebuild within 5 min unless an identity changed; `MugiPerf storyPaths` log | CODE · timing DEVICE |
| 2 | Companion "0 of 119" on a novel, OCR wording | Format decided by the source's `isNovelSource` (null when the source isn't loaded yet → images); background work waited on a reader counter that outlived the reader | Format from the book + each chapter's real pages (text / images / mixed); waits for sources; per-chapter retry, stop after 5 failures with the reason; "waiting" reason shown; pause only while the reader is in front, a search runs or a video plays; OCR explanation in an ⓘ dialog | CODE · real book DEVICE |
| 2b | Duplicate characters | "Kael's" / "Kael-sama" were different names | `cleanName` (possessives, honorifics) + more interjection stop words | CODE |
| 3/4 | SpongeBob 0 completed, Beyblade 0 of 20, Haikyuu S3 different per screen | Each screen counted its own way; anime seed always "watched"; Universe history capped at 40 titles; tracker counts read as one episode | `AtlasProgressRules` (finished / in progress / episodes apart, tracker rule), Universe overlay from the Atlas graph (same key → same answer, never backwards) | CODE |
| 5 | Modern Family: guests first | Episode guests listed before the season cast | `castTier` / `rankCast` by episode count and billing (main → recurring → supporting → guest) | CODE |
| 6 | Universe = vertical poster chain, empty space | Map showed only the focus's direct neighbours, one large poster each | Whole universe in lanes (main story / seasons / extras / other formats), progress bar on every tile, compact focus panel with tappable links, two-finger zoom + Fit, kept lane scroll + zoom, wraps on Fold inner / tablet, one tile per work | CODE · layout DEVICE |
| 7 | Custom order | Moving with recaps/optional hidden saved only visible keys (hidden ones lost their place). Persistence itself is fine (store installed in `NuvioReadApplication`) | `AtlasStore.moved` swaps only the two visible entries | CODE |
| 8 | Discovery slow Find, reloads on return | Find waited for every source (25 s); tab return re-ran the load; scroll not kept; anime mixed into reading recs | Find opens the first verified match; 10-min reuse; kept scroll (both wide columns); reading recs only; lesser-known lift + label | CODE |
| 9 | Following: Rookie seasons listed as "Now available" | One row per entry, "new" not limited by date | `AtlasFollowing` buckets: Continue / Next / New (≤45 days) / Upcoming / Not watched yet, one line per franchise | CODE |
| 10 | Reading Atlas → Cinema | Not reproduced: frame-by-frame (1:58–2:10) Back returned to the Library; the next move was a swipe to Cinema | none | NOT REPRODUCED |

Unresolved / not done in this round: visual pass beyond the Universe and Following screens (section 11), screenshots on
the four sizes, before/after timings on the Fold, Secret Library device check, real OCR on an image book.

### Round 4 — build & test results (Dec 12, local)
- composeApp: 2368 tests, 1 failure: `DownloadSubtitlesTest.externalPlayersReceiveReadableLocalSubtitlesWithoutAddonRequests`,
  fails the same way alone; code unchanged since Nov 28 and unrelated to Atlas; CI (Linux) passed this suite before →
  likely Windows-host specific. All new Atlas tests pass (progress rules, Following, cast rank, Universe lanes, order).
- tsundoku: full `testDebugUnitTest` passes (incl. Companion format/backfill, name cleaning, Discovery lesser-known).
- `assembleFullFast` built locally with GITHUB_RUN_NUMBER=691 (signed with the same key as the Fold's r690) and
  installed on the Fold with `install -r` (data kept): 1.1.0-beta.3-r691. App starts, no crash.
- DEVICE checks not done: the Fold was locked (charging); timings (`adb logcat -s MugiPerf`), screenshots on the four
  sizes, Companion on Peaceful Camping Life, Universe lanes, Following, Discovery still need the owner's hands.

### Round 4b (Dec 12) — kept state, labels, test build
- Reading Atlas keeps list positions on the wide Story Paths columns, every Companion page and Expedition.
- Atlas kept-state cap 48 → 160 (Universe lanes add per-lane entries); franchise "gaps" toggle survives scrolling.
- Buttons wrap long labels to two lines; single-line labels end in "…" instead of being cut.
- Tests: Atlas composeApp tests + full tsundoku unit tests pass; `assembleFullFast` r700 built.
- Owner asked for a phone download: test pre-release `test-atlas3-r700` (not latest, not a `fenrir-` tag so the
  in-app updater ignores it), APK built locally with the Fold's key. Emulator: installs and starts, no crash.
- Still DEVICE: timings, four-size screenshots with data, Companion on a real novel, Secret Library check.
