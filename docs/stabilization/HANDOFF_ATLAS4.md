# Handoff: Atlas-4 test build (r703) — for any Claude that continues this

Owner-approved plan (2026-12-13): first release from docs/stabilization/REVIEW_DESIGN_HANDOFF_2.md.
- Claude A (Cinema fixes) → branch `feature/atlas-4-a` (app repo only): use-your-own Trakt/Simkl/MDBList key,
  Settings single header + bottom padding, title page (no availability card, Characters button instead of Story tools,
  "Plugins · checking" only while checking), `AppFeaturePolicy.atlasEnabled` (default false).
- Claude B (navigation) → branch `feature/atlas-4-b` in BOTH repos (app + tsundoku1.0.0, submodule pinned): round
  Library/Watch buttons as the only mode switch, island swipe off, compass tap does nothing (hold = Secret Library),
  keep tab/category/sort/scroll when switching, Atlas Radar entry hidden.
- B owns all navigation files (cm/mugi/MugiClearWater.kt, MainTabsDestination.kt, MugiShell.kt, androidApp/, reader
  HomeScreen + MugiReadClearWater); A reports needed changes there instead of editing.

## Lead's remaining steps
1. Wait for both CI runs (fenrir-build.yml, publish=false, build_number 702) to pass on each branch.
2. Create `feature/atlas-4` from `feature/atlas-3`, merge `-a` then `-b` (app); submodule pin = B's reader commit.
   Apply any cross-file notes from the helpers' reports.
3. Review the combined diff. Run fenrir-build.yml on `feature/atlas-4` with publish=false, build_number=703.
4. Post it: write `.github/test-build-request.txt` (line 1 run id, line 2 `test-atlas4-r703`) and push — the
   test-build-post.yml workflow checks signing key/package vs r649 and posts a pre-release (never `fenrir-*`).
5. Give the owner the Fold checklist IN THIS ORDER: (1) install over r701 without uninstalling and confirm Library,
   Secret Library, plugins, add-ons and settings are intact; (2) mode switch keeps place both ways; (3) paste Trakt key,
   sign in, progress source Trakt, Continue Watching returns; then Settings rows/header, title page, compass, Atlas gone.
Nothing goes to the update channel until the owner has tested it.

## Status 2026-12-13 (lead)
Done: A and B merged into `feature/atlas-4` (follow-ups: dead swipe settings removed; Atlas entries use
`AppFeaturePolicy.atlasEnabled`). CI run 49175262249 green (build + all tests). Posted as pre-release
`test-atlas4-r703` (versionCode 161703, package com.fenrirread.app, same signing cert as r649/r701).
Next: owner's Fold test (checklist above + locked Secret Library Watch button → Cinema, Library stays locked on return).
Nothing published to the fenrir-* channel. Known risks: Keystore failure falls back to plain Trakt tokens; iOS keys
unencrypted; other profiles' Simkl/MDBList caches not cleared on key change; lens sits off-centre beside the new button.

## r704 (in progress)
Only change: tracker sign-in redirects renamed to mugiverse://auth/trakt and mugiverse://auth/simkl (owner wants no
nuvio:// in his setup; small group = his own Trakt Development app, up to 16 users). If the build passes, post it with
.github/test-build-request.txt (run id, `test-atlas4-r704`, notes). Dropped: 3:4 covers (640:700 is the tome frame
picture, the cover window inside is already portrait) and the leftReadAt cleanup (no visible gain).

r704 posted: pre-release test-atlas4-r704 (versionCode 161704, same cert). Verified the APK carries mugiverse://auth/trakt and /simkl. Next: owner Fold test.

