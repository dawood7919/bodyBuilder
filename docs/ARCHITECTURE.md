# MyForm AI – Architecture

This document answers the eight "first task" questions of the product brief and
records the architectural decisions taken while building the app. It is kept in
step with the code: when a decision changes, this file changes in the same commit.

---

## 1. Technical architecture

```
┌──────────────────────────────── :app (Android) ────────────────────────────────┐
│ presentation  Jetpack Compose + Material 3, one ViewModel per screen (Hilt)    │
│      │        UI state = immutable data classes exposed as StateFlow            │
│      ▼                                                                          │
│ application   use-case services that combine repositories with domain engines   │
│   services    (WorkoutService, NutritionService, CoachService, BackupService…)  │
│      │                                                                          │
│      ▼                                                                          │
│ data          repositories (Room + DataStore), remote clients (OkHttp)          │
│   ├── local        Room database, DAOs, entities, migrations                    │
│   ├── cloud        Google Drive (REST v3) + OneDrive (Microsoft Graph)          │
│   ├── ai           backend client + offline rule-based coach                    │
│   ├── media        image/video download manager, photo storage                  │
│   └── health       Health Connect reader (optional)                             │
│ work          WorkManager workers: backups, reminders, media downloads          │
└─────────────────────────────────────────────────────────────────────────────────┘
                 │ depends on (pure Kotlin, no Android)
┌──────────────────────────────── :core:domain ──────────────────────────────────┐
│ models, calculators and decision engines: energy (Mifflin-St Jeor), adaptive    │
│ TDEE, weight trend, double-progression weight recommendations, e1RM, volume,    │
│ plateau detection, recovery score, milestones, program generator, offline coach │
│ and the versioned backup format (manifest, checksums, merge policy).            │
└─────────────────────────────────────────────────────────────────────────────────┘

┌──────────────────────────────── :backend (JVM, Ktor) ──────────────────────────┐
│ Holds the Anthropic API key. Exposes /v1/coach/chat, /v1/coach/program and       │
│ /v1/nutrition/photo-estimate. The Android app never sees the API key.           │
└─────────────────────────────────────────────────────────────────────────────────┘
```

Key decisions

| Decision | Why |
|---|---|
| Domain logic in a **pure Kotlin module** | Every number the app shows (calories, macros, recommended weight, e1RM, plateau flags) comes from code that has no Android dependency, so it is unit-tested on the JVM in seconds and cannot drift into UI code. |
| Android layers as **packages inside `:app`**, not separate Gradle modules | Hilt, Room and Compose in one module keep build configuration small and CI fast; package boundaries (`ui`, `data`, `cloud`, `ai`, `media`, `work`) are enforced by convention and reviewed in this document. Splitting `data` into its own module later is mechanical. |
| **String UUID primary keys** + `updatedAt` on every user record | Backup/restore and multi-device merge need stable identities. Restoring the same backup twice never duplicates rows; when the same record exists on both sides, the newer `updatedAt` wins. |
| **Snapshots** of names in history rows (`exerciseNameSnapshot`, `dayNameSnapshot`, food name/macros on meal entries) | Editing or deleting a program, exercise or food never rewrites history. Foreign keys from history to plans are `SET NULL`, never `CASCADE`. |
| Google Drive via **Authorization API + Drive REST v3** (`drive.appdata` scope) | Official, current Google Identity API; `appDataFolder` survives app reinstalls and phone changes, is hidden from the user's Drive UI and is a non-sensitive scope. No heavyweight Google API client. |
| OneDrive via **AppAuth (OAuth 2.0 + PKCE) + Microsoft Graph REST** (`Files.ReadWrite.AppFolder`) | Standards-based public-client flow that works with the Microsoft identity platform without pulling MSAL's non-Central Maven repositories. The app folder scope limits access to the app's own folder. |
| Tokens encrypted with an **Android Keystore AES-GCM key** | No secret ever lands in plain preferences; the key is non-exportable. |
| AI through **our own backend** | The model API key stays on the server; the app authenticates with a revocable per-device token. Photos are sent only with explicit, per-feature consent. |
| **Offline coach** in the domain module | When the backend is not configured or unreachable, the coach still answers the common questions (what to train, what weight, calorie adjustment, progress analysis) from local data with the same engines. |

## 2. Module breakdown

