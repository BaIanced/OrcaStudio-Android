# Review 26: what the reviews 17 and 18 found and left open (task 26)

Written on the work branch at 20d3ef6a, then moved onto 4732d10c (with the reviews 21 to 25 and 28). `jni/` is `android/core/jni/`, `ui/` is `android/app/src/main/java/app/orcaandroid/ui/`. Line numbers
of `src-orca` are those of the pinned commit.

## 1. What was compiled and run, and what was not
- **Engine, on a desktop Linux:** the app's own engine files, linked with the patched OrcaSlicer (as in review 17). Small programs ran the old
  and the new code side by side: marked T below. `OrcaMeshEdit`, booleans and CAD were left out.
- **App:** all Kotlin except `MainActivity.kt` and two lines the desktop Compose does not know, on a plain JVM: 0 errors, all 1588 unit tests pass on the new base (13 new). The changed screens
  were drawn with the app's own code (360 to 800 dp, 100 and 200 % text, light and dark) and walked with arrow keys.
- `core/tests`: all 11 pass; `flush_volumes` and `room_undo` have new cases (the second one also with ASan and UBSan).
- **Not done:** no NDK or Gradle build, no Android device, no TV. No second reader was available: every finding was checked again from the
  opposite side by the same reader.

## 2. Fixed
W = wrong print or result, D = data loss, C = crash, A = annoyance. T = shown by a run of old and new code, R = by reading.

| # | Sev. | What it was, what it is now | Where | |
|---|---|---|---|---|
| 1 | - | (Four filaments flushing 280 mm3 for every change: also found here, but review 28 was first, a6ae01d7. Nothing left to do) | | T |
| 2 | **W, worst; new** | **Two-nozzle printers (H2D, X2D): flushing volumes set in the dialog were ignored, without a word** (one block stored, two expected): the calculated ones were printed. Now they count for both nozzles, as Plater.cpp:23128 | jni/FlushVolumes.hpp:29 | T |
| 3 | W | Note a: an opened project's flushing volumes and multipliers were dropped. **What the desktop does:** they are project options (PresetBundle.cpp:330) and load with the project (:6859); when a filament or colour changes, its row and column are calculated again (Plater.cpp:7372, called from :13849, :13973, :15104), a removed slot takes its own along (PrintConfig.cpp:12758). Now: with the project's filaments they apply; with "keep mine" they are calculated for the user's; with "both" the project's stay and the added slots are calculated. Later changes of a slot follow the same rule, which hand-set volumes did not do before | ui/FileController.kt:356, ui/FlushVolumes.kt, ui/PresetController.kt:190 | T, tests |
| 4 | A | Flushing volumes went with the process preset: picking another process or saving one lost them. They stay now, and no longer mark the process as edited | ui/PresetController.kt | tests |
| 5 | W | Note c: a cleared list field stopped the slice. As the desktop (Field.cpp:946): text lists hold one empty text, number, yes / no and choice lists keep their value, a list of places may be empty, the bed not. A list cleared earlier no longer stops the slice either | ui/settings/SettingsEditor.kt:741, jni/OrcaEngine.cpp:642 | T, test |
| 6 | D | Note b: unsaved printer edits survive a restart. They are noted beside the session's project, without addresses and logins, and apply only to the same printer and to settings it still has | ui/PrinterEdits.kt | tests |
| 7 | A | Note d: the slicer's warnings are in the `.gcode.3mf` (`<warning msg="bed_temperature_too_high_than_filament" ...>`) | jni/OrcaProject.cpp:475 | T |
| 8 | C | Note e, **real, but not through `;WIDTH:`** (that made no difference): coordinates of 10 km in a G-code file, or 200 000 beads on one spot, used up the memory (1.5 GB, then `bad_alloc`). Labels are now bounded; a normal slice gives the same file byte for byte | jni/Preview.cpp:143 | T |
| 9 | C | Note f, **real**: when memory runs out while a stroke refines the part, the session keeps an empty mesh and the next stroke crashes (4 of 4 injected failures). Now the stroke is taken back and the next one works | jni/OrcaSculpt.cpp:465 and its callers | T |
| 10 | W | Smooth blend on a hollow part: refused before it runs, with the reason. A part that is inside-out as a whole, solids inside solids and pieces beside each other still blend | jni/OrcaVdbBlend.cpp:59, 109 | T |
| 11 | C, D | Undo: at most a sixteenth of the device's memory (64 to 512 MB) beside the number of steps; oldest first, the newest always stays, a shared mesh counts once. 60 edits of a part with 1.9 million faces: 8 steps and 1.05 GB in use, level from the 10th on | jni/RoomUndo.hpp:130 | T, tests |
| 12 | W | Review 18 P1: with one filament, colour painting takes no strokes, says why and offers "+ Filament". The desktop greys the tool out (GLGizmoMmuSegmentation.cpp:84); here support, seam and fuzzy painting sit behind the same button, so it stays | ui/prepare/PaintMode.kt, ToolPanel.kt:473 | drawn, test |
| 13 | A | Sliders by D-pad: all with `sliderLabel` and three more can be left with up / down; the three have a name now | ui/components/Widgets.kt:206 | walked |
| 14 | A | The tiles / list button in the Filaments title can be reached by D-pad | ui/components/Widgets.kt:371 | walked |
| 15 | A | "Fix" on "Support enforcers are used but support is not enabled" opens Enable support | ui/settings/SettingGuards.kt:22 | test |
| 16 | A | P4: a narrow strip shows the name instead of "Editing: B…". P5: a long notice without a link scrolls by D-pad; the light ball takes arrow keys and says its state. P6: the filament problem has a sign of its own, not a second "!" | ui/components/ModeStrip.kt, Notices.kt, LightPanel.kt | drawn, walked |

