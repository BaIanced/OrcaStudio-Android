# Blitz 17 DEV

TV box, versionCode 631, hidden virtual display, key events and MCP on port 8777. Cut short by the usage limit.

| # | Check | Result | Evidence |
|---|---|---|---|
| 5 | MCP undo / redo after add, move, duplicate, delete | FAIL (undo steps) | One `object_transform` with `pos` + `rot` takes two undos: the first restores only the position, the second the rotation. So five undos after five calls stopped one step short of the start. The scene itself stayed consistent: each intermediate state and all five redos matched once the extra step is counted. Delete was done with the Del key. |
| 1 | Object details page | NOT RUN | The object list opens by keys (D-pad to the "1 object" chip, OK, row focused). "Details" needs a long press on the row; `input keyevent --longpress` only acts as a click, so it could not be injected. This says nothing about a real remote. |
| 2 | Prime tower X / Y dialog | NOT RUN | Time. |
| 3 | Unsaved changes, then open another project | NOT RUN | Time. |
| 4 | Group Scale 10150 % | NOT RUN | Stopped while reaching "Select all" by keys. |
| 6 | Long slice in the background | NOT RUN | Time. |
| 7 | Cancel a slice, slice again | NOT RUN | Time. |
| 8 | Kill during a slice, restart | NOT RUN | Time. |
| 9 | Crash log | PASS | No app entry in the crash log. |

Side effect: one mis-navigated OK landed on "2 profile updates" and the app installed them (system BBL and OrcaFilamentLibrary profiles). Not reverted: `files/data/system` was not backed up. User presets, selected printer and filaments unchanged.

Method notes: send keys with `input -d <display>`; the scrcpy recording lags until several `view_set` calls force new frames; top row focus order is Add plate, plate tabs, object chip, profile updates.

Cleanup: shared_prefs restored and compared, session empty as before, design draft unchanged, test STL and media entry removed, app stopped, virtual display, port forward and device backup removed. No presets edited or deleted, nothing printed.

## Recommended next step

Make `object_transform` record one undo step per call, then run checks 2, 3, 4, 6, 7 and 8, starting with 6 to 8 (slice interruption).

## Second pass (r631, SHIELD, hidden display, TV asleep, MCP and intents, no key presses)

These rows replace the NOT RUN rows above for 2, 3, 4, 6, 7 and 8. Test model: a 638k-triangle STL, about 1 min to slice.

| # | Check | Result | Evidence |
|---|---|---|---|
| 6 | Long slice in the background | PASS | Settings opened on top during the slice; SliceService stayed foreground, the slice finished (681 layers, "No warnings") with the app still behind. |
| 7 | Cancel a slice, slice again | PASS | Cancelled with the notification action (start SliceService, action `cancel`), not the on-screen button. Log "Slicing cancelled", no slice error, same process; the next slice finished (681 layers). |
| 8 | Kill during a slice, restart | PASS | `kill -9` while files/slicing existed. Next start: object and rotation restored, marker removed, bar "Slicing was interrupted. Tap Slice to start again." (seen in the display recording). |
| 3 | Unsaved changes, then open another project | NOT RUN (question only) | A 3MF VIEW with a changed object raised the project-or-import question and left the object as it was. No answer given and the warning line not seen (no focused window for keys). |
| 2 | Prime tower X / Y dialog | NOT RUN | UI only; no window had key focus. |
| 4 | Group Scale 10150 % | NOT RUN | UI only; no window had key focus. |

Check 1 stays NOT RUN. Method: with the TV asleep no window on the hidden display takes key focus and the UI dump is usually empty; the scrcpy recording shows the screen. A VIEW with a media content URI must be sent by the shell user, not root. An "Update r632 available" banner showed; nothing was downloaded.

Cleanup: shared_prefs restored from a backup, session emptied (it was empty before), test files and media rows removed, app stopped, virtual display and port forward removed. No presets changed, nothing printed.
