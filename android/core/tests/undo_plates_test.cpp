// Standalone checks of UndoPlates.hpp, which plates an undo or redo left alone (no libslic3r):
// g++ -std=c++17 -I../jni undo_plates_test.cpp && ./a.out
// The stand-ins have the members of libslic3r's ModelVolume, ModelObject and ModelInstance that the header reads.
#include "UndoPlates.hpp"

#include <cassert>
#include <functional>
#include <memory>

using namespace orca::undoplates;

struct Matrix
{
    int        m = 0;
    const int &matrix() const { return m; }
};
struct Facets
{
    int  data = 0;
    bool equals(const Facets &other) const { return data == other.data; }
};
struct Volume
{
    int                        uid = 0;
    std::shared_ptr<const int> mesh;
    Matrix                     mat;
    Facets                     supported_facets, seam_facets, mmu_segmentation_facets, fuzzy_skin_facets, painted_modifier_facets;
    float                      painted_modifier_depth = 0.f;
    int                        id() const { return uid; }
    const std::shared_ptr<const int> &get_mesh_shared_ptr() const { return mesh; }
    const Matrix              &get_matrix() const { return mat; }
};
struct Profile
{
    std::vector<double> data;
    std::vector<double> get() const { return data; }
};
struct Instance
{
    bool printable = true;
    int  x = 0; // its place, which the scene shows
};
struct Object
{
    int                                    uid = 0;
    bool                                   printable = true;
    std::vector<int>                       brim_points;
    Profile                                layer_height_profile;
    std::vector<std::shared_ptr<Volume>>   volumes;
    std::vector<std::shared_ptr<Instance>> instances;
    int                                    id() const { return uid; }
};
using Objects = std::vector<std::shared_ptr<Object>>;

// As Model's copy constructor: new objects with the old ids, the meshes shared.
static Objects snapshot(const Objects &from)
{
    Objects to;
    for (const auto &o : from) {
        to.push_back(std::make_shared<Object>(*o));
        for (auto &v : to.back()->volumes)
            v = std::make_shared<Volume>(*v);
        for (auto &i : to.back()->instances)
            i = std::make_shared<Instance>(*i);
    }
    return to;
}

static std::shared_ptr<Object> object(int uid, int copies)
{
    auto o = std::make_shared<Object>();
    o->uid = uid;
    o->volumes.push_back(std::make_shared<Volume>());
    o->volumes.back()->uid  = 100 + uid;
    o->volumes.back()->mesh = std::make_shared<const int>(12);
    for (int i = 0; i < copies; ++i)
        o->instances.push_back(std::make_shared<Instance>());
    return o;
}

int main()
{
    // Plate 1: a and a copy of c; plate 2: b and the other copy of c.
    const Objects now{object(1, 1), object(2, 1), object(3, 2)};
    const Copies  one{{0, 0}, {2, 0}}, two{{1, 0}, {2, 1}};
    const auto    kept = [&](const std::function<void(Objects &)> &step) {
        Objects then = snapshot(now);
        step(then);
        return std::make_pair(same_plate(now, one, then, one), same_plate(now, two, then, two));
    };
    const auto both = std::make_pair(true, true), neither = std::make_pair(false, false), only_two = std::make_pair(false, true);

    // A move: the scene shows it, nothing else changed anywhere.
    assert(kept([](Objects &o) { o[0]->instances[0]->x = 5; }) == both);

    // What the scene does not show, on plate 1's own object.
    assert(kept([](Objects &o) { o[0]->volumes[0]->mesh = std::make_shared<const int>(12); }) == only_two); // as large, another mesh
    assert(kept([](Objects &o) { o[0]->volumes[0]->uid = 9; }) == only_two);
    assert(kept([](Objects &o) { o[0]->volumes[0]->mat.m = 1; }) == only_two);
    assert(kept([](Objects &o) { o[0]->volumes[0]->supported_facets.data = 1; }) == only_two);
    assert(kept([](Objects &o) { o[0]->volumes[0]->seam_facets.data = 1; }) == only_two);
    assert(kept([](Objects &o) { o[0]->volumes[0]->mmu_segmentation_facets.data = 1; }) == only_two);
    assert(kept([](Objects &o) { o[0]->volumes[0]->fuzzy_skin_facets.data = 1; }) == only_two);
    assert(kept([](Objects &o) { o[0]->volumes[0]->painted_modifier_facets.data = 1; }) == only_two);
    assert(kept([](Objects &o) { o[0]->volumes[0]->painted_modifier_depth = 1.f; }) == only_two);
    assert(kept([](Objects &o) { o[0]->volumes.push_back(o[1]->volumes[0]); }) == only_two);
    assert(kept([](Objects &o) { o[0]->layer_height_profile.data = {0., .2}; }) == only_two);
    assert(kept([](Objects &o) { o[0]->brim_points = {1}; }) == only_two);
    assert(kept([](Objects &o) { o[0]->printable = false; }) == only_two);
    assert(kept([](Objects &o) { o[0]->instances[0]->printable = false; }) == only_two);
    assert(kept([](Objects &o) { o[0]->uid = 9; }) == only_two); // another object that looks the same

    // An object with a copy on each plate changes both; one copy only its own.
    assert(kept([](Objects &o) { o[2]->brim_points = {1}; }) == neither);
    assert(kept([](Objects &o) { o[2]->instances[0]->printable = false; }) == only_two);

    // An undone delete puts object a back in front: the others get new numbers, not new parts.
    const Objects without{now[1], now[2]};
    assert(!same_plate(without, {{1, 0}}, now, one));
    assert(same_plate(without, {{0, 0}, {1, 1}}, now, two));
    // A copy more or less, the others as they were.
    assert(!same_plate(now, {{0, 0}}, now, one));
    assert(!same_plate(now, one, now, {{0, 0}}));
    // Another order prints in another order.
    assert(!same_plate(now, one, now, {{2, 0}, {0, 0}}));
    // Two copies on one plate against one copy each of two objects.
    assert(!same_plate(now, {{2, 0}, {2, 1}}, now, {{2, 0}, {1, 0}}));
    assert(same_plate(now, {{2, 0}, {2, 1}}, now, {{2, 0}, {2, 1}}));
    assert(same_plate(now, {}, now, {}));
    return 0;
}
