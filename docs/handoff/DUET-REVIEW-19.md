# Design review 19: Device, More, settings, the app frame and the words (task 19)

Base: the work branch at 220825fd. Line numbers are after the fixes; paths are under `android/app/src/main/java/app/orcaandroid/`.

## 1. What was compiled and run, and what was not
- The app's Kotlin (without `ui/MainActivity.kt`) and all unit tests compile on a plain JVM against the Android 15 classes, desktop
  Compose 1.8.2 and stand-ins for AndroidX: 0 errors. 1267 tests pass (`ElegooHostTest` failed once under load, then passed).
  **No Gradle build, no device, no emulator, no TalkBack, no TV.** CI has to build it.
- An offscreen audit drew the More screen with its sections open (not the inside of Orca Cloud, AI tools, Updates, About), the control
  and status cards, the dialogs named below and the tab names on 360 x 780 and 780 x 360 dp, at 100 and 200 % text, before and after.
  It lists targets under 48 dp, controls without a name, text cut off and buttons with no height. Its font is a little wider than
  Roboto, so a text it calls cut by 1-2 dp may fit. Not drawn: connection dialog, web pages, design panel, the grip.
- Contrast was computed from the app's own schemes, four presets, light and dark.
- No second reader was available (no subagent tool here). Each finding was checked again from the other side by its author only.

## 2. The jobs, tap by tap
| Job | Taps | What is in the way |
|---|---|---|
| First start to first slice | 8 (brand, nozzle, Apply, Continue, Add, Import, file, Slice) | System permission questions before the first screen. The tool level question is about 840 dp of small grey text. The guide it leads to was a dead end (1) |
| Add a printer | 5 + the key for who scrolls to the found printers, else 7 + the address | Found printers come last in the dialog, below all fields. Test showed its answer below the fold (8) |
| Watch a print, pause it | 2 | On a phone five icons leave the name 100 dp; time left and file were cut off |
| Find a setting, set it back | 3-4 + typing | Search covers one of three editors, so you must know if it is process, filament or printer. More has no search |
| Model from a site | 3-4 | Not walked further (task 11 / Models tab) |
| Back up / restore | 5 each + passphrase | Good. A wrong repeat was only a red frame (9) |
| Theme / layout | 3 each | Theme comes after 14 layout controls in Appearance |
| Update the app | 3 (6 the first time) | A failed check said "Update failed"; a finished download is told only inside More > Updates |

## 3. Findings, all fixed here
C = confirmed by reading and, where marked R, by the audit or a test. None is a crash or data loss.

| # | Severity | What the user notices | Fix | Device step that settles it |
|---|---|---|---|---|
| 1 C, test | wrong result | New installs start on Standard. The guide says "Tap Push / pull in the bar above", but only Everything has that tool: every new user who takes the offer is stuck at step 2 | New step that says to choose Everything, ui/Guide.kt:63 | Fresh install, Standard, Start: the bar names More > Tools to show; after the switch it goes on |
| 2 C, R | wrong result | Landscape phone, normal text: the question about a project's filaments has no buttons at all (height 0), Back silently keeps yours. Same upright at 200 %. Quit had room, but is built the same way now | Only the text scrolls, buttons stay, ui/AppScaffold.kt:856, 879 | Open a project with other filaments in landscape |
| 3 C, R | annoyance | Empty Device tab, landscape, 200 %: "Set up connection" has no height | Scrolls, ui/device/DeviceScreen.kt | Same, tap the button |
| 4 C | wrong result | "Really cancel the running print?" with buttons Cancel and Cancel print | Keep printing / Cancel print, DeviceScreen.kt:250 | Look at the dialog, tap Keep printing |
| 5 C, test | annoyance | Light theme: accent text on dialogs 3.9:1 (Prusa), 2.7 to 3.1 (the other three); status text 4.2 and 2.7 to 2.9 | All at least 4.5, ui/theme/AppColors.kt:39, 401. Default accent #D84000 -> #C43A00, status #2F6FD0 -> #2A68C8 | Light theme, each preset, any dialog |
| 6 C, R | annoyance | 36 dp section titles and recent files, 30 dp printer message, 28 dp swatches | 48 dp | Tap each near its edge |
| 7 C, R | annoyance | Screen reader: every slider, preset circle and plate check box without a name; sections don't say open or closed; flame and plate signs read as symbols; the portrait panel only by dragging | Names, roles, expand / collapse, components/Widgets.kt:197-207, AppScaffold.kt:574 | TalkBack through More > Appearance, Device and the panel grip |
| 8 C | annoyance | MKS printers: a spinner for good. Connection test: no sign while it runs. Failed update check: "Update failed" | A sentence; "Checking…" and scroll to the answer; own text, Download again, DeviceScreen.kt:393, 683, settings/UpdateSection.kt:63 | MKS connection; Test on a phone; Check now in flight mode |
| 9 C, R | annoyance | Cut off: speeds "Stand", "Ludicr" on a 360 dp phone; tab names broken in two and Home at 200 %; the status line; the repeat of a passphrase says nothing | ControlCard.kt:133, AppScaffold.kt:332, DeviceScreen.kt:204, MoreScreen.kt:440 | 360 dp phone, a running Bambu print |
| 10 C, R | annoyance | TV: licences, crash report and long messages can't be scrolled, nothing in them takes focus | components/ScrollFocus.kt:160 (keys tried offscreen: scrolls, no trap) | SHIELD: More > About > licenses, Down |

## 4. Words
Fixed, because they were wrong or named the wrong place:

