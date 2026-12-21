# External services setup

The app runs fully offline without any of these. Each one is optional and switches itself off with an explanation when it isn't configured. **No API key or client secret is ever put inside the app.**

Build-time values are read from `local.properties` (not committed) or environment variables of the same name:

```properties
# local.properties
sdk.dir=/path/to/Android/sdk
ONEDRIVE_CLIENT_ID=00000000-0000-0000-0000-000000000000   # optional
AI_BACKEND_URL=https://coach.example.com                   # optional default; can be set in the app
MYFORM_KEYSTORE=/path/to/release.jks                      # optional release signing
MYFORM_KEYSTORE_PASSWORD=…
MYFORM_KEY_ALIAS=…
MYFORM_KEY_PASSWORD=…
```

---

## 1. Google Drive backup

The app uses Google Identity Services' `AuthorizationClient` with the single scope `https://www.googleapis.com/auth/drive.appdata`, which gives access only to the app's hidden folder and not to the rest of your Drive. There is nothing to put in the code. Google identifies the app by its **package name + signing certificate**.

1. Open <https://console.cloud.google.com/>, create a project (or pick one).
2. **APIs & Services → Library →** enable **Google Drive API**.
3. **APIs & Services → OAuth consent screen** (Google Auth Platform):
   - User type **External**, app name "MyForm AI", your support email.
   - Scopes: add `.../auth/drive.appdata`.
   - While the app is in **Testing**, add your Google account under **Test users** (up to 100 users, no verification needed). Publishing for everyone requires Google's verification.
4. **Credentials → Create credentials → OAuth client ID → Android**, once per signing key:
   - Package name: `com.myform.ai` (debug builds: `com.myform.ai.debug`).
   - SHA-1 of the signing certificate:
     ```bash
     # debug key
     keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android | grep SHA1
     # release key
     keytool -list -v -keystore /path/to/release.jks -alias <alias> | grep SHA1
     ```
     If the app is distributed through Google Play with Play App Signing, also add the SHA-1 shown in Play Console → *App integrity*.
5. Install a build signed with that key, then **Settings → Backup & restore → Google Drive → Connect**.

`DEVELOPER_ERROR` / code 10 means the package name or SHA-1 doesn't match an Android client in the project.

## 2. OneDrive backup (Microsoft Graph)

The app uses OAuth 2.0 authorization code + PKCE through AppAuth. It is a public client with **no secret**. Scopes: `Files.ReadWrite.AppFolder offline_access User.Read`. Files go to `Apps/MyForm AI` in your OneDrive.

1. Open <https://entra.microsoft.com/> → **Applications → App registrations → New registration**.
   - Name: MyForm AI.
   - Supported account types: **Accounts in any organizational directory and personal Microsoft accounts** (needed for consumer OneDrive).
2. **Authentication → Add a platform → Mobile and desktop applications →** custom redirect URI:
   ```
   com.myform.ai://oauth/onedrive
   ```
   Leave "Allow public client flows" at its default. No client secret is needed.
3. **API permissions → Add → Microsoft Graph → Delegated:** `Files.ReadWrite.AppFolder`, `offline_access`, `User.Read`.
4. Copy the **Application (client) ID** into `ONEDRIVE_CLIENT_ID` (local.properties, or a CI secret of the same name) and rebuild.
5. **Settings → Backup & restore → OneDrive → Connect.** Without a client ID the card shows "Not set up in this build".

## 3. AI coach backend

The phone never holds an Anthropic key. It talks to the small Ktor server in `backend/`, which holds the key and checks a per-device token.

| Env variable | Required | Meaning |
|---|---|---|
| `ANTHROPIC_API_KEY` | yes | Your Anthropic API key (console.anthropic.com) |
| `DEVICE_TOKENS` | yes | Comma-separated random tokens, ≥ 24 characters each, one per phone |
| `CLAUDE_MODEL` | no | Default `claude-opus-5-5` |
| `REQUESTS_PER_HOUR` | no | Per-token rate limit, default 120 |
| `PORT` | no | Default 8080 |
| `YOUTUBE_API_KEY` | no | Enables automatic video search for exercises without bundled videos (see §6) |

