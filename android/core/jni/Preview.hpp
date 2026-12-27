#pragma once

#include <atomic>
#include <string>

#include <nlohmann/json.hpp>

namespace Slic3r {
struct GCodeProcessorResult;
}

namespace orca {

// Writes the toolpath preview of a processed G-code to `dir` (extrusions.bin, travels.bin,
// markers.bin; formats in OrcaEngine::slice) and returns the per-layer index, time per extrusion
// role, travel time and value ranges for the colour schemes. A huge slice spends seconds here, so when
// `interrupt` is given and gets set (OrcaEngine::cancel) it stops with "Slicing cancelled", like Print::process.
// Uses up `result.moves`, to free their memory on the way; the rest of `result` stays.
nlohmann::json write_preview(Slic3r::GCodeProcessorResult &result, const std::string &dir, const std::atomic<bool> *interrupt = nullptr);

} // namespace orca
