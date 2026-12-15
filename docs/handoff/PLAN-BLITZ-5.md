# Blitz 5 (drafted 2026-12-14; user: "prepare then start blitz, ignore cue for this run", "use up to 8 subagents", "You coordinate")

Coordinator = the /next session (Opus). It never implements: dispatch, cherry-pick, settle conflicts, check each
`done when`, commit, tick this file. Base = e8fa398a (branch `claude/handoff-continuation-rseql3`). No main merge, no
prints, no pushes by agents, no Fable, English only. The coordinator session runs in the OrcaStudio repo, so agents make
their own worktree in OrcaStudio-Android (below), not the Agent tool's `isolation: worktree`.

## Rules for every agent (read these, then your item)
- Repo: `C:/Users/Vince/OrcaProjectsGithub/OrcaStudio-Android` (A). Code agents: `git -C A worktree add
  .claude/worktrees/b5-<id> -b b5-<id> e8fa398a`, work only there; copy `android/local.properties` from A if missing.
- Own build dir on every gradlew call: `-Porca.buildRoot=C:/Users/Vince/build/orca-wt-b5-<id>`. Compile:
  `cd android && JAVA_HOME="/c/Program Files/Java/jdk-22" ANDROID_HOME='D:/android_sdk' ./gradlew --console=plain -q
  -Porca.buildRoot=... -Pkotlin.compiler.execution.strategy=in-process -Dorg.gradle.jvmargs=-Xmx4g :app:compileReleaseKotlin`
  (read the exit code). JVM tests: same env plus `PATH="${PATH//\"/}"`, task `:app:testDebugUnitTest` (run only your new
  test class with `--tests` if the full suite is slow; say which).
- src-orca stays unmodified: native changes = a new `android/patches/src-orca/00NN-*.patch` (check `git apply --check`
  in order after 0001-0006 on a scratch copy); no local native build.
- Commit in your worktree; commit messages plain English, no AI / co-author lines; never `git commit -a` (src-orca may
  show M). Never push, never edit `docs/handoff/`. Repos are public: no serials, IPs, names, tokens in files or commits.
- Only D1/D2 touch the WSA (one at a time). Device rules: `docs/handoff/HANDOFF-REFERENCE.md` device + WSA sections;
  hidden VD only (`TARGET=wsa ~/orca-android-tools/orca-vd.sh start`); never `adb forward` on WSA; never print, sign
  out or delete presets; never press Subtract in 3D Filament Profiles.
- Report: commit hash, cause (file:line), fix, compile/test result, what is untested. Under 25 lines.

## Wave 1 (T+0, 8 agents)
- [ ] C1 opus/high: Cancel during "Slicing mesh" on an ~830k-triangle STL stops only after ~7 min (Cancel at 5 %). Patch
      0006 + Preview.cpp polls didn't reach it. Find where "Slicing mesh" spends its time (src-orca PrintObject slicing,
      TriangleMeshSlicer, our android/core/jni progress text) and which loops lack throw_if_canceled / interrupt polls;
      fix as patch 0007. Done when: cause with file:line, patch applies, static read of every new poll.
- [ ] K1 sonnet/high: MCP `preset_select` refuses printer changes (McpTools.kt); make it switch the printer the way the
      UI does (same call path, filaments/process follow). JVM test if the path allows.
- [x] K2 (no commit: already done 0e66ed6a/cbd77a06/b2601929: AppViewModel.dropDesignTag :307, McpTools plateEdit tagObj :880-889/:959/:975, SceneController tagged :270-293, sculpt :1156; gap addVolume/deleteVolume -> K7) sonnet/high: design tag survives MCP `object_sculpt` / `object_deform` and the UI sculpt/deform paths: a
      sculpted design object still opens the design room on the original shape, so "Update on plate" could overwrite the
      sculpt. Drop or detach the tag on any mesh-changing edit. JVM test.
- [ ] K3 sonnet/high: double tap (frame) with the panel pulled up frames for the uncropped view; fit the visible plate
      area (reuse Camera.bottomInset from blitz 4 U1). JVM test for the fit math if possible.
