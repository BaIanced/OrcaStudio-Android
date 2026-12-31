// OrcaEngine: live sculpting on a volume's mesh (MeshSculpt.hpp). A session keeps the part's mesh, its topology and a
// hit tree between calls, so a drag only costs the dabs: each call writes just the triangles it changed (a patch the
// app copies into its GL buffer) instead of the whole scene mesh. The part's mesh is written back at the stroke's end
// (or before any other engine call, see dispatch()). Works in the volume's own coordinates; rays and the brush radius
// come in world mm. The mesh is refined at a stroke's start when it is too coarse for the brush (a dynamic-topology
// start); during a stroke only vertices move. At its end, edges it stretched far (a grab) are split again.

#include "RayAim.hpp"
#include "SculptSession.hpp"
#include "Thumbnails.hpp"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdio>
#include <fstream>
#include <future>
#include <limits>
#include <optional>
#include <stdexcept>
#include <unordered_map>

#include "libslic3r/AABBTreeIndirect.hpp"
#include "libslic3r/Model.hpp"
#include "libslic3r/TriangleMesh.hpp"
#include "libslic3r/TriangleSelector.hpp"

#include <boost/log/trivial.hpp>
#include <chrono>

namespace orca {

using namespace Slic3r;

struct OrcaEngine::HullJob {
    std::shared_ptr<const TriangleMesh> hull; // the placeholder the result goes into
    std::future<TriangleMesh> result;
};

meshdeform::Mesh sculpt_to_mesh(const indexed_triangle_set &src)
{
    meshdeform::Mesh m;
    m.vertices.reserve(src.vertices.size());
    for (const stl_vertex &v : src.vertices)
        m.vertices.push_back({v.x(), v.y(), v.z()});
    m.faces.reserve(src.indices.size());
    for (const stl_triangle_vertex_indices &f : src.indices)
        m.faces.push_back({f[0], f[1], f[2]});
    return m;
}

indexed_triangle_set sculpt_to_its(const meshdeform::Mesh &m)
{
    indexed_triangle_set its;
    its.vertices.reserve(m.vertices.size());
    for (const meshdeform::Vec3 &v : m.vertices)
        its.vertices.emplace_back(float(v.x), float(v.y), float(v.z));
    its.indices.reserve(m.faces.size());
    for (const auto &f : m.faces)
        its.indices.emplace_back(f[0], f[1], f[2]);
    return its;
}

// Paint across a refine or a split. Both only add edge midpoints, so every new triangle lies inside one old triangle, and
// its centroid tells which painted piece (an old triangle, or a sub-triangle of a partly painted one) it takes the state
// of. Upstream's remap_painting() (a brush-like patch fill per overlapping face) took 31 s on a refined 191k-face insole;
// this is one nearest-piece lookup per new triangle. New triangles are painted whole (no sub-triangles): the boundary of
// a partly painted old triangle snaps to the new triangles, which are at most a fifth of the brush radius long.
struct SculptPaint {
    indexed_triangle_set its;                                     // the triangles the paint indexes
    std::array<TriangleSelector::TriangleSplittingData, 4> data;  // supports, seam, colour, fuzzy skin
};

static std::array<FacetsAnnotation *, 4> paint_sets(ModelVolume &vol)
{
    return {&vol.supported_facets, &vol.seam_facets, &vol.mmu_segmentation_facets, &vol.fuzzy_skin_facets};
}

// The part's paint before its mesh is replaced by one with other triangles. [geometry] has the part's triangles in the
// same order (paint is per triangle) but may be newer: an unflushed session's moved vertices. It is the source then, so
// paint follows the sculpted surface, not the pre-stroke one.
static std::optional<SculptPaint> sculpt_save_paint(ModelVolume &vol, const meshdeform::Mesh &geometry)
{
    if (!vol.is_model_part())
        return std::nullopt;
    const auto sets = paint_sets(vol);
    if (std::all_of(sets.begin(), sets.end(), [](const FacetsAnnotation *f) { return f->empty(); }))
        return std::nullopt;
    SculptPaint p;
    p.its = geometry.faces.size() == vol.mesh().its.indices.size() ? sculpt_to_its(geometry) : vol.mesh().its;
    for (size_t k = 0; k < sets.size(); ++k)
        p.data[k] = sets[k]->get_data();
    return p;
}

// The bits of one whole (unsplit) triangle in [state], as TriangleSelector::serialize() writes them.
static std::vector<bool> leaf_bits(EnforcerBlockerType state)
{
    indexed_triangle_set one;
    one.vertices = {stl_vertex(0.f, 0.f, 0.f), stl_vertex(1.f, 0.f, 0.f), stl_vertex(0.f, 1.f, 0.f)};
    one.indices = {stl_triangle_vertex_indices(0, 1, 2)};
    const TriangleMesh mesh(std::move(one));
    TriangleSelector sel(mesh);
    sel.set_facet(0, state);
    return sel.serialize().bitstream;
}

static TriangleSelector::TriangleSplittingData sculpt_remap(const indexed_triangle_set &src, const TriangleSelector::TriangleSplittingData &data,
                                                            const indexed_triangle_set &dst)
{
    TriangleSelector::TriangleSplittingData out;
    if (data.triangles_to_split.empty())
        return out;
    std::vector<std::pair<EnforcerBlockerType, std::vector<bool>>> codes;
    for (EnforcerBlockerType s : TriangleSelector::extract_used_facet_states(data))
        if (s != EnforcerBlockerType::NONE)
            codes.emplace_back(s, leaf_bits(s));

    // The painted pieces with their state. Whole painted triangles are read straight from the bitstream; only triangles
    // stored split need a TriangleSelector over the old mesh.
    indexed_triangle_set pieces;
    std::vector<EnforcerBlockerType> piece_state;
    auto add = [&](const Vec3f &a, const Vec3f &b, const Vec3f &c, EnforcerBlockerType s) {
        const int n = int(pieces.vertices.size());
        pieces.vertices.insert(pieces.vertices.end(), {a, b, c});
        pieces.indices.emplace_back(n, n + 1, n + 2);
        piece_state.push_back(s);
    };
    std::vector<char> split(src.indices.size(), 0);
    bool any_split = false;
    for (size_t j = 0; j < data.triangles_to_split.size(); ++j) {
        const int t = data.triangles_to_split[j].triangle_idx;
        const size_t b = size_t(data.triangles_to_split[j].bitstream_start_idx);
        const size_t e = j + 1 < data.triangles_to_split.size() ? size_t(data.triangles_to_split[j + 1].bitstream_start_idx) : data.bitstream.size();
        if (t < 0 || size_t(t) >= src.indices.size() || e < b || e > data.bitstream.size())
            continue;
        const auto code = std::find_if(codes.begin(), codes.end(), [&](const auto &c) {
            return c.second.size() == e - b && std::equal(c.second.begin(), c.second.end(), data.bitstream.begin() + std::ptrdiff_t(b));
        });
        if (code != codes.end()) {
            const auto &f = src.indices[size_t(t)];
            add(src.vertices[f[0]], src.vertices[f[1]], src.vertices[f[2]], code->first);
        } else {
            split[size_t(t)] = 1;
            any_split = true;
        }
    }
    if (any_split) {
        const TriangleMesh mesh(src);
        TriangleSelector sel(mesh);
        sel.deserialize(data, false);
        for (const auto &c : codes) {
            std::vector<int> from;
            const indexed_triangle_set f = sel.get_facets_strict(c.first, &from);
            for (size_t k = 0; k < f.indices.size() && k < from.size(); ++k)
                if (from[k] >= 0 && size_t(from[k]) < split.size() && split[size_t(from[k])])
                    add(f.vertices[f.indices[k][0]], f.vertices[f.indices[k][1]], f.vertices[f.indices[k][2]], c.first);
        }
    }
    if (pieces.indices.empty())
        return out;

    const auto tree = AABBTreeIndirect::build_aabb_tree_over_indexed_triangle_set(pieces.vertices, pieces.indices);
    Eigen::AlignedBox3d box;
    for (const stl_vertex &v : pieces.vertices)
        box.extend(v.cast<double>());
    std::unordered_map<int, const std::vector<bool> *> bits;
    for (const auto &c : codes)
        bits[int(c.first)] = &c.second;
    for (size_t i = 0; i < dst.indices.size(); ++i) {
        const auto &f = dst.indices[i];
        const Vec3d a = dst.vertices[f[0]].cast<double>(), b = dst.vertices[f[1]].cast<double>(), c = dst.vertices[f[2]].cast<double>();
        const Vec3d g = (a + b + c) / 3.;
        // The centroid's distance to the triangle's own nearest edge (2 * area / (3 * longest edge)). A centroid inside a
        // painted piece is ~0 from it; one in an unpainted old triangle is at least this far from every painted piece (its
        // triangle lies inside that old triangle), also across a crease. Half of it separates the two.
        const double longest = std::max({(b - a).norm(), (c - b).norm(), (a - c).norm()});
        if (!(longest > 0.))
            continue;
        const double lim = 0.5 * (b - a).cross(c - a).norm() / (3. * longest);
        if (box.squaredExteriorDistance(g) > lim * lim)
            continue;
        size_t hit = 0;
        Vec3d at;
        const double d2 = AABBTreeIndirect::squared_distance_to_indexed_triangle_set(pieces.vertices, pieces.indices, tree, g, hit, at);
        // On a shared edge of two pieces the tree's first nearest one wins (fixed for the same data).
        if (d2 < 0. || d2 > lim * lim)
            continue;
        const EnforcerBlockerType s = piece_state[hit];
        const std::vector<bool> &code = *bits[int(s)];
        out.triangles_to_split.emplace_back(int(i), int(out.bitstream.size()));
        out.bitstream.insert(out.bitstream.end(), code.begin(), code.end());
        out.used_states[size_t(s)] = true;
    }
    return out;
}

// The saved paint on the part's new mesh (no paint: the part's paint is cleared, as before).
static void sculpt_restore_paint(ModelVolume &vol, const std::optional<SculptPaint> &p)
{
    vol.reset_extra_facets();
    if (!p)
        return;
    const auto sets = paint_sets(vol);
    for (size_t k = 0; k < sets.size(); ++k) {
        auto data = sculpt_remap(p->its, p->data[k], vol.mesh().its);
        if (!data.triangles_to_split.empty())
            sets[k]->set_data(std::move(data));
    }
}

// Moller-Trumbore; the ray parameter or -1.
static double ray_triangle(const Vec3d &o, const Vec3d &d, const meshdeform::Vec3 &a0, const meshdeform::Vec3 &b0, const meshdeform::Vec3 &c0)
{
    const Vec3d a(a0.x, a0.y, a0.z), b(b0.x, b0.y, b0.z), c(c0.x, c0.y, c0.z);
    const Vec3d e1 = b - a, e2 = c - a, p = d.cross(e2);
    const double det = e1.dot(p);
    if (std::abs(det) < 1e-14)
        return -1.;
    const double inv = 1. / det;
    const Vec3d s = o - a;
    const double u = s.dot(p) * inv;
    if (u < 0. || u > 1.)
        return -1.;
    const Vec3d q = s.cross(e1);
    const double v = d.dot(q) * inv;
    if (v < 0. || u + v > 1.)
        return -1.;
    const double t = e2.dot(q) * inv;
    return t > 0. ? t : -1.;
}

std::optional<OrcaEngine::SculptSession::Hit> OrcaEngine::SculptSession::hit(const Vec3d &o, const Vec3d &dir) const
{
    const Vec3d d = off_axis<Vec3d>(dir);
    double best = std::numeric_limits<double>::max();
    int face = -1;
    std::vector<igl::Hit<float>> hits;
    AABBTreeIndirect::intersect_ray_all_hits(base->its.vertices, base->its.indices, tree, o, d, hits, eps);
    for (const auto &h : hits)
        if (!touched[size_t(h.id)]) {
            best = h.t;
            face = h.id;
            break;
        }
    for (int f : touched_list) {
        const auto &tri = mesh.faces[size_t(f)];
        const double t = ray_triangle(o, d, mesh.vertices[tri[0]], mesh.vertices[tri[1]], mesh.vertices[tri[2]]);
        if (t > 0. && t < best) {
            best = t;
            face = f;
        }
    }
    if (face < 0)
        return std::nullopt;
    const Vec3d p = o + d * best;
    int seed = -1;
    double near = std::numeric_limits<double>::max();
    for (int v : mesh.faces[size_t(face)]) {
        const auto &q = mesh.vertices[size_t(v)];
        const double d2 = (Vec3d(q.x, q.y, q.z) - p).squaredNorm();
        if (d2 < near) {
            near = d2;
            seed = v;
        }
    }
    return Hit{p, seed, face};
}

void OrcaEngine::SculptSession::touch(const std::vector<int> &verts)
{
    for (int v : verts)
        for (int j = topo.fstart[v]; j < topo.fstart[v + 1]; ++j) {
            const int f = topo.faces[size_t(j)];
            if (!touched[size_t(f)]) {
                touched[size_t(f)] = 1;
                touched_list.push_back(f);
            }
        }
}

void OrcaEngine::sculpt_build(int object, int instance, int volume)
{
    ModelObject &obj = object_at(object);
    ModelVolume *vol = obj.volumes[volume];
    auto s = std::make_shared<SculptSession>();
    s->object = object;
    s->instance = instance;
    s->volume = volume;
    s->current = s->base = vol->mesh_ptr();
    const indexed_triangle_set &its = s->base->its;
    const auto t0 = std::chrono::steady_clock::now();
    auto ms = [&t0] { return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - t0).count(); };
    // The hit tree (the slowest part) is built beside the mesh copy and its topology.
    auto tree = std::async(std::launch::async, [&its] { return AABBTreeIndirect::build_aabb_tree_over_indexed_triangle_set(its.vertices, its.indices); });
    s->mesh = sculpt_to_mesh(its);
    const auto t_mesh = ms();
    s->topo = meshsculpt::build_topology(s->mesh);
    const auto t_topo = ms();
    s->tree = tree.get();
    BOOST_LOG_TRIVIAL(warning) << "sculpt: session on " << its.indices.size() << " faces: mesh " << t_mesh << " ms, topology " << t_topo
                               << " ms, tree done " << ms() << " ms";
    const double l = its_average_edge_length(its);
    if (l > 0)
        s->eps = 1e-6 * l * l;
    s->touched.assign(its.indices.size(), 0);
    m_sculpt = std::move(s);
}

