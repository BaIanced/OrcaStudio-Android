# Feature levels: entry-point inventory (W1, read-only, 2026-12-03)

Input to W2 (spec) of `docs/handoff/PREPLAN-FEATURE-LEVELS.md`. Every user-facing way to reach a feature, verified by reading the
source on branch `claude/handoff-continuation-rseql3` (tip 8e03fd7). Nothing was changed.

Paths are relative to `android/app/src/main/java/app/orcaandroid/`. Short names: **PO** = `ui/prepare/PrepareOverlay.kt`,
**PD** = `ui/prepare/PrepareDialogs.kt`, **MT** = `ui/prepare/MenuTree.kt`, **TP** = `ui/prepare/ToolPanel.kt`,
**PP** = `ui/prepare/PreparePanel.kt`, **MS** = `ui/settings/MoreScreen.kt`, **VM** = `ui/AppViewModel.kt`,
**SB** = `ui/scad/ShapeBuilder.kt`, **SE** = `ui/scad/ScadEditor.kt`.

"Today" = how the entry shows now: **always**, **setting-gated** (a switch in More), **conditional** (a context rule such as
"one object selected"). "Level" is the proposed minimum level from the preplan's map; rows the preplan does not name are marked
`(new)` and need the user's hot / cold.

## 1. Entry-point table

### 1a. Plate tool column / row (`ToolButtons`, PO:627) - the default UI (edge menu off)

| feature id | entry point | file:line | today | level | notes |
|---|---|---|---|---|---|
| add-menu | "+" button opens Add menu | PO:659, menu PD:73 | always | Simple | whole button stays; rows below are gated |
| arrange | Arrange button | PO:665 | always (scene not empty) | Simple | also PO:442 (empty-bed menu), PO:578 (plate menu), MT:307, key `A` MainActivity.kt:320 |
| auto-orient | Auto orient button | PO:666 | always | Simple (new) | MT:308, key `Q` MainActivity.kt:321 |
| select-multiple | Select button | PO:667 | always | Simple (new) | also PO:415, MT:309; the banner (PO:186) depends on it |
| snap | Snap toggle | PO:670 | always | Standard (new) | MT:311; builder toolbar SB:288 |
| move-lock | Move-lock cycle | PO:671 | always | Standard (new) | MT:314; builder toolbar SB:303 |
| duplicate | Duplicate (multi PO:674, single PO:691) | PO:674, PO:691 | conditional (selection) | Simple | PO:385, MT:241, MT:319, key `+` MainActivity.kt:339 |
| delete | Delete (multi PO:676, single PO:692) | PO:676, PO:692 | conditional | Simple | PO:387, MT:242, MT:321, key Del MainActivity.kt:315 |
| assemble | Assemble (multi selection, >= 2) | PO:675 | conditional | Everything | also PO:407 (context menu), MT:255 |
| lay-on-face | Lay on face button | PO:678 | conditional (one object) | Standard | PO:417, MT:219, key `F` MainActivity.kt:322 |
| cut | Cut button | PO:681 | conditional | Standard | MT:221, key `C` MainActivity.kt:323; opens `Tool.Cut` (SceneController.kt:242) |
| sculpt | Sculpt button | PO:684 | conditional | Everything | also More menu PO:732, MT:264; `openReshape` SceneController.kt:430 |
| paint-color | Paint button (opens paint shop, colour) | PO:687 | conditional | Standard | MT:223, key `N` MainActivity.kt:327 |
| paint-support | Paint supports (kind chip in paint shop) | ui/prepare/PaintShop.kt:75 | inside paint shop | Standard | key `L` MainActivity.kt:324 |
| paint-seam | Paint seam (kind chip) | ui/prepare/PaintShop.kt:76 | inside paint shop | Everything (new) | key `P` MainActivity.kt:325; card title TP:212 |
| paint-fuzzy | Paint fuzzy skin (kind chip) | ui/prepare/PaintShop.kt:76 | inside paint shop | Everything (new) | key `H` MainActivity.kt:326 |
| layer-height | Variable layer height button | PO:688 | conditional | Everything | MT:225; card TP:200, options TP:901; panel PO:261 |
| split | Split button + submenu (objects / parts) | PO:694-698 | conditional | Everything | MT:269-275 |
| measure | Measure (no selection: top-level button) | PO:740 | conditional (scene not empty) | Standard | with selection: More menu PO:735; MT:323, key `U` MainActivity.kt:328 |
| more-menu | "More" button (the overflow) | PO:701 | conditional | Standard | menu is rebuilt per row below; if every row is hidden, hide the button |

