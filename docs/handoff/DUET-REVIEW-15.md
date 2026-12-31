# Review 15: presets and the settings editor (task 15)

Base: the work branch at 220825fd. Line numbers are in this branch, after its fixes. Paths are under
`android/app/src/main/java/app/orcaandroid/` unless they start with `core/jni/` (`android/core/jni/`) or are desktop files
(`src-orca/src/...`, read at the pinned commit).

## 1. What was read and run, and what was not
- Read in full: all owned files, `core/Mix.kt`, and the callers in `AppState`, `FileController`, `PreparePanel`, `OrcaEngine.cpp`,
  `OrcaProject.cpp` and `OrcaTools.cpp`. No finding in `SettingHeading`, `JsonText`, `PrinterSetupScreen`, `AppSettings`.
- **Second reader:** there was no second agent for this task. Each finding was read again from the opposite side (what would make it
  harmless?). That dropped one fix (multiline infill) and the rows of "no difference" in section 4.
- **Nothing ran on a device, and no Gradle build was made.** The app's Kotlin (without `MainActivity.kt`) was compiled on a plain JVM
  against the Android 15 classes, desktop Compose and stand-ins for AndroidX: 0 errors. Unit tests that way: 1290 passed, 27 of them new.
  With the fixes broken again in a copy, 22 of the touched tests fail, at least one for each tested fix. The commits were compiled together, not one by one.
- `OrcaExtras.cpp` and `OrcaTools.cpp` (with `OptionToggles.hpp`) passed a compiler syntax check against the libslic3r headers; they were
  not linked and no calibration was sliced. `core/tests/printer_config_test.cpp` ran, and the function gave "yes" for the real H2D file.
  **CI doesn't run that test yet:** it needs `printer_config` in the loop of `android-apk.yml` and `-I ../../../src-orca/deps_src`.
- Finding 1 was shown with the unmodified `PressureEqualizer.cpp` in a small program: slope 200, a half circle, then a line. The line came
  out as short moves that start where the arc started, 40 mm from where it ends.
- Fixes without a unit test (they need Compose or the engine): 4, 5, 9, 10, 15, the question in 12, and the calls around the tested functions.

## 2. Findings, all fixed ones confirmed by reading (1 also by a run)
Severity: L = data loss, P = wrong print or wrong result, A = annoyance.

