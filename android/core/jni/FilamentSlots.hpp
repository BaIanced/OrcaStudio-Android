#pragma once

// Removing filament slots: the filament numbers a model holds move with the slots, as on the desktop (Sidebar::delete_filament and
// Plater::on_filaments_delete, src-orca Plater.cpp). Templates without libslic3r, so tests/filament_slots_test.cpp runs them on
// stand-ins. A slot is counted from 0, a number in a setting or in painting from 1, where 0 = none or the object's own.

#include <algorithm>
#include <cstddef>
#include <initializer_list>
#include <set>
#include <vector>

namespace orca::filamentslots {

// What [number] is called once [slots] went, one after the other (each counted in the list the ones before it left); 0 = it went.
inline int number_after(int number, const std::vector<int> &slots)
{
    for (int slot : slots) {
        if (number == slot + 1)
            return 0;
        if (number > slot + 1)
            --number;
    }
    return number;
}

// Painted colours: a colour above a removed one moves down, what was painted in a removed one (or in one past the [count] slots
// there were) is unpainted again and prints in the part's own filament (TriangleSelector::deserialize).
template<class StateMap> StateMap painted_after(const std::vector<int> &slots, int count)
{
    StateMap map;
    for (std::size_t state = 0; state < map.size(); ++state)
        map[state] = typename StateMap::value_type(int(state) > count ? 0 : number_after(int(state), slots));
    return map;
}

// [key] of [config]: a number of a removed slot, or of none of the [count] there were, becomes [gone], or the setting goes when [gone] is negative.
template<class Config> void renumber(Config &config, const char *key, const std::vector<int> &slots, int count, int gone)
{
    if (!config.has(key))
        return;
    const int number = config.opt_int(key);
    if (number <= 0)
        return;
    const int now = number > count ? 0 : number_after(number, slots);
    if (now == 0 && gone < 0)
        config.erase(key);
    else if (const int next = now == 0 ? gone : now; next != number)
        config.set(key, next);
}

// The process settings an object, part or layer range may have of its own.
template<class Config> void renumber_features(Config &config, const std::vector<int> &slots, int count)
{
    // remap_feature_filaments (FilamentMixer.hpp): a removed one inherits again.
    for (const char *key : {"outer_wall_filament_id", "inner_wall_filament_id", "sparse_infill_filament_id", "internal_solid_filament_id",
                            "top_surface_filament_id", "bottom_surface_filament_id"})
        renumber(config, key, slots, count, 0);
    for (const char *key : {"support_filament", "support_interface_filament", "brim_filament_id"})
        renumber(config, key, slots, count, -1);
}

// Every filament number of [model] after [slots] of its [count] filament slots went: objects, parts and their painting, layer ranges
// and filament changes at a height ([tool_change]). What printed with a removed slot prints with the first one, a layer range with
// its object's (ObjectList::update_filament_values_for_items_when_delete_filament); filament changes to a removed one go.
template<class StateMap, class Model, class GcodeType>
void renumber_model(Model &model, const std::vector<int> &slots, int count, GcodeType tool_change)
{
    for (auto &material : model.materials)
        renumber_features(material.second->config, slots, count);
    const StateMap painted = painted_after<StateMap>(slots, count);
    for (auto &object : model.objects) {
        renumber_features(object->config, slots, count);
        renumber(object->config, "extruder", slots, count, 1);
        for (auto &range : object->layer_config_ranges) {
            renumber_features(range.second, slots, count);
            renumber(range.second, "extruder", slots, count, 0);
        }
        for (auto &volume : object->volumes) {
            renumber_features(volume->config, slots, count);
            // One that was past the slots already (ModelVolume::update_extruder_count_when_delete_filament).
            if (volume->config.has("extruder") && volume->config.opt_int("extruder") > count)
                volume->config.erase("extruder");
            else
                renumber(volume->config, "extruder", slots, count, 1);
            if (!volume->mmu_segmentation_facets.empty())
                volume->mmu_segmentation_facets.remap_states(*volume, painted);
        }
    }
    for (auto &plate : model.plates_custom_gcodes) {
        auto &items = plate.second.gcodes;
        items.erase(std::remove_if(items.begin(), items.end(), [&](const auto &item) {
            return item.type == tool_change && item.extruder > 0 && number_after(item.extruder, slots) == 0;
        }), items.end());
        for (auto &item : items)
            if (item.type == tool_change)
                item.extruder = number_after(item.extruder, slots);
    }
}

// Adds the filaments [object] prints with to [used], as PartPlate::get_extruders and Print::extruders count them: its parts and
// modifiers with their painting, its layer ranges, single features, supports and brim. [print] holds the settings of the whole print,
// [count] is the number of slots, [number](config, key) reads a number or switch (-1 = not set there), [painted](volume) the painted
// colours, [no_brim] is the brim type for none. An object's number past the last slot prints with filament 1.
template<class Object, class Config, class Number, class Painted>
void add_used(std::set<int> &used, const Object &object, const Config &print, int count, int no_brim, Number number, Painted painted)
{
    const auto add = [&](int filament) {
        if (filament > 0)
            used.insert(filament <= count ? filament : 1);
    };
    // The object's own setting, else the print's; the first of [keys] that names a filament.
    const auto of_object = [&](std::initializer_list<const char *> keys, int past_last = 0) {
        for (const char *key : keys)
            if (const int own = number(object.config, key); own > 0)
                return add(own);
        for (const char *key : keys)
            if (const int all = number(print, key); all > 0)
                return add(all <= count ? all : past_last);
    };
    const auto features = [&](const auto &config) {
        for (const char *key : {"outer_wall_filament_id", "inner_wall_filament_id", "sparse_infill_filament_id", "internal_solid_filament_id",
                                "top_surface_filament_id", "bottom_surface_filament_id"})
            add(number(config, key));
    };
    const int own = number(object.config, "extruder");
    for (const auto &volume : object.volumes) {
        if (!volume->is_model_part() && !volume->is_region_modifier())
            continue;
        const int filament = number(volume->config, "extruder");
        add(filament > 0 ? filament : own > 0 ? own : 1);
        for (const int colour : painted(*volume))
            add(colour);
        features(volume->config);
    }
    for (const auto &range : object.layer_config_ranges) {
        add(number(range.second, "extruder"));
        features(range.second);
    }
    of_object({"outer_wall_filament_id", "inner_wall_filament_id"});
    of_object({"inner_wall_filament_id", "outer_wall_filament_id"});
    for (const char *key : {"sparse_infill_filament_id", "internal_solid_filament_id", "top_surface_filament_id", "bottom_surface_filament_id"})
        of_object({key});
    const int  support = number(object.config, "enable_support"), raft = number(object.config, "raft_layers");
    const bool own_support = support >= 0 || raft >= 0;
    if (own_support ? support > 0 || raft > 0 : number(print, "enable_support") > 0 || number(print, "raft_layers") > 0) {
        of_object({"support_filament"}, count);
        of_object({"support_interface_filament"}, count);
    }
    const int brim_type = number(object.config, "brim_type"), brim = number(object.config, "brim_filament_id");
    if ((brim_type >= 0 ? brim_type : number(print, "brim_type")) != no_brim)
        if (const int filament = brim >= 0 ? brim : number(print, "brim_filament_id"); filament <= count)
            add(filament);
}

} // namespace orca::filamentslots
