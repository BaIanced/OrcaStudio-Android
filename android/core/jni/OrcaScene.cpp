// Scene editing for OrcaEngine: plates, object transforms and tools, undo/redo.
//
// Plates are laid out like the desktop app's PartPlateList: a grid of `cols` columns
// (ceil(sqrt(count))), each plate the size of the printer bed, separated by a fifth of its size;
// plate 0 sits at the bed origin, further rows extend towards -Y. An instance belongs to the plate
// under the centre of its bounding box. Keeping this layout makes positions compatible with
// desktop 3MF projects.

#include "FindAgain.hpp"
#include "OrcaEngine.hpp"
#include "FilamentSlots.hpp"
#include "PaintFollow.hpp"
#include "Thumbnails.hpp"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <fstream>
#include <limits>
#include <map>
#include <optional>
#include <set>
#include <stdexcept>
#include <type_traits>

#include <unistd.h>

#include <boost/log/trivial.hpp>
#include <tbb/blocked_range.h>
#include <tbb/parallel_for.h>

#include "libslic3r/AABBMesh.hpp"
#include "libslic3r/AABBTreeIndirect.hpp"
#include "libslic3r/ClipperUtils.hpp"
#include "libslic3r/CustomGCode.hpp"
#include "libslic3r/FilamentMixer.hpp"
#include "libslic3r/GCode/WipeTower.hpp"
#include "libslic3r/GCode/WipeTowerEstimate.hpp"
#include "libslic3r/CutUtils.hpp"
#include "libslic3r/Flow.hpp"
#include "libslic3r/Geometry.hpp"
#include "libslic3r/Geometry/ConvexHull.hpp"
#include "libslic3r/MeshBoolean.hpp"
#include "libslic3r/Model.hpp"
#include "libslic3r/ModelArrange.hpp"
#include "libslic3r/Orient.hpp"
#include "libslic3r/PresetBundle.hpp"
#include "libslic3r/Print.hpp"
#include "libslic3r/PrintConfig.hpp"
#include "libslic3r/QuadricEdgeCollapse.hpp"
#include "libslic3r/Slicing.hpp"
#include "libslic3r/TriangleMesh.hpp"

namespace orca {

using namespace Slic3r;

namespace {

constexpr double PLATE_GAP        = 1. / 5.; // PartPlate.cpp LOGICAL_PART_PLATE_GAP
constexpr size_t MAX_PLATES       = 36;      // PartPlate.hpp MAX_PLATE_COUNT
constexpr double ARRANGE_DISTANCE = 6.;      // mm between arranged objects

int plate_columns(size_t count)
{
    // PartPlate.hpp compute_colum_count()
    const float value = std::sqrt(float(count));
    const float rounded = std::round(value);
    return value > rounded ? int(rounded) + 1 : int(rounded);
}

std::array<double, 2> origin_of(int plate, size_t count, const std::array<double, 4> &rect)
{
    const int cols = std::max(1, plate_columns(count));
    const double w = rect[2] - rect[0], d = rect[3] - rect[1];
    return {(plate % cols) * w * (1. + PLATE_GAP), -(plate / cols) * d * (1. + PLATE_GAP)};
}

int plate_at(const Vec3d &point, size_t count, const std::array<double, 4> &rect)
{
    for (size_t p = 0; p < count; ++p) {
        const auto o = origin_of(int(p), count, rect);
        if (point.x() >= o[0] + rect[0] && point.x() <= o[0] + rect[2] && point.y() >= o[1] + rect[1] &&
            point.y() <= o[1] + rect[3])
            return int(p);
    }
    return -1;
}

// Like plate_at() for a copy's centre, but on the bed's real shape: a copy wholly in the corner beside a round bed is on no
// plate. One that reaches onto the bed stays on its plate, wherever its centre is: it takes up room there, "Add plate" leaves
// it, and slicing it alone says that it does not fit. Tests the convex hull of the bed, as the slicer does (BuildVolume.cpp).
int plate_on_bed(const ModelObject &obj, size_t instance, size_t count, const std::array<double, 4> &rect,
                 const DynamicPrintConfig *printer)
{
    const Vec3d centre = obj.instance_bounding_box(instance).center();
    const int   plate  = plate_at(centre, count, rect);
    const auto *area   = printer ? printer->option<ConfigOptionPoints>("printable_area") : nullptr;
    if (plate < 0 || area == nullptr || area->values.size() < 3)
        return plate;
    const auto    o   = origin_of(plate, count, rect);
    const Polygon bed = Geometry::convex_hull(Polygon::new_scale(area->values).points);
    if (bed.contains(Point::new_scale(centre.x() - o[0], centre.y() - o[1])))
        return plate;
    Polygon outline = obj.convex_hull_2d(obj.instances[instance]->get_matrix());
    if (outline.points.size() < 3)
        return -1;
    outline.translate(scale_(-o[0]), scale_(-o[1]));
    return bed.overlaps(Polygons{outline}) ? plate : -1;
}

int volume_type_code(ModelVolumeType t)
{
    switch (t) {
    case ModelVolumeType::MODEL_PART: return 0;
    case ModelVolumeType::NEGATIVE_VOLUME: return 1;
    case ModelVolumeType::SUPPORT_BLOCKER: return 3;
    case ModelVolumeType::SUPPORT_ENFORCER: return 4;
    default: return 2; // parameter modifiers and seam modifiers
    }
}

ModelVolumeType volume_type_from_code(int code)
{
    switch (code) {
    case 0: return ModelVolumeType::MODEL_PART;
    case 1: return ModelVolumeType::NEGATIVE_VOLUME;
    case 2: return ModelVolumeType::PARAMETER_MODIFIER;
    case 3: return ModelVolumeType::SUPPORT_BLOCKER;
    case 4: return ModelVolumeType::SUPPORT_ENFORCER;
    default: throw std::runtime_error("Unsupported volume type");
    }
}

json config_json(const ModelConfig &config)
{
    json out = json::object();
    for (const std::string &key : config.keys())
        out[key] = config.get().opt_serialize(key);
    return out;
}

json vec_json(const Vec3d &v) { return {v.x(), v.y(), v.z()}; }

Vec3d vec_from(const json &j) { return Vec3d(j.at(0).get<double>(), j.at(1).get<double>(), j.at(2).get<double>()); }

} // namespace

// --- Helpers (m_mutex held) ------------------------------------------------------------------

void OrcaEngine::require_printer() const
{
    if (!m_bundle || m_printer.empty())
        throw std::runtime_error("Select a printer first");
}

ModelObject &OrcaEngine::object_at(int object)
{
    if (object < 0 || object >= int(m_model->objects.size()))
        throw std::runtime_error("Invalid object");
    return *m_model->objects[object];
}

OrcaEngine::Items OrcaEngine::checked_items(Items items) const
{
    if (items.empty())
        throw std::runtime_error("Nothing selected");
    for (const auto &[o, i] : items)
        if (o < 0 || o >= int(m_model->objects.size()) || i < 0 || i >= int(m_model->objects[o]->instances.size()))
            throw std::runtime_error("Invalid instance");
    std::sort(items.begin(), items.end());
    items.erase(std::unique(items.begin(), items.end()), items.end());
    return items;
}

void OrcaEngine::push_undo()
{
    m_undo.push_back({std::make_shared<Model>(*m_model), m_plates, m_layout_rect, m_removed_slots});
    trim_undo();
    m_stroke = {};
    m_step   = {m_undo.back().model, std::move(m_redo), m_room.changed};
    m_redo.clear();
    if (m_room.open)
        m_room.changed = true;
}

void OrcaEngine::restore_snapshot(const Snapshot &snapshot)
{
    m_model         = std::make_unique<Model>(*snapshot.model);
    m_plates        = snapshot.plates;
    m_layout_rect   = snapshot.layout_rect;
    m_removed_slots = snapshot.removed_slots;
    // Taken on a printer with another bed: onto this bed's plate grid, as select_printer() did with the scene. Without
    // a printer (presets being reloaded) the next select_printer() does it.
    if (!m_printer.empty() && bed_rect() != m_layout_rect)
        relayout(m_plates.size(), m_layout_rect);
}

// What a scene holds in memory: its meshes, shared by every snapshot that has them, and its paint, copied with each.
static void count_memory(const Model &model, roomundo::MemoryCount &held)
{
    const auto mesh = [&](const std::shared_ptr<const TriangleMesh> &m) {
        if (m)
            held.shared(m.get(), m->its.vertices.capacity() * sizeof(m->its.vertices[0]) + m->its.indices.capacity() * sizeof(m->its.indices[0]));
    };
    const auto paint = [&](const FacetsAnnotation &f) {
        const auto &d = f.get_data();
        held.own(d.triangles_to_split.capacity() * sizeof(d.triangles_to_split[0]) + d.bitstream.capacity() / 8);
    };
    for (const ModelObject *o : model.objects)
        for (const ModelVolume *v : o->volumes) {
            mesh(v->get_mesh_shared_ptr());
            mesh(v->get_convex_hull_shared_ptr());
            for (const FacetsAnnotation *f : {&v->supported_facets, &v->seam_facets, &v->mmu_segmentation_facets, &v->fuzzy_skin_facets,
                                              &v->painted_modifier_facets})
                paint(*f);
            for (size_t i = 0; i < TEXTURE_DISPLACEMENT_MAX_LAYERS; ++i)
                paint(v->texture_displacement_facet(int(i)));
            held.own(v->texture_uv.capacity() * sizeof(Vec2f));
        }
}

void OrcaEngine::trim_undo()
{
    // While the focus room is open its entry snapshot stays (RoomUndo.hpp).
    roomundo::trim(m_room, m_undo, m_undo_limit, m_calib_undo_depth);
    static const size_t memory = roomundo::memory_limit(uint64_t(std::max(0L, sysconf(_SC_PHYS_PAGES))) * uint64_t(std::max(0L, sysconf(_SC_PAGESIZE))));
    roomundo::trim_memory(m_room, m_undo, memory, m_calib_undo_depth, [this](roomundo::MemoryCount &held) { count_memory(*m_model, held); },
                          [](const Snapshot &s, roomundo::MemoryCount &held) { count_memory(*s.model, held); });
}

void OrcaEngine::forget_history(json &scene)
{
    roomundo::forget_history(m_room, m_undo, m_redo, m_calib_undo_depth);
    m_room_redo.clear();
    scene["can_undo"] = roomundo::can_undo(m_room, m_undo);
    scene["can_redo"] = !m_redo.empty();
}

json OrcaEngine::rollback_on_error(const std::function<json()> &edit)
{
    // Both, not only the top: the edit's snapshot may have pushed the oldest steps out (trim_undo), and the depths kept
    // below belong to this history. Snapshots are shared, the copy is cheap.
    auto undo = m_undo;
    auto redo = m_redo;
    auto calib = m_calib;
    auto calib_config = m_calib_config;
    auto calib_name = m_calib_name;
    const size_t calib_depth = m_calib_undo_depth;
    const roomundo::Room room = m_room;
    try {
        return edit();
    } catch (...) {
        // The edit's own snapshot is the scene from before it.
        if (!m_undo.empty() && (undo.empty() || m_undo.back().model != undo.back().model)) {
            restore_snapshot(m_undo.back());
            // Its volume went with the replaced model, and the undo top it is checked against is the same again.
            m_fill_preview.reset();
        }
        m_undo             = std::move(undo);
        m_redo             = std::move(redo);
        m_calib            = std::move(calib);
        m_calib_config     = std::move(calib_config);
        m_calib_name       = std::move(calib_name);
        m_calib_undo_depth = calib_depth;
        m_room             = room;
        throw;
    }
}

bool OrcaEngine::take_back(Step &step)
{
    const Step taken = std::move(step);
    step = {};
    if (!taken.model || m_undo.empty() || m_undo.back().model != taken.model)
        return false;
    restore_snapshot(m_undo.back());
    m_undo.pop_back();
    m_redo         = taken.redo;
    m_room.changed = taken.room_changed;
    // They hold the volumes and meshes of the model that went.
    m_fill_preview.reset();
    m_sculpt.reset();
    m_mesh_behind = true;
    return true;
}

void OrcaEngine::take_back_stroke()
{
    take_back(m_stroke);
    ++m_mesh_version;
    // The file may be a later one than the scene now (an extrude's first call): the smaller mesh may still fit.
    try {
        write_files(true, true);
    } catch (const std::exception &) {}
}

json OrcaEngine::stay_on_error(const std::shared_ptr<Model> &now, const std::function<json()> &change)
{
    const Snapshot       scene{now, m_plates, m_layout_rect, m_removed_slots};
    const auto           undo = m_undo, redo = m_redo, room_redo = m_room_redo;
    const roomundo::Room room         = m_room;
    const auto           calib        = m_calib;
    const auto           calib_config = m_calib_config;
    const auto           calib_name   = m_calib_name;
    const size_t         calib_depth  = m_calib_undo_depth;
    try {
        return change();
    } catch (...) {
        restore_snapshot(scene);
        m_undo             = undo;
        m_redo             = redo;
        m_room_redo        = room_redo;
        m_room             = room;
        m_calib            = calib;
        m_calib_config     = calib_config;
        m_calib_name       = calib_name;
        m_calib_undo_depth = calib_depth;
        m_fill_preview.reset(); // its volume went with the model
        m_mesh_behind      = true;
        throw;
    }
}

json OrcaEngine::set_undo_limit(size_t limit)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    // Snapshots share the meshes (ModelVolume keeps them in a shared_ptr), so a deep history is cheap. Sculpting and mesh
    // edits make a new mesh each: trim_undo() bounds that by the device's memory.
    m_undo_limit = std::max<size_t>(limit, 1);
    trim_undo();
    return scene_json();
}

std::array<double, 4> OrcaEngine::bed_rect() const
{
    BoundingBoxf bed;
    if (m_bundle && !m_printer.empty())
        for (const Vec2d &p : bed_config().option<ConfigOptionPoints>("printable_area")->values)
            bed.merge(p);
    if (!bed.defined)
        return {0., 0., 200., 200.};
    return {bed.min.x(), bed.min.y(), bed.max.x(), bed.max.y()};
}

std::array<double, 2> OrcaEngine::plate_origin(int plate) const { return origin_of(plate, m_plates.size(), bed_rect()); }

// Free space kept between the prime tower (with brim) and any object, mm.
static constexpr double TOWER_CLEARANCE = 3.;

