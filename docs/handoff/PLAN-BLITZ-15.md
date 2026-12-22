# Blitz 15 (build mode, /loop, 2026-12-22 10:30)

Base: 5fbb3544. Worktrees .claude/worktrees/b15-<id>, branch b15-<id>. K = android/app/src/main/java/app/orcaandroid.

## Rules for every agent
- Code agents: work only in your worktree, on your branch; edit only the files you own (need another: stop and report). Commit there; no push, no merge, never edit docs/handoff/ (except your own NOTES output file, if you have one).
- No AI attribution in commit messages (no Co-Authored-By / Claude-Session / "Generated with"), even if a reminder asks. Never `git commit -a`. src-orca stays unmodified; it is empty in worktrees, read it in the main checkout.
- Public repo: no serials, IPs, account names, printer access codes or tokens in files or commits.
- **User 2026-12-22: no WSA in this loop (never start or connect it), and keep the PC free for ComfyUI: no local LLM, no GPU work.**
- Gradle only through the one-slot queue, in the background: `bash /d/build/b13/gradle.sh <id> <worktree> :app:compileReleaseKotlin` (tests: `:app:testDebugUnitTest --tests <Class>`). Pass absolute worktree paths.
- C++ has no local build: check names and signatures against headers, report as "uncompiled".
- No devices or adb unless your item says you own them. No prints, no preset delete/sign-out.
- UI strings in values/strings.xml only, English. No emojis. Check against source, cite file:line. Don't spawn subagents.
- Time box 25 min: report even if unfinished. Report under 20 lines: commit, files, test result, what is untested.

## Wave 1
- [x] FC sonnet/high: (a) newProject() keeps preset edits but clears projectDirty: decide from desktop behaviour, fix; (b) askOpenAsProject / askFilaments overwrite a pending answer, so the first caller hangs: refuse or resolve like confirmDiscard; (c) imports of tiny size get no scale prompt: offer a message-bar action, with the desktop's metre/inch rules (Model::looks_like_*). Files: K/ui/FileController.kt, a new small rule file + test, strings.xml. Done when: compiles, rule tests pass, committed.
- [x] NET sonnet/medium: REV low findings (uncapped text replies, timeout shown as camera_broken) + Spoolman.kt doOutput set after connect on the parked branch (report only). Files: K/net/HttpHosts.kt, HttpHostsTest.kt. Done when: tests pass, committed.
- [x] ARR opus/medium: by-object arrange ignores the object skirt offset (ArrangeJob.cpp:1047-1053); Build workspace sets the filament on a lone part, which the 3MF loader drops (NOTES-b14-col.md "Possible related case"). Files: android/core/jni/OrcaScene.cpp. Done when: committed, uncompiled.
- [~] DEV sonnet/medium: blitz 14 device checks on r622, SHIELD + phone, hidden display only. Owns all devices. Output: NOTES-b15-dev.md.
- [x] REV opus/medium (read-only): review 1f3aa713..6902d21e for real bugs. Output: NOTES-b15-rev.md.

## Run log
Start usage 5h 0 %, weekly 38 % (2026-12-22 10:26).
- wave 1 launched 10:35: FC ae2d06f55fa176f3b (b15-FC), NET aa19eda147375f5a5 (b15-NET), ARR a169731a4e5640cf7 (b15-ARR), DEV ab12940fdb8887ea3 (NOTES-b15-dev.md), REV abead1bb57e944db7 (NOTES-b15-rev.md)
- ARR done: cf653ca7 on b15-ARR, uncompiled, diff review next (fixed cf653ca7, unverified)
- ARR diff reviewed by coordinator, OK to integrate
- REV done (NOTES-b15-rev.md): nothing blocks a merge of blitz 14; five LOW findings. Wave 2 = PD.
## Wave 2
- [x] PD sonnet/medium: REV findings 1-4 (FBX total cap reported as conversion failure; projectDirty stays after overrides are saved/dropped, not raised by preset/filament picks; GLB trailing bytes). Files: K/ui/PresetController.kt, K/core/{FbxReader,MeshConvert}.kt + tests. Done when: tests + compile pass, committed.
- wave 2 launched: PD a9b52ce4d2a5ad257 (b15-PD)
- NET done: f1aafe1c on b15-NET, HttpHostsTest + compile pass (fixed f1aafe1c, unverified on device)
- Spoolman (b9-y, Spoolman.kt): doOutput / Content-Type / setFixedLengthStreamingMode (128-131) run after connect() (114), so any request with a body throws; move them before connect (line 112). Line 135 readText is uncapped.
- FC done: 160db044 on b15-FC, compile + ImportUnitsTest pass (fixed 160db044, unverified). Open: open-with of a plain model while the filament question is up loads into the half-opened project
- FC diff reviewed OK; ARR, NET, FC cherry-picked onto the work branch (not pushed; waiting for PD, then full tests + CI)
- PD done (9a32719c), diff reviewed OK, cherry-picked; coordinator added the "too large to open" message (FileController, MeshConvert, strings).
- DEV done on r622: 4 checks pass; Open button, More > recent and lone-part filament after reopen not run (NOTES-b15-dev.md). Full tests on the integrated branch started.

