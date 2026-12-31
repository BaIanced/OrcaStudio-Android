#include "Preview.hpp"

#include <algorithm>
#include <climits>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <cmath>
#include <fstream>
#include <limits>
#include <map>
#include <stdexcept>
#include <vector>

#include <boost/filesystem.hpp>
#include <tbb/parallel_for.h>

#include "libslic3r/GCode/GCodeProcessor.hpp"

namespace orca {

using namespace Slic3r;
using json = nlohmann::json;

namespace {

// Writes to "<path>.tmp" and renames it over <path> in finish(): the app memory-maps these files,
// and truncating a mapped file in place would raise SIGBUS in the reader (a rename keeps the old
// inode, and so an existing mapping, intact).
class FloatWriter
{
public:
    explicit FloatWriter(const std::string &path) : m_path(path), m_file(path + ".tmp", std::ios::binary | std::ios::trunc)
    {
        if (!m_file)
            throw std::runtime_error("Cannot write " + path);
        m_buffer.reserve(BUFFER_FLOATS);
    }
    ~FloatWriter()
    {
        if (m_file.is_open()) {
            m_file.close();
            std::remove((m_path + ".tmp").c_str());
        }
    }
    void put(float v)
    {
        m_buffer.push_back(v);
        if (m_buffer.size() == BUFFER_FLOATS)
            flush();
    }
    void put(const Vec3f &v) { put(v.x()); put(v.y()); put(v.z()); }
    void finish()
    {
        flush();
        m_file.close();
        if (m_file.fail() || std::rename((m_path + ".tmp").c_str(), m_path.c_str()) != 0)
            throw std::runtime_error("Cannot write " + m_path);
    }

private:
    static constexpr size_t BUFFER_FLOATS = 16384;

    // A failed write stays in the stream state, which finish() checks.
    void flush()
    {
        m_file.write(reinterpret_cast<const char *>(m_buffer.data()), std::streamsize(m_buffer.size() * sizeof(float)));
        m_buffer.clear();
    }

