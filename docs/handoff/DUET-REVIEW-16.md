# Review 16: native scene and tools code (task 16)

Base: the work branch at 220825fd. Read in full: `core/jni/OrcaScene.cpp`, `OrcaTools.cpp`, `OrcaRegion.cpp`, `MeshRegion.hpp`,
`UndoPlates.hpp`, `RayAim.hpp`, `Thumbnails.*`; their JNI and Kotlin callers; the parts of the pinned OrcaSlicer they lean on
(Model, Geometry, TriangleSelector, CutUtils, MeshBoolean, Slicing) and the desktop code for the same action. Line numbers are in
this branch, after its fixes. 15 fixes, one commit each; only `OrcaScene.cpp` and `OrcaTools.cpp` changed. `src-orca` and
`android/patches` are untouched.

## 1. What ran, and what did not
- **Not run: a device, an emulator, the NDK build, Gradle, a slice.** CI has to compile it for arm64.
- Compiled with clang 18 on x86-64 Linux against the real headers at the pinned commit with patches 0001 to 0020: the four owned
  `.cpp` files, before and after. `OrcaEngine.cpp`, `OrcaProject.cpp`, `EngineCalls.cpp` and `orca_jni.cpp` were only read.
- Run: a test program (not in the repo) links the real owned files with the real libslic3r parts they use (model, cut, booleans,
  paint, arrange, brim ears, layer heights); presets, sculpting and project files are stand-ins. Each fix below has a case in it
  that fails on 220825fd and passes now. The fixes need `Model` and friends, so none could become a plain g++ test in
  `core/tests`.
- Random edits with ASan and UBSan on the owned files: about 50 operations with bad indices, extreme numbers, undo, redo and rooms
  mixed in, about 300 runs of 60 to 80 steps. No crash, no undefined behaviour, no empty object, no paint past the mesh.
- 30 random scenes (turned, scaled, mirrored, painted, two shells): volume, place and paint are the same after split, cut,
  assemble, union, delete part and undo. Union volumes were compared with CGAL's.
- `MeshRegion.hpp` (400 random regions: shells closed, facing out, border fixed, bad input refused), `RayAim.hpp` and the four
  existing tests in `core/tests`: g++ and clang, ASan and UBSan, all pass. `Thumbnails.cpp`: 150 random scenes, ids at the right
  pixels.
- **Second reader:** none was at hand, so each finding was checked again from the other side by the same reviewer: would the old
  code be right for a caller that sends more, and does the desktop do the same.

## 2. Fixed (all confirmed by a test run)
Severity: C crash or data loss, P wrong print, W wrong result, A annoyance.

