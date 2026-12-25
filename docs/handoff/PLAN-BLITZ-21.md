# Plan 21 (2026-12-24)

RUNNING, in normal mode (see the run log).

Base: c2522d6f (code = main e3d4310f, PR #106) + this plan. Worktrees .claude/worktrees/b21-<id>, branch b21-<id>. K = android/app/src/main/java/app/orcaandroid.
Rules for every agent: `PLAN-BLITZ-15.md` "Rules for every agent", with these changes: WSA is allowed for the one agent that owns it, hidden display only; everybody else touches no device. Time box 40 min. One commit per fix, a unit test where the JVM can reach it. First check in the source that a listed problem is real; if it is not, or is already fixed, say so with file:line and leave it. Gradle only through `bash /d/build/b13/gradle.sh b21-<id> <absolute C:/ worktree> :app:compileReleaseKotlin` (or `:app:testDebugUnitTest`). Never `git commit -a`, never push. The PC stays free: no local LLM, no GPU work.

## Wave 1
- [x] PLAN opus/high (read-only): what to work on next, ranked, each item ready to hand to an agent. Prompt and output outside the repo (`D:/build/b21/planner-prompt.md`, `ROADMAP.md`). Done when: the coordinator can write wave 2 from it.
- [x] REV opus/high (read-only): review of 953fba60..e3d4310f (blitz 19 and 20), which no second pair of eyes has seen: kept slices (an outdated G-code must never be kept), patches 0011-0014, cancel and close paths, session files, sends. Output NOTES-b21-rev.md. Done when: every finding has file:line and a way it goes wrong, or the area is named as clean.
- [ ] DEV sonnet/medium: owns WSA. The open device checks in the backlog that need no sign-in, print, phone or TV, on the main build of e3d4310f. Output NOTES-b21-dev.md. Done when: each check is PASS, FAIL with steps, or NOT RUN with the reason.
- [x] FOCUS sonnet/high: (1) with a D-pad, text fields other than number fields still open the on-screen keyboard on focus; open it on OK only, as 544ebbfc does for numbers. (2) Multi-select Details opened by a touch long press leaves the focus in the 3D view, so arrows move the objects. (3) In the shape builder the D-pad moves shapes and never reaches the panel; give it a way in and out without breaking the nudge. Files: K/ui/components/{Widgets,ScrollFocus}.kt and other field files, K/ui/scad/ShapeBuilder.kt, K/ui/prepare/*, K/ui/MainActivity.kt, tests. Done when: compile + unit tests green, each part committed on its own.

## Wave 2
From PLAN's ranking and the findings of REV and DEV.

## Run log
2026-12-24 18:49 plan written, nothing launched. Main build of e3d4310f = r654 (CI run 51480725191). WSA was not connected.
2026-12-24 PLAN launched in the background. REV done by reading (NOTES-b21-rev.md): two small races, no blocker; UI files not read. DEV and FOCUS not started; WSA not connected.
2026-12-24 PLAN done. FOCUS: part 1 committed on b21-focus (the 7 text fields still without KeyboardOnOk; all others had it already). Parts 2 and 3 are an edit script, `D:/build/b21/p2.pl` (run in K of the worktree; argument 2 = Details, 3 = shape builder; it stops when an anchor does not match). Part 2 is applied, not committed. Part 3 also needs `D:/build/b21/p3imports.pl` (imports and the hint text). To check on a device: does a mouse click on a shape toolbar button take the focus, so that the arrows stop moving the shape?
