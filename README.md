# MyForm AI – Personal Fitness Coach

A native Android app (Kotlin, Jetpack Compose, Material 3) that acts as a personal trainer, nutrition coach and body-transformation journal. It is offline-first: everything is stored on the phone, and cloud backup and the AI coach are optional add-ons you control.

## Features

| Area | What it does |
|---|---|
| **Onboarding** | Profile, goal, diet, activity, optional measurements → estimated calories/macros (Mifflin-St Jeor, clearly labelled as estimates), a 4-day Upper/Lower program, reminders |
| **Dashboard** | Weight and trend, calories/macros remaining, water, today's workout with duration, weekly consistency, phase, next milestone |
| **Workouts** | Weekly calendar, program editor (days, weekdays, exercises, sets/reps/rest/RIR), multiple programs |
| **Live workout** | Weight/reps/RIR per set, warm-ups, rest timer with vibration, skip/replace/add exercise, extra sets, notes, difficulty, last-session comparison. Autosaves every set and resumes after the app is closed or killed |
| **Weight recommendations** | Double progression from your own logged sets and RIR. Small steps only, never a number without recorded performance, and an explanation with each one |
| **Exercise library** | 622 exercises (73 curated essentials) with start/end images, muscle map, instructions, breathing, common mistakes, correct-vs-incorrect, safety, alternatives, custom exercises, offline download manager. **YouTube videos play inside the app** with YouTube's official player: 219 hand-picked, verified videos for the 73 essentials (3 each, with an "Another video" button), automatic search for the other exercises through your backend, and your own links |
| **Nutrition** | Food search (USDA-derived database + custom foods), meals, favourites, saved meals, copy day/meal, barcode scan (Open Food Facts), AI photo estimates (opt-in, labelled as estimates, editable), meal planner with budget, cook-time and ingredient preferences, with alternatives |
| **Adaptive targets** | Weekly review of smoothed weight trend vs. logged intake on complete days. It never reacts to a single weigh-in and never changes your targets without your approval |
| **Progress** | Weight trend, measurements (10 sites) with charts, front/side/back photos with a capture guide, ghost overlay and timer, before/after slider and side-by-side comparison of any two dates (photos are never altered), strength analytics (e1RM, volume, PRs, plateau detection that needs several sessions), muscle-group volume, transformation timeline with milestones |
| **Recovery** | Sleep, energy, soreness, steps, readiness advice (not medical), optional Health Connect import |
| **AI coach** | Chat that explains its reasoning, program drafting you review before accepting, offline rule-based fallback; key held by your own backend |
| **Backup** | Google Drive and OneDrive with verified uploads, automatic schedule, merge/replace restore with preview, file export/import, integrity checks |
| **Privacy** | Local by default; photos and AI sharing are opt-in; delete-everything with optional cloud wipe |

**Arabic by default, English available** (Settings → Language; the app restarts to switch). Every screen, message, coach answer, recommendation and notification is translated, with a right-to-left layout. The names, steps, breathing, mistakes and safety notes of the 73 essential exercises and all 102 built-in foods are in Arabic; the other 549 exercises keep their English source text. The offline coach understands questions written in Arabic.

Texts are written inline as `tr("English", "العربية")` (see `core/domain/.../i18n/I18n.kt`) so the pure-Kotlin engines can explain themselves in either language without Android resources.

## Project layout

```
core/domain   Pure Kotlin: calorie & macro engine, weight trend, progression engine, plateau detection,
              program generator, meal planner, offline coach, backup format & merge policy, API DTOs
app           Android app: Room, DataStore, services, WorkManager jobs, cloud providers, Compose UI
backend       Ktor server that holds the Anthropic key and serves the coach endpoints
tools         Scripts that built the exercise catalogue from free-exercise-db
docs          ARCHITECTURE.md · DATABASE.md · BACKUP.md · API_SETUP.md
```

## Build

Requirements: JDK 17+ and the Android SDK (platform 35, build-tools 35). Android Studio Ladybug or newer opens the project directly.

```bash
./gradlew :app:assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:installDebug             # install on a connected phone
```

Optional configuration (OneDrive client ID, default AI URL, release keystore) goes in `local.properties`. See [docs/API_SETUP.md](docs/API_SETUP.md).

### Release APK

```bash
./gradlew :app:assembleRelease          # app/build/outputs/apk/release/app-release.apk
```

