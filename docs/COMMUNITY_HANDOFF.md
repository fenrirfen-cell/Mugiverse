# MugiVerse Community: phase 1 handoff (feature/community)

Owner: third Claude. Branch `feature/community`, based on `read-mode` c1e5995d. Separate worktree.
Nothing is merged, deployed, released or paid for. Community is not linked into the app yet.
Tsundoku (submodule) and its pointer are untouched.

## Status

| Area | Built | Tested | Where |
|---|---|---|---|
| Anonymous accounts: device key (Android Keystore P-256), 12-hour sessions, sign-out, sign-out everywhere | yes | server: local tests | `community-server/src/directory.ts`, `community/.../keys` |
| Recovery phrase (BIP-0039, 12 words, shown once, peppered hash stored) | yes | server: local tests | `src/lib/recovery.ts` |
| Terms / Guidelines / Privacy acceptance (versioned, re-acceptance on change) | yes | server: local tests | `register`, `acceptTerms` |
| Neutral age question (18+; birth year/month never stored; no retry on that device) | yes | server: local tests | `isAdult`, `age_locks` |
| Unique usernames (case + look-alikes), reserved names, availability, 30-day renames, old names never shown | yes | server: local tests | `src/lib/handles.ts` |
| Preset anonymous avatars (placeholder art until the owner's artwork arrives; ids stable) | yes | — | `config.avatars`, `PresetAvatar` |
| Rooms: Lounge, Cinema, Library, Recommendations, Feedback, Story Rooms by public catalog id | yes | server: local tests | `listRooms`, `ensureStoryRoom` |
| Posts, replies, reactions, approved tags, own-post deletion, pagination | yes | server: local tests | `src/room.ts` |
| Spoiler Shield (structured scopes on the server, local-only progress and filtering, placeholders everywhere) | yes | Kotlin unit tests written, not yet run | `community/.../spoiler/SpoilerShield.kt` |
| Text rules: links (incl. disguised), contact details, owner filter terms (block / review) | yes | server: local tests | `src/lib/text.ts` |
| Reports (server captures the text), block, mute, strike ladder, urgent protective suspension, appeals | yes | server: local tests | `fileReport`, `decideReport`, `fileAppeal` |
| Owner claim (one-time code hash in secrets) + per-use screen-lock confirmation key; moderator role | yes | server: local tests | `claimOwner`, `stepUp` |
| Moderation Center (overview, queue, review, members, appeals, filters, audit, emergency) | yes | UI not compiled yet | `community/.../ui/ModerationCenter.kt` |
| Audit trail: HMAC-SHA-256 chain, key rotation, independent signed checkpoints, paged verification | yes | 14 tampering tests | `community-server/src/audit.ts` |
| Emergency switch (owner, confirmed; signs others out, stops posting; app unaffected) | yes | server: local tests | `setEmergency` |
| Mature Community | locked by design | access refusal tested | rooms with `area = mature` return 404 unless eligible |
| Watch Party | phase 2 | — | — |

Evidence: `cd community-server && npm test` → 55 tests, 55 passing (run locally with Node 22's built-in
test runner and SQLite; no packages needed). The Kotlin module (`:community`) has NOT been compiled yet:
Gradle can't download dependencies in this workspace. `.github/workflows/community-checks.yml` compiles
and tests it on GitHub Actions when `feature/community` is pushed (push needs Jose's approval).
No visual or device checks have been done.

## Server (community-server/)

Cloudflare Workers Free plan only: Workers + SQLite-backed Durable Objects + Turnstile. No billing,
no paid APIs. Objects: `CommunityDirectory` (one; accounts, rooms index, moderation, audit),
`CommunityRoom` (one per room; posts, live pings), `CommunityAuditCheckpoints` (one; latest signed
checkpoint only). Over the free limits Cloudflare refuses requests (no charge); the app shows
"Community is resting" and the rest of MugiVerse is unaffected. Limits reset daily (00:00 UTC).

Request economy: a typical room read costs 3 object calls, a post 3, sign-in 2. Live updates are
tiny "changed" pings over hibernating WebSockets (idle sockets cost nothing); phase 1 screens
refresh on demand rather than polling.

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
Owner/moderators (404 for members; 401 until confirmed): `POST owner/claim`, `POST mod/key`,
`POST mod/step-up`, `GET mod/overview`, `GET mod/reports`, `GET mod/reports/:id`,
`POST mod/reports/:id/decision`, `GET mod/members?q`, `GET mod/members/:id`, `POST mod/members/:id/action`,
`PUT mod/members/:id/role`, `DELETE mod/members/:id/key`, `GET mod/appeals`, `POST mod/appeals/:id/decision`,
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

### Integration contract for the main Claude (after Jose approves; not done)

1. `implementation(project(":community"))` in `androidApp` (or `composeApp` androidMain).
2. Implement `CommunityHost` (≈80 lines):
   - `enabled`: a settings flag, **default false**.
   - `serverUrl`: null until a server exists (keeps Community hidden).
   - `localProfileKey`: an opaque per-profile string (not the profile name).
   - `privateContextActive`: true while the Secret Library is unlocked/open.
   - `confirmedProgress(mediaKey)`: Cinema progress for public ids; **null for anything private**.
   - `publicTitle`, `openTitle`, `localStore(profileKey)`.
   - `turnstileToken(siteKey)`: call `AndroidTurnstile.token(activity, siteKey, RULES_URL)` (androidMain).
   - `saveExport(fileName, json)`: hand the member's data export to the share sheet / file picker.
3. Create one `CommunityController(host, AndroidCommunityKeysFactory { currentActivity }, httpClient, appScope)`.
4. Entry points (no island button, no compass change):
   - Profile → "Community": `CommunityRoot(controller, CommunityEntry.Home, onExit = back)`.
   - Public title details and Atlas → "Story Room": `CommunityEntry.StoryRoom(mediaKey, mediaType, title)`.
5. Rollback: set `enabled` false (or remove the two entry points). The server has its own emergency switch.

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

## Known gaps

- Nothing is deployed; passkeys, Turnstile and live chat need the free Cloudflare Pages domain and
  Worker (approval needed). Passkeys also need `/.well-known/assetlinks.json` with the app's signing
  certificate fingerprint on that domain.
- Module not wired into the app; no device or visual checks yet.
- Contact email, copyright agent and liability cap are placeholders pending Jose and legal review.
- Avatar, sticker and discovery art are placeholders.
- Watch Party isn't wired into the player yet (contract above) and hasn't run on devices.
