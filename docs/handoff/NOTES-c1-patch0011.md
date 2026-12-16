# C1 patch 0011 candidate poll sites (2026-12-15, Explore agent, static read; unverified on device)

Line numbers: unpatched src-orca (patched engine ~+6). ENG = deps_src/clipper2/Clipper2Lib/src/clipper.engine.cpp,
OFF = .../clipper.offset.cpp, CU = src/libslic3r/ClipperUtils.cpp. Clipper2 only (no Clipper1 in tree, CU:27).

## Patch 0010 polls
ExecuteInternal every 256 beams (ENG:2181, per-call counter); BuildIntersectList every 4096 nodes (ENG:2464);
ProcessIntersectList every 4096 (ENG:2506); BuildPaths64/BuildTree64/BuildTreeD every 256 outrecs (ENG:3058/3090).
Nothing in OFF or CU.

## Unpolled, size-scaling
- ProcessHorzJoins ENG:2324 (after sweep, no poll; FixOutRecPts ENG:2204 + Path2ContainsPath1 ENG:603 per split) -- TOP SUSPECT
- FixSelfIntersects ENG:1689 via CleanCollinear ENG:1574: restarts after each DoSplitOp (Area O(n) + Path2ContainsPath1) -> O(splits*n) inside one outrec
- CheckSplitOwner ENG:2989 / RecursiveCheckOwners ENG:3026
- InsertLocalMinimaIntoAEL ENG:1243 (O(minima*AEL)), DoHorizontal ENG:2626/2632, DoTopOfScanbeam ENG:2757, DoMaxima ENG:2816, ConvertHorzSegsToJoins ENG:2274 (O(k^2))
- CU: per-path fallback loop CU:466-474 (many tiny Executes; per-call beam counter never reaches 256), c2_offset_as_group CU:437-444, c2_attach_stray_holes CU:355-376
- OFF: DoGroupOffset OFF:515 (linear)

## Plan for 0011
1. thread_local tick in clipper.cancel.h: `inline void Tick(){ if(poll && (++t & 1023)==0) (*poll)(); }`; replace per-call beam counter (ENG:2181), Tick per minimum (ENG:1243) and per edge (ENG:2757). Carries across calls -> CU:466 tiny Executes poll too.
2. Tick per join in ProcessHorzJoins (ENG:2324).
3. Tick at top of each FixSelfIntersects iteration (ENG:1689).
4. Tick in CheckSplitOwner / RecursiveCheckOwners loops.
5. Tick in DoGroupOffset (OFF:515) and CU loops 437/466/355.
Confirm with simpleperf / debuggerd stacks during the 23 s window (expect ProcessHorzJoins/Path2ContainsPath1 or FixSelfIntersects/DoSplitOp).

## Second agent: slice stages above Clipper2 (2026-12-15, static read, unverified)
Agrees: top suspect = Clipper2 unpolled tail in make_expolygons (ProcessHorzJoins ENG:2322, then CleanCollinear/FixSelfIntersects ENG:1563/1684, then c2_attach_stray_holes CU:341-376: path_encloses O(holes x contour)).
Extra 0011 items:
- TriangleMeshSlicer.cpp close_gaps/exact chaining (:1446-1510, find_polyline_end :1335): each of the 4096 steps between polls (0009 LoopCancelPoll) is O(n) (length() on growing loop :1456, copy :1494) -> poll mask 0x3f instead of 0x0fff. Rank 2.
- Clipper2Cancel::Scope missing in PrintObjectSlice.cpp parallel_for :423 (slices_to_regions) and :1467 (XY/elephant foot), MultiMaterialSegmentation.cpp:2636 (painted modifier, no per-layer poll at :2637 at all), groupingVolumes/reGroupingLayerPolygons bodies. Only matter with modifiers / XY comp / paint.
- TriangleMesh.cpp:556 create_edge_map: poll every 65536 faces (minor).
- Unwind safety: check DisposeAllOutRecs/DisposeOutPts frees spliced rings when throwing mid ProcessHorzJoins.
- Confirm on device: time union_ex / offset2_ex / ProcessHorzJoins / c2_to_expolygons for one dense layer, or debuggerd stacks during the 23 s tail.