std::optional<OrcaEngine::TowerBox> OrcaEngine::tower_box(const DynamicPrintConfig &config, int plate) const
{
    if (!config.has("enable_prime_tower") || !config.opt_bool("enable_prime_tower") || !config.has("prime_tower_width"))
        return std::nullopt;
    std::set<int> used;
    const auto *colours = config.option<ConfigOptionStrings>("filament_colour");
    const int   count   = colours ? int(colours->values.size()) : 1;
    // A number, choice or switch of any of the configs, -1 where it is not set.
    const auto number = [](const auto &from, const char *key) {
        const ConfigOption *option = nullptr;
        if constexpr (std::is_base_of_v<ModelConfig, std::decay_t<decltype(from)>>)
            option = from.get().option(key);
        else
            option = from.option(key);
        if (option == nullptr)
            return -1;
        return option->type() == coBool ? int(option->getBool()) : option->getInt();
    };
    const auto painted = [](const ModelVolume &volume) {
        std::vector<int> filaments;
        for (size_t e : volume.get_extruders_from_multi_material_painting())
            filaments.push_back(int(e) + 1);
        return filaments;
    };
    double height = 0.;
    const std::array<double, 2> origin = plate_origin(plate);
    std::vector<BoundingBoxf3> footprints; // plate-local, to keep the tower clear of the objects
    int copies = 0;                        // the ones that print
    for (const ModelObject *obj : m_model->objects) {
        bool here = false;
        for (size_t i = 0; i < obj->instances.size(); ++i) {
            if (plate_of(*obj, i) != plate)
                continue;
            here = true;
            const BoundingBoxf3 ibb = obj->instance_bounding_box(i);
            footprints.push_back(ibb);
            copies += obj->printable && obj->instances[i]->printable ? 1 : 0;
            height = std::max(height, ibb.max.z());
        }
        // Every filament counts, painted ones, supports and single features too: a rib tower grows in both axes with the count, so
        // too few placed it too close to the edge ("partially outside", user 2026-10-19).
        if (here)
            filamentslots::add_used(used, *obj, config, count, int(btNoBrim), number, painted);
    }
    // A colour change at a height brings its filament along.
    if (const auto gcodes = m_model->plates_custom_gcodes.find(plate); gcodes != m_model->plates_custom_gcodes.end())
        for (const CustomGCode::Item &item : gcodes->second.gcodes)
            if (item.type == CustomGCode::ToolChange && item.extruder > 0 && item.extruder <= count)
                used.insert(item.extruder);
    // Clumping detection prints a tower without a filament change too: on a printer with a probe area, or with more than one
    // filament slot, used or not, outside spiral vase (Print::has_wipe_tower(), ToolOrdering).
    const auto *wrapping_on   = config.option<ConfigOptionBool>("enable_wrapping_detection");
    const auto *wrapping_area = config.option<ConfigOptionPoints>("wrapping_exclude_area");
    const auto *slots         = config.option<ConfigOptionFloats>("filament_diameter");
    const auto *spiral        = config.option<ConfigOptionBool>("spiral_mode");
    const bool  clumping      = wrapping_on && wrapping_on->value &&
        ((wrapping_area && wrapping_area->values.size() > 2) || (slots && slots->values.size() > 1 && !(spiral && spiral->value)));
    // So does a smooth timelapse, which parks at the tower on every layer (Print::enable_timelapse_print(), ToolOrdering).
    const auto *timelapse     = config.option<ConfigOptionEnum<TimelapseType>>("timelapse_type");
    const bool  smooth        = timelapse && timelapse->value == TimelapseType::tlSmooth;
    // And a mixed filament, which changes between its own two.
    const auto *is_mixed      = config.option<ConfigOptionBools>("filament_is_mixed");
    const bool  mixed         = is_mixed && has_any_mixed_filament(is_mixed->values);
    if (used.size() < (clumping || smooth || mixed ? 1u : 2u) || height <= 0.)
        return std::nullopt;
    // Printing by object, a plate with several copies gets no tower for filament changes (normalize_fdm_2()).
    const auto *sequence      = config.option<ConfigOptionEnum<PrintSequence>>("print_sequence");
    if (sequence && sequence->value == PrintSequence::ByObject && copies > 1 && !smooth && !(wrapping_on && wrapping_on->value))
        return std::nullopt;
    std::vector<unsigned int> ids;
    for (int e : used)
        ids.push_back(unsigned(e - 1));
    const double layer_height = config.has("layer_height") ? config.opt_float("layer_height") : 0.2;
    const WipeTowerFootprint fp = estimate_wipe_tower_footprint(config, resolve_wipe_tower_type(config), ids, layer_height, height);
    if (fp.depth <= 0.)
        return std::nullopt;
    // The brim and a cone base stick out of the body box; the real footprint must lie on the bed (PartPlate.cpp
    // estimate_wipe_tower_polygon). Without the depth a tower near the far edge failed with "partially outside".
    const Polygon first_layer = estimate_wipe_tower_first_layer_outline(config, resolve_wipe_tower_type(config), fp.width, fp.depth, height);
    const BoundingBox outline = get_extents(first_layer);
    const double bulge = std::max({0., unscaled(outline.max.x()) - fp.width, unscaled(outline.max.y()) - fp.depth, -unscaled(outline.min.x()), -unscaled(outline.min.y())});
    const double margin = WIPE_TOWER_MARGIN + fp.brim_width + bulge;
    std::shared_ptr<const Polygon> brim;
    if (fp.brim_width > 0.)
        if (const Polygons grown = offset(first_layer, float(scale_(fp.brim_width))); !grown.empty())
            brim = std::make_shared<const Polygon>(grown.front());
    const PlateInfo &pi = m_plates[plate];
    auto at = [plate](const char *key, const DynamicPrintConfig &c) {
        const auto *o = c.option<ConfigOptionFloats>(key);
        return o && !o->values.empty() ? o->values[std::min<size_t>(plate, o->values.size() - 1)] : 0.;
    };
    // Multi-nozzle printers (X2D, H2D): the tower must lie where every nozzle reaches (upstream
    // Print::get_extruder_shared_printable_polygon, checked in validate_wipe_tower / _make_wipe_tower).
    // The full bed let the default spot land left of the X2D's right-nozzle edge (x 20.5): "partially outside".
    std::array<double, 4> bed = bed_rect();
    Polygons outline_polys; // the same area as its real outline, for round and polygon beds
    if (const auto *shape = config.option<ConfigOptionPoints>("printable_area"); shape && shape->values.size() >= 3)
        outline_polys = {Polygon::new_scale(shape->values)};
    if (const auto *noz = config.option<ConfigOptionFloats>("nozzle_diameter"); noz && noz->values.size() >= 2)
        if (const auto *areas = config.option<ConfigOptionPointsGroups>("extruder_printable_area"))
            for (const Vec2ds &area : areas->values) {
                if (area.size() < 3)
                    continue;
                BoundingBoxf ab;
                for (const Vec2d &p : area)
                    ab.merge(p);
                bed = {std::max(bed[0], ab.min.x()), std::max(bed[1], ab.min.y()), std::min(bed[2], ab.max.x()), std::min(bed[3], ab.max.y())};
                outline_polys = intersection(outline_polys, Polygons{Polygon::new_scale(area)});
            }
    // A rectangle is covered by the clamp to `bed`; any other outline lacks corners which that box still allows.
    double outline_area = 0.;
    for (const Polygon &p : outline_polys)
        outline_area += std::abs(p.area());
    const BoundingBox outline_box = get_extents(outline_polys);
    const bool shaped = !outline_polys.empty() && outline_area < double(outline_box.size().x()) * double(outline_box.size().y()) * (1. - EPSILON);
    // `grow` as in WipeTower::move_box_inside_polygon, with twice its tolerance so that its result always passes.
    auto on_bed = [&](double x, double y) {
        if (!shaped)
            return true;
        const coord_t grow = scaled<coord_t>(margin) - coord_t(2 * SCALED_EPSILON);
        const BoundingBox body = BoundingBox(Point::new_scale(x, y), Point::new_scale(x + fp.width, y + fp.depth)).inflated(grow);
        // Cheap test first: a box with a corner off the bed never fits, and only this runs for most spots when nothing
        // fits. The corners are pulled in a little, so that rounding never rejects a spot which the exact test accepts.
        const BoundingBox inner = body.inflated(-2 * SCALED_EPSILON);
        for (const Point &corner : {inner.min, Point(inner.max.x(), inner.min.y()), inner.max, Point(inner.min.x(), inner.max.y())})
            if (!contains(outline_polys, corner))
                return false;
        return diff(Polygons{body.polygon()}, outline_polys).empty();
    };
    auto fit = [&](double v, double lo, double hi, double size) {
        const double min = lo + margin;
        return std::clamp(v, min, std::max(min, hi - size - margin));
    };
    double x0 = fit(pi.has_wipe_tower_pos ? pi.wipe_tower_x : at("wipe_tower_x", config), bed[0], bed[2], fp.width);
    double y0 = fit(pi.has_wipe_tower_pos ? pi.wipe_tower_y : at("wipe_tower_y", config), bed[1], bed[3], fp.depth);
    if (shaped) {
        // Like PartPlateList::set_default_wipe_tower_pos_for_plate: pull the tower from a missing corner onto the bed.
        const BoundingBox body(Point::new_scale(x0, y0), Point::new_scale(x0 + fp.width, y0 + fp.depth));
        const Vec2f move = WipeTower::move_box_inside_polygon(body, outline_polys, scaled<coord_t>(margin));
        x0 += move.x();
        y0 += move.y();
    }
    // The tower never overlaps an object (user 2026-10-15): the box plus brim, cone and a clearance must stay off every
    // object's footprint. A position that clashes slides to the nearest free spot; with none, `clash` blocks slicing.
    const double pad = fp.brim_width + bulge + TOWER_CLEARANCE;
    auto clashes = [&](double x, double y) {
        for (const BoundingBoxf3 &b : footprints)
            if (x - pad < b.max.x() - origin[0] && x + fp.width + pad > b.min.x() - origin[0] &&
                y - pad < b.max.y() - origin[1] && y + fp.depth + pad > b.min.y() - origin[1])
                return true;
        return false;
    };
    // The printer's exclusion zones, as Print::validate() and _make_wipe_tower() test them. The desktop's default place
    // stays 15 mm inside the bed (WIPE_TOWER_AUTO_MARGIN), clear of the zones along its edge; ours is PrintConfig's
    // 15/220, which lies in the Qidi Q1 Pro's rear zone. A tower placed by hand is not moved for a zone, as on the
    // desktop: validation reports it. Only when it has to move off an object does it look for a spot clear of both.
    Polygons excluded_polys;
    for (const BedExcludeRegion &region : get_bed_excluded_regions(config))
        if (!region.has_z_range || (region.z_min <= EPSILON && region.z_max > EPSILON))
            excluded_polys.push_back(region.polygon);
    // With clumping detection on, Print::validate() also rejects a tower on the printer's wrapping_exclude_area
    // (Print.cpp:1844, "too close to the clumping detection area").
    if (clumping && wrapping_area && wrapping_area->values.size() > 2) {
        Polygon wrapping = Polygon::new_scale(wrapping_area->values);
        wrapping.make_counter_clockwise();
        excluded_polys.push_back(std::move(wrapping));
    }
    auto excluded = [&](double x, double y) {
        if (excluded_polys.empty())
            return false;
        const BoundingBox body = BoundingBox(Point::new_scale(x, y), Point::new_scale(x + fp.width, y + fp.depth)).inflated(scaled<coord_t>(margin));
        return !intersection(excluded_polys, Polygons{body.polygon()}).empty();
    };
    const bool clash0 = clashes(x0, y0);
    if (!clash0 && on_bed(x0, y0) && (pi.has_wipe_tower_pos || !excluded(x0, y0)))
        return TowerBox{x0, y0, fp.width, fp.depth, height, brim};
    const double lo_x = bed[0] + margin, hi_x = std::max(lo_x, bed[2] - fp.width - margin);
    const double lo_y = bed[1] + margin, hi_y = std::max(lo_y, bed[3] - fp.depth - margin);
    double best = 1e30, bx = x0, by = y0;
    auto search = [&](bool avoid_excluded) {
        for (double y = lo_y; y <= hi_y + 1e-6; y += 2.)
            for (double x = lo_x; x <= hi_x + 1e-6; x += 2.) {
                const double d = (x - x0) * (x - x0) + (y - y0) * (y - y0);
                if (d < best && !clashes(x, y) && on_bed(x, y) && !(avoid_excluded && excluded(x, y))) {
                    best = d;
                    bx = x;
                    by = y;
                }
            }
    };
    search(true);
    // No spot clear of the zones: one clear of the objects, and validation reports the zone.
    if (best >= 1e30 && !excluded_polys.empty() && (clash0 || !on_bed(x0, y0)))
        search(false);
    TowerBox box{bx, by, fp.width, fp.depth, height, brim};
    // A tower too large for the bed shape but clear of the objects is not a clash: validation reports it as outside.
    box.clash = clash0 && best >= 1e30;
    return box;
}

int OrcaEngine::plate_of(const ModelObject &obj, size_t instance) const
{
    return plate_on_bed(obj, instance, m_plates.size(), bed_rect(),
                        m_bundle && !m_printer.empty() ? &bed_config() : nullptr);
}

void OrcaEngine::relayout(size_t old_count, const std::array<double, 4> &old_rect, const std::function<int(int)> &remap)
{
    const std::array<double, 4> rect = bed_rect();
    for (ModelObject *obj : m_model->objects)
        for (size_t i = 0; i < obj->instances.size(); ++i) {
            int old_plate = plate_at(obj->instance_bounding_box(i).center(), old_count, old_rect);
            // With one plate, an object beside it moves along too: one that a smaller bed left outside is back in its place
            // when the larger bed returns.
            if (old_plate < 0 && old_count == 1 && !remap && rect != old_rect)
                old_plate = 0;
            if (old_plate < 0)
                continue;
            const int new_plate = remap ? remap(old_plate) : old_plate;
            if (new_plate < 0)
                continue;
            const auto from = origin_of(old_plate, old_count, old_rect);
            const auto to   = origin_of(new_plate, m_plates.size(), rect);
            // Keep the position relative to the bed centre, so objects stay on a resized bed.
            const Vec3d shift(to[0] + (rect[0] + rect[2]) / 2 - from[0] - (old_rect[0] + old_rect[2]) / 2,
                              to[1] + (rect[1] + rect[3]) / 2 - from[1] - (old_rect[1] + old_rect[3]) / 2, 0.);
            ModelInstance *inst = obj->instances[i];
            inst->set_offset(inst->get_offset() + shift);
        }
    // A prime tower placed by hand moves along. Its place is in bed coordinates, so the plate's origin plays no part.
    // tower_box() keeps it on the bed; the other plates' towers stay at the default place.
    for (PlateInfo &plate : m_plates)
        if (plate.has_wipe_tower_pos) {
            plate.wipe_tower_x += (rect[0] + rect[2] - old_rect[0] - old_rect[2]) / 2;
            plate.wipe_tower_y += (rect[1] + rect[3] - old_rect[1] - old_rect[3]) / 2;
        }
    for (ModelObject *obj : m_model->objects)
        obj->invalidate_bounding_box();
    m_layout_rect = rect;
}

void OrcaEngine::drop_to_bed(ModelObject &obj)
{
    // Volumes made by cutting/splitting come without convex hull, but ensure_on_bed() and the
    // arrange polygons are computed from it.
    for (ModelVolume *vol : obj.volumes) {
        // A mesh of a single triangle has none at all: get_convex_hull() would follow a null pointer.
        if (vol->get_convex_hull_shared_ptr() == nullptr || vol->get_convex_hull().empty())
            vol->calculate_convex_hull();
        vol->invalidate_convex_hull_2d();
    }
    obj.invalidate_bounding_box();
    obj.ensure_on_bed();
    // ensure_on_bed() moves every copy by the first one's height; copies scaled or turned on their own need their own.
    if (obj.auto_drop && obj.instances.size() > 1) {
        for (size_t i = 1; i < obj.instances.size(); ++i)
            if (const double z = obj.get_instance_min_z(i); std::abs(z) > EPSILON)
                obj.instances[i]->set_offset(Z, obj.instances[i]->get_offset(Z) - z);
        obj.invalidate_bounding_box();
    }
}

// Print::object_skirt_offset() without a Print or an object's outline, as init_arrange_params() calls it (Print.cpp:6372):
// the room each object's own skirt needs besides what by-object printing keeps anyway.
// [all_short]: Print::is_all_objects_are_short() for the plate. 0 without such a skirt.
static float object_skirt_offset(const DynamicPrintConfig &cfg, bool all_short)
{
    PrintConfig pc;
    pc.apply(cfg, true);
    // No first layer height: skirt_flow() throws, and slicing reports it.
    if (pc.skirt_loops.value == 0 || pc.skirt_type.value != stPerObject || pc.initial_layer_print_height.value <= 0)
        return 0.f;
    const double max_nozzle = *std::max_element(pc.nozzle_diameter.values.begin(), pc.nozzle_diameter.values.end());
    const double max_layer  = *std::max_element(pc.max_layer_height.values.begin(), pc.max_layer_height.values.end());
    // Print::skirt_flow(), with the widest nozzle for a width in percent.
    ConfigOptionFloatOrPercent width = pc.initial_layer_line_width;
    if (width.value <= 0)
        if (const auto *line = cfg.option<ConfigOptionFloatOrPercent>("line_width"))
            width = *line;
    const Flow   flow  = Flow::new_from_config_width(frPerimeter, width, float(max_nozzle), float(pc.initial_layer_print_height.value));
    const double reach = pc.skirt_distance.value + flow.width() + (pc.skirt_loops.value - 1) * flow.spacing();
    // Short objects can't be hit, so only the skirts of two neighbours must not overlap.
    if (all_short)
        return float(reach * 2);
    // A skirt taller than the nozzle keeps the whole toolhead away.
    if (pc.draft_shield.value == dsEnabled || pc.skirt_height.value * max_layer > pc.nozzle_height.value)
        return float(pc.skirt_distance.value + pc.initial_layer_line_width.get_abs_value(max_nozzle) * 0.75);
    // Half the skirt keeps the skirts apart, the rest keeps the toolhead off them.
    return float(std::max(reach / 2, reach - pc.extruder_clearance_radius.value / 2));
}

