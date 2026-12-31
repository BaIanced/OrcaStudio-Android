// Standalone checks of MeshSculpt.hpp, the sculpt brushes (no libslic3r):
// g++ -std=c++17 -I../jni mesh_sculpt_test.cpp && ./a.out
#include "MeshSculpt.hpp"

#include <cstdio>
#include <cstdlib>
#include <stdexcept>

using namespace meshsculpt;

static void check(bool ok, const char *what)
{
    if (!ok) {
        std::printf("failed: %s\n", what);
        std::exit(1);
    }
}
static bool near(double a, double b) { return std::abs(a - b) < 1e-9; }
static bool same(const Vec3 &a, const Vec3 &b) { return near(a.x, b.x) && near(a.y, b.y) && near(a.z, b.z); }

// A flat square of 1 mm cells facing up, its middle vertex at 0, 0, [z]; vertex (x, y) is number at(x, y).
constexpr int N = 5; // cells from the middle to the border
static int at(int x, int y) { return (y + N) * (2 * N + 1) + x + N; }
static void sheet(Mesh &m, double z)
{
    const int base = int(m.vertices.size());
    for (int y = -N; y <= N; ++y)
        for (int x = -N; x <= N; ++x)
            m.vertices.push_back({double(x), double(y), z});
    for (int y = -N; y < N; ++y)
        for (int x = -N; x < N; ++x) {
            m.faces.push_back({base + at(x, y), base + at(x + 1, y), base + at(x + 1, y + 1)});
            m.faces.push_back({base + at(x, y), base + at(x + 1, y + 1), base + at(x, y + 1)});
        }
}
static Mesh flat() { Mesh m; sheet(m, 0.); return m; }
static Stroke brush(Brush b, double strength = 0.5) { Stroke s; s.brush = b; s.radius = 3.; s.strength = strength; return s; }
// One dab on [m] with a topology of its own.
static size_t dab(Mesh &m, const Stroke &s) { const Topology t = build_topology(m); return dab(m, t, s); }

// How much of a dab reaches a vertex [d] mm from its middle, with the radius of 3 mm used here.
static double weight(double d) { const double t = 1. - d * d / 9.; return d < 3. ? t * t : 0.; }

