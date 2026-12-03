# Autonomous 5-hour run (written 2026-12-03, run it on the next /next)

Goal: finish as many verified steps as possible before the 5-hour usage cap, with no user input during the run.
All handoff rules still apply (HANDOFF.md "Working rules", privacy scan before every push, no AI lines in commits,
no prints, no main merge, no Fable dispatch).

## Roles
- **Coordinator = the /next session.** It never implements. It dispatches, checks each `done when`, commits, ticks this
  file, and updates HANDOFF at every block end. Keep its own reads small (grep, not whole files).
- **Models and effort per job:**

| Job | Model / effort |
|---|---|
| Run scripts, fetch licence files, grep sweeps, dead-code deletes, string extraction | haiku, low |
| WSA VD device checks (drive the app, read MCP / UI dumps, report pass/fail) | sonnet, medium |
| Kotlin bug fixes with compile + JVM tests | sonnet, high |
| Fix that failed twice, cross-file state bugs, native C++ patches | opus, high |
| Upstream patch rebase (T-003) | opus, xhigh |
| German strings first pass | local LLM (`ask-local.ps1`), sonnet checks it |

## Lanes (why only two)
- **Lane S (serial):** anything that uses Gradle or the WSA. Shared Gradle dir + one WSA = one job at a time.
- **Lane P (parallel, background, `isolation: worktree`):** source-only work with no Gradle and no device: native
  patches (CI compiles them), licence rows, patch rebase. At most 2 lane-P agents at once.
- CI: **one APK dispatch per block at most** (rule 11). Watch it with one background `gh run watch`.

## Stop and park rules
- A job fails `done when` twice: escalate one model step (sonnet -> opus). Fails again: park it in BACKLOG with what
  was tried, go on.
- Needs the user (phone feel, printer, prints, merge, presets): skip, add it to "Questions at the end".
- Cap safety: commit after every verified job; at each block end push (privacy scan first) and update HANDOFF, so a
  cap cutoff loses at most one job.

## Block 0 (~10 min): setup
- [ ] Read HANDOFF "State" + this file. `git status` clean, branch `claude/handoff-continuation-rseql3`.
- [ ] WSA up (`adb connect 127.0.0.1:58526`), `TARGET=wsa orca-vd.sh start`; debug build of HEAD on WSA
      (`wsa-debug-rebuild.sh`; fresh app = `wsa-debug-setup.sh`). Stop the WSA release app before MCP on debug.
- [ ] Local LLM health check (`curl -s 127.0.0.1:8080/health`); start it if down.
- [ ] Launch lane-P jobs P1 and P2 in the background.

## Block 1 (~90 min): shape builder leftovers (lane S)
One sonnet/high agent per item. Each: cite file:line of the cause, fix, `compileReleaseKotlin` + JVM tests green.
- [ ] S1 design_to_plate placement: the part lands at plate x 10.5 (front-left edge), so a resize grows past the plate.
      Place it at the plate centre or the free-spot finder. Done when: JVM test for the placement + VD check.
- [ ] S2 plate object named "New part.stl", not the design's name. Done when: the plate object carries the design name.
- [ ] S3 hunt2 #4: sketch Done resets a resized box.
- [ ] S4 hunt2 #7 / #9: stale facePick; same-name STL re-import.
- [ ] S5 hunt2 #19: Duplicate shares sliders with the original.
- [ ] S6 backlog [Sonnet]: `ScadController.editMesh` -> `open(newDesign=false)` with a stale draft drops a stray object.
- [ ] S7 **one** sonnet/medium VD check of S1-S6 on a debug build of HEAD, plus the unchecked list: Back, sketch,
      close() flush dialog, saveDraft(now), editMesh in rooms, slider undo, Customizer routing, push/pull arrow after
      faceD reset. Report pass / fail per item with the MCP evidence. Fails go back to S-jobs once.
- Block end: commit per item, push, HANDOFF line.

