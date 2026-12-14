// Android implementation of orca.host.tools (upstream: host/PluginHostTools.cpp). Upstream reaches the
// app's MCP tool catalog through wxWidgets (NativeCommands, the UI thread); none of that exists here.
// What is kept is the thread bookkeeping PythonRunScope, PluginOperations and the thread shim use
// (ToolBridge, tool_caller_thread), and the orca.host.tools module, whose calls fail with a clear
// ToolError so plugins can feature-check it.
#include "host/PluginHostTools.hpp"

#include "host/PluginHostBindings.hpp"

#include <slic3r/plugin/PluginJsonPy.hpp>
#include <slic3r/plugin/PythonRunScope.hpp>

#include <nlohmann/json.hpp>
#include <pybind11/eval.h>
#include <pybind11/gil.h>
#include <pybind11/pybind11.h>
#include <pybind11/pytypes.h>

#include <memory>
#include <mutex>
#include <string>
#include <utility>

namespace Slic3r {

namespace py = pybind11;
using nlohmann::json;

namespace {

thread_local ToolBridge* tl_bridge      = nullptr;
thread_local bool        tl_tool_caller = false;

std::mutex       g_caller_mutex;
PluginToolCaller g_plugin_caller;

constexpr const char* kToolErrorSource = R"PY(
class ToolError(Exception):
    """A tool call that ended in an error result. str() is its message; details holds the result's data."""
    def __init__(self, message, details=None):
        super().__init__(message)
        self.details = details
)PY";

[[noreturn]] void raise_tool_error(py::module_& tools, const std::string& message, const json& details)
{
    py::object error = tools.attr("ToolError")(message, json_to_py(details));
    PyErr_SetObject(reinterpret_cast<PyObject*>(Py_TYPE(error.ptr())), error.ptr());
    throw py::error_already_set();
}

// A script's run (or a bridge bound to the thread) can still carry calls; a plugin has no tool access.
json call_tool(py::module_& tools, const std::string& name, const py::object& args)
{
    const json arguments = args.is_none() ? json::object() : py_to_json(args);
    if (!arguments.is_object())
        throw py::type_error("orca.host.tools.call takes its arguments as a dict");
    ToolBridge*             bridge  = current_tool_bridge();
    const PythonRunBinding& binding = current_python_run();
    try {
        if (binding.run && (binding.run->has_tools() || binding.run->tools_closed())) {
            std::shared_ptr<PythonRunScope> run = binding.run;
            py::gil_scoped_release          release;
            return run->call_tool(name, arguments);
        }
        if (bridge != nullptr) {
            py::gil_scoped_release release;
            return bridge->call(name, arguments);
        }
    } catch (const ToolCallError& e) {
        raise_tool_error(tools, e.what(), e.details);
    }
    raise_tool_error(tools, "orca.host.tools is not available on Android", {{"code", "tools_not_available"}});
}

} // namespace

ToolBridge* current_tool_bridge() { return tl_bridge; }

bool tool_caller_thread() { return tl_tool_caller; }

ScopedToolCallerThread::ScopedToolCallerThread() : m_previous(tl_tool_caller) { tl_tool_caller = true; }

ScopedToolCallerThread::~ScopedToolCallerThread() { tl_tool_caller = m_previous; }

ScopedToolBridge::ScopedToolBridge(ToolBridge& bridge) : m_previous(tl_bridge) { tl_bridge = &bridge; }

ScopedToolBridge::~ScopedToolBridge() { tl_bridge = m_previous; }

void set_plugin_tool_caller(PluginToolCaller caller)
{
    std::lock_guard<std::mutex> lock(g_caller_mutex);
    g_plugin_caller = std::move(caller);
}

namespace host_bindings {

void register_tools(py::module_& host)
{
    py::module_ tools = host.def_submodule("tools", "orca.host.tools (Android: the app's tool catalog is not available to plugins)");
    py::exec(kToolErrorSource, tools.attr("__dict__"));

    tools.def(
        "call", [tools](const std::string& name, const py::object& args) mutable { return json_to_py(call_tool(tools, name, args)); },
        py::arg("name"), py::arg("args") = py::none(), "Calls a tool; raises ToolError on Android unless a script run provides tools.");
    tools.def(
        "run_replay",
        [tools](const py::object& replay, const py::object& vars) mutable {
            py::dict args;
            args["replay"] = replay;
            if (!vars.is_none())
                args["vars"] = vars;
            return json_to_py(call_tool(tools, "replay_run", args));
        },
        py::arg("replay"), py::arg("vars") = py::none(), "Runs a replay; raises ToolError on Android.");
    tools.def("list", [] { return json_to_py(json::array()); }, "No commands are listed on Android.");
    tools.def(
        "describe",
        [tools](const std::string& name) mutable -> py::object {
            raise_tool_error(tools, "Unknown command: " + name, {{"code", "unknown_command"}, {"did_you_mean", json::array()}});
        },
        py::arg("name"), "Raises ToolError: there is no command catalog on Android.");
}

} // namespace host_bindings

} // namespace Slic3r
