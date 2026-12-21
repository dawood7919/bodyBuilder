# Database

Room database `myform.db`, schema version **1** (`MyFormDatabase.VERSION`). The exported schema lives in
`app/schemas/com.myform.ai.data.local.MyFormDatabase/<version>.json` and is committed with every change.

## Conventions

- **Primary keys are random UUID strings**, so rows created on two phones never collide and a backup can be merged into any device.
- **Every user row has `createdAt` and `updatedAt`** (epoch ms). Restore uses `updatedAt` to decide which copy is newer.
- **Days are `epochDay`** (days since 1970-01-01 in the phone's time zone), so weekly and daily queries don't depend on time zones.
- **History keeps names.** Sessions, session exercises and records store `nameSnapshot` / `exerciseNameSnapshot`, so renaming or removing an exercise or program never rewrites past workouts.
- **Plans never delete history.** History points to plans with `ON DELETE SET NULL`. Deleting a program, day or exercise leaves every workout, set and record in place (this is covered by `WorkoutFlowTest`).
- **Built-in catalogue rows** (exercises, media, foods) are seeded from `assets/` by `CatalogSeeder` and refreshed when the catalogue version changes. User-created rows are marked `isCustom`, `isUserAdded` or `source != BUILTIN`, and the seeder never touches them.

## Tables

| Table | Purpose | Foreign keys (on delete) | Indexes |
|---|---|---|---|
| `user_profile` | Name, sex, age (with the day it was set, so it ages), height, activity, experience, days/week, location, diet | — | — |
| `fitness_goal` | Goal type, target weight, weekly rate, phase; one active | profile (cascade) | profileId |
| `nutrition_target` | Calories/macros/water from a day onward, with source (ESTIMATE / ADAPTIVE / MANUAL) and rationale | profile (cascade) | profileId+day |
| `exercise` | Catalogue + custom exercises: muscles, equipment, instructions, breathing, mistakes, safety, defaults, alternatives, source and licence | — | name, primaryMuscle |
| `exercise_media` | Images, YouTube videos (bundled, found by search or added by you) and other links with source, licence, `downloadAllowed`; rows with `isUserAdded = 1` (your links and search results) are backed up | exercise (cascade) | exerciseId |
| `downloaded_media` | Offline copies: path, size, status | media (cascade) | mediaId (unique) |
| `workout_program` | Programs; one active, others archived | profile (cascade) | profileId |
| `workout_day` | Days of a program with optional weekday | program (cascade) | programId |
| `program_exercise` | Planned sets, rep range, rest, target RIR | day (cascade), exercise (cascade) | dayId, exerciseId |
| `workout_session` | A performed workout; `IN_PROGRESS` rows are resumed after a crash | profile (cascade), program **(set null)**, day **(set null)** | profileId+day, programId, dayId, status |
| `session_exercise` | Exercise inside a session with its recommendation, status (done/skipped/replaced), notes, difficulty | session (cascade), exercise **(set null)** | sessionId, exerciseId |
| `exercise_set` | Weight, reps, RIR, warm-up flag | session exercise (cascade) | sessionExerciseId, sessionId, exerciseId+day |
| `personal_record` | e1RM, heaviest, most reps at a weight, best set volume | profile (cascade) | profileId, exerciseId |
| `food` | Built-in (USDA-derived), custom and barcode foods, per 100 g | — | name, barcode |
| `saved_meal`, `saved_meal_item` | Personal meals | profile / meal / food (cascade) | — |
| `meal_entry` | Logged food with a nutrient snapshot (so editing a food doesn't change past days); `isEstimate` for AI photo estimates | profile (cascade), food **(set null)** | profileId+day, foodId |
| `daily_nutrition` | "Day fully logged" flag (adaptive targets only trust complete days) | profile (cascade) | profileId+day (unique) |
| `meal_plan` | Generated plans as JSON | profile (cascade) | profileId+day |
| `body_measurement` | Weight, waist, chest, shoulders, arms, thighs, neck, hips, optional body fat | profile (cascade) | profileId+day |
| `weight_entry` | Weigh-ins (manual, measurement, Health Connect) | profile (cascade) | profileId+day |
| `progress_photo` | Pose, file name, SHA-256, size, weight at capture, notes. The image file lives in app-private `files/photos/` | profile (cascade) | profileId+day, sha256 |
| `milestone` | Timeline events (first workout, first overload, 1/3/6/12 months, +5 % strength…) | profile (cascade) | profileId |
| `recovery_log` | Sleep, energy, soreness, recovery | profile (cascade) | profileId+day (unique) |
| `water_log` | Water entries | profile (cascade) | profileId+day |
| `daily_activity` | Steps, active minutes, source | profile (cascade) | profileId+day (unique) |
| `ai_conversation`, `ai_message` | Coach chats | profile / conversation (cascade) | — |
| `reminder` | Type, time, weekdays mask, enabled | — | — |
| `cloud_backup_record` | Backup history of this phone (provider, size, rows, photos, status) | — | provider |

View: `daily_nutrition_totals` sums `meal_entry` per profile and day.

## Migrations

`exportSchema = true`, and destructive migration is **never** enabled, so a missing migration fails loudly rather than wiping data. To change the schema:

1. Change the entities and bump `MyFormDatabase.VERSION`.
2. Add a `Migration(old, new)` to `MyFormDatabase.MIGRATIONS`.
3. Build once so Room exports `<new>.json`, and commit it.
4. Run `./gradlew :app:testDebugUnitTest`. `DatabaseSchemaTest` checks that the exported schema matches the code, that every version has a migration, and that every table is in `BackupTables.ALL`.
5. Run `./gradlew :app:connectedDebugAndroidTest` on a device or emulator. `MigrationTest` migrates from every exported version and validates the result.

Backups record the `databaseVersion` that produced them. Restores copy only columns that exist locally, so a backup from an older version restores into a newer app (new columns take their defaults).
