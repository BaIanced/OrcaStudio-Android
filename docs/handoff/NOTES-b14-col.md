# Blitz 14: single-slot import renders in the slot 1 colour

Verdict: **real bug, by code reading** (nothing was built or run). The import loses the filament; the 3D view is correct.
It is not only a display problem: the object really is assigned filament 1, so it would also slice with filament 1.

## Trace
1. `ui/FileController.kt:54-61`: passes the filament colours to `MeshConvert.convert`.
2. `core/MeshConvert.kt:111` (`slotOf`): nearest slot per triangle. Red and blue both landing on slot 4 is expected snapping when slot 4 is the nearest colour.
3. `core/MeshConvert.kt:126` (`write3mf`): triangles are grouped by slot, not by source part. Two source parts on one slot become **one** part. Expected by design.
4. `core/MeshConvert.kt:166-171`: writes `extruder` on the `<part>` only; the `<object>` gets only a name.
5. `src-orca/src/libslic3r/Format/bbs_3mf.cpp:2407-2411` (upstream, runs on every 3MF load):
   - the object has no extruder, so it is set to 1;
   - `if (mo->volumes.size() == 1) mo->volumes[0]->config.erase("extruder");` drops the part's 4.
   Upstream's rule is that a one-part object carries its filament on the object. Our file breaks that rule.
6. `core/jni/OrcaScene.cpp:883-908` (load) copies the object as is. `OrcaScene.cpp:676` sends type `100 + filament_of(...)`.
7. `core/jni/Thumbnails.cpp:39` (`filament_of`): part, then object, then first. It finds the object's 1 and returns index 0.
8. `render/Shaders.kt:327`: draws `uFilamentColors[0]`, the slot 1 colour, as told.

With two or more slots used, the loader's `else` branch keeps the part extruders. That fits the black / beige files passing.

## Scope
- Every format `MeshConvert` handles (glTF/GLB, PLY, OFF, 3DS, FBX, DAE) shares `write3mf`, so all are affected.
- Trigger: all coloured triangles snap to one slot, and it is not slot 1. This includes ordinary single-colour models.
- The device note says the part had extruder 4. After this load the part should have no extruder and the object 1. The 4 may have been read from the part name, which ends in the slot number (`MeshConvert.kt:168`), or from the 3MF. Not verified.

## Proposed minimal fix
In `write3mf`, after `cfg` is created and before the parts are appended:

```kotlin
// The loader drops a lone part's extruder and uses the object's (bbs_3mf.cpp).
used.singleOrNull()?.let { cfg.append("<metadata key=\"extruder\" value=\"$it\"/>") }
```

`bbs_3mf.cpp:2301` applies object metadata to the object config, so the object gets 4 and the filament picker (`PreparePanel.kt:585`, reads the object setting) shows 4 too.
No native change. Leave the multi-slot case as it is.

Unit test (`MeshConvertTest`): convert a one-colour model with slots where slot 2+ is nearest; assert that `Metadata/model_settings.config` has the `extruder` metadata directly under `<object>`, before `<part`. Add a two-slot case asserting it is absent there.

## Possible related case (not verified, separate)
`OrcaScene.cpp:1728-1729` (Build workspace) sets the filament on a part even when it is the object's only part. The same loader rule would drop it when the project is saved and reopened.

## Recommended next step
Apply the `write3mf` line with its unit test, then import a one-colour model nearest to slot 4 on a device and check that the colour, the filament picker and the sliced filament all say 4. After that, test the Build workspace case with a save and reopen.
