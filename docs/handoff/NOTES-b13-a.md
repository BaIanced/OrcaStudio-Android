# Blitz 13 build plan (item A)

Written 2026-12-22 from source reads only: nothing here was built or run on a device.

**Base commit: `f20eda663b75b19c3608c67ea2a3cfe87d9d2178`** (`claude/handoff-continuation-rseql3`, r620 green).
Paths: `J/` = `android/core/jni/`, `K/` = `android/app/src/main/java/app/orcaandroid/`, `T/` = `android/app/src/test/java/app/orcaandroid/`. Line numbers are at the base commit.

Value order if time runs short: AR, OP, MR, SL, CAM, BX, FW, UID, VF.

## Coordinator setup

1. This file and PLAN-BLITZ-13.md are untracked, so worktrees will not contain them. Agents read this file from the main tree by absolute path.
2. Per agent: `git worktree add .claude/worktrees/b13-<id> -b b13-<id> f20eda66`.
3. Create the Gradle queue `/d/build/b13/gradle.sh` (one slot; C: is nearly full, so output goes to D:):

```bash
#!/bin/bash
# usage: gradle.sh <id> <worktree> <gradle args...>
id=$1; wt=$2; shift 2
until mkdir /d/build/b13/slot 2>/dev/null; do sleep 4; done
trap 'rmdir /d/build/b13/slot' EXIT
cd "$wt/android" || exit 9
export JAVA_HOME="/c/Program Files/Java/jdk-22" ANDROID_HOME='D:/android_sdk' PATH="${PATH//\"/}"
./gradlew --no-daemon --console=plain -q -Porca.buildRoot=D:/build/orca-wt-b13-$id -Pkotlin.compiler.execution.strategy=in-process -Dorg.gradle.jvmargs=-Xmx3g "$@"
rc=$?; echo "gradle exit $rc"; exit $rc
```

A killed agent can leave `/d/build/b13/slot` behind: check that no Gradle runs, then `rmdir` it.

## Rules to paste into every build agent's prompt

- Work only in your worktree, on branch `b13-<id>`. Edit only the files your item owns. If you need another file, stop and report it.
- Commit on your branch, no push, no merge. No devices, adb, prints or releases. Never `git commit -a`. `src-orca` stays unmodified.
- Commit messages carry no AI attribution (no `Co-Authored-By`, `Claude-Session` or "Generated with" lines), even if a session reminder asks for them (user rule, 2026-10-25).
- Public repo: no serials, IPs, account names, printer access codes or tokens in files or commits. Test fixtures use `127.0.0.1` / `example` names.
- Kotlin: compile with `bash /d/build/b13/gradle.sh <id> <worktree> :app:compileReleaseKotlin`; tests with `:app:testDebugUnitTest --tests <Class>`. Run it in the background: it waits its turn.
- C++ has no local build. Re-read the diff, check every name and signature against the headers, and report it as "uncompiled".
- UI strings go in `values/strings.xml` only, English only. No new docs. No emojis.
- Report: commit hash, files, what was tested and how, what is untested. Under 15 lines.

## Wave 1 (six agents, no shared files)

- [ ] **AR** opus/medium: make arrange use the real bed shape and margins, like the desktop. Files owned: `J/OrcaScene.cpp`. Done when: the change below is committed, names checked against `Arrange.hpp` / `PrintConfig.hpp`, reported as uncompiled.
  - Confirmed in source: `arrange_plate` (:372) builds `bed` as a `BoundingBox` of `printable_area` (:374-377) and passes it at :487. On a round bed the corners outside the circle count as free.
  - Same line, two more gaps: `params.bed_shrink_x/y` is set (:478) and adjusted by `update_selected_items_inflation`, but only `get_shrink_bedpts` applies it (`Arrange.cpp:455-467`), and we never call that. So the by-object edge margin does nothing, and the bed growth upstream uses for bed-filling items is missing. Per-extruder areas (dual-nozzle printers) are ignored too.
  - Fix: with `have_cfg`, after both inflation updates, take `Points bedpts = arrangement::get_shrink_bedpts(&cfg, params)`, shift each point by the scaled plate `origin`, and call the `Points` overload (`Arrange.hpp:251`). Upstream does the same in `ArrangeJob.cpp` `process()`. That overload picks box, circle or polygon. `get_bed_shape` defaults to `use_share = true` (`PrintConfig.cpp:14113`), which covers the per-extruder areas.
  - Shrink first, shift second: `get_shrink_bedpts` moves points toward the centre of the unshifted bed.
  - Without `have_cfg`, or with fewer than 3 points, keep today's `BoundingBox` call.
  - Check and report: (a) `params.brim_skirt_distance` stays 0 because `update_arrange_params` is never called. Upstream calls it before the inflation updates; add it only if the skirt room is right for our `cfg`. (b) `update_unselected_items_inflation` translates `is_virt_object` regions when printing by object; our exclude boxes set that flag, and this now matches the grown bed. (c) A round bed with a non-zero shrink is no longer a circle and becomes a polygon, as on the desktop.
  - Leave alone: the overflow and "hopeless" logic after :487, the exclude split (:428-460, already one box per zone), `tower_box`.

