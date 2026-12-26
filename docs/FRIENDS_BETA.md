# MugiVerse Friends — private beta (Jose + one friend)

Branch **`feature/friends-beta`** = `feature/atlas-4` + the `:community` module and server from
`feature/private-social` (c50e666), wired into the current app. Not merged into atlas-4; not in any combined APK.
Friends stays hidden unless the build sets `MUGI_FRIENDS_SERVER_URL` (local.properties or env), so an ordinary
build of this branch behaves exactly like atlas-4.

## Status (Dec 15)
| Piece | State |
|---|---|
| Server (Cloudflare Worker, Durable Objects) | Built and unit-tested on private-social (101 tests). **Not deployed.** |
| Invites (owner-only), friend codes / QR, chats | Built (module + server). Never run against a deployed server. |
| Watch Party: create, invite, join, server clock, sync loop, statuses | Built in the module (WatchPartySession); host tests. |
| App host (`MugiFriendsAndroid`): profile key, storage, title navigation, Turnstile, export | **New, implemented + integrated**, compile/unit tests only. |
| Real player ↔ party (`PlayerScreenRuntimeFriends.kt`) | **New, implemented + integrated**, compile/unit tests only. |
| Own source / audio / subtitles | By design: each phone opens its own title page and picks its own stream; audio and subtitle choices never touch the party. Only play / pause / seek / position are synced. |
| ±60 s offset + Resync | **In the player overlay now** (−5 / −1 / +1 / +5 s, Reset timing, Resync always visible), as well as the party screen. |
| Entry points | Settings → Friends (beta builds only); title page → Watch together. |
| Legacy Nuvio Watch Party | Already off in all builds on atlas-4 (`LEGACY_WATCH_PARTY_ENABLED = false`). |

## How Watch Together runs on the phone
1. Title page → **Watch together** → the title's public id (TMDB `tmdb:movie:603` / `tmdb:tv:1399`, or an anime
   tracker id) → Friends' Start party screen (invite the friend, optional schedule).
2. Each person taps "Play" in the party → MugiVerse opens **their own** title page → they choose their own source.
3. The player sees an active party whose id + episode match what's playing → attaches
   (`BindFriendsEffects`). The stream is checked on the phone with Friends' source rules (plugin / Debrid streams OK;
   local files, downloads, media servers, file hosts, adult titles, titles without a public id → "Unsupported
   source", the person stays in the party and chat). Another stream / quality / mirror / episode → checked again.
4. The person's own play / pause / seek go through the player's existing party points (`publishPartyPlayback` →
   `publishFriendsPlayback`); the host's actions drive the party; a viewer without control falls "behind" and can
   Rejoin. Party commands go straight to the engine, so they never echo back.
5. Timing: a fixed difference between two versions (intro, recap) → set the offset once (±60 s). Different scenes or
   edits drift → **Resync** (always in the overlay).

## Known limits (beta)
- Anime opened with tracker ids (kitsu / mal / anilist) get no adult check yet → "This title couldn't be checked"
  (no sync). TMDB / IMDb titles are checked through TMDB. Next: AniList `isAdult` lookup.
- `privateContextActive` is always false: Friends only opens from Cinema (Settings / title pages), never from the
  Secret Library. Wire the real Secret Library state before a wider beta.
- Export is written to the app's own files folder (no share sheet), not a "Save as" picker yet.
- Matching uses the party's public id + episode. A title opened from a catalog that has no TMDB/IMDb id can't join.

## Cloudflare setup needed from Jose (all free; no card)
1. A Cloudflare account (free plan) and its workers.dev subdomain.
2. Either run Wrangler yourself, **or** give CI an API token so Claude can deploy:
   GitHub secrets `CLOUDFLARE_API_TOKEN` (permissions: Account › Workers Scripts: Edit, Account › Cloudflare Pages:
   Edit, Account › Account Settings: Read) and `CLOUDFLARE_ACCOUNT_ID`.
