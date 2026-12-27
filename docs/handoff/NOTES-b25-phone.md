# Blitz 25: r677 and r679 on the phone (2026-12-27, 02:01-02:40)

A = r677, B = r679 (c6c5a260). Both installed over r658 with `adb install -r`. The app ran on a hidden display while the phone dozed. Taps are dropped in that state, so everything went through MCP plus screenshots. Checks that need a tap are NOT RUN. Raw data: D:/build/b25/phone (shots/, mem-*.csv; backup/ is private).

## Results

| Check | A | B | Evidence |
|---|---|---|---|
| 1 Start with the user's data, MCP, no crash | PASS | PASS | Session opens with 2 plates and 2 objects, phase ready; crash buffer empty, no FATAL |
| 2 MCP tools, plate_describe, view_state, view_set | PASS | PASS | A: 60 tools, 36,872 bytes. view_set reads back equal, the screenshot agrees, replies short |
| 3 Slice a small model, preview | PASS | PASS | A: 20 mm cube, 100 layers, 16 min, 3.7 g. B: cubes and the tall cube of check 6 |
| 3 G-code text, graphics-memory card | NOT RUN | NOT RUN | Needs a tap |
| 4a Round bed: bed and shadow end at the outline | - | PASS | shots/zB4.png; no shader error, GLSL or GL_INVALID line in logcat |
| 4b Overlapping part alone, centre outside: slicer's error | "Plate 1 is empty" | PASS | "Slicing failed: No object lies completely inside the print volume", card "Slicing plate 1 failed" |
| 4b Fit card | - | not shown | object_fit_check says "Everything fits the printer.": it tests size and pose, not position (OrcaScene.cpp:1479-1510) |
| 4c Part in the bounding-box corner | - | PASS for the state | Listed "Off the plates". The wording "1 object outside the plates" is NOT RUN (toast after a tap) |
| 4d Add plate keeps the overlapping part, moves the corner one | NOT RUN | NOT RUN | Needs a tap. Inference from add_plate (OrcaScene.cpp:2140ff): it should |
| 4e Second part does not land on the overlapping one | - | PASS | Duplicate and arrange both without overlap |
| 4 One part inside, one across the edge | not run | **FAIL** | Bug 1 |
| 4 Rectangular bed, two plates | PASS | PASS | Same picture as A; both plates slice, 3.702 g each |
| 5 Stale slice, auto slice OFF | PASS | PASS | "Slice result ... cleared.", then slice_result "not sliced yet" |
| 5 Stale slice, auto slice ON | PASS | PASS | B: the exported G-code names the new preset and has its round printable_area |
| 6 Memory, first slice | - | no gain | Table below |
| 6 Memory, reslice | - | PASS | Peak about 300 MB (18 %) lower |
| 6 Preview complete and right | PASS | PASS | Layers 300, 1250 and 2498 (shots/A-L.png, B-L.png) |
| 7 No false memory message after a restart | - | PASS | shots/B-restart.png; exit-info shows only my force-stops and the package update |

"-" = not separately recorded on A.

## Memory (60x60x200 mm cube, 0.08 mm, gyroid 15 %, 2498 layers), MB

Same result on both builds: 14 h 48 min, 181.479 g; resliced with 3 walls 15 h 14 min, 203.142 g.

| Run | Slice call | Peak PSS | Peak native heap | Graphics | PSS at end | Memory settled after the reply |
|---|---|---|---|---|---|---|
| A first | 12.4 s | 1317 | 869 | 457 | 1114 | 6.2 s |
| B first | 16.4 s | 1348 | 846 | 457 | 1118 | about 9.4 s |
| B first, repeat | 14.4 s | 1330 | 941 | 457 | 1150 | about 10.4 s |
| A reslice | 11.2 s | **1625** | 817 | 457-464 throughout | 1108 | 5.6 s |
| B reslice | 13.9 s | **1328** | 798 | 40-47 while slicing, then 449 | 1141 | about 8.3 s |

- Observation: on B the old preview's graphics memory is gone while the reslice runs. That accounts for the lower peak (inference).
- Observation: on B the slice call took 2-4 s longer and memory settled 2-5 s later. One or two runs each, and the phone reported light thermal throttling (status 1) during B and was not checked during A, so the cause is unknown.
- "Memory settled" stands in for the preview load time. The graphics memory was loaded about 1 s after the reply on both.

## Bugs

**1. A part across the bed edge is left out of the slice without a word (B, FAIL).**
- Steps: put one 20 mm part in the middle and a second across the bed edge on the same plate, then slice.
- Expected: an error or a warning that names the second part.
- Seen: "No warnings". Only the inner part is in the result. Round bed (parts 20x20x80): 12.862 g, all extrusion in the exported G-code within 13.85 mm of the centre, one part in the preview. Rectangular 256 mm bed (20 mm cubes): 3.702 g, which is one cube.
- Cause: OrcaEngine.cpp:675 throws only when `update_print_volume_state()` returns 0, so when no object at all is inside.
- The line dates from the first port (1ccf88c4), so the rectangular case is probably old (inference, not run on A).
- On a round bed 478c885f makes it matter more: A listed the overlapping part as "Off the plates", B counts it as on the plate.

**2. Coloured specks in the 3D view (A, intermittent).**
- Seen: 3700-3900 single pixels in random colours that stay in place, in 3 of 5 looks on A, also in view_screenshot. `supersample off` removes them, `still` brings them back. Not seen in the one attempt on B, which does not prove them gone.
- Inference, not proven: Accumulator.kt:107 allocates the half-float sum texture without contents, and end() (Accumulator.kt:47-57) blends the first frame with weight 1. A NaN or Inf left in that memory times 0 stays NaN.
- Possible fix: no blending when the weight is 1, or clear sumFbo in targets().

Smaller observations: the slice error card stays after the part has been moved or arranged, until it is closed (not compared with A). A round-bed preset derived from a rectangular printer still shows that printer's plate artwork beside the circle (same on A).

## Final phone state

- r679 installed (was r658), app stopped, hidden display stopped, phone Dozing, my port forward removed.
- Settings, session and user presets restored from the backup. SHA-256 comparison outside the bundled profiles: 1334 of 1335 files equal. The one that differs is shared_prefs/orca.xml, where only `resources_version` changed; left as r679 wrote it. The bundled profiles (files/data/system) were refreshed by the app update and not reverted.
- The AI-tools/MCP switches and auto slice are as before the tests. My test preset is deleted.
- **The main screen lit up for 10 s at 02:35:55.** Starting the hidden display woke the phone (logcat: WAKE_REASON_DISPLAY_GROUP_ADDED); it dozed again at 02:36:05. This broke the "never wake" rule. Nothing was unlocked and the app was only on the hidden display. The first start, about 02:03, very probably did the same (inference, the log no longer reaches back). I ran no tests after noticing it.
- So `orca-vd.sh start` wakes this phone, and "work only while it dozes" cannot be kept with it as it is.

Recommended next step: make Slice name every part that is not completely inside the print volume (OrcaEngine.cpp:675) before a release, then run the tap-only checks (3 G-code text, 4c wording, 4d Add plate) on a screen that takes taps.
