# Next-level research (2026-12-15, quick pass; user: "deep research anything that could take this app to next level")
Status: first pass cut short by quota (5 searches). Each line = lead + why it matters to us. Unverified unless marked.

- OrcaSlicer 2.5.0/2.5.1 (upstream): Python plugins + Permissions tab, belt printers, colour mixing from loaded
  filaments, 3D surface texture, experimental parametric Design tab, H2C/A2L, faster slicing; Bambu process presets now
  default to Grid infill. 2.4: Orca Cloud profile sync, "Use 3MF instead of G-code" send option, Z anti-aliasing.
  -> Check our src-orca pin vs 2.5.1 (NOTES-upstream-2.5.md exists); texture + colour mixing are touch-friendly wins;
  Design tab overlaps our design room (upstream-overlap rule: keep ours where it wins on touch).
  https://www.orcaslicer.com/wiki/releases/release_2_5_0.html , https://www.orcaslicer.com/wiki/releases/release_2_5_1
- Manifold (elalish/manifold): robust fast mesh booleans; C++ core + Java binding. -> candidate engine for sculpt/CSG/
  OrcaMesh edit booleans on-device (NDK build not confirmed). https://github.com/elalish/manifold
- Image-to-3D open models: TRELLIS.2 (MIT, 4B, big GPU), Hunyuan3D 2.1 (open shape+texture, SDF -> watertight),
  Pixal3D (Tencent ARC, SIGGRAPH 2026, GLB, low-VRAM mode). -> "photo -> printable model" via the user's PC/llama-style
  server or cloud, then repair + slice on the phone. Not on-device.
- OpenPrintTag (Prusa, NFC, free/GPL, on every Prusament spool since 2025-10): material, colour, settings, remaining
  length on a writable tag. -> phone NFC read/write = spool scan -> filament preset + remaining-length tracking (fits
  the 3D Filament Profiles "Log print" flow). https://help.prusa3d.com/article/openprinttag_978161
- Print failure detection: Obico = YOLO-based (server), obico-bambu runs it per camera frame with no cloud. -> parked
  user idea "AI print-failure watch": port the model to TFLite/LiteRT on the phone over the LAN camera (licence check
  first). https://github.com/Fexiven/obico-bambu , https://www.obico.io/blog/how-obico-ai-failure-detection-works/
## Pass 2 (2026-12-15)
- Bambu auth (2025, no 2026 change found): firmware blocks unauthorized "critical operations"; LAN-only Developer Mode
  keeps MQTT + video + FTP open without auth (no cloud); Bambu Connect = official bridge (Orca declined it). -> our
  printer control must keep a Developer-Mode path + say so in UI; watch firmware notes. Verify against our obn code.
  https://wiki.bambulab.com/en/software/third-party-integration
- Phone scanning: no open-source Android splat->mesh app found. KIRI Engine (closed) has 3DGS->Mesh 3.0 (2026-04);
  Scaniverse Android meshes in the cloud. Open parts: Brush (Rust, Android build; mesh export unconfirmed), splatkit (MIT
  Vulkan splat viewer), Mobile-GS (ICLR 2026). -> "scan -> print" = import KIRI/Scaniverse exports first (cheap win:
  make sure OBJ/PLY/GLB import + repair handle them); own pipeline later. https://github.com/ArthurBrussee/brush
- On-device LLM: ML Kit GenAI Prompt API (alpha 2025-10, Gemini Nano, best on Pixel 10; Gemma 3n to prototype). ->
  offline natural-language commands over our MCP tool set ("make it 20 % bigger, add brim"), no server needed on
  supported phones; fallback to the PC llama server / MCP clients.
  https://android-developers.googleblog.com/2025/10/ml-kit-genai-prompt-api-alpha-release.html
- Model sites: no current public APIs confirmed for Printables / MakerWorld / Thingiverse (Thingiverse bought by
  MyMiniFactory 2026-02-12). -> keep the in-app web-site approach (like 3D Filament Profiles) + share-intent import.
