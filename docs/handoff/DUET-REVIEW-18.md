# Review 18: Prepare and Preview on phone, tablet and TV (task 18)

Base: the work branch at 220825fd. Line numbers are that base's; paths are under `android/app/src/main/java/app/orcaandroid/ui/`.
User decisions in `docs/design/*.md`, NOTES-b23-ui and SIGNOFF-CHECKLIST were left alone; no feature was removed.

## 1. What was checked, and what was not
- **Nothing ran on a device, an emulator or a TV, and no Gradle build was made** (no Android SDK here). CI has to build it.
- All Kotlin except `MainActivity.kt` compiled on a plain JVM (Android 15 classes, desktop Compose 1.8.2, small stand-ins): 0 errors. All
  unit tests ran that way: 1264 passed, one of them new. It fails when the guide fix is taken out again.
- 28 screens of the owned files were drawn with the app's own code, strings, themes and Roboto (360, 411, 580 and 800 dp wide). A program listed every
  control (name, state, size that really takes the tap), cut text at 100 % and 200 %, in German and with 40 % longer strings, and
  walked the arrow keys from every control of 15 of them. Contrast was computed for the 4 presets, light and dark.
- By reading only: what Material's current slider does with arrow keys (its 1.4 source; the desktop build is older, so the test used a
  stand-in that takes the same keys), TalkBack's speech, and everything about long press, the 3D view and the engine.
- No second reader was available: each finding was checked again from the opposite side. Dropped that way: "Layer height can't be reached by
  D-pad" (a text field only keeps left / right here), "sculpt sizes cut" (a wrong font), "File is under the tool card" (it can be dragged).

## 2. The seven jobs (phone, portrait, level Standard)
| Job | Taps | What gets in the way |
|---|---|---|
| First print from an opened file | 2 + a drag, 1 more for AMS | It slices by itself, the button then says Preview. Print is below the edge of the 132 dp panel: at 411 dp only time, filament, cost and layers show (idea A) |
| Paint supports | 4 + strokes | Paint opens Color painting, supports are the second chip. With Enable support off the paint prints nothing; it is said only after slicing (P2, idea C) |
| Two colours | 5 + a drag and a scroll | + Filament is in the pulled-up panel. A whole object's filament is behind long press, Details…, then below five number blocks (idea D). With one filament, painting does nothing (P1) |
| Cut in two | 3 + a scroll | The Cut button is under the card's fold on a phone, below a five or six line hint (idea E). The two "Place / Flip upper part" rows stay (user) |
| Several plates | 2 for all | Slice all sits behind the small arrow on the button. Deleting several plates: long press only |
| Why a slice failed | 1 to 2 | A failed background slice says nothing until Slice is tapped (SliceController.kt:203). The card names the reason; Fix exists for 4 kinds of message. X clears it for good |
| Look at one layer | 2 drags | No "only this layer"; Layer up / down moves the top end only; no layer number can be typed; a D-pad can't move either end of the range (idea B) |

## 3. Findings, best help for the least change first
C = confirmed, S = suspected. "Wrong" = wrong print or result, the rest are annoyances.

