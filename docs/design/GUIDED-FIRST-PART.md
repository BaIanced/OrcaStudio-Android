# Guided first part (T-074)

Spec for a Sonnet build agent. Why: F-07 (`docs/audit/05-features.md:30`), U-18 (`docs/audit/04-uiux.md:69`), P-13
(`docs/audit/05-features.md:112`). Paths below are under `android/app/src/main/java/app/orcaandroid/` unless they start with
`android/` or `docs/`. "Not checked" = I did not confirm it in the source or on a device.

## 0. The story and the decisions

"An M3 screw won't go through this bracket's hole: it is 3.0 mm. Make it 3.4 mm, then slice it." Three steps on a bundled
bracket that drive the real tools: (1) open the bracket in Edit shape, (2) pick the hole wall and type 3.4 in **Diameter**,
(3) slice. Then a finish line with Open Preview.

Decisions (each a deviation the user pre-approved, if it is one):
- **D1 Sample made at run time, not committed.** `core/GuideSample.kt` writes a 160-triangle binary STL (8,084 bytes) to
  `cacheDir/guide/Guide bracket.stl` on Start. No binary in git, nothing in `src-orca/resources/handy_models` (read by
  `ResourceStore.sampleModels()`, `core/ResourceStore.kt:187`; packed from src-orca by `android/app/build.gradle.kts:151`),
  no APK assets change, and a JVM test can prove the hole (section 5). It loads like a sample: `engine.loadModels(listOf(path),
  true, activePlate)` (the same call as `SceneController.addSample`, `ui/SceneController.kt:130`). It must be a plain mesh:
  a design would open the room on Shapes, not Push / pull (`ui/FocusRoom.kt:61`, `ui/AppViewModel.kt:162-165`).
- **D2 The hole wall is framed close up, and "Pick it for me" is always offered.** BASELINE says the wall still needs a
  close-up to hit (`docs/audit/BASELINE.md:66`). The guide aims the camera at the hole when step 2 starts, so the user learns
  the real tap at a size they can hit; the button makes the step finishable for anyone whose tap still misses. It fires a
  synthetic ray from the hole's axis outward through the existing `meshEditTap` (`ui/SceneController.kt:884`), so the
  selection is exactly what a tap would make.
- **D3 Steps are derived, never stored.** A pure `guideStep(GuideInputs)` reads the scene, room, selection, a measured hole
  diameter and the slice state each time. Undo, Redo, leaving the room, deleting the sample all "just work": the step falls
  back by itself. Only "is a guide running" and "never offer again" are kept.
- **D4 The hole is measured from the scene mesh, not from the selection.** `HoleFinder.find(mesh, ids)`
  (`render/HoleFinder.kt:47`) on `renderer.sceneMesh` (`render/PlateRenderer.kt:372`), polled every 300 ms the way
  `DimensionOverlay` does (`ui/components/DimensionOverlay.kt:38-51`). The selection's `meshEditRoundWall` is dropped on
  every mesh change (`ui/SceneController.kt:877`), so it can't tell the guide what Undo did.
- **D5 Slice / send hints for skippers are dropped.** The old strip's steps 2-3 (`ui/prepare/PrepareOverlay.kt:318-333`)
  are what U-18 calls out of step; the Slice button and the Device tab are always on screen. Skippers keep a one-line
  empty-plate hint (section 2), which is the part of the strip the audit called clear (`docs/audit/04-uiux.md:72`).
- **D6 Any exit ends the offer for good.** No thanks, the x on a step, and Finish all set `guide_done`. Restart from More.

## 1. The bracket sample (`core/GuideSample.kt`)

- Flat L corner bracket, 4.0 mm thick, lying on Z = 0. Plan view (mm): corner tile [0,12] x [0,12]; arm X [12,40] x [0,12];
  arm Y [0,12] x [12,40]. Overall 40 x 40 x 4.
