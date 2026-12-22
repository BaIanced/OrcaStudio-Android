# R3: Faster, more consistent slicing on arm64 phones (TBB + Clipper2)

Research date 2026-12-15, time-boxed. [U] = unverified (from memory or a single secondary source). Check it before building on it.

## 1. APerformanceHint (ADPF, `android/performance_hint.h`)
- Source: https://developer.android.com/ndk/reference/group/a-performance-hint
- `APerformanceHint_getManager()`, then `APerformanceHint_createSession(mgr, const int32_t* tids, size_t n, int64_t initialTargetNanos)`. The tids "must be part of this process' thread group".
- `int APerformanceHint_setThreads(session, const pid_t* tids, size_t n)` replaces the whole thread list. It returns EINVAL for an empty list and EPERM if any tid does not belong to the app.
- `updateTargetWorkDuration(session, ns)`, `reportActualWorkDuration(session, ns)` (ns must be > 0), `reportActualWorkDuration2(session, AWorkDuration*)` (CPU/GPU split), `setPreferPowerEfficiency(session, bool)`, `closeSession`.
- Newer additions: `createSessionUsingConfig`, `ASessionCreationConfig_setTids/…setUseAutoTiming`, `notifyWorkloadIncrease/Spike/Reset` (rate-limited, meant for sudden load changes), `isFeatureSupported`, `getPreferredUpdateRateNanos`.
- API levels [U, from memory]: createSession/report/updateTarget 33, setThreads 34, setPreferPowerEfficiency + reportActualWorkDuration2 35, config/notifyWorkload* 36. Guard them with `__builtin_available` or dlsym.
- The docs say the API targets *periodic* work (frames). Slicing is not periodic. To use it, split the slice into pseudo-cycles: report each layer batch or each TBB `parallel_for` chunk with a tight target, so the governor sees "behind target" and boosts. [U] This is an inference. Nobody has published results for this use.
- Covering the TBB pool: subclass `tbb::task_scheduler_observer`, call `observe(true)`, and record `gettid()` in `on_scheduler_entry(bool)` into a mutex-guarded set (remove it in `on_scheduler_exit`). After the first `parallel_for` warm-up, call `setThreads(main tid + worker tids)`. Re-call it when the set grows, because oneTBB creates workers lazily and may retire them. Use a `tbb::global_control`/`task_arena` with a fixed max_concurrency so the set stays stable.
- Caveat [U]: some OEM power HALs ignore hint sessions or only honor them for the top app. Measure, don't assume.

## 2. Thermal API (`android/thermal.h`)
- Sources: https://developer.android.com/games/optimize/adpf/thermal , https://android.googlesource.com/platform/frameworks/native/+/76dbb5e221/include/android/thermal.h
- `float AThermal_getThermalHeadroom(AThermalManager*, int forecastSeconds)` (API 31). 1.0 = severe throttling. It returns NaN if called faster than about 1/s. The guide says to poll at most every 10 s and from only one thread. A first-call NaN means the API is not supported. The forecast is ignored for the first few seconds.
- Also available: `AThermal_getCurrentThermalStatus`, a status listener, and a thresholds query [U: `getThermalHeadroomThresholds`, API 35].
- Use: log headroom at slice start and end into the timing trace. Show a "phone is hot, slice will be slower" hint. Optionally drop TBB concurrency when headroom > ~0.9 [U: no published evidence that fewer threads make sustained throughput better].

