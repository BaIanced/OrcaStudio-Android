// The focus room's plate history rules (docs/design/FOCUS-ROOM.md section 7), on any deque of snapshots, so the
// rules are checked without libslic3r (tests/room_undo_test.cpp). OrcaEngine holds the state and the deques.
#pragma once

#include <algorithm>
#include <cstddef>
#include <cstdint>
#include <deque>
#include <unordered_set>

namespace roomundo {

// m_room_open, m_room_floor, m_room_tool_floor (and whether the history changed during the visit).
struct Room
{
    bool        open       = false;
    std::size_t floor      = 0;     // undo[floor] is the snapshot the room's first op pushed: the model at entry
    std::size_t tool_floor = 0;     // Undo stops here while the room is open
    bool        changed    = false; // a push, undo or redo happened during the visit
};

// roomBegin: opens the room at the current depth; nothing if already open.
template<class T> void begin(Room &r, const std::deque<T> &undo)
{
    if (r.open)
        return;
    r.open       = true;
    r.floor      = undo.size();
    r.tool_floor = undo.size();
    r.changed    = false;
}

// roomFloor: Undo now stops at the current depth (a conversion, or the plate stack became the active one).
template<class T> void set_tool_floor(Room &r, const std::deque<T> &undo, std::deque<T> &redo)
{
    if (!r.open)
        return;
    r.tool_floor = undo.size();
    redo.clear();
}

// roomEnd: keeps the entry snapshot and drops the steps made in the room, so the visit is one plate step.
template<class T> void end(Room &r, std::deque<T> &undo, std::deque<T> &redo, std::size_t &calib_depth)
{
    if (!r.open)
        return;
    if (undo.size() > r.floor + 1)
        undo.erase(undo.begin() + std::ptrdiff_t(r.floor + 1), undo.end());
    if (r.changed)
        redo.clear();
    r.open      = false;
    r.changed   = false;
    calib_depth = std::min(calib_depth, undo.size());
}

// roomEnd with discard: the visit leaves nothing behind. Returns true when the model must go back to undo[floor] (the
// snapshot of the model at entry; the caller restores it BEFORE calling this, from undo[floor]). Every step made in
// the room is erased and Redo is what it was at entry (`entry_redo`, saved by the caller at begin).
template<class T> bool discard(Room &r, std::deque<T> &undo, std::deque<T> &redo, const std::deque<T> &entry_redo,
                               std::size_t &calib_depth)
{
    if (!r.open)
        return false;
    const bool restore = undo.size() > r.floor;
    if (restore)
        undo.erase(undo.begin() + std::ptrdiff_t(r.floor), undo.end());
    redo        = entry_redo;
    r.open      = false;
    r.changed   = false;
    calib_depth = std::min(calib_depth, undo.size());
    return restore;
}

// Scene JSON's can_undo.
template<class T> bool can_undo(const Room &r, const std::deque<T> &undo)
{
    return r.open ? undo.size() > r.tool_floor : !undo.empty();
}

// Drops the oldest step. While the room is open the entry snapshot stays: the front goes while there are steps before
// the room; then the oldest step made in the room goes. Needs two steps with an open room, else one.
template<class T> void drop_oldest(Room &r, std::deque<T> &undo, std::size_t &calib_depth)
{
    if (!r.open || r.floor > 0) {
        undo.pop_front();
        if (r.open) {
            --r.floor;
            --r.tool_floor;
        }
        if (calib_depth > 0)
            --calib_depth;
    } else {
        undo.erase(undo.begin() + std::ptrdiff_t(r.floor + 1));
        if (r.tool_floor > r.floor + 1)
            --r.tool_floor;
        if (calib_depth > r.floor + 1)
            --calib_depth;
    }
}

// trim_undo: drops the oldest steps beyond `limit`.
template<class T> void trim(Room &r, std::deque<T> &undo, std::size_t limit, std::size_t &calib_depth)
{
    while (undo.size() > limit)
        drop_oldest(r, undo, calib_depth);
}

// The bytes a history holds. Snapshots share their meshes, so a mesh is one block with an address and counts once; what
// every snapshot has a copy of (paint) has none and counts each time.
class MemoryCount
{
public:
    void shared(const void *block, std::size_t bytes)
    {
        if (block != nullptr && m_seen.insert(block).second)
            m_bytes += bytes;
    }
    void        own(std::size_t bytes) { m_bytes += bytes; }
    std::size_t bytes() const { return m_bytes; }

private:
    std::unordered_set<const void *> m_seen;
    std::size_t                      m_bytes = 0;
};

// trim_undo: drops the oldest steps until the history adds no more than `limit` bytes to the scene. The newest step
// always stays, whatever its size, and so does the entry snapshot of an open room. `count(step, MemoryCount &)` adds a
// step's blocks, `count_scene(MemoryCount &)` those of the scene, which are there with or without a history.
template<class T, class CountScene, class Count>
void trim_memory(Room &r, std::deque<T> &undo, std::size_t limit, std::size_t &calib_depth, CountScene &&count_scene, Count &&count)
{
    if (undo.size() < 2)
        return;
    MemoryCount held;
    count_scene(held);
    const std::size_t scene = held.bytes();
    const bool        entry = r.open && r.floor < undo.size();
    if (entry)
        count(undo[r.floor], held);
    // From the newest back: what a mesh costs belongs to the newest step that has it, the last one to go.
    for (std::size_t i = undo.size(); i-- > 0;) {
        if (entry && i == r.floor)
            continue;
        count(undo[i], held);
        if (i + 1 == undo.size() || held.bytes() - scene <= limit)
            continue;
        for (std::size_t drop = i + 1 - (entry && r.floor < i ? 1 : 0); drop > 0; --drop)
            drop_oldest(r, undo, calib_depth);
        return;
    }
}

// The bytes the history may hold on a device with this much memory: a sixteenth, 64 to 512 MB.
inline std::size_t memory_limit(std::uint64_t device_bytes)
{
    const std::uint64_t mb = 1024 * 1024;
    return std::size_t(std::min(std::max(device_bytes / 16, 64 * mb), 512 * mb));
}

// Undo went below the calibration's own snapshot (`undo` is the history after the pop): the test ends. Redo is dropped
// too, or it would bring the test's objects back without the test's settings. True when the caller must end the test.
template<class T> bool undo_leaves_test(const std::deque<T> &undo, std::deque<T> &redo, std::size_t &calib_depth,
                                        bool calib_active)
{
    if (!calib_active || undo.size() >= calib_depth)
        return false;
    redo.clear();
    calib_depth = 0;
    return true;
}

// A project (or a fresh load) replaced a calibration test, whose settings are gone: no Undo or Redo may cross back
// into the test, so the history starts over (the desktop opens a project as a new one, with no undo across it).
template<class T> void forget_history(Room &r, std::deque<T> &undo, std::deque<T> &redo, std::size_t &calib_depth)
{
    undo.clear();
    redo.clear();
    calib_depth = 0;
    if (r.open) {
        r.floor      = 0;
        r.tool_floor = 0;
        r.changed    = true;
    }
}

} // namespace roomundo
