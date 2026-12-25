# Upstream OrcaSlicer base

Background on how the port uses these sources: [docs/porting-notes.md](../docs/porting-notes.md).

This Android port builds the OrcaSlicer sources in `../src-orca` (the submodule itself stays unmodified; the CI applies
`patches/src-orca/*.patch` before the build, and a patch that no longer applies after an upstream bump fails it).

| | |
|---|---|
| Repository | https://github.com/SoftFever/OrcaSlicer |
| Commit | `4dc0120bb59e1c38afa74cbd604cfc3a7ebab072` |
| Commit date | 2026-12-23 |
| Version | OrcaSlicer 2.6.0-dev (`SLIC3R_VERSION` 02.08.01.55) |

## Updating to a newer upstream

`.github/workflows/orca-upstream-watch.yml` does steps 1 and 3 weekly (Mondays) on the branch `upstream/orca-main`
(main plus one commit moving `src-orca` to OrcaSlicer main, rebuilt and force-pushed by the workflow).
It builds that branch without publishing a release and lists the changed files from step 2 in the
commit message. Merging the branch into main, after the build and the tests pass, is done by hand.

1. Check out the new commit in `src-orca` and update the table above.
2. Review upstream changes to the files the port depends on:
   - `deps/*/*.cmake` – the Android superbuild (`android/deps`) includes these recipes.
   - `src/libslic3r/CMakeLists.txt` – link list mirrored by `android/core/CMakeLists.txt`.
   - Top-level `CMakeLists.txt` – compile flags/defines replicated in `android/core`.
   - `src/slic3r/GUI/Tab.cpp` – source of the settings layout (`scripts/extract_settings_layout.py`).
   - `src/OrcaSlicer.cpp` (CLI slicing flow) – reference for `android/core/jni/OrcaEngine.cpp`
     (including `Print::set_machine` and the belt printers' open bed edge).
   - `src/libslic3r/Print.cpp` (`object_skirt_offset`) – mirrored by the arrange code in `core/jni/OrcaScene.cpp`.
   - `src/slic3r/GUI/ConfigManipulation.cpp` – `toggle_print_fff_options` is extracted at build time
     (`scripts/extract_option_toggles.py`) for the greyed-out/hidden option rules.
   - `src/slic3r/Utils/ColorSpaceConvert.cpp` – wx-free part extracted by `scripts/extract_color_space.py`
     (flushing volume calculation).
   - `src/slic3r/GUI/Plater.cpp` (`calib_*`) – ported by hand to `core/jni/OrcaExtras.cpp` (`calib_start`).
   - `src/slic3r/GUI/Plater.cpp` (`Sidebar::build_filament_ams_list`, `Sidebar::sync_ams_list`) and
     `src/slic3r/GUI/GUI_App.cpp` (cloud preset sync) – mirrored by `core/jni/OrcaProject.cpp`
     (`sync_filaments`, `load_cloud_presets`).
   - `src/slic3r/GUI/DeviceErrorDialog.cpp`, `HMS.cpp`, `DeviceManager.cpp` (`command_*`, report parsing),
     `DeviceCore/DevHMS.cpp`, `DeviceCore/DevFilaSystem.cpp` – printer prompt buttons, message catalog and
     report fields mirrored by `app/.../net/BambuReport.kt` and `HmsCatalog.kt`.
   - `src/slic3r/GUI/Jobs/ArrangeJob.cpp`, `GLGizmoCut.cpp` – conventions the scene code relies on
     (items start with `bed_idx = 0`; cut planes are relative to the instance offset).
   - `src/slic3r/plugin/*` – the plugin host `core/plugins.cmake` compiles. Upstream moves GUI includes into it
     now and then (`slic3r/GUI/I18N.hpp`, `format.hpp`: stand-ins in `core/plugin/gui_stub`); the wx-bound files
     (`PluginManager`, `PluginAuditManager`, `PluginConfig` tail, `PluginHost{App,Ui,Presets,Tools}`) have Android
     versions in `core/plugin/` that must keep the upstream headers' declarations. A new source that the compiled
     ones call (as `host/PluginPrinterAssets.cpp`) has to be added to `core/plugins.cmake`, or the link fails.
   - `patches/src-orca/*.patch` – apply them in order on the new commit. Patches that follow upstream internals
     closely: 0010 (cancel checks in the bundled Clipper2, now 3.0.0), 0012 (smaller `MoveVertex`: every new field
     upstream adds costs memory per move) and 0013 (`GCodeProcessor`).
   - `resources/profiles`, `localization/i18n` – packed into the app by `scripts/pack_resources.py`.
3. Rebuild with `android/scripts/build.sh` (a changed dependency recipe requires deleting
   `~/build/orca-android/deps`).
4. Run the test suite on a device or emulator (`android/scripts/engine_test.sh <serial> <CI apk>`); it slices
   the option matrix, the calibration tests and the scene tools against the new core.

Workarounds that exist because of upstream structure (re-check them on every update):

- `core/jni/nanosvg_impl.cpp` – upstream defines the nanosvg implementation in the GUI.
- `core/CMakeLists.txt` – empty `fontconfig` target; OpenVDB is required only by SLA hollowing.
- `OrcaEngine::load_presets` marks all loaded presets visible (the desktop hides models not
  ticked in its setup wizard, and `select_preset_by_name` silently falls back otherwise).
- `OrcaEngine::drop_to_bed` computes missing volume convex hulls: volumes created by `Cut` have
  none, but `ensure_on_bed()` and the arrange polygons are built from them.
