# Review 5: fixes that were never run on a device (task 5)

Base: the work branch at b293afc. Backlog lines read: "Preview and slice-card fixes, not run on a device",
"Printer, fixed, needs a real send or print", "Printer, fixed: two printers ..." and "Blitz 24, not run".
By reading only. Line numbers are in this branch (after the two fix commits).

## 1. What was checked, and what was not
- **Nothing was compiled or run.** There is no Android SDK on this machine, so neither the Kotlin nor the unit tests were
  built; the C++ of the engine is compiled by CI only. The new unit test (`PickSamePrinterTest`) has not run.
- The clone is shallow from 08123c8e: the blitz 22 commits 32b98e7f, 61ad80d0 (RACES), 9decd19f (CRASH) and the CONNECT
  commits are not in it. Their code was read as it is now.
- Each fix was read in its commit and in the current code, then tried against: order of events, rotation (the activity
  handles configuration changes itself, so a rotation does not recreate it), background, process death, plate switch,
  two printers, cancel.

## 2. Verdicts
Holds 21, broken 2 (both fixed here), can't be told by reading 1.

| # | Fix (commit) | Verdict | File:line | The one device step that settles it |
|---|---|---|---|---|
| 1 | Redraw after a lost GL context (fe04b6d) | Holds. Mesh, paint, toolpaths, extras, bed and atlas are uploaded again; ghost and live sculpt patches only with the next edit, as the comment says | render/PlateRenderer.kt:662 | Make a GL context loss (on a device that drops it in the background, open a heavy GL app, come back): model, paint and toolpaths are drawn |
| 2 | Too-many-moves card after A-B-A (fe04b6d, 39eeaaa) | Holds. On return to A the file load clears A's card for a moment, then the renderer refuses the upload again and records it | render/Buffers.kt:111, ui/components/Viewport.kt:154 | A plate over RAM/6, switch A-B-A at 0.15 s and at 0.5 s: card on A at the end |
| 3 | File menu Save and the file picker after a tower change (982b9d7) | Holds | core/jni/OrcaScene.cpp:1032, ui/PresetController.kt:179 | Change the brim, Save from the File menu, open the file with the picker: same tower and slab |
| 4 | A project made for another printer (982b9d7) | Holds: the scene is taken after the project's settings are sent | ui/FileController.kt:352 | Open a 3MF made for another printer with a hand-placed tower: tower at the same place on the bed |
| 5 | Pick the current filament preset again in the UI (8133bf0) | Holds for a slot without unsaved edits (slices stay). With edits they are dropped, as the function says; the slot's surface look goes too | ui/PresetController.kt:493, :713 | Slice two plates, pick the slot's own preset again: both results stay |
| 6 | Pick the current printer preset again in the UI (8133bf0) | **Broken, fixed in 100e9b8.** `selectPrinter` ran `selectPrinterNow` for the printer already selected: every slice result and every unsaved printer, process and filament edit went, the slots came from the last saved list. Steps: slice a plate, change a process setting, open Presets > Printer and tap the printer already selected: "Selecting printer", the slice and the edit are gone. Now a pick of the same printer does nothing (the MCP tool already did that) | ui/PresetController.kt:125, :687 | The same steps: the slice and the edit stay |
| 7 | Fit notice and its button (cb07f25 to 0f72d20) | Holds: same engine call and commit count as the MCP fix | ui/SceneController.kt:306 | Too tall object, tap Fix on the notice: laid down, other plates keep their slices |
| 8 | Auto-orient of all objects at once (cb07f25, 8133bf0) | Holds: one commit for all, no undo step when nothing turned | core/jni/OrcaScene.cpp:1379 | Nothing selected, two objects on two plates, Auto-orient twice: second time "already oriented", slices stay |
| 9 | Object setting after slicing plates with copies (8555b28) | Holds: object settings are part of the scene object, so every plate with a copy differs | ui/Store.kt:32, ui/SceneController.kt:412 | Copies on plates 1 and 2 and an other object on 3, slice all, change wall loops of the object: 1 and 2 drop, 3 keeps |
| 10 | Repair, then hollow a crossing part (0272e84, 0f72d20) | **Broken, fixed in 2f7bd68 (message only).** The hollow error said "Repair the mesh first", but Repair mesh only merges points and drops zero-area faces, which hollow already does before its edge check. Steps: two crossing boxes in one part with one triangle missing, Hollow: error; Repair mesh: "Nothing to repair ... does not close holes"; Hollow: the same error. The message now says that Repair mesh does not close holes | core/jni/OrcaHollow.cpp:200, OrcaScene.cpp:1980 | The same steps: the new text, and no change to the mesh |
| 11 | G-code save or share during a send (c865532) | Holds: a send writes `upload.gcode(.3mf)`, Save and Share their own files; one send at a time | ui/FileController.kt:634 | Send a large G-code to Moonraker, Save G-code during the upload: the printer gets the sliced file whole |
| 12 | A slice that ends during a send (e19a065) | Holds: a running upload stays, so Print and Send stay hidden | ui/SliceController.kt:190 | Send plate 1, slice plate 2 during the upload: progress and Cancel stay, no second send |
| 13 | A window reopened during a print (b634a69, 887e7a5, a28063f, e79fc3f) | Holds for presets, edits, name, plate and unsaved mark | ui/AppViewModel.kt:145, ui/FileController.kt:530 | Print with the monitor on, Back and quit, open the app again: same project, edits, Device tab status |
| 14 | Print notification (3ab7870, a021c9f) | Holds: a redelivered start knows the job was seen, an idle printer ends after 3 polls | service/PrintMonitorService.kt:97, ui/DeviceController.kt:291 | Print, kill the process (`am kill` in the background): notification comes back, "Print finished" at the end |
| 15 | Two printers with a web page (e49bbff) | Holds: one page per address | ui/device/DeviceScreen.kt:133 | Two Moonraker printers, switch: the second one's page, no old load error |
| 16 | Camera and polling stop in the background (a54ef13, 9d724cc) | Holds. The Bambu picture stream ends with the next frame or the 15 s read timeout | ui/device/CameraCard.kt:173, ui/device/DeviceScreen.kt:119 | Device tab with camera, Home for a minute: no traffic to the printer (router or tcpdump) |
| 17 | Closed printer message after a Wi-Fi gap (0febb51) | Holds | ui/device/DeviceScreen.kt:158 | Close a printer prompt, cut Wi-Fi for 30 s: the prompt does not come back |
| 18 | Error of a refused command (9040075) | Holds | ui/DeviceController.kt:321 | Set a nozzle temperature the printer refuses: a message |
| 19 | Status kept 15 s after a missed poll (b371018) | Holds | ui/DeviceController.kt:416 | Wi-Fi off for 10 s: panel stays; 20 s: the error |
| 20 | Address rules in the Connection dialog (9eca9d4, 3c64efa) | Holds | ui/device/DeviceScreen.kt:560 | Pick account printer A, then B (not found by the search): no IP and no access code of A |
| 21 | Filament or plate type changed during a .gcode.3mf save (RACES) | Holds: config, thumbnail and filaments come from the slice; a re-slice during the export is caught | core/jni/OrcaProject.cpp:355, ui/FileController.kt:681 | Two filaments, Save .gcode.3mf of a large plate, change colour and plate type meanwhile: the archive has the sliced values |
| 22 | Queued Moonraker job (CONNECT) | Holds: `print_queued` gives "queued", no monitor | net/HttpHosts.kt:403 | Moonraker with the job queue on and the printer busy, Print: the queued message |
| 23 | Crash dialog, GitHub form (CRASH) | Holds: `build` and `device` match the form's field ids | CrashReport.kt:70, .github/ISSUE_TEMPLATE/bug_report.yml | Open the form from the dialog (never submit): build and device filled in |
| 24 | r670 against r666 G-code time | Can't be told by reading (a timing) | - | Alternate r670 and r666 on a quiet PC, three runs each |

## 3. Found on the way, not fixed
- Closing the window (Back and quit, or swiped from Recents) while an upload runs: the store's scope is the view model's
  (`AppViewModel.kt:37`), so the rest of the send (history entry, print monitor, the result) never runs, also when the
  printer got the file and started. Keeping sends in the app scope is a larger change; a decision first.
- Plain `.gcode` sends and saves have no re-slice check like the `.gcode.3mf` one (`FileController.kt:681`). Save sets the
  busy state, which holds off the background slice; a send does not, but a slice writes its G-code only at its end, long
  after the copy. No fix.
- Re-picking a filament preset drops the slot's surface look (`PresetController.kt:493`); not a slicing setting.
