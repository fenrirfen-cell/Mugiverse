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
