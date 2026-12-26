# Blitz 24: WSA checks of r670 (2026-12-25)

r670 = 9127daa6, r666 = the earlier build compared against. Release builds, hidden virtual display only.

## G-code write time, r670 against r666

Model: 140 x 140 x 40 mm slab, 0.08 mm, 40 % gyroid (499 layers). One MCP slice per run, fresh process, builds alternated in run order 1 to 6. Times are from file events in the app's cache. The PC was busy with other work, and its load changed a lot between runs.

| Run | Build | Writing G-code s | Slicing before it s | Post-process s | Preview s | Total s | App CPU s | PC load % |
|---|---|---|---|---|---|---|---|---|
| 1 | r670 | 96.5 | 6.3 | 6.7 | 41.4 | 151.1 | 410 | 86 |
| 2 | r666 | 63.6 | 7.7 | 4.7 | 29.8 | 106.0 | 318 | 64 |
| 3 | r670 | 90.9 | 10.0 | 4.7 | 36.4 | 142.3 | 432 | 81 |
| 4 | r666 | 45.6 | 4.4 | 4.1 | 23.3 | 77.5 | 218 | 30 |
| 5 | r670 | 62.2 | 3.9 | 4.3 | 28.1 | 98.7 | 266 | 63 |
| 6 | r666 | 56.7 | 6.5 | 4.9 | 29.2 | 97.5 | 292 | 61 |

- Plain means: r670 83.2 s, r666 55.3 s. They cannot be used: the mean PC load was 77 % for r670 and 52 % for r666, and the time follows the load.
- At about the same load (61 to 64 %): r670 62.2 s, r666 63.6 and 56.7 s. That difference is within the spread.
- **Verdict: no regression shown, but not proven either.** Only one r670 run is at a comparable load. A repeat on a quiet PC would settle it.

## Checks on r670

| Check | Result | Evidence |
|---|---|---|
| Layer numbers advance in the status | PASS | Notification went from layer 9 to 499 in steps. |
| Cancel during "layer N" | PASS | At layer 20: status gone 0.4 s after the tap. At layer 499: 2.5 s. No error shown. |
| Cancel during "Writing preview" | PASS | Notification gone 0.4 s after the tap, no error, no notification left. The next slice worked. A screenshot about 6 s later still showed the status panel; the recording lags about 5 s, and it was gone in the next one. |
| 3D view redraw: rotate, theme change | PASS | Camera follows a drag; light theme redraws at once. |
| View after a slice ends or is cancelled | PASS | Prepare shows the model after cancel; Preview shows the toolpaths after a slice. |
| Layer slider after a finished slice | PASS | 200-layer slice of the slab (0.2 mm, 15 %): dragging to layer 107 cuts the view. |
| Preview of the 0.08 mm slab | FAIL (limit, not new in r670) | Slice, open Preview: only the empty plate is drawn; times, legend and slider work, no message. `extrusions.bin` is 2,175,326,280 bytes, over the 2 GB a mapping can hold, so `PreviewData.load` returns null (`render/Buffers.kt`, "Null when a file cannot be mapped"). r666 writes a file of the same size; its preview was not looked at. |
| EngineTest, all except e01 | PASS, 25 of 25 | r670 native libraries. |
| EngineTest `e01_calibrations` | **FAIL, intermittent hang** | `slice()` never returned in 2 of 5 runs; see "Slice that never returns". |
| Export `.gcode.3mf`, two plates, two filaments | PASS | "Save sliced plate" per plate. Plate 1: 200 layers, one filament (200.76 g). Plate 2: 50 layers, filaments #FEC600 7.20 g and #2F7FEF 3.50 g, tool changes T0 and T1. MD5 files match. Both files name their G-code `plate_1.gcode` with index 1, also the one from plate 2 (not compared with the desktop). The app has no one-file export of all plates. |
| Close and reopen with a large project (22 objects) | PASS | Home, force-stop, start: 22 objects, no error. |
| Change filament or plate and re-slice while a G-code save runs | NOT RUN | Time box. |
| Queued Moonraker job against a mock host | NOT RUN | Time box. A mock that answers `print_queued` is ready: `D:/build/b24-wsa/mock/mock.py <port>`. |
| Crash dialog, GitHub form filled in | NOT RUN | Time box; opening the link may also start the PC's browser (not checked). |

## Slice that never returns

- Seen twice in five runs of `e01_calibrations` on r670: once in the full run (after `max_volumetric`, at the `vfa` slice, idle for over 4 minutes until killed), once running the test alone (after `pa_line`, at the `pa_tower` slice). The other three runs passed; `vfa` then took 2.3 s.
- Both times: the `orca-engine` thread is inside `OrcaNative.slice`, the process uses 0 % CPU, and the `slice-progress` thread exists. So it waits on something; it is not slow.
- Traces: `D:/build/b24-wsa/e01-hang-trace.txt` and `e01-hang-trace2.txt`. Under the ARM translation layer the native frames have no symbols.
- **Cause not found.** First suspect: `ProgressForwarder` in `android/core/jni/orca_jni.cpp` (448c50ba, new after r666). Not shown: the same test was not repeated on r666 or r659, and the engine or the translation layer are not ruled out.
- The release app sliced about 15 times in this session without hanging.

State after: r670 installed, app data restored from the backup taken before the timing runs (8808 files, identical checksums; backup kept in `D:/build/b33-r670/backup`), LAN reject rules removed, app stopped, test exports removed, hidden display stopped, WSA left running, engine test packages removed. Scripts and raw results: `D:/build/b24-wsa`.

### Follow-up, same day (coordinator)

The same test app with the r670 and the r666 engine; the only native difference is `orca_jni.cpp` (the status thread). Scripts and raw results: `D:/build/b24-hang`.

| Loop of `e01_calibrations` | r670 | r666 |
|---|---|---|
| One install, 12 runs | 12 PASS | not run |
| Fresh install before every run, alternating, 12 rounds | 12 PASS | 9 PASS, 3 hangs |

- One of the three r666 hangs (round 5) spans a sleep of the PC, so count it as 2 of 11.
- **The status thread did not introduce the hang:** r666 does not have it and hangs the same way (0 % CPU, engine and `slic3r_tbb_*` threads all in a futex wait).
- All hangs fell in rounds 1 to 5, while the PC also ran a build or a render. Rounds 6 to 12 on a quiet PC: 14 of 14 PASS. This hints at a timing problem under load; it does not prove one.
- Cause not found. The engine, TBB and the ARM translation layer all stay possible. A loop on a real ARM device would separate the last one from the others.

## Recommended next step (written before the follow-up)

Do not merge r670 to main yet. Loop `e01_calibrations` about ten times on r670 and on r666 (same harness, 35 s per run). If only r670 hangs, review or revert the status thread of 448c50ba. Then repeat the G-code timing on a quiet PC.
