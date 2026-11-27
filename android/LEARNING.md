# Learning guide: how Keeper for Android works

Written for you, Gylles. Each part says what the thing does in plain words, then names it.
Use it to explain the app in an interview without reading the code.

## The app in one minute

You open a notes app on a train with no signal. You write a note. It appears straight away. Later,
when signal returns, the phone quietly posts it to the server. If you delete a note, it vanishes at
once and the server hears about it later.

The trick is that the screen never waits for the network. It shows what is saved on the phone.
The network is a background chore that keeps the phone and the server in line. This design is called
**offline-first**.

```
Compose screen  <-- StateFlow --  ViewModel  <-- Flow --  Repository  <-- Flow --  Room (phone database)
     |  taps                                                  |
     +------------------> ViewModel ------------------------->+---- Retrofit ---->  API (AWS)
                                                              ^
                                                  WorkManager runs sync when online
```

## The pieces

### Room: the phone's own notebook (local source of truth)

Think of a shop keeping its own ledger and only phoning head office to compare numbers now and then.
The ledger is what the shopkeeper trusts all day. Room is Android's wrapper around SQLite, the
database built into every phone. You write an `@Entity` (a row), a `@Dao` (the questions you can ask)
and Room generates the SQL plumbing. A DAO method that returns `Flow<List<NoteEntity>>` re-emits
automatically whenever the table changes, so the screen updates itself.

Why "source of truth": there is exactly one place the UI reads from. If the UI read from the
network sometimes and the database other times, the two would disagree and you would write
code to guess which is right. Where it stops matching the analogy: a shop ledger does not update
itself on screen; Room's Flow does.

My `NoteEntity` has a local `id` (never changes), a nullable `remoteId` (the DynamoDB id, empty until
the note is pushed), and a `syncState`: `SYNCED`, `PENDING_CREATE` or `PENDING_DELETE`. That small
state column is the whole sync design.

### Coroutines and Flow: waiting without freezing

A coroutine is a function that can pause without holding up the phone's one screen-drawing thread,
like a waiter who takes your order, goes to other tables, and comes back when the kitchen is ready,
instead of standing at the kitchen door. `suspend` marks a function that may pause.
A Flow is a stream of values over time, like a conveyor belt of lists: each time the database
changes, a new list rides along. `StateFlow` is a Flow that always holds one current value.

### Retrofit and OkHttp: the phone's phone call to the server

OkHttp does the actual HTTP. Retrofit lets you describe the API as a Kotlin interface
(`@GET("notes") suspend fun listNotes()`) and builds the code that makes the call, then
kotlinx.serialization turns the JSON into Kotlin data classes. I read the routes from the React app:
list, create, delete. There is no update route, which is why editing is phone-only.

### Repository: the one door to data

The repository is the receptionist. The ViewModel asks it for notes or says "add this"; it decides
whether that means the database, the network or both. `OfflineFirstNoteRepository.sync()` does three
steps in order: push deletes, push creates, pull the server list. A mutex makes sure only one sync
runs at a time (this fixed a real bug: two overlapping syncs inserted the same server note twice, found
when the screenshot showed a duplicate; the database now also has a unique index on `remoteId`).

### ViewModel and StateFlow: the screen's memory

When you rotate the phone, Android destroys and rebuilds the screen. A ViewModel survives that, like
a clipboard that stays on the desk while the room is repainted. It exposes one `StateFlow<NotesUiState>`
(the list, a spinner flag, a message). The screen only draws that state and reports taps back up.
This is **MVVM**: Model (data), View (Compose), ViewModel (the go-between).
Data flows down as state, events flow up as function calls, which is called unidirectional data flow.

StateFlow vs LiveData: LiveData is the older Android-only holder. StateFlow is plain Kotlin, always
has a value, works with Flow operators like `combine`, and is trivial to test with Turbine. LiveData
still works; new code tends to use StateFlow.

### WorkManager: the reliable errand runner

If the user closes the app, a normal coroutine dies with it. WorkManager is like leaving a note with
a courier company: "deliver this when the road is open, retry if it fails". I give it a constraint
(`NetworkType.CONNECTED`) and it runs `SyncWorker` when online, retries with backoff, and survives
app restarts and reboots. Two jobs: a one-time sync after each write that needs pushing (new note, delete, edit of a note not yet pushed), and a 15-minute periodic one. If a request arrives while a sync is running, it is queued behind it (`APPEND_OR_REPLACE`) so the newest write is never dropped.
Why not a plain background service: Android limits those to save battery, WorkManager is the
supported way.

### Hilt: handing each class what it needs

Without DI, a class builds its own helpers (`val api = Retrofit...`), which makes it hard to swap in
a fake for tests. Hilt is a stockroom clerk: a class says "I need a `NoteRepository`" in its
constructor and Hilt supplies it. Hilt is built on Dagger and generates the wiring at compile time
(here via KSP). My tests do not use Hilt at all, they just pass fakes into constructors, which is
the real payoff. Hilt was worth it because ViewModels and WorkManager workers both need injecting,
and it has first-class support for both. For a tiny app, passing things by hand would also be fine.

### Jetpack Compose vs XML

