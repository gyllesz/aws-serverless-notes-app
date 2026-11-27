# Keeper for Android

The native Android version of Keeper. It uses the web app's backend to list, create and delete notes.
Editing works too, but only on the phone: the backend has no update route yet (see "How sync behaves").

![Airplane mode toggled on and off around a new note](docs/offline-first-flow.gif)

Offline-first: notes save on the phone first and sync later.

| Light | Dark | Empty |
|---|---|---|
| ![Two notes waiting to sync, light theme](docs/screenshots/03-light-offline-pending.png) | ![Two notes waiting to sync, dark theme](docs/screenshots/04-dark-offline-pending.png) | ![Empty state, light theme](docs/screenshots/01-light-empty.png) |

Captured on a headless emulator (API 36). `docs/screenshots/` also has the dark empty state and the
list after reconnecting.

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
app/src/test/   JVM tests (see "Tests and the live API")
```

## Requirements

- JDK 17 (`brew install openjdk@17`, then `export JAVA_HOME=$(/usr/libexec/java_home -v 17)` or the
  Homebrew path).
- Android SDK with `platforms;android-37.1` and `build-tools;37.0.0`
  (`sdkmanager "platforms;android-37.1" "build-tools;37.0.0"`).
- `android/local.properties` containing `sdk.dir=/path/to/Android/sdk`. The file is git-ignored.
  Android Studio writes it for you.

Compose 1.13 needs the 37.1 platform API to compile (`compileSdk` is 37.1).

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
HTTPS only. The default is the live Keeper API.

## API contract

The routes come from the web app's code, and the base URL from its deployed build:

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
- Delete hides the note at once with a 4 second Undo. The real delete starts when the snackbar goes
  away; closing the app inside that window drops the delete and the note stays. A note that never
  reached the server is just removed; a synced one is removed from the server on the next sync.
- Notes deleted elsewhere (for example in the web app) disappear on the next pull.
- **Edit is local only.** The backend has no update route (web app: create and delete only), so
  edits change the note on this phone and are not sent. The card says "Edited on this phone only".
  A pending note that is edited before its first sync is pushed with the edited text. If the note is
  deleted on the server, the next pull removes it here too, edit included. Making edits sync needs a new
  `PUT /notes/{id}` route and Lambda on the backend.
- A 4xx answer to one create marks that note "Couldn't sync" and skips it (it does not block other notes).
  Server errors, throttling and timeouts are retried.
- A lost create response is repaired on the next sync by matching a server note with identical title and
  content, because the API has no idempotency key.
- Room schema is version 2. `Migration(1, 2)` removes duplicate server notes left by earlier builds, adds the
  unique index and the edit flag. App backup is off, so the local database is not restored onto another phone.

## Tests and the live API

Automated tests never touch the live API. The UI tests run Compose under Robolectric with a plain
`Application` (`src/test/resources/robolectric.properties`), so the real app class, Hilt and
WorkManager never start. Manual checks against the live API: a `GET /notes` during the build, and an
emulator run that created, synced and deleted real notes (all cleaned up afterwards).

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

## Not done

- Release signing and a Play Store listing (needs a signing key and a Play Console account).
- Instrumented tests on a device.
- Server-side update route.
