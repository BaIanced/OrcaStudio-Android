# Blitz 16 (build mode, /loop, 2026-12-22 14:35)

Base: d1c0991b (main = work branch, PR #101 merged blitz 12-15). Worktrees .claude/worktrees/b16-<id>, branch b16-<id>. K = android/app/src/main/java/app/orcaandroid.
Rules for every agent: `PLAN-BLITZ-15.md` "Rules for every agent" (no WSA, no local LLM/GPU, Gradle only through the queue script).

## Wave 1
- [x] KEY sonnet/medium: message-bar actions ("Scale to mm", ...) cannot be reached by keyboard / D-pad and vanish after about 10 s; DPAD_DOWN gets stuck on the Plate type field. Files: K/ui/AppScaffold.kt, K/ui/prepare/PreparePanel.kt, the PickerField file, tests. Done when: compile + tests pass, committed.
- [x] MCPN sonnet/medium: a file arriving during the MCP "new project" Allow dialog loads behind it and is discarded on Allow. Files: K/ai/*, K/ui/FileController.kt, K/ui/ImportGate.kt, tests. Done when: compile + tests pass, committed.
- [x] RAFT opus/medium: by-object arrange does not count raft height; bound the round-bed tower search (NOTES-b15-rev.md finding 5). Files: android/core/jni/OrcaScene.cpp. Done when: committed, uncompiled.
- [x] REV opus/medium (read-only): review 6902d21e..d9cfc628 (blitz 15 code) for real bugs. Output: NOTES-b16-rev.md.

## Wave 2 (after integration + CI)
- [x] DEV sonnet/medium: SHIELD, hidden display, keys only: "Scale to mm" + one Undo, Plate type focus, import during the MCP dialog, by-object with raft.

## Run log
Start usage 5h 26 %, weekly 41 % (14:20). PR #101 merged 14:3x; main build run 51173737942.
Wave 1 launched about 14:25 (report within 25 min):
- KEY ab428d130e67da378, worktree/branch b16-KEY
- MCPN abe65913548f3f1e0, worktree/branch b16-MCPN
- RAFT a04f714227422ec7c, worktree/branch b16-RAFT
- REV aa6eb85aaf0a727e3, output NOTES-b16-rev.md
- RAFT done b01523bc (cherry-picked, uncompiled): by-object arrange adds raft height; corner test before the tower's bed diff.
- REV done: NOTES-b16-rev.md, 3 low findings, nothing urgent on main; all three passed to MCPN (owns the files).
- KEY done 376248c9 (cherry-picked, unit tests pass in its worktree, device-unverified): first Tab focuses the message-bar action, timer pauses while focused. Plate type DPAD_DOWN NOT fixed: no cause in source, needs a focus trace on SHIELD (DEV).
- MCPN done f7f5e500 + d543f13f (cherry-picked, unit tests pass in its worktree, device-unverified): files wait during every MCP "Confirm:" tool; REV findings 1-3 fixed. A client disconnect is not detected: files wait until the answer or the 60 s timeout.
- Combined branch: compile + unit tests pass. Pushed f6716222, CI run 51176662187 (r626). Next: install on SHIELD, then DEV wave 2.
- 14:45 usage 5h 43 %, week 43 %. Main build r625 green. New loop prompt from the user: no WSA (ComfyUI needs the memory), no merge pre-approval.
- CI r626 green, installed on the TV box. Wave 2 launched 14:57 (5h 45 %, week 44 %): DEV af9b77e12965ef610 sonnet/medium, output NOTES-b16-dev.md, due 15:25.
- DEV done 15:17 (5h 49 %, week 44 %, 153k tokens): NOTES-b16-dev.md. Verified on r626: import during MCP new_project, sublayer switch, raft arrange, tower on a round bed (substitute bed). FAIL: first Tab with nothing focused switches to Preview instead of reaching the message bar. Plate type DPAD_DOWN reproduced: goes to the bottom bar.
- Wave 3 launched 15:19: FOC a9f63328b0fbb40be sonnet/high, worktree/branch b16-FOC (base 971af60b), both focus bugs, due 15:45. Then: cherry-pick, push, CI, device recheck of those two.
- FOC done 15:27 (3cbf20be, cherry-picked, 158k tokens; compile + 801 unit tests pass in its worktree, same code base; device-unverified): Tab goes to the message bar with nothing focused; Up/Down scroll through the Prepare panel (ui/components/ScrollFocus.kt). Other scrolling panels with the same pattern are listed in NOTES-b16-dev.md.
- CI run 51186421806 (r627, ed5f75c4) green, installed on the TV box. Wave 4: DEV af9b77e12965ef610 resumed for the recheck of both focus fixes, launched 15:39, 20 min.
- DEV recheck done (r627): first Tab PASS. FAIL: number field traps DOWN/UP (a cancelled moveFocus counts as done), second Tab switches the screen under the bar. Both fixed by the coordinator (compile + unit tests pass, device-unverified). Skipped narrow rows (Edit pencil -> Plate type passes "Choose printers") left as is: normal 2D focus, the row needs LEFT/RIGHT or Tab. Wave 5: CI, then recheck number field both ways, second Tab.
- CI run 51191760538 (r628, 50560bb1) green, installed on the TV box. Wave 5 recheck: DEV af9b77e12965ef610 resumed 16:03, 20 min.
- 16:30 r628 recheck: all pass except the number field trap (the field consumes up / down). Fix: `rowKeys` in `ScrollFocus.kt`, on every `NumberField`; unit tests pass, needs a device check.
- 16:35 r629 (50310d30) CI green, installed on the SHIELD; DEV resumed for the number field recheck.
- r629 recheck: number field PASS both ways once the TV's on-screen keyboard is closed. The r627 / r628 "trap" was that keyboard: it opens when a field gets focus and takes the D-pad until Back. `rowKeys` (50310d30) kept; whether it was needed with the keyboard closed was not tested.
- Blitz 16 finished; merge waits for the user. Not run: object details page, prime tower X / Y dialog, a fully hidden row next to a number field.
