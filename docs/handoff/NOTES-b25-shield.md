# Blitz 25, device-check item (2026-12-27): device checks on the TV test device

Release build r676 (CI run 52049905959) on the TV test device (arm64, 4 cores, 3 GB RAM, rooted), screen asleep, hidden display.
Scripts, frames and raw replies: `D:/build/b25 (this item's folder)`. State after: r676 stays installed; settings, session and user presets restored (checked by diff).

## 1. Vertex rays (71e53b76)

| Check | Result |
|---|---|
| Ray straight down at (65,186) plate 2 and (105,86) plate 1 on a refined 20 mm cube (grid lines): select and sculpt | PASS: both hit, height 20 -> 21.499 mm |
| Same at the exact vertices (65,186.25) and (105,86.25) | PASS: vertex selected at that point, height 20 -> 21.5 mm |
| Object turned 90 deg, scaled 200/200/100, exact vertex (110,90) | PASS: hit, 20 -> 20.945 mm |
| Object turned 30 deg, scaled 150/100/200, vertex at (106.495,93.75) | PASS: hit, 40 -> 42.08 mm |
| mesh_edit op cut (axis X), then a second cut with scale [100,130,130] | PASS: ring at x = 103; bulge at x = 95 (20 x 26 x 26 mm), screenshot looks right |
| Delta printer: round bed, origin in the middle (user preset made for the test; no delta system preset installed) | PASS: object_transform, mesh_edit and object_sculpt agree, coordinates from the bed's bounding-box corner |

## 2. Slicing status on a long slice (405b9eff)

Model: 20 mm cube scaled to 60 x 60 x 200 mm, 0.08 mm layers, gyroid 15 % (2498 layers), about 140-170 s with extra CPU load.

