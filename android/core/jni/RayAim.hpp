#pragma once

namespace orca {

// [dir] (unit length) with no component exactly zero. libslic3r's ray against box test multiplies by 1 / component: with a
// zero component and the ray on the box's side that is 0 * inf = NaN, a miss, so a ray straight down onto a vertex or an
// axis-parallel edge went through the mesh. 1e-9 moves the ray by a millionth of a mm over a metre.
template<class V> V off_axis(V dir)
{
    for (int i = 0; i < 3; ++i)
        if (dir[i] == 0.)
            dir[i] = 1e-9;
    return dir;
}

} // namespace orca