- [x] K4 (no commit, static: state machine fine; likely cause = placedNear grab radius around the ring CENTRE (Viewport.kt:412, 12 dp mouse/40 dp touch) -> onMeasureGrab -> SceneController.kt:703 removes point 1 when clicking a concentric ring's rim. Forwarded to K6; D2: repro concentric rings) sonnet/high: Measure ring-to-ring: on WSA (D8, r592) the ring snap showed "Circle Ø 10.00" but the 2nd point
      never registered. Read the Measure tool's point/feature state machine; find whether a ring as 1st feature blocks
      the 2nd pick. Fix + JVM test, or report "not a bug" with file:line.
- [x] K5 (no commit: selectedPrinterKeys already removed 07335195; setFeatureLevel drop branch not JVM-reachable, AppViewModel needs Robolectric; pure rule covered by FeatureLevelTest:172) haiku/low: delete `DeviceState.selectedPrinterKeys` (0 callers; check with grep first); add a JVM test for
      AppViewModel.setFeatureLevel's drop branch (AppViewModel.kt ~597-606) if it is reachable from a test.
- [x] T1 (tools bcc0f46, untested on device: inject/OrcaInject.java via app_process+su, InputManager.injectInputEvent with setDisplayId; `TARGET=wsa sh ~/orca-android-tools/inject.sh click X Y mods=alt|shift|ctrl`, `inject.sh pinch CX CY GAP0 GAP1 MS`; refuses display 0; if nothing arrives check app_process stderr + logcat -s InputDispatcher) sonnet/high (tools repo `~/orca-android-tools`, no remote; commit there): injectors for the WSA VD: (a) mouse
      click with a held modifier (Alt, Shift, Ctrl) and (b) two-finger pinch. Try root `sendevent`/uinput on WSA, or
      `input` sub-commands, else a debug-build-only hook (then K-style code in a worktree b5-t1). Don't run on WSA (D1
      owns it); write a usage note in the script header. D2 tests it.
- [x] D1 (2026-12-14: 9/9 PASS on r601, report in run log) sonnet/medium (WSA VD, current release r601 or a debug build of e8fa398a): device checks never done:
      A1 nearest-free-spot (centre taken); on-screen Duplicate button; wrap a mid-origin raw mesh (no "below the bed");
      Assemble "Update on plate"; MultiSelect/MenuTree `object.details` route; OpenSCAD code-field typing; bad-session
      bar (corrupt session file, back it up first); does a pending MCP design_to_plate move an object with nobody
      tapping. smoke-rel 8/8 at the end; restore WSA to A1 0.4 + 1 slot.

## Wave 2 (as slots free)
- [ ] K7 sonnet/high (launched): addVolume/deleteVolume keep the design tag (K2 gap): check Update on plate overwrite, wrap in tagged(...).
- [ ] K6 opus/high (USER PRIORITY; launched 2026-12-14 as 9th agent, user OK): user 2026-12-14: "camera pan zoom follow when measuring points. It's just
      not accurate". Find the Measure tool's camera follow (auto pan/zoom toward picked points) and the on-screen markers /
      lines / labels; check every projection uses the same view/proj matrices as the GL frame (Camera.bottomInset, the
      panel crop, density, frame lag), and that follow targets the true 3D point. Fix the cause + JVM test of the math.
      K4 also edits Measure (2nd-point registration): grep its worktree b5-k4 and keep changes apart.
