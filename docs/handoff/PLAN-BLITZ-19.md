# Blitz 19 (build mode, /loop, 2026-12-23 13:10)

Base: the work branch at launch (r642 + notes). Worktrees .claude/worktrees/b19-<id>, branch b19-<id>. K = android/app/src/main/java/app/orcaandroid.
Rules for every agent: `PLAN-BLITZ-15.md` "Rules for every agent", with these changes: only DEV touches WSA; nobody touches the phone or the SHIELD; time box 35 min. One commit per fix, a unit test where the JVM can reach it. First check in the source that a listed problem is real; if it is not, or is already fixed, say so with file:line and leave it. Gradle only through `bash /d/build/b13/gradle.sh b19-<id> <absolute C:/ worktree> :app:compileReleaseKotlin` (or `:app:testDebugUnitTest`).
Not in scope: anything under "Needs a user decision" in HANDOFF-BACKLOG.md, store texts.

## Wave 1
- [ ] PARK sonnet/medium: land the parked blitz 17 work: the reader fuzz tests (uncommitted in worktree b17-CORE, read-only there) and commit d34e903e of b17-CAMX (camera address from the Bambu report, RTSP tests). Files: K/net/BambuReport.kt, K/core/*Reader*.kt, tests. Done when: ported, any reader bug the fuzz finds is fixed, tests green.
- [ ] MEM opus/high: low-memory end at ~15 GB (Slice all on two huge plates; a 180 mm cube at 0.1 mm with 40 % gyroid). Find what is kept that need not be (results of other plates, G-code preview data, copies between engine and Kotlin). Files: android/core/jni/*, K/core/Engine.kt, K/render/* preview buffers. Done when: the memory owners are listed with file:line and the safe savings are committed.
- [ ] SMALL sonnet/medium: new-window links on the Bambu sign-in page (OrcaCloudSection.kt has the fix to reuse); `scrollingFocus` where the backlog lists it as unchecked; an open session after a backup restore. Files: K/ui/* except K/ui/preview. Done when: each is fixed or shown not to be a problem.
- [ ] DEV sonnet/medium: WSA hidden display, r642: the open device checks in the backlog that need no sign-in, print, phone or TV. Output NOTES-b19-dev.md.

## Run log
Start usage 5h 1 %, weekly 78 %; the window resets about 18:00.
13:10 launched PARK, MEM, SMALL (worktree and branch b19-<id>) and DEV (WSA, NOTES-b19-dev.md).