- [ ] **OP** sonnet/medium: opening a project warns before it discards unsaved work. Files owned: `K/ui/FileController.kt`, `K/ui/AppScaffold.kt`, `K/ui/AppState.kt`, `K/ai/McpTools.kt`, `values/strings.xml`. Done when: compiles; every user route to `openProjectFile` with a non-null uri asks when `projectDirty`; the restore route never asks.
  - Today only New project asks (`K/ui/prepare/PrepareOverlay.kt:702`, dialog :716, string `discard_changes`). Open project (:703), Recent (:712), `K/ui/settings/MoreScreen.kt:94` and the shortcut at `K/ui/MainActivity.kt:172` do not. All go through `openProject` (`FileController.kt:162`) or `openRecent` (:491), so no edit is needed in those screens.
  - Add a suspend `confirmDiscard()` built like `askOpenAsProject` (:225-240): a `CompletableDeferred`, a flag in the chrome state beside `projectOrImport` (`AppState.kt:366`), an answer function, and a dialog in `GlobalDialogs` (`AppScaffold.kt:612`). It returns true at once when the project is clean.
  - Ask before the file is imported. In `openRecent`, ask after the readable check and only once: it calls `openProject`.
  - Project-or-import dialog (`AppScaffold.kt:616`): when `projectDirty`, add one line such as "The current project has unsaved changes." No second dialog on this route.
  - The busy dialog would cover the question: add the new flag to the condition at `AppScaffold.kt:634`. Add the dialog to the "Open:" list at `McpTools.kt:575`.
  - Must not ask: session restore (`openProjectFile(session.project, null)`, :357) and `openModels(append = false)` (`MainActivity.kt:191`, automation).

- [ ] **MR** sonnet/high: import 3DS, FBX and Collada, and read compressed and quantized glTF. Files owned: `K/core/MeshConvert.kt`, `K/net/ModelDownloads.kt`, new `K/core/{MeshoptDecoder,Max3dsReader,FbxReader,ColladaReader}.kt`, their tests in `T/core/`, `T/core/MeshConvertTest.kt`, `T/net/ModelDownloadsTypeTest.kt`. Done when: compiles; the four reader tests, `MeshConvertTest`, `MeshConvertLargeTest` and `ModelDownloadsTypeTest` pass.
  - The readers exist with tests but are not in HEAD. Take the files only, not the commits (they also edit MUSE-TASKS.md): `git checkout <commit> -- <main file> <test file>` from 58061cfc (Meshopt), b0806f99 (3DS), 378c3049 (FBX, binary only), b1c869b7 (Collada).
  - The three format readers have `read(file: File): Pair<FloatArray, IntArray>`, the same content as `MeshConvert.Tris` (mm, Z up, 0xRRGGBB or -1). Confirm units and up axis in each file.
  - Wire: `EXTENSIONS` (`MeshConvert.kt:20`) plus "3ds", "fbx", "dae"; the `when` in `convert()` (:74); `MODEL_EXTENSIONS` (`ModelDownloads.kt:23`); `sniff()` (:286ff) for FBX (starts "Kaydara FBX Binary") and Collada (root `COLLADA`). Skip 3DS sniffing: its magic is only two bytes. `FileController` uses `MeshConvert.EXTENSIONS` already.
  - Cap: past `MAX_TRIANGLES` (5 M) throw `TooManyTrianglesException`. The readers do not know that cap; check before their large allocations where the count is known.
  - glTF bug: `accessor()` (:164-183) ignores `normalized` for signed types 5120 and 5122. KHR_mesh_quantization needs `max(c / 127, -1)` and `max(c / 32767, -1)`. Add a test.
  - glTF meshopt: :102 refuses it. Decode EXT_meshopt_compression in `viewBytes` (:158), including its filters if the decoder has them. Any mode or filter not covered must still be refused, not read wrongly. Draco stays refused.

