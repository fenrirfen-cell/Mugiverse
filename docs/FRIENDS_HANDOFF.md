# MugiVerse Friends (private social): handoff (feature/private-social)

Branch `feature/private-social`, created from the completed Community snapshot
(`feature/community` at 7ac89e9a, preserved unchanged). Nothing is merged, deployed, released or paid
for; no Cloudflare or other external account exists. Friends is **off by default** and **not linked
into the app**. Only these paths changed: `community/`, `community-server/`, `community-site/`,
`community-legal/`, `docs/COMMUNITY_*.md`, `docs/FRIENDS_HANDOFF.md`,
`.github/workflows/community-checks.yml` (also runs on this branch). Atlas, Knowledge Base,
source-health, plugin settings, Smart Sort, Voyage, the island, compass, logo and gestures: untouched.

## What was built

### Server (`community-server/`, Cloudflare Workers Free design)
- **Private-only mode** (`config.privateOnly`, default true): public rooms, lounges, discovery, public
  story rooms and Mature are switched off on the server (404); the code is kept.
- **Owner feature switches** (`PUT /v1/mod/features`, fresh passkey, audited): registration and
  invitations, messages, groups, Story Rooms, Watch Party, Reading Together, all. No APK needed.
- **Invitations:** owner-only; optional per-member allowance (`PUT /v1/mod/member-invites`, default 0).
- **Slurs blocked privately:** 422 `blocked_hate` with spans for the sender; no report, no evidence,
  no strike, nothing stored or logged. "puto" removed from built-ins; "maricón" stays. Review-tier
  words are delivered. Built-ins can't be weakened.
- **No staff powers in private chats:** staff see only what members see, and only as members;
  moderator room tools return 404 for private chats; nothing is held for review.
- **Reports with reporter-chosen evidence:** the selected message (default), up to 9 picked
  messages, or an explicitly authorized run (≤30); `POST /v1/reports/preview` shows exactly what will
  be sent; the server reads the messages itself (membership checked), seals them with an HMAC, and
  every staff view of a report is written to the audit log. Party chat stays reportable until it's
  deleted.
- **Friends:** 75-bit friend codes (QR content `MUGIFRIEND:<code>`), 10 lookups/hour and 30/day,
  two-step requests, mutual auto-accept, rotation, remove, block (ends friendship), mute; presence
  off by default, friends see only "active recently".
- **Conversations:** DMs (friends only, one per pair), groups (≤20), Story Rooms (any story incl.
  original web novels, several per title, pins, goals, roles, spoiler mode), Reading Together;
  members only; leave, remove, roles, hand-over, delete for everyone.
- **Retention:** DMs/groups/reading 90 days (Room alarm); Story Rooms notice at 11 months and
  deletion at 12 months idle; party chat 24 h after the end; deletion wipes messages but report
  evidence stays; account deletion removes friendships and memberships.
- **Title cards:** metadata only (format, title, author, year, public catalog id), private chats only.
- **Watch Party:** friend invitations and invitation list, friends-only code joins, schedules (≤14
  days), emoji reactions over the socket, `unsupported` status, server-side same/different version
  from rounded video length (never shared).
- **Live sockets for chats** check membership; removed members' sockets are closed.

### App module (`community/`)
- `SourceEligibility` (on device): source type + plugin adult flag + catalog id and adult flag +
  requested/resolved hosts + mirror paths + dedicated-storage-plugin signals; fails closed; no pass
  for plugin names. Mixed plugins keep their eligible streams.
- `WatchPartySession`: `attachPlayer(player, checkSource(key, facts))`, `updateSource` on every
  source change. Sync runs only while the player's `sourceKey` matches the checked key, so a stale
  "supported" result can't sync a newly selected source; no position is sent meanwhile. Six
  statuses, manual timing ±60 s, resync, reactions.
- Friends UI: Friends home (Chats / Friends / Watch Party), codes, QR (ZXing; camera only on Scan),
  manual entry, requests, presence toggle, chats list without previews, conversation screen (shared
  with rooms) with pins, reading bar, title cards, strict spoilers, evidence report flow; chat details;
  new group / Story Room / Reading Together; sharing screen (send, recommend, discuss, read together,
  watch party); party start with friend invites and schedule; party screen with sync status, timing,
  reactions and invites; player overlay with collapsible controls and `WatchPartySideChat` for wide
  screens; two-pane Friends on tablets, unfolded Folds and landscape.
- Moderation Center: feature switches page, evidence view with seal check, hate page rewritten for
  blocking (no flag inbox).
- Export is saved through `CommunityHost.saveExport` as a local file (never the share sheet).

### Docs and legal
- `docs/COMMUNITY_INTEGRATION.md`: host, entry points (Profile on Cinema and Library, title pages),
  player adapter, **SourceFacts mapping**, legacy party removal, notifications without Firebase.
- `community-legal/*`: rewritten for Friends (draft3): no end-to-end encryption disclosed, retention,
  reporting, no external sharing, Watch Party limits.

## Guarantees covered by automated tests (`test/moderation-privacy.test.ts` and others)
- The owner, fully confirmed, can't open, list, lock or join any unreported conversation; there is
  no staff conversation route; staff views contain no chat text.
- A report holds only the selected message, picked messages (never from another chat) and an
  explicitly authorized range; the reporter can't supply text.
