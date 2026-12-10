# Reading Atlas 2.0 — complete plan and status (owner: Claude 2)

Owner decision (Dec 9, 21:45–21:46 ET): Claude 2 owns Reading Atlas 2.0 end to end: backend, frontend, design
implementation and integration. Target: 9.5–10/10 in functionality, accuracy, visual design, performance and
reliability. All six phases (A–F) are approved; continue automatically from one phase to the next, stopping only for a
major blocker or a decision that genuinely needs the owner. One final combined build and full tests after all phases.

**Read this file first, then `docs/HANDOFF_CURRENT.md` (sections "Reading Atlas 2.0 — engine round …") and
`docs/BOOK_IDENTITY.md`. Do not repeat investigations recorded there.**

---------------------------------------------------------------------------------------------------------------------

## 0. Standing rules (all still in force)

- Never merge into `main` / `read-mode`, publish or release without the owner's approval. Friends stays disabled,
  Voyage stays locked, the legacy Nuvio Watch Party stays off. Don't change repo visibility.
- Don't modify Claude 1's integration branch (`integrate/atlas`), his active Library reliability work, or Claude 3's
  privacy / migration / Private Social work. Coordinate only through `docs/HANDOFF_CURRENT.md`.
- No cloud AI, analytics, telemetry, paid services or embedded API keys. Optional services only with the user's own
  key, stored encrypted on the phone, never billed automatically, never required.
- Never fabricate data, relationships, continuation points, chapter mappings, episode orders or accuracy numbers.
  Unknown stays unknown; uncertain is labelled uncertain; estimates are never shown as measurements.
