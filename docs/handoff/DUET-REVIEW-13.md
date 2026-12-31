# Review 13: shape builder, sketches and OpenSCAD (task 13)

Base: the work branch at 220825fd. Read in full: `scad/*.kt`, `ui/ScadController.kt`, `ui/ShapeController.kt`, `ui/Measure.kt`,
`ui/scad/*.kt` (9404 lines), and their callers (`ai/McpTools.kt`, `NumberField`, `set_volumes`, the 3MF loader, the OpenSCAD
bridge). Paths are under `android/app/src/main/java/app/orcaandroid/`, line numbers are in this branch, after its fixes.

## 1. What ran, and what did not
- **Nothing ran on a device or an emulator, and no Gradle build was made** (no Android SDK here): CI has to build it. The app's
  Kotlin (without `ui/MainActivity.kt`) was compiled on a plain JVM with small stand-ins for AndroidX: 0 errors.
- Unit tests: all of `app/src/test` passes that way, 1287 tests, 24 of them new. The tests for the fixes were run against the old logic too: they fail there.
- OpenSCAD: Ubuntu's 2021.01 with the MCAD version the app pins, Liberation fonts. **The app's own OpenSCAD (a 2026 commit
  with the Manifold backend) was not run**; its Customizer, name lookup and import rules were read in its source.
- Templates: 357 renders (all 8 at default, each slider at both ends, and up to 40 mixed corners each), then 143 of the three
  corrected ones with more corners. Before: Box 18 of 54, Spacer 4 of 42, Gear 2 of 25 wrong; the other five hold. After: 0.
- Snippets: all 26 as they are, all 11 wraps around a cube, and each inserted at 4 places of the Box template: they parse. Only a
  cursor between an `if` line and its `else` breaks the code, whatever is inserted.
- Shapes: 200 designs (every kind x edges / hollow / open top, five odd sizes from 0.2 to 500 mm, turned + mirrored, all fields
  on sliders named `sides`, `max`, `n`, `a`; 30 sketches with arcs, holes, twist, loft, coil, sweep; texts with quotes, `\`, `//`;
  the parts; groups). Compared: size against the builder's box, closed surface, direction of the faces, number of pieces.
- Each finding was checked a second time from the other side (looking for the code that would prevent it) by the same reader:
  there was no second one here. What did not survive is not listed.

## 2. Findings, all confirmed and fixed here (one commit each)

| # | Severity | What the user sees, with steps | Fixed in | File:line | Device step |
|---|---|---|---|---|---|
| 1 | Data loss | Template Box, set width 80 in the Customizer, close the editor, open it again (or "Edit" the object of a saved project): every number and vector is back at its default, and the next slider puts that on the plate. The saved values are text, and text was not a number | ccafe766 | scad/ScadModel.kt:37, ui/ScadController.kt:789 | Width 80, close, open: still 80 |
| 2 | Data loss | The draft once placed "box.stl"; in another project your own imported `box.stl` lies on the plate. Open the editor, move a slider: your model is replaced (Undo brings it back) | 31c9c09d | ui/ScadController.kt:150 | Those steps: your model stays |
| 3 | Wrong print | Build two shapes of different height, save the project, open it again without closing the app, move one shape: each shape ends up half its own height too low, so they no longer stand on one level. Also with two projects whose design has the same name. The 3MF loader centres each mesh, the code took them for the ones it had placed | 17ac2137 | ui/ScadController.kt:161, :1286 | Box 10 mm + box 30 mm, save, open, move one: both on the bed |
| 4 | Wrong print | Parts > Hinge: the loose leaf reached into the bore and touched the pin, so it prints as one piece (OpenSCAD: 1 piece before, 2 after) | b01248e4 | scad/Parts.kt:64 | Slice the hinge: gap all round the pin |
| 5 | Wrong result | A shape repeated in a circle, grouped, merged, aligned, duplicated or saved as a part: the circle's centre stayed behind, the copies scatter (18 mm off in the test) and stay so after Ungroup | fe67e3e3 | scad/ShapeModel.kt:54, ui/ShapeController.kt:1121 | 4 pegs in a circle + a box, Group: nothing moves |
| 6 | Wrong result | Template Box, width 30, corner radius 20: the box gets 50 mm wide (width 10: 70 mm). Spacer, square, large hole: four loose corners. Gear, 8 teeth, pitch 2, bore 20: nothing left | bb7d0d6a | scad/ScadTemplates.kt:55, :134, :243 | Box, width 10, radius 20: 10 mm wide |
| 7 | Wrong result | An STL in metres or inches (0.0254 across) made 25.4 mm wide in the builder comes out 25.8 mm; a group at Scale 1.25 % is 4 % too big. The code rounded to 0.001 | e8b41430 | scad/ShapeModel.kt:983, :1059 | Import such an STL, width 25.4, measure |
| 8 | Wrong result | Close the editor before OpenSCAD has started: the parameter request waited for ever and held the queue. Every later + Shape or + Text shows its busy dialog until Cancel | c3fe7cfe | ui/ScadController.kt:559, scad/ScadClient.kt:83 | After a fresh start open the editor, Back at once, + Shape: it appears |
| 9 | Wrong result | A design saved as `.scad` opens as plain code, without its shapes, once "Round shapes: detail" or the app version changed. The file now carries a hash of its code; files saved before keep the old check | 00444a57 | ui/ScadController.kt:125 | Save, change the detail, open: Shapes tab |
| 10 | Wrong result | Import STL in the builder, file without `.stl` in its name: the shape is added but never drawn ("came out empty") | b72f0515 | ui/ShapeController.kt:580 | Import a file called `model` |
| 11 | Wrong result | A hole whose turn follows a slider (now 90°), "Hole for..." Countersunk: a cone is cut beside it, upright | 891f3cdb | ui/ShapeController.kt:1118 | Those steps: the hint shows, no cone |
| 12 | Annoyance | A number with no range in the code (`gap = 0.25;`) shows as 0 in the Customizer | 7323356e | scad/ScadModel.kt:29 | Open a file with such a line |
| 13 | Annoyance | "Add a slider" named "Module" (a gear word), "For" or "Use" writes code that does not parse; with a name that is taken the message names the wrong variable | 955e144e | scad/ScadSnippets.kt:174, ui/scad/ScadEditor.kt:239 | Add "Module": `v_module`, no error |
| 14 | Annoyance | Live preview off, drag a slider: the old preview is not marked as out of date | a65f8af5 | ui/ScadController.kt:609, :660 | Those steps: the chip shows |
| 15 | Annoyance | A rounded box or ring made by `design_set` without radius / thickness shows 3 / 8 mm but is made with 2 / 5 | 971a1d87 | ui/scad/ShapeBuilder.kt:469 | `design_set` with a bare rounded_box |