// The sculpted part's copies in the scene mesh; the same order, matrices and ids as write_mesh().
void OrcaEngine::sculpt_copies()
{
    SculptSession &s = *m_sculpt;
    s.copies.clear();
    size_t first = 0, k = 0;
    for (size_t oi = 0; oi < m_model->objects.size(); ++oi) {
        const ModelObject *obj = m_model->objects[oi];
        for (size_t ii = 0; ii < obj->instances.size(); ++ii)
            for (size_t vi = 0; vi < obj->volumes.size(); ++vi) {
                const ModelVolume *vol = obj->volumes[vi];
                // write_mesh()'s own offsets: parts cut by negative volumes have other triangle counts.
                if (k < m_mesh_first.size())
                    first = m_mesh_first[k];
                ++k;
                if (int(oi) == s.object && int(vi) == s.volume) {
                    const auto design = design_offset(oi, ii);
                    const Transform3d shown = design ? Transform3d(Eigen::Translation3d((*design)[0], (*design)[1], (*design)[2])) : obj->instances[ii]->get_matrix();
                    const Transform3d frame = shown * vol->get_matrix();
                    const float id = int(oi) == m_build_object ? -1000.f - float(vi) : float(oi * INSTANCE_ID_STRIDE + ii);
                    s.copies.push_back({first, frame, frame.linear().determinant() < 0., id, float(100 + filament_of(*obj, *vol))});
                    if (int(ii) == s.instance)
                        s.frame = frame;
                }
                first += vol->mesh().its.indices.size();
            }
    }
    s.copies_version = m_mesh_version;
}