void OrcaEngine::arrange_plate(int plate, const std::vector<std::pair<ModelObject *, size_t>> *movable)
{
    const std::array<double, 4> rect = bed_rect();
    const auto origin = plate_origin(plate);
    const BoundingBox bed(scaled(Vec2d(rect[0] + origin[0], rect[1] + origin[1])),
                          scaled(Vec2d(rect[2] + origin[0], rect[3] + origin[1])));

    // Spacing, clearance for sequential printing and brims come from the print settings, like in
    // the desktop's ArrangeJob. Without a selection (no printer yet) plain spacing is used.
    DynamicPrintConfig cfg;
    bool               have_cfg = true;
    try {
        cfg = selection_config();
    } catch (const std::exception &) {
        have_cfg = false;
    }

    ArrangePolygons                items, fixed;
    std::vector<ModelInstance *>   item_instances;
    auto is_movable = [&](ModelObject *obj, size_t i) {
        if (!movable)
            return true;
        for (const auto &[o, idx] : *movable)
            if (o == obj && idx == i)
                return true;
        return false;
    };
    // By object the slicer checks heights with the raft included (PrintObject::print_z_max), so the nester needs them too.
    // The mesh height passed on does not matter: only the raft's part of the result is used.
    const bool by_object = have_cfg && cfg.opt_enum<PrintSequence>("print_sequence") == PrintSequence::ByObject;
    auto raft_height = [&cfg, by_object](ModelObject &obj) {
        const auto *layers = by_object ? obj.get_config_value<ConfigOptionInt>(cfg, "raft_layers") : nullptr;
        return layers && layers->value > 0 ? PrintObject::slicing_parameters(cfg, obj, 1.f, Vec3d::Ones()).object_print_z_min : 0.;
    };
    for (ModelObject *obj : m_model->objects) {
        const double raft = raft_height(*obj);
        for (size_t i = 0; i < obj->instances.size(); ++i) {
            const bool mov = is_movable(obj, i);
            if (!mov && plate_of(*obj, i) != plate)
                continue;
            if (movable == nullptr && plate_of(*obj, i) != plate)
                continue;
            ArrangePolygon ap;
            obj->instances[i]->get_arrange_polygon(&ap, have_cfg ? cfg : DynamicPrintConfig());
            // Degenerate outlines (empty or flat meshes) crash the nester; such objects stay put.
            if (ap.poly.contour.size() < 3 || std::abs(ap.poly.contour.area()) <= 0.)
                continue;
            // Like ArrangeJob: the nester skips items still marked UNARRANGED (== BIN_ID_UNFIT).
            ap.bed_idx = 0;
            ap.height  = obj->instance_bounding_box(i).size().z() + raft;
            if (ap.extrude_ids.empty())
                ap.extrude_ids.push_back(1);
            if (mov) {
                items.push_back(std::move(ap));
                item_instances.push_back(obj->instances[i]);
            } else {
                ap.bed_idx = 0;
                fixed.push_back(std::move(ap));
            }
        }
    }
    if (items.empty())
        return;

    // The printer's bed_exclude_area is a no-go zone (upstream PartPlateList::preprocess_exclude_areas,
    // PartPlate.cpp:7835: virtual fixed obstacles). Without it objects landed on the P1P's excluded corner.
    // Profiles list several zones in groups of four points, one box each (PartPlate::calc_bounding_boxes);
    // one box around all points covered the whole bed of the Kobra 3 Max and Qidi X-Plus 4 / X-Max 4.
    const size_t real_fixed = fixed.size();
    if (have_cfg)
        if (const auto *ex = cfg.option<ConfigOptionPoints>("bed_exclude_area"); ex && is_valid_bed_exclude_area(ex->values)) {
            const Pointfs &pts      = ex->values;
            const double   bed_area = (rect[2] - rect[0]) * (rect[3] - rect[1]);
            // Points left over after the last full group are skipped, except a lone triangle.
            for (size_t first = 0; first == 0 || first + 4 <= pts.size(); first += 4) {
                BoundingBoxf eb;
                for (size_t k = first; k < std::min(first + 4, pts.size()); ++k)
                    eb.merge(pts[k]);
                // Zero area: filler points between zones. Over half the bed: a ring along the edge (Kobra 3).
                const double area = (eb.max.x() - eb.min.x()) * (eb.max.y() - eb.min.y());
                if (area <= 0. || area > 0.5 * bed_area)
                    continue;
                ArrangePolygon ap;
                ap.poly.contour = Polygon({{scaled(eb.min.x() + origin[0]), scaled(eb.min.y() + origin[1])},
                                           {scaled(eb.max.x() + origin[0]), scaled(eb.min.y() + origin[1])},
                                           {scaled(eb.max.x() + origin[0]), scaled(eb.max.y() + origin[1])},
                                           {scaled(eb.min.x() + origin[0]), scaled(eb.max.y() + origin[1])}});
                ap.translation    = Vec2crd(0, 0);
                ap.rotation       = 0.f;
                ap.is_virt_object = true;
                ap.bed_idx        = 0;
                ap.height         = 1;
                ap.name           = "ExcludedRegion";
                fixed.push_back(std::move(ap));
            }
        }
    // With clumping detection on (a print setting, off in every bundled process) the printer's wrapping_exclude_area is
    // a no-go zone too, as its own polygon (upstream PartPlateList::preprocess_exclude_areas, PartPlate.cpp:7780, called
    // by ArrangeJob and FillBedJob with enable_wrapping_detection). Print::validate() reports a part on it.
    if (have_cfg)
        if (const auto *on = cfg.option<ConfigOptionBool>("enable_wrapping_detection"); on && on->value)
            if (const auto *wr = cfg.option<ConfigOptionPoints>("wrapping_exclude_area"); wr && wr->values.size() > 2) {
                ArrangePolygon ap;
                for (const Vec2d &p : wr->values)
                    ap.poly.contour.append(Point(scaled(p.x() + origin[0]), scaled(p.y() + origin[1])));
                ap.translation    = Vec2crd(0, 0);
                ap.rotation       = 0.f;
                ap.is_virt_object = true;
                ap.bed_idx        = 0;
                ap.height         = 1;
                ap.name           = "WrappingRegion";
                fixed.push_back(std::move(ap));
            }

    ArrangeParams params;
    params.min_obj_distance = scaled(ARRANGE_DISTANCE);
    // A phone-sized scene nests quickly on one thread, and exceptions from TBB workers are fragile.
    params.parallel = false;
    // libnest2d's final centring shifts the new items by the whole pile's centre, fixed objects
    // included (nfpplacer.hpp finalAlign), which pushed imports and copies off a filled plate.
    // The placer's own spots already avoid the fixed objects, like FillBedJob's.
    params.do_final_align = real_fixed == 0;
    Points bedpts; // the real bed outline on this plate; empty: use the rectangle
    if (have_cfg) {
        params.is_seq_print            = by_object;
        params.clearance_radius        = cfg.opt_float("extruder_clearance_radius");
        params.clearance_height_to_rod = cfg.opt_float("extruder_clearance_height_to_rod");
        params.clearance_height_to_lid = cfg.opt_float("extruder_clearance_height_to_lid");
        params.printable_height        = cfg.opt_float("printable_height");
        params.nozzle_height           = cfg.opt_float("nozzle_height");
        if (params.is_seq_print) {
            params.bed_shrink_x = params.bed_shrink_y = BED_SHRINK_SEQ_PRINT;
            // Room for the skirts around the objects, as the slicer's "too close" check wants it (init_arrange_params()).
            auto is_short = [&params](const ArrangePolygon &ap) { return ap.is_virt_object || ap.height < params.nozzle_height; };
            const bool fixed_short = std::all_of(fixed.begin(), fixed.end(), is_short);
            const bool all_short   = fixed_short && std::all_of(items.begin(), items.end(), is_short);
            params.object_skirt_offset = object_skirt_offset(cfg, all_short);
            params.clearance_radius += 2 * params.object_skirt_offset;
            // update_selected_items_inflation() only looks at the new items: short ones next to a tall object that
            // stays put need the full clearance too.
            if (!fixed_short)
                params.min_obj_distance = std::max(params.min_obj_distance, coord_t(scaled(params.clearance_radius + 0.001)));
        }
        // Room for the skirt; must run before the inflation updates.
        arrangement::update_arrange_params(params, &cfg, items);
        // The spacing only takes effect through the polygons' inflation.
        arrangement::update_selected_items_inflation(items, &cfg, params);
        arrangement::update_unselected_items_inflation(fixed, &cfg, params);
        // Shrink first (it moves points towards the unshifted bed's centre), then move to this plate.
        bedpts = arrangement::get_shrink_bedpts(&cfg, params);
        const Point shift(scaled(origin[0]), scaled(origin[1]));
        for (Point &p : bedpts)
            p += shift;
    } else {
        for (ArrangePolygon &ap : items)
            ap.inflation = params.min_obj_distance / 2;
        for (ArrangePolygon &ap : fixed)
            ap.inflation = params.min_obj_distance / 2;
    }
    if (bedpts.size() >= 3)
        arrangement::arrange(items, fixed, bedpts, params);
    else
        arrangement::arrange(items, fixed, bed, params);

    // Whatever does not fit goes onto a new plate, like the desktop app does.
    std::vector<std::pair<ModelObject *, size_t>> overflow;
    for (size_t k = 0; k < items.size(); ++k) {
        ModelInstance *inst = item_instances[k];
        if (items[k].bed_idx == 0) {
            inst->apply_arrange_result(items[k].translation.cast<double>(), items[k].rotation);
        } else {
            ModelObject *obj = inst->get_object();
            for (size_t i = 0; i < obj->instances.size(); ++i)
                if (obj->instances[i] == inst)
                    overflow.emplace_back(obj, i);
        }
    }
    for (ModelObject *obj : m_model->objects)
        obj->invalidate_bounding_box();

    // Items that do not even fit an empty plate stay where they are instead of spawning plates.
    const bool hopeless = real_fixed == 0 && overflow.size() == items.size();
    if (!overflow.empty() && !hopeless && m_plates.size() < MAX_PLATES) {
        const size_t old_count = m_plates.size();
        m_plates.push_back({});
        relayout(old_count, m_layout_rect);
        const int target = int(m_plates.size()) - 1;
        const auto o = plate_origin(target);
        for (const auto &[obj, i] : overflow) {
            // Park them in the new plate's centre; the arrange call below spreads them out.
            const Vec3d c = obj->instance_bounding_box(i).center();
            ModelInstance *inst = obj->instances[i];
            inst->set_offset(inst->get_offset() +
                             Vec3d(o[0] + (rect[0] + rect[2]) / 2 - c.x(), o[1] + (rect[1] + rect[3]) / 2 - c.y(), 0.));
            obj->invalidate_bounding_box();
        }
        arrange_plate(target, &overflow);
    }
}

// The object's parts in its own frame (the design pose before it is set on the bed).
static BoundingBoxf3 design_box(const ModelObject &obj)
{
    BoundingBoxf3 box;
    for (const ModelVolume *vol : obj.volumes)
        if (vol->is_model_part())
            box.merge(vol->mesh().transformed_bounding_box(vol->get_matrix()));
    return box;
}

// The copy's matrix as drawn and picked: [design] = OrcaEngine::design_offset() (the Build workspace's object).
static Transform3d shown_matrix(const ModelInstance &inst, const std::optional<std::array<double, 3>> &design)
{
    return design ? Transform3d(Eigen::Translation3d((*design)[0], (*design)[1], (*design)[2])) : inst.get_matrix();
}

// A part minus the negative volumes that overlap it, in the object's frame. The holes are only subtracted when slicing, so the
// whole part hid what shows through them (user: the truck's windows). Holds the meshes it was made from so their addresses
// can't be reused while it is cached.
struct CutPreview {
    std::shared_ptr<const TriangleMesh> part;
    Transform3d part_matrix;
    std::vector<std::pair<std::shared_ptr<const TriangleMesh>, Transform3d>> holes;
    std::shared_ptr<const TriangleMesh> result; // null: nothing changed or the cut failed, draw the part whole
};

static std::shared_ptr<CutPreview> make_cut_preview(const ModelObject &obj, const ModelVolume &part)
{
    auto cut = std::make_shared<CutPreview>();
    cut->part = part.get_mesh_shared_ptr();
    cut->part_matrix = part.get_matrix();
    const BoundingBoxf3 box = part.mesh().transformed_bounding_box(cut->part_matrix);
    for (const ModelVolume *v : obj.volumes)
        if (v->is_negative_volume() && box.intersects(v->mesh().transformed_bounding_box(v->get_matrix())))
            cut->holes.emplace_back(v->get_mesh_shared_ptr(), v->get_matrix());
    return cut;
}

static bool same_cut(const CutPreview &a, const CutPreview &b)
{
    if (a.part != b.part || a.part_matrix.matrix() != b.part_matrix.matrix() || a.holes.size() != b.holes.size())
        return false;
    for (size_t i = 0; i < a.holes.size(); ++i)
        if (a.holes[i].first != b.holes[i].first || a.holes[i].second.matrix() != b.holes[i].second.matrix())
            return false;
    return true;
}

static void run_cut(CutPreview &cut)
{
    TriangleMesh mesh = *cut.part;
    mesh.transform(cut.part_matrix, true);
    try {
        for (const auto &[hole, matrix] : cut.holes) {
            TriangleMesh tool = *hole;
            tool.transform(matrix, true);
            // 0.02 mm bigger on every side: a hole flush with the wall's face (the truck's windows) left that face whole,
            // since the boolean keeps coplanar faces; slicing cuts it in 2D and opens it.
            const BoundingBoxf3 tb = tool.bounding_box();
            const Vec3d size = tb.size(), c = tb.center();
            Vec3d grow;
            for (int k = 0; k < 3; ++k)
                grow[k] = size[k] > 0. ? (size[k] + 0.04) / size[k] : 1.;
            tool.transform(Transform3d(Eigen::Translation3d(c) * Eigen::Scaling(grow) * Eigen::Translation3d(-c)), true);
            // CGAL first: mcut cuts each connected surface as its own solid, so a hollow part's inner wall (facing in)
            // came back sealed with the hole's outer face. mcut only when CGAL refuses the meshes.
            try {
                MeshBoolean::cgal::minus(mesh, tool);
            } catch (const std::exception &) {
                std::vector<TriangleMesh> out;
                MeshBoolean::mcut::make_boolean(mesh, tool, out, "A_NOT_B");
                if (out.empty())
                    return; // mcut gave up too: draw the part whole
                mesh = std::move(out.front());
            }
            if (mesh.empty())
                return; // a hole that swallows the part: draw it whole
        }
    } catch (const std::exception &e) {
        BOOST_LOG_TRIVIAL(warning) << "cut preview failed: " << e.what();
        return;
    }
    cut.result = std::make_shared<const TriangleMesh>(std::move(mesh));
}

void OrcaEngine::write_files(bool mesh, bool paint)
{
    // These describe the mesh file.
    const auto        first = m_mesh_first;
    const auto        boxes = m_tower_boxes;
    const std::string tmp   = m_mesh_path + ".tmp";
    try {
        // The mesh goes in place last: a paint file that can't be written leaves both as they were.
        if (mesh)
            write_mesh();
        if (paint)
            write_paint_mesh();
        if (!mesh)
            return;
        if (std::rename(tmp.c_str(), m_mesh_path.c_str()) != 0)
            throw std::runtime_error("Cannot write " + m_mesh_path);
    } catch (...) {
        std::remove(tmp.c_str());
        m_mesh_first  = first;
        m_tower_boxes = boxes;
        throw;
    }
    ++m_mesh_version;
    m_mesh_behind = false;
    m_bed_behind  = false;
}

void OrcaEngine::show_edit(bool mesh, Step &step)
{
    try {
        write_files(mesh, true);
    } catch (...) {
        // The app keeps the scene it has, so the model must not be ahead of it.
        take_back(step);
        throw;
    }
    step = {};
}

void OrcaEngine::write_mesh()
{
    // Written next to the target and renamed over it, so the app never reads a half-written file.
    const std::string tmp = m_mesh_path + ".tmp";
    std::ofstream f(tmp, std::ios::binary | std::ios::trunc);
    if (!f)
        throw std::runtime_error("Cannot write " + m_mesh_path);
    // In blocks filled by all cores: a full plate has millions of triangles, and a write per number made a move of one copy take seconds.
    static constexpr size_t BLOCK = 1 << 16, FLOATS = 3 * 8; // triangles; position, normal, object and type of each corner
    std::vector<float> block;
    auto emit = [&f, &block](const TriangleMesh &mesh, float obj_code, float type_code) {
        const indexed_triangle_set &its = mesh.its;
        for (size_t from = 0; from < its.indices.size(); from += BLOCK) {
            const size_t count = std::min(BLOCK, its.indices.size() - from);
            if (block.size() < count * FLOATS)
                block.resize(count * FLOATS);
            tbb::parallel_for(tbb::blocked_range<size_t>(0, count, 4096), [&](const tbb::blocked_range<size_t> &range) {
                float *out = block.data() + range.begin() * FLOATS;
                for (size_t t = range.begin(); t < range.end(); ++t) {
                    const Vec3i32 &tri = its.indices[from + t];
                    const Vec3f &a = its.vertices[tri[0]], &b = its.vertices[tri[1]], &c = its.vertices[tri[2]];
                    Vec3f n = (b - a).cross(c - a);
                    const float len = n.norm();
                    n = len > 0.f ? Vec3f(n / len) : Vec3f(0.f, 0.f, 1.f);
                    for (const Vec3f *v : {&a, &b, &c}) {
                        for (int k = 0; k < 3; ++k) *out++ = (*v)[k];
                        for (int k = 0; k < 3; ++k) *out++ = n[k];
                        *out++ = obj_code;
                        *out++ = type_code;
                    }
                }
            });
            f.write(reinterpret_cast<const char *>(block.data()), std::streamsize(count * FLOATS * sizeof(float)));
        }
    };
    std::map<const void *, std::shared_ptr<CutPreview>> cuts;
    m_mesh_first.clear();
    size_t first = 0;
    for (size_t oi = 0; oi < m_model->objects.size(); ++oi) {
        const ModelObject *obj = m_model->objects[oi];
        // Parts with holes in them, cut once for all copies (the part being sculpted stays whole, see sculpt_copies()).
        std::vector<std::shared_ptr<const TriangleMesh>> cut_of(obj->volumes.size());
        if (std::any_of(obj->volumes.begin(), obj->volumes.end(), [](const ModelVolume *v) { return v->is_negative_volume(); }))
            for (size_t vi = 0; vi < obj->volumes.size(); ++vi) {
                const ModelVolume *vol = obj->volumes[vi];
                if (!vol->is_model_part() || sculpting(oi, vi))
                    continue;
                auto cut = make_cut_preview(*obj, *vol);
                if (cut->holes.empty())
                    continue;
                const auto old = m_cut_previews.find(vol);
                if (old != m_cut_previews.end() && same_cut(*old->second, *cut))
                    cut = old->second;
                else
                    run_cut(*cut);
                cuts[vol] = cut;
                cut_of[vi] = cut->result;
            }
        for (size_t ii = 0; ii < obj->instances.size(); ++ii)
            for (size_t vi = 0; vi < obj->volumes.size(); ++vi) {
                const ModelVolume *vol = obj->volumes[vi];
                const Transform3d shown = shown_matrix(*obj->instances[ii], design_offset(oi, ii));
                TriangleMesh mesh = cut_of[vi] ? *cut_of[vi] : vol->mesh();
                // Mirrored copies keep their triangles facing out (the section view draws back faces as cut faces).
                mesh.transform(cut_of[vi] ? shown : Transform3d(shown * vol->get_matrix()), true);
                m_mesh_first.push_back(first);
                first += mesh.its.indices.size();
                // Parts are drawn in their filament's colour: type 100 + 0-based filament.
                const int type = vol->is_model_part() ? 100 + filament_of(*obj, *vol) : volume_type_code(vol->type());
                // The Build workspace's object: one id per volume (its copies share them), see set_build_object().
                const float id = int(oi) == m_build_object ? -1000.f - float(vi) : float(oi * INSTANCE_ID_STRIDE + ii);
                emit(mesh, id, float(type));
            }
    }
    m_cut_previews = std::move(cuts);

    // The prime tower as the desktop shows it before slicing: on a plate that uses more than one
    // filament or has clumping detection on, a translucent box at the tower position, prime_tower_width square and as tall as
    // the plate's objects (the real depth is only known after slicing). Selection id -2 - plate
    // never matches a selection (the renderer highlights and drags one tower by it); type 99 is drawn by the translucent pass.
    m_tower_boxes = tower_boxes();
    for (size_t p = 0; p < m_plates.size(); ++p) {
        if (!m_tower_boxes[p])
            continue;
        const TowerBox &t = *m_tower_boxes[p];
        const auto origin = plate_origin(int(p));
        TriangleMesh tower = make_cube(t.width, t.depth, t.height);
        tower.translate(float(origin[0] + t.x), float(origin[1] + t.y), 0.f);
        emit(tower, -2.f - float(p), 99.f);
        // Its brim, a slab one first layer high (visual only), as on the desktop (load_wipe_tower_preview).
        if (t.brim) {
            TriangleMesh slab = WipeTower::its_make_rib_brim(*t.brim, 0.2f);
            slab.translate(float(origin[0] + t.x), float(origin[1] + t.y), 0.f);
            emit(slab, -2.f - float(p), 99.f);
        }
    }
    f.close();
    // A cut file (full storage) must not replace the good one.
    if (f.fail())
        throw std::runtime_error("Cannot write " + m_mesh_path);
}

