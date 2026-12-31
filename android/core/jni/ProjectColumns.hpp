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

// A process setting with one column per nozzle type in a project ([ids], [variants], [values] as text) against its
// preset's: empty when no nozzle prints with another value, else the project's value, one per nozzle when they differ.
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
    bool       edited = false, same = true;
    std::string first, all;
    for (int nozzle = 1; nozzle <= nozzles; ++nozzle) {
        const std::size_t preset = column_of(preset_ids, preset_variants, nozzle, "");
        const std::string value  = at(values, column_of(ids, variants, nozzle, preset < preset_variants.size() ? preset_variants[preset] : ""));
        edited |= value != at(preset_values, preset);
        if (nozzle == 1)
            first = value;
        same &= value == first;
        all += (nozzle > 1 ? "," : "") + value;
    }
    return !edited ? "" : same ? first : all;
}

} // namespace orca
