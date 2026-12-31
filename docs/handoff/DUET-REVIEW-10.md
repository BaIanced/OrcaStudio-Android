# Review 10: Bambu connection, camera and print monitor (task 10)

Base: the work branch at 220825fd, branch `duet/task-10`. Read in full: `net/Bambu*.kt`, `net/Obn*.kt`, `AmsMapping.kt`, `HmsCatalog.kt`,
`Rtsp*.kt`, `jni/ObnBridge.cpp`, `DeviceController.kt`, `LiveHost.kt`, `CameraCard.kt`, `BambuAccountSection.kt`, `PrintMonitor*.kt`,
`PrintWidget.kt`, and their callers. Compared with OrcaSlicer 4dc0120b (DeviceManager, DevFilaSystem, DevMapping, SelectMachine), obn v2.2.0
and the mosquitto v2.1.2 it uses, all read as source. C = confirmed by reading or a test, S = suspected. Line numbers: this branch.

## 1. What was compiled and run, and what was not
- Run on a plain JVM (kotlinc 2.4.20, junit, org.json; small stand-ins for the Android classes): `net/`, `PrintMonitorRules`, `LiveHost` and
  their tests, 78 tests pass, among them the existing fake printer (MQTT over TLS) and fake RTSP server.
- Every new unit test was seen to fail with its fix taken out, except the one for the poll delay (a new function) and the packet test (no bug).
- `ObnBridge.cpp`: syntax and type check only (g++ -Wall -Wextra against obn's header and the JDK's jni.h).
- **Not compiled**: `DeviceController.kt` as a whole (only its plain functions) and `PrintWidget.kt`: there is no Android SDK or Compose here. Both
  edits are small, but the next Android build is their first compile.
- Not run: no device, no printer, no Bambu account, no obn session. Nothing was sent to a printer.
- There was no second agent to refute the findings. Each was read again from the opposite side; what fell is in section 5.

## 2. Findings, fixed
Severity: W = wrong print or wrong result, A = annoyance. No crash or data loss was found.

| # | Sev | Finding | Where | Commit |
|---|---|---|---|---|
| 1 | W, C | Beside an AMS, the tray question could pre-fill the external spool: the report lists that holder by its last setting, also without a spool (it has no sensor; not tested here), and a slightly closer colour won. Print then runs without the AMS. The desktop never picks it by itself there (SelectMachine.cpp do_ams_mapping, `map_opt`) | net/AmsMapping.kt:72 | a8836aaf |
| 2 | W, C | Signed connection: a drop and obn's own reconnect (1 s later) read in one poll left the state marked as fresh. The A1 sends only changes, so what changed in the gap was never read; a print that ended in it left the notification at "printing" for good | net/ObnHost.kt:316, 340 | bbc137d4 |
| 3 | W, C | The same through the Bambu cloud, always: obn reconnects that channel itself and the app was never told. Also after the Device tab was closed for some minutes: the event queue (512) overflows and drops the oldest changes | jni/ObnBridge.cpp:210, net/ObnHost.kt:320, 334 | 49606286, f2526837 |
| 4 | W, C | A print the user stopped showed "failed" (Device tab, notification, widget) when any HMS message stood beside it | net/BambuReport.kt:103 | 11c37daa |
| 5 | W, C (S that such a printer is in use) | Tray index sent as AMS id * 4 + slot for every unit. The A2L's AMS lite (24 + slot), AMS-3H (28 + slot) and AMS-3P (37 + slot) differ (DevMapping.cpp _parse_tray_info). With two nozzles both external spools were called "Ext" | net/BambuReport.kt:189, 206, net/AmsMapping.kt | ec1f9191 |
| 6 | A, C | Signed connection: with the printer off or the access code refused, obn went on trying to connect every second after the Device tab and the notification were closed, for as long as the app lived (battery, load on the printer) | net/ObnHost.kt:87, 271 | f2526837 |
| 7 | A, C | Freeze of up to 15 s (21 s with the cloud), enough for "app not responding": the print notification closes its connection on the main thread and waited there for another connect to end | net/ObnHost.kt:267 | f2526837 |
| 8 | A, C | A first report with only the active tray or the humidity ended the wait for the trays: "The printer did not answer with its loaded filaments", or a sync that found none | net/BambuReport.kt:42 | 18352763 |
| 9 | A, C | Device tab: a full login (TLS and MQTT) every second while the printer is off or refuses the code. Now 5 s after three misses | ui/DeviceController.kt:399, 467 | 2f440f29 |
| 10 | A, C | The widget's file was rewritten on every poll because of a time stamp nothing reads: about 7200 writes in a 10 h print (5 s polls, computed) | service/PrintWidget.kt:35 | f6297733 |
| 11 | A, C | Message texts: a catalog cut off by a full storage counted as fresh for a week, so messages showed only their code | net/HmsCatalog.kt:82 | 60963320 |

