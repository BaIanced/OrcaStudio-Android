# Engine review 4: what else is alive at the export peak; patch 0020 (task 3)

Base: src-orca at 4dc0120b with 0001-0020 applied in order. Line numbers are in that patched tree (GCodeProcessor.cpp
moves by a few lines against review 3). C = confirmed by reading the code, S = suspected or estimated, T = checked by
the stand-in test in section 1. Case: 100x100x200 mm, 0.1 mm, gyroid 15 %, one filament, by layer.

## 1. What was checked, and what was not
- Applied: 0001-0020 in order with `git apply --ignore-space-change` on a clean checkout of 4dc0120b: all apply, and the
  result equals the tree 0020 was made from. 0020 is LF only and also applies without the flag.
- Compiled: **no engine file was compiled.** Boost, Eigen and TBB are not on this machine and were not installed.
- Stand-in test (g++ and clang, -O2, and g++ with ASan/UBSan): the old and the new cache item and line map side by side,
  with the reader code copied from GCodeProcessor.cpp (`ExportLines::update`, the M73 search and its `it + 1` look-ahead,
  `append_line`, the shift in `insert_lines`, `synchronize_moves`, `remap_gcode_id`). 4000 random runs: G1 lines, G2/G3
  of 1-9 chords, chords and lines without a block (the gaps a zero-length move leaves), removed and empty lines, M73
  lines, back-traced insertions, move ids that rise, repeat, step back and run past the end. Old and new give the same
  results everywhere. Three planted faults (flag set from `> 1`, the map index off by one in either reader) are caught.
  Stand-in layouts give the sizes below (`sizeof(G1LinesCacheItem) == 8`). The test is not in the repo.
- Not run: no slice, no G-code comparison, no device test. Nothing about the "Unknown" memory was measured.

## 2. Alive at the export peak, apart from the moves
Where the peak is (C by reading, sizes S): the post-process (`run_post_process`, GCodeProcessor.cpp:1208, called at
:4162) starts with the full moves and the full time cache and reserves the line map for every line at once (:1307);
nothing is freed until the GCode object goes (Print.cpp:4401, after `export_gcode`). The toolpaths at the start of the
export are smaller than that (0016 saved about 230 MB on 60x60x200 against a 640 MB heap at the end). `write_preview`
holds the moves and at most 400k segments (60 B each, about 24 MB) but not the cache, the map or the Print. So the native
heap's highest point is the start of the post-process. S, open: the r706 samples put the PSS peak at a native heap of
900-1011 MB, below the 1202 MB heap peak, so the PSS peak may lie earlier, where tbbmalloc still holds more.

Counts for the block (S): from the r708 heap peak of 1154 MB = 64 B moves + 12 B cache + 8 B map + rest, with arcs of
about 3-5 chords (0.0125 mm, :6716), about 12-14 million moves and planner blocks and 4-6 million G-code lines.

