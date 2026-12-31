# Review 28: second look at the fixes of reviews 8 to 20 (task 28)

Read as one diff against `main`: merge base 220825fd to work branch 20d3ef6a, 218 commits, 207 files. Paths are under
`android/app/src/main/java/app/orcaandroid/` unless given; line numbers are in this branch, after its fixes.

## 1. What was compiled and run, and what was not
- **Kotlin:** the app and all its unit tests compiled with kotlinc and run on a plain JVM, with the first three fixes: 1483 tests, 0 failures.
  Left out: `ui/MainActivity.kt` (not compiled) and `FtpsClientTest` (not run); `PluginConfigDialog.kt` was compiled as a slightly patched copy.
- **Engine:** the app's own engine code, built for desktop Linux from `main`, from the work branch and with these fixes.
  About 32 cases sliced and compared: A1, X1C, H2D, X2D; one, two and four filaments; edits; by object; smooth
  timelapse; layer G-codes; a mixed slot; saved, restored and sliced again.
- `flush_volumes_test` (g++): passes. The other core tests were not run again.
- **Not done:** no Gradle or NDK build, nothing on a device, nothing sent to a printer. `OrcaMeshEdit.cpp` was read only
  (it needs a newer OCCT than here).
- No subagent was available: each finding was re-checked from the opposite side by the same reader, not by a second one.

## 2. Findings, fixed (one commit each)
All three confirmed. 1 by a unit test of the cancel; no signed print was sent. 2 by slicing with old and new code. 3 by a unit test.

| # | Severity | What the user notices | Where | From |
|---|---|---|---|---|
| 1 | **Wrong result, worst** | Signed Bambu print: Cancel tapped just as the print starts. The app says "cancelled", keeps no history entry and does not watch the print, but the printer prints | `net/UploadCancel.kt:39`, `net/ObnHost.kt:168` | Two fixes against each other: bc0adb3b (review 9) and the signed print of review 10 |
| 2 | Wrong print | Four filaments on one nozzle: every change flushes 280 x 0.3 = 84 mm3, while the dialog shows volumes by colour (52 to 203 in the test case). After a restart the default also shows as an edit made by hand, so it stays | `android/core/jni/OrcaEngine.cpp:661`, `FlushVolumes.hpp:36`, `OrcaProject.cpp:390` | The 280 is in `main` too; 8ac8fe77 (review 17) made it stay after a restart |
| 3 | Wrong print, rare | Flushing volumes set by hand, then a slot removed: the volumes stay in the old places and apply to the wrong pairs once the slot count is the same again | `ui/PresetController.kt:823` | c5122d6b moved the other settings of a slot, not this one |

**Fix 2 changes prints with four filaments on one nozzle:** dark to light flushes more than before, light to dark less.
Two filaments, H2D and X2D gave the same file as before.

One more commit changes a test only: the DAE check for empty face lists (315de18e) also passed without its fix (30 s,
limit 60 s). It now fails without it and takes a few seconds with it.

## 3. One device step per fix
1. Signed Bambu print, tap Cancel at 100 %: if the printer starts, the app shows the print and history has it. If it does
   not start, the app says cancelled.
2. A1 with four PLA colours, slice, export: `flush_volumes_matrix` in the G-code differs per pair and equals the dialog.
   Restart: the process shows no edit for it.
3. Three filaments, set the volume 2 to 3 by hand, remove slot 1: the value is now at 1 to 2. Add a slot: it is still there.

## 4. Tests with their fix taken out
For each commit with Kotlin code and tests, its code was reverted alone on the work branch and its tests run.
- 67 commits: a test fails without the fix. The tests of fixes 1 and 3 above fail without them too.
- 1 commit: the test passed without the fix (DAE, above, now corrected).
- f8e73ce2 (IPv6 address): no result. The run picked up the unreverted helper; the test calls that new helper directly, so it
  covers the helper, not that the search uses it.
- 25 commits could not be checked this way: 22 overlap with later commits, 2 do not compile without the fix, 1 changes
  only `MainActivity`. Among them are ones that matter for printing: c5122d6b, 33b82f6d, c5d2ddad, 77b8fe1d, 3c124958,
  e7061b07, 3f14c3c3, c6e75d57. Their code was read.
- C++ core tests were not checked this way.

## 5. Notes for code (not fixed)
- **Auto-calculate in the flushing dialog** (`ui/SceneController.kt:579`) stores its result as an edit. A later colour change or AMS
  sync leaves the volumes for the old colours, now also after a restart. Dropping the edit would do: the engine calculates by
  itself. But then the paint cost estimate (`ui/prepare/ToolPanel.kt:611`) shows only the minimum purge. A behaviour change, so not done.
- **Filament change at a height, one-colour object** (`android/core/jni/OrcaScene.cpp:256`, same in `main`): `tower_box()` does not
  count these filaments. H2D and X2D always stop with "Prime tower is partially outside the printable area"; on A1 the
  tower is not shown and can meet an object (the slice is then refused). X2D with a mixed slot stops with the same message.
- `desktopFixes` (`ui/settings/SettingGuards.kt:95`) go along with the selection, so a restored session shows them as edits (arc fitting
  off), and they stay after their cause is gone. Annoyance.
- After a restart every plate has the default plate type as its own. Same in `main`.
- H2D: a list setting edited per flow type comes back after a restart with one value per nozzle. Known from review 17.
- Suspected: `replaceFolder` (`core/ResourceStore.kt:281`), app killed between the two renames: the vendor's profiles are left only
  as `.X.old` and never brought back.

## 6. Checked and found right
What gets printed:
- One filament: G-code the same as `main`. Two or more: only the intended differences (temperature, flow, fan, retraction,
  volumetric limit per filament; Bowden values on X2D). Saved, restored and sliced again: the same G-code, except a
  mixed slot, whose mix the app keeps itself (read, not run).
- Values per nozzle and per filament (`selection_config`), H2D edits for both nozzles, `usedFilaments` with `<nozzle>` entries.
- Calibration values against the desktop's `Plater.cpp`: volumetric speed, VFA, retraction, input shaping, cornering, PA tower.
- AMS mapping and tray numbers, external spools, against `DevMapping.cpp` and `SelectMachine.cpp`.
- Plate choice: a send takes the tapped plate and checks that its file is still the same one; save dialog; arrange, cut and split by
  plate; undo and redo of these; layer G-codes through save and load; plate type and tower after arrange.
- Uploads: Duet, Moonraker, ESP3D, MKS; a lost answer to a sent print. Read only.

State, locks and waits:
- `Store.applyScene`, `olderThan`, `edit`, `afterEarlierEdits` (`ui/Store.kt:421`): no edit waits inside another, so no deadlock.
- New work on the main thread: only reading a file's date in `DeviceController.upload`. Closing obn moved off it.
- `SliceController` and `BackgroundSlice`: hold, stop, and a tap while stopping. A project that fails to load leaves the open one.
- Saved but not read back, or the reverse: only the points in section 5. `PendingFiles`, `AppBackup`, `PrintWidget` are right.
- Settings editor (typed numbers, lists, danger rule), layer height profile, painted colours, brim ears, model readers.
