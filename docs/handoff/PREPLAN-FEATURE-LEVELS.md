# Preplan: feature levels (less clutter, advanced tools optional) — written 2026-12-03, RUNNING

**Status 2026-12-03:** questions answered (ANSWERS 52: 3 levels; Standard also gets Split, Assemble, layer height,
Calibration; hidden = gone; new Standard / old Everything; slicer mode separate; one-switch toggle logged for later).
W0 skipped. W1 done: `docs/design/FEATURE-LEVELS-INVENTORY.md` (94 rows, 25 gate points). W2 spec dispatched (opus):
`docs/design/FEATURE-LEVELS.md`. Next: review W2, then W3 build.

User ask (2026-12-03): "three levels of UI / features, OR if better a setting that makes sculpt / other UI clutter
advanced features optional; maybe a big task, come up with a preplan first." This is the preplan: the next /next run
asks the open questions below first, then runs the waves. Nothing is built yet.

## Pain story (from earlier verdicts)
ANSWERS 28 / 32: too many tools, the left column of round badges must go, the floating tool card covers the plate,
"fewer tools, nested". A new user sees Sculpt, Mesh edit, Boolean, Deform, Blend, Volumes, Split, Assemble, Layer height,
Python / AI tools next to Move / Scale / Slice. Most never need half of it.

## Recommendation: one "Feature level" setting with 3 levels (not a sculpt-only switch)
- **Simple**: import, samples, add shape / text, move / rotate / scale / center, arrange, duplicate / delete, slice,
  preview, print / send, filament slots.
- **Standard** (default for new installs, my proposal): Simple + cut, paint (colour + supports), lay on face, measure,
  shape builder (Add design / Edit shape), plates, object settings.
- **Everything** (default for existing installs, so nothing they use disappears): Standard + Reshape / sculpt, Mesh edit /
  push-pull, mesh Boolean / Simplify / Deform / Blend, volumes / modifiers, split, Assemble, variable layer height,
  OpenSCAD code + Customizer, Python, calibration, Focus room, edge menu (still Experimental).
- Why levels over a single toggle: a sculpt-only switch fixes one tool; a per-feature switch list is its own clutter.
  One registry (feature id -> minimum level) gives both: a "toggle" is just Standard vs Everything. The level map is a
  proposal for the user to mark hot / cold, not a decision.
- Optional later: "Show anyway" per feature (long-press a hidden entry in a "More tools" list pins it), only if asked.
- AI / MCP tools are NOT gated (an agent can still call everything); only what the UI shows changes. (my call)

## Hooks already in the source (verified 2026-12-03)
- `MenuNode.visible: (UiState) -> Boolean` (ui/prepare/MenuTree.kt:96): every edge-menu / hold-menu entry has an id
  (`plate.edit.reshape` :264, `plate.edit.mesh.boolean` :289 ...), so the edge menu gates by id for free.
  Edge menu is batch 8 (FROZEN) and default off: only add the `visible` check there, no other batch 8 work.
- The default UI (edge menu off) does NOT go through MenuTree: the toolbar, Prepare panel tool card, `Tool` sealed
  interface (ui/AppState.kt:34), FocusRoom `RoomTool` (ui/FocusRoom.kt:43), Add menu and More need their own gates.
  This is the bulk of the work; W1 lists every entry point.
- There is already "Expert settings" (core/AppSettings.kt:350, shows every slicer option) and Orca's option modes
  (core/Models.kt:78: 0 simple, 1 advanced, 2 expert, 3 develop). Open question 4: fold it into the level or keep it.

## Open questions (ask in ONE AskUserQuestion at the start of the run; log answers in docs/audit/ANSWERS.md)
1. 3 levels (recommended) or one switch "Show advanced tools"?
2. Hidden features: gone entirely (recommended) or listed greyed in a "More tools" entry that explains the level?
3. Defaults: new installs Standard, existing installs Everything (recommended), or everyone Everything?
4. Slicer settings: does the level also pick the settings mode (Simple -> simple options, Everything -> Expert switch on),
   or stay separate (recommended: separate, fewer surprises)?
Also ask hot / cold on the level map above (one option set: looks right / move some tools / rethink).

## Waves (dynamic workflow, coordinator on Opus, same rules as PLAN-BLITZ.md)
- **W0 sketch round** (memory visual-react-dont-specify; only if the user wants to see it before the build): one
  artifact with 4 rough sketches (A Settings level picker, B first-run "How much do you want to see?", C "More tools"
  list with hidden entries, D same screen at the 3 levels side by side); user marks hot / cold.
- **W1 inventory** (sonnet/medium, read-only): every user-facing entry point to a feature (toolbar, Prepare tool card,
  Add / More / Object menus, FocusRoom tools, Settings rows, dialogs, long-press menus) -> table: feature id, file:line,
  how it shows today, proposed level. Output `docs/design/FEATURE-LEVELS-INVENTORY.md`.
- **W2 spec** (opus/high, or a Fable gate if the user launches one, memory no-fable-dispatch): `docs/design/FEATURE-LEVELS.md`:
  `FeatureLevel` enum + `Feature` registry (id -> level), one `UiState.shows(feature)` check, setting + migration
  (existing installs -> Everything), what happens to an active tool when the level drops (tool -> None, like
  `toolAfterScreenChange` ui/AppState.kt:94), tests list. Split into tasks by file area so agents don't collide.
- **W3 build** (sonnet/high agents in parallel worktrees): T1 registry + setting + migration + JVM tests; T2 Settings UI
  (+ first-run picker if hot in W0); T3 gate toolbar / Prepare tool card / `Tool`; T4 gate Add / Object / More menus +
  MenuTree `visible`; T5 gate FocusRoom tools + builder extras. Coordinator merges, compile + JVM on the tip.
- **W4 check** (sonnet/medium, WSA hidden VD only): each level: screenshot / layout dump of plate, Add, Object, More,
  FocusRoom; a hidden tool can't be reached; switching level mid-tool drops the tool cleanly; MCP still reaches all.
  Then one CI build, install on the phone (no tests on the phone's main screen; VD only), close-out questions.
- Size: big, likely 2 runs (W0-W2 in one, W3-W4 in the next). Fits after the blitz close-out.

## Lessons from the blitz run (apply here)
- Agent worktrees were cut from an old commit (a93fc13), not the branch tip: every code agent starts with
  `git reset --hard <tip>` (give the hash) and reports its base.
- A device agent's worktree is deleted after its handback: the coordinator makes device worktrees itself
  (`git worktree add --detach C:/Users/Vince/build/wt-<id> <tip>`), and src-orca is junctioned for builds.
- CI can fail on a Gradle plugin portal blip before compiling: rerun the failed job once before debugging.
- All tests on a hidden virtual display, never the user's main screen (user 2026-12-03, phone included).
