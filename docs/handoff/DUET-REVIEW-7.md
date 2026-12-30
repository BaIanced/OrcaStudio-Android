# Review 7: older fixes never run on a device, and the MCP wiring (task 7)

Base: the work branch at ed634b9. Backlog lines read: "Blitz 10 leftovers", "Blitz 12 not covered", "Blitz 16 leftovers",
"Blitz 17/18 leftovers" (the "Not run" and "Fixed, unverified" lines), "Blitz 22, not run on a device" and "Blitz 24,
d538a39b", without what review 5 already covers (GitHub form, change or re-slice during a save, queued Moonraker job).
Then the MCP wiring in `McpTools`, `PresetTools` and `FileController`. Line numbers are in this branch, after its fixes;
paths are under `android/app/src/main/java/app/orcaandroid/` unless they start with `core/jni/` (`android/core/jni/`).

## 1. What was checked, and what was not
- **Nothing ran on a device or an emulator, and no Gradle build was made** (no Android SDK here). The verdicts are by
  reading: each fix in its commit and in the current code, tried against order of events, rotation, background, process
  death, plate switch, cancel.
- The Kotlin of the app, without `ui/MainActivity.kt`, was compiled on a plain JVM against the Android 15 classes, the
  desktop Compose libraries and small stand-ins for AndroidX: 0 errors. All unit tests in `app/src/test` ran that way:
  1242 passed before the changes, 1251 after. This finds type and logic errors, not Android build errors: CI has to build it.
- Not compiled: `ui/MainActivity.kt`, `src/debug`, `src/testDebug`, `androidTest`, and all C++ (none was changed).
- The tests for the fixes were checked by breaking the fix again where that says something (edit cut off, out of memory,
  third finger): they fail then.

## 2. Verdicts
Holds 23, broken 1 (fixed here), can't be told by reading 2.

