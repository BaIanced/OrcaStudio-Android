#pragma once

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

} // namespace orca
