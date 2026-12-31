// OrcaEngine projects and files: 3MF projects in the desktop format (plates, per-plate bed type
// and custom G-code, settings, thumbnails), STL export and user preset import/export.

#include "OrcaEngine.hpp"

#include <algorithm>
#include <cmath>
#include <fstream>
#include <functional>
#include <map>
#include <stdexcept>
#include <string>

#include <boost/beast/core/detail/base64.hpp>

#include "libslic3r/AppConfig.hpp"
#include "libslic3r/Format/STL.hpp"
#include "libslic3r/Format/bbs_3mf.hpp"
#include "libslic3r/GCode/Thumbnails.hpp"
#include "libslic3r/Model.hpp"
#include "libslic3r/Preset.hpp"
#include "libslic3r/PresetBundle.hpp"
#include "libslic3r/PrintConfig.hpp"
#include "libslic3r/Utils.hpp"

#include "AndroidPluginRuntime.hpp"
#include "FlushVolumes.hpp"
#include "ProjectColumns.hpp"
#include "SliceInfo.hpp"
#include "Thumbnails.hpp"

namespace orca {

using namespace Slic3r;

namespace {

// Runs a function when the scope ends, also when an exception leaves it.
struct OnExit {
    std::function<void()> fn;
    ~OnExit() { fn(); }
};

const Preset *find_by_name(const PresetCollection &collection, const std::string &name)
{
    for (size_t i = 0; i < collection.size(); ++i)
        if (collection.preset(i).name == name)
            return &collection.preset(i);
    return nullptr;
}

// The installed preset to tell a project's settings from: the one it names, else the one that was made from (a user
// preset of another device), whose name then goes into [name]. inherits_group: process, filaments, printer.
const Preset *installed_base(const PresetCollection &collection, std::string &name, const DynamicPrintConfig &project, size_t group)
{
    const Preset *base    = find_by_name(collection, name);
    const auto   *parents = project.option<ConfigOptionStrings>("inherits_group");
    if (base == nullptr && parents != nullptr && group < parents->values.size())
        base = find_by_name(collection, parents->values[group]);
    if (base != nullptr)
        name = base->name;
    return base;
}

// The id a Bambu printer knows a filament by. OrcaSlicer re-keyed the Bambu bundle's filament_id
// (upstream ec207e67a); resources/printers/bambu_filament_ids.json maps back, as
// BBLPrinterAgent::from_orca_filament_id does on the desktop (libslic3r_gui, not built here).
std::string bambu_filament_id(const std::string &id)
{
    static const std::map<std::string, std::string> to_bambu = [] {
        std::map<std::string, std::string> m;
        try {
            std::ifstream file(resources_dir() + "/printers/bambu_filament_ids.json");
            const json doc = json::parse(file);
            for (const auto &[orca_id, row] : doc.at("filaments").items())
                m.emplace(orca_id, row.at("bambu_id").get<std::string>());
        } catch (const std::exception &) {
            // Missing or unreadable: ids pass through, as on the desktop.
        }
        return m;
    }();
    auto it = to_bambu.find(id);
    return it != to_bambu.end() ? it->second : id;
}

// Bambu printers report a tray's filament as Bambu's id (GFA00 = Bambu PLA Basic), but OrcaSlicer
// re-keyed the Bambu bundle's filament_id to its own ids (upstream ec207e67a), so sync_ams_list()
// no longer finds the preset and falls back to Generic. The bundle's setting_id still carries
// Bambu's id (GFA00 -> GFSA00_04), so translate through it when the reported id matches nothing.
std::string current_filament_id(const PresetCollection &filaments, const std::string &reported)
{
    if (reported.size() < 3 || reported.compare(0, 2, "GF") != 0)
        return reported;
    for (size_t i = 0; i < filaments.size(); ++i)
        if (filaments.preset(i).filament_id == reported)
            return reported;
    const std::string prefix = "GFS" + reported.substr(2);
    for (size_t i = 0; i < filaments.size(); ++i) {
        const Preset &p = filaments.preset(i);
        if (p.is_system && p.is_compatible && !p.filament_id.empty() &&
            (p.setting_id == prefix || p.setting_id.compare(0, prefix.size() + 1, prefix + "_") == 0))
            return p.filament_id;
    }
    return reported;
}

// Value of option `key` for filament slot `index` (vector options) or the scalar value.
std::string value_at(const DynamicPrintConfig &config, const std::string &key, size_t index)
{
    const ConfigOption *opt = config.option(key);
    if (opt == nullptr)
        return {};
    if (!opt->is_vector())
        return opt->serialize();
    const std::vector<std::string> values = static_cast<const ConfigOptionVectorBase *>(opt)->vserialize();
    if (values.empty())
        return {};
    return values[std::min(index, values.size() - 1)];
}

// Options of `keys` whose value in `project` (slot `index` for vectors) differs from `base`. The base
// is one preset: its vector entries are printer variants, not slots, so its first entry counts
// (comparing slot 2 with the second variant marked e.g. filament_dev_ams_drying_ams_limitations
// "1" vs "0" as changed on every reload). A desktop project lists every variant of every slot: the
// slot's entry of the base's first variant counts.
json diff_options(const DynamicPrintConfig &project, const DynamicPrintConfig &base, const std::vector<std::string> &keys, size_t index)
{
    const auto *ids      = project.option<ConfigOptionInts>("filament_self_index");
    const auto *variants = project.option<ConfigOptionStrings>("filament_extruder_variant");
    const std::string variant = value_at(base, "filament_extruder_variant", 0);
    auto entry = [&](const std::string &key) {
        const ConfigOption *opt = project.option(key);
        return ids && variants && opt->is_vector() ?
            slot_entry(ids->values, variants->values, static_cast<const ConfigOptionVectorBase *>(opt)->size(), index, variant) : index;
    };
    const auto *names = project.option<ConfigOptionStrings>("filament_settings_id");
    json out = json::object();
    for (const std::string &key : keys) {
        // The AMS drying lists have any length per filament, joined in a desktop project: no telling whose entry is whose.
        if (names && filament_dev_options.count(key) != 0 && project.has(key) &&
            static_cast<const ConfigOptionVectorBase *>(project.option(key))->size() != names->values.size())
            continue;
        // "plugins" and "printer_plugins" are derived from the plugin pickers (OrcaEngine::selection_config), never edits.
        if (key == "plugins" || key == "printer_plugins" || !project.has(key) || !base.has(key))
            continue;
        const std::string a = value_at(project, key, entry(key)), b = value_at(base, key, 0);
        // Texts go back in quotes, as the settings parse them: a G-code was cut at its first ';', an empty one refused.
        if (a != b)
            out[key] = project.option(key)->type() == coStrings ? escape_strings_cstyle({a}) : a;
    }
    return out;
}

// The same for the process. Its lists are one column per nozzle and nozzle type, or a whole (a flow compensation model):
// comparing the first entries lost an edit of the second nozzle, or of any other line.
json diff_print_options(const DynamicPrintConfig &project, const DynamicPrintConfig &base)
{
    auto ids = [](const DynamicPrintConfig &c) {
        const auto *opt = c.option<ConfigOptionInts>("print_extruder_id");
        return opt ? opt->values : std::vector<int>();
    };
    auto variants = [](const DynamicPrintConfig &c) {
        const auto *opt = c.option<ConfigOptionStrings>("print_extruder_variant");
        return opt ? opt->values : std::vector<std::string>();
    };
    auto whole = [](const ConfigOption &opt) {
        const std::string text = opt.serialize();
        return text == "\"\"" ? std::string() : text; // a list with one empty text is as good as an empty one
    };
    json out = json::object();
    for (const std::string &key : Preset::print_options()) {
        // "plugins" as above; the other two name the columns.
        if (key == "plugins" || key == "print_extruder_id" || key == "print_extruder_variant" || !project.has(key) || !base.has(key))
            continue;
        const ConfigOption *a = project.option(key), *b = base.option(key);
        if (a->is_vector() && b->is_vector() && print_options_with_variant.count(key) != 0) {
            const std::string edit = nozzle_edit(ids(project), variants(project), static_cast<const ConfigOptionVectorBase *>(a)->vserialize(),
                                                 ids(base), variants(base), static_cast<const ConfigOptionVectorBase *>(b)->vserialize());
            if (!edit.empty())
                out[key] = edit;
        } else if (const std::string value = whole(*a); value != whole(*b))
            out[key] = value;
    }
    return out;
}

std::array<double, 4> rect_of(const DynamicPrintConfig &config, const std::array<double, 4> &fallback)
{
    const auto *area = config.option<ConfigOptionPoints>("printable_area");
    if (area == nullptr || area->values.empty())
        return fallback;
    BoundingBoxf bb;
    for (const Vec2d &p : area->values)
        bb.merge(p);
    return {bb.min.x(), bb.min.y(), bb.max.x(), bb.max.y()};
}

// The desktop refuses a project ("Invalid configuration file", then "no geometry data") when filament_self_index or
// filament_extruder_variant is not as long as the filament list (PresetBundle::load_config_file_config). The selection
// config can carry a one-entry filament_self_index next to four filaments, so size both to the filament count.
void match_filament_indices(DynamicPrintConfig &config)
{
    const auto *colours = config.option<ConfigOptionStrings>("filament_colour");
    if (colours == nullptr || colours->values.empty())
        return;
    one_column_each(config.option<ConfigOptionInts>("filament_self_index", true)->values,
                    config.option<ConfigOptionStrings>("filament_extruder_variant", true)->values, colours->values.size());
}

// As the desktop's full_config_secure(): a project gets shared, a printer preset's address and logins are not for that.
void drop_print_host(DynamicPrintConfig &config)
{
    for (const char *key : {"print_host", "print_host_webui", "printhost_apikey", "printhost_cafile", "printhost_user", "printhost_password", "printhost_port"})
        config.erase(key);
}

// The prime tower's place on [plate] in a config with one value per plate (or one for all, like the presets).
std::array<double, 2> tower_pos_of(const DynamicPrintConfig &config, size_t plate)
{
    auto at = [&](const char *key, double fallback) {
        const auto *o = config.option<ConfigOptionFloats>(key);
        return o && !o->values.empty() ? o->values[std::min(plate, o->values.size() - 1)] : fallback;
    };
    return {at("wipe_tower_x", 15.), at("wipe_tower_y", 220.)}; // PrintConfig's defaults
}

// Model::mesh() with every triangle wound outward: that one leaves mirrored copies and parts inside-out.
TriangleMesh outward_mesh(const Model &model)
{
    TriangleMesh mesh;
    for (const ModelObject *obj : model.objects)
        for (const ModelInstance *inst : obj->instances)
            for (const ModelVolume *vol : obj->volumes) {
                if (!vol->is_model_part())
                    continue;
                TriangleMesh part = vol->mesh();
                part.transform(inst->get_matrix() * vol->get_matrix(), true);
                mesh.merge(part);
            }
    return mesh;
}

} // namespace

json OrcaEngine::save_project(const std::string &path)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    require_printer();
    DynamicPrintConfig config = selection_config();
    match_filament_indices(config);
    drop_print_host(config);
    // The project's own bed type (the printer's plate selector on desktop) is the default; it showed as unknown without one.
    if (const std::string def = default_bed_type(); !def.empty())
        config.set_deserialize_strict("curr_bed_type", def);
    // A dragged prime tower's place, one value per plate like the desktop's; the other plates keep the default.
    // Saved where it is shown and sliced (tower_box moves it onto the bed and off the objects), not as asked: the
    // desktop would open the asked place outside the bed. A plate that prints no tower yet has only the asked one.
    std::vector<double> tower_x, tower_y;
    for (size_t p = 0; p < m_plates.size(); ++p) {
        const std::array<double, 2> pos = tower_pos_of(config, p);
        const std::optional<TowerBox> box = m_plates[p].has_wipe_tower_pos ? tower_box(config, int(p)) : std::nullopt;
        tower_x.push_back(box ? box->x : m_plates[p].has_wipe_tower_pos ? m_plates[p].wipe_tower_x : pos[0]);
        tower_y.push_back(box ? box->y : m_plates[p].has_wipe_tower_pos ? m_plates[p].wipe_tower_y : pos[1]);
    }
    config.option<ConfigOptionFloats>("wipe_tower_x", true)->values = tower_x;
    config.option<ConfigOptionFloats>("wipe_tower_y", true)->values = tower_y;