### 1b. More (overflow) menu rows (PO:703-737)

| feature id | entry point | file:line | today | level | notes |
|---|---|---|---|---|---|
| edit-shape | "Edit shape" first row | PO:712 (item `ui/prepare/DesignEntries.kt:44`) | setting-gated (`focusRoom`) + one object with a room | Standard | for a mesh object the room opens into Push / pull (VM:161), see section 4 |
| volumes | group "Add volume": part / modifier / support blocker / enforcer / negative | PO:713-718 | always | Everything | MT:276-285, context menu "Add modifier" PO:425 |
| mesh-boolean | More > Mesh tools > Boolean | PO:721, dialog PD:150/154 | always | Everything | context menu PO:427 (>= 2 parts), MT:289 |
| mesh-simplify | Mesh tools > Simplify | PO:722, PD:145 | always | Everything | MT:290 |
| mesh-deform | Mesh tools > Deform | PO:723, PD:146 | always | Everything | MT:291 |
| mesh-blend | Mesh tools > Blend | PO:724, PD:147 | always | Everything | MT:292 |
| mesh-hollow | Mesh tools > Hollow | PO:725, PD:148 | always | Everything (new) | MT:293 |
| mesh-repair | Mesh tools > Repair | PO:726 | always | Everything (new) | MT:294; consider Standard, it fixes broken downloads |
| mesh-check | Mesh tools > Check mesh | PO:727, PD:149 | always | Everything (new) | MT:295 |
| push-pull | More > Mesh edit (Push / pull card `MeshEditCard`) | PO:733, card TP:230 | conditional (`!roomOwnsShapes`) | Everything | MT:266; opened by room (VM:161, VM:239, VM:262); card mounted PO:263-272 |
| sculpt-more | More > Sculpt | PO:732 | conditional (`!roomOwnsShapes`) | Everything | same feature as `sculpt` |
| measure-more | More > Measure | PO:735 | always (in menu) | Standard | same feature as `measure` |

### 1c. Add menu, Object context menu (long press), empty-bed menu, plate menu, top bar

| feature id | entry point | file:line | today | level | notes |
|---|---|---|---|---|---|
| import | Add > Import | PD:76 | always | Simple | PO:433, MT:201 |
| add-shape | Add > Add shape | PD:78 | always | Simple | PO:435, MT:202; dialog PD:201 creates a shape design (`addShapeDesign`) |
| add-text | Add > Add text | PD:80 | always | Simple | PO:437, MT:203, key `T` MainActivity.kt:332 |
| add-svg | Add > Add SVG | PD:82 | always | Standard (new) | PO:439, MT:204 |
| add-design | Add > "Make a part" / Add design (CAD badge) | `ui/prepare/DesignEntries.kt:35-39` (used PD:84, PO:441) | always (opens room when `focusRoom`, else builder) | Standard | MT:205; coach strip step 1 button PO:334 |
| samples | Add > Sample models | PD:85 | always | Simple | MT:208 |
| calibration | Add > Calibration | PD:88-89 | always | Everything | MT:209; active-calibration banner PO:178 (only after start) |
| edit-in-builder | Context menu "Edit in builder" (CAD) | PO:412-414 | conditional (`!roomOwnsShapes`) | Standard | MT:298 (`plate.edit.builder`); `scad.editMesh` ScadController.kt:292 wraps a mesh as shapes |
| resize | Context menu Resize | PO:419 | conditional | Simple | MT:227, key `S` MainActivity.kt:330 |
| rotate | Context menu Rotate | PO:422 | conditional | Simple | MT:229, key `R` MainActivity.kt:331 |
| center | Context menu Center on plate | PO:390 | conditional | Simple | MT:231, MT:243 |
| align | Context menu align icons (>= 2 selected) | PO:393-406 | conditional | Standard (new) | MT:244-254 |
| object-settings | Context menu "Object settings" | PO:430 | conditional | Standard | MT:233; panel button PP:620; per-part PP:633 |
| layer-gcodes | Plate menu "Layer G-codes" | PO:583, dialog PO:595 | always | Everything (new) | Preview: PreviewPanel.kt:270-277 |
| plate-type / delete-plate | Plate menu rows | PO:579, PO:584 | conditional | Standard | plates are Standard per preplan |
| plates | Plate switcher: tabs / filmstrip / chips, "+" add plate | PO:462-467, PO:483-484 | setting `showPlates` | Standard | switcher is a layout setting; the add-plate "+" is the gate point |
| view-basic | View menu: iso / top / front / left / right / fit | PO:521-526 | always | Simple | MT:374-379 |
| view-section | View > Section view | PO:528 | always | Standard (new) | MT:380 |
| view-extras | View > realistic / layer lines / edge outline / wireframe / light / bounding box / dimensions | PO:533-566 | always | Everything (new) | MT:383-391; keys K (perspective) MainActivity.kt:293 not gated |
| file-menu | File: new / open / save / export STL / recents | PO:473, menu PO:599-623 | always (hidden in room / Reshape / Mesh edit) | Simple | not advanced; listed for completeness |

