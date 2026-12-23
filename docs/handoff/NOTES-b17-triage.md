# Blitz 17 triage: backlog bullets vs. later evidence (2026-12-23)

Read-only pass over HANDOFF-BACKLOG.md ("Workable now", "Known limits", all "... leftovers" sections). Sources: HANDOFF-ARCHIVE.md, HANDOFF.md, PLAN-BLITZ-1*.md, NOTES-b1*.md, `git log --oneline -400`, and android/app/src/main/java. No builds, no devices, no backlog edits. DONE only where the evidence names the same thing.

Format: status | first ~8 words of bullet | evidence

## Workable now
PARTLY | Blitz 9 leftovers, device checks (2026-12-19, r610): a real preset import | PLAN-BLITZ-9.md:101 "preset file asks, Cancel deletes it" PASS; same line "Not run: importing a real preset"
OPEN | Blitz 9 leftovers ... real update download/signer/install prompt | PLAN-BLITZ-9.md:101 "Updates > Check now says up to date" only; "Not run: ... a real update download"; :89 "Untested on a device: real check/download, signer check, install"
OPEN | Blitz 9 leftovers, code: AppBackup.kt:39 `secure_settings` (user decision) | AppBackup.kt:39 still `listOf("app_settings")`
PARTLY | Blitz 10 leftovers: not device-checked: MakerLab exports, recentring | recentring PASS: PLAN-BLITZ-10.md:29 "camera recentres (H2D 175,160; A1 mini 90,90 after a tab trip)"; MakerLab export and long prepare dialog "NOT CHECKED": PLAN-BLITZ-12.md:24
PARTLY | Blitz 11 leftovers (2026-12-21, r618), not checked: 3DFP profile import | PLAN-BLITZ-11.md:65 "NOT CHECKED: 3DFP profile import, Bambu sign-in dialog, system file picker"; Orca Cloud sign-in code fix 167022c4 "Only the Orca Cloud sign-in page itself can complete a sign-in"; wake lock 5094bfd7 committed but device check open (PLAN-BLITZ-11.md:26)
PARTLY | Blitz 12 not covered (2026-12-22, r620, all four fixes PASS): multi-file picker | tab underline PASS: HANDOFF-ARCHIVE.md:5131 "tab underline (one path) ... all PASS on WSA"; a3275e19 "the editor's tab underline follows the shown tab after Restore"; multi-file picker: no evidence
OPEN | ANR once on WSA after a very heavy Slice all (1.1 GB) | only the trace note (HANDOFF-BACKLOG.md:12); no ANR/glGetShader fix in log or source
PARTLY | Blitz 12 leftovers: opening a project from Recent/Open asks "Open project?" | unsaved line: AppScaffold.kt:683 adds `open_or_import_unsaved` ("The current project has unsaved changes.", strings.xml:242); Scale: a3275e19 "Group Scale % stops at 10000" and ShapeController.kt:1024 MAX_GROUP_SCALE = 10000.0 (cap only; 10150 -> 10000 clamp still silent)
OPEN | Blitz 9 leftovers, findings: G lead (draw 12 of 20 box triangles) | nearest candidate is BX "draw 12 triangles per bead" (PLAN-BLITZ-13.md:33 "BX done 5759ce15 (compiled; hold until look/speed check)"), not in main log; wording not the same
OPEN | Blitz 9 user decisions: branches b9-p (slicing speed), b9-r, b9-y | PLAN-BLITZ-9.md:77,82 "Waits for user OK"; no later decision found
PARTLY | Models tab, Thangs + Cults3D (added in 5faa795f) | site tabs PASS: PLAN-BLITZ-10.md:25 and :29; real sign-in and download per site: no evidence
PARTLY | (user 2026-12-13: not urgent) Bed model look round 2 | d9016c35 "Draw the vendor's bed_texture (SVG/PNG) on the plate"; PLAN-BLITZ-9.md:97 "bed textures right"; look verdict not in log
PARTLY | Every listed printer bed: blitz 7 B1 + B2 | PLAN-BLITZ-11.md:45 "B1, B2 (P1P), K all PASS on r614"; still open: plateAt uses the bbox (PlateRenderer.kt:487-495 xs.min()..xs.max()); DeltaMaker 2 / Kobra 3 shots not taken
OPEN | (2026-12-08, B2) MultiSelect/MenuTree `object.details` route untested | NOTES-b16-dev.md:78 "Object details page | NOT RUN"
DONE | Group Scale % field seen only in unit tests | HANDOFF-ARCHIVE.md:5131 "Scale cap 10000: all PASS on WSA" (r620)
DONE | Muse readers (meshopt, 3DS, DAE, FBX) and quantized glTF | 6b27b95c "Import 3DS, FBX and Collada, and read meshopt and quantized glTF"; ccd8b8a0 "Harden the model readers"
OPEN (coordinator: the archive says "not driven on the device") | Device run of the T-044 review fix (left over from batch 4) | HANDOFF-ARCHIVE.md:4495 "T-044 batch 4 review gate (device-checked: debug build on the WSA VD, smoke.sh 8/8)"; review fixes named there
DONE | Release smoke: smoke-rel.sh = smoke.sh for the release package (PKG option) | smoke.sh:3 "PKG selects the build ... PKG=<REL> (or smoke-rel.sh) runs the release package", smoke.sh:21 `PKG=${PKG:-$REL.debug}`

