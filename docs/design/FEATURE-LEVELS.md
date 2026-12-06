# Feature levels: spec (W2, 2026-12-03)

Input: `docs/handoff/PREPLAN-FEATURE-LEVELS.md`, `docs/design/FEATURE-LEVELS-INVENTORY.md` (W1). User decisions of 2026-12-03 are
binding. Every file:line was checked against tip 8e03fd7. Paths are relative to `android/app/src/main/java/app/orcaandroid/`.
Short names are the same as in the inventory (PO, PD, MT, TP, PP, MS, VM, SB, SE).

**Changed 2026-12-05 (ANSWERS 58, second opinion):** PAINT_SEAM, PAINT_FUZZY, LAYER_GCODES moved to Standard (now Simple 14 /
Standard 25 / Everything 18); the bounding box toggle is ungated (Simple); mesh room note reworded. Lists below are the 12-03 state.

## 1. Decisions this spec builds on

- Three levels, **Simple < Standard < Everything**; each feature id has one minimum level. Hidden means gone (no greyed list).
- New installs: Standard plus a one-time picker. Existing installs: Everything, no picker.
- Expert settings (core/AppSettings.kt:350) stays a separate switch.
- Only the UI is gated. MCP (`ai/McpTools.kt`) never calls `SceneController.setTool`, where the guard lives.
- **Project data is never hidden.** If an object already has parts, height ranges, layer G-codes, mix slots or several plates,
  they still show at every level; only the controls that create new ones are gated.
- **A toggle that is on stays visible until switched off** (snap, move lock, section view, view extras), so a level drop
  never leaves a locked move axis with no button to unlock it.

## 2. Registry (`ui/FeatureLevel.kt`, new, package `app.orcaandroid.ui`)

```kotlin
enum class FeatureLevel { SIMPLE, STANDARD, EVERYTHING }          // ordinal order is the level order
enum class Feature(val level: FeatureLevel, @StringRes val summary: Int)
fun UiState.shows(f: Feature): Boolean = chrome.featureLevel >= f.level
fun UiState.shows(t: Tool): Boolean = t.feature()?.let { shows(it) } ?: true
fun UiState.showsMenu(id: String): Boolean = featureOfMenuId(id)?.let { shows(it) } ?: true
val UiState.edgeMenuOn: Boolean get() = chrome.edgeMenu && shows(Feature.EDGE_MENU)
```

`summary` is a short plain tool name for the picker. Features may share one (all mesh tools say "mesh tools"); `levelSummary`
lists each once, in registry order.

**Simple (14).** These are never gated in code; they are in the registry so the picker can say what Simple shows.
IMPORT, SAMPLES, ADD_SHAPE, ADD_TEXT, ARRANGE, AUTO_ORIENT, SELECT_MULTIPLE, TRANSFORM (move, rotate, resize, center),
DUPLICATE_DELETE, VIEW_BASIC (iso / top / front / left / right / fit), SLICE_PREVIEW, PRINT_SEND, FILAMENTS (slots, colours,
quick settings, presets), MODELS_TAB.

**Standard (22).** CUT, LAY_ON_FACE, MEASURE, PAINT_COLOR, PAINT_SUPPORT, SHAPE_BUILDER (Add > Make a part, Edit shape on a
design, Edit in builder, room tools Shapes and Sketch, builder Shapes tab, sketch / loft / revolve, Parts library, the
Others / Printer ghosts), ADD_SVG, OBJECT_SETTINGS, PLATES (add plate), SNAP, MOVE_LOCK, ALIGN, VIEW_SECTION, VIEW_EXTRAS
(realistic, layer lines, edge outline, wireframe, light, bounding box, dimensions), MULTI_FILAMENT (flushing volumes, prime tower
position), OVERHANG_VIEW, SPLIT, ASSEMBLE, LAYER_HEIGHT (variable layer height and the "+" of height ranges), CALIBRATION
(Add > Calibration, More > Calibration tests, Print doctor), MESH_REPAIR (Repair and Check mesh), AI_TOOLS (the More row).

**Everything (21).** SCULPT (Reshape), MESH_EDIT, PUSH_PULL, MESH_BOOLEAN, MESH_SIMPLIFY, MESH_DEFORM, MESH_BLEND, MESH_HOLLOW,
VOLUMES (add part / modifier / blocker / enforcer / negative), PAINT_SEAM, PAINT_FUZZY, SCAD_CODE (Code tab, New / Open / Save,
templates, Detach), SCAD_CUSTOMIZER, BUILDER_IMPORT_STL, FILAMENT_MIX ("Add mix"), LAYER_GCODES, PYTHON_PLUGINS, EDGE_MENU,
DESIGN_MODE, TUNING, EXPERIMENTAL (the More section).

