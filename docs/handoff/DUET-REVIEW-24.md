# Review 24: what the reviews 19 and 8 left open (task 24)

Base: the work branch at f6751144. One commit per fix. Paths are under `android/app/src/main/java/app/orcaandroid/`.

## 1. What was compiled and run, and what was not
- The app's Kotlin (without `ui/MainActivity.kt`; `PluginConfigDialog.kt` in an adapted copy) and all unit tests compile on a plain JVM
  against the Android 15 classes, desktop Compose 1.8.2 and stand-ins for AndroidX: 0 errors.
  1457 tests, all pass (12 classes that need real Android classes were run against those, the rest with a stand-in).
- **No Gradle build, no aapt2, no device, no TalkBack, no TV.** CI has to build it.
- Each new test was also run on the code before its fix and fails there (not possible for the downloads test: its function is new).
- The grips were tried offscreen with real touch events, old code beside new: plain strip, strip under the plate switcher, side edge.
- 3DS: test files written with lib3ds 1.3 and Blender 4.0, read with lib3ds, Blender and Assimp 5.3. About 25 public 3DS files (Assimp,
  Helix Toolkit, three.js, Irrlicht) were searched for a mirrored matrix: none has one. No file from 3ds Max itself was found.
- No second reader was available (no subagent tool here).

## 2. Fixed
| Commit | What the user notices | Where |
|---|---|---|
| 57ec2757 | Panel grips take the finger 8 dp into the 3D view and 12 dp into the panel (40 dp in all; with the plate switcher on the grip 32 dp plus its empty part; the side edge 48 dp). The strip looks as before. The design editor's grips grew towards the 3D view only, as the editor has no margin | ui/AppScaffold.kt:583-625, 711 |
| f857e2c6 | Field borders 3:1 or more in every preset, also with own colours. The bed grid uses the same colour, so it is a touch stronger | ui/theme/AppColors.kt:299 |
| 78209c17 | Prusa Minimal, dark: secondary text #8A827C, 4.6:1 | ui/theme/AppColors.kt:134 |
| 591c6841 | Design tokens match the app's colours again (all of them compared) | ds-bundle/tokens/colors.css |
| d1a45184 | The temperature dialog says "Up to 350 °C" (bed 120), and with a higher number that the limit will be set | ui/device/ControlCard.kt:243 |
| d6721717 | Remove in the connection dialog asks first | ui/device/DeviceScreen.kt:710 |
| 48069052 | Elegoo Centauri: "No live status from this printer type", no Refresh. A Neptune with OctoPrint keeps its status | net/ElegooHost.kt:214, ui/device/DeviceScreen.kt:185 |
| 5ad6b863 | Guide: "Show all tools" at the step that needs Push / pull; "Open Preview" at the end, in place of Open Device | ui/prepare/GuideBar.kt:66, 69 |
| 70413168 | A .gltf picked together with its .bin and pictures opens as one model (before: refused, with everything else picked). Each gets a folder of its own, so a same-named .bin of an earlier model is never used. Not in Recent files, as it can't open alone | core/MeshConvert.kt:106, ui/FileController.kt:107 |
| 091af8ce | Big-endian PLY opens | core/MeshConvert.kt:337 |
| adf38fd1 | PLY face colours choose the slot. With corner colours too the faces win, unless all faces have one colour | core/MeshConvert.kt:409 |
| 4565d72b | 3DS with a mirrored object: its faces looked inwards, and in one part with others it would be sliced as a hole. Turned now | core/Max3dsReader.kt:59, 82 |
| 1cb26c8f | `cache/downloads`: files older than 7 days go at start, except those in Recent files | core/ResourceStore.kt:62 |
| 7d4ae051 | German: 788 texts added, all are translated now; 21 older ones brought in line with changed English texts and button names | res/values-de/strings.xml |