| # | Fix (commit) | Verdict | File:line | The one device step that settles it |
|---|---|---|---|---|
| 1 | MakerLab exports (blitz 10) | Can't be told by reading: the app takes blob, data and http downloads, what the MakerLab page hands over is not in the source | ui/models/ModelsScreen.kt:451 | Export an STL and a 3MF from one MakerLab tool: both open in the app |
| 2 | Recentring when the printer changes on another tab (65b9c92d) | Holds: a bed of another size asks for the framing, also when the view comes back later | ui/components/Viewport.kt:849, render/PlateRenderer.kt:609 | On the Device tab pick a printer with another bed size, back to Prepare: the whole bed is in view |
| 3 | Dialog when a site prepares longer than 10 s (blitz 10) | Holds, the gate is tested (PageSafetyTest) | ui/models/ModelsScreen.kt:472 | Start a MakerWorld download that takes over 10 s: one question, the file opens after Allow |
| 4 | Tab underline after restoring a code design (a3275e19) | Holds: the tab row is made anew for each load, with the current tab | ui/scad/ScadEditor.kt:184 | Leave a code design on Customize, close the app, open the draft: underline below the shown tab |
| 5 | `rowKeys` with the keyboard closed (50310d30) | Can't be told by reading (which field a closed keyboard leaves focused is up to the system). Harmless either way | ui/components/ScrollFocus.kt:105 | Hardware keyboard, on-screen keyboard closed, focus a value field, arrow up / down: list scrolls or value steps, not both |
| 6 | Prime tower on a round bed (687e8d69) | Holds | core/jni/OrcaScene.cpp:313 | A real delta profile with two filaments: tower wholly on the round bed |
| 7 | Rotate with a sweep path open (b5b18973) | Holds: the open sketch is kept in the controller | ui/ShapeController.kt:419 | Open a sweep path, rotate: the path is still open, with its points |
| 8 | Align in a focus room (077efb66) | Holds: not reachable, one copy is selected there | ui/SceneController.kt:204 | None needed |
| 9 | Home during the update install prompt (d344b7e5) | Holds | update/UpdateManager.kt:158 | Install an update, Home at the system prompt, back: the app offers Install again |
| 10 | Relaunch from Recents (f8c46949) | Holds: the old file intent is not run twice | ui/MainActivity.kt:68 | Open an STL from Files, Back and quit, start from Recents: the STL is not added a second time |
| 11 | Crash record filter (d35659e0) | Holds | CrashReport.kt:89 | Swipe the app away or `am force-stop`, start: no crash dialog |
| 12 | Tap in the corner beside a round bed (4cfd8f03) | Holds | render/BedShape.kt:31, render/PlateRenderer.kt:577 | Two plates with a round bed, tap the corner of the other plate's square: plate not chosen |
| 13 | A still view redraws when the plate's look changes (8c94244b) | Holds: the bed strips and the wrapping area are in the key too | render/PlateRenderer.kt:805 | Supersampling "still", change the plate type: drawn at once |
| 14 | Third finger during a pan (15cca900) | **Broken, fixed in d8b3fb5b.** Only a running pan was covered. Steps: pinch with two fingers, put a third finger down far away (or lift it): the midpoint jumps, the pinch turns into a pan, and that pan catches up from the old midpoint, so the view jumps. A quick three-finger tap also opened the context menu | render/PlateView.kt:610, :625, render/TwoFingerGesture.kt:43 | The same steps: the view stays |
| 15 | Third finger in the shape builder (298023cd) | Holds: that view has no catch-up | render/MeshPreviewView.kt:584 | Pan with two fingers in the builder, add and lift a third: no jump |
| 16 | A pinch in the shape builder keeps the selection (ee64a93a) | Holds | render/MeshPreviewView.kt:477 | In the builder select a shape, pinch with the first finger still beside it: shape stays selected |
| 17 | Tower dragged out and back in one move (89893557) | Holds | render/PlateView.kt:434 | Drag the tower away and back to its place, lift: tower drawn where it stands |
| 18 | Shadow with large projects of many plates (a141eb92) | Holds | render/SceneEffects.kt:291 | 20 plates, contact shadows on: shadow under the far plates |
| 19 | Tap, double tap and drag on the lift dot (a85234bc) | Holds | render/PlateView.kt:955 | Tap the dot, double tap it, drag it: each does its own thing |
| 20 | Plugin page (2ef3a113, 22ea32ed, 85f38089) | Holds | ui/settings/PluginPage.kt, ui/settings/PluginChannel.kt | Open a plugin with a settings page, change a value, close, open again: value kept |
| 21 | Orca Cloud policy links (1cc85c06) | Holds: only the sign-in's own pages stay inside | ui/settings/OrcaCloudSection.kt:330, :355 | Sign-in dialog, tap the privacy policy: the browser opens it, the dialog stays |
| 22 | Bambu sign-in new-window links (c8256340) | Holds | ui/device/BambuAccountSection.kt:167 | The same with a link of the Bambu sign-in |
| 23 | `.gcode.3mf` with two filaments or plates (32b98e7f, 08123c8e) | Holds: one plate per file (always `plate_1`), with the filaments of its slice | core/jni/OrcaProject.cpp:349 | Two plates, two filaments, save plate 2, open the file in the desktop: its G-code, both filaments |
| 24 | Close and reopen with a large project (61ad80d0, e79fc3f3) | Holds, one narrow case suspected (section 4) | ui/FileController.kt:483, :489, core/SessionFiles.kt:50 | A project of 100 MB, Back and quit, start at once: same project, no "restore" question |
| 25 | Imported preset that changes the bed areas (478c885f) | Holds: the import selects the printer again and draws a new scene | core/jni/OrcaProject.cpp:460, :472, ui/PresetController.kt:402 | Import a preset of the current printer with another `bed_exclude_area`: the area is drawn at once |
| 26 | Tap or part beside a round bed (478c885f) | Holds | core/jni/OrcaScene.cpp:83, :421 | A part half over the edge of a round bed counts for the plate, one wholly in the corner does not |

