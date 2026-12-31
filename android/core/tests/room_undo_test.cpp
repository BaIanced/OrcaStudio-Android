// Standalone checks of RoomUndo.hpp, the focus room's history rules (no libslic3r):
// g++ -std=c++17 -I../jni room_undo_test.cpp && ./a.out
// The engine itself needs libslic3r, so this test drives the same functions OrcaEngine calls on stand-in snapshots
// (an int per step: the model it holds) with copies of OrcaEngine's push_undo / undo / redo around them.
#include "RoomUndo.hpp"

#include <cassert>
#include <cstdio>
#include <deque>
#include <utility>

using roomundo::Room;

struct Engine
{
    int             model = 0; // the scene; each op adds 1
    std::deque<int> undo, redo;
    std::size_t     limit = 200, calib = 0;
    Room            room;

    void push()
    {
        undo.push_back(model);
        roomundo::trim(room, undo, limit, calib);
        redo.clear();
        if (room.open)
            room.changed = true;
    }
    void op()
    {
        push();
        ++model;
    }
    bool can_undo() const { return roomundo::can_undo(room, undo); }
    bool do_undo()
    {
        if (!can_undo())
            return false;
        if (room.open)
            room.changed = true;
        redo.push_back(model);
        model = undo.back();
        undo.pop_back();
        return true;
    }
    bool do_redo()
    {
        if (redo.empty())
            return false;
        if (room.open)
            room.changed = true;
        undo.push_back(model);
        model = redo.back();
        redo.pop_back();
        return true;
    }
};