## Core / Needs printer / Needs decision / Needs pen (not in scope, not triaged)

## Known limits
OPEN | Real keyboard Ctrl+1 = system hotkey; inactive-plate double tap | limit statements only; no fix evidence
OPEN | Audit-phase items (no action here): ... Draco decoder (not started) | no action item; no Draco commit in log
PARTLY | smoke.sh step 8 failed once of 3 on 5bcef51 | later smokes 8/8: 57490140 "r607 smoke 8/8", PLAN-BLITZ-11.md:60 "r616 smoke on WSA 8/8 PASS"; no recurrence named, no root-cause commit
OPEN | smoke.sh `plate_undo` flaked once in 4 runs | no fix or root-cause commit named

## Blitz 2026-12-03 leftovers
DONE | (FIXED blitz 2, source-checked) Push/pull: after an arrow drag the label | PlateView.kt:740 `faceD = faceArrow?.d ?: 0f` and :1147 reset; dc136d9d "Push / pull label counts travel from the face"
PARTLY | Unchecked on a device: A1 nearest-free-spot, Duplicate, A4b wrap, close() flush dialog, T-005, Assemble "Update on plate" | A4b fix in source: 12c8e2a8 "Fit check no longer reports a mid-height mesh origin as below the bed"; "Update on plate" still open: SIGNOFF-CHECKLIST.md:39 "S-22 Assemble extras: Update on plate"; others: no device evidence
DONE | (L1: already enabled=false on every button; closed) Undo/Redo dimmed look | ModeStrip.kt:108 `enabled = canUndo`, :113 `enabled = canRedo`
DONE | `smoke.sh` (PKG option) + `smoke-rel.sh` untracked in the tools repo | `git ls-files` in ~/orca-android-tools lists smoke.sh and smoke-rel.sh; smoke-rel 8/8 on r608 (PLAN-BLITZ-9.md:97)

## Blitz 2 (2026-12-04) leftovers
OPEN | Feature levels: `setFeatureLevel` drop branch is unreachable from the UI | AppViewModel.kt:597-606 unchanged; kept as a guard by design
DONE | Feature levels, user call: View > Bounding box shows at Simple | 8d496071 "Simple level: the bounding box starts off until the user picks a selection style"; AppSettings.kt:290 "Simple leaves the bounding box off (ANSWERS 61)"
OPEN | Test gotcha: `pm clear` on the debug app revokes POST_NOTIFICATIONS | doc-only; no fix evidence

## Blitz 3/4 (2026-12-10) leftovers
OPEN | Patch 0011 (C1 hardening, optional) | no patch-0011 commit in log; only 0c34a3ab "C1 cancel passes on r607"
OPEN | H2 face-pick outline not device-checked | HANDOFF-ARCHIVE.md:4576 names only the unit test FacePickStaleTest
DONE | DONE 2026-12-13 f39e7825 (sketch_set / setPath / same-mode revolve keep scale) | f39e7825 "Keep a resized sketch box's scale in sketch_set, setPath and same-mode revolve"; PLAN-BLITZ-11.md:39 "sketch keeps its scale PASS (r614, SHIELD, MCP)"
PARTLY | D8 not done: OpenSCAD typing, Measure ring-to-ring, bad-session bar, close() flush dialog | Measure ring fix in source: 6882c4d2 "a click on a second ring no longer picks up the first ring's centre"; device check open (PLAN-BLITZ-11.md:45 "two different concentric rings" not checked); other three: no evidence
OPEN | Tools repo commits 1074a33..fb76c30 not pushed | `git branch -r --contains fb76c30` in ~/orca-android-tools is empty

## Blitz 16 (2026-12-22) leftovers
PARTLY | TV number fields open the on-screen keyboard only on OK | 544ebbfc "On a TV, number fields open the on-screen keyboard on OK, not on focus"; c671478a "TV number fields checked on r631"; still open: Done key closing the keyboard (NOTES-b16-dev.md:101), other fields open on focus (PLAN-BLITZ-17.md:10 FOCUS "[ ]")
OPEN | Not device-checked: D-pad on the object details page, prime tower X / Y dialog | NOTES-b16-dev.md:78 and :98 "NOT RUN"; PLAN-BLITZ-16.md:37 rowKeys need "was not tested"
OPEN | `scrollingFocus` is only on the Prepare panel | PLAN-BLITZ-17.md:10 FOCUS item unchecked; 50560bb1 / a74f215e touch Prepare only
OPEN | Known limits: an AI client's disconnect during a confirmation is not detected | PLAN-BLITZ-16.md:25 "A client disconnect is not detected"; round-bed tower still only on a substitute bed (NOTES-b16-dev.md:13)

## Recommended next step
Move the DONE lines (Group Scale % field, Muse readers, T-044 review fix, smoke-rel PKG option, push/pull label, Undo/Redo enabled, bounding box at Simple, f39e7825 sketch scale, FIXED blitz 2 push/pull) to HANDOFF-ARCHIVE.md with their evidence, and trim the PARTLY lines to the still-open part. Then the only open device checks left are the r620/r631 items (preset import, update download, MakerLab export, long prepare dialog, 3DFP import, Bambu/Orca sign-in, object details page, prime tower X/Y dialog). Ask the user about secure_settings (AppBackup.kt:39), the b9-p/b9-r/b9-y branches and the repo move before doing anything there.
