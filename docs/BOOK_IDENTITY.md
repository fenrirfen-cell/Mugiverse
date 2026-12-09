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

## Live catalog verification (Dec 9, after r634)
Probe from a GitHub runner (`mugiverse-kb` branch `probe-catalogs`, runs 48360030153 and 48360390510): the app's
exact requests, headers and pace for 9 titles (manga, manhwa, manhua, Korean title, light novel, Chinese web novel in
English and Chinese). **All 9 catalogs answered HTTP 200 and every field the parsers read was present** — AniList,
MangaUpdates (+ series details), MangaBaka (`source.anilist / my_anime_list / manga_updates` ids), MangaDex (links,
original language, authors), MyAnimeList (client id only, no sign-in), Kitsu (mappings), Shikimori (`shikimori.io`),
Bangumi, RanobeDB. Findings acted on:
- "Lord of the Mysteries" (Chinese web novel) isn't on AniList; MangaUpdates, MangaBaka and MyAnimeList have it.
- MangaUpdates' top hit for "Mushoku Tensei" was a **doujinshi** → doujinshi is now its own type and is never the
  work it's based on (`kindOf("Doujinshi") = DOUJINSHI`, always rejected).
- Bangumi returns unrelated results for Latin titles (it's only asked for CJK titles — confirmed right).
Still needed: your real library (accuracy; the matching report shows each catalog's availability on the phone).

## Novels: Webnovel, Novel Updates, Royal Road (implemented Dec 9, through installed plugins)
- No public APIs; reached **only through the reading-source plugin you installed** for that site
  (`MugiCatalogs.novelPlugin`): search + details of the closest result (other names from "Associated Names",
  authors, genres, status, cover). One request every 3 s per site, cached two weeks, background only (never during
  reading / chapter loading), silent when the plugin isn't installed, never past Cloudflare / logins / captchas.
- Order for novels (`providerOrder`, `novelFlavor` from the book's own title script, genres and description):
  translated Chinese / Korean / Japanese → Novel Updates, MangaUpdates, MangaBaka, MyAnimeList, AniList, Webnovel…;
  English originals (LitRPG, progression…) → Royal Road, Webnovel, MangaUpdates…; other web novels → Webnovel,
  Novel Updates, MangaUpdates, MangaBaka, Royal Road…; light novels → RanobeDB, MyAnimeList, AniList, Novel Updates….
- A book read **from** the Novel Updates source is that entry (exact id `nu`). A book read from Webnovel or Royal
  Road that no catalog lists is a source-only story named after its site ("Original story on Royal Road …").
- Manual search also asks your installed novel plugins for novels.

## Story information without AniList (implemented Dec 9: `MugiWorkInfo`)
For identified books AniList doesn't list, by exact ids only (never titles), in the background after identification,
cached two weeks; screens read the cache only:
- **Related works** with their relation (Sequel, Prequel, Side story, Spin-off, Alternative version, Main story,
  Source): MyAnimeList `related_manga`, MangaUpdates `related_series`; non-story relations (character, summary,
  doujinshi…) left out.
- **Anime adaptations:** MyAnimeList `related_anime` → AniList anime by the same MyAnimeList id (exact) — with
  status, date, episodes and cover, so Watch / Release Radar work. An adaptation AniList doesn't list under that id is
  named but gets no Watch button.
- **Publication info:** status, years, volumes, chapters, original publishers, cover (MyAnimeList, MangaBaka,
  MangaUpdates). MangaUpdates' anime coverage note is kept as `animeNote` — a *community note*, never a verified
  continuation point.
- **Reading Atlas** (`MugiReadingAtlas.load`): these books now appear with their related works and adaptations
  (`bookFromCatalogs`), credited ("Story details from MyAnimeList, MangaUpdates"). Exact links (trackers, MangaDex,
  Novel Updates source, your choice) get the Atlas tools (Universe, Story Memory, Planner; Story Bridge when an anime
  is linked) — the KB-backed parts (Wikipedia recaps, verified episode ↔ chapter points) simply stay empty without an
  AniList id. Unconfirmed books show Confirm / Fix like before; Confirm now uses the work's catalog ids.
- **Not available without AniList:** character names / portraits, banners (no permitted source). Not invented.

## For Claude 1 (UI) — what changed in your area and what you can use
- `MugiReadingAtlas.kt` (data only): `Book.ids`; `bookFromCatalogs()`; books without AniList appended to the list;
  the Confirm action calls `confirmIds` when `aniListId == 0`. No layout, colour or text style changed.
- Related-manga items of these books use **negative ids** (list keys, never AniList ids) plus `ref`; anime works always
  carry exact AniList ids. Use `AtlasPlusWork.aniListId` (null when not on AniList) for anything that talks to AniList.
- New data you can show (optional): `MugiWorkInfo.cached(context, mangaId)` → `status`, `years`, `volumes`,
  `chapters`, `publishers`, `cover`, `related`, `animeNote` (label it "community note"), `providers` (credit line).
- Cinema-side Story Intelligence (StoryIntel / Story Memory / Bridge / Universe / Release Radar in composeApp) still
  keys on AniList; the same data could feed it through the Library bridge — not done (your screens; tell me the shape
  you want).
- Wording: the interface shouldn't call AniList the only catalog; credits stay in your Data sources section.

## Your tracker lists (read only; implemented Dec 9, `MugiTrackerLists`)
- Uses the trackers you're already signed into in the app (no new logins, no accounts required, no tokens copied):
  MyAnimeList (`users/@me/mangalist`), AniList (`MediaListCollection`, MAL ids included), Kitsu (library entries with
  MAL/AniList mappings), MangaUpdates (reading / wish / complete / unfinished / on-hold lists), Novel Updates
  (reading-list pages through the existing login cookies; best effort, 3 s between pages, nothing if blocked).
  Shikimori and Bangumi: not used (their list reading isn't reliable through the existing integrations).
- **Read only**: every new function is a GET / search query; nothing is written to any tracker.
- Stored only on the phone (`files/mugi_tracker_lists.json`: names, ids, format word), refreshed at most once a day in
  the background check, never sent anywhere (not to the KB or Friends server). A tracker that fails keeps its
  previous entries.
- **Incognito**: lists are neither refreshed nor used. Secret Library books never reach identification.
- Matching: an entry whose name is close (≥ 0.85) to the book's becomes a candidate with its exact ids; the usual rules
  still check format, versions/sequels, doujinshi and competitors. A list entry from another catalog never gets an
  AniList id (id 0) unless that list itself gave one. List changes recheck books that are still unsure/unmatched.
- The matching report shows which lists were read and when.

## Catalog identities (no ids crossing catalogs)
- `AtlasPlusWork.ref` / `Item.ref`: "al:123", "mal:…", "mu:…" (or "title:…"); `AtlasPlusWork.aniListId` is null for
  works not on AniList. The negative `id` stays as a list key only (no layout change needed).
- Guards: `MugiCatalogs.anilistText` refuses ids ≤ 0; `aniListAnimeByMal` drops ids ≤ 0; Atlas `fetch` only sends
  ids > 0; `watch()` needs a real AniList id; KB look-ups (`pointsForBook`, `coverage`, `wikiVolumes`,
  `volumeBounds`, `volumeOf`) return nothing for ids ≤ 0; `confirm()` ignores ids ≤ 0.

## Artwork (characters / banners)
- Permitted sources checked: AniList gives banners and character images (already the Cinema source); MyAnimeList's
  API has no characters; Kitsu, Shikimori, Bangumi stay "pending" (terms for showing images unclear); Wikimedia
  Commons doesn't hold copyrighted character art; MangaUpdates / MangaBaka / MangaDex give covers only.
- So books without AniList have no banners or character portraits. `MugiWorkInfo.artwork(banner, info, ownCover)`
  gives the fallback: AniList banner → catalog cover (blurred backdrop, credited) → your own copy's cover →
  `placeholder = true` (Claude 1's plain placeholder). Nothing generated, no spoiler data added.

## Cross-platform story connections (Dec 9)
- Reading → Cinema: AniList anime open as before. Anime only MyAnimeList relates to a book (AniList lacks them) are now
  kept with their exact MAL id (`Related.anime`, `aniListId = null`; no format/status/date filled in) and open through
  `EmbeddedHost.openWatchIds` → `atlasCatalogPreview` (an addon-served Kitsu / MAL / IMDb / TMDB id; never by title).
- Cinema → Reading: Universe / Story Bridge "Find in Library" passes the work's AniList / MAL ids
  (`AtlasXHooks.findInLibraryIds`, intent extra `mugi_ids`). The Library opens your one identified regular-Library
  copy (`MugiBookIdentity.bookForIds`), otherwise the usual search. Secret Library books are never returned.
- Story Bridge for TMDB / IMDb anime: `AtlasUniverseRepository.bridgeUniverse` resolves the AniList entry through the
  KB's Wikidata ids (`KnowledgeBase.aniListForExternal`, one-to-one links only: 3,831 of 3,858 TMDB shows), so its
  source manga / novels show. Other Universe views are unchanged (still TMDB-based for those titles).
- Data for Claude 1's interface: `AtlasPlusWork` cover, format, relation, status, dateText, units, ref, aniListId;
  `MugiWorkInfo.artwork(...)` for headers. No relationship or continuation point is added that a source doesn't state.

## Knowledge Base (separate; merge order unchanged)
Merged Dec 9 with the owner's approval (merge commits; heads as reviewed, checks passing): #1 types, #2
anime-offline-database + MAL map, #3 Wikipedia volume summaries, #4 multilingual title/author index → mugiverse-kb
main c12c3e7. Bundled as KB v16 in tsundoku 46b429676 (data-only: assets/mugi_kb/v1 + assets/licenses/kb_*.txt:
ODbL, MIT, CC BY-SA notice; Wikidata CC0). Read from assets only when needed.

## Remaining limits
- Live answers verified once from a GitHub runner (all 9 catalogs); accuracy on your real library not yet measured.
- Wikidata (KB #4) covers few manhwa / manhua; those rely on MangaUpdates, MangaBaka and MangaDex.
- Verified episode ↔ chapter points and Wikipedia recaps still key on AniList ids (KB); books without AniList get
  related works, adaptations and publication info, not those.
- No accuracy figure until real results come in.
