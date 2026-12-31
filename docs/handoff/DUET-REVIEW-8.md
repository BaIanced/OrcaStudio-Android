# Review 8: model file readers (task 8)

Base: the work branch at 220825fd. Read line by line, with their callers: `core/FbxReader.kt`, `ColladaReader.kt`,
`Max3dsReader.kt`, `MeshoptDecoder.kt`, `MeshConvert.kt`, `net/LooseZip.kt`, `net/ModelDownloads.kt`, `ui/ImportGate.kt`,
`ui/ImportUnits.kt`, `ui/PendingFiles.kt`, `ui/FileDrop.kt`. Line numbers are in this branch, after its fixes; paths are under
`android/app/src/main/java/app/orcaandroid/`.

## 1. What was run, and what was not
- The eleven files and their tests were compiled on a plain JVM (Kotlin 2.4.20, Android 15 classes, small stand-ins for `R`,
  `Vec3` and two helpers of `ModelsScreen.kt`). 196 tests pass. Every new test for a fix was also run on the old code and fails
  there. Exception, F22: Java's own client drops the cookies at a redirect, so the fault itself does not show on a JVM; it was
  read in OkHttp 2.7.5 (`HttpEngine.followUpRequest`), which Android's `HttpURLConnection` is built from. Its test guards the new
  code only, and fails when that is broken.
- **No Gradle build (no Android SDK here), nothing on a device.** Not run at all: textures (`BitmapFactory`), `data:` buffers
  (`Base64`), `CookieManager`, Android's own XML parser, the engine loading the converted 3MF.
- No subagent tool here, so no second reader. Instead each claim was checked again from the other side, and against
  independent readers:
  - FBX: 300 random node trees (pivots, offsets, pre/post rotation, all rotation orders, geometric transform, 4 axis systems,
    3 units, mirrored) against ufbx: 251 differed before F1 and F2, none after.
  - DAE: 59 random node trees against pycollada, none differ. GLB, PLY, OFF: 40 scenes each from trimesh with nested and
    mirrored nodes: position and signed volume equal, none differ.
- Fuzz: the fixed-seed test that feeds cut and altered files to each reader was already there (`ReaderFuzz`, used by the
  tests of all readers). New: the same for zips (`MeshConvertLargeTest.damagedZipsEndCleanly`). A longer run with another seed
  (64,433 damaged files of all kinds but 3DS and zip): a mesh or a clean refusal each time, none slow or large.

## 2. Findings, all confirmed and fixed
Severity: H = hang or memory, W = wrong shape, colour or missing part, A = annoyance (a good file refused, or less).