| # | Finding, with steps | File:line | Fixed in |
|---|---|---|---|
| 1 C | **First-run guide is a dead end at the default level.** Empty plate, Start, open the bracket: step 2 says "Tap Push / pull in the bar above", which only Everything shows. At Simple step 1 already names a missing menu. Now: "This needs "Tools to show: Everything" turned on" with Turn it on | prepare/GuideBar.kt:58, FeatureLevel.kt:69 | 1b0d4219 |
| 2 C | **A D-pad can't leave a slider**: Material's takes up and down too. On a TV: Cut, go to the height slider, Down: the height changes, the Cut button is never reached. 17 sliders | prepare/ToolPanel.kt:815 and others | 5d2050e8 |
| 3 C | 15 of them without a name for a screen reader ("36 percent") | the same | 5d2050e8 |
| 4 C | No visible focus on the tool buttons (1.2 to 1.3 : 1). Now a ring, 14 : 1, on the tool that is on 4.5 : 1; not after a mouse click | prepare/PrepareOverlay.kt:916 | 321c8ceb |
| 5 C | Tools in the movable row (Tools on the left: off): Add does nothing by Enter, D-pad or TalkBack | prepare/PrepareOverlay.kt:793 | 53a02df0 |
| 6 C | Buttons inside a focusable row can't be reached by D-pad: a filament's hide, lock and menu while painting, the filament chip's menu, a part's settings and delete | prepare/ToolPanel.kt:643, PreparePanel.kt:401, 631 | f0ecfa20 |
| 7 C | Screen reader: unnamed colour buttons and switches; the active plate "not selected"; paint modes, swatches and hidden line types without a state; new notices not said | OverlayParts.kt:226, PreviewPanel.kt:288, MixDialog.kt:256, Notices.kt:125 | 64a94db9 |
| 8 C | Targets: line types 28 dp, tick rows 33 to 39, switch rows 40, colour dots 36. Now 40 to 48. The Cut and Measure cards get up to 48 dp longer (they scroll), the list of line types 120 dp | OverlayParts.kt:138, PreviewPanel.kt:288, ColorDialog.kt:137 | 6b1cd6e1 |
| 9 C | Contrast under 4.5 (worst of 8 themes): red warnings 3.7, measured length 1.8, move lock letter 2.2, hidden line type 2.0, change on the Slice button 2.4, End of a calibration 2.4. Now 4.5 or more, except hidden line type 3.8 in Prusa Minimal dark | PreparePanel.kt:329, ToolPanel.kt:860, OverlayParts.kt:159, PrepareOverlay.kt:1089 | 56f74f56, befe9841 |
| 10 C | 200 % text: "Flushing volumes" one letter per line, Gap area / Guard plane sliders pushed out of the panel, "0.2" cut to "0." by its unit | PreparePanel.kt:335, 497, ToolPanel.kt:692 | 3b36ce53, 50367bbd |
| 11 C | The 28 x 18 dp scroll arrow took the D-pad focus coming from Slice | PrepareOverlay.kt:1126 | 17aa0a66 |
| P1 C | **Wrong:** with one filament, Paint picks filament 2: strokes turn grey and are ignored in the slice. The desktop blocks the tool there | PrepareOverlay.kt:829, MenuTree.kt:264, PaintShop.kt:77 | reported, idea D |
| P2 C | **Wrong:** painted supports with Enable support off print without supports | ToolPanel.kt:360 | reported, idea C |
| P3 C | Landscape phone: the layer card covers about 150 of 250 dp in Preview, and 4 of the tools show at a time | PreviewOverlay.kt:157 | reported, idea B |
| P4 C | 360 dp phone: the strip reads "Editing: B…" while painting (84 dp for the title) | components/ModeStrip.kt:103 | reported |
| P5 C | A long notice without a Fix link can't be scrolled by D-pad; the light ball and the layer height curve have no key or screen reader way | Notices.kt:128, LightPanel.kt:51 | reported |
| P6 C | Two different red "!" on the 3D view: one brings the messages back, one opens a filament slot | Notices.kt:117, PrepareOverlay.kt:374 | reported |
| P7 S | Experimental edge menu: no tool column, and handle and brush strip take no focus, so a TV has no tools | prepare/EdgePanel.kt:158 | reported |

One-handed reach: Slice, layer sliders and paint dock are at the bottom. Plates, File and Undo are at the top.

## 4. Device steps, one per fix
1. Level Standard, empty plate, Start: the bar offers Turn it on. Tap it, then follow the guide to its end.
2. TV or a keyboard: select, Cut, go to the height slider, Left / Right change it, Down goes on to the ticks and the Cut button.
3. TalkBack on that slider: "Z = 10.00 mm". 4. TV: walk down the tools, the ring shows on each, white on the one that is on.
5. Tools on the left off, Tab to Add, Enter: the menu opens. Hold it with a finger: the row still folds, no menu.
6. TV, wide window, Paint: from a filament go Right to hide, lock and the menu. 7. TalkBack: plate 1 says "selected"; a failed slice is spoken.
8. Preview: tap line types in the legend, no wrong row. 9. Light theme, lock X: black X over a red bar; measure along Y: green dot, black number.
10. Font size 200 %: Prepare panel and support painting, everything readable. 11. TV: from the arrow beside Slice, Down doesn't leave the button.

## 5. Five larger ideas, for the user to decide (no code)

