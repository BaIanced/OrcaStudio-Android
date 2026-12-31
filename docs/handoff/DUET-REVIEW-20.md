# Review 20: test gaps (task 20)

Base: the work branch at 220825fd. Only new test files; no app code changed. Paths without a root are under
`android/app/src/main/java/app/orcaandroid/`, `jni/` is `android/core/jni/`.

## 1. What was compiled and run, and what was not
- The app's Kotlin (without `ui/MainActivity.kt`) and all unit tests were compiled with kotlinc 2.4.20 on a plain JVM (desktop Compose, small
  stand-ins for AndroidX). The tests ran against an `android` jar whose methods throw "not mocked", made here to act as the one the Gradle
  build uses. 1307 tests passed: 1258 old, 49 new. **No Gradle build was made** (the SDK host is blocked here); CI has to build it.
- Left out of that run: `FtpsClientTest` (closing TLS sockets waits for minutes on this JVM; not touched).
- The 49 new tests take about 2 s together on a quiet machine, 1 s of it a test certificate that older tests make as well.
- New C++ test `core/tests/mesh_deform_test.cpp`: compiled with g++ and passed (0.4 s). **CI does not run it yet**, see section 4.
- Each test was checked by changing the line it guards: 83 changes (6 in C++), all noticed. Five were missed at first; those tests were tightened.
  `theSourcesAreRead` only checks that the comparison finds its sources.
- The gaps were found with line coverage (JaCoCo) of the old suite, not by names alone.
- The new Kotlin tests also pass on the branches of tasks 11, 13, 14 and 15 as they were then, and the source comparisons on all of 8 to 19. On task 10
  one tray test failed: it held a rule (the external spool) that task 10 changes on purpose. The test was changed; not run there again.
- Nothing ran on a device. The native engine was not compiled.

## 2. Untested logic, ranked by damage

| # | If it breaks | Was tested | Now |
|---|---|---|---|
| 1 | Print with the wrong spools: used filaments of the sliced file, tray numbers, `use_ams`, the start command (net/AmsMapping.kt, net/BambuHost.kt:87) | only the colour choice | `PrintTrayTest` |
| 2 | Kotlin and C++ name functions, arguments and replies as text. A renamed `blockers` lets a plate print that must not, a renamed argument takes its default (core/Engine.kt, jni/EngineCalls.cpp, the JNI exports, callbacks and keep rules) | no | `NativeContractTest`, compares the sources |
| 3 | Backup no longer opens in a newer build, or a damaged one replaces settings (core/AppBackup.kt:52-107) | unpacking only | `BackupFileTest`, with a file written by this build |
| 4 | Print goes to another printer, or access codes reach the cloud backup: connections and slots per printer (core/AppSettings.kt:434-500) | migrations only | `AppSettingsTest` |
| 5 | Another plate's slice is saved or sent, an unsaved edit is ignored, a wrong plate type (ui/AppState.kt:333, 496, 536) | no | `ShownStateTest` |
| 6 | Reprint sends another file (core/PrintHistory.kt) | no | `PrintHistoryTest` |
| 7 | Mesh edits and builder shapes land elsewhere; sculpt changes other triangles (core/MeshEditMatrix.kt, scad/BuildTransform.kt:74, core/Models.kt:307) | in part | `TransformMathTest` |
| 8 | A saved project loses parts of a design (scad/ScadModel.kt, scad/ShapeModel.kt) | in part | `ScadDesignTest`: a new `Shape` field that is not saved fails it |
| 9 | A mixed slot prints with other parts after opening a project (core/Mix.kt, ui/PresetController.kt:691) | no | `MixTest` |
| 10 | A German text that asks for a value it does not get ends the app | no | `TranslationsTest` |
| 11 | Bend, twist and taper give another shape or a mesh with holes (jni/MeshDeform.hpp) | no | `mesh_deform_test.cpp` |

Still untested, because it sits in classes that need the engine, a `Context` or Compose. A small pure function would open each to a test:

