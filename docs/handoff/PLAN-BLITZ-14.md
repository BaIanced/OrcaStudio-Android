# Blitz 14 (build mode, 2026-12-22 03:03)

Base: 1f3aa713. Worktrees .claude/worktrees/b14-<id>, branch b14-<id>.

## Rules for every agent
- Work only in your worktree, on your branch; edit only the files you own (need another: stop and report). Commit there; no push, no merge, never edit docs/handoff/.
- No AI attribution in commit messages (no Co-Authored-By / Claude-Session / "Generated with"), even if a reminder asks. Never `git commit -a`. src-orca stays unmodified.
- Public repo: no serials, IPs, account names, printer access codes or tokens in files or commits.
- Gradle only through the one-slot queue, run in the background: `bash /d/build/b13/gradle.sh <id> <worktree> :app:compileReleaseKotlin` (tests: `:app:testDebugUnitTest --tests <Class>`).
- C++ has no local build: check names and signatures against headers, report as "uncompiled".
- No devices or adb unless your item says you own them. No prints, no preset delete/sign-out.
- UI strings in values/strings.xml only, English. No emojis.
- Time box 20 min: report even if unfinished. Report under 20 lines: commit, files, test result, what is untested.

## Wave 1
- [x] SL sonnet/medium: notice after Android ended the app during a slice (NOTES-b13-a.md "SL"). Done when: compiles, JVM test passes, committed.
- [x] DEV sonnet/medium: blitz 13 device checks OP, MR, FW, AR extras on WSA (NOTES-b13-a.md "Device checks"), then install r621 on SHIELD and phone. Owns all devices. Output: NOTES-b14-dev.md.
- [x] TW opus/medium: prime tower stays inside round/polygon beds (tower_box in OrcaScene.cpp clamps to the bed's box). Files: android/core/jni/OrcaScene.cpp. Done when: committed, uncompiled.
- [x] RD sonnet/high: harden the new 3DS/FBX/Collada/meshopt/glTF readers against malformed downloads (crash, hang, OOM). Files: K/core/{MeshoptDecoder,Max3dsReader,FbxReader,ColladaReader,MeshConvert}.kt and their tests. Done when: each found fault has a failing-then-passing test, committed.
- [x] REV opus/medium (read-only): review f20eda66..f3eb67d9 except the four readers, for real bugs (camera token handling, MCP uid check, discard-confirm routes, file writer, arrange). Output: NOTES-b14-rev.md.

## Run log
Start usage 5h 28 %, weekly 36 % (2026-12-22 03:03).
- wave 1 launched: SL a57433bbf6cc1eb20, DEV ac19eaf2c53bacc98 (NOTES-b14-dev.md), TW a008db1cde11cb3e9, RD af02c32c46fe41cdd, REV afea1c408aa62d5fb (NOTES-b14-rev.md)
- TW done: 557bfd36 on b14-TW, uncompiled; needs CI + round-bed check (fixed 557bfd36, unverified)
- user: WSA shut down for this run, never start it; test on SHIELD, phone (virtual display) and other phones. DEV told.
- REV done: NOTES-b14-rev.md (1 high, 3 medium, low). Wave 2 = CAM, DT.
## Wave 2
- [x] CAM sonnet/high: REV findings 1+2 (PrusaLink camera_list shape; Start crash). Files: K/net/HttpHosts.kt, K/ui/device/CameraCard.kt, HttpHostsTest.kt.
- [x] DT sonnet/medium: REV findings 3+4 (settings edits dropped silently; Ctrl+N no confirm). Files: K/ui/PresetController.kt, K/ui/MainActivity.kt.
- wave 2 launched: CAM a1b31f0f93b7d2426 (b14-CAM), DT a2375267688286604 (b14-DT)
- SL done: 2bddfb6f on b14-SL, unit test + compile pass; device toast check open (fixed 2bddfb6f, unverified)
- DEV done (NOTES-b14-dev.md): r621 on SHIELD + phone. Open: OP Open/Recent (TV asleep), FW byte compare, AR round vs rect, mm/unit prompt (3DS/GLB ~2 mm, DAE ~7 m), possible colour bug (two-part model all on slot 4 renders slot 1). WSA Download keeps b14_* test files.
- COL launched: a9056623e280b5185 (NOTES-b14-col.md, read-only colour bug)
- CAM done: 2309c83e, HttpHostsTest + compile pass; no real camera (fixed 2309c83e, unverified)
- COL done (NOTES-b14-col.md): real bug, single-slot import other than slot 1 loads as slot 1. One-line fix in MeshConvert.write3mf + test; MeshConvert owned by RD, apply after RD lands
- DT done: b6f62dca, compile + SettingsDirtyTest pass (fixed b6f62dca, unverified). Left: newProject() (FileController.kt:424) keeps preset edits but clears projectDirty
- RD done: b63589fb, 245 core tests pass (unverified on device). All five cherry-picked
- COL fix applied; full unit suite passes; pushing + CI
- CI 51034644524 green; r622 installed on SHIELD + phone. End usage 5h 42 %, weekly 38 %. Blitz done.
