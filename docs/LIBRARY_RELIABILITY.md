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

## Profile isolation: the shared convention (agreed approach for everyone)
- A per-profile SharedPreferences file: `MugiProfileData.scopedName("<base>")` (owner keeps `<base>`, others
  `<base>_p_<id>`, via `MugiProfileStore.scopedPrefsName`). A per-profile SQLite file: name it like
  `MugiProfileData.altDbName` (`<name>.db` / `<name>-p-<id>.db`). Main settings: `MugiProfileData.defaultPrefs()`.
- Anything keyed by a manga/chapter/track id, any recommendation or identification result for a user's book,
  any note or Companion text is per profile. Public lookup caches keyed only by title/URL (no ids, no user text)
  may stay global.
- Old shared entries: never hand everything to the owner. Use `MugiProfileData.Lookup` + `owner…()` helpers
  (book, chapter, title+source, track, md5-of-id) and move ambiguous entries to `mugi_profile_quarantine`
  (`<base>:<key>`); the owner reviews them in Settings → Data → Set-aside profile data. Add new bases to
  `MugiProfileData.ALL_SCOPED` so a deleted profile's files go with it.
- Already per profile in Claude 2's code (keep): `mugi_identity_<id>`, `mugi_rediscover_read_<id>`, `mugi_reread_<id>`.

