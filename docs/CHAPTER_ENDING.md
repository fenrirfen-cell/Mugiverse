# Chapter ending redesign + KB fixes — handoff (Claude 4, Dec 10; owner: Claude 1 and 2 away until Sunday)

Owner-approved design (ZIP `MugiVerse_Chapter_Ending_1`: `references/approved_final.png`, artwork in
`artwork/`). Claude 2 hit his usage limit; this branch takes the feature over. **Not merged, not released.**

## Branches (independent of Claude 1's review)
- App `feature/chapter-ending` = Claude 1's reviewed `integrate/atlas` 6552c3f (= engine/combined + his audit notes)
  + tsundoku gitlink + this doc.
- tsundoku `feature/chapter-ending` = tsundoku `engine/combined` 2b7b6cb + one feature commit (09f2c7c).
- `engine/combined`, `engine/atlas2`, `engine/reliability`, `feature/library-reliability`: **not touched.**
  No reliability code was redone; the per-profile prompt store (`MugiProfileData.scopedName("mugi_chapter_end")`)
  from Claude 3 is kept as is.

## For Claude 1 (integration dependencies)
- Files changed (tsundoku only): `presentation/reader/MugiChapterEnd.kt` (panel rewritten; `FolderPicker`,
  `MugiChapterEndPrompt`, `MugiRopeCorner` signatures unchanged), new `presentation/reader/MugiChapterEndState.kt`,
  `ChapterTransition.kt` (Mugi branch only), `ReaderTransitionView.kt` (+`direction` arg with default),
  `PagerTransitionHolder.kt`, `WebtoonTransitionHolder.kt`, `NovelViewer.kt` (`addMugiLibraryPrompt` /
  `addNextChapterButton` only), 3 webp in `res/drawable-nodpi`, one test. No app (composeApp) code changed.
- Merge path: merge tsundoku `feature/chapter-ending` into whatever tsundoku head you integrate, then point the
  gitlink at that merge. It branches from `engine/combined`, so on top of it the merge should be clean.
- `MugiAddToLibraryPrompt(manga, finished)` keeps its signature (new optional `lightSurface`).

## What it does
- Endings (`MugiChapterEndState.decide`, unit-tested): next chapter exists → Chapter N / Complete + Next cue;
  ongoing latest → "You're all caught up" / "Waiting for the next chapter"; completed story AND a trusted total
  (tracker `totalChapters` or cached `MugiWorkInfo.chapters`) reached → "Story complete" / "The End" /
  "Journey completed"; anything else (unknown/cancelled/licensed status, source paused / login / unavailable /
  not installed, later chapters the reader can't reach, unnumbered chapter, catalogs disagree, completed without
  a trusted total) → "Chapter N / Complete" + "No next chapter available". Only local reads (DB, tracker rows,
  cached work info, source health) — no network at chapter end. Ending never depends on save state.
- Direction from the ACTIVE viewer: R2L pager → "← Next · Chapter N / Swipe right to continue"; L2R pager and
  paged novels → "Next · Chapter N → / Swipe left"; vertical pager → "Swipe up"; webtoon / scrolling novels →
  "Scroll down". The cue line is optionally tappable (same `loadNextChapter()` as before); swipes and tap zones
  untouched. Artwork is never flipped.
- Library row (only for an unsaved, eligible book — existing rules: Mugi host, prompts on, per-book Not now,
  not incognito, not private, **and now also not while the Secret Library view is open or Read is locked**):
  auto-sort sure → "Folder · Auto-sort" + "+ Add to library"; otherwise "Choose folder" (existing picker);
  no folders → "+ Add to library". Saves through the shared `MugiAddToLibrary.save` (dup-tap guard, Secret rules,
  metadata, enhanced trackers) instead of the old card's own copy. On success only: green check "In your library",
  buttons become folder selector + Undo (same geometry). Undo reverses only this prompt's save in this session and
  profile (favourite off + categories cleared, like before); historic membership never gets the prompt or Undo.
  "Not now" keeps the row height ("You can add it any time from the book page"). Errors keep the unsaved state.
- Eligibility: from chapter 2 onward (owner, Dec 10 10:18): number ≥ 2, or for unnumbered chapters the second
  place in the book or later (`MugiChapterEndState.fromSecondChapter`, tested).
- Look: no card; inherits the reader background (white/black/gray/auto). Light pages get darker accents and the
  art on a black rounded vignette; edges of the art fade out. Ice blue #7DD3FC, mint #79D5AB (Voyage keeps gold).
  Serif = system serif (Modern otherwise uses sans; Playfair stays Voyage-only).
