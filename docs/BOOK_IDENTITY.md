# Book identification — multi-catalog, multilingual (branch `feature/book-identity`, second Claude, Dec 9)

Based on `read-mode` 56366d1c (r615) / tsundoku 6b6e4eda. `integrate/atlas`, `read-mode` and `main` are not changed.
Visuals belong to the main Claude: the two Book matches screens only got text, list filters, a source-only list and
the optional report; Reading Atlas itself is unchanged (it reads the same `matches()` / `counts()`).

## Why r615 matched nothing (139 books: 0 matched, 97 review, 42 unmatched)
1. Only AniList, MyAnimeList and MangaUpdates tracker links were read; with none, every book went to one AniList title
   search. "Matched" only counted tracker links and VERIFIED, and VERIFIED required an author match.
2. Placeholder authors ("Updating", "Unknown", "-") counted as a *different* author → the right entry was rejected.
   Different spellings / scripts (Chu-Gong vs Chugong, 추공 vs Chugong) also counted as conflicts.
3. Every tracker's own search goes through its signed-in client → without accounts Smart Sort's MangaUpdates search
   failed silently, so Smart Sort only ever asked AniList.
4. Chinese/Japanese/Korean titles have no spaces, so word comparison only matched exact strings; romanisation spacing
   ("Na Honjaman" / "Na Honja Man") failed; other names were searched only when the first search found nothing.
5. Suggestions displayed AniList's romanised title first (Korean/Chinese romanisation looked "Japanese").

## What it does now
- **Exact ids (no network):** any tracker (AniList, MyAnimeList, MangaUpdates, Kitsu, Shikimori = MAL ids, Bangumi,
  MangaBaka, RanobeDB, Novel Updates), one catalog link per catalog on the book's own page (AniList, MyAnimeList,
  MangaUpdates, Kitsu, MangaDex, MangaBaka), and books read from the MangaDex source (the book *is* that entry).
  MyAnimeList / MangaUpdates ids reach AniList through the Knowledge Base, or by AniList's own `idMal` (one exact
  request), MangaDex / MangaBaka ids through their own link lists. A book doesn't need AniList to be identified.
- **Catalog check (background):** Smart Sort's saved ids fetched *by id* first; then the KB title index (offline,
  when bundled); then public catalogs by title, in a format-aware order — manhwa/manhua: MangaUpdates, AniList,
  MangaBaka, MangaDex…; manga: AniList, MangaBaka, MangaUpdates, MangaDex…; novels: AniList, MangaUpdates,
  MangaBaka, RanobeDB, MyAnimeList… (Kitsu, Shikimori; Bangumi for CJK titles). Other names are searched when the
  first two answers are weak. It stops as soon as a work is verified (typically 1–3 requests per book).
- **Catalogs merge by id** (`BookMatchRules.cluster`): the same work in AniList + MangaBaka + MangaUpdates is one
  work; two different AniList ids are never merged.
- **Verdicts:** VERIFIED (title ≥ 90 % + author, or two catalogs agree at ≥ 85 %), STRONG (≥ 95 % title, no author to
  compare, nothing competing — discovery only), SUGGESTED / UNSURE (genuine ambiguity → review), SOURCE_ONLY,
  UNMATCHED. A novel is never its adaptation; manga / manhwa / manhua never mix (a guessed Smart Sort kind that
  differs keeps it for review; your own kind rejects).
- **Source-only stories:** novels (or books from original-fiction sites: Royal Road, Scribble Hub, Wattpad, Tapas…)
  that no catalog lists, after the main catalogs (AniList, MangaUpdates, MangaBaka) answered. Not counted as
  needing review, not searched again until the book's details change. If a main catalog didn't answer, it's
  "Couldn't reach … — will try again" (retried after a day) instead.
- **Performance:** one pace per service app-wide (Smart Sort uses the same gates), a shared 14-day on-phone answer
  cache (`files/mugi_lookup`, hashed names, ≤ 20 MB), waits for reading / searches (`MugiSourceHealth.busy()`), starts
  from the Library a minute after it opens, only checks new / changed books (and once after this rules change).
- **Privacy:** Secret Library books are never looked at, searched or included in the report; only a title or a
  catalog id is sent; no accounts; tracker records are never written.
- **MangaDex:** used under its API policy (non-commercial, credit, honest User-Agent, < 1 request / 1.5 s; pauses
  after 429/403). Credit line: `MugiCatalogs.CREDIT` (shown on both Book matches screens).

## Data contracts (for the redesign)
`MugiBookIdentity.Match` — new fields: `ids` (per catalog), `providers`, `kindLabel`, `reason` (code), `exact`.
- `identified` = LINKED / VERIFIED / STRONG (with or without AniList) · `usable` = identified and on AniList (story
  discovery) · `trusted` = LINKED with AniList (chapter mappings, recaps, continuation points — unchanged rule).
- `Status`: LINKED, VERIFIED, **STRONG**, SUGGESTED, UNSURE, UNMATCHED, **SOURCE_ONLY**.
- `Counts.matched` = identified + source-only; `Counts.sourceOnly`; `toCheck` = suggested + ambiguous (unchanged).
- `report(context)`: plain-text coverage by format, catalog and reason (optional; nothing waits for it).
- `MugiBookIdentity.identifiedKind(context, mangaId)`: Smart Sort reads a verified work's type from it.
- `MugiCatalogs`: the public catalog clients (+ `paced`, `cached`, `anilistText` shared with Smart Sort).

## For the main Claude
- Library side: tsundoku `feature/book-identity` = 79a03e99 (my work, built and tested: run 48277670959, 2,259 /
  704 tests, 0 failures) + a merge commit with your `integrate/atlas` cfbc372e (one conflict in `MugiBookMatches.kt`,
  Modern: kept your `MugiDataSourcesSection`, added `IdentityReport` under it). The app pointer stays at 79a03e99:
  your new Library island glass has no Cinema half in `read-mode` yet, so the glass-parity check stops any build that
  combines them (run 48282650282). Merge either commit; the merge one saves you the conflict. Your Atlas tiles keep working
  (`matched` now includes automatic identifications and source-only stories; `toCheck` = genuine ambiguity only).
- Your "Data sources & licences" subtitle still says "AniList and the MugiVerse Knowledge Base": the catalogs are now
  AniList, MangaUpdates, MangaBaka, MangaDex, MyAnimeList, Kitsu, Shikimori, Bangumi, RanobeDB — `MugiCatalogs.CREDIT`
  has the wording (MangaDex asks for credit). Restyle anything freely.

## Limits
- Manual correction is still by AniList entry (a work only on MangaUpdates/MangaDex can be identified automatically
  but not picked by hand yet).
- Live catalog answers couldn't be tested from the build machine (no network to the catalogs): parsers are unit-tested
  against documented response shapes; if a catalog changes its format it simply gives no answers (others continue).
- The KB title index (`titles.json`, PR #4) is used once the Knowledge Base bundle includes it.
