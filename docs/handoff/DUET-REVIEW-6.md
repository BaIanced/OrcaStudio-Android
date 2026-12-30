# Review 6: four small gaps with the desktop (task 6)

Base: the work branch at ed634b93. Desktop line numbers are in src-orca at 4dc0120b, unpatched (read in a separate clone; the
submodule is not checked out here). App line numbers are after the fixes. C = confirmed by reading.

## 1. What was compiled and run, and what was not
- Run: `undo_plates_test.cpp` (g++ and clang++; each comparison taken out in turn makes it fail), added to the CI step "Core C++
  tests". `SliceStateForSceneTest` against the scene functions cut out of `Store.kt` (27 tests, without the ones that need
  `UiState`) and `SettingGuardsTest` (7 tests), both on a plain JVM. The new Kotlin tests fail without the fix.
- The whole app source went through kotlinc 2.4.20 without Compose and `R`: no new kind of error against the base. No real build.
- **Not compiled: `OrcaScene.cpp`, `OrcaEngine.hpp`** (no NDK, Boost, Eigen here); the next CI build is their first compile. The
  Compose code is unbuilt too. Nothing ran on a device, and no slice was made.
- No unit test for a and the tower half of d: both are parameters and one condition inside engine calls.

## 2. The gaps

| Gap | Desktop (C) | Fix | Commit |
|---|---|---|---|
| a. Auto-orient parameters | `OrientJob::process` (Jobs/OrientJob.cpp:221) uses the weights of `setMinimalSupportAreaPrams` (:182) while `min_area` is on. It is on by default (GLCanvas3D.hpp:756) and can't be switched: the options panel's call is commented out (GLCanvas3D.cpp:8589). Overhang angle = the object's `support_threshold_angle`, else the process's (`get_orient_mesh`, :300). | The same weights (the seven that are read and differ from the defaults) and the same angle, OrcaScene.cpp:1377-1430. The fit check's "auto orient" step uses them too. | d613ca2c |
| b. Undo / redo drops every plate's slices | Each plate's `m_slice_result_valid` is part of the undo step (PartPlate.hpp:755-780). After the jump a plate keeps its result if it was valid then and is valid now (PartPlate.cpp:8380-8384), and the forced update applies the model again (Plater.cpp:16608). Other plates keep theirs. | The engine compares the scene before and after the step and returns `same_plates`: plates whose meshes, part matrices, paint, layer heights and brim ears are the same (UndoPlates.hpp, OrcaScene.cpp:2434). `forScene` (Store.kt:78) keeps a result only if its plate is in that list and also looks the same in the scene, the rule a move already has. | 06ab2ca7 |
| c. Arrange ignores filament Z shrinkage | **Same gap.** `ap.height` is the plain box height (ModelArrange.cpp:195-196), and ArrangeJob.cpp has no shrinkage at all. Only slicing scales (PrintApply.cpp:1293, `print_z_max` in the "too tall" check, Print.cpp:1102). | Report only, no code. | - |
| d1. No warning that clumping detection needs a prime tower | Asks when detection goes on without a tower (Tab.cpp:2736) and when the tower goes off under it (Tab.cpp:2686-2710). | The settings editor asks the same two questions (SettingGuards.kt:74, SettingsEditor.kt:262). Yes sets the value, Cancel leaves it. A pinned row opens the editor there. | 1ad66f83 |
| d2. Tower preview needs two filaments | Drawn with one filament while clumping detection is on (GLCanvas3D.cpp:4356-4366); `Print::has_wipe_tower` prints it (Print.cpp:5659) when the printer has a probe area. | `tower_box` accepts one used filament then (OrcaScene.cpp:285-290), and `tower_boxes` no longer needs two slots. The Prime tower row in the panel shows for it. | 1ad66f83 |

## 3. Notes
- a: a port of the engine's scoring (Python, not the engine) says which shape shows it: a 20 mm deep bar with the cross-section
  (0,0) (10,0) (30,20) (20,20) mm. Before: stands on a cross-section face, 20 mm tall. Now, threshold angle 30: lies on a slanted
  side, about 7.1 mm tall. With 60 it stands again. Most simple shapes give the same pose either way.
- a: threshold angle 0 ("automatic") counts no face as an overhang, as on the desktop. Not copied: the desktop also turns the object
  about Z towards the part fan on printers with `auxiliary_fan` and a `fan_direction` (OrientJob.cpp:313-329).
- b, no stale slice: ids and mesh pointers survive a snapshot (Model.cpp:112, :1378), and any mesh edit makes a new pointer. Everything
  else (places, settings, layer ranges, height G-code, tower, plate type) is compared in the scene, by plate. Settings and the
  printer are not part of an undo step; changing them drops results as before.
- b still drops all plates, on purpose: a step that takes a plate away, one that changes the paint mesh (also a move of a painted
  object, as the move itself does), leaving a calibration, a step while sculpting or mesh editing, and the shape builder's
  double step.
- c: 100 mm at 99.5 % prints 0.5 mm taller than arrange thinks, so a part just under a rod or lid limit can still be placed too
  close by object; slicing then reports it. Doing better than the desktop is a decision.
- d1: `Print::validate` already warned after slicing (Print.cpp:2670), and the app shows that. New is the question at the
  setting. Not asked: a reset of the tower option to a preset with it off, and MCP `settings_edit`.
- d2 also changes a slice: with one filament the tower's place was the preset's, unchecked; now it is the shown one, off the objects
  and the probe area, or the "no free spot" error. Every scene edit with one filament now builds the full config once, as
  with two; the time was not measured.
- Found, not fixed: smooth timelapse also prints a tower with one filament, and the preview does not show that one either (same line).

## 4. Device checks (untested)
1. a: that bar as an STL, `object_auto_orient` over MCP: 7.1 mm tall at threshold 30, 20 mm at 60; an object setting of 60 wins over 30.
2. b: objects on plates 1-3, slice all, move one on plate 1, slice it, Undo: plates 2 and 3 keep their slices, 1 loses its own. Redo:
   the same.
3. b: same with a brim ear, painted layer heights and a hollow on plate 1. Undo each: plate 1 loses its slice. An object with copies on
   plates 1 and 2: both.
4. d: H2D, one filament, prime tower off, turn on clumping detection: the question. Cancel leaves the switch off. With both on: a tower
   on the plate, off the hatched strip; slice: the tower in the G-code is where the plate showed it. Turn the tower off: the question.
5. d: A1 or any printer without a probe area, one filament, detection on: no tower.
