# Blitz 11 (2026-12-21, start 20:45, 5h 1 % / wk 25 %), build mode, base dad4d3cc

A = `C:/Users/Vince/OrcaProjectsGithub/OrcaStudio-Android`. Finding texts: `D:/build/b9/<N|Q|S>/FINDINGS.md` (r607 era: re-check each against the current source first; skip and say so if already fixed).

## Rules for every agent
- Do the item yourself; don't launch subagents. No devices unless your item is a device item. Never print, sign out, delete presets, press Subtract, use port 8765, touch values-de, edit src-orca, push, merge, or edit `docs/handoff/`.
- Code agents: `git -C A worktree add .claude/worktrees/b11-<id> -b b11-<id> dad4d3cc`; work and commit only there; copy `A/android/local.properties` if it exists. Edit only your owned files (new files fine); if the fix needs another file, report the exact change instead.
- Compile (read the exit code; C: is nearly full, so the build dir is on D:): `cd android && JAVA_HOME="/c/Program Files/Java/jdk-22" ANDROID_HOME='D:/android_sdk' ./gradlew --no-daemon --console=plain -q -Porca.buildRoot=D:/build/orca-wt-b11-<id> -Pkotlin.compiler.execution.strategy=in-process -Dorg.gradle.jvmargs=-Xmx3g :app:compileReleaseKotlin`. JVM tests: same with `PATH="${PATH//\"/}"` and `:app:testDebugUnitTest --tests <Class>`. Run Gradle calls that may pass 2 min in the background. Native C++ compiles only in CI: re-read it carefully and say "uncompiled".
- Write code with Edit, not python heredocs. English strings only (values/).
- Commits: plain English outcome, no Co-Authored-By / Claude-Session / AI mention, never `git commit -a`. Public repo: no serials, IPs, names, tokens, printer code in files or commits.
- Report by T+25 min even if unfinished, under 20 lines: commit, cause file:line, fix, test result, what is untested or left.