bool OrcaEngine::sculpting(size_t object, size_t volume) const
{
    return m_sculpt && m_sculpt->object == int(object) && m_sculpt->volume == int(volume);
}

bool OrcaEngine::sculpt_flush_locked()
{
    if (!m_sculpt || !m_sculpt->dirty)
        return false;
    SculptSession &s = *m_sculpt;
    if (s.object < 0 || s.object >= int(m_model->objects.size()) || s.volume >= int(m_model->objects[s.object]->volumes.size()) ||
        m_model->objects[s.object]->volumes[s.volume]->mesh_ptr() != s.current) {
        m_sculpt.reset();
        return false;
    }
    ModelObject &obj = *m_model->objects[s.object];
    ModelVolume *vol = obj.volumes[s.volume];
    const auto t0 = std::chrono::steady_clock::now();
    vol->set_mesh(sculpt_to_its(s.mesh));
    const auto t_mesh = std::chrono::steady_clock::now();
    // The hull is computed in the background. Until it is in, the part's hull is its bounding box (a fresh hull object of
    // this mesh only, which the job then fills; min_z() reads the mesh, so dropping to the bed stays exact).
    std::shared_ptr<const TriangleMesh> mesh = vol->mesh_ptr();
    const BoundingBoxf3 bb = mesh->bounding_box();
    const Vec3d size = bb.size().cwiseMax(Vec3d::Constant(1e-3));
    indexed_triangle_set box = its_make_cube(size.x(), size.y(), size.z());
    for (stl_vertex &v : box.vertices)
        v += bb.min.cast<float>();
    vol->set_mesh(std::move(box));
    vol->calculate_convex_hull();
    vol->set_mesh(mesh);
    auto job = std::make_shared<HullJob>();
    job->hull = vol->get_convex_hull_shared_ptr();
    job->result = std::async(std::launch::async, [mesh] { return mesh->convex_hull_3d(); });
    m_hull_jobs.push_back(std::move(job));
    vol->invalidate_convex_hull_2d();
    obj.invalidate_bounding_box();
    auto ms = [](auto a, auto b) { return std::chrono::duration_cast<std::chrono::milliseconds>(b - a).count(); };
    BOOST_LOG_TRIVIAL(warning) << "sculpt: flush " << s.mesh.faces.size() << " faces: set mesh " << ms(t0, t_mesh) << " ms, box hull "
                               << ms(t_mesh, std::chrono::steady_clock::now()) << " ms";
    obj.sync_painted_modifiers(); // they share their part's mesh
    s.current = vol->mesh_ptr();
    s.dirty = false;
    m_aabb.clear();
    m_neighbors.clear();
    return true;
}

