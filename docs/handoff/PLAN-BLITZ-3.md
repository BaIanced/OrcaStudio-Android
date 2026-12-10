# Blitz 3 (dynamic workflow; user asked 2026-12-08: "knock out as much as possible to hit our 5 hour cap")

Same roles, parallelism and close-out rules as `PLAN-BLITZ.md` (coordinator on Opus never implements; every code agent in a
worktree with its own `-Porca.buildRoot=C:/Users/Vince/build/orca-wt-<id>`; WSA one agent at a time; max 8 agents, about 4
Gradle compiles at once; privacy scan before push; no AI lines in commits; no prints; **no main merge**; no Fable dispatch).
Dynamic = refill a free slot from the queue as soon as an agent finishes. Base for every agent: branch tip e998671 (old
worktrees were once cut from a stale commit: each agent starts with `git reset --hard e998671` in its own worktree).

Model fit: sonnet/high = Kotlin fixes and features; sonnet/medium = WSA device checks, small UI moves; haiku/low = mechanical
edits and tests; Opus only after 2 failed tries (none planned). Local Qwen = log summaries / translation drafts only.

## Claude's calls for this run (design deviations pre-approved; ask at close-out)
- T-074 (ANSWERS 50): the "+" Add button gets the word label **"Add"**; D6 kept (No thanks, x and Finish all end the offer;
  restart from More).
- Duplicate: the copy gets its own sliders named `W_2`, `D_2`... (case kept, `_2` suffix) instead of `w`.

## Queue (top first; deps in brackets)
- [ ] G1 sonnet/high: T-074 guided first part, all of `docs/design/GUIDED-FIRST-PART.md` (3 commits as the spec splits them)
      plus the "Add" word label. JVM tests for GuideSample (hole) and guideStep.
- [ ] F1 sonnet/medium: B2 popup long-press opens the object menu beside the popup, not under the finger (backlog first line).
- [ ] F2 sonnet/high: design tag survives `object_sculpt` / `object_deform`: a sculpted design object must not reopen on the
      old shape (clear the tag, or open as mesh); JVM test if the path allows.
- [ ] F3 sonnet/high: Edit shape on a huge mesh hangs >2 min while a slice runs (roomBegin waits for the engine): cancel or
      interrupt the slice on room entry, with a short note if the slice was dropped.
- [ ] F4 sonnet/medium: undo / redo of a delete can land the object on an off-view plate: camera follows (same framing the
      import path uses).
- [ ] F5 haiku/low: Duplicate slider names (`Dim.ident`, ShapeModel.kt:203; ShapeController duplicate) per Claude's call +
      JVM test; JVM test for the `setFeatureLevel` drop branch (AppViewModel.kt ~597-606).
- [ ] C1 coordinator: dispatch `android-apk.yml` on `claude/t003-upstream-bump` with `allow_no_openscad=true` (native
      compile check of the upstream bump); one background watch; result -> backlog line.
- [ ] D4 sonnet/medium (WSA, debug of e998671): unchecked list: A1 nearest free spot (centre taken), on-screen Duplicate,
      A4b mid-origin mesh wrap (no "below the bed"), close() flush dialog, Assemble "Update on plate" button, edge short
      list rows follow the selection; then smoke-rel 8/8 on the release app (r585 if on WSA).
- [ ] T1 sonnet/high [none]: pinch / two-finger injector for the VD (debug-only hook or MCP tool that dispatches synthetic
      multi-pointer MotionEvents), documented in the tools repo; then D5.
- [ ] D5 sonnet/medium [T1, WSA free]: plate shrink checks: pinch / pan, ortho, landscape, fit() with SCALE_FLOOR.
- [ ] O1 sonnet/medium: shape builder optional: OpenSCAD-available flag hides resize handles; ShapeRow error icon.
- [x] L1 CANCELLED (user 2026-12-08: no German strings; English only from now on).
- [ ] M1 coordinator [G1, F1-F5, O1, L1 done]: cherry-pick onto the branch, one compile + JVM run on the merged tip.
- [ ] D6 sonnet/medium [M1, WSA free]: debug of the merged tip: F1-F4 on device + the guide walk (start, 3 steps, Pick it
      for me, x ends it, restart from More).
- [ ] CI coordinator [D6]: privacy scan, push, one `android-apk.yml` dispatch, unzip-check libopenscad.so, install on the
      phone (launch) + WSA.

