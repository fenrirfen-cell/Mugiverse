# Library reliability (Claude 3) — branch `fix/library-reliability` (tsundoku), `feature/library-reliability` (app)

NOT merged, NOT released. Owner approval needed before any merge.

## What changed (keep these when integrating)

**Migration (mihon/domain/migration, mihon/feature/migration)**
- `MigrateMangaUseCase` now has `preview(current, target)` and
  `invoke(current, target, replace, deleteDownloads = false, preview?) : MigrationOutcome`. It throws
  `MigrationException` (nothing changed) instead of swallowing errors.
- Secret Library: `MigrationPrivacy.decide` — a private book's replacement is flagged private with
  `Vault.addNow` (synchronous commit) before anything else; refused if the write fails or the replacement is
  already a public library book. `Vault.addNow/removeNow` are the synchronous variants; `add/remove` are now
  synchronized (MigrationJob runs 3 in parallel).
- `MigrationAlignment` (pure, tested): EXACT, SPLIT (≥2 parts), MERGED (≥2 parts, read only if all parts read),
  OFFSET (≥2 title agreements), TITLE (one-to-one). Exact matches contradicted by titles are rejected. No
  "≤ highest read" marking. Manga page positions never copied; novel % copied only for EXACT + same title.
- DB part is ONE transaction: `MangaRepository.applyMigration(MigrationWrite)` (data module). Do not split it
  back into separate interactor calls.
- Outside the DB: `MugiMigrationCarry` (journal in `mugi_migration_journal`, resumed from `App.onCreate`)
  copies page bookmarks/notes, last spot, chapter-end choice, backup-source links and the chosen source.
- `MigrationPreviewDialog` is shown for: the migrate dialog (Copy/Migrate), "Migrate now" in the list,
  Make main (book page), and the Continue Reading source switch. Download deletion only via its unticked box;
  `MigrationFlag.REMOVE_DOWNLOAD` is no longer offered or remembered.
- Bulk `MigrationJob` uses the same safe path (no per-book preview), never deletes downloads, and reports
  failures in its notification (never naming Secret Library books).

**Profile isolation (eu/kanade/tachiyomi/mugi/MugiProfileData.kt)**
- Per-profile now: fenrir_page_bookmarks, fenrir_spots, mugi_read_from, mugi_chapter_end, mugi_notify,
  mugi_collections, fenrir_ui, mugi_mode_memory, fenrir_ratings, mugi_source_order, fenrir_vault, and
  `mugi_alt_sources.db` (others: `mugi_alt_sources-p-<id>.db`). Owner keeps original names.
- New code: open personal stores with `MugiProfileData.scopedName(base)` / `prefs(context, base)`, never a
  bare `getSharedPreferences("name")`, and `MugiProfileData.defaultPrefs()` instead of
  `PreferenceManager.getDefaultSharedPreferences` (that one is always the owner's file).
- `attributeLegacyOnce` (App start, once): each old shared entry goes to the single profile whose database
  has that book (+ chapter where named); otherwise to `mugi_profile_quarantine` (read by nobody, never deleted).
  There is no UI yet to resolve quarantined entries.

**Backups**
- BackupManga 8100–8103 (page marks by chapter URL, last chapter URL, chosen source, chapter-end), Backup
  top-level 8100 (`BackupMugiStore`, allow-listed settings files; keys matching pin/password/secret/token/
  recovery/credential/debrid/apikey are skipped). 8100–8119 reserved for this work. Older backups restore.
- Encrypted Secret Library backup: `MugiSecretBox` (AES-256-GCM, PBKDF2-HMAC-SHA256 310k, header as AAD) +
  `MugiSecretBackup` + `MugiSecretBackupPanel` (Settings → Data → Backup). Restore order per book: empty
  non-library record → `Vault.addNow` → chapters/history → favorite. Skips books matching a public library book.

**Reader**
- `NovelBackwardRule`: a slider jump (setProgressPercent → `markDeliberateNovelSeek`) may move progress back
  any distance if the save lands on the target within 10 s; stray 0% is still refused.

## For Claude 2 (Reading Atlas 2.0 / Lost Stories / Find)
- To replace a book with one of your candidates, show `MigrationPreviewDialog(current, candidateManga,
  replace = true, …)` (or call `MigrateMangaUseCase.preview` then `invoke`). Don't write chapters/favorite
  directly: privacy, history, progress and backups are handled there. I did not add any search/identification.
- Still shared across profiles (yours, not changed): `mugi_metadata` (prefs, incl. `not_same` pairs keyed by
  manga ids), `mugi_metadata.db`, `mugi_reading_atlas`, `mugi_atlas_x_read`, `mugi_kb2`, `mugi_work_*`,
  `mugi_catalogs`, and `SmartCategories` / `MugiMetadata` reading `getDefaultSharedPreferences` (owner's file).
  These keyed by manga id leak between profiles with the same ids; please move them to
  `MugiProfileData.scopedName` / `defaultPrefs` (and attribute old entries the same way) when convenient.
- `MigrationListViewModel` still auto-picks the candidate with the most chapters; your identification should
  replace that pick (it can choose another edition).

## Not done / limits
- Multi-profile backup (one file for several profiles) is not built: each profile's backup is made while that
  profile is active. Downloads folders are still shared between profiles (same source/title path).
- Upstream queues `tracking_queue`, `chapters_to_delete`, `active_downloads` are still global.
- `MugiAltSources.merge` (duplicate merge) still marks "≤ highest read" on the kept copy.
- Nothing has been checked on a real device; tests are JVM unit tests plus one CI compile.
