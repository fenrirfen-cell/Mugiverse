# Source health — data and integration notes (branch `feature/source-health`, second Claude, Dec 8)

Based on `integrate/atlas` 54b0d56a (app) / tsundoku 7f888956. Nothing in `integrate/atlas`, `read-mode` or `main`
was changed. Visuals are the main Claude's (Browse redesign); this branch only changes behaviour and adds data.

## Library (tsundoku) — ONE store: `eu.kanade.presentation.library.components.MugiSourceHealth`
Read by the Library Sources popup (`MugiQuickSources`), Browse → Sources (`FenrirCheckSourcesCard`, row dots via
`fenrirReadHealthColor`), Discover rows (`FenrirBrowseExtras` → `fenrirReadHealthColor`), Extensions
(`ExtensionsScreen`), the book page (`FenrirBookPage`, `MugiBookSources`). `FenrirReadHealth` is now a view of this
store (same API as before, so existing screens didn't change).

| Data | Type | Meaning |
|---|---|---|
| `results` / `resultsFlow` | `Map<Long, Result>` | per source id: `status`, `ms` (time taken), `at` (last checked), `error` (short type, never a URL/title), `fails` (Unavailable in a row), `lastOk` (last success) |
| `of(id)` / `latest(id)` | `Result?` | fresh only (< 24 h) / also old (`isStale()`) |
| `Status` | enum | WORKING · SLOW (> 3 s) · UNAVAILABLE · OFFLINE (no connection / timeout) · RATE_LIMITED (HTTP 429) · NOT_CHECKED |
| `progress` / `progressFlow` | `Progress(running, done, total, background)` | checking progress |
| `checking` | `Boolean` | a check is running |
| `lastFullCheck` | `Long?` | when the last manual full check finished (persisted) |
| `lastRunWasOutage` | `Boolean` | the last run was thrown away (most sources Offline → your internet) |

Actions: `checkAll(ids)` (manual; keeps running when you leave the screen), `cancel()`, `refreshStaleIfDue(ids)`
(call when a sources screen opens: only results > 24 h old, at most every 6 h, only with a validated connection, 2 at
a time with a pause). Automatic pausing of genuinely broken sources and resuming them is `MugiSourcePause`
(`isPaused(id)`, `pausedIds()`, `version` to refresh); checks and searches both feed it. It never touches
`SourcePreferences.disabledSources` (your own on/off), pins (`ToggleSourcePin`) or `MugiSourceOrder`.

Rules: Offline / timeout / 429 never count as a failure; a source unreachable in two checks in a row while others
answered becomes UNAVAILABLE ("Not reachable in two checks"); a run with ≥ 3 sources and ≥ 80 % Offline is
treated as an outage and discarded (previous results stay). Storage: SharedPreferences `mugi_source_health`.

## Cinema (composeApp) — `com.nuvio.app.readmode.FenrirSourceHealth`
Read by the Cinema Sources sheet (`FenrirSourceHomeUi`) and its source rows.

| Data | Type | Meaning |
|---|---|---|
| `status` | `Map<String, Status>` | fresh results (< 24 h) + `Checking` for sources being checked; key = home source id |
| `entries` | `Map<String, Entry(status, at, strikes)>` | every saved result with its own time (also old ones) |
| `lastChecked` | `Long?` | last full check (persisted) |
| `progress` | `Progress(running, done, total, background)` | |
| `running` | `Boolean` | |
| `lastRunWasOutage` | `Boolean` | last run discarded as an outage |
| `turnedOff` / `turnedBackOn` | lists | what the last run turned off (Undo) / back on |

Actions: `checkAll()`, `refreshIfStale()` (call when the Sources sheet opens — already wired), `recheckTurnedOff()`,
`undo()`, `dismiss()`. Persisted via `install()` in `NuvioReadApplication` (key `fenrir_source_health`).

Rules: a source is turned off (`FenrirSourceFlags.autoTurnOff`) only after TWO real failures in a row while other
sources worked; network errors, timeouts and 429 never count; runs where ≥ 80 % fail are discarded. It comes back on
by itself when it works, with its old settings **and its old place in the pinned order** (new `#autopin` in the
flags file). A source you turned off yourself is never auto-off/on (any change you make clears the automatic mark,
and fully-off sources are skipped).

## For the Browse redesign (main Claude)
- Use the stores above; don't add per-screen checks. Show `progress` while running, `lastFullCheck` /
  `lastChecked` as the overall time, `Result.at` / `Entry.at` per source, and `lastRunWasOutage` as a calm note.
- Call `MugiSourceHealth.refreshStaleIfDue(enabledIds)` when Browse → Sources / Discover opens (Browse → Sources
  already does through `FenrirReadHealth.checkIfDue()` in `FenrirRepoHealthCard`; the Library popup does it itself).
- Paused sources: `MugiSourcePause.isPaused(id)` (skipped in searches; tried again daily or after any success).

## Tests
`MugiSourceHealthTest` (tsundoku): classification, outage rule, failures-in-a-row, unreachable twice.
`FenrirSourceHealthTest` (composeApp): outage rule, failure kinds, strikes, pin position restore, manual choice kept.

## Known limits (Dec 8, 19:45 — answered to the owner; changes need the owner's approval)
- **Recovery without opening Sources:** Library — yes: a paused source is tried again in normal searches after 24 h
  and any success (search, health check, extension update) resumes it. Cinema — not yet: automatically turned-off
  plugin sources are re-checked only when the Cinema Sources sheet opens (`recheckTurnedOff` / `refreshIfStale`),
  because they're also left out of Home, search and streams.
- **Timeouts:** Library records a timeout as OFFLINE with `error = "Timed out"` (separate from UNAVAILABLE, which
  is a confirmed fault); twice in a row while other sources answered → UNAVAILABLE "Not reachable in two checks".
  Use `Result.error` to label it "Timed out" rather than "Offline". Cinema keeps the last real result for a source
  that timed out and doesn't store the failure kind yet (no "timed out" status to show).
- **Outages / restarts:** results are persisted; outage runs are discarded on both sides, so the last valid results
  survive both. The "outage" note itself (`lastRunWasOutage`) is not persisted. `of(id)` / `status` hide results
  older than 24 h; `latest(id)` / `entries` still have them with their time.
- **Screens on the old adapter** (`FenrirReadHealth.status`: Checking / Working / Slow / Broken) don't see Offline,
  Rate limited, timeouts or ages — new designs should read `MugiSourceHealth` directly.
