# Blitz 6 (drafted 2026-12-14; user: "plan blitz that will have runtime of 15-20 minutes to complete, use up to 6 agent", "i have 30 percent of my 5 hour left to burn")

Coordinator = the /next session (Opus). It never implements: dispatch, cherry-pick, check each `done when`, commit,
tick this file. Base = d8030d99 (branch `claude/handoff-continuation-rseql3`; code tip = 82e9728a). Budget: 30 % of the
5-hour window; runtime target 15-20 min, so every item is sized for ~10 min of agent work. No main merge, no prints, no
pushes by agents, no Fable, English only.

## Rules for every agent
- Same as `PLAN-BLITZ-5.md` "Rules for every agent", with `b6-<id>` in place of `b5-<id>` (worktree, branch, build dir),
  base d8030d99, and native patches checked in order after 0001-0007.
- Time box: report by T+12 min even if unfinished (say what is left). Report under 20 lines: commit, cause (file:line),
  fix, compile/test result, what is untested.
- Device agents: `HANDOFF-REFERENCE.md` device + WSA sections first; hidden VD only; never `adb forward` on WSA; port
  `${MCP_PORT:-8775}` (8765 is the user's server); never print, sign out, delete presets, press Subtract; no access code.

## Wave 1 (T+0)
- [ ] M sonnet/high: two Measure bugs, one commit each. (a) Mouse click (no drag) on a lone placed ring centre re-picks
      through the hole to a bed point on release (ui/SceneController.kt:716/722; seen D2 2026-12-14). (b) After toggling
      Measure off/on a point may stay selected, so the next tap only deselects (ui/components/Viewport.kt:209; source
      read only, confirm first). Done when: cause file:line, fix, JVM test for each (or "not a bug" with file:line).
- [ ] E sonnet/medium: Settings: the Experimental section is off-screen until "Printers & presets" is collapsed (T-055
      finding 6). Make it reachable (scroll / section order / collapsed default, your call; say what changed). Done when:
      compile OK + layout reasoning with file:line; JVM test only if the logic is pure.
- [ ] C2 opus/high: Slicing-mesh cost on the 830k STL. Read the r602 C1 result in this file's run log first (coordinator
      writes it). If Cancel still takes > 30 s: find the loop that still lacks a poll (patch 0007 covered
      groupingVolumesForBrim / reGroupingLayerPolygons / TriangleMeshSlicer) and fix as patch 0008. If Cancel is fast:
      make reGroupingLayerPolygons cheaper (bbox pre-filter before diff_ex, C1's idea) as patch 0008. Done when: cause
      file:line, `git apply --check` after 0001-0007 on a scratch copy of pinned src-orca, static read of the change.
- [ ] P sonnet/medium (phone VD, release r602, starts at T+0): device checks never run: Push/pull label returns to 0.0 after
      an arrow drag (render/PlateView.kt ~740); MultiSelect `object.details` route (PrepareOverlay.kt:535) on a layout
      that shows it; Settings Experimental off-screen repro (feeds E). Report PASS / FAIL / NOT CHECKED with why.
- [ ] D sonnet/medium (WSA VD, starts when the r602 device agent finishes): debug build of the code tip, then with
      `inject.sh` (T1): Measure Alt+click, bulk filament Shift/Ctrl+click, `inject.sh pinch` zoom on the plate; smoke 8/8.
      At T+12 the coordinator may send a merged tip: rebuild debug once, rerun smoke + M's two cases.

## Wave 2 (T+12, after merge)
- [ ] R sonnet/high read-only: review d8030d99..merged tip (M, E, C2 patch). Confirmed bugs only; nits one line.

## Close-out (coordinator, T+15-20)
Cherry-pick M E C2, one compile + full JVM; tick; archive; backlog leftovers ("Blitz 6"); privacy scan; push + one
`android-apk.yml` dispatch if C2 produced a patch (CI result checked next session); HANDOFF Next.

## Not in this run
Bed work, Opus core items (sculpt symmetry, build workspace, Snapseed, OrcaMesh, Assemble A3/A4), printer, pen, user
decisions (feature-level bounding box), Muse.

## Run log
- 2026-12-14 T+0: wave 1 launched (M E C2 P), base d8030d99. D waits for the r602 WSA agent. Backlog pruned (6 stale lines archived).
- C2 DONE 2026-12-14: 1acdd145 (b6-c2) patch 0008-regroup-bbox-prefilter (PrintObjectSlice.cpp:725 diff_ex per island vs whole group layer -> bbox pre-filter + early stop on full cover; same result bar float-noise edge). 0001-0008 apply-check OK on scratch pinned src-orca. Took the speed-up branch by default (no r602 cancel result yet); if cancel still > 30 s, unchecked candidates: PrintObject::slice() 'Update bounding boxes' parallel_for, _transform_hole_to_polyholes. Untested: compile, speed, multi-part brim grouping. Note: 0007 is CRLF in the index (CI applies with --ignore-space-change).
- E DONE 2026-12-14: 92c17340 (b6-e) MoreScreen.kt: Experimental section moved under the feature-level picker (above Calibration / Printers & presets); cause: it sat last, below ~10 sections (Section rememberSaveable collapsed). compileReleaseKotlin OK; no JVM (layout only); device check pending.
- P 2026-12-14: 3/3 NOT CHECKED (phone dozing, VD not resumed; waking needs the user's OK). r602 installed on the phone. SLIP: agent also installed r602 on the SHIELD TV (USB serial; r537 -> r602; nothing else touched) - SHIELD is avoided (user 2026-11-01); told the user. P's checks folded into D (WSA).
- M DONE 2026-12-14: 55bd6c1e (b6-m): (a) SceneController.kt:716-725 measureLoupe release-without-move restores the grabbed point (Measure.grabbedBack); (b) SceneController.kt:530 setTool never cleared measureActive -> SceneState.withTool resets it. MeasureClickTest. Untested on device.
- MERGE 2026-12-14: M E C2 cherry-picked (e708056e 0cae652f 951f6487); compileReleaseKotlin + full JVM 560/0 fail. R launched on d8030d99..951f6487.
- R DONE 2026-12-14: no confirmed bugs; 0008 equivalent (inclusive overlap, strict < early stop, compiles by read), MoreScreen clean (rememberSaveable keyed by title). PLAUSIBLE e708056e: no slop on measureMoved (1 px jitter = drag, re-picks) + tool switch mid-grab keeps stale grab -> FX launched (base 951f6487). Nits: restored point goes last (old behaviour).
- USER 2026-12-14: "doo whateveer you recommmend, wee have 12 minutees to blitz" -> SHIELD stays on r602 (rollback = uninstall, wipes data); push + CI right after FX; D only if WSA frees in time.
- r602 WSA 2026-12-14: C1 Cancel FAIL (stuck 'Slicing mesh 5 %' >10 min after Cancel, ~1380 % CPU; 0007 polls not on the hot path); smoke-rel 8/8 PASS (93 s, 3.702 g); WSA install OK. Gotcha: smoke-rel right after force-stopping a stuck slice -> 'FAIL start_vd no MCP reply' x2; orca-vd.sh stop + 5 s fixed it. D + C3 launched.
- FX DONE 2026-12-14: 51799ea3 (b6-fx): Measure.pastSlop + SceneController.measureLoupe slop (Viewport passes scaledTouchSlop); setTool resets grab state. MeasureClickTest jitterIsNoDrag/farMoveIsDrag; compile + Measure tests OK. Untested: device; setTool reset has no test.
- C3 DONE 2026-12-14: 2152c5ff (b6-c3) patch 0009-slice-loop-chaining-cancel-polls: only "Slicing mesh" status = PrintObjectSlice.cpp:898; every slice() parallel loop already polls per layer, so the hang is inside single layers; suspect 1 = per-layer make_loops chaining (chain_lines_by_triangle_connectivity / chain_open_polylines_exact / _close_gaps, quadratic on many open polylines) -> LoopCancelPoll every 4096 steps. 0001-0009 apply-check OK (--ignore-space-change). If Cancel still hangs: suspect 2 = make_expolygons Clipper union (no inner hook); get native stacks (debuggerd -b / simpleperf) during the hang.
- MERGE 2 2026-12-14: FX 5de26312 + C3 cherry-picked; compileReleaseKotlin + full JVM 562/0.
- D DONE 2026-12-14 (debug 951f6487, WSA): 6/7 PASS (Alt+click, bulk filament, pinch, M a+b, E Settings, smoke 8/8 87 s); Push/pull label NOT CHECKED (focus-room tool). Archive "Blitz 6 D".
- CI 2026-12-15: run 49457400810 success = r603 (patches 0001-0009). Installed on WSA (release). New tool ~/orca-android-tools/c1-cancel.sh (830k import via file provider, MCP slice, Cancel at 'Slicing mesh', timed until the MCP slice returns; debuggerd -b stacks on hang). SLIP: its first dry run (on r602) sent the import intent to WSA display 0 (main window) for ~10 min before I caught it; force-stopped; script fixed to use the VD's LOGICAL.
- r603 WSA 2026-12-15: C1 Cancel FAIL (c1-cancel.sh: 'Slicing mesh 5 %' at 20 s, Cancel at 24 s, still slicing >300 s later at ~1400 % CPU; 0009 not the hot path). debuggerd -b stacks (shots/c1-stacks-20261214-2115.txt): engine + tbb threads in Houdini-translated code, no symbols -> native stacks need the phone. smoke-rel 8/8 PASS (101 s, 3.702 g). BLITZ 6 CLOSED.
