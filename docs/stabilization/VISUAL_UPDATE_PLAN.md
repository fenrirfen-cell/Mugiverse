# Visual update (both sides) + Cinema scroll glitch — plan

Source of truth: owner's `MugiVerse_Claude_Design_Handoff_2.pdf` (pages 2–6 Cinema/Library/switch/icon menu, 12 Library
Home + thumbwheel). Owner wants ONE APK with both new looks + the glitch fix, tested on the Fold before anything else.

## Root cause of checklist 3b (Cinema glitch at the top)
`MainTabsDestination.kt` places the page at `y = range + MugiHeaderScroll.offsetPx` (layout{} per frame) and
`MugiHeaderScroll` (readmode/ModeBarLayout.kt) consumes scroll to slide the header. Back at the top the header takes the
leftover pull/fling and `onPostFling` animates it: the page moves under the finger → jump/glitch. The design says:
"Animate visual size and opacity without changing layout or hit zones", "no per-frame layout jump".

## Fix (new header model)
- The page never moves: it gets a fixed top content padding = full header height (list scrolls under the header).
- The header is an overlay that switches between FULL (at top) and COMPACT (category pill + Catalogs) from the list's
  real position (firstVisibleItemIndex/offset), animated by alpha/size only. No nested-scroll consumption, no page offset.

## Watch (Cinema Home) — page 4/6
1. Top row: gold straw-hat/compass icon (left) → icon menu sheet; right: Log, Surprise, Alerts (small labels).
2. Category tabs with underline: Movies · TV Shows · Anime · Asian Drama.
3. Chip row: Calendar · Catalogs · All genres · sliders (Browse feed).
4. Scrolled: compact pill "Movies | Catalogs".
5. Icon menu sheet: Home (default feed) · Sources (Aniyomi / CloudStream groups, check on active) · Browse from ·
   Trackers (n connected).
6. Source selected: name + provider line above Continue Watching. Empty/failed: quiet "Try again | Back to Home".
7. Island + Library circle compact on downward scroll (size/opacity only, same hit zones); labels back on scroll up.

## Read (Library Home) — page 2/12
1. Top: "Library" title, Search · Surprise · Alerts · More; chips Browse · Updates (count) · History.
2. Continue Reading card with corner "Sources" tab, Resume.
3. Shelf row: Rediscover · New · Offline · For You · More (exists as MugiShelfChips — restyle/rename).
4. Category tabs + sort; scrolled: pill "Webtoon · 37" + sort.
5. Thumbwheel moves into the island (centre): drag from the top grip, 3 rotating cover previews + "title · 24 / 37",
   release jumps to and highlights the book (replaces the r708 right-edge wheel).

## Order
A. Cinema header model + glitch fix (+ new top/tabs/chips/compact pill).  B. Icon menu sheet + source line.
C. Island compaction.  D. Library top/compact pill.  E. Island thumbwheel.  F. One test APK (test-visual-r7xx).
Status per step is logged below.

## Status
- A DONE (09eb6ec + fix 2a1…): `MugiHeaderScroll.listDriven` + `follow(index, offset)` + `headerOffsetFor` (pure, tested in
  MugiHeaderFollowTest). Home (HomeScreen) and Anime/Drama overview (AniDramaScreen) set listDriven via
  DisposableEffect and follow their LazyListState; their lists start with `MugiListHeaderRoom()` (height = listRoomPx,
  set in MainTabsDestination from rangePx). MainTabsDestination places the page at y=0 while listDriven. All nested-
  scroll handlers in MugiHeaderScroll return early while listDriven. Other tabs keep the old model.
- B (header look) PUSHED, needs CI: MugiAether.CategorySelector = underline tabs; EnvironmentRow (Cinema|Library) no
  longer drawn and extraHeight = toolsRow only; ToolsRow without Sources; MugiModernHeader left = `MugiGoldHat()` inside
  FenrirWordmarkSourceButton (opens the existing source menu); Assistant tile hidden on Modern (still in compass menu).
  Height check: header = status+72+50+50 = modeBarHeight (70+7+50+45).
- B remaining: icon menu content per p.6 (Home row, Sources grouped Aniyomi/CloudStream with check, Browse from,
  Trackers n connected) — today the hat opens the existing FenrirWordmarkSourceButton menu.
- Empty source state has "Use the normal Home" (9b9f8da); design wants quiet "Try again | Back to Home" text actions.
- C, D, E not started (island compaction; Library top/compact pill; island thumbwheel with 3 covers).
- CI 49321829628 (A + B header look): green.
- C DONE: `MugiIslandCompact.fraction()` in MugiClearWater (from FenrirBarScroll.visible); ClearWaterTab icons scale
  0.88 + label alpha, side button scale; layout/touch targets unchanged. Cinema only (reader island not yet).
- Empty source: "Try again | Back to Home" text actions (1bae69d).
- D partial: reader feature/library-home a76cce8 — shelf row = Rediscover chip (MugiRediscoverLink chip=true) · New ·
  Offline · For You · More (Expected soon / Almost finished behind More); separate Rediscover row removed.
- Combined build 712: run 49325546734 green (2 reruns for Robolectric download IOException); posted test-visual-r712.
- STILL TODO for the full design: icon menu content (p.6: Home row, Sources grouped with check, Browse from, Trackers);
  Library top row (Library title + Search/Surprise/Alerts/More, Browse · Updates n · History chips), Continue Reading
  card Sources tab, compact "Webtoon · 37" pill; reader island compaction; island thumbwheel with 3 rotating covers
  (replaces right-edge MugiThumbwheel).

## Round 2 (owner: finish both sides, ONE APK only when everything is done; full build + regression checks)
- W1 DONE (app): gold-hat menu Trackers row (MugiTrackersRow: real count from Trakt/Simkl/MDBList isAuthenticated;
  opens Settings "Integrations" via MugiTrackersRow.settingsRequest handled in MainAppContent).
- W1 OPEN: "Browse from" (AniList · MAL · TMDB · Simkl) — no such catalog switch exists in code; needs owner decision on
  what it changes (which Home rows / Search). Not faked.
- R1 DONE (reader ff9a454a049db87f91b80305b659249ea87c9e6f): MugiLibraryShortcuts (Browse · Updates n · History) above Continue Reading; History removed from
  the reading-card header (Sources tab stays); compact bar text "Webtoon · 37".
- R4 DONE: Library island compaction (MugiReadScrollGuard.compact from scroll direction, frozen flag for the wheel;
  island Row scales 0.92 toward the Watch button).
- NEXT (R5): thumbwheel inside the Library island (p.12): Modern Library island shows "− ✦ −" (compass centre keeps
  hold = Secret Library); drag that starts on the top grip scrubs the grid (MugiThumbwheelMath), shows 3 rotating cover
  previews + "title · i / n" above the island, release scrolls to and highlights the book (no open). Freeze compaction
  (MugiReadScrollGuard.frozen) during the drag. Then remove the right-edge MugiThumbwheel. Island tabs: p.2/p.12 show
  no tabs in the Library island (they moved to the header shortcuts) — confirm with owner before removing tabs.
- Then: full combined build, regression checks, post ONE test APK.
- R5 DONE (reader 0c97999 + import fix): `MugiWheelGrip` — glass grip "− ✦ −" right above the island (not inside it, so the
  island swipe and compass hold are untouched), horizontal drag, 3 turning cover previews + "title · i / n", release
  animates the grid to the book and highlights it (MugiWheelHighlight, LibraryComfortableGrid border 1.6 s).
  Compaction frozen during the drag. Right-edge MugiThumbwheel no longer placed (file kept for its math/tests).
- W2 DONE: MugiDiscover FilterBar = genres + sliders icon (Browse feed menu); Services picker removed from Cinema Home.
- Island tabs in the Library: still there (design shows none) — owner to confirm before removal.

