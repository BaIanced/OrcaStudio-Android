# Blitz 22 WSA: engine tests, smoke script, UI checks, r654 (2026-12-24)

Hidden virtual display only. Release build r654 (CI run 51480725191); engine tests against its engine (commit bb642c13).

## Engine tests

Full run: 24 PASS, 1 FAIL (`c05_multiSelectionBatchOps`). `f03_cancelSlicing` passed.

c05 has two causes:
1. Test out of date (fixed, d0994ab4): it expected no filament entry on untouched objects, new objects carry filament 1 (`Model::add_object`, upstream).
2. App bug (open), seen once the rerun of the fixed test reached `slice()`: "Prime tower is too close to an exclusion area, and collisions will be caused." on the test's printer profile, which has a `bed_exclude_area`. Likely cause, read from the code: the tower placement in `android/core/jni/OrcaScene.cpp:305-345` (`on_bed`, `clashes`) avoids objects and the bed outline but not `bed_exclude_area`; only `arrange_plate` uses that option. c05 stays FAIL until this is fixed.

## Smoke script

`smoke.sh` step 8 fixed (100bdbe7): it answers the "Quit?" dialog, or sends two Backs in one call. All 8 steps PASS with "Press Back twice" on (140 s) and off (121 s); `plate_undo` is step 6 and passed. Slice: 100 layers, 3.702 g.

## UI checks

| Check | Result | Evidence |
|---|---|---|
| Damaged session notice | PASS | `session.3mf` cut to 2000 bytes: "The last session could not be opened. It was kept." with "Try again" and "Discard"; pair moved to `session.bad.*`. |
| "Try again" | PASS | Still damaged: notice back, file kept. Good file put in place of the bad one: 1 object restored, `session.bad.*` gone. "Discard" not tried. |
| Share G-code twice | PASS | Android share sheet on the hidden display both times, closed without a choice; same process, copy complete, no crash. |
| Save G-code twice | PASS, one naming bug | Two complete files of equal size. The second is named `x.gcode (1)`, so the extension is lost. Likely cause: MIME `text/x.gcode` in `ui/preview/PreviewPanel.kt:167`. |
| `SEND_MULTIPLE`, two STLs | PASS | Sent from the Android Files app through the share sheet: both loaded, each on a new plate. |
| Activity recreated (in place of "Don't keep activities") | PASS | Display density changed and reset: two relaunches in the same process, 3 plates, 3 objects and selection kept. |
| OpenSCAD code field typing | PASS | Typed text arrives exactly; a syntax error names the line and offers "Go to line". |
| Code design "Update on plate" | PASS | 12 mm cube changed to 18 mm, still one object. |
| Measure ring to ring | PASS | Two taps on a tube: "Circle 40.00 mm to Circle 20.00 mm, 0.00 mm, centre to centre". |
| close() flush dialog | NOT RUN | Needs a shape design with a slow render. |
| Home during an update | NOT RUN | No newer release to update to, and the hidden display has no home screen. |

## State after

App files and settings restored, checksums of all files in `files/` and `shared_prefs/` equal to the copy taken before. App stopped, hidden display and port forward removed, test files removed, no crash logged. r654 stays installed; WSA left running. Not restored: the app's cache (G-code, previews).
