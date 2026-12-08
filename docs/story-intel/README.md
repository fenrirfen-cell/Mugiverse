# MugiVerse Story Intelligence dataset

`continuations.json` is read by the app (Story Bridge on the Cinema side, Reading Atlas Story Bridge on the
Library side) from the default branch, cached for a day and used offline from the saved copy. Adding a
reviewed entry here extends coverage without an app update.

## Entry

```json
{
  "anilist": 154587,          // the anime (AniList id) whose episodes end at the point
  "afterEpisode": 28,         // optional: the last episode covered (null = the whole entry)
  "continuesIn": 118586,      // the source work (AniList manga / light novel / manhwa / web novel id)
  "chapter": "61",            // as the citation states it (string: "61", "61.5", "Prologue")
  "volume": "7",              // optional
  "confidence": "Community",  // Community (one citation) | High confidence (two independent citations) | Verified (publisher)
  "citations": ["https://… (publisher / official / reputable outlet)"]
}
```
The example values are illustrative only; they are not an entry.

## Rules
- Ids, never titles. Use AniList ids for both sides.
- Two citations that copy each other are one citation.
- If adaptations diverge (anime-original ending, reordered arcs), don't add a point; write the reason in the PR.
- Reverse direction (book → anime) is read from the same entries.
