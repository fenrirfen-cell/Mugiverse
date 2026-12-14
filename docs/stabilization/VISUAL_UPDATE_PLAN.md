# Visual update (both sides) + Cinema scroll glitch — plan

Source of truth: owner's `MugiVerse_Claude_Design_Handoff_2.pdf` (pages 2–6 Cinema/Library/switch/icon menu, 12 Library
Home + thumbwheel). Owner wants ONE APK with both new looks + the glitch fix, tested on the Fold before anything else.

## Root cause of checklist 3b (Cinema glitch at the top)
`MainTabsDestination.kt` places the page at `y = range + MugiHeaderScroll.offsetPx` (layout{} per frame) and
`MugiHeaderScroll` (readmode/ModeBarLayout.kt) consumes scroll to slide the header. Back at the top the header takes the
leftover pull/fling and `onPostFling` animates it: the page moves under the finger → jump/glitch. The design says:
"Animate visual size and opacity without changing layout or hit zones", "no per-frame layout jump".

## Fix (new header model)
- The page never moves: it gets a fixed top content padding = full header height (list scrolls under the header).
- The header is an overlay that switches between FULL (at top) and COMPACT (category pill + Catalogs) from the list's
  real position (firstVisibleItemIndex/offset), animated by alpha/size only. No nested-scroll consumption, no page offset.

## Watch (Cinema Home) — page 4/6
1. Top row: gold straw-hat/compass icon (left) → icon menu sheet; right: Log, Surprise, Alerts (small labels).
2. Category tabs with underline: Movies · TV Shows · Anime · Asian Drama.
3. Chip row: Calendar · Catalogs · All genres · sliders (Browse feed).
4. Scrolled: compact pill "Movies | Catalogs".
5. Icon menu sheet: Home (default feed) · Sources (Aniyomi / CloudStream groups, check on active) · Browse from ·
   Trackers (n connected).
6. Source selected: name + provider line above Continue Watching. Empty/failed: quiet "Try again | Back to Home".
7. Island + Library circle compact on downward scroll (size/opacity only, same hit zones); labels back on scroll up.

## Read (Library Home) — page 2/12
1. Top: "Library" title, Search · Surprise · Alerts · More; chips Browse · Updates (count) · History.
2. Continue Reading card with corner "Sources" tab, Resume.
3. Shelf row: Rediscover · New · Offline · For You · More (exists as MugiShelfChips — restyle/rename).
4. Category tabs + sort; scrolled: pill "Webtoon · 37" + sort.
5. Thumbwheel moves into the island (centre): drag from the top grip, 3 rotating cover previews + "title · 24 / 37",
   release jumps to and highlights the book (replaces the r708 right-edge wheel).

## Order
A. Cinema header model + glitch fix (+ new top/tabs/chips/compact pill).  B. Icon menu sheet + source line.
C. Island compaction.  D. Library top/compact pill.  E. Island thumbwheel.  F. One test APK (test-visual-r7xx).
Status per step is logged below.

## Status
