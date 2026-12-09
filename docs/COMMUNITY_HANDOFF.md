# MugiVerse Community and Watch Party: handoff (feature/community)

> **Current direction:** public Community is on hold. Private social work (MugiVerse Friends)
> continues on `feature/private-social`; see `docs/FRIENDS_HANDOFF.md`. This file describes the
> public Community snapshot kept on `feature/community`.

> **PAUSED on 9 December 2026 by Jose** (only one person uses MugiVerse right now). Resume when
> MugiVerse has more users and the core app is stable. Nothing is merged, deployed, released or
> paid for; no Cloudflare or other external account exists. Community is **off by default** and
> **not linked into the app**. Keep all of this code and its assets; don't delete or merge without
> Jose's approval.

Branch `feature/community` (head 3ae26f8a before this update), based on `read-mode` c1e5995d.
Only Community paths changed: `community/`, `community-server/`, `community-site/`,
`community-legal/`, `docs/COMMUNITY_*.md`, `.github/workflows/community-checks.yml`, and one line
in `settings.gradle.kts` (`include(":community")`). Tsundoku and its pointer are untouched.

## Where to resume (in this order)

There is **no half-finished work**: every item below is complete and tested as far as possible
without a deployment or a phone. The next steps are new work that needs Jose's approval.

1. **Re-check the world first:** Cloudflare free-plan limits and the Durable Object WebSocket rules
   (`docs/COMMUNITY_TEST_SETUP.md` has the figures used, from December 2026), the US state
   age-verification and social media laws (see "Legal status" below), and rebase or merge
   `read-mode` changes into this branch (expect a conflict only in `settings.gradle.kts`).
2. **Private test deployment (needs approval, free):** follow `docs/COMMUNITY_TEST_SETUP.md`
   (Jose creates the free Cloudflare account; neutral subdomain and project names; test-build
   signing fingerprint; fictional users first; smoke test).
3. **Main-app integration (main Claude, needs approval):** `docs/COMMUNITY_INTEGRATION.md`
   (host adapter, player adapter, entry points, build flags, hide the legacy Nuvio Watch Party).
4. **Before real testers:** real (free) Turnstile widget, approved US tester locations, contact
   email, legal review of the drafts, owner passkeys and recovery code on real devices.
