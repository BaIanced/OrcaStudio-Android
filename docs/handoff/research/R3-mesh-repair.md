# R3: Making sculpted or scanned meshes slice-safe on device (2026-12-15)
Problem: an STL with about 830k triangles and many self-intersections makes the per-layer Clipper2 union slow.
Licence bar: the code must be AGPLv3-compatible. MIT, Apache-2.0, MPL-2.0 and GPLv3+ are compatible.
[UNVERIFIED] marks claims that no source here confirms.

## Already in our arm64 build (checked in the repo)
- OpenVDB is already built for arm64 (`android/deps/CMakeLists.txt:164`, with TBB/Blosc/OpenEXR). It is linked because libslic3r SLA hollowing compiles unconditionally.
- libslic3r already exposes `mesh_to_grid()`, `grid_to_mesh()` and `redistance_grid()` in `src-orca/src/libslic3r/OpenVDBUtils.hpp:32-44`. So a voxel remesh needs no new dependency.
- CGAL is already built (`android/deps/CMakeLists.txt:166`). libslic3r has `MeshBoolean::cgal::does_self_intersect` (used in `CSGMesh/PerformCSGMeshBooleans.hpp:300`).
- Manifold (with Clipper2) is already built as the OpenSCAD backend (`android/openscad/CMakeLists.txt:172`).

## Candidates
- **OpenVDB voxel remesh (mesh -> SDF -> mesh)**: Apache-2.0 since OpenVDB 12, MPL-2.0 before that. Both are compatible.
  Sources: https://phoronix.com/news/ASF-OpenVDB-12.0 and https://github.com/AcademySoftwareFoundation/OpenVDB
  - Self-intersections disappear by construction, because the output is a closed, manifold iso-surface.
  - Detail loss depends on voxel size. A 0.05-0.1 mm voxel is below the 0.4 mm nozzle and 0.2 mm layer [UNVERIFIED: no print test].
  - Speed: multi-threaded with TBB. Expect seconds on a phone for about 1M tris at 0.1 mm [UNVERIFIED: no benchmark found; measure it].
  - Risks: a fine voxel size on a large part costs a lot of memory. The output has more triangles than the input, so decimate it afterwards.
  - The sign comes from a flood fill, so open scans need the hole closed first [UNVERIFIED for the current OpenVDB].
  - The NDK build is a solved problem for us. Reference script: https://github.com/syoyo/OpenVDB-Android
- **Manifold (`LevelSet`, Boolean, `Simplify`)**: Apache-2.0. https://github.com/elalish/manifold and https://npmjs.com/package/manifold-3d
  - It rejects non-manifold input with an error status. `Merge` fixes only slightly non-manifold meshes. https://unpkg.com/manifold-3d@3.1.1/README.md
  - Removing self-overlaps is only a to-do item on the wiki. Not shipped [UNVERIFIED]. https://github.com/elalish/manifold/wiki/Manifold-Library
  - `LevelSet` takes an SDF callback. There is no built-in mesh-to-SDF, so we would need our own winding-number or distance query. That makes it worse than OpenVDB here.
- **CGAL PMP `autorefine_triangle_soup` with snap rounding (CGAL 6.1+)**: exact removal of self-intersections with no voxel detail loss. https://www.cgal.org/2025/06/13/autorefine-and-snap/ and https://doc.cgal.org/latest/Polygon_mesh_processing
  - Licence: PMP is GPLv3+ or commercial, so AGPL use is fine [UNVERIFIED from these pages; it is the standard CGAL split].
  - Speed: exact arithmetic on about 1M tris with heavy intersections is likely minutes, not seconds [UNVERIFIED: no numbers found].
  - Our CGAL may be older than 6.1. Check the version in the deps before relying on it.
