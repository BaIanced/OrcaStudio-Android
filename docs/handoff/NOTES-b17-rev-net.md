# Review: net and sign-in, 267da79e..HEAD

Scope: the 12 commits touching `android/app/src/main/java/app/orcaandroid/net` and `ui/device/BambuAccountSection.kt`.
By reading only: nothing was built, run or tried on a printer. Paths below are relative to `app/orcaandroid/`.

No high-severity finding. No deadlock in the token refresh lock, no new socket leak, no token or ticket in the new log lines.

## Findings

### 1. Low to medium: a hidden iframe passes the check of the local Bambu sign-in server
`net/BambuLoopback.kt:137` (c2facaf1)

- `bambuTicket` rejects a request only when `Sec-Fetch-Mode` is not `navigate`. A page load inside an iframe also sends `navigate`, with `Sec-Fetch-Dest: iframe`. The comment above it ("keeps out ... any other open page") is therefore not true for iframes.
- Failure: while a sign-in is open (up to 10 minutes, longer after a retry), a hostile page in the same browser loads iframes to `http://localhost:<port>/?ticket=<attacker's ticket>&redirect_url=https://bambulab.com/` over the ephemeral ports. On a hit the app is signed in to the attacker's account, and what the user then sends through the cloud goes there. The user's own ticket is not exposed.
- Limits: the page must find a random port, and browsers with local-network restrictions may block it. Not tried in a browser.
- Fix: also return null when `Sec-Fetch-Dest` is present and not `document`. Add a test with `Sec-Fetch-Dest: iframe`. A top-level redirect or popup still passes; the bare callback address leaves no room for a state value.

### 2. Low: Duet, Cancel shortly after Resume does not cancel
`net/HttpHosts.kt:585-596` (def2f1e5; the old code never cancelled a running print, so this is a gap in the fix, not a regression)

- `cancel()` sends M25 once, also in state `R` (resuming). RepRapFirmware 3.5 answers M25 with "Printing is already paused!" unless it is in the not-paused state (its `GCodes2.cpp`, `case 25`), so that M25 is lost. The resume finishes, the state becomes `P`, and the loop only waits.
- Failure: Resume, then Cancel while resume.g still runs. The print goes on; after 30 s the call throws. The Device tab gets the error, but the notification's Cancel drops it (`service/PrintMonitorService.kt:53`, `runCatching`), so there the user sees nothing.
- In the Device tab the call holds `liveLock` meanwhile (`ui/DeviceController.kt`, `withHost`), so status and other controls wait up to 30 s.
- Fix: in the loop, wait while the state is `R` or `D`, and send M25 when it is `P` or `M` and no M25 was sent since the last `R`.

### 3. Low: the stale-reply fix misses answers still queued in obn
`net/ObnHost.kt:202-203` (4068b3ac)

- `command()` clears the old answer first, then `request()` calls `ensureConnected()`, whose `drain()` applies the events queued since the last poll. An answer to another app's command with the same number, still in that queue, is stored after the clear and taken as ours.
- Failure: the desktop app and this app both count from 20000. The desktop's command was refused just before the user taps Pause here, with the same number: the app reports "The printer refused pause" although it did not, or takes the other app's success as its own.
- `BambuHost` does not have this queue; its reader thread applies reports at once.
- Fix: call `ensureConnected()` before the clear. Stronger, for both hosts: accept a reply only if its `command` equals the one sent.

### 4. Low: Moonraker, each call to a printer that is off takes twice as long
`net/HttpHosts.kt:273-289` (49d2d324)

- Nothing is remembered until Moonraker answers, so every call probes the configured port and then 7125, each with an 8 s connect timeout. Before, only the first call on a host object probed.
- Failure: printer off and the network drops the packets silently: each status poll takes up to 16 s instead of 8 s. In the Device tab the poll holds `liveLock`, so a tapped control waits that long too. No effect when the address is refused or unreachable at once, or when the user typed a port.
- Fix: when the configured port fails with a timeout or no route, skip 7125. Keep trying 7125 after "connection refused".

## Older problems seen on the way (not from these commits)

- `net/FtpsClient.kt:34-37`: the control socket is not closed when connect, the TLS handshake or the login fails, because `use` starts only once the session object exists. The data socket is not closed when its handshake or the 125/150 reply fails.
- `BambuHost.command` and `ObnHost.command` return null when no reply comes within 5 s, and `control()` still reports success.

## Checked, nothing found

- `OrcaCloud`: always `refreshLock` before `lock`. Sign-out or a new sign-in during a refresh is caught by the `session !== s` check, and a second waiter uses the refreshed session.
- `MqttClient` / `BambuHost` reconnect: the socket is closed on failed connect, failed subscribe and reader exit. `close()` during a connect is handled.
- `BambuLoopback`: loopback address only, `Host` checked, one ticket, closed with the dialog, size and time of a request capped.
- Duet state `T` (tool change): RepRapFirmware 3.5 reports `P` during a print even while changing tools, so cancel covers it.
- `Thread.sleep` in the ESP3D, MKS and Duet calls: nothing in the app interrupts those threads.
- `BambuReport.merge`, the streamed MD5, and the OctoPrint, PrusaLink, MKS and ESP3D changes: no regression seen.

## Recommended next step

Fix 1 (one line plus a test) and 2 (small loop change plus a mock-server test: `R`, then `P`, then `S`) before the next release. 3 and 4 are small and can go in the same commit round. Put the FTPS socket leak in the backlog.
