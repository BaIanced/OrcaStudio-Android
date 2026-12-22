# Blitz 14: review of f20eda66..f3eb67d9

Read-only. The mesh readers are excluded. Everything comes from reading source: nothing was compiled, tested or run on a device.
K = `android/app/src/main/java/app/orcaandroid`.

## Findings, ranked

### 1. HIGH: the PrusaLink camera cannot work against Prusa's PrusaLink server
- `K/net/HttpHosts.kt:442` parses `/api/v1/cameras` as a bare array: `JSONArray(list)`.
- The server (Prusa-Link `prusa/link/web/cameras.py`, `list_cameras`, line 130 on master) returns `{"camera_list": [...]}`. Prusa's own web client reads `result.data.camera_list` (Prusa-Link-Web `src/printer/components/cameras.js:60`).
- The published openapi.yaml does say "bare array", so the code follows the spec, but the spec is wrong.
- Effect: every call throws "The printer sent no camera list". The probe (`K/ui/device/CameraCard.kt:69`) turns any exception into "present", so the card shows even with no camera, and Start always gives `camera_broken`.
- The unit test uses the same wrong shape, so it passes: `android/app/src/test/java/app/orcaandroid/net/HttpHostsTest.kt:375`.
- Fix: accept both the object and the bare array; add a test with `camera_list`.

### 2. MEDIUM: Start on a Moonraker camera can crash the app
The live loop catches only `IOException` and `IllegalArgumentException` (`CameraCard.kt:87,91`). Two other exceptions can escape the `LaunchedEffect`:
- `ClassCastException`: a `snapshot_url` with a non-http scheme (`ftp:`, `file:`) fails the cast at `HttpHosts.kt:28`. The target at line 293 is never checked for http/https.
- `JSONException`: `jwtLogin` parses the login reply unguarded (`HttpHosts.kt:255`), so a proxy that answers 200 with HTML triggers it. Needs a user:password login.

The probe swallows both and shows the card, so the crash comes on Start.
- Fix: refuse non-http(s) targets, turn the login parse failure into an `IOException`, and catch `Exception` in the loop (rethrow `CancellationException`).

### 3. MEDIUM: settings edits are dropped without the question
- `projectDirty` is raised only by `Store.applyScene` (`K/ui/Store.kt:225`). Preset edits go through `editOverridesNow` (`K/ui/PresetController.kt:442-452`), which never sets it.
- Opening a project calls `selectPrinterNow` (`K/ui/FileController.kt:216`), which resets `overrides` to empty (`PresetController.kt:149`).
- Effect: save, change process settings, open another project: `confirmDiscard` (`FileController.kt:170`) returns true at once and the edits are gone. The same happens on an empty plate with only settings changed.
- Fix: set `projectDirty` in `editOverridesNow`.

### 4. MEDIUM: Ctrl+N clears the project without asking (older than this diff)
- `K/ui/MainActivity.kt:233` calls `vm.files.newProject()` directly. The menu asks when `projectDirty` (`K/ui/prepare/PrepareOverlay.kt:702`).
- `newProject` (`FileController.kt:424-431`) also clears `projectDirty`. Deleting the objects is an undo step, so Undo may bring them back; not tested.
- Fix: send the shortcut through the same confirm.

### 5. LOW
- **Uncapped text replies:** `finish()` uses `readText()` with no limit (`HttpHosts.kt:173`). `getBytes` calls it for error statuses, so a third-party snapshot host can send an endless error body past the 10 MB cap. The webcam list is uncapped too.
- **Wrong message on timeout:** `guarded` turns a timeout into a plain `IOException` (`HttpHosts.kt:69-70`), so an unreachable printer that times out shows `camera_broken` instead of `camera_unreachable` (`CameraCard.kt:88`).
- **Hanging deferred (older):** `askOpenAsProject` overwrites `openAnswer` with no pending check (`FileController.kt:248-253`), as does `askFilaments` for `filamentAnswer`. If a second request arrives while one is open, the first coroutine never resumes. `confirmDiscard` has the check.
- **By-object spacing (older):** the desktop adds twice the object skirt offset to `clearance_radius` and sets `object_skirt_offset` (`src-orca/src/slic3r/GUI/Jobs/ArrangeJob.cpp`, `init_arrange_params`). `arrange_plate` in `android/core/jni/OrcaScene.cpp` sets neither, so by-object plates with per-object skirts can be packed too tightly.

## Arrange change: no bug found
Compared with the desktop's `update_arrange_items`, `get_shrink_bedpts` and `ArrangeJob::process`:
- The call order matches, minus the optional Y-axis alignment. Shrinking before the plate shift is right.
- The bed also grows by the spacing beyond the brim, so with the default 1 mm margin and no brim, parts may sit about 1 mm plus skirt room from the edge.
- Excluded zones move with the grown bed when printing by object. By hand calculation the gap stays safe, but is larger than needed for zones at the right or back.

Behaviour to check on a device:
- A part that fits the bed but leaves no room for the skirt no longer fits. Alone it stays where it is; with others it goes to a new plate. The desktop does the same.
- Round beds: the shrink moves each point by the same X and Y amount, so the result is no longer a circle and the nester takes its slower general-polygon path (`src-orca/src/libslic3r/Arrange.cpp:455-467`, `to_circle`). With a wide skirt, points near the axes could cross. Inherited from upstream; `parallel = false` may make it slow on a phone.

## Looked sound on reading
- **Credentials:** followed only to the same scheme, host and port on redirects. Moonraker's login goes to the printer's host only, never from https to http. Another port on that host does receive it.
- **Snapshot size and threading:** success bodies are capped at 10 MB and 20 s; network and decoding run on `Dispatchers.IO`.
- **MCP adb socket:** `allowedPeer` (`K/ai/McpServer.kt:95-98`) accepts root, shell and this app only, and refuses when the uid cannot be read.
- **Discard question:** both answers complete the deferred, and a second request is refused rather than left hanging.
- **Preview writer** (`android/core/jni/Preview.cpp:28-80`): flushes the tail and checks for write errors before finishing.
- `openModels(append = false)` skips the question, but its only caller is the debug-only intent (`MainActivity.kt:191`).

## Recommended next step
Fix 1 and 2 together in `HttpHosts.kt` and `CameraCard.kt`, with tests for `camera_list`, a non-http snapshot URL and a non-JSON login reply. Then do 3 and 4 as one small change to the unsaved-work check. Before release, arrange once on a round-bed printer and once with a near-bed-size part and a skirt.