### 1d. Prepare panel and the floating tool card

| feature id | entry point | file:line | today | level | notes |
|---|---|---|---|---|---|
| tool-card | `ToolPanel` floating card for the active tool | mount PO:289, body TP:193-202 | conditional (`tool != None`) | follows the tool | not a feature itself: gate the tools; `toolTitle` TP:209 |
| paint-options-advanced | Paint options: regions / height / pick / guard plane / stroke lock / remap / clean specks | TP:374-415, TP:420 | inside paint | Standard | leave ungated in v1 (sub-options of Paint) |
| cut-card | Cut options | TP:796 | inside Cut | Standard | |
| measure-card | Measure options | TP:832 | inside Measure | Standard | |
| filament-slots | Filaments: pick, colour, edit, delete, add | PP:198-306 | always | Simple | |
| filament-mix | "Add mix" + slot Mix editor | PP:305, PP:286-289, PP:423 | conditional (>= 2 filaments) | Everything (new) | `MixDialog` |
| flushing-volumes | "Flushing volumes" button | PP:306, dialog PD:98 | conditional (> 1 filament) | Standard (new) | needed by multicolour prints |
| prime-tower | Prime tower position row | PP:315, PP:507 | conditional (> 1 filament) | Standard (new) | |
| quick-settings | Layer height / infill / walls / supports / brim row | PP:461-495 | always | Simple | |
| overhang-view | "Show overhangs" chip + angle slider | PP:477-491 | conditional (supports on) | Standard (new) | |
| pinned-settings | Pinned process options under the picker | PP:219 (`PinnedSettings`) | conditional | Standard (new) | |
| objects-tab | Objects tab: list, transform, mirror, filament | PP:526-622 | always | Simple | |
| parts-list | Objects tab "Parts and modifiers" list | PP:624-639 | conditional (> 1 volume) | Everything | same feature as `volumes` |
| layer-ranges | Objects tab "Height ranges" (per-range settings) | PP:642, PP:672-685 | always (when an object is selected) | Everything | same feature as `layer-height`; editor `EditorTarget.Range` AppState.kt:108 |
| print-settings | Print settings tab, preset editor | PP:140, `ui/settings/SettingsEditor.kt:268` | always | Simple | Expert filter is a separate switch (MS:112) |

### 1e. Focus room and shape builder

