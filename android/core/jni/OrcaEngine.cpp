#include "OrcaEngine.hpp"

#include <cmath>
#include <cstdio>
#include <fstream>
#include <map>
#include <set>
#include <stdexcept>

#include <android/log.h>
#include <malloc.h>
#include <oneapi/tbb/scalable_allocator.h>

#include <boost/algorithm/string/predicate.hpp>
#include <boost/filesystem.hpp>
#include <boost/log/core.hpp>
#include <boost/log/expressions.hpp>
#include <boost/log/sinks/basic_sink_backend.hpp>
#include <boost/log/sinks/sync_frontend.hpp>
#include <boost/log/trivial.hpp>
#include <boost/make_shared.hpp>

#include "libslic3r/AppConfig.hpp"
#include "libslic3r/BeltTransform.hpp"
#include "libslic3r/BuildVolume.hpp"
#include "libslic3r/Exception.hpp"
#include "libslic3r/GCode/GCodeProcessor.hpp"
#include "libslic3r/Model.hpp"
#include "libslic3r/ModelArrange.hpp"
#include "libslic3r/Preset.hpp"
#include "libslic3r/PresetBundle.hpp"
#include "libslic3r/Print.hpp"
#include "libslic3r/PrintConfig.hpp"
#include "libslic3r/Utils.hpp"
#include "libslic3r/calib.hpp"
#include "libslic3r/Format/bbs_3mf.hpp"

#include "AndroidPluginRuntime.hpp"
#include "FlushVolumes.hpp"
#include "Preview.hpp"
#include "ProjectColumns.hpp"
#include "SliceInfo.hpp"
#include "Thumbnails.hpp"

namespace orca {

using namespace Slic3r;
namespace fs = boost::filesystem;

namespace {

// Routes Boost.Log (all BOOST_LOG_TRIVIAL output of libslic3r) to logcat.
class LogcatBackend
    : public boost::log::sinks::basic_formatted_sink_backend<char, boost::log::sinks::synchronized_feeding>
{
public:
    void consume(const boost::log::record_view &rec, const string_type &msg)
    {
        int prio = ANDROID_LOG_INFO;
        if (auto sev = rec[boost::log::trivial::severity]) {
            switch (*sev) {
            case boost::log::trivial::trace:
            case boost::log::trivial::debug: prio = ANDROID_LOG_DEBUG; break;
            case boost::log::trivial::info: prio = ANDROID_LOG_INFO; break;
            case boost::log::trivial::warning: prio = ANDROID_LOG_WARN; break;
            default: prio = ANDROID_LOG_ERROR; break;
            }
        }
        __android_log_write(prio, "OrcaCore", msg.c_str());
    }
};

void install_logcat_sink()
{
    using Sink = boost::log::sinks::synchronous_sink<LogcatBackend>;
    auto sink  = boost::make_shared<Sink>();
    sink->set_formatter(boost::log::expressions::stream << boost::log::expressions::smessage);
    boost::log::core::get()->add_sink(sink);
}

const Preset *find_preset(const PresetCollection &collection, const std::string &name)
{
    for (size_t i = 0; i < collection.size(); ++i)
        if (collection.preset(i).name == name)
            return &collection.preset(i);
    return nullptr;
}

double nozzle_of(const Preset &printer)
{
    const auto *opt = printer.config.option<ConfigOptionFloats>("nozzle_diameter");
    return (opt && !opt->values.empty()) ? opt->values.front() : 0.;
}

// Lists the presets of a collection that are usable with the selected printer.
json compatible_names(const PresetCollection &collection)
{
    json out = json::array();
    for (size_t i = 0; i < collection.size(); ++i) {
        const Preset &p = collection.preset(i);
        if (p.is_default || !p.is_compatible)
            continue;
        json entry = {{"name", p.name}, {"system", p.is_system}, {"vendor", p.vendor ? p.vendor->name : "User"}};
        // A user preset's system parent (what AMS sync would pick instead of it).
        if (!p.is_system)
            if (const Preset *parent = collection.get_preset_parent(p); parent && parent != &p && parent->is_system)
                entry["base"] = parent->name;
        // A filament's brand (Bambu Lab, Generic, eSUN ...) and material, for filtering and grouping.
        if (const auto *brand = p.config.option<ConfigOptionStrings>("filament_vendor"); brand && !brand->values.empty())
            entry["brand"] = brand->values.front();
        if (const auto *type = p.config.option<ConfigOptionStrings>("filament_type"); type && !type->values.empty())
            entry["type"] = type->values.front();
        // A user filament's own colour (desktop: picking it recolours the slot).
        if (!p.is_system)
            if (const auto *colour = p.config.option<ConfigOptionStrings>("default_filament_colour"); colour && !colour->values.empty() && !colour->values.front().empty())
                entry["color"] = colour->values.front();
        out.push_back(std::move(entry));
    }
    return out;
}

// Config options are strings to libslic3r; bools use the 0/1 spelling.
std::string option_value(const json &v)
{
    if (v.is_string())
        return v.get<std::string>();
    if (v.is_boolean())
        return v.get<bool>() ? "1" : "0";
    return v.dump();
}

template<class T> void write_raw(std::ofstream &f, const T &v) { f.write(reinterpret_cast<const char *>(&v), sizeof(T)); }

} // namespace

Model read_model_file(const std::string &path, DynamicPrintConfig *config, ConfigSubstitutionContext *substitutions,
                      bool add_instances)
{
    LoadStrategy options = LoadStrategy::LoadModel;
    if (add_instances)
        options = options | LoadStrategy::AddDefaultInstances;
    if (boost::algorithm::iends_with(path, ".step") || boost::algorithm::iends_with(path, ".stp"))
        return Model::read_from_step(path, options, nullptr, nullptr, nullptr, 0.003, 0.5, false);
    // Without a list of ours, read_from_file() puts a 3MF's plates in one of its own and never frees them.
    struct Plates {
        PlateDataPtrs list;
        ~Plates() { release_PlateData_list(list); }
    } plates;
    return Model::read_from_file(path, config, substitutions, options, &plates.list);
}

OrcaEngine &OrcaEngine::instance()
{
    static OrcaEngine engine;
    return engine;
}

OrcaEngine::OrcaEngine()  = default;
OrcaEngine::~OrcaEngine() = default;

void OrcaEngine::init(const std::string &resources_dir, const std::string &data_dir, const std::string &cache_dir)
{
    std::lock_guard<std::mutex> lock(m_mutex);

    static bool logging_ready = false;
    if (!logging_ready) {
        install_logcat_sink();
        set_logging_level(2); // warnings and errors
        logging_ready = true;
    }

    set_resources_dir(resources_dir);
    set_var_dir((fs::path(resources_dir) / "images").string());
    set_local_dir((fs::path(resources_dir) / "i18n").string());
    set_sys_shapes_dir((fs::path(resources_dir) / "shapes").string());
    set_custom_gcodes_dir((fs::path(resources_dir) / "custom_gcodes").string());
    set_data_dir(data_dir);
    set_temporary_dir(cache_dir);

    m_mesh_path  = (fs::path(cache_dir) / "scene_mesh.bin").string();
    m_paint_path = (fs::path(cache_dir) / "paint_mesh.bin").string();
    if (!m_model)
        m_model = std::make_unique<Model>();

    fs::create_directories(fs::path(data_dir) / PRESET_SYSTEM_DIR);
    fs::create_directories(fs::path(data_dir) / PRESET_USER_DIR);
    fs::create_directories(cache_dir);
}

json OrcaEngine::load_presets()
{
    std::lock_guard<std::mutex> lock(m_mutex);

    // Loading read-only skips user presets unless their folder exists, and then leaves the user
    // preset paths empty, so saving a user preset would fail.
    boost::filesystem::create_directories(boost::filesystem::path(data_dir()) / PRESET_USER_DIR / DEFAULT_USER_FOLDER_NAME);

    AppConfig   app_config;
    std::string errors;
    auto        bundle = std::make_unique<PresetBundle>();
    bundle->load_presets(app_config, ForwardCompatibilitySubstitutionRule::EnableSilent, PresetBundle::PresetPreferences(),
                         &errors, true);
    if (!errors.empty())
        BOOST_LOG_TRIVIAL(warning) << "Preset loading reported: " << errors;
    // The desktop app hides presets of printer models not ticked in its setup wizard, and
    // select_preset_by_name() silently falls back to the first visible preset. Here the set of
    // installed vendors already is the user's choice, so everything that was loaded is usable.
    for (PresetCollection *collection : {static_cast<PresetCollection *>(&bundle->printers), &bundle->prints, &bundle->filaments})
        for (size_t i = 0; i < collection->size(); ++i)
            collection->preset(i, true).is_visible = true;
    {
        plugins::BundleWriteGuard guard;
        if (guard.python_running() && m_bundle)
            m_retired_bundles.push_back(std::move(m_bundle));
        m_bundle = std::move(bundle);
    }
    m_printer.clear();
    m_bed_edit.reset();

    return {{"printers", printer_list_locked()}, {"errors", errors}};
}

json OrcaEngine::printer_list()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    if (!m_bundle)
        throw std::runtime_error("Presets are not loaded");
    return {{"printers", printer_list_locked()}};
}

