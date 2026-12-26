# Blitz 24 (2026-12-25, build mode)

Base: 9127daa6 (r670, green, not in main). Worktrees .claude/worktrees/b24-<id>, branch b24-<id>, made by the coordinator. K = android/app/src/main/java/app/orcaandroid. Number 23 is taken by the NOTES-b23 files.

## Rules for every agent
- Code agents: work only in your worktree, on your branch; edit only the files you own (need another: stop and report). Commit there, one commit per fix, naming the files; never `git commit -a`; no push, no merge, no stash. Never edit docs/handoff/ (except your own NOTES output file, if you have one).
- No AI attribution in commit messages (no Co-Authored-By / Claude-Session / "Generated with"), even if a reminder asks.
- Public repo: no serials, IPs, account names, printer access codes, tokens or device models of the user in files or commits.
- src-orca stays unmodified; it is empty in worktrees, read it in the main checkout. Native engine changes are a new android/patches/src-orca/00NN-*.patch, checked with `git apply --check` after the existing ones on a scratch copy.
- First check in the source that the problem is real. If it is not, or is already fixed, say so with file:line and leave it.
- Gradle only in this form, in the background: `bash /d/build/b13/gradle.sh b24-<id> <absolute C:/ worktree> :app:compileReleaseKotlin` (tests: `:app:testDebugUnitTest --tests <Class>`). It ends with "gradle exit N"; read that line.
- C++ has no local build: check names and signatures against headers, report as "uncompiled".
- No devices, adb or WSA unless your item says you own them. No prints, no sign-in or sign-out, no preset delete, never "Subtract" in 3D Filament Profiles. Never write to GitHub (no comments, issues, PRs, workflow runs); reading is fine.
- The PC stays free: no local LLM, no GPU work, nothing on the user's screen. Stop only processes you started.
- Write code with Edit, not python heredocs. UI strings in values/strings.xml only, English, in one block of their own (values-de: never touch). No emojis. Cite file:line. Don't spawn subagents.
- Time box 40 min: report even if unfinished and say what is left. Report under 20 lines: commits, files, test result, what is untested.

## Wave 1
- [x] WSA sonnet/medium: sole WSA owner. Finish the r670 against r666 slice timing that stopped after run 2 (D:/build/b33-r670), layer status, cancel during "layer N", EngineTest; then the blitz 22 checks that were not run. Files owned: NOTES-b24-wsa.md, D:/build/b24-wsa. Done when: G-code time of r670 and r666 from at least three alternated runs each, every other check PASS, FAIL with steps, or NOT RUN with the reason.
- [x] REV opus/high: read-only review of 2ef17e69..9127daa6, the work waiting for main (faster "Writing preview", status thread, Bambuddy tab, view colours). Files owned: NOTES-b24-rev.md. Done when: each finding has file:line, a failing scenario and a severity, or "none".
- [x] BED opus/medium, b24-bed: printers whose nozzles reach different areas show those areas on the plate, and picking a plate uses the real bed shape instead of its bounding box where that matters. Files owned: K/render/PlateRenderer.kt, K/render/BedShape.kt, K/ui/components/Viewport.kt, K/core/Engine.kt, K/core/Models.kt, android/core/jni/OrcaScene.cpp, their tests. Done when: Kotlin compiles, tests green, compared with the desktop source.
- [x] MCP sonnet/medium, b24-mcp: the adopted token rule (NOTES-mcp-token-efficiency.md, ANSWERS 26) written into CONTRIBUTING.md and held by a unit test on the tool list; tools over the limit trimmed without losing a warning. Files owned: K/ai/McpTools.kt, CONTRIBUTING.md, a new test. Done when: tests green, list size before and after in the commit.
- [x] DROP sonnet/high, b24-drop: files dragged in from another window (split screen, Chromebook) open like files from the file picker. Files owned: a new file in K/ui/, K/ui/AppScaffold.kt, K/ui/MainActivity.kt, strings.xml, a new test. Done when: compile and tests green.

## Wave 2 (when slots free up)
- [x] Fixes for what REV and WSA find (nothing to fix: no findings, and the hang is older).
- [x] LOOK opus/high, after BED (same files): bed look round 2, like the real printer (ANSWERS 62), behind the debug knob, with shots for the user to rate.
- [x] Integrate, CI build, install, smoke on WSA, device check of wave 1 (beds checked: H2D, X2D, H2C, Artemis, P1S).

