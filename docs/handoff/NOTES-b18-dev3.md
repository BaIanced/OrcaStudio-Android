# Blitz 18 DEV 3: WSA hidden-display checks, r640 (2026-12-23)

1. Paint, Simplify, Repair, undo: PASS. Support paint on a 40k-triangle open ball stayed in place through Simplify (19.8k) and Repair; undo went back step by step. See note A.
2. Two-part object, one part mirrored (3MF component transform): PASS. Smooth blend gave one shell, +4685 mm3, no open edges (8 thin-wall faces reported); plate STL export re-imported at the same size, triangle count and volume.
3. Setting and filament colour changed during Slice all (two plates): PASS. No crash; both plates ended with the new settings. See note B.
4. G-code file open, then a project: PASS. G-code preview gone, slice works.
5. Sketch editor: PASS. Back keeps the drawing, Cancel drops it; top outline and sweep path drawings survived a window resize and back.
6. Backup, change two settings and a saved preset value, Restore: PASS. Old values back. A truncated backup was refused ("Wrong passphrase, or the file is damaged"), nothing changed. See note C.
7. Printer switch with Preview open: PASS (objects shifted to the new bed centre, stale slices cleared). Start G-code with quotes, commas and line breaks: PASS in the code editor (same text after apply and reopen).
8. Relaunch from Recents after an incoming file: PASS, not imported again. Recents was simulated (`am start -f 0x10100001`, process killed before).
9. Font scale 1.3 set 0.7 s after a start with an incoming file (VIEW): PASS, one copy, no crash. Scale restored.
10. Installed plugin's two settings dialogs: PASS, both open, no crash (content not inspected).

Notes (none is a crash):
- A. Check mesh says "Repair may help" for a real hole (open edges), but Repair only merges vertices and drops degenerate faces (`core/jni/OrcaScene.cpp` `OrcaEngine::repair`). The hole stays, nothing is said (the `repaired` count is unused in the app), and an undo step is added anyway (`push_undo` is unconditional).
- B. Two plates of a 192 x 160 x 128 mm part at 0.08 mm, 40 % gyroid: Slice all was killed by the low-memory killer at about 15 GB RSS. On restart the app said "Slicing was interrupted: the device ran out of memory".
- C. After Restore the preset file has the old value, but the open session still holds the newer one and shows it as 1 unsaved edit, so it is what the next slice would use.
- Harness: `file://` intents are refused by design; open Download files with `am start --grant-read-uri-permission -a VIEW -d content://media/external/file/<id>` (not under `su`; `SEND` with an extra stream gets no grant this way). The system file picker hides its Save button unless its task is resized to 720x1000.

Device state: shared_prefs, session, shape draft and user presets restored from the copy taken before; test files removed from the device; app and hidden display stopped.

Recommended next step: make Repair report "nothing to repair" without an undo step (and drop or reword the Check mesh hint for holes).
