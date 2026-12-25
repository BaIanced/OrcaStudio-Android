# Review before the merge to main (blitz 24, 2026-12-25)

Range 2ef17e69..9127daa6 without docs (10 files), by reading only: nothing was built or run. Engine source read at src-orca 4dc0120b, the version 9127daa6 records.
Verdict: **no defect found that this range adds or makes worse. Nothing blocks the merge.**

## Findings
None.

## Suspected, checked, found sound
- **3D view without the accidental redraw** (`Viewport.kt:163`): `colors` has one use, the effect at `:700`. Each effect in `Viewport` that changes what the renderer draws goes through `onGl`, a `PlateView` setter that queues, or the camera, and all of these call `wake()` (`PlateView.kt:364-380`). The fields without a wake (`selectedBounds`, `towerBoxes`, `dragSnap`, `gizmoOnMesh`, `faceArrow`, `cutGeom`) are read by touch handling and the overlay, or change together with a queued one. A colour or theme change still makes a new `ViewColors`.
- **Progress thread** (`orca_jni.cpp:59-175`): it ends before the native call returns, also after an exception, so no report comes late. Lock order is always `m_deliver`, then `m_mutex`. A Cancel from its callback takes only `m_cancel_mutex`, which nothing holds while reporting, and `Print::cancel()` only sets an atomic. A waiting worker report is dropped when a newer one comes from the calling thread, so "Done" is not overwritten. A failed thread attach only loses worker reports.
- **Status texts that were dropped before** (support, Z contouring, each G-code layer): all are at 40-80 %, so they touch neither the "Done" test nor the Slice all wording (`SliceController.kt:23-30`). `engineStuck` depends on time, not on reports (`Store.kt:190-205`).
- **Preview labels** (`Preview.cpp:128-260`): each layer writes only its own range, batches are written in order, the last one is flushed, memory per batch is bounded. The smaller cells still bring touching beads together. Cancel is polled in every worker, and its text reaches Kotlin unchanged (oneTBB 2021.5 rethrows the same exception), so it still counts as a cancel.
- **Notification** (`SliceService.kt`): updates four times a second do not starve the one-second pause, and the end does not wait, so nothing is posted after it.
- **Web pages** (`DeviceScreen.kt:431-505`): each file question gets one answer (new question, cancel, failed launch). The web view leaves the screen with its tab, so its Back handler does not act elsewhere.

## Known behaviour, no fix asked
- A Bambu connection that still holds a web address from an earlier host type now shows the Bambuddy tab with that page. The Printer tab stays the default and the address can now be seen and cleared in the connection dialog.
- If a page adds a history entry by itself each time it loads, Back would stay inside it; the other tabs still work. The Models tab has the same rule. No such page was found or tried.

## Not covered by reading
Slicing time, the look of the labels and the file picker on a real device.

## Older defects
None noted.

## Recommended next step
Merge from the code's side, once the build of 9127daa6 is green and has had its device check: one slice with Cancel during the G-code and during "Writing preview", the layer slider after a slice, and a file picked in the Bambuddy tab.