| Module / package | Responsibility |
|---|---|
| `:core:domain` `model` | Enums and value types: `Sex`, `ActivityLevel`, `GoalType`, `MuscleGroup`, `Equipment`, `SetRecord`, … |
| `:core:domain` `energy` | `EnergyCalculator` (BMR, TDEE, goal calories, macros, water), `AdaptiveTdeeEngine`, `WeightTrend` |
| `:core:domain` `training` | `ProgressionEngine`, `StrengthMath` (e1RM, volume), `PlateauDetector`, `VolumeAnalyzer`, `ProgramGenerator`, `WeightIncrements` |
| `:core:domain` `recovery` | `RecoveryAdvisor` |
| `:core:domain` `progress` | `MilestoneEngine` |
| `:core:domain` `coach` | `CoachSnapshot` (what the coach may see), `OfflineCoach`, intent router |
| `:core:domain` `backup` | `BackupManifest`, `Checksums`, `MergePolicy`, schema versioning |
| `:app` `ui.*` | One package per feature: `home`, `workout`, `live`, `library`, `nutrition`, `progress`, `coach`, `onboarding`, `settings`, `backup`, `components`, `theme`, `navigation` |
| `:app` `data.local` | Room `MyFormDatabase`, DAOs, entities, views, migrations, seeders |
| `:app` `data.repository` | Repositories that expose Flows and wrap DAOs |
| `:app` `data.prefs` | DataStore-backed `SettingsRepository` |
| `:app` `data.remote` | Open Food Facts client (barcode + search) |
| `:app` `service` | Application services that combine repositories with engines |
| `:app` `ai` | Backend client (`CoachApi`), `CoachService` (online → offline fallback), context builder |
| `:app` `cloud` | `BackupArchiver` (zip + manifest), `GoogleDriveProvider`, `OneDriveProvider`, `BackupService`, `RestoreService`, token store |
| `:app` `media` | `MediaDownloadManager`, `PhotoStore` |
| `:app` `health` | `HealthConnectGateway` |
| `:app` `work` | `BackupWorker`, `ReminderWorker`, `MediaDownloadWorker` |
| `:backend` | Ktor server, Anthropic Java SDK, request validation, device-token auth |

## 3. Database schema

See [DATABASE.md](DATABASE.md) for every table, column, key and index. Summary:

* **Profile & goals** – `user_profile`, `fitness_goal`, `nutrition_target` (history of targets with the rationale for each change).
* **Training plans** – `workout_program` → `workout_day` → `program_exercise` → `exercise`.
* **Training history** – `workout_session` → `session_exercise` → `exercise_set`; `personal_record`.
* **Exercise content** – `exercise`, `exercise_media`, `downloaded_media`.
* **Nutrition** – `food`, `saved_meal` → `saved_meal_item`, `meal_entry`, view `daily_nutrition`, `meal_plan`.
* **Body** – `body_measurement`, `weight_entry`, `progress_photo`, `milestone`.
* **Daily health** – `recovery_log`, `water_log`, `daily_activity`.
* **Coach** – `ai_conversation` → `ai_message`.
* **System** – `reminder`, `cloud_backup_record`.

History is never deleted by plan edits: sessions keep `SET NULL` links and name snapshots.

## 4. Navigation

```
Splash ─► Onboarding (first run) ─► Main (bottom bar)
                                   ├── Home ──► Recovery log, Water, Measurements, Settings
                                   ├── Workout ──► Calendar ─► Day details ─► Live workout
                                   │            ├► Exercise library ─► Exercise details ─► Video player
                                   │            └► Strength analytics ─► Exercise history
                                   ├── Nutrition ─► Food search ─► Food details / Custom food / Barcode
                                   │              ├► Saved meals, Meal planner, Photo estimate
                                   ├── Progress ─► Measurements, Photo gallery ─► Capture / Compare,
                                   │              Charts, Timeline
                                   └── AI Coach ─► Conversations
Settings ─► Profile, Goals, Notifications, Cloud backup ─► Restore, Downloads, AI, Privacy, Theme
```

Navigation Compose with type-safe `@Serializable` routes. An unfinished live workout is detected at
start-up and offered for resumption from Home and the Workout tab.

## 5. UI design system

* **Theme** – dark first (`#0E0F12` background, `#16181D` surfaces, `#1E2128` elevated cards), optional light theme.
* **Accent** – electric lime `#C6F432` for primary actions and progress; secondary accents for macros:
  protein `#4FC3F7`, carbs `#FFB74D`, fat `#F06292`, water `#64B5F6`; semantic success/warning/error.