| What | Type, size | Grows with | MB at the peak (S) | Last reader (C) |
|---|---|---|---|---|
| Time cache | `TimeMachine::G1LinesCacheItem` 12 B (0020: 8), boost deque, 64k per block | one per planner block, chords included, about one per move | 145-170 (0020: 100-115) | post-process: `update` GCodeProcessor.cpp:1046, M73 look-ahead :1526 |
| Line map | `ExportLines::m_gcode_lines_map`, pair of uint32, 8 B (0020: 4), reserved exactly | one per G-code line | 32-48 (0020: 16-24) | `synchronize_moves` :1957, `remap_gcode_id` (pre-heat only) |
| Post-process line buffer | `std::deque<LineData>` (:998), a string per line | 1.1 x 120 s of print, only when back-tracing | under 5 | `ExportLines::write` |
| Planner blocks | `std::vector<TimeBlock>` | a short window, flushed | under 1 | `calculate_time` |
| Layers in the pipeline | `LayerResult` strings | 12 tokens (GCode.cpp:5543) x one layer | 1-4 | cooling, output stage |
| Walls and fills | `ExtrusionPath` 120 B (malloc), `Point3` 24 B (tbbmalloc), `PathFittingData` 128 B per fitted piece (malloc) | area / infill spacing, per layer | at the end only the last two layers (under 1); at the start of the export 300-500 | `process_layer`; layer N-1 by the overhang precompute; freed by 0016 (GCode.cpp:5425, :5474) |
| Gap fill originals | `LayerRegion::thin_fills` | thin gaps per layer | about 0 for a block | Fill.cpp:1672 clones them into `fills`; nothing in the export reads them |
| Slices | `Layer::lslices`, `lslices_bboxes`, `loverhangs`, `curled_lines`; region `slices`, `fill_surfaces`, `raw_slices` (`ExPolygon` 56 B + 16 B points) | outline points per layer | 2-10 | travels: AvoidCrossingPerimeters.cpp:519, :1141, :1270; GCode.cpp:7510, :11409; overhang precompute GCode.cpp:5384 |
| Slice data no export step reads | `lslices_extrudable`, `sharp_tails`, `cantilevers`, `fill_expolygons`, `fill_no_overlap_expolygons`, `unsupported_bridge_edges` | as slices | under 5 | slicing steps only (no use in GCode.cpp or GCode/) |
| Layer and region objects | `Layer`, `LayerRegion` | 2000 each | under 5 | whole export |
| Seam data | `PrintObjectSeamData::layers` (SeamPlacer.hpp:119): a deque of perimeters, 48 B candidates, a KD tree per layer | per layer | 5-20 | built GCode.cpp:4629, read per layer :8972 |
| Support | none here; `support_fills` freed by 0016, `support_islands`, `base_areas` stay | support area | 0 | GCode.cpp:4216, :11454-11464 |
| Mesh | 12 triangles, three copies (plate model in OrcaEngine.cpp, Print's model) | triangles | 0 here; a dense mesh is held twice | thumbnails at the start; `describe_slice` after |
| Wipe tower | none (one filament); `WipeTowerData::tool_changes` (Print.hpp:927): G-code and preview extrusions per layer | tool changes | 0 here | GCode.cpp:2176-2213 per layer; kept to `print.clear()` |
| Object masses | 88 B per layer and object | layers | under 1 | finalize |
| "Unknown" | probably tbbmalloc regions | ? | 240-280 measured | S, see below |

Vector capacity (C): `fitting_result` is shrunk after fitting (ArcFitter.cpp:100), `to_points3` reserves exactly
(Point.cpp:285), the line map is reserved exactly, the two deques waste under one block each. 0016's `clear()` keeps the
entity pointer vectors' capacity (8 B per path, about 1-2 MB in all).

What 0016 leaves (C): `thin_fills`; all slices and surfaces; the last two layers' walls and fills; the seam data; the
tower's tool changes; by-object printing without a tower is not freed at all (the other `process_layers`, GCode.cpp:5552).

"Unknown" (S, not measured): for this block the live tbbmalloc objects at the end (slices, the last layers) are
probably 10-20 MB, so most of 240-280 MB would be memory tbbmalloc freed but keeps. Likely why: the paths are allocated by
the slicing workers and freed by the export's serial stage on another thread; tbbmalloc gives a block back only once its
owning thread allocates in that size class again, and `TBBMALLOC_CLEAN_ALL_BUFFERS` (GCode.cpp:5477, OrcaEngine.cpp
`release_free_heap`) returns caches and empty blocks only. This is from tbbmalloc's design, not read in its
source here; wait for `smaps.py`.

## 3. Ranked: MB saved against risk
1. **Patch 0020, time cache item 12 -> 8 B and line map entry 8 -> 4 B.** About 48-56 + 16-24 = 64-80 MB off the native
   heap peak (S). Low risk: the readers only ask `remaining > 0` of the cache item (C), and the map's original id is
   always the entry index + 1 (C: one `update` per line, ids from 1, :1846). G-code the same (C, T).
2. "Unknown", if section 2 is right: on Android, `PointsAllocator` = `std::allocator` (Point.hpp:72; also Polygon.hpp:22-24,
   ClipperZUtils.hpp:23-25, SupportLayer.hpp:142). Freed points would go back to the system allocator, which returns
   pages. Up to about 200 MB (S). G-code the same (allocation only). Risk: slicing speed and the slicing-time peak, both
   unmeasured. Only after `smaps.py` names the owner.
3. By-object printing: run 0016's free in the sequential `process_layers` too (GCode.cpp:5552), only while the object's
   last instance prints (copies share the layers). For a by-object plate, about 0016's gain (S, hundreds of MB on this
   block); medium risk (instance order); not this test case.