json OrcaEngine::printer_list_locked()
{
    json printers = json::array();
    for (size_t i = 0; i < m_bundle->printers.size(); ++i) {
        const Preset &p = m_bundle->printers.preset(i);
        if (p.is_default)
            continue;
        // A user preset belongs to the vendor and the physical printer of the system preset it inherits.
        const Preset        *parent = p.is_system ? nullptr : m_bundle->printers.get_preset_parent(p);
        const VendorProfile *vendor = m_bundle->printers.get_preset_with_vendor_profile(p).vendor;
        printers.push_back({{"name", p.name},
                            {"vendor", vendor ? vendor->name : "User"},
                            {"base", parent && parent != &p ? parent->name : std::string()},
                            {"model", p.config.opt_string("printer_model")},
                            {"nozzle", nozzle_of(p)},
                            {"system", p.is_system}});
    }
    return printers;
}

// Printer options that shape the bed.
static constexpr const char *BED_KEYS[] = {"printable_area", "printable_height", "extruder_printable_area", "bed_exclude_area",
                                           "wrapping_exclude_area"};

json OrcaEngine::select_printer(const std::string &printer)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    return select_printer_locked(printer);
}

json OrcaEngine::select_printer_locked(const std::string &printer)
{
    if (!m_bundle)
        throw std::runtime_error("Presets are not loaded");
    if (find_preset(m_bundle->printers, printer) == nullptr)
        throw std::runtime_error("Unknown printer: " + printer);

    {
        plugins::BundleWriteGuard guard;
        m_bundle->printers.select_preset_by_name(printer, true);
        m_bundle->update_compatible(PresetSelectCompatibleType::Always);
    }
    if (printer != m_printer) // another printer's bed edits are not this one's
        for (const char *key : BED_KEYS)
            m_sel_overrides.erase(key);
    m_printer = printer;
    refresh_bed_edit();
    // Keep objects on their plates when the bed size changes. An empty scene too: a prime tower placed by hand outlives
    // the objects and moves along.
    if (m_model && bed_rect() != m_layout_rect) {
        relayout(m_plates.size(), m_layout_rect);
        m_bed_behind = true;
    }
    m_layout_rect = bed_rect();

    const DynamicPrintConfig &cfg  = m_bundle->printers.get_selected_preset().config;
    // Prefer the printer's declared defaults when they are compatible, else what update_compatible picked.
    std::string default_print = m_bundle->prints.get_selected_preset().name;
    if (const auto *opt = cfg.option<ConfigOptionString>("default_print_profile"))
        if (const Preset *p = find_preset(m_bundle->prints, opt->value); p && p->is_compatible)
            default_print = p->name;
    std::string default_filament = m_bundle->filaments.get_selected_preset().name;
    if (const auto *opt = cfg.option<ConfigOptionStrings>("default_filament_profile"); opt && !opt->values.empty())
        if (const Preset *p = find_preset(m_bundle->filaments, opt->values.front()); p && p->is_compatible)
            default_filament = p->name;

    // Plate types (Cool Plate, Textured PEI, ...): Bambu Lab printers always have them, others only
    // when they declare them (as in the desktop's Plater).
    json bed_types = json::array();
    if (has_bed_types())
        for (const auto &[name, value] : ConfigOptionEnum<BedType>::get_enum_values())
            if (value != btDefault)
                bed_types.push_back(name);
    const std::string default_bed_type = this->default_bed_type();

    json out = bed_json();
    out.update(json{{"prints", compatible_names(m_bundle->prints)},
                    {"filaments", compatible_names(m_bundle->filaments)},
                    {"max_height", cfg.opt_float("printable_height")},
                    {"default_print", default_print},
                    {"default_filament", default_filament},
                    {"bed_types", bed_types},
                    {"default_bed_type", default_bed_type}});
    return out;
}

bool OrcaEngine::has_bed_types() const
{
    return m_bundle->is_bbl_vendor() || m_bundle->printers.get_selected_preset().config.opt_bool("support_multi_bed_types");
}

std::string OrcaEngine::default_bed_type() const
{
    if (!has_bed_types())
        return {};
    BedType preferred;
    if (!m_preferred_bed_type.empty() && ConfigOptionEnum<BedType>::from_string(m_preferred_bed_type, preferred) &&
        preferred > btDefault && preferred < btCount)
        return m_preferred_bed_type;
    // Like the desktop: the printer's default_bed_type, else by model (Cool Plate for X1 / P1, PEI for the rest).
    Preset &printer = m_bundle->printers.get_selected_preset();
    return ConfigOptionEnum<BedType>(printer.get_default_bed_type(m_bundle.get())).serialize();
}

