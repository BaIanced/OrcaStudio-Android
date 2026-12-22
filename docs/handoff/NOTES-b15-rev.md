# Blitz 15: review of 1f3aa713..6902d21e

Read-only. Everything comes from reading source: nothing was compiled, tested or run on a device.
K = `android/app/src/main/java/app/orcaandroid`. Issues already assigned to other blitz 15 agents are left out.

## Findings, ranked (all LOW)

### 1. FBX: large unwelded models under the triangle cap are now refused
- `K/core/FbxReader.kt:262` caps inflated data at 192 MB for the whole file (`:223-224`). Before, the cap was 256 MB per array.
- Double vertices with no sharing cost 72 + 12 bytes per triangle, so by calculation the cap is reached at about 2.4 M triangles (2.3 M with per-polygon materials). `MAX_TRIANGLES` is 5 M (`K/core/MeshConvert.kt:25`). The old limit allowed about 3.7 M. The comment "needs about 120 MB" holds only for welded meshes.
- Scenario: a 3 M triangle FBX exported with split vertices fails as a file that can't be converted, not as "too many triangles". Whether the old code got such a file through the heap is not known.
- Fix: raise the total to about 450 MB, or keep the cap and report it as "too large". The first needs a memory check on the phone.

### 2. The unsaved question can appear with nothing left to lose
- `withOverrides` sets `projectDirty` on a settings edit (`K/ui/PresetController.kt`, end of file). Saving the edits as a preset (`savePresetNow`, `:481-506`) or dropping them by picking another process preset (`selectPrintNow`, `:455-459`) does not clear it.
- Scenario: empty plate, change a setting, save it as a user preset, press Ctrl+N or open a project: the app asks about unsaved changes. One extra tap, no loss.
- Fix: track settings edits separately from scene edits, or accept it.

### 3. Preset and filament picks still don't count as unsaved
- `selectPrintNow` (`:455-459`), `setFilamentsNow` (`:467-476`) and `updateFilamentsNow` (`:264-270`) change the project without raising `projectDirty`.
- Scenario: save, pick another process preset, open another project: no question. Not a regression, and the presets themselves are not lost.
- Fix: raise the flag in the user-facing callers only, not in the restore path.

### 4. GLB: stray bytes after the last chunk fail the file
- `K/core/MeshConvert.kt:331` checks every chunk's length, including unknown chunks and anything of 8 or more bytes after the last one. Files with trailing junk used to load. Rare.
- Fix: stop reading at the total length in the GLB header, or once JSON and BIN are both found.

### 5. Prime tower search cost on round beds (not measured)
- `android/core/jni/OrcaScene.cpp:338-346` runs a Clipper `diff` per 2 mm grid point that is clear of the objects and closer than the best so far. When no spot fits the bed at all, that is every clear point, on each scene rewrite (`:723`) and slice.
- Scenario: a tower too large for a big delta bed could make edits slow. Rectangular beds skip the test (`:303`).
- Fix if it shows: first test the bed centre and skip the search when even that does not fit.

## Checked, no bug found
- **`projectDirty`:** its new callers are user or AI edits only. Startup, session restore and printer switches do not raise it (`selectPrinterNow` writes overrides directly, `applyScene(dirty = false)`). A reset with nothing to reset does not raise it either.
- **Slice notice:** the marker is written only for a slice the user waits for (`K/ui/SliceController.kt:74, :95`) and cleared in `finally` (`:140`) on success, failure and cancel, and on the app's own restart. A background slice writes none. A force stop or app update during a slice does show the notice, which is true.
- **Prime tower:** `move_box_inside_polygon` (`src-orca/src/libslic3r/GCode/WipeTower.cpp:1826`) returns no move when nothing fits, and the caller handles that. Its tolerance is stricter than `on_bed`'s, so its result passes. Rectangular beds keep the old placement. A tower that does not fit the bed but is clear of objects is left to validation, not called a clash.
- **Camera:** both list shapes are accepted, bad replies and non-http URLs are caught, cancellation is rethrown.
- **Single-slot import:** upstream does erase a lone part's extruder (`src-orca/src/libslic3r/Format/bbs_3mf.cpp:2410-2411`) and keeps the object's (`:2402-2408`), so writing it on the object is right.
- **Other reader limits** (OFF, PLY, 3DS, COLLADA, meshopt, glTF accessors, texture subsampling): no legitimate file found that they would refuse. All FBX array reads go through the unpacker.

## Not confirmed
- Real tower placement and slicing on a round bed, and the time of the search in finding 5.
- Memory use of the readers near the triangle cap.
- The reader and network tests were not read in detail or run.

## Merge verdict
**Nothing found in this range blocks the merge to main.** No crash, hang, wrong result or lost work was found beyond the known items being fixed in blitz 15. The C++ tower change is the least proven part, since this review could not run it.

## Recommended next step
Merge once the blitz 15 fixes are in and CI is green. Before a release, slice a two-colour model on a round-bed printer with the tower on. Finding 1 is the only one worth a small follow-up now.
