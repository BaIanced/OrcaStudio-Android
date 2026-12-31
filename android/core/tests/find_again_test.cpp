// Standalone checks of FindAgain.hpp, the numbers of an edit that waited behind another one (no libslic3r):
// g++ -std=c++17 -I../jni -I../../../src-orca/deps_src find_again_test.cpp && ./a.out
// The stand-ins have the members of libslic3r's ModelObject, ModelInstance and ModelVolume that the header reads.
#include "FindAgain.hpp"

#include <cassert>
#include <cstdio>
#include <memory>
#include <nlohmann/json.hpp>

using json = nlohmann::json;

struct Id
{
    std::size_t id;
};
struct Part
{
    std::size_t uid;
    Id          id() const { return {uid}; }
};
struct Object
{
    std::size_t                        uid;
    std::vector<std::shared_ptr<Part>> instances, volumes;
    Id                                 id() const { return {uid}; }
};
using Objects = std::vector<std::shared_ptr<Object>>;

static std::shared_ptr<Object> object(std::size_t uid, std::vector<std::size_t> copies, std::vector<std::size_t> parts)
{
    auto o = std::make_shared<Object>(Object{uid, {}, {}});
    for (std::size_t c : copies)
        o->instances.push_back(std::make_shared<Part>(Part{c}));
    for (std::size_t p : parts)
        o->volumes.push_back(std::make_shared<Part>(Part{p}));
    return o;
}

static json now(json args, const Objects &objects)
{
    orca::findagain::apply(args, objects);
    return args;
}

static bool gone(const json &args, const Objects &objects)
{
    try {
        now(args, objects);
    } catch (const orca::findagain::Gone &) {
        return true;
    }
    return false;
}

int main()
{
    // The scene of the tap: A (id 1), B (2, two copies, two parts), C (3).
    const auto    A = object(1, {11}, {21}), B = object(2, {12, 13}, {22, 23}), C = object(3, {14}, {24});
    const Objects before{A, B, C}, without_a{B, C}, without_b{A, C};

    // Nothing in between; and the ids are not passed on.
    assert(now({{"object", 2}, {"ids", {{"object", 3}}}}, before) == json({{"object", 2}}));
    // Without ids the numbers stand, also ones that are out of range (the engine says so itself).
    assert(now({{"object", 7}}, before) == json({{"object", 7}}));

    // A was deleted: a move, a setting or a cut of C still goes to C, not past the end; of B not to C.
    assert(now({{"object", 2}, {"instance", 0}, {"ids", {{"object", 3}, {"instance", 14}}}}, without_a) == json({{"object", 1}, {"instance", 0}}));
    assert(now({{"object", 1}, {"volume", 1}, {"key", "x"}, {"ids", {{"object", 2}, {"volume", 23}}}}, without_a) ==
           json({{"object", 0}, {"volume", 1}, {"key", "x"}}));
    assert(now({{"items", {{1, 1}, {2, 0}}}, {"dx", 1.5}, {"ids", {{"items", {{2, 13}, {3, 14}}}}}}, without_a) ==
           json({{"items", {{0, 1}, {1, 0}}}, {"dx", 1.5}}));
    assert(now({{"objects", {1, 2}}, {"ids", {{"objects", {2, 3}}}}}, without_a) == json({{"objects", {0, 1}}}));

    // The deleted one itself: nothing, not its neighbour. Of a list the rest.
    assert(gone({{"object", 1}, {"ids", {{"object", 2}}}}, without_b));
    assert(gone({{"items", {{1, 0}, {1, 1}}}, {"ids", {{"items", {{2, 12}, {2, 13}}}}}}, without_b));
    assert(gone({{"objects", {1}}, {"ids", {{"objects", {2}}}}}, without_b));
    assert(now({{"items", {{0, 0}, {1, 0}, {2, 0}}}, {"ids", {{"items", {{1, 11}, {2, 12}, {3, 14}}}}}}, without_b) == json({{"items", {{0, 0}, {1, 0}}}}));

    // A copy and a part went before the one that is meant.
    const Objects fewer{A, object(2, {13}, {23}), C};
    assert(now({{"object", 1}, {"instance", 1}, {"ids", {{"object", 2}, {"instance", 13}}}}, fewer) == json({{"object", 1}, {"instance", 0}}));
    assert(now({{"object", 1}, {"src", 1}, {"ids", {{"object", 2}, {"src", 23}}}}, fewer) == json({{"object", 1}, {"src", 0}}));
    assert(gone({{"object", 1}, {"instance", 0}, {"ids", {{"object", 2}, {"instance", 12}}}}, fewer));
    assert(gone({{"object", 1}, {"volume", 0}, {"ids", {{"object", 2}, {"volume", 22}}}}, fewer));

    // Two parts with one id: the place decides.
    const Objects twins{object(5, {15}, {25, 25})};
    assert(now({{"object", 0}, {"volume", 1}, {"ids", {{"object", 5}, {"volume", 25}}}}, twins) == json({{"object", 0}, {"volume", 1}}));

    std::puts("find_again: ok");
}