- Android XR: Jetpack SceneCore / ARCore for XR / XR Runtime beta (2026-08), Compose for XR next; SpatialGltfModel
  (DP4, 2026-05), custom meshes (experimental). -> a Galaxy XR / Android XR "inspect the plate in 3D" mode via glTF
  export of the plate, low effort vs the Quest port. Hand to the VR agent (claudechat) if pursued.
  https://android-developers.googleblog.com/2026/08/jetpack-xr-sdk-core-libraries-beta.html
- Not searched yet (next pass): Moonraker/Prusa Connect/Elegoo SDCP printer support, Vulkan/Filament renderer.
## Pass 3 candidates (2026-12-15, ideas only, not researched; user picks)
- Sculpted/scanned mesh -> slice-safe: self-intersection cleanup / voxel remesh before slicing (C1 repro is a sculpt).
- Android 15+ 16 KB page size: are our native .so 16 KB-aligned (Play requirement for new targets)?
- ARM slicing speed: ADPF hint sessions, big.LITTLE/TBB thread placement, thermal headroom API, NEON in Clipper2.
- Background slicing: Android 14+ foreground-service types, process death mid-slice, resume.
- Other printers: Moonraker/Klipper, PrusaLink/Prusa Connect, Elegoo SDCP, Creality K-series.
- Spoolman (self-hosted spool DB, REST) + OpenPrintTag NFC = filament inventory loop.
- Touch-CAD UX study: Nomad Sculpt, Shapr3D, Feather/uMake gestures + pen pressure; what to copy.
- Renderer: Filament / Vulkan vs our GL path; G-code preview LOD/instancing on mobile GPUs.
- Desktop-class Android: Android 16 desktop windowing, DeX, ChromeOS keyboard/mouse expectations.
- Competitor gap: other Android slicers, Bambu Handy, Prusa app feature parity.
- Distribution/licence: AGPL + bundled profiles on Play / F-Droid, reproducible builds.
- Native crash reporting with our CI symbols (Play vitals vs self-hosted Sentry-style).
- GL/screenshot testing on CI (emulator GPU, Firebase Test Lab).
- Printer camera: low-latency RTSP/MJPEG via MediaCodec; timelapse assembly on-device.
## Pass 3 results (2026-12-15, user "go" on picks 1-3)
- 16 KB pages: **PASS, verified on r607** (run 49516022096): all 4 arm64 .so have LOAD align 2**14, stored uncompressed,
  `zipalign -c -P 16 -v 4` = Verification successful. Nothing to do; re-check if a new native lib is added.
- Sculpt/scan mesh -> slice-safe (unverified leads): voxel rebuild (offset 0) = guaranteed watertight, loses fine detail;
  exact self-intersection removal (Attene, "As-exact-as-possible repair", arXiv 1605.07829; ImatiSTL C++, old) keeps
  geometry. MeshLib (C++, voxel fix) is non-commercial-licensed for free use: licence check before any use. Manifold
  needs manifold input (does not repair). Idea: on import, count self-intersections; if high (C1 sculpt), offer
  "Rebuild for printing" (voxel remesh at chosen resolution) before slicing. Ties to C1: fewer loops per layer = faster union.
  https://meshlib.io/?p=13978 , https://arxiv.org/pdf/1605.07829 , https://sourceforge.net/projects/imatistl/
- ARM slicing speed (unverified leads): Thermal API getThermalHeadroom(forecast s) 0..1 (API 30+); Performance Hint
  API (SDK 31, NDK APerformanceHint API 33, reportActualWorkDuration API 35) lets a session cover a thread group
  (setThreads for threads made later = TBB workers). Idea: one hint session over the TBB arena during slicing + scale
  TBB concurrency down when headroom > 0.8 to avoid throttle cliffs. Needs a benchmark first (slice time vs thread count
  on the phone). https://source.android.com/docs/core/perf/performance-hint-api ,
  https://developer.android.com/games/optimize/adpf/thermal