    std::vector<std::array<float, 3>> colors;
    if (const auto *opt = config.option<ConfigOptionStrings>("filament_colour"))
        for (const std::string &c : opt->values)
            colors.push_back(parse_color(c));

    PlateDataPtrs plates;
    const OnExit  free_plates{[&plates] { release_PlateData_list(plates); }}; // also when a thumbnail or the writer throws
    std::vector<ThumbnailData> thumbs(m_plates.size());
    std::vector<ThumbnailData *> thumb_ptrs;
    for (size_t p = 0; p < m_plates.size(); ++p) {
        auto *pd = new PlateData();
        plates.push_back(pd);
        pd->plate_index = int(p);
        for (size_t oi = 0; oi < m_model->objects.size(); ++oi)
            for (size_t ii = 0; ii < m_model->objects[oi]->instances.size(); ++ii)
                if (plate_of(*m_model->objects[oi], ii) == int(p))
                    pd->objects_and_instances.emplace_back(int(oi), int(ii));
        // A plate without its own type shows the default in the UI, so the file gets that, not nothing (desktop then
        // fell back to its own default: plate 4 came out as High Temp, user r409).
        if (const std::string bt = m_plates[p].bed_type.empty() ? default_bed_type() : m_plates[p].bed_type; !bt.empty())
            pd->config.set_deserialize_strict("curr_bed_type", bt);
        thumbs[p] = render_thumbnail(*plate_model(int(p)), 512, 512, colors);
        thumb_ptrs.push_back(&thumbs[p]);
    }

