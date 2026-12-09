# Source health — final data contracts and integration (branch `feature/source-health`, second Claude, Dec 8)

## ✅ Ready for integration — note to the main Claude (Dec 8, 21:50)
`feature/source-health` is finished and approved by the owner. App `2ea85789`, tsundoku `56ecc530d` (both pushed).
Build run 48212738145: compiled; composeApp 2,259 tests / tsundoku 687 tests, 0 failures. No further changes from me.
- Merges cleanly onto the current `integrate/atlas` (f2e972f9): tsundoku has no conflicts; in the app the only
  conflict is the `tsundoku` gitlink — merge `feature/source-health` into your tsundoku integration branch, then
  point the gitlink at that merge.
- Owner's statuses (both sides): Online, Slow, Checking, Timed out, No connection, Rate limited, Authentication
  required (login), Verification required (Cloudflare / captcha), Access blocked (bare 403), Unavailable, Manually
  disabled, Never checked. The three access statuses are never "broken": only a 6 h skip in automatic searches, then
  automatic recovery. Prefs, pins, order and last-checked times are preserved.
- Visible bits I added (restyle freely in Modern): Cinema Sources sheet orange hint line under the source name
  (`MenuRow`), Library global-search "skipped for now" row text, Library Sources popup detail text (`advice()`).
- Not touched: `integrate/atlas`, `read-mode`, `main`, your visuals, Voyage, the KB.


Based on `integrate/atlas` 54b0d56a (app) / tsundoku 7f888956. `integrate/atlas`, `read-mode` and `main` are not
changed. Visuals belong to the main Claude (Browse / Sources redesign): this branch provides behaviour and data; the
existing screens were only switched to the shared data (labels and dot colours), no layout changes.

## The same model on both sides
| Status (`Health`) | Meaning | Counts toward automatic disabling? |
|---|---|---|
| Online | answered in time | resets failures |
| Slow | answered, but slowly (Library > 3 s, Cinema > 8 s) | resets failures |
| Checking | a check is running now | — |
| Timed out | no answer within 20 s | **no** (temporary) |
| No connection | couldn't connect / host not found | **no** (temporary) |
| Rate limited | HTTP 429 / too many requests | **no** (temporary) |
| Authentication required | 401 / 407, a login page ("log in", "sign in", "unauthorized") | **no**, on both sides — see "Needs a login" below |
| Verification required | a human check: Cloudflare, captcha, "verify you are human", challenge | **no** — same handling |
| Access blocked | a bare 403 / "forbidden" with no login or verification words: the site refused access, cause unknown | **no** — handled exactly like a login prompt (temporary skip + automatic recovery) |
| Unavailable | a real fault (script error, 404/410/5xx, parse error) | **yes** |
| Manually disabled | you turned it off (read from your settings, never changed by the checker) | never auto-enabled |
| Never checked | no result yet | — |

Old results are never hidden: `Info.stale` (> 24 h) plus the real `lastAttemptAt`. The last SUCCESS (`lastSuccessAt`)
and the most recent ATTEMPT (`lastAttemptAt`) are kept separately. A run where ≥ 80 % of ≥ 3 sources can't be reached
(timeouts / no connection / 429) is treated as an internet outage and discarded — the last valid results stay, also
across restarts; `lastRunWasOutage` (Library: persisted) tells the UI.

## Needs a login / verification / access blocked (same on both sides, added Dec 8 evening)
- Never treated as broken: never counts toward pausing / turning off, never changes your settings, pins or order.
- After **2 login prompts in a row** the source is only *held back* from automatic searches (Library: global search;
  Cinema: search and stream lookups) for **6 hours**. One prompt alone just shows the status.
- Released automatically: any successful answer (a search, a check, the background recovery every 6 h — which now
  also covers held sources) or when the hold ends; on Cinema also when you change the source yourself.
- Manually disabled sources are never touched; the existing pause (Library) / automatic off (Cinema) rules are
  unchanged, except that 403 is no longer counted as broken (shown as Access blocked, see below).
- Explained in plain words: `advice(info)` (identical wording on both sides). Library: shown in the Sources popup
  detail, and the global-search row says "N skipped: need a login (open them in WebView)". Cinema: an orange line under
  the source name in the Sources sheet. Book pages show it as a warning (orange), not "down".
- Data: Library `MugiSourcePause.needsLogin(id)`, `needsLoginIds()`, `skippedIds()` (= paused + held; what searches
  skip), `recordNeedsLogin(id)`; `Info.needsLogin`. Cinema `FenrirSourceFlags.loginHold` / `isHeldForLogin(key)` /
  `releaseLogin(key)` (persisted as `#login` lines in `fenrir_source_flags`); `Info.needsLogin`.

