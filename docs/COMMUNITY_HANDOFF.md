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
   - `publicTitle`, `openTitle`, `localStore(profileKey)`, `turnstileToken()` (Turnstile widget in a WebView).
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
- Mature Community stays locked until a free, private wallet-based adult proof is approved.

## Known gaps

- Kotlin module not compiled or run yet (see Evidence).
- Turnstile widget and server deployment need Jose's free Cloudflare account (not created).
- Legal texts (Terms, Guidelines, Privacy, disclaimer) not drafted yet; versions are `2026-12-draft1`.
- Appeals/legal email is a placeholder in the UI copy until Jose provides a dedicated address.
- Live WebSocket updates exist on the server; phase 1 screens use manual refresh.
- Avatar art and empty-state art are placeholders.