// A stroke's end: the session's mesh goes into the part like sculpt_flush_locked(), but first the edges its strokes
// stretched past twice the refine length (a grab pulls them long) are split, so the next stroke has vertices there
// (dynamic topology between strokes; splitting mid-stroke would rebuild the topology every dab). Facet indices change
// then, so the part's painting is remapped onto the new triangles and the session is rebuilt on the new mesh. True when
// the part's mesh changed.
bool OrcaEngine::sculpt_finish_locked()
{
    if (!m_sculpt || !m_sculpt->dirty)
        return false;
    SculptSession &s = *m_sculpt;
    bool split = false;
    std::optional<SculptPaint> saved;
    if (!s.touched_list.empty() && s.refined_to < std::numeric_limits<double>::max()) {
        const double limit2 = 4. * s.refined_to * s.refined_to;
        auto len2 = [&s](int a, int b) {
            const auto &p = s.mesh.vertices[size_t(a)], &q = s.mesh.vertices[size_t(b)];
            return (p.x - q.x) * (p.x - q.x) + (p.y - q.y) * (p.y - q.y) + (p.z - q.z) * (p.z - q.z);
        };
        // Only the sculpted region: a part refined within the face budget may have long edges elsewhere.
        std::vector<char> near(s.mesh.vertices.size(), 0);
        bool stretched = false;
        for (int f : s.touched_list) {
            const auto &tri = s.mesh.faces[size_t(f)];
            for (int k = 0; k < 3; ++k) {
                near[size_t(tri[k])] = 1;
                stretched = stretched || len2(tri[k], tri[(k + 1) % 3]) > limit2;
            }
        }
        if (stretched) {
            // The part's paint indexes the session's triangles; taken before the split renumbers them.
            if (s.object < int(m_model->objects.size()) && s.volume < int(m_model->objects[s.object]->volumes.size()))
                saved = sculpt_save_paint(*m_model->objects[s.object]->volumes[s.volume], s.mesh);
            const auto t0 = std::chrono::steady_clock::now();
            const size_t before = s.mesh.faces.size();
            // New midpoints (past the mask) lie on split edges, so they count as sculpted.
            auto in = [&near](int v) { return size_t(v) >= near.size() || near[size_t(v)]; };
            try {
                meshdeform::detail::refine_with_predicate(s.mesh, std::max<size_t>(600000, before),
                                                          [&](int a, int b) { return in(a) && in(b) && len2(a, b) > limit2; });
            } catch (...) {
                // Out of memory after a first pass: the topology is still that of the old triangles.
                if (s.mesh.faces.size() != before)
                    drop_stroke();
                throw;
            }
            split = s.mesh.faces.size() != before;
            BOOST_LOG_TRIVIAL(warning) << "sculpt: stroke end split " << before << " -> " << s.mesh.faces.size() << " faces in "
                                       << std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - t0).count() << " ms";
        }
    }
    const int oi = s.object, ii = s.instance, vi = s.volume;
    const double refined = s.refined_to;
    const auto center = s.mirror_center;
    try {
        if (!sculpt_flush_locked())
            return false;
        if (!split)
            return true;
        ModelVolume *vol = m_model->objects[oi]->volumes[vi];
        const auto t0 = std::chrono::steady_clock::now();
        sculpt_restore_paint(*vol, saved);
        if (saved)
            BOOST_LOG_TRIVIAL(warning) << "sculpt: stroke end paint restore "
                                       << std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - t0).count() << " ms";
        sculpt_build(oi, ii, vi);
        m_sculpt->refined_to = refined;
        m_sculpt->mirror_center = center;
    } catch (...) {
        // Out of memory after the split: the part's paint, or the session's topology, is still that of the old triangles.
        if (split)
            drop_stroke();
        throw;
    }
    return true;
}