// The 3MF loader drops the filament of an object's only volume and uses the object's (bbs_3mf.cpp:2407), so a project came
// back in another filament. Keep it on the object, where the object's filament picker reads it too.
static void lone_part_filament_to_object(Model &model)
{
    for (ModelObject *obj : model.objects) {
        if (obj->volumes.size() != 1)
            continue;
        ModelConfigObject &part = obj->volumes.front()->config;
        if (!part.has("extruder"))
            continue;
        if (const int filament = part.extruder(); filament > 0)
            obj->config.set_key_value("extruder", new ConfigOptionInt(filament));
        part.erase("extruder");
    }
}

json OrcaEngine::scene_json()
{
    // Here because every edit ends here, also those that skip commit().
    lone_part_filament_to_object(*m_model);
    const std::array<double, 4> rect = bed_rect();
    json plates = json::array();
    std::vector<int> per_plate(m_plates.size(), 0);
    json objects = json::array();
    for (const ModelObject *obj : m_model->objects) {
        json instances = json::array();
        for (size_t i = 0; i < obj->instances.size(); ++i) {
            const ModelInstance *inst = obj->instances[i];
            const BoundingBoxf3 bb = obj->instance_bounding_box(i);
            const int plate = plate_of(*obj, i);
            if (plate >= 0)
                ++per_plate[plate];
            Vec3d rot = inst->get_rotation() * (180. / M_PI);
            instances.push_back({{"id", inst->id().id},
                                 {"plate", plate},
                                 {"offset", vec_json(inst->get_offset())},
                                 {"rotation", vec_json(rot)},
                                 {"scale", vec_json(inst->get_scaling_factor())},
                                 {"mirror", vec_json(inst->get_transformation().get_mirror())},
                                 {"size", vec_json(bb.size())},
                                 {"min", vec_json(bb.min)}});
            if (m_build_object >= 0 && size_t(m_build_object) < m_model->objects.size() && obj == m_model->objects[m_build_object]) {
                const Transform3d   shown = shown_matrix(*inst, design_offset(size_t(m_build_object), i));
                const BoundingBoxf3 parts = design_box(*obj);
                const BoundingBoxf3 box   = parts.defined ? parts.transformed(shown) : bb;
                instances.back()["design"] = {{"offset", vec_json(Vec3d(shown.translation()))},
                                              {"min", vec_json(box.min)},
                                              {"size", vec_json(box.size())}};
            }
        }
        json volumes = json::array();
        size_t triangles = 0;
        for (const ModelVolume *vol : obj->volumes) {
            triangles += vol->mesh().facets_count();
            const Vec3d size = vol->mesh().bounding_box().size().cwiseProduct(vol->get_scaling_factor());
            volumes.push_back({{"id", vol->id().id},
                               {"name", vol->name},
                               {"type", volume_type_code(vol->type())},
                               {"settings", config_json(vol->config)},
                               {"offset", vec_json(vol->get_offset())},
                               {"rotation", vec_json(vol->get_rotation() * (180. / M_PI))},
                               {"scale", vec_json(vol->get_scaling_factor())},
                               {"size", vec_json(size)}});
        }
        json ranges = json::array();
        for (const auto &[range, cfg] : obj->layer_config_ranges)
            ranges.push_back({{"from", range.first}, {"to", range.second}, {"settings", config_json(cfg)}});
        objects.push_back({{"id", obj->id().id},
                           {"name", obj->name},
                           {"triangles", triangles},
                           {"layer_ranges", ranges},
                           {"layer_profile", !obj->layer_height_profile.empty()},
                           {"settings", config_json(obj->config)},
                           {"volumes", volumes},
                           {"instances", instances}});
        if (!obj->module_name.empty())
            objects.back()["module"] = obj->module_name;
    }
    for (size_t p = 0; p < m_plates.size(); ++p) {
        const auto o = plate_origin(int(p));
        plates.push_back({{"origin", {o[0], o[1]}}, {"bed_type", m_plates[p].bed_type}, {"instances", per_plate[p]}});
    }
    json gcodes = json::array();
    for (size_t p = 0; p < m_plates.size(); ++p) {
        json items = json::array();
        if (auto it = m_model->plates_custom_gcodes.find(int(p)); it != m_model->plates_custom_gcodes.end())
            for (const CustomGCode::Item &item : it->second.gcodes)
                items.push_back({{"z", item.print_z},
                                 // set_layer_gcodes() stores a colour change as a tool change; sent back as "pause", the app's next
                                 // edit of the list turned it into one.
                                 {"type", item.type == CustomGCode::ColorChange || item.type == CustomGCode::ToolChange ? "color" :
                                          item.type == CustomGCode::Custom ? "custom" : item.type == CustomGCode::Template ? "template" : "pause"},
                                 {"extra", item.extra},
                                 {"color", item.color},
                                 {"extruder", item.extruder}});
        plates[p]["layer_gcodes"] = items;
        if (m_plates[p].has_wipe_tower_pos) {
            // Show the position the tower really takes (on the bed), not a raw value dragged past the edge.
            const bool boxed = p < m_tower_boxes.size() && m_tower_boxes[p];
            plates[p]["wipe_tower"] = {boxed ? m_tower_boxes[p]->x : m_plates[p].wipe_tower_x,
                                       boxed ? m_tower_boxes[p]->y : m_plates[p].wipe_tower_y};
            // The raw value too: only an edit of the tower changes it, while the box also moves with the brim and the like.
            plates[p]["wipe_tower_set"] = {m_plates[p].wipe_tower_x, m_plates[p].wipe_tower_y};
        }
        if (p < m_tower_boxes.size() && m_tower_boxes[p])
            plates[p]["tower"] = {m_tower_boxes[p]->x, m_tower_boxes[p]->y, m_tower_boxes[p]->width, m_tower_boxes[p]->depth, m_tower_boxes[p]->height};
    }
    json scene = {{"mesh", m_mesh_path},
                  {"paint_mesh", m_paint_path},
                  {"paint_version", m_paint_version},
                  {"mesh_version", m_mesh_version},
                  {"can_undo", roomundo::can_undo(m_room, m_undo)},
                  {"can_redo", !m_redo.empty()},
                  {"removed_slots", m_removed_slots},
                  {"calibration_active", m_calib_config != nullptr},
                  {"plate_size", {rect[2] - rect[0], rect[3] - rect[1]}},
                  {"plates", plates},
                  {"objects", objects}};
    // Multi-nozzle printers: the bed parts each nozzle can't reach, as [nozzle][ring][x0, y0, x1, y1, ...] in bed
    // coordinates (even-odd). Left out when every nozzle reaches the whole bed.
    if (m_bundle && !m_printer.empty()) {
        const DynamicPrintConfig &printer = bed_config();
        const auto *nozzles = printer.option<ConfigOptionFloats>("nozzle_diameter");
        const auto *shape   = printer.option<ConfigOptionPoints>("printable_area");
        const auto *areas   = printer.option<ConfigOptionPointsGroups>("extruder_printable_area");
        if (nozzles && nozzles->values.size() >= 2 && shape && shape->values.size() >= 3 && areas) {
            const Polygons whole{Polygon::new_scale(shape->values)};
            json unreached = json::array();
            bool any = false;
            for (const Vec2ds &area : areas->values) {
                json rings = json::array();
                if (area.size() >= 3) // fewer: this nozzle reaches the whole bed, as in get_shared_poly
                    // The opening drops slivers under 1 mm, which come from rounded outlines.
                    for (const Polygon &ring : opening(diff(whole, Polygons{Polygon::new_scale(area)}), float(scale_(0.5)))) {
                        json points = json::array();
                        for (const Point &pt : ring.points) {
                            points.push_back(unscaled(pt.x()));
                            points.push_back(unscaled(pt.y()));
                        }
                        rings.push_back(points);
                        any = true;
                    }
                unreached.push_back(rings);
            }
            if (any)
                scene["nozzle_unreached"] = unreached;
        }
    }
    return scene;
}

json OrcaEngine::commit() { return commit(m_step); }

json OrcaEngine::commit(Step &step)
{
    // Painted modifiers (of desktop projects) lie on their part and share its mesh. The desktop brings them in line before each
    // slice and save (Plater.cpp:12240, :22033); here after each edit, as they are drawn too.
    for (ModelObject *obj : m_model->objects)
        obj->sync_painted_modifiers();
    m_aabb.clear();
    m_neighbors.clear();
    show_edit(true, step);
    return scene_json();
}

std::vector<std::optional<OrcaEngine::TowerBox>> OrcaEngine::tower_boxes()
{
    DynamicPrintConfig config;
    try {
        if (m_bundle && !m_printer.empty())
            config = selection_config();
    } catch (const std::exception &) {
    }
    std::vector<std::optional<TowerBox>> boxes(m_plates.size());
    for (size_t p = 0; p < boxes.size(); ++p)
        boxes[p] = tower_box(config, int(p));
    return boxes;
}

// --- Public scene API ------------------------------------------------------------------------

json OrcaEngine::scene()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    return commit();
}

void OrcaEngine::find_again(json &args)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    findagain::apply(args, m_model->objects);
}

json OrcaEngine::scene_state()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    return scene_json();
}

json OrcaEngine::refresh_towers()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    const auto same = [](const std::optional<TowerBox> &a, const std::optional<TowerBox> &b) {
        if (!a || !b)
            return !a && !b;
        return a->x == b->x && a->y == b->y && a->width == b->width && a->depth == b->depth && a->height == b->height && a->clash == b->clash &&
               !a->brim == !b->brim && (!a->brim || a->brim->points == b->brim->points);
    };
    const std::vector<std::optional<TowerBox>> now = tower_boxes();
    if (std::equal(now.begin(), now.end(), m_tower_boxes.begin(), m_tower_boxes.end(), same))
        return json::object();
    return commit();
}

json OrcaEngine::load_models(const std::vector<std::string> &paths, bool append, int plate, bool own_plates)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    // A file without printable objects (or one that fails to read) must not leave the plate wiped.
    return rollback_on_error([&] { return load_models_locked(paths, append, plate, own_plates); });
}

json OrcaEngine::load_models_locked(const std::vector<std::string> &paths, bool append, int plate, bool own_plates)
{
    require_printer();
    push_undo();
    const bool replaced_test = !append && m_calib_config != nullptr;
    if (!append) {
        m_model->clear_objects();
        m_model->plates_custom_gcodes.clear();
        m_plates.assign(1, {});
        clear_calibration(); // rollback_on_error brings it back if the load fails
        plate = 0;
    }
    plate = std::clamp(plate, 0, int(m_plates.size()) - 1);

    const std::array<double, 4> rect = bed_rect();
    auto plate_used = [&](int p) {
        for (const ModelObject *obj : m_model->objects)
            for (size_t i = 0; i < obj->instances.size(); ++i)
                if (plate_of(*obj, i) == p)
                    return true;
        return false;
    };
    // A group is what is placed together: all files, or with own_plates each file by itself.
    Vec3d plate_center;
    bool plate_was_empty = true, keep_layout = false;
    std::vector<std::pair<ModelObject *, size_t>> added;
    auto begin_group = [&] {
        const auto origin = plate_origin(plate);
        plate_center = Vec3d(origin[0] + (rect[0] + rect[2]) / 2, origin[1] + (rect[1] + rect[3]) / 2, 0.);
        plate_was_empty = !plate_used(plate);
        keep_layout = plate_was_empty && (own_plates || paths.size() == 1);
        added.clear();
    };
    auto finish_group = [&] {
        // A placed layout wider than one bed (e.g. a multi-plate 3MF imported as models) would leave
        // objects beside the plates; arrange it instead, which spills the rest onto new plates.
        if (keep_layout)
            for (const auto &[obj, i] : added)
                if (plate_of(*obj, i) < 0)
                    keep_layout = false;
        // A single placed file (e.g. a 3MF plate) keeps its layout; everything else is arranged
        // around what is already on the plate.
        if (!keep_layout && (added.size() > 1 || !plate_was_empty))
            arrange_plate(plate, &added);
    };

    const size_t old_objects = m_model->objects.size();
    if (!own_plates)
        begin_group();
    for (const std::string &path : paths) {
        DynamicPrintConfig        file_config;
        ConfigSubstitutionContext substitutions(ForwardCompatibilitySubstitutionRule::EnableSilent);
        Model loaded = read_model_file(path, &file_config, &substitutions);
        if (loaded.objects.empty())
            continue;
        if (own_plates) {
            // At the plate limit the file stays on the requested plate.
            if (plate_used(plate)) {
                int spot = 0;
                while (spot < int(m_plates.size()) && plate_used(spot))
                    ++spot;
                if (spot < int(m_plates.size()))
                    plate = spot;
                else if (m_plates.size() < MAX_PLATES) {
                    const size_t old_count = m_plates.size();
                    m_plates.push_back({});
                    relayout(old_count, m_layout_rect);
                    plate = spot;
                }
            }
            begin_group();
        }

        std::vector<ModelObject *> file_objects;
        for (const ModelObject *src : loaded.objects) {
            ModelObject *obj = m_model->add_object(*src);
            // Like the desktop Plater: files without placement (STL, OBJ, ...) keep their CAD
            // coordinates, which may be anywhere; center them.
            if (obj->instances.empty()) {
                obj->center_around_origin();
                obj->add_instance();
                keep_layout = false;
            }
            file_objects.push_back(obj);
        }
        // Move the file's objects as a group onto the target plate, keeping their relative layout.
        BoundingBoxf3 group;
        for (ModelObject *obj : file_objects)
            for (size_t i = 0; i < obj->instances.size(); ++i)
                group.merge(obj->instance_bounding_box(i));
        const Vec3d shift(plate_center.x() - group.center().x(), plate_center.y() - group.center().y(), 0.);
        for (ModelObject *obj : file_objects) {
            for (ModelInstance *inst : obj->instances)
                inst->set_offset(inst->get_offset() + shift);
            drop_to_bed(*obj);
            for (size_t i = 0; i < obj->instances.size(); ++i)
                added.emplace_back(obj, i);
        }
        if (own_plates)
            finish_group();
    }
    if (m_model->objects.size() == old_objects)
        throw std::runtime_error("The file does not contain any printable object");
    if (!own_plates)
        finish_group();
    json out = commit();
    if (replaced_test)
        forget_history(out);
    return out;
}

// With volume >= 0 the transform is the part's own (in object coordinates), as the desktop's
// part manipulation panel in local coordinates.
json OrcaEngine::set_transform(int object, int instance, const json &transform, int volume)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    if (instance < 0 || instance >= int(obj.instances.size()))
        throw std::runtime_error("Invalid instance");
    if (volume >= int(obj.volumes.size()))
        throw std::runtime_error("Invalid volume");
    ModelInstance *inst = obj.instances[instance];
    ModelVolume *vol = volume >= 0 ? obj.volumes[volume] : nullptr;
    Geometry::Transformation t = vol ? vol->get_transformation() : inst->get_transformation();
    if (transform.contains("offset"))
        t.set_offset(vec_from(transform["offset"]));
    if (transform.contains("rotation"))
        t.set_rotation(vec_from(transform["rotation"]) * (M_PI / 180.));
    if (transform.contains("scale")) {
        const Vec3d s = vec_from(transform["scale"]);
        if (s.minCoeff() <= 0.)
            throw std::runtime_error("Scale must be positive");
        // set_scaling_factor() drops the mirror; most callers send the scale alone.
        const Vec3d mirror = t.get_mirror();
        t.set_scaling_factor(s);
        t.set_mirror(mirror);
    }
    if (transform.contains("mirror"))
        t.set_mirror(vec_from(transform["mirror"]));
    push_undo(); // after the checks: a bad value throws and must not leave an empty undo step
    if (vol) {
        vol->set_transformation(t);
        obj.invalidate_bounding_box();
    } else
        inst->set_transformation(t);
    drop_to_bed(obj);
    return commit();
}

json OrcaEngine::delete_object(int object)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    object_at(object);
    push_undo();
    m_model->delete_object(size_t(object));
    if (m_model->objects.empty())
        m_model->plates_custom_gcodes.clear();
    return commit();
}

json OrcaEngine::delete_instance(int object, int instance) { return delete_items({{object, instance}}); }

json OrcaEngine::delete_items(const Items &items)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    const Items sorted = checked_items(items);
    push_undo();
    // Last first, so the indices of the rest stay valid.
    for (auto it = sorted.rbegin(); it != sorted.rend(); ++it) {
        ModelObject &obj = *m_model->objects[it->first];
        if (obj.instances.size() == 1)
            m_model->delete_object(size_t(it->first));
        else
            obj.delete_instance(size_t(it->second));
    }
    // An empty scene (New project) keeps no layer pauses / filament changes for the next model.
    if (m_model->objects.empty())
        m_model->plates_custom_gcodes.clear();
    return commit();
}

json OrcaEngine::duplicate(const Items &items, int copies)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    const Items sorted = checked_items(items);
    if (copies < 1 || copies > 100)
        throw std::runtime_error("Invalid number of copies");
    push_undo();
    std::map<int, std::vector<std::pair<ModelObject *, size_t>>> added; // by plate
    for (const auto &[o, i] : sorted) {
        ModelObject &obj = *m_model->objects[o];
        // By the box: the copies of a part beside a round bed go to that bed.
        const int plate = std::max(0, plate_at(obj.instance_bounding_box(size_t(i)).center(), m_plates.size(), bed_rect()));
        for (int k = 0; k < copies; ++k) {
            obj.add_instance(*obj.instances[i]);
            added[plate].emplace_back(&obj, obj.instances.size() - 1);
        }
        obj.invalidate_bounding_box();
    }
    for (auto &[plate, list] : added)
        arrange_plate(plate, &list);
    return commit();
}

json OrcaEngine::move_items(const Items &items, double dx, double dy)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    const Items sorted = checked_items(items);
    push_undo();
    for (const auto &[o, i] : sorted) {
        ModelObject &obj = *m_model->objects[o];
        obj.instances[i]->set_offset(obj.instances[i]->get_offset() + Vec3d(dx, dy, 0.));
        obj.invalidate_bounding_box();
    }
    return commit();
}

