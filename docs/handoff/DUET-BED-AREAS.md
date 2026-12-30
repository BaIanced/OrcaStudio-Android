# Three bed areas the app did not look at yet (task 4)

Base: src-orca at 4dc0120b (unpatched; read only). Line numbers are in that tree. Profiles: `resources/profiles`, with
`inherits` resolved. C = confirmed by reading the code.

## 1. What each area does

| Area | Desktop (C) | Bundled profiles | When it counts | App before | App now |
|---|---|---|---|---|---|
| `wrapping_exclude_area` (clumping detection probe area) | Plate: grey fill cut to the bed, selected plate only (PartPlate.cpp:5384-5397, 1962). Arrange / fill bed: the polygon is a virtual obstacle on every plate (PartPlate.cpp:7780-7811; ArrangeJob.cpp:459-462, 644-648, 796-797; FillBedJob.cpp:149-152). Slicing error: a part on it (Print.cpp:1718-1741), a prime tower on it (Print.cpp:1844, warning 1850). Forces a prime tower (Print.cpp:2202, 5660; canvas GLCanvas3D.cpp:4356). Probing G-code only with one filament (GCode.hpp:127; WipeTower.cpp:2130). The G-code check for it is commented out (GCodeProcessor.cpp:3125). | Bambu Lab H2D, H2D Pro, H2C, H2S, P2S (all nozzles, 20 presets). | Only with the process option `enable_wrapping_detection` (PrintConfig.cpp:5934, default off, every bundled process sets 0). The desktop also turns it off for printers its device list says can't probe (ConfigManipulation.cpp:464). | Slicing errors and G-code already right (same engine). Not drawn, arrange ignored it, automatic tower place ignored it. | Hatched like `bed_exclude_area`, cut to the bed, while the option is on. Arrange avoids it (polygon, `WrappingRegion`). The automatic tower place keeps clear of it. |
| `color_bed_exclude_area` | Not an option of this OrcaSlicer: no code reads it. On load the key is dropped as unknown (PrintConfig.cpp:11327 via Config.cpp:603-607). | Creality K1, K1C, K1 SE, K1 Max (12 presets; a 5 mm strip along the back, a Creality Print key). | Never. | Ignored. | Report only, no code. |
| `parallel_printheads_bed_exclude_areas` | Only the printer tab: changing `parallel_printheads_count` (or the list) while `support_parallel_printheads` is on copies entry count-1 into `bed_exclude_area` (Tab.cpp:3018-3035; count shown only then, Tab.cpp:6062, 7363). The engine never reads the list; `bed_exclude_area` does the rest. | Elegoo OrangeStorm Giga (4 presets): 1 head none, 2 heads x 400-810, 3-4 heads x 200-810 off. | Printer editor, when the user changes the head count. | The count was editable (desktop layout lists it) but changed nothing. | Setting or resetting the count or the list sets the `bed_exclude_area` edit the same way. |

Deviation: the app hatches the clumping area on every plate (the desktop fills it grey on the selected plate only),
because arranging avoids it on every plate. Not done (listed only): the app's prime tower preview still needs two
filaments, while the engine prints a tower for clumping detection with one; no prompt that clumping detection needs a
prime tower (Tab.cpp:2736); no turn-off for printers that can't probe. An unsaved `bed_exclude_area` edit is used by
arrange and slicing but the plate drawing follows the saved preset (true before this task too).

## 2. Code
- `android/app/.../render/BedShape.kt`: `clipConvex`, `keepOutMarks`, `wrappingMarks`; `PlateRenderer` draws them
  with the exclude-area marks; `Viewport` passes the area only while `enable_wrapping_detection` is 1.
- `android/core/jni/OrcaEngine.cpp`: `wrapping_exclude` in the printer setup JSON. `OrcaScene.cpp`: arrange obstacle,
  tower place.
- `android/app/.../ui/settings/SettingGuards.kt` `parallelHeadsExcludeArea`, used by `PresetController.setOption` /
  `resetOption`.

## 3. Compiled and tested
- Run (plain JVM, Kotlin 2.0.21 from the Gradle install, JUnit 4): `BedShapeTest` with `BedShape.kt`, 17 tests pass
  (6 new). `parallelHeadsExcludeArea` with a copy of `parseStrings` and the two new `SettingGuardsTest` tests: pass.
- Not compiled: no Android SDK or NDK on this machine. `PlateRenderer`, `Viewport`, `Engine`, `Models`,
  `PresetController`, the full `SettingGuardsTest` and both C++ files are unbuilt; the next CI build is their first
  compile.

## 4. Device checks (untested)
1. H2D (or H2C / H2S / P2S) printer, clumping detection off: no new marks on the plate.
2. Turn on Others > Special mode > Enable clumping detection: a hatched strip at the back (H2D x 145-256, y 310-320; the
   part past the bed is cut off). P2S: x 153-216, y 235-256. Turn it off: the strip goes.
3. With it on, fill the plate (copies or Arrange): no part on the strip. A part dragged onto it: Slice reports "too close
   to the clumping detection area".
4. Two filaments with the prime tower moved onto the strip by an object: the automatic place keeps clear of it.
5. OrangeStorm Giga, printer editor (Expert on to see the area, it is vendor-fixed): Parallel printheads count 2 ->
   Excluded bed area 400x0,810x0,810x805,400x805; Arrange keeps parts off x 400-810 at once, the hatch shows after the
   preset is saved. Count back to 1 -> the area edit is dropped.
6. K1 / K1C / K1 Max: nothing changes (the colour area is not read).