Release builds are minified with R8. **Without a configured keystore the release APK is signed with the debug key.** That is fine for installing on your own phone, but such an APK can't be published, and you can't upgrade from it to a properly signed build without uninstalling first. Uninstalling deletes local data, so **make a backup first**.

### Signing and the Android App Bundle (AAB) for Google Play

```bash
# 1. Create an upload key once and keep it safe (losing it means you can't update the app)
keytool -genkeypair -v -keystore ~/myform-upload.jks -alias myform -keyalg RSA -keysize 4096 -validity 10000

# 2. Point the build at it (local.properties or environment variables)
MYFORM_KEYSTORE=/home/you/myform-upload.jks
MYFORM_KEYSTORE_PASSWORD=…
MYFORM_KEY_ALIAS=myform
MYFORM_KEY_PASSWORD=…

# 3. Build the bundle
./gradlew :app:bundleRelease            # app/build/outputs/bundle/release/app-release.aab
```

Upload the `.aab` in Play Console with Play App Signing enabled. Then add Play's app-signing SHA-1 to your Google Cloud Android OAuth client so Drive backup keeps working (see API_SETUP.md §1). Bump `versionCode` in `app/build.gradle.kts` for every upload.

## Tests

```bash
./gradlew :core:domain:test :backend:test :app:testDebugUnitTest   # 71 JVM tests (Robolectric for the app)
./gradlew :app:connectedDebugAndroidTest                           # on a device/emulator: Room migration test
```

| Suite | Covers |
|---|---|
| `core/domain` (38) | Calorie and macro maths, adaptive adjustment, weight trend, progression and plateau rules, records, program generator, meal planner, backup merge policy and validation, offline coach in English and Arabic |
| `backend` (9) | Device-token auth, rate limiting, malformed requests, photo-estimate shape, chat-turn normalisation, program validation (unknown exercises dropped, values clamped), video search (auth, missing key, YouTube response parsing), all with fakes |
| `WorkoutFlowTest` | Record a full workout; process death mid-workout and resume; conservative next recommendation; history survives program edits and session deletion |
| `BackupRestoreTest` | A week of data + photos → backup → delete all → restore → byte-identical photos; merge keeps newer edits and is idempotent; replace writes a safety copy; photo opt-out; tampered archive rejected |
| `RemoteClientsTest` | Barcode parsing and every network failure mode; AI backend not configured / HTTP error / offline; bundled YouTube videos are seeded, video search stores only new videos, YouTube link parsing |
| `ArabicCatalogTest` | Arabic catalog: 73 translated exercises, Arabic food names still found by English words, switching back to English |
| `ViewModelTest`, `ComposeUiTest` | Goals screen logic and error handling; weight dialog validation |
| `DatabaseSchemaTest` | Exported schema matches the code, every version has a migration, every table is backed up |

CI (`.github/workflows/ci.yml`) runs all tests and lint, builds the release APK and AAB (uploaded as workflow artifacts), and builds the backend container.

## Not verified here, and known limits

- **Cloud sign-in was not exercised end to end in development:** it needs your own Google Cloud and Microsoft Entra registrations (API_SETUP.md). The upload/verify/restore logic is covered by tests through the archive layer; the HTTP calls to Drive and Graph follow the official REST APIs but have only run against your accounts once you configure them.
- **The AI coach needs the backend deployed** with your Anthropic key; without it the offline coach is used.
- **No instrumented UI run:** the release build was produced and its signature checked, but it hasn't been exercised on a device or emulator in CI. Please report anything that misbehaves.
- **YouTube playback was not run on a device.** The 219 bundled videos were checked against YouTube's official oEmbed endpoint (all exist and allow embedding) in December 2026; owners can still delete or restrict them later. The player then skips that video and offers the next one or the YouTube app.
- **Body-fat percentage** is only shown when you enter it or when waist, neck (and hips for women) allow the US Navy estimate; it is labelled as an estimate.

## Data sources and licences

- Exercises and images: [free-exercise-db](https://github.com/yuhonas/free-exercise-db), Unlicense.
- Foods: values derived from USDA FoodData Central (public domain).
- Barcodes: Open Food Facts (ODbL).
- Videos: only YouTube video ids, titles and channel names are stored. Videos are played with YouTube's official embedded player and never downloaded; they remain the property of their channels, which are credited under each video.