- Secret Library and incognito content are never processed, shown, cached, recommended or sent anywhere. Personal data
  is isolated per profile (`MugiProfileStore.activeId(context)` in tsundoku; Cinema's ProfileRepository). Public
  metadata caches may be shared across profiles.
- Never auto-enable manually disabled sources; preserve source preferences, pins, order and settings; never change
  source health / automatic pausing / recovery (read them only).
- Never write to external trackers; never send credentials to the KB or Friends server.
- Don't slow down startup, search, browsing, chapter loading, scrolling or playback: lazy loading, background work that
  steps aside (`MugiSourceHealth.busy()`), request de-duplication, timeouts, cancellation, bounded caches.
- Respect provider permissions, rate limits and access restrictions; never bypass auth/CAPTCHA. Fandom wikis: text is
  CC BY-SA but Fandom's terms forbid automated retrieval → not used. MyAnimeList data is never bundled.
- Owner preference: show a preview of new design/UI before it is applied to a release (the approved four-tab mockup
  below is already approved; new layouts beyond it get a short preview in the report, not a blocking question).
- Conserve usage: no lengthy emulator sessions, no repeated builds between phases, no repeated research.

## 1. Setup for a fresh session

Repositories (all `fenrirfen-cell`):
- App: `Mugiverse` (submodule `tsundoku` → `tsundoku1.0.0`). Work branch: **`engine/atlas2`** in both repos
  (based on read-mode ef6e01b2 / tsundoku 0fe81d5b, which already contain all earlier engine work).
- Knowledge Base: `mugiverse-kb` (private). PRs #5 (Korean/Chinese titles) and #6 (franchise index) open for review;
  branch `probe-catalogs` holds probes/benchmarks only (never merge).

```
git clone https://github.com/fenrirfen-cell/Mugiverse atlas-wt && cd atlas-wt && git checkout engine/atlas2
git clone https://github.com/fenrirfen-cell/tsundoku1.0.0 ../atlas-wt-tsundoku && (cd ../atlas-wt-tsundoku && git checkout engine/atlas2)
# after a tsundoku commit: point the app at it
git -C atlas-wt update-index --cacheinfo 160000,$(git -C atlas-wt-tsundoku rev-parse HEAD),tsundoku
```
- Commits: `git -c user.name=fenrirfen-cell -c user.email=238729114+fenrirfen-cell@users.noreply.github.com commit`,
  ending with the session's Co-Authored-By / Claude-Session trailers.
- Build + tests (only at the end, or when a phase can't be verified otherwise):
  `gh workflow run fenrir-build.yml -R fenrirfen-cell/Mugiverse --ref engine/atlas2 -f force=true -f beta=true -f publish=false`.
  Result lines: `***[notice]composeApp/build/test-results: N tests, X failures` (and tsundoku). Exit 143 or a
  Robolectric/Maven download error = runner flake → `gh run rerun <id> --failed`. Known intermittent test:
  `ExternalPlaybackProgressTest.infuseReturnIsSavedForItsOriginalProfile` (recorded unresolved; rerun once).
- GitHub GraphQL is unavailable: use `gh api repos/...` (REST). Workflow logs: `gh run view <id> --log`.
  Artifact downloads are blocked from the workspace; print results into logs instead.
- Theme switch: `eu.kanade.tachiyomi.EmbeddedHost.isMugiModern` (Modern = graphite + amber glass; otherwise the
  pirate/Voyage look: gold, ivory, warm wood). Shared building blocks: `presentation/components/MugiScreens.kt`,
  `MugiEmptyStates.kt`, `MugiFonts.kt`.

## 2. What already exists (reuse, don't rebuild)

tsundoku `app/src/main/java/eu/kanade/presentation/more/`:
- Identification: `BookMatchRules`, `MugiBookIdentity` (`matches`, `bookForIds`, `regularLibrary` – Secret Library
  excluded), `MugiCatalogs` (9 catalogs, `paced`, `cached`, `anilist`, provider registry), `MugiTrackerLists`
  (read-only tracker lists), `MugiWorkInfo` (story info without AniList, `artwork`), Smart Sort `MugiMetadata`.
- Knowledge Base: `MugiKnowledge` in `MugiAtlasPlus.kt` (titles index incl. `other` mu:/mal: entries, coverage,
  wiki volumes, continuations), bundle script `scripts/refresh_kb_bundle.py` (KB v16 bundled in 46b429676).
- Atlas 2.0 engines (this round): `MugiSourceFind` (source-aware Find, states, `checkFlow`, cache invalidation),
  `MugiDiscovery` (adaptations / missing / recommended / creators with reasons, `watchAccess`), `MugiCompanion`
  (opt-in, per profile, read-boundary, names/places/groups, aliases as suggestions, search index without text),
  `MugiExpedition` (filters, presets, similarTo, byCreator, compare, structured `detective`), `findInSources`/
  `sourceWork` in `MugiAtlasPlus.kt`.
- Current screen: `MugiReadingAtlasScreen` (`MugiReadingAtlas.kt`, Claude 1's previous design: Discovery / Story
  Paths / Following) — entry points: HomeScreen.kt:469, MugiReadSettings.kt:301, MugiReadingAssistant.kt:454.

App `composeApp/src/commonMain/kotlin/com/nuvio/app/features/atlas/expansion/`:
- `AtlasUniverseRepository` (AniList universe, `bridgeUniverse`), `StoryBridge` (`bridgeFor`, `bridgeGroups`),
  `StoryMemory`, `StoryCharacters` (cast merge, spoiler model `SpoilerMode`/`Established`), `CompleteFranchise`
  (+ `KnowledgeBase.franchiseOf`, personal groupings in `AtlasXStore.franchiseGroups`), `KnowledgeBase`
  (`aniListForExternal`), `CatchUpPlanner`, Release Radar / Following (`AtlasXStore.radarMuted/radarHidden`).
- Cinema ↔ Library hooks: `EmbeddedHost.openWatchTitle/openWatchIds/watchAccess`, `AtlasXHooks.findInLibraryIds`;
  wiring in `androidApp/.../readmode/AtlasExpansionWiring.kt`. `atlasCatalogPreview`, `atlasWatchAccess`.

## 3. Approved design

`docs/atlas2/approved-four-tab-mockup.png` (owner-approved visual direction; illustrative stories/artwork only —
production uses real data, real artwork providers and neutral placeholders):
- Header "Reading Atlas" with back and refresh; segmented tabs **Discovery · Story Paths · Expedition · Companion**.
- **Discovery**: "From page to screen" carousel of large poster cards (title, formats line, Watch button), "Recommended
  for you" rows with cover, title, format · genres, "Found in your sources" chip, "Related reading" entry.
- **Story Paths**: hero banner with story title/description, selected-book card with progress bar ("Chapter 124 /
  180 · 69%"), "Story Relationship" chain (Original Novel → Comic → Anime, each with ranges), Main Story / Extras
  segmented, rows "Main series" / "Side stories & specials", three tiles Universe · Story Bridge · Planner.
- **Expedition**: hero "Find your next adventure", search field "Search stories, themes, characters…", 2-column tiles
  (Similar stories, Similar length, Short stories, Long adventures, Completed, Theme explorer, Story Detective, Lost
  Stories), "Source availability" toggle (only stories available in your sources), Format filter chips.
- **Companion**: book header (cover, title, format, chapter, "Spoiler Shield active" pill), 2-column tiles
  (Characters & aliases, World & factions, Glossary, Chapter search, Story Memory, Notes & theories), "Recently
  encountered characters" list (portrait/placeholder, name, "First appeared: Chapter N" → wording must be "First
  recorded: Chapter N"), "Resume reading" primary button.
Both themes: Modern (graphite glass, amber accent per existing Modern components) and pirate/Voyage (gold/ivory/wood).
Phones, foldables (inner + cover screens) and tablets: adaptive columns, two-pane on wide windows.

## 4. Phases (all approved; do in order; checkpoint after each)

Checkpoint protocol after every phase: commit tsundoku + app (gitlink), push both `engine/atlas2`, append to
`docs/HANDOFF_CURRENT.md` (done / remaining / known issues / next start), tick the phase in §6 below. No build
unless the phase can't be checked otherwise.

### Phase A — the four tabs on screen (frontend on existing data)
1. New `MugiAtlas2Screen` (tsundoku, `presentation/more/atlas2/`): header, segmented tabs, adaptive layout
   (`WindowSizeClass`-style breakpoints: compact / medium (fold inner) / expanded (tablet, two-pane)), both themes via
   `EmbeddedHost.isMugiModern`, shared state holder per tab, lazy loading per tab (a tab loads only when opened).
   Entry points switch to it; keep `MugiReadingAtlasScreen` reachable from settings ("Classic Atlas") until approved.
2. **Discovery tab** from `MugiDiscovery` (+ `ordered`): poster carousel (adaptations; Watch when `canWatch` and
   `watchAccess`, Follow/Remind when `canFollow`), Recommended rows with reasons and Find state chips
   (`MugiSourceFind.cached`), Missing installments, Creators. No empty franchise cards. Diagnostics live only in a
   separate "Matching & sources" management page (existing `MugiBookMatches`).
3. **Story Paths tab**: per selected book (picker of identified regular-Library books): hero, progress, Story
   Relationship chain (original → comic → anime with stated ranges only), Main/Extras, tiles to existing Universe /
   Story Bridge (with `bridgeGroups` sections) / Planner; Story Bridge cards show titles (not "Anime").
4. **Expedition tab**: search field, tiles → `MugiExpedition` presets / similarTo / byCreator / detective, format
   chips, Source availability toggle (filters on `MugiSourceFind` states), result list with reasons and states.
5. **Companion tab**: book picker (novels), opt-in switch per book, tiles → directory (status labels), world
   (places/groups), glossary, chapter search, Story Memory, notes; recently encountered; Resume reading.
6. States everywhere: loading (skeletons), offline (cached + banner), empty (invitation), error (retry), spoiler-
   protected (Spoiler Shield pill; three modes: Spoiler-safe default / Reveal one with warning / Full story with
   warning; reset when leaving a story; spoiler-safe text only in notifications, previews, recommendations and
   accessibility descriptions), incomplete data ("Unknown", source named). Polished but light animations
   (crossfade tabs, shared-element-free, no jank), readable typography, large touch targets, TalkBack labels.
7. Story Memory character gallery (Cinema side, composeApp `StoryMemory.kt`): portraits from
   `StoryCharacters.aniListCast` + `merge`, role ordering, unnamed extras hidden, character detail sheet with
   spoiler modes. (Coordinate in handoff: this is Claude 1's file — change only the character section.)

### Phase B — Calendar + watch states
1. Move Reading Atlas Following into Calendar / Release Radar: followed franchises, upcoming adaptations,
   announcements, new seasons/sequels, dates, reminders. Migrate existing data (AtlasXStore radar sets, Reading Atlas
   follows) losslessly; one scheduling system only; remove the Following tab.
2. Watch states, distinct everywhere: Released (catalog) · Add-on coverage (`atlasWatchAccess`) · Streams found
   (on demand: ask stream add-ons for the exact id, cached briefly, never auto-played) · Verified playback (a stream
   actually started — from Cinema's playback history for that id).

### Phase C — Complete Franchise 2.0 + downloadable corrections
1. Combine sources: Wikidata franchise/series (KB #6) + AniList relation groups + TMDB collections (movies) +
   MyAnimeList related + MangaUpdates related + KB reviewed entries. Each link keeps its source and confidence; only
   catalog-stated links are facts; Wikidata membership ≠ continuity.
2. Views: chronological (story order where a source states it), release order, recommended order (main story first,
   extras marked optional; only from stated relations), generations, alternate universes/continuities (AniList
   ALTERNATIVE + Wikidata "fictional universe" where stated), remakes, adaptations, spin-offs. Count a parent series
   and its seasons once (KB tmdbTv many-to-one map). Japanese vs regional episode counts only when stated (TMDB
   episode groups, Wikipedia episode lists).
3. Completed / missing installments from Cinema history + Library + trackers (read-only).
4. Downloadable KB corrections without an APK: a small signed `corrections.json` (CC0) in mugiverse-kb, fetched at
   most daily over HTTPS, verified (sha256 + Ed25519 signature with a public key in the app), applied as an overlay
   (add/remove links, fix ids, franchise groupings); never overrides the user's own choices; can be turned off.
5. Personal groupings UI (labelled "Your grouping — not verified").

### Phase D — Companion 2.0
1. Reading-position detection: replace the fixed 12 s with viewport-based dwell: paragraphs count when they were on
   screen ≥ their estimated reading time (words / 4 wps, min 2 s) or when the reader scrolled past them at reading
   speed; fast flings and jumps don't count; TTS: spoken paragraphs count; paged mode: page shown ≥ estimated time.
   Needs a viewport report from both novel viewers (textview `NovelViewer`, webview `NovelWebViewViewer`) — small,
   isolated hook; no behaviour change for reading.
2. Character appearances per chapter (spoiler-safe: only read chapters), aliases (confirmed by user or catalog),
   locations, factions, glossary (auto-suggested terms with definitions only from the user), relationship map:
   edges only from evidence sentences ("X's brother Y", "X, the master of Y") shown with the quote position, or
   user-confirmed; co-occurrence stays "often mentioned with".
3. Chapter recaps: extractive only (sentences from read chapters ranked by name/term density), labelled "extracted";
   optional on-device AI summary only where the phone provides a built-in model (investigate ML Kit GenAI
   availability on the owner's Samsung foldable; never a download, never required).
4. Catalog verification: names matching AniList character lists for catalogued novels → CATALOG status.
5. Notes: search, edit, tags; backup/restore (export a per-profile JSON via the system file picker; import merges;
   Secret Library books never included).
6. Backfill (opt-in): process already-read, already-downloaded chapters only, while charging + idle; never fetch.

### Phase E — Expedition 2.0 + Story Detective 2.0
1. Natural-language discovery: on-device parsing of a sentence into filters (formats, lengths, status, genres,
   themes via an AniList tag dictionary, years, "like X and Y") with the parsed filters shown and editable; optional
   Exa/Tavily with the user's key for free-text intent (after the benchmark).
2. Personalisation from your Library, read-only tracker lists (scores, statuses), Smart Sort genres and reading
   history (per profile): multi-favourite recommendations ("because you liked A, B, C"), exclude owned / completed /
   dropped, hidden gems from catalogs (score high, popularity low) and from installed plugins (plugin popular lists
   cross-checked with catalogs). Every result explains why.
3. Story Detective 2.0: one ranked candidate list from KB titles (multilingual, fuzzy / misspellings via trigram +
   transliteration variants), catalogs (titles, AniList characters, tags), installed plugins (title search), optional
   Exa/Tavily (user key) and Wikipedia; evidence list per candidate with confidence High / Medium / Low (never
   "confirmed" unless a catalog id + user confirmation); follow-up questions when ambiguous (format? era? anime?);
   image identification investigated as optional (reverse image search only with user consent and a permitted
   provider; otherwise documented limitation).
4. Lost Stories: dead-source detection (source health), alternative titles, compatible working plugins, edition check
   (author, chapter count, language), migration preview with chapter alignment, never automatic.
5. API keys: encrypted storage (EncryptedSharedPreferences / Keystore), per device, never synced, never logged.

### Phase F — benchmarks, performance, final build
1. Search benchmark datasets per format (manga, manhwa, manhua, light novel, web novel; ≥ 20 titles + 20 plot
   descriptions each, ground truth checked against catalogs) in mugiverse-kb `probe-catalogs`; measure top-1, top-5,
   coverage, median/95th latency, requests per query for: KB titles, AniList, MangaUpdates, Wikipedia, plugins
   (on-device harness), Tavily, Exa (owner's keys as repo secrets `TAVILY_API_KEY`, `EXA_API_KEY`). Report measured
   numbers only.
2. Identification benchmark on the owner's 139 books (baseline r645: 76 matched / 17 source-only / 44 uncertain /
   2 not found); measure correct / incorrect / missing on a small sample with automated checks.
3. Performance: no work on startup; Atlas off the main thread; reader hook cost (< 1 ms on the UI thread, rest
   background); memory bounds on caches; verify with unit timing tests and the existing Baseline/benchmark tooling
   if present.
4. Final combined build + all tests; handoff + report.

## 5. Known limitations (documented, don't re-investigate)

- Fandom wikis not usable (terms forbid automated retrieval). Character debuts: TMDB episode credits (voice credits;
  miss silent appearances). Continuation points: KB reviewed entries + MangaUpdates notes only.
- Wikidata: franchise data 343 franchises / 1,959 AniList works / 510 with series; Beyblade Metal Saga and Beyblade X
  not linked. Korean/Chinese works without AniList: 70; no Novel Updates property.
- Wikipedia keyword search: title→work 8/10 top-1; plot description 1/10 top-5 (measured). Plot search needs a
  semantic provider (owner's Exa/Tavily keys pending).
- AniList: many Chinese web novels missing; ongoing chapter counts often null (show unknown).
- Streams found ≠ verified playback; add-on coverage ≠ streams.

## 6. Status

- [x] Engine rounds 1–6 (Find, Discovery, Story data, Franchise data, Companion v1, Expedition, Detective v1)
- [x] Phase A — four tabs on screen (tsundoku fc5a941c1 + app StoryMemory/StoryBridge; not yet compiled — final build after all phases)
- [x] Phase B — Calendar + watch states (tsundoku b71abf091)
- [x] Phase C — Complete Franchise 2.0 + corrections (signing key pending from the owner)
- [x] Phase D — Companion 2.0 (tsundoku 9dd3a309b; D.6 backfill and on-device AI summary not done — see handoff)
- [x] Phase E — Expedition 2.0 + Detective 2.0 (tsundoku 52eece77c; plugin popular lists and image identification not done — see handoff)
- [x] Phase F — benchmarks, performance, final build (combined with the Library edge cases on `engine/combined`)

Next starting point: **review of `engine/combined`** (final build results in HANDOFF_CURRENT.md); owner decisions listed there.

## 7. After Atlas (owner, Dec 10) — DONE on tsundoku `engine/reliability` / `engine/combined` — Library reliability, then ONE final build
After Phases A–F, Claude 2 takes over the four remaining Library edge cases in `docs/LIBRARY_RELIABILITY.md`
(on branch `feature/library-reliability`, Claude 1's work — review his implementation and the shared handoff first;
don't duplicate or overwrite his fixes):
1. Sensitive download and backup storage privacy.
2. Owner-only management of removed profiles' retained data.
3. Safe profile matching when restoring backups.
4. Accurate chapter completion and progress merging for duplicate books.
Plus any outstanding profile-isolation requirements. The final combined build + all tests run once, after these
reliability changes (not after Phase F). Checkpoint into the handoff throughout so Claude 1 can review and coordinate
final integration. Nothing merged or released; Friends disabled, Voyage locked.
