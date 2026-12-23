# Blitz 17 (build mode, /loop, 2026-12-23 02:15)

Base: 267da79e (main code = r631). Worktrees .claude/worktrees/b17-<id>, branch b17-<id>. K = android/app/src/main/java/app/orcaandroid.
Scope: opus/high on hard items, sonnet/medium on routine ones, haiku on mechanical ones; merge when the checks pass.
Rules for every agent: `PLAN-BLITZ-15.md` "Rules for every agent", with a 30 min time box. Hunt items: fix only bugs with a concrete failure path in the code (cite file:line), one commit per fix, a unit test where the JVM can reach it; list the unfixed ones.

## Wave 1
- [x] CAMX opus/high: GitHub #99, X2D camera uses the port 6000 path; that printer streams RTSPS on 322. Files: K/net/BambuCamera.kt, new K/net/Rtsp*.kt, K/ui/device/CameraCard.kt, K/net/PrinterModel.kt, tests. Done when: model/`ipcam.rtsp_url` picks the transport, fake-server test passes.
- [x] LOGIN opus/high: GitHub #100, Google / Apple / Facebook buttons do nothing on the Bambu sign-in page. Files: K/net/BambuAccount.kt, K/ui/device/BambuAccountSection.kt, tests. Done when: cause proven from source, fix or a clear message committed.
- [x] FOCUS sonnet/medium: D-pad scrolling (`scrollingFocus`) on the other scrolling panels; text fields on a TV open the keyboard on OK only. Files: K/ui/components/ScrollFocus.kt + field files, PreviewPanel, DeviceScreen, ToolPanel, PaintShop, PrepareOverlay, MenuLevel, ToolCard, SettingsEditor. Not K/ui/scad.
- [x] SCAD opus/high (hunt): shape builder, sketch, OpenSCAD. Files: K/scad/*, K/ui/scad/*, K/ui/ScadController.kt, K/ui/ShapeController.kt, tests.
- [x] NET opus/high (hunt): printer connections. Files: K/net/* except BambuCamera, BambuAccount, PrinterModel, Rtsp*; tests.
- [x] CORE opus/high (hunt): mesh readers, backup, slicing service. Files: K/core/*, K/service/*, K/update/*, tests.
- [x] NATIVE opus/high (hunt): JNI code. Files: android/core/jni/*. Uncompiled locally, CI compiles.
- [x] DEV sonnet/medium: SHIELD, hidden display, r631: open device checks in the backlog. Output NOTES-b17-dev.md.
- [x] TRIAGE haiku/medium (read-only): which "Workable now" / leftovers backlog lines are already done. Output NOTES-b17-triage.md.

## Run log
Start usage 5h 17 %, weekly 50 % (02:10). C: has 22 GB free, so builds stay on D:.
Wave 1 launched 02:17 (report by 02:50). Worktree/branch b17-<id> unless noted:
- CAMX aa9576e8e233e14cb
- LOGIN af1ac940fc8403353
- FOCUS a5fecb5a01d7b970c
- SCAD ac35465d8c8944890
- NET a1fa2b98ae4061ace
- CORE ac187a3db5fc4ca36
- NATIVE a6568b8bc0421e37f
- DEV a7d30789a70167958, output NOTES-b17-dev.md
- TRIAGE a4169cf1f4634d3d8, output NOTES-b17-triage.md
Issue #96 (Moonraker print_started, cancelled) is already fixed in HttpHosts.kt. Issue #97 asks how to get the signing files: user only (safety rule 7), no work.
Wave 2 plan: integrate, compile + all unit tests, REV (opus/high) of the combined diff, push, CI, install, DEV recheck.
- 02:17 CAMX allowed two small edits outside its files: PrinterStatus.camera (PrintHost.kt, NET) and the two CameraCard calls (DeviceScreen.kt, FOCUS). NET and FOCUS told. Watch for conflicts there when integrating.
- 02:17 TRIAGE done: NOTES-b17-triage.md (8 lines DONE, 12 PARTLY).
- 02:18 TRIAGE checked: 8 backlog lines closed and archived; T-044 device run stays open (triage was wrong). Send T-044 to the DEV recheck.

Wave 1b launched 02:20, 25 min box, worktree/branch b17-<id>, hunts in areas nobody owned. 5h window resets 02:40.
- [x] SCENE opus/high a2af412ec14ffac2f: K/ui/*.kt top level except ScadController, ShapeController
- [x] RENDER opus/high adf5f938b334d7b7d: K/render; round-bed picking and framing first
- [x] MCP opus/high a251c41ee5590ecad: K/ai, K/plugins
- [x] SET sonnet/medium aa59150546cd04471: K/ui/settings except SettingsEditor; K/ui/models
- [x] PREP sonnet/medium aba0c283ece8b68fa: K/ui/prepare and K/ui/preview files FOCUS does not own
- 02:21 NATIVE done: 6 commits 2a4509bc..8c6c08c8 (mirrored winding x5, prime tower place saved), uncompiled. Not read: OrcaPlugins, ObnBridge, most of OrcaEngine, MeshEdit/MeshDeform/MeshSculpt.

02:22 WSA and local LLM allowed again. gradle.sh now runs 3 builds at once (old copy: gradle.sh.bak).
- NATIVE's 6 commits are on the work branch (a10ad214..5a67b216), pushed; CI run 51296867917.
- Main's CI run 51293910252 (PR #103) failed because the Gradle plugin repository did not answer, not because of code; rerun started.
- 02:23 FOCUS done: 1be84d7e, picked into the work branch; compile + ScrollFocusTest pass, device list in its report: Preview / Device / More / Connection dialog / tool card / tool rail reach every row; fields open the keyboard on OK only, Back closes; Done commits (TV screen on, ask); phone tap still opens it. Not covered: ControlCard temperature, PrepareDialogs, ColorDialog, ModelsScreen, PrinterSetup search, PluginConfig, DesignPanel hex, K/ui/scad.
- 02:24 launched NATIVE2 opus/high ab55a158d2ae74157 (b17-NATIVE2, unread jni code) and WSA sonnet/medium a998a05abc6254997 (NOTES-b17-wsa.md; user lifted the WSA limit)
- 02:30 NET done: 11 fixes, head 51f69c67, picked into the work branch; 71 net tests pass on its branch. Untested: real printers, FTPS upload, MKS wait. Unfixed: Discovery.kt:37 failed resolve, FtpsClient.kt:26/:60 retry + socket leak, upload can't be cancelled, PrusaLink ATTENTION ends monitoring.
- 02:31 NATIVE2 done: 7 fixes (head eb66e03e), picked; host tests pass, .cpp uncompiled. Open: a Cancel while the slice waits behind another engine call is lost (OrcaEngine.cpp:610). 5h at 75 %: all running agents told to commit and report by 02:36.
- 02:32 WSA stopped early at 75 % usage: file import PASS on r631; all other checks NOT RUN (NOTES-b17-wsa.md). WSA has r631 and is still running, hidden.
- 02:32 CORE 12 fixes + SCAD 7 fixes picked; both UNCOMPILED on their branches (no Gradle slot). CORE's fuzz test sits uncommitted in its worktree. SCAD open: setDim/slideDim without held(), empty nested group, McpTools slider names. CORE open: OOM on conversion, converted models not in recents, restore failing midway, monitor after process death.
- DEV stopped early: FAIL MCP object_transform pos+rot = 2 undo steps; PASS no crash log; rest NOT RUN (NOTES-b17-dev.md). Side effect: 2 system profile updates installed on the SHIELD.
- 02:32 Gradle slots 5. Launching NET2 CORE2 SCAD2 UI2 (worktrees from HEAD), reviews REV-NET REV-READ REV-SCAD REV-MCP; COMB worktree = combined compile + tests.
- 02:34 LOGIN done (picked as c2facaf1; real sign-in + device untested). SET done (dc463edf, b03b1313 picked, unverified; left: saveBackup after process death, PluginPage dispatchScript quoting, PluginConfigDialog JSON). Launched NET2 a2c9ca2f143ed57e6, CORE2 a774cf5dd4b560f36, SCAD2 ae13ca835b7cee369, UI2 aed9a207d876fcc57.
- 02:35 CAMX SCENE RENDER MCP PREP continue to ~02:55; MCP also gets the one-undo-step and slider-name fixes. New worktrees SET2 NATIVE3 FUZZ HUNT1 HUNT2.
- 02:36 Wave 4: SET2 a63c1db9f0910e020 (sonnet/med), NATIVE3 aeeb3c055d8ec38c0, FUZZ ae81124108d5f1ac7, HUNT1 (update/engine/startup) ad9f5709d2e1d78d2, HUNT2 (Device tab/service) aeccd64bf5d78cb12, REV-NET af9d1ef45f4200096 (all opus/high; review -> NOTES-b17-rev-net.md), DEV2 SHIELD a78cbe6b5dedb929a, WSA2 a9c8c5a2900c1a5b2 (sonnet/med). Combined compile + all unit tests running in b17-COMB (e5cae2ca). User: autocompact now 300k; /clear cues still ignored.
- 02:37 Launched REV-CORE (NOTES-b17-rev-core.md) and REV-SCENE (NOTES-b17-rev-scene.md), opus/high, read-only.
- 02:37 Launching HUNT3 (OpenSCAD/sketch editor), ANR (Slice all ANR + plate_undo flake), TOWER (prime tower on round beds, open CONFIRM disconnect), opus/high.
- 02:38 CI 51296867917 (r633, 5a67b216) green. WSA2 asked to install it and run native checks a-g.
- 02:40 5h limit hit at ~02:39, window reset (0 %, weekly 61 %). 11 agents cut off, resumed: SCENE NATIVE3 HUNT1 HUNT2 HUNT3 FUZZ SCAD2 ANR DEV2 REV-CORE REV-SCENE. In the new window the 90 % stop applies again. Recents for converted files is fixed on b17-SCENE (a2844e28); CORE2 may duplicate it.
- 02:43 Wind down at 50 % usage. Picked SCENE 10, RENDER 7, MCP 16, PREP 2 (HEAD 45177e30; those authors may add more). COMB restarted there. REV-CORE done (NOTES-b17-rev-core.md): service stop races -> HUNT2, fitSketch rotation -> SCAD2, OFF wrap + glTF NaN -> CORE2.
- 02:45 Removed a stale build slot (left by a killed PREP build, no process held it). COMB runs at 45177e30, log $CLAUDE_JOB_DIR/tmp/comb.log; it covers SET's PrintDoctorTest, so SET's own queued run was stopped. Autocompact back to 130k.
- 02:47 NATIVE3 done, 5 fixes picked, C++ uncompiled (needs CI). Device checks: Cancel right after Slice then slice again; Simplify + Repair on a painted object; cut + undo; Clear painting on an unpainted object = no undo step. Left: ObnBridge.cpp print() resets g_cancel on entry; PlateData leak in save_project / export_gcode_3mf on an exception.
- 02:47 REV-NET done (NOTES-b17-rev-net.md): 4 findings -> NET2 (by 03:05).
- 02:49 Pushed 728bba31 (privacy scan clean, compileReleaseKotlin OK at 45177e30, unit tests still running). CI run: 51301328347 728bba31 in_progress.
- 02:49 ANR done, no commit: the trace shows main waiting on the WSA compositor (eglSwapBuffers), not on our locks; keep open as "WSA graphics stall, not reproduced". plate_undo flake: likely step 6 sends Ctrl+Z while the design editor is still open. Unapplied smoke.sh patch (insert before the step 6 loop: wait until app_state "Open:" has no "design editor", Back if needed; replace "kcomb 113 54; sleep 1.5" by MCP undo:{} and check "Undo: changed"); apply when no smoke run is active, then run smoke on WSA several times.
- 02:51 REV-SCENE done (NOTES-b17-rev-scene.md): items 1+3 -> SCENE, 2+4 -> MCP. Picked RENDER 1c22efc2 (after the CI push). Picked so far: SCENE to a2844e28, RENDER to 1c22efc2, MCP to 7970e193, PREP to 38c9726e, NATIVE3 all, LOGIN, SET. Device check: change a filament colour during Slice and Slice all.
- 02:54 COMB at 45177e30: compile OK, 876 unit tests, 4 failed; CI 51301328347 stopped at the same tests, so the NATIVE3 C++ is still uncompiled. All four were wrong tests (expected -0.0; data: URIs need Android's Base64), fixed on the work branch. Retest of those classes + compile queued, then push + CI.
- 02:56 HUNT1 done, 7 commits (updater, crash record, intents, secrets migration), picked. JVM tests pass on its branch. Device checks: Home during the install prompt then Install again; Recents relaunch; font-size change during startup; crash record filter.
- 02:58 UI2 done, 1 commit (b2a45d17), picked: D-pad scroll + keyboard-on-OK in 7 more panels. Nothing added for touch keyboard insets; not device-checked. Skipped: PluginConfigDialog, SketchEditor, Scad code editor.
- 03:00 SCAD2 done, 3 commits (1aa0bc6d 7f7737fe 42cae609), NOT picked: never compiled (no build slot). Left: McpTools.kt:1238/1308/1367 fitSketch needs rot = <design>.rot(shape), 1294 does not hold the group's other shapes (after MCP reports); a group whose position axis follows a slider can still shift.
- 03:02 PREP done (25ec1efc, 38c9726e: both picked earlier, compiled + tested in COMB 45177e30). Left: PreviewOverlay LayerSliders toInt -> roundToInt; flush dialog starts at zeros after a filament count change; Height range accepts From >= To. SCAD2's 3 commits picked after reading the diff. Stopped the redundant PREP / SCAD2 / COMB builds; one full COMB run (compile + all tests) at the new HEAD replaces them.
- 02:59 CAMX done, 3 commits (71ce2b22 a9b89bc2 d34e903e), picked (to 753ddcfa) after reading the diff; BambuReport.kt conflict resolved by keeping both sides. #99: only port 6000 was known; now RTSP over TLS (port 322) for X1/X2/H2/P2S. 17 mock tests pass on its branch. Untested: H.264 decoding, video view, stop/resume, snapshot, and the port 6000 camera after the refactor.
- 02:59 DEV2 done (SHIELD, r631): slice in background, cancel + slice again, kill during slice PASS. Not run: its checks 1-4 (need keys; no focus while the TV sleeps).
- 03:00 FUZZ done, 5 commits (4fcd0bc7 659e0ff6 78298c55 c231faef 23424999), NOT picked: never compiled. Coordinator runs its tests (log tmp/fuzz.log). The COMB run started 02:55 had its worktree moved mid-build (2500819f -> 753ddcfa): treat its result as a hint, rerun when the last branches are in.
- 03:03 MCP done, 18 commits, all picked (tip 164202c5); 21 Mcp tests pass on its branch. McpTools fitSketch follow-up from SCAD2 done by the coordinator (3 calls now pass rot). Left: PluginPage.kt:63 closePage scope, :57-61 early plugin messages lost; Plugins.kt:74/:142; MCP session set never shrinks, no JSON-RPC batch, no reply on OutOfMemory, preview_set raw error without layers. design_set text field shapes: McpTools holding of a group's other shapes on extra changes still open.
- 03:06 HUNT2 done, 5 commits (tip e757a0b9), picked after reading the diff; 4 rule tests pass, Android side untested. Left: monitor gives up after 6 missed polls; slow start can read as finished; failed Pause/Cancel from the notification is silent; one printer at a time. Its DeviceController findings -> DEVTAB (same agent, branch b17-DEVTAB).
- 03:06 HUNT3 done, 6 commits (tip ecd31912), picked after reading the diff; never compiled on its branch. Behaviour change: Back on a changed sketch keeps it like Done (one undo), Cancel drops it. Device checks: pinch, rotate with a sketch open, Back, number then Done (touch + remote), snippet scroll, out-of-date chip. Left: ScadDraft.lostBy compares code only; ShapeBuilder topOf/pathOf lost on rotation; open sketch lost on process death.
- 03:09 CORE2 done, 4 commits (tip 34b2aff4), picked after reading the diff; 108 of 112 tests pass, the 4 failures are the known wrong tests fixed in 5a76b272. Device check: a full backup + restore. Left: app killed during the swap can mix old and new files; OrcaCloud.writeSecret ignores errors; restore keeps user presets that are not in the backup although the dialog says replaced.
- 03:09 DEVTAB launched (HUNT2's agent, b17-DEVTAB): 5 DeviceController findings, incl. a print that could go to the wrong printer after a switch.
- 03:05 WSA2 done (r633: a, b, d, e pass; c, f, g and part 1 not run). TOWER, SCENE done, read and picked, with FUZZ and SET2's two commits: work branch 2ef3a113. Stopped the outdated COMB build and the leftover builds of TOWER and HUNT3 (covered by the combined run), freed 3 stale slots. COMB full run on 2ef3a113 started (tmp/comb4.log). 5h 32 %. Running: RENDER, NET2, SET2, DEVTAB.
- Leftovers TOWER: relayout doesn't shift wipe_tower_x/y on a printer change (OrcaScene.cpp:367); save writes the asked, not the used tower place (OrcaProject.cpp:195); originX/Y taken as the bed corner on centred beds (SceneController Center, Viewport plate snap guides, ScadController PlateSpot call, McpTools plate box).
- Leftovers SCENE: session save while the filament question is open (FileController:303); Save project clears "unsaved" on an edit during the copy; aligning several copies = one undo step each; sculpt stroke end dropped on tool change; shared file lost on activity recreation.
- 03:07 NET2's 9 commits read and picked before its test report (tip 428f135d).
- RENDER done: 8 fixes, all picked earlier (tip 1c22efc2); release compile green, 84 render tests pass (at cf1da98f). Nothing run on a device.
- Leftovers RENDER: shadow cut to the box on round beds (bedRects/drawShadow, shader change); EGL context loss leaves meshes empty (Viewport.kt must upload again after onSurfaceCreated); SvgRaster group fill-rule and stroke opacity; bedModels caches a failed read; applyPatch drops patches past 256.
- Device checks RENDER: round-bed corner tap; bed texture arriving in Preview; 3-to-2-finger pan (plate, shape builder); tower drag out and back; shadows on a multi-plate project; shape builder pinch keeps the selection; tap / double tap / drag on the lift dot.
- 03:14 NET2 done: 88 net tests pass at 428f135d, release compile OK (all 9 already picked). FUZZ tests: only the 4 known wrong tests fail (fixed in 5a76b272); damagedMeshoptFilesEndCleanly took 45 s under load, check. HUNT3 on its own branch: compile + 12 tests OK.
- Leftovers NET2: Moonraker on 7125 not found when port 80 is silently dropped (type the port); Duet cancel gives up after 30 s; two signed Bambu hosts still take the one obn session from each other; a command without a reply in 5 s counts as success. Nothing tried on a printer.
- 03:16 COMB at 2ef3a113: compile green, 941 unit tests, 0 failed. DEVTAB (3) and SET2 (2 more) read and picked, HEAD a5d57251. All agents finished. DEVTAB left: Reprint has no "different printer model" check; pollStatus: editing the connection while the tab is open can leave polling=false (reconnect every 1 s). SET2 left: failed plugin install leaves the downloaded file. Neither device-checked. Next: compile a5d57251, push, CI.
- 03:16 a5d57251 compiles; pushed 7dab2936 (allow list for two made-up serials); CI run 51307197253 (r635).
- 03:40 CI 51307197253 (r635, 7dab2936) success: compile, all unit tests, native C++ (NATIVE3 included). smoke.sh step 6 patched (MCP undo), not run yet. Installing on WSA, SHIELD, phone. Decided: docs/handoff stays public; notes hold decisions and reasons, no personal quotes and no unannounced plans.
- 03:38 r635 installed on WSA, SHIELD, phone (Success). 5h 40 %. Launched (under the 50 % line): WSA3 sonnet/medium a62145014d7644143 (smoke + r635 checks, NOTES-b17-wsa.md section "r635 (WSA3)"); then the last fix wave from 7dab2936, 20 min box: DEVTAB2 opus/high (DeviceController leftovers), TOWER2 opus/high (tower place, centred beds), NOTIF sonnet/medium (print monitor, plugin leftovers). SHIELD not rechecked: the TV sleeps, its open checks need key focus.
- Agent ids: DEVTAB2 acad8dcb3c9111c32, TOWER2 a55fa2a31fced9264, NOTIF af4be64d363d08a24 (branches b17-<id>, report by 04:00).
- 03:50 DEVTAB2 done: d92faa53 (reconnect), 57bd084c (Reprint model check), 01174b70 (Bambu full report); 23 tests pass, no device. Left: up to 5 s wait per print on a model without tray data.
- 03:52 DEVTAB2 picked (41237bc5 d7ca908c 11a0e4bc). TOWER2 done: 10caf8ee (tower follows a printer change), c591fa21 (save writes the shown place), b9bda7b1 (centred beds, PlateBox.kt); 20 tests pass, C++ needs CI. Device check: tower by hand, 256 bed -> smaller -> delta -> back, Undo; delta Center and snapping. Left: select_printer_locked skips relayout on an empty scene (OrcaEngine.cpp:258); McpTools footprint() from the origin.
- 03:55 TOWER2 picked (2901fe5a ae0f1581 c049181c). NOTIF done: fa56d2d0 21f39694 534bcdf6 (print monitor), a72131c3 64007b2d 280c98e5 (plugins); 13 tests pass, not on a device.
- 04:10 NOTIF picked, HEAD 85f38089; combined compileReleaseKotlin + all unit tests run (see next line).
- 04:12 Combined run at 85f38089: compile green, 976 unit tests, 0 failed.
- 04:14 Pushed fd3dd17d, CI run 51316062693 (r636).
- 04:08 WSA3 done on r635: smoke 8/8 twice, no FAIL; Simplify/Repair on a painted object, tower and others NOT RUN (NOTES-b17-wsa.md).
- 04:20 WSA shut down on request (memory needed elsewhere); r636 device checks move to the phone's hidden display, only while its screen is off.
- 04:35 CI 51316062693 (r636) green. Installed on SHIELD and phone (WSA is off). Phone checks wait for its screen to be off: smoke, tower by hand + printer change + undo, save/reopen, delta Center, Simplify/Repair on a painted object, STL round trip.
- 05:45 Blitz 17 closed: everything listed is on the work branch; what it left open is in the backlog ("Blitz 17/18 leftovers") or went to blitz 18.