| # | Sev | Finding and what the user sees | File:line | Fix | Device step |
|---|---|---|---|---|---|
| 1 | P | Extrusion rate smoothing with arc fitting on: the app only greys arc fitting, the slicer gets both, and the smoothing step can't read arcs: extrusion from the wrong place after every arc. Bambu profiles have arc fitting on. Same for "Reverse only internal perimeters", which needs threshold 0 | ui/settings/SettingGuards.kt:95, ui/PresetController.kt:192 | e432ce41 | Bambu process, smoothing 200, slice a cylinder, export: no G2/G3 in the G-code |
| 2 | P | "0,25" typed with a comma is read as 0 (in a list as two values); "abc" as 0; numbers past the limits are taken. The red outline was the only sign | ui/settings/SettingsEditor.kt:743 | c4413561 | Type 0,25 in Layer height: it becomes 0.25. Type 9999 in Sparse infill density: 100 % |
| 3 | A | The same number written another way (15 for 15%, 0.20 for 0.2) counted as "modified" | same | c4413561 | Type 15 over 15%: no dot |
| 4 | P | A value typed for filament 1 went to filament 2 when chip 2 was tapped before leaving the field, or was lost (also on another tab, Back, Save as) | ui/settings/SettingsEditor.kt:702, ui/PresetController.kt:465 | 9eaadc39 | Two slots, type a temperature for 1, tap 2, tap 1: the value is in 1 only |
| 5 | P | A part's settings showed the process's value where the object has its own. Object 50 % infill, process 15 %: the part said 15 % and printed 50 % | ui/settings/SettingsEditor.kt:136 | fe1972d6 | Object infill 50 %, open a part of it: 50 % |
| 6 | P | Removing a filament slot left mixes and the support, interface, brim, tower and wall filament numbers as they were: they pointed at the next filament or at none | ui/PresetController.kt:793 | bf471689 | Three slots, Support filament 3, remove slot 1: Support filament is 2 |
| 7 | P | Saving, resetting or deleting the preset of a mixed slot turned it into a plain filament; the recipe was also written into the saved preset | ui/PresetController.kt:775 | bafba627 | Mixed slot, change its temperature, Reset all: still mixed |
| 8 | P | After a filament preset was deleted, switching printers and back dropped its slot: the later slots moved up, objects printed with another filament | ui/PresetController.kt:767 | 31eb8370 | Slot 1 a user preset, slot 2 PETG, delete the preset, switch printer and back: PETG is still slot 2 |
| 9 | P | After a profile update the editor of slot 3 showed slot 1's values, and typing one of those did nothing. Two quick picks could put back the first one's values | ui/PresetController.kt:124 | d6b4296a | Slot 3 in the editor, update the profiles: the values stay slot 3's |
| 10 | P | Calibration prints differ from the desktop at this pin: outer wall retraction on in the pressure advance and retraction tests, input shaper left on in the cornering test, volumetric limit lifted in the shaper tests, flow test without its seven surface settings, smooth timelapse kept | core/jni/OrcaExtras.cpp:470 | 8877ab9b | Slice each test here and on the desktop: same settings block at the end of the G-code |
| 11 | P | Pellet printers: the pellet flow had no effect, the slicer reads only the filament diameter | ui/settings/SettingGuards.kt:105 | 9db9f4fa | Pellet printer, change the flow, slice: other E values |
| 12 | L | Saving under the name of another preset replaced it without a word, also one made for another printer. The suggested name ("0.20mm Standard - Custom") is the same for every printer | ui/settings/SettingsEditor.kt:220 | 870d052d | Save twice under one name from two system presets: the second asks |
| 13 | L | A name with / : ? etc. can't be a file: the preset looked saved and was gone after a restart | ui/settings/SettingGuards.kt:88 | 870d052d | Save as "a/b": OK stays off |
| 14 | L | Profile update: the vendor's folder was deleted before the new one was copied; a full disk or a closed app left half of it | core/ResourceStore.kt:281 | a02b7bc3 | Update profiles, force-stop near the end, start: printers and presets are there |
| 15 | P | A double tap on the update chip ran two updates in one folder | ui/PresetController.kt:700 | aae7160b | Double tap the chip: it counts up once |
| 16 | A | Checking for updates offline said "All profiles are up to date" and skipped the daily check | core/ResourceStore.kt:272 | 511499ec | Airplane mode, More, check: a network error |
| 17 | A | Clumping detection never showed: the desktop's per-printer lookup was a stub that says no, so the question of task 6 could not show either | core/jni/PrinterConfig.hpp:14 | dbf8560f | H2D profile: "Enable clumping detection" is in the process's list |
| 18 | A | The mixed temperature error sent users to the desktop's Preferences: the sentence changed upstream | ui/settings/SettingPath.kt:20 | 86897f82 | PLA and PETG on one plate, slice: the message names More > ... |
| 19 | A | Plugin picker with two plugins showed one unticked "A;B"; an AI edit with a list of texts became one text | ui/settings/SettingsEditor.kt:648, ai/PresetTools.kt:375 | b6cc2298 | Tick two plugins, reopen the picker: both ticked |
| 20 | A | Print doctor said "nothing to change" on printers with one value per nozzle ("220,220") | ui/settings/PrintDoctor.kt:65 | 64f8f35e | H2D, Stringing: a temperature change is offered |

