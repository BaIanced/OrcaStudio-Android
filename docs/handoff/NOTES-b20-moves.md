# Memory of the G-code moves (blitz 20, MOVES)

`GCodeProcessorResult::moves` holds one `MoveVertex` per G-code move and sets the memory peak of a large slice.
Patches to `GCodeProcessor.hpp/.cpp` (0011-0015) and `GCode.cpp` + `Print.hpp` (0016), in this order; `OrcaEngine.cpp` turns 0016 on.

| Patch | Change | Per move or line |
|---|---|---|
| 0011-validity-check-boxes | The validity check after the export kept every extrusion point, three copies at once; it only needs the box | 48 B -> 0 |
| 0012-move-vertex-68-bytes | Seven fields that only the desktop viewer reads are gone; `internal_only` moves into a freed byte | 96 -> 68 B |
| 0013-moves-in-blocks | `moves` is a `boost::container::deque` with blocks of 65536 moves (4.25 MiB) | no old + new array at growth |
| 0014-no-line-ends-small-line-map | `lines_ends` stays empty (only the desktop G-code window reads it); the line map uses 32-bit ids | 8 -> 0 B and 16 -> 8 B |
| 0015-g1-times-in-blocks | `g1_times_cache` is a deque with blocks of 65536 lines, like `moves` | no old + new array at growth |
| 0016-free-written-toolpaths | While a by-layer print is exported, each object layer drops its walls and fills two layers later, a support layer at once | the toolpaths are no longer there twice |

Fields removed in 0012: `cp_color_id` (1 B), `actual_feedrate`, `travel_dist`, `pressure_advance`, `acceleration`, `jerk`,
`layer_duration` (4 B each). `internal_only` took 4 B with padding and now sits in the byte of `cp_color_id`: 24 + 4 = 28 B.
No kept field changed its type, so no value lost precision. A `static_assert` holds the size at 68.

0016 waits two layers because the overhang estimators read the walls and fills of the layer below, in a parallel stage that is
already ahead of the writer. Not for by-object printing or belt printers. The Print must not be exported again afterwards
(`slice()` uses a local one). Measured (SHIELD, r702 -> r704, 2026-12-28): export peak of 60x60x200 mm at 0.08 about 1210 -> 980 MB PSS, G-code identical.

## Expected peak (calculated, not measured)

Per move, assuming about one move per G-code line and nearly all moves extruding. The Print itself comes on top.

| Phase | Before | After |
|---|---|---|
| Validity check | 96 moves + 12 `g1_times_cache` + 48 points = 156 B | 68 + 12 = 80 B |
| Rewrite of the file | 96 + 12 + 16 line map + 8 `lines_ends` = 132 B | 68 + 12 + 8 = 88 B |
| Vector growth | the old and the new array at once, up to twice the moves | none |

Highest phase: 156 -> 88 B, 44 % less. With 130 million moves (the estimate for the 180 mm cube) that is 20.3 -> 11.4 GB, or
about 23 -> 14 GB with 2.9 GB of toolpaths (38 % less). The app was killed at about 15 GB on that cube, before the end, so
its real old peak was never seen. **14 GB is still too much for most phones**: this moves the limit, it does not remove it.
That the 9.5 GB spike of the 120 mm cube is the validity check is an inference from the code and the sizes.

Not done: `g1_times_cache` (12 B) is needed until the file is rewritten.

## Readers checked

- `GCodeProcessor.cpp`: `calculate_time` (inserts the actual-speed moves back to front in place), `synchronize_moves`,
  `run_second_pass_injection`, `PreCoolingInjector` (iterator arithmetic and `lower_bound`), `check_multi_extruder_gcode_valid`,
  `store_move_vertex`, the seam and tool change code that edits the last moves, `reset`.
- `GCodeProcessor.hpp`: the result's assignment, `OptionsZCorrector` (copies an own element to the end, then erases it).
- `GCodeStatistics.cpp`, `BuildVolume.cpp`, `Print.cpp` (moves the container and `lines_ends`).
- `android/core/jni`: `write_preview` in `Preview.cpp`, `view_gcode` in `OrcaExtras.cpp`.

None reads a removed field, and none reads the moves by pointer or memory layout. `actual_feedrate` was only stored in the
moves; the inserted moves and their `feedrate`, which the preview shows, are unchanged.
Riskiest: `PreCoolingInjector` and the in-place insert of `calculate_time`, as both depend on the new container's iterators.

## Checked

- 0001-0014 apply in order with the workflow's `git apply --ignore-space-change` on the pinned sources, with LF and with CRLF.
- Syntax check with the NDK compiler (C++17, arm64): `GCodeProcessor.cpp` after each patch; with all four also `BuildVolume`,
  `Print`, `GCode`, `GCodeStatistics`, `ConflictChecker`, `CoolingBuffer`, `WipeTower`, `WipeTower2`, `GCodeWriter`, `calib`,
  `Preview.cpp`, `OrcaEngine.cpp` (some with stub OCCT headers).
- The container gave the same result as a vector in a desktop test of the operations above.

Not checked: `OrcaExtras.cpp` and `bbs_3mf.cpp` (headers missing; read only), the link, a CI build, any real slice.

## Verify on a device

1. Slice the same project with the old and the new build: a small model, a multicolour model with a prime tower, and one on a
   two-nozzle printer with pre-heating (the injector). The G-code must be identical except for the date line.
2. Compare the print time, the time per layer and per feature, the filament use, and the preview in each colour mode.
3. Open a saved G-code file (`view_gcode`): same preview and statistics.
4. Peak memory (`VmHWM` in `/proc/<pid>/status`) for the 120 mm cube at 0.08 mm: about 9.5 GB before; 5.3 to 5.9 GB if the same 38 to 44 % holds there.
## Measured (WSA, 2026-12-23)

- Slab, multicolour with a prime tower, and a two-nozzle printer with pre-heating: G-code identical to the build before the
  patches except for the date and object ids; preview files, print time and filament use identical.
- 120 mm cube, 0.08 mm, 30 % gyroid: `VmHWM` 6.6 GB; about 9.7 GB (sampled RSS) before. Slice time unchanged (250 s).
