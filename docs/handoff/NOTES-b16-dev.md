# Blitz 16 DEV

## Blitz 16 (r626, keys and MCP)

TV box, hidden virtual display, key events and MCP only. TV asleep. Screenshots work from the scrcpy recording (flush it with a few MCP `view_set` calls); accessibility dumps do not (no windows while the display is off).

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | "Scale to mm" by keys | FAIL on the first Tab, PASS once focus is in the UI | Fresh import, nothing focused: Tab switched Prepare to Preview (MainActivity.kt:284), action not focused, Enter did nothing. With one DPAD_DOWN first: Tab kept Prepare, bar still up after 16 s, Enter scaled 0.5 to 12.7 mm (inches), one MCP undo gave 0.5 mm back. |
| 2 | Model during MCP new_project dialog | PASS | Allow, Deny, 60 s timeout: the file waited, then loaded once. "Unsaved setting changes are dropped too." only with a setting edit. |
| 3 | Mixed slot + sublayer on, new project | PASS | Mixed slot injected through the saved filament list; switch stayed an edit of 1, wall_loops edit dropped. |
| 4 | By object + raft 5, P1S 0.4, 4 boxes 20x20x33.5 | PASS | Height to rod 34. Raft 5: three on plate 1 in separate rows (Y 40, 128, 216), one on plate 2, slice no warnings. Raft 0: two boxes share a row (Y 84), no warnings. |
| 5 | Round bed + prime tower | PASS (substitute bed) | FLSun QQ-S Pro not installed: P1S with a 72-point circle r128 as unsaved edit, 2 filaments. Tower asked at (215,200) was moved to (197,185), inside the circle; slice no warnings. Width 250 with rectangle wall: auto placement returned in about 1 s (250 x 7.9 mm), slice refused with "Prime tower is partially outside the printable area"; no crash. |
| 6 | Plate type + DPAD_DOWN | reproduced | See below. |

No app crash in the crash log after the checks.

Focus trace (screenshots, A1 panel at rest height):
- First DPAD_DOWN focuses the Slice button, then the printer's Edit pencil. Further DPAD_DOWN on the pencil does nothing.
- DPAD_LEFT from the pencil lands on Plate type.
- DPAD_DOWN from Plate type: focus goes to the bottom bar's "Prepare" item (already the selected tab, so it looks as if nothing moved); more DPAD_DOWN stays there.
- In one other run, with the Filaments header more visible, DOWN did go on to the header and the slots.
- Likely cause (inferred, not proven): the panel is a `verticalScroll` column (`ui/prepare/PreparePanel.kt:151`, field at :200); the next row is clipped under the bottom bar, so the 2D focus search picks the nav item instead of scrolling.

Check 1 cause: `ui/AppScaffold.kt:160` handles Tab in `onPreviewKeyEvent`, which only sees keys while something inside Compose has focus. With no focus the Activity gets Tab and switches tabs (`ui/MainActivity.kt:284`).

Side note: VIEW intents now open only content:// URIs (`ui/MainActivity.kt:158`); test files need `--grant-read-uri-permission` from the adb shell user, not su.

Cleanup: app_settings.xml and session restored from a backup (byte-compared, printer, presets, filaments, no unsaved edits, empty plate), test files and media entries removed, app stopped, virtual display and port forwards removed. No presets added or deleted, nothing printed.

## Recommended next step

Fix the Tab case where nothing has focus (let `MainActivity.viewKey` hand the first Tab to the message action), then make DPAD_DOWN in the Prepare panel scroll to the next row; recheck both on the TV box.

## FOC fix (3cbf20be), to recheck on a device

Clipping as the cause of the Plate type bug is not confirmed: the Compose 1.12.1 sources measure rows unclipped. If DOWN still scrolls to the end and jumps to the tab bar, the 2D search fails for another reason.
Same scroll pattern, not changed or checked: PreviewPanel.kt:105, DeviceScreen.kt:222/280/286/351, ScadEditor.kt:500/659, ShapeBuilder.kt:185, ToolPanel.kt:193, PaintShop.kt:74, PrepareOverlay.kt:217, MenuLevel.kt:237, ToolCard.kt:80.

## Recheck (r627)

TV box, versionCode 627, same method. Paths under `android/app/src/main/java/app/orcaandroid/`.

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | First Tab on a fresh import | PASS | Stayed on Prepare, bar still up after 15 s, Enter scaled 0.5 to 12.7 mm, one undo gave 0.5 mm back. |
| 1 | Second Tab | FAIL | Switched Prepare to Preview; "Scale to mm" kept focus, so the bar stayed (more than 12 s). Likely: nothing follows the bar for Compose to focus, so the Activity takes Tab (`ui/MainActivity.kt:288`). |
| 1 | Tab with no message; 3D view keys after the bar closes | PASS | Prepare / Preview / Prepare. After Enter closed the bar, I zoomed (968 to 842 mm) and A arranged. |
| 2 | DPAD_DOWN order, scrolling | FAIL | Edit pencil, Plate type, Filaments header, slot 1, slot 3, Mix, Sync from printer, then Process field, Sparse infill density, and stuck there. |
| 2 | Number field | FAIL (focus trap) | Sparse infill density: DOWN, UP, LEFT, RIGHT all stay; only Tab leaves. |
| 2 | Skipped rows | FAIL | From the Edit pencil DOWN skips "Choose printers" to Plate type. From Sync filaments DOWN skips the prime tower's "Set position" (`ui/prepare/PreparePanel.kt:530`) to the Process field. |
| 2 | Past the number field (Tab), then DOWN | PASS | Enable support, Brim, Pin settings here, and only then the tab bar. |
| 2 | DPAD_UP back to the top | FAIL | Stopped at the same number field. The part above it was NOT RUN. |
| 2 | Picker (Plate type) | PASS | Opens on Cancel, UP / DOWN move through the options, Back closes, value unchanged. |
| 2 | Slider | NOT RUN | None shown in the panel (the overhang angle slider needs the overhang view on). |
| 3 | Crash log | PASS | No app crash. |

