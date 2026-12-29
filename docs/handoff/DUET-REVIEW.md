# Duet review 1: engine patches 0011-0016 and the export memory (2026-12-29)

Read against src-orca 4dc0120b + patches 0001-0016 (main f4642b26, PR #111). Line numbers are in that patched tree.
Nothing was compiled or run. C = confirmed in the code, S = suspected or estimated.

## 1. Worst: the 100x100x200 block cannot pass by trimming the Print (task 2)

Anchors (archive, r704): killed at layer 1167/1999, PSS 1456-1468 MB, native heap 961-1042 MB. 60x60x200 at 0.08: native
heap about 780 MB at export end, 207 MB after the reply; 0016 took its export peak from about 1210 to 980 MB.
What holds the memory at the kill (S: scaled from 60x60 by the infill area, x2.6):
- `GCodeProcessorResult::moves`, 68 B each (C): every G1, every chord of a G2/G3 (split at 0.0125 mm, GCodeProcessor.cpp:6664)
  and every actual-speed vertex (682-767, inserted at 8510-8575). About 600-650 MB, +0.5 MB per layer: about 1.1 GB at 1999.
- `g1_times_cache`, 12 B per planner block, chords included (768, C): about a tenth of that.
- Toolpaths of the 832 layers still to write (C): Point3 of 24 B (tbbmalloc), about 128 B per arc-fitted segment
  (`PathFittingData` with an `ArcSegment`, ArcFitter.hpp:22) and the path objects (malloc). About 150-250 MB, falling to 0.
- After the last layer the post-process adds the line map, 8 B per G-code line in one block (1297, C).
So the export end needs about 250-300 MB more than the kill point (S): about a third of the move bytes has to go.

Smallest changes; none changes the G-code:
a. **android/patches/src-orca/0017-no-actual-speed-moves.patch (not compiled or run by Duet).** Drops the actual-speed vertices unless
   pre-heating is on. C: they take no time (8560), carry their move's line and feedrate and only split a segment, so times,
   M73 lines, preview speeds and layer times stay. C, the trap: the pre-heat injector reads them. After its prefix sum a
   vertex has its predecessor's time, so `--heating_move_iter` (2428, 2441) can stop on one and the M104 then follows that
   vertex's line instead of the line before; hence `if (!m_enable_pre_heating)`. S, not counted: up to 2 per block where
   the speed changes, a guess of 20-35 % of the moves on arc-fitted gyroid; extrusions.bin shrinks too (lower preview
   peak). Preview: no extra split points (their width, height and temperature were lerped). S: the out-of-bed box can lose
   part of a first segment after a travel (its start point never counted). Check: md5 of the A1 block and of an H2D
   pre-heat project against r704, `moves.size()` at export end.
b. One time slot per move, 64 B (-6 %). C: only the Normal machine is ever enabled (827), so `time[Stealth]` is always 0.
   Sites: GCodeProcessor.hpp:266 and 275; .cpp 673 (write Normal only), 8003, 8560. Readers use Normal or
   `valid_machine_id`, which is then always 0.
c. S, cheap test: `mallopt(M_PURGE, 0)` (bionic, `#ifdef __ANDROID__`) beside the TBB clean (GCode.cpp:5477). Freed path
   objects and arc-fit data are small malloc chunks; the 4.25 MB move blocks are mapped apart and cannot reuse them, and
   nothing purges malloc during the export. First compare dumpsys Native Heap Pss with Heap Alloc near layer 1100.
d. If a-c are not enough: take the move blocks (and the time cache) from a file in the cache dir (a MAP_SHARED allocator for
   the deque), so the kernel can write them back instead of the app being killed. G-code and preview stay; medium size,
   untested with lmkd.
Not worth it for a box: seam data, slices and islands of written layers (a few points per layer).

## 2. Task 1: 0011-0016, no confirmed bug

C unless marked.
- 0011: `merge` defines the box at its first point; `BoundingBox(min, max)` then recomputes `defined` as the old
  `Polygon::bounding_box()` did. Custom-only entries are skipped as before.
- 0012: no reader of a removed field is left in libslic3r or android/core/jni; the store initializer follows the new member
  order; the dropped jerk and acceleration getters are const. `has_overhang_metadata` is set only by G2/G3 now: no reader
  on Android.
- 0013: the in-place insertion is resize + index (8545); `OptionsZCorrector::update` copies an element to the end (deque
  references stay valid) and then erases it; the injector's `lower_bound`/`upper_bound` work on deque iterators; the
  preview's `pop_front` frees blocks.
- 0014: no reader of `lines_ends` is left; the 32-bit line map can't overflow (gcode_id is 32-bit already).
- 0015: ExportLines' `begin() + id` and `std::distance` are O(1) on the deque.
- 0016: frees only the walls and fills of layer N-2 and the support fills of the written group (GCode.cpp:5425). While
  layer N is written, the estimators read N and N-1 (ExtrusionProcessor.hpp:519-525, GCode.cpp:7364-7373, 10309-10316);
  farthest-point timelapse and spiral vase read the current layer; travels and overhang checks use lslices and loverhangs;
  nothing after `process_layers` reads a toolpath. The parallel precompute only reads groups ahead of the one written.
  Wiping maps keep keys of freed paths but never dereference them. By object without a tower takes the other
  `process_layers` (4773, no free); with a tower it prints by layer, where freeing is right. Belts are excluded. Shared
  objects share Layer pointers inside one group (a second clear is harmless). Cancel: the pipeline drains before the Print
  goes; every slice builds its own Print (OrcaEngine.cpp:707).
- Disproved by a second reading: `TBBMALLOC_CLEAN_ALL_BUFFERS` while other threads allocate is a path tbbmalloc
  itself takes under memory pressure (frontend.cpp externalCleanup, backend.cpp hardCachesCleanup).
- Latent, not a bug today: a second export of the same Print would write empty layers; only `slice()` sets the flag (756).