json OrcaEngine::arrange(int plate)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    require_printer();
    push_undo();
    if (plate >= 0 && plate < int(m_plates.size())) {
        // Objects off every plate (beside the grid after an import, or left by a deleted plate) go
        // onto the plate nearest to them (user, 2026-10-13): into free spots on other plates, whose
        // objects stay put; the arranged plate takes its own floaters along with its objects.
        const std::array<double, 4> rect = bed_rect();
        std::vector<std::vector<std::pair<ModelObject *, size_t>>> floaters(m_plates.size());
        for (ModelObject *obj : m_model->objects)
            for (size_t i = 0; i < obj->instances.size(); ++i) {
                const Vec3d c = obj->instance_bounding_box(i).center();
                if (plate_of(*obj, i) >= 0)
                    continue;
                size_t best = 0;
                double best_dist = 0.;
                for (size_t p = 0; p < m_plates.size(); ++p) {
                    const auto o = origin_of(int(p), m_plates.size(), rect);
                    // Distance from the object's centre to the plate's rectangle.
                    const double dx = std::max({o[0] + rect[0] - c.x(), 0., c.x() - o[0] - rect[2]});
                    const double dy = std::max({o[1] + rect[1] - c.y(), 0., c.y() - o[1] - rect[3]});
                    if (p == 0 || dx * dx + dy * dy < best_dist) {
                        best      = p;
                        best_dist = dx * dx + dy * dy;
                    }
                }
                floaters[best].emplace_back(obj, i);
            }
        std::vector<std::pair<ModelObject *, size_t>> own = floaters[plate];
        for (ModelObject *obj : m_model->objects)
            for (size_t i = 0; i < obj->instances.size(); ++i)
                if (plate_of(*obj, i) == plate)
                    own.emplace_back(obj, i);
        // Plates only get added at the end, so the indices stay valid across the calls.
        for (size_t p = 0; p < floaters.size(); ++p)
            if (int(p) != plate && !floaters[p].empty())
                arrange_plate(int(p), &floaters[p]);
        arrange_plate(plate, &own);
    } else {
        // Everything, starting from plate 0; overflow creates further plates.
        std::vector<std::pair<ModelObject *, size_t>> all;
        for (ModelObject *obj : m_model->objects)
            for (size_t i = 0; i < obj->instances.size(); ++i)
                all.emplace_back(obj, i);
        const bool one_plate = m_plates.size() == 1;
        const std::vector<PlateInfo> before = m_plates;
        m_plates.assign(1, {});
        m_layout_rect = bed_rect();
        arrange_plate(0, &all);
        // Plate n keeps its plate type and tower place, as on the desktop, instead of going back to the default ones.
        for (size_t p = 0; p < std::min(before.size(), m_plates.size()); ++p)
            m_plates[p] = before[p];
        // Objects may have changed plates, so the layer pauses / filament changes (by plate index) no
        // longer belong to them. A single plate that stays one keeps its own.
        if (!one_plate || m_plates.size() != 1)
            m_model->plates_custom_gcodes.clear();
    }
    return commit();
}

json OrcaEngine::lay_on_face(int object, int instance, const std::array<double, 3> &normal)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    if (instance < 0 || instance >= int(obj.instances.size()))
        throw std::runtime_error("Invalid instance");
    Vec3d n(normal[0], normal[1], normal[2]);
    if (n.norm() < 1e-9)
        throw std::runtime_error("Invalid face");
    push_undo();
    ModelInstance *inst = obj.instances[instance];
    // Rotate the world so that the picked face normal points down (-Z).
    const Eigen::Quaterniond q = Eigen::Quaterniond::FromTwoVectors(n.normalized(), -Vec3d::UnitZ());
    const Matrix3d rotation = q.toRotationMatrix() * Geometry::rotation_transform(inst->get_rotation()).linear();
    Geometry::Transformation t = inst->get_transformation();
    t.set_rotation(Geometry::extract_euler_angles(rotation));
    inst->set_transformation(t);
    drop_to_bed(obj);
    return commit();
}

// The desktop's auto-orient option "Optimize support interface area" (OrientJob.cpp setMinimalSupportAreaPrams), always on
// there: its options panel is not shown. Only the values the engine reads that differ from its defaults.
static orientation::OrientParams orient_params()
{
    orientation::OrientParams params;
    params.parallel    = true; // as on the desktop; the other branch of _orient() never looks for the side to cool
    params.min_volume  = false;
    params.RELATIVE_F  = 20;
    params.CONTOUR_F   = 0.5f;
    params.BOTTOM_F    = 2.5f;
    params.TAR_C       = 0.1f;
    params.TAR_D       = 1;
    params.LAF_MIN     = 0.97f;
    params.TAR_LAF     = 0.001f;
    params.progressind = [](unsigned, std::string) {}; // called unchecked
    return params;
}

// The turn the desktop's auto-orient (OrientJob.cpp) would give this copy, judged by its own mesh [raw]. The desktop looks at
// the merged mesh of all copies (ModelObject::mesh()), so copies turned differently spoil each other's result.
// An object's own support threshold angle wins, as in OrientJob::get_orient_mesh(). With an auxiliary fan the copy also turns
// about Z, its overhangs towards the fan.
static Matrix3d orient_turn(const ModelInstance &inst, const TriangleMesh &raw, const OrientFor &orient_for)
{
    const ModelConfigObject &own = inst.get_object()->config;
    orientation::OrientMeshs items(1);
    items.front().overhang_angle = own.has("support_threshold_angle") ? own.opt_int("support_threshold_angle") : orient_for.overhang_angle;
    items.front().cooling_direction = Vec3d(orient_for.fan_side, 0., 0.);
    items.front().has_cooling_fan   = orient_for.fan_side != 0;
    items.front().mesh           = raw;
    inst.transform_mesh(&items.front().mesh, true);
    // A mirrored copy leaves the mesh inside out, so its undersides would count as tops.
    if (inst.get_transformation().get_matrix_no_offset().linear().determinant() < 0.)
        items.front().mesh.flip_triangles();
    orientation::orient(items, {}, orient_params());
    if (orient_for.fan_side == 0)
        return items.front().rotation_matrix;
    // Not rotation_matrix_vertical: for overhangs right opposite the fan its axis may be any level one, which would turn the
    // copy upside down.
    const Vec3d &from = items.front().orientation_vertical;
    const double turn = std::atan2(0., double(orient_for.fan_side)) - std::atan2(from.y(), from.x());
    return Eigen::AngleAxisd(turn, Vec3d::UnitZ()).toRotationMatrix() * items.front().rotation_matrix;
}

static void orient_copies(ModelObject &obj, const OrientFor &orient_for)
{
    const TriangleMesh raw = obj.raw_mesh();
    if (raw.empty())
        return;
    std::vector<std::pair<Matrix3d, Matrix3d>> done; // a copy's matrix without its place -> the turn found for it
    for (ModelInstance *inst : obj.instances) {
        const Matrix3d pose = inst->get_transformation().get_matrix_no_offset().linear();
        auto it = std::find_if(done.begin(), done.end(), [&](const auto &d) { return d.first.isApprox(pose, 1e-9); });
        if (it == done.end())
            it = done.emplace(done.end(), pose, orient_turn(*inst, raw, orient_for));
        inst->rotate(it->second);
    }
}

OrientFor OrcaEngine::orient_for()
{
    OrientFor out;
    try {
        const DynamicPrintConfig config = selection_config();
        out.overhang_angle = config.opt_int("support_threshold_angle");
        const auto *side = config.option<ConfigOptionEnum<FanDirection>>("fan_direction");
        const auto *fan  = config.option<ConfigOptionBool>("auxiliary_fan");
        if (side && fan && fan->value && side->value != FanDirection::fdUndefine)
            out.fan_side = side->value == FanDirection::fdRight ? 1 : -1; // fans on both sides count as left, as on the desktop
    } catch (const std::exception &) {
        // no printer or process yet: the defaults
    }
    return out;
}

json OrcaEngine::auto_orient(int object)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    if (object >= 0)
        object_at(object); // throws on a bad index
    std::vector<ModelObject *> objects;
    std::vector<std::pair<ModelInstance *, Geometry::Transformation>> poses;
    for (size_t oi = 0; oi < m_model->objects.size(); ++oi) {
        if (object >= 0 && int(oi) != object)
            continue;
        objects.push_back(m_model->objects[oi]);
        for (ModelInstance *inst : objects.back()->instances)
            poses.emplace_back(inst, inst->get_transformation());
    }
    const auto swap_poses = [&] {
        for (auto &[inst, pose] : poses) {
            const Geometry::Transformation other = inst->get_transformation();
            inst->set_transformation(pose);
            pose = other;
        }
        for (ModelObject *obj : objects)
            obj->invalidate_bounding_box();
    };
    const OrientFor orient_for = this->orient_for();
    for (ModelObject *obj : objects) {
        orient_copies(*obj, orient_for);
        drop_to_bed(*obj);
    }
    const bool moved = std::any_of(poses.begin(), poses.end(), [](const auto &p) {
        return (p.first->get_transformation().get_matrix().matrix() - p.second.get_matrix().matrix()).cwiseAbs().maxCoeff() > 1e-5;
    });
    // The old poses back: for the undo step, or for good when nothing turned (rounding would drop the plate's slice).
    swap_poses();
    if (moved) {
        push_undo();
        swap_poses();
    }
    return commit();
}

namespace {

// Printer fit (Assemble A2): the printable parts' convex hulls against the bed polygon and printable height.
struct FitBed
{
    std::vector<Vec2d> area;
    BoundingBoxf       box;
    double             height = 0.;
    bool               rect   = true;
};

FitBed fit_bed(const DynamicPrintConfig &cfg)
{
    FitBed bed;
    if (const auto *area = cfg.option<ConfigOptionPoints>("printable_area"))
        bed.area = area->values;
    for (const Vec2d &p : bed.area)
        bed.box.merge(p);
    if (!bed.box.defined)
        bed.box = BoundingBoxf(Vec2d(0., 0.), Vec2d(200., 200.));
    bed.height = cfg.has("printable_height") ? cfg.opt_float("printable_height") : 0.;
    // A rectangle needs only the extent test; other shapes (round beds) test every hull point.
    bed.rect = bed.area.size() == 4 && std::all_of(bed.area.begin(), bed.area.end(), [&](const Vec2d &p) {
                   return (std::abs(p.x() - bed.box.min.x()) < 1e-6 || std::abs(p.x() - bed.box.max.x()) < 1e-6) &&
                          (std::abs(p.y() - bed.box.min.y()) < 1e-6 || std::abs(p.y() - bed.box.max.y()) < 1e-6);
               });
    return bed;
}

// Object-frame points of the printable parts' convex hulls.
std::vector<Vec3d> part_hull_points(const ModelObject &obj)
{
    std::vector<Vec3d> pts;
    for (const ModelVolume *v : obj.volumes)
        if (v->is_model_part()) {
            const Transform3d m = v->get_matrix();
            for (const stl_vertex &p : v->get_convex_hull().its.vertices)
                pts.emplace_back(m * p.cast<double>());
        }
    return pts;
}

// Andrew's monotone chain, counter-clockwise.
std::vector<Vec2d> hull_2d(std::vector<Vec2d> p)
{
    std::sort(p.begin(), p.end(), [](const Vec2d &a, const Vec2d &b) { return a.x() < b.x() || (a.x() == b.x() && a.y() < b.y()); });
    if (p.size() < 3)
        return p;
    const auto cross = [](const Vec2d &o, const Vec2d &a, const Vec2d &b) {
        return (a.x() - o.x()) * (b.y() - o.y()) - (a.y() - o.y()) * (b.x() - o.x());
    };
    std::vector<Vec2d> h(2 * p.size());
    size_t k = 0;
    for (size_t i = 0; i < p.size(); ++i) {
        while (k >= 2 && cross(h[k - 2], h[k - 1], p[i]) <= 0)
            --k;
        h[k++] = p[i];
    }
    for (size_t i = p.size() - 1, t = k + 1; i > 0; --i) {
        while (k >= t && cross(h[k - 2], h[k - 1], p[i - 1]) <= 0)
            --k;
        h[k++] = p[i - 1];
    }
    h.resize(k - 1);
    return h;
}

bool inside_polygon(const std::vector<Vec2d> &poly, const Vec2d &q)
{
    bool in = false;
    for (size_t i = 0, j = poly.size() - 1; i < poly.size(); j = i++)
        if ((poly[i].y() > q.y()) != (poly[j].y() > q.y()) &&
            q.x() < (poly[j].x() - poly[i].x()) * (q.y() - poly[i].y()) / (poly[j].y() - poly[i].y()) + poly[i].x())
            in = !in;
    return in;
}

// The smallest Z turn (degrees, 0, 1, -1, ... 90) at which the points under `linear` fit the bed, centred on it.
std::optional<double> fitting_turn(const std::vector<Vec3d> &pts, const Matrix3d &linear, const FitBed &bed)
{
    constexpr double EPS = 1e-3;
    double zmin = std::numeric_limits<double>::max(), zmax = -zmin;
    std::vector<Vec2d> flat;
    flat.reserve(pts.size());
    for (const Vec3d &p : pts) {
        const Vec3d q = linear * p;
        zmin = std::min(zmin, q.z());
        zmax = std::max(zmax, q.z());
        flat.emplace_back(q.x(), q.y());
    }
    if (bed.height > 0. && zmax - zmin > bed.height + EPS)
        return std::nullopt;
    const std::vector<Vec2d> hull = hull_2d(std::move(flat));
    const Vec2d bed_size = bed.box.size(), bed_mid = bed.box.center();
    std::vector<Vec2d> turned(hull.size());
    for (int step = 0; step < 180; ++step) {
        const double deg = step % 2 ? double((step + 1) / 2) : -double(step / 2);
        const double c = std::cos(deg * PI / 180.), s = std::sin(deg * PI / 180.);
        BoundingBoxf box;
        for (size_t i = 0; i < hull.size(); ++i) {
            turned[i] = Vec2d(c * hull[i].x() - s * hull[i].y(), s * hull[i].x() + c * hull[i].y());
            box.merge(turned[i]);
        }
        const Vec2d size = box.size();
        if (size.x() > bed_size.x() + EPS || size.y() > bed_size.y() + EPS)
            continue;
        if (!bed.rect) {
            const Vec2d shift = bed_mid - box.center();
            if (!std::all_of(turned.begin(), turned.end(), [&](const Vec2d &p) { return inside_polygon(bed.area, p + shift); }))
                continue;
        }
        return deg;
    }
    return std::nullopt;
}

struct FitPose
{
    std::string kind; // "none" (fits as is), "turn" (Z turn), "orient" (auto-orient), "lay" (90 / 180 degree lay)
    Matrix3d    rotation;
};

// The first pose that fits: the current one turned about Z, auto-orient's pick, then lays on another side.
std::optional<FitPose> find_fit(ModelInstance &inst, const std::vector<Vec3d> &pts, const FitBed &bed, const OrientFor &orient_for)
{
    const Matrix3d r0 = Geometry::rotation_transform(inst.get_rotation()).linear();
    const Matrix3d below = r0.transpose() * inst.get_matrix().linear(); // scale and mirror
    const auto turn = [](double deg, const Vec3d &axis) { return Matrix3d(Eigen::AngleAxisd(deg * PI / 180., axis)); };
    const auto attempt = [&](const std::string &kind, const Matrix3d &r) -> std::optional<FitPose> {
        if (const auto deg = fitting_turn(pts, r * below, bed))
            return FitPose{kind == "turn" && *deg == 0. ? "none" : kind, turn(*deg, Vec3d::UnitZ()) * r};
        return std::nullopt;
    };
    if (auto f = attempt("turn", r0))
        return f;
    const Geometry::Transformation keep = inst.get_transformation();
    inst.rotate(orient_turn(inst, inst.get_object()->raw_mesh(), orient_for));
    const Matrix3d oriented = Geometry::rotation_transform(inst.get_rotation()).linear();
    inst.set_transformation(keep);
    if (auto f = attempt("orient", oriented))
        return f;
    for (const auto &[deg, axis] : {std::pair{90., Vec3d::UnitX()}, std::pair{-90., Vec3d::UnitX()}, std::pair{90., Vec3d::UnitY()},
                                    std::pair{-90., Vec3d::UnitY()}, std::pair{180., Vec3d::UnitX()}})
        if (auto f = attempt("lay", turn(deg, axis) * r0))
            return f;
    return std::nullopt;
}

} // namespace

json OrcaEngine::fit_check(int object)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    require_printer();
    const FitBed bed = fit_bed(bed_config());
    const OrientFor orient_for = this->orient_for();
    json out = json::array();
    for (size_t oi = 0; oi < m_model->objects.size(); ++oi) {
        if (object >= 0 && int(oi) != object)
            continue;
        ModelObject &obj = *m_model->objects[oi];
        const std::vector<Vec3d> pts = part_hull_points(obj);
        if (pts.empty())
            continue;
        for (size_t ii = 0; ii < obj.instances.size(); ++ii) {
            ModelInstance &inst = *obj.instances[ii];
            const auto fit = find_fit(inst, pts, bed, orient_for);
            if (fit && fit->kind == "none")
                continue;
            BoundingBoxf3 box;
            const Matrix3d linear = inst.get_matrix().linear();
            for (const Vec3d &p : pts)
                box.merge(Vec3d(linear * p));
            const Vec3d size = box.size();
            out.push_back({{"object", oi}, {"instance", ii}, {"name", obj.name},
                           {"size", {size.x(), size.y(), size.z()}},
                           {"bed", {bed.box.size().x(), bed.box.size().y(), bed.height}},
                           {"fix", fit ? json(fit->kind) : json(nullptr)}});
        }
        obj.invalidate_bounding_box();
    }
    return json{{"issues", out}};
}

