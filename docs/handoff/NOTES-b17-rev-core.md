# Review b17: model readers, services, shape builder

Scope: `git diff 267da79e..HEAD` (HEAD e5cae2ca), 19 commits, in `core/`, `service/`, `scad/`, `ui/ShapeController.kt`, `ui/ScadController.kt`
(all under `android/app/src/main/java/app/orcaandroid/`). Found by reading the code; nothing was built or run.

No high-severity finding. Five confirmed: 1 medium, 4 low.

## 1. Medium: the "Slicing" notification can stay up after a Cancel tap (c2afb717)

`service/SliceService.kt:52` and `:64`

Scenario: Cancel is tapped twice, or once just as the slice ends.
1. The tap raises the service's last start id at once, but `onStartCommand` runs later on the main thread.
2. `sliceProgress` turns null in between. `stopSelfResult(lastStart)` still has the old id, returns false, and the service stays in the foreground.
3. The cancel start arrives. `job` is not null (the collector never ends), so line 52 does not stop the service either.
4. The StateFlow does not emit null again. The notification and the foreground service stay until the next slice; the wake lock runs until its timeout (30 min). Further Cancel taps do nothing.

Before the commit, `stopSelf()` stopped it regardless, and the late cancel start then stopped itself (`job == null`).

Fix: in the ACTION_CANCEL branch, use `if (job == null || c.sliceProgress.value == null)`, and there `if (stopSelfResult(startId))` also
`stopForeground(REMOVE)`. The protection for a pending real start stays.

## 2. Low: the print monitor can stay alive after a late Pause / Resume / Cancel tap (c2afb717)

`service/PrintMonitorService.kt:47-55` and `:117`

Scenario: an action button is tapped just as `finish()` runs. `stopSelf(lastStart)` is refused because of the pending action start. That start
only sends the command and returns. The poll job is over, so nothing stops the service: it stays started without a notification and its
`PrintHost` is not closed until the next print ends or the system stops it. The window is short.

Fix: in the action branch, once `control()` has returned, `if (job?.isActive != true) stopSelf(startId)`.

## 3. Low: a sketch whose turn follows a slider moves the wrong way when its drawing changes (8baa9111)

`scad/ShapeModel.kt:1173` (`fitSketch`)

`fitSketch` turns the shift by the raw `s.rot`. A field bound to a slider keeps its old raw value: `withField` only changes the slider
(`ui/ShapeController.kt`, `withField`).

Scenario: a sketch is tilted to rot.x = 90, a slider is made from that field, and the slider is set to 0. The drawing is then made longer on
one side in Y. The shift goes along Z instead of Y, so the shape leaves the workplane and the unchanged side moves. The old code used only
rot.z, so this case was right before. Its rot.z part had the same fault already.

Paths: `setSketch`, `withDims` (a slider that drives a side) and the calls in `ai/McpTools.kt`.

Fix: give `fitSketch` the resolved turn (`rot: D3 = s.rot`, callers pass `d.rot(s)`; in `withDims` the design with the new sliders).
Add a test with a bound rot.x whose raw value differs.

## 4. Low: OFF files with a face or vertex wrapped over several lines no longer open (601ce69c)

`core/MeshConvert.kt:215-229`

The new line-by-line path is taken when the file has at least vertices + faces lines. Wrapping only adds lines, so such files take it too.

Scenario: a face with many corners has its indices on two lines, or each coordinate has its own line. `require(k < l.size)` or the index
`[it % 3]` throws, `convert` returns null, and the user gets the "could not convert" message. The old token reader read these files.

Fix: take the line path only if every vertex line has at least 3 values and every face line at least k + 1; otherwise fall through to the
token reader below it.

## 5. Low: a glTF in metres with one broken vertex now opens 1000 times too small (55f45f48 with beafd96f)

`core/MeshConvert.kt:410-415`

`write3mf` now drops triangles with NaN / infinite corners, but the glTF size check runs before that. One NaN makes `minOf` / `maxOf` NaN,
`size < 1f` is false and the scale stays 1.

Scenario: a 0.1 m part with one NaN vertex opens as 0.1 mm. The NaN size itself is older; the new part is that the file now gets through the
converter in this state. The "saved in metres" offer may still let the user correct it.

Fix: skip non-finite values in the min / max loop.

## Checked, no finding

- Weld: only -0 and 0 are merged, per filament slot; separate parts are not joined by a tolerance.
- Winding: the corner swap for mirrored glTF, FBX and DAE is right, and the axis conversions keep handedness.
- FBX: shared meshes, 2-corner polygons (material index stays aligned), triangle count. DAE: `library_nodes`, empty geometries, step cap.
- Converted files in `converted-<ext>/`: the import takes the returned path, and the cache cleanup goes into folders.
- Moving a group with its own child, holding turned groups, slider renames in loft tops and paths, removing a slider.
- Undo: `commit` still makes one step per change. The same-code branch in `setShapes` saves the draft and respects the build hold.
- Closing or loading a design clears the open drawing; the build hold is released there too.

## Recommended next step

Fix 1 and 2 together (a few lines in the two services), then 3 with a unit test, then 4 and 5 in `MeshConvert.kt` with one small test file each.
None of them needs a design decision.