| feature id | entry point | file:line | today | level | notes |
|---|---|---|---|---|---|
| focus-room | Room itself (strip, toolbar, `openRoom`) | VM:141, VM:167, `ui/FocusRoom.kt:68` (`canEditShape`), :79 (`roomOwnsShapes`), AppScaffold.kt:323 | setting-gated (`focusRoom`, **default true**, AppSettings.kt:188-190) | Standard for Shapes, Everything for the mesh tools | see section 4 |
| room-shapes | Room tool Shapes | `ui/prepare/RoomToolbar.kt:45` | in room | Standard | |
| room-sketch | Room tool Sketch | RoomToolbar.kt:49 | in room | Standard | sketch editor `ui/scad/SketchEditor.kt` |
| room-push-pull | Room tool Push / pull | RoomToolbar.kt:46 | in room | Everything | default tool for a mesh, FocusRoom.kt:61 |
| room-reshape | Room tool Reshape | RoomToolbar.kt:47 | in room | Everything | needs freeze (VM:256) |
| room-mesh-edit | Room tool Mesh edit | RoomToolbar.kt:48 | in room | Everything | needs freeze |
| builder-shapes | Builder Shapes tab: palette, add, group, align, dims | SB:126, palette SB:113-118, toolbar SB:255 | in builder | Standard | |
| builder-import-stl | Builder "Import STL" chip | SB:201 | in builder | Everything (new) | |
| builder-parts-library | Builder "Parts" library menu (hole-fit, saved parts) | SB:203-229 | in builder | Everything (new) | `HoleFit` SB:441 sits in `Properties` |
| builder-sketch | Builder palette Sketch + loft / revolve / path | SB:198 (palette entry), SB:561-600 | in builder | Standard | same feature as `room-sketch` |
| builder-push-pull | Builder Push / pull chip + card | SB:191, SB:512-523 | in builder | Everything | same feature as `push-pull` |
| builder-code-tab | Builder / editor "Code" tab (read-only for designs, editable for code) | SE:138, SE:169, SE:182-195 | in builder | Everything | "Detach shapes" `GeneratedNotice` SE:260, `vm.scad.detachShapes` |
| builder-customizer | "Customizer" tab and "Add a setting" | SE:138, SE:170, SE:196, Customizer SE:464 | in builder | Everything | shape designs show their dims here too (`Dims` SB:722, SB:250) |
| scad-open-new | OpenSCAD header: New (templates) / Open / Save | SE:249-251, templates SE:206 | in editor | Everything | `.scad` import also opens the editor: `ui/FileController.kt:69-74` |
| build-toggles | Builder toolbar "Others / Printer" ghosts | SB:292-301 | in builder | Everything (new) | |

### 1f. Settings (More tab) and other screens

| feature id | entry point | file:line | today | level | notes |
|---|---|---|---|---|---|
| calibration-tests | More > Calibration tests | MS:93-94, dialog MS:237 | always | Everything | |
| print-doctor | More > Print doctor | MS:95, MS:238; also TP:288 (Mesh edit card link) | always | Everything (new) | calls calibration (`onCalibration`) |
| expert-settings | More > Printers and presets > Expert settings | MS:112 (`AppSettings.kt:350`), filter `SettingsEditor.kt:268` | setting | keep separate (open Q4) | not a level gate in v1 |
| ai-tools | More > AI tools (MCP server) | MS:128, section MS:414 | always (off by default) | Everything | MCP itself is never gated |
| python-plugins | More > Orca Cloud: plugins list, plugin pages / settings | MS:130-134, `ui/settings/OrcaCloudSection.kt:117-136`, picker `SettingsEditor.kt:575` | always | Everything | runtime starts regardless: VM:114 |
| design-mode | More > Appearance > Design mode (colour panel) | MS:180 | always | Everything (new) | |
| tuning | More > Tuning | MS:148 | always | Everything (new) | also MCP `tuning_get/set` |
| experimental | More > Experimental: Focus room, Edge menu | MS:222-231 | always | Everything | the level picker should live next to / above it |
| edge-menu | Edge menu + hold menu (EdgePanel, HoldMenu, ShortcutDock) | switch MS:225, host PO:312, PO:376, PO:294 | setting-gated (`edgeMenu`, default off) | Everything | gate by `MenuNode` ids only (batch 8 frozen) |
| models-tab | Models tab (web browser) | `ui/AppScaffold.kt:127` | always | Standard (new) | |
| preview-extras | Preview: travels / retractions / seams chips, "Show G-code", add G-code at layer, save gcode 3mf, filament log | PreviewPanel.kt:260-262, :209, :275, :215-217 | always | Everything (new) | Preview itself is Simple |
| device-tab | Device tab: print, send, status | `ui/AppScaffold.kt:126` | always | Simple | not gated; `ControlCard` etc. not reviewed in detail |

Row count: 94 rows (several share one feature id; the unique ids are in section 2).

## 2. Proposed registry (feature id -> level), merged from the rows

- **Simple**: import, add-shape, add-text, samples, arrange, auto-orient, select-multiple, duplicate, delete, resize, rotate, center,
  view-basic, file-menu, filament-slots, quick-settings, objects-tab, print-settings, add-menu, device-tab.
