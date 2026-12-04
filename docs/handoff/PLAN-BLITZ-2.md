# Blitz 2 (dynamic workflow; user asked 2026-12-03 "Dynamic workflow blitz"; run it on the next /next)

Same roles, parallelism and close-out rules as `PLAN-BLITZ.md` (coordinator on Opus never implements; worktree +
own `-Porca.buildRoot` per agent; WSA one agent at a time; max 8 agents; privacy scan before push; no main merge).
"Dynamic" = the coordinator refills free slots from the queue below as agents finish, instead of fixed waves.
Feature levels follow the spec defaults (`docs/design/FEATURE-LEVELS.md`): the 2a rows and the Standard mesh room wrap
are built as written (user questions still open; a level change is a one-line registry edit later).

Running agents work in worktrees (`git worktree list`, `.claude/worktrees/`); a fresh session after /clear finds their
commits there (FL-T1 build dir orca-wt-flt1, L1 orca-wt-l1).

## Queue (top first; deps in brackets)
- [x] (a621c94, cherry-picked from a2072b8; merged tip compileDebugKotlin + testDebugUnitTest green (agent: 471 tests); added FeatureLevel.label, readFeatureLevel(); shared summaries fl_mesh_tools / fl_snap_lock / fl_paint_finish / fl_scad_code; featureLevelAsked getter defaults false) FL-T1 sonnet/high: feature levels T1 (registry, setting, migration, drop behaviour, tests). Alone first in its files.
- [x] (objects-placement-2.html: A2 peek strip, B2 chip popup + long-press menu, E2 strip folds to a chip, AB chip -> drawer, BE chip -> strip, AE edge dots; parse + node --check only, not run in a browser; artifact XypTvDxfmrF1Nd8pm5NFSK) O2 sonnet/medium: Objects placement round 2 mockup (variants of A left pull-out, B plate chip, E chip strip; e.g. one
      chip that grows into the strip, chip popup with select / long-press menu), `docs/audit/mockups/objects-placement-2.html`;
      coordinator publishes it as an artifact for hot / cold.
- [x] (label fix from aa29c43: Viewport.kt label = travel (d - d0); the cancelDrag faceD reset was already in eaf991c; compile + JVM green in the worktree, NOT device-checked. Undo/Redo: already enabled=false everywhere, no change. Duplicate naming SKIPPED: duplicate() makes no sliders, copies keep the original's `bind`; Dim.ident (ShapeModel.kt:203) lowercases + _2; needs a decision -> backlog) L1 haiku/low: blitz leftovers: push/pull label stays "+10.5 mm" after a drag (render/PlateView.kt ~740); Duplicate
      slider name `W` -> `W_2`; Undo/Redo enabled=false when nothing to undo. (No FL-T3/T4 files: check before cutting.)
- [ ] RUNNING 2026-12-04 (T2-T4 cherry-picked clean onto the branch = 62f1943, 66ffd5f, 8f85118; merged compile+JVM NOT run yet, do it after T5) (4 agents, base 0153042; build dirs orca-wt-flt2..5; T5 opus/high; T2 done cd5c88c (dialog in FeatureLevelPicker.kt, OrcaCloudSection showPlugins param), T3 done dfe77fb, both 471 tests green; T4 done c0cf77c (477 tests; data rule kept prime tower w/ position, layer G-code btn w/ codes, overhang chip while on; BrushStrip.kt:181 forContext -> forState? follow-up); open: OverlayParts.kt PlateTabs ~192 + filmstrip ~317 add-plate "+" ungated by PLATES -> follow-up after merge): FL-T2..T5 [FL-T1 merged = a621c94 or later branch tip] in parallel. GOTCHA: Agent worktrees are created at origin/main 566dc0c, not the branch: every agent must `git reset --hard <branch tip>` first and report its base. No `android/local.properties` exists; ANDROID_HOME alone builds. Each cut from the merged tip (T5 opus/high per spec).
- [ ] D3 sonnet/medium [FL-T2..T5 merged]: W4 check list (spec section 9) on the WSA hidden VD.
- [ ] CI [D3 pass]: one `android-apk.yml` dispatch, install on phone (launch) + WSA.

## Close-out questions (one AskUserQuestion, max 4)
Spec 2a rows hot / cold; Standard mesh room wrap OK; Objects round 2 hot / cold; merge to main (then the main OpenSCAD
chain, ANSWERS 53).
