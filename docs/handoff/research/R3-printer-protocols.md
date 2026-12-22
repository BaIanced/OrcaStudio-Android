# R3: Non-Bambu printer protocols (2026-12-15, time-boxed, partial)

Key finding: we already have Kotlin clients in `android/app/src/main/java/app/orcaandroid/net/HttpHosts.kt`
(MoonrakerHost, OctoPrintHost, PrusaLinkHost, DuetHost, RepetierHost, Esp3dHost, MksHost, WebOnlyHost) with
test/upload/status/control (pause/resume/cancel). The gaps are Elegoo, Creality WS, PrusaConnect, Flashforge, cameras and rich status.
Upstream `src-orca/src/slic3r/Utils/` has PrintHost types OctoPrint, Duet, UltiMaker, FlashAir, AstroBox, Repetier, PrusaLink,
PrusaConnect, MKS, ESP3D, CrealityPrint, Obico, Flashforge, SimplyPrint, ElegooLink, Moonraker (PrintHost.cpp:80-96, verified).
It also has device-control **IPrinterAgent** classes: MoonrakerPrinterAgent (2.6k lines), CrealityPrintAgent, SnapmakerPrinterAgent,
QidiPrinterAgent (all subclass the Moonraker agent), BBLPrinterAgent and OrcaPrinterAgent. Moonraker-style filament sources: Lanes, HappyHare, CrealityCfs.

| Target | Transport / auth | Upload + start | Status | Camera | Upstream | Effort |
|---|---|---|---|---|---|---|
| Klipper / Moonraker | HTTP + JSON-RPC WebSocket `ws://host:7125/websocket`. Auth: none for trusted clients, else `X-Api-Key` or oneshot token | `POST /server/files/upload` multipart, `print=true` | `printer.objects.subscribe` over WS (push), or poll `/printer/objects/query` | `/server/webcams/list` gives the stream_url, usually `/webcam/?action=stream` (MJPEG) | Moonraker host + MoonrakerPrinterAgent | Low. Our client exists. Add WS subscribe, webcam list, macros/filament (port the agent logic to Kotlin) |
| OctoPrint | HTTP REST, `X-Api-Key` (Application Keys plugin for pairing) | `POST /api/files/local` multipart, `print=true` | `GET /api/job`, `/api/printer`. Push via SockJS `/sockjs` | settings `webcam.streamUrl` (MJPEG) | OctoPrint | Low. Client exists. Add app-key pairing + camera |
| PrusaLink (MK4/XL/MINI/CORE One) | HTTP, HTTP Digest (user `maker` + password) or `X-Api-Key` | `PUT /api/v1/files/usb/<name>` with `Print-After-Upload: ?1` | `GET /api/v1/status`, `/api/v1/job` | no LAN stream on most models. Prusa cameras push snapshots to Connect (unverified per model) | PrusaLink | Low. Client exists. Check Digest + v1 API coverage |
| Prusa Connect (cloud) | HTTPS to connect.prusa3d.com, Prusa account OAuth. Upstream does a browser hand-off | upstream upload flow via Connect (unverified detail) | cloud API | cloud snapshots | PrusaConnect (subclass of PrusaLink) | Medium. Cloud OAuth on Android. Do after LAN |
| Elegoo SDCP v3 (Centauri Carbon, Saturn/Mars resin, Neptune 4 via Klipper) | WebSocket `ws://host:3030/websocket`, no auth, max 5 clients. Discovery: UDP "M99999" to port 3000 | HTTP multipart upload with MD5 + chunking, then SDCP Cmd 128 start (cmd number unverified) | SDCP status push over WS | MJPEG `http://host:3031/video` (unverified path) | ElegooLink, incl. a CC2 branch using token + `system/info` and MQTT topics | Medium. Write a Kotlin WS client, use ElegooLink.cpp (1.3k lines) as the spec. CC2 uses MQTT, a separate path |
| Creality K1/K1C/K1 Max/K2 (Creality OS = Klipper) | WebSocket `ws://host:9999` (JSON, no auth). Many units also run Moonraker on 7125 or Fluidd/Mainsail on 4408 | HTTP upload (upstream `make_url("upload/...")`), then WS print command with `/usr/data` or `/mnt/UDISK/printer_data/gcodes` path | push over 9999 (temps, progress, CFS) | K1: MJPEG `:8080/?action=stream` (unverified). K2: WebRTC per Creality support page | CrealityPrint (Beast WS) + CrealityPrintAgent (CFS) | Medium. Kotlin OkHttp WS. Port layouts differ by firmware revision (K1C 2025 has no :80 UI) |
| Snapmaker U1 | Klipper + Moonraker (Snapmaker forks on GitHub). Plus MQTT 1884 (LAN) / MQTTS 8883 and HTTP 80/443/8080 | Moonraker upload | Moonraker | Moonraker webcam (unverified) | SnapmakerPrinterAgent (Moonraker subclass) | Low on top of Moonraker. Auth 401 happens when the subnet is not in moonraker.conf `trusted_clients` |

