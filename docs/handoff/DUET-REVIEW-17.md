# Review 17: native engine, projects and mesh editing (task 17)

Base 220825fd. Paths are under `android/core/jni/` unless given; line numbers are in this branch, after its fixes.
"X1C", "H2D" etc. stand for the bundled presets used, not for a device.

## 1. What was compiled and run, and what was not
- **Run for real, on a desktop Linux:** src-orca 4dc0120b with patches 0001-0020 was built with g++ 13 in a scratch folder
  (distribution libraries: Eigen 3.4, OpenVDB 10, OCCT 7.6), then linked with the app's own `OrcaEngine`, `OrcaProject`,
  `OrcaScene`, `OrcaTools`, `OrcaExtras`, `Preview`, `Thumbnails`, `OrcaHollow`, `OrcaVdbBlend`, `OrcaDeform` and the BBL
  profiles. Two boxes were sliced, exported, saved and reopened with the base code and with this branch: A1, X1C, H2D, X2D.
- Left out of that build (missing libraries; not in the paths above): CAD, MeshBoolean, MeshRepair, CutSurface, texture and
  OpenCV files, Assimp. Stand-ins: Android log, Python guard, colour conversion of the flush table.
- `OrcaSculpt.cpp` and `OrcaMeshEdit.cpp`: compiled only (the bevel's `Standard_Failure::what()` needs a newer OCCT than here).
- Core tests (5, one new: `project_columns`): pass with g++ and ASan + UBSan, and with clang and UBSan (its ASan is not
  installed). A fuzz run, not committed, with both sanitizers: refine, bend, twist, taper, pick, extrude, inset, cut ring, all
  brushes, room undo; 150 random boxes and cylinders: always closed and wound outward, volume kept
  where nothing may change it, no index out of range.
- **Not done:** no NDK or Gradle build, nothing on a device, no Kotlin run. No subagent was available: each finding was
  re-checked from the opposite side by the same reader, and the ones marked T by a run of the old and the new code.
- Unchanged G-code: one filament (A1, X1C, H2D) and two slots of the same preset (A1, X1C) give the same file as the base
  code, apart from the date and, with two slots, the line `; filament_self_index = 1,2` (was `1`).

## 2. Findings, fixed (one commit each)
T = shown by a run of old and new code, C = confirmed by reading. W = wrong print or result, D = data loss, A = annoyance.

| # | Sev. | What the user gets | Where | How sure |
|---|---|---|---|---|
| 1 | **W, worst** | **Every filament after the first prints with the first one's nozzle temperature, pressure advance, retraction and flush values, on every printer.** PLA in slot 1, PETG in slot 2: tool change to 220 instead of 245 (A1) or 255 (X1C). On printers with several nozzle types also flow ratio and volumetric limit, and the "incompatible temperatures" check saw equal ones and stayed silent. `full_config()` leaves `filament_self_index` with one entry | OrcaEngine.cpp:650 | T |
| 2 | W | Two-nozzle printers: a list setting edited in the app gives the right nozzle the left one's High Flow value (H2D outer wall 500 instead of 200 or the edited 150; X2D Bowden retraction 0.8 instead of 2) | OrcaEngine.cpp:593 | T |
| 3 | W | X2D: a filament the slicer puts on the Bowden nozzle keeps its direct drive values (PLA Basic retracts 0.4 instead of 3 mm) | OrcaEngine.cpp:780, 967 | T |
| 4 | W | A desktop project with two filaments, opened on X1C, P1S, P2S, H2D and others: slot 2 gets slot 1's High Flow values as "its edits" (PETG at 220, 29 mm3/s) | OrcaProject.cpp:126 | T |
| 5 | D, W | An edited filament G-code or note is cut at its first `;` after a restart or when the project opens; cleared, it stops the slice | OrcaProject.cpp:126 | T |
| 6 | D | Two-nozzle printers: an edit of the right nozzle only is gone after a restart, one of the left goes to both. Any printer: later lines of the flow compensation model are lost | OrcaProject.cpp:156 | T |
| 7 | D | Flushing volumes set by hand are gone after a restart (back to the calculated ones, no message) | OrcaProject.cpp:390 | T |
| 8 | D | A project made with user presets that aren't installed opens with the app's own process and filament, without any of its values. Now: the preset theirs was made from, the differences as edits | OrcaProject.cpp:54 | T (parts) |
| 9 | Private data | A saved project and a `.gcode.3mf` hold the printer preset's host, API key, user and password; the desktop removes them | OrcaProject.cpp:211 | T |
| 10 | W | `.gcode.3mf` for a two-nozzle printer says "left nozzle" for every filament and lists one nozzle, whatever the G-code uses | OrcaEngine.cpp:1048, OrcaProject.cpp:466 | T |
| 11 | D | With full storage a project that fails to open has replaced the open one in the engine; the next session save stores it | OrcaProject.cpp:307 | T |
| 12 | Crash | With full storage an extrude, inset, cut or bevel leaves old face lists beside the new mesh; the next edit reads past their end | OrcaMeshEdit.cpp:124 | C |
| 13 | W, rare | Bend, hollow, blend, mesh edit: a desktop project's painted modifiers keep the old shape, its texture displacement old triangle numbers | OrcaDeform.cpp:90 and four more | C |
| 14 | A | A desktop project's second filament shows as modified (AMS drying lists) | OrcaProject.cpp:140 | T |

Limits of the fixes: 7 works for the app's own restart only (see note a). 3: after a restart one value per filament comes
back, so an edit of only the Bowden entry is lost.

## 3. One device step per fix
1. Any printer, PLA in slot 1 and PETG in slot 2, one object each, mixed temperatures allowed: in the G-code each `T1`
   block sets PETG's temperature, each `T0` block PLA's. **Then the same with the user's real slots before the next print.**
2. H2D: set outer wall speed to `200,500,500,150,500,500,500`: the G-code's settings end with `outer_wall_speed = 200,150`.
3. X2D, two PLA filaments: `filament_retraction_length` differs between the slot on the left and the one on the right.
4. X1C: open a desktop project with PLA and PETG: neither filament shows as modified.
5. Edit a filament's start G-code to `; a` and a second line, close the app fully, reopen: both lines are there.
6. H2D: change only the right nozzle's value, restart: the edit is still there.
7. Two filaments: set one flushing volume by hand, restart: the dialog shows it. Change a colour without an edit: it follows.
8. Open a desktop project made with a user process: the edited values show as modified on top of the bundled process.
9. Printer preset with an API key, save the project, unzip: no `printhost_` key in `Metadata/project_settings.config`.
10. H2D, two filaments, export `.gcode.3mf`: `filament_maps` in `slice_info.config` names both nozzles; it still prints.
11. Fill the storage, open a large project: error, and after a restart the earlier project is there.
12. Fill the storage, extrude a face (error), free it, extrude again: no crash.
13. Desktop project with a painted modifier: bend the part, slice: the modifier follows.
14. As step 4 on an A1.

## 4. Notes for code (not fixed)
- a. `ui/FileController.kt:344`: when the user keeps their own filaments the project's edits still apply. So flushing volumes
  of an *opened* project stay lost (fix 7 skips them): they are for the project's colours. Needs one decision in Kotlin.
- b. Unsaved printer preset edits (`overrides[PRINTER]`) are not restored after a restart; nothing says so.
- c. `ui/settings/SettingsEditor.kt:685`: a list field takes any text. Cleared, a filament list stops the slice with
  "Assigning from an empty vector"; a process list silently falls back to the default.
- d. The slicer's own warnings (e.g. bed too hot for the filament) are not written into the `.gcode.3mf`; the desktop does.
- e. Suspected, `Preview.cpp:130`: a crafted G-code with a huge `;WIDTH:` or coordinates could make the depth labels take very
  long. Not tried.
- f. `sculpt` with a failed allocation in the middle of a refine may leave an emptied session. Suspected, very rare.

## 5. Decisions
- **Finding 1 changes what multi-material prints do.** PLA with PETG now meets the mixed temperature stop on X1C, P1S, H2D
  too, as on the desktop. Profiles tuned against the old behaviour (e.g. slot 2 hotter through slot 1) need a second look.
- Smooth blend fills a hollowed part (T: 40 mm box, wall 4, radius 3: 31.3 to 64.0 cm3). OpenVDB's rebuild signs from
  outside, so it needs a rework or a warning when the part has a cavity (`OrcaVdbBlend.cpp:123`).
- Undo keeps 200 steps whatever their size (`OrcaScene.cpp:188`). Sculpt and mesh edits store a new mesh per step: about
  7 MB on a 400 000 face part, 1.4 GB after 200 strokes (estimate). A limit in MB would bound it.
- Per-plate settings of a desktop project (name, lock, sequence, spiral, filament map) are dropped on open and save; only
  the bed type stays.

## 6. Checked, no fault found
Patches 0001-0010 (order, cancel, ties, thread scope; 0011-0020 are in reviews 1-4); cancel in every stage; a slice after an
error; memory after a failed slice; exceptions across JNI; local references; undo, room and calibration depths; mirrored
parts in hollow, blend and mesh edit; paint through sculpt and refine.