// Back to the scene from before the stroke, whose undo step is the top one. The session goes.
void OrcaEngine::drop_stroke()
{
    m_sculpt.reset();
    m_aabb.clear();
    m_neighbors.clear();
    m_fill_preview.reset();
    if (m_undo.empty())
        return;
    restore_snapshot(m_undo.back());
    m_undo.pop_back();
}

bool OrcaEngine::sculpt_flush()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    const bool flushed = sculpt_flush_locked();
    sculpt_hulls_locked(true);
    return flushed;
}

// Finished hull jobs (all of them, waiting, with [wait]) go into their placeholder hulls. A placeholder is shared only by
// the volumes (the part, undo copies) that hold the mesh it was made for, so filling it in place fixes them all. Writing
// through const is fine: calculate_convex_hull() made it with make_shared<TriangleMesh> (not a const object), and only
// sculpt calls run while a job is open (sculpt_flush() closes them), so no slice copy reads it meanwhile.
void OrcaEngine::sculpt_hulls_locked(bool wait)
{
    for (auto it = m_hull_jobs.begin(); it != m_hull_jobs.end();) {
        if (!wait && (*it)->result.wait_for(std::chrono::seconds(0)) != std::future_status::ready) {
            ++it;
            continue;
        }
        // Off the list before get(): a job that threw would stay with a used-up future and fail every later flush.
        const std::shared_ptr<HullJob> open = std::move(*it);
        it = m_hull_jobs.erase(it);
        HullJob &job = *open;
        const auto t0 = std::chrono::steady_clock::now();
        TriangleMesh hull;
        try {
            hull = job.result.get();
        } catch (const std::exception &e) {
            BOOST_LOG_TRIVIAL(error) << "sculpt: hull failed, the part keeps its box hull: " << e.what();
            continue;
        }
        if (job.hull.use_count() > 1) {
            const_cast<TriangleMesh &>(*job.hull) = std::move(hull);
            for (ModelObject *obj : m_model->objects)
                for (ModelVolume *vol : obj->volumes)
                    if (vol->get_convex_hull_shared_ptr() == job.hull) {
                        vol->invalidate_convex_hull_2d();
                        obj->invalidate_bounding_box();
                    }
        }
        BOOST_LOG_TRIVIAL(warning) << "sculpt: hull in, waited "
                                   << std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - t0).count() << " ms";
    }
}

json OrcaEngine::commit_stroke()
{
    json scene;
    try {
        scene = commit();
    } catch (...) {
        take_back_stroke();
        throw;
    }
    m_stroke = {};
    return scene;
}

json OrcaEngine::sculpt_end()
{
    std::lock_guard<std::mutex> lock(m_mutex);
    if (m_sculpt)
        m_sculpt->grabbing = false;
    if (!sculpt_finish_locked())
        return scene_json();
    drop_to_bed(*m_model->objects[m_sculpt->object]);
    return commit_stroke();
}

