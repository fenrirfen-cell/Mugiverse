# Atlas — feasibility audit (Dec 6, 2026)

Spec: handoff `02_ATLAS.md`. Audit only; nothing implemented yet. Compass tap currently switches Cinema ↔ Library.

## What the app already has

| Need | Existing source | Status |
|---|---|---|
| Movie franchises (sequels/prequels, full release dates) | TMDB `belongs_to_collection` + `collection/{id}` (TmdbMetadataService, TmdbCollectionSourceResolver), parts carry `release_date` | **Available** (needs the user's TMDB key; already used for "Collection" on details) |
| Missing TV seasons | TMDB `tv/{id}` `number_of_seasons` + `tv/{id}/season/{n}` air dates | **Available** |
| Anime sequels / prequels / side stories / specials | AniList relations (`SEQUEL`, `PREQUEL`, `SIDE_STORY`, `SPIN_OFF`, `ADAPTATION`, `SOURCE`) — Read side already queries them (MugiMetadata.kt); Cinema's Ani-Drama uses AniList too | **Available**, needs a Cinema-side relations query (same public API, no key) |
| What you've watched / progress | WatchedRepository (watchedKeys), WatchProgress, Continue Watching, synced Trakt/Simkl history | **Available**, per active profile |
| Following | Library "followed" shows + EpisodeReleaseNotifications | Partly — a "follow franchise" list is new local data (small) |
| Chronological / recommended viewing orders (e.g. MCU timeline) | Nothing in TMDB/AniList | **Gap** — needs curated local files (stable IDs, source, verified date). Without them: release order + custom order only, never invented |
| Manga/novel ↔ anime adaptations (Reading Crossroads) | AniList `ADAPTATION`/`SOURCE` relations; Read side already resolves them | **Available**; episode→chapter mapping is NOT available and won't be guessed |
| Reading completion | tsundoku trackers (AniList/MAL/Kitsu) and library read state | **Available** inside Library only |

## Gaps and risks
1. **Timeline/recommended orders** need hand-curated data. Start with release order + custom order; add curated files later per franchise.
2. **TMDB key required** for movie collections. Without it, Cinema Atlas falls back to AniList (anime/drama) only, with a clear notice.
3. **Privacy**: Reading Atlas must run inside the unlocked regular Library only (not the Secret Library). Cinema must never show reading ownership/progress. Crossroads reads watch history read-only for the active profile.
4. **Cost**: lazy loading when Atlas opens, cached per title, ≤4 parallel requests, no startup scan.
5. **Unknown progress ≠ unwatched**; upcoming titles excluded from completion.

## Proposed phases
1. **Cinema Atlas – Unexplored** (TMDB collections + missing seasons + AniList sequels from what you've watched). Compass tap opens Atlas.
2. **Story Paths** (release order with full dates, main/complete toggle, custom local order; curated timelines later).
3. **Following** (local franchise follow list, completion of released titles).
4. **Reading Atlas** (Crossroads, Story Paths, Following) inside the authenticated Library; never in Secret.

---

# Claude's design recommendations (v2)

## 1. One model behind all of Atlas: the Franchise Graph
Instead of three features with their own logic, build one local graph per franchise:
- **Nodes**: titles (movie, season, special/OVA, manga, novel), keyed by stable IDs (TMDB, AniList; IMDb/Trakt/MAL as aliases).
- **Edges with provenance**: `sequel/prequel`, `side_story`, `spin_off`, `special`, `adaptation/source`, `same_collection`, each tagged with its source (TMDB collection, AniList relation, Wikidata, curated) and confidence.
- **Personal overlay** (never shipped anywhere): watched/progress from WatchedRepository + Trakt/Simkl, reading progress (Library only).
Unexplored, Story Paths, Following and Reading Crossroads become *views* of the same graph. One fetch/cache layer, one privacy boundary.

## 2. Scalable chronological / recommended orders (no hand-maintained timelines)
Combine automatic sources, and show an order only when the evidence supports it:

| Source | What it gives | Accuracy | API | Notes |
|---|---|---|---|---|
| **AniList PREQUEL/SEQUEL chain** | Story order for anime (relations describe story continuity, not release) | High for linear series; branches for side stories | Free GraphQL, no key, already used by Read | Topological sort of the relation graph → chronological order automatically for thousands of anime |
| **TMDB episode groups** (`tv/{id}/episode_groups` → `tv/episode_group/{id}`) | Community-made alternate orders for a show (e.g. "Intended Order", absolute, DVD, story arc) | Medium–high; quality varies per group | TMDB key (already used) | Not every show has groups; pick by type/name, show the group's name as the source |
| **Wikidata** `follows`/`followed by` (P155/P156) + `part of the series` (P179) + `series ordinal` | Series membership and sequence for films/books | Medium (often release order, sometimes narrative) | Free SPARQL, no key | Use for membership and as a vote, not as sole truth |
| **Trakt public lists** containing a title (`/movies/:id/lists/personal/popular`) named "chronological", "timeline", "watch order" | Community chronological orders for big franchises (MCU, Star Wars…) | Medium; popular lists are usually right | Trakt client id (already have the app) | Use likes count as weight; show "Community order from Trakt (N likes)" |
| **Small curated override file** (JSON in our repo, fetched lazily, versioned) | Only disputed or very popular franchises | High | None (GitHub raw) | Dozens, not thousands, of entries; each with source + date |

**Consensus rule (the scalable part):** compute the order from each available source, then compare them on the titles they share (rank agreement). Show:
- "**Chronological · verified**" when ≥2 independent sources agree (e.g. AniList chain + Trakt list, or episode group + Trakt list);
- "**Community order** (source, likes)" when only one decent source exists — clearly labelled;
- otherwise **release order + your custom order** only. Never invented.
Maintenance stays tiny: sources update themselves; humans only fix disagreements in the override file.
Cost: computed once per franchise when Atlas opens, cached for weeks; ≤4 parallel requests.
Risks: Trakt list quality (mitigated by agreement rule), Wikidata gaps, AniList branching (side stories shown as optional branches, not forced into the line).

## 3. Missing sequels, spin-offs, specials, OVAs
- **Anime**: AniList relations give SEQUEL, PREQUEL, SIDE_STORY, SPIN_OFF, SUMMARY, COMPILATION plus format (OVA, ONA, SPECIAL, MOVIE) and status/dates → precise "you skipped the OVA between S1 and S2". Recaps/compilations are marked skippable.
- **Movies**: TMDB collections (release dates included) → missing and upcoming parts.
- **TV**: TMDB seasons + season 0 specials vs your watched episodes → missing seasons/specials; upcoming seasons don't count against completion.
- **Western spin-offs**: no reliable structured source in TMDB; use Wikidata spin-off/derivative statements only where present and label them; otherwise don't claim.
- **ID bridge** between Cinema (TMDB/IMDb ids) and AniList: open mapping datasets (Fribb/anime-lists, anime-offline-database). Licence check needed before bundling: anime-offline-database switched to ODbL + DbCL; older copies and derived projects (animeApi) are AGPL — fetch at runtime or use only ODbL data with attribution, don't bundle AGPL files.

## 4. Following that discovers new releases on its own
- Follow a franchise = remember its graph root. A light refresh (at most daily, only when the app is opened or Atlas viewed, never at startup) re-reads: TMDB collection parts (new part appears with a date), AniList relations of the newest entry (a new SEQUEL with NOT_YET_RELEASED status), TMDB tv seasons.
- Reuse the existing EpisodeReleaseNotifications scheduler for alerts. No news feed.
- **Suggested follows**: franchises where you've finished ≥1 entry get a one-tap "Follow" suggestion (not automatic, so nothing is followed without you).

## 5. Reading Atlas that's genuinely useful
- **Crossroads**: for anime you watched, AniList ADAPTATION/SOURCE → the manga/novel entry; then match it to your installed reading sources using the engine's existing search + AniList id from your trackers (confidence shown; low confidence = "possible match").
- **"Where to continue"**: AniList doesn't map episodes to chapters, so we won't guess. Show what we *do* know (volumes/chapters count, status) and let the user mark a start chapter; remember it locally.
- **Story Paths for reading**: publication order from AniList dates; editions vs separate works via AniList ALTERNATIVE relations.
- **Following**: tracker progress (AniList/MAL/Kitsu already in the reading engine) + new chapters from the library's existing update check — no extra polling.
- Privacy: computed only inside the unlocked regular Library; never in the Secret Library; nothing reading-related is shown in Cinema.

## 6. Extra features worth considering
1. **Catch-up planner**: "Season 3 airs on <date> — 7 h 40 m left to catch up" (runtimes from TMDB/AniList, your progress). High value, cheap.
2. **Watch-time to complete** a franchise (released titles only).
3. **Spoiler-safe mode**: hide synopses/posters of entries after your progress.
4. **"Is this skippable?"** badges from AniList (recap/compilation) and TMDB episode-group omissions.
5. **Shared custom orders**: export/import your custom order as a small file (later, optional).

## 7. Where I'd change the current plan
- Replace "local curated timeline files per franchise" with the **consensus engine + tiny override file** (scales; same honesty rule).
- Build the **graph first**, then the three tabs as views (less duplicate logic, one cache, one privacy boundary).
- Following: add **suggested follows** rather than only manual follow.
- Start **Story Paths with anime** (AniList gives true story order today), then movies/TV via episode groups + Trakt consensus.

## 8. Recommended phase plan
1. Franchise Graph core (TMDB collection + seasons, AniList relations, ID bridge, cache) + **Unexplored** + compass opens Atlas.
2. Story Paths: release order everywhere; chronological for anime (AniList chain); consensus engine for movies/TV (episode groups + Trakt lists + Wikidata), override file.
3. Following + suggested follows + catch-up planner.
4. Reading Atlas (Crossroads, publication paths, tracker-based following).
