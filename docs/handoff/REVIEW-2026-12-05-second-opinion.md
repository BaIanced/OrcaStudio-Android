# Second opinion (Opus/high, read-only, 2026-12-05, at fee92d7) on feature levels, mesh room at Standard, object list

Coordinator spot-checked: FeatureLevel.kt:153 bounding_box -> VIEW_EXTRAS, PrepareOverlay.kt:569 `extras || boxOn`,
PAINT_SEAM / LAYER_GCODES at EVERYTHING (FeatureLevel.kt:72,78), strings.xml:13 "Pause / color change at X mm". Other citations unchecked.

Goal (reviewer): calmer screen that keeps the model visible, without removing power tools (ANSWERS 28, 32, 42, 44).

1. Feature levels: keep (registry FeatureLevel.kt:21-91; ~1,240 lines incl. tests). "Show advanced tools" toggle can sit on top later
   (spec :258-260). Simple has no clear user and causes most edge cases: keep, no more polish. Blind spot: existing installs get
   Everything, so the user's own complaint (layout, panels covering work) is not touched by levels. Suggestion: the user runs
   Standard on their phone for a few days; what they miss moves down (better than hot / cold on 2a). Unreachable drop branch:
   keep as guard + JVM test.
2. Mesh room wrap at Standard: keep (only way to add a hole / shape to a download at Standard; same wrap Everything runs,
   AppViewModel.kt:246-255; empty visit discarded on Done, :203-206). Risk: wrap runs on entry (ScadController.kt:292-320 exports
   all parts); the 830k-tri mesh hang is logged unfixed: test Edit shape at Standard on it on the phone before merge. Reword the
   note (strings.xml:183) to "You can add shapes and holes. The model stays as it was unless you add something." Unverified:
   paint survival after a shape is added (ScadController.kt:1019 keeps paint only on unchanged pieces).
3. Object list: mockups miss half the tab: the selected-object editor (typed position / rotation / scale / size, mirror, copy,
   filament, parts & modifiers, height ranges; PreparePanel.kt:592-650) exists nowhere else. Mockup "Hide" = new feature (no code).
   Pick B2 (count chip + popup; tap selects, long-press = existing object menu via SceneController.openMenuAt :571 /
   ViewContextMenu PrepareOverlay.kt:373) + "Details..." item opening the editor on demand. Drop A2 / AB (left drawer fights the
   Android back swipe and a left edge menu, EdgePanel.kt:91; handles hard to see, ANSWERS 40) and AE.

2a row moves proposed: LAYER_GCODES -> Standard (it is pause / colour change, not raw G-code); PAINT_SEAM + PAINT_FUZZY -> Standard
(chips inside a paint shop Standard already opens, PaintShop.kt:77-79; FeatureLevelTest.kt:182 changes); bounding box -> Simple
(drop "view.bounding_box" at FeatureLevel.kt:153 and `extras ||` at PrepareOverlay.kt:569; closes the backlog item).

Unlogged risks: too many layout variants (3 plate switchers, edge menu on/off/side, room on/off, 3 levels): build ONE object-list
variant, no style setting. Hidden tools undiscoverable from tutorials: add a "More tools: More > Tools to show" line at the end of
the More menu. MCP can't see the level (app_state lacks it, McpTools.kt:285): report it, maybe a setter (would unblock D3 check 5).
Order: settle 2a + mesh (small edits), phone big-mesh check, merge levels; object list as its own round after.
