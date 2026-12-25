# Blitz 23: UI checks of the engine update build r659 on WSA (2026-12-25)

r659: commit ae175aa6, CI run 51727239336. Release app updated in place from r658 on WSA, hidden display. All seven checks pass.

| Check | Result | Evidence |
|---|---|---|
| 1. App starts, version r659, no native error | PASS | More shows 0.2.0-r659; no fatal signal or exception in logcat, no crash entry in dropbox, no new tombstone |
| 2. Load an STL | PASS | Sphere (9,440 faces) and T shape load and show in the 3D view. Add > Import centres them; see problem 1 for File > Open |
| 3. Slice, Preview, layer slider | PASS | 23 min 59 s, 5.7 g, 187 layers; dragging the slider goes to layer 121, 19.40 mm |
| 4. Print, filament, printer settings, search | PASS | Every category of the three pages read from layout dumps (Advanced mode); new labels present (surface expansion, side scrape, idle travel cooling, overhang metadata); search for "expansion" lists the new rows with values. See problem 2 |
| 5. Save as 3MF and reopen | PASS | Two plates; positions, rotation, scale and process preset equal after reopening |
| 6. Open a 3MF saved by r658 | PASS | No error, same objects, positions and preset; both plates slice. r658 against r659: 2.062 / 2.064 g, 4.763 / 4.764 g, both 150 layers |
| 7. Model with supports | PASS | T shape: 21 min 40 s, 2.77 g, support 0.67 g and interface; tree supports visible in Preview |

## Problems found (neither looks new in r659)

1. File > Open of a plain STL into an empty project puts it at the plate corner (centre 0, 0), mostly off the plate. r658 does the same (checked with the same file).
2. Some rows show the raw key as their label: `prime_tower_flat_ironing` (process, Others), the `filament_dev_*` drying keys (filament, Others), `support_cooling_filter`, `support_object_skip_flush`, `nozzle_flush_dataset`, `enable_pre_heating`, `hotend_heating_rate`, `hotend_cooling_rate` (printer, Others), and `fan_speedup_time` inside one printer label. The keys without a label have none in either engine pin; r658's screens were not inspected.

## Not tested

Printing or sending to a printer, the Device and Models tabs, sign-in, several filaments, saving or deleting presets, G-code export. Search was tried on the process page only. Settings that only appear under certain options were not forced to show (for example the range spiral and wave bridge rows).

## WSA

A restart of WSA cleared the zombie processes. No hang or zombie with r659, including after the final force-stop.

For the next run: the app's display comes up rotated, so use `WSA_GEO=1280x1280/160`; `mcpao.sh` fails when `MSYS_NO_PATHCONV=1` is exported around it; `vdgrab.sh` can return an old frame while the screen is static, so prefer layout dumps.

## Earlier phone attempt

No checks ran (the phone came into use). Still useful there: the data backup made on the phone was deleted again; with the shared target on WSA, give `mcpao.sh` `MCP_DEV=<phone serial>` and its own `MCP_PORT`; MCP `new_project` waits for Allow in the app; charge the phone first (it was at 19 %).

## State left

- WSA: r659 installed, app force-stopped, hidden display stopped, test files and port forward removed, WSA running.
- Session (plate) and app settings restored from the r658 backup, checksums equal.
- Differences left by the update and first start: bundled system profiles re-extracted (`files/data/system`, 413 changed, 101 added), the resources version in `orca.xml` now 659, one resources info file, Android's profile files and a plugin sync log.
- The r658 data backup is on the PC, outside the repo (holds app secrets).

## Follow-up (2026-12-25)

Both problems are fixed in code, unit tests pass, not yet checked on a device:
- Problem 1 (992de9cd): File > Open project of a file without project settings opens like an import.
- Problem 2 (a1146ccb): options without a desktop name or place show only in Expert settings (or when changed); a row's label stands in for an empty one.

To check on r662 (engine update + fixes): "Writing preview" on a large slice, Open project with a plain STL into an empty and a filled project, a 3MF project still opens, no raw keys outside Expert settings.

## r662 device check (2026-12-25, WSA, updated in place from r659): 6 of 6 PASS

| Check | Result |
|---|---|
| Start, version | PASS, no crash or tombstone |
| Open project: plain STL, empty project | PASS, centred at [128, 128] |
| Same, filled project | PASS, no discard question, new object on plate 2 |
| Open project: 3MF | PASS, discard question; Cancel keeps, Discard replaces scene and preset |
| Raw keys | PASS, 15 raw keys gone outside Expert settings, back with Expert on; label "Fan speed-up time" |
| "Writing preview" | PASS on a 140 x 140 x 40 slab (0.08 mm, 40 % gyroid, 499 layers): panel, moving bar, Cancel, notification also with the app in the background |

- "Writing preview" lasted about 5.5 minutes on that slab.
- Before it, the status stayed at "Generating G-code: layer 1, 80 %" for at least 28 s (cause not checked, r659 not compared).
- Not tested: the background ring of the auto slice while writing; Expert on beyond the three "Others" pages and printer "Basic information".

## r663: faster "Writing preview" (2026-12-25, WSA, 51358c79 against r662, same slab)

| | r662 | r663 |
|---|---|---|
| Writing preview | 270 s | 31 s (34 s in a second run) |
| Busy cores meanwhile | 1.3 | 3.6 |
| Status at "layer 1, 80 %" before it | 45 s, 1.65 cores | 57 s, 1.70 cores |
| Peak app memory | 5.10 GB | 5.06 GB |

- PC load at the start differed (43 % and 93 %), so the ratio is rough.
- EngineTest 26 of 26, no crash; preview, layer slider and gyroid look right at 50 % scale.
- `markers.bin` and `travels.bin` are identical. `extrusions.bin` differs in the depth label of 91 of 36.3 M beads (first and top layers, same pattern in each). Traced on the first one (record 5572): the old code counted a bead on the same straight line, 0.5 mm away, as crossing (float noise in `side()` when all four are 0); the new box check in `label_layer` skips it. Its real neighbours have labels 3, 0 and 1, so the new label 2 is right. No fix needed.
- The full slab cannot be shown on any build: `extrusions.bin` is over the 2 GB limit of one file mapping (`Buffers.kt`, message `preview_not_loaded`).
- The 80 % status probably covers the G-code export (not traced).