- **Standard** (adds): cut, lay-on-face, measure, paint-color, paint-support, add-design, edit-shape, edit-in-builder, add-svg,
  object-settings, plates (+ plate-type / delete-plate), room-shapes, room-sketch, builder-shapes, builder-sketch, snap, move-lock,
  align, view-section, flushing-volumes, prime-tower, overhang-view, pinned-settings, models-tab, more-menu.
- **Everything** (adds): sculpt, push-pull, room-push-pull, room-reshape, room-mesh-edit, mesh-boolean / simplify / deform / blend /
  hollow / repair / check, volumes, split, assemble, layer-height, layer-ranges, layer-gcodes, builder-code-tab, builder-customizer,
  scad-open-new, builder-import-stl, builder-parts-library, build-toggles, paint-seam, paint-fuzzy, filament-mix, view-extras,
  calibration, print-doctor, python-plugins, ai-tools, design-mode, tuning, edge-menu, experimental, preview-extras.

## 3. Gate points (minimal set, grouped so parallel agents do not collide)

Rule of thumb: one `UiState.shows(feature)` reading `chrome.featureLevel` (new `ChromeState` field, AppState.kt:322; setting in
`AppSettings.kt`, loaded at `ui/Store.kt:77` like `focusRoom`). Paths below are the only places that need an edit.

### Area A: toolbar + Prepare tool card + `Tool` (7 gate points)
Files: `ui/prepare/PrepareOverlay.kt` (ToolButtons only, lines 627-746), `ui/prepare/ToolPanel.kt`, `ui/AppState.kt`, `ui/SceneController.kt`, `ui/MainActivity.kt`.
1. PO:665-672 wrap arrange / auto-orient / select / snap / move-lock (`snap`, `move-lock` at Standard).
2. PO:675 assemble; PO:678 lay on face; PO:681 cut; PO:684 sculpt; PO:687 paint; PO:688 layer height; PO:694-699 split; PO:740 measure.
3. PO:701-737 More button: gate each group header (713, 719) and rows (731-736); hide the button when nothing is left.
4. `ui/AppState.kt:34` `Tool`: add a `feature` mapping (extension fun `Tool.feature()`, Paint by `kind`) so setTool and the card can ask `shows`.
5. `ui/SceneController.kt:456` `setTool`: refuse a tool whose feature is hidden (one check covers keys, context menu, room, MCP-less paths).
6. TP:193-202 / TP:139 need no edit once setTool refuses; add only the paint-kind filter in `ui/prepare/PaintShop.kt:75` (seam / fuzzy chips by level).
7. `ui/MainActivity.kt:322-328` hardware keys (`F` `C` `L` `P` `H` `N` `U`) all go through `setTool` / `openPaint`: point 5 covers them, no edit needed.

### Area B: Add / Object / More menus + MenuTree (8 gate points)
Files: `ui/prepare/PrepareDialogs.kt` (AddMenu), `ui/prepare/PrepareOverlay.kt` (ViewContextMenu 370-450, TopBar/View 453-570, PlateMenu 572-596), `ui/prepare/DesignEntries.kt`, `ui/prepare/MenuTree.kt`, `ui/prepare/Shortcuts.kt`.
1. PD:78-89 AddMenu rows: svg (82), design (84, inside DesignEntries.kt:38), calibration (88).
2. DesignEntries.kt:35-47: `shows(add-design)` / `shows(edit-shape)`; fold `edit-shape` into `canEditShape` (`ui/FocusRoom.kt:68`) and `roomOwnsShapes` (:79) so every caller follows.
3. PO:383 (edit shape), PO:393-409 (align, assemble), PO:412-414 (edit in builder), PO:417 (lay on face), PO:425-429 (modifier, boolean), PO:430 (object settings), PO:439 (svg).
4. PO:521-566 view menu: gate section (528) and the extras (533-566).
5. PO:583 plate menu "Layer G-codes"; PO:579 / 584 stay.
6. **One gate for the whole edge menu and hold menu**: `MenuNode.shown` (MT:111) = `visible(state) && shows(featureOfId(id))`, with a prefix table (`plate.edit.reshape` -> sculpt, `plate.edit.mesh.*` -> mesh-*, `plate.edit.volume.*`, `plate.edit.split*`, `selection.assemble`, `object.layer_height`, `plate.add.calibration`, `plate.edit.push_pull`, `plate.measure`, `object.cut`, `object.lay_on_face`, `object.paint`).
7. `ui/prepare/Shortcuts.kt:32` (`forContext`) and :67 (`blockedReason`) read `.visible` directly, not `shown`: filter level-hidden ids there too, or a hidden tool stays as a dimmed shortcut in the dock.

