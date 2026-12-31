// Standalone checks of FilamentSlots.hpp, the filament numbers of a model after slots were removed (no libslic3r):
// g++ -std=c++17 -I../jni filament_slots_test.cpp && ./a.out
// The stand-ins have the members of libslic3r's Model and ModelConfig that the header uses.
#include "FilamentSlots.hpp"

#include <array>
#include <cassert>
#include <map>
#include <memory>
#include <string>

using namespace orca::filamentslots;

enum class State : signed char { NONE = 0, MAX = 32 };
using StateMap = std::array<State, 33>;
enum GcodeType { Pause, ToolChange };

struct Config
{
    std::map<std::string, int> values;
    bool has(const std::string &key) const { return values.count(key) > 0; }
    int  opt_int(const std::string &key) const { return values.at(key); }
    void set(const std::string &key, int value) { values[key] = value; }
    bool erase(const std::string &key) { return values.erase(key) > 0; }
};
struct Volume;
struct Facets
{
    std::vector<int> states;
    int              remaps = 0;
    bool             empty() const { return states.empty(); }
    void             remap_states(const Volume &, const StateMap &map)
    {
        ++remaps;
        for (int &s : states)
            s = int(map[s]);
    }
};
struct Volume
{
    Config config;
    Facets mmu_segmentation_facets;
    bool   part = true, modifier = false;
    bool   is_model_part() const { return part; }
    bool   is_region_modifier() const { return modifier; }
};
struct Object
{
    Config                                      config;
    std::map<std::pair<double, double>, Config> layer_config_ranges;
    std::vector<std::shared_ptr<Volume>>        volumes;
};
struct Material { Config config; };
struct Item { GcodeType type; int extruder; };
struct Gcodes { std::vector<Item> gcodes; };
struct Model
{
    std::map<std::string, std::shared_ptr<Material>> materials;
    std::vector<std::shared_ptr<Object>>             objects;
    std::map<int, Gcodes>                            plates_custom_gcodes;
};

static void remove(Model &m, const std::vector<int> &slots, int count) { renumber_model<StateMap>(m, slots, count, ToolChange); }

static Volume &part(Object &o, int extruder, std::vector<int> painted = {})
{
    o.volumes.push_back(std::make_shared<Volume>());
    if (extruder >= 0)
        o.volumes.back()->config.set("extruder", extruder);
    o.volumes.back()->mmu_segmentation_facets.states = std::move(painted);
    return *o.volumes.back();
}

static std::set<int> used(const Object &o, const Config &print = {}, int count = 4)
{
    const int     no_brim = 6;
    std::set<int> found;
    add_used(found, o, print, count, no_brim,
             [](const Config &c, const char *key) { return c.has(key) ? c.opt_int(key) : -1; },
             [](const Volume &v) { return v.mmu_segmentation_facets.states; });
    return found;
}
static Config config(std::map<std::string, int> values) { return Config{std::move(values)}; }

// The last slots go (a sync or a printer with fewer): what named them or one past them is the first filament's or the object's.
static void check_fewer()
{
    Model m;
    m.objects.push_back(std::make_shared<Object>());
    Object &o = *m.objects.back();
    o.config.set("extruder", 6);
    o.config.set("support_filament", 6);
    o.config.set("top_surface_filament_id", 6);
    o.layer_config_ranges[{1., 2.}] = config({{"extruder", 6}});
    o.layer_config_ranges[{2., 3.}] = config({{"extruder", 2}});
    remove(m, {3, 2}, 4);
    assert(o.config.opt_int("extruder") == 1 && !o.config.has("support_filament") && o.config.opt_int("top_surface_filament_id") == 0);
    assert((o.layer_config_ranges[{1., 2.}].opt_int("extruder") == 0 && o.layer_config_ranges[{2., 3.}].opt_int("extruder") == 2));
}

static void check_used()
{
    using Set = std::set<int>;
    Object o;
    part(o, -1);
    assert(used(o) == Set{1});
    o.config.set("extruder", 2);
    assert(used(o) == Set{2});
    part(o, 9, {3});
    assert((used(o) == Set{1, 2, 3}));

    // A modifier counts, a support blocker does not.
    Object m;
    part(m, 1);
    Volume &modifier = part(m, 3);
    modifier.part = false;
    assert(used(m) == Set{1});
    modifier.modifier = true;
    assert((used(m) == Set{1, 3}));
    m.layer_config_ranges[{1., 2.}] = config({{"extruder", 0}, {"top_surface_filament_id", 4}});
    assert((used(m) == Set{1, 3, 4}));

    // Supports: the object's switch before the print's, and only while they are on.
    Object s;
    part(s, 1);
    const Config support = config({{"support_filament", 2}, {"support_interface_filament", 3}, {"brim_type", 6}});
    assert(used(s, support) == Set{1});
    Config on = support;
    on.set("enable_support", 1);
    assert((used(s, on) == Set{1, 2, 3}));
    assert((used(s, on, 2) == Set{1, 2}));
    s.config.set("support_filament", 4);
    assert((used(s, on) == Set{1, 3, 4}));
    s.config.set("enable_support", 0);
    assert(used(s, on) == Set{1});
    s.config.set("raft_layers", 2);
    assert((used(s, support) == Set{1, 3, 4}));

    // Features and brim: the object's before the print's, one past the last slot of the print is none.
    Object f;
    part(f, 1);
    assert((used(f, config({{"inner_wall_filament_id", 2}, {"brim_type", 0}, {"brim_filament_id", 3}})) == Set{1, 2, 3}));
    assert(used(f, config({{"inner_wall_filament_id", 5}, {"brim_type", 0}, {"brim_filament_id", 5}})) == Set{1});
    f.config.set("brim_type", 6);
    f.config.set("inner_wall_filament_id", 4);
    assert((used(f, config({{"outer_wall_filament_id", 2}, {"brim_type", 0}, {"brim_filament_id", 3}})) == Set{1, 4}));
}

