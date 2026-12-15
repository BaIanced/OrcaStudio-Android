# Blitz 7 (drafted 2026-12-15; user: "blitz as hard as you can")

Coordinator = the /next session (Opus). It never implements: dispatch, cherry-pick, check each `done when`, commit,
tick this file. Base = e945327a (branch `claude/handoff-continuation-rseql3`; code tip = 18eeea2e). Defaults: up to 6
agents, ~15-20 min runtime per wave, no budget given. No main merge, no prints, no pushes by agents, no Fable, English only.

## Rules for every agent
- Same as `PLAN-BLITZ-5.md` "Rules for every agent", with `b7-<id>` in place of `b5-<id>` (worktree, branch, build dir),
  base e945327a, and native patches checked in order after 0001-0009 (CRLF ones: `git apply --check --ignore-space-change`).
- Time box: report by T+15 min even if unfinished (say what is left). Report under 20 lines: commit, cause (file:line),
  fix, compile/test result, what is untested.
- Device agents: `HANDOFF-REFERENCE.md` device + WSA sections first; hidden VD only; never `adb forward` on WSA; MCP port
  `${MCP_PORT}` as given in your item (8765 is the user's server); never print, sign out, delete presets, press Subtract;
  no access code anywhere; never install on the SHIELD (USB serial).

## Wave 1 (T+0)
- [ ] C1 opus/high (phone, user OKed waking it 2026-12-15; MCP_PORT=8776): Cancel during "Slicing mesh" on the 830k STL
      still hangs on r603 (archive "C1"; PLAN-BLITZ-6 run log). r604 = CI run 49498043315 (attempt 3 running; coordinator
      re-dispatches if it fails) carries artifact `OrcaStudio-Android-symbols-rN` (unstripped liborca_jni.so). Steps: wake
      the phone (target.sh phone), push `weirdThingImadeSculpting.stl` from WSA/local copy, adapt c1-cancel.sh for the phone
      (copy, don't break the WSA path), install r604 release, run it, `debuggerd -b <pid>` 2-3x in the hang, symbolize with
      the NDK `llvm-symbolizer --obj=<symbols lib>`, find the hot frame in src-orca, write patch `0010-*.patch` polling
      there. Sleep the phone after. Done when: symbolized hot frame file:line + patch apply-check after 0001-0009.
- [ ] B1 sonnet/high: draw `bed_exclude_area` (grey hatched) and shape the grid/frame for non-rectangular beds (round
      deltas) in render/PlateRenderer.kt (setBed :401, bedLines :933, grid quad ~:447-483). Source: archive / backlog line
      "Every listed printer"; upstream PartPlate.cpp:659. Read how the exclude area reaches the app (preset value ->
      OrcaEngine setup or Kotlin preset read). Done when: compile OK + JVM test for any pure geometry helper.
- [ ] B2 sonnet/high: feed `bed_exclude_area` into arrange / fit-on-bed / nearest-free-spot so objects never land in an
      exclude area (upstream PartPlate.cpp:2100/:2310). Find our arrange path first (Kotlin or JNI). Coordinate by file:
      do NOT edit PlateRenderer.kt (B1 owns it). Done when: compile OK + JVM test (P1P / Kobra 3 exclude rectangle).
- [ ] K sonnet/high: Measure ring-to-ring: the 2nd point never registers (blitz 5 K4 theory: grab radius around the 1st
      ring centre, ui/components/Viewport.kt ~:412; repro idea: concentric rings). Base includes blitz 6 M + FX (Measure
      slop, grabbedBack). Done when: cause file:line, fix, JVM test in MeasureClickTest (or "not a bug" with file:line).
- [ ] T sonnet/medium: CI: (a) run `android/core/tests/*.cpp` (flush_volumes_test, mesh_edit_test, room_undo_test) as a
      cheap g++ step in `.github/workflows/android-apk.yml` before the Gradle build (check each compiles standalone
      locally first if a g++/clang is on PATH; skip any that need libslic3r and say so). (b) r604 attempts 1-2 failed at
      the Kotlin compile check: compose plugin 2.4.20 unresolved on the runner (`gh run view 49498043315 --attempt 1
      --log-failed`); harden (retry loop on that step, or plugin repo order) without slowing green runs. Done when:
      workflow diff + local standalone test results; YAML validated (python yaml load).
- [ ] W sonnet/medium (WSA VD; MCP_PORT=8775): WSA would not start 2026-12-15 (wsa-start.ps1 NullReference): try
      `Start-Service WsaService` then wsa-start.ps1 / `adb connect 127.0.0.1:58526`. If up: debug build of e945327a via the
      WSA debug loop (reference), then device checks with inject.sh: FX Measure 1 px jitter = no drag + tool switch mid-
      grab; Push/pull label back to 0.0 after an arrow drag (focus room, PUSH_PULL tool); Group Scale % field; A1
      nearest-free-spot (centre taken); on-screen Duplicate button; smoke 8/8. Report PASS / FAIL / NOT CHECKED with why.
      If WSA stays down after 5 min: report the error and stop.

## Wave 2 (after merge)
- [ ] R sonnet/high read-only: review e945327a..merged tip. Confirmed bugs only; nits one line.
- [ ] W2 (WSA, if up): rebuild debug once with the merged tip; rerun K's case + B1 shots (DeltaMaker 2, Kobra 3, P1P).

## Close-out (coordinator)
Cherry-pick, one compile + full JVM; tick; archive; backlog (stale: T-010 line done by 4ad1c357/2820738d; Measure
off/on line fixed by blitz 6 M(b)); privacy scan; push + one `android-apk.yml` dispatch; HANDOFF Next.

## Not in this run
Bed look round 2 (not urgent), Opus core items (sculpt symmetry, build workspace, Snapseed, OrcaMesh, Assemble A3/A4),
printer, pen, user decisions, Muse, SHIELD.

## Run log
- 2026-12-15 T+0: wave 1 launched (C1 B1 B2 K T W), base e945327a; plan committed 148cb857. Stale backlog: T-010, Measure off/on archived.
- T DONE 2026-12-15: 8fe7f465 -> 36f98f63: CI 'Core C++ tests' step (3 jni tests, g++ -std=c++17; mesh_edit needs -D_USE_MATH_DEFINES on mingw only, unrun on Linux) + Kotlin compile check retry x3 (r604 a1-2: compose plugin 2.4.20 not found, likely transient). Untested in CI.
- B2 DONE 2026-12-15: 8b584f0d -> 99c09056: OrcaScene.cpp arrange_plate (~:346/:427) adds bed_exclude_area bbox as virtual fixed item (mirrors PartPlate.cpp:7835-7860); real_fixed count for align/hopeless. UNCOMPILED (native, CI covers). Left: per-extruder regions, wipe tower spot (:276), per-polygon split.
- RESEARCH 2026-12-15: NOTES-next-level-research.md (first pass, 5 leads; quota ran out).
- 2026-12-15 coordinator /clear: still running at cue = C1 (phone, r604 attempt 3 still building), B1, K, W, R (read-only review of 36f98f63 + 99c09056, B2 uncompiled). After /clear: their reports arrive as notifications; if lost, read commits on branches b7-b1 / b7-k / b7-c1 (worktrees .claude/worktrees/b7-*) and rerun W/R if no report. Then cherry-pick, compileReleaseKotlin + full JVM, privacy scan, push, one android-apk.yml dispatch (CI compiles B2's native).
- R DONE 2026-12-15: no confirmed bugs in 36f98f63 / 99c09056 (read-only; B2 compiles by read: Arrange.hpp:58-67, PrintConfig.hpp:2633; inflation via Arrange.cpp:316-335; finalAlign skips virt). PLAUSIBLE low: one bbox over-blocks multi-rectangle exclude areas (upstream splits per 4-pt rect, PartPlate.cpp:626-640). Nits: retry -q hides first failure; no -Wall.
- 2026-12-15 01:50 WIND-DOWN (user /next "wind down blitz"): no wave 2 / W2. 4 running agents (C1 B1 K W) told to commit + report within ~5 min; then cherry-pick, compile + JVM, privacy scan, push, one CI dispatch.
- W STOPPED 2026-12-15 (wind-down): WSA start fix = `Start-Service WsaService`, `Start-Process wsa://<debug package>`, ~25 s, `adb connect 127.0.0.1:58526` (worked; wsa-start.ps1 not retried). No device checks ran (debug build unfinished; worktree needed a src-orca junction). All W checks NOT CHECKED. Worktree removed.
- C1 STOPPED 2026-12-15 (wind-down): no stacks/patch. r604 green (attempt 3); APK + symbols in ~/orca-android-tools/builds/run-49498043315/. New untested ~/orca-android-tools/c1-cancel-phone.sh (MCP 8776, STL= env, 3 debuggerd dumps). weirdThingImadeSculpting.stl not on phone/PC (WSA copy); phone has /sdcard/Download/dense830k.stl (829k tris, may not repro). Suspects without cancel poll: PrintObjectSlice.cpp:945 _transform_hole_to_polyholes, make_expolygons Clipper union. Phone asleep, still r602.
- B1 DONE 2026-12-15: e47c3c2b -> 638d8aeb: OrcaEngine.cpp setup JSON emits bed_exclude (UNCOMPILED native) -> Engine.kt PrinterSetup.bedExclude -> Viewport setBed -> PlateRenderer drawBedExclude (grey outline + 4 mm even-odd hatch, colour guessed); new render/BedShape.kt + BedShapeTest (4 cases); GRID_FS/PLATE_FS discard outside non-rect outline (uClip[64]). Left: plateAt/plateInView/frame still use the bbox; per-extruder regions; no device looks.
- K DONE 2026-12-15: 08dc8084 -> f5b98862: cause Viewport.kt onMeasureLoupe ~:459 placedNear(aimed=false for finger) grabbed the 1st ring's centre inside the 40 dp radius of a concentric 2nd ring -> SceneController ~:708 removes, grabbedBack re-adds. Fix MeasurePoint.fingerGrabs (Measure.kt): finger picks up a ring point only when selected. Side effect: finger must tap a ring point before dragging it. Device-untested.