## 3. MCP and FileController wiring
Read for: work on the wrong thread, a reply before the work is done, a failure answered as success. The parts that need no
app are now in `ai/McpCalls.kt`, with `McpCallsTest`. All 11 are fixed, one commit each.

| # | Broken, with steps | Fixed in | File:line | Device step |
|---|---|---|---|---|
| M1 | AI tools switched off (or the LAN switch) during a plate or mesh edit: the call was cut between the engine and the app, which went on showing the old plate | 368a24b1 | ai/McpTools.kt:987, :1142 | A slow `mesh_edit`, switch the tools off meanwhile: the edit shows |
| M2 | `undo`, `redo`, `new_project` refused by the engine: answered as done | 43504b72 | ai/McpTools.kt:768, :780 | `undo` with a damaged history (hard to make): an error |
| M3 | A tool runs out of memory: connection closed, no answer | fc02c265 | ai/McpTools.kt:356 | `mesh_edit` subdivide on a huge mesh, small device: an error reply |
| M4 | `shape_merge` that ended with a message only: answered as merged; after an old preview error: "Merge failed" on a finished merge | 7ce17c16 | ai/McpTools.kt:144 | Merge after a failed preview: no "failed" |
| M5 | `design_to_plate` during a running render: "Placed" for the older design; stopped in the app: "Placed ... as null"; one failed part: "Not placed" with the rest on the plate | 6f822d16 | ai/McpTools.kt:1503, :445 | Change the design while it renders, `design_to_plate`: the new design is on the plate |
| M6 | `settings_edit` with `slot_colour`: answered before the engine had the colour | 940f7fa2 | ai/PresetTools.kt:227, :240 | Set a colour, `slice` at once: preview in the new colour |
| M7 | `settings_edit` with `parallel_printheads_count`: `bed_exclude_area` stayed, the printer editor sets it | b14f7aff | ai/PresetTools.kt:245, ui/settings/SettingGuards.kt | OrangeStorm Giga, set the count to 2 by tool: half the bed is excluded |
| M8 | `view_set` with view fit: answered after 150 ms, on a large scene with the old camera | e7ffd722 | ai/McpTools.kt:556 | Large plate, `view_set` fit, then `view_state`: the same camera |
| M9 | `object_select` in the focus room changed the selection below its tools | c7553eab | ai/McpTools.kt:316 | Focus an object, `object_select` another: an error |
| M10 | `design_set` with a new name only: "Nothing changed." | f4d2dbad | ai/McpTools.kt:1293 | The same call: the new name in the reply |
| M11 | Save G-code (also `.gcode.3mf`) with the slice gone, because the app was closed behind the file dialog: an empty file and no word | b2c374c9 | ui/FileController.kt:617, :666 | Save, kill the process with the file dialog open, pick a name: "Not saved" |

M2, M4 to M6 and M8 to M11 are tested only where a text or a decision could be taken out; the calls themselves are not.
Read and in order: the Allow question and held imports, `slice`, `export_gcode`, `preset_save`, `preset_delete`,
`preset_select`, `filament_slots`, the plate edits' threads, tuning and sculpt.

## 4. Found on the way, not fixed
- Reopening at once after closing (#24): the new window loads the presets (`ui/AppViewModel.kt:146`) without waiting for
  `SessionFiles.lock`. If the closed window's last save still waits for the engine then, it may fail and the older saved
  session is kept. Suspected, not seen. Waiting for the lock before the load would close it.
- An empty file stays where the name was picked in M11: the system's file dialog made it. Deleting a file the user picked
  (it may have replaced an older one) needs a decision.
- `export_gcode` without a name fails with "Bad name" when the project or object name holds a "/" (`ai/McpTools.kt:801`).
- `object_fit_check` with fix answers success when only some of the copies fit afterwards.
- Two clients: one can change presets while a `preset_save` of the other waits for Allow; what is saved is then newer
  than what the question showed.
