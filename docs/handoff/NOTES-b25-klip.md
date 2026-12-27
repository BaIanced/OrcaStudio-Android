# b25 KLIP: Moonraker code against a real server (2026-12-27)

Server: Moonraker 43264ce + Klipper 57330fa ("Linux process" MCU, kinematics none, GPIO and ADC stubbed), WSL distro Ubuntu, folder `~/b25-klipper-test` (kept). Setup and test: `android/scripts/hosttest/moonraker.sh`, `MoonrakerRealServerTest` (skipped without `ORCA_MOONRAKER_URL`).

## Result
PASS as before: connection test, port 7125 found without a port, wrong port and wrong path, upload (spaces, non-ASCII, `# ; % & + = '`, subfolder), upload and print, progress, layers, temperatures and targets, pause, resume, cancel, complete / cancelled / error, queued job (`queue_gcode_uploads: True`), refused start without the queue (`print_started: false`, checked with curl), webcam snapshot (relative and absolute), trusted-client refusal, API key, user:password login.

Fixed (`net/HttpHosts.kt`, Moonraker part):
- Remaining time was 0 until the first extrusion (`print_duration` 0).
- A shut down Klippy showed the last job's error text instead of its own reason.
- Upload over the printing file (403) told the user to check the API key.
- Wrong user:password showed "HTTP 400: Bad Request".

Also fixed (`Http.serverMessage`): current Moonraker puts only "Bad Request" and the like into `error.message`; the reason ("SD busy", "Unable to open file") is now read from the last `ServerError:` line of `error.traceback`, never with a server path.

## Observed, left as is
- Without Klipper, or with Klippy shut down, upload and print is queued when the queue takes uploads: the app says "queued", as the server does.
- Without Klipper, status() throws 503.
- Pause, resume and cancel with no job answer "ok".

## Not tested
Behind nginx on port 80 (Mainsail / Fluidd), HTTPS, a real network with drops, a real printer, a real camera server, the app UI on a device, LDAP logins, `cancelUpload` against the real server (covered by the fake-server test).
