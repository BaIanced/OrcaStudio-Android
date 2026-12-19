# Backlog (open work only). Grep, do not read up front.
Rules: ONE line per item: what is open + who last checked, build, when. No commits or run IDs; history goes to HANDOFF-ARCHIVE.md
(old lines: heading "2026-11-12 Backlog triage T-013"). Verified items move to the archive. User feel items live in SIGNOFF-CHECKLIST.md.
Tags: [Opus] = hard native/math/design; untagged = Sonnet is fine. User 2026-10-15: do NOT bring up the X2D again.

## Workable now
- Blitz 9 leftovers, device checks (2026-12-19, r609): pauses after Arrange all / Undo; calibration background + restart restore; preset export asks (cancel + import) and model opens with no extra dialog; real update check/download/signer/R8 and the prompt while in background; D1 + D2 lists in PLAN-BLITZ-9.
- Blitz 9 leftovers, code: Undo after opening a project over a calibration test brings test objects back without their settings; camera stays at the old bed centre after a printer switch; `user:password` needs a UI hint in the key field.
- Blitz 9 leftovers, web downloads: a page can start a model download without a tap; bridge accepts iframe calls; base64/blob files have no size cap; S F2-F6 and AppBackup.kt:39 `secure_settings`.
- Blitz 9 leftovers, findings: N 3 (undo across bed sizes), N 4 (mesh edit end bounds, OrcaMeshEdit.cpp:380), Q 2, 3, 5-8; G lead (draw 12 of 20 box triangles while moving) needs a look comparison on the phone.
- Blitz 9 user decisions: branches b9-p (slicing speed), b9-r (rebuild mesh), b9-y (WIP); should Stop calibration bring the old project back (the next auto-save overwrites the kept session)?
- (user 2026-12-19) Models tab, more sites (ModelsScreen.kt:101 `ModelSite`): Thangs first, then Cults3D. Check on each: login (Google sign-in is often blocked in a WebView), file download into the app, Thangs results that lead to other sites. Nothing tried yet.
- (user 2026-12-19) Models tab "Add your own site": name + address, shown beside the built-in sites. Same rule as the built-in sites (user 2026-12-19): models open on the plate, preset files ask first (FileController.openDownloaded checks the file, not the site). Check: serve a local test page with an STL link, a preset link, a blob download and a preset download that starts by itself; add it as a site; the STL opens, every preset asks. No `orcaNative` bridge for added sites unless blob downloads need it (blitz 9 S, F1).
- (user 2026-12-13: not urgent) Bed model look round 2: make it look like the real printer (per-vendor body/plate colours, Bambu bbl-3dp-logo.svg on the bed front, PEI-like plate texture by bed type). Vendors ship bed_texture files (bbl-3dp-logo.svg, Prusa mk4.svg/mk4s.svg/coreone.svg, ~40 others in src-orca/resources/profiles/<vendor>/). Debug knob committed: debug builds read filesDir/bedlook.txt "r g b contrast rim alpha" (Viewport.kt, PlateRenderer.bedLook, Shaders BEDMODEL_FS). Round 1 A-G flat colours all MEH (ANSWERS 62). r601 renders aligned but faint.
- (user 2026-12-13) Every listed printer bed: blitz 7 B1 (draw exclude hatched + clip grid/plate to round beds, 638d8aeb) + B2 (arrange avoids exclude bbox, 99c09056) landed 2026-12-15, native parts compiled only by CI. OPEN: WSA VD shots DeltaMaker 2 / Kobra 3 / P1P (hatch 4 mm + grey are guesses); plateAt/plateInView/frame still use the bbox; per-extruder regions + per-rect split in arrange (R plausible over-block). "HD" plate scrape: not now (user 2026-12-13). History: archive "blitz 7".
- (2026-12-08, B2) MultiSelect/MenuTree `object.details` route untested on a layout that shows it. (Menu beside the popup: done, PrepareOverlay.kt:535.)
- Group Scale % field seen only in unit tests (bulk filament Shift/Ctrl+click device-checked blitz 6 D, 2026-12-14).
- Muse readers (meshopt, 3DS, DAE, FBX) and quantized glTF: wire in only what Muse delivered.
- Device run of the T-044 review fix (left over from batch 4).
- Release smoke: `~/orca-android-tools/smoke-rel.sh` = smoke.sh for the release package (root prefs edit, import via the app's own file provider `content://<pkg>.files/out/`); fold it into smoke.sh as a PKG option.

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
- PR #93 (outside contributor, open, no activity since 2026-12-12): its fix f2350a1e is in main (PR #95, 2026-12-15) and CI runs flush_volumes_test. Left: X2D 2-filament slice on WSA; close #93 with a thank-you note (user decision; Claude checked 2026-12-15).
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

## Blitz 2026-12-03 leftovers
- (FIXED blitz 2, source-checked) Push/pull: after an arrow drag the label stays at "+10.5 mm" instead of 0.0 (render/PlateView.kt ~740 `faceD = faceArrow?.d ?: 0f`); seen D2 WSA VD.
- Unchecked on a device: A1 nearest-free-spot (centre taken), on-screen Duplicate button, A4b wrap of a mid-origin raw mesh (no "below the bed"), close() flush dialog, T-005 Cancel during a huge slice's preview, Assemble "Update on plate" button's own effect.
- (L1: already enabled=false on every button; closed) Undo/Redo dimmed look is visual only: set enabled=false for accessibility.
- `~/orca-android-tools/smoke.sh` (PKG option) + `smoke-rel.sh` (wrapper) are untracked in the tools repo; smoke-rel not run on r575.

## Blitz 2 (2026-12-04) leftovers
- Feature levels: `setFeatureLevel` drop branch (AppViewModel.kt:597-606) is unreachable from the UI: the picker lives on More, and `setScreen` (AppViewModel.kt:126-129) already closes rooms and tools. Keep it as a guard; not JVM-reachable (AppViewModel needs Robolectric; blitz 5 K5), pure rule covered by FeatureLevelTest.
- Feature levels, user call: View > Bounding box shows at Simple because it is on by default and on-toggles stay visible (D3 finding 11). Options: bounding box default off at Simple, or an exception for it.
- Test gotcha: `pm clear` on the debug app revokes POST_NOTIFICATIONS; the permission dialog lands on the hidden VD and `orca-vd.sh start` fails "not resumed". `pm grant` first.

## Blitz 3/4 (2026-12-10) leftovers
- Patch 0011 (C1 hardening, optional): extra Clipper2 polls per NOTES-c1-patch0011.md; C1 itself PASSES on r607 (Cancel <=6 s, Claude 2026-12-15). Only if a cancel tail shows again.
- H2 face-pick outline not device-checked (Compose overlay invisible to shots/tree).
- DONE 2026-12-13 f39e7825 (source-checked, JVM 544/0): sketch_set / setPath / same-mode setRevolve keep a resized sketch's scale; a real revolve switch or path change fits 1:1 (box meaning changes). Call-site conditions not unit-tested; not device-checked.
- D8 not done: OpenSCAD code-field typing on the VD, Measure ring-to-ring (finger fix f5b98862 blitz 7 K, JVM-tested, device-untested; side effect: finger must tap a ring point before dragging it), bad-session bar (needs a corrupt file), close() flush dialog (needs a slow render).
- Tools repo commits 1074a33..fb76c30 not pushed.
- Blitz 6 leftovers (2026-12-15): FX 5de26312 (Measure slop, tool-switch grab reset) device check on r603; Push/pull label (line above) needs the focus room (PUSH_PULL tool) on the VD.
- Blitz 7 W device checks NOT CHECKED (WSA debug build never finished, 2026-12-15): FX Measure 1 px jitter = no drag + tool switch mid-grab; Push/pull label back to 0.0; Group Scale % field; A1 nearest-free-spot; Duplicate button; smoke 8/8; plus B1 bed shots + K finger ring-to-ring. Worktree builds need a src-orca junction (cmd /c rmdir it before worktree remove).
