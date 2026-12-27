# b25-octo: OctoPrint against a real server (2026-12-27)

OctoPrint 2.0.3 from PyPI with the bundled Virtual Printer. Repeat: `android/scripts/hosttest/octoprint.sh`, source its env.sh, run `OctoPrintLiveTest` with `--rerun` (the LIVE lines are in the test's XML).

## Checks
| Check | Result |
|---|---|
| Connection test | PASS |
| Wrong address (web path 404, closed port) | PASS |
| Wrong and missing API key (403) | PASS |
| User without print permission | FIXED: message named only "busy or not connected". Connection test still passes for such a user |
| Upload, upload and print | PASS |
| Name with spaces, umlauts, CJK, brackets, # | PASS |
| Progress, file name | PASS |
| Time left | PASS (only once OctoPrint has an estimate) |
| Temperatures | PASS; targets FIXED (were not reported) |
| Pause, resume, cancel | PASS. A resume sent while the server still says "Pausing" is ignored by OctoPrint (204) |
| Finished job | FIXED: was IDLE, so no "Print finished" notification or widget state |
| Cancelled job | FIXED for a host that saw it run (the monitor). A new host shows IDLE: the server keeps no trace in /api/job |
| Start while disconnected or printing | PASS; overwriting the printing file gives 409 with the server's text |
| Webcam settings | NOT TESTABLE: the app has no OctoPrint camera (OctoPrintHost has no cameraSnapshot). Not added |

Also not done: startUploaded (start a file already on the server) is not implemented for OctoPrint.

`HttpHostsTest.moonrakerFoundOnItsOwnPort*` (2 tests) failed here with "Address already in use" on port 7125, most likely another Moonraker on this PC. Not OctoPrint.

## PrusaLink, compared by reading (prusa3d/Prusa-Link f9c30a5, prusa/link/web/; HttpHosts.kt not edited)
1. Cancel/pause when idle: `/api/v1/job` answers 204 with no body (main.py:602); `control()` parses it as JSON (HttpHosts.kt:597) and reports "No printer API ... got a web page" instead of returning false.
2. File name: `/api/v1/status` has no file name (main.py:257); the app sets null (HttpHosts.kt:589). `/api/v1/job` has `file.display_name` (main.py:582).
3. Targets: the server sends `target_nozzle` and `target_bed` (main.py:237); the app reads only the actual values (HttpHosts.kt:592).
4. Storage: the server takes only `local` and `sdcard` (lib/files.py:335); the app's fallback "usb" (HttpHosts.kt:559-561) would be refused. Only matters if `/api/v1/storage` fails.
Matching: X-Api-Key, `Overwrite` / `Print-After-Upload` headers (files.py:226-233), job pause/resume/delete paths, camera list shape.
These are against PrusaLink for the Raspberry Pi; the printers' own firmware may differ.