3. A **Turnstile** widget (free) for the workers.dev / Pages hostnames → site key + secret
   (Cloudflare's test keys are only for fictional users; you and your friend are real).
4. A **Pages** project (free `<name>.pages.dev`) for the rules page and `/.well-known/assetlinks.json` — needed
   because claiming the owner account uses a passkey bound to that domain and the APK's signing certificate.
5. Secrets on the Worker (script `community-server/scripts/setup-test-secrets.sh` makes them; run it with Wrangler
   logged in, or Claude runs the equivalent in CI): RECOVERY_PEPPER, AUDIT_KEYS, AUDIT_KEY_ID, OWNER_CLAIM_HASH,
   TURNSTILE_SECRET. **The owner claim code is shown once — keep it offline.**
6. Plain vars: TURNSTILE_SITE_KEY, RULES_URL, WEBAUTHN_RP_ID, WEBAUTHN_ORIGINS (the site build prints it from the
   APK signing certificate). CONTACT_EMAIL can stay unset for a two-person beta.
7. After deployment: add `MUGI_FRIENDS_SERVER_URL=https://mugiverse-community-test.<subdomain>.workers.dev` to the
   build for the **beta APK only** (not the LOCAL_PROPERTIES secret used by normal builds — use a separate secret,
   e.g. `MUGI_FRIENDS_SERVER_URL`, read only by a beta workflow run).

## Two-phone check (once deployed) — save for then
Owner claims (claim code + passkey) → creates an invite → friend signs up with it → friend code / QR → title page →
Watch together → both pick their own source → play / pause / seek from the host → viewer follows → offset +5 s →
Resync → one person switches to a different source (re-check) → episode change (series).

## Placement (owner-approved Dec 18) — branch `feature/friends-placement`
- Profile tab (Cinema dock): Friends row right under the profile card, with counts ("1 invite · 2 new messages") and a
  count bubble; the Profile tab shows a cyan dot when something is new. (The row moved there from Settings › Media.)
- Cinema island: a new party invitation replaces the tabs for 8 s ("Ana invited you" · title · Join · ✕), once per
  invitation per profile. Join accepts and opens the party in Friends.
- Title page: "Together" (Watch together) is one of the action-row buttons (with My list / Mark watched), not a pill.
- Counts and invitations: checked every 45 s only while the app is open and signed in to Friends (no background work).
- Kept: Settings-era Friends screens, the player's Friends panel (status, ±60 s timing, Resync), Watch Party.
- Build: `.github/workflows/friends-build.yml` (push `.github/friends-build-request.txt`, tag `friends-beta-N`). Posts a
  test pre-release with the server address inside; the in-app updater never offers it.


## In the normal app (owner decision, Dec 18) — merged into `feature/atlas-4`
- Friends ships in every MugiVerse build through the in-app updater, **off by default**: Settings › Advanced ›
  "Experimental: Friends". While off: no Friends buttons, dots or island invites, and no connection to the server.
- `fenrir-build.yml` writes `MUGI_FRIENDS_SERVER_URL` (public address) into every build, and can be started by pushing
  `.github/beta-request.txt` on `feature/atlas-4` (always published as a beta).
- Book page (Library `83a170f`, branch `friends-reading` in tsundoku1.0.0, based on `cad42df`): cover badge = library
  button (option A), background matched to the island, Friends button (Share / Read together / Send my extensions).
- Send my extensions: link `https://mugiverse-friends.pages.dev/x#<pack>` (App Link + `/x` page), QR, or a Friends
  chat card (server accepts card kind `extensions`). Cinema: CloudStream/Aniyomi repos + in-app plugins; Library:
  repositories only. Never accounts, logins, Debrid keys or Stremio add-on links. The receiving app asks first.
- Not tested on a phone yet: everything above (only compiled and built).

## Notifications (beta 69, owner's report, Dec 25)
- App open: counts every 15 s, right away when the app opens or Friends signs in. New things become a normal notification (`MugiFriendsNews.whileOpen`), in every world and inside Friends too, except for the chat that's on the screen (`CommunityController.openChat`). Each unread message is news once (`FriendsWaiting`, by the chat's last activity).
- Counting no longer marks anything as known: before, a message counted while the app was open was never announced.
- App closed: a check one minute after leaving, then about every 5 minutes, plus the 15 minute safety net. It still asks for counts only (the chat list would show you as active), so a second message in a chat that's already announced stays quiet until you open the app.
- Really instant while closed: see beta 70 below.