## Close-out (keep 15 min)
HANDOFF: verified -> archive, pending -> backlog, NEXT line. One AskUserQuestion (max 4): merge the branch to main (edge
short list + this run); T-074 "Add" + x rule OK; bounding box at Simple; adopt the T-003 upstream bump (C1 result).

## Not in this run
Phone verdict walk, pins, printer items, C-12, rename, history rewrite, Fable gates, Opus-tagged core items.

## Run log
- 2026-12-08 T+0: C1 = run 48237892967 (bump branch's older workflow has no allow_no_openscad input; dispatched plain).
  Running agents (worktrees under `.claude/worktrees/`, build dirs orca-wt-<id>): G1 (sonnet/high), F1 (sonnet/medium),
  F2 (sonnet/high), F3 (sonnet/high), F5 (haiku/low), D4 (sonnet/medium, WSA), F4 (sonnet/medium). Waiting: T1, O1, L1
  (L1 after M1: G1 and F3 add de strings). After /clear: find their commits with `git worktree list` + `git log -3` there.
- C1 FAILED (run 48237892967): deps configure, `src-orca/deps/FREETYPE/FREETYPE.cmake` gone at 2aeb1488 (Android deps
  CMakeLists.txt:143). C2 sonnet/high running: adapt the Android deps CMake on the bump branch (static check), then
  coordinator pushes + redispatches.
- Picked onto the branch (compile + JVM green in each worktree, NOT device-checked): F4 -> d607c22 (undo/redo on another
  plate selects + frames it; SceneController.revealPlate), F3 -> 9e17da2 (Store.stopSliceForEdit before roomBegin /
  makePart / Sculpt + Edit mesh; 20 s bound), F5 -> d67e6cd (Dim.ident keeps case, W -> W_2; drop-branch JVM test
  skipped: AndroidViewModel, pure part already covered). Launched T1 (sonnet/high, base 9e17da2), O1 (sonnet/medium).
- F1 -> 0e8eb248 (long-press menu anchored at the popup edge, level with the row, side with 280 dp room; MenuTree
  object.details read OK, unchanged). Next after G1: R1 sonnet/medium review of e998671..tip for bugs, then L1, then D6.
- F2 -> 0e66ed6a (AppViewModel.dropDesignTag before MCP deform/sculpt/mesh_edit/hollow/blend + in-app gaps; tag drop =
  its own undo step; Kotlin only). F2 follow-up running (same agent): cut, simplify, repair, boolean, split, replaceMesh.
- F2b -> cbd77a06 (cut/simplify/repair/boolean/split drop the tag; MCP has none of these; replaceMesh = builder update,
  kept). R1 sonnet/high read-only review of e998671..cbd77a06 running.
- T1 -> picked (debug-only MCP `debug_gesture` pinch/pan2/twist, src/debug + release stub; call:
  `mcpao.sh 'debug_gesture:{"kind":"pinch","from_span":200,"to_span":400}'`; 6 JVM tests in src/testDebug). D5 waits on WSA.
- O1 -> picked (ScadController.openscadAvailable flips false on the first notInBuild render: resize handles hidden;
  per-shape shapeFailures -> ShapeRow error icon + Tip; 490 JVM 0 fail).
- D4 DONE (WSA VD, debug e998671): 1 nearest free spot + design name PASS (via "Add as new"); 2 Duplicate PASS; 3 mid-origin
  wrap no "below the bed" PASS; 4 close() flush dialog PARTIAL (render 0.2 s, dialog never caught); 5 Update on plate =
  forced re-render, scale kept PASS; 6 edge short list PASS ("Shape" label, not "Add shape"); 7 smoke-rel r577 8/8 on retry.
- R1 review: 6 findings (tag dropped on failed/no-op ops; reveal vs lastDelete + GL race; stopSliceForEdit too late in
  setTool/confirmFreeze/dropDesignTag; chip menu width source; Dim.ident `PI`; dropDesignTag name match).
- G1 DONE in worktree (bfb5128a, 28bda520, 3c8ce9dc; 511 JVM 0 fail; "Add" label, German "Neu"). bfb5128a -> d2a7a8ae;
  28bda520 conflicts in values-de: FX1 sonnet/high (base d2a7a8ae) picks G1 2+3 and fixes R1 1-6. Then D5/D6 combined.
- C2 -> 57608771 pushed to claude/t003-upstream-bump (inline FREETYPE recipe; expat dropped from core deps_src loop);
  C3 = run 48242318713. Expected next failures: deps (OpenCV 4.14, CGAL 6.2.1, OCCT patches), then plugins.cmake
  (7 new upstream plugin sources, Android plugin replacements vs new headers).
- FX1 -> aa0bfa28 f60a7563 (G1 2+3), f89eb93e (reserved slider names), 02cef13d (chip menu by CanvasBounds), b2601929
  (R1 1/2/3/6: tag drop only for mutating ops + undone on failure; reveal waits for the GL plate; stopSliceForEdit first).
  Agent: 523 JVM 0 fail, compile release + debug 0. New: ray-less mutating MCP mesh_edit on a design object -> ToolError.
  D5 (WSA, debug d2a7a8ae: gestures, plate shrink, F1/F3/F4/O1) running; L1 haiku (base b2601929) running.
  NEXT: D6 on WSA [D5 done] = guide walk + FX1 items on the tip; then push + APK dispatch + phone install.
- L1 stopped (user: no German strings).
- D5 DONE (WSA VD, debug d2a7a8ae): 1 debug_gesture PASS (pinch/pan2 move the camera; twist = no camera change);
  2 plate shrink PASS (panel up, perspective + ortho, double-tap frames the visible plate, landscape side panel);
  3 F4 PASS (undo on off-view plate 2 switches + frames it; undo on the visible plate keeps the camera);
  4 F1 PASS (menu beside the popup, nothing under the finger); 6 O1 PASS.
  **5 F3 FAIL:** weirdThingImadeSculpting.stl (830k tris), Slice, Edit shape ~20 s in: toast "Slicing stopped..." but the
  slice stayed at "Slicing mesh 5 %" 7+ min (~1400 % CPU, then 0 %); orca-engine still in OrcaNative.slice
  (Engine.kt:342, state S, slic3r_tbb idle; WSA libhoudini); "still stopping" forever, edits blocked, force-stop needed.
  NEXT F3b (sonnet/high, WSA): does the plain Cancel button during "Slicing mesh" wedge the same way (pre-existing
  native cancel gap vs the F3 repeat-cancel loop)? Then fix: native interrupt check in the slicing-mesh stage (patch) or
  stop re-sending cancel; and make "still stopping" recoverable (no edit lock). Phone repro if WSA-only.
- C3 (run 48242318713): Android deps BUILT (FreeType fix works; deps cache should be saved); native core fails:
  `src-orca/src/slic3r/GUI/I18N.hpp:1:10: 'wx/string.h' not found` (an upstream file the core now compiles pulls in a
  GUI header: plugin/PluginFsUtils.cpp + PluginLoader.cpp, as C2 predicted). NEXT C4 sonnet/high on the bump branch: find the including source (log of this run), stub or drop it.
- 2026-12-09: F3b sonnet/high (WSA, worktree, base b2601929) + C4 sonnet/high (c2-bump worktree, pushes + redispatches) running.
  D6 waits for F3b (WSA).
- C4 -> 049f6de5 pushed to claude/t003-upstream-bump (gui_stub I18N/format.hpp for orca_plugins; Android replacements for
  PluginHostPresets/PluginHostTools; new GUI-free upstream plugin sources added; audit API renames). Static only.
  C5 = run 48251939310. Predicted next: compile errors in new plugin files / PythonScriptRunner, orca_jni API drift, link.
- C5 (run 48251939310) FAILED later: plugins compile now; orca_jni API drift (OrcaExtras.cpp:168-174 PrimitiveParams /
  make_primitive gone; OrcaScene.cpp:1415 ModelInstance::auto_drop gone). C6 (same agent) fixing + redispatch.
- C6 -> c3836cea pushed (local make_brep_primitive via BRepPrimAPI; auto_drop now on ModelObject). C7 = run 48255744662.
- F3b DONE -> 32c6b304 (patch 0006-slice-cancel-per-layer: TriangleMeshSlicer.cpp:1629/:1689 mask `line_idx & 0x0ffff`
  only checked layer 0; apply --check OK, native UNTESTED), 1740a402 + ec53250f (Kotlin: engineStuck notice "Slicing will
  not stop yet" + Restart app via RestartActivity in a :restart process; session saved before every slice). Device-checked
  (WSA VD, 830k file): plain Cancel ALSO took ~8 min (pre-existing native gap, not F3); notice + restart + session restore
  PASS. Not tested: patched cancel latency, Edit shape mid-slice on a patched build. Risks: auto-slice on dense meshes
  blocks edits (size cap idea -> backlog), restart can lose edits after the last save.
  C7 (bump branch) = run 48255744662, watched in background before the /clear: re-check with `gh run view 48255744662`.
  NEXT: D6 (sonnet/medium, WSA, debug of the branch tip): guide walk + FX1 items (R1 fixes) + F3b notice; then merged-tip
  compile + JVM, privacy scan, push, APK dispatch (unzip-check libopenscad.so, F3b patch check on device), phone install.
- C7 (run 48255744662) FAILED: OrcaProject.cpp:479 call needs 5 args now; generated OptionTogglesGenerated.cpp (toggle
  extractor vs new upstream ConfigManipulation: wxString, BELT_BRIM_*_TILT_DEG, 4-arg toggle calls). NEXT C8 sonnet/high on
  the bump branch (worktree agent-a882a914c430397fa, branch c2-bump): fix the toggle generator + OrcaProject.cpp, redispatch.
- 2026-12-10: D6 sonnet/medium (worktree, base ba198fa2, build dir orca-wt-d6: merged-tip compile + JVM, then WSA guide walk +
  FX1 items + F3b notice) and C8 sonnet/high (c2-bump worktree: OrcaProject.cpp:479 5 args + toggle generator, push,
  redispatch, up to 3 rounds) running. After both: privacy scan, push, APK dispatch, phone install, close-out questions.
- D6 DONE (WSA VD, debug ba198fa2; merged tip compile 0, JVM 523/0): guide offer, "Add" label, step 1, real hole tap,
  x (step + finish), No thanks (guide_done=true), restart from More PASS. **FAIL: "Pick it for me" in the Edit room selects
  nothing (app_state `PICK hole=none` in the room, hole=3.00 outside); TYPE step does not advance in the room.** FX1/R1 all
  PASS (tag drop on sculpt/bend, failed op keeps tag, undo frames plate 2, W_2/D_2, PI -> PI_2 in UI; MCP dim_set accepts
  bare PI; bend amount 0 still refines + drops tag). F3b notice + Restart app + session restore PASS. Unexplained: first
  "Add as new" from Make added an extra "Plate.stl". Gotcha: release prefs `coach_dismissed=true` hide the offer.
  G2 sonnet/high (worktree, base 3a39b167, orca-wt-g2) running: in-room hole measure + Plate.stl hunt. Then D7 = WSA recheck
  of the PICK/TYPE steps, then push + APK + phone.
- G2 -> 09ecf50b picked (guide hole measured on the room's build ids: engine writes -1000-v for the build object,
  OrcaScene.cpp:594; guideSelectionIds in Guide.kt; JVM test). Plate.stl: no bug found (likely the first auto-placed object
  named after its only shape, PlateSpot.kt:43-46). NEXT: D7 sonnet/medium WSA recheck of PICK (Pick it for me + aim) and
  TYPE advance in the room on the tip; C8 (bump branch) still running; then push + APK + phone + close-out.
  Merged tip 5b75f423: compileReleaseKotlin EXIT 0, JVM 524/0.
  D7 sonnet/medium (worktree, base 37adca92, orca-wt-d7) running: WSA recheck of guide PICK/TYPE in the room.
- C8 -> ae47406c + 39958483 pushed (toggle reasons 4th arg, wxString stand-in, BeltBrim constants, L() stand-in, set_sync_info_and_save). C9 = run 48622101174 (APK, bump branch) in progress. D7 agent running (worktree agent-aa6ca4bd30a8ac93c).
- 2026-12-10: blitz 4 drafted (PLAN-BLITZ-4.md); starts after this run's CI step if context < 120k; this run's close-out questions move to blitz 4's.
- D7 DONE (WSA VD, debug 5b75f423): guide PICK (Pick it for me -> 64 selected, aim pitch 60 at the hole), TYPE 3.4 + Enter advances, FINISHED after auto-slice: all PASS. Seeded 3-plate session with dense.stl hung 'Loading model' 8+ min (auto-slice of dense plates; H5 covers it). CI step next.
- CI: pushed 7efa582d (privacy clean); APK run 48629218248 dispatched. Then: unzip-check libopenscad.so, install phone (launch) + WSA, then blitz 4 continues (already running).
- C9 (run 48622101174, bump branch 39958483) GREEN: T-003 upstream bump compiles + links for Android. Next (blitz 4 C10): install that APK on WSA, smoke-rel 8/8.