json OrcaEngine::set_default_bed_type(const std::string &bed_type)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    m_preferred_bed_type = bed_type;
    return {{"default_bed_type", m_bundle && !m_printer.empty() ? default_bed_type() : std::string()}};
}

PresetCollection &OrcaEngine::collection(const std::string &type)
{
    if (!m_bundle)
        throw std::runtime_error("Presets are not loaded");
    if (type == "print")
        return m_bundle->prints;
    if (type == "filament")
        return m_bundle->filaments;
    if (type == "printer")
        return m_bundle->printers;
    throw std::runtime_error("Unknown preset type: " + type);
}

namespace {

const std::vector<std::string> &option_keys(const std::string &type)
{
    if (type == "print")
        return Preset::print_options();
    if (type == "filament")
        return Preset::filament_options();
    return Preset::printer_options();
}

const char *type_name(ConfigOptionType t)
{
    switch (t) {
    case coFloat: return "float";
    case coFloats: return "floats";
    case coInt: return "int";
    case coInts: return "ints";
    case coString: return "string";
    case coStrings: return "strings";
    case coPercent: return "percent";
    case coPercents: return "percents";
    case coFloatOrPercent: return "float_or_percent";
    case coFloatsOrPercents: return "floats_or_percents";
    case coPoint: return "point";
    case coPoints: return "points";
    case coPoint3: return "point3";
    case coBool: return "bool";
    case coBools: return "bools";
    case coEnum: return "enum";
    case coEnums: return "enums";
    default: return "other";
    }
}

// JSON cannot hold +-inf; unbounded limits are simply omitted.
void put_limit(json &j, const char *key, float v)
{
    if (std::abs(v) < 1e30f)
        j[key] = v;
}

} // namespace

json OrcaEngine::option_defs(const std::string &type)
{
    json out = json::array();
    for (const std::string &key : option_keys(type)) {
        const ConfigOptionDef *def = print_config_def.get(key);
        if (def == nullptr || def->type == coNone)
            continue;
        json j = {{"key", key},
                  {"label", def->label},
                  {"full_label", def->full_label},
                  {"category", def->category},
                  {"tooltip", def->tooltip},
                  {"type", type_name(def->type)},
                  {"sidetext", def->sidetext},
                  {"mode", int(def->mode)},
                  {"readonly", def->readonly},
                  {"multiline", def->multiline},
                  {"is_code", def->is_code},
                  {"gui_type", int(def->gui_type)},
                  {"plugin_type", def->plugin_type}};
        put_limit(j, "min", def->min);
        put_limit(j, "max", def->max);
        if (!def->enum_values.empty()) {
            j["enum_values"] = def->enum_values;
            j["enum_labels"] = def->enum_labels.empty() ? def->enum_values : def->enum_labels;
        }
        out.push_back(std::move(j));
    }
    return out;
}

json OrcaEngine::preset_values(const std::string &type, const std::string &name)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    const Preset *preset = find_preset(collection(type), name);
    if (preset == nullptr)
        throw std::runtime_error("Unknown preset: " + name);
    json out = json::object();
    for (const std::string &key : option_keys(type))
        if (preset->config.has(key))
            out[key] = preset->config.opt_serialize(key);
    return out;
}

json OrcaEngine::save_preset(const std::string &type, const std::string &base, const std::string &new_name, const json &overrides)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    plugins::BundleWriteGuard   guard;
    PresetCollection &presets = collection(type);
    const Preset     *existing = find_preset(presets, new_name);
    if (existing != nullptr && (existing->is_system || existing->is_default))
        throw std::runtime_error("A system preset with this name already exists");
    const std::string selected = presets.get_selected_preset_name();
    if (!presets.select_preset_by_name(base, true))
        throw std::runtime_error("Unknown preset: " + base);

    try {
        DynamicPrintConfig &config = presets.get_edited_preset().config;
        for (const auto &[key, value] : overrides.items())
            config.set_deserialize_strict(key, option_value(value));
        presets.save_current_preset(new_name);
    } catch (...) {
        // Not left on [base]: the bed is the selected printer preset's, m_printer would name another.
        presets.select_preset_by_name(selected, true);
        throw;
    }
    if (Preset *saved = presets.find_preset(new_name, false))
        saved->is_visible = true;

    if (type == "filament")
        m_bundle->filament_presets = {new_name};
    return select_printer_locked(type == "printer" ? new_name : m_printer);
}

json OrcaEngine::delete_preset(const std::string &type, const std::string &name)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    plugins::BundleWriteGuard   guard;
    PresetCollection &presets = collection(type);
    const Preset     *preset  = find_preset(presets, name);
    if (preset == nullptr || preset->is_system || preset->is_default)
        throw std::runtime_error("Only user presets can be deleted");
    const std::string selected = presets.get_selected_preset_name();
    presets.select_preset_by_name(name, true);
    if (!presets.delete_current_preset()) {
        presets.select_preset_by_name(selected, true); // as in save_preset()
        throw std::runtime_error("The preset is in use by other presets and cannot be deleted");
    }

    std::string printer = m_printer;
    if (type == "printer" && printer == name)
        printer = m_bundle->printers.get_selected_preset().name;
    return select_printer_locked(printer);
}

json OrcaEngine::set_selection(const std::string &print, const json &filaments, const json &overrides)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    require_printer();
    if (find_preset(m_bundle->prints, print) == nullptr)
        throw std::runtime_error("Unknown process preset: " + print);
    if (!filaments.is_array() || filaments.empty())
        throw std::runtime_error("Select at least one filament");
    for (const json &f : filaments)
        if (find_preset(m_bundle->filaments, f.at("name").get<std::string>()) == nullptr)
            throw std::runtime_error("Unknown filament preset: " + f.at("name").get<std::string>());
    m_sel_print     = print;
    m_sel_filaments = filaments;
    m_sel_overrides = overrides.is_object() ? overrides : json::object();

    const DynamicPrintConfig before = bed_config();
    refresh_bed_edit();
    const DynamicPrintConfig &after = bed_config();
    bool changed = false;
    for (const char *key : BED_KEYS) {
        const ConfigOption *was = before.option(key), *is = after.option(key);
        changed |= was && is ? *was != *is : was != is;
    }
    if (m_model && bed_rect() != m_layout_rect) {
        relayout(m_plates.size(), m_layout_rect);
        changed = true;
    }
    m_layout_rect = bed_rect();
    json out = bed_json();
    // Said again until the scene has been written: with full storage the app's scene() fails, and the plates would stay as they were.
    m_bed_behind |= changed;
    out["bed_changed"] = m_bed_behind;
    return out;
}