XML layouts describe the screen as a static tree you then poke at from code ("find the TextView,
set its text"). Compose is the other way round: you write a function that takes state and draws it,
and when state changes it re-runs the parts that depend on it. It is the same idea as React, which
you know. Less boilerplate, easy previews, and UI tests can find things by text.

## How this differs from ARGUS (React Native)

| | ARGUS (React Native) | Keeper (native Android) |
|---|---|---|
| Language | JavaScript / TypeScript | Kotlin |
| UI | React components, turned into native views by React Native's renderer (Fabric, talking to native code through JSI in the New Architecture) | Compose, drawn directly by Android |
| State | React state and hooks | ViewModel + StateFlow |
| Reach platforms | iOS and Android from one codebase | Android only |
| Device features | through libraries or native modules | direct access to the Android SDK |
| Background work | JS libraries wrapping native schedulers | WorkManager, first-class |
| Build | Metro / npm, Expo or Gradle underneath | Gradle with a version catalog |

The mental model carries over: Compose `@Composable` functions are like React function components,
`remember`/`mutableStateOf` are like `useState`, `LaunchedEffect` is like `useEffect`, and unidirectional
data flow is the same idea as lifting state up. What is new is Kotlin's type system (null safety,
sealed types, data classes), coroutines, and Android's lifecycle.

## Ten interview questions

1. **Why Room as the source of truth instead of showing the API response directly?**
   The screen should never depend on the network. Writes land in the database first, so the app works
   offline and the UI has one place to read from. Sync then reconciles with the server in the background.

2. **How does a database change reach the screen?**
   The DAO returns a Flow, Room re-emits when the table changes, the repository maps it to domain
   objects, the ViewModel turns it into a StateFlow of UI state, and Compose collects it
   (`collectAsStateWithLifecycle`) and redraws.

3. **StateFlow or LiveData?**
   StateFlow: plain Kotlin, always has a value, composes with Flow operators and is easy to test.
   LiveData is fine but Android-specific and older. I used `stateIn` with `WhileSubscribed(5000)` so the
   upstream stops when the screen is gone but survives a rotation.

4. **How does your sync work, and what about conflicts?**
   Each row has a sync state. Sync pushes deletes, lists the server, pushes creates, then adds server notes I
   do not have and removes synced notes the server no longer has, all behind one mutex. Server notes are
   immutable and there is no update route, so an edit to a synced note stays on the phone and the card says
   "Edited on this phone only". That means there is a conflict I resolve by rule: if the note is deleted on the
   server (for example in the web app), the delete wins and the local edit is discarded on the next pull. With a
   real update route I would need versions or timestamps and a rule like last-write-wins.

5. **Why WorkManager and not a coroutine, a service or AlarmManager?**
   The work must survive the app being closed and wait for a network. WorkManager gives guaranteed
   execution with constraints, retry and backoff, and it respects battery limits.

6. **What went wrong that you found by actually running the app?**
   Two syncs ran at once at startup (my launch sync and the periodic worker's immediate first run), and
   both inserted the same server note, so it showed twice. I wrote a failing test that interleaves two
   syncs, fixed it with a mutex, and added a unique index on `remoteId` so the database also refuses duplicates.

7. **How did you test it without hitting the live API?**
   Repository tests use a fake API and a fake DAO. The Retrofit client is tested against MockWebServer,
   which also checks the HTTP method, path and JSON body. The DAO is tested on an in-memory Room database
   under Robolectric. Compose is tested with the Compose test rule. The ViewModel uses a test dispatcher
   and Turbine. The CI workflow runs all of them with no emulator.

8. **Why Hilt, and what does it buy you?**
   It removes hand-wired object graphs and supports ViewModels and workers directly. The main benefit for me
   was that classes take their dependencies as constructor parameters, so tests pass fakes with no framework.
   The cost is annotation processing and build time.

9. **Compose vs XML views?**
   Compose is declarative: UI is a function of state, with less boilerplate and no findViewById. XML is still
   everywhere in existing apps, so I can read it, but I would start new screens in Compose.
   My screen is stateless (`NotesScreen(state, callbacks)`), which makes it previewable and easy to test.

10. **React Native or native Kotlin, when would you pick each?**
    React Native when one team must ship iOS and Android quickly and the app is mostly screens and
    network calls. Native when you need deep platform features, best performance or tight OS integration
    such as background work and widgets. I have built a React Native app (ARGUS) and this native app, so I can compare them from experience.

## Honest limits (say these before they ask)

- Edit is local only because the API has no update route. The card says so, and a server-side delete discards a local edit.
- Creates are not idempotent: the API has no idempotency key. If a create succeeds but the answer is lost, the next sync
  matches the server note to the pending one by identical title and content. Two genuinely identical notes can merge
  into one for that reason.
- If a note is deleted on the phone during its own create request, I delete the server copy right after. If that cleanup
  request fails, the note can come back on a later pull.
- A 4xx answer to a create marks that one note "Couldn't sync" and it is not retried. Server errors, throttling and
  timeouts are retried.
- Delete has a 4 second undo. If the app is closed inside that window, the delete is dropped and the note stays.
- Not on the Play Store: that needs a signing key and a Play Console account.
- Tests run on the JVM (Robolectric), not on a device. I checked the real app on a headless emulator by hand.
- The server list has no timestamps, so notes pulled from the server get "time first seen on this phone" for ordering.