json OrcaEngine::fit_to_printer(int object)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    require_printer();
    ModelObject &obj = object_at(object);
    const FitBed bed = fit_bed(bed_config());
    const OrientFor orient_for = this->orient_for();
    const std::vector<Vec3d> pts = part_hull_points(obj);
    std::vector<std::pair<size_t, Matrix3d>> fixes;
    bool hopeless = false;
    for (size_t ii = 0; ii < obj.instances.size(); ++ii) {
        const auto fit = find_fit(*obj.instances[ii], pts, bed, orient_for);
        if (!fit)
            hopeless = true;
        else if (fit->kind != "none")
            fixes.emplace_back(ii, fit->rotation);
    }
    obj.invalidate_bounding_box();
    if (fixes.empty())
        throw std::runtime_error(hopeless ? "No turn or lay makes this object fit the printer" : "This object already fits the printer");
    push_undo();
    const std::array<double, 4> rect = bed_rect();
    for (const auto &[ii, rotation] : fixes) {
        const int plate = std::max(0, plate_at(obj.instance_bounding_box(ii).center(), m_plates.size(), rect));
        ModelInstance *inst = obj.instances[ii];
        Geometry::Transformation t = inst->get_transformation();
        t.set_rotation(Geometry::extract_euler_angles(rotation));
        inst->set_transformation(t);
        obj.invalidate_bounding_box();
        // Centre the copy, where the fit was measured: on its plate, or on an empty one when something is in the way
        // there (another copy this fix has just centred, too).
        const auto centre_on = [&](int target) {
            const auto  o = origin_of(target, m_plates.size(), rect);
            const Vec3d c = obj.instance_bounding_box(ii).center();
            inst->set_offset(inst->get_offset() + Vec3d(o[0] + (rect[0] + rect[2]) / 2 - c.x(), o[1] + (rect[1] + rect[3]) / 2 - c.y(), 0.));
            obj.invalidate_bounding_box();
        };
        // On the same spot: the shapes seen from above, with 1 mm between them. The boxes of turned copies meet sooner.
        const auto touching = [&](ModelObject &other, size_t i) {
            const Polygon a = obj.convex_hull_2d(inst->get_matrix()), b = other.convex_hull_2d(other.instances[i]->get_matrix());
            return a.size() < 3 || b.size() < 3 || overlaps(offset(a, float(scale_(1.))), Polygons{b});
        };
        const auto blocked = [&](int target, bool any) {
            BoundingBoxf3 mine = obj.instance_bounding_box(ii);
            mine.offset(1.);
            for (ModelObject *other : m_model->objects)
                for (size_t i = 0; i < other->instances.size(); ++i) {
                    if (other->instances[i] == inst)
                        continue;
                    const BoundingBoxf3 box = other->instance_bounding_box(i);
                    if (any ? plate_at(box.center(), m_plates.size(), rect) == target :
                              box.min.x() < mine.max.x() && box.max.x() > mine.min.x() && box.min.y() < mine.max.y() && box.max.y() > mine.min.y() && touching(*other, i))
                        return true;
                }
            return false;
        };
        const Vec3d before = inst->get_offset();
        centre_on(plate);
        if (blocked(plate, false)) {
            int spare = 0;
            while (spare < int(m_plates.size()) && blocked(spare, true))
                ++spare;
            if (spare == int(m_plates.size()) && m_plates.size() < MAX_PLATES) {
                const size_t old_count = m_plates.size();
                m_plates.push_back({});
                relayout(old_count, m_layout_rect);
            }
            if (spare < int(m_plates.size()))
                centre_on(spare);
            else
                inst->set_offset(before); // no plate left: turned where it stood
        }
        obj.invalidate_bounding_box();
    }
    drop_to_bed(obj);
    return commit();
}

// ModelObject::split() leaves the brim ears behind but copies the "painted" brim type, which means no brim without ears.
// Each ear goes to the piece nearest to it; a piece that gets none goes back to the process setting.
static void split_brim_ears(const ModelObject &from, const ModelObjectPtrs &pieces)
{
    if (from.brim_points.empty() || from.instances.empty())
        return;
    const Transform3d placed = from.instances.front()->get_matrix();
    std::vector<std::pair<size_t, double>> nearest(from.brim_points.size(), {0, std::numeric_limits<double>::max()});
    for (size_t n = 0; n < pieces.size(); ++n) {
        const Transform3d piece = pieces[n]->instances.front()->get_matrix();
        for (const ModelVolume *vol : pieces[n]->volumes) {
            if (!vol->is_model_part() || vol->mesh().its.indices.empty())
                continue;
            indexed_triangle_set its = vol->mesh().its;
            its_transform(its, Transform3d(piece * vol->get_matrix()));
            const auto tree = AABBTreeIndirect::build_aabb_tree_over_indexed_triangle_set(its.vertices, its.indices);
            for (size_t i = 0; i < nearest.size(); ++i) {
                const Vec3d at = placed * from.brim_points[i].pos.cast<double>();
                size_t hit = 0;
                Vec3d  closest;
                const double d2 = AABBTreeIndirect::squared_distance_to_indexed_triangle_set(its.vertices, its.indices, tree, at, hit, closest);
                if (d2 >= 0. && d2 < nearest[i].second)
                    nearest[i] = {n, d2};
            }
        }
    }
    for (size_t i = 0; i < nearest.size(); ++i) {
        BrimPoint ear = from.brim_points[i];
        ModelObject &to = *pieces[nearest[i].first];
        ear.set_transform(Transform3d(to.instances.front()->get_matrix().inverse() * placed));
        to.brim_points.push_back(ear);
    }
    for (ModelObject *piece : pieces) {
        const ConfigOption *opt = piece->config.option("brim_type");
        if (piece->brim_points.empty() && opt != nullptr && opt->getInt() == int(btPainted))
            piece->config.erase("brim_type");
    }
}

json OrcaEngine::split(int object, bool to_parts)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    object_at(object);
    // Whether there is anything to split shows only while splitting: then the scene and Redo are put back.
    return rollback_on_error([&] {
        push_undo();
        ModelObject &obj = object_at(object);
        if (to_parts) {
            const size_t before = obj.volumes.size();
            for (size_t v = 0; v < obj.volumes.size(); ++v) {
                if (obj.volumes[v]->type() != ModelVolumeType::MODEL_PART)
                    continue;
                v += obj.volumes[v]->split(1, true) - 1;
            }
            if (obj.volumes.size() == before)
                throw std::runtime_error("The object consists of a single part and cannot be split");
            obj.invalidate_bounding_box();
        } else {
            ModelObjectPtrs new_objects;
            obj.split(&new_objects, true);
            if (new_objects.size() <= 1)
                throw std::runtime_error("The object consists of a single part and cannot be split");
            split_brim_ears(obj, new_objects);
            m_model->delete_object(size_t(object));
            for (ModelObject *o : new_objects)
                drop_to_bed(*o);
        }
        return commit();
    });
}

// Like ObjectList::merge(true) ("Assemble"): the given instances become the parts of one new object,
// each keeping its place on the bed; their objects lose those instances (or go when none is left).
json OrcaEngine::assemble(const Items &items)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    const Items sorted = checked_items(items);
    if (sorted.size() < 2)
        throw std::runtime_error("Select at least two objects to assemble");
    push_undo();

    ModelObject *assembly = m_model->add_object();
    assembly->name = "Assembly";
    assembly->add_instance();
    for (const auto &[o, i] : sorted) {
        const ModelObject &object = *m_model->objects[o];
        const ModelInstance &inst = *object.instances[i];
        const Transform3d &trafo = inst.get_transformation().get_matrix();
        for (const ModelVolume *volume : object.volumes) {
            ModelVolume *v = assembly->add_volume(*volume);
            v->set_transformation(trafo * v->get_matrix());
            // Object settings can't go to a part (print object options), but the filament can.
            if (object.volumes.size() > 1)
                v->config.assign_config(volume->config);
            if (!v->config.option("extruder"))
                if (const ConfigOption *opt = object.config.option("extruder"))
                    v->config.set_key_value("extruder", new ConfigOptionInt(opt->getInt()));
        }
        for (const std::string &key : object.config.keys())
            if (!assembly->config.has(key))
                assembly->config.set_key_value(key, object.config.option(key)->clone());
        if (!inst.printable)
            assembly->printable = assembly->instances[0]->printable = false;
        for (const auto &range : object.layer_config_ranges)
            assembly->layer_config_ranges.emplace(range);
        // Brim ears: to bed coordinates here, to the new object's own below.
        for (BrimPoint ear : object.brim_points) {
            ear.set_transform(trafo);
            assembly->brim_points.push_back(ear);
        }
    }
    assembly->sort_volumes(true);
    assembly->ensure_on_bed();
    assembly->center_around_origin();
    assembly->translate_instances(-assembly->origin_translation);
    assembly->origin_translation = Vec3d::Zero();
    const Transform3d to_object = assembly->instances[0]->get_transformation().get_matrix().inverse();
    for (BrimPoint &ear : assembly->brim_points)
        ear.set_transform(to_object);
    assembly->instances[0]->set_assemble_transformation(assembly->instances[0]->get_transformation());
    assembly->invalidate_bounding_box();

    for (auto it = sorted.rbegin(); it != sorted.rend(); ++it) {
        ModelObject &obj = *m_model->objects[it->first];
        if (obj.instances.size() == 1)
            m_model->delete_object(size_t(it->first));
        else
            obj.delete_instance(size_t(it->second));
    }
    return commit();
}

// ModelObject::delete_volume() folds the matrix of the last volume left into the copies, which moves the object's frame:
// the brim ears are kept in that frame, so they have to go along to stay in place.
void delete_volume_keep_ears(ModelObject &obj, size_t idx)
{
    const Transform3d left = obj.volumes.size() == 2 ? obj.volumes[1 - idx]->get_matrix() : Transform3d::Identity();
    obj.delete_volume(idx);
    for (BrimPoint &ear : obj.brim_points)
        ear.set_transform(left.inverse());
}

// Whether an edge or corner of [its] meets (or comes within [gap] of) the surface of [other], whose box is [box].
static bool touches(const indexed_triangle_set &its, const AABBMesh &other, const BoundingBoxf3 &box, double gap)
{
    BoundingBoxf3 near = box;
    near.offset(gap);
    for (const stl_triangle_vertex_indices &f : its.indices) {
        BoundingBoxf3 face;
        for (int k = 0; k < 3; ++k)
            face.merge(Vec3d(its.vertices[f[k]].cast<double>()));
        if (!face.intersects(near))
            continue;
        for (int k = 0; k < 3; ++k) {
            const Vec3d  a = its.vertices[f[k]].cast<double>(), along = its.vertices[f[(k + 1) % 3]].cast<double>() - a;
            const double length = along.norm();
            if (other.squared_distance(a) < gap * gap)
                return true;
            if (length > 0. && other.query_ray_hit(a, along / length).distance() <= length)
                return true;
        }
    }
    return false;
}

// Whether [point] lies in the material of a mesh (shells wound inward are cavities): most of three slanted rays leave it once
// more than they enter it.
static bool in_material(const Vec3d &point, const AABBMesh &mesh)
{
    int votes = 0;
    for (const Vec3d &dir : {Vec3d(0.3, 0.5, 0.8), Vec3d(-0.7, 0.2, 0.4), Vec3d(0.1, -0.6, -0.5)}) {
        const Vec3d d = dir.normalized();
        int         n = 0;
        for (const AABBMesh::hit_result &hit : mesh.query_ray_hits(point, d))
            n += hit.is_inside() ? 1 : -1;
        votes += n > 0;
    }
    return votes >= 2;
}

// MeshBoolean's difference leaves a part whole when the tool, or a shell of it, lies inside without reaching the surface.
// Those shells become cavities here, as Hollow makes them: shells wound inward.
static void cut_cavities(TriangleMesh &part, const TriangleMesh &tool)
{
    std::vector<indexed_triangle_set> solids, holes;
    for (indexed_triangle_set &shell : its_split(tool.its))
        (its_volume(shell) < 0.f ? holes : solids).push_back(std::move(shell));
    // The largest first: a smaller one inside it has nothing left to cut.
    std::stable_sort(solids.begin(), solids.end(), [](const auto &a, const auto &b) { return its_volume(a) > its_volume(b); });
    for (indexed_triangle_set &solid : solids) {
        const BoundingBoxf3 box = bounding_box(solid), around = part.bounding_box();
        if (!around.contains(box.min) || !around.contains(box.max) || its_volume(solid) <= 0.f)
            continue;
        const double   gap = 1e-5 * around.size().norm();
        const AABBMesh part_mesh(part.its), solid_mesh(solid);
        if (touches(solid, part_mesh, around, gap) || touches(part.its, solid_mesh, box, gap) ||
            !in_material(solid.vertices.front().cast<double>(), part_mesh))
            continue;
        indexed_triangle_set out;
        // What the part has inside the new cavity, a smaller cavity say, goes; what a hole of the tool spares stays.
        const auto cut_away = [&](const indexed_triangle_set &shell) {
            const Vec3d at = shell.vertices.front().cast<double>();
            return in_material(at, solid_mesh) &&
                   std::none_of(holes.begin(), holes.end(), [&](indexed_triangle_set hole) { its_flip_triangles(hole); return in_material(at, AABBMesh(hole)); });
        };
        for (const indexed_triangle_set &shell : its_split(part.its))
            if (!cut_away(shell))
                its_merge(out, shell);
        for (indexed_triangle_set hole : holes)
            if (in_material(hole.vertices.front().cast<double>(), solid_mesh)) {
                its_flip_triangles(hole);
                its_merge(out, hole);
            }
        its_flip_triangles(solid);
        its_merge(out, solid);
        part = TriangleMesh(std::move(out));
    }
}

// Whether two meshes of one part are the same solid: a boolean that cut nothing gives the faces it got.
static bool same_solid(const TriangleMesh &a, const TriangleMesh &b)
{
    const auto measure = [](const TriangleMesh &mesh) {
        indexed_triangle_set its = mesh.its;
        its_remove_degenerate_faces(its);
        return std::make_pair(its.indices.size(), std::abs(double(its_volume(its))));
    };
    const auto [faces_a, volume_a] = measure(a);
    const auto [faces_b, volume_b] = measure(b);
    return faces_a == faces_b && std::abs(volume_a - volume_b) <= 1e-6 * volume_a;
}

// GLGizmoMeshBoolean's Union / Difference / Intersection of two parts of one object. The
// result replaces part `src`; `tool` goes too unless kept (Union always removes it).
json OrcaEngine::mesh_boolean(int object, int src, int tool, const std::string &op, bool keep_tool)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    const int n = int(obj.volumes.size());
    if (src < 0 || src >= n || tool < 0 || tool >= n || src == tool)
        throw std::runtime_error("Pick two different parts");
    if (!obj.volumes[src]->is_model_part() || !obj.volumes[tool]->is_model_part())
        throw std::runtime_error("Booleans work on parts, not on modifiers");
    if (op != "union" && op != "difference" && op != "intersection")
        throw std::runtime_error("Unknown boolean operation");

    const ModelVolume *src_vol = obj.volumes[src];
    const ModelVolume *tool_vol = obj.volumes[tool];
    // A mirrored part keeps its faces outward (true): with an inside-out tool, a difference left only what it should cut away.
    TriangleMesh src_mesh = src_vol->mesh();
    src_mesh.transform(src_vol->get_matrix(), true);
    TriangleMesh tool_mesh = tool_vol->mesh();
    tool_mesh.transform(tool_vol->get_matrix(), true);
    // The gizmo's operations: mcut alone keeps a shell that lies inside the tool, adds the tool again for every shell it
    // doesn't reach, and finds no intersection when one part lies inside the other.
    for (TriangleMesh *m : {&src_mesh, &tool_mesh})
        MeshBoolean::ops::normalize_input(*m);
    std::optional<TriangleMesh> mesh = op == "union" ? MeshBoolean::ops::union_all({src_mesh, tool_mesh}) :
                                       op == "intersection" ? MeshBoolean::ops::intersect_all({src_mesh, tool_mesh}) :
                                                              MeshBoolean::ops::subtract_each({src_mesh}, {tool_mesh}).front();
    if (!mesh || mesh->empty())
        throw std::runtime_error("The boolean operation failed or left nothing. The parts may not overlap, or a mesh is not closed; try Repair first.");

    if (op == "difference") {
        cut_cavities(*mesh, tool_mesh);
        // Unlike the gizmo, which then takes the tool away and leaves the part as it was.
        if (same_solid(src_mesh, *mesh))
            throw std::runtime_error("Nothing was cut: the second part lies outside the first or only touches it, or a mesh is not closed (try Repair first).");
    }

    // VolumeInfo::save_painting: painting moved into object coordinates like the meshes.
    auto painting = [](const ModelVolume *v) {
        auto saved = v->save_painting();
        if (saved)
            saved->transform(v->get_matrix());
        return saved;
    };
    std::vector<std::optional<TriangleSelector::SavedPainting>> paintings{painting(src_vol)};
    if (op != "difference")
        paintings.push_back(painting(tool_vol));

    push_undo();
    const bool sinking = obj.min_z() < SINKING_Z_THRESHOLD;
    // add_volume centres the mesh and sets the offset to match, so the result stays in place.
    // (The gizmo then sets the old part's offset, which shifts a union with a part off to one side.)
    ModelVolume *result = obj.add_volume(std::move(*mesh));
    for (const auto &saved : paintings)
        result->restore_painting(saved, true);
    result->name = src_vol->name + " - " + op;
    result->set_new_unique_id();
    result->config.apply(src_vol->config);
    result->set_type(src_vol->type());
    result->set_material_id(src_vol->material_id());

    // Delete the larger index first so the other stays valid.
    std::vector<int> gone{src};
    if (op == "union" || !keep_tool)
        gone.push_back(tool);
    std::sort(gone.rbegin(), gone.rend());
    for (int v : gone)
        delete_volume_keep_ears(obj, size_t(v));
    obj.invalidate_bounding_box();
    if (!sinking)
        drop_to_bed(obj);
    return commit();
}

