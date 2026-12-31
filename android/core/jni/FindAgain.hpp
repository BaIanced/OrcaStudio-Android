#pragma once

// An edit names its objects, copies and parts by number, as the scene on the screen counted them when it was asked for. An edit made
// before it (a delete that waited behind a running slice) shifts these numbers, so the app sends the ids along ("ids", from the
// scene JSON) and the numbers are brought up to date when the call's turn comes. Templates without libslic3r, so
// tests/find_again_test.cpp runs them on stand-ins.

#include <cstddef>
#include <stdexcept>
#include <utility>
#include <vector>

namespace orca::findagain {

// What the edit was for is no longer there. The app then drops the edit without a message (orca_jni.cpp, ObjectGone).
struct Gone : std::runtime_error
{
    Gone() : std::runtime_error("The object is gone") {}
};

// The number in `list` of the entry that had `number` and `id`, -1 when it is gone. Its old place first: parts copied inside an
// object can share an id.
template<class List> int number_of(const List &list, int number, std::size_t id)
{
    const auto is = [&](std::size_t i) { return i < list.size() && list[i]->id().id == id; };
    if (number >= 0 && is(std::size_t(number)))
        return number;
    for (std::size_t i = 0; i < list.size(); ++i)
        if (is(i))
            return int(i);
    return -1;
}

// Brings the numbers in the arguments `a` of an engine call up to date. "ids" holds what the call's numbers meant, under the same
// names: "object" with "instance", "volume", "src" and "tool"; "objects"; "items" as [[object, copy], ..]. Of a list the entries that
// are gone are left out; with nothing left, or a single one gone, it throws Gone. A number without an id stays as it is.
// "ids" is taken off, so no call may have an argument of its own with that name.
template<class Json, class Objects> void apply(Json &a, const Objects &objects)
{
    if (!a.contains("ids"))
        return;
    const Json ids = a["ids"];
    a.erase("ids");
    if (ids.contains("object")) {
        const int o = number_of(objects, a.at("object").template get<int>(), ids["object"].template get<std::size_t>());
        if (o < 0)
            throw Gone();
        a["object"] = o;
        const auto at = [&](const char *key, const auto &list) {
            if (!ids.contains(key))
                return;
            const int n = number_of(list, a.at(key).template get<int>(), ids[key].template get<std::size_t>());
            if (n < 0)
                throw Gone();
            a[key] = n;
        };
        at("instance", objects[o]->instances);
        for (const char *part : {"volume", "src", "tool"})
            at(part, objects[o]->volumes);
    }
    if (ids.contains("objects")) {
        std::vector<int> now;
        for (std::size_t k = 0; k < ids["objects"].size(); ++k)
            if (const int o = number_of(objects, a.at("objects").at(k).template get<int>(), ids["objects"][k].template get<std::size_t>()); o >= 0)
                now.push_back(o);
        if (now.empty())
            throw Gone();
        a["objects"] = now;
    }
    if (ids.contains("items")) {
        std::vector<std::pair<int, int>> now;
        for (std::size_t k = 0; k < ids["items"].size(); ++k) {
            const Json &was = a.at("items").at(k);
            const int   o   = number_of(objects, was.at(0).template get<int>(), ids["items"][k][0].template get<std::size_t>());
            const int   i   = o < 0 ? -1 : number_of(objects[o]->instances, was.at(1).template get<int>(), ids["items"][k][1].template get<std::size_t>());
            if (i >= 0)
                now.emplace_back(o, i);
        }
        if (now.empty())
            throw Gone();
        a["items"] = now;
    }
}

} // namespace orca::findagain
