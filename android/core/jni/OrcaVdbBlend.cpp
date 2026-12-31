// OrcaEngine: smooth blend. The object's model parts are fused into one mesh by an OpenVDB morphological
// closing (grow the surface by r, shrink it back by r): joins and crevices fill with smooth fillets, convex
// edges stay. Works on imported STLs too. The result replaces the model parts (modifiers stay); painting is dropped.

#include "OrcaEngine.hpp"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <optional>
#include <stdexcept>

#include <boost/log/trivial.hpp>
#include <sys/system_properties.h>
#include <tbb/task_arena.h>

#include "libslic3r/AABBTreeIndirect.hpp"
#include "libslic3r/Model.hpp"
#include <openvdb/tools/Composite.h>
#include <openvdb/tools/LevelSetRebuild.h>
#include <openvdb/tools/MeshToVolume.h>

#include "libslic3r/OpenVDBUtils.hpp"
#include "libslic3r/TriangleMesh.hpp"

namespace orca {

namespace {

// openvdb::tools::meshToVolume input over an indexed triangle set, scaled so a voxel is one unit.
struct MeshAdapter {
    const indexed_triangle_set &its;
    float scale;
    size_t polygonCount() const { return its.indices.size(); }
    size_t pointCount() const { return its.vertices.size(); }
    size_t vertexCount(size_t) const { return 3; }
    void getIndexSpacePoint(size_t n, size_t v, openvdb::Vec3d &pos) const
    {
        const Slic3r::Vec3f &p = its.vertices[size_t(its.indices[n](Eigen::Index(v)))];
        pos = {double(p.x()) * scale, double(p.y()) * scale, double(p.z()) * scale};
    }
};

// Whether [p] is inside the closed [shell]: a ray from it leaves through an odd number of faces. Two of three skew rays decide, as
// one may run along an edge.
bool is_inside(const indexed_triangle_set &shell, const Slic3r::AABBTreeIndirect::Tree<3, float> &tree, const Slic3r::Vec3d &p)
{
    int odd = 0;
    for (const Slic3r::Vec3d &dir : {Slic3r::Vec3d(0.577, 0.211, 0.789), Slic3r::Vec3d(-0.313, 0.871, 0.379), Slic3r::Vec3d(0.137, -0.417, -0.898)}) {
        std::vector<igl::Hit<float>> hits;
        Slic3r::AABBTreeIndirect::intersect_ray_all_hits(shell.vertices, shell.indices, tree, p, dir, hits);
        odd += hits.size() % 2;
    }
    return odd > 1;
}

// Whether a part has a closed space inside: a shell wound the other way round than a larger one around it. A part that is inside-out as
// a whole has none.
bool has_cavity(const indexed_triangle_set &its)
{
    struct Shell { indexed_triangle_set its; double volume; Slic3r::BoundingBoxf3 box; };
    std::vector<Shell> shells;
    for (indexed_triangle_set &s : Slic3r::its_split(its))
        if (const double volume = Slic3r::its_volume(s); std::abs(volume) >= EPSILON) {
            const auto box = Slic3r::bounding_box(s);
            shells.push_back({std::move(s), volume, box});
        }
    for (const Shell &outer : shells) {
        std::optional<Slic3r::AABBTreeIndirect::Tree<3, float>> tree;
        for (const Shell &inner : shells) {
            if ((inner.volume < 0.) == (outer.volume < 0.) || std::abs(inner.volume) >= std::abs(outer.volume) || !outer.box.contains(inner.box))
                continue;
            if (!tree)
                tree = Slic3r::AABBTreeIndirect::build_aabb_tree_over_indexed_triangle_set(outer.its.vertices, outer.its.indices);
            if (is_inside(outer.its, *tree, inner.its.vertices.front().cast<double>()))
                return true;
        }
    }
    return false;
}

} // namespace

using namespace Slic3r;

json OrcaEngine::smooth_blend(int object, int instance, double radius)
{
    const unsigned cancels = m_cancels; // before the wait for the lock, as slice()
    std::lock_guard<std::mutex> lock(m_mutex);
    ModelObject &obj = object_at(object);
    if (instance < 0 || instance >= int(obj.instances.size()))
        throw std::runtime_error("Invalid instance");
    if (!(radius > 0.))
        throw std::runtime_error("The blend radius must be positive");

    const Transform3d inst = obj.instances[instance]->get_matrix();
    indexed_triangle_set all;
    int first = -1;
    int parts = 0;
    for (size_t i = 0; i < obj.volumes.size(); ++i) {
        const ModelVolume *vol = obj.volumes[i];
        if (!vol->is_model_part())
            continue;
        if (first < 0)
            first = int(i);
        ++parts;
        indexed_triangle_set its = vol->mesh().its;
        // The level set knows only outside and inside the outer surface: a hollow part came back solid.
        if (has_cavity(its))
            throw std::runtime_error("\"" + vol->name + "\" is hollow, and Smooth blend would fill the space inside. Nothing was changed. "
                                     "Blend first, then hollow the result.");
        its_transform(its, inst * vol->get_matrix());
        its_merge(all, its);
    }
    if (first < 0 || all.indices.empty())
        throw std::runtime_error("The object has no model part");

    using clock = std::chrono::steady_clock;
    const auto t0 = clock::now();
    auto ms = [&](clock::time_point a) { return std::chrono::duration<double, std::milli>(clock::now() - a).count(); };
    const BoundingBoxf3 box = bounding_box(all);
    const double diag = box.size().norm();
    // The closing's cost grows with the narrow band (r / voxel voxels wide): a 40 mm radius at diag/300 touched
    // 91M voxels on a flat gear and never finished on WSA. 300 voxels along the diagonal, coarser when the box
    // of the grown object would hold more than kVoxelBudget voxels (a bound on the band, ~4 s / 230 MB for the
    // gear on a desktop). The radius is at least 2 voxels so the closing has something to grip, at most a third
    // of the diagonal.
    constexpr double kVoxelBudget = 8e6;
    const double grow = std::clamp(radius, 0., diag / 3.);
    const Vec3d size = box.size();
    const double grown = (size.x() + 2. * grow) * (size.y() + 2. * grow) * (size.z() + 2. * grow);
    const double voxel = std::max(diag / 300., std::cbrt(grown / kVoxelBudget));
    const double r = std::clamp(radius, 2. * voxel, diag / 3.);
    const float scale = float(1. / voxel);
    // Bands in voxels: the grow needs r + 3 outside the surface, the shrink r + 3 inside the grown one; the rest
    // only 3 (half the work of r + 3 on both sides, same surface).
    const float band = float(r * scale) + 3.f;
    const float thin = 3.f;

    m_interrupt = false;
    if (m_cancels != cancels)
        throw std::runtime_error("Cancelled");
    struct Interrupter {
        const std::atomic<bool> &flag;
        void start(const char * = nullptr) {}
        void end() {}
        bool wasInterrupted(int = -1) const { return flag.load(std::memory_order_relaxed); }
    } interrupter{m_interrupt};
    auto check = [&] {
        if (m_interrupt)
            throw std::runtime_error("Cancelled");
    };

    const std::vector<indexed_triangle_set> shells = its_split(all);
    BOOST_LOG_TRIVIAL(warning) << "smooth blend: start, " << all.indices.size() << " faces, " << shells.size() << " shells, diag " << diag << " mm, voxel " << voxel << " mm, r " << r << " mm, split in " << ms(t0) << " ms";
    // As Slic3r::mesh_to_grid (one level set per shell, so overlapping shells union cleanly), interruptible.
    // No openvdb::initialize(): it only registers grid/metadata types for file I/O, and those registrations kept every
    // grid type (double, int64, vec3, string, point data...) linked: -3.6 MB of liborca_jni (patch 0004 drops libslic3r's calls).
    // Under an ARM translator (WSA's Houdini: ro.dalvik.vm.native.bridge set) meshToVolume's band expansion
    // livelocked with 16 threads (2026-10-26, 176k-face gear, r 40: stuck >10 min mid-layer, all cores busy);
    // 4 threads finished in 18 s, 1 in 47 s. Native ARM devices keep every core.
    char bridge[PROP_VALUE_MAX] = {};
    const bool translated = __system_property_get("ro.dalvik.vm.native.bridge", bridge) > 0 && std::string(bridge) != "0";
    tbb::task_arena arena(translated ? 4 : tbb::task_arena::automatic);
    indexed_triangle_set out = arena.execute([&] {
    openvdb::FloatGrid::Ptr grid;
    for (const indexed_triangle_set &shell : shells) {
        // OpenVDB signs by flood fill, not winding: inside-out shells (old blends, some STLs) voxelize fine.
        if (std::abs(its_volume(shell)) < EPSILON)
            continue;
        auto sub = openvdb::tools::meshToVolume<openvdb::FloatGrid>(interrupter, MeshAdapter{shell, scale}, openvdb::math::Transform(), band, thin, 0);
        check();
        if (grid && sub)
            openvdb::tools::csgUnion(*grid, *sub);
        else if (sub)
            grid = std::move(sub);
    }
    if (!grid)
        throw std::runtime_error("The object could not be voxelized");
    grid = openvdb::tools::levelSetRebuild(*grid, 0.f, band, thin, nullptr, &interrupter);
    check();
    BOOST_LOG_TRIVIAL(warning) << "smooth blend: voxelized " << grid->activeVoxelCount() << " voxels in " << ms(t0) << " ms";
    auto t1 = clock::now();
    grid = openvdb::tools::levelSetRebuild(*grid, float(r * scale), thin, band, nullptr, &interrupter);
    check();
    BOOST_LOG_TRIVIAL(warning) << "smooth blend: grown in " << ms(t1) << " ms";
    t1 = clock::now();
    grid = openvdb::tools::levelSetRebuild(*grid, float(-r * scale), thin, thin, nullptr, &interrupter);
    check();
    BOOST_LOG_TRIVIAL(warning) << "smooth blend: shrunk in " << ms(t1) << " ms";
    t1 = clock::now();
    // grid_to_mesh divides by this to get back to mm.
    grid->insertMeta("voxel_scale", openvdb::FloatMetadata(scale));
    return grid_to_mesh(*grid, 0., 0.05);
    });
    BOOST_LOG_TRIVIAL(warning) << "smooth blend: meshed " << out.indices.size() << " faces";
    if (out.indices.empty())
        throw std::runtime_error("The blend produced no surface");
    its_merge_vertices(out);
    // volumeToMesh winds the faces inward (signed volume < 0); a second blend then skipped the shell as empty.
    if (its_volume(out) < 0.)
        its_flip_triangles(out);

    push_undo();
    ModelVolume *keep = obj.volumes[first];
    const Transform3d back = (inst * keep->get_matrix()).inverse();
    its_transform(out, back);
    // Going back into a mirrored part's frame turns the winding round; the part's own mesh is wound outward.
    if (back.linear().determinant() < 0.)
        its_flip_triangles(out);
    keep->set_mesh(std::move(out));
    keep->reset_extra_facets();
    keep->calculate_convex_hull();
    keep->invalidate_convex_hull_2d();
    for (int i = int(obj.volumes.size()) - 1; i > first && parts > 1; --i)
        if (obj.volumes[i]->is_model_part()) {
            delete_volume_keep_ears(obj, size_t(i));
            --parts;
        }
    obj.sync_painted_modifiers(); // they share their part's mesh
    obj.invalidate_bounding_box();
    drop_to_bed(obj);
    return commit();
}

} // namespace orca
