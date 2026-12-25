# Blitz 23: is the engine update slower? (2026-12-24/25)

**Answer: no.** The 8 % slowdown in `NOTES-b22-engine-run.md` did not repeat. With the two versions run alternately, r659 is about 6 to 9 % faster than r658 on the same large model. Its longer cancel comes from the step the slice is in after 20 s, not from slower cancel checks. No patch is needed.

r658: app source 7051ab9c, engine pin 2aeb1488. r659: commit ae175aa6, engine pin 4dc0120bb.

## How it was measured

- WSA only. Headless instrumentation test, the same test code in both versions, debug app with the native libraries from each CI build. New process for each run.
- Same model and presets as the first comparison: sphere of 120 mm radius (638,400 faces, 1200 layers), Bambu Lab A1 0.4, "0.20mm Standard @BBL A1", "Bambu PLA Basic @BBL A1".
- Wall time and process CPU time were noted at every progress message. A step below runs from its message to the next one.
- Full slices in three series: B A B A... (5 + 5), A B B A... (4 + 4), and a mixed one (3 of r658, 6 of r659).
- The PC was not idle. Other programs used about 4 to 5 cores the whole time, so single runs vary by several seconds.

## Full slice, seconds

| | r658 | r659 |
|---|---|---|
| Runs | 12 | 15 |
| Mean | 50.1 | 47.0 |
| Median | 50.5 | 46.1 |
| Fastest to slowest | 47.8 to 52.6 | 44.7 to 52.8 |
| CPU time, median | 509 | 459 |
| First comparison (3 runs each, not alternated) | 51.3 mean | 55.7 mean |

Three of the 15 r659 runs were slow (50.8 to 52.8 s), all in the first series. They used more CPU time for the same work, mostly in the toolpath steps, where the two versions are otherwise equal. The most likely reason is the load on the PC, which would also explain the first comparison. This is not proven: the PC's load was not recorded in that series, and none of these runs reached the 54 to 57 s of the first comparison.

## Time per step, median seconds

| Step (progress message) | r658 wall | r659 wall | r658 CPU | r659 CPU |
|---|---|---|---|---|
| Slicing mesh | 1.0 | 0.7 | 8.8 | 5.3 |
| Generating walls | 2.8 | 1.2 | 37.8 | 18.7 |
| Generating infill regions | 1.9 | 1.1 | 24.3 | 15.1 |
| Generating infill toolpath | 8.6 | 8.6 | 134 | 135 |
| Checking support necessity | 0.7 | 0.2 | 9.5 | 3.8 |
| Detect overhangs for auto-lift | 0.25 | 0.10 | 3.0 | 1.3 |
| Optimizing toolpath, walls | 4.5 | 4.4 | 71 | 70 |
| Optimizing toolpath, infill | 12.0 | 11.5 | 188 | 179 |
| Generating G-code, until the first layer message | 3.5 | 3.5 | 10.3 | 10.1 |
| Generating G-code, layers | 5.1 | 5.2 | 13.2 | 13.6 |
| After "Done": free memory, write the preview | 9.5 | 9.2 | 9.5 | 9.2 |

- No step got clearly slower. The largest increase is 0.15 s in the G-code export, which is within the spread.
- The steps that got faster are the ones that cut and offset polygons a lot. The likely reason is upstream commit e44bb4f5b, "Update Clipper2 to 3.0.0". This was not tested on its own.
- The supports step was not measured: the model has supports off, so only the "is support needed" check ran.

## Cancel, ms until stopped

| Cancel after | Step at that moment | r658 | r659 |
|---|---|---|---|
| 10 s | Generating infill toolpath | 237, 239 | 235, 235 |
| 20 s | Optimizing toolpath, walls | 141 | not hit |
| 20 s | Optimizing toolpath, infill | 297, 295, 429, 353 | 310, 368, 325, 332, 502 |
| First comparison, 20 s | not recorded | 165, 156, 155 | 314, 535, 282 |

- In the same step, both versions need about the same time. After 20 s, r658 is right at the change from walls to infill (infill started 19 to 22 s in), while r659 was already 3 to 5 s into the infill part. The first comparison fits this: r658's times look like the walls part and r659's like the infill part.
- Where the wait comes from, in both versions: `simplify_extrusion_path()` checks for a cancel once per layer (`src/libslic3r/PrintObject.cpp`, 1089 and following). There is no check inside a layer (`src/libslic3r/LayerRegion.cpp:1092-1106`), so all layers already started are finished first. The number of cancel checks in `PrintObject.cpp` is the same in both pins (62).
- Cancel after 3 s and 23 s was planned but not run, for lack of time.

## Patches 0010, 0012 and 0013

Compared old against new. No performance work was lost.

- 0010 (cancel inside Clipper2): same check places and intervals, plus one more loop.
- 0012: the same change, extended for the new overhang fields.
- 0013: only surrounding lines differ, as far as read.

## How sure

- r659 is not slower on this model and device: high confidence.
- The cancel difference is the step, not the engine: high confidence.
- Clipper2 3.0.0 is what made the early steps faster: likely, not tested.
- PC load explains the first comparison: plausible, not proven.
- Not covered: a real phone or tablet, models with supports, painted or multi-colour models.

## Options

1. **Accept (recommended).** Nothing to fix.
2. Small patch: a cancel check per path in `LayerRegion::simplify_entity_collection()`. It could save at most about 0.3 s per cancel and adds one more patch to carry at each engine update. Not worth it now.
3. A setting: nothing to set.

If slicing speed is wanted later, look at two places that cost the same in both versions: "Optimizing toolpath" (about 16 s of 46) and the single-threaded part after "Done" (about 9 s, `android/core/jni/OrcaEngine.cpp`: `print.clear()` and `write_preview`).

## State left behind

The four test packages are uninstalled. The release app and the debug package are still installed and were not used. No source was changed. Test code, scripts and raw results are in `D:/build/b23-perf` (`run.sh`, `steps.py`, `cancel.py`, `out/`).

## Recommended next step

Drop the slowdown as a reason to hold back the engine update, and correct the "8 % slower" line in `NOTES-b22-engine-run.md` with a pointer to this file. For future version comparisons, alternate the runs and do at least five of each. If a real device is at hand, one alternated check there would cover what WSA cannot show.
