# Backlog (open work only). Grep, do not read up front.
Rules: ONE line per item: what is open + who last checked, build, when. No commits or run IDs; history goes to HANDOFF-ARCHIVE.md
(old lines: heading "2026-11-12 Backlog triage T-013"). Verified items move to the archive. User feel items live in SIGNOFF-CHECKLIST.md.
Tags: [Opus] = hard native/math/design; untagged = Sonnet is fine. User 2026-10-15: do NOT bring up the X2D again.

## Workable now
- (user 2026-12-13: not urgent) Bed model look round 2: make it look like the real printer (per-vendor body/plate colours, Bambu bbl-3dp-logo.svg on the bed front, PEI-like plate texture by bed type). Vendors ship bed_texture files (bbl-3dp-logo.svg, Prusa mk4.svg/mk4s.svg/coreone.svg, ~40 others in src-orca/resources/profiles/<vendor>/). Debug knob committed: debug builds read filesDir/bedlook.txt "r g b contrast rim alpha" (Viewport.kt, PlateRenderer.bedLook, Shaders BEDMODEL_FS). Round 1 A-G flat colours all MEH (ANSWERS 62). r601 renders aligned but faint.
- (user 2026-12-13) Every listed printer: correct bed size and dimensions in the app (check against each machine profile's printable_area / printable_height / bed_exclude_area). Then, low priority unless easy: scrape for reusable code/assets for "HD" plate rendering. (not now, user 2026-12-13.) FINDINGS 2026-12-13 (source-checked): sizes are right by construction: setup "bed" = resolved preset printable_area points, max_height = printable_height (OrcaEngine.cpp:265-290), drawn by PlateRenderer.setBed (:401). GAPS: (a) bed_exclude_area: 36 machine JSONs set a non-empty one (Anycubic Kobra 3 / 3 Max, BBL P1P, ...; children inheriting it not counted); nothing in android/ reads it: not drawn, not in arrange/fit (upstream: PartPlate.cpp:659 draw, :2100/:2310 per-extruder exclude regions). (b) non-rectangular beds: 43 machine JSONs (36 x 72-pt round deltas, 3 x 239-pt, Artillery M1 Pro 5/6-pt); the grid quad, plate hit tests and frame use the outline bbox (PlateRenderer.kt:447-483); bedLines() (:801) not read yet, check if it draws the polygon. NEXT: read bedLines + drawPlateSurfaces; plan = draw exclude areas (grey hatched) + feed them to arrange; clip/shape the grid for round beds; WSA VD shots DeltaMaker 2 + Kobra 3 + P1P. Sonnet subagent for the code, compileReleaseKotlin + JVM.
- (2026-12-08, B2) MultiSelect/MenuTree `object.details` route untested on a layout that shows it. (Menu beside the popup: done, PrepareOverlay.kt:535.)
- Paint layout C "Straight" chips: one layout check on the VD (strings only, shipped).
- Failed OpenSCAD run should clear the old log: force a failing run on the VD.
- Tower "no free spot" message: committed (OrcaEngine.cpp), needs one device check.
- Pinch injection on the VD (multi-pointer injector) for automated gesture checks.
- Assemble "Update on plate": check on the VD (blocked while the VD is broken).
- Measure Alt+click, ring-to-ring, hole rim: VD checks.
- Bulk filament Shift/Ctrl+click (mouse) VD check; group Scale % field seen only in unit tests.
- Muse readers (meshopt, 3DS, DAE, FBX) and quantized glTF: wire in only what Muse delivered.
- [Opus] Rebase patch 0001-paint-depth-layers onto current upstream (fails at MultiMaterialSegmentation.cpp:1254, T-003), then retry 0002-0005.
- [Opus/native] Cancel ignored after ~7 s of a huge slice: write_preview (OrcaEngine.cpp) lacks an m_interrupt check (T-005).
- [Opus] 59 UNCONFIRMED rows in THIRD_PARTY_NOTICES.md (T-010): confirm against dependency licence files; android-v tag link dead on local builds.
- "The last session could not be opened. It was kept." bar seen once after force-stops (T-018): check whether force-stop mid-save leaves a bad session file.
- Focus room: Reshape card covers the lower view on a narrow portrait screen (T-055 finding 3; fable gate, r560 WSA VD, 2026-11-14).
- Focus room: false "N mm below the bed" Fit warning after wrapping a mesh whose origin is mid-height (T-055 finding 4; seen again on r561, 20 mm cube: "10 mm below", 2026-11-14).
- Undo / Redo buttons report enabled="true" in the UI dump even with nothing to undo; check whether they look disabled on screen (T-055 finding 5, UI dump only).
- Settings: Experimental section is off-screen until "Printers & presets" is collapsed (T-055 finding 6).
- Double tap (frame) with the panel pulled up frames for the uncropped view; make it fit the visible plate (Claude's call, after the SCALE_FLOOR fix).
- Device run of the T-044 review fix (left over from batch 4).
- Release smoke: `~/orca-android-tools/smoke-rel.sh` = smoke.sh for the release package (root prefs edit, import via the app's own file provider `content://<pkg>.files/out/`); fold it into smoke.sh as a PKG option.
- MCP `slice_result` returned "no slice result" right after a successful `slice` (r600, WSA, X2D 2-filament, 2026-12-13). Check whether the result is stored async / cleared on slice completion. Also: MCP `preset_select` refuses printer changes (UI switch needed).

## Core, waits on the UI direction
- [Opus] Sculpt + symmetry: the gate feature (SIGNOFF S-05).
- [Opus] Build workspace (SIGNOFF S-01).
- [Opus] Snapseed interaction plan steps 1-9 (NOTES-interaction-plan.md; SIGNOFF S-07, S-10).
- [Opus] OrcaMesh edit M1-M4 (NOTES-orcamesh-edit.md; SIGNOFF S-17).
- [Opus] Assemble A3 cut suggestion (designed, uncoded) and A4 connectors: hold until the CAD scope audit.

## Needs the printer
- One line: see SIGNOFF S-15 (Device tab controls, paint depth print, fan hold, Extrude F150, G6/G7 checks, Sync swatch, 3MF in desktop Orca).

## Needs a user decision
- Rename + new repo (NOT locked, LOW): user leans OrcaMesh; Discussions #17269 0 replies (2026-11-04). Open: name, history vs snapshot, app ID, launcher icon colour. Detail: archive "2026-11-04 Rename backlog detail".
- Mouse right-click fallback (r463+): which device showed the problem? Drop if no answer.
- Paint guard plane misbehaves, no repro (user 2026-10-25): hide the tool if no repro by the next sign-off.
- MCP token-efficiency build rule (NOTES-mcp-token-efficiency.md): proposed 2026-10-27, not adopted.
- Upstream PR for patches 0002-0004: no go yet.
- PR #93 (outside contributor, open 2026-12-12): multi-filament slice fails on dual-nozzle printers ("Flush volumes matrix do not match"); touches android/core/jni (FlushVolumes.hpp, OrcaEngine.cpp) + a C++ test. Cherry-picked into the branch 2026-12-13 (f2350a1e; the PR itself stays open for the user). Left: X2D 2-filament slice on WSA; a CI step that runs android/core/tests/flush_volumes_test.cpp; close or merge #93 after the main merge (user).
- AppBackup.kt PREFS = app_settings only (T-007): should export include secure_settings?
- Cut list of 2026-10-28 NOT approved (waits on the lighting review): corner resize gate, pie menu / stylus, view cube, PanelEdge/OpenSCAD grip fling, mismatch guard, SHIELD sign-ins, element blocker, EGL loss, nozzle match, Muse Task 12 JNI leftovers. Features and code stay as they are.
- Cut-tool options "Flip upper part" / "Lay on cut face", and push/pull (fold into resize or remove).
- Ideas parked pending the user (all user ideas): off-LAN camera, AI print-failure watch, HD plate extras, proportional slider mode.

## Needs the pen device
- One line: palm rejection, pen buttons/eraser, S Pen pressure (built, UI checked on the VD); Note 10+ session when the user says.

## Known limits
- Real keyboard Ctrl+1 = system hotkey; inactive-plate double tap re-frames (fine); badges ~23 dp at plate zoom; HMS texts fetched at runtime; Flatpak, upstream bump, obn follow-ups: archive.
- Audit-phase items (no action here): Handy/MakerWorld study, Chromebook Play listing, colour icon set, mobilecad takeaways, Draco decoder (not started), VR/Quest input (VR agent backlog).
- smoke.sh step 8 failed once of 3 on 5bcef51 (first run after a fresh debug install: no MCP reply after the restart, 193 s); watch for a repeat (Claude, 2026-11-12).
- Move docs/handoff to a private repo before T-038 (user answer 4; push allowed before that, user 2026-11-12).
- History holds a LAN address in old commit cf75a81 (HANDOFF.md, now in main via PR #84); rewrite needs a force-push of main: user decides (told 2026-11-12). Also: check PR checks before `gh pr merge`.
- smoke.sh `plate_undo` flaked once in 4 runs on 2026-11-12 (2 objects, want 1; Ctrl+Z loop with 1.5 s sleeps); not seen by the coordinator. Check the step timing if it recurs. Claude, T-022 build.
- `UiState.selectedPrinterKeys` (now `DeviceState.selectedPrinterKeys`) has 0 callers: delete after the UiState split (plan move 5 wanted it dropped). Claude, T-025b, 2026-11-12.
- [Sonnet] `ScadController.editMesh` calls `open(newDesign=false)`; a stale shape draft makes `placeShapes()` drop a stray object on the plate (found T-053, 2026-11-14).

## Blitz 2026-12-03 leftovers
- (FIXED blitz 2, source-checked) Push/pull: after an arrow drag the label stays at "+10.5 mm" instead of 0.0 (render/PlateView.kt ~740 `faceD = faceArrow?.d ?: 0f`); seen D2 WSA VD.
- Unchecked on a device: A1 nearest-free-spot (centre taken), on-screen Duplicate button, A4b wrap of a mid-origin raw mesh (no "below the bed"), close() flush dialog, T-005 Cancel during a huge slice's preview, Assemble "Update on plate" button's own effect.
- (L1 2026-12-03: duplicate() makes no sliders, copies keep the original's `bind`; Dim.ident ShapeModel.kt:203 lowercases and adds _2. Decide: copies get own sliders? case rule?) Duplicate names the copy's slider by case only (`W` -> `w`): pick a clearer name (e.g. `W_2`).
- (L1: already enabled=false on every button; closed) Undo/Redo dimmed look is visual only: set enabled=false for accessibility.
- Measure Alt+click and bulk filament Shift/Ctrl+click: adb can't inject modifiers on a mouse; needs a real keyboard (user) or a uinput device on the VD.
- `~/orca-android-tools/smoke.sh` (PKG option) + `smoke-rel.sh` (wrapper) are untracked in the tools repo; smoke-rel not run on r575.

## Blitz 2 (2026-12-04) leftovers
- Feature levels: `setFeatureLevel` drop branch (AppViewModel.kt:597-606) is unreachable from the UI: the picker lives on More, and `setScreen` (AppViewModel.kt:126-129) already closes rooms and tools. Keep it as a guard; a JVM / debug-hook test would cover it (D3 check 5a-c BLOCKED).
- Feature levels, user call: View > Bounding box shows at Simple because it is on by default and on-toggles stay visible (D3 finding 11). Options: bounding box default off at Simple, or an exception for it.
- Design tag survives `object_sculpt` / `object_deform` (MCP): a sculpted design object still opens the room on the original shape, so "Update on plate" could overwrite the sculpt. Not level-related; unchecked in the UI path.
- Test gotcha: `pm clear` on the debug app revokes POST_NOTIFICATIONS; the permission dialog lands on the hidden VD and `orca-vd.sh start` fails "not resumed". `pm grant` first.

## Blitz 3/4 (2026-12-10) leftovers
- [Opus] Cancel during "Slicing mesh" on the 830k file: r593 recheck 2026-12-10 = stops after ~7 min 10 s (Cancel at 5 %, ~1100 % CPU, app responsive, no "will not stop yet" notice shown; D8 on r592: >18 min); patch 0006 + N1/FX2 preview polls did not reach it. Find where "Slicing mesh" spends its time (native). Recheck on the blitz 4 APK first.
- H2 face-pick outline not device-checked (Compose overlay invisible to shots/tree).
- DONE 2026-12-13 f39e7825 (source-checked, JVM 544/0): sketch_set / setPath / same-mode setRevolve keep a resized sketch's scale; a real revolve switch or path change fits 1:1 (box meaning changes). Call-site conditions not unit-tested; not device-checked.
- D8 not done: OpenSCAD code-field typing on the VD, Measure ring-to-ring (2nd point never registered: possible bug), bad-session bar (needs a corrupt file), close() flush dialog (needs a slow render).
- Tools repo commits 1074a33..fb76c30 not pushed.