| Check | Result |
|---|---|
| Status follows the layers | PASS: "Generating G-code: layer 34, 440, 840, 1466, 2122 - 80 %", then "Writing preview..." |
| Cancel during the slice (notification's Cancel action, sent as root to SliceService) | PASS: slice reply ends with an error at once, progress gone, Slice button back, app alive |
| On-screen Cancel button with D-pad keys | NOT RUN: focus did not reach it in the few key presses tried (no visible focus ring in the capture); not shown to be a defect |
| Last layer number shown before "Writing preview" | NOT RUN (not measurable): the captures show 2072/2073 of 2498, but the recording holds back the last frames of a still screen |

The capture is scrcpy's recording: after the screen stops changing, the last frames stay unwritten (seen on the cancel check).

## Found on the way: the app is killed for memory on large slices

lowmemorykiller kills the foreground app; the MCP connection just drops. After one restart the app showed "Slicing was interrupted".

| Model (gyroid 15 %) | What happened |
|---|---|
| 180 x 180 x 200 mm, 0.1 mm | FAIL: killed 4 s after the slice call (about 1.5 GB held) |
| 100 x 100 x 200 mm, 0.1 mm | FAIL: killed in G-code generation at about layer 244 (RSS 1.36 GB at 18 s) |
| 70 x 70 x 200 mm, 0.08 mm | FAIL once (killed in G-code generation, after layer 2122), PASS once (peak 1.48 GB) |
| 60 x 60 x 200 mm, 0.08 mm | Slice PASS; FAIL at least once after it: killed while the preview loaded (about 0.87 GB, preview folder about 0.4 GB), Preview tab showed an empty plate just before |

Steps: cube.3mf, object_transform scale, settings_edit layer_height and sparse_infill_pattern, slice.
Caveat: the 70 and 60 mm runs had busy loops running for CPU load (more than intended: leftovers, see below), which do not use memory to speak of.

## Also seen (not chased)

- After preset_select to another printer preset (A1 to the round-bed user preset made from it), plate_describe and slice_result still show the plate's earlier slice.
- Test-harness slip: `kill` on the `timeout` wrappers left the busy loops running (12 by 01:11), so the slices from about 00:53 to 01:09 ran under heavier load than planned. All were killed; the script now uses `pkill -f b25load`.

## 3. slice() hang: EngineTest e01_calibrations loop

Builds r670 and r666 (D:/build/b24-wsa/et, D:/build/b24-hang/et666), fresh install before every run, the loop script in its `hang/` folder.
On a hang the script saves `debuggerd -b` stacks of all threads (stacks-*.txt), threads and logcat.

| Check | Result |
|---|---|
| r670, quiet device, 5 runs (41-43 s; run 1 133 s under leftover loops) | PASS 5 of 5 |
| r670, 4 busy loops, 4 runs (72-74 s) | PASS 4 of 4 |
| r666, quiet device, 5 runs (42-47 s) | PASS 5 of 5 |
| r666, 4 busy loops, 4 runs (74 s) | PASS 4 of 4 |

18 of 18 PASS, no hang, so no native stacks. The hang did not reproduce on real ARM; 0 of 18 does not rule it out
(WSA: 2 of 11 and 2 of 5, all while the PC was busy). Enginetest app uninstalled.

## Recommended next step

1. Memory on large slices: find out what holds about 1.5 GB during G-code generation and the preview load, and at least say
   "not enough memory" before or after being killed (compare with the desktop's peak for the same model).
2. HANG item: with no hang on real ARM, try `e01_calibrations` on WSA under PC load again and take stacks there, or wait
   for a report from a real device before changing engine code.
3. Vertex rays can leave the backlog.

## 4. Memory of large slices, old against new

OLD = r676 (CI run 52049905959), NEW = r679 (CI run 52084900466, c6c5a260). TV test device, screen asleep, hidden display, no extra CPU load.
Model: cube.3mf scaled, gyroid 15 %; "full" 60 x 60 x 200 mm at 0.08 mm (2498 layers), "half" 60 x 60 x 100, "quarter" 60 x 60 x 50,
"100" 100 x 100 x 200 at 0.1 mm. Second slice = same plate after sparse infill density 15 -> 16 %, preview still open.
Half and quarter were added because OLD never lived long enough to reslice the full model.
Scripts, samples (`runs/`), screenshots: D:/build/b25/shield2 (`run.py`, `an.py`, `sum.py`). NEW stays installed; settings, session,
user presets, history, projects restored (diff: same).

How measured: about every 1.5 s `dumpsys meminfo` (PSS, native heap alloc) and the Tegra graphics allocation of the process
(`/sys/kernel/debug/nvmap`, "GL"). Sampling costs some CPU, the same on both. All values MB; GL is partly inside PSS, do not add them.
The auto-slice starts about 4-5 s before the slice call, so times count from the first native-heap rise to the reply.
Kills: the process disappears, exit record SIGNALED 9, importance foreground.

### Verdicts

| Check | Result |
|---|---|
| 1. Full: survive first slice and preview | FAIL on both: OLD killed 3 of 3, NEW 4 of 4, about 16-24 s after the reply (preview loading or just loaded) |
| 1. Full: reslice through the preview | NOT RUN on both (app already dead) |
| 1. Half: first slice, preview, reslice | OLD FAIL 2 of 2 (killed 27 and 37 s after the first reply, preview already loaded); NEW PASS 3 of 3 |
| 1. Quarter: first slice and reslice | PASS both (OLD 3 of 3, NEW 1 of 1) |
| 2. 100 case | FAIL on both, as expected: killed in G-code generation 21-23 s after the call (OLD once, NEW twice; PSS 1413-1467, RSS 1357-1413) |
| 3. Preview complete and right (NEW) | PASS on the quarter model: layers 100 / 312 / 600, layer 312 pixel-identical to OLD; the other two differ by one layer of capture timing and look the same. Full-size preview not compared (app dies) |
| 3. Native heap falls while the preview is written (NEW) | PASS: full 682-687 -> 227-228 (run 4: 644 -> 235); OLD stays at 703-704 to the end |
| 4. Message after a memory kill with a lost slice | PASS: "Slicing was interrupted: the device ran out of memory. A larger layer height, ..." (app_state 4.8 s after start; exit record SIGNALED 9) |
| 4. Message after a memory kill without a lost slice | PASS: "The app was closed because the device ran out of memory. ..." (after a full run; SIGNALED 9) |
| 4. Normal restart (after force-stop) | PASS: no message in 20 s (exit record USER REQUESTED) |
| 5. On-screen Cancel by D-pad (NEW) | FAIL: not reached in two runs of 12 and 13 presses |

The messages were read through MCP `app_state`; the screen captures of them are stale frames and do not show the toast.

### Peaks and phases (MB; ranges are min-max over the runs)

| | OLD full (3) | NEW full (4) | OLD half (2) | NEW half (3) |
|---|---|---|---|---|
| Peak PSS | 1326-1441 | 1267-1347 | 1030-1043 | 1057-1112 |
| Peak RSS | 1192-1225 | 1179-1223 | 965-1051 | 1219-1247 (includes the reslice) |
| Native heap, G-code generation | 995 | 995 | 604 | 601-603 |
| Native heap, end of preview writing | 703-704 | 227-235 | 464 | 229 |
| Native heap, preview loaded / idle | 639-694 | 647-729 | 416 | 414-433 |
| GL, preview loaded | 526-634 (cut off by the kill) | 524-626 (cut off) | 788-808 | 781-804 |
| First slice, heap rise -> reply | 60-70 s | 53-56 s | 25-27 s | 19-20 s |
| of which preview writing | 28-37 s | 23-25 s | 11-12.5 s | 6-7 s |
| Preview load (reply -> GL at its top) | cut off | cut off | 17-24 s | 21-31 s |

| NEW half, second slice | 1 | 2 | 3 |
|---|---|---|---|
| Peak PSS while slicing / RSS | 979 / 1240 | 979 / 1247 | 966 / 1219 |
| Heap rise -> reply | 34 s | 43 s | 36 s |

| Quarter | OLD (3) | NEW (1) |
|---|---|---|
| Peak PSS / RSS | 724-767 / 922-953 | 801 / 883 |
| Preview load, first slice | 8.4-11.8 s | 8.4 s |
| GL while the second slice writes | 449-451 | 351 |

### Observations

- Full model: the peak does not differ beyond the scatter (PSS ranges overlap). The G-code generation peak is identical.
- Native heap during preview writing falls by about 450 MB on the full model with NEW, but is back at 640-730 once the preview is loaded, as on OLD.
- Slice to reply is shorter on NEW (ranges do not overlap, full and half). Preview load time shows no difference.
- GL memory of a loaded preview is about 3.7 times extrusions.bin (half: 215 MB file, about 800 MB), the same on both.
- During a second slice GL falls on NEW (half 782 -> 560-590) but not to the empty level of about 106.
- The last recorded frame before one full-size NEW kill shows the Preview tab with the whole tower at layer 2498 / 2498.

### Inferences (not shown by a measurement)

- The half model surviving on NEW (3 of 3, against 0 of 2) is not explained by the numbers: peak and idle PSS and GL are about equal.
  OLD ran before the install and NEW after it, on a device whose other memory use was not controlled or recorded. Treat it as likely but not proven.
- The full model dies while about 1.5 GB of graphics memory is being asked for (3.7 x 431 MB), on top of about 700 MB of native heap.

### Check 5, path taken

Panel open (not the user's tucked setting). DOWN (no visible focus), RIGHT (Add plate), DOWN x 8 (View, Add, Arrange, Auto orient,
Select multiple, Snap, Move along one axis, Measure), RIGHT, then in the second run DOWN, DOWN. On the toolbar focus shows as a tooltip
and a faint fill. After RIGHT from Measure no focus is visible anywhere, and Cancel was never highlighted. CENTER was not pressed.
Where the focus went is not known.

### Recommended next step

1. Cut the graphics memory of the toolpaths (fewer bytes per move on the GPU, or draw only a layer window / drop inner moves above a
   size limit), or show the "too large for the graphics memory" card before uploading when the size passes a share of device RAM.
2. Then find what still holds about 700 MB of native heap with the preview loaded.
3. Cancel on a TV: give it initial focus or a focus route (and check where RIGHT from the toolbar goes).

## 5. Where the 3.7 x may come from (code read 2026-12-27, r680; nothing measured or changed yet)

- extrusions.bin is 15 floats (60 bytes) a segment and is uploaded 1:1 (PlateRenderer.uploadPadded), once per preview as far as read.
  One copy is 1.0 x, so the other 2.7 x is not explained by the app's own buffer sizes.
- Slope from section 4's figures: GL quarter about 450 MB, half about 800 MB, for about 107 MB more file: about 3.3 x, so it is not mostly fixed render targets.
- Native heap on NEW goes 229 -> 416 (half) when the preview loads: about one file size. Guess: a driver copy in the heap. Untested.
- UPLOAD_STEP is 1 Mi floats (4 MB), glFinish every 64 MB (PlateRenderer.kt:54-55). Travels are uploaded too (24 bytes each), their share was not measured.

Next, in this order:
1. Small native GLES 3 program (NDK in D:/android_sdk/ndk, run by adb on SHIELD, pbuffer, nothing on screen): one 215 MB buffer; read nvmap and
   native heap after glBufferData(null), after the SubData steps, after glFinish, after a first instanced draw. Compare: SubData against
   glMapBufferRange (unsynchronized / invalidate), STATIC against DYNAMIC / STREAM, one buffer against 16-32 MB buffers. No CI build needed.
   If one way stays near 1 x, use it: that is the biggest win and the look cannot change.
2. Also rule out a second upload of the same plate (extras, setPreview called twice): log the uploads.
3. Then a packed GPU record, 60 -> 40 bytes: P0, P1, height as floats (joints and layer edges need them exact); width, speed, fan, temperature,
   rate as half floats; role + label and extruder as bytes. The G-code line column stays in the file only (Buffers.gcodeLine reads the mapping).
   Attribute setup: PlateRenderer.drawExtrusions; the role tag must arrive in PATH_VS as the same number (role + 32 * (label + 1), up to 191, fits a byte).
   Compare shots before / after.
4. Fallback: the existing NO_MEMORY card before the upload when the estimate passes a share of the device's RAM.

### Step 1 result (2026-12-27, SHIELD, native test programs in D:/build/b26-gles, app not started, app code not changed)

One 215 MB STATIC buffer, one run each unless noted; MB; nvmap = graphics memory, heap = native heap (59 without a copy):

| Upload | nvmap after upload | heap while the buffer lives |
|---|---|---|
| glBufferSubData, 4 MB steps (as the app does now) | 234 | 274 |
| glBufferData with the data | 234 | 274 |
| glMapBufferRange WRITE + INVALIDATE_RANGE | 226-230 | 59 |
| same map, but one 60-byte pad written by glBufferSubData | 296 (with FBO 63) | 274 |
| same map, pads mapped too | 296 (with FBO 63) | 59 |

- **Any glBufferSubData on the buffer, even 60 bytes, brings a heap copy of the whole buffer** until it is deleted. So fillBuffer AND both pads
  in uploadPadded must map. An empty glBufferData first (reused name) is harmless. glFinish makes no difference to the copy.
- Map gave about 200 MB more available memory at 215 MB (990 against 771) and was not slower.
- Worse, don't use: map on a DYNAMIC buffer (stays mapped, memory left after delete), MAP_UNSYNCHRONIZED (heap 274, rss 538).
- 14 buffers of 16 MB instead of one: no gain.
- App-like drawing (4x MSAA 1080p FBO, instanced boxes, 10 attributes) adds about 100 MB nvmap in the first frames at 215 MB, 35-40 at 100 MB;
  about that much stays after the buffer is deleted. Cause not known.
- **Not explained:** the app's GL is about 3.3-3.7 x the file, the test about 1.6 x beyond its FBO. Mapping removes the heap copy, not this.
  Suspects, unchecked: the same plate uploaded twice (Viewport.kt:905-922 has separate effects for setPreview and setPreviewExtras; extras are
  all results whose key != previewPlate), travel buffers, render targets.
- Untested: the map path in the app, a map at 431 MB, and any phone / Chromebook GPU.

Rerun: `PAD=60 PADMAP=1 EMPTY=1 /data/local/tmp/gq map static 215 215` (as root by adb; sources gm.c, ga.c, gp.c, gq.c; outputs run1-4.txt).
App memory timeline of a run: `python D:/build/b25/shield2/tl.py new-qtr`.

### r682 in the app (2026-12-27, SHIELD, mapped uploads, commit b0652c63)

Cube 60 x 60 mm, 0.08 mm, gyroid; peaks in MB; one run each:

| Run | Result | PSS | RSS | native heap | GL |
|---|---|---|---|---|---|
| r680 quarter, 2 slices | pass | 691 | 880 | 430 | 459 |
| r682 quarter, 2 slices | pass | 718 | 880 | 495 | 459 |
| r680 half | killed 22 s after the first slice reply | 1058 | 978 | 603 | 792 |
| r682 half, 2 slices | pass | 988 | 1257 | 650 | 812 |
| r682 full | killed 22 s after the first slice reply | 1218 | 1200 | 995 | 798, still rising |

- **The heap copy is gone in the app:** half with the preview loaded: heap 415 -> 225, PSS about 710 -> 530. Full: heap 235-290 (r679: 647-729).
  Peaks don't show it, because they fall in the slicing phase. Survival of half varies (r679 passed 3 of 3), so one r680 kill proves little.
- **The full model still dies**, now from graphics memory.
- **Second upload ruled out:** the log shows the toolpaths uploaded once per slice (quarter 106 MB, half 215 MB, full 432 MB).
- **Graphics memory keeps growing after the upload:** half 456 -> 804 over about 15 s, then flat.
- Allocation list, half settled (`/sys/kernel/debug/nvmap/iovmm/allocations`, 846 MB in total): the toolpath buffer once (210 MB) and
  **244 blocks of 2 MB (500 MB)**; the rest is small. So it is neither render targets nor a second toolpath buffer.
  What fills the blocks is unknown. How many exist before the preview loads was not measured.
  Guess, untested: the driver takes them while drawing (drawExtrusions sets 10 instanced attributes per 16384-segment chunk).
- Look: quarter preview at layers 99/311/599 matches the earlier shots by eye (shots/r682cmp.png). shots.py asks for hi, then hi-1; the earlier
  shots caught the frame before, so their label is one layer higher. Not a pixel comparison: the infill density differs too.
- Untested: r682 on phone / Chromebook GPUs.

Next: count the 2 MB blocks over time, first in the app (before the slice, after the upload, while drawing), then in gq with the app's chunked
draw. Vary one thing at a time: chunk size, attributes per draw, one VAO per chunk, number of frames. Then the packed record (step 3) and the card (step 4).
Harness: `one.sh <name> <z%> [passes]` (run + upload log), `sum2.py <names>`, `alloc.sh` (block list over time, never run: push it with MSYS_NO_PATHCONV=1).
h.py start_vd() fails here: start the display with `TARGET=shield bash ~/orca-android-tools/orca-vd.sh start` from Git Bash. backup() first, restore() after.

### What the 2 MB blocks are (2026-12-27, SHIELD, native test D:/build/b26-gles gr, one 215 MB buffer, app not started)

| Variant | 2 MB blocks | nvmap MB | rss MB | frame ms |
|---|---|---|---|---|
| app's chunked draw, 60 frames | 41 after frame 1, 57 from frame 20 on | 395 | 196 | 460 |
| 1024 segments per draw | 55 | 391 | 192 | 467 |
| 262144 segments per draw | 57 | 395 | 196 | 458 |
| 4 attributes instead of 10 | 57 | 395 | 196 | 451 |
| 3 indices per instance instead of 36 | 4 | 289 | 90 | 322 |
| **glFinish every 16 draws** | **6** | **293** | **94** | **461** |

- The blocks hold work the GPU hasn't drawn yet. Chunk size and attribute count don't matter; how far the CPU runs ahead does.
  They stay after the buffer is deleted (180 MB nvmap kept, 78 MB with the wait).
- Inferred: driver commands, about 4 bytes per instance. Also inferred, not measured: the app's 244 blocks have the same cause.
- Fix in drawExtrusions: glFinish after every 16 x 16384 segments, only when GL_RENDERER contains "Tegra". Tested in r683, below.
  Other GPUs keep the old path: a mid-frame wait is probably expensive on tiled ones (not measured).

### r683 in the app: the wait works, the full model passes (2026-12-27, SHIELD, run 52216770731)

Same cube; peaks in MB:

| Run | Result | PSS | RSS | native heap | GL | 2 MB blocks |
|---|---|---|---|---|---|---|
| r682 half | pass | 904 | 824 | 603 | 800 | 5 after the upload, 241 after 16 s of drawing |
| r683 half | pass | 955 | 888 | 674 | 350 | 4-15 |
| r682 full (earlier) | killed 22 s after the reply | 1218 | 1200 | 995 | 798, rising | - |
| r683 full | pass | 1245 | 1224 | 995 | 552 | 5-15 |
| r683 full, 2 slices in a row | pass, same process | 1326 | 1288 | 1045 | 592 | - |

- Three full-model slices, no kill. The blocks grow only once drawing starts, so the native test's cause holds in the app.
- PSS and heap peaks come from the slicing phase, which this change doesn't touch; that is now the limit (heap about 1 GB while slicing).
- Look: half at layers 100 and 312, r682 against r683, same by eye.
- Not measured: frame time in the app (native test: unchanged), touch feel, a plate larger than this one.
- Harness: `two.sh <name> <z%> <count seconds>` = one.sh plus the block count over time (cnt.sh; prep.py first, done.py after).

### Packed record, 60 -> 40 bytes (step 3, coded 2026-12-27, NOT yet run on any device; CI run 52234924805 passed, use the newer 52243398578)

- PackedExtrusions.kt packs while uploading, straight into the mapped buffer (4 MB steps, same glFinish rhythm); the file keeps its 15 floats.
  Layout: P0, P1, height floats; width, speed, fan, temperature, rate half floats; role tag and extruder bytes. Shaders not changed.
- The colour range is rounded to half floats too: otherwise a plate with one width everywhere would leave the bottom colour of the scale.
- Expected, not measured: the toolpath buffer goes 432 -> 288 MB (full), 215 -> 143 (half), 106 -> 71 (quarter).
- Unit tests pass (1221, 3 new: every half float, rounding, field positions).
- Blocked: the TV was awake and in use, the phone not connected.

Device check, in this order (TV asleep; r683 must still be installed for the "before" shots):
1. In D:/build/b25/shield2: `python -I prep.py`, start the display, `bash one.sh r683-q2 250 1`, then `python -I sch.py r683` (new: all 8 colour
   schemes plus a low layer, never run yet). Check that the shots show the Preview.
2. Install the new build with `adb install -r`, `prep.py` must not run twice (backup exists), display again, `one.sh new-q 250 1`, `sch.py new`.
   Compare by pixels; half rounding may move a colour by one step, joints and edges must not move.
3. `two.sh new-half 500 90` and `two.sh new-full 1000 150` against r683 (GL 350 and 552 MB). Upload time: log line "toolpaths uploaded ... ms"
   (r683 did not log it).
4. `python -I done.py`, then write the results here.

### Too many moves for this device: refused before the upload (coded 2026-12-27, 765e0ced, NOT yet run on any device)

- Limit: total RAM / 6, about 480 MB on SHIELD (432 MB of toolpaths ran in r683). It counts the packed toolpaths, travels and markers
  of the selected plate and the other sliced plates together. The sixth is an estimate; more than 432 MB was never measured.
- Selected plate over the limit: nothing uploaded, card `preview_device_memory`. The others are freed when the selected one needs
  the room and come back as far as they fit; one that doesn't fit is only logged ("another plate's toolpaths not shown"), no card.
- 1223 unit tests pass (2 new: byte count, the 432 MB case stays allowed). The renderer's order of freeing and uploading has no test.

Device check, after the packed record's steps:
1. Full model on one plate: must still show (about 288 MB expected), no card.
2. The same model sliced on two plates: together over the limit, so only the selected one shows, with the log line. Switch plates:
   the other one must appear, and no kill.
3. The card itself needs one plate over 480 MB packed; the known larger model dies in the G-code generation. Without such a plate
   use a debug build with a lower limit, and say so in the result.

### Toolpaths leave the GPU while a slice runs (2026-12-28, native test on SHIELD; the fix is NOT yet run in the app)

r686 and r687 were killed while a second full plate, or the same one again, was sliced: native heap about 1 GB plus 405-425 MB of
graphics memory, PSS 1321-1374 MB. The same slice with only the 102-117 MB baseline passes at 1240-1270 MB. That it was a low-memory
kill is inferred.

Native GL test (D:/build/b26-gles, run7.sh and run8.sh; one 292 MB buffer, nvmap MB, 66 MB without it):

| What | Before -> after |
|---|---|
| glBufferData(0) with draws in flight, then 3 frames and 2 s | 372 -> 372 |
| the same, then a new upload into the same buffer | 372 -> 664 |
| glDeleteBuffers with draws in flight, then frames, 1 s, glFinish (two buffers) | 664 -> 660 |
| glFinish, then glDeleteBuffers (two buffers) | 660 -> 368 |
| glFinish (8 ms), then glBufferData(0) | 372 -> 78 |

- Storage released while the GPU still draws from it stays, whichever call releases it, until a later release made while the GPU is
  idle. r687 showed the same: 697 MB after a plate switch, 417-421 MB while slicing again.
- Fix: glFinish before every release of toolpaths. On devices with up to 4 GB the toolpaths of all plates also leave while any slice
  runs (also a background one) and come back after it, unless they are small (RAM / 64). The models show meanwhile.
- 4 GB and RAM / 64 are estimates. Other buffers uploaded again in use (models, paint) may leak the same way; not looked at.
- App check: `python -I mem_check.py <name>` in D:/build/b25/shield2, between prep.py and done.py. It prints PASS or FAIL per check.
  It needs 2366 MB free on /data to keep 1 GB free (477 MB per full plate, up to 412 more while slicing again); 1727 MB were free.
