# MugiVerse Friends: private test setup (prepared, NOT deployed)

> Branch `feature/private-social`. The server runs **private-only** (public Community off). Use
> **fictional accounts only** until every item in "Before real testers" is done.

Everything here runs on Cloudflare's free plan (Workers Free, SQLite Durable Objects, Pages,
Turnstile). No card, no paid features. Nothing is deployed until Jose approves.

## What is prepared

| Piece | Where | Notes |
|---|---|---|
| Test Worker | `community-server/wrangler.toml` → `[env.test]` | Name `mugiverse-community-test`, free `workers.dev` address, request logs off, Turnstile **test** keys (always pass; fictional users only) |
| Secrets script | `community-server/scripts/setup-test-secrets.sh` | Generates and uploads secrets directly to Cloudflare; writes nothing to disk; shows the owner claim code once |
| Pages site | `community-site/build.ts` → `community-site/dist/` | Draft legal pages (marked DRAFT, `noindex`), security headers, `/.well-known/assetlinks.json` for passkeys |
| Smoke test | `community-server/scripts/smoke-test.ts` | 3 fictional accounts: public rooms off, friend codes, DM and group, cursing allowed, test slur blocked, link refused, non-member can't read, report preview and report, friends-only Watch Party with invitation and live connection, then deletes everything. Passed against a local in-memory server (live step skipped there) |
| CI checks | `.github/workflows/community-checks.yml` | Server tests, typecheck, **dry-run** bundle of the test Worker (no deploy), site build with fictional values |

## Setup steps (after approval)

Jose's part is marked **(Jose)**: only the account owner can do it. The rest can be run by Jose
or by Claude in a session he approves for it.