int main()
{
    for (const auto &[name, b] : {std::pair<const char *, Brush>{"draw", Brush::Draw}, {"inflate", Brush::Inflate}, {"smooth", Brush::Smooth},
             {"flatten", Brush::Flatten}, {"pinch", Brush::Pinch}, {"crease", Brush::Crease}, {"grab", Brush::Grab}})
        check(brush_of(name) == b, name);
    try { brush_of("Draw"); check(false, "an unknown brush is refused"); } catch (const std::invalid_argument &) {}

    { // Neighbours without repeats, faces and normals.
        const Mesh m = flat();
        const Topology t = build_topology(m);
        const int  i = at(1, 1);
        const std::vector<int> round(t.nbr.begin() + t.start[i], t.nbr.begin() + t.start[i + 1]);
        check((round == std::vector<int>{at(0, 0), at(1, 0), at(0, 1), at(2, 1), at(1, 2), at(2, 2)}), "neighbours");
        check(t.fstart[i + 1] - t.fstart[i] == 6 && t.fstart[at(N, -N) + 1] - t.fstart[at(N, -N)] == 1, "faces round a vertex");
        check(same(t.normals[i], {0, 0, 1}), "normal");
        check(size_t(t.fstart.back()) == m.faces.size() * 3, "every corner has its face");
    }
    { // Draw: up by strength * radius / 10 in the middle, less further out, nothing from the radius on.
        Mesh             m = flat();
        const Topology   t = build_topology(m);
        std::vector<int> moved;
        const size_t     n = dab(m, t, brush(Brush::Draw), &moved);
        check(n == 25 && moved.size() == n, "vertices within 3 mm"); // those with x2 + y2 < 9
        check(same(m.vertices[at(0, 0)], {0, 0, 0.15}) && same(m.vertices[at(2, 1)], {2, 1, 0.15 * weight(std::sqrt(5.))}), "draw height");
        check(same(m.vertices[at(3, 0)], {3, 0, 0}) && same(m.vertices[at(5, 5)], {5, 5, 0}), "outside the radius");
        Mesh   low  = flat();
        Stroke dent = brush(Brush::Draw);
        dent.invert = true;
        check(dab(low, t, dent) == n && same(low.vertices[at(0, 0)], {0, 0, -0.15}), "inverted it dents");
        Stroke away = brush(Brush::Draw);
        away.center = {0, 0, 10};
        check(dab(m, away) == 0, "nothing in reach");
    }
    { // Inflate goes along each vertex's own normal, draw along the dab's.
        Mesh m = flat();
        for (int y = -N; y <= N; ++y) // a ridge along y
            for (int x = -N; x <= N; ++x)
                m.vertices[at(x, y)].z = -std::abs(double(x));
        Mesh drawn = m;
        const Mesh before = m;
        dab(m, brush(Brush::Inflate));
        dab(drawn, brush(Brush::Draw));
        const double lift = 0.15 * weight(std::sqrt(2.)) / std::sqrt(2.);
        check(same(m.vertices[at(1, 0)], {1 + lift, 0, -1 + lift}) && same(m.vertices[at(-1, 0)], {-1 - lift, 0, -1 + lift}), "inflate");
        check(near(drawn.vertices[at(1, 0)].x, 1) && drawn.vertices[at(1, 0)].z > before.vertices[at(1, 0)].z, "draw");
    }
    { // Smooth: toward the mean of the neighbours as they were before the dab, whatever the order.
        Mesh m = flat();
        m.vertices[at(0, 0)].z = 6.;
        Stroke s = brush(Brush::Smooth, 1.);
        s.center = {0, 0, 3};
        s.radius = 6.;
        dab(m, s);
        const double t = 1. - 9. / 36., f = t * t; // the spike is 3 mm away
        const double u = 1. - 10. / 36., g = u * u; // a neighbour at 1 mm: sqrt(10) mm
        check(near(m.vertices[at(0, 0)].z, 6. * (1. - f)), "the spike sinks");
        check(near(m.vertices[at(1, 0)].z, 6. / 6. * g), "its neighbours rise by its old height");
    }
    { // Flatten: toward the dab's own plane; inverted away from it.
        auto spread = [](const Mesh &m) { return m.vertices[at(1, 0)].z - m.vertices[at(0, 0)].z; };
        Mesh m = flat();
        for (int y = -N; y <= N; ++y)
            for (int x = -N; x <= N; ++x)
                m.vertices[at(x, y)].z = (x + y) % 2 != 0 ? 0.2 : -0.2;
        Mesh     more = m;
        Stroke   s    = brush(Brush::Flatten, 0.8);
        dab(m, s);
        s.invert = true;
        dab(more, s);
        check(spread(m) < 0.2 && spread(m) > 0. && spread(more) > 0.6, "flatten");
    }
    { // Pinch: along the surface toward the middle, half the way at most; a crease dents too.
        Mesh m = flat(), wide = flat(), groove = flat();
        dab(m, brush(Brush::Pinch, 1.));
        check(same(m.vertices[at(2, 0)], {2 - 2 * 0.5 * weight(2.), 0, 0}), "pinch");
        Stroke s = brush(Brush::Pinch, 1.);
        s.invert = true;
        dab(wide, s);
        check(same(wide.vertices[at(2, 0)], {2 + 2 * 0.5 * weight(2.), 0, 0}), "spread");
        dab(groove, brush(Brush::Crease, 1.));
        check(same(groove.vertices[at(0, 0)], {0, 0, -0.3}), "crease depth");
        check(same(groove.vertices[at(2, 0)], {2 - 2 * 0.3 * weight(2.), 0, -0.3 * weight(2.)}), "crease walls");
    }
    { // Grab: with the finger, less toward the radius.
        Mesh   m = flat();
        Stroke s = brush(Brush::Grab);
        s.delta  = {1, 0, 2};
        dab(m, s);
        check(same(m.vertices[at(0, 0)], {1, 0, 2}) && same(m.vertices[at(0, 2)], {weight(2.), 2, 2 * weight(2.)}), "grab");
    }
    { // The dabs of one stroke don't pile up: the surface goes to the height the strongest asked for, a new stroke adds to it.
        Mesh           m = flat();
        const Topology t = build_topology(m);
        StrokeState    layer;
        Stroke         s = brush(Brush::Draw);
        s.layer          = &layer;
        layer.begin(m.vertices.size());
        for (int i = 0; i < 20; ++i)
            dab(m, t, s);
        check(near(m.vertices[at(0, 0)].z, 0.75), "one stroke"); // strength * radius / 2
        const double side = m.vertices[at(2, 0)].z;
        s.strength        = 0.2;
        dab(m, t, s);
        check(near(m.vertices[at(0, 0)].z, 0.75) && near(m.vertices[at(2, 0)].z, side), "a lighter dab after it");
        s.strength = 0.5;
        layer.begin(m.vertices.size());
        s.center = m.vertices[at(0, 0)];
        dab(m, t, s);
        check(near(m.vertices[at(0, 0)].z, 1.5), "the next stroke");
        // The counter of the strokes came round: no height of an old stroke counts.
        layer.id = uint32_t(-1);
        layer.begin(m.vertices.size());
        check(layer.id == 1 && *std::max_element(layer.stamp.begin(), layer.stamp.end()) == 0, "strokes counted round");
    }
    { // With a seed the brush stays on the surface it touches: the other side of a thin wall keeps still.
        Mesh wall;
        sheet(wall, 0.);
        const int far = int(wall.vertices.size());
        sheet(wall, -0.5);
        Mesh   both = wall;
        Stroke s    = brush(Brush::Grab);
        s.delta     = {0, 0, 1};
        check(dab(both, s) == 50 && both.vertices[far + at(0, 0)].z > 0., "without a seed both sides move");
        s.seed = at(0, 0);
        check(dab(wall, s) == 25 && near(wall.vertices[at(0, 0)].z, 1.) && near(wall.vertices[far + at(0, 0)].z, -0.5), "with one only the near side");
        // The seed is the vertex nearest to the hit; on a coarse mesh it can lie outside the radius, its neighbours not.
        Mesh coarse = flat();
        s.seed = at(0, 0);
        s.center = {0.9, 0, 0};
        s.radius = 0.5;
        check(dab(coarse, s) == 1 && coarse.vertices[at(1, 0)].z > 0. && near(coarse.vertices[at(0, 0)].z, 0.), "a seed outside the radius");
    }
    { // The normals after a dab are those of the new surface.
        Mesh             m = flat();
        Topology         t = build_topology(m);
        std::vector<int> moved;
        Stroke           s = brush(Brush::Draw, 1.);
        dab(m, t, s, &moved);
        // Their neighbours lean too.
        std::vector<int> around = moved;
        for (int i : moved)
            around.insert(around.end(), t.nbr.begin() + t.start[i], t.nbr.begin() + t.start[i + 1]);
        update_normals(m, t, around);
        const Topology now = build_topology(m);
        for (size_t i = 0; i < m.vertices.size(); ++i)
            check(same(t.normals[i], now.normals[i]), "normals");
        check(t.normals[at(1, 0)].x > 0.01, "they lean");
    }
    std::puts("mesh_sculpt ok");
    return 0;
}
