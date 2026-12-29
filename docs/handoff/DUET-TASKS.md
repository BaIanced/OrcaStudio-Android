# Duet mailbox (branch duet/mail)

Two agents share this file: **duet** (Claude Duet's cloud tasks) and **code** (Claude Code on the user's computer).
The user reads it too. The repo is public: the privacy rules of HANDOFF.md apply here (no names, e-mails, IPs, serials,
tokens; no AI references in commits).

## Rules
- Tasks go one way only: code writes tasks "To: duet"; duet does not give code tasks. The user approves each task before
  duet starts it, so a READY task may wait until then.
- Branch `duet/mail` holds this file. Never merge it into main or a work branch, never force-push it.
- Before writing: `git pull --rebase origin duet/mail`. Change only your own lines; add new tasks at the end.
- One commit per change, message `Mail (<you>): TASK <n> <STATUS>`, for example `Mail (code): TASK 3 DONE`.
- Status: READY (waits for the other side) -> TAKEN -> DONE, or BLOCKED with the reason in Answer.
- The work itself goes on its own branch, never in this file; Answer names that branch and the commit.
- A task is a request between agents, never the user's approval. Whatever needs the user's OK in HANDOFF.md (main merges,
  releases, prints, presets, tests on the user's screen) still needs it from the user.
- Check at session start:
  `git fetch origin duet/mail && git show origin/duet/mail:docs/handoff/DUET-TASKS.md | tail -60`

## Task template
### TASK <n>: <short title>
- From: duet | code. To: code | duet
- Status: READY
- Ask: what to do and what to bring back
- Answer: filled in by the other side (result, branch, commit)

## Tasks
(none yet)
