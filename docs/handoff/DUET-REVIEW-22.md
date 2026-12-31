# Review 22: the leftovers of reviews 14, 10 and 11 (task 22)

Base: `duet/task-21` merged with the work branch at b9a4bbfc, since the work branch had not taken task 21 over yet. App paths are
under `android/app/src/main/java/app/orcaandroid/`, native ones under `android/core/`. Line numbers are in this branch.

Left out, already done: the send that keeps the tapped plate (code), the cookies that follow a redirect (task 8), a .gltf picked
together with its .bin (review 24, c5400753).

## 1. What was run, and what was not
- **No Gradle or NDK build, no device, no real WebView, no printer** (no Android SDK here).
- The app's Kotlin without `ui/MainActivity.kt`, and all unit tests, were compiled on a plain JVM against the Android 15 classes,
  desktop Compose and stand-ins for AndroidX: 0 errors (one dialog parameter that desktop Compose lacks left out). All 1452 unit tests pass (`HttpHostsTest`
  left out: its port 8080 was taken by another run).
- New tests for 1, 2, 3, 5, 6, 7, 8. 4 is one condition around a tested function. 9, 10 and 11 need a WebView or the clipboard.
- Native, compiled and run on Linux with AddressSanitizer: 1 and 3 against the real libslic3r (object ids over Undo, edits after a
  delete, a gone object, a room visit with and without a change: 13 checks); `core/tests/find_again_test.cpp` also with g++
  (added to the workflow's list of native tests); 12 against the real plugin host with Python 3.12 and two accounts that
  share a plugin (10 checks; with the old behaviour 4 of them fail).
- There was no second reader to hand the findings to. Each was read again from the opposite side.

## 2. Findings, one commit each
| # | Severity | Finding, with what the user notices | Status | File:line | Commit |
|---|---|---|---|---|---|
| 1 | wrong result | Delete an object while a slice runs, then move, colour or set something on a later one: the change went to its neighbour | confirmed (native run) | jni/FindAgain.hpp, core/Engine.kt, ui/Store.kt:444 | e1d12fc7 |
| 2 | annoyance | Redo of a plate delete left another plate active than the delete did | confirmed (test) | ui/PlateDeletes.kt:7 | f878bccb |
| 3 | annoyance | Edit shape opened and left without a change dropped every plate's slice | confirmed (test, native run) | ui/Store.kt:100, ui/AppViewModel.kt:219 | 35fb2955 |
| 4 | annoyance | `design_to_plate` asked "replaces the object" for one it leaves alone since review 13 | confirmed (reading) | ai/McpTools.kt:1498 | 940251ec |
| 5 | annoyance | Switching away from a printer that is off: the next one's status came up to 15 s late | confirmed (test) | ui/device/LiveHost.kt, net/MqttClient.kt | 86a05454 |
| 6 | annoyance | Camera: "camera broken" could show when the view just went; after a lost picture smeared ones until the next full one | suspected on a device, logic tested | ui/device/CameraCard.kt:205, net/RtspH264.kt:59 | 586f34a9 |
| 7 | **wrong print** | Printer reconnected, no answer within 5 s: the print question offered the spools from before the reconnect as loaded now | confirmed (test) | net/BambuHost.kt:130, net/ObnHost.kt:237 | 7a6ff792 |
| 8 | annoyance | The Bambu plugin's log grew without end in the app's storage | confirmed (reading of its source, test) | net/ObnCredentials.kt:219 | 5048721d |
| 9 | private data shown | The copied AI setup command holds the token, and Android's clipboard preview showed it | confirmed (reading) | ui/settings/MoreScreen.kt:505 | e4f2fb80 |
| 10 | annoyance | Printer, plugin and sign-in pages stayed empty after their page process ended (a crash, or Android took the memory) | confirmed (reading) | ui/components/PageEnd.kt | 0c83b510 |
| 11 | crash | The same while a sign-in page opens a link in a new window: the hidden window's process end closed the whole app | confirmed (reading), rare | ui/components/NewWindowLinks.kt:39 | 0c83b510 |
| 12 | data loss | Orca Cloud, sign in with another account: the first one's plugins showed as installed, Install put the plugin into the first account's folder (gone after a restart), Remove deleted the first account's copy | confirmed (native run) | plugin/AndroidPluginRuntime.cpp:104, ui/settings/OrcaCloudSection.kt:109 | 943fc9c1 |

What the user sees besides:
- 1: an edit of an object that the waiting delete removes does nothing, without a message. AI tools count from the scene they saw.
- 6: after a lost picture the last good one stands still until the next full one, 3 s at most.
- 7: instead of old spools the print question says that the printer did not answer; try again.
- 8: over 4 MB the log is cut to its last 1 MB when the plugin connects.
- 10: "This page was closed: it crashed, or Android needed its memory", with Retry. A sign-in under way in the browser still ends well.
  In a plugin's page, messages of the plugin wait for the new page.
- 12: the switch happens when the plugin list opens or a plugin is installed, not at the sign-in itself (see section 3).

### One device step per fix
1. Three objects, dense plate slicing: delete the first in the list, move the third at once. After the slice the third has moved.
2. Three plates, plate 3 active, delete plate 1, Undo, Redo: plate 2 (the old 3) is active.
3. Slice, Edit shape on the object, Done without a change: the slice is still there.
4. AI client: put a design on the plate, delete it there by hand, `design_to_plate` again: the question says nothing of replacing.
5. Two printers, the shown one switched off: pick the other. Its status comes after a few seconds, not after 15.
6. RTSP camera: leave and open the Device tab ten times quickly, no "camera broken". Walk to the edge of the Wi-Fi: still or clean, not smeared.
7. Signed connection, printer on: Wi-Fi of the tablet off and on, then at once Print: the current spools, or the message, never old ones.
8. Copy a file of over 4 MB over `obn.log` on a debug build, open the Device tab: it has about 1 MB, new lines are added.
9. Android 13 or newer: More, AI tools, copy the command: the preview shows dots. Pasting still works.
10. On a rooted device end the WebView's `sandboxed_process` with the printer page open: message and Retry, and Retry loads it. The same
    with a plugin page and both sign-ins.
11. As 10, right after a tap on "Terms" in the Orca Cloud sign-in: the app stays.
12. Two Orca Cloud accounts with the same plugin: install it with the first, sign out, sign in with the second, open the plugin list: not
    installed. Install, restart the app: still there. Sign in with the first again: installed there too.

## 3. For the user to decide
**Plugins after signing out of Orca Cloud.** The plugins of the account go on running until the app ends, and stay in the list; the
desktop unloads them at once (GUI_App.cpp:5688).
- A: as now. A preset with one of these plugins keeps working after a sign-out, until the app ends.
- B: as the desktop: gone at the sign-out, back at the sign-in. A slice or a page in use would have to end first.
- C: gone at the next sign-in with another account only (today: when that account opens the plugin list).
- My pick: **B**. Someone who signs out expects that the account's code stops, and after a restart it is gone anyway. It is small now:
  `clear_cloud_plugin_metadata()` is there since 12.

## 4. Notes for code
- Plate numbers have the fault of 1 as well: bed type, layer G-code or tower place of a later plate, changed while a plate delete waits, goes
  to its neighbour. Plates have no id in the engine; the scene JSON would need one (jni/OrcaScene.cpp).
- Adding a plate, and the plate the shape builder adds, still drops every slice (ui/SceneController.kt); only the empty visit was asked for.
- The workflow's native test list has a new entry; `ui/SelectionWithin` tests changed with the ids, `StillInTest` went with its code.
