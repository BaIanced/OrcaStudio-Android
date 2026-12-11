# Blitz 4 (dynamic workflow; drafted 2026-12-10, user: "run it after 3 automatically if context is below 120K")

**Start rule (user, 2026-12-10):** when blitz 3's CI step is done (push, APK, phone + WSA install), check the context.
Below 120k tokens: start blitz 4 at once, no question. At or above 120k: write the state, /clear + /next cue, and blitz 4
is the first item after the clear. Blitz 3's close-out questions move into blitz 4's close-out (one question set at the end).

Same roles and rules as `PLAN-BLITZ.md` / `PLAN-BLITZ-3.md`: the coordinator (Opus) never implements; every code agent works in a worktree
with its own `-Porca.buildRoot=C:/Users/Vince/build/orca-wt-<id>` and starts with `git reset --hard <base>`; one WSA agent
at a time; max 8 agents, about 4 Gradle compiles at once; privacy scan before push; no AI lines in commits; no prints; **no
main merge**; no Fable dispatch; English only (no values-de work). Base = 5b75f423 (blitz 3 code tip; D7 fixes get cherry-picked over).

Model fit: sonnet/high = Kotlin fixes and native patches; sonnet/medium = WSA device checks, small UI moves; haiku/low =
mechanical edits, tools, tests; Opus only after 2 failed tries.

## Queue (top first; deps in brackets)
- [ ] H1 sonnet/high: shape builder hunt2 #4: sketch Done resets a resized box (keep the resize). JVM test if the path allows.
- [ ] H2 sonnet/high: hunt2 #7 stale facePick after a shape change; #9 same-name STL re-import reuses the old mesh.
- [ ] H3 sonnet/medium: hunt2 #19: duplicate shares the original's sliders (copies keep `bind`): give the copy its own
      sliders (names already `W_2`, F5) or unbind; JVM test.
- [ ] H4 sonnet/high: `ScadController.editMesh` calls `open(newDesign=false)`; a stale shape draft makes `placeShapes()`
      drop a stray object (backlog, T-053). Also: editMesh export failure leaves an empty editor.
- [ ] H5 sonnet/high: auto-slice on dense meshes blocks edits (blitz 3 F3b risk): size cap (triangle count) above which
      auto-slice waits for an explicit Slice; short note in the panel.
- [ ] N1 sonnet/high: native T-005: `write_preview` (OrcaEngine.cpp) lacks an `m_interrupt` check: cancel ignored after
      ~7 s of a huge slice. New `android/patches/src-orca/*.patch` (or the jni side if OrcaEngine.cpp is ours); `git apply
      --check` + static read; native result only from the CI build.
- [ ] U1 sonnet/medium: focus room Reshape card covers the lower view on a narrow portrait screen (T-055 f3); Settings
      Experimental section off-screen until "Printers & presets" is collapsed (T-055 f6).
- [ ] U2 haiku/low: failed OpenSCAD run clears the old log; bounding-box-at-Simple stays a user question (no code).
- [ ] T2 haiku/low (tools repo): fold `smoke-rel.sh` into `smoke.sh` as a PKG option, commit the untracked tools scripts,
      fix b2-ab-shots.sh "app did not close" (Back no longer closes the app on the VD).
- [ ] C10 coordinator [blitz 3 C9 result]: T-003 bump branch: if C9 failed, one sonnet/high fix round per failure, up to 3
      rounds; green -> install that APK on WSA only and run smoke-rel 8/8 (answer for the adopt question).
- [ ] D8 sonnet/medium (WSA, release APK from blitz 3 CI): F3b patch: Cancel latency on the 830k file (`0006`), Edit shape
      mid-slice; tower "no free spot" message; paint layout C chips; failed OpenSCAD log; Measure ring-to-ring + hole rim;
      force-stop mid-save -> "last session could not be opened" bar; shape builder: slider undo, Customizer routing,
      editMesh in rooms, push/pull arrow after faceD reset, close() flush dialog (slow render).
- [ ] M2 coordinator [H1-H5, N1, U1, U2]: cherry-pick, one compile + JVM run on the merged tip.
- [ ] R2 sonnet/high read-only [M2]: review blitz-4 range for bugs; fixes as FX2 (sonnet/high).
- [ ] D9 sonnet/medium [M2/FX2, WSA free]: debug of the merged tip: H1-H5 + U1 on device.
- [ ] CI coordinator [D9]: privacy scan, push, one `android-apk.yml` dispatch, unzip-check libopenscad.so, check N1 on
      device (cancel latency), install on the phone (launch) + WSA.