## r705 (lead, in progress)
Commits on feature/atlas-4: 6e2af22 (Trakt PKCE, MDBList key change clears every profile's synced lists),
df6f77e ("Based on" chip, build uses repo variable TRAKT_CLIENT_ID).
- Trakt: PKCE S256 (verifier stored in TraktAuthState.pendingCodeVerifier, reuses Simkl's PKCE helpers). Token,
  refresh and revoke bodies leave client_secret out when empty. A Client ID alone counts as complete. Secret field
  in the key editor says "leave empty if Trakt shows none". Tests: TraktPkceTest (RFC 7636 vector), TrackerKeysTest.
- Owner's built-in Client ID: GitHub repository VARIABLE `TRAKT_CLIENT_ID` (not a secret: PKCE ids are public). The
  workflow drops any older TRAKT_CLIENT_ID/SECRET lines from LOCAL_PROPERTIES when the variable is set. Trakt app
  redirect must be mugiverse://auth/trakt.
- "Based on a manga/novel/manhwa/manhua" chip beside Characters (AtlasXHost.DetailsCharactersButton). Offline from the
  bundled KB (basedOn.json + types.json/titles.json); shown only when all source works share one kind (1,912 of 2,435
  anime). Tap shows the source title and "Find in Library" (AtlasXHooks.findInLibraryIds with the AniList id).
  Never says "Original". Lookup runs on Dispatchers.Default. Tests: BasedOnTest.
- CI run 49207606304 green. Posted pre-release test-atlas4-r705 (post run 49210329954). Next: owner Fold test.

## r706 / r707 (lead)
- r706 (run 49212814264): same code as r705 built with the repo variable TRAKT_CLIENT_ID (log: "Trakt Client ID from
  repository variable."). Owner signed in to Trakt with it.
- r707 (b2c26e0, run 49216501608, posted test-atlas4-r707): owner "PIN to open" On/Off (flags mugi_profiles /
  owner_pin_to_open; PIN still guards add/manage), owner "Remove PIN" only with no Kids profile, with a warning
  (owner_chose_no_pin skips the "set a PIN first" step). Pure rules + tests in MugiProfileUnlock(Test). The Secret
  Library lock is separate and unchanged. First run failed only on the Robolectric download; the re-run passed.
- Checked before choosing the next work: Smart Shelves already exist (Library status filters: Reading now / Caught up /
  On pause / Not started / Finished), and so do Rediscover and For You on both sides. "Has an anime" on book pages
  waits for engine/book-identification-v2 (it rewrites MugiBookIdentity). Proposed next: Library home redesign.

## r708 (lead): Library home — posted test-atlas4-r708 (run 49222420917; first run failed on a compile error, fixed in reader 2nd commit)
Reader branch `feature/library-home` (tsundoku1.0.0, from 6d348cb): ec4a7c2 Smart Shelves chips, 42f29a7 thumbwheel.
App pins it in a9ea687. Most of the approved Library layout already existed (slim Continue Reading, Rediscover row,
category rail with counts + Sort, title under covers), so r708 adds the two missing parts:
- `MugiShelves.kt`: chips under Rediscover (Modern, regular Library only): For You (opens FenrirReadForYou), New
  chapters (started, unread, newest chapter after last read), Expected soon (nextUpdate within 7 days, not ended),
  Ready offline (downloaded + unread; DownloadManager counts, computed off the main thread), Almost finished (≤3
  chapters or ≤10% left). Empty shelves hide; tap filters the current page (LibraryContent getItemsForCategory),
  tap again / "All books" clears; dropped on entering the Secret Library. Tests: MugiShelvesTest.
- `MugiThumbwheel.kt`: right-edge wheel on pages with ≥30 books, shows while scrolling + 1.5 s, only the handle
  takes the drag, title bubble, haptic every 10 books; grid index = book + 1. Tests: MugiThumbwheelMathTest.
Fold checks: chips counts look right; filter + clear; Secret Library shows no chips; wheel doesn't block edge
swipes or the island; wheel lands on the right book.

## r709 (lead, in progress): instant For You on both sides
- Cinema (app e0ed0bd, `readmode/FenrirForYou.kt`): rows saved per MugiVerse profile file `mugi_foryou` (installed in
  AtlasExpansionWiring), key per Cinema profile. Shown at once on open; refreshed when older than 6 h; daily warm-up
  60 s after start (FenrirForYouHost LaunchedEffect, once per run); a failed/offline refresh keeps saved rows.
- Library (reader feature/library-home, `FenrirRecs.kt` FenrirReadForYou): saved in `mugi_foryou_read` per profile;
  restore drops rows whose seed book is now private and items now in either library (`keepSaved`, tests in
  ReadForYouSavedTest); refresh after 6 h. No warm-up on the reader side (needs source calls; only on open).
- CI run 49226892964 green; posted test-atlas4-r709. Next per plan: shared Movies/TV/Anime/Drama classifier, then Calendar Following + title-page Follow.

## r710 (lead, in progress): one shared Movies / TV / Anime / Drama rule
- `features/anidrama/MediaClassifier.kt` (+ MediaClassifierTest): classifyTv (Japanese animation → Anime; other
  animation → TV; live action by origin country KR/CN·TW·HK/JP/other Asian, language only when no country) and
  isAnimeFilm. Used by: CinemaReleases (TV calendar now keeps Western cartoons, drops anime and K/C/J dramas;
  discover no longer excludes genre 16), DramaRepository.search + regionOf, AtlasRepository.tvKind,
  AtlasUniverseRepository.tvKind. New DramaRepository.isAnimeFilm (movie origin/production countries).
- VoyageDramas.learnShows now also checks films (anime film → anime set, so Library mugiKind = Anime and Voyage
  counts it); checked set renamed voyage_drama_checked_v2 so old "not a drama" answers are asked again once.
- Surprise: falls back to VoyageDramas.isAnime before the mode guess.
- Not changed (no TMDB facts there, id/genre based): voyageModeForWatch, FenrirHomeFilter.kindOf.
- CI run 49310024301 (build 710). Next: Calendar "Following" + title-page Follow (see review table row).