**The suspicion about 3DS (review 8) is half right.** Lib3ds and Assimp flip the vertices of an object with a mirrored matrix along its own X axis,
and lib3ds writes them that way. Blender writes and reads them unflipped. The same bytes are a right shape from one program and a mirrored one
from the other, and nothing in the file tells which. **Decision:** keep as is (right for Blender's files), or flip as Assimp does (right
for lib3ds's). A mirrored part exported by 3ds Max itself would settle it.

## 3. Device steps
| Fix | Step |
|---|---|
| Grips | Phone, Prepare: start a drag about 2 mm below and above the grip: the panel follows; the tabs and settings below still take taps. Tablet: the same beside the side edge |
| Borders, text | Dark, Prusa Minimal Warm: Connection dialog: the fields' frames and the grey text read well. Look once at the bed grid in light mode |
| Temperature | Bambu printer, Control, tap Nozzle, type 400: red line with 350. Cancel |
| Remove | Connection, Remove, Cancel: the connection is still there |
| Elegoo | Needs a Centauri; none here |
| Guide | Fresh install, Standard, Start: Show all tools goes on to "Tap the bracket"; at the end Open Preview |
| glTF | Unpack a Sketchfab glTF zip in Files, pick scene.gltf, scene.bin and the textures together: one model with its colours |
| PLY, 3DS | None needed: covered by tests |
| Downloads | None needed. If wanted: `run-as` touch a file in cache/downloads to an old date, start the app: gone, the recent ones open |
| German | Phone in German at 200 % text: tool row, room bar, Mesh card (Drücken / Ziehen, Netz bearbeiten), Print doctor: nothing cut off |

## 4. German texts I am unsure about
| Text | Doubt |
|---|---|
| Make = Bauen, Reshape = Umformen, Push / pull = Drücken / Ziehen, Mesh edit = Netz bearbeiten | Room and tool names; "Formen-Baukasten" was the old word for Make. The last two are long for a small button |
| Print doctor = Druckdoktor | Literal; "Druckhilfe" is plainer |
| Clumping detection = Erkennung von Filamentklumpen, prime tower = Prime Tower | Check against the desktop's German |
| Ears on brims = Brim-Ohren; type Painted = "Gemalt" | The option itself is shown by the slicer's own text |
| Heat-set = Einschmelzmutter, tapping = Gewinde schneiden, countersunk = Senkkopf | Chip labels, may be cut off |
| paint_guard = Schutzebene, paint_crease_angle = Knick, sculpt_crease = Falte | Literal |
| measure_steer_toggle, measure_make_label ("Auf dieses Maß bringen") | Not seen in use |
| Speed Ludicrous | Kept, as Bambu does |
| Guide: "3.4" is typed with a point | Kept from the English; whether the field takes a comma was not checked |

## 5. Sketches to decide on (no code)
**Idea 1: fold "Tools to show".** Phone portrait, top of More (360 dp; today about 840 dp high, then about 260):
```
+------------------------------------+
| More                               |
| Tools to show                      |
| ( ) Simple                         |
|     Open, arrange, slice, print    |
| (•) Standard                       |
|     + cut, paint, supports         |
| ( ) Everything                     |
|     + reshape, plugins             |
| What's in each level             v |
|------------------------------------|
| Recent files                     v |
```
TV (960 x 540 dp, side rail; D-pad): the three levels are one row, Left / Right moves, OK picks; Down goes to the fold line, OK opens it.
```
+----+---------------------------------------------------------------+
| P  | Tools to show                                                 |
| V  | [ ( ) Simple      ] [ (•) Standard    ] [ ( ) Everything   ]  |
| D  | [ open, arrange,  ] [ + cut, paint,   ] [ + reshape,       ]  |
| M  | [ slice, print    ] [   supports      ] [   plugins        ]  |
|>⋮< | What's in each level                                        v |
|    | Recent files                                                v |
```
Yes: every visit to More starts at the settings. No: nothing breaks, it stays long. The first-start question would use the same picker.

**Idea 4: the job first on Device.** Phone portrait while a print runs (about two rows higher than today's bar):
```
+------------------------------------+
| Printer name                 ⚙   ⋮ |
| bracket.gcode                      |
| ████████████░░░░░░░░░░░░░░░  45 %  |
| 20 min left   Nozzle 215°  Bed 60° |
| [ ❚❚  Pause      ] [ Cancel print ]|
|------------------------------------|
| camera / printer page              |
```
⋮ holds, in words: Refresh, Skip object, Show in notifications. Without a print it is today's one line.
TV: one row more than today, focus starts on Pause, never on Cancel print, which still asks.
```
+----+---------------------------------------------------------------+
| P  | Printer name    bracket.gcode                          ⚙   ⋮  |
| V  | ██████████████████████░░░░░░░░░░░░░░░░░░░░  45 %  20 min left |
|>D< | Nozzle 215°  Bed 60°            [>Pause<]     [ Cancel print ]|
| M  |---------------------------------------------------------------|
| ⋮  | camera / printer page                                         |
```
Yes: time left and names are readable, no icon guessing. No: the page of a Klipper printer keeps two rows more.

Ideas 2, 3 and 5 need no sketch beyond review 19. My order: 1, 5, 4, 2, 3 (small ones first; 3 alone is large).

## 6. Notes, not fixed
- `duet/task-18` (1b0d4219) changes the same guide step in `ui/prepare/GuideBar.kt` with "Turn it on": take one of the two when merging.
- A finger that starts in the outermost 8 dp of the 3D view at a grip now moves the panel, not the camera: meant so, but new.
- Files named "scene (1).bin" by Android's Downloads are not matched to a .gltf that asks for "scene.bin": it says it can't read the file.