## 3. One device step per fix
1. A1 with AMS lite: set the external spool on the printer to PLA in the exact colour of a one-colour object, Print: the question shows an AMS slot
   or "pick", not "Ext". Cancel.
2. Signed connection, notification on: pause the print on the printer while Wi-Fi is off on the phone for 40 s, then Wi-Fi on: "Paused" within 10 s.
3. The same through the cloud (LAN not reachable, cloud on), with flight mode for 2 minutes.
4. Stop a print on the printer while an HMS message shows: "Print stopped", not "Print failed". (Needs a print: user's OK.)
5. H2D with both external spools set: the list shows "Ext-L" and "Ext-R". The three AMS types need such a printer.
6. Printer off, open the Device tab for 20 s, leave it: `obn.log` gets no new "not connected for" lines.
7. Notification on, printer off, Device tab open: tap "show as notification" again: the app stays responsive.
8. Swap the active tray during "Sync filaments", 5 times: always the full list.
9. Wrong access code: new "connect_printer" lines in `obn.log` about every 5 s; right code again: the status is back within 5 s.
10. During a print: the time of `shared_prefs/print_widget.xml` changes about once a minute, not every 5 s.
11. None that is practical (needs a full storage during the weekly download).

## 4. Findings, not fixed
- **Two nozzles (C, W; decision).** The tray question pre-fills the closest colour of all trays. The desktop first splits by nozzle: a filament for the
  left nozzle only gets trays of the left AMS (SelectMachine.cpp do_ams_mapping). Needs the nozzle of each filament, and the exported
  `slice_info.config` does not have it reliably: `OrcaProject.cpp` export_gcode_3mf never sets `filament_maps` of the plate, so the writer falls
  back to the config's `filament_map`, which is the user's setting and not the engine's automatic result (S for the last part). Engine first.
- **Bed levelling (S, W).** The signed print sends `bed_leveling: true` with `auto_bed_leveling: 0`; the desktop sends 1 for on, 2 for auto, 0 for off
  (SelectMachine.cpp getValueInt). Newer models may read the second field and skip levelling. Setting `p.auto_bed_leveling = 1` beside
  `task_bed_leveling` (ObnBridge.cpp:382) would match the desktop; it changes real prints, so it is left to a test on such a printer.
- **Empty slots (S, W).** A slot is listed as loaded when it has a filament type. The desktop also asks `tray_exist_bits` and shows the slot as empty.
  Whether firmware keeps the type of a removed spool is not known. Check a report with a slot emptied.
- **Old trays (S, W).** `fullStatus()` returns what it has when the printer does not answer within 5 s; on a session used before that is the old tray list,
  marked complete. The print question then shows old spools without saying so. Net: ObnHost.kt fullStatus, BambuHost.kt fullStatus.
- **Cloud outage (C, A).** While the cloud channel is down the last state still shows as current. Fix 3 only corrects it once the channel is back.
- **Printer switch (C, A).** Leaving a printer that does not answer: the next one's first status waits for the old connect to end (up to 15 s), as
  `LiveHost` runs one call at a time. Closing the old host earlier would break off commands on their way.
- **Camera, lost picture (S, A).** A picture with a lost packet is dropped, but the decoder is not told, so the next ones build on a missing one until the
  next full picture. Over TCP only the printer itself can drop packets. The other choice is a still picture for that time.
- **Camera, surface (S, A).** `onSurfaceTextureDestroyed` returns true, so the surface goes before the decoder stops. The error is caught, but it can win
  the race against the cancel and show "camera broken". Returning false and releasing the texture after the decoder would settle it.
- **obn.log (C, A).** obn only appends to it and nothing trims it.

## 5. Checked, no finding
- Report merging: missing fields stay unknown (not zero), objects merge by key and arrays whole, as the desktop's json_diff; answers to other apps'
  commands stay apart. AMS HT, several AMS units and the external spool in both mapping fields match the desktop.
- Two printers: events carry the serial and are dropped for another one; reads go beside the session while another host has it.
- JNI: obn threads never touch a JNIEnv; every export catches C++ exceptions; the progress call clears a Kotlin exception and frees its string; the
  agent is never destroyed, so there is no callback after close; no lock is held across a call into obn, except the one that only guards init.
- Monitor: ends after 3 idle polls, 5 minutes for a slow start, 30 minutes without an answer; a paused print keeps it on by design.
- RTP: 300 rounds of lost, repeated and swapped packets never gave a changed picture; cut and altered ones never threw (new test, fixed seed).
- RTSP session, login, keep-alive and the close on cancel; the local sign-in server and the sign-in page's messages.
- Refuted: a socket left open after a failed TLS handshake on port 6000 (the TLS socket closes it); the old printer's picture or fallback under a new
  printer (the card is rebuilt, as the status is cleared); a crash when a huge file is picked as credentials (caught).
