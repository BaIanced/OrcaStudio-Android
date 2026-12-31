# Review 12: 3D view and rendering (task 12)

Base: the work branch at 220825fd. Read: `render/*.kt`, `ui/components/Viewport.kt`, `DimensionOverlay.kt`,
`SectionViewPanel.kt`, `PlateBadgeAtlas.kt`, and the callers they need. Line numbers are in this branch, after its fixes; paths are
under `android/app/src/main/java/app/orcaandroid/`. What reviews 1 to 7, NOTES-gl-audit.md and "Notes for code" hold is left out.

## 1. What was checked, and what was not
- **Nothing ran on a device or an emulator, no shader was compiled by a real GLES driver, and no Gradle build was made** (no
  Android SDK here). Every speed gain below is from counting or from a JVM on a PC, not from a device.
- The app's Kotlin, without `ui/MainActivity.kt`, was compiled on a plain JVM against the Android 15 classes, the desktop Compose
  libraries and small stand-ins for AndroidX: 0 errors. The unit tests in `app/src/test` ran that way: 1263 passed before the
  changes, 1272 after. This finds type and logic errors, not Android build errors: CI has to build it.
- The real `PlateView`, `MeshPreviewView` and `PlateRenderer` also ran on a PC under Robolectric with made-up touches and a
  recording stand-in for GL (10 tests, not in the repo: it has no Robolectric). With the old code 9 of them fail, as they
  should; the tenth guards behaviour that did not change. The new unit tests in the repo were also run with the fixes undone: one or more in each file fail.
- Not compiled: `ui/MainActivity.kt`, `src/debug`, `src/testDebug`, `androidTest`, and all C++ (none was changed).
- **No second, independent reader:** no such tool here. Each finding was re-checked by the same reader from the opposite side
  (looking for what would make it harmless); what that dropped is at the end of section 4.
- How sure: "test" = shown by running the app's own code, "reading" = by reading or arithmetic only.

## 2. Findings, all fixed, one commit each
4 crashes, 4 wrong results, 5 annoyances. The four cost fixes are in section 3.

