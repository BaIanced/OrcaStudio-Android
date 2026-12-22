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
- Android main = 236fbfb8 (PR #98, merged 2026-12-21, 0.2.0, app code = r618; history: archive "2026-12-14 Main merge history"). Unmerged: blitz 12, see Next task. A push to main also publishes a prerelease. User-untested in main: `SIGNOFF-CHECKLIST.md`.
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
- C1 PASS on r607; patch 0011 parked (backlog, NOTES-c1-patch0011.md).
- **Blitz 8 updater (wound down): `PLAN-BLITZ-8.md` Run log.**
- **r620 verified 2026-12-22** (smoke 8/8, blitz 12 four fixes PASS on WSA; installed WSA, SHIELD, phone not opened). Offer the user a merge of blitz 12 to main (needs a new yes).
- **Blitz 13 (`PLAN-BLITZ-13.md`, detail `NOTES-b13-a.md` incl. "Device checks"): integrated f20eda66..f3eb67d9** (UID, OP, CAM, MR, FW, AR); compileRelease + all unit tests pass locally; FW/AR native compile first in this CI run.
- r621 (9d279a23, CI green) installed on WSA only 2026-12-22; UID PASS (MCP over adb answers); AR PASS on A1 bed and a faked round bed (unsaved printable_area, reset). Left to check (NOTES-b13-a "Device checks"): AR extras (near-bed-size object, by object, second plate, dual-nozzle), OP, MR, FW; then install on SHIELD + phone. MCP new_project/design_to_plate need an on-screen confirm tap. Then SL (sonnet/medium, in NOTES-b13-a; not started). BX (branch b13-BX 5759ce15) goes in only after its look/speed check. VF result: Spoolman.kt bug, see PLAN. Remove `.claude/worktrees/b13-*` when done.
- Research pass 3: `NOTES-next-level-research.md` "Pass 3 candidates".
- Gotchas: no `git commit -a` while src-orca shows M; stop WSA debug app before release-app MCP (same socket).
- Pointers: `NOTES-muse.md`, `NOTES-quest-profile.md`, `docs/audit/ANSWERS.md` (read before asking); design deviations pre-approved (say what changed).
- Open for the user: `gh variable set RELEASE_CERT_SHA256` (T-006); move docs/handoff to a private repo before T-038; maybe delete the r580 prerelease; C-12 TLS pinning needs the user at the printer.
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

- **Blitz 14** (r622): tower on round bed, kill-during-slice, discard questions, one-colour import PASS on SHIELD (NOTES-b15-dev.md); Open button and More > recent not run.
- **Blitz 15 (2026-12-22, `PLAN-BLITZ-15.md` "Wave 3", results NOTES-b15-dev.md)**: r623 checked on SHIELD, no app bug. r624 adds: arriving files wait while a project question is up; New project / Ctrl+N use the shared question. No WSA in this loop (user: PC compute is for ComfyUI).

Next step: install r624 on SHIELD + phone (phone was unreachable 2026-12-22); on the phone, screen off, tap through: New project asks and drops edits, Scale to mm + Undo, Open / More > recent, an import during the New project question. Then offer the user a merge of blitz 12-15 -> SONNET (medium)
