# Engine review 3: patch 0019, no object label id and print z on a move (task 2)

Base: src-orca at 4dc0120b with 0001-0019 applied in order. Line numbers are in that patched tree.
C = confirmed by reading the code, S = suspected or estimated, T = checked by the stand-in test in section 1.

## 1. What was checked, and what was not
- Applied: 0001-0019 in order with `git apply --ignore-space-change` on a clean checkout: all apply, and the result is
  byte-identical to the tree the patch was made from. Without the flag 0007 and 0008 fail as before (CRLF); 0019 is LF.
- Compiled: **no engine file was compiled.** Boost, Eigen and TBB are not on this machine and were not installed.
- Stand-in test (g++ and clang, plain and with ASan/UBSan): a copy of the new label-run functions, the actual speed
  insertion loop with its run remap and the options Z corrector's erase, run on random move lists (3000 lists, random
  labels, VG1-like old block ids, copies, corrector erases; 200 of them with ASan/UBSan). After every step each move's label from the runs equals a
  per-move reference, and at the end the boxes and heights gathered at store time equal the old loop over the moves
  (non-belt). Taking out the corrector erase, the run remap or the copies' points each makes it fail, so the test
  sees those paths. A stand-in of the new MoveVertex has `sizeof == 56`. The test is not in the repo; the belt frame was
  not part of it.
- Not run: no slice, no G-code comparison, no device test. The first real compile is the next Android build.

## 2. Patch 0019 (64 -> 56 bytes)
`android/patches/src-orca/0019-check-boxes-at-store.patch`, GCodeProcessor.cpp/.hpp only.
- Fields gone: `object_label_id`, `print_z` (GCodeProcessor.hpp:270, `static_assert(... == 56)` :275).
- `store_move_vertex` (GCodeProcessor.cpp:8005) passes each Extrude move to `add_check_point` (:3138) with
  `m_object_label_id`, its filament, role, stored position and `m_print_z`: the same values the move carried.
- `add_check_point` merges `to_2d(compare_pos(position))` into a box per object label id and filament and keeps the
  highest Z, as the old loop did. `compare_pos` is now `check_compare_pos` (:3117), the same body.
- `check_multi_extruder_gcode_valid` (:2971) reads that map (`m_check_path_pos`) instead of looping over the moves;
  everything after the loop is unchanged, so the error codes, the two error lists, their order (map order by object
  label id, then filament) and `limit_filament_maps` are computed from the same data.
- `GCodeProcessor::reset` (:3930) clears the map and the label runs.

## 3. The listed points
1. **Belt printers: the offsets at store time (C).** `compare_pos` reads `m_machine_frame_transform`, `m_x_offset`,
   `m_y_offset`, `m_extruder_offsets` and `m_z_offset`. All are set before the first move is stored and not changed
   until the check:
   - plate offset: `set_gcode_offset_with_imex_shift` (Print.cpp:4417) before `do_export`; the processor's only setter
     is `set_xy_offset` (GCodeProcessor.hpp), and `reset` does not touch it.
   - transform, extruder offsets, Z offset: `apply_config(PrintConfig)` (:3352, :3287, :3390), called by
     `init_gcode_processor` (GCode.cpp:3526) before the stream starts. The other writers are
     `apply_config(DynamicPrintConfig)` (:3831 and its extruder offsets) and `reset`; the first runs only from
     `process_file` (opened G-code), never during an export, and the config block comments in the stream only set a
     flag (:4623).
   - The check runs at GCode.cpp:3131, before `finalize` (:3142). So the frame used at store time is the one the check
     used. `store_move_vertex` already applied the same plate and extruder offsets when it stored the position.
   - S, small: for belt printers the float result comes from one compiled copy of the same expression instead of the
     old one; with `-ffp-contract` the compiler could in theory contract it differently, which would move a point by a
     rounding unit (1 nm in scaled coordinates). Non-belt printers take the position unchanged (no arithmetic), so this
     cannot happen there. The belt height checks are skipped anyway (`!m_belt_printer`, :3048 and :3085; `is_active()` implies `belt_printer`, MachineFrameTransform.cpp:17).