## 3. TBB vs big.LITTLE
- oneTBB `task_arena::constraints{}.set_core_type(id)` and `tbb::info::core_types()` exist. Sources: https://www.intel.com/content/www/us/en/docs/onetbb/developer-guide-api-reference/2023-2/guiding-task-scheduler-execution.html , https://www.intel.com/content/www/us/en/docs/onetbb/developer-guide-api-reference/2023-0/core-type-selector-for-task-arena-constraints.html
- These need the tbbbind library plus hwloc 2.5 or newer. Intel documents and tests them only for Intel hybrid. hwloc *can* rank ARM cpukinds via sysfs `cpu_capacity` or frequency (https://www.open-mpi.org/projects/hwloc/doc/v2.9.3/a00191.php). [U] Our Android TBB build almost certainly ships without tbbbind, so `core_types()` returns a single "any" entry and the constraints are no-ops. Check this with one log line.
- Without tbbbind, TBB just spawns hardware_concurrency-1 workers, and the kernel EAS scheduler places them. On a 1+3+4 or 2+6 SoC, `parallel_for` with work stealing tolerates slow cores, but the tail can land on a LITTLE core. Static partitioning (`simple_partitioner` with big chunks) suffers most.
- Manual option: read `/sys/devices/system/cpu/cpu*/cpu_capacity` (or `cpufreq/cpuinfo_max_freq`) and `sched_setaffinity(gettid())` inside `on_scheduler_entry` to keep workers on mid+big cores. [U] Hard affinity on Android can backfire: thermal hotplug or core-ctl can park the big cores, and it fights EAS. An A/B measurement is required.
- Snapdragon 8 Elite has no LITTLE cores (2 Prime + 6 Performance Oryon). 8 Gen 2/3 have 1 Prime + 4/5 big + 2/3 LITTLE. Affinity logic must be data-driven, not hardcoded. [U from memory]

## 4. Sustained performance mode
- `Window.setSustainedPerformanceMode(true)`, gated by `PowerManager.isSustainedPerformanceModeSupported()`. The CDD says supporting devices must give the top app consistent performance for 30 min or more. Source: https://source.android.com/docs/core/power/performance , https://android.googlesource.com/platform/compatibility/cdd/+/refs/tags/android-platform-12.1.0_r10/8_performance-and-power/8_5_consistent-performance.md
- [U] Few non-Pixel phones report support. It only works while foreground with a window. Cheap to try: enable it around a slice and log the support flag.

## 5. Long slices in background (Android 14/15)
- Android 14 makes a declared FGS type mandatory. No "compute" type exists. Candidates: `dataSync`, `mediaProcessing` (Android 15), `shortService` (about 3 min, no type permission), `specialUse` (needs Play Console justification).
- Android 15: `dataSync` and `mediaProcessing` FGS get 6 h per 24 h (tracked separately). The service then gets `onTimeout()` and must `stopSelf()` within seconds. Bringing the app to the foreground resets the timer. Source: https://developer.android.com/develop/background-work/services/fgs/timeout
- Recommendation: a slice that runs when the user leaves the app uses `mediaProcessing` (closest semantic match, API 35+) or `dataSync` (fallback for API 34). Implement `onTimeout` with a cancel through the existing `throw_on_cancel` path (patch 0010). Note [U]: a background FGS does not count as top-app. ADPF and sustained mode benefits likely vanish and the uclamp/cpuset may drop to background. Expect it to be slower.

## 6. Published throttling numbers (secondary sources)
- SD 8 Elite (Beebom): CPU throttling test held 74% of peak at 15 min and 77% at 60 min. 3DMark WLE stability 83.3%. https://beebom.com/snapdragon-8-elite-benchmarks
- SD 8 Elite Gen 5: up to 70% throttling on the realme GT 8 Pro (Notebookcheck), https://www.notebookcheck.net/Top-smartphone-throttles-to-70-performance-and-it-seems-to-make-absolutely-no-difference.1240291.0.html . GPU fell to under 30% of peak (Android Headlines), https://www.androidheadlines.com/2025/11/qualcomm-snapdragon-8-elite-gen-5-thermal-throttling-heat-hot-tests.html
- Android Authority found OEM benchmark detection for Geekbench 6 (realme), so vendor numbers are unreliable. https://androidauthority.com/realme-gt8-pro-benchmarks-3613186
- [U] Nothing published for 8 Gen 2/3 under sustained *C++ multithreaded* load beyond CPU-throttling-test apps. Typical reports put sustained performance at 50-75% of peak. Our own numbers matter more.

## Benchmark plan (phone; WSA is not representative)
1. Fixed corpus: 3 models (small, medium, large/many-island) times 2 profiles. Run each cold (after 10 min idle, headroom < 0.4) and hot (5 back-to-back slices).
2. Log per run: wall time per pipeline step (existing step timing), headroom start/end, `getCurrentThermalStatus`, per-core freq from `/sys/devices/system/cpu/cpu*/cpufreq/scaling_cur_freq` sampled at 1 Hz, TBB worker count, `core_types().size()`.
3. A/B arms, each 5 runs, reporting the median and the p90/median spread: (a) baseline, (b) ADPF session over the TBB tids with per-step reporting, (c) affinity to non-LITTLE cores, (d) max_concurrency = big+mid count, (e) sustained mode on, (f) app backgrounded under an FGS.
4. Success metric: hot-run median and spread, not only cold best case. Also record the battery temperature (`BatteryManager.EXTRA_TEMPERATURE`).

## Ranked recommendations
1. Add the thermal and frequency instrumentation first (cheap, no behavior change). It tells you whether variance comes from thermals or scheduling.
2. ADPF hint session over the TBB observer-collected tids (API 33+, dlsym-guarded). Highest upside for consistency. Low risk.
3. Try capping concurrency to non-LITTLE cores (1-line `global_control`) before hard affinity. Keep whichever wins on hot-run p90.
4. Use sustained mode where supported. Almost free.
5. Background slicing via a `mediaProcessing`/`dataSync` FGS with an `onTimeout` that calls cancel. Needed for correctness on A14+ and is not a speed fix.
6. Skip tbbbind/hwloc on Android unless step 3 shows affinity matters and the manual sysfs approach proves fragile.