- Reporting (and deciding a report) never opens the chat or later messages.
- Blocked slurs (including disguised and spaced forms) aren't stored in any table, aren't printed
  to logs, create no report or strike; ordinary cursing is delivered.
- Every staff view of report evidence is audited with the staff alias, without the text.
- Original web novels: share, recommend, Story Room and Reading Together without a catalog id;
  only metadata accepted.
- Watch Party: stale results can't sync a new source; source details, keys and plugin data never
  appear in outgoing messages.

## Tests
- Server: `npm test` in `community-server/` (Node 22). Private mode, switches, invitations, staff
  limits, evidence reports, friends, presence, DMs, groups, Story Rooms, Reading Together, cards,
  retention, Watch Party invitations/reactions/versions, plus all earlier tests.
- App: `:community:testAndroidHostTest` in CI: eligibility (Drive/OneDrive/Dropbox/MEGA and mirrors,
  personal media, Debrid "my files", adult flags, missing flags), canary leakage (hosts, tokens, file
  names never reach the server), switching sources, reactions, timing, plus earlier sync tests.
- No emulator testing (as asked).

## Coordination with the main Claude
- **Everything the app needs is in `docs/FRIENDS_MAIN_APP_CHANGES.md`** (recommendations; nothing
  app-wide was changed from this branch).
- **Legacy Nuvio Watch Party** (`features/party`): disable in **all** builds (constant, guards before
  any network call, entry points and deep link inert, shared-link playback inert); keep the code
  until Friends' Watch Party is verified. Not touched from this branch.
- **Drive/personal storage:** stream-level policy using the shared classifier; dedicated storage
  plugins excluded; policy exclusions never count as plugin failures, never touch source-health,
  auto-disable, recovery or Smart Sort.
- **Player and source adapters:** `docs/COMMUNITY_INTEGRATION.md` §4 (RuntimePartyPlayer, SourceFacts
  from `StreamItem`, plugin manifests and catalog metadata).
- **Entry points:** Profile → Friends on Cinema and Library; "Share/Discuss with friends" and "Watch
  together" on title pages; never for Secret Library, local files or downloads.

## Limitations (also told to Jose)
- Adult plugin flags are self-declared; Nuvio plugins have none. Title-level catalog flags carry most
  of the weight; titles without a public id or adult check aren't synced.
- File hosts can hide behind proxies, workers and CDNs; host lists and path patterns are one signal
  among several. A modified app can skip every client-side check.
- Messages are not end-to-end encrypted (disclosed).
- `CAMERA` permission is merged by the scanner library (requested only on Scan).
- Not yet done: device testing, deployment, real Turnstile key, legal review, avatar art.

## Checkpoint (9 December 2026, paused for usage limits)

**Latest tested commits** (CI `community-checks` green on each):
- `feature/private-social` @ `43a05aa9`: server 101 tests, typecheck, Worker dry-run, site build,
  `:community` compile and host tests (incl. FriendsTest, SourceEligibilityTest).
- `feature/community` @ `7ac89e9a`: public Community snapshot, preserved unchanged.
- Base: `read-mode` @ `c1e5995d` (read-only reference for app class names).
- Local tag `community-paused-2026-12-09` exists only locally (push was refused by policy; not retried).

**Done, no need to re-investigate:**
- Legacy party data flows confirmed (`PartyApi` sends `p_device_id`, `linkProfile`; `PartyStream`
  carries url, headers, response_headers, addon name/id, filename). Fix plan: `FRIENDS_MAIN_APP_CHANGES.md` §A.
- No Drive-specific code in the app; Drive arrives via ordinary plugins. `FenrirSourceHealth` checks
  plugin home/search only, not streams. Stream policy plan: `FRIENDS_MAIN_APP_CHANGES.md` §B.
- Sign-up uses the approved neutral age question (month/year checked once, not stored); legal
  drafts match. Switching to a checkbox is Jose's decision (not changed).
- Smoke test passed against a local in-memory server (live WebSocket step skipped locally).

**Remaining integration requirements (main Claude, after Jose approves):**
1. Disable the legacy Nuvio Watch Party in all builds; keep code; add the zero-request tests (§A).
2. `CommunityHost` adapter, entry points (Profile → Friends on Cinema and Library; title pages),
   `saveExport` via Storage Access Framework only (`COMMUNITY_INTEGRATION.md` §2–3).
3. `RuntimePartyPlayer` with `sourceKey`; `SourceFacts` mapping; `checkSource` before sync and
   `updateSource` on every source change (`COMMUNITY_INTEGRATION.md` §4).
4. Stream-level storage policy shared with Friends; policy exclusions never counted as plugin
   failures; source-health, auto-disable, recovery and Smart Sort unchanged (§B).
5. Friends off by default; server URL only in the private test build; public Community stays off.

**Remaining security requirements before real testers:**
- Real free Turnstile widget; approved US tester locations; contact email; legal review
  (drafts keep their placeholders until approved).
- Owner: 2 passkeys + offline recovery code; audit check passes; emergency switch tested.
- Device test of eligibility (Drive/personal source shows "Unsupported source"; switching back resyncs).
- Confirm on device: camera requested only on Scan; export never opens the share sheet;
  Friends hidden while the Secret Library is open.

**Resume here:** wait for Jose's approval to (a) hand `FRIENDS_MAIN_APP_CHANGES.md` to the main
Claude, and (b) start the free private test (`COMMUNITY_TEST_SETUP.md`, fictional accounts first).
No half-finished work on either branch.