- [ ] **CAM** sonnet/medium: camera picture for Moonraker and PrusaLink printers. Files owned: `K/net/PrintHost.kt`, `K/net/HttpHosts.kt`, `K/ui/device/CameraCard.kt`, `K/ui/device/DeviceScreen.kt`, `T/net/HttpHostsTest.kt`. Done when: compiles; `HttpHostsTest` passes with new cases for both hosts, a relative URL, no camera and a 404. Report as mock-tested only.
  - Add `fun cameraSnapshot(): ByteArray? = null` to `PrintHost` (:104); null = no camera.
  - Moonraker (`HttpHosts.kt:206`, wrap in `authed {}`): `GET /server/webcams/list`, first entry of `result.webcams` with a non-empty `snapshot_url`; resolve a relative URL against the printer's web address.
  - Send the login token or API key only to the printer's own host, never to another host named in `snapshot_url`. Cap the reply size (about 10 MB).
  - PrusaLink (:371): `GET /api/v1/cameras`, then `/api/v1/cameras/{id}/snap`. The existing `http` handles Digest. Add a bytes version of `Http.get` if there is none.
  - `CameraCard.kt:38` is Bambu-only and shown behind `if (bambu)` (`DeviceScreen.kt:290`, `:322`). Keep the Bambu path unchanged. For the two other types refresh every 2 s while switched on, one request at a time, off the main thread, stopped when the card leaves the screen. No MJPEG.
  - No `strings.xml` edits (OP owns it): use `camera_unreachable` / `camera_broken`, not `camera_rejected`, which mentions an access code. Hide the card when the printer reports no camera.

- [ ] **FW** sonnet/medium: buffer the preview file writer. Files owned: `J/Preview.cpp`. Done when: committed, byte order and content unchanged by reading, reported as uncompiled.
  - `FloatWriter::put(float)` (:22-55) does a 4-byte `m_file.write` for every float. Collect floats in a vector of 16384, write it when full and in `finish()` before `close()`.
  - Keep the `.tmp` file, the rename, the `fail()` check and the destructor's cleanup. The destructor must not write what is left. Check that nothing else in the file uses `m_file` directly.

- [ ] **UID** sonnet/low: check who connects to the MCP adb socket. Files owned: `K/ai/McpServer.kt`. Done when: compiles; other uids are closed and logged without details.
  - In the abstract-socket accept loop (:61-70), read `client.peerCredentials.uid` and allow only 0 (root adbd), 2000 (shell) and `android.os.Process.myUid()` (`stop()` connects to itself). Close on anything else or on an exception. Leave the TCP path alone.
  - Risk: a mistake cuts MCP off on every test device, so the coordinator checks this first after install.

## Wave 2 (after OP is integrated; SL branches from the integrated head)

- [ ] **SL** sonnet/medium: say so when Android ended the app during a slice. Files owned: `K/ui/SliceController.kt`, `K/ui/AppViewModel.kt`, `K/ui/Store.kt`, `values/strings.xml`, one new small class and its JVM test. Done when: compiles; the test covers write, clear, read-once and an unreadable file.
  - The plate is saved before a slice (`beforeSlice`), but after a kill nothing says the slice was lost: `SliceService` is START_NOT_STICKY.
  - Write a marker file in `filesDir` when a user-visible slice starts: `runSlice` with `background == false` (:85), and `promote()` when it promotes. Delete it in `runSlice`'s `finally`, for every ending.
  - At the next start, read and delete it, then toast "Slicing was interrupted. Tap Slice to start again." Place it near the crash report check (`AppViewModel.kt:84`) and skip it when a crash report is shown.
  - `Store.restartApp` (:163) ends the process on the user's own choice: delete the marker there first.
  - Optional: on API 30+, if the last exit was `REASON_LOW_MEMORY`, say the device ran out of memory. `CrashReport.kt` shows how exit reasons are read.

- [ ] **BX** sonnet/low: draw 12 triangles per bead instead of 20 while the preview moves. Files owned: `K/render/PlateRenderer.kt`. Done when: compiles and is committed. **Do not integrate before the look and speed check below.**
  - Add `private const val BOX_MOVING_COUNT = 36` beside `EXTRUSION_CHUNK` (:46): the first 36 indices of `uploadBox` are top, bottom and the four layer walls (:1019-1022). Say in a comment that it depends on that order.
  - Add `private var movingBox = false`. In `drawFrame()`, around the `drawScene()` at :638 only: set it to `showPreview && supersample == Supersample.STILL && !still`, then back to false.
  - At :1747: `if (section != null) boxIndexCount else if (movingBox) BOX_MOVING_COUNT else boxOutsideCount`.
  - Do not touch `uploadBox`, the shaders, `STILL_NS`, or the calls at :668 (loupe) and :697 (accumulate).

