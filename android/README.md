# Keeper for Android

Native Kotlin client for the Keeper notes backend (API Gateway, Lambda, DynamoDB). Same three
actions as the web app (list, create, delete), plus edit on the phone only (see below).

| Light | Dark |
|---|---|
| ![Notes in light theme](docs/screenshots/02-light-offline-pending.png) | ![Notes in dark theme](docs/screenshots/03-dark-offline-pending.png) |

`docs/screenshots/01-light-synced-from-live-api.png` shows the first launch pulling the live note.
Those three screenshots were taken on a headless emulator (API 36).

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

`10.0.2.2` is the host machine as seen from the Android emulator. The default is the live
Keeper API. The contract was read from the web app and the live bundle:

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
  edits change the note on this phone and are not sent. A pending note that is edited before its
  first sync is pushed with the edited text. Making edits sync needs a new `PUT /notes/{id}` route
  and Lambda on the backend.

## Tests and the live API

Automated tests never touch the live API. The repository tests use fakes, the API client tests use
`MockWebServer`, the DAO test uses an in-memory Room database under Robolectric, and the UI tests
run Compose under Robolectric. The only live call made while building this was read-only `GET /notes`.

| Test class | Kind | Tests |
|---|---|---|
| `OfflineFirstNoteRepositoryTest` | fakes, coroutine test scope, Turbine | 13 |
| `KeeperApiTest` | MockWebServer | 5 |
| `NoteDaoTest` | Room, Robolectric | 6 |
| `NotesViewModelTest` | fakes, `StandardTestDispatcher`, Turbine | 7 |
| `NotesScreenTest` | Compose UI test, Robolectric | 5 |

## CI

`.github/workflows/android.yml` (repo root) runs the tests and builds the debug APK on pushes and
pull requests that touch `android/**`. Validate it locally with `actionlint`.

## Not done

- Release signing and a Play Store listing (needs a signing key and a Play Console account).
- Instrumented tests on a device (everything runs on the JVM).
- Server-side update route.