| # | Severity | Steps, and what the user notices | Sure | Fixed in | File:line | Device step that settles it |
|---|---|---|---|---|---|---|
| 1 | Wrong result | Drag a size handle or turn ring that lies over the prime tower. The next drag of the object moves **the tower**, the object stays | test | 6c1abd53 | render/PlateView.kt:656 | Object close to the tower, resize by the handle over the tower, then drag the object: the object moves |
| 2 | Wrong result | Double tap an object: the camera moved at the second touch-down, so the second tap picked in the new view (other object or nothing selected), and a drag from it jumped | test | 61424d63 | render/PlateView.kt:306, :339, :811 | Double tap an object near the edge of the view: it is framed and stays selected |
| 3 | Wrong result | Filaments 17 to 32 (the engine paints with up to 32) showed the colour and material of number 16, in Prepare and Preview | test, shader by reading | b30b0283 | render/Shaders.kt:41, render/PlateRenderer.kt:1973 | 18 filaments, an object with number 18: its own colour in both views |
| 4 | Wrong result | Build workspace, Dimensions on, a design with several copies or a shape inside a group: the hole rings and diameters sat in the wrong place (squeezed into one copy's box) | reading | bee6393f | ui/components/DimensionOverlay.kt:154 | A box with a hole, 2 copies on the plate, Build, Dimensions: rings lie on the holes |
| 5 | Crash | Shape builder: hold a size handle while the shape loses it (undo by keyboard or a change by MCP turns the shape): NoSuchElementException | test | b9f43c74 | render/MeshPreviewView.kt:187 | Drag a size handle and turn the shape by an MCP call meanwhile: no crash |
| 6 | Crash | OpenSCAD `cube(1e8);` or a small model placed very far off: millions of grid lines, or a loop that never ends, on the GL thread: frozen, then out of memory | test | c5375cd4 | render/MeshPreviewView.kt:621, :849 | Render `cube(1e8);`: a preview with a coarse grid |
| 7 | Crash | A scene of over 22.4 million triangles (96 bytes each, 2 GB; for example a 1 million triangle model, 23 copies): mapping the mesh file throws | test | 192992cc | render/Buffers.kt:26 | That model with 24 copies: the app stays open, the last copies are not drawn (see section 4) |
| 8 | Crash | A scene mesh the graphics memory has no room for: the driver's refusal was not looked at, then the buffer was filled and drawn. Can end in a driver crash, or an empty or broken plate | test for the refusal going unnoticed; the driver crash is suspected | 192992cc | render/PlateRenderer.kt:1130, :1175 | Same model on a phone with little memory: empty plate and one line in the log, no crash |
| 9 | Annoyance | A drag that ends exactly where it began, or along a locked axis, made an empty undo step, and Redo was gone | reading | 7047b81f | ui/components/Viewport.kt:343 | Move, Undo, drag the object against a locked axis: Redo still works |
| 10 | Annoyance | Build: switch the other objects between hidden, ghost and solid. Their shadows stayed as they were until something else changed | test | 49b68349 | render/PlateRenderer.kt:826 | Contact shadows on, Build, press the switch: shadows come and go with the objects |
| 11 | Annoyance | Close-up of a 2 mm detail: everything more than 20 times the camera's distance away was cut off, so the bed and objects behind had holes or were gone | test (numbers) | ef7b1b64 | render/Camera.kt:310, :399 | Zoom to a small detail seen from the side: the bed goes on to its edge |
| 12 | Annoyance | Selection outline with 16 bit shader numbers (Mali, PowerVR): the mask was read beside the pixel. Computed for 1080 x 2340: 9.5 % of the outline's pixels off by more than a quarter, so a ragged line | arithmetic, not seen | 65da3e9f | render/Shaders.kt:1040 | Select an object on a Mali phone, look at the right half of the outline: even line |
| 13 | Annoyance (debug) | MCP `perf` showed only dropped frames once the GL context had been lost (app long in the background) | test | aefc9a35 | render/GpuTimer.kt:28, render/PlateRenderer.kt:627 | Background until the view reloads, `perf`: GPU times again |

Uniforms after #3: 137 vectors in the mesh fragment shader, 84 in the vertex shader. GLES 3.0 guarantees 224 and 256.

New or changed unit tests: `ShadersTest`, `GridStepTest`, `MeshFactsTest`, `CameraTest`, `PreviewDataTest`. #1, #2, #4, #5,
#8, #9, #10, #12, #13 and C2 have none in the repo: they need a view, Compose or GL (Robolectric would be a new dependency).

## 3. Cost
| # | Work | Estimate | State | How to measure |
|---|---|---|---|---|
| C1 | Dimensions, measure ring and face arrow redrew the whole window at every display refresh over a still view | 60 to 120 window redraws a second for nothing | Fixed, d56b22e7: ui/components/Viewport.kt:1189, render/Camera.kt:49 | Dimensions on, hands off, `dumpsys gfxinfo <package> framestats` over 10 s: from about 600 frames to about 0 |
| C2 | A mouse or pen moving over a still view drew full 3D frames | Up to the display's rate while it moves | Fixed, b05bb919: render/PlateView.kt:400 | MCP `perf` while the mouse moves: "last frame" keeps getting older |
| C3 | Bounds of each new scene mesh, read value by value on the GL thread, twice | 1 M triangles on a PC: 88 to 27 ms; code not yet compiled by the runtime: 4.7 to 0.32 s. The hitch after each edit of a big scene | Fixed, 2e6d91ca: render/MeshFacts.kt | MCP `perf`, worst gap, after moving an object in a 1 M triangle scene |
| C4 | Translucent pass over every triangle, also with no modifier, blocker or tower on the plate | 0.49 of 2.36 ms GPU a frame at 228 k triangles (measured in NOTES-gl-audit.md) | Fixed, 4e30d876: render/PlateRenderer.kt:893 | MCP `perf`, one filament, no modifiers: no "translucent" line |
| C5 | Realistic mode: two passes for clear filaments run as soon as a translucent filament is loaded, used or not (render/PlateRenderer.kt:885, :888) | About 2 x C4 | Not fixed: needs the filaments that the mesh uses, painted ones too | MCP `perf`, "clear filaments", with a clear filament loaded but not used |
| C6 | Printer bed models: every bed shown stays in graphics memory until the context goes; the STL is read on the GL thread at first use (:395, :463) | A few MB per printer, one hitch | Not fixed: small | Switch through 10 printers, `dumpsys meminfo`, GL line |
| C7 | Uniform arrays and lists made anew each frame | A few KB a frame | Not fixed: noise next to the drawing (NOTES-gl-audit.md) | Allocation tracker over an orbit |

The picture stays the same with C1 to C4: same passes and data, except passes that draw nothing.

## 4. Not fixed
Need a decision:
- **A cut or refused scene (#7, #8) says so only in the log.** The slice is not affected, but the user sees copies missing. The
  toolpaths have a card for this; the scene mesh has neither a card nor the check against the graphics limit.
- Only the first 64 selected copies are highlighted and follow a drag live; the rest jump at the end (documented limit).
- More than 32 filaments: the ones above show number 32's colour. Nothing limits the count.
- Preview's move slider cuts the extrusions only: travel lines and markers of the top layer show whole
  (`ui/components/Viewport.kt:93`).

Suspected, no steps that show it for certain:
- Orthographic view: the eye sits 2000 mm behind the target (`render/Camera.kt:401`), so far plates of a large plate grid may be cut.
- G-code line numbers in the preview are floats: over 16.7 million lines they are no longer exact (engine side).
- A tap on an object while its last move is still being applied may show it at the old place for a moment.
- `render/BedShape.kt`: a bed outline with absurd coordinates in a preset could make the hatching very slow.

Looked at and held: GL calls off the GL thread (none found), buffers after a lost surface (made anew), index overflow (the only index
buffer is the small box of a travel line; the counts fit up to the 2 GB limit), picking with several plates, copies, mirrored and scaled
objects (the engine casts the ray with each copy's own inverse matrix, `core/jni/OrcaTools.cpp:264`), NaN (angle, distance and view size of the camera are clamped, handles
of a flat box return ratio 1).
Dropped after the second look: dragging near the horizon throws an object far off (the desktop does the same).
