# Atlas — handoff for the next Claude (Dec 6, 2026)

Read in order: this file → `docs/ATLAS_FEASIBILITY.md` (audit, v2 design, **v3 refinements = binding**) → `docs/atlas/spec/02_ATLAS_original.md` → `docs/AETHER_HANDOFF.md` (Aether checkpoints 1–6).

## Repository checkpoint
- App: `fenrirfen-cell/Mugiverse`, branch **read-mode** @ `c670d0534` (+ this handoff commit). Latest beta **r517** (`fenrir-1.1.0-beta.3-r517`).
- Read engine submodule `tsundoku` → `fenrirfen-cell/tsundoku1.0.0` branch `nuvio-embed` @ `e61ff58c79ea`.
- Rollback: branch `rollback/pre-aether-r495` in both repos. Tags can't be pushed from Claude sessions; use branches.
- No uncommitted work, no open branches needing merge. Atlas: **no code yet**.

## Workflow (proven)
- Work on a branch from read-mode; PR → squash merge (app). tsundoku: PR into `nuvio-embed` with merge commit, then bump submodule in the app.
- Test build: dispatch `fenrir-build.yml` with `inputs[force]=true, inputs[beta]=true, inputs[publish]=false` on your branch. Release: same on read-mode without `publish=false`.
- If the build fails with `MavenArtifactFetcher` assertion errors, it's the Robolectric download flake: `rerun-failed-jobs`.
- Emulator screenshots: `mugi-screens.yml` with `inputs[run_id]=<build run id>` (or `tag`) and `inputs[only]=catalogs` for the short flow; results on branch `mugi-screens`. Fold cover size stops at launch (known emulator issue).
- whats-new.md: ≤ 4 bullets. Commits/PRs end with the Claude attribution lines.

## Architecture to build (from v2 + v3)
```
features/atlas/
  graph/   FranchiseGraph (nodes by external IDs, relationship edges w/ provenance)
           OrderTrack (typed DAG: main / branch / optional), EvidenceRecord, Confidence
  sources/ TmdbAtlasSource (collection, tv seasons, episode_groups*), AniListAtlasSource (relations, formats, dates)
           WikidataAtlasSource*, TraktListSource* (*feature-flagged until licences verified)
           IdBridge (TMDB/IMDb <-> AniList via external_ids + licensed mapping)
  engine/  ConsensusEngine (independence/lineage, coverage, pairwise agreement -> label)
  store/   AtlasCache (disk, per franchise; reuse AniDramaDiskCache pattern), FollowStore, CustomOrderStore (per profile)
  overlay/ CinemaOverlay (WatchedRepository, WatchProgress, Trakt/Simkl state) — read-only
  ui/      AtlasScreen (Unexplored | Story Paths | Following), FranchiseDetail, PathView (branches/optional)
Read side (tsundoku, later): ReadingAtlas using Read's trackers; runs only after Library unlock; never in Secret.
```
Existing code to reuse: `features/tmdb/TmdbMetadataService.kt` (collection/{id}, belongs_to_collection, tv seasons), `features/collection/TmdbCollectionSourceResolver.kt`, `features/anidrama/AniDramaDiskCache.kt`, AniList client patterns in `features/anidrama/*`, `features/watched/WatchedRepository.kt`, `features/watchprogress/*`, `features/notifications/EpisodeReleaseNotificationsRepository.kt` (for Following alerts), tsundoku `data/library/MugiMetadata.kt` (AniList relations query incl. ADAPTATION/SOURCE).
Compass: Aether tap currently switches Cinema ↔ Library (`mugi/MugiClearWater.kt` onTap / `MugiAether`). Phase 1 changes tap → open Atlas (Cinema); Library hold = Secret reveal stays untouched.

## Phases
1. **Graph core + Unexplored** (TMDB collections & seasons, AniList relations, IdBridge, cache, overlay). Unexplored = missing sequels/prequels/specials/OVAs/seasons/collection parts from what you've watched, each with its relationship + source. Compass tap opens Atlas. Labels only "Release order" here.
2. **Story Paths**: release order everywhere (full dates); order tracks with branches/optional; ConsensusEngine with AniList + TMDB episode groups; Custom order; spoiler-safe mode; skippable badges (explicit data only).
3. **Following**: follow store, suggested follows, daily on-demand refresh, catch-up planner, remaining time; alerts via existing release notifications.
4. **Reading Atlas** (tsundoku): Crossroads, publication paths, tracker-based following; privacy rules R8.
5. Optional sources behind flags once licences verified: Trakt lists, Wikidata, mapping datasets, curated override file.

## Testing requirements
- Unit: ConsensusEngine (independence, coverage, conflicts → labels), OrderTrack DAG (branches/optional, completion excludes upcoming), IdBridge (no title-only merges), privacy guards (no Library data reachable from Cinema code paths).
- Fixtures: a movie collection with prequel made later; anime with OVA + recap + alternate continuity; show with TMDB episode group; duplicate-title franchises; missing dates.
- Performance: no network on app start/Home; Atlas first open < 2 s on cached data; request counts logged; AniList ≤ 25/min client-side.
- Emulator: Atlas open via compass on phone/unfolded/tablet; Library hold still reveals Secret; Secret shows no Atlas.
- Regression: catalogs, Sources, Continue Watching, Calendar, playback, trackers unchanged.

## Open items (not Atlas)
Fold cover screenshots; Continue Watching sizing on a device with history; Movies/TV calendar implementation (audit in AETHER_HANDOFF checkpoint 5); white-on-accent text audit; Spotlight height; Movies/TV "Home ▾" + Filters row; Search/Discover redesign; My List by category.

## Reference pictures
`docs/atlas/references/` — 01_Aether_Cinema_Library, 02_Atlas_Story_Paths (layout guidance only; written rules win), 03_Unified_Modern (final Modern look). Illustrative content; never hardcode titles/orders from them.
