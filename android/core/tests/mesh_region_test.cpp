// Standalone checks of MeshRegion.hpp, edits on a region of a mesh (no libslic3r):
// g++ -std=c++17 -I../jni mesh_region_test.cpp && ./a.out
#include "MeshRegion.hpp"

#include <cstdio>
#include <cstdlib>
#include <functional>
#include <map>
#include <string>

using namespace meshregion;

static void check(bool ok, const char *what)
{
    if (!ok) {
        std::printf("failed: %s\n", what);
        std::exit(1);
    }
}
static bool near(double a, double b) { return std::abs(a - b) < 1e-9; }
// [f] throws, and says [why].
static void refused(const std::function<void()> &f, const char *why)
{
    try { f(); } catch (const std::invalid_argument &e) { return check(std::string(e.what()) == why, e.what()); }
    check(false, why);
}

// A 10 mm cube, two triangles per side: 0, 1 bottom, 2, 3 top, 4, 5 front (y = 0), 6, 7 right (x = 10), 8, 9 back, 10, 11 left.
static Mesh cube()
{
    Mesh m;
    m.vertices = {{0, 0, 0}, {10, 0, 0}, {10, 10, 0}, {0, 10, 0}, {0, 0, 10}, {10, 0, 10}, {10, 10, 10}, {0, 10, 10}};
    m.faces    = {{0, 2, 1}, {0, 3, 2}, {4, 5, 6}, {4, 6, 7}, {0, 1, 5}, {0, 5, 4}, {1, 2, 6}, {1, 6, 5}, {2, 3, 7}, {2, 7, 6}, {3, 0, 4}, {3, 4, 7}};
    return m;
}
static std::vector<uint8_t> of(const Mesh &m, std::vector<int> faces)
{
    std::vector<uint8_t> r(m.faces.size(), 0);
    for (int f : faces)
        r[size_t(f)] = 1;
    return r;
}
// Every edge is used once in each direction: closed, and all faces turned the same way.
static bool closed(const Mesh &m)
{
    std::map<std::pair<int, int>, int> edges;
    for (const auto &f : m.faces)
        for (int k = 0; k < 3; ++k)
            ++edges[{f[k], f[(k + 1) % 3]}];
    for (const auto &[e, n] : edges)
        if (n != 1 || edges.count({e.second, e.first}) == 0)
            return false;
    return true;
}
// A 4 x 4 mm sheet of 1 mm cells; vertex (x, y) is number y * 5 + x.
static Mesh sheet()
{
    Mesh m;
    for (int y = 0; y <= 4; ++y)
        for (int x = 0; x <= 4; ++x)
            m.vertices.push_back({double(x), double(y), 0});
    for (int y = 0; y < 4; ++y)
        for (int x = 0; x < 4; ++x) {
            const int i = y * 5 + x;
            m.faces.push_back({i, i + 1, i + 6});
            m.faces.push_back({i, i + 6, i + 5});
        }
    return m;
}

