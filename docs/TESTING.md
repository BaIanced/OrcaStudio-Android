# Testing with your printer

Thank you for offering to test. Most printer connections in this app have never met a real printer, so your report matters
even when everything works.

**Stay at the printer for the first print, and know how to stop it at the printer itself.**

## What has been tested so far

| Printer host in the app | Tested against |
|---|---|
| Bambu Lab (signed, no LAN mode) | a real printer |
| Bambu Lab (LAN) | a fake printer in the unit tests only |
| Klipper (Moonraker), OctoPrint, PrusaLink, Duet / RepRapFirmware, ESP3D, MKS WiFi | a fake server only |
| Repetier-Server | nothing, not even a fake server |

"Web UI only" shows the printer's web page. The app cannot send files to it.

## Install

Download the newest APK from the [releases](https://github.com/BaIanced/OrcaStudio-Android/releases) and open it. Allow
installing from this source when asked. You need Android 10 or newer on an arm64 device. Updates are under **More > Updates**.

## Steps

The phone or tablet and the printer must be on the same network.

1. Pick your printer on first start. The connection is saved per printer.
2. Open the **Device** tab and tap **Set up connection**. If the printer preset already names a host, the app also offers
   that. Allow local network access if Android asks.
3. Choose the **Printer host**. Pick the printer from **Printers in the network** (tap **Search**) or type its address.
   Add the key or password if the host needs one. Tap **Test**, then **Save**.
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
| Repetier-Server | API key. | Uses the first printer of the server. Only cancel works; the pause button does nothing. No temperatures. |
| ESP3D | Address. | No status, so no pause or cancel in the app. Do steps 8 to 11 at the printer. |
| MKS WiFi | Address only. No search. | No status, so no pause or cancel in the app. Do steps 8 to 11 at the printer. |
| Bambu Lab (LAN) | IP address, access code, serial number. Turn on LAN mode on the printer. The search can find it. | Camera card. |
| Bambu Lab (signed, no LAN mode) | The same, plus your own slicer credentials. This guide does not say how to get them. | Camera card. |

## What to report

Open a [bug report](https://github.com/BaIanced/OrcaStudio-Android/issues/new/choose), also when all steps worked. Write:

- the app build (**More > About**), the device and the Android version;
- the printer host you chose, the printer and its firmware version;
- the result of each step, and the exact message the app showed if one failed;
- the crash text, if the app offers it on the next start.

Reports are public. **Leave out access codes, API keys, passwords, tokens, serial numbers and IP or web addresses.** Check
screenshots too: the Device tab shows the printer's address.
