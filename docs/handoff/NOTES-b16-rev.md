# Blitz 16 REV: review of 6902d21e..d9cfc628 (android)

Read-only review by reading code. Nothing was built, run or tested on a device; the tests in the diff were not reviewed.
Line numbers are at d9cfc628. K = android/app/src/main/java/app/orcaandroid.

**Nothing needs an urgent fix on main.** Finding 1 is a small regression worth fixing in the next batch.

## Findings

### 1. Medium-low: New project keeps a mixed filament but silently turns its sublayers off
- Where: `K/ui/FileController.kt:526` (`overrides = emptyMap()`, filaments keep only `Mix.KEYS`); the switch is written as a PRINT override at `K/ui/PresetController.kt:257`.
- Scenario: make a mixed filament with sublayers on, choose New project, add a model that uses that slot, slice. The slot is still a mix, but `enable_mixed_color_sublayer` is back at the preset value (default off, `PrintConfig.cpp:8487`). The engine then alternates whole layers instead of sublayers (`GCode/ToolOrdering.cpp:2326`, `PrintConfig.cpp:3753`). The only warning, `Print.cpp:2447`, is for gradient mixes, so an ordinary mix gets none. Before this diff the switch survived.
- Fix: while any slot is still mixed, keep `enable_mixed_color_sublayer` in the PRINT overrides in `newProject()`.
- Confidence: high on the code path; the printed effect was not tested. A printer switch (`selectPrinterNow`) drops it the same way; that is older code.

### 2. Low: the MCP "new project" question does not mention setting edits
- Where: `K/ai/McpTools.kt:728-729`.
- Scenario: the user has unsaved preset edits. The AI question names only the object count ("0 objects" on an empty plate). Allow now also drops those edits, which it did not do before the diff.
- Fix: add "and your unsaved setting changes" when `projectDirty` is set or overrides exist.
- Confidence: high.

### 3. Low, mostly older code: "Try again" for a bad session does not hold imports
- Where: `K/ui/FileController.kt:486-498` (no `imports.hold`).
- Scenario: a file is shared into the app while the kept session reloads. The import can run during the restore, so the shown scene may miss the new model until the next refresh, or a project replaces the model being restored. The window is only the reload time.
- Fix: run the body in `imports.hold`, with the empty-plate check inside it.
- Confidence: medium-low; the overlap was not reproduced.

### Observation, not a bug
Picking a preset or filament, or syncing the AMS, on an empty plate marks the project dirty, so the next open asks to discard. The code comments suggest this is intended.

## Checked, no bug found
- ImportGate: the hold is released in `finally`; no path re-enters the gate from inside a hold; no deadlock seen.
- Startup: shared files wait until the session restore has finished.
- Rotation does not recreate the activity (manifest `configChanges`); a second open or New project while a question is up is refused.
- New project does not touch saved user presets.
- projectDirty: not set by startup, project load or a printer switch; restore takes it from the saved session.
- HttpHosts: caps are 16 MB (success), 64 KB (error text), 10 MB (snapshot). Only upload endpoints were found, no large file-list download.
- ImportUnits: the offer is ignored if the object's name, triangle count or size changed or a focus room is open; repeat presses do nothing; rotation and mirror are kept; it folds into one Undo.
- By-object skirt room (`OrcaScene.cpp:405`) follows `Print.cpp:6089`. One difference: it takes the widest nozzle for the flow width instead of the support filament's nozzle.
- Lone part filament on save (`OrcaScene.cpp:783`) matches the loader's rule in `bbs_3mf.cpp` and keeps the effective filament.
- FBX size refusal, GLB stray bytes and the dialog changes.

## Recommended next step
Fix 1 and 2 together (two small edits), with a unit test that New project keeps the sublayer switch while a slot is mixed. Take 3 when FileController is next open.