Crossed out: nothing of e and f. Left open from P5: the curve of the layer height tool still has no key or screen reader way (not small).

## 3. One device step per fix
1. (See review 28.)
2. H2D or X2D: set one volume by hand, slice: the value stands twice in `flush_volumes_matrix`.
3. Open a desktop project with volumes set by hand. "Use the project's": the dialog shows them. Change one colour: only its row and column
   change. Open it again with "Keep mine": calculated values.
4. Set a volume, pick another process, save it under a name: the volume is still there.
5. Filament settings: clear Vendor, tap outside, slice: it slices.
6. Change the printable height, close the app fully, open it: the edit is still there.
7. Export `.gcode.3mf`, unzip: `slice_info.config` has a `<warning>` where the preview names one of the bed being too hot.
8. Open a normal G-code file from another slicer: the preview looks as before.
9. Sculpt a very large part with a tiny brush: no crash; at worst a message, and the next stroke works.
10. Hollow a part, then Smooth blend: a message, nothing changed.
11. Sculpt 100 strokes on a part with 400 000 faces: memory in the app info levels off; Undo goes back several steps.
12. One filament, Paint: the line and "+ Filament"; a stroke says the same. Tap it: painting works with the second colour.
13. TV, More, Miscellaneous: walk down over the zoom sliders. 14. TV, Prepare panel: right from "Filaments" reaches the button.
15. Paint a support enforcer with supports off, slice: Fix opens Enable support. 16. Paint on a 360 dp phone: the part's name is readable.

## 4. Decisions
- None needed.
- A file with stray inner shells (some STLs) is refused by Smooth blend too, as they are cavities to the slicer.

## 5. Notes for code (not fixed)
- `OrcaTools.cpp:1819` `auto_flush_matrix()`: the desktop also takes a minimum per filament and fixed volumes to and from support filament
  (Plater.cpp:7419-7462); the app calculates from the colours alone.
- `.gcode.3mf`: the desktop also lists the mixed filaments used (`mixed_filaments_info`, PartPlate.cpp:8600); the app doesn't.
- `prime_volume_mode` of an opened project is still dropped (project option as in fix 3).
