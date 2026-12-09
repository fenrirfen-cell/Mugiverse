# Book identification — multi-catalog, multilingual (branch `feature/book-identity`, second Claude, Dec 9)

App based on `read-mode` 56366d1c (r615). Library code (tsundoku):
- `book-identity-base` — my work on top of tsundoku 6b6e4eda; **built and tested**; the app's `tsundoku` pointer uses it.
- `feature/book-identity` — the same work merged with the main Claude's latest `integrate/atlas` (r615 corrections),
  conflicts resolved without changing his redesign (see "For the main Claude").

`integrate/atlas`, `read-mode` and `main` are not changed. Nothing is merged, published or released.

## Why r615 matched nothing (139 books: 0 matched, 97 review, 42 unmatched)
1. Only AniList, MyAnimeList and MangaUpdates *tracker links* were read; without them, one AniList title search per book.
   "Matched" only counted tracker links and VERIFIED, and VERIFIED required an author match.
2. Placeholder authors ("Updating", "Unknown", "-") counted as a *different* author → the right entry was rejected.
3. Every tracker's own search goes through its signed-in client: without accounts Smart Sort's MangaUpdates and
   MyAnimeList searches failed silently, so only AniList was ever asked (why MyAnimeList-listed books weren't found).
4. CJK titles were compared word by word (they have no spaces); romanisation spacing broke matches; other names were
   tried only when the first search found nothing; suggestions showed AniList's romanised title first.

## How a book is identified now (cheapest reliable method first; stops when the evidence is sufficient)
1. **Your choice** (any catalog — see Manual correction).
2. **Exact ids, on the phone:** any tracker (AniList, MyAnimeList, MangaUpdates, Kitsu, Shikimori = MAL ids, Bangumi,
   MangaBaka, RanobeDB, Novel Updates); one catalog link per catalog on the book's own page; books read from the
   MangaDex source. MyAnimeList / MangaUpdates ids reach AniList through the Knowledge Base, or by AniList's own `idMal`
   (one exact request); MangaDex / MangaBaka ids through their own link lists. **No AniList entry is required.**
3. **Knowledge Base title index** (offline, `titles.json` once bundled).
4. **Smart Sort's saved ids**, fetched by id (cached; no new search).
5. **Public catalogs by title, no accounts**, in a format-aware order (`MugiBookIdentity.providerOrder`):
   Japanese manga → MyAnimeList, AniList, MangaBaka, MangaUpdates, MangaDex…; manhwa / webtoons → MangaUpdates,
   MangaBaka, AniList, MyAnimeList, MangaDex…; manhua → MangaUpdates, MangaBaka, MangaDex, AniList, MyAnimeList…;
   light novels → RanobeDB, MyAnimeList, AniList, MangaUpdates, MangaBaka…; web / other novels → MangaUpdates,
   MangaBaka, MyAnimeList, AniList, RanobeDB…; every other supported catalog follows as a fallback (Kitsu, Shikimori,
   Bangumi for CJK titles). Smart Sort's type sets the order (any confidence — it never changes what's accepted);
   without it the title's script does (Hangul → manhwa, Chinese → manhua, kana → manga). A catalog whose last request
   failed goes last; one that keeps failing rests. Other names are tried when the first two answers are weak. It stops
   at the first verified work (or a strong one after two catalogs); at most 10 requests per book (most need 1–3).

Entries for the same work in several catalogs are merged by id (`BookMatchRules.cluster`); two different AniList ids
are never merged.

### Verdicts and safeguards (`BookMatchRules.assess`)
| Verdict | When | Used for |
|---|---|---|
| LINKED (exact) | your choice, a tracker, a catalog link on the book's page, MangaDex source | everything, incl. chapter numbers / recaps / continuation points (when on AniList) |
| VERIFIED | title ≥ 90 % + author, or two catalogs list the **same name** (≥ 92 %, not one title containing the other) | story discovery |
| STRONG | (almost) exact, **specific** title (≥ 10 letters or 3 words; CJK ≥ 4 characters), no author to compare, nothing competing, after ≥ 2 catalogs | story discovery only |
| SUGGESTED / UNSURE | genuine ambiguity | your choice (optional) |

