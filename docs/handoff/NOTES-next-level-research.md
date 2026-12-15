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
- Not searched yet (next pass): Android XR / Jetpack XR (Quest/Galaxy XR), Gemini Nano / ML Kit GenAI on-device for
  MCP-style "describe -> model", ARCore depth / Gaussian-splat phone scanning -> mesh, Bambu firmware auth status,
  Moonraker/Prusa Connect/Elegoo SDCP printer support, Printables/Thingiverse APIs, Vulkan/Filament renderer.
