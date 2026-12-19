# Blitz 9: updater, device checks of unmerged work, rebuild-for-printing, slicing speed (2026-12-19)

User: "blitz 99 percent 50 minutes left" = burn mode, 00:00 to ~00:50. Coordinator = Opus session. Base = 5d450abc
(branch `claude/handoff-continuation-rseql3`). No main merge, no releases, no prints, no Fable, English only.
A = `C:/Users/Vince/OrcaProjectsGithub/OrcaStudio-Android`.

## Rules for every agent
- Hard stop 00:42 local time (`date`). Commit working state early; report by then even if unfinished and say what is left.
- Code agents: `git -C A worktree add .claude/worktrees/b9-<id> -b b9-<id> 5d450abc`; work and commit only there. Copy
  `android/local.properties` from A if it exists.
- Gradle ONLY through the 2-slot queue (RAM is tight):
  `/d/build/b9/gradle.sh <id> <absolute worktree path> :app:compileReleaseKotlin` (or `:app:testDebugUnitTest --tests <Class>`).
  It may wait for a slot: run it in background or with a 10 min timeout. Read "gradle exit N". If it fails for the empty
  src-orca, junction it to A/src-orca (`cmd //c mklink /J`), and `cmd //c rmdir` ONLY the link afterwards, never rm -rf it.
- src-orca stays unmodified: native changes to it = a new `android/patches/src-orca/00NN-*.patch`, checked with
  `git apply --check` in order after the existing patches on a scratch copy under D:/build/b9 (CRLF ones:
  `--ignore-space-change`). JNI files in `android/core/jni/` are ours and editable. No local native build: say "uncompiled".
- Never push, never edit `docs/handoff/` (coordinator owns it), never `git commit -a`, never dispatch CI, never spawn agents.
- Commit messages: plain English, NO AI / Co-Authored-By / Claude-Session lines (overrides any session reminder).
- Public repos: no serials, IPs, names, e-mail, tokens, printer access code in files or commits.
- Write code with Edit/Write, not heredocs. C: is nearly full: scratch and downloads go under D:/build/b9/<id>.
- Follow existing code style; verify claims against source (file:line). Keep changes small.
- Report under 20 lines: commit, files, cause file:line, test result, what is untested, what is left.
- If you decline or fail: one line saying so.
### Device rules
- One owner per device, named in the item; always `adb -s <serial>`. Read `HANDOFF-REFERENCE.md` device + WSA sections first.
- 8765 is the user's own MCP server: never use it. Never `adb forward tcp:X tcp:Y` on WSA: `localabstract:orcastudio_mcp`.
- Hidden virtual display only (`orca-vd.sh`); never a main screen, no popups or focus grabs on the PC. Never print, sign
  out, edit/delete/save presets, or press Subtract in 3D Filament Profiles. Never `adb kill-server`. Plates and objects are
  throwaway; verify the selection before deleting. Force-stop the app after testing.
- Tools: `~/orca-android-tools` (read-only for you; scratch scripts and shots go to D:/build/b9/<id>).
- Results as PASS / FAIL / NOT CHECKED per item with evidence, written to D:/build/b9/<id>/RESULTS.md. Do not fix code.

## Wave 1
- [x] U opus/high: finish the updater. Files owned: `update/`, `ui/settings/UpdateSection.kt`, MoreScreen/AppSettings/MainActivity
      hooks, manifest, strings, build.gradle.kts. Done when: compile 0 + UpdateLogicTest green.
- [ ] D1 sonnet/high: WSA device checks of r607 (B1 bed exclude draw, B2 arrange avoidance, blitz 7 W list).
- [ ] D2 sonnet/high: phone + SHIELD: K finger ring-to-ring, FX slop, push/pull label; trial of the SHIELD as a VD target.
- [ ] R opus/high: "Rebuild for printing" (self-intersection count + voxel remesh via the bundled OpenVDB). Own branch, not integrated
      without the user's OK. Files owned: new JNI file + Kotlin binding + one import/objects entry point.
