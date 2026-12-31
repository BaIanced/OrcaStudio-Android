# Review 14: state, undo, files and slicing order (task 14)

Base: the work branch at 220825fd. Read in full: the 17 owned files, their callers, and the native side of slice, undo, room, plates,
project load and save. Line numbers are after the fixes; paths are under `android/app/src/main/java/app/orcaandroid/`, `jni/` is
`android/core/jni/`.

## 1. What was compiled and run, and what was not
- The app's Kotlin was compiled on a plain JVM (Android 15 classes, desktop Compose, stand-ins for AndroidX), `ui/MainActivity.kt`
  included: 0 errors. All unit tests ran that way: 1289 passed, 26 of them new. Each new test class fails with its fix taken out.
- The order in fix 4 (background slice against a tap on another plate) was run as a small coroutine model with the same flow:
  the wrong order shows without the fix and is gone with it. Fixes 3 to 6, 11 and 12 have no unit test: their classes need Android.
- Not done: no Gradle build, no emulator, no device. No C++ was changed.
- No second reader was available: each finding was read again from the other side (what would have to be true for it not to happen).

## 2. Who guards what

| State | Written on | Guard |
|---|---|---|
| Native scene, presets, slices | the one `orca-engine` thread | `Engine.call` / `slice` (one after the other), `m_mutex` below it; only `cancel()` comes from other threads |
| `Store.state` | main; slice progress on the engine thread; session save on a pool thread; AI tools go to main first | `MutableStateFlow.update` |
| Which scene is newer | engine calls end in order, but AI tools read their answer on an IO thread | nothing before; now `Scene.olderThan` (fix 9) |
| Background slice gives way or is waited for | main, any engine caller | two loose flags before; now `BackgroundSlice` (fix 2) and `Store.autoSliceHolds` (fix 4) |
| Session files, last save against a new window, export for a send | pool thread, main | `SessionFiles.lock` (process-wide, not reentrant) |
| Arriving files against questions | main | `ImportGate`, `openingProject` |
| Paint and sculpt strokes; brim ears | main | `paintLock`; `brimEarLock` |
| Room and build object in the engine | live as long as the process, not the window | nothing before; now ended by the next window (fix 6) |

Lock order: `ImportGate` -> `SessionFiles.lock` -> engine thread; `paintLock` -> engine thread. The engine thread takes none of
them, and nothing takes the first two the other way round: no deadlock found.

## 3. The note to settle: reopening right after closing a large project
Confirmed, and already fixed at the base by 72fa7b26: `ui/AppViewModel.kt:148` waits for `SessionFiles.lock` before the presets load.
It holds: the closed window asks for its save in `onStop`, long before the new one gets there, and every step of that save is under
the lock. Left (suspected, not seen): Android may stop the old window only after the new one is created, when the icon is tapped
while the launcher still animates. Then `closedWindow` is empty and the save starts later: unsaved setting edits would be missing.

## 4. Fixed (all confirmed by reading; one commit each)

| # | Severity | Finding, with steps | Fix | File:line |
|---|---|---|---|---|
| 1 | wrong print | Slice all, plate 1 ready, Save G-code (dialog offers `x_plate1.gcode`), plate 2 ends behind the dialog: the file got plate 2's G-code. Also `.gcode.3mf`, also with a G-code file opened meanwhile | 67840e16 | ui/FileController.kt:659, ui/SliceSavers.kt:23 |
| 2 | wrong result | Background slice running, tap an object (or edit), tap Slice at once: the slice that was already being stopped was waited for. "Slicing cancelled", nothing sliced; Slice all stopped there | e98a2395 | core/Engine.kt:14, ui/SliceController.kt:108 |
| 3 | wrong result | Slice tapped while the background slice still saves the session (seconds on a large model): any later tap on the plate ended it with "Slice pre-empted by an edit" | a6c454b2 | ui/SliceController.kt:161 |
| 4 | wrong result | On the Preview the background slice starts again at once. Tap plate 2 while plate 1 slices: plate 1 was sliced to the end first and the Preview went to it. An AI edit of a design object there never saw the engine free: "still stopping" after 20 s | 5d404d70 | ui/SliceController.kt:90, ui/Store.kt:262 |
| 5 | annoyance | Slice on another plate, or auto-slice off, while the background slice prepares: the stop was lost and it ran to its end | cffd0f76 | ui/SliceController.kt:293 |
| 6 | data loss | Edit shape open, app swiped away while a print notification keeps the process, app opened again: the engine's room was still open. Undo stopped there; the next Edit shape (Standard level) left with Done and no change took the plate back to the first visit, without Undo | 1b2ae595 | ui/AppViewModel.kt:149 |
| 7 | data loss | Edit shape on a mesh (Standard level), share a model to the app, Done: the visit counted as "nothing happened" and the new model went with it. Same for a paste or an AI edit | 9807da90 | ui/AppViewModel.kt:275, :939 |
| 8 | wrong result | Objects A, B, C. Delete A, select B, Undo: the selection was on A, the next key or setting went there | da5ad59b | ui/Store.kt:34 |
| 9 | wrong result | An AI edit and a user edit at the same moment: the AI tool's older scene could arrive last, and the app showed (and numbered) a plate the engine no longer had | bc74004d | ui/Store.kt:77, :376 |
| 10 | data loss (Undo helps) | During a slice, delete an object in the list. It stays there until the slice ends, so delete it again: the next object went too. Same for copies, parts and plates; New project after it was refused | 3ce98064 | ui/SceneController.kt:287, ui/Store.kt:421 |
| 11 | wrong result | Layer height tool: after a tap on another object the curve was still the first one's, and a tap on it changed the wrong height; after Undo it did not change. Opening the tool dropped every slice and marked the project changed | 0122574e | ui/SceneController.kt:1362 |
| 12 | annoyance | Settings, another undo limit: every slice gone, project marked changed | f1121d45 | ui/AppViewModel.kt:471 |
| 13 | data loss (Undo helps) | Shape builder with a mouse over (or a tap on) the 3D view: keys went to the plate. Delete removed the whole object, Ctrl+D (duplicate in the builder) every object, Ctrl+Z a plate step | ce2c42bc | ui/DesignKeys.kt, ui/MainActivity.kt:279, :367 |

