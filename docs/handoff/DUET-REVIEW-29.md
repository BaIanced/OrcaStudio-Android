# Review 29: what the engine and printer reviews left open (task 29)

Ten items, ten fixes, one commit each, on top of 4732d10c. Native paths are under `android/core/jni/`, Kotlin paths under
`android/app/src/main/java/app/orcaandroid/`. Line numbers are in this branch.

## 1. What was compiled and run, and what was not
- **Engine, desktop Linux, with the memory checker:** scene, tools, sculpt and mesh edit files with the real libslic3r parts.
  64 checks for these fixes pass. The cases for fixes 1 and 4 fail on the old code.
- **Engine with slicing, desktop Linux:** one object on an X1C profile for fixes 2, 3, 4 and 7, sliced, saved, reloaded.
- **Kotlin:** app and unit tests compiled with kotlinc against stand-ins (two files as slightly patched copies: `AppScaffold.kt`,
  `PluginConfigDialog.kt`). 1562 tests run on a plain JVM: 65 stop because an Android class is missing there, the rest pass.
  Left out: `FtpsClientTest`, `AppSettingsTest`, live tests.
- `HttpHostsTest` (76) also passes on Android 15's own HTTP client classes. Its new tests fail there without the fixes.
- All 11 `android/core/tests` pass. Patch 0021 applies to the pinned OrcaSlicer commit.
- **Not done:** no NDK or Gradle build, no device, no emulator (so the new check in `EngineTest` was not run), no dialog looked at,
  nothing sent to a printer. `OrcaMeshEdit.cpp` was compiled with one call changed for an older OCCT.
- The full storage was imitated by a path that can't be written, not by a disk that is really full.
- The engine cases are not in the repo: they need libslic3r, which `android/core/tests` does without. Only fixes 3, 9 and 10
  have a check in the repo.
- No subagent was available: the diff was read again from the opposite side by the same reader, not by a second one.

## 2. Findings, fixed (one commit each)
All confirmed by a run.

| # | Severity | What the user notices | Where | Commit subject |
|---|---|---|---|---|
| 5 | **Data loss, worst** | Storage full during an edit: the app shows the old scene, the engine has the new one. The next save or slice uses an edit nobody saw, and Redo is gone | `OrcaScene.cpp:237, 264, 871`; `ui/Store.kt` `sceneAgain` | an edit whose scene can't be written is taken back |
| 9 | Password shown | A mistyped address: error text and log hold the whole request address, for Duet and Repetier with password or key. Also when a Duet address answers with a web page | `net/HttpHosts.kt:365, 372` | an address that is no host name shows no password or key |
| 4 | Wrong print | Desktop project with a painted modifier: move or simplify the part and the modifier stays behind, or it becomes a plain modifier | `OrcaScene.cpp:1156` | painted modifiers of a desktop project go along with their part |
| 1 | Wrong print | Same cause as the two earlier workarounds in Split. Left over: splitting a turned part to objects lost all painted-modifier paint | `android/patches/src-orca/0021-centre-volume-in-its-frame.patch` | centre a new part in its own frame, as an engine patch |
| 3 | Wrong print | Template G-code at a height from a desktop project became a pause with the next edit of the list | `OrcaScene.cpp:1089`, `OrcaTools.cpp:1819` | a desktop project's template G-code ... |
| 2 | Wrong print | Brim ears moved (14 mm in the test) after a smooth blend that left one part | `OrcaVdbBlend.cpp:173` | brim ears stay in place after a smooth blend |
| 7 | Wrong result | Difference with a tool wholly inside: the tool vanished, the part stayed solid | `OrcaScene.cpp:2078` | a difference with a tool wholly inside a part makes a cavity |
| 8 | Data loss | A painted shape design turned into code lost all its painting without a word | `OrcaScene.cpp:2391, 2506`; `ui/ScadController.kt:962` | a painted shape design that becomes code keeps its painting |
| 6 | Annoyance | Cancelling a fill preview dropped Redo | `OrcaTools.cpp:1331` | cancelling a fill preview keeps Redo |
| 10 | Annoyance | A printer that refuses a file early (full, too large, busy) showed only a broken connection | `net/HttpHosts.kt:220` | a printer that refuses a file early is asked for the reason |

How they work now, where it is not obvious:
- **1:** every caller of `center_geometry_after_creation()` was read. The part is unturned at that point in the file loaders,
  cut, boolean and merge, so nothing changes there; only the two splits differ. None relies on the old result.
- **3:** the fourth type is shown and kept, but not offered for a new entry: the app has no template G-code of its own.
- **5:** covers edits, undo, redo, leaving the focus room, paint and sculpt strokes, mesh edit drags and the new removal of
  filament slots. 1147 of 1147 random failed edits left the engine exactly as it was.
- **7:** if nothing is cut, both parts stay, there is no undo step, and the message says why.
- **8:** painting stays where the surface is the same. If some has no place, nothing changes until the user answers.
- **10:** the head of the request goes out a second time, without the file and without the wish to print, for at most 3 s.
  Only for Moonraker, OctoPrint, PrusaLink and Repetier; the small boards (Duet, ESP3D, MKS) are not asked again.

## 3. One device step per fix
1. Turn a part of two loose pieces 45 degrees, scale it 150 %, Split to objects: nothing moves.
2. Two parts, one brim ear, smooth blend: the ear stays at its corner.
3. Open a desktop project with template G-code at a height, add a pause elsewhere, slice: the template code is in the G-code.
4. Open a desktop project with a painted modifier, move and turn the part, slice: the painted area goes along.
5. Fill the storage, move an object: an error shows, the object goes back, Undo and Redo are as before. Free storage, move again.
   The same with a paint stroke and a sculpt stroke.
6. Undo something, start a fill preview, cancel: Redo is still there.
7. A ball inside a cube, Difference: the preview shows a cavity. With the ball beside the cube: a message, both parts stay.
8. Paint the top of a design made of shapes, turn it into code, Render: the paint is there. Change the code so that the top goes:
   the app asks first, and "no" leaves everything as it was.
9. Type `my printer` with a space as address and a password, Test: the message holds neither.
10. OctoPrint or Moonraker behind a proxy with a small upload limit, send a large file: the message names the reason.

## 4. Notes for code, not fixed
1. Selecting a printer with another bed moves the objects before the scene is written (`OrcaEngine.cpp:515`). With full storage
   the app keeps the old layout there; fix 5 does not cover it.
2. Deleting a part leaves its painted modifiers; the desktop deletes them too (`GUI_ObjectList.cpp:3143`).
3. A shape design turned into code loses the pieces' own filaments. It is one mesh, so this needs a decision, not a fix.
4. Fix 8 counts paint on a face hidden inside another piece as lost, so it may ask when nothing visible goes.
5. Union of two overlapping painted parts still loses some paint at the seam (old).
6. Fix 5 holds the dropped Redo steps in memory until the next edit is written, a stroke's until the next step. This matters if
   the undo limit becomes a memory limit.
7. Patch number 0021 was free on the work branch when this was pushed. Task 26 may use it too: then rename one, the order does
   not matter (no other patch touches `Model.cpp`).