## Beta 70: notifications at once, party chat, sync, invite while you watch (owner-approved mockups, Dec 25)

**Push** (`MugiFriendsPush`, `community/.../push/PushMail.kt`, server `src/push.ts`): standard Web Push. The app asks the phone's own Google service for an address that only our server's key may send to (no Google library, project or account), gives it to the server (`PUT /v1/push`), and the server encrypts every notification for that phone (RFC 8291), so Google can't read it. The server makes its own signing key once (settings `push_keys`). A silent "hello" proves it works (`MugiFriendsPush.works`); then the minute checks stop and only the 15 minute one stays. Sent for: private chat messages (not muted, not blocked), screen sharing, friend requests and accepts, party invitations. Signing out, switching Friends off, unlinking a device or deleting the account removes the address. Phones without Google keep the old check.
- This replaces "a notification never carries a name, a title or a message": the owner chose names and words. Spoiler-marked messages stay covered; the lock screen follows Android's setting (`VISIBILITY_PRIVATE`).
- `MugiFriendsNotes`: Answer in the notification, Join / Not now ("Not now" keeps the invitation in Friends). Join accepts, connects, and goes straight to finding your own video (`joinInvite`); it waits for "Who's watching?" when the app was closed.
- No double ones: `pushed:<key>` remembers what Google brought; the open app waits 4 s for it before saying it itself.

**Watch Party** (server needs the same update: `ask`, `typing`, `next`, `next_ready`, control `at`; it says `stamps: true`, otherwise the app uses the old way): `PartySync` / `PartyClock` (measured moments, small speed nudges, learned seek time), quick reconnects, a tap is never undone by an older answer; "Waiting for …" after the host's next episode; `NextUpBar` (everyone says ready); chat beside or below the show with its own see-through keys, ready answers, mic, typing, looks.
**Invite while you watch**: friends button in the player's top row (`PlayerTopExtras`), only for a public, non-adult title and not while you're a guest. `startPartyHere` + `startFromHere`: the party begins where the host's video is; the host's video never jumps.
**Timer**: its button is in the same row; it floats only while running with the controls hidden.
**Screen share**: only the show. The picture, the sound and the subtitle words come straight from the app's own player (`ShowStage`, `PlayerShareStage`, `PlayerSound`, `ScreenSource`); the screen is never read and Android's "share one app / entire screen" is never asked. No show open: friends read "X is picking something". While sharing, the player draws into the video library's surface and the phone shows those same frames; the other engine (mpv) is switched away. The microphone permission is only there because the library can only send what a microphone records: every piece is replaced by the show's sound first. Starts from a title page (Share screen beside Together) or from a chat (Pick a show lands on Watch home with a bar). The chat lies over the show on both sides (`ShareTalk`). Lag: baseline H.264, low-delay decoding, short queues; `ShareTest.NUMBERS` shows the delay (test builds only). Picture-only subtitles (some Blu-ray files) don't reach the friend. 1080p for one viewer.

**Watch Party sound match**: the host's phone sends a scrambled line of loud/quiet marks of the show's own sound (100 bytes a second); friends' phones find the same place in their own copy and move to it (`PartySound`). No sound can be made from the marks. "My best / Same as my friend" (`PictureChoice`): your own quality is always picked first.

The server in this folder is the live one again (branch `friends-deploy` had moved ahead). Tests: server 125, plus simulated parties outside the repo. Not tried on real phones: Google's delivery, the mic, Samsung's battery rules ("Deep sleeping apps" block every notification).