const DynamicPrintConfig &OrcaEngine::bed_config() const
{
    return m_bed_edit ? *m_bed_edit : m_bundle->printers.get_selected_preset().config;
}

void OrcaEngine::refresh_bed_edit()
{
    m_bed_edit.reset();
    for (const char *key : BED_KEYS) {
        const auto edit = m_sel_overrides.find(key);
        if (edit == m_sel_overrides.end())
            continue;
        DynamicPrintConfig parsed = bed_config(); // an invalid value keeps the preset's own; slicing reports it
        try {
            parsed.set_deserialize_strict(key, option_value(*edit));
        } catch (const std::exception &) {
            continue;
        }
        const auto *area = parsed.option<ConfigOptionPoints>("printable_area");
        if (area == nullptr || area->values.size() < 3 || std::abs(Polygon::new_scale(area->values).area()) < scale_(1.) * scale_(1.))
            continue; // no bed left to lay plates out on
        m_bed_edit = std::make_unique<DynamicPrintConfig>(std::move(parsed));
    }
}

json OrcaEngine::bed_json() const
{
    const DynamicPrintConfig &cfg = bed_config();
    auto points = [&cfg](const char *key, size_t least) {
        json out = json::array();
        if (const auto *area = cfg.option<ConfigOptionPoints>(key); area && area->values.size() >= least)
            for (const Vec2d &p : area->values)
                out.push_back({p.x(), p.y()});
        return out;
    };
    // bed_exclude_area: one polygon (outer ring + bridged inner rings), drawn by the renderer as a keep-out.
    // wrapping_exclude_area: the clumping detection probe area (Bambu Lab H2D / H2D Pro / H2C / H2S / P2S); the app
    // draws it only while the print's enable_wrapping_detection is on (upstream PartPlate::render).
    return {{"bed", points("printable_area", 0)},
            {"bed_exclude", points("bed_exclude_area", 0)},
            {"wrapping_exclude", points("wrapping_exclude_area", 3)}};
}

DynamicPrintConfig OrcaEngine::selection_config()
{
    require_printer();
    if (m_sel_print.empty() || m_sel_filaments.empty())
        throw std::runtime_error("No process/filament selected");
    std::vector<std::string> names;
    for (const json &f : m_sel_filaments)
        names.push_back(f.at("name").get<std::string>());
    {
        plugins::BundleWriteGuard guard;
        m_bundle->prints.select_preset_by_name(m_sel_print, true);
        m_bundle->filaments.select_preset_by_name(names.front(), true);
        m_bundle->filament_presets = names;
    }

    DynamicPrintConfig config = m_bundle->full_config();
    auto set_option = [&config](const std::string &key, const json &value) {
        try {
            config.set_deserialize_strict(key, option_value(value));
        } catch (const std::exception &ex) {
            throw std::runtime_error("Invalid value for " + key + ": " + ex.what());
        }
    };
    // An edited list still has all of its preset's columns (per nozzle and nozzle type), but full_config() has picked
    // one per nozzle: pick the same ones, or nozzle 2 prints with nozzle 1's High Flow value.
    auto pick_columns = [&config](const std::string &key, const std::set<std::string> &keys, const DynamicPrintConfig &preset,
                                  const char *id_key, const char *variant_key, size_t stride) {
        ConfigOption *opt           = config.option(key);
        const auto   *ids           = config.option<ConfigOptionInts>(id_key);
        const auto   *variants      = config.option<ConfigOptionStrings>(variant_key);
        const auto   *preset_ids    = preset.option<ConfigOptionInts>(id_key);
        const auto   *preset_names  = preset.option<ConfigOptionStrings>(variant_key);
        if (keys.count(key) == 0 || !opt || !opt->is_vector() || !ids || !variants || !preset_ids || !preset_names)
            return;
        auto *list = static_cast<ConfigOptionVectorBase *>(opt);
        if (list->empty() || list->size() != preset_ids->values.size() * stride || ids->values.size() == preset_ids->values.size())
            return;
        const std::unique_ptr<ConfigOption> all(list->clone());
        list->resize(ids->values.size() * stride);
        for (size_t i = 0; i < ids->values.size(); ++i) {
            const size_t column = column_of(preset_ids->values, preset_names->values, ids->values[i], i < variants->values.size() ? variants->values[i] : "");
            for (size_t s = 0; s < stride; ++s)
                list->set_at(all.get(), i * stride + s, column * stride + s);
        }
    };
    const DynamicPrintConfig &print_preset = m_bundle->prints.get_edited_preset().config, &printer_preset = m_bundle->printers.get_edited_preset().config;
    for (const auto &[key, value] : m_sel_overrides.items()) {
        set_option(key, value);
        pick_columns(key, print_options_with_variant, print_preset, "print_extruder_id", "print_extruder_variant", 1);
        pick_columns(key, printer_options_with_variant_1, printer_preset, "printer_extruder_id", "printer_extruder_variant", 1);
        pick_columns(key, printer_options_with_variant_2, printer_preset, "printer_extruder_id", "printer_extruder_variant", 2);
    }

    // The slicer wants these lists to cover every slot, and a list that grows below repeats its first value.
    resize_mixed_filament_metadata(config, 0, m_sel_filaments.size());
    // Per-filament edits and colours go into their slot of the per-filament vector options.
    for (size_t i = 0; i < m_sel_filaments.size(); ++i) {
        const json &f = m_sel_filaments[i];
        json edits = f.value("overrides", json::object());
        if (f.contains("color") && f["color"].is_string() && !f["color"].get<std::string>().empty())
            edits["filament_colour"] = f["color"];
        for (const auto &[key, value] : edits.items()) {
            ConfigOption *opt = config.option(key);
            if (opt == nullptr || !opt->is_vector()) {
                set_option(key, value);
                continue;
            }
            // Parse the edited value on its own, then copy its first entry into slot i.
            std::unique_ptr<ConfigOption> single(opt->clone());
            DynamicPrintConfig tmp;
            tmp.set_key_value(key, single.release());
            try {
                tmp.set_deserialize_strict(key, option_value(value));
            } catch (const std::exception &ex) {
                throw std::runtime_error("Invalid value for " + key + ": " + ex.what());
            }
            // A list cleared in the editor by an earlier version: no text for a list of texts, else the preset's value.
            if (static_cast<const ConfigOptionVectorBase *>(tmp.option(key))->empty()) {
                auto *texts = tmp.option<ConfigOptionStrings>(key);
                if (texts == nullptr)
                    continue;
                texts->values.emplace_back();
            }
            auto *vec = static_cast<ConfigOptionVectorBase *>(opt);
            if (vec->size() <= i)
                vec->resize(i + 1, static_cast<const ConfigOptionVectorBase *>(tmp.option(key)));
            vec->set_at(tmp.option(key), i, 0);
        }
    }
    // The slicer looks a filament's values up by this list, on every printer: with one entry each filament printed with
    // the first one's temperature, pressure advance and retraction.
    one_column_each(config.option<ConfigOptionInts>("filament_self_index", true)->values,
                    config.option<ConfigOptionStrings>("filament_extruder_variant", true)->values, m_sel_filaments.size());
    if (auto *matrix = config.option<ConfigOptionFloats>("flush_volumes_matrix")) {
        const auto *nozzles   = config.option<ConfigOptionFloats>("nozzle_diameter");
        const auto  heads     = nozzles ? std::max<size_t>(1, nozzles->values.size()) : 1;
        const auto  filaments = config.option<ConfigOptionStrings>("filament_colour")->values.size();
        auto &normal = config.option<ConfigOptionFloats>("flush_multiplier", true)->values;
        auto &fast   = config.option<ConfigOptionFloats>("flush_multiplier_fast", true)->values;
        // Without an edit it is the default, 280 mm3 for every change. That one has the size for four filaments on one nozzle, so those
        // printed with it, not with the volumes for their colours that the app shows.
        if (!m_sel_overrides.contains("flush_volumes_matrix"))
            matrix->values.clear();
        align_flush_volumes(heads, filaments, normal, fast, matrix->values, [&] { return auto_flush_matrix(config); });
    }
    // A project's purge mode only where the printer has it (Tab.cpp TabPrinter::update).
    if (auto *mode = config.option<ConfigOptionEnum<PrimeVolumeMode>>("prime_volume_mode"); mode && mode->value != pvmDefault) {
        const auto *fast   = config.option<ConfigOptionBool>("support_fast_purge_mode");
        const auto *counts = dynamic_cast<const ConfigOptionVector<int> *>(config.option("extruder_max_nozzle_count"));
        const bool  several = counts && std::any_of(counts->values.begin(), counts->values.end(),
                                                    [](int v) { return v > 1 && v != ConfigOptionIntsNullable::nil_value(); });
        if (mode->value == pvmFast ? !(fast && fast->value) : !several)
            mode->value = pvmDefault;
    }
    // An active calibration test overrides whatever it needs (see OrcaExtras.cpp).
    if (m_calib_config)
        config.apply(*m_calib_config);
    // Plugin pickers store bare capability names; the dispatchers need the resolved "plugins"
    // manifest (desktop: Tab::on_value_change). No-op until the plugin runtime is started.
    config.update_plugin_manifest();
    return config;
}

