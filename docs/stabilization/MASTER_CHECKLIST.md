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
| 6 | Beyblade order | REFERENCE FOUND (IMDb ls4101322471, saved) — engine work NOT STARTED |
| 7 | Complete Franchise redesign | NOT STARTED |
| 8 | Universe Explorer / Story Paths | NOT STARTED |
| 9 | Story Memory characters | CODE+UNIT+CI (part: main cast of started seasons, TMDB→AniList link, groups) |
| 10 | Recaps follow verified history | CODE+UNIT+CI (TV: watched episodes only) |
| 11 | Progress / planner numbering | CODE+UNIT+CI (real S/E numbers, gaps, no date with unknown lengths, entries vs episodes) |
| 12–16 | Reading Atlas correctness, Companion backfill | NOT STARTED |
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
