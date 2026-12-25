# Blitz 22 DEV: WSA hidden-display checks, r654 (2026-12-24)

Release build r654 (CI run 51480725191), installed as an update over r653, data kept. Hidden virtual display only.

| Check | Result | Evidence |
|---|---|---|
| Install r654 over r653 | PASS | `adb install -r` accepted, versionCode 654, data kept. |
| Smoke script (release app) | 7/8; step 8 FAIL twice, caused by the script | Steps 1-7 PASS both runs (100 layers, 3.702 g). Step 8 sends Back every ~1.5 s plus adb time. With the app's "press Back twice" option on, two presses must fall within 2 s; with it off, a quit dialog opens. The script handles neither. |
| Session save on quit, then restore | PASS | Back (drops selection), Back, Back: activity gone, session files rewritten; after force-stop and start: same 2 plates, 2 objects. |
| Window closed and reopened in a living process during a background slice (blitz 19 leftover) | PASS | Same process id before and after; 3 plates and 3 unsaved process edits kept; no wait at "Starting"; the slice ran on to 100 % (0.08 mm, 40 % gyroid). No crash in the crash log. |
| Preview data over 2 GB gives a message, no crash (blitz 19 leftover) | PASS (message itself not seen) | 140 x 140 x 40 mm slab, 0.08 mm, 40 % gyroid: 499 layers, `extrusions.bin` 2.18 GB. Log: "preview not loaded: Size exceeds Integer.MAX_VALUE"; same process alive, plates drawn without toolpaths, G-code actions still offered, no crash. The toast was not caught in a dump or shot. Slicing took about 9 min, most of it at "100 %" while the preview files were written. |
| Damaged session file (D8 "bad-session bar") | Partly: file kept PASS; notice and "Try again" NOT RUN | `session.3mf` cut to 9000 bytes: on start the app moved the pair to `session.bad.*`, no crash record. The hidden display's scrcpy process ended about 10 s after that start (WSA then removed the app's task), so the notice could not be read; cause of the scrcpy exit not found, one retry only. |
| Save and Share twice in a row | NOT RUN | Time; Share may also open a Windows share window on the PC (not checked). |
| `ACTION_SEND_MULTIPLE`; "Don't keep activities"; Home during the update prompt | NOT RUN | No way to send them on WSA (`am` has no Uri list; setting has no effect; no home screen on the hidden display). |
| Measure ring to ring (two concentric rings); tab underline after restoring a code design; OpenSCAD code field typing; close() flush dialog; MakerLab exports; long prepare dialog; A4b wrap; Assemble "Update on plate"; H2 face-pick outline | NOT RUN | Time box; the long slice took most of it. |
| Real preset import; web links; sign-ins; MCP over TCP; print notification | NOT RUN | Out of bounds for this run (presets, PC browser, accounts, port 8765, printing). |

State after: the project (`session.3mf` / `.json`, checksums equal to the copy taken before), app settings and shape-builder draft restored; app stopped, no hidden display, my port forward removed; WSA left running. r654 stays installed. Changed and not restored: the app's cache G-code and preview files were overwritten or deleted. A copy of the earlier state is in `/data/local/tmp/b22` on the test device.

Harness: `smoke.sh` step 8 needs two Back presses in one shell call (plus one more when something is selected), or the quit dialog answered.

## Recommended next step

Fix `back_close` in the smoke script, then run the damaged-session notice with "Try again" and the remaining UI-only checks. Consider a progress text for the preview-writing phase: on a very large slice it sits at "100 %" for several minutes.
