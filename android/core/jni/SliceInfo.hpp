#pragma once

#include <memory>

#include "libslic3r/GCode/ThumbnailData.hpp"
#include "libslic3r/Model.hpp"
#include "libslic3r/PrintConfig.hpp"
#include "libslic3r/Format/bbs_3mf.hpp"

namespace orca {

// What a G-code file was sliced from and with, for its .gcode.3mf. Printers and Bambu Handy read it; to skip an object while
// printing they match its id in slice_info.config and the pick image with the labels in the G-code.
struct SliceInfo
{
    // Time, weight, filaments, printer, plate type and thumbnail (slice_info.config).
    Slic3r::PlateData plate;
    // The full config, the plate's own settings included.
    std::shared_ptr<const Slic3r::DynamicPrintConfig> config;
    // The sliced plate without its meshes. The G-code labels the objects with this model's ids; plate_model() makes new
    // ones at every call.
    std::shared_ptr<Slic3r::Model> model;
    // First layer boxes of the objects and the prime tower (plate_N.json).
    Slic3r::PlateBBoxData first_layer;
    // The plate from above, in filament colours and in id colours (top_N.png, pick_N.png).
    Slic3r::ThumbnailData top, pick;
};

} // namespace orca
