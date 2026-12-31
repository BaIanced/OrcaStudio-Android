# Review 23: the leftovers of reviews 12 and 15 (task 23)

Base: `duet/task-22` merged with the work branch at a17e6a70 (task 22 was not taken over yet; one conflict in `DeviceScreen.kt`, both
sides kept). App paths are under `android/app/src/main/java/app/orcaandroid/`, native ones under `android/core/`.

## 1. What was run, and what was not
- **No Gradle or NDK build, no device, no GL driver, no real Compose screen** (no Android SDK here). The changed shader line was only read.
- The app's Kotlin without `ui/MainActivity.kt`, and all unit tests, compiled on a plain JVM: 0 errors (one dialog parameter and the
  tab labels' `autoSize`, which desktop Compose lacks, left out of the copy). All 1470 unit tests pass
  (`HttpHostsTest` left out: its port 8080 is used by other runs here).
- Old against new: with the old constant and the old hatch code put back, the tests of 3 and 4 fail.
- Native: `jni/Preview.cpp` ran on Linux with AddressSanitizer on a small made-up G-code result: line 16,777,217 and the counts of 5 and 6
  come out right.
- There was no second reader. Each finding was read again from the opposite side; fix 8 was changed that way (a new drag ends the wait).

## 2. Findings, one commit each
| # | Severity | Finding, with what the user notices | Status | File | Commit |
|---|---|---|---|---|---|
| 1 | annoyance | A plate the 3D view can't hold (over 22 million triangles, or no graphics memory) lost copies or looked empty, without a word | confirmed (reading; the decision is tested) | render/Buffers.kt, ui/components/Notices.kt | 5fed6194 |
| 2 | annoyance | More than 64 selected copies: only the first 64 were highlighted and followed a drag | confirmed (test of the ranges) | render/SelectedIds.kt, render/Shaders.kt | 66ac1e6e |
| 3 | annoyance | Orthographic view: plates more than 2 m behind or before the one in view were cut off (36 plates of 256 mm: up to 2.5 m) | **real** (test) | render/Camera.kt | 2234f320 |
| 4 | **app hangs** | A no-go area with a wrong huge number: 50,000 hatch lines at 100 m, and over about 70 km an endless loop, as a float no longer grows by 4 mm there | **real** (test, calculation) | render/BedShape.kt | 8c7d3ed1 |
| 5 | annoyance | G-code text beside the preview: over 16.7 million lines the marked line was one or two beside the move | **real** (calculation, test, native run) | jni/Preview.cpp, render/Buffers.kt | 06c75530 |
| 6 | annoyance | Preview's move slider cut the extrusions, while travel lines and markers of the top layer showed whole | confirmed (test, native run) | jni/Preview.cpp, ui/components/Viewport.kt | 254ef208 |
| 7 | cost only | Realistic mode: four passes over all triangles as soon as a clear filament is loaded, used or not | confirmed (reading, test of the filaments found) | render/MeshFacts.kt, render/PlateRenderer.kt | 74b4acd4 |
| 8 | annoyance | Another object selected while a released move is applied: that one jumped by the move, the moved one went back, until the new mesh came | **real** (reading: the offset goes with the selection; the order is tested) | ui/components/HeldChange.kt, Viewport.kt | 49d68b5d |
| 9 | **wrong print** | A pinned setting typed, keyboard open, Slice tapped: sliced with the old value. A tap on a button takes no focus, and the field hands on only then | confirmed (reading, holder tested) | ui/settings/OpenField.kt, ui/SliceController.kt | f05958aa |
| 10 | wrong result | Filament options that leave it to the printer showed "nil", or a switch that was off, and could not be set back | confirmed (reading, test) | ui/settings/FilamentOverride.kt, SettingsEditor.kt | 970643a7 |
| 11 | wrong result | The print doctor did not say which filament it changes; its retraction fix did nothing when the filament has a retraction of its own | confirmed (reading, test) | ui/settings/PrintDoctor.kt | 3cdc0ecd |

Unsaved printer edits after a restart (point 4): fixed by TASK 26 (its commit 9c55d447), left out here.

What the user sees besides:
- 1: a card on Prepare, once; closed, the red "!" stays. The slice has all objects.
- 2: only over 64 separate groups with unselected copies between them are still cut at 64. A whole plate is one group.
- 5, 6: files in the preview folder have two more files beside them (4 bytes a travel or marker). A session saved by an older version shows
  the layer whole, as before.
- 9: counts for Slice, Slice all and Ctrl+R. A typed value that needs the "risky value" question still opens the editor, and the slice runs with
  the old one.
- 10: as on the desktop, a tick for a value of its own; without it the printer's (ironing: the process') value in grey.

### One device step per fix
1. A model of 1 million triangles, 24 copies: a card says that the last copies are missing. Move one: the closed card stays closed.
2. 100 copies, select all, drag: all are highlighted and move. Deselect one in the middle: only that one stays.
3. Orthographic view, 36 plates, look along the diagonal from a low angle: no plate is cut off.
4. Printer settings, excluded area `0x0,1e9x0,1e9x1e9,0x1e9`: the app goes on, few hatch lines.
5. None needed (a G-code of 16.7 million lines).
6. Preview, travels and seams on, one layer, move slider to the middle: travels and seams end at the nozzle's place.
7. Realistic look, a clear filament loaded but not used, MCP `perf`: no "clear filaments" line. Give an object that filament, or paint with it: it is
   clear, and the line is back.
8. Heavy model: drag it, let go and at once tap another one in the list: nothing jumps.
9. Pin layer height, type 0.28, leave the keyboard open, tap Slice: the preview has 0.28 mm layers.
10. Filament settings, overrides, Retraction length: grey with the printer's value; tick it, set 1.2, untick it: the printer's value again.
11. Two filaments, open the second one's settings, then the doctor: it says filament 2. With a retraction of its own, "Stringing" changes that.

## 3. For the user to decide: another preset with unsaved edits
**Desktop** (Tab.cpp:8451, UnsavedChangesDialog.cpp:1160): a dialog lists the changed options, old and new value, each with a tick. Transfer
takes the ticked ones along to the new preset, Save stores them as a user preset first, Discard drops them, Cancel stays.
**App today** (ui/PresetController.kt:127, :506, :513): the edits are gone without a word, and Undo does not bring them back. The mark
on a changed preset is the only sign. The AI tools refuse instead.

- **A: the desktop's dialog.** Complete, but a list with ticks is much for a phone, and it stops everyone who only tries presets.
- **B: a short question**, only when there are edits: "3 settings of 0.20mm Standard are changed", with Take along, Save as..., Discard,
  Cancel. Picking a printer asks once for all three kinds; there Take along means only process and filament options.
- **C: no question, but a line with a way back:** "3 changed settings dropped", with Undo and Take along, for about 10 s. Quick, but easy to miss, and the
  slice may have started again by then.

My pick: **B**. Losing an evening of tuning is worse than one more tap, the question comes only when something would be lost, and the four
answers are the desktop's. The parts are there: the count of changed options, Save as with its name question, and edits as a list that can be put on
another preset. The list of options could come later behind "Show".

## 4. Notes for code
- 3: the perspective view's far plane has the same 2 m in a close-up (`SCENE_MM`), so plates over 2 m away are missing there too. Not
  asked for, hardly seen: they are tiny then.
- `FloatData.load` of the scene mesh does not catch a refused memory mapping, unlike the preview's: suspected crash on 32 bit devices only.
- 6 changes a file format of the preview folder; nothing else reads it.
