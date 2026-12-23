# Blitz 17, WSA checks (2026-12-23, cut short at the usage limit)

No FAILs. WSA started hidden (`Start-Service WsaService`, then `WsaClient /launch wsa://system`: no window, no focus change seen).
Release app updated r621 -> r631 (-r, checksum OK); all checks below ran on r631.

- Multi-file picker import: PASS (long-press b17a.stl, tap b17b.stl, Select: 2 objects, sizes 10 and 15 mm)
- Tab underline after restoring a code design: NOT RUN (only opened the Add > CAD path)
- Recentring when the printer changes while another tab is open: NOT RUN
- MakerLab exports without sign-in: NOT RUN
- T-044 "Make this" clears points, no second scale: NOT RUN
- T-044 "Only this direction" uses headline direction and length: NOT RUN
- Part 2 (a)-(g), 1st run on r631: not run (superseded by the r633 run below)

## r633 run (CI run 51296867917, installed on WSA only, 2026-12-23 02:39-03:02)

- Part 2 (a) mirror cube, Check mesh: PASS (Mirror X, session instance matrix -1 on x; volume 8000 mm3, "No problems found")
- Part 2 (b) Hollow on mirrored copy, slice: PASS (wall 2: 1256 faces, 2 shells, volume +3923 mm3, no problems; slice 18m, 4.476 g, no warnings)
- Part 2 (c) Smooth blend, mirrored two-part: NOT RUN (time)
- Part 2 (d) region modifier on mirrored cube: PASS (Paint > Fill > Regions > Modifier: modifier z 9.0..10.05 about the centre frame's cube top at 10, i.e. inside the part; session.3mf)
- Part 2 (e) mirrored STL export: PASS (File > Export plate as STL: 12 triangles, signed volume +8000); re-import: NOT RUN (time)
- Part 2 (f) prime tower place kept: NOT RUN (time)
- Part 2 (g) smoke.sh: NOT RUN (smoke-rel.sh cut by a 180 s limit with no step line printed; no result either way)
- Part 1 open checks (tab underline, recentring, MakerLab exports, T-044 x2): still NOT RUN
- Harness note: twice right after the r633 install the hidden scrcpy display disappeared within 5-15 s (then Android "kill all background" ended the app); the third start stayed up. Cause unknown; no app crash in logcat.

State left (after the r633 run): WSA has r633; app force-stopped, hidden display stopped, session and settings restored from /data/local/tmp/b17bk on WSA, test STLs removed; WSA itself still running (no window).

Recommended next step: run part 2 (c), (f), (g) and the e re-import on r633, then the five part 1 checks.

## r635 (WSA3), 2026-12-23 03:37-04:06

- 1 Smoke (smoke-rel.sh): PASS twice from an empty project (8/8, 132 s and 111 s; slice 100 layers 3.702 g; step 6 MCP undo passes; script not edited).
  The first two runs failed step 1 (new_project, "1 objects"): a restored unsaved project made Ctrl+N ask "Discard unsaved changes of the current project?" (old string), which the script does not answer. Script limitation, not step 6. Its cleanup has the same gap, so empty the project (Ctrl+N, Discard, Back) before each run.
- 2 Cancel then Slice again: PASS (100 mm cube, 0.1 mm: Cancel on the progress panel, background slice restarted, tap promoted it, result 999 layers 233.63 g)
- 2 Cut then undo: PASS (20 mm cube cut at Z 10: two 20x20x10 objects; one undo: one object, 12 triangles, 20x20x20)
- 2 Clear painting on unpainted: PASS (support paint stroke, Clear painting on the unpainted Seam tab, one Undo removed the support stroke, so no step was added)
- 2 Simplify then Repair on a painted object: NOT RUN (time)
- 3 Filament colour changed while a slice runs: PASS (slot colour via MCP with the Cancel panel up; slice ended, 799 layers 132.159 g, no progress left)
- 3 Cancel then Slice during auto-slice: PASS (same run as 2 Cancel)
- 3 Colour change during Slice all: NOT RUN (time)
- 3 Open G-code then a project: NOT RUN (time)
- 4 Sketch Back / Cancel: NOT RUN (time)
- 5 Smooth blend two-part, prime tower place, STL export + re-import: NOT RUN (time)
- 6 Backup / restore: NOT RUN (time)
- 7 Recentring from Preview, G-code field round trip: NOT RUN (time)
- logcat -b crash: empty at the end.
- Observation (not judged against r634): slicing a 180 mm cube (900 %), 0.1 mm, gyroid 40 % got the app killed by lowmemorykiller at about 15 GB RSS ("Generating G-code", 80 %). Extreme load; no Java/native crash.
- Observation, cause not checked: after a smoke run the restored project had 2 plates (plate 2 empty and active), while the script expects 1.
- Harness: the Slice button and its Cancel panel are missing from uiautomator dumps when the window is 1280 high; `am task resize <id> 0 0 720 1080` shows them. MCP calls returned an empty reply (mcptest_print JSONDecodeError) a few times while a slice ran.

State left: project emptied, settings edits and slot colour reset, app force-stopped, hidden display stopped.
