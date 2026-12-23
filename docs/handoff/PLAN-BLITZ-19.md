# Blitz 19 (build mode, /loop, 2026-12-23 13:10)

Base: the work branch at launch (r642 + notes). Worktrees .claude/worktrees/b19-<id>, branch b19-<id>. K = android/app/src/main/java/app/orcaandroid.
Rules for every agent: `PLAN-BLITZ-15.md` "Rules for every agent", with these changes: only DEV touches WSA; nobody touches the phone or the SHIELD; time box 35 min. One commit per fix, a unit test where the JVM can reach it. First check in the source that a listed problem is real; if it is not, or is already fixed, say so with file:line and leave it. Gradle only through `bash /d/build/b13/gradle.sh b19-<id> <absolute C:/ worktree> :app:compileReleaseKotlin` (or `:app:testDebugUnitTest`).
Not in scope: anything under "Needs a user decision" in HANDOFF-BACKLOG.md, store texts.

## Wave 1
- [x] PARK sonnet/medium: land the parked blitz 17 work: the reader fuzz tests (uncommitted in worktree b17-CORE, read-only there) and commit d34e903e of b17-CAMX (camera address from the Bambu report, RTSP tests). Files: K/net/BambuReport.kt, K/core/*Reader*.kt, tests. Done when: ported, any reader bug the fuzz finds is fixed, tests green. Result: already on the branch (0265517e, 753ddcfa), nothing to port.
- [x] MEM opus/high: low-memory end at ~15 GB (Slice all on two huge plates; a 180 mm cube at 0.1 mm with 40 % gyroid). Find what is kept that need not be (results of other plates, G-code preview data, copies between engine and Kotlin). Files: android/core/jni/*, K/core/Engine.kt, K/render/* preview buffers. Done when: the memory owners are listed with file:line and the safe savings are committed.
- [x] SMALL sonnet/medium: new-window links on the Bambu sign-in page (OrcaCloudSection.kt has the fix to reuse); `scrollingFocus` where the backlog lists it as unchecked; an open session after a backup restore. Files: K/ui/* except K/ui/preview. Done when: each is fixed or shown not to be a problem.
- [x] DEV sonnet/medium: WSA hidden display, r642: the open device checks in the backlog that need no sign-in, print, phone or TV. Output NOTES-b19-dev.md.

## Wave 2 (14:45, base 0b98e383)
Two bugs turned up in one afternoon of device testing in places no hunt had covered: what the app does while something long runs. Hence:
- [x] FLOW opus/high (hunt): long operations against everything else the user can do meanwhile (slice, Slice all, background slice, import, export, arrange, G-code view; cancel, plate switch / delete / add, undo, settings and printer change, tab change, a second tap, the app in the background). Files: K/ui/{SliceController,FileController,SceneController,PresetController,AppViewModel,AppState,Store}.kt, K/ui/preview/*, K/service/*, tests. Done when: each finding is traced to file:line, the real ones are fixed with a test where the JVM reaches it, compile + tests green.
- [x] DEVUI opus/high (hunt): the Device screen and shared UI parts, never hunted: K/ui/device/*, K/ui/DeviceController.kt, K/ui/PrintSteps.kt, K/ui/components/*, tests. Print job dialogs, stale state after a printer switch or a lost connection, buttons live while a command runs, wrong units or slots, gestures and scrubber limits. Done when: as FLOW.

## Run log
Start usage 5h 1 %, weekly 78 %; the window resets about 18:00.
13:10 launched PARK, MEM, SMALL (worktree and branch b19-<id>) and DEV (WSA, NOTES-b19-dev.md).
13:20 PARK done: both pieces were already merged; its tests pass (146). Worktrees b17-CORE, b17-CAMX and b19-PARK removed.
13:25 SMALL done, on the work branch: new-window links on the Bambu sign-in page, D-pad in the code console, a restore note. Focus scroll was already in the other listed panels; ShapeBuilder left alone (its arrow keys move shapes).
13:40 MEM done, on the work branch, needs CI and a device check. The peak is the G-code export of one plate, not plates piling up. Estimates for the 180 mm cube (121-140 M infill moves): GCodeProcessorResult::moves 96 B each = 11.7 GB and more while the vector grows; toolpath points 2.9 GB; g1_times_cache 1.5 GB per time mode; lines_ends 1 GB; GL preview buffers 60 B per move, up to 7.3 GB. Saved: the Print is cleared before the preview files are written, freed heap goes back to the system before the export and after each plate. The cube itself still needs about 16 GB; only a smaller or streamed `moves` (src-orca patch) would change that. A preview file over 2 GB now gives a message, it could not be mapped before.
14:15 DEV done: 7 checks pass (NOTES-b19-dev.md), one real bug: arrows a focused panel did not use moved the selected objects. Fixed in 7aaaf5e9, passes on WSA r644 (panel: object stays; 3D view: 10 mm steps).
14:15 WSA r643: smoke 8/8. The 120 mm cube (1499 layers, 416 MB of G-code) that crashed r642 finishes in 243 s without a crash: about 9.5 GB at the peak, 5.4 GB during the export, 0.55 GB after.
14:15 found while testing: a slice restarted by a settings change was invisible in Preview; it now shows progress and Cancel there (r645).
14:40 WSA r645: smoke 8/8; Preview shows progress and Cancel during a slice. Found there: a cancelled slice started again in the background at once. Fixed in 0b98e383 (r646, device check open).
14:45 launched FLOW and DEVUI (worktree and branch b19-<id>).
14:55 WSA r646: smoke 8/8 before the checks; Cancel in Preview and Prepare stays cancelled, a setting change slices again, preview draws.
15:00 FLOW done (10 fixes) and DEVUI done (8 fixes), reviewed and on the work branch; combined compile and unit tests pass. Device checks open: Slice all + Cancel, Slice all during a slice, plate delete with Preview open, window closed and reopened. Need a real send or print: G-code save during a send, reopened window during a print, all DEVUI checks.
15:05 pushed, CI run 51448217866 (r647). Wave 3, the leftovers of both hunts, same agents and worktrees, base 2a6eedca: DEVUI (one missed poll empties the Bambu panel; connection dialog keeps the old address), FLOW (unsaved setting edits lost with a reopened window; Share and Save use one file).
15:25 wave 3 done, reviewed, on the work branch with two small follow-ups (Share race, access code of the previous printer); combined compile and unit tests pass. r647 cancelled in favour of a build with everything (r648).
