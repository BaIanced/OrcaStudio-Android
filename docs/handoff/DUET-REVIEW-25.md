# Review 25: what the test review 20 found and left open (task 25)

Base: the work branch at a17e6a70. One commit per fix. Paths without a root are under `android/app/src/main/java/app/orcaandroid/`,
`jni/` is `android/core/jni/`, "Plater.cpp" and the like are the pinned OrcaSlicer.

## 1. What was compiled and run, and what was not
- **Not run: a device, Gradle, the NDK build, `ui/MainActivity.kt`.** CI has to build it.
- The app's Kotlin and all unit tests compile on a plain JVM (desktop Compose, stand-ins for AndroidX; two files in an adapted copy,
  one of them `AppScaffold.kt` without the new `autoSize`). 1274 tests outside `net` pass, and 25 of `net` near these changes. The other `net`
  tests were not judged: several timed out here on the unchanged base already (machine under load).
- All ten tests of `core/tests` pass with g++.
- `OrcaScene.cpp` was compiled with clang against the real headers and run with the real `Model` and `TriangleSelector`, with ASan: a
  finely painted sphere after a removal holds the same paint data as after the desktop's own
  `ModelVolume::update_extruder_count_when_delete_filament`. Undo, redo, a folded and a discarded focus room, bad arguments: right.
- The whole engine on x86-64: three filaments, two objects on 2 and 3, slot 1 removed: the G-code changes tools 1, 0, 1 ... instead of
  2, 1, 2 ...; after Undo as before. A project with a mix saved and opened again gives its recipe back.
- About 80 guarded lines were changed one at a time; the tests notice all but one that changes nothing (`ifBlank` in `ProjectInfo.slots`).
- **No second reader** (no subagent tool here): each finding was read again from the other side.

## 2. Fixed
Severity: P wrong print, D data loss, A annoyance. All confirmed.

| # | Sev | What the user notices | Where | Commit |
|---|---|---|---|---|
| 1 | P | Slots A B C D, a part on C, delete A: the part printed with D. Now objects, parts, layer ranges, painted colours, filament changes at a height and shape designs follow | jni/FilamentSlots.hpp:65, jni/OrcaScene.cpp:2529, ui/SlotRemoval.kt:53, ui/PresetController.kt:271 | 49dfd457 |
| 2 | D | App ended while `history.json` is written: the print history was empty and its files stayed for good | core/PrintHistory.kt:53, OrcaApp.kt | 45c0a34c |
| 3 | D | Four slots, open a project of one filament, "Keep mine": three slots were gone with their trays and edits. Found by the tests of item 4 | ui/OpenProject.kt:36 | 26301ef7 |
| 4 | P | "Use both" with a mixed filament: it became a mix of the project's filaments. Found the same way | ui/OpenProject.kt:36 | c9217d48 |
| 5 | P | Opening a project: a plain slot became a mix when the app last had a mix of the same preset in that slot, and a project's own mixes were not read. Found the same way | jni/OrcaProject.cpp:388, core/Mix.kt | e02e7199 |

How 1 works, by the desktop (Plater.cpp:22811, GUI_ObjectList.cpp:864, Model.cpp:3058):
- Numbers above the removed slot move down. What used it goes to slot 1; a layer range goes back to its object's filament; painted faces are
  unpainted and print in the part's own filament; filament changes to it at a height go; support, brim and wall settings of an object inherit.
- **Undo differs from the desktop, as asked:** a removal is one undo step there and back. Each scene names the removals it is without
  (`removed_slots`), and the app's slots follow that list, so Undo, Redo, the focus room and the AI tools need nothing of their own. What was
  changed since (colours, new slots) stays. Reducing the slot count by the AI tool is one step too.
- A removal now waits behind a running slice like other edits. A second tap on the bin meanwhile does nothing.

Item 3 of the task (German licence text) was already done by task 24.

## 3. Tests
- Item 4, new functions without a change in what they do (4f8f59a6): `shownGcode`, `sendsArchive`, `sendStep` (ui/PrintSteps.kt), `syncedSlots`
  (ui/AmsSync.kt), `projectPrinter`, `slots`, `slotsDiffer`, `chosenSlots`, `withProject` (ui/OpenProject.kt).
- Item 5 (f8caf8dc): `mesh_sculpt_test.cpp`, `mesh_region_test.cpp`; with `filament_slots_test.cpp` in the CI loop "Core C++ tests". No fault found.

## 4. Device steps
| Fix | Step |
|---|---|
| 1 | Four slots, an object on 3, a second one painted with 2 and 4. Delete slot 1: the colours on the plate stay the same, the object says 2. Undo: four slots, 3 again. Redo, slice: the preview shows the right filaments |
| 1 | A builder shape on filament 3, delete slot 1, Edit shape, move it: still the same colour |
| 1 | Delete the slot that is painted: those faces take the part's filament; Undo brings the paint back |
| 2 | None needed. If wanted: put a file with an old date in `files/history`, start the app: gone, reprint of the listed ones works |
| 3 | Four slots, open a one-filament project, Keep mine: four slots |
| 4 | Slots red, green, mix of 1 and 2; open a project with white, Use both: the mix dialog of the last slot shows 2 and 3 |
| 5 | Save a project with a mix in slot 3, make slot 3 plain, open the project, use its filaments: the mix is back |

## 5. Not fixed
- Flushing volumes typed by hand are calculated anew after a removal (the matrix has another size); the desktop drops the row and column
  (PresetBundle.cpp:9200). Task 26 is at work on them.
- A mix with a gradient in a desktop project opens as a flat mix: the app has no gradient setting.
- A closed builder draft that is on no object keeps its old filament numbers after a removal.
- An AMS sync or another printer with fewer slots than the scene uses still leaves numbers past the end (as before; the desktop sets 1).
- `ScadEditor` undo starts over when a removal changed the open design.
- **Merging:** task 26 edits the same lines of `loadProjectFile` (ui/FileController.kt): its flushing edits belong into the second argument of
  `withProject`, and its "mine" branch beside `chosenSlots`. The undo `Snapshot` got a fourth member (`removed_slots`).