std::unique_ptr<Model> OrcaEngine::plate_model(int plate) const
{
    const std::array<double, 2> origin = plate_origin(plate);
    auto model = std::make_unique<Model>();
    for (const ModelObject *obj : m_model->objects) {
        std::vector<size_t> on_plate;
        for (size_t i = 0; i < obj->instances.size(); ++i)
            if (plate_of(*obj, i) == plate)
                on_plate.push_back(i);
        if (on_plate.empty())
            continue;
        // The slicer takes an object's height from its first copy, which would cut taller ones short:
        // copies of another height go in as an object of their own.
        std::vector<std::pair<double, std::vector<size_t>>> by_height;
        for (size_t i : on_plate) {
            const double top = on_plate.size() > 1 ? obj->instance_bounding_box(i).max.z() : 0.;
            auto it = std::find_if(by_height.begin(), by_height.end(), [top](const auto &g) { return std::abs(g.first - top) < 0.001; });
            if (it == by_height.end())
                it = by_height.emplace(by_height.end(), top, std::vector<size_t>());
            it->second.push_back(i);
        }
        for (const auto &[top, copies] : by_height) {
            ModelObject *copy = model->add_object(*obj);
            copy->clear_instances();
            for (size_t i : copies) {
                ModelInstance *inst = copy->add_instance(*obj->instances[i]);
                inst->set_offset(inst->get_offset() - Vec3d(origin[0], origin[1], 0.));
            }
            copy->invalidate_bounding_box();
        }
    }
    if (auto it = m_model->plates_custom_gcodes.find(plate); it != m_model->plates_custom_gcodes.end())
        model->plates_custom_gcodes[0] = it->second;
    model->curr_plate_index = 0;
    return model;
}