| Damage | Logic |
|---|---|
| Wrong print | `exportGcode3mf` and `writeGcode` (ui/FileController.kt:668, 712): which file goes in, resliced meanwhile. `dispatch` and `confirmPrint` (ui/DeviceController.kt:187, 280). The signed print (net/ObnHost.kt:170) |
| Wrong print | AMS sync keeping the user's presets (ui/PresetController.kt:302-345); what an opened project does to slots and printer (ui/FileController.kt:327-372) |
| Data loss | `newProject`, `saveSessionLocked`, `restoreSessionLocked` (ui/FileController.kt:442, 497, 585): only their small helpers are tested |
| Wrong result | `runSlice` and Slice all (ui/SliceController.kt:133, 298); undo and redo with the build and paint tools (ui/SceneController.kt:503-540) |
| Wrong result | `normalize`: values an AI types into settings (ai/PresetTools.kt:366) |
| Wrong result | C++, plain headers without libslic3r calls: jni/MeshSculpt.hpp and jni/MeshRegion.hpp have no test of their own in `core/tests` |

## 3. Findings (nothing fixed here)
C = confirmed. There was no second reader; each was read again from the other side. 1 and 2 were also found by tasks 13 and 15 on their own.

| # | Severity | What the user notices | Where | State |
|---|---|---|---|---|
| 1 | Wrong result, C (test below) | Hand-written OpenSCAD design, number moved from its default, on the plate. "Edit design" or a restart: the number is back at the default, and the next render changes the object. A text value like `[draft] v2` turns empty | scad/ScadModel.kt:85, ui/ScadController.kt:753 | fixed on `duet/task-13` (ccafe766) |
| 2 | Wrong print, C by reading | Slots A B C D, a part on C. Delete A: the part keeps number 3 and prints with D. The same for painted colours. The desktop moves them (Plater.cpp:22832-22841) | ui/PresetController.kt:251, jni/OrcaEngine.cpp:491 | open; `duet/task-15` does it for mixes and the support, brim and wall numbers only |
| 3 | Small data loss, C (run); how often: suspected, rare | App killed while `history.json` is written: the print history is empty, and with the next send the up to 20 old files stay for good | core/PrintHistory.kt:78 (`writeText` in place) | open |
| 4 | Annoyance, C | German licence text lacks the OrcaSlicer commit and the source hint the English one has | res/values-de/strings.xml:7 | open |

Finding 1, fails on the base (`ScadDesignTest`):
```kotlin
val back = ScadDesign.of(obj(ScadDesign("box.scad", "width = 25;", mapOf("width" to 60.0, "label" to "[draft] v2")).encode()))!!.values
val params = ScadParam.parse(JSONObject("""{"parameters":[{"name":"width","type":"number","initial":25},{"name":"label","type":"string","initial":"A"}]}"""))
// The filter of ScadController.kt:753. Is: back = {width="60", label=[]}, kept = {}
assertEquals(setOf("width", "label"), back.filter { (k, v) -> params.any { p -> p.name == k && p.initial::class == v::class } }.keys)
```
Finding 3, fails on the base (`PrintHistoryTest`):
```kotlin
history.add(entry("1"), sent("G1")); history.add(entry("2"), sent("G1"))
File(folder, "history.json").run { writeText(readText().dropLast(5)) }
history.add(entry("3"), sent("G1"))
assertEquals(setOf("3.gcode", "history.json"), folder.list()!!.toSet())  // is: also 1.gcode and 2.gcode, which no entry names
```

## 4. Notes for code
- Add `mesh_deform` to the loop of the step "Core C++ tests" (.github/workflows/android-apk.yml:142); the workflow is not one of this task's files.
- `NativeContractTest` reads `core/jni`, which Gradle does not know: after a change in C++ alone a local `testDebugUnitTest` can be skipped as up to date.
  CI starts clean, so it always runs there. To close it: `inputs.dir(rootProject.file("core/jni"))` on the unit test tasks.
- It knows the layout of `EngineCalls.cpp` (one `{"name", [](...)` per line start). Another layout fails `theSourcesAreRead`, not silently.
- `BackupFileTest.DECEMBER_2026` must stay as it is when the format changes; add a second file for the new one.
- Device steps: none, as nothing in the app changed.