json OrcaEngine::cut(int object, int instance, double z, bool keep_upper, bool keep_lower, bool flip_upper, bool float_upper, double rot_x, double rot_y, double rot_z,
                      double shift_x, double shift_y)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    if (instance < 0 || instance >= int(obj.instances.size()))
        throw std::runtime_error("Invalid instance");
    if (!keep_upper && !keep_lower)
        throw std::runtime_error("Keep at least one part");
    const BoundingBoxf3 bb = obj.instance_bounding_box(size_t(instance));
    // The plane goes through the box's middle (x, y) moved by (shift_x, shift_y) at height z, turned by rot_deg (Euler, as an
    // instance rotation); the shift is how an upright plane moves.
    const Vec3d center = bb.center();
    const Vec3d plane_point(center.x() + shift_x, center.y() + shift_y, z);
    const Transform3d plane_rotation = Geometry::rotation_transform(Vec3d(Geometry::deg2rad(rot_x), Geometry::deg2rad(rot_y), Geometry::deg2rad(rot_z)));
    const Vec3d plane_normal = plane_rotation.linear() * Vec3d::UnitZ();
    bool above = false, below = false;
    for (int i = 0; i < 8; ++i) {
        const Vec3d corner((i & 1) ? bb.max.x() : bb.min.x(), (i & 2) ? bb.max.y() : bb.min.y(), (i & 4) ? bb.max.z() : bb.min.z());
        const double side = plane_normal.dot(corner - plane_point);
        above = above || side > 1e-4;
        below = below || side < -1e-4;
    }
    if (!above || !below)
        throw std::runtime_error("The cut plane must pass through the object");

    // enum_bitmask's operator|= does not compile (unused upstream), so combine with operator|.
    // KeepPaint: without it the cut discards colour / support / seam painting (desktop app_config keep_painting, default on).
    ModelObjectCutAttributes attributes = (flip_upper ? ModelObjectCutAttribute::FlipUpper : ModelObjectCutAttribute::PlaceOnCutUpper) | ModelObjectCutAttribute::KeepPaint;
    if (keep_upper)
        attributes = attributes | ModelObjectCutAttribute::KeepUpper;
    if (keep_lower)
        attributes = attributes | ModelObjectCutAttribute::KeepLower;

    // Like GLGizmoCut::get_cut_matrix: the plane is given relative to the instance offset.
    const Vec3d offset = obj.instances[size_t(instance)]->get_offset();
    Cut cutter(&obj, instance, Geometry::translation_transform(plane_point - offset) * plane_rotation, attributes);
    const ModelObjectPtrs &parts = cutter.perform_with_plane();
    if (parts.empty())
        throw std::runtime_error("The cut left nothing");
    push_undo(); // after the cut (it works on its own copy): a failed one must not leave an empty undo step
    const Transform3d baked = obj.instances[size_t(instance)]->get_transformation().get_matrix_no_offset();
    // The other copies are cut too: the pieces of each stay on its plate, instead of all coming to this one's.
    const int plate = std::max(0, plate_at(obj.instance_bounding_box(size_t(instance)).center(), m_plates.size(), bed_rect()));
    std::vector<int> plate_of_copy;
    for (size_t i = 0; i < obj.instances.size(); ++i) {
        const int own = plate_at(obj.instance_bounding_box(i).center(), m_plates.size(), bed_rect());
        plate_of_copy.push_back(own >= 0 ? own : plate);
    }

    std::map<int, std::vector<std::pair<ModelObject *, size_t>>> added; // by plate
    // The upper part comes first in the result (Cut::post_process).
    bool first = true;
    for (const ModelObject *part : parts) {
        ModelObject *copy = m_model->add_object(*part);
        // Like the desktop's per-object auto drop: ensure_on_bed() leaves an object without it where it is
        // (upstream moved the flag from the instance to the object).
        if (first && keep_upper && float_upper)
            copy->auto_drop = false;
        first = false;
        drop_to_bed(*copy);
        // The cut puts the copy's turn and size into the meshes, so the ears, kept in the object's frame, take them too.
        for (BrimPoint &ear : copy->brim_points)
            ear.set_transform(baked);
        for (size_t i = 0; i < copy->instances.size(); ++i)
            added[plate_of_copy[i]].emplace_back(copy, i);
    }
    m_model->delete_object(size_t(object));
    for (auto &[p, list] : added)
        arrange_plate(p, &list);
    return commit();
}

// A new mesh with other faces: the painting (stored by face index) moves onto them, as GLGizmoSimplify::apply_simplify does.
static void set_mesh_keep_painting(ModelVolume &vol, indexed_triangle_set &&its)
{
    const auto saved = vol.save_painting();
    vol.set_mesh(std::move(its));
    vol.restore_painting(saved);
}

json OrcaEngine::simplify(int object, double ratio)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    if (ratio <= 0. || ratio >= 1.)
        throw std::runtime_error("The ratio must be between 0 and 1");
    push_undo();
    for (ModelVolume *vol : obj.volumes) {
        if (!vol->is_model_part())
            continue;
        indexed_triangle_set its = vol->mesh().its;
        const uint32_t target = std::max<uint32_t>(4, uint32_t(its.indices.size() * ratio));
        its_quadric_edge_collapse(its, target);
        set_mesh_keep_painting(*vol, std::move(its));
        vol->calculate_convex_hull();
        vol->invalidate_convex_hull_2d();
    }
    obj.invalidate_bounding_box();
    drop_to_bed(obj);
    return commit();
}

json OrcaEngine::repair(int object)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    int fixed = 0;
    std::vector<indexed_triangle_set> meshes;
    for (const ModelVolume *vol : obj.volumes) {
        indexed_triangle_set &its = meshes.emplace_back(vol->mesh().its);
        fixed += its_merge_vertices(its);
        fixed += its_remove_degenerate_faces(its);
        fixed += its_compactify_vertices(its);
    }
    if (fixed == 0) // before push_undo: no undo step for nothing
        throw std::runtime_error("Nothing to repair. Repair joins duplicate points and removes zero-area faces; it does not close holes.");
    push_undo();
    for (size_t i = 0; i < meshes.size(); ++i) {
        ModelVolume *vol = obj.volumes[i];
        indexed_triangle_set &its = meshes[i];
        if (its.indices.size() != vol->mesh().its.indices.size())
            set_mesh_keep_painting(*vol, std::move(its));
        else // same faces in the same order: the painting stays as it is
            vol->set_mesh(std::move(its));
        vol->calculate_convex_hull();
        vol->invalidate_convex_hull_2d();
    }
    obj.invalidate_bounding_box();
    json out = commit();
    out["repaired"] = fixed;
    return out;
}

// Painted area of a part in mm2 with [frame] applied: supports, seams, colours, fuzzy skin.
static std::array<double, 4> painted_area(const ModelVolume &vol, const Transform3d &frame)
{
    std::array<double, 4> area{};
    const std::array<const FacetsAnnotation *, 4> kinds{&vol.supported_facets, &vol.seam_facets, &vol.mmu_segmentation_facets, &vol.fuzzy_skin_facets};
    for (size_t k = 0; k < kinds.size(); ++k) {
        if (kinds[k]->empty())
            continue;
        const std::vector<bool> &states = kinds[k]->get_data().used_states;
        for (size_t state = 1; state < states.size(); ++state) {
            if (!states[state])
                continue;
            const indexed_triangle_set its = kinds[k]->get_facets(vol, EnforcerBlockerType(state));
            for (const stl_triangle_vertex_indices &f : its.indices) {
                const Vec3d a = frame * its.vertices[f[0]].cast<double>();
                area[k] += 0.5 * (frame * its.vertices[f[1]].cast<double>() - a).cross(frame * its.vertices[f[2]].cast<double>() - a).norm();
            }
        }
    }
    return area;
}

// [saved] where it covers the most of [target] ([saved] is in the coordinates of [target]'s mesh plus its init shift): as it
// is, or gone along with the sides of a mesh that grew or shrank. [target]'s own painting is only used to try.
// [lost]: some of it finds no surface anywhere.
static TriangleSelector::SavedPainting painting_followed(const TriangleSelector::SavedPainting &saved, ModelVolume &target, bool &lost)
{
    auto box_of = [](const BoundingBoxf3 &b, const Vec3d &shift) {
        const Vec3d lo = b.min + shift, hi = b.max + shift;
        return paintfollow::Box{{lo.x(), lo.y(), lo.z()}, {hi.x(), hi.y(), hi.z()}};
    };
    const paintfollow::Box from = box_of(saved.mesh.bounding_box(), Vec3d::Zero());
    const paintfollow::Box to   = box_of(target.mesh().bounding_box(), target.mesh().get_init_shift());
    std::vector<indexed_triangle_set> tries;
    for (const unsigned axes : paintfollow::axes_to_try(from, to)) {
        indexed_triangle_set &its = tries.emplace_back(saved.mesh.its);
        paintfollow::move_sides(its.vertices, from, to, axes);
    }
    if (tries.size() > 1) { // as a whole with its upper corner: a plate and what stands on it both go up
        const Vec3f by(float(to.max[0] - from.max[0]), float(to.max[1] - from.max[1]), float(to.max[2] - from.max[2]));
        indexed_triangle_set &its = tries.emplace_back(saved.mesh.its);
        for (stl_vertex &v : its.vertices)
            v += by;
    }
    TriangleSelector::SavedPainting best = saved;
    double                          most = -1.;
    lost = true;
    for (indexed_triangle_set &its : tries) {
        TriangleSelector::SavedPainting moved = saved;
        moved.mesh = TriangleMesh(std::move(its));
        Model        model;
        ModelVolume *source = model.add_object()->add_volume(TriangleMesh(moved.mesh), ModelVolumeType::MODEL_PART, false);
        source->supported_facets.set_data(TriangleSelector::TriangleSplittingData(moved.supported));
        source->seam_facets.set_data(TriangleSelector::TriangleSplittingData(moved.seam));
        source->mmu_segmentation_facets.set_data(TriangleSelector::TriangleSplittingData(moved.mmu));
        source->fuzzy_skin_facets.set_data(TriangleSelector::TriangleSplittingData(moved.fuzzy));
        target.restore_painting(moved);
        const auto was = painted_area(*source, Transform3d::Identity()), now = painted_area(target, Transform3d::Identity());
        double     kept = 0., sum = 0.;
        bool       all  = true;
        for (size_t k = 0; k < was.size(); ++k) {
            kept += std::min(now[k], was[k]);
            sum += was[k];
            all = all && now[k] >= 0.99 * was[k];
        }
        if (const double part = sum > 0. ? kept / sum : 0.; part > most || all) {
            most = part;
            best = std::move(moved);
        }
        if (all) {
            lost = false;
            break;
        }
    }
    return best;
}

// Like Plater::priv::replace_volume_with_stl with "keep_painting" on.
json OrcaEngine::replace_mesh(int object, const std::string &path, const std::string &module, const std::string &paint)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    const auto old_it = std::find_if(obj.volumes.begin(), obj.volumes.end(), [](const ModelVolume *v) { return v->is_model_part(); });
    if (old_it == obj.volumes.end())
        throw std::runtime_error("The object has no part to replace");

    Model loaded = read_model_file(path, nullptr, nullptr, true);
    if (loaded.objects.size() != 1 || loaded.objects.front()->volumes.size() != 1)
        throw std::runtime_error("Unable to replace with more than one volume");
    loaded.objects.front()->center_around_origin();
    ModelVolume &source = *loaded.objects.front()->volumes.front();
    // Both meshes are centred: how far the new one's middle lies from the old one's, in the file's coordinates.
    const Vec3d moved = source.source.mesh_offset - (*old_it)->source.mesh_offset;
    auto        saved = (*old_it)->save_painting();
    if (saved) {
        // restore_painting() adds the init shift to the new mesh. Without [moved] the painting slid by it on a design that grew.
        saved->mesh.transform(Geometry::translation_transform(source.mesh().get_init_shift() - moved));
        bool lost = false;
        saved = painting_followed(*saved, source, lost);
        source.reset_extra_facets();
        if (lost && paint == "ask")
            return {{"paint_lost", true}};
    }

    push_undo();
    const size_t old_idx = size_t(old_it - obj.volumes.begin());
    ModelVolume *old_volume = obj.volumes[old_idx];
    const bool sinking = obj.min_z() < SINKING_Z_THRESHOLD;
    ModelVolume *new_volume = obj.add_volume(source);
    new_volume->set_new_unique_id();
    new_volume->name = old_volume->name;
    new_volume->config.apply(old_volume->config);
    new_volume->set_type(old_volume->type());
    new_volume->set_material_id(old_volume->material_id());
    new_volume->set_transformation(old_volume->get_transformation());
    new_volume->translate(new_volume->get_transformation().get_matrix_no_offset() * moved);
    if (saved)
        new_volume->restore_painting(saved);
    std::swap(obj.volumes[old_idx], obj.volumes.back());
    delete_volume_keep_ears(obj, obj.volumes.size() - 1);
    if (!module.empty())
        obj.module_name = module;
    obj.invalidate_bounding_box();
    if (!sinking)
        drop_to_bed(obj);
    return commit();
}

// A row-major 4x4 matrix.
static Transform3d matrix_of(const std::array<double, 16> &values)
{
    Transform3d m = Transform3d::Identity();
    for (int r = 0; r < 4; ++r)
        for (int c = 0; c < 4; ++c)
            m(r, c) = values[size_t(r * 4 + c)];
    return m;
}

// The painting of [obj]'s parts on [mesh] (in the object's coordinates), as an object of its own; null when nothing is painted.
// [lost]: some of it found no surface there.
static std::unique_ptr<Model> painting_on(const ModelObject &obj, const TriangleMesh &mesh, bool &lost)
{
    std::vector<TriangleSelector::SavedPainting> saved;
    std::array<double, 4> was{};
    BoundingBoxf3 box;
    for (const ModelVolume *vol : obj.volumes) {
        if (!vol->is_model_part())
            continue;
        box.merge(vol->mesh().transformed_bounding_box(vol->get_matrix()));
        if (auto painting = vol->save_painting()) {
            const auto area = painted_area(*vol, vol->get_matrix());
            for (size_t k = 0; k < was.size(); ++k)
                was[k] += area[k];
            painting->transform(vol->get_matrix());
            saved.push_back(std::move(*painting));
        }
    }
    if (saved.empty())
        return nullptr;
    // A project's design may lie elsewhere in its object than the code puts it (loading centres the parts): then the middles match.
    std::vector<Vec3d> shifts{Vec3d::Zero()};
    if (const Vec3d apart = mesh.bounding_box().center() - box.center(); apart.norm() > 1e-3)
        shifts.push_back(apart);
    std::unique_ptr<Model> best;
    double                 most = -1.;
    for (const Vec3d &shift : shifts) {
        auto         model = std::make_unique<Model>();
        ModelVolume *vol   = model->add_object()->add_volume(TriangleMesh(mesh), ModelVolumeType::MODEL_PART, false);
        for (TriangleSelector::SavedPainting painting : saved) {
            painting.transform(Geometry::translation_transform(shift));
            vol->restore_painting(painting, true);
        }
        const auto now = painted_area(*vol, Transform3d::Identity());
        double     sum = 0.;
        bool       all = true;
        for (size_t k = 0; k < now.size(); ++k) {
            sum += std::min(now[k], was[k]);
            all = all && now[k] >= 0.99 * was[k];
        }
        if (sum > most) {
            most = sum;
            best = std::move(model);
            lost = !all;
        }
    }
    return best;
}

