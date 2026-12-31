// Standalone: g++ -std=c++17 -I../jni project_columns_test.cpp && ./a.out
#include "ProjectColumns.hpp"

#undef NDEBUG
#include <cassert>

using Ids = std::vector<int>;
using Names = std::vector<std::string>;

int main()
{
    const std::string standard = "Direct Drive Standard", high_flow = "Direct Drive High Flow";

    // A desktop project for an X1C with PLA and PETG: two columns per filament. Slot 2 is PETG's 255, not PLA's 220.
    const Ids         self_index{1, 1, 2, 2};
    const Names       variants{standard, high_flow, standard, high_flow};
    const Ids         temperature{220, 220, 255, 255};
    const Names       type{"PLA", "PETG"};
    assert(temperature[orca::slot_entry(self_index, variants, temperature.size(), 0, standard)] == 220);
    assert(temperature[orca::slot_entry(self_index, variants, temperature.size(), 1, standard)] == 255);
    assert(orca::slot_entry(self_index, variants, temperature.size(), 1, high_flow) == 3);
    // A list with one entry per filament in the same project.
    assert(type[orca::slot_entry(self_index, variants, type.size(), 1, standard)] == "PETG");

    // Filaments with a different number of columns.
    assert(orca::slot_entry({1, 2, 2, 3}, {standard, standard, high_flow, standard}, 4, 2, standard) == 3);

    // The app's own projects: one column per filament, whatever its name.
    for (std::size_t slot = 0; slot < 3; ++slot)
        assert(orca::slot_entry({1, 2, 3}, {high_flow, high_flow, high_flow}, 3, slot, standard) == slot);
    // Older files have neither list.
    assert(orca::slot_entry({}, {}, 2, 1, standard) == 1);

    // Nothing for the id, or no name for its column.
    assert(orca::column_of({1, 1}, {standard, high_flow}, 2, standard) == 0);
    assert(orca::column_of({1, 2}, {standard}, 2, high_flow) == 1);
    return 0;
}
