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