    StoreParams params;
    params.path           = path;
    params.model          = m_model.get();
    params.plate_data_list = plates;
    params.config         = &config;
    params.machine        = Machine::from_bambu_flag(m_bundle->is_bbl_vendor());
    params.thumbnail_data = thumb_ptrs;
    params.strategy       = SaveStrategy::Silence | SaveStrategy::SplitModel | SaveStrategy::ShareMesh | SaveStrategy::Zip64;
    const bool ok = store_bbs_3mf(params);
    if (!ok)
        throw std::runtime_error("Saving the project failed");
    return {{"path", path}};
}

json OrcaEngine::load_project(const std::string &path, bool restore)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    // A project that can't be shown (its scene file doesn't fit the storage) must not take the open one's place.
    return rollback_on_error([&] { return load_project_locked(path, restore); });
}

json OrcaEngine::load_project_locked(const std::string &path, bool restore)
{
    require_printer();

    DynamicPrintConfig        config;
    ConfigSubstitutionContext substitutions(ForwardCompatibilitySubstitutionRule::EnableSilent);
    PlateDataPtrs             plate_data;
    std::vector<Preset *>     project_presets;
    // read_from_file() throws on a damaged file or one without objects and leaves what it had read in the two lists.
    const OnExit free_lists{[&plate_data, &project_presets] {
        release_PlateData_list(plate_data);
        for (Preset *p : project_presets)
            delete p;
    }};
    bool                      is_bbl = false;
    Semver                    version;
    Model loaded = Model::read_from_file(path, &config, &substitutions, LoadStrategy::LoadModel | LoadStrategy::LoadConfig,
                                         &plate_data, &project_presets, &is_bbl, &version);
    if (loaded.objects.empty())
        throw std::runtime_error("The project does not contain any object");

    // The session restored at the app's start: the empty plate before it is no step to go back to. With earlier steps (the
    // user worked before trying a failed restore again) the history stays.
    const bool first_scene = restore && m_undo.empty() && m_model->objects.empty();
    push_undo();
    m_model = std::make_unique<Model>(std::move(loaded));
    // The project replaces a calibration test: the test's settings must not apply to it.
    const bool replaced_test = m_calib_config != nullptr;
    clear_calibration();
    m_plates.assign(std::max<size_t>(1, plate_data.size()), {});
    for (size_t p = 0; p < plate_data.size() && p < m_plates.size(); ++p)
        if (plate_data[p]->config.has("curr_bed_type"))
            m_plates[p].bed_type = plate_data[p]->config.opt_serialize("curr_bed_type");

    // Positions are laid out for the project's printer bed; move them onto ours.
    const std::array<double, 4> file_rect = rect_of(config, bed_rect());
    relayout(m_plates.size(), file_rect);
    // The prime towers too, relative to the bed centre like the objects. The default place stays automatic.
    const std::array<double, 4> own_rect = bed_rect();
    const std::array<double, 2> tower_default = tower_pos_of(DynamicPrintConfig(), 0);
    for (size_t p = 0; p < m_plates.size(); ++p) {
        const std::array<double, 2> pos = tower_pos_of(config, p);
        if (std::abs(pos[0] - tower_default[0]) < 0.001 && std::abs(pos[1] - tower_default[1]) < 0.001)
            continue;
        m_plates[p].has_wipe_tower_pos = true;
        m_plates[p].wipe_tower_x = pos[0] + (own_rect[0] + own_rect[2] - file_rect[0] - file_rect[2]) / 2;
        m_plates[p].wipe_tower_y = pos[1] + (own_rect[1] + own_rect[3] - file_rect[1] - file_rect[3]) / 2;
    }
    for (ModelObject *obj : m_model->objects) {
        if (obj->instances.empty()) {
            obj->center_around_origin();
            obj->add_instance();
        }
        drop_to_bed(*obj);
    }

    // Describe the project settings relative to presets of the same names.
    json project = json::object();
    project["printer"] = config.has("printer_settings_id") ? config.opt_string("printer_settings_id") : "";
    std::string print_name = config.has("print_settings_id") ? config.opt_string("print_settings_id") : "";
    const Preset *print_base = installed_base(m_bundle->prints, print_name, config, 0);
    project["print"]   = print_name;
    json filaments = json::array(), filament_overrides = json::array(), colors = json::array();
    const auto *fil_ids = config.option<ConfigOptionStrings>("filament_settings_id");
    const size_t n_fil  = fil_ids ? fil_ids->values.size() : 0;
    for (size_t i = 0; i < n_fil; ++i) {
        std::string   name = fil_ids->values[i];
        const Preset *base = installed_base(m_bundle->filaments, name, config, i + 1);
        filaments.push_back(name);
        json edits = base ? diff_options(config, base->config, Preset::filament_options(), i) : json::object();
        // A mix of other slots is a project option (PresetBundle.cpp s_project_options). Said of every slot: where nothing is said, the
        // app takes the mix it last had in that slot.
        const auto *is_mixed = config.option<ConfigOptionBools>("filament_is_mixed");
        const bool  mixed    = is_mixed && i < is_mixed->values.size() && is_mixed->values[i] && !value_at(config, "filament_mixed_components", i).empty();
        edits["filament_is_mixed"] = mixed ? "1" : "0";
        if (mixed)
            for (const char *key : {"filament_mixed_components", "filament_mixed_sublayer_ratios"})
                edits[key] = value_at(config, key, i);
        // A mix whose shares change over the height. Only values the file has for this slot: value_at gives the last one past the end.
        const auto *gradient = config.option<ConfigOptionBools>("filament_mixed_gradient");
        if (mixed && gradient && i < gradient->values.size() && gradient->values[i]) {
            edits["filament_mixed_gradient"] = "1";
            edits["filament_mixed_gradient_range"] = "0.10,0.90"; // what the slicer takes when there is none (ToolOrdering.cpp)
            for (const char *key : {"filament_mixed_gradient_range", "filament_mixed_gradient_curve"})
                if (const auto *texts = config.option<ConfigOptionStrings>(key); texts && i < texts->values.size() && !texts->values[i].empty())
                    edits[key] = texts->values[i];
            if (const auto *per_part = config.option<ConfigOptionBools>("filament_mixed_gradient_per_part"); per_part && i < per_part->values.size() && per_part->values[i])
                edits["filament_mixed_gradient_per_part"] = "1";
        }
        filament_overrides.push_back(std::move(edits));
        colors.push_back(value_at(config, "filament_colour", i));
    }
    project["print_overrides"]    = print_base ? diff_print_options(config, print_base->config) : json::object();
    // Flushing volumes and multipliers are project options (PresetBundle.cpp s_project_options), not process ones: where they are not
    // the calculated ones, on their own. They are for the project's filaments, and the user may keep their own instead.
    json flush = json::object();
    const auto *preset = print_config_def.get("flush_volumes_matrix")->get_default_value<ConfigOptionFloats>();
    if (const auto *volumes = config.option<ConfigOptionFloats>("flush_volumes_matrix"); volumes && config.has("filament_colour") &&
        flush_set_by_hand(volumes->values, auto_flush_matrix(config), preset->values) &&
        flush_set_by_hand(volumes->values, auto_flush_matrix(config, true), preset->values))
        flush["flush_volumes_matrix"] = volumes->serialize();
    for (const char *key : {"flush_multiplier", "flush_multiplier_fast"}) {
        const auto *file = config.option<ConfigOptionFloats>(key), *own = m_bundle->project_config.option<ConfigOptionFloats>(key);
        if (file && own && !own->values.empty() &&
            std::any_of(file->values.begin(), file->values.end(), [own](double v) { return std::abs(v - own->values.front()) > 1e-6; }))
            flush[key] = file->serialize();
    }
    if (const auto *mode = config.option<ConfigOptionEnum<PrimeVolumeMode>>("prime_volume_mode"); mode && mode->value != pvmDefault)
        flush["prime_volume_mode"] = mode->serialize();
    project["flush"]              = flush;
    project["filaments"]          = filaments;
    project["filament_overrides"] = filament_overrides;
    project["filament_colors"]    = colors;

    json out = commit();
    if (replaced_test || first_scene)
        forget_history(out);
    out["project"] = project;
    return out;
}

