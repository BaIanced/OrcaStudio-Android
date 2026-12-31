// Standalone checks of PaintFollow.hpp, where the painting of a changed code design goes (no libslic3r):
// g++ -std=c++17 -I../jni paint_follow_test.cpp && ./a.out
#include "PaintFollow.hpp"

#include <cstdio>
#include <cstdlib>

using namespace paintfollow;
using Points = std::vector<std::array<float, 3>>;

static void check(bool ok, const char *what)
{
    if (!ok) {
        std::printf("failed: %s\n", what);
        std::exit(1);
    }
}

int main()
{
    const Box low{{0, 0, 0}, {30, 30, 10}}, high{{0, 0, 0}, {30, 30, 20}}, wide{{-5, 0, 0}, {35, 30, 20}};
    check(axes_to_try(low, low) == std::vector<unsigned>{0}, "the same box: only as it is");
    check(axes_to_try(low, high) == std::vector<unsigned>{0, 4}, "a taller box: z");
    check(axes_to_try(low, wide) == std::vector<unsigned>{0, 1, 4, 5}, "taller and wider: one axis first, then both");

    Points p{{0, 0, 0}, {30, 0, 10}, {10, 10, 10}, {10, 10, 5}};
    Points q = p;
    move_sides(q, low, high, 4);
    check(q == Points{{0, 0, 0}, {30, 0, 20}, {10, 10, 20}, {10, 10, 5}}, "the top goes up, a step in the middle stays");
    q = p;
    move_sides(q, low, wide, 4);
    check(q[1] == std::array<float, 3>{30, 0, 20}, "z alone does not stretch the top");
    q = p;
    move_sides(q, low, wide, 5);
    check(q[0] == std::array<float, 3>{-5, 0, 0} && q[1] == std::array<float, 3>{35, 0, 20}, "both sides move out");
    std::puts("ok");
}
