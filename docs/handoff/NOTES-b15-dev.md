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