Never automatic: a novel vs its adaptation (rejected) · manga vs manhwa vs manhua (your own kind rejects; Smart Sort's
guess keeps it for review) · catalogs that disagree on the format of the same work · another **part, season, sequel,
side story or remake** (numbers, years, "Season", "Part", "Remake", "Remastered", "Side Story"… differ) · a title that
merely contains the book's title (sequel/prequel) · several entries with the same or similar name (similar translated
titles of different works) · a real, comparable, different author. Missing or placeholder authors ("Updating",
"Unknown", "-", scan groups) are unknown, never a conflict; translated spellings and scripts are compared (Chugong /
Chu-Gong / 추공; "Sung-Rak Jang" / "Jang Sung-rak"); names only in another script are "can't tell", not a conflict.

### Titles
- Compared in every form: English, original, romanised, translated, aliases; CJK character by character;
  romanisation spacing / punctuation ignored.
- Shown: the catalog name closest to the **book's Library title**; among equally close names the one in the book's
  script; when nothing is close, a name in the same script (English stays English, Korean stays Korean, Chinese stays
  Chinese) — never a romanisation or the Japanese name just because a catalog lists it first.

### Source-only stories
- Novels, or books from original-fiction sites (Royal Road, Scribble Hub, Wattpad, Tapas, …), that no catalog lists —
  **only when every catalog asked answered** (and AniList, MangaUpdates and MangaBaka were all asked). Any temporary
  error or a resting catalog → "Waiting for retry" (checked again after a day), never source-only.
- Fully usable; not counted as needing review; not searched when the Library opens. Reconsidered when the book's
  details change, when a newer Knowledge Base lists one of its names (checked offline first), and every 90 days.

### Manual correction (optional)
- Search runs in AniList, MangaUpdates, MangaBaka, MyAnimeList and (comics) MangaDex at once; results for the same
  work are merged and show which catalogs list them. A pasted link from AniList, MyAnimeList, MangaUpdates, MangaDex,
  MangaBaka or Kitsu (or an AniList number) is accepted directly. Confirm / Not this work for any catalog.
- Stored by catalog ids (`c<id>` / rejected keys `r<id>`, per profile, moved aside for Secret Library books like the
  older AniList choices). An AniList id for a non-AniList choice is looked up by id later, never by title.
- **Never written to any tracker.**

### Performance and privacy
- One pace per service app-wide (Smart Sort uses the same gates); shared 14-day answer cache with Smart Sort
  (`files/mugi_lookup`, hashed names, ≤ 20 MB); a catalog that fails 4× in a row rests 6 h (not asked).
- Starts a minute after the Library opens, one book at a time, steps aside while reading or searching
  (`MugiSourceHealth.busy()`); checks only new / changed books (and once after a rules change). Catalog requests go
  to the catalogs' APIs, never to your reading sources, so chapter loading isn't affected.
- Only a title or a catalog id is sent; no accounts; Secret Library books are never looked at, searched, stored or
  counted; tracker settings are unchanged; nothing is written to trackers.
- MangaDex: non-commercial use with credit, honest User-Agent, ≤ 1 request / 1.5 s, pauses after 429 / 403.

## Diagnostic report (optional; Book matches → "Matching report", Copy)
Automatically identified · automatically matched for discovery · source-only stories · genuinely uncertain · not
found · waiting for retry · story-tool coverage · coverage by format · which catalogs identified books · reasons ·
catalog requests per book · each catalog's availability (answers, failures, last error and time) · catalogs that
didn't answer. Counts only, no titles; Secret Library excluded. **No accuracy percentage** — the app can't know
which matches are right; that needs real results.

## Real-device test checklist (the build machine can't reach the catalogs)
1. Open the Library, wait ~1 minute, then let it run (watch "Identifying books x/y"); reading or searching should
   pause it. Note how long 139 books take.
2. Matching report → **Catalog availability**: every catalog should show answers. Any with failures: note the last
   error (e.g. HTTP 403 / 429 / timed out) — a parser or access problem for that catalog.
3. Spot-check 10 "Automatically identified" and 10 "matched for discovery" books: right work, right format
   (manhwa ≠ manga ≠ manhua, novel ≠ adaptation), not a sequel / side story / remake.
4. Books you know are on MyAnimeList but not AniList: should be identified (MyAnimeList / MangaBaka / Kitsu ids).
5. Korean / Chinese titles: shown in the same language as in your Library.
6. Source-only: only original web novels; none caused by "Couldn't reach …".
7. Manual correction: search one book, pick a MangaUpdates- or MangaDex-only result; paste a MyAnimeList link.
8. Secret Library: a private book never appears in Book matches or the report; move one in and out — choices return.
9. Report numbers for each group and format, so thresholds can be tuned from real results.

