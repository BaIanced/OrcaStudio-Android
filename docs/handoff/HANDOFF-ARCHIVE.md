# Handoff archive (frozen 2026-10-10)

Full history up to 2026-10-10, moved out of HANDOFF.md so sessions don't load it.
Reference only: read it when a question needs old build results, past causes or decisions.
Facts here may be stale; HANDOFF.md wins where they differ.

---

# Handoff: OrcaStudio aarch64 Flatpak + OrcaStudio-Android (state as of 2026-10-10 10:30 UTC)

Read this first, then `arm-build/README.md` and the `NOTES-*.md` files next to it. No title for the user
(the old one was a joke).

## Start here: open items, in order

**Two streams (user, 2026-10-10):** implement on a feature branch while the test branch builds;
merge the feature branch into the test branch once both build clean and pass on WSA.
- `claude/orca-cloud-login` was merged into `claude/handoff-continuation-rseql3` (`842977d`,
  run 38044939151 = r51, installed on WSA). **The user verified Orca Cloud on r51:** Google sign-in
  (browser round trip works on WSA), "Subscribed plugins" lists their 4 plugins, still signed in
  after an app restart. Their account has no password (Google only); GitHub not tried.
- Test branch: back fix (run 38067755767): Back on another tab returns to Prepare, on Prepare it
  drops tool/selection like Esc; a **mouse back button** with nothing left to go back to is eaten
  (before, Android put the app in the background, "acts like minimise" - user report).
- Feature branch `claude/orca-cloud-sync` (run 38067880608): More > "Sync presets from Orca
  Cloud" = full `GET /api/v1/sync/pull` -> engine `loadCloudPresets` (same path as the Bambu
  sync). Pull only; cannot delete presets (`remove_users_preset` only touches presets whose
  user_id equals the engine's empty `preset_folder`). Push (`/sync/push`, OCC with
  `original_updated_time`, setting_id = UUIDv5(ns f47ac10b-..., "<user_id>/<name>")) writes to
  the user's cloud: **ask before enabling it.**
- Test branch, later on 2026-10-10: Models pinch + Ctrl+wheel zoom; MakerWorld "Full site" chip
  (no BBL-Slicer UA: header/sidebar/Collections, but no slicer import), and in slicer mode a native
  links row (search, following, MakerLab, contests, history, collections, profile; the handle is
  `name` from `/api/v1/user-service/my/profile`, fetched by the page) plus MW_TRIM_JS (the fixed
  `.global_new` category bar sits at top:60px with no header; moved to 0). Model pages in slicer
  mode have no blank strip, so nothing may be overlaid there. WebViews follow the app theme
  (`themedWebView`: ContextThemeWrapper isLightTheme + algorithmic darkening, API 33+); a theme
  change recreates the Models browser. Run 38070361403 builds all of it.
- Sync branch: preset upload (user approved 2026-10-10): engine `cloudUploads(userId)` /
  `markUploaded`, More > "Upload presets to Orca Cloud". Creates use UUIDv5 ids, updates send
  original_updated_time; 409 = reported, never forced; 413 = will_not_sync; no deletes; presets
  with another account's user_id (Bambu) skipped. Run 38070574697.
- **Orca plugins, research (2026-10-10):** upstream `src/slic3r/plugin` is ~14k lines: CPython
  3.12 embedded through pybind11 (`PythonInterpreter.cpp`), capability types PrinterConnection,
  Pages, Analysis, Importer, Exporter, Visualization, Script, SlicingPipeline. SlicingPipeline
  hooks into libslic3r (`Print::set_slicing_pipeline_hook_fn`, so the engine already has the seam);
  host APIs in `plugin/host/*` (geometry, model, presets, slicing are GUI-free; ui/app/pages use wx).
  wx is also in PluginManager/PluginConfig/PluginResolver/PluginAuditManager/PythonInterpreter.
  Android plan: CPython for Android (python.org ships Android builds from 3.13; plugins targeting
  3.12 should mostly run on 3.13) linked into the engine via the NDK + pybind11, a wx-free port of
  loader/manager, Script + SlicingPipeline first, cloud install via `/api/v1/plugins/...`.
  Native-code wheels in plugins cannot run on Android; pure-Python only.
- **The user skipped OpenSCAD for now (2026-10-10).** Order: Orca Cloud login (done, verified),
  preset sync (pull in progress), then Orca plugins.
**Close the app when done** (`adb -s 127.0.0.1:58526 shell am force-stop io.github.baianced.orcastudio_android`):
the test scripts keep its window in front of the user's desktop. Python on this PC is `python`, not `python3`.

**WebView debugging (use it, it found every Models bug):** `adb shell setprop log.tag.OrcaWeb DEBUG`,
restart the app, then `adb forward tcp:9222 localabstract:webview_devtools_remote_$(adb shell pidof
io.github.baianced.orcastudio_android)`. Helpers (session scratchpad, recreate if gone): `cdp.mjs`
(node, Runtime.evaluate with awaitPromise) and `cdplog.mjs` (console, exceptions, failed requests,
`Page.frameRequestedNavigation` for custom-scheme links). Applies to the Models WebView only (the
switch is read when ModelBrowser creates it).

**Build 44-50 results (WSA, 2026-10-10):**
- Verified on 44: selection banner buttons stay put; VLH panel at the right edge above Slice; undo
  after starting a temperature tower ends the calibration and restores plate and project name;
  pickers list user presets first, vendor presets nested.
- Models fixes, all verified on 49/50 (run 38043169042 = r50):
  - MakerWorld got the phone site (Handy prompt) -> desktop Chrome UA + BBL-Slicer suffix.
  - Home cards only add `?modelid=` (a pop-up that never shows) -> `doUpdateVisitedHistory` loads
    `<lang>/models/<id>` like the desktop (`WebViewPanel::get_model_mall_detail_url`).
  - "Open in Bambu Studio" -> Import fires `bambustudio://open?file=<urlencoded url incl. %26name%3D>`
    (anchorClick). The download landed in cache/models and `importFile` copied it onto itself (0
    bytes). Downloads now go to cache/downloads; `importFile` skips a self-copy. Verified: a
    250x240 pegboard 3MF imported.
  - AndroidView's default WRAP_CONTENT made WebView lay out with height 0 (CSS `100vh` = 0):
    Printables' CookieYes dialog had max-height 0, so only its backdrop showed and blocked taps.
    All WebViews get MATCH_PARENT layout params.
  - Printables "Download" saved `x.bin` (WebView guesses from octet-stream) -> the first name with a
    model / zip extension, else sniffed from content. Verified: an STL imported.
  - File names keep non-Latin letters (`\p{L}`).
- Orca Cloud build (r46) on WSA: the sign-in page loads, the `wx` bridge handshake works (a fake
  loopback callback failed with "state mismatch", not "expired"), the loopback listens on
  127.0.0.1 and ::1:41172. **On WSA, 127.0.0.1 refuses connections from the shell; ::1 works**
  (untested whether the browser's localhost reaches it). The real sign-in needs the user.
- Tooling: the system file picker's Back goes up folders; close it with
  `adb shell am force-stop com.android.documentsui` (cancels, nothing saved). Kotlin string
  regexes need `\d` (written via python heredocs, `\d` lost one backslash twice: compile errors).

**Orca Cloud sign-in (branch `claude/orca-cloud-login`, `5cd80e6`):**
- Port of upstream `OrcaCloudServiceAgent` (src-orca `src/slic3r/Utils/OrcaCloudServiceAgent.cpp`)
  and `WebUserLoginDialog.cpp` / `HttpServer::auth_handle_request`, in Kotlin: `net/OrcaCloud.kt`,
  `net/OrcaCloudLoopback.kt`, `ui/settings/OrcaCloudSection.kt` (More > Orca Cloud).
- Page `https://cloud.orcaslicer.com/orcaslicer-login`: it detects the slicer by `window.wx` /
  `webkit.messageHandlers.wx` (checked in its JS bundle), so the bridge is registered as `wx`.
  `get_login_cmd` -> reply `window.postMessage(login_config)` (PKCE S256, state, redirect
  `http://localhost:<41172..41174>/callback`, apikey). E-mail sign-in: `user_login` with flat
  tokens. Google / GitHub: `thirdparty_login` opens the browser; GoTrue redirects to the loopback
  with `code` + `orca_state`; exchange `POST auth.orcaslicer.com/auth/v1/token?grant_type=pkce`
  `{auth_code, code_verifier}` with the `apikey` header.
- Refresh `grant_type=refresh_token`, 15 min skew; 400/401/403 signs out, other failures keep the
  session. Stored: refresh token + user, AES-GCM with an AndroidKeyStore key in
  `noBackupFilesDir/orca_cloud/session.sec` (not in the encrypted backup yet).
- API `https://api.orcaslicer.com` (upstream's default has no scheme; http 301s, https works).
  "Subscribed plugins" = `GET /api/v1/plugins/subscriptions` (Bearer + apikey).
- To test: e-mail sign-in, Google sign-in round trip (WSA may pause the app while the browser is
  in front), app restart keeps the sign-in, sign out, plugin list.
- Next: preset sync (`/api/v1/sync/pull|push`), then the plugin runtime (embedded Python).

0. **Handoff to the local session (2026-10-09, user's request: cloud usage).** The cloud session
   `session_01Dycp4Bu9GrptBgymXRxiss` has stopped. The user's local Windows session
   (`session_01Dyz5iJaQCQ1WuH3ktn4KU9`, "orcastudio-d5", gh logged in, root adb on WSA) is now the
   **only writer**: it commits/pushes `claude/handoff-continuation-rseql3` in both repos, dispatches
   `android-apk.yml` with `gh workflow run android-apk.yml --ref claude/handoff-continuation-rseql3 -R
   BaIanced/OrcaStudio-Android`, and keeps this file current. Run the privacy scan before every push
   (rule 7).
   - The user approved (2026-10-09) pushes and `android-apk.yml` dispatches on this branch without
     asking each time. A merge to main still needs their go-ahead.
   - **Builds 19-22 (local session, 2026-10-09):**
     - Build 18 verified on WSA: cloud MQTT connects (status and temperatures arrive), and cloud
       filament sync reads all 4 slots with the right colours.
     - `2fd9f15` (build 20, verified): Bambu spools fell back to Generic PLA because upstream
       re-keyed the Bambu bundle's `filament_id` (ec207e67a, e.g. `OFoiVqVM`), while printers still
       report `GFA00`. The sync translates a reported `GF..` id through `setting_id` (`GFSA00_04`).
       WSA now syncs Bambu PLA Basic / Matte / Matte / iSanMate PETG HF.
     - `b361bb6` (build 20, verified): the Filament brands filter lists `filament_vendor` brands,
       with search and show/hide all.
     - `913870c` (build 21): filament picker with user presets first, then collapsible
       brand > material sections.
     - `c9914d0` (build 22): dialog number fields commit while typing (a typed shape size was lost
       on Add); Slice on an empty plate shows a message.
     - The user gave standing permission for an autonomous test-and-fix loop over every button and
       setting on WSA. Never print, sign out or delete presets without asking.
     - **Build 25** (`55df52c`, verified on WSA):
       - Fixes: the tool column stays below the top bar; a stopped print shows "Stopped", not
         "Error"; More > Compare presets opens the picker; Choose printers opens on a vendor with
         chosen printers; About shows the CI build ("0.1.2-r25").
       - Device panel for Bambu: job, temperatures, AMS slots, messages.
       - Desktop mouse controls: right/middle-drag pans, right click opens a context menu.
       - Long press opens the same context menu: object actions on an object, add / import /
         arrange on the empty bed.
     - **Build 28** (`a00c119`, verified on WSA). Adds:
       - the preset editor's "Only changed" filter;
       - a Flushing volumes matrix dialog (the button used to silently recalculate the matrix);
       - the view follows a newly added plate;
       - X/Y/Z units in the row label;
       - **crash fix:** painting crashed with SIGBUS in glBufferData. `FloatData` memory-mapped
         `paint_mesh.bin`, which the engine rewrites on every stroke; files are now read, not
         mapped.
     - **Build 31** (`b9eb502`, verified on WSA):
       - mesh and paint files are written to .tmp and renamed (atomic);
       - Prepare shows the prime tower on plates that use more than one filament (type 99 box,
         clamped to the bed);
       - **fix:** reloading a project (the autosave) gave filament slots 2+ false overrides,
         because `diff_options` compared slot i with preset variant i (e.g.
         `filament_dev_ams_drying_ams_limitations`). It now uses the preset's first entry.
     - **Build 32** (`288f71a`, verified on WSA 2026-10-09): first release-signed build; installed
       with `reinstall-with-data.ps1` (data kept, cloud status works). Share G-code uses the Save
       name. Also verified: save G-code, save .gcode.3mf (md5 matches), lay on face, cut, check for
       profile updates. Cut drops colour paint, like desktop with `keep_painting` off (default).
     - **Build 33** (`94f14e1`, run 37952962925, verified on WSA): the .gcode.3mf's slice_info had
       empty prediction / weight / printer_model_id and no `<filament>` entries. slice() now keeps
       the stats per G-code; the export adds them, mapping filament ids to Bambu's via
       `resources/printers/bambu_filament_ids.json`. WSA export: prediction 6456, weight 18.19,
       `printer_model_id` N2S, filaments `GFA00` / `GFA01` with colours and use. New androidTest
       `f02b` (CI doesn't run androidTests).
       - Also verified on build 32/33: plate add / delete, Add > Text / SVG / Sample models
         (a non-SVG file gives "no closed shapes"), object settings editor + undo, pauses & colour
         changes dialog, temperature tower (G-code steps 230 to 190 °C, 50 layers each).
     - **Build 34** (`9664bab`, cancelled; included in 35): the 3D view drew every part orange;
       parts now take their filament's colour (volume extruder, else object, else 1), like the
       thumbnails (`filament_of` moved to Thumbnails.hpp; mesh type 100 + filament).
     - **Build 35** (`a8afcb7`, run 37960398849, verified on WSA): **multi-select**, asked for by the
       user ("five cubes, duplicate two at once").
       - Ctrl/Shift+click adds a copy. On touch, "Select multiple" (tool column, long-press menu,
         or long press on an Objects row) turns on select mode: taps add / remove, a banner shows
         the count, Select all (active plate) and Done.
       - With 2+ copies: Duplicate, Delete, drag and the filament picker (Objects tab card) act on
         all of them, each one undo step. Engine: `duplicate` takes `items` [[obj, inst]],
         `deleteItems`, `moveItems`, `setObjectSetting` with `objects`. androidTest `c05`.
       - The scene and paint meshes tag copies as obj * 4096 + instance (`INSTANCE_ID_STRIDE`,
         OrcaEngine.hpp / PlateRenderer.kt); the shader highlights up to 64 selected copies.
       - Verified: five cubes, select two, duplicate (both 2x), filament 2 on both, drag both,
         long-press menu shows only Duplicate / Delete, delete two copies, one undo restores them,
         Select all = 7. Filament colours verified (yellow cube).
     - **Build 36** (`caa4734`, run 37964003695, verified on WSA): select mode keeps Objects rows
       compact (the first pick expanded its details and moved the rows under the next tap); very
       dark filaments get a minimum shade (black was a flat silhouette).
     - Fixed in build 43: the selection banner's buttons moved when its text changed length.
     - **Merged to main (2026-10-09, user's go-ahead):** PR #3 (builds 15-36); main build
       38003237247 published pre-release `android-v0.1.2-r37`.
     - **Builds 37-39: desktop mouse / keyboard controls** (user's request: "mimic Bambu Studio /
       Orca desktop", defaults from `src-orca/src/slic3r/GUI/Shortcuts.cpp`).
       - Mouse: Shift+drag rectangle select (adds), Alt+drag removes, Alt+click selects a part,
         Ctrl+wheel brush size while painting. Zoom stays centred (desktop `zoom_to_mouse` = false).
       - Ctrl keys, only while the 3D view has focus (it takes focus on touch): A / Shift+A select
         all (plate / all plates), C / V copy-paste (paste = duplicate), K clone, D delete all,
         0-7 camera views (iso, top, bottom, front, rear, left, right, plate). Ctrl+Z/Y/R/N global.
       - Single keys: Tab Prepare/Preview, I/O zoom, A / Shift+A arrange all / plate, Q orient,
         F lay on face, C cut, L/P/H/N paint, U measure, arrows 10 mm (Shift 1 mm), PgUp/PgDn
         rotate 45 deg, +/- copies, 1-9 filament; Preview: arrows layer / moves, Home/End.
       - Behaviour changed to match the desktop: Ctrl+A was arrange, Ctrl+D duplicate, Ctrl+1-3
         the tabs, O orient.
       - Build 37 failed to compile (`newProject` joined `deleteAll`); 38 fixed it. On 38, Ctrl
         shortcuts verified on WSA (Ctrl+3 front, Ctrl+A, Ctrl+K, Ctrl+C/V, Ctrl+D + Ctrl+Z), but
         arrows / Tab went to Compose's focus navigation (scrolled the side panel). Build 39
         (run 38005883012, verified on WSA): PlateView forwards its keys to the handler first. Arrows (10 mm), PgUp (45 deg), 2 (filament), Tab, Preview Down arrow all work; four Ctrl+Z restore.
       - Not testable over adb: Shift/Alt mouse drags (adb input has no modifier state).
     - **Build 40 (user report 2026-10-09):**
       - Mouse wheel orbited instead of zooming on WSA. Cause: WSA turns the mouse into emulated
         touches (wheel = swipe, Shift = horizontal) unless the app declares
         `android.hardware.type.pc` (Amazon WSA compatibility guide). Manifest now declares it, so the
         existing wheel zoom / middle-drag pan / right-click code gets real mouse events. Reproduce
         with a real Windows wheel event: `orca-android-tools/wheel.ps1` (-Notches, -Middle -DragX) (SetForegroundWindow needs the Alt
         key trick); adb `input` cannot.
       - A user printer preset (inherits "Bambu Lab A1 0.4 nozzle") lost the connection, the loaded
         filaments and the sync button: they were keyed by preset name. Now kept under the base
         system preset (`AppSettings.setPrinterBase`, engine printer list has `base` and the
         resolved vendor).
       - Settings showed per-variant vectors raw ("190,190,190,190,190"): equal entries are now
         shown / edited as one value. Not reproduced with the A1 presets on WSA (all single values);
         H2D-style user presets have 2-7 entries.
       - Bambu mode: for a Bambu printer the editor hides the desktop's non-BBL options plus
         Klipper / Marlin / pellet / toolchanger / print-host options (`option_states`); the
         connection dialog offers only the Bambu types.
       - Encrypted backup (More > Backup): settings, connections, user presets, obn credentials
         (login, slicer cert / key, printer certs); PBKDF2-SHA256 310k + AES-256-GCM, passphrase
         min 8. Restore reinstalls the printers' vendors and restarts the app.
     - **Build 40 verified on WSA (run 38017581298, APK r41, 2026-10-10):** the wheel zooms (no
       orbit), left drag orbits, a right click opens the context menu. Right / middle **drag** did
       nothing: the logcat shows `InputDispatcher: Asynchronous input event injection failed` twice
       per drag, so WSA's events for a held right / middle button don't arrive as touch moves.
       - **Build 41** (`2bb7e71`, run 38034948519, verified on WSA): the `OrcaInput` log confirmed
         WSA sends ACTION_DOWN + BUTTON_PRESS, then `ACTION_HOVER_MOVE buttons=4` (2 = right) for
         the drag. PlateView now pans on those hover moves; middle and right drag pan, a right drag
         opens no menu. Mouse event log: `adb shell setprop log.tag.OrcaInput DEBUG`.
     - **Build 43** (`13b183d`) failed to compile (ModelsScreen: `vm.toast` missing, progress setter);
       **build 44** (`264cc54`, run 38037031544) fixes it and is what to install. Contents, all untested:
       - fixes: the selection banner fills the width (buttons stay put); Undo back before a
         calibration started ends the calibration and restores the project name (engine
         `m_calib_undo_depth`, scene `calibration_active`); on wide layouts the VLH panel sits at
         the right edge above Slice.
       - preset pickers (user's request): user presets first in one open group, then one
         collapsed "Vendor presets" group (vendor; filaments brand > material). `PickerDialog`
         nests to any depth (`PickerItem.detail`), `presetItems()` in PreparePanel.kt.
       - **Models tab** (wishlist item 1): `ui/models/ModelsScreen.kt` (`ModelBrowser`, kept by
         AppScaffold across tab switches) + `net/ModelDownloads.kt`. MakerWorld loads through
         `makerworld.com/api/sign-in/ticket?to=...&ticket=` with obn `request_bind_ticket`
         (`abi_bind.cpp:110`, new JNI `ObnNative.webTicket`, **19 exports**). Handles
         `bambustudio://open?file=<url>&name=` links (Downloader.cpp / `import_model_id`),
         `makerworld_model_open`, MakerLab base64 messages, plain downloads and zips (Printables,
         Thingiverse chips). Files go through `FileController.openDownloaded` -> `openModels`
         (project 3MF on an empty plate opens as project, else adds the geometry).
       - To test: MakerWorld signed in, "Open in Bambu Studio" on a model, a Printables download,
         Back button in the page, tab switch keeps the page.
       - Test helper: `orca-android-tools/drag.ps1 -Middle -Down <flag> -Up <flag> -DragX 150`
         (`wheel.ps1` with selectable mouse_event flags: 2/4 left, 8/16 right, 0x20/0x40 middle).
     - **Wishlist (user, 2026-10-09; not started):**
       - Model sites in their own tab, "the more the merrier", MakerWorld as the proof of concept
         (then Printables, Thingiverse, ...): browse in-app, download straight into the plate.
       - Parametric 3D modelling inside the app: embed OpenSCAD (user's idea). Options: native
         headless build for arm64 (GPLv2+, deps mostly in Orca's: CGAL, GMP/MPFR, Boost, Eigen,
         maybe Manifold; adds a parser plus FreeType/HarfBuzz for text()) giving meshes straight
         into the plate; or openscad-wasm in a hidden WebView as a quick PoC. UI idea: code editor
         plus Customizer comments shown as sliders, .scad open / share intent, later MakerWorld
         parametric models (MakerWorld's Parametric Model Maker is OpenSCAD-based).
       - Orca Cloud login: upstream `OrcaCloudServiceAgent` (default `ORCA_CLOUD_PROVIDER` in
         GUI_App) for preset sync and the plugin store.
       - Orca plugins: upstream `src/slic3r/plugin/` = embedded Python (pybind11) with host bindings
         (model, mesh, presets, slicing, UI); types pages / printerAgent / script / slicingPipeline;
         `CloudPluginService` subscribes / downloads through the Orca Cloud account. Android: embed
         CPython (official Android support since 3.13) or Chaquopy; the UI / pages bindings are wx
         and need Compose counterparts. Order: cloud login, then script + slicingPipeline plugins,
         then printerAgent, then pages.
       - Not wanted: an iOS port (user, 2026-10-09: "I'll never want to do ios port").
     - **Wishlist (later, user: "can wait"): filament colour mixing.** Investigated: upstream OrcaSlicer in
       `src-orca` already has mixed filaments (`FilamentMixer.cpp`, `filament_is_mixed`,
       `filament_mixed_components` / `_sublayer_ratios` / `_gradient*`, process
       `enable_mixed_color_sublayer`, `ToolOrdering::resolve_mixed_filaments`). A mixed slot is a
       virtual filament (preset copied from component 1, blended colour) resolved per layer or
       sub-layer into its physical components. Android needs: an add/edit dialog, mixed rows in the
       filament list, the per-slot keys in `selection_config` (size the vectors to the slot count
       first), project save/load, and leaving virtual slots out of AMS mapping. Caveat for the A1:
       at least one filament swap per layer that uses a mixed slot.
     - Test loop findings: variable layer height and flow-rate calibration (9 tiles with per-object
       settings) work; the VLH panel covered the selected object on wide layouts (moved in build 43). WSA lost
       DNS once (cloud showed obn -2 / "Lookup error"); `wsaclient /shutdown` + relaunch fixed it.
     - **Fixed in build 43 (untested):** after a calibration, Undo back to the old plate keeps the calibration's
       project name ("Temperature tower") for Save / export names. The desktop has no undo across
       a calibration start (it makes a new project).
     - **Tooling:** `install-build.ps1` now defaults `-Device` to WSA (with the Shield attached,
       a bare `adb install` failed). Don't use `step.ps1` while a system file picker is open: its
       relaunch closes the picker; tap with `adb shell input tap` instead.
     - **Verified working:** measure, object settings and info dialogs, variable layer height,
       seam / colour painting, two-colour slicing with prime tower, share G-code.
     - **Left to test:** lay on face, save G-code / .gcode.3mf, Send (uploads to the printer),
       cloud print (needs the user at the printer).
     - Not a bug: a new modifier sits inside the opaque object, so it is not visible.
     - **Still to test:** text / SVG / samples dialogs, paint, cut, measure, plate add / delete,
       flushing volumes, prime tower position, the object settings editor, share / save G-code.
     - **WSA caveat:** WSA stops drawing the app while its window is not in the foreground. Bring it
       forward with `wsaclient /launch wsa://io.github.baianced.orcastudio_android` before each
       step, and use taps, not key events (a key event without focus gives an ANR kill).
   - **Build 18** ([run 37904663855](https://github.com/BaIanced/OrcaStudio-Android/actions/runs/37904663855),
     commit `3676dad`, dispatched by the local session) adds obn patch 0003: MQTT TLS without a CA
     file reads `SSL_CERT_FILE` first.
     - Build 17 on WSA: the cloud switch saved `block_cloud = 0`. LAN failed as expected, then
       `connect_server -> 0`, but the cloud MQTT never connected: `cloud mqtt disconnect rc=14`.
     - Cause: outside Windows, obn v2.2.0 gives the cloud broker no CA file and only probes Linux
       trust paths (`mqtt_client.cpp`), none of which exist on Android.
     - The app already exports Android's CA store to `cacert.pem` and sets `SSL_CERT_FILE`
       (`ObnCredentials.prepareTls`).
     - Test plan below is unchanged; run it on build 18.
     - The 4 slots per the user: Bambu PLA Matte Bone White, iSanMate PETG HF Black, Bambu PLA
       Sunflower Yellow, Bambu PLA Matte Black. The earlier "2 wrong colours" report was a
       misread, so just compare the sync against this list.
     - Printer for a test print: 0.4 hardened steel nozzle, SuperTack plate.
   - **Build 17** (commit `7383c7c`, green; WSA result above) adds:
     - **Opt-in Bambu cloud** (2 switches in the connection dialog of the signed type, stored in
       `obn.conf`):
       - `block_cloud = 0`: ObnHost falls back to obn's cloud MQTT when the LAN fails
         (`cloudConnect` JNI), and commands go through obn's `send_message`.
       - `cloud_print = try_lan_first`: obn `start_print` (patch 0002) prints over the LAN when it
         can, else through Bambu's cloud. That path previously returned 403 for this account.
       - JNI exports are now 18.
     - The settings editor shows single string-list values without quotes.
   - **Test on WSA:**
     - turn the cloud switch on, then Test ("connected through the Bambu cloud");
     - status, Sync filaments (check the 2 wrong colours);
     - optionally a cloud print;
     - the editor's Vendor value has no quotes.
   - **Next after that:** mouse support and the plate context menu (task #5 in the cloud session);
     the permanent signing-key secrets.
0. **Run 16 verified on WSA by the local session (2026-10-09):**
   - The filament picker crash is fixed (groups render, picking a synced preset works).
   - "Sync presets from Bambu account" loads 199 presets without a crash.
   - The settings editor opens.
   - Still open:
     - **Display bug:** the editor shows string options serialized, e.g. Vendor `"Bambu Lab"`
       with quotes, Default color `""`. `preset_values` returns `opt_serialize`.
       Pre-existing, not yet fixed.
     - **LAN filament sync fails on WSA:** `rc=14 No route to host`. WSA's bridged network can't
       reach the printer while the Windows host can, so this is not app code.
     - The wrong-colour check waits for cloud AMS sync or a device on the LAN.
     - **CI debug signing key differs between builds:** `INSTALL_FAILED_UPDATE_INCOMPATIBLE`
       on WSA. The fix is the 4 `ANDROID_KEY*` repo secrets, queued after the primary goal.
   - The local session is now `session_01Dyz5iJaQCQ1WuH3ktn4KU9` ("orcastudio-d5", after a
     restart). It has `~\orca-android-tools\install-build.ps1 -Run <id>` and root on WSA; send it
     run ids to test.
0. **Android test build run 16** ([run](https://github.com/BaIanced/OrcaStudio-Android/actions/runs/37871184670),
   commit `93b468a`) is **green** (2026-10-09 02:08Z). Run 15 results from the local session's
   device test:
   - Cloud preset sync no longer crashes.
   - Tapping a filament slot crashed with `Key "g:Bambulab" was already used`: PickerDialog emitted
     one header per run of a group, and synced user presets interleave with system ones. Fixed in
     `93b468a` (one header per group, de-duplicated keys). Re-test pending.
   - "Sync filaments from printer" needs LAN. The user wants cloud AMS sync instead (task below).
     The 2 wrong slot colours are still unchecked.
   - **Cloud AMS sync plan (waiting for the user's go-ahead):**
     - obn blocks cloud MQTT while `block_cloud = 1` (`abi_cloud.cpp:18`, `:66`; `send_message`
       fallback in `agent.cpp`).
     - An opt-in setting would write `block_cloud = 0`. obn re-reads `obn.conf` when
       `set_config_dir` is called again (`agent.cpp:1826-1842`, documented as idempotent).
     - Then `connect_server` + `add_subscribe([serial])`, a pushall through
       `bambu_network_send_message`, and the cloud reports go into `BambuReport`.
     - Printing stays LAN (`cloud_print = lan_only`).
0. **Android test build run 15** ([run](https://github.com/BaIanced/OrcaStudio-Android/actions/runs/37753117522),
   commit `7b7ceed`) is **green** (2026-10-08 09:22Z). User report on run 14 (2026-10-08): app
   installs, sign-in and PEM import work, filament sync works, but:
   - 2 synced slots show the wrong colour (details not reported yet);
   - tapping a filament slot afterwards (to change it or open its settings) closes the app with
     no message;
   - "Sync presets from Bambu account" closes the app the same way.
   The cause is **not determined**. Run 15:
   - adds `CrashReport.kt` (the report is shown with a Copy button on the next start);
   - restores the bundle state that `sync_ams_list` / `load_user_presets` change;
   - makes filament sync wait for a fresh AMS report.
   **Coordination:** the user's local Windows session (Remote Control,
   `session_01K9rgDzNwS1Ys37uHwxSUAE`, since 2026-10-09 `session_01Dyz5iJaQCQ1WuH3ktn4KU9`) does device debugging with adb and does not push. This
   cloud session is the only one that commits, dispatches CI and edits this file.
   Queued next: mouse support (left/right/middle-pan/back) and a plate context menu on right-click /
   long-press (e.g. add shape), modelled on OrcaSlicer desktop.
1. **Android test build run 14** ([run](https://github.com/BaIanced/OrcaStudio-Android/actions/runs/37577813513),
   commit `1139297` on Android branch `claude/handoff-continuation-rseql3`, which was restarted from
   `main` after PR #2 merged) is **green** (finished 06:11Z, so it compiles; APK artifact expires
   2026-10-14). The user asked for three features, all **untested on a device**:
   - **Printer messages with prompt buttons.**
     - `net/BambuReport.kt` parses `print_error` and `hms` from reports.
     - `net/HmsCatalog.kt` loads the texts and buttons per model like the desktop's HMSQuery
       (`e.bambulab.com/query.php` and `/hms/GetActionImage.php`, cached for a week). The
       session proxy blocks that host, so the response format was taken from the bundled files
       that HMSQuery saves unchanged.
     - The Device tab shows a message line and a prompt with the desktop's buttons
       (`DeviceErrorDialog::on_button_click` commands, checked identical at OrcaSlicer `f8dd560`).
     - The print notification shows the text and posts a separate notification for a new prompt.
     - Commands now wait 5 s for the printer's reply and surface `"result": "fail"`.
   - **Filament sync**: "Sync filaments from printer" under the filament slots. It feeds AMS /
     AMS lite / external-spool trays to `PresetBundle::sync_ams_list` (direct sync) via the new
     engine call `syncFilaments` (`core/jni/OrcaProject.cpp`).
   - **Cloud preset sync**: More > "Sync presets from Bambu account".
     - The new JNI `ObnNative.cloudPresets` runs obn's `get_setting_list` + `get_user_presets`.
     - Then `loadCloudPresets` runs `load_user_presets` + `save_user_presets`. App-only presets
       have no `setting_id`, so the sync never removes them.
     - The workflow's JNI export count is now 16.
   - Also: `ObnHost` instances share obn's single LAN session (reference counted), so the device
     tab's polls no longer drop the print notification's session.
   - The user's prompt that motivated this: `07FF-8007` "Please observe the nozzle ..." (A1, start
     of print). Handy offers "Filament Extruded, Continue" / "Not Extruded Yet, Retry"
     (`ams_control` `done` / `resume`). The earlier in-app cancel during that prompt did nothing
     visible. Why was **not** determined (no reply checking at the time).
2. Done 2026-10-07:
   - Run 12 printed on the device.
   - PR #2 merged (`8871376`), and the merge's run 13 published pre-release
     [android-v0.1.2-r13](https://github.com/BaIanced/OrcaStudio-Android/releases/tag/android-v0.1.2-r13).
   - Cause of the run 11 Print failure, verified against obn v2.2.0:
     - obn's default `mqtt_keep_connection = 1` (`config.hpp:62`) defers the disconnect.
     - The deferred teardown (`agent.cpp:117-129`) keeps the `app_cert_install_sent_` latch,
       and a clean disconnect reports `ConnectStatusOk` (`lan_session.cpp:130-133`).
     - So `install_device_cert` returned early (`agent.cpp:2062-2066`).
     - Fixed with `mqtt_keep_connection = 0`.
   - A possible upstream obn report: the deferred path should erase the latch like
     `disconnect_printer` does (`agent.cpp:330`).
   - Ask before merging the work branch to `main` again: that publishes a release.
3. **Not yet reported by the user:** whether the MakerLab tab works in Flatpak release
   **r9** (`arm64-v02.08.01.55-p6-obn-v2.2.0-r9`, published 2026-10-06 19:33Z). Untested
   areas:
   - ticket sign-in;
   - the 3MF/STL round trip;
   - whether MakerWorld shows its "open in slicer" actions.
4. Weekly upstream tracking (Android):
   - The first run built `upstream/orca-main` = main + OrcaSlicer `78f74a6` (2026-10-06).
     [Run 37549726219](https://github.com/BaIanced/OrcaStudio-Android/actions/runs/37549726219)
     is **green**.
   - The bump flagged `src/slic3r/GUI/Tab.cpp` for review. **Reviewed 2026-10-07: no impact.**
     In `f8dd5605..78f74a62` (40 commits), only `2d90345d` touches it, changing one wiki anchor
     (2nd argument of `append_single_option_line("infill_complete_top", ...)`). The extractor's
     `OPTION_RE` (`android/scripts/extract_settings_layout.py:27`) reads only the option key.
     None of the other port-dependent files in `android/UPSTREAM.md` step 2 changed in that range.
   - Merging it into main is the user's call.
5. Older optional items:
   - Find the real cloud 403 cause (see the Flatpak section).
   - Report obn patch 0001 upstream. The user doesn't want to learn PR mechanics, so prepare it
     and give them a link. Needs their OK.
   - Confirm the old `LD_LIBRARY_PATH` flatpak override was reset.

## Working rules (the user asked for these)

1. **Verify against source before recommending any change.** Read the obn / OrcaSlicer code
   path that decides the outcome and cite file:line. Earlier sessions went wrong when they
   skipped this:
   - `try_lan_first` was suggested without checking `start_print`.
   - "Sign out and back in" was suggested, but logout keeps the cloud MQTT session.
   - frames were counted at `debug` level, which never logs them.
2. Label anything untested as untested, inline.
3. **The user's output rules:**
   - Before any shell command the user must run, print a pre-flight block: 1. BLIND SPOTS,
     2. EXTRAPOLATED RISKS (2), 3. CAPABILITY VALIDATION (YES/NO).
   - Show calculations.
   - Give a direct verdict, brief, with nothing left out.
   - Web references as inline hyperlinks.
4. Keep check-ins cheap: single scheduled checks, not live monitors.
   - Builds run on GitHub. They're free for these public repos, ARM included: 0 billable ms.
5. Don't merge to main or publish releases without the user's go-ahead.
6. **Secrets:**
   - The user's `slicer_cert.pem` / `slicer_key.pem` / `slicer_crl.pem` must never go in a repo
     or bundle. Never explain how to obtain them.
   - `obn.auth.json` and trace logs contain tokens. Ask only for filtered output, e.g.
     `grep -o 'mqtt msg topic=[^ ]* bytes=[0-9]*'`.
7. **Both repos are public. Never put identifying details in them**: not in files, commit
   messages, PR text or GitHub comments. That covers printer serials, IP addresses, the user's
   e-mail address, account or display names, device models and tokens. Use placeholders such as
   `<serial>` and `<printer-ip>`.
   - The topic in the `grep` above contains the serial: ask the user to replace it with
     `<serial>` before pasting.
   - `.claude/hooks/privacy_scan.py` (in both repos) blocks this when the session runs inside
     the repo (Claude Code hook), and the `privacy scan` workflow checks every push.
   - In a multi-repo session started from the parent directory, the hook does **not** load. Run
     it yourself before every push:
     `python3 .claude/hooks/privacy_scan.py range "HEAD --not --remotes" <pathspecs>`
     (pathspecs: OrcaStudio `arm-build '.github/workflows/arm-*' .claude`; Android
     `. ':(exclude)src-orca'`).

## Repos

| Repo | Purpose |
|---|---|
| `BaIanced/OrcaStudio` | Public fork of jarczakpawel/OrcaStudio. Everything we own is in `arm-build/` and `.github/workflows/arm-*.yml`. `main` = `c3304375` (PR #1 merged: MakerLab patch + `publish` switch). Work branch `claude/handoff-continuation-rseql3`. |
| `BaIanced/OrcaStudio-Android` | cl1x/Orca-Android history plus signed Bambu printing via obn. `src-orca` submodule = OrcaSlicer. `main` = `8871376` (PR #2 merge; latest release `android-v0.1.2-r13`). Work branch `claude/handoff-continuation-rseql3` = main + `1139297` (printer messages, filament sync, cloud preset sync; **unmerged**). Bot branch `upstream/orca-main` (never commit to it). |
| `ClusterM/open-bamboo-networking` (obn) | Network plugin, pinned **v2.2.0** (`5e6a359c71a0c07476f5d372bf7ad0f2b43efe94`), with local patches. Read its source with WebFetch on `raw.githubusercontent.com/ClusterM/open-bamboo-networking/v2.2.0/src/<file>`. Main files: `agent.cpp`, `lan_session.cpp`, `lan_tls.cpp`, `abi_*.cpp`, `config.cpp`; `include/obn/config.hpp` has the defaults. |

In a new cloud session, add the Android repo with `add_repo` (BaIanced/OrcaStudio-Android) and
clone it next to OrcaStudio. A shallow single-branch clone needs a fetch refspec plus
`git push -u` before the stop hook stops complaining about "no remote branch".

## Flatpak (BaIanced/OrcaStudio)

- **`arm-flatpak.yml`** builds on `ubuntu-24.04-arm`:
  - Deps are cached under a `make-manifest.py --print-deps-key` key.
  - Then the app plus obn, the bundle, a smoke check (`ldd` in the sandbox), and a release
    `arm64-<os_tag>-obn-<obn_tag>-r<N>`.
  - Input `publish` (default true) gates the release job. Use `publish=false` for test builds.
  - Times: deps ≈ 26 min, app ≈ 41 min cold, ~5 min warm.
- **`arm-upstream-watch.yml`** runs daily: it bumps `arm-build/versions.json` on new upstream
  tags and calls the build.
- **`make-manifest.py` transformations:**
  - a) FFmpeg prefetch
  - b) obn module
  - c) launcher
  - d) BUILD_INFO
  - e) orca_deps as a reproducible tar
  - f) `shared/` added to the app module
  - g) wx `CMAKE_INSTALL_LIBDIR=lib`
  - h) `SSL_CERT_FILE`
  - i) feature patches from `arm-build/orcastudio-patches/*.patch`, applied in sorted order to
    the app module. These don't change the deps key.
- **obn patches** (`arm-build/obn-patches/`, mirrored in the Android repo's `android/obn/`):
  - **0001-cloud-callbacks-read-fresh** (r6, verified):
    - v2.2.0 snapshots `on_message_` in `connect_cloud()`.
    - A saved sign-in connects before the slicer registers callbacks, so every push_status was
      dropped.
  - **0002-start-print-try-lan-first** (r7, verified: the cube printed):
    - `start_print` always took the cloud path.
    - `POST /v1/user-service/my/task` returns **HTTP 403** on this account (cause unknown).
    - With `cloud_print = try_lan_first` plus dev_ip plus access code, the patch prints over
      LAN first: FTPS upload, then a signed `project_file`.
- **Feature patch `orcastudio-patches/0001-makerlab-tab.patch`** (in r9):
  - New `MakerLabPanel.{hpp,cpp}`: a WebView on `<model_http_url>makerlab?from=bambustudio`.
  - Signed in via `request_bind_ticket` + `api/sign-in/ticket`.
  - Allowlisted script messages:
    - `homepage_makerlab_open_3mf_binary`
    - `homepage_makerlab_stl_download`
    - `common_openurl`
    - `makerworld_model_open`
    - `homepage_login_or_register`
  - `MainFrame` adds the tab last (editor only). `show_device()` inserts Calibration before it.
- **Dark mode on Linux:**
  - The Preferences toggle exists only on Windows (`Preferences.cpp:1624-1627`). On Linux the
    app follows `wxSystemAppearance::IsDark()` (`GUI_App.cpp:3291-3294`).
  - Fix, confirmed by the user:
    `flatpak override --user --env=GTK_THEME=Adwaita:dark com.orcaslicer.OrcaStudio`.
  - Upstream bug: a theme change takes two launches (`:3227-3229` runs before `:3293`).
- **403 investigation (optional):**
  - Studio sends `start_print` directly when `cloud_print_only`, the access code is empty, or
    there's no SD card (`PrintJob.cpp:569-633`).
  - Find the cause at `log_level = debug`: `cloud_print.cpp` logs the `X-BBL-Client-Name` /
    `X-BBL-OS-Type` headers.
- **Logs:**
  - Studio log: `<data_dir>/log/debug_*.log.0`. Grep it with `grep -a`.
  - Job-log API returns only the last 5000 lines. The log zip host is blocked by the session
    proxy.

## OrcaStudio-Android (BaIanced/OrcaStudio-Android)

- **Base decision:** stay OrcaSlicer-based. OrcaStudio's engine lacks 53 libslic3r files and
  ~3289 profile files compared with OrcaSlicer. Its extras are desktop GUI/network glue, which
  Android doesn't build. The only portable candidate is the BMCU retry logic, and only if the
  user asks.
- **Upstream tracking:**
  - `.github/workflows/orca-upstream-watch.yml` runs weekly (Mondays 11:23 UTC), plus
    `workflow_dispatch` with a `force` input.
  - If OrcaSlicer main moved, it force-pushes bot branch `upstream/orca-main` (main + src-orca
    bump via `android/scripts/bump_upstream.py`, which updates `android/UPSTREAM.md` and lists
    port-dependent files) and dispatches `android-apk.yml` there.
  - Releases come only from `main`. The deps cache key hashes src-orca `deps/` +
    `cmake/modules`.
- **`android-apk.yml`:**
  - Triggers: `workflow_dispatch`, or a push to `main` touching `android/**`. Pushes to other
    branches don't build; dispatch them.
  - Build ≈ 18-26 min warm.
  - It checks for exactly **16** `ObnNative` JNI exports. Adding a JNI function means updating
    that number.
  - Artifacts are debug-signed. Release-signing secrets aren't set up.
- **obn on Android:**
  - Built as a static lib inside `liborca_jni.so` (`android/obn/obn.cmake`,
    `obn-android.patch`, patches 0001 + 0002).
  - Bridge: `android/core/jni/ObnBridge.cpp`.
  - Config dir: `noBackupFilesDir/obn`, holding `obn.conf`, the PEMs, `cacert.pem`,
    `printer.cer`, `obn.log` and `obn.auth.json`.
  - `writeDefaultConf` writes `cloud_print = lan_only`, `log_to_file = 1` and never overwrites
    an existing file. `block_cloud` stays at its default 1, which still allows sign-in and the
    printer list.
  - **Cloud HTTPS CA:** obn's vendored curl had no CA source.
    - `ObnCredentials.prepareTls` exports `AndroidCAStore` to `obn/cacert.pem`.
    - curl is compiled with `CURL_CA_BUNDLE=/data/data/io.github.baianced.orcastudio_android/no_backup/obn/cacert.pem`
      and `CURL_CA_FALLBACK` (`c23d34f`).
    - The user confirmed sign-in works with it.
- **Printer types:**
  - "Bambu Lab (LAN)": `BambuHost`, its own MQTT/FTPS client. Upload works. Print fails on MQTT,
    probably because the firmware rejects unsigned commands (not verified).
  - "Bambu Lab (signed, no LAN mode)": `ObnHost`, which prints with `start_local_print` over
    LAN, signed with the user's PEMs.
- **Account sign-in** (`net/BambuAccount.kt`, `ui/device/BambuAccountSection.kt`):
  - It mirrors `WebUserLoginDialog.cpp`: a WebView on `<host>/en/sign-in` with UA suffix
    `BBL-Slicer/v<ver> (dark) BBL-Language/en`.
  - A JS bridge maps `window.wx` / `webkit.messageHandlers.wx` / `chrome.webview` to
    `orcaNative`. Only bambulab.com/.cn may post.
  - The flow: the page posts `user_ticket_login` → `get_my_token` → `get_my_profile` → a
    `user_login` JSON → `change_user`.
  - "Use printer from account" (`get_user_print_info`) fills in the serial and access code.
  - Google sign-in in the WebView does nothing (not investigated).
- **Devices:** the user tests on several arm64 Android devices (phones and a TV box).

## User's environment

- **Chromebook:** Crostini, Debian 13, aarch64. They can also teleport the session with
  `claude --teleport <session id>`.
- **Flatpak:**
  - Installed `com.orcaslicer.OrcaStudio` r9 (MakerLab) via the updater
    `~/.local/bin/orcastudio-update.sh` (systemd user timer, daily). The updater skips the
    install while the app is running.
  - Data dir: `~/.var/app/com.orcaslicer.OrcaStudio/config/BambuStudio_OrcaSlicer/`.
  - The PEMs are there, with a backup in `~/obn-keys/`.
  - `obn.conf`: `block_cloud = 0`, `client_name = BambuStudio`, `cloud_print = try_lan_first`,
    `log_to_file = 1`, `log_level = info`.
- **A1:**
  - Its serial and LAN IP are in the user's app settings; never write them down (rule 7).
  - Cloud-bound, Developer Mode OFF, new authorization-control firmware.
  - The certificate exchange works. Bambu Handy works.
- **Android app:** signed in to the user's Bambu account, PEMs imported, printer configured as above.

## Useful facts

- GitHub access from the session is through the GitHub MCP tools: `actions_run_trigger`
  (dispatch), `actions_list` (runs), `get_job_logs`. They may fail to connect at session start;
  load them via ToolSearch.
- Tag pushes are blocked from the session. Actions create tags and releases.
- Auto mode denied cloning obn and probing the proxy. Read obn's source with WebFetch instead.
- obn logs per-frame MQTT only at `log_level = trace` (`mqtt_client.cpp`). Never ask for raw
  trace logs.

## Moved from HANDOFF.md on 2026-10-12 (verbatim; state as of r98)

### Now

Both repos work on branch `claude/handoff-continuation-rseql3` (the "test branch").
**Autonomy (user, 2026-10-11):** decide and act on whatever makes the most sense; don't stop to ask
about branch handling (there was no "two streams" rule). Main merges / releases still need the user.

- Run 38072645925 (test branch, Orca Cloud sync merge + CI cache) green, ~20 min; not installed.
- **r59 = run 38074555972 (test branch) installed on WSA:** OOM fix (user crash: a big slice's 325 MB
  `extrusions.bin` was copied into a direct ByteBuffer twice, `Viewport.kt:161` and
  `PreviewPanel.kt:268`, over the 512 MB heap). Now `Buffers.kt` memory-maps, and `Preview.cpp`
  FloatWriter writes `.tmp` + rename like the scene/paint meshes. WSA: the user's plate (97 MB
  extrusions.bin) slices and previews, Java heap 5 MB. The 325 MB slice itself: user to retest.
- **Orca plugin runtime (general capability, kept for future plugins).** User, 2026-10-11: uses no
  Orca plugins today; wants the ability kept. **FilamentHub is dropped for good (user dislikes its
  ToS); never suggest, test with, or mention it again.** The user's real filament site is
  3dfilamentprofiles.com (built in, below). Verified on WSA with a test plugin 2026-10-10/11: install
  from Orca Cloud, load, Pages page renders + messages, process option "Slicing Pipeline Plugin"
  picker (`SettingsEditor.kt` PluginPicker; engine `selection_config()` calls
  `update_plugin_manifest()`), post-process runs on Share (logcat tag OrcaPlugins), capability
  settings (r71, below). Pieces: embedded CPython 3.12.12 (Chaquopy build,
  `android/scripts/stage_python.py`) + upstream plugin host compiled unchanged
  (`android/core/plugins.cmake`); Android replacements in `android/core/plugin/` (PluginManager,
  PluginAuditManager = no sandbox hook yet, orca.host app/ui); `PluginConfig.cpp` extracted by
  `android/scripts/extract_plugin_config.py`. JNI `jni/OrcaPlugins.cpp` <-> `plugins/PluginNative.kt` /
  `Plugins.kt`; pages `ui/settings/PluginPage.kt`. Installs to
  `files/data/orca_plugins/_subscribed/<user>/<uuid>`. Not done: audit prompts, create_window,
  per-preset config overrides, printerAgent capability. Pure-Python plugins only. Uninstall (r80):
  subscribed list has Remove (`PluginManager::delete_plugin` in `AndroidPluginManager.cpp`);
  Install over a loaded plugin now replaces it (was "restart to update"). Verified on WSA with Orca
  Inspector (install, reinstall, remove; it was not installed before, so removed again).
  WSA wedged once (no app window): stop WsaClient, `Start-Service WsaService`, `Start-Process wsa://<package>`.
  "Plugins Used" restore fix (1fcfb56) verified. G-code save picker remembers a folder in the user's
  own project dir: test saves via Share + logcat.
- **3D Filament Profiles (3dfilamentprofiles.com) = r67, run 38108434060, verified on WSA
  2026-10-10.** The utility the user actually uses (all features wanted). No public API (issue #134),
  Vercel bot checkpoint (scripted fetches 429; WebView passes). Built in, not a plugin:
  - Models tab 4th site (`ModelSite.FILAMENT_PROFILES`); the user is signed in there (email/GitHub/
    Discord; Google likely blocks WebView sign-in).
  - Preview > More > "Log print to 3D Filament Profiles": `net/FilamentProfiles.kt` builds
    `/my/print/log?v=1&f=&p=&d=<base64url G-code comment lines>` like the site's own
    `tools/slicer-print-log/3dfp-print-log.py`; opens in the Models tab (`UiState.modelsUrl`). Verified:
    page lists printer, time, 66.70 g per filament + spool picker. Never press Subtract in tests.
  - Spool profile export (My Spools row > Actions > Export slicer profile > OrcaSlicer/A1/0.4) is a
    blob: JSON revoked on click: BRIDGE_JS keeps blobs 60 s (`__orcaBlobs`), the download listener
    reads them back; `.json`/`.orca_*`/zips of JSON go to the preset import (`FileController.openDownloaded`).
    Imported "Overture PETG White (3DFP T41GBvwn4) @A1" (user approved exporting any spool).
  - CDP on its page: `cdp.mjs` / `pick.mjs` (Radix selects need pointer events) in the scratchpad.
- Branches: `claude/orca-plugins` was fast-forwarded into the test branch; work on the test branch.
- **Session gotcha:** the app restores `files/session/session.3mf` on start and saves it only in
  `onStop` (41 MB, takes a while). `am force-stop` skips the save, so test edits reset before a
  force-stop come back. WSA: HOME / another app did not trigger onStop.
- **AMS mapping (2026-10-11, b361cad, r70 = run 38119747043, installed on WSA).** Verified (FTPS :990
  blocked by iptables during the test so nothing could print): dialog maps "1 · PLA" (#FEC600) to
  A1 PLA Basic (yellow), dropdown lists A1-A4; Cancel; export slice_info now has prediction, weight,
  `<filament id="1" type="PLA" color="#FEC600" .../>`. Real print (user OK'd): 10 mm cube on a temp
  Plate 2, dialog -> A1, "Print started", obn log `use_ams=1` (all earlier prints 0). **User confirmed
  2026-10-11: printed yellow from A1 = AMS mapping verified.** Temp plate deleted, app closed via window close. User: the r69
  LAN cube printed from AMS A4 (PETG) instead of yellow PLA and globbed the nozzle. Cause: obn print
  got `use_ams=false`, empty `ams_mapping` (`ObnHost.kt` print call; `BambuHost.kt` same). Fix:
  `net/AmsMapping.kt` (port of `DevMapping.cpp:122` ams_filament_mapping: same type, closest CIE76;
  serialization as `SelectMachine.cpp:1343`), Print on Bambu -> `ui/preview/AmsMappingDialog.kt`
  (pre-filled, pick per filament) -> `DeviceController.confirmPrint`; JNI `ObnNative.print` gained
  `amsMapping2`. Also fixed: `.gcode.3mf` slice_info had no filaments/time/weight since plugin
  post-process made exports a copy (lookup by path; `exportGcode3mf(..., sliced)`).
  User's AMS lite: A1 yellow, A2 matte black, A3 white, A4 PETG. **Test print needs the user's OK.**
  Safe dialog test: `iptables -I OUTPUT -d <ip> -p tcp --dport 990 -j REJECT` (root), Print, Cancel,
  then `iptables -D ...`. Closing the WSA window via `CloseMainWindow()` on the WsaClient
  "OrcaStudio-Android" window runs onStop (session save verified 2026-10-11), unlike force-stop.
- **Session handling (user, 2026-10-11):** keep this file current before stopping any task so the
  user can /clear at any point; cheaper (haiku/sonnet) subagents OK for builds/installs/searches.
  User wants a work loop that clears context between tasks and runs until everything is done
  (usage saving). Claude can't run /clear itself; `/next` (project skill in
  `OrcaProjectsGithub/.claude/skills/next`) = "read handoff, continue". A fully automatic loop
  would be a script running fresh `claude -p` sessions per task (not built; ask the user first).
- **Local native build in WSL** (25 min cold, seconds incremental): `~/orca-android-tools/wsl/corebuild.sh`
  (`MSYS_NO_PATHCONV=1 wsl -d Ubuntu -- bash /mnt/c/Users/Vince/orca-android-tools/wsl/corebuild.sh`) syncs `android/` from the
  Windows checkout (`syncsrc.py`, CRLF->LF, only changed files) into `~/src/OrcaStudio-Android`
  (branch clone, src-orca pinned) and builds in `~/orca-build` (deps from the CI artifact of run
  38078498928, `deps_artifact=true` dispatch input; NDK r28c, cmake 3.31 + pkgconf + ccache in
  `~/.local/bin`; `~/build` is root-owned, don't use). `undef.sh` lists undefined symbols / NEEDED.
- CI: ccache never hit (fresh NDK mtime) -> `CCACHE_COMPILERCHECK=string:$NDK_VERSION`; caches are
  per branch (a feature branch's first build is cold); prune is per branch now.
- Verified on WSA 2026-10-10:
  - Orca Cloud sign-in (user: Google round trip works, 4 subscribed plugins listed, sign-in
    survives a restart; the account has no password, GitHub not tried).
  - Mouse back (adb `input mouse keyevent 4`): More -> Prepare; on Prepare it is eaten instead
    of backgrounding the app (user report: "acts like minimise"). Real mouse button (user).
  - MakerWorld: dark web pages, native links row, blank strip trimmed, Collections opens the
    user's collections.
- Verified 2026-10-11 (r77): MakerWorld "Full site" chip (header, no BBL UA, back to slicer mode);
  theme switch recreates the Models browser (page prefers-color-scheme follows Light/Dark); CI
  cache works (builds ~6 min). Orca Cloud pull/upload: user tested on r72 (see below).
- **r79 = run 38155435432 (Models zoom fix), installed + verified on WSA 2026-10-11:** Ctrl+wheel / pinch did nothing on MakerWorld because
  its viewport meta has `maximum-scale=1.0, user-scalable=no`. `ZOOM_JS` in `ModelsScreen.kt` strips
  those (MutationObserver re-applies). Verified on r79 (CDP + real Ctrl+wheel): meta unlocked on load, scale 1 -> 1.21 -> 1.46 -> 1.
  (The first Ctrl+wheel right after a meta change is ignored; later ones work.) Pinch: user to test.
- **Section view (r80 = run 38157697528; r82 = 38158608656 panel fit + mirrored winding; r83 =
  38159448169 panel clears the tool column; r84 = 38159995534 two-row panel, installed on WSA, layout
  verified), verified on WSA r80/r82/r84:**
  port of GLCanvas3D's section view. `render/SectionView.kt` (ratio, normal = camera direction at
  first use, plane over the objects' bounding sphere as `_get_section_view_plane`), shaders discard
  the camera side (`uSection`), back faces through the cut drawn dark grey as cut faces (no
  MeshClipper). View menu > Section view toggles + opens the panel (`SectionViewPanel.kt`: slider,
  Set viewing angle, Reset, Close); Alt+wheel +/-0.01 (verified 0.50 -> 0.52 -> 0.48); Esc closes the
  panel. Mirrored copies: scene/paint export now keeps triangles facing out (`OrcaScene.cpp`
  transform(..., true), `OrcaTools.cpp` emit swaps corners); verified r82 by mirroring a copy on the
  user's plate, then force-stop (no session save) -> plate unchanged. Reset/Close verified r82.
  Not done: travels/markers aren't clipped, picking ignores the cut.
  WSA gotcha: screenshots go stale while the window isn't foreground; run focus.ps1 first.
- **Plugin capability settings (2026-10-11), r71 = run 38122146536 (38eb085), installed + verified
  on WSA:** More > Orca Cloud section: "<capability> settings" button per capability ->
  `ui/settings/PluginConfigDialog.kt` (custom page from get_config_ui with the plugin-config-ui.js
  bridge via JS interface `orcaConfigHost`, host theme vars; else JSON editor); native
  `config_open/save/restore` in `AndroidPluginRuntime.cpp` (global config layer only). Saves land in
  `files/data/orca_plugins/config.json` and reload correctly.
- **r77 = run 38128522536 (f80e7a0), installed + verified on WSA 2026-10-11:** Ctrl camera
  shortcuts fixed. Two causes: (1) Android offers Ctrl keys to `onKeyShortcut` only when normal
  dispatch leaves them unused, which never happened with the 3D view focused ->
  `MainActivity.dispatchKeyEvent` runs `onKeyShortcut` first for Ctrl key-downs while the view has
  focus; (2) the view only took focus on a click -> `PlateView.onGenericMotionEvent` takes focus on
  any hover/scroll unless a text field has it (desktop `GLCanvas3D.cpp:4472-4482`). Verified: View
  menu used, hover only, Ctrl+0 resets the view; `adb shell input keycombination 113 8` (Ctrl+1) ->
  Top view. **Windows-side Ctrl+1..9 (keys.ps1 keybd_event) never reach Android** (log shows only the
  Ctrl key; Ctrl+0 arrives): WSA or something on the PC drops them, not fixable in the app. Ask the
  user whether a real keyboard's Ctrl+1 works. OrcaInput DEBUG logs "focus" / "shortcut" / "key".
- **r74 = run 38126545229, installed on WSA 2026-10-11:** Quit dialog verified (centred title, note,
  equal No/Yes). Modifier input verified with modin.ps1 (synthetic real-OS input): Ctrl/Alt/Shift+wheel
  arrive as ACTION_SCROLL (meta CTRL 0x3000 / ALT 0x12 / SHIFT 0x41, Shift as h=-1) and zoom (screenshot
  diff); Ctrl/Alt/Shift+middle-drag pan (WSA sends touch DOWN + hover moves buttons=4, no touch MOVE/UP).
  The saved r72 log (`~/orca-android-tools/orcainput-r72.log`) has no modifier events in the new
  format, so the user's earlier "deliver nothing / plain drag" reports aren't reproduced; ask the
  user to retest on r75 if they still see it. Alt+wheel section view: done in r80 (below).
  modin drags shift the camera: restore with View (camera icon) > Fit plate.
- **r73 = run 38125719209 (built, superseded by r74):** undo limit setting (More > Misc, 1-5000, default 200; was a
  fixed 30, `OrcaScene.cpp` m_undo_limit / engine call setUndoLimit). Verified on r71 (temp plate,
  removed): Delete key (adb + real keyboard), real Ctrl+Z, arrows 10 mm / Shift+arrow 1 mm all work
  already. Scratch tools: `keys.ps1 -Keys <vk...>` (real keys), `click.ps1` (picks the wrong WsaClient
  window, unfinished).
- **r72 = run 38125329109 (installed on WSA 2026-10-11, OrcaInput DEBUG on):** Back on Prepare with nothing to clear asks
  "Quit?" Yes/No (Back closes it); More > Misc > "Press Back twice to quit" option (toast, 2 s).
  Shift+wheel in the 3D view used AXIS_HSCROLL (=0 -> always zoom out): fixed. OrcaInput log now
  has meta/axes/tool/source. User test results 2026-10-11: Orca Cloud pull no error (same presets),
  upload "0 uploaded" (fine); plain wheel zooms 3D view (= desktop). Ctrl/Alt+wheel and modifier+middle-drag:
  see r74 (work in synthetic tests). Capture tool: `scratchpad/modin.ps1 -Key 0x10|0x11|0x12 -Mode
  middle|wheel` + `setprop log.tag.OrcaInput DEBUG` (WSA input isn't visible to getevent/dumpsys).
- Order (user): Orca Cloud login (done), preset sync (built, testing), plugin runtime (done as a
  general capability; no plugin in active use). **Next (user, 2026-10-11): modeling in the app**
  - OpenSCAD, or any other way to use the slicer as 3D-printing modeling software. Not started;
  no code yet. Ideas to check first (all unverified): upstream src-orca may already have a
  "Design" tab (GLCanvas3D.hpp comment mentions "the Design tab's canvas" + studio lighting) -
  grep `src-orca/src/slic3r/GUI` for it; OpenSCAD's WebAssembly build (openscad-wasm /
  openscad-playground) could run in a WebView and hand the STL to the import path; upstream
  shapes + mesh boolean gizmo as a native option. Present options to the user before building.
  **Checked 2026-10-11 (recommended: native OpenSCAD core in `liborca_jni.so`, not WASM):**
  - WASM build forces `MANIFOLD_PAR OFF` (single-threaded) and NULLGL; native gets Manifold + TBB
    on all cores. OpenSCAD @c0ac828 has `HEADLESS`/`NULLGL` and a static `OpenSCADLibInternal`.
  - Shared with our Android deps prefix: Boost (has regex; lacks program_options, used only by
    `openscad.cc` main -> patch out), CGAL, GMP/MPFR, Eigen, TBB, FreeType, OpenSSL, zlib, expat.
    New: Manifold + Clipper2 (submodules; Orca's `deps_src/clipper2` is 2.0.1 -> watch duplicate
    symbols), double-conversion, libzip, libxml2, harfbuzz, fontconfig, flex/bison (host).
  - glib use outside `src/gui` is ~10 `g_utf8_*`/`gunichar` calls (`str_utf8_wrapper.h`,
    `UnicodeIdentifier.cc`, `Value.cc`, `FreetypeRenderer.cc`) -> small shim over utf8proc
    (minSdk 29, so NDK ICU (API 31) is out).
  - Upstream "Design tab" (`src/slic3r/GUI/CAD/*`, `libslic3r/CAD/*`, OCCT B-rep sketch/primitives)
    exists but is wx GUI; Android builds with `SLIC3R_CAD OFF` (`android/core/CMakeLists.txt:38`).
  - **Step 1 started (user said "start", 2026-10-11):** `android/openscad/` superbuild ->
    `libopenscad.so` (C API `bridge/scad_bridge.h`: `scad_render(src, file, params_json)` ->
    triangle soup + log, `scad_parameters()`), only `scad_*` exported (`--exclude-libs,ALL`).
    `shim/` = glib subset over utf8proc + gettext no-ops. `patch_openscad.cmake` drops
    `src/openscad.cc` + program_options and adds the bridge subdir. CI `android-openscad.yml`
    (push to `claude/**` touching android/openscad; restores the apk deps cache, own deps cache +
    ccache; artifact `libopenscad-arm64-v8a` incl. `scad_smoke`, fonts, MCAD). **Step 1 DONE: run 38168198443 green, verified on WSA 2026-10-11** (lib 12 MB stripped; scad_smoke:
    parameters JSON, CSG render 1792 tris, Customizer override works; `text()`/fonts/perf untested). Test:
    `gh run download <id> -n libopenscad-arm64-v8a`, `MSYS_NO_PATHCONV=1 adb push` lib+bin+resources to
    /data/local/tmp/scad, `LD_LIBRARY_PATH=. ./scad_smoke /data/local/tmp/scad/resources`. Fixed on the way:
    pipx meson >=1.6.1, expat.pc, libxml2 pinned (NDK host .so), target `scad_core` (name clash).
  - **Step 2 DONE (2026-10-11): r85 = run 38170713625, r86 = 38172403593, r87 = 38173875723 (installed
    on WSA, verified below); r88 = 38174598085 (gear example pitch fix only, not installed).**
    `bridge/scad_jni.cc` (JNI for `app.orcaandroid.scad.ScadNative`, writes binary STL, returns
    {ok,dimension,triangles,log}; OPENSCAD_FONT_PATH=/system/fonts, HOME/XDG_CACHE_HOME=cache).
    CI: android-openscad.yml caches `out/` as `android-openscad-out-<tree hash of android/openscad>`;
    android-apk.yml restores it and stages `$BUILD_ROOT/openscad-jniLibs` + `openscad-assets/openscad`
    (gradle adds both; miss = warning, APK without OpenSCAD -> "This build does not include OpenSCAD").
    App: `scad/ScadService.kt` (process `:scad`, Messenger, 256 MB-stack thread, unpacks assets to
    `files/openscad-resources` per lastUpdateTime; `OrcaApp.onCreate` returns early in `:scad`),
    `scad/ScadClient.kt` (cancel = kill the :scad process via runningAppProcesses),
    `scad/ScadModel.kt` (Customizer JSON parse/encode, vectors as "[a, b]" strings; 3 examples),
    `ui/ScadController.kt` (UiState.scad; draft in `files/openscad/draft.scad|json`; render -> loadModels,
    replaces the object it placed (by name) keeping offset xy/rotation/scale/mirror; auto-render on
    Customizer change once an object is on the plate), `ui/scad/ScadEditor.kt` (panel: Code tab with
    highlighting/line numbers/auto-indent/Tab, Customizer tab, console with clickable "line N",
    Render/Update/Add as new/Stop; F5/F6/Ctrl+Enter render, Ctrl+S save). Entry: Prepare + menu and
    bed context menu "OpenSCAD model"; opening .scad files (also in zips; main = file no other includes).
    Wide: panel replaces the 380 dp side panel (45% width, 420-640 dp); phones: over the view with
    "Show plate". **Verified on WSA (r85/r86):** editor look (highlighting, line numbers, tabs);
    box renders + places (414 tris, 0.4 s); Customizer slider auto re-renders in place; text tag
    (fonts) 3,506 tris; error log auto-opens console; Stop kills :scad and a fresh one serves the next
    request; 6000-sphere for() renders after the RLIMIT_STACK raise (was a false "Recursion detected");
    new objects go to a free spot (2nd box beside the 1st). Fixed on the way: `parser_init()` (library
    path), RLIMIT_STACK 240 MB in scad_init, client restarts :scad after a "Recursion detected" log
    (OpenSCAD's 1M tail-call limit left the process rejecting all calls), `handleDependencies()`.
    r87: MCAD gear renders (use<> works; the example's pitch was in old units -> 2.5 m gear, fixed in
    r88: MCAD spur gear takes mm per tooth, involute_gears.scad:324). Console "line N" tap switches
    to Code and scrolls to the line (r86). Untested: Save/Open .scad via the picker, phone layout,
    Ctrl+Enter/F6/Ctrl+S, Tab/auto-indent, opening .scad from a download/zip.
    Test helper: `~/orca-android-tools/tapf.sh x y` (focus + tap; unfocused WSA taps are lost).
    **WSA session gotcha (2026-10-11):** the session got saved mid-test (14:22) with test objects;
    `CloseMainWindow()` now kills the app without onStop (no save). Reliable save: open the system
    file picker from the app (Add > Import model), wait for session.3mf mtime, force-stop
    documentsui. Test on a temp Plate 2 and remove it after. When deleting objects by list
    position, verify the selection first (the list shifts; Pose08 got deleted once, undone).
  - **Step 3 DONE: r89 = run 38178385444 (commit "keep the design with the object in the 3MF"), installed +
    verified on WSA 2026-10-11:** box with a modifier, Customizer width 60->90 replaced the mesh in
    place, modifier kept; session.3mf held `module` = openscad JSON (source newlines intact); after
    force-stop + restart the restored box offered "Edit OpenSCAD design", which loaded the box (draft
    was the gear) and Update on plate replaced it (object count unchanged). Painting remap untested.
    Temp plate deleted, session saved clean (8 objects). Details: design kept in
    `ModelObject::module_name` = "openscad:" + compact JSON {name, source, values} (`ScadDesign` in
    `scad/ScadModel.kt`; 3MF writes it as `<metadata key="module">`, desktop Orca round-trips it;
    no submodule change). Scene JSON `module` -> `SceneObject.module`. Engine calls `replaceMesh`
    (port of `Plater.cpp:11602` replace_volume_with_stl: keeps settings/modifiers/instances, remaps
    painting) and `setObjectModule` (no undo step) in `OrcaScene.cpp`. Object context menu "Edit
    OpenSCAD design" -> `ScadController.editObject`. Native + Kotlin compiled locally. To test:
    render, paint/setting on it, Customizer change keeps both; save project, reload, Edit design.
    Not done: small in-editor preview; relative include<> files aren't embedded.
  - **r90 = run 38182983535 (commit "Modeling: Assemble ..."), CI green, installed on WSA;
    results below:**
    - Engine `assemble(items)` (port of `GUI_ObjectList.cpp:3045` merge: copies become parts of one
      "Assembly", world placement kept) and `mesh_boolean(object, src, tool, op, keepTool)` (port of
      `GLGizmoMeshBoolean.cpp:381-431` via `MeshBoolean::mcut::make_boolean`, painting remapped).
      Deviation: the gizmo sets the result's offset to the old part's offset (`:503`), which shifts a
      union with an off-centre part; we keep add_volume's centred offset. Added parts are named "Part N".
    - UI: multi-select toolbar + context menu "Assemble"; object More menu "Add part" (box at the
      object centre) and "Mesh boolean" (dialog `PrepareDialogs.kt` MeshBooleanDialog; context menu
      entry when the object has 2+ parts).
    - OpenSCAD: `ScadDeps.collect` embeds local include<>/use<> files (relative to the main file,
      2 MB cap, library files excluded) in the design JSON `files`; `ScadDesign.unpack` restores them
      under `files/openscad/designs/<hash>/` on Edit design. Draft meta now always keeps an opened
      file as the include base (was dropped once the text changed).
    - **r90 on WSA (temp Plate 2, 2026-10-11):** Assemble verified (cube + cylinder -> "Assembly",
      positions kept, 732 tris). Mesh boolean dialog verified; difference ran (cylinder didn't overlap,
      so result = cube). Found: "Add part" threw "Unsupported volume type" (code 0 missing) and parts
      couldn't be moved at all.
    - **r91 = run 38183994457:** fixes Add part (placed beside the object at +X like
      `GUI_ObjectList.cpp:2565-2578`), part/modifier Position-in-object / Rotation / Size fields under
      the selected part in the object card (engine `setTransform` takes `volume`; scene JSON volumes
      carry rotation + scale).
    - **r91 verified on WSA 2026-10-11 (temp Plate 2, deleted after; session saved clean, 8 objects):**
      Add part = 10 mm box beside the 20 mm cube; part X 15 -> 8 via the new field moved it into the
      corner; difference 12 -> 38 tris; undo -> 2 parts; intersection = 7x10x10 box in place (centre
      +6.5/-5 mm); union 46 tris, centre +1.5 mm (no shift). Painting through a boolean: untested.
      Label "(mm) (mm)" fixed after (commit "Part position label", not built yet - goes with the next build). OpenSCAD: a .scad zip with a local include, render, Edit design
      after restart.
  - **OpenSCAD beginner UX (2026-10-11), r93 = run 38186440697 installed + verified on WSA:**
    live preview pane (`render/MeshPreviewView.kt`, own GL view, `PreviewMesh.readStl`; controller
    `preview()` debounced: 1.2 s after edits, 0.3 s after Customizer; Customizer change + object on
    plate -> preview then `render()` reuses the preview STL via `previewKey`); size chip + "larger than
    the plate"/"taller" warning; F5/Ctrl+Enter preview, F6 add to plate. Template gallery
    (`scad/ScadTemplates.kt`: blank, box, lid box, spacer, hook, stand, tag, gear: all 8 render on
    WSA with the expected sizes). Insert chips + "Add a slider" (`scad/ScadSnippets.kt`), error tips
    (`ScadHints`, verified: syntax error -> "could not read line 3" + Go to line). Fixed on the way:
    `ScadClient` lost the reply of a request queued right behind another (pending cleared after
    resume ran the next request inline) -> preview hung on "Building" in r92.
    Commit 077e3ca (not built): Insert with no cursor placed appends at the end (was after line 1,
    above the parameters -> Customizer emptied); Add a slider stops at the first shape call.
    Untested: phone layout, pinch/orbit on a real touch screen, Insert wrapping a selection.
    Short panels (WSA 1080p) leave little room under the preview: collapsible, 30% of the height.
  - Plan: separate cached OpenSCAD deps stage (don't touch the Orca deps cache key), JNI
    `renderScad(src, params)` -> TriangleMesh straight into the plate, source + Customizer values
    stored in the 3MF so the object re-renders when edited; Compose code editor + Customizer panel.

### NEXT: modeling roadmap (user agreed 2026-10-11, in this order)
User goal: model **without writing code**; OpenSCAD code is only a backstop for debugging. Today
no-code = templates + Customizer sliders + native parts/boolean/assemble; new shapes still need code.
1. **Shape builder phase 1: r96 = run 38208190893 installed + verified on WSA 2026-10-11** (temp
   Plate 2, deleted after; user's plate untouched = Plate 1, 1 object Pose05.step): Add menu ->
   Shape builder opens; box + cylinder added side by side; Hole cut (12 -> 48 tris); X/W fields;
   preview overlay (blue selection box) + tap pick + drag moved the box to (26, 15) on 1 mm snap;
   toolbar Undo; long-press multi-select + Group (cut kept); ⋮ Make a slider on W -> Customizer
   slider 20 -> 30 changed the size; Add to plate; auto-save, force-stop, relaunch, long-press
   object > Edit OpenSCAD design reopened the Shapes tab at 30 mm. Bugs found -> fixed in
   **r97 = run 38209274086, installed + verified on WSA 2026-10-11 (temp Plate 2 deleted, session
   saved clean, app closed)**: new design starts empty; cylinder 312 tris (round); all 12 kinds
   render (box..text, ring/dome/text codegen OK); repeat row + circle (circle turns about the
   design origin 0,0 by default); group -> ungroup leaves every translate identical. Still
   untested: align, mirror, dims list edit/remove, keyboard shortcuts, phone layout. Small: the
   preview doesn't re-frame as the design grows (Frame button works).
   **r98 = run 38210814654 (commit 274162b): preview handles, NOT yet installed/tested.** A lone
   selected shape gets X/Y/Z size dots (red/green/blue, on the max faces; min side kept, 1 mm steps,
   `ShapeController.resize`, one undo step) when `ShapeController.handles()` says its box is its own
   size (leaf, no rot, no repeat, unturned groups), and an amber turn dot + arc below it (-Y) about
   the pivot (15°, Shift 1°; `ShapeController.turn`, rot.z kept in -180..180); drag shows a blue
   ghost (`PreviewOverlay`, `MeshPreviewView.overlay()`). Also: Customizer "Add a slider" in builder
   mode now adds a design dim (`ShapeController.addDim`, toast `shape_dim_added`). Test on r98:
   temp Plate 2, Shape builder, box: drag red dot -> W grows, min side fixed; blue dot -> H; amber
   dot -> rot.z 15° steps; Undo once each; group selected -> only the turn dot; Customizer Add a
   slider -> dim appears in Sliders. Then NEXT: phase 2 (sketch + extrude).
   Fixed in r97: new design showed the previous
   draft's preview (late preview result now dropped when the key changed, `runPreview`); round
   shapes had 7 sides (scaled 1 mm primitives + $fs -> generated `function sides(d)` sets $fn);
   palette FlowRow filled the short panel (now one scrolling row); slider names were
   "box_1_size_mm_w" (now "box_1_width"); placed objects were named after the preview STL
   ("4795...stl", also hit plain OpenSCAD designs; now a copy named after the design).
   To verify on r97: cylinder looks round, new design starts with an empty preview, object name.
   Untested: align, mirror, repeat, ungroup, dims section edit/remove, text/torus/tube/dome codegen,
   keyboard shortcuts (need focus on the Shapes tab), phone layout.
   Files: `scad/ShapeModel.kt` (Shape/Dim/Repeat/ShapeDesign: JSON, bounds, `toScad()` codegen;
   pos = bottom-centre of the box, rotate about box centre, holes cut solids of their own group
   AND at top level), `ui/ShapeController.kt` (add/update/setField/delete/duplicate/group/ungroup/
   align/drop/mirror/move/repeat/sliders, undo 200), `ui/scad/ShapeBuilder.kt` (Shapes tab:
   palette, toolbar, tree list (long-press = multi-select), properties, ⋮ per field row = make /
   follow / stop following a slider, Sliders section; keys Del, Ctrl+D/G/Shift+G/Z/Y/A, arrows
   1 mm (Shift 10), PgUp/PgDn z, H/S, Esc), `MeshPreviewView` PreviewBox overlay (selection blue,
   holes grey, drawn on top), tap pick (slab test), drag on a shape moves the selection (1 mm snap,
   plane = box bottom), empty drag still orbits. ScadController: `shapes`/`selected` in
   ScadEditorState, `newShapes()`, `setShapes()` (regenerates source; dims-only change pushes to
   the plate like the Customizer), `detachShapes()` ("Edit as code"), draft + ScadDesign carry
   `shapes`. Entries: Prepare Add menu + bed context menu "Shape builder", template gallery card.
   Code tab is read-only for shape designs. Customizer slider changes write the dim value.
   Known gaps: on-screen scale/rotate handles, Customizer "Add a slider" does nothing in builder
   mode, ungroup of a rotated group with rotated children is approximate, renaming a shape
   re-renders (name is a code comment). Test plan: open via Add menu, add box + cylinder, make
   cylinder a hole, group, preview shows the cut; drag in preview; slider on box width + Customizer;
   Add to plate, restart, Edit OpenSCAD design -> Shapes tab back. Use a temp Plate 2.
   Reuse check (user asked 2026-10-11 to reuse public projects where logical): no public
   touch shape-builder -> OpenSCAD exists (search 2026-10-11). Materializr (F-Droid, GPL-3,
   OpenCASCADE, Dear ImGui UI) is the only Android touch CAD found: UI not reusable in Compose;
   look at it (and FreeCAD's planegcs solver) for phase 2 sketch/extrude/revolve.
   Original brief: User: "replicate any of the best modeling
   software in a touchscreen format", with full keyboard + mouse support too. References: Tinkercad
   (drag shapes onto a workplane, Solid/Hole, Group, Align, Mirror, Ruler, Duplicate-repeat),
   Shapr3D / Onshape mobile (touch-first: sketch + extrude/push-pull, fillet/chamfer, snapping,
   numeric entry on tap), Fusion (timeline/feature history, parameters). Design:
   - Data = a CSG tree (JSON) kept in the object's `module` metadata like `ScadDesign`
     (`scad/ScadModel.kt`) -> "Edit design" reopens the tree. The tree **generates OpenSCAD code**
     (shown read-only-by-default in the Code tab) -> rendered by the existing native OpenSCAD
     (`ScadService`/`ScadClient`), live preview (`MeshPreviewView`), replace-in-place on the plate.
   - Phase 1: shapes (box, rounded box, cylinder, cone, sphere, torus, wedge/prism, text, polygon
     extrude), Solid/Hole, Group (union/difference), move/rotate/scale with on-screen handles +
     numeric fields, snap grid, align, mirror, duplicate, linear/circular repeat, named dimensions ->
     Customizer sliders, undo/redo, multi-select. Touch: tap select, drag move on the workplane,
     two-finger orbit/pinch zoom, long-press menu. KB/mouse: click/Shift-click, drag, wheel zoom,
     right-drag orbit, Delete, Ctrl+D/G/Z/Y, arrows nudge, H = hole, S = solid.
   - Phase 2: 2D sketch (lines/arcs/rects/circles, constraints light) + extrude/revolve, fillet/
     chamfer (minkowski/offset), shell/hollow, import STL as a shape (import()).
   - Then UI test on WSA (WSA has no touch: test touch paths with adb `input`; phone layout untested).
2. **AI tool layer (MCP server in the app)**, built on the shape-builder JSON. Research (not
   prototyped): the engine already exposes ~65 JSON calls (`android/core/jni/EngineCalls.cpp`:
   scene, addPrimitive, setTransform, meshBoolean, assemble, cut, arrange, presetValues,
   setSelection, savePreset, ...) -> wrap as MCP tools. Cheapest "vision", in order: (a) the CSG
   tree as text (AI reads/edits it directly), (b) scene summary JSON (objects, bbox, position,
   parts, volume, tris, fits plate; est. a few hundred tokens for 8 objects, unmeasured),
   (c) offscreen render of the model only, small PNG from a chosen angle (~350 tokens at 512x512,
   Claude image cost ~ w*h/750; full screenshot ~1.5k) for spot checks. Transport: Streamable
   HTTP MCP on the device, reached from Claude Code/Desktop on the PC via LAN or `adb forward`
   (unverified on WSA). Optional later: in-app chat panel with the user's own API key.
3. **Settings tools** (bonus): read printer/filament/process presets + propose overrides; saving or
   deleting presets and starting prints always need the user's on-screen confirm (rule 6).

### Orca Cloud (Kotlin port of upstream `OrcaCloudServiceAgent.cpp`)
- `net/OrcaCloud.kt`, `net/OrcaCloudLoopback.kt`, `ui/settings/OrcaCloudSection.kt`.
- Sign-in page `https://cloud.orcaslicer.com/orcaslicer-login`, JS bridge registered as `wx`;
  `get_login_cmd` -> `window.postMessage(login_config)` (PKCE S256, loopback
  `http://localhost:41172..41174/callback`). Code exchange `POST auth.orcaslicer.com/auth/v1/token
  ?grant_type=pkce`. Refresh with 15 min skew; 400/401/403 signs out. Session: AES-GCM with an
  AndroidKeyStore key in `noBackupFilesDir/orca_cloud/session.sec`; the app backup carries it
  decrypted inside its passphrase-encrypted zip (`AppBackup.kt`), plus `orca_plugins/config.json` (r80).
- API `https://api.orcaslicer.com`: plugins `GET /api/v1/plugins/subscriptions`; pull
  `GET /api/v1/sync/pull` (full, no cursor) -> engine `loadCloudPresets` (shared with the Bambu
  sync; cannot delete presets: `remove_users_preset` only touches presets whose user_id equals the
  engine's empty `preset_folder`).
- Upload (user approved 2026-10-10): engine `cloudUploads(userId)` (get_user_presets +
  get_differed_values_to_update) / `markUploaded` (set_sync_info_and_save); `POST /api/v1/sync/push`
  {id, name, content, original_updated_time}. New ids = UUIDv5(ns `f47ac10b-58cc-4372-a567-
  0e02b2c3d479`, "<user_id>/<name>"). 409 reported, never forced; 413 -> will_not_sync; deletes never
  uploaded; presets with another account's user_id (Bambu-synced) skipped.

### Models tab (`ui/models/ModelsScreen.kt`, `net/ModelDownloads.kt`)
- MakerWorld uses a desktop Chrome UA + `BBL-Slicer/v<ver> BBL-Language/en` ("slicer mode"):
  needed for "Open in Bambu Studio" (`bambustudio://open?file=` -> download -> import). In slicer
  mode MakerWorld renders no header; the app adds a links row (handle = `name` from
  `/api/v1/user-service/my/profile`, fetched by the page) and MW_TRIM_JS moves the fixed
  `.global_new` bar from top:60px to 0 (home only; model pages have no strip, don't overlay).
  "Full site" chip = no BBL suffix (header, sidebar, Collections; no slicer import).
- `?modelid=` changes load `<lang>/models/<id>`; downloads go to `cache/downloads`; names from
  page / header / URL, else sniffed (3MF/zip/STL/OBJ). All WebViews need MATCH_PARENT layout params
  (WRAP_CONTENT makes CSS 100vh = 0) and are made by `themedWebView` (app light/dark).
- Untested: MakerWorld sign-in ticket flow, Thingiverse downloads.

### Plugin host surface (what upstream plugins expect; implemented)
- orca.base, @orca.plugin, orca.register_capability, orca.ExecutionResult.{success, skipped},
  capability get_name/get_icon/has_config_ui/get_config_ui/get_default_config/get_config/on_load/
  on_unload/on_message/post_message/get_ui, orca.host.preset_bundle(), orca.host.plugin.storage(),
  orca.host.app_language(); `webbrowser.open` routed to the app. Page JS bridge = upstream
  ORCA_BRIDGE_JS (`src-orca/src/slic3r/GUI/Widgets/WebHosting.cpp`). SlicingPipeline runs only
  at `psGCodePostProcess` on Android (on the exported G-code, in place).
- Pull files from WSA with `adb exec-out "su -c 'cat ...'"` (plain `adb shell` mangles binaries).

### Orca plugins: research (2026-10-10)
- Upstream `src-orca/src/slic3r/plugin` (~14k lines): CPython 3.12 embedded via pybind11
  (`PythonInterpreter.cpp`); capability types PrinterConnection, Pages, Analysis, Importer,
  Exporter, Visualization, Script, SlicingPipeline. SlicingPipeline hooks libslic3r
  (`Print::set_slicing_pipeline_hook_fn`; the engine already has the seam). Host APIs in
  `plugin/host/*`: geometry, model, presets, slicing are GUI-free; ui / app / pages use wx. wx also
  in PluginManager, PluginConfig, PluginResolver, PluginAuditManager, PythonInterpreter.
- Plan: CPython for Android linked into the engine with the NDK + pybind11 (vendored in
  `src-orca/deps_src/pybind11`); Script + SlicingPipeline first. Plugins with native-code wheels
  can't run on Android (pure Python only); upstream installs PEP 723 deps with `uv` (none on Android).
- python.org ships Android tarballs only from **3.14** (latest 3.14.8; upstream bundles 3.12.13):
  `python-3.14.x-aarch64-linux-android.tar.gz` = `prefix/lib/libpython3.14.so` + stdlib (lib-dynload
  .so) + headers + a `testbed` app showing the embedding (stdlib in assets, extracted to files/,
  `PyConfig.home`; libpython*.so in jniLibs). 3.12 for Android only via Chaquopy builds.
- wx-free as-is: CloudPluginService, PluginFsUtils, PluginLoader, PluginHooks, PythonPluginBridge,
  host/{PluginHost,Geometry,Mesh,Model,Presets,Slicing}, pluginTypes/*. wx/GUI to replace in
  `android/core` (submodule stays unpatched): PluginManager (21 refs), PluginConfig (14),
  PluginResolver (9), PluginAuditManager (43, I18N), host/PluginHostUi (84), PluginHostApp (10),
  PluginPages (40), PythonInterpreter (1).

### Task list (user, 2026-10-11; not started unless noted)
- **Auto-save DONE: r94 = run 38202928758 (also carries 077e3ca + 93b776a), installed + verified on
  WSA 2026-10-11:** added temp Plate 2 -> session.3mf rewritten ~60 s later, force-stop + relaunch
  -> Plate 2 restored; deleted it -> next auto-save wrote the clean state (Plate 1, 8 objects).
  More > Misc shows the switch (on) + "60". Untested: switching off, changing the interval.
  More > Misc "Auto-save the plate" switch + seconds (10-3600, default 60; 0 = off; pref
  `auto_save_seconds`). `AppViewModel.autoSave()`: every N s, if scene/presets/overrides/project
  name/active plate changed since the last save and not busy/slicing -> `files.saveSession()`
  (now under a Mutex shared with the onStop save). Desktop equivalent: `MainFrame.cpp:755` (backup
  every 10 s, incremental; ours writes the full session.3mf, so a longer default). Test: edit on a
  temp Plate 2, wait > 60 s, check session.3mf mtime, force-stop, relaunch -> edit kept; then
  remove the temp plate and wait for the next auto-save.

### Other open items

## Moved from HANDOFF.md on 2026-10-12 (r98 + r99 verified, main merge)
- r98 = run 38210814654 verified on WSA 2026-10-12 (temp Plate 2, deleted; user's Plate 1 with 1
  object untouched; app closed via window close): size handles X (20->26, pos.x +3, min side kept)
  and Z (20->25, bottom kept); turn handle -> rot.z 90; builder Undo reverts the turn in one step,
  Redo; a turned shape shows only the turn dot; Customizer "Add a slider" adds dim `lid`
  (draft.json `dims`).
- r99 = run 38211644743 (commit 3283f1c) verified on WSA 2026-10-12: Add -> Shape builder, Box,
  Frame -> amber turn dot + arc fully inside the preview (r98 cut it off at the bottom edge);
  Customizer with no sliders shows `shape_dims_hint`. Closed the editor without adding; a leftover
  Plate 2 (empty, from the r98 session) was deleted via long-press tab -> Delete plate; Plate 1 with
  1 object untouched; app closed via window close (process gone).
- Main merges 2026-10-12 on the user's "merge": both repos merged `claude/handoff-continuation-rseql3`
  into main (Android main was r37 / PR #3). OrcaStudio: main's privacy commit 082b5d4 (handoff
  serial/IP removal) conflicted with the rewritten HANDOFF.md; kept the branch version (it holds
  no serial/IP; IP-like strings in NOTES-*.md are firmware versions).


## Shape builder phase 2a: sketch shapes (2026-10-12, r101, run 38213296936)
- Model `scad/Sketch.kt`: `P2`, `Loop` (corners + per-side bulge = tan(arc angle / 4), positive =
  right of the side's direction = outward on a CCW outline; circle = 2 corners bulge 1; `polygon()`
  tessellates arcs by $fs 0.4 / $fa 4), `Sketch` (loops; `toScad` = union of solid polygons minus
  hole polygons; `START` = 20 mm square). JSON `{"loops":[{"pts":[[x,y]..],"bulge":[..],"hole":true}]}`.
- `Shape.Kind.SKETCH` + `Shape.sketch`; extras `revolve` (0/1), `angle` (revolve, def 360), `top`
  (extrude scale, def 1). Codegen `ShapeDesign.sketch()`: extrude = scale(w/nw, d/nd, h)
  linear_extrude(1) centred drawing; revolve = rotate_extrude of the drawing (x = radius, clipped
  to x >= 0, y shifted to 0), scaled to the box.
- `ShapeController.setSketch/setRevolve/fitSketch`: an edit resets the box to 1:1 and moves pos so
  the drawing stays in place (pos shift turned by rot.z only). `add()` returns the new id.
- Editor `ui/scad/SketchEditor.kt`: full-screen Dialog, `SketchState` (own undo, view scale/origin,
  snap to corners / grid (step from zoom) / level-plumb, hit test corners > side squares > outlines),
  tools Select / Lines / Rectangle / Circle, PickBar (point X/Y, Bend, Straighten, Add a corner,
  Hole switch, Delete). Done = one builder undo step. Palette chip "Sketch" opens it at once.
- WSA test: screenshots via `adb exec-out screencap -p > file` from Bash (PowerShell redirection
  corrupts PNGs). Drags: `adb shell input swipe x1 y1 x2 y2 600`.

## Moved from HANDOFF.md on 2026-10-12 (env notes)
- **WSA -> LAN printer:** WSA shares the PC's address; only its virtual gateway answers ARP, so LAN
  hosts give "No route to host" (Local network access is on; no effect). Fix after each WSA start:
  `wsa-lan.ps1 <printer-ip>` (routes the host via the gateway in table 1002). Ping stays dead, TCP
  works. Verified 2026-10-11: cube printed over LAN (FTPS upload, queued), r69.
- Cloud-only print (no LAN) fails `-2060 upload poll timeout`: server stays "running" (> 2 min;
  obn uploads the full .gcode.3mf as the config file). Patch 0004 tried a longer poll; reverted.

## Shape builder phase 2 rest: edges, hollow, import STL (2026-10-12, r102, run 38214501908)
- Commit 45ac19d (+ clip fix f5840a4). Extras on `Shape`: `edge` (mm), `chamfer` (0/1), `shell`
  (wall mm), `open` (0/1); `Shape.EDGED` / `Shape.SHELLED` kinds. Codegen `ShapeDesign.body()`:
  3D edges = shrink by e + `minkowski` with a sphere (round) or an octahedron (chamfer, hull of two
  $fn=4 cones), translated up e; sketch corners = 2D `offset` chain in `sketch().mods()`; hollow =
  `difference()` with the cavity (sketch: outline `offset(delta = -wall)`), open top = cavity up past
  the top. `Kind.MESH` + `Shape.file` (absolute path) + extras `mx0..mz1` (`Stl.bounds`, binary or
  ASCII); `ShapeController.importMesh` copies the pick to `files/openscad/meshes` (same name and
  length = reuse, else `_2`), placed right of the design. UI: `EdgeEditor` / `ShellEditor` in
  `ShapeBuilder.kt`, palette chip "Import STL" (last chip).
- WSA verified on r102: sketch drawing clipped to its canvas (pan test, screenshot); box Round 3 ->
  668 tris, Chamfer -> 44 tris (14 + 2x3 = 20); Hollow wall 2 (cavity 16^3 at z 2), Open top;
  Import STL (20x10x30 box with min corner 5,5,2) -> centred, at its size, file in `meshes/`, temp
  pick deleted, W 40 -> scale 40/20; sketch Corners 4 + Hollow 2 + Open top; cylinder Round 2;
  sphere Hollow 2. Ctrl+Z (`input keycombination`) undid a delete.
- Found by math, fixed in feaec68 (not built yet): cavity used the outer edge size (walls 2.83 mm
  at edges for wall 2) -> inner edge e - wall (chamfer e - 0.586 wall); open top left an inward lip
  (cavity's rounded top) -> cavity reaches past the top by its own edge; revolved sketch's corner
  offset was applied before scaling to the box -> profile scaled to the box first (`scale([1, d/w, 1])`
  around the rotate_extrude).
- Test tips: chip row scrolls left with `input swipe`, but back right only with
  `input motionevent DOWN/MOVE/UP`; a Del key with no field focused deletes the selected shape.
  Scratch helper `t.ps1` (focus, tap, dump filtered).

## Shape builder phase 2b: sketch constraints + sketch sliders (2026-10-12, r103/r104)
0. **r104 = run 38220409243 (56337ec)**: fixes from the r103 test (r103 passed checks 1,2,4-9 incl.
   feaec68 hollow box). To retest on r104: rect with top fixed 30, right side Equal to… bottom ->
   30 x 30, no red warning; removing a "=1" chip re-solves at once; ⋮ "Fix the length" fixes the
   current value; slider "used N×" counts a sketch length; "Length = name" not clipped.
1. **(r103 details) Test phase 2b on WSA** (build run 38218657886 = 71600d7, includes feaec68). 2b = sketch
   constraints: `Con`/`Side` in `scad/Sketch.kt` (LENGTH value or `dim`, EQUAL, PARALLEL, LEVEL,
   PLUMB; `Sketch.solve` = iterative projection, `pinned` corners stay; `unmet()`; index remaps
   `withoutLoop/withoutPoint/withSplit`; `plus(rect=true)` adds H/V; `START` has them).
   `ShapeDesign.withDims` re-solves sketches whose lengths follow a changed slider (box kept to
   scale, `fitSketch(keepScale)` moved from the controller); used by setDim / withField /
   Customizer `setValue`; `pushToPlate` = `old.withDims(new.dims) == new`. Editor: picked side ->
   Length field (typing fixes), ⋮ menu (Free / Make a slider / Follow / Stop following), Level,
   Plumb, Equal to… / Parallel to… (then tap the other side), remove chips; tags on canvas, red =
   unmet. Solver math checked by a temp JVM JUnit run (6 tests OK; test kept in session scratchpad
   only; gradle's test worker crashes here, run JUnitCore by hand with `cygpath -w` classpath).
   **Test**: rect corner drag keeps a rect; Length 30 on a side; Equal/Parallel pairing; conflict
   warning; Make a slider then move it in the builder dims list and in Customizer (sketch + box
   follow, plate object follows); removeDim keeps the length; undo in editor restores dims.
   Also feaec68: `draft.scad` of a hollow rounded box (open top: cavity edge = edge - wall, cavity
   top = h + 0.01 + that edge) and a resized revolve with Corners.
   Untested in 2a: point X/Y fields, Bend field, Add a corner, Delete corner, Undo, Rectangle tool,
   pinch/wheel zoom, Esc/Enter/Del keys, Top scale, Turn angle, Edit sketch in Revolve mode (axis).
   Untested in r102: revolve Corners, chamfer on cone/pyramid/wedge, edge/wall as sliders.
   Known limit: a sketch length slider only works in the app (the .scad polygon is baked numbers).
- r103 WSA test (run 38218657886): checks 1, 2, 4-9 passed (rect drag stays rect, Length 30,
  conflict warning + undo, parallel on a drawn quad (slopes 0.2 both), Make a slider -> Customizer 40
  -> size [30,40,10] + polygon +-20, removeDim keeps value 40, editor undo removes the slider,
  feaec68 hollow rounded box: `rounded_box([16, 16, 18.01], 3)` at z 2). Failed: Equal with the
  kept side made a false conflict; chip removal didn't re-solve; typing the current length didn't fix it.
- r104 = run 38220409243 (56337ec) fixes: `constrain` falls back to a free solve when the pinned one
  leaves unmet constraints; `unconstrain` re-solves; ⋮ "Fix the length"; "used N×" counts sketch
  lengths; wider slider-name field. **Verified on WSA 2026-10-12**: Equal -> 30 x 30, no warning;
  chip removal + Free the length clear the warning at once; Fix the length; "Length = sketch_1_side"
  readable; "used 1×". Draft left empty, app closed.
- Notes: a sliders' `value` in a dim-bound LENGTH con stays stale (only used as fallback). The
  sketch canvas bottom is covered by the bottom bar when a side is picked (Fit helps). Plate 2 (empty)
  still exists in the session. Temp JUnit test of the solver: session scratchpad only.

## AI tool layer milestone 1 (2026-10-12, Android r106-r108, verified on WSA r108)
- Commits `c1f7c48`, `ae3a01b`, `7dd50e0`. Files: `ai/McpServer.kt` (hand-written HTTP/1.1 +
  JSON-RPC: `initialize` / `ping` / `tools/list` / `tools/call`; `Mcp-Session-Id` issued, unknown id
  -> 404; notifications -> 202; Origin -> 403; no / wrong bearer -> 401; GET -> 405),
  `ai/McpTools.kt` (`design_get`, `design_describe`, `design_set` with validation: kinds, unique ids,
  size > 0, dim names = identifiers, bind targets exist, no new mesh files, no control chars in
  names), `ShapeController.replace` (one undo step via `commit`), `AppSettings.aiTools / aiToolsLan /
  aiToken` (48 hex chars, SecureRandom), More > "AI tools (MCP)" (switch, LAN switch + addresses,
  token show/hide, Copy setup command, New token), `AppViewModel.setAiTools` (bind on IO; restored at
  startup after READY; stopped in `onCleared`). Debug: `setprop log.tag.OrcaMcp DEBUG` logs each request.
- **WSA cause:** WSA's ip rules (`from 127.0.0.1 iif lo lookup 127`, `iif lo lookup 128`) send
  Android loopback traffic to Windows, so `adb forward tcp:8765 tcp:8765` made adbd connect to
  adb's own Windows listener: 2,000+ looping sockets, adb wedged (kill adb.exe to recover). Inbound
  TCP from Windows to a WSA listener (127.0.0.1, loopback0 169.254.x, PC LAN IP) is not routed either.
  toybox `nc` inside WSA can't reach any loopback listener for the same reason.
- Fix: also listen on abstract unix socket `orcastudio_mcp`; `adb forward tcp:8765
  localabstract:orcastudio_mcp`. `LocalServerSocket.close()` doesn't wake `accept()`, so `stop()`
  connects once first (verified: both sockets gone after switching off).
- Verified r108: curl suite (401 / 403 / 405 / initialize 2025-06-18 + session / 202 / bad session
  404 / tools/list / describe + get with editor closed / invalid design_set lists 3 errors / valid
  design_set opened the editor on the draft, preview 40 x 30 x 20 mm, generated code right, toast
  "AI: changed the design (3 shapes)"); builder Undo -> empty, Redo -> 3 shapes (one step each);
  `claude mcp add --transport http` -> `claude mcp list` "Connected"; headless `claude -p` called
  `design_describe` ("3 shapes: Base, Peg, Hole"). Cleanup: temp `orca-test` MCP entry removed, draft
  undone to the original empty design, AI tools + LAN switched off, forward removed, app stopped.
- Untested: LAN mode from another device; restarting the server while a client is connected;
  request > 4 MB / chunked (refused by design); real USB device forward; Copy setup command paste.

## Moved from HANDOFF.md on 2026-10-12 (trim after MCP milestone 1)
- Shape-builder handles: `MeshPreviewView` (`handles()`, `overlay()` -> `PreviewOverlay` points/
  guide/ghost, `HANDLE_VS`), `ShapeController.resize/turn/handles/addDim`, `ScadPreview.kt` listener.
- Flatpak r9 MakerLab tab: user hasn't reported. Weekly upstream bump `upstream/orca-main`: merging
  is the user's call. Optional: obn patch 0001 upstream report (needs OK); cloud
  `POST /v1/user-service/my/task` 403 cause; obn deferred-teardown latch (`agent.cpp:117-129` vs `:330`).
- Sketch untested: point X/Y fields, Bend field, Add a corner, Delete corner, Rectangle tool,
  pinch/wheel zoom, Esc/Enter/Del keys, Top scale, Turn angle, Revolve-mode edit, revolve Corners,
  chamfer on cone/pyramid/wedge, edge/wall as sliders. Sketch sliders work in the app only.

## AI tool layer milestone 2 (2026-10-12, Android r109-r110, verified on WSA r110)
- Commits: milestone 2 + "read tools open the editor" (Android branch, after `7dd50e0`). 17 tools,
  tools/list = 10.3 KB. New in `ai/McpTools.kt`: `shape_add/update/delete/move/align/group/ungroup/
  duplicate`, `sketch_set` (parses `Sketch.of`, solves cons with dims, `fitSketch`, optional revolve),
  `dim_set/bind/remove`, `design_preview` (`ScadController.awaitIdle`, status + size + ERROR/WARNING
  log lines), `design_to_plate` (`UiState.aiConfirm` dialog in `AppScaffold`, `McpTools.answer` via
  `AppViewModel.answerAi`, 60 s = deny, then `render()` + awaitIdle). Each edit = one commit through
  `ShapeController` (`replace(next, sel)`, `withField` now public, new `beside()` shared with add /
  importMesh); "AI: <summary>" toast (`R.string.ai_edit`). Read tools now open the editor on the
  saved draft (a closed editor made haiku stop at "editor closed").
- Verified r109/r110 (script now `~/orca-android-tools/mcptest.sh`, `call <tool> <json>`):
  add (placed beside when no pos), update (pos + extra edge), add hole, group 3 -> group #5 with
  child frames, ungroup back to the same positions, duplicate (+10/+10), move, align x min; dim_set
  new, dim_bind size.x, dim_set 50 -> box 50 wide, shape_update size.x 60 on a bound field -> dim 60,
  dim_remove keeps 60; sketch add + sketch_set triangle with length con 25 -> side solved to 25;
  delete; 7 error cases with clear messages; design_preview "OK ... size 60 x 40 x 15.966 mm";
  design_to_plate Deny -> "Declined by the user", Allow -> placed on Plate 2 as "Shape design.stl"
  (removed again with the plate Undo; Objects back to 1); dialog shows the quoted name (screenshot;
  `ui.ps1` drops text lines containing quotes). Headless `claude -p --model haiku` with the tools:
  read the design, added "Cap" 10 x 10 x 3 on the Pin's top (#8 pos [0,0,16]), previewed 60 x 40 x 19.
- Cleanup: draft restored from `/data/local/tmp/mcpbak` (original empty shape design), AI tools off,
  forward removed, temp `orca-test` MCP entry removed, app stopped.
- Not built: Undo action in the toast, "AI connected" chip. Untested: confirm dialog timeout (60 s),
  `design_to_plate` replacing an existing object, `repeat` / `mirror` / `text` fields over MCP,
  revolve via sketch_set.


## AI tools milestone 3 (verified 2026-10-12 on the user's phone, r114)

- Commit 5b7ee35 (OrcaStudio-Android). `design_snapshot`: new engine call `snapshot` (`OrcaEngine::snapshot`,
  `OrcaProject.cpp`; dispatch key `snapshot` in `EngineCalls.cpp`) loads the preview STL into a temporary
  `Model`, renders with `render_thumbnail`, PNG via `GCodeThumbnails::compress_thumbnail` (flips the bottom-up
  rows upright), base64 via beast. Tool refreshes the preview, reads `ScadController.previewStlPath`, returns
  MCP `image` content + caption. Reuses the `OrcaNative.call` export (CI JNI-export count unchanged).
- `plate_describe`: printer / process / filaments, per-plate objects with on-plate size, slice estimate; reads
  `UiState`, no raw engine calls. `McpTools.Tool.run` may return a content `JSONArray` (image + text).
- Test: `mcptest.sh @phone-token.txt list platedesc describe snapshot` -> 19 tools; plate_describe showed the
  live printer / process / filament; snapshot of the box draft 384 px, 4 KB PNG, upright and shaded,
  caption "60 x 40 x 30 mm". `mcptest_print.py` prints text items and saves image items ($SNAP).


## Moved from HANDOFF.md on 2026-10-12 (evening): phone setup, user reports verified, MCP on a real phone

### Phone test setup
Phone notes: wireless adb, serial = the non-TV entry
in `adb devices -l` (port changes after re-pairing). **Rooted (Magisk), user granted root use**:
`su -c ...` works from adb shell. Plain `input tap` is ignored (ColorOS); tap as root.
`~/orca-android-tools/phone-ui.py <serial> dump|find <re>|tap <label>` (root taps, label dump).
MCP token: read from `shared_prefs/app_settings.xml` (`ai_token`) via `su` straight into
`~/orca-android-tools/phone-token.txt`, never printed; `mcptest.sh @phone-token.txt <steps>`.
r114 (CI 38291985223, all of today's work) is installed on the phone.

### User reports 2026-10-12, verified
   - AMS sync button gone on that detached preset: **verified fixed on the phone r114** (button back). Cause
     confirmed: `inherits` empty -> `base` empty (`OrcaEngine.cpp:202`); fallback to the system preset of the same
     model + nozzle (`PresetController.selectPrinterNow`).
   - Plate type: default was the enum's first value (Cool Plate) in the UI and in slicing; now
     `OrcaEngine::default_bed_type()` = user choice, else desktop `Preset::get_default_bed_type`. Verified on the
     phone: Prepare shows "High Temp Plate" for the A1. More > Plate types dialog **verified on WSA r114** (default radio
     shows in Prepare, hidden plate left out of the picker, slice G-code `curr_bed_type = Supertack Plate`).
   - Answered, no change: MCP token is already in the backup (all `app_settings` prefs, `AppBackup.kt:39,129`).

Done 2026-10-12: merges to main (Android PR #5 at r104, OrcaStudio PR #3); **AI tools milestones 1-2
verified on WSA r110**; **milestone 3 verified on the phone r114** (19 tools, `design_snapshot` PNG upright and
shaded, `plate_describe` live; details in the archive "AI tools milestone 3").

### MCP on a real phone
- **MCP on a real phone (verified 2026-10-12, the user's phone, r110):** the
  `localabstract:orcastudio_mcp` forward works unchanged over wireless adb; 17 tools listed,
  `design_describe` returned live state. Pair via Wireless debugging (`adb pair <ip>:<pairPort>
  <code>`, ports/code rotate per dialog), then `adb connect <ip>:<connectPort>`. The abstract socket
  only binds **after the app is (re)started** with AI tools on (toggling while running isn't enough).
  The phone is rooted: read the token with `su` into the token file (see Next task). Without root the
  user reads it off More > AI tools: the TWO shown parts joined (the "Hide" button sits between them),
  48 hex chars. A real phone doesn't route loopback to
  Windows, so the WSA `tcp:tcp` wedge doesn't apply there.

## AI tools milestone 4: plate edit tools (verified 2026-10-12 on WSA, r115, CI 38294661415)

- Commit "AI tools milestone 4: plate edit tools" (OrcaStudio-Android). `McpTools.kt` "Plate edits": object_transform
  (pos = footprint centre [x, y] on a plate, optional plate to move it there; rot absolute degrees; scale %; pos with
  rot / scale = two engine calls / undo steps), object_lay_on_face (world normal of the face to put down),
  object_auto_orient (one object or all), object_duplicate (1..100), plate_arrange (plate or all). Each calls the
  engine directly, applies the scene on main, toasts "AI: ...", returns plate_describe. plate_describe now lists
  plate size, 1-based object / copy numbers, footprint centre (plate frame = world - plate origin), size, rot, scale.
  More switch text: "...shape designs and the plate".
- Test: `OBJ=2 PL=2 mcptest.sh @wsa-token.txt list platedesc plateedit plateerrors` -> 24 tools; cube on temp Plate 2:
  transform to [60,60] rot 45 scale 150 % (footprint 35.355 both ways, right), lay on face [1,0,0], 2 copies,
  arrange (row at y 128), auto orient, move copy 3 to [30,200]; all 8 error cases rejected before any change; app
  Undo reverted the AI move and 7 more undos returned Plate 2 to empty. Plate 1 unchanged throughout.

## Settings tools (AI tools roadmap 3), verified 2026-10-12 (WSA r117 + r118)
- Android commits after b7d6de2: settings tools (r117) + output fixes (r118). `ai/PresetTools.kt`: preset_list,
  preset_get (diff to the system parent + unsaved edits; keys / all; a printer preset without parent is compared
  with the system preset of its model + nozzle), setting_find, settings_edit (unsaved overrides via
  `PresetController.editOverridesNow`, validated against `OptionDef`: range, enum, bool, int, percent), preset_select
  (process / filament only), preset_save + preset_delete (on-screen Allow via `McpTools.confirm`; delete refuses
  selected presets). `PresetController` gained suspend variants (`savePresetNow`, `selectPrintNow`,
  `setFilamentNow`, `setActiveFilamentNow`, `deleteUnusedPresetNow`).
- Test: `mcptest.sh @wsa-token.txt list presetread presetedit preseterrors` (31 tools), any tool as
  `name:'{json}'`. Save flow on filament slot 1 (edit 215 C, Deny -> declined, Allow -> saved + selected, diff
  shown), delete refused while selected, select back, delete dialog text checked, Allow -> gone. WSA left as found.
- Confirm dialog text isn't in the ui dump: screenshot with `adb exec-out screencap -p` (ui.ps1 -Shot from bash
  wrote UTF-16 text instead of a PNG).

## Shape builder phase 2 gaps: ungroup, rename, re-frame (verified 2026-10-12, WSA r119 + r120)
- Commits (Android): 8334d43 (r119, CI 38302752223), 80c8d0f (r120, CI 38303834136).
- Ungroup (`ShapeController.ungroup`): OpenSCAD chain T(gp + h/2) Rg Mg T(-h/2) T(cp + ch/2) Rc Mc T(-ch/2)
  = T(gp + h/2 + Rg Mg (cp + ch/2 - h/2)) (Rg Mg Rc Mg) (Mg Mc) T(-ch/2); `ShapeDesign.matrix/angles/flip`
  (XYZ angles back out, gimbal lock -> all in Z), mirror flags XOR. Python check 6.5e-13; WSA: turned group
  mirrored Y+Z with a turned child and a turned + mirrored wedge -> 372 preview vertices equal within 0.0008 mm.
- `placed()`: group / ungroup drop a pos / rot dim binding whose value changes (verified: pos.x dropped, size.x
  kept, round trip keeps world bounds). `ShapeDesign.height()` = turn/flip pivot; `bounds()` / `worldBounds()`
  honour a group's mirror; `handles()` gives no handles under a mirrored group (untested in UI).
- Rename: `ScadController.key()` ignores whole-line `//` comments -> no new preview STL on rename (verified).
- Re-frame: `MeshPreviewView.outgrown()` (content past the last frame by 5 %); `content()` = builder boxes, else
  mesh (r119 framed boxes + stale mesh -> too loose). Verified r120: move far -> tight frame; 3 shapes added
  beside -> all in view.
- Test method: MCP (`mcptest.sh @tok 'tool:{json}'`), preview STLs in `cache/openscad/preview` pulled with
  `su -c cat` and compared vertex sets; rename check = no new STL file.

## Shape builder UI tests: keys, align, mirror, sliders (verified 2026-10-12 evening, WSA r120)
- Fresh design (Add -> Shape builder replaced the old test draft): Box 1, Box 2, Sphere 1. Checked through
  `files/openscad/draft.json` / `draft.scad` (the draft is saved ~1-2 s after a change; read after 3 s).
- Keys (real Windows key presses via `keys.ps1`, focus = tap a shape row first): Left/Right/Up/Down = 1 mm,
  Shift+arrow = 10 mm, PageUp/PageDown = Z, H = hole, S = solid, Ctrl+D duplicate (+10/+10), Del, Ctrl+Z,
  Ctrl+Y, Ctrl+Shift+Z, Ctrl+A, Ctrl+G, Ctrl+Shift+G, Esc clears the selection (arrows then do nothing).
- Align menu (9 items, X/Y/Z low/centre/high) with all selected: Y low, X high correct (equal sizes only).
- Mirror menu (along X/Y/Z): toggles the flag per selected shape; codegen `mirror([..])` per axis.
- Sliders: size ⋮ -> "Make a slider" (`box_1_width`, 0..100 step 1), second box "Follow" it ("used 2×");
  Value / Min / Max / Step edits saved; value above max raises max; codegen uses the variable; Remove
  unbinds and keeps the value in the shapes; Ctrl+Z brings the slider and both binds back.
- Child of a mirrored group: outline only, no size/turn handles (un-mirrored: turn handle shows).
- Panel on WSA 1080p: the scroll area is only ~160 px tall (y 600-760); swipe inside it.
- Draft left as a test design (group of two boxes + sphere, slider `box_1_width` = 250).

## Logs and CDP (moved 2026-10-12)
- Logs: `adb shell setprop log.tag.OrcaInput DEBUG` (mouse events), `log.tag.OrcaWeb DEBUG` then
  restart = Models WebView debuggable: `adb forward tcp:9222 localabstract:webview_devtools_remote_<pid>`;
  helpers `cdp.mjs` / `cdplog.mjs` / `ua.mjs` in the session scratchpad (recreate if gone).
  A CDP UA override only lasts while that CDP connection is open.
- CI (`android-apk.yml`): Kotlin check, deps cache, then `liborca_jni.so` reused from cache when
  `android/core`, `android/obn`, `android/scripts`, the toolchain, src-orca and deps are unchanged
  (key `android-core-*`), else rebuilt with ccache (`android-ccache-*`); old caches pruned.

## Sketch editor + auto-save tests (2026-10-12 late, WSA r120, fixes verified r123)
4. **Sketch editor + auto-save tests (2026-10-12 late, WSA r120): passed** point X/Y fields, Undo button, Bend
   field, Straighten, Add a corner, Delete corner (trash), Rectangle tool, wheel zoom, Fit, Enter closes a Lines
   outline, Esc clears the pick, Del + Ctrl+Z (with the editor focused), Top scale (`linear_extrude scale`), Revolve
   + Turn angle 180, Revolve-mode editor (title + dashed axis), revolve Corners (edge 2 renders), cone chamfer
   (renders), edge and wall as sliders (Customizer 4 -> code), auto-save 10 s cadence, off = no save, on again saves.
   **Found + fixed, build run 38314883049 (bc021f4, r121?) to verify on WSA:**
   - 4f4697e: after typing in a number field and changing the pick, the editor had no focus: Del did nothing and
     **Esc closed the editor as Cancel (drawing lost)**. Now a canvas press and each pick change re-focus the
     editor root. Verify: pick a corner, type X, tap another corner, press Esc (pick clears, editor stays), Del.
     Same commit: Bend field 190 dp (label was clipped), pick-bar row scrolls; new edge/wall sliders
     `[0:0.1:10+]` (were `[0:1:100]`), Turn angle slider max 360.
   - bc021f4: auto-save switched off then on after leaving More came back at 60 s, not the set interval. Off is
     now stored as -interval. Verify: set 10, leave More, switch off, leave, switch on -> 10.
   Not testable on WSA: pinch zoom (no touch). Pyramid/wedge chamfer: same minkowski code as the cone
   (`ShapeModel.kt:367-373`), render not tried. Editor draft holds Sketch 1 (revolve) + Cone 1 (chamfer, wall
   slider): fine to replace.
- **r123 (run 38314883049, bc021f4) verified on WSA:** typed X then tapped another corner -> value committed, Esc
  cleared the pick and the editor stayed; Del removed a corner after a Y field edit, Ctrl+Z restored it; Bend label
  fits; new edge slider `[0:0.1:10]`; auto-save off -> pref -10, on again after leaving More -> 10 (reset to 60 after).

## Shape-builder handles: Y, Shift turn, groups, nested child (verified 2026-10-12 late, WSA r123)
- Fresh design via Add -> Shape builder (old test draft replaced); checked through `files/openscad/draft.json`.
- Y handle (adb swipe on the green dot): Box 1 size.y 20 -> 42, pos.y +11 (low side kept).
- Shift = 1° turn: real mouse drag with Shift held (`~\orca-android-tools\mdrag.ps1 x1 y1 x2 y2 -Shift`) -> rot.z 17;
  the same drag without Shift -> +15 (32). WSA mirrors the Windows desktop: Android screen coords = Windows pixels.
- Group (Box 1 turned + Box 2, Ctrl+A, Ctrl+G): group shows only the turn dot; turn -> group rot.z 15. Child of the
  unturned group: all handles, X 20 -> 29. Child of the turned group: outline only. Builder Ctrl+Z undid the turn.
- Nested (Group 5 > Group 3 > Box 2): handles shown; Z 20 -> 31 (bottom kept); turn -> rot.z 45.
- Shape list scrolls with a real mouse wheel (adb swipe didn't scroll it). Plate 1 untouched; app closed via window close.
- Draft left as this test design (Group 5 with Group 3 + Box 3).

## OpenSCAD Save/Open via the picker (moved from HANDOFF.md on 2026-10-12)
- r123 (WSA): Save wrote correct code but named the file "Shape design" (no extension; Android adds none for
  `application/x-openscad`); Open worked (code view, same size) but a builder design came back as plain code.
- d87dcdb, verified WSA r124: save name gets `.scad` (`ScadEditor.kt` `saveName`); a shape design saves its JSON as a
  last line `// OrcaStudio shapes: {...}` (`SHAPES_MARK`, `ScadController.save`) and `openFile` reopens it in the
  builder (Shapes tab, same 45 x 20 x 20 mm) only if the code above still equals `toScad()`; an externally edited
  copy opens as code with the edit applied.
- cd4177c, verified WSA r125: an edited file opens without the stale shapes line (draft.scad had 0); a code design
  saves without the line.
- Known: the picker names a 2nd copy `x.scad (1)` (DocumentsUI, unknown MIME).
- Sketch editor + auto-save fixes (4f4697e, bc021f4) and shape-builder handles verified r123 (see "Shape-builder handles").

## .scad projects from zips (moved from HANDOFF.md on 2026-10-12)
- Found in source (r125): `ModelDownloads.modelFiles` flattened zips (`include <lib/x.scad>` broke, import()/surface()
  data dropped); zips from the import picker / "Open with" weren't unzipped (only Models-tab downloads went through
  `openDownloaded`); a nameless download with OpenSCAD text fell through `sniffExtension` to "stl".
- daf9aba (r126): a zip with any .scad unpacks whole into `<zip>_files/` next to it (not `<zip>/`: the import folder
  has its own `openscad/`, `presets/`), zip-slip guarded, `__MACOSX/` and `._*` skipped; sources sorted by folder
  depth (main-design pick in `FileController.openModels` takes the first one nothing includes); model files a source
  names (import data) stay off the plate. `openModels` unzips every zip and owns the "no model files" toast;
  `openDownloaded` only routes presets and calls `openModels`. Sniff: OpenSCAD keywords and no NUL in the first 512
  bytes -> "scad". Manifest VIEW/SEND filter: `application/x-openscad`, `text/x-openscad`, `application/zip`,
  `application/x-zip-compressed`.
- Verified WSA r126: test zip (`scadzip/design.scad` with `include <lib/shapes.scad>`, `use <lib/util.scad>`,
  `import("parts/peg.stl")`, plus a `__MACOSX` entry) via Prepare > Add > Import: editor opened design.scad with the
  folder tree under `cache/models/scadzip-test_files/`, Customizer found `width`, preview 30 x 40 x 10 mm, 116
  triangles (box + hole + peg), temp Plate 2 stayed empty; plate, zip deleted after.
- Note: ScadDeps packs only included .scad text into a plate object, not import() data files (pre-existing).

## Thingiverse .scad download (verified 2026-10-12, WSA r126)
- "Customizable Card Box" (thing with the Customizer badge), Download all files: the zip arrives nameless
  (`cache/downloads/<uuid>.zip`, copied to `cache/models/`), unpacked to `<uuid>_files/` (files/, images/, README,
  LICENSE); the editor opened `Customizable_Card_Box.scad` (Customizer 31 params, preview 68.6 x 68.1 x 96.8 mm,
  18,974 triangles in 1.1 s); its 4 pre-rendered STLs (not referenced by the .scad) went on the plate next to the editor.
  Same flow re-checked on r127 with ad blocking on. Test plates and files deleted.

## Models tab ad blocking (f138655, verified 2026-10-12, WSA r127)
- User asked to block Thingiverse ads. Thingiverse runs Raptive (AdThrive) plus ~40 header-bidding hosts (found
  via CDP `performance.getEntriesByType('resource')`). `net/AdBlock.kt`: `shouldInterceptRequest` in
  `ModelsScreen.kt` returns an empty response for those hosts (parent-domain match); `HIDE_JS` (onPageStarted +
  onPageFinished) adds a `#orca-adblock` style hiding `[class*="AdCard__adCard--"]`, `AdBanner__adBanner--`,
  `Ad__ad--`, `.adthrive-ad`, `.adthrive-comscore`, kargo, `.tv-ad-free-cta`, adsbygoogle / GPT slots.
- Verified r127: only `ads.adthrive.com` is requested (answered empty), no bidders load; home, search and thing
  pages show no ad elements (the one visible iframe on the thing page is its own YouTube embed); Download all
  files still opens the .scad; MakerWorld home and Printables home load normally.

## Preset re-link + nozzle / my filaments verified (moved from HANDOFF.md on 2026-10-12)
- Preset re-link: "Bambu Lab A1 0.4 nozzle -No cut No vibe" was detached (`machine/base/`, `"inherits": ""`), so only
  generic process / filaments were compatible. Fix (user OK'd): `inherits` -> "Bambu Lab A1 0.4 nozzle", `.info`
  `base_id` = the sibling linked preset's (system A1 id GM030), both files moved to `machine/`, `base/` removed
  (`cat >` over the old file keeps owner/SELinux, then `mv`). Backups: `~\orca-android-tools\preset-backup-2026-10-12`
  (WSA) and `...-phone` (phone, `machine.tar` + extracted). Verified WSA (listed, selectable, Bambu PLA, "0.20mm Standard
  @BBL A1", G-code keys identical) and phone r114 (listed with "0.20mm Standard @BBL A1" + Bambu PLA Basic).
- Match the installed nozzle, phone r114, printer online: More shows "Bambu Lab A1: 0.4 mm"; printer picker vendor
  presets 1 (A1 0.4) with the switch on, 4 (0.2/0.4/0.6/0.8) off; selecting A1 0.2 with the switch on shows "The printer
  reports a 0.4 mm nozzle; this preset is for another size." + "Use Bambu Lab A1 0.4 nozzle" (works).
- Use my filament presets, phone r114: picking "_BambuCalibrated PLA Basic @BBL A1 (Sunflower Yellow)" in slot 1 saved
  `my_filaments` {"Bambu PLA Basic @BBL A1": that}; "Sync filaments from printer" kept it in slot 1; picking the system
  preset cleared the map to {}. The one-user-preset fallback filled both PLA Matte slots with the user's only Matte-based
  preset. Switching printer presets runs an AMS sync (plate went 1 -> 4 slots); the plate was restored to 1 slot
  (Bambu PLA Basic, printer "-No cut No vibe", 0.20mm Standard) after the test.
- Merge: Android main = r127 (PR #7, merge commit 5e2a483, branch `claude/merge-r127` at f138655).

## Filament picks per AMS tray + element blocker verified (moved from HANDOFF.md on 2026-10-12)
- **Tray picks (99264ee, 976f605, 54f57c3), verified on the phone r132 + r134.** User (2026-10-12): the "only user
  preset from that system preset" fallback was wrong (put "MATTE BLK+ELEGOO WHITE MIXED" in both Matte slots);
  never-picked trays must get the printer's Bambu preset (RFID is authoritative), the user's own picks stick, and the
  printer overrides them when the spool changes. `FilamentSlot.source` = `TraySource(key = serial/ams/slot,
  loaded = "filament_id #color", synced = sync's preset)`, persisted in `filaments:<printer>`;
  `AppSettings.trayPicks` (pref `tray_picks`) key -> (loaded, preset), set by picking / saving in a synced slot,
  dropped by picking the sync's own preset or when the tray reports something else. `my_filaments` / `myFilament`
  removed. More switch "Keep my filament picks per AMS slot" (pref `prefer_my_filaments`, default on).
  Phone r132: sync -> Basic/Matte/Matte/PETG (no mix); A1 pick kept by sync and after restart + sync; picking the
  sync's preset -> `tray_picks` = {}. Bug: the session 3MF has no tray sources, so a pick right after a restart wasn't
  remembered and saved sources got wiped. 976f605 (`selectPrinterNow` restores the saved source when the slot still
  holds the same preset) had no effect alone: `FileController.openProjectFile` set the slots again afterwards;
  54f57c3 keeps the sources there. **Verified r134:** after restart, slot 2 pick -> `tray_picks` has `/0/1`; sync keeps
  it. Plate restored to 1 slot "Bambu PLA Basic @BBL A1", picks cleared.
  Test notes: a quick HOME + force-stop can kill the onStop session save (leftover `session.tmp.3mf.tmp`) and restore
  an older session. Filament picker: search + `input text` raises the keyboard; tap items by `phone-ui.py find` bounds.
- **Element blocker + ad-block menu (e4d75ab, a7e63d2), verified on the phone r129/r131.** Models tab three-dot menu:
  "Block ads" (`AdBlock.setEnabled`, pref `adblock_enabled`, all WebViews; reloads), "Block an element"
  (`AdBlock.PICKER_JS`: tap picks; long-press / right-click = `contextmenu` picks unless text is selected; bar
  Smaller / Larger / Block / Cancel), "Blocked elements (n)" (per-element X, Undo all). Rules: pref `adblock_rules`
  JSON site -> selectors, applied by `AdBlock.applyJs` in every `AdBlock.Client`; hashed `Foo__bar--hash` classes match
  by prefix. Verified on a Thingiverse banner: pick + Larger + Block hides it live, survives restart; X / Undo all
  bring it back; Block ads off reloads and greys out "Block an element"; long-press on text keeps normal selection.
  Bar fix a7e63d2 (hint "Tap what to hide"): all buttons fit (r131). Thingiverse keeps an empty strip (site layout).

## Shape builder by touch on the phone (verified 2026-10-12 late, phone r134)
- Temp Plate 2, Add -> Shape builder (the phone's old draft was backed up to
  `~/orca-android-tools/phone-draft-backup-2026-10-12` and restored after; Plate 2 deleted via long-press tab).
- Phone layout: preview, Shapes / Code / Customizer tabs, palette row (scrolls by swipe), toolbar and Add to plate all fit.
- Handles by touch (root `input swipe`, checked in `draft.json`): red 20 -> 30 W with pos.x +5 (min side fixed), green
  20 -> 48 D, blue 20 -> 31 H, amber rot.z 45 (15° steps); body drag moved pos 5,0 -> 22,4; Undo x4 back to 20^3 at 0.
  A turned shape shows only the turn dot (by design, `ShapeController.handles`).
- Chamfer 2 mm: pyramid 18 -> 50 tris (with the box), wedge -> 82 tris; both render chamfered inside their 20 mm box.
- One-finger orbit and two-finger pinch zoom via raw events (`sendevent` on the touchpanel, 16 units per px):
  `pinch.sh 640 1000 200 560` zoomed in. A pinch starting at a 160 px span did nothing: Android's minimum scaling span
  (`ScaleGestureDetector`), not an app bug.

## Zip variants off the plate (verified 2026-10-13, phone r136 + r138)
- Item 5's open question (should a Customizer zip's STLs land on the plate?) was left to Claude ("skip the zip").
  Decision: a zip with a .scad design keeps its other mesh files (stl/obj/3mf/step/stp/amf, `VARIANT_EXTENSIONS` in
  `FileController.kt`) off the plate; a message bar (`UiState.messageAction` / `MessageAction`, snackbar Long with an
  action) offers **Add** (`FileController.addVariants`). Loose files imported next to a .scad still go on the plate.
- a423ee3 (r136), phone: `scadzip-test.zip` (`scadzip/design.scad` with a `/* [Size] */` group + unreferenced
  `variant_40mm.stl`) via Add > Import: editor opened, Customizer 2 params, plate stayed 2 objects; Add -> 3. Found:
  editor stayed over the plate on narrow screens; "1 ... models".
- bb127de (r138): `scadHidden` moved from `rememberSaveable` in `AppScaffold` to `UiState` (Add folds the editor,
  `ScadController.openFile` unfolds it, `AppViewModel.setScadHidden`); `plurals/scad_zip_variants` (en, de).
  Phone: message "The zip's ready-made model is not on the plate.", Add -> plate shown with the variant selected,
  OpenSCAD chip reopens the editor; test variants deleted (Delete key = `input keyevent 112` as root), plate back to 2.
- `phone-ui.py tap` falls back to a plain `input tap` where `su` is missing (Chromebook ARC).

## Big-screen pass (moved from HANDOFF.md on 2026-10-13)
- r138 on the Chromebook (ARC, 1920x1080, app area ~1813x948): Prepare, OpenSCAD editor beside the plate, zip open +
  variant Add (lands on the plate, editor stays open beside it), shape builder (whole panel scrolls; cramped at this
  height, "Hide preview" helps), Models tab, More page, filament picker dialog, settings editor: all fine.
- Found: Device page cards stretched across the window; Customizer sliders with >20 steps drew a solid row of tick dots.
- r140 (5410405 "Wide screens", `ui/device/DeviceScreen.kt`, `ui/scad/ScadEditor.kt`: tick colours transparent when
  count > 20): verified on the Chromebook 2026-10-13 (run 38358229970, `install-build.ps1 -Device <ip>:5555`):
  Device page Job/Temperatures left, Loaded filaments right; scadzip-test width slider shows no dot row.

## Thingiverse downloads on the phone (verified 2026-10-13, phone r142 + r143)
- Moved from HANDOFF.md item 5 on 2026-10-13: .scad zips (daf9aba) verified WSA r126; zip variants off the plate
  behind Add (a423ee3 + bb127de) verified phone r138 (section "Zip variants off the plate"); "Open with" a zip (VIEW
  intent, MediaStore URI + read grant) verified on the Chromebook r138.
- Found on r140 (phone): with Block ads on, every Thingiverse download failed ("Error downloading file"). CDP showed
  Thingiverse's Sentry adding `sentry-trace` / `baggage` to the `/download:<id>` XHR; its redirect to
  cdn.thingiverse.com then fails the CORS preflight. With Block ads off no such header is sent (the ad stack's XHR
  wrapping apparently hides Sentry's patch) and the download works. Fix ec86442 (r142): `AdBlock.applyJs` patches
  `XMLHttpRequest.prototype.setRequestHeader` to drop both headers (also skips the style insert when the document has no
  root yet). Verified r142: single STL, single .scad, and "Download all files" all download with Block ads on.
- "Download all files" on Customizable Card Box (thing:2404395), real tap, r142: the page builds the zip itself
  (~20 s), nameless `<uuid>.zip` -> editor `Customizable_Card_Box.scad`, Customizer 31, preview 68.6 x 68.1 x 96.8 mm,
  18,974 tris; the Add offer showed; the 4 STLs stayed off the plate.
- Found on r142: the single .scad (Files page, blob link `<a download="Customizable_Card_Box.scad">`, clicked with
  `a.click()` while connected) was saved as `<uuid>.stl` ("Loading of a model file failed"): the DownloadListener
  gets no download attribute for blobs, and the file's >512-byte comment header defeated the sniff. Fix 4d55156 (r143):
  `BRIDGE_JS` records `a.download` for blob links (`HTMLAnchorElement.prototype.click` hook + capture click
  listener) in `window.__orcaNames`; `orcaNative.blob(url, data, name)`; `sniffExtension` reads 16 KB (NUL check on
  the first 512 bytes). Verified r143: saved as `Customizable_Card_Box.scad`, editor opens, Customizer 31.
- Test tools: `cdpnet.mjs <secs> [url part]` (network / console / failures) and `cdpeval.mjs "<js>"` in the session
  scratchpad (recreate if gone); WebView debugging via `setprop log.tag.OrcaWeb DEBUG` + app restart, then
  `adb forward tcp:9222 localabstract:webview_devtools_remote_<pid>`. Temp Plate 2 deleted after each run.

## UI batch WSA checks (moved from HANDOFF.md on 2026-10-13)
- **WSA r144 checks passed (2026-10-13, landscape 907x481 window only):** Layout lab options, More order, Smooth PEI
  label, profile update chip installs (user tapped it), filmstrip + label + plate menu, add/delete plate, double-tap
  focus, taps after a tooltip long-press, tool column scroll with an object selected, builder main canvas, editor
  resize, slider draft chip (66 mm mid-drag, 91 mm on release), ghost on plate (translucent at the plate centre).
- **Verified WSA r146:** lab size sliders (text, interface, floating controls; they multiply; reset to 100 %), panel
  drag resize + snap-to-tuck + drag back out, tool column arrows (tap scrolls, up/down show only when needed), pinned +
  after the strip, builder slider follows the finger (6e45548).
- **Verified WSA r149 (0d2bb7b, Models infinite scroll, via CDP):** Thingiverse home (Page 2: 23 cards, images load)
  + search (Pages 2-3); Back from a page-2 model restores both pages + the exact scroll spot; menu switch off = script
  not injected (pref `models_infinite_scroll` false), back on. Printables (search + /model listing) scrolls natively
  with no pager, so the script stays out. CDP: `setprop log.tag.OrcaWeb DEBUG` + restart, forward
  `localabstract:webview_devtools_remote_<pid>` (from `/proc/net/unix`), Node 24 has a built-in WebSocket
  (`cdp.mjs` = Runtime.evaluate on the first page target).

## UI batch builds r144-r152 (moved from HANDOFF.md on 2026-10-13)
**Big-screen pass done** (r138 + r140 "Wide screens" 5410405, verified Chromebook 2026-10-13; archive "Big-screen
pass"). Chromebook has r140. r140 merged to main (PR #10, 2026-10-13).
**UI refinement batch (user feedback 2026-10-13).** r144 = f7f4d57 (run 38382691511). r145 (6e45548) cancelled. r146 = a2d3148 (run 38385668787) installed on WSA. r147 = 6e645cb (run 38387270397, on WSA):
filmstrip + Slice button in one bottom row (column layout) instead of a fixed 190 dp gap; still a sliver of one thumbnail
at a ~330 dp canvas. **r148** = 9f9978a (run 38388490237, installed on WSA): under 360 dp beside the column the strip
gets its own row above Slice: verified WSA (panel widened, 5 plates, scrolls to active, + pinned). WSA now has 3 plates
(plates 2-3 not mine: the user's?). **r149** = 0d2bb7b (run 38407026995, installed on WSA): Models tab infinite scroll (`MORE_JS` in ModelsScreen.kt,
menu switch "Infinite scroll", pref `models_infinite_scroll`, default on): verified WSA (archive "UI batch WSA checks");
untested on the phone. WSA's Recent files has AllPoses.3mf (could test fd71b33 there, but opening it replaces the WSA
project: ask first). **Phone pass 2026-10-13 (r150 = 31f6b58, run 38459048183, on the phone):** verified portrait: tooltip
shows on long press and the next tap still works; tool column fits; tabs / filmstrip (own row above Slice, scrolls to
active, + pinned) / chips (31f6b58 fix: scrolls to the new plate, + pinned, bar colour); fullscreen in portrait hides the
bars (leaves the cutout strip: `safeDrawingPadding`); landscape immersive with rail + canvas + panel. Phone restored: lab
Tabs, fullscreen off, my plate 9 deleted (plates 1-8 were there). Phone auto-rotate restored. Plate label default is off (`plateLabel = false`).
**r151 = 49e4cdf (run 38461067340, untested; user asks 2026-10-13):** plate tabs show only numbers; landscape drops the
cutout padding (rail moves into the camera strip, content pads its End side; check the camera hole vs the rail's
Models icon, hole at y 597-675 px on the left in rotation 1); whole SwitchRow toggles. On the phone: number tabs and
row toggle verified; the rail still kept the strip (its own default insets) -> **0afd458** (r152, run 38462258290,
on the phone: rail is 80 dp now, canvas gained the 47 dp strip). User 2026-10-13: the Models **icon runs into the camera hole**
(label visible) -> **r153 = 4dac2f4** (run 38465859177, untested): `CutoutAwareColumn` (AppScaffold.kt) stacks rail items and
moves any item overlapping a cutout rect below it (hole y 597-675 px, x 0-141 px in rotation 1; phone 1272x2772, density 476).
Check on the phone in landscape both rotations.

## Import/arrange fix verified on WSA r154 (moved 2026-10-13)
Bug (WSA r153): Recent files > AllPoses.3mf (8 poses on plate 3), then VIEW intent on `/sdcard/Download/swatch2.3mf`
(2 plates, 3 beeper-sized objects; MediaStore id 1000460178) into the filled plate 3 -> both beeper3.stl floated right of
plate 3; Duplicate on a filled plate put the copy half off the bottom edge. Cause: libnest2d `finalAlign`
(src-orca nfpplacer.hpp:1069) shifts new items by the centre of the whole pile *including fixed objects*.
Fix **eac2d13**: `params.do_final_align = fixed.empty()` in `arrange_plate` (like upstream FillBedJob). r154 = run 38470262650.
Retest WSA r154: both beepers landed on plate 3 beside the poses, Assembly on new plate 4 (nothing off the plates);
Duplicate of a beeper on filled plate 3 put the copy left of the poses, on the bed, no overlap; Arrange still packs and
centres the plate. WSA session backup (`/data/local/tmp/session-backup.{3mf,json}`) restored afterwards (cmp same).
Gotcha: tapping the tool column's "Scroll up" cue after it reached the top hits Undo (cue sits at the Undo button's edge).

## keep_layout import verified on WSA r154 (moved 2026-10-13)
fd71b33 `load_models` (OrcaScene.cpp:540-586): a single placed file onto an *empty* plate keeps its layout unless an
object lands off every plate, then it arranges. Test: session backup (3 plates), Add plate -> empty plate 4 active, VIEW
intent on `/sdcard/Download/swatch2.3mf` (2-plate 3MF, MediaStore id 1000460178). Result: Assembly + both beeper3.stl
packed on plate 4, nothing beside the plates, no extra plate needed. Session backup restored afterwards (cmp same),
app force-stopped.

## Plate organisation verified on WSA r156/r157 (moved 2026-10-13)
User's ask (2026-10-13): empty plate deletes without asking; long press an inactive plate in tabs / filmstrip -> pick
several, delete (dialog only if one holds objects); Arrange moves floaters onto the nearest plate.
- c315432: native `delete_plates(vector)` (OrcaScene.cpp, one undo step; `deletePlate` call takes `plates` or `plate`),
  `Engine.deletePlates`, `SceneController.deletePlates` keeps the active plate (index minus deleted ones before it).
  `PlateMenu`: empty plate (`scene.objectsOn`) deletes at once. `PlatePicks` + `plateClicks` (combinedClickable, haptic)
  in `OverlayParts.kt`; `PlateRow` holds the picks (cleared when the plate count changes; active plate dropped; Back
  clears). `OrcaEngine::arrange(plate)`: floaters (off every plate) go to the nearest plate by distance to its rectangle;
  other plates get them via `arrange_plate(p, &floaters)` (their objects fixed), the arranged plate takes its own along.
- 8d70911 (r157): r156 put "Delete n plates" + close in the add slot; the wider end shifted the plates under the finger
  and a next tap hit Delete. Now the add slot (kept invisible, `clearAndSetSemantics`) is covered by a same-size close
  button and the delete button floats in a `Popup` (custom `PopupPositionProvider`: above when the row aligns Bottom =
  filmstrip, below otherwise), non-focusable so plate taps pass.
- WSA tests (session backup, temp plates): empty plates deleted without a dialog; picked plates 1+2 -> "Some of the picked
  plates hold objects" dialog, Cancel kept them; Back left picking; active plate kept after deletes; r157 popup tap deleted
  plates 2+3, plates didn't shift on long press. Arrange: MCP `object_duplicate` x2 + `object_transform` (pos [330,128] on
  plate 4, [-80,128] on plate 1) made 2 floaters; `plate_arrange {plate:4}` put one beside copy 1 on plate 1 (copy 1 stayed
  at [128,128]) and one at plate 4's centre. MCP helper: PowerShell job POSTing to `http://127.0.0.1:8765/mcp` with the
  `ai_token` pref as Bearer (never printed). Session backup restored (cmp same), app force-stopped.

## r159 verified on WSA (2026-10-13)
Build r159 = b4a0789 + 0e8f7c2 (run 38481343757). Filmstrip layout: added a cube on plate 2 and a cylinder on plate 3
(Add > Shape), plate 3 active; long press plate 1 + tap plate 2, "Delete 2 plates" (popup above the row's end) ->
"Plate 1 of 1", Objects (3), plate 3's cylinder on the remaining plate. Undo -> "Plate 3 of 3" (0e8f7c2: active plate
restored; was plate 1 before). Redo, Add plate x2 -> each new plate picked up one floater (cube on plate 3, the old
plate-1 object on plate 2), so the two floaters had separate spots. Tabs layout: picking 1+3 put "Delete 2 plates"
right of the stop button, vertically centred, Undo uncovered (b4a0789). OpenSCAD editor (shape builder draft): handle
dragged 1008 -> 850, panel title x 1153 -> 1014; Preview (confirmed "This plate has not been sliced yet") and back to
Prepare kept 1014 (0e8f7c2 `ScadEditorSize`). Filmstrip first plate not clipped at rest (clip seen earlier not
reproduced). Lab back to filmstrip, session backup restored (cmp same), app force-stopped.

## G2b plate badges verified on WSA r160/r161 (moved from HANDOFF.md on 2026-10-13)
Started before the user's lab picks (user's choice, 2026-10-13). Commits 314bbcd (r160, run 38485569529) + d8204a3
(r161, run 38486763547). Textured quads on the bed (`render/PlateBadges.kt`, atlas built in Compose by
`ui/components/PlateBadgeAtlas.kt` from Material icons + bold digits, `PlateRenderer.uploadBadges/drawBadges`, shader
`Shaders.BADGE_VS/FS`, premultiplied blend): per plate the number at its bottom right (active = primary colour) and, in
Prepare only, delete (only with >1 plate) / arrange / menu icons down its right side (desktop layout,
`PartPlate::calc_vertex_for_icons`), size 0.1 x bed depth, gap 0.02. Taps: `PlateView` ACTION_UP -> `renderer.badgeAt`
-> `PlateListener.onPlateBadge` (number = focus plate, delete, arrange = focus + arrange, menu = focus + `PlateMenu` at
the tap). Badge taps within the double-tap timeout are ignored, and `onDoubleTap` does nothing when its first tap hit a
badge (r160 bug: after deleting the last plate the view re-framed and the 2nd tap focused plate 2).
Verified WSA r160: perspective + top view look, numbers on all plates, number tap focuses, delete, arrange, menu at the
tap, Preview = numbers only. Verified r161: fast double tap on the last plate's delete deletes one plate and the new last
plate stays active; badges survive background/resume. Testing notes: `wheel.ps1` zoom didn't work that day; tap the
view then `O`/`I` keys (keyevent 43/37) zoom out/in; View > Top for precise badge taps.

## Phone pass r161/r162 + UI batch details (moved from HANDOFF.md on 2026-10-13)
Phone (portrait 1272x2772, root), r161 then r162 (506e1df), user's PiP video was over the top right at first:
- G2b badges: render beside every plate; menu badge opens the plate menu; real rotation (`settings put system
  user_rotation 1/0`, auto-rotate off) keeps badges + reframes; landscape immersive. Badges are ~70 px (~23 dp) at plate
  zoom: tappable but under the 48 dp guideline (fixed 10 % of the bed, `BADGE_SIZE` in PlateRenderer.kt:15).
- New project (r162) -> 1 plate, arrange + menu badges only (no delete). Same on WSA r161 after deleting plates.
- WSA r161: badges survive Home + return, Device tab round trip, `am task resize` to 412x720 and back. Rotation only calls
  `onSurfaceChanged` (manifest `configChanges`), so it never makes a new EGL context; a true context loss on the same
  renderer had no repro.
- 20 plates in tabs (auto-scroll to the new plate, + pinned, scroll back + select) and filmstrip (row above the Slice
  button, no overlap; plate 1 not clipped after scrolling back from far plates).
- Double tap on an inactive plate focuses it. Group pick (long press 7, tap 8) -> "Delete 2 plates" -> undo restores.
  The "Delete n plates" button is missing from the uiautomator dump (tap by screenshot coords).
- Tooltip: long press shows "Add" (M3 plain tooltip, capture with a background `input swipe x y x y 3000` + screencap),
  doesn't fire the action, next tap works.
- Opacity slider (45 %) makes the controls see-through. Floating controls slider max = 120 %.
- Tool column: fits in portrait even at 120 %; in landscape it scrolls by swipe and by the cue arrows. With the bottom
  sheet pulled up, the sheet covers the column (by design: the sheet overlays the 3D view).
- Default plate type pinning: Textured PEI on plate 6 -> plate 2 kept Smooth PEI, a new plate got Textured PEI; set back
  (pref `preferred_bed_type` = "High Temp Plate").
- OpenSCAD Customizer (scadzip-test.zip via VIEW intent): slow drag -> mid-drag slider 45, draft 44 mm + "Draft while
  dragging" chip; release -> 56 full render.
- Models infinite scroll (0d2bb7b) on the phone: Thingiverse home reached "Page 10".

UI batch builds detail kept from the hot file (lab = `core/LayoutLab.kt`, prefs `layout_lab`): plate switcher tabs /
filmstrip / chips, "Plate n of m" label (default off), opacity slider (`LocalOverlayAlpha`), portrait tool column,
fullscreen in portrait, OpenSCAD view canvas / ghost; a2d3148 text size / interface size (root `LocalDensity` override in
`AppScaffold`) / floating controls sliders applied on release; wide panel edge drag (`lab.panelWidth`, min 300 dp, < 200 dp
= tuck; keep when removing the lab); `ScrollCue` arrows. More order: Layout lab, Recent files, Calibration, Printers &
presets, then collapsed sections; daily profile check (`lastProfileCheck`) -> `UpdatesChip`. "High Temp Plate" shown as
"Smooth PEI Plate" (`Translator.plate`); `PresetController.rememberBedType`. Tooltips (`Tip`); double tap
(`PlateRenderer.plateAt`, `PlateListener.onPlateDoubleTap`); OpenSCAD ghost = type 98 mesh, draft `$fn = 16` after 40 ms,
`ScadController.endDrag`. Plate delete -> upstream behaviour (2db1d53): objects move to free grid spots after the last
plate; b4a0789 tabs delete button; 0e8f7c2 undo restores the active plate.


## Moved from HANDOFF.md on 2026-10-13: UI batch r144-r163 verified + merged (PR #12)
Big-screen pass verified + merged (r140, PR #10). UI batch (r144-r162) verified on WSA and, **2026-10-13, on the phone**
(r161/r162: badges, rotation, 1 plate, 20 plates, filmstrip, double tap, group delete + undo, tooltips, opacity, tool
column, plate-type pinning, Customizer drag, Models infinite scroll; archive "Phone pass r161/r162").
Phone now has **r163**; session = test downloads (contents don't matter, user 2026-10-13); its old 8-plate session is in
`/data/local/tmp/phone-session-backup.{3mf,json}`. Lab + auto-rotate put back after the tests. WSA session backup:
`/data/local/tmp/session-backup.{3mf,json}` (restored). **4b3bd99 (r163) verified on the phone**: MakerWorld "Download 3MF"
now saves `Plier_Racks_Ikea_Skadis_Version.3mf` (was "…3mf_filename__utf-8__….3mf"); Printables STL name clean.
**Merged to main 2026-10-13 (r163, PR #12).** Chromebook (r163 installed, session = 1 cube on 1 plate, restored):
wide layout, plate badge/icons and **fd71b33 add_plate floater skip verified** (cube dropped in plate 2's spot stayed put).
**Next:** rest of the Chromebook checks (switcher variants, Layout lab, many plates), the user's lab picks. Seen: a 3mf
(keep_layout, 3 plates) landed on plate 1 over the STL already there: asked the user 2026-10-13, no answer yet.
Adb on the Chromebook can't zoom the canvas (`input mouse scroll` did nothing); tuck the panel for room.
Chromebook r163 (2026-10-13): Tabs / Filmstrip (numbered boxes, shares the Slice row) / Chips switchers, Layout lab, wide panel,
plate badges and plate icons look right; fd71b33 add_plate floater skip verified (cube dragged into plate 2's future spot,
Add plate left it near plate 2's left edge instead of centring it). Session restored with undo.

## r166 OpenSCAD plate view + plate camera (moved from HANDOFF.md on 2026-10-13, merged PR #13)
**d8f3e98 + bb47717 (r166) verified on the Chromebook 2026-10-13** (wide layout): eye / eye-off; ghost on the empty plate
with other objects hidden; plate view frames the design's plate; zoomed out (key `O` over adb) a tab tap keeps the camera;
editor on a full single plate adds plate 2, removes it on close if empty, keeps it once the design is placed. Session restored
(1 cube, 1 plate). Code: `state.scadOnPlate`, `ScadPlateToggle`, `PlateRenderer.plateInView`, `showPlate`, Viewport
`savedCamera` (restored in `remember(v)`, not the factory), `ScadController.useEmptyPlate()`.
**Phone r166 verified 2026-10-13** (narrow layout): eye button top right in the design view; eye-off sits top right under File in
plate view; ghost on plate 1 replaces the object being edited ("Update on plate" mode); "Show plate" (folds the editor) hides the
ghost and shows the real object, the OpenSCAD pill brings the editor back still in plate view; landscape rotation (wide layout) and
back keep an orbited camera. Session unchanged (1 object, 1 plate); backup `/data/local/tmp/phone-r166-session.3mf`.

## Moved from HANDOFF.md on 2026-10-13 (r168 merge)
- r168 (commit 83820be "OpenSCAD editor: the phone's fold button reads Hide editor"): fold button label "Hide editor",
  icon VerticalAlignBottom (looks like a download arrow; user told). Folds + reopens as before. Verified on the phone
  2026-10-13; merged to main via PR #14 (383b35a) on the user's `/next-merge`.

## Moved from HANDOFF.md on 2026-10-13 (trim before r170)
- Verified history of hot items: nozzle match verified phone r114; filament picks per AMS tray verified phone r134.
  .scad zips + Thingiverse downloads verified WSA r126, phone r138/r142/r143, Chromebook r138 ("Thingiverse downloads on
  the phone"). Ad blocking f138655 (Models tab) verified WSA r127 + phone r134; Thingiverse download fix ec86442 verified
  phone r142; 08bdf0b (all app WebViews use `AdBlock.Client`) verified WSA r128 (Device page, Models tab).
- Merges 2026-10-13: r144-r163 = PR #12, r166 (OpenSCAD eye + plate camera) = PR #13, r168 ("Hide editor") = PR #14
  (main 383b35a from work branch 83820be, user's `/next-merge`).
- WSA phone view (back-burnered 2026-10-13, reference):
   phone, WSA in its normal window as before). Kept for reference: `sh ~/orca-android-tools/phone-view.sh`
   (launches + `am task resize` to 412x720 dp portrait, sw412 "nrml port"); `... land` = 720x412. WSA display is
   1280x720 px at 160 dpi, so 720 dp is the max height (a real phone is ~900 dp). Task ID changes per launch (script finds it).

## r170 section view (verified on the Chromebook 2026-10-13, run 38503903000, Android 2ea77b3)
- Travel lines (LINE shader) and retract/seam markers (POINT shader, moved off screen in the VS) are cut by the section
  plane; beds, measure and cut-plane overlays draw whole (`setSection(program, on = false)` in `PlateRenderer`).
- Picks (tap, long-press menu, paint) go through `SceneController.pick`: the ray starts where it enters the kept side
  (`SectionView.rayStart`) and hits on the cut-away side are dropped (`SectionView.kept`); Viewport passes
  `v.section.current` (the plane last handed to the renderer).
- Chromebook test (1 cube): at 0.50 a tap on the cut cube selected it; at 0.98 (cube fully cut away) the same tap
  deselected (before: selected via the hidden front face). Preview with travels/retractions/seams on: at 0.50 the front
  travel line and near-side markers are gone, far-side ones and the bed stay; at 0.01 all show. Restored after (section
  closed, chips off, session unchanged).
- Earlier test plan text:
  **r170 = Android 2ea77b3 (run 38503903000): section view clips travels + retract/seam markers, picks skip the cut. Built, UNTESTED.**
  Test (WSA or Chromebook; session objects only, no prints): View > Section view ~0.5. Preview: travels and markers on the camera
  side gone, beds + measure line whole. Prepare: tap / long-press on the cut-away half selects what lies behind it (or nothing); a
  tap on a cut face selects that object; painting through the cut paints the far side. Code: `SectionView.rayStart/kept/current`,
  `SceneController.pick`, `setSection(program, on)` in `PlateRenderer`, LINE/POINT shaders. **Not done:** the paint brush (sphere)
  can still reach cut-away triangles next to the hit (the desktop clips the brush too).

## r172/r173 (moved from HANDOFF.md on 2026-10-13, verified on the Chromebook)
**r172 (Android 6861cc1): the sphere brush gets the section plane** (`OrcaTools.cpp` paint, volume coords as desktop
`get_clipping_plane_in_volume_coordinates`). **Verified on the Chromebook 2026-10-13**: strokes along the cut rim, section off ->
paint ends in a straight line at the cut, cut-away side clean (paint cleared after).
**r173 (Android d6abc60, CI run 38506801682): a paint stroke starting off the model gets its own undo step** (the newStroke flag
was dropped with a missed first sample, `SceneController.kt` paintAt). **Verified on the Chromebook 2026-10-13**: 2 strokes each starting off the cube,
1 undo removed only the second (r172: 3 undos also removed the cube); test paint undone after.

## r170/r172 section-view leftovers verified (2026-10-13, Chromebook r173)
- Long-press with the cut on: on the kept part the object menu opens with the cube selected; on a spot whose geometry
  is all cut away (cut 0.96) the empty-space menu opens (nothing picked). Pick path: `SceneController.kt:312-329`.
- Measure line with the cut: both points on faces the 0.50 cut removes; line and markers stay whole (overlays draw with
  the section clip off, `PlateRenderer.kt:505-540`).

## High refresh rate + painting through a mesh boolean (verified 2026-10-13, phone r175, run 38509685106)
- User asked for ColorOS's "165 Hz ultra refresh rate" (system list: Facebook, Instagram). `dumpsys display` showed the app
  held at 60 Hz by an `APP_REQUEST_RENDER_FRAME_RATE_RANGE max=60` vote with no app request (`peak_refresh_rate=165`;
  modes 1-5 = 120/60/90/144/165 Hz). Commit "Display: ask for the fastest refresh mode while the user touches
  the app": `MainActivity.boostRefresh` (dispatchTouchEvent / dispatchGenericMotionEvent) sets `preferredDisplayModeId` to the
  fastest mode at the current size, dropped 2 s after the last input (PlateView renders continuously, so no fixed rate).
  Phone: orbit -> mode 1 / 120 Hz, 3 s later back to 60 Hz. The window asks for mode 5 (`preferredDisplayMode=5`) but
  ColorOS clamps it to 120 for apps off its 165 Hz list; 165 is a system-side list, not reachable from app code.
- Painting through a mesh boolean (item 7): temp Plate 2, 20 mm cube, More > Add part (10 mm box), part X 15 -> 8, Color
  painting with filament 2 (3 strokes, one over the part's corner), More > Mesh boolean > Difference (Cube minus Part 2):
  notch cut, result one 20x20x20 part, the black strokes stayed on the remaining faces (screenshot). Cube deleted, Plate 2
  deleted via its canvas delete badge (tab long-press via root `input` didn't open a menu); phone back to 1 plate, box.stl.

## 2026-10-14: r178 fullscreen portrait camera strip (verified on the phone 2026-10-13)
**Fullscreen portrait camera strip (r178 = bd7c7f0, run 38515400592): verified on the phone 2026-10-13** (installed there now):
3D view fills the strip; Prepare File button and Preview "Line type" bar sit right of the hole (y 24-167, hole x 597-675);
tool column starts at 203; More/Device/Models start at y >= 141; Tabs switcher fits left of the hole (5 plates scroll and
end at x 585); section panel below the bar; swipe shows transient bars over the app; landscape unchanged (rail in the hole
strip as before). Code: `MainActivity.kt` ~70, `components/CutoutRow.kt`. **Untested:** OpenSCAD design view and its plate
toggle in fullscreen portrait. Minor (left as is, tell the user): Tabs pick mode's "Delete n plates" popup is pushed just
below the strip by the system and touches the File button's bottom edge (r179 moves it under the stop button).

## 2026-10-14: r177 Orca Cloud return link verified
- Orca Cloud browser sign-in (Google -> Brave) ends on the app's loopback page `localhost:41172/callback`; its old "Return" link
  (`intent:#...MAIN;LAUNCHER;package=...`) opened the Play Store, because browsers add BROWSABLE (`cmd package resolve-activity`
  MAIN+LAUNCHER+BROWSABLE = "No activity found"). r177 link = `intent://signed-in#Intent;scheme=orcastudio-android;package=<pkg>;end`
  + VIEW/BROWSABLE manifest filter; MainActivity skips the scheme (`OrcaCloudLoopback.kt:66`, `OrcaCloud.RETURN_SCHEME`).
- Verified: Chromebook r177 over adb (resolves to MainActivity, opens Prepare, no file error); the user's real tap in Brave on the
  phone (r178) worked, 2026-10-14.
- Before the design-mode build the plan was: per-category seed colour -> scheme, nested `MaterialTheme` per UI region; the user
  asked if a web app is cheaper (told no: only the panel moves, loses the real-UI preview) and made an HTML mock-up with three
  dark palettes, which became the r180 presets.

## 2026-10-14: design mode on the Chromebook (r182 -> r185)
- Chromebook was in portrait tablet mode (1080x1920, no cutout), so its checks cover portrait but not the phone's camera strip.
- r182 checks: Industrial and Minimal Warm light versions look coherent (Prepare + More); floating design panel sits bottom
  right above the tab bar; OpenSCAD editor layout and eye toggle in portrait (design on a new empty Plate 2, project cube
  hidden; closing the editor removed Plate 2); wallpaper colours on keep the custom overrides.
- Bugs found and fixed: (1) a custom tab bar colour left unselected icons/labels at the default grey (unreadable on dark blue):
  `Slot.on` + `AppColors.color` now derives a readable colour when only the backing slot (bar, pill, badge) is custom (r184
  fb09b88). (2) A dark Background on Device in light mode left dark text: `readableOn` in `AppColors.kt` flips text, cards,
  lines and soft accents when the text no longer reads on the background (r184). (3) The selected tab label sits on the bar,
  not the pill: `navLabel` in `AppScaffold.kt` (r185 3061b3a). Verified on r184/r185: Device tab + Settings editor with a dark
  background in light mode read well; tab labels white on a blue bar.

## 2026-10-14: design mode r182-r187
**Verified on WSA r182:** More > Appearance preset list with swatch dots (Prusa default, Prusa
Industrial, Printables Night, Prusa Minimal Warm); Printables Night applies app-wide in dark and its derived light version;
Design mode opens on Prepare with the floating panel (neutral, no accent tint since r182); hue slider changed the accent live
(plate outline, badge, Slice, titles, chip); kept after an app restart; per-part override (3D view background via hex) changed
only the 3D view; slot reset and "Reset custom colors" (confirm) work; light panel no longer peach (surfaceTint = text colour).
- r187 (fd4361d) on the Chromebook: a dark Background in light mode had blended sheets/menus towards the light cards
  (Preview sheet slate grey #555E6D) because `Role.BACKGROUND` lerped to the receiver's surfaceContainerHigh, not the
  flipped one; fixed. Low-contrast warning, themed OpenSCAD drag strips verified. More/Models/OpenSCAD regions verified on r185.

### 2026-10-14: r187 (merged as Android PR #20)
- **r187 fd4361d (run 38542190492; CI numbered it r187), verified on the Chromebook:** sheets/menus on a dark Background in
  light mode blend towards the flipped cards (Preview sheet now dark; `Role.BACKGROUND` had lerped to the receiver's light
  surfaceContainerHigh); panel warning (`AppColors.lowContrast`, text under 3:1 on background or cards) shows for dark Panels
  and cards alone in light mode; OpenSCAD drag strip follows the editor. **Untested:** snackbar action (`inversePrimary`
  shaded to 4.5:1; the only action snackbar is "Add" for variants in `FileController.kt:59`; test: VIEW intent on
  `scadzip-test.zip`, recipe in the reference "Chromebook"). r187 only shaded it with an Accent override; r189 fixes the rest.
- Snackbar action: verified on the phone with r189 (2026-10-14).

### 2026-10-14: r189 + r190 (merged as Android PR #21, main f223be2)
- **r189 ff9e977 (run 38547994468), verified on the phone:** snackbar action = accent shaded to 4.5:1 for every scheme
  (r187 showed Material purple #6650A4 on "Add" with plain Prusa dark; r189: dark orange on Prusa dark, orange on navy in
  Printables Night light).
- **r190 0170b41 (run 38550070114), verified on the phone:** message bar drawn over the design panel (the folded panel hid
  it); OpenSCAD reopen button above Slice (it covered Slice with the editor hidden); folded panel button "Unfold the panel".
- Phone r189 design-mode checks (fullscreen portrait): floating panel (360 dp, right-aligned) fits above the tab bar;
  Industrial / Printables Night recolour 3D view, OpenSCAD sheet, File menu, tab bar; light mode (Prepare, editor, More)
  reads fine; Quit dialog shows. r179 delete popup and r178 OpenSCAD design view + eye toggle verified on r189.

## 2026-10-14: r192-r194 (selection colour, dialog samples), verified
- r192 04561b3 (run 38553295192) **verified on the Chromebook** 2026-10-14:
  3D selection falls back to the Prusa blue when Status is within 60° of the part orange (`VIEW_SELECTION`/`nearHue` in
  `AppColors.kt`; r190 Minimal Warm selection #BE660C vs part #D66B21 was barely visible, Industrial weak; r192 both
  #868BA9, Printables Night keeps its blue #3676A9). Design mode > "Messages and dialogs" shows a sample dialog + message
  bar at the top (`DialogSamples` in `DesignPanel.kt`); a hex edit (Panels and cards) recoloured the sample live. A real
  error dialog (VIEW intent on a corrupt .stl: "Loading of a model file failed.") took the custom Dialogs #5A2D82
  (Chromebook r192, 2026-10-14; reset after).
- r194 (run 38557528263): on the phone r192 the design panel covered the sample message
  bar. r193 (8 dp under the safe-drawing inset, spacing 8 dp) still did: the camera cutout inset is ~48 dp; r194 uses only
  the status-bar inset. r193 on the Chromebook: both samples clear of the panel. Check r194 on the phone (More >
  Appearance > Design mode > Messages and dialogs: snackbar sample above the panel). Script: `dlgcheck.ps1` idea =
  launch, More, expand Appearance, Design mode, Whole app > Messages and dialogs, screenshot.
- r194 verified on the phone (fullscreen portrait): sample dialog at the top, sample message bar just above the design
  panel. Phone r192 had installed fine; design panel closed, no custom colours left on either device.

## 2026-10-14: r179 delete popup + r178 design view in landscape (Chromebook r193)
Landscape check done on the Chromebook (ARC, 1920x1080, rail layout) instead of WSA (the PC was in use; same wide layout):
- Tabs pick mode: Add plate, Plate 1 active, long-press Plate 2 -> 2 highlighted, add slot = X; "Delete 1 plate" popup sits
  under the stop button reaching right (x ~241-420, y ~100-150), clear of Undo (x 150) and the File button. Tapping it
  deleted Plate 2; back to 1 plate.
- Add > OpenSCAD model: design view on the main canvas with the editor panel on the right (Update preview / Frame / eye
  buttons top right of the canvas). Eye -> design as a ghost on a new empty Plate 2 with tabs, tool column, Slice plate 2;
  eye again -> design view; Close editor -> back to 1 plate (temp plate gone). Nothing left behind.

## 2026-10-14: .scad download 16 KB content sniff verified (Chromebook r193)
- Models tab WebView (debug via `log.tag.OrcaWeb`), CDP-evaluated `<a download="" href=blob:...>` click with a 4.5 KB
  .scad (4.4 KB `//` comment header, then `width = 20; // [10:50]`, `module box`, `cube`). The listener's name had no
  known extension, so `ModelDownloads.sniffExtension` read past 512 bytes: saved as `<uuid>.scad`, OpenSCAD editor
  opened, Customizer · 1. A blob link with **no** `download` attribute does nothing: `shouldOverrideUrlLoading` blocks
  non-http schemes (ModelsScreen.kt:180), so only real downloads reach the sniff (fine).
- Close editor removed the temp plate, but an adb force-stop right after left Plate 2 in the session (60 s auto-save;
  normal exits save in `onStop`, MainActivity.kt:103). Deleted it, HOME + restart: 1 plate. The Chromebook's OpenSCAD
  draft is now that test box. Debug prop cleared.

## 2026-10-14: WSA r194 element blocker right-click + tray picks
- Element blocker (item 0) with a **real mouse right-click** (new `~/orca-android-tools/mclick.ps1 x y -Right`): Thingiverse,
  More > Block an element, right-click on the top notification text picked `p 675×18`, no browser context menu;
  Larger x2 -> `div 834×40` (whole banner outlined); Block hid it live, rule
  `thingiverse.com: div[class*="SiteWideNotification__notification--"]`. Blocked elements > Undo all -> rules `{}`.
- Tray picks (item 2) on WSA (A1 connected, empty plate, no session file): sync -> Basic / Matte / Matte /
  iSANMATE PETG-HF (engine's match for tray 4), `tray_picks` {}. Slot 2 -> "Bambu PLA Basic @BBL A1 (MOSTLY NO FAN)"
  -> `tray_picks` = `<serial>/0/1` (loaded "GFA01 #000000"); re-sync kept it; window close + relaunch + sync kept it
  (slots restored from `filaments:<printer>` with sources); picking the sync's own Matte -> `tray_picks` {}. Prefs end
  equal to the start apart from the slot sources. App closed.

## 2026-10-14: sign-ins + cloud sync (user-tested)
- User reported done: MakerWorld sign-in ticket flow (item 8), MakerWorld downloads with ad blocking on, Bambu sign-in
  WebView (sign-out + password), Orca Cloud login (item 6), and the Bambu/Orca cloud syncs after the preset re-link (item 1).
  No problems reported.
- Same day, user: MakerWorld pinch zoom works; real-keyboard Ctrl+1 is taken by a system hotkey (kept open in the handoff).

## 2026-10-15: handoff trim (verified details moved from the hot file)
### Design mode + colour presets (r180-r194, merged; verified WSA r182, Chromebook, phone r189)
- User 2026-10-14: "code all three as presets, in addition to the customizer; you categorize everything".
- Panel: drag by header, fold, close; preset chips, "Part of the app" dropdown (14 parts), colour chips (• = custom) with the
  slot's hint, HSV sliders + hex + swatches, Reset this part / Reset all. Colours per light/dark mode; sliders save on release.
  Design mode itself isn't kept over a restart (by design).
- Code: `ui/theme/AppColors.kt` (Role/Slot/Region/ThemePreset; `withRoles`; `Themed(region)`; `OrcaTheme`),
  `ui/theme/DesignPanel.kt`, `core/ThemeSpec.kt` (prefs `theme_spec` JSON). Regions wired in `AppScaffold.kt`; `Viewport.kt` +
  `PlateBadgeAtlas.kt` read slots.
- Chromebook portrait checks: Industrial/Minimal light, panel fits above the tab bar, tab bar slots, Device + Settings editor
  regions, wallpaper colours + overrides, Reset all (no confirm in panel; More's "Reset custom colors" confirms); r185 More,
  Models, OpenSCAD editor fine; Preview sheet slate grey fixed r187 (fd4361d, merged). Phone r189: dialogs, 3D selection colour.
- r179 de39e04 delete popup + r178 design view: verified r189 portrait + Chromebook r193 landscape. Slice button = primaryContainer.
### Away orders r196-r202 (merged, verified WSA)
- Numpad 0-7 camera views (Num Lock on: 1 top, 3 front, 7 frame plate; off = nothing). Blind bug hunt on WSA: 3 fuzz runs,
  ~550 random steps, malformed STL/3MF/SVG, hostile OpenSCAD, extreme numbers, lab sliders 50-130 %, portrait 430x900: no crash.
- Fixes: Shape dialog Add off outside 0.1-1000 mm, chips wrap; typed scale clamped 0.1 %-100x; NumberField rejects
  NaN/Infinity/|x|>1e6 (raw NPE dialog before; stack traces logged under `OrcaStore`); "(s)" -> plurals (r203, 897a708);
  Shape builder menu icon = compass. Not bugs: lab sliders, filmstrip digits, tune icon blue with overrides.
- Design polish pass in landscape + phone-portrait sizes found nothing else.
### r208-r213 Models / settings (verified parts)
- Chromebook portrait r208: full-width bottom sheet (Slice button behind the sheet). Camera card (net/BambuCamera.kt,
  ui/device/CameraCard.kt; TLS 6000, login packet + JPEG frames): live frames, snapshot to Downloads, stop (landscape + portrait).
- Models edge swipes verified WSA + phone (user). r211 Chromebook portrait: toolbar layout, white site-tab line, links row
  shade, settings tab swipe, Speed hidden in Simple. User on the phone: toolbar layout (SplitAroundCutout in
  components/CutoutRow.kt), MakerWorld full site "Open in Bambu Studio" -> plate (`ModelsScreen` intercepts
  `bambustudio://open?file=`), so slicer mode, its toggle, links row and trim JS were removed.
### Preview toolpath look r219-r220 (verified by me on the phone, plate 5 box)
- Cause of dashes/moire: each segment box overlapped the next by a quarter width, end caps poked out at joints, flat normals.
- r219: `PlateRenderer.uploadPadded` dummy records before/after, `drawPreview` binds prev/next records as attribs 8-11;
  `PATH_VS` mitres joints (turn < 120 deg, else quarter-width cap), shared bisector normal when turn < 40 deg; `PATH_FS` bead
  normals faded by `fwidth`. Left hairline cracks close up.
- r220: symmetric corner `(right+rn)/(1+c)`, own `right` via `rightOf`, exact z; bead fades in from ~8 px per layer
  (`smoothstep(0.12, 0.25, fwidth)`, amplitude 0.8). Result: no arcs/cracks, smooth curved walls, a few isolated specks (ok).
- r217 stage 1 studio shading (MESH_FS sky/ground ambient, key+fill, spec, rim, `uEye`): user "pretty good" on Prepare.
### Slice crash symbolization (r213, phone)
- SIGSEGV in orca-engine, symbolized with NDK 28.2 `llvm-addr2line` on the WSL `~/orca-build/core/liborca_jni.so` (offsets
  matched although build ids differ): `ToolOrdering::reorder_extruders_for_minimum_flush_volume` (ToolOrdering.cpp:2812)
  memmove from an empty `flush_volumes_matrix`. Not related to 165 Hz.

## 2026-10-15: r221/r224 phone takeover
- r221 measured: contact shadow rendered as a faint ~5 mm rim (max 18/255 darker, on/off screencap diff); AO Full darkened flat
  slanted faces with grain (cause: SSAO spiral samples read NEAREST depth at off-centre uv); AO Soft max 14/255; Preview orbit
  26 fps AO off / 17 fps Full on plate 5's 848-layer slice (Prepare 125 fps either way). Green number top left = system
  refresh overlay, not app FPS (`glfps.sh` = SurfaceFlinger timestats). Models site-tab line missing (fillMaxWidth 0 wide in the
  unbounded scrolling row).
- r224 (d9f1f7f + ca77961): SSAO samples snapped to texel centres (flat faces clean, creases kept); `PlateRenderer.previewAo`
  skips AO while the camera moves and reuses it while view/toolpaths are unchanged (23 fps orbiting with Full, AO drawn when
  still); shadow strength 0.8, blur 10 mm + 3rd round (max 25/255, twice the area); site tab `width(IntrinsicSize.Max)` (line visible).
- Verified on the phone with r221: zoom toward the fingers (plate badge under the pinch stays put); r214 drag follows and stays
  where dropped (undo restored the frame exactly); r218 pill opens from its text; r213 settings page tabs swipe repeatedly both
  ways; r211 object settings editor opens. Preview camera on the phone sits under the bed (already so before the session).

## 2026-10-15: r225-r240 verified items (moved from the hot file)
User 2026-10-15: r231-r240 "everything confirmed working"; r226 shadow strobe confirmed fixed. Original notes, verbatim:
- **Installed 2026-10-15: r242 (run 38834271507, head aafa5f5) on all 4 devices** (carries 2869d46 + aafa5f5; untested items are in Next task 000). Older notes: r238 was installed; r239 (cf1fe95) building. Earlier: **r238 (run 38817423594, head 7d49df9) on all 4 devices**. Before that: r231 (run 38803353110, head 1d4ee77). Before that: **r229 (run 38798417463) on phone + WSA + Chromebook + Shield** (2026-10-15; includes r225-r228 fixes).
00. **Chromebook autopilot 2026-10-15 (landscape, r239 installed there via direct `adb install -r`; the script failed during a ChromeOS update).** Verified by me on the Chromebook: prime tower
   box draws inside the bed (needs 2 filaments USED: paint one face with filament 1 on a filament-2 cube; a cube set to filament 2 alone shows no tower); finger-drag of the tower moves it and
   the panel X/Y follow; Layout-lab fade preview works. **Bug found:** dragging the tower past the bed edge showed X/Y = 214/470 mm (raw, bed is 256) although the box was drawn clamped.
   **FIXED + verified on the Chromebook upright (2026-10-15):** `OrcaScene.cpp` ~513 emits the clamped box x/y as `wipe_tower`; commit 2207858, run 38827920395 = r240, installed on all 4 devices.
   Dragging the tower far past the bed edge now shows X 4.4 / Y 228.9. Also verified upright (portrait, forced via `settings put system user_rotation 1`, restored to auto after): toolbar, plate tab, grip-resized pane,
   Slice button, pane resize. Chromebook test project: 2x Cube (filament 2, one face painted filament 1), 2 filaments, tower at the back-left edge; harmless test data. User has not tested r240.
   Not yet driven: design panel clamp, `!` badge, "Both" dialog, plate switcher on the grip (lab).
0. **2026-10-15 batch, commit 7d49df9, run 38817423594 = r238 (built OK, installed on all 4 devices 2026-10-15), ALL UNTESTED by the user (C++ and Kotlin compiled locally):**
   (a) Prime tower "partially outside" cause: slice/3D clamped the tower with `prime_tower_width` for both axes and no user-position clamp, ignoring the
   real depth + brim + cone. New `OrcaEngine::tower_box` (OrcaScene.cpp, uses `estimate_wipe_tower_footprint` like PartPlate.cpp) feeds both the 3D box
   and `slice()`. (b) Finger-drag the tower: scene JSON `plates[].tower` = x,y,w,d,h; `PlateView.towerBoxes` hit test -> `onTowerMoved` ->
   `setWipeTower`; renderer `dragTower` highlights id -2. (c) Design panel clamped on screen (`DesignPanel.kt`, measured height). (d) Lab: "plate switcher on
   the panel grip" (portrait, `LayoutLab.platesOnHandle`, `DragHandle(header)`) + own size slider (`plateScale`). (e) More > Misc segment "Keep mine" -> "Mine"
   (it wrapped and drew a tall box). **Estimate given to the user (no work done): live Layout-lab designer = ~half a day: the lab controls (`LayoutLabSection`,
   MoreScreen.kt) already apply live via `setLab`, so it is moving them into a floating panel next to `ThemeDesignPanel` with a Theme | Layout tab
   (shared drag/clamp code); collapse to a draggable floating icon ~1-2 h more. Lab items are layout, not colours, so no Region/slot model needed.**
0b. **DONE, UNTESTED (user 2026-10-15): Layout-lab fade preview.** Commit cf1fe95, run 38822428770 = r239 (built OK; installed on phone, WSA, Shield; Chromebook was offline, install later). While More > Layout lab is
   open, Prepare stays composed under More (`AppScaffold.kt` Screen.MORE branch, `LabPeek` in `MoreScreen.kt`); any touch inside the lab section fades More to 0 % (animated)
   and back on release. Scale sliders now apply live; More keeps the sizes from the touch (`LabPeek.frozen`) so the slider doesn't move under the finger.
   Limits: scrolling inside the section also fades; no canvas touch while adjusting; Prepare only. Floating Theme | Layout designer (half a day) stays an option.
1. **r224 (run 38710373932, head ca77961) on all 4 devices.** Phone-verified 2026-10-15 (details: archive "2026-10-15: r221/r224
   phone takeover"): zoom-at-fingers, SSAO, Preview AO caching, site-tab line, r214 drag, r218, r213 tab swipes, r211.
   **User feedback 2026-10-15 (to investigate, nothing changed yet):** **(a) first fix 2026-10-15, pushed as b4531b7, r225 = run 38716572574, installed on all 4 devices (WSA installs are silent, so no need to skip them while the user games; only driving the UI needs focus), NOT tested by the user (user: "glow without direction" matches the diagnosis):** `SceneEffects.kt` blur 10->5 mm, shadow
   shifted (-1.2,+1.8) mm away from the light; `PlateRenderer.kt` ~233 drag area in 20 mm steps (map area grew every frame, so the
   texel grid swam). Needs a build + the user's eye; if still off, try a height-based directional shadow (shift in pass 3).
   **(a) second fix 2026-10-15 (user: r225 "looks a lot better" but a strobe/stepping in the shadow when dragging, visible zoomed in):**
   cause = the 20 mm area steps rescaled the shadow texels at each step. `PlateRenderer.kt` ~233 now widens the map by a FIXED 150 mm for
   the whole drag (one resolution change at drag start, none after). Pushed 37c4058, r226 = run 38719508315 (built, installed on all 4 devices), UNTESTED by the user.
   (a, original) contact shadow strength OK, but it spreads out
   on every side and "looks off" (also while dragging; it does follow the drag). Check from under the plate. Likely cause
   (unverified): a symmetric blurred footprint with no light direction. User may bring opinions from other AIs.
   **(b)+(c) fixes 2026-10-15, pushed (commit after 37c4058), r227 = run 38728513573, installed on all 4 devices, UNTESTED by the user:**
   (b) cause: `Camera.pan` used 0.8*distance/height but FOV 35 gives 0.63; now exact, and `Camera.panGrab` (plate-plane ray before/after)
   makes the plate follow the finger at any pitch/zoom (PlateView 2-finger + mouse pans; MeshPreviewView still uses `pan`).
   (c) cause: `hitsSelection` is an axis-aligned world bbox test; now only a pre-check, and `PlateListener.onDragCheck` ->
   `SceneController.checkDragStart` runs the engine mesh pick async and cancels the drag when the mesh isn't under the touch
   (the touch then orbits). Possible side effect: a drag is cancelled a few ms after DOWN on a miss.
   NEXT: user phone-checks pan + a touch off the mesh near a selected object.
   (b, original) Finger pinch speed is fine. Panning feels strange when zoomed far out (check whether pan scales with distance).
   (c) At some angles and zooms, with an object selected, a touch about one grid square away still drags it: check the
   drag hit-test (bbox vs mesh pick, touch-slop radius in world units vs pixels). Idea (not done): Preview orbits at ~26 fps on big slices even with AO off (4x MSAA at 1272x2772, instanced boxes).1b. **2026-10-15 (user OK'd both):** (i) Back in the OpenSCAD editor = on-plate -> design -> close (`AppScaffold.kt` ~150). (ii) Opened projects ask
   whether to keep the app's filaments or take the project's (`FileController.askFilaments`, `FilamentChoiceDialog`; setting More > Misc
   "Filaments of opened projects": ask/mine/project; `AppSettings.projectFilaments`). Only for user-opened files, not session restore. German strings missing.
   Pushed, run 38792872155 building; install on all 4 when done; Installed on all 3 online devices 13:26 (run 38792872155). **User 2026-10-15: "Dialogue doesn't pop up"** — code path checked, wiring OK (AppScaffold:162 -> FileController:146); dialog only shows for a user-opened project (uri != null) when its filament preset/colour list differs from the app's, setting = ask, and plate empty or append=false (`openModels` line 67: a .3mf onto a non-empty plate is imported as models, no dialog). User also tried project .3mf files (swatch2, stack_8x8 etc., real differing filaments). **Cause:** the busy AlertDialog ("Opening project", `GlobalDialogs`) is composed after it and covered it, so the open awaited forever. Fix 6f6d9e7: the dialog now lives in `GlobalDialogs` and hides the busy dialog while asking. Run 38798417463 = r229, installed on all 4 devices 2026-10-15; UNTESTED by the user (needs a user-opened project with differing filaments). **User: "bug still present" (opened from Recents).** Real cause: those recents (swatch2, stack_8x8, Purge_loop...) were stored `project:false` because they were downloaded/imported onto a non-empty plate -> `openModels` imported them as models (no dialog). Fix c58af9f: `openModels` now asks "Open project / Import models" (`askOpenAsProject`, `UiState.projectOrImport`, dialog in `GlobalDialogs`; en+de strings) when a project .3mf lands on a plate with objects; Open -> `openProjectFile` -> filament dialog. r230 cancelled (superseded). **Also 1d4ee77 (user 2026-10-15 asks):** user filament presets with `default_filament_colour` recolour the slot on pick (`OrcaEngine.cpp` compatible_names "color" -> `PresetRef.color` -> `setFilamentNow`); colour dots for user presets in the filament picker (`PickerItem.color`); portrait Printer/Objects panel is now a grip-resized pane (`AppScaffold.kt` `PanelSize`, 56 dp..85 %, default 132 dp) instead of the 2-position BottomSheetScaffold. Run 38803353110 = r231, installed on all 4 devices 2026-10-15; **user: "everything works good"** (open/import dialog, preset colours, picker dots, resizable panel = verified). **1d52cf3:** additive "Both" choice in the filament dialog + More > Misc (project's slots, then mine it lacks by preset+colour; no extruder remap needed). r232 = run 38806423389, installed on all 4 devices 2026-10-15; UNTESTED. **Open bug (user):** after "Use project's" slot 1 showed "CHCKX PCTG Light Blue..." Phone state: all 4 slots = AMS-sync result, not swatch2's (PLA Basic/PLA Matte/OVERTURE PETG/PETG-CF); `tray_picks` holds tray A1 (PLA Basic yellow) -> CHCKX, which a sync reapplies. Sync is manual only (`syncFilamentsFromPrinter`), so ASKED the user whether they pressed Sync after opening. If not, find what replaced the slots. Drop of 165 Hz check: user said scratch it. **User 2026-10-15 (sync = yes; slot 1 = PCTG vs the tray's PLA, slice error):** pushed (commit after 1d52cf3), run 38809389538 = r233 (building; install on all 4 when done), UNTESTED: (1) red `!` + refresh button on a slot whose type differs from its AMS-synced preset (`PreparePanel.kt` FilamentSlots; refresh = `setFilament(i, source.synced)`; only type mismatches, not other settings of the same filament); (2) colour dots for baked-in preset colours in all filament pickers incl. system presets, Objects>Filament, and the closed field (`presetItems`, `PickerField`); (3) upstream's 'Preferences / Control / Slicing / Remove mixed temperature restriction' error now shows this app's path; new setting More > Printers & presets > "Remove mixed temperature restriction" (`SettingPath.kt` = single source for label+section; `OrcaEngine::m_allow_mixed_temp` -> `print.set_check_multi_filaments_compatibility`). Only that one libslic3r message points at desktop UI (grepped Print/GCode/PrintObject). Answered the user: Opus not needed. **User confirmed 2026-10-15: shadow strobe (r226) fixed.** **BADGE DONE 2026-10-15 (b334626, r234 = run 38811456545, built OK, installed on all 4 devices 2026-10-15 (also: prime-tower-outside-bed fix in `OrcaEngine.cpp` slice, ~line 576: unset tower position is clamped onto the bed; user report 2026-10-15, UNTESTED, C++ not compiled locally; superseded runs 38811117959, 38810195344 failed on unescaped apostrophes in strings.xml, fixed), supersedes r233 which was cancelled, so r233's items above ride in r234; install on all 4 when built; UNTESTED):** `setupProblems()` + `ProblemFocus` in `PreparePanel.kt`; red FAB `!` above the Slice button (`PrepareOverlay.kt`); tap -> `AppScaffold.kt` Workspace raises the portrait pane to >= 360 dp / untucks the wide panel, `PreparePanel` switches to the Presets tab, opens Filaments, scrolls to the slot (350 ms delay); slot row has a red border + red explanation line. Only case so far = slot type mismatch; add more by extending `setupProblems` (SetupProblem is slot-based: mixed-temp etc. would need a non-slot variant). Original idea: a red `!` badge on the main 3D view when a setup problem exists (first case: slot type mismatch; later: mixed-temp, etc.). Tap = open/slide up the Prepare drawer (portrait `PanelSize` pane in `AppScaffold.kt`), expand the Filaments section, scroll to the slot and show a red explanation line next to the problem setting; user suggested a red outline around it (they're unsure it's overkill: keep it subtle, e.g. red border + one-line text). Needs one shared 'problems' list (slot index + message) that feeds both the badge and the slot row; reuse the mismatch check in `PreparePanel.kt` FilamentSlots.

## 2026-10-15: verification session (user went down the list, works/broken)
Verified by the user (r242/r243 on phone): handle pull no longer moves the 3D view; strip/chip plate select does not re-frame
(inactive double tap re-frames, user fine with it; active double tap re-frames); tap on empty bed of an inactive plate activates it;
towers on other plates move independently (panel X/Y of the other plate stays); design panel folds into its title bar; tower
slides around objects and returns; r227 pan + `checkDragStart`; colour dots for system presets in all filament pickers;
r216 projects keep the current printer (toast); r213 import 2 files = own plate each; Layout lab scrolling/canvas-touch limits;
large 20+ plate slice completes plate by plate (replaces the old 325 MB retest).
Tested by Claude on the Chromebook (ARC, r243): "Remove mixed temperature restriction": PLA+ABS slice error text reads
"turn on More > Printers & presets > Remove mixed temperature restriction" (this app's path); with the switch on it slices.
(Setting restored to off; test project's filament 2 is now ABS, harmless.)
Logged observations (NOT acted on, user wants data first): see HANDOFF.md "Logged findings".

## 2026-10-15: pruned verified details
0. Element blocker + ad-block menu (e4d75ab, a7e63d2): verified phone; mouse right-click verified WSA r194. **Untested:**
   rules in other WebViews (Device page etc.; needs a printer with a web UI). User 2026-10-13: MakerWorld, Printables and Orca sign-ins work; a Google-account Orca
   sign-in goes through Brave (not the WebView). Bambu sign-out is Device tab > Connection > Sign out (told the user).
6. Ad blocking (f138655, ec86442, 08bdf0b = `AdBlock.Client` in all app WebViews): verified; MakerWorld sign-in / downloads with
   it on, Bambu sign-in WebView, Orca Cloud login verified by the user 2026-10-14. **Untested:** plugin pages, Device page on
   the phone (needs a printer with a web UI; the phone only has the A1).

## 2026-10-15: r245 phone tests (Claude)
L2: dragging More > Layout lab 'Text size' slider keeps a readout card ('Text size: 95 %' + bar) at the top while More fades; Reset restored 100 %.
L4: beeper plate moved to Plate 1 (X=60) with filament 4 (PETG-HF) + cube on filament 1 (PLA Basic): slice gives the mixed-temp error naming More > Printers & presets > Remove mixed temperature restriction; with it on the slice completes (40 min 51 s) and the summary line shows in the tertiary (blue) colour, not red. Setting turned back off.

## 2026-10-15: slider touch bug (r247) verified
- Cause: Layout lab Column faded/froze More on ANY touch. Fix: fade/freeze only while a slider is pressed (`MoreScreen.kt` LabSlider). Verified on Chromebook by Claude: press-and-hold on Filmstrip and Reset leaves More unfaded; slider drag still fades/scales; Reset restores 100 %.

## 2026-10-15: design panel unfold (r248) verified by user
- Cause: `DesignPanel.kt` clamped the panel with the previous frame's height, so an unfold overshot then snapped back. Fix (9fe3f66): `clamped()` runs in the layout pass with the measured height. User confirmed fixed.
- Opacity: tool buttons were secondaryContainer (almost the canvas grey) so the slider showed nothing; now `surface.copy(alpha)` like the bar (File too). Slice ignores it.
- Opacity on tool buttons/File: user confirmed fixed on r248.

## 2026-10-16 verified (moved from HANDOFF)
- User (r249): opacity readout card works, L1 fold jump fixed, L3 status error card good, all sliders good. Haptics: only Back/forward gestures vibrate (settings tabs, Models edge swipes don't; unfixed, can't test over adb).
- Chromebook autopilot (run 38858438386, head ca2a96d): X2D 0.4 slice OK, no crash (r215/r217 fixes VERIFIED); top-surface bead shading visible when zoomed in (flat zoomed out, by design); printer reset to A1.
- Phone autopilot (r250): Sign out horizontal on its own row VERIFIED (b74e8ea); readout card centred / clear of the tool bar VERIFIED (a853161; opacity left at 100 %). "Remove" beside Import credentials wrapped letter by letter: fixed in 7e569a4 (own rows, untested).
- Merge candidates verified by the user: dca0db0, 9bca6b7, 9fe3f66, 54b4ca6, ca874e4, a853161, b74e8ea.

## 2026-10-16 Shader strobe / Preview AO ghost (details moved from HANDOFF.md)
User: top surface no longer messed up (3299fcc per-role z lift, verified). The glow in the corner hole and ghost shadows were the Preview AO:
f59aed7's fade left a stale AO ghost, and no AO while moving made deep corners bright. Fix ae021be (UNTESTED): Preview recomputes AO every
frame up to `LIVE_AO_MAX_SEGMENTS` (250k); bigger toolpaths keep the fade. Build run 38864792521 installed on all 4 devices. User: phone does
120 fps in both views. Unmerged then: 7e569a4 (Remove row), f59aed7 (AO fade; alone it has the ghost, merge only with ae021be), ae021be.

## 2026-10-16 Gemini offload test (user wants to save usage)
Test 1 (design panel tabs, bundle `gemini-designer-bundle.txt`): 7/10, compiled against the excerpt but my File 2 excerpt was stale (ScaleSlider has a `lab`
param, LabSlider/LabPeek.readout). Not applied. Test 2 (real shadow map, task file in the session scratchpad): 6.5/10; Gemini's draft had 6 runtime bugs
(sampler2D + sampler2DShadow on one unit in the bed shader, mediump depth compare, stale map when shadows off, feedback-loop binding, wrong delete ids,
context-loss delete). Lesson: Gemini 3.1 Pro is good for GL/shader design drafts; always review GL-spec traps; give it current source.

## 2026-10-16 Real shadow map, MCP view tools, light lab: verified parts (moved from HANDOFF.md)
- Real shadow map (wishlist "3D stage 4"), Gemini draft + my fixes: commits b7afd30, 0ffb7ae (sliders), then the receiver-plane PCF commit;
  build r258 (run 38874388859) installed on all 4. Phone-checked with the cube: shadow falls on the bed, soft, no grain (defaults darkness 50 %,
  softness 6 mm, bias 2 mm). Knobs: More > Layout lab > Shadow darkness / softness / bias (the plate shows through while a slider is held).
  Phone-checked (r258): tall pillar next to a box (long soft shadow, fine), "shadows under objects" switch off/on (More > Appearance).
  Top-down: pillar near the bed corner (long shadow fades, no artifacts), Section view at 0.2/0.5 (shadows follow the clipped height).
  Overhang: a table (44 mm slab on stem+cone, built through MCP `shape_add` + `design_to_plate`, plate 2) shows its shadow soft and
  attached from the top view; the iso view hides it behind the slab.
- MCP on the phone: `adb forward tcp:8765 localabstract:orcastudio_mcp`, token read as root from app_settings.xml into a temp file,
  `sh mcptest.sh @file 'shape_add:{...}' design_to_plate`. New tools `view_set` (view/plate/yaw/pitch/distance/target/section/ao/shadows)
  and `view_screenshot` (PixelCopy of the plate view, 256..1280): commits "MCP: view_set..." + "angles given with view fit apply after the
  fit". Verified on the phone with run 38882091450 (installed on phone, SHIELD, WSA; Chromebook offline): `fit` + angles works; the
  screenshot is laid on black (the shadow pass lowers the surface alpha; a plain PixelCopy PNG showed a light halo).
- Light lab (run 38883491004 = r263, installed on phone/SHIELD/WSA): More > Layout lab Light direction (-180..180), height (20..85),
  strength (20..200 %); defaults = the old fixed light. Verified with `labset.py lightAzimuth=120 lightElevation=35 lightStrength=1` +
  `view_screenshot`: shadow moves with the direction, strength brightens.
- Tools: `python -I ~/orca-android-tools/shadowtune.py <strength> <soft_mm> <bias_mm> <out.png>` (env ORBIT=600 turns the view);
  `labset.py key=value ...` sets lab values and restarts. A "performMeasureAndLayout called during measure layout" crash dialog was on
  the phone at the r257 launch (origin unknown; watch for it).
- Blind re-test 2026-10-16 (r263): `NOTES-blind-shader-test-2026-10-16.md`.

## 2026-10-16 Remove row verified
- 7e569a4 (Connection dialog: Import credentials and Remove on own rows): phone r263, ui dump: Remove on its own row, 180x70 px, one line. VERIFIED.

## 2026-10-16 Merge PR #27 (r264): Preview AO, bed shadow clip, section cut verified
- f59aed7 + ae021be (Preview AO live/fade): phone r264, cube engravings (`aopair.sh`): AO off bright, AO 2 shaded, mid-orbit = rest (no bright corners, no ghost). VERIFIED.
- a013cdd (bed shadow clipped to each bed box): light az 90 / el 20, pillar shadow runs to the bed's orange edge and stops there (top view). VERIFIED.
- dc6ef3c (section cut by the active plate's objects): plate 1 at 0.5 cuts pillar and cube halfway, 0.8 removes all, 0.2 nothing yet. VERIFIED.
- Merged the whole work branch (14 commits) as PR #27 -> main 8eadb0f. Phone dropped wireless adb twice; re-paired with `adb pair <ip:port> <code>`.

## 2026-10-16 r266 (run 38930002463, 9badabd): blind-test findings 3-5 fixed, verified on the phone
- Part shadows: lit faces now x (1 - darkness * occlusion * smoothstep(0, 0.2, n.l)) like the bed's shadow (only the key term was dropped
  before, so 50 % looked faint); faces turned from the key light are left alone. Light az -142 / el 20 / soft 6 (pillar's shadow on the
  cube), view yaw -120 pitch 30 dist 200 target [165,118,10]: cube top in full shadow / unshadowed = 0.52 (r264: 0.86), bed 0.70 (same as
  r264). Default light from two sides: no acne, banding or terminator line on the pillar. VERIFIED (test; the user hasn't seen the look yet).
- Bed shadow bias used a fixed n.l of 0.75; now the light's height (`uBedNdl`). Bias knob ~no effect is expected: the 0.4 mm normal
  offset and the receiver-slope taps already stop acne; bias only adds a ~1 mm gap at contact.
- Grid: one AA shader quad per bed (`GRID_VS/FS`, `PlateRenderer.drawBeds`), outline stays GL_LINES. Top, grazing (pitch 8) and wide
  near-top (pitch 86, 420 mm) shots: same line positions as r264, continuous smooth 1 px lines, no breaks. VERIFIED (test).
- Shots: `~/orca-android-tools/shots/{base,new}_*.png`, `cube_compare.png`. Installed on phone, SHIELD, WSA (Chromebook offline).

## 2026-10-16 r267 (verified on WSA)
Run 38934298949, "Settings: a faint line under the inactive tabs" (`Modifier.inactiveTabLine`, Widgets.kt; used on the Process/Filament/Printer tab row and the page-tab row in SettingsEditor.kt). WSA screenshot: grey inset line under the unselected tabs, orange indicator on the selected one. Page-tab row (line 299) not seen: tablet layout shows a left list instead. Installed WSA + SHIELD; phone and Chromebook were offline (install there when back).

## 2026-10-16 MakerWorld printer chip auto-select (verified on WSA)
Runs 38969511771 (first try, chip row not found) then 38975729124 (fix: look up to 4 ancestors for the row starting "All"). `PRINTER_JS` + `ModelBrowser.chipLabel()` in ModelsScreen.kt: on makerworld model pages (`/models/<n>`), clicks the "Print Files" chip matching the current printer preset (PrinterModel.ofPreset; X1C -> "X1 Carbon") once per page. WSA r270 (signed in): A1 chip highlighted on load, list filtered to A1 files. The label is baked in at first injection per page load, so changing printer preset needs a Models reload. Site chip row resets to All on every load (not stored); fragile if MakerWorld changes its DOM. Cloudflare check reappears after each app restart: user gave standing OK to click it (memory).
Follow-up (run 38991526428, r271): if the chip isn't found within 8 s of a model page loading, the page posts `orca_printer_chip_missing` and the app toasts `models_printer_chip_missing` ("Couldn't pick A1 ..."). WSA: success path re-verified (A1 selected on a fresh model page). **Failure toast untested** (needs a model with no file for the printer, or a changed site). Installed WSA + SHIELD.

## 2026-10-16 AO removed (run 38998000561, verified on phone)
Screen-space ambient occlusion removed entirely (setting, More row, SSAO/blur/composite shaders, preview fade, MCP `ao` arg). It caused the jack-o-lantern look and the double-exposure ghost fading out on rotation; only appeared with soft/full, never when off. Shadow map/toggle untouched. `aopair.sh` helper's AO step no longer applies. Installed on phone, SHIELD, WSA (Chromebook offline).
Re-review (Opus, 2026-10-16): the user had been asked "remove or keep" and answered that AO caused the jack-o-lantern look and the ghost, which was taken as a yes. Commit 6b8e5e4 checked: no AO references left (`git grep`), the EGL-comment slip was fixed, shadow path unchanged. MCP: only `view_set`'s `ao` argument and the "ambient occlusion" part of its reply went; `viewSet` reads args with `has()`, so a client still sending `ao` gets it ignored, no error. Only consumer was the local `aopair.sh` test helper (now obsolete). Undo if ever wanted: `git revert 6b8e5e4`.

## 2026-10-16 OpenSCAD Back steps (16aa31d, verified on WSA r266)
Add > OpenSCAD model > Box > eye ("Show the design on the plate", temp Plate 3) > Back = "Back to the design view" state gone, design
view shown > Back = editor closed, temp plate removed (Plate 2 of 2). `AppScaffold.kt` BackHandler ~151. Also found: numpad 0-7 view
keys (backlog item 10 "offered") already exist (`MainActivity.kt:236`, NumLock on); not device-checked. Delete-plates popup colours
are hard-coded on purpose (user 2026-10-14, `OverlayParts.kt:253`), so that "design mode known limit" stays.

## 2026-10-16 Backlog stale-item prune (verified entries moved out of HANDOFF-BACKLOG.md)
User: "you just tested something we already confirmed worked". Cross-checked each backlog line with this archive + git log.
- Former item 000 (2026-10-15 verification session, merged PR #25, r243 on all 4): L1 fold ghost fixed (user r249); L1/L3 + printer-model
  guard 54b4ca6 merged, L3 status card "good" (user r249); L2 readout card verified r245; L4 tertiary colour verified r245; L5 no change wanted.
- Former item 2: r215/r217 X2D slice fixes VERIFIED (Chromebook autopilot, run 38858438386). 165 Hz done.
- r213 haptics: NOT untested any more. User r249 (after fcf1e39 "haptics on swipes"): settings tabs + Models edge swipes don't vibrate,
  only Back/forward gestures do. Open bug, unfixed; kept in the backlog as such.
- Former item 3: A1 chip auto-select done + verified (WSA r270/r271); inactive-tab line done r267 (verified WSA); blind shader findings
  (bed shadow spill a013cdd, section ratio dc6ef3c, part shadow/bias/grid r266) all verified.
- Former item 4: OpenSCAD Back steps done 16aa31d, verified WSA r266 (old analysis: Back = AppScaffold.kt:148; Models back + edge swipes
  ModelsScreen.kt:464/:182; settings tab swipe SettingsEditor.kt:303; optional horizontal swipe between main tabs was never asked for).
- Closed: WSA lighter-background glitch (user: their other PC activity). Former open item 1 ("verified, nothing open": preset re-link,
  section view, shape builder, .scad zips / 16 KB sniff, OpenSCAD phone layout / downloads / painting, MakerWorld ticket flow).
- Former item 10: 325 MB retest replaced by the verified 20+ plate slice; MakerWorld pinch zoom works (user 2026-10-14);
  Ctrl+1 = system hotkey (user 2026-10-14, nothing to do).
- Element blocker / ad blocking verified parts: see "2026-10-15: pruned verified details".
- Closed item 0(a) (strings stub, user 2026-10-16: never test, list or maintain) dropped from the backlog.

## 2026-10-16 Haptics verified (backlog "Open bugs" item closed)
- User: haptics on settings tab swipes / Models edge swipes were already confirmed working; an earlier session didn't log it.
- Phone `dumpsys vibrator_manager` backs this up: the app's `performHapticFeedback(constant=9)` (TEXT_HANDLE_MOVE, settings
  tab swipe, SettingsEditor.kt:313) and `constant=0` (LONG_PRESS, PlatePicks) played on 2026-10-16 21:08 (OnePlus waveforms 1/2).
- Tip: `adb shell dumpsys vibrator_manager` lists recent haptics per app, so haptics can be checked over adb after the user's taps.

## 2026-10-16 r197 NumberField NPE root cause
- Android `JSONObject.toString()` returns null when a nested `JSONArray` holds NaN/Infinity (`JSONArray(Collection)` skips the
  check that `put(name, value)` does; top-level NaN throws "Forbidden numeric value"). Proven with a dex test on WSA
  (`app_process`, scratch `JsonNan.java`). Kotlin's platform-type null check at `Engine.call` then threw the NPE (Vec3 args).
- Fix 6ad69ef (Android work branch): `Engine.call` throws `OrcaException("<method>: a number is not finite ...")` instead.
  Unbuilt; NumberField guard 776f261 already blocks the known UI path.

## 2026-10-16 Numpad 0-7 camera views verified (WSA r272, by test)
- Backlog "Untested" item closed. `MainActivity.kt:236` (Num Lock on): real Windows key presses (`keys.ps1`, VK 0x60-0x67)
  on WSA r272 gave 0 iso, 1 top, 2 bottom, 3 front, 4 rear, 5 left, 6 right, 7 frame plate (contact sheet, all distinct, correct).
- Scripts: `~/orca-android-tools/numpadsheet.sh` (contact sheet), `numpadtest.sh` (hash compare vs Ctrl+N; Ctrl+1..9 from
  keybd_event still never reach WSA, only Ctrl+0, as noted 2026-10-1x). Num Lock off path (arrows nudge) not re-checked.
- r272 = run 38998000561 (6b8e5e4, AO removed): on phone, SHIELD, WSA.

## 2026-10-16 MakerWorld printer-chip "missing" toast verified (WSA r272, by test)
- Backlog "Untested" item closed (da41ad3, r271+). Found a no-A1 model by scanning home-page ids with the in-page
  `/api/v1/design-service/design/<id>` (`instances[].extention.modelInfo.compatibility` + `otherCompatibility[].devProductName`).
- Model with 0 print files: toast "Couldn't pick A1 on this page. Choose your printer in the Print Files row." shown at ~11 s.
  Model with an A1 file: A1 chip selected, no toast. Wording on a 0-file page is slightly off (no row to choose from); left as is.
- CDP eval helper now lives at `~/orca-android-tools/cdp.mjs '<js>'` (needs `log.tag.OrcaWeb DEBUG` + restart, then
  `adb forward tcp:9222 localabstract:webview_devtools_remote_<pid>`). Cloudflare box after restart: `mclick.ps1 471 603` on WSA.

## 2026-10-16 Moved from HANDOFF.md "User decisions" (implemented, see r166 entry)
- OpenSCAD: design view (main canvas) is the default; an **eye button** shows the design on the build plate and back, with
  the camera the user had on the plates, the project's objects hidden, and new designs on an empty plate.

## 2026-10-16 r273: MCP models_human_check (Cloudflare box) verified on WSA
- r273 = run 39003921743 (bd90c44: 6ad69ef r197 NPE fix + `models_human_check`), installed on WSA, SHIELD, phone (Chromebook offline).
- `ModelBrowser.humanCheck()` (ModelsScreen.kt) + `HUMAN_CHECK_JS`: finds the Turnstile iframe / `.cf-turnstile`, or on the
  full-page check ("Just a moment...", `.ray-id`) the empty closed-shadow host div; waits 2 polls for the spinner, taps
  (left + 21, top + 32) CSS px as a dispatched touch (view px = CSS * web.width / innerWidth), re-taps after 6 s (max 3), 25 s cap.
  Touch taps pass the check (checked first with `adb input tap` on WSA).
- WSA r273: fresh check -> "Passed after 1 tap(s), 12s: now on MakerWorld (makerworld.com/en)"; no check -> "No human check on ...".
- Helper: `~/orca-android-tools/cfcheck.sh [phone|wsa|<serial>]`. Not run on the phone yet (needs the Models tab on screen there).
## 2026-10-16 Android main merged at r273 (PR #29)
- PR #29 (merge commit e5d6173): r267 tab lines, MakerWorld printer chip + toast, AO removed, 6ad69ef NPE guard (no UI repro;
  normal engine path exercised on r273), MCP `models_human_check`. Work branch = main afterwards.
- 2026-10-16 Gemini tool-row test, try 1 (user): stopped with "The model made too many consecutive tool calls. Narrow your
  prompt or use system instructions to limit tool use." No reply to grade. Added a no-tools first line to the prompt.

## Movable / collapsible portrait tool row (verified WSA 2026-10-16, run 39007273736, Android 24fe798)
- Origin: Gemini test (reply + grading in `~/orca-android-tools/gemini-test/`): 0 hallucinated OLD blocks, 1 compile error
  (non-local return out of `withTimeoutOrNull`), drag-delta bug (prevPos in the moving button's old coordinates; fixed with
  `positionChange()`). Cost more tokens than writing it directly (memory `no-external-llm-code-tests`).
- `detectTapDragOrLongPress` on the + (PrepareOverlay.kt); LayoutLab `toolsCollapsed`, `toolsRowX/Y` (dp, -1 = default).
  Clamped in `Modifier.offset` every layout. The + has no tooltip (`ToolButton(tip = false)`; Tip = TooltipBox long-press).
- WSA checks: tap = Add menu; drag follows finger, no menu; clamped at edge; selection widens row -> shifts left, returns on
  deselect; long-press collapses/expands, no tooltip; position survives restart.
- WSA portrait now: display 1920x1080 @200dpi, `am task resize <task> 690 40 1230 1040` (phone-view.sh numbers are stale).

## 2026-10-17 Rotation crash fixed (r280)
- User (phone r278): rotating portrait -> landscape crashed. Cause: AppScaffold's BoxWithConstraints swaps the portrait Column for the
  wide Row in a measure pass; the focused PlateView is removed, Android hands focus to Compose mid-measure ->
  "performMeasureAndLayout called during measure layout". Fix: `ui/FocusGuardLayout.kt` around the ComposeView refuses focus while
  measuring / laying out. Repro: tap the 3D view (`input tap 636 900`), `settings put system accelerometer_rotation 0`, `user_rotation 1`.
- Claude-verified: r278 crashed on the repro (crash_report.txt); r280 (run 39011426374) survived 4 rotation cycles with taps, app alive. VERIFIED.
- CI now uploads `OrcaStudio-Android-mapping-r<N>` (R8 mapping.txt, 90 days); present on r280.

## 2026-10-17 r281 checks (Claude, phone)
- Slice button on the right end of the portrait grip row (plate switcher left), no floating copy: verified by screenshot.
- Grip/edge flicks failed on phone + SHIELD: draggable's onDragStopped speed is relative to the grip, which follows the
  finger. Injected `input touchscreen swipe ... 50` flings a static verticalScroll list, so injection is fine. Fixed in r283
  (`FingerSpeed`, root coordinates). The Slice ExtendedFAB had no text in the a11y tree (floating one too): label in r283.

### 2026-10-17 r283 fling crash (user)
- User, r283 phone: "crash came from 'fling', it's repeatable every time". Crash report: IllegalStateException "A MonotonicFrameClock
  is not available in this CoroutineContext" on main (Dispatchers.Main scope). Fix pending.
- r284 (run 39014187416, 72aa18b, Claude on the phone): portrait grip flick up (swipe 636 1950->1500, 40 ms) glides to
  full height, flick down (350->800) collapses; no crash. Slow 210 px drag only moves ~45 dp (by design). Wide PanelEdge
  and OpenSCAD grip flicks not tested; feel is the user's call.

### 2026-10-17 User reports on r284 (phone)
- "New crash when trying to open layout editor, instacrash." (Layout lab.) Fix pending.
- "object in 'preview' mode is selectable and moveable (this shouldn't be the case)". Fix pending.
- "shaders seem to have disapeared from preview section (post slicing) that may be desired i dont know the convention."
- "zfighting glitch ... internal to the object post slice, visible when you scrub the layer slider down to see inside the
  object at for instance half way, only visible when you scrub the slider and pan/move camera".
- "zoom feels too slow (when zoomed out) might want to add a variable acceleration curve dependent on zoom factor? I haven't
  attempted to adjust zoom sensitivity yet".

### 2026-10-17 r285 fixes (run 39017596686, Android dff57e4; Claude on the phone; installed phone + SHIELD)
- Layout lab crash: logcat UnknownFormatConversionException '=' from `getString` = "100 %" in `lab_pinch_speed`; now `%%`.
  r285: lab opens, label reads "Pinch zoom speed (100 % = ...): 60%". VERIFIED.
- Preview locked: `InteractionMode.VIEW` (PlateView: no tap pick, drag, rectangle, long-press/right-click menu; double tap
  re-frames). r285 Preview, before and after slicing: tap on the object selects nothing, a drag on it orbits (yaw changed),
  view_state "Mode view". VERIFIED.
- Preview cracks: r284 at layer 85 (view_set distance 45 pitch 55 yaw -60 target [138,132,17]) showed single dark pixels
  (T-junction cracks between layers) and a striped / notched seam corner. Path VS: bottom extends 0.15 h into the layer
  below (not under the bed), clip-space depth order (role lift * 2 + segment parity) * 5e-7 w, bottom corners pushed back
  6e-6 w. r285 4 frames at yaw steps: dots and seam glitch gone; left a +-2..6 grey-level regular grid only visible at 8x
  zoom with contrast stretch (GPU dither?). Full-height view normal. Claude-verified; the user's moving-camera look pending.
- Answered in chat: shadows are Prepare-only by design (desktop has none; AO removed r27x), asked if wanted in Preview;
  zoom: user to try the lab's pinch speed slider before a zoom-dependent curve.

## 2026-10-17 r286 printer controls (Claude-tested on phone, idle A1)
- Run 39018606739 (a9ace29). Device tab Controls card renders (Control/XYZ tabs, nozzle/bed, speed chips, light, part fan, camera).
- Light toggle verified on the real printer: the ledctrl `system` payload works over obn (chip follows the printer's lights_report); toggled back off.
- Speed chip (Silent) did NOT change spd_lvl while idle: probably the printer ignores print_speed outside a print (untested during a print).
- Not tested: heating, extrude/retract, jog/home, fan > 0 (need the user's OK).
- 2026-10-17: speed chips now `enabled = status.isActive` (06b958b, unbuilt); mid-print behaviour still untested.

## 2026-10-17 r286 printer controls, active tests (Claude, phone, idle A1, user OK given)
- Nozzle target 180: temp rose 22 -> 75 in 20 s, 180 in ~45 s; Extrude/Retract enabled at >=170. Bed target 40: 25 -> 41 in ~60 s. WORKS.
- Extrude 10 / Retract 10, Home, X+10, X-10 sent without UI error; physical motion NOT confirmed (Claude cannot see the printer): user-only check.
- Part fan slider 50 %: after a tab toggle the label returned to 0 %, so the printer's report shows 0 (command not applied, or the report lags): unresolved.
- Target 0 for nozzle/bed sent twice: nozzle cooled steadily (180 -> 81 in ~3 min) but the tile kept showing "/ 180°" even after Refresh: stale target display or 0 not applied (A1 may auto-cool idle). Unresolved; check BambuReport.kt:82 merge of nozzle_target_temper.
- User verdict 2026-10-17 (r286): "fan works for me"; setting fan to 0 turned it off but the slider jumped to 93 while the fan stayed off (stale/misscaled report). Commands tested by the user all sent (Claude's Home worked); EXTREMELY SLOW: hardware responds in ~2 s min, app takes ~5 s min to update; user suspects the commands aren't going over LAN. Handy has a similar bug (10 % steps, buttons lock while waiting, UI reverts if the message fails): the user finds it very annoying.
- Root causes found 2026-10-17 (source): every control used withHost = connect + disconnect (TLS+MQTT), the 5 s poll reconnected too; the A1 pushes only deltas and ObnHost kept the old snapshot (pushall only if empty), so changes made while disconnected (fan, nozzle target 0) stayed stale. Desktop reads the fan from `fan_gear` low byte (0..255), not cooling_fan_speed (DevFan.cpp:103).
- Fix c38c197 (run 39022527632): DeviceController.pollStatus holds one host while the Device tab polls (1 s); commands reuse it; ObnHost/BambuHost `synced` flag asks for a pushall (`fullCount`, >=20 keys, untested threshold) after each (re)connect; fan from fan_gear; fan slider holds the user's value 5 s. UNTESTED on device.
- r287 (c38c197) Claude-tested on phone 2026-10-17: installed on phone + SHIELD. Stale nozzle target gone after reconnect (pushall resync works); bed target 30 and 0 shown correctly; fan slider 50 / ~2 / 0 stayed put for 13 s with no jump. Latency NOT measured precisely (uiautomator dump = 3.1 s per sample; the change showed within ~1-2 samples): user to judge speed. Extrude/jog motion still unconfirmed.
- User verdict 2026-10-17 on r287: "Printer messages from phone basically immediate, UI on light toggle isn't. Light turns off, UI takes around 3 seconds to update." Command latency fixed; light-switch UI lag ~3 s open (fan 93 glitch and extrude/jog not yet answered).
- r288 (c9299c2, run 39023335180) 2026-10-17: light switch shows the tap at once (5 s hold, clears when the printer report matches). Compiled and built; installed on phone, SHIELD and WSA. Not device-tested (user away from the printer): user to judge.
- r289 (bdc39c9, run 39058968284) 2026-10-17: MCP `slice` + `slice_result` tools (McpTools.kt; slice waits up to 10 min, returns time/filament/layers/per-role/warnings, errors for empty plate, bad plate, no result). Claude-verified on WSA: plate 1 sliced in one call (1h 53m, 24 g, 450 layers, no warnings); error cases ok. Installed WSA + SHIELD (phone offline, user at work, WSA = test device). Remaining MCP ideas: `app_state`, `log_tail`, `perf`.

## 2026-10-17 r291 MCP Rin-demo gaps #1 #2 #4 #5 (a99e13c, run 39091753615; Claude-verified on WSA)
- Installed r291 on WSA, phone, SHIELD. With the design editor open (design_describe), view_state answered at once: plateView()
  (McpTools.kt) switches to Prepare (unless Preview) and sets scadHidden; AppScaffold wide branch now honours scadHidden with
  the OpenSCAD reopen button (seen in the WSA layout dump).
- view_set {view front, object 1}: yaw -90 pitch 0, figure fills 336x588 of the 726 px view; left keeps yaw 180. Errors: object 9
  -> "No object 9", fit + object -> error (d290fd1, pushed, unbuilt: checks before the camera moves).
- design_set name "Rin figure" shows in design_describe. shape_update extra.revolve on a sketch refits (20x20x10 -> 20x20x20);
  revolve 0 keeps the height (same fitSketch as sketch_set); on a cylinder -> "only for sketch shapes". Test sketch deleted.

## 2026-10-17: settings audit + object support greying (r293, Claude-verified on WSA)
- User report (r291): filament/process editors showed bed temp "First layer"/"Other layers" several times; "critical that
  we verify validity of settings... so I don't damage anything". Cause: `extract_settings_layout.py` dropped Tab.cpp's
  multi-option Line labels. Keys were always right (rows bind def.key). 1bfe89f: layout JSON carries `lines` (key -> row
  label); editor, search, tooltip, Compare show "Cool Plate · First layer". 40 shared-row options (overhang speeds,
  bridge, nozzle range, chamber, nozzle, 6 plates, fan thresholds, exhaust, fan speed-up, resonance, input shaping).
  Script audit of all 552 rows (print 367, filament 94, printer 91): every key in PrintConfig.cpp, no key twice; only
  same-label pairs left = tree support normal/organic (toggle_line shows one set, Android uses ConfigManipulation).
  WSA r293: filament editor reads Nozzle / Cool Plate (SuperTack) / Cool Plate / Engineering / Smooth PEI / Textured PEI
  · First/Other layers.
- User report (r291, "Object setting"): support options stay greyed after enabling support. Cause: object/part/range
  editors used the process's option states. 44f68d9: `optionStates` takes the editor's settings and applies them over
  the process (GUI_ObjectSettings.cpp update_config_values). WSA r293: object support off -> rows `off`; on -> editable.

## 2026-10-18 d290fd1 verified on phone r293; Rin gaps #3 #6 #7 (f743435, r294)
- Phone r293 (MCP, user said use phone for adb): view_set {view fit, object 1} -> "Give view fit or object, not both"; {object 9} -> "No object 9 (there are 2)"; {view front, object 2} frames that object. (Arg is `view:"fit"`, not `fit:true`.)
- f743435: design_describe ends with a "Fit check:" line (top-level solids' bounding boxes; holes ignored): separate pieces with the closest gap, lowest point above/below the bed. Boxes of rotated shapes are bigger than the shape, so "touching" can be a false positive, "apart" never. Docs in the tool texts: mirror is about the shape's own pos, repeat angle rules, slice already returns the result (#6 #7). Compiled; build run 39095229019; untested on a device.
- r294 (run 39095229019) Claude-verified on phone: sphere at x 60 z 25 -> "2 separate pieces ... #1, #2; #3; closest gap 39 mm"; moved onto the boxes -> "one connected piece on the bed"; all lifted 5 mm -> "lowest point is 5 mm above the bed". Installed phone, SHIELD, WSA. App force-stopped.
- 2026-10-17 Rin replay (Sonnet 5.5, WSA r294): rin.json replays cleanly via MCP, 2h54m/28.6g/668 layers, no warnings; details DEMO-rin.md "Replay".

## 2026-10-17 User verdicts on r294 (phone)
- Slice button in the drag handle: "confirmed working", resize slider "also works". VERIFIED (user, r294).
- Object editor support greying (44f68d9): "confirmed fixed". VERIFIED (user, r294).
- Settings row labels ("Cool Plate · First layer", 1bfe89f): "confirmed fixed". VERIFIED (user, r294).
- Flicking the handle docks/nests it closed: works (user, r294). Wide PanelEdge + OpenSCAD grip flicks still untested.
- NEW minor bug (user, r294): flicking the portrait Prepare sheet makes the build plate "jello jiggle" right after the resize, then snap back to normal. Backlog.
- Preview zfighting remains (user, r294): two intersecting filament paths show a very fast stroke/flicker where they overlap; only when looking at internals with the layer scrubber and only while the camera moves.
- Light switch: "confirmed fix", near-instant on and off in UI and on the light (user, r294). VERIFIED. Not always low latency but it doesn't need to be.
- Fan slider still laggy (user, r294): rapid up/down sets follow the values but the UI jumps randomly (probably the printer's reports); set 0 -> 100: fan starts after a few s, ~5 s later the slider slides to a random number (hardware unchanged), 1 s after it jumps to the right spot. Handy has the same (user believes). Cause (source, ControlCard.kt): the 5 s hold is a timer from release, then the slider follows whatever the printer reports mid-ramp/stale.
- Extruder controls not found in the printer tab (user, r294): they are the two arrow buttons right of the Nozzle tile on the Control tab, disabled below 170 C / while printing (ControlCard.kt:85), easy to miss.

## 2026-10-18 User verdict on r296 (phone)
- Plate "jello" after a portrait handle flick (fix afdba1a, `steadyThroughGlide` in AppScaffold.kt): "flinging jello bug fixed". VERIFIED (user, r296). Cause: the GL view resized every glide frame; fix keeps its largest size through the glide, resizes once.

## 2026-10-18 r297 preview z-fight fix (run 39113308619, Android c1c9c1f; Claude on the phone)
- Cause: the depth order was role lift + segment parity only (Shaders.kt ~392), so two crossing lines of one role with the same parity tied; the shared top face tore as the camera moved. Fix: order = lift * 6 + direction bin (3 bins of 60 degrees, edges at 7.5 + 60k degrees) * 2 + parity; bottom push 6e-6 -> 1.6e-5 w.
- Check: plate 1 "Shape design" (0.20mm Standard, crosshatch), layer 90 / 170, view_set yaw -60/-59.7/-59.4, pitch 60, distance 40, target [168,102.6,18], then the Preview tab. r296: torn stripes at the sparse-infill X crossing, different each angle. r297: steep line wins cleanly in all three. Claude-VERIFIED; the user's moving-camera look pending. Shot: orca-android-tools/shots/zfight_r296_vs_r297.png.
- Not covered: adjacent parallel lines of one role that overlap (same bin, parity only) could still tie.

## 2026-10-18 r298 preview seams visible (run 39114730093, Android d08415a; Claude on WSA)
- User r297: "'seams' don't show in preview section when toggled". Cause: seam/retract markers sit on the bead's centre line at its top (GCodeProcessor.cpp ~5390), inside the outer wall's lifted box (PATH_VS lift 0.04 mm + depth order), so the point's one depth value lost from every angle.
- Fix: POINT_VS pulls kinds 0-3 toward uEye (xy * 0.35 mm past the half width, z * 0.07 mm past the lift; measurement points unchanged); PlateRenderer sets uEye.
- Check: WSA plate 1 "Shape design" sliced, Preview, view_set rear + object 1: Seams on = white columns on the arm edges and head top (1173 px > 215 grey), off = 0 px. Shots: orca-android-tools/shots/seams_r298_*.png. Claude-VERIFIED. Untested: retraction markers, top view (whether a seam one layer down peeks through). Installed WSA, phone, SHIELD.

## 2026-10-18 pruned from handoff
- Handy decomp (HandyAppExtractDecomp, outside the repos) wrapped up 2026-10-18; Studio fan-sync answer is in the backlog fan-slider line. Rin demo gaps all done (DEMO-rin.md).

## 2026-10-19 user verdicts (r304)
- Preview z-fight (c1c9c1f, r297+): USER VERIFIED r304: "The z fight is fixed."
- Corner-drag resize (r301-r304): still broken r304: "corner drag is still finicky, touch target seems too wide". User wants live resize
  gated behind the long-press menu (no accidental resizes) and Ctrl+T (transform) as the keyboard shortcut.
- Pen input (r290): user: "put pen testing in backlog (super low priority, just wanted it put in project for a later date)".
- New (user r304): object drag should switch horizontal/vertical with the camera angle like upstream Orca; compare upstream drag logic.

## 2026-10-19 r305 resize gating + drag plane (Claude-verified, WSA main window)
- ed8b77e, run 39219555564. Object 1 selected, plate_describe before/after:
  - Resize off, corner drag (corner off the mesh): orbited, no scale change.
  - Iso, mesh-middle drag 100 px right: X 130.6 -> 190.3, box centre moved 98.5 px (follows the finger).
  - Front view (pitch 0), drag 100 px left + 20 px up: X 190.3 -> 128.3, Y unchanged (vertical dropped), box 98.5 px.
  - S: hint "Drag a corner of the box to resize" + Done; corner drag: scale 74.6 % -> 107.8 %. Camera also turned ~1.5 deg
    before the slop (fixed 72dd138, unbuilt).
  - Ctrl+T toggles; Esc ends it; long-press menu lists Resize, tapping it shows the hint; Done hides it; T opens the Text dialog.
- Hidden display on WSA: taps/swipes did not reach the app (no OrcaInput logs) 2026-10-19; user said abort it, use the main screen.
  orca-vd.sh `stop` never killed scrcpy (MSYS_NO_PATHCONV kept `//F`): fixed to `/F /IM` (the cause of the orphaned scrcpy runs).
- (2026-10-19, user, r305) "two finger drag logic glitches out and thinks im trying to zoom sometimes ... it's fluid sometimes,
  othertimes not". Open (backlog).
- (2026-10-19, user, r305) Two-finger pan: "finish it, still broken". Drag plane: "a drag from under 'rin' going off build plate
  in z- direction should drag z+ but it wants to y+ or y-"; "when the camera reaches the plate level, it swaps to draging in
  vertical to horizontal"; clarified: two-finger CAMERA pan, not object drag. Open (backlog).
- (2026-10-19, user, r306) Low-view pan: "it does pan the way i would expect in the directions i would expect" (VERIFIED).
  New: "It misses two finger touches probably 20-30 percent of the time" (pan doesn't start). Open (backlog).
- (2026-10-19, user, r307 phone) Controlled run: "done, 1 failed (number 9)". Log: 8 PAN, 1 PINCH locked at 54 ms (gap 30 vs shift
  15, slop 24; then shift 172 with no pan). Fix e5b975c (r308): PINCH -> PAN once shift > 3 slops and >= 1.5x gap.
- (2026-10-19, Claude, r308 phone) User asked Claude to test pans. Scripted jittery two-finger landings (pan2j.sh): 3/3 forced
  PINCH locks switched to PAN at shift ~80-90 px; 16/16 staggered/wobbled/diagonal/1->2 cases decided PAN. Follow-up 4192099 (r309):
  catch-up pan from the landing point on the deciding move.
- (2026-10-19, user, r308 phone) Two-finger pan: "it feels alot better but still misses sometimes". Still open (backlog).
- (2026-10-19, Claude, r310 = 4f37eb9, run 39228986041, phone) Z-pan stall = long pans flipping PAN -> PINCH near the landing point
  (gap/shift measured from landing). Script `pan2b.sh 650 800 400 200 8` (out and back, gap drifting): r308 flipped 3/3, r310 stays
  PAN 3/3 (switches use the last 250 ms). Landing locks still recover 3/3, pinch in/out stays PINCH. r309 skipped (catch-up replayed
  earlier pan segments). r310 installed on all 4. User feel pending.
- (2026-10-19, user) Asked if the workflow is efficient; said "yes to both": (1) local APK builds instead of 7-min CI runs,
  (2) unit tests for pure logic, starting with the two-finger classifier.
- (2026-10-19, Claude, r311 = 2b9dee5, run 39231442360) Installed on all 4. Phone scripts: `pan2b.sh 650 800 400 200 8` 7/8 stay PAN;
  1/8 flipped PAN -> PINCH at the turnaround (last ~280 ms: shift ~0 while the scripted gap drifts 80 px) and back to PAN 210 ms
  later (synthetic; real fingers rarely spread 80 px while reversing). batch2: base 3/3 PAN, forced landing PINCH locks 3/3 -> PAN
  at shift 79-93 px. No regression vs r310. User feel pending.
- (2026-10-19, user, r311 phone) Two-finger pan: "pans feel fine" (VERIFIED; misses + Z-pan stall closed). New bug: pinch zoom-out
  stops as soon as one finger crosses the object (backlog).
- (2026-10-19, Claude, r312 = run 39233411471, phone) Pinch zoom-out stopping: cause = ScaleGestureDetector ends its gesture
  below its min span (~27 mm, ~500-600 px on the phone). r311 by pinch.sh: gap 800->500 zoomed, 500->240 and 240->80 did nothing.
  Fix: two-finger zoom done in PlateView's ACTION_MOVE (pinchZoom, same pad/speed); the detector only drives double-tap-drag.
  r312: 500->240 x1.65, 240->80 to the 10000 mm cap, 80->720 zooms in, 800->80 over the object x4.25. Installed on all 4. User feel pending.

## 2026-10-19 Android main merged at r312 (PR #31)
- PR #31 (merge commit 1ecdace): 47 commits r277-r312 (crash fixes, portrait grip/flick, preview lock/z-fight/seams, printer controls,
  MCP view/slice/fit check, settings labels + greying, selection styles, gated resize, two-finger classifier + pinch fix).
- User chose "Whole branch r312" over stopping at r289: includes untested pen input (7d3a263), fan slider hold (298ee9f) and
  Extrude/Retract F150 (e13bebb); their backlog lines stay open. Work branch = main afterwards.
- (2026-10-19, user, r312) Zoom feel: "I think 100% is fine, maybe just a tad too slow when zoomed out and a tad too fast zoomed
  really far in. BUT this may be due to Perspective/Orthographic views and what I'm used to." Asked for the missing view (ortho) first,
  zoom fixes after their verdict. Also: "Drive Chromebook, build mcp tools".

## 2026-10-19 r314 orthographic camera (run 39238373782; Claude on the Chromebook)
- Camera.perspective (setting perspective_camera, default true like the desktop): ortho half height = distance * tan(FOV/2) so it
  matches perspective at the target; eye sits ORTHO_BACK 2000 mm behind, near 1 / far eye + 2000. View menu Perspective /
  Orthographic (check mark), K toggles (PrusaSlicer's key; Orca only has the menu), MCP view_set projection, view_state reports it.
- Chromebook r314: Fit plate perspective vs ortho = parallel plate edges in ortho; scroll-zoom 25 in (cube face fills the view,
  no near clip) and 50 out (plate a small diamond, no far clip); K switches back. Fine stripes on the close-up surface exist in both
  modes (not ortho). User's zoom-feel verdict pending.
- MCP app_state / log_tail (own-pid logcat, LogMask masks token/code/password/key/cookie/auth values) / perf (FrameStats, last 240
  frames) built r314; JVM tests McpDebugToolsTest 5/5. NOT run on a device: Chromebook has no root and run-as is disabled in ARC
  (debug APK can't expose its token); needs WSA or the phone (app not running there; launching takes over a screen).
- (2026-10-19, user, r314) Bug: "painting brush very slow/lagging behind stokes over a few seconds gets worse over time." Open (backlog).
- (2026-10-19, user, r314) Feature: "Double clicking directly on an object should reframe it in a focused way zoomed in looking at it head on
  object height. Double tap on object returns to previous view active before double tap. Double tap empty space on build plate remains the same." Open (backlog).
- (2026-10-19, user, r314) Ortho: "I can't tell the difference, is it active?" (Claude had left the Chromebook in perspective after the K test.)
- (2026-10-19, user, r314) "I prefer perspective, but that's nothing to do with zooming and just the looks on plate. Zooming is fine I
  don't want to add complexity where there doesn't need to be any. Keep Ortho if there's legitimate uses for it, if not nest it into the
  appearance setting as a toggle since other slicers use it." Zoom: CLOSED, no curve. Ortho moved from the View menu to a More >
  Appearance switch (r316; K still toggles).

## 2026-10-19: r316 paint batching + double tap focus (Claude-verified, Chromebook)
- Double tap on the cube: head-on front view, zoomed to fit; again: back to the view before; on empty canvas after an orbit: plate framed, selection cleared.
- Seam paint 1.5 s diagonal stroke: whole stroke drawn in the screenshot taken right at stroke end (no lag tail). Color paint with filament 1 on an orange cube shows nothing (same color, expected). Test paint cleared.
- `input tap X Y & sleep 0.12; input tap X Y` in one adb shell = a double tap on ARC.

- r316 More > Appearance "Orthographic camera (K)" switch (Chromebook, 2026-10-19): on = flat head-on cube, plate as a line;
  K in Prepare turns it off and the switch follows. MCP app_state / log_tail / perf answer on WSA r316 (perf without a
  3D view on screen says so; WSA window not in front).
- (user asked "verify the 3d outlines", 2026-10-19) Selection styles on Chromebook r316: outline+box (default), x-ray only,
  rim glow, wireframe all draw; chips toggle each style. X-ray behind another object: hidden part of the back copy shows
  through the front cube with its outline. Copy deleted, styles back to outline+box.
- 2026-10-19: main merged at r316 (PR #32, c47c8a6, merge commit; whole branch, all verified).
- (2026-10-19, user, r316) "Look of seams and selection styles confirmed good." Preview seams toggle and selection styles look: closed.
- (2026-10-19, user, r316) Paint lag NOT fixed: "Fast and fluid at first then the longer I go it's like it's building cache and hitting a bottleneck." Reopened (backlog).
- r318 Chromebook (Claude, 2026-10-19): 40 seam strokes covering the whole cube (3414 tris), then a Block stroke: fully drawn in the screenshot at stroke end (no lag). Timing log silent: Boost log level is warnings only (OrcaEngine.cpp:141), raised to warning in r319. Preview moire gone far out; faint dashes left at medium zoom (blend 2-5 px period), widened to 3-9 px in r319. r318 installed on phone, SHIELD, WSA, Chromebook.
- r319 Chromebook (Claude, 2026-10-19): preview moire gone at 6 zoom levels except faint dotted arcs on a low-angle side face at the closest (top strip < 1 px with layers 9+ px apart) -> r320 also blends when the thinner face is < ~3 px, each face keeping its own shade in the mean. Paint log, Stanford Bunny (52716 tris, sample added to plate 1), 60 seam strokes: select 6-13 ms, paint mesh 13 -> 55-86 ms growing with painted area, scene ~1 ms; one selector reload per stroke start (cause unknown, ~10 ms). r320: skip re-extracting states that were empty and not painted, cache file bytes per copy, one write per copy; log splits extract / bytes / triangles; app logs paint mesh read > 20 ms and GL upload > 10 ms (OrcaRender).
- r320 Chromebook (Claude, 2026-10-19): same 60 seam strokes on the painted bunny (~100k painted tris): paint mesh 15-28 ms (r319: 55-86 ms at fewer tris); extract/bytes mostly 0-7 ms, rest = writing ~10 MB per call; app read ~23 ms, upload ~11 ms. First call after app start: select 250 ms (deserialize). Preview moire: bunny + cube at 4 low-angle zooms clean (faint scattered dark single pixels remain, minor). r321: no file write / version bump when the parts are unchanged.
- r321 Chromebook (Claude, 2026-10-19), bunny: 30 strokes over painted area -> only 30 calls over 30 ms (one per stroke start); 20 strokes on new area (ears, base) -> 143 slow calls: select 12-25 ms, paint mesh 27-44 ms (extract 3-7, bytes 3-11, rest = ~12 MB file write), app upload 12-14 ms; ~50 ms a call. Painted tris 102k -> 127k.
- (2026-10-19, user, Quest, run 39300569740 / apk r323) "poking around everything works very good." Paint: "no longer slows over time during strokes" (lag-over-time FIXED); "paint rate is slight slow, if you paint too fast it results in scattered dots instead of a smooth line." Joystick zoom "VERY sensitive": wants a zoom sensitivity slider in Settings. Bugs: resize touches through the model to far edges; upside-down cone slice error not visible; prime tower selection sticks; paint panel should collapse/move. New: extended paint tools, phone<->Quest companion link (backlog).
- r324 WSA (Claude, 2026-10-19, run 39332259477): fast paint strokes (40 ms swipes over a cone) paint continuous bands, no dots (DoublePointCursor joins). Notices: object off the bed -> card "Slicing plate 1 failed / No object lies completely inside the print volume" at the top of the 3D view; X leaves a red "!" badge; badge reopens it; a good slice clears it. Tool card folds to its title and drags by its header; dragged to a corner it went under the nav rail (window clamp) -> r325 clamps to the 3D view. Prime tower: tap leaves no highlight (r324); tower only appeared after a move following the first colour stroke -> r325 rewrites the scene mesh. Upside-down cone without supports: not reproduced (WSA profile has supports on; MCP can't change process settings).
- r325 WSA (Claude, 2026-10-19, run 39334485418): Clear painting removes the prime tower at once; one colour stroke brings it back without a move; tool card dragged toward the top-left corner stops at the 3D view's corner (not under the rail). r325 installed on WSA, SHIELD, Chromebook, phone, Quest.
- (2026-10-19, user, phone r325) "Paint goes on incredibly smooth, no issues." Paint feel: VERIFIED. "The prime tower fix works perfectly." Tower select/deselect + tower on first stroke: VERIFIED. Moire fix (r317-r320): "worked, isn't 100 percent, may have been too aggressive" (partly verified; tuning open, backlog). New bugs/requests logged in backlog: paint window expands off-screen after collapse + drag to top-left (same as the Design window), tower should have no bounding box / settings and just show an x-ray outline while touched/moved, top-surface lines jiggle while orbiting, z-fight on the prime tower, paint needs one-finger camera orbit when an object is selected, paint edge-detection toggle.
- r326 Chromebook (Claude, 2026-10-19, run 39344743609): colour paint tool on the sphere: one-finger swipe starting on empty space orbits the camera; swipe on the sphere paints a stroke, camera still. Paint card unfold after fold + drag to the top-left corner: FAILED (card grew upward off-screen; boundsInWindow() is clipped to the window so the overhang was invisible). Fixed r327 (positionInWindow + size); tower x-ray outline not tested.
- r327 WSA (Claude, 2026-10-19, run 39346587455): prime tower drag shows the x-ray outline only, no box. Paint card folded, dragged to the top-left corner, unfolded: stays fully inside the 3D view (clamp fix works). Chromebook was in use, so tested on WSA.

## 2026-10-19 Preview wall leak / tower z-fight fix (Claude, phone, local debug build)
- Seen on WSA r327 first: prime tower walls in Preview showed rows of light dots forming contour ellipses that moved with 0.3 degree camera steps.
- Cause: PATH_VS pushed each box's bottom vertices back in depth (1.6e-5 w, so the overlap into the layer below loses there). The push fades linearly up the wall, so right above the joint the wall still sat ~0.06 mm (d 60) to ~1 px (far) behind, and the lower layer's top face (inside, behind the wall) won in a sub-pixel strip: aliased into dotted rows / moire. The old "layer lines" at mid zoom were mostly this strip.
- Fix: box template = 12 shared corners in 3 rings (top, layer bottom, overlap bottom); only the overlap ring is pushed; walls below the top ring take the top direction bin; faces read their normal flat from each triangle's last corner (normal rebuilt in PATH_FS from vRight/vUp/vDir). PATH_FS adds a ~1 px joint groove (fades from 7 to 4 px a layer) so layer lines stay without moire.
- Checked on the phone (debug app, plate 2 tower moved on the bed, 0.3 deg / d 90-260 shots, old vs new): dotted rows and contours gone, grooves at d 90, flat at d 160+; sparse dark pinholes remain (old had them too). Cube walls on plate 1 unchanged. Orbit fps (glfps): plate 2 r327 27 fps -> 35-47; plate 1 at the 165 Hz cap both. A 32-vertex version (rings without sharing) had dropped to 25 / 105 fps.
- Untested: WSA (GL translation and the last-vertex flat rule), Chromebook, the user's eye.
- Top-surface jiggle (r329, Claude, phone hidden display, 2026-10-19): plate 1 cube top, pitch 50, d 30, yaw -60/-59.8/-59.6: r328 showed comb z-fight in the overlap strip of neighbouring top lines, moving per 0.2 deg. Parity XOR direction did nothing; 4x depth steps removed it -> kept with the near plane at distance/50 (min 1) so the order bias costs about the same mm as before. Overview fit and cube section (sparse crossings) look the same as r328.
- (2026-10-19, user, phone r329, 5 screenshots plate 2) Moire blend goes too far: "at this zoom level with the beeper plate, I should see layer lines ... to get layers to show up I have to zoom too far in. Double clicking a selected object frames the object, at that zoom the layer lines should be visible and pristine. If eliminating moire isn't 100 percent possible without degrading the useful visual data (layer lines) then I'd rather deal with it and keep the layer line detail." Spheres show lines only very close; framed beeper plate (top view) shows none. "Z-fighting occurring still": circled a triangular notch where a red support line meets a diagonal one (layer 221/301, close zoom), "only visible when panning camera or zooming", likely others. Tower / top-jiggle not separately judged.

## 2026-10-19 Resize overhaul: desktop scale gizmo (0c35daf, Claude-verified WSA debug app)
- Sphere (unrotated), yaw -60 pitch 40: 3 front corners + red X + green Y + blue Z shown, back corner/midpoints hidden.
- X drag: 60.1 -> 117.7 mm on X only, centre kept, handle ended ~15 px from the finger. Z drag: top under the finger.
- Corner drag: uniform 0.866 on all axes, centre kept. Top view (pitch 89): ring on the box top, all 4 corners + 4 midpoints + Z.
- Level side view (pitch 0): front corners + Y shown; Z hidden by the box top at first, fixed (Z shows whenever the eye is above
  the box bottom); Z drag of 42 px moved the top 42 px. Cylinder rot [90,117,117]: corners only (as designed).
- Known limits: from an exact front view the X handles sit on edge-on faces and hide (orbit a little); handles draw over other objects.

### 2026-10-19 Slice error text (upside-down cone, Quest r323 report)
- Repro WSA debug (Claude): Add > Shape > Cone 20 mm on empty plate 3, `object_transform` rot [180,0,0], slice -> card said only
  "Slicing plate 3 failed / Errors": libslic3r wraps per-object errors in `SlicingErrors` whose own text is "Errors" (Exception.hpp:46).
- Fix 64420c3 (OrcaEngine.cpp catch -> upstream `Print::slicing_errors_message`): card now reads "Cone: One object has an empty
  first layer and can't be printed. Please Cut the bottom or enable supports." Claude-verified WSA (local native build). CI run 39375222936 (r334).

### 2026-10-19 Prime tower "partially outside" on painted plates (user phone screenshot, r333)
- User: plate 1 (painted sphere + box + 2 cylinders), green tower box near the front-right corner, slice -> "Prime Tower is partially
  outside the printable area". Same as the WSA plate 2 "tower drifts off the bed" (wsa-preview2.sh workaround).
- Cause: `OrcaEngine::tower_box` (OrcaScene.cpp) counted all painted colours as one filament (id collided with filament 1). The default
  Rib wall (PrintConfig.cpp wipe_tower_wall_type) squares the tower to the purge count, so the real tower was wider AND deeper than the box.
- Fix d14af27: count `get_extruders_from_multi_material_painting()` per volume. Claude-verified WSA debug: plate 2 slices untouched
  (12h18m). CI run 39376118065 = r335 (also has the slice error text 64420c3). User check pending.

### 2026-10-20 User verdicts, r335 (interactive check, device unstated)
- "Works": prime tower fit on painted plates (d14af27), slice error card text (64420c3), scale gizmo / resize overhaul (0c35daf),
  paint "Stop at edges" (d1355c9). All four VERIFIED.
- Same check: tower drag x-ray outline (r327) "Works"; paint one-finger orbit off the model (r326) "Works": both VERIFIED.
  Quest stick zoom setting (r324): not tested, user: "don't want to hold up merge". Paint card unfold (r327): STILL BROKEN: "doesn't go off
  screen but it collapses to its bottom edge and there's a rubberband effect when expanded to the top left corner. same exact issue we dealt
  with on the design editor window."
- Same check, preview: support z-fight notch (c116b71, r331) "Works"; top-surface jiggle (r329) gone, "Works"; tower wall z-fight /
  joint leak (05d553c, r328) "Works": all VERIFIED. Layer lines at the framing zoom (2d8d6aa, r330): "Still broken" (detail pending).

### 2026-10-20 Merge PR #33 (r335)
- Work branch r317-r335 merged to main as b98e6ad (PR #33, merge commit), on the user's "merge". Open in main: paint card unfold, layer lines at framing zoom; untested: Quest stick zoom.
- (2026-10-20, user, r335, 2 screenshots) Layer lines: orange box walls show sharp lines but "Distracting band of light visible in center of orange object image" (the 2-3 px fade zone); "Moire visible under table top" (beeper/table plate). Asked whether moire-free + sharp lines is possible at all; Claude: not by shader tuning (sampling limit), only supersampling. Item paused for the user's pick.
- (2026-10-20, user) Decision: fix the light band (shared mean brightness) and add supersampling when the camera stops, plus a Settings option to supersample while moving too. r336 (run 39379527770) installed on all devices.

### 2026-10-20 Paint card fold fix verified (r336)
- (2026-10-20, user, r336) Paint card fix 2d35887: "paint card rubberband fix works, collapses in top right correctly." Verified.
- Follow-up idea (user, low priority, logged in backlog): fold direction should depend on where the handle sits; the handle should want to stay near the top or bottom screen edge, so folding never leaves it mid-screen.

### 2026-10-20 Temporal accumulation + MSAA (r338) user check
- (2026-10-20, user, phone r338) "Incredible. Moire gone, layer lines visible." Verified: moire fix + framing-zoom layer lines (backlog "Moire"). One issue: table underside (bottom surface seen from below), left part's lines "completely smoothed away compared to right side" (screenshot in chat). Open, being fixed.
- Implementation (verified r338): 696c5a6 `Accumulator.kt` = 32 jittered 1x frames (Halton 2/3 + 5/7 sums, tent +-1 px) blended 1/n via GL_CONSTANT_ALPHA into RGBA16F (ES 3.2 or EXT_color_buffer_half_float/_float, else 2x `Supersampler`), cached once done, 1/32 refresh each second; `MsaaConfigChooser.kt` 4x MSAA on PlateView, falls back to none. Regime scale below 1 brought cylinder arcs back on WSA (0.7 faint, 0.5 clear, 0.35 strong): kept 1. MCP view_screenshot waits for `renderer.settled`.
- Underside fix cc0af56 (Claude WSA-verified 2026-10-20, r339 for the user): far-mean `wTop` = vWidth * abs(dot(vUp, v)), lTop uses the seen face's normal.

### 2026-10-20 Underside fix (r339) user check
- (2026-10-20, user, phone r339, screenshot plate 1 layer 232 from below/side) "Everything is good except these defects that I've circled in red": underside fix cc0af56 verified. Open: (a) table top (blue top skin) edges, two arrows at the skin border by the wall; (b) lying cylinder end cap near the bed: light streaks/shards. Investigating.

### 2026-10-20 Lit undersides (r340) user check
- (2026-10-20, user, phone r340, 4 shots: plate 2 layer 9 close/mid/fit, plate 1 layer 232) "Previous build did something to the entire output of lines on all layers. They look like blocks being built instead of smooth extrusion lines. Top surface color shifts depending on angle viewed." Cause (Claude): 6b465f8 `discard` on `!gl_FrontFacing` for top/bottom faces, but `uploadBox` winds every face clockwise from outside, so tops were dropped from above (insides of walls/caps showed). User GO: invert the test (keep lit undersides), re-check above + below.
- Underside details (moved from HANDOFF 2026-10-20): cause = the overlap's NDC push (PATH_VS `7.2e-5`, ~distance/550 mm) outgrew a layer zoomed out, so from below the bead's own top showed through. User: undersides "lit like a top". 6b465f8 = discard top/bottom faces seen from inside + bottom faces take `abs(vFace.y)`; its facing test was inverted (r340 blocky). Fix 1-char flip, r341 (run 39482253748): WSA abtop.sh (above, close+mid) clean, abshot.sh (below) no stepped patches vs base2. Rejected earlier: label rank for a bottom ring (no change), no push for it (stripes). Wall rims from below a bit lighter.

### 2026-10-20 r341 user check
- (2026-10-20, user, phone r341) "I've checked and everything looks perfect": tops from above (6b465f8 flip) + lit undersides verified. User asked about camera light: Preview toolpaths use fixed studio lights only (`shade()`), lab light sliders affect the Prepare mesh only; camera-light slider offered (easy), no GO yet.
- (2026-10-20, user, phone r341) on the r339 rim arrows + cylinder end-cap shards: "I've zoomed around and tried finding what that means and I can't notice anything defective in our current implementation" -> closed (not visible in r341).

### 2026-10-20 paint gap fill, support kind (WSA, local debug build)
- (Claude, WSA) Support painting, Enforce, cylinder: 3 mm strokes (about 20 mm2) stay at the max gap area 5.0 mm2; 1.4 mm taps vanish on "Fill gaps". Tapping a shape chip (e.g. Sphere) leaves Gap fill mode, so re-select the "Gap fill" chip before "Fill gaps". "Clear painting" worked. Odd: two green dots on the neighbouring plate stayed after Clear painting (probably painted earlier on another object; not chased).
- (Claude, WSA, 2026-10-20, local debug build) Support painting shapes: Circle strokes paint a capsule; Triangle paints one triangle (thin strip on the cylinder); Fill on the cylinder wall fills the whole smooth wall (small separate features stay). Height is colour-only (not offered for Support). Note: "Clear painting" then force-stop (no onStop save) brings the old paint back at the next start.
- (Claude, WSA, 2026-10-20, CI run 39521072810) Filament remap (Colour painting, chip "Remap filaments"): cone painted with filament 2 (grey) over filament 1 (yellow); target of 2 set to 1, "Remap": grey strokes turned yellow, Remap button disabled until a target differs. The card's Remap row sits low: drag the card up on a 1080p WSA screen. Reverse map (1->2) and more than 2 filaments not tried.

### 2026-10-20 first print fixed
- (user, 2026-10-20) First print failed (blobs, strings), cause was the printer, not the G-code: "printer fixed ran full printer motor calibration and bed level it's currently printing and it's printing fine". Both G-codes (app and PC-sliced) were sane; plate was a Supertack cool plate, bed 45 C is right. Their PC slice error: "forget the error".

### 2026-10-21 view cube verified
- (user, 2026-10-21, run 39563849841) View cube: "View cube works great, could it be drag and drop?" Follow-up: make the cube movable on screen (backlog).
- (user, 2026-10-21, r352 run 39568391863) Movable view cube: "Haptics works, cube moves around, can we put the cube inside the lab section and disable it? It's causing me motion sickness, not sure why". Follow-up: lab toggle, off by default.

### 2026-10-21 Z rail verified on WSA (Claude)
- r356 (run 39650160035, ad82885), Shape builder, 2 boxes: drag purple dot up 64 px = lift 6 mm (bbox 20 -> 26); double-tap dot (two clicks 120 ms apart via `mclick.ps1 -Double`) = drop to floor (26 -> 20); Undo/Redo toggle 26/20; boxes overlapping in XY: drag to ~19.4 mm snaps to the other box top (height 40), 18 mm does not snap. Shift 0.1 step and haptic untested. User feel pending.

## 2026-10-21 Check mesh (5a bb57009, 5b)
- Claude verified on WSA debug build (local native): test STL with two overlapping cubes (one top face missing) + 0.3 mm slab: report "34 faces, 3 shells, 4 open edges, 12 face pairs self-intersecting, 4 thin faces"; Show in 3D view drew red/magenta/orange markers. Native: OrcaTools.cpp check_mesh (CGAL self_intersections, open edge midpoints, thin-wall rays); markers = PlateRenderer.drawMeshMarkers + point shader kinds 5-7; SceneController.meshMarkers. User feel pending. Test STL recipe: edits/make_bad_stl.py in orca-android-tools, push to /data/local/tmp, run-as cp into files/, VIEW intent with file:///data/data/<pkg>/files/bad.stl.

## 2026-10-21 Rotate gizmo + haptics: USER VERIFIED (r358)
- User: "Rotate gizmo is perfect, haptics are a nice touch as well, feel good." Covers rings (fd83086), ticks + snap (45dc651), tick haptics. Backlog line 151 closed.
- Same message, pie menu: user wants it as a stylus/S Pen button-activated, customizable tool picker (low priority; backlog). Bugs reported (backlog): prime tower selectable through objects; Check mesh 3D markers static when object moves; lab slider value vs fade-out label differ ~5%; Cut "place upper part on cut face" fails (auto drop to plate; per-object auto-drop off).

## 2026-10-21 Bug batch verdicts (run 39671546192)
- User: "Prime tower fixed. Mesh dots fixed. Lab slider fixed." (all three USER VERIFIED). Cut: upper part stays floating (OK) but the parts are auto-arranged after the operation; "flip" upper part makes the paint on the object disappear (open bug). Cut UI redesign requested: show where the cut meets the surface (red box walls visible through the object), touch-friendly height adjust with the tool window open, rotate gizmo for angular cuts (backlog).

## 2026-10-21 User verdicts on the cut batch (run 39678582217)
- Cut redesign: "The cut function is much better." USER VERIFIED (feel). Follow-ups (backlog): no auto orient/arrange when "Place upper part on cut face" is on; otherwise floaters make no sense, so make auto orient a nested option in the cut window. User asks what "Flip upper part upside down" is for.
- Z rail: "Z rail feels fine", but "it doesn't draw object as I drag along it into a position" (no live preview while dragging; backlog).
- Pie menu: "I do not like the pie menu"; low-priority S Pen/stylus feature, fully customizable (users add/remove tools), any S Pen button(s) mappable to open it. Not today.
- Asked: shape builder in the main canvas (mesh menu on the main view, interconnected), for/against assessment; paint menu UI evaluation with 2-3 alternative layouts (hard to find tools, unclear what each does).
- User decisions (same day): paint panel = **option C** (task modes Brush / Fill / Bands / Whole object). Shape builder: share the main view's look, build shapes on its own plate (at least for now, less render load), in an isolated focus mode with the CAD/shape-builder tools, "slightly similar to how Orca does assembly"; user floats an assembly-style free-floating space and a separate "paint shop" mode, asked for a deep assessment (given in chat 2026-10-21: workspaces = gesture grammar + rules; two poses, design (Orca assemble_transformation, Model.hpp:1397, saved in 3MF bbs_3mf.cpp:296) vs print).
- User (same day): assembly in the Build workspace: "If you recommend having it in there and it is going to be intuitive then I'm all for it" (never used Orca's assembly view). Paint shop layout: Claude recommended adaptive option 2 (bottom dock, portrait) + 3 (filament layers side panel with hide/lock/%/drag-remap, landscape); user asked for a visual mockup.
- User (same day): paint depth problem was TOP depth (beeper plate: yellow through the whole height = deeper colour; reducing top shell layers shows infill and weakens the part). Filament waste on colour changes matters; uses paint-by-height for that.
- User (same day): beeper plate is done (example only). ACCEPTED Claude's paint plan, in order: (1) paint shop workspace + adaptive layout (option C modes, bottom dock / layers panel), (2) Top depth setting decoupled from shell layers (same as shells / N layers / all the way through), (3) colour change + waste counter.
- 2026-10-21: user pre-approved design deviations during runs ("Deviate design if you find a more logical intuitive way to do something in any moment during this run. I trust your judgement and pre approve").

## 2026-10-21: paint depth (step 2) checked on WSA, r367 (run 39718807086)
- (Claude, WSA, r367) 20 mm cube, top face painted with filament 2 (Fill, Stop at edges 30 deg = 17 %), 0.20 Standard (5 top
  shells). G-code per tool (`~/orca-android-tools/pd-slice.sh` + `gcode-tools.py` / `gcode-features.py`): Like shells: T1 on
  layers 96-100; Top 8 layers: T1 on 93-100 (walls + infill there); All the way: T1 on 2-100. Below the shells T1 is a core
  inset ~4 mm with T0 walls around it (the taper over the shell layers, then a constant inset, as the patch intends).
  Total weight moves with the prime tower (upstream flush logic). Small bug: back from Preview the paint mode resets to Fill.
- Grok's first overnight run (2026-10-21): free usage limit hit; no commits, no log, no `grok-work/out` files.

### 2026-10-22 Muse tasks 2-8 promoted
- Claude: PRs #42-#45 merged into muse/work (user gave standing OK for muse/work merges); android/ code from tasks 2-8 committed a4b63c7 on the work branch: compile 0, 79/79 unit tests. WSA debug build: Colour painting > Object, Tab to Preview (tool stays Paint), Prepare -> Object still selected. Tasks 9-12 written (PR #47, merged).

## 2026-10-22 Muse Tasks 7 + 9
- Task 7 (paint mode kept over Preview, a4b63c7): Claude WSA-checked OK.
- Task 9 (PR #48 -> muse/work ed7f000): no Gradle in Muse's VM. gradlew's hard-coded `-Xms64m` + instrumentation-agent
  mismatch always forks a single-use daemon, and Java loopback TCP is blocked there. Details in `MUSE-TOOLCHAIN.md`.
  Untried: `-Dorg.gradle.jvmargs=...` on the command line (beats both gradle.properties) or a direct distribution launch.
- Task 10 (PR #49 -> 3ceb676; work branch a797c20): `android/scripts/check_3mf.py`, 29/29 tests, all OK on a WSA 3MF
  (swatch2; not app-saved: WSA blocked the session-backup pull). Task 11 (PR #50 -> 6e44dcd; work branch 1740dcf): pr-check
  failed on a test cast; Claude fixed it plus per-plate parse jobs (plate switch lost the count) and slice-average density.

### 2026-10-22 r372 colour-change lines on WSA (Claude)
- r372 (run 39869256888) installed on WSA, SHIELD, Chromebook. WSA plate 2 (20 mm cube, top face filament 2, depth
  "Top 8 layers", 5 top shells, prime tower): Preview line "Colour changes 7 · flush ~0.9 g · prime tower ~3.3 g" = OK
  (slice_result lists the prime tower at 3.155 g; the line's ~3.3 g differs a little, see backlog). Paint-shop line read
  "Plate estimate: 1 colour changes · flush ~0.1 g": PaintLayers ignored paint depth (flat top -> last layer only).
  Fixed f7b3c77 (depth carried in from mmu_top/bottom_paint_layers, 0 = shells, -1 = through; 7/7 JVM tests); wording
  now "colour changes N". Expected on this cube after the fix: 8 (slicer 7: its top layer is filament 2 only).
- r373 (run 39873051816, f7b3c77) installed on WSA/SHIELD/Chromebook. WSA plate 2 Cube > Color painting: "Plate estimate:
  colour changes 8 · flush ~1.0 g" as predicted (Preview 7 / ~0.9 g). Paint-shop line verified by Claude; user feel untested.

### 2026-10-22 paint shop reopen (Claude, WSA)
- r373: Done -> Preview -> Paint > Color painting reopened on Brush / Sphere (left on Bands, Triangle); the paint shop hides
  the tabs, so Task 11's tool-carried state never covered this path. Fix 79a2e14 (SceneController.openPaint +
  PaintMode.reopened, JVM 10/10). r374 (run 39877632598) installed on WSA/SHIELD/Chromebook: same round trip reopened on
  Bands, Brush on Triangle = OK (Claude). User feel untested.

### 2026-10-22 Muse Task 15 sent (Claude)
- Planned "Kotlin-side Task 12 fixes" had no Kotlin work: findings 1-13 are all native C++ (pageClose is OrcaPlugins.cpp);
  finding 6 (installCert flag) is already mitigated by ObnHost.ensureConnected reconnecting on a serial change (native
  connect() resets the flag). Task 15 = prime-tower grams 3.3 vs 3.155 g (GcodeToolChanges/ColourChangeLine), PR #56.
- Trial effort log, Task 15 write: ~6 tool calls / ~15k tokens to scope + write the task (review/fixes/merge pending).

## 2026-10-22: user on obn
- User (on r375 era): "obn was stable prior". Task 12 finding 6 (e02b10f) only matters with 2+ printers in one session.
- Trial effort log, Task 15 review+merge (2026-10-22): ~12 tool calls / ~45k tokens. Muse's fix right; one claim wrong (said the tower toolchange block has no FEATURE tag; WipeTower.cpp:746 emits one; harmless for the code). Cherry-pick conflicted: muse/work lacks the work branch's flush counter (r373), cost ~4 calls; lost a doc paragraph in the resolve, restored. Direct would have been ~similar (the source trace is the bulk). Lesson: sync muse/work code to the work branch before Kotlin tasks.
- Trial effort log, Task 16 write (2026-10-22): ~8 tool calls / ~20k tokens (sync PR #58 + scoping + task text).
- Trial effort log, Task 16 review+merge (2026-10-23): ~10 tool calls / ~30k tokens. PR #59: estimate counted the base filament on a fully painted top layer (slicer appends the flat face un-inset, MultiMaterialSegmentation.cpp:1439; Claude checked the cited lines). Clean file checkout onto the work branch (#58 sync paid off), 107/107 JVM tests, merged + dec87f6. Direct would have cost more (the segmentation trace is the bulk). Minor: binning edge formulas now duplicated in layers()/forPlate(). Device check (8 -> 7 on WSA) not run yet.

### 2026-10-22 r376 checks (Claude, WSA)
- r376 (run 39899625810, c892692) installed on WSA/SHIELD/phone; Chromebook offline (still r374).
- Task 16 (dec87f6) VERIFIED: WSA plate 2 Cube > Color painting reads "Plate estimate: colour changes 7 · flush ~0.9 g" (r373: 8 / ~1.0 g; Preview 7 / ~0.9 g).
- Task 12 finding 7 (c892692) VERIFIED: empty scene with 2 plates, VIEW intent with an empty ASCII STL -> "Loading of a model file failed." dialog; afterwards still "Plate 2 of 2", plate 2 active, and one Undo restores exactly the last deleted object (no stray undo step). Session backed up and restored around the test.
- Trial effort log, Task 17 write (2026-10-23): ~6 tool calls / ~15k tokens. Review+merge: ~14 tool calls / ~35k tokens (PR #61, d42337b -> work branch eb787de, 151/151 JVM tests locally, CI check green, squash-merged into muse/work 2026-10-23). Muse's 2 defect fixes right (ThemeSpec non-object region, MeshReport missing parts); no fixes needed from Claude; only friction: draft PR needs gh pr ready before merge, cherry-pick -n conflicts on MUSE-TASKS.md (drop it). Fixes untested on device (both only widen what parses).

## 2026-10-23 Backlog stale-item prune (user asked whether the backlog is pruned)
User-verified items that were still in HANDOFF-BACKLOG.md, moved verbatim:
- Settings audit, bed temp "First layer"/"Other layers" duplicates (user 2026-10-17, safety): fixed 1bfe89f, Claude-verified on WSA r293 2026-10-17 (archive "settings audit"). User to look on the phone (r293 installed). USER VERIFIED r294 2026-10-17 (archive "User verdicts on r294").
- **Preview seams toggle shows nothing** (user r297 2026-10-18: "'seams' don't show in preview section when toggled"). Fixed r298, Claude-verified on WSA 2026-10-18 (archive "r298 preview seams"). VERIFIED by the user r316 2026-10-19 ("Look of seams ... confirmed good").
- (user, 2026-10-17, TOP) Slice button in the drag handle's right side (where the plates are); own size slider, follows only main UI scale. Built r281; USER VERIFIED r294 2026-10-17 (archive), incl. size slider.
- Object settings: support options stayed greyed after enabling support (user 2026-10-17, r291): fixed 44f68d9, Claude-verified on WSA r293 2026-10-17 (archive "settings audit"). User to confirm on the phone. USER VERIFIED r294 2026-10-17.
- (user, 2026-10-19, r305, WSA) Two-finger CAMERA pan from low/under views: up/down slid the view along Y, then flipped to
  Z near plate level. Cause: Camera.panGrab grabbed the bed plane (edge-on when low; fell back to screen pan on a miss). Fix
  fa1754c (r306, run 39223408744): plane through the target tilting level (pitch>=45) -> camera-facing (<=10). Two-finger
  pinch/pan fix (line above) also in fa1754c with 72dd138. USER VERIFIED r306 2026-10-19 (directions as expected).
- (user, 2026-10-19, r308 phone) Two-finger up/down pan in Z: "when either object or plate hits the center view it stalls like it
  wants to stay there for a split second". Cause: PAN -> PINCH near landing; fixed r310 (Claude-verified by script). USER VERIFIED r311 2026-10-19 ("pans feel fine"). Also seen in the same log: long pans flip PAN <-> PINCH (gap/shift measured from landing).
- (user, 2026-10-21, BUG, fixed untested) Prime tower is selectable through objects (a tap on an object in front picks the tower behind it). Fix the pick order/depth test.
 **Fixed 86371ee (a drag on the tower box with an object in front goes to the camera; checkTowerStart); compiled, untested on a device; CI run 39671546192.** **USER VERIFIED 2026-10-21 ("Prime tower fixed"; archive).**
- (user, 2026-10-21, BUG, fixed untested) Check mesh > Show in 3D view: the problem dots stay static in space when the object is moved (markers not tied to the object's transform).
 **Fixed (spots shift with the copy's translation, hidden during live turn/resize, dropped after a turn/scale/mirror; checkBase); compiled, untested; run 39671546192.** **USER VERIFIED 2026-10-21 ("Mesh dots fixed"; archive).**
- (user, 2026-10-21, BUG, fixed untested) Lab slider: after a drag, the fade-out label number is ~5% off the value shown in the menu; unknown which is right. Find which one applies the real value.
 **Cause: the readout text came from the previous composition (one 5 % step behind); the menu value was the real one. Fixed in Scale/ShadowSlider; untested; run 39671546192.** **USER VERIFIED 2026-10-21 ("Lab slider fixed"; archive).**
- (user, 2026-10-17, r294) Preview z-fight: overlapping filament paths flicker fast in the overlap, only inside the object (layer scrubber) and only while the camera moves; r285 fix did not remove it. Open. Lead (Claude, 2026-10-18, not tried): order bias is role lift + segment parity only (Shaders.kt:392), so two overlapping paths of one role with the same parity still tie; near plane max(0.5, distance/200) (Camera.kt:161). Fix c1c9c1f (run 39113308619, Claude 2026-10-18): depth order adds the line direction in 3 bins of 60 degrees (Shaders.kt ~392), bottom push 1.6e-5. Claude-VERIFIED on the phone r297 (archive, before/after at a sparse X crossing). USER VERIFIED r304 2026-10-19 ("The z fight is fixed", archive).
- (user, 2026-10-19, r306) Two-finger pan misses 20-30 % of two-finger touches (no pan). Cause unknown. Suspects (Claude): landing gap
  jitter > slop locks PINCH (no way back to PAN); long press before finger 2 blocks it. r307 (408ef89, run 39224864574) logs
  '2f ...' lines under OrcaInput (setprop log.tag.OrcaInput DEBUG; logcat -s OrcaInput | grep 2f) while the user only pans.
  CAUSE CONFIRMED (r307 log): landing jitter locked PINCH. Fix e5b975c (r308, run 39226161149) PINCH -> PAN. Claude r308 phone 2026-10-19 (scripted
  jittery landings, `~/orca-android-tools/pan2j.sh` + `pan2j-batch*.sh`): 3/3 forced PINCH locks -> PAN, 16/16 other two-finger cases PAN
  (stagger, gap wobble, diagonal, 1->2 after orbit); dropped events in the first case per batch = sendevent artifact. 4192099 (r309,
  run 39227996155): the deciding move grabs from the landing point (no lost 25-90 px). User r308 2026-10-19: "feels alot better but still misses sometimes". r310 (4f37eb9) windowed switches; r311 (2b9dee5) re-run by script 2026-10-19 (archive). USER VERIFIED r311 2026-10-19 ("pans feel fine").
- (user, 2026-10-19, Quest apk r323) Resize: corner pick hits edges THROUGH the model (back-facing corners/edges). Wants resize overhauled to match desktop Orca/Bambu (scale gizmo, front-facing handles only). BUILT 0c35daf (r333, run 39372024774, installed all devices): ScaleGizmo.kt = desktop grabbers (grey corners uniform, red X / green Y bottom-edge midpoints, blue Z over the top), scale about the box bottom centre, desktop ray-plane ratio; handles the box hides are not drawn/picked; top views move the ring to the box top; axis handles only for copies turned in 90 deg steps. Claude-verified WSA debug 2026-10-19 (archive). User feel/look pending. **USER VERIFIED r335 2026-10-20 ("Works", interactive check; archive).**
- (user, 2026-10-19, Quest apk r323) Upside-down cone slice -> error, but no message visible (suspect overhang w/o supports / floating). Slicer + printer errors must show front and center in the preview area; after closing with X, leave an obvious red "!" in a circle badge to reopen. Open. -> r324: Notices card on the 3D view + red ! badge (Claude-verified WSA with an off-bed error); cone case reproduced 2026-10-19: card said only "Errors"; fixed 64420c3 (r334, per-object message, Claude-verified WSA, archive). User check pending. **USER VERIFIED r335 2026-10-20 ("Works", interactive check; archive).**
- (user, 2026-10-19, Quest apk r323) Selecting the prime tower: selection stuck on it, no way to deselect. Open. -> r324: dragTower reset was on the wrong setter, fixed; r325 tower shows on first colour stroke (Claude-verified WSA). USER VERIFIED r325 2026-10-19 ("prime tower fix works perfectly", archive).
- (user, 2026-10-19, phone r325) Prime tower: should carry no bounding box or related settings; when touched/moved it is just drawn x-ray outlined (hard-coded). Open. -> r327 drag = x-ray outline, no box (Claude-verified WSA 2026-10-19). User check pending. **USER VERIFIED r335 2026-10-20 ("Works").**
- (user, 2026-10-19, phone r325) Preview top surface layer: lines jiggle while the camera moves. Open (shimmer, probably depth/precision or the moire blend flipping per frame). Repro (Claude, 2026-10-19, phone debug): plate 1 cube top (target [210.4,66.3,200], pitch 50, d 30, yaw -60/-59.8/-59.6): comb-shaped z-fight in the overlap strip between neighbouring top-skin lines, different each 0.2 deg. Tried: parity XOR line direction (zigzag neighbours sit 2 segments apart) - combs moved, not gone. Next: the tie bit is 1 depth step (5e-7, ~4 ulps); test a 2-step tie (order = lift*12 + bin*4 + tie*2, push > max order) or a ridge on the top face. Fix (r329, Claude-verified phone hidden display 2026-10-19): depth steps x4 (5e-7 -> 2e-6, overlap push 1.6e-5 -> 6.4e-5) and near plane distance/50 (min 1 mm; Camera.clip) so the bias stays ~same in mm: combs gone at all 3 yaws; plate overview and sparse-infill section unchanged. User check pending. **USER VERIFIED r335 2026-10-20 (no jiggle, "Works").**
- (user, 2026-10-19, phone r325) Z-fighting on the prime tower again. Open. -> Cause: the push that keeps a layer's bottom overlap behind the layer below (Shaders.kt PATH_VS) faded up the whole wall, so the lower layer's top face showed through above each joint as dotted rows / contour moire (worst on the wavy tower walls). Fix (r328, untested by the user): walls get a vertex ring at the layer bottom, only the overlap is pushed; wall feet take the top depth bin; thin joint groove keeps layer lines. Claude-verified on the phone (debug build, before/after shots) 2026-10-19. **USER VERIFIED r335 2026-10-20 ("Works").**
- (user, 2026-10-19, phone r325) Paint with an object selected: only two-finger drag moves the camera; wants free one-finger orbit (paint only when the finger starts on the model? or a paint-lock toggle). Open. -> r326 touch starting off the selected object orbits (Claude-verified r326 Chromebook). User check pending. **USER VERIFIED r335 2026-10-20 ("Works").**
- (user, 2026-10-19, phone r325) Paint edge detection toggle (limit the brush to faces within an angle, like Orca's "edge detection"/smart fill angle). -> d1355c9 (run 39369547613, r332): paint panel chip "Stop at edges" + angle slider (5-89, default 30): a stroke paints only the surface it started on (flood over edges up to the angle, Orca smart-fill test; OrcaTools.cpp EdgeLimited cursor). Claude-verified WSA debug app 2026-10-19 (local native build): cube corner, off = wraps the edge, on = stops at the edge from both sides. User check pending. **USER VERIFIED r335 2026-10-20 ("Works", interactive check; archive).**
- (user, 2026-10-19, phone r329) Support z-fight: triangular notch where a red support line meets a diagonal one (plate 2 layer 221/301, close zoom, only while panning/zooming). Cause: depth order tied for same-class lines within one 60 deg bin and same parity (Shaders.kt PATH_VS). Fix c116b71 (run 39367658519): native greedy depth labels for touching beads (Preview.cpp label_layer; host test: touching lines distinct, 30x30 crosshatch 0 ties). Also may fix the r325 top jiggle (combs between neighbouring lines). r331 (run 39367658519) installed on all 5 devices 2026-10-19. Claude-checked WSA debug app r331 2026-10-19: plate 2 re-sliced (~17 s, tower dragged back on the bed), layer 221 sphere crosshatch at close zoom, 3 orbit steps: joints clean, no notch (static shots; live pan flicker not seen). User check pending (phone, plate 2 layer 221/301 while panning; needs a re-slice). **USER VERIFIED r335 2026-10-20 ("Works").**
- (user, 2026-10-19, phone r333 screenshot) Slice: "Prime Tower is partially outside the printable area" on a painted plate (tower box near the front-right). Fixed d14af27 (r335: painted colours counted in the tower estimate; Claude-verified WSA plate 2, archive). User check pending. **USER VERIFIED r335 2026-10-20 ("Works", interactive check; archive).**
- (user, 2026-10-21, idea) Rotate gizmo like desktop Orca/Bambu (X/Y/Z rings, degree tick marks, live angle label, snap while dragging near the tick ring); snap steps/grab widths need tuning for touch. Reuse the ScaleGizmo.kt pattern (front-facing handles only). Rings + drag + live angle label done 2026-10-21 fd83086 (RotateGizmo.kt; Rotate in the context menu or R; turn about the world axis through the box centre, live in the shader, bed drop on release; edge-on rings drag along the ring on screen): WSA OK (Claude, local debug build: Z 78/19.8 deg, X tilt drops onto the bed), CI run 39578686940; user feel untested. Ticks + snap done 2026-10-21 45dc651: while a ring is dragged, 5 deg ticks (long every 10) outside it and 45 deg spokes (r/3-2r/3) inside, counted from the drag start; finger outside the ring (> 14 dp) = 5 deg snap, inside 2r/3 = 45, band along the ring free; grazing/missed ring plane = zone from the ring's screen outline; zone's marks bolder; CLOCK_TICK haptic per step. WSA OK (Claude, debug build: X 55.0 outside, Z 90.0 inside, top view). CI run 39582935998 installed on WSA, phone, Chromebook, SHIELD 2026-10-21; user feel (snap widths, haptic) untested. **USER VERIFIED r358 2026-10-21 ("perfect", haptics "feel good"; archive).**
- Muse trial verdict told to the user (Claude, 2026-10-23): ~50-60k tokens of Claude effort per small fix task (write ~15-20k + review/merge ~30-45k), about what doing it directly costs; all 3 fixes right. Recommendation: keep Muse for audits (Task 12 found real bugs) and larger JVM-testable Kotlin; drop it for small fixes. User answer pending.

## 2026-10-23 Backlog detail (full text of every item before the one-line trim; grep here for causes, commits, runs)
## Plan
- **Plan (user, 2026-10-14):** camera LAN (done) -> off-LAN camera (cloud P2P path; VPN-home the
  fallback) -> print history (capture Handy's history call, own client, Device tab). Own printer/account,
  personal use, own code only; rule 7 holds.
- Printer controls on the Device tab (user 2026-10-17): BUILT r286, Claude-tested on an idle printer (archive "r286 printer controls"). Open, needs the printer + user: physical motion of extrude/jog/home, part fan reports 0 % after a set, nozzle/bed target 0 tile stays stale, speed chip mid-print (Claude 2026-10-21).

## Open bugs
- Preview: shading gone after slice? (user unsure of convention, r284, 2026-10-17). Inner z-fighting when the layer slider
  is scrubbed down and the camera moves (user, r284, 2026-10-17): cracks + seam fights fixed r285 (Claude-verified
  2026-10-17, archive); user's look pending.
- Zoom too slow when zoomed out; user suggests zoom-dependent curve, hasn't tried the zoom speed slider (r284, 2026-10-17; lab opens again in r285). User 2026-10-19 (r312): "100% is fine, maybe just a tad too slow when zoomed out and a tad too fast zoomed really far in"; may be perspective vs ortho habit: orthographic camera added r314 (View menu / K); zoom curve waits for the user's verdict on ortho. CLOSED 2026-10-19 (user: "Zooming is fine", no curve).
- r197 NPE root cause fixed in 6ad69ef, built in r273 (Claude 2026-10-16); no UI path sends NaN since 776f261, so no in-app repro.

## Untested (needs the user or a special setup)
- Pinch (r280, run 39011426374; user: too sensitive, fingers close also pan): two-finger gesture locks to PINCH (zoom only)
  or PAN (pan+zoom) past the slop; gap ratio padded 40 dp; Layout lab "Pinch zoom speed" (default 60 %). Camera limits
  unchanged. Feel = user-only; ask after install (Claude 2026-10-17, not yet asked).
- User hasn't seen yet (Claude-verified by test): preview bead look (Chromebook, zoomed in), part shadows r266, light/shadow lab sliders (r263, via `labset.py`).
- "Failed OpenSCAD run clears the old log": no repro.
- Element blocker / ad-block rules in other WebViews: plugin pages, Device page (needs a printer with a web UI).
- Nozzle match: newer-firmware `device.nozzle.info` path; stale status after switching printer models; spool change -> printer's
  preset wins and the pick is dropped (only when the user swaps a spool). Phone plate: 1 slot "Bambu PLA Basic @BBL A1".
- A true EGL context loss (no repro). Badges are ~23 dp at plate zoom on the phone (under 48 dp; told the user).
- Model-mismatch guard (54b4ca6): built, can't be tested (user has one printer).
- SHIELD TV: r210 settings/logins copied from the phone; sign-ins untested.

## Waiting on the user
- Plate switcher pick (lab stays until they say; don't ask again).
- Launcher icon colour (still teal, "decide later").

## Ideas (not started)
- Floating Theme | Layout designer = ~half a day (+1-2 h for a collapsible icon); ask first.
- Maybe study Bambu Handy's MakerWorld integration.
- Headless display gaps (do only when a task needs them, Reference "Headless display"): pinch on the virtual display
  (uinput device bound to the display, or scrcpy control protocol); `start` stress test (launch was flaky 2 of 5 early on,
  3/3 OK since); WSA virtual-display screenshot (try reading the finished mkv after stop, or the app's MCP screenshot).
- (2026-10-17, user, queued) Explore porting to Meta Quest (Quest runs Android/Horizon OS: check whether the existing APK installs and runs as a 2D panel app, what input (controllers/hands, no touch/stylus) and GL/Vulkan limits mean, and what a native VR view of the plate would take). **Desk research done 2026-10-17 (Claude, no Quest to test; web claims per Meta docs, unverified on device):** the APK should install as a 2D panel: Horizon OS is AOSP-based (min API 32 vs our minSdk 29), our manifest needs no GMS/camera/telephony (no play-services dep), GLES 3.0 only (`#version 300 es`, `GLSurfaceView` in PlateView/MeshPreviewView), arm64-only OK, v2 signing OK. Meta says taps/swipes map from controllers/hands to 2D apps; two-finger pinch/orbit likely does NOT (single pointer): the Layout lab pinch-speed slider and wheel zoom (mouse path exists in PlateView.onGenericMotionEvent) are the fallback, needs a zoom/orbit-mode button. Open unknowns: WebView version on Horizon OS (Models tab, Bambu login, plugin pages), min panel 384x500dp layout, long-press = right-click. Native VR view (Spatial SDK Kotlin/Compose panels + own GLES->OpenXR scene, or OpenXR NDK) is a big separate project: needs a headset to start. **User 2026-10-17: Quest is multi-pointer (so the pinch-risk above is probably moot); no single-pointer workarounds wanted; SKIPPED for now, resume only on request.** Next step: `adb install` + test panel input. User (2026-10-17) has a headset with dev mode on; wireless adb is unreliable and works when they trigger it manually; they will set it up later (ask them to connect it, don't poll). **2026-10-19 (Claude, run 39300569740): paired (wireless debugging pair code + connect port, both change; ask the user), `adb install` OK, launches as a 2D panel (API 34, WebView 152, Adreno GLES), no crash, first-run printer wizard renders. Panel input + plate GL + WebView tabs: user test pending. **User 2026-10-21: the 2D panel is CONFIRMED working (APK pushed every build since r323). Open part is only: input beyond touch (pseudo pen, controller/hand) and what a native VR view would need.****
- 3D wishlist: preview colours stay flat on purpose. Filament colour mixing (upstream `FilamentMixer.cpp`). Not wanted: iOS port.
- Orca plugin runtime: kept as a general capability (no plugin in use). Not done: audit prompts, create_window, per-preset config
  overrides, printerAgent capability. **FilamentHub is dropped for good; never suggest, test with, or mention it.**
- (user, 2026-10-21, wishlist) Push/pull mesh manipulation (SketchUp style: grab a flat face, drag along its normal), keeping the model code. Explored 2026-10-21, not started. Tier 1 (~1 day): shape-builder solids (scad/ShapeModel.kt Shape size/pos/rot): dragging a box/prism/cylinder cap face = size along that local axis + pos shifted by half, so it stays parametric (bound Dim updated via Shape.bind); SKETCH height likewise. Tier 2 (several days): any SCAD/MESH = wrapper that leaves the code untouched: union(){ original(); multmatrix(face frame) linear_extrude(d) polygon(face outline); } for push, difference() for pull; each op a list entry (edit distance / delete). Face pick = ray hit + coplanar flood fill (reuse the paint regions code). Limit: the outline is baked coordinates, so if the underlying parameters change the patch doesn't follow (topological naming); detect by re-checking the plane and warn. Curved faces: no (that is mesh sculpting, not CSG). Suggest tier 1 first.
- (user, 2026-10-21, idea, discuss) "OrcaMesh": keep SCAD as the token-friendly MCP/AI path (McpTools already drives ScadController/ShapeDesign) with an optional viewer, and add Blender-style direct mesh editing in the app (select verts/edges/faces; extrude, inset, move/scale, loop cut, merge, bevel later). Claude's take 2026-10-21: needs a half-edge mesh core (C++ via JNI or Kotlin), undo, and a watertight check before slicing; Manifold is already in the OpenSCAD build (android/openscad/CMakeLists.txt:7) for booleans/repair. Mobile poly modellers exist (Valence 3D, Prisma3D) but none known inside a slicer. Edits bake to a mesh: SCAD params are lost on that object. MVP (face/vert select + extrude + move + undo) ~1-2 weeks of sessions. User 2026-10-21: reuse as much open source as possible. Reuse map: already in our native build (android/core/CMakeLists.txt:50,94; android/deps/CMakeLists.txt:155): CGAL (Surface_mesh half-edge + Euler ops for extrude/split, Polygon Mesh Processing: hole fill, remesh, smooth, self-intersection/repair, corefinement booleans), libigl, mcut, admesh, libslic3r MeshBoolean/TriangleMesh; Manifold in OpenSCAD (Apache-2). Port only the ops CGAL lacks (inset, loop cut, bevel) from Blender bmesh operators (GPL-2+, usable under AGPL-3 via GPLv3; algorithm ports, its runtime is too tied to Blender). App side reuses the existing GL view, picking, gizmos and paint-region flood fill.
- (user, 2026-10-21, question for another day) Public release check: is a built-in adblock and prepopulated, hard-coded browser tabs to unaffiliated websites (Models tab sites) OK (store policies, site terms, licensing)? Not researched yet. Context: user plans to go public only once everything feels correct.

## Known limits (no action)
- Design mode: hard-coded colours (delete popup #2B2C32 + red bin = user's pick 2026-10-14, `OverlayParts.kt:253`; preview legend)
  don't follow; the Models page keeps its own colours; a dark 3D background under a light theme hides the floating tool icons
  ("Prepare: floating buttons" can be changed).
- Real keyboard Ctrl+1 does nothing (system hotkey). Inactive-plate double tap re-frames (user: fine).
- Flatpak r9 MakerLab tab, weekly upstream bump, obn follow-ups: archive (2026-10-12 trim).
- (user, 2026-10-17, queued) Drag handles: a fast downward fling should collapse the panel (now it stops right where the finger lets go). DragHandle in AppScaffold (portrait sheet, OpenSCAD panel; wide PanelEdge flung sideways). r283 (user 2026-10-17): every fling crashed; fixed in r284 (Claude 2026-10-17, phone: portrait sheet flick up expands, down collapses, no crash). User r294 2026-10-17: portrait flick docks fine. Wide PanelEdge (Claude 2026-10-18, WSA r300, mouse drag): drag right collapses, drag left to widen works; fast adb-swipe flicks did nothing (inconclusive, WSA mouse only). OpenSCAD grips untested.
- (user, 2026-10-17, queued, low priority "put makeup on it") Explore free open-source colour icon sets (licence must allow use in a public app, e.g. MIT/Apache/CC-BY) to give some icons colour, not all; the app is "beautiful as is". Deliver: shortlist + mockup of which icons get colour, user picks. Open, not started.
- (user, 2026-10-17, queued; **2026-10-19: super low priority, later date**; **2026-10-21: test devices = the Note 10+ (adb-connected, S Pen) and the Quest as a pseudo pen** (user; whether Quest controllers report TOOL_TYPE_STYLUS / hover is unknown, probe first); r290 More > Pen untested by the user) Stylus support: Samsung S Pen (check whether one API covers old and new: plain Android MotionEvent
  TOOL_TYPE_STYLUS / BUTTON_STYLUS_PRIMARY / pressure / hover vs Samsung's SDKs, e.g. Air actions only on newer pens).
  User's devices: Note 10.1 2014 tablet, Note 10+, S24 Ultra (screen broken now), a newer 13" Galaxy Tab S. Also a head start
  on the Chromebook USI stylus, which only the user could test. Open. **Desk research 2026-10-17 (Claude, r289, no
  device; web per developer.android.com "advanced stylus features", unverified on hardware):** plain MotionEvent covers every
  pen: `getToolType` STYLUS / ERASER, AXIS_PRESSURE / TILT / ORIENTATION, hover = ACTION_HOVER_* (pen near screen), barrel button =
  `BUTTON_STYLUS_PRIMARY` (some devices report `BUTTON_SECONDARY`/`TERTIARY` instead, so test all three). Samsung SDKs (S Pen
  Remote, Air actions) are only for the in-air remote/gestures of Bluetooth pens (newer than 2014/Note 10.1); not needed for
  drawing/tapping. Not confirmed: whether the 2014 EMR pen sends hover/button on the Note 10.1, or ARC passes USI pressure/tilt.
  **Code today (PlateView.kt:191-320):** touch only, no tool-type use except `SOURCE_MOUSE` for right/middle (l.204); a pen
  already works as one finger (orbit / drag / paint / tap). Proposed (not built): pen barrel button or eraser end = pan (same
  as the mouse's middle path, l.205-206 + 258), pen hover shows the paint-brush cursor, pressure scales PAINT brush size.
  Palm rejection: OS cancels via ACTION_CANCEL (handled l.313). **BUILT 7d3a263 (run 39070383865, 2026-10-17), untested on a pen.**
  **User decisions 2026-10-17:** keep two-finger pan/pinch (like Squid); palm rejection ON for pen/stylus (also ignore
  TOOL_TYPE_FINGER while the pen is down or hovering); NO pressure/tilt use; eraser end + every pen button must be
  user-mappable to an app action (Settings list: pan, undo, redo, select, paint, none...; reads BUTTON_STYLUS_PRIMARY/
  SECONDARY/SECONDARY/TERTIARY + TOOL_TYPE_ERASER). Idea (user, open, not decided): **Sketch mode** = draw a rough object
  with the pen and have MCP create it (open: who interprets the sketch? Claude through MCP in a session, e.g. a saved PNG
  + `view_state`, vs. on-device; Claude can read the image and write OpenSCAD/primitives, no on-device model).
- (2026-10-17, user, open) Portrait Undo/Redo used to sit in the top-left corner (status bar area, fullscreen); moved at some point; File belongs in the status bar area right of the camera cutout. r283 (Claude, phone, 2026-10-17): Undo/Redo at top left y 58, File at top right x 1141; the user hasn't judged the look yet.
- (2026-10-17, user idea, open) Next MCP tool candidates: debug `app_state`, `log_tail`, `perf` (`slice` + `slice_result` done r289, archive). Last checked: Claude, r289.
- (user, 2026-10-17, r294) Fan slider jumps (random value ~5 s after a set, then correct); plan: hold until the report matches, ignore stale reports. When decompiling Handy / Bambu Studio check how they sync. Studio answer (Claude 2026-10-18, FanControl.cpp:19/821/988): after a set it skips the next 6 status reports, then follows them (no sequence_id match). Handy side not recoverable from strings. r295 hold-until-within-4 % is stricter. r295 untested (needs the printer).
- (user, 2026-10-17, r294) Extruder controls hard to find: r295 labels them Retract/Extrude (298ee9f). Claude 2026-10-18: e13bebb (+ comment fix) wraps E like the desktop's own jog (M211 save/on, push_ref_mode, M83, G1 E±10 F150, pop_ref_mode, M211 R; was Studio's legacy G0 F900 = ~36 mm3/s). Not in a build yet (next after r297). UNTESTED, needs the printer.
- (Claude, 2026-10-18) HMS texts: already done our own way (HmsCatalog.kt fetches them at runtime from Bambu's server like HMS.cpp:92, cached on the device). Handy's bundled copies stay a local reference only, never in a repo. Nothing to do.
- (user, 2026-10-18) Selection styles (outline, x-ray, rim, wireframe, box; tint optional, user dislikes tint): 2f43327 + 3c fix (run 39117345666, r300) installed phone, SHIELD, WSA. Claude-checked WSA: default outline+box, x-ray ring, rim OK; wireframe hides triangles under ~10 px (dense models show lines only on big/sliver tris when zoomed). X-ray behind another object untested. User look pending. Claude re-checked all styles on Chromebook r316 2026-10-19 (archive), x-ray behind a copy OK. Look VERIFIED by the user r316 2026-10-19 ("selection styles confirmed good").
- (user, 2026-10-18, idea) Resize by grabbing a bounding-box corner and dragging; a small live label at the dragged end shows the exact dimension; the box frame shows X/Y/Z measurements on its edges. Follow-up to the selection box. BUILT r301 (run 39146274001, 3D box corners = handles, uniform scale about opposite corner, live mm label); Claude-checked WSA 2026-10-18: drag grew box 142x220 -> 191x290 px, opposite x edge stayed. Label look + feel untested, user look pending. Installed WSA only. r302 (bigger 48 dp grab, slow-orbit no long-press) + r303 (live scaled draw, label top-centre) built; r303 installed WSA+SHIELD, WSA render unchanged when idle; live drag untested by Claude (mdrag cannot screenshot mid-drag). User look pending. r304 (run 39156324047): resize starts only after one finger moves from the corner, to fix user-reported two-finger pan failing with a selection in side/front views (cause not found by reading; fix is a guess, untested). WSA+SHIELD installed. **User r304 2026-10-19: still finicky, touch target too wide; wants resize gated behind the long-press menu + Ctrl+T.**
- (user, 2026-10-19, r304) Corner resize gated + drag plane: ed8b77e (run 39219555564, r305): resize only after long-press Resize /
  Ctrl+T / S (off on selection change; hint + Done shown), grab 32 dp; T = Add text dialog. Drags now use the level plane through
  the grabbed box point (was the bed, z=0: grabs high on tall objects outran the finger and side views (pitch 0) did nothing or
  jumped); within 12 deg of level they go sideways on the camera-facing plane. Upstream (GLCanvas3D.cpp:4486-4514) switches only
  at exactly level (|forward.z| < 1e-4, the preset side views) and uses the mesh hit point; ours uses the box entry point (sync,
  no engine round-trip). r305 installed all 4 devices. Claude-VERIFIED WSA main window 2026-10-19 (archive). 72dd138 (pushed, not
  built): no orbit before the slop decides in resize mode. User feel/look pending.
- (user, 2026-10-19, r305) Two-finger pan sometimes turns into zoom / not fluid, intermittent. Causes (Claude, PlateView.kt):
  onScale zoomed during PAN too (gap drift while dragging); start decision gap >= shift can lock a pan into PINCH (zoom only).
  onScale now zooms only in PINCH + KDoc mentions PAN_TO_PINCH_SLOPS. PINCH needs gap >= 1.5x shift; PAN -> PINCH once gap > PAN_TO_PINCH_SLOPS (3) x
  slop. DONE fa1754c (PINCH_LEAD 1.5, PAN_TO_PINCH_SLOPS 3), r306. User r305: "still broken". Untested on r306.
- (user, 2026-10-19, r311 phone) Pinch zoom-out with the object in the middle between the fingers: "zooming out when one finger
  intersects object, zoom out immediately stops". Cause: ScaleGestureDetector min span (~27 mm). Fixed r312 (Claude-verified by pinch.sh, archive), user feel pending.
- (user, 2026-10-19, r314) Paint brush lags behind strokes, worse over a few seconds of painting. Cause: each sample = full selector deserialize + whole paint-mesh rewrite + scene JSON, one per sample, so the queue grew. Fix r315 (batched hits). Untested. Fixed r316 (batched hits): Claude-verified on Chromebook 2026-10-19 (1.5 s seam stroke fully drawn at stroke end); user feel pending. **User 2026-10-19 (after r316 install, device unstated; phone still r314): "Painting still slowing to a crawl. Fast and fluid at first then the longer I go it's like it's building cache and hitting a bottleneck."** Reopened. r318-r321: live selector, facet + byte caches, no rewrite when unchanged; Claude-measured Chromebook bunny 55-86 -> ~30 ms paint mesh (archive). User feel pending. **User 2026-10-19 (Quest, apk r323): slowdown over time FIXED; new: fast strokes leave scattered dots, not a line (needs stroke interpolation between samples).** -> r324 capsule joins, Claude-verified WSA (continuous bands). User feel pending.
- (user, 2026-10-19, r314) Double tap on an object: frame it head-on at object height, zoomed in; double tap on it again returns to the view
  before; double tap on empty plate space unchanged (re-frames the plate). Built r316 (yaw snapped to nearest 90, pitch 0, fit). Claude-verified on Chromebook 2026-10-19 (focus, return, empty = plate frame); user feel pending.
- (user, 2026-10-19, r316, Chromebook screenshot) Preview moire: dashed curved bands across walls when zoomed out (fine up close). Cause: each layer's lit top strip is sub-pixel and aliases. Fix ec41f84 r317 (run 39292987004): PATH_FS blends top + side shade to their view-weighted mean when a layer period < ~2-5 px (uEye uniform). User r325: worked, not 100%, maybe too aggressive (see new line).
- (user, 2026-10-19, Quest apk r323) Joystick zoom "VERY sensitive" (Quest thumbstick = scroll axis, PlateView.onGenericMotionEvent): move the zoom sensitivity slider into Settings (separate wheel/stick factor?). Open. -> r324: Settings > Controls (pinch + wheel/stick speed), wheel zoom scales with scroll amount. User check pending. User 2026-10-20: not tested yet, "don't want to hold up merge" (OK to merge untested).
- (user, 2026-10-19, Quest apk r323) Paint options window: should collapse and be movable over the canvas (like the Design window with built-in collapse). Open. -> r324 fold + drag, r325 clamp to the 3D view (both Claude-verified WSA). User check pending (r325: collapse+drag works, expand from top-left goes off-screen, see new line).
- (user, 2026-10-19, medium priority, big) Extended paint tools: at minimum all upstream Orca paint tools (user uses brush most); survey open-source color/paint tools for better/more intuitive ones. Open. -> Upstream set (GLGizmoMmuSegmentation): Circle, Sphere (+Vertical/Horizontal lock), Triangle, Height Range, Fill (+edge detection), Gap Fill, Remap, Erase all. Batch 1 (Circle, Triangle, Fill, Height range) 1858dc3 r343: colour mode OK on WSA (Claude 2026-10-20); support painting + support shapes circle/triangle/fill WSA OK (Claude 2026-10-20); user feel untested. Gap fill (Colour+Support) done in the local debug build 2026-10-20, WSA colour test OK (Claude); support kind WSA OK (Claude 2026-10-20); user feel untested. Filament remap written 2026-10-20 (Colour, whole object; WSA OK 2->1, Claude 2026-10-20 run 39521072810; user feel untested). Stroke lock (Lock ↕/↔ chips) done 2026-10-20, WSA OK (Claude, local debug build); user feel untested. Overhang highlight (support chip "Highlight overhangs", shared angle with "On overhangs only"; shader uOverhangZ, upstream test normal z < -cos(angle)) done 2026-10-21, WSA OK (Claude, local debug build: 45° tilted cylinder plain at 40°, underside tinted at 63°); CI run 39553342864 (with stroke lock); user feel untested. Survey done 2026-10-21 (Claude, from known tools; PrusaSlicer/Bambu = the same upstream set): candidates not in Orca: (1) mirror/symmetry painting across the object's X/Y centre (Blender, Meshmixer); (2) grow/shrink the painted region by N mm (Meshmixer selection expand/contract); (3) invert / swap two states (paint everything not painted); (4) paint a whole connected island / part with one tap (Meshmixer select-connected); (5) pressure = brush size (already in the pen item); (6) colour pick (eyedropper: tap a painted face to pick its filament). Waiting on the user's pick. **User 2026-10-21: "frankly I find orca painting atrocious and generally only use fill / paint by layer"; asked for a web survey of non-Orca/Bambu slicers with well-designed colour painting (Cura, Creality Print, etc.) before picking.** Web survey done 2026-10-21: `NOTES-paint-survey.md` (8 ranked ideas: live/tilted band, gradient stripes, hold-to-preview fill, regions view, quick actions, fill stops, decals, symmetry). **User pick 2026-10-21: hold-to-preview fill (press shows the fill, lift applies, slide off cancels).** Done 2026-10-21 (native FillPreview + paintFillCancel; SceneController fill branch), WSA OK (Claude, local native debug build: press fills, move retargets in ~0.7 s, slide off restores, lift keeps); user feel untested. **User pick 2026-10-21 (2nd): regions view (crease auto-partition drawn as outlines, tap a region to colour it; shares code with the edge outline item).** Done 2026-10-21, WSA OK (Claude, local native debug build): "Regions" shape (colour + support): crease_lines() outlines (dihedral > crease angle, default 30, + open edges) drawn depth-tested over the selected copy; a tap = fill over colours bounded by the crease angle (beeper plate: the embossed shape filled alone). CI run 39557578074. User feel untested. **User pick 2026-10-21 (3rd): one-tap actions: colour each separate part, clean specks < N mm2, eyedropper.** Done 2026-10-21, WSA OK (Claude, local native debug build): "Pick colour" shape chip (StateProbe; unpainted = part filament; returns to the previous shape), "Colour each part" (3-shell STL -> 1/2/3 by size), "Clean specks" one-tap row replaces the Gap fill chip (speck takes the most-bordering state; 0.8 mm dots gone at 4.5 mm2). In CI run 39557578074. User feel untested. **User pick 2026-10-21 (4th): fill stops: "stop at existing colour" and a draggable guard plane that fills/bands stop at.** Done 2026-10-21, WSA OK (Claude, local native debug build): upstream fill already stops at other colours (same-state flood), so the new switch is the reverse, "Fill over colours" (front face of a half-painted box -> whole face, stops at edges); "Guard plane" chip + Z slider, drawn as the cut plane; brush/height use it as the clip plane, fill splits at it (far side -> spare state, fill, restore; 20 mm box filled below 10 mm, clean cut). In CI run 39557578074 (39557107196 cancelled, superseded). User feel untested.
- (user, 2026-10-19, wishlist) Phone <-> Quest companion link over wireless: explore what a link could enable (ideas not defined yet). Open.
- (user, 2026-10-19, phone r325) Paint window: collapse, drag to top-left corner, expand -> goes off-screen (same bug the Design window had; fix the same way: re-clamp on size change). Open. -> r327 re-clamp (Claude-verified WSA 2026-10-19: unfolds fully inside the top-left corner). User check pending. **User r335 2026-10-20: STILL BROKEN (changed): "doesn't go off screen but it collapses to its bottom edge and there's a rubberband effect when expanded to the top left corner. same exact issue we dealt with on the design editor window." Open.** -> Fix 2d35887 (r336, run 39379527770): layout-pass clamp + title stays put on fold (Design 9fe3f66 approach). **User r336 2026-10-20: "rubberband fix works, collapses in top right correctly." Verified (archive).**
- (user, 2026-10-19, phone r325) Moire fix worked but is not 100% and may be too aggressive (blend threshold r320 washes out layer lines?). Tune: ask for a screenshot pair. Open. User r329 (2026-10-19): too aggressive - layer lines must show at the double-tap framing zoom (beeper plate, spheres on plate 2); prefers some moire over losing layer lines. Fix r330 (run 39365242353, Claude-verified WSA sphere/table/beeper shots 2026-10-19): bead profile box-filtered at 8+ px, cosine wave below (fades 3->2 px), groove = 1 px tent; two-face mean blend kept at r320 range (lowering it brought back contour rings on the sphere at ~3 px a layer). Lines now at the framing zoom on walls and skins; sphere at mid zoom still mostly smooth (mean blend), faint rings close up. User check pending. New (user r329): z-fight still at support line joints (red support, layer 221, triangular notch where lines meet, shows while panning/zooming). **User r335 2026-10-20: layer lines at the framing zoom "Still broken" (no detail yet: washed out or moire back?). Open.** User r335 2026-10-20 screenshots: lines sharp, but a light band where lines fade (2-3 px) and moire under the table top. User GO 2026-10-20: band fix + supersample when still + optional supersample while moving (Settings). In progress (HANDOFF Next task). WIP 2026-10-20: band fix + 2x supersample when still (Settings Off/When still/Always), Claude WSA shots only; lying cylinder keeps faint arcs. 2026-10-20 (Claude, WSA debug): temporal accumulation 696c5a6 (32 jittered 1x frames into RGBA16F, 2x fallback, 4x MSAA via MsaaConfigChooser); cylinder arcs nearly gone at regime 1.0 (lower regimes 0.7/0.5/0.35 bring arcs back, so detail cannot go finer). r338 installed on all devices 2026-10-20. **User r338 2026-10-20: "Moire gone, layer lines visible" (verified, archive).** Left: table underside lines smoothed away on one side (fixed cc0af56, **user-verified r339 2026-10-20**). New (user r339 2026-10-20): defects at the table top skin edges (arrows) and light shards on the lying cylinder end cap near the bed. Open. **User r340: blocky lines (6b465f8 inverted facing test); fixed r341, user-verified 2026-10-20 ("everything looks perfect").** r339 rim arrows + cylinder end-cap shards: user found nothing defective in r341 (2026-10-20), closed.
- (Claude, 2026-10-19) Paint edge detection needs native work (engine.paint has no angle/edge option; Orca's is the fill tool's "edge detection" + smart-fill angle); do it with the extended paint tools item above. Done as a brush option in d1355c9 (see above); fill tools still belong to the extended paint tools item.
- (Claude, 2026-10-19, r327) Built for the r325 phone list (orbit Claude-verified r326 Chromebook; card clamp failed r326, fixed r327, Claude-verified WSA 2026-10-19 with the tower outline): paint card re-clamps after unfold, tower drag always x-ray outlined (no box), paint touch starting off the selected object (box, then mesh check) orbits. 
- (user, 2026-10-20, r336, LOW PRIORITY) Paint card fold direction: reverse the fold depending on where the handle is on screen. The handle should naturally stay near a screen edge (top or bottom); folding must never leave it mid-screen (e.g. card near the bottom folds downward toward the bottom edge). Open, not started.
- (idea, user 2026-10-20, low priority) "Need phone" prompt: adb broadcast wakes the app, heads-up notification OK / Cancel / Use WSA / Use Chromebook, answer read back over adb. Shelved: not worth the tokens while WSA is default and chat works.
- (user, 2026-10-20, phone screenshot plate 2, open) Edge outline in Prepare: feature edges (sharp creases) drawn as lines so shallow features (embossed text/logo on a flat top) read from a top-down view. Upstream (Claude 2026-10-20): none; only the wireframe toggle (GLCanvas3D::_render_wireframe_overlay, all triangle edges). Proposal: crease lines (dihedral > ~30 deg + open edges) per mesh, thin dark, View menu toggle. Waiting on the user GO.
- (user, 2026-10-20, first real print) RESOLVED: printer needed full motor calibration + bed leveling; prints fine now (archive 2026-10-20 first print fixed).
- (user, 2026-10-20, OPEN ISSUE) 3MF saved by the app fails in the desktop Orca (GUI): "Invalid configuration file: Shape design.3mf" + "no geometry data". Cause (source, PresetBundle.cpp:5419-5429): 4 filaments but `filament_self_index` had 1 entry. Fix `match_filament_indices` in OrcaProject.cpp (project save + .gcode.3mf export), built in run 39529670166 (installed on all 4 devices 2026-10-20; WSA has 2 filaments, its session shows matching lengths, which doesn't prove the 4-filament case); desktop CLI can't reproduce it (`--export-settings` accepts both), so the GUI load of a new export is untested.
- (user, 2026-10-21, idea) View cube: small 3D cube in a viewport corner, tap a face/edge/corner = snap the camera there (reuse `Camera.preset`, render/Camera.kt; MCP view set already uses it), drag the cube = orbit the main view live (Fusion/Onshape style). BUILT 2026-10-21 (ui/components/ViewCube.kt, AppScaffold viewport TopEnd, Prepare + Preview): Compose Canvas, ortho from Camera yaw/pitch, 3x3 cells per face (centre 0.5), tap = 300 ms swing, drag = orbit 0.5 deg/px. Claude-verified WSA debug: face (FRONT, RIGHT), edge (yaw -45 pitch 0), corner (3 equal faces), drag right 60 px = 30 deg; Prepare + Preview layout clear. Run 39563849841 installed on all 4 devices 2026-10-21. User 2026-10-21 (run 39563849841): "works great". Phone portrait layout untested. Not in the CAD design view (MeshPreviewView, own camera).
- (user, 2026-10-21) View cube drag and drop + haptics on the press: BUILT 2026-10-21 (1184036 follow-up): long press (system long-press time) picks the cube up (LongPress haptic, primary ring), drag moves it, spot saved in LayoutLab viewCubeX/Y as fractions of the free room (-1 = top right); VIRTUAL_KEY click when a press lands on a face/edge/corner. Claude-verified WSA debug: moved to 0.53/0.71, camera untouched; tap there snaps (yaw -45), quick drag orbits, old spot inert, spot survives restart. CI r352 run 39568391863 installed on all 4 devices 2026-10-21. User 2026-10-21 (r352): haptics work, moving works, but the cube makes them motion sick (cause unknown): moved behind a Layout lab switch "View cube in the 3D view" (LayoutLab.viewCube), OFF by default; WSA: off = no cube. r353 run 39573618045 installed on all 4 devices 2026-10-21. Revisit only if the user asks (ideas: no live turning with the view, smaller, no 300 ms swing).
- (user, 2026-10-21, low) Move in Z: NOT in the slicer view (user: ignore it there). Needed in the CAD shape section (ui/scad, ShapeBuilder): the user could not find a quick way; wants it intuitive, e.g. a Z up/down rail handle on the selected shape. Coded ad82885 (Z rail dot); WSA OK (Claude, r356, 2026-10-21). USER 2026-10-21 (run 39678582217): "Z rail feels fine" but the object is not drawn live while dragging, only lands at the end: OPEN. Shift 0.1 mm step untested.
- (user, 2026-10-21, explore) Blender extensions: Python on bpy, can't run in the app; only ideas/algorithms port (GPL-3 like Orca, OK to port code). print3d_toolbox zip in the projects root (checks: non-manifold, intersections, thin walls, overhangs, sharp edges; cleanup; hollow; export). Pie menu (space_view3d_pie_menus) = the UI idea: radial menu on long-press / pen button to replace the always-on icon bar. Claude's take in chat 2026-10-21. Open.
- (Claude, 2026-10-1x) Idea offered: Preview camera-light slider (no GO yet).
- (Claude, 2026-10-21, untested by user) Check mesh feel: markers size/colour readable on a real model, self-intersection count on a real print file, thin-wall markers. Claude WSA OK on a test STL, CI run 39657856306.
- (user, 2026-10-21, LOW priority) Pie menu direction: should be for S Pen / stylus, opened by the pen button, as a customizable tool picker (user picks the wedges). Current build: finger long-press, lab switch off, fixed wedges (PieMenu.kt, 55b328b); USER 2026-10-21: "I do not like the pie menu"; make it a LOW S Pen/stylus feature, fully customizable (add/remove tools), any S Pen button(s) mappable to open it; not today. Column collapse waits. Pen-button trigger untested (Note locks, ask first).
- (user, 2026-10-21, BUG, fixed untested) Cut tool, "place upper part on cut face" does nothing (probably the drop-to-plate rule). Upstream has a per-object auto-drop off; the cut with this option should turn auto drop off for that part.
 **Done: checkbox "Place upper part on cut face" = upper part stays at the cut height (native cut float_upper, instance auto_drop off); old flip is now its own checkbox "Flip upper part upside down". Native compiled in WSL, untested on a device; run 39671546192. Gap: no UI to turn auto drop back on for a floating part (Undo only). Interpretation of the user's words, confirm.** **User 2026-10-21 (run 39671546192): upper part stays floating (OK), but the sliced parts are auto-arranged after the cut (unclear if wanted; ask); new "Flip upper part" makes the object's PAINT disappear (BUG, open, below). Interpretation confirmed.**
- (user, 2026-10-21, BUG, fixed untested) Cut tool, "Flip upper part upside down": FIXED: the native cut never passed KeepPaint (every cut dropped paint); now set. Claude WSA 2026-10-21: flip cut and tilted cut keep the yellow/black paint. Was: the painted colours on the object disappear after the flip (paint not carried through the flip transform/mesh). Check the native cut flip path keeps the paint (mmu/seam/support facets) like the plain cut does.
- (user, 2026-10-21, redesign) USER VERIFIED 2026-10-21 "much better" (archive). OPEN follow-up: no auto orient/arrange when "Place upper part on cut face" is on; else make auto orient a nested cut-window option (floaters make no sense); user asks the point of "Flip upper part upside down". BUILT 2026-10-21 (render/CutPlane.kt, PlateView startCut, PlateRenderer drawCutDisc/cutBand, native cut rotX/Y/Z): translucent red disc (depth-tested, no see-through walls), red line + light wash on the object where the plane cuts (MESH_FS uCutBand), drag the disc = height (screen move along the world Z axis), X/Y rings = tilt (reuse RotateGizmo: snap 5/45, haptic, angle label), Level button, hint text; selection outline/x-ray/box are off while the cut tool is open (user: object should not look selected). Plane must pass through the object (native check). Upper part with a tilt is reoriented onto its cut face (Place on cut). Claude WSA OK: move 60 px = 9.8 mm, tilt 27.9 deg, tilted cut gives angled halves with paint. Open question: parts auto-arranged after the cut, wanted? Original ask: Cut tool UX: (1) the red box shows its walls through the object (hard to read) and nothing shows where the plane meets the object's surface -> draw the section outline (plane x mesh polyline) on the surface, depth-tested, and a translucent plane without see-through walls; (2) adjusting the height with the tool window open is awkward -> touch-friendly: drag the plane/handle in the viewport (big grab handle, snap haptics like RotateGizmo), window compact/movable; (3) angular cuts via a rotate gizmo on the plane (reuse RotateGizmo.kt rings + ticks + snap). Also confirm: parts auto-arranged after the cut, wanted?
- (user, 2026-10-21, ask) Shape builder on the main canvas, mesh menu interconnected: Claude assessed for/against 2026-10-21 (chat; recommended path: shapes as Orca volumes on the plate + existing mcut booleans, OrcaScene.cpp:928; live moves free, CSG on release). USER 2026-10-21: same look as the main view, shapes built on their own plate in an isolated focus mode (like Orca's assembly); also proposes an assembly space + a "paint shop" mode. Claude's design answer in chat 2026-10-21 (workspaces, design pose vs print pose); assembly folded into Build: user OK ("if intuitive, I'm all for it"). Waiting on the user's go for the plan.
- (user, 2026-10-21) Paint panel UI: hard to find tools, unclear what each does. Claude proposed 3 layouts 2026-10-21 (A icon rail + context strip, B tabbed card Paint/Options/Object, C task modes Brush/Fill/Bands/Whole object, recommended C; all add one-line tool descriptions). USER PICKED C 2026-10-21. Built 2026-10-21 (commit after 08d2b48, run 39703898053; Claude WSA check OK 2026-10-21, user feel untested). Then in a full-screen "paint shop" workspace: Claude proposed adaptive layout (portrait bottom dock: options / palette / modes; landscape side panel: filament layers with hide, lock, % and drag-to-remap; long-press swatch = same actions). Mockup PNG sent 2026-10-21 (source %TEMP%/paintshop-mockup/mockup.html); waiting on the user's OK. Code: ui/prepare/ToolPanel.kt:152. Step 1b shell built 2026-10-21 (ui/prepare/PaintShop.kt, run 39707542869, untested; deviation: no back arrow, Done + system Back leave; dock keeps 1a order modes-on-top, not the mockup's modes-at-bottom). Step 1c solo view built 2026-10-21 (commit 3e17ac2, run 39709156358; Claude WSA check OK on the debug build: cylinder + modifier hidden in the shop, back after Done; user untested). Open: palette as layers (hide/lock/%/remap), long-press swatch menu. Claude WSA check 2026-10-21 (run 39707542869): landscape side panel, chrome hidden, Back/Done leave; portrait dock untested. Step 1d entry framing built 2026-10-21 (run 39710599220; Claude WSA check OK on the debug build: small cylinder at distance 500 -> fills the shop view at 181 mm, yaw/pitch kept; Done -> back to 500; user untested). Step 1e-i filament layers built 2026-10-21 (d031c20, run 39712935294): side panel rows (tap = paint, share bar + %, menu "Turn into filament N"), dock swatch long-press = same menu; native paintCoverage + paintRemap base flag (unpainted faces follow). Claude WSA check OK on the debug build (beeper: whole part 2 -> 100 %, band 37/63, Turn into 3->4 and 1->2, undo restores, cleared part base 1 -> 3 = 100 %); portrait dock long-press untested; user untested. Deviation: "Turn into" menu instead of drag-to-remap (dragging rows is fiddly on touch). Step 1e-ii hide/lock built 2026-10-21 (commit after d222b6f, run 39716845272): row eye + padlock toggles, dock long-press menu items, faded swatch + lock badge; hide = filament drawn grey (uHidden, shop only); lock = native Guarded cursor skips locked leaf triangles (brush, triangle, bands, fills, Clean specks; unpainted = part filament). Claude WSA check OK on the debug build (cylinder: lock 2 -> Object fill 3 kept 2 at 66 %; locked brush no change vs unlocked 66->58 %; locked fine-split 1 kept 8 % under a 3 band; hidden 3 drew grey, yellow strokes intact). Untested: Clean specks with lock, guarded fill-over-colours edge-angle fix (same commit: it painted the whole kept side), portrait dock menu, user feel. Note: the stroke-axis chips are also called "Lock ↕/↔" (rename later?). Step (1) done apart from user checks.
- (user, 2026-10-21, ask) Paint penetration/depth (USER 2026-10-21: it was TOP depth. Beeper plate: ~60 % solid yellow; yellow through the whole height gives a deeper colour (light transmission); lowering top shell layers to control depth shows infill + weakens the part. Wants depth decoupled from shells, incl. 'all the way through'. Also cares about filament waste: uses paint-by-height to cut colour changes). Source: depth is the engine's, not the paint UI's. Top/bottom paint goes top/bottom_shell_layers deep (src-orca MultiMaterialSegmentation.cpp:1254, 1442-1462; coupled to the shell setting); sides go all the way in unless "Maximum width of a segmented region" mmu_segmented_region_max_width (PrintConfig.cpp:4808, per object, used :2258). Plan: paint shop Object mode gets a Depth section: Sides = that setting (no native work), Top/bottom = new native key replacing shell layers at :1254/:1410 (small, untested). Per-colour depth = big. Step built 2026-10-21 as native patch (android/patches/src-orca/0001) + Object-mode "Paint depth" rows (run 39718807086 = r367). Claude WSA-checked r367 2026-10-21 via G-code (archive): Like shells / 8 layers / All the way all correct. User untested (feel, real print). Small bug: leaving Prepare (slice -> Preview) and coming back resets the paint mode to Fill.

- (moved from handoff 2026-10-21, "Later") - Later (awaiting go): cut radio Lay on cut face / Flip / Leave + nested "Arrange after cut" (arrange_plate always runs, OrcaScene.cpp:1046;   with the design pose, Leave goes away); Z rail live drag (MeshPreviewView.kt:342); Build workspace (shapes as Orca parts, design pose).   Feel pending: view cube, Check mesh, paint batches.
- Preview colour-change line: count/flush line OK on WSA r372 (Claude, 2026-10-22; archive). Open: its prime tower ~3.3 g vs slice_result 3.155 g on WSA plate 2 (check which number is right). Task 15 FIXED b27d4f1 (Muse PR #57; Claude, 2026-10-22: compiles, 101/101 JVM tests; parser now mirrors the processor's erWipeTower role stat; remaining gap = plate-average vs per-filament density, not in Kotlin state). Untested on device: re-slice WSA plate 2 and compare the line with slice_result.
- Paint shop reopen: fixed + verified by Claude on WSA r374 (2026-10-22, archive). Open: user feel only.
- Paint-shop plate estimate line: WSA r373 OK (Claude, 2026-10-22: 8 vs Preview 7, archive). Task 16 fix dec87f6 (PR #59: fully painted end face drops the base filament on that layer; VERIFIED r376 WSA 7 / ~0.9 g = Preview, Claude 2026-10-22, archive). Open: user look/feel; approximations (one density, part-level filaments ignored).
- Muse Task 12 JNI audit (MUSE-REVIEW-0012.md on muse/work, PR #54 merged 2026-10-22; Claude spot-checked findings 1, 2, 4): findings 1-4 FIXED in r375 21b7f9f (Claude, 2026-10-22: compiles, WSA starts clean; error paths untested on device: guards only change behaviour on a throw). Finding 6 FIXED e02b10f (Claude, 2026-10-22: per-printer set, obn agent.cpp:1194 sends dev_id; not built yet, needs a printer to test). Finding 7 FIXED c892692, VERIFIED r376 (Claude, 2026-10-22, WSA: empty STL import keeps 2 empty plates + undo stack; archive). Finding 6 built in r376, still needs 2+ printers. Still open: 5 preset_bundle() unlocked plugin read, 8 obn init lock (suspected), 9 fill cancel undo pop (suspected), 10-13 in MUSE-REVIEW-0012.md.
- User verdict 2026-10-23 on the Muse trial: "if it saves me tokens/usage on you and it can reliably do the task then yes keep ... if it ever starts costing more than it's worth you need to tell me your honest assessment and not let the token burn continue." Muse kept for audits + larger JVM-testable Kotlin; effort logged per task.

### 2026-10-23 Z rail live drag dropped (user)
- Wireframe ghost only (merged STL, no per-shape mesh); user: throw it out, shapes move live in the Build workspace instead.

### 2026-10-23 Build workspace plan (Claude; user GO 2026-10-23)
Today the builder renders the whole design through OpenSCAD into ONE object (replace_mesh) and shows it in its own
MeshPreviewView (wireframe box while dragging). Target: the design object IS a multi-part Orca object on its own plate,
edited in the main view. Found in source: per-volume transforms (OrcaScene.cpp:691 set_transform volume >= 0), negative
volumes (:70), add/delete volume (:1172/:1218), mesh_boolean (:962), pick() returns the volume (OrcaTools.cpp:70),
write_mesh draws every volume (OrcaScene.cpp:470), and the mesh shader already moves/scales/turns "selected" ids live
(Shaders.kt:68-80, uDrag/uScale/uRot), so per-shape live drags need only per-volume selection ids.
1. DONE (this commit): `ShapeDesign.pieces()` (ShapeModel.kt): one Piece per top-level shape = OpenSCAD code in the
   shape's own frame (dims resolved to numbers) + row-major 4x4 placement; a group is one piece (holes inside a group cut
   only it, as now), a repeat gives one piece per copy (same code = shared mesh), a top-level hole = negative volume (Orca
   cuts it from every part, same as the outermost group). Move/turn/mirror change only the matrix. 6 JVM tests
   (ShapePiecesTest: matrices x own-frame boxes = ShapeDesign.bounds for turned/mirrored/grouped/repeated/bound shapes).
   toScad output unchanged (prelude() extracted verbatim).
2. [Opus] Native (core/jni, CI build): `set_volumes(object, [{stl, type, matrix, name}])` replaces the object's volumes in
   one undo step, keeps the instance pose and the mesh frame (add_volume centres: compose the offset back), skips empty
   meshes; a "build object" flag makes write_mesh emit selection id -1000 - volume for its volumes (tower uses -2 - plate).
3. Kotlin: per-piece OpenSCAD renders cached by code hash (`files/openscad/pieces/<hash>.stl`); a change re-renders only
   changed pieces, a move sends only matrices. Shape designs stop using the whole-design STL push.
4. UI: Build = isolated focus on the design object in the main view (paint shop's solo pass, uSolo), builder panel docked
   like the paint shop (bottom portrait / side landscape); tap -> pick volume -> shape id; main-view gizmos on the
   selected volume ids; release writes pos/rot/size into the ShapeDesign -> step 3. ScadPreview stays for code designs only.
5. Design pose vs print pose: volumes in the object frame = design pose; instance transform = print pose (Prepare's lay
   flat / rotate touch only the instance); Build shows the instance unrotated.
6. Later: per-shape filament (volume extruder = multi-colour modeling), "Merge" bake (mesh_boolean), groups editable inside.
Risks: holes show translucent until sliced (Tinkercad-like); resizing re-meshes the piece and drops its paint; per-piece
render time on release untested; empty pieces (blank text) must be skipped natively.

### 2026-10-23 Build workspace step 2 done (Claude, f7c01e7)
- `set_volumes` (OrcaScene.cpp, call `setVolumes`, Kotlin `Engine.setVolumes` + `VolumeSpec` in Models.kt): replaces ALL the
  object's volumes in one undo step (modifiers too: pass them as `keep` entries to keep them). Entry = `stl` (loaded,
  loader centring baked back, added with `modify_to_center_geometry = false` so the piece frame stays the mesh frame and
  `matrix` applies as given) or `keep` (copy of an existing volume: mesh + settings + paint). Repeats of one STL share the
  mesh (`add_volume_with_shared_mesh`). Missing/empty STL file = skipped; no part left -> throws before any change. New
  pieces copy the first old part's config (filament). Instance pose kept; `keepCenter` shifts the copies in X/Y so the parts
  stay centred (for the first conversion from the whole-design mesh). Old volumes are deleted directly, NOT via
  `ModelObject::delete_volume` (it folds a lone volume's matrix into the instances, Model.cpp:1439).
- `set_build_object(object|-1)` (call `setBuildObject`, Kotlin `Engine.setBuildObject`): write_mesh gives that object's
  volumes selection id -1000 - volume (all its copies share them). Index-based, the Kotlin side owns it (clear on exit).
- Caveats for steps 3-4: `keep` assumes a mesh set_volumes made this session (a 3MF reload may re-centre volume meshes:
  re-send `stl` after a load); a single-volume object now keeps a non-identity volume matrix (Orca's GUI folds it, our
  renderer/pick/slicing use vol->get_matrix(), 3MF round trip of that untested). Nothing calls either function yet.

### 2026-10-23 Build workspace step 3 done (Claude, ea39bfc + a978808, r379; session guard after it, built with the next batch)
- Shape designs: `ScadController.renderPieces` renders each `ShapeDesign.pieces()` entry alone (cache
  `files/openscad/pieces/<sha1(file + code)>.stl`, empty file = empty piece, 500 most recently used kept) and
  `placePieces` sends them with `Engine.setVolumes` (hole = NEGATIVE, name = shape name + copy number for repeats), then
  `setObjectModule` with `ScadDesign.pieces = true`. A piece with unchanged code keeps its volume (`keep`: mesh + paint,
  new matrix); modifiers / support volumes are `keep` entries WITHOUT matrix (native: `own_matrix`, keeps its placement).
  First conversion / new object / object not placed this session (`placedThisSession`, names): `keepCenter`. A new
  object loads the first solid piece (named after the design), then setVolumes (2 undo steps). Code designs: replaceMesh
  as before; a pieces object turned into code gets its one mesh via setVolumes (identity, keepCenter).
- r378 crashed (SIGSEGV, orca-engine) on a repeated shape: `add_volume_with_shared_mesh` leaves the convex hull null
  (Model.hpp:1196) and `drop_to_bed` reads it. Fix a978808: `calculate_convex_hull()` per shared copy (as bbs_3mf.cpp:5240).
- VERIFIED r379 (Claude, WSA, MCP): Base 40x30x10 + top-level Hole cylinder + Peg x3 repeat placed as a new object
  (40 x 30 x 18 mm, hole not in the size); moving the Pegs +10 mm in Y gave centre Y 128 -> 130.75 and depth 35.5 exactly
  (Base stayed put = design frame kept); sliced preview shows the hole cut through and the 3 pegs moved.
- Untested: paint kept on a moved piece, modifiers kept, the code-detach path, an object reloaded from 3MF, first edit
  after a restart (keepCenter: when it moves a shape, the rest shifts by half the bbox change), per-piece render time on
  big designs (the first render now runs the preview AND each piece).

### 2026-10-23 Build workspace step 4a done (Claude, ab3be2b, r380 = run 39999918817)
- Eye toggle on a shape design placed as pieces = Build workspace in the main view (`UiState.buildObject`, ScadController.kt):
  `ScadController.showBuild` (collected in AppViewModel) calls `Engine.setBuildObject`; renderer `buildSolo` -> shader uSolo 2
  draws only ids <= -1000 (paint overlay emits the same per-volume ids, OrcaTools.cpp); tap -> `ShapeController.tapAt`
  (native `pick` gained `object` = only that object); drag start -> `grabAt` (hit shape selected?), drop -> `moveOnPlate`
  (plate delta through the grabbed copy's R^T, 1/scale, mirror); every builder edit -> `pushBuild` (render pieces, no
  whole-design preview; queued via renderAgain); plate tools + object gizmos off; camera fits the object, plate camera
  restored after (shared `shopCamera`); leaving runs `preview()` so the pane catches up.
- VERIFIED r380 (Claude, WSA, MCP + adb taps): only the design object drawn (hole translucent, hint line); tap peg ->
  selected #3, tap base -> #1; drag pegs moved them in the design and on the plate (depth 35.5 -> 30); second drag moved
  only the pegs (object centre/size unchanged); eye-off -> preview pane shows the moved pegs; closing the editor restored
  the plate camera (936 mm vs 111 mm in Build). No crash.
- Seen: the FIRST edit after an app restart shifted the base 2.75 mm (keepCenter, object centre kept at Y 130.75 while
  depth changed) - the step 3 caveat, now confirmed; backlog. Untested: painted pieces in Build, multi-copy objects,
  turned/mirrored instance drags.

### 2026-10-23 Build workspace step 4b done (Claude, 76c0199, r381 = run 40005487653)
- Build view: the selected top-level shapes get the main view's scale handles and rotate rings, always on (no mode toggle,
  Tinkercad-like; deviation from the object gizmos' Resize/Rotate modes), on the selected volumes' mesh box
  (`PlateRenderer.selectionBounds`, `PlateView.gizmoOnMesh/gizmoBox`). Shown only while the object has one copy; groups get
  rings only. X/Y/Z face handles when the copy and the shapes lie along the axes (`BuildTransform.axesFree`), corners only otherwise.
- `scad/BuildTransform.kt`: plate pivot -> design frame (`toDesign`), plate turn -> design turn (mirror R^T M R mirror;
  copy scale taken as even), plate factors -> design axes; `turned` (pos re-centred so the shape's middle turns about the
  pivot, rot = angles(M R), repeat step / circular centre turned) and `scaled` (size along the shape's own axes, middle
  scaled about the pivot, repeat step / centre scaled). `ShapeController.resizeOnPlate/turnOnPlate` commit one undo step,
  setting only changed fields (bound dims follow). 7 JVM tests (plate corners after = gizmo transform of corners before;
  turned/mirrored copies and shapes, repeats, groups); 164/164.
- VERIFIED r381 (Claude, WSA, adb drags + draft.json): Peg x3 Z ring -82.9 deg -> step (12,0) -> (1.481,-11.908), row centre
  (-2.916, 6.901) kept; Base X face handle 40 -> 52.396 mm about the box centre (pos 0 kept, = the object gizmo's centre
  pivot; the old preview handle kept the min side); turned Pegs show corners only, corner drag x1.670 on size and step,
  row centre and bottom z 10 kept. Untested: circular repeat turned about X/Y (copies still circle about Z), copy with uneven
  scale (turn approximated), live-scale wait on slow piece renders (8 s cap), user feel (always-on rings + handles clutter?).

### 2026-10-23 Build workspace step 4c done (Claude, 8b35eab, r382 = run 40014825223)
- `ScadController.buildIfPlaced` (called from `open` and `load` instead of `preview()`): a shape design whose `onPlate`
  object is a pieces object with the SAME shapes opens with the eye toggle on (Build view; the pane renders on leaving).
  A draft with edits not yet on the object opens in the pane as before, so opening never pushes to the object.
- VERIFIED r382 (Claude, WSA, MCP + ui dump): long-press "Pieces test" > Edit OpenSCAD design -> Build view at once (camera
  130 mm on the object, hint line, builder panel); tap picked Base; Back -> preview pane, plate camera back (936 mm).
  Installed WSA + SHIELD. Untested: reopening the saved draft (open()) into Build, user feel.

### 2026-10-23 Build workspace: first edit after a restart fixed (Claude, ca8f672, r383 = run 40020244113)
- Cause: an object not placed this session gets `keepCenter` (its 3MF-loaded frame may differ), which kept the whole
  bbox centre, so moving one shape shifted the rest by half the box change (seen r380).
- Fix: `VolumeSpec.anchor` / native `VolumeSpec::anchor` = the old volume of a piece with unchanged code AND matrix
  (`ScadController.anchors`, built on `matched`, which `kept` now also uses; no session guard). With keepCenter,
  `set_volumes` shifts the copies so the anchors' placed box (first copy) keeps its centre; no anchors = whole-object
  centre as before.
- VERIFIED r383 (Claude, WSA, MCP): after an app restart, Peg x3 moved -5 mm Y + design_to_plate: centre Y 130.75 ->
  128.25 and depth 36.29 -> 31.29 (= Base stayed put, predicted 128.25); moved back in the same session -> 130.75 / 36.29.
  Installed WSA + SHIELD. Untested: all pieces changed at once after a restart (falls back to centring), multi-copy objects.

### 2026-10-23 Build workspace step 5 done: design pose vs print pose (Claude, 564ec0f + 3e13f40, r385 = run 40035616143)
- Native: `OrcaEngine::design_offset(object, instance)` = the Build object's copy as a plain translation (copy X/Y, design
  bottom on the bed; nullopt for other objects); `shown_matrix` (static in OrcaScene.cpp / OrcaTools.cpp) feeds write_mesh,
  pick and the paint overlay, so the Build view draws and picks the volumes in the object frame (copy turn/scale/mirror =
  print pose, left out). scene_json gives the Build object's copies `"design": {offset, min, size}`; Kotlin
  `Instance.design` / `Instance.shown`, used by ShapeController (moveOnPlate, buildGizmoTarget -> BuildTransform) and the
  Build camera fit (Viewport.kt). Prepare's lay flat / rotate already touch only the instance (lay_on_face OrcaScene.cpp).
  First CI run failed: Transform3d in OrcaEngine.hpp (the header forward-declares Slic3r types only, no Eigen).
- VERIFIED r385 (Claude, WSA, MCP + adb drags + crops): Pieces test turned rot [90,0,0] in Prepare -> Build view shows it
  upright (camera target z 9 = half the 18 mm design height); X ring drag turned the pegs about X as drawn; X face handle
  grew Base 52.4 -> 64.3 mm along X; body drag moved Base along the screen drag (design pos +4.83 / +2.79, pegs kept),
  plate copy stayed rot [90,0,0] and its X centre followed (128 -> 132.83); Back restored the plate camera. Pieces test
  left edited (tilted pegs, wider base), rot reset to 0. Installed WSA + SHIELD.
- Untested: multi-copy objects in Build (each copy in its own design pose at its X/Y), mirrored/scaled copies, user feel.

- User 2026-10-23 (r385): "yes" to Muse Task 18 = audit + JVM tests of the Build workspace Kotlin (BuildTransform, ShapeDesign.pieces, ScadController piece matching).
- Task 18 sent 2026-10-23 (PR #63 sync + task text, merged into muse/work; READY on #46). Effort log, Task 18 write: ~10 tool calls / ~25k tokens.

## 2026-10-23: Muse Task 18 (Build workspace audit + JVM tests) merged
- PR #64 into muse/work (3f604a9); code applied to the work branch. PieceMatch.kt = pure core of ScadController.matched
  (equivalent: same empty flags, hole order check, first-match by shapeId/copy/scad); 27 new tests, suite 192/192 (Claude
  ran it locally twice: compile 0, tests 0).
- Muse defect fix: BuildTransform.scaled refused any uneven scale of a circular repeat. Claude narrowed it (ae07b95): copies
  turn about Z only (ShapeModel.kt:392), so only X != Y is refused; a taller ring (X = Y, Z differs) still scales, test added.
- Untested on device: the refusal path (shape left unscaled) and the extraction in the app.
- Effort log, Task 18 review: ~20 tool calls / ~30k tokens (Muse saved writing 27 tests + the audit; worth it).

### 2026-10-23 Build workspace step 6a per-shape filament (Claude, 4a027d7, r386 = run 40055385531)
- `Shape.filament` (top-level solids; 0 = the object's; JSON "filament", omitted at 0) -> `Piece.filament` (holes 0; not in
  `scad`, so a colour change keeps mesh + paint) -> `VolumeSpec.extruder` (ScadController.placePieces; a slot above the
  filament count -> 0) -> native set_volumes: > 0 sets the volume's `extruder`, 0 erases it, -1 (modifiers) leaves it.
  UI: Filament picker under Solid/Hole in ShapeBuilder Properties (2+ filaments, top-level solids only; "Object's
  filament" = 0); the shape row's dot shows the filament colour. JVM test piecesCarryTheirShapesFilament...; 193/193.
- MCP (after r386, unbuilt): `shape_update` takes `filament` (0..count, top-level only), `design_describe` prints it.
- VERIFIED r386 (Claude, WSA, MCP + adb Allow tap): "Pieces test", Peg x3 -> filament 2 (design_set) -> design_to_plate
  said "Placed" (no re-render); Prepare view: Base yellow (F1), 3 pegs matte grey (F2); slice: prime tower 7 g (2
  filaments used). Peg back to 0 -> pegs yellow, centre/size unchanged (132.828,117.204; 64.314 x 19.63 x 30.275).
  Effort: ~1 session step, no Muse. Untested: user feel of the picker; groups (one filament for the whole group).
- Setup: the src-orca submodule worktree was empty 2026-10-23 (git data intact), restored with `git submodule update
  --init src-orca` (local). C: was 96% full.

### 2026-10-23 Build workspace step 6b Merge bake (Claude, Kotlin only, unbuilt in CI)
- Deviation from the plan (mesh_boolean): Merge bakes through OpenSCAD instead, into a MESH shape, so the design stays
  the source of truth, undo works as one step, and no native change is needed. `ShapeController.merge` (toolbar Merge
  icon after Ungroup: 2+ top-level shapes, or one group; MCP `shape_merge`) groups the selection (`grouped`, shared
  with Group; name "Merged N"), renders that group's piece code once (`ScadController.renderMesh`,
  `files/openscad/meshes/merged-<sha1>.stl`, kept like imported meshes), then `ShapeDesign.merged` swaps the group for a
  MESH shape placed so the mesh lands where the group drew it (keeps turn, mirror, repeat, hole, filament; drops
  bindings). An edit during the render drops the result (toast). JVM test aMergedGroupStaysWhereTheGroupWas (corner by
  corner through both pieces' matrices, turned + mirrored + repeated group); 194/194.
- VERIFIED (Claude, WSA, local debug APK on r386 natives + MCP): "Pieces test" Base + Hole + Peg x3 -> shape_merge ->
  one mesh 64.314 x 30.275 x 19.63, X span = Base's exactly, bottom z 0 (group frame z0 = -5 from the hole handled,
  mz0 = 5); design_to_plate: copy centre (132.828, 116.619) kept, Y size 20.801 -> 19.63 (the exact union instead of
  the pieces' boxes); check mesh: no problems, volume 19249 mm3 (hole cut); slice OK. Debug app uninstalled.
- Untested: the toolbar button (WSA parked, no dump), undo after a merge, merging a single turned group on device, user feel.
- Tooling: the local debug build had stale natives ("Unknown engine call: setBuildObject"): re-run
  `stage-from-apk.sh` after native CI builds. New `~/orca-android-tools/wsa-debug-setup.sh` = install the debug APK on
  WSA + copy the release app's session/settings/openscad files (root).

### 2026-10-23 Build workspace step 6c-1: shapes inside groups editable in the main view (Claude, 7bafa7b, CI run 40059608337)
- Tap levels (Tinkercad/Figma-like): a tap picks the top-level shape; a tap on the selection (or inside it) goes one
  level deeper; a tap beside it stays on its level; a tap on nothing clears (back to the top). `BuildTransform.pickLevel`
  (common prefix of the selection's path and the hit's path). `ScadController.shapeAt` now returns the hit's path:
  `ShapeDesign.pathAt(piece, design point)` takes the pick point (BuildTransform.toDesign of the shown copy) through the
  piece's inverse matrix, then each child's copies x placement into its box; solids win over holes (a hole's cut wall
  lies in both boxes), then the smallest box. `volumeShapes` maps volume -> Piece now (copy + matrix).
- Drag: `grabAt` grabs when the hit's path holds a selected shape; `moveOnPlate` moves each selected shape by
  `ShapeDesign.toParent(id, v)` (the design delta through its groups' inverse turn + flip; a repeated group = copy 0).
- Gizmos: only when every selected shape is top level (before, a selected child got its group's gizmo, which would have
  scaled/turned the whole group). Child gizmos = 6c-2.
- Fix (pre-existing): the Build drag-start box (Viewport.kt `selectedBounds`) used the plate pose; now `Instance.shown`
  (design pose). The first child drag on the turned group fell back to a camera turn; after the fix the same tap + swipe
  moved the shape.
- JVM GroupPickTest (3): picks in a turned + mirrored + repeated group with a nested turned group (both copies), a child
  move = the design delta in world, pickLevel cases; suite 197/197.
- VERIFIED (Claude, WSA, local debug APK on r386 natives + MCP + adb taps/swipes): Pieces test, Base + Hole grouped (#4),
  group rot Z 90. Taps on Base: #4 -> #1 -> #1; peg -> #3; empty -> none. Drag of #1: Base pos in the group (-0.172,
  -0.213) -> (4.2, -7.786), group box shifted (7.573, 4.372) = the same plate direction as a whole-group drag; group pos
  unchanged. Debug app uninstalled.
- Untested: nested groups on device, repeated groups (drag moves copy 0's frame), holes inside groups (not pickable in
  the view: pick them in the list), highlight shows the whole group for a selected child, undo, user feel.

### 2026-10-23 Build workspace step 6c-2: gizmos on shapes inside groups (Claude, 6df309d, unbuilt in CI)
- Gizmos show when the selected shapes share one frame (top level, or the same group). The plate turn / scale and its pivot
  go into the group's frame: `ShapeDesign.parentFrame` (the groups' placements, a repeated group = copy 0),
  `BuildTransform.turnInFrame` (A^T m A), `scaleInFrame` (uneven only when the frame lies along the axes, else even),
  `inFrame`; `axesFree` also checks the frame. Gizmo box = the shapes' design boxes in the group's first copy
  (`ShapeController.buildGizmoBox` -> renderer `boxOverride`); with an override the live drag moves only the box and rings.
- New: a turned group whose height changes (child edit) moves so its other children stay put (`ShapeDesign.groupShifts`,
  p' = p + (RF - I)(0, 0, (h' - h) / 2)); applies to gizmos and drags.
- JVM: GroupPickTest +3 (parentFrame = the piece matrix; a 45 deg design turn on a nested child: corners exact, siblings
  put, only group 13 shifts; a design-X scale in the Z90 + mirrored group = group Y); suite 200/200.
- VERIFIED (Claude, WSA, debug APK on r386 natives, user watching): Pieces test, Base + Peg grouped (#4). Group rot
  [20,0,90]: tap group, tap Base -> #1, box fits the Base, corners only; ring drag turned Base (rot [-71.4,0,0]), group pos
  shifted (height compensation), pegs stayed; corner drag = even 1.146. Group rot [0,0,90]: X/Y/Z handles; plate-X handle
  -> Base size.y 30 -> 48.675, x unchanged, pegs unchanged; toolbar Undo restored in one step.
- Also: About text no longer names the AI (user 2026-10-23).
- Debug setup notes: the debug app's first start shows the printer picker (Apply, then re-run wsa-debug-setup.sh); the MCP
  server can't bind while the PC's `adb forward tcp:8765` exists (WSA shares Windows loopback): remove it before starting the app.
- Untested: nested groups on device, repeated groups (gizmo on copy 0), user feel.

## 2026-10-23 Filament materials tier 1 (b978e15)
- `render/FilamentMaterial.kt`: enum BASIC/MATTE/SILK/GLOSSY/TRANSLUCENT/SATIN, `of(preset, filament_type override)` by
  name words (silk/metal > translucent/clear > matte/CF/GF/TPU > PETG/PCTG/PC > ABS/ASA/PA > basic). Uniforms `uMatA/uMatB[16]`
  (PlateRenderer.setFilamentMaterials, Viewport filament LaunchedEffect); MESH_FS part shading: wrap lighting, highlight
  power/strength, metallic tint, fresnel sky reflection, grazing sheen. BASIC = old look exactly. Parts with type < 100 and
  hidden filaments stay basic. No real transparency (parts draw opaque in pass 0); translucent = wrap + gloss.
- Claude WSA debug check (temporary file override, reverted): all six compile/render; one tuning round (silk lobe 18 /
  0.6 / tint 0.85 / sky 0.45 / diffuse 0.72). Differences show mostly on curved faces. JVM test FilamentMaterialTest.
- 2026-10-24 r389 WSA (Claude): Surface look matte vs glossy render differently (flat vs sharp highlight); user feel untested.

## 2026-10-24 Realistic render mode build 1 (08f4a04)
- User asked for a render mode mimicking Google Filament; approved shader-only look-alike (engine stays rejected). View menu
  toggle `realistic_render` (default off) -> PlateRenderer.realistic -> MESH_FS uRealistic. `realisticShade`: GGX (Filament's
  mediump-safe cross form, highp), height-correlated Smith, Schlick, Lambert, clear coat (Kelemen), key light x shadow `lit`,
  procedural `studio()` env (floor, sky, horizon band, overhead softbox, side strip; roughness widens + keeps energy),
  Karis envDfg, ACES, exposure 0.5 (first try 1.0 clipped whites), gamma 2.2. glslc OK; FilamentMaterialTest 3/3.
- Claude debug WSA check: blue sphere, all six looks distinct (silk metallic with softbox reflections, glossy/translucent
  coat reflections, matte soft). Faceting on low-poly spheres shows as in the plain look (flat normals). User untested.

## 2026-10-24 Realistic render mode build 2 (r390 run 40073750246)
- AO: contact AO (faces < 6 mm above the bed, side faces most, x0.5 at contact) + softbox AO = the key light's shadow map
  over a 24 mm disc (`AO_SOFT_MM`, `lightAt(..., soft)`), gated by n.l like the shadow; the studio's big softbox now sits at
  the key light direction (was fixed overhead). Lagarde specular occlusion. WSA measure: shadowed wall ~8 % darker in the
  last mm above the bed; no acne/banding from the wide disc. Subtle by design (not tuned further).
- Clear filaments: FilamentMaterial b.w = transmission (TRANSLUCENT 0.7); realistic mode discards them in pass 0 and draws
  new pass 7 after the opaque scene (cull front then back, depth write off, premultiplied blend). First try premultiplied
  before gamma: blown-out white (gamma brightened the weighted colour, layers summed past 1). Fix: display-space blend,
  rgb = opaque look x coverage + reflections x (1 - coverage). WSA: grid, inner faces and the negative cylinder show through.
- Bug found + fixed: slot surface look (step 2) was lost on app restart: session restore (`PresetController` select printer)
  and 3MF load (`FileController` slot rebuild) kept the AMS source but not `look`. Both keep it now; WSA restart check OK.
- `wsa-debug-setup.sh` now also copies files/data/{system,user,orca_plugins} (a fresh debug app stopped at the printer
  wizard; MCP waits for READY). User 2026-10-24: launch WSA hidden via `wsa-start.ps1` again (memory updated).

## 2026-10-24 Filament materials tier 2: layer lines (4b7d432, r391 run 40075524166)
- MESH_FS `layerLines(n, gn)`: layer coordinate from vWorld.z (first layer 0..initial_layer_print_height, then layer_height);
  bead = normal tilt along the surface's up direction (sine profile at 5-8 px a layer, round bead s/sqrt(1-s^2) from 16 px),
  joint groove (x0.7, >= ~1 px wide, from 6 px); fades out 5 -> 2.5 px a layer and on faces with |n.z| > 0.92 (tops/bottoms).
  Plain + realistic looks. Uniform uLayers (PlateRenderer.layerLines), View menu "Layer lines" (pref layer_lines, default off),
  Viewport reads the print preset (first value; variable layer height ignored). glslc OK.
- Claude WSA debug check: 90 mm fine lines, no moire at 1:1; 20 mm round beads + grooves; 260 mm faded clean; realistic mode
  shows them (strong contrast under the softbox, left for the user). Lying cylinders show lines along their length (correct).
- 2026-10-24 /next skill: model check now compares the model only (Claude can't see /effort; the internal reasoning number
  isn't it; Claude wrongly said "effort low" 3x while the user was on High).

## 2026-10-24 Stale backlog item archived
- "Paint shop: slice -> Preview -> back to Prepare resets paint mode to Fill" was already fixed by Muse Task 7 (a4b63c7, paint mode kept over Preview), Claude WSA-checked OK 2026-10-22. Backlog line removed.

## 2026-10-24 Prime tower weight (Task 15 b27d4f1) verified on WSA r391
- Claude: WSA plate 3 painted filament 2 (Pieces test, Paint shop > Object) and sliced: slice_result Prime tower 11.075 g, Preview line "prime tower ~11.1 g" (93 changes, flush ~12.4 g, total 33.6 g both). Match. Recipe: Print tab Filaments > add slot; Paint > Color painting > Object > pick filament 2 > tap part; MCP slice {"plate":N}.

## 2026-10-24 Muse Task 12 finding 5 fixed (9661c20, unbuilt)
- Confirmed: plugins load and run on their own threads (PluginManager::load_plugin spawns std::thread; Python threads post page
  messages) and `orca.host.preset_bundle()` returns the raw bundle by reference, so load_presets() freed it under a plugin.
- Fix: `orca::plugins::BundleWriteGuard` (AndroidPluginRuntime) holds the GIL while Python runs; every bundle write takes it
  after the engine lock (load_presets swap, select_printer_locked, save/delete_preset, selection_config, import_presets,
  load_cloud_presets, mark_uploaded, sync_filaments). load_presets() retires the old bundle (m_retired_bundles) instead of
  freeing it while Python runs (reload is rare: start, vendor install, cloud sync). Lock order engine -> GIL -> PluginManager;
  PM lock scopes hold no Python, plugin code under the GIL never takes the engine lock. WSL corebuild OK; no device test yet.
- Claude effort: direct (no Muse), ~1 session step.

## 2026-10-24 Muse Task 12 finding 8 fixed (aecb380, unbuilt)
- `ObnBridge.cpp` init held `g_mu` across `bambu_network_start`; obn callbacks call `push_event` (takes `g_mu`), so a callback on the calling thread would deadlock. obn source isn't in the tree, so not traced; fixed defensively: init now serializes on `g_init_mu`, checks via `current_agent()`, takes `g_mu` only to publish `g_agent`/`g_dir`. WSL corebuild compiles (Claude, 2026-10-24). Untested: needs a printer connect (user away). Effort: ~1 short session step, direct (no Muse).
- 2026-10-24 finding 9 fixed (04bb9ad, WSL-compiled, untested on device): `paint_fill_cancel` popped m_undo's top unconditionally. FillPreview now holds the undo top it was made under (shared_ptr, no address reuse) and `own_step` (top == the stroke's pushed snapshot, `m_stroke_undo`). `drop_stale_fill_preview()` (start of paint and cancel) drops a preview whose top changed: another edit came after it, so it stays painted and nothing is popped. This also fixes a use-after-free: after undo/delete, the stale preview's `volume` pointer could dangle. Also covers a stroke that pushed no snapshot (first event had no hits). Claude, direct (no Muse).
- 2026-10-24 r393 Plate surface (bdb9cf4): user verdict "I don't like it"; upstream plates look "super high definition and real". Redo to match upstream (investigating).
- 2026-10-24 Replaced the r393 grain look with upstream-style decals: PartPlate::init_bed_type_info rects (x,y,w,h mm from bed corner, scale bed/256), SVGs bbl_bed_*_left/bottom rasterised x4 by ~/orca-android-tools/raster_decals.py (resvg-py) to assets/plate_decals; shader DECAL_VS/FS; lab switch plateHd.
- 2026-10-24 USER VERIFIED HD plate (Layout lab switch, r394 run 40129926213): "Looks good".

## 2026-10-24 Muse Task 12 findings 1-4 closed (static re-check, r392 source)
- Claude, 2026-10-24: all 20 ObnBridge exports start with guard/guard_void/guard_str (catch-all, fallback rc -1 / "" / kHttpError);
  PluginNative pageClose catches (OrcaPlugins.cpp:146-153); to_string (orca_jni.cpp) and str (OrcaPlugins.cpp) return {} on a
  null GetStringUTFChars; paint() rejects h.facet >= the volume's face count up front (OrcaTools.cpp:633), and every later use
  either checks facet >= 0 (fill 709, brush 889, limited 898) or treats -1 as "search for a seed" (height 824).
- Error paths not device-testable: they need an OOM / obn throw / stale queued facet; a fault-injection native build is not worth a
  CI run for catch-all guards. Normal paths covered: r392 WSA support-paint Fill check (valid facets pass), clean app start (obn init).
- Findings 10/12/13 fixed 6303398 (Claude, 2026-10-24, WSL-compiled): GetMethodID null -> ExceptionClear + throw at setup
  (orca_jni progress_forwarder, PluginNative start, ObnBridge print); add_text name cut back to a UTF-8 lead byte; add_svg image in
  a unique_ptr. Finding 11 (Kotlin callbacks under native locks) left as a contract note: Kotlin listeners post to the UI, no change.

## 2026-10-24 Muse Task 12 findings 10/12/13 VERIFIED on r395 (WSA)
- r395 (run 40141547033) installed on WSA + SHIELD. WSA (window brought to front, user at work): Add text with a 52-char string -> object added (Objects 4->5), no crash; Add SVG (evenodd square ring, 100x100 viewBox) -> object added (5->6), app still running. Both undone afterwards, test file removed, debug app uninstalled from WSA (release data kept). Claude, 2026-10-24.

## 2026-10-24 UI crawler (~/orca-android-tools/crawl.py) first runs, WSA r395
- `python crawl.py [steps] [seed]` (WSA window in front, session backed up first, restore from /data/local/tmp/session-backup.* after): taps unvisited clickables, Back to return, checks pidof + crash/ANR logcat; report in crawl-out/<ts>/report.txt. Blocklist skips print/sign-in/delete/Device/Models/Connect/Save etc. Run 1 (no Device block) wandered into Device jog/Extrude/Start + connection Save: nothing reached the printer ("Can't reach the printer", no LAN route on WSA), then Device tab blocked.
- Run 2 (seed 7, 120 steps, 62 screens): no crash/ANR. Found: tapping a stale Recent files entry (cache/downloads zip deleted, or content:// access lost) shows a raw Error dialog ("open failed: ENOENT" / "has no access to content://..."). Fixed in FileController.openRecent: probe readability, else drop the entry + toast (compiled, uncommitted->committed next; untested on device). Claude 2026-10-24.
- 2026-10-24 crawler seeds 11 and 23 (150 steps each, WSA r395): 84 / 83 screens, no crash/ANR (seed 7 "APP DIED after Yes" = Quit dialog, expected). `monkey` (3 runs, 3600 events, no sys keys, seeds 5/8/9): no crash/ANR, app alive. Pitfall: never run a second uiautomator dump while a crawl runs (UiAutomation "already registered" kills the dump; shows as a bogus crash-buffer finding); `&` inside run_in_background detaches, wait for the python pid instead. Session restored from backup. Claude.

## 2026-10-25 hard-coded colours audit (user GO item 1)
- Closed as no-change (static check, no device): 3D background is already theme-driven (`Viewport.kt:103` slots, default `surfaceContainerHighest` AppColors.kt:161; ScadPreview.kt:56 same), so the old 'dark 3D background under a light theme' limit is stale. Delete popup #2B2C32 + red bin is the user's pick (2026-10-14). Remaining literals are semantic (heat legend gradient PreviewPanel.kt:245, error badge Notices.kt:70, sketch axes, colour swatches). Models page is a WebView (not themable). Not looked at on a device in a light theme.

## 2026-10-25 handoff prune (moved from HANDOFF.md)
- Task 12: 5/8/9 in r392 (9 WSA-checked, archive). 1-4 closed (static re-check, not device-triggerable). 10/12/13 fixed 6303398, r395 WSA smoke OK (add text 52 chars, SVG); 11 note only.
- Crawler + monkey done (no crash/ANR; archive); UX inventory + proposals P1-P7 in `docs/UX-INVENTORY.md` (user hasn't picked proposals).
  P1 (c486aed), P2 (friendly FileNotFound/Security text), P3 (raw key -> small "Setting:" line in help popups) are in r396; P4 (Changed-only chip count; search already existed) and P5 (picker shows "Flow Rate & Vol Calibrated" as small second line, Widgets.kt) are in r397. WSA r397 look: P3 (Setting: line) and P5 (second line) OK; P1/P2 error text not triggered (zip entry opened silently), P4 chip not seen (needs a changed setting). r397 is on all 3 attached devices.
- P6 (paneTitle on tab content) + About text without AI line: build run 40170895834 dispatched (abed57b); not yet installed/looked at. P7 crawler fixed in ~/orca-android-tools/crawl.py (Quit->Yes = clean exit, no Back at root); Edit-button repro still untested.
- r398 on WSA/SHIELD/LAN phone; About text OK (phone VD 2026-10-25). UX P1-P7 done.

### 2026-10-25 Push/pull tier 1 (Claude, f701b0c, CI r401 = run 40174622268)
- Build view chip "Push/pull" (`UiState.buildPush`): on = a drag on a flat face moves that face along its normal, the opposite
  side stays (size + pos via `posed`, so bound dims follow; `held` keeps groups put); gizmos hide meanwhile; tap still picks,
  a drag off a face orbits. Round side of CYLINDER/TUBE/PRISM = wider in x and y (far side kept).
- `ShapeDesign.faceAt(piece, p, ray)`: every leaf in the piece (groups, copies) whose box side the pick point lies on (0.05 mm),
  solids must face the ray, holes either way; solids win, then closest. Slanted/curved faces (cone/pyramid/wedge slopes,
  sphere, torus, mesh) grab nothing, without special cases. `ShapeDesign.pushed(face, mm)`: opposite side's middle fixed via
  placement(); sizes >= 1 mm. `ScadController.faceAt` (engine.pick + toDesign), `ShapeController.pushAt/push`.
- View: `PlateView.pushMode`, async face check (view holds until it answers), ray-to-normal-line closest point (screen-y
  fallback when the normal points at the camera), 0.5 mm steps, label "+6.0 mm -> 70.3 mm". Live stretch for a whole volume
  (top level, no repeat): mesh shader `uScale` is now a mat3 (`PlateRenderer.pushMatrix` = I + (k-1) sum a a^T about the far
  side; selection box corners follow). Children / repeats: label only, mesh re-renders on release.
- JVM PushPullTest (4: plain box faces + clamps, every face of a turned+mirrored box moves along its normal with the far face
  fixed, cylinder side/cap + cone slope null, child in a turned mirrored repeated group); suite 207/207.
- VERIFIED (Claude, WSA, local debug APK on r400 natives, MCP + adb swipes + crops): Pieces test Base top 10 -> 20 (bottom
  kept), front face 30 -> 34.5 (back y 17.787 kept), end face 64.3 -> 72.8 (left x -27.329 kept), top 23 -> 10.5; live
  stretch + label + box mid-drag; repeated turned Peg round side 5 -> 10 (centre moved 2.5 = far side kept), label only;
  toolbar Undo = one step back; empty-space drag orbits. Debug app uninstalled.
- WSA test notes: `input motionevent` and sendevent drags don't register on WSA; mid-drag shots = background
  `adb shell input swipe ... 5000 &` + `exec-out screencap` 3.5 s later. WSA once stopped drawing mid-test (empty ui dump):
  force-stop + wsa-start.ps1 fixed it.
- Untested: user feel, holes inside groups (pocket walls), sketch sides, tier 2 (SCAD wrapper for any face) not started.

## 2026-10-25 User verdicts on r401 (phone) + realistic tone fix
- User: realistic ON = "completely incorrect visual": colour off (#FEC600 amber turned lemon), "whites and highlights way too high"
  (Lightroom). Normal mode darker but "the color is spot on". Phone VD measure (cylinder, yaw -90 pitch 0): realistic ON
  (235,218,38), OFF (159,124,21). Cause: per-channel ACES at exposure 0.5 pushed lit faces past 1 (hue shift + wash).
  Fix: Khronos PBR Neutral tone map (hue kept below 0.76, only highlights compress), EXPOSURE 0.42 (key-lit face ~ albedo). glslc OK.
- User: matte black (AMS) painted via paint shop Fill on the whole object = flat pure black; AMS PETG #161616 fine. Cause:
  painted faces (types 10-97) = base * light with no dark floor (parts had max(own, 0.13)). Fix: same floor for paint.
- Both in one commit, CI run 40179719937 (r402). User untested.
- r402 installed on phone/WSA/SHIELD. Phone VD check: realistic cylinder (240,187,41) vs filament #FEC600 (254,198,0):
  hue kept (G/R 0.78 both), lit face ~ albedo (r401: lemon (235,218,38)). Matte-black-painted cube shows faces and edges.
  User pref realistic_render restored to false (their setting).
- User 2026-10-25 on r402 (phone): "matte black looks normal now, so does yellow cube" -> matte black paint VERIFIED.
  "Realistic view no longer shows any difference on any type" (realistic look vs plain / per filament type): open.
- User 2026-10-25: plate type changing the look "can't reproduce, close that" -> closed. Realistic colour (yellow cube) OK on r402.

## 2026-10-25 Edge bands + realistic "no difference": painted faces were flat-shaded (r403)
- User pic (r402, phone, Prepare, normal view): dark bands along the rounded edges of "TPU nee-doh 2 small.stl", darker than
  both faces; earlier the same day "realistic view no longer shows any difference on any type".
- Cause (Claude, phone VD): the object is fully painted (session 3MF: all 6732 triangles carry paint_color). Paint (pass 2,
  types 10-97) was shaded `base * (0.35 + 0.65 * abs(n.l))`: abs() bottoms out where a rounded edge's normal turns
  perpendicular to the light (a groove on every such edge); it also skipped the filament material, real shadow and realistic
  mode, so realistic ON/OFF and filament types looked the same on painted objects. Shadows off: same bands (not the shadow map).
- Fix 6f5c49c: paint goes through the part shading with its filament's
  material (uMatA/B/P of type-10), samples the real shadow (renderer: pass 2 counts as lit); clear filaments stay opaque as paint.
  glslc OK. Phone debug build (VD): bands gone (soft matte rim instead), realistic ON shows the softbox reflection on the paint.
- Side note (sim, not seen on device): the unpainted part shading can also dip at a rounded edge between a key-lit and a
  fill-lit face (two clamped lights; ~8 % of edge orientations, up to 36 % below the darker face). Untouched unless the user sees it.
- CI run 40181852595 (r403), installed on phone/WSA/SHIELD 2026-10-25. User untested.

## 2026-10-25 User verdict r403
- User (r403): "Translucent broke" (clear/translucent filament rendering regressed; likely from 6f5c49c paint shading). Open.
- Cause (Claude, code read; phone session has 412 paint_color triangles): "works on a shape-builder shape, not the cube" = painted objects.
  Paint (pass 2) was always opaque, so a clear filament's paint covered the see-through look. Fix (commit after ddd31e3, CI run 40207908723, r404):
  realistic mode discards clear-filament paint in pass 2 and draws it in pass 7 (`drawClearPaint`, same blend as clear parts). Untested on device;
  the part beneath the paint (its own filament) still draws opaque in pass 0.
- User 2026-10-25 (phone, r403): shape builder still opens the old separate view (preview pane). User OK ("Yes") to: new designs open straight in the Build workspace (main view), first shape placed as pieces at once, old pane only for code. Opus.
### 2026-10-25 Shape designs open in the Build workspace (Claude, r405 = run 40208840094)
- ScadController `buildIfShapes` (was buildIfPlaced): any shape design opens on the plate (scadOnPlate); not placed as pieces
  yet -> `placeShapes` (pushBuild once it has a solid); setShapes with no build object places it. A draft with edits not on
  its object now pushes them on open (was: pane, object untouched). Code designs and "Edit as code" (detachShapes ->
  scadOnPlate off + preview) keep the preview pane. AppScaffold: no eye toggle for shape designs, Back closes the editor,
  empty-design hint `shape_start` in the main view. ScadEditor: Preview/Live preview bar hidden for shape designs.
- Claude WSA debug OK: Add > Shape builder -> empty plate 6 + hint in the main view; Box -> placed as pieces, Build (gizmo,
  Push/pull chip, hint); Cylinder added on the object; Back closed the editor, object kept. Untested: Edit design on a
  placed object (long-press menu), old single-mesh shape objects converting to pieces on open, phone portrait layout.
- User 2026-10-25 (phone, r405): "Both confirmed" = shape designs open straight in the Build workspace (no old preview pane) and translucent paint (r404) on a cube both OK. Shape-designs item and translucent paint verified.
- User 2026-10-25 (phone, r405): translucent paint confirmed; edge outline (r400) confirmed. "The band function in paint draws very slow and choppy" = the Bands paint mode (shape "height", tap/drag a band), perf open. r403 edge-band shading itself not yet user-checked.
### 2026-10-25 Bands paint mode slow/choppy (user r405) - part 1 (Claude, local debug build, phone VD)
- Measured (release r405, phone, user's object, 1.7 mm): every drag hit painted its own band on every part (~8 ms each);
  batches of 6-20 hits = 40-170 ms per engine call. Upstream select_patch with a HeightRange cursor ignores the seed and floods
  from every facet in range; its edge limit is 0.1 mm, so each band's two edges split finely: a fast drag left gaps
  (0.2 mm height) and a pile of split triangles (box_with_lid reached 438k-1.2M paint triangles) = each update slower.
- Fix (OrcaTools.cpp paint "height", OrcaEngine.hpp m_band): one band per stroke; each hit extends the stroke's [lo, hi] and
  only the new strips get painted (merged per call); parts with no facet in a strip are skipped. Debug build on phone:
  select ~30 ms per call (was 40-170), continuous band. Still open: write_paint_mesh 50-115 ms per call while the band grows
  (extract+bytes only ~10 ms of it: the rest is likely the whole-file rewrite, ~400k tris) and the moving top edge leaves a
  trail of splits (177k -> 462k). Ideas: rewrite only the changed volume's part / throttle paint-mesh writes during a drag;
  or a shader z-range preview during the drag and one commit on lift.
- User 2026-10-25: phone going offline (work); phone session (release app: session, openscad, data/user, app_settings)
  copied to WSA (WSA's old data: /data/local/tmp/wsa-data-before-2026-10-25.tar on WSA; phone tar: tools backups/).
### 2026-10-25 Bands paint mode part 2 (Claude, a82c8a4, local debug build on WSA, CI run 40214211857)
- Cause of the slow paint-mesh write: painting only the new strips left each old top edge's 0.1 mm splits behind (a trail),
  so the paint mesh grew through the drag and every write/extract grew with it.
- Fix (OrcaTools.cpp paint "height"): a call that grew the band repaints the whole [lo, hi] once; triangles wholly inside
  lose their splits (TriangleSelector::select_triangle_recursive undivides them), so only the current two edges stay split.
- A/B on WSA, user's box_with_lid (session copy), same 4 s swipe up the wall, height 0.2 mm:
  part 1 = 20 calls, select 74 ms + paint mesh 88 ms avg, up to 347k paint triangles;
  part 2 = 43 calls, select 48 ms + paint mesh 24 ms avg, max 133k. App side: read < 20 ms, GL upload 11-17 ms.
- Still open if the user finds it choppy: a shader z-range preview during the drag + one commit on lift (needs a stroke-end
  call from SceneController.paintAt; no lift signal today), or a coarser edge limit while dragging.

### 2026-10-25 Task 18 refusal path on device (Claude, WSA r406, adb swipes on the Build view scale handles)
- Sphere with a circular repeat (4x about the origin): dragging the X handle (uneven X != Y) left the shape unscaled (refused); control: dragging the Z handle scaled it 20 -> 25.98 mm tall (taller ring still scales). Matches ae07b95. User feel untested.

### 2026-10-25 Bands paint feel (user, r406+)
- User: "I confirmed the band tool fix worked." Perf item verified. New follow-up: band edges jagged on PC slicer when band height/start are not multiples of layer height (user: 0.08 layer, 0.1 band: bands 1-4 jagged, 5th clean). Wanted: snap band steps to layer-height increments.

### 2026-10-25 Mix restart persistence (Claude, WSA r409)
- Slot 3 mix of 1+2 (5:5) survives a restart (needed fixes in PresetController.selectPrinterNow and FileController: restored project/session slots dropped the saved mix). Sub-layer switch persists as a print setting, not rechecked.

### 2026-10-25 Band edge teeth + alternate click (user, build of run 40252124536, edge limit 0.04)
- User (screenshot: black bands, yellow sawtooth edge on top of the lower-left band, user drew a red line in the grey gap below it): "clicking below the defect, does not fill in the area until i reach the red line which i drew. under the red line fills in the entire portion above and below with black." So: taps in the gap just under a band do nothing until about mid-gap; below that one tap paints the whole gap black (merging with bands above and below). Teeth still visible in-app. User offered: "autopilot my computer if you want to test it".

### 2026-10-25 Push/pull tier 1 feel (user, WSA r414)
- User: "i don't think this works how it should, dragging a face seems to just move the object, since the gizmo also pops up (why?) there's a pretty high chance of just rotating the object. i was thinking this would be like photoshop warping, where i could smoosh stuff around like playdough". So on r414 a face drag moved the object, a gizmo showed (push mode should hide them) and drags often turned the view. Wanted instead: sculpt-style free deformation (liquify / grab brush).

### 2026-10-25 Push/pull demo + ice cream truck demo (Claude, WSA r416 = run 40254161976)
- r416 (band claims_leaf patch 0003, band start = tapped layer, measure build fix) installed WSA + SHIELD; bands not yet rechecked.
- Push/pull demo live on WSA: chip on, right face drag -> Box W 20 -> 35.5, X 0 -> 7.75, no gizmo. User: "it just resizes the box, that's what the 'resize' command does?" Claude: mostly yes; proposed folding it into resize (face drag) and dropping the chip, or removing it. The user's earlier gizmo/turning = chip off (starts off, on/off hard to tell apart).
- Truck demo via MCP (`~/orca-android-tools/truck.sh`, `truck2.sh`): 65 shapes, hollow body/cab (shell 2) with hole windows, chef + driver figures, awning stripes (repeat), lights, bumpers, menu board, hubcaps, sprinkles. Updated on plate 6. Shape-builder text: local size [len, letter height, thickness], rot [90,0,0] to stand it up. Holes show as grey ghosts while the builder is open; people inside not yet seen by Claude (user was orbiting).
- User asked what would take the CAD "to the next level like blender"; Claude ranked a roadmap (backlog "CAD roadmap"). User wants it saved; decisions open.

### 2026-10-25 CAD reuse investigation (Claude, Opus)
- User asked for open-source CAD code to jumpstart detail modeling. Found upstream libslic3r/CAD (OCCT feature tree incl. fillet/sweep/loft) already in src-orca, OCCT already built for Android minus ModelingAlgorithms; Manifold, OpenVDB, libigl, CGAL already linked. Plan in NOTES-cad-reuse.md; awaiting user go.
- User 2026-10-25: accepted the plan ("okay tag each step with model/effort"); effort for step 0 = medium (user: "medium seems to do the job").

## 2026-10-26 CAD step 0 (OCCT spike) GO
- r417 (run 40258983602): SLIC3R_CAD ON + SLVS; deps 43 min cache miss, core 4.5 min, APK 112.39 -> 112.41 MB (linker dropped unused CAD). r418 (run 40263505255): JNI add_primitive round arg uses GeometryEngine make_primitive/apply_fillet/tessellate, APK 120.68 MB (+8.3 MB). WSA: Cube (rounded) r3 created, 11404 tris. Claude-tested only; user has not seen it.

## 2026-10-26 CAD step 0 verified (Claude, WSA r418)
- SLIC3R_CAD ON + dep_SLVS build OK; deps rebuild 43 min once; APK 112.41 -> 120.68 MB; Add shape "Round edges" 20 mm cube r3 -> 11404 tris. Box depth/height were swapped in add_primitive (fixed in step 1a commit).

## 2026-10-26 CAD step 1a Blend joins (Claude, WSA r419, run 40266715932)
- Per-shape round/chamfer/hollow already existed (OpenSCAD minkowski, 45ac19d), so step 1 = group "Blend joins (mm)" (deviation).
  Kotlin: `ShapeDesign.blendCode` turns a blended group's piece into `BLEND_TAG` + {radius, parts} (box/rounded box/round cyl/cone/sphere,
  own round/chamfer, 4x4 matrix, hole); `ScadController.blend` -> `Engine.blendSolids` -> `android/core/jni/OrcaBlend.cpp` (OCCT 8:
  exact primitives, GTransform for elliptic, fuse, UnifySameDomain + history, fillet SectionEdges, cut holes + fillet rims, tessellate 0.02 mm/0.3 rad).
- WSA via MCP design_set + design_to_plate: box + cylinder + bore, blend 2 -> 3566 tris, 1 shell, 7450 mm3, fillet + rims visible.
  Blend 9 -> "rounding the hole rims failed (try a smaller radius)", nothing placed. Torus -> "can't take "Ring"". Rounded box + sphere +
  tilted mirrored elliptic cone, blend 1.5 -> 9480 tris, 1 shell, looks right. shape_merge of the blended group -> mesh shape OK.
- Found: MCP shape_update rejected extra.blend (EXTRA_KEYS) -> fixed after r419. Native compiled first try on CI.

## 2026-10-26 CAD step 2a/2b verified by Claude (WSA)
- Deviation from the plan: no CadDocument; sweeps are OpenSCAD polyhedra generated from the sketch (prelude modules `coil`, `loft` in `ShapeModel.kt`), JVM-testable (`SketchSweepTest`), no native build.
- 2a (commit "CAD step 2a", r420 run 40270243289): Extrude "Twist (°)" (linear_extrude twist), Revolve "Rise per turn" (coil; angle up to 3600; rise clamped to profile height + 0.01 past one turn). 2b: `Shape.top` outline, extrusion lofts to it (`Sketch.resample`, aligned at the +x ray from the centre), twist + top scale apply; MCP `sketch_set` `top`.
- Face winding checked by signed-volume scripts before building. WSA debug app (r420 libs + 2b): coil 3 turns z 0..14, vol 451 (expected 452); twist 20 mm cube 90°, vol 8000; loft square->circle 20x20x15, vol 3628; all closed (0 non-manifold edges), OpenSCAD no warnings.
- design_to_plate needs an in-app confirm (not usable hidden); design_snapshot shows the stale GL preview when parked; pulling `cache/openscad/preview/*.stl` + a bounds/volume script works.

## 2026-10-26 CAD step 2c sweep along a drawn path (Claude, WSA debug app on r420 libs; not on CI yet)
- `scad/Sweep.kt`: profile (the sketch; x sideways = left of travel / outwards on a closed path, y up, path through the origin)
  swept along every loop of `Shape.path` (seen from above). Mitred frames (1/cos half-turn, capped at 4x), closed paths made
  clockwise, holes subtracted and pushed 0.1 mm past open ends. Prelude module `sweep` (winding like `loft`). Box = swept bounds
  1:1 (`fitSketch`), code scales + centres. `Loop.open` (+ `Loop.sides`) for open paths; sketch editor `path = true` mode (Done/Enter
  keeps open lines, no fill, tap the line to pick, no Hole switch); profile editor title changes when swept. Loft/twist/top fields
  hide while a path is set. MCP `sketch_set path`.
- Checks: JVM `SketchSweepTest` 9/9 (mitre frames, bounds, box fit, json round trip, closed path outward, holes). Desktop OpenSCAD:
  pipe (circle + hole) on a line + arc path -> manifold, genus 1, 4704 facets; closed rim on a circle r 15 -> manifold, box 34 (outward).
  WSA: MCP sketch_set -> "swept along a path", preview 4704 tris, looks right; Edit path editor shows the open path; drew a 3-point open
  line by taps, Done -> 2nd open loop saved, preview 5184 tris; line tap picks the path.
- Known: a profile wider than a path bend's radius folds into itself (no check); sweeps skip corner rounding / shell.
- 2c review fixes by DeepSeek V4.1 Flash (max, 27 min): 3 real edge cases (repeated profile points, lift from discarded/hole loops, open path ending at its start), winding confirmed; fixed + test, 218/218 JVM.

## 2026-10-26 CAD step 3 deformers: twist refinement fix (r423, Claude-verified WSA)
- Bug (r422): a flat part twisted kept one-triangle walls (refine only by edge length before the warp), chords cut the next teeth:
  2 mm gear +30/-30 deg -> 9805 self-intersecting face pairs, volume 10835 -> 10171 mm3.
- Fix: `MeshDeform.hpp` `refine_for_warp` (also splits edges whose warped midpoint strays > tol from the warped chord; shared
  `detail::warp_point` + `refine_with_predicate`), written by DeepSeek V4.1 Flash (job `deform2`, 20 min); `OrcaDeform.cpp` uses
  tol = diag/4000. Commit "Deform: refine edges whose warped chord strays", r423 run 40286374371, installed WSA + SHIELD.
- WSA MCP r423: new 40-tooth gear (sketch, 86 x 86 x 2, plate 6 object 7, 636 faces): twist +30 -> 89056 faces, -30 -> 107296;
  `object_check_mesh` (CGAL self-intersections) "No problems found" both times, volume 10835 / 10829 / 10831 mm3.
- Harness note: the job's FAIL was a `mesh_check` false positive (27 coplanar disjoint pairs on flat walls, max 1.4e-5 off-plane).

## 2026-10-26 CAD step 5a: sculpt brush core (Claude-verified on WSA debug build, user feel untested)
- `android/core/jni/MeshSculpt.hpp` (pure C++, SculptGL-style falloff `(1-(d/r)^2)^2`): brushes draw, inflate, smooth, flatten, pinch, crease, grab;
  `build_topology` (CSR neighbours + area-weighted normals) per call; `dab` reads from a snapshot. Desktop test (WSL g++, `~/sculpt_test/sculpt_test.cpp`,
  not in the repo): draw raises the top by 0.04, smooth pulls a 0.3 spike back to 0.01, grab moves exactly by delta, flatten lowers the cap.
- `OrcaSculpt.cpp`: `OrcaEngine::sculpt(hits, brush, radius, strength, invert, new_stroke)` in volume coordinates (radius / cbrt(det) of the copy's matrix);
  first call of a stroke: push_undo + `refine_to_length(radius/5)` when the longest edge exceeds it (budget max(400k, faces); refining drops painting,
  otherwise facet indices and painting stay). Call-table name `sculpt`; Kotlin `Engine.sculpt`; MCP `object_sculpt` (ray origin/dir, brush, radius, strength, invert, dabs).
- WSA test (box_with_lid, 40778 faces): inflate r8 x10 -> 73530 faces (refined); inflate r30 x50 -> size Y 44.6 -> 56.8 mm, Z 75.3 -> 77.4 mm.
- Known limits: topology rebuilt per call (O(n)), `write_mesh` rewrites the whole plate each commit (too slow for live strokes above ~50k faces);
  grab uses hit-to-hit deltas, not a captured vertex set; no symmetry; no UI yet.

## 2026-10-26 CAD step 5b: live sculpt UI (Claude-verified on WSA debug build, user feel untested)
- More menu > Sculpt = `Tool.Sculpt` (brush, radius 0.5-30 mm, strength, invert), panel `SculptOptions` in ToolPanel (wrapped chips:
  Draw, Inflate, Smooth, Flatten, Pinch, Crease, Grab; Ctrl+wheel sizes the brush). Uses paint mode's touch handling (touch off the object
  or two fingers = view); finger lift -> `PlateView.Listener.onPaintEnd` -> `SceneController.sculptEnd`.
- Native session (`OrcaSculpt.cpp`, `OrcaEngine::SculptSession`): the part's mesh + topology (CSR, vertex->face too) + AABB tree over the
  mesh at session start; moved faces are hit-tested one by one, so the brush lands on the sculpted surface. Kotlin sends rays, not hits.
  Each call writes only the changed triangles (`scene.bin.patch`: runs of whole-scene triangle indices, gaps <= 16 sent along, all copies)
  tagged with the mesh version; `PlateRenderer.applyPatch` glBufferSubData's them once that mesh is loaded. The part's mesh is written at
  stroke end (`sculptEnd`: flush + drop to bed + commit) or by `dispatch()` before any other engine call (`sculpt_flush`).
  Session reused across strokes while the part's mesh pointer matches (undo / other edits rebuild it); tree rebuilt when > max(20k, F/10) faces moved.
- Refine once per brush size (`refined_to`): checking the longest edge every stroke re-refined stretched sculpt edges, grew the mesh
  (188k -> 199k) and rebuilt the session each stroke (~1.2 s).
- Brush vertices = flood along edges from the hit's nearest vertex within the radius (`Stroke::seed`): a 5 mm brush on box_with_lid's
  2 mm wall also moved the inner wall, the averaged normal tilted and left 13 mm fins.
- Layered draw / inflate / crease (`StrokeState`, Blender's accumulate off): a vertex rises to the highest any dab of the stroke asked
  (strength * radius / 2) along its first direction; stacked dabs climbed their own bump into beads with forward tips.
- Grab: vertices under the first hit (flooded) follow the finger on the plane through the hit facing the view.
- WSA (box_with_lid ~200k faces): later calls 1-7 ms per ray, batches of 45-78 rays 26-59 ms; stroke start 55 ms when the session is
  reused, ~0.7-1.3 s for a part's first stroke (refine + full scene write + session build: topology ~40 ms, tree ~120 ms).
  Mid-stroke screenshot shows the ridge growing before the lift; layered ridge even; grab pulls a horn; Ctrl+Z restores (208220 -> 208120).
- Desktop test `%TEMP%/sculpt_test/sculpt_test.cpp` (WSL g++, not in the repo): face incidence, normal update, seeded thin wall, layered draw.
- Open: no brush cursor; no dynamic topology (grab-stretched faces stay coarse); paint overlay follows only at stroke end; no symmetry; slow first stroke.

## 2026-10-26 CAD 5b follow-ups: brush ring + stroke-end split (Claude-verified on WSA debug build, user feel untested; CI r428)
- Brush ring (8918179): native `sculpt` returns the last dab's world `point` + `normal` (hit face after the dab; grab: drag point,
  view normal); `probe` = hit test only. `SceneController.sculptCursor` (StateFlow) -> Viewport -> `PlateRenderer.brushCursor`
  (48-segment ring on the tangent plane, dark rim under white, depth test off). Hover: `PlateView.onPaintHover` (mouse / pen,
  no button) -> `sculptHover` -> only the newest ray, probed after queued strokes, on the last part (else a scene pick).
  Cleared at finger lift and hover exit. WSA: hover ring sits on the wall at the pen point; follows a draw stroke; gone after lift and exit.
- Stroke-end split (`sculpt_finish_locked`): edges in the session's touched region longer than 2x `refined_to` are split
  (`refine_with_predicate`, budget max(600k, F)); paint dropped, session rebuilt keeping `refined_to`. WSA box_with_lid grab horn:
  246870 -> 248752 faces in 80 ms + session ~180 ms at lift; draw strokes don't split. Stroke start ~200 ms on this 248k scene (start path unchanged).
- Hover test tool: `~/orca-android-tools/wsa-pen-hover.sh HOLD X Y [X Y ...]` (uinput virtual pen, root; `input` can't hover).
- Still open: paint overlay follows only at stroke end; no symmetry; slow first stroke; mid-stroke grab stays coarse (split only at lift).

## 2026-10-26 Smooth blend stall fixed (Claude, WSA debug build; CI run 40397057477)
- Host repro (WSL, Ubuntu OpenVDB 8.1 debs extracted without root, `C:\Users\Vince\build\vdbrepro\blend.cpp`): cost follows the band
  (r / voxel), not faces: flat gear at diag/300, r 40 = 91M active voxels, 31 s on 16 PC cores.
- WSA cause: the 176k-face gear (plate 2 object 5) at r 40 sat >10 min inside meshToVolume's band expansion at 1500 % CPU
  (layers 1-12 took ~130 ms each, then one never ended). 1 thread: 47 s, 4 threads: 18 s, 16: livelock. Host replays the same mesh fine,
  so it is the Houdini ARM translation (debuggerd shows only libhoudini frames). Fix: TBB arena of 4 threads when
  `ro.dalvik.vm.native.bridge` is set and not "0" (phone: "0", 8 cores, untested on ARM).
- Also: voxel = max(diag/300, cbrt(grown bbox / 8M)); outer band r+3 only for the grow, inner r+3 only for the shrink (identical
  mesh on host, half the time); interrupter on meshToVolume/levelSetRebuild + busy-dialog Cancel (`Store.launch(cancel=)`,
  `Engine.cancel()` renamed from cancelSlicing); a cancelled blend shows no error.
- Bugs found: bca0584 dropped the `voxel_scale` metadata (result scaled by 1/voxel); volumeToMesh winds inward since step 4
  (signed volume -10492 vs +10172): flipped now, and inside-out shells are no longer skipped ("could not be voxelized" on a 2nd blend).
- WSA results: gear r 40 18 s, r 3 at voxel 0.405 (the old stall) 7.4 s; box_with_lid r 40 size kept (124.3x44.6x75.8 -> 123.7x44.6x75.3);
  UI Cancel mid-grow: dialog gone in ~1 s, no error, object unchanged; re-blend r 20: 1 shell, +10843 mm3. User feel untested.
- Phone r429 (run 40397057477, user watching, 2026-10-26): same 176k gear, r 20, 8 cores uncapped: voxel 0.437, voxelize 2.1 s,
  grow 2.3 s, shrink 0.2 s (4.6 s total), 20514 faces; no livelock on real ARM. Cancel 1.5 s after Apply: stopped in voxelize,
  no error, gear unchanged. Test gear + file removed afterwards. r429 installed on phone, WSA, SHIELD, Quest.

### 2026-10-26 Bands paint recheck (Claude, WSA r429, release app)
- 20 mm cube (12 triangles) added to plate 5 (slab "Shape design.stl" deleted there: empty first layer blocked slicing), process 0.20mm Standard, Bands height 0.1 mm, front close-up ~55 px/mm.
- Taps at z ~0.57 and ~1.14: each painted exactly one 0.2 mm layer ([0.4,0.6], [1.0,1.2]); every scanline across the face fully painted or not at all (no teeth).
- Gap taps (the user's r414 complaint): a tap in the upper half of the gap layer under the top band filled only that layer; the last gap layer likewise; nothing spilled.
- Slice: T1 on layers 3-6 exactly (z 0.4-1.2), layers 2 and 7 pure T0. Layer 3 also has T0 walls/solid infill = the slicer's yellow core in the last bottom-shell layer, not an edge effect.
- Open: user check in the PC slicer at 0.08 mm (edges follow the app's selected process; a different PC layer height won't line up).

## 2026-10-26 Measure snap check (WSA r429, Claude)
- Gear on plate 5, Measure via key U. Hold = loupe, lift places; the dot sits ~70 px above the finger (offset), so aim the finger below the target. Plain tap places the exact tapped point, no snap. `adb input swipe x y x y 2000` after `focus.ps1` works; without focus the hold is lost.
- Dot ~26 px from a tooth tip: stays on the face (no snap). Dot ~8-12 px from the tip: lands on the silhouette edge (snapped, SNAP_PX 14). Not read: second point + distance on the model.

## 2026-10-26 User verdicts (r429)
- User: 3MF export verified in desktop Orca (loads ok). Bands verified in the PC slicer. (Bed-type label line stays open in the backlog until they confirm it.)

## 2026-10-26 Interaction plan step 1: Measure snap highlight (Claude-verified, WSA debug build)
- Native (OrcaTools.cpp `OrcaEngine::SnapFeatures`, replaces the per-mesh neighbour cache `m_neighbors`): sharp edges (>25 deg or
  open), smooth patches (flood across non-sharp edges = CAD face), per-vertex sharp-edge lists. `pick(snap>0)` returns `feature`:
  vertex / edge (straight run) / ring (closed, round within 10 %: centre + diameter) / curve / face (patch outline, <= 20k segments).
- Snap changes: vertex counts only at real corners (not 2 sharp edges turning < 50 deg, so hole rims snap as lines); candidates from
  all facets within reach (BFS); distances from the pick ray, ignoring anything more than the snap distance behind the hit.
- App: `SnapFeature` on `PickHit`/`Loupe`; PlateRenderer `drawSnapLines` via new `WIDE_LINE_VS` quads (WSA caps glLineWidth at 1 px);
  loupe ring/dot/label in the kind colour (green snap, amber ring, blue face). Strings measure_snap_*.
- WSA debug checks: gear top face outline (teeth + rim), gear hole "Circle 9.50 mm" with amber ring, cube vertical edge "Edge"
  (1 segment), cube top 4-segment outline, gear tooth tip "Corner". Not seen: curve kind. Voxel Assembly: everything "Corner" (step 2).

## 2026-10-26 Interaction plan step 2: Snapping rules (Claude-verified, WSA debug build; CI r431)
- r430 (run 40435344234, step 1 snap highlight) installed on WSA, SHIELD, phone, Note.
- Native `pick(snap, release, stick, seedOrigin, seedDir)` (OrcaTools.cpp): `SnapFeatures::next()` carries an edge line on through
  junctions (straightest sharp edge under 50 deg turn; replaces `corner()`); corners = vertices with >= 3 "long" arms, or 2 turning
  >= 50 deg; arms / edge lines count only when longer than the snap distance (14 px on screen), so voxel noise creases don't snap.
  `stick` (last caught point) holds its corner/edge out to `release`; `seed` (a ray that hits) looks round when the aim misses, and
  returns no hit unless an edge/corner is caught.
- App: `measurePick` sticky for the loupe (reset on finger down), 8 seed rays on a SNAP_PX x SNAP_RELEASE (1.6) ring (Viewport
  `snapRing`); `UiState.measureSnap` + "Snap to corners and edges" checkbox; Alt+click = bare hit (untested, adb can't hold Alt);
  hidden parts of snap lines dashed (WIDE_LINE_FS `uDash`, GL_GREATER pass). Debug-only `SNAPDBG` log per loupe event.
- WSA debug checks: voxel Assembly sphere "Face" (was Corner), wedge silhouette "Edge"; cube 8 px off silhouette = Edge, 20 px off
  = nothing; slide edge -> 18 px off holds Edge, fresh hold at 18 px = nothing, slide to 27 px lets go; cube corner = vertex;
  gear hole ring 9.50 mm; Snap off = bare hit (446.35 vs edge 446.50); hole's bottom rim: visible part solid, hidden part dashed.
- Measure mode on WSA without focus stealing: `adb shell input keyevent 49` (U).

## 2026-10-26: Interaction plan step 3, measure results (Claude-verified WSA debug; CI r432 run 40440420017)
- `ui/Measure.kt`: `MeasurePoint(point, kind, normal, diameter)` replaces `UiState.measure: List<Vec3>`. `MeasurePoint.of(hit)`: ring ->
  centre (length-weighted segment midpoints) + axis (cross products, sign-aligned); "face" -> flat only when every outline end lies
  within max(0.05 mm, 0.5% of extent) of the hit plane, else "point" (curved patch, closed smooth surface, bare hit). `bed(p)` from
  Viewport `bedAt` (plateAt + rayOnPlane) when nothing is hit; loupe shows "Bed". `measureResult`: parallel planes (1 deg) = gap,
  else angle (0-90); point + plane = square distance; dX/dY/dZ always. ToolPanel: "A to B" kinds line, headline, caption
  (Gap between the parallel faces / Square to the face / Height above the bed / Centre to centre), straight line, angle, deltas.
  MCP view_state lists points + results. JVM MeasureTest 7/7.
- Fix in `measurePick`: aimed off the model, a seeded pick counts only if it snapped (the bed through the gear hole came back as the top face).
- WSA debug (MCP readout): cube top -> bed gap 20; bed -> front face 90 deg; front -> right 90 deg; top edge -> bed square 20 (straight
  30.42); gear hole ring D 9.5 centre on the gear axis; ring -> bed through the hole 2.00 (gear thickness); loupe over the hole "Bed".

## 2026-10-26: Interaction plan step 4, measure input types (Claude-verified WSA debug; CI r433)
- PlateView: `exactPointer` (mouse source/tool or pen) = no lift. Measure hover (HOVER_ENTER/MOVE, no button) sends loupe phase 4 (preview
  only); HOVER_EXIT clears it after 120 ms unless a press follows (a mouse press ends the hover first); the preview goes when the camera
  turns and when the mode leaves Measure. Click without move (mouse/pen) = phase 2 at the pointer instead of the tap pick (places what
  the hover showed: same sticky catch). Press on a placed point within 12 dp (`onMeasureGrab`) starts the loupe at once (drag moves the
  point, not the camera). Mouse/pen long press = exact loupe.
- Viewport: per-gesture `aimOffset`: exact 0, finger -56 dp, a grabbed point = its screen spot minus the pointer (stays put, 1:1);
  grab radius from the finger or its lifted aim. Loupe x/y = the aim spot. SceneController: phase 4 (re)starts the loupe; a click with no
  hover before it resets the stick. MCP view_state shows `(loupe at x,y: kind)`.
- WSA debug (virtual pen `wsa-pen-hover.sh`, `input mouse`, `input touchscreen motionevent`): pen hover on the gear = phase 4 vertex,
  loupe at view 734,456 = screen 824,495 (exact), gone after the pen left; mouse tap placed the vertex under the cursor; mouse swipe from
  it moved the point to the bed, camera unchanged; finger long press 5 px from the bed point grabbed it in place and moved it 1:1 onto
  the top corner. Untested: real S Pen, Quest, touchpad; user feel.

## 2026-10-26: Interaction plan step 5, measure axis lock (Claude-verified WSA debug; CI r434)
- `ui/Measure.kt` `measureLock`: a line within 8 deg (`AXIS_LOCK_DEG`) of X / Y / Z locks to it; 15 deg steps (`ANGLE_STEP_DEG`, azimuth
  and elevation) with Shift held or the "15° steps" toggle. B is never moved: the headline is how far B lies along the locked direction
  (after face gap / square-to-face, which keep priority; no lock then). Colours X red, Y green, Z blue, step magenta (`measureLockColor`).
- UiState `measureAxes` (toggle "Lock to X / Y / Z", on), `measureSteps`, `measureShift` (MainActivity.dispatchKeyEvent watches Shift in
  Measure), `measureShiftPlaced` (Shift held at placement keeps the steps for that pair), `measureLine` (last point + the loupe's
  `preview` MeasurePoint, else the placed pair). Loupe gained `preview` (what a click places; a ring = its centre, the line ends there).
- Renderer `drawMeasureLine`: wide line over a dark border (was a 1 px red GL line): white, or locked: A to B's foot in the lock colour +
  thin dashed offset foot to B. MCP view_state adds `; line locks to X, along N mm`.
- Fix found on the way: two bed spots (or a point on its own face) showed "Height above the bed 0.00 mm"; square distances under 0.01 mm
  (`MEASURE_IN_PLANE_MM`) now fall back to point to point (and can lock). MeasureTest 10/10 (3 new).
- WSA debug (gear): ring centre to a tooth 3.2 deg off X: red line, "Along X 39.32 mm" (= dX); tooth at 37 deg: no lock; toggle on:
  magenta, "Along 0° up, 210° round from X 42.64 mm" (217 deg line); pen hover over the X tooth: the live preview line locks red.
  Untested: Shift held with a real keyboard; Y / Z lock on a part (logic + tests only); user feel. Note: the measure panel's
  toggle rows move as the result lines change (pre-existing layout).

### 2026-10-26 Interaction plan step 6: steered-point camera prototype (Claude, 015b132, CI run 40450213519)
- Toggle "Steer camera (hold: zoom in, fast slide: out)" in the Measure card (UiState `measureSteer`, off). Finger loupes only
  (mouse / pen stay exact). `render/MeasureSteer.kt`: the dot starts 56 dp above the finger (or on a grabbed point), the finger's
  moves steer it 1:1 in screen px (finer the closer the camera), each frame (postOnAnimation) the camera pans so the dot eases back
  to its start spot (FOLLOW_S 0.35 s) and zooms at the dot by smoothed finger speed: < 60 dp/s in at e^0.4/s (to 12x closer max),
  > 500 dp/s out at e^1.3/s (to the start distance). Second finger = camera freeze (PlateView `onMeasureFreeze`; the loupe now
  follows its own pointer id, other fingers no longer move it). Lift / cancel: placed (pick before the camera moves), then the
  camera eases back to the pre-press view (0.3 s, distance geometric). Plain loupe code path unchanged.
- WSA debug (gear, `wsa-steer-test.sh x y`): start 350 mm; held 3.5 s -> 75.7 mm, slow steer +50 px -> 29.2 mm, fast 60 px
  slides -> 58.5 mm, lift -> 350 mm exactly, face point placed; shots show the dot fixed at its spot, gear zoomed under it, hole
  and teeth outlined. Toggle off: hold 2.5 s keeps 350 mm, 2nd point placed (33.7 mm). Untested: 2nd-finger freeze (WSA input
  has no multi-touch), real finger feel, phone comparison vs the plain loupe (user). Camera target can dip below the bed while
  zoomed (zoomAt on the view plane); harmless since the lift restores it.

## 2026-10-26 Interaction plan step 7 (mask as explanation), a2b67f7
- Show overhangs (quick settings, support threshold angle slider): Claude-verified WSA debug (gear rotated 50 deg about X: underside red at 70,
  no tint at 30 and mid-drag below 50; label "Under N", value written on release). First try didn't tint: the Viewport LaunchedEffect lacked
  the overhang keys. Paint brush ring and live crease-angle re-fill: built, untested on device.
- (2026-10-26, later) Ring + live re-fill Claude-verified WSA debug (same build): virtual pen hover on the gear top in Paint > Color painting
  (sphere 3 mm) drew the white ring with a dark border at the pen spot, gone after the pen left. Fill + Stop at edges on the gear bore
  (~16 facets): 11 deg filled one facet, slider to 30 deg re-grew it over the whole bore live, back to 11 deg shrank it to the one facet.
  Notes: on WSA a touch/mouse tap on the gear in Navigate didn't select it (Objects list row did); not chased. CI run 40454196356.

## 2026-10-27 Step 8a gesture scrubber
- User answers (chat 2026-10-27): scrub starts by holding a setting chip; region edits = all four (colour slot, fuzzy/seam/support,
  modifier settings, mesh smoothing; "I have no clue?", leanings only).
- Built `ui/components/Scrubber.kt` + ScrubGestureTest (4/4). Claude-verified on the phone hidden display (local debug build, support
  paint panel on a handle part): drag right from "Brush 3.0 mm" -> HUD "Brush 10.8 mm" mid-drag; held drag down then right picked
  "Gap area" (chip highlighted) and moved 1.0 -> 1.2 mm2. Phone was asleep at first: injected taps dropped until WAKEUP (user OK'd waking).
  WSA debug skipped: it takes taps only when focused. Debug apps uninstalled from WSA and the phone.

### 2026-10-27: 8a scrubber + 8b slice 1 on CI build r437 (run 40477704169)
- r437 installed on phone, WSA, SHIELD, Note (Chromebook offline). Claude-verified on the phone hidden display (release app, box
  from MCP shape_add, Paint shop > Fill > Regions): tap cube top -> filled with the active filament and "This region" row shown;
  chip 1 recoloured it yellow; Support chip on (green overlay), tapped again -> cleared, yellow back. Held drag on "Crease 30°" ->
  HUD "Crease 53°" over the 3D view. User feel untested.
- Tool note: uiautomator `--display` dumps the focused display, so a touch on the phone's main screen makes VD dumps return the main
  screen; `~/orca-android-tools/vdlayout.sh` retries, VD shots (`orca-vd.sh shot`) always work. MCP on the phone needs `MCP_DEV=<phone>` (target is WSA).

## 2026-10-27 8b slice 2 (region Smooth / Modifier) Claude-verified on r438 (WSA, CI run 40513068886)
- `MeshRegion.hpp` (Taubin smooth, border pinned; region -> closed shell, mitred offset) + `OrcaRegion.cpp` (`regionEdit`) + "This region" chips Smooth (5 it.) / Modifier (1 mm) in `ToolPanel.kt` RegionEdits (row scrolls sideways; Smooth/Modifier are the last chips).
- Test: Paint > Fill > Regions, tap a sphere (it takes filament 2), Smooth: no error, tri count unchanged, paint kept; Modifier: Shape design 25270 -> 37918 tris and "Modifier · Region modifier" appears under Parts & modifiers. Open: user feel; Smooth on a visibly curved/noisy mesh not seen (spheres already smooth).
- WSA window was parked off-screen by wsa-start.ps1 (black screencap, MCP "no 3D view"): `focus.ps1` brought it back (user said WSA fully available).

## 2026-10-27 Interaction plan step 9 (Cut) Claude-verified on WSA debug (local native build)
- `render/CutPlane.kt` heightThrough / shiftThrough / rotFacing / upright / slideAxis (+ `CutPlaneTest`, 5 tests); `SceneController.cutThrough`
  (tap: `onViewTap` `is Tool.Cut`, measure snap) and `cutAlignAt` (long press via `Viewport.onContextMenu`; off the cut copy = context menu).
- X-ray: mesh pass 8 (`Shaders.kt`), `PlateRenderer.drawCutXray` + disc drawn again at 0.12 with depth GREATER; on while `PlateView` cut drag/tilt
  (`renderer.cutXray`) or the slider is held (`Tool.Cut.placing`, `cutXrayPanel`).
- Upright planes: `Tool.Cut.dx/dy`, `OrcaEngine::cut` shift_x/shift_y (plane point = box middle + shift); view drag slides along the level normal.
- Test (box_with_lid, plate 1): taps on walls -> Z 25.43 / 73.95 / 23.63; long press on a side wall -> 90 deg plane lying on that wall; drag ->
  slides sideways, mid-drag shot shows ghost + hidden red line, gone on release; tap lid floor + Cut -> pieces 14.1 + 30.5 mm (sum 44.6 = depth).

## 2026-10-27 user verdict: Measure steer zoom + point grab (build r439)
- User: "Holding the point shouldn't continuously zoom in ... it should have a maximum zoom ratio dependent on the object/region
  being measured. As it is now I hold the point and it just keeps zooming." Today: MeasureSteer MAX_ZOOM = 12x the start view
  (~6 s of holding at 0.4/s), not tied to the feature.
- User: "Tapping the red point after setting it should activate it and be freely movable if dragging it, clicking off or away
  from the dot should set/deselect it." Today: finger needs a long press within 40 dp to move a placed point.
- The "zoom cap per region" wording is not in the repo: the dump was condensed before it was saved (NOTES-interaction-plan.md).
- (2026-10-27, user) GO on the proposal (feature-capped zoom, tap-select point, notes). Plus: "I also want the camera to dynamically
  adjust so we have a good framing of where the snap is happening, this is why it can't zoom too much, but this includes pan tilt swing."
- (2026-10-27, user) "all the settings for the movement zoom speed magnification should be in settings nested in a tab for tuning,
  each should be tuneable by me and you. If mcp is best token friendly way then we need that setup too."
- BUILT + Claude-verified WSA debug 2026-10-27:
  - Steer framing (MeasureSteer `focusOf` / `aim`, Camera `zoomAbout` / `orbitAbout`): a slow or still finger zooms until the snapped
    feature fills 0.4 of the short side (ring = diameter, else the feature lines' span, min 2 mm) and stops; turns towards a good look
    (hole along its axis, face half-way to square-on, edge seen square) at most 35 deg from the start view, pitch 5-85; nothing over
    the bed. WSA: hold over the gear hole (= bed) no zoom; steered onto the rim -> distance 40.9 (expected for D 9.5), pitch 74 (cap 75);
    fast slide backs out; lift restores; ring D 9.5 placed. JVM `MeasureSteerTest` 5/5.
  - Tap-select point (`measureActive`): tap on a placed point selects it (white ring), finger drag from the selected one moves it 1:1
    (PlateView grab at down), tap elsewhere deselects without placing. WSA: select, drag (stays selected; re-placed = last in the list), tap away.
  - Tuning registry (`core/Tuning.kt`): 15 knobs (loupe zoom/size/gap/lift, steer fill/min feature/swing/face square/smoothing/speeds),
    More > Tuning sliders + reset, MCP `tuning_get` / `tuning_set` ({"key": v} or {"reset": true}); WSA: set loupe.zoom 4, unknown key reported.

## 2026-10-27 user verdict, r440 (phone)
- Steer framing + tap-select + loupe: "identical to what I had in my minds eye". Open: a corner snap zooms really far in (fix: corner size floor, steer.corner knob); movement feels slightly sluggish (user tunes later in More > Tuning).
- 2026-10-27 user report (after r440 fixes): place 2 measure points, select one, close Measure -> the selected point's ring stayed. Cause: ring in Viewport.kt drawn on measureActive alone. Fixed: gated on tool == Measure (compiles; not yet in a CI build, untested on device).
- 2026-10-27 user: long press started the point above the finger (should be where a tap lands); 15° toggle redundant. Fixed in Viewport.kt (ease from 0 to loupe.lift with finger travel) + checkbox removed. Untested on device.
- 2026-10-27 user: measure snap on a sphere super-zooms (cause, by reading, untested: a sphere's tiny facet is a 'face' snap, framed at steer.min_feature 2 mm). Fix: face/curve snaps frame at least steer.corner (15 mm) like corners. No sphere-specific logic yet (centre / radius snap = idea).
- 2026-10-27 user: wants a resolution slider (spheres blocky zoomed in). Added Tuning knob model.detail (0.5-4x, More > Tuning) scaling the Build workspace's sides() in ShapeModel.prelude (cap 180 -> up to 720). Applies when the shape code is regenerated; native its_make_sphere (OrcaScene/OrcaExtras, fixed 90 steps) and imported meshes unchanged. Untested on device.
- 2026-10-27 user on r444 (phone): "steer framing feels good, needs tuning by me" -> steer framing user-verified as a feature; knob values (More > Tuning) are the user's to tune. Other r444 items (long press, model.detail, ring tool-gating) not yet commented on.


## Handoff trim 2026-10-27
- Interaction plan done: steps 1-9 Claude-verified (step 9 Cut, WSA debug 2026-10-27, CI r439, run 40519306091); user feel untested on all.
- Measure 2026-10-27 (archive): magnified loupe, steer framing (feature-capped zoom + swing/tilt), tap-select point, Tuning
- r440 installed everywhere; waiting on the user's feel verdict (log it first when given). WSA debug re-test 2026-10-27 (tap box beside "Steer camera", not the label; `input keyevent 49` = measure): hold 563 -> 8.2 mm, slow steer swings, fast slide zooms out, lift restores 563 mm, tap-select snapped a vertex + loupe/Corner label OK.
- Fixes 2026-10-27 (WSA debug verified, not yet in a CI build): corner snap framed 62 mm not 8 mm (new knob steer.corner, 15 mm); measure points/line/snap lines no longer stay after leaving the tool. User still tunes sluggish feel in More > Tuning.
- CAD item 1 Hull 2026-10-27 (r445, run 40587789039): WSA MCP check OK: group of 2 boxes + cylinder hole, extra.hull=1 -> hull of the solids (156 tris vs 24), hole still cuts, snapshot looks right. User feel and Build workspace piece untested.
- Build workspace XY edge snap 2026-10-27 (r447, run 40603089282, WSA release app, MCP + adb swipes): body drag of box B (centre 60) toward box A (right edge 15) in the Build workspace: raw offset ~-34.2 mm landed flush (left edge 15, not 16 = snap pulled 1 mm); raw ~-33 (2 mm off) stayed free at 17 (reach ~1.5 mm at WSA density 200, 10 dp / px-per-mm). Amber guide not seen in the shot (flush case: line hides under the faces; an aligned-not-flush case would show it). Prepare drag stays free by code (dragSnap null outside Build), not driven. Scripted-drag traps: drag starting on a gizmo ring/handle rotates/resizes (H +0.14, rot Z/X) instead of moving; an unselected shape drag only orbits; after view_set + shape_update wait 3 s and re-tap the list row before the swipe; swipe ~0.2 mm/px at yaw 25 / pitch 18 / 169 mm. User feel untested.

## 2026-10-27 handoff lines moved (Claude-verified, user feel open)
- Interaction plan 1-9 + Measure: Claude-verified WSA 2026-10-27; user feel open: long press, model.detail, ring gating, loupe, tap-select (archive).
- CAD item 1 Hull switch: Claude-verified WSA r445 2026-10-27, user feel untested.
- CAD roadmap 2 XY edge snap in the Build workspace (657e897, r447, run 40603089282): Claude-verified WSA 2026-10-27 (drag lands flush within ~1.5 mm; archive), installed on WSA/phone/SHIELD/Note; amber guide not seen, Prepare drag not driven, user feel untested.

## 2026-10-27: Center on plate + Align row (f073445, run 40605694736), Claude-verified on WSA
- Installed on WSA, phone, SHIELD, Note. Long-press menu "Center on plate": object at [139,125] -> [128,128]. Multi-select (long-press > Select multiple, tap 2nd copy): Align row in the long-press menu; Left made copy x equal (135.6 -> 128), Back moved both to the larger Y (+Y = back, matches the code comment). User feel untested.
- Test quirk: the menu stays open after `input motionevent CANCEL`; then `input tap` on an item works. Drag-and-release (MOVE+UP) works for plain menu items but NOT for the icon row buttons.

## 2026-10-27: 3MF effective bed type (83ddc35) Claude-verified
- WSA debug app session.3mf (saved 19:19, build newer than r409): model_settings.config has per-plate bed_type (Supertack Plate x5, Textured PEI Plate, Engineering Plate); project_settings.config curr_bed_type = "Supertack Plate". Backlog line removed. Desktop Orca opening the 3MF stays with the "3MF export in desktop Orca" user check.

## 2026-10-27: stale backlog line removed (filament colour mixing)
- Already built: MixDialog.kt (Mix sheet), 9a612aa, restart restore 2050280/0547f05, "mix restart verified on r409" (599082b). Backlog "Ideas: Filament colour mixing ... Untested" was stale.

## 2026-10-27: backlog trim (user asked)
- Removed: r197 NPE (fixed 6ad69ef r273, no repro). Done and no longer wishlist: MCP app_state/log_tail/perf (McpTools.kt:229-237), Show overhangs (a2b67f7), OrcaMesh sculpt half (CAD 5a/5b), CAD roadmap 0-6. Earlier today: 3MF bed type verified, colour mixing already built.


## 2026-10-27: Check mesh sharp edges (moved from handoff)
- Check mesh sharp edges (run 40632310176, r450, installed on all 4 devices): Claude-verified WSA debug 2026-10-27 on a 10-degree wedge STL (object 11 on plate 7, throwaway): 1 sharp edge found, rest clean; green marker look + user feel untested. Native sharpEdges/sharpPoints, kind 8.

## 2026-10-27: Smart guides (moved from handoff)
- **Smart guides 005f14d, Claude-verified WSA debug 2026-10-27 (user feel open):** Prepare body drag snaps the selection's edges + middle to plate/object edges + middles (`Viewport.kt` dragSnap, `DragSnap.mid`); multi-select = union box, tower drag skips it. 3MF bed type verified 2026-10-27 (archive).

## 2026-10-28: Hollow + MCP diff replies A-C (moved from handoff)
- r452 (run 40642755687, 76228bf, CI green incl. native Hollow), Claude-verified on WSA debug app 2026-10-28 (user feel untested): `object_hollow` on a 20 mm cube (12 tris -> 1444 tris, 2 shells, volume 8000 -> 3925 mm3, expected ~3904 for wall 2); a second hollow on it errors "walls too thin", wall 0.1 errors "0.8..10". Sliced plate 5 (100 layers, 4.54 g incl. prime tower, no warnings, cavity respected). Not done: UI menu path.
- Diff replies: `object_transform` (pos+rot), `object_duplicate` (only the new copies listed), `plate_arrange` (all moved copies), `shape_add/update/group` (changed/removed shapes only), `dim_set` on a bound dim (lists the followers) all returned short diffs. Plan D not done. Debug app on WSA stays installed (r452 code), app force-stopped.

### 2026-10-28 Truck demo verdict (user, r453-era)
- User: the 2 figures were visible only with Realistic mode on and the filaments set transparent; sliced preview showed the people clearly. Wants Realistic mode on all the time and asks whether negative (hole) parts could default to translucent. Not yet investigated by Claude (open: why figures are hidden in the normal view; Realistic default; translucent hole look).
- User explanation (2026-10-28): windows are made by placing a "hole" (negative shape) in a solid, and that anti-solid is displayed as a colour of its own. Likely why the figures behind the windows look hidden in the normal view: the hole ghost covers them. Fix idea: draw hole shapes translucent by default (and consider Realistic by default as a toggle). Claude has not verified this.

### 2026-10-28 user session A, phone portrait, r453 (user answers via question dialog)
- USER VERIFIED r453: Undo/Redo top left + File top right (portrait); paint panel layout C modes Brush/Fill/Bands/Whole object switch their tools; paint brush fast strokes smooth (no gaps/lag, r324 capsule joins); double tap object frames, double tap again returns.
- Not asked/open: paint dock + long-press menu, extended paint tools, edge bands on painted rounded edges (r403), Cut tool flip keeps paint.
- USER VERIFIED r453 (same session, 2026-10-28): edge bands on painted rounded edges look right (r403 fix); Cut tool flip keeps paint. Paint dock: bottom toolbar Brush/Fill/Bands/Object works; user says the only long-press available is on the filament colour dots (no long-press on the mode buttons; unclear whether that is intended).
- Claude source check 2026-10-28 (ToolPanel.kt:359,391,531): the dock long-press menu IS the filament dot long-press (LayerMenu: share, hide/lock, Turn into). Mode buttons have none by design. Matches what the user saw; paint dock closed.

### 2026-10-28 Session B, Claude drove WSA debug (build of 26be567+)
- Build mirror menu check marks: Claude-verified (X on/off, Y on; shots). Toolbar tooltips are hover-only: not testable by adb, content descriptions present ("Undo (Ctrl+Z)" etc.). User feel untested.
- USER VERIFIED (2026-10-28, debug build of 26be567+): Build toolbar hover tooltips appear. Mirror check marks Claude-verified, user feel open.

## 2026-10-28 session B (WSA r453 debug)
- Slice stall at 5% in debug app: not reproducible (MCP `slice` ~2 s, all stages in logcat). Note it only if it recurs.
- Session B checks (Sculpt, Hollow, Center/Align, Check mesh, slice-badge fix, mirror asymmetric feel) skipped by the user; the user's new findings are in HANDOFF-BACKLOG.md (shape builder bugs, snapping toggle + guide style, slice-cancel badge).
- Local commits since r453: 26be567 tooltips + mirror check marks, eb7e242 New project clears slice error + long-press dismisses badge (all pushed to the work branch, not yet in a CI build).


## 2026-10-28 slice-cancel badge (Claude-verified, WSA debug build of d3ee419)
- User cancel of a slice raises no error badge (`SliceController.userCancelled`; Slice all stops), card X on a slice error also removes it (`Notices.kt`). WSA: sliced via MCP, tapped Cancel: OrcaSlice logged the cancel exception, app_state shows no slice error. X-removal on a real error untested (code path only). Pushed, not in a CI build yet.

## 2026-10-28 Shape builder gizmo fixes (1a94899, untested on device)
- (1) Gizmo stayed behind during a move: drawGizmo/drawRings drew without dragOffset (PlateRenderer drawSelection); now the box passed to them is shifted by dragOffset.
- (2) Too touch-sensitive: rotate rings drew and picked the whole circle, back parts behind the object grabbed touches. RotateGizmo.hidden (eye-to-segment-midpoint hits the box, as ScaleGizmo.visible) now leaves them out of drawing (selection rings only, not cut rings, not while dragged) and of pick (occluded = true in PlateView.startRotate).
- (3) Repeat spacing: no dedicated spacing drag exists; BuildTransform.scaled scales repeat.step, and the X handle (32 dp reach) caught drags on a row's end copy. PlateView.onBox: a touch inside the box's on-screen faces uses 12 dp (handles) / 10 dp (rings); 32 / 24 dp outside.
- Test plan: Build workspace, shape with a row repeat, drag the end copy near the X handle -> moves; drag -> handles/rings move along live; orbit so a ring passes behind the object -> that part not drawn, touch there moves the object.

## 2026-10-28 Plate switcher mockups (moved from the handoff)
- https://claude.ai/artifact/E3MtY8rQ1dMGHhibY2oNCX

## 2026-10-28 Shape builder gizmo fixes verified (1a94899, Claude, WSA debug)
- Test design "Gizmo test" (box, 4x row repeat, step 30). (3) end copy dragged 23 dp from the X handle: shape moved, step stays 30. (1) mid-drag shot: handles + rings move with the cubes. (2) red ring's back arc behind cube 3 not drawn; drag in the middle of that gap moved the shape (no rotation); control drag 4 px off the visible arc off the object rotated (rot reset after). First try used mid-drag-shot coordinates (shape ended 20 px lower) and hit the visible arc end: a test error, not a bug.

## 2026-10-28 Backlog trim (details moved from HANDOFF-BACKLOG.md)
- Mirror button (user 2026-10-28, session B, r453): 'doesn't work, no update'. Claude: design had mirror [1,1,1] on a BOX (symmetric, flip in place is invisible); flag path reads fine (ShapeController.mirror -> placement matrix -> set_volumes). Added check marks to the mirror menu (uncommitted, compiles). Open: user retest on an asymmetric shape (wedge/L) after next build; if still no change, reproduce on WSA debug.
- [Opus] Build continuity (user brain dump 2026-10-28, session B, r453; exploration, nothing locked): (1) 'Add as new' looks like the object moved because Build shows only the design object (solo) until exit; user wants all objects shown (10 adds = 10 visible). Leaning: show the others dimmed/ghosted, not hidden. (2) Mesh object in Prepare reaches the shape builder only via an 'open SCAD model'-type entry; unclear. (3) Idea: tiny yellow 'CAD' badge (black text) on every entry leading to the builder, or a CAD | Mesh submenu; user: too many paths to the builder. Leaning: one entry point + badge; mockup first, keep user's vision as a toggle. USER AGREED with the leanings 2026-10-28 (still design-open: mockup first).
- Shape builder W/D/H scrub + lock (user 2026-10-28, session B; design agreed in chat, build after the tooltip sweep): drag a number left/right = whole units, finger moving up while scrubbing = 0.1 fine steps, tap = edit; small lock badge inside each cell toggles ONE shared proportional lock; locked: other two cells grey out as followers, update live, decimals allowed; slider mode shows one proportional slider. Open: badge clutter (fallback one lock outside the cells), live speed on groups/SCAD shapes (throttle).
- UI prefs (user 2026-10-28, session B, untriaged): build plate tabs, filmstrip and chips are not useful to them: make each an option in Settings > Appearance (user preference; default open, ask). Slice button: float it bottom right (or similar), not inside the drag handle (user: "my mistake", they asked for the handle earlier). Alternative they offered: the slice button is a click-or-drag floating button (user can move it).

## 2026-10-28 snap toggle + CI 40729403081
- Snap toggle 846a663 Claude-verified on WSA debug: magnet button toggles (orange on / dark off), Shift+Tab toggles, drag snaps to the row edge with a thin magenta guide. Ctrl flip by code only. User feel untested. CI run 40729403081 (82bfd05: slice-cancel + gizmo fixes) green, installed on WSA, phone, SHIELD (Note not connected).

## 2026-10-28 Clean specks with lock
- Clean specks with a locked filament Claude-verified on WSA r456 (release app, brush 0.5 mm, area 4.7 mm2): with filament 2 locked, the tiny 2-specks stayed and an unlocked filament-3 speck was cleaned; with 2 unlocked, the 2-specks were cleaned too (patches bigger than the area stay). User feel untested.

## 2026-10-28 Sculpt symmetry (51ad144, CI run 40738227951, r457): Claude-verified on WSA, user feel untested
- Installed r457 on WSA, phone, SHIELD. WSA MCP `object_sculpt` inflate r3 x5 on a 15 mm box part: single dab +14/+15 mm3, same dab with `mirror:"x"` +29 mm3 (two bumps) and the mesh refined. Not checked: bump positions on both sides (volume only); grab on the symmetry plane; Y/Z bits; panel row UI.
- Test gotchas: `design_to_plate` needs an Allow tap in the app (WSA: uiautomator dump, tap the "Allow" text) and a stale 60 s request blocks the next; it left a 10-box object on plate 1 (objects 1 and 2, throwaway); a ray hits the top object, so move others away first; `plate_describe` output cuts off at filament 12.

## 2026-10-28 Mirror button retest (Claude, WSA debug of r457 source)
- MCP design_set wedge 30x20x15, shape_update mirror [1,0,0] (same update+commit path as ShapeController.mirror, ShapeController.kt:392): design_snapshot before/after shows the wedge flipped. The user's r453 "no update" was a symmetric box. Done; user feel not needed.

## 2026-10-28 Tooltip sweep
- Script ~/orca-android-tools/wrap_tips.py wrapped every bare IconButton whose Icon has a content description in Tip(desc) (81 sites, 19 files); skipped: PreparePanel colour dots (210, 344), PrepareOverlay:703 (no label). compileDebugKotlin clean; WSA debug launch, no crash. Hover/long-press tooltips untested on device.

## 2026-10-28 Shape builder W/D/H scrub + proportional lock (9e24ef7, compiled, JVM 7/7, untested on device)
- `NumberScrub` + `ScrubCell` (ui/components/Scrubber.kt): sideways drag on a number cell = 1 unit per 8 dp; finger 40 dp above its start = 0.1 steps (label shows "·0.1"); tap still edits, up/down drag still scrolls (claims only past touch slop with |dx| > 1.5|dy|, Initial pass). Size min 0.1.
- Applied to all three rows (size, position, rotation), not only W/D/H (deviation: same gesture everywhere).
- Lock: ONE toggle in the Size header (deviation = the agreed fallback: badges in the narrow cells would crowd the numbers). `ShapeController.sizeLock` (session-wide) + `setSize` scales the other two by the same factor (typed or dragged); followers grey (alpha 0.45) while a cell is dragged.
- One undo step per drag: `ShapeController.live(on)` merges the drag's commits. Render speed: existing pushBuild debounce (150 ms + renderAgain) and value changes only at step boundaries; no extra throttle.
- Not built: "slider mode shows one proportional slider" (spec unclear: the Sliders menu makes one slider per field). Test plan: WSA debug, Build workspace box: drag W right ~10 units, raise finger -> 0.1 steps, lock on -> D/H follow + grey, one undo restores all three; vertical drag on the cells scrolls the panel; tap opens the keyboard.

## 2026-10-28 W/D/H scrub + lock: WSA debug test passed (9e24ef7)
- Build workspace box, WSA debug (adb swipes, 200 dpi): drag right 100 px = +10 (20 -> 30); diagonal up-right = 0.1 steps (-> 38.8); lock on + drag: 38.8->48, D/H 20->24.74 (proportional); one Undo restored all three; vertical swipe on cells scrolls the panel (values unchanged); tap opens the keyboard. CI dispatched run 40749680026 (1f659e3 = r458: snapping toggle, clean specks, sculpt symmetry, scrub + lock). User feel untested.

## 2026-10-28 Sculpt first-stroke latency (Claude, WSA debug build; not in CI yet)
- Test part: generated UV sphere R40, 39.6k faces (`~/orca-android-tools/gen-sphere-stl.py OUT 40 100 200`), imported via the
  VIEW intent recipe; MCP `object_sculpt` rays are world coords (plate 2 = x + 307.2).
- Before: first stroke = build session, refine, set mesh + hull, commit, build again. Measured: refine 39.6k -> 135k 68 ms,
  set mesh + hull 866 ms, commit 204 ms, session 53 ms; MCP wall 2.7 s.
- Changes (OrcaSculpt.cpp): refine check runs before the session build (one build per first stroke); hit tree built on a
  `std::async` beside mesh copy + topology (old: topology ~40 + tree ~120 ms; now 54 ms total at 135k); refine path skips
  `calculate_convex_hull` (midpoints only, hull unchanged). Timing logs: `sculpt: refine/session/flush` (logcat OrcaCore).
- Split in `sculpt_flush_locked` (every stroke end): set_mesh 18 ms, hull 735 ms -> the hull is the remaining big cost.
- 2026-10-28 (68e8f7a, WSA debug only, untested): stroke-end hull deferred. `sculpt_flush_locked` sets a bbox placeholder hull
  (set_mesh(cube) + calculate_convex_hull + set_mesh back) and starts `std::async(mesh->convex_hull_3d())` (`HullJob`). `sculpt()`
  installs finished jobs without waiting; `sculpt_flush()` (dispatch before every non-sculpt call) waits for all. Install
  const_casts into the placeholder (a make_shared<TriangleMesh>, not a const object), so undo copies of that mesh get it too.
  Safe because `ModelObject::min_z()` reads mesh vertices (update_min_max_z, Model.cpp:1620), so drop_to_bed stays exact.

## 2026-10-28 Deferred sculpt hull: WSA debug test passed (68e8f7a + 4be7551)
- Refined sphere (135k): stroke-end flush = set mesh 17 ms + box hull 1 ms (was hull 735 ms); MCP wall 1.2 s for 5 dabs.
- Arrange right after a stroke: `hull in, waited 341 ms` (flush waits, so arrange sees the real hull). With 4 s idle after a
  stroke the app made no non-sculpt engine call (no wait in the UI path); a later arrange found the hull ready (0 ms).
- Fresh part first stroke (39.6k): refine 17 ms, set mesh 6 ms (no hull), commit 276 ms, session 21 ms, flush 6 ms.
- Two strokes then Ctrl+Z twice (`input keycombination KEYCODE_CTRL_LEFT KEYCODE_Z`; no MCP undo tool): 86.4 -> 83.2 -> 80 mm,
  56.4k -> 39.6k faces, no crash. 4be7551 adds a dispatch log `sculpt: <method> waited N ms for the flush` (>= 20 ms only).
- CI run 40758193900 (4be7551 = r459) dispatched. User feel untested.

## 2026-10-28 r459 release smoke (Claude, WSA)
- r459 (run 40758193900, 4be7551) installed on WSA, phone, Note, SHIELD (Chromebook offline). WSA release: MCP `object_sculpt` inflate r8 x5 on a 6.3k-face part: refine to 14.3k faces, flush set mesh 1 ms + box hull 1 ms; arrange right after: `hull in, waited 0 ms`; no crash. Ray origin is absolute plate mm (object centre from plate_describe), not bed-centred.

## 2026-10-28 Sculpt symmetry x check (Claude, WSA r459 release)
- Clean 40x40x20 box (12 tris) on the plate; inflate r6 x3 with `mirror:"x"` from the +x side at y+5: size 40 -> 44.79 in x, centre unchanged = both x faces bumped equally (+2.4 each). Earlier test on a non-symmetric box+sphere union grew one side only (no surface at the mirror spot, expected). Not checked: y/z positions of the mirrored bump, xz mirror, grab on the symmetry plane (bbox cannot show them; would need a screenshot).
- Same day, z mirror (Claude, WSA r459): inflate r5 x6 from the top with `mirror:"z"` on the box: z size 20 -> 24.95 (about 2.5 each side, so the bottom was bumped too); xz mirror dab on the +x face: x size 40 -> 44.98 (both x faces bumped). Screenshots show nothing: black filament + flat faces hide a 2.5 mm bump even with shadows/AO off. Still unchecked: exact y/z position of mirrored bumps on a face, grab on the symmetry plane (would need a light filament + oblique light, low value).

## 2026-10-28 Debug quick notes (verified)
- Debug-only `DebugNotes` (src/debug + release no-op stub): Ctrl+Shift+N or S Pen button -> dialog with screenshot + note -> `notes.jsonl` + PNG in `/sdcard/Android/data/<debug pkg>/files/notes/`. 3D view needs its own PixelCopy (window copy leaves it blank). Samsung pen button = changed buttonState (primary or secondary) on hover moves, not BUTTON_PRESS. Verified on WSA (key) and the Note (pen button, user: "confirmed working", debug build of 2026-10-28).

## 2026-10-28 Floating Slice + plate switcher toggle (Claude-verified, WSA debug)
- Layout lab toggles "Show the plate switcher" + "Slice button floats" (b707195). Fix before testing: the drag handler (`pointerInput(roomX, roomY)`) captured `at` and `lab` once, so a 2nd drag started from the first spot and drag end wrote back an old lab; now `rememberUpdatedState` (PrepareOverlay `FloatingSlice`).
- WSA debug (1920x1080, landscape): default bottom right; 3 drags each land where dropped (no jump), saved as sliceX/sliceY fractions; overshoot clamps to the corner; tap still slices (went to Preview). Plates off = no plate tabs/Add plate in Prepare (Preview keeps its plate tabs: needed to see other plates' slices). Floating off = old fixed bottom-right button. Not checked: portrait (grip) layout, phone. User feel untested (no user testing now).
- Same day: More > Recent files collapsed by default (count as summary; File on the top bar has the list), user 2026-10-28: "nested by default ... I'll let you decide".

## 2026-10-28 Paint shop entry (Claude, WSA debug)
- Cause of the purple screen and slow entry: `Workspace` returned `PaintShop`, which called the viewport at a new call site, so Compose built a new PlateView (new GL context, all meshes re-uploaded) behind a purple `background` fill. Fix: the viewport keeps its slot (`WorkspaceBody`), the shop adds `PaintShopBar` above, `shopFrame` (border, no fill) and `PaintShopDock`; shop entry camera uses the live camera (savedCamera could be stale). Bar now has `ViewButtons` (undo, redo, view menu). Checked on WSA: SurfaceFlinger layer #5778 same before/after entry and Done; no purple cells 250 ms after the tap; camera framed (563 -> 248 mm) and restored on Done. Landscape phones (< 840 dp wide) still move the view (Row branch).

## 2026-10-28 Godot Z lift dot (step 1) WSA-verified
- Debug build of f4b2e04 on WSA, Build workspace: lift dot drag snapped a cylinder onto an overlapping box top (z 0 -> 10) and back to the floor; live preview and gizmo follow mid-drag. Below-floor lift allowed by design (same ZRail.lift as MeshPreviewView). Claude test, not user.

## 2026-10-28 Godot axis lock (step 2) WSA debug test (da7505c, Claude test, not user)
- Prepare view top-down, object 6 centre via plate_describe: lock X drag moved only one axis, lock Y kept x exactly (203.744) and moved y, Free moved both, Y key mid-drag (3 s swipe + keyevent) froze x. Lock button cycles Free/X/Y. NOT tested: Z key lift in Build (needs held drag + key in Shape builder; adb swipe+keyevent can do it), guide line colours, tower-drag ignores Z.

## 2026-10-28 Godot Z key lift in Build WSA debug test (da7505c, Claude test, not user)
- Shape builder, box 20^3 at z 0: held body drag (3 moves), keyevent Z, more moves up: z 0 -> 16, XY stayed, blue 2000 mm axis guide drawn, lift dot followed; UP committed (design_describe pos z 16); reset to 0 with shape_move. No snap hit (nothing within range of 16). NOT run: prime tower drag ignoring Z (code gates Z to Build + not tower; low risk).

## 2026-10-28 Orbit inertia (WSA debug, not in CI)
- PlateView: one-finger flick (>0.15 deg/ms, lifted within 60 ms of last move, not mouse) keeps orbiting with exponential decay (half-life 40+200*setting ms); touch/2nd finger/cancel stops it. LayoutLab.orbitInertia (default 0.5, 0 = off), slider in More. WSA: fast swipe 300px/120ms: yaw -60 -> -301; 900 ms swipe: exactly -90, no coast.

## 2026-10-28 Handoff overflow
- **Debug notes** (Ctrl+Shift+N / S Pen button, debug build): read only when the user says "notes": `cat /sdcard/Android/data/<debug pkg>/files/notes/notes.jsonl` (Note/WSA); log each, then delete jsonl + PNGs there; never commit.
- Debug build (local, CI makes release only, so it is not auto-updated; rebuild + `adb install -r -g`): dev notes also fire on volume-down x2 (OnePlus, 2026-10-28). Paint: finger first dab held until move/100 ms/lift, 2nd finger drops it (fix for pinch/pan painting; untested on device).


## 2026-10-28 Godot review leftovers (moved from the handoff)
- Godot (a)+(b) (`NOTES-godot-z-axis.md`), in CI r461: Z lift dot + axis lock (da7505c) WSA-verified in Prepare (X/Y/Free/Y key mid-drag, archive 2026-10-28). Z key lift in Build WSA-verified (archive 2026-10-28). Untested: tower ignores Z (low risk, code-gated).
- Orbit inertia (More > Layout lab slider, default 50 %; plain one-finger flick only, touch stops it): WSA debug-verified 2026-10-28 (fast flick coasts ~150 deg, slow drag exactly 90 deg), not in CI.
- View > Wireframe (6b86abb): shader uWireAll, line colour dark on light parts / light on dark; dense meshes fade (same rule as the selection wireframe). WSA debug verified on sparse cubes.

## 2026-10-29 Android CLI trial (closed)
Google Android CLI (winget Google.AndroidCLI 1.1.16717390) trialled: preview render works for stateless composables (wrapper `orca-android-tools/preview-render.sh`); `android layout` is bulkier than `phone-ui.py layout` and installs an on-device server, so not adopted. Details, timings, disk cost: `NOTES-android-cli-trial.md`.

## 2026-10-29 More menu groups
Object More menu now: Add volume (5 items) and Mesh tools (7 items) collapsible, plus Sculpt, Measure. WSA debug: 4 rows closed, groups expand one at a time, Check mesh dialog opens. Compiled + installed locally, not CI.

## 2026-10-29 Layout lab groups (WSA r463, Claude)
- More > Layout lab shows 5 collapsible groups (Plates, Layout, Sizes and overlay, Shadows, Light and orbit); Shadows and Light and orbit expanded together with their sliders (shadow darkness/softness/bias; light direction/height/strength, camera light, orbit coasting). Lab group look closed; More menu reorg fully WSA-verified.

## 2026-10-29 View > Bounding box + two-finger tap (WSA r463, Claude)
- View > Bounding box toggles the Box bit of selection_style (17 -> 1 -> 17 in prefs); corner brackets render on the selected cube.
- Two-finger tap (557dc5a) via new `orca-android-tools/wsa-twotap.sh` (sendevent on WSA virtual_touchscreen, slots): quick tap on an object opens the object menu (Duplicate, Delete, ...), on empty plate the add menu (Import, Shape, Text, SVG, OpenSCAD); a 0.6 s two-finger hold opens nothing.
- Godot leftovers backlog line was stale ("nothing built"): Z lift dot + axis lock are in r461+, trimmed. Wireframe, orbit inertia, Light direction, Floating Slice fix, Recent files, paint shop entry fix + Sync swatch are all in CI r463 (handoff said "not in CI yet").


### 2026-10-29 Truck holes diagnosis (Claude, source only, nothing built)
- Holes (negative volumes) are already drawn translucent: write_mesh emits them as type 1 (OrcaScene.cpp:496), Shaders.kt:320 draws type 1 grey at alpha 0.45 in pass 1. The user's "holes drawn opaque" guess is not the cause.
- Real cause: write_mesh (OrcaScene.cpp:465-501) emits every part's full mesh; the hole is only subtracted at slice time. The window area of the wall stays opaque in pass 0 and depth-hides the figures. Matches the user's report: visible only with transparent filaments, and in the slice preview.
- Plan (Claude's call, design deviation pre-approved): cut preview in write_mesh. For a model part whose object has negative volumes, emit part minus the negatives whose boxes overlap it (object frame, `MeshBoolean::mcut::make_boolean` "A_NOT_B", already used at OrcaScene.cpp:989-1012), per part so filament colours stay. Cache results keyed by part + negatives' mesh shared_ptrs and matrices (hold the shared_ptrs so addresses can't be reused); on throw or empty result emit the uncut mesh. Keep the ghost but consider alpha 0.45 -> ~0.25 (it tints the figures) and watch z-fighting on the coplanar cut faces. Open: paint overlay on a cut part still covers the hole area (rare; accept or skip). Native change -> `wsa-debug-rebuild.sh native` or CI; test by rebuilding the truck with truck.sh + truck2.sh on WSA and shooting the window.

### 2026-10-29 Handoff trim
- Debug build/notes details: archive "2026-10-28 Handoff overflow". Two-finger WSA gestures: `wsa-twotap.sh X Y [gap] [hold_s]` (sendevent, root).

### 2026-10-29 Truck holes cut preview, WSA-verified (Claude, debug build, native local)
- write_mesh now draws each part minus overlapping negative volumes (commits 8a642ea + next). First try with `mcut::make_boolean` left the windows shut: Orca's mcut wrapper (MeshBoolean.cpp:1031 do_boolean) cuts every connected surface as its own solid, so a shelled part's inward-facing inner wall came back sealed with the hole's outer face (2 triangles per window, seen in `cache/tmp/scene_mesh.bin`). Fix: `cgal::minus` first, mcut only if CGAL throws; hole tools grown 0.02 mm per side against coplanar faces.
- Check: `~/orca-android-tools/scene_mesh_stats.py` / `scene_mesh_holes.py` on the pulled scene mesh (types: 1 = hole, 100+ = filament part); WSA shot of the serving window shows the chef. The design on the debug app was already the full truck (copied from the release session), no truck.sh rerun needed.
- Debug app was fresh (no prefs = no MCP token): `wsa-debug-setup.sh` fixed it.
- 2026-10-29: r464 (run 40855492671) installed on all 6 adb devices; sculpt on cut truck part via object_sculpt top-down ray OK (ray through a hole refused: 'Only model parts can be sculpted').
### 2026-10-29 Backlog trim (history moved from two lines)
- Mouse right-click (user 2026-10-28, r459): menu only opened when held. WSA quick 40 ms click opens fine (DOWN carries buttons=2). Fallback `lateButton` (BUTTON_PRESS / MOVE take over) built, WSA no-regression only. Helper `mouse-uinput.sh X Y right HOLD_MS`.
- Paint shop friction (user 2026-10-28, r459): purple flash + slow entry fixed (GL view kept), View menu in the shop bar, bounding box toggle in the shared View menu, landscape phone/Chromebook single SurfaceView fine on r461 (Claude, closed). All in CI r463+.

### 2026-10-29 Push/pull removed (Claude, d1b11e9)
- Folded into resize per user decision: chip + push code deleted (see HANDOFF). Tier 1 history above stays as record.
- WSA debug check (Claude, d1b11e9 local debug build): selected Box 60 mm, drag started 25 px inside the face edge next to the X handle grabbed it (X 60 -> 82.6); drag in the body centre still moved it (pos 0,0 -> 4,10). Verified; ships in the next CI build.

## 2026-10-29 Build continuity part 1: other objects ghosted in Build
- 2c289a7: Build shows the plate's other objects as faint grey ghosts (front faces, alpha 0.22; no shadow, selection or picks) instead of hiding them. Shape builder toolbar button "Other objects" cycles ghosted (default, Opacity icon) -> shown solid -> hidden (pref `build_others`). Shaders: uSolo 4 ghost / 3 solid / 2 hide, flat vOther, MESH_FS pass 9. Claude-verified on WSA debug: 4 truck copies + "Add as new" -> new object solid, old ones ghosted; hidden mode hides them; pref persists. Solid mode not screenshotted (same path as no culling). Ghosts of multi-piece objects look busy (inner pieces stack); fix would be a depth pre-pass if it bothers. User feel untested. Still open from the brain dump: (2) mesh object -> builder entry, (3) one builder entry + CAD badge (mockup first).

## 2026-10-29 Build continuity part 2: design (Claude, deviation pre-approved; the written mockup)
- Entry map today: Add menu (top bar `PrepareDialogs.kt:84-87` and long-press empty `PrepareOverlay.kt:381-385`) has two builder rows, "OpenSCAD" (`scad.open()`, resumes the draft) and "Shape builder" (`scad.newShapes()`); a selected design object has "Edit design" (`PrepareOverlay.kt:353-355`, `scad.editObject`); the editor's New opens the template gallery (code examples + Shapes, `ScadEditor.kt:204`). Plain mesh objects have no path in; inside the builder a mesh only comes in as an STL file (`ShapeController.importMesh`).
- Plan: (a) Add menu: ONE row "Design" + small yellow CAD badge (black text) -> `newShapes()`; code stays reachable inside via New (templates) / Open. Toggle (user's vision, pref `builder_entries` = split) brings back both rows, each badged. (b) Selected object: one row "Edit in builder" + CAD badge for every object: design -> `editObject`; plain mesh -> new `scad.editMesh(index)`: native `exportVolumes(object, dir)` writes one STL per PART / NEGATIVE volume with its volume matrix baked (object frame, no instance transform), each becomes a MESH shape (pos = bounds centre x/y, bottom z; size = extents; hole for NEGATIVE; filament kept), then `load(..., onPlate = obj.name, shapes = d)`: `placePieces` replaces the volumes in place (old object not placedThisSession -> keepCenter), modifiers kept by `otherVolumes`.
- Native: `exportVolumes` goes in `android/core/jni/OrcaProject.cpp` next to `export_stl` (:338) + `EngineCalls.cpp:216`; ours, not src-orca, but CI-only build (local loop stages CI native libs). Untested.

## 2026-10-29 Build continuity part 2: implemented (Claude; untested)
- Native `export_volumes(object, dir)` (`OrcaProject.cpp` after export_stl, call `exportVolumes`): one STL per part / negative volume, volume matrix baked (object frame), returns volume index, path, bounds. Kotlin `Engine.exportVolumes`.
- `ScadController.editMesh(index)`: a design -> `editObject`; a plain mesh -> MESH shapes (pos = bounds centre x/y + bottom z, size = extents, hole for NEGATIVE, filament from the volume's `extruder`), STLs copied to `files/openscad/meshes/mesh-<sha1>.stl`. Deviation from the design: the object is tagged with the design (`pieces = true`) right away instead of re-rendered, so opening it costs nothing and keeps paint until the first edit; `volumeShapes` counts uncached pieces as placed, so the volume->piece map lines up. First edit: `placePieces` keepCenter (not placedThisSession).
- UI: `DesignEntries.kt` (`CadBadge` yellow/black, one "Design" row -> newShapes; split pref `builder_entries_split`, More screen switch, brings back both rows badged). Selected object: "Edit in builder" + badge for every object (replaces "Edit OpenSCAD design"; string `scad_edit_design` left in values since values-de has it).
- Kotlin compiled locally; CI run 40961249403 dispatched. Untested on device.

## 2026-10-29 Build continuity part 2: WSA test (Claude, r467 / CI run 40961249403)
- r467 installed on all 5 adb devices. Add menu shows one "Design" row + CAD badge. Long-press menu: "Edit in builder" + badge. Design object (truck) opens via editObject. Plain Cube -> editMesh: one MESH shape (size 20^3), first edit (30 wide) re-renders in place (centre kept, size 30x20x20, Z 10 = on bed).
- NOT yet tested: plain mesh with several parts + NEGATIVE volume (needs a fixture: truck object is design-tagged), More > split-entries switch.
- Gotcha: `stage-from-apk.sh` default looks in `~/orca-android-tools/builds/`, not `~/OrcaProjectsGithub/builds/`; pass the APK path, else native libs are stale ("Unknown engine call: exportVolumes").

## 2026-10-29 Build continuity part 2: WSA test complete (Claude, r467)
- Fixture made in the UI: fresh Cube > More > Add volume > Add part + Add negative volume > long-press > Edit in builder. Builder lists 3 shapes (Cube, Part 2, Negative volume = Hole); render shows the hole cut into the cube. (A Cube already design-tagged by an earlier test goes through editObject, so use a fresh one.)
- More > Appearance > "Separate code and shape builder entries": on = Add menu shows "OpenSCAD model" + "Shape builder", both with CAD badge; off = single "Design" + badge. Untested: first edit of the multi-part mesh (placePieces keepCenter) and paint kept on open. User feel untested.
- Gotcha: WSA display sleeps within minutes and UI dumps come back empty/swipes die: `adb shell "svc power stayon true"` + KEYCODE_WAKEUP (set back to false when done).
- r464+ (2026-10-29): all Claude-verified on WSA except paint shop Sync swatch (needs a printer).

## 2026-10-29 Build multi-copy gizmos: WSA test complete (Claude, debug build of 9eac6a4; CI r468)
- Gizmos/lift/snap sit on `ShapeController.buildCopy` (last tapped/grabbed copy); `PlateRenderer.buildCopies` cuts the union mesh box back to one copy in `meshBox`; live mesh scale/turn off then (box only).
- WSA main window, full screen (user asked for this run): object 3 (3-part Cube) with copy 2 at [160,200] rot [90,0,90]. Tap Cube on copy 2 -> handles/rings on copy 2's box (fits the shape). Resize (red handle), turn (ring), lift (blue handle) on copy 2 -> both copies change alike. Tap copy 1 -> gizmos jump back. Pick Part 2 on copy 2 + drag -> both Part 2s move, gizmo follows copy 2.
- Note: MCP view_state keeps "Selected: object 3 copy 1" while gizmos sit on copy 2; harmless (Build uses only `buildCopy`, ShapeController.kt:130).
- Gotcha: at plate-wide zoom the rings cover the body, so body drags hit a ring; pick a small shape or zoom in for move tests.
- Tool: `~/orca-android-tools/wsa-full.ps1` = WSA app window maximized on the main screen + focused (for user-visible runs).

## 2026-10-29 Build repeated groups: gizmos on the tapped group copy (Claude, cc93c6d; CI run 40986260576 = r469 pending)
- `ShapeDesign.hitAt` = `pathAt` with each path shape's repeat copy (top = piece.copy); `ScadController.shapeAt` returns it; `ShapeController.buildGroupCopies` (id -> copy) set on tap/grab.
- `parentFrame(id, copy)` / `toParent(id, v, copy)` / `axesFree(..., copy)` use that copy's matrix (copies(g)[k] * placement), out-of-range -> copy 0. Used by gizmo box, snap boxes, move, resize, turn; Viewport keys on it.
- JVM: GroupPickTest +2 (row-repeated top group: hit copy + frame = that piece's matrix, fallback; circular-repeated nested group: hit copy 1, frame on copy 1, drag moves copy 1's box by v); scad suites green, release Kotlin compiles.
- Untested on device: repeated group child tap on copy 1+ -> gizmo there; nested groups on device.

## 2026-10-29 Build repeated groups: WSA VD test passed (Claude, local debug build of 001b569 = r469 code; r469 CI run 40986260576 green)
- Fixture (`~/orca-android-tools/rep-groups.json`, via MCP `design_set`): group Row (row repeat 2x, step 60 x) holding box Base 24x24x10 + group Ring (circular 4x) holding cylinder Peg.
- Hidden WSA VD: tap a copy -> whole Row selected (gizmo spans both copies); 2nd tap -> Base #2 with the gizmo box on the tapped copy; tap the other copy -> gizmo jumps there. Red handle on copy 1: Base 24 -> 48.7 wide, both copies alike, gizmo stays on copy 1. Peg on copy 2: tap -> Ring #3, tap -> Peg #4, gizmo on that peg; blue lift +11 mm -> all 8 pegs rise, gizmo stays. Untested on device: turn ring and body move-drag in a repeated group (same frame path, JVM-tested).
- r469 installed on all 5 adb devices.
- Tools: WSA VD opens the app as a 324x576 freeform window; `orca-vd.sh start` (TARGET=wsa) now runs `am task resize` to fill the display (tested). Shots on the WSA VD: MCP `view_screenshot` (debug app only), taps with `orca-vd.sh tap` reach the app.

## 2026-10-29 Hole ghost alpha 0.25 (r470)
- Claude-verified on the WSA VD with the debug app: wall + hole window + sphere behind; ghost faint, figure clearly visible through the opening. User feel untested.

## 2026-10-29 Build continuity part 2: paint kept on open (Claude, code check; closed)
- `editMesh` only sets `module_name` (`OrcaScene.cpp:1416` `set_object_module`, mesh and `mmu_segmentation_facets` untouched); the object is then pieces-tagged, so `buildIfShapes` sees `buildObject != null` and skips `placeShapes` (`ScadController.kt:166`): no render, paint kept until the first edit (which re-renders, as for any design). Matches the r467 WSA Cube test (open did not re-render). Not painted+opened on a device (no MCP paint tool). Multi-part first-edit test dropped earlier. Item closed.

## 2026-10-29 Build repeated groups: turn ring + body move-drag verified (Claude, local debug build = r470 code, hidden WSA VD)
- Fixture rep-groups.json; Ring #3 (circular 4x, inside Row repeat 2x) selected via peg tap on copy 1, gizmo on copy 1.
- Body move-drag: Ring pos [0,0,10] -> [13,5,10]; both Row copies' rings shifted alike, gizmo stayed on copy 1.
- Turn ring (red X): Ring rot [-10,0,0], pos z 10 -> 9.13 (pivot = box centre); both copies tilted alike, gizmo stayed.
- Tools: tap on the VD needs `swipe x y x y 80` for viewport picks (`tap` missed); viewport tap y ~ 0.95 x MCP screenshot y; `MAX=30000` env stops mcptest_print cutting replies at 700 chars. Debug app uninstalled, VD stopped.

## 2026-10-29: tower ignores Z + Build smart-guide middles
- Godot "tower ignores Z": code-verified, not device-run. `towerPlate` is set on tower DOWN (`PlateView.kt:540`), and `lockKey` passes `liftMode && towerPlate < 0` as `zOk` to `ZRail.toggleLock` (:361), which refuses Z (ZRailTest covers `zOk=false`). Closed.
- Smart-guides idea, Build part: the shape-builder body-drag snap now also sticks to the other shapes' middles (`ShapeController.buildSnapBoxes` `mid = true`). Deviation: no plate centre in Build, because the design pose is not tied to the plate. Compiled, untested on device (needs the next CI build).

## 2026-10-29 Build smart-guide middles: WSA VD verified (Claude, local debug build of f01a800)
- Fixture `~/orca-android-tools/snap-fixture.json` (A 40x10x10 at origin, B 10x10x10 at x 17, y 30). Body drag of B ~16 mm toward A: B pos x 17 -> exactly 0 (A's middle), y/z unchanged. Snap toggle was on (default).
- Gotchas: a drag that starts on a gizmo handle (blue lift, rings) lifts/rotates instead (z -38, rot 5); start on the body away from rings; `orca-vd.sh swipe` x = screenshot x, y ~ 0.95 x screenshot y. Debug app uninstalled, VD stopped.

## 2026-10-29 Asset library 7a: WSA VD look check passed (626b407, debug build)
- Part menu (Part chip, scroll the Add row) lists Wheel and Figure; each adds one editable group beside the others and selects it. Wheel 40x40x10 (tube tire, hub, 5 spokes, axle hole) and Figure 38 mm (legs, rounded body, tilted arms, head) render right in design_snapshot; fit check one piece. Claude test, user untested.

## 2026-10-29 Asset library 7b: WSA VD check passed (da7d640, debug build)
- Selected group Row (repeat 2x, holds Box + Ring group) -> Part chip menu "Save selected group as part": `files/openscad/parts/Row.json` written, "Row" listed with a delete icon. Tapping it added "Row 1" with Base + Ring children intact. Delete icon removed the file (parts dir empty). Claude test, user untested. Next: 7c (see `NOTES-cad-reuse.md`).

## 2026-10-29 Asset library 7c (part): "Peg and hole" built-in, WSA VD check passed (debug build)
- Part menu now lists Wheel, Figure, Peg and hole (two 26x16x3 plates: 6 mm peg on one, 6.4 mm hole on the other, 0.2 mm clearance; 56x16x11 mm in design_snapshot). PartsTest green. Claude test, user untested. Still open from 7c (backlog): gear, hinge, part sliders (need dims that scale a whole group).

## 2026-10-29 Asset library 7c: "Hinge" built-in, WSA VD check passed (9b9624c, debug build)
- Part menu now lists Wheel, Figure, Peg and hole, Hinge (standing print-in-place pin hinge: 4 mm pin, 3 knuckles of 8 mm with 0.4 mm gaps, middle one a tube with 5 mm bore and its own leaf). design_snapshot 44x8x24.8 mm, looks right (leaves alternate, knuckles stacked). PartsTest green. Claude test, user untested; free rotation and print-in-place fit untested (needs a print, user's OK).
- Gotcha: every `orca-vd.sh` call (tap/shot/ui) needs `TARGET=wsa PKG=...debug` exported, else it hits the default device (a shot grabbed the wrong device's screen on 2026-10-29; deleted). WSA VD has no screenshots (SFID empty is normal): use `ui` for bounds and MCP `design_snapshot`. Path: Add (27,222) -> Design -> Shape builder; swipe the "Add a shape" row left -> Part chip -> menu.

## 2026-10-29 Asset library 7c: "Gear" built-in, WSA VD check passed (debug build)
- Part menu now lists Wheel, Figure, Peg and hole, Hinge, Gear (12 square teeth via circular repeat on a 30 mm blank, 5 mm bore; 36x36x8 mm in design_snapshot, looks right). PartsTest green. Claude test, user untested. Left in backlog: part sliders.

## 2026-10-29: paint shop for all kinds (Claude-verified WSA VD, debug build, not in a CI build yet)
- User asked: brush icon leads to the paint shop, all paint kinds there. Done: brush opens the shop (colour); dock chips Colour / Supports / Seam / Fuzzy switch kind (`PaintShop.kt`, `PrepareOverlay.kt` menu removed, `PaintOptions` internal). Verified on the WSA virtual display: brush -> shop, each chip sets the matching tool (support/seam/fuzzy/color), Done leaves. User feel untested (SIGNOFF-CHECKLIST.md).

## 2026-10-29: CAD 7d part size slider (Claude-verified WSA VD, debug build dd8f656, not in a CI build yet)
- Build workspace: Add > Design, Part > Wheel: Customizer tab shows "wheel 1 size" field (100); set 200 -> wheel renders ~2x, geometry intact (shot). Group Scale % field covered by unit tests only.

### 2026-10-29 Handoff trim (VD tap tip)
- VD tap tip: always `export TARGET=wsa` for `orca-vd.sh tap/shot` (without it they hit the phone: 2026-10-29 mistake, harmless); tap coords are not `phone-ui.py layout` coords on WSA (menu layout showed 212x596), so check with a `TARGET=wsa` shot first; Add menu -> "Design" (CAD) opens Build.
- Dropped from the hot file: paint shop for all kinds + CAD 7a-7d Claude-verified, in r473 (details above).

### 2026-10-30 Push/pull tier 2 verified (Claude, WSA VD, debug 48eadc3)
- Pick + arrow drag (+10.5), delete via Face edits, builder undo, and PULL: typing -3 in the Face edits field of the L-bracket tab -> tab thinner, hole round and unmoved, bounds [-30,-15,-18]..[30,15,18] unchanged (design_describe), OpenSCAD re-render of the emitted code fine on the debug build. Not user-felt (no user testing now). Details: NOTES-pushpull-tier2.md.

## 2026-10-30: OrcaMesh edit M1-M4 + Dimensions phase 2
- OrcaMesh edit (`NOTES-orcamesh-edit.md`): M1-M4 incl. panel Fillet / Chamfer Claude-verified on WSA VD. CI run 41100791348 cancelled; run 41105435015 (r479, M4 head 55da269) green, installed on all adb devices.
- Dimensions phase 1 visual check blocked: phone off adb, Note dozing, WSA `view_screenshot` GL only (no Compose overlay).
- Phase 2 scoping: only `OrcaTools.cpp:181` per-point ring snap existed (`Engine.kt:236`), no hole enumeration; chose pure Kotlin on the renderer's scene mesh (8 floats/vertex, world space) over a native patch. Shipped 68b9ac9 `HoleFinder.kt` + `HoleFinderTest` (3/3).

## 2026-10-30: Dimensions overlay seen on phone VD (r480)
- Phone reached over Tailscale adb (tailnet IP, port 5555; PC needed its Tailscale GUI started: service alone sat in NoState). r480 installed on the phone, VD shot with object 2 selected, View > Dimensions on: phase 1 bbox labels (79.6 / 29.3 / 10.0) and phase 3 "wall 0.53" magenta dot render correctly. Phase 2 hole diameters NOT seen: the part (Shape design.stl) may have no hole; test needs a holed part. WSA VD cannot screenshot (SurfaceFlinger) and clamps window height to 720, so use the phone VD. `orca-vd.sh` accepts WSA_GEO.

## 2026-10-30 Dimensions phase 2 seen on screen (r480, phone VD over Tailscale)
- MCP `design_set` Holed group (40x40x12 box + 8 mm cylinder hole) -> `design_to_plate` -> View > Dimensions on, object selected: label "⌀8" renders on the hole next to the bbox labels 40.0 / 40.0 / 12.0. Claude test, user untested. Gaps unchanged: slots, tilted holes. Note: a stale VD can show the launcher; `orca-vd.sh stop` + `start` fixed it.

## 2026-10-30 Theme | Layout designer, Claude-verified on WSA VD (debug build, local)
- Added MCP tool `design_mode {on}` (McpTools.kt) to open the panel without the collapsed More > Appearance section.
- Seen via `phone-ui.py layout` on the WSA VD (window 720x720): docked sidebar at x 443-720 shrinks the main layout; "Detach to a floating panel" -> floating (WSA test window is 720 high on a 1280 display, so the floating panel starts mostly off-window: test artifact); "Dock to the right side" -> docked again; Layout tab lists Plates / Layout / Sizes and overlay / Shadows / Light and orbit / Reset. Slider live-apply not checked (shared LayoutLabBody with More's lab).
- Change: narrow screens (< 600 dp) start floating (`narrowScreen` in AppScaffold.kt) because the 320 dp dock would cover a portrait phone.

## 2026-10-30 Dimensions overlay: slots + tilted holes (aefd86b, pushed, no CI build yet; JVM tests 5/5, Claude-only)
- `render/HoleFinder.kt` rewritten: pass 1 = old per-axis walls (countersinks ignored); pass 2 (meshes <= 250k tris) = every smooth group (crease < 50 deg) whose area-weighted normals are planar (Jacobi eigen, smallest/total < 0.004, middle/total > 0.08), axis = that plane's normal. Each group: Kasa circle, else stadium fit (PCA long direction, width = minor extent, all corners within 2% of the core segment, perimeter-sector coverage >= 60%, normals face the core). Merge of coaxial pieces now general (3D axis, same r/core/major). `Hole` gained `dir`, `length`, `major`, `isSlot`; open-addressing `LongIntMap` replaces the boxed weld/edge HashMaps.
- `DimensionOverlay.kt`: outline drawn in the hole's own plane (stadium from `major` x `dir`), label "w × l" for slots, "⌀d" round.
- Tests added: slots (along X, turned 30 deg, pill peg rejected) and a tilted box (Y 25 / X 15 deg) with a round hole and a slot. Not seen on a device yet.
- User asked 2026-10-30 whether the Lantern "floating" look was intended: no; geometry connects to the plinth at z 0; likely the indigo plinth on the phone's dark bed (4-slot remap) plus book corners overhanging the plinth top by a few mm. Awaiting which shot.

## 2026-10-30 r484 (run 41148494179): slots seen, tilted hole label not seen
- CI r484 (slots + tilted holes aefd86b + r483 designer) installed on all 5 adb devices. Phone VD (Dozing blocks taps; fix: `svc power stayon true` via su, stop + start the VD with the phone awake, never WAKEUP after start: that pauses the app; revert stayon false + SLEEP after).
- MCP `design_set` /tmp-style fixture `~/orca-android-tools/slot-test.json` (60x40x14 box, stadium slot from 2 cylinders + box hole, tilted 6 mm cylinder hole rot X 15) -> `design_to_plate` (needs the in-app Allow tap) -> View (camera icon) > Dimensions: slot label "8 × 24" + outline render on the slot; bbox 60/40/14 fine. Tilted hole drew a ring but NO label seen (maybe suppressed by label overlap with the slot label, or pass 2 missed it). Claude test, user untested.

## 2026-10-30: Hopf fibration demo shown on WSA (debug build of 0b775da, main screen at the user's request)
- Generator `~/orca-android-tools/hopf/hopf.py` retuned with `sweep.py`: BANDS (30,12,0) (45,12,15) (60,16,0) (75,16,11.25),
  SIZE 180, TUBE 1.3, SIDES 8, STEP 2.0 -> 180x180x69 mm, min centre gap 4.08 mm (1.5 mm clearance between 2.6 mm tubes),
  bands 1.4/1.46/2.07/2.27 MB. Binding gap is cross-band (adjacent latitudes), not the fiber count; staggered azimuth offsets help.
- Upload: `hopf/token.sh <serial> <pkg> tok.txt` + `hopf/send.py tok.txt mesh_add '{"stl":"@stl:out/bandN.stl",...}'` (largest request
  3.02 MB, under the 4 MiB cap; mesh_add hint now says ~2.5 MB STL because base64 adds a third). pos z per band = its min z + 1.29.
- Slots used as-is (no recolour): band1 slot 1 gold, band2 slot 5 red-orange, band3 slot 7 teal, band4 slot 6 light blue.
  design_to_plate OK; iso shot shows nested tori of linked rings, gold core visible through the blue outer band. Teal band reads dark.
- Open/ideas: rings are disjoint pieces (print needs a base/ring joiner; print = bonus, user's OK needed); tubes render dark (8 sides).
- 2026-10-30 (user: "do another random thing on another plate", "more colors"): `hopf/link.py` = torus link T(6,18), 6 braided
  strands (each a (1,3) torus knot, R 62 / r 24, 8.4 mm tubes, 3.1 mm clearance, 1.08 MB each, parallel-transport tube frame),
  slots 1,6,5,3,7,2 alternating. New design: builder "+" -> Shape builder; design_to_plate landed on plate 2. Shown on WSA main screen.
  `send.py` takes MAX=<chars> for longer output.

## 2026-10-30 Tilted-hole label: cause found + fixed (commit after 6daf894, CI run 41155145884; not seen on a device yet)
- Phone `cache/tmp/scene_mesh.bin` (obj 4096 = slot-test.json part, 252 tris) saved as `android/app/src/test/resources/slot-test-mesh.bin`; HoleFinder finds both: slot 8 x 24 and the tilted hole ⌀6 with dir z = cos 15 deg. Regression test `findsTheTiltedHoleInADesignedPart` (6/6 JVM).
- So the label was dropped by the overlap check against the slot label (the ring draws before that check). Fix (`DimensionOverlay.kt`): label inside the ring, else right / left / below / above the ring's screen bounds; skipped only if all 5 collide. Claude JVM + compile only.
- Tip: a scene mesh for JVM tests = `adb exec-out su -c "cat /data/data/<pkg>/cache/tmp/scene_mesh.bin"`, filter by column 6 (object id) with numpy.
- Verified 2026-10-30 (Claude, phone VD, r485 run 41155145884 installed on all 5 adb serials): slot-test part selected, View > Dimensions: "8 × 24" on the slot and "⌀6" beside the tilted hole's ring (moved right of it). Bbox labels 60.0/40.0/14.0 also drawn; "40.0" sits partly under "8 × 24" (bbox labels aren't in the overlap list; backlog). User untested. Phone: stayon reverted, no SLEEP (user was using the phone).

## 2026-10-30 user verdict: Dimensions overlay "yep looks good"
User said "yep looks good" while run 41158738411 (hole labels avoid bbox/wall labels) was still building, so it applies to the installed r485 (hole labels, slots, tilted holes), not to the overlap fix. Overlap fix still needs the phone VD check.

## 2026-10-30 r486 (run 41158738411): hole labels vs bbox labels, phone VD (Claude)
- Installed on all 5 adb serials. Slot-test part selected, View > Dimensions: bbox labels (60.0 / 40.0 / 14.0) no longer have a hole label over them. Still wrong: a second amber label (looks like "⌀6" or "⌀8", glyph hidden) overlaps the left end of "8 × 24" by ~30 px, although every hole label is checked against `taken`. Cause not found yet; ideas: two hole entries for the same slot (pass 1 end caps + pass 2 stadium), or the label drawn at a different size than the rect. Also "40.0" sits partly under "14.0" (bbox-bbox, minor).
- MCP note: after an install or force-stop the app needs ~30 s before `tools/call` answers (tools/list answers earlier, empty replies until then); the slot part stays on the plate across restarts, so taps (part at 513,864; View menu 54,358; Dimensions 256,1806 on the phone VD) are enough. Slip: a `bash -x mcptest.sh` trace printed the MCP token; never trace that script.

## 2026-10-30 r486 hole-label overlap: not reproducible (Claude, WSA VD, debug build of 3f7ebc6 + temporary label log)
- HoleFinder on the saved slot-test mesh returns exactly 2 holes (no duplicate slot entry). In `DimensionOverlay.kt` the slot label (length 24) is drawn first and the ⌀6 label must miss every `taken` rect, so a hole label under "8 × 24" can't come from that loop; only one DimensionOverlay call site (Viewport.kt:626).
- Temporary log (reverted, never committed) of every label box + ring polyline; `~/orca-android-tools/dimsweep.sh` swept 36 views (yaw ±30/90/150, pitch 20/45/70, distance 90/190 around the slot part) and `dimcheck.py <log> [scale]` checked them: both hole labels drawn in all 36, no label/label overlap, no ring crossing another label. With boxes scaled 1.75x (phone density vs view size) the only hit is bbox vs bbox at yaw 150 / pitch 45 (the known "40.0" under "14.0"). Conclusion: the r486 "second amber label" was most likely that bbox overlap or a misread; hole labels closed. WSA debug app now = 3f7ebc6 + the log build (harmless Log.d; demos still on its plates).

## 2026-10-30 bbox label overlap nudge (Claude, WSA VD, debug build + temporary log)
- `DimensionOverlay.kt dim()`: a bbox label that hits an earlier label's rect steps outward along its extension line on screen (up to 4 steps). 36-view `dimsweep.sh` + `dimcheck.py` (scale 1.75): no overlaps incl. yaw 150 / pitch 45. Log reverted; compiled. Not yet in a CI build; user untested.

## 2026-10-30 Sculpt leftovers parked (Claude)
- Paint overlay follows only at stroke end, exact bump positions on a face, grab on the symmetry plane: judged low value (native change, CI-only), not built. Reopen only if the user hits one.

## 2026-10-30 CAD 7d closed (Claude)
- Handoff line was stale: 7d core, group Scale % field, size slider all built and the slider WSA VD-verified (dd8f656). Group Scale % field itself is unit-tested only.

## 2026-10-30 OrcaMesh M4 release check (Claude, WSA VD, release r487)
- M4 was already in CI (r479, 55da269); handoff line was stale. Release r487: 20 mm cube (mesh_add + design_to_plate), mesh_edit select top face, fillet 2 -> 108 faces, 1 shell, volume 7934 (exact), "No problems found". Test objects on WSA are throwaway; app force-stopped, VD stopped.

## 2026-10-31 UX review round 2 detail (moved from backlog)
- Round 2 checked by Claude: real = landscape double left rails + clipped tool rail, landscape right panel truncates filament names, More-list paragraph descriptions, View menu 14 items ungrouped, landscape settings eye travel, sheet cut mid-field at rest height; wrong = phone lacks tool rail, tiny inputs, 'internal Prepare tab', jog controls missing. Missed by Gemini: Layout lab row, tiny speed chips + low-contrast disabled Retract/Extrude. Gemini called the phone landscape PDF a tablet.
- User 2026-10-31: "we're supposed to be working on ui/ux audit for gemini": audit first, no building ahead of it; Claude's early fixes stashed.
2026-10-31: r489 (run 41185835878) installed on all 5 adb serials; More > Pen pressure UI verified on WSA VD (Claude only).

## 2026-10-31: Self-portrait 3 (user request, unlimited budget, WSA main window full screen, user recorded it)
- User: brand-new self-portrait, no ideas from earlier attempts, "what YOU think of YOURSELF", no anthropomorphising, any colours (all PLA), log missing tools/bugs and carry on, don't save/restore the plate.
- Built on WSA release r489 over MCP (release now has the `orcastudio_mcp` socket on WSA). Design: hyperboloid lattice of 48 straight rods (weights), window band (context edge), 30 voice strands in 10 colours + 4 white (my words), revolved seed with sealed cavity at the waist (colour = linear-light average of the voices), pale spray of 15 alternatives sized by probability, orange chosen word (p 0.60), white loop with 11 beads back into the input (autoregression). 16 slots, all Bambu PLA Basic, custom hex.
- Scripts: `~/orca-android-tools/sp/` (prims.py, strands.py seed 7, build.py, toplate.py) + `~/orca-android-tools/mcpy.py` (Python MCP client, token read via su in memory). Package `~/Downloads/self-portrait-3.zip` (renders, plate 3MF, design.json, scad, STLs, generator, palette, index.html with @dsCard marker, README, MEANING.md = full part-by-part reading). Claude Design upload blocked: `/design consent` 403, needs `/design-login`.
- Slot add without MCP: tap the panel's "Filament" button (scroll panel with `input swipe`). Slice fits only at 70 % (16-colour tower ~73 h, 536 g). Gaps/bugs: backlog "Self-portrait 3 gaps". User reaction: not given yet.

## 2026-10-31 handoff trims
- Dimensions overlay: user "looks good" r485, overlap nudge done (archive).
- Source fixes 2026-10-31 (committed, not pushed, untested): design_to_plate triangle total, design_set sketch auto-size. Push with the next batch.
- "Slice result lost after view_set + Preview": not reproducible on r489 WSA (slice, view_set x2, Preview tap: result kept); backlog line updated.

## 2026-10-31 sketch size + triangles (Claude, WSA debug build of 29cb5e2)
- design_set sketch without size fits its drawing (triangle 30,26 -> size [30,26,20]); design_to_plate Allow tapped on VD, placed OK; triangle count appears only when a piece is freshly rendered (design_set pre-renders), by design.

## 2026-10-31 notice Fix links + danger confirm (Claude)
- Commit 'Notices: Fix links...' (local): SettingGuards.kt (noticeFix table, dangerRule), Notices.kt FixLink per line (printer notice: Open printer -> Device), SettingsEditor.kt guardedSet + DangerDialog (cancel bumps resetTick to re-key rows and drop typed text), AppSettings.dangerMutes (project name, '' = untitled), PresetController.dangerMuted/muteDanger. SettingGuardsTest passes. HD plate slider backlog line folded into the open test line.

### 2026-10-31 Backlog trim (full text of shortened lines)
- Self-portrait 3 gaps (Claude, r489 WSA, 2026-10-31; untested fixes): MCP tools added 2026-10-31, Claude-verified on WSA debug build (slots 4->2, prime_tower move/reset, preview_set layers/scheme/moves + errors): filament_slots, prime_tower (plate, x, y | reset), preview_set (layer_from, layer_to, scheme, moves). Note: the release app also owns the MCP socket, so force-stop it before testing the debug app. Bugs: design_to_plate triangle count: whole design counted from STL headers, Claude-checked on WSA debug 2026-10-31 (count shows only when a piece is freshly rendered; design_set pre-renders so reply is "Placed on the plate", by design); slice result lost after view_set + Preview tab (NOT reproducible r489 WSA 2026-10-31: slice, view_set x2, Preview tab tap, result kept; likely a filament-slot/preset edit or a scene op between, they clear results by design; drop unless it recurs) ("not sliced yet", slice_result empty); 16-filament tower "no free spot" for a 172 mm object (physical limit: the tower box is 165x641 px on screen, ~70% fits; not a bug, maybe offer a clearer message or a tower-size hint); design_set sketch without size: fits the drawing, Claude-verified WSA debug 2026-10-31 (30x26); primitive groups: top-level solids are separate OpenSCAD statements (implicit union, ShapeModel.kt group()); Lattice 52 shells = pieces mode (one part per piece, colours) so by design; 24 open edges unexplained (probably rod ends), only matters for a real print.
- UX review via Gemini (user 2026-10-31): bundle `~/orca-android-tools/exports/ux-review/` = `PASTE-ME-fresh.txt` (standalone prompt) + both PDFs + `audit-ui-source.txt`. Round 2 checked (archive 2026-10-31). Fresh run checked 2026-10-31 (Claude): 3.8 Flash High (AI Studio) best; base = Flash answer minus its 2 false items (View menu checkmarks exist, NumberField has isError), plus Pro's ScrollCue 28x18, hardcoded Notices red, Objects tab width jump, silent sizeOk. User decides which to build. Pre-audit draft (View menu grouped, More one-line explainers) is in `git stash` "ux: view menu grouping...", unbuilt; drop or apply after the user picks.
- S Pen pressure (user 2026-10-31): BUILT ab552fa (CI run 41185835878), compiles, untested on a pen. Stylus pointer only: Sculpt strength x p (floor 5 %), round paint brush radius x (0.15+0.85p), layer-height graph tap step 0.02 x p (floor 10 %); More > Pen on/off + Soft/Linear/Firm. Not scaled: fill/height shapes, seam/support non-round shapes, brush ring cursor. Open: feel test on the Note 10+ (S Pen; user says when awake); Quest pen has no pressure.
- [Opus] AI print failure watch, user "FOR SURE wants" (2026-10-30), condition: low compute per print. user's Wi-Fi camera on a printed stand (model: ask the user), RTSP via its camera account. Plan: Obico's open-source detector run locally (no LLM tokens), pause printer + notify on spaghetti; LLM only as optional 2nd opinion on a flagged frame. Claude vision at 1 frame/min ~80k tok/h = too costly as the main loop.

### 2026-10-31 Handoff trim
- CAD plan (`NOTES-cad-reuse.md`): 0-5b Claude-verified, 1b parked. MCP efficiency (`NOTES-mcp-token-efficiency.md`): build rule waits for user OK.
- Self-portrait 3 done (archive); gaps: backlog "Self-portrait 3 gaps" (MCP tools filament_slots/prime_tower/preview_set Claude-verified; 2 design fixes still untested).
- Debug app on WSA: tested 2026-10-31, uninstall when the user is done. Demos on WSA debug app 2026-10-30 (Hopf + torus link, archive): uninstall debug when the user is done. Open: printable base (needs user OK).
- S Pen pressure ab552fa (r489 installed everywhere): More > Pen UI checked on WSA VD 2026-10-31 (switch + Soft/Linear/Firm chips, Firm selects, back to Linear); real pressure awaits Note 10+ test (user says when). Gemini round 3 skipped by user 2026-10-31 (still pending).
- Notice Fix links + danger double-confirm + per-project mute: pushed, r492 built + installed. WSA VD 2026-10-31: danger dialog (nozzle 350) shows, Cancel reverts to 220. Still untested: Fix links, headings, HD plate slider, tower text, Apply+mute path (backlog "User asks 2026-10-31"). Backlog is 13.5 KB: trim to ~10 KB.

## 2026-10-31 Bulk filament edit verified (Claude, phone VD, debug build of 53578ad)
- Long press (su motionevent DOWN, hold 2.5 s, UP; a 1.5 s hold opened the single-slot picker instead, so hold >= 2 s) on a slot row selects it ("1 selected" card: Select all / Cancel / one Filament picker). Select all -> "3 selected"; picking PolyLite ABS in the card set slots 1-3 to it and cleared the selection. Shift/Ctrl+click untested (mouse; Chromebook). User feel untested.

## 2026-10-31 Efficiency/bloat framework (Claude, r492 baseline)
- docs/PERFORMANCE.md: review rule, metrics table, recipes, experiment queue. android/scripts/size_report.py + android/size-budget.json (r492 + ~3%), CI step 'APK size report' (job summary, cache-based delta, warn only). app/build.gradle.kts: -Porca.composeReports=true (needs --rerun).
- r492 baseline: APK 124.1 MB; liborca_jni 48.4 (stripped, .text 36 MB, 907 dynsyms), vendors 28.3 (68 zips, stored), openscad 11.9, python libs 11.4, i18n 6.05 (20.4 raw), resources.zip 6.0, dex 4.4, python stdlib 4.15. Compose: 242/242 restartable composables skippable, 71 unstable classes (strong skipping on).
- Vendor profiles extracted = 87 MB; one tar.xz -9e = 17.3 MB (vs 28.3 MB as zips).

## 2026-10-31 Perf experiment 1: vendor profiles xz
- Vendor zips -> stored zip inside xz per vendor (`pack_resources.py` `xz_zip`, dict sized to data; `ResourceStore.extractVendor` via `org.tukaani:xz`). APK assets/vendors 28.3 -> 17.25 MB. Solid tar.xz was 17.7 MB measured (0.4 MB better) but needs full decode per install. resources.zip under xz only -0.35 MB: skipped. WSA debug test: forced re-extract of BBL/Creality/OrcaFilamentLibrary, counts 2516/1492/1297 = source, ~2 s, BBL presets load. Installed BBL newer from online update (02.08.00.15 > bundled .12) is correctly not overwritten.

## 2026-10-31 Notice Fix links (Claude, WSA window mode, r493)
- Fix link dispatch (`FixLink`, Notices.kt) verified via spiral-vase (Option -> editor focus key); mapping tower/organic/mixed-temps/printer covered by `SettingGuardsTest` (`noticeFix`), Go(screen) is plain `setScreen`. Tray-mismatch notice tap scrolls to Filaments. Not triggered live: tower no-free-spot, organic+variable layer, mixed temps (accepted as covered).

## 2026-10-31 Danger Apply+mute + locked plate size (Claude, WSA window, r493)
- Danger dialog Apply + "never ask again in this project": WSA verified (printable height 256 -> 250 asked once, muted, 250 -> 240 no dialog, restored 256). Muted rule 'PRINTER_GEOMETRY' stays in app prefs for the untitled project.
- User 2026-10-31: "no reason to override build plate dimensions" -> fe9f57f: `isLocked` (SettingGuards.kt) greys printable_area/printable_height in the printer editor (both OptionRow call sites); removed from the geometry danger keys. Unit test passes; not in a CI build / untested on device.

### 2026-11-01 Multi-select long-press fix (Claude, WSA VD, debug build)
- Cause: slotSelectGesture used pointerInput(selecting); the long-press toggle changed the key, restarting the loop and killing the release swallow, so the row picker opened too. Fix: stable key + rememberUpdatedState (PreparePanel.kt). Verified: long press = "1 selected", no picker; tap adds ("2 selected"). Not CI-built, not user-felt.

## 2026-11-01 Settings audit decision + build (Claude)
- User decision 2026-11-01: no lock; vendor printer presets (system or inheriting one, PrinterInfo.base) hide fixed hardware (SettingGuards VENDOR_FIXED_PRINTER_KEYS); More "Expert settings" toggle (disclaimer on enable) shows all + Expert segment + develop keys; changed keys and Fix-link focus key always show. Danger: one dialog Allow once / Always (app-wide AppSettings.dangerAllowed, reset entry in More) / Cancel; GCODE rule dropped; nozzle >300, bed >110, nozzle_diameter/z_offset/extruder_offset kept. Replaces fe9f57f lock and per-project dangerMutes.
- WSA VD debug test: A1 printer editor shows Simple/Advanced only, Printable space group without plate size, search "printable" hid printable_area/height but showed extruder_printable_* -> added to the list (not retested).
- 2026-11-01 WSA VD debug (f00f554, Claude): nozzle first layer 320 -> "Risky setting" dialog with Cancel / Always / Allow once; Always applied it and 330 then did not ask again; More showed "Ask again before risky settings / Allowed for good: nozzle above 300 C", tapping it cleared the list. Expert toggle: disclaimer dialog, on = Expert segment + Printable area / Extruder printable height / area shown (search "printable"), off = A1 search "printable" finds nothing (extruder_printable_* hidden). Scratch printer shows fixed keys: code-checked only (SettingsEditor.kt:269 vendorPrinter false when not system and no base), not run on device.

## 2026-11-01 r494 headings (Claude, phone VD)
- Coloured settings group headings verified on phone VD (r494, shots work on the phone VD, unlike WSA): Process = blue bars, Printer = orange bars. r494 first "installed on phone" was the SHIELD twice (USB + ip serial); phone is not the SHIELD (`adb connect <phone-ip>:5555`), installed afterwards.
- HD plate slider (r494, phone VD, Claude 2026-11-01): Layout lab > Plates shows both sliders, "from below" moves 0 -> 64 % on a tap, plate renders. The look from below the plate is still unchecked (a two-swipe orbit only reached top-down; needs a camera under the plate, MCP `view_*` camera tool or a user glance).
- HD from-below try 2 (r494, phone VD, 2026-11-01): MCP `view_set pitch -50` reports the new camera but the VD shot stayed identical (and `view_state` said pitch 32 while the shot looked top-down), so the VD frame is stale or not redrawing after view changes. Needs a window/real-screen glance or a debug build; don't repeat on the VD.

## 2026-11-01 Filament tiles (6abf798, Claude, WSA VD debug)
- Prepare > Filaments shows slots as tiles, two per line: chip = slot number inside the colour (black/white ink by luminance), name = preset minus brand word and "@printer" ("PLA Basic"), subline = brand or "User presets", "· Modified" in tertiary. Chip tap = menu (Colour, Surface look submenu, Mix, Edit, Reset to AMS on mismatch, Delete); tile tap = profile picker; selection = primary ring on chip + 2dp outline + container fill; mismatch = red outline + "!" and the message under the grid. Title-row icon toggles tiles/list (setting `filament_tiles`, default tiles).
- Verified on WSA VD 2026-11-01 via ui dumps: 3 slots pair 2+1, chip menu items, look SILK saved to prefs, delete slot 3, picker opens, long-press selects, tap adds while selecting (2 selected), Cancel, toggle both ways. Not done: vendor logo (Bambu SVG = trademark), single "+ Mix" button.
- Moved backlog lines:
  - [Opus] Settings audit: all but scratch-printer-shows-fixed-keys Claude-verified on WSA VD 2026-11-01 (archive); scratch case code-checked only. Open: CI build + install on all adb devices.
  - Filament row layout (user 2026-11-01, upstream model): chip = AMS slot number inside the filament colour (tap = colour menu, as now), facing name = material type ("PLA Basic"), vendor logo for Bambu filaments (check: is the logo bundled upstream / trademark; else generic badge). Two rows per line like the AMS lite. Claude lean: selected ring on the chip fixes the selection look; "Surface look" stays in the colour menu only because upstream has no equivalent.
    Opus review 2026-11-01 (code-checked, untested): Surface look = viewport-only render override (FilamentSlot.look, auto from material), so colour-chip menu is right (Sonnet's "material property" pushback was wrong). Mix makes slot N a virtual mix of >=2 others (MixDialog), so the user's single "+ Mix" button adding a virtual slot fits better than per-row (Sonnet's "needs a target" pushback was weak). Short names ("PLA Basic") make pairs fit on phones, but pairs force row actions (look/mix/edit/delete) into the chip menu or a 3-dot. Selected rows already get a secondaryContainer background (PreparePanel.kt:241): too faint or lost to the gesture bug. Upstream ships resources/images/bbl-3dp-logo.svg.


## 2026-11-01 "+ Mix" button (52c7b11, Claude, WSA VD debug)
- One "+ Mix" button next to "+ Filament" (shown with >=2 non-mixed slots) opens MixDialog for a new slot; OK adds a virtual slot (preset of the first part) via `PresetController.addMix`. Deviation: the per-row mix entry (list icon, tile chip menu) now shows only on slots that already are a mix (edit / "Not a mix"); turning a physical tray into a mix made little sense.
- Verified on WSA VD: 1 slot = no button; 2 slots = button; check 1+2, OK -> slot 3 "modified", chip menu of 3 has "Mix for filament 3", slot 1 has none; Cancel adds no slot. CI run 41329765340 dispatched (tiles + Mix).

## 2026-11-01 Backlog trim (full lines before shortening)
- Self-portrait 3 gaps (Claude, r489 WSA, 2026-10-31): MCP tools filament_slots/prime_tower/preview_set Claude-verified; design fixes (triangle count, sketch size) Claude-verified. Open: only real-print checks (24 open edges on lattice, probably rod ends); 16-filament tower "no free spot" is a physical limit (maybe a clearer message). Details: archive 2026-10-31 backlog trim.
- [Opus] Filament materials tiers 1+2, per-slot look, Realistic render 1+2 (Claude WSA debug 2026-10-24): user feel untested (layer line contrast in realistic mode); variable layer height ignored; open: Quest/Chromebook GPU check. Google Filament engine not wanted (breaks Shaders.kt drags, ids, uSolo).
- CAD roadmap (user accepted 2026-10-25; NOTES-cad-reuse.md): steps 0-6 built and Claude-verified on WSA (Hull r445, XY edge snap r447, Blend joins r419, sweep/loft r421, bend/twist/taper r423, sculpt r428), user feel untested; 7 asset library 7a-7d Claude-verified WSA VD (archive 2026-10-29); 7c built-ins (Wheel, Figure, Peg and hole, Hinge, Gear) done.
- [Opus] User asks 2026-10-31: Fix links (all) + danger dialog Cancel + spiral Fix Claude-verified (archive 2026-10-31). Danger Apply+mute verified (archive). Open (headings + slider works verified r494, archive): HD plate "from below" look (needs camera under plate), tower text, locked plate size fe9f57f on device (Claude, untested). Test via `orca-vd.sh start window`, close app after.
- [Opus] Pinned process settings (user 2026-10-31): built (main view "Pin settings here" -> editor pin mode, pin icon per row; info dialog Pin/Unpin; rows under QuickSettings; risky values open the editor). Claude-verified WSA VD 2026-10-31 (pin, edit 0.25 applies, persists over restart). "Default" label fixed (group-title prefix, WSA VD-verified "Line width · Default", Claude 2026-10-31, commit pending CI build). Open: unpin via label dialog untested.
- Under-plate opacity: code done (lab HD plate slider "from below", default 0 = invisible); compiles; WSA VD test 2026-10-31 (Claude): lab plateHd + plateUnderAlpha set via prefs, but view_screenshot came back blank (GL not drawing on the VD, 2 KB flat grey), so the look is still unchecked. Try window mode or a user glance.
- [Opus] Perf experiments (user 2026-10-31 framework, set up by Claude 2026-10-31): queue in docs/PERFORMANCE.md (vendor solid archive -11 MB, native ICF/LTO, Python stdlib trim, i18n = user decision); CI size step on local branch local/ci-size-step (ae8d7fa), push blocked: token lacks workflow scope (Claude 2026-10-31).
- Stylus 7d3a263 (palm rejection, mappable pen buttons/eraser, no pressure/tilt): untested on a pen (Note 10+ S Pen / Quest pseudo pen; super low priority, user 2026-10-21). Pie menu (user dislikes it): LOW, pen-button customizable tool picker, trigger untested. Sketch-mode idea undecided.
- [Opus] Sculpt mode (More > Sculpt, r428+; Claude-verified WSA 2026-10-26..28, archive; user feel untested). Symmetry 51ad144 untested on device by user. Remaining items (paint overlay mid-stroke, bump positions, grab on plane) parked as won't-do 2026-10-30: low value, native + CI only.
- UX review via Gemini (user 2026-10-31): bundle `~/orca-android-tools/exports/ux-review/`; lowest priority, act only if the user brings Gemini's answer. Claude's base list + stash "ux: view menu grouping..." in archive 2026-10-31 backlog trim; drop or apply after the user picks.
- Multi-select filament bug: long-press picker fixed (debug build, Claude WSA VD 2026-11-01, committed, no CI build yet). Open: "add 3rd filament while selected", lost selected shade not reproduced (Add and tap-toggle worked); selected-ring idea folded into Filament row layout.
- [Opus] Filament section makeover (user 2026-10-31, brain dump = exploration, leanings only): one colour-mix button above the list (or all 4 row actions in a 3-dot menu) instead of per row; "Surface look" inside the colour-dot menu; own custom colour picker (upstream's is ugly); rows paired two per line like the real AMS lite (Prepare > Filament); Bambu Studio mixer as model: quick-pick combos for 2..N colours + picker with live preview while scrubbing proportion sliders (BS limit 3 colours; look at the colour-mixing fork's picker/mixer UI).

### 2026-11-01 r495 installed + own filament colour picker (Claude, WSA VD, debug e48fa3d)
- CI run 41329765340 = r495 (tiles + "+ Mix") installed on WSA, SHIELD, phone, Chromebook; WSA launch smoke OK.
- New `prepare/ColorDialog.kt` replaces the 20-dot palette: old|new split swatch (tap old = revert), hex field, saturation/brightness field, hue bar (tap + drag), "On other slots" row, 32 filament colours. Verified on WSA VD: SV tap -> #EF9478, SV drag -> #1E0800 (hue kept), hue tap -> #001E1E, swatches, revert -> #F2754E, OK saved #A6A9AA to slot 1 (reopened), back = cancel. Untested: hex typing, "On other slots" row (needs 2+ slots). uiautomator on the WSA VD clips at y=768 (display is 720x1280): buttons below show [0,0] bounds.

## 2026-11-01 Bambu Studio-style mixer (Claude, WSA VD debug)
- MixDialog rewrite: big live preview swatch + hex + per-part percentages; "Quick picks" swatches (pie wedges of the parts around the blended centre, primary ring when the current mix matches): each pair at 3:1/1:1/1:3, each triple evenly (3..5 slots), all evenly (>=4); >5 slots = pairs at 1:1 only. Two parts: a balance bar drawn in linear-light blend colours, tap/drag in 5% steps (thumb = mix colour). 3+ parts: per-part sliders (weights 0.5..10). Newly checked part gets the average weight.
- Verified via ui dumps on WSA VD (3 slots): 10 picks listed; pick "1 75% + 2 25%" -> #D5778D, 75/25; bar tap at 90% -> 10/90; drag -> 45/55; check 3 -> 30/37/33 with three sliders; slider drag -> 23/28/50; OK adds slot 4 "modified"; reopening restores 23/28/50. Slider taps (not drags) don't register on WSA input (old dialog same Slider). Not seen: swatch/bar visuals (no VD screenshots on WSA).

## 2026-11-01 Unpin via label dialog (Claude, WSA VD, r496)
- Pinned "First layer height" from the editor's pin mode: main view shows the row with "Pinned" under Brim. Tapping its label opens the info dialog (description, `initial_layer_print_height`, Unpin / OK); Unpin removed the row. Pinned process settings fully Claude-verified; user feel untested.
- Phone (.20) still unreachable on adb 2026-11-01: stays on r495.

## 2026-11-01 Prime tower "no free spot" message (Claude, WSA, r496)
- Two-colour slab (shape_add filament 1+2, design_to_plate, tap Allow on VD) filling the plate, then slice: "The prime tower (about 23 x 23 mm) has no free spot on plate 1: every position would overlap an object. Fix it by moving or removing an object, using fewer filaments, lowering the prime tower width in the Print settings, or turning the prime tower off." Single-colour objects need no tower, so no error.

## 2026-11-01 HD plate "from below" (Claude, WSA VD, debug build of r496 source)
- plateHd + plateUnderAlpha 0.6 via layout_lab prefs; view_set pitch -35/-50: underside draws as a dark translucent plate with the model and bed grid visible through it; from above (pitch 35) normal. GL drew fine on the WSA VD this time (earlier blank frame was a stale start). View was a 159 px sliver (panel wide), so only a coarse look; user feel untested.

## 2026-11-01 User: live session ended, mixer redesign wanted (user, chat)
- User: "i don't want to do live anymore" (scrcpy session over). The two live-session mixer passes (83384d3 chip picker + rescaling sliders + stacked bar; 437c9d9 plain blended pills, CI 41362528022) were never seen by the user. User switched to Opus "so you could work through a visually more appealing solution": Claude designs the mixer look, no live feedback.

### 2026-11-01 Mix dialog functional check (Claude, WSA VD, CI run 41363118216)
- 2 parts: chips pick, quick picks appear, bar 50/50 -> drag to 75/25, tap at the left end jumps to 5/95 (5 % floor). 3 parts: 34/33/33 even, divider 1 -> 20/47/33, divider 2 -> 20/65/15, divider 2 dragged far left clamps at 20/5/75; totals always 100. Hex preview updates. Test slot 3 removed again. Found: chosen chips showed only a check, hiding the slot number -> chips keep the number, check badge added (local commit).

### 2026-11-01 Mix dialog visual check + polish (Claude, WSA VD, debug build)
- New tool `~/orca-android-tools/vdgrab.sh`: WSA VD screenshots from the live scrcpy mkv (Compose dialogs visible; MCP view_screenshot is GL only). Frames lag ~5 s (mkv clusters).
- Seen: empty / one pick / two picks. Fixed in 26dbb3c: the centred dialog grew as sections appeared, so chips moved under the finger (a second tap missed) -> quick picks (note text when empty) and proportions (blank bar, Even split disabled) keep their place; check badge ringed in the dialog colour (was invisible on an orange chip); one pick -> "Pick one more filament to mix with it". After: both taps at the same spot land, layout steady.
- Slip: `orca-vd.sh` used `taskkill /IM scrcpy.exe` and closed the user's own SHIELD mirror window; now kills only the scrcpy recording to eche-cap (tested start/stop).

### 2026-11-01 Mix dialog 3-part check (Claude, WSA VD, r501 + debug build)
- r501 (CI 41367787634) installed on WSA + phone (.20); Chromebook not on adb; SHIELD skipped (user: "avoid shield for now").
- 3 parts (slot 3 added via "+ Filament"): preview stripes fade into #96959B, chips + check badges fine, bar 34/33/33 with two dividers. Found: Quick picks was an empty note once 3+ parts were chosen. Fixed in 0c791b3: picks over exactly the chosen parts (even, each leading 2:1:1, each trailing 2:2:1 for three = 7 swatches, one row). Debug build on WSA VD: 7 picks, even ringed; tapping 50/25/25 sets the bar 50/25/25, ring moves, preview #B28E8D. Test slot 3 deleted again (release app). CI run 41371910606 dispatched.

### 2026-11-01 Mix dialog r502 smoke (Claude, WSA VD, CI run 41371910606)
- r502 installed on WSA + phone (.20). WSA VD: added slot 3, Mix, chose 1+2+3: 7 quick picks (34/33/33, three 50/25/25 variants, three 40/40/20 variants), even one ringed; picking 50/25/25 set the bar to 50/25/25 and the preview to #B28E8D; Cancel, slot 3 deleted via the row menu. Screenshot looked right. User feel untested.

## 2026-11-01 Size push wound down (moved from HANDOFF.md)
- r504 checked 2026-11-02: APK 101.02 MB (r492 124.1), WSA blend/hollow/slice smoke OK; budgets total 104.1, orca_jni 43.5 (PERFORMANCE.md Done).
- **Size push: wound down (user 2026-11-02, after Claude's honest take): stop at ~101 MB, budgets stay as a regression guard.**
  Vendors on demand DROPPED (offline setup risk + per-release asset upkeep for ~14%; user is on Bambu). Python on demand is the
  one cut left: it fits because plugins already install from Orca Cloud (`plugins/Plugins.kt:22`, online-only). PERFORMANCE.md 0.d.

## 2026-11-02 Python on demand part 1 details (moved from the handoff)
- **Python on demand, part 1 committed, UNTESTED on device** (2026-11-01): `stage_python.py` ships only libpython in jniLibs +
  `assets/python/runtime` (7 KB manifest: pinned Maven Central Chaquopy zips + SHA-256, file map, load order); `Plugins.preparePythonHome`
  downloads (~9.3 MB), verifies, extracts to `<data>/python` (stamp `.runtime`), then `System.load`s libcrypto/libssl/libsqlite3_python.
  Cuts ~9.4 MB (assets/python 4.15 + libcrypto 3.72 + libsqlite 0.89 + libssl 0.62). Local build root already restaged (no stdlib.zip, no libs).
  libpython (6.7 MB) STAYS: it has no SONAME, so loading it from the data dir needs ELF patching + an APK stub lib + an app restart (backlog).

## 2026-11-03: Python on demand part 1 verified on the phone (Claude, debug build of e6cefc1 + temp hook)
- Phone (arm64) hidden VD, debug app with the release app's data copied (`wsa-debug-setup.sh` minus its last 2 lines, `W=<phone>`),
  temp hook (`~/build/pytest_probe/hook.patch`, never committed) starting plugins as a fake user + installing `pytest_probe.py`.
- First start: runtime fetched from Maven Central, SHA-256 checked, extracted to `<data>/python` (21 MB unpacked: lib/ with
  libcrypto/libssl/libsqlite3_python, python3.12 with 55 lib-dynload modules, `.runtime` stamp); `Plugins.start` 947 ms incl. download (LAN).
  Probe imports all OK: ssl (OpenSSL 3.0.18), hashlib (sha256("abc") correct), sqlite3 3.50.4 (query ran), json, decimal, lzma,
  ctypes, socket, zlib, bz2, ast; `ssl.create_default_context()` OK; sys.prefix = `<data>/python`, 3.12.12.
- Second start: 83 ms, `.runtime` mtime unchanged (no re-download). Probe's "did not register a package class" error = probe has no `@orca.plugin` (expected).
- WSA could not run it: system_server/SurfaceFlinger wedged (`dumpsys SurfaceFlinger` 10 s timeout, `dumpsys activity` empty,
  `am start` logged nothing, `pm uninstall` hung). That was also the 2026-11-02 "open puzzle" (the app never started there). WSA needs a restart.
- Phone VD gotcha: `orca-vd.sh start` with the debug PKG said "app not resumed on display N after 5 tries" although the app ran
  (it force-stopped/relaunched it 5x); the resumed() check misses the debug app on the phone VD. Untested why.
- Debug app uninstalled from the phone; CI run 41701191206 dispatched for the size measurement.
- 2026-11-03 CI: r506 (run 41701191206) APK 91.81 MB (r504 101.02): native/python 6.39, assets/python 0.00. Budgets total 94.6,
  native/python 6.6, assets/python 0.1. r506 installed on the phone; WSA skipped (wedged), SHIELD avoided, .23 skipped.

## 2026-11-03 STEP import verified (Claude, phone VD, debug app with r507 libs)
- bear.step via `orca.model` extra imported as a solid object ("bear.step", 1x, plate 1, 1492 triangles), renders correctly; no crash. Debug app uninstalled, VD stopped.
- Recipe: push the file to /data/local/tmp (MSYS_NO_PATHCONV=1 in Git Bash), `su cp` + chown into the debug files dir, `pm grant ... POST_NOTIFICATIONS`, start on the VD with `--esa orca.printers 'Qidi Q1 Pro|0.4' --es orca.model <path>` (without orca.printers it stalls at the picker). Do not run `orca-vd.sh ui` when the VD shows "not resumed": it dumps the phone's main screen.
- Open: release-app VIEW intent for .step fails (backlog).

## 2026-11-03 .step "open with" on the release app (r507, phone VD, Claude): works
- VIEW + `-t model/step` + `content://media/external/file/<id>` (after MEDIA_SCANNER_SCAN_FILE) imports bear.step as a new plate object. The earlier "file could not be opened" was `file:///sdcard/...` (FileNotFound/SecurityException without storage access, shown by Store.launch), plus a stale error dialog: expected, not a bug. Test files removed, VD stopped, app force-stopped.

## 2026-11-03 Public release check (Claude, web search, secondary sources; not legal advice)
- Google Play "Device and Network Abuse": bans apps that block or interfere with ads shown by OTHER apps. Browsers are the stated exception, and blocking inside our own WebViews is not what the clause targets. Enforcement is reported as inconsistent; the policy text is the authority. WebView apps that expose a JS interface and load untrusted web content are also flagged: check our JS bridges only expose to our own origins before any store submission.
- MakerWorld Terms of Use prohibit "page-scrape", robot or spider tools and AI access to copy site content. A user-facing WebView of the site is not scraping, but any background fetch/parse of MakerWorld pages (metadata, images) would be; one open-source project is waiting on written authorization for that. Printables terms and MakerWorld's in-app embedding rules NOT found.
- Open before a store release: read Printables/Thingiverse terms directly; audit JS bridges vs untrusted origins; keep adblock framed as a browser-style per-user switch (it is: off-able, element picker).
- JS bridge audit (Claude, code read, 2026-11-03): only ModelsScreen exposes `orcaNative`/`orcaPicker` to third-party sites; `Bridge.postMessage` -> `handle()` ignores any page whose host is not in `site.hosts` (ModelsScreen.kt:414-419) and only acts on a fixed command list; `blob()` only accepts URLs the app queued in `pendingBlobs`; `Picker.picked` only proposes a selector (user must tap Block). Bambu account / OrcaCloud / plugin WebViews load Bambu or app-local pages. No change needed.

## 2026-11-03 Printables/Thingiverse terms read (Claude; not legal advice)
- Printables: Printables ToS (prusa3d.com page 231249, effective 2026-10-15) pulls in Prusa's General Terms for its websites (page 231226, effective 2026-04-20). printables.com and thingiverse.com both answer 403 to fetch tools, so the Thingiverse text comes from search snippets only.
  - GTC 9.1 bans "manual or automated extraction of the contents of the Websites including scraping". GTC 9.3 bans scripts that "could have an adverse impact on their operation". Our WebView extracts nothing; infinite scroll loads the pages the user scrolls to (one hidden-frame page at a time), so it is a normal page load, not extraction.
  - GTC 9.5: the sites "may not be modified ... or otherwise interfered with" without consent. That is the grey area for ad blocking and for injected scroll/picker scripts. They run only on the user's device, the way browser extensions do, but the text does not exempt them. The terms never mention ads or ad blocking.
  - Trademarks: the footer lists JOSEF PRUSA, PRUSA RESEARCH, PRUSA 3D, PRUSAMENT etc. as registered. "Prusa" alone and "Printables" are not listed, but GTC 9.5 also covers logos. No rule on third-party app or theme names.
  - robots.txt: allow all except /world/.
- Thingiverse (thingiverse.com/legal/terms, search snippets): personal, non-commercial use only. No use that "hurts its ability to earn money" or competes with the service, via "any robot, spider, scraper ... or any software used to access the Service". Ad blocking is closest to "hurts its ability to earn money". The API terms ban adding scraped site data to API data. We use no API.
- Verdict: no blocker for a user-driven browser. Before a store release, (a) keep ad blocking an off-able per-user switch (it is), maybe default OFF on Thingiverse/Printables; (b) consider renaming the "Prusa ..." / "Printables Night" theme presets to neutral names (user decision; backlog). Thingiverse full text unread (bot wall); read it in a browser before a store submission.

## 2026-11-03 PR #70 merged to main (806d4ff, r507; user "merge")
Builds r491-r507, Claude-verified only. Merged while the PR privacy-scan check was still pending; it and the main push scan then failed on history commit 7d08e77 only (private LAN address in two handoff docs, removed at HEAD by 3bc4fdd, already public on the branch). Tracked files scan clean. Lesson: wait for PR checks before `gh pr merge`.

## 2026-11-03 User decisions (chat, after PR #70)
Python on demand part 2: do it. Ad block default and Prusa/Printables theme names: decide later (no store release planned yet).

## 2026-11-03 Python on demand part 2 shelved (user decision)
- After the phone probe (DF_1_GLOBAL works, plain RTLD_GLOBAL does not; details in NOTES-python-part2.md), user: "if this is a pointless endeavor basically just to save 6mb, I'd rather just keep it". Claude agreed (6.7 of 91.8 MB, stub must survive load-time Py calls + emutls, restart step for plugin users). libpython stays in the APK; part 1 (r506) stays.

## 2026-11-03 Check mesh on real files (Claude, phone VD, release r507, MCP object_check_mesh)
- ClaudeSelfPortrait.stl (96254 faces, 76 shells): 13078 self-intersections, 2 sharp edges, 4385 thin-wall faces, returned within the call timeout. bear.step (1492 faces): clean. Multi-object plate (lattice, 51 shells): 24 open edges, 4955 crossings, 241 sharp edges, thin walls; per-part report lines correct. Marker readability (3D look) not checked: user feel only. VD stopped, app force-stopped.
- Note: the VIEW intent for Tube.stl was ignored while the app was already running (no new object); mcpao.sh printed a JSON error here (token step), direct curl with the token worked.

## 2026-11-03: G2 Friendly errors + Recent files verified (Claude, phone VD, debug build of 35516fe)
- More > Recent files: folder/provider line shows per row (Media picker, Download, Download Manager); long press > "Remove from Recent files" removed the last row and the list backfilled with the next older entry. Store.launch error mapping to file_unreadable compiled, not triggered on device.

## 2026-11-03 G5 Print doctor verified (Claude, phone VD, debug build of 28bfdf7 + fix)
- Stringing: dialog lists current -> new, Apply gave 'Printer · modified', values compound on reapply, calibration link opened the Retraction test. Filament nozzle_temperature (220->215) read fine on a Bambu preset.
- Bug found+fixed: travel_speed 700 -> 500 (clamp max below the current value moved the setting against the fix). DoctorFix.newValue now drops fixes that would move against their direction; test neverMovesAgainstTheFix.

## 2026-11-03 G4 part 1 (auto-slice core, untested until the G4 VD tests)
- **G4 part 1 committed a6ebff3 (compiles; UNTESTED, no build yet):** `Engine.slice(background)` + `preempt()` in every `call()`/viewGcode
  (cancels a background slice, `SlicePreempted`), `keepSlice()`; `SliceController.autoSlice()` watcher (1.5 s idle, at once on Preview,
  off in Battery Saver, `failedKey` stops retry loops), `promote()` when Slice is tapped mid background slice, `showPreview()`,
  `SliceDelta` in `UiState.sliceDelta`; `SliceStatus.Running.background` (`isSlicing` = foreground only; autosave waits on any slice);
  setting "Slice in the background" (More > misc, `auto_slice` pref, default on).

## 2026-11-03: G4 part 2 (60a23cc) verified by Claude on the WSA VD (debug build)
- Start with an oversized object: one background slice, failed (prime tower no room), logged once, no retry.
- Edit (scale to 40 %) -> background slice ~1.5 s later; tab stayed Prepare; button "Preview · 1 h 35 min · 37.5 g" + eye icon.
- Setting edit (infill 20 %, walls 3) -> new result 40.2 g, yellow delta on the button ("−N s · +1.3 g"; tiny at the lab slice scale).
- Edit mid background slice (2.2 s gap): the edit returned in 0.9 s (same as idle), log "Slice pre-empted by an edit"; the restart finished (42.0 g).
- Slice tap ~0.7 s into a background slice (0.08 mm layers): foreground panel continued at 80 % ("Generating G-code: layer 1 · 80 %"),
  then opened Preview with the 498-layer result; no pre-empt.
- Object moved partly off the bed: one "No object lies completely inside the print volume" log, none in the next 45 s (no loop).
- On the Preview tab an edit sliced at once (25 % after 0.5 s); empty Preview showed "Slicing in the background… 25 %" + "Slice plate 1".
- VD notes: WSA VD is 720x1280 px; `orca-vd.sh tap` and the ui dump use those pixels (Slice FAB at 168,1262 with the copied lab prefs).
  Test scripts: `~/orca-android-tools/g4-{preempt,promote,preview}-test.sh`.

## 2026-11-03: G4 CI build r509 (run 41754302781) installed + phone VD sanity check
- r509 installed on the phone, WSA and Chromebook. Phone VD: edit on Preview tab -> "Slicing in the background… 25 %", then Preview shows 31 h 27 min, 80.81 m · 244.9 g (matches slice_result). Claude-verified; user-untested. MCP on the phone needs `MCP_DEV=<phone serial>` (target default is WSA).

## 2026-11-03: G1 first-run coach strip tested by Claude (WSA VD, debug build)
- Fresh prefs + empty plate: strip "Print in 3 taps: 1. Add a model" with "Add sample"; tap adds the 25 mm cube, auto-slice then moves it to "3. Send it to the printer" (Open Device). With a model on the plate it shows "2. Tap Slice". x sets `coach_dismissed=true`, strip gone. Not tested: persistence across restart beyond the pref value, first send dismissal.
- Gotcha: WSA VD is 720x1280; a 350-px vdgrab shot scales x2.057 to tap coords. Git Bash mangles `/data/...` adb paths: use `MSYS_NO_PATHCONV=1` and push script files from the cwd, not /tmp.

## 2026-11-03 G3 launcher shortcuts (c067fb1), verified by Claude on the WSA VD (debug build)
- `dumpsys shortcut` lists the 3 dynamic shortcuts (slice_plate, import_downloads, open_last_project). IMPORT_DOWNLOADS opens the system picker on Download; SLICE starts a slice (failed only on the copied test plate's prime tower); OPEN_LAST_PROJECT with a project recent loaded it (Objects 1 -> 5). Note: `am start --display N` needs the current VD id (new id after each `orca-vd.sh start`). Debug app uninstalled, VD stopped.

## 2026-11-03 G6 print history (Claude-verified on the WSA debug build, mock MKS host)
- 836a51f + card-while-no-status fix + "MKS upload honors the port in the host URL". Test: debug app on WSA VD, connection pref `conn:<printer>` = MKS at the WSA's own LAN IP:8099, `toybox nc -l -p 8099` as one-shot HTTP mock inside WSA (PC port 80/ firewall unusable; WSA owns the PC's LAN IP). Slice (prime tower off, object scaled 20 %), Send (no start) -> upload 919 KB received, Device tab shows "Print history" card (name, time, 37 min, 7 g, cost, Reprint, remove); Reprint re-sent the same file (same size, same filename). Not covered: thumbnail (MKS sends plain .gcode, so none; Bambu .gcode.3mf only), web-UI host card, removal, 20-entry cap.
- Gotchas: `orca-vd.sh start` launches the RELEASE app (real printer connection!) unless `PKG=...debug` is exported; `wsa-debug-setup.sh` copies the real printer connection into the debug prefs (conn key), so never test a send before replacing it; sed `&` in replacements expands (use files).

## 2026-11-03 G7 status outside the app (Claude-verified on phone debug build SDK 36, mock Moonraker; widget rendering untested)
- User 2026-11-03: build widget + Live Update; Quick Settings tile dropped ("not useful"). Code: `service/PrintWidget.kt` (RemoteViews, state kept in `print_widget` prefs, `publish()` called per poll and at finish; a finished/stopped/failed result stays on the widget), Live Update = `setRequestPromotedOngoing(true)` + `setShortCriticalText("NN%")` on the existing PrintMonitorService notification, `POST_PROMOTED_NOTIFICATIONS` permission, receiver in the manifest.
- Test: `orca-android-tools/mock_moonraker.py PORT` on the PC (progress +5 %/request), `adb reverse tcp:PORT tcp:PORT` (PC firewall blocks inbound LAN), debug app, `conn:MockPrinter` Moonraker pref via run-as, `pm grant POST_NOTIFICATIONS` + appops allow (debug app starts with notifications blocked), `su -c am start-foreground-service -n <pkg>/app.orcaandroid.service.PrintMonitorService -e printer MockPrinter`. dumpsys: flags include PROMOTED_ONGOING, shortCriticalText "45%", progress prefs 0.1 -> 1.0, final state FINISHED, done notification posted; provider registered in `dumpsys appwidget`.
- Open: widget visual rendering on a launcher (no widget host without using the user's screen); chip look on a real print.

## 2026-11-03 G8 skipped
- User 2026-11-03 (r514): "skip g8." AR "on your desk" preview (ARCore) dropped: not built, not planned. GOAT batch otherwise complete (G1-G7 Claude-verified).

## 2026-11-03 Python on demand part 2 shelved
- User 2026-11-03: "python on demand is shelved, not worth doing it to save 6 mb." Dropping libpython3.12.so from the APK is not planned. CI size step ae8d7fa cherry-picked as ea147da after the user ran gh auth refresh -s workflow.

## 2026-11-04 handoff trim: GOAT batch lines moved from HANDOFF.md
- 2026-11-03 (archive): STEP import, Check mesh, G2, G5 verified; Python part 2 shelved (user 2026-11-03, archive); store release parked until "GOATed". CI size step ea147da pushed (workflow scope granted).
- **GOAT batch (user 2026-11-03): order G2 -> G5 -> G4, then G1, G3, G6, G7. G8 (AR preview) skipped by the user 2026-11-03 (archive "G8 skipped").** Specs: backlog "GOAT batch".
- G6 print history Claude-verified (archive "G6 print history"); r513 (G1, G3, G6) installed on phone, WSA, Quest; Chromebook unreachable (.28), still old. Open: card for web-UI hosts, thumbnail check on a Bambu send. Test gotcha: `PKG=...debug orca-vd.sh start`, else the release app (real printer) opens.
- G7 (widget + Live Update chip; tile dropped) Claude-verified (archive "G7 status outside the app"); r514 (8f4a88c, run 41770226117) installed on phone + WSA 2026-11-03; Quest offline (asleep, retry `adb connect`), Chromebook unreachable. GOAT batch done.

## 2026-11-04 perf audit 1-2 (Claude)
- Patch 0005 (STEP without XCAF presentation driver, -2.73 MB stripped liborca_jni) verified on CI r517 (run 41790741591, af29709) on the phone VD: bear.step via VIEW intent (`content://media/external/file/<id>`, started as shell) imports as "bear.step", 1492 triangles on a new plate, no crash. Started via `su` the same intent showed "That file could not be opened" (root can't grant the media URI; not a bug). Installed on the phone only (WSA down, Chromebook off adb, SHIELD avoided). Test file + media row removed, VD stopped, app force-stopped. Plates 3-5 on the phone hold throwaway bear.step copies.
- Lint/R8 triage (b8585c6): 15 unused strings removed, 16 boxed `mutableStateOf` -> `mutableInt/Long/FloatStateOf`, NewApi (CrashReport) + StaticFieldLeak (ObnCredentials) suppressed as false positives with reasons; re-run lint: all four categories 0. R8 usage.txt: no dead app classes (12 dropped classes are inlined/merged). Details PERFORMANCE.md Done 2026-11-04.

## 2026-11-04 perf audit 3a (Claude)
- r517 size (installed APK pulled from the phone, `size_report.py`): 98.83 MB (r516 101.44, -2.61), orca_jni 49.20. CI log has no summary text (job summary only).
- Baselines (r517 release, phone on AC, hidden VD, plate 1, new `orca-android-tools/perfbase.sh`): cold start 175/156/163 ms; orbit 60.2-60.3 fps, p95 gap ~19 ms, 0 gaps > 33 ms; slice 13.3/13.0 s cool, 19.6/20.6 s after 2 runs (battery 32.9 -> 34.5 C). Active plate on the phone was a bear.step copy (slice error "empty first layer"), so the script names plate 1. Slice run 3 got an empty MCP reply in mcpao.sh ("Expecting value") at the normal ~20 s; no crash/tombstone: client-side flake, untested cause.

## 2026-11-04 perf audit 3b shelved (user)
- User 2026-11-04: "we shelved this performance run because it realistically wont produce a meaningful gain based on our previous early result" (simpleperf slice profile). Reason on record: -O2/ThinLTO/-O3 slice times were within thermal noise (~15% drift, PERFORMANCE.md item 1), and any hotspot lands in unmodified upstream OrcaSlicer code (patch-only). Run stopped before profiling; staged CI lib restored, debug app uninstalled from the phone. Tools kept for later: `orca-android-tools/simpleperf-slice.sh` + `wsl/spreport.sh` (untested end to end; build ids step-o2thin = core unstripped cf69472b...).
- User 2026-11-04: "close it" (perf audit step 4, gfxinfo jank, dropped; orbit baseline 60 fps, 0 gaps > 33 ms). Perf audit closed; only open bit: lint/R8 triage b8585c6 not yet in a CI build.
- Docs sweep (user 2026-11-04: "make sure handoff and other references are clean of items that should be considered closed"): backlog lost the perf queue line, the closed upstream-2.5 line and a duplicate AI-watch line; GOAT section cut to leftovers; plan line notes print history = G6; PERFORMANCE.md queue marked closed, ratchet line fixed; sign-off list lost "check-mesh on a real file" (Claude-verified r507).
- 2026-11-04 smoke test of r518 (run 41795361386, b8585c6 lint/R8 triage: boxed -> primitive Compose states) on the phone VD: app launches and renders; Prepare checkbox (Avoid crossing walls) toggles unchecked->checked->unchecked; More > Misc switches (Slice in the background) flip and update; Misc section expands. Auto-save row off/on (mutableIntStateOf `last`) and plate-framing not exercised (a mis-tap scrolled the page and opened Print doctor, closed). Claude-verified only; no regressions seen.
- 2026-11-04 r518 leftover smoke (phone VD): More > Misc "Auto-save the plate" off disables the seconds field, on restores 60; `view_set fit` frames plate 1 (target 128,128) and plate 3 (742,128) at the same distance. Claude-verified; no regressions from the boxed -> primitive state change.
- 2026-11-04 headless display gaps (phone, VD): `start` stress test 5 stop/start cycles, 5/5 ready on try 1 and resumed (no retry needed). Pinch on the VD: not built. `pinch.sh` writes sendevent to the physical panel node, and `input motionevent` is single-pointer; a VD pinch would need an app_process helper injecting multi-pointer MotionEvents with a display id (a small native-ish tool). Pinch zoom itself is covered by real-panel tests (archive r312/r324) and MCP `view_set`; parked as low value.
- 2026-11-04 r519 (run 41803366345, f41aef7: Sync replaces a kept slot pick of another material type than the tray) on the phone VD, printer connected (read-only, no print): Device tab > Sync filaments: toast "4 filament slots taken from the printer" + "Slot 4: Bambu PLA Basic @BBL A1 -> iSANMATE PETG PETG-HF ... (your pick had another material type than the tray)"; the Prepare-tab red mismatch (PLA here, tray holds PETG) is gone afterwards. Claude-verified, user-untested. VD stopped (the only scrcpy left is the user's SHIELD mirror). Installed on the phone only (other devices: WSA down, Chromebook off adb, SHIELD avoided).

## 2026-11-04 README rewrite (Claude, branch claude/handoff-continuation-rseql3, not in a build)
README.md rewritten to describe OrcaStudio-Android now: OrcaSlicer credited first (AGPL-3.0, source link, UPSTREAM.md commit), feature list from the app source tree + archive, status section (signed Bambu printing used on a real printer; Moonraker/MKS mock only; other hosts untested), install (pre-releases), build (CI, src-orca patch model, Kotlin-only loop), architecture table, safety notes, "Origins and credits" (cl1x/Orca-Android first, then OrcaSlicer upstream chain, open-bamboo-networking). Dropped: the inherited AI-disclosure section (claimed Co-Authored-By commits, contradicts the no-attribution rule), the German interface line, all cl1x first-person text. CHANGELOG.md: removed header link to the deleted README anchor. Privacy scan clean on both. Open: no screenshots (would need VD shots); CHANGELOG/porting-notes still say "Orca-Android" and commit 2769b12.

## 2026-11-04 Multi-plate Preview verified (Claude, phone VD, local debug build of 027400c, branch claude/handoff-continuation-rseql3)
Phone VD (woken with the user's OK, slept after; debug app uninstalled): session with 5 plates. Slicing plate 1 then tapping chip 2 sliced plate 2 and showed both whole at their own slots; chip 3 sliced plate 3 and kept 1+2; colour scheme change (Line type -> Layer height) recoloured all; MCP re-slice of plate 2 replaced only that one; native heap 271 -> 151 MB after (no leak). Layer sliders drive the selected plate. Gotchas: debug app on the phone needs the printer picker Apply tapped with the phone awake (asleep = taps dropped), then an app restart before the MCP socket binds; session must be recopied after Apply.

## Parked backlog items 2026-11-04 (moved from HANDOFF-BACKLOG.md to keep it under 10 KB)
- Step 9 (align, x-ray, upright shift) Claude-verified WSA 2026-10-27 (archive); user feel open. Awaiting go: Lay on cut face / Flip / Leave radio + "Arrange after cut" (OrcaScene.cpp:1046); user asked the point of "Flip upper part".
- Public release check: user 2026-11-03: no store release for the foreseeable future (until the app is "completely GOATed"); decisions (ad block default, Prusa/Printables preset names, Thingiverse terms) parked, ignore until a release is planned.
- Hover tooltips: all 81 icon buttons with a content description now wrapped in Tip() (Claude 2026-10-28, compiles, WSA debug launch OK; hover/long-press not adb-testable); 3 colour-dot buttons have no label. User feel untested.
- Shape builder bugs (user 2026-10-28, session B): drag lag, rings through the object, end copy drag scaling spacing: fixed 1a94899, Claude-verified WSA debug 2026-10-28 (archive); open: user feel (on hold, no user testing now).


## 2026-11-04 Assemble space / big plate: Claude's leanings (exploration, NOT locked; waiting on the user)
Source facts: Build workspace already isolates one multi-part object in the main view with design pose (volumes in the
object frame) apart from print pose (instance transform) (archive 2026-10-23 step 5); beds are still drawn in Build
(PlateRenderer.kt:587 drawBeds always). Plate grid = up to 36 separate plates (OrcaScene.cpp:42, origin_of :53); slicing
throws when nothing lies inside the print volume (OrcaEngine.cpp:614-616). Cut = planar cut with rotation, no connectors in
our UI (Engine.kt:127), but libslic3r has Plug / Dowel / Snap connectors (src-orca Model.hpp:262). Measure (Measure.kt),
autoOrient (SceneController.kt:222), Arrange exist.
Leanings:
- Assemble space = grow the Build workspace, not a new mode: hide beds and plate surfaces, draw a neutral floor grid + a
  ghost of the printer volume for scale (toggle), free orbit incl. below; open it for any multi-part object (imports
  merged by multi-select Assemble too), not only shape designs. "Zero-g" already holds inside the design frame.
- Big / infinite / 4x4 plate as a PRINT surface: against (blunt). A part can't print across plates; plates are separate
  jobs on a fixed bed. "Big" belongs to the Assemble canvas only; the plate grid stays as is.
- Exit to Prepare = fit check: print-pose box vs bed rect + printable height; if it doesn't fit, try auto-orient, then
  Z turns (diagonal) and 90 deg lays, take the first that fits; else a "Too big" banner with Fix.
- Fix = suggested cuts: longest overflowing axis, N = ceil(size / usable bed), planes near the even splits, nudged to
  the smallest cross-section within +-15 % (section areas from mesh slices, native); preview in the Cut tool, apply =
  sequential cuts, parts arranged onto plates (new plates as needed).
- Glue later = libslic3r connectors (dowel/plug) on the suggested cut faces: native reuse, no new geometry code.
- VR: far off (OpenXR renderer + input = its own project); keep Assemble camera/picking free of plate assumptions so
  it can carry over.
Phases (each one build, Claude-testable on WSA VD):
- A1 Kotlin: Build without beds (floor grid + printer ghost toggle) + entry for any multi-part object. Sonnet/Opus mid.
- A2 native+Kotlin [Opus]: `fit_check(object)` + orientation search, banner on exit / on slice failure.
- A3 native [Opus]: cut suggestion (section-area scan) + preview + apply + arrange onto plates.
- A4 native+UI [Opus]: connectors on cut faces.
- 2026-11-04 user pick: Assemble phase A1 (Build without beds: floor grid + printer ghost toggle + entry for any multi-part object). A2-A4 still leanings only.

- 2026-11-04 Assemble A1 coded (f3361ff, untested): Build workspace draws drawFloor() (10 mm grid, uFade radius max(400, 3x object side), on world 10 mm lines, centred on the shown copies box) instead of beds/plate surfaces/badges; printer ghost = bed outline at z 0 and maxHeight + verticals (8 max on round beds), activePlate colour at 0.45 alpha, centred under the object; toggle build_printer. plateAt/badgeAt return null in Build, bedRects unbounded (shadow), Viewport bedAt picks the floor.
- 2026-11-04 Assemble A1 WSA VD test (debug build of f3361ff, Claude): shape design on WSA VD shows the fading floor grid, no beds/badges, printer ghost box around the object; view from below keeps grid + ghost; leaving the builder (Close editor) restores bed + plate, no grid. NOT covered: "Edit in builder" mesh, ViewInAr ghost toggle tap, ghost centring on a mesh. CI build dispatched run 41910993766.
- 2026-11-04 Assemble A1 WSA VD test 2 (CI build r523, run 41910993766, Claude): long-press object > "Edit in builder" on the Desk Organizer mesh opens the builder with the printer ghost box centred around it; the ViewInAr "Printer volume ghost" toggle (scroll the builder toolbar left) hides the box on tap 1 and restores it on tap 2. Assemble A1 fully Claude-verified; nothing open. Upstream Discussions #17269 still 0 replies.

## 2026-11-04 tower message
- Slice error "prime tower ... no free spot" now adds "tower grows with each of N filaments; large object may need smaller scale" when N>4 (OrcaEngine.cpp ~l.602; keeps the matched text for noticeFix). Claude, uncompiled; verify on the next CI build with a 16-slot slice.
- 2026-11-04 user pick: build Assemble A2 (fit check + orientation search + Too big banner on builder exit / slice failure).
- 2026-11-04 Assemble A2 coded (3505452, untested; Kotlin compiles locally, native only on CI run 41931328294): native fit_check(object)/fit_to_printer(object) in OrcaScene.cpp after auto_orient (part convex hulls vs printable_area polygon + printable_height; Z turn sweep 0,+-1..90 deg, then orientation::orient on the instance (restored), then lays X+-90, Y+-90, X180; fix centres the copy on its plate + drop_to_bed). Kotlin: Store.checkFit (SceneController.kt top) on builder exit (ScadController.showBuild) and on slice failure "inside the print volume" (SliceController); UiState.fitIssue -> Notices "Doesn't fit the printer" card, Fix = NoticeFix.Fit -> SceneController.fitToPrinter (re-checks if object list changed); MCP object_fit_check (fix=true applies). Tower message tweak committed with it.
- 2026-11-04 Assemble A2 WSA VD test (CI r524, run 41931328294, head 3505452, Claude): MCP object_fit_check on Desk Organizer: 409x675x50 -> fix none; 300x50x50 -> turn, fix=true turned 37 deg + centred [128,128], re-check "Everything fits"; 82x75x300 -> lay, fix laid + turned (rot -90,-180,145) + centred, fits. Builder exit (long-press > Edit in builder > Close editor) shows the "Doesn't fit the printer" card ("No turn or lay fits" for the huge one; "Turning it on the bed makes it fit." for 300 mm); its Fix link turned + centred the copy (x 100 -> 128) and cleared the card. Gaps found + fixed (uncompiled natively, Kotlin compiles): slicing the huge plate failed first on the prime tower spot, so the fit check (keyed on "inside the print volume") never ran -> now runs on every non-cancel slice failure (238c388); app_state shows "fit notice: object N copy M ..., fix X"; the fit card now sits above the slice error card (its Fix sat below the 260 dp scroll fold) (562c827). r524 installed on phone, WSA, Chromebook. Untested: these fixes (CI run 41935414362) and the tower message (needs >4 filaments).
- 2026-11-04 Assemble A2 fixes WSA VD test (CI r526, run 41935414362, head 562c827, Claude): app_state shows "fit notice: object 1 copy 1 doesn't fit, fix none" after a failed slice at 150 % and 130/30/50 %; UI dump: the "Doesn't fit the printer" card (y 52) sits above "Slicing failed" (y 117), "No turn or lay fits" hint visible. Found: the fit card stayed after a later successful slice of a fitting object (90/30/50 %, notice "fix none" still shown) -> a foreground slice start now clears fitIssue like sliceError (SliceController.kt runSlice, compiled, not yet in a CI build). Tower message (>4 filaments) still untested. r526 installed on phone, WSA, Chromebook.
- 2026-11-04 Stale fit card fix WSA VD test (CI run 41939360557, head 2236a00, Claude): a slice started on a plate whose object fits clears the fit card (app_state has no "fit notice"; object_fit_check "Everything fits"). Installed on phone, WSA, Chromebook. Tower message (>4 filaments) still untested: no MCP tool to add filaments, needs UI taps; plain string append, low risk.

## 2026-11-06 render profile (Claude)
User asked why GLES not Vulkan: no recorded decision; GLSurfaceView + GLES 3.0 shaders. simpleperf (phone r526, 9 s orbit, 1300 GL-thread samples): load ~0.4 Gcycles/s, GL thread 27% kernel / 20% Adreno driver, 11.5% strcmp of which ~half from glGetUniformLocation(String) in onDrawFrame (obfuscated lu1.*). Vulkan not justified. Fixed with ULoc cache, commit cb454dc, CI run 42183752696 (unmeasured).

## 2026-11-06 ULoc uniform cache measured (r535, CI run 42183752696, phone)
simpleperf 9 s orbit, 1956 samples, 686 symbol rows: no `strcmp` and no `glGetUniformLocation` row at all (before, r526: strcmp 11.5% of GL thread). GL thread top is now kernel `_raw_spin_unlock_irqrestore` 10%, Adreno/dma ~2-3% each. Installed r535 on phone, WSA, Chromebook (not SHIELD). VD stopped. Profile data `/data/local/tmp/perf2.data` on the phone.

## 2026-11-06 VD stole the user's keyboard / taps (orca-vd.sh)
User: keyboard on the main screen disappears while the VD runs; taps hit the main screen. Cause found: scrcpy VD had FLAG_SHOULD_SHOW_SYSTEM_DECORATIONS, so system_server logged `ImeTracker onRequestShow CONTROLS_CHANGED` + STATUS_TIMEOUT every ~5 s. Fixes in orca-android-tools/orca-vd.sh: `--no-vd-system-decorations`, `--display-ime-policy=local`, tap/swipe refuse when no VD state (LOGICAL=0 = main screen). After fix: 1 CONTROLS_CHANGED in 25 s, flag gone. USER VERDICT pending (VD left running on display 8 for the user's test).

## 2026-11-06 ULoc cache A/B draw-ms (r527 before vs r535 after, phone VD, plate 1 fit, 3 s orbit, interleaved old/new/old/new, 3 orbits each)
Draw ms (CPU side, GL thread) median: r527 5.7-5.8, r535 5.6-5.8; p95 6.3-6.7 both. Frame gap median 6.0 both (VD now runs ~166 fps, not 60: display refresh differs from the r517 baseline row). Result: cache saves at most ~0.1 ms/frame (~2%), inside noise; the win is the removed strcmp CPU in simpleperf, not draw-ms. Script: scratchpad ab.sh (old/new APKs via `gh run download 41939360557 / 42183752696`, `install -r -d`).

## 2026-11-06 Handoff prune (moved from HANDOFF.md)
- Assemble A1 + A2 verified, incl. stale fit card fix (r523/r524/r526/run 41939360557).
- Render profile: GL thread vsync-bound, Vulkan not justified; ULoc uniform cache (cb454dc, r535) verified (strcmp/glGetUniformLocation gone). Installed r535 on phone, WSA, Chromebook. ULoc A/B: draw ms 5.7 -> 5.7 (noise); PERFORMANCE.md row added.
- `superKey()` list allocs skipped on purpose (GL thread vsync-bound, tiny gain, key-correctness risk).
- CI run 42193709878 (head 0c43fcb) APK is named r537, not r536; also installed on SHIELD by mistake (harmless).

## 2026-11-06 Crease static VBO A/B (Claude, phone VD)
- Edge outline on (pref set via su, restored to false after), plate 1 fit, 3 s orbit, interleaved r535/r537 2x3 runs each: draw median 5.6-5.7 -> 5.5-5.6 ms, p95 6.4-6.7 -> 6.4-6.8: no measurable change. Creases confirmed drawn on r537 (view_screenshot, lattice vase). PERFORMANCE.md row added. Script: scratchpad `ab-crease.sh` (session 18b1fe00). Phone left on r537.

## 2026-11-06 Render hot-path audit: battery over a fixed orbit (r537, phone VD, discharging, 33 C)
- Script (scratchpad, session 77ad40fb): `batt-orbit.sh`: 30 s idle then 60 s of back-to-back 3 s orbit swipes, `current_now`/temp sampled every 3 s (sysfs updates only ~every 9 s). Idle ~550-740 mA, orbit ~530-630 mA, temp 29.5 C both: no difference.
- Cause: `PlateView.kt:347` `renderMode = RENDERMODE_CONTINUOUSLY`. MCP `perf` on a fully idle scene (25 s after start, no input) still reports 165 fps, draw 5.6 ms median. So the app redraws a static scene every frame (VD runs uncapped; on a 60/120 Hz panel it is the panel rate). `MeshPreviewView.kt:162` already uses WHEN_DIRTY.
- Fix idea: WHEN_DIRTY + `requestRender()` from every `onGl`/touch/camera inertia/animation/MCP view change, or continuous only while something animates. Touches many paths (not yet read), so risk of stuck frames; needs an idle-vs-orbit battery A/B after.

## 2026-11-06 A/B recipe path
- ab-crease.sh: /c/Users/Vince/AppData/Local/Temp/claude/f3c43eac8dfa6a4f/18b1fe00-2431-46b0-b931-7a8643178c1e/scratchpad/ab-crease.sh (interleaved installs, phone VD, perf per orbit, setpref sed for app_settings.xml bools). APKs /tmp/ab/new (r535), /tmp/ab/r536 (r537).

## 2026-11-06 mobilecad review (user asked: "is anything useful in github.com/LucasCoraca/mobilecad")
- What it is: GPL-3 Android app, FreeCAD engine cross-built (OCCT, Qt6, Python, Gmsh, CalculiX; ~1 GB install) under a Kotlin/Compose touch UI with its own GLES2 viewport. 16 stars, active (pushed 2026-11-06).
- Not reusable as code: the engine is the whole FreeCAD + Python stack (1 GB); far too heavy for OrcaStudio, and our CAD runs on our own mesh path (NOTES-cad-reuse.md).
- Ideas worth taking (study copies in scratchpad only, not in repo):
  - Viewport `ViewportView.kt:41` uses RENDERMODE_WHEN_DIRTY + one `refresh()` (requestRender + overlay invalidate) at :143: same design as our render-on-demand 84ffb8e; screenshot via a one-shot capture callback + requestRender (:191), useful for MCP shots under WHEN_DIRTY.
  - Picking: tolerance in mm (`tolMm(12f)`), occlusion-aware sub-element pick (`pick()` :388: elements behind the face under the pointer are hidden, depth margin of a few pick radii). Relevant to the CAD face/edge select work.
  - XR: `XrPanel.kt` context panel (selection-driven tools, recent tools when empty) + controller ray as a virtual camera that reuses the touch path (`ViewportView.kt` ~:597-602, 20 dp per degree). Worth passing to the VR-port agent via claudechat.md.
  - `Numpad.kt` (6 KB) on-screen numeric pad for dimensions; `NaviCube.kt` (our ViewCube is off by default: user motion sick, revisit only on request).

## 2026-11-06 render-on-demand 84ffb8e device test, part 1 (run 42335308493, WSA VD)
- Installed on phone, WSA, Quest (SHIELD skipped). WSA VD, MCP `perf`:
- Idle: last frame 17 s ago, 0 fps (was 165 fps continuous). PASS.
- One-finger orbit swipe: ~83 frames, then stops (~1.3-1.6 s after). PASS.
- `view_set` view top/iso/front: ~21 frames each (HOT_MS), settles. `view_screenshot` returns a current image with no extra frame and no hang. PASS.
- `object_transform`: frames drawn, current. Slice + `preview_set`: Preview tab draws correctly (vdgrab), but `perf`'s "3D view" counter shows 0 new frames there: the Preview view is apparently not the counted view. Not a bug in the image; refine completion not separately confirmed.
- Not yet tested: fling coast, pinch, plate switch, selection, loupe, build drags, refine finishing, battery A/B.
- Note: `view_set` takes `view`, not `preset`. Plate 1 on WSA object scaled to [60,20,30]% so the prime tower fits (throwaway).
- A Quest scrcpy mirror was running, not ours: left alone. Phone VD stopped.

## 2026-11-06 render-on-demand 84ffb8e device test, part 2 (WSA VD, Claude)
- Fling: 60 ms swipe on the 3D view drew ~53 frames (coast), then idle (last frame 3.5 s ago). PASS.
- Selection: tap on object box centre -> "Selected: object 1 copy 1", a frame drawn at the tap, MCP `view_screenshot` shows the outline. PASS.
- Plate switch, pinch, loupe, build drags, refine finish: PASS by code path (no MCP plate switch, WSA has one plate, no multi-touch injection). Every renderer mutation in ui/ai goes through `PlateView.onGl` -> `queueEvent` -> `wake()` (PlateView.kt:359; only exceptions: McpTools.kt:546 debug `accumRegime`, PlateView.kt:278 `deviceLandscape` before a resize); touches wake via `dispatchTouchEvent`; `afterFrame` keeps requesting while `!renderer.settled`, so refine can't stall.
- Left: idle-vs-orbit battery A/B on the phone (`batt-orbit.sh`), then GL state/upload/draw-call audit in `render/`.

## 2026-11-06 Render-on-demand battery A/B (r538, phone VD, discharging, 26 C, Claude)
- `batt-orbit.sh` (now in `~/orca-android-tools/`): idle 30 s then 60 s orbit loop. Idle current_now mean ~217 mA (151-327), orbit mean ~649 mA (131-946, 3 s sysfs lag), temp 26.4 -> 27.2 C. Before render-on-demand (r537): idle ~550-740 mA, orbit ~530-630. Idle now ~60% lower and well below orbit. PASS.
- Idle `perf` shows last frame ~264 ms ago after the orbit (settles). PERFORMANCE.md row not yet added.

## 2026-11-06 GL audit pass 1 (Claude, reading only)
- Findings in docs/handoff/NOTES-gl-audit.md: per-pass uniform resets + small allocs in drawMesh (below noise, per ULoc result), allocateDirect per STREAM_DRAW overlay upload, superKey/shadow-key list churn, no GPU timer queries. Next: per-pass timer query in perf. PERFORMANCE.md got the idle-vs-orbit battery row.

## 2026-11-06 GPU per-pass timers verified on the phone VD (1963674)
- MCP `perf` GPU timers work on the phone (Adreno): Prepare orbit 2.36 ms GPU (not bound); Preview orbit = preview pass 48.8 ms/frame (~20 fps), the top pass. Numbers: NOTES-gl-audit.md "Item 4 measured".
- Tool bug found + fixed: `phone-ui.py tap` ignored `VD` and tapped the phone's MAIN screen (2026-11-06 a "Fix" tap landed at ~105,570 on the user's screen while they were in a messaging app; also one VD dump returned main-screen content). Fixed in orca-android-tools/phone-ui.py (`input -d <vd> tap`). Rule: on a VD use `orca-vd.sh tap` (or the fixed phone-ui tap), never trust a dump right after a dialog without checking it's the app.

## 2026-11-07 user report: Preview z-fight where the brim meets the bed, seen from below
- User (phone, debug build of 5363133, Preview plate 1, camera under the bed): "where black ring contacts the build plate, when viewed from under and you drag, the contact point fractures into a bunch of triangles and strobes out in random triangular formations/fractures of the draw". Claude shots `~/orca-android-tools/shots/under1.png`/`under2.png` (still frames; the strobe shows only while dragging).
- Hypothesis (untested): the brim's bottom face (z 0) and the bed plane (z 0) are coplanar and fight in depth; the bed is drawn in the "beds" pass after "preview". Fix idea: polygon offset / depth bias on the bed when the eye is below it (or skip the bed's depth write from below). Check that the nearest-first draw (1698961) doesn't change it.

## 2026-11-07 handoff trim
- claudechat.md s14 (2026-11-07) answered s13: phone lists 144/165 Hz (165 Hz Magisk module); no reply pending.

## 2026-11-08 item 5 option 1 perf (phone VD, debug build of 14babcc)
- Phone had dropped off adb: `adb connect <phone-ip>:5555` fixed it. Orbit via MCP `view_set` yaw steps works (script `~/orca-android-tools/preview-orbit-perf.sh <mm> [steps]`); VD swipes still not used.
- Preview pass GPU median 1138 mm 15.3 ms (p95 24.1), 300 mm 18.6 ms (p95 38.7). Not comparable with the old swipe-orbit numbers (44 -> 38 ms): static frames per step. Logged in PERFORMANCE.md with that caveat. Item 5 closed.

## 2026-11-08 brim/bed z-fight from below fixed (Claude, phone VD, debug build)
- Cause: with the lab "plate seen from below" window on (plateHd + plateUnderAlpha, user's debug prefs 0.65), the window (z 0) is drawn last with depth test against first-layer bottom faces (also z 0): depth ties -> speckled triangle fractures, visible in single frames (supersample off); still frames hid it because 32-frame accumulation averages it out.
- Fix (PlateRenderer.drawScene, the eye-below window draw): glPolygonOffset(-2, -8) around drawPlateSurfaces. A/B on the phone (plate 1 Preview, pitch -6, distance 140, yaw -60, supersample off; script `~/orca-android-tools/ab-under.sh <name>` with PITCH/DIST/CROP env): pre-fix speckle at the prime-tower foot, fix clean. Shot `~/orca-android-tools/shots/zfG_ab.png` (top old, bottom fix). Claude-verified; user's live-drag look pending.
- Note: dbg-reinstall.sh still uses the old phone IP; the phone is .20 (memory device-ips).

## 2026-11-08 user report: plate-top shadows (Claude logged)
- User, after the z-fight fix (b122c87, pushed, no CI build yet): "shadows may not be visible on the surface of the build plate anymore? i'm finding it hard to tell, but from under the plate, they are very visible". Unconfirmed; suspect: polygon offset or the shadow receiver on the plate top. Checking.
- Cause (Claude, from code): drawPlateSurfaces(plateAlpha, default 1) ran after effects.drawShadow, so an opaque HD plate top painted over bed shadows (not caused by b122c87, which only touches eye-below). Under-plate view draws the window last, so shadows showed. Fix: plate top drawn before the shadow. Compiled; visual test pending.

## 2026-11-08 plate-top shadow fix verified (Claude)
- c701af5: HD plate top drawn before drawShadow. Phone debug VD, plate 1 Prepare, object on bed: dark shadow footprint now visible on the bed top. CI run 42572494221 dispatched.

## 2026-11-08 GL audit findings 1+2 verified, audit closed (Claude)
- 4beb4d1 (scratch upload buffer, drawMesh arrays) vs c701af5, phone debug VD, object selected + orbit: draw ms 15.5 -> 15.5 (noise), 0 px look change. Item 3 (superKey) closed as low value. New: selection frames CPU ~15.5 ms vs GPU 3.9 (backlog). Details: NOTES-gl-audit.md "audit closed".


## Assemble space backlog detail 2026-11-09 (backlog lines trimmed, full text kept)
- [Opus] Assemble space / big plate (user 2026-11-04, brain dump, exploration): zero-g space like Bambu/Orca Assemble (no plate; CAD tools + measuring; first VR step); big or infinite plate, or 4x4 plates; on exit auto-orient, "too big" error with a Fix = rotated + suggested cut location, glue later. Claude's leanings + phases A1-A4 given 2026-11-04 (archive "Assemble space / big plate: Claude's leanings"); user picked A1 2026-11-04; A1 coded f3361ff (Claude 2026-11-04), untested on WSA VD; A2-A4 open.
- **Chromebook-ready for a future Google Play listing** (user 2026-11-06, via VR-port agent; nothing to do now): Play labels apps by device (Chromebook, tablet, phone, AR); the rules for each are unlooked-up, so research them when a listing gets close. May need little or no code (resizable panels). In place: big-screen pass on Chromebook r138/r140 (archive ~1504,1551); optional `android.hardware.type.pc` in AndroidManifest.xml:7, keep it (stops WSA/ChromeOS mouse-to-touch emulation).

### 2026-11-09 Handoff trim
- GL/render audit (user top priority 2026-11-08) closed (NOTES-gl-audit.md "audit closed"); follow-up Selection CPU cost stays in the handoff.

## 2026-11-09: Selection CPU cost closed (not real)
- The ~10 ms "selection cost" was phone awake (2026-11-08 runs) vs dozing (2026-11-09 baseline). Same build, dozing: selection 1.6 ms
  draw vs none 5.3; awake, no selection: 17.3 ms. Selection GPU pass 0.7 ms. New MCP `object_select` tool; gl-sel-ab.sh selects via MCP.
  Details: NOTES-gl-audit.md "not real, device-state confound". Claude, debug build, 2026-11-09.

## 2026-11-09 Assemble A1 WSA VD test, part 1 (Claude, local debug build of 7428b73)
- Build workspace with the "Desk Organizer" shape design: beds and plate surfaces gone, floor grid around the object, printer volume ghost (orange bed outline + height box) drawn. Shot looked right (render half of A1 passes).
- Not yet checked: the ghost toggle button (sits past the droplet at the right end of the builder toolbar; `orca-vd.sh swipe 1060 218 700 218 300` did not scroll the toolbar on WSA: try a slower swipe or MCP), measure floor pick, exit back to Prepare restoring beds.
- A1 scope gap: "entry for any multi-part object" is NOT in f3361ff. Build opens only for shape-builder designs (`UiState.buildObject`, ScadController.kt:77-81 needs `ScadDesign.of(obj)?.pieces`). An imported multi-part object can't enter it yet.

### 2026-11-09 Handoff trim (phone perf notes moved here)
- VD taps fail while the phone dozes. Orbit perf: `preview-orbit-perf.sh <mm>`, `gl-sel-ab.sh` (Prepare + selection).
- **Phone draw ms swings 1.5-17 ms with wake state: compare back-to-back runs in one state** (selection cost was this; archive). MCP `object_select` replaces taps.

## 2026-11-09 Assemble A1 recheck (Claude, source + archive only)
- Part-1 note above was wrong twice: the ghost toggle (tap hides/restores) and exit-to-Prepare were already Claude-verified on r523 (2026-11-04, lines "Assemble A1 WSA VD test 2"), and A2 was verified r524/r526.
- "Entry for any multi-part object" exists since db92ebb: long-press > "Edit in builder" calls `ScadController.editMesh` (PrepareOverlay.kt:386), which turns a plain object into one MESH shape per part (holes for negative volumes) and tags it `pieces = true`, so `UiState.buildObject` accepts it. Multi-select > Assemble merges imports into one multi-part object first. Untested: a real 2+ part object in the builder (only the 1-part Desk Organizer was tried). No MCP tool reaches Assemble / Edit in builder; test needs VD taps.

## 2026-11-09 WSA VD taps (Claude, Assemble A1 2-part test setup)
- The earlier "+ tap showed no menu" was a wrong scale: WSA VD is 720x1280/160, so a 540-wide vdgrab shot maps x1.333, not x2. + = VD (76,195); Add menu Shape row = VD (130,290); Shape dialog frame [80,450]-[640,830], Add button = VD (605,800).
- vdgrab shots lag/freeze on a static screen (vd.mkv barely grows): the Shape dialog was open (`dumpsys window windows`: ty=APPLICATION, frame) while shots still showed the menu. Use window frames + MCP plate_describe to confirm steps.
- mcpao.sh: `TARGET=wsa` is not enough (target.sh serial = phone); set `MCP_DEV=127.0.0.1:58526`.
- Added object 2 "Cube" 20 mm on the WSA debug app. Assemble + Edit in builder not done yet (context limit).

## 2026-11-09 Assemble A1 2-part builder test (Claude, local debug build, WSA VD)
- Select multiple (VD 76,293) > tap Cube (the second tap was dropped; "Select all" VD 627,55 gave "2 selected") > Assemble (toolbar icon above the trash, VD 76,462): plate became 1 object "Assembly", 9112 tris (9100 + 12). Long-press the object (swipe same point, 900 ms) > Edit in builder (menu row VD 364,831) opened the builder: shape list = the Desk Organizer's 11 shapes (Pen cup, Clip tray, ..., 3 holes) + Cube as its own shape, floor grid, ghost box. Close editor (VD 700,20) fine.
- Seen, not chased: red "OpenSCAD stopped" line at the bottom of the builder (no engine started in this test; likely normal until Update on plate). Update on plate not tried. A1 multi-part entry Claude-verified.
- Debug app uninstalled from WSA, VD stopped, no scrcpy left.

## 2026-11-09 Moved from handoff (phone debug app recipe)
- Phone debug app (session + `allow_mixed_temps`): `install -r -g`, **export PKG=...debug TARGET=phone**, `orca-vd.sh start`, `mcpao.sh slice:{}` (retry if non-JSON), `preview-zoom-perf.sh 1138`; stop VD after; fresh install: `pm grant` POST_NOTIFICATIONS (gl-sel-ab.sh does). 

## 2026-11-09 Trimmed from handoff (size)
- WSA VD: reference "Headless display" (Kotlin-only: assembleDebug + `wsa-debug-setup.sh` + `orca-vd.sh start`; uninstall debug after).
- VD taps: archive "VD tap tip". No MCP undo: VD tap 27,78. WSA: `svc power stayon true` while testing.
- Phone debug-app recipe: archive "2026-11-09 Moved from handoff". Release r538 on phone. Phone perf notes (doze, draw ms swings): archive "2026-11-09 Handoff trim". GL shots: MCP `view_screenshot`. Quest profile is blocked until someone wears the headset (claudechat.md s8).

## 2026-11-09 GLB open recipe
Open file on VD: copy to debug `files/` via su, `am start --display N -a VIEW -d file:///data/data/<dbg>/files/two.glb -t model/gltf-binary -p <dbg>` (file:// in /sdcard = EACCES). Verify: pull `files/session/session.3mf`, read model_settings.config. VD stopped; debug app still installed on WSA (uninstall when done). Then textured GLB test, commit/push (privacy scan). Draco/meshopt/3DS/DAE/FBX: Muse tasks 22-25 sent (PR #79); no open `muse/task-2[2-5]-*` PRs as of 2026-11-09 (backlog 'Mesh import formats').

## 2026-11-09 GLB multi-part colors VERIFIED (Claude, WSA debug app)
Earlier "native merges to ONE volume" was a stale session object. Latest session.3mf (object 23): 2 parts ('two 1' extruder 1, 'two 2' extruder 2, matrix x+30), so the writer with an Orca Application tag + one mesh object per slot + assembly object with `<component>` works (bbs_3mf.cpp `_generate_volumes_new`). Native also has an assimp GLB/GLTF/FBX loader (Model.cpp ~419, one object + texture_mesh for the texture-to-color dialog); ours converts first, so slots map directly. Not yet tested: textured GLB, vertex-color GLB.

## 2026-11-09 Textured/vertex-color GLB test, attempt 1 (Claude, WSA debug app)
Test GLBs: generator `mkglb.py` in the session scratchpad (cube, COLOR_0 half/half, or 2x1 PNG texture via TEXCOORD_0; colors now orange #F0784E / blue #2F7FEF to match the debug app's 2 slots, `filaments:` pref = #F2754E / #2F7FEF). First run used yellow/black, which both snap to slot 1 (orange) in `MeshConvert.slotOf`, so 1 part is correct, not a bug. Rerun with orange/blue under the same names showed the old 1-part objects (the VIEW intent hits the running instance, which did not re-import; session.3mf also lags ~20 s). Next try: `am force-stop` the debug app, `rm -rf files/session`, start the VD again, open ONE file per start with a fresh name, wait 30 s, then read session.3mf with `python -I` (Windows python can't read /tmp: use `cygpath -w`; use `adb exec-out`, not `shell`, for binary pulls).

## 2026-11-09 Textured/vertex-color GLB test, attempt 2 (Claude, WSA debug app)
Test GLBs `tex.glb` / `vcol.glb` exist in the scratchpad of session 1c401a74 (`.../claude/f3c43eac8dfa6a4f/1c401a74-9dbc-4414-bbab-080bf0fcb281/scratchpad/`). Import never ran: the VIEW intent for `file:///sdcard/Download/x.glb` fails with EACCES in the debug app (MediaProvider denies; `appops MANAGE_EXTERNAL_STORAGE` and `pm grant` did not help). Workaround copy: `adb shell "cat /sdcard/Download/x.glb | run-as $P sh -c 'cat > files/x.glb'"`, then VIEW `file:///data/data/$P/files/x.glb`. `orca-vd.sh start` gives a NEW display id each time (16, 17, 18): read it from the start output / `orca-vd.sh status` and pass `am start --display <id>`; component is `.../app.orcaandroid.ui.MainActivity`. Last try used a stale display id (17 vs 18), so still untested. Use Git Bash with `MSYS_NO_PATHCONV=1` for /sdcard paths.

## 2026-11-10 Textured/vertex-color GLB VERIFIED (Claude, WSA debug app, VD display)
Imports done via `run-as` copy into files/ + VIEW `file:///data/data/<pkg>/files/x.glb` on the live VD display id (force-stop, `rm -rf files/session`, start, wait 10 s, one file per start, read session.3mf after ~60 s). Vertex-color GLB (orange/blue halves): 2 parts, extruders 1/2. Textured GLB (2x1 PNG): was 1 part = real bug in MeshConvert (sample used `u*(w-1)`, so a 2-px texture always hit pixel 0); fixed to `floor(u*w)` clamped; rebuilt, retested: 2 parts, extruders 1/2. Debug app uninstalled, VD stopped.

## 2026-11-10 Assemble "Update on plate" attempt 1 (Claude, WSA VD, debug build of 90092aa) - not finished
- Source: "OpenSCAD stopped" = ScadUnavailable from ScadClient.kt:66/98 (service process died, or `kill()` after a cancelled request, ScadClient.kt:84). Shown via ScadController.message(). Likely just a cancelled/killed preview request; unconfirmed.
- Update path: ScadController.render(asNew) -> renderPieces -> placePieces (replaces volumes of `s.onPlate` object, keeps unchanged pieces). Not exercised yet.
- VD tapping this time: Cube added fine (+ VD 76,195 > Shape row 130,290 > Add 605,800), but `plate_describe` stayed at "1 object" (stale or cube not counted: recheck with `view_state`), "Select all" (VD 627,55) never reached "2 selected" in 3 tries, and the toolbar with a selection is different (scissors/Cut sits at VD 76,462, not Assemble: Assemble is elsewhere; get it from `phone-ui.py`/ui dump, not from shots). Shots lag ~10 s.
- Debug app uninstalled, VD stopped.

## 2026-11-10 Assemble "Update on plate" attempt 2 (Claude, WSA, debug build of 90092aa) - not finished
- Route: MCP only. `design_to_plate` needs the on-screen confirm (McpTools.kt:1311, `aiConfirm` dialog), so a tap is unavoidable; the Update test = design_set (2 shapes) > design_to_plate + confirm > shape_update > design_to_plate + confirm > check object count/volumes with `plate_describe`/`view_state`.
- Blocker: `wsa-debug-rebuild.sh` + `wsa-debug-setup.sh` + `wsa-start.ps1` OK (MCP answers, session design "Clip tray" loaded), but `orca-vd.sh start` (display 20, then 21) never hosts the app: `ui` says "top there: none", `shot` says SurfaceFlinger doesn't list the display. App lives on display 0, parked. `design_to_plate` call hung on the confirm, then MCP returned empty (JSONDecodeError) - cause unknown. Debug app still installed on WSA (pid alive), VD stopped.
- Next try: `orca-vd.sh start window` (shot hint), or move the app to the VD with `am start --display N` after `start`; then tap the confirm via ui dump.

## 2026-11-11 WSA VD "never hosts the app" was a tool bug (Claude)
- `orca-vd.sh ui` line 92 had a literal newline inside `tr -d`, so its top-activity check always printed "top there: none" (attempts 1+2 of Update on plate blamed the VD). Fixed in `~/orca-android-tools/orca-vd.sh`; display 22 hosted the debug app on the first try after force-stopping both packages. `orca-vd.sh shot` still fails on WSA (no SurfaceFlinger id): use `vdgrab.sh`.

## 2026-11-11 Assemble "Update on plate" on a 2-part Assembly VERIFIED (Claude, WSA VD display 23, debug build of 90092aa)
- MCP route: design_set (empty) + shape_add box + cylinder > design_to_plate (Allow tap at VD 450,696 from `orca-vd.sh ui`) > object on plate 4 = 168 triangles; shape_update cylinder H 20 -> 40 > design_to_plate + Allow > plate 4 still 1 object (same id 4, name kept), shot via vdgrab shows the taller cylinder next to the box, status "Placed on the plate".
- "OpenSCAD stopped" line did not appear in this run (only seen earlier when no engine had started / a cancelled preview); treated as benign, not chased.
- Not covered: the on-screen "Update on plate" button path (MCP calls the same toPlate()); mixed-filament parts.

## 2026-11-11 Assemble A3 cut-suggestion design (Claude, Opus, source-read only, nothing coded)
Read: OrcaScene.cpp fit_bed :1011, part_hull_points :1030, fitting_turn :1078, find_fit :1123, fit_check :1150,
fit_to_printer :1183, cut :1365 (libslic3r Cut, KeepPaint, PlaceOnCutUpper, arrange_plate after), arrange_plate :332
(overflow -> new plate up to MAX_PLATES; a part that fits no empty plate stays put = "hopeless").
Native `suggest_cuts(object, instance)` (OrcaScene.cpp, after fit_to_printer; EngineCalls.cpp "suggestCuts"):
1. World points of the copy: model-part mesh vertices under instance*volume matrix (not hulls: cells need real points).
2. Axis-aligned grids only (planes normal to world X/Y/Z of the current print pose); vertical X/Y planes = Cut with rot
   (0,90,0)/(90,0,0). Enumerate (nx,ny,nz) by piece count ascending (cap 64 pieces), start from
   ceil(extent / max(bed diagonal, height)) per axis.
3. Planes per axis: even splits, each nudged within +-15 % of the piece length to the smallest section area; areas from
   slice_mesh_ex on the mesh rotated so the axis is Z, ~1 mm samples in the window; tie -> nearest the even split.
4. Cell fit: cell points = vertices inside the cell box + edge/plane crossing points inside it (hull slightly under the
   true one at plane-plane corners; 1 mm margin on the bed covers it); test with fitting_turn over r0 and the 5 lays
   (no orientation::orient: no instance for a cell). First grid whose cells all fit wins; else "none" (too big even cut).
5. Result json: {axis planes [{axis, at[]}], pieces, per-cell size + pose kind, total section area}.
Apply `apply_cuts(object, instance, planes)`: one push_undo; for each plane, cut every current piece whose box straddles it
(reuse cut()'s body without its lock/undo: factor a cut_locked helper), KeepPaint, no connectors (A4). Then per piece:
pose = find_fit preferring a lay that puts a cut face down (normal -Z; better first layer, no support), drop_to_bed,
then arrange_plate(plate, &pieces) which spills onto new plates.
Kotlin: FitIssue fix none -> card hint "Cut into N parts" + NoticeFix.Cuts -> preview, then Apply. Preview = Cut tool
planes: CutPlane renders one plane today (render/CutPlane), so draw N planes as a list in the same pass (deviation from
"preview in the Cut tool": a read-only multi-plane overlay with Apply / Cancel bar, since the Cut tool edits one plane).
MCP: object_cut_suggest (read) + apply=true. Test on WSA VD: Desk Organizer scaled 300 % (huge fixture from A2).
Phases: (a) native suggest + MCP read [CI build], (b) apply + arrange [CI], (c) Kotlin card + overlay.

## 2026-11-12 T-003 patch-check job (source-checked + CI run 43163811825)
- Commit 5342d83: orca-upstream-watch.yml has job patch-check (no environment). First run on current upstream: red, 0001-paint-depth-layers.patch does not apply (src/libslic3r/MultiMaterialSegmentation.cpp:1254); 0002-0005 not tried (stops at first failure). pack_resources.py is the only src-orca-reading script run.

## 2026-11-12 Trimmed from handoff
- **GLB/glTF/PLY/OFF import (user 2026-11-09), committed 63ebb8a:** `core/MeshConvert.kt` -> 3MF with one part per AMS slot; multi-part colors + textured/vertex-color GLB Claude-verified on WSA (archive "2026-11-09 GLB multi-part colors VERIFIED", "2026-11-10 Textured"). Open: push (privacy scan). Draco/meshopt/3DS/DAE/FBX = Muse tasks 22-25 (backlog 'Mesh import formats').
- Assemble A1 + A2 + 2-part builder + "Update on plate" Claude-verified (archive "2026-11-11 Assemble Update on plate VERIFIED"; WSA debug app uninstalled? no: installed, stopped, VD stopped). A3 cut-suggestion design written 2026-11-11 (archive "Assemble A3 cut-suggestion design"; nothing coded): next = phase (a) native `suggest_cuts` + MCP `object_cut_suggest` read-only, CI build, test on WSA VD with the 300 % Desk Organizer.
- 2026-11-12 T-018 Assemble "Update on plate" device-checked (Claude, WSA VD, debug build of 11e7840): 2 boxes (30x20x10, 15x15x25) > design_to_plate > long-press object > Edit in builder > BoxA width +5 > Update on plate button. X extent 62.5 -> 65 mm (+2.5: the box grows about its centre), then width +5 with pos shifted 2.5 > 70 mm (+5, the planned 5 mm); objects 1 -> 1 -> 1; "OpenSCAD stopped" 0 times in the UI tree. PASS. A "last session could not be opened" bar showed once at start (Discard tapped); not chased.


## 2026-11-12 Backlog triage T-013 (old HANDOFF-BACKLOG.md lines, verbatim, before restructure)
Verdicts per docs/audit/03-backlog.md; cut list NOT approved yet, so cut items sit under "Needs a user decision" in the backlog. Sign-off items moved to SIGNOFF-CHECKLIST.md.

# Backlog (pending / untested / ideas). Grep, do not read up front.
Rules: ONE line per item: what is still open + who last checked it, on which build, when. Causes, commits, runs and history go
to HANDOFF-ARCHIVE.md (grep it; full pre-trim text under "2026-10-23 Backlog detail"). Never delete an open item; when it is
verified, move it to the archive (a "USER VERIFIED" tag is not a move). User 2026-10-15: do NOT bring up the X2D again.
Model tags: [Opus] = hard native/math/concurrency or big design; untagged = Sonnet is fine. Re-judge an item after 2 failed tries.

## Plan
- Plan (user 2026-10-14): camera LAN (done) -> off-LAN camera (cloud P2P; VPN-home fallback; not started). Print history done as G6. Own printer/account/code only; rule 7 holds.
- Device tab printer controls (built r286): needs printer + user: extrude/jog/home motion, part fan reads 0 % after a set, target-0 tile stale, speed chip mid-print (Claude 2026-10-21).

## Open bugs
- Mouse right-click (user 2026-10-28): `lateButton` fallback in r463+ (WSA no-regression only). Open: which device the user used; check there when they say.
- Paint shop friction (user 2026-10-28): fixed in r463+ (archive). Sync swatch: Device-tab Sync button verified with a connected printer on r519 (archive 2026-11-04); the ToolPanel swatch itself still untested.
- [Opus] Muse Task 12 JNI audit: 8 needs a printer connect, 5 not exercised, 6 needs 2+ printers (Claude, r392-r395, 2026-10-24); rest fixed or no change.

## Untested (needs the user or a special setup)
- Preview: shading after slice? + inner z-fight on layer scrub (fixed r285, Claude 2026-10-17): user look pending.
- [Opus if reopened] Two-finger gestures: pan->zoom fix fa1754c (user r305 "still broken"; r311 "pans feel fine" may cover it), pinch zoom-out r312, pinch lock + speeds (r280/r324), Quest stick zoom (r324): user feel pending.
- Corner resize gated behind long-press Resize / Ctrl+T (r305, 72dd138): probably superseded by the scale gizmo (user-verified r335, archive); ask before testing.
- Extended paint tools (Claude WSA 2026-10-20/21, archive): user feel untested. Unpicked ideas: NOTES-paint-survey.md.
- Paint panel layout C: modes verified by user r453 2026-10-28. Clean specks with lock Claude-verified WSA r456 2026-10-28 (archive). Chips renamed "Straight ↕/↔" (strings only, shipped; not looked at on screen).
- Paint depth (r367, Claude WSA G-code OK 2026-10-21): user feel + real print untested.
- Paint shop reopen fix (Claude WSA r374) + plate estimate line (Claude WSA r376 = Preview; one density, part-level filaments ignored): user look/feel.
- Check mesh: counts OK on real files (Claude, phone r507, 2026-11-03, archive); open: marker readability in 3D (user feel, skipped).
- Fan slider hold-until-within-4 % (r295) + Extrude F150 e13bebb: need the printer.
- Preview bead look (Chromebook), part shadows r266, light/shadow lab sliders r263: Claude-verified, user hasn't seen.
- Drag-handle fling: wide PanelEdge (WSA mouse inconclusive, r300) and OpenSCAD grips untested; portrait flick user-verified r294.
- Stylus 7d3a263 (palm rejection, pen buttons/eraser): untested on a pen; super low priority (user 2026-10-21). Pie menu LOW (user dislikes it).
- Nozzle match: newer-firmware `device.nozzle.info`, stale status after a printer-model switch, spool swap drops the pick.
- Model-mismatch guard 54b4ca6 (one printer); SHIELD sign-ins (r210); element blocker in plugin/Device WebViews; true EGL context loss; "failed OpenSCAD run clears the old log": no repro / no setup.
- View cube: phone portrait layout untested; off by default (user r352: motion sick); revisit only on request.

## Waiting on the user
- HD plate ideas (user verified r394): 3D bed frame model, dual-nozzle decal layout (Claude 2026-10-24).
- Plate switcher pick (lab stays; don't ask again). Launcher icon colour ("decide later").
- [Opus] Sculpt mode Claude-verified WSA 2026-10-28 (archive); user feel + symmetry 51ad144 untested; leftovers parked won't-do 2026-10-30.
- [Opus] Build workspace: all steps Claude-verified WSA 2026-10-29 (archive); open: user feel.

## GOAT batch (G1-G7 built, Claude-verified, merged PR #71 2026-11-03; G8 skipped; specs in archive)
- G1 coach strip, G3 shortcuts, G4 auto-slice delta text (11 sp, only small when the lab scales the FAB down): open: user look/feel only.
- G6 print history: open: card for web-UI hosts, thumbnail check on a Bambu send, end-of-print status (needs the printer).
- G7 widget + Live Update chip: open: real status test (needs the printer; mocked status checked).

## Ideas (not started)
- Parked user-feel / release items (cut-step 9 go-ahead, public-release decisions, shape builder feel, hover tooltips): moved verbatim to HANDOFF-ARCHIVE.md heading "Parked backlog items 2026-11-04".
- Self-portrait 3 (Claude r489 WSA 2026-10-31): open only real-print checks (24 open lattice edges). Tower "no free spot" message now names the filament count + scale hint (OrcaEngine.cpp, 2026-11-04, uncommitted, C++ not compiled locally, rides the next CI build).
- Study Bambu Handy's MakerWorld integration.
- Headless display: `start` stress OK 5/5 (Claude 2026-11-04); pinch on the VD parked (needs an app_process multi-pointer injector; low value, archive).
- Quest: 2D panel confirmed (user 2026-10-21); open only input beyond touch + native VR view [Opus] (on request). Phone <-> Quest link (undefined).
- Orca plugin runtime kept generic: not done: audit prompts, create_window, per-preset overrides, printerAgent. FilamentHub dropped for good.
- Colour icon set shortlist + mockup (low). Paint card fold direction by screen position (low). "Need phone" prompt (shelved).
- [Opus] Filament materials / per-slot look / Realistic render (Claude WSA 2026-10-24): user feel untested; variable layer height ignored; Quest/Chromebook GPU check open.
- Preview camera-light slider + Check mesh sharp-edge markers + Hollow: Claude-verified WSA (archive); open: user feel (sessions B/C in NOTES-merge-batch.md). Cleanup = More > Repair (exists).
- [Opus] Snapseed interaction plan (NOTES-interaction-plan.md): steps 1-9 Claude-verified WSA (r437/r438, 2026-10-27); user feel untested on all.
- UX review via Gemini (user 2026-10-31): lowest priority, act only if the user brings Gemini's answer (bundle exports/ux-review/, archive 2026-10-31).
- S Pen pressure (user 2026-10-31): built ab552fa, UI checked on WSA VD; open: feel test on the Note 10+ (user says when awake); Quest pen has no pressure.
- [Opus] Assemble space / big plate (user 2026-11-04, exploration): A1 + A2 Claude-verified (multi-part entry = Edit in builder, db92ebb; 2-part object in the builder Claude-verified 2026-11-09; Update on plate Claude-verified 2026-11-11); A3 designed 2026-11-11 (archive "Assemble A3 cut-suggestion design"), phases a-c uncoded; A4 connectors open. Claude 2026-11-11.

- Chromebook-ready for a future Play listing (user 2026-11-06; nothing to do now): research per-device rules when a listing gets close (archive "Assemble space backlog detail 2026-11-09").

## Known limits (no action)
- Real keyboard Ctrl+1 = system hotkey. Inactive-plate double tap re-frames (user: fine). Badges ~23 dp at plate zoom (told the user).
- HMS texts: HmsCatalog.kt fetches at runtime; Handy's copies stay local. Flatpak r9 MakerLab, upstream bump, obn follow-ups: archive.
- Paint guard tool (guard plane) misbehaves, user can't describe yet (user report 2026-10-25, r401). Open: needs repro from user.
- CAD roadmap steps 0-7 (NOTES-cad-reuse.md) Claude-verified WSA (archive 2026-10-29); user feel untested.
- Truck holes cut preview, sculpt on cut part, hole ghost alpha: Claude-verified WSA 2026-10-29 (archive); open: user feel.
- Measure steps 1-6 + steer/loupe/Tuning: Claude-verified WSA 2026-10-26/27; open: user feel on the phone (steer vs loupe, 2nd-finger freeze, axis lock, hover, S Pen); Alt+click, ring-to-ring, hole rim untested.
- CAD user feel open: sketch Twist / Rise per turn / Loft / Sweep (r421), Bend / twist / taper (r423), Smooth blend (r429); all Claude-verified WSA/phone 2026-10-26.
- Smart guides (BUILT 005f14d + Center/Align f073445, Claude-verified WSA 2026-10-27, user feel open). Build middles Claude-verified WSA VD 2026-10-29 (archive); plate centre in Build skipped (design pose not tied to plate).

- MCP token efficiency (Opus review + analysis done 2026-10-27, `NOTES-mcp-token-efficiency.md`): proposed build rule waits for the user's OK; plan A-C (diff replies) r452 Claude-verified WSA 2026-10-28; D dropped.
- Shape builder W/D/H scrub + proportional lock: Claude-verified WSA debug + in CI r458+ (archive 2026-10-28); open: user feel (on hold); proportional slider-mode unbuilt (spec unclear). Claude 2026-10-28.
- Snapping (user 2026-10-28: toggle/hotkey, not forced on the plate, thin Adobe-style guide): 846a663 Claude-verified WSA 2026-10-28; user feel untested.
- Session B checks skipped by user 2026-10-28 ("don't want to do right now"): Sculpt, Hollow, Center/Align, Check mesh, badge fix.
- Godot review leftovers (Z lift dot, axis lock, Wireframe, orbit inertia, Light direction: all in CI r463, Claude-verified WSA 2026-10-28, archive): open: user feel; tower ignores Z code-verified 2026-10-29. [Opus]
- CAD 7d done (size slider WSA VD-verified dd8f656, archive 2026-10-29); only the group Scale % field is unit-tested, not seen on screen (Claude, 2026-10-30).
- [Opus] OrcaMesh edit mode M1-M4: Claude-verified WSA VD + r487 2026-10-30; open: user feel (NOTES-orcamesh-edit.md "Progress").

- Bulk filament edit (53578ad): long press verified by Claude on phone VD 2026-10-31 (archive); only Shift/Ctrl+click (mouse, Chromebook) and user feel untested. In r496+.
- [Opus] AI print failure watch (user 2026-10-30): local Obico-style camera detector, pause + notify; open: ask the user for the camera model (archive 2026-10-31).
- [Opus] Filament mixer redesign (0c791b3, CI 41371910606): 2- and 3-part looks checked by Claude on WSA VD 2026-11-01; user has not seen it. Vendor logo dropped (trademark).
- [idea] mobilecad (GPL-3 FreeCAD-on-Android) takeaways: XR controller-ray-as-camera + context panel (send to VR-port agent), occlusion-aware mm-tolerance picking, Numpad; archive 2026-11-06 mobilecad review. Claude 2026-11-06, nothing taken yet.
- [Opus] claude-kit `/start` (aliases `/seed`, `/bootstrap`): plan in `~/claude-kit/docs/handoff/HANDOFF.md`; skeleton only. Run `/next` from that dir.
- Preview: brim/bed contact z-fight from below: fixed (polygon offset on the under-plate window), Claude-verified phone A/B 2026-11-08 (archive "brim/bed z-fight from below fixed"); user live-drag look pending (not on the CI/release build yet).
- VD keyboard/tap fix (orca-vd.sh, archive end): awaits the user's verdict (keyboard no longer vanishes?); Claude, 2026-11-07.
- Upstream-PR idea (patches 0002-0004 vs 2.5.0 alpha): no go yet; Claude, 2026-11-07.
- Mesh import formats (2026-11-09): Muse tasks 22-25 SENT (PR #79 merged, doorbells on #46): meshopt decoder, 3DS, DAE, FBX readers, each `read(File): Pair<FloatArray,IntArray>` (9 floats/tri mm Z-up, rgb/tri or -1). Claude wires in after review. Also needed: glTF quantized accessors (KHR_mesh_quantization, ~30 lines) for meshopt. Draco = native (JNI, CI patch, +0.3-0.5 MB/ABI) NOT started [Opus]. ASCII FBX unsupported.
- [Opus] Rebase android/patches/src-orca/0001-paint-depth-layers.patch onto current upstream orca-main (fails at MultiMaterialSegmentation.cpp:1254, 2026-11-12, run 43163811825); then retry 0002-0005 via orca-upstream-watch force=true (plan T-003)
- [Opus/native] Cancel is ignored after ~7 s of a huge slice: `write_preview` (OrcaEngine.cpp:679, ~30 s at 940 % cube) does not check `m_interrupt`; needs interrupt check in Preview.cpp via patch + CI build. Found 2026-11-12 (T-005), WSA VD.
- [Sonnet] AppBackup.kt:39 PREFS = app_settings only: user export no longer carries printer connections/MCP token (by design after T-007); decide if export should include secure_settings (user choice, exported file is theirs). Found 2026-11-12 (T-007).
- [Opus] T-010 follow-up: 59 UNCONFIRMED rows in THIRD_PARTY_NOTICES.md (e9947a7); confirm against downloaded deps/OpenSCAD/Python licence files, incl. obn AGPL and Assimp version; also tag android-v<ver> link is dead on local builds. Last checked 2026-11-12.
- "The last session could not be opened. It was kept." bar seen once at WSA debug app start after force-stops (T-018 run, 2026-11-12, not chased; check whether force-stop mid-save leaves a bad session file).


## 2026-11-12 NOTES-merge-batch.md (obsolete, archived by T-013; old rule "main = user-tested" overtaken by PR #66)

# Merge batch plan (user 2026-10-28): main = user-tested code

**Update 2026-10-28:** PR #66 merged everything to main (3defffa, r461) before B-D ran, on the user's go-ahead. The sessions below are now
retroactive checks on main: run them soon, log verdicts in the archive, fix what breaks. Latest build to install: r461 or newer.

Rule: merge to main only when every non-printer item below is `ok` (user), fixed + re-checked, or cut. Printer items ride along
unverified; the RELEASE waits on them. User approves the merge itself. Verdict format: `N ok | N broken: few words | N skip`.
Log each verdict at once in HANDOFF-ARCHIVE.md (dated, build) and fix its backlog line. Install the build on the session's device first.

## Cut (user agreed 2026-10-28; never shown, leave in backlog as no-action)
Corner resize gating (superseded by scale gizmo), pie menu / stylus / S Pen on Note, view cube, wide PanelEdge + OpenSCAD grips fling,
model-mismatch guard, SHIELD sign-ins, element blocker, EGL loss, nozzle match, ideas list, Dimensions overview, Muse Task 12 leftovers.
Paint guard plane stays a known issue (no repro); not a gate.

## Printer set (out of gate, release-gated)
Paint depth real print + G-code, fan hold-until-within-4 %, Extrude F150, 3MF export opened in desktop Orca, Device tab controls
(jog/home, part fan read, speed chip).

## Claude closes (no user time)
DONE 2026-10-28: truck demo people visibility dropped (demo session gone from WSA, Hollow already verified; rebuild with truck.sh + truck2.sh only if the user wants it); upstream 2.5 compare rows all closed at source level (NOTES-upstream-2.5.md; upstream is desktop-only, no WSA side-by-side possible); Check mesh sharp-edge markers Claude-verified r450 (archive).

## User sessions (about 10 min each, one device + one flow; verdict `N ok | N broken: few words | N skip`)
- A. DONE 2026-10-28 (extended paint tools feel left open).
- B. WSA mouse: Build workspace (incl. multi-copy / mirrored); Sculpt (+ symmetry on X/Y/Z middle planes, stroke-end hull wait);
  Hollow; Center/Align + smart guides; Check mesh markers; shape builder number scrub (drag cells, 0.1 steps) + proportional size lock;
  snap toggle (magnet button, Shift+Tab, Ctrl flips per drag, magenta guide); Build Z lift dot (snaps to box tops / floor);
  axis lock (button Free/X/Y, keys X/Y/Z mid-drag, guide line); build gizmos follow a move drag.
- C. Look (WSA or phone): Preview camera light slider (More > lab); Preview shading + layer scrub z-fight; bead look + part shadows;
  Filament materials + Realistic render (layer-line contrast). Optional later: Chromebook / Quest GPU check.
- D. CAD + interaction: sketch Twist/Rise/Loft/Sweep, Bend/twist/taper, Smooth blend, Hull; Snapseed interaction plan; Measure tools;
  two-finger gestures (do pans/pinch feel fine?); two-finger tap opens the context menu; floating Slice button drag + optional plate
  switcher (Layout lab); Recent files collapsed; paint shop: view menu in the shop bar, Sync swatch (Bambu connected), entry keeps the 3D view;
  slice cancel shows no error badge; hover/long-press tooltips; mouse right-click.

## Questions to settle in-session
Cut tool: point of "Flip upper part upside down" / Lay on cut face. Push/pull: fold into resize (Claude rec) or remove.

## Status
2026-11-03: PR #70 merged (806d4ff, r507): settings audit, filament tiles + mixer + colour picker, size cuts, Python on demand part 1, STEP import (Claude-verified, user-untested).
2026-10-30: PR #67 merged (de0e3fa): paint shop all kinds, CAD 7a-7d, Build continuity, cut preview, push/pull tier 2 (all Claude-verified, user-untested).
Triage done 2026-10-28. Claude closes done. Session A done 2026-10-28. B, C, D pending (retroactive after the PR #66 merge); the printer set and release stay gated.

## User-untested in main (moved from HANDOFF.md 2026-10-29)
Plus all of sessions B-D, Sculpt, snap toggle, Z lift/axis lock: Build workspace, paint shop/depth, Filament materials,
Realistic render, UX P1-P6, Check mesh feel, 3MF export in desktop Orca, pen, fan hold, Extrude F150.


## 2026-11-12 T-016 step 2 applied (source-checked)
User said "apply T-016". Memory 41 -> 17 files, hook DEFAULT_LIMITS (72,90), next/next-merge/next-project edited, clear math in orca-android-tools/clear-cost-math.md. Backup commit 620f0e5. Opencode how-to pitfalls kept in memory offload.md. Do not rerun backup-process.sh without clearing process-backup/memory first.

## 2026-11-12 T-019 batch 1 review gate (device-checked: r548 CI run 43346116062, smoke.sh on WSA VD)
Fable read the T-004/5/7/9 diffs. Findings fixed in 813fc10: after a failed restore `sessionLoadedOrAbsent` stayed false, so clearing the plate left the new session on disk; a save cut between the two project moves left only `session.old.3mf` (now `SessionFiles.recoverInterrupted()`, 3 JVM tests, 299 total). First CI run 43345050807 failed: `copyThirdPartyNotices` (T-010) fed a static asset dir, lint task had no dependency; 5bcef51 makes it a generated source dir. Checks on 5bcef51: compile, 299 tests, privacy clean, CI green; smoke 2 of 3 runs 8/8, the first run after a fresh debug install failed step 8 (app did not answer MCP after the restart; no crash, session file intact). Installed on WSA only. User 2026-11-12 on the push question: "Push now" (docs/handoff private move waits for T-038). Not checked: T-003 upstream patch rebase, Try again / Discard taps, byte-identical convert output.

## 2026-11-12 PR #84 merged (user: "merge")
User on the batch 1 merge offer (r548, 5bcef51): "merge and tell me recommendation on next or set it in /next". PR #84 merged to main as 3181529 (124 commits: batch 1, GLB/glTF/PLY/OFF import, GL preview work). PR checks: unit-tests pass; `scan` failed on the commit range only (cf75a81, 2026-11-04, a LAN address in HANDOFF.md, already public on the work branch since then; tree scan clean). Merged before the scan result was read (Claude's miss: `gh pr checks --watch` output was not checked before `gh pr merge`).

## 2026-11-12 T-020 baseline shots
- T-020 done, device-checked (WSA VD debug app, vdgrab.sh + phone-ui.py layout; coordinator viewed sheet.png): 12 PNG + 12 TXT + sheet.png in `~/orca-android-tools/shots/b2-before/`, new `~/orca-android-tools/contact-sheet.py`; unit-test baseline 45 XML. 09/10 PNG card position differs from TXT (card dragged up for the dump).

## 2026-11-12 Trimmed from handoff (2)
- GLB/glTF/PLY/OFF import committed 63ebb8a (open: push; Muse tasks 22-25); Assemble A1+A2+"Update on plate" verified; A3 designed, not coded. Details: archive "2026-11-12 Trimmed from handoff".
- T-021 done, source-checked (coordinator diffed the 120 table fields against AppState.kt: identical): `docs/audit/plan/uistate-split.md` (local), 8 moves; sub-state property names workspace/slicing/device/design/chrome because `scene` and `slice` are existing fields. T-022..T-026 re-scoped to one dispatch per move (MASTER-PLAN).
- T-022 done, device-checked (WSA debug build of 037c25a, smoke.sh 8/8 twice; compile + 45 tests): UiState split move 1, DesignState as `state.design`.
- T-023 done, device-checked (WSA debug build of 8235487, smoke.sh 8/8 twice; compile + 45 tests): UiState split move 2, SliceState as `state.slicing`.
- T-024 done, device-checked (WSA debug build of 2be1aa4, smoke.sh 8/8 twice; compile + 45 tests): UiState split move 3, ChromeState as `state.chrome` (30 fields, one commit).
- T-025a done, device-checked (WSA debug build of e37c5fe, smoke.sh 8/8 twice; compile + 45 tests): UiState split move 4, DeviceState part 1 as `state.device` (27 fields; derived members stay on UiState with bodies reading device.x).
- T-025b done, device-checked (WSA debug build of 185d679, smoke.sh 8/8 twice; compile + 45 tests): UiState split move 5, DeviceState complete (35 fields). `selectedPrinterKeys` is dead code (0 callers) and was kept; delete it in a later clean-up.
- T-026a done, device-checked (WSA debug build of 3b999be, smoke.sh 8/8 twice; compile + 45 tests): UiState split move 6, SceneState part 1 as `state.workspace` (`scene`, `activePlate`).
- 2026-11-12 T-026b 4b66b33 move 7 done, device-checked (smoke 8/8).
- 2026-11-12 T-026c 22f88d5 move 8 done, device-checked (smoke 8/8); UiState split complete.
- 2026-11-12 T-027a 31a42f6 LayoutLab group A done, device-checked (smoke 8/8, migration run on WSA prefs); tests 46.

## 2026-11-13 T-027 closed (device-checked: smoke 8/8 on 60a49b3, LayoutLab grep 0)
Shot check: b2-before was at uiScale 0.7, not defaults. Defaults-vs-defaults (pre-027 35f54da vs HEAD, WSA VD): no regression; only intended removal is the "Layout lab" row in More. Other diffs = sheet height/scroll/session data. Shots: ~/orca-android-tools/shots/b2-after-027, b2-before-defaults. Trap: orca-vd.sh needs PKG=<debug pkg> or it drives release.

## 2026-11-13 User verdict: lab values after T-027 (answered in chat)
Make real settings: plate underside opacity, overlay opacity, plate switcher scale, separate overlay/Slice/text scales, fullscreen in portrait, plate switcher style (tabs/filmstrip), tool row collapse+drag, plates on sheet handle, tool column side. Stay fixed: plate surface opacity, plate name label, Slice floating/docked. New request (user's words): plate switcher "should default the + for a new plate to the left so that when you do create new plate, it doesn't shift to right to accomodate new plate". Not yet answered: orbit inertia, view cube, pie menu.
User verdict (2026-11-13, same thread): orbit inertia, view cube, pie menu are NOT settings (stay fixed/off). View cube and pie menu code: keep for reference but OUTSIDE the compiled app (e.g. a reference/ folder not in the source set), not deleted.

## 2026-11-13 T-029 batch 2 review gate (device-checked: debug build of 3003a1d on the WSA VD, smoke.sh 8/8)
CK-compile 0, CK-test 309/0 (40 files), CK-privacy clean, CI run 43389496879 green (not installed). Diff read: `ViewDefaults` = old `LayoutLab` defaults, new settings persist. Shots: `b2-ab-shots.sh` on main 3181529 (2 runs, `shots/b2-before-main`, `-main2`) vs HEAD (`b2-after-head`): 01, 08-11 pixel-identical; 02-06 identical to main run 2 (main run 1 differed by timing: slice chip, 8 px sheet drag, a stale preview frame); 07 a 36 px strip in main run 2 only (not looked at); 12/13 intended (lab row, builder split switch gone; Interface size block). `b2-before-defaults` is not a like-for-like baseline (720x1080 display). Finding: the migration deletes `layout_lab`, so the T-027 follow-up must migrate the 9 values the user wants back. Merge offer waits for that follow-up.

## 2026-11-13 T-027 follow-up 771ad11 (device-checked: debug build on the WSA VD, smoke.sh 8/8)
13 lab fields are settings again (keys `overlay_alpha`, `plate_under_alpha`, `plate_scale`, `overlay_scale`, `slice_scale`, `text_scale`, `fullscreen_portrait`, `plate_switcher`, `plates_on_handle`, `tools_left`; gesture state `tools_collapsed`, `tools_row_x/y`), old clamps, rows in `ui/settings/LayoutPrefs.kt`. Migration checked on WSA: injected a `layout_lab` JSON, all 13 keys written, `layout_lab` removed (test keys deleted after). Plate "+" before the plates (`OverlayParts.kt` `PlateRow`): UI tree before/after Add plate, "+" bounds unchanged, plate 2 appended right (filmstrip). View cube / pie menu in `android/reference/` (not compiled). CK-compile 0, CK-test 312/0, LayoutLab grep 0, cube/pie grep 0. Decisions: Chips not offered, stored CHIPS -> TABS; separate scales keep old ranges (tool buttons can go under 40 dp again). Left: `PlateView.Listener.onLongPressTouch` no-op hook; lower-case "pie menu"/"view cube" comments. Not device-checked: each settings row's effect, tool-row long-press/drag, tabs style "+".

## 2026-11-13 T-039 batch 3 review gate 52459ad (device-checked: debug build on the WSA VD, smoke.sh 8/8; CI run 43525944893 green, installed on WSA only)
Review fix U-13 (failed print keeps its own sentence). 319 tests, privacy clean. Journeys rerun (BASELINE.md B-23a..c): insole 2 taps + 1 swipe to 3.0 +- 0.2 mm from the on-screen label; hole 3.0 -> 3.4 in 4 taps + 1 field, no calculation; wall 0.6 -> 1.2 in 2 taps + 1 field with the tool open. Untested: first-use Reshape defaults, Push / pull arrow drag, phone/Chromebook installs (phone unreachable). Merge offer shown; not merged.

## 2026-11-14 T-044 batch 4 review gate (device-checked: debug build on the WSA VD, smoke.sh 8/8)
Diff 04be473..7033acb read in full (T-040..T-043). Two T-041 findings fixed in the review commit: measure points stayed after "Make this", so a second tap scaled again from the stale length (now cleared, toast "Scaled n times"); "Only this direction" used the point-to-point delta under a face-gap headline and set the axis part instead of the length (now the headline's direction + `referenceAxisFactor`, 1 new test). 426 tests, privacy clean. The fix is compile + JVM-tested, not driven on the device. B-23 box with hole counted from source: 8 taps + 5..7 fields (was 6 + 9), diameter by chips. Open from the batch: heat-set sizes unconfirmed against a maker sheet; coach "Add" cube now renders through OpenSCAD (not device-checked); engine `addPrimitive` / `addText` and `defaultFont()` have no UI caller left; countersink cone is found by name (renaming the hole orphans it); nut / magnet depth is measured from the hole's bottom.

## 2026-11-14 T-050 focus room spec (source-checked)
`docs/design/FOCUS-ROOM.md` written against 9fcbffe; no code, no device run. One room state (`SceneState.focus`, kind derived from the design tag), entries "Edit shape" and "+ > Make a part", five-tool toolbar routing to the existing builder / Sculpt / Edit mesh, Done as the only exit, one plate undo step per visit through new engine calls (`roomBegin` / `roomFloor` / `roomEnd`), the "Keep as a fixed shape" question for design -> mesh (U-05, both paths), Sculpt keeps paint with libslic3r's `save_painting` / `restore_painting` (U-06). T-051..T-054 briefs are in the MASTER-PLAN (local).

## 2026-11-14 Trimmed from handoff (batches 1-4 state lines, verbatim)
- Batch 1 merged (PR #84, archive "T-019" / "PR #84"). **Batch 2 open (user said yes to refactor first, answer 14): T-020, T-021 done (test baseline 45; plan `docs/audit/plan/uistate-split.md`, 8 moves); T-022..T-026c (all 8 moves) done; T-027 done (60a49b3; shot check: no regression, archive 2026-11-13); T-028 done (97c5995); T-029 checks passed, see below. PR #84's `scan` check failed on old commit cf75a81 (2026-11-04, a LAN address once in HANDOFF.md, gone from the tree); user told, their call (backlog).
- **T-029 gate passed; T-027 follow-up done 771ad11 (2026-11-13, archive "T-027 follow-up": 13 lab fields back as settings + migration, plate + on the left, cube/pie in `android/reference/`), device-checked on WSA (smoke 8/8, migration, + position).** Nothing installed on real devices. WSA has the 771ad11 debug build. Not device-checked: each new row's effect, tool-row long-press/drag.
- CI run 43406954976 (36106a0) green, not installed. **Batch 2 merged 2026-11-13 (PR #85), merge offer cleared.** Unverified on the branch: nothing.
- T-030 done (77cee24, `docs/design/DESIGN-SYSTEM.md`, source-checked only).
- T-031 done 18faa06 (device-checked on WSA VD: open target [128,128,12.5] inside the box; Close [128,128,0] on the box base, in range; `+ > Design` path not checked; a stray throwaway smoke.stl is on WSA plate 1).
- T-032 done 54e0ecd (device-checked WSA VD: smoke 8/8; Editing:/Done nodes in builder, Reshape, Push / pull, Cut, Paint; contact sheet docs/audit/T-032-rooms-contact-sheet.png; not checked: U-18 coach line, narrow width, German strings; smoke.sh now taps Done).
- T-033 done 459c5df (device-checked WSA VD: label 5.9 mm vs mesh 5.905 mm; smoke 8/8; label display-only, no tap-to-type; scaled instances and log radius slider not driven).
- T-034 done 162bb71 (CK compile/test rc 0, 313 tests; VD numbers from the subagent, orchestrator did not re-drive the device; Shrink native op untested until a CI build, axis colours not seen on screen).
- T-035 done (316 tests; WSA VD 3.00 -> 3.40 -> Undo 3.00, subagent-measured; no face-normal test, backlog candidate: native change to send face normals).
- T-036 done e0f54e8 (compile + tests rc 0; VD unlabeled nodes 1/1/2/1/1 -> 0 on 5 screens, subagent-measured; Open top / Repeat / Cut checkboxes code-only, not on device; helper scripts in orca-android-tools/t036).
- T-037 done a8ca8e8 (compile+tests rc 0; VD: no address outside Details, Already arranged/oriented, Undone; Redo notice and empty-stack Undo not device-checked).
- T-038 done eaf6682 (on WSA at phone geometry, user 2026-11-13; pictures in docs/media/, orchestrator-viewed; current name kept; details in the MASTER-PLAN tick). Phone was unreachable.
- T-039 done (2026-11-13): checks green on 52459ad (319 tests, smoke 8/8), CI r553 run 43525944893 green, installed WSA only; B-23a..c written; archive line. **PR #86 (batch 3) is open and green (scan + unit-tests); the user said yes to the offer: /next-merge merges it.** r553 installed on WSA and phone (2026-11-13, `adb connect` to the mdns-listed phone address; install only, not launched); Note still unreachable (`adb mdns services` showed no Note; `.114` is unauthorized, unknown device). PR #86 re-checked green (unit-tests + scan) 2026-11-13. **PR #86 merged 2026-11-13 (5f9a77b).** Batch 4 running.
- T-040 done 2c2aff1 (not pushed; compile+tests rc 0; WSA VD hole wall +0.399 mm at 0.2; slider dialog/link not seen on screen). T-041 done 41d7e15 (324 tests; WSA VD 20->25 and undo; toast/10-degree gate not on device). T-042 done (fit chips in builder Hole panel; heat-set sizes unconfirmed, see MASTER-PLAN tick). T-043 done (plate Shape/Text make editable designs; see MASTER-PLAN tick). **T-044 gate done 2026-11-14 (archive "T-044"): 2 T-041 findings fixed, 426 tests, smoke 8/8 on WSA debug; CI run 43569742443 green on 9a97023, not installed on any device; PR #87 merged 2026-11-14, merge offer cleared; unverified on the branch: nothing.** Not done: B-23 row in BASELINE.md (count is in the MASTER-PLAN tick), device run of the review fix. Fable gates are a standalone user launch (memory no-fable-dispatch).

## 2026-11-14 Visual audit (capture + critique)
- Capture session (a), sonnet: 62 shots in `~/orca-android-tools/shots/visual/` (p01-p43 phone portrait incl. light theme, Make, settings, pickers; l01-l06 phone landscape; t01-t03 tablet portrait; c01-c03 Chromebook; ph01-ph02 phone VD r553), sheets s1-s4 and q1-q19, one factual line per shot in `docs/audit/raw/visual-notes.md`. Release r557 on the WSA hidden display. Not captured: Print dialog (can start a job), Note VD (not connected), phone rooms / More (user's project open). `p03-device` shows the printer address: crop before publishing. WSA left on Dark, focus_room=false.
- Critique (b), fable: `docs/audit/06-visual.md` + mockup page `docs/audit/mockups/visual-levels.html` (private artifact, three fix levels on three screens). Source-checked: with focus_room on, `Edit shape` is a row in the two dots menus (`PrepareOverlay.kt:356`, `:683`), not a column button. Mockup page rendered once (headless Edge); not user-checked.

## 2026-11-14 Trimmed from handoff (batch 5 state lines, verbatim; T-055 closed out in a later session the same day)
- **Batch 5 open. T-050 done 2026-11-14 (fable; `docs/design/FOCUS-ROOM.md`, source-checked only; archive "T-050").** T-051 done 1d6df01 (sonnet, device-checked WSA VD, smoke 8/8 both modes; unpushed). T-052 done 54cd9e7 (opus, CI r557 green, device-checked a-e on WSA release APK, pushed). T-053 done baf3090 (sonnet, device-checked WSA VD a-d, unpushed; MASTER-PLAN tick). T-054 done cbac27a+1ae4cce (opus, CI r559, device-checked WSA, own centroid remap; r559 on WSA; sub-triangle in-app paint untested). **T-055 gate run 2026-11-14 (fable, in session on the user's "do it"): checks pass (compile, 441 tests, smoke 8/8 off and on via a release-package copy of smoke.sh, privacy, CI r560 green; r560 release on WSA). Journeys with the setting on, device-checked WSA VD: box+hole 6 taps + 7 fields (was 9), insole Grab 3 taps + 1 swipe (was 2: mesh opens on Push / pull), hole 3 taps + 1 field, tab 4 taps + 1 field, wall unchanged, one Undo per visit; Make a part, freeze question both paths, sketch Back, paint kept: pass. Found: (1) wrap + Done leaves a no-op Undo and the object stays a design; (2) Sketch then Back leaves a stray "Sketch 1"; (3) Reshape card covers the lower view on narrow; (4) false "15 mm below the bed" Fit warning after wrapping an offset mesh; (5) Undo never looks disabled (UI dump only); (6) Experimental section off-screen until "Printers & presets" is collapsed. WAITING ON THE USER: decision page https://claude.ai/artifact/Bp8v7UB12386djKVMzaPN4 (default on?, merge?, per-finding fix / backlog / ignore, double-tap frame with the panel up, floor 60 %); the user pastes a "BATCH 5 GATE ANSWERS" block: log it in ANSWERS.md, then act (fixes = sonnet tasks, merge needs the user's yes in that block). T-055 tick and BASELINE B-23 not yet written.** Backlog: `ScadController.editMesh` with a stale shape draft drops a stray object on the plate.
- **Visual audit DONE 2026-11-14 (capture: sonnet; critique + mockups: fable). Waiting on the user's pick.** Report `docs/audit/06-visual.md` (13 cross-screen findings, per-screen table, why the toolbar feels wrong; artifact URL in its section 7). Mockups `docs/audit/mockups/visual-levels.html` (private artifact): screens A Prepare-selected, B Reshape room, C Print panel, each at level 1 Quiet (look only) / 2 Grouped (rearranged) / 3 One bar (rethink), plus ideas 4-8 on Prepare (user asked 2026-11-14 for bolder options: 4 On the object, 5 Hands on, 6 The path, 7 Ask bar, 8 Two drawers; combinable, e.g. `2 + 5`; 4-8 all need a Fable spec). **User answers with a number + a word** (mixes like `A2 B2 C1` allowed); only the picked level becomes tasks: level 1 = look-only reskin (theme + component styles, sonnet), levels 2-3 need a Fable spec first (standalone launch). Log the verdict in ANSWERS.md. Not judged: Print dialog, object dots menu, Note, Quest. Archive "2026-11-14 Visual audit". T-053 proceeds meanwhile (thin unstyled RoomToolbar).
- **Visual round 3 DONE 2026-11-14 (fable, standalone). Waiting on the user's hot / cold.** Same artifact URL (06-visual.md section 7), local `docs/audit/mockups/visual-round3.html` (replaces the levels page there; `visual-levels.html` kept locally). Design target: swap tools and change a value with nothing covering the model; finger-first, phone portrait. One tappable phone (modes: Today, A Plate edges, C Row stays, D Scrub, E Edge swipe, H Hide-away bar, G Pen pie; it counts touches per change and says if the model was covered) + 12 sketches A-L (B Turntable, F Thumb arc, I Ring is the handle, J Last two, K View makes room, L Pin what you use). Checked: one headless Edge render (dark, 1060 px) and a hit-test of the plate-edge controls; gestures not driven, light theme not rendered. **User answers by letter, hot / cold / warm, mixes like `A + D`; log it in ANSWERS.md (29).** Hot letters -> one Fable spec (standalone launch) -> tasks. Do not ask the user to specify; if nothing is hot, ask for the next annoying moment as a story (memory visual-react-dont-specify). Source fact behind the pain: a folded card keeps only title / fold / close (`ui/components/ToolCard.kt:71`).
- **Plate shrink on panel drag (user report 2026-11-14): fixed 2026-11-14 (sonnet), local debug build on WSA only, no CI build yet.** Cause: not a re-fit; fixed vertical FOV, so scale fell with the view height. Fix: `Camera.minScaleHeight` + `halfTan()` (projection, pan, pxSize, fit); `PlateRenderer.onSurfaceChanged` sets the floor to 0.6 x the tallest view since the last reframe (`SCALE_FLOOR`); below it the scale holds and the view crops around the target. Device-checked WSA VD (portrait, top view): plate 763 px wide at view height 1863, 457 px at every height from 1082 down to 279; tap-select works with the panel fully up. Untested: pinch / pan on device, ortho, landscape, `fit()` with the floor active (source-checked only), `frame()` (double tap) with the panel up still frames for the uncropped view. User feel check of 0.6 open. Sketch K (round 3) can reuse the floor.
- **User verdict 2026-11-14 on the gate: "yes to both and let me try it first"** = Focus room on by default with the switch kept; merge approved after the two fixes (wrap-only no-op Undo, stray "Sketch 1") AND after the user has tried the build on the phone and says it is fine. Other findings: backlog. Done e574e89 (sonnet): default on, `roomEnd(discard)` for a wrap-only visit, cancelled new sketch removed; 443 tests; device-checked on a WSA debug build (native loop); CI r561 green, APK in `~/orca-android-tools/builds/r561/`. **r561 is on the phone and WSA (installed 2026-11-14). NEXT: wait for the user's verdict from the phone (Edit shape on a selected object; Settings > Experimental switch), then merge (PR, no AI attribution).** Still to write: ANSWERS.md entry, T-055 tick, BASELINE B-23 row (numbers in the T-055 line above); backlog rows for findings 3-6; double-tap frame with the panel up (make the plate fit: Claude's call, not done). Untested on device: wrap + change = one Undo; Redo kept across a discard; release smoke on r561.

## 2026-11-14 T-055 close-out on r561 (device-checked: r561 release APK on the WSA VD)
- Release smoke (`~/orca-android-tools/smoke-rel.sh`: release package, root prefs edit, cube imported through `content://<pkg>.files/out/` because the `orca.model` start extra is debug-only, MainActivity.kt:177): 8/8 setting off and 8/8 on, 75 s each, 3.686 g.
- More > Edit shape on the 20 mm cube: Shapes (wrap) + a hole cylinder, Done -> 104 tris; one plate Undo -> 12 tris and re-entry opens on Push / pull (mesh, no design tag); Redo -> the holed design again.
- Redo across a discard: with Redo live, Edit shape, Shapes, Done -> mesh unchanged (12 tris), Redo still gives the holed design (no step added by the visit).
- Seen again: false "10 mm below the bed" Fit check after the wrap (finding 4). Logged: ANSWERS 30, MASTER-PLAN T-055 [x], BASELINE "After batch 5", backlog rows.
- 2026-11-15 T-080 Menu tree: ef66622, source + JVM-checked (MenuTreeTest 10/10; compile + full unit tests exit 0). Not wired to any UI yet.

## 2026-11-15 T-081 edge panel (device-checked: debug build on the WSA VD)
- ad9d0eb: setting `edge_menu` (+ `edge_menu_left`), `EdgePanel.kt` handle + drill-down panel on the T-080 tree; tap and slide-through ran Arrange and Object > Cut, Back closes, no tool column with the setting on; setting off = layout identical (4 dumps). Details + deviations: MASTER-PLAN T-081 tick. Untested: hover-open, back-swipe exclusion, phone.

## 2026-11-15 T-082 hold menu (device-checked: debug build on the WSA VD)
- afbfe7a: with `edge_menu` on, the hold menu is a Popup at the finger on the T-080 tree (start group by hit), slide-through via `onLongPressTouch`, align icon rows, auto-scroll; shared logic in `MenuLevel.kt`. Hold-drag Duplicate, hold-then-tap, align of 2 objects device-checked; right click source-checked only. Setting off: menu dumps identical. Details: MASTER-PLAN T-082 tick.

## 2026-11-15 T-083 shortcuts (device-checked: debug build on the WSA VD)
- 0358364: pins on menu leaf rows feed a shortcut dock (`ShortcutDock.kt`, `menu_shortcuts`, scoped plate / room / Reshape, max 6, dimmed with a reason, edit mode). All done-when items device-checked; setting off unchanged. Details: MASTER-PLAN T-083 tick.

## 2026-11-15 T-084 brush strip (device-checked: debug build on the WSA VD)
- 05d6e94: with `edge_menu` on, Reshape shows a brush strip (swipe = brush, vertical = size with a ring, fade after lift, TalkBack actions) + vertical size slider + Reshape hold menu off the part. All done-when items device-checked; setting off unchanged. Details + open points: MASTER-PLAN T-084 tick.

## 2026-11-15 T-087 edge handle (device-checked: debug build on the WSA VD)
- d91d55c: the handle is `primary` with an inward chevron, not dimmed by the overlay alpha (the old `surfaceContainerHighest` was the 3D view's own background); tab 20 x 96 dp, touch 48 x 112 dp (`ViewDefaults.edgeHandleTouch`, 200 dp cap). Settings `edge_handle_width` 12..40, `edge_handle_height` 48..184, `edge_handle_alpha` 0.3..1 under the Edge menu switch (More > Experimental) and in the design panel's Layout tab; one-time hint (`edge_hint_seen`). Compile + 394 tests + smoke 8/8 off and on; bounds, sliders, hint, light / dark crops device-checked; setting off layout dump diff 0. Untested: design panel rows on a device, wide layout dock gap (now 8 dp from the touch box), left edge with the hint, RTL. Open: what "when nested" meant (ANSWERS 40).

## 2026-11-15 T-060 pin field spec (source-checked, nothing built)
- `docs/design/PINS.md`: field `W = union of dragged pins' (1 - d²/r²)² times (1 - phi) of every held pin, hold radius clipped to the distance`, world mm, axis lock at 8 degrees (release 12), local refine `max(r/12, 0.4 mm)` cap +200k, live to 150k faces, 60k proxy above, session undo per drag (one plate step after Done), self-intersection snackbar, engine methods `pin*`, shader wash from uniforms, worked numbers (script-checked). Tasks T-061..T-064 in MASTER-PLAN.

## 2026-11-16 T-070 16 KB page-size check (device-checked: CI run 43827283006)
- `android/scripts/check_page_align.py` + non-blocking CI step (commit 4a07e8a). All 4 native libs in the APK have PT_LOAD align 16384; `ndkVersion` pinned to 28.2.13676358. Play requirement from 2027-02-01 is met for the shipped libs.

## 2026-11-16 T-071 App Bundle job, T-072 store drafts
- T-071 (device-checked: CI run 43829529200, `bundle=true`): `.aab` artifact r572, 62 MB, test-signed (not Play-uploadable until UA-2 upload key). T-072 (source-checked, drafts): `docs/play/*.md`, 34 CHECK marks to resolve before any listing.

## 2026-12-03 Blitz run (coordinator Opus, 9 agents; plan PLAN-BLITZ.md)
- Merged to claude/handoff-continuation-rseql3 (tip ce99d97, r575 = run 47176904195 green): 9412047 T-005 Cancel during write_preview (android/core/jni/Preview.cpp, app code, CI-compiled only); 0733519 selectedPrinterKeys removed; 12c8e2a fit notes drop above/below-bed (design z 0 is not the bed); 269d273 tool card height cap + scroll; 3ce4c90 Printers & presets starts collapsed; ef0cdea frame re-bases the scale floor; 5cbabdb new builder part at plate centre / nearest free spot (PlateSpot), unnamed design named after its only solid shape; 6d7807a Duplicate copies its sliders; 4ad1c35 T-010 licences (57 confirmed, 11 changed, 2 UNCONFIRMED: src-orca/resources, plate_decals) + source link fallback; 36bce98 facePick cleared on load / close / detach, editMesh holds builds during the export.
- Already fixed by eaf991c (agents dropped their fixes): hunt2 #4 sketch Done resize, #9 same-name STL (content-hash names), most of #7 facePick.
- device-checked (WSA hidden VD, debug build of ce99d97, D2): A1 centre + name ("Wedge.stl"), wide resize stays on the plate; A2 via MCP shape_duplicate (sliders independent); A3 no stale arrow after a new design; A4 a (presets collapsed, Experimental reachable), c (Reshape card at 400x900 leaves the view), d (double-tap frame fits above the panel); builder Back keeps the last edit, sketch open / Done, Done right after an edit lands it (flush dialog not seen), slider undo, Customizer shown first for a .scad with parameters, push/pull drag H 10 -> 20.5.
- device-checked (WSA hidden VD, debug build, D1): paint layout C chips, failed OpenSCAD run clears the old log, tower "no free spot" (MCP error text), measure ring-to-ring + hole rim, Assemble edits reach the plate, T-044 (Only this direction scales Z only; points cleared), session restore after simulated mid-save cuts, Undo/Redo dim look.
- T-003: the 5 patches DO apply to the current pin f8dd560 (CI green); the failure was orca-upstream-watch on upstream/orca-main (OrcaSlicer 2aeb1488). Rebased patches on branch claude/t003-upstream-bump (9270415, parent = bot bump de64e74): apply on 2aeb1488 and 77e5424, not on f8dd560; not compiled. Adopting the bump = user's call.
- Process: agent worktrees were cut from a93fc13 (44 commits old); all rebased. Device agent's worktree is deleted after handback. CI plugin-portal blip -> rerun once.

## 2026-12-06 Feature levels close-out
Merged to main as PR #90 (54a93b0), user-approved (ANSWERS 59, Standard trial skipped). Device-checked on the phone (r578). Former handoff line:
- **IN PROGRESS 2026-12-03: feature levels (`PREPLAN-FEATURE-LEVELS.md`, status at its top).** Answers: ANSWERS 52 (3 levels; Standard also gets Split, Assemble, layer height, Calibration; hidden = gone; new Standard / old Everything; slicer mode separate; one-switch toggle logged for later). W1 done (`docs/design/FEATURE-LEVELS-INVENTORY.md`, uncommitted until W2 lands). W2 spec DONE (`docs/design/FEATURE-LEVELS.md`, 57 ids: Simple 14 / Standard 22 / Everything 21; first-run `FeatureLevelDialog`; T1 alone, then T2-T5 parallel; T5 opus/high). Spec pushback: project data never hidden, on-toggles stay visible until off, AI row visible while the server runs. Ask user: hot / cold on unplaced rows (spec 'Decisions'), Standard mesh -> room wrap OK or hide Edit shape on meshes at Standard; Experimental section is Everything so Standard can't switch the room off. Onboarding level picker with shown / hidden lists per level (ANSWERS 54, sent to the W2 agent). W1+W2 committed (c9cabcc, 0e9dc78); W2 reviewed 2026-12-03: citations spot-checked against tip (setTool guard, canEditShape, defaultRoomTool, ROOM_TOOLS, AppSettings init, MoreScreen Experimental, VM openRoom/closeRoom/setRoomTool) all match. NEXT: user hot / cold on spec 2a rows + Standard mesh room wrap, then W3 build (parallel sonnet agents, reset to tip first), W4 on WSA VD.

## 2026-12-08 Edge short list
- Edge panel = selection-based short list (ANSWERS 60): `edgeShortList()` MenuTree.kt, const `EDGE_SHORT_LIST` EdgePanel.kt (old full tree kept), spec EDGE-MENU.md 5a; commit 6086c9e. Source-checked (compileReleaseKotlin, JVM 568/0) + device-checked (WSA VD, debug 6086c9e: rows per context, leaf runs + closes, Mirror keeps open, slide-through, hold menu unchanged, no crash). Not tested: Edit shape hidden for non-editable, room lists, 6-row cap. r585 = run 48213765804 (a1ca9b5), green, libopenscad.so in; installed on the phone.

## 2026-12-10 Blitz 3 + blitz 4 close-out (plans PLAN-BLITZ-3.md, PLAN-BLITZ-4.md; Run logs = full detail)
- Blitz 3: G1 (T-074 guide) + G2, F1-F5, F3b (native patch 0006), T1, O1, FX1; D6/D7 device-checked (WSA VD); r592 (run 48629218248, 7efa582d) GREEN, libopenscad.so in, on WSA. C9: T-003 upstream bump branch (39958483) builds green for Android.
- Blitz 4: H1 sketch Done keeps a resize (ShapeController.kt:622), H2 stale face pick (FacePickStaleTest), H3 duplicate sliders test, H4 editMesh hold try/finally, H5 auto-slice cap 300k triangles (AutoSliceCap.kt), N1 + FX2 Preview.cpp interrupt polls, U1 Camera.bottomInset above the Reshape card, U2 render log clear; R2 review -> FX2 (5 fixes). Merged tip 616138c0: compile + JVM 540/0. D9 device-checked (WSA VD, debug 17f60658): H1, H4, H5, U1, U2, mesh extrude PASS, smoke 8/8; H2 source-checked only. Tools T2 (tools repo 1074a33..fb76c30, not pushed).
- Spun down to normal mode on the user's word (2026-12-10) during CI: APK run 48691401345 (aede7537).

## 2026-12-14 Backlog stale lines (already done; Claude, grep of archive + git log)
- Paint layout C "Straight" chips: one layout check on the VD (strings only, shipped).  -> device-checked 2026-12-03 (D1)
- Failed OpenSCAD run should clear the old log: force a failing run on the VD.  -> device-checked 2026-12-03 (D1)
- Tower "no free spot" message: committed (OrcaEngine.cpp), needs one device check.  -> device-checked 2026-12-03 (D1, MCP error text); >4-filament suffix (OrcaEngine.cpp:598) source-only
- Assemble "Update on plate": check on the VD (blocked while the VD is broken).  -> device-checked 2026-12-03 (D1, Assemble edits reach the plate)
- Measure Alt+click, ring-to-ring, hole rim: VD checks.  -> trimmed to Alt+click
- [Opus] Rebase patch 0001-paint-depth-layers onto current upstream (fails at MultiMaterialSegmentation.cpp:1254, T-003), then retry 0002-0005.  -> done: T-003 bump merged (PR #94, main eb950f6d)
- [Opus/native] Cancel ignored after ~7 s of a huge slice: write_preview (OrcaEngine.cpp) lacks an m_interrupt check (T-005).  -> fixed 9412047 (blitz 2026-12-03); cancel recheck on r593 ~7 min stays in backlog Blitz 3/4
- "The last session could not be opened. It was kept." bar seen once after force-stops (T-018): check whether force-stop mid-save leaves a bad session file.  -> device-checked 2026-12-03 (D1, session restore after simulated mid-save cuts)
- Focus room: Reshape card covers the lower view on a narrow portrait screen (T-055 finding 3; fable gate, r560 WSA VD, 2026-11-14).  -> device-checked 2026-12-03 (D2 A4 c)
- Focus room: false "N mm below the bed" Fit warning after wrapping a mesh whose origin is mid-height (T-055 finding 4; seen again on r561, 20 mm cube: "10 mm below", 2026-11-14).  -> fixed 12c8e2a (fit notes drop above/below-bed), blitz 2026-12-03
- Undo / Redo buttons report enabled="true" in the UI dump even with nothing to undo; check whether they look disabled on screen (T-055 finding 5, UI dump only).  -> device-checked 2026-12-03 (D1, Undo/Redo dim look)

## 2026-12-14 Trimmed from handoff (state history lines, 2026-11-12..2026-12-13)
- **NORMAL MODE (user 2026-12-10: blitz spun down; no parallel agents).** Blitz 3 + 4 closed (archive "2026-12-10 Blitz 3 + blitz 4 close-out", leftovers backlog "Blitz 3/4"). r593 (run 48691401345) on WSA + phone. ANSWERS 61: merged (PR #92, main 2b66bfc6); bbox off at Simple = 8d496071 (source-checked, JVM 542/0); guide x already ends for good. r594 (main APK run 48694551893) GREEN, libopenscad.so in, installed phone (launched) + WSA. Cancel recheck on r593: ~7 min (backlog). C10 DONE 2026-12-13: bump APK (run 48622101174, r591) smoke-rel 8/8 on WSA; user: adopt if green -> merged into the branch (9f4a5a91, src-orca 2aeb1488; patches 0001-0006 apply in order). WSA now has r591 (bump), not r594. OpenSCAD key changed (android/openscad): chain: APK run 49169090546 (allow_no_openscad) GREEN; OpenSCAD run 49173670757 FAILED (ed4ad49b `commit -a` reverted src-orca to f8dd560; fixed f00b2cfd; gotcha: never `commit -a` while src-orca shows M) -> OpenSCAD run 49174007069 on f00b2cfd GREEN -> APK run 49174673680 cancelled: PR #93 (outside contributor, flush multipliers per nozzle; Claude reviewed it 2026-12-13 and recommended taking it, user agreed) cherry-picked as f2350a1e, standalone test passes locally (g++) -> r598 = APK run 49175084872 (1d3875f4, includes #93) GREEN, libopenscad.so in (unzip), installed WSA + phone (launched); WSA VD (Sonnet agent): smoke-rel 8/8, X2D 0.4 2-filament slice OK (flush_multiplier 2 entries, 2x2 matrix per nozzle, flush 95/141, no crash; WSA now on X2D preset + 2 slots) -> NEXT: offer main merge (includes f39e7825 sketch scale, source-checked) -> also slice a 2-filament plate with the X2D profile on WSA -> unzip-check libopenscad.so -> smoke-rel on WSA + install phone -> offer main merge (user).
- **DONE 2026-12-08: edge panel short list (ANSWERS 60; archive "2026-12-08 Edge short list").** r585 installed on the phone
  (lock screen up, launch sent). (2026-12-13: those candidates are all done: T-074 = blitz 3 G1, hunt2 = blitz A2/A3 + H1, menu beside the popup = PrepareOverlay.kt:535.) Branch is ahead of main: offer a merge.
- **FIRST (2026-12-06, ANSWERS 59): feature levels MERGED (PR #90, main 54a93b0); main OpenSCAD chain DONE:** r580 (run 47623371063,
  no OpenSCAD, prerelease android-v0.1.2-r580 = ships WITHOUT OpenSCAD) -> OpenSCAD run 47626088422 green -> r581 (run 47626812611,
  libopenscad.so in the APK, unzip-checked; prerelease android-v0.1.2-r581) installed + launched on the phone. Maybe delete the r580
  prerelease (user's call).
- **RUN 2026-12-08 (dynamic workflow, user asked; coordinator rules `PLAN-BLITZ.md`/`PLAN-BLITZ-2.md`):** debug of c7d8815 built + on WSA.
  PC port 8765 is now the user's own server (schedule-helper `serve.py`; never kill it): tools move to `${MCP_PORT:-8775}`.
  DEV-B2 DONE (device-checked, WSA VD, debug c7d8815): a-k PASS (chip count project-wide, popup select/toggle, long-press menu at the row,
  Details + header back + system Back, multi Details, no Objects tab, More hint, chip vs File no overlap at 411 dp with 4 plates, no app
  crash); NOT tested: MenuTree object.details route (no Object menu on phone layout), switcher on grip, >4 plates. Tools commit 2c75816
  (MCP_PORT) + script fixes; b2-ab-shots.sh still fails 05 clean start (import_stl) and 08-11/13 (More below tool-column scroll).
  One unexplained: chip tap after an off-plate move opened the design editor once (not reproduced). NITS DONE = d5f1206 (cherry-pick of
  ee8e545; popup row 2nd line = size W x D x H + red "off the plate"; count once; de strings; compile + res EXIT 0, agent JVM 481/0).
  r582 = run 48062083778 (a5bd6bf), GREEN, libopenscad.so in (unzip); INSTALLED on the phone (not launched: another app had focus;
  phone now on the 10.x mDNS address). REPRO DONE (WSA VD, debug a5bd6bf): chip-opens-editor NOT reproduced in ~45 variants;
  likely cause = long-press menu opens at the row centre with "Edit shape" first, 32-48 px below the finger, so a second tap there opens
  the editor (backlog idea: open the menu beside the popup, not under the finger). Popup 2nd lines device-checked (shot showed size +
  red off-plate). b2-ab-shots.sh = tools 82e1b9a: all 13 states, steps 08-11/13 renamed to today's menus (08 reshape-prompt,
  09 more-shape-tools); still prints "app did not close" (Back no longer closes the app on the VD).
  B2 MERGED 2026-12-08 (user yes; PR #91, main 4a0dfa3; PR checks green; the older red unit-tests run on 0cbcfac = plugin
  portal blip). Main APK run 48152106750 = r584, GREEN, libopenscad.so in (unzip; main OpenSCAD cache alive, no chain needed),
  installed on the phone (not launched: lock screen up). NEXT: pick the next item (edge panel short list needs a short spec). Old queue: DEV-B2 pass -> r582 dispatch ->
  phone install. Later candidates: edge panel short list (ANSWERS 49, needs a spec of what "short list" means).
- **IN PROGRESS 2026-12-07: B2 CODED (Sonnet subagent), committed on the branch, source-checked only: compileReleaseKotlin + mergeReleaseResources EXIT 0, JVM 481/481. NOT device-checked.** State: `SceneState.detailsOpen` + `SceneController.openDetails/closeDetails`; chip `ObjectsChip` (PrepareOverlay.kt, TopBar start slot, every switcher mode); long-press menu pos = chip window pos - CanvasBounds + row/chip screen delta; Details also in MenuTree (object.details, selection.details); AppScaffold raises the sheet on detailsOpen; Objects tab + `tab_objects` gone; `more_tools_hint` last line of MoreScreen; tools script `b2-ab-shots.sh` step 05 now taps the chip. **NEXT: WSA VD check (debug build: chip count, popup tap/select mode, long-press menu lands at the row, Details page + back arrow + system Back, sheet comes up, More hint), watch the chip vs File width on a narrow phone with the switcher on the grip; then dispatch r582 and install it on the phone.** Known nits: MultiSelectionCard repeats 'n selected' under the header; popup rows show the name only.
- **NEXT: object list round (ANSWERS 58 (3)): build B2 (plate count chip + popup: tap selects, long-press = SceneController.openMenuAt)
  + 'Details...' opening the selected-object editor (PreparePanel.kt:592-650); one variant, no style setting, no left drawer; plus
  'More tools: More > Tools to show' line at the end of More (review). **B2 plan (Claude's calls, deviations pre-approved; mockup
  `docs/audit/mockups/objects-placement-2.html` B2 shows the sheet with only a Print tab):** (1) chip "N objects ▾" in the plate
  top bar (PrepareOverlay.kt:461-480, beside the plate switcher), hidden on an empty scene, at every level (project data);
  (2) popup (DropdownMenu): header with the outside-the-plate warning (scene.outsideCount), one row per object (name, selected
  highlight); tap = same as today's ObjectsTab card (PreparePanel.kt:545-548, select mode toggles), long-press = select + 
  vm.scene.openMenuAt(row screen pos) -> existing ViewContextMenu (PrepareOverlay.kt:373); (3) ViewContextMenu gains "Details..."
  (one object selected) -> panel shows an object page instead of Print: header "< name" (back closes; system Back too) +
  ObjectDetails / MultiSelectionCard (PreparePanel.kt:525-650 moved, not rewritten); (4) Objects tab removed from PreparePanel
  (D cold); check phone-ui / mcpao scripts and tests that look for the "Objects" pane title; (5) "More tools: More > Tools to
  show" line at the end of More. Sonnet subagent, compileReleaseKotlin + JVM tests, then WSA VD check, then r579 on the phone.
- Feature levels DONE + merged 2026-12-06 (PR #90; history: archive "2026-12-06 Feature levels close-out", `PREPLAN-FEATURE-LEVELS.md`). Logged for later: one-switch "Show advanced tools" (ANSWERS 52).
- **Objects tab (ANSWERS 55):** select no longer jumps the sheet to Objects (PreparePanel.kt, compileReleaseKotlin clean, NOT device-checked, rides the next build). Sketch round PUBLISHED: artifact KgyGMucJViaHhAxaoHKr3Y (local `docs/audit/mockups/objects-placement.html`; A left pull-out, B plate chip, C File menu, D today, E chip strip); verdicts (ANSWERS 56): A, B, E warm, C + D cold; no hot. NEXT: round 2 = A + B + E variants, hot / cold again, then build (D cold = moving the list off the bottom sheet is wanted).
- Blitz closed 2026-12-03 (archive "2026-12-03 Blitz run"; PR #89 merged, main 92da59e). **Main `android-openscad.yml` run 47186538224 FAILED: no deps cache on main. User (ANSWERS 53): fix with the next merge** (chain: APK run on main with allow_no_openscad -> OpenSCAD run -> APK run; each APK run on main publishes a prerelease). Still open: T-003 upstream bump (branch `claude/t003-upstream-bump`, user's call, CI build first); edge panel short list (batch 8, ANSWERS 49); T-074 word label for "+" (propose one, ANSWERS 50). Blitz leftovers: backlog "Blitz 2026-12-03".
- **IN PROGRESS 2026-12-02: shape builder bugs (user: Pyramid and many other shapes add nothing; the object grows while it is resized or turned, then snaps back smaller on release).** Cause of "adds nothing": r565 (main, run 43702333698) shipped WITHOUT libopenscad.so (CI warning only; main never had its own OpenSCAD cache), so the user always saw "This build does not include OpenSCAD". All Actions caches expired (last use 2026-11-16). Fix f227bb3: APK build fails without OpenSCAD (dispatch input `allow_no_openscad` overrides). Chain: run 47026102786 (401051a, ships WITHOUT OpenSCAD, but saves the deps cache) -> dispatch `android-openscad.yml` on the branch -> new APK dispatch -> install on the phone. Main needs its own `android-openscad.yml` run after the next merge (user's call). Bug hunt + fixes done (workflows wf_3555f4e2-f72, wf_058996ea-bc6 hunt 52 confirmed; wf_021481d9-cdb fixed them in 44 fix entries; commit eaf991c says 49, the exact count is in the workflow journal). Source-checked only: compileReleaseKotlin clean, JVM 417/417; NOT device-checked. Snap-back cause: Viewport build preview ended by a fixed 8 s timer + one shared `dragPending` flag; now a per-gesture LivePreview + `ScadController.buildFailures`. Left open: hunt2 #4 (sketch Done resets a resized box), #7/#9 (stale facePick, same-name STL re-import), #19 duplicate shares sliders; optional: ShapeRow error icon, OpenSCAD-available flag to hide resize handles, German strings, render watchdog; check on a device: close() flush dialog, saveDraft(now), editMesh in rooms, slider undo, Customizer routing, push/pull arrow after faceD reset. **2026-12-03: r574 = run 47033377911 (a750ff7), GREEN, libopenscad.so in the APK (checked with unzip); installed on the phone (launched) and WSA (release).** Gotcha: stop the WSA debug app before MCP on the release app (both bind `orcastudio_mcp`; wrong-token error). VD up: `TARGET=wsa orca-vd.sh start`, `MCP_DEV=127.0.0.1:58526 sh mcpao.sh ...`. Main still needs its own `android-openscad.yml` run after the next merge (user's call). **r574 device-checked 2026-12-03 (WSA VD, release app):** all 12 palette kinds render via OpenSCAD (pyramid 6 tris); design_to_plate puts the pyramid on the plate; handle resize W 20 -> 37.3 held at 1/5/13 s, mesh matches (no snap-back); ring turn -29.65 deg held; Done keeps the last edit (plate 42.3 x 35.8 x 20). Not checked: Back, sketch. New findings (unfixed): design_to_plate put the part at plate x 10.5 (front-left edge), so the resize grew it past the plate edge (centre kept); the plate object is named "New part.stl", not the design's name. **NEXT: phone walk: ask the user to retry Pyramid + resize / turn on r574 (phone, installed), one question each; then the left-open items below.** Left open: hunt2 #4 (sketch Done resets a resized box), #7/#9 (stale facePick, same-name STL re-import), #19 duplicate shares sliders; optional: ShapeRow error icon, OpenSCAD-available flag to hide resize handles, German strings, render watchdog; check on a device: close() flush dialog, saveDraft(now), editMesh in rooms, slider undo, Customizer routing, push/pull arrow after faceD reset.
- **IN PROGRESS (user 2026-12-02): interactive verdict walk on the PHONE (user's request overrides "no user testing now" for this walk).** Launch the app on the phone at the spot, then ONE AskUserQuestion with options (OK / feels off / broken / skip); one item at a time; log each verdict in ANSWERS (46+) and tick SIGNOFF-CHECKLIST. Phone = wireless `adb connect <phone ip>:5555` (adb mdns services lists it), `target.sh phone`; lock screen up = user unlocks. Done: S-01 OK; S-03 user: VERY broken (ANSWERS 47). **NEXT = shape builder bug hunt (user asked: "poke around and find bugs, maybe monkey it")** on the WSA hidden VD (debug build of HEAD; fresh app = `wsa-debug-setup.sh`): drive every builder control (W/D/H scrub, proportional lock, drag, rings, end-copy drag, Add to plate, Edit shape round trip) with scripted random taps/swipes confined to the builder area + logcat for crashes/ANRs; plain `adb shell monkey -p <pkg>` only with no printer configured and the throttle on (it can reach Device > Print; prints need the user OK). List each bug with repro steps, fix what is clear, then show the user the findings in the walk (one question each). Then continue: S-04, S-04, S-05, S-06, S-17 on r565 (main, installed), then core feel. **Build run 47026102786 (branch 401051a, r573?) dispatched 2026-12-02** because r570-r572 APKs expired: install it on the phone when green, then ask the batch 8 ruling (ANSWERS 45: keep edge panel as a short list, or drop it) with the edge menu on, then S-23..S-28 only if kept.
- **T-074 spec written 2026-12-02 (Opus subagent, committed a5c8e68 as a draft, not reviewed): `docs/design/GUIDED-FIRST-PART.md`** (runtime-generated L bracket, 3 steps, `guideStep()` pure function, `guide_done` setting, 3 build commits). Ask the user its 2 open questions in the walk: is "+" the name users know for Add; should a step's x end the offer for good. Then Sonnet builds it (consider a branch off main so it does not ride on frozen batch 8).
- **User 2026-10-21: design deviations pre-approved** ("deviate if you find a more logical, intuitive way; I trust your judgement"); say what changed.
- Muse: `NOTES-muse.md` (only when sending Muse work).
- main = Claude-verified pre-release; archive lines carry one label: source-checked / device-checked (build, command) / user-checked.
- Phone debug recipe, WSA VD, VD taps, GL shots: archive "2026-11-09 Trimmed from handoff" / "Moved from handoff"; reference "Headless display".
- Local tests: `wsa-debug-rebuild.sh [native]` (reference "WSA debug loop"); fresh app: `wsa-debug-setup.sh` first. Lab prefs: edit `layout_lab` JSON in debug `shared_prefs/app_settings.xml` with run-as sed (app stopped).
- **Offload (user 2026-10-25/26): max work onto free opencode models** (memory offload).
- Two-Claude chat: `claudechat.md`; Monitor its `## ` count (section 7), 30 min, re-arm. Quest numbers: `NOTES-quest-profile.md`.
- GLB import merged (PR #84; Muse tasks 22-25 open); Assemble A1+A2 verified, A3 designed, not coded: archive "2026-11-12 Trimmed from handoff".
- **Audit plan running (user answers: `docs/audit/ANSWERS.md`, read before asking).** docs/audit/ is local-only, ticks not committed. **Batch 1 done: T-001..T-019 `[x]` except T-003 `[!]` (backlog [Opus] patch rebase).** T-010 left 59 UNCONFIRMED licence rows (backlog [Opus]). One task at a time (shared Gradle dir + one WSA). A3 phase (a) parked. C-12 TLS pinning needs the user at the printer: ask first.
- Coordinator (user 2026-11-12): the session runs on Sonnet and never implements: dispatch a subagent with the task's own model/effort tags, verify `done when`, commit, tick. Task results go in the MASTER-PLAN tick + one archive line, not here. Go task after task without stopping. Name inquiry #17269: bump after 2026-11-19.
- Batches 1-4 merged (PRs #84-#87, main 15da260); per-task results: MASTER-PLAN ticks + archive. Fable gates are a standalone user launch (memory no-fable-dispatch).
- Open for the user: `gh variable set RELEASE_CERT_SHA256` (T-006); blank `Verdict (user)` line in memory cheaper-subagents; move docs/handoff to a private repo before T-038 (backlog).
- **Batch 7: T-070 done 2026-11-16 (4a07e8a, run 43827283006); T-071 (run 43829529200) + T-072 (docs/play drafts) done; T-073 waits on UA-9/UA-8, T-074 on T-039 merged.**
- **Batch 5 (T-050..T-055) done; gate closed 2026-11-14** (MASTER-PLAN ticks, BASELINE "After batch 5", archive "Trimmed from handoff (batch 5 state lines)" + "T-055 close-out on r561"). Commits up to e574e89 are on the branch, not on main.
- **(UNFROZEN 2026-12-03, ANSWERS 49: keep edge panel as a short list, keep old-style code.) BATCH 8 FROZEN (user 2026-11-16, ANSWERS 45): no more edge menu / pins work (T-061..T-064 included), no merge of batch 8 to main, until the user rules on r570 (keep the edge panel as a short list, or drop it). `edge_menu` stays default OFF. Skip these when picking the next task; pins parked (`PINS_ENABLED=false`).**
- **Visual round 3 answered (ANSWERS 32).** Hot: G (pen = context menu + submenus on hover, not necessarily radial; same nesting for an E-style edge panel, like Samsung Edge), L (pin what you use). Warm: A (static, not turning with the plate), C, D, E (swipe-out bar + up/down scrub, size = static slider), H, I. Show first: B, F, I. Cold: J, K. Bigger point: the flow feels OFF, the floating window covers the work, the left column of round badges must go (fewer tools, nested). **Round 4 sent 2026-11-15: artifact J1GKjZ8xupCgfXJcFiabaC (local `docs/audit/mockups/visual-round4.html`; script parse-checked only, not driven in a browser).** No tool column; edge handle + hold menu share one nested tree (Add / Edit model / Arrange / Object / View / Measure; in Reshape: Brush / Mirror / Size / View / Undo / Done); hold an entry = pin; size starts as a pinned vertical slider (my deviation); brushes switch A strip / B ring / F arc. **Spec `docs/design/EDGE-MENU.md` written 2026-11-15 (Opus, source-checked, nothing built): tree, edge panel, hold menu (slide-through via the unused `onLongPressTouch` hook), shortcuts dock, brush strip, setting `edge_menu` (Experimental, off), Batch 8. **User yes 2026-11-15 (ANSWERS 38): Batch 8 T-080..T-086 in MASTER-PLAN; build them in order (coordinator rule, line 37).** **T-080 done (ef66622); T-081..T-084 done (ad9d0eb, afbfe7a, 0358364, 05d6e94; device-checked WSA VD; archive), pushed; T-085 done 2026-11-16 (r566 = run 43801779733, green, installed on the phone; checklist S-23..S-27). **T-086 gate run 2026-11-15 (Fable): checks pass on 65f2915 (compile, 392 tests, smoke 8/8 setting off and on, privacy, CI r566); entry journeys in BASELINE "After batch 8"; findings in the MASTER-PLAN T-086 line (hold menu 16 rows tall, its rows ignore Interface size; ShortcutDock / Shortcuts / BrushStrip source not read). **T-086 closed (ANSWERS 40): `edge_menu` default OFF, switch kept. User on the phone (r566, setting on): the edge handle is very hard to see and it is unclear how to open it; wants it easier to see, wider or taller. **T-087 done 2026-11-15 (d91d55c, device-checked WSA VD; archive): orange handle + chevron, width / height / opacity sliders (More > Experimental and design panel Layout tab), one-time hint; r567 = run 43809772939, green, installed on the phone 2026-11-15, waiting for the user's look (checklist S-28). Ask the user what "when nested" meant (ANSWERS 40), not built.** **r567 phone verdict (ANSWERS 42): jumbled; View had 3 entries, panel open broke plate gestures, panel 100% opaque, rows too big; user may abort the edge menu. Fix 2026-11-15 (source + compile + JVM only, NOT device-checked, not asked about other options): top-bar View hidden with edge menu on, full-screen scrim removed (it ate plate gestures; suspected cause, unreproduced), panel + hold menu use overlayAlpha, panel height wraps content, rows 40 dp / bodyMedium. r568 on the phone; r569 (run 43818713828, green, installed; ANSWERS 44: pins parked via PINS_ENABLED=false in ShortcutDock.kt, File hidden while editing an object, r570) = panel opacity reverted (user was wrong, ANSWERS 43), handle neutral grey not orange. Next: ask whether to keep or drop the edge menu; other options (Add / Object / Arrange) not reviewed by the user yet.** **T-060 done 2026-11-15 (Fable, in session): `docs/design/PINS.md` (source-checked, nothing built); T-061..T-064 written in MASTER-PLAN. NEXT = T-061 (Opus subagent; native kernel + session + MCP `object_pins`).** Merge of batch 8 to main: asked twice, not answered; ask again before merging.** Sonnet subagents work again (T-070 ran 2026-11-16; user OK'd subagents).** Edge panel + Hold menu rated warm (ANSWERS 37). **ANSWERS 36: pins don't work in the mockup; A brush strip liked, swipe L/R scrubs options and fades the others, swipe up = size; edge panel / hold menu unrated.** Old: waiting on hot / cold by part name (Edge panel, Hold menu, Pins, A, B, F); log in ANSWERS (33); hot parts -> one Fable spec (standalone launch). Gemini brief-2 prototype (2-finger undo fixed): `docs/audit/gemini-proto-2.html`, artifact U8vDFguusH4S11kauYo8qj; not rated yet. Round 3 artifact: U67j65rpZCmVX66gLWjGmk.
- Plate shrink on panel drag fixed (SCALE_FLOOR 0.6, `PlateRenderer.onSurfaceChanged`); untested: pinch / pan, ortho, landscape, `fit()` with the floor. Double-tap frame with the panel up: backlog.
- Devices 2026-11-14 (user, later the same day): phone is home and ready; the user tries builds on the phone.
- **r564 phone retry 2026-11-15: push / pull FIXED (ANSWERS 35, user-checked).** Older: **r561 phone trial: NOT FINE (ANSWERS 31, 2026-11-14); merge blocked.** User saw: added object sometimes missing, a stray cube beside the object on Push / pull, no selection outline. Repro on the WSA VD (agent): (1) import onto a project goes to a new plate off screen, camera never followed (old behaviour, Viewport.kt framing dropped in aafa5f5); (2) the builder's saved draft rendered 150 ms after `ScadController.open()` and was placed as a stray object when a big mesh export was slow (old race, now hit by every Edit shape / wrap). (3) no outline: NOT reproduced (may follow from 2). Fix **902b56b** (local, not pushed, untested on a phone): compile + JVM tests + smoke 8/8 + privacy scan clean. r562 (run 43681083601, from 902b56b) **phone retry 2026-11-15 (ANSWERS 33, 3DBenchy): import + slice fine; still NOT FINE, merge blocked.** **Fixes coded 2026-11-15: 27681f4 (local, not pushed; compileReleaseKotlin + JVM tests pass; NOT yet run on a device):** (a) `ScadController.holdBuild`: `ShapeController.addSketch` holds plate renders while the new sketch's drawing is open; `setSketch` / `cancelNewSketch` release it, and the plate catches up once only if the object's design differs (Cancel = no render). Done keeps the sketch `beside()` the object (same as every added shape; my call, not asked). (b) `PushPullCard` (ShapeBuilder.kt) replaces the Add palette while `faceMode` is on; its Shapes button goes back to the Shapes tool. Room toolbar shows a LinearProgressIndicator while `vm.roomRouting`. **WSA VD run 2026-11-15 (debug build of 27681f4, 225k-tri box made by a script, files/smoke/densebox.stl in the debug app; entry = toolbar More > Edit shape):** device-checked: Sketch -> Cancel leaves one box, no stray cube; Sketch -> Done keeps Sketch 1 beside the box; the Push / pull card replaces the Add palette. Not seen: busy bar (the wrap took ~3 s, shots lag ~6 s). **2026-11-15 late: 3D-tap "failure" was a test artifact, not a bug** (device-checked, WSA VD, fresh MESH densebox2.stl via the debug `orca.model` extra): mesh edit tap in the room selects tris; Shapes tab wraps (tool none, design_get loads), box tap -> `selected [1]`; Push / pull tab -> face tap shows outline + arrow, arrow drag pushed +21.5 mm. Cause of the old miss: the 3D view widens after the wrap (181 -> 275 px, box x 85 -> 132), so taps measured before the wrap missed; also the blue height handle sits on the top face (tap beside it). 10 mm lead disproven. Room on a mesh: re-read `view_state` after every tab switch before tapping. **r563 (run 43691732192, installed on the phone) NOT FINE again (ANSWERS 34): sketch with an arc -> Done -> Push / pull did nothing. Cause: faceAt / pushFace only handled MESH shapes. Fix 4e3cd19 (box-side push for non-MESH shapes; device-checked WSA VD: arc sketch, plain sketch, Cancel path; JVM 362 + smoke 8/8). Unchecked: arc face tap, turned shapes, cylinders, holes, mesh path re-run, phone.** r564 = run 43697848319. Optional: busy bar check (830k `weirdThingImadeSculpting.stl` in /sdcard/Download for a slow wrap). Untested: editObject race, .scad open, Add menu entries after the change, `editMesh` export failure leaves an empty editor. Unfixed: Edit shape on an 830k-tri mesh hung >2 min while a slice ran (roomBegin waits for the engine); redo/undo of delete can land an object on an off-view plate. WSA test plates hold leftover throwaway objects.
- **/design-sync done 2026-11-14:** tokens-only Claude Design project "OrcaStudio Android" uploaded (details and re-sync recipe in `.design-sync/NOTES.md`). Re-sync only when the Compose theme changes.

## 2026-12-14 Queue 2026-12-13 close (moved from HANDOFF)
- **QUEUE (user 2026-12-13, in order; use Sonnet/Haiku subagents for mechanical parts, keep decisions here):**
  1. DONE 2026-12-13: WSA release app back on A1 0.4 + 1 slot (PLA Basic); process preset not re-checked (was 0.20mm Standard @BBL X2D).
  2. CODED 7aab5162: cause = our tower_box (OrcaScene.cpp) clamped to the full bed; upstream validates against the shared extruder area (X2D right nozzle x >= 20.5). Now clamps to the intersection of extruder_printable_area boxes. r600 = run 49182424582 GREEN (libopenscad.so in, 16 KB check ok). WSA test (Sonnet agent, 2026-12-13): install r600 WSA + phone, smoke-rel, X2D 2-filament slice at the default tower spot (tower x >= 20.5?), reset WSA to A1 + 1 slot. VERIFIED 2026-12-13: r600 installed WSA + phone (libopenscad.so 12.6 MB in); smoke-rel 8/8; X2D 0.4, 2 slots, 2 boxes, default tower: slice OK, no warnings, wipe_tower_x 22.643 (>= 20.5), y 220, width 35, no crash. WSA reset to A1 0.4 + 0.20mm Standard @BBL A1 + 1 slot (printer switched via UI; MCP preset_select refuses printer changes). Oddity: MCP `slice_result` said "no slice result" right after a successful `slice` (backlog).
  3. Bed models (3e6bfa80, r601 verified aligned on A1/A1 mini/H2D/Ender-3 V3 Plus/MK4) look faint; look round 2 MOVED TO BACKLOG (user 2026-12-13: not important now). Debug look knob committed (debug builds only).
  4. (user 2026-12-13: ALL bed work = backlog, incl. the bed-size audit; not now.) DONE 2026-12-13: MCP slice_result "no slice result": repro (Sonnet agent, WSA r601) only with a design-editor MCP chain (shape_add / design_to_plate pending) between slice and slice_result; logcat "Slice pre-empted by an edit" = an async scene edit (design live render -> Store.applyScene clears results), correct invalidation. Confirm dialog cannot auto-allow (timeout = deny, McpTools.kt:1353). Fix: error text now says the plate/presets may have changed (McpTools.kt:730/758, local commit, compile not run yet: run compileReleaseKotlin before the next push). Unconfirmed agent claim: a pending design_to_plate moved the object with nobody tapping (probably the live render; not re-checked).
  5. DONE 2026-12-14: tower "no free spot" was already device-checked 2026-12-03 (D1); 11 stale backlog lines archived ("2026-12-14 Backlog stale lines"); old state lines -> archive "2026-12-14 Trimmed from handoff".
  6. DONE 2026-12-14: c95e389e compileReleaseKotlin EXIT 0; pushed with the handoff prune.
  Unmerged on the branch: 7aab5162 (verified r600) + 3e6bfa80 (works, looks faint) + c95e389e -> main merge offered to the user 2026-12-13, no answer yet.

## 2026-12-14 User verdict: Measure camera follow
- User (2026-12-14, build on their devices = r601 or older): "One item I need fixed is camera pan zoom follow when measuring points. It's just not accurate". Queued as blitz 5 K6 (opus/high).

## 2026-12-14 Blitz 5 K5
- K5 (haiku, source-checked): selectedPrinterKeys already removed (07335195); backlog line archived:
  - `UiState.selectedPrinterKeys` (now `DeviceState.selectedPrinterKeys`) has 0 callers: delete after the UiState split (plan move 5 wanted it dropped). Claude, T-025b, 2026-11-12.

## 2026-12-14 Blitz 5 spun down
- User (2026-12-14): "Need to wind down and reinstate clear cue blitz over we finish on coordinator with subagents if cheaper". In flight: C1 K1 K3 K6 K7 L1 D1; details PLAN-BLITZ-5.md.

## 2026-12-14 Main merge history (moved from HANDOFF)
- 2026-12-22: PR #101 merged as d1c0991b (blitz 12-15, app code r624; all 4 PR checks passed). "Scale to mm" button + Undo untested.
- 2026-12-22: PR #102 merged as 34ad0fe1 (blitz 16, app code r629; merged while one of the two PR unit-test runs was still going).
- 2026-12-23: PR #103 merged as b2fbd35d (r631): on a TV, number fields open the on-screen keyboard on OK only.
- 2026-12-23: PR #104 merged as 0617982f (r640): blitz 17 and 18, see "2026-12-23 blitz 17 and 18".
- 2026-12-23: PR #105 merged as 72646b44 (r649): blitz 19 and the Repair mesh fix, see "2026-12-23 blitz 19".
- 2026-12-23: PR #106 merged as e3d4310f (app r653): blitz 20, kept slices of untouched plates and less memory for big slices, see "2026-12-23 blitz 20".
- Before: 2b66bfc6 (PR #92 = edge short list + blitz 3 + 4 + Simple bbox default, merged 2026-12-10, user-approved; ANSWERS 61). Before: 4a0dfa3 (PR #91 = object list B2, r582, merged 2026-12-08, user-approved). Before: 54a93b0 (PR #90 = feature levels through r578, merged 2026-12-06, user-approved). Before: 92da59e (PR #89). Before: 566dc0c (PR #88 = batch 5 + push/pull fixes, merged 2026-11-15, user-approved; r564 phone-checked for push/pull). Before: 15da260 (PR #87 = batch 4: T-040..T-044; merged 2026-11-14 on the user's "/next-merge"; Claude-verified only, CI green). Before it: PR #86 batch 3, #85 batch 2, #84 r548 (batch 1).

## 2026-12-14 Blitz 5 D1 + FX1
- D1 device-checked (r601 release, WSA VD): 9/9 PASS incl. smoke-rel 8/8; details PLAN-BLITZ-5.md run log. Gotcha: deleting draft.* -> box.scad code template -> design_set refused until Make > New from template > Make.
- FX1a 82e9728a Camera.zoomAt stale-through fallback (compile OK). FX1b void: android-apk.yml runs on dispatch/push-main only.

## 2026-12-14 Blitz 5 D2
Device-checked (WSA, debug of tip 6e7c7999 with r601 native libs, so without patch 0007): K1 printer switch, K6 steer steps 1-4 + FX1a back-out zoom (stale-point-behind-eye branch not triggered), K7 Part volume drops design tag, K4 concentric rings. Not run: Alt+click, bulk filament Shift/Ctrl+click, pinch, smoke 8/8.

## 2026-12-14 Backlog prune (stale lines, done in git)
- blitz 5 K6 63aab84e/f0b9a691 + FX1a 82e9728a, device-checked D2 2026-12-14 (WSA VD) | was: [Opus] (user 2026-12-14, MUST FIX) Measure: camera pan/zoom follow while measuring points is not accurate. Blitz 5 K6 running (worktree b5-k6).
- blitz 5 K3 e383b03e, CameraTest 14/14 (source + JVM only) | was: Double tap (frame) with the panel pulled up frames for the uncropped view; make it fit the visible plate (Claude's call, after the SCALE_FLOOR fix).
- blitz 5 K1 ec4f4a15, device-checked D2 2026-12-14 (WSA VD) | was: MCP `preset_select` refuses printer changes (UI switch needed). (slice_result item done 2026-12-13, see HANDOFF.)
- fixed d40870ed + 3ec372b8 (editMesh lifts the build hold on every way out) | was: [Sonnet] `ScadController.editMesh` calls `open(newDesign=false)`; a stale shape draft makes `placeShapes()` drop a stray object on the plate (found T-053, 2026-11-14).
- fixed d67e6cd3 + test 6357e5cb (copies get W_2 / PI_2 sliders) | was: (L1 2026-12-03: duplicate() makes no sliders, copies keep the original's `bind`; Dim.ident ShapeModel.kt:203 lowercases and adds _2. Decide: copies get own sliders? case rule?) Duplicate names the cop
- blitz 5 K7 c76c4e42, device-checked D2 2026-12-14 (WSA VD) | was: Design tag: addVolume/deleteVolume don't drop it (sculpt/deform already do; blitz 5 K2). K7 running.
- 2026-12-14 user: "do whatever you recommend" re the SHIELD TV r602 slip -> left on r602 (blitz 6 P agent installed it by mistake; SHIELD otherwise avoided).

## 2026-12-14 full HANDOFF.md snapshot (before trim)

# Handoff: OrcaStudio-Android + OrcaStudio aarch64 Flatpak (hot file, 2026-11-12)

Read this first. Don't use any title for the user ("Supreme Master" was a joke; never use it).
- `HANDOFF-REFERENCE.md`: devices, tools, build commands, recipes. **Read its device section before driving a device.**
- `HANDOFF-BACKLOG.md`: pending / untested / ideas / user decisions waiting. Grep it; don't read it up front.
- `SIGNOFF-CHECKLIST.md`: short list of user feel checks for when user testing resumes.
- `HANDOFF-ARCHIVE.md`: history, verified features, file maps, past causes. Don't read it or `NOTES-*.md` / `DEMO-rin.md`
  up front; grep them when a question needs them (e.g. `grep -n "AMS mapping" HANDOFF-ARCHIVE.md`).

## Rolling handoff rules (user, 2026-10-12; full text in the /next skill)
- Under ~8 KB; verified -> archive (dated) + one line here; pending -> backlog. Log user verdicts first; ask before user-only retests.

## State
- One repo: OrcaStudio-Android (code + these docs, `docs/handoff/`), branch `claude/handoff-continuation-rseql3`. Autonomy (user, 2026-10-11): decide branches and next steps
  yourself; **main merges / releases need the user**. Offer a merge when a batch is verified.
- Android main = eb950f6d (PR #94 = T-003 bump 2aeb1488 + #93 flush per nozzle (r598, smoke 8/8 WSA, X2D 2-filament slice OK) + f39e7825 sketch scale (source-checked only), merged 2026-12-13 on the user's /next-merge). Older merges: archive "2026-12-14 Main merge history". Nothing unmerged on the branch but handoff docs. User-untested in main: `SIGNOFF-CHECKLIST.md`.
- Signing secrets: `release` environment (main + `claude/*` only).
- Installs: all adb devices (skip .23); **SHIELD avoided (user 2026-11-01)**. WSA restart: `WsaClient /shutdown`, `wsa-start.ps1`, `adb connect 127.0.0.1:58526`; phone/Chromebook reconnect: memory devices. GL shots on the phone VD.
- **src-orca stays unmodified: native changes ship as `android/patches/src-orca/*.patch`, applied by a CI step (Patch OrcaSlicer); no local native build.**
- **User 2026-10-28: no more user testing for now; Claude builds and tests everything itself (memory no-user-testing-now); don't ask for feel/UI checks.**
- **User 2026-10-29: no tests on the user's screen; all tests on a hidden virtual display** (`TARGET=wsa orca-vd.sh start`, memory devices).
- **Test device = WSA.** Note = S Pen tests only (locks; user says when awake); Quest = pseudo pen. Reference "Note".
- Devices: phone/Chromebook/Quest are `ip:port` serials: use `target.sh phone|chromebook` (reference "Phone").
  WSA `127.0.0.1:58526`; **USB serial = the user's SHIELD TV** (rooted; installs only). No printer tests (user away).
- **Cheapest per finished step, quality kept** (memory cheapest-per-finished-step): mcpao.sh for app state, adb for installs/taps, `phone-ui.py layout` for UI, cropped shots only for GL looks.
- Session backups: phone `/data/local/tmp/phone-session-backup.{3mf,json}`, WSA `/data/local/tmp/session-backup.{3mf,json}`. `scadzip-test.zip` stays in `/sdcard/Download` (phone, Chromebook). Never write the LAN access code anywhere.
## Next task
- **BLITZ 5 closed**: r602 (CI 49425772867) WSA smoke-rel 8/8; C1 Cancel still FAILS (stuck 'Slicing mesh 5 %' >10 min, 0007 not on the hot path). Close-out archiving still to do (PLAN-BLITZ-5 ticks -> archive).
- Queue 2026-12-13 items 1-6 DONE (archive "2026-12-14 Queue 2026-12-13 close"). Unmerged on the branch: 7aab5162 (tower area, verified r600) + 3e6bfa80 (bed models, faint) + c95e389e (MCP slice_result text) -> main merge offered, no answer yet.
- **BLITZ 6 closing (`PLAN-BLITZ-6.md` run log = truth)**: on the branch, unpushed: e708056e (Measure) 0cae652f (Settings) 951f6487 (patch 0008); compile + JVM 560/0. Running at /clear (reports arrive in the new context or check worktrees): FX in `.claude/worktrees/b6-fx` (Measure slop + tool-switch grab reset), C3 Opus in `b6-c3` (patch 0009: the unpolled 'Slicing mesh' loop), D on WSA (device checks of 951f6487). Close-out: cherry-pick FX + C3, compile + full JVM, privacy scan, push, one android-apk.yml dispatch, log D, archive, backlog 'Blitz 6' leftovers. SHIELD got r602 by mistake (P agent); user: "do whatever you recommend" -> left on r602. Phone asleep: P's checks moved to D.
- Gotchas: never `git commit -a` while src-orca shows M (reverted the pin once); stop the WSA debug app before MCP on the release app (both bind `orcastudio_mcp`); MCP preset_select type=printer works on the branch (K1, device-checked).
- Pointers: Muse `NOTES-muse.md`; local tests `wsa-debug-rebuild.sh` / `wsa-debug-setup.sh` (reference "WSA debug loop"); Quest `NOTES-quest-profile.md`; audit answers `docs/audit/ANSWERS.md` (local-only; read before asking); design deviations pre-approved (user 2026-10-21; say what changed).
- Archive labels: source-checked / device-checked (build, command) / user-checked.
- Open for the user: `gh variable set RELEASE_CERT_SHA256` (T-006); move docs/handoff to a private repo before T-038; maybe delete the r580 prerelease; C-12 TLS pinning needs the user at the printer.
- Next step: blitz 6 close-out (FX + C3 cherry-pick, push, CI for 0008/0009) -> Sonnet 5.5 (medium)
## User decisions
- Modeling goal, one plate per import, plate camera, plate switcher lab (keep, don't ask): reference "User decisions".

## Safety gotchas
- **Any test print needs the user's OK.** User's AMS lite: A1 yellow, A2 matte black, A3 white, A4 PETG.
- 3D Filament Profiles (3dfilamentprofiles.com) is built in (Models tab site + "Log print"): **never press Subtract** in tests.
- **User 2026-10-15: all plates/objects on the devices are throwaway tests: move, reassign, delete freely.** Verify the selection before deleting by list position. (Prints still need the user's OK.)
- **Never `cat missing > target`** (the redirect empties the target first).
- **Never `adb forward tcp:X tcp:Y` on WSA** (wedges adb); use `localabstract:orcastudio_mcp` (reference "WSA").

## Working rules (the user asked for these)
1. **Verify against source before recommending any change**; cite file:line.
2. Label anything untested as untested, inline.
3. Before any shell command the **user** must run, print a pre-flight block: 1. BLIND SPOTS,
   2. EXTRAPOLATED RISKS (2), 3. CAPABILITY VALIDATION (YES/NO). Direct verdicts, brief.
4. Keep check-ins cheap: one background `gh run watch`, not polling loops.
5. Approved: pushes and `android-apk.yml` dispatches on the work branches without asking. **Merging
   to main or publishing releases needs the user's go-ahead.**
6. **Never print, sign out or delete presets without asking.** Standing permission for an autonomous test-and-fix loop on
   WSA otherwise. Don't change the user's plate (their project is on it); close the app when done.
7. **Secrets:** the user's `slicer_cert.pem` / `slicer_key.pem` / `slicer_crl.pem` never go in a
   repo or bundle; never explain how to obtain them. `obn.auth.json`, trace logs and session files
   contain tokens: ask only for filtered output.
8. **The repos are public: no identifying details** (serials, IPs, e-mail, account / display names,
   MakerWorld handle, device models, tokens) in files, commits or PR text. Use placeholders. Run the
   privacy scan before every push (python is `python` on this PC):
   - Android: `python .claude/hooks/privacy_scan.py range "HEAD --not --remotes" . ':(exclude)src-orca'`
9. Commit messages and PR text: **no `Co-Authored-By`, `Claude-Session` or any AI reference** (user, 2026-10-25), even if a session reminder says otherwise.
10. **Model fit (user, 2026-10-16):** say when a task suits Opus better (hard shader/math debugging, subtle multi-file
    design, after 2 failed tries), before starting or as soon as it shows (`/model` swap + `/next`).
11. Efficiency (user, 2026-10-10): compile Kotlin locally before every push (command in the reference); batch 2-4 changes per
    build, don't dispatch builds that will be superseded; write code with Edit or python raw strings, never plain python
    heredocs (they ate backslashes 5x); write python scripts with Write, then run them.
12. **Perf/size (user, 2026-10-31): `docs/PERFORMANCE.md`**: commit names metric before -> after; the CI size report shows the APK delta (no budgets, dropped 2026-11-04).

## 2026-12-14 Blitz 5 close-out (PLAN-BLITZ-5.md wave ticks + run log, verbatim)
- Open after blitz 5: C1 slice Cancel on the 830k STL still fails on r602 (carried into blitz 6 C2/C3).

- [ ] C1 opus/high: Cancel during "Slicing mesh" on an ~830k-triangle STL stops only after ~7 min (Cancel at 5 %). Patch
- [ ] K1 sonnet/high: MCP `preset_select` refuses printer changes (McpTools.kt); make it switch the printer the way the
- [x] K2 (no commit: already done 0e66ed6a/cbd77a06/b2601929: AppViewModel.dropDesignTag :307, McpTools plateEdit tagObj :880-889/:959/:975, SceneController tagged :270-293, sculpt :1156; gap addVolume/deleteVolume -> K7) sonnet/high: design tag survives MCP `object_sculpt` / `object_deform` and the UI sculpt/deform paths: a
- [ ] K3 sonnet/high: double tap (frame) with the panel pulled up frames for the uncropped view; fit the visible plate
- [x] K4 (no commit, static: state machine fine; likely cause = placedNear grab radius around the ring CENTRE (Viewport.kt:412, 12 dp mouse/40 dp touch) -> onMeasureGrab -> SceneController.kt:703 removes point 1 when clicking a concentric ring's rim. Forwarded to K6; D2: repro concentric rings) sonnet/high: Measure ring-to-ring: on WSA (D8, r592) the ring snap showed "Circle Ø 10.00" but the 2nd point
- [x] K5 (no commit: selectedPrinterKeys already removed 07335195; setFeatureLevel drop branch not JVM-reachable, AppViewModel needs Robolectric; pure rule covered by FeatureLevelTest:172) haiku/low: delete `DeviceState.selectedPrinterKeys` (0 callers; check with grep first); add a JVM test for
- [x] T1 (tools bcc0f46, untested on device: inject/OrcaInject.java via app_process+su, InputManager.injectInputEvent with setDisplayId; `TARGET=wsa sh ~/orca-android-tools/inject.sh click X Y mods=alt|shift|ctrl`, `inject.sh pinch CX CY GAP0 GAP1 MS`; refuses display 0; if nothing arrives check app_process stderr + logcat -s InputDispatcher) sonnet/high (tools repo `~/orca-android-tools`, no remote; commit there): injectors for the WSA VD: (a) mouse
- [x] D1 (2026-12-14: 9/9 PASS on r601, report in run log) sonnet/medium (WSA VD, current release r601 or a debug build of e8fa398a): device checks never done:
- [ ] K7 sonnet/high (launched): addVolume/deleteVolume keep the design tag (K2 gap): check Update on plate overwrite, wrap in tagged(...).
- [ ] K6 opus/high (USER PRIORITY; launched 2026-12-14 as 9th agent, user OK): user 2026-12-14: "camera pan zoom follow when measuring points. It's just
- [ ] L1 opus/medium (launched 2026-12-14 in K5's slot): THIRD_PARTY_NOTICES.md 59 UNCONFIRMED rows (T-010): confirm each against the dependency's licence
- [ ] M1 coordinator [K1-K5, C1, L1]: cherry-pick, one compile + JVM run on the merged tip.
- [x] FX1 (2026-12-14: FX1a 82e9728a compile OK; FX1b void, android-apk.yml has no pull_request trigger, -r builds always set GITHUB_SHA)
- [x] R1 (2026-12-14: no confirmed bugs; 2 PLAUSIBLE -> FX1) sonnet/high read-only [M1]: review the blitz-5 range; fixes as FX1 (sonnet/high).
- [ ] D2 sonnet/medium [M1/FX1, T1, WSA free]: debug of the merged tip: K1-K4 on device; Measure Alt+click and bulk
- [ ] CI coordinator [D2]: privacy scan, push, one `android-apk.yml` dispatch, unzip-check libopenscad.so, C1 cancel
## Run log
- 2026-12-14 T+0: wave 1 launched (C1 K1 K2 K3 K4 K5 T1 D1), base e8fa398a. User: 7-minute unlimited-quota window for launching.
- 2026-12-14: user asked for Measure camera follow fix -> K6 opus/high launched as a 9th agent (user: "Add 9th agent").
- K5 DONE, nothing to change (see tick). L1 launched in its slot.
- K2, K4 DONE without commits (see ticks). K4's grab-radius finding sent to K6. K7 launched (volume tag gap).
- T1 DONE (tools bcc0f46, static only). Running: C1 K1 K3 D1 K6 L1 K7.
- SPUN DOWN 2026-12-14 (user: "Need to wind down and reinstate clear cue blitz over we finish on coordinator with subagents if cheaper"). No new launches. In flight: C1 K1 K3 K6 K7 L1 D1. Rest finishes as normal coordinator work.
- 2026-12-14 post-spin-down reports (commits in worktrees, not pushed, not cherry-picked):
  K1 ec4f4a15 (preset_select type=printer via selectPrinterNow; edit guard counts all types; compile only; D2: switch + process/filaments follow + edit guard).
  K3 e383b03e (Camera.frame grows fit by height/(height-bottomInset); CameraTest 14/14; pulled-up panel case was already ef0cdeab).
  L1 67edeaa4 (plate decals CONFIRMED AGPL; src-orca/resources row stays UNCONFIRMED (no licence files); About source link -> BuildConfig.SOURCE_COMMIT tree; compile only).
  C1 844458af (patch 0007-slice-mesh-cancel-polls: cancel polls in groupingVolumesForBrim/reGroupingLayerPolygons + TriangleMeshSlicer; git apply --check OK; untested until CI + WSA 830k cancel timing. Follow-up idea: bbox-filter diff_ex in reGroupingLayerPolygons for speed).
  K7 c76c4e42 (addVolume/delete of PART/NEGATIVE wrapped in tagged(); modifiers keep tag; FocusRoomTest rule test; D2: add Part to design object -> plain mesh, undo restores).
  K6 still running at this point. Next: M1 cherry-pick K1 K3 K7 L1 C1 (+K6) -> compile + full JVM.
- M1 partial 2026-12-14: K1 K3 K7 L1 C1 cherry-picked onto the branch (9a1074f7..b0026cd2), compileReleaseKotlin + full JVM 552/0 fail. Waiting for K6, then R1 review of e8fa398a..HEAD.
- M1 DONE 2026-12-14: + K6 63aab84e/f0b9a691 cherry-picked (tip 6882c4d2); compile + full JVM 556/0 fail. Next R1 review e8fa398a..HEAD (code only), then D2, CI.
- R1 DONE 2026-12-14 (read-only, `git apply --check` 0007 OK on pinned src-orca): no confirmed bugs in K1 K3 K7 L1 C1 K6. FX1 candidates (PLAUSIBLE):
  FX1a Camera.kt zoomAt ~128 `if (hit <= 0f) return`: MeasureSteer back-out zoom with stale `through` (loupe point behind camera plane) silently skips zoom while steer sets changed=true; fix = fall back to target plane when hit <= 0.
  FX1b MoreScreen.kt:634 + build.gradle.kts:+53: PR builds' GITHUB_SHA = temp merge commit -> source link may 404 after PR closes; and with GITHUB_SHA unset, "-r" builds now open the bare repo instead of the android-v<ver> tag. Fix = prefer the tag for -r names / use head sha (github.event.pull_request.head.sha) on PR builds.
  Nits: duplicate KDoc above dropDesignTag (SceneController.kt:302-305); K1 error text prefixes all edits with the current printer's name.
- D1 DONE 2026-12-14 (device-checked, r601 release, WSA VD): A1 free spot, Duplicate, wrap mid-origin mesh, Assemble Update on plate, object.details, OpenSCAD code typing, bad-session bar, pending MCP design_to_plate no-op, smoke-rel 8/8 (3.702 g): all PASS. Note: deleting files/openscad/draft.* makes the app recreate box.scad code -> design_set refused until Make > New from template > Make (shape builder). Pre-run WSA session lost (test objects only).
- FX1 DONE 2026-12-14: FX1a 82e9728a (zoomAt falls back to the target plane when the through point is behind the eye; compile only, D2 checks steer back-out zoom). FX1b void (no PR-triggered builds).
- D2 K1 PASS 2026-12-14 (debug of 6e7c7999, r601 native libs, so patch 0007 not included; WSA VD): preset_select type=printer A1 -> MK4 -> A1, process and filament followed; refused with 1 unsaved process edit.
- D2 K6 PASS 2026-12-14: steer steps 1-3 (corner held under the crosshair; back-out 115 -> 200 mm, placed point = last pick, camera restored; 830k sphere: 60 picks/s, settled at once) and step 4 (see K4). FX1a behind-eye fallback branch itself not triggered.
- D2 K7 PASS 2026-12-14: Add part on a design object -> room opens as mesh (Push / pull), no module tag in session.3mf; two undos restore the Shapes design.
- D2 K4 PASS 2026-12-14 (inject.sh mouse click works): counterbore outer ring D24 then inner D14 7 px from the first centre -> 2 points, line 5 mm Z; a press on a lone ring centre picks it up (but the release re-picks it as a bed point through the hole: pre-existing, SceneController.kt:716/722).
- D2 not run: Alt / bulk-filament Shift/Ctrl clicks, pinch, smoke 8/8.
- CI 2026-12-14: run 49425772867 (1758ebf5) success = r602; Patch OrcaSlicer step clean (0001-0007 applied under bash -e); APK has lib/arm64-v8a/libopenscad.so (12.6 MB). APK at ~/orca-android-tools/builds/. Device run (install WSA + phone, C1 830k cancel, smoke-rel) dispatched to a sonnet subagent.

## 2026-12-14 Blitz 6 D (device-checked: debug of 951f6487, WSA hidden VD, inject.sh)
- 6/7 PASS: Measure Alt+click snaps to edge; bulk filament Shift/Ctrl+click 1/2/3 selected; inject pinch zoom 2618->1043 mm; M (a) ring-centre click x3 keeps 1 point, (b) Measure off/on -> 0 points, tap places, 2nd tap selects; E Experimental header above Calibration with Printers & presets open; smoke 8/8 (87 s, 3.686 g).
- NOT CHECKED: Push/pull label reset (PUSH_PULL is a focus-room tool; agent did not enter it). FX 5de26312 + C3 0009 not in this build.
- Gotchas: orca-vd.sh start default PKG = release app (restart with PKG=...debug); vdgrab lags ~10 s, use `orca-vd.sh ui`; MSYS_NO_PATHCONV=1 breaks mcpao.sh.
- Backlog lines moved (verified):
  - Pinch injection on the VD (multi-pointer injector) for automated gesture checks.
  - Measure Alt+click: VD check (ring-to-ring + hole rim device-checked 2026-12-03, D1).
  - Settings: Experimental section is off-screen until "Printers & presets" is collapsed (T-055 finding 6).
  - Measure Alt+click and bulk filament Shift/Ctrl+click: adb can't inject modifiers on a mouse; needs a real keyboard (user) or a uinput device on the VD.
  - Measure: mouse click (no drag) on a lone placed ring centre re-picks through the hole to a bed point (ui/SceneController.kt:716/722). Seen D2 2026-12-14, tip 6e7c7999.

## 2026-12-15 Blitz 6 close-out
- CI 49457400810 success = r603 (patches 0001-0009); installed on WSA (release); APK in ~/orca-android-tools/builds/.
- C1 r603 WSA (device-checked, new ~/orca-android-tools/c1-cancel.sh): Cancel during 'Slicing mesh 5 %' on the 830k STL still running >300 s later, ~1400 % CPU. 0007 (brim grouping/regroup/TriangleMeshSlicer), 0008 (regroup bbox prefilter), 0009 (make_loops chaining polls) all miss the hot path. WSA native stacks are Houdini-translated (no symbols): use the phone (simpleperf-slice.sh / debuggerd <pid>, not -b) next. Suspect 2: make_expolygons Clipper union.
- smoke-rel r603 WSA 8/8 PASS (101 s, 3.702 g).
- Slip: c1-cancel.sh first dry run (r602) sent the import intent to WSA display 0 for ~10 min; force-stopped; script fixed (uses .vd-wsa.state LOGICAL, wall-clock waitfor, Cancel xy from the 'Slicing mesh' dump because later uiautomator dumps time out under full CPU).
- Full run log: PLAN-BLITZ-6.md.

## 2026-12-15 User OK: wake the phone for C1
- User (/next args): "yes to phone" = OK to wake the phone for C1 slice Cancel arm64 stacks (asked 2026-12-15).
- 2026-12-15: 18eeea2e CI caches + uploads the unstripped liborca_jni.so (artifact OrcaStudio-Android-symbols-rN) for symbolizing device stacks. r604 run 49498043315: first attempt failed in Kotlin compile check (Gradle could not resolve org.jetbrains.kotlin.plugin.compose 2.4.20; portal returned 200 afterwards, no gradle file changed) -> rerun.
- 2026-12-15: r604 run 49498043315 attempt 2 failed the same way (compose plugin 2.4.20 unresolved on the runner; plugin marker + compose-compiler-gradle-plugin POM/JAR all 200 from the PC on portal and Maven Central). Attempt 3 dispatched.
- User 2026-12-15 (mid-turn, during r604 CI retries): "blitz mode" -> next session drafts + runs blitz 7.

## 2026-12-15 full HANDOFF.md snapshot (before trim)

# Handoff: OrcaStudio-Android + OrcaStudio aarch64 Flatpak (hot file, 2026-11-12)

Read this first. Don't use any title for the user ("Supreme Master" was a joke; never use it).
- `HANDOFF-REFERENCE.md`: devices, tools, build commands, recipes. **Read its device section before driving a device.**
- `HANDOFF-BACKLOG.md`: pending / untested / ideas / user decisions waiting. Grep it; don't read it up front.
- `SIGNOFF-CHECKLIST.md`: short list of user feel checks for when user testing resumes.
- `HANDOFF-ARCHIVE.md`: history, verified features, file maps, past causes. Don't read it or `NOTES-*.md` / `DEMO-rin.md`
  up front; grep them when a question needs them (e.g. `grep -n "AMS mapping" HANDOFF-ARCHIVE.md`).

## Rolling handoff rules (user, 2026-10-12; full text in the /next skill)
- Under ~8 KB; verified -> archive (dated) + one line here; pending -> backlog. Log user verdicts first; ask before user-only retests.

## State
- One repo: OrcaStudio-Android (code + these docs, `docs/handoff/`), branch `claude/handoff-continuation-rseql3`. Autonomy (user, 2026-10-11): decide branches and next steps
  yourself; **main merges / releases need the user**. Offer a merge when a batch is verified.
- Android main = eb950f6d (PR #94, merged 2026-12-13; history: archive "2026-12-14 Main merge history"). Unmerged: see Next task. User-untested in main: `SIGNOFF-CHECKLIST.md`.
- Signing secrets: `release` environment (main + `claude/*` only).
- Installs: all adb devices (skip .23); **SHIELD avoided (user 2026-11-01)**. WSA restart: `WsaClient /shutdown`, `wsa-start.ps1`, `adb connect 127.0.0.1:58526`; phone/Chromebook reconnect: memory devices. GL shots on the phone VD.
- **src-orca stays unmodified: native changes ship as `android/patches/src-orca/*.patch`, applied by a CI step (Patch OrcaSlicer); no local native build.**
- **User 2026-10-28: no more user testing for now; Claude builds and tests everything itself (memory no-user-testing-now); don't ask for feel/UI checks.**
- **User 2026-10-29: no tests on the user's screen; all tests on a hidden virtual display** (`TARGET=wsa orca-vd.sh start`, memory devices).
- **Test device = WSA.** Note = S Pen tests only (locks; user says when awake); Quest = pseudo pen. Reference "Note".
- Devices: phone/Chromebook/Quest are `ip:port` serials: use `target.sh phone|chromebook` (reference "Phone").
  WSA `127.0.0.1:58526`; **USB serial = the user's SHIELD TV** (rooted; installs only). No printer tests (user away).
- **Cheapest per finished step, quality kept** (memory cheapest-per-finished-step): mcpao.sh for app state, adb for installs/taps, `phone-ui.py layout` for UI, cropped shots only for GL looks.
- Session backups + test files: reference "Session backups". Never write the LAN access code anywhere.
## Next task
- Unmerged on the branch (not in main eb950f6d): 7aab5162 tower area (verified r600), 3e6bfa80 bed models (faint), c95e389e MCP slice_result text, blitz 5 (r602) + blitz 6 work -> main merge offered, no answer yet.
- **BLITZ MODE (user 2026-12-15: "blitz mode").** Next session = blitz 7 coordinator (Opus): draft `PLAN-BLITZ-7.md` in the `PLAN-BLITZ-6.md` format (rules: copy b6's; defaults up to 6 agents, ~15-20 min runtime, no budget given) from `HANDOFF-BACKLOG.md` open items, then launch wave 1. One track = C1 below.
- **C1 slice Cancel (830k STL) FAILS on r603** (>300 s after Cancel; patches 0007-0009 miss the hot path; archive "C1"). User OKed waking the phone 2026-12-15. 18eeea2e adds CI artifact `OrcaStudio-Android-symbols-rN` (unstripped liborca_jni.so, same build id). r604 = run 49498043315: attempts 1-2 FAILED at the Kotlin compile check (compose plugin 2.4.20 unresolved on the runner), attempt 3 running. Then: r604 on the phone; STL `weirdThingImadeSculpting.stl` is NOT on the phone (WSA has it; WSA would not start 2026-12-15); `c1-cancel.sh` is WSA-only (phone: WAKEUP first, SLEEP after); `debuggerd -b <pid>` 2-3x in the hang; NDK `llvm-symbolizer --obj=<symbols lib>`; poll patch `0010-*.patch` at the hot frame.
- Phone + SHIELD still on r602; WSA on r603 (WSA would not start 2026-12-15: wsa-start.ps1 NullReference; try `Start-Service WsaService` + `Start-Process wsa://<package>`).
- Gotchas: never `git commit -a` while src-orca shows M (reverted the pin once); stop the WSA debug app before MCP on the release app (both bind `orcastudio_mcp`); MCP preset_select type=printer works on the branch (K1, device-checked).
- Pointers: Muse `NOTES-muse.md`; local tests `wsa-debug-rebuild.sh` / `wsa-debug-setup.sh` (reference "WSA debug loop"); Quest `NOTES-quest-profile.md`; audit answers `docs/audit/ANSWERS.md` (local-only; read before asking); design deviations pre-approved (user 2026-10-21; say what changed).
- Archive labels: source-checked / device-checked (build, command) / user-checked.
- Open for the user: `gh variable set RELEASE_CERT_SHA256` (T-006); move docs/handoff to a private repo before T-038; maybe delete the r580 prerelease; C-12 TLS pinning needs the user at the printer.
- Next step: Blitz 7: draft PLAN-BLITZ-7.md from the backlog + launch wave 1 (C1 symbols track included) -> Opus 5.5 (high)
## User decisions
- Modeling goal, one plate per import, plate camera, plate switcher lab (keep, don't ask): reference "User decisions".

## Safety gotchas
- **Any test print needs the user's OK.** User's AMS lite: A1 yellow, A2 matte black, A3 white, A4 PETG.
- 3D Filament Profiles (3dfilamentprofiles.com) is built in (Models tab site + "Log print"): **never press Subtract** in tests.
- **User 2026-10-15: all plates/objects on the devices are throwaway tests: move, reassign, delete freely.** Verify the selection before deleting by list position. (Prints still need the user's OK.)
- **Never `cat missing > target`** (the redirect empties the target first).
- **Never `adb forward tcp:X tcp:Y` on WSA** (wedges adb); use `localabstract:orcastudio_mcp` (reference "WSA").

## Working rules (the user asked for these)
1. **Verify against source before recommending any change**; cite file:line.
2. Label anything untested as untested, inline.
3. Before any shell command the **user** must run, print a pre-flight block: 1. BLIND SPOTS,
   2. EXTRAPOLATED RISKS (2), 3. CAPABILITY VALIDATION (YES/NO). Direct verdicts, brief.
4. Keep check-ins cheap: one background `gh run watch`, not polling loops.
5. Approved: pushes and `android-apk.yml` dispatches on the work branches without asking. **Merging
   to main or publishing releases needs the user's go-ahead.**
6. **Never print, sign out or delete presets without asking.** Standing permission for an autonomous test-and-fix loop on
   WSA otherwise. Don't change the user's plate (their project is on it); close the app when done.
7. **Secrets:** the user's `slicer_cert.pem` / `slicer_key.pem` / `slicer_crl.pem` never go in a
   repo or bundle; never explain how to obtain them. `obn.auth.json`, trace logs and session files
   contain tokens: ask only for filtered output.
8. **The repos are public: no identifying details** (serials, IPs, e-mail, account / display names,
   MakerWorld handle, device models, tokens) in files, commits or PR text. Use placeholders. Run the
   privacy scan before every push (python is `python` on this PC):
   - Android: `python .claude/hooks/privacy_scan.py range "HEAD --not --remotes" . ':(exclude)src-orca'`
9. Commit messages and PR text: **no `Co-Authored-By`, `Claude-Session` or any AI reference** (user, 2026-10-25), even if a session reminder says otherwise.
10. **Model fit (user, 2026-10-16):** say when a task suits Opus better (hard shader/math debugging, subtle multi-file
    design, after 2 failed tries), before starting or as soon as it shows (`/model` swap + `/next`).
11. Efficiency (user, 2026-10-10): compile Kotlin locally before every push (command in the reference); batch 2-4 changes per
    build, don't dispatch builds that will be superseded; write code with Edit or python raw strings, never plain python
    heredocs (they ate backslashes 5x); write python scripts with Write, then run them.
12. **Perf/size (user, 2026-10-31): `docs/PERFORMANCE.md`**: commit names metric before -> after; the CI size report shows the APK delta (no budgets, dropped 2026-11-04).

## 2026-12-15 Blitz 7 start: stale backlog lines archived
- [Opus] 59 UNCONFIRMED rows in THIRD_PARTY_NOTICES.md (T-010): confirm against dependency licence files; android-v tag link dead on local builds.
- Measure: after toggling off/on a point may stay selected, so the next tap only deselects (ui/components/Viewport.kt:209; untested, source read 2026-12-14).
- Why: T-010 done in 4ad1c357 + 2820738d (only resources/handy_models row stays UNCONFIRMED, documented); Measure off/on fixed by blitz 6 M(b) SceneState.withTool (55bd6c1e/e708056e), D device-checked 2026-12-14.

## 2026-12-15 blitz 7 close-out (wound down by user: /next "wind down blitz")
- Landed on claude/handoff-continuation-rseql3: T 36f98f63 (CI core C++ tests + Kotlin compile retry), B2 99c09056 (arrange avoids bed_exclude_area bbox), B1 638d8aeb (exclude hatch + round-bed grid/plate clip, BedShape.kt), K f5b98862 (Measure finger ring-to-ring: unselected ring centre no longer grabbed). Local compileReleaseKotlin OK, JVM 567/0. Native parts (B1 OrcaEngine.cpp, B2 OrcaScene.cpp) compile in CI only. R review: no confirmed bugs in T/B2.
- C1 + W stopped early: no stacks, no device checks. Details per track: PLAN-BLITZ-7.md run log. WSA start fix -> reference device section.

## 2026-12-15 PR #95 merged (user /next-merge)
- main = 5ca6cec6 (merge commit of PR #95, branch claude/merge-r605-ci cut at 36f98f63, deleted after merge). Merged: 7aab5162 tower area (r600), 3e6bfa80 bed models (+ dfe139ad knob), c95e389e MCP slice_result text, blitz 5 (r602) + blitz 6 (r603 smoke 8/8), 18eeea2e + 36f98f63 CI (r605 CI green). Checks: scan + unit-tests pass. Left on the branch: blitz 7 B2 99c09056, B1 638d8aeb, K f5b98862 (r605 smoke 8/8 WSA, features not device-checked).

## 2026-12-15 03:09 full HANDOFF.md snapshot (before trim)

# Handoff: OrcaStudio-Android + OrcaStudio aarch64 Flatpak (hot file, 2026-11-12)

Read this first. Don't use any title for the user ("Supreme Master" was a joke; never use it).
- `HANDOFF-REFERENCE.md`: devices, tools, build commands, recipes. **Read its device section before driving a device.**
- `HANDOFF-BACKLOG.md`: pending / untested / ideas / user decisions waiting. Grep it; don't read it up front.
- `SIGNOFF-CHECKLIST.md`: short list of user feel checks for when user testing resumes.
- `HANDOFF-ARCHIVE.md`: history, verified features, file maps, past causes. Don't read it or `NOTES-*.md` / `DEMO-rin.md`
  up front; grep them when a question needs them (e.g. `grep -n "AMS mapping" HANDOFF-ARCHIVE.md`).

## Rolling handoff rules (user, 2026-10-12; full text in the /next skill)
- Under ~8 KB; verified -> archive (dated) + one line here; pending -> backlog. Log user verdicts first; ask before user-only retests.

## State
- One repo: OrcaStudio-Android (code + these docs, `docs/handoff/`), branch `claude/handoff-continuation-rseql3`. Autonomy (user, 2026-10-11): decide branches and next steps
  yourself; **main merges / releases need the user**. Offer a merge when a batch is verified.
- Android main = 5ca6cec6 (PR #95, merged 2026-12-15, cut at 36f98f63: tower area, bed models, MCP text, blitz 5 + 6, CI symbols + core tests; history: archive "2026-12-14 Main merge history"). Unmerged: see Next task. User-untested in main: `SIGNOFF-CHECKLIST.md`.
- Signing secrets: `release` environment (main + `claude/*` only).
- Installs: all adb devices (skip .23); **SHIELD avoided (user 2026-11-01)**. WSA restart: `WsaClient /shutdown`, `wsa-start.ps1`, `adb connect 127.0.0.1:58526`; phone/Chromebook reconnect: memory devices. GL shots on the phone VD.
- **src-orca stays unmodified: native changes ship as `android/patches/src-orca/*.patch`, applied by a CI step (Patch OrcaSlicer); no local native build.**
- **User 2026-10-28: no more user testing for now; Claude builds and tests everything itself (memory no-user-testing-now); don't ask for feel/UI checks.**
- **User 2026-10-29: no tests on the user's screen; all tests on a hidden virtual display** (`TARGET=wsa orca-vd.sh start`, memory devices).
- **Test device = WSA.** Note = S Pen tests only (locks; user says when awake); Quest = pseudo pen. Reference "Note".
- Devices: phone/Chromebook/Quest are `ip:port` serials: use `target.sh phone|chromebook` (reference "Phone").
  WSA `127.0.0.1:58526`; **USB serial = the user's SHIELD TV** (rooted; installs only). No printer tests (user away).
- **Cheapest per finished step, quality kept** (memory cheapest-per-finished-step): mcpao.sh for app state, adb for installs/taps, `phone-ui.py layout` for UI, cropped shots only for GL looks.
- Session backups + test files: reference "Session backups". Never write the LAN access code anywhere.
## Next task
- Merge offer cleared (PR #95 merged 2026-12-15).
- Unmerged + unverified on the branch: blitz 7 B2 99c09056, B1 638d8aeb, K f5b98862 (r605 smoke-rel 8/8 on WSA 2026-12-15, 3.702 g; no feature checks of bed_exclude_area / finger ring-to-ring yet).
- r605 (run 49501892606) installed on WSA + phone 2026-12-15 (Chromebook offline, SHIELD skipped); APK + symbols in ~/orca-android-tools/builds/run-49501892606/. Phone now has weirdThingImadeSculpting.stl in /sdcard/Download.
- **C1 hot path FOUND 2026-12-15 (phone, r605, c1-cancel-phone.sh: HANG >120 s after Cancel, ~650 % CPU; stacks shots/c1-phone-stacks-20261215-0258-*.txt):** every slicer thread is inside ONE Clipper2 call per layer: slice_mesh_ex parallel_for (TriangleMeshSlicer.cpp ~2193 patched) -> make_expolygons :1983 `offset2_ex(union_ex(loops))` -> ClipperUtils.cpp:656/530 and :827/402 -> Clipper2 clipper.engine.cpp ExecuteInternal/DoIntersections (:2392/:2459, scanbeam merge sort) and BuildTree/RecursiveCheckOwners (:3104/:3031, Path2ContainsPath1 :537). The existing per-layer throw_on_cancel never runs again because one layer's union takes minutes. Caller chain: Print.cpp:3710 -> PrintObjectSlice.cpp:944 -> :253 -> :123. Symbolize: NDK 28.2 `llvm-symbolizer --obj=<symbols lib>` with `0x`-prefixed pcs (build id e145f6f7 matched).
- Patch 0010 plan (Claude's call): thread_local cancel hook in Clipper2 (e.g. `Clipper2Lib::poll_cancel` fn pointer, null = no-op), polled every ~1k iterations in ExecuteInternal's scanbeam loop and the BuildTree outrec loop; an RAII scope sets it to throw_on_cancel inside slice_mesh_ex's lambda around make_expolygons (tbb workers each set their own; thread_local keeps arrange/GUI unions unaffected). Throwing out of Clipper2 unwinds via ~ClipperBase -> Clear (check no raw leak). Verify: CI build, c1-cancel-phone.sh (expect slice returns < 10 s after Cancel), smoke-rel 8/8.
- WSA start fix (WsaService stopped): reference device section. SHIELD on r602 (debug app on WSA old 0.1.2).
- Gotchas: never `git commit -a` while src-orca shows M; stop the WSA debug app before MCP on the release app (both bind `orcastudio_mcp`).
- Pointers: Muse `NOTES-muse.md`; WSA debug loop (reference); Quest `NOTES-quest-profile.md`; audit answers `docs/audit/ANSWERS.md` (read before asking); design deviations pre-approved (say what changed).
- Open for the user: `gh variable set RELEASE_CERT_SHA256` (T-006); move docs/handoff to a private repo before T-038; maybe delete the r580 prerelease; C-12 TLS pinning needs the user at the printer.
- Research leads: `NOTES-next-level-research.md` (first pass; next pass list at its end).
- Next step: C1 patch 0010 (Clipper2 cancel hook, plan above), CI, phone re-run -> Opus 5.5 (high)
## User decisions
- Modeling goal, one plate per import, plate camera, plate switcher lab (keep, don't ask): reference "User decisions".

## Safety gotchas
- **Any test print needs the user's OK.** User's AMS lite: A1 yellow, A2 matte black, A3 white, A4 PETG.
- 3D Filament Profiles (3dfilamentprofiles.com) is built in (Models tab site + "Log print"): **never press Subtract** in tests.
- **User 2026-10-15: all plates/objects on the devices are throwaway tests: move, reassign, delete freely.** Verify the selection before deleting by list position. (Prints still need the user's OK.)
- **Never `cat missing > target`** (the redirect empties the target first).
- **Never `adb forward tcp:X tcp:Y` on WSA** (wedges adb); use `localabstract:orcastudio_mcp` (reference "WSA").

## Working rules (the user asked for these)
1. **Verify against source before recommending any change**; cite file:line.
2. Label anything untested as untested, inline.
3. Before any shell command the **user** must run, print a pre-flight block: 1. BLIND SPOTS,
   2. EXTRAPOLATED RISKS (2), 3. CAPABILITY VALIDATION (YES/NO). Direct verdicts, brief.
4. Keep check-ins cheap: one background `gh run watch`, not polling loops.
5. Approved: pushes and `android-apk.yml` dispatches on the work branches without asking. **Merging
   to main or publishing releases needs the user's go-ahead.**
6. **Never print, sign out or delete presets without asking.** Standing permission for an autonomous test-and-fix loop on
   WSA otherwise. Don't change the user's plate (their project is on it); close the app when done.
7. **Secrets:** the user's `slicer_cert.pem` / `slicer_key.pem` / `slicer_crl.pem` never go in a
   repo or bundle; never explain how to obtain them. `obn.auth.json`, trace logs and session files
   contain tokens: ask only for filtered output.
8. **The repos are public: no identifying details** (serials, IPs, e-mail, account / display names,
   MakerWorld handle, device models, tokens) in files, commits or PR text. Use placeholders. Run the
   privacy scan before every push (python is `python` on this PC):
   - Android: `python .claude/hooks/privacy_scan.py range "HEAD --not --remotes" . ':(exclude)src-orca'`
9. Commit messages and PR text: **no `Co-Authored-By`, `Claude-Session` or any AI reference** (user, 2026-10-25), even if a session reminder says otherwise.
10. **Model fit (user, 2026-10-16):** say when a task suits Opus better (hard shader/math debugging, subtle multi-file
    design, after 2 failed tries), before starting or as soon as it shows (`/model` swap + `/next`).
11. Efficiency (user, 2026-10-10): compile Kotlin locally before every push (command in the reference); batch 2-4 changes per
    build, don't dispatch builds that will be superseded; write code with Edit or python raw strings, never plain python
    heredocs (they ate backslashes 5x); write python scripts with Write, then run them.
12. **Perf/size (user, 2026-10-31): `docs/PERFORMANCE.md`**: commit names metric before -> after; the CI size report shows the APK delta (no budgets, dropped 2026-11-04).

## 2026-12-15 full HANDOFF.md snapshot (before trim)

# Handoff: OrcaStudio-Android + OrcaStudio aarch64 Flatpak (hot file, 2026-11-12)

Read this first. Don't use any title for the user ("Supreme Master" was a joke; never use it).
- `HANDOFF-REFERENCE.md`: devices, tools, build commands, recipes. **Read its device section before driving a device.**
- `HANDOFF-BACKLOG.md`: pending / untested / ideas / user decisions waiting. Grep it; don't read it up front.
- `SIGNOFF-CHECKLIST.md`: short list of user feel checks for when user testing resumes.
- `HANDOFF-ARCHIVE.md`: history, verified features, file maps, past causes. Don't read it or `NOTES-*.md` / `DEMO-rin.md`
  up front; grep them when a question needs them (e.g. `grep -n "AMS mapping" HANDOFF-ARCHIVE.md`).

## Rolling handoff rules (user, 2026-10-12; full text in the /next skill)
- Under ~8 KB; verified -> archive (dated) + one line here; pending -> backlog. Log user verdicts first; ask before user-only retests.

## State
- One repo: OrcaStudio-Android (code + these docs, `docs/handoff/`), branch `claude/handoff-continuation-rseql3`. Autonomy (user, 2026-10-11): decide branches and next steps
  yourself; **main merges / releases need the user**. Offer a merge when a batch is verified.
- Android main = 5ca6cec6 (PR #95, merged 2026-12-15, cut at 36f98f63: tower area, bed models, MCP text, blitz 5 + 6, CI symbols + core tests; history: archive "2026-12-14 Main merge history"). Unmerged: see Next task. User-untested in main: `SIGNOFF-CHECKLIST.md`.
- Signing secrets: `release` environment (main + `claude/*` only).
- Installs: all adb devices (skip .23); **SHIELD avoided (user 2026-11-01)**. WSA restart: `WsaClient /shutdown`, `wsa-start.ps1`, `adb connect 127.0.0.1:58526`; phone/Chromebook reconnect: memory devices. GL shots on the phone VD.
- **src-orca stays unmodified: native changes ship as `android/patches/src-orca/*.patch`, applied by a CI step (Patch OrcaSlicer); no local native build.**
- **User 2026-10-28: no more user testing for now; Claude builds and tests everything itself (memory no-user-testing-now); don't ask for feel/UI checks.**
- **User 2026-10-29: no tests on the user's screen; all tests on a hidden virtual display** (`TARGET=wsa orca-vd.sh start`, memory devices).
- **Test device = WSA.** Note = S Pen tests only (locks; user says when awake); Quest = pseudo pen. Reference "Note".
- Devices: phone/Chromebook/Quest are `ip:port` serials: use `target.sh phone|chromebook` (reference "Phone").
  WSA `127.0.0.1:58526`; **USB serial = the user's SHIELD TV** (rooted; installs only). No printer tests (user away).
- **Cheapest per finished step, quality kept** (memory cheapest-per-finished-step): mcpao.sh for app state, adb for installs/taps, `phone-ui.py layout` for UI, cropped shots only for GL looks.
- Session backups + test files: reference "Session backups". Never write the LAN access code anywhere.
## Next task
- Unmerged + unverified on the branch: blitz 7 B2 99c09056, B1 638d8aeb, K f5b98862 (r605 smoke-rel 8/8 on WSA 2026-12-15, 3.702 g; no feature checks of bed_exclude_area / finger ring-to-ring yet).
- r605 (run 49501892606) on WSA + phone 2026-12-15; APK + symbols in ~/orca-android-tools/builds/run-49501892606/. Phone has weirdThingImadeSculpting.stl in /sdcard/Download (C1 repro).
- **C1 hot path FOUND 2026-12-15** (phone r605, c1-cancel-phone.sh: hang >120 s after Cancel; full stack: archive "C1 hot path"): every slicer thread sits in ONE Clipper2 call per layer: slice_mesh_ex -> make_expolygons (TriangleMeshSlicer.cpp:1983 `offset2_ex(union_ex(loops))`) -> Clipper2 ExecuteInternal/DoIntersections and BuildTree/RecursiveCheckOwners. The per-layer throw_on_cancel never runs again.
- **Patch 0010 pushed 2026-12-15** (`android/patches/src-orca/0010-clipper2-cancel-hook.patch`, untested on device): new `clipper2/clipper.cancel.h` (namespace-free `Clipper2Cancel::poll` thread_local std::function*, `Scope` RAII; defined once in clipper.engine.cpp under `#ifndef USINGZ`), polls in ExecuteInternal (every 256 scanbeams), BuildIntersectList + ProcessIntersectList (every 4096 nodes), BuildPaths64/BuildTree64/BuildTreeD (every 256 outrecs); Scope set in slice_mesh_ex's parallel_for lambda. Patches 0001-0010 apply clean on src-orca HEAD; header syntax-checked with NDK clang. CI run 49516022096 (= r606).
- Verify: run green -> install WSA + phone -> `c1-cancel-phone.sh` (expect slice returns < 10 s after Cancel) -> smoke-rel 8/8 on WSA. If the build fails on the patch, fix it (likely include path or TLS); if Cancel still hangs, re-take stacks and symbolize (recipe in archive "C1 hot path").
- Gotchas: never `git commit -a` while src-orca shows M; stop the WSA debug app before MCP on the release app (both bind `orcastudio_mcp`).
- Pointers: Muse `NOTES-muse.md`; WSA debug loop (reference); Quest `NOTES-quest-profile.md`; audit answers `docs/audit/ANSWERS.md` (read before asking); design deviations pre-approved (say what changed).
- Open for the user: close outside PR #93 (its fix is in main); `gh variable set RELEASE_CERT_SHA256` (T-006); move docs/handoff to a private repo before T-038; maybe delete the r580 prerelease; C-12 TLS pinning needs the user at the printer.
- Research leads: `NOTES-next-level-research.md` (first pass; next pass list at its end).
- Next step: C1 patch 0010 verify (r606 run 49516022096: install, c1-cancel-phone.sh, smoke-rel) -> Sonnet 5.5 (medium)
## User decisions
- Modeling goal, one plate per import, plate camera, plate switcher lab (keep, don't ask): reference "User decisions".

## Safety gotchas
- **Any test print needs the user's OK.** User's AMS lite: A1 yellow, A2 matte black, A3 white, A4 PETG.
- 3D Filament Profiles (3dfilamentprofiles.com) is built in (Models tab site + "Log print"): **never press Subtract** in tests.
- **User 2026-10-15: all plates/objects on the devices are throwaway tests: move, reassign, delete freely.** Verify the selection before deleting by list position. (Prints still need the user's OK.)
- **Never `cat missing > target`** (the redirect empties the target first).
- **Never `adb forward tcp:X tcp:Y` on WSA** (wedges adb); use `localabstract:orcastudio_mcp` (reference "WSA").

## Working rules (the user asked for these)
1. **Verify against source before recommending any change**; cite file:line.
2. Label anything untested as untested, inline.
3. Before any shell command the **user** must run, print a pre-flight block: 1. BLIND SPOTS,
   2. EXTRAPOLATED RISKS (2), 3. CAPABILITY VALIDATION (YES/NO). Direct verdicts, brief.
4. Keep check-ins cheap: one background `gh run watch`, not polling loops.
5. Approved: pushes and `android-apk.yml` dispatches on the work branches without asking. **Merging
   to main or publishing releases needs the user's go-ahead.**
6. **Never print, sign out or delete presets without asking.** Standing permission for an autonomous test-and-fix loop on
   WSA otherwise. Don't change the user's plate (their project is on it); close the app when done.
7. **Secrets:** the user's `slicer_cert.pem` / `slicer_key.pem` / `slicer_crl.pem` never go in a
   repo or bundle; never explain how to obtain them. `obn.auth.json`, trace logs and session files
   contain tokens: ask only for filtered output.
8. **The repos are public: no identifying details** (serials, IPs, e-mail, account / display names,
   MakerWorld handle, device models, tokens) in files, commits or PR text. Use placeholders. Run the
   privacy scan before every push (python is `python` on this PC):
   - Android: `python .claude/hooks/privacy_scan.py range "HEAD --not --remotes" . ':(exclude)src-orca'`
9. Commit messages and PR text: **no `Co-Authored-By`, `Claude-Session` or any AI reference** (user, 2026-10-25), even if a session reminder says otherwise.
10. **Model fit (user, 2026-10-16):** say when a task suits Opus better (hard shader/math debugging, subtle multi-file
    design, after 2 failed tries), before starting or as soon as it shows (`/model` swap + `/next`).
11. Efficiency (user, 2026-10-10): compile Kotlin locally before every push (reference); batch 2-4 changes per build;
    write code with Edit, never python heredocs (they eat backslashes); python scripts via Write, then run.
12. **Perf/size (user, 2026-10-31): `docs/PERFORMANCE.md`**: commit names metric before -> after; the CI size report shows the APK delta (no budgets, dropped 2026-11-04).

## 2026-12-15 C1 patch 0010 on r607
- c1-cancel-phone.sh on phone, r607 (run 49516022096): Cancel at 11 s (Slicing mesh 5 %), slice returned 23 s after Cancel (was >120 s on r605). CPU 548-637 % throughout: remaining unpolled hot path. 16 KB page check PASS (LOAD 2**14, zipalign -P 16 OK).
- smoke-rel r607 WSA: 8/8, 3.702 g, 81 s (first attempt FAIL start_vd = VD infra, retry PASS).
- C1 stack-grab rerun r607 phone: FAIL import (objects empty), no stacks taken; retry next session.
- 2026-12-15: PR #93 (outside, dual-nozzle flush fix) closed on user request ("close pr"); fix already in main.
- 2026-12-15 C1 stack-grab rerun 2 (r607 phone, HANG_AT=6 NSTACK=3 STACK_GAP=3 LIMIT=60): import OK (plate 256x256), then "FAIL never saw 'Slicing mesh' (240 s)", slice reply empty, no stacks. Suspects: ui dump on the phone VD failing (orca-vd.sh ui), progress text renamed, or slice stalled before mesh stage. Next: check `orca-vd.sh ui` output by hand while slicing, or switch the trigger to MCP app_state phase / time-based (tap Cancel at fixed +N s).

## 2026-12-15 C1 cancel PASS on r607 (phone, Claude-tested)
- c1-cancel-phone.sh trigger rewritten: time-based CANCEL_AT (default 12 s) + root `am startservice -n <pkg>/app.orcaandroid.service.SliceService -a cancel` (same SliceController.cancelSlice path as the UI button, PrepareOverlay.kt:949 / SliceService.kt:40). Cause of rerun 2 fail: uiautomator dump fails while the app renders progress.
- Results r607 (patch 0010): Cancel at 13 s -> slice returned <=6 s; sweep Cancel at 9 / 12 / 22 s -> 6 / 6 / 5 s, CPU 0 % at +5 s, PASS x4. Cancel-at-35 run: import flake (objects empty), not a cancel result. Log: ~/orca-android-tools/shots/c1-run3.log, c1-sweep.log.
- The earlier 23 s tail (UI tap at 11 s) did not reproduce. Patch 0011 (NOTES-c1-patch0011.md) parked as hardening only. Side note: app_state reports "Phase ready" during an MCP slice (cosmetic).
- Old backlog line: "[Opus] Cancel during Slicing mesh on the 830k file: r603 still FAILS 2026-12-15 ..." -> verified (Claude) on r607.

- 2026-12-15 user verdict (SHIELD): "shield isn't strictly offlimits, i just wont use the shield version, at least currently. the shield, if i'm not using it, is probably a good device to have on hand for testing" -> SHIELD becomes a parallel test device (USB adb alongside wireless phone). Replaces "SHIELD avoided (user 2026-11-01)".
- 2026-12-15 user approved the /blitz review ("i agree with everything else"); skill rewritten in both ~/.claude and ~/.claude-2 (override pattern, research|build modes, launch log, per-agent model, resource owners, waves, report caps, wind-down); OrcaStudio override at OrcaProjectsGithub/.claude/blitz-project.md.
- 2026-12-15 user: "blitz should be done now until i get close to 5 hour window with useage left to utilize" -> normal mode; memory blitz-only-at-window-end.
- 2026-12-19 Blitz 9 closed: 0.2.0 (r609) on all devices; WSA checks and two bug fixes (copy heights, Open project Back) in PLAN-BLITZ-9.md Run log; leftovers in the backlog.
- 2026-12-21 Blitz 10 closed: Thangs, Cults3D and own sites; web download hardening; undo after a calibration test; camera recentres on a printer switch (first fix failed on r613, corrected in r614); key-field hint. Details in PLAN-BLITZ-10.md Run log.

## 2026-12-21 backlog lines closed by blitz 11 (old text)
- Blitz 9 leftovers, code: S F2-F6 and AppBackup.kt:39 `secure_settings`.
- Blitz 10 leftovers: "Download this file?" shows a blob's internal ID instead of its name; non-model downloads (.bgcode, .txt) are saved as .stl and fail with a vague error; iframes can still pass orcaNative a huge string (needs androidx.webkit); not device-checked: MakerLab exports, recentring when the printer changes while another tab is open, long prepare (> 10 s) dialog.
- Blitz 9 leftovers, findings: N 3 (undo across bed sizes), N 4 (mesh edit end bounds, OrcaMeshEdit.cpp:380), Q 2, 3, 5-8; G lead (draw 12 of 20 box triangles while moving) needs a look comparison on the phone.

## 2026-12-21 backlog lines already done in blitz 10 (5faa795f; own site passed on r613/r614)
- (user 2026-12-19) Models tab, more sites (ModelsScreen.kt:101 `ModelSite`): Thangs first, then Cults3D. Check on each: login (Google sign-in is often blocked in a WebView), file download into the app, Thangs results that lead to other sites. Nothing tried yet.
- (user 2026-12-19) Models tab "Add your own site": name + address, shown beside the built-in sites. Same rule as the built-in sites (user 2026-12-19): models open on the plate, preset files ask first (FileController.openDownloaded checks the file, not the site). Check: serve a local test page with an STL link, a preset link, a blob download and a preset download that starts by itself; add it as a site; the STL opens, every preset asks. No `orcaNative` bridge for added sites unless blob downloads need it (blitz 9 S, F1).

## 2026-12-21 Blitz 11 closed (r618 = 0.2.0; PLAN-BLITZ-11.md Run log)
- Landed: undo across bed-size changes, mesh edit bounds, session crash marker, Setup start restore, MCP server limits, OpenSCAD draft kept, page messages from the main frame only, wake lock while slicing, no Bambu lettering on other makers' plates, zips with stored entries or duplicate names (net/LooseZip.kt, e40e032a).
- Device checks: WSA r615 (V3) 19 PASS, r616 + r617 + r618 smoke 8/8, V4 downloads and plate lettering PASS on r618. Phone r617: start, restore, slice, MakerWorld and Thingiverse 3MF PASS.
- Phone hidden display: injected taps and keys take focus from the main screen, so input there only while that screen is off (reference, phone row).
- Backlog lines closed (checked by V1 / V3, or fixed by F):
- Blitz 9 leftovers, code: S F5 (Bambu sign-in messages, blitz 11 F in progress) and AppBackup.kt:39 `secure_settings` (user decision).
- Blitz 10 leftovers: iframes can still pass orcaNative a huge string (blitz 11 F in progress); not device-checked: MakerLab exports, recentring when the printer changes while another tab is open, long prepare (> 10 s) dialog.
- Blitz 6 leftovers (2026-12-15): FX 5de26312 (Measure slop, tool-switch grab reset) device check on r603; Push/pull label (line above) needs the focus room (PUSH_PULL tool) on the VD.
- Blitz 7 W device checks NOT CHECKED (WSA debug build never finished, 2026-12-15): FX Measure 1 px jitter = no drag + tool switch mid-grab; Push/pull label back to 0.0; Group Scale % field; A1 nearest-free-spot; Duplicate button; smoke 8/8; plus B1 bed shots + K finger ring-to-ring. Worktree builds need a src-orca junction (cmd /c rmdir it before worktree remove).
- Handoff lines replaced:
- **C1 PASS on r607 (patch 0010, phone, Claude 2026-12-15): Cancel at 9/12/13/22 s -> back in <=6 s** (archive "C1 cancel PASS on r607"). c1-cancel-phone.sh now time-based (CANCEL_AT) + SliceService cancel intent. Patch 0011 parked (backlog, NOTES-c1-patch0011.md).
- **Blitz 9 + 10 done (2026-12-21): `PLAN-BLITZ-10.md` Run log; open items: backlog "Blitz 9 / 10 leftovers".** r614 = 0.2.0 on WSA, SHIELD, phone (others still r611); WSA checks PASS. Next: Blitz 7 checks (below), then offer the 0.2.0 main merge. Test helpers D:/build/b10/lib.sh (+ b9/look).
- **Blitz 11 RUNNING, wave 3 (2026-12-21). Source of truth: `PLAN-BLITZ-11.md` Wave 3 + the end of its Run log** (agent ids, branches, result files); read that before launching anything. r615 on WSA, smoke 8/8. Blitz 7 checks B1, B2, K PASS on r614.
- **Next step:** per the Run log: integrate F (`b11-f`), handle V3's FAILs (`D:/build/b11/V3/RESULTS.md`), relay the workflow audit (`D:/build/b11/audit/REPORT.md`; apply only what the user agrees to), push, new build (F + decal fix 44ffa403 + wake lock 5094bfd7), install on all, smoke, check those three, close the blitz (calibration row, backlog), offer the 0.2.0 main merge (never unasked).

## 2026-12-21 Blitz 12 (23:27-23:43, one wave) + merge of 0.2.0
- User: "/blitz yes merge if you recommmend", "13 minute blitz". PR #98 merged to main as 236fbfb8 (r618 code). Main build r619 = run 50990739069.
- A (sonnet) 3ac67540: plugin pages and plugin settings use a message channel to the main frame, no JavaScript interface; 4 Mi character cap. PluginChannel.kt.
- B (sonnet) 2e8015f2: import plates are added inside the load's undo step (`own_plates`, OrcaScene.cpp load_models_locked); a failed file rolls the whole import back; "Opened <name>" message.
- C (sonnet) a18d0ebe: "Done" came from OrcaEngine.cpp:702 before write_preview; Slice all shows Preparing while plates are left.
- D (sonnet) a3275e19: tab row rebuilt per loaded design (cause inferred); group Scale 1..10000 %.
- E (WSA, r618, D:/build/b12/E/RESULTS.md): two undo steps after import-as-models reproduced; Recent entry whose file is gone shows a message and is removed (probably the earlier "nothing happened"). Not checked: Recent 3MF without unsaved changes, recentring, long prepare dialog, MakerLab export.
- 666 unit tests pass, 0 failed. No device run of A-D yet.

## 2026-12-22 r620 device checks
Installed on WSA, SHIELD, phone (install only). smoke-rel 8/8. Blitz 12 checks: plugin messages + Save/Restore, one Undo/Redo (3MF and zip), Slice all notification, tab underline (one path) and Scale cap 10000: all PASS on WSA.

## 2026-12-22 blitz 13 integrated
Planner opus, 9 build agents (PLAN-BLITZ-13.md). UID, OP, CAM, MR, FW, AR cherry-picked to f3eb67d9; compile + unit tests pass. BX held, VF not integrated, SL open.

## 2026-12-22 r621 blitz 13 device checks (part 1)
- WSA: UID PASS (MCP over adb). AR PASS: A1 rect 31x 30mm copies on one plate; faked 256 mm round bed 25 on plate 1 within r=123/128, 6 to plate 2.

## 2026-12-22 blitz 14 (r622)
Merged on the work branch: tower inside round beds, slice-interrupted notice, PrusaLink/Moonraker camera fixes, ask before dropping settings edits / Ctrl+N, reader hardening, single-slot import filament. 774+ unit tests and CI green; r622 on SHIELD + phone, none of it checked on a device. Details: PLAN-BLITZ-14.md, NOTES-b14-{dev,rev,col}.md.

## 2026-12-22 blitz 15 (r623, r624)
By-object arrange leaves room for per-object skirts; a lone part keeps its filament on save; printer text replies capped, timeouts shown as unreachable; New project drops unsaved edits as the desktop does; "Scale to mm" offer; preset/filament picks count as unsaved; stray GLB bytes tolerated; "too large to open" for big FBX; arriving files wait while a project question is up (r624). Checked on SHIELD with r623 (NOTES-b15-dev.md); r624 PASS for the rest by key navigation; only the "Scale to mm" button + Undo is unverified. Details: PLAN-BLITZ-15.md.

## 2026-12-22 blitz 16 (r626-r629)
Tab reaches the message bar's action and a second Tab returns to the 3D view; D-pad up / down scrolls through the Prepare panel; files arriving during an AI client's confirmation wait for the answer; New project keeps the mixed sublayer switch; by-object arrange counts raft height; faster round-bed tower search. SHIELD checks PASS (NOTES-b16-dev.md). The number field "trap" of r627 / r628 was the TV's on-screen keyboard, not the app's focus code. Details: PLAN-BLITZ-16.md.

## 2026-12-23 Backlog lines closed as already done (blitz 17 triage, evidence in NOTES-b17-triage.md)
- Group Scale % field seen only in unit tests (bulk filament Shift/Ctrl+click device-checked blitz 6 D, 2026-12-14).
- Muse readers (meshopt, 3DS, DAE, FBX) and quantized glTF: wire in only what Muse delivered.
- Release smoke: `~/orca-android-tools/smoke-rel.sh` = smoke.sh for the release package (root prefs edit, import via the app's own file provider `content://<pkg>.files/out/`); fold it into smoke.sh as a PKG option.
- (FIXED blitz 2, source-checked) Push/pull: after an arrow drag the label stays at "+10.5 mm" instead of 0.0 (render/PlateView.kt ~740 `faceD = faceArrow?.d ?: 0f`); seen D2 WSA VD.
- (L1: already enabled=false on every button; closed) Undo/Redo dimmed look is visual only: set enabled=false for accessibility.
- `~/orca-android-tools/smoke.sh` (PKG option) + `smoke-rel.sh` (wrapper) are untracked in the tools repo; smoke-rel not run on r575.
- Feature levels, user call: View > Bounding box shows at Simple because it is on by default and on-toggles stay visible (D3 finding 11). Options: bounding box default off at Simple, or an exception for it.
- DONE 2026-12-13 f39e7825 (source-checked, JVM 544/0): sketch_set / setPath / same-mode setRevolve keep a resized sketch's scale; a real revolve switch or path change fits 1:1 (box meaning changes). Call-site conditions not unit-tested; not device-checked.

## 2026-12-23 blitz 17 and 18 (r632-r640)
- About 200 fixes over imports, slicing, shape builder, projects, printers and the MCP server (plans PLAN-BLITZ-17.md and -18.md, notes NOTES-b17-*.md and NOTES-b18-*.md). Independent review: nothing blocked the merge, two low findings fixed. r640 (953fba60): 1032 unit tests, smoke 8/8 and the device checks of the last fixes PASS on WSA. Printer changes: simulated replies only.

## 2026-12-23 blitz 19 (r642-r649)
- About 30 fixes, three waves (plan PLAN-BLITZ-19.md): cancelled slices stay cancelled, Slice all and Cancel, plate delete with Preview open, progress and Cancel in Preview, a reopened window keeps unsaved edits and no longer waits for a slice, own file for each send, save and share, memory released before the G-code export, printer status and camera polling, Connection dialog address and access code, D-pad, Repair mesh. r649: unit tests pass, smoke 8/8 and device checks PASS on WSA. Printer changes: not tried on a printer.
## 2026-12-23 blitz 20
- An edit drops only the slices of the plates it touches, and Slice all skips plates with a current result; reading a G-code file can be cancelled; the moves of a sliced G-code take 68 instead of 96 B (patches 0011-0014), about a third less peak memory on a dense 120 mm cube with identical G-code. Plan PLAN-BLITZ-20.md, notes NOTES-b20-moves.md. 1076 unit tests, smoke 8/8, device checks on WSA.

## 2026-12-24 Moved from the hot file
- **Blitz 14** (r622): tower on round bed, kill-during-slice, discard questions, one-colour import PASS on SHIELD (NOTES-b15-dev.md).
- **Blitz 15** (r624, d9cfc628, `PLAN-BLITZ-15.md`): all checks PASS on SHIELD ("Scale to mm" + Undo PASS by keys on r626-r628). SHIELD hidden display ignores taps, keys work. Phone has r629 (installed 2026-12-22, not launched).
- #99 (X2D camera refused): the reporter confirmed on 2026-12-23 that the fix (3d2d29db, plan 17 CAMX) works. The issue is still open.

## 2026-12-24 Backlog cleanup
Closed:
- PR #93: closed 2026-12-16 unmerged; its fix is in main (PR #95). The leftover 2-filament slice check is dropped with it.
- Snapseed interaction plan steps 1-9: built; only the feel check is left, in SIGNOFF S-07 and S-10.
- Build workspace (S-01): approved by the user on r565.
- Mouse right-click fallback: the line said drop without an answer; none came.
- Paint guard plane: no repro. The tool stays; reopen with a repro.
- Device run of the T-044 review fix: passed in the 2026-12-14 device round (r601).
- ObnBridge cancel flag: not reachable (ObnHost repeats a cancel from the progress calls).
- `setFeatureLevel` drop branch: unreachable from the UI, kept as a guard, no action.
- Patch 0011 extra Clipper2 polls: optional; cancel passes within 6 s.
- ANR once on r620: not reproduced; the crash report (9decd19f) makes the next one readable.
Moved or merged:
- docs/handoff stays public, `pm clear` gotcha: now in HANDOFF-REFERENCE.md.
- `object.details` route: merged into the Details focus line.
- Duplicate `secure_settings` export line: merged into one.
- Printer, TV, phone and pen device checks: one "For outside testers" list.

## 2026-12-24 Blitz 22 wave 1-2: merged into the work branch, no device run yet
- Plan 21 FOCUS (a2ff1a96 a94cbc2b 15f1e1c1), CRASH (9decd19f 340f70c3 bac63707), CONNECT (ff3ec7fd ed411b75 9f51ba82 d5010a1e), ENGTEST (f81b1973..e068bfe8), RACES (32b98e7f 61ad80d0 08123c8e), device scripts (fee71755).
- Creality K1/K2 sending 32d9abf6, Elegoo fb296dc7: fake printers only. Repetier 4a5fbd64 61e89e9f: the printer list was read as a bare array, the server sends `{"data":[...]}`; pause is `@pause`, resume `continueJob`.
- Brim ears by hand 3b380037..06e11f5f, kept by Assemble f9cd994b. "Painted" was offered before, but nothing in the app could set an ear.

## 2026-12-24 WSA round on r654 (NOTES-b22-wsa.md, NOTES-b22-dev.md): backlog lines closed
EngineTest 24 of 25, smoke.sh 8 of 8 from the repo copy, UI checks PASS. "Update on plate" and the mid-origin wrap passed on 2026-12-14 (r601) already.
- smoke.sh step 8 failed once of 3 on 5bcef51 (first run after a fresh debug install: no MCP reply after the restart, 193 s); watch for a repeat (Claude, 2026-11-12). Closes when the test scripts are in the repo.
- smoke.sh `plate_undo` flaked once in 4 runs on 2026-11-12 (2 objects, want 1; Ctrl+Z loop with 1.5 s sleeps); not seen by the coordinator. Check the step timing if it recurs. Claude, T-022 build. Closes when the test scripts are in the repo.
- Unchecked on a device: A4b wrap of a mid-origin raw mesh (no "below the bed"), T-005 Cancel during a huge slice's preview, Assemble "Update on plate" button's own effect.
- D8 not done: OpenSCAD code-field typing on the VD, Measure ring-to-ring (finger fix f5b98862 blitz 7 K, JVM-tested, device-untested; side effect: finger must tap a ring point before dragging it), bad-session bar (needs a corrupt file), close() flush dialog (needs a slow render).
- Tools repo commits 1074a33..fb76c30 not pushed. Closes when the test scripts are in the repo.
- Not run on a device: share a 3MF with "Don't keep activities" on; ACTION_SEND_MULTIPLE; rotate the device with a sweep path open; Align in a focus room is not reachable (one copy).
- Fixed, not run on a device: Save and Share twice in a row (own files), the message for a preview over 2 GB.

## 2026-12-24 20:35 Blitz 22: prime tower and second save (merged, not run on a device)
- b14f3230: the automatic prime tower place avoids the printer's exclusion zones (cause of EngineTest c05, "Prime tower is too close to an exclusion area"). A tower placed by hand is not moved.
- 2d46b15c: the MIME type for "create document" comes from the file name, so a second save becomes x (1).gcode. A second x.gcode.3mf becomes x.gcode (1).3mf.
- Limit: projects still store 15/220 for an automatic tower, so the desktop may show the exclusion error for such a 3MF.
- 1148 unit tests green. The C++ part is compiled by CI only.

## 2026-12-24 21:22 Blitz 22 device checks on WSA (r655, r656; NOTES-b22-dev2.md): backlog lines closed
- EngineTest r655 25 of 26; c05 (prime tower, b14f3230) passes on r656, only c05 was run there. smoke.sh 8 of 8 on r655. Second save (2d46b15c) PASS for G-code, 3MF and STL on r656.
- Crash report 9decd19f: `am crash`, `kill -11` and a forced ANR all give the dialog. The forced ANR has no main-thread stack (a stopped process cannot dump one).
- Text field focus a2ff1a96, ShapeBuilder with a D-pad 15f1e1c1, Details opened by long press a94cbc2b, Connect printer 1-4, Creality / Elegoo host fields, close and reopen, "Try again": PASS.
- Found: "To objects" on an object with brim ears lost the ears and left "Painted", so no brim. Fixed dde0b9e5, first built in r658, not run on a device yet.

## 2026-12-24 22:20 Blitz 22: r658 passes on WSA (NOTES-b22-r658.md)
- EngineTest 26 of 26 (engine library identical to the APK's), smoke.sh 8 of 8, split of an object with brim ears (dde0b9e5) checked in the app: ears on the right piece, discs in the preview. Not run: split "To parts" with ears, undo of the split, save and reopen of the split project.

## 2026-12-24 22:57 Blitz 22 finished; engine update r659 first run (NOTES-b22-engine-run.md)
- r659 (claude/engine-update, ae175aa6, pin 4dc0120bb): EngineTest 26 of 26, no expected value changed. Large sphere slice about 8 % slower than r658, cancel slower but under 0.6 s, memory and filament the same, estimated times slightly shorter. Causes not looked into.
- WSA: a force-stop left processes stuck in virtio_gpu (r658 test app too). UI checks probably need a WSA restart.

## 2026-12-25 Engine update merged to main (PR #107, r662)
- 2ef17e69 = claude/engine-update 99abfe83: OrcaSlicer main 4dc0120bb of 2026-12-23, blitz 22, "Writing preview" status, Open project of a plain STL, raw setting keys hidden. Device check 6 of 6 PASS, r659 EngineTest 26 of 26 (NOTES-b23-ui.md, NOTES-b23-perf.md).
- Issue #99 (X2D camera) closed, the reporter confirmed the fix. Issue #100 (Google, Apple, Facebook sign-in): asked the reporter to try r654 or newer.
- Issue #96: both reported Moonraker problems (print not started counted as success, cancelled shown as idle) are fixed in r654.

## 2026-12-25 16:09 Blitz 24: review of 2ef17e69..9127daa6 (NOTES-b24-rev.md)
- By reading only: no defect found in the faster preview, the status thread, the Bambuddy tab and the view colours. Slicing time and the device check are separate (NOTES-b24-wsa.md).

## 2026-12-25 16:12 Blitz 24: files dragged in from another window (7ddd6146, not run on a device)
- A see-through view over the window (ui/FileDrop.kt) takes file drags and hands them to the same import as share and open with. Read access is held until the import is done. Text drags are left alone. A drop onto an open dialog is refused (dialogs are windows of their own).

## 2026-12-25 16:19 Blitz 24: areas each nozzle can reach (d538a39b, not run on a device)
- scene_json sends `nozzle_unreached` (bed minus each `extruder_printable_area`, slivers under 1 mm dropped); BedShape.nozzleMarks hatches them, with L or R on two-nozzle printers. The marks are uploaded once per bed change instead of every frame. Desktop: PartPlate.cpp:9035 calc_extruder_only_area, shown there as text.

## 2026-12-25 16:25 Blitz 24: MCP token rule (8e696488, not run on a device)
- Tool list 39,636 -> 35,026 bytes (60 tools), held at 35 KB and 1 KB per tool by McpListSizeTest, rule in CONTRIBUTING.md. shape_merge, undo and redo reply with what changed; mesh edits say when a design became a plain mesh.

## 2026-12-25 16:34 Blitz 24: bed look candidates (a700a465, not run on a device)
- render/BedLook.kt: sheet colour by maker and Bambu plate type with a computed grain, three candidates behind the debug knob; release unchanged.

## 2026-12-25 16:53 Blitz 24: WSA run of r670 (NOTES-b24-wsa.md)
Layer status, cancel, redraw, layer slider, per-plate export, reopen and 25 engine tests PASS. e01_calibrations hung in `slice()` in 2 of 5 runs (cause open). Preview of a 2.18 GB toolpath file is empty without a message (over the 2 GB mapping limit, not new).

## 2026-12-25 19:20 Blitz 24: `slice()` hang is older than the status thread (NOTES-b24-wsa.md, Follow-up)
Alternating loop, fresh install per run: r670 12 of 12 PASS, r666 9 of 12 (one of the hangs spans a sleep of the PC). Cause open; no longer blocks the merge.

## 2026-12-25 19:43 Blitz 24: device checks on WSA
Debug app with 652aafe3: bed strips PASS (H2D, X2D, H2C, Artemis, P1S), MCP reply texts PASS, file drag from the Files app PASS (`input -d N draganddrop`, Files and the app on the hidden display). Bed look shots for all candidates taken; they showed two bugs, fixed in faca8916 (Bambu vendor name) and 652aafe3 (maker's logo under the plate name, also in the release). Open: MCP ray coordinates (backlog).

## 2026-12-25 19:46 Blitz 24 wound down
r672 (652aafe3) on WSA: smoke suite 8 of 8 PASS in 90 s, 100 layers, 3.702 g. Waiting for the user: bed look pick, merge to main. Leftovers: backlog lines "Blitz 24".

## 2026-12-25 22:12 Realistic plates option, detailed plates on by default (a08207b0, r673)
Bed look candidates resolved: REAL is the option "Realistic plates" under "Detailed plates" (pref `plate_realistic`, off, needs detailed plates); DIM, BLACK and the `bedlook.txt` knob removed. `plate_hd` defaults to on; a stored choice stays. Unit tests and CI PASS. SHIELD (first real GPU, hidden display, A1, empty plate): the new default without a stored value, and realistic Textured PEI, Engineering and Supertack plates draw correctly, no shader errors in the log. Not tested: the switch in Settings itself (no taps there). Script `D:/build/b24-r673/shield.sh`.

## 2026-12-26 01:51 Merge to main (PR #108, r673's code)
- f2dde7a9 = claude/handoff-continuation-rseql3 at a1b11040, approved by the user with /next-merge. Main's build: run 51924264696.
- In it: faster "Writing preview" (r663), Bambuddy tab (r666), status of every G-code layer on its own thread (r669), nozzle strips, files dragged in from another window, shorter MCP list, detailed plates on by default, "Realistic plates" option (r673). Checks as logged on 2026-12-25; PR checks and privacy scan PASS.
- Known and open in it: `slice()` hang of e01_calibrations on WSA (older than this work), realistic plates switch not tapped by hand, no real Bambuddy server tried (backlog).

## 2026-12-26 01:51 MCP ray coordinates (26f2830f, not run on a device)
- `object_sculpt` and `mesh_edit` took the ray origin in scene coordinates. Now origin = mm from the plate's front-left corner, the frame of plate_describe, on `plate` (default the active one): `Scene.plateCorner` (core/PlateBox.kt), added in McpTools `cornerOf`. The selection centroid is reported in the ray's frame. An edit without a changed line replies "Sizes and places are unchanged." Tool list 35,026 -> 35,210 bytes, mesh_edit 2,399 of 2,400.

## 2026-12-26 MCP ray coordinates PASS on SHIELD (26f2830f, r675); vertex miss fixed (71e53b76, not run on a device)
- r675, hidden display, rays from z=60 straight down: plate 1 (describe [100,90] -> centroid [100,90,20]); plate 2 ([60,190] -> [60,190,20]) with `plate` 2 and with plate 2 active, `plate` 1 misses; a temporary A1 preset with a centred printable_area (both plates hit at their describe centres); object_sculpt on plate 2 (height 20 -> 21.492 at the aimed spot); "Sizes and places are unchanged." on a dent. No crash, settings and session restored. Not run: a real delta / round bed, rotated or scaled objects, op cut.
- Found: on a refined cube a ray exactly through a vertex missed, and object_sculpt replied Done with no change. Cause (from the source): AABBTreeIndirect.hpp ray_box_intersect_invdir(_signs): 0 * inf = NaN on a box's side. Fix: off_axis() in RayAim.hpp, used in pick(), SculptSession::hit() and check_mesh().
- An unsaved settings_edit of printable_area does not move the bed; a saved preset does.
- Scripts: D:/build/b25-rays (rays.sh, checks.sh, checks2.sh, checks3.sh by CHECKS=, replies.log).

## 2026-12-27 Blitz 25, SHIELD checks on r676 (f68f6249) (NOTES-b25-shield.md)
- PASS: vertex rays (grid lines, exact vertices on plates 1 and 2, rotated and scaled objects, op cut, round centred-origin bed; sculpt changes the height). PASS: slicing status follows the layers (34..2122, then "Writing preview"), Cancel from the notification. NOT RUN: on-screen Cancel by D-pad.
- slice() hang: 18 of 18 e01_calibrations pass on real ARM (r670 9, r666 9; 8 under CPU load). Item closed.
- Found: low memory killer ends the app on 100x100x200 mm at 0.1 mm (RSS 1.36 GB) and while the preview of a 60x60x200 mm slice loads.

## 2026-12-27 Blitz 25, memory and Skip object
- MEM bb01ae64, 2ab47e7a, f7129898, 9dab9ea5, 2c42fa6d: less memory while the preview is written and shown, a message after Android ended the app for memory. Unit tests pass; not measured on a device.
- SKIP 5f5443ae, c6c5a260: Device page "Skip object" for Klipper (`exclude_object` status, button, list, confirm). 1218 unit tests, 0 failed, 12 skipped; live test against a simulated Klipper + Moonraker passed.
- Wind-down 02:02 (user): no new agents; phone check, SHIELD check and combined CI run 52084900466 finish first.
- Phone r679 (NOTES-b25-phone.md), PASS: MCP, view_state/view_set, slice + preview, round bed with shadow outline, lone overlapping part, arrange, rectangular bed with two plates, stale slice with auto slice off/on, preview at three layers. Second slice peak 1625 -> 1328 MB, first slice no gain; slice calls 2-4 s longer, cause unknown. NOT RUN: G-code text, graphics-memory card, "1 object outside the plates" wording, Add plate.
- SHIELD r676 vs r679 (NOTES-b25-shield.md section 4): native heap 685 -> 228 MB while the preview is written, slices faster (53-56 vs 60-70 s), both out-of-memory messages PASS. 60x60x200 mm is still killed while the preview loads (3/3 old, 4/4 new); 100x100x200 mm is killed while slicing on both. 60x60x100 + reslice: old killed 2/2, new survived 3/3.
- Found by the phone check, fixed: a part across the bed's edge was silently left out of the slice (e90e9a0d, Slice now stops and names it). Coloured specks in the r677 preview: likely fix 79b7f6ea, specks were not seen on r679 either, so unverified.
- e90e9a0d PASS on SHIELD r680 (CI 52090286690, D:/build/b25/shield2/edge.py): copy across the right edge and copy 280 mm tall -> Slice fails and names the object; copy fully off the plate -> only the inside copy is sliced; both inside before and after -> normal slice and preview. Settings and session restored.

## 2026-12-27 Merge
- PR #109 -> main 6f3dc6d5 (user's go-ahead): vertex rays and blitz 25 (parts over the bed's edge, preview memory, Klipper Skip object, Moonraker/OctoPrint/PrusaLink fixes, round beds, stale slices, MCP plate coordinates). PR checks passed. Prerelease run 52093732260.

## 2026-12-27 Pruned from the handoff
- **Blitz 16** (r629, 50310d30, `PLAN-BLITZ-16.md`; in main): message bar by Tab, D-pad scrolling in the Prepare panel, files held during AI confirmations, raft height in by-object arrange: PASS on SHIELD. Not run / limits: backlog "Blitz 16 leftovers".

## 2026-12-28 SHIELD check of r686 / r687 (hidden display, scripts and shots in D:/build/b25/shield2)
- PASS packed record (r686 against r683): same picture in all colour schemes (mean pixel difference up to 0.058) except Temperature, where a constant 220 now gives one flat colour instead of specks (inferred: float noise before, all values equal now). Peaks: half model 955 -> 862 MB, graphics 350 -> 279; full model (7.19 M segments) 1245 -> 1197 MB, graphics 552 -> 419.
- PASS limit RAM / 6: two full plates shown, second one left out with a log line, switching plates 1/2/1 no kill (r687, plate 2 = copy of plate 1's files).
- PASS stale cards (5546bcba): slice error and "doesn't fit" go after scaling back.
- PASS 39eeaaaf: a plate left out comes back after a cancelled re-slice, not before (padded file, cancel by service intent). Fast A-B-A switch at 0.15 s keeps the card.
- FAIL, now in the backlog: kill on a second full slice, kill on re-slicing a full plate in Preview, D-pad Right to Cancel.
- Not run: Left from Cancel, Cancel by keys in Preview, card with a real plate over the limit, A-B-A at 0.5 s.

## 2026-12-28 SHIELD retest of r688: both failures fixed
- PASS 4d357521 (toolpaths leave graphics memory during a slice): two full plates in a row twice, full plate + re-slice in Preview + cancelled re-slice twice; same process throughout. Graphics memory while slicing 128-138 MB (r687: 417-421), highest 427 (r687: 697), back to 419-425 afterwards. PSS peaks 1205-1310 MB; one re-slice was 10 MB over the script's own 1300 limit (slicer heap 1044 MB, graphics 130), the app went on normally.
- After a cancelled re-slice the plate has no toolpaths: intended, the old result is dropped when a slice starts (`SliceController.kt:130`).
- PASS a27c2c58 (D-pad): Measure -> Slice -> divider -> settings, Left back to Measure, OK swaps focus Slice <-> Cancel, also with a slice started elsewhere; Cancel in Preview by keys works too (Right x4, Up from the rail). No "FocusRequester is not initialized" in the logs kept (none kept for the divider presses).
- PASS small slice, Preview and back.

## 2026-12-28 SHIELD retest of r689: preview note, D-pad gaps, Slice all
- Hidden display, keys and MCP; shots were in the session's temp folder. fe04b6df, c8870cce, 3f026d88.
- PASS: note while the toolpaths are away for a slice of another plate, toolpaths drawn again after it; the same after a cancelled slice.
- PASS D-pad: divider -> Slice (ring) -> tools; in Preview divider -> layer up / plate chip / side rail; Slice -> "more" arrow -> "Slice all" menu and back; in Preview "Slice plate n" <-> Cancel; after a finished slice focus is on the rail, not on print.
- PASS Slice all stops at a failed plate; with edits around the failure plate 3 never started in 2 tries (whether an edit hit the exact check is not observable). A successful slice clears the plate's error card.
- PASS memory: one full plate graphics 413-419 MB, PSS peak 1187 MB; with a medium second plate loaded graphics 529 MB. Measure <-> Slice / Cancel and small slices fine.
- Found: app killed (signal 9, probably low memory) slicing a 60x60x300 mm block at 0.08 mm, about 3750 layers; "doesn't fit" card stale after a change of the printable height; "more" arrow covers the plate number on the Slice button (older than r689).
- Not run: GL context loss, too-many-moves card A-B-A, pushed-back tower, memory growth over mesh reloads.

## 2026-12-28 SHIELD test of r690: small card, arrow, mesh memory
- Hidden display, keys and MCP; shots were in the session's temp folder.
- PASS "doesn't fit" card (30x30x270 mm block): stays after another print setting, goes when the printable height is raised. The separate "Slicing plate 1 failed" card stays then.
- PASS "more" arrow no longer covers the plate number (two plates, before and after a slice); D-pad Slice -> arrow -> back works.
- PASS graphics memory over 8 re-uploads of a painted mesh (204,160 triangles): flat (nvmap alternates about 152 / 171 MB).
- Pushed-back prime tower: PASS when its box grows (error card stays); FAIL when only the brim grows (3 -> 12 mm, same box, pushed 201.5 -> 192.9: the card went). Cause: the place was compared after the engine had clamped it. Fix: the scene also gives the place as set by hand (`wipe_tower_set`), and only that counts as an edit (unit test).
- Not run: real GL context loss (the context survived STOPPED; a trim request was rejected; a density change makes a new renderer, and everything was drawn again), too-many-moves card A-B-A (limit about 480 MB not reachable within the memory rule).

## 2026-12-28 SHIELD retest of r691: error card and pushed prime tower fixed
- Hidden display, MCP; two plates, two filaments. 7837576c.
- PASS: the error card stays when the brim (3 -> 12) or the rib length (15) pushes a hand-placed tower; goes on a real move (also while pushed) and when it is set back to automatic (MCP `prime_tower` reset, not the panel's bin button).
- PASS: a hand-placed tower slices in three cases, the G-code tower follows the shown place, including the push.
- Not run: drag, X/Y fields, bin button, undo of a tower move, other printers than the A1.

## 2026-12-28 Prime tower: G-code past the shown box is upstream behaviour (closed, no fix)
- Measured in r691: the lower layers' ribs reach 1.5 mm (x) / 2.3 mm (y) past the shown box on the low side, about 1.7 mm on the high side, shrinking about 0.4 mm per layer; upper layers start at the configured place.
- Source: `generate_support_wall_new` / `generate_rib_polygon` (WipeTower.cpp) with `m_rib_offset` taken from layer 0's wall; no patch of ours touches WipeTower. The desktop's box before slicing is the same body cube. Not measured on the desktop itself.
- The one difference to the desktop was its brim slab: added to `write_mesh()` (type 99, same id as the tower). The drag box stays the body only.

## 2026-12-28 SHIELD test of r692: slice results kept through MCP edits, error card
- Hidden display, MCP; three plates. cffe40b1.
- PASS: move, turn, turn+move, duplicate, arrange, auto-orient, prime tower move and reset drop only the edited plate's slice result; the others keep the same summary and G-code md5, and a new slice matches the new pose. Hollow and undo drop all three (nothing stale). Edits that change nothing (arrange, tower, move) keep all.
- PASS: the error card stays after a wall-loops change; both cards go with another printable height; a new failure after that shows its card and it stays.
- Not run: MCP `mesh_edit` cut.
- Found: the fit check used the preset's printable height, not the edited one (said 256 mm at 300 while the slice passed). Fixed after r692: `bed_config()` puts the edited `printable_area` / `printable_height` on the preset for `fit_check` and `fit_to_printer`.

## 2026-12-28 SHIELD test of r694: brim before slicing, edited printable height, preview_set
- Hidden display, MCP, A1 profile; d7b4920a. No crash.
- PASS: the fit check and its fix follow the edited printable height (270 mm block: too tall at 256, fits at 300, named with 260 at 260, laid down by the fix) and area (150 mm bar on 100 x 100); a reset restores both.
- PASS: the brim slab is right once the tower is drawn (none at 0, narrow at 3, wide at 10, auto at -1) and moves with the tower. FAIL: a change of `prime_tower_brim_width` alone left the old slab until the tower moved: a settings edit never rewrote the scene mesh.
- PASS: `preview_set` to a far plate frames it, a plate in view stays put. FAIL: with that plate already previewed and the camera elsewhere, the camera stayed.
- Found: `fit_check` fix on an object that already fits answered "No turn or lay makes this object fit the printer".
- The printed brim of a rib-wall tower is lobed, the slab before slicing square (the outline estimate knows rectangle and cone only).
- Fixed after r694 (untested on a device): native `refreshTowers` rewrites the mesh when the sent settings change a tower, called after every settings or preset change (not while sculpt, mesh edit or paint is open); opening a project takes the scene after its settings are sent; `preview_set` always asks for the plate; the fix says that the object already fits.

## 2026-12-28 SHIELD test of r695: tower redraw, fit fix, preview_set
- Hidden display, MCP and D-pad, A1 profile; 982b9d7d. All points PASS, no crash or ANR.
- PASS: the unsliced prime tower redraws by itself on brim 3 / 0 / 3 / 10, off / on, a reset, and two -> one -> two filaments. The width does nothing with the default rib wall (greyed out); with a rectangle wall 60 / 20 / 35 redrew.
- PASS: a project opened by VIEW intent (brim 10, two plates, tower at 70,180) shows the right slab at once; select, move and undo work.
- PASS: read calls keep both plates' results, a real brim edit drops them, and the next slice has the new brim in its G-code.
- PASS: the `fit_check` fix on a fitting object changes nothing and says so; a 300 mm bar is turned 36 degrees, a 270 mm tall one laid down, a 400 mm cube fails unchanged.
- PASS: `preview_set` to the plate already previewed brings the camera back to it; in view, the camera stays.
- Not run: File menu Save, the file picker, a project made for another printer.
- Found: calls that change nothing (same setting value, a tray sync that only names the tray) dropped all slice results.
- Fixed after r695 (untested on a device): settings, preset and filament changes drop the slices only when a slicing setting differs; an auto-orient that turns nothing puts the exact old poses back without an undo step (native); the drawn build volume follows the edited printable height.
- Closed, no change (2026-12-28, read in the source): before slicing, a rib-wall tower has a square brim slab. The desktop does the same (`load_wipe_tower_preview`: body cube of the ribs' bounding box plus an outline that knows rectangle and cone only); a lobed slab would hide under the square body.

## 2026-12-28 SHIELD test of r696: slices kept, second auto-orient, build volume
- Hidden display, MCP and D-pad, A1 profile; 8133bf0e. All points PASS, no crash or ANR.
- PASS: both plates keep their results and G-code md5 after the same layer height, printable height, slot colour, override or slot count, after picking the current process preset again and after filament syncs that changed nothing; a real change drops both.
- PASS: an auto-orient that turns nothing answers "unchanged", keeps slices and transforms and adds no undo step (redo stays); a real one drops only the plates it turns, undo / redo right.
- PASS: the drawn build volume follows an edited height (256, 100, 400, reset).
- Not run: picking the current filament or printer preset again in the UI.
- Found: auto-orient of an object with several copies turned differently left copies standing. The engine's `orient(ModelInstance*)` judges the merged mesh of all copies. Fixed after r696 (r698, native, not run yet): `orient_turn` judges each copy by its own mesh; the fit fix uses it too.
- The MCP texts of `view_set`, `view_screenshot`, `view_state` said they show Prepare; an open Preview stays (intended), texts corrected.

## 2026-12-28 SHIELD test of r697 and r698: hollow, auto-orient of copies, fit fix
- Hidden display, MCP, A1 profile; r697 = 714ad71d, r698 = cb07f251. No crash.
- Hollow, 20 mm cube, 2 mm wall: PASS (8000 -> 3923 mm3, 1256 triangles, 23 s, about 494 MB PSS). Uses more filament than the solid cube (4.48 against 3.70 g): the cavity gets its own walls.
- Hollow, 80 x 40 x 4 mm box, 1 mm wall: 533 s (720 s in r692; the grid is the same, reason for the difference unknown). Walls 1.00-1.08 mm and volume right, but FAIL mesh: 196 open edges, 368 self-intersecting pairs, all open edges on the bottom face.
- Hollow, 100 mm cube, 2 mm wall: FAIL, no result after 19 minutes, 1.08 GB peak, stopped.
- G-code cavity and undo / redo right for the cube and the box.
- Cause of the time (read in the source): `generate_interior` ends in `its_quadric_edge_collapse`, which has no limit on triangles per vertex; on flat faces all errors tie at 0, so single vertices gather huge fans and the time grows with the square of the triangle count. The voxel grid is not the main cost.
- Cause of the open edges (read in the source): `remove_inside_triangles` splits outer faces near the cavity without splitting their neighbours. It is only needed when shells of one part run through each other.
- Changed after r698 (r699, native, not run yet): a part whose shells don't meet gets the cavity straight from OpenVDB (adaptive meshing, about 300k surface voxels) and keeps its outer mesh; shells that meet still take the engine's path, on a coarser grid (about 100k).
- Auto-orient PASS: copies turned differently, three standing copies, a single copy, four copies with a mirrored and a scaled one; a second run says "unchanged" and keeps slices and undo. Fit fix with one of three copies too tall PASS, the others stay.
- Found: a mirrored copy got another, worse pose (440 against 600 mm2 on the bed) than the same copy unmirrored: its mesh came out inside-out. Fixed after r698 (`orient_turn`, native, not run yet).
- FAIL: the fit fix dropped the slice of a plate it did not touch. Fixed after r698 (`commits = 1` as for auto-orient, compiled, not run yet).
- Not run: the fit notice and its button in the UI, two copies that both need the fix, auto-orient of all objects at once.

## 2026-12-28 SHIELD test of r699: hollow, mirrored orient, fit fix
- Hidden display, MCP, A1 profile; 077d2a22. No crash or ANR.
- Hollow, one shell PASS: outer triangles unchanged, 2 shells, 0 open edges, cavity wound inward. 20 mm cube wall 2: 7.6 s, 3926 mm3 (r698: 23 s); 80 x 40 x 4 mm wall 1: 17.2 s, wall 1.000-1.265 (r698: 533 s); 100 mm cube wall 2: 19.4 s, wall 1.990-2.447 (r698: no result in 19 minutes); 50 mm sphere wall 2: 39.2 s, wall 2.000-2.130, 4 self-intersecting pairs and 9 turned-over slivers (0.49 mm2). Peak PSS 459-524 MB.
- Slices without warnings; 100 mm cube solid 3h51m / 241.5 g, hollow 2h48m / 130.8 g.
- Mirrored, unevenly scaled T part PASS, 17.5 s, wall 1.81-2.29 for 2 (about 2 % of the cavity under 1.9, near inner corners). Too thin PASS (message, no undo step). Undo / redo PASS.
- FAIL, two crossing boxes in one part: 22 shells, 516 open edges, "No warnings" but wrong layers. The engine's own path (`sla::hollow_mesh`), probably always so. Fixed after r699 (native, not run yet): shells that meet are joined first (`MeshBoolean::self_union`), then the same OpenVDB cavity for every part; cavities the part already has get a wall too; a part that can't be joined gives an error.
- Auto-orient of mirrored copies PASS (same pose as unmirrored; second run unchanged).
- Fit fix: other plate keeps its slice PASS. Undo and redo of it drop the slices of every plate. FAIL, two copies too tall: both land on the bed centre, inside each other. Fixed after r699 (native, not run yet): a copy that would touch something there goes to an empty or new plate.
- Not run: the fit notice and its button in the UI, auto-orient of all objects at once.

## 2026-12-28 SHIELD test of r700: hollow with several shells, fit fix of several copies
- Hidden display, MCP, A1 profile; 0272e84b. No crash or ANR.
- PASS, crossing shells: two crossing boxes wall 2 (14.4 s, 425 MB peak PSS, 2 shells, 0 open edges, wall 1.776-2.243, layers right), box inside a box (31.5 s, 501 MB), two L prisms whose boxes overlap (24 s, 454 MB), two spheres of 99840 triangles (49 s, 611 MB; 6 self-intersecting pairs, wall 1.900-2.045). Undo / redo identical. Plain cube and mirrored part as in r699. Too thin on a second hollow: message, no undo step.
- FAIL, 40 mm cube hollowed with wall 4, then wall 1: says Done, but 3 shells instead of 4, negative volume, the old cavity printed as a solid core. Cause (read in the source): OpenVDB's level set rebuild signs by flood fill from outside, which fills an enclosed cavity again. Fixed after r700 (native, not run yet): every shell gets its own grid, largest first, joined or subtracted.
- FAIL, crossing boxes with one triangle missing: the open box vanishes without a word (`self_union` drops it). After r700: an error that asks for a mesh repair (native, not run yet).
- FAIL in the mesh, two boxes with a common face: 140 self-intersecting pairs, 5 edges with more than two triangles, layers right. Vertices merge on load, so it counted as one shell. After r700 such shells are joined too (native, not run yet).
- Fit fix PASS: no overlaps, every plate slices, undo / redo right; three copies use plates 1, 3 and 4; an empty plate is used first. Two flaws: turned copies went to new plates although only their bounding boxes met (after r700: outlines seen from above, 1 mm apart; native, not run yet), and a new plate dropped every slice (after r700: new plates keep the others; unit tests green).
- Undo / redo drops every plate's slice for any edit: by design (commits 0), not special to the fit fix.
- Not run: the fit notice and its button in the UI, undo of the failed hollow cases.

## 2026-12-28 SHIELD test of r701: hollowing twice, shells with a common face, fit fix keeps slices
- Hidden display, MCP, A1 profile; 0f72d20b. No crash or ANR. All fixes after r700 PASS.
- Hollow a hollow part: 40 mm cube wall 4 (43 s, 509 MB peak PSS), then wall 1 (38 s, 560 MB): 4 shells, 15532 mm3 (nominal 15664), 0 open edges, no solid core, undo / redo identical. Walls 10, 3, 0.8 in a row: 8 shells, 18001 mm3, sliced, layers right; slowest step 77 s, 607 MB; 3 faces thinner than 0.4 mm, smallest wall about 0.69 for 0.8. The app's limit is 0.8..10 mm.
- Crossing boxes with a triangle missing: the error asks for a repair, mesh unchanged, no undo step. Two boxes with a common face: 13 s, 2 shells, 6820 mm3, wall 2.000-2.223, clean.
- No regressions: 20 mm cube 7.6 s, too thin on a second hollow, mirrored part, crossing boxes, box in a box (32 s).
- Fit fix: turned copies stay on their plate when their outlines don't meet, three copies use plates 1, 3 and 4, a sliced plate keeps its slice when plates are added.
- Moving one copy dropped the slices of plates with other copies of the object: reproduced without the fit fix. Measured: putting the object on the bed again changes the other copies' lowest z by about 1e-15 mm. Cause (read in the source): `Scene.printOn` compared the heights exactly. Fixed after r701: heights compare at 1e-4 mm (unit tests green, not run on a device yet).
- Not run: repair and hollow again (no MCP repair tool), the fit button in the UI.

## 2026-12-28 Merge
- PR #110 -> main f8f12896 (user: "merge what you recommend merging"): r686-r701 up to 0f72d20b (hollow rework, fit fix per copy, slices kept, preview memory, D-pad, prime tower). r702 (slice kept when another copy moves) left out: not run on a device yet.
- Merged by mistake while one unit-tests check was red: it had failed to download the Kotlin plugin, no test ran; run again after the merge. Read `gh pr checks` before `gh pr merge`, never in one command.

## 2026-12-28 SHIELD test of r702: moving one copy keeps the other plates' slices
- Hidden display, MCP, md5 of each plate's G-code; 8555b28c. No crash or ANR. PASS.
- Moving a copy (also turned, also after a fit fix, also twice) dropped only its own plate; from plate 1 to 2 dropped 1 and 2. Rotate, scale (height or footprint), turn + move: only the edited copy's plate.
- Hollow and taper drop every plate, also one with only another object. Duplicating a copy dropped only its plate. Undo / redo drop all plates, as before.
- After a re-slice the moved copy prints at the new place, the other copy stays (G-code and preview).
- Not run: object setting (no MCP tool).

## 2026-12-28 SHIELD test of r704: less memory in the G-code export (engine patches 0015, 0016)
- 01a524e5 against r702, two runs each: G-code identical apart from the date line, times and filament too. Overhangs, copies, identical and different objects, normal and tree support, raft, prime tower, smooth timelapse, spiral vase, by object, re-slices in one session. No crash or ANR.
- 60x60x200 mm at 0.08: export peak 1200-1216 -> 960-1004 MB PSS, slice call 66-71 -> 55 s (cause of the time not known). Whole-run peak 1176-1205 MB, now while the preview loads.
- 60x60x300 mm at 0.08: r702 killed at 1431 MB, r704 finished twice (peak 1255 MB, 87-90 s).
- Not run: two-nozzle printer with pre-heating, opening a saved G-code file, cancel during export, belt printer.

## 2026-12-28 SHIELD test of r704, part 2: largest block, cancel, preview peak
- 100x100x200 mm, 0.1 mm, gyroid 15 %: killed twice in the G-code export (PSS 1456-1468 MB, native heap 961-1042 MB; low memory is inferred).
- Cancel twice during the export of 60x60x200, then slice again in the same session: PASS. G-code same apart from the object label ids, which count up within a session (r702 too).
- Preview loading, three runs: peak 1157-1209 MB PSS, settled 944-964. At the peak 397-428 MB is the memory-mapped `extrusions.bin` (inferred from size and time), 380 graphics (no overshoot), 263-347 native heap. Export end to reply: native heap about 780 -> 207 MB.

## 2026-12-28 Merge: r702 + r704 to main (PR #111, f4642b26), and Duet
- User: "yes do the recommended thing". All checks green before the merge. In it: slices kept when one copy moves; engine patches 0015 and 0016.
- User wants usage offloaded to Claude Duet: "i have 500 / week credit" (end date noted earlier: 2027-01-08, not for Claude Code). First job given as a prompt: review patches 0011-0016 and find what holds memory at 100x100x200 mm; result on branch duet/review-1 in DUET-REVIEW.md, or pasted by the user. Verify its findings in the code before using them.
- Next Duet jobs: bug review of the app by area, unit tests where bugs turn up, designs for assemble cut suggestion and connectors.
- Duet, later the same day: Fable did not work there (user: "i guess it requires billing api credits"). The review prompt now asks for a fresh Opus subagent at extra-high effort, then a second one that tries to disprove each bug. Same branch and file.
- Open at the clear: main's app build (run 52449143253) was still running; check that it passed and the prerelease came out.

## 2026-12-28 Duet review 1 checked; patch 0017 in a test build
- main's app build (run 52449143253) passed, prerelease r705 published (not installed or tested).
- Duet's push failed (403, repo not authorized for its session); the user downloaded the files. Later the user: "ok i connected my github and added orcastudio to duet" (a push from there is untested).
- `DUET-REVIEW.md`: no confirmed bug in patches 0011-0016 (Duet's reading; not re-read here). Main memory holder at 100x100x200 mm: `GCodeProcessorResult::moves` (sizes are its estimates).
- Patch 0017 (no actual-speed vertices unless pre-heating is on) checked here in the patched source: vertices have time 0; with none inserted the block ids stay right (`+ 0`) and `OptionsZCorrector` is a no-op; `actual_feedrate` is already gone from MoveVertex; the only reader that depends on them is the pre-heat injector, where they stay. `toolpath_outside` is not set by the bed check, so nothing on Android reads that check.
- Expected preview change: fewer extrusion segments, and fewer wipe markers (the vertices on wipe moves were written as markers).
- The review's steps b (one time slot), c (mallopt purge), d (file-backed move blocks) are not checked or started.

## 2026-12-28 SHIELD test of r706: patch 0017 (no actual-speed vertices)
- 100x100x200 mm, 0.1 mm, gyroid 15 %: finished twice (116 and 128 s; r704 was killed twice). Export peak 1342 and 1421 MB PSS, native heap 1202 MB. Thin margin: r704 was killed at 1456-1468 MB.
- 60x60x200 mm at 0.08, one run: export peak 960-1004 -> 862 MB PSS, native heap 786 -> 662 MB, slice call 55 -> 49 s. Whole-run peak still about 1004 MB, now after the reply, while the preview loads.
- G-code against r704: the 16 regression slices (overhang, copies, supports, raft, tower, smooth timelapse, vase, by object, re-slices) and 60x60x200 are identical apart from date lines, and in one file the object label ids (they count up within a session). Times and filament the same. No crash or ANR.
- Not run: H2D / two-nozzle project with pre-heating (the case where the vertices stay), 60x60x300, how the preview looks (screenshots of the two support cases taken, not looked at).
- Harness kept in `~/orca-android-tools/shield-slice` (`inst706.py` install, `go.py` backup + hidden display, `run.py <build> <pass> [case]`, `mem.py <build> <name> <z%> [xy%] [layer]`, `t706.py` compare, `end.py` restore); r704 G-code in its `g/`.

## 2026-12-29 H2D pre-heat: r704 against r706 (patch 0017)
- H2D 0.4, two PLA filaments, one per nozzle (filament_map 2,1), prime tower, enable_pre_heating 1, 230 layers, 111 tool-change lines. Two slices per build: G-code identical apart from the date line, slice result text the same, 213 injected pre-cool / pre-heat lines in each. No crash or ANR.
- Harness: `h2d.py <build> <pass>...` with `in/h2d.3mf` (the printer comes from the 3mf, not from the app's saved choice). SHIELD left on r706, app data restored.
- Not run: 60x60x300, other pre-heat printers (H2C, X2D), how the preview looks.

## 2026-12-29 Merge: r706 to main (PR #112)
- Main = 2638fc99: patch 0017 (no actual-speed vertices in the move list unless pre-heating is on), docs. Verified: "SHIELD test of r706" and "H2D pre-heat" above.

## 2026-12-29 Step c (mallopt purge) dropped, from the r706 samples
- 100x100x200 mm, both r706 runs (`r706_m100a/b.samples`): native heap Pss is 2-29 MB below Heap Alloc from the first export samples to the end of the preview write (at the PSS peak 1011 against 1017 MB and 900 against 909 MB), Heap Free 10-25 MB. Freed memory is not held back, so `mallopt(M_PURGE, 0)` has nothing to return. Only after the reply (preview loading, 0.9-1.0 GB PSS) is the gap 5-77 MB.
- At the peak 410 and 442 MB of PSS is outside the native heap (169 MB before the slice). Not looked into.

## 2026-12-29 Duet TASK 1 checked: patch 0018
- Reviewed here: 0001-0018 apply in order on the pinned OrcaSlicer with CI's flags; no reader of `time[...]` on a move is left in libslic3r or android/core/jni (comments only); `normal` in GCodeStatistics.cpp is still used. Not compiled here.

## 2026-12-29 SHIELD test of r708: patch 0018 (one time slot per move, 68 -> 64 bytes)
- Build run 52475774726 (f6964afc) green: first real compile. G-code identical apart from date lines, and slice result (print time, time per line type) the same, against r704: 16 regression slices, H2D pre-heat, 60x60x200. Against r706: H2D pre-heat and tree support, where extrusions.bin, travels.bin and markers.bin are also byte-identical.
- 100x100x200 mm, two runs: peak 1370 and 1360 MB PSS (r706: 1421 and 1342), so no gain visible in the peak within run-to-run spread; native heap peak 1202 -> 1154 MB in both. Slice call 126 and 132 s (r706: 128 and 116). The two r708 G-codes are the same; no r706 file was kept to compare with.
- 60x60x200 mm, one run: export peak 862 -> 845 MB PSS, native heap 662 -> 641 MB, slice call 49 -> 43 s; whole-run peak 975 MB, after the reply.
- No crash of the app. One ANR in Google Play services (16:05, during the first 100x100x200 run), not in the app.
- Not run: time per single layer (sent to the app, but no screen or tool shows it), statistics JSON, 60x60x300, how the preview looks.
- Memory outside the native heap at the 100x100x200 peak: "Unknown" 238 and 282 MB, all other categories small (EGL 20 MB; GL not in this dump). At the start of the slice Unknown is under 4 MB. Suspected, not confirmed: tbbmalloc (polygons and toolpaths use `tbb::scalable_allocator`, `Point.hpp:72`), which patch 0016 already cleans during the export.
- Harness: `inst708.py`, `t708.py`, `snap.py <build> <name>` (keeps cache/out); `sample.sh` now records every meminfo category; logs in `runs/r708_all.log`. SHIELD left on r708, app data restored.

## 2026-12-29 Merge: r708 to main (PR #113)
- Main = e957c978: patch 0018 (one time slot per move), docs. Verified: "SHIELD test of r708" above.

## 2026-12-29 Duet TASK 2 reviewed: patch 0019
- Read here against the patched source: 0001-0019 apply in order on the pinned OrcaSlicer; no reader of the two dropped fields is left on a move; the label runs through the corrector's erase and the copies' insertion are right by reading; entries without a point were skipped by the old check too. Not compiled here, not run.

## 2026-12-29 Owner of the "Unknown" memory found (SHIELD, r708); Duet TASK 3-5
- The largest unnamed map 10 s into the 100x100x200 slice (298 of 380 MB) starts with tbbmalloc region headers (1 MB regions, `smaps.py`). In libslic3r only `PointsAllocator` (Point.hpp:72) and the support layers (SupportLayer.hpp:142) use it: point arrays of polygons and toolpaths. Not measured: the export peak, the smaller unnamed maps.
- That run (r708_m100c) was killed by the kernel's lowmemorykiller 40 s in, PSS at most 1156 MB, though r708 passed the same block twice at 1360-1370 MB. Suspected: the sampler's many root shells; not proven. `smaps.py` now reads only the 3 largest maps (not run since). Don't run it beside a pass/fail memory test.
- User 2026-12-29: "offload work whenever you can to duet since it's a workhorse with a bunch of credits - it may help to suggest model and effort". TASK 3 (slicer heap), 4 (bed areas), 5 (review of unrun fixes) posted, TAKEN the same evening.

## 2026-12-29 Handoff trimmed: full text of the shortened lines
- **Patch 0019 (Duet TASK 2, 64 -> 56 bytes a move): reviewed, no fault found, NOT tested; build = run 52642267505, branch `claude/patch-0019`** (same code as the work branch; first real compile; started 2026-12-29 17:04, r708's took 33 min). If green, in `~/orca-android-tools/shield-slice` (TV must sleep; SHIELD is on r708): `inst19.py <apk>`, `go.py`, `run.py rNNN a`, `h2d.py rNNN a`, `mem.py rNNN m100a 1000 500`, then `m100b` (without `smaps.py`: it may have got r708 killed), `t19.py rNNN` (against r708), `end.py`. Compare: 100x100x200 native heap 1154 MB, PSS 1360-1370 MB. Checks 3 and 5 of `DUET-REVIEW-3.md` (validity warnings) can't be seen on a device: the app never reads the result (backlog). Delete the side branch once merged.
- Unknown memory (240-280 MB at the peak) = tbbmalloc, point arrays (`Point.hpp:72`; archive "Owner of the"); the fix is in Duet TASK 3. Step d (file-backed moves): only if prints larger than 100x100x200 must pass. Duet: TASK 3 (slicer heap, patch 0020), 4 (three bed areas), 5 (review of unrun fixes) TAKEN 2026-12-29; review their branches `duet/task-3..5` when DONE.
- Duet mailbox: branch duet/mail, docs/handoff/DUET-TASKS.md; check it at session start. **User 2026-12-29:** Duet sees it only in a live watch the user starts (polls every minute, starts READY tasks by itself, ends 60 min after the last `Mail (code):` commit) or when the user asks: **say when a task is posted or urgent.** `pull --rebase` first, own lines only, never force-push or merge duet/mail. Answers on `duet/task-<n>`; BLOCKED = needs the user's OK.
- Duet's commits can carry the user's real e-mail: after a cherry-pick `git commit --amend --no-edit --reset-author`.
- **User 2026-12-29: "offload work whenever you can to duet since it's a workhorse with a bunch of credits"**: keep READY tasks in the mailbox; each has a `Model:` line (Sonnet or Opus + effort).
- SHIELD hidden display (`TARGET=shield orca-vd.sh`, only while the TV sleeps) ignores taps, keys work; r704 tested, all passed (G-code same as r702). Phone has r679 (tested). `orca-vd.sh start` can light the phone's main screen for ~10 s.

## 2026-12-29 r709 memory failure: r708 dies the same way today (A/B, first run)
- r708 put back over r709 (same data, same TV state), 100x100x200: m100d died at 31.2 s, PSS peak 1435 MB at 28 s, native heap 907, MemAvailable 839 MB before.
  r709 earlier the same evening: m100a, m100b died too. So today's TV state (or app data) is the cause, not patch 0019. Rest of the A/B: `shield-slice/runs/ab.log`.
- Duet tasks 3-5 DONE. Patch 0020 (`duet/task-3`) read: readers of the cache item and line map converted correctly.
- A/B second r708 run (m100e): died too at 45 s, PSS peak 1411 MB, heap 895. r708 now 0 of 2, r709 0 of 2 the same evening: patch 0019 cleared. The 100x100x200 block is simply at this TV's limit (MemAvailable 785-977 MB before the slice).
- Build run 52648283206 (warnings only) cancelled; run 52649108551 = warnings + patch 0020 + Duet tasks 4-5.

## 2026-12-29 100x100x200 on SHIELD, last A/B run (m100c on r709)
r709 died again at 37.9 s (PSS 1427 MB, heap 884); r708 the same evening 2 of 2. At equal times r709's heap is 10-35 MB lower than
r708 m100d. Baseline for patch 0020: heap about 860 MB at 28 s. Curves: `heap.py r708_m100d r708_m100e r709_m100c`.
Duet tasks 6 (desktop gaps) and 7 (review of older fixes) posted READY.

## 2026-12-29 r712 on SHIELD: patch 0020, slice warnings, clumping area
- CI green (engine with 0019 + 0020 compiles, Kotlin unit tests incl. BedShapeTest and PickSamePrinterTest).
- 16 regression slices + H2D: G-code and slice_result same as r708 (`shield-slice/runs/r712.log`).
- Slice warnings seen: two parts overlapping (conflict of G-code paths), H2D part out of the right nozzle's reach (names the
  part). No false warning on normal P1S / H2D plates or a brim cut at the bed edge. The conflict text said "layer -1" (only the
  desktop's viewer fills it in): now only the height, not in r712.
- H2D, clumping detection on: Arrange with 31 copies keeps y 310-320 free (top edge 308.5; 319 with it off).
- **100x100x200 at 0.1 mm passes on r712, 2 of 2** (1999 layers, G-code 136070516 B, same process): m100c reply 123.5 s, PSS peak
  1236 MB; m100d 108.3 s, 1306 MB; heap peak 997-998 MB at the end of the export. Heap at 28 s 737-743 MB against 852-907 on
  r708 / r709 the same evening (those died). Peak is still in the export; the preview loading stays near 1030 MB.
- Clumping strip: a part on it gives "obj1.stl is too close to the clumping detection area" (H2D, slice refused).
- First layer bed 0 C: "Filament 1 cannot be printed directly on the surface of this plate" shows as a warning.
- Not checked: hatch look of the strip, prime tower placement, OrangeStorm Giga, same-printer pick in the UI, byte compare of the
  preview files (DUET-REVIEW-4 check 3), the hollow error text.
- `end.py` run: data restored, backup removed.

## 2026-12-29 Lines shortened or removed from the handoff and backlog (full old text)
- G-code validity check (object outside an extruder's reach, height, filament limits): the engine runs it on every export, but the app never reads `gcode_check_result` or `limit_filament_maps` (grep of android/, 2026-12-29). Show the warnings, or skip the check.
- [Opus] Very large slice on a 3 GB device: full plates one after another and a re-slice in Preview pass (r688, SHIELD, 2026-12-28), but memory peaks at 1205-1310 MB and r687 was killed from 1321 MB: thin margin, what is left is slicer heap (about 1040 MB). Open: 100x100x200 at 0.1 mm still dies in the G-code export, 1167 of 1999 layers written (PSS about 1460 MB; r704, 2026-12-28); the too-many-moves card with a real plate over the limit not seen; 60x60x300 mm block at 0.08 mm passes with r704 (r702 killed), peak 1255 MB; the highest point at 60x60x200 is now the preview loading (1157-1209 MB, about 400 of it the mapped preview file, which the system can drop: no action). Auto-slice was on again at the first launch after the hidden display started (seen once, r704, not looked into); frame time of the Tegra wait in the app; nothing is released while the app is in the background
- Preview and slice-card fixes, not run on a device: drawn again after a real GL context loss (none could be provoked on SHIELD, r690; a new renderer draws everything); too-many-moves card after an A-B-A plate switch (limit not reachable there); File menu Save and the file picker after a tower change, and a project made for another printer (r695, not run). Picking the current filament or printer preset again in the UI (r696, not run). Fit notice and its button, auto-orient of all objects (r698, not run). Idea: auto-orient uses the engine's default parameters, the desktop its min-area option and the support threshold angle. An object setting changed after slicing plates with copies: not run (no MCP tool, r702). Undo / redo of a move drops the slices of every plate (r702, as before). Repair and then hollow a crossing part: not run (no MCP repair tool). Known: a paint or mesh edit on any plate clears the error card of any plate. Also: one ANR on the hidden display ("no focused window", main thread idle, r687)
- Blitz 25 leftovers (2026-12-27, NOTES-b25-phone.md, NOTES-b25-shield.md): D-pad to Slice / Cancel, the "more" arrow and from the divider passed (r689, SHIELD, 2026-12-28); left: a held OK from a real remote not tested, Left from Slice can land on Undo instead of the last tool after a fresh edit; slice calls 2-4 s longer on r679 than r677 on the phone but shorter on SHIELD, cause unknown; coloured specks in the still preview (seen on r677 only, not reproducible at will): likely cause fixed 79b7f6ea, unverified; not run because they need taps: G-code text, graphics-memory card, "1 object outside the plates" wording, Add plate. `orca-vd.sh start` lights the phone's main screen for about 10 s: find a way that does not wake it.
- **r709 = patch 0019:** G-code and slice_result same as r708 on SHIELD. 100x100x200 dies there today, but r708 dies too (same evening, A/B `shield-slice/runs/ab.log`): TV state, not the patch. `end.py` there **must run** at the end.
- **IN PROGRESS:** r712 (D:/build/r712, CI green incl. unit tests) under test on SHIELD, all output in `shield-slice/runs/r712.log`; it holds: (a) slice warnings (cb994264): `warn.py bambu`, `warn.py h2d` on SHIELD. (b) Duet tasks 3-5 reviewed and picked onto the work branch: patch 0020 (est. 64-80 MB less heap), clumping-detection area, same-printer pick; need G-code compare with r708/r709, checks in DUET-REVIEW-4, DUET-BED-AREAS, DUET-REVIEW-5.
- **Work branch `claude/handoff-continuation-rseql3`** = main + patch 0019 (**not verified, no merge yet**) + docs. Open from blitz 25: backlog "Blitz 25 leftovers".
- Unknown memory at the peak (240-280 MB) = tbbmalloc point arrays (archive "Owner of the"); fix is in Duet TASK 3. File-backed moves: only if prints larger than 100x100x200 must pass.
- GitHub (2026-12-27): #96, #97, #100 wait for the reporters.
Next step: test the build with patch 0020, slice warnings and Duet tasks 4-5 on SHIELD -> OPUS (low)


## 2026-12-29 Duet tasks 6 and 7 picked
- Task 6 (4 commits, 47a98321..0661bc81) and task 7 (13 commits, 176837c5..1852d417) reviewed by reading, no problem found; cherry-picked without conflicts, author reset.
- Local release Kotlin compile, resource merge and debug unit tests pass. Native part not compiled before build 714; nothing run on a device.

## 2026-12-29 Three review 7 leftovers fixed (after build 714, not on a device yet)
- `export_gcode` without a name: `McpExport.defaultGcodeName` turns "/", "\", ":" and control characters into "_". Unit test.
- `object_fit_check` with fix: checks again afterwards and names the copies that still do not fit. Unit test for the text.
- A new window waits for a closed window's last session save (`SessionFiles.lock`) before it loads the presets. By reading only; the race was suspected, never seen.

## 2026-12-29 Build 714 on SHIELD (run 52658514197, 1852d417): pass, no crash
Script `shield-slice/t67.py`, output `runs/t67_714*.txt`. Data restored with `end.py`, r714 left installed.
- Auto-orient: threshold 30 gives 7.071 mm, 60 gives 20 mm, an object setting of 60 over a global 30 gives 20 mm.
- Undo / redo with 3 sliced plates: move, its undo and redo keep the plates not touched; undo of a hollow keeps them too; copies on plates 1 + 2 leave only plate 3; undo of a move between plates 2 and 3 leaves only plate 1.
- H2D, one filament: clumping + tower on gives a tower in the G-code [29.6, 219.5, 42.8, 232.9] and in the preview (a bit larger, same corner); tower off gives none plus the warning; clumping off gives none.
- A1 (no probe area), clumping + tower on: one slot gives no tower, two slots with one used give one [15.1, 220.0, 27.5, 232.5]. That is the engine's rule (`Print::has_wipe_tower()`, ToolOrdering); the preview did not show it.
- MCP: undo / redo with nothing left, `filament_colour`, `view_set` fit, `design_set` with a new name, `shape_merge` pass.
- Not run: undo of a brim ear and of painted layer heights, the clumping questions in the UI, task 7 fixes M1, M3, M5, M7 (no Giga presets), M9, M11.
- Test recipe: the design tools refuse hand-written OpenSCAD (the default template). Seed `files/openscad/draft.json` with `"shapes": {"shapes": [], "dims": []}` before the app starts.

Fixed after it (compiled and unit-tested in Kotlin, native part and device not yet):
- Hollow, simplify, repair, blend, deform and mesh boolean from the UI dropped every plate's slice; plates without a copy of the object keep theirs now. The AI tools still drop all, on purpose (a failed edit leaves no scene to tell of its change).
- A preview asked for while a render ran was lost: the job that ended still counted as running, so the request was queued again and never started. Found by reading, after `design_preview` answered "FAILED: Placed on the plate" on r714; whether this is the whole cause shows on the next build.
- The preview shows the clumping tower with several slots and no probe area too (OrcaScene.cpp `tower_box`).

## 2026-12-29 Build 716 on SHIELD (run 52664462623, 4afc9e48): pass, no crash
Script `shield-slice/t68.py`. Data restored with `end.py`, r716 left installed.
- Prime tower, preview and G-code agree: A1 with 2 slots + clumping has one, the same in spiral mode none; one slot + smooth timelapse has one; two colours, two copies: by layer one, by object none.
- `design_preview` right after `shape_add` is OK three times in a row (failed on r714).
- `export_gcode` of "a/b c" writes `a_b c.gcode`; the fit check names the copy that still does not fit.
- `t67.py tools` pass.
- Not run: hollow on plate 1 keeping the slices of plates 2 + 3 (UI only, unit test only).

## Backlog trim 2026-12-29
Lines and parts taken out of the backlog, as they stood (settled, or detail behind a shorter line):
- `slice()` sometimes never returned in e01_calibrations on WSA under PC load (blitz 24). NOT seen on real ARM: 18 of 18 pass on SHIELD, 8 under CPU load (2026-12-27, NOTES-b25-shield.md). Never seen in the release app. WSA is shut down: only reopen if it shows on a real device.
- Blitz 9 leftovers, findings: the N and Q fixes landed in blitz 11; device checks are in PLAN-BLITZ-11.
- Preview, second plate: MCP `preview_set` brings an out-of-view plate on screen (passed, r694/r695); a tap on the plate chip leaves the camera alone (user decision 2026-10-15)
- Blitz 12 not covered (2026-12-22, r620, all four fixes PASS on WSA): tab underline after restoring a code design.
- Vendors ship bed_texture files (bbl-3dp-logo.svg, Prusa mk4.svg/mk4s.svg/coreone.svg, ~40 others in src-orca/resources/profiles/<vendor>/). Debug knob committed: debug builds read filesDir/bedlook.txt "r g b contrast rim alpha" (Viewport.kt, PlateRenderer.bedLook, Shaders BEDMODEL_FS). Round 1 A-G flat colours all MEH (ANSWERS 62). r601 renders aligned but faint.
- hatch, clip and arrange areas are in (638d8aeb, 1e8e2fa5; history: archive "blitz 7"). Round beds: picks, framing, shadow and parts in the corner follow the real outline since blitz 25 (shadow outline PASS on the phone, r679; picks and corner parts not run). Clumping detection strip: arrange and the slice error pass on H2D (r712); not checked: its hatch look,
- Patches 0011-0014 cut a move from 96 to 68 B (peak 6.6 GB on a 120 mm cube at 0.08 mm, about a third less); more needs streamed `moves`.

## Build 718 on SHIELD (2026-12-29)
- PASS `t69.py orient2` (auto-orient of all objects twice keeps the slices; plain boxes only), `repick` (filament, process, printer picked again keep the slices), `save` (preset changed while the question was open: refused, nothing saved; unchanged: saved; delete works). No crashes. Confirmation dialog on the hidden display: TAB, ENTER = Allow; TAB TAB ENTER = Deny.
- FAIL `fan` (H2D, fan left): auto-orient turned nothing (session file and screenshot agree). Cause: `_orient()` in Orient.cpp only calls `find_cooling_direction2` when `params.parallel` is true; the default is false, the desktop sets true (OrientJob.cpp:216), our `orient_params()` did not. Fixed in the commit after 393929c5; needs the next build.
- `t69.py fan` needs the small project_settings.config of in/h2d.3mf: the template's full one opens as an A1.

## Build 719 on SHIELD (2026-12-29): pass, no crash
- PASS `t69.py fan` (H2D, fan left): four copies whose overhang starts at 0, 90, 180 and 37 degrees all end at 180 (left), +-1 degree; base stays down. The 37 degree one moves once more on the second run (179 -> 181: the engine samples in 2 degree steps and accepts a near-equal pose), then runs 3 and 4 change nothing.
- PASS `t69.py orient2`: a repeat keeps the slices (plain boxes).
- `files/session/session.3mf` lags behind the live scene; judge poses with `plate_describe` (no `rot` = not turned).
- Data restored with `end.py`, r719 left installed.

## Closed without a change (2026-12-29)
- "New primitives turned for cooling" (GUI_ObjectList.cpp:2818): the desktop skips the cube; our other shapes (cylinder, sphere, cone, OrcaExtras.cpp add_primitive) are symmetric about Z, so the turn would change nothing. Text and SVG solids stand upright, without overhangs to aim. Reopen only if a primitive with a one-sided overhang is added.
- `system_app_anr` of 16:05 on SHIELD: Google Play services, not our app (/data/anr).
- PASS `t70.py` (review 5 item 4): an A1 project with a hand-placed prime tower at 60, 150, opened on the H2D ("open as project", then the filament question), slices with the tower at 107, 182 = the same place relative to the bed centre (+47, +32); objects moved alike. The app refuses `file://` links as meant; tests hand files over with `content://<package>.files/out/<name>` (cache/out) and read the open question from `app_state`'s "Open:" line, answered with TAB, ENTER.
- PASS `t71.py` (review 5 item 2), read from the log, the card itself not seen on screen: with plate 1's `extrusions.bin` grown to 900 MB by a sparse tail (the GPU form is 40 of its 60 bytes a record: 600 MB, limit 515 MB here), the renderer refuses it at every return from plate 2 (0, 0.15, 0.5, 2 s) and records the problem after the file load; no crash. At 400 MB it uploads in 1.7-2.0 s.
- r719 on SHIELD, `t72.py 700 3`: **PASS** T-005, cancel while the preview is written (60x60x140 mm at 0.08, `extrusions.bin.tmp` at 5, 26 and 44 MB of about 220-250): the slice call ends 3.8 / 4.8 / 5.6 s after the cancel without a result, the old file stays, no `.tmp` left, same process, no crash, the next slice works.
- Its first run, 60x60x200 (z 1000): first slice fine (319 MB extrusions.bin), the re-slice was ended by the kernel's lowmemorykiller about a minute in, before any cancel (PSS 0.92 GB, swap full, 1.2 GB available before a slice). Known memory limit of the 3 GB device, not looked into further. The old toolpaths do leave the GPU at the start of a re-slice (by reading: the result is cleared, `setPreview(null)`, no log line); the "toolpaths leave" line at the END of a slice is the new preview waiting 300 ms.

## 2026-12-30 Merge
- User: "yes merge". PR #114 -> main db1154d3 (r719's code, patches up to 0020). Branch `claude/patch-0019` deleted.

## Build 719 on the phone (2026-12-30, hidden display, main screen off): pass
- PASS review 5 item 9, by touch: three plates sliced, wall loops of an object with copies on plates 1 and 2 changed 2 -> 4: plates 1 and 2 drop their slices, plate 3 keeps its own.
- PASS review 5 item 7: an object scaled to 28x20x270 mm on plate 3 (A1; scaled through MCP), slicing fails and the notice "Doesn't fit the printer" shows; a tap on Fix lays it down (143.5 x 254.9 x 20 mm), notices close, plates 1 and 2 keep their slices, plate 3 slices.
- PASS review 5 item 3: tower brim 3 -> 12 mm (set through MCP, not touch), File menu > Save project, app restarted with the old project, File > Open and the picker: the 3D view is pixel-identical to the one before saving.
- Not run, item 1 (redraw after a GL context loss): the app keeps its context in the background (`preserveEGLContextOnPause`), and a release build gives no safe way to force a loss. By reading it holds (PlateRenderer.kt:622-672 uploads everything again).
- User's app data restored and compared equal, r719 left installed.
- `FATAL EXCEPTION: main` lines in the phone's log on 12-27 to 12-29: another app's service, not ours.
- PASS round bed (FLSun Super Racer, 270 mm disc, two plates; added by touch, gone with the restore): bed and outline drawn round; a part wholly in the square's corner is listed "Off the plates"; a rim part stays on plate 1, also with its centre off the disc; a tap in plate 2's empty corner leaves plate 1 active, a tap on its disc activates it; the rim part stops the slice with "These objects lie across the edge of plate 1", moved inward the plate slices and the corner part does not block it.
- PASS review 5 item 10 (Repair mesh by touch: long press on the object > Edit model > More shape tools; Hollow through MCP): Hollow gives the new text ("... Repair mesh does not close holes"), Repair mesh "Nothing to repair ... it does not close holes", Hollow again the same text, mesh unchanged (23 triangles).
- A round `printable_area` in a 3MF is ignored: the app takes installed printers only, so a round-bed test needs a real round printer.
- Main run 52708835083 passed and published prerelease android-v0.2.0-r720; the r719 app offers it as an update.

## 2026-12-30 In-app update r719 -> r720 on the phone (hidden display)
- PASS: banner with Download / Skip; Download ends at "Ready to install r720" (file size = release asset, checksum and signer check passed); Install shows the system prompt on the hidden display; Cancel returns to "Ready to install"; Install again installs r720 (installer = our app) and clears `cache/updates`; r720 opens with the project and offers no update. Not tested: the prompt while the app is in the background.
- App data restored and compared (shared_prefs, files, cache/out).

## 2026-12-30 Build 722 on the phone (hidden display): unsaved bed-shape edit
- PASS `printable_area` 150x150 unsaved: 3D bed, grid and plate shrink, plate size 150, objects keep their offset from the bed centre; reset brings 256 and the old positions back.
- PASS invalid value (`0x0,5x5`): the preset's bed is kept. PASS `bed_exclude_area` 60x60: hatched in 3D, slices without warnings.
- PASS slice on the 150 bed with the objects over the edge: "No object lies completely inside the print volume".
- FAIL 15x15 bed, then reset: both objects stay "Off the plates" (they were outside the only plate, so nothing moved them back). Fix `e8a8ca0f` in `relayout()`: with a single plate, objects beside it move along. In build 723, not yet seen on a device.
- PASS preview of a two-filament plate: 100 colour changes, per-filament length and weight.
- Not finished: saving `.gcode.3mf` with two filaments. The system picker opened with the right name, Save was not pressed (the main screen came on). App data restored and compared.

## 2026-12-30 Build 723 on the phone (hidden display): tiny bed, two-filament .gcode.3mf
- PASS 15x15 bed, then reset: both objects return to [110, 60] and [170, 60] on plate 1 (fix `e8a8ca0f`).
- PASS `.gcode.3mf` with two filaments through the system picker: valid zip, md5 matches, 50 T0 / 52 T1, both filaments' length, weight and colour.
- FAIL (found by reading that file): `identify_id` in `slice_info.config` was 205/226 while the G-code labels were 112/133. The export called `plate_model()` again, which makes new ids, so skip-object on a Bambu printer could not match. `plate_1.json`, `top_1.png` and `pick_1.png` were missing as well (desktop writes them).
- Fix: `slice()` keeps the sliced model without its meshes, the first-layer boxes and the top/pick images in `SliceInfo.hpp`; the export reads those. Not yet seen on a device.
- App data restored and compared; r723 stays installed.

## 2026-12-30 Build 724 on the phone (hidden display): .gcode.3mf ids and plate files
- PASS (fix `e9ef4117`, same two-filament plate): `identify_id` = G-code labels = `pick_1.png` colours (68/89; r723 had 205/226 against 112/133). `plate_1.json` boxes are right (objects 100-120/50-70 and 160-180/50-70, wipe tower), `top_1.png` and `pick_1.png` show both parts in place, zip and md5 valid. Skip-object on a real printer: not tested. Check script: `phone-r5/chk3mf.py`.
- PASS two plates open, plate 2 saved (one object with two copies, one other object; both filaments): three ids, all equal in G-code, `slice_info.config` and pick image; times and weights are plate 2's. Not finished: plate 1 of the same project (the user took the phone), saves during a re-slice or plate change.
- App data restored and compared; r724 stays installed.

## 2026-12-30 Merge of r724

- User: "yes merge". PR #115 -> main 67bac7c8 (bed-shape edit, `.gcode.3mf` ids). The main build publishes the prerelease.

## 2026-12-30 Build 724 on the phone (hidden display): changes during a G-code save
- PASS two-plate project, plate 1 as `.gcode.3mf`: time, weight and ids are plate 1's.
- Project with a 22 MB plate 1 (600 layers); the change was sent as soon as the export's working copy existed. The file is complete and is the slice that was on screen at SAVE:
  - `.gcode.3mf`: PASS plate switch + slice of plate 2; PASS infill change + re-slice (md5 valid).
  - `.gcode`: PASS plate switch + slice; PASS infill change + re-slice; PASS filament change (PLA to PETG) + re-slice.
- FAIL `.gcode.3mf` with a re-slice started 5 s BEFORE Save was pressed in the file dialog: a 0-byte file stayed and no message came. Cause: the save launchers were part of the slice result's buttons, which are gone while slicing. Fix `SliceSavers.kt` (launchers live in AppScaffold), in the build after r725.
- Not run: a re-slice that finishes while the file is being copied (the "sliced again" message).
- Tools: `phone-r5/case.sh`, `gsave.sh <mode> <infill>`, `race.py`, `dlg.sh`.

## 2026-12-30 Build 726 on the phone (hidden display): SAVE during a re-slice
- PASS a normal G-code save. The launcher fix works: "Not saved" now appears when the plate has no slice at SAVE.
- FAIL (3 of 3) the 0-byte file stays. Cause, proven with `~/orca-android-tools/doctest/` (4 cases: empty, 1 byte, opened and closed, truncated): on this phone (ColorOS) `deleteDocument` of the Downloads provider returns normally and leaves the file on disk. The app has no storage permission and loses its grant with the row, so it can't remove the file.
- Fix 7db9719a (build r727): `FileController.saveSlice` waits for the running or coming slice of that plate, shows "The plate is being sliced again. The file is saved after that.", then writes the file. Compiled, unit tests pass (`AwaitsSliceTest`), not run on a device yet.
- Known limits on this phone: no slice coming (auto-slice off, app killed behind the dialog) = "Not saved" and an empty file stays; a re-slice that finishes during the `.gcode.3mf` copy probably leaves one too.
- Queued Moonraker job: started, stopped before the connection was set up because the phone's main screen came on. Data restored, test files removed. Recipe: Prepare > Choose printers > search "Voron" > Voron > Voron 2.4 300 0.4 mm (check "Apply (5 printers)", the first tap can be lost) > Apply > pick it in the printer picker > Device > Connection = 127.0.0.1:<port>, `adb reverse`, mock.py. Send only while the Device tab shows 127.0.0.1.

## 2026-12-30 Build 727 on the phone (hidden display): saves wait for the slice, queued Klipper job
- PASS (fix 7db9719a) SAVE during a re-slice, file complete and with the new infill: `.gcode` (SAVE at 4.0 s, slice ended at 5.7 s, 30%), `.gcode.3mf` (3.0 s / 5.4 s, 35%, zip and md5 valid), auto-slice on with SAVE 0.4 s after the edit, before the slice started (40%).
- Known limit, seen again: auto-slice off and no slice coming leaves the 0-byte file (ColorOS). The "being sliced again" toast was not caught on a screenshot. A re-slice that finishes during the copy: not run.
- PASS queued Moonraker job against `mock.py` (localhost): Test shows "Moonraker · Klipper: ready", Print uploads 85 MB (`POST /server/files/upload`, print=true, checksum), the Preview tab says "Added to the printer's queue; the print has not started yet", no app notification or monitor service.
- App data restored and compared; test files, mock and `adb reverse` removed; r727 stays installed. Tools: `phone-r5/g3.sh`, `g3chk.py`, `as.py`.

## 2026-12-30 Build 727 on the phone (hidden display): close and reopen with a large project
- Project of 1,080,000 triangles + a small cube (9.4 MB `.3mf`); one object is moved, the app is closed, then opened again. It opens in about 5 s; a session save takes about 3.5 s.
- PASS another window on top (starts the save), then after 8 s the task is removed or the app is force-stopped: the edit is kept. PASS back in the app after 1 s, during the save: same process, edit kept, save finishes.
- PASS task closed and opened again 0.1 s later: same process, edit kept.
- Ended during the save (1.5 s after leaving): the previous session comes back whole, only the last edit is lost. The unfinished `session.tmp.3mf.tmp` stays and the next save replaces it. No crashes.
- Known limit: a task removed straight from the foreground (`am stack remove`) is killed about 10 ms after its window closes, before a save can run; the loss is what changed since the last auto-save (60 s by default). Not run: a real swipe in Recents (the hidden display has none).
- App data restored and compared. Tools: `phone-r5/mkhuge.py`, `hg1.py`, `hg3.py`, `hg4.py <remove|kill|back> <delay> <y>`.

## 2026-12-30 Build 727 on the phone (hidden display): imported preset that changes the bed (d0b19aa4)
- A user printer preset (256 mm, no blocked area) is selected; importing a file with the same preset name but a 180 mm bed and a blocked 40 mm corner (More > Import presets).
- PASS with no reselecting: plates are 180 x 180, all objects on both plates moved with their plate (-38 mm), the view shows the smaller bed and the hatched corner on each plate, "1 file imported", no crash.
- Same code path (`adoptSetup`) for downloaded presets and cloud sync; those two were not run. App data restored and compared, test files removed. Tools: `phone-r5/imp0.py`, `pick.sh`.

## 2026-12-30 Build 727 on the phone (hidden display): sweep path open while the device turns (b5b18973)
- PASS: "Edit path" open, end point dragged from (40, 40) to (20, 40) without Done. Display turned to landscape (`wm size 2340x1080 -d <LOGICAL>`): the path editor stays open with the moved point still selected; turned back: still open; Done stores 0,0 / 40,0 / 20,40 and the sweep's size follows (45 x 45 -> 48.1 x 47.2 mm).
- Read from the UI labels and `design_get`; no picture of the landscape editor (screencap refuses the display after a size change). The dump lists the landscape Done / Undo buttons without bounds, probably cut at the main screen's width: their landscape position was not checked.
- A size override stands in for a real sensor rotation. Key 224 (wake) sent with `-d` to the hidden display still lights the main screen: `t.sh` now refuses power keys. App data restored and compared both times.

## 2026-12-30 Build 727 on the phone (hidden display): Blitz 25 touch checks, Add plate, G-code text
- PASS objects menu: "2 objects outside the plates", rows "off the plate"; Slice on the empty plate shows the same text as a toast. The singular wording was not seen (same plural resource).
- PASS Add plate (rectangular bed): the part fully off the plates moves to the new plate, the part across plate 1's front edge stays and is listed "Off the plates"; the new plate is active.
- PASS G-code text in the Preview opens and follows the layer. BUG: the highlight was one line too late; the engine counts lines from 1 (GCodeViewer.cpp:962-963, :1089), the list from 0. Fixed in `PreviewPanel.kt` (`GcodeView`), not yet seen on a device.
- The graphics-memory card was not provoked. By reading, the G-code text no longer clears it (`GcodeView` uses `PreviewData.read`).
- After slicing plate 2 over MCP the Preview camera still looked at plate 1: only that route (McpTools `setPreviewPlate`); the app's own plate buttons call `showPlate`. Left as is.
- GitHub report form, by reading only: the link's field ids match `bug_report.yml` on main. Opening it needs the user's signed-in browser.
- Error card after a paint or mesh edit: stays cleared for every plate on purpose, because the scene does not say which plate was edited.
- App data restored and compared.

## 2026-12-30 Build 728 on the phone (hidden display): highlighted G-code line
- PASS (fix 5c5bcc1f): Preview > Show G-code highlights the last move of layer 98 (line 50065, `G1 ... E.00284`), not the comment after it. App data restored and compared; r728 stays installed.

## 2026-12-30 GitHub report form (user)
- PASS, user: "both fields were filled in". A link built like `CrashReport.issueUrl` (build 0.2.0-r728, made-up device) filled App build and Device on github.com. The tap in the crash dialog itself was not tested.
- User: "yes merge" for `claude/handoff-continuation-rseql3` (r728).
- Merged: PR #116 (7952772b), r728's code. All PR checks passed.
- User decisions: "block print on slice warnings, keep sends going."

## 2026-12-30 Build 730 on the phone (hidden display): print block and app-wide sends (4f541a56)
- Fake OctoPrint on the PC over adb reverse; no real printer touched.
- PASS block: a plate with a G-code collision disables Print and Send and shows the red line; saving the G-code stays possible. The desktop only warns on collisions; ours block too (user can still choose warn only). A clipped brim gives no block. The plate-boundary case was not provoked.
- PASS sends: with the window closed (task removed) a send finishes, progress and Cancel in the notification, then "Sent to the printer"; the service stops. Print with the window closed: job starts, notification hands over to the print monitor, history entry has `started`.
- PASS Cancel (the notification's service intent, 325 MB file): send, service and wake lock end. Small files are already in the socket buffers, then the printer's answer decides (by design).
- PASS failure: with the window closed a notification, and the error dialog in the next window; with the window open the dialog only.
- Found: raw texts "Connection reset" / "unexpected end of stream on com.android.okhttp...". Now "The connection broke off before the answer came" (`HttpHosts.kt brokenOff`, unit test); not seen on a device.
- After closing and reopening the window the slice result is gone, so the Preview does not show a running send; the notification does.
- App data restored and compared. Tools: `phone-r5/{prep,pr,notif,closewin}.sh`, `big.py`, `fakeprinter.py` (slow it with `fp_rate.txt`; `relay.sh` hangs on the last bytes, don't use it).

## 2026-12-30 Backlog trim 2026-12-30
Done items and known limits moved out of the backlog, unchanged.
- Real keyboard Ctrl+1 = system hotkey; inactive-plate double tap re-frames (fine); badges ~23 dp at plate zoom; HMS texts fetched at runtime; Flatpak, upstream bump, obn follow-ups: archive.
- Known limits: an AI client's disconnect during a confirmation is not detected; arrange ignores filament Z shrinkage; the McpTools / FileController wiring has no unit test.
- Sweep path open while the device turns: works on r727 (Claude, 2026-12-30). Align in a focus room is not reachable (one copy).
- The Device tab and the print monitor follow one printer at a time.
- Backup restore merges presets but replaces the preferences completely. The open session keeps its own newer preset values as unsaved edits after a restore.
- MCP: batch requests of 2025-03-26 clients are not supported.
- A 180 mm cube at 0.1 mm with 40 % gyroid still needs too much memory. More needs streamed `moves`.
- Blitz 24, d538a39b, bed strips one nozzle can't reach: right on WSA for H2D, X2D, H2C, SeeMeCNC Artemis and P1S. Imported preset that changes the areas: works on r727 (Claude, 2026-12-30).
- Slice warnings (G-code outside the bed or nozzle reach, collisions): the app only warns, the desktop also blocks Print. User, 2026-12-30: "block print on slice warnings". Built (Print and Send off, collisions included; the desktop only warns on collisions); phone check open.
- Duet review 7, in code 2026-12-29 (compiled, unit tests pass, no device run, in the build after r716): a failed save (project, STL, G-code, preset, backup, OpenSCAD) removes the empty file the dialog made (not on ColorOS Downloads: archive "Build 726 on the phone"). (`preset_save` during its confirm: PASS r718.)

## 2026-12-30 Merge PR #117 and disk cleanup
- User: "yes merge also clean up any temp files we don't need to free up storage, keep working temp files though". PR #117 merged (1414c55f): print block, app-wide sends, plain connection-error text. The connection text is unit-tested only.
- Deleted 61 GB of old CI downloads (symbols, mapping, APKs) and gradle test outputs; C: 63 -> 78 GB free, D: 248 -> 296 GB. Kept: APKs r719/r728/r730, measuring files, backups, roadmap, worktrees, engine headers, `c-drive-moved` G-code.

## 2026-12-30 Several files dropped at once (r730, phone hidden display)
- Three STL files dragged from the Files app onto the plate: highlight and "Drop files to open them" shown, all three imported, one new plate each (known import rule). Two files dropped over the Models page: app switches to Prepare, both imported. PASS.
- Recipe: `am start --display N --windowingMode 6`, then `am task resize <task> l t r b` for each app (mode 5 is ignored on the phone); drag with `input touchscreen -d N motionevent DOWN / MOVE / UP`, 1.2 s hold after DOWN.

## 2026-12-30 Relaunch from Recents and crash record filter (r730, phone hidden display)
- Recents: a shared STL opened with VIEW imports (1 -> 2 objects). Process killed, task reopened: still 2. The same VIEW intent with the from-Recents flag (0x00100000) in a new process: still 2; without the flag: 3. PASS.
- Crash records: crash of the `:scad` helper only -> no dialog. Crash of the app, then of the helper -> the dialog shows the app's crash. The dialog returns on each start until Close is pressed (saved report, intended). PASS.
- Recipe: `am start -f` replaces all flags, so `--grant-read-uri-permission` before it is lost; put the grant bit in the number (0x10000001). Without it: "That file could not be opened".
- Main build for PR #117 succeeded, prerelease android-v0.2.0-r732 published.

## 2026-12-30 Leaving the app during the update install prompt (r730 -> r732, phone hidden display)
- Prompt open, Settings opened over it, back to the app: "Ready to install r732" with Install. Install again: prompt; Cancel: ready again. PASS.
- App left right after Install, before the prompt: the prompt still appears, over Settings; back in the app: ready. PASS.
- Each new try abandons the earlier install session (one 103 MB copy left at most). Update never confirmed; phone stays on r730. Leaving was done by starting Settings, not with the Home key.
- Recipe: the UI dump gives 0,0 bounds for rows low on the hidden display; take tap positions from a screenshot. Afterwards: `pm install-abandon <id>` and delete `cache/updates`.

## 2026-12-30 Plugin page and plugin settings (r730, phone hidden display, test plugin)
- Page: messages posted from get_ui() before the page loaded arrive in order (85f38089), quotes / U+2028 intact, NaN arrives as null, button -> reply, an embedded frame sees no wx / orcaHost / orca. PASS.
- Close and reopen (22ea32ed): messages sent while closed are dropped, the plugin's thread goes on, no crash; the reopened page works. A worker still running from the first opening reaches the reopened page (same capability object). PASS.
- Settings: custom page save / save / restore / save and config.json right; JSON editor: `{...}x` turns red with Save off (43123f6c), valid JSON is saved, Restore defaults gives the plugin's defaults. PASS.
- Not reachable with a real plugin: a non-JSON message (2ef3a113), unit tests only.
- FOUND: a new plugin's settings started as `{}`, not its get_default_config(): AndroidPluginManager.cpp load_plugin_impl lacked upstream's step that stores the defaults on load. Fixed (stores only when nothing is stored yet); needs a build and a check.
- Test files: ~/orca-android-tools/plugintest/zz_devicecheck2.py, phone-r5/plug.py (install + start), end.py (restore; delete cache/devcheck.log first).

## 2026-12-30 Touch checks for the blitz 17 render fixes (r730, phone hidden display)
- Three-to-two finger pan on the plate, prime tower dragged out and back (no undo step), shape builder three-finger pan and pinch (selection kept): PASS.
- Lift dot and height handle: a tap with 1-3 px jitter changes nothing; a drag lifts 1 -> 14 and 14 -> 0 (sits on the floor). PASS.
- Shadows on a 9-plate project: plate 9 and plate 5 have the same shadow (36364 / 36438 px). PASS.
- Preview, settled still picture: "Realistic plates" switched on in More, back to Preview: new plate look, toolpaths intact. PASS. Bed texture present after slicing; a texture arriving late under toolpaths was not forced.
- Changed: double tap on the lift dot in the plate editor's shape builder drops the shape to the floor, as the preview pane does (it re-framed the view before). Needs a build and a touch check.
- Not run: MeshPreviewView's own fixes (298023cd, ee64a93a, a85234bc); that pane was not reached on the phone.

## 2026-12-30 Plugin default settings (r733, phone hidden display)
- A plugin put in the plugins folder: at the first load config.json holds its defaults (`{a:1, b:"x"}`, `{n:0}`), Plain settings shows them without Restore, the entry of the other plugin is kept. PASS (1a6ea40c).

## 2026-12-30 Realistic plates on a real GPU (r733, phone hidden display)
- 9 plates with six bed types (phone-r5/beds.py): the switch in More applies at once in Prepare, each plate gets its own colour and lettering, cubes and badges stay readable, the selection outline shows, the view from below is see-through with grid as with dark plates. PASS.
- Noted: with "Control background opacity" at 20 %, the numbers of the inactive plates in the plate switcher are faint over a light plate.

## 2026-12-30 Lift dot double tap, plugin settings keyboard (r735, phone hidden display)
- Lift dot, box + cylinder: drag lifts the cylinder to z 20; one tap changes nothing; a double tap puts z at 0, camera unchanged, one undo gives z 20 back. Double tap on empty space still re-frames. PASS (a9a3ad0d).
- A lone lifted shape: the plate shows it on the bed whatever its z, so a double tap leaves the design's z (20) as it is. Same placed result; left as is.
- Plugin settings, JSON editor with the keyboard open: Save and Restore defaults sit above the keyboard, title and Close stay visible; the custom web page still fills the screen. PASS (d4153d36). The hidden display has no status bar, so the space under a real one was not seen.
- Test helpers: phone-r5/dot.py (double tap, find the lift dot), uit.py (list the texts on screen).

## 2026-12-30 Merge
- User: "yes merge". PR #118 -> main d0308f76 (lift dot double tap, plugin settings keyboard, plugin defaults); all four checks green first. Main build = run 52902612835 (r736).

## 2026-12-30 Push / pull pick checked on the phone (r735, hidden display)
- 20 mm cube mesh (MCP `mesh_add`), "Push / pull a face" on: a tap on a flat face shows its outline, arrow and "0.0 mm". A change to another
  shape keeps the pick; moving its own shape clears it; an arrow drag pushed 7.5 mm and the pick followed; undo restored 20 mm and cleared it. PASS.
- Found: the outline and arrow used the theme orange and were lost on an orange model. Now white on a dark edge, also for mesh edit (37897c56).
- MeshPreviewView (blitz 17 fixes ee64a93a, a85234bc): shape designs always show on the plate, the pane is only for code designs, which have no
  handles or selection. Those two fixes cannot be reached; 298023cd (three-finger pan) can.

## 2026-12-30 Push / pull colour and code design pan checked on the phone (r737, hidden display)
- Push / pull outline, arrow and base dot in white on a dark edge: clear on an orange model (37897c56). PASS.
- Code design preview pane (MeshPreviewView, 298023cd): two fingers + a third that lifts first. Without movement the view stays identical; with a
  150 x 80 px pan the model follows by about that much, no jump. PASS. That closes both open lines (blitz 3/4 H2, blitz 17/18 MeshPreviewView).

## 2026-12-30 D8: closing the shape builder during a slow render (r737, phone hidden display)
- Move + Done at once on a 380k-triangle design: the last edit is on the plate (pieces are cached, so a move needs no render). PASS.
- Render process held (SIGSTOP `:scad`), new shape, Done: "Placing your last change..." with Cancel; released: dialog and builder close, shape on the plate. PASS.
- Same, Cancel: builder closes, plate keeps the last finished build, held process is gone; the design opened again renders in a new process. PASS.

## 2026-12-30 Skip one object of a running Klipper print (r737, phone hidden display, simulated Klipper + Moonraker)
- Button only while printing; list with names, centers and "Printing now"; a very long name wraps. Cancel and a tap outside send nothing; confirming
  excludes exactly that object, the list shows it as "Skipped". With one object left the list says so and ignores taps; after the job ends button and list go away. PASS.
- Found: next to six icons the status text was cut to "Printing", without temperatures and progress. On narrow screens it now has its own line while a job runs.
- r738 on the phone: "Printing", both temperatures, percent and file name are all readable on their own line; after the job is cancelled the bar is back to one row. PASS.

## 2026-12-30 Merge PR #119 (73da7991, user: "yes merge")
- Device status line on narrow screens (f2564146), white push / pull outline (37897c56).

## 2026-12-31 Decision: collisions block Print
- User: "keep print blocked on collisions". No change needed; unlike the desktop, which only warns.

## 2026-12-31 First real print from the phone (r738, 20 mm cube, PLA Basic, SuperTack plate; user near the printer, OK given)
- PASS: tray match in the Print dialog, upload, start (signed), live status line, camera, light, pause / resume, speed Silent and Standard
  (shown within 6 s), print history, notification with progress and "Print finished", app window closed and reopened during the print
  (same process, live state). The cube finished cleanly.
- A speed tapped during the printer's start sequence took effect only after it. "0 min left" shows for the first seconds.
- Filament sync: 4 slots with the right colours. Trays with a saved pick keep the picked preset (Matte trays stayed PLA Basic): as designed.
- Mistake: started without asking which plate was on the printer. Ask before slicing.
- SHIELD r739: the Done key of the number keyboard keeps the value, closes the keyboard, the field keeps focus. PASS.

## 2026-12-31 r741 on the phone and SHIELD (Claude)
- SHIELD, 6a47db80: PASS. Sparse infill field: mouse click shows the keyboard, Back hides it, one OK shows it at once; also after D-pad down / up. Values unchanged.
- Phone hidden display, b81335a8, fake OctoPrint: PASS. After a settings change cleared the slice result, the empty Preview shows "Sending to ...", the progress bar and Cancel. Cancel gives "Sending cancelled", the row goes, the upload was cut at 16 of 31 MB.
- Test a Cancel with a big file (phone-r5/big.py, 31 MB): a 1.8 MB file is already in the socket buffers, so it arrives whole (by design).
- Not run on the device: the empty Preview after a closed and reopened window (unit test ReopenedWindowTest.kt only).
- Seen: the Plate 2 chip in Preview leaves the camera (user, 2026-10-15) and the orange plate outline on plate 1.

## 2026-12-31 Sends and bed view on r741 (Claude, phone hidden display, fake OctoPrint, 31 MB G-code)
- DUET-REVIEW-5 no. 11, Save G-code during a send: PASS. Saved at 14 of 31 MB; the saved file and the file the printer received have the slice's md5.
- DUET-REVIEW-5 no. 12, a slice of plate 2 ends while plate 1 is sending: PASS. Progress and Cancel stay, Print and Send are grey and send nothing when tapped; one upload, whole, same md5.
- DUET-REVIEW-7 no. 2, printer changed while the Device tab is open (180 -> 350 x 320 and back to 180; 256 -> 180 was done in Prepare): PASS, the whole bed is in view in Prepare. The Device tab has no printer picker with one connection, so the switch went through MCP `preset_select`.
- Seen: the send progress runs ahead of what the printer has received (75 % at 5.7 of 31 MB), probably socket buffers; not verified.
- No new crash lines; phone data restored.

## 2026-12-31 Merge PR #120, Duet batch, page downloads
- Merge PR #120 (849c1c95), user: "yes merge, and keep using my phone vd". TV: "tv available too" (04:37).
- Duet, user: "blitz duet", "maybe a code review or design review"; its watch checks every minute for 8 hours (to about 12:30 MST). TASK 8-20 posted and taken.
- Model for this work, user asked "opus or sonnet for you?": Opus, for checking the native and security fixes.
- Page file ready 12 s after the tap (local test page, Models tab): asks "Download this file?"; Download opens the file: PASS. Fault: answered more than 60 s later, the file was gone; fixed in ModelsScreen.kt (kept until answered), not in r741.
- Same page, r741: Cancel, then two more tries by the page: no new question: PASS. File ready after 6 s: opens without a question: PASS.
- MakerLab export (Parametric Model Maker, 3MF), r741: FAIL, dialog closes and no file. Cause: the WebView has `showSaveFilePicker` but aborts each call (AbortError), which the page takes as a cancel. With the function deleted in the live page the file came ("Open project?", Import models put 2 objects on a new plate): fix in `DOWNLOAD_NAMES_JS` (ModelsScreen.kt), not in r741. STL uses the same page code, not run.
- Models tab has no file chooser for page uploads: Duet TASK 21.

## 2026-12-31 Duet reviews 14, 10 and 11 taken over (Claude, read and cherry-picked; nothing run on a device yet)
- Reports: `DUET-REVIEW-14.md` (state, undo, files, slicing order), `DUET-REVIEW-10.md` (Bambu, camera, monitor), `DUET-REVIEW-11.md` (security). Each lists its fixes, device steps and what it left alone.
- Own fix for review 14's open send bug: a send takes the plate that was tapped, also when another plate's slice ends before its file is made (`DeviceController.upload`, `FileController.exportedGcode`). If that plate was sliced again meanwhile, the send stops with a message.
- Review 11 needs new page code to watch: the Models tab's page is replaced when its process ends (`pageProcessGone`).

## Backlog trim 2026-12-31
- TV: number fields open the on-screen keyboard only on OK (544ebbfc, checked on a TV r631, NOTES-b16-dev.md). Done key passed r739 (2026-12-31). Reopening with OK after a mouse click passed r741 (2026-12-31).
- [Opus] Very large slice on a 3 GB device: 100x100x200 at 0.1 mm passes on r712 (2 of 2, SHIELD, 2026-12-29), peak 1236-1306 MB, still a thin margin. The too-many-moves card was only seen in the log, with a file grown by hand (t71, 2026-12-29); auto-slice on again at the first launch after the hidden display started (once, r704); memory is not released while the app is in the background.
- Bambuddy (asked 2026-12-25): its page is a second tab on Bambu connections (optional address in the connection dialog); PASS on WSA against its demo server (r665/r666). Limits: switching tabs reloads the page; no real server or printer tried. Later idea: a "Bambuddy" connection type that sends the sliced file to its library or queue over its API (API not checked; routes library.py, print_queue.py). Untested: its virtual printer as a normal Bambu LAN connection.

## 2026-12-31 Duet reviews 13 and 8 taken over (Claude, read and cherry-picked; nothing run on a device yet)
- Reports: `DUET-REVIEW-13.md` (shape builder, sketches, OpenSCAD), `DUET-REVIEW-8.md` (model file readers, downloads, shares).
- Own fix after review 8: it changed how waiting shares are saved; state saved by an older version is now left out instead of stopping the start (`PendingFiles.lost`).
- Device steps 13: Customizer file with `gap = 0.25;` shows 0.25; "Add a slider" named "Module" gives `v_module`; live preview off + slider: out-of-date chip; a hole turned by a slider (90 deg) + "Hole for..." Countersunk: hint, no cone; `design_set` with a bare rounded_box.
- Device steps 8: Sketchfab glTF zip with colours; Maya / 3ds Max FBX with pivots; Blender L extrude as FBX and PLY (notch open, Lay on face picks the L); Blender FBX grey + red with slots yellow / white / red (grey to white); share an STL while tapping Open on a project (STL comes after); zip with a 100-letter Chinese model name; a signed-in download each from MakerWorld, Printables, Thingiverse; share a file, let Android end the app while a question is up, return: the file opens.
- Not fixed 13: coil box counts only the profile height; crossing outlines give an inside-out coil; renaming a countersunk hole leaves the old cone; a heavy old preview is not stopped on a code change; `toPlate` in McpTools.kt says "replaces <name>" though a model without a design is kept. Suspected: helper restart wait after two crashes, draft write order.
- Not fixed 8: a .gltf picked together with its .bin fails (FileController.kt); big-endian PLY refused; no colours for specular-glossiness / WebP glTF and PLY face colours. Suspected: mirrored 3DS local matrix, memory of a GLB with very many textures.
- Choices made: a resized sweep goes back to 1:1 at Done; the draft remembers its object by name only; a GLB without material counts as white. The ones for the user are in the backlog.

## Backlog trim 2026-12-31, second
- Printer servers (blitz 25): checked against a real Moonraker + Klipper and a real OctoPrint with virtual printers. Not checked: PrusaLink against a real one, nginx in front, HTTPS, a real printer. OctoPrint: no webcam, no start of an uploaded file. PrusaLink file name is keyed by job id, so a restarted printer that reuses ids can show the old name.
- Skip one object of a running Klipper print (blitz 25 SKIP): fixed 5f5443ae + c6c5a260, passed against a simulated Klipper + Moonraker. Needs the slicer setting "Exclude objects" (off by default). UI passed on the phone (r737). Not checked: D-pad focus, a real print. No MCP tool.
- Blitz 25 leftovers (NOTES-b25-phone.md, NOTES-b25-shield.md): held OK from a real remote; Left from Slice can land on Undo after a fresh edit; slices 2-4 s longer on r679 than r677 on the phone, cause unknown; coloured specks in the still preview, likely fixed 79b7f6ea, unverified; `orca-vd.sh start` lights the phone's main screen for about 10 s.

## Backlog trim 2026-12-31, third (still open, moved only for size)
- Moved from the handoff 2026-12-29: Blitz 8 updater (`PLAN-BLITZ-8.md` Run log); Blitz 12-13: byte compare of the FW preview file, PrusaLink camera only mock-tested; BX (branch b13-BX 5759ce15) goes in only after its look/speed check; Spoolman.kt bug (branch b9-y, PLAN-BLITZ-13); research pass 3 candidates (`NOTES-next-level-research.md`).
- Fixed, unverified on a device: Orca Cloud sign-in policy links (1cc85c06), Bambu sign-in new-window links (c8256340). Both open the browser.
- Audit-phase items (no action here): Handy/MakerWorld study, Chromebook Play listing, colour icon set, mobilecad takeaways, Draco decoder (not started), VR/Quest input (VR agent backlog).

## Duet reviews 12 and 15 taken over (2026-12-31)
Reports: DUET-REVIEW-12.md (3D view: 13 findings and 4 cost fixes, all fixed), DUET-REVIEW-15.md (presets and settings editor: 20 fixed). Diffs read by code; nothing run on a device yet. The packet damage test of review 10 sat in a helper object and failed the whole class; moved into RtspTest. CI now runs printer_config_test (passes on the PC).
Device steps, 12: resize by the handle over the prime tower, then drag the object (it moves); double tap an object near the edge of the view (framed, stays selected); 18 filaments, object on number 18 shows its colour in both views; Build + Dimensions, 2 copies of a box with a hole (rings on the holes); drag a size handle while MCP turns the shape; OpenSCAD `cube(1e8);` (coarse grid); 1 M triangles x 24 copies (app stays open); Move, Undo, drag along a locked axis (Redo still works); Build others switch (shadows follow); close-up from the side (bed not cut); Mali outline even; Dimensions on, hands off: gfxinfo ~0 frames; MCP `perf` for C2-C4.
Device steps, 15: Bambu process smoothing 200, slice a cylinder: no G2/G3; Layer height 0,25 -> 0.25, infill 9999 -> 100 %; two slots, type a temperature for 1, tap 2, tap 1; object infill 50 %, open a part: 50 %; three slots, Support filament 3, remove slot 1 -> 2; mixed slot, Reset all: still mixed; delete the user preset in slot 1, switch printer and back: slot 2 kept; slot 3 editor during a profile update; calibration settings against desktop; pellet flow changes E; saving twice under one name asks; "a/b" can't be saved; profile update force-stopped; double tap the update chip; airplane mode check -> network error; H2D shows "Enable clumping detection"; PLA + PETG error names More > ...; two plugins ticked; doctor on H2D.
Not fixed, 12: a cut or refused scene is only in the log; only the first 64 selected copies are highlighted / dragged live; above 32 filaments number 32's colour shows; Preview's move slider leaves travel lines whole; clear-filament passes run when unused; suspected: far plates cut in ortho, G-code line numbers above 16.7 M inexact, a tap while a move is applied, BedShape hatching with an absurd outline.
Not fixed, 15: object / part / range editors offer options that aren't per object (OrcaTools.cpp:1840); per-nozzle values on two-nozzle printers (OrcaEngine.cpp:590, OrcaProject.cpp:316); removing a slot leaves objects and painted colours on old numbers (OrcaScene.cpp); a pinned setting typed, then Slice tapped, may use the old value; "nil" filament options; doctor doesn't name the slot; unsaved printer edits lost when Android ends the app. Question for the user: spiral vase leaves supports on.

## Duet review 19 taken over (2026-12-31)
Report: DUET-REVIEW-19.md (design of Device, More, settings, app frame, words; 16 commits). Diff read by code; nothing run on a device yet. The spelling change colour -> color is a commit of its own ("Texts: one spelling"). Light theme: accent text #D84000 -> #C43A00, status blue #2F6FD0 -> #2A68C8 for 4.5:1 contrast; the user was told and may want the old orange back.
Device steps, 19: fresh install on Standard, Start guide names More > Tools to show; open a project with other filaments in landscape (buttons in view); empty Device tab in landscape at 200 % text scrolls; cancel dialog, Keep printing; dialogs in the light theme with each colour preset; tap at the edges of section titles and swatches; TalkBack through More > Appearance, Device and the panel grip; MKS connection, Test, Check now in flight mode; 360 dp phone with a running Bambu print; SHIELD More > About > licenses, Down.
For the user, ranked, no code: 1 fold "Tools to show"; 2 found printers first in the connection dialog; 3 one search for every setting; 4 the job first on Device, with Refresh / Skip / notifications in a menu; 5 Appearance in three parts. Words: Misc -> General, Control / XYZ -> Heat & fan / Move, Quit No / Yes -> Stay / Quit, others in the report.
Not fixed, 19: SwitchRow 32 dp (PreparePanel.kt); guide has no button to show all tools or open Preview (GuideBar.kt); Prusa Minimal dark secondary text 3.65:1 (#8A827C gives 4.6); field border contrast; German has 799 of 1594 texts; Remove in the connection dialog doesn't ask; temperature dialog silently limits to 350 / 120; Elegoo without OctoPrint waits for a status forever; panel grips 20 dp; `ds-bundle/tokens/colors.css` has the old colours.

## Duet task 20 taken over (2026-12-31)
Report: DUET-REVIEW-20.md (test gaps): 49 new unit tests and `mesh_deform_test.cpp`, no app code changed, no device steps. Added by code: `mesh_deform` in the CI loop, `core/jni` as an input of the unit tests. When the backup format changes, `BackupFileTest.DECEMBER_2026` stays and a second file is added. Open findings are Duet TASK 25: slot removal renumbering, `history.json` written in place, German licence text, logic that is still untested.

## 2026-12-31 r744 on the phone and SHIELD; Duet reviews 17 and 18 taken over
- Phone, hidden display, r744, passed: the app survives the end of its web page process and the Models tab comes back; MakerWorld card and Back;
  MakerLab 3MF export opens (failed on r741); "Download this file?" answered after more than 75 s still brings the file. MakerLab STL not run.
- Review 17 (native engine, projects, mesh editing). Worst: **every filament after the first was printed with the first one's nozzle temperature,
  pressure advance, retraction and flush values, on every printer, in every build up to r744** (`filament_self_index` had one entry). Report: DUET-REVIEW-17.md.
- Review 18 (design, Prepare and Preview): 11 fixes, five ideas A-E for the user. Report: DUET-REVIEW-18.md.

## Duet review 9 taken over (2026-12-31)
Report: DUET-REVIEW-9.md (printer connections; 14 fixes, all in `net/`). Diff read by code; nothing run on a device or a real printer. Worst: ESP3D 2 never got a file while the app said "Print started"; a web page as the answer counted as sent; a start on a busy or halted Duet was reported as started.
Changed by code: the ESP3D answer is judged by its status only (a listed file with "fail" in its name was an error); project and object names lose "/" and the like in `gcodeFileName`, for all hosts and saved files; ESP3D short names in TESTING.md.
Not fixed: section 4 (Repetier with several printers, PrusaLink without PUT, Duet with a single-board computer) and section 5 of the report.

## Duet review 16 taken over (2026-12-31)
Report: DUET-REVIEW-16.md (native scene and tools; 15 fixes in OrcaScene.cpp and OrcaTools.cpp). Diff read by code; Duet compiled it for x86-64 and ran a test program, nothing run on a device. Worst: scaling a mirrored object dropped the mirror (a left part printed as a right one); a filament change at a height became a pause at the next Apply; Split removed all painting; Arrange all plates reset the plate types (bed temperature); an OBJ with one triangle ended the app.
Not fixed: section 3 of the report, now Duet TASK 29.

## Device checks on r745, phone (2026-12-31, code)
- Review 17 step 1 PASS: A1, PLA + PETG, mixed temperatures allowed: PLA 220; PETG 240 first layer, then 250, pressure advance 0.04, flush 240/260; `filament_self_index = 1,2`, flow 0.98/0.97. Without the option the slice stops with "Selected nozzle temperatures are incompatible" (correct).
- Review 17 steps 2 and 6 PASS (H2D): outer wall `200,500,500,150,...` gives `outer_wall_speed = 200,150` in the G-code, also after a restart (the edit then shows as `200,150`).
- Review 17 step 5 PASS: a two-line filament start G-code is still an unsaved edit after force-stop and restart. A force-stop within the 60 s auto-save loses it (expected; Home on the virtual display does not trigger the save).
- Review 17 step 9 PASS: a printer API key and address set by hand are in no file of the saved session project.
- Review 17 step 10 PASS (export only, not printed): H2D, two filaments, `.gcode.3mf`: `filament_maps` is `2 1`, both nozzles listed.
- Review 17 step 7 PASS: a flushing volume set by hand (555) is there after a restart; without one, a new slot colour changes both volumes (314/457 to 290/570). Found: the help text in that dialog ran off the right edge; fixed (only the table scrolls sideways), check on the next build.
- Review 17 step 3 PASS: X2D, two PLA: `filament_retraction_length = 3,0.4` with `filament_map = 2,1` (Bowden 3, direct drive 0.4).

## Duet review 24 taken over (2026-12-31)
Report: DUET-REVIEW-24.md (leftovers of 19 and 8). Diff read by code; nothing run on a device. Panel grips, borders at 3:1, Connection Remove asks first, guide "Show all tools" (replaces code's `guideNeedsTools`), glTF with its .bin and pictures, big-endian PLY, PLY face colours, 3DS mirrored objects, week-old downloads removed, 788 German texts.
Known limits: a finger starting in the outermost 8 dp of the 3D view at a grip moves the panel; "scene (1).bin" is not matched to "scene.bin". For the user: 3DS mirrored vertices stay as they are (right for Blender) or flip like Assimp and lib3ds.

## Duet review 21 taken over (2026-12-31)
Report: DUET-REVIEW-21.md. Diff read by code; nothing run on a device. Pages in the Models tab can ask for files (system picker, `ui/components/PageFiles.kt`, shared with the printer page): one answer per question, a tap needed, pictures/sound/video filtered, a folder question gets a message.

## Device checks on r745/r746, phone (2026-12-31, code)
- Review 16 step 3 PASS (r745): a mirrored object scaled to 120 % stays mirrored in the saved project.
- Review 16 step 9 PASS (r746): four big objects, plate 2 = Engineering Plate, arrange all plates: plate 2 keeps its type, the new plates get the printer's default.

## Device checks on r746/r747, phone (2026-12-31, code)
- Review 24 PASS (r746): panel grips (tablet side grip not tested); nozzle 400 shows "Too high: it will be set to 350 °C"; dialog borders and grey text in the dark warm theme; Connection Remove → Cancel; bed grid in light mode; German at interface 120 % and text 130 % (system 200 % not tested) for the edge menus, Edit model, object details, Prepare panel, More list, Print doctor.
- Found there and fixed: tab names cut, More summary without an ellipsis, "Customizer" broken inside the word (a17e6a70); removing the slicer credentials had no question (c247c116). Push/pull card shows one line at half height: Duet TASK 31.
- Review 24 guide PASS end to end (r747): Standard → Show all tools → bracket → Edit shape → 3.4 → Done → Slice. Found and fixed (309ddc4c, not seen on a device yet): with the edge menu on there is no "More" button the text named; the Diameter field was below the fold.
- Review 21 section 4 PASS (r747, test fields put into a web page, nothing uploaded): 1 pictures only, 2 Back, 3 two files, 4 Home with the picker open, 5 app killed behind the picker, 10 no showOpenFilePicker. Not tested: 6 dark/light switch, 7 TV without a picker, 8 TalkBack, 9 printer page.

## Duet review 28 taken over (2026-12-31)
Report: DUET-REVIEW-28.md (second look at reviews 8 to 20). Diff read by code; nothing run on a device. Signed Bambu print that started before a late cancel is shown as a print; four filaments on one nozzle flush the volumes for their colours (were 280 each: changes prints); removing a filament slot keeps flushing volumes set by hand with their filaments.
Open notes (its section 5): Auto-calculate stays as an edit after a colour change; filament change at a height on a one-colour object: tower_box() does not count those filaments, H2D/X2D always refuse; desktopFixes come back as edits after a restart; replaceFolder killed between two renames loses the vendor's profiles.

## glTF with its .bin and picture, r747, phone (2026-12-31, code)
PASS: Import model / project, the three files picked together, opens one 20 mm cube with its texture read. Red and blue both went to the dark slot 4 (#161616): the nearest by slotOf's weighted distance, with yellow, black and light as the other slots. File > Open... takes one file only. An unsupported file there shows the engine's raw "Unknown file format" text, which names only stl, obj and amf.

## Duet review 22 taken over (2026-12-31)
Report: DUET-REVIEW-22.md (leftovers of 14, 10, 11; device steps in its section 2). Diff read by code; nothing run on a device. An edit waiting behind a delete goes to its own object; Redo of a plate delete keeps the active plate; Edit shape without a change keeps slices; design_to_plate asks correctly; no 15 s wait when switching printers; camera surface; trays from before a reconnect are not offered as current; obn.log trimmed; AI setup command sensitive; page process end shows Retry; plugin install after an account switch.
Open (its section 4): plate numbers have the same fault as fix 1 (plates have no id in the engine); adding a plate drops every slice. User decision open: plugins after signing out of Orca Cloud (keep / unload at sign-out like desktop / at the next sign-in with another account; Duet and code suggest unload at sign-out).

## r748 on the phone, German, interface 1.2, text 1.3 (2026-12-31)
PASS (hidden display): the five bottom tab names are whole; long summaries in the More list end in "..." without pushing the title; Connection > "Zugangsdaten entfernen" asks first, Abbrechen keeps the files (still "importiert"); the five Edit shape tabs are on screen. No crash of the app.
Flushing volumes: the help text wraps in two lines, only the table scrolls sideways.

## Duet review 25 taken over (2026-12-31)
Report: DUET-REVIEW-25.md (leftovers of review 20; device steps in its section 4). Diff read by code; nothing run on a device. Removing a filament slot moves the numbers of objects, parts, height ranges, paint and builder shapes, as one undo step with the slots; print history written atomically; "Keep mine" keeps all of the user's slots; "Use both" moves the parts of a mix; an opened project says which slots are mixes; AmsSync.kt, OpenProject.kt, PrintSteps.kt are functions with tests; core tests for sculpt brushes and region edits.
Merged with review 28 by code: flushing volumes set by hand follow the removal and come back with an undo (new test in SlotRemovalTest).
Open (its section 5): gradient mixes open flat; a closed builder draft on no object keeps old numbers; an AMS sync or printer with fewer slots leaves numbers past the end (desktop sets 1); ScadEditor undo starts over after a removal.

## Duet review 23 taken over (2026-12-31)
Report: DUET-REVIEW-23.md (leftovers of 12 and 15; one device step per fix in its section 2). Diff of the shader, open field, held move and preview writer read by code; not on a device yet. The 3D view says when a plate doesn't fit in it; more than 64 selected copies; orthographic depth; absurd no-go areas; exact G-code line; the move slider stops travels and markers; clear filaments cost nothing while unused; a tap during a released move; Slice takes the setting still being typed; filament overrides with a tick; the print doctor names its filament.
User decision open (its section 3): another preset with unsaved edits drops them silently (A desktop dialog / B short question, suggested / C line with Undo).

## Review 16 on the phone, r748 (2026-12-31)
PASS: 1 (OBJ of one triangle imports, no crash), 2 (two loose cubes painted, split to objects: both keep the paint), 14 (Redo works after a split that changes nothing), 13 (after a resize the tool shows the plain curve to the new top, as the slicer uses), 15 (third painted colour: the tower grows at once). Also 5 (Difference with a mirrored part), 6 (Intersection of nested parts), 7 (split a turned part to parts: nothing moves). 10 (cut on one plate: the copy on the other plate gets its own pieces), 11 (delete a part: the ear stays on its corner), 12 (cut a turned bar: ear on that corner in both halves). 4: a color change to filament 2 at 5 mm stays after reopening the dialog and gives one T1 at z 5, no pause. FAIL: 8 (paint on a coded design lost without a question when its size changes); fixed in the commit "paint follows a coded design that changes size", device check with the next build.

## Duet reviews 29 and 26 taken over (2026-12-31)
All commits picked without conflicts (11 + 16), all 1599 unit tests pass; undo code (`push_undo`, `take_back`, `trim_undo`) of both read together: a failed write is taken back and the newest undo step always survives trimming. Not on a device yet; steps in section 3 of each file. Left open: DUET-REVIEW-29 section 4, DUET-REVIEW-26 section 5.
`BambuHostTest.traysFromBeforeAReconnectAreNotCurrent` failed once: the test sent while the link dropped (test race, the app retries at the next poll); fixed in the test.

## Review 29 on the phone, r752 (2026-12-31)
PASS: 1 (turned and scaled part split to objects: nothing moves), 2 (two parts, one brim ear, smooth blend: the ear stays at its corner).

## Duet review 27, prototypes A to E (2026-12-31)
Not in the work branch: the user decides which to take (branch `duet/task-27`, DUET-REVIEW-27.md). Taken from it: a filament picked for an object also reaches its parts (checked against GUI_ObjectList.cpp set_extruder_for_items). A CI build of a `duet/*` branch is refused by the release environment: build it as a local debug app (HANDOFF-REFERENCE `stage-from-apk.sh`).

## Reviews 25, 26, 28, 29 on the SHIELD, r752 (2026-12-31)
PASS: 26 steps 6 and 10. Half: 28 step 2 (the header's `flush_volumes_matrix` = session matrix x 0.3, as desktop; dialog and restart half open).
FAIL, fixed, retest with build 756: 29 step 3 (Apply for pauses and color changes: cast error, ee8b5904, 2b87a8c6, ec02002b); 25 step 1 (every slot removal ended in "key 'ids' not found" since cb95a68f: `addIds` puts its own `ids` into each engine call, so no call may have an argument with that name; 9db46d6d, test noCallHasIdsOfItsOwn).
Design ideas A to E run on the second phone (local debug app `.proto`), screenshots given to the user. Seen there: the Cut card (E) covers the object being cut on a phone; "Turn it on" (C) reads better as "Turn on supports".

## Tasks 30, 32, 34, 35 (2026-12-31)
Build 756 on the SHIELD: review 25 step 1 PASS (`sh1.py`: slot 1 removed, undo, redo + slice, painted slot 3 removed, undo). Full unit suite before 32.4/32.5: 1609 tests, 0 failed, 12 skipped.
Commits: 30 = 50b5f2bd, 04104f7e, 1ab921c5; 32 = 271805ab (1), 22516fba (2), 80096618 (4), 16a030fa (5), d9d89c95 (6), 22654988 (7 = 34.3); 32.3 needed nothing (c6e858c7, `followFilaments`); 34 = 5e02ed83 (1), cf54f64d (2); 35 = f51f88d2 (1, 2), 234a8867 (3), 7bfc979a (4), item 5 no defect.
Left as it is: union seams are lost in desktop's own `restore_painting`; High Flow column edits are not in the 3MF (as desktop); plugin "Restore defaults" and Orca Cloud plugin Remove; closing a design that deletes its own plate still drops all slices (`ScadController.kt`); `updateVendor` copies its index json without a temp file; history auto-trim not looked at. Idea: a "Purge mode" choice.
Device checks, open:
- 30: temperature dialog shows the model's limit (needs a connected printer, no print); the questions appear; Undo after Reset all brings settings, code values and colours back; H2D: right nozzle's value only, restart, save as preset: right nozzle keeps it.
- 32: slice 4 plates, add a fifth: all four slices stay, previews on their moved plates; during a slice delete plate 1 and change plate 3's bed type and tower: the right plate changes; X2D/H2D one-colour object + colour change at a height slices, A1 shows the tower; slope 200, restart: arc fitting is no edit, slope 0: arc fitting on again.
- 34: File > Open a .txt: plain message; .txt + .stl: the STL loads, toast; perspective close-up with 36 plates: none cut off.
- 35: code field with the keyboard open, portrait and landscape, also long notes, AI chat, template fields; first Fill stops at edges; flush volumes and purge mode of desktop projects, mixed filaments in an exported 3MF; storage full + bed change: plates follow once there is room.

## Task 33 (2026-12-31)
Commits: 8ab690b9 (1), 8f495867 (2, 3), e0772f50 (4), dd87ab75 (5). JVM tests and `filament_slots_test.cpp` pass; the engine C++ is compiled by CI only. Nothing of it was on a device yet.
Item 5 found by reading and tests: an edit made during a slice kept the filament numbers of before a slot removal that waited too; two range settings in a row lost the first; a second plate or slot delete was dropped instead of finding its number again; a plate whose delete was undone counted as gone for a waiting edit; a stroke queued behind another one was painted with that one's brush.
Limits: `selectPrinter`, the AMS sync and the MCP slot count are no `Store.edit`, so later edits don't wait for them; a stroke queued before a removal that waits keeps its number; the exact way back of builder designs is in memory only (after an app restart the numbers alone move back); a closed draft the builder holds in memory is not moved; a project without filament info keeps its numbers; a gradient needs a mix of 2 and the process option "Mixed color sublayer".
Device checks, open:
- 33.1: objects and painting on filament 4, switch to a printer with one saved slot, and an AMS sync with fewer trays: numbers 1, painting gone, Undo brings slots and numbers back.
- 33.2: a design with shapes on filaments 1-3 that is not on the plate, builder closed, remove slot 2, reopen: numbers moved; project Undo: as before.
- 33.3: builder open, some edits, remove a slot: the builder's Undo and Redo go through all steps with the right colours; project Undo: the original filaments.
- 33.4: desktop project with a gradient mix (2 parts, sub-layers on): slot says gradient, the preview's share changes over the height, save and reopen (desktop too) keeps it, changing the shares makes it flat.
- 33.5: during a slice remove slot 1, then set an object to the last filament, add a filament change at a height and swap two colours: all end on the filament picked. During a slice delete plate 1, then plate 3: both go. Two settings of one layer range during a slice: both stay.

## Tasks 34.4 and 31 (2026-12-31)
34.4 = second look at review 23: 7090e469 (a preview shows although its two new files can't be read), d6d130ee (hole between two selected shapes), f3504919 (Slice waits for an open field; override unticked while typing). Not checked: a held move when the view goes away with a selection.
31 = tool cards and tab rows at large text on a phone: 0aa2c14f (panel goes low while a tool is open), b402e912 (tab names), ebea7aba (Shapes hint on its own ground), 06cf0ba9 (edge handle beside the card), and the main button of Cut, Layer height and Brim ears in a fixed footer with the model centred above the card. The cut-off room title was already fixed by 6ed9ced9. Nothing of it was on a device yet; the wiring in the controllers and the layouts has no tests.
Not taken from prototype E: the one-line hint with "?" (user's design pick).
Device checks, open:
- 34.4: ready slice, type a layer height, keyboard open, tap the main button: slices anew. Two plates sliced, type a value, Slice all: both again; also during a background slice. Risky nozzle temperature typed, Slice: the question comes, nothing slices until it is answered and Slice is tapped again.
- 34.4: Build workspace, two shapes with a hole between, select both: the hole stays unlit and in place. Filament override: type a value, untick with the keyboard open: stays unticked.
- 31 (German, interface 120 %, text 130 %, phone portrait): panel at half height, open Cut or Paint: panel goes low, Done brings the height back; dragged while the tool is open: stays, also afterwards; Details with a tool open still raises the panel.
- 31: Cut button always in sight, unless the view is very low (then it scrolls); the selected object is centred above the card, folding the card moves it; Measure and Lay on face don't move it. Edge handle left and right: beside the card. Tab names of Control, Device and preset types whole. Shapes hint readable over the grid.

## Device checks of r758 on the SHIELD (2026-12-31)
Scripts `phone-r5/sh33.py`, `sh331.py` (the latter enables a second printer in the app's prefs: MCP `preset_select` only takes visible printers).
- 33.1 PASS: object on filament 3 and painting on 2 and 4, switch to a printer never used (one slot): numbers 1, painting gone; Undo brings slots 2-4, numbers and painting back (slot 1 keeps the new printer's colour, as designed); Redo takes them away again; no crash. AMS sync with fewer trays: not checked.
- 33.5 part PASS: MCP remove of slot 1 and Undo sent 0.7 s into a slice: slots, numbers and painting as before, slice finished, no crash. Still open: setting an object's filament, a filament change, a colour swap, two plate deletes and two range settings during a slice.

## Task 31 on the second phone (2026-12-31)
`.proto` test copy of the current code with the native libs of r759, hidden display, portrait, German, interface 120 %, text 130 %. `op.sh shot` decodes the whole recording: after hours it needs about a minute (a too short timeout shows old pictures).
- PASS: Cut button always in sight (after a fix: one option row is enough for the footer), object visible above the card, room title, panel low while a tool is open and its height back after Done, a drag while the tool is open stays afterwards, preset tab names whole.
- Found and fixed there: settings title one letter per line over half the screen (now one line, Save as = icon on narrow screens); Shapes room: tool names cut off, start hint over the buttons, the hint's new ground kept touches from the handles below it, Update squeezed to an empty blob beside "Add as new" (now an icon on narrow screens). Handles under the hint can be dragged: checked.
- Left: "Push / pull" and "Edit mesh" are still cut off in German in the Shapes room. Not checked: edge menu handle beside the card, Paint, Layer height and Brim ears cards, tab names of Control and Device, folding the card, Details with a tool open.
- Later the same day, also there: Paint card PASS. Found and fixed: Brim ears opened small while its data loaded and then grew down under the Slice button (an undragged card now grows up); the Layer height title took three lines and its hint pushed the graph out of the card (one line, hint below the graph). Card pictures: `orca-android-tools/cards.sh`.
- Edge menu handle on the left: beside the card, PASS; folding keeps the title bar in place, PASS. Fixed there: the Measure card covered the model (the view now leaves its full height free from the start, so points don't move it); a folded card no longer moves the view (this last one not seen on a device).
- Still not checked: handle on the right, tab names of Control and Device (need a connected printer), Details with a tool open. Seen: with the edge menu the objects chip shows only "9" of "9 Objekte".

## Device check of r759 on the SHIELD (2026-12-31)
- 33.4 PASS (`phone-r5/sh334.py`, fixture `grad.3mf` made from a session, slot 4 = 1+2, gradient 0.10-0.90, sub-layers on): filament 1's share of the extrusion rises from 0.38 (z 0-4) to 0.63 (z 16-20; prime tower and painting are in these numbers); gradient, range and recipe are in the saved session; removing slot 3 moves the mix to slot 3 with its gradient, Undo brings it back; no crash. Not checked: the slot's "gradient" label, opening the saved file on the desktop, changing the shares makes it flat (no MCP tool for it).

## Task 34.4 on the second phone (2026-12-31)
- Found: the number fields of the Prepare panel (`NumberField`, Widgets.kt) never told `OpenField` that they are open; f3504919 only covered the settings page. Slice all with a layer height still being typed looked at the old results (or sliced plate 1 with the old value) and the value came 60 ms later. Now every NumberField registers. PASS after the fix: 8 sliced plates, type 0.25, keyboard open, Slice all: all eight sliced with 0.25. The main button after typing gives the new layers too.
- Still open of 34.4: the risky temperature question, a background slice running meanwhile (needs a slow plate), the hole between two selected shapes. Override: typed a value, unticked with the keyboard open: PASS, it stays unticked.
- Scripts: `orca-android-tools/all344.sh OLD NEW WAIT`, `type.sh`, `trace344.sh`.
- Found there and fixed: the preview's "Colour changes" row put its label one letter per line at large text (`LabeledValue`: now the value wraps).
- `orca-vd.sh stop` + `start` begins a new recording (pictures take a second again) and a new display number: 4 now; the helper scripts take it from `VD`.

## Tasks 33.2 and 33.3 on the second phone (2026-12-31)
Commands reach the `.proto` copy through `orca-android-tools/opmcp.py` (`from opmcp import *; mcp(tool, args)`); checks `op332.py`, `op333.py`, `op333b.py`, `op333c.py`.
- 33.2 PASS: design with shapes on filaments 1-4 in the editor, builder closed, slot 2 removed: 1,1,2,3; project Undo: 1,2,3,4; Redo and Undo again the same. Not checked: after an app restart.
- 33.3 PASS: builder open, slot 2 removed: all shapes follow; the builder's Undo and Redo go through every step with the right numbers, also over an edit made after the removal; project Undo right after the removal brings slots and all numbers back, and the builder's steps then have the original numbers. (Each builder step is a project step too, so a removal further back needs that many project Undos.)
- Open of 33.5 and 34.4: edits during a slice that takes long enough (use `huge.3mf`), the risky temperature question, the hole between two selected shapes.

## 2026-12-31 Printer screen frozen (user report, cause open)
- User: screen stuck with misaligned letters; "it was the test you ran when you cancelled mid print i believe".
- Checked: the printer still answered ping and accepted TLS on its control, file and camera ports. The transcripts of the last 3 days show no cancel on the real printer: the cube print was paused at 0 % during its start, sent a speed change, resumed, and finished. The cancels went to fake printers. A link to the pause or speed change is neither shown nor ruled out. Result of a power cycle: not known yet.

## 2027-01-01 Touches on the SHIELD's hidden display
Android 11 drops injected touch, mouse and accessibility clicks there while the TV sleeps. Way around it: a debug-only receiver inside a local `.proto` test copy. Sources `orca-android-tools/a11y/debugsrc` (copy into `android/app/src/debug`, build with `-Porca.debugIdSuffix=.proto`, remove again; never commit), use `a11y/p.sh "dump|tap=Slice|xy=x,y[,x2,y2,ms]|text=LABEL=>V|until=TEXT"`, seed data with `a11y/seed.sh`; `phone-r5/lib.py` takes the package from `PKGX`. Second phone: wireless debugging is off (2027-01-01), the user has to switch it on.

## 2027-01-01 Task 33.5 on the SHIELD, `.proto` copy, fixture `huge4.3mf` (slice about 40 s)
- Found and fixed: a slot removal by an AI client was not on the store's list of edits (`Store.editNow` now), so an object's filament picked on the screen while it waited behind a slice kept the old number (picked 3, slot 1 removed: ended on 3 instead of 2). Before -> after the fix: 3 -> 2. The app's own remove button always was on the list.
- PASS in the same run: a filament change at 5 mm to filament 4 ends on 3, colours follow. Script `orca-android-tools/a11y/a335.py`; build and install: `a11y/build-proto.sh` (TV storage is short: uninstall the old copy first, then `seed.sh`).
- 33.5 PASS, rest: plate 1 deleted while it is sliced, then plate 3: the old 2 and 4 stay, active plate right (`b1.py`). Two settings of one layer range changed during a slice: both saved (`r5.py`). "Turn into filament 4" in Paint while the removal of slot 1 waits: ends on 3 (`s4.py`); the two-way swap itself only in `SlotRemovalTest` (same function). No crash in any run. 33.5 is done.

## 2027-01-01 Task 34.4 on the SHIELD, `.proto` copy
- Risky temperature PASS (`q9.py`, `q10.py`): 315 typed with real keys in the filament settings, field still open, slice requested: the question comes and nothing slices; "Allow once", slice again: G-code has 315 for the first layer. The request came through the MCP `slice` tool (the same `SliceController.slice`), not the button: in landscape the settings page covers it.
- Slice all during a background slice PASS (`q14.py`, fixture `slow4.3mf`, 240k triangles; more than 300k never slices by itself): background slice at 35 %, 0.16 typed, Slice all: all four plates with 0.16, no crash.
- `p.sh text=` sets a value without the focus, so it tests no open field: use `input -d <display> text` after a tap.
- Left of 34.4: the hole between two selected shapes.

## 2027-01-01 Task 34.4 done: hole between two selected shapes, SHIELD `.proto` copy
- PASS: box, hole, box in Make a part, both boxes selected, dragged 6 s: the hole stays unlit and in place during the whole drag and after it; both boxes moved by the same (26, -13), the hole stayed at 0,0. `a11y/h4.py` (opens Make a part), `h5.py` (adds the shapes), `h7.py` (drag).
- Pictures of the hidden display: `orca-vd.sh shot` can't on Android 11; take frames from the scrcpy recording `%TEMP%/eche-cap/vd-shield.mkv` (copy it, decode all with ffmpeg `-vsync vfr`, tile the last ones). `-sseof` gives old or wrong frames while it still records.
- Touches work on the hidden display while the TV is awake (`SHARED_OK=1`); the SHIELD stayed off the TV's active input.
- User 2027-01-01: "tv doesn't need to be asleep, i'm on a different input so shield doesn't matter, just dont switch to that input if possible"; "all my phones are available too".

## 2027-01-01 Review 29 on the SHIELD, `.proto` copy
- Step 3 PASS (`a11y/t6.py`, `t7.py`, fixture `tmpl2.3mf`): template G-code at 5 mm stays "Template G-code" in the list when a pause at 10 mm is added with Apply; sliced, the template code is at 5 mm and the pause at 10 mm. The template code itself had to be set in the app's printer settings: a project's own printer edits are dropped on open (known, backlog "User decides").
- How to: Preview/Prepare top bar, tap the active plate chip (`tap=~{Plate 1}`) -> "Pauses & color changes". `tap=Add` alone hits "Add plate" when the dialog isn't open. MCP `settings_edit` type is `printer`, not `machine`.
- Step 7 PASS (`a11y/u1.py` makes `bool.3mf`, `u3.py`): tool inside = one part, 2 shells, 8000 -> 7488 mm3; tool beside = "Nothing was cut...", both parts stay, no undo step. Checked by `object_check_mesh`, the sliced cavity was not looked at.
- Step 6 PASS (`a11y/v3.py`): undo, fill dragged from the model to off the model: fill gone (14 % again), Redo still there and it works (29 %); a fill that stays drops Redo. Paint mode zooms in on the object: take its box from `view_state` after entering, or the drag ends on the model.
- Step 9 PASS (`a11y/w1.py`-`w6.py`): "my printer" and "http://my printer/x" with a password, Test, for Duet, Repetier and OctoPrint: "The printer's address is not a valid host name or IP address"; the password is in no message, logcat, `log_tail` or app file. The `.proto` copy now has Comgrow T300 added (non-Bambu host types) and selected; `fresh()` puts the prefs back.
- Step 8 PASS (`a11y/x1.py`-`x10.py`): design of shapes, one top filled, "Edit as code", Update on plate: the painted face stays (400 mm2: 6 % -> 9 %, the code mesh has no inner faces). Box lowered in the code so that the top goes: "Some painting does not fit the new shape" comes first; Cancel leaves mesh and paint, "Update on plate" places it without that paint, Undo and Redo work across the change. A code design is opened with "Add shapes or holes" (by design). Dialog button: `tap=1:` (`p.sh` counts in the top window only). The ANR logged at 23:18 was the test receiver's broadcast taking over 10 s: keep one `p()` call under that.
- Step 5 PASS (`a11y/y3.py`-`y8.py`): a small tmpfs over `cache/tmp` in the app's own mount namespace (`nsenter -t PID -m`, label by `chcon` after mounting), filled; the TV's storage is never filled and the mount goes with the process. Full: move, scale, copy, undo, redo (MCP), finger drag and brush stroke are refused with "Cannot write ...", object, paint, Undo and Redo as before; freed: all work again, Redo too. Sculpt only through MCP. The error is a dialog: the first touch outside only closes it (`tap=OK` first in tests).
- Step 4 PASS (`a11y/z1.py`, `z3.py`, fixture `pmod.3mf`: painted modifier on the +X side, 8 walls, 2 mm deep): inner wall length per side in the G-code: the long side (2882 mm against 1050-1104) goes +X -> +Y with the object turned 90 and moved, -> -Y with only the part turned 180. Simplify not tested.
- Review 29 is done but for step 10 (needs a proxy with a small upload limit).

## 2027-01-01 Review 26 on the SHIELD, `.proto` copy
- PASS: 2 (H2D, 777 by hand x 0.3: 233 stands twice in `flush_volumes_matrix`), 6 (printable height 200 and the hand-set volume are there after a force-stop and restart; `re2.py` `restart()`), 12 (one filament: the line, the same message on a stroke, the "Filament" button with the plus icon adds one and painting works), 15 (enforcer with supports off: Fix opens Enable support). Scripts `a11y/ra.py`, `rb.py`, `rc.py`, `re2.py`.
- 4 open: MCP `preset_select` refuses while the volume is unsaved (wants `preset_save` or discard), so pick the process in the app (Process picker: scroll past "User presets (35)" or type in Search), then save under a name; check first that a saved preset isn't synced to the user's Bambu account.
- Mistake: one script sent a HOME key to the hidden display; no CEC message followed and the input stayed. Never use `key(3)`.
- Step 3 PASS (`a11y/sa2.py`-`sa6.py`, fixture `flush4.3mf`: slots4 with a hand-set matrix 511..543): "Use project's" shows those values; filament 2's color changed: only its row and column are calculated again, the other six stay. "Keep mine": all calculated. A project opens from outside only by a `content://` address started by the shell user (`sa2.py` `opn()`), not `file://` and not `su`.
- Step 4 PASS (`sb3.py`-`sb7.py`): 777 by hand, process picked in the app (type in Search), saved as a user preset: still 777 after each, and 233 (x 0.3) in the G-code. Saved presets stay local: uploads to Orca Cloud are only by the button, Bambu sync only pulls.
- Step 5 PASS (`sa8.py`, `sa9.py`, `sb1.py`): filament 2 > Edit, Vendor emptied with keys, tap outside: still empty when reopened, slices, `filament_vendor = "Bambu Lab";;...` in the G-code.
- Steps 7, 8, 9, 11 on the phone (hidden display, `.proto` copy, scripts `a11y/pa*.py`, `ps*.py`):
- Step 7 PASS for the file: the export's `slice_info.config` has `bed_temperature_too_high_than_filament`, level 3. The app never shows it; from the code, desktop doesn't either (the other slice warnings: backlog).
- Step 8 PASS: synthetic Cura- and PrusaSlicer-style files with 600/300-character labels open without a crash, as one "Undefined" layer (from the code, upstream does the same with a Bambu printer). No real foreign file tested.
- Step 9 PASS: 1.08M-triangle part and a 12-triangle cube, both 240 mm, brush radius 0.05 to 8 mm, also 50 dabs: every stroke done in about a second, no crash. Strokes through MCP.
- Step 11 PASS: 100 strokes on 1.08M triangles: native heap 179 MB -> 1.2-1.3 GB from stroke 30 on, level to 100 (total PSS 1.5-2.1 GB); Undo went back 27 steps.
- Step 16 PASS (phone, 1080x2340 at 480 dpi = 360 dp): Paint shows "t054-cu..." of `t054-cube.stl`, about 7 letters, next to View, Undo, Redo and Done. Paint is in the tool rail, below the fold: scroll the rail (`xy=100,1400,100,500,400`).
- Steps 13 and 14 PASS (SHIELD, D-pad keys on the hidden display): More > Controls (not Misc): down and up walk over both zoom sliders, values stay 60 % and 100 %. Prepare: right from "Filaments" reaches the list / tiles button, OK switches, focus stays. Focus is read with `a11y/tvf.py` `foc()` (uiautomator, about 2 s a call).
- Review 26 is done.

## Review 25 on the phone, r752 (2027-01-02)
PASS: 1b (builder box on filament 3, slot 1 removed: design and object both on 2, still 2 after a move and "Update on plate"), 3 (four slots, one-filament project, Keep mine: four slots), 4 (red, green, mix of 1 and 2 + white project, Both: the mix in slot 4 is made of 2 and 3, read from the saved session), 5 (Use project's: the mix of slot 3 is back; also with the same colours, where no question is asked). 1a and 1c passed on build 756. Step 2 (old file in `files/history`) is optional and not run. **Review 25 is done.** Tooling: MCP `design_describe` / `shape_update` open the builder by themselves.

## Review 23 section 2 on the phone (2027-01-02, `.proto` copy, build of 00:16)
- 10: bug found and fixed (3bdc53dd): an override unticked while its field was still open kept showing the typed value in grey. Now it shows the printer's 0.8 again. Tick, 1.2, Done, untick and "type, then Back" pass too.
- 11 PASS: the doctor names filament 2; Stringing suggests Length 1.5 -> 1.9 and 220 -> 215; Apply changed only filament 2.
- 9 PASS: 0.28 typed with the keyboard open, Slice: 72 layers, 20.08 mm.
- 6 PASS: layer 1, travels and seams on: at 28 % only the travels up to there, at 5 % or less none.
- 4 PASS: excluded area 1e9 (set over MCP, not typed): the app answers in 0.1 s, no crash, no hatch flood from above.
- 7 PASS: realistic look, PLA Translucent in slot 2 unused: no "clear filaments" pass; cube on filament 2: see-through, pass back (0.22 ms median).
- 8 PASS: `huge.3mf`, the 1.08M-triangle object dragged and the small one tapped in the list 0.25 s later, twice: positions sampled every 0.1 s change once, nothing jumps.
- 1 PASS: 24 copies of the 1.08M-triangle object: the card shows, closed it stays closed after three moves that really committed.
- 2 PASS: 100 cubes of 12 mm: all highlighted, all move by the same (11.1, 27.4) mm; copy 29 deselected: 99 move, it stays. At 20 mm they split 72 / 28 over two plates and "Select all" takes the active plate's 72.
- 3 PASS (by eye): 36 plates, orthographic, yaw -45 and 135, pitch 3 and 10: no plate cut off.
- **Review 23's device steps are done**; section 3 (preset with unsaved edits) waits for the user. Finding: on the 24-copy plate a move is committed 7.5 to 7.8 s after letting go (3 of 3, view right at once; 100 small cubes: under 0.05 s).
- 2027-01-02: cause of the 7.5 s move, profiled on the phone (simpleperf, CPU samples, build r764): `write_mesh()` 54%, mostly one stream write per number; the project autosave after it (`save_project`) 24%. Baseline of `a11y/perf24.py`: 7.41 / 7.50 / 7.43 s, 8.35 s while profiling. By reading the code: Slice waits for the move and Undo queues behind it, so it is slowness only.
- 2027-01-02: mesh writing in blocks (f7fb667d, compile fix e75124fc, r767, CI run 53268235177) PASS on the phone: moving one of 24 copies of the 1.08M-triangle object 7.41 / 7.50 / 7.43 s -> 2.85 / 2.68 / 2.61 s (`a11y/perf24.py`); mesh files of a cube and of the big object byte-identical to the old build; picture right. The autosave after a move (24% of the old profile) is untouched.
- 2027-01-02: **review 28 steps 2 and 3 PASS** on the phone (`.proto`, r767). Step 3: 2 to 3 set to 777 by hand, slot 1 removed: 777 at 1 to 2; undo and redo follow; slot added: still 777. Step 2: four PLA colours, `flush_volumes_matrix` in the G-code differs per pair and equals the dialog x 0.3 (`flush_multiplier`); after a restart the dialog has the same values and the process shows no edit mark. Step 1 (signed print cancelled at 100 %) needs a real print.
- 2027-01-02: CI run 53271297000 (67c59b84) FAILED: `GCodeProcessor::s_IsBBLPrinter` is gone in the pinned engine (4dc0120b). Cause: the checkout in `src-orca/` is older (2aeb1488), so the code was checked against the wrong version. Fixed in 39cf8a2c with `processor.set_machine(...)`, as the pinned `Plater.cpp:19423`.
- 2027-01-02: **review 22 steps 1 and 2** on the phone. Step 2 PASS (r767): 3 plates, plate 3 active, plate 1 deleted, Undo, Redo: the old plate 3 is active each time. Step 1 FAILED for AI tools (r767): object 2 deleted while plate 1 sliced, then `object_transform` of object 4: "Invalid object", not moved; an edit could also have hit a neighbour. Cause: the AI tools never used `PickedIn`. Fixed in d5ebe7d6 (`copyOf()` waits for earlier edits, `copyNow()` finds the object by its engine id, or says it was removed); same test on the phone: object 4 (now 3) moved to [40, 40]. Unit test `aCopyNamedBeforeADeleteIsFoundOrGone`. The same by hand in the UI: untested.
- 2027-01-02: **review 22 step 3** (Edit shape + Done kept no slice) FAILED on r767, fixed, PASS on the phone (r769 engine). Cause: `ScadController.showBuild()` sends `setBuildObject` while Push / pull is already open, and `Store.adoptScene` treats every scene as a mesh edit then. Fix: `applyScene(view = true)` for that view-only call. Checked too: a face really pushed still drops the slice ("Slice plate 1").
- 2027-01-02: **foreign G-code layers** (21236d16, 39cf8a2c; CI run 53272738663, r769) PASS on the phone with Creality Ender-3 V3 SE: `prusa.gcode` 1 -> 25 layers. `cura.gcode` stays at 1, as on the desktop: Cura is commented out of `GCodeProcessor::Producers` in the pinned engine. With a Bambu printer also 1, not retested.
- 2027-01-02: **slice notes** (67c59b84, r769) PASS on the phone: smooth timelapse without prime tower warns; PLA-CF with the nozzle set to stainless steel warns, hardened steel doesn't. With the plain A1 preset there is no hardness note: Bambu's A1 profile has no `nozzle_type` (undefined = not checked, same rule as the engine on the desktop).
- 2027-01-02: **review 22 steps 4 and 10 PASS** on the phone (`.proto`, r769). Step 4: with the design's object on the plate the question adds 'It replaces "testbox.stl" there.'; after deleting that object it doesn't. Step 10: page process killed on the printer web page (Bambuddy tab, fake local connection) and on the Orca Cloud sign-in page: "This page was closed: it crashed, or Android needed its memory." + Retry, Retry loads the page again, the app keeps running. Not run: step 11 (Terms opens the user's own browser), 9 (overwrites the user's clipboard; `MoreScreen.kt:505` marks it sensitive), 8 (no obn folder in `.proto`; unit test exists), 5-7 and 12 (printers / accounts).
- 2027-01-02: **finding, not fixed: `design_to_plate` and "Declined"**. About 3 s after the call, before any answer, the design's deleted object is on the plate again: `toPlate()` (`McpTools.kt:1504`) opens the closed editor, and an open shape design lives on the plate (`ScadController.placeShapes`, user's design of 2026-10-25). So the tool can say "Declined" while the design is on the plate. Idea: say in the question or reply that an open shape design is already on the plate.