void OrcaEngine::describe_slice(SliceInfo &slice, const std::vector<std::array<float, 3>> &colors)
{
    PlateData         &info   = slice.plate;
    DynamicPrintConfig config = *slice.config;
    match_filament_indices(config);
    info.plate_thumbnail = render_thumbnail(*slice.model, 512, 512, colors);
    const BoundingBoxf bed(config.option<ConfigOptionPoints>("printable_area")->values);
    slice.top  = render_plate_from_above(*slice.model, bed.min, bed.max, 512, 512, &colors);
    slice.pick = render_plate_from_above(*slice.model, bed.min, bed.max, 512, 512, nullptr);
    // As Plater::export_3mf: the printer model's id and each used filament's type, colour and id.
    const std::string &printer_model = config.opt_string("printer_model");
    for (const auto &[name, vendor] : m_bundle->vendors)
        for (const auto &m : vendor.models)
            if (m.name == printer_model)
                info.printer_model_id = m.model_id;
    const auto *ids     = config.option<ConfigOptionStrings>("filament_ids");
    const auto *colours = config.option<ConfigOptionStrings>("filament_colour");
    for (FilamentInfo &f : info.slice_filaments_info) {
        std::string displayed;
        f.type        = config.get_filament_type(displayed, f.id);
        f.filament_id = ids && !ids->values.empty() ? ids->get_at(f.id) : "";
        if (m_bundle->is_bbl_vendor())
            f.filament_id = bambu_filament_id(f.filament_id);
        f.color = colours && !colours->values.empty() ? colours->get_at(f.id) : "#FFFFFF";
    }
}

