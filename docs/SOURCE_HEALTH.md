# Source health — final data contracts and integration (branch `feature/source-health`, second Claude, Dec 8)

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
| Authentication required | 401 / login / Cloudflare verification | Cinema: no. Library: the existing pause rule is unchanged (403 counts there) |
| Unavailable | a real fault (script error, 404/410/5xx, parse error) | **yes** |
| Manually disabled | you turned it off (read from your settings, never changed by the checker) | never auto-enabled |
| Never checked | no result yet | — |

Old results are never hidden: `Info.stale` (> 24 h) plus the real `lastAttemptAt`. The last SUCCESS (`lastSuccessAt`)
and the most recent ATTEMPT (`lastAttemptAt`) are kept separately. A run where ≥ 80 % of ≥ 3 sources can't be reached
(timeouts / no connection / 429) is treated as an internet outage and discarded — the last valid results stay, also
across restarts; `lastRunWasOutage` (Library: persisted) tells the UI.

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

## Tests
`MugiSourceHealthTest` (tsundoku) and `FenrirSourceHealthTest` (composeApp): every status, outage rule, temporary
problems never counting, last success vs last attempt, stale results kept, manual off wins, pins keep their place.
