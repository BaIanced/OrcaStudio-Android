# Blitz 19 DEV: WSA hidden-display checks, r642 (2026-12-23)

Portrait virtual display, D-pad sent with `input keyevent`. One WSA run, no phone or TV.

1. D-pad, object details page: PASS for reach (position, rotation, scale, size, mirror, object settings, height range; focused row visible). FAIL on side effect: an arrow key that has nowhere to go (Up on Back, Right at the panel edge, Down past the last row) falls through to the 3D view's nudge and moves the selected object 10 mm, unseen. Seen repeatedly. Repro: select an object, open Details, move D-pad focus into the panel, press Right again at "Object settings". Likely `ui/MainActivity.kt:362-365` (`prepareKey` DPAD cases), reached from `onKeyDown` at line 300.
   D-pad, multi-select Details page: FAIL (seen in blitz 18 too). Opened by long press in the 3D view, the view keeps focus and every arrow moves all selected objects; Duplicate / Delete are never reached. No key opens the context menu, and Details was not in the rail's More menu (focus room off).
2. Prime tower X / Y with D-pad and typed values: PASS. Both values stayed after Enter; an off-bed X was clamped to 256 (that plate printed no tower). Cancel: NOT RUN, this layout has inline fields and no dialog. The D-pad reaches X from the Process row (Up); Y by D-pad was not tried.
3. Number field next to hidden rows (panel 720x420): PASS. Focus moved down and up, each row scrolled into view.
4. "Don't keep activities": NOT RUN. The global setting written by `settings put` did not destroy the activity, and WSA freeform windows stay visible so it is never stopped. Substitute (Back closes the app, then share a 3MF): PASS, the session came back with the "Open project?" question. Share into an empty running project opened it directly. The setting is back to 0.
5. Sketch outline open, display turned to 1080x720 and back: PASS, the drawn rectangle stayed selected, no crash (sweep path not tried).
6. Multi-file import through the system picker (2 STL): PASS, both on one plate, not overlapping. ACTION_SEND_MULTIPLE itself not sent (`am` has no Uri list extra).
7. On-screen Duplicate: PASS, two presses gave two free spots beside the taken centre.
8. Font scale 1.3 set 0.6 s after a start with an incoming STL: PASS, one copy, no crash. Scale back to 1.0.
9. Long slice (120 mm cube, 0.08 mm, 30 % gyroid, 416 MB of G-code) with a relaunch from the launcher intent: slicing went on to "Done 100 %". Then the app crashed: `IllegalArgumentException: Size exceeds Integer.MAX_VALUE` from `FileChannel.map`. This fits the preview load that 758a6959 (after r642) turns into a message (`render/Buffers.kt` `PreviewData.load`); recheck on the next build. The crash report was offered at the next start. Home: NOT RUN (no home screen on the hidden display).
10. Flush-volume dialog, another window on top and relaunch: PASS, still open (activity not destroyed). Measure ring to ring and tab underline after restoring a code design: NOT RUN (time box).

Crash log: the one crash in check 9; none in the other checks' `crash` buffer reads.

State after: shared_prefs, session, history, shape draft restored from a copy taken before (then removed); test files removed from the app cache and Download; settings back (always_finish_activities 0, font scale 1.0); app and hidden display stopped. Left changed: the app's cache `plate_N.gcode` files were overwritten.

Recommended next step: stop unconsumed D-pad arrows from nudging when the key came from a D-pad user in the panel (for example, nudge only while the 3D view has focus), and recheck check 9 on a build with 758a6959.