json OrcaEngine::export_gcode_3mf(int plate, const std::string &gcode, const std::string &path, const std::string &sliced)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    require_printer();
    if (plate < 0 || plate >= int(m_plates.size()))
        throw std::runtime_error("Invalid plate");
    const auto it = m_slice_info.find(sliced.empty() ? gcode : sliced);
    if (it == m_slice_info.end())
        throw std::runtime_error("This G-code was not sliced here; slice the plate again");
    SliceInfo         &slice  = *it->second;
    PlateData         *info   = &slice.plate;
    Model             *model  = slice.model.get();
    DynamicPrintConfig config = *slice.config;
    match_filament_indices(config);
    drop_print_host(config);

    PlateDataPtrs plates;
    const OnExit  free_plates{[&plates] { release_PlateData_list(plates); }};
    auto *pd = new PlateData();
    plates.push_back(pd);
    pd->plate_index    = 0;
    pd->gcode_file     = gcode;
    pd->is_sliced_valid = true;
    for (size_t oi = 0; oi < model->objects.size(); ++oi)
        for (size_t ii = 0; ii < model->objects[oi]->instances.size(); ++ii)
            pd->objects_and_instances.emplace_back(int(oi), int(ii));
    pd->config                  = info->config;
    pd->printer_model_id        = info->printer_model_id;
    pd->gcode_prediction        = info->gcode_prediction;
    pd->gcode_weight            = info->gcode_weight;
    pd->first_layer_time        = info->first_layer_time;
    pd->toolpath_outside        = info->toolpath_outside;
    pd->is_label_object_enabled = info->is_label_object_enabled;
    pd->is_support_used         = info->is_support_used;
    pd->slice_filaments_info    = info->slice_filaments_info;
    pd->mixed_filaments_info    = info->mixed_filaments_info;
    pd->warnings                = info->warnings; // the printer and its app name them (slice_info.config)
    pd->pause_count             = info->pause_count;
    pd->filament_maps            = info->filament_maps;
    pd->nozzle_group_result      = info->nozzle_group_result;
    pd->timelapse_warning_code   = info->timelapse_warning_code;
    pd->limit_filament_maps      = info->limit_filament_maps;
    pd->layer_filaments          = info->layer_filaments;
    pd->filament_change_sequence = info->filament_change_sequence;
    pd->nozzle_change_sequence   = info->nozzle_change_sequence;
    pd->optimal_assignment       = info->optimal_assignment;
    // Any name: the writer only checks that there is one, and takes the data from the parameters below.
    pd->top_file          = "valid_top";
    pd->pick_file         = "valid_pick";
    pd->pattern_bbox_file = "valid_pattern_bbox";

    StoreParams params;
    params.path            = path;
    params.model           = model;
    params.plate_data_list = plates;
    params.config          = &config;
    params.machine         = Machine::from_bambu_flag(m_bundle->is_bbl_vendor());
    params.thumbnail_data  = {&info->plate_thumbnail};
    params.top_thumbnail_data  = {&slice.top};
    params.pick_thumbnail_data = {&slice.pick};
    params.id_bboxes           = {&slice.first_layer};
    params.export_plate_idx = 0;
    params.strategy = SaveStrategy::Silence | SaveStrategy::WithGcode | SaveStrategy::SkipModel | SaveStrategy::WithSliceInfo |
                      SaveStrategy::SplitModel | SaveStrategy::ShareMesh | SaveStrategy::Zip64;
    const bool ok = store_bbs_3mf(params);
    if (!ok)
        throw std::runtime_error("Writing the .gcode.3mf failed");
    return {{"path", path}};
}