json OrcaEngine::set_volumes(int object, const std::vector<VolumeSpec> &specs, bool keep_center, const std::string &paint)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    // Everything is loaded and checked before the object changes, so a bad entry leaves it as it was.
    std::map<std::string, TriangleMesh> loaded;
    std::vector<const VolumeSpec *> used;
    bool has_part = false;
    for (const VolumeSpec &s : specs) {
        const ModelVolumeType vtype = volume_type_from_code(s.type);
        if (s.keep >= int(obj.volumes.size()) || s.anchor >= int(obj.volumes.size()))
            throw std::runtime_error("Invalid volume");
        if (s.keep < 0 && !loaded.count(s.stl)) {
            TriangleMesh mesh;
            // OpenSCAD writes no file (or an empty one) for an empty shape, e.g. blank text.
            if (std::ifstream probe(s.stl, std::ios::binary | std::ios::ate); probe && probe.tellg() > 0) {
                Model m = Model::read_from_file(s.stl, nullptr, nullptr, LoadStrategy::LoadModel);
                // The loader centres the mesh into the volume offset: bake it back into the piece's own frame.
                for (const ModelObject *o : m.objects)
                    for (const ModelVolume *v : o->volumes) {
                        TriangleMesh part = v->mesh();
                        part.transform(v->get_matrix());
                        mesh.merge(part);
                    }
            }
            loaded.emplace(s.stl, std::move(mesh));
        }
        if ((s.keep >= 0 ? obj.volumes[s.keep]->mesh() : loaded.at(s.stl)).empty())
            continue; // e.g. blank text
        used.push_back(&s);
        has_part |= vtype == ModelVolumeType::MODEL_PART;
    }
    if (!has_part)
        throw std::runtime_error("The design has no solid shape");
    std::map<const VolumeSpec *, std::unique_ptr<Model>> paintings;
    if (!paint.empty())
        for (const VolumeSpec *s : used) {
            if (s->keep >= 0 || volume_type_from_code(s->type) != ModelVolumeType::MODEL_PART)
                continue;
            TriangleMesh mesh = loaded.at(s->stl);
            mesh.transform(matrix_of(s->matrix));
            bool lost = false;
            paintings[s] = painting_on(obj, mesh, lost);
            if (lost && paint == "ask")
                return {{"paint_lost", true}};
        }

    push_undo();
    const bool   sinking    = obj.min_z() < SINKING_Z_THRESHOLD;
    // Box of some volumes as placed by the first copy.
    auto placed_box = [&obj](const std::vector<const ModelVolume *> &vols) {
        BoundingBoxf3 box;
        for (const ModelVolume *v : vols)
            box.merge(v->mesh().transformed_bounding_box(obj.instances.front()->get_matrix() * v->get_matrix()));
        return box;
    };
    // Unchanged pieces pin the design in place (the old volumes' frame may differ, e.g. after a 3MF reload).
    std::vector<const ModelVolume *> old_anchors, new_anchors;
    for (const VolumeSpec *s : used)
        if (s->anchor >= 0)
            old_anchors.push_back(obj.volumes[s->anchor]);
    const Vec3d  old_center = old_anchors.empty() ? obj.instance_bounding_box(0).center() : placed_box(old_anchors).center();
    const auto   first_part = std::find_if(obj.volumes.begin(), obj.volumes.end(), [](const ModelVolume *v) { return v->is_model_part(); });
    // New pieces take the first part's settings (filament etc.), as replace_mesh does.
    const DynamicPrintConfig part_config = first_part != obj.volumes.end() ? (*first_part)->config.get() : DynamicPrintConfig();
    const size_t old_count = obj.volumes.size();
    std::map<std::string, const ModelVolume *> shared; // repeats of one STL share its mesh
    for (const VolumeSpec *s : used) {
        const ModelVolumeType vtype = volume_type_from_code(s->type);
        ModelVolume *vol;
        if (s->keep >= 0) {
            // A type the app has no code of its own for (painted and seam modifiers count as modifiers) stays what it is.
            vol = obj.add_volume(*obj.volumes[s->keep], volume_type_code(obj.volumes[s->keep]->type()) == s->type ? ModelVolumeType::INVALID : vtype);
        } else if (auto it = shared.find(s->stl); it != shared.end()) {
            vol = obj.add_volume_with_shared_mesh(*it->second, vtype);
            // It comes without convex hull (null, get_convex_hull() would crash): as the 3MF loader does (bbs_3mf.cpp:5240).
            vol->calculate_convex_hull();
            vol->config.apply(part_config);
        } else {
            // Not centred: the piece's own frame stays the mesh frame, so `matrix` applies as given.
            vol = obj.add_volume(TriangleMesh(loaded.at(s->stl)), vtype, false);
            vol->config.apply(part_config);
            shared.emplace(s->stl, vol);
        }
        vol->set_new_unique_id();
        if (!s->own_matrix)
            vol->set_transformation(Geometry::Transformation(matrix_of(s->matrix)));
        if (const auto it = paintings.find(s); it != paintings.end() && it->second) {
            // The same faces in the same order.
            const ModelVolume &painted = *it->second->objects.front()->volumes.front();
            vol->supported_facets.assign(painted.supported_facets);
            vol->seam_facets.assign(painted.seam_facets);
            vol->mmu_segmentation_facets.assign(painted.mmu_segmentation_facets);
            vol->fuzzy_skin_facets.assign(painted.fuzzy_skin_facets);
        }
        if (!s->name.empty())
            vol->name = s->name;
        // The shape's own filament (Build workspace), or none: the part then prints with the object's.
        if (s->extruder > 0)
            vol->config.set_key_value("extruder", new ConfigOptionInt(s->extruder));
        else if (s->extruder == 0)
            vol->config.erase("extruder");
        if (s->anchor >= 0)
            new_anchors.push_back(vol);
    }
    // Not ModelObject::delete_volume: with one volume left it folds the volume matrix into the instances, and
    // the volume matrices must stay the design pose (the instance is the print pose).
    for (size_t i = 0; i < old_count; ++i)
        delete obj.volumes[i];
    obj.volumes.erase(obj.volumes.begin(), obj.volumes.begin() + ptrdiff_t(old_count));
    obj.invalidate_bounding_box();
    if (keep_center) {
        const Vec3d shift = old_center - (new_anchors.empty() ? obj.instance_bounding_box(0).center() : placed_box(new_anchors).center());
        for (ModelInstance *inst : obj.instances)
            inst->set_offset(inst->get_offset() + Vec3d(shift.x(), shift.y(), 0.));
        obj.invalidate_bounding_box();
    }
    if (!sinking)
        drop_to_bed(obj);
    return commit();
}

json OrcaEngine::set_build_object(int object)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    if (object >= 0)
        object_at(object);
    const int old = std::exchange(m_build_object, object);
    try {
        return commit();
    } catch (...) {
        m_build_object = old;
        throw;
    }
}

std::optional<std::array<double, 3>> OrcaEngine::design_offset(size_t object, size_t instance) const
{
    if (int(object) != m_build_object)
        return std::nullopt;
    // Design pose: the print pose's turn, scale and mirror left out, bottom on the bed, at the copy's X/Y.
    const ModelObject  &obj = *m_model->objects[object];
    const BoundingBoxf3 box = design_box(obj);
    const Vec3d         off = obj.instances[instance]->get_offset();
    return std::array<double, 3>{off.x(), off.y(), box.defined ? -box.min.z() : off.z()};
}

json OrcaEngine::set_object_module(int object, const std::string &module, bool undo)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    if (undo)
        push_undo();
    const std::string old = std::exchange(obj.module_name, module);
    try {
        return commit();
    } catch (...) {
        object_at(object).module_name = old; // without an undo step nothing was taken back
        throw;
    }
}

json OrcaEngine::add_volume(int object, int type, const std::string &shape, const std::array<double, 3> &size,
                            const std::array<double, 3> &position)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    const ModelVolumeType vtype = volume_type_from_code(type);
    const Vec3d s(std::max(0.1, size[0]), std::max(0.1, size[1]), std::max(0.1, size[2]));
    push_undo();

    TriangleMesh mesh;
    if (shape == "cylinder")
        mesh = make_cylinder(s.x() / 2., s.z());
    else if (shape == "sphere")
        mesh = TriangleMesh(its_make_sphere(s.x() / 2., 2. * M_PI / 90.));
    else
        mesh = make_cube(s.x(), s.y(), s.z());

    const BoundingBoxf3 raw_bb = obj.raw_mesh_bounding_box();
    const BoundingBoxf3 inst_bb = obj.instance_bounding_box(0);
    const Vec3d mesh_size = mesh.bounding_box().size();
    ModelVolume *vol = obj.add_volume(std::move(mesh), vtype); // centres the geometry
    Vec3d pos(position[0], position[1], position[2]);
    if (!std::isfinite(pos.x())) {
        if (vtype == ModelVolumeType::MODEL_PART) {
            // ObjectList::load_generic_subobject: a new part sits beside the object (+X), on the bed.
            const Geometry::Transformation &it = obj.instances[0]->get_transformation();
            const Vec3d world = Vec3d(inst_bb.max.x(), inst_bb.min.y(), inst_bb.min.z()) + 0.5 * mesh_size - it.get_offset();
            vol->set_transformation(it.get_matrix_no_offset().inverse());
            pos = it.get_matrix_no_offset().inverse() * world;
        } else {
            // Default: middle of the object, in object coordinates.
            pos = raw_bb.center();
        }
    }
    vol->set_offset(pos);
    switch (vtype) {
    case ModelVolumeType::SUPPORT_BLOCKER: vol->name = "Support blocker"; break;
    case ModelVolumeType::SUPPORT_ENFORCER: vol->name = "Support enforcer"; break;
    case ModelVolumeType::NEGATIVE_VOLUME: vol->name = "Negative volume"; break;
    case ModelVolumeType::MODEL_PART: vol->name = "Part " + std::to_string(obj.volumes.size()); break;
    default: vol->name = "Modifier"; break;
    }
    obj.invalidate_bounding_box();
    return commit();
}

json OrcaEngine::delete_volume(int object, int volume)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    if (volume < 0 || volume >= int(obj.volumes.size()))
        throw std::runtime_error("Invalid volume");
    size_t parts = 0;
    for (const ModelVolume *v : obj.volumes)
        parts += v->is_model_part();
    if (obj.volumes[volume]->is_model_part() && parts <= 1)
        throw std::runtime_error("The last part of an object cannot be deleted");
    push_undo();
    delete_volume_keep_ears(obj, size_t(volume));
    obj.invalidate_bounding_box();
    drop_to_bed(obj);
    return commit();
}

json OrcaEngine::set_object_setting(const std::vector<int> &objects, int volume, const std::string &key, const json &value)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    if (objects.empty() || (objects.size() > 1 && volume >= 0))
        throw std::runtime_error("Invalid object");
    for (int object : objects)
        if (volume >= int(object_at(object).volumes.size()))
            throw std::runtime_error("Invalid volume");
    if (print_config_def.get(key) == nullptr)
        throw std::runtime_error("Unknown setting: " + key);
    const std::string str = value.is_string() ? value.get<std::string>() : value.is_boolean() ? (value.get<bool>() ? "1" : "0") : value.dump();
    if (!value.is_null()) {
        // Checked once up front, so a bad value changes none of the objects.
        DynamicPrintConfig probe;
        ConfigSubstitutionContext ctx(ForwardCompatibilitySubstitutionRule::Disable);
        try {
            probe.set_deserialize(key, str, ctx);
        } catch (const std::exception &ex) {
            throw std::runtime_error("Invalid value for " + key + ": " + ex.what());
        }
    }
    push_undo();
    for (int object : objects) {
        ModelObject &obj = *m_model->objects[object];
        ModelConfig &config = volume < 0 ? static_cast<ModelConfig &>(obj.config) : obj.volumes[volume]->config;
        if (value.is_null()) {
            config.erase(key);
        } else {
            ConfigSubstitutionContext ctx(ForwardCompatibilitySubstitutionRule::Disable);
            config.set_deserialize(key, str, ctx);
            // As on the desktop (GUI_ObjectList.cpp set_extruder_for_items): the parts follow the object's new filament.
            if (volume < 0 && key == "extruder")
                for (ModelVolume *part : obj.volumes)
                    if (part->is_model_part() && part->config.has("extruder"))
                        part->config.erase("extruder");
        }
    }
    return commit();
}

json OrcaEngine::add_plate()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    require_printer();
    if (m_plates.size() >= MAX_PLATES)
        throw std::runtime_error("Maximum number of plates reached");
    push_undo();
    const size_t old_count = m_plates.size();
    m_plates.push_back({});
    relayout(old_count, m_layout_rect);
    // Objects outside every plate (an import with more than fit, or left beside the grid): the new
    // plate takes the one nearest to it, instead of appearing at a grid spot that may hold none. A
    // floater that already lies in the new plate's spot keeps it alone (no overlap at the centre).
    const std::array<double, 4> rect = bed_rect();
    const int plate = int(m_plates.size()) - 1;
    const auto origin = plate_origin(plate);
    const Vec2d centre(origin[0] + (rect[0] + rect[2]) / 2, origin[1] + (rect[1] + rect[3]) / 2);
    ModelInstance *nearest = nullptr;
    Vec2d nearest_centre;
    bool occupied = false;
    for (ModelObject *obj : m_model->objects)
        for (size_t i = 0; i < obj->instances.size(); ++i) {
            const Vec3d c = obj->instance_bounding_box(i).center();
            const int at = plate_of(*obj, i);
            occupied |= at == plate;
            if (at >= 0)
                continue;
            if (!nearest || (c.head<2>() - centre).squaredNorm() < (nearest_centre - centre).squaredNorm()) {
                nearest = obj->instances[i];
                nearest_centre = c.head<2>();
            }
        }
    if (nearest && !occupied) {
        nearest->set_offset(nearest->get_offset() + Vec3d(centre.x() - nearest_centre.x(), centre.y() - nearest_centre.y(), 0.));
        nearest->get_object()->invalidate_bounding_box();
    }
    return commit();
}

json OrcaEngine::delete_plates(std::vector<int> plates)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    std::sort(plates.begin(), plates.end());
    plates.erase(std::unique(plates.begin(), plates.end()), plates.end());
    if (plates.empty() || plates.front() < 0 || plates.back() >= int(m_plates.size()) || plates.size() >= m_plates.size())
        throw std::runtime_error("This plate cannot be deleted");
    push_undo();
    const size_t old_count = m_plates.size();
    for (auto it = plates.rbegin(); it != plates.rend(); ++it)
        m_plates.erase(m_plates.begin() + *it);
    // The layer pauses / filament changes are keyed by plate index: those of the deleted plates go, the
    // rest follow their plate.
    std::map<int, CustomGCode::Info> gcodes;
    for (const auto &[p, info] : m_model->plates_custom_gcodes) {
        const auto it = std::lower_bound(plates.begin(), plates.end(), p);
        if (p >= 0 && p < int(old_count) && (it == plates.end() || *it != p))
            gcodes[p - int(it - plates.begin())] = info;
    }
    m_model->plates_custom_gcodes = std::move(gcodes);
    // Like the desktop (PartPlateList::delete_plate), a deleted plate's objects stay: they move off
    // the grid as floaters (into the free grid spots after the last plate, one spot per plate, skipping
    // spots other floaters already use), and the plates after it close the gap.
    const std::array<double, 4> rect = bed_rect();
    std::vector<Vec3d> floaters;
    for (const ModelObject *obj : m_model->objects)
        for (size_t i = 0; i < obj->instances.size(); ++i)
            if (plate_at(obj->instance_bounding_box(i).center(), old_count, m_layout_rect) < 0)
                floaters.push_back(obj->instance_bounding_box(i).center());
    std::vector<int> spots;
    for (int s = int(m_plates.size()); spots.size() < plates.size(); ++s) {
        const auto o = origin_of(s, m_plates.size(), rect);
        if (std::none_of(floaters.begin(), floaters.end(), [&](const Vec3d &c) {
                return c.x() >= o[0] + rect[0] && c.x() <= o[0] + rect[2] && c.y() >= o[1] + rect[1] && c.y() <= o[1] + rect[3];
            }))
            spots.push_back(s);
    }
    relayout(old_count, m_layout_rect, [&plates, &spots](int p) {
        const auto it = std::lower_bound(plates.begin(), plates.end(), p);
        const int k = int(it - plates.begin());
        return it != plates.end() && *it == p ? spots[k] : p - k;
    });
    return commit();
}

json OrcaEngine::set_plate_bed_type(int plate, const std::string &bed_type)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    if (plate < 0 || plate >= int(m_plates.size()))
        throw std::runtime_error("Invalid plate");
    push_undo();
    m_plates[plate].bed_type = bed_type;
    return commit();
}

json OrcaEngine::remove_filaments(const std::vector<int> &slots, const std::vector<int> &ids, int count,
                                  const std::vector<std::pair<int, std::string>> &modules)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    if (slots.empty() || slots.size() != ids.size() || int(slots.size()) >= count)
        throw std::runtime_error("Invalid filament slots");
    for (size_t i = 0; i < slots.size(); ++i)
        if (slots[i] < 0 || slots[i] >= count - int(i))
            throw std::runtime_error("Invalid filament slot");
    for (const auto &[object, module] : modules)
        object_at(object);
    push_undo(); // after the checks: a bad call must not leave an empty undo step
    filamentslots::renumber_model<EnforcerBlockerStateMap>(*m_model, slots, count, CustomGCode::ToolChange);
    for (const auto &[object, module] : modules)
        object_at(object).module_name = module;
    m_removed_slots.insert(m_removed_slots.end(), ids.begin(), ids.end());
    return commit();
}

std::vector<undoplates::Copies> OrcaEngine::copies_by_plate() const
{
    std::vector<undoplates::Copies> plates(m_plates.size());
    for (size_t oi = 0; oi < m_model->objects.size(); ++oi)
        for (size_t ii = 0; ii < m_model->objects[oi]->instances.size(); ++ii)
            if (const int plate = plate_of(*m_model->objects[oi], ii); plate >= 0)
                plates[plate].emplace_back(oi, ii);
    return plates;
}

json OrcaEngine::commit_step(const Model &was, const std::vector<undoplates::Copies> &was_on)
{
    json scene = commit();
    json same  = json::array();
    const std::vector<undoplates::Copies> now_on = copies_by_plate();
    for (size_t p = 0; p < std::min(was_on.size(), now_on.size()); ++p)
        if (undoplates::same_plate(was.objects, was_on[p], m_model->objects, now_on[p]))
            same.push_back(p);
    scene["same_plates"] = std::move(same);
    return scene;
}

json OrcaEngine::undo()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    // In the focus room Undo stops at the tool floor.
    if (!roomundo::can_undo(m_room, m_undo))
        throw std::runtime_error("Nothing to undo");
    const auto was    = std::make_shared<Model>(*m_model);
    const auto was_on = copies_by_plate();
    return stay_on_error(was, [&] {
        if (m_room.open)
            m_room.changed = true;
        m_redo.push_back({was, m_plates, m_layout_rect, m_removed_slots});
        restore_snapshot(m_undo.back());
        m_undo.pop_back();
        // Back before the calibration started: its test settings no longer apply (the desktop starts
        // a calibration as a new project, so it has no undo across it). Redo goes too (RoomUndo.hpp).
        if (roomundo::undo_leaves_test(m_undo, m_redo, m_calib_undo_depth, m_calib_config != nullptr))
            clear_calibration();
        return commit_step(*was, was_on);
    });
}

json OrcaEngine::redo()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    if (m_redo.empty())
        throw std::runtime_error("Nothing to redo");
    const auto was    = std::make_shared<Model>(*m_model);
    const auto was_on = copies_by_plate();
    return stay_on_error(was, [&] {
        if (m_room.open)
            m_room.changed = true;
        m_undo.push_back({was, m_plates, m_layout_rect, m_removed_slots});
        restore_snapshot(m_redo.back());
        m_redo.pop_back();
        return commit_step(*was, was_on);
    });
}

json OrcaEngine::room_begin()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    if (!m_room.open)
        m_room_redo = m_redo; // what a discarding roomEnd gives back (snapshots are shared, the copy is cheap)
    roomundo::begin(m_room, m_undo);
    return scene_json();
}

json OrcaEngine::room_floor()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    roomundo::set_tool_floor(m_room, m_undo, m_redo);
    return scene_json();
}

json OrcaEngine::room_end(bool discard)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    if (discard && m_room.open) {
        // The visit leaves nothing behind: the model is the entry snapshot again, no step stays, Redo is as at entry.
        const auto was    = std::make_shared<Model>(*m_model);
        const auto was_on = copies_by_plate();
        return stay_on_error(was, [&] {
            if (m_undo.size() > m_room.floor)
                restore_snapshot(m_undo[m_room.floor]);
            roomundo::discard(m_room, m_undo, m_redo, m_room_redo, m_calib_undo_depth);
            m_room_redo.clear();
            return commit_step(*was, was_on);
        });
    }
    roomundo::end(m_room, m_undo, m_redo, m_calib_undo_depth);
    return scene_json();
}

} // namespace orca