- **Attene MeshFix / ImatiSTL**: GPLv3+. The authors ask for a licence agreement for commercial use. https://github.com/pyvista/pymeshfix and https://pypi.org/project/pymeshfix
  - It removes self-intersections, singularities and degenerate faces, and leaves clean regions untouched.
  - It is designed for raw scans and assumes a single closed solid. It "might fail" on other input.
  - It is plain C++ with no heavy dependencies, so the NDK build should be easy [UNVERIFIED].
  - Speed on 1M tris: unknown [UNVERIFIED]. The commercial-use clause conflicts with GPL freedoms and is a legal grey zone.
- **meshoptimizer `meshopt_simplify`**: MIT. https://github.com/zeux/meshoptimizer
  - Fast, header-only-style C++ that builds on any NDK.
  - It does not repair self-intersections. Use it to cut 830k down to about 150-250k tris before slicing, or after a voxel remesh.
  - It cuts per-layer contour points proportionally, which directly shrinks the Clipper2 union cost [UNVERIFIED: no throughput figure found].
- **MeshLib**: dual licence, free only for non-commercial use, and not OSI open source. Not AGPL-compatible for distribution, so reject it. https://meshlib.io/documentation/License.html and https://en.wikipedia.org/wiki/MeshLib
- **libigl**: MPL-2.0. Its robust Booleans and self-union call CGAL, which is what Orca's `MeshBoolean` already wraps. Nothing new [UNVERIFIED for remesh features].

## What upstream slicers do
- **Bambu Studio and OrcaSlicer "Fix model"** call the Windows 10 SDK / Netfabb repair API. They are Windows-only, and the code is not compiled without the SDK.
  - https://git.trueserve.org/PublicCodeMirror/OrcaSlicer-bambulab/commit/734273a33a7059ae2410f4d012432bfbf2a64b26 (third-party mirror)
  - https://www.meshy.ai/fix-non-manifold-edges-stl-repair (vendor blog)
  - It is unusable on Android.
- **PrusaSlicer** offers "Fix through Windows repair" (Netfabb, Windows only) plus a separate web repair app.
  - The web app does not guarantee to remove self-intersections. Users report that the Microsoft service has been retired [UNVERIFIED].
  - https://help.prusa3d.com/article/repairing-models_2205 and https://forum.prusa3d.com/forum/english-forum-general-discussion-announcements-and-releases/new-webapp-for-repairing-damaged-models/
- **All of them on import** run only admesh-style repair: merge vertices, fix normals, fill small holes. None of them remove self-intersections. They rely on the per-layer union to resolve overlaps, which is exactly our slow path [UNVERIFIED for Cura internals].
- **The Orca mesh Boolean** goes through igl or CGAL corefinement. No upstream PR switching it to Manifold was found.
  - https://git.trueserve.org/PublicCodeMirror/OrcaSlicer-bambulab/src/commit/131cc0a41cef648f42ac6a95988e0df3fcb6420c/src/libslic3r/MeshBoolean.cpp

## Ranked recommendation
1. **Opt-in "Make printable (remesh)" action** using the existing `OpenVDBUtils` (`mesh_to_grid` then `grid_to_mesh`), followed by `meshopt_simplify` to roughly the input triangle count or lower.
   - No new heavy dependency and no licence risk. It guarantees a manifold mesh with no self-intersections.
   - Measure first: time and peak RAM on the 830k-tri file at 0.1 and 0.05 mm voxels.
2. **Cheap auto-path first**: on import, run `meshopt_simplify` (MIT, tiny) when the triangle count is above a threshold such as 300k. Use an error bound below the printer resolution. It cuts Clipper2 work without touching topology.
3. **Exact fallback for users who want no smoothing**: CGAL autorefine with snap rounding, but only if our CGAL is 6.1 or newer. Run it in the background with cancel. Expect it to be slow.
4. **Skip**: MeshLib (licence), Netfabb/Windows API (platform), and Manifold `LevelSet` (needs a mesh SDF we would have to write).
   - MeshFix is only a last resort, because of the commercial-use clause and the single-closed-solid assumption.