int main()
{
    // Rule 2: three ops in the room are one plate step; Undo restores the entry, Redo the visit.
    {
        Engine e;
        e.op();
        e.op(); // model 2, two steps before the room
        roomundo::begin(e.room, e.undo);
        const int entry = e.model;
        e.op();
        e.op();
        e.op();
        // Rule 1: inside, Undo works three times and stops at the floor.
        assert(e.do_undo() && e.do_undo() && e.do_undo());
        assert(!e.can_undo() && !e.do_undo() && e.model == entry);
        assert(e.do_redo() && e.do_redo() && e.do_redo());
        assert(e.model == entry + 3);
        roomundo::end(e.room, e.undo, e.redo, e.calib);
        assert(!e.room.open && e.undo.size() == 3 && e.redo.empty());
        assert(e.do_undo() && e.model == entry);
        assert(e.do_redo() && e.model == entry + 3);
        assert(e.do_undo() && e.do_undo() && e.model == 1); // then the step before the room
    }
    // Done with no change: the history is as it was, Redo from before the room included.
    {
        Engine e;
        e.op();
        e.op();
        e.do_undo();
        const std::size_t u = e.undo.size(), r = e.redo.size();
        const bool cu = e.can_undo();
        roomundo::begin(e.room, e.undo);
        roomundo::end(e.room, e.undo, e.redo, e.calib);
        assert(e.undo.size() == u && e.redo.size() == r && e.can_undo() == cu);
    }
    // A visit whose steps were all undone again leaves no step and no Redo into the room.
    {
        Engine e;
        e.op();
        roomundo::begin(e.room, e.undo);
        e.op();
        e.op();
        e.do_undo();
        e.do_undo();
        roomundo::end(e.room, e.undo, e.redo, e.calib);
        assert(e.undo.size() == 1 && e.redo.empty() && e.model == 1);
    }
    // roomBegin while open does nothing; roomFloor stops Undo at the current depth and drops Redo.
    {
        Engine e;
        roomundo::begin(e.room, e.undo);
        e.op();
        roomundo::begin(e.room, e.undo);
        assert(e.room.floor == 0);
        e.op();
        e.do_undo();
        roomundo::set_tool_floor(e.room, e.undo, e.redo);
        assert(e.room.tool_floor == 1 && e.redo.empty() && !e.can_undo());
        e.op();
        assert(e.do_undo() && !e.can_undo());
        roomundo::end(e.room, e.undo, e.redo, e.calib);
        assert(e.undo.size() == 1 && e.do_undo() && e.model == 0);
    }
    // roomFloor and roomEnd outside the room change nothing.
    {
        Engine e;
        e.op();
        e.do_undo();
        roomundo::set_tool_floor(e.room, e.undo, e.redo);
        roomundo::end(e.room, e.undo, e.redo, e.calib);
        assert(e.redo.size() == 1 && !e.room.open);
    }
    // trim_undo while open, floor > 0: the front goes and both floors follow.
    {
        Engine e;
        e.limit = 4;
        e.op();
        e.op(); // undo [0 1]
        roomundo::begin(e.room, e.undo); // floor 2
        e.op();
        e.op();
        e.op(); // [1 2 3 4] after one trim
        assert(e.undo.size() == 4 && e.room.floor == 1 && e.room.tool_floor == 1 && e.undo[e.room.floor] == 2);
        e.op(); // [2 3 4 5]
        assert(e.room.floor == 0 && e.undo[0] == 2);
        // floor == 0: the oldest step made in the room goes, the entry snapshot stays.
        e.op(); // [2 3 4 5 6] -> [2 4 5 6]
        assert(e.undo.size() == 4 && e.room.floor == 0 && e.undo[0] == 2 && e.undo[1] == 4);
        roomundo::end(e.room, e.undo, e.redo, e.calib);
        assert(e.undo.size() == 1 && e.do_undo() && e.model == 2);
    }
    // trim with floor == 0 lowers a tool floor above floor + 1, keeps one at floor + 1.
    {
        Engine e;
        e.limit = 3;
        roomundo::begin(e.room, e.undo);
        e.op();
        e.op();
        e.op(); // [0 1 2]
        roomundo::set_tool_floor(e.room, e.undo, e.redo); // 3
        e.op(); // [0 1 2 3] -> [0 2 3]
        assert(e.room.tool_floor == 2 && e.undo[1] == 2);
        assert(e.do_undo() && !e.can_undo() && e.model == 3);
        e.limit = 1;
        e.op();
        roomundo::trim(e.room, e.undo, e.limit, e.calib);
        assert(e.undo.size() == 1 && e.undo[0] == 0);
    }
    // The calibration depth: dropped with the front, and no deeper than the history after roomEnd.
    {
        Engine e;
        e.op();
        e.op();
        e.calib = 2;
        roomundo::begin(e.room, e.undo);
        e.op();
        e.calib = 3; // a calibration started in the room
        e.op();
        roomundo::end(e.room, e.undo, e.redo, e.calib);
        assert(e.undo.size() == 3 && e.calib == 3);
        Engine f;
        f.limit = 2;
        f.op();
        f.calib = 1;
        roomundo::begin(f.room, f.undo);
        f.op();
        f.op(); // [0 1 2] -> [1 2]: front gone, floor 0
        assert(f.calib == 0 && f.room.floor == 0);
    }
    // roomEnd with discard (a visit that only wrapped a mesh): the model is the entry snapshot, no step stays, Redo as before.
    {
        Engine e;
        e.op();
        e.op();
        e.do_undo(); // undo [0], redo [1]
        const int entry = e.model;
        const std::size_t u = e.undo.size(), r = e.redo.size();
        const bool cu = e.can_undo();
        std::deque<int> entry_redo = e.redo; // OrcaEngine::room_begin keeps this
        roomundo::begin(e.room, e.undo);
        e.op(); // the wrap: a step of its own, snapshot = the untagged model
        e.room.tool_floor = e.undo.size(); // roomFloor
        e.redo.clear();
        e.op(); // the first render's step, snapshot = the tagged model
        assert(e.undo.size() == u + 2 && e.undo[u] == entry);
        // OrcaEngine::room_end(discard): restore undo[floor], then erase from the floor.
        const int snap = e.undo[e.room.floor];
        assert(roomundo::discard(e.room, e.undo, e.redo, entry_redo, e.calib));
        e.model = snap;
        assert(!e.room.open && e.model == entry && e.undo.size() == u && e.redo.size() == r && e.can_undo() == cu);
        assert(e.do_redo() && e.model == entry + 1); // the Redo from before the visit still works
    }
    // Discard with nothing pushed: nothing to restore, calibration depth clamped, redo as before; outside the room: no-op.
    {
        Engine e;
        e.op();
        e.calib = 1;
        std::deque<int> entry_redo;
        roomundo::begin(e.room, e.undo);
        assert(!roomundo::discard(e.room, e.undo, e.redo, entry_redo, e.calib) && !e.room.open && e.undo.size() == 1);
        assert(!roomundo::discard(e.room, e.undo, e.redo, entry_redo, e.calib));
    }
    // A wrap followed by a real change is ONE plate step back to the untagged model at entry (no discard).
    {
        Engine e;
        e.op(); // model 1 = the untagged mesh at entry
        roomundo::begin(e.room, e.undo);
        const int entry = e.model;
        e.op(); // wrap (undo step: snapshot = untagged)
        e.room.tool_floor = e.undo.size(); // roomFloor
        e.op(); // first render
        e.op(); // a real change
        roomundo::end(e.room, e.undo, e.redo, e.calib);
        assert(e.undo.size() == 2 && e.undo[1] == entry);
        assert(e.do_undo() && e.model == entry && e.do_redo() && e.model == entry + 3);
    }
    // rollback_on_error copies the Room back as it was.
    {
        Engine e;
        roomundo::begin(e.room, e.undo);
        const Room saved = e.room;
        e.op();
        e.room = saved;
        assert(e.room.open && e.room.floor == 0 && e.room.tool_floor == 0 && !e.room.changed);
    }
    // A project opened over a calibration test (load_project / a fresh load_models): Undo must not bring the test's
    // objects back, because the test's settings are gone. The history starts over.
    {
        Engine e;
        e.op(); // model 1: the user's plate
        e.op(); // calib_start's snapshot; model 2 = the test objects
        e.calib = e.undo.size();
        bool test = true;
        e.op(); // a move on the test plate
        e.op(); // load_project: snapshot = the test, model 4 = the project; clear_calibration
        test = false;
        roomundo::forget_history(e.room, e.undo, e.redo, e.calib);
        assert(!test && e.undo.empty() && e.redo.empty() && e.calib == 0);
        assert(!e.can_undo() && !e.do_undo() && e.model == 4);
        e.op(); // later edits on the project undo as usual
        assert(e.do_undo() && e.model == 4 && !e.can_undo());
    }
    // Opening a project from inside the focus room: the floors follow the empty history.
    {
        Engine e;
        e.op();
        roomundo::begin(e.room, e.undo);
        e.op();
        roomundo::forget_history(e.room, e.undo, e.redo, e.calib);
        assert(e.room.open && e.room.floor == 0 && e.room.tool_floor == 0 && e.room.changed && !e.can_undo());
        e.op();
        roomundo::end(e.room, e.undo, e.redo, e.calib);
        assert(e.undo.size() == 1 && e.redo.empty());
    }
    // Undo below the calibration's snapshot ends the test, and drops Redo so the test objects don't come back
    // without their settings; Undo inside the test keeps it.
    {
        Engine e;
        e.op(); // model 1
        e.op(); // calib_start: model 2 = test
        e.calib = e.undo.size(); // 2
        e.op(); // model 3, a move on the test
        assert(e.do_undo() && !roomundo::undo_leaves_test(e.undo, e.redo, e.calib, true));
        assert(e.model == 2 && e.calib == 2 && e.redo.size() == 1);
        assert(e.do_undo() && roomundo::undo_leaves_test(e.undo, e.redo, e.calib, true));
        assert(e.model == 1 && e.calib == 0 && e.redo.empty() && !e.do_redo());
        // No active test: nothing to leave, Redo stays.
        Engine f;
        f.op();
        f.do_undo();
        f.calib = 5;
        assert(!roomundo::undo_leaves_test(f.undo, f.redo, f.calib, false) && f.redo.size() == 1);
    }
    // The history's memory: a step is the mesh the scene had (an address and its size) and its own copy of the paint.
    {
        using Mesh = std::pair<const void *, std::size_t>;
        struct Step { Mesh mesh; std::size_t paint = 0; };
        const auto count = [](const Step &s, roomundo::MemoryCount &m) { m.shared(s.mesh.first, s.mesh.second); m.own(s.paint); };
        const char at[16] = {}; // only its addresses
        const auto run = [&](Room &room, std::deque<Step> &undo, const Step &scene, std::size_t limit, std::size_t calib = 0) {
            roomundo::trim_memory(room, undo, limit, calib, [&](roomundo::MemoryCount &m) { count(scene, m); }, count);
            return calib;
        };
        // Every step a new mesh of 10: three fit into 30 next to the scene's own, the oldest went.
        Room              shut;
        std::deque<Step>  undo;
        for (int i = 0; i < 8; ++i)
            undo.push_back({{&at[i], 10}});
        assert(run(shut, undo, {{&at[8], 10}}, 30, 6) == 1 && undo.size() == 3 && undo.front().mesh.first == &at[5]);
        // Exactly the limit fits, the scene's own mesh is free, and a second run drops nothing more.
        undo.push_back({{&at[8], 10}});
        run(shut, undo, {{&at[8], 10}}, 30);
        assert(undo.size() == 4);
        // 200 moves of one part share its mesh: it counts once, or not at all while the scene has it.
        undo.assign(200, {{&at[0], 25}});
        run(shut, undo, {{&at[1], 25}}, 30);
        assert(undo.size() == 200);
        run(shut, undo, {{&at[0], 25}}, 10);
        assert(undo.size() == 200);
        // Paint is copied with each step.
        undo.assign(20, {{&at[0], 25}, 4});
        run(shut, undo, {{&at[0], 25}, 4}, 30);
        assert(undo.size() == 7);
        // The newest step stays, however large; alone it is never dropped.
        undo.clear();
        undo.push_back({{&at[0], 1}});
        undo.push_back({{&at[1], 1000}});
        run(shut, undo, {{&at[2], 1}}, 30);
        assert(undo.size() == 1 && undo.front().mesh.first == &at[1]);
        run(shut, undo, {{&at[2], 1}}, 30);
        assert(undo.size() == 1);
        // An open room keeps its entry snapshot: first the steps before the room go, then the oldest made in it.
        const auto fill = [&](Room &r, std::size_t floor) {
            undo.clear();
            for (int i = 0; i < 8; ++i)
                undo.push_back({{&at[i], 10}});
            r.open = true;
            r.floor = r.tool_floor = floor;
        };
        Room room;
        fill(room, 2);
        run(room, undo, {{&at[8], 10}}, 40); // entry (2) + 7, 6, 5
        assert(undo.size() == 4 && room.floor == 0 && room.tool_floor == 0);
        assert(undo[0].mesh.first == &at[2] && undo[1].mesh.first == &at[5] && undo[3].mesh.first == &at[7]);
        fill(room, 4);
        run(room, undo, {{&at[8], 10}}, 60); // 4 + 7, 6, 5 and 3, 2 from before the room
        assert(undo.size() == 6 && room.floor == 2 && undo[room.floor].mesh.first == &at[4]);
        fill(room, 7); // nothing done in the room yet: the entry snapshot is the newest
        run(room, undo, {{&at[8], 10}}, 5);
        assert(undo.size() == 1 && room.floor == 0 && undo[0].mesh.first == &at[7]);
        // A sixteenth of the device's memory, within bounds.
        const std::uint64_t gb = 1024ull * 1024 * 1024;
        assert(roomundo::memory_limit(0) == 64 * 1024 * 1024 && roomundo::memory_limit(4 * gb) == gb / 4 && roomundo::memory_limit(16 * gb) == gb / 2);
    }
    std::printf("room_undo_test: all passed\n");
    return 0;
}
