# Testing with your printer

Thank you for offering to test. Most printer connections in this app have never met a real printer, so your report matters
even when everything works.

**Stay at the printer for the first print, and know how to stop it at the printer itself.**

## What has been tested so far

| Printer host in the app | Tested against |
|---|---|
| Bambu Lab (signed, no LAN mode) | a real printer |
| Bambu Lab (LAN) | a fake printer in the unit tests only |
| Klipper (Moonraker), OctoPrint, PrusaLink, Duet / RepRapFirmware, Repetier-Server, ESP3D, MKS WiFi | a fake server only |
| Creality K1 / K2 (beta) | a fake printer in the unit tests only |
| Elegoo Centauri / Neptune (beta) | a fake printer in the unit tests only |

"Web UI only" shows the printer's web page. The app cannot send files to it.

## Install

Download the newest APK from the [releases](https://github.com/BaIanced/OrcaStudio-Android/releases) and open it. Allow
installing from this source when asked. You need Android 10 or newer on an arm64 device. Updates are under **More > Updates**.

## Steps

The phone or tablet and the printer must be on the same network.

1. Pick your printer on first start. The connection is saved per printer.
2. Open the **Device** tab and tap **Set up connection**. If the printer preset already names a host, the app also offers
   that. Allow local network access if Android asks.
3. Choose the **Printer host**. A search for printers starts by itself when the dialog opens and stops after 20 seconds;
   **Search** starts it again. Pick the printer from **Printers on this network** or type its address. Add the key or
   password if the host needs one. Tap **Test**, then **Save**.
4. Load a small model, slice it, and check the layers in **Preview**.
5. Tap **Send** (upload without printing). Check that the file is on the printer and that nothing started.
6. Send again and tap **Cancel** during the upload, if it is slow enough. Note what is left on the printer.
7. Tap **Print**. Printing starts right away. A Bambu printer with an AMS asks for the trays first.
8. On the **Device** tab, compare state, temperatures and progress with the printer's own screen.
9. Tap the pause button, wait, then the resume button. Note what the printer does.
10. Camera: if a **Camera** card is shown, tap **Start**.
11. Tap the cancel button and confirm. Check that the printer really stops and that heaters do what you expect.

The pause and cancel buttons show only while the app sees a print running or paused.

## Differences by host

| Host | In the connection dialog | What is different |
|---|---|---|
| Klipper (Moonraker) | API key or `user:password`, if needed. The search can find it. | Camera card if Moonraker lists a webcam. The web interface is shown below the status. |
| OctoPrint | API key. The search can find it. | No camera card. Use the web interface below the status. |
| PrusaLink | API key or `user:password`. The search can find it. | Camera card if the printer lists a camera. |
| Duet / RepRapFirmware | Password, if set. | No camera card. |
| Repetier-Server | API key. | Uses the first printer of the server. Pause sends the server command `@pause`. No temperatures and no time left. |
| Creality K1 / K2 (beta, not tried on a real printer) | Address. The search can find it. | No job status, so no pause or cancel in the app. A print uses the spool holder, not the CFS. Do steps 8 to 11 at the printer. |
| Elegoo Centauri / Neptune (beta, not tried on a real printer) | Address. No search. Centauri 2: the access code, if you changed it. | Centauri: no job status, so no pause or cancel in the app. Centauri 2: the app uploads the file, you start it at the printer. Do steps 8 to 11 at the printer. |
| ESP3D | Address only. No search. | ESP3D 2 gets files under a short name (first 8 letters, `.gco`); two files with the same first 8 letters replace each other. No status, so no pause or cancel in the app. Do steps 8 to 11 at the printer. |
| MKS WiFi | Address only. No search. | No status, so no pause or cancel in the app. Do steps 8 to 11 at the printer. |
| Bambu Lab (LAN) | IP address, access code, serial number. Turn on LAN mode on the printer. The search can find it. | Camera card. |
| Bambu Lab (signed, no LAN mode) | The same, plus your own slicer credentials. This guide does not say how to get them. | Camera card. |

## If the app closed unexpectedly

The next start can show **The app closed unexpectedly** with a report of the crash, or of a time the app stopped
responding.

- **Report on GitHub** copies the report and opens the bug form in your browser, with app build, device and Android version
  filled in. Paste the report into **Crash text or screenshot**. Nothing is sent until you submit the form.
- **Copy** only copies the report.
- **Close** deletes it, and so does tapping outside the dialog or going back. Copy it first.

The app removes addresses, codes and file names it recognises, but read the report before you post it.

## What to report

Open a [bug report](https://github.com/BaIanced/OrcaStudio-Android/issues/new/choose), also when all steps worked. Write:

- the app build (**More > About**), the device and the Android version;
- the printer host you chose, the printer and its firmware version;
- the result of each step, and the exact message the app showed if one failed;
- the crash report, if the app showed one (see above).

Reports are public. **Leave out access codes, API keys, passwords, tokens, serial numbers and IP or web addresses.** Check
screenshots too: the Device tab shows the printer's address.
