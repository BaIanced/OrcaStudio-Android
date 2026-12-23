# Review: b17-SCENE, b17-RENDER, b17-MCP (2026-12-23, 02:46)

Read-only review by code reading; nothing was built or run on a device (the log mask patterns were tried on sample lines in Python).
Reviewed tips: b17-SCENE a2844e28 (10 commits), b17-RENDER 1c22efc2 (8), b17-MCP 7970e193 (16), all based on 267da79e.
Line numbers are those of the branch tips. Paths are under `android/app/src/main/java/app/orcaandroid/`.

## Findings

### 1. Medium, b17-SCENE (4732d67b), ui/SliceController.kt:118: a slice the user waits for can end without a word
`if (store.value.device.sliceSettings() != sliced) return` also applies to a foreground slice.
- Scenario: tap Slice, then change a filament colour, a setting or a preset while it runs (or an AI client calls settings_edit). The slice runs to its end, the progress goes away, no Preview opens, and there is no toast or error. With auto-slice off nothing starts again.
- Slice all: the loop in `sliceAll` only stops on an error or Cancel, so it goes on and ends as if complete, with that plate unsliced.
- Dropping the old result is right; the silence is the regression (before, the result was shown).
- Fix: when `isSlicing` is true at that point, show a message ("Settings changed while slicing, slice again") or slice the plate once more. In Slice all, slice that plate again or stop with the message.

### 2. Medium, b17-MCP (0ac68778), ai/McpTools.kt:179: object_transform still tells the client it makes two undo steps
The commit makes turn / scale + move one undo step, but the tool description still says "With pos and rot / scale together it is two undo steps."
- Scenario: a client takes back its own call with two `undo` calls, as told. The second one takes back the user's previous edit.
- Fix: remove the sentence or say "one undo step".

### 3. Low, b17-SCENE (727dbef6), ui/SliceController.kt:73-76 and 111: an old Cancel can stop a newly promoted slice
`userCancelled` stays true after a cancelled foreground slice; a background slice does not reset it. `promote()` first sets `background = false` (line 73) and only then clears `userCancelled` (line 76). The new check in the progress callback (line 111) runs on the engine thread.
- Scenario: cancel a slice, auto-slice starts in the background, tap Slice. A progress step between lines 73 and 76 sees both flags and cancels the slice. By then `userCancelled` is false, so "Slicing cancelled" shows as a slice error. The window is very short.
- Fix: clear `userCancelled` (when not `batch`) before the `store.update` in `promote()`.

### 4. Low, b17-MCP (0f23cf60) together with 6626dada, ai/McpTools.kt:1460: design_set refuses older designs with a slider named `i`
6626dada on claude/handoff-continuation-rseql3 adds `i` to `Dim.RESERVED`. It only picks another name for new sliders; it does not rename existing ones. b17-MCP alone does not have the problem.
- Scenario: a saved design already has a slider `i`. Sending design_get's design back through design_set with any small change now fails with "dims[0].name 'i' is reserved in OpenSCAD".
- Fix: in `validate`, accept a reserved name the open design already uses, or rename such sliders on load.

## Integration

- During this review all 33 commits up to b17-SCENE a2844e28, b17-RENDER cf1da98f and b17-MCP 7970e193 were picked onto claude/handoff-continuation-rseql3 (checked at 45177e30: same patches, and the touched files equal the branch tips). So the findings above are on that branch too.
- Not picked yet: b17-RENDER 1c22efc2 (a tap on a shape builder handle no longer moves the shape), committed 02:43. Nothing found in it.
- Files changed by more than one of the three branches: none.
- Files changed by one of them and by other commits on claude/handoff-continuation-rseql3 since 267da79e: none. Trial merges (`git merge-tree`) of every pair had no conflicts.
- Behaviour that meets across files:
  - `Dim.RESERVED` (scad/ShapeModel.kt, 6626dada) and design_set / dim_set: finding 4.
  - Cancel while preparing: 727dbef6 (Kotlin) and f877c536 (OrcaEngine.cpp) solve the same case at two stages. They fit together, keep both.

## Checked, nothing found

- RENDER: tap test on round and rectangular beds; depth range and bias of the real shadow set in both programs that use them; the still picture's key; finger lifting in both views; prime tower drag. The commits create no GL objects.
- MCP: every argument the tools read is in their schemas (debug gesture tool included); the confirm dialog still guards the same tools; token, Origin and session checks still come before the body and the new 413 reply; accept loops end on stop; the log mask hides no less than before on the sample lines, except that `token: Digest abc` now keeps the word Digest (the value was already visible).
- SCENE: selection after a removed copy or part, paste after a delete, kept process edits when saving a printer preset, deleted filament presets, Recent entries of converted files, opening G-code during a background slice.

## Recommended next step

Fix findings 1 and 2 on claude/handoff-continuation-rseql3 before the next build (3 is a one-line move in the same file as 1), pick 1c22efc2, then test on a device: change a filament colour during a slice, once with Slice and once with Slice all.