## 5. Found, not fixed

| Severity | Finding | File:line |
|---|---|---|
| wrong print, confirmed | **A send can take another plate than the one tapped.** `upload` picks name, history entry and blockers from the shown plate, then waits for `SessionFiles.lock` (or for "Send anyway") and exports whatever is shown then. Slice all running, Home and back (the save waits behind the slice and holds the lock), Print on plate 1: plate 2 ends, its G-code is printed under plate 1's name. Fix: pass the state read at the tap (`exportGcode3mf` takes it already, `exportedGcode` needs it) | ui/DeviceController.kt:131-148, :259 (task 10's file) |
| wrong result, confirmed | Like #10 for other edits: after a delete that waits behind a slice, a move, filament or setting for a later object goes to its neighbour. Needs object ids in the scene JSON | ui/SceneController.kt, `sceneOp` callers |
| wrong result, decision | Undo after opening a project brings the old objects back under the new project's name, filaments and settings (the desktop has no undo across a project). Undo after New project does not bring the setting edits back | jni/OrcaProject.cpp:269, ui/FileController.kt:595 |
| wrong print, decision | Storage full while saving G-code: an error, but the cut-off file stays under its name (only empty ones are removed) | ui/FileController.kt:770, ui/CreateNamedDocument.kt:32 |
| annoyance, confirmed | Redo of a plate delete can leave another plate active than the delete did | ui/SceneController.kt:560 |
| annoyance, confirmed | Edit shape opened and left without a change drops every plate's slice | ui/AppViewModel.kt:218, ui/ScadController.kt:1311 |

Read without a finding: `SessionFiles` (every cut-off point of a commit comes back as one pair), session save on a full disk (the
native writer reports it, the old pair stays), `SliceService`, `SliceMarker`, `AddedPlate`, `TowerPlace`, `AutoSliceCap`,
`OrcaNative`, share and drop on start, which results stay after an edit (`SliceState.forScene`).

## 6. One device step per fix
1. Three dense plates, Slice all, Save G-code on plate 1, wait in the dialog until plate 2 is done, save: the file is plate 1's.
2. Dense model, background slice running, tap the model and at once Slice: it slices to the end, no error.
3. Open a large model, tap Slice about 2 s later, tap the model while it slices: it goes on.
4. Two dense plates, Preview on plate 1 while it slices in the background, tap plate 2: plate 2 slices first.
5. The same tap in the first second of the background slice: the same.
6. Monitored print, Edit shape open, swipe the app away, open it: Undo goes back past the visit.
7. Standard level, Edit shape on an STL, share another STL to the app, Done: both are on the plate.
8. Three objects, delete the first, select the next, Undo: the same object is still selected.
9. AI client moves an object in a loop while objects are deleted by hand: list and plate agree afterwards.
10. Dense plate slicing, delete the first object in the list twice: one object is gone after the slice.
11. Layer height tool, tap an object of another height, then Undo a change: the curve follows both times.
12. Slice, change the undo limit: the slice stays.
13. Shape builder on the plate, mouse over the 3D view, Ctrl+D and Delete: the shape is copied and deleted, the object stays.
