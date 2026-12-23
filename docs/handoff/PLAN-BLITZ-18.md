# Blitz 18 (build mode, /loop, 2026-12-23 05:50)

Base: the work branch at launch (blitz 17 + the session restore fix). Worktrees .claude/worktrees/b18-<id>, branch b18-<id>. K = android/app/src/main/java/app/orcaandroid.
Rules for every agent: `PLAN-BLITZ-15.md` "Rules for every agent", with two changes: WSA is allowed again, but only the agent that owns it (DEV) touches it; the time box is 35 min. One commit per fix, a unit test where the JVM can reach it. First check in the source that a listed problem is real; if it is not, or is already fixed, say so with file:line and leave it.
Not in scope: rename, store texts, anything listed under "Needs a user decision" in HANDOFF-BACKLOG.md.

## Wave 1
- [ ] NET opus/high: a signed Bambu command without a reply in 5 s counts as success; two signed Bambu hosts share one session; up to 5 s wait per print on a model without tray data; a full report under 20 fields is refused; Moonraker on 7125 not found when port 80 drops packets silently; Duet cancel gives up after 30 s; FtpsClient leaves its socket open after a failed login; a running upload can't be cancelled. Files: K/net/*, K/ui/device/*, tests.
- [ ] SESSION opus/high: the session is saved while the filament question is open; Save project clears the unsaved mark of edits made during the save; align copies makes several undo steps; a sculpt stroke is not ended on a tool change; a shared file is lost when the activity is recreated; opening a project never mentions unsaved changes; a kill during the session swap mixes files; restoring a backup keeps presets that are not in it (report only, no deletes). Files: K/ui/*.kt top level except ScadController, ShapeController; K/core/*; tests.
- [ ] SHAPE opus/medium: shape builder state lost on rotation; an open sketch lost when Android kills the app; fast typing in the Customizer drops input; a group Scale typo under 10000 % is accepted (10150 becomes 10000); group axis. Files: K/scad/*, K/ui/scad/*, K/ui/ScadController.kt, K/ui/ShapeController.kt, tests.
- [ ] NATIVE opus/high: `select_printer_locked` skips the relayout on an empty scene; ObnBridge print() resets the cancel flag; PlateData leak; then a bug hunt in the files the last hunt did not read (OrcaPlugins, ObnBridge, rest of OrcaEngine, MeshEdit, MeshDeform, MeshSculpt). Files: android/core/jni/*. Uncompiled locally, CI compiles.
- [ ] SMALL sonnet/medium: MCP: `footprint()` measures from the plate origin, no JSON-RPC batch, the session set never shrinks. Print monitor: "Show in notifications" with no print running keeps the notification 5 min; restarted by Android after the print ended it reports no result. Updates: a release without SHA256SUMS.txt; the daily check stops if the clock was ahead. Prepare/Preview: LayerSliders toInt, flush dialog zeros, Height range From >= To. Files: K/ai/*, K/service/*, K/update/*, K/ui/prepare/*, K/ui/preview/*, tests.
- [ ] DEV sonnet/medium: WSA hidden display, r636: checks still open from blitz 17 (list in the prompt). Output NOTES-b18-dev.md.

## Run log
Start usage 5h 60 %, weekly 69 %; the window resets 07:40.
