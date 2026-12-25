# Blitz 22 DEV2: WSA hidden-display checks, r655 and r656 (2026-12-24)

Release builds r655 (CI run 51713995604) and r656 (CI run 51719699634), each installed as an update, data kept. Hidden virtual display only.

## Engine tests and smoke script

| Check | Result | Evidence |
|---|---|---|
| Engine tests, r655 | 25 PASS, 1 FAIL (expected) | `c05_multiSelectionBatchOps`: "Prime tower is too close to an exclusion area". `f04_brimEars` passes. |
| `c05` alone, r656 | PASS | The prime tower fix. |
| Smoke script, r655 | PASS, 8/8 | 100 layers, 3.702 g, 194 s. Two earlier runs were stopped: in the first, step 8 hung after the hidden display ended (400 s limit); the second ran in a wrong shell environment (tester's mistake). |

## Brim ears (r655)

| Check | Result | Evidence |
|---|---|---|
| Tap near a corner, tap the ear | PASS | Blue disc added, then gone. |
| Place on corners | PASS | 4 ears on a cube. |
| Slice | PASS | Four round brim discs in Preview. |
| Undo and redo, move and rotate | PASS | Ears come back and follow the object. |
| Save the 3MF and reopen | PASS | 4 ears on the reopened object. |
| Remove all | PASS | 0 ears. |
| Mouse taps (`input mouse`) | PASS | Remove and add. |
| Another brim type on the object | PASS | "These ears are not printed" shown; "Print the ears" sets Painted again. |
| Assemble two objects with ears | PASS | All ears kept in place on the assembly. |
| Split an object with ears ("To objects") | **FAIL** | See below. |

**Split drops the ears and leaves the brim type on Painted.** Steps: cube A with ears, cube B with ears, Assemble, Split, "To objects". Both objects have 0 ears, and Object settings still shows Brim type "Painted", so they get no brim at all, although the panel says "Without ears it follows the process setting again". `OrcaEngine::split` (`android/core/jni/OrcaScene.cpp:1485-1513`) calls `ModelObject::split`, which copies the object config and not `brim_points` (`src-orca/src/libslic3r/Model.cpp:2552`), so the desktop loses them too. Possible fix: hand each new object its ears, or erase `brim_type` on new objects that have none.

## Other device checks

| Check | Result | Evidence |
|---|---|---|
| RACES: `.gcode.3mf` describes the slice | PASS (r656, one filament) | Printer, process, plate type, filament colour, type and weight match the plate as sliced; thumbnail present. |
| RACES: change filament or plate type while saving, slice again during an export, two filaments, two plates | NOT RUN | The window is too short to hit by hand on small plates; no large plate was set up. |
| RACES: close the window and reopen at once | PASS | Task removed and started again in the same process: no wait, 2 plates and 3 objects. Small project, not a large one. Project name and unsaved mark not compared. |
| RACES: force-stop and start | PASS | Same plates and objects. |
| RACES: "Try again" on a damaged session | PASS | Notice back while the file is damaged; with a good file in place the project is restored. |
| CRASH: `am crash` | PASS | Dialog with build, device, Android version and Java trace. |
| CRASH: `kill -11` | PASS | Native crash with signal and backtrace. |
| CRASH: forced ANR (`kill -STOP`, taps) | PASS | "App not responding" with the reason and a log tail. No main-thread stack in it, which a stopped process cannot dump; not judged. No address, path or key found in the reports by a pattern search. |
| CRASH: open the GitHub form | NOT RUN | WSA hands web links to the Windows browser, which would open on the user's screen. |
| CONNECT 1: "Connect a printer" after slicing | PASS | Dialog opens on Device and searches without a tap. |
| CONNECT 2: host type from the preset | PASS | Prusa MK4 0.4: PrusaLink. Generic Klipper 0.4: Klipper (Moonraker). |
| CONNECT 3: reopen, Search, saved type | PASS | Searches again, "Search" button back after about 20 s, a saved type is kept. |
| CONNECT 4: save, back to Preview | PASS | Print and Send shown (never pressed). Display resized with the dialog open (in place of a rotation): dialog and typed address kept. Saved address was a documentation-range one. |
| CONNECT: queued job on Moonraker | NOT RUN | Needs a printer. |
| Creality and Elegoo host types | PASS | Both in the list; address, API key and web address fields. |
| FOCUS: hardware keyboard in text fields | PASS | Text dialog, printer search, address field; Tab goes to the next field. |
| FOCUS: Details opened by long press | PASS | Arrow keys do not move the object while Details are open, and move it again after Back. |
| FOCUS: ShapeBuilder with a D-pad | PASS | Arrows move the box; OK goes to a panel button and the box stays; Back returns and the arrows move it again. |

## Second save under one name (r656)

| File | Result | Names |
|---|---|---|
| G-code | PASS | `x.gcode`, `x (1).gcode` |
| 3MF project | PASS | second name ends ` (1).3mf` |
| STL | PASS | second name ends ` (1).stl` |

## Harness

- `scrcpy` processes recording to `vd-wsa.mkv`, started by `orca-vd.sh`, ended within seconds several times between 20:50 and 20:55, with no error in their log. A run with another recording name stayed up. Cause not found; another process on the PC stopping them is a guess.
- On WSA the display turns to the app's orientation, and `vdgrab.sh` frames stay 720x1280, so the right part of a 1280x720 screen is cut off in shots.

State after: r656 installed; app files and settings restored from the copy taken before (checksums of all files equal), not started again; app stopped, engine test packages removed, hidden display, port forwards and the files saved to Downloads removed; WSA left running. Not restored: the app's cache (G-code, previews).
