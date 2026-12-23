# Backlog (open work only). Grep, do not read up front.
Rules: ONE line per item: what is open + who last checked, build, when. No commits or run IDs; history goes to HANDOFF-ARCHIVE.md
(old lines: heading "2026-11-12 Backlog triage T-013"). Verified items move to the archive. User feel items live in SIGNOFF-CHECKLIST.md.
Tags: [Opus] = hard native/math/design; untagged = Sonnet is fine. User 2026-10-15: do NOT bring up the X2D again.

## Workable now
- Blitz 9 leftovers, device checks (2026-12-19, r610): a real preset import (adds a preset, ask first); real update download/signer/install prompt (needs a release newer than the installed build) and the prompt while in background; D1 + D2 lists in PLAN-BLITZ-9.
- Blitz 9 leftovers, code: AppBackup.kt:39 `secure_settings` (user decision).
- Blitz 10 leftovers: not device-checked: MakerLab exports, recentring when the printer changes while another tab is open, long prepare (> 10 s) dialog.
- Blitz 11 leftovers (2026-12-21, r618), not checked: 3DFP profile import (needs the user's OK to tick the site's printer-damage liability box); Bambu / Orca Cloud sign-in (user's accounts); MCP over TCP (only port 8765 = the user's); web links on WSA (open the PC's browser); timer-started blob; long slice with the screen off (wake lock 5094bfd7).
- Blitz 12 not covered (2026-12-22, r620, all four fixes PASS on WSA): multi-file picker import, tab underline after restoring a code design.
- ANR once on WSA after a very heavy Slice all (1.1 GB): GL thread in glGetShaderiv from onSurfaceCreated, main waiting on RenderThread; WSA GL stall inferred, not reproduced. Trace ~/orca-android-tools/plugintest/anr.txt (Claude, 2026-12-22, r620).
- Blitz 12 leftovers: opening a project from Recent/Open asks "Open project?" at most, never mentions unsaved changes; a group Scale typo under 10000 % is still accepted (10150 -> 10000).
- Blitz 9 leftovers, findings: G lead (draw 12 of 20 box triangles while moving) needs a look comparison on the phone. The N and Q fixes landed in blitz 11; device checks are in PLAN-BLITZ-11.
- Blitz 9 user decisions: branches b9-p (slicing speed), b9-r (rebuild mesh), b9-y (WIP); should Stop calibration bring the old project back (the next auto-save overwrites the kept session)?
- Models tab, Thangs + Cults3D (added in 5faa795f, blitz 10): real sign-in and download on each site not confirmed in the log.
- (user 2026-12-13: not urgent) Bed model look round 2: make it look like the real printer (per-vendor body/plate colours, Bambu bbl-3dp-logo.svg on the bed front, PEI-like plate texture by bed type). Vendors ship bed_texture files (bbl-3dp-logo.svg, Prusa mk4.svg/mk4s.svg/coreone.svg, ~40 others in src-orca/resources/profiles/<vendor>/). Debug knob committed: debug builds read filesDir/bedlook.txt "r g b contrast rim alpha" (Viewport.kt, PlateRenderer.bedLook, Shaders BEDMODEL_FS). Round 1 A-G flat colours all MEH (ANSWERS 62). r601 renders aligned but faint.
- (user 2026-12-13) Every listed printer bed: blitz 7 B1 (draw exclude hatched + clip grid/plate to round beds, 638d8aeb) + B2 (arrange avoids exclude bbox, 99c09056) landed 2026-12-15, native parts compiled only by CI. OPEN: WSA VD shots DeltaMaker 2 / Kobra 3 / P1P (hatch 4 mm + grey are guesses); plateAt/plateInView/frame still use the bbox; per-extruder regions + per-rect split in arrange (R plausible over-block). "HD" plate scrape: not now (user 2026-12-13). History: archive "blitz 7".
- (2026-12-08, B2) MultiSelect/MenuTree `object.details` route untested on a layout that shows it. (Menu beside the popup: done, PrepareOverlay.kt:535.)
- Device run of the T-044 review fix (left over from batch 4).

## Core, waits on the UI direction
- [Opus] Sculpt + symmetry: the gate feature (SIGNOFF S-05).
- [Opus] Build workspace (SIGNOFF S-01).
- [Opus] Snapseed interaction plan steps 1-9 (NOTES-interaction-plan.md; SIGNOFF S-07, S-10).
- OrcaMesh edit M1-M4: built; only SIGNOFF S-17 open.
- [Opus] Assemble A3 cut suggestion (designed, uncoded) and A4 connectors: hold until the CAD scope audit.

## Needs the printer
- One line: see SIGNOFF S-15 (Device tab controls, paint depth print, fan hold, Extrude F150, G6/G7 checks, Sync swatch, 3MF in desktop Orca).

## Needs a user decision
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
- docs/handoff stays public (decided 2026-12-23, replaces the plan to move it to a private repo): useful to contributors and their agents. Write notes for strangers: decision + reason, no personal quotes, no unannounced plans.
- History holds a LAN address in old commit cf75a81 (HANDOFF.md, now in main via PR #84); rewrite needs a force-push of main: user decides (told 2026-11-12). Also: check PR checks before `gh pr merge`.
- smoke.sh `plate_undo` flaked once in 4 runs on 2026-11-12 (2 objects, want 1; Ctrl+Z loop with 1.5 s sleeps); not seen by the coordinator. Check the step timing if it recurs. Claude, T-022 build.

## Blitz 2026-12-03 leftovers
- Unchecked on a device: A1 nearest-free-spot (centre taken), on-screen Duplicate button, A4b wrap of a mid-origin raw mesh (no "below the bed"), close() flush dialog, T-005 Cancel during a huge slice's preview, Assemble "Update on plate" button's own effect.

## Blitz 2 (2026-12-04) leftovers
- Feature levels: `setFeatureLevel` drop branch (AppViewModel.kt:597-606) is unreachable from the UI: the picker lives on More, and `setScreen` (AppViewModel.kt:126-129) already closes rooms and tools. Keep it as a guard; not JVM-reachable (AppViewModel needs Robolectric; blitz 5 K5), pure rule covered by FeatureLevelTest.
- Test gotcha: `pm clear` on the debug app revokes POST_NOTIFICATIONS; the permission dialog lands on the hidden VD and `orca-vd.sh start` fails "not resumed". `pm grant` first.

## Blitz 3/4 (2026-12-10) leftovers
- Patch 0011 (C1 hardening, optional): extra Clipper2 polls per NOTES-c1-patch0011.md; C1 itself PASSES on r607 (Cancel <=6 s, Claude 2026-12-15). Only if a cancel tail shows again.
- H2 face-pick outline not device-checked (Compose overlay invisible to shots/tree).
- D8 not done: OpenSCAD code-field typing on the VD, Measure ring-to-ring (finger fix f5b98862 blitz 7 K, JVM-tested, device-untested; side effect: finger must tap a ring point before dragging it), bad-session bar (needs a corrupt file), close() flush dialog (needs a slow render).
- Tools repo commits 1074a33..fb76c30 not pushed.

## Blitz 16 (2026-12-22) leftovers
- TV number fields open the on-screen keyboard only on OK (544ebbfc, checked on a TV r631, NOTES-b16-dev.md). Left: its Done key closing the keyboard needs the TV screen on (ask first). Other text fields still open it on focus.
- Not device-checked: D-pad on the object details page, the prime tower X / Y dialog, a number field next to a fully hidden row; whether `rowKeys` (ScrollFocus.kt) is needed with the keyboard closed.
- `scrollingFocus` is only on the Prepare panel. Same scroll pattern, unchecked: PreviewPanel, DeviceScreen, ScadEditor, ShapeBuilder, ToolPanel, PaintShop, PrepareOverlay, MenuLevel, ToolCard.
- Known limits: an AI client's disconnect during a confirmation is not detected; arrange ignores filament Z shrinkage; the McpTools / FileController wiring has no unit test. Round-bed tower checked on a substitute round bed only.

## Blitz 17/18 (2026-12-23) leftovers
- Device checks for the first build after 519e1824 (r638): restore a session after another printer was chosen last; tower moved by hand, delete all, other-bed printer, add object keeps the offset; damaged .3mf error; 3MF import as model; Undo after Align (outside and in a focus room); leave Reshape by key with the finger down; share a 3MF with "Don't keep activities"; flushing dialog after adding a filament; Height range From above To; rotate the device with the top outline / path open; new sketch, Home, kill the process, reopen the builder; fast typing in a Customizer text; Scale 10150 gives a toast; Cancel on a running upload (fake printer).
- Not run from blitz 17: Home during the update install prompt, relaunch from Recents, font-size change during startup, crash record filter; touch checks for the render fixes; print notification; plugin page.
- Net fixes never tried on real printers (port 322 camera, signed prints, Moonraker 7125 probe, Duet cancel). A not confirmed command makes polls wait up to 20 s, a slow Duet pause up to 3 min; a cancelled upload can leave a partial file on the printer.
- `DeviceController.sendControl` / `answerAlert` ignore a missing reply. The Device tab and the print monitor follow one printer at a time.
- `OrcaCloud.writeSecret` ignores errors; the sign-in page's policy links do nothing.
- Backup restore merges presets but replaces the preferences completely.
- MCP: batch requests of 2025-03-26 clients are not supported. Align in an open focus room is still several Undo steps.
- A 180 mm cube at 0.1 mm with 40 % gyroid ends by low memory at ~15 GB.
- smoke.sh does not answer the Discard dialog. ObnBridge cancel flag: not reachable today.
- Decision: a group's position axis that follows a slider, when one of its shapes grows by another slider: unlink the axis, change the slider, or leave as is (now: as is, GroupPickTest).
- Shape builder: undo of "Place on plate" leaves the empty plate that `ScadController.useEmptyPlate` added (steps in NOTES-b18-dev.md, 11). D-pad on the multi-select Details page not run.
