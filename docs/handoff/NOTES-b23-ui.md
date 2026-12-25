# Blitz 23: UI checks of the engine update build r659 on the phone (2026-12-25)

r659: commit ae175aa6, CI run 51727239336. **The checks were not run.** The phone came into use during setup, so input stopped before r659 was installed. The phone still has r658.

| Check | Result | Evidence |
|---|---|---|
| 1. App starts, version r659, no native error | NOT RUN | r659 not installed |
| 2. Load an STL | NOT RUN | |
| 3. Slice, Preview, layer slider | NOT RUN | |
| 4. Print, filament and printer settings, search | NOT RUN | |
| 5. Save as 3MF and reopen | NOT RUN | |
| 6. Open a 3MF saved by r658 | NOT RUN | The r658 test 3MF was not created |

## Done before stopping

- The r659 APK is downloaded to `~/orca-android-tools/builds/run-51727239336`.
- r658 files and shared_prefs backed up on the phone in `/data/local/tmp/b23-phone` (tar and SHA-256 list). The folder holds app secrets, is readable by root only, and can be deleted after the checks.
- r658 starts on the hidden display while the phone is locked, and MCP answers there.

## Notes for the next run

- `mcpao.sh` follows the shared target file. With the target on WSA, set `MCP_DEV=<phone serial>` and a separate `MCP_PORT`, or the calls and the port forward go to WSA.
- Do not export `MSYS_NO_PATHCONV=1` around `mcpao.sh`.
- MCP `new_project` waits for Allow in a dialog in the app.
- Battery was 19 %, not charging. Charge the phone first.

## State left

- Release app r658, force-stopped. Session restored from the backup (checksum equal). `files/profileInstalled` differs; Android writes it at app start. All other files and shared_prefs are unchanged.
- Hidden display stopped, no scrcpy process left, test STL and port forward removed.
- The screen was not put to sleep because the phone was in use.
