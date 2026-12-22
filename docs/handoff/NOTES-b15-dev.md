# Blitz 15 DEV: device checks on r622 (2026-12-22)

Device: SHIELD only, hidden virtual display, TV asleep. Phone screen was on, so no phone input. WSA not used.

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | One-colour import takes the nearest filament (6902d21e) | PASS | Red PLY, slot 4 temporarily red: cube renders red, gcode `; filament: 4` only, `M620 S3A`; kept after restart. Also followed red to slot 2. |
| 2 | Round bed + prime tower (687e8d69) | PASS | 72-point circle r128 as unsaved printer edit, two PLA filaments: slices, no warnings. Prime tower max radius 120.6 mm (X 40.6..71.5, Y 186.5..217.0). Only the machine start gcode's purge line leaves the circle (130.9), expected. |
| 3 | Kill during slice (5148f430) | PASS | `kill -9` as root (not `am kill`) while files/slicing existed. Next start: "Slicing was interrupted. Tap Slice to start again."; the following normal start was silent. Low-memory variant not tested. |
| 4 | Discard question (0755da17) | PASS | VIEW of a project with an unsaved process edit asks; Back keeps the edit. Ctrl+N (injected) with unsaved work asks; Back keeps the object. |
| 5 | Open / Recent / More > recent ask | PARTIAL | Recent (launcher action OPEN_LAST_PROJECT) asks and Back keeps object and edit. Open button and More > recent NOT RUN (no taps or screenshots possible). |
| 6 | Lone Build part's filament survives save/reopen | NOT RUN | design_to_plate needs an on-screen Allow tap. e34e3b6e ("keep a lone part's filament on save") is newer than the r622 device pass and was not checked. |

Side notes:
- While the Ctrl+N confirm is open, an incoming VIEW import still goes through behind it, and app_state does not list that dialog.
- Importing red + yellow with slot 4 = PETG and slot 1 = PLA correctly refuses to slice (mixed temperature).
- The second imported file opened on a new plate (plate 2), not beside the first.

Cleanup: slot 2 and 4 colours restored, printer edit reset, test files and the test Recent removed, session left empty, app stopped, virtual display and port forward removed.

## Recommended next step

Build and install a build containing e34e3b6e, then on the phone (screen off, hidden display) tap through check 6 and Open / More > recent.

## Wave 3 (r623)

SHIELD, hidden virtual display, MCP and `input -d`. TV asleep: no screenshots or UI dump.

| Check | Result | Evidence |
|---|---|---|
| 1 By-object + per-object skirt, 3 tall + 3 short (A1, clearance radius 73) | PASS | Skirt loops 3 and 0: centre gap 73 mm, slice "No warnings". Third copy of each on further plates (expected). No "too close". |
| 1 Skirt height 25 (above nozzle) / short only | PASS | Gap 78 mm / 6.83 mm, no warnings. |
| 1 Short duplicated beside a fixed tall one | PASS | No "too close"; only the print-order warning ("printed later than its place in the object list"). |
| 2 Lone part on filament 3, save and reopen | PASS | App-saved session.3mf opened in an empty session: G-code "; filament: 3". |
| 2 Parts on 1 and 3, first deleted | PASS | "; filament: 3". |
| 2 Part + modifier, open, save, reopen | PASS | Hand-written 3MF (object 3, modifier 2): "; filament: 2,3" before and after restart. |
| 2 Note: third-party 3MF with the filament only on the lone part (none on the object) | opens on filament 1 | Upstream loader: bbs_3mf.cpp:2403-2408 sets object extruder 1 and erases the part's. Desktop code path is the same; app-saved files are not affected. |
| 3 New project drops unsaved edits | NOT RUN | The MCP confirm never accepted a hidden-display tap (many positions inside dialog frame [84,546][635,734], repeated after an app restart). No other route without a tap. |
| 3 Preset or filament pick alone makes New project ask | NOT RUN | UI only (menu or Ctrl+N): no button positions, no key combination on Android 11. |
| 4 Scale to mm offer | PASS (offer only) | 0.02 cube: "Very small model. Saved in metres?"; 0.8 cube: "... inches?"; 20 mm cube: no message. |
| 4 Scaling and one-Undo revert | NOT RUN | Message-bar button position unknown; not guessed (Print is on the same screen). |
| 5 GLB with stray trailing bytes | PASS | Opens, 12 triangles, 20 mm. |
| 5 FBX past the inflate cap | PASS | "This model is too large to open.", nothing added. |
| 6 Second project open during the filament question | PASS | Still one question; after Back the first project loaded (12 triangles, not the second's 24), no second question. |
| 7 Open button, More > recent | NOT RUN | No button positions (no UI dump or screenshot). |

Cleanup: design draft restored, session empty, b15 files and recents entries removed, settings edits reset (slot colours unchanged), app stopped, virtual display and forward removed.

## Wave 4 (r624)

versionCode 624 confirmed. Files sent as VIEW intents to the hidden display; questions answered with BACK or key events.

| # | Check | Result | Evidence |
|---|---|---|---|
| 1 | Model during filament question | PASS | app_state "filament choice", 0 objects while up; after BACK: b15_base + b15_a, once each |
| 2 | Second project during filament question | PASS | waited; after the answer "project-or-import question" with 1 object; BACK cancelled it |
| 3 | Model during discard question, Cancel | PASS | "discard-changes question (Open…)", 0 objects; after BACK only b15_a, once |
| 3 | Model during discard question, Discard | PASS | keys TAB, DPAD_RIGHT, ENTER; then "filament choice" with model still waiting; after BACK b15_base + b15_a, once each |
| 4 | New project / Ctrl+N | NOT RUN | needs a tap or a key combination (no `input keycombination` on Android 11) |
| 5 | Two models in order, then normal import | PASS | plates 1-3: b15_base, b15_a, b15_b; later import added object 4; no app entry in the crash log |

Taps on the discard dialog did not register on this display (six positions); key events did.

## Wave 5 (r624, keys)

Hidden virtual display, key events only (touch and mouse injection do nothing on it).

1. PASS: New project with an unsaved model asks, the question names New project; Cancel keeps all, Discard empties.
2. PASS (both answers): a model sent by VIEW during the question waits, then loads exactly once.
3. PASS: New project asks for an unsaved setting edit; Discard drops it (0 unsaved edits).
4. PASS: clean project does not ask; another print preset or filament alone does ask (preset picked via MCP, not the picker UI). Originals restored.
5. NOT RUN: "Scale to mm" (message bar action) not reachable by keyboard/D-pad with the routes tried.
6. PASS: File > Open... (own project picked in the system picker) and More > Recent files both ask ("Open..." question) with unsaved changes; Cancel keeps the plate.

Also: from the Plate type field, DPAD_DOWN alone does not move focus on; LEFT/RIGHT/DOWN combinations reached the bottom bar.