4. During the post-process, drop the time cache behind both readers and grow the line map in blocks instead of reserving
   it: the map no longer adds to the peak, about 16-24 MB more after 0020 (S). Low-medium risk (the reader keeps an index
   from `begin()`, :1034).
5. Seam data of written layers: 5-20 MB (S). Gap fill originals and slice-only data before the export: about 0 for a
   block, more for thin walls or detailed outlines (S). Not worth it for this case.
6. Rejected: one cache item per G-code line instead of per chord (S: about 100 MB more). Not byte-identical: a chord
   with no displacement takes an id but makes no block (GCodeProcessor.cpp:5549-5551), which the old reader walks in a
   way per-line items cannot copy, and the M73 look-ahead reads the next chord's time (:1526).
7. Rejected: 2D points or a smaller `PathFittingData` (it keeps derived arc fields). Large change, risk to the arc
   numbers written, and it lowers the start of the export, not the peak.

The cases (C unless marked):
- Re-slice and a second plate: every slice builds its own Print (OrcaEngine.cpp:707) and clears it after the export
  (:802); no step is re-used, so nothing freed early is needed again. The processor is the export's own (Print.cpp:4401).
- By object: 0020 applies (processor); 0016 does not (above).
- Wipe tower: by layer, so 0016 frees; the tower's tool changes stay to the end (S: matters for many colours).
- Timelapse: more G-code lines, more map entries; 0020 halves them too.
- Cancel mid-export: the throw unwinds the GCode object and the Print; 0020 adds no state to clean.
- Pre-heat projects (H2D): `remap_gcode_id` returns what the lower_bound did for every id (T).

## 4. Patch 0020
`android/patches/src-orca/0020-time-cache-and-line-map-smaller.patch`, GCodeProcessor.cpp/.hpp only.
- `G1LinesCacheItem`: `id : 31`, `more_internal_g1_lines : 1`, `elapsed_time`; `static_assert(... == 8)`
  (GCodeProcessor.hpp:883). Stored at GCodeProcessor.cpp:771-775 with `remaining > 0`; the G2/G3 walk in `update`
  (:1046) tests the bit. The other readers (:1036, :1041, :1054, M73 search and look-ahead :1500-1530) read `id` and
  `elapsed_time` as before. A G1 line id past 2^31 would not fit; the move list would need over 100 GB first (assert added).
- Line map: `std::vector<unsigned int>`, entry i = final id of original line i + 1 (:1004). `update` pushes 0 (assert
  that the id is the next one), `append_line` and `insert_lines` write the entry as before, `synchronize_moves` walks
  forward only as before (a move whose id is lower than an earlier move's is left alone), `remap_gcode_id` indexes.
- Klipper planning, Stealth (never enabled) and the second pass do not touch either structure (C).

## 5. Device checks
1. Build with 0020; it must compile (first real compile; the stand-in built without warnings under -Wall -Wextra).
2. md5 against the 0019 build: the 16 regression slices, the H2D pre-heat project (remap path) and 60x60x200: same G-code
   apart from date lines.
3. Preview files (`extrusions.bin` carries each move's G-code line id, set by `synchronize_moves`): byte-identical to the
   0019 build for two of the slices above.
4. 100x100x200 on the 3 GB device: native heap peak against the 0019 run, expected about 64-80 MB lower if the peak is
   in the post-process; note the time of the PSS peak and of the heap peak in the samples, to place the peak.
