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

    // The app's config for two filaments: each finds its own values in it.
    Ids   ids{1};
    Names names{standard, standard};
    assert(orca::column_of(ids, names, 2, standard) == 0); // PETG at PLA's temperature
    orca::one_column_each(ids, names, 2);
    assert(ids == Ids({1, 2}) && names == Names({standard, standard}));
    assert(orca::column_of(ids, names, 2, standard) == 1);
    names.clear();
    orca::one_column_each(ids, names, 3);
    assert(ids == Ids({1, 2, 3}) && names == Names(3, standard));

    // Process settings. A two-nozzle preset (H2D): three columns for the left nozzle, four for the right one.
    const Ids   preset_ids{1, 1, 1, 2, 2, 2, 2};
    const Names preset_variants{standard, high_flow, "TPU", standard, high_flow, "TPU", "E3D"};
    const Names speed{"200", "500", "500", "200", "500", "500", "500"};
    auto edit = [&](const Ids &ids, const Names &names, const Names &values) {
        return orca::nozzle_edit(ids, names, values, preset_ids, preset_variants, speed);
    };
    const Ids   app_ids{1, 2};
    const Names app_variants{standard, standard};
    assert(edit(app_ids, app_variants, {"200", "200"}).empty());
    assert(edit(preset_ids, preset_variants, speed).empty());
    // Only the right nozzle, only the left one, both.
    assert(edit(app_ids, app_variants, {"200", "150"}) == "200,500,500,150,500,500,500");
    assert(edit(preset_ids, preset_variants, {"200", "500", "500", "150", "500", "500", "500"}) == "200,500,500,150,500,500,500");
    assert(edit(app_ids, app_variants, {"150", "200"}) == "150,500,500,200,500,500,500");
    assert(orca::nozzle_edit(app_ids, app_variants, {"200", "150"}, {}, {}, {"200"}) == "200,150"); // a preset without the lists
    assert(edit(app_ids, app_variants, {"150", "150"}) == "150");
    // One value for all nozzles, and a High Flow column the app does not print with.
    assert(edit(app_ids, app_variants, {"150"}) == "150");
    assert(edit(preset_ids, preset_variants, {"200", "300", "500", "200", "500", "500", "500"}).empty());
    // One nozzle, files without the lists, and an id that makes no sense.
    assert(orca::nozzle_edit({1}, {standard}, {"180"}, {1, 1}, {standard, high_flow}, {"200", "350"}) == "180");
    assert(orca::nozzle_edit({1}, {standard}, {"200"}, {1, 1}, {standard, high_flow}, {"200", "350"}).empty());
    assert(orca::nozzle_edit({}, {}, {"180"}, {}, {}, {"200"}) == "180");
    assert(edit({2000000000}, {standard}, {"200"}).empty());
    return 0;
}
