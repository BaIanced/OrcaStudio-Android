# Blitz 22: first run of the engine update, r659 against r658, on WSA (2026-12-24)

r658: commit 8b2b1475, engine pin 2aeb1488, CI run 51724569263. r659: commit ae175aa6, engine pin 4dc0120bb, CI run 51727239336. Only the engine test package was used; the release app stayed on r658.

## Engine tests

| Check | Result | Evidence |
|---|---|---|
| Engine tests, r659 engine | PASS, 26 of 26 | The native library in the test app has the same SHA-256 as the one in the r659 APK. No expected value had to change. |

## Comparison

Headless instrumentation test written for this run (a scratch copy of each version's source, same test code), debug app with each CI engine. A fresh process for each slice run. Bambu Lab A1 0.4, "0.20mm Standard @BBL A1", "Bambu PLA Basic @BBL A1". Times are around `engine.slice`; peak memory is `VmHWM` when the slice returns.

Models: small = sphere of 20 mm radius (39,600 faces); large = sphere of 120 mm radius (638,400 faces).

| Measure | r658 | r659 |
|---|---|---|
| Small: slice time, ms | 4533, 2474, 2515 | 2214, 2273, 2232 |
| Small: peak memory, MB | 583, 604, 604 | 618, 615, 618 |
| Small: layers | 200 | 200 |
| Small: filament, g | 11.30 | 11.30 |
| Small: estimated print time, total | 28m 34s | 28m 24s |
| Large: slice time, ms | 51921, 49880, 52174 | 54282, 56987, 55845 |
| Large: peak memory, MB | 1066, 1071, 1064 | 1011, 1049, 1044 |
| Large: layers | 1200 | 1200 |
| Large: filament, g | 1528.17 | 1528.17 |
| Large: estimated print time, total | 20h 41m 38s | 20h 34m 46s |
| Cancel 20 s into the large slice, ms until stopped | 165, 156, 155 | 314, 535, 282 |

- In this run the large model sliced about 8 % slower on r659 (mean 55.7 s against 51.3 s). **Corrected 2026-12-25: not reproduced.** Over 12 and 15 alternated runs r659 is about 6-9 % faster, and the cancel time depends on the step the slice is in, not on the engine (NOTES-b23-perf.md).
- The 4533 ms for r658 was the first run after a fresh install.
- Settings written into the G-code of the large model: one value present in both versions differs, `filament_dev_ams_drying_ams_limitations` (1;0 to 1;0;2). r659 writes 48 more keys and none is gone.

## WSA hung during UI attempts

The comparison was first tried through the app on a hidden display. With the **r658** engine test app, a force-stop left the process as a zombie with a thread in disk sleep in `virtio_gpu` (seen twice), and Android then cancelled further starts of that package. This points at WSA's virtual GPU and not at the engine update. The headless tests were not affected. Two zombie processes remain; a restart of WSA should clear them (not tried).

## Not run

- All UI checks with r659: app start, STL load, Preview, settings pages, saving and reopening a 3MF, opening an r658 3MF.

State after: release app still r658, its files and settings unchanged (checksums of all 8540 files equal before and after), not running; engine test packages, test files, port forward and hidden display removed; the debug package that was already installed was not touched; WSA left running with the two zombie processes.
