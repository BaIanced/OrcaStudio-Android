#pragma once

// What an undo or redo left alone, plate by plate (OrcaEngine::undo / redo). The app compares what the scene JSON shows
// (places, settings, names, tower, layer G-code) itself; this is the rest that goes into a plate's G-code: meshes, paint,
// layer heights and brim ears. Templates without libslic3r, so tests/undo_plates_test.cpp runs them on stand-ins.

#include <cstddef>
#include <utility>
#include <vector>

namespace orca::undoplates {

// The copies standing on one plate, in print order: (object, instance).
using Copies = std::vector<std::pair<std::size_t, std::size_t>>;

// Snapshots copy ids and share meshes, so the same mesh is the same pointer and an edited one never is.
template<class Volume> bool same_volume(const Volume &a, const Volume &b)
{
    return a.id() == b.id() && a.get_mesh_shared_ptr() == b.get_mesh_shared_ptr() && a.get_matrix().matrix() == b.get_matrix().matrix() &&
           a.supported_facets.equals(b.supported_facets) && a.seam_facets.equals(b.seam_facets) &&
           a.mmu_segmentation_facets.equals(b.mmu_segmentation_facets) && a.fuzzy_skin_facets.equals(b.fuzzy_skin_facets) &&
           a.painted_modifier_facets.equals(b.painted_modifier_facets) && a.painted_modifier_depth == b.painted_modifier_depth;
}

template<class Object> bool same_object(const Object &a, const Object &b)
{
    if (a.id() != b.id() || a.printable != b.printable || a.brim_points != b.brim_points || a.volumes.size() != b.volumes.size() ||
        a.layer_height_profile.get() != b.layer_height_profile.get())
        return false;
    for (std::size_t i = 0; i < a.volumes.size(); ++i)
        if (!same_volume(*a.volumes[i], *b.volumes[i]))
            return false;
    return true;
}

// Whether the copies [on_a] of the objects [a] and [on_b] of [b] are the same parts in the same order.
template<class Objects> bool same_plate(const Objects &a, const Copies &on_a, const Objects &b, const Copies &on_b)
{
    if (on_a.size() != on_b.size())
        return false;
    for (std::size_t k = 0; k < on_a.size(); ++k) {
        const auto &oa = *a[on_a[k].first];
        const auto &ob = *b[on_b[k].first];
        if (oa.instances[on_a[k].second]->printable != ob.instances[on_b[k].second]->printable)
            return false;
        // Another copy of the object just compared: only that it is this one.
        const bool again = k > 0 && on_a[k].first == on_a[k - 1].first && on_b[k].first == on_b[k - 1].first;
        if (!again && !same_object(oa, ob))
            return false;
    }
    return true;
}

} // namespace orca::undoplates