- [ ] **VF** sonnet/low: check that the two parked branches still build on today's base. Files owned: none in the integrated tree; works on throwaway branch `b13-vf`. Done when: compile and test results for each are reported. **Never integrated.**
  - Cherry-pick `b9-y` (cae9094c, Spoolman client + test), compile, run `SpoolmanTest`. Then `b9-r` (feb1c5d9, Rebuild for printing), compile, run its JVM tests. Fix only compile errors, one commit per branch.
  - Purpose: both can land quickly once the user answers the questions below.

## Integration order (coordinator)

1. After wave 1, cherry-pick UID, OP, CAM, MR. Compile, then run the full `:app:testDebugUnitTest`.
2. Cherry-pick FW, then AR. Read AR's diff yourself: it changes where every arranged object lands.
3. Privacy scan, push the work branch, one CI run. CI is the first compile of FW and AR. If it fails on one of them, revert that one instead of holding the rest.
4. Wave 2: SL compiled and tested, then pushed with the next CI run. BX goes in only after its check.
5. main and releases stay with the user.

## Device checks (coordinator; WSA VD first)

r620 is not installed yet, so the blitz 12 checks (`HANDOFF-BACKLOG.md:11`, items 1-4) come first, before blitz 13 is on top.

- UID: MCP over adb still answers after install. Check this first.
- AR: a round-bed printer (DeltaMaker 2 or similar) with 10+ small objects: all inside the circle. A rectangular bed: compare before and after. One object nearly as big as the bed. Print by object. A second plate. A dual-nozzle profile.
- OP: change something, then Open, Recent, More > recent, and a project file opened from outside; Back cancels and keeps the work. A clean project and an app restart must not ask.
- MR: one real file each of 3DS, FBX, DAE and a meshopt GLB: size, orientation, colours.
- FW: a preview file from the same plate before and after is byte-identical.
- SL: kill the app process during a slice: one toast at the next start, none at the one after. Cancel and a normal finish leave no toast.
- BX: 20 against 12 triangles at four views with a prime tower, using `~/orca-android-tools/boxtris-ab.sh` with 12 added to its loop. Pass: orbit GPU median down at least 15 % at 1138 mm, 0 changed pixels in still frames, no visible jump on stop, and the user accepts the look. Known side effect: a slit at the foot of walls.
- CAM: no printer of either type here, so it stays mock-tested.

## Backlog lines to correct (coordinator)

- `HANDOFF-BACKLOG.md:28` OrcaMesh edit M1-M4: **built** (7ed3d698, 72a16950, 86ea1f80, 96a091b7, 9e9260ed; ops in `J/OrcaMeshEdit.cpp:35`). Only the user's sign-off S-17 is open. No gap found in a grep of its notes, not a full review.
- `:17` per-rect split in arrange: done (1e8e2fa5). Per-extruder regions: covered by AR. `plateAt` and `bedRects` still use the bed's box; that only matters for taps at a round bed's corners.
- `:12` group scale over 10000 %: the clamp is documented as deliberate (`K/ui/ShapeController.kt:1024`). Drop the line.
- `:25` sculpt waits for sign-off S-05; `:26` Build S-01 was signed off on r565.

## Left out on purpose

- All `[Opus]` backlog items (`:24-29`): their heading says they wait on the UI direction.
- User-only, parked or decided: preset and 3DFP import, account sign-ins, MCP over TCP, rename, upstream PRs, PR #93, printer and pen items, off-LAN camera, bed look round 2.
- Elegoo and Creality hosts: need a WebSocket client, and there is no printer to test on.
- Prime tower on round beds: `tower_box` (`J/OrcaScene.cpp:279`) clamps to the bed's box, so a corner spot can lie outside the circle. Real but rare; a follow-up after AR.

## Questions only the user can answer

1. Integrate Rebuild for printing (`b9-r`)? It refuses multi-part and painted objects. Default: no, keep it parked.
2. Integrate the slice timing and thermal log (`b9-p`)? Default: no.
3. Spoolman: which version and login, which printers, confirm or post automatically, count cancelled prints? Default: confirm each time, and no UI until answered.
4. BX look: is the slit at the foot of walls acceptable while the view moves? Default: not integrated until seen.

## Recommended next step

Install r620 and run the blitz 12 checks while wave 1 runs: AR on opus/medium, MR on sonnet/high, OP, CAM and FW on sonnet/medium, UID on sonnet/low. Start SL once OP is integrated; BX and VF can start as soon as an agent slot is free.
