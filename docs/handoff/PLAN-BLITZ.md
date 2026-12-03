# Blitz run (written 2026-12-03, run it on the next /next; ~80 min of wall time)

Goal: as many verified steps as possible in ~80 minutes, with no user input until the close-out. Speed over usage
savings, but **no Opus where Sonnet or Haiku does the job as well.** All handoff rules still apply (privacy scan before
every push, no AI lines in commits, no prints, no main merge, no Fable dispatch).

## Roles
- **Coordinator = the /next session on Opus** (user OK'd 2026-12-03). It never implements: dispatch, merge the agent
  branches, settle conflicts, check each `done when`, commit, tick this file. Small reads only (grep, not whole files).
- **Agents:** sonnet/high = Kotlin and native fixes; sonnet/medium = WSA device checks and licence rows;
  haiku/low = mechanical edits. **Opus only for P3 (T-003 rebase).**

## Parallelism rules
- Every code agent: `isolation: worktree`, `run_in_background: true`, **its own build dir**: add
  `-Porca.buildRoot=C:/Users/Vince/build/orca-wt-<id>` to every gradlew call (the default root is shared, and two
  builds there clash). Compile: `cd android && JAVA_HOME="/c/Program Files/Java/jdk-22" ANDROID_HOME='D:/android_sdk'
  ./gradlew --console=plain -q -Porca.buildRoot=... :app:compileReleaseKotlin` (read the exit code). JVM tests: the same
  env plus `PATH="${PATH//\"/}"`, task `:app:testDebugUnitTest`. Missing `android/local.properties` in the worktree:
  copy it from the main checkout.
- Agents commit in their worktree and report the commit hash, cause (file:line), fix, and compile/test results. They
  never push, never touch the WSA (except D1/D2), never edit `docs/handoff/`.
- **WSA = one agent at a time** (D1 now, D2 later).
- At most 8 agents running at once (60 GB RAM; about 4 Gradle compiles at once is fine).

## Wave 1 (T+0, all at once)
- [x] A1 (5cbabdb; PlateSpot.nearestCentre, name = only solid shape if unnamed; JVM) sonnet/high: design_to_plate puts the part at plate x 10.5 (front-left edge; a resize grows it past the plate):
      place it at the plate centre or the free-spot finder; the plate object is named "New part.stl" instead of the
      design's name. JVM test for the placement.
- [x] A2 (6d7807a = #19 Duplicate copies sliders; #4 already fixed by eaf991c setSketch keepScale) sonnet/high: hunt2 #4 (sketch Done resets a resized box) + #19 (Duplicate shares sliders with the original).
- [x] A3 (201a1f1: facePick cleared on load/close/detach + editMesh holds builds during export; #9 STL + most of #7 already fixed by eaf991c; source-checked) sonnet/high: hunt2 #7 / #9 (stale facePick; same-name STL re-import) + backlog: `ScadController.editMesh` ->
      `open(newDesign=false)` with a stale draft drops a stray object.
- [x] A4 (12c8e2a fit notes, 269d273 card cap, 3ce4c90 presets collapsed, ef0cdea frame floor; source-checked) sonnet/high: backlog UI: false "N mm below the bed" Fit warning after wrapping a mesh whose origin is mid-height;
      Reshape card covers the lower view on a narrow portrait screen; Settings Experimental section off-screen until
      "Printers & presets" is collapsed; double-tap frame with the panel up should fit the visible plate.
- [x] A5 (9b395f3 -> branch; smoke.sh PKG option, smoke-rel.sh = wrapper; both untracked in the tools repo, sh -n only) haiku/low: delete `DeviceState.selectedPrinterKeys` (0 callers); fold `~/orca-android-tools/smoke-rel.sh`
      into smoke.sh as a PKG option.
- [x] P1 (5ac3f74 -> 9412047; fix in android/core/jni/Preview.cpp, app code, no patch; CI compiles) sonnet/high, T-005: `write_preview` (OrcaEngine.cpp) lacks an `m_interrupt` check, so Cancel is ignored
      after ~7 s of a huge slice. Ship it as `android/patches/src-orca/*.patch` (src-orca stays unmodified); done when
      `git apply --check` passes on a clean src-orca. CI compiles it.
- [x] P2 (4ad1c35; 57 confirmed, 11 changed, 2 UNCONFIRMED with reasons; android-v link fallback) sonnet/medium, T-010: confirm the 59 UNCONFIRMED rows in THIRD_PARTY_NOTICES.md against each dependency's
      licence file (row confirmed, or the reason it can't be).
- [x] P3 (9270415 on branch claude/t003-upstream-bump, parent = bot bump de64e74 -> OrcaSlicer 2aeb1488; all 5 patches apply there and on 77e5424, NOT on the current pin f8dd560 (they already apply there); not merged: adopting the bump is the user's call) opus/high, T-003: rebase `0001-paint-depth-layers` onto current upstream (fails at MultiMaterialSegmentation.cpp:1254),
      then 0002-0005; done = `git apply --check` passes, or the exact conflict is written up. Hard stop at T+55.
- [x] D1 (PASS: paint C chips, failed-run log clear, tower no-free-spot, ring-to-ring + hole rim, Assemble update (button effect unobserved: edits apply live), T-044, mid-save cut restore (simulated), Undo/Redo dim look (visual only, no enabled=false). BLOCKED: Alt+click, Shift/Ctrl+click (adb can't inject modifiers on a mouse)) sonnet/medium, WSA hidden VD on a debug build of HEAD (`wsa-debug-rebuild.sh`, `TARGET=wsa orca-vd.sh start`,
      stop the release app before MCP): backlog "Workable now" checks, pass/fail with evidence: paint layout C chips,
      failed OpenSCAD run clears the old log, tower "no free spot" message, Measure Alt+click / ring-to-ring / hole rim,
      bulk filament Shift/Ctrl+click, Assemble "Update on plate", T-044 review fix, force-stop mid-save session (T-018),
      Undo/Redo look when nothing to undo.

## Wave 2 (as agents finish, ~T+30..T+50)
- [x] (merged tip ce99d97: compile + JVM green before 36bce98; agent worktrees were cut from a93fc13, all rebased) Coordinator: cherry-pick each finished branch onto `claude/handoff-continuation-rseql3`, settle conflicts,
      one compile + JVM test run on the merged tip. If a fix failed its check, send it back to the same agent
      (SendMessage) once; second failure -> one opus/high retry only if the bug is clearly worth it, else backlog.
- [x] (none) D1 failures -> one sonnet/high fix agent each (worktree, same rules).
- [x] (r575 = run 47176904195, green on rerun after a plugin-portal blip; libopenscad.so in) Privacy scan, push, **one** `android-apk.yml` dispatch (must ship libopenscad.so; with P1 and P3 if done).
      One background `gh run watch`.

## Wave 3 (while CI builds, ~T+50..T+75)
- [x] (see archive 2026-12-03; 4b untested, label nit) D2 sonnet/medium, WSA VD, debug build of the merged tip: check A1-A4 plus the builder list nobody checked:
      Back, sketch, close() flush dialog, saveDraft(now), editMesh in rooms, slider undo, Customizer routing,
      push/pull arrow after faceD reset.
- [x] (r575 on phone (launched) + WSA; smoke-rel not run) CI green: unzip-check libopenscad.so, install on the phone (launch) and WSA; smoke-rel 8/8 on WSA if time allows.

## Close-out (keep 10 min, ~T+75)
- [x] HANDOFF: verified -> archive (dated, labelled), pending -> backlog, NEXT line rewritten. Push.
- [ ] One AskUserQuestion, max 4: (1) Pyramid + resize / turn on the new build (phone); (2) batch 8 ruling (ANSWERS 45:
      keep the edge panel as a short list, or drop it); (3) T-074: is "+" the name users know for Add, and should a step's
      x end the guide for good; (4) merge the verified batch to main (main then needs its own `android-openscad.yml` run).

## Not in this run
Phone verdict walk (S-04..S-17), batch 8 / pins, T-074 build, printer items, C-12 TLS pinning, rename, history rewrite, Fable gates.