**A. Print always in view in Preview.** Help: high, every print. Change: small, one row moves. Today the default panel shows the summary's first lines and the
buttons come after it. Pin the actions as the panel's first row, with the time and weight on it; the full summary scrolls below.
```
 [ 3D view, layer sliders ]
 ──────────── grip ───────────
  1 h 23 min · 34.5 g    [▶ Print] [Send] [⋮]     <- never scrolls
  Filament 12.35 m   Cost 0.80   Layers 100       <- scrolls
```
Without a printer the first button is "Connect a printer", beside it G-code. Save, share and show G-code go into ⋮ on narrow phones.
Open: does the row also stay when the panel is pulled down to its grip? (Suggested: yes, like Slice on Prepare.)

**B. One layer at a time.** Help: high for checking a print. Change: medium, only the layer card. A switch "Only this layer" ties both ends of the range
together; the range slider then has one thumb, Layer up / down moves the single layer, and a D-pad can do all of it.
A tap on the layer number lets you type one, or a height in mm. In a low window (landscape phone) the card is one line.
```
 Layer [ 57 ] / 210 · 11.40 mm   (●) Only this layer   [v] [^]
 ├──────────────●───────────────────────────────────┤
 landscape:  [v] 57 / 210 [^] ├────●─────────────┤ (●) one
```
Open: keep the choice for the next preview? (Suggested: no, a full print should show first.)

**C. Support painting brings its own support switch.** Help: high, it saves a failed print. Change: small, one row and one Fix link. At the top of the
Support painting options, only while supports are off:
```
 [Color] [Support] [Seam] [Fuzzy]
 ! Supports are off: this paint won't print.   [Turn on]
 (Enforce) (Block) (Erase)
```
Turn on sets Enable support for the process, as the switch in the panel does. The same Fix goes on the slicer's warning. Open: turn on "only where painted"
(manual support type) when it was off? That is what most people want here, but it changes a second setting; the row would have to say so.

**D. A selected object's filament one tap away.** Help: high with two or more filaments. Change: medium. While an object is selected, a row of the plate's
filaments sits above the Slice button; a tap colours the whole object, the last field adds a filament.
```
              ┌─────────────────────────┐
  Benchy      │ (1)●  (2)○  (3)○   [+]  │   ● = this object's
              └─────────────────────────┘        [ Slice ]
```
Color painting uses the same row: with one filament it shows only (1) and "[+] Add a filament to paint with", in place of today's paint that does nothing.
Open: show the row also with one filament on Prepare? (Suggested: no, only in Paint.)

**E. Tool cards on a phone: main button always visible, hint folded.** Help: medium to high (Cut, Layer height, Brim ears). Change: small to medium: the docked card
of Push / pull already has a fixed foot; the floating card gets the same. The hint is one line, a tap on "?" opens the rest.
```
 ┌ Cut ─────────────────────── ? v ┐
 │ Drag the red disc or the slider │
 │ Z [ 10.00 ] mm   tilt 0.0°      │
 │ ├───────────●─────────────────┤ │
 │ [x] Upper  [x] Lower   More v   │   <- the two placing options
 │ ─────────────────────────────── │
 │                        [ Cut ]  │   <- fixed
 └─────────────────────────────────┘
```
Open: may the two placing options go behind "More"? They stay as they are until the user says so.

Next in line: a failed background slice turns the Slice button into "Can't slice: why?"; the View menu's 14 rows in groups; "Undo" for the notice's X.

## 6. Notes for other tasks (not fixed)
- Theme (19): accent-coloured text is under 4.5 on light themes (2.5 to 4.2, titles and text buttons everywhere); Prusa Minimal dark: secondary text 2.9 to 3.8;
  `error` on cards 3.9 to 4.4. A stronger focus tint for all buttons in one place (ripple configuration) would help TV users app-wide.
- The slider trap (finding 2) is also in MoreScreen.kt:398, 408, LayoutPrefs.kt:89, PrintDoctor.kt:182, DesignPanel.kt:406, ScadEditor.kt:579,
  ControlCard.kt:166 and SectionViewPanel.kt:38: `Modifier.sliderNamed(name)` from Scrubber.kt fixes both parts. Their names were not checked.
- Widgets.kt:335 `CollapsibleTitle`: buttons in the title row (tiles / list) can't be reached by D-pad, same cause as finding 6.
- SettingGuards.kt:16: "support enforcers are used but support is not enabled" has no Fix; it could open `enable_support`.
- Strings (19): "Color" and "Colour" are mixed ("Color painting", "Colour each part"); about half of the English strings have no German text; wanted: names for
  the palette's colours, "Hidden" / "Locked" for swatches, "Object" too wide for its paint tab at 200 %, a shorter "Sparse infill density" label.