* **Typography** – Material 3 type scale with tightened display styles for large numerals (`tabular` figures for timers).
* **Shapes** – 20 dp cards, 14 dp inputs, full-pill chips and buttons.
* **Components** – `StatRing`, `MacroBar`, `MetricCard`, `LineChart`, `BarChart`, `SectionHeader`,
  `MuscleMap` (original anatomical diagram), `EmptyState`, `ConfirmDialog`, `RestTimer`.
* **Motion** – animated ring/bar fills, crossfades between states, no decorative motion during live workouts.
* **RTL / Arabic** – Arabic is the default language and English is a setting. Texts are written inline as
  `tr(en, ar)` so domain engines can explain themselves too; layouts use start/end and `supportsRtl` is on.
  Western digits are kept in Arabic (`ar-u-nu-latn`) so weights and reps read the same in both languages.

## 6. External services

| Service | Used for | Configuration |
|---|---|---|
| Anthropic API (via `:backend`) | AI coach chat, AI program generation, meal photo estimates | `ANTHROPIC_API_KEY` and `DEVICE_TOKENS` on the server; backend URL + device token in app Settings |
| Google Drive API v3 | Backup / restore | OAuth client (Android) in Google Cloud Console with the app's SHA-1; Drive API enabled |
| Microsoft Graph | Backup / restore | App registration in Microsoft Entra, public client, redirect URI `com.myform.ai://oauth/onedrive`; client ID in `local.properties` |
| Open Food Facts | Barcode lookup, packaged food search | none (public API, User-Agent identifies the app) |
| Google code scanner (Play services) | Barcode scanning without camera permission | none |
| Health Connect | Steps, weight, sleep import (optional) | user grants permissions on device |
| free-exercise-db (public domain) | Exercise catalog and start/end images | none |

Details and step-by-step console instructions: [API_SETUP.md](API_SETUP.md).

## 7. Roadmap

| Phase | Content | Status |
|---|---|---|
| 1 | Architecture, schema, navigation, design system, project structure | Done |
| 2 | All screens wired to real repositories | Done |
| 3 | Fitness engine: calculators, progression, history, live workout | Done |
| 4 | Nutrition engine: targets, adaptive TDEE, logging, meals, planning | Done |
| 5 | Exercise media: images, anatomy, video player, offline downloads | Done |
| 6 | Body transformation: photos, comparison, measurements, charts, timeline | Done |
| 7 | AI coach: backend, context builder, offline fallback | Implemented; the online coach needs the backend deployed with your key |
| 8 | Cloud: Google Drive + OneDrive backup and restore | Implemented and tested at the archive level; sign-in needs your OAuth registrations (API_SETUP.md) |
| 9 | Tests, CI, release build | Done (JVM tests; no on-device run yet) |

## 8. Risks and mitigations

| Risk | Mitigation |
|---|---|
| Exercise videos: most quality videos are copyrighted and not licensed for redistribution | Nothing is downloaded or re-hosted. YouTube videos are played with YouTube's official embedded player and only their ids, titles and channels are stored: 219 hand-picked ids for the 73 essentials (each checked with YouTube's oEmbed endpoint), plus a backend search (YouTube Data API, embeddable videos only, key kept on the server) for the rest. Direct video files play in ExoPlayer and are saved offline only when their licence allows it. |
| Calorie estimates are wrong for an individual | Targets start from Mifflin-St Jeor and are labelled estimates; the adaptive engine only adjusts after ≥14 days, ≥8 weigh-ins and adequate logging, by at most 150 kcal per step, and explains why. |
| Recommending unsafe weights | Without recorded performance the engine only asks for a baseline set; increases are the smallest available increment and never more than ~5 %; decreases require two poor sessions in a row. |
| Data loss | Room is the source of truth; backups are verified against the provider's returned size and our SHA-256 before they are marked successful; restore never overwrites newer rows; manual zip export exists. |
| OAuth misconfiguration | Providers report "not configured" states in the UI instead of failing silently; setup steps are documented. |
| Privacy of photos | Stored in app-private storage, excluded from Android auto-backup, uploaded to the user's cloud only after explicit opt-in, and never sent to AI (only meal photos can be, behind their own switch). |
| AI unavailability | Offline coach answers from local data; the UI labels which source answered. |
| Process death during a workout | Every set is written to Room the moment it is entered; the session stays `IN_PROGRESS` until finished and is offered for resumption. |
