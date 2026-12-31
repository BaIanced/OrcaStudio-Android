# Review 27: prototypes of the ideas A to E of review 18 (task 27)

Branch `duet/task-27`, on the work branch at b42a2c0b. **Not for the work branch**: the user has not decided on any idea.
Each idea is one commit that applies and compiles on that base without the others; D also needs the fix before it. Try all five together by building the branch.

| Idea | Commit | Take it alone |
|---|---|---|
| A Print in view | 409e30e0 | yes |
| C supports are off | 0c5c8e78 | yes |
| B only this layer | 50a9c862 | yes |
| (fix) parts follow the object's filament | 35da2add | yes, and worth taking without D |
| D filament row | b015f4c7 | with the fix |
| E fixed main button | ac2ee949 | yes |

## 1. What was compiled and run, and what was not
- All Kotlin except `MainActivity.kt` on a plain JVM: 0 errors; all 1604 unit tests pass (11 new: what fits in the bar and in the layer card, typed layers and
  heights, single layer steps, whose setting turns supports off, an object's filaments, when the row shows, when a footer fits).
- The changed screens were drawn with the app's own code at 300 to 900 dp, 100, 130 and 200 % text, English and German, light and dark, and walked with arrow keys.
- The fix ran in the app's engine on a desktop Linux, old and new side by side.
- **Not done:** no NDK or Gradle build, no phone, tablet or TV. `MainActivity.kt` (two lines for B) was only read. The desktop's Material slider ignores left and
  right, so changing a layer that way on a TV is untested; the Layer up / down buttons were tested.

## 2. The ideas

**A. Print in view.** 1. Time, weight, Print and Send sit in a bar at the top of the Preview panel that never scrolls. 2. Without a printer: "Connect printer" and G-code.
3. Save, share and show G-code, and what was in ⋮, are in the bar's ⋮; while a file is sent, the bar shows progress and Cancel.
```
  1 h 23 min    [> Print] [Send] [⋮]      360 dp; one line from about 411 dp
  34.5 g                                  200 % text: the weight goes first, then the time (then the summary shows it)
  Filament ... Cost ... Layers ...        <- scrolls
```
*Space:* 56 dp, always. The two button rows (about 100 dp) and the big time leave the scrolling part, so the panel shows more, not less. It is all that stays with the
panel at its smallest. *Costs:* Share and Show G-code need one tap more. German "Drucker verbinden" is cut at 200 % on 360 dp.

**C. Supports are off.** 1. Support painting says "Supports are off: no effect" with "Turn it on", only while that is so. 2. It sets Enable support in the process, or in the
object if that one has its own value; no second setting. 3. The slicer's warning about unused enforcers gets the same button in place of "Fix".
```
 [Color] [Support] [Seam] [Fuzzy]
 Supports are off: no effect   [Turn it on]
 (Enforce) (Block) (Erase)
```
*Space:* one row of 40 dp until supports are on, then none; two rows in German or in a side panel.

**B. Only this layer.** 1. A switch ties both ends together: one thumb, and Layer up / down moves the single layer. 2. A tap on the layer number takes a layer (57) or a height
(11.4, 3 mm). 3. Under 340 dp of view height the card is one row.
```
 Layer 57 / 210   (Only this layer)  [v] [^]     360 dp and large text: [1] in place of the words
 11.40 mm
 ├─────────●──────────────────────────────┤
 landscape:  [1] [v] 57 / 210 [^] ├──●─────┤
```
*Space:* portrait and tablet: none (about 148 dp as before). Landscape phone: about 56 dp in place of 148. *Costs:* in landscape the slider for the moves in a layer
shows only with "Only this layer" on, and the height in mm is not shown there or at 200 % text. The choice is not kept for the next preview.

**D. Filament row.** 1. With an object selected, no tool open and two or more filaments, the filaments sit above the Slice button, the object's ringed. 2. A tap prints the whole object
(or all selected) in that one, [+] adds one. 3. Color painting with one filament shows (1) and "Add a filament to paint with" in place of the sentence and "Filament".
```
              ( (1) 2 3 + )      numbers on the filaments' colours; more than five scroll
                    [ Slice ]
```
*Space:* 48 dp over the 3D view while something is selected; beside Slice where the view is wide enough. Not shown for a single selected part. D-pad: tools, row, Slice.
*Costs:* painted areas keep their colour. Without the fix the tap does nothing on an object whose parts have a filament of their own.

**E. Fixed main button.** 1. Cut, Layer height and Brim ears have Cut / Adaptive / Place on corners in a footer that doesn't scroll. 2. The hint is one line, "?" opens the rest.
3. The placing options stay where they were.
```
 | Cut                    (?)  v |
 | Drag the red disc up or do... |
 | ├──────────●───────────────┤  |   <- scrolls
 | ------------------------------|
 |                       [ Cut ] |   <- fixed
```
*Space:* the card is no taller; the footer takes 56 dp of its options, the folded hint gives back 50 to 80 dp in Cut. *Costs:* on a phone the options left in sight are
few. Where they would shrink under 72 dp (120 dp for the layer height graph; more with large text) the button scrolls with them as before: Layer height with
less than about 550 dp of view, everything beside a side panel in landscape, and 200 % text on most phones.

## 3. The fix (35da2add)
Set the filament of an object whose parts have their own (after Assemble, or from a project): the app changed only the object, so nothing changed on the plate or
in the print. The desktop clears the parts' own (GUI_ObjectList.cpp:7276); now the app does too, in one undo step. Modifiers keep theirs, as there.

## 4. To check on a device
1. A: panel pulled down to its grip: the bar is whole. Send to a printer: progress, Cancel, then the message under the bar. Share twice from ⋮.
2. C: Support painting with supports off, Turn it on **while painting**: the tool stays open and the paint stays. Then slice.
3. B: TV: left / right on the single thumb. Landscape phone: the card doesn't cover the print. Another plate: everything shows again.
4. D: row against a moved Slice button and the View menu; tap while a slice runs in the background.
5. E: Cut on a phone: open "?", fold, drag the card.

## 5. Decisions for the user
Which of A, B, C, D, E to take. My order by use against cost: A, C, D, B, E.
