# Blitz 25 review: f68f6249..dd881b86 (b25-int)

By reading only: nothing was compiled or run. Kotlin paths are under `android/app/src/main/java/app/orcaandroid/`, C++ under `android/core/jni/`.

## Findings

**1. Medium: the G-code text view removes the "no graphics memory" card.** `ui/preview/PreviewPanel.kt:318`, `render/Buffers.kt:82` (`load`)
- Case: the selected plate's toolpaths don't fit in the graphics memory, so the GL thread records NO_MEMORY (`ui/components/Viewport.kt:152`) and the card shows. Turn on the G-code text: `GcodeView` calls `PreviewData.load(r.previewDir)`, the files read fine, and `load` records null for that folder. The card goes away and the 3D view is still empty.
- With the text view already open, the same call runs after `indexLines` of the whole file, so on a large file it lands after the GL failure and the card only flashes.
- Fix: `PreviewData.read(r.previewDir).data` in `GcodeView`. It only wants the line numbers and should not report anything.

**2. Low: a part whose centre is in the corner beside a round bed, but which overlaps the bed, no longer gets the fit help.** `OrcaScene.cpp:82` (`plate_on_bed`), `ui/SliceController.kt:73`
- Case: such a part alone on the plate, tap Slice. It is now on plate -1, so `objectsOn(plate)` is empty and the user gets the "nothing to slice" toast. Before, the engine refused with "No object lies completely inside the print volume" and `checkFit()` ran for the fit card. The only hint left is the "outside" count in the objects menu (`ui/prepare/PrepareOverlay.kt:510`).
- With other parts on the plate the print is the same as before: the slicer already left this one out.
- Fix: in the empty case, when `scene.outsideCount > 0`, say that parts lie off the plate (or run `checkFit()`).

**3. Low: "Add plate" moves that same part to the new plate.** `OrcaScene.cpp:2154`
- Case: round bed, one part with its centre just outside the circle, Add plate. `plate_of` gives -1, so the part counts as a floater and lands in the middle of the new plate. Before, it stayed where it was. `delete_plates` (:2197) and `relayout` (:408) still use the bounding box, so only this path moves it.
- Fix: `plate_at(c, m_plates.size(), rect)` at 2154, unless the move is wanted.

**4. Low: adding or arranging parts no longer sees that part as an obstacle.** `OrcaScene.cpp:521`, `OrcaExtras.cpp:150`
- Case: the part from 2 reaches onto the bed; add a large part. The plate counts as empty, so the new part goes in the centre and can overlap it. The printed result is right (the straddler is not printed), the view shows an overlap.
- Fix: none needed if 2 tells the user; otherwise test the footprint against the bed, not the centre.

## Not settled

- PrusaLink: `named` (`net/HttpHosts.kt`, `PrusaLinkHost`) is keyed by job id only. If a printer restarts its ids while the host object lives, the old file name shows for the new job. Whether the firmware reuses ids: not checked.
- NO_MEMORY has no success path that clears it after a GL upload; the next `load()` does. If the EGL context is lost and made again on the same view, I did not find what uploads the selected preview again (`render/PlateRenderer.kt:584`). Older behaviour, but the card would not explain that empty view.

## Questions that turned out fine

1. `adoptSetup`: no lost unsaved mark. `adoptScene` keeps `projectDirty || dirty`, and undo / redo flags come from the engine's scene; the call neither pushes nor clears an undo step.
2. `plate_on_bed`: signatures match the pinned source, no compile error seen. Dragging is GL only and the engine runs at the drop. The hull is rebuilt per copy and call; next to the bounding box made in the same call I expect that to be small (not measured).
3. Other card cases: a reslice clears the entries (`Notices.kt`, result null) and the viewport's `load()` clears its own before the upload. An extra plate's failure is stored under its own folder, shows no card for the selected plate, and is judged again when that plate is selected.
4. HttpHosts: no shared helper changed its meaning for another host. `foundBase`, `ran` and `named` are volatile and replaced whole. `ElegooHost` passes OctoPrint's new FINISHED / STOPPED through as intended. An old job at 100 % gives no false "print finished": `PrintMonitorRules.result` needs a job seen running.
5. MCP replies: names and before / after values read correct, and `optionStates` is refreshed before the reply. `view_state` / `view_set` add and subtract the same plate corner. New: a bad `plate` in `view_set` is now an error also without `view: fit`.
6. `SHADOW_FS`: valid GLSL ES 3.00 by reading. The outline is cut to 64 points at most, and the bed boxes follow `plateOrigins` order.

Not reviewed: test files, hosttest scripts and the NOTES files in the diff.

## Recommended next step

Fix 1 (one line) before the merge, then compile the engine and try 2 and 3 on a round-bed printer profile.
