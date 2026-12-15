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
