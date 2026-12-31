# Review 9: printer connections (task 9)

Base: the work branch at 220825fd. Every line of the 14 owned files was read, with their callers (`ui/DeviceController.kt`,
`ui/device/LiveHost.kt`, `service/PrintMonitorService.kt`) and the desktop's `src/slic3r/Utils` at the pinned commit. Where the
answer depends on the printer, its own source was read too: Moonraker, RepRapFirmware 3.5, ESP3D 2.1 and 3.0, MKS-WIFI,
PrusaLink and Prusa's Buddy firmware. Paths are under `android/app/src/main/java/app/orcaandroid/`; line numbers are in this branch.

## 1. What was compiled and run, and what was not
- **Nothing ran on a device or against a real printer, and no Gradle build was made** (no Android SDK here). CI has to build it.
- The `net` package was compiled on a plain JVM against the Android 15 classes, and its tests ran there: 169 passed before
  the changes, 193 after. Each commit was compiled on its own too, with at least the tests it touches.
- All 24 new tests were also run against the old code: they fail there (two only because they use a new function or argument).
- Not compiled: everything outside `net/` (nothing there was changed). `MoonrakerRealServerTest` and `OctoPrintLiveTest` had
  no server and skipped themselves.
- There was no second reader here: each finding was tried again from the printer's side by the same reviewer. Two fixes grew by
  that (Moonraker also took a web page as done; a line break in a name also reached ESP3D 3), two ideas were dropped (section 5).

## 2. Findings, all confirmed and fixed
Severity: C crash or data loss, W wrong print or wrong result, A annoyance.

| # | Sev. | What the user notices, with the input | Fixed in | File:line | Device step |
|---|---|---|---|---|---|
| 1 | W | **ESP3D 2 never got a file, and the app said "Print started".** The app sent to `/upload`, which ESP3D 2.1 does not have: it answers unknown paths with a page and HTTP 200. Now `/upload_serial` with an 8.3 name, as the desktop does; ESP3D 3 on an MKS board keeps `/upload`. "Upload failed" (also HTTP 200) is an error now | 5aad4246 | net/HttpHosts.kt:919 | ESP3D 2.x: Print a small file, it prints under a short name |
| 2 | W | Wrong address (a router, another server) that answers everything with its page: "Sent to printer" or "Print started". Moonraker, OctoPrint, PrusaLink, MKS, ESP3D | 1ce5fbca | net/HttpHosts.kt:314 | OctoPrint type with the router's address, Send: an error |
| 3 | W | MKS WiFi: `M23 file` and `M24` went over two connections right after each other. The firmware takes one client: a second one ends the first or is turned away, so the print could stay out while the app said it had started (depends on timing) | 77c1a1ef | net/HttpHosts.kt:968 | MKS board: Print ten times, it starts each time |
| 4 | W | A server with Moonraker's API that ignores the `print` field: "Print started", nothing prints. Now the app sends the start itself, as the desktop does | 6ca86e0d | net/HttpHosts.kt:449 | Only with such a server |
| 5 | W | Wi-Fi drops after the last byte of a Print, or the answer takes over 120 s: "The connection broke off" or "The printer did not answer", no history entry, no monitor, though the printer prints. Sending again can print twice (Repetier queues it). Now the same "check on the printer" result as for Bambu, Creality and Elegoo | 694de822 | net/HttpHosts.kt:36 | Print, switch Wi-Fi off at 100 %: the message, and an entry in the history |
| 6 | W | Duet: an apostrophe in the name (`Tom's part`): the file is uploaded, "Print started", nothing prints. RepRapFirmware reads `'s` in a quoted name as `s` | feac2a87 | net/HttpHosts.kt:772 | Duet: Print an object named `Tom's part` |
| 7 | W | Duet with a running or paused job, or halted: "Print started", though the firmware refuses it, and the monitor follows the other job | c933b7e3 | net/HttpHosts.kt:770 | Duet: Print during a print: "did not start" |
| 8 | W | A line break in an object's name (a 3MF can hold one) went as it was into request headers and into printer commands. It stays part of the name now; over FTP the send is refused with a clear message | beab19e1 | net/HttpHosts.kt:277, net/FtpsClient.kt:117 | None needed |
| 9 | W | Cancel in the last moment of an upload: the connection was closed after the last byte, and the app showed the error of the closed connection instead of "Sending cancelled". For a Print it now says to check the printer, which may have it all. Found through an Elegoo test that failed now and then | a262d44f | net/UploadCancel.kt:38 | Send, Cancel at 99 %, some ten times: never an error |
| 10 | C | A broken MQTT packet that claims up to 256 MB: out of memory in the reader thread ends the app. Now only the connection ends | 54fa7172 | net/MqttClient.kt:129 | None needed |
| 11 | A | "NaN°" as bed temperature for a printer without a heated bed (Moonraker, OctoPrint, PrusaLink, Duet) | fde6b077 | net/HttpHosts.kt:320 | Klipper without `heater_bed`, Device tab: a dash |
| 12 | A | Duet was told the time in a form it does not read, so files on a board without a clock have no date | b78f8e7c | net/HttpHosts.kt:748 | Restart the Duet, Send, look at the file's date |
| 13 | A | A printer the search finds at an IPv6 address went into the connection without brackets and could not be reached. How often Android reports IPv6 there was not checked | b278ff00 | net/Discovery.kt:22 | Search in a network with IPv6: the picked address answers |
| 14 | A | PrusaLink with `user:password`, printer off: each status poll and each tap waited 16 s instead of 8 | be730264 | net/HttpHosts.kt:70 | PrusaLink off, open the Device tab: error after about 8 s |