2. **Pre-heat copies (C, T).** `calculate_time` (:8559) inserts copies of a block's move with points between the
   previous move and that move (kept by 0017 only when pre-heating, :8575). They **can** change a box: the first
   extrusion after a travel starts at a point that is not an Extrude vertex, and a copy on that segment lies outside the
   box of the Extrude points. So 0019 adds them: in the insertion loop each copy of an Extrude block move goes to
   `add_check_point` with the block move's label, filament and role. Their Z is not added: a copy carries its block
   move's print z, which that move already added to the same entry. Copies inserted in `finalize` come after the check,
   which never saw them, and they change nothing it returns.
   - The label of the block move is read from **label runs** (first move index, id), kept only in pre-heat projects
     (:3161-3200). A block's move id is not always its own move: a VG1 block keeps id 0 plus later shifts (process_VG1,
     :6032, no `move_id` set) and can be the first group of a pass, so its copies take an old move's label. The runs
     answer for any index. They follow the moves through the insertion (remapped like `OptionsZCorrector`'s move, :8638)
     and through the corrector's erase (:5627). T: equal to a per-move reference after every step.
3. **Changes between store and the check (C).** Before the check, only these touch the move list:
   `store_move_vertex` (:8033), `initialize_result_moves` (dummy Noop), the copy insertion above, and
   `OptionsZCorrector::update` (GCodeProcessor.hpp:1229), which moves a Color_change, Pause or Custom_GCode move (set at
   :4904, :4917, :4927) to the back and erases it. That move is never Extrude, so no box changes. No code writes a stored
   move's type, role, filament or position (the only `.position =` on a move is the copy, :8622). `synchronize_moves`
   (:1949), the Wipe pass and the second-pass offsets all run in `finalize`, after the check.
4. **Float against scaled points (C).** The point is the stored `Vec3f`, cast to double, turned into a `Point` with the
   same `scale_` and rounding as the old `to_2d`; the box is min/max, so the merge order does not matter. Entries with
   no point were skipped by the check (`!pos.defined`); 0019 makes none, as custom extrusions added only to
   `max_print_z_custom`, which nothing reads. The height starts at 0 as before (value-initialized entry).
5. **Reset and an opened file (C).** Every export calls `reset` (GCode.cpp:3526 via `init_gcode_processor`), which now
   clears the map and the runs. An opened G-code (`process_file`, Print.cpp reload) and the cooling buffer's layer timer
   fill the map too, but no check runs there; the map holds one entry per object and filament.

## 4. Every reader and writer of the two fields (C)
- Writers: the `store_move_vertex` positional init (old :8007-8008), and the copies (`new_move = block_move`, the
  corrector's `emplace_back(moves[erased])`), which copied them whole.
- Readers: only `check_multi_extruder_gcode_valid` (old :3035-3041). No other `.object_label_id` or `.print_z` on a move
  in libslic3r; GCodeStatistics reads time and position only. android/core/jni: no use (Preview.cpp reads type, role,
  position, width, height, feedrate, fan, temperature, time, layer). The Android build compiles no viewer.
- The result's `gcode_check_result` lists keep object label ids as before; they come from the map keys.

## 5. Cost and gain
- S: 8 of 64 bytes is 12.5 % of the move bytes. Scaled from 0018 (4 bytes, native heap peak 1202 -> 1154 MB at
  100x100x200), about 90-100 MB of native heap at that size. 0018 showed no clear PSS gain, so the PSS effect is open.
- Time: one cached-pointer compare and a box merge per Extrude move at store, in place of two map lookups per Extrude
  move in the check. The layer timer and opened files now do that work too (cheap; not measured).
- S, low: the map's last-entry pointer would dangle in a copied `GCodeProcessor`, as `OptionsZCorrector`'s reference
  to the result already does; nothing copies one.

## 6. Verdict
Worth it: the gain is twice 0018's and the logic is local. The risky part is pre-heat projects only (label runs).

## 7. Device checks
1. Build with 0019; it must compile (first real compile).
2. md5 of the A1 block and of an H2D pre-heat project against the 0018 build: must match (the check only warns).
3. Same validity result: a plate with an object partly outside the bed and, on H2D, a filament mapped to an extruder that
   cannot reach part of the plate: the same warnings and filament limits as the 0018 build.
4. 100x100x200 on the 3 GB device: native heap and PSS peaks against r708.
5. A pre-heat project with a color change or pause (corrector erase plus copies): same warnings as the 0018 build.