## For Claude 2 — exact stores still shared between profiles (yours; not changed by me)
| Store | Where | Why it must move |
|---|---|---|
| `mugi_metadata.db` (table `book`, PK `manga_id`) | MugiMetadata.kt | identification/kind cache keyed by book id: profile B sees A's identification of "book 5" |
| `mugi_metadata` prefs: `merged_manhua`, `renamed_back`, `setup_done`, `sorted_once`, `schema`, `last_fill`, `plugin_updates_notified` | MugiMetadata.kt, MugiUpdateCheckJob.kt | per-library sort state (B inherits A's "already sorted") |
| `mugi_versions` | MugiMetadata.kt | same flags, per library |
| `mugi_smart_categories` + `getDefaultSharedPreferences` `mugi_folder_types` | SmartCategories.kt:21/111/121 | category ids are per profile; default prefs is always the owner's file |
| `getDefaultSharedPreferences` | MugiMetadata.kt:985 | owner's settings file read in every profile |
| `mugi_reading_atlas` (`v2m<id>`, `v2t<id>`, `u<id>`, `ids`) | MugiReadingAtlas.kt, MugiReadingAssistant.kt, MugiBookIdentity.kt | Atlas recommendations/identities keyed by book id |
| `mugi_kb2` / `mugi_atlas_x_read` (`plan_ch_<id>`, `plan_day_<id>`, `mu_at_*`, `index_at`) | MugiAtlasPlus.kt | reading plans keyed by book id; index state per library |
| `mugi_work_info` (`w<mangaId>`) | MugiWorkInfo.kt | work info keyed by book id |
| `mugi_catalogs` (`<host>.ok/.fail`, filters) | MugiCatalogs.kt | host health can stay global; saved filters are personal |
| Companion (`engine/atlas2`) | `files/mugi_companion/<profile>` | already per profile: keep |
| `files/mugi_discovery.json` (`engine/atlas2`, MugiDiscovery) | MugiDiscovery.kt | recommendations built from one profile's library: B would see A's Discovery → `mugi_discovery_<profile>.json` |
| `files/mugi_find/` (`engine/atlas2`) | MugiSourceFind | fine if keyed only by title/source; if a key includes a book id or the result names a user's book, per profile |
| `files/mugi_kb2/` | MugiAtlasPlus.kt:720 | per profile if it holds anything keyed by book id |
I moved my own keys out of `mugi_metadata` (MugiAltSources: `auto_backups`, `auto_found`, `auto_tried`,
per-book failures, `not_same`) onto `scopedName("mugi_metadata")`; your keys in that file are untouched, so if you
switch the file to `scopedName("mugi_metadata")` too the two sets simply share the per-profile file.
- Replacing a book with a Find / Lost Stories candidate: show `MigrationPreviewDialog(current, candidate,
  replace = true, …)` (or `MigrateMangaUseCase.preview` + `invoke`). No direct chapter/favorite writes.
  `MigrationListViewModel` still pre-selects the candidate with the most chapters; the bulk review now marks
  any doubtful identity unticked, but your identification should replace that pick.

### Request to Claude 2 (owner asked for it to be finished before final testing)
Claude 2 now owns all of Reading Atlas 2.0, frontend included, so every Atlas/Smart Sort/identification/
recommendation/Companion store and screen below is his to isolate.
Please move every row above that isn't "keep" to `MugiProfileData.scopedName(...)` (prefs) or a per-profile
file name, sort old entries with `MugiProfileData.Lookup` (quarantine when unsure; never hand all to the owner),
and add the base to `MugiProfileData.ALL_SCOPED`. `ProfileStoreGuardTest` (tsundoku app tests) lists your
pending names in `pendingClaude2`; remove each one as you scope it. A new unscoped `getSharedPreferences("…")`
or `getDefaultSharedPreferences(` fails that test. Please reply in HANDOFF_CURRENT.md when done.

## Downloads (checked Dec 9)
- Already physically separate: owner `downloads/`, others `profiles/p-<id>/downloads/` (StorageManager,
  since Dec 3). Each profile only ever reads, writes and deletes inside its own folder.
- Fixed: the download queue, the queued-deletion list and the tracker queue were global; after a profile switch
  a queued deletion could run against the other profile's folder (same title = its files deleted). They are
  per profile now, sorted once like the other stores (ambiguous entries set aside; files are never deleted).
- Fixed: migration/quick-migrate/backup/restore jobs carry the profile that started them and wait (retry) while
  another profile is active. Automatic backups are per profile (`profiles/p-<id>/autobackup`).
- Fixed: custom covers were files named after the book id, shared by all profiles (B saw A's custom cover for
  "book 5"); now `covers/custom_p_<id>`, old files sorted by matching the id hash.
- Transition: downloads another profile made on Dec 2–3 (before separation) in the owner's folder are moved
  to that profile once, only when exactly one other profile (and not the owner) has that book; otherwise left
  in place and listed for the owner. Deleting a profile keeps its downloads folder.
- Not in-app: the storage folder is a normal phone folder, so a file manager can see every profile's folders.

## Round 3 (Dec 9 night): cross-profile access audit
- Every one-shot job that names books/files/choices of a profile is stamped (`MugiProfileJobs.stamp`) and
  waits (retry) while another profile is open: migration, quick-migrate, backup (manual), restore, library
  update (selected books), library clear, library export, mass import, LNReader import, EPUB export, chapter
  reminders. Periodic work (library update, automatic backup, tracker queue, downloads) always uses the open
  profile's own queue/folder.
- Fixed leaks found in the audit: the download index cache (`dl_index_cache_v3`, shared: a profile could load
  another's list of downloaded books, Secret ones included), library tag/source cache, machine-translation
  cache (files named by book/chapter id), tracker-list snapshot, Discover search history. All per profile;
  old translations sorted by chapter, the rest are caches and rebuilt.
- Notifications of the previously open profile are cleared when another profile starts.
- Secret Library private flags are written synchronously (a switch right after "Make private" can't lose it).
- Interrupted migration re-run doesn't double reading time; staged profile restores resume until finished
  (WorkManager KEEP prevents a second copy); Secret Library restore and migration are idempotent.
- Set-aside panel never shows contents (only kind/count); an item can go only to a profile that has that book,
  and never from a profile where it's Secret to one where it's public. Screen lock + MugiVerse PIN if set
  (the Secret Library backup panel asks the same).
- PIN-protected profiles in an all-profiles backup: only "had a PIN" is stored; on restore their part waits
  until that profile has a PIN again.
- All-profiles backup: another profile's library can't be read without mixing data, so it isn't backed up
  from the owner. Parts are marked fresh / OUTDATED (> 7 days) / MISSING, and the owner can ask outdated
  profiles to back themselves up automatically the next time each is opened.

## Round 4 (Dec 9 late): verification pass
- **Profile identity is fixed per app process** (`MugiProfileStore.activeId` is read once; `chosenId` is the
  saved choice). Switching profile saves the choice and restarts the process, so from a job's first write to its
  last, every database/settings/file access goes to the profile the process was started for — even in the
  moment between saving a new choice and the restart. Stamped jobs check at start that this is their profile.
  Together: a job can't write, delete or modify another profile's data at any point, not only at start.
- **Backups never replace a good one with a partial one:** automatic backups are written as `.part`, checked,
  then renamed; older ones are rotated only after that. A backup to a chosen file is built and checked in a
  temporary file and copied over only when complete; on failure the chosen file is left alone (it used to be
  deleted). Same for the all-profiles file; the Secret Library file is sealed in memory and written once.
- **PIN bypass closed:** the "skip the chooser after a switch" mark is valid for 30 s only (a restart that
  never completed can't open a protected profile later); screens opened from outside (links, notifications,
  shortcuts, file opens, the system restoring a screen after the app was killed) go back to "Who's exploring?"
  until it has been passed in this process when the profile has a PIN. Interrupted PIN entry changes nothing.
- **Removed profiles:** their ids are retired and never given to a new profile, so a new profile can't land on
  a removed one's kept downloads, automatic backups or files. The running profile can't be removed.
- **Protected profiles restored without their PIN:** their part waits until the profile has a PIN again (also
  when it maps to an existing profile without one). The restore preview shows where each part goes.
- **ExternalPlaybackProgressTest (Watch side):** the save path it checks is synchronous; the repository also
  starts background disk writes and pushes that outlive a test and land in the next one. The test now waits for
  that background work (bounded, 10 s) before and after each test and before checking saved state, through
  `WatchProgressRepository.awaitBackgroundWorkForTests()`. Not disabled; I couldn't reproduce it locally (no
  Android SDK here), so CI over several runs is the check.

## Remaining edge cases found in review — handled by Claude 2 (Dec 10, tsundoku `engine/reliability`; see HANDOFF_CURRENT.md)
- A phone file manager can see every profile's download and backup folders (shared storage).
- A removed profile's downloads and automatic backups stay on the phone with no in-app way to see or free them.
- Set-aside translation and tracker-list caches aren't in the review panel (they're rebuilt automatically).
- Bundle restore matches profiles by name when the id isn't here; the preview now shows it before restoring.
- ~~`MugiAltSources.merge` marks "≤ highest read"~~ → aligned chapters only (`mergePlan`).
- Downloads / backups: `.nomedia` added; file-manager visibility stays (owner decision). Removed profiles: owner panel.
  Bundle restore: no name-only matching any more (explicit choice in the preview).

## Bulk migration
- `BulkMigrationReviewDialog`: every proposed replacement is checked first (chapters lined up). Different title
  (alt titles count), different format, or most read chapters not lining up = "uncertain", starts UNTICKED.
  Secret Library conflicts can't be ticked. Only ticked books go to MigrationJob.

## All-profiles backup (owner only)
- `MugiProfilesBackup`: zip of each profile's ordinary backup + manifest (id, name, colour, kind; no PINs,
  hashes, recovery code or credentials). Active profile backed up fresh; others use their newest own backup
  (age shown). Restore: active profile now; others staged in app-private storage and restored when that
  profile next opens; missing profiles are created without a PIN. Secret Library stays in its encrypted backup.