- One through hole along world Z, centre (6, 6), diameter 3.0 (vertex circle radius 1.5), **32 segments**, first vertex at
  5.625 degrees (half a step, so no vertex sits on the tile's diagonal). The hole is about Z exactly (0 degrees; limit 3).
  Note: the field reports the vertex circle (3.0); the 32-gon's flat-to-flat is 2.985. Fine for the story.
- Mesh: tile top = square corners + 32 hole vertices, 36 triangles: per side of the square (corners A then B, 8 hole
  vertices v1..v8 in its 90 degree wedge): fan A over v1..v5 (4), triangle A B v5 (1), fan B over v5..v8 (3), and B v8 v1'
  to the next wedge's first vertex (1). This keeps every corner-to-hole edge under 51 degrees from the corner direction
  (a corner sees the circle up to 79.8 degrees: arccos(1.5 / 8.49)). Arms = 2 triangles each, sharing only tile corners
  with the tile (no T-junctions). Bottom = the top mirrored with reversed winding. Walls: 32 hole quads (64 triangles,
  normals pointing at the axis) and one quad per outer edge of the L, split at (12,0) and (0,12) (8 quads, 16 triangles).
  Total 40 + 40 + 64 + 16 = **160 triangles**, binary STL 84 + 160 x 50 = 8,084 bytes.
- API: `object GuideSample { const val NAME = "Guide bracket"; const val HOLE = 3.0f; const val TARGET = 3.4f;
  fun triangles(): FloatArray /* 9 floats per triangle, CCW outward */; fun stl(): ByteArray; fun write(dir: File): File }`.
  The object name on the plate comes from the file name (not checked: the engine names objects after the file stem).

## 2. Where the guide shows

- One bar, `GuideBar`, in the slot the coach strip has now: the top Column under `TopBar` (`ui/prepare/PrepareOverlay.kt:187`).
  Shape as `CoachStrip` (`:316-345`): rounded `secondaryContainer` Surface, one `bodySmall` line (may wrap to two), at most
  one text button, an x. Nothing floats over the 3D view's middle; the Push / pull card keeps its dock (`:262-271`).
- Condition: `state.chrome.guide != null && state.workspace.calibration == null`. Shown in Prepare only, in and out of the room.
- Camera (D2): when the step becomes PICK on a room visit, the guide asks the view to aim at the measured hole: target = hole
  centre ((lo + hi) / 2 of the `HoleFinder.Hole`), pitch 60, yaw kept, distance so a 14 mm box fits
  (`Camera.fit` then `Camera.aim(pitch = 60f)`, `render/Camera.kt:67`, `:188`), then `Camera.pan` (`:153`) so the hole
  centre's projected y (`Camera.project`, `:211`) is at 40 % of the view height: between the guide bar above and the
  bottom-docked card below (portrait; the card is up to 45 % of the height, BASELINE:68-69). Post it 300 ms after the
  room opened, so the room's own fit (`ui/components/Viewport.kt:709-717`, applied at `render/PlateRenderer.kt:506`) lands
  first. Once per room visit; the user's pinch / orbit afterwards is theirs.
- **Offer** (replaces the strip's step 1): when `!guideDone && guide == null && scene.isEmpty && calibration == null &&
  design.scad == null && focus == null` (`core/Models.kt:198` for isEmpty). Buttons Start, No thanks.
- **Skipper hint** (no button, no x; it goes when something is on the plate): same empty-plate condition but `guideDone`.
- **Restart:** More gets a new Section "Help" above About (`ui/settings/MoreScreen.kt:232`) with one row: text + button
  Start; it calls `vm.guide.start()` then `vm.setScreen(Screen.PREPARE)`. Start works on a plate with objects too (the
  bracket is added and arranged; the slice check uses the bracket's plate).

## 3. Strings (new, `res/values/strings.xml`; delete `coach_*` at :279-286)

| name | English |
|---|---|
| guide_offer | New here? Fix a bracket in 3 steps. |
| guide_start | Start |
| guide_no_thanks | No thanks |
| guide_skip_hint | Empty plate. Add a model with +. |
| guide_stop | Stop the guide |
| guide_stopped | Start it again from More > Help. |
| guide_select | 1 of 3. A screw won't fit this 3 mm hole. Tap the bracket. |
| guide_open | 1 of 3. Now tap More, then Edit shape. |
| guide_room_off | 1 of 3. This needs "One place to edit shapes" turned on. |
| guide_turn_on | Turn it on |
| guide_tool | 2 of 3. Tap Push / pull in the bar above. |
| guide_face | 2 of 3. Tap Face in the card. |
| guide_pick | 2 of 3. Tap the round wall inside the hole. |
| guide_pick_for_me | Pick it for me |
| guide_wrong_pick | That's a flat face. Tap the round wall inside the hole. |
| guide_type | 2 of 3. Type 3.4 in Diameter, then press Enter. |
| guide_off_size | The hole is %1$s mm now. Type 3.4 in Diameter, or tap Undo. |
| guide_leave_room | 3 of 3. The hole is 3.4 mm. Tap Done. |
| guide_slice | 3 of 3. Tap Slice. |
| guide_slicing_auto | 3 of 3. It slices by itself. One moment. |
| guide_slice_failed | Slicing failed. Read the notice, then tap Slice again. |
| guide_finish | Done: the hole is 3.4 mm and the bracket is ready to print. |
| guide_open_preview | Open Preview |
| guide_gone | The bracket is gone. |
| guide_put_back | Put it back |
| guide_help_title | Help |
| guide_help_row | Guided first part: fix a bracket in 3 steps |

`%1$s` = the measured diameter with 2 decimals, trailing zeros cut (same as `fmt`, `ui/components/DimensionOverlay.kt:31`).
Reuse `focus_room_title` ("One place to edit shapes", :175) inside `guide_room_off` via `%1$s` if the builder prefers.
"+" is the Add menu's button (not checked that its icon reads as + on every layout).

## 4. Steps and state checks (`ui/Guide.kt`, pure)

`data class GuideInputs(sample: Int? /* last object named GuideSample.NAME */, selected: Boolean, focusRoomOn: Boolean,
inRoom: Boolean, roomTool: RoomTool?, meshKind: String?, pickedWall: Float?, pickedFlat: Boolean, hole: Float?,
autoSlice: Boolean, slicing: Boolean, sliceFailed: Boolean, result: Boolean)` and `enum class GuideStep { GONE, SELECT,
OPEN, ROOM_OFF, TOOL, FACE, PICK, WRONG_PICK, TYPE, OFF_SIZE, LEAVE_ROOM, SLICE, SLICING, SLICE_FAILED, FINISHED }`.

Inputs, from Kotlin state (built in `GuideController.inputs()`):
- `sample` = `scene.objects.indexOfLast { it.name == GuideSample.NAME }.takeIf { it >= 0 }`.
- `selected` = `workspace.selection?.obj == sample`; `focusRoomOn` = `chrome.focusRoom` (`ui/AppState.kt:343`).
- `inRoom` = `workspace.focus?.obj == sample` (`ui/AppState.kt:166`); `roomTool` = `workspace.focus?.tool`.
- `meshKind` = `(workspace.tool as? Tool.MeshEdit)?.kind`.
- `pickedWall` / `pickedFlat`: from `vm.scene.meshEditSel.value` when `version == scene.meshVersion` and `target.obj ==
  sample` (`ui/SceneController.kt:856-858`): `meshEditRoundWall(sel)?.diameter` (`:938`); flat = a live selection whose
  round wall is null.
- `hole` = diameter of the `HoleFinder.find` hole on the sample (ids = `sample * INSTANCE_ID_STRIDE + 0`,
  `render/PlateRenderer.kt:12`, as `ui/components/Viewport.kt:909`) whose `dir` is within 3 degrees of Z
  (`abs(dir.z) >= cos 3 deg`) and which is not a slot; null if none.
- `plate` = the sample's first instance's plate; `slicing` = `slicing.slice is SliceStatus.Running && plate matches`
  (`ui/AppState.kt:113-117`); `sliceFailed` = `slicing.sliceError?.first == plate` (`:302`); `result` =
  `slicing.results[plate] != null` (`:300`). Any scene change clears results (`ui/Store.kt:169`), so an edit after slicing
  sends the user back to SLICE by itself.

Resolution, first match wins (`fixed` = `hole` within 3.4 +- 0.05; `original` = within 3.0 +- 0.05):
1. `sample == null` -> GONE: `guide_gone`, button `guide_put_back` (writes and loads the bracket again).
2. `fixed && result && !slicing` -> FINISHED: `guide_finish`, button `guide_open_preview` (`vm.setScreen(Screen.PREVIEW)`);
   sets `guide_done`. The x closes the bar.
3. `fixed && inRoom` -> LEAVE_ROOM: `guide_leave_room` (room Done = `vm.closeRoom()`, `ui/AppViewModel.kt:190`; it keeps
   the work and the visit becomes one plate step, BASELINE:83).
4. `fixed && sliceFailed` -> SLICE_FAILED. `fixed && (slicing || autoSlice)` -> SLICING (`guide_slicing_auto`). `fixed` ->
   SLICE (`guide_slice`). Auto-slice off: user taps Slice; on: the background slice lands and step 2 above fires.
5. `!inRoom`: `!focusRoomOn` -> ROOM_OFF (button `guide_turn_on` = `vm.setFocusRoom(true)`, `ui/AppViewModel.kt:508`);
   `selected` -> OPEN (`guide_open`; the entry is `object.edit_shape`, `ui/prepare/MenuTree.kt:217`, visible when
   `canEditShape`, `ui/FocusRoom.kt:68`); else SELECT. Leaving the room before the fix lands here (closeRoom leaves the
   object selected, so OPEN).
6. In the room: `roomTool != PUSH_PULL` -> TOOL; `meshKind != "face"` -> FACE (chips at `ui/prepare/ToolPanel.kt:249`).
7. `hole != null && !original` -> OFF_SIZE (`guide_off_size`): a wrong number was typed. Undo (room strip) or a new number.
8. `pickedWall != null` -> TYPE (`guide_type`). The Diameter field shows 3 (`ui/prepare/ToolPanel.kt:276-277`); Enter calls
   `meshEditDiameter` (`ui/SceneController.kt:942`): one undo step, the new wall stays selected (`:930-935`).
9. `pickedFlat` -> WRONG_PICK, button `guide_pick_for_me`. Else PICK, same button.

"Pick it for me": `vm.scene.meshEditTap(origin = hole centre (mid height), dir = (1,0,0), section = null, reach = { 0.5f })`.
From inside the hole the first hit is the wall facing the axis (not checked: `pick` returns the nearest hit along the ray
from an origin inside the object's box, `ui/SceneController.kt:593`).

Undo: after the fix, one Undo in the room (or one plate Undo after Done) gives `hole = 3.0` -> back to PICK/TYPE or
SELECT/OPEN; Redo -> forward again. Undo of the bracket's add -> GONE. Deleting it -> GONE. A wrong Enter (say 34) ->
OFF_SIZE; Undo fixes it. If `hole == null` in the room while a selection exists (mesh too broken to find the hole), resolve
by the selection (rules 8-9); rule 7 needs a measured hole.

The x (`guide_stop`) on any step: guide off, `guide_done = true`, toast `guide_stopped`; the bracket stays on the plate.

## 5. Persistence

- `AppSettings.guideDone` key `guide_done`, default = `prefs.getBoolean("coach_dismissed", false)` (migration: anyone who
  closed the strip or sent a print is not offered the guide). Replaces `coachDismissed` (`core/AppSettings.kt:224-226`);
  the old key is left in prefs, unread.
- `ChromeState.guideDone` (replaces `coachDismissed`, `ui/AppState.kt:354`, default true), loaded at `ui/Store.kt:85`.
- `ChromeState.guide: Boolean = false` (session only; process death ends the guide, the offer comes back only on an empty
  plate and only if not done).
- `DeviceController.kt:198`: set `guideDone` instead of `coachDismissed` on a successful send.

## 6. Files and build order

New: `core/GuideSample.kt`; `ui/Guide.kt` (`GuideInputs`, `GuideStep`, `guideStep()`, `guideStepText()` mapping to the
string ids); `ui/GuideController.kt` (`start()`, `stop()`, `putBack()`, `pickForMe()`, `measured: MutableStateFlow<HoleFinder.Hole?>`,
`inputs(state)`, `aimRequest: MutableStateFlow<Pair<Vec3, Vec3>?>`); `ui/prepare/GuideBar.kt` (`GuideBar`, `GuideOffer`,
`SkipperHint`, `GuideWatch(view)` = the 300 ms HoleFinder poll).
Touched: `ui/prepare/PrepareOverlay.kt` (:187 and :314-345: CoachStrip out, the three new pieces in); `ui/AppViewModel.kt`
(`val guide`; `dismissCoach` :122 out); `ui/AppState.kt`, `ui/Store.kt`, `core/AppSettings.kt`, `ui/DeviceController.kt`
(section 5); `ui/components/Viewport.kt` (collect `vm.guide.aimRequest`, post to the GL thread after the room's fit);
`ui/settings/MoreScreen.kt` (Help section); `ai/McpTools.kt` `app_state` (:285): add `guide: <step> hole=<d.dd>` for the
walk; `res/values/strings.xml`.

Commits:
1. `GuideSample` + `Guide.kt` (pure) + tests `core/GuideSampleTest.kt`, `ui/GuideTest.kt`. No UI.
2. Controller, bar, offer, hint, settings migration, coach strip removal, MCP line, More > Help.
3. Camera aim + Pick it for me (the device-tuned part; can be squashed into 2 if it goes in clean).

## 7. Done when

- Compile: `cd android && JAVA_HOME="/c/Program Files/Java/jdk-22" ANDROID_HOME='D:/android_sdk' ./gradlew --console=plain -q
  :app:compileReleaseKotlin` (`docs/handoff/HANDOFF-REFERENCE.md:131`). JVM: `./gradlew -q :app:testDebugUnitTest` (:129),
  all pass.
- `GuideSampleTest`: 160 triangles; every edge used by exactly two triangles, in opposite directions (closed, consistent
  winding); signed volume > 0 and = (40 x 12 + 28 x 12 - polygon area) x 4 within 0.01 mm3 (catches overlaps);
  `stl().size == 8084`; `HoleFinder.roundWall` on the 64 wall vertices gives axis 2, diameter 3.000 +- 0.001;
  `HoleFinder.find` on the soup (8 floats per vertex, see `HoleFinderTest` helpers) finds one round hole, 3.00 +- 0.01,
  dir Z. And `roundWallMatrix(wall, centroid, 3.4f)` applied to the wall vertices gives `roundWall` 3.400 +- 0.001.
- `GuideTest` (table of inputs -> step): every rule in section 4, including: fixed + in room -> LEAVE_ROOM; fixed + result
  -> FINISHED even with auto-slice on; hole 3.0 after a fix (Undo) -> TYPE / PICK; hole 3.9 -> OFF_SIZE; sample null
  beats everything; focusRoom off -> ROOM_OFF; Running on another plate does not count.
- Smoke suite still 8/8 (`HANDOFF-REFERENCE.md:20`).
- Device walk, debug build, WSA hidden display (`vd-health.sh` first, `vdgrab.sh` for shots, `mcpao.sh app_state`):
  fresh prefs (or `guide_done` false), empty plate -> offer shows; Start -> bracket on plate, `app_state` shows `SELECT
  hole=3.00`; tap bracket -> OPEN; More > Edit shape -> PICK and the shot shows the hole between the bar and the card;
  tap the wall (or Pick it for me) -> TYPE, Diameter reads 3; type 3.4, Enter -> `hole=3.40` (+- 0.02) and LEAVE_ROOM;
  Done -> SLICING (auto-slice on) -> FINISHED with `slice_result` present for the bracket's plate. Then one plate Undo ->
  `hole=3.00`, step OPEN or SELECT; Redo -> 3.40. Repeat with auto-slice off: SLICE until Slice is tapped. Stop the guide
  -> new empty project shows the skipper hint, not the offer; More > Help > Start runs it again.

## 8. Open questions (user)

1. Is "+" how users name the Add button? If not, the skipper hint should name it as the UI does.
2. OK to end the offer for good on the x as well as on No thanks (D6), or should only No thanks do that?
