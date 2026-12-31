#pragma once

#include <cmath>
#include <cstddef>
#include <vector>

namespace orca {

// ToolOrdering splits the matrix by nozzle count, but GCode::append_full_config
// splits it by the active multiplier count. Keep both purge modes in sync.
template<class MakeBlock>
void align_flush_volumes(std::size_t nozzles, std::size_t filaments, std::vector<double> &normal,
                         std::vector<double> &fast, std::vector<double> &matrix, MakeBlock make_block)
{
    if (!nozzles || !filaments)
        return;

    // A single configured value applies to every nozzle. Use PrintConfig's
    // defaults only for empty lists and preserve distinct per-nozzle values.
    normal.resize(nozzles, normal.empty() ? 0.3 : normal.front());
    fast.resize(nozzles, fast.empty() ? 1.2 : fast.front());

    const std::size_t block = filaments * filaments;
    if (matrix.size() == block * nozzles)
        return;

    // Rebuild invalid matrices even for a single filament (ToolOrdering reads it).
    const auto first = make_block();
    matrix.clear();
    for (std::size_t i = 0; i < nozzles; ++i)
        matrix.insert(matrix.end(), first.begin(), first.end());
}

// Whether [matrix] (one block per nozzle) holds other volumes than [automatic] (one block) gives, in whole mm3 as the
// app shows and stores them. [preset]: the option's default, which older versions of the app saved for four filaments: nobody set it.
inline bool flush_set_by_hand(const std::vector<double> &matrix, const std::vector<double> &automatic, const std::vector<double> &preset)
{
    if (matrix == preset || automatic.empty() || matrix.empty() || matrix.size() % automatic.size() != 0)
        return false;
    for (std::size_t i = 0; i < matrix.size(); ++i)
        if (std::lround(matrix[i]) != std::lround(automatic[i % automatic.size()]))
            return true;
    return false;
}

} // namespace orca