| # | Sev. | What the user sees, with the input | Fix | File:line |
|---|---|---|---|---|
| F1 | W | FBX part with a PostRotation (Maya's rotate axis) is turned the wrong way: the reader applied it, the FBX SDK's formula, ufbx, Assimp and Blender apply its inverse | 69f10273 | core/FbxReader.kt:389 |
| F2 | W | FBX part turned although the file says RotationActive = 0 (in the model or its defaults), which switches rotation order, pre- and post-rotation off | 6688305c | core/FbxReader.kt:632 |
| F3 | W | FBX parts, dae/ply/off faces with a notch (L, C, slot): the notch is covered by a sheet, and some triangles face the wrong way. Blender writes such faces undivided. The slice itself should not change (the extra pieces cancel out), the view, face picking and normals do | c875b2fe | core/PolygonSplitter.kt |
| F4 | W | Two-colour FBX from Blender whose one material is the default grey: Blender leaves that colour out, so the part went to slot 1, whatever is there | 224fd743 | core/FbxReader.kt:629 |
| F5 | W | DAE with `<tristrips>` or `<trifans>`: those parts were missing, without a word | 239f92d0 | core/ColladaReader.kt:267 |
| F6 | W | DAE with two visual scenes: both were loaded into each other instead of the one the file shows | 013f4a76 | core/ColladaReader.kt:529 |
| F7 | W | PLY with a list stored per vertex: everything after it shifted (ASCII: garbage shape or refused) | 6ba3d98d | core/MeshConvert.kt:348 |
| F8 | W | PLY with CR line ends: the first character after the header was lost (-5 became 5) | 4714534e | core/MeshConvert.kt:305 |
| F9 | W | Damaged PLY/OFF with face index 1431655766: times 3 wraps to 2, a stray triangle instead of a refusal | d9e3afec | core/MeshConvert.kt:265 |
| F10 | W | A file shared in the same moment as a project opens: the import had found the gate free and loads into the project that is being replaced | 50ec68c4 | ui/ImportGate.kt:31 |
| F11 | H | glTF of 1 MB whose 30,000 nodes share a mesh of a million empty corners: over a minute (test limit), by its size many; no Cancel | da92088f | core/MeshConvert.kt:543 |
| F12 | H | DAE of a few MB, 50,000 empty face lists times 150,000 instances: over a minute, the same | 412164ad | core/ColladaReader.kt:174 |
| F13 | H | FBX with millions of one-corner polygons (they pack to nothing): 369 MB for 3 million, out of memory for more | 43fc6514 | core/FbxReader.kt:472 |
| F14 | H | PLY header with many empty elements: each was checked against the file's size, not their sum: 1 GB for 40 | 8c8f03f7 | core/MeshConvert.kt:338 |
| F15 | A | **Zip with a .gltf (Sketchfab's glTF download): "could not convert".** The .bin and textures it names were left in the zip | 6e68c26a | net/ModelDownloads.kt:227 |
| F16 | A | .gltf without its texture files: refused; now it opens without those colours | 60afd779 | core/MeshConvert.kt:591 |
| F17 | A | .gltf whose .bin has a + in its name: refused (read as a space) | 10e53eeb | core/MeshConvert.kt:106 |
| F18 | A | FBX whose material layer is mapped another way or has the wrong length: refused; now without colours, as in Assimp | 4e20525d | core/FbxReader.kt:496 |
| F19 | A | FBX with a property of type B, Z or c (Blender's and ufbx's readers know them): refused. No program known that writes one | d75a1484 | core/FbxReader.kt:162 |
| F20 | A | ASCII PLY with a `nan` or `-nan(ind)` normal: refused | 49743c24 | core/MeshConvert.kt:295 |
| F21 | A | Zip or download with a name over 255 bytes (about 84 Chinese letters): one such file failed the whole zip | 2255cc98 | net/ModelDownloads.kt:379 |
| F22 | A | Security: a model site's sign-in cookies were sent on to whatever site its download address redirects to. Now each site gets its own; http to https is followed too, https to http still is not | cf9000f6 | net/ModelDownloads.kt:73 |
| F23 | A | Security: a shared address with a line break came back after a restart as two, the second of any kind (`file:`), past the content-only check in `MainActivity` | 0cfafa1a | ui/PendingFiles.kt:28 |

F10 changes one older test: it started its second holder in the gap that is now closed.
PolygonSplitter does limited work per file; polygons over 10,000 corners, and what comes after the limit, still get a fan.

## 3. Device steps
| Fix | Step |
|---|---|
| F15, F16, F17 | Models tab, a Sketchfab model as glTF zip: opens, with its colours |
| F1, F2 | A Maya or 3ds Max FBX with joints or pivots: parts stand as in the desktop app |
| F3 | In Blender extrude an L, export as FBX and as PLY: the notch is open from above, "Lay on face" picks the L |
| F4 | Blender FBX, one default grey and one red material, slots yellow, white, red: grey goes to white |
| F5, F6, F7, F8, F9, F18, F19, F20 | None needed: covered by tests |
| F10 | Share an STL to the app while tapping Open on a project: the STL comes after the project |
| F11 to F14 | None needed |
| F21 | Zip with a model named with 100 Chinese letters: opens |
| F22 | One download each from MakerWorld, Printables and Thingiverse, signed in: opens |
| F23 | Share a file, let Android end the app while a question is up, return: the file opens |

## 4. Checked and fine
Zip paths (`../`, absolute, `__MACOSX`), declared and real unpacked sizes, zip64 fields, duplicate names; chunk lengths, counts and
offsets in 3DS, GLB and FBX; zlib limits; XML entities, nesting, UTF-16; JSON nesting; the meshopt decoder (by reading and its tests,
the C source was not compared); mirrored nodes; strips; normalized integers; index base; units and up axis; numbers never
depend on the phone's language; `unitFix` against `Model.cpp`; half-written downloads are deleted.

## 5. Not fixed: suspected, or a decision
- **Decision:** left-handed FBX files (DirectX axes, CoordAxisSign -1) come in mirrored. ufbx and Assimp mirror them back, Blender does
  not; the reader's comment says always right-handed on purpose (core/FbxReader.kt:567).
- **Decision:** a GLB without any material counts as white, as the glTF rules say, so it goes to the slot nearest white; an STL goes to slot 1
  (core/MeshConvert.kt:618).
- **Decision:** `cache/downloads` is never cleaned (net/ModelDownloads.kt:365; `ResourceStore.prepare` prunes only `models`); each file can be
  1 GB. The recent list points at these files, so deleting them breaks its entries.
- Suspected: 3DS objects with a mirrored local matrix. Assimp flips their local X, this reader leaves the vertices as they
  are (core/Max3dsReader.kt:164). Needs a real file.
- Suspected: a GLB with very many textures. Each is kept at up to 2048 x 2048 (16 MB outside the Java heap) until the end
  (core/MeshConvert.kt:383): 100 of them are 1.6 GB.
- Not supported, no colours: glTF specular-glossiness and WebP-only textures (white), face colours in PLY. Refused: big-endian PLY.
- Outside these files: a .gltf picked together with its .bin fails, the .bin goes to the engine as a model
  (ui/FileController.kt:106), which by reading refuses the whole load.
