// Standalone: g++ -std=c++17 -I../jni flush_volumes_test.cpp && ./a.out
#include "FlushVolumes.hpp"

#include <cassert>

using Values = std::vector<double>;

int main()
{
    // X2D: a cube with two or five configured filaments, even if it only uses one.
    for (std::size_t n : {1, 2, 5}) {
        Values normal{0.7}, fast{1.4}, matrix;
        Values block(n * n, 0.);
        if (n > 1)
            block[1] = 120.;
        orca::align_flush_volumes(2, n, normal, fast, matrix, [&] { return block; });
        assert(normal == Values({0.7, 0.7}));
        assert(fast == Values({1.4, 1.4}));
        assert(matrix.size() == n * n * normal.size());
        assert(matrix.size() == n * n * fast.size());
        for (std::size_t i = 0; i < block.size(); ++i)
            assert(matrix[i] == block[i] && matrix[i + block.size()] == block[i]);
    }

    // A valid two-block matrix still needs its scalar multiplier expanded.
    const Values custom{0, 90, 60, 0, 0, 80, 50, 0};
    Values matrix = custom, normal{0.2, 0.6}, fast{1.1};
    orca::align_flush_volumes(2, 2, normal, fast, matrix, [] { return Values{}; });
    assert(matrix == custom);
    assert(normal == Values({0.2, 0.6}));
    assert(fast == Values({1.1, 1.1}));

    // Volumes set for one nozzle (the app's dialog, a project of a printer with one) are for both.
    const Values one{0, 70, 45, 0};
    matrix = one;
    orca::align_flush_volumes(2, 2, normal, fast, matrix, [] { return Values{}; });
    assert(matrix == Values({0, 70, 45, 0, 0, 70, 45, 0}));

    // Switching to one nozzle must drop stale multipliers and the extra block.
    matrix = custom;
    const Values single{0, 90, 60, 0};
    orca::align_flush_volumes(1, 2, normal, fast, matrix, [] { return Values{}; });
    assert(matrix == single && normal == Values{0.2} && fast == Values{1.1});

    // Another number of filaments: calculated.
    matrix = Values(16, 280.);
    orca::align_flush_volumes(1, 2, normal, fast, matrix, [&] { return single; });
    assert(matrix == single);

    normal.clear();
    fast.clear();
    orca::align_flush_volumes(1, 2, normal, fast, matrix, [] { return Values{}; });
    assert(matrix == single && normal == Values{0.3} && fast == Values{1.2});

    // A reopened session keeps volumes set by hand, not the ones calculated from the colours.
    const Values automatic{0, 120, 90, 0}, preset{0, 280, 280, 0};
    assert(!orca::flush_set_by_hand({0, 120, 90, 0}, automatic, preset));
    assert(!orca::flush_set_by_hand({0, 120, 90, 0, 0, 120, 90, 0}, automatic, preset));
    assert(orca::flush_set_by_hand({0, 120, 60, 0}, automatic, preset));
    assert(orca::flush_set_by_hand({0, 120, 90, 0, 0, 120, 60, 0}, automatic, preset));
    assert(!orca::flush_set_by_hand({0, 1, 2}, automatic, preset) && !orca::flush_set_by_hand({}, automatic, preset) && !orca::flush_set_by_hand({1}, {}, preset));
    // The option's default is nobody's choice: older sessions with four filaments hold it.
    assert(!orca::flush_set_by_hand(preset, automatic, preset));
}
