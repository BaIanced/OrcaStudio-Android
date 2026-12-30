#pragma once

#include <array>
#include <string>
#include <vector>

#include "libslic3r/GCode/ThumbnailData.hpp"

namespace Slic3r {
class Model;
class ModelObject;
class ModelVolume;
}

namespace orca {

// "#RRGGBB" (or "#RRGGBBAA") to linear 0..1 RGB; grey for anything unparsable.
std::array<float, 3> parse_color(const std::string &hex);

// 0-based filament of a volume: its own "extruder" setting, else its object's, else the first.
int filament_of(const Slic3r::ModelObject &obj, const Slic3r::ModelVolume &vol);

// Software-rendered isometric view of the model's printable parts on a transparent background,
// for G-code and 3MF thumbnails (there is no GL context while slicing on Android). Parts are tinted
// with the colour of their filament (`colors`, 0-based by filament). Pixel rows are bottom-up like
// the desktop's glReadPixels output that the thumbnail encoders expect.
Slic3r::ThumbnailData render_thumbnail(const Slic3r::Model &model, unsigned width, unsigned height,
                                       const std::vector<std::array<float, 3>> &colors);

// The plate seen straight from above, the whole bed (min to max, plate coordinates) fitted into the image: the desktop's
// top view of a sliced plate. With [colors] the parts are shaded in their filament's colour (Metadata/top_N.png); without,
// each instance is drawn in the plain colour of its id, r + g * 256 + b * 65536 (Metadata/pick_N.png), by which a printer's
// screen finds the object to skip.
Slic3r::ThumbnailData render_plate_from_above(const Slic3r::Model &model, const Slic3r::Vec2d &min, const Slic3r::Vec2d &max,
                                              unsigned width, unsigned height, const std::vector<std::array<float, 3>> *colors);

} // namespace orca