## Close-out (keep 15 min; also carries blitz 3's)
HANDOFF: verified -> archive, pending -> backlog, NEXT line. One AskUserQuestion (max 4): merge the branch to main (edge
short list + blitz 3 + blitz 4); T-074 "Add" label + x rule OK; bounding box at Simple (default off, or an exception);
adopt the T-003 upstream bump (C9/C10 result).

## Not in this run
Phone verdict walk, pins, printer items, C-12, history rewrite, Fable gates, Opus-tagged core items (sculpt symmetry, build
workspace, Snapseed plan, OrcaMesh M1-M4, Assemble A3/A4), patch 0001 rebase, licence rows, Muse readers, modifier-key checks.

## Run log
- 2026-12-10 T+0 (user: "dynamic workflow"): started early in free slots while blitz 3 D7 (WSA) + C8 finish. Launched H1, H2, H3, H4, N1 (worktrees, base 5b75f423). Waiting: H5, U1, U2, T2 (refill as slots free); D8/D9 after blitz 3 CI.
- N1 -> c1d01b3a (b4-n1): T-005 was already fixed (9412047, Preview.cpp move loop polls m_interrupt); added polls inside label_layer (depth-label colouring per layer, Preview.cpp ~125/140/157). Static only; view_gcode path passes no interrupt (unchanged). Launched H5.
- T2 DONE (tools repo, 9 commits 1074a33..fb76c30, not pushed): smoke-rel.sh + helpers + t0xx scripts tracked; b2-ab-shots finish() force-stops (restart_app keeps Back for the onStop save). Skipped: smoke/expected.json, cube20.stl (gitignored), dumps. C8 DONE (C9 green). U2 + U1 running.
- U2 -> 56373ea4 (b4-u2): render()/renderMesh() clear the old log at start (ScadController.kt:686/:860); JVM 524/0 (task is testDebugUnitTest, not testReleaseUnitTest). Blitz 3 r592 (run 48629218248, 7efa582d) GREEN, libopenscad.so in; installing on WSA + phone (.20).
- r592 installed on WSA (release). Phone NOT reachable (.20:5555 connect timed out, not in mDNS): install r592 when it shows up (APK: gh run download 48629218248).
- U1 -> 910d039a (b4-u1): Camera.bottomInset centres the model above the Reshape card on narrow portrait (Camera.kt:52/~306, ToolPanel onHeight, PrepareOverlay ~303-311); picking/gizmo share the matrix. (b) Experimental already fixed in base (3ce4c90e). JVM 524/0; D9 must check the model sits above the card + taps/orbit land.
- D8 sonnet/medium running (WSA VD, release r592: cancel latency 0006, Edit shape mid-slice, tower no-spot, OpenSCAD log, Measure, force-stop mid-save, builder checks, smoke-rel). Still running: H1 H2 H3 H4 H5. Next: M2 cherry-pick (N1 c1d01b3a, U1 910d039a, U2 56373ea4 + H1-H5) -> compile + :app:testDebugUnitTest -> R2 -> D9 -> CI. Gradle note: unit tests = :app:testDebugUnitTest (no testReleaseUnitTest).
- /clear cue at ~115k context. After /clear: H1-H5 + D8 may still be running; their commits are in worktrees .claude/worktrees/b4-h1..b4-h5 (branches b4-h*; check `git -C .claude/worktrees/b4-hN log -2` vs 5b75f423); a finished agent's report also arrives as a message. Then M2.
- H1 -> 39cd0b5e (b4-h1): setSketch always fitSketch(keepScale=true) (ShapeController.kt:622; exact-bounds gate lost the resize on any edit/jitter); box keeps its stretch ratio to the drawing; JVM 525/0. Left: sweep sketches + setPath/setRevolve still reset a resize. Build tip for agents: -Pkotlin.compiler.execution.strategy=in-process -Dorg.gradle.jvmargs=-Xmx4g (shared daemon hung 40+ min).
- H5 -> 7c7eec96 (b4-h5): AUTO_SLICE_MAX_TRIANGLES 300k (ui/AutoSliceCap.kt), SliceController.autoSlice:162 gate, manual Slice ungated, SliceButton 2nd line 'Large model: tap Slice to start'; AutoSliceCapTest 4/0 (full suite not run: M2 covers it).
- H2 -> e977e309 (b4-h2): stale face pick: Customizer slider path (onShapesChanged + pickStale), late async lookup (pickGen), lagging render (pickFits), arrow swap mid-drag ends the drag (PlateView faceArrow setter). #9 same-name re-import NOT reproducible (content-hash names since eaf991c6). FacePickStaleTest 8; JVM 532/0.
- H3 -> 34ef713b (b4-h3), test only: duplicate already copies sliders (6d7807ac, ShapeModel.kt ~296-320); new test W/PI -> W_2/PI_2 independent. JVM 525/0. NOTE: H1 and H3 both add a test to DuplicateAndSketchFitTest.kt: expect a merge conflict at M2.
- H4 -> f88259f9 (b4-h4): editMesh hold released in try/finally (only if it took the hold), any exception/cancel no longer leaves buildHeld on; failed wrap pushes the editor's design; tmp cleanup NonCancellable. Stray object + empty editor already fixed in base (36bce988). JVM 524/0. All code agents DONE; only D8 (WSA) running. NEXT: M2 (cherry-pick N1 U1 U2 H1-H5; conflict DuplicateAndSketchFitTest H1/H3; U2 + H4 both touch ScadController.kt).
- D8 DONE (WSA VD, release r592; host had 0.4 GB free RAM from the user's ComfyUI, WSA restarted twice): smoke-rel 8/8 (81 s). 1 FAIL: patch 0006 no visible effect, 830k file stays 'Slicing mesh 5 %' >18 min after Cancel (notice shows; Edit shape N/A on STL). NEXT for cancel: native digging = Opus (2 tries failed: F3b 0006 + N1 preview polls); find where 'Slicing mesh' really spends its time. 2 PASS tower no-free-spot text. 3 NOT DONE (typing into the code field didn't land). 4 PARTIAL ring snap 'Circle Ø 10.00' OK, 2nd point never registered (ring-to-ring unverified; possible bug). 5 save is atomic (tmp+rename), no bad-session bar (needs a corrupt file). 6 NOT VERIFIED (no slow render). Gotchas: orca-vd.sh restart -> stop, wait 3-5 s, start (scrcpy avformat crash); Edit as code turns the draft hand-written and breaks smoke builder_hole.
- M2: cherry-picked N1 U1 U2 H1 H2 H3 H4 H5 onto the branch cleanly (no conflicts; tip 32725f30); compile + :app:testDebugUnitTest running (log C:/Users/Vince/build/m2-b4.log). R2 (sonnet/high, read-only) launched in parallel. D8 cancel FAIL -> backlog [Opus] native digging, not in this blitz.
- M2 DONE: merged tip compileReleaseKotlin + :app:testDebugUnitTest EXIT 0, JVM 538/0. R2 running.
- R2 DONE: 1 high PLAUSIBLE (H2 faceArrow setter ends MeshEdit extrude drags: meshEditSel swap/version bump mid-drag -> zero-height extrude), U2 cached code Render wipes the preview log (CONFIRMED), H2 pickGen only bumped with a pick present (low), H4 boolean hold can release a later sketch's hold (low), N1 dense-cell inner loop unpolled (low). Clean: U1 (same matrix for draw/pick), H1, H3, H5 (manual Slice ungated). FX2 sonnet/high (worktree) fixing all 5. Next: FX2 -> cherry-pick + compile/JVM -> D9 -> CI.
- FX2 DONE (agent worktree, 540/0 on identical code): 2e4889f2 FaceArrow.endsOnSwap (MeshEdit arrow false) + FaceArrowSwapTest; e21a4ce4 log cleared only before a fresh client.render (renderMesh keeps the merge log); d2f374ee pickGen bumped on any design change; a2da9205 holdTaken owner check in editMesh finally; 5880f1dd Preview.cpp pair-loop poll every 4096. Cherry-picked clean, tip 616138c0. D9 sonnet/medium running on WSA VD (debug of 616138c0: H1 H2 FX2-1 mesh extrude, H4, H5, U1, U2, smoke). Next: CI (privacy scan, push, android-apk.yml dispatch, unzip libopenscad.so, cancel latency on device, phone + WSA install) -> close-out.
- /clear cue at ~73k. After /clear: D9 may still be running (its report arrives as a message); if no report shows up, re-run D9 with the same checks. Then CI.
- D9 DONE (WSA VD, debug of 17f60658 = 616138c0 + docs): H1 PASS (UI sketch Done keeps W=44, box 55x35; MCP sketch_set still resets XY scale, different path McpTools.kt), FX2-1 mesh extrude PASS (10->13 mm, undo on), H4 PASS (no stray object, Shapes tab not empty), H5 PASS (480k tris no auto-slice, 2nd line shown, manual Slice works), U1 PASS (cube above card, sculpt + orbit land), U2+FX2-2 PASS (render keeps echo, new error replaces old log), smoke 8/8 97 s, no crashes. H2 NOT DONE (face-pick outline invisible in shots/tree; JVM-tested only). Privacy scan clean. CI next.
- CI: pushed aede7537; android-apk.yml run 48691401345 dispatched. Next: green -> unzip libopenscad.so, install WSA + phone, cancel latency check (N1) -> close-out.
- SPUN DOWN 2026-12-10 (user): blitz over; close-out written (archive, backlog 'Blitz 3/4', HANDOFF NEXT). CI run 48691401345 continues as normal work.
