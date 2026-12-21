# Atlas — compass destination, approved concept
Do not interrupt the current Aether release. Once stable, perform feasibility audit and identify any material gaps before implementing. Use existing metadata and trackers, no mandatory new paid API or AI service.

## Cinema Atlas
Three compact tabs:
- Unexplored: missing sequels, prequels, specials, spin-offs, additional seasons, unfinished collections based on existing watching progress. Distinguish verified franchise relationships from generic recommendations.
- Story Paths: browse franchises, release order, verified fictional chronological timeline, verified recommended order, main story only, complete experience, custom local order. Display title, poster, release year, type, timeline era if known, optional/main status, existing watched progress, hide completed, open existing details/playback. E.g., release vs timeline ordering of MCU films genuinely differs. Use full release dates rather than sorting only by year. Do not invent missing order, dates, or relationships.
- Following: follow/unfollow whole franchises, completion of known scope, missing related titles, links to Story Paths. Unknown progress is not automatically unwatched; upcoming titles should not count against released-title completion. No duplicate progress tracker; use existing local and external trackers. No Radar/news feed initially.

## Reading Atlas
Tap compass in authenticated regular Library opens contextual Reading Atlas. Same visual identity, different content:
- Crossroads: find verified manga/manhwa/novel adaptations and continuation from watched stories; never guess episode-to-chapter mapping. When missing show unavailable, link to safely matched existing reading sources/details.
- Story Paths: publication order, verified chronological/recommended order, custom order; series/volume/adaptation relationships where available. Use existing tracker, distinguish editions from separate works.
- Following: follow story series and display known reading completion using existing tracker.
Do not enable Atlas within Secret Library initially; preserve hold lock-and-return and existing red indicator. Respect all Library authentication and profile restrictions. Cinema may display public adaptation metadata only if consistent with active security rules; must not reveal personal reading ownership, following, history, counts or progress. Crossroads access to watch history may be read-only and scoped to active profile. Never transfer private reading data to Cinema.

## Implementation principles
Use existing TMDB movie collections, AniList relations, existing tracking data and caches after confirming actual available endpoints. Local versioned curated timeline files with stable IDs, provenance, verification date, explicit scope and alternate routes; no invented order. For unsupported franchises offer release/custom order or unavailable. Lazy load only when Atlas opens; cached and bounded requests, no startup scan or playback/reading delay. Followed franchise metadata refresh only when justified and within existing API budgets. Separate public metadata from personal profile/reading data. Preserve Modern/Voyage and actual compass artwork, responsive regular/Fold/tablet layouts.
