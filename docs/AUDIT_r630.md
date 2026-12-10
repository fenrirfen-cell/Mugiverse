# Audit of all three Claude sessions against r630 (2026-12-09)

r630 = read-mode @ 89065a541 (tsundoku @ 794ab00e2). Checked by commit content (patch / file diff), not by branch names.

## Completed and released (in r630)
- Claude 1 (main): Modern Liquid Glass (island, covers, panels, shared tokens + parity check), Library category
  turn + scroll-linked compact header, Reading Atlas progress states / Fix a match / Data sources, Book matches
  Modern, profiles, Browse/Sources health UI, Settings/Updates/My List/Search glass, Atlas kit (Discovery tiles,
  Universe map with zoom/pan, Story Memory, Story Bridge, Catch-Up Planner incl. open-from-schedule, Library tool
  pages), compact Continue Reading on wide screens, plain placeholder covers.
- Claude 2: source health (feature/source-health), book identification in full (all tsundoku commits of
  feature/book-identity are in r630), Atlas ordering engine (atlas/order), Atlas expansion engines.
- Older Dec 7–8 branches (modern/*, atlas/*): their engine/data changes are in r630; UI parts were superseded by
  later approved redesigns. modern/finish "story-order track" was replaced by Claude 2's ordering engine.
- Voyage locked ("Coming soon"); Community/Friends not in the app.

## Completed but not merged
- Claude 3 — feature/private-social (Friends; 29 commits, CI green) and feature/community (public Community +
  Watch Party; 19 commits, PAUSED by Jose). Separate module/server; waiting for Jose's approval by design.
- Claude 2 — docs only: newer docs/BOOK_IDENTITY.md sections (provider registry table, optional sign-in proposal).

## Partially completed
- Friends integration into the app (Claude 3 → main Claude, after approval): disable legacy Nuvio Watch Party in
  all builds (NOT done in r630 — features/party is still present and active), CommunityHost adapter, entry
  points, RuntimePartyPlayer/SourceFacts, stream storage policy. See docs/FRIENDS_MAIN_APP_CHANGES.md (branch).
- Reading Atlas: no "Source-only" story state in the UI yet (engine now supports it); titles still AniList's,
  not BookMatchRules.displayName.
- Library-side kit pages (Universe/Bridge/Planner) use the kit glass but not the full kit layouts.

## Not started (proposals awaiting approval)
- Claude 2: optional tracker sign-in for identification; Webnovel/Novel Updates/Royal Road plugin metadata;
  Story Intelligence without AniList. Knowledge Base PRs #1–#4 (mugiverse-kb) not merged/bundled.
- Claude 3: deployment, Turnstile key, legal review, avatar art, private tester setup.
- Atlas kit README item 8 ("0/16 entries vs episode 1 watched" label) — not investigated.

## Remaining bugs / risks
- Legacy Nuvio Watch Party still reachable (Claude 3 asks to disable it in all builds).
- Emulator default renderer (swiftshader) dies; use gpu=swangle_indirect. Not an app bug.
- Live catalog answers for book identification untested (no network in CI).

## Needs real-device testing (Fold 8)
- Atlas kit screens with real watch history (Universe zoom/pan + page scroll, Memory, Bridge, Planner open).
- Category turn while swiping; compact header; island on Fold inner; Continue Reading card on Fold inner.
- Book identification accuracy on the real library; Book matches Confirm/Not this/Choose.
- Source health statuses with real sources.

## Approved round (owner, 2026-12-09 09:57) — ownership and status
Claude 1 (design/UI) — done on integrate/atlas, built in the next release:
- Release Radar 2.0 (compact filters, next-release card, groups, no duplicate titles, ⋮ menu with Undo, bell reminder).
- Library Universe / Story Bridge / Planner on the full kit layouts.
- Reading Atlas: "Source only" count; related works named in the book's own language (BookMatchRules.displayName).
- 0/16 label: Atlas counted only finished entries; begun entries now show "in progress" (AtlasProgress.started).
- Legacy Nuvio Watch Party off in every build (LEGACY_WATCH_PARTY_ENABLED = false; no request; entry points hidden;
  invite links inert; code kept; LegacyWatchPartyOffTest).
Claude 2 (data/engines) — NOT started by Claude 1, his to do: live catalogue verification (respect limits);
  Webnovel / Novel Updates / Royal Road identification via installed plugins; Atlas story features without AniList
  (never fabricate); explain KB #1–#4 and optional tracker sign-in to the owner BEFORE implementing.
  All enrichment async + cached; never block opening books, chapters, browsing, search or playback.
  Files Claude 1 touched in his area: AtlasGraph.kt (AtlasProgress.started, display only), MugiReadingAtlas.kt
  (title choice via his displayName; native title in the AniList query).
Claude 3 (community): stay paused; branches feature/private-social and feature/community preserved, not merged.

## Round 3 (owner, 2026-12-09 11:13) — Claude 1 status
- Done on integrate/atlas: compact Modern Continue Reading (≈⅓ shorter; horizontal band on wide screens; book-open
  Resume icon; whole-book progress labelled), Rediscover as a glass row under the card (hidden when empty; History
  separate). Release Radar 2.0, Library kit layouts, source-only, original-language titles, progress labels kept.
- Infuse test (ExternalPlaybackProgressTest.infuseReturnIsSavedForItsOriginalProfile): failed twice, then PASSED on
  the same production code (diag/infuse run 48346547650) → intermittent, not caused by these changes. Assertions are
  unchanged; diagnostic messages added (active profile, local slot, profile-99 payload, UI entries) so the next
  failure shows the shared state. Suspected cause: background coroutines of WatchProgressRepository from earlier
  tests in the same JVM; NOT confirmed, no production change made.
- Claude 2 / Claude 3: unchanged from the previous section (Claude 2's engine work is his; Claude 3 paused).

## After r634 (owner, 12:16) — Claude 1, on integrate/atlas, not released (waiting for the owner's visual feedback)
- Rediscover row shows whenever it has eligible stories, including when Continue Reading is empty (regular Library only).
- Island inset: HomeScreen provides LocalMugiIslandInset (nav bar + 90dp × island shown) to the tabs that run behind
  the island; the Library grid now ends above it (was a fixed 12dp). List mode already had its own bottom padding.
- Infuse test: assertions intact, diagnostic messages kept; still considered intermittent / unresolved.
## Library fixes after r634 (Claude 3, 2026-12-09) — branch fix/library-r634 (app) + fix/library-r634 (tsundoku)
Base: r634 (read-mode 5f8e04d7, tsundoku af2ddddb). tsundoku commit a68279ecc (local; push pending owner's access
decision). Claude 3 owns this round only; no engine code of Claude 2 touched (SmartCategories, identification, Atlas).
- Continue Reading filtering: a category shows only saved books assigned to it (existing category assignments are the
  only source of truth; the auto-sorter is no longer used for unsaved books). Unsaved books appear only under All.
  "All" = no categories, a single page, or your own category named "All". Root cause of "manga under Novels": unsaved
  books the sorter wasn't sure about went to the first tab. While a category's queue loads, no other category's books
  are shown (old "last loaded card" fallback removed); cache keyed by membership too.
- Rediscover: moved out of the card into LibraryContent right under the Continue Reading slot → stays when Continue
  Reading is empty; visible only when eligible stories exist; cached per profile (no pop-in); never in Secret mode;
  private books still excluded by Vault.isPrivate. History unchanged.
- Card height: Modern title always reserves two lines; dots row kept for a single book.
- Shelf turn: the approved drum (mugiShelfTurn) kept; books now also turn on their own spine (bookTurnYaw, ≤22°,
  0 at rest, off with reduced motion); the per-book dark overlay is gone. Continue Reading carousel unchanged.
- Responsive: compact horizontal band whenever the window is ≥600 dp (unfolded Fold, tablet, landscape) or the card
  ≥520 dp; Continue slot height memory per width (no folded-height gap after unfolding) and only while loading.
- Bottom insets: Library page padding and floating bars use the island's measured height (MugiReadBarSpace) via
  mugiIslandBottomInset(), fallback 104 dp + navigation bar before the first measurement.
- Not verified on device / not done: scrolling glitch at the very top (needs the r634 recording, not attached);
  the approved Fold mockup (not attached) — compared against code only; no build run locally (no Android SDK here).

## Checkpoint (Claude 1, 2026-12-09 ~14:30) — integrate/atlas ready, NOT released (needs owner approval)
- Integrated: feature/library-r634 (Continue Reading by real category membership, Rediscover placed by LibraryContent,
  steady card height) and engine/r634 (novel plugins, doujinshi safeguard, story info without AniList). Fixed their
  compile error (maxWidth out of scope in LibraryContent). Removed my duplicate Rediscover calls from the card.
- Combined build + full tests: run 48373235654 — success (Infuse test passed; assertions and diagnostics intact).
- To release after approval: fast-forward tsundoku nuvio-embed and app read-mode to integrate/atlas, then
  `gh workflow run fenrir-build.yml --ref read-mode -f force=true -f beta=true`.
- Visual checks (Rediscover, island insets, Continue Reading, Radar, Atlas) left to the owner's Fold and tablet.

## RELEASED r645 (2026-12-09 19:35 UTC) — read-mode @ 48edc5eb4; development PAUSED until the owner finishes testing
Included: Library fixes after r634, compact Continue Reading, Rediscover row (shown whenever eligible), island bottom
inset, Release Radar 2.0, Library Atlas kit layouts, source-only, original-language titles, progress labels, legacy
Watch Party off, book identification (multi-catalog, live-verified), novel plugins (Novel Updates / Webnovel /
Royal Road, background + cached), story information without AniList, doujinshi safeguard.
OUTSTANDING (Claude 2, awaiting owner approval; not implemented): Knowledge Base PRs #1–#4 bundle; read-only tracker
list matching (optional sign-in). Accuracy on the real library still to be measured.
Infuse test: intermittent, unresolved (diagnostics in place). Voyage locked; Friends/Community paused (Claude 3).

## Correction (owner, 14:45)
- Read-only tracker list matching is DONE by Claude 2 on engine/r634 (his build: 2,263 Cinema + 725 Library tests,
  0 failures). KB PRs #1–#4 merge + offline bundle APPROVED by the owner.
- Not in r645: tsundoku engine/r634 commits 11bff5d23 (read-only tracker lists), e3e1b5978, 46b429676 (KB v16 bundle),
  95815796b (story connections without AniList). Claude 1 waits for Claude 2's final handoff and exact commits before
  integrating; nothing to implement on Claude 1's side.

## Bug list for the next combined build (after r645) — Claude 1
- [done on integrate/atlas, NOT built yet] Profile security dialogs in Modern Liquid Glass: owner PIN set/confirm,
  enter PIN, change PIN (NewPinDialog), incorrect PIN, owner recovery — shared MugiSecureDialog + MugiSecureField
  (mugi/MugiSecureDialogs.kt): smoked glass panel, shared edge, ice accents, explicit light text in fields; each
  validation message now sits under its own field ("New PIN: use 4–8 digits", "Repeat PIN doesn't match the new
  PIN", recovery code errors under the code). Voyage keeps the Material dialog. PIN checks, storage, lockout and
  profile data unchanged.
- New PIN field: no state bug found in code (values kept in remember inside the dialog); the likely cause of an
  "empty" field was the Material dialog's default text colours on the Modern dark theme — fields now set their
  text/label/cursor colours explicitly. Verify on the Fold.
- Not changed: Nuvio's cloud-profile PinEntryDialog/PinSetupDialog (features/profiles) use the app-wide
  DialogSurface; restyling that would change every dialog in the app — left for an explicit decision.

## Combined round after r645 (Claude 1, 2026-12-09) — on integrate/atlas, waiting for the owner's release approval
- OWNER PIN (functional): root cause found in Settings → Family controls: the owner was read once and remembered, so
  after "Set an owner PIN first" it still had hasPin = false and asked again every time; and Manage profiles opened
  from Settings had no Add profile. Fixed (re-read after changes; Add profile offered there). Set PIN is enabled only
  for matching 4–8 digits (MugiPinRules); messages under their own field; the one-time recovery code shows above any
  page opened right after. Store logic unchanged. Tests: OwnerPinFlowTest (composeApp) and
  (a store-level test in tsundoku was removed: its JVM tests have no Robolectric and android.jar stubs org.json; to add later).
- Modern dialogs: MugiSecureDialog/MugiSecureField for the local PIN dialogs; the shared DialogSurface (Nuvio
  cloud-profile PIN and other dialogs on it) gets the glass panel in Modern only. Remaining (not done): a full pass
  over every other dialog type (selection menus, loading, delete/reset confirmations built on plain AlertDialog).
- Integrated Claude 2 final engine/r634: tsundoku 11bff5d23, e3e1b5978, 46b429676 (KB v16 data; licences in
  mugi_kb/v1/index.json "licenses" + "attribution"), 95815796b; app 228efb0e0..d8c9adc95.
- Infuse playback test: still recorded as intermittent / unresolved.

## RELEASED (owner-approved, 2026-12-09 ~16:40) — see the release tag below; Claude 1 PAUSED until usage resets
- KB licences verified: assets/licenses/kb_anime-offline-database-ODbL.txt, kb_dango-community-mapping-MIT.txt,
  kb_wikipedia-CC-BY-SA-4.0-notice.txt (+ "licenses"/"attribution" in mugi_kb/v1/index.json). Earlier note saying
  there were no licence files was wrong.
- To verify on the Fold: owner PIN persists after restart, update from r645 keeps profiles/settings, recovery code
  flow, Add profile from Settings. Infuse playback test: intermittent, unresolved.
- Open polish: remaining Modern dialogs (selection menus, loading, delete/reset confirmations on plain AlertDialog);
  tsundoku store-level PIN test needs Robolectric.

## Integration review of engine/combined (Claude 1, 2026-12-10) — merged into integrate/atlas, NOT released
Read beyond the tests (spot review, not a full audit of 9.9k lines):
- Secret backup (MugiSecretBox): AES-256-GCM, PBKDF2-SHA256 310k rounds, random salt/nonce, header authenticated,
  wrong password vs damaged reported without leaking; password never stored. Sound.
- Regular backup: Secret Library books filtered out (Vault.isPrivate) on both pages; Mugi settings stores are an
  allow-list with a key filter (pin/password/secret/token/recovery/credential/debrid/apikey); the vault UI store
  holds only a dismissed-card flag. Backups write to a temp/.part file and replace/rotate only after success.
- Restore: per-book Mugi data mapped by chapter link (ids change); failures listed per title, not silent.
- Profile isolation (MugiProfileData): owner keeps original files; legacy shared entries move only when exactly one
  profile's database has the book, else quarantine (kept, unread). Copy-then-remove with commit; restartable.
  Note: the work-info cache is deleted (not quarantined) when unattributable — it's a rebuildable cache, fine.
- Migration (MigrationAlignment/MigrationPrivacy): only reliable pairs carry read state; private → public merge
  refused, target flagged private first. Sound.
- Claude 2 ↔ Claude 3: engine/combined merged into integrate/atlas with no conflicts; Classic Atlas kept in settings.
KB PR #6 (Wikidata franchises, CC0) — reviewed, NOT merged. Fix before merging:
  1. tools/wikidata_franchise.py drops franchises whose English label starts with "Q" (meant to drop unlabeled Q-ids):
     a real "Queen's Blade" etc. would vanish. Use re.fullmatch(r"Q\d+", label).
  2. A work with several P179 values gets whichever row comes first (order not guaranteed) — make it deterministic
     (e.g. lowest Q-id or keep all).
  Licence/attribution entries are correct (CC0, listed in index.json).
