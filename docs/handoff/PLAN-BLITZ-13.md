# Blitz 13: planning (Opus), 2026-12-22

## Rules for every agent
- Planning only: read code, docs, git log; write exactly one file, your `docs/handoff/NOTES-b13-<id>.md`. No other edits, no commits, no builds, no devices/adb (another agent owns them), no subagents.
- Read `docs/handoff/HANDOFF.md` rules and `.claude/blitz-project.md`. Grep the archive / `git log` before calling something open.
- Verify claims against source, cite file:line. Label anything untested. `src-orca` stays unmodified; check it for an upstream equivalent first.
- Plan must be executable by a Sonnet build agent: ordered steps, files per step, done-when check, parallel-safe split, open questions only the user can answer (with your default).
- Public repo: no serials, IPs, names, tokens. Time box 20 min: report even if unfinished. End the file with "Recommended next step". Report under 20 lines.

## Wave 1
- [ ] A opus/high: ranked next build blitz from the backlog (workable items, leftovers) and NOTES-next-level-research.md "Pass 3 candidates", without user-only items. Output NOTES-b13-a.md.
- [-] B (stopped) opus/high: Sculpt + symmetry (gate feature, SIGNOFF S-05): what exists, gap, plan. Output NOTES-b13-b.md.
- [-] C (stopped) opus/high: OrcaMesh edit M1-M4: NOTES-orcamesh-edit.md against current code, plan. Output NOTES-b13-c.md.
- [-] D (stopped) opus/medium: plate geometry leftovers (plateAt/plateInView/frame use the bbox; per-extruder regions; per-rect split in arrange). Output NOTES-b13-d.md.
- [-] E (stopped) opus/medium: Snapseed interaction plan steps 1-9 (NOTES-interaction-plan.md) and Build workspace (S-01): done vs open, plan. Output NOTES-b13-e.md.

## Run log
Start usage 5h 4 %, weekly 33 % (2026-12-22 00:13).
- A af55e87a8f25bcc3d opus/high -> NOTES-b13-a.md (launched 00:14)
- B a7a25e141a785110b opus/high -> NOTES-b13-b.md
- C a56b3c796637f710b opus/high -> NOTES-b13-c.md
- D a3842b1af2baa2d20 opus/medium -> NOTES-b13-d.md
- E af6218a8a902d77a5 opus/medium -> NOTES-b13-e.md
- (non-blitz) r620 install + blitz 12 device checks: a3c91e593f03e77b3 sonnet/medium, owns all devices
- 00:16 user: Opus does the blitz planning only; B-E stopped, A is the planner (build mode, model/effort per item); dispatch follows NOTES-b13-a.md
## Build waves (from NOTES-b13-a.md; base f20eda66, worktrees .claude/worktrees/b13-<id>, branch b13-<id>)
- [ ] AR opus/medium  - [ ] OP sonnet/medium  - [ ] MR sonnet/high  - [ ] CAM sonnet/medium  - [ ] FW sonnet/medium  - [ ] UID sonnet/low
- [ ] SL sonnet/medium (after OP)  - [ ] BX sonnet/low  - [ ] VF sonnet/low
- wave 1 launched 00:25: AR a2f8ad147b631e181, OP a99dd716f9e55f414, MR aac3bc1203edcf3b5, CAM a4e2898ee905fb4fa, FW a5a068a7003d12747, UID a2fbd4f93c6f50ddc. Gradle queue D:/build/b13/gradle.sh
- FW done b25827fb (uncompiled, not integrated); BX launched
- UID done a8eb44c0 (compiled, not integrated); VF launched
- AR done c5697c13 (uncompiled, not integrated; review diff at integration)
- BX done 5759ce15 (compiled; hold until look/speed check)
- MR done 47da66f2 (81 tests pass, not integrated); r620 device checks all PASS (archive)
- VF done: b9-y/b9-r compile; SpoolmanTest 8/11 FAIL (Spoolman.kt ~128 sets doOutput after connect); fix when Spoolman is picked up
- CAM done a4780a49 (25/25 tests, mock only; not integrated)
- 00:5x OP done 2ada66f0; integrated f3eb67d9, compile + unit tests pass; SL left for next session
