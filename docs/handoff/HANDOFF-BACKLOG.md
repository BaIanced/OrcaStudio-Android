# Backlog (open work only). Grep, do not read up front.
Rules: ONE line per item: what is open + who last checked, build, when. No commits or run IDs; history goes to HANDOFF-ARCHIVE.md
(old lines: heading "2026-11-12 Backlog triage T-013"). Verified items move to the archive. User feel items live in SIGNOFF-CHECKLIST.md.
Tags: [Opus] = hard native/math/design; untagged = Sonnet is fine. User 2026-10-15: do NOT bring up the X2D again.

## Workable now
- Blitz 9 leftovers, device checks (2026-12-19, r610): a real preset import (adds a preset, ask first); D1 + D2 lists in PLAN-BLITZ-9.
- Preview over 2 GB or over the graphics memory: a card with the reason (blitz 25), not seen on a device (not provoked on r727, 2026-12-30). Mapping it in parts: not done.
- Blitz 24, not run: r670 against r666 G-code time on a quiet PC.
- Realistic plates (option, off by default, a08207b0): the user wants more time with it before deciding on the default. Known weak spot: a grey model on the grey Engineering plate. Passed on the phone (r733, 2026-12-30): live switch, mixed types, badges, selection, from below. Unverified: speed on old tablets and the TV box, shimmer while moving. Faint: inactive plate numbers in the switcher over a light plate at 20 % control opacity. 7-8 bed models without a sheet at z 0 colour only the printable area.
- Next build, device checks (31 Dec, code): MakerLab STL export opens (3MF passed on r744). The device steps of DUET-REVIEW-9 (section 2, printers), -14 (section 6), -10 (section 3, mostly printer), -11, -13, -8, -12, -15, -16 (section 2; 3 and 9 passed), -17 (section 3; 1-3, 5-7, 9, 10 passed), -24 (section 3; most passed), -21 (section 4; 6-9 left), -28 (section 3), -22 (section 2), -25 (section 4), -23 (section 2), -29 (section 3, only step 10 left: needs a proxy), -18 (section 4) and -19 (short lists in the archive, "Duet review(s) ... taken over"); and a send of plate 1 while the slice of plate 2 ends sends plate 1.
- Found by the Duet reviews, not fixed: 10: `auto_bed_leveling`, empty slots. 22: user decision on plugins after sign-out. 13, 8, 12, 15, 19: same archive headings. Device steps of TASK 33: archive.
- User decides (31 Dec): design ideas A-E in DUET-REVIEW-18 section 5; per-plate settings of desktop projects are dropped on open and save (DUET-REVIEW-17 section 5); Repetier-Server with several printers: a Print goes to the first one (DUET-REVIEW-9 section 4); printer edits in a desktop project (also its template G-code) are dropped without a word: ask on open "Use / Keep mine" (suggested), or only say so.
- Blitz 11 leftovers (2026-12-21, r618), not checked: 3DFP profile import (needs the user's OK to tick the site's printer-damage liability box); Bambu / Orca Cloud sign-in (user's accounts); MCP over TCP (only port 8765 = the user's); web links on WSA (open the PC's browser); timer-started blob.
- Crash report: works on WSA (9decd19f). Open: does a real ANR (not a stopped process) carry the main-thread stack? (Claude, 2026-12-24)
- Blitz 9 user decisions: branches b9-p (slicing speed), b9-r (rebuild mesh), b9-y (WIP); should Stop calibration bring the old project back (the next auto-save overwrites the kept session)?
- Models tab, Thangs + Cults3D (added in 5faa795f, blitz 10): real sign-in and download on each site not confirmed in the log.
- (user 2026-12-13: not urgent) Bed model look round 2: make it look like the real printer (per-vendor body/plate colours, Bambu bbl-3dp-logo.svg on the bed front, PEI-like plate texture by bed type). Vendor bed textures, debug knob and round 1 verdict (all MEH): archive "Backlog trim 2026-12-29".
- (user 2026-12-13) Every listed printer bed: areas are in. Not checked: the clumping strip's hatch look, prime tower placement, OrangeStorm Giga, the same-printer pick in the UI. Hatch look (4 mm, grey) is a guess. "HD" plate scrape: not now (user 2026-12-13).

## Core, waits on the UI direction
- [Opus] Sculpt + symmetry: the gate feature (SIGNOFF S-05).
- OrcaMesh edit M1-M4: built; only SIGNOFF S-17 open.
- [Opus] Assemble A3 cut suggestion (designed, uncoded) and A4 connectors: hold until the CAD scope audit.

## For outside testers (needs a real printer, TV, phone or pen device)
- Printer: SIGNOFF S-15, left after the real print of 2026-12-31: moving the axes, Extrude F150, setting temperatures and the fan by hand, paint depth print, G6/G7 checks, 3MF in desktop Orca.
- Printer: net fixes never tried on real hardware (port 322 camera, Moonraker 7125 probe, Duet cancel). A not confirmed command makes polls wait up to 20 s, a slow Duet pause up to 3 min; a cancelled upload can leave a partial file on the printer.
- Printer screen froze after the 2026-12-31 cube print (user; archive "Printer screen frozen"): waiting for the power cycle result; before the next real print, ask, and watch the screen during pause / speed.
- Printer servers (blitz 25): not checked: PrusaLink against a real one, nginx in front, HTTPS, a real printer (limits: archive "Backlog trim 2026-12-31, second").
- Skip one object of a running Klipper print (blitz 25): not checked: D-pad focus, a real print (same archive heading).
- Blitz 25 leftovers (NOTES-b25-phone.md, NOTES-b25-shield.md): held OK from a real remote; Undo focus after Left from Slice; slower slices on r679; coloured specks (same archive heading).
- Printer, built b7fe5299, not run on a device: a note under the speed chips says a tapped speed waits (max 15 min; lost when leaving the tab). Needs a real print.
- Printer, fixed: two printers with a web page, camera and polling stopping in the background, the closed printer message after a Wi-Fi gap, the error of a refused command, status kept 15 s after a missed poll, address rules in the Connection dialog.
- Phone: long slice with the screen off (wake lock 5094bfd7).
- Phone: G lead (draw 12 of 20 box triangles while moving) needs a look comparison.
- Pen device: palm rejection, pen buttons/eraser, S Pen pressure (built, UI checked on the VD); session when the user says.

## Needs a user decision
- Duet reviews (2026-12-31): Undo across an opened project (14); a full storage leaves a cut-off G-code file (14); two-nozzle tray split, engine first (10); plugins get full app access without a warning at install (11); AI tools' "local network" listens on every network (11); the backup text promises printer connections and access codes that are not in it (11; see T-007 below); a dragged circular repeat moves the shape, not the circle's centre (13); left-handed FBX comes in mirrored (8); `cache/downloads` is never cleaned (8); picking another preset drops unsaved edits without asking, desktop asks (15); ranked layout ideas for Device, More and connections, and the darker light-theme orange (19, archive).
- Upstream PR for patches 0002-0004: no go yet.
- AppBackup.kt:39 PREFS = app_settings only (T-007): should export include `secure_settings`?
- Cut list of 2026-10-28 NOT approved (waits on the lighting review): corner resize gate, pie menu / stylus, view cube, PanelEdge/OpenSCAD grip fling, mismatch guard, SHIELD sign-ins, element blocker, EGL loss, nozzle match, Muse Task 12 JNI leftovers. Features and code stay as they are.
- Cut-tool options "Flip upper part" / "Lay on cut face", and push/pull (fold into resize or remove).
- Ideas parked pending the user (all user ideas): off-LAN camera, AI print-failure watch, HD plate extras, proportional slider mode.

## Known limits
- Archive "Backlog trim 2026-12-31, third": untested old blitz items, cloud sign-in links, audit-phase items. Archive "Backlog trim 2026-12-30": limits of MCP, backup restore, print monitor, hotkeys, very large cubes.
- History holds a LAN address in old commit cf75a81 (HANDOFF.md, now in main via PR #84); rewrite needs a force-push of main: user decides (told 2026-11-12). Also: check PR checks before `gh pr merge`.

## Blitz 16 (2026-12-22) leftovers
- Not device-checked: whether `rowKeys` (ScrollFocus.kt) is needed with the keyboard closed.

## Blitz 17/18 (2026-12-23) leftovers
- Decision: a group's position axis that follows a slider, when one of its shapes grows by another slider: unlink the axis, change the slider, or leave as is (now: as is, GroupPickTest).
- Decision (asked 2026-12-24): hide the Multimaterial page with one filament on non-Bambu printers, as the desktop does (Tab.cpp:7735)?
- Blitz 24, 7ddd6146, files dragged in from another window: a file from the Files app lands on the plate (WSA, 2026-12-25). Several files at once and over the Models page: PASS on the phone (r730, 2026-12-30). Not tried: a real split screen or Chromebook, mixed file types; a drop onto an open dialog is refused (known limit).
## Blitz 19 (2026-12-23) leftovers
- Connection dialog: Save is disabled while the IP is empty. Left on purpose: enabling Save alone only leads to "not connected"; a cloud-only connection needs its own path and a printer with an account to test it.
- `answerAlert` may act on a status up to 15 s old.
- [Opus] Very large slice on a 3 GB device: 100x100x200 at 0.1 mm passes on r712, thin margin (peak 1236-1306 MB); the too-many-moves card was only seen in the log; memory is not released in the background (archive "Backlog trim 2026-12-31").
- Preview and slice-card fixes, not run on a device: redraw after a real GL context loss (holds by reading; no safe way found to provoke one, 2026-12-30). Known, on purpose: a paint or mesh edit on any plate clears the error card of any plate. One ANR on the hidden display (r687).
- Bambuddy: a second tab on Bambu connections, passed against its demo server only; no real server or printer. Later idea: a "Bambuddy" connection type (archive "Backlog trim 2026-12-31").
- Print block (r730): a collision blocks Print on the phone; G-code outside the plate not provoked. Collisions keep blocking (user, 2026-12-31).
- Duet review 5: the fixes that hold by reading and still lack their one device step need touch, a second app or a real printer (2-12 passed; 1 can't be provoked): table in `DUET-REVIEW-5.md`.
- 3D view, seen once (2026-12-31, second phone, hidden display): after Done in the Shapes room with a shape, a black strip under the view: view and buffer 1080x1681, but the SurfaceView layer clip stayed at 1062x1322 (a size in between). 6 repeats fine; a panel drag repairs it. Check: `orca-android-tools/bounds.sh`.
- Open for the user: `gh variable set RELEASE_CERT_SHA256` (T-006); maybe delete the r580 prerelease; C-12 TLS pinning needs the user at the printer.
- GitHub: #96, #97, #100 wait for the reporters (2026-12-27).
- Slice warnings (`result.warnings`) go into the 3MF but the app never shows them; desktop's send dialog asks on nozzle hardness and, with timelapse on, the two timelapse ones (`SelectMachine.cpp:2870`); bed too hot is shown nowhere there either. Show as notes, not blockers (1 Jan, code).
- `view_gcode()` (`OrcaExtras.cpp:617`) doesn't set `s_IsBBLPrinter` from the selected printer as desktop does (`Plater.cpp:19036`): with a non-Bambu printer a foreign G-code may show as one layer (1 Jan, code only, not reproduced).