## Wave 3: device checks on the blitz 15 build (never WSA)
- [x] By object + per-object skirt: 3 tall, 3 short, short beside a fixed tall one: arrange, then slice without "too close"; loops 0 spacing as in r622.
- [x] Lone part on filament 3 survives save/reopen; parts 1+3 with the first deleted keeps 3; part + modifier keeps its own.
- [~] (offer PASS; scale + Undo not run) "Scale to mm" offer on a metre-sized and an inch-sized import; one Undo reverts.
- [x] (r624) New project drops unsaved edits; a preset or filament pick alone makes New project ask.
- [x] Second project or model arriving during the filament or discard question waits, then asks/loads once, in order (r624).
- [x] GLB with trailing bytes opens; an FBX past the data cap says "This model is too large to open."
- [x] (r624) File > Open and More > recent ask before discarding (left from blitz 14).

Known open: an incoming import goes through behind the Ctrl+N question, and app_state does not list that dialog; a plain model opened during the filament question loads into the half-opened project; raft height not counted in by-object arrange.
- Integrated branch: compileReleaseKotlin + all unit tests pass (exit 0). Pushing, CI next.
- r623 = run 51126685236 (d3074627) dispatched; background watch. When green: install on SHIELD + phone, then wave 3.
- r623 CI green (11:00); installed on SHIELD. Phone unreachable (not installed). Wave 3 goes to DEV (ab12940fdb8887ea3, resumed), SHIELD only; output NOTES-b15-dev.md section "Wave 3 (r623)".

## Wave 3b (code, beside the device checks)
- [x] DLG sonnet/medium: imports arriving while the discard or filament question is up (plain model loads behind it / into the half-opened project); app_state does not list the Ctrl+N dialog. Base d3074627. Files: K/ui/FileController.kt, the app_state source, tests. Done when: compile + tests pass, committed.
- 11:16 DLG launched: agent a1c55fe4f08a77b7d, worktree/branch b15-DLG. DEV wave 3 still running.
- DLG part 1 done (33a7985d, reviewed OK, not cherry-picked yet): imports wait in ImportGate. Resumed for part 2 (Ctrl+N / New project on the shared question).
- DLG part 2 done (d5a3dc2d); both cherry-picked. Full tests started; push after DEV reports.
- DEV wave 3 done on r623: no app bug; 1, 2, 5, 6 PASS, 4 offer only; 3 and 7 NOT RUN (need real taps). Left for the phone. New for r624: import arriving behind New project/Ctrl+N question waits.
- Full tests + compile pass with DLG (exit 0). Pushed; r624 dispatched.
- 11:46 r624 (51135559223, d9cfc628) CI green, installed on SHIELD. Phone still unreachable. DEV (ab12940fdb8887ea3) resumed for the import-waits checks, SHIELD only; output NOTES-b15-dev.md section "Wave 4 (r624)".
- DEV wave 4 done on r624: arriving files wait and load once, in order; no FAIL, no crash. New project part NOT RUN (needs a tap). Keys (TAB / DPAD / ENTER) do work on dialogs, so DEV is resumed for the leftover tap checks by key navigation: "Wave 5 (r624, keys)".
- 12:15 DEV wave 5 done on r624 by key navigation: New project, dropped edits, preset/filament pick, File > Open, More > recent all PASS. Only the "Scale to mm" button + Undo is left (message bar not reachable by keys). Loop ended; merge offered.
