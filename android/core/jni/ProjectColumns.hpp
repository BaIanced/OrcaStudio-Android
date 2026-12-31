#pragma once

#include <algorithm>
#include <cstddef>
#include <string>
#include <vector>

namespace orca {

// Presets and desktop projects hold some settings once per column: one for each nozzle (or filament) and nozzle type,
// e.g. ids {1, 1, 2, 2} with variants {Standard, High Flow, Standard, High Flow}. The column of [id] with [variant],
// else the first one of [id], else 0.
inline std::size_t column_of(const std::vector<int> &ids, const std::vector<std::string> &variants, int id, const std::string &variant)
{
    std::size_t first = ids.size();
    for (std::size_t i = 0; i < ids.size(); ++i) {
        if (ids[i] != id)
            continue;
        if (i < variants.size() && variants[i] == variant)
            return i;
        if (first == ids.size())
            first = i;
    }
    return first < ids.size() ? first : 0;
}

// Where filament [slot] (from 0) has its value in a project's list of [size] entries: in its own column when the list
// has one entry per column ([ids] is filament_self_index), else the lists have one entry per filament.
inline std::size_t slot_entry(const std::vector<int> &ids, const std::vector<std::string> &variants, std::size_t size, std::size_t slot,
                              const std::string &variant)
{
    return size == ids.size() ? column_of(ids, variants, int(slot) + 1, variant) : slot;
}

// One column for each of [filaments]: PresetBundle::full_config() picks each filament's values, but leaves its
// filament_self_index with one entry for any number of filaments.
inline void one_column_each(std::vector<int> &ids, std::vector<std::string> &variants, std::size_t filaments)
{
    if (ids.size() != filaments) {
        ids.resize(filaments);
        for (std::size_t i = 0; i < filaments; ++i)
            ids[i] = int(i) + 1;
    }
    if (variants.size() != filaments)
        variants.resize(filaments, variants.empty() ? std::string("Direct Drive Standard") : variants.front());
}

// A process setting with one column per nozzle type in a project ([ids], [variants], [values] as text) against its
// preset's: empty when no nozzle prints with another value, else the project's value, or when the nozzles differ
// all of the preset's columns with each nozzle's value in its own (one per nozzle if the preset has no such lists).
// The app prints with the first nozzle type the preset lists for a nozzle.
inline std::string nozzle_edit(const std::vector<int> &ids, const std::vector<std::string> &variants, const std::vector<std::string> &values,
                               const std::vector<int> &preset_ids, const std::vector<std::string> &preset_variants,
                               const std::vector<std::string> &preset_values)
{
    if (values.empty() || preset_values.empty())
        return {};
    auto at = [](const std::vector<std::string> &v, std::size_t i) { return v[i < v.size() ? i : 0]; };
    // Every nozzle has a column, so an odd id from a file cannot make this loop long.
    const int  last    = ids.empty() ? 1 : *std::max_element(ids.begin(), ids.end());
    const int  nozzles = std::clamp(last, 1, std::max(1, int(ids.size())));
    // A list with less than the preset's columns loses the right nozzle's value once it is saved as a preset.
    const bool               full = preset_values.size() == preset_ids.size() && preset_values.size() > std::size_t(nozzles);
    std::vector<std::string> columns = full ? preset_values : std::vector<std::string>(std::size_t(nozzles));
    bool                     edited = false, same = true;
    std::string              first;
    for (int nozzle = 1; nozzle <= nozzles; ++nozzle) {
        const std::size_t preset = column_of(preset_ids, preset_variants, nozzle, "");
        const std::string value  = at(values, column_of(ids, variants, nozzle, preset < preset_variants.size() ? preset_variants[preset] : ""));
        edited |= value != at(preset_values, preset);
        if (nozzle == 1)
            first = value;
        same &= value == first;
        columns[full ? preset : std::size_t(nozzle - 1)] = value;
    }
    if (!edited || same)
        return edited ? first : "";
    std::string all;
    for (std::size_t i = 0; i < columns.size(); ++i)
        all += (i > 0 ? "," : "") + columns[i];
    return all;
}

} // namespace orca
