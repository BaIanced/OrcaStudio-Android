# Blitz 14: device checks on r621 (CI run 51003250689)

WSA was shut down by the user part way through; the rest ran on the TV box (hidden virtual display, TV asleep, driven over MCP).
r621 installed over r620 on the TV box and the phone: both Success. The phone got the install only (its screen was on, so no input).

## Ran on WSA before the shutdown
- UID check and basic Arrange (AR): PASS.
- MCP new_project on a dirty project asked Allow/Deny.
- 3DS import of the portalgun sample (same size as below).
- Left behind on WSA: b14_* files in Download, app not force-stopped.

## TV box results
OP
- Project file opened from outside with 2 objects: project-or-import question; Back keeps plates and objects. PASS.
- Restart with unsaved objects: restored, nothing asked. PASS.
- Importing a model onto an empty clean plate did not ask.
- NOT tested: Open, Recent, More > recent (need taps; no screenshots while the TV sleeps).

MR (three.js sample models)
| File | Size (mm) | Triangles | Result |
|---|---|---|---|
| 3DS portalgun | 1.89 x 2.19 x 1.04 | 4117 | imports; unitless, so tiny, no scale-up offered |
| DAE elf | 4679 x 4679 x 7254 | 14208 | upright; size follows the file's unit (metre); textured only; no scale-to-fit prompt |
| FBX Samba dancer | 1947 x 364 x 1805 | 55320 | PASS: upright, cm to mm correct |
| GLB facecap (meshopt) | 1.90 x 2.37 x 2.31 | 8042 | PASS: decodes, upright, faces front; tiny |
- Tiny two-part 3DS and DAE (black / beige): parts go to the matching slots and render correctly. PASS. DAE Y-up and cm converted correctly.

Finding (not fixed, cause not verified): a red/blue test model whose two parts both map to slot 4 (nearest colour) opened as one part with extruder 4 but rendered in the slot 1 colour. Guess: `MeshConvert.write3mf` writes only the part-level `extruder`; also write the object-level one when a single slot is used.

FW
- Preview renders after slicing (screenshot). Byte-identical comparison NOT done: no preview file or earlier baseline found.

AR extras
- Near-bed object (240 x 220 on 256 x 256): arranged to the centre. PASS. Slicing it with two filaments then failed with a clear "prime tower has no free spot" message.
- Second plate: import, arrange and slice worked.
- Print by object, 3 copies: slicing before re-arranging failed "too close"; after Arrange it sliced with no warnings. PASS. Setting restored (0 unsaved edits).
- Dual-nozzle: skipped, no such printer profile installed.
- Round bed and rectangular before/after comparison: not run.

## Cleanup
TV box: New project (empty), app force-stopped, virtual display stopped, port forward and test files removed. No presets changed, nothing printed.

## Recommended next step
Reproduce the single-slot colour finding (red/blue model, check the part and object `extruder` in the converted 3MF), then tap through Open / Recent / More > recent on the phone with its screen off.