- [ ] L1 opus/medium (launched 2026-12-14 in K5's slot): THIRD_PARTY_NOTICES.md 59 UNCONFIRMED rows (T-010): confirm each against the dependency's licence
      file (deps sources, gradle caches, src-orca/deps); fix the dead android-v tag link on local builds. Commit in b5-l1.
- [ ] M1 coordinator [K1-K5, C1, L1]: cherry-pick, one compile + JVM run on the merged tip.
- [x] FX1 (2026-12-14: FX1a 82e9728a compile OK; FX1b void, android-apk.yml has no pull_request trigger, -r builds always set GITHUB_SHA)
- [x] R1 (2026-12-14: no confirmed bugs; 2 PLAUSIBLE -> FX1) sonnet/high read-only [M1]: review the blitz-5 range; fixes as FX1 (sonnet/high).
- [ ] D2 sonnet/medium [M1/FX1, T1, WSA free]: debug of the merged tip: K1-K4 on device; Measure Alt+click and bulk
      filament Shift/Ctrl+click with T1's injector; pinch; smoke 8/8.
- [ ] CI coordinator [D2]: privacy scan, push, one `android-apk.yml` dispatch, unzip-check libopenscad.so, C1 cancel
      latency on the 830k file (WSA), install WSA + phone.

## Close-out
Archive verified, backlog leftovers ("Blitz 5"), HANDOFF NEXT. One question set: main merge (7aab5162 tower area,
3e6bfa80 bed models, c95e389e, blitz 5).

## Not in this run
All bed work (user 2026-12-13), Opus core items (sculpt symmetry, build workspace, Snapseed, OrcaMesh, Assemble A3/A4),
printer items, pen items, user decisions, Muse readers.

## Run log
- 2026-12-14 T+0: wave 1 launched (C1 K1 K2 K3 K4 K5 T1 D1), base e8fa398a. User: 7-minute unlimited-quota window for launching.
- 2026-12-14: user asked for Measure camera follow fix -> K6 opus/high launched as a 9th agent (user: "Add 9th agent").
- K5 DONE, nothing to change (see tick). L1 launched in its slot.
- K2, K4 DONE without commits (see ticks). K4's grab-radius finding sent to K6. K7 launched (volume tag gap).
- T1 DONE (tools bcc0f46, static only). Running: C1 K1 K3 D1 K6 L1 K7.
- SPUN DOWN 2026-12-14 (user: "Need to wind down and reinstate clear cue blitz over we finish on coordinator with subagents if cheaper"). No new launches. In flight: C1 K1 K3 K6 K7 L1 D1. Rest finishes as normal coordinator work.
- 2026-12-14 post-spin-down reports (commits in worktrees, not pushed, not cherry-picked):
  K1 ec4f4a15 (preset_select type=printer via selectPrinterNow; edit guard counts all types; compile only; D2: switch + process/filaments follow + edit guard).
  K3 e383b03e (Camera.frame grows fit by height/(height-bottomInset); CameraTest 14/14; pulled-up panel case was already ef0cdeab).
  L1 67edeaa4 (plate decals CONFIRMED AGPL; src-orca/resources row stays UNCONFIRMED (no licence files); About source link -> BuildConfig.SOURCE_COMMIT tree; compile only).
  C1 844458af (patch 0007-slice-mesh-cancel-polls: cancel polls in groupingVolumesForBrim/reGroupingLayerPolygons + TriangleMeshSlicer; git apply --check OK; untested until CI + WSA 830k cancel timing. Follow-up idea: bbox-filter diff_ex in reGroupingLayerPolygons for speed).
  K7 c76c4e42 (addVolume/delete of PART/NEGATIVE wrapped in tagged(); modifiers keep tag; FocusRoomTest rule test; D2: add Part to design object -> plain mesh, undo restores).
  K6 still running at this point. Next: M1 cherry-pick K1 K3 K7 L1 C1 (+K6) -> compile + full JVM.
- M1 partial 2026-12-14: K1 K3 K7 L1 C1 cherry-picked onto the branch (9a1074f7..b0026cd2), compileReleaseKotlin + full JVM 552/0 fail. Waiting for K6, then R1 review of e8fa398a..HEAD.
- M1 DONE 2026-12-14: + K6 63aab84e/f0b9a691 cherry-picked (tip 6882c4d2); compile + full JVM 556/0 fail. Next R1 review e8fa398a..HEAD (code only), then D2, CI.
- R1 DONE 2026-12-14 (read-only, `git apply --check` 0007 OK on pinned src-orca): no confirmed bugs in K1 K3 K7 L1 C1 K6. FX1 candidates (PLAUSIBLE):
  FX1a Camera.kt zoomAt ~128 `if (hit <= 0f) return`: MeasureSteer back-out zoom with stale `through` (loupe point behind camera plane) silently skips zoom while steer sets changed=true; fix = fall back to target plane when hit <= 0.
  FX1b MoreScreen.kt:634 + build.gradle.kts:+53: PR builds' GITHUB_SHA = temp merge commit -> source link may 404 after PR closes; and with GITHUB_SHA unset, "-r" builds now open the bare repo instead of the android-v<ver> tag. Fix = prefer the tag for -r names / use head sha (github.event.pull_request.head.sha) on PR builds.
  Nits: duplicate KDoc above dropDesignTag (SceneController.kt:302-305); K1 error text prefixes all edits with the current printer's name.
- D1 DONE 2026-12-14 (device-checked, r601 release, WSA VD): A1 free spot, Duplicate, wrap mid-origin mesh, Assemble Update on plate, object.details, OpenSCAD code typing, bad-session bar, pending MCP design_to_plate no-op, smoke-rel 8/8 (3.702 g): all PASS. Note: deleting files/openscad/draft.* makes the app recreate box.scad code -> design_set refused until Make > New from template > Make (shape builder). Pre-run WSA session lost (test objects only).
- FX1 DONE 2026-12-14: FX1a 82e9728a (zoomAt falls back to the target plane when the through point is behind the eye; compile only, D2 checks steer back-out zoom). FX1b void (no PR-triggered builds).
- D2 K1 PASS 2026-12-14 (debug of 6e7c7999, r601 native libs, so patch 0007 not included; WSA VD): preset_select type=printer A1 -> MK4 -> A1, process and filament followed; refused with 1 unsaved process edit.
- D2 K6 PASS 2026-12-14: steer steps 1-3 (corner held under the crosshair; back-out 115 -> 200 mm, placed point = last pick, camera restored; 830k sphere: 60 picks/s, settled at once) and step 4 (see K4). FX1a behind-eye fallback branch itself not triggered.
- D2 K7 PASS 2026-12-14: Add part on a design object -> room opens as mesh (Push / pull), no module tag in session.3mf; two undos restore the Shapes design.
- D2 K4 PASS 2026-12-14 (inject.sh mouse click works): counterbore outer ring D24 then inner D14 7 px from the first centre -> 2 points, line 5 mm Z; a press on a lone ring centre picks it up (but the release re-picks it as a bed point through the hole: pre-existing, SceneController.kt:716/722).
- D2 not run: Alt / bulk-filament Shift/Ctrl clicks, pinch, smoke 8/8.
- CI 2026-12-14: run 49425772867 (1758ebf5) success = r602; Patch OrcaSlicer step clean (0001-0007 applied under bash -e); APK has lib/arm64-v8a/libopenscad.so (12.6 MB). APK at ~/orca-android-tools/builds/. Device run (install WSA + phone, C1 830k cancel, smoke-rel) dispatched to a sonnet subagent.
