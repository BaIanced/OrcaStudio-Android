# Handoff: OrcaStudio-Android + OrcaStudio aarch64 Flatpak (hot file, 2026-12-29)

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
- Android main = PR #113 (e957c978, 2026-12-29 = r708's code, patch 0018; list: archive "2026-12-29 Merge"). Engine: OrcaSlicer main of 2026-12-23. Left: backlog "Blitz 17/18 leftovers", "Blitz 19 leftovers", "Blitz 24". A push to main also publishes a prerelease. User-untested in main: `SIGNOFF-CHECKLIST.md`.
- Signing secrets: `release` environment (main + `claude/*` only).
- Installs: all adb devices (skip .23); **SHIELD = parallel test device (user 2026-12-15; they don't use its build)**. Phone/Chromebook reconnect: memory devices. GL shots on the phone VD.
- **src-orca stays unmodified: native changes ship as `android/patches/src-orca/*.patch`, applied by a CI step (Patch OrcaSlicer); no local native build.**
- **User 2026-10-28: no more user testing for now; Claude builds and tests everything itself (memory no-user-testing-now); don't ask for feel/UI checks.**
- **User 2026-10-29: no tests on the user's screen; all tests on a hidden virtual display** (`orca-vd.sh`, memory devices).
- **WSA is shut down: avoid it, never start it (user 2026-12-25).** Test on the phone's hidden display (only while its screen is off), else SHIELD (MCP and keys); say what stays untested. Note = S Pen tests only (locks; user says when awake); Quest = pseudo pen. Reference "Note".
- Devices: phone/Chromebook/Quest are `ip:port` serials: use `target.sh phone|chromebook` (reference "Phone").
  **USB serial = SHIELD TV** (rooted; test device, TV screen = ask-first, VD target untested). No printer tests (user away).
- **Cheapest per finished step, quality kept** (memory cheapest-per-finished-step): mcpao.sh for app state, adb for installs/taps, `phone-ui.py layout` for UI, cropped shots only for GL looks.
- Session backups + test files: reference "Session backups". Never write the LAN access code anywhere.
## Next task
- **Work branch `claude/handoff-continuation-rseql3`** = main + patch 0019 (**not verified, no merge yet**) + docs. Open from blitz 25: backlog "Blitz 25 leftovers".
- Roadmap: `D:/build/b21/ROADMAP.md` (keep it out of the repo; section 3 = questions for the user).
- SHIELD hidden display (`TARGET=shield orca-vd.sh`, only while the TV sleeps) ignores taps, keys work; r704 tested, all passed (G-code same as r702). Phone has r679 (tested). `orca-vd.sh start` can light the phone's main screen for ~10 s.
- Gotcha: no `git commit -a` while src-orca shows M.
- Pointers: `NOTES-muse.md`, `NOTES-quest-profile.md`, `docs/audit/ANSWERS.md` (read before asking); design deviations pre-approved (say what changed).
- Duet mailbox: branch duet/mail, docs/handoff/DUET-TASKS.md; check it at session start. **User 2026-12-29:** Duet sees it only in a live watch the user starts (polls every minute, starts READY tasks by itself, ends 60 min after the last `Mail (code):` commit) or when the user asks: **say when a task is posted or urgent.** `pull --rebase` first, own lines only, never force-push or merge duet/mail. Answers on `duet/task-<n>`; BLOCKED = needs the user's OK.
- Open for the user: `gh variable set RELEASE_CERT_SHA256` (T-006); maybe delete the r580 prerelease; C-12 TLS pinning needs the user at the printer.
- **Patch 0019 (Duet TASK 2, 64 -> 56 bytes a move): reviewed, no fault found, NOT tested; build = run 52642267505, branch `claude/patch-0019`** (same code as the work branch; first real compile; started 2026-12-29 17:04, r708's took 33 min). If green, in `~/orca-android-tools/shield-slice` (TV must sleep; SHIELD is on r708): `inst19.py <apk>`, `go.py`, `run.py rNNN a`, `h2d.py rNNN a`, `mem.py rNNN m100a 1000 500`, then `m100b` (without `smaps.py`: it may have got r708 killed), `t19.py rNNN` (against r708), `end.py`. Compare: 100x100x200 native heap 1154 MB, PSS 1360-1370 MB. Checks 3 and 5 of `DUET-REVIEW-3.md` (validity warnings) can't be seen on a device: the app never reads the result (backlog). Delete the side branch once merged.
- Unknown memory (240-280 MB at the peak) = tbbmalloc, point arrays (`Point.hpp:72`; archive "Owner of the"); the fix is in Duet TASK 3. Step d (file-backed moves): only if prints larger than 100x100x200 must pass. Duet: TASK 3 (slicer heap, patch 0020), 4 (three bed areas), 5 (review of unrun fixes) TAKEN 2026-12-29; review their branches `duet/task-3..5` when DONE.
- Duet's commits can carry the user's real e-mail: after a cherry-pick `git commit --amend --no-edit --reset-author`.
- **User 2026-12-29: "offload work whenever you can to duet since it's a workhorse with a bunch of credits"**: keep READY tasks in the mailbox; each has a `Model:` line (Sonnet or Opus + effort).
- GitHub (2026-12-27): #96, #97, #100 wait for the reporters.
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

Next step: test patch 0019 on SHIELD (build r709, run 52642267505) -> OPUS (low)
