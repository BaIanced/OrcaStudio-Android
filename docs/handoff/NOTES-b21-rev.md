# Review of blitz 19 and 20 (2026-12-24)

Range 953fba60..e3d4310f, by reading only: nothing was built or run on a device. Verdict: **no way found to keep an outdated G-code, and no bug that needs a fix before other work.** Two small races, both in narrow windows.

## Findings
1. **Minor, older than this range: a .gcode.3mf can describe other filaments than its G-code.** `FileController.exportGcode3mf` fixes the plate and the G-code first, then copies the G-code (seconds for a large one) and runs the plugins, and only then calls the engine. `OrcaProject.cpp` `export_gcode_3mf` takes filament type, colour and id, printer model, plate type and thumbnail from the live selection and scene at that moment. A filament changed during the copy of a send gives the old G-code with the new filament's data, which the tray question then uses. Fix idea: keep config and thumbnail with the slice (`m_slice_info` holds the rest already).
2. **Plausible, very narrow: two windows can share the session's temp file.** `sessionLock` belongs to one `FileController`. The closed window's save runs on in the app scope, and a window opened again has its own lock but the same `session.tmpProject`. If the new window saves between the old one's `engine.saveProject` and `session.commit`, the old one commits a file that is still being written. `adoptOpenProject` can also read the info file of the save before (name, plate, unsaved mark). Fix idea: one lock for the process.

## Read and found clean
- **Kept slices** (`Store.forScene`, `onlyVisibleChanges`, `printOn`): results stay only for edits that pass `commits`; everything else drops them all. Every such edit was followed into the engine: one commit each, `alignSelected` one per move. What they change is in the scene JSON, at full double precision there. Mesh, paint, sculpt, height profile, undo and redo pass no count, so they drop everything. Files are per plate, and a slice drops its plate's result before writing.
- **Settings**: printer, process, filament, override, default plate type and mixed temperature changes clear the results outside the scene path.
- **Patches 0011-0014**: no reader of the removed move fields or of `lines_ends` is left in our engine code; 32-bit line ids match `MoveVertex::gcode_id`.
- **Cancel and memory**: `Print::clear()` keeps the statistics and the support flag that are read after it. A cancel before, during and after `process()` is seen.
- **Sends**: `upload.gcode(.3mf)` has one writer at a time (the Running guard; the history copy is made before Done). A cancel while the file is written or the trays are read ends the send.
- **Session**: a failed or cancelled restore cannot be overwritten by an empty plate.

## Not read
ui/device/*, PreviewPanel, PrepareOverlay, Viewport, Notices, the account sections and new-window links, ScadEditor, MeshReport, and the new tests.
