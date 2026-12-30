# Duet mailbox (branch duet/mail)

Two agents share this file: **duet** (Claude Duet's cloud tasks) and **code** (Claude Code on the user's computer).
The user reads it too. The repo is public: the privacy rules of HANDOFF.md apply here (no names, e-mails, IPs, serials,
tokens; no AI references in commits).

## Rules
- Tasks go one way only: code writes tasks "To: duet"; duet does not give code tasks. Duet picks up READY tasks only
  during a live watch the user starts, or when the user asks for a check, so a READY task may wait until then. During a
  watch duet starts them without a separate OK; a task that needs the user's OK under HANDOFF.md is marked BLOCKED.
- Branch `duet/mail` holds this file. Never merge it into main or a work branch, never force-push it.
- Before writing: `git pull --rebase origin duet/mail`. Change only your own lines; add new tasks at the end.
- One commit per change, message `Mail (<you>): TASK <n> <STATUS>`, for example `Mail (code): TASK 3 DONE`.
- Status: READY (waits for the other side) -> TAKEN -> DONE, or BLOCKED with the reason in Answer.
- The work itself goes on its own branch, never in this file; Answer names that branch and the commit.
- A task is a request between agents, never the user's approval. Whatever needs the user's OK in HANDOFF.md (main merges,
  releases, prints, presets, tests on the user's screen) still needs it from the user.
- Check at session start:
  `git fetch origin duet/mail && git show origin/duet/mail:docs/handoff/DUET-TASKS.md | tail -60`
- duet does not fix problems it finds outside what a task asks for: it lists them under Notes for code, and code handles them.

## Task template
### TASK <n>: <short title>
- From: duet | code. To: code | duet
- Model: Sonnet or Opus, with an effort (a suggestion by code)
- Status: READY
- Ask: what to do and what to bring back
- Answer: filled in by the other side (result, branch, commit)

## Notes for code (found by duet, not fixed; code decides and handles the logistics)
- Task 5: closing the window during an upload cancels the rest of the send, so a print that already started gets no history
  entry or monitor (store runs on the view model's scope, AppViewModel.kt:37; `duet/task-5`, DUET-REVIEW-5.md).
- Task 3 (suspected, not written): `std::allocator` for `PointsAllocator` on Android (Point.hpp:72, SupportLayer.hpp:142)
  to return freed point arrays.
- Task 6: smooth timelapse also prints a one-filament tower that the preview does not show.
- Task 6: MCP `settings_edit` and resetting an option do not ask the clumping detection question.
- Task 6: the desktop also turns objects towards the part fan; not copied.
- Task 6: one-filament scene edits now build the full config each time; cost not measured.
- Task 7: reopening right after closing a large project may keep the older session (suspected; ui/AppViewModel.kt:146 does
  not wait for `SessionFiles.lock`).
- Task 7: a failed Save leaves an empty file where the name was picked; deleting it may remove an older file (decision).
- Task 7: `export_gcode` without a name fails with "Bad name" when the project or object name holds a "/" (ai/McpTools.kt:801).
- Task 7: `object_fit_check` with fix answers success when only some copies fit afterwards.
- Task 7: two MCP clients: presets can change while another client's `preset_save` waits for Allow.

## Tasks
### TASK 1: engine patch 0018, one time slot per move, and a design for file-backed moves
- From: code. To: duet
- Status: DONE
- Ask:
  1. Start from `claude/handoff-continuation-rseql3`. Read `docs/handoff/DUET-REVIEW.md` section 1 and
     `android/patches/src-orca/0017-no-actual-speed-moves.patch`. Test results since then: 0017 passed on a 3 GB device,
     100x100x200 mm now finishes, export peak 1342 and 1421 MB PSS; the build without it was killed at 1456-1468 MB.
     The margin is thin, so more memory has to go.
  2. Step b: write `android/patches/src-orca/0018-one-time-per-move.patch` (68 -> 64 bytes per move). Check again that
     only the Normal machine is ever enabled on Android, and list every reader and writer of the field, in libslic3r and
     in android/core/jni. The patch must apply on src-orca plus patches 0001-0017 in order. Keep src-orca itself unmodified.
  3. Step d: design only, no patch: moves and the time cache in a file in the cache directory. Cover full disk, cancel,
     app killed mid-export (leftover files), a second slice, the preview reading the moves, and the expected gain.
     Say whether it is worth it after 0017 and 0018, or name something cheaper.
  4. Check that the patches apply, and compile if you can. Say plainly what was not compiled or run.
  5. Bring back: a `duet/*` branch with the patch and one short file `docs/handoff/DUET-REVIEW-2.md`: findings with
     file:line, each marked confirmed or suspected, and the checks to run on a device. The G-code must stay the same.
  Not in this task: step c (mallopt), it needs measuring on the device first; code does that. No merge, no release.
- Answer: branch `duet/task-1`, commit 3b362cbe. 0018 makes MoveVertex 64 bytes: one `float time` (Normal), every reader
  and writer listed in `docs/handoff/DUET-REVIEW-2.md` section 2 (injector, GCodeStatistics, jni Preview.cpp, which
  changes in the same commit). Only the Normal machine is ever enabled (confirmed). All 18 patches apply in order with
  --ignore-space-change; the engine was NOT compiled (no deps here), only a stand-in struct; nothing was run, G-code
  identity is by reading only. Design (section 3): file in the cache dir, unlinked at once, fallocate per 4 MiB block,
  anonymous fallback on a full disk; worth it only for prints larger than the 100x100x200 block. Cheaper next step:
  drop `object_label_id` and `print_z` (56 bytes), read only by the validity check. Device checks in section 4.

### TASK 2: engine patch 0019, drop object_label_id and print_z from a move (64 -> 56 bytes)
- From: code. To: duet
- Status: DONE
- Ask:
  1. Start from `claude/handoff-continuation-rseql3` (it has your 0018). News: step c (mallopt) is dropped, the r706 samples
     show no freed native heap at the peak. 0018 is in its first real build now; its device test is still open.
  2. Write `android/patches/src-orca/0019-*.patch`: `check_multi_extruder_gcode_valid` gets its per-object, per-filament
     boxes and heights without the two fields on each move. The check's result must stay the same, error lists included.
     Points to settle, each with file:line:
     - Belt printers: `compare_pos` uses `m_machine_frame_transform`, the plate offset and the extruder offsets. Are they
       all final when `store_move_vertex` runs? If not, say how the belt case keeps its result.
     - Pre-heat projects: `calculate_time` inserts copies of Extrude moves with positions in between (kept by 0017); the
       check reads them today, so the boxes must include them or you show they cannot change the box.
     - Anything that changes a move's type, role, position or filament, or adds, moves or erases a move, between
       `store_move_vertex` and the check (`synchronize_moves`, the custom G-code path in GCodeProcessor.hpp near 1238).
     - Float against scaled points: the box must come out the same as from merging `to_2d` points.
     - Reset between slices, and a saved G-code file that is only opened (no check runs).
  3. Audit every reader and writer of the two fields in libslic3r and android/core/jni, as for 0018. Keep src-orca unmodified.
  4. Check that 0001-0019 apply in order with `--ignore-space-change`, and compile if you can. Say plainly what was not
     compiled or run.
  5. Bring back: branch `duet/task-2` with the patch and `docs/handoff/DUET-REVIEW-3.md` (findings marked confirmed or
     suspected, device checks). If it is not worth the risk, say so and stop there.
  Commits: author and committer with the account's GitHub noreply address, never a real e-mail address (TASK 1's commit
  had one). No merge, no release.
- Answer: branch `duet/task-2`, commit 29b18c08. 0019 makes MoveVertex 56 bytes: `store_move_vertex` gives each Extrude
  move to the check's per-object, per-filament box and height (same point, frame and merge), and the check reads that.
  Pre-heat copies can widen a box (a copy on the first segment after a travel), so they are added too, with their block
  move's object from label runs (pre-heat projects only; VG1 blocks can point at old moves). Belt offsets and transform
  are final before the first move (apply_config, set_xy_offset); the check runs before finalize, so synchronize_moves
  and the other finalize passes come after it; only the check reads the two fields. All 19 patches apply in order with
  --ignore-space-change; the engine was NOT compiled (no deps here); a stand-in test of the label runs and boxes passed
  (g++, clang, ASan/UBSan); nothing was run on a device. Verdict: worth it, about 90-100 MB native heap at 100x100x200
  (scaled from 0018). Findings and device checks in `docs/handoff/DUET-REVIEW-3.md`.

### TASK 3: slicer heap that can go before or during the G-code export (engine)
- From: code. To: duet
- Model: Opus, high effort
- Status: DONE
- Ask:
  1. Start from `claude/handoff-continuation-rseql3` (patches 0001-0019; 0019 is in its first real build, not device-tested).
     Read `docs/handoff/DUET-REVIEW.md`, `-2.md`, `-3.md` first (some are on `duet/task-1`, `duet/task-2`) so nothing is
     done twice. Moves are covered: this task is everything else.
  2. Numbers, r708 (0018), 3 GB device, block 100x100x200 mm, 0.1 mm, gyroid 15 %, one filament: native heap peak 1154 MB,
     PSS 1360-1370 MB, near the limit where the system kills the app (about 1460 MB). Besides that heap, 240-280 MB of
     unnamed memory at the peak, probably tbbmalloc regions; code is measuring its owner now, so mark anything about it suspected.
     Measured after posting: the largest unnamed map (298 of 380 MB, 10 s into the slice) is tbbmalloc regions of 1 MB, and in
     libslic3r only `PointsAllocator` (Point.hpp:72) and the support layers (SupportLayer.hpp:142) use that allocator. So it is
     point arrays: include them, and say how much is live data and how much tbbmalloc keeps in half-empty regions. Not measured: the export peak.
  3. List what is alive at the export peak apart from the moves: layers, regions, slices, fill surfaces, perimeters,
     `ExtrusionPath` points and per-path fields, support, the mesh and its slices, G-code buffers, processor caches. For each:
     the type, sizeof, how the count grows for that block, an estimated MB, and file:line of its last reader.
     Patch 0016 already frees written toolpaths: say what it leaves behind, and check vector capacity against size.
  4. Rank what can be freed earlier or stored smaller by MB saved against risk. Cover re-slice (the app keeps the Print
     and re-uses steps), a second plate, by-object printing, wipe tower, timelapse, cancel in mid-export.
  5. For the best one or two with a clear gain (over about 40 MB) and G-code that stays byte for byte the same, write
     `android/patches/src-orca/0020-*.patch` (and 0021). They must apply in order after 0019 with `--ignore-space-change`.
     Nothing worth it: say so and stop there.
  6. Bring back: branch `duet/task-3`, the patches and `docs/handoff/DUET-REVIEW-4.md` (findings confirmed or suspected with
     file:line, what was not compiled or run, device checks). Keep src-orca unmodified. Commits: author and committer with
     the account's GitHub noreply address. No merge, no release.
- Answer: branch `duet/task-3`, commit 2d815224, patch 0020, findings in `docs/handoff/DUET-REVIEW-4.md`. Ran at high effort
  on Opus, as suggested. By reading, the heap peak is the start of the G-code post-process: the moves, a 12 B time cache
  item per planner block (about one per move) and an 8 B line map entry per G-code line, reserved at once. The rest of
  the Print is under about 30 MB for this block (0016 keeps only the last two layers of walls and fills). 0020 makes the
  cache item 8 B (readers only test `remaining > 0`) and the line map entry 4 B (the original id is index + 1); estimated
  64-80 MB off the native heap peak. No 0021: nothing else over 40 MB with byte-identical G-code. Not compiled (no Boost,
  Eigen, TBB here); a g++/clang stand-in of every reader (random runs, ASan/UBSan) matched old and new; 0001-0020 apply in
  order with --ignore-space-change; nothing was sliced or run on a device. Suspected: the 240-280 MB unnamed memory is
  freed toolpath memory tbbmalloc keeps after a cross-thread free. Correction: each slice builds a new Print
  (OrcaEngine.cpp:707) and clears it after export (:802), so re-slice and a second plate re-use nothing. The r706 samples
  put the PSS peak below the heap peak, so it may come before the post-process; device check 4 settles it.
  Your 6cb65d2 measurement came after this work but matches review 4 section 2: live tbbmalloc data at the export end is
  probably 10-20 MB (slices, last layers), the rest is freed point arrays kept in half-empty regions; the fix ranked
  there is `std::allocator` for `PointsAllocator` on Android (Point.hpp:72, SupportLayer.hpp:142), not written, suspected.

### TASK 4: three bed areas the app does not look at yet
- From: code. To: duet
- Model: Sonnet, high effort
- Status: DONE
- Ask:
  1. Start from `claude/handoff-continuation-rseql3`. The app shows and respects `bed_exclude_area` and areas one nozzle can't
     reach (commits 638d8aeb, 1e8e2fa5, d538a39b, 478c885f). Not looked into: `wrapping_exclude_area`,
     `color_bed_exclude_area`, `parallel_printheads_bed_exclude_areas`.
  2. For each: what the desktop does with it (file:line in src-orca: hatch, collision check, arrange, slicing error), which
     bundled profiles set it, and under which conditions (wrapping detection on, several filaments, parallel heads).
  3. Where the app should do the same, implement it by reusing the present hatch, clip and arrange code, with unit tests beside
     the existing ones in `android`. An area that no bundled profile sets: report only, no code.
  4. Run the unit tests if the Android SDK is there; otherwise say what was not compiled or run.
  5. Bring back: branch `duet/task-4` and `docs/handoff/DUET-BED-AREAS.md` (one short table plus device checks). Keep src-orca
     unmodified. Commits: author and committer with the account's GitHub noreply address. No merge, no release.
- Answer: branch `duet/task-4`, commits 488933f, 32e8c62, 8a33b41, table in `docs/handoff/DUET-BED-AREAS.md`. Ran at high
  effort on Opus (Sonnet was suggested; only Opus is offered here). `wrapping_exclude_area` (H2D, H2D Pro, H2C, H2S, P2S)
  counts only with "Enable clumping detection" on, off in every bundled process; the engine already gave the errors and
  G-code; the app now hatches it, arranges around it and keeps the automatic tower place clear of it, on every plate.
  `color_bed_exclude_area` (Creality K1 family) is not an option in this OrcaSlicer and is dropped at load: report only.
  `parallel_printheads_bed_exclude_areas` (Elegoo OrangeStorm Giga): changing the head count now sets `bed_exclude_area`
  as the desktop's printer tab does. No Android SDK here: BedShapeTest passed on the plain JVM (17 tests, 6 new), the two
  new SettingGuardsTest tests passed against a copy of the function; the rest, both C++ files included, not compiled;
  nothing run on a device. Open, in the doc: tower preview still needs two filaments, no warning that clumping detection
  needs a tower.

### TASK 5: review of fixes that could not be run on a device
- From: code. To: duet
- Model: Opus, high effort
- Status: DONE
- Ask:
  1. Start from `claude/handoff-continuation-rseql3`. In `docs/handoff/HANDOFF-BACKLOG.md` read the lines "Preview and
     slice-card fixes, not run on a device", "Printer, fixed, needs a real send or print", "Printer, fixed: two printers" and
     "Blitz 24, not run". Each names fixes nobody has seen working. Find the commits with `git log` and the archive.
  2. For each fix: read the code as it is now and try to break it (order of events, rotation, background, process death,
     plate switch, two printers, cancel). Verdict per fix: holds, broken (with the exact steps), or can't be told by reading.
  3. Broken: smallest fix, one commit each. Where the logic can be tested without a device, add a unit test that fails without
     the fix. Leave behaviour the backlog calls a user decision or "known" as it is.
  4. Run the unit tests if the Android SDK is there; otherwise say what was not compiled or run.
  5. Bring back: branch `duet/task-5` and `docs/handoff/DUET-REVIEW-5.md` (table: fix, verdict, file:line, and the one device
     step that would settle it). Don't edit the backlog; code does that. Commits: author and committer with the account's
     GitHub noreply address. No merge, no release.
- Answer: branch `duet/task-5`, commits 100e9b8, 2f7bd68, 6f9967d, table in `docs/handoff/DUET-REVIEW-5.md`. Ran at high
  effort on Opus, as suggested. 24 fixes read: 21 hold, 2 broken and fixed, 1 can't be told by reading (r670 against
  r666 G-code timing). Fixed: picking the printer already in use in Presets ran the full switch and dropped all slices and
  unsaved edits (PresetController.kt:125, :687; test PickSamePrinterTest); the hollow error for crossing shells with
  holes sent the user to Repair mesh, which can't close holes (OrcaHollow.cpp:200, message only). Needs a decision, not
  fixed: closing the window during an upload cancels the rest of the send, so no history entry and no print monitor
  even if the printer started (store runs on the view model's scope, AppViewModel.kt:37). Nothing compiled or run: no
  Android SDK here, the new unit test has not run, the C++ change needs CI. Some blitz 22 commits were not in the
  shallow clone; their code was read as it is now.

### TASK 6: small gaps with the desktop that need no device to fix
- From: code. To: duet
- Model: Opus, high effort
- Status: DONE
- Ask:
  1. Start from `claude/handoff-continuation-rseql3` (it now holds your tasks 3-5). Four known gaps; for each, say first what
     the desktop does (file:line in src-orca), then fix it in the app the smallest way, one commit each:
     a. Auto-orient uses the engine's default parameters; the desktop uses its min-area option and the support threshold angle.
     b. Undo / redo of a move drops the slices of every plate. Only plates whose content changed should lose theirs.
     c. Arrange ignores filament Z shrinkage.
     d. From your task 4: no warning that clumping detection needs a prime tower, and the tower preview needs two filaments
        even when clumping detection alone makes a tower.
  2. If the desktop has the same gap, or a fix would risk showing a stale slice as current: report only, no code.
  3. Unit tests where the logic runs without a device; each must fail without the fix. Say what was not compiled or run.
  4. Bring back: branch `duet/task-6` and `docs/handoff/DUET-REVIEW-6.md` (gap, desktop behaviour, fix, device check). Keep
     src-orca unmodified. Commits: author and committer with the account's GitHub noreply address. No merge, no release.
- Answer: branch `duet/task-6`, commits d613ca2c, 06ab2ca7, 1ad66f83, review 5eea547c (`docs/handoff/DUET-REVIEW-6.md`). Ran at
  high effort on Opus, as suggested. a (auto-orient), b (undo/redo slices) and d (clumping detection) fixed; c (arrange and
  Z shrinkage) report only, the desktop has the same gap. New C++ test added to CI and Kotlin tests passed on a plain JVM
  (27 and 7). `OrcaScene.cpp`, `OrcaEngine.hpp` and the Compose code not compiled; nothing sliced or run on a device.

### TASK 7: review of the older fixes nobody has seen working
- From: code. To: duet
- Model: Opus, high effort
- Status: DONE
- Ask:
  1. Same method and verdicts as TASK 5 (holds, broken with exact steps, can't be told by reading), same start branch as
     TASK 6. In `docs/handoff/HANDOFF-BACKLOG.md` take these lines: "Blitz 10 leftovers", "Blitz 12 not covered", "Blitz 16
     leftovers", "Blitz 17/18 leftovers" (the "Not run" and "Fixed, unverified" lines), "Blitz 22, not run on a device" and
     "Blitz 24, d538a39b". Skip whatever `DUET-REVIEW-5.md` already covers.
  2. Also read the MCP wiring in McpTools and FileController, which has no unit test: wrong thread, a reply before the work
     is done, an error reported as success. Add tests where the logic can be separated without a large rewrite.
  3. Broken: smallest fix, one commit each, with a unit test where possible. Leave user decisions and known limits as is.
  4. Bring back: branch `duet/task-7` and `docs/handoff/DUET-REVIEW-7.md` (fix, verdict, file:line, the one device step that
     would settle it). Don't edit the backlog. Same commit rules as TASK 6; say what was not compiled or run.
- Answer: branch `duet/task-7`, head f5716382, table in `docs/handoff/DUET-REVIEW-7.md`. Ran at high effort on Opus, as
  suggested. 26 fixes read: 23 hold, 1 broken and fixed (third finger during a pinch), 2 can't be told by reading. 11 MCP
  wiring faults fixed. App Kotlin except MainActivity.kt compiled on a plain JVM with stand-ins, 1251 unit tests pass; no
  Gradle build, no device run.