## 3. Confirmed, not fixed
| Sev | Finding | File:line | Why not |
|---|---|---|---|
| L | Picking another printer, process or filament preset drops the unsaved edits without asking. The desktop asks (save, discard, transfer), the MCP tool refuses | ui/PresetController.kt:127 | **User decision** |
| P | The object, part and range editors offer every process option. Those that aren't per object (skirt, prime tower, travel speed, arc fitting ...) are stored and do nothing. The desktop lists only the per-object ones (Tab.cpp:4279) | core/jni/OrcaTools.cpp:1840 | Task 16's file: add the others to `hidden` when `object` is given |
| P | Two-nozzle printers: a process edit replaces the list with one value per nozzle that the engine has put together, and a filament edit takes only its first entry | core/jni/OrcaEngine.cpp:590, :596 | Task 17's file |
| P | Opening a project keeps only the first value of a process option that has one per nozzle | core/jni/OrcaProject.cpp:316 | Task 17's file |
| P | Removing a slot leaves objects and painted colours on their old numbers; the desktop moves them (Plater.cpp:22830) | core/jni/OrcaScene.cpp | Engine work, task 16 |
| P | A pinned setting on Prepare: typed, keyboard open, Slice tapped: the slice may use the old value (suspected) | ui/settings/SettingsEditor.kt:836 | Needs a device |
| A | A filament option that says "nil" (use the printer's value) shows as Off or "nil", and can't be set back to it except by Reset | ui/settings/SettingsEditor.kt:615 | New control |
| A | The doctor's filament changes go to the slot last opened in the editor and don't say which; retraction length does nothing if the filament has its own | ui/settings/PrintDoctor.kt:226 | Needs a text |
| A | Importing says how many files were picked, not how many presets came in. Exporting a system preset gives a file that needs its parents | ui/PresetController.kt:624 | Needs a text |
| A | Unsaved printer edits are gone after Android ends the app; process and filament edits come back | core/jni/OrcaProject.cpp:316 | Task 17's file |

## 4. Where the desktop changes or refuses values and the app doesn't
Desktop: `ConfigManipulation.cpp` (CM) and `Tab.cpp`. "Same print" was checked in the slicer's code.

| Options | Desktop | App | Print |
|---|---|---|---|
| Smoothing + arc fitting (CM:823); reverse inner walls only (CM:1388) | sets the other option | now the same | fixed, 1 |
| Pellet flow + filament diameter (Tab.cpp:2500) | sets it along | now the same | fixed, 11 |
| Number out of range, comma (Field.cpp:452) | limit, point | now the same, without a message | fixed, 2 |
| Slot removed: filament numbers, mixes (Plater.cpp:22840) | renumbers | now the same; a mix with one part left becomes plain (desktop: broken, won't slice) | fixed, 6 |
| Clumping detection on a printer without it (CM:464) | switches it off | keeps it on, line hidden | different, only with a preset from another printer |
| Spiral vase (CM:474) | asks, then turns off support, thin walls, reversed overhangs, smooth timelapse, clumping detection | walls, top layers and infill follow, the rest stays on | different: **support prints with the vase**. Worth a question |
| Alternate extra wall with "ensure all" vertical shells | asks, turns one off | keeps both | different, small |
| Cone or rib tower wall on Bambu printers, tower with precise Z, smooth timelapse without a tower | asks or resets | keeps | different, rare |
| Filament number that is a mixed slot or past the last one | back to 0 | keeps | different after an import only (removal: fixed) |
| Scarf start height at or over the layer height; lock depth over skin depth; XY compensation over 2, elephant foot over 1; volumetric speed under 0.5 | resets or limits | keeps | different with odd values only |
| Fuzzy skin mode that needs Arachne; support interface material hints | asks | keeps | mode may be ignored |
| Single extruder multi-material off; firmware retraction with wipe; belt tilt; layer height limits of both nozzles (TabPrinter) | sets the others along | keeps, no greying on the printer and filament pages | different on printers set up by hand |
| Multiline infill with a pattern without it (CM:882) | 1 | keeps | no toolpath difference found |
| Support style that doesn't fit the type; vase walls, top, infill; first layer fan; ironing spacing | resets | keeps | same print, the slicer does it too |

A general way for the rest: `option_states` already runs the desktop's corrections on a copy; it could return what they changed.
