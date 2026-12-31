#pragma once

// Where the painting of a coded part may lie after its code changed: a top that is 10 mm higher is still the top.
// Each guess moves the outer faces of the old mesh onto those of the new one, along some of the axes. Used by
// OrcaEngine::replace_mesh, which keeps the guess that saves the most painting.

#include <array>
#include <cmath>
#include <cstddef>
#include <type_traits>
#include <vector>

namespace paintfollow {

struct Box {
    std::array<double, 3> min, max;
};

// The axes to try, as bits (1 = x, 2 = y, 4 = z), fewest first: only those along which the box changed. Starts with 0, no move.
inline std::vector<unsigned> axes_to_try(const Box &from, const Box &to)
{
    unsigned changed = 0;
    for (size_t a = 0; a < 3; ++a)
        if (std::abs(from.min[a] - to.min[a]) > 1e-3 || std::abs(from.max[a] - to.max[a]) > 1e-3)
            changed |= 1u << a;
    std::vector<unsigned> out;
    for (int count = 0; count <= 3; ++count)
        for (unsigned axes = 0; axes < 8; ++axes)
            if ((axes & ~changed) == 0 && int((axes & 1) + (axes >> 1 & 1) + (axes >> 2 & 1)) == count)
                out.push_back(axes);
    return out;
}

// Moves the points on a side of [from] to the same side of [to], along the [axes] (bits) only. Points between the sides stay.
template<class Points> void move_sides(Points &points, const Box &from, const Box &to, unsigned axes)
{
    for (auto &p : points)
        for (size_t a = 0; a < 3; ++a) {
            if (!(axes >> a & 1))
                continue;
            using T = std::decay_t<decltype(p[a])>;
            if (std::abs(double(p[a]) - from.min[a]) < 2e-3)
                p[a] = T(to.min[a]);
            else if (std::abs(double(p[a]) - from.max[a]) < 2e-3)
                p[a] = T(to.max[a]);
        }
}

} // namespace paintfollow
