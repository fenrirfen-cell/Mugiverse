# Atlas expansion — feature and entry-point inventory (for the Atlas / Liquid Glass redesign)

Owner of visuals: the main Claude. Owner of behaviour and data: the expansion branch (`feature/atlas-expansion`).
Everything below must stay reachable in the approved designs; nothing here needs a particular look. Every piece is a
self-contained composable or a single call, so it can be placed anywhere and restyled. Keep accessibility: 48 dp
targets, content descriptions as they are, TalkBack headings on section titles.

## Cinema side (`composeApp/.../features/atlas/expansion/`)

| Feature | Entry point(s) to place | Where it is today |
|---|---|---|
| Universe Explorer | `AtlasXNav.open(AtlasXScreen.Universe(seed))`; host `AtlasExpansionHost()` once per window | Atlas cards (`AtlasFranchiseActions`), details page (`AtlasStoryTools`) |
| Story Bridge | `AtlasXScreen.Bridge(seed)` | same |
| Story Memory (episode recaps, air-date matching, characters) | `AtlasXScreen.Memory(seed)` | same |
| Catch-Up Planner | `AtlasXScreen.Planner` / `PlannerFor(seed)` | Atlas, details |
| Release Radar | `ReleaseRadarButton()`, `RadarAlertsRow()`, `AtlasXScreen.Radar` | Calendar header, Alerts menu |
| Smart Rediscovery (incl. Forgotten favourite) | `RediscoveryShelf(movies, onOpen)` | Cinema Movies / TV home (Modern) |
| Media DNA (incl. Picked for you, Forgotten favourites) | `MediaDnaSection(inputs, showReading)` | Captain's Log |
| Sources checked / KB credits | `IntelSourcesNote(keys)` | inside the Story pages |
| Settings | `AtlasExpansionSettings()` (Rediscover shelf, Media DNA, on-device AI recaps, MangaUpdates notes) | Settings root |
| Atlas card actions | `AtlasFranchiseActions(franchise)` | each Atlas franchise card |
| Details-page tools | `AtlasStoryTools(meta)` (gated by `mugiOn`) | details page |
| Assistant → Library hand-off | `AssistantController.libraryQuery` + "Open in Library" pill | assistant sheet |

## Library side (tsundoku `app/.../presentation/more/`)

| Feature | Entry point(s) to place | Where it is today |
|---|---|---|
| Reading Atlas screen | `MugiReadingAtlasScreen()` | Library menu |
| Book matches (identification review) | counts row → `MugiBookMatchesScreen(focus = mangaId?)`; per-book "Confirm" / "Fix" on Atlas cards | Reading Atlas top |
| Story tools per book | `ReadingAtlasActions(mangaId, aniListId, title, works)` — only for tracker-linked or confirmed books | Atlas cards |
| Story Memory / Bridge / Plan / Universe pages | `ReadingAtlasToolPage(tool, mangaId, aniListId, title, works)` | from actions and the assistant |
| Radar tab | Reading Atlas tab "Radar" (`ReadingRadarRow`) | Reading Atlas |
| KB status + credits + licence | `KbSourcesNote(muted, accent)` | Reading Atlas, Book matches |
| Rediscover (incl. Forgotten favourite) | `MugiRediscoverRow` / shelf in `MugiReadingCard` (regular Library only); setting `MugiRediscoverSettingRow()` | Library card, Reading Atlas |
| Reading Assistant | `MugiReadingAssistant.open(context, query?)`; host `MugiReadingAssistantHost()` (already in HomeScreen and Reading Atlas) | Reading Atlas "Ask" chip; intent `eu.kanade.tachiyomi.ASSISTANT` |

### Header requests for the main Claude (not edited by the expansion branch)
1. **Modern Library header** (`EmbeddedModeSwitch.kt`, Assistant tile ~l.987): replace the "Coming soon" toast with
   `eu.kanade.presentation.more.MugiReadingAssistant.open(ctx)` and drop `stateText = "Coming soon"`.
2. **Voyage**: on hold (owner, Dec 8 14:08). No Voyage "Ask" tile. Voyage code and palettes in the expansion are kept
   unchanged for later.

## Data contract — book identification (tsundoku `MugiBookIdentity`)
- `suspend fun matches(context): List<Match>` — every **regular-Library** book (Secret Library removed first), read
  from the phone only (no network). Call off the main thread.
- `Match(mangaId, title, aniListId: Int?, status, source: String, choices: List<Choice>, strong: Boolean, cover, authors, method)`
  - `status`: `LINKED` (tracker / exact KB id / source-stated id / confirmed by you — Story tools may show numbers:
    `trusted`), `VERIFIED` (title + authors + format agree, competing entries checked — shown in Atlas, numbers only
    after confirmation: `usable` but not `trusted`), `SUGGESTED` (needs confirmation; `strong` = eligible for bulk
    confirm), `UNSURE` (ambiguous — person picks), `UNMATCHED`.
  - `method`: `USER`, `TRACKER`, `KB_ID`, `SOURCE_ID`, `SMART_SORT`, `TITLE_MATCH`, `NONE` (provenance; `source` is the
    readable sentence).
  - `Choice(aniListId, title, detail, cover, format /* Novel · Manga · Manhwa · Manhua · One-shot */, authors, year)`.
- `counts(matches) → Counts(matched, suggested, ambiguous, unmatched)`.
- Actions: `confirm(ctx, mangaId, aniListId)`, `reject(ctx, mangaId, aniListId)` (remembered), `markNone(ctx, mangaId)`,
  `confirmAll(ctx, matches)` (strong suggestions only), `manualSearch(ctx, mangaId, text)` (one AniList request, on
  demand), `parseAniListLink(text)`.
- Background: `startChecks(ctx)` (no-op when running or when look-ups are off), `progress: StateFlow<Progress>`,
  `changed: StateFlow<Int>` (reload trigger), `lookupsOn/setLookups`. Purge for books moved into the Secret Library
  runs inside `matches()`.
- Plain reference UI: `MugiBookMatchesScreen(focus)` (functional, to be restyled by the main Claude).
- Reading Atlas empty states: "Looking at your Library…" (loading), "Showing the saved copy (AniList couldn't be
  reached)" (cached/offline), "AniList couldn't be reached and there's no saved copy yet" (nothing), "Nothing missing
  among your matched books. N of your books aren't matched yet" (incomplete coverage).

## Rules every design must keep
- Secret Library: none of these show, count or cache private books (the code removes them before use; keep it that way
  when restyling — no new data sources in the UI layer).
- Spoilers: Story Memory shows nothing past your progress; volume recaps only for fully read volumes; characters hidden
  when spoiler safety can't be established.
- No extra loading on opening the Library, reader or Cinema: all expansion data loads when its page opens or in the
  background after drawing.
- Both themes: Modern (ice-blue glass) and Voyage (brass) palettes are passed in or chosen from
  `EmbeddedHost.isMugiModern`; same functions in both.
