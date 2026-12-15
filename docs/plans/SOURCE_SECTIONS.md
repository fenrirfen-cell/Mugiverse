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

## Limits
- A CloudStream plugin without `tvTypes` is sorted by name, else defaults to Cinema → the override fixes it.

## Verify
Unit tests for the sorting (Aniyomi, CloudStream tvTypes incl. mixed/missing, Stremio prefixes/types, override wins);
emulator: an Aniyomi source and an anime CloudStream source appear only in Ani-Drama's picker; an anime add-on whose
name lacks "anime" moves to Ani-Drama. publish=false.
