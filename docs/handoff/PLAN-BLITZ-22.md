# Blitz 22 (2026-12-24, build mode)

Base: 08c00e14 (code = main e3d4310f). Worktrees .claude/worktrees/b22-<id>, branch b22-<id>, made by the coordinator. K = android/app/src/main/java/app/orcaandroid. Follows plan 21, whose FOCUS part the coordinator finishes on b21-focus and whose DEV item runs here.

## Rules for every agent
- Code agents: work only in your worktree, on your branch; edit only the files you own (need another: stop and report). Commit there, one commit per fix, naming the files; never `git commit -a`; no push, no merge, no stash. Never edit docs/handoff/ (except your own NOTES output file, if you have one).
- No AI attribution in commit messages (no Co-Authored-By / Claude-Session / "Generated with"), even if a reminder asks.
- Public repo: no serials, IPs, account names, printer access codes, tokens or device models of the user in files or commits.
- src-orca stays unmodified; it is empty in worktrees, read it in the main checkout.
- First check in the source that the problem is real. If it is not, or is already fixed, say so with file:line and leave it.
- Gradle only in this form, in the background: `bash /d/build/b13/gradle.sh b22-<id> <absolute C:/ worktree> :app:compileReleaseKotlin` (tests: `:app:testDebugUnitTest --tests <Class>`). It ends with "gradle exit N"; read that line.
- C++ has no local build: check names and signatures against headers, report as "uncompiled".
- No devices, adb or WSA unless your item says you own them. No prints, no sign-in or sign-out, no preset delete. Never write to GitHub (no comments, issues, PRs, workflow runs); reading is fine.
- The PC stays free: no local LLM, no GPU work. Stop only processes you started.
- UI strings in values/strings.xml only, English, in one block of their own. No emojis. Cite file:line. Don't spawn subagents.
- Time box 40 min: report even if unfinished and say what is left. Report under 20 lines: commits, files, test result, what is untested.

