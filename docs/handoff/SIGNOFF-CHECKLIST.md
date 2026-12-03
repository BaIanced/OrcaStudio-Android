# User sign-off checklist (for when user testing resumes; reordered by value 2026-11-12)
Everything below is built and Claude-verified; only the user's feel is open. One line each: do it, say "ok" or what felt wrong.
Details: grep HANDOFF-ARCHIVE.md. Items 1-5 are the modeling gate (about 15 min).

## Modeling gate
- [x] S-01 (user OK r565 2026-12-02) Build: add shapes, move/turn/scale gizmos, multi-copy, repeated/nested groups.
- [!] S-03 (user 2026-12-02 r565: VERY broken, no detail; Claude to find bugs) Shape builder: W/D/H scrub, proportional lock, drag, rings, end-copy drag.
- [ ] S-04 Sketch Twist / Rise / Loft / Sweep; Bend / twist / taper; Smooth blend; Hull; truck holes preview, sculpt on cut part.
- [ ] S-05 Sculpt (More > Sculpt): brushes + symmetry.
- [ ] S-06 Snapping toggle/hotkey + smart guides + Center/Align.
- [ ] S-17 OrcaMesh edit M1-M4.

## Edge menu (Batch 8, run 43801779733; first turn on More > Experimental > Edge menu)
- [ ] S-23 Edge panel: pull it out from the edge handle, open submenus, scrub up/down; "Edge menu on the left" switch.
- [ ] S-24 Hold menu: long press empty space, slide to an entry, lift runs it; same tree as the panel.
- [ ] S-25 Shortcuts: pin a tool (pin button on a row), it shows in the dock, Undo snackbar, still there after a restart; long press the dock = edit mode.
- [ ] S-26 Sculpt brush strip: swipe left/right = brush, up/down = size (ring), fades after lift; feel of the step size, direction, buzz.
- [ ] S-27 Reshape hold menu: long press off the part (Brush / Mirror / Size / View / Undo / Done).
- [ ] S-28 Edge handle (r567): orange tab with a chevron, first-use hint; width / height / opacity sliders under More > Experimental > Edge menu and in the design panel Layout tab.

## Core feel
- [ ] S-14 Two-finger gestures (pan/zoom/pinch).
- [ ] S-07 Measure: snap highlight + loupe, 2nd-finger freeze, axis lock, mouse hover (steer verified r444; S Pen goes to the pen session).
- [ ] S-02 Parts menu: wheel, figure, peg, hinge, gear; size slider.
- [ ] S-11 Prepare tools: Check mesh markers, Hollow, cut-face options (open question: keep both cut options?).
- [ ] S-16 GOAT G1 coach strip, G3 shortcuts, G4 auto-slice text.
- [ ] S-20 STEP import; multi-plate Preview.
- [ ] S-21 Assemble A1/A2 + GLB/PLY/OFF import.

## Paint (one item; layout C modes, bands, fast strokes user-verified r453)
- [ ] S-08/09/10 Paint shop reopen + estimate line, extended paint tools, overhang tint, scrubber + region edits, guard plane (known odd, needs repro).

## Look
- [ ] S-12/13 Preview shading + layer scrub, camera-light slider, bead look, brim z-fight; Realistic render + materials; Godot items (Z lift dot, wireframe, orbit inertia, light direction).

## Other
- [ ] S-18 Bulk filament edit feel.
- [ ] S-19 Filament mixer redesign (check NOTES-upstream-2.5.md first).
- [ ] S-22 Assemble extras: Update on plate.

## Needs a printer (not now)
- [ ] S-15 Device tab motion/fan/speed controls, paint depth print, Sync swatch, G6/G7 real status, fan hold, Extrude F150.
