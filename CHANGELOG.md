# Changelog

## 0.2.0

- OrcaSlicer base updated to 2.6.0-dev (commit `2aeb148`).
- The app is English only; the translation catalogs are no longer in the APK.
- In-app updater: checks GitHub for a new version, verifies the download and opens the installer.
- Plate: the vendor's bed texture, excluded areas (hatched) and round or odd-shaped beds are drawn;
  arrange keeps objects out of the excluded areas.
- Models tab: asks before importing downloaded presets and limits the download size.
- Moonraker: upload checksum, subfolder, print start, JWT login and clearer errors. PrusaLink:
  Digest login.
- A calibration test no longer overwrites the saved session while it is on the plate, and a failed
  session save is retried and reported.
- Cancelling a slice reacts sooner; measure picks a second concentric ring reliably.
- MCP server: new project, undo, redo and G-code export tools.

## 0.1.2

- Profile updates download only the files that changed (seconds instead of minutes) and run in
  the background while the app stays usable.

## 0.1.1

- The plate, presets and setting changes are saved when the app goes to the background and come
  back on the next start.
- Device tab: a one-line status bar above the printer's web UI instead of a side column, so
  Mainsail/Fluidd get the full width.
- The printer status says why it is missing instead of waiting forever; the preview says when a
  connection (web UI only) cannot receive prints.
- Filament colours are the same on the plate, in the G-code, thumbnails and saved projects.
- Fixes from testing: object settings no longer count the filament assignment as a change,
  OrcaSlicer's error messages and units are translated, back from a preset comparison returns to
  the preset, the settings search gets the focus, single-key shortcuts no longer fire in editors,
  projects are named after the first object.

## 0.1.0 — first release

First public version, based on OrcaSlicer 2.5.0-dev (commit `2769b12`).

- OrcaSlicer's slicing engine and all printer, filament and process profiles, running on the
  device; printers are chosen by vendor, model and nozzle.
- Full settings editor with the desktop's pages, modes and option rules; user presets, import,
  export and comparison; profile updates from the OrcaSlicer repository.
- Prepare: plates, arrange, auto-orient, lay on face, transforms, cut, split, simplify, repair,
  measure, undo/redo; modifiers, blockers, enforcers and negative volumes; per-object, per-part and
  height-range settings; painting of supports, seams, fuzzy skin and colours; variable layer
  height; pauses, filament changes and custom G-code; shapes, text and SVG.
- All calibration tests of the desktop.
- 3MF projects compatible with the desktop, STL export, G-code and `.gcode.3mf` export.
- Toolpath preview with layer and move sliders, colour schemes, statistics and G-code view;
  external G-code files.
- Printing via Klipper/Moonraker, OctoPrint, PrusaLink, Duet, Repetier, ESP3D, MKS and Bambu Lab
  LAN; the printer's web interface in the Device tab; progress notification.
- Tablet and phone layouts, light and dark theme, English and German.
