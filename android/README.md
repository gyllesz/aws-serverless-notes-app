# Keeper for Android

Native Kotlin client for the Keeper notes backend (API Gateway, Lambda, DynamoDB). Same three
actions as the web app (list, create, delete), plus edit on the phone only (see below).

![Offline-first flow: a note written in airplane mode shows "Waiting to sync", then syncs when the network returns](docs/offline-first-flow.gif)

Offline-first: a note written in airplane mode is saved at once and syncs when the network returns.

| Light | Dark | Empty |
|---|---|---|
| ![Two notes waiting to sync, light theme](docs/screenshots/03-light-offline-pending.png) | ![Two notes waiting to sync, dark theme](docs/screenshots/04-dark-offline-pending.png) | ![Empty state, light theme](docs/screenshots/01-light-empty.png) |

Notes created offline show "Waiting to sync" (light and dark), and the empty state. Also in
`docs/screenshots/`: the dark empty state and the list after reconnecting (`05-...`).
All captured on a headless emulator (API 36).

## Stack

Kotlin 2.4, Jetpack Compose with Material 3, a ViewModel exposing `StateFlow`, Room (local source of
truth), Retrofit + OkHttp + kotlinx.serialization, Coroutines and Flow, WorkManager for background
sync, Hilt for dependency injection. AGP 9.5, Gradle 9.9 wrapper, Kotlin DSL, version catalog
(`gradle/libs.versions.toml`). `minSdk` 26, `targetSdk` 37.

New to the code? Read [LEARNING.md](LEARNING.md) first.

## Layout

```
app/src/main/kotlin/com/gylles/keeper/
  data/local    Room: NoteEntity, NoteDao, KeeperDatabase
  data/remote   Retrofit: KeeperApi, DTOs, ApiFactory
  data          NoteRepository, OfflineFirstNoteRepository (the sync logic)
  sync          SyncWorker, WorkManagerSyncScheduler
  di            Hilt module
  ui            NotesViewModel, NotesScreen, theme
app/src/test/   JVM tests (fakes, MockWebServer, Robolectric)
```

## Requirements

- JDK 17 (`brew install openjdk@17`, then `export JAVA_HOME=$(/usr/libexec/java_home -v 17)` or the
  Homebrew path).
- Android SDK with `platforms;android-37.1` and `build-tools;37.0.0`
  (`sdkmanager "platforms;android-37.1" "build-tools;37.0.0"`).
- `android/local.properties` containing `sdk.dir=/path/to/Android/sdk`. The file is git-ignored.
  Android Studio writes it for you.

Compose 1.13 needs the 37.1 platform API to compile (`compileSdk` is 37.1). `targetSdk` is 37.

## Run, test, build

From this folder:

```sh
./gradlew testDebugUnitTest      # all tests, JVM only, no emulator
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # to a connected device or emulator
```

Test reports: `app/build/reports/tests/testDebugUnitTest/index.html`.

Headless emulator (no window):

```sh
avdmanager create avd -n keeper -k "system-images;android-36;google_apis;arm64-v8a" -d pixel_6
emulator -avd keeper -no-window -no-audio -gpu swiftshader_indirect &
adb wait-for-device
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.gylles.keeper/.MainActivity
adb exec-out screencap -p > shot.png
adb shell cmd uimode night yes   # dark theme
```

## Pointing it at an API

The base URL is the Gradle property `keeperApiBaseUrl` in `gradle.properties` (it must end with `/`).
Override it for one build:

```sh
./gradlew assembleDebug -PkeeperApiBaseUrl=http://10.0.2.2:3000/
```

`10.0.2.2` is the host machine as seen from the Android emulator. Plain `http://` is only allowed for
that address in debug builds (`app/src/debug/res/xml/network_security_config.xml`); release builds are
HTTPS only. The default is the live Keeper API. The contract was read from the web app and the live bundle:

| Action | Request | Response |
|---|---|---|
| List | `GET /notes` | `[{ "noteId", "title", "content" }]` |
| Create | `POST /notes` body `{ "title", "content" }` | `{ "note": { "noteId", "title", "content" } }` |
| Delete | `DELETE /notes/{noteId}` | JSON body, ignored |

## How sync behaves

- Every write goes to Room first and the note is marked pending. The UI reads only from Room.
- A WorkManager job (needs a network connection, retries with backoff) pushes pending creates and
  deletes, then pulls the server list. It also runs every 15 minutes.
- The refresh button runs the same sync on demand.
- Deleting a note that never reached the server just removes the row. Deleting a synced note hides
  it at once and removes it from the server on the next sync.
- Notes deleted elsewhere (for example in the web app) disappear on the next pull.
- **Edit is local only.** The backend has no update route (web app: create and delete only), so
  edits change the note on this phone and are not sent. The card says "Edited on this phone only".
  A pending note that is edited before its first sync is pushed with the edited text. If the note is
  deleted on the server, the next pull removes it here too, edit included. Making edits sync needs a new
  `PUT /notes/{id}` route and Lambda on the backend.
- Delete is hidden at once with a 4 second Undo. The real delete starts when the snackbar goes away;
  closing the app inside that window drops the delete and the note stays.
- A 4xx answer to one create marks that note "Couldn't sync" and skips it (it does not block other notes).
  Server errors, throttling and timeouts are retried.
- A lost create response is repaired on the next sync by matching a server note with identical title and
  content, because the API has no idempotency key.
- Room schema is version 2. `Migration(1, 2)` removes duplicate server notes left by earlier builds, adds the
  unique index and the edit flag. App backup is off, so the local database is not restored onto another phone.

## Tests and the live API

Automated tests never touch the live API. The repository tests use fakes, the API client tests use
`MockWebServer`, the DAO and migration tests use Room under Robolectric, and the UI tests run Compose
under Robolectric with a plain `Application` (`src/test/resources/robolectric.properties`), so the real
app class, Hilt and WorkManager never start. The one manual check against the live API during the
build was `GET /notes`. Separately, I ran the app on an emulator against the live API, which really
creates, syncs and deletes notes. Every note created that way was deleted afterwards.

| Test class | Kind | Tests |
|---|---|---|
| `OfflineFirstNoteRepositoryTest` | fakes, coroutine test scope, Turbine | 29 |
| `KeeperApiTest` | MockWebServer | 5 |
| `NoteDaoTest` | Room, Robolectric | 8 |
| `MigrationTest` | Room `MigrationTestHelper`, Robolectric | 2 |
| `NotesViewModelTest` | fakes, `StandardTestDispatcher`, Turbine | 13 |
| `NotesScreenTest` | Compose UI test, Robolectric | 12 |

Total 69.

## CI

`.github/workflows/android.yml` (repo root) runs the tests, `lintDebug`, `assembleDebug` and an
R8-minified `assembleRelease` (unsigned) on pushes and pull requests that touch `android/**`.
Validate it locally with `actionlint`. It has not run on GitHub yet; the 37.1 platform install is the
step most likely to need adjusting.

## Not done

- Release signing and a Play Store listing (needs a signing key and a Play Console account).
- Instrumented tests on a device (everything runs on the JVM).
- Server-side update route.
