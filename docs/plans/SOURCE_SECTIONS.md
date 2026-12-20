# Plan: keep anime / drama sources in the Ani-Drama section (agreed Dec 13, NOT STARTED)

Owner's request: CloudStream plugins and Aniyomi extensions are mostly anime; they should appear in the Ani-Drama
section, not Cinema. **Owner said: wait — do it as part of the next big update, not as its own build.**

## Today (as found Dec 13)
- CloudStream / Aniyomi sources are offered only in Cinema's source picker (`readmode/FenrirSourceHome.kt`,
  `MainTabsDestination.kt` → `MugiTopBar` `onSourcePicked`). The Ani-Drama tab has no source picker.
- Stremio add-on rows move to Ani-Drama by keyword guess only (`features/anidrama/AniDramaRows.regionOf`: content
  type "anime" or words like anime/kitsu/anilist/crunchyroll in the row title/subtitle/add-on name). Add-ons named
  e.g. Aniwatch, Aniwave, Miruro, Zoro, or rows called "Popular"/"Series", stay on Cinema Home.

## Plan
1. **Section per source, decided from what it declares:**
   - Aniyomi extensions → always Anime (the format is anime-only).
   - CloudStream plugins → their repository's `tvTypes` (already downloaded with the repo list; no new requests):
     Anime / AnimeMovie / OVA → Anime; AsianDrama → Asian Drama; Movie / TvSeries → Cinema; a mix → Cinema.
   - Stremio add-ons → manifest `idPrefixes` (kitsu, mal, anilist, anidb) or `types` containing "anime" → Anime;
     then the existing keyword check as the last fallback.
2. **Owner override per source:** Settings → Sources, "Show in: Cinema · Anime · Asian Drama", remembered,
   always wins over the automatic choice.
3. **Ani-Drama gets the same source picker**, listing only anime/drama sources; Cinema's lists the rest.
4. Unchanged: Continue Watching, playback, existing picks, "keep these rows on Home too" setting. No servers.

## Also fix in this update (owner report, Dec 13)
After picking a CloudStream/Aniyomi source as Home, the owner can't get back to the Stremio add-on home. Details and
leads in `docs/HANDOFF_CURRENT.md` (Dec 13 bug note). The reworked pickers must always show a clear way back to
"Nuvio Home" (Stremio add-ons) in both Cinema and Ani-Drama.

## Also in this update: chapter-ending landscape fix (owner, Dec 15)
Vertical pager + very large font in landscape can clip the chapter-ending panel (`docs/CHAPTER_ENDING.md`, known
limits). Fix inside the chapter-ending code only (no other app changes), keep page swipes working, and verify on the
emulator in landscape at font 1.3–2.0× together with this update's checks.

## Also in this update (owner, Dec 20)
### Plugin updates from the notification (Library + Cinema)
- One combined notification with **Update all** (no trip to Manage extensions). File plugins (CloudStream, Cinema
  scrapers) update in the background; app-style extensions (Library, Aniyomi) update without prompts only with the
  existing **Private** installer (Settings), otherwise Android asks per extension. Stremio add-ons need nothing.
- **Privacy (owner):** reading-side updates show only a count ("3 reading extensions"), never names; tapping that part
  opens the reading side's extension list, behind the Library lock if it's locked. Cinema may show names.
- Upgrades agreed: keep the previous version and test the source after updating → roll back automatically if broken;
  optional auto-update on Wi-Fi + charging; per-plugin "Skip this version"; hold an update whose signing key changed.
- Today: `extension/api/ExtensionUpdateNotifier.kt` only opens the Extensions screen.

### Backup sources that don't work (owner's screenshot: MangaDex lacks #42 of a book; one backup had no working
chapters)
- Cause found: "Find backup sources for me" (Smart Sorter → `MugiAltSources.autoFind` / `findBackupsForSource`) adds
  a backup on an exact title match only, never checking chapters open; Auto then uses "the first backup that answers"
  (`firstWorking`) even if its pages fail.
- Fix: add a backup only after one chapter actually opens and it covers the chapters being read; match with
  AniList/MangaUpdates ids, not the title alone; re-check existing auto-added backups and mark broken ones "Not working
  for this book" (not deleted). Auto: per-chapter fallback across sources (note "Read from …"); skip broken backups; a
  source you picked that lacks a chapter offers one tap "Read #42 from …" instead of the dead-end toast.
- Replacing a saved backup: suggest with confidence, never swap without the owner's tap.
- Upgrades agreed: prefer the same scanlation group; check the next chapter's availability ahead (rate-limited); chapter
  map per source in the Sources sheet; numbering offsets / decimals; owner's priority order; downloads use the
  fallback; Secret Library books stay inside their profile (finder already skips them).

### Cinema: Nuvio update clash (owner, Dec 20 — details to confirm with the owner)
- Our Cinema side is based on an older NuvioMedia/NuvioMobile and shares no git history with it (imported as one
  commit), so upstream can't simply be merged: compare upstream changes since our base and port them selectively,
  keeping MugiVerse code where they clash and the approved Modern/Voyage designs. Needs read access to
  NuvioMedia/NuvioMobile (add the repo to the session). The in-app updater already prefers the Fenrir repo
  (`AppUpdaterRepository` → `FenrirUpdates.repo`); check it can never offer stock Nuvio's APK.

### Cinema: switch link when it takes too long
- Exists from upstream: `streamAutoPlayFallbackOnFailure` (off by default), only for auto-picked links and the
  internal player; startup timeout 15 s, up to 3 sources (`PlayerScreenRuntimeEffects.kt`).
- Add: also for links the owner picks (setting), stalls mid-play (buffering too long / repeatedly) switching at the
  same position, prefer the same quality/language/subtitles, skip links that failed recently, small "Switched to
  another link · Go back" note, stop after a few tries.

## Limits
- A CloudStream plugin without `tvTypes` is sorted by name, else defaults to Cinema → the override fixes it.

## Verify
Unit tests for the sorting (Aniyomi, CloudStream tvTypes incl. mixed/missing, Stremio prefixes/types, override wins);
emulator: an Aniyomi source and an anime CloudStream source appear only in Ani-Drama's picker; an anime add-on whose
name lacks "anime" moves to Ani-Drama. publish=false.
