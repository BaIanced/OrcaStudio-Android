# Blitz 22: WSA checks of r658 (2026-12-24)

Release build r658 (commit 8b2b1475, CI run 51724569263), installed as an update, data kept. Hidden virtual display only.

## Engine tests and smoke script

| Check | Result | Evidence |
|---|---|---|
| Engine tests, r658 engine | PASS, 26 of 26 | Includes `c05_multiSelectionBatchOps` and `f04_brimEars`. The native library in the test app has the same SHA-256 as the one in the r658 APK. |
| Smoke script, r658 | PASS, 8/8 | 100 layers, 3.702 g, 127 s. No earlier expected file existed, so this run recorded it; the figures equal the r655 run. |

## Split with brim ears

Steps: two 20 mm cubes side by side, "Place on corners" on one (4 ears), select both, Assemble, Split, "To objects".

| Check | Result | Evidence |
|---|---|---|
| Ears on the assembly | PASS | Still on the same cube. |
| Ears after the split | PASS | The cube that had ears shows them and "Remove all" is enabled; on the other cube "Remove all" is disabled. |
| Brim type after the split | PASS | Saved session: `brim_type` painted on the piece with 4 ears, no `brim_type` on the other. |
| Slice | PASS | 100 layers, 7.372 g, brim 0.034 g, no warnings. |
| Preview, first layers | PASS | Four ear discs on the piece with ears, no brim on the other. |
| One plain cube with ears, not split | PASS | Slices with no warnings, brim 0.034 g, four ear discs in the preview. |

## Harness

- `engine_test.sh` fails at the install step if the shell has `MSYS_NO_PATHCONV` set, even to an empty value (tester's mistake). It was run again with the variable unset and `SKIP_BUILD=1`.
- With the default 720x1280 display the "Place on corners" button was outside the recorded frame, so the brim checks ran on a 1280x720 display.

## Not run

- "To parts", undo and redo of the split, and saving and reopening the split project.

State after: r658 installed; the app's files and settings restored from the copy taken before (checksums of all 8540 files equal), not started again; app stopped, engine test packages removed, hidden display, port forward and test files removed; WSA left running. Not restored: the app's cache (G-code, previews).