5. **Later phases:** party chat messages pushed over the live connection (cuts requests 5–8×),
   keyboard GIFs via GIPHY ids (G/PG only), original animated stickers (Jose's art), polls and
   suggestions.

## Status (everything built; device testing not done)

| Area | Status | Tests |
|---|---|---|
| Anonymous, pseudonymous accounts (Keystore device key, 12-hour sessions, sign out everywhere) | done | server |
| Recovery phrase (12 words, shown once, only a peppered hash stored) | done | server |
| Neutral age question (birth year/month checked once, never stored; under-18 lock per device key) | done | server |
| Mature Community (18+ confirmation, 7-day-old account, no active restriction; owner can require stronger checks) | done | server |
| Invite-only sign-up (single/multi-use codes; staff confirm adult tester in approved location; public sign-up also needs `ALLOW_PUBLIC_SIGNUP=1`; owner's first invite = claim code) | done | server |
| Usernames (unique incl. look-alikes, reserved names, slurs refused), preset avatars (placeholder art) | done | server |
| Rooms, Story Rooms (public catalog ids only), posts, replies, reactions, approved hashtags (owner-managed) | done | server |
| Spoiler Shield (server scopes, local-only progress, placeholders) | done | app unit tests |
| Text rules: links, contact details, owner filter terms | done | server |
| **Hate-speech filter** (English + Spanish words and phrases; numbers, symbols, spaces, invisible and look-alike characters, stretched letters; censor with asterisks before storage; names refused; owner terms; built-ins can't be disabled; harmless test word `canaryslurtest`) | done | server (made-up words only) |
| Reports, blocking, muting, strike ladder (warn → 24 h mute → 7 d suspension → ban after review), urgent protective restriction, appeals | done | server |
| Owner security: server-verified passkeys, backup passkeys, offline owner recovery code with 72-hour wait, fresh passkey for sensitive actions, staff aliases (no owner badge), security alerts | done | server (simulated authenticator) |
| Moderation Center (queue, hate-speech flags, members, appeals, invites, hashtags, filters, staff, age assurance, legal holds, audit check, emergency, alerts, free infrastructure) | done | compiles; UI not seen on a device |
| Tamper-evident audit (HMAC-SHA-256 chain, key rotation, signed checkpoints, retention anchor) | done | server (tampering tests) |
| Retention (messages 90 d, closed reports 6 mo, serious cases and audit 2 y, inactive accounts 24 mo, legal holds) | done | server |
| Data export, account deletion (works while restricted; restriction marker so deletion can't evade a ban) | done | server |
| Live updates and automatic reconnection (rooms, staff alerts) | done | compiles |
| Free-plan protection (usage counting, conserve 80%, rest 95%, owner dashboard) | done | server |
| **Watch Party** (private, up to 8, invitation code, server-authoritative play/pause/seek, ready checks, episodes, host controls, host-away pause, reconnection, chat with all Community rules, never shares sources/URLs/headers/files/profiles; capacity limits) | done | server + app sync tests |
| Private test setup (Worker test env, Pages site + assetlinks builder, secrets script, smoke test) | prepared, **not deployed** | dry-run bundle + site build in CI |
| Legal drafts v2 + incident response | drafts only | — |

**Evidence (last CI run before the pause, run 48275306960, success):** server 79/79 tests,
typecheck clean, test Worker bundles in a dry run (258 KiB), Pages site builds; app module
`:community` compiles and its 19 tests pass (Spoiler Shield 8, API client 6, Watch Party sync 7 —
counts include the conserve/passkey API tests). Local: `cd community-server && npm test`.
No device, emulator or visual checks have been done.

## Remaining limitations

- Not deployed; passkeys, Turnstile, live chat and Watch Party sync haven't run on real devices.
- Not wired into the app (see the integration guide); legacy Nuvio Watch Party still exists in the app.
- Turnstile test keys in the test environment pass everything (fictional users only).
- Hate filter matches whole words and listed phrases; novel phrasing can slip through and goes to
  reports. Ambiguous words are only flagged for review.
- Usage figures are Community's own estimates; Cloudflare's dashboard is authoritative.
- Party chat refreshes by request (≈40 two-hour 8-person parties/day with normal chat before new
  parties stop).
- Placeholder art: avatars, stickers, discovery art (Jose provides originals).
- Legal: drafts only; contact email, copyright agent (not registered, costs money) and the
  liability cap are pending; operator "MugiVerse Project" and Pennsylvania law pending review.

## Legal status to re-check on resume

As of December 2026: no Pennsylvania social media age law found; Mississippi and Tennessee social
media laws in effect (others in litigation) and may treat Community as social media; app-store
age laws don't apply (GitHub-only distribution). Closed testing plan: invite-only adults in approved
US locations, avoiding states with such laws until a lawyer confirms.

## Deployment requirements (summary; details in `docs/COMMUNITY_TEST_SETUP.md`)

Free Cloudflare account (no card) created by Jose · Node 22 + Wrangler · Pages project (draft
legal site + `assetlinks.json`) · Worker secrets via `scripts/setup-test-secrets.sh` ·
`WEBAUTHN_RP_ID` / `WEBAUTHN_ORIGINS` / `RULES_URL` · test build with the server URL and the
signing key in `assetlinks.json` · owner: claim, two passkeys, offline recovery code · security
checklist in the setup guide.

## Server (community-server/)

Cloudflare Workers Free plan only: Workers + SQLite-backed Durable Objects + Turnstile. No billing,
no paid APIs. Objects: `CommunityDirectory` (one; accounts, rooms index, parties, moderation,
audit, retention), `CommunityRoom` (one per room; posts, live pings), `CommunityParty` (one per
Watch Party; chat + playback hub), `CommunityAuditCheckpoints` (one; latest signed checkpoint only). Over the free limits Cloudflare refuses requests (no charge); the app shows
"Community is resting" and the rest of MugiVerse is unaffected. Limits reset daily (00:00 UTC).

Request economy: a typical room read costs 3 object calls, a post 3, sign-in 2. Live updates are
tiny "changed" pings over hibernating WebSockets (idle sockets cost nothing); screens refresh at
most every 3 seconds.

Secrets (never in the repo, app, database or logs): `RECOVERY_PEPPER`, `AUDIT_KEYS` (JSON
`{"k1":"…"}`), `AUDIT_KEY_ID`, `OWNER_CLAIM_HASH` (SHA-256 of the one-time owner code),
`TURNSTILE_SECRET`. Request logs are off in `wrangler.toml`. `DEV_SKIP_TURNSTILE` is local-only.

Audit key rotation: add `"k2"` to `AUDIT_KEYS`, set `AUDIT_KEY_ID=k2`, keep `k1` for as long as
records signed with it exist. Verification: Moderation Center → Enforcement history → Check.

### API (all under /v1, JSON; signed-in routes need `Authorization: Bearer <token>`)

Public: `GET status`, `GET config`, `POST auth/challenge {purpose}`, `POST auth/register`,
`POST auth/login`, `POST auth/recover`, `GET handles/available?handle=`.
Account: `GET/PATCH/DELETE me`, `POST me/terms`, `GET me/actions`, `POST appeals`, `POST auth/logout`,
`POST auth/revoke-all`.
Rooms: `GET rooms?kind&q&area`, `GET rooms/mine`, `POST rooms/story`, `GET rooms/:id`,
`PUT/DELETE rooms/:id/follow`, `GET/POST rooms/:id/posts`, `PUT/DELETE rooms/:id/posts/:pid/reactions/:r`,
`DELETE rooms/:id/posts/:pid`, `GET rooms/:id/live` (WebSocket).
Safety: `POST reports`, `GET relations`, `PUT/DELETE relations/:publicId/:block|mute`.
Watch Party: `POST parties`, `POST parties/join`, `GET parties`, `GET parties/:id`,
`POST parties/:id/leave`, `POST parties/:id/host`, `GET parties/:id/live` (WebSocket); chat via
`rooms/party:<id>/posts`. Account extras: `GET me/export`, `POST/DELETE me/mature`.
Staff security: `POST staff/passkey/options`, `POST owner/claim`, `POST staff/enroll`,
`GET/POST/DELETE staff/passkeys`, `GET staff/inbox`, `POST staff/inbox/read`, `PUT staff/inbox/prefs`,
`GET staff/live`, `POST/GET/DELETE owner/recovery`, `POST owner/recovery/complete`, `POST owner/recovery-code`.
Owner/moderators (404 for members; 401 until confirmed with a passkey; the full list also includes
invites, tags, hate-terms, holds, staff, infrastructure, capacity, age-assurance, party end):
`POST mod/step-up`, `GET mod/overview`, `GET mod/reports`, `GET mod/reports/:id`,
`POST mod/reports/:id/decision`, `GET mod/members?q`, `GET mod/members/:id`, `POST mod/members/:id/action`,
`PUT mod/members/:id/role`, `DELETE mod/members/:id/passkeys`, `GET mod/appeals`, `POST mod/appeals/:id/decision`,
`GET mod/filters`, `PUT mod/filters/:area`, `PUT mod/rooms/:id`, `POST mod/rooms/:id/posts/:pid/approve|remove`,
`POST mod/emergency`, `GET mod/audit`, `GET mod/audit/verify?from&limit`.

Other members only ever receive `{ id, handle, avatar }`.

### Running locally

    cd community-server
    npm test                      # no install needed (Node 22+)
    npm install && npm run dev    # local Worker with fictional data (copy .dev.vars.example to .dev.vars)

## App module (community/)

Kotlin Multiplatform, Android target, Compose. Package `com.mugiverse.community`. Not referenced by
`composeApp` or `androidApp`. Session tokens are memory-only; the only thing stored on the phone is
the per-profile Keystore key (and the local spoiler-progress picker values, via the host's store).

### Integration

See `docs/COMMUNITY_INTEGRATION.md` (host adapter, player adapter, entry points, build flags).

Glass parity: `CommunityGlass` copies the Modern glass values (`MugiGlass` in composeApp). If those
change, update `community/.../ui/Glass.kt` too (or extend `.github/scripts/glass_parity.py`).

## Legacy Nuvio Watch Party (not changed here)

In current builds, users signed in to a Nuvio account send their profile name, avatar link, device id
and profile number to `api.nuvio.tv` (Nuvio's server). The host can also share the stream URL and its
request headers. Recommended to the main Claude: hide its entry points and disable host stream sharing
until the Community Watch Party replaces it (phase 2). Reusable parts: `PartySync` drift maths,
`PartyClock`, player hooks in `PlayerScreenRuntimeParty.kt`, chat list components.

## Decided for later phases

- Phase 2: private, invite-only Watch Party (server-authoritative state per party object; codes/QR only).
- Phase 3: polls, recommendations, feedback, Atlas suggestions (reviewed), original animated WebP
  stickers (owner's art; server accepts preset ids only), keyboard GIFs via GIPHY IDs only
  (G/PG, rating cache, shared blocklist, quota-aware off switch; no files, no user URLs). Gboard/Tenor
  stays planned until a safe free option exists (Tenor's developer API closed on June 30, 2026).
- Mature Community: approved by declaration (separate 18+ confirmation, 7-day account, no active
  restriction). Owner can switch either area to "stronger" checks from the Moderation Center.
- Watch Party (phase 2) chat will use the same server text rules (`checkUserText`: links, contact
  details, owner filters, hate-speech censoring).

## Phase 1 additions (December 2026)

- **Staff passkeys:** server-verified WebAuthn (ES256, user verification required) via Android
  Credential Manager; no local-only confirmation path remains. Owner claim = one-time code + passkey,
  and returns an offline owner recovery code. Moderators enroll with a one-time owner-issued code.
  Backup passkeys, removal (never the last), fresh passkey (5 min) for bans, roles, emergency,
  passkeys, holds, age assurance. Owner recovery: code is single-use, 72-hour wait, owner alerted,
  cancelled by any owner passkey confirmation. Staff act under aliases (`staff:Owner`, `staff:Staff-…`).
- **Retention (daily alarm):** messages 90 days (each room prunes itself), closed reports 6 months,
  serious cases 2 years, audit 2 years (pruned from the start with a signed anchor; tampering still
  detected), inactive accounts 24 months, legal holds pause deletion.
- **Export and deletion:** `GET /v1/me/export`; deletion closes live sockets and keeps only a
  restriction marker + device-key fingerprint when the account was restricted.
- **Invites:** invite-only by default; staff confirm "adult tester in approved location"; public
  sign-up needs `ALLOW_PUBLIC_SIGNUP=1` on the server as well as the owner's switch.
- **Hate-speech filter** (`src/lib/hate.ts`): English + Spanish built-in terms stored as hashes;
  owner terms/allow-list in server settings; censor with asterisks before storage; names refused;
  flags to moderators; never automatic strikes. Tests use made-up words only.
- **Staff alerts:** in-app inbox, grouped, no content; live pings over `/v1/staff/live`.
- **Free infrastructure:** usage counted in memory and batched; conserve at 80%, rest at 95%;
  owner dashboard at `GET /v1/mod/infrastructure`.
- **Live chat:** room and staff WebSockets with reconnection (exponential backoff + jitter).

## Phase 2: Watch Party (December 2026)

- Server: `parties` registry in the Directory (invitation code hash, members, lock/kick/transfer/end),
  one `CommunityParty` Durable Object per party (`src/party.ts`: chat = Room, plus `PartyHub`),
  pure playback logic in `src/party-session.ts`. Live: `GET /v1/parties/:id/live` (WebSocket).
  Chat: `/v1/rooms/party:<id>/posts` (same rules as rooms).
- Protocol (client → server): `sync`, `control` (play/pause/seek, host or everyone if allowed),
  `status` (shared only as rounded "behind"), `ready_check`, `ready`, `episode`, `settings`.
  Server → client: `hello`, `state` (seq-ordered), `presence`, `sync`, `error`, `ended`, `kicked`,
  and `{type:"changed"}` chat pings. 5 messages/second per connection.
- App: `party/PartySync.kt` (ported drift maths and clock), `party/WatchPartySession.kt`,
  `ui/WatchPartyScreen.kt`, `WatchPartyOverlay` for the player.
- Integration for the main Claude (after approval): implement `CommunityHost.watchTogether(...)` to
  open the normal player for that public title, then
  `controller.activeParty.value?.attachPlayer(player)` with a `WatchPartyPlayer` over the app's
  player (snapshot + play/pause/seek/setSpeed), forward user play/pause/seek to
  `onLocalPlay/onLocalPause/onLocalSeek`, and place `WatchPartyOverlay` in the player Box.
  Add "Watch together" to public title details (`CommunityEntry.StartWatchParty`). The legacy
  Nuvio party entry points should stay hidden.
- Cost: an active party keeps its object awake (status heartbeat 60 s, pings answered without
  waking it). The free plan's daily duration allowance covers roughly a day of party time in
  total across all parties; fine for closed testing, to be watched before wider use.

## Test setup and integration

- Private test setup (prepared, not deployed): `docs/COMMUNITY_TEST_SETUP.md`.
- Exact adapters for the main app: `docs/COMMUNITY_INTEGRATION.md`.

Known gaps: see "Remaining limitations" at the top.