json OrcaEngine::export_stl(const std::string &path, int plate)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    TriangleMesh mesh;
    if (plate >= 0) {
        if (plate >= int(m_plates.size()))
            throw std::runtime_error("Invalid plate");
        mesh = outward_mesh(*plate_model(plate));
    } else {
        mesh = outward_mesh(*m_model);
    }
    if (mesh.empty())
        throw std::runtime_error("Nothing to export");
    if (!store_stl(path.c_str(), &mesh, true))
        throw std::runtime_error("Writing the STL failed");
    return {{"path", path}, {"triangles", mesh.facets_count()}};
}

json OrcaEngine::export_volumes(int object, const std::string &dir)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    const ModelObject &obj = object_at(object);
    json out = json::array();
    for (size_t vi = 0; vi < obj.volumes.size(); ++vi) {
        const ModelVolume *vol = obj.volumes[vi];
        if (!vol->is_model_part() && !vol->is_negative_volume())
            continue;
        TriangleMesh mesh = vol->mesh();
        if (mesh.empty())
            continue;
        mesh.transform(vol->get_matrix(), true);
        const std::string path = dir + "/volume-" + std::to_string(vi) + ".stl";
        if (!store_stl(path.c_str(), &mesh, true))
            throw std::runtime_error("Writing the STL failed");
        const BoundingBoxf3 b = mesh.bounding_box();
        out.push_back({{"volume", int(vi)}, {"path", path},
                       {"bounds", {b.min.x(), b.min.y(), b.min.z(), b.max.x(), b.max.y(), b.max.z()}}});
    }
    return {{"volumes", out}};
}