### Area C: FocusRoom + builder + OpenSCAD editor (6 gate points)
Files: `ui/prepare/RoomToolbar.kt`, `ui/FocusRoom.kt`, `ui/AppViewModel.kt` (room funs 141-271), `ui/scad/ScadEditor.kt`, `ui/scad/ShapeBuilder.kt`.
1. RoomToolbar.kt:44-65: filter `ROOM_TOOLS` by feature (Standard: Shapes + Sketch; Everything: all five).
2. VM:141 `openRoom` and VM:217 `setRoomTool`: refuse a tool that is hidden (and `defaultRoomTool` FocusRoom.kt:61 must not return PUSH_PULL at Standard: for a mesh object do not offer "Edit shape" at Standard, or fall back to the builder wrap `scad.editMesh`).
3. SE:138: `tabs` list: drop "code" and "custom" below Everything (the `getOrElse(tab)` at SE:139 already tolerates a shorter list).
4. SE:249-251 header New / Open / Save and the template gallery SE:206: hidden at Standard; `GeneratedNotice` SE:183 "detach" goes with the code tab.
5. SB:201 import STL chip, SB:203-229 parts menu, SB:191/512 push-pull chip, SB:292-301 build toggles.

### Area D: Settings (4 gate points)
Files: `ui/settings/MoreScreen.kt`, `core/AppSettings.kt`, `ui/Store.kt`, `ui/AppState.kt`, `ui/AppViewModel.kt`.
1. New setting: `AppSettings.kt` (next to `focusRoom` :188), `ChromeState` (AppState.kt:322-345), `Store.kt:77`, setter in VM next to `setFocusRoom` VM:511.
2. MS:93-95 calibration + print doctor, MS:128 AI tools, MS:130-134 Orca Cloud / plugins, MS:148 tuning, MS:180 design mode, MS:222-231 Experimental section.
3. The level picker row goes in the "Appearance" or a new top section (MS:84-92 region), above Experimental.
4. Migration: existing installs (any prefs file without the key) get Everything; fresh installs Standard (decide with open question 3).

## 4. Active-tool fallback

Where the current tool is cleared or changed today:
- `ui/AppState.kt:94` `toolAfterScreenChange(from, to, tool)`: pure function, only on screen switches (called VM:129). It knows nothing about levels.
- `ui/SceneController.kt:456` `setTool(tool)`: the single entry for every tool (button, key, menu, room, MCP never calls it). Also `freezeGuard` :444.
- Direct `tool = Tool.None` writes: SceneController.kt:59, 215, 221, 234, 328, 486; VM:179, 337; FileController.kt:382; MCP select McpTools.kt:281.
- Room: `closeRoom` VM:191 (sets `Tool.None`, then `roomEnd`), `setRoomTool` VM:217.

