# Blitz 18 DEV 2: WSA hidden-display checks, r638 (2026-12-23)

1. Undo after Align (4 objects, no focus room): PASS. Align left moved two of them; one Undo put all back.
2. Restore a session after a printer change: PASS. A1 mini chosen, process force-stopped, reopened: positions and printer matched. Seen: a printer switch followed by a force-stop within a few seconds reopens with the previous printer (positions consistent with it).
3. Prime tower placed by hand, delete all, A1 to A1 mini, add object: PASS. Tower went from 164.4, 110.4 to 100.7, 72.4 and is on the 180 mm bed (Y is the exact centre shift; X was pulled further in). Seen, not verified by slicing: MCP prime_tower x=500 y=500 on the mini gives 180, 180 (outside the bed) while only one filament is used.
4. Open sketch survives process death, state kept on resize: PASS with limits. `am kill` does nothing on WSA (app stays resumed), so `kill -9` was used. After reopening: Add, Make a part, then Restore brought the sketch editor back with the added circle. Sweep path editor kept tool, circle and selection when the window was resized to landscape (display rotation had no effect on the virtual display). Top outline editor not checked separately.
5. Customizer fast typing: PASS (all characters of several fast `input text` bursts arrived). Group Scale 10150: **FAIL, app crash.**
   Steps: Make a part, two boxes, group them, type 10150 in "Scale % (whole group)", press Enter.
   Expected: toast, scale unchanged. Actual: the app dies, `java.util.UnknownFormatConversionException: Conversion = 'End of String'`.
   Cause: `shape_scale_limits` in res/values/strings.xml ends in "10000 %." and `Store.str` always formats; write `%%`. It is the only such string passed to `str()`.
6. Damaged 3MF (truncated to 9000 bytes): PASS, "Loading of a model file failed.", project intact. Good 3MF with "Import models": PASS, added on a new plate.
7. Share a 3MF into the app: PASS for a cold start (ACTION_SEND, "Open project?" dialog shown). "Don't keep activities": NOT RUN, `settings put` does not apply it at runtime (setting restored to 0).
8. Flushing volumes after adding a filament: PASS (325 and 542 mm3, diagonal empty). Height range: PASS. From 10 above To 2 moved To to 10.5; To 5 below From was refused. Neither shows a message (desktop-like).
9. Leave Reshape by Escape while a swipe is held: PASS. Tool closed, the stroke was applied, one Undo restored 40 x 40 x 40.
10. Cancel on a running upload / unconfirmed print with a fake printer: NOT RUN (time box).

Device state: session, shape draft and the printer / filament choice were restored (app_settings.xml edited for the latter); temp files removed; app and hidden display stopped. No other crash in logcat. Harness: one `am start` of Android Settings on the hidden display opened Windows Settings on the PC (closed afterwards); do not use it to background the app on WSA.

Recommended next step: escape the percent sign in `shape_scale_limits`, rebuild, retype 10150; then run check 10.

## r640

1. Group Scale 10150 + Enter: PASS. Note "Scale not changed: it can be 1 to 10000 %.", field back to the old value, no crash; 150 was then accepted.
2. Place on plate, then undo: PASS. Import, shape builder with one box (on its own plate 2), Done: second Undo removed object and plate (back to 1 plate), Redo brought both back. (The first Undo showed no change in the object list.)
3. Two files named alike from two folders in one import: PASS (Downloads search in the picker, both selected): 20 x 20 x 10 and 35 x 12 x 6 mm both arrived.
4. Large share (1.9 million triangles), app left while loading, session saved, `am kill`, reopened: PASS, exactly one copy. The app counts as stopped only when another activity is started into its own task (`am start --task <id>`); then `am kill` works on WSA.
5. Cancel on a running upload: PASS. Throttled fake Moonraker on the PC's loopback, reached through `adb reverse`, added to a printer preset that had no connection. Print (upload and start) then Cancel: "Sending cancelled", app socket closed, server got 2.5 of 22.9 MB (the rest of the buffered data drained), no print start. A second upload (Send) completed: "Sent to the printer". The throwaway connection was removed with Remove.

Device state restored (session, shape draft, shared_prefs), pushed files removed, app and hidden display stopped, no crash in logcat.

Recommended next step: none needed for these five; "Don't keep activities" and the top outline editor remain unchecked.