New behaviour worth knowing: over ESP3D 2 two files whose names start with the same 8 letters replace each other on the SD card,
and "part_plate1" and "part_plate2" do. The desktop has the same limit; the firmware takes no longer names there.

## 3. The requests against the desktop (`src/slic3r/Utils`)

| Host | Same | Differs in a way that matters |
|---|---|---|
| Moonraker | `/server/files/upload`, `print`, queue | App adds a checksum and the 7125 search. The start after an ignored `print` was missing (no. 4) |
| OctoPrint | `/api/files/local`, `X-Api-Key` | The desktop asks `/api/version` before each upload, so a wrong address fails before the file goes out; the app sees it from the answer (no. 2) |
| PrusaLink | `PUT /api/v1/files/...`, `Overwrite`, `Print-After-Upload`, choice of storage | The desktop reads `upload-by-put` from `/api/version` and else sends `POST /api/files/local`. The app always uses PUT: a printer without that call gives HTTP 404 (not fixed, section 4) |
| Duet | `rr_connect`, `rr_upload`, `M32` | Time format (no. 12). The desktop also has the `machine/...` calls of a Duet with a single-board computer (section 4). It has the apostrophe and busy faults too (no. 6, 7) |
| Repetier | `/printer/job`, `autostart` | The desktop lets the user pick the printer (`printhost_port`); the app takes the first (section 4) |
| ESP3D | `M23`, `M24`, 1.5 s wait | Path and short name (no. 1) |
| MKS | `X-Filename`, port 8080, 1.5 s wait | One connection, answers awaited (no. 3) |
| Creality | Model from `/info`, path from the file list, one start command | No CFS mapping (known). Waits for an answer where the desktop ignores it, and then says "check" |
| Elegoo | Pieces of 1 MB, MD5, status 8, start 128 | The protocol is found by asking, not from the preset's model. No choice of timelapse, levelling or plate side with the start: off, off, the textured (PTE) side |
| Self-signed HTTPS | - | The desktop takes a CA file (`printhost_cafile`); the app has none, so such a server fails with a certificate error |

## 4. Needs a decision, not changed
- **Repetier-Server with several printers: a Print always goes to the first one** (HttpHosts.kt:859; TESTING.md:54 says so). It can
  start on the wrong printer. Suggested: with more than one, take the printer from the address (`.../printer/<slug>`) and
  refuse a start without it. This takes sending away from users for whom the first printer happens to be right.
- PrusaLink without PUT, and a Duet with a single-board computer that lacks the `rr_` calls: a second way to upload, as the
  desktop has, or leave it. Both fail with a clear 404 today.

## 5. Suspected, not changed
- A printer that refuses a file early (storage full, another transfer runs) and closes: the app says "The connection broke off"
  and not why, since Android's HTTP client can't read the answer after a failed write. Needs a device to tell.
- `DigestAuth.kt:47`: a challenge with `MD5-sess` gets a wrong answer. No printer is known to send one.
- `PrinterModel.kt:16`: "Bambu Lab H2D Pro" counts as H2D, so a send to an H2D gives no model warning. Telling them apart needs
  the H2D Pro's serial prefix, or it would warn owners of the Pro without cause.
- An address that is no valid host name: Android's HTTP client may put the whole request into its error text, which for Duet and
  Repetier holds the password or key (it goes into the query there). Only on the user's own screen and log; not checked on Android.
- Dropped after a second look: M24 and M32 sent twice by the HTTP client (the firmware refuses the second one), and a cancel in
  the first moment of a connection (the next check ends it).

## 6. Notes for code (other files)
- `ui/FileController.kt:625`: `gcodeFileName` takes a project or object name as it is. A "/" makes a folder on some hosts and an
  FTP error on Bambu printers; cleaning the name there would cover every host and the saved files.
- `docs/TESTING.md:57`: ESP3D files now have short names on the printer.

## 7. Read, nothing found
A start sent twice (Moonraker, Bambu, Creality, Elegoo send it once), the login after a redirect or to another host, keys in
the app's own error texts, cancel during connect, upload and file check, WebSocket framing and limits, FTPS fallback and socket closing,
the mDNS parser with cut and looping names, OctoPrint and PrusaLink states against their sources, the manual controls.