1. **(Jose)** Create a free Cloudflare account (no card). Choose a neutral `workers.dev`
   subdomain (it is public and shouldn't contain a real name), e.g. `mugiverse-test`.
2. Install Node 22, then in `community-server/`: `npm install` and `npx wrangler login`.
3. Choose the Pages project name, e.g. `mugiverse-community-test` → site
   `https://mugiverse-community-test.pages.dev`.
4. Get the SHA-256 fingerprint of the certificate that signs the **test** app build:
   `keytool -list -v -keystore <keystore> -alias <alias>` (debug builds:
   `~/.android/debug.keystore`, alias `androiddebugkey`, password `android`). It's public.
5. Build the site:
   ```
   cd community-site
   PACKAGE_NAME=com.nuvio.app CERT_SHA256=<AA:BB:…> SITE_ORIGIN=https://<project>.pages.dev \
     node --experimental-strip-types build.ts
   ```
   It prints the exact `WEBAUTHN_ORIGINS` value to use.
6. Publish the site: `npx wrangler pages project create <project> --production-branch main`, then
   `npx wrangler pages deploy dist --project-name <project>`.
7. In `wrangler.toml` `[env.test.vars]`, fill in `RULES_URL`, `WEBAUTHN_RP_ID` (`<project>.pages.dev`)
   and `WEBAUTHN_ORIGINS` (from step 5).
8. `./scripts/setup-test-secrets.sh test` → **(Jose)** writes down the owner claim code offline.
9. `npx wrangler deploy --env test` → `https://mugiverse-community-test.<subdomain>.workers.dev`.
10. Check:
    - `curl -s <worker>/v1/status` shows `inviteOnly: true`.
    - `curl -s <worker>/v1/config` shows `"privateOnly":true` and all `features` on.
    - `curl -sI https://<project>.pages.dev/.well-known/assetlinks.json` shows
      `content-type: application/json` and status 200, with no redirect.
11. **(Jose)** In a test build pointing at the Worker:
    - Register using the claim code as the invite code.
    - Claim the owner role and create the owner passkey.
    - Add a backup passkey.
    - Save the owner recovery code offline.
12. **(Jose)** Moderation Center → Invites: create one multi-use invite **for fictional test accounts**.
13. Run the fictional-user smoke test:
    `node --experimental-strip-types scripts/smoke-test.ts <worker-url> <invite>`.

**Rollback:** `npx wrangler delete --env test`, delete the Pages project, and switch Community
off in the app. Nothing else in MugiVerse depends on it.

## Free-plan capacity (estimates)

Free daily limits reset at 00:00 UTC: 100,000 Worker requests; 100,000 Durable Object requests;
13,000 GB-s duration; 5 million rows read; 100,000 rows written; 5 GB storage.
WebSocket connections count as 1 request each. Incoming WebSocket messages count 20 to 1.
Outgoing messages are free, and so are automatic ping replies.

**Duration isn't the bottleneck.** Parties use the WebSocket Hibernation API, and an idle object
that can hibernate isn't billed for duration. Keep-alive pings are answered by Cloudflare without
waking the party. A party only wakes for real events: control actions, status changes, the
2-minute heartbeat and clock samples. Estimated duration per party is well under 1% of the daily
allowance.

**Requests are the bottleneck, mostly from chat.** Each chat message makes every other member
refresh, at most once every 3 seconds.

| Scenario (2 hours) | Worker requests | Object requests | Parties/day before new ones stop (70%) |
|---|---|---|---|
| 8 people, little chat (~5 messages) | ~80 | ~250 | ~280 → capped at 40/day |
| 8 people, normal chat (~60 messages) | ~530 | ~1,700 | ~40 |
| 8 people, very busy chat (~300 messages) | ~2,500 | ~8,000 | ~8 |

**Safeguards (all enforced on the server):**
- No new parties at 70% of any measured free limit, at 20 parties open at once, or at 40 new
  parties a day. Running parties carry on.
- At 80%, new rooms and exports pause.
- At 95%, posting pauses. Reading, reports, appeals, sign-in and deletion keep working.
- If Cloudflare refuses anyway, the app shows "Friends is resting". The rest of MugiVerse is
  never affected.
- The owner's Free infrastructure page shows usage, parties open, parties started today and party
  messages, with a manual Conserve/Rest switch.

**Possible later optimization:** send new party chat messages inside the live connection instead
of a "refresh" ping. That would cut chat requests about 5–8 times. Not done yet, because it
changes how chat rules are applied on the phone; it needs its own review.

## Expected limitations of the test setup

- Turnstile uses Cloudflare's public test keys, so it lets everything through. That's acceptable
  only for fictional users and invited testers. Before any wider test, create a real (free)
  Turnstile widget for the Pages domain.
- Request logs are off. Errors are only counted, not detailed.
- The usage figures are Community's own counts and can lag; Cloudflare's dashboard is authoritative.
- The test Worker's address is public (unlisted). Invite-only sign-up and passkeys protect it,
  not secrecy of the address.
- The smoke test hasn't run against a real deployment yet. Its WebSocket step needs Node 22's
  built-in WebSocket client with headers.
- Synchronization hasn't been tested on real phones. The app still needs the adapters in
  `docs/COMMUNITY_INTEGRATION.md`.

## Fictional-accounts phase (first)

1. Run the smoke test (step 13). It must pass completely.
2. On two test phones (or one phone with two MugiVerse profiles, each with its own Friends
   account), with fictional usernames only:
   - add each other by code and by QR; check the camera is asked for only on Scan;
   - DM, group, Story Room for an original web novel (no catalog id), Reading Together;
   - send "canaryslurtest" (blocked, only the sender told) and ordinary cursing (delivered);
   - report a message with preview; open it in the Moderation Center; check the audit entry;
   - check the owner can't open any chat (Moderation Center has no chat view);
   - Watch Party: invite, schedule, play/pause/seek, reactions, a Drive/personal source on one
     phone (shows "Unsupported source", keeps chatting), switch back to a normal stream;
   - owner switches: pause groups, then Watch Party, then all; turn back on;
   - export data (saved as a file, no share sheet); delete the fictional accounts.
3. Watch the Free infrastructure page during the test.

## Before real testers

- Real (free) Turnstile widget instead of the test keys.
- Approved US tester locations; contact email; legal drafts reviewed (still drafts with placeholders).
- The legacy Nuvio Watch Party disabled in all builds (`FRIENDS_MAIN_APP_CHANGES.md` §A).
- Main-app adapters done and reviewed (`COMMUNITY_INTEGRATION.md`).
- Owner passkeys (2) and the offline owner recovery code on real devices.

## Security checklist (before deploying)

- [ ] Branch scan: no credentials, keys, recovery phrases or personal data in the repository.
- [ ] Secrets set only with `setup-test-secrets.sh`: nothing in `wrangler.toml`, `.dev.vars`, CI or chat.
- [ ] `DEV_SKIP_TURNSTILE` **not** set on the Worker.
- [ ] `ALLOW_PUBLIC_SIGNUP` **not** set (invite-only).
- [ ] Observability/request logs off; no IP addresses stored.
- [ ] `assetlinks.json` lists only the test build's package and certificate fingerprint.
- [ ] Owner claim code used once, then gone. Owner has 2 passkeys and the offline recovery code.
- [ ] Audit check passes (Moderation Center → Enforcement history → check).
- [ ] Hate-speech filter check: the phrase test in the Moderation Center says `canaryslurtest` would be blocked.
- [ ] `/v1/config` shows `privateOnly: true`; `/v1/rooms/lounge/posts` returns 404.
- [ ] Emergency switch tested (on, then off).
- [ ] Only fictional accounts until the approved US tester locations are decided.
- [ ] Friends stays off in public builds: the server URL is only in the test build.
- [ ] `workers.dev` subdomain and Pages project name contain no real name.
- [ ] Rollback commands written down.

## Decisions and help needed from Jose

1. Create the free Cloudflare account and pick neutral subdomain and project names.
2. Which signing key the test build uses (debug key, or a separate test key), and its SHA-256
   fingerprint (public).
3. Whether Claude runs the deploy commands in a session Jose approves, or Jose runs them.
4. Approved US tester locations (before any real tester is invited).
5. The contact email and liability wording (still pending review).
6. When to switch from Turnstile test keys to a real free widget (before real testers).