| Was | Is now |
|---|---|
| … for Orca-Android in the Android app settings | … for OrcaStudio-Android … |
| Kept your printer %s; switch it in Device if intended. (there is no switch there) | Your printer %s was kept; change it under Printer in Prepare. |
| Guide: Send to printer (opens Device, sends nothing) | Open Device, and "Print the bracket from the Preview tab" |
| Sign in to your Bambu account under Device | … in Device > Connection |
| choose the printer type in the connection settings | choose the printer host under Connection |
| The browser sign-in needs a free local port (41172-41174). | … could not start: … Close other slicers and try again, or sign in with your e-mail. |
| More tools: More > Tools to show (shown in More) | Missing a tool? See Tools to show at the top of this page. |
| shape builder, mesh tools, STL import in the builder (names the design system bans) | make a part, more shape tools, STL import in Make |
| Printers in the network / … as upstream / press Enter | Printers on this network / as in desktop OrcaSlicer / press Done or Enter |
| colour 17 times, color 17 times; centre / center; licence / license | color, center, license, as in the slicer's own settings (own commit 4b516414, easy to drop) |

Left, with the better text:

| Text | Better |
|---|---|
| Misc | General |
| Controls card: tabs "Control" and "XYZ" | Heat & fan, Move |
| Error (title of every error) | What failed: "Couldn't open the file", "Printer didn't answer" |
| Fit plate / Frame the plate / Frame the model | Fit plate / Fit model |
| Process (picker), Print (tab), Print settings | Print settings everywhere |
| Preview: supersampling (sharp layer lines, no moire) | Preview: sharper layer lines (uses more battery) |
| Remove mixed temperature restriction (on = off) | Allow filaments with very different temperatures (it is the desktop's text) |
| Backup… (also while restoring, PresetController.kt:629) | Restoring… |
| No status: <system text> | The printer didn't answer. Check that it is on and on this Wi-Fi. Details below. |
| Quit? No / Yes | Stay / Quit |

## 5. Ranked: what else would help, most help per change first. For the user to decide, no code
**1. Fold "Tools to show".** The three level cards list about 40 tool names and fill more than a whole phone screen, at first start and
again at the top of More, above everything else. One line per level, the lists behind "What's in it":
```
 Tools to show
 ( ) Simple       Open, arrange, slice, print
 (•) Standard     + cut, paint, supports, calibration
 ( ) Everything   + reshape, plugins, experiments
 What's in each level  v
```
The registry still makes the long lists, so they can't drift. Helps every new user and every visit to More. Small: one file and
three texts. Loses nothing; the short lines are hand-written and need a look when a level changes.

**2. Printers found first.** Most people have a printer the search finds, yet the dialog starts with host type and address.
```
 Connect a printer
 Found on this network               (searching…)
  > A1 mini             Bambu Lab
  > Voron               Klipper
 Enter it by hand  v     (host type, address, …)
 [Test]                          [Cancel] [Save]
```
A tap fills type, address and serial number and leaves the cursor in the one field still empty, the key: 4 taps in all. Medium: the same
fields in another order; the search, the account list and the rules for the address stay. With nothing found after the search
the hand fields open by themselves.

**3. One search for every setting.** In the editor the search looks only at the open page's type; in More, with its 14
folded sections, there is none.
```
 [ brim                               x ]
 Process    Brim width            6 mm   ↺
 Process    Brim type             Auto
 App        Brim ears (tool)      Prepare
```
Each hit says where it lives and opens there with the row in view; ↺ sets it back in the list. Two steps, each useful alone:
the three editors first (the layout tables exist), then the app's own rows, which need a list of their names. Medium to large.

**4. The job first on Device.** While a print runs, a phone shows five bare icons (six with Skip object), the name cut to 100 dp, and Cancel right beside Pause.
```
 A1 mini                             ⚙  ⋮
 bracket.gcode
 ██████████░░░░░░░░░  45 %   20 min left
 Nozzle 215°   Bed 60°
 [ Pause ]                    [ Cancel print ]
```
Refresh, Skip object and Show in notifications move into ⋮ with words. Same functions, two rows more height, so less room for the
web page of a Klipper printer: there the card could fold to today's bar. Medium: one composable.

**5. Appearance in three parts.** Today: 14 layout controls, then theme, colours, shadows, camera, supersampling, selection.
```
 Theme           System  Light  Dark, wallpaper, preset
 Sizes & layout  Interface size, text, plate switcher …
 3D view         Shadows, camera, sharp lines, selection
```
Theme is what people look for, and it is now 1.5 screens down. Small: moving blocks in `MoreScreen.kt`; the design panel's Layout tab keeps
using the same block.

## 6. Notes, not fixed
- `SwitchRow` is 32 dp high (ui/prepare/PreparePanel.kt:535): every switch in More and Device. `heightIn(min = 48.dp)` there fixes all.
- The new guide step could have a button that shows all tools, and the last one should open Preview (ui/prepare/GuideBar.kt:62-68).
- Prusa Minimal Warm, dark: secondary text 3.65:1 on panels, 3.8 on the tab bar. It is the user's colour; #8A827C reaches 4.6.
- Field borders are 1.9 to 2.8:1 in several presets (3 is the rule). Red text on light dialogs is 4.3 to 4.5.
- German has 799 of 1594 texts, so a German phone shows a half English app. German work is off (user); dropping it or English only is the choice.
- Remove in the connection dialog deletes address and key without a question. The temperature dialog silently limits to 350 / 120 °C.
- Elegoo printers without OctoPrint wait for a status that never comes ("Waiting for status…").
- The panel's side edge and grips are 20 dp thin; the four and five part choices in More are cut at 200 % text.
- Bambu account printers and the Models tab's 40 dp buttons are small. `ds-bundle/tokens/colors.css` still has the old accent and status colours.
