# Engine review 2: patch 0018 and file-backed moves (task 1)

Base: src-orca at 4dc0120b with 0001-0018 applied in order. Line numbers are in that patched tree.
C = confirmed by reading the code, S = suspected or estimated.

## 1. What was checked, and what was not
- Applied: 0001-0018 in order with `git apply --ignore-space-change` (as CI does) on a clean checkout: all apply.
  Without that flag 0007 and 0008 fail as before (CRLF files), not 0018. 0018 is LF only.
- Compiled: **no engine file was compiled.** The deps (Boost, Eigen, TBB) are not on this machine and were not installed.
  Only a stand-in copy of the patched MoveVertex (same field types and order) was built with g++ and clang:
  `sizeof == 64` holds and the positional init of `store_move_vertex` still compiles.
- Not run: no slice, no G-code comparison, no device test. The first real compile is the next Android build.

## 2. Patch 0018: one time slot per move (68 -> 64 bytes)
`android/patches/src-orca/0018-one-time-per-move.patch` plus `android/core/jni/Preview.cpp` (same commit).
- C: only the Normal machine is ever enabled. The only writes of `TimeMachine::enabled` are `reset()` (false,
  GCodeProcessor.cpp:402) and `TimeProcessor::reset()` (Normal true, :829). Every machine loop skips disabled machines
  (`calculate_time` returns at once, :605), so Stealth never wrote a move. `valid_machine_id` (:2008) picks the first
  enabled machine, Normal at index 0, so it is always 0 even if Stealth were enabled.
- Field: `float time` (GCodeProcessor.hpp:268), `static_assert(sizeof(MoveVertex) == 64)` (:277).
- Every writer, now `.time` (C):
  - `TimeMachine::calculate_time`, GCodeProcessor.cpp:675: writes only when `mode == Normal`.
  - pre-heat prefix sum and restore, :2043-2045 and :2076.
  - `store_move_vertex` init, :8005; actual-speed vertices, :8569 (pre-heat projects only, after 0017).
- Every reader (C):
  - pre-heat injector, GCodeProcessor.cpp:2333, 2335, 2344, 2346, 2425, 2426, 2439, 2440, 2447 (were `time[valid_machine_id]`,
    always index 0).
  - `GCodeStatistics.cpp:89` (was `time[normal]`).
  - `android/core/jni/Preview.cpp:270` (was `time[NORMAL]`; the unused `NORMAL` constant is removed).
  - No other reader in libslic3r or android/core/jni: no other `time[` on a move, no copy of the array, no
    serialization of MoveVertex. The desktop GUI (src/slic3r GCodeViewer) also reads `time[...]`, but Android builds only
    two src/slic3r files (android/core/CMakeLists.txt:111, 121), neither of them a viewer.
- G-code (C by reading, not run): M73 lines and time placeholders come from the machines' totals and `g1_times_cache`,
  not from moves. The only G-code reader of move times is the pre-heat injector, which read the Normal slot and still does.
  The Silent time placeholder stays "N/A" (:1444, Stealth never enabled).
- S: clang may warn that `PreCoolingInjector::valid_machine_id` (GCodeProcessor.hpp:1148) is now unused. A warning, not
  an error (no -Werror in the Android build); left in place so the injector's signature stays upstream's.
- S, gain: 4 of 68 bytes is 5.9 % of the move bytes. At about 0.7-0.9 GB of moves at export end after 0017 (scaled from
  review 1, not measured) that is about 40-55 MB. The block size becomes 65536 x 64 = exactly 4 MiB.

## 3. Design only: moves and the time cache in a file
**How.** A block allocator for the two `boost::container::deque`s (`MoveVertices`, `G1LinesCache`, patches 0013 and
0015); the deque's pointer map stays on malloc. One file per process in the cache dir, opened and **unlinked at once**.
Each 4 MiB block: take a free slot or append, `fallocate` it (reserves the disk blocks), `mmap(MAP_SHARED)`,
`madvise(MADV_SEQUENTIAL)`. Freeing a block: `munmap`, `fallocate(PUNCH_HOLE)`, slot back to the free list. Small slices
stay anonymous: switch to the file only after, say, 256 MB of blocks.
- Full disk: `fallocate` fails with ENOSPC before any page is touched, so no SIGBUS; that block and the rest fall back to
  anonymous memory (today's behaviour) and the log says so. Same on EOPNOTSUPP. Check `statvfs` once at slice start.
- Cancel: the throw unwinds, `GCodeProcessorResult::reset` swaps the deque away, every block is unmapped and punched.
- App killed mid-export: the file is already unlinked, so the kernel frees it; nothing is left. A sweep of old
  `moves-*.bin` at engine start covers a build that keeps the name for debugging.
- Second slice: one store per process, slots reused; the file shrinks to 0 when the last block goes.
  OrcaEngine.cpp:741 holds the only result, so no copy doubles the file (a copy would just take more slots).
- Preview: `write_preview` reads moves front to back and pops them (Preview.cpp:257); pages come back by readahead and
  each popped block is punched, so the disk use falls as extrusions.bin grows.
- Expected gain (S): the move bytes (0.7-0.9 GB at the end) become pages the kernel can write back and drop instead of
  anonymous memory that only zram can take. It does not lower PSS while memory is free; it lets the kernel reclaim
  under pressure. The export end still makes full passes over the moves (finalize :4090, synchronize_moves :1167,
  second-pass offsets :2164, validity check :3027, statistics, preview), and synchronize_moves dirties every page again,
  so reclaim has to keep pace with writeback. Cost: up to about 1 GB of flash writes per big slice even with no
  pressure (the flusher writes dirty pages after about 30 s). How lmkd treats a large dirty file set on a 3 GB device
  is untested; it may still kill on thrashing.

**Verdict.** After 0017 and 0018 the 100x100x200 block should finish with roughly 75-180 MB to spare (S: the 1342-1421 MB
peaks against the 1456-1468 MB kill, plus about 40-55 MB from 0018). The file store is the only change here that stops
memory growing with the print, so it is worth it only if larger prints than this block must pass on 3 GB devices. For
this block alone it is not worth the risk now. Cheaper, in order:
1. Measure 0018 first (checks below).
2. S, a likely 0019: `object_label_id` and `print_z` (8 bytes) are read only by the validity check
   (GCodeProcessor.cpp:3035-3041) in the Android build. Accumulating its per-object boxes in `store_move_vertex` and
   dropping both fields would give 56 bytes (-12.5 % from 64). Needs the same reader audit as 0018; no G-code effect
   expected because the check only warns.
3. `MADV_COLD` on full cold move blocks is cheaper still but helps only until the export-end passes touch every block
   again, so it does not move the peak (S).

## 4. Device checks
1. Build with 0018; it must compile (first real compile).
2. md5 of the A1 block and of an H2D pre-heat project against r704 and against the 0017 build: must match.
3. 100x100x200 on the 3 GB device: export peak PSS against 1342-1421 MB; `moves.size()` at export end x 64 for the bytes.
4. Preview of a pre-heat project: layer times and the per-role times equal the 0017 build (Preview.cpp:270).
5. Statistics JSON (GCodeStatistics) per-layer times equal the 0017 build.
