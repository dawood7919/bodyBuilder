# Backup and restore

Backups are real files in **your own** Google Drive or OneDrive, or a file you save anywhere. Nothing goes to a MyForm server.

## What is included

Every table listed in [DATABASE.md](DATABASE.md) except device bookkeeping (`downloaded_media`, `cloud_backup_record`): profile, goals, targets, programs, every workout/set/record, nutrition logs, custom foods and favourites, saved meals and plans, measurements, weigh-ins, recovery, water, steps, milestones, coach chats and reminders. It also includes the portable settings (theme, rest-timer vibration, backup schedule).

**Progress photos are included only if you switch on "Include progress photos"**, which asks for consent first. Account links, sign-in tokens, the AI device token and your AI-sharing consents are never backed up. You grant those again on a new phone.

Downloaded exercise media is not backed up; you can download it again from *Settings → Offline exercise media*.

## Format (version 1)

A zip archive:

```
manifest.json          formatVersion, databaseVersion, createdAt, appVersion, device, kind,
                       tables[{name, file, rows, sha256}], blobs[{id, sha256, sizeBytes, fileName}]
data/<table>.json      JSON array of raw rows, one file per table
blobs/<sha256>         photo files (file exports only)
```

- **Integrity:** every table file and photo carries a SHA-256. A mismatch rejects the restore before any row changes. Restores run in one database transaction.
- **Cloud backups are incremental for photos:** each photo is uploaded once as `blob-<sha256>` and later backups only list it. Database records are small, so each backup holds all of them. Each backup is a complete, independent restore point.
- **Verified only when confirmed:** a cloud backup is marked *Verified* only after the provider confirms the upload **and** the app downloads the archive again and its SHA-256 matches. Otherwise it is marked *Failed* with the reason.
- The 10 newest archives are kept per provider. Older archives are deleted, but photo blobs are kept.
- Files go to a private app folder: Drive's hidden `appDataFolder`, or OneDrive's `Apps/MyForm AI`. Other apps can't see them. Uninstalling the app does not delete them.

## Making backups

*Settings → Backup & restore*

- **Connect** Google Drive or OneDrive (see [API_SETUP.md](API_SETUP.md) for the one-time developer setup).
- **Back up now** uploads, then verifies.
- **Automatic backup** runs daily, every 3 days or weekly via WorkManager, optionally only on Wi-Fi, and retries with backoff if it fails.
- **Export** writes a full archive (with photos if enabled) to any location the system file picker offers.

## Restoring (new phone, reinstall, reset)

1. Install the app and complete or skip onboarding.
2. *Settings → Backup & restore → Connect* the same Google or Microsoft account → **Restore**. For a file, use **Import**.
3. Pick a backup. The preview shows its date, device, app version and, per table, how many records it holds versus what is on the phone.
4. Choose a mode:
   - **Merge (recommended):** adds missing records. Where both copies exist, the one with the newer `updatedAt` wins, so newer edits on the phone are never overwritten by an older backup. Restoring the same backup twice changes nothing.
   - **Replace:** makes the phone match the backup and removes records that are not in it. You must confirm a second warning first, and a full **safety copy** of the current data is written on the phone first (it can be imported like any backup).
5. The report lists what was added, updated, kept because the phone copy was newer, and any photos that could not be restored.

These scenarios are covered by automated tests (`BackupRestoreTest`):

- Full backup → delete everything → restore: records come back and photos are byte-identical.
- Merge keeps a newer local edit and is idempotent.
- Replace writes a restorable safety copy.
- Photos are left out unless you opt in.
- A tampered archive is rejected with no data changed.

## Deleting

*Settings → Privacy & data → Delete all my data* erases everything on the phone. It can optionally delete this app's backup files from the connected clouds first. *Disconnect* only unlinks the account and leaves existing backups in your cloud.
