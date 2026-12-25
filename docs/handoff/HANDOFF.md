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
- Android main = the blitz 20 merge (2026-12-23, 0.2.0; history: archive "2026-12-14 Main merge history"). Unmerged: blitz 22. Left: backlog "Blitz 17/18 leftovers" and "Blitz 19 leftovers". A push to main also publishes a prerelease. User-untested in main: `SIGNOFF-CHECKLIST.md`.
- Signing secrets: `release` environment (main + `claude/*` only).
- Installs: all adb devices (skip .23); **SHIELD = parallel test device (user 2026-12-15; they don't use its build)**. WSA restart: `WsaClient /shutdown`, `wsa-start.ps1`, `adb connect 127.0.0.1:58526`; phone/Chromebook reconnect: memory devices. GL shots on the phone VD.
- **src-orca stays unmodified: native changes ship as `android/patches/src-orca/*.patch`, applied by a CI step (Patch OrcaSlicer); no local native build.**
- **User 2026-10-28: no more user testing for now; Claude builds and tests everything itself (memory no-user-testing-now); don't ask for feel/UI checks.**
- **User 2026-10-29: no tests on the user's screen; all tests on a hidden virtual display** (`TARGET=wsa orca-vd.sh start`, memory devices).
- **Test device = WSA.** Note = S Pen tests only (locks; user says when awake); Quest = pseudo pen. Reference "Note".
- Devices: phone/Chromebook/Quest are `ip:port` serials: use `target.sh phone|chromebook` (reference "Phone").
  WSA `127.0.0.1:58526`; **USB serial = SHIELD TV** (rooted; test device, TV screen = ask-first, VD target untested). No printer tests (user away).
- **Cheapest per finished step, quality kept** (memory cheapest-per-finished-step): mcpao.sh for app state, adb for installs/taps, `phone-ui.py layout` for UI, cropped shots only for GL looks.
- Session backups + test files: reference "Session backups". Never write the LAN access code anywhere.
## Next task
- **Blitz 22 finished: `PLAN-BLITZ-22.md`.** Contents: archive 2026-12-24. r658 (split fix for brim ears) passes EngineTest 26 of 26 and smoke 8 of 8 (NOTES-b22-r658.md): ready for main, needs the user. Engine update: `claude/engine-update`, r659 passes EngineTest, about 8 % slower on a large slice (NOTES-b22-engine-run.md), UI not run; merge = user. Started 23:52: a read-only look at the slower slicing (agent afcb6f9de1af89448, output NOTES-b23-perf.md, owns WSA headless until that file ends with "Recommended next step"). r659 UI checks: phone try stopped, phone in use (NOTES-b23-ui.md); next on WSA. WSA restart OK'd by the user 2026-12-25, only after that perf file is finished.
- Roadmap: `D:/build/b21/ROADMAP.md` (keep it out of the repo; section 3 = questions for the user). Plan 21 is done.
- SHIELD hidden display ignores taps, keys work. Phone has r658 (2026-12-24, starts, not tested).
- C1 PASS on r607; patch 0011 parked (backlog, NOTES-c1-patch0011.md).
- **Blitz 8 updater (wound down): `PLAN-BLITZ-8.md` Run log.**
- Blitz 12 (r620) four fixes PASS; blitz 13 (r621) checked in blitz 13-14, detail NOTES-b13-a.md / NOTES-b14-dev.md. Left: byte compare of the FW preview file; PrusaLink camera has no printer here (mock-tested).
- BX (branch b13-BX 5759ce15) goes in only after its look/speed check. Spoolman.kt bug (branch b9-y): see PLAN-BLITZ-13.
- Research pass 3: `NOTES-next-level-research.md` "Pass 3 candidates".
- Gotchas: no `git commit -a` while src-orca shows M; stop WSA debug app before release-app MCP (same socket).
- Pointers: `NOTES-muse.md`, `NOTES-quest-profile.md`, `docs/audit/ANSWERS.md` (read before asking); design deviations pre-approved (say what changed).
- Open for the user: `gh variable set RELEASE_CERT_SHA256` (T-006); maybe delete the r580 prerelease; C-12 TLS pinning needs the user at the printer.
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


- **Blitz 16** (r629, 50310d30, `PLAN-BLITZ-16.md`): message bar by Tab, D-pad scrolling in the Prepare panel, files held during AI confirmations, raft height in by-object arrange: PASS on SHIELD. Not run / limits: backlog "Blitz 16 leftovers". Merge needs the user's yes.

Next step: engine update r659, act on NOTES-b23-perf.md (slower large slice), then its UI checks -> OPUS (high)