## Data contracts (for the redesign)
- `Match`: `status`, `aniListId?`, `ids`, `providers`, `kindLabel`, `reason`, `exact`, `workKey`, `choices`, `source`.
  `identified` (LINKED / VERIFIED / STRONG) · `usable` (identified + on AniList: discovery) · `trusted` (LINKED + on
  AniList: chapter numbers, recaps, continuation points).
- `Status`: LINKED, VERIFIED, STRONG, SUGGESTED, UNSURE, UNMATCHED, SOURCE_ONLY. `groupOf(match)` → the report's groups.
- `Counts`: `matched` (identified + source-only), `toCheck` (genuine ambiguity), `unmatched`, `sourceOnly`.
- `Choice`: `aniListId` (0 = not on AniList), `key`, `ids`, `providers`, `title` (already in the book's language).
- Actions: `confirmMatch(m)`, `rejectMatch(m)`, `confirmChoice(mangaId, choice)`, `confirmIds(mangaId, ids)`,
  `parseCatalogLink(text)`, `manualSearch(mangaId, text)`, `confirmAll(strong)`, `markNone`, `confirm(mangaId, al)`
  (AniList, kept). `candidateOf(m)` = the matched entry among the choices. `report(context)` = the text report.
- `MugiCatalogs`: catalog clients, `paced`, `cached`, `available`, `availability()`, `CREDIT`.

## For the main Claude
- **The interface should no longer describe AniList as the only catalog.** Your "Data sources & licences" subtitle
  says "AniList and the MugiVerse Knowledge Base": suggest "Public catalogs and the MugiVerse Knowledge Base".
  Keep the full list and licences inside that section (not on the Atlas itself): catalogs = `MugiCatalogs.CREDIT`
  (MangaDex asks for credit), Knowledge Base = `MugiKnowledge.ATTRIBUTION` (now includes the Wikidata titles).
  `IdentityReport` (Book matches, under your section) already shows the credit line; restyle or move it freely.
- **Glass conflict:** your new Library island glass (tsundoku `integrate/atlas` cfbc372e) has no Cinema half in
  `read-mode` yet, so the build's glass-parity check stops any build that combines it with today's Cinema. That's why
  the app points at `book-identity-base`. `feature/book-identity` already contains your cfbc372e merged in: the only
  conflict was `MugiBookMatches.kt` (Modern), resolved by keeping your `MugiDataSourcesSection` and adding
  `IdentityReport` under it. Your redesign isn't overwritten. Take whichever branch suits your order.
- Book matches changes are functional only (lists include STRONG and source-only; Confirm / Not this / Choose work
  for any catalog; search / paste wording); restyle anything.
- Reading Atlas could show `BookMatchRules.displayName(local, names)` for a work's title so it stays in the book's
  language (it currently shows AniList's titles).

## Provider registry (`MugiCatalogs.registry`, also printed in the matching report)
| Provider | Access | Live look-ups | Show its text / art | Cache on phone | Bundle into KB | Optional sign-in adds |
|---|---|---|---|---|---|---|
| AniList | public GraphQL | yes | yes | 14 d | no | your lists (read-only) |
| MyAnimeList | official API, app client id | yes | yes | 14 d (only "as long as reasonably necessary") | **no** (no distributing / publishing) | your manga list (read-only) |
| MangaUpdates | public API v1 | yes | yes | 14–30 d | no | your reading lists |
| MangaBaka | public API | yes | yes (credit; CC BY-NC-SA) | 14–30 d | no (bulk: its own database download) | your library |
| MangaDex | public API | yes | yes (credit) | 14–30 d | no | — |
| Kitsu | public read-only API | yes (id cross-check) | **pending** | 14 d | no | your library |
| Shikimori | public API | yes (id cross-check) | **pending** | 14 d | no | your lists |
| Bangumi | public API v0 | yes (CJK titles) | **pending** | 14 d | no | adult entries in search; collections |
| RanobeDB | public API | yes | yes | 14 d | no | your lists |
| Novel Updates | no API; installed plugin + tracker | **pending** | **pending** | — | no | your reading list (existing tracker login) |
| Webnovel | no API; the book's own source | **pending** | **pending** | — | no | locked chapters (not metadata) |
| Royal Road | no API; the book's own source | **pending** | **pending** | — | no | follows (not needed) |
| Wikidata (KB) | offline | yes | yes | bundled | yes (CC0) | — |

Catalog data and artwork are never bundled into the Knowledge Base unless the licence allows it (only Wikidata,
Dango MIT, anime-offline-database ODbL, Wikipedia CC BY-SA today). Pending = not used for that purpose until confirmed.

## Optional sign-in (proposal, not implemented)
Signing in mostly adds **your own lists**, which are the best identification evidence there is: a Library book that
matches an entry on your MyAnimeList / AniList / MangaUpdates / Novel Updates list gets that list's exact id.
Proposed: read-only list matching through the app's existing tracker logins (no new login screens; tokens stay in the
trackers' existing secure storage; never sent to the Knowledge Base or Friends server; nothing written back), cached
a day, skipped for Secret Library books and in incognito. Bangumi sign-in also reveals adult entries in its search.

## Novels: Webnovel, Novel Updates, Royal Road (investigated Dec 9 — not implemented, awaiting approval)
- None of the three has an official public API; Royal Road staff rejected a request for one. Their terms pages
  couldn't be retrieved for review, so no direct website requests are planned.
- Permitted route: the reading-source plugins you install (the Novel Updates plugin Smart Sort already uses — search +
  details — and Webnovel / Royal Road sources if installed). Proposed: a "plugin metadata" provider in
  `MugiCatalogs` that asks an installed plugin for search results and details (associated names, authors, genres,
  status, cover, type), paced (≥ 3 s), cached, never during chapter loading, and simply silent when the plugin is
  missing or blocked (no Cloudflare / login / captcha workarounds). Books read *from* Webnovel / Royal Road already
  carry that site's metadata (the source *is* the identity): they become source-only stories with full details.
- Priority once approved: Webnovel source / plugin first for Webnovel originals; Novel Updates plugin first for
  translated Chinese / Korean / Japanese novels; RanobeDB, MyAnimeList, AniList for light novels (already).

## Story Intelligence without AniList (proposal for the main Claude — nothing changed in Cinema yet)
Today Story Bridge, Universe Explorer, Release Radar and Story Memory key works by AniList id. What other permitted
sources can give, when a book has no AniList entry (to be added as optional fields, never replacing verified data):
- **Related works / prequels / sequels / adaptations:** MyAnimeList (`related_manga`, `related_anime`, official API,
  app client id), MangaUpdates (`related_series` with relation types; `anime` start / end note — community text, shown
  as "community note", never as a verified continuation point), MangaDex (`related`), MangaBaka (attribution, CC
  BY-NC-SA), Wikidata (series / based on / followed by, CC0 via the Knowledge Base).
- **Publication info:** status, years, volumes / chapters, publishers — MangaUpdates, MyAnimeList, MangaBaka,
  MangaDex, RanobeDB.
- **Covers:** MangaUpdates, MangaDex (credit), MangaBaka, MyAnimeList, RanobeDB. **Banners:** AniList only (Kitsu
  is "awaiting approval" in StoryIntel's registry).
- **Character names / portraits:** no reliable permitted source besides AniList (MyAnimeList's official API has no
  characters; Jikan is excluded; Wikimedia Commons doesn't host copyrighted character art). Without AniList: show none.
- **Release Radar:** anime adaptations via MyAnimeList ids → anime-offline-database (KB #2, offline); new chapters
  only from your own sources (already).
- **Unchanged and strict:** chapter mappings, recaps and continuation points need exact links + cited sources.

## Knowledge Base (separate; merge order unchanged)
`mugiverse-kb` PRs: #1 types → #2 anime-offline-database + MAL map → #3 Wikipedia volume summaries → #4 multilingual
title and author index (Wikidata CC0: 10,189 works, 45,567 names; mostly Japanese works). Each is based on the
previous one; "Create a merge commit". After approval: bundle with `scripts/refresh_kb_bundle.py` (one data-only commit).

## Remaining limits
- Live catalog answers are untested (no network from the build machine): parsers are unit-tested against documented
  response shapes; a catalog that changes its format simply gives no answers (the report shows it).
- Wikidata (KB #4) covers few manhwa / manhua; those rely on MangaUpdates, MangaBaka and MangaDex.
- Story tools (episode / chapter links, recaps) still need an AniList entry; a work only on other catalogs is
  identified but has less story information.
- No accuracy figure until real results come in.