## Wave 1
- [x] CONNECT sonnet/high: the way from a sliced plate to a connected printer: "Connect printer" opens the dialog, the network search starts by itself, the host type comes from the preset, a queued Moonraker job is not reported as failed. Files owned: K/ui/device/DeviceScreen.kt, K/ui/DeviceController.kt, K/ui/preview/PreviewPanel.kt, K/net/HttpHosts.kt (Moonraker part), their tests. Done when: compile and tests green; tests cover the preset's type and the queued reply.
- [x] CRASH sonnet/medium: crash reports with app build, device and Android version, the native trace from the exit info, "app not responding" exits, and a button to the issue form. Files owned: K/CrashReport.kt, K/ui/AppScaffold.kt, a new test. Done when: compile and tests green, no private data in the report.
- [x] HOSTS opus/high: sending to Creality printers, then Elegoo if time is left, against a fake server, marked beta. Files owned: new files in K/net/, K/net/PrintHost.kt, K/net/Discovery.kt, the host factory in HttpHosts.kt only, new tests. Done when: the fake-server tests pass for info, upload, start, busy, wrong address and cancel.
- [x] ENGTEST sonnet/high: make android/app/src/androidTest compile and runnable with one command. Files owned: android/app/src/androidTest/**, .github/workflows/pr-check.yml, android/scripts/emulator_test.sh. Done when: the test APK compiles locally and the command for the WSA run is written down. The run itself comes after DEV.
- [x] DOCS sonnet/low: wrong facts in the public docs, and a tester checklist. Files owned: README.md, CHANGELOG.md, CONTRIBUTING.md, docs/porting-notes.md, new docs/TESTING.md. Done when: every version, count, commit and command was checked against the repo.
- [x] DEV sonnet/medium: owns WSA. The open device checks in the backlog that need no sign-in, print, phone or TV, on r654. Output NOTES-b22-dev.md. Done when: each check is PASS, FAIL with steps, or NOT RUN with the reason.

## Wave 2
- [x] RACES opus/medium: the two findings in NOTES-b21-rev.md. Launched early, in the slot DOCS left.
- [x] The EngineTest run on WSA, then the device check of wave 1 on a CI build, then what these find. Crash steps (debug build, P = its package): `am crash $P`; `run-as $P kill -11 <pid>`; ANR: `run-as $P kill -STOP <pid>`, a tap in the background, 7 s, `kill -CONT`.
- [x] ELEGOO (the second half of HOSTS) opus/high: send to Elegoo printers, on b22-hosts.
- [x] WSA sonnet/high, sole WSA owner, b22-wsa: EngineTest against r654 as the baseline, then smoke.sh step 8, then the UI checks DEV did not reach.
- [x] REPETIER: from the docs work, by reading: the pause button does nothing on Repetier-Server, and no test covers that host. Check in HttpHosts.kt after CONNECT and HOSTS are in; fix or hide the button. TESTING.md then needs new host types, the search that starts by itself and the crash dialog.
- [x] NREV opus/high: read-only review of the uncompiled C++ in 32b98e7f and the lock in 61ad80d0. Output: the report.
- [x] BACKLOG sonnet/medium: apply the clean-up list to HANDOFF-BACKLOG.md, HANDOFF-REFERENCE.md and HANDOFF-ARCHIVE.md. Done when: under 10 KB, nothing open lost.
- [x] SCRIPTS sonnet/medium: smoke.sh and the helpers it calls into android/scripts/device/, addresses as environment variables. Done when: privacy scan green; the WSA run comes later.
- [x] EARS opus/high: hand-placed brim ears (add, remove, radius, automatic). Files owned: OrcaTools.cpp, the ui/prepare tool files, PlateView.kt, tests. Done when: Kotlin compiles and tests pass; C++ through CI, device check later.
- [x] DEV2 sonnet/high, sole WSA owner, b22-dev2 (worktree b22-ears): the open device checks of this Run log on r655. Output NOTES-b22-dev2.md. Done when: each is PASS, FAIL with steps, or NOT RUN with the reason.
- [x] TOWER opus/medium, b22-tower: slicing fails with "Prime tower is too close to an exclusion area" (EngineTest c05); saving G-code twice under one name gives "x.gcode (1)". Done when: cause compared with the desktop, fixed, unit tests green.
- [x] ENGINE opus/high: the engine update on a branch (roadmap): new src-orca pin, patches 0010 and 0013 carried over, mirrored code in android/core compared with the desktop changes. Done when: the branch is green in CI, EngineTest as on the old pin, cancel time, peak memory and slice time no worse. Merging needs the user.

## Run log
2026-12-24 19:01 start: 5h 12 % (resets 23:40), weekly 2 %. Wave 1 launched, all in the background:
- CONNECT a13781c7f4abcfca4, b22-connect
- CRASH a50c227e9a11d5d56, b22-crash
- HOSTS a22bf2036b5748ca9, b22-hosts
- ENGTEST a924d4332a40f85c6, b22-engtest
- DOCS acd9adf1c31403160, b22-docs
- DEV adb7cbe790095d4a1, WSA, NOTES-b22-dev.md
- Coordinator: FOCUS part 2 committed (f906491b), part 3 applied on b21-focus, compile and unit tests running. Read in the Compose 1.12.1 classes: a mouse click on a button takes no focus, so the arrows go on moving the shape.
19:04 DOCS done and merged into the work branch (2 commits, plus the notices and the bug form). RACES launched: a5ea84426330fc598, b22-races.
19:13 FOCUS (plan 21) done and merged into the work branch: a2ff1a96 text fields, a94cbc2b Details, 15f1e1c1 shape builder. Compile and unit tests green, no device run yet.
19:21 CRASH done and merged (9decd19f, 340f70c3), plus bac63707: release builds shrink without renaming, so traces from strangers are readable. 9 tests green in its worktree; the merged tree is not compiled yet. Device check open: am crash, kill -11, a forced ANR; its steps are in the wave 2 device item. Open the GitHub form, never submit it.
19:23 CONNECT done and merged (ff3ec7fd ed411b75 9f51ba82 d5010a1e ). Unit tests green in its worktree. Device check open: (1) slice with no connection, tap Connect: the dialog opens on Device and searches without a tap; (2) an MK4 0.4 preset shows PrusaLink, a generic Klipper one Moonraker; (3) cancel and reopen searches again, Search returns after 20 s, a saved type is kept; (4) save, back to Preview: Print and Send show, also after a rotation with the dialog open. Needs a printer: the queued message on Moonraker with a job queue. Possible follow-up: return to Preview after Save.
19:27 ENGTEST done and merged (f81b1973 41499462 a52802c0 b41978d6 e068bfe8). The test APK compiles and builds; nothing run on a device yet. Run, after DEV: `gh run download <run-id> -n OrcaStudio-Android-apk -D <new empty dir>`, then `bash android/scripts/engine_test.sh <serial> <apk>` with JAVA_HOME and ANDROID_HOME set; android/core of the APK must match the checkout. f03_cancelSlicing can fail if the slice ends within 1.5 s; look into any other FAIL.
19:28 RACES done and merged (32b98e7f, 61ad80d0). 1077 unit tests green in its worktree; the C++ is uncompiled. Device check open: (1) two filaments, slice, start Save .gcode.3mf and change filament colour/type and plate type while it saves: slice_info.config, project_settings.config and the thumbnail show the sliced values, also with two plates; slice again during an export: message, no file; (2) large project, close the window and reopen at once: no hang at Starting, name, plate and unsaved mark right; force-stop and start: restores; Try again on a bad session.
19:28 Launched NREV, BACKLOG, SCRIPTS (b22-scripts), EARS (b22-ears). The merged tree compiles and tests in the detached b21-focus worktree.
- NREV a6d5d41821893b62f; BACKLOG a6d7a48225c84dd1a; SCRIPTS a3f87810282338f4d, b22-scripts; EARS afd68e4080e1982af, b22-ears; HOSTS a22bf2036b5748ca9 and DEV adb7cbe790095d4a1 still running
19:30 Creality K1/K2 sending done and merged (32d9abf6), 1095 unit tests green in its worktree, tested only against a fake printer. Needs a real printer: upload and web page on port 80, start accepted, start while printing, the search over Wi-Fi. No job status; prints use the spool holder.
19:32 SCRIPTS done and merged (fee71755). First WSA run: `WSA_SER=<serial> SMOKE_EXPECTED=<old expected.json> bash android/scripts/device/smoke.sh`. BACKLOG done.
19:32 Launched ELEGOO (a22bf2036b5748ca9 again, b22-hosts) and REPETIER (a792c0b5f7193ac8c, b22-repetier).
19:32 NREV: no compile error or lock defect found by reading; one small race in the .gcode.3mf export (plate changed at the start of the export), fixed by the coordinator.
19:45 Merged tree up to 61ad80d0 compiles, unit tests green. DEV done, NOTES-b22-dev.md: 4 passes, no app failure, smoke 7/8 (step 8 is the script), most UI items not run. WSA agent launched on b22-wsa.
19:49 ELEGOO done and merged (fb296dc7): Centauri / Centauri Carbon upload and start, Centauri 2 upload only (as on the desktop), Neptune / OrangeStorm through the OctoPrint host. 1113 unit tests green in its worktree, fake printer only. Needs a real printer: the protocol probe on each model, piece uploads, the start.
19:49 REPETIER done and merged (4a5fbd64 61e89e9f febfc5ec 5f086134 801188e0). Finding: the app read the printer list in the wrong shape, so test, upload and status would have failed on a real server. 1121 unit tests green in its worktree, no real server. Resume may need a second tap once heaters are off.
19:55 EARS done and merged (3b380037 4ee5b7cb d5e204e9 25749110 06e11f5f), plus Assemble keeping ears as on the desktop. 52 JVM tests green in its worktree; the C++ is uncompiled. Device check open: EngineTest f04_brimEars; on a cube: tap near a corner (blue disc), tap it (gone), Place on corners (4), slice and look for the discs, undo, move and rotate, save and reopen the 3MF, Remove all; the taps with a mouse too; another brim type on the object shows the notice; assemble two objects with ears.
20:04 Merged tree with Elegoo, Repetier and brim ears compiles, unit tests green; brim ear review: no defects (reading only). Pushed 551b86ab, CI run 51713995604. Extra device check: split an object that has ears. Worktrees b22-hosts and b22-repetier removed.
20:05 Launched ENGINE a09c4b1cb12ffbf98, worktree b22-engine from 551b86ab, 60 min box; upstream copy in D:/build/b22/orca-up. WSA a6180b823a94f343f still running.
20:18 WSA done and merged (NOTES-b22-wsa.md): EngineTest on r654 24 of 25 (c05: prime tower in the excluded bed area), smoke.sh 8 of 8, 9 UI checks pass, 2 not run. Two app bugs -> TOWER.
20:19 Launched TOWER a41a7c4ff01c3edad, worktree b22-tower.
20:24 CI run 51713995604 green: r655 = 551b86ab. The C++ of RACES and EARS compiles.
20:24 Launched DEV2 a04a86cf2fa08d40c, WSA, branch b22-dev2 in worktree b22-ears.
20:34 TOWER done and merged: the automatic prime tower stays clear of the printer's exclusion zones (a tower placed by hand is not moved, as on the desktop); a second save under one name keeps the extension. 1148 unit tests green. Device check open: c05; G-code, 3MF and STL saved twice each.
20:48 Merged tree at 45fcb5b1: compile and unit tests green (gradle exit 0). Pushed, CI build started for the C++ of the tower fix.
20:52 CI run 51719699634 (r656, bdd2092c) attempt 1 failed: Gradle could not download the Kotlin Compose plugin (version unchanged, servers fine again). Rerun started.
20:56 ENGINE reported: branch b22-engine, rebased on bdd2092c, pushed as claude/engine-update (de37c922), CI run 51720620550 (r657; the dependencies rebuild, so it can take hours). Pin 4dc0120bb (2026-12-23), all 14 patches apply (0010, 0012, 0013 reworked). Parts compiled locally, nothing linked or run. Next: CI green, EngineTest, speed and memory against r656. Not to be merged without the user.
  Not carried over: rack AMS (ids up to 64), H3C hotend sync, lane feeds read from the printer, asset packs for bed textures, Overhang preview, bed temperature 0 warning, range spiral auto-adjust, retraction overrides at zero retraction. Open choice: the desktop hides the Multimaterial page with one filament on non-Bambu printers (Tab.cpp:7735), the app shows it.
21:09 CI run 51719699634 attempt 2 green = build r656 (bdd2092c).
21:13 r656 installed on the phone, starts without a crash (screen off, nothing else tested).
21:22 DEV2 done: NOTES-b22-dev2.md. EngineTest on r655 25 of 26 (c05, passes on r656), smoke 8 of 8, second save passes on r656, brim ears / crash report / connect / text field focus checks pass. One bug: splitting an object with ears left the pieces with no brim at all.
21:28 Split fixed (dde0b9e5): an ear goes to the piece it touches, pieces without ears get the process brim back; EngineTest f04 covers it. Kotlin compiles, the C++ passes a local syntax check against both engine pins. Device run open (f04 on the next build).
  Not run: GitHub form, changes during a save, export with two filaments or plates, reopen with a large project, queued Moonraker job.
21:48 r658 (run 51724569263) green, installed on the phone. RUN658 sonnet/medium, sole WSA owner, agent ae1d3e5052f1b57c1, launched 21:46: EngineTest in full, smoke, split with ears; output NOTES-b22-r658.md.
21:48 ENGINE: r657 (run 51720620550) green on the first try, 52 min with the deps rebuild. Nothing run on a device yet.
21:50 Work branch merged into claude/engine-update (split fix, notes), pushed as ae175aa6, r659 (run 51727239336) started. Next: EngineTest, then slice time, peak memory and cancel time against r658, after RUN658 hands WSA back.
22:12 RUN658 done, all passed: EngineTest 26 of 26, smoke 8 of 8, split with ears in the app (NOTES-b22-r658.md). r659 (engine update + this work) green. ENG659 = the same agent goes on with r659: EngineTest, slice time / memory / cancel against r658; output NOTES-b22-engine-run.md.
22:57 ENG659 done (NOTES-b22-engine-run.md): EngineTest 26 of 26 on r659. Against r658: large slice 55.7 s to 51.3 s (about 8 % slower), peak memory about equal, cancel 0.3-0.5 s to 0.16 s, same layers and weight. UI of r659 not run: WSA's virtual GPU hung on a force-stop.
22:57 Blitz 22 finished: every item done, no agent running. Open: main merge of r658 (user), engine update merge (user, after its UI checks).