json OrcaEngine::sculpt(const std::array<int, 3> &target, const std::vector<std::array<double, 6>> &rays, const std::string &brush,
                        double radius, double strength, bool invert, bool new_stroke, bool end, bool probe, int mirror)
{
    if (probe)
        new_stroke = end = false;
    std::lock_guard<std::mutex> lock(m_mutex);
    sculpt_hulls_locked(false);
    if (!(radius > 0.) || !std::isfinite(radius))
        throw std::runtime_error("Invalid brush radius");
    const meshsculpt::Brush kind = meshsculpt::brush_of(brush);
    const auto [oi, ii, vi] = target;
    ModelObject &obj = object_at(oi);
    if (ii < 0 || ii >= int(obj.instances.size()) || vi < 0 || vi >= int(obj.volumes.size()))
        throw std::runtime_error("Invalid sculpt target");
    ModelVolume *vol = obj.volumes[vi];
    if (!vol->is_model_part())
        throw std::runtime_error("Only model parts can be sculpted");

    bool committed = false;
    // The patches index the mesh file's triangles.
    if (m_mesh_behind && !probe) {
        write_files(true, true);
        committed = true;
    }
    // A probe on another part (hover) keeps that part's sculpt too.
    if (probe && m_sculpt && (m_sculpt->object != oi || m_sculpt->volume != vi))
        sculpt_flush_locked();
    if (new_stroke) {
        // An unfinished stroke goes into its mesh first, so the undo step has it.
        sculpt_flush_locked();
        push_undo();
        m_stroke = std::move(m_step);
        m_step   = {};
    }
    // A session that no longer matches this part's mesh (undo, another edit, a first stroke) is rebuilt. A session whose
    // tree has gone stale under many moved faces is rebuilt at a stroke's start.
    bool fresh = m_sculpt && m_sculpt->object == oi && m_sculpt->volume == vi && m_sculpt->current == vol->mesh_ptr();
    if (fresh && new_stroke && m_sculpt->touched_list.size() > std::max<size_t>(20000, m_sculpt->mesh.faces.size() / 10)) {
        sculpt_flush_locked();
        fresh = false;
    }
    // Same part, same mesh (the stale-tree rebuild): it is still refined for the last brush.
    const bool same_part = m_sculpt && m_sculpt->object == oi && m_sculpt->volume == vi;
    double refined = same_part && m_sculpt->current == vol->mesh_ptr() ? m_sculpt->refined_to : std::numeric_limits<double>::max();
    // Same part (also after an undo): the symmetry planes stay.
    const auto center = same_part ? m_sculpt->mirror_center : std::nullopt;

    // Volume units per world mm: the copy's and the part's scale together (cube root of the volume factor). The copy's
    // frame as sculpt_copies() finds it.
    const auto design = design_offset(oi, ii);
    const Transform3d shown = design ? Transform3d(Eigen::Translation3d((*design)[0], (*design)[1], (*design)[2])) : obj.instances[ii]->get_matrix();
    const double scale = std::cbrt(std::abs((shown * vol->get_matrix()).linear().determinant()));
    const double local_radius = radius / std::max(scale, 1e-9);

    // Too coarse for this brush: split edges to a fifth of the radius, within a face budget (the budget wins on huge
    // parts). The refined mesh goes into the part and the scene at once. Checked before the session is (re)built, so a
    // part's first stroke builds it once, on the refined mesh.
    const double edge = local_radius / 5.;
    if (new_stroke && edge < refined * 0.9) try {
        refined = edge;
        if (fresh)
            m_sculpt->refined_to = edge;
        meshdeform::Mesh m = fresh ? std::move(m_sculpt->mesh) : sculpt_to_mesh(vol->mesh().its);
        const size_t budget = std::max<size_t>(400000, m.faces.size());
        double longest = 0.;
        for (const auto &f : m.faces)
            for (int k = 0; k < 3; ++k) {
                const auto &a = m.vertices[f[k]], &b = m.vertices[f[(k + 1) % 3]];
                longest = std::max(longest, (a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z));
            }
        if (std::sqrt(longest) > edge && m.faces.size() < budget) {
            const size_t before = m.faces.size();
            // The part's paint indexes [m]'s triangles (the session moves vertices only); taken before the refine renumbers them.
            const auto t_s0 = std::chrono::steady_clock::now();
            const auto saved = sculpt_save_paint(*vol, m);
            const auto t_save = std::chrono::steady_clock::now();
            meshdeform::refine_to_length(m, edge, budget);
            const auto t_refine = std::chrono::steady_clock::now();
            vol->set_mesh(sculpt_to_its(m));
            const auto t_set = std::chrono::steady_clock::now();
            sculpt_restore_paint(*vol, saved);
            const auto t_paint = std::chrono::steady_clock::now();
            // Edge midpoints only: the convex hull stays the same (qhull on the refined mesh took hundreds of ms).
            obj.invalidate_bounding_box();
            const auto t_hull = std::chrono::steady_clock::now();
            Step step = m_stroke; // a copy: the stroke goes on
            commit(step);
            committed = true;
            fresh = false;
            auto ms = [](auto a, auto b) { return std::chrono::duration_cast<std::chrono::milliseconds>(b - a).count(); };
            BOOST_LOG_TRIVIAL(warning) << "sculpt: refine " << before << " -> " << m.faces.size() << " faces " << ms(t_save, t_refine)
                                       << " ms, set mesh " << ms(t_refine, t_set) << " ms, paint " << (saved ? "save " : "none ")
                                       << ms(t_s0, t_save) << " ms restore " << ms(t_set, t_paint) << " ms, commit "
                                       << ms(t_hull, std::chrono::steady_clock::now()) << " ms";
        } else if (fresh)
            m_sculpt->mesh = std::move(m);
    } catch (...) {
        // Out of memory or storage: the session has given its mesh away, and the next stroke would index an empty one.
        drop_stroke();
        throw;
    }
    if (!fresh) {
        sculpt_build(oi, ii, vi);
        m_sculpt->refined_to = refined;
        m_sculpt->mirror_center = center;
        // The scene shows this part cut by a negative volume: redraw it whole, the patches index its own triangles.
        if (m_cut_previews.count(obj.volumes[vi])) {
            Step step = new_stroke ? m_stroke : Step{};
            show_edit(true, step);
            committed = true;
        }
    }
    if (m_sculpt->copies_version != m_mesh_version || m_sculpt->instance != ii) {
        m_sculpt->instance = ii;
        sculpt_copies();
    }
    SculptSession &ss = *m_sculpt;
    if (new_stroke)
        ss.grabbing = false;
    // A new stroke (or a rebuilt session) starts its heights from zero.
    if (new_stroke || ss.layer.stamp.size() != ss.mesh.vertices.size())
        ss.layer.begin(ss.mesh.vertices.size());
    const Transform3d to_local = ss.frame.inverse();
    // Symmetry: the sign flips of every mirror image the mask asks for, the stroke itself first.
    std::vector<Vec3d> images{Vec3d::Ones()};
    mirror &= 7;
    if (mirror && !probe) {
        if (!ss.mirror_center) {
            Vec3d lo = Vec3d::Constant(std::numeric_limits<double>::max()), hi = -lo;
            for (const auto &v : ss.mesh.vertices) {
                lo = lo.cwiseMin(Vec3d(v.x, v.y, v.z));
                hi = hi.cwiseMax(Vec3d(v.x, v.y, v.z));
            }
            ss.mirror_center = (lo + hi) * 0.5;
        }
        for (int m = 1; m < 8; ++m)
            if ((m & ~mirror) == 0)
                images.emplace_back(m & 1 ? -1. : 1., m & 2 ? -1. : 1., m & 4 ? -1. : 1.);
    }
    const Vec3d mc = ss.mirror_center.value_or(Vec3d::Zero());

    auto hit_of = [&ss](const Vec3d &o, const Vec3d &d) { return ss.hit(o, d); };

    ss.vstamp.resize(ss.mesh.vertices.size(), 0);
    ss.fstamp.resize(ss.mesh.faces.size(), 0);
    if (++ss.stamp == 0) {
        std::fill(ss.vstamp.begin(), ss.vstamp.end(), 0);
        std::fill(ss.fstamp.begin(), ss.fstamp.end(), 0);
        ss.stamp = 1;
    }
    std::vector<int> moved, dab_moved;
    // After each dab: the next dab's normals and hits follow the surface just made.
    auto settle = [&] {
        meshsculpt::update_normals(ss.mesh, ss.topo, dab_moved);
        for (int v : dab_moved) {
            if (ss.vstamp[size_t(v)] != ss.stamp) {
                ss.vstamp[size_t(v)] = ss.stamp;
                moved.push_back(v);
            }
            for (int j = ss.topo.fstart[v]; j < ss.topo.fstart[v + 1]; ++j) {
                const int f = ss.topo.faces[size_t(j)];
                if (!ss.touched[size_t(f)]) {
                    ss.touched[size_t(f)] = 1;
                    ss.touched_list.push_back(f);
                }
            }
        }
        dab_moved.clear();
    };
    bool any_hit = false;
    // The brush cursor: the last dab's centre and surface normal (volume coordinates).
    Vec3d cursor_point = Vec3d::Zero(), cursor_normal = Vec3d::UnitZ();
    int cursor_face = -1;
    for (const auto &r : rays) {
        const Vec3d o = to_local * Vec3d(r[0], r[1], r[2]);
        const Vec3d d = (to_local.linear() * Vec3d(r[3], r[4], r[5])).normalized();
        dab_moved.clear();
        if (probe) {
            if (const auto p = hit_of(o, d)) {
                any_hit = true;
                cursor_point = p->point;
                cursor_face = p->face;
            }
            continue;
        }
        if (kind == meshsculpt::Brush::Grab) {
            // Grab: the vertices under the first hit follow the finger on the plane through that hit facing the view.
            if (!ss.grabbing) {
                const auto p = hit_of(o, d);
                if (!p)
                    continue;
                any_hit = true;
                ss.grabbing = true;
                ss.grab_anchor = p->point;
                ss.grab_normal = -d;
                cursor_point = p->point;
                cursor_normal = -d;
                cursor_face = -1;
                ss.grab_verts.clear();
                ss.grab_w.clear();
                ss.grab_orig.clear();
                // The vertices a zero-strength dab would take (joined to the hit), with its falloff; per mirror image.
                std::unordered_map<int, size_t> slot;
                for (const Vec3d &sg : images) {
                    const auto h = &sg == &images.front() ? p : hit_of(mc + sg.cwiseProduct(o - mc), sg.cwiseProduct(d));
                    if (!h)
                        continue;
                    std::vector<int> verts;
                    meshsculpt::Stroke probe;
                    probe.brush = meshsculpt::Brush::Grab;
                    probe.center = {h->point.x(), h->point.y(), h->point.z()};
                    probe.radius = local_radius;
                    probe.seed = h->seed;
                    meshsculpt::dab(ss.mesh, ss.topo, probe, &verts);
                    for (int v : verts) {
                        const auto &q = ss.mesh.vertices[size_t(v)];
                        const double t = 1. - (Vec3d(q.x, q.y, q.z) - h->point).squaredNorm() / (local_radius * local_radius);
                        const auto [it, added] = slot.try_emplace(v, ss.grab_verts.size());
                        if (added) {
                            ss.grab_verts.push_back(v);
                            ss.grab_w.push_back(Vec3d::Zero());
                            ss.grab_orig.push_back(q);
                        }
                        ss.grab_w[it->second] += t * t * sg;
                    }
                }
                continue;
            }
            const double den = d.dot(ss.grab_normal);
            if (std::abs(den) < 1e-9)
                continue;
            const double t = (ss.grab_anchor - o).dot(ss.grab_normal) / den;
            if (!(t > 0.))
                continue;
            any_hit = true;
            cursor_point = o + d * t;
            cursor_normal = ss.grab_normal;
            cursor_face = -1;
            const Vec3d delta = o + d * t - ss.grab_anchor;
            for (size_t k = 0; k < ss.grab_verts.size(); ++k) {
                const auto &v0 = ss.grab_orig[k];
                const Vec3d w = ss.grab_w[k].cwiseProduct(delta);
                ss.mesh.vertices[size_t(ss.grab_verts[k])] = {v0.x + w.x(), v0.y + w.y(), v0.z + w.z()};
            }
            dab_moved = ss.grab_verts;
            settle();
        } else {
            // The stroke's dab, then its mirror images (the mirrored ray from the mirrored eye).
            for (const Vec3d &sg : images) {
                const auto p = hit_of(mc + sg.cwiseProduct(o - mc), sg.cwiseProduct(d));
                if (!p)
                    continue;
                if (&sg == &images.front()) {
                    any_hit = true;
                    cursor_point = p->point;
                    cursor_face = p->face;
                }
                meshsculpt::Stroke st;
                st.brush = kind;
                st.center = {p->point.x(), p->point.y(), p->point.z()};
                st.seed = p->seed;
                st.layer = &ss.layer;
                st.radius = local_radius;
                st.strength = std::clamp(strength, 0., 1.);
                st.invert = invert;
                meshsculpt::dab(ss.mesh, ss.topo, st, &dab_moved);
                settle();
            }
        }
    }

    // The changed faces, in order, as runs per copy (small gaps are sent along, so a dab is a few uploads, not hundreds).
    std::vector<int> faces;
    for (int v : moved)
        for (int j = ss.topo.fstart[v]; j < ss.topo.fstart[v + 1]; ++j) {
            const int f = ss.topo.faces[size_t(j)];
            if (ss.fstamp[size_t(f)] != ss.stamp) {
                ss.fstamp[size_t(f)] = ss.stamp;
                faces.push_back(f);
            }
        }
    std::sort(faces.begin(), faces.end());
    if (!moved.empty())
        ss.dirty = true;

    const std::string patch = end ? std::string() : stroke_patch(faces);

    if (end) {
        ss.grabbing = false;
        sculpt_finish_locked();
        drop_to_bed(obj);
        return commit_stroke();
    }
    json out = committed ? scene_json() : json::object();
    out["patch"] = patch;
    out["mesh_version"] = m_mesh_version;
    out["hit"] = any_hit;
    if (any_hit) {
        // The hit face as the dab left it; normals go to the world by the inverse transpose.
        if (cursor_face >= 0) {
            const auto &tri = ss.mesh.faces[size_t(cursor_face)];
            const auto &a = ss.mesh.vertices[size_t(tri[0])], &b = ss.mesh.vertices[size_t(tri[1])], &c = ss.mesh.vertices[size_t(tri[2])];
            const Vec3d n = Vec3d(b.x - a.x, b.y - a.y, b.z - a.z).cross(Vec3d(c.x - a.x, c.y - a.y, c.z - a.z));
            if (n.squaredNorm() > 0.)
                cursor_normal = n;
        }
        const Vec3d wp = ss.frame * cursor_point;
        Vec3d wn = ss.frame.linear().inverse().transpose() * cursor_normal;
        wn = wn.squaredNorm() > 0. ? Vec3d(wn.normalized()) : Vec3d(Vec3d::UnitZ());
        out["point"] = {wp.x(), wp.y(), wp.z()};
        out["normal"] = {wn.x(), wn.y(), wn.z()};
    }
    return out;
}

