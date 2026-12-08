# Atlas expansion — follow-up branch `feature/atlas-expansion-2` (second Claude, Dec 8 2026 evening)

Stacked on `feature/atlas-expansion` (which stays unlocked and ready for the main Claude's integration, unchanged).
Merge this branch after that integration; it touches few shared files.

Owner-approved 15:47: Wikipedia coverage (separate KB PR), genuine rereads from now on, hidden Secret-Library match
decisions, full KB bundled (after the KB PRs are approved), on-demand loading, per-profile personal data.

| Change | Files (tsundoku) | Shared-file overlap |
|---|---|---|
| Reread log (local, per profile, from now on) | `presentation/more/MugiRereadLog.kt` (new), 2 small hooks in `ui/reader/ReaderViewModel.kt` (`onPageSelected`, `saveNovelProgress`) | ReaderViewModel only (main Claude edits reader *bars*, not the view model) |
| Forgotten favourite uses rereads (3+ reread chapters) | `library/components/MugiRediscoverRead.kt` | the Rediscover row the main Claude moves into `MugiContinueUtilityRow` — logic only |
| Secret Library: your confirmations / rejections kept in a separate per-profile file, never read while private, restored on return; derived checks dropped | `MugiBookIdentity.kt` | none |
| Book-identity data per profile (owner keeps the original file) | `MugiBookIdentity.kt` | none |
| Volume recaps require Dango boundaries; Wikipedia ranges only cross-check (audit: they agreed with Dango for 40 of 85 volumes compared) | `VolumeRecapRules.kt` + test | none |
| KB credits list ODbL + Wikipedia; licence viewer shows every shipped licence | `MugiAtlasPlus.kt` (`KbSourcesNote`, `ATTRIBUTION`) | none |
| `scripts/refresh_kb_bundle.py` — copies an APPROVED mugiverse-kb main into assets (sha256-checked) with its licences | new | none |

Not done until the owner approves the KB PRs: running `refresh_kb_bundle.py` (full bundle: ids, types, volumes,
malmap, aod [ODbL], wikivol-* [CC BY-SA] ≈ 5.6 MB uncompressed). Shards load on demand (only when a Story page asks).
Tests added: `MugiRereadLogTest`, updated `VolumeRecapRulesTest`.
