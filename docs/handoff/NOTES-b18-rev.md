# Blitz 18: review of `6137a03d..ab041a5d -- android`

**Verdict: nothing blocks the merge.** Two low findings, neither loses data or sends a print twice. Read-only review from the
code; nothing was built or run, and no scenario below was reproduced on a device.

Paths are below `android/app/src/main/java/app/orcaandroid/`.

## High / medium

None.

## Low

### 1. A shared file can be imported twice after Android ends the process
`ui/MainActivity.kt:141` (`onSaveInstanceState`), `ui/MainActivity.kt:65` (`lost`), `ui/AppViewModel.kt:150` (`openShared`)

The pending list is saved once, when the app goes to the background. The import goes on after that, and the saved list is not
updated when it finishes.

Scenario: share a large model to the app and switch away while it loads. The list is saved with the file in it. The import
finishes in the background, and a session save then includes the model (the one from `onStop` if it waited behind the load, or
the auto-save, 60 s by default). Android ends the process. On return from Recents the session brings the model back, and
`lost()` opens the same file again: a second copy on a plate of its own. A shared project asks "open as project or import"
once more instead. Undo or Delete removes the copy.

Fix: give each batch an id, write the ids of finished batches into the session's info JSON with the save that contains them,
and skip those ids in `lost()`. Marking a batch as done when the import ends, without tying it to a session save, would lose
the file if the process ends before the save.

### 2. The "this print was already running" guard has no effect on a LAN send
`net/BambuHost.kt:102`, `net/BambuCommands.kt` (`printStarted`); weaker form in `net/ObnHost.kt:186`

`printStarted(name, report.status())` compares with the state before the command. A send runs on a new host
(`ui/device/LiveHost.kt:88`, `once`), and nothing asks for a report before the command, so that state is still empty and
`ran` is false.

Scenario: the printer already prints "a", the user sends "a" again, and the printer does not answer the command within 5 s.
The pushall then shows "a" printing, and the app says the print started although the second command did nothing. Not a
regression (a missing answer counted as started before this change), and nothing is sent twice. `ObnHost.upload` shares its
report with the Device tab, so there it only happens right after a (re)connect.

Fix: in `startPrint`, wait for a full report before the command and pass that status to `printStarted`. Without one, treat the
earlier state as unknown and end in `NotConfirmedException` when no answer comes.

## Note, no change needed

- `net/HttpHosts.kt` `DuetHost`: Cancel may now wait up to 180 s for a slow pause. The Device tab's polls wait for the same
  lock, so its status stands still for that time.

## Checked and found clean

Upload cancel (UploadCancel, FTPS, all HTTP hosts, cancel race in DeviceController/LiveHost), Bambu replies and
pause/resume/stop confirmation, Moonraker port fallback, print monitor service, session commit/recovery and locks, unsaved
mark after a save, open-sketch keep/resume/cancel (rotation included), held builds, sculpt stroke end, import gate, MCP
sessions and plate coordinates, flush matrix fill, height ranges, layer sliders, typed text fields, and `PlateData`/preset
ownership in the JNI code (the 3MF importer frees nothing itself on a failed load, so there is no double free).

## Second pass: the upload hosts read whole

`net/HttpHosts.kt`, `net/FtpsClient.kt`, `net/UploadCancel.kt`, `net/ObnHost.kt` and their changed tests: **no new confirmed bug**.

- Tests: the FTPS, HTTP/Moonraker, Duet, LiveHost and BambuHost tests run the real classes against local fake servers and check
  real behaviour (stalled upload cancelled, late cancel ignored, slow and never-ending pause).
- Test gaps: `ObnHostTest` covers only the pure `readsBeside` rule (the rest needs the native library). No cancel test for the
  hosts that upload with `raw()` (PrusaLink, Duet, MKS), nor for the ESP3D/MKS check before the start command.
- Note: in `Http.multipart`/`raw` a cancel between writing the last bytes and `out.close()` can be reported as cancelled although
  the printer has the whole file. A tiny window, from reading only.
- Beside this diff, not fixed: `ResourceStore.importFile` copies to `importDir/displayName`, so two files with the same name in
  one share overwrite each other and the second is loaded twice. From reading only.

## Recommended next step

Both findings are fixed in branch `b18-REVFIX`: 2 in `85fde06c`, 1 in `720514e5` (each with unit tests; release Kotlin compiles;
nothing tried on a device or printer). Merge that branch, then check on a device: share a large model, leave the app while it
loads, end the process after the session save, return from Recents: one copy on the plate.
