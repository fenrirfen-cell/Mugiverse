# Debrid at home (Dec 22, 2026)

Owner-approved mockup: Design "MugiVerse phone: Short Dramas", page "Debrid at home" (boards "Picking a link" and "Debrid at home").
For the owner's own devices and household only: Real-Debrid and TorBox don't allow sharing an account with friends, Premiumize allows
the household. Don't extend this to friends in other homes.

- **Idea**: while a device plays with a debrid service it says so; other devices grey out that service's links and auto-play skips them.
- **Rules** (`features/debrid/DebridTurns.kt`, `DebridTurnRules`; the TV has the same file and the same test values): which service a
  link uses (its own tag, e.g. "[RD+]", or its address), and the fingerprint devices share: SHA-256 of the add-on's address, and for
  TorBox / Premiumize connected in the app also of the account id. Change both apps together.
- **Real-Debrid can't be connected in the app** (`visibleInUi = false`), so it's matched by the add-on: both devices need the same
  add-on link (Nuvio's add-on sync does that).
- **Server** (live, branch `friends/debrid-in-use`, 117 tests): `community-server/src/busy.ts`, `POST /v1/debrid/check | playing | stopped`.
  Keeps a fingerprint, the device's name and a mark for its internet connection for 2.5 minutes, then deletes it. No sign-in, key or title.
- **Same internet = no clash**: only a device on another connection counts. Only services switched on count (Real-Debrid by default).
- **Off by default**: Settings > Library & Tracking > Integrations > Connected Services > Debrid at home > Avoid clashes, per profile and device. Nothing is sent while it's off.
- **Limits**: links that don't say their service stay normal; other apps, downloads and external players aren't seen.
- **Not built**: choosing services for another profile ("Who uses what" in the mockup). Each profile already has its own debrid page.