```bash
# generate a device token
openssl rand -base64 32

# run locally
ANTHROPIC_API_KEY=… DEVICE_TOKENS=<token> ./gradlew -PskipAndroid=true :backend:run

# or as a container (any host with HTTPS: Cloud Run, Fly.io, a VPS behind Caddy…)
docker build -f backend/Dockerfile -t myform-backend .
docker run -p 8080:8080 -e ANTHROPIC_API_KEY=… -e DEVICE_TOKENS=<token> myform-backend
```

Endpoints: `GET /health`, `GET /v1/videos/search?q=`, `POST /v1/coach/chat`, `POST /v1/coach/program`, `POST /v1/nutrition/photo-estimate`. Each one needs `Authorization: Bearer <device token>`.

The backend uses structured outputs for programs and photo estimates. It also enables Anthropic's **server-side refusal fallbacks**: if a safety classifier declines a request, the API retries it on a suitable fallback model instead of failing.

In the app, go to **Settings → AI coach**, enter the HTTPS URL and the device token, and tap **Save & test**. The token is stored encrypted with an Android Keystore key. What the AI may see is controlled by three switches, all off by default:

- Share my fitness summary.
- Include my name.
- Allow meal photos for estimates.

Progress (body) photos are never sent to the AI.

Without a backend, or when offline, the coach answers from your local data with a rule-based fallback, and programs come from the built-in generator.

## 4. Open Food Facts (barcodes)

No setup. The app sends only the scanned barcode to `world.openfoodfacts.org`. Data is © Open Food Facts contributors (ODbL). Products missing per-100 g energy or macros are rejected rather than guessed, and you can enter the food manually with its barcode.

Barcode scanning uses the Google code scanner from Play services. The camera stays inside Google's scanner, and the app gets only the code.

## 5. Health Connect (optional)

No developer setup. On Android 14+ Health Connect is built in; on older versions the app offers to install it from Play. Read-only permissions: steps, sleep, weight. Note that Google Play requires a Health Connect declaration form before an app requesting these permissions can be published.

## 6. Exercise media

Exercise data and images come from **free-exercise-db** (<https://github.com/yuhonas/free-exercise-db>, Unlicense / public domain). Images load from `raw.githubusercontent.com` and can be downloaded for offline use.

### Videos (YouTube, played inside the app)

Each exercise page opens with a video player. Playback uses YouTube's official IFrame player (the
`android-youtube-player` library): nothing is downloaded or re-hosted, ads and view counts stay with YouTube, and
"YouTube app" opens the same video in the YouTube app.

- **73 essential exercises:** `app/src/main/assets/exercise_videos.json` holds 3 hand-picked videos each (219 in
  total) from channels such as NASM, ScottHermanFitness, Jeff Nippard, Jeremy Ethier, Bodybuilding.com, MuscleWiki,
  BarBend and OPEX. Every id was checked with `https://www.youtube.com/oembed?url=…` before it was added: the video
  exists and its owner allows embedding. "Another video" moves to the next one.
- **The other 549 exercises:** the first time you open one, the app asks your backend's `GET /v1/videos/search` for
  embeddable videos (YouTube Data API v3 `search.list` with `videoEmbeddable=true`, `safeSearch=strict`). The results
  are saved on the phone and in backups. When the list runs out, "Another video" searches again.
- **Your own links:** "Add link" accepts any YouTube link (watch, youtu.be, shorts); it plays in the same player.
- A video that was deleted or that no longer allows embedding is skipped automatically.

To enable automatic search:

1. In Google Cloud Console (any project), enable **YouTube Data API v3**.
2. **APIs & Services → Credentials → Create credentials → API key.** Restrict it to the YouTube Data API v3.
3. Set it on the backend only: `YOUTUBE_API_KEY=…`. Never put it in the app.

Each search costs 100 units of the free 10,000-unit daily quota, about 100 searches a day; the backend caches results
for 24 h and each exercise is searched once and then stored on the phone.

### Other links

On each exercise you can also:

- Search MuscleWiki, Muscle & Strength, ACE Fitness and ExRx, or YouTube.
- **Add a link** you trust, with its source and licence:
  - Direct video files play in the built-in ExoPlayer and can be saved offline only if you confirm their licence allows it.
  - YouTube links play in the in-app YouTube player.
  - Web pages open in the browser.
