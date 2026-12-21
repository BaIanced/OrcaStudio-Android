# Blitz 10 (2026-12-21, start 15:07, 5h 2 % / wk 24 %), build mode, base 762eec36

## Rules for every agent
Own worktree + branch b10-<id> from 762eec36; commit there only, never push/merge. Rules in .claude/blitz-project.md. Edit only your owned files (new files fine). Compile with compileReleaseKotlin before committing. English only, never values-de. No devices. Report < 20 lines: commit, cause file:line, fix, test result, untested. Time box 25 min.

## Wave 1
- [x] S sonnet/high: Models tab: add Thangs and Cults3D sites + "Add your own site" (name + address beside built-ins; same open rules). Owns ui/models/*, strings (values/). Done when: compiled, sites in the list, custom sites persist.
- [x] U opus/high: Undo after opening a project over a calibration test brings test objects back without their settings: fix. Owns calibration + undo/session code it finds (not ui/models). Done when: compiled, unit test if feasible.
- [x] C sonnet/medium: camera stays at the old bed centre after a printer switch: recentre. Owns camera/3D view Kotlin. Done when: compiled, cause named.
- [x] K sonnet/low: `user:password` hint in the printer key field. Owns that dialog file only. Done when: compiled.

## Wave 2 (after S)
- [x] W opus/medium: web download hardening (download without a tap, bridge from iframes, base64/blob size cap). Owns ui/models/ModelsScreen.kt, net/ModelDownloads.kt.

## Run log
- 15:08 launched S ae164c07de3313bda (b10-s), U a7e47aa20a64fa033 (b10-u), C a2ade9e4aa57c0f45 (b10-c), K a2f23c6700195c688 (b10-k), all in worktrees from 762eec36.
- 15:09 K done (26k tok): hint under the key field, cherry-picked; compiles in its worktree. Push waits for the next batch.
- ~15:14 U done (62k tok): opening a project over a test clears Undo/Redo; cherry-picked. Local compile hit a Gradle lock, retry pending.
- ~15:14 PAUSED for a CLI update. Resume: compileReleaseKotlin, privacy scan, push, dispatch CI. S (b10-s) and C (b10-c) were still running; if lost, read `git log 762eec36..worktree-agent-<id>` in .claude/worktrees and cherry-pick. Then W (opus/medium).
- 15:18 RESUMED (5h 7 % / wk 24 %). S and C agents ended with the CLI restart. S had committed 4e515a13; C's finished edit was uncommitted (cause: PlateRenderer.setBed kept the old camera target on a new bed shape). Both integrated, compileReleaseKotlin passes on the work branch.
- 15:20 pushed c21a5086, CI run 50913015576. Launched W a5d8567e1a808cc5e (opus/medium, branch b10-w from 63b7fb2b, own worktree).
- Device checks for this build (WSA): site tabs + add/remove own site; switch printer -> view recentres; open a project over a calibration test -> Undo unavailable; key-field hint.
- 15:27 W done (96k tok, c120a632): tap gate (10 s, else asks), per-page bridge key, 64 MB cap on page-made files; compiles + unit tests pass on the work branch. Left: iframes can still pass orcaNative a huge string (needs androidx.webkit). Run 612 replaced by a new one with W.
- W device checks: 3DFP export, Printables download, page that downloads on load -> asks, iframe calling orcaNative -> ignored, blob > 64 MB -> message, element picker, infinite scroll, MakerWorld open + printer chip.
- r613 on WSA PASS: site tabs, add/remove own site (bad address refused), untapped download asks and is refused after Cancel, iframe calls ignored, 66 MB blob refused with a message, tapped 3DFP export, Printables download, infinite scroll, element picker opens.
- r613 FAIL: C, camera target stayed 128,128 on H2D / A1 mini (the view had a restored camera, so no lastFrame). Fixed in PlateRenderer.setBed + Viewport savedBed; needs a re-check on the next build, also with the switch made after visiting another tab.
- Small leftovers: the "Download this file?" dialog shows a blob's internal ID instead of its file name; a .bgcode download is saved as .stl and fails with a vague error.
- r613 PASS: key-field hint (Creality printer); opening a project over a Temperature test -> "nothing to undo / redo", project intact. Fix for C pushed 65b9c92d, CI run 50918980385 (r614). App's FileProvider "out" = cache/out.
- r614 on WSA PASS: camera recentres (H2D 175,160; A1 mini 90,90 after a tab trip; A1 128,128), own site survives an update + restart, MakerWorld "Open in Bambu Studio" opens without the extra dialog. Not exercised: printer changed while another tab is open; MakerLab exports.
- 16:06 CLOSED. r614 also installed on SHIELD and phone. End usage 5h 13 % / wk 25 %.