    std::string        m_path;
    std::ofstream      m_file;
    std::vector<float> m_buffer;
};

struct Range
{
    float lo = std::numeric_limits<float>::max();
    float hi = std::numeric_limits<float>::lowest();
    void  add(float v)
    {
        if (!std::isfinite(v))
            return;
        lo = std::min(lo, v);
        hi = std::max(hi, v);
    }
    json to_json() const { return lo <= hi ? json{lo, hi} : json{0., 0.}; }
};

// A count as the bits of a float record: as a number a float is exact up to 16.7 million only. The app reads it back (Buffers.kt, countIn).
float count_bits(uint32_t n)
{
    float f;
    static_assert(sizeof f == sizeof n);
    std::memcpy(&f, &n, sizeof f);
    return f;
}

constexpr int DEPTH_LABELS = 5;
// What labelling one layer may take: over 20 times what a dense layer on a large bed does. A G-code file can state any bead
// width and any place, and a bead a kilometre wide would cover more cells than there is memory for.
constexpr size_t   MAX_CELLS = 8000000;
constexpr uint32_t MAX_PAIRS = 400000000;

struct Segment
{
    Vec3f a, b;
    int   role;
    float width, height, speed, fan, temperature, rate, extruder, gcode;
};

// The roles' depth classes in PATH_VS (Shaders.kt, "lift"): faces of different classes are already ordered there.
int depth_class(int role)
{
    return role == 2 ? 4 : (role == 1 || role == 3) ? 3 : (role == 6 || role == 8 || role == 11) ? 2
        : (role == 5 || role == 7 || role == 9 || role == 10) ? 1 : 0;
}

float point_segment2(float px, float py, const Vec3f &a, const Vec3f &b)
{
    const float dx = b.x() - a.x(), dy = b.y() - a.y(), l = dx * dx + dy * dy;
    const float t  = l > 0.f ? std::clamp(((px - a.x()) * dx + (py - a.y()) * dy) / l, 0.f, 1.f) : 0.f;
    const float ex = a.x() + t * dx - px, ey = a.y() + t * dy - py;
    return ex * ex + ey * ey;
}

float side(const Vec3f &a, const Vec3f &b, const Vec3f &p) { return (b.x() - a.x()) * (p.y() - a.y()) - (b.y() - a.y()) * (p.x() - a.x()); }

// Squared distance between two segments seen from above.
float segment_distance2(const Segment &s, const Segment &t)
{
    if ((side(s.a, s.b, t.a) > 0.f) != (side(s.a, s.b, t.b) > 0.f) && (side(t.a, t.b, s.a) > 0.f) != (side(t.a, t.b, s.b) > 0.f))
        return 0.f;
    return std::min(std::min(point_segment2(t.a.x(), t.a.y(), s.a, s.b), point_segment2(t.b.x(), t.b.y(), s.a, s.b)),
                    std::min(point_segment2(s.a.x(), s.a.y(), t.a, t.b), point_segment2(s.b.x(), s.b.y(), t.a, t.b)));
}

// Depth labels 0..DEPTH_LABELS-1 for one layer's segments. Beads of one depth class on one plane overlap where
// they touch or cross; when both got the same depth rank, the winner flipped with every camera move (z-fight
// notches where support lines meet, combs between neighbouring top lines, user r325 / r329). Greedy colouring
// of the touch graph gives touching beads different labels, so PATH_VS orders them the same from every angle.
// `interrupt` (may be null) is polled so a Cancel lands inside one huge layer too, not only between layers.
// Layers run side by side: this touches nothing but its own `segs` and `labels` (both `count` long).
void label_layer(const Segment *segs, size_t count, uint8_t *labels, const std::atomic<bool> *interrupt)
{
    std::vector<std::pair<uint64_t, uint32_t>> cells;
    std::vector<std::pair<uint32_t, uint32_t>> edges;
    auto check = [interrupt]() {
        if (interrupt && interrupt->load(std::memory_order_relaxed))
            throw std::runtime_error("Slicing cancelled");
    };
    // Beyond the limits the beads take turns, touching or not.
    auto give_up = [&]() {
        for (size_t j = 0; j < count; ++j)
            labels[j] = uint8_t(j % DEPTH_LABELS);
    };
    constexpr float CELL = 2.f, STEP = 1.f;
    std::fill(labels, labels + count, uint8_t(0));
    for (uint32_t i = 0; i < count; ++i) {
        if ((i & 0xFF) == 0)
            check();
        const Segment &s = segs[i];
        const float    len = std::hypot(s.b.x() - s.a.x(), s.b.y() - s.a.y());
        const int      n = std::min(int(len / STEP) + 1, 100000);
        // Every point of the bead is within r of a sample, so beads that touch share a cell.
        const float    r = s.width * 0.5f + std::min(len, STEP) * 0.5f + 0.05f;
        const size_t   first = cells.size();
        for (int k = 0; k <= n; ++k) {
            const float t = float(k) / float(n), x = s.a.x() + t * (s.b.x() - s.a.x()), y = s.a.y() + t * (s.b.y() - s.a.y());
            const float x0 = std::floor((x - r) / CELL), x1 = std::floor((x + r) / CELL), y0 = std::floor((y - r) / CELL), y1 = std::floor((y + r) / CELL);
            // Also for a place that is no number, or past what the cell numbers hold.
            if (!((x1 - x0 + 1.f) * (y1 - y0 + 1.f) <= float(MAX_CELLS - cells.size())) || !(std::max(std::abs(x), std::abs(y)) < 1e9f))
                return give_up();
            for (int cx = int(x0); cx <= int(x1); ++cx)
                for (int cy = int(y0); cy <= int(y1); ++cy)
                    cells.emplace_back((uint64_t(uint32_t(cx)) << 32) | uint32_t(cy), i);
        }
        // Neighbouring samples repeat most cells: dropped here, they stay out of the big sort below.
        std::sort(cells.begin() + first, cells.end());
        cells.erase(std::unique(cells.begin() + first, cells.end()), cells.end());
    }
    std::sort(cells.begin(), cells.end());
    check();
    uint32_t pairs = 0;
    for (size_t g = 0, groups = 0; g < cells.size();) {
        if ((++groups & 0x3FF) == 0)
            check();
        size_t e = g;
        while (e < cells.size() && cells[e].first == cells[g].first)
            ++e;
        for (size_t p = g; p < e; ++p) {
            const Segment &s = segs[cells[p].second];
            const int      cls = depth_class(s.role);
            for (size_t q = p + 1; q < e; ++q) {
                if ((++pairs & 0xFFF) == 0) {
                    check();
                    if (pairs > MAX_PAIRS || edges.size() > 2 * MAX_CELLS)
                        return give_up();
                }
                const Segment &t = segs[cells[q].second];
                if (cls != depth_class(t.role) || std::abs(s.b.z() - t.b.z()) > 1e-3f)
                    continue;
                const float reach = (s.width + t.width) * 0.5f + 0.01f;
                // Boxes further apart than the reach: no need for the exact distance.
                if (std::min(s.a.x(), s.b.x()) - std::max(t.a.x(), t.b.x()) > reach || std::min(t.a.x(), t.b.x()) - std::max(s.a.x(), s.b.x()) > reach ||
                    std::min(s.a.y(), s.b.y()) - std::max(t.a.y(), t.b.y()) > reach || std::min(t.a.y(), t.b.y()) - std::max(s.a.y(), s.b.y()) > reach)
                    continue;
                if (segment_distance2(s, t) < reach * reach)
                    edges.emplace_back(cells[q].second, cells[p].second); // (later, earlier): cells sort by segment
            }
        }
        g = e;
    }
    check();
    std::sort(edges.begin(), edges.end());
    edges.erase(std::unique(edges.begin(), edges.end()), edges.end());
    for (size_t e = 0; e < edges.size();) {
        const uint32_t j = edges[e].first;
        unsigned       used = 0;
        for (; e < edges.size() && edges[e].first == j; ++e)
            used |= 1u << labels[edges[e].second];
        int label = 0;
        while (label < DEPTH_LABELS && (used >> label & 1u))
            ++label;
        labels[j] = uint8_t(label < DEPTH_LABELS ? label : j % DEPTH_LABELS);
    }
}

} // namespace

json write_preview(GCodeProcessorResult &result, const std::string &dir, const std::atomic<bool> *interrupt)
{
    boost::filesystem::create_directories(dir);
    FloatWriter extrusions(dir + "/extrusions.bin");
    FloatWriter travels(dir + "/travels.bin");
    FloatWriter markers(dir + "/markers.bin");
    FloatWriter travels_at(dir + "/travels_at.bin");
    FloatWriter markers_at(dir + "/markers_at.bin");

    size_t n_extrusions = 0, n_travels = 0, n_markers = 0;
    json   layers = json::array();
    unsigned int current_layer = UINT_MAX;
    float  layer_time = 0.f, layer_z = 0.f;
    std::map<int, float> role_times;
    float  travel_time = 0.f;
    Range  speed, fan, temperature, volumetric, width, height;

    // Extrusions wait here for their depth labels (label_layer): a batch of layers, labelled in parallel, written in order.
    constexpr size_t BATCH_LAYERS = 64, BATCH_SEGMENTS = 400000;
    std::vector<Segment> pending;
    std::vector<uint8_t> labels;
    std::vector<size_t>  layer_ends; // of the finished layers in `pending`
    auto flush = [&]() {
        labels.resize(pending.size());
        tbb::parallel_for(size_t(0), layer_ends.size(), [&](size_t l) {
            const size_t begin = l == 0 ? 0 : layer_ends[l - 1];
            label_layer(pending.data() + begin, layer_ends[l] - begin, labels.data() + begin, interrupt);
        });
        for (size_t i = 0; i < pending.size(); ++i) {
            const Segment &s = pending[i];
            extrusions.put(s.a);
            extrusions.put(s.b);
            // role + 32 * (label + 1); 0 above the role (older files) makes PATH_VS fall back to direction bins.
            extrusions.put(float(s.role + 32 * (labels[i] + 1)));
            for (float v : {s.width, s.height, s.speed, s.fan, s.temperature, s.rate, s.extruder, s.gcode})
                extrusions.put(v);
        }
        pending.clear();
        layer_ends.clear();
    };

    auto close_layer = [&]() {
        layer_ends.push_back(pending.size());
        if (layer_ends.size() >= BATCH_LAYERS || pending.size() >= BATCH_SEGMENTS)
            flush();
        if (!layers.empty()) {
            layers.back()["time"] = layer_time;
            layers.back()["z"]    = layer_z;
        }
    };

    // Each move goes once its follower is written: the list (a deque of blocks, patch 0013) gives its memory back while the
    // files grow, instead of holding hundreds of MB to the end.
    auto &moves = result.moves;
    for (size_t i = 1; moves.size() > 1; ++i, moves.pop_front()) {
        // The FloatWriters drop their .tmp files when this unwinds.
        if (interrupt && (i & 0x3FF) == 0 && interrupt->load(std::memory_order_relaxed))
            throw std::runtime_error("Slicing cancelled");
        const auto &m    = moves[1];
        const auto &prev = moves[0];
        if (m.layer_id != current_layer && m.type == EMoveType::Extrude) {
            close_layer();
            layers.push_back({{"z", m.position.z()}, {"extrusion", n_extrusions}, {"travel", n_travels}, {"marker", n_markers}, {"time", 0.}});
            current_layer = m.layer_id;
            layer_time    = 0.f;
            layer_z       = m.position.z();
        }
        const float t = m.time; // the Normal time, the only one a move keeps (patch 0018)
        layer_time += t;

        switch (m.type) {
        case EMoveType::Extrude: {
            const float rate = m.mm3_per_mm * m.feedrate;
            pending.push_back({prev.position, m.position, int(m.extrusion_role), m.width, m.height, m.feedrate, m.fan_speed,
                               m.temperature, rate, float(m.extruder_id), count_bits(m.gcode_id)});
            ++n_extrusions;
            role_times[int(m.extrusion_role)] += t;
            layer_z = std::max(layer_z, m.position.z());
            speed.add(m.feedrate);
            fan.add(m.fan_speed);
            temperature.add(m.temperature);
            volumetric.add(rate);
            width.add(m.width);
            height.add(m.height);
            break;
        }
        case EMoveType::Travel:
            travels.put(prev.position);
            travels.put(m.position);
            travels_at.put(count_bits(uint32_t(n_extrusions)));
            ++n_travels;
            travel_time += t;
            break;
        case EMoveType::Retract:
        case EMoveType::Unretract:
        case EMoveType::Seam:
        case EMoveType::Wipe: {
            const float kind = m.type == EMoveType::Retract ? 0.f : m.type == EMoveType::Unretract ? 1.f : m.type == EMoveType::Seam ? 2.f : 3.f;
            markers.put(m.position);
            markers.put(kind);
            markers_at.put(count_bits(uint32_t(n_extrusions)));
            ++n_markers;
            break;
        }
        default: break;
        }
    }
    close_layer();
    flush();
    extrusions.finish();
    travels.finish();
    markers.finish();
    travels_at.finish();
    markers_at.finish();

    json roles = json::array();
    for (const auto &[role, time] : role_times)
        roles.push_back({{"role", role}, {"time", time}, {"filament_m", 0.}, {"filament_g", 0.}});

    return {{"layers", layers},
            {"roles", roles},
            {"travel_time", travel_time},
            {"counts", {{"extrusions", n_extrusions}, {"travels", n_travels}, {"markers", n_markers}}},
            {"ranges",
             {{"speed", speed.to_json()},
              {"fan", fan.to_json()},
              {"temperature", temperature.to_json()},
              {"volumetric", volumetric.to_json()},
              {"width", width.to_json()},
              {"height", height.to_json()}}}};
}

} // namespace orca