json OrcaEngine::snapshot(const std::string &path, int size)
{
    // Standalone: renders the given mesh file, not the scene, so no engine lock is needed.
    const unsigned px = unsigned(std::clamp(size, 128, 1024));
    Model model = read_model_file(path, nullptr, nullptr, true);
    const ThumbnailData thumb = render_thumbnail(model, px, px, {});
    if (!thumb.is_valid())
        throw std::runtime_error("Nothing to render (the mesh is empty)");
    const std::unique_ptr<GCodeThumbnails::CompressedImageBuffer> png =
        GCodeThumbnails::compress_thumbnail(thumb, GCodeThumbnailsFormat::PNG);
    if (!png || png->data == nullptr || png->size == 0)
        throw std::runtime_error("Encoding the PNG failed");

    std::string b64(boost::beast::detail::base64::encoded_size(png->size), '\0');
    const size_t written = boost::beast::detail::base64::encode(b64.data(), png->data, png->size);
    b64.resize(written);
    return {{"png", b64}, {"width", int(px)}, {"height", int(px)}};
}

json OrcaEngine::import_presets(const std::vector<std::string> &paths)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    plugins::BundleWriteGuard   guard;
    require_printer();
    std::vector<std::string> files = paths;
    AppConfig app_config;
    // 3 = "yes to all": imported presets replace user presets of the same name.
    m_bundle->import_presets(files, [](const std::string &) { return 3; }, ForwardCompatibilitySubstitutionRule::EnableSilent, app_config);
    for (PresetCollection *c : {static_cast<PresetCollection *>(&m_bundle->printers), &m_bundle->prints, &m_bundle->filaments})
        for (size_t i = 0; i < c->size(); ++i)
            c->preset(i, true).is_visible = true;
    json out = select_printer_locked(m_printer);
    out["printers"] = printer_list_locked();
    return out;
}

json OrcaEngine::load_cloud_presets(const json &presets)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    plugins::BundleWriteGuard   guard;
    require_printer();
    std::map<std::string, std::map<std::string, std::string>> my_presets;
    for (const auto &[name, values] : presets.items()) {
        if (!values.is_object())
            continue;
        for (const auto &[key, value] : values.items())
            my_presets[name][key] = value.is_string() ? value.get<std::string>() : value.dump();
    }
    // As the desktop's cloud sync: load (newer cloud versions replace local copies), then write the
    // loaded presets (sync_info "save") to the user preset folder. Presets that were never synced
    // (no setting_id) are not touched by the removal step inside load_user_presets().
    // load_user_presets() also updates the desktop's filament selection and project options
    // (update_multi_material_filament_presets); the engine keeps its own, so restore them.
    OnExit restore{[this, presets = m_bundle->filament_presets, project = m_bundle->project_config] {
        m_bundle->filament_presets = presets;
        m_bundle->project_config   = project;
    }};
    AppConfig app_config;
    m_bundle->load_user_presets(app_config, my_presets, ForwardCompatibilitySubstitutionRule::EnableSilent);
    std::map<std::string, std::string> need_to_delete;
    m_bundle->save_user_presets(app_config, need_to_delete);
    for (PresetCollection *c : {static_cast<PresetCollection *>(&m_bundle->printers), &m_bundle->prints, &m_bundle->filaments})
        for (size_t i = 0; i < c->size(); ++i)
            c->preset(i, true).is_visible = true;
    // The cloud may have removed the selected printer; the app selects one again from the list.
    return {{"count", my_presets.size()}, {"printers", printer_list_locked()}};
}

json OrcaEngine::cloud_uploads(const std::string &user_id)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    if (!m_bundle)
        throw std::runtime_error("Presets are not loaded");
    // As the desktop's sync thread: user presets that are new or changed (get_user_presets), with
    // the values it uploads (get_differed_values_to_update). Deletions are not uploaded, and
    // presets synced from another account (the Bambu cloud: its user_id) are left alone.
    json out = json::array();
    for (const char *type : {"print", "filament", "printer"}) {
        std::vector<Preset> presets;
        collection(type).get_user_presets(m_bundle.get(), presets);
        for (Preset &preset : presets) {
            if (preset.sync_info == "delete" || preset.sync_info == "will_not_sync")
                continue;
            if (!preset.setting_id.empty() && !preset.user_id.empty() && preset.user_id != user_id)
                continue;
            std::map<std::string, std::string> values;
            if (m_bundle->get_differed_values_to_update(preset, values) != 0)
                continue;
            out.push_back({{"type", type}, {"name", preset.name}, {"setting_id", preset.setting_id},
                           {"sync_info", preset.sync_info}, {"values", values}});
        }
    }
    return out;
}

json OrcaEngine::mark_uploaded(const std::string &type, const std::string &name, const std::string &setting_id,
                               const std::string &sync_info, long long updated_time)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    plugins::BundleWriteGuard   guard;
    collection(type).set_sync_info_and_save(name, setting_id, sync_info, updated_time, std::string());
    return {{"ok", true}};
}

