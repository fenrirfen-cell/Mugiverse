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
