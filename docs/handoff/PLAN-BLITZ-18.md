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
- [x] DEV sonnet/medium: WSA hidden display, r636: checks still open from blitz 17 (list in the prompt). Output NOTES-b18-dev.md.

## Run log
Start usage 5h 60 %, weekly 69 %; the window resets 07:40.
- 05:44 launched NET a1d541081b30e0d45, SESSION a6616f9d0bf89aec2, SHAPE abac9e34153785638, NATIVE a0625139fdd96060d, SMALL a413e7e13b87c2baf (report by 06:20). Restore fix 6137a03d on the work branch: compile + unit tests green, needs the next build on a device.
- 05:50 WSA back on with r636; DEV launched. SHIELD restored to its state before the tests; it is only an extra test device.
- In-session printer change A1 -> A1 mini -> A1 on r636: PASS (objects recentre, tower returns to the same G-code box).
Wave 2: integrate, compile + all unit tests, REV opus/high on the combined diff, push, CI, install WSA + phone, recheck, merge if clean. A one-shot at 07:44 restarts the loop after the reset.
- 05:52 NATIVE done and picked: relayout on an empty scene, PlateData freed on errors, 3MF import leak (syntax-checked, needs CI). ObnBridge cancel flag: not reachable today, unchanged.
- 05:56 SESSION (6 commits) and SMALL (5 commits) reviewed and picked, plus a021c9fe (monitor call that SMALL could not edit). Combined compile and full tests still to run. SHAPE: 3 commits reviewed, not picked yet, more work open in its worktree. NET, DEV running. Review of the combined diff once NET and SHAPE are in.
  Device checks to add: Undo after Align (outside and in a focus room); leave Reshape by key with the finger down; share a 3MF with "Don't keep activities" on; flushing dialog after adding a filament; Height range From above To.
- 05:59 SHAPE done (4 commits) and picked. Open question for the user: a group's position axis that follows a slider stays put, so its children can shift when another slider makes one taller (GroupPickTest locks this in).
- 06:05 NET done (7 commits) and picked; upload cancel wired into the Preview panel. CI for 909b2e90 (native fixes) green.
- 06:10 519e1824: compile + 1016 unit tests green, pushed, CI started. REV (opus/high, 6137a03d..HEAD) waits for the reset at 07:40.
- 06:16 DEV done on WSA r636 (NOTES-b18-dev.md): 10 of 11 checks PASS, one minor FAIL (empty plate left after undo, backlog). Arrow keys nudging the selection while Details is open is the desktop's behaviour, kept. WSA is free.
- 06:29 r638 green, installed on WSA, phone and SHIELD. Smoke + new-fix checks on WSA next; phone screen is on, so no checks there.
- 06:32 r638 smoke on WSA 8/8 PASS (110 s), no crash. After the reset (07:44): REV opus/high on 6137a03d..HEAD (read-only, NOTES-b18-rev.md) and in parallel a DEV sonnet/medium on WSA r638 with the backlog list "Blitz 17/18 leftovers", first bullet; then fixes, PR, merge if clean.

## Wave 2 (07:46, after the reset: 5h 0 %, weekly 73 %; next one-shot 12:44)
- [x] REV opus/high, read-only, ab6bbf3fc9dc7d160: 6137a03d..ab041a5d. Output NOTES-b18-rev.md.
- [x] DEV sonnet/medium, a24fdb98b7323ceca, owns WSA: checks of the new fixes on r638. Output NOTES-b18-dev2.md.
- [x] LEFT opus/medium, af0b383d7489cf7a6, worktree/branch b18-LEFT: empty plate after undo, Align in a focus room as one undo step, missing replies in sendControl / answerAlert, writeSecret errors, policy links.
- Then: fix findings, compile + all tests, push, CI, install, PR, merge if clean.
- 07:58 REV first pass: nothing blocks a merge, two low findings (shared file opened twice after a process kill; the "already printing" guard is empty on a fresh Bambu LAN host). Same agent now reads the four net files in full and fixes both findings in worktree/branch b18-REVFIX.
- 08:08 LEFT done, diff read in full, 4 commits picked: failed sign-in save, unconfirmed printer controls, empty plate after undo, policy links. Align in a focus room is not reachable (a room holds one copy): backlog line can go. To check on a device: undo/redo of "Place on plate", policy link and e-mail sign-in page.
- 08:15 REV done: both findings fixed on b18-REVFIX, diff read in full, picked (one conflict in BambuCommands.kt, both sides kept). Own fix: files of the same name in one import no longer overwrite each other. Next: compile + all tests on the combined tip.
- 08:17 1032 unit tests pass on 46acfa46, pushed, CI r639 (cancelled at 08:22 for the fix below).
- 08:20 DEV done on r638 (NOTES-b18-dev2.md): 8 checks PASS, 1 FAIL: a group Scale outside its limits crashed the app (a plain "%" in a text without arguments). Fixed in `Store.str`. Not run: Cancel on a running upload with a fake printer, "Don't keep activities".
- 08:42 r640 (953fba60) green, installed on all three devices, smoke on WSA 8/8 (101 s; smoke.sh now answers the "Discard unsaved changes?" question). The DEV agent rechecks the last five fixes on r640. If they pass: PR and merge.
- 08:58 DEV recheck on r640: all five PASS (group Scale limit, undo / redo of "Place on plate", same file name twice, large share after a process end, upload Cancel against a fake Moonraker). 1032 unit tests pass on 953fba60. PR #104.
- 09:20 PR #104 merged as 0617982f, all checks passed.

## Wave 3
- [x] DEV3 sonnet/medium, a0c15ac1ceb45f522, 09:06, owns WSA (r640): the never-run checks of blitz 17 and 18. Output NOTES-b18-dev3.md.
- 09:42 DEV3 done on r640 (NOTES-b18-dev3.md): 10 of 10 checks PASS. One finding fixed: Repair mesh with nothing to repair says so and adds no undo step (needs the next build). Nothing larger is left that needs neither a decision nor a real printer.
- 10:20 r642 green, installed on all three devices, smoke on WSA 8/8 (90 s). Repair checked there: a clean cube shows "Nothing to repair" and adds no undo step; a cube with 24 unshared points is repaired with one undo step. The fix waits on the work branch for the next merge. Blitz 18 closed.