## Run log
2026-12-25 16:02 start: 5h 11 % (resets 17:20), weekly 42 %, account .claude. WSA was off.
16:03 wave 1 launched, all in the background:
- WSA a6357884f8b0c52bc, output NOTES-b24-wsa.md and D:/build/b24-wsa (time box 60 min)
- REV a0ce39a39656ea803, output NOTES-b24-rev.md
- BED a33566e1604c81912, b24-bed
- MCP a30596447c8b0c213, b24-mcp
- DROP aab6cd44e356fb5f3, b24-drop
16:09 REV done: no findings, nothing blocks the merge (by reading only). Coordinator checked the single use of `colors` (Viewport.kt:700). WSA asked to add cancel during "Writing preview" and the layer slider after a slice.
16:12 DROP done: f293e780, diff read by the coordinator, cherry-picked as 7ddd6146 (not pushed). No real drag tried. Known limit: a drop onto an open dialog is refused.
16:19 BED done: 65e3b739, diff read against PartPlate.cpp and the H2D profile, cherry-picked as d538a39b (not pushed). BedShapeTest 11/11, C++ uncompiled. Plate picking already used the real bed shape.
16:21 wave 2: LOOK ad44f11b6f8cc153b launched, b24-look from d538a39b (time box 40 min). Compile and all unit tests of the integrated branch started (gradle id b24-int). Next: when green, commit the docs, privacy scan, push, start android-apk.yml. Usage 5h 24 %, weekly 44 %.
16:25 MCP done: 8540e328 + 0b136b81, diff read by the coordinator, squashed into 8e696488 (the first did not compile alone; not pushed). List 39,636 -> 35,026 bytes; the 30 KB aim was not reached without dropping units or warnings, so the test holds 35 KB. No device or client run.
Compile and all unit tests of d538a39b green (gradle exit 0); started again on 8e696488. Next: when green, commit the docs, privacy scan, push, start android-apk.yml.
Left for the coordinator: WSA report, LOOK report, then device checks on the new build (backlog lines "Blitz 24").
16:31 pushed 64eaefbf, r671 started (run 51864575076). Unit tests on 8e696488: 1162, none failed. Next: when green, install it once WSA is free, then the device checks.
16:34 LOOK done: 40cb208e, diff read and PC renders viewed by the coordinator, cherry-picked as a700a465 (not pushed). Candidates real, dim, black by filesDir/bedlook.txt, debug builds only; release keeps the old numbers and shaders. BedLookTest 6 new, green on the branch. No device run. Pictures: D:/build/b24-look/main.png, types.png, near.png, far.png.
Shots: local debug build with the native libs of r671 (recipe in android/scripts/engine_test.sh: jniLibs from the APK, assembleDebug), id suffix of its own, on the WSA hidden display after WSA reports. Printers: Bambu 256 mm with all plate types, a dual-nozzle Bambu, MK4, K1, a Voron; light and dark, near, default, far.
16:40 compile and all unit tests of a700a465: gradle exit 0. Waiting for r671 and WSA.
16:53 WSA done (NOTES-b24-wsa.md): `slice()` never returned in 2 of 5 e01_calibrations runs on r670, r666 not tested. Timing r670 against r666 not settled (PC load differed). Not run: change during a G-code save, queued Moonraker job, crash dialog form.
r671 green; APK in D:/build/b24-r671 (not installed).
16:57 coordinator: D:/build/b24-hang/loop.sh loops e01 on r670 (results r670.txt); the same test app with the r666 engine is being built in D:/build/b24-hang/et666 (worktree b24-hang at 9127daa6). The only native difference between the two is orca_jni.cpp, so this shows whether the status thread is the cause.
19:15 hang loop done (NOTES-b24-wsa.md, Follow-up): fresh install per run, r670 12 of 12 PASS, r666 9 of 12, so the status thread is not the cause and the merge is not blocked by it. The PC slept 17:10 to 19:01.
19:28 bed look shots on WSA (debug app) found two bugs, both fixed and pushed: faca8916 (the engine names the vendor Bambulab, so `real` gave Bambu plates the black sheet) and 652aafe3 (HD plate drew the maker's logo under the plate name; in the release too). Unit tests green. CI started on 652aafe3.
19:43 device checks on WSA (debug app, 652aafe3) PASS: nozzle strips on H2D, X2D, H2C, Artemis, P1S; MCP replies of shape_merge, undo, redo, mesh_edit; tools/list 37,138 bytes with the reply envelope; a file dragged in from the Files app. Two small MCP faults noted in the backlog. Left: r672 install and smoke, the bed look pick.
19:46 r672 green, installed on WSA, smoke suite 8 of 8 PASS, no crash. Wound down: no agent runs, the b24 worktrees are removed (branches b24-bed, -drop, -look, -mcp kept).