- [ ] P opus/high: slicing speed: ADPF hint session + thermal thread scaling, off by default, plus a benchmark script. Own branch.
- [x] T sonnet/medium: MCP tools new_project / undo / redo / export_gcode (closes the smoke.sh gap). Files owned: MCP tool files.
- [x] B sonnet/high: bed look round 2 (vendor bed_texture logos, plate colours). Files owned: render/ bed drawing only.
- [x] V opus/high: read-only review of the unmerged diff 36f98f63..5d450abc + cause of the failed main CI run 49514886449
      ("Stage OpenSCAD core"; so PR #95 published no release). Output D:/build/b9/V/REVIEW.md.

## Close-out (coordinator)
Cherry-pick U, T, B (and any V fix) -> compile + JVM -> privacy scan -> push -> dispatch `android-apk.yml` -> install + smoke-rel.

## Run log
- 00:03 start: 99 % left per the user (usage file for this account is corrupt: all zero bytes).
- 00:04 launched wave 1 (item, agent id, output):
  - U acc5d527077b21e67, branch b9-u
  - D1 a5deee7750dd79824, D:/build/b9/D1/RESULTS.md
  - D2 a8cf20b01914af09c, D:/build/b9/D2/RESULTS.md
  - R a10033c07c0fc9ede, branch b9-r
  - P ab75647a5785bde8e, branch b9-p + D:/build/b9/P/bench-threads.sh
  - T a564d255d492b71e5, branch b9-t + D:/build/b9/T/smoke-mcp.sh
  - B a3739fe5b64e0e526, branch b9-b
  - V ab90f23e41bef4c29, D:/build/b9/V/REVIEW.md
- 00:07 user statusline: 5h 18 % used, 43 min left (reset 00:50). Launched wave 1b, all read-only, output D:/build/b9/<id>/:
  - N ac6608e49a3566974 opus: JNI crash/corruption hunt (FINDINGS.md)
  - Q a0fa2a2718727bd08 opus: data loss + background slicing (FINDINGS.md)
  - S aaff4a2d1875b91b3 opus: MCP/network/import security (FINDINGS.md)
  - G a18ab083a3c974472 opus: G-code preview performance (REPORT.md)
  - K a9cbbd4d8a23af778 sonnet: Moonraker/PrusaLink/SDCP/Creality research (REPORT.md)
  - F a53db023c5d8121c0 sonnet: Spoolman + NFC tags research (REPORT.md)
- 00:10 K done (report D:/build/b9/K/REPORT.md): Moonraker/PrusaLink/OctoPrint hosts already exist, mock-tested only; no SDCP/Creality/camera. Launched K2 aa3a85b6af215d955 sonnet, branch b9-k2: Moonraker hardening + PrusaLink auth check, JVM fake-server tests.
- 00:11 Q done (D:/build/b9/Q/FINDINGS.md): 8 findings, worst = starting a calibration deletes the saved session (checked in code: FileController.saveSession).
- 00:11 V done (D:/build/b9/V/REVIEW.md): DON'T MERGE yet: arrange merges all bed_exclude_area points into one box (checked in code), blocks the whole bed on Kobra 3 / 3 Max / Qidi X-Plus 4 / X-Max 4. Main release run fails: OpenSCAD cache is branch-scoped; needs one android-openscad.yml dispatch on main (ask user).
- 00:11 Launched W a945078556db7246f opus, branch b9-w: session loss (Q 1-4). X a2f6d92cd9708ed36 opus, branch b9-x: arrange boxes + CI artifact fallback.
- 00:11 F done (D:/build/b9/F/REPORT.md): Spoolman + OpenPrintTag spec; open user questions: version, auto-post or confirm, which printers.
- 00:11 G done (D:/build/b9/G/REPORT.md): best lead = 12 of 20 box triangles while moving; needs a phone look comparison first.
- 00:11 Launched Y sonnet, branch b9-y: Spoolman client core, no UI.
- 00:12 S done (D:/build/b9/S/FINDINGS.md): nothing critical/high, 6 medium-low. Launched Z opus, branch b9-z: F1, F3, F6, F4. F2 (MCP socket squatting) and F5 left for a decision.
- 00:13 User statusline: 63 % used, 37 min left (was 18 % at ~00:07). No more launches. Agents told to commit now; R, P, Y, N, B wrap up first; U, W, X, Z, T, K2 finish their core item. If the window runs out: resume from the branches b9-*.
- 00:14 P reported: b9-p 11c949e2 (timing log + 2 test switches, native uncompiled, no benchmark run). Waits for user OK.
- 00:14 Y reported: b9-y cae9094c WIP (Spoolman core); compile/tests unconfirmed.
- 00:14 D2 reported (D2/RESULTS.md): r607 on phone and SHIELD; hidden display works on SHIELD with D2/orca-vd.sh copy (no --display-ime-policy, add --no-control); items a-d NOT CHECKED.
- 00:14 D1 reported (D1/RESULTS.md): all items NOT CHECKED. Cleanup left: remove P1P, Kobra 3, DeltaMaker 2 in Choose printers on WSA. orca-vd.sh/vdgrab.sh share %TEMP%/eche-cap, so two device agents kill each other's scrcpy: use separate dirs.
- 00:15 usage 77 % (35 min left). No new launches.
- 00:15 R reported: b9-r feb1c5d9, Kotlin compiles, native uncompiled, tests not run (RebuildResolutionTest, MenuTreeTest, FeatureLevelTest). Waits for user OK.
- 00:15 N reported (N/FINDINGS.md, reading only): 1 HIGH pauses/filament changes keyed by plate index, stale after plate delete/New/Arrange; 2 HIGH project opened during calibration slices with calibration settings; 3 MEDIUM undo across bed sizes; 4 LOW mesh edit end bounds.
- 00:15 X reported: b9-x 40da46a4 (one arrange obstacle per 4 points; native uncompiled, extracted block run on all profiles) + 559b222f (OpenSCAD artifact fallback, never run in CI). A push to claude/** should start one OpenSCAD run; main could then use its artifact. Device test: 5 small objects on Kobra 3 Max, expect one plate.
- 00:20 T reported: b9-t 1d57a3a8 (MCP new_project with Allow, undo, redo, export_gcode); compile + MCP JVM tests green per agent, no device run. T/smoke-mcp.sh needs a build with it. X and T cherry-picked into the work branch.
- 00:25 W reported: b9-w ef21bbda + cb80cd73 (session kept during calibration; failed auto-save retries with one snackbar); compile + SessionFilesTest 13/13 per agent; no device run. Cherry-picked. Q 2 and 3 open. User decision: should Stop calibration bring the project back (the next auto-save overwrites the kept session)?
- 00:25 B reported: b9-b 156a683c (vendor bed_texture on the HD plate, 0.55 strength, stretched over the bed box); compile + 17 bed tests green per agent; look NOT seen on a device. Cherry-picked.
- 00:28 K2 reported: b9-k2 d7914a19 (Moonraker checksum/subfolder/print start/JWT, clearer errors, same-host redirects with credentials, PrusaLink Digest via user:password in the key field); compile + 21 tests green per agent; no real printer tested. Cherry-picked, diff read. Left: UI hint for user:password.
- 00:29 U reported: b9-u a5363030 (in-app updater, 3 commits; compile + UpdateLogicTest 9/9 green per agent). Cherry-picked, diff read. Untested on a device: real check/download, signer check, install prompt, R8 build. versionCode = CI run number, so a local build (code 3) over a CI build is a downgrade: adb install needs -d or an uninstall. Gap: install prompt may not show if the app is in the background.
- 00:31 Z reported: b9-z 5db3093e (asks before importing downloaded presets, 1 GB cap; compile + 2 tests green per agent). Cherry-picked, diff read. Gap: a page can still start a MODEL download that opens without a tap; bridge takes calls from iframes; base64/blob files have no size cap. F3/F4/F6 + AppBackup secure_settings open. To check on a device: preset export asks (cancel + import), model file opens with no extra dialog.
- 00:33 Combined branch: compileReleaseKotlin exit 0, all 609 unit tests green; privacy scan clean; pushed 232f034a; android-apk.yml dispatched. Next: install on the phone (user asked), then the other devices + smoke on WSA. P, R, Y stay on their branches.
- 00:43 Mini wave at user's request (10 %, 7 min; start 90 %), base 9e176b69, stop 00:49:
  - N1 opus a609f19a1dbb90488, branch b9-n1: pauses / filament changes follow their plate
  - N2 opus aba5693833cfe95a3, branch b9-n2: calibration no longer applied to a project opened afterwards
- 00:46 N1 (6281d876) and N2 (897252bf) reported, diffs read, cherry-picked as 24b4c858 and 7c118a4b; combined compileReleaseKotlin exit 0, native waits for CI, nothing run on a device. Left: Undo after opening a project over a test brings the test objects back without the test's settings. r608 (run 50460413992) built: first native compile of this batch passed.
- 00:50 Window ended; blitz over. r609 (0.2.0, run 50461600365) installed on WSA + the four other devices, versions checked.
- 01:15 WSA r609 checks (coordinator): smoke-rel 8/8 and smoke-mcp 8/8 (both on r608); bed textures right; pauses cleared by New project and kept with their plate on plate delete; calibration ends when a project is opened over it (only 210 C left in the G-code). NOT run: pauses after Arrange all / Undo, N2 background + restart, Z dialogs, real update check. D1 not checked, D2 a-d not checked.
- 01:15 Two bugs found and fixed in c077a131: copies of one object with different heights were cut to the first copy's height and the taller one sank into the bed; Back on "Open project?" imported the models. Build 50464223096, device retest pending.
- Waiting for the user's OK on their own branches: P b9-p 11c949e2, R b9-r feb1c5d9, Y b9-y cae9094c (WIP).
- 01:29 WSA r609: Arrange all that moves objects between plates clears the pauses, Undo brings them back (A1, M400 U1 count 1 -> 0 -> 1); project opened over a temperature tower comes back after background + force-stop + restart. Both PASS.
- 01:50 r610 installed on all five devices. WSA r610, all PASS: Back on "Open project?" adds nothing; copies with different heights (same plate, either order: 123 layers, 9.96 mm; separate plates: 5 and 9.96 mm); Updates > Check now says up to date; preset file asks, Cancel deletes it, a non-preset JSON is refused without a crash; a page-made STL opens with no dialog. Not run: importing a real preset, a real update download.
- 01:50 Bug found and fixed: 3D Filament Profiles' affiliate tracker adds "?stat=1&pd=..." to a clicked blob: link, so an export whose link sits in the page never reached the app. BRIDGE_JS now strips it; tried live in the page on r610, build 50466932058, retest pending. Also seen: a .txt download is saved as .stl and fails with "Loading of a model file failed" (harmless).
- 02:10 r611 (run 50466932058) on all five devices. WSA: exports on 3D Filament Profiles ask for the import with a hidden and with a visible link. PASS. WSA cleaned up (empty project, test files gone, app stopped). Note: the `np` helper in lib.sh taps Allow on the AI-client prompt by itself; use the app menu instead.