std::string OrcaEngine::stroke_patch(const std::vector<int> &faces)
{
    try {
        return sculpt_patch(faces);
    } catch (...) {
        take_back_stroke();
        throw;
    }
}

// The session's [faces] (sorted) in every copy of its part, written as a patch file for the app's GL buffer; "" for none.
std::string OrcaEngine::sculpt_patch(const std::vector<int> &faces)
{
    SculptSession &ss = *m_sculpt;
    std::string patch;
    if (!faces.empty()) {
        std::vector<std::pair<int, int>> runs; // [first, last]
        for (int f : faces) {
            if (!runs.empty() && f - runs.back().second <= 16)
                runs.back().second = f;
            else
                runs.push_back({f, f});
        }
        // Binary, native order: int32 run count; per run int32 first triangle (whole scene), int32 count, then per
        // triangle 3 x (position, normal, id, type) floats as in write_mesh().
        patch = m_mesh_path + ".patch";
        std::ofstream out(patch, std::ios::binary | std::ios::trunc);
        if (!out)
            throw std::runtime_error("Cannot write " + patch);
        auto put = [&out](auto v) { out.write(reinterpret_cast<const char *>(&v), sizeof(v)); };
        put(int32_t(runs.size() * ss.copies.size()));
        for (const auto &c : ss.copies)
            for (const auto &[a, b] : runs) {
                put(int32_t(c.first + size_t(a)));
                put(int32_t(b - a + 1));
                for (int f = a; f <= b; ++f) {
                    const auto &tri = ss.mesh.faces[size_t(f)];
                    Vec3f w[3];
                    for (int k = 0; k < 3; ++k) {
                        const auto &v = ss.mesh.vertices[size_t(tri[k])];
                        w[k] = (c.frame * Vec3d(v.x, v.y, v.z)).cast<float>();
                    }
                    if (c.flip)
                        std::swap(w[1], w[2]);
                    Vec3f n = (w[1] - w[0]).cross(w[2] - w[0]);
                    const float len = n.norm();
                    n = len > 0.f ? Vec3f(n / len) : Vec3f(0.f, 0.f, 1.f);
                    for (const Vec3f &p : w) {
                        for (int k = 0; k < 3; ++k) put(p[k]);
                        for (int k = 0; k < 3; ++k) put(n[k]);
                        put(c.id);
                        put(c.type);
                    }
                }
            }
        out.close();
        if (out.fail()) { // full storage: a cut patch must not reach the app
            std::remove(patch.c_str());
            throw std::runtime_error("Cannot write " + patch);
        }
    }
    return patch;
}

} // namespace orca
