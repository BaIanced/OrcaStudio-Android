// OrcaEngine: hollow. Each model part of the copy gets an inner cavity `wall` mm inside its surface (like OrcaSlicer's SLA
// hollowing: OpenVDB offset of the level set), so FDM prints use less filament. The cavity is a closed inner shell
// of the same part (wound inward); slicing treats it as a hole. Painting on the part is dropped.

#include "OrcaEngine.hpp"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <stdexcept>
#include <unordered_map>

#include <boost/log/trivial.hpp>
#include <sys/system_properties.h>
#include <tbb/task_arena.h>

#include "libslic3r/MeshBoolean.hpp"
#include "libslic3r/Model.hpp"
#include <openvdb/tools/Composite.h>
#include "libslic3r/OpenVDBUtils.hpp"
#include "libslic3r/TriangleMesh.hpp"

namespace orca {

using namespace Slic3r;

static double surface_area(const indexed_triangle_set &its)
{
    double area = 0.;
    for (const auto &t : its.indices) {
        const Vec3d a = its.vertices[t[0]].cast<double>();
        area += 0.5 * (its.vertices[t[1]].cast<double>() - a).cross(its.vertices[t[2]].cast<double>() - a).norm();
    }
    return area;
}

// Voxels per mm for a surface of [area] mm2: 5.75 (the engine's quality 0.5), coarser on a large part so it has about
// [budget] surface voxels, but never fewer than two voxels per wall.
static double voxels_per_mm(double area, double wall, double budget)
{
    return std::min(5.75, std::max(std::sqrt(budget / std::max(area, 1.)), 2. / wall));
}

// Whether shells of the part may run through each other (their boxes meet), so they have to be joined first.
static bool shells_meet(const indexed_triangle_set &its)
{
    const std::vector<indexed_triangle_set> shells = its_split(its);
    if (shells.size() > 1000)
        return true;
    std::vector<BoundingBoxf3> boxes;
    for (const indexed_triangle_set &shell : shells) {
        const BoundingBoxf3 box = bounding_box(shell);
        if (std::any_of(boxes.begin(), boxes.end(), [&](const BoundingBoxf3 &b) { return b.intersects(box); }))
            return true;
        boxes.push_back(box);
    }
    return false;
}

// Edges of the mesh: open ones miss a triangle on one side, shared ones join more than two triangles (two shells with a
// common edge or face).
struct EdgeCheck { bool open = false, shared = false; };

static EdgeCheck check_edges(const indexed_triangle_set &its)
{
    std::unordered_map<uint64_t, std::pair<int, int>> edges; // triangles running along the edge upwards and downwards
    edges.reserve(its.indices.size() * 3 / 2);
    for (const auto &t : its.indices)
        for (int i = 0; i < 3; ++i) {
            const uint32_t a = uint32_t(t[i]), b = uint32_t(t[(i + 1) % 3]);
            if (a == b)
                continue;
            auto &count = edges[uint64_t(std::min(a, b)) << 32 | std::max(a, b)];
            ++(a < b ? count.first : count.second);
        }
    EdgeCheck res;
    for (const auto &[edge, count] : edges) {
        res.open |= count.first != count.second;
        res.shared |= count.first + count.second > 2;
    }
    return res;
}

// One solid from shells that may run through each other. A cavity the part already has (a shell wound inward) stays one.
static indexed_triangle_set joined(const indexed_triangle_set &its)
{
    TriangleMesh mesh(its);
    bool ok = false;
    try {
        MeshBoolean::self_union(mesh);
        its_merge_vertices(mesh.its);
        ok = !mesh.its.indices.empty() && !check_edges(mesh.its).open && its_volume(mesh.its) > 0.;
    } catch (const std::exception &e) {
        BOOST_LOG_TRIVIAL(warning) << "hollow: union failed: " << e.what();
    }
    if (!ok)
        throw std::runtime_error("Can't hollow this part: its shells run through each other and could not be joined into one solid");
    return std::move(mesh.its);
}

// The level set of a solid with cavities, [band] voxels wide on both sides. mesh_to_grid() skips shells wound inward and
// signs by flood fill from outside, so each shell gets its own grid. A shell is smaller than the one around it: from large
// to small, solids inside cavities come out right too.
static openvdb::FloatGrid::Ptr level_set(const indexed_triangle_set &its, double scale, float band)
{
    std::vector<std::pair<double, indexed_triangle_set>> shells;
    for (indexed_triangle_set &shell : its_split(its))
        if (const double volume = its_volume(shell); std::abs(volume) >= EPSILON)
            shells.emplace_back(volume, std::move(shell));
    std::stable_sort(shells.begin(), shells.end(), [](const auto &a, const auto &b) { return std::abs(a.first) > std::abs(b.first); });
    openvdb::FloatGrid::Ptr grid;
    for (auto &[volume, shell] : shells) {
        if (volume < 0.) {
            if (!grid)
                continue;
            its_flip_triangles(shell);
        }
        openvdb::FloatGrid::Ptr sub = mesh_to_grid(shell, {}, float(scale), band, band);
        if (!sub)
            continue;
        if (!grid)
            grid = sub;
        else if (volume < 0.)
            openvdb::tools::csgDifference(*grid, *sub);
        else
            openvdb::tools::csgUnion(*grid, *sub);
    }
    return grid;
}

// The cavity surface, wound inward; empty when the part is too thin. The steps of sla::generate_interior, but OpenVDB
// merges the flat areas while meshing. The engine meshes every voxel and collapses edges afterwards: on flat faces all
// errors tie at 0, single vertices gather huge fans and the time grows with the square of the area.
static indexed_triangle_set cavity_of(const indexed_triangle_set &its, double wall, double closing_distance, double scale)
{
    const double offset = scale * wall, closing = scale * closing_distance;
    const float  band   = 1.1f * float(offset + closing);
    const std::vector<indexed_triangle_set> shells = its_split(its);
    openvdb::FloatGrid::Ptr grid;
    if (std::any_of(shells.begin(), shells.end(), [](const indexed_triangle_set &shell) { return its_volume(shell) < -EPSILON; })) {
        // Cavities the part already has: the new wall goes around them too. redistance_grid() would fill them.
        grid = level_set(its, scale, band);
        if (!grid)
            return {};
        indexed_triangle_set inner = grid_to_mesh(*grid, -(offset + closing), 0.);
        if (inner.indices.empty())
            return {};
        if (its_volume(inner) < 0.)
            its_flip_triangles(inner);
        grid = level_set(inner, scale, band);
    } else {
        grid = mesh_to_grid(its, {}, float(scale), 0.1f * float(offset), band);
        if (!grid)
            return {};
        grid = redistance_grid(*grid, -(offset + closing), band, band);
    }
    if (!grid)
        return {};
    indexed_triangle_set cavity = grid_to_mesh(*grid, closing, 0.05);
    if (its_volume(cavity) > 0.)
        its_flip_triangles(cavity);
    return cavity;
}

json OrcaEngine::hollow_object(int object, int instance, double wall)
{
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    if (instance < 0 || instance >= int(obj.instances.size()))
        throw std::runtime_error("Invalid instance");
    if (!(wall > 0.))
        throw std::runtime_error("The wall thickness must be positive");

    // WSA's ARM translator livelocked OpenVDB's band expansion with 16 threads (see smooth_blend).
    char bridge[PROP_VALUE_MAX] = {};
    const bool translated = __system_property_get("ro.dalvik.vm.native.bridge", bridge) > 0 && std::string(bridge) != "0";
    tbb::task_arena arena(translated ? 4 : tbb::task_arena::automatic);

    const Transform3d inst = obj.instances[instance]->get_matrix();
    std::vector<std::pair<ModelVolume *, indexed_triangle_set>> done;
    const double closing = std::min(0.5, wall / 2.);
    const auto t0 = std::chrono::steady_clock::now();
    for (ModelVolume *vol : obj.volumes) {
        if (!vol->is_model_part())
            continue;
        const Transform3d full = inst * vol->get_matrix();
        indexed_triangle_set its = vol->mesh().its;
        if (its.indices.empty())
            continue;
        its_transform(its, full);
        // OpenVDB signs by flood fill, so an inside-out part still voxelizes; keep the outer shell wound outward.
        if (its_volume(its) < 0.)
            its_flip_triangles(its);
        its_merge_vertices(its);
        const bool      meet  = shells_meet(its);
        const EdgeCheck edges = check_edges(its);
        if (meet) {
            // The union drops a shell with a hole in its surface without a word. Repair mesh can't help: it only merges points
            // and drops zero-area faces, which the merge above and the edge check already leave out.
            if (edges.open)
                throw std::runtime_error("Can't hollow this part: its shells run through each other and its surface has holes. "
                                         "Close them in the program the model came from; Repair mesh does not close holes");
            its = joined(its);
        } else if (edges.shared && !edges.open) {
            // Shells with a common face or edge. When they can't be joined, the layers still come out right.
            try {
                its = joined(its);
            } catch (const std::exception &) {}
        }
        const double area = surface_area(its), scale = voxels_per_mm(area, wall, 3e5);
        BOOST_LOG_TRIVIAL(warning) << "hollow: part of " << area << " mm2, " << scale << " voxels per mm" << (meet ? ", shells joined" : "");
        const indexed_triangle_set cavity = arena.execute([&] { return cavity_of(its, wall, closing, scale); });
        if (cavity.indices.empty())
            continue; // too thin for this wall: nothing to carve out
        indexed_triangle_set out = std::move(its);
        its_merge(out, cavity);
        its_merge_vertices(out);
        its_transform(out, full.inverse());
        // Leaving a mirrored copy's frame turns the winding round; the slicer wants the part's own mesh wound outward.
        if (full.linear().determinant() < 0.)
            its_flip_triangles(out);
        done.emplace_back(vol, std::move(out));
    }
    if (done.empty())
        throw std::runtime_error("Nothing to hollow: the walls are too thin for this thickness");
    BOOST_LOG_TRIVIAL(warning) << "hollow: " << done.size() << " parts, wall " << wall << " mm in "
                               << std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count() << " ms";

    push_undo();
    for (auto &[vol, out] : done) {
        vol->set_mesh(std::move(out));
        vol->supported_facets.reset();
        vol->seam_facets.reset();
        vol->mmu_segmentation_facets.reset();
        vol->fuzzy_skin_facets.reset();
        vol->calculate_convex_hull();
        vol->invalidate_convex_hull_2d();
    }
    obj.invalidate_bounding_box();
    drop_to_bed(obj);
    return commit();
}

} // namespace orca