namespace {

// Gives freed heap back to the system. Both allocators keep some of it for reuse: tbbmalloc has the polygon and toolpath
// points (PointsAllocator in Point.hpp), the system malloc the rest.
void release_free_heap()
{
    scalable_allocation_command(TBBMALLOC_CLEAN_ALL_BUFFERS, nullptr);
    mallopt(M_PURGE, 0);
}

/// What the engine found wrong in the finished G-code. The desktop shows these from its G-code viewer (GLCanvas3D::_set_warning_notification)
/// and, but for path conflicts, doesn't let the plate print (PartPlate::update_slice_ready_status); this app blocks all of them.
/// Print::validate() runs before slicing and can't see them.
static void add_gcode_problems(json &warnings, const GCodeProcessorResult &result, const Model &model, bool bbl)
{
    using Infos = std::map<int, std::vector<std::pair<int, int>>>; // extruder -> (filament, object label)
    const auto  &check = result.gcode_check_result;
    const auto object_names = [&](const Infos &infos) {
        std::string names;
        for (const ModelObject *obj : model.objects)
            for (const ModelInstance *inst : obj->instances) {
                bool listed = false;
                for (const auto &[extruder, items] : infos)
                    for (const auto &[filament, label] : items)
                        listed |= label == int(inst->get_labeled_id());
                if (listed) {
                    names += "\n- " + obj->name;
                    break;
                }
            }
        return names;
    };
    const auto per_nozzle = [&](const Infos &infos, const char *range) {
        for (const auto &[extruder, items] : infos) {
            std::set<int> filaments;
            for (const auto &[filament, label] : items)
                filaments.insert(filament + 1);
            std::string list;
            for (int f : filaments)
                list += (list.empty() ? "" : ", ") + std::to_string(f);
            const std::string nozzle = bbl && extruder < 2 ? (extruder == 0 ? "left nozzle" : "right nozzle") : "Tool " + std::to_string(extruder + 1);
            const bool        many   = filaments.size() > 1;
            warnings.push_back((many ? "Filaments " : "Filament ") + list + (many ? " are" : " is") + " placed in the " + nozzle +
                               ", but the generated G-code path exceeds the printable " + range + " of the " + nozzle + "." +
                               object_names(Infos{{extruder, items}}));
        }
    };
    if (check.error_code & (1 << 2))
        warnings.push_back("A G-code path goes beyond plate boundaries." + object_names(check.print_area_error_infos));
    else if (check.error_code & 1) // off the plate is out of every nozzle's reach too: said once
        per_nozzle(check.print_area_error_infos, "range");
    if (check.error_code & (1 << 3))
        warnings.push_back("A G-code path goes beyond the max print height." + object_names(check.print_height_error_infos));
    else if (check.error_code & (1 << 1))
        per_nozzle(check.print_height_error_infos, "height");
    if (check.error_code & (1 << 11))
        warnings.push_back("The print is heavier than this printer allows.");
    if (const auto &conflict = result.conflict_result) {
        char at[64]; // the height only: just the desktop's viewer fills in conflict->layer
        std::snprintf(at, sizeof(at), "Z = %.2f mm", conflict->_height);
        warnings.push_back(std::string("Conflicts of G-code paths have been found at ") + at + ". Please separate the conflicted objects farther (" +
                           conflict->_objName1 + " <-> " + conflict->_objName2 + ").");
    }
    if (const auto &filaments = result.filament_printable_reuslt.conflict_filament; !filaments.empty()) {
        std::string list;
        for (int f : filaments)
            list += (list.empty() ? "" : ", ") + std::to_string(f + 1);
        warnings.push_back((filaments.size() > 1 ? "Filaments " : "Filament ") + list + " cannot be printed directly on the surface of this plate.");
    }
}

// The slicer decides which nozzle prints a filament, and takes the filament's values for that kind of nozzle. On a
// printer whose nozzles differ in kind (X2D: direct drive and Bowden) selection_config() has them for the first nozzle
// only: this adds the preset's columns for the other kinds, with the user's edits. [calib]'s settings stay for all.
DynamicPrintConfig with_nozzle_columns(DynamicPrintConfig config, const PresetCollection &presets, const json &filaments, const DynamicPrintConfig *calib)
{
    const auto *types    = dynamic_cast<const ConfigOptionEnumsGeneric *>(config.option("extruder_type"));
    const auto *volumes  = dynamic_cast<const ConfigOptionEnumsGeneric *>(config.option("nozzle_volume_type"));
    const auto *nozzles  = config.option<ConfigOptionFloats>("nozzle_diameter");
    const auto *variants = config.option<ConfigOptionStrings>("filament_extruder_variant");
    if (!types || types->values.empty() || !volumes || volumes->values.empty() || !nozzles || !variants || variants->values.size() != filaments.size())
        return config;
    std::set<std::string> kinds;
    for (size_t i = 0; i < nozzles->values.size(); ++i)
        kinds.insert(get_extruder_variant_string(ExtruderType(types->get_at(i)), NozzleVolumeType(volumes->get_at(i))));
    if (kinds.size() < 2)
        return config;

    struct Column {
        size_t                    slot;
        const DynamicPrintConfig *preset; // null: the value the config has now
        size_t                    entry, entries; // the preset's column, of so many
    };
    std::vector<Column>      columns;
    std::vector<int>         ids;
    std::vector<std::string> names;
    auto add = [&](const Column &column, const std::string &name) {
        columns.push_back(column);
        ids.push_back(int(column.slot) + 1);
        names.push_back(name);
    };
    for (size_t slot = 0; slot < filaments.size(); ++slot) {
        const std::string &own = variants->values[slot];
        add({slot, nullptr, 0, 0}, own);
        const Preset *preset = find_preset(presets, filaments[slot].at("name").get<std::string>());
        const auto   *all    = preset ? preset->config.option<ConfigOptionStrings>("filament_extruder_variant") : nullptr;
        for (size_t i = 0; all && i < all->values.size(); ++i)
            if (all->values[i] != own && kinds.count(all->values[i]) != 0)
                add({slot, &preset->config, i, all->values.size()}, all->values[i]);
    }
    for (const std::string &key : filament_options_with_variant) {
        auto *list = dynamic_cast<ConfigOptionVectorBase *>(config.option(key));
        if (list == nullptr || list->empty())
            continue;
        const std::unique_ptr<ConfigOption> now(list->clone());
        const size_t                        slots = list->size();
        list->resize(columns.size(), now.get());
        for (size_t c = 0; c < columns.size(); ++c) {
            const Column &column = columns[c];
            list->set_at(now.get(), c, column.slot < slots ? column.slot : 0);
            if (column.preset == nullptr || (calib && calib->has(key)))
                continue;
            const json edits = filaments[column.slot].value("overrides", json::object());
            DynamicPrintConfig edited;
            if (edits.contains(key)) {
                edited.set_key_value(key, now->clone());
                edited.set_deserialize_strict(key, option_value(edits[key]));
            }
            // One edited value is for every nozzle; a whole list has the preset's columns.
            const auto *source = dynamic_cast<const ConfigOptionVectorBase *>((edits.contains(key) ? edited : *column.preset).option(key));
            if (source && column.entry < source->size() && (!edits.contains(key) || source->size() == column.entries))
                list->set_at(source, c, column.entry);
        }
    }
    config.option<ConfigOptionInts>("filament_self_index", true)->values         = ids;
    config.option<ConfigOptionStrings>("filament_extruder_variant", true)->values = names;
    return config;
}

// The slice's info keeps the sliced model for its ids; the meshes would only take memory.
struct DropMeshesOnExit
{
    std::shared_ptr<Model> model;
    ~DropMeshesOnExit()
    {
        for (ModelObject *obj : model->objects)
            obj->clear_volumes();
    }
};

struct ReleaseFreeHeapOnExit
{
    ~ReleaseFreeHeapOnExit() { release_free_heap(); }
};

} // namespace

// As Plater::generate_first_layer_bbox(). The print has no plate offset here, so all boxes are in plate coordinates.
static PlateBBoxData first_layer_boxes(Print &print, const PlateData &info, float first_layer_time, int plate)
{
    PlateBBoxData out;
    out.is_seq_print     = print.config().print_sequence.value == PrintSequence::ByObject;
    out.first_extruder   = int(print.get_tool_ordering().first_extruder());
    out.bed_type         = bed_type_to_gcode_string(print.config().curr_bed_type.value);
    out.first_layer_time = first_layer_time;
    out.nozzle_diameter  = float(print.config().nozzle_diameter.get_at(size_t(std::max(out.first_extruder, 0))));
    BoundingBoxf all;
    const auto   add = [&out, &all](BBoxData &data, const BoundingBoxBase<Vec2d> &box) {
        all.merge(box);
        data.bbox = {box.min.x(), box.min.y(), box.max.x(), box.max.y()};
        out.bbox_objs.push_back(data);
    };
    BBoxData data{};
    for (PrintObject *obj : print.objects()) {
        const BoundingBox box = obj->get_first_layer_bbox(data.area, data.layer_height, data.name);
        data.area *= SCALING_FACTOR * SCALING_FACTOR;
        data.id = int(obj->id().id);
        add(data, unscaled(box));
    }
    if (print.has_wipe_tower())
        if (const Points corners = print.first_layer_wipe_tower_corners(); corners.size() > 2) {
            data.name = "wipe_tower";
            data.id   = plate + 1000;
            add(data, unscaled(BoundingBox(corners[0], corners[2])));
        }
    out.bbox_all = {all.min.x(), all.min.y(), all.max.x(), all.max.y()};
    for (const FilamentInfo &f : info.slice_filaments_info) {
        out.filament_ids.push_back(f.id);
        out.filament_colors.push_back(f.color);
    }
    return out;
}