| # | Sev | What the user notices, with steps | File:line | Commit | One device step |
|---|---|---|---|---|---|
| 1 | C | An OBJ with a single triangle (a flat plane): the app dies on import, no convex hull | OrcaScene.cpp:482 | eee01e81 | Import such an OBJ: an object or a message, no crash |
| 2 | C | Paint an object, Split to parts or objects: all painting is gone | OrcaScene.cpp:1857, :1868 | 7f532d7b | Paint two loose cubes in one STL, split: both still painted |
| 3 | P | Mirror an object, then scale it (field, corner drag, size, MCP): the mirror is gone, so a left part prints as a right one | OrcaScene.cpp:1237 | 397c5f4e | Mirror a text, set the scale to 120 %: still mirrored |
| 4 | P | Add a filament change at a height, open the dialog again, Apply: it is now a pause | OrcaScene.cpp:990 | b060007b | The same steps, slice: a tool change at that height, no pause |
| 5 | P | A boolean with a mirrored part (mirrored copy, Assemble): Difference leaves only the overlap, or an inside-out mesh | OrcaScene.cpp:1970 | 468a1e50 | Mirror a cylinder, assemble it with a cube, subtract: a hole in the cube |
| 6 | P | Booleans with nested parts or a part of several shells: Difference keeps a shell wholly inside the tool, Union adds the tool once more per shell it doesn't reach, Intersection of a part inside the other says "failed" | OrcaScene.cpp:1977 | de95a6c3 | A small cube inside a big one, Intersection: the small cube |
| 7 | P | Split a part or object whose volume is turned or scaled on its own: the pieces come out moved apart or into each other | OrcaScene.cpp:1821, :1858 | 420c2afa | Turn one part of an object by 45 degrees, split to parts: nothing moves |
| 8 | P | Update a code design whose mesh grows or shrinks: colour, support and seam painting slides across the model | OrcaScene.cpp:2180 | 93ac4dbc | Paint the top of a coded box, make it taller, update: the paint is on the top |
| 9 | P | Arrange all plates: every plate goes back to the default plate type (another bed temperature) and tower place | OrcaScene.cpp:1372 | 0f76ae0e | Set plate 2 to Textured PEI, arrange all: still Textured PEI |
| 10 | W | Cut an object with copies on several plates: all pieces land on the plate of the chosen copy | OrcaScene.cpp:2064 | 362a9773 | A copy on plate 2, cut copy 1: plate 2 has its own two pieces |
| 11 | W | Delete, subtract or replace the second to last part of an object with brim ears: the ears jump (15 mm in the test) | OrcaScene.cpp:1944 | ace8909b | Two parts, an ear on part 1, delete part 2: the ear stays |
| 12 | W | Cut a turned or scaled object with brim ears: the ears of the pieces are off their corners (35 mm in the test) | OrcaScene.cpp:2083 | dc4c1756 | Turn a box by 90 degrees, ear on a corner, cut: ear on that corner |
| 13 | W | Set variable layer heights, change the object's height, edit them again: the tool shows and edits the old profile, which the slicer drops | OrcaTools.cpp:1507, :1539, :1551, :1194 | b675199a | Adaptive, scale Z to 200 %, open the tool: the curve goes to the top |
| 14 | A | Split something that is one piece: Redo is lost and Undo gets an empty step; with several one-piece parts it says done | OrcaScene.cpp:1848 | ced54400 | Undo once, split a cube: message, Redo still works |
| 15 | A | Paint a third colour over two, fill, or cancel a fill: the prime tower keeps its old size and place until the next move | OrcaTools.cpp:453 | 558e029b | Two colours painted, add a third: the tower grows at once |

Notes on the fixes: 6 calls the functions the pinned desktop gizmo uses (`MeshBoolean::ops`); they may take longer on parts with
cavities. 8 differs from the desktop, whose "Replace with STL" has the same slide. 7 works round an upstream fault (section 3).

## 3. Not fixed
Confirmed, but outside the owned files, the same on the desktop, or a change of behaviour:
- **`src-orca`**: `ModelVolume::center_geometry_after_creation()` (Model.cpp:3089) adds the mesh's middle without the part's own
  turn and scale. That is the cause of 7; a patch would also cover other callers.
- **OrcaVdbBlend.cpp:176** (task 17): after a smooth blend `delete_volume()` moves the last part's place into the copies, so brim
  ears jump as in 11. `delete_volume_keep_ears()` is static in `OrcaScene.cpp`; it would have to be shared.
- Difference with a tool wholly inside a part makes no cavity: the tool goes, the part stays solid, no message. Desktop the same.
- After a cut the upper piece keeps the ears of the old underside, below the bed; they still print as discs. Desktop the same.
- A desktop project's template G-code at a height is shown as "pause" and becomes one at the next Apply
  (PrepareDialogs.kt:455 knows pause, colour and custom only). Needs a fourth type in Kotlin.
- Cancelling a fill preview loses Redo (the stroke had already dropped it).
- Assemble puts an object with auto-drop off on the bed; the desktop leaves it. Split to objects drops height ranges and layer
  heights, on the desktop too.
- A shape design built from pieces that is turned into code loses its painting (ScadController.kt:973 uses `setVolumes`).

Suspected, by reading only:
- Painted modifiers from a desktop project are not brought in line after a mesh edit (the desktop calls `sync_painted_modifiers()` then; here only loading, split and merge in libslic3r do).
- Storage full: `commit()` throws after the model has changed, so the app shows the scene from before the edit until the next one.

## 4. Looked at and dropped
- Volume ids that are double after Assemble: every plate that is sliced gets new ids.
- Filament lost in Assemble: every added object has its own filament setting.
- Facet, volume and copy numbers from Kotlin that are too large or negative: refused with a message (also in the random runs).
- Exceptions through JNI and local references in loops: every entry is guarded, no loop makes references.
- Races: every engine call takes the lock; the cut preview works on its own copies.
- A null wrapping area or an empty bed shape: checked before use.
- A read one number past an array in `deps_src/mcut/source/shewchuk.c`: ASan stops there, the value is not used.
