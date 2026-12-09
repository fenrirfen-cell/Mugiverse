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
