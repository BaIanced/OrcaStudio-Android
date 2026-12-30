# Backlog (open work only). Grep, do not read up front.
Rules: ONE line per item: what is open + who last checked, build, when. No commits or run IDs; history goes to HANDOFF-ARCHIVE.md
(old lines: heading "2026-11-12 Backlog triage T-013"). Verified items move to the archive. User feel items live in SIGNOFF-CHECKLIST.md.
Tags: [Opus] = hard native/math/design; untagged = Sonnet is fine. User 2026-10-15: do NOT bring up the X2D again.

## Workable now
- Blitz 9 leftovers, device checks (2026-12-19, r610): a real preset import (adds a preset, ask first); real update download/signer/install prompt (needs a release newer than the installed build) and the prompt while in background; D1 + D2 lists in PLAN-BLITZ-9.
- `slice()` sometimes never returned in e01_calibrations on WSA under PC load (blitz 24). NOT seen on real ARM: 18 of 18 pass on SHIELD, 8 under CPU load (2026-12-27, NOTES-b25-shield.md). Never seen in the release app. WSA is shut down: only reopen if it shows on a real device.
- Preview over 2 GB or over the graphics memory: a card with the reason (blitz 25), not seen on a device (its first step needs a tap). Mapping it in parts: not done.
- Blitz 24, not run: change filament or plate during a G-code save; queued Moonraker job (mock: D:/build/b24-wsa/mock/mock.py); crash dialog GitHub form; r670 against r666 G-code time on a quiet PC.
- Realistic plates (option, off by default, a08207b0): the user wants more time with it before deciding on the default. Known weak spot: a grey model on the grey Engineering plate. Unverified: switching it live in Settings, with a model on the plate on a real GPU, speed on old tablets and the TV box, shimmer while moving, badges, selection glow, plates of different types, view from below. 7-8 bed models without a sheet at z 0 colour only the printable area.
- Blitz 10 leftovers: not device-checked: MakerLab exports, recentring when the printer changes while another tab is open, long prepare (> 10 s) dialog.
- Blitz 11 leftovers (2026-12-21, r618), not checked: 3DFP profile import (needs the user's OK to tick the site's printer-damage liability box); Bambu / Orca Cloud sign-in (user's accounts); MCP over TCP (only port 8765 = the user's); web links on WSA (open the PC's browser); timer-started blob.
- Blitz 12 not covered (2026-12-22, r620, all four fixes PASS on WSA): tab underline after restoring a code design.
- Crash report: works on WSA (9decd19f). Open: does a real ANR (not a stopped process) carry the main-thread stack? (Claude, 2026-12-24)
- Blitz 9 leftovers, findings: the N and Q fixes landed in blitz 11; device checks are in PLAN-BLITZ-11.
- Blitz 9 user decisions: branches b9-p (slicing speed), b9-r (rebuild mesh), b9-y (WIP); should Stop calibration bring the old project back (the next auto-save overwrites the kept session)?
- Models tab, Thangs + Cults3D (added in 5faa795f, blitz 10): real sign-in and download on each site not confirmed in the log.
- (user 2026-12-13: not urgent) Bed model look round 2: make it look like the real printer (per-vendor body/plate colours, Bambu bbl-3dp-logo.svg on the bed front, PEI-like plate texture by bed type). Vendors ship bed_texture files (bbl-3dp-logo.svg, Prusa mk4.svg/mk4s.svg/coreone.svg, ~40 others in src-orca/resources/profiles/<vendor>/). Debug knob committed: debug builds read filesDir/bedlook.txt "r g b contrast rim alpha" (Viewport.kt, PlateRenderer.bedLook, Shaders BEDMODEL_FS). Round 1 A-G flat colours all MEH (ANSWERS 62). r601 renders aligned but faint.
- (user 2026-12-13) Every listed printer bed: hatch, clip and arrange areas are in (638d8aeb, 1e8e2fa5; history: archive "blitz 7"). Round beds: picks, framing, shadow and parts in the corner follow the real outline since blitz 25 (shadow outline PASS on the phone, r679; picks and corner parts not run). Not looked into: `wrapping_exclude_area`, `color_bed_exclude_area`, `parallel_printheads_bed_exclude_areas`. Hatch look (4 mm, grey) is a guess. "HD" plate scrape: not now (user 2026-12-13).

## Core, waits on the UI direction
- [Opus] Sculpt + symmetry: the gate feature (SIGNOFF S-05).
- OrcaMesh edit M1-M4: built; only SIGNOFF S-17 open.
- [Opus] Assemble A3 cut suggestion (designed, uncoded) and A4 connectors: hold until the CAD scope audit.

## For outside testers (needs a real printer, TV, phone or pen device)
- Printer: SIGNOFF S-15 (Device tab controls, paint depth print, fan hold, Extrude F150, G6/G7 checks, Sync swatch, 3MF in desktop Orca).
- Printer: net fixes never tried on real hardware (port 322 camera, signed prints, Moonraker 7125 probe, Duet cancel). A not confirmed command makes polls wait up to 20 s, a slow Duet pause up to 3 min; a cancelled upload can leave a partial file on the printer.
- Printer servers (blitz 25): checked against a real Moonraker + Klipper and a real OctoPrint with virtual printers. Not checked: PrusaLink against a real one, nginx in front, HTTPS, a real printer. OctoPrint: no webcam, no start of an uploaded file. PrusaLink file name is keyed by job id, so a restarted printer that reuses ids can show the old name.
- Skip one object of a running Klipper print (blitz 25 SKIP): fixed 5f5443ae + c6c5a260, passed against a simulated Klipper + Moonraker. Needs the slicer setting "Exclude objects" (off by default). Not checked: the UI on a device, D-pad focus, a real print. No MCP tool.
- G-code validity check (object outside an extruder's reach, height, filament limits): the engine runs it on every export, but the app never reads `gcode_check_result` or `limit_filament_maps` (grep of android/, 2026-12-29). Show the warnings, or skip the check.
- Moved from the handoff 2026-12-29: Blitz 8 updater (`PLAN-BLITZ-8.md` Run log); Blitz 12-13: byte compare of the FW preview file, PrusaLink camera only mock-tested; BX (branch b13-BX 5759ce15) goes in only after its look/speed check; Spoolman.kt bug (branch b9-y, PLAN-BLITZ-13); research pass 3 candidates (`NOTES-next-level-research.md`).
- Blitz 25 leftovers (2026-12-27, NOTES-b25-phone.md, NOTES-b25-shield.md): D-pad to Slice / Cancel, the "more" arrow and from the divider passed (r689, SHIELD, 2026-12-28); left: a held OK from a real remote not tested, Left from Slice can land on Undo instead of the last tool after a fresh edit; slice calls 2-4 s longer on r679 than r677 on the phone but shorter on SHIELD, cause unknown; coloured specks in the still preview (seen on r677 only, not reproducible at will): likely cause fixed 79b7f6ea, unverified; not run because they need taps: G-code text, graphics-memory card, "1 object outside the plates" wording, Add plate. `orca-vd.sh start` lights the phone's main screen for about 10 s: find a way that does not wake it.
- Printer, fixed, needs a real send or print: G-code save during a send, a slice ending during a send, a window reopened during a print, the print notification (blitz 17).
- Printer, fixed: two printers with a web page, camera and polling stopping in the background, the closed printer message after a Wi-Fi gap, the error of a refused command, status kept 15 s after a missed poll, address rules in the Connection dialog.
- TV: number fields open the on-screen keyboard only on OK (544ebbfc, checked on a TV r631, NOTES-b16-dev.md). Left: its Done key closing the keyboard needs the TV screen on (ask first).
- Phone: long slice with the screen off (wake lock 5094bfd7).
- Phone: G lead (draw 12 of 20 box triangles while moving) needs a look comparison.
- Pen device: palm rejection, pen buttons/eraser, S Pen pressure (built, UI checked on the VD); session when the user says.

## Needs a user decision
- Upstream PR for patches 0002-0004: no go yet.
- AppBackup.kt:39 PREFS = app_settings only (T-007): should export include `secure_settings`?
- Cut list of 2026-10-28 NOT approved (waits on the lighting review): corner resize gate, pie menu / stylus, view cube, PanelEdge/OpenSCAD grip fling, mismatch guard, SHIELD sign-ins, element blocker, EGL loss, nozzle match, Muse Task 12 JNI leftovers. Features and code stay as they are.
- Cut-tool options "Flip upper part" / "Lay on cut face", and push/pull (fold into resize or remove).
- Ideas parked pending the user (all user ideas): off-LAN camera, AI print-failure watch, HD plate extras, proportional slider mode.

## Known limits
- Real keyboard Ctrl+1 = system hotkey; inactive-plate double tap re-frames (fine); badges ~23 dp at plate zoom; HMS texts fetched at runtime; Flatpak, upstream bump, obn follow-ups: archive.
- Audit-phase items (no action here): Handy/MakerWorld study, Chromebook Play listing, colour icon set, mobilecad takeaways, Draco decoder (not started), VR/Quest input (VR agent backlog).
- History holds a LAN address in old commit cf75a81 (HANDOFF.md, now in main via PR #84); rewrite needs a force-push of main: user decides (told 2026-11-12). Also: check PR checks before `gh pr merge`.

## Blitz 2026-12-03 leftovers
- Unchecked on a device: T-005 Cancel during a huge slice's preview.

## Blitz 3/4 (2026-12-10) leftovers
- H2 face-pick outline not device-checked (Compose overlay invisible to shots/tree).
- D8 not run: the close() flush dialog (needs a shape design with a slow render).

## Blitz 16 (2026-12-22) leftovers
- Not device-checked: whether `rowKeys` (ScrollFocus.kt) is needed with the keyboard closed.
- Known limits: an AI client's disconnect during a confirmation is not detected; arrange ignores filament Z shrinkage; the McpTools / FileController wiring has no unit test. Round-bed tower checked on a substitute round bed only.

## Blitz 17/18 (2026-12-23) leftovers
- Not run on a device: rotate the device with a sweep path open; Align in a focus room is not reachable (one copy).
- Not run from blitz 17: Home during the update install prompt, relaunch from Recents, crash record filter; touch checks for the render fixes; plugin page.
- The Device tab and the print monitor follow one printer at a time.
- Backup restore merges presets but replaces the preferences completely. The open session keeps its own newer preset values as unsaved edits after a restore.
- MCP: batch requests of 2025-03-26 clients are not supported.
- A 180 mm cube at 0.1 mm with 40 % gyroid still needs too much memory. Patches 0011-0014 cut a move from 96 to 68 B (peak 6.6 GB on a 120 mm cube at 0.08 mm, about a third less); more needs streamed `moves`.
- Decision: a group's position axis that follows a slider, when one of its shapes grows by another slider: unlink the axis, change the slider, or leave as is (now: as is, GroupPickTest).
- Fixed, unverified on a device: Orca Cloud sign-in policy links (1cc85c06), Bambu sign-in new-window links (c8256340). Both open the browser.
- Decision (asked 2026-12-24): hide the Multimaterial page with one filament on non-Bambu printers, as the desktop does (Tab.cpp:7735)?
- Blitz 22, not run on a device (Claude, 2026-12-24): the filled-in GitHub form (never submit), filament or plate change and re-slice during a save, `.gcode.3mf` with two filaments or plates, close and reopen with a large project, a queued Moonraker job.
- Blitz 24, 7ddd6146, files dragged in from another window: a file from the Files app lands on the plate (WSA, 2026-12-25). Not tried: over a web page, several files at once, a real split screen or Chromebook; a drop onto an open dialog is refused (known limit).
- Blitz 24, d538a39b, bed strips one nozzle can't reach: right on WSA for H2D, X2D, H2C, SeeMeCNC Artemis and P1S. Imported preset that changes the areas, tap beside a round bed: fixed in 478c885f, unverified.
## Blitz 19 (2026-12-23) leftovers
- Connection dialog: Save is disabled while the IP is empty. Left on purpose: enabling Save alone only leads to "not connected"; a cloud-only connection needs its own path and a printer with an account to test it.
- `answerAlert` may act on a status up to 15 s old.
- [Opus] Very large slice on a 3 GB device: full plates one after another and a re-slice in Preview pass (r688, SHIELD, 2026-12-28), but memory peaks at 1205-1310 MB and r687 was killed from 1321 MB: thin margin, what is left is slicer heap (about 1040 MB). Open: 100x100x200 at 0.1 mm still dies in the G-code export, 1167 of 1999 layers written (PSS about 1460 MB; r704, 2026-12-28); the too-many-moves card with a real plate over the limit not seen; 60x60x300 mm block at 0.08 mm passes with r704 (r702 killed), peak 1255 MB; the highest point at 60x60x200 is now the preview loading (1157-1209 MB, about 400 of it the mapped preview file, which the system can drop: no action). Auto-slice was on again at the first launch after the hidden display started (seen once, r704, not looked into); frame time of the Tegra wait in the app; nothing is released while the app is in the background
- Preview, second plate: MCP `preview_set` brings an out-of-view plate on screen (passed, r694/r695); a tap on the plate chip leaves the camera alone (user decision 2026-10-15)
- Preview and slice-card fixes, not run on a device: drawn again after a real GL context loss (none could be provoked on SHIELD, r690; a new renderer draws everything); too-many-moves card after an A-B-A plate switch (limit not reachable there); File menu Save and the file picker after a tower change, and a project made for another printer (r695, not run). Picking the current filament or printer preset again in the UI (r696, not run). Fit notice and its button, auto-orient of all objects (r698, not run). Idea: auto-orient uses the engine's default parameters, the desktop its min-area option and the support threshold angle. An object setting changed after slicing plates with copies: not run (no MCP tool, r702). Undo / redo of a move drops the slices of every plate (r702, as before). Repair and then hollow a crossing part: not run (no MCP repair tool). Known: a paint or mesh edit on any plate clears the error card of any plate. Also: one ANR on the hidden display ("no focused window", main thread idle, r687)
- Bambuddy (asked 2026-12-25): its page is a second tab on Bambu connections (optional address in the connection dialog); PASS on WSA against its demo server (r665/r666). Limits: switching tabs reloads the page; no real server or printer tried. Later idea: a "Bambuddy" connection type that sends the sliced file to its library or queue over its API (API not checked; routes library.py, print_queue.py). Untested: its virtual printer as a normal Bambu LAN connection.
- Closing the window during an upload cancels the rest of the send: no history entry or print monitor even if the printer started (Duet review 5; store runs on the view model's scope, AppViewModel.kt:37). User decision: keep sends in the app scope?
- Slice warnings (G-code outside the bed or nozzle reach, collisions): the app only warns, the desktop also blocks Print. User decision.
- Duet review 5's 21 fixes that hold by reading still lack their one device step: table in `DUET-REVIEW-5.md`.