### Login vs. access blocked — what can and can't be told apart
Reliable: 401 / 407 or a login page → **Authentication required**; Cloudflare / captcha / a challenge → **Verification required**. A bare **403** says only that the
site refused access: it may still be a login, but also an IP / region / app block, and the app doesn't see the page body
to tell which. So it is labelled **Access blocked** (true either way) with advice covering both, instead of claiming a
login. All three are never counted as broken and are never turned off permanently, however often they repeat: only the
6-hour skip, then automatic retry / recovery.

## Library (tsundoku) — `eu.kanade.presentation.library.components.MugiSourceHealth`
- `info(id): Info` — `health`, `stale`, `lastAttemptAt`, `lastSuccessAt`, `ms`, `error` (short type), `failuresInARow`,
  `temporaryInARow`, `autoPaused` (MugiSourcePause), `lastStatus`. Reading it in a composable recomposes on changes.
- `combined(ids): Health?` — one status for an extension with several sources. `color(Health)`, `describe(Info)`.
- State: `results`/`resultsFlow` (per-source `Result`), `progress`/`progressFlow` (`running, done, total, background`),
  `inFlight`/`inFlightFlow`, `checking`, `lastFullCheck`, `lastRunWasOutage`.
- Actions: `checkAll(ids)` (manual), `cancel()`, `refreshStaleIfDue(ids)` (old results, when a sources screen opens),
  `recoverPausedIfDue()` (paused sources — called from the Library home via `FenrirReadHealth.checkIfDue()`, so no need
  to open Sources). Background work waits 30 s, then for a quiet moment (no reader open, no search in the last
  minute, validated connection), runs one source at a time and steps aside when you start reading or searching
  (`readerOpened/readerClosed` from ReaderViewModel, `searchStarted` from SearchViewModel).
- Automatic disabling = `MugiSourcePause` (unchanged rule: 3 genuine failures → skipped in searches; any success
  resumes; retried after a day). Never touches `SourcePreferences.disabledSources`, pins or `MugiSourceOrder`.
- Already switched to it: Library Sources popup (`MugiQuickSources` pill + detail), Browse → Sources and Discover dots
  (`fenrirReadHealthColor`), extension list dot (`ExtensionsScreen` → `combined`), book page (`FenrirBookPage`,
  `MugiBookSources`). `FenrirReadHealth.status` (old 4-state view) is kept for compatibility — new designs should
  use `info()`.

## Cinema (composeApp) — `com.nuvio.app.readmode.FenrirSourceHealth`
- `info(sourceId, flagKey): Info` — same fields (`autoDisabled` instead of `autoPaused`; no `error` text).
  `flagKey` = `FenrirSourceFlags.key(hostId, sourceName)` (needed for Manually disabled). `color(Health)`.
- State: `entries` (per source `Entry(health, at, strikes, ms, lastOk, temp)`), `checkingIds`, `progress`, `running`,
  `lastChecked` (last full check), `lastRunWasOutage`, `turnedOff` / `turnedBackOn` (Undo / notice),
  `status` (old 4-state view, kept).
- Actions: `checkAll()`, `refreshIfStale()` + `recheckTurnedOff()` (Sources sheet opens), `startRecovery()` (called
  once by `NuvioReadApplication`: every 6 h, first after 3 min, automatically turned-off sources only, one at a time,
  waits while the player is open — `playerOpened/playerClosed` from `PlayerScreen`), `undo()`, `dismiss()`.
- Automatic disabling: only after TWO genuine failures in a row while other sources worked; comes back on by itself
  with its old settings and its old place among your pins. Sources you turned off are never auto-on (any change you
  make clears the automatic mark; fully-off sources are skipped).
- Already switched to it: the Cinema Sources sheet's right-hand status label (`MenuRow(info = …)`).

## For the Browse / Sources redesign (main Claude)
- Read `info()` per source (both sides) — never add a per-screen checker.
- Show `health.label`, a "stale" marker when `stale`, `lastAttemptAt` (and `lastSuccessAt` when different),
  `progress` while running, `lastFullCheck` / `lastChecked` as the overall time, and `lastRunWasOutage` as a calm note.
- Call `MugiSourceHealth.refreshStaleIfDue(enabledIds)` when Browse → Sources / Discover opens (the existing
  `FenrirReadHealth.checkIfDue()` call in `FenrirRepoHealthCard` / `FenrirSourceDownChip` already does it).

- Show `advice(info)` where a source's detail is shown (it is null when there's nothing to do).

## Tests
`MugiSourceHealthTest` (tsundoku) and `FenrirSourceHealthTest` (composeApp): every status, outage rule, temporary
problems never counting, last success vs last attempt, stale results kept, manual off wins, pins keep their place.