Likely causes (inferred from source and screenshots, not proven):
- Trap: the text field moves focus itself, `onExit` cancels and calls `seek` (`ui/components/ScrollFocus.kt:77-83`). Inside `seek`, `moveFocus` (:57) hits the same cancel and probably returns true, so `moveOrScroll` (:36) stops without scrolling.
- Skipped rows: `moveFocus` succeeds (:71) with a row further on that lines up horizontally, so the narrow left or right aligned row in between is passed over.

Restored: app_settings.xml and session (byte-compared), no unsaved edits, empty plate; test file removed, app stopped, display and forward removed.

Next step: fix the number field trap first (it blocks D-pad use of the lower panel in both directions), then the second Tab.

## Recheck (r628)

TV box, versionCode 628. Keys sent two ways: `input keyevent` (virtual keyboard) and injected with a real D-pad device's id and D-pad source, to the hidden display only. No physical remote or keyboard was pressed.

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | Second Tab | PASS | Stayed on Prepare; I zoomed (968 to 842 mm); bar gone about 9 s after the second Tab. |
| 1 | First Tab + Enter; Tab with no message | PASS | Scaled 0.5 to 12.7 mm, one undo back. Tab toggled Prepare / Preview / Prepare. |
| 2 | Sparse infill density, DOWN and UP | FAIL (still a trap, both key sources) | DOWN from Process lands on it and stays; UP from Enable support lands on it and stays. The cursor moves inside the field, only Tab leaves. |
| 2 | DOWN order | to the field | Edit pencil, Plate type, Filaments header, slot 1, slot 3, Mix, Sync from printer, Process, Sparse infill density. After Tab: Wall loops, then Enable support, Brim, Pin settings here, tab bar. |
| 2 | UP order | from both sides of the field | From the end: Pin settings, Brim, Enable support, Sparse infill density (stuck). From Process: Set position, Flushing volumes, slot 3, slot 1, Filaments header, Plate type, Printer field (top). |
| 2 | Narrow rows | PASS | "Choose printers" reached by Tab from the pencil; "Set position" by UP from Process. No full-width row skipped. |
| 3 | Object details page | NOT RUN | No key or MCP route to "Details..." found in the time. |
| 4 | Crash log | PASS | No app crash. |

Likely cause of the trap (inferred): the field handles UP / DOWN as cursor keys and consumes them, so neither `onKeyEvent` nor `onExit` in `ui/components/ScrollFocus.kt` runs. The `held` flag from 50560bb1 is on a path these keys do not reach. A fix probably has to take UP / DOWN before the field does (`onPreviewKeyEvent`, on the field or on the column for single-line fields).

Restored: app_settings.xml and session (byte-compared), no unsaved edits, empty plate; test file removed, app stopped, display and forward removed.

## Recheck (r629)

TV box, versionCode 629, hidden display, `input keyevent`.

**The number field "trap" in the r627 and r628 sections was a test artefact, and the causes inferred there were wrong.** A focused field opens the TV's on-screen keyboard. That keyboard sits on the main display (asleep, so it was never in the captures) and takes the D-pad keys; Tab and digits pass through. Checked with `dumpsys input_method` (`mInputShown=true`). Sending Back closes the keyboard, the field keeps focus, and the D-pad reaches the app.

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | Prepare panel both ways, keyboard closed | PASS | DOWN: Sparse infill density, Enable support, Brim, Pin settings here, tab bar. UP: Pin, Brim, Enable support, Sparse infill density, Process, Set position. No trap; tab bar only after the last row. Rows above the field are as in the r628 UP list. |
| 1 | Keyboard open | expected | UP / DOWN / LEFT / RIGHT do nothing in the field until Back. |
| 2 | LEFT / RIGHT, typing, DOWN commits | PASS | Cursor edits gave 20 from 15 (only possible if LEFT and RIGHT moved it); DOWN left the field and MCP showed 20%. Reset. |
| 3 | Next row out of view | PASS (partly hidden rows) | DOWN scrolled to Enable support, UP to the Process row. A row fully out of view was not set up. |
| 4 | Flushing volumes dialog | PASS | DOWN moves row by row, then Auto-calculate, then Cancel; UP goes back. The keyboard reopens on each field, so Back is needed each time. Apply not focused, not pressed. |
| 4 | Prime tower X / Y fields | NOT RUN | |
| 5 | Crash log | PASS | No app crash. |

For a TV remote user this means Back once per number field before the D-pad moves on. Whether that is acceptable is a product choice (for example, open the keyboard only on OK).

Restored: app_settings.xml and session (byte-compared), no unsaved edits, empty plate; app stopped, display and forward removed.

## Recheck (r631, 544ebbfc): keyboard only on OK

Hidden portrait display on the TV box, Sparse infill density field, `mInputShown` from `dumpsys input_method`.

| Check | Result |
|---|---|
| D-pad focus leaves the keyboard closed; UP / DOWN pass the field without Back | PASS |
| OK opens it, Back closes it, OK opens it again | PASS |
| Digits typed on a hardware keyboard with it closed; DOWN keeps the edit (settings page: 1 modified) | PASS |
| Done on the on-screen keyboard commits and closes it | NOT CHECKED |
| Crash log | PASS |

Done: with the TV's main display asleep the on-screen keyboard shows but its keys do nothing, and Enter does not close it. The settings search field, which this change does not touch, behaves the same, so it is the test setup. Needs the TV screen on.

Restored: shared_prefs and session (compared); app stopped, display and forward removed.