json OrcaEngine::vendor_version(const std::string &vendor)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    if (!m_bundle)
        throw std::runtime_error("Presets are not loaded");
    const bool installed = m_bundle->vendors.find(vendor) != m_bundle->vendors.end();
    return {{"version", installed ? m_bundle->get_vendor_profile_version(vendor).to_string() : std::string()}};
}

json OrcaEngine::sync_filaments(const json &trays, const json &filaments)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    plugins::BundleWriteGuard   guard;
    require_printer();
    // sync_ams_list() works on the desktop's selection state: the filament presets, the per-filament
    // project options and flush matrix, the edited process preset. The engine keeps its own
    // selection (set_selection), so all of that is restored once the result has been read.
    OnExit restore{[this, presets = m_bundle->filament_presets, project = m_bundle->project_config,
                     print = m_bundle->prints.get_edited_preset().config] {
        m_bundle->filament_presets                 = presets;
        m_bundle->project_config                   = project;
        m_bundle->prints.get_edited_preset().config = print;
        m_bundle->filament_ams_list.clear();
    }};
    // The current slots as the desktop's selection, with the per-filament project options sized to it.
    std::vector<std::string> names, colors;
    for (const json &f : filaments) {
        names.push_back(f.at("name").get<std::string>());
        colors.push_back(f.contains("color") && f["color"].is_string() ? f["color"].get<std::string>() : std::string("#FFFFFF"));
    }
    if (names.empty())
        throw std::runtime_error("Select at least one filament");
    m_bundle->filament_presets = names;
    DynamicPrintConfig &project = m_bundle->project_config;
    project.option<ConfigOptionStrings>("filament_colour", true)->values = colors;
    project.option<ConfigOptionStrings>("filament_colour_type", true)->values.resize(names.size(), "1");
    project.option<ConfigOptionStrings>("filament_multi_colour", true)->values.resize(names.size());
    project.option<ConfigOptionInts>("filament_map", true)->values.resize(names.size(), 1);
    project.option<ConfigOptionInts>("filament_volume_map", true)->values.resize(names.size(), int(nvtStandard));

    // The trays as Sidebar::build_filament_ams_list() describes them, in the same order (AMS slots, then the external spool).
    m_bundle->filament_ams_list.clear();
    int index = 0;
    for (const json &t : trays) {
        DynamicPrintConfig tray;
        tray.set_key_value("filament_id", new ConfigOptionStrings{current_filament_id(m_bundle->filaments, t.value("filament_id", std::string()))});
        tray.set_key_value("ams_id", new ConfigOptionStrings{t.value("ams_id", std::string())});
        tray.set_key_value("slot_id", new ConfigOptionStrings{t.value("slot_id", std::string())});
        tray.set_key_value("filament_type", new ConfigOptionStrings{t.value("filament_type", std::string())});
        tray.set_key_value("tray_name", new ConfigOptionStrings{t.value("name", std::string())});
        tray.set_key_value("filament_colour", new ConfigOptionStrings{t.value("color", std::string())});
        auto *multi = new ConfigOptionStrings();
        if (t.contains("colors"))
            for (const json &c : t["colors"])
                multi->values.push_back(c.get<std::string>());
        tray.set_key_value("filament_multi_colour", multi);
        tray.set_key_value("filament_colour_type", new ConfigOptionStrings{t.value("color_type", std::string("1"))});
        tray.set_key_value("filament_exist", new ConfigOptionBools{true});
        tray.set_key_value("filament_changed", new ConfigOptionBool{true});
        m_bundle->filament_ams_list.emplace(index++, std::move(tray));
    }

    // Direct sync (no slot mapping, no appending): one slot per loaded tray.
    std::vector<std::pair<DynamicPrintConfig *, std::string>> unknowns;
    std::map<int, AMSMapInfo> maps;
    MergeFilamentInfo merge_info;
    const unsigned int synced = m_bundle->sync_ams_list(unknowns, false, maps, false, merge_info);

    json out = json::array();
    if (synced > 0) {
        const auto &synced_colors = project.option<ConfigOptionStrings>("filament_colour")->values;
        for (size_t i = 0; i < m_bundle->filament_presets.size(); ++i)
            out.push_back({{"name", m_bundle->filament_presets[i]}, {"color", i < synced_colors.size() ? synced_colors[i] : std::string()}});
    }
    json unknown = json::array();
    for (const auto &[tray, message] : unknowns)
        unknown.push_back({{"tray", tray->opt_string("tray_name", 0u)}, {"message", message}});
    return {{"filaments", out}, {"unknown", unknown}};
}

json OrcaEngine::preset_file(const std::string &type, const std::string &name)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    const Preset *preset = find_by_name(collection(type), name);
    if (preset == nullptr || preset->file.empty())
        throw std::runtime_error("This preset has no file to export");
    return {{"path", preset->file}, {"system", preset->is_system}};
}

} // namespace orca