Notes:
- Generic Moonraker covers Voron/RatRig/Sovol/Qidi/Elegoo Neptune 4/Creality K1 (when rooted or on newer firmware)/Snapmaker U1, so it has by far the biggest reach.
- Reuse vs rewrite: the upstream clients are wx/Beast/libcurl C++ tied to GUI dialogs. Calling them through JNI means pulling in slic3r GUI code,
  so rewriting in Kotlin (HttpURLConnection + one WS lib) is cheaper per host. Use the C++ as a spec: endpoints, path quirks, CFS/AMS mapping.
  Exception: the filament-mapping logic in MoonrakerPrinterAgent/CrealityPrintAgent is large. Consider JNI-calling only its pure functions (unverified feasibility).
- Unverified items are marked inline. Check the SDCP cmd numbers, camera paths and the Creality upload port on real hardware before shipping.

Sources:
- Moonraker API: https://moonraker.readthedocs.io/en/latest/web_api/ and the external API docs
- OctoPrint REST: https://docs.octoprint.org/en/master/api/
- PrusaLink OpenAPI: https://github.com/prusa3d/Prusa-Link-Web/blob/master/spec/openapi.yaml
- Elegoo SDCP: https://github.com/cbd-tech/SDCP-Smart-Device-Control-Protocol-V3.0.0 ; https://suchmememanyskill.github.io/OpenCentauri/software/api ; https://pypi.org/project/pycentauri/ ; https://github.com/vvuk/cassini
- Creality: https://pypi.org/project/creality-k1-api/ ; https://community.home-assistant.io/t/ha-creality-ws-thread/940980 ;
  https://forum.creality.com/t/k1c-2025-orcaslicer-workarounds-for-missing-web-interface/47164 ; https://forum.creality.com/t/orcaslicer-2-4-1-k2-pro-cfs-device-control-findings/52221 ; https://www.creality.com/support/creality-k2-plus-cfs-combo
- Snapmaker U1: https://wiki.snapmaker.com/en/snapmaker_orca/qsg ; https://www.snapmaker.com/blog/snapmaker-u1-firmware-now-on-github ;
  https://forum.snapmaker.com/t/resolved-snapmaker-orca-and-u1-issue-error-401-unauthorized-see-solution/41047

## Ranked order to add/finish
1. **Moonraker upgrade** (WS push status, webcam list, pause/resume/cancel UI, filament lanes): our client exists, it has the largest install base, and it also covers Snapmaker U1, Qidi and some Creality/Elegoo printers.
2. **Creality K-series native WS (9999 / 4408)**: popular and not rooted by default. Upstream already solved the path and CFS quirks we can copy.
3. **Elegoo SDCP (Centauri Carbon)**: big seller and a simple no-auth WS, but it needs a new client and real-hardware checks. CC2 MQTT comes after that.
4. **OctoPrint/PrusaLink polish** (camera, app-key pairing, Digest auth): small work because the clients exist.
5. **Prusa Connect cloud**: needs OAuth and cloud policy work. Lowest return for a LAN-first app.