- Motion: static art; 280 ms fade + 12 dp rise once per ending per session, 250 ms crossfades on save state;
  skipped when Android animations are off. Art decoded once on IO and cached (3 × ~0.6 MB).
- Layout safety: on fixed pages the art shrinks (hidden < 96 dp) before text clips; horizontal pages can scroll
  vertically for very large fonts; room is left for the existing loading/retry views.

## Known limits
- No real character animation yet (needs frame sequences); static art is the approved fallback.
- Vertical pager with a huge font in landscape can still clip (no vertical scroll there, to keep swipes).
- `UpdateManga.awaitUpdateFavorite(false)` on Undo also notifies source trackers (existing behaviour of removal).
- Not device-tested. Emulator/real-device matrix from the guide is still to do (see checklist below).

## Device checklist (from the guide)
3 endings × saved/unsaved/auto-sort off × vertical/RTL/LTR; unknown metadata; save failure; final vs ongoing
latest; next-page gestures; no scroll jump in webtoon when saving / Not now; Fold cover + inner, tablet,
landscape, font 1.3–2.0×, long titles, missing cover; white/gray/auto backgrounds; rotation mid-save;
regular vs Secret (prompt must not appear in the Secret view); profile switch; Undo; manual folder; tracker and
progress unchanged after Undo; reader load / scrolling time before vs after.

## Build results
- Run 48567386484: compile errors (two imports removed by mistake, one missing) → fixed in tsundoku 1171028.
- Run 48568667996, attempt 1: runner out of memory compiling tsundoku (known flake, as in 48521967343) → rerun.
- Run 48568667996, attempt 2: **success** — composeApp 2283 tests / 0 failures, tsundoku 858 / 0 failures
  (includes the 17 `MugiChapterEndStateTest` cases); APK kept with the run as artifact `MugiVerse-apk`;
  **publish = false, nothing released.** Built from app 1ab1df4-equivalent code (the later merge of
  integrate/atlas only adds docs/AUDIT_r630.md).

## Knowledge Base PR #6 (mugiverse-kb `add-franchises`) — Claude 1's two review fixes, NOT merged
- d0377cb: unlabeled filter now `re.fullmatch(r"Q\d+", label)` (real names like "Queen's Blade" kept);
  several P179 series → lowest Q-id, year → earliest of all rows (deterministic; checked with 20 shuffled orders).
- bf0bd5d: data regenerated by refresh.yml `only_franchises` (run 48571948994): 343 franchises, 1,959 works,
  0 bare Q-ids. The app doesn't read franchises.json yet, so this APK is unaffected. Merge awaits the owner.

## Round 2 (owner, Dec 10 10:18) — one grouped build
- **WebView novels** (`MugiWebChapterEnd`): the same design as HTML in the chapter container, inserted before paged
  mode splits the page (pages/scrolls with the text; nothing overlays the WebView). Decisions/saves are the shared
  native `MugiChapterEndActions`. Bridge `MugiEnd.action(token, name)`: page token + real finger lift within 1.5 s
  (`webTapAccepted`, tested) + must fit the state shown; titles via textContent; art/cover as data: URIs (cover from
  the image cache only). Infinite scroll: shown only when the current chapter has no next chapter (limit: not
  re-evaluated when the last chapter is appended later in the same document).
- **Tap zones**: pager / webtoon / novel tap detectors see every touch, so a tap on "Not now" over a "next" zone also
  turned the page (true for the old card too). A control tap now skips that one zone action
  (`markControlTap` / `tapZoneSuppressed`, 800 ms, tested); zones unchanged otherwise. Horizontal pages: the
  panel's vertical scroll is enabled only when it really overflows.
- **Knowledge Base**: PR #6 merged (main b37b6f7, merge commit) after verifying both fixes and the data (sha256 vs
  index, sources == dist, 343 franchises / 1,959 works, no bare Q-ids, every other shard unchanged). Bundled as v18
  (`scripts/refresh_kb_bundle.py`). Cinema `KnowledgeBase.franchiseOf` → Complete Franchise (Atlas "Franchise"
  chip, Library Story Paths → Complete Franchise) now gets data; parsing made pure and tested against the shipped
  format (`KnowledgeBaseFranchiseTest`). A work in two franchises resolves to the first sorted Q-id (stable).
- **Reader verification**: emulator flow `MUGI_ONLY=reader` in `.github/scripts/mugi_screens.py` (RTL / LTR /
  vertical pager / webtoon: set from the reader menu, swipe turns a page, ending + cue shown, "Not now" doesn't turn
  the page, continues to chapter 3, edge/bottom tap zones move). Results: see below.
- Artwork stays static (no fake character animation) until real frame assets exist.