## Wave 1
- [x] A opus/high: native findings N 3 (undo/redo/room discard across a bed-size change relayouts), N 4 (mesh edit end bounds), N Hardening list, Q 8 (Undo right after a restore empties the plate). Owns android/core/jni/*. Done when: committed, Kotlin untouched or compiled, each finding fixed or refuted with file:line.
- [x] B sonnet/high: Q 2 (crash while restoring repeats at every start: marker, one retry, then quarantine), Q 3 (Setup start never restores), Q 6 (Slice all keeps its foreground service between plates). Owns ui/FileController.kt, ui/AppViewModel.kt, ui/PresetController.kt, ui/SliceController.kt, service/SliceService.kt. Done when: compiled, marker logic unit-tested.
- [x] C sonnet/medium: S F3 (token check before body, connection cap, total deadline), S F2 smallest fix (show a failed socket bind in the AI tools screen), S F4 (backup excludes), S F6 (http/https only). Owns ai/McpServer.kt, the AI tools settings screen, res/xml/backup_rules.xml + data_extraction_rules.xml, plugins/Plugins.kt, ui/settings/OrcaCloudSection.kt. Not AppBackup.kt (user decision). Done when: compiled, header/token order unit-tested.
- [x] D sonnet/high: Models tab leftovers: the "Download this file?" dialog shows the real file name for a blob; .bgcode/.txt/other non-model downloads keep their extension and get a clear message instead of a failed .stl import; huge strings from iframes to orcaNative refused early (try without a new dependency first; say if androidx.webkit is really needed). Owns ui/models/*, net/ModelDownloads.kt, their strings. Done when: compiled, name/extension logic unit-tested.
- [x] V1 sonnet/high, device WSA only (r614 release app, MCP_PORT 8775): blitz 7 checks before the main merge: B1 excluded bed area drawn (P1P, Kobra 3, DeltaMaker 2 round bed), B2 arrange avoids the excluded area, K Measure ring-to-ring with a finger. Output D:/build/b11/V1/RESULTS.md + shots. Done when: each item PASS / FAIL / NOT CHECKED with evidence.
- [~] V2 sonnet/high, device SHIELD only (USB, hidden display, MCP_PORT 8777): blitz 9 D2 list b-d (Measure 1 px jitter + tool switch mid-grab; push/pull label back to 0.0; resized sketch keeps its scale) + Duplicate button, Group Scale % field. Output D:/build/b11/V2/RESULTS.md + shots. Done when: as V1.

## Wave 2 (as slots free up)
- [x] E sonnet/medium: Q 5 (OpenSCAD draft overwritten without a question; write tmp + rename; flush in onStop). Owns ui/ScadController.kt, ui/scad/ScadEditor.kt, ui/MainActivity.kt. Done when: compiled.
- [ ] Coordinator: integrate, compile, privacy scan, push, CI, install, smoke + device checks of A-E.

## Wave 3 (base 5094bfd7, worktree b11-<id>; F and G share ModelsScreen.kt, so G starts from F's commit)
- [x] Q 7 (coordinator): partial wake lock in SliceService while a slice runs (30 min timeout, re-armed by progress). Compiles. Device check: long slice on battery, screen off.
- [ ] F sonnet/high: page messages reach the app from the main frame only: replace the `orcaNative` bridge in ui/models/ModelsScreen.kt and ui/device/BambuAccountSection.kt (S F5) with a message port. Done when: compiled, message parsing unit-tested.
- [x] G dropped: already done in blitz 10 (5faa795f).
- [ ] V3 sonnet/high, WSA (once r615 is green): device checks A-E + the four V2 leftovers. Output D:/build/b11/V3/RESULTS.md.

## Run log
- 20:43 launched wave 1: A a37daff335d2eb06d (b11-a), B a60ee5a59612e028d (b11-b), C ae2fec1484d503959 (b11-c), D aca07dc0cfabfb739 (b11-d), V1 a15076cef2ae01540 (D:/build/b11/V1), V2 ab1d3e9f15502690d (D:/build/b11/V2). Worktrees .claude/worktrees/b11-<id>. If a report is lost: `git log b11-<id> --not dad4d3cc` or RESULTS.md.
- E waits for a free slot (at most 4 Gradle builds at once, RAM).
- 20:48 A done (151k tok, a1e81020): N 3, N 4, hardening, Q 8 (+ Kotlin restore flag by the coordinator); native uncompiled until CI. Cherry-picked.
- 20:51 B done (100k tok, 6c23d29f): restore guard, restore after Setup, one service for Slice all; tests 4/4 + 13/13. Cherry-picked.
- 20:51 C done (76k tok, 226acea7): MCP checks before the body, bind warning, backup excludes, web links only; tests 5/5 + 6/6. Cherry-picked.
- 20:48 launched E a818572d3243aa34f (b11-e).
- Device checks for this build: (A) 2 plates, move, switch bed size, Undo/Redo/switch back/Undo: objects stay on their plates; same Undo without a switch; restart -> Undo greyed out, a later move undoes alone; hand-opened project -> Undo to empty; mesh edit extrude, let go, tap another face. (B) 3 plates Slice all + HOME: one notification to the end, Cancel stops all; marker 2 in files/session/session.restoring -> notice, Try again works, marker 1 -> normal; Setup start -> project returns. (C) MCP over socket + TCP, wrong token 401, web links open.
- ~20:55 V2 done (D:/build/b11/V2/RESULTS.md): sketch keeps its scale PASS (r614, SHIELD, MCP); push/pull label, Measure jitter, Duplicate, Group Scale NOT CHECKED: the sleeping TV drops touch input, so the SHIELD is MCP + rendering only. These move to WSA after V1. An old scrcpy server from ~12-19 still runs on the SHIELD (left alone).
- 20:54 D done (127k tok, 8fc3f6fb on b11-d): real names in the download dialog, types sniffed, unsupported types refused by name, data: downloads gated too; 23 tests pass, diff read. TO CHERRY-PICK once the work-branch compile (D:/build/b11/compile.log) ends. Iframe memory limit left: needs a main-frame-only message port instead of orcaNative (no new library needed).
- Device checks (D): 3DFP export shows its name + asks; Thingiverse single STL; MakerWorld 3mf; Printables .bgcode -> clear message; timer-started blob -> dialog shows the file name.
- 20:56 E done (89k tok, 046867cb): a replaced unsaved design is kept with a Restore / Discard banner (one slot), draft written atomically, flushed in onStop; diff read. D and E cherry-picked; then compile, push, CI.
- Device checks (E): type code, New > template -> banner, Restore brings it back; same with the editor closed via Add > Make a part; type, HOME at once, force-stop, reopen -> last characters there.
- 20:58 pushed fdd7cd88 (A-E), CI run 50967707013 (~8 min). Work branch: compileReleaseKotlin and the full JVM test suite pass. Next: install on WSA, smoke-rel, device checks A-E + the four V2 leftovers.
- 21:02 V1 done (D:/build/b11/V1/RESULTS.md): B1, B2 (P1P), K all PASS on r614 = blitz 7 checks closed. Not checked: Kobra 3 arrange, two different concentric rings. New: Kobra 3 / DeltaMaker 2 show the Bambu Cool Plate decal. WSA is free.
- 21:08 decal fix by the coordinator (Viewport.kt: Bambu plate lettering only on Bambu printers), compiles, committed, NOT pushed and not in run 50967707013; device check on the next build (Kobra 3).
- 21:10 /clear by the user. No agents running; CI run 50967707013 still building. Resume from HANDOFF "Next step". Subagents so far: 783k tokens (1 opus/high, 4 sonnet/high, 2 sonnet/medium). WSA checks and wind-down are left.
- 21:09 wave 3: Q 7 wake lock committed (5094bfd7, not pushed); launched F a14ceb7316b77cb84 (b11-f, base 5094bfd7). G starts from F's commit; V3 starts when run 50967707013 is green. Usage at 21:07: 17 % / 28 %.
- 21:18 run 50967707013 green; r615 on WSA, smoke 8/8. Launching V3 (WSA, D:/build/b11/V3) and AU (workflow audit asked by the user, read-only, D:/build/b11/audit/REPORT.md).
- V3 = agent ae2a4569e43b734a5 (WSA, 35 min box), AU = agent ae094a082c3ccacbd (read-only, 20 min box), both launched ~21:18.
- 21:19 F done: e8fca81c on b11-f (57/57 tests, compiles; not on a device). Left by F: OrcaCloudSection.kt sign-in still uses addJavascriptInterface("wx"), PluginPage/PluginConfigDialog too. Next: coordinator reviews the diff, then cherry-picks.
- 21:19 F reviewed and cherry-picked to the work branch. F (same agent) resumed for OrcaCloudSection.kt ("wx" interface -> PageChannel), branch b11-f, 15 min box.
- 21:21 AU done (D:/build/b11/audit/REPORT.md), both claims checked by the coordinator: setup fine except (1) the blitz skill has no 'grep archive + git log before listing an item' step, (2) the thin OrcaStudio-Android/.claude/blitz-project.md (2026-12-21 15:05) hides the fuller one in the parent folder. PENDING USER OK for both; nothing changed. F (OrcaCloudSection) and V3 still running.
- 21:24 User OK'd both audit fixes; done: 'Already done?' step in both blitz SKILL.md copies, thin blitz-project.md renamed to .bak (the parent OrcaProjectsGithub/.claude/blitz-project.md now applies).
- 21:30 F2 done and integrated (167022c4: Orca Cloud sign-in keyed; the live page looks up window.wx on each call, so the keyed one is used). Compile, all unit tests, privacy scan OK; pushed; CI run 50972605706 (50972605706 167022c4 queued) = next build (F, F2, decal fix, wake lock). When green: install on all, smoke, check these four. V3 still owns WSA: don't install there before it reports.
  Left for the backlog: a remote iframe in a plugin page can reach "wx"/"orcaConfigHost"; e-mail + browser sign-in to Orca Cloud and Bambu sign-in need the user's accounts.
- 21:40 run 50972605706 green = r616; installed on the SHIELD. WSA waits for V3's report (no FAIL so far). Phone, Chromebook, Note not connected.
- 21:43 r616 installed on the phone too (was r611), not launched: the user had another app open. Left: WSA after V3, Chromebook + Note when connected.
- 21:50 V3 done: 19 PASS, 1 FAIL, 7 NOT CHECKED (D:/build/b11/V3/RESULTS.md). FAIL: Printables "ALL MODEL FILES" zip -> "invalid entry size" (ZipInputStream in net/ModelDownloads.kt modelFiles(); old bug, 13b183d2): fix = ZipFile. Minor: Customizer tab underline stays after Restore; slicing notification says "Done" up to 20 s between plates. Installing r616 on WSA + smoke; then check F (Models messages), decals on Kobra 3.
- 21:56 r616 smoke on WSA 8/8 PASS (86 s). Zip fix 68ea0042 (ZipFile instead of ZipInputStream, regression test, all unit tests pass) pushed; CI run 50975817234. Launching V4 (sonnet/medium, owns WSA, D:/build/b11/V4/RESULTS.md, 35 min box): F's Models page messages + Kobra 3 decal + sign-in pages on r616, then installs run 50975817234 when green, smoke, Printables zip.