No unit test: 6 (rendered instead), 8, 10, 14, 15 (they need Android classes; read and compiled only). For 10 OpenSCAD was run
on a file without the extension.

## 3. Not fixed

Decisions (a user may want it as it is):
- Dragging, nudging or typing the position of a shape repeated in a circle moves the shape but not the circle's centre
  (ui/ShapeController.kt:259, :818): dragged 10 mm, the ring gets wider instead of moving. It is also the only direct way to set
  the ring's radius. Options: move the ring and add a radius field, or leave it.
- A sweep whose box was resized goes back to 1:1 at Done, also when nothing was drawn, and when a slider changes its path
  (scad/ShapeModel.kt:1211). A test calls that intended; the comment in `setPath` says an unchanged path keeps the scale.
- The editor's draft remembers its object by name only. In a project with another *design* of that name, a slider in the draft
  replaces that design's object (finding 2 is fixed for models without a design). It needs an id kept with the object.

Known limits seen, small:
- A coil's box counts the profile's height only (H 8 for a coil 44 mm high), so Align top and the tap boxes are off.
- A six-sided prism with D 20 is 17.3 mm deep: W and D are corner to corner (the nut pockets rely on it).
- A drawing whose lines cross: extruded it is filled as drawn, as a coil the solid came out inside out. Nothing warns.
- Renaming a countersunk hole and picking another preset leaves the old cone (it is found by name, ui/ShapeController.kt:766).
- A preview still running for the old code is not stopped when the code changes or another design is loaded: a heavy one holds
  back the new preview and its sliders until Stop (ui/ScadController.kt:495, :699). Stopping it costs a restart of the helper.

Suspected, no steps found:
- After two crashes of the `:scad` helper within a minute Android may wait long before it starts it again; a request then waits
  without a message (scad/ScadClient.kt, `request`).
- `saveDraft(now)` and a delayed save that has just begun could write in the wrong order (ui/ScadController.kt:799), some
  milliseconds wide.

Outside this task's files:
- ai/McpTools.kt `toPlate`: the question says "replaces <name>" for any object of that name; since finding 2 a model without a
  design is no longer replaced, a new object is added.

## 4. Checked without a finding
Quotes, backslashes, line ends and `//` in names and texts; decimal commas (numbers are written with ROOT, typed ones accept
both); negative and zero sizes (clamped to 0.01, a slider at 0 gives a named "came out empty"); arcs up to 3/4 of a circle and
the split of an arc; repeated corners; open, closed and hairpin paths; loft with outlines drawn either way round; the constraint
solver's renumbering after a corner is deleted or a side split; binary and ASCII STL, by the same size rule as OpenSCAD's; undo
with drags, typing and the Customizer; rotation and process death with a drawing open; a render finishing after another design
was loaded; Measure (parallel and tilted faces, rings, axis lock, reference scale); the screw, nut and magnet table.