What to hook:
1. **Level change** (new `AppViewModel.setFeatureLevel`, next to `setFocusRoom` VM:511): after storing it, if `!shows(workspace.tool.feature())` set `tool = Tool.None` (for `Tool.Paint` of a hidden kind fall back to colour paint or None; for `Tool.MeshEdit` / `Tool.Sculpt` inside a room call `closeRoom()` first, because the room's `focus.tool` would otherwise name a hidden `RoomTool`); also drop `freezeAsk` if its `tool` / `room` is hidden, and `measure` / `layerProfile` need no cleanup.
2. **setTool guard** (SceneController.kt:456): `if (!state.shows(tool.feature())) return@launch` so no code path (key, stale menu, shortcut dock) can open a hidden tool.
3. **`toolAfterScreenChange`**: optional second pure function `toolAfterLevelChange(tool, level)` beside it (AppState.kt:94) so JVM tests cover it like `PaintModeTest`; the screen function itself does not need the level.
4. Open editors: a level drop with the OpenSCAD panel on the "code" / "custom" tab is safe (SE:139 `getOrElse`); with the room open on a hidden `RoomTool`, switch to `SHAPES` through `setRoomTool` (VM:217), not by writing `focus.tool`.

## 5. Surprises

1. **Focus room defaults ON** (`AppSettings.kt:190` default `true`, `ChromeState` AppState.kt:343 `true`) although it sits under "Experimental" (MS:222). It already replaces Reshape / Push-pull / Mesh edit in the More menu and "Edit in builder" for every object (`roomOwnsShapes` FocusRoom.kt:79; PO:412, PO:731, MT:267, MT:299). So at Standard "Edit shape" is the only way to Push / pull or Reshape a mesh unless the room toolbar is filtered; hiding the room tools but leaving `Edit shape` on a mesh opens straight into Push / pull (VM:161, `defaultRoomTool` FocusRoom.kt:61). The preplan lists "Focus room" under Everything and "Edit shape" under Standard: these are the same entry, so W2 must split "room for designs" (Standard) from "room for meshes" (Everything).
2. **Shortcuts bypass `shown`**: `ui/prepare/Shortcuts.kt:32` and `:67` use `visible` directly, so gating only `MenuNode.shown` (MT:111) leaves hidden-level tools as dimmed shortcuts.
3. **Hardware-key paths** (MainActivity.kt:322-328) reach Lay on face / Cut / Paint / Measure without any button; `setTool` is the one choke point, so guard it there, not in the buttons.
4. **Tools reachable from several places** (all must follow one `shows`): Sculpt (PO:684, PO:732, MT:264, room VM:262), Push / pull (PO:733, MT:266, room tool, builder chip SB:191), Measure (PO:735, PO:740, MT:323, key U), Boolean (PO:427, PO:721, MT:289), Assemble (PO:407, PO:675, MT:255), Calibration (PD:88, MT:209, MS:94, Print doctor MS:238), Layer height (PO:688, MT:225, panel ranges PP:642), Volumes (PO:425, PO:713, MT:276, panel PP:624), Arrange (PO:442, PO:578, PO:665, MT:307), Add design (PD:84, PO:441, MT:205, coach strip PO:334).
5. **Paint is four kinds in one `Tool.Paint`** (`kind` = color / support / seam / fuzzy); the paint-shop chips (PaintShop.kt:75-77) and keys `L` `P` `H` choose it. Standard needs colour + support only, so the gate is on the kind, not the `Tool` class.
6. **MCP is not affected by a setTool guard**: `McpTools.kt` writes `workspace.tool` only in `object_select` (:281) and runs the mesh ops (`object_deform`, `object_smooth_blend`, `object_sculpt`, ...) straight on the engine, so "AI tools are not gated" holds with no extra work. The guard must not live in the engine or `SceneController` mesh functions.
7. **Python plugins**: there is no separate "Python" screen; the entry is the plugin list inside More > Orca Cloud (OrcaCloudSection.kt:117), the plugin picker in the settings editor (SettingsEditor.kt:575, appears only on options with a `pluginType`) and `Plugins.start` at VM:114 runs for everyone (a level should not skip the start: a plugin may be a slicing pipeline in a loaded project).
8. **Mesh edit card also links to Print doctor** (TP:288) and Print doctor leads to calibration (MS:238): hiding Calibration at Standard leaves the doctor's `onCalibration` path (`MS:238`) pointing at a hidden dialog if the doctor stays visible; gate Print doctor with Calibration.
9. **"Add shape" and "Add text" create shape designs** (`addShapeDesign` / `addTextDesign`, PD:207, PD:222), so at Simple the object is already a CAD design; the builder and room open from the object only through hidden entries. No data migration problem.
10. **Edge menu is separate from the default UI**: with `edgeMenu` on, `ToolButtons` is not composed at all (PO:161, PO:203), so Area A rows do nothing there; Area B (MenuTree) is the only gate for it. Both UIs must stay in step for the same ids.
11. `More` overflow button (PO:701) shows only with a single selected object; with all groups hidden it would be an empty menu (Measure is in it at Standard, so at Simple the button must disappear).
12. Only calibration / Print doctor / AI tools / plugins / tuning / design mode / Experimental settings rows are worth gating; Expert settings stays separate (open question 4). A `.scad` file opened from storage still opens the editor (`ui/FileController.kt:69-74`): a file-open path, leave it.
