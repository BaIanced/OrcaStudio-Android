// Standalone checks of MeshDeform.hpp (no libslic3r): g++ -std=c++17 -I../jni mesh_deform_test.cpp && ./a.out
#include "MeshDeform.hpp"

#include <cassert>
#include <cstdio>
#include <map>

using namespace meshdeform;

// A closed box of 10 x 10 x 40 mm, standing on z = 5 around x = 20, y = 30.
static Mesh bar()
{
    Mesh m;
    for (int i = 0; i < 8; ++i)
        m.vertices.push_back({15. + 10 * (i & 1), 25. + 10 * ((i >> 1) & 1), 5. + 40 * ((i >> 2) & 1)});
    const int quads[6][4] = {{0, 2, 3, 1}, {4, 5, 7, 6}, {0, 1, 5, 4}, {2, 6, 7, 3}, {0, 4, 6, 2}, {1, 3, 7, 5}};
    for (const auto &q : quads) {
        m.faces.push_back({q[0], q[1], q[2]});
        m.faces.push_back({q[0], q[2], q[3]});
    }
    return m;
}

// Every edge is used once in each direction: no hole, no T-junction, no turned triangle.
static bool closed(const Mesh &m)
{
    std::map<std::pair<int, int>, int> edges;
    for (const auto &f : m.faces)
        for (int k = 0; k < 3; ++k)
            ++edges[{f[size_t(k)], f[size_t((k + 1) % 3)]}];
    for (const auto &[e, n] : edges)
        if (n != 1 || !edges.count({e.second, e.first}))
            return false;
    return true;
}

static bool near(double a, double b, double eps = 1e-6) { return std::abs(a - b) <= eps; }
static bool near(const Vec3 &v, double x, double y, double z) { return near(v.x, x) && near(v.y, y) && near(v.z, z); }

static Mesh deformed(Kind kind, int axis, double amount)
{
    Mesh m = bar();
    const size_t n = deform(m, {kind, axis, amount, 0., 0});
    assert(n == m.faces.size() && n > 12);
    assert(closed(m));
    return m;
}

int main()
{
    assert(near(signed_volume(bar()), 4000.));

    // The corners keep their numbers: 0 is the low one, 7 the high one.
    const Mesh taper = deformed(Kind::Taper, 2, 0.5);
    assert(near(taper.vertices[0], 15., 25., 5.));
    assert(near(taper.vertices[7], 22.5, 32.5, 45.));
    assert(near(signed_volume(taper), 40. / 3. * (100. + 50. + 25.), 1e-3)); // a frustum

    const Mesh twist = deformed(Kind::Twist, 2, 90.); // counter-clockwise from above
    assert(near(twist.vertices[0], 15., 25., 5.));
    assert(near(twist.vertices[7], 15., 35., 45.));
    assert(near(signed_volume(twist), 4000., 8.));

    // The bar's middle line keeps its length and becomes a quarter circle towards +X.
    const double r = 40. / (detail::kPi / 2.);
    const Mesh bend = deformed(Kind::Bend, 2, 90.);
    assert(near(bend.vertices[0], 15., 25., 5.));
    assert(near(bend.vertices[7], 20. + r, 35., 5. + r - 5.));
    assert(near(signed_volume(bend), 4000., 8.));

    // Along X it bends up.
    const double rx = 10. / (detail::kPi / 2.);
    assert(near(deformed(Kind::Bend, 0, 90.).vertices[7], 15. + rx - 20., 35., 25. + rx));

    // Several parts warped as one use their common box: the half of a bar turns by half the angle.
    Mesh half = bar();
    warp(half, {Kind::Twist, 2, 180., 0., 0}, {15., 25., 5.}, {25., 35., 85.});
    assert(near(half.vertices[7], 15., 35., 45.));

    // A refused call leaves the mesh alone.
    for (const Params &p : {Params{Kind::Taper, 2, 0., 0., 0}, Params{Kind::Bend, 3, 10., 0., 0}}) {
        Mesh m = bar();
        bool thrown = false;
        try { deform(m, p); } catch (const std::invalid_argument &) { thrown = true; }
        assert(thrown && m.faces.size() == 12 && m.vertices.size() == 8);
    }
    std::puts("mesh_deform_test ok");
}
