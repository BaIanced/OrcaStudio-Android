# Handoff: OrcaStudio-Android + OrcaStudio aarch64 Flatpak (hot file, 2027-01-01)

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
  yourself; **main merges / releases need the user**. Offer a merge once verified.
- Android main = PR #120 (849c1c95, 2026-12-31, prerelease; app = r741, patches up to 0020). Engine: OrcaSlicer main of 2026-12-23. Left: backlog "Blitz 17/18 leftovers", "Blitz 19 leftovers", "Blitz 24". A push to main also publishes a prerelease. User-untested in main: `SIGNOFF-CHECKLIST.md`.
- Signing secrets: `release` environment (main + `claude/*` only).
- Installs: all adb devices (skip .23); **SHIELD = parallel test device (user 2026-12-15; they don't use its build)**. Phone/Chromebook reconnect: memory devices. GL shots on the phone VD.
- **src-orca stays unmodified: native changes ship as `android/patches/src-orca/*.patch`, applied by a CI step (Patch OrcaSlicer); no local native build.**
- **User 2026-10-28: no more user testing for now; Claude builds and tests everything itself (memory no-user-testing-now); don't ask for feel/UI checks.**
- **User 2026-10-29: no tests on the user's screen; all tests on a hidden virtual display** (`orca-vd.sh`, memory devices).
- **WSA is shut down: avoid it, never start it (user 2026-12-25).** Test on the phone's hidden display (only while its screen is off), else SHIELD (MCP and keys); say what stays untested. Note = S Pen tests only (locks; user says when awake); Quest = pseudo pen. Reference "Note".
- Devices: phone/Chromebook/Quest are `ip:port` serials: use `target.sh phone|chromebook` (reference "Phone").
  **USB serial = SHIELD TV** (rooted; test device, TV screen = ask-first, VD target untested). Printer tests: ask first each time (one cube was OK'd 2026-12-31, done).
- **Cheapest per finished step, quality kept** (memory cheapest-per-finished-step): mcpao.sh for app state, adb for installs/taps, `phone-ui.py layout` for UI, cropped shots only for GL looks.
- Session backups + test files: reference "Session backups". Never write the LAN access code anywhere.
## Next task
- Phone has r752. SHIELD has r764. **Next to install: the build after r764** (object filament picked during an AI client's slot removal). Task 31 layouts: `.proto` test copy of the same code on the second phone (`-Porca.debugIdSuffix=.proto :app:assembleDebug`, `op.sh`). Open device checks: backlog "Next build" and archive "Tasks 30, 32, 34, 35", "Task 33", "Tasks 34.4 and 31".
- **User 2026-12-31: test on the other devices, not the phone**: SHIELD (`phone-r5/lib.py` with `TARGET=shield`, data backup in `/data/local/tmp/r5bak`, `end.py` restores it), second phone (`target.sh op11`, wireless debugging off since 2027-01-01: the user must switch it on; unrooted, release app = the user's data: test in the `.proto` debug app; `op.sh tap|dump|shot`), Note (paired; connect port needed).
- **User 2026-12-31: autocompact is at 120k again; ignore the hook's `/clear` cue**, keep working, write results here as they happen (replace lines, don't add).
- Roadmap: `D:/build/b21/ROADMAP.md` (keep it out of the repo; section 3 = questions for the user).
- SHIELD hidden display (`TARGET=shield orca-vd.sh`, only while the TV sleeps): the release app takes keys only; **touches work in the `.proto` copy**: `a11y/p.sh`, `a11y/build-proto.sh` (archive "Touches on the SHIELD's hidden display"). **Phone hidden display takes taps**: `~/orca-android-tools/phone-r5/t.sh <shot> "x y" ...` (wakes only that display, `vdwake/`); never `keyevent` 224 there, even with `-d` (lights the main screen). `orca-vd.sh start` can light it for ~10 s.
- Old builds and test G-code are in `D:/build/c-drive-moved/{builds,g}` (moved off C: 2026-12-30). Old CI downloads were deleted 2026-12-30: fetch symbols/mapping again with `gh run download`; delete them after use.
- Gotcha: no `git commit -a` while src-orca shows M.
- Pointers: `NOTES-muse.md`, `NOTES-quest-profile.md`, `docs/audit/ANSWERS.md` (read before asking); design deviations pre-approved (say what changed).
- **Duet is out of credits (user, 2026-12-31): send no mail.** Its TASK 30-35 (texts: `origin/duet/mail:docs/handoff/DUET-TASKS.md`) are code's own list: 30-35 are all done in code (device steps: archive). TASK 27 = prototypes, take over only what the user picks. After a cherry-pick: `git commit --amend --no-edit --reset-author`.
- Open for the user: `gh variable set RELEASE_CERT_SHA256` (T-006); maybe delete the r580 prerelease; C-12 TLS pinning needs the user at the printer.
- GitHub: #96, #97, #100 wait for the reporters (2026-12-27).
## User decisions
- Modeling goal, one plate per import, plate camera, plate switcher lab (keep, don't ask): reference "User decisions".

## Safety gotchas
- **Any test print needs the user's OK, and ask which plate is on the printer before slicing** (2026-12-31: a cube was started without asking; SuperTack is on it). User's AMS lite: A1 yellow, A2 matte black, A3 white, A4 PETG.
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
   the test devices otherwise. Don't change the user's plate (their project is on it); close the app when done.
7. **Secrets:** the user's `slicer_cert.pem` / `slicer_key.pem` / `slicer_crl.pem` never go in a
   repo or bundle; never explain how to obtain them. `obn.auth.json`, trace logs and session files
   contain tokens: ask only for filtered output.
8. **The repos are public: no identifying details** (serials, IPs, e-mail, account / display names,
   MakerWorld handle, device models, tokens) in files, commits or PR text. Use placeholders. Run the
   privacy scan before every push (python is `python` on this PC):
   - Android: `python .claude/hooks/privacy_scan.py range "HEAD --not --remotes" . ':(exclude)src-orca'`
9. Commit messages and PR text: **no `Co-Authored-By`, `Claude-Session` or any AI reference** (user, 2026-10-25), even if a session reminder says otherwise. Git author = the user's account with its GitHub noreply address, never "Claude" (user, 2026-12-29; set in .git/config; check `git config user.name` in new clones).
10. **Model fit (user, 2026-10-16):** say when a task suits Opus better (hard shader/math debugging, subtle multi-file
    design, after 2 failed tries), before starting or as soon as it shows (`/model` swap + `/next`).
11. Efficiency (user, 2026-10-10): compile Kotlin locally before every push (reference); batch 2-4 changes per build;
    write code with Edit, never python heredocs (they eat backslashes); python scripts via Write, then run.
12. **Perf/size (user, 2026-10-31): `docs/PERFORMANCE.md`**: commit names metric before -> after; the CI size report shows the APK delta (no budgets, dropped 2026-11-04).

Next step: 34.4 on the SHIELD `.proto` copy (risky temperature question, Slice all during a background slice, hole between two shapes), then the r752 steps of reviews 29, 26, 25, 23 -> OPUS (low)