int main()
{
    check(near(signed_volume(cube()), 1000.) && closed(cube()), "the cube");

    { // One free vertex between fixed ones: down by lambda, back up by mu, in each iteration.
        Mesh m = sheet();
        m.vertices[12].z = 1.; // the middle
        std::vector<int> middle;
        for (int f = 0; f < int(m.faces.size()); ++f)
            for (int v : m.faces[size_t(f)])
                if (v == 12)
                    middle.push_back(f);
        check(middle.size() == 6, "faces round the middle");
        const Mesh before = m;
        check(smooth_region(m, of(m, middle), 0) == 0 && near(m.vertices[12].z, 1.), "no iterations");
        check(smooth_region(m, of(m, middle), 1) == 1 && near(m.vertices[12].z, 0.5 * 1.53), "one iteration");
        check(smooth_region(m, of(m, middle), 2) == 1 && near(m.vertices[12].z, std::pow(0.765, 3)), "two more");
        for (size_t v = 0; v < m.vertices.size(); ++v)
            if (v != 12)
                check(m.vertices[v].x == before.vertices[v].x && m.vertices[v].y == before.vertices[v].y && m.vertices[v].z == before.vertices[v].z, "the border stays exactly");
        check(m.faces == before.faces, "faces stay");
        // Without one of its faces the middle is on the region's border.
        middle.pop_back();
        check(smooth_region(m, of(m, middle), 5) == 0, "a border vertex");
    }
    { // The rim of an open mesh stays too, or a sheet would shrink; a closed one is free all round.
        Mesh m = sheet();
        check(smooth_region(m, std::vector<uint8_t>(m.faces.size(), 1), 3) == 9, "inside a sheet");
        check(near(m.vertices[0].x, 0.) && near(m.vertices[24].x, 4.), "its rim");
        Mesh c = cube();
        check(smooth_region(c, std::vector<uint8_t>(12, 1), 1) == 8, "a whole cube");
        const double v = signed_volume(c);
        check(v > 0. && v < 1000., "its corners go in");
    }
    { // One side of the cube, 2 mm in and 0.5 mm out: a closed plate.
        const Mesh m = cube();
        const Mesh top = region_shell(m, of(m, {2, 3}), 0.5, 2.);
        check(closed(top) && near(signed_volume(top), 100. * 2.5), "a plate on the top");
        for (const Vec3 &v : top.vertices)
            check(near(v.z, 10.5) || near(v.z, 8.), "its two sides");
        check(top.vertices.size() == 8 && top.faces.size() == 12, "only its own vertices");
    }
    { // Round a corner both sides keep their distance (the corner itself goes further out).
        const Mesh m = cube();
        const Mesh s = region_shell(m, of(m, {2, 3, 6, 7}), 1., 2.);
        check(closed(s), "a shell round an edge");
        int corner = 0;
        for (const Vec3 &v : s.vertices)
            corner += (near(v.x, 11.) && near(v.z, 11.)) || (near(v.x, 8.) && near(v.z, 8.));
        check(corner == 4, "mitred");
        // Two legs of 3 mm: from 0 to 11 along x and z, less the overlap.
        check(near(signed_volume(s), 10. * (11. * 11. - 8. * 8.)), "its volume");
    }
    { // At the edge of a blade the exact distance would be far out: at most twice the distance.
        Mesh m;
        m.vertices = {{0, 0, 10}, {10, 0, 10}, {10, 0.5, 0}, {0, 0.5, 0}, {10, -0.5, 0}, {0, -0.5, 0}};
        m.faces    = {{0, 1, 2}, {0, 2, 3}, {1, 0, 5}, {1, 5, 4}};
        double top = 0.;
        for (const Vec3 &v : region_shell(m, {1, 1, 1, 1}, 1., 0.).vertices)
            top = std::max(top, v.z);
        check(near(top, 12.), "a sharp edge");
    }
    { // The whole surface has no border: a hollow box, the inside facing in.
        const Mesh m = cube();
        const Mesh s = region_shell(m, std::vector<uint8_t>(12, 1), 0., 1.);
        check(closed(s) && s.faces.size() == 24, "no walls");
        check(near(signed_volume(s), 1000. - 8. * 8. * 8.), "a wall of 1 mm");
    }
    { // What would come out broken is refused.
        const Mesh m = cube();
        const auto top = of(m, {2, 3});
        refused([&] { region_shell(m, of(m, {}), 1., 1.); }, "empty region");
        refused([&] { region_shell(m, top, 0., 0.); }, "bad shell thickness");
        refused([&] { region_shell(m, top, -1., 2.); }, "bad shell thickness");
        refused([&] { region_shell(m, {1, 1}, 1., 1.); }, "region size does not match the face count");
        Mesh bad = m;
        std::swap(bad.faces[3][0], bad.faces[3][1]);
        refused([&] { region_shell(bad, top, 1., 1.); }, "region faces with inconsistent winding");
        bad = m;
        bad.faces.push_back({4, 6, 0});
        refused([&] { region_shell(bad, of(bad, {2, 3}), 1., 1.); }, "non-manifold edge in the region");
        bad = m;
        bad.vertices.push_back({5, 5, 10});
        bad.faces = {{4, 8, 6}};
        refused([&] { region_shell(bad, {1}, 1., 1.); }, "zero-area region face");
        bad = m;
        bad.vertices[0].x = std::nan("");
        refused([&] { smooth_region(bad, top, 1); }, "non-finite vertex");
        bad = m;
        bad.faces[0] = {0, 0, 1};
        refused([&] { smooth_region(bad, top, 1); }, "face with a repeated vertex");
        bad.faces[0] = {0, 1, 99};
        refused([&] { smooth_region(bad, top, 1); }, "face index out of range");
        Mesh c = m;
        refused([&] { smooth_region(c, top, -1); }, "bad smoothing parameters");
        refused([&] { smooth_region(c, top, 1, 0.5, -0.4); }, "bad smoothing parameters");
    }
    std::puts("mesh_region ok");
    return 0;
}