## Set-aside data (owner only)
- Settings → Data → Set-aside profile data: shown only in the owner profile; contents open after the screen
  lock; each item can be given to a chosen profile (merged, never overwriting). Nothing is deleted except
  dismissing notes about files left in place.

## Real-device checklist (Galaxy Z Fold; two profiles "Owner" and "Test", fictional books)
1. Secret Library migration: make a book private, migrate it (single and bulk) — it must never appear in the
   regular Library, Continue Reading, Rediscover, Atlas, History or notifications; a private book whose
   replacement is already a regular book is refused with the original unchanged.
2. Continue Reading after migration: read a book halfway into chapter 5, migrate → Continue Reading opens
   chapter 5 of the new edition (comic: page 1; novel with same chapter title: same %). History shows it once.
3. Progress: read/split/renumbered chapters match the preview; unmatched read chapters stay unread and were
   listed; bookmarks and notes appear on matched chapters; the original keeps its own.
4. Interrupted operations: force-stop during a migration, a Secret Library restore and an all-profiles
   restore; reopen → original intact, nothing private visible, migration bookmarks finish moving.
5. Profile isolation: both profiles with a book of the same id (first book added in each): bookmarks, notes,
   custom cover, chosen source, reader look stay separate; Set-aside screen only in Owner, after screen lock.
6. Downloads: download a chapter in each profile; switch → the other's downloads are not listed; delete the
   book in Test → Owner's files still there (check the folder); queue deletions then switch profile → nothing
   deleted in the other profile.
7. Encrypted backup: back up with a password; wrong password → refused; edit one byte of the file → refused;
   restore on a fresh install → books only in the Secret Library.
8. All-profiles backup: create in Owner, restore on a fresh install → Owner now, Test when opened; no PINs.
9. Novel: drag the slider back from 80% to 20% → reopening lands at 20%; rotate during reading → no reset to 0.
10. Rapid switching: start a bulk migration / restore / download in Test, switch to Owner at once, then back
    → nothing ran in Owner, Test's work finishes in Test; no Test notifications remain in Owner.
11. PIN-less restore: back up all profiles with Test PIN-protected; restore on a fresh install → Test's library
    stays out until Test has a PIN.
12. Layouts: run 1–9 on a phone, the Fold (folded and unfolded) and a tablet; preview, bulk review and the
    Data-settings panels must fit and scroll.

## Not done / limits
- All-profiles backup uses other profiles' newest own backups (it can't read a library that isn't active).
- The phone's file manager can still see every profile's download folder (outside the app's control).
- `MugiAltSources.merge` (duplicate merge) still marks "≤ highest read" on the kept copy.
- Nothing has been checked on a real device; tests are JVM unit tests plus one CI compile.