int main()
{
    check_used();
    check_fewer();
    // One slot, then several, each counted in the list the ones before it left (the last ones go from the end).
    assert(number_after(0, {0}) == 0 && number_after(1, {1}) == 1 && number_after(2, {1}) == 0 && number_after(3, {1}) == 2);
    assert(number_after(4, {3, 2}) == 0 && number_after(3, {3, 2}) == 0 && number_after(2, {3, 2}) == 2);
    assert(number_after(3, {0, 0}) == 1 && number_after(2, {0, 0}) == 0);

    // Slots A B C D, B goes: painted colours follow, B's paint goes back to the part's own filament.
    Model m;
    m.objects.push_back(std::make_shared<Object>());
    Object &o = *m.objects.back();
    o.config.set("extruder", 2);
    o.config.set("support_filament", 2);
    o.config.set("support_interface_filament", 4);
    o.config.set("brim_filament_id", 0);
    o.config.set("wall_loops", 3);
    Volume &painted = part(o, 3, {0, 1, 2, 3, 4, 7, 32});
    Volume &own     = part(o, -1);
    Volume &removed = part(o, 2);
    Volume &zero    = part(o, 0);
    Volume &past    = part(o, 5);
    painted.config.set("outer_wall_filament_id", 4);
    painted.config.set("inner_wall_filament_id", 2);
    painted.config.set("brim_filament_id", 2);
    Config &low = o.layer_config_ranges[{0., 1.}], &high = o.layer_config_ranges[{1., 2.}], &plain = o.layer_config_ranges[{2., 3.}];
    low.set("extruder", 2);
    high.set("extruder", 4);
    plain.set("layer_height", 2);
    plain.set("inner_wall_filament_id", 3);
    m.materials["m"] = std::make_shared<Material>();
    m.materials["m"]->config.set("sparse_infill_filament_id", 3);
    m.plates_custom_gcodes[1].gcodes = {{Pause, 2}, {ToolChange, 2}, {ToolChange, 4}, {ToolChange, 1}, {Pause, 4}};
    remove(m, {1}, 4);

    assert((painted.mmu_segmentation_facets.states == std::vector<int>{0, 1, 0, 2, 3, 0, 0})); // 7 and 32 had no slot
    assert(o.config.opt_int("extruder") == 1);
    assert(!o.config.has("support_filament") && o.config.opt_int("support_interface_filament") == 3);
    assert(o.config.opt_int("brim_filament_id") == 0 && o.config.opt_int("wall_loops") == 3);
    assert(painted.config.opt_int("extruder") == 2 && painted.config.opt_int("outer_wall_filament_id") == 3);
    assert(painted.config.opt_int("inner_wall_filament_id") == 0 && !painted.config.has("brim_filament_id"));
    assert(!own.config.has("extruder") && own.mmu_segmentation_facets.remaps == 0);
    assert(removed.config.opt_int("extruder") == 1 && zero.config.opt_int("extruder") == 0 && !past.config.has("extruder"));
    assert(low.opt_int("extruder") == 0 && high.opt_int("extruder") == 3 && !plain.has("extruder") && plain.opt_int("inner_wall_filament_id") == 2);
    assert(m.materials["m"]->config.opt_int("sparse_infill_filament_id") == 2);
    const std::vector<Item> &items = m.plates_custom_gcodes[1].gcodes;
    assert(items.size() == 4 && items[0].type == Pause && items[0].extruder == 2 && items[1].extruder == 3 && items[2].extruder == 1 && items[3].extruder == 4);

    // The first slot goes: the numbers above it move down, its own parts stay on the first one.
    Model  first;
    first.objects.push_back(std::make_shared<Object>());
    Volume &a = part(*first.objects.back(), 1, {1, 2});
    remove(first, {0}, 2);
    assert(a.config.opt_int("extruder") == 1 && (a.mmu_segmentation_facets.states == std::vector<int>{0, 1}));

    // Down from four slots to two in one step.
    Model two;
    two.objects.push_back(std::make_shared<Object>());
    Volume &b = part(*two.objects.back(), 4, {1, 2, 3, 4});
    Volume &c = part(*two.objects.back(), 2);
    remove(two, {3, 2}, 4);
    assert(b.config.opt_int("extruder") == 1 && c.config.opt_int("extruder") == 2);
    assert((b.mmu_segmentation_facets.states == std::vector<int>{1, 2, 0, 0}) && b.mmu_segmentation_facets.remaps == 1);
    return 0;
}