## PART 1 — APPROVED by owner (Dec 14). Part 2 needs separate approval.
Reference: docs/stabilization/handoff/ (FoldVisuals.kt.txt = Compose reference, design.css, demo.js; prototype HTML and
PDF are in the owner's upload, not committed). Follow prototype + PDF closely; adapt to app architecture; do not
simplify/redesign without asking; preserve all functionality and data. r714 posted for testing (test-visual-r714).
Owner decisions: Browse from (AniList · MAL · TMDB · Simkl) applies to Home recommendations AND Search where supported.
Library island: remove old tabs, use the thumbwheel dock.
Key specs (FoldVisuals.kt / design.css): accent Cyan #19f4ff, Night #010f19, Secondary #b5c5d4, Secret #ff797d.
Dock: Row padding 16dp sides/bottom, height 56, gap 10; side circle 56; glass = vertical gradient
(0x20b7faff,0x130284ae,0x1258dcff) + 1dp rim gradient (0xbde7ffff→0x60b6edff); compaction draws inside bounds:
h*(1-.23p), w*(1-.04p) (circle uses h); icons translateY 7dp*p, labels alpha 1-p, 11sp; tween 210-220ms.
Library dock: [−] [compass 48dp, long-press 540ms = Secret Library] [+]; − / + = previous/next book (jump, never open);
top strip TopCenter 56% width × 16dp with 3 ticks (1×7dp) = horizontal drag, 22dp per book, preview 3 covers above dock,
release jumps + highlights; freeze compaction during drag. DockClearance 108dp + nav bars in scrolling content.
Part 1 list: Cinema header icons only; one glass rail Calendar | Catalogs | sliders (genres into sliders menu); gold-hat
bottom sheet Home / Sources (collapsible, grouped Aniyomi/CloudStream, check) / Browse from / Trackers; Library rail
Browse | Updates n | History; Continue Reading card w/ backdrop, Sources corner tab, Resume pill; shelf rail Rediscover |
New | Offline | For You | More (no counts); category tabs "Webtoon 8" + sort icon; 3:4 covers w/ title + progress;
both docks per spec; Library island tabs removed (their destinations: header + ⋮ menu).
### Part 1 progress
- DONE a58601f: Cinema Fold dock (mugi/MugiFoldDock.kt; ClearWaterBar uses it when Modern+Aether and not READ; capsule
  hidden). No compass on Cinema → Assistant needs a home: TODO add "Assistant" row to the gold-hat sheet (ask owner).
- DONE (reader, pinned in app): Library Fold dock `ReadFoldDock` in MugiReadClearWater.kt (early return in
  ClearWaterReadBar when modern && sideSwitch); shared `MugiWheel` (MugiWheelGrip.kt) set by LibraryContent; preview
  `MugiWheelPreview` above the dock; highlight via MugiWheelHighlight. Island tabs gone in Modern. Header rebuilt
  (EmbeddedModeSwitch.MugiReadModernHeader): "Library" + Search · Surprise · Alerts · ⋮ (FenrirReadWordmarkMenu with new
  rows Captain's Log, Reading Assistant, More & settings). Cinema|Library tabs removed. Check build 715 = run 49352968050.
- TODO Part 1: Cinema header icons without labels; one glass rail Calendar | Catalogs | sliders (genres into the sliders
  menu; remove the in-page FilterBar); gold-hat bottom sheet (Home, Sources collapsible grouped w/ check, Browse from,
  Trackers [+Assistant?]); Browse from = AniList/MAL/TMDB/Simkl for Home recs + Search where supported (needs design of
  what each provider supplies); Library rails as single glass bars (shortcuts, shelves without counts); category tabs
  with count + sort icon; Continue Reading card backdrop + corner Sources + Resume pill; 3:4 covers + progress bars;
  accent #19f4ff where the prototype uses it.
- DONE: Cinema header icons only (MugiHeaderTile hides labels when MugiAether.on; tiles 48dp); ToolsRow = one glass rail
  Calendar | Catalogs | sliders (MugiDiscover.SlidersButton: feeds + Genres sheet); in-page FilterBar hidden in Aether.
- DONE (reader d966eaaa18705284d8e0280aa5557a8d3c6aa34f): Library rails = MugiGlassRail (Browse | Updates n | History; Rediscover | New | Offline | For You |
  More▾ with Expected soon / Almost finished / Show all books).
- REMAINING Part 1: gold-hat bottom sheet (Home / Sources collapsible grouped / Browse from / Trackers [+Assistant]);
  Browse from feature; Continue Reading card restyle; category tabs count + sort icon; covers 3:4 + progress bars check.

### Status vs Handoff 2 (Dec 14, after owner's recordings 38704/38705 of r712)
r712 predates Part 1, so it is the OLD look plus early pieces (that's what the recordings show).
Since r714 (not yet in any APK): Cinema dock, Library dock + header, rails, sliders, hat sheet, Assistant row,
instant slim-bar swap (fixes "Catalogs twice" at 8.3 s: 140 ms shrink overlapped the returning header), 52 dp hat
(compass + straw hat). Check build 717 = run 49361016652 (includes all of the above).
FINISHED (code, CI-green, not device-tested): Cinema dock; Library dock (− ✦ +, ticks strip, 3-cover preview, jump +
highlight, Secret hold); Library header; Library rails; Cinema header icons + one rail; glitch fix.
PARTIAL: gold-hat sheet (sheet + Home/For You/Sources/Trackers/Assistant, but not the prototype's exact order/collapsing
"Sources" group); Continue Reading card (existing pager, not restyled to backdrop + corner Sources tab + Resume pill);
category tabs (existing rail, count/sort styling not matched); covers (3:4 + progress need checking against prototype).
LEFT: Browse from (AniList/MAL/TMDB/Simkl for Home recs + Search); Spotlight hidden under the dock at the top on the
cover screen (check after the rail change; may need hero height for small screens); accent #19f4ff everywhere the
prototype uses it (only new components use it now); Anime/Asian Drama header rail (Calendar + filters, prototype p.5).

## HANDOFF (Dec 14, 13:45 ET) — for the next Claude
Branches: app fenrirfen-cell/Mugiverse **feature/atlas-4** @ 6402e1e ; reader fenrirfen-cell/tsundoku1.0.0
**feature/library-home** @ d966eaa (app pins tsundoku @ d966eaa — re-pin after reader commits:
`git update-index --cacheinfo 160000,<sha>,tsundoku`). Build: `gh workflow run fenrir-build.yml --ref feature/atlas-4
-f publish=false -f build_number=<n>`; post a test APK by pushing .github/test-build-request.txt (run id / tag / notes).
Robolectric "classMethod FAILED" + IOException = download flake → `gh run rerun`.
Owner rules: ONE APK only when BOTH sides match Handoff 2 + combined build/tests pass; send link, build number, what was
verified. Do not simplify/redesign without asking. Preserve all functionality and data. Part 2 needs separate approval.

### Owner decisions (Dec 14 13:35)
- Assistant = its own row near the bottom of the gold-hat sheet, outside the expandable Sources group (row exists:
  key "mugi-assistant" in FenrirSourceHomeUi.FenrirSourcePickerPanel; reorder with the rest).
- Gold-hat sheet must follow PDF p.6 exactly: Home (Default Cinema feed) · Sources (expandable; sub-groups Aniyomi /
  CloudStream; active source has a check; inactive rows blank right edge) · Browse from (AniList · MAL · TMDB · Simkl) ·
  Trackers (n connected, opens Trackers) · Assistant. Selecting an extension closes the sheet and shows its name +
  provider above Continue Watching. Gold hat → Home always works without waiting for the extension.
- Watch toolbar = PDF p.4: Calendar | Catalogs | All genres | sliders — DONE in 6402e1e (MugiDiscover.GenresPart +
  SlidersButton = Browse feed). Verify visually against the PDF.

### Tested so far
Only GitHub builds/tests. Last green: run 49356812561 (docks, Library header, rails). Run 49361016652 (build 717:
instant slim-bar swap, 52 dp hat, hat sheet + Assistant) was in progress at handoff; 6402e1e (All genres part) not yet
built. NOTHING device-tested on the Fold.

### Exact next steps
1. Check run 49361016652; then build $A and fix any compile errors.
2. Gold-hat sheet layout per p.6 (above). Today the sheet = the old FenrirSourcePickerPanel content (For You, show-on-home
   list, CloudStream/Aniyomi groups, Manage/Add buttons) + Trackers + Assistant rows. Rebuild the sheet content in
   that order; keep plugin search/manage reachable (ask owner where if p.6 has no place).
3. Browse from: a provider choice (AniList, MAL, TMDB, Simkl) applied to Home recommendations and Search where the
   provider supports it. Find what each provider can supply in code (AniListClient, TMDB discover, Simkl/MAL APIs) and
   present a short plan to the owner before wiring it (it's new behaviour).
4. Cover screen Spotlight at rest: with the full header open the Spotlight title, rating and Play / Add / Info must be
   visible above the dock without scrolling (header = status+172 dp; FenrirHeroCard height = 50% of page, 340–480 dp;
   dock ≈ 56 dp + 16 dp + nav). Likely reduce hero height when the page is short (e.g. height ≤ page − header − dock −
   info row). Then check Movies, TV Shows, Anime, Asian Drama.
5. Return-to-top gesture (owner video 38704 @8.3 s) on all 4 categories: slim bar and full header must never show
   together and the page must not jump (slim bar now swaps instantly at maxPx+offset ≤ 56 dp; header follows the list
   via MugiHeaderScroll.listDriven on Home and Anime/Drama overview — confirm the Drama region pages use the same list).
6. Read side remaining: Continue Reading card (backdrop art, corner "Sources ⌄" tab, "Resume" pill, title/chapter/
   progress — MugiReadingCard.kt), category tabs with count ("Webtoon 8") + sort icon at right, 3:4 covers with
   title + progress bar under each (FenrirLibraryGridItem), accent #19f4ff in the Library (today mixes #7DD3FC).
7. Anime / Asian Drama header rail (p.5) to match the Movies rail style.
8. Combined build + tests → post ONE APK → tell the owner the link, build number and what was verified.

### Update (Dec 14 ~14:20 ET)
- Run 49361016652 (build 717) GREEN. Latest app commit 58ea047 adds: Spotlight height capped on short screens
  (HomeScreen FenrirHeroCard: min(base, page − listRoom − dock − 56 dp), ≥ 240 dp) for the cover-screen rule.
- Build 718 dispatched with 58ea047 (All genres rail part + Spotlight cap). Next step unchanged: gold-hat sheet per
  p.6 (step 2 above), then Browse from plan, Read card/tabs/covers, Anime/Drama rail, combined build → one APK.

### Update (Dec 14 ~19:20 UTC) — Round 3 (this session)
Branches: app fenrirfen-cell/Mugiverse **feature/atlas-4**; reader fenrirfen-cell/tsundoku1.0.0 **feature/library-home** @ d11da80
(app pins tsundoku @ d11da80). Build 718 = run 49365652818 (58ea047). Build 719 = run 49368065526 (all of the below).
Owner decisions (Dec 14, via coordinator): Browse from = option A — AniList supplies Anime, TMDB supplies Movies, TV Shows,
Asian Drama (Home + Search); categories separate; picker lists only the providers for the category on screen; MAL and
Simkl disabled "Coming soon"; Simkl sign-in/tracking unchanged. NO new TMDB Home row: TMDB lists stay in the sliders
Browse feed. TMDB Search rows ("Movies · TMDB" / "TV Shows · TMDB") approved.
DONE in code (CI pending, not device-tested):
- Gold-hat sheet per p.6 (FenrirSourceHomeUi.hatSheetItems): Home (Default Cinema feed, check when active) · Sources
  (expandable, default open; sub-labels Aniyomi then CloudStream; check on active, blank right edge otherwise; local
  "Find a plugin" filter kept when > 6) · Browse from (MugiBrowseFrom; category set from MainTabsDestination) · Trackers
  (n connected) · Assistant. Footer links kept (not on p.6, owner to confirm): For You · Manage sources · + Add extensions.
  Old menu kept for non-sheet (Voyage/Fenrir) paths. Note: in Modern PickerColors.mugi is false, so the old Trackers /
  Assistant rows never showed in Modern — fixed by the new sheet.
- TMDB search rows: SearchScreen tmdbResults + MugiDiscover.tmdbSearch (search/movie, search/tv; anime excluded from TV).
- Anime / Asian Drama header rail (p.5): ToolsRow(parts=…) Calendar | Airing / Airing now | Both·Sub·Dub or
  K/C/J-Drama | sliders (all discovery lists). State in MugiAether.AniRail, synced with AniDramaScreen; in-page
  DiscoveryRow hidden in Aether.
- Spotlight cap now really applies in Modern (MugiSpotlight ignored FenrirBleedHero's height): image height =
  min(cardW/ratio, spotlightImageMax(window, listRoom, dock)).
- Reader d11da80: FoldReadingCard (backdrop art = the book's cover cropped, left-to-right shade, "Continue Reading"
  label, corner "Sources ⌄" tab → quick sources sheet, cover 62×78, title 2 lines, "Ch. X / Y · Source" (chapter →
  chapter list, source → this book's sources), 4 dp cyan bar, ⓘ kept, "▷ Resume" pill). MugiContinueUtilityRow no
  longer shown in the regular Modern Library (refresh = pull-to-refresh). MugiFoldCategoryTabs (text tabs, active
  "Name n" + cyan underline/glow, sort icon → MugiSortSheet, long-press active tab → collections tree); origin/novel
  chips kept (chipsOnly). MugiFoldGridItem: flat 3:4 covers, radius 10, title 2 lines, 4 dp progress bar. Accent
  0xFF7DD3FC → 0xFF19F4FF across the reader (glass rim tints with alpha left as they were).
- Emulator flow MUGI_ONLY=fold in .github/scripts/mugi_screens.py (Spotlight vs dock bounds on 4 tabs; return-to-top
  duplicate header + page jump). Run: gh workflow run mugi-screens.yml --ref feature/atlas-4 -f run_id=<build run> -f only=fold
NEXT: check run 49368065526; fix compile errors; dispatch final build; run mugi-screens only=fold on that run; post ONE
APK (push .github/test-build-request.txt); report.
- Build 719 (run 49372529787) GREEN incl. tests; posted test-visual-r719. Emulator MUGI_ONLY=fold on r719 (run
  49377144290, branch mugi-screens-atlas-4-fold): Spotlight footer above the dock PASS on all 4 tabs (phone, fold_cover,
  tablet; fold_inner emulator stalled after launch). Return-to-top: PASS on tablet (all 4) and Anime (phone, cover);
  FAIL on Movies + Asian Drama (phone, cover) and TV (phone): fling stopped inside the header room, slim bar over a
  half-open header (= old non-list-driven model). Cause: MugiHeaderScroll.listDriven boolean cleared by a page that
  disposed a frame late. Fix cd34d90: claimListDriven/releaseListDriven by owner (+ unit test). Build 720 = run 49381554768.
- Build 720 (run 49381554768, app cd34d90, reader f7fecc4) GREEN incl. tests; posted test-visual-r720 (replaces r719).
  Emulator MUGI_ONLY=fold on r720 (run 49385520380, branch mugi-screens-atlas-4-fold): Spotlight footer above the
  dock PASS on all 4 tabs at phone, fold_inner and tablet sizes (fold_cover emulator stalled this time; it passed on r719).
  Return-to-top STILL FAILS on Movies, TV Shows, Asian Drama at phone / fold sizes (Anime and the tablet pass): after
  a fast fling up, the list stops 56-70 dp inside the header room and stays there; a second fling 0.25 s later
  does not move it; the slim bar is shown over a half-open header (the "duplicate header" count comes from header nodes
  under the opaque slim bar; on screen only the slim bar shows). The owner-based listDriven fix did not change this.
  EXACT NEXT STEP: add a temporary Logger line in MugiHeaderScroll.follow (index, offset, listDriven, offsetPx) and in
  HomeScreen / OverviewColumn (canScrollBackward after the fling), rerun `gh workflow run mugi-screens.yml --ref
  feature/atlas-4 -f run_id=<run> -f only=fold`, read the logcat section of the job log. Suspects in order: (1) the
  Spotlight HorizontalPager / clickable image eating the second vertical drag at 0.3 h; (2) Home's PullToRefreshBox
  nested scroll on Home and a parent connection (FenrirBarScroll.connection / navBarScrollState) consuming the fling's
  pre-scroll near the top; (3) MugiListHeaderRoom height (listRoomPx) changing while the slim bar is up
  (MugiWatch.selectorShown → slimReserve → rangePx). Anime passes with the same OverviewColumn as Drama, so compare
  what differs (Drama region pages: keys, loading shelves above the Spotlight).

## HANDOFF — ROUND 4 (Dec 14 ~21:10 UTC) — STANDALONE, START HERE
Source of truth now: Handoff-2.pdf (docs/stabilization/handoff/Handoff-2.pdf, 23 pages; render with `pdftoppm -r 110`) + owner's r720 recording 38713.mp4
(1080x1708, Fold). Precedence: owner's message > PDF > prototype (docs/stabilization/handoff/demo.js, design.css).
Repos/branches: app fenrirfen-cell/Mugiverse **feature/atlas-4** @ b024b82 (pins tsundoku be8f7ce);
reader fenrirfen-cell/tsundoku1.0.0 **feature/library-home** @ be8f7ce. Never touch feature/atlas-expansion.
Build: `gh workflow run fenrir-build.yml -R fenrirfen-cell/mugiverse --ref feature/atlas-4 -f publish=false -f build_number=<n>`.
Emulator: `gh workflow run mugi-screens.yml --ref feature/atlas-4 -f run_id=<build run> -f only=fold` (results on branch
mugi-screens-atlas-4-fold, feature_results.txt per size). Post a test APK only when everything is done: push
.github/test-build-request.txt (run id / tag / notes). Builds so far: 718 ✓, 719 ✓ (posted), 720 ✓ (posted, REJECTED by
owner on device), 721 = run 49393236339 (b024b82, result not yet checked).

### Owner-approved decisions (Dec 14) — keep these
- APPROVED EXCEPTION to PDF p.4 text ("leave the All genres label out"): Movies and TV Shows keep
  Calendar | Catalogs | All genres | sliders. All genres opens the genre picker directly; sliders opens the Browse feed.
- Browse from = option A: AniList supplies Anime; TMDB supplies Movies, TV Shows, Asian Drama (Home + Search).
  Picker lists only the providers for the category on screen; MAL and Simkl disabled "Coming soon". NO new TMDB Home
  row (TMDB lists stay in the sliders Browse feed). Search adds "Movies · TMDB" / "TV Shows · TMDB" rows.
  Simkl sign-in/tracking unchanged.
- Spotlight rebuilt to the full-bleed "La Bola Negra" layout (38713.mp4 @ ~66 s: #1 TRENDING badge, big title / logo,
  metadata, white Play pill, + and ⓘ, dots) on Movies, TV Shows, Anime and Asian Drama; each tab keeps its controls.
  Fold cover: Spotlight + Continue Watching + start of Featured fit together above the dock when they have content.
- Drama regions: K-Drama, C-Drama, J-Drama only (Thai/Taiwanese stay in Asian Drama per p.8, no filter yet).
- Continue Reading backdrop: darkened crop of the cover when there is no wide art; keep portrait cover, title,
  chapter, corner Sources tab, Resume pill.
- Remove additions the PDF doesn't show (done for the items listed below).

### Done in round 4 (code only; build 721 pending; NOT emulator- or device-checked)
- Spotlight: FenrirBleedHero full-bleed path for Modern+Aether (aetherBleed); MugiSpotlightCarousel delegates to it in
  Aether (Anime/Drama); FenrirHeroCard labels "#1 TRENDING"; height = aetherSpotlightHeight() = 52% of
  (window − header list room − dock), 260–420 dp — TUNE on the emulator against 38713 @1:06 and the cover-screen rule.
- p.5 rails: Anime = Calendar | Airing (compass icon) | Both/Sub/Dub; Drama = Calendar | Airing now | K/C/J-Drama.
  Sliders part and ▾ arrows removed. NOTE: the full discovery list (Trending, Popular, Seasons, Genres…) has no rail
  entry now (only the overview shelves) — owner may want it back.
- p.6 sheet: footer (For You / Manage sources / Add extensions) removed; Home without check; "Sources" bold header row
  (no icon) ⌃/⌄; Browse from (layers icon, "AniList · MAL · TMDB · Simkl", expands inline); Trackers (› , n
  connected); Assistant last; divider lines. NOTE: For You and Manage/Add are no longer in this sheet — check they are
  reachable elsewhere in Modern (FenrirStyle.kt:210 For You button is Fenrir-only); flag to owner if not.
- Library (reader be8f7ce): ONE Continue Reading card (no pager, dots, ⓘ); no K/C/J/novel chips under the tabs;
  covers plain 3:4 (type tag, unread badge, unsure dot removed).

### NOT DONE — in this order (PDF page in brackets)
1. ISLANDS + DOCK CLEARANCE [p.2–3, p.11 "Library Home and thumbwheel" — the owner calls it p.12]: match expanded and
   compact mockups (pill + separate round button left, proportions, thin rim, CLEAR glass not smoky); Watch: island and
   Library circle shrink together on downward scroll, labels fade, expand on upward; anchor and touch targets steady;
   feed must not move. Read: Watch circle anchored left, island compacts toward it, header → "Category · count | Sort";
   thumbwheel drag from top grip only, island still, 3 rotating covers + title/index, release jumps + highlights,
   never opens / switches mode / triggers Secret. Mode round trip restores view, scroll, Library category + sort.
   Code: mugi/MugiFoldDock.kt (Cinema), reader MugiReadClearWater.kt ReadFoldDock + MugiWheelGrip.kt.
   Clearance bugs from 38713: Movies Spotlight dots cross Search 0:14–0:15; TV shelf heading crosses dock 0:43; Anime
   rating/episode/year/dots overlap 0:52–0:54; Read covers/titles vs controls 0:02–0:07; last item of every list must
   scroll clear of the dock (bottom content padding = dock + nav).
2. RETURN-TO-TOP [p.3/p.4]: emulator fails on Movies, TV, Asian Drama at phone/fold sizes (Anime + tablet pass):
   list stops 56–70 dp inside the header room, slim bar over half-open header. Next step: temporary logging in
   MugiHeaderScroll.follow + canScrollBackward, rerun only=fold, read logcat. Suspects: Spotlight pager eating vertical
   drags, Home PullToRefreshBox / parent nested scroll near top, listRoomPx changing while slim bar up (slimReserve).
   (Owner-based listDriven claim/release in cd34d90 did not fix it.)
3. p.6 behaviours: selected-source label above Continue Watching; Try again / Back to Home on empty/failed; Home works
   while a source loads/fails — verify on emulator.
4. Calendar / Following [p.7–8]: Following switch inside Calendar (not visible 0:34–0:37); categories separate.
5. Library Home [p.11]: Browse · Updates · History row directly under the title (owner says not visible); card/shelf/
   grid spacing vs mockup; flows [p.12]: Browse, Smart Shelves, Secret Library separate category+sort, compass hold,
   Private → Undo above the island restores location; adaptation link; check the two "I Stream DC on Marvel" cards
   (0:06) are separate source entries.
6. Settings / Trackers [p.15–21]: grouped Settings home, nested pages with one Back/title header and bottom clearance;
   Watch and Read open the same Trackers screen with real statuses.
7. Other Watch screens [p.9–10, 13–14]: title pages (Characters, Follow, Installed sources), Read the story covers,
   Surprise Me and My List layouts.
8. Then: combined build + tests, emulator runs at cover and unfolded sizes (slow scroll, flick, reverse, top, mode
   switch and back, wheel drag/release), side-by-side with PDF pages, ONE APK, report by PDF page.
Outstanding Fold checks: everything above (nothing has been verified on the device; r720 rejected).

## ROUND 5 (Dec 14 evening, Claude 2 taking over) — START HERE NEXT
Owner (Dec 14 16:36 ET): Atlas paused (option 1, `atlasEnabled = false`, out of Settings); Characters and Calendar →
Following continue. Order: islands first, then the rest of the PDF. 38713.mp4 was NOT attached to this session (only
the PDF and the owner's text) — timings below come from the owner's message.

### Build 721 (b024b82)
Failed once on Android host-test setup (HTTP I/O while downloading); `gh run rerun --failed` → **success: 2392 Watch
tests / 891 Library tests, 0 failures** (run 49393236339).

### Done in round 5 (app 75c213e5, reader 7981cdb5; build 722 = run 49403366089)
- Islands [p.2–3, p.12]: one geometry on both sides — side circle → 68 % around its centre (anchored), island →
  73 % uniformly toward it (gap kept, icons stay inside the glass), labels fade, 210 ms; touch areas follow the visible
  buttons (layer transform; page layout never moves). Read: held during the thumbwheel drag (existing `frozenAt`).
  Code: MugiFoldDock.kt (`CircleCompact`, `IslandCompact`, `islandShift`), reader MugiReadClearWater.kt ReadFoldDock.
- Dock clearance [38713 @0:15, 0:43, 0:53, Read 0:02–0:07]: prototype `.dock:before` fade (transparent 40 dp above
  the dock → page colour 83 % at 41 % → solid at 70 %) now drawn with gesture navigation too (it was nav-bar only).
  Bottom list padding was already dock + nav (MainTabsDestination extraBottomSpace / MugiReadBarSpace).
- Return-to-top [p.3/p.4]: `MugiHeaderSnap(listState)` on Home and Anime/Drama — when a list-driven page stops inside
  the header room it finishes to fully open (< half) or fully away; `snapTarget` unit-tested. The slim bar can no
  longer rest over a half-open header.
- Read header [p.12 "2 · Scrolling down"]: `MugiSlimLibraryBar` — full-width clear glass "Category · count" + Sort,
  shown only when `FenrirFollowBar.tucked` (full header completely away); tap title = full header back.
- Browse · Updates · History moved out of the turning Continue Reading pager slot to a fixed spot under the title.

### Reachability answers (code-checked, not device-checked)
- Gold-hat footer removal: **Manage sources** → still Settings → Sources (SettingsRootPage FenrirSourcesGroup).
  **Add extensions** → Settings → Sources → "+ Add" (FenrirSourcesHub). **For You lost its only Modern route**
  (`FenrirForYou.show()` was in the footer; FenrirStyle's button is Fenrir-only). Proposal: PDF p.4 — For You as a
  regular Home row (cached rows from FenrirForYou.rows), no sheet entry.
- p.5 rails without sliders: unreachable in Modern now — Anime: Trending, Popular, Top 100, Upcoming, Seasons,
  Genres grids (AniDramaScreen AnimeChip); Drama: New, Upcoming, Popular, Top rated, Genres, Networks (DramaChip).
  Only Calendar and Airing remain. Proposal: shelf headings on the Anime/Drama overview open their full list
  ("Trending ›" → Trending grid…), plus one last "More lists" row (Top 100 · Seasons · Genres · Upcoming / Top rated ·
  Genres · Networks) at the end of the overview. Waiting for owner's choice.

### Checked after the round-5 commits
- Build 722 (run 49403366089, app 75c213e5 / reader 7981cdb5): first attempt failed in Robolectric's
  MavenArtifactFetcher (HTTP IOException, AppIconRepositoryTest classMethod — a download, not a test); rerun →
  **success: 2393 Watch / 891 Library tests, 0 failures**.
- Emulator `mugi-screens.yml only=fold` (run 49410136965, branch mugi-screens-atlas-4-fold "Screenshots (run 129)"):
  only setup screenshots were produced — fold_cover has 00_launch.png only; fold_inner has launch/welcome/chooser/
  setup/addon, and **01_watch_home.png is 0 bytes**. No island/scroll frames, no feature_results.txt. The harness
  needs checking before visual verification (look at the run log around the 01_watch_home capture and whether
  `only=fold` still runs the scroll/dock flows).

### Calendar → Following finding (p.7–9)
Following is invisible because its only entry is `ReleaseRadarButton()` in CinemaCalendar.kt, which returns while
`AppFeaturePolicy.atlasEnabled` is false; and **Follow exists only in the paused Atlas screens**
(AtlasScreen.kt:422/812 → `AtlasStore.setFollowed`). To make Following independent of Atlas:
(a) a Follow action on title pages (p.9) that follows the title's franchise (AtlasRepository franchise key for the
meta id; works for titles without watch history), (b) a "Calendar | Following" switch inside CinemaCalendar showing
`ReleaseRadar` content inline (not via AtlasXNav) filtered by the four media categories with the shared classifier
(p.8), each with its own empty state, (c) Release alerts stay in Settings → Notifications (p.7).

### Owner decisions (Dec 14 17:56 ET) — binding for the next session
- **Tap targets stay steady in both modes**: only the visible controls shrink. Round-5 code scales the whole
  island/circle with a graphicsLayer (touch areas follow the visuals) — CHANGE IT: keep every clickable / pointer
  area at its full-size layout position; apply the scale + shift only to what is drawn (glass, icons, labels), e.g.
  draw the glass with `drawBehind` at the compact rect and move each icon with its own `graphicsLayer` inside a
  fixed-size clickable cell (the cell never moves or scales). Same on Read (Watch circle, −, compass hold, +, wheel
  grip: hit areas fixed; the compass hold and the wheel grip must keep working while compact).
- Islands/scroll are NOT done until seen on screen: Spotlight metadata and carousel dots clear of the dock; final
  rows scroll fully above it; Read: Watch button anchored, three-cover wheel drag with title + index, jump-and-
  highlight on release (never opens); Watch: slow and fast returns to the top — header snap leaves the feed steady,
  no jump, no double header.
- Anime / Asian Drama: approved proposal — each shelf heading opens its full list ("Trending ›" → Trending grid
  etc.), plus ONE compact "More lists" row at the end of each overview for lists without a shelf. Keep Anime and Asian
  Drama separate; keep the p.5 top bars exactly as they are.
- For You: restore as a regular Cinema Home shelf (p.4; FenrirForYou.rows, cached/background). Manage sources and Add
  extensions stay in Settings → Sources (no sheet footer).
- Calendar → Following independent of Atlas: `atlasEnabled = false`, no Settings toggle. Follow on title pages
  (p.9); "Calendar | Following" switch inside Calendar; Movies, TV Shows, Anime, Asian Drama separate in BOTH views
  with their own empty states (shared classifier p.8); Release alerts in Settings → Notifications (p.7).
- 38713.mp4: the owner will reattach it to compare the recording with the PDF (ask for it if it isn't available).
- Then the remaining PDF screens → ONE combined APK (build number, link) with a page-by-page verification report;
  say exactly what still needs the owner's Fold. Out of time → push both branches, update this handoff (commits,
  test results, exact next step).

### Next (in order)
0. Apply the owner decisions above (tap targets first, then Anime/Drama lists, For You shelf).
1. Fix the emulator flow (see above), rerun `only=fold` on build 722 and compare islands (expanded/compact, both
   sides), dock fade, return-to-top, slim Library bar with PDF p.2/3/12.
2. p.6 behaviours (selected-source label above Continue Watching; Try again / Back to Home) — verify on emulator.
3. Then items 4–8 of the round-4 list (Calendar/Following, Library pages, Settings/Trackers, title pages, Surprise/
   My List), combined build, emulator at cover + unfolded sizes, ONE APK, report by PDF page.

## ROUND 6 (Dec 14 night, scheduled session) — START HERE NEXT
38713.mp4 was NOT available to this session either (no attachment reached the scheduled run) — owner, please reattach it.

### Done (code)
- **Steady tap targets [owner 17:56 ET, p.2–3, p.12]** — app e03cd3fc / reader 27c7b385: the dock cells (Library circle,
  Home, Search, My List, Profile; Watch circle, −, compass hold, +, wheel grip) never move or scale. Only the glass
  (`foldGlass(scale, originX, shiftPx)` drawn at the compact rect) and each cell's content (`graphicsLayer` scale +
  `cellTranslationX`) compact. Compass: `ReadEternalLens(visual = …)` keeps its hold area, the drawn compass moves.
  Unit test MugiFoldGeometryTest.
- **Anime / Asian Drama lists** — 87c57bdd: shelf headings open full lists (Anime: Airing today › Calendar; Drama:
  Released/Earlier/Recently premiered › New, Coming soon › Upcoming; Airing now › as before) + one "More lists" row
  (Anime: Trending · Popular · Top 100 · Upcoming · Seasons · Genres; Drama: Popular · Top rated · Genres · Networks).
  Back from a list returns to the overview. p.5 top bars untouched. Modern (aetherRail) only.
- **For You shelf** — 87c57bdd: Modern Movies/TV Home row "For You" (FenrirForYou.prepare(): cached rows + 6 h
  background refresh; this tab's kind only; ≥ 3 titles), heading › opens the full For You panel.
- **Calendar → Following without Atlas [p.7–9]** — b572f78c: `MugiFollowing` (per profile, VoyageBridge storage);
  Follow chip beside Characters on title pages; Calendar | Following switch inside Calendar, Movies / TV Shows / Anime
  / Asian Drama separate with their own empty states; shared classifier = `MugiFollowing.categoryOf` on top of
  `MediaClassifier` (p.8; unit-tested incl. animated films, live-action Asian films, missing metadata); upcoming =
  episode air dates (MetaDetails videos) / film release date (TMDB); This week (±7 days) / Later. Release alerts:
  Settings → Notifications row reads "Release alerts · Alerts for new releases from titles you follow" in MugiVerse
  and the scheduler adds followed titles' dated releases. atlasEnabled stays false.
- **Return to top [p.3/p.4]** — 0916f074: emulator r722 showed Movies/TV resting half-open under the slim bar after a
  fast return (header hides over maxPx, the snap used the smaller listRoomPx). Snap now uses max(listRoomPx, maxPx)
  and the scroll direction (moving up → fully open). Logs "MugiSnap …" (workflow prints them).
- **Library empty state [p.12]** — reader 184cd69c: Browse · Updates · History rail also when there are no books.
- **Emulator harness** — `mugi-screens.yml` default GPU is now swangle_indirect (swiftshader_indirect crashed the
  emulator on Watch Home in runs 49385520380 / 49410136965 — that was the "empty 01_watch_home.png"). `only=fold` now
  also runs: dock tap-target steadiness (bounds expanded vs compact, both sides), page-end shots, Read: seeds 3 local
  books, wheel drag frame (r02), release (r03, must stay in Library), Watch circle anchored.

### Emulator results so far
- Run 49416078588 (harness on build 722 = old code): harness works at all sizes. Watch tap targets MOVED (expected for
  722 — this is what e03cd3fc fixes); Read 2 targets steady; Spotlight footer above the dock on all four categories at
  cover + inner; return-to-top FAILED on Movies/TV (cover + inner) → fixed in 0916f074; Library had no books (harness
  fixed).
- Build 724 (run 49419969736) failed to compile (icon imports in MugiFollowing) → fixed.
- **Build 725 = run 49422640036** (app 5a…/HEAD of feature/atlas-4 at the time, reader 184cd69c): first attempt failed
  in Robolectric MavenArtifactFetcher (download flake); rerun-failed → **success: 2405 Watch / 891 Library tests, 0
  failures**. Emulator `only=fold` on 725 = run 49429122273.

### Round 6 — emulator on build 725 (run 49429122273) and 38713.mp4 (owner attached it mid-session)
- 38713 vs 725 renders: 0:15 Movies dots → now above the dock at cover + inner (Spotlight footer 1436 px vs dock
  1955 px cover); 0:43 TV heading / 0:53 Anime metadata + dots → dock fade + clearance, Spotlight footer above dock
  on all four categories; 1:06 La Bola Negra full-bleed → matches (#N TRENDING, title, metadata, ★, Play pill, +, ⓘ,
  dots). 0:02–0:07 Read island over titles → not yet seen with books on the emulator (harness could not seed books).
- Fold inner: return-to-top double header gone on Movies/TV (0/6 frames). Fold cover: slim bar over a half-open
  header after a fast return (all four categories) → fixed by `collapseUnderSlim` (slim bar and header swap at one
  point; unit-tested) in the commit after 725; the harness's "duplicate" count also counted the clipped, fully-away
  header nodes (now ignored).
- Dock: compact cells report full-size bounds (cover: Library 74–221 px = the 56 dp circle) → tap targets steady.
- p.5 More lists + Back (Anime) PASS; p.7 Calendar | Following PASS with per-category empty state; p.9 Follow chip
  beside Characters PASS; p.16 subpages one header each PASS, but they repeated "Search settings…" → fixed (home only).
- Build 726 = run 49435576186 (header swap, Settings search, harness fixes).

### ROUND 6 RESULT — test APK r726 POSTED (Dec 14, 9:10 PM ET)
APK: https://github.com/fenrirfen-cell/Mugiverse/releases/download/test-visual-r726/MugiVerse-test-visual-r726.apk
(build 726 = run 49435576186, 2406 Watch / 891 Library tests, 0 failures; emulator run 49438199018, branch
mugi-screens-atlas-4-fold). Page by page (emulator = Fold cover 904x2316 and inner 1812x2176):
- p.2–3 / p.12 islands: compact draws smaller, tap cells unchanged — PASS both sides, both sizes (Watch 5 cells,
  Read 4). Watch circle anchored — PASS (same bounds). Wheel drag / three covers / jump + highlight — NOT VERIFIED:
  the harness still can't add books (Browse → Local source path; the Library opens "Find your next story" with
  Manga / Novels, the Local source tap isn't found). Needs the owner's Fold, or fix `open_local_book` for that page.
- p.4 Spotlight / dock clearance: PASS all four categories, both sizes (38713 @0:15, 0:43, 0:53 issues gone;
  1:06 layout matches). Final rows clear of the dock (page-end frames) — PASS.
- p.3/p.4 return to top: cover — fast and slow returns end exactly at the start on Movies, TV, Anime, Drama (Drama
  fast: 37 px short once, second fling OK); frames show slim bar OR full header, never both (the remaining
  "duplicate" counts are the clipped, fully-away header's nodes — harness detector still too strict). Inner — Movies
  slow return ended off the start once; TV/Anime/Drama tabs not found by the harness on inner after Movies (harness).
- p.5 More lists + Back: PASS Anime both sizes, Drama cover (inner: harness opened a title instead).
- p.6 behaviours (label above CW, Try again / Back to Home): code from round 4, not exercised by the emulator.
- p.7–8 Calendar | Following: PASS (switch, four categories, own empty states). p.9 Follow beside Characters,
  Follow → Following: PASS. Release alerts row in Settings → Notifications: code only.
- p.10 Read the story, p.11 Surprise Me / My List, p.13–14 Library flows, p.17 shared Trackers, p.18–21 Settings
  groups: NOT changed this round (existing code); Settings subpages show one header each (PASS) and no longer repeat
  the search field.
Next (for the next Claude): (1) fix the harness's book seeding (Library → Browse → "Local source" on the new
"Find your next story" page) and rerun only=fold to see the wheel (three covers, title · i / n, release highlight);
(2) relax the duplicate-header detector to visible nodes only; (3) p.10/p.11/p.17 screens vs PDF.

## ROUND 7 (Dec 14 night) — baseline r726 — START HERE NEXT
Commit f8016b1e (app; reader unchanged at 184cd69c). Build 727 = run 49444865431 (result: see below / check).
- Watch scroll cases from r726: cover Asian Drama fast return stopped 37 px short = the snap animation was cut off
  (logcat "MugiSnap offset=37 → 0" but rest at 37) → MugiHeaderSnap now finishes directly (scrollToItem / scrollBy)
  when nothing else scrolls. Inner Movies "stopped short" = harness (its return swipe opened The Odyssey's title page).
- p.10 Read the story: cover shelf (title, role · format; "Original" = KB source work first, other reading works from
  the cached AniList universe, loaded after the page) replaces the Based-on chip; tap → Find in Library flow
  (AtlasXHooks.findInLibraryIds). NOT done: "Find book" page with pinned-source checking (p.10 steps 2–3) — uses the
  existing Library search flow.
- p.11 Surprise Me (Modern): All · Movies · TV Shows · Anime · Asian Drama on both Cinema sides, All spans all four
  (`chooseSurprise(cinemaSpan)`). My List poster card: title (2 lines), ★ rating and progress BELOW the artwork.
- Harness: books are pushed into the storage folder the app actually created (found via autobackup/downloads dirs)
  after setup, plus nine "Delta Shelf" books added by long-press in Local source → Read wheel/dock-overlap checks
  should finally run (r02 drag frame, r03a just-released highlight, r03 after).
Next: run `mugi-screens.yml only=fold` on build 727; look at r00b/r01/g01–g04 read frames (dock fade vs titles,
38713 @0:02–0:07), r02/r03a (three covers + "title · i / n", highlight, no book opened); then p.13–14 (Private Undo,
compass hold, For You "Because you read"), p.17 shared Trackers, p.18–21 Settings groups; then ONE APK.
- **Build 727 (run 49444865431): 2406 / 891 tests, 0 failures.** Emulator 49448660798: Watch fast AND slow return to
  top end exactly at the start in all four categories at Fold cover + inner (the two stopped-short cases are fixed);
  remaining "duplicate header" counts on Movies/TV are clipped header nodes (frames show slim bar only). Dock tap
  targets steady both sides. p.5/p.7/p.9/p.16 still PASS. Read wheel still unverified: the Library setup never got a
  storage folder ("No storage location set") → harness now picks Documents/MugiRead in the system picker (commit
  after f8016b1e); rerun on 727 = run 49454248029.
- Harness progress (Read): storage picker now grants /sdcard/MugiRead; Local source lists the test books; Alpha/Beta
  (and some Delta) are added to My Library. Runs 49454248029 / 49461768817 still measured the dock on Browse, not
  the grid → fixed; new `only=foldread` flow (Library only, ~25 min) = run 49465368314 on build 727.

### ROUND 7 RESULT — test APK r727 POSTED
APK: https://github.com/fenrirfen-cell/Mugiverse/releases/download/test-visual-r727/MugiVerse-test-visual-r727.apk
(build 727 = run 49444865431, app f8016b1e, reader 184cd69c; 2406 / 891 tests, 0 failures).
Emulator verified (Fold cover + inner): Watch fast + slow return end exactly at the start in all four categories
(run 49448660798); Read with a populated Library (run 49465368314, `only=foldread`): dock tap targets steady, Watch
circle anchored through the drag, wheel preview "title · i / n" (cover "Delta Shelf 03 · 3 / 6", inner "· 3 / 10"),
release stays in the Library (no book opened); last grid row clears the dock.
Not verified / for the owner's Fold: the side covers of the three-cover preview are faint on the emulator's blank test
covers; the post-release highlight wasn't caught in a frame (it lasts ~1.6 s); p.6 source recovery; Release alerts
delivery; p.10 tap → Library search flow.
Note: test-build-request notes must not contain double quotes (the post step failed on them once).
Next: p.10 "Find book" page (pinned sources ×3 in parallel, ~5 s budget, Open book / No match), p.17 shared Trackers
(one list: Watching first, AniList/MAL once "Anime & manga", reading groups, More trackers, real status), p.18–21
Settings group layouts; then one build + `only=fold` + `only=foldread`, one APK.

## ROUND 8 (Dec 15) — owner's Read-wheel handoff (MugiVerse-Read-Wheel-Handoff_1.pdf + motion demo) — START HERE NEXT
Baseline r727. Commits: reader 1c64109e + ac504987 (feature/library-home), app pins reader ac504987
(feature/atlas-4). Build 728 = run 49513107236 (first attempt 49511224668 failed to compile: Injekt imports, fixed).
### Done (code, reader)
- Dock (ReadFoldDock): flat cyan four-point star (`ReadEternalLens(star = true)`, `drawWheelStar`) replaces the
  compass face; the Secret Library HOLD is unchanged on the same hit area; − / + → ‹ › (`MugiWheel.step(±1)`, one book
  per tap within the current category, `cursor`, never opens). Grip across the top edge: fine ticks + a knob at the
  current book. Hit areas unchanged (r725 approach).
- Wheel (MugiWheelGrip.kt): drag = one book per tick through the real grid (`MugiWheel.follow` scrolls the focused
  cover into view); focused cover lifts 5 % / 6 dp with a cyan edge, others alpha 0.7 (LibraryComfortableGrid).
  Above the island: ONE cover + title, i / n, format · genre, short premise, "Saved page · Chapter N · Page P" or
  "First page · Chapter 1", "Release to read" (`WheelInfoCard`). Still thumb ≥ 500 ms on the same book → the whole
  page, uncropped (Fit), filling the area above the dock, card hidden, wheel visible; sideways movement (≥ 6 dp)
  brings the card back. Page loaded by `MugiWheelTarget.loadPage` through the reader's own ChapterLoader (same book +
  source; local archives, downloads, online), 8 s / 6 s budget; text pages (novels) show text. Late results for an
  unfocused book are dropped (state keyed by manga id). Release after a deliberate drag (≥ 1 tick, or held) →
  `MugiWheelTarget.resolve` + ReaderActivity at the saved chapter (reader restores last_page_read) or the first
  chapter's first page. Tap / cancel / no movement → stays. Previewing never marks read.
- Library pager (LibraryPager.kt): direction decided at half the touch slop in the Initial pass; vertical or unclear
  start (`MugiPagerIntent.isHorizontal`: |dx| > 1.5·|dy|) disables the pager for that gesture → no category change
  from a drifting vertical scroll; deliberate swipes and taps unchanged.
- Tests: MugiReadWheelTest (resume target, intent, premise).
- Harness `only=foldread`: grip tap stays; two drags with hold (r10 browse card, r11 page, r12 released → reader,
  r13 Back); diagonal slow/fast scrolls keep the category (r20), deliberate swipe (r21).
### NOT done (next session, in this order)
1. Verify 728 with `mugi-screens.yml only=foldread` (run_id 49513107236); fix what fails; Fold-only checks: hold
   timing feel, page load time on real sources, Back restores scroll + focus.
2. p.10 Find book page (tap a Read-the-story cover → page with the cover, "Checking pinned sources…", ≤ 3 pinned
   compatible sources in parallel + others within ~5 s, Open book / "No match · sources didn't finish"). Today the
   cover goes to the Library search (AtlasXHooks.findInLibraryIds).
3. p.17 shared Trackers: ONE screen for Cinema (MugiTrackersRow → Settings "Integrations") and Library (reader
   tracker settings). Needs a bridge: reader trackers (Kitsu, MangaUpdates, NovelUpdates, MangaBaka, NovelList,
   RanobeDB, Shikimori, Hikka, Bangumi, Komga/Kavita/Suwayomi "Two-way") listed via EmbeddedHost with status +
   sign-in intents; Watching first (Trakt, AniList, MAL "Anime & manga" once each, Simkl, MDBList); connected ones
   stay near the top; "More trackers" collapsible.
4. p.18–21 Settings group pages (Account & Profiles rows, Appearance & Layout, Privacy & Safety, Sources & Extensions,
   Playback & Reading, Library & Tracking, Advanced) — one header each is done; the grouped row styling per PDF is not.
5. One combined APK (test-build-request.txt: run id, tag, notes WITHOUT double quotes).

## ROUND 8b (Dec 15) — Settings + shared Trackers only (other Claude owns islands, wheel, Find book, APK)
Scope: PDF p.15–21 items 3 (shared Trackers, p.17) and 4 (Settings group pages, p.18–21). Files touched only in
composeApp features/settings/, mugi/MugiTrackersRow.kt, reader SettingsTrackingScreen.kt.
### Item 3 — shared Trackers (p.17)
Commits: reader da8474f (feature/library-home), app 3538441 (feature/atlas-4, pins da8474f).
- App: `MugiSharedTrackersPage.kt` (SharedTrackers specs/split/label + `mugiSharedTrackersContent`). Modern
  (`mugiOnNow() && MugiAppStyle.modern`): `trackingSettingsContent` (SettingsPage.TraktAuthentication) shows the
  shared list instead of the three provider cards; Library Source / Watch Progress / viewing / anime ids / MDBList
  lists sections unchanged below. Rows: Watching (Trakt, AniList "Anime & manga", MyAnimeList "Anime & manga", Simkl,
  MDBList) · Manga & comics (Kitsu, MangaUpdates) · Novels (NovelUpdates) · "More trackers" collapsed (MangaBaka;
  NovelList, RanobeDB; Shikimori, Hikka, Bangumi; Komga, Kavita, Suwayomi "Two-way"); connected More trackers stay in
  the visible part. Status: "Connected · account" / "Sign in" / "Unavailable" (Trakt/Simkl without client keys →
  Unavailable; key editor still inside their card). Trakt/Simkl/MDBList rows open their existing card inline
  (`TrackingProviderCards(only = …)`), so sign-in, keys, sync, disconnect are unchanged.
- `MugiTrackersRow.open()` now opens "TraktAuthentication" (the tracking page) — before it opened "Integrations"
  (TMDB/MDBList/Debrid), which was the wrong page. connectedCount also counts logged-in reader trackers.
- Bridge (MugiTrackersRow): `readerTrackers` (null = reader not reporting → rows say Unavailable), `readerSignIn`,
  `refreshReader`. Reader: `MugiSharedTrackers` (snapshot of TrackerManager.trackers: id, name, isLoggedIn,
  username; `openShared` hook; `openTrackers(openReaderScreen)` for Library entries).
- NEEDS THE OTHER CLAUDE (outside my allowed files):
  1. androidApp ReadModeController (host wiring), e.g.
     `MugiTrackersRow.refreshReader = { MugiTrackersRow.readerTrackers.value = MugiSharedTrackers.snapshot().associate { it.id to MugiTrackersRow.ReaderTracker(it.id, it.name, it.loggedIn, it.account) } }`
     and call it once at start + when Read returns; `MugiTrackersRow.readerSignIn = { _ -> open the reader and push
     SettingsTrackingScreen (its own login dialogs / OAuth), refresh on return }`;
     `MugiSharedTrackers.openShared = { switch to Cinema; MugiTrackersRow.open() }`.
  2. Reader Library entries that open trackers today (FenrirReadWordmarkMenu "Trackers"/More menu, Library ⋮) →
     `MugiSharedTrackers.openTrackers { navigator.push(SettingsTrackingScreen) }`.
  Until 1–2 are done: Cinema's Trackers works (Trakt/Simkl/MDBList real; reader rows "Unavailable"); Library still
  opens the reader's own tracking screen.
- Tests: SharedTrackersTest (order, AniList/MAL once, connected More stays visible, Two-way, labels).
  Build 7290 = run 49519026384 (compile + tests, publish off).
  Build 7290 result: success (compile + tests).
### Item 4 — Settings group pages (p.18–21)
Commit: app 1158f17 (feature/atlas-4), SettingsRootPage.kt only. No reader change.
Verified by: run 49520494574 on 1158f17 (publish off) — composeApp 2409 tests, tsundoku 897 tests, 0 failures.
NOT rendered on any emulator or device yet.
- Done (Modern only; Voyage unchanged): `MugiModernGroupPage` replaces the cards on these group pages, with the same
  routes and values. Account & Profiles = PROFILE label + Account / Switch Profile (p.18). Appearance & Layout =
  APP STYLE tiles, ACCENT COLOUR swatch row, Appearance / Layout / Appearance & Motion, then Open on start and
  Streaming services (kept per p.20). Sources & Extensions, Playback (Player interface, Audio, Subtitles, Video,
  Buffer and cache, P2P streaming + "More playback settings"), Library & Tracking (Trackers → shared page,
  Integrations), Notifications, Advanced, About = flat rows with dividers (p.19). 24 dp bottom spacer.
- NOT done (item 4 is partial):
  1. Privacy & Safety group (p.18) still uses its old sections (`MugiGroupPages.modernPage` excludes it).
  2. p.20 detail screens: one left inset for labels and one right inset for switches, and the Startup screen
     (Last used / Cinema / Library, Library lock respected, Secret Library never auto-opens) were not reworked.
  3. Advanced (p.19): the switches are still only on the existing Advanced page; the group page shows one row to it.
  4. p.16 duplicate header (parent Settings title + search above the subpage header on Account & Profiles and
     Sources & Extensions) was not checked or fixed; "one Back/title header" relies on the existing screen header.
  5. Bottom clearance is a fixed 24 dp spacer, not measured against the dock.
- Fold checks still needed: every Settings group page and the shared Trackers page at cover and unfolded sizes —
  one header, last row clears the dock, real tracker statuses, sign-in for each provider works.
- Next step for items 3/4: (a) host wiring from item 3 "NEEDS THE OTHER CLAUDE" 1–2 (outside the Settings files);
  (b) Privacy & Safety in `MugiModernGroupPage`; (c) p.16 header check, then p.20 alignment on the detail screens;
  (d) render each Settings page in the emulator next to PDF p.15–21.

### ROUND 8 status (this session) — combined build 729 = run 49526151607
Commits: app 568418c6 (pins reader 615a6333 = wheel 1c64109e/ac504987 + other Claude's Trackers da8474f + Find book).
Includes ROUND 8b (other Claude): shared Trackers 3538441b, Settings p.18–21 1158f171.
- Build 728 (run 49513107236): 2406 / 897 tests, 0 failures. Emulator `only=foldread` (runs 49516846736,
  49522134101): dock + browse card match the mockup (flat star, ‹ ›, grip with knob, ONE cover + "4 / 6",
  "First page · Chapter 1", "Release to read"); grip tap stays; diagonal vertical scrolls keep the category;
  dock tap targets steady. NOT verified: hold → whole page, release → reader, Back. During the scripted hold
  (`input motionevent` with a uiautomator dump in between) the app window went black and then showed the profile
  picker ("Who's exploring?"); no Java FATAL EXCEPTION was logged (logcat may not have captured). Suspects to check
  on the Fold / next session: (a) the scripted touch stream ending early (uiautomator dump mid-gesture) so release
  fired → ReaderActivity started from the Library composable's context shows the Cinema profile gate; (b) a native
  crash while `MugiWheelTarget.loadPage` reads a local CBZ through the reader's archive loader (libarchive) — if so,
  load the page off the archive loader (e.g. only from downloads/HTTP) or keep the ReaderChapter referenced until the
  bitmap is decoded.
- Find book (p.10): MugiFindWorkScreen now runs MugiFindBook (pinned ≤ 3 in parallel, then batches of 4, 5 s budget;
  confident = same normalized name → "✓ Source" + Open book; else "Possible matches — check before reading"; else
  "No match" + "some sources didn't finish in time"). Unit test MugiFindBookTest. Not emulator-checked.
Next: post 729 if green (notes without double quotes); owner checks hold/release/Back on the Fold.
- Build 729 cancelled (superseded). **Final combined build 730 = run 49527849822** (app 033a26f4, reader 9e636b7c):
  wheel + category lock + Find book + ROUND 8b Trackers/Settings + Trackers host wiring (items 1–2 of "NEEDS THE OTHER
  CLAUDE": refreshReader / readerSignIn → reader TRACKERS intent → SettingsScreen(Tracking); openShared → Cinema
  Trackers; Library "Tracking" → MugiSharedTrackers.openTrackers). If green: post test-visual-r730.

### ROUND 8 RESULT — test APK r730 POSTED
APK: https://github.com/fenrirfen-cell/Mugiverse/releases/download/test-visual-r730/MugiVerse-test-visual-r730.apk
Build 730 = run 49527849822 (app 033a26f4, reader 9e636b7c): 2409 / 898 tests, 0 failures. Contains the Read wheel,
category lock, Find book, shared Trackers (incl. host wiring) and Settings group pages.
Owner's Fold checks: hold → whole page; release → reader at saved/first page; Back → same book, category, sort and
scroll; slow/diagonal vertical scrolling vs deliberate category swipe; Find book on a real anime title; Trackers
sign-in for a reader tracker (opens the reader's tracking settings) and statuses after returning.
Still open: ROUND 8b item 4 "NOT done" list (Privacy & Safety group, p.20 alignment + Startup screen, Advanced switches,
measured bottom clearance); the emulator hold/release harness (see ROUND 8 status suspects a/b).

## ROUND 9 (Dec 15) — Book page + comic Library lock handoff (MugiVerse-Book-Page-and-Library-Lock-Handoff.pdf)
Baseline r730. Reader 9d473631, app pins it; build 731 = run 49559943721.
- Library lock: art = reader res drawable-nodpi/mugi_library_locked_comic.webp (cropped from the owner's PDF);
  ModernReadLock shows it (Fit); the island is the SAME ReadFoldDock (`ClearWaterReadBar(lockedUnlock = …)`) forced to
  its normal size (`compactTarget && lockedUnlock == null` — the r730 resize came from the dock keeping the last
  scroll's compact state), "🔒 Unlock Library" fills the island (existing PIN / fingerprint flow), Watch circle
  unchanged; no wheel / chevrons while locked.
- Book page: Story tab first in Modern (Story · Chapters · Preview · Reviews), `MugiStoryTab` = one card: Story Memory
  "Through Chapter N" (last completed chapter, `MugiBookStory.recapCutoff`), Open recap → `MugiStoryMemoryScreen`
  (existing PlusMemory, spoiler-capped), and only for a trusted Reading Atlas book with an AniList "Adaptation" anime
  (cache only — no new lookups, Atlas default-off kept): poster + title + Open in Cinema (openWatchTitle).
  Reading source Auto / preferred / backup / Manage sources already existed (MugiBookSources).
- Wheel focused check on r730 = run 49559198588 (no UI dump during the hold; logs the focused window after release).
NOT done: header polish vs mockup (progress row, Next update / Tracking / WebView row), Chapters tab resume marker
styling, emulator lock check (needs an app PIN set on the emulator).
- Wheel check on r730 (run 49559198588): after the scripted hold + release the focused window was
  com.nuvio.app.launcher.FenrirLauncher (= the profile picker) and the hold frame was black → the app process died
  during the HOLD (before release). Fix (reader ee53a79e): the preview reads local / downloaded chapters with
  java.util.zip / folder listing (`MugiWheelTarget.offlinePage`), never the native archive loader; online chapters
  keep HttpPageLoader. Build 731 = run 49563656598 (supersedes 49559943721). Next: `only=foldread` on 731.

### ROUND 9 RESULT — test APK r731 POSTED
APK: https://github.com/fenrirfen-cell/Mugiverse/releases/download/test-visual-r731/MugiVerse-test-visual-r731.apk
Build 731 = run 49563656598 (app pins reader ee53a79e): 2409 / 900 tests, 0 failures.
Emulator `only=foldread` run 49569521604, Fold cover + inner: wheel browse card; hold → whole page ("Move to browse ·
Release to read", wheel visible); release → ReaderActivity for the unread (system "Viewing full screen" notice on
top) and the started book; Back → Library both times; grip tap stays; dock tap targets steady; diagonal scrolls keep
the category (cover; the inner check misread a hidden label). The r730 crash (process death during the hold) is gone.
Owner's Fold checks: lock / unlock with the app PIN and fingerprint (island size before, while and after lock on both
screens — code: same dock, compact disabled while locked), Watch from the locked screen, Story tab recap cutoff and
anime link (needs a Reading Atlas–identified book), source fallback (Auto), hold timing feel.
Still open: book header polish vs mockup (progress row, Next update / Tracking / WebView), Chapters resume marker
styling; ROUND 8b item 4 leftovers (Privacy & Safety, p.20 alignment + Startup, Advanced switches, measured clearance).

## ROUND 10 (Dec 15) — owner's 38765 + six items (r731 baseline). Split: items 1–4 this Claude, 5–6 the other ("ROUND 10b")
Commits: reader 9a4cda51, app 9aa28400 + pin 0dc73293. Build 732 = run 49582282771 (compile/test check before merging 10b).
1. Wheel focus: lift (6 %, 8 dp) + 2.5 dp cyan edge + others at 55 % now in `MugiWheelFocus` wrapping
   `FenrirLibraryGridItem` (every grid: manga, novels, section grids — 38765 @0:07 was the Novels section grid, which
   had no highlight); `MugiWheel.follow` keeps the focused cover in the upper 55 % (above the info card), also on
   drag start. Novel release @0:09 was the novel reader loading (not a wheel fault) — check on the Fold.
2. Cinema header: approved gold hat button = drawable mugi_gold_hat_button.webp (cut from Handoff-2 p.17), Log icon
   = Icons.Outlined.Insights. Island / round button glass: unchanged (same foldGlass both sides).
3. Lock island: done in r731 (same dock, compact disabled while locked) — Fold check pending (emulator has no PIN).
4. Auto = fastest working source: ChapterLoader.raceAuto (preferred vs backup in parallel when both have the chapter,
   first readable wins, preferred within TIE_MS=60 ms, MugiAutoRace remembers the winner 5 min so preview and reader
   agree); manual choice and downloads untouched; copy "Auto opens the first working source. Progress and downloads
   stay saved." Unit test MugiAutoRaceTest.
Next: merge ROUND 10b, one build, short emulator pass (foldread recording of the highlight), post one APK.
- Build 732 failed to compile (zIndex import, gold-hat resource import) → fixed. **Build 733 = run 49584939348:
  2409 / 903 tests, 0 failures** (reader 2ce90fd0: + Story card adaptation with Reading Atlas OFF via a trusted
  MugiBookIdentity match (LINKED / VERIFIED / STRONG) + MugiCatalogs.anilistAdaptation, AniList relations cached 14 d).
- Emulator `only=foldread` on 733 = run 49590885734 (records r14_wheel_recording.mp4 of the first wheel drag).
- Waiting for ROUND 10b (other Claude: book-page polish, Cinema layout, Settings) → then ONE final build + APK.
- Can't be verified on the emulator: Auto race with a real faster backup (needs two online sources with the chapter;
  logic unit-tested in MugiAutoRaceTest), lock island (no PIN on the emulator), Novels shelf focus (harness seeds
  manga; the fix is in the shared grid item used by both shelves).

## ROUND 10b RESULT (Dec 15) — book page polish, Cinema layout, Settings (this Claude; no APK posted)
Commits — reader `feature/library-home`: 279ba0dd (on top of 2ce90fd). App `feature/atlas-4`: 332f678 (Cinema),
01cba3f (Settings), 3474d1b (compile fix), f38cf0c (pins reader 279ba0dd).
Build: run 49585561456 on the same code (test branch round-10b, publish off) — composeApp 2409 tests, tsundoku 903 tests,
0 failures. That test branch also carried the gold-hat import, which e442cec has since added on feature/atlas-4.
1. Book info page (book page handoff p.1; reader presentation/manga only, MugiBookStory.kt and sources untouched):
   - Header (MangaInfoHeader.kt `MugiModernTitle`): serif display title (MugiPlayfair), "Type · Status" (type from
     mugiTypeBadge), author as a quiet line (kept so author info isn't lost — mockup shows only Type · Status: owner
     to confirm); cover backdrop darker/clearer (alpha 0.38, fades into MugiBook.Bg).
   - Progress (FenrirBookPage.kt `MugiBookProgress`, replaces the info card in Modern): "English · 87 chapters"
     (+ source name for books not in the library), slim cyan bar, "Ch. N" / "Not started". Reading-time estimate dropped
     in Modern (not in the mockup).
   - Next update / Tracking / WebView (MugiModernBook.kt): hairline above, calendar icon, 11/13 sp two-line cells.
   - Chapters: one row "87 chapters · N missing ⚲" (tap = filters) | "Newest first ▾" (tap = flip) replaces
     ChapterHeader + the Order pill in Modern; Resume chapter = cyan-rimmed glass row with "Resume" (Continue target,
     once the book is started; `mugiResumeId`); completed chapters get a cyan check beside the download button;
     download buttons unchanged; bottom spacer unchanged (96 dp + dock).
2. Cinema Home (owner's 38768):
   - FenrirBleedHero (readmode/FenrirHomeParts.kt, Aether Modern branch only): title is always text, left-aligned
     (TMDB logo art can centre its own lines — "YOU CAN SEE / EVERYTHING"); soft left shade + text shadow on title and
     year · kind · genre (13.5 sp, brighter). Same on all four Cinema tabs that use this hero.
   - HomeScreen.kt: hero artwork starts 14 dp higher (Aether Modern) to tighten the band under the toolbar; the rest of
     that band is the header's own bottom room (MugiShell/modeBarHeight — main Claude's area); `mugi_dock_clearance`
     item at the end of the list (dock height + 16 dp) so Rediscover / the last shelf scrolls fully above the dock.
3. Settings (features/settings):
   - Privacy & Safety (Handoff-2 p.18) now has its Modern page: Profiles & PINs (existing section), Keep my reading
     private + Ask to unlock switches (ReadingPrivacy.update — lowering still asks for auth), Captain's Log row
     (Watching only / Watching and reading → VoyageScreen.LOG). The old gold "Privacy" card is gone in Modern; the
     Privacy detail screen's controls are all on this page.
   - p.20: Open on start, Streaming services, Now streaming alerts on one 16 dp left inset (icon gutter removed), one
     right switch inset, dividers; alerts helper text shortened to the mockup's. Atlas rows below already use 16 dp.
   - Advanced (p.19): `MugiAdvancedInline` shows Remember Last Profile + Sentry Crash Reports switches (Sentry still
     confirms in its dialog) and Clear Continue Watching cache directly on the group page.
   - Bottom clearance: `mugiDockClearance()` (measured dock height + 16 dp) after the Settings footer.
Verified (emulator `only=visual`, run 49590909598, screenshots branch mugi-screens-round-10b-check-visual):
   - Fold cover + inner: featured title on one left edge, metadata readable, tighter gap under the toolbar (05_hero_*,
     v01). Rediscover end-of-list clearance not exercised (emulator feed had no Rediscover row).
   - NOT captured: Settings (the harness lost the app to a WebView test app before v33 on every size), book page
     (the flow doesn't open a book page). Both are compile + unit-test checked only.
Still needs the owner's Fold: book page header / progress / action row / Resume row vs the mockup (incl. author line),
Privacy & Safety switches (auth prompt when turning off), Advanced switches, Settings last row above the dock,
Rediscover scrolled to the bottom, the hero on Anime / Asian Drama.
Next: main Claude merges (already on both branches), builds the combined APK.
Owner decision (Dec 15, 12:03): keep the author as a small secondary line under Type · Status on the book page when
available (as in 279ba0dd). Integrate ROUND 10b (reader 279ba0dd, app through c4a9429) into the combined build.

### ROUND 10 RESULT — combined test APK r734 POSTED
APK: https://github.com/fenrirfen-cell/Mugiverse/releases/download/test-visual-r734/MugiVerse-test-visual-r734.apk
Build 734 = run 49597877333 (app pins reader 77811b7a = ROUND 10 + 10b): 2409 / 903 tests, 0 failures.
Verified on the emulator (r733 foldread run 49590885734, Fold cover + inner): wheel focus on the real grid (cyan edge,
lift, others softened, grid follows; recording r14_wheel_recording.mp4 on mugi-screens-atlas-4-foldread), hold page,
release → ReaderActivity for unread and started books, Back → Library, diagonal scrolls keep the category.
Owner's Fold: Novels shelf focus (same shared grid item), lock / unlock island side by side (locked dock aligns to the
open dock's measured bottom gap — needs the Library to have been open once since app start; emulator has no app PIN),
Auto with a real faster backup (MugiAutoRaceTest only), novel release + Back, book page (header, progress, action row,
Resume, author), Privacy & Safety + Advanced switches, Settings / Rediscover bottom clearance, Anime / Asian Drama
featured titles, gold hat button look.

## ROUND 11 — FILE OWNERSHIP (Dec 15, r734 handoff PDF) — read before editing
This Claude (Cinema stats): Captain's Log and every linked screen + the Asian Drama items from handoff p.2–3, p.5–7.
  OWNS: composeApp/.../voyage/ (VoyageScreens.kt, VoyageStats.kt, VoyageUi.kt, VoyageRecap.kt, VoyageMap.kt,
  VoyageLogPose.kt, VoyageDramas.kt), features/atlas/expansion/MediaDna.kt (+ LocalTaste.kt only if Media DNA needs it),
  features/anidrama/ (K-Drama release rows, Asian Drama hero year).
  NOT touching: reader repo, Library / lock / wheel / dock / glass / Read island, MugiShell, Cinema menu button,
  ReadingPrivacy.kt behaviour, feature/atlas-expansion, feature/private-social.
Library Claude: Library, lock screen, wheel, reader preview, glass, Cinema menu button icon, Auto source, the combined APK.
If you need a change in a file above, write it here instead of editing; I'll do the same for yours.

## ROUND 11 — Library side (this Claude) — status
Reader 6b4b00a5 (feature/library-home), app a7cc1ebcd; build r735 run 49659875005.
Done: Read island = ‹ wheel track ›, compass gone (still hold on the track = Secret Library); hold near a track end keeps
travelling (MugiWheelTravel.EDGE 0.14, 1 book / 120 ms); release → page preview shown (≤7 s wait, 450 ms visible) →
reader; Back → ON_RESUME restoreReturn() scrolls the same shelf to that book + highlight. Novel preview goes through
ChapterLoader + NovelPageLoader.awaitPageText (novel sources and Auto's backup), HTML → paragraphs. Info card: genre ·
status / You're on · Ch · Page or Not started / Latest update · Ch N · age / Last read · age · source. Locked dock gap
persisted (prefs mugi_read_dock, per window WxH, fallback gap_last) so a cold start into the lock aligns. Glass: frost
veil + lit top band + 1.3 dp bright rim on Read and Cinema docks. Cinema menu button = ic_launcher_fenrir_round art.
Next: if the build fails, fix compile errors; then merge the Cinema-stats Claude's Captain's Log / Asian Drama commits
(if pushed), post test-visual-r735 (or next), smoke check: foldread (novel wheel → preview → reader → Back), cold-start lock.

## ROUND 11 — Cinema-stats side (this Claude) — RESULT, ready for the combined APK
All on feature/atlas-4 (already merged by the Library Claude in 4d8ff27c): dedd3bc (Asian Drama), b7c6bc4 (Captain's
Log + Media DNA), 1cbbd57 (Recap / Map / Log Pose / poster), 79cffeb (compile fix). No reader change. No APK from me.
Build: run 49664443719 on 79cffeb (test branch feature/round-11-check, publish off) — composeApp 2409, tsundoku 903,
0 failures. (Run 49660124500 failed only because Robolectric couldn't download its runtime in CI — not code.)
1. Asian Drama (p.2): DramaRepository.schedule no longer holds one lock for the whole load — week and month ranges load
   in parallel (one shared load per range, 30-min freshness), so "Released today / Earlier this week" no longer wait
   behind the month's 70-show load or the Calendar; later visits in the same session show the region's last rows at once
   while refreshing (in-memory; across app restarts would need the models serializable — follow-up). Hero year once.
2. Captain's Log, Modern (p.3/p.5) — new voyage/ModernCaptainsLog.kt (Voyage keeps the old screen): one privacy note;
   All · Movies · TV Shows · Anime · Asian Drama (logCategoryOf = same rules as watchSplit / Media DNA); Week · Month ·
   Year · All time; three shortcuts; Watch activity (history counts, labelled) + recorded time (labelled; the player
   log has only two daily totals, so Movies/TV share one, Anime/Asian Drama share the other — said in How it's
   calculated) + best/current streak (watch only, never reading); last-7-days chart in recorded minutes, scaled to the
   busiest day; When you watch (+ weekends); Top genre + Completion; How it's calculated; Bounties; Media DNA.
   Media DNA in the Log (statsInLog): Hide, All time / 1Y / 6M / 3M, expandable "Genre breakdown · Genre data for X of
   Y titles", Picked for you (3 rows + See all = full list up to 40), Forgotten favourites; compact poster rows (genres +
   saved age, or viewing history); whole row opens the title page. Formats / Watch time / Completion / When you watch no
   longer repeat inside Media DNA.
3. Linked screens: Recap empty state names the period ("No viewing activity this month / this year"), View Captain's
   Log kept. Voyage Map (Modern): "Share of viewing · all time", per row "N episodes · X%", denominator line; Anime and
   Asian Drama are separate episode counts (before: Anime counted all rows incl. movies; Drama counted all rows).
   Log Pose: rows wait for the drama lookup ("Counting your episodes…", no 0/50 flash), "Asian Drama" row, note says
   milestones ≠ the Map's share, note padded above the navigation bar. Wanted Poster: bottom padding = dock + system bar
   + 48 dp. Bounties screen unchanged (already matched p.7).
Data check (p.3): Week = since Monday (Log says "This week (since Monday)"); the chart is always the last 7 days; Map /
Log Pose = all time; recorded time comes from the player log, counts from watch history — each labelled where shown.
NOT checked on any screen yet: everything above (compile + unit tests only). Smoke check in the combined APK: Captain's
Log → change a category and a period → open one Picked for you row (title page opens).
Still needs Jose's Fold: Captain's Log at both sizes vs mockup p.5; Media DNA rows; Recap / Map / Log Pose vs p.6;
Wanted Poster amount + rank above the dock (cover + inner); K-Drama rows on a first and a second visit; "2000" shown once.
NEXT for this Claude: Friends / Watch Together private beta on feature/private-social (after the combined APK).

### ROUND 11 RESULT (Dec 15)
r735 posted (Library side, run 49659875005). Merged feature/round-11-check (Captain's Log, linked screens, Asian Drama)
→ r736 combined, run 49665214387, posted test-visual-r736 (2409 + 906 tests, 0 failures).
Smoke (mugi-screens foldread on r736, all four sizes): manga unread + started and the test novel Ember Road: card →
hold shows the saved text (novel) / full page (manga) → release opens ReaderActivity → Back to the Library: all PASS.
Not emulator-checkable: cold-start lock (needs a PIN), a Captain's Log link (not in the foldread flow).
After r736, unbuilt: reader 8041690a — history counts as started (You're on instead of Not started), 3 s highlight after Back.
Next build will carry them (build_number 737).

## FRIENDS (Dec 15) — separate branch, NOT in the combined APK
Branch feature/friends-beta (atlas-4 + :community from feature/private-social), head 7963ef4; see
docs/FRIENDS_BETA.md on that branch: status, how Watch Together joins the real player, limits, the Cloudflare setup
Jose has to do, and the two-phone check. Build run 49671913996: 2409 / 906 tests, 0 failures; Friends stays hidden
unless MUGI_FRIENDS_SERVER_URL is set. Don't merge into atlas-4 until the two-phone check passes.

## ROUND 12 — Cinema side (r736 handoff, fork on feature/round-12-cinema)
1. Gold-hat (launcher icon) menu: Assistant row still at the end of the hat sheet (FenrirSourceHomeUi hatRows); Sources
   are a group inside that sheet. The standalone `aetherSources` sheet in MainTabsDestination is never opened (dead) —
   the Library Claude owns MugiShell and decides whether Sources needs its own header control.
2. More lists: a "More lists" rail part right after Airing / Airing now (MugiAether.MoreListsPart, dropdown of the
   category's other lists, Back returns to the overview); the old row at the end of both overviews is gone. Rail parts
   drop their icon under 100 dp so four labels fit on the Fold cover. Calendar / Following already open on the
   current category (CinemaCalendar startKind / startWithDrama, MugiFollowingView(category)).
3. Asian Drama: schedule discover pages load in parallel (5 requests together, details at 8 at a time) — faster first
   visit; week and month rows were already independent. "Rerun · EP n" when an older episode is dated in the range
   after a newer one aired (DramaRepository.isRerun). Hero: year once + first genre on one line with the
   rating chip (FenrirHeroPage.compactMeta), tighter gap to Play.
4. Header snap: direction = net movement of the whole gesture with a 12 px dead zone (MugiHeaderScroll.netDirection),
   not the last frame — the 38790 @0:13–0:16 slow return no longer snaps DOWN to "header away". Cinema dock motion
   (MugiFoldDock) left to the Library Claude.
5. Captain's Log: category chips wrap (FlowRow) so all five show on the cover screen; the Activity chart follows the
   period (week by day Mon–Sun, month by week, year by month, all time by year) with a total; Log filters, scroll and
   Media DNA range / genre breakdown / See all are kept while a recommended title is open (ModernLogMemory,
   DnaMemory; reset on the Log's Back). Title page: "Playback unavailable" no longer flashes while the full details
   load (DetailActions playPending); the preview's backdrop stays until the new one has loaded and the title text
   stays until the logo has loaded; the hero gives up height so Play and My list / Mark watched sit above the
   navigation bar.
6. Recap: Back is pinned above the list (no longer scrolls away). Map / Log Pose unchanged from ROUND 11.
7. Settings: end-of-list gap above the island 6 → 28 dp (SettingsEndGap). Privacy & Safety / Advanced switch code read
   through — no fault found statically (ReadingPrivacy behaviour not touched). Rediscover with unread counts lives in
   the reader (MugiRediscoverRead.kt) → Library Claude.
Needs Jose's Fold: header return-to-top (fast + slow), More lists on the cover rail, K-Drama first visit, Log chips
on the cover, Media DNA → title → Back, title page Play row on the inner screen.
Build: run 49775222547 green (2414 / 906 tests, 0 failures) at d147650fb.

## ROUND 13 (Dec 17) — Continue Reading per shelf + Private Library mode parity (reader 1301d961)
Owner asked (after r750): Continue Reading shows one book; should follow History, several books, manga only on Manga ("like before");
Browse/Updates/History and Rediscover rows also in private mode, Private Library looks like the regular one; where unsaved reads in
private mode go (history/stats). Agreed plan + 4 extras, all in reader commit 1301d961:
- DONE Continue Reading: unsaved books return on shelves of their type (continueShelfType from contentType or name; continueUnsavedBelongs:
  sorter shelf wins, else same type; custom shelves saved-only). Cause of "one book": since r634 unsaved books were only under All.
- DONE Private Library mode rows: MugiLibraryShortcuts(secret) + MugiShelfChips(secret) red rail (MugiGlassRail secret); Rediscover/For You
  private-only lists (For You private rows memory-only, never saved); Updates now uses Vault.currentView().filter like History.
- DONE Reader init: mugiKeepUnsavedPrivate — unsaved book opened in Private Library mode -> Vault.addNow before any history write.
- DONE Stats: filtered by view; reading time split (mugiStatsDuration). Companion/Atlas already skip private. Captain's Log (app side) NOT checked.
- DONE Make private: History long-press dialog button; Continue Reading manage list "Private".
- DONE Source lists: mugiShownFavorite hides In-library badge/dim for private books outside private mode; red badge inside.
- Verified (code read): private mode does not switch off in Browse/source (only lock clears _secretView).
- POSTED r751 (run 49955748349, green). Owner: still one card -> cause was Modern rendering entries.first() only (r720 single-card). Fixed: Modern uses the pager again (r752).
- r752 posted (Continue Reading pager in Modern). Then owner approved the category row mockups (pill, counts, dots, fade, star button D
  opening an all-shelves panel; first four tabs must fit on the outer screen). Built in MugiHorizon.kt MugiFoldCategoryTabs /
  MugiShelvesStar / MugiShelvesPanel -> r753 posted (run 50041755746, green after one runner rerun).
- r754: partly visible category tabs hidden until slid into view (run 50073161360, green).
- ROUND 14 started (Dec 17): 1 Continue peek thinner, 2 Captain's Log private check, 3 red marks on source pages in private mode, 4 pill glow clip + hidden tab taps. Whatever is unchecked below is left for the next Claude.
  - DONE 1 peek (MugiReadingCard contentPadding start 12 / end 24 in Modern); DONE 3 (MugiDiscoverTab accents + BrowseSourceScreen
    red colorScheme in private mode); DONE 4 (pill glow room, hidden tabs not tappable).
  - 2 Captain's Log: no change needed. Modern Captain's Log is Cinema-only, and VoyageBridge.readSnapshot is never wired, so no
    reading (private or not) reaches Voyage stats. If reading is ever wired in, filter Vault private ids on the reader side.
  - r755 posted (run 50100453682, green). Round 14 complete.
- r756: long-press on the star opens Sort (owner choice 1).
- ROUND 15 (Dec 17): owner 39268/39271. Done in reader: AppBar scrolledContainerColor = backgroundColor (chip row "black band");
  HistoryFilter/UpdatesFilter MANHWA + MANHUA (MugiMetadata kind; unknown kind stays under Manga); red accent in private mode via
  HomeScreen colorScheme + MugiScreenColors.Accent/OnAccent + MugiBrowse Gold*. Build r757.
  OPEN (owner not yet answered): recordings go black between tabs in private mode = FLAG_SECURE toggled only by the Library
  (MugiLibraryModeEffects); private History was visible in the recording. Proposed: keep FLAG_SECURE on for all of Read while
  Vault.unlocked, plus a Privacy setting to allow recordings. r757 posted (run 50136514051, green).
  - Shield: owner said yes. HomeScreen DisposableEffect(FLAG_SECURE while Vault.unlocked && !allowRecording); Vault.allowRecording pref allow_private_recording; switch in both Read privacy lists (PrivateLibrary.kt). r758 posted (run 50144782002, green).
- ROUND 16 (Dec 17, owner 39279/39281 mockups): 1 Watch home source title (big bold source name like the Read "Library" title,
  round dropdown button, cyan square letter badge + gray "<extension> source · tap to switch"; all open the existing source picker
  — composeApp, Modern Aether header: MugiShell.kt MugiModernHeader / FenrirWordmarkSourceButton, source names via
  FenrirSourceHome.selected + FenrirSourceHomeUi picker); 2 Home button instead of Watch on Browse/Updates/History/Settings in Read
  (reader MugiReadClearWater ClearWaterReadBar; Library keeps Watch; goes back to Library home); 3 History chips All, Manga, Novel,
  Manhwa, Manhua compact on one row, no scroll (reader HistoryScreen). Don't change anything else on these screens.
  r759 posted (run 50153173075, green): items 1-3 done. LATER round: plugin updates — Update all, daily background check + notification, optional auto-update for trusted repos
  (Aniyomi only when same signer). Code: reader animeext/AniyomiExtensions.kt, app androidApp readmode/CloudStreamPluginHost.kt.
- ROUND 17 (Dec 17): Updates chips like History; Update extensions button in the Library Sources panel (MugiQuickSources.kt, MugiExtensionUpdates; APK extensions only, JS plugins still via Manage extensions). r760 posted (run 50160449499, green).
- r761 posted (run 50166654801, green): JS novel plugins included in the Sources panel Update extensions button.
- r762 posted (run 50174673459, green): category row spacing (mugiTabGap in MugiHorizon.kt: fitting tabs share spare room; star no longer has a gap before it).
- ROUND 16 LATER round — plugin updates (Dec 17, owner asked; reader 8e48375d):
  - Update all: Settings → Sources "Plugin updates" card (CloudStream + Aniyomi together) and an "N updates available · Update all"
    card at the top of each plugin list (FenrirPluginScreens FenrirUpdateAllCard). Hosts update one after another (updateAll).
  - Daily background check + notification: FenrirPluginUpdateNotifier / FenrirPluginUpdateWorker (composeApp androidMain, WorkManager
    every 24 h with internet, channel "Plugin updates", same list never announced twice). Switch "Check every day" in the Sources card
    (pref fenrir_plugin_update_notify/enabled, on by default). "Check now" when nothing is pending. Logic + texts: FenrirPluginUpdates (unit-tested).
  - Optional auto-update per repository: "Auto-update off/on" chip on each repository row (FenrirAutoUpdateRepos, per profile + kind,
    off by default). Aniyomi: AniyomiExtensions.updateNow(requireSameSigner = true) refuses a file signed by another key (AniyomiSigner, tested);
    manual Update / Update all keep the old behaviour.
  - Not covered: Read-side manga extensions / JS novel plugins (already have their own check: MugiUpdateCheckJob + Sources panel button, r760/r761).
- Dramas slow to load (Dec 17, owner): Asian Drama overview fired the week and month schedules together (~5 discover + up to 70 show
  details + their seasons each), downloading the same shows twice at the same time. Now (DramaRepository): one shared download per show
  and per season (in-flight sharing, caches under one lock — they were plain HashMaps written from several threads), the month waits for
  the week (Released today / this week appear first; month reuses them), seasons skipped when last/next episode dates prove nothing airs in
  the range (mayAirInRange, tested), Coming soon / Networks / Genres pages and keyword lookups load in parallel. Not measured on the Fold.
- BETA r790 POSTED (Dec 17, run 50181894802, green: 2427 app + 921 reader tests, 0 failures) as a real MugiVerse beta
  (tag fenrir-1.1.0-beta.3-r790, offered by the in-app updater to phones with "Get beta builds"), not a test-visual pre-release —
  owner asked for a beta. Plugin updates + drama loading need checking on the Fold.
  Note: fenrir-build keeps the 5 newest fenrir- releases; test-build-post.yml compares against fenrir-1.1.0-beta.3-r649, which will be
  deleted after a few more fenrir betas (then change that tag in test-build-post.yml).
- Dec 17 crash (owner's log on r790, Fold): novel reader closed on a two-finger touch — NestedScrollView.onTouchEvent getY(-1)
  "invalid pointerIndex -1" on POINTER_UP (NovelViewer scrollView). Fixed in reader 826ec716: onTouchEvent / onInterceptTouchEvent
  drop such a touch instead of crashing. Beta r791 built for it.
- Dec 17 (owner on r791, Fold unfolded): novel pages wouldn't turn at all with one finger. Cause: two pages side by side (spread) —
  the right-hand SpreadMirror took no touches and the tap zones (x / container.width) only ever saw the left half, so NEXT never
  fired. Fixed in reader e5e35640: SpreadMirror forwards its touches to the scroll view's handling in reader coordinates. r792.
  Landscape: owner says the Watch header and Continue Reading don't match the Library (Watch tabs/rail capped at 600 dp and centred,
  Library rails full width; Continue Reading card narrower than the rails). Mockups shown, waiting for approval before coding.
- Dec 17 landscape (owner): Watch tabs + tools rail full width like the Library rails (MugiAether, no 600 dp cap) — approved, in r793.
  Continue Reading on wide screens: owner rejected two-cards / "Up next" / taller hero; chose A = carousel. Reader cad42df4
  (MugiReadingCard): Modern, 2+ books, width >= 760 dp -> pager full width, card 620 dp centred, neighbours peek both sides
  dimmed (alpha 1 - 0.45·distance on top of readingCardMotion). Cover screen unchanged. r794.