## Lane P (starts in block 0, runs in the background)
- [ ] P1 opus/high, T-005: Cancel ignored after ~7 s of a huge slice; `write_preview` (OrcaEngine.cpp) lacks an
      `m_interrupt` check. Ship as `android/patches/src-orca/*.patch` (src-orca stays unmodified). Done when: the patch
      applies with `git apply --check` on a clean src-orca and the diff is reviewed by the coordinator. CI compiles it in
      block 2's build.
- [ ] P2 sonnet/medium (haiku helpers for fetching), T-010: confirm the 59 UNCONFIRMED rows in THIRD_PARTY_NOTICES.md
      against each dependency's licence file. Done when: every row is confirmed or marked with the reason it can't be.
- [ ] P3 (after P1 ends) opus/xhigh, T-003: rebase `0001-paint-depth-layers` onto current upstream (fails at
      MultiMaterialSegmentation.cpp:1254), then retry 0002-0005. Done when `git apply --check` passes for each, or the
      exact conflict is written up. Stretch: park after 60 min without progress.

## Block 2 (~75 min): backlog UI fixes (lane S), then one CI build
sonnet/high per fix, sonnet/medium for the shared VD check at the end.
- [ ] U1 false "N mm below the bed" Fit warning after wrapping a mesh whose origin is mid-height (T-055 finding 4).
- [ ] U2 Reshape card covers the lower view on a narrow portrait screen (T-055 finding 3).
- [ ] U3 Settings: Experimental section is off-screen until "Printers & presets" is collapsed (T-055 finding 6).
- [ ] U4 Double tap (frame) with the panel up should fit the visible plate.
- [ ] U5 haiku/low: delete `DeviceState.selectedPrinterKeys` (0 callers); fold `smoke-rel.sh` into smoke.sh as a PKG option.
- [ ] U6 one VD check of U1-U4 (+ undo/redo enabled-state look, T-055 finding 5).
- [ ] Block end: push, then **one** `android-apk.yml` dispatch with P1 (and P3 if done). Must ship libopenscad.so
      (build fails without it since f227bb3).

## Block 3 (~45 min): VD check sweep while CI builds (lane S)
One sonnet/medium agent, backlog "Workable now" checks only, pass/fail each with evidence:
- [ ] Paint layout C "Straight" chips; failed OpenSCAD run clears the old log; tower "no free spot" message;
      Measure Alt+click / ring-to-ring / hole rim; bulk filament Shift/Ctrl+click; Assemble "Update on plate";
      T-044 review fix; force-stop mid-save session file (T-018).
- Verified items -> archive line; failures -> a fix job in block 4.

## Block 4 (~40 min): install and confirm the build
- [ ] CI green: unzip-check libopenscad.so, install on the phone (launch it; memory install-phone-without-asking) and WSA.
- [ ] sonnet/medium on WSA release app: smoke-rel 8/8; T-005 cancel on a huge slice (830k mesh) stops within ~2 s.
- [ ] Remaining time: fix jobs from block 3, then optional builder items (ShapeRow error icon, OpenSCAD-available flag
      hides resize handles, render watchdog, German strings via local LLM + sonnet check).

## Block 5 (~15 min, always keep this budget): close-out
- [ ] HANDOFF: verified -> archive (dated, labelled), pending -> backlog, NEXT line rewritten. Push.
- [ ] Questions at the end: one AskUserQuestion, one question each, max 4:
  1. Pyramid + resize / turn on the new build (phone): OK / feels off / broken / skip.
  2. Batch 8 ruling (ANSWERS 45): keep the edge panel as a short list, or drop it.
  3. T-074: is "+" the name users know for Add; should a step's x end the guide for good.
  4. Merge offer: the verified batch to main (needs `android-openscad.yml` on main after the merge).

## Not in this run (needs the user or is frozen)
Phone verdict walk (S-04..S-17), batch 8 / pins, T-074 build (waits on question 3), printer items, C-12 TLS pinning,
rename, history rewrite, Fable gates.