57 ids in all; the user's map is followed as given.

### 2a. Rows the user has not placed (Claude's proposal, user hot / cold pending)

- Simple: AUTO_ORIENT (one tap, harmless); SELECT_MULTIPLE (multi Duplicate / Delete need it); MODELS_TAB, pinned settings and
  Preview chips stay ungated (finding models is a beginner task; pins show only what the user pinned).
- Standard: SNAP, MOVE_LOCK, ALIGN (precision and layout aids); ADD_SVG (needs an SVG file); VIEW_SECTION, VIEW_EXTRAS (keeps
  Simple's View menu short); MULTI_FILAMENT, OVERHANG_VIEW (multicolour and support prints, which Standard paints);
  MESH_REPAIR (fixes broken downloads, non-destructive); Parts library and builder ghosts inside SHAPE_BUILDER (builder content,
  no mesh tools); AI_TOOLS row, also at any level while the server is on (the off switch must stay reachable).
- Everything: MESH_HOLLOW (Boolean's family); PAINT_SEAM, PAINT_FUZZY (niche finishes); FILAMENT_MIX (expert trick);
  LAYER_GCODES (raw G-code); BUILDER_IMPORT_STL (mesh import); DESIGN_MODE, TUNING, EXPERIMENTAL (developer knobs).

### 2b. Mappings (pure, in `FeatureLevel.kt`)

- `Tool.feature(): Feature?` (Tool is ui/AppState.kt:34): None -> null; Paint by `kind`: "color" -> PAINT_COLOR, "support" ->
  PAINT_SUPPORT, "seam" -> PAINT_SEAM, "fuzzy" -> PAINT_FUZZY, other -> PAINT_COLOR; Sculpt -> SCULPT; MeshEdit -> MESH_EDIT
  (a mesh's Push / pull is `Tool.MeshEdit`, VM:161); LayOnFace, Measure, Cut, LayerHeight -> their own ids.
- `RoomTool.feature()` (ui/FocusRoom.kt:43): SHAPES, SKETCH -> SHAPE_BUILDER; PUSH_PULL -> PUSH_PULL; RESHAPE -> SCULPT;
  MESH_EDIT -> MESH_EDIT.
- `featureOfMenuId(id): Feature?`: exact ids first, then the longest prefix on a dot boundary. Exact: `plate.add.svg` ADD_SVG,
  `plate.add.part` SHAPE_BUILDER, `plate.add.calibration` CALIBRATION, `object.edit_shape` SHAPE_BUILDER, `object.lay_on_face`,
  `object.cut`, `object.paint` (PAINT_COLOR), `object.layer_height`, `object.settings`, `selection.assemble`,
  `plate.edit.reshape` SCULPT, `plate.edit.push_pull` MESH_EDIT (it runs `Tool.MeshEdit()`, MT:266-268),
  `plate.edit.mesh.boolean|simplify|deform|blend|hollow` their own ids, `plate.edit.mesh.repair|check` MESH_REPAIR,
  `plate.edit.builder` SHAPE_BUILDER, `plate.arrange.snap`, `plate.arrange.move_lock`, `plate.measure`, `view.section`,
  `view.realistic|layer_lines|edge_outline|wireframe|light|bounding_box|dimensions` VIEW_EXTRAS. Prefixes: `selection.align`
  ALIGN, `plate.edit.split` SPLIT, `plate.edit.volume` VOLUMES, `plate.meshedit` MESH_EDIT, `reshape` SCULPT. Anything else -> null.
- `toolAfterLevelChange(tool: Tool, level: FeatureLevel): Tool` = `tool` if its feature shows at `level`, else `Tool.None`.
  Like `toolAfterScreenChange` (AppState.kt:94), but in `FeatureLevel.kt`.
- `levelSummary(level): LevelSummary(shows: List<Int>, adds: List<Int>, hides: List<Int>)`: distinct summary strings in registry
  order. `shows` = level <= `level`; `adds` = level == `level`; `hides` = level > `level`. The Settings picker and the onboarding
  picker both render it, so the texts cannot drift from the registry.

## 3. Setting and migration

- Keys in `app_settings`: `feature_level` (enum name) and `feature_level_asked` (boolean). Getters in `AppSettings` next to
  `focusRoom` (core/AppSettings.kt:187-190). The `feature_level` getter falls back to EVERYTHING for an unknown value (never hide
  by accident); migration always writes a real value, so the fallback only covers a corrupt file.
- **New vs existing install:** `internal fun migrateFeatureLevelPrefs(prefs)` beside `migrateOldLayoutPrefs` (:477). If
  `feature_level` exists, do nothing. Else, if `prefs.all` is empty this is a new install: write STANDARD and leave
  `feature_level_asked` unset (false). Otherwise write EVERYTHING and `feature_level_asked = true`.
- **Where it runs:** first line of `AppSettings.init` (:20), before `migrateSecrets()` (an old file holding only `ai_token`
  would look empty after that move). Nothing writes `app_settings` earlier: OrcaApp.kt:21 builds AppSettings before
  `Tuning.init`, and CrashReport has its own file (CrashReport.kt:18).
- A restored old backup (core/AppBackup.kt:39 includes `app_settings`; restore restarts the process) has no key and is not
  empty: Everything. An install that never finished printer setup may be empty: treated as new, which is right.
- State: `ChromeState` (ui/AppState.kt:322) gets `featureLevel: FeatureLevel = EVERYTHING` and `featureLevelAsked: Boolean = true`.
  These defaults keep existing JVM tests (MenuTreeTest builds `ChromeState(focusRoom = ...)`) on today's UI. `Store` loads both
  next to `focusRoom = settings.focusRoom`.
- VM (next to `setFocusRoom`, VM:511): `setFeatureLevel(level)` and `chooseFeatureLevel(level)` (the picker's Continue: sets the
  level and `featureLevelAsked = true`).

## 4. Level-drop behaviour (`AppViewModel.setFeatureLevel`)

1. Store the level, update `chrome.featureLevel`.
2. If a room is open and `focus.tool.feature()` is hidden: `closeRoom()` (VM:191; keeps the work, sets the tool to None, ends the
   visit as one plate step). Do not write `focus.tool` directly.
3. Else, if `toolAfterLevelChange(tool, level)` is None and the tool was not: `scene.setTool(Tool.None)`, so `lastPaint` and the
   mesh-edit selection are cleaned up the usual way.
4. Clear `workspace.freezeAsk` (ui/FocusRoom.kt:41) when its `tool` or `room` is hidden.
5. If the builder is in Push / pull mode (`shapes.faceMode`) and PUSH_PULL is hidden: `shapes.setPushPull(false)`.
6. Nothing else: an OpenSCAD panel on a now-hidden tab falls back by `tabs.getOrElse(tab) { tabs[0] }` (SE:139).

**setTool guard** (ui/SceneController.kt:456): first line of the launched block, before `freezeGuard`:
`if (!store.value.shows(tool)) return@launch`. This one check covers buttons, the context menu, hardware keys
(ui/MainActivity.kt:321-328: F, C, L, P, H, N, U all go through `setTool`, `startCut` :239 or `openPaint` :427), shortcuts, stale
menus and the freeze dialog's follow-up. It must come before `freezeGuard`, or a hidden Reshape on a design would still ask
"Keep as a fixed shape?".

## 5. The Focus room split

The room is on by default (core/AppSettings.kt:190) and is the only way to edit a shape when it is on, because `roomOwnsShapes`
(ui/FocusRoom.kt:79) removes Edit in builder (PO:412, MT:298-299) and More > Sculpt / Mesh edit (PO:731). So:

- `canEditShape` (ui/FocusRoom.kt:68) also requires `shows(SHAPE_BUILDER)`. At Simple there is no Edit shape anywhere; every
  caller (PO:383, PO:712, MT:217) follows.
- `ROOM_TOOLS` (ui/prepare/RoomToolbar.kt:44) is filtered by `state.shows(entry.tool.feature())`. Standard sees Shapes and
  Sketch; Everything sees all five.
- `defaultRoomTool(kind, level)` (:61): a MESH opens on PUSH_PULL only when PUSH_PULL shows; otherwise on SHAPES.
- `openRoom` (VM:141-167): for a MESH whose default is SHAPES, do not call `scene.setTool(Tool.MeshEdit(...))` (VM:161). Call
  `setRoomTool(RoomTool.SHAPES)` instead. That is the existing wrap path (`routeRoomTool`, VM:229-246: `scad.editMesh`, then
  `roomFloor`). A visit that only wrapped is discarded at Done (`leavesNothing`, VM:198-201), so the mesh is untouched unless the
  user added shapes. This lets a Standard user add a hole to a downloaded STL, the same thing Edit in builder did before the room.
- `setRoomTool` (VM:217) returns early for a hidden room tool.
- The Experimental section (MS:222) is Everything, so Standard cannot turn the room off: Standard's shape editing runs through it.

## 6. Settings row and onboarding picker

- **One shared composable** `FeatureLevelPicker(level, onPick)` in a new file `ui/settings/FeatureLevelPicker.kt`: three
  selectable cards (radio rows), each with the level name and the generated text from `levelSummary`:
  Simple "Shows: ... Hides: ...", Standard "Adds: cut, paint colours, paint supports, shape builder, split, assemble, layer
  height, calibration, ... Hides: reshape, mesh edit, push / pull, mesh tools, ...", Everything "Adds: ..." and nothing hidden.
- **Settings:** a block that is always open, at the top of More, after Recent (MS:87-91) and before the Calibration title (MS:93).
  Title "Tools to show", then the picker, then one line: "Hidden tools leave the menus. Your projects keep everything, and you
  can switch back any time." Tapping a card calls `vm.setFeatureLevel`.
- **Onboarding:** the app's first-run flow is the printer setup (`Phase.SETUP`, VM:97-99; screen `PrinterSetupScreen`,
  ui/AppScaffold.kt:145; it ends in `applyPrinterSelection`, ui/PresetController.kt:37-46, which sets `Phase.READY`). There is
  no later first-run step, so add a one-screen dialog `FeatureLevelDialog`, mounted in `MainLayout` (ui/AppScaffold.kt:156)
  while `phase == READY && !chrome.featureLevelAsked`. That is right after printer setup on a new install, and never on a
  migrated one. Title "How many tools do you want to see?", the picker with Standard preselected (the stored level), a line
  "You can change this later in More > Tools to show.", one button "Continue" -> `vm.chooseFeatureLevel(selected)`. Back or a tap
  outside counts as Continue with the current selection, so the dialog never comes back. The coach strip (PO:187) shows after it.
- **More rows by level:** Calibration title and both entries (MS:93-95) need CALIBRATION; AI tools (MS:128) AI_TOOLS or
  `chrome.aiTools` on; the plugin list inside Orca Cloud (ui/settings/OrcaCloudSection.kt:117-136) PYTHON_PLUGINS (sign-in rows
  stay); Tuning (MS:148) TUNING; Design mode (MS:180) DESIGN_MODE; Experimental section (MS:222) EXPERIMENTAL. The edge handle
  prefs (MS:227, ui/theme/DesignPanel.kt:149) use `edgeMenuOn`. Expert settings (MS:112) is not touched. The plugin picker in the
  settings editor (SettingsEditor.kt:575) is a slicer option, not a tool: leave it.

## 7. JVM tests

- **FeatureLevelTest (T1):** level order; `shows` per level for one feature of each level; every Feature has a summary;
  `Tool.feature()` for every Tool type and all four paint kinds; `RoomTool.feature()` for all five; `featureOfMenuId` for every id
  of MT:201-333 and the view ids (a fixed list in the test), prefix only on a dot boundary
  (`plate.edit.splitx` -> null), unknown -> null; each menu id that opens a tool maps to that tool's feature (cut, paint,
  reshape, push_pull, measure, layer_height, lay_on_face), so the edge menu and the buttons agree; `toolAfterLevelChange` for
  each tool at each level (seam at Standard -> None, support kept, Sculpt at Standard -> None, Cut at Simple -> None).
- **LevelSummaryTest (T1):** for each level, `adds` and `hides` are disjoint and have no duplicates; `shows + hides` is every
  summary; Everything hides nothing; Simple adds == Simple shows; Standard adds contain split, assemble, layer height, calibration;
  Standard hides contain reshape, mesh edit, push / pull, mesh tools, volumes, OpenSCAD code; order follows the registry.
- **FeatureLevelMigrationTest (T1, the FakePrefs pattern of core/LayoutLabMigrationTest.kt):** empty prefs -> STANDARD, asked
  false; prefs with any key -> EVERYTHING, asked true; prefs holding only `ai_token` -> EVERYTHING; key already present ->
  no write; running twice -> the second run writes nothing; unknown stored value -> getter gives EVERYTHING.
- **MenuTreeTest additions (T4):** at Simple and Standard, `flattenShown` holds no node whose feature is hidden; at Simple the
  `plate.edit` branch is gone; with the default ChromeState (Everything) the existing expectations are unchanged.
- **ShortcutsTest additions (T4):** the dock list drops level-hidden ids but the stored list keeps them (they come back at
  Everything).
- **FocusRoomTest additions (T5):** `canEditShape` false at Simple; `defaultRoomTool(MESH, STANDARD) == SHAPES`,
  `(MESH, EVERYTHING) == PUSH_PULL`, `(DESIGN, any) == SHAPES`; the room tool list per level.

## 8. Build tasks

Order: **T1 alone first** (everything else needs its API), merged; then **T2-T5 in parallel**, each cut from T1's merged tip
(start with `git reset --hard <tip>`, report the base). No two tasks in a wave share a file. Done-when for every task:
`:app:compileDebugKotlin` and `:app:testDebugUnitTest` green on its branch.

**T1: registry, setting, migration, drop behaviour, tests** (sonnet/high)
Owns: new `ui/FeatureLevel.kt`; `core/AppSettings.kt`; `ui/AppState.kt` (ChromeState fields only); `ui/Store.kt`;
`ui/AppViewModel.kt` (only `setFeatureLevel`, `chooseFeatureLevel`); `res/values/strings.xml` and `res/values-de/strings.xml`
(the summary names and the three level names only); new tests FeatureLevelTest, LevelSummaryTest, FeatureLevelMigrationTest.
Done when: sections 2-4 exist as written, the three test classes pass, and with the default ChromeState the app looks unchanged.

**T2: Settings UI and onboarding picker** (sonnet/high)
Owns: new `ui/settings/FeatureLevelPicker.kt`; `ui/settings/MoreScreen.kt`; `ui/settings/OrcaCloudSection.kt`;
`ui/theme/DesignPanel.kt`; `ui/AppScaffold.kt` (dialog mount only); both strings.xml files (picker and dialog texts).
Done when: section 6 works; a fresh install shows the dialog once after printer setup with Standard preselected; the texts come
from `levelSummary` only (no hand-written tool lists in strings).

**T3: toolbar, Object (long-press) menu, View and plate menus, setTool guard** (sonnet/high)
Owns: `ui/prepare/PrepareOverlay.kt` (the whole file), `ui/SceneController.kt`, `ui/components/Viewport.kt`.
- ToolButtons: snap PO:670 and move lock PO:671 (shown while on); assemble PO:675; lay on face PO:678; cut PO:681; sculpt
  PO:684; paint PO:687; layer height PO:688; split PO:694-699; measure PO:740.
- More menu PO:701-737: Edit shape follows `canEditShape`; the volume group PO:713-718 needs VOLUMES; the mesh group PO:719-727
  shows only the rows whose feature shows (and its header only if one does); Sculpt / Mesh edit PO:731-733 need SCULPT /
  MESH_EDIT; Measure PO:735 MEASURE. Hide the More button when no row is left (at Simple).
- Object menu PO:393-406 align, PO:407 assemble, PO:412-414 Edit in builder (SHAPE_BUILDER), PO:417 lay on face, PO:425 Add
  modifier (VOLUMES), PO:427 Boolean, PO:430 object settings, PO:439 SVG; PO:441 `DesignEntries` is gated inside that file (T4).
- View menu PO:528 section and PO:533-566 extras (each shown while checked); plate menu PO:583 Layer G-codes; add-plate "+"
  PO:483 (PLATES). Switcher, plate type PO:579 and delete PO:584 stay.
- PO:159 and PO:376: `edgeMenuOn` instead of `chrome.edgeMenu`; same in Viewport.kt:397.
- setTool guard at SceneController.kt:456 (section 4).
The coach strip's step 1 (PO:334) adds a plain cube shape (Simple), so it needs no gate.
Done when: at each level the buttons and menus match the registry, and a hidden tool cannot be opened by key.

**T4: Add menu, menu tree, shortcuts, Prepare panel, Preview** (sonnet/high)
Owns: `ui/prepare/PrepareDialogs.kt`, `ui/prepare/DesignEntries.kt`, `ui/prepare/MenuTree.kt`, `ui/prepare/Shortcuts.kt`,
`ui/prepare/ShortcutDock.kt`, `ui/prepare/PreparePanel.kt`, `ui/preview/PreviewPanel.kt`, tests MenuTreeTest and ShortcutsTest.
- AddMenu PD:82 SVG, PD:88-89 Calibration; `DesignEntries` (DesignEntries.kt:35) needs SHAPE_BUILDER.
- `MenuNode.shown` (MT:111) = `visible(state) && (state.showsMenu(id) || checked?.invoke(state, null) == true) && (isLeaf ||
  children.any { it.shown(state) })` (a toggle that is on stays). With the edge menu on, `ToolButtons` is not composed (PO:159),
  so this is the only gate there; it uses the same features as T3's buttons.
- Shortcuts: add `Shortcuts.forState(state, ids, reshaping) = forContext(ids, reshaping).filter { state.showsMenu(it) }` and use
  it at ShortcutDock.kt:75. `forContext` (Shortcuts.kt:32) and `blockedReason` (:63, its `visible` read at :67) stay as they
  are: hidden ids never reach them. The stored list is not changed.
- PreparePanel: "Add mix" PP:305 FILAMENT_MIX (existing mix slots stay); flushing PP:306 and prime tower PP:315 MULTI_FILAMENT;
  overhang chip PP:477-491 OVERHANG_VIEW; object settings button PP:620 OBJECT_SETTINGS; parts list PP:624 stays (data);
  `LayerRanges` (PP:672): its "+" needs LAYER_HEIGHT, and the block shows only when it has ranges or the "+" shows.
- PreviewPanel: `LayerTools` "add G-code at layer" (PreviewPanel.kt:270-277) needs LAYER_GCODES.
Done when: the T4 tests pass and the edge menu at Standard shows no Everything entry.

**T5: Focus room, builder, OpenSCAD editor, paint kinds** (opus/high: the room routing is the riskiest change)
Owns: `ui/FocusRoom.kt`, `ui/prepare/RoomToolbar.kt`, `ui/AppViewModel.kt` (only `openRoom` and `setRoomTool`),
`ui/scad/ScadEditor.kt`, `ui/scad/ShapeBuilder.kt`, `ui/prepare/PaintShop.kt`, test FocusRoomTest.
- Section 5 in full.
- SE:138 `tabs`: for a shape design (`builder`) keep "code" only with SCAD_CODE and "custom" only with SCAD_CUSTOMIZER (dims are
  in the Shapes tab, SB:250, so nothing is lost). A code design (`s.shapes == null`) keeps both tabs: it was opened on purpose
  from a `.scad` file (FileController.kt:69-74), and an empty list would crash `tabs[0]`. The header New / Open / Save
  (SE:249-251) and the template gallery (SE:206) need SCAD_CODE for shape designs.
- ShapeBuilder: Import STL chip SB:201 BUILDER_IMPORT_STL; the Push / pull card SB:189-191 and chip SB:514 PUSH_PULL.
- PaintShop.kt:75-76: only the kind chips whose feature shows.
Done when: at Standard, Edit shape on a design opens on Shapes, on a mesh opens on Shapes through the wrap, Done with no change
leaves the mesh as it was, and no room tool beyond Shapes / Sketch shows.

## 9. W4 check list (WSA, hidden virtual display only; never the user's screen or the phone's main screen)

1. Fresh install (clear data): printer setup, then the level dialog with Standard selected; Continue; restart, no dialog.
2. Upgrade over the current release with data: no dialog, More shows Everything.
3. Each level, layout dumps of: empty plate, one / two selected, long-press, Add, More, View, Objects tab, the room on a design
   and on a mesh, builder, paint shop, More (settings). No entry above the level anywhere.
4. Hardware keys C, F, L, P, H, N, U at Simple: nothing opens. P and H at Standard: nothing opens; L and N do.
5. Level drop mid-tool: Reshape open -> Standard: tool closes. Room on Mesh edit -> Standard: room closes, work kept. Paint seam
   -> Standard: paint closes. Move lock on -> Simple: the lock button still shows and unlocks.
6. Edge menu on, then Standard: the button column is back; back to Everything: the edge menu returns with its shortcuts.
7. A 3MF with parts, height ranges and two plates at Simple: parts list, ranges and plate switcher all show.
8. MCP at Simple: `object_sculpt`, `object_deform` and `object_select` still work.
Then one CI build, install on the phone (memory: no question), launch, close-out questions.

## 10. Later (logged, not built now)

A single "Show advanced tools" switch in Settings (user, 2026-12-03). With this registry it is one `SwitchRow`: checked when
`featureLevel == EVERYTHING`; on -> `setFeatureLevel(EVERYTHING)`, off -> `setFeatureLevel(STANDARD)`. No registry or gate
changes. It could replace the three-card picker or sit under it. Also logged from the preplan: "Show anyway" per feature, only
if asked.