json OrcaEngine::slice(int plate, const std::string &gcode_out, const std::string &preview_dir, const ProgressFn &progress)
{
    const unsigned cancels = m_cancels; // before the wait for the lock
    std::lock_guard<std::mutex> lock(m_mutex);
    require_printer();
    if (plate < 0 || plate >= int(m_plates.size()))
        throw std::runtime_error("Invalid plate");
    // A cancel() from before this slice (or from the smooth blend, which shares the flag) must not stop it; one that came
    // while it waited for the lock must. cancel() counts first and sets the flag second, so one of the two is seen here.
    m_interrupt = false;
    if (m_cancels != cancels)
        throw std::runtime_error("Slicing cancelled");

    // Declared before the model, print and result, so it runs after they are gone: the next plate starts without their heap.
    ReleaseFreeHeapOnExit release_on_exit;

    const std::shared_ptr<Model> model = plate_model(plate);
    const DropMeshesOnExit drop_meshes{model};
    if (model->objects.empty())
        throw std::runtime_error("This plate is empty");

    DynamicPrintConfig config = selection_config();
    // The plate's own type, else the default the UI shows for it (default_bed_type()).
    if (!m_plates[plate].bed_type.empty())
        config.set_deserialize_strict("curr_bed_type", m_plates[plate].bed_type);
    else if (const std::string def = default_bed_type(); !def.empty())
        config.set_deserialize_strict("curr_bed_type", def);
    if (const auto tower = tower_box(config, plate)) {
        if (tower->clash)
            throw std::runtime_error("The prime tower (about " + std::to_string(int(std::lround(tower->width))) + " x " + std::to_string(int(std::lround(tower->depth))) +
                                     " mm) has no free spot on plate " + std::to_string(plate + 1) + ": every position would overlap an object." +
                                     (m_sel_filaments.size() > 4 ? " The tower grows with each of the " + std::to_string(m_sel_filaments.size()) + " filaments; a large object may need a smaller scale." : std::string()) +
                                     " Fix it by moving or removing an object, "
                                     "using fewer filaments, lowering the prime tower width in the Print settings, or turning the prime tower off.");
        // Same box the 3D view shows: the position kept on the bed with the tower's real depth, brim and cone.
        config.option<ConfigOptionFloats>("wipe_tower_x", true)->values = {tower->x};
        config.option<ConfigOptionFloats>("wipe_tower_y", true)->values = {tower->y};
    } else if (m_plates[plate].has_wipe_tower_pos) {
        config.option<ConfigOptionFloats>("wipe_tower_x", true)->values = {m_plates[plate].wipe_tower_x};
        config.option<ConfigOptionFloats>("wipe_tower_y", true)->values = {m_plates[plate].wipe_tower_y};
    }
    const size_t filament_count = m_sel_filaments.size();

    const auto &area = config.option<ConfigOptionPoints>("printable_area")->values;
    BuildVolume build_volume(area, config.opt_float("printable_height"), {}, {});
    // A belt printer's endless axis carries parts past the bed edge (PartPlate::belt_open_edge()).
    build_volume.set_open_edge(BeltTransformPipeline::infinite_axis_edge(config));
    if (model->update_print_volume_state(build_volume) == 0)
        throw std::runtime_error("No object lies completely inside the print volume");
    // The slicer leaves out every part that isn't completely inside; like the desktop, stop instead of printing without it.
    std::string outside;
    for (const ModelObject *obj : model->objects)
        for (const ModelInstance *inst : obj->instances)
            if (obj->printable && inst->printable && inst->print_volume_state != ModelInstancePVS_Inside) {
                const std::string line = "\n- " + obj->name;
                if ((outside + "\n").find(line + "\n") == std::string::npos)
                    outside += line;
            }
    if (!outside.empty())
        throw std::runtime_error("These objects lie across the edge of plate " + std::to_string(plate + 1) +
                                 " or are too tall for the printer. Move each one completely onto or off the plate, or make it smaller:" + outside);

    Print print;
    print.set_status_callback([&progress](const PrintBase::SlicingStatus &s) {
        if (s.percent >= 0)
            progress(s.percent, s.text);
    });
    print.set_machine(Machine::from_bambu_flag(m_bundle->is_bbl_vendor()));
    print.apply(*model, with_nozzle_columns(config, m_bundle->filaments, m_sel_filaments, m_calib_config.get()));
    print.set_check_multi_filaments_compatibility(!m_allow_mixed_temp);
    if (m_calib)
        print.set_calib_params(*m_calib);

    std::vector<StringObjectException> validate_warnings;
    StringObjectException              err = print.validate(&validate_warnings);
    if (!err.string.empty())
        throw std::runtime_error(err.string);
    if (print.empty())
        throw std::runtime_error("Nothing to slice");

    Model::setExtruderParams(config, int(filament_count));
    Model::setPrintSpeedTable(config, print.config());

    // Thumbnails for printer displays and web UIs, in the sizes the printer profile asks for.
    std::vector<std::array<float, 3>> colors;
    if (const auto *opt = config.option<ConfigOptionStrings>("filament_colour"))
        for (const std::string &c : opt->values)
            colors.push_back(parse_color(c));
    const Model &thumb_model = *model;
    ThumbnailsGeneratorCallback thumbnails = [&thumb_model, &colors](const ThumbnailsParams &params) {
        ThumbnailsList list;
        for (const Vec2d &size : params.sizes)
            list.push_back(render_thumbnail(thumb_model, unsigned(size.x()), unsigned(size.y()), colors));
        return list;
    };

    GCodeProcessorResult result;
    std::string          gcode_path;
    auto set_running = [this](Print *p) {
        std::lock_guard<std::mutex> cancel_lock(m_cancel_mutex);
        m_running_print = p;
    };
    set_running(&print);
    // A Cancel during the preparation above found no running print and only set the flag: stop here, not after the slice.
    if (m_interrupt) {
        set_running(nullptr);
        throw std::runtime_error("Slicing cancelled");
    }
    try {
        print.process();
        release_free_heap(); // the G-code export is the memory peak: start it without the slicing leftovers
        print.set_free_toolpaths_on_export(true); // exported once: each layer written drops its toolpaths (patch 0016)
        gcode_path = print.export_gcode(gcode_out, &result, thumbnails);
    } catch (const CanceledException &) {
        set_running(nullptr);
        throw std::runtime_error("Slicing cancelled");
    } catch (const SlicingErrors &errors) {
        // Its own message is just "Errors"; show the per-object ones (e.g. an empty first layer).
        set_running(nullptr);
        throw std::runtime_error(print.slicing_errors_message(errors));
    } catch (...) {
        set_running(nullptr);
        throw;
    }
    set_running(nullptr);

    // The file is replaced from here on, also when the preview below is cancelled, so what describes it is too.
    const auto sliced_config = std::make_shared<const DynamicPrintConfig>(config);
    m_slice_configs[plate]   = sliced_config;
    const PrintStatistics &stats = print.print_statistics();
    const auto &normal = result.print_statistics.modes[size_t(PrintEstimatedStatistics::ETimeMode::Normal)];
    // What PartPlateList::store_to_3mf_structure records for a sliced plate.
    const auto slice_info = std::make_shared<SliceInfo>();
    PlateData *info       = &slice_info->plate;
    info->gcode_prediction        = std::to_string(int(normal.time));
    info->first_layer_time        = std::to_string(result.initial_layer_time);
    if (stats.total_weight != 0.) {
        char weight[32];
        std::snprintf(weight, sizeof(weight), "%.2f", stats.total_weight);
        info->gcode_weight = weight;
    }
    // The desktop sets this from its viewer; the engine leaves it false.
    info->toolpath_outside        = (result.gcode_check_result.error_code & ((1 << 2) | (1 << 3))) != 0;
    info->is_label_object_enabled = result.label_object_enabled;
    info->is_support_used         = print.is_support_used();
    info->parse_filament_info(&result);
    // The mixes used, which the list above names only by their parts (PartPlate.cpp store_to_3mf_structure).
    for (const unsigned slot : result.used_mixed_filaments) {
        auto text = [&config, slot](const char *key) {
            const auto *option = config.option<ConfigOptionStrings>(key);
            return option && slot < option->values.size() ? option->values[slot] : std::string();
        };
        PlateMixedFilamentInfo mix;
        mix.id         = int(slot) + 1;
        mix.type       = text("filament_type");
        mix.color      = text("filament_colour");
        mix.components = text("filament_mixed_components");
        info->mixed_filaments_info.push_back(std::move(mix));
    }
    // Set above from the same two; a printer without plate types has none to name.
    if (!m_plates[plate].bed_type.empty() || !default_bed_type().empty())
        info->config.set_deserialize_strict("curr_bed_type", config.opt_serialize("curr_bed_type"));
    info->filament_maps            = print.get_filament_maps(); // the slicer's choice of nozzles, not the config's
    info->timelapse_warning_code   = result.timelapse_warning_code;
    info->limit_filament_maps      = result.limit_filament_maps;
    info->layer_filaments          = result.layer_filaments;
    info->filament_change_sequence = result.filament_change_sequence;
    info->nozzle_change_sequence   = result.nozzle_change_sequence;
    info->optimal_assignment       = result.optimal_assignment;
    slice_info->config = sliced_config;
    slice_info->model  = model;
    describe_slice(*slice_info, colors);
    slice_info->first_layer  = first_layer_boxes(print, *info, result.initial_layer_time, plate);
    m_slice_info[gcode_path] = slice_info;

    // Print::cancel() is a no-op once process() returned, so Cancel during the preview is seen through m_interrupt.
    if (m_interrupt)
        throw std::runtime_error("Slicing cancelled");
    progress(100, "Done");

    // The G-code is written: free the layers and toolpaths (GBs on a dense plate) before the preview files are made.
    // clear() keeps what is still read below, print_statistics() and is_support_used().
    print.clear();
    release_free_heap();

    json out = write_preview(result, preview_dir, &m_interrupt);

    json warnings = json::array();
    for (const auto &w : validate_warnings)
        warnings.push_back(w.string);
    // Two notes the desktop asks about when sending (SelectMachine.cpp, texts of Plater::get_slice_warning_string).
    // Left out: the bed note (any PLA on a warm bed, the desktop shows it nowhere) and the traditional timelapse one.
    for (const auto &w : result.warnings) {
        if (w.msg == NOZZLE_HRC_CHECKER)
            warnings.push_back("The nozzle hardness required by the filament is higher than the default nozzle hardness of the printer. Please "
                               "replace the hardened nozzle or filament, otherwise, the nozzle will be worn down or damaged.");
        else if (w.msg == SMOOTH_TIMELAPSE_WITHOUT_PRIME_TOWER)
            warnings.push_back("Smooth mode for timelapse is enabled, but the prime tower is off, which may cause print defects. Please enable the "
                               "prime tower, re-slice and print again.");
    }
    json blockers = json::array();
    add_gcode_problems(blockers, result, *model, m_bundle->is_bbl_vendor());
    warnings.insert(warnings.end(), blockers.begin(), blockers.end());

    json roles = json::array();
    for (auto &r : out["roles"]) {
        const auto role = ExtrusionRole(r["role"].get<int>());
        if (auto it = result.print_statistics.used_filaments_per_role.find(role); it != result.print_statistics.used_filaments_per_role.end()) {
            r["filament_m"] = it->second.first;
            r["filament_g"] = it->second.second;
        }
        roles.push_back(r);
    }
    json per_filament = json::array();
    for (size_t i = 0; i < filament_count; ++i) {
        double m = 0., g = 0.;
        if (auto it = result.print_statistics.total_volumes_per_extruder.find(i); it != result.print_statistics.total_volumes_per_extruder.end()) {
            const double d = config.option<ConfigOptionFloats>("filament_diameter")->get_at(i);
            const double density = config.option<ConfigOptionFloats>("filament_density")->get_at(i);
            m = it->second / (M_PI * d * d / 4.) / 1000.;
            g = it->second * density / 1000.;
        }
        per_filament.push_back({{"m", m}, {"g", g}});
    }
    out["roles"]        = roles;
    out["filaments"]    = per_filament;
    out["gcode"]        = gcode_path;
    out["print_time_s"] = normal.time;
    out["filament_mm"]  = stats.total_used_filament;
    out["filament_g"]   = stats.total_weight;
    out["cost"]         = stats.total_cost;
    out["warnings"]     = warnings;
    out["blockers"]     = blockers;

    const std::array<double, 2> origin = plate_origin(plate);
    out["origin"]       = {origin[0], origin[1]};
    return out;
}

void OrcaEngine::cancel()
{
    ++m_cancels; // before the flag: see slice()
    m_interrupt = true;
    std::lock_guard<std::mutex> cancel_lock(m_cancel_mutex);
    if (m_running_print)
        m_running_print->cancel();
}

std::shared_ptr<const DynamicPrintConfig> OrcaEngine::slice_config(int plate)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    auto                        it = m_slice_configs.find(plate);
    return it == m_slice_configs.end() ? nullptr : it->second;
}

} // namespace orca
