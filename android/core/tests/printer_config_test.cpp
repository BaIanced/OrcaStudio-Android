// Standalone: g++ -std=c++17 -I../jni -I../../../src-orca/deps_src printer_config_test.cpp && ./a.out
#undef NDEBUG
#include "PrinterConfig.hpp"

#include <cassert>
#include <cstdio>
#include <filesystem>

namespace fs = std::filesystem;

int main()
{
    const fs::path dir = fs::temp_directory_path() / "printer_config_test_files";
    fs::create_directories(dir / "printers");
    auto write = [&](const char *name, const char *text) { std::ofstream(dir / "printers" / name) << text; };
    // The shape of O1D.json (H2D), cut down.
    write("O1D.json", R"({"00.00.00.00": {"printer_type": "O1D", "support_wrapping_detection": true, "print": {"support_x": true}}, "01.02.00.00": {}})");
    write("N1.json", R"({"00.00.00.00": {"printer_type": "N1"}})");
    write("BAD.json", "{\"00.00.00.00\": ");
    write("ODD.json", R"({"00.00.00.00": {"support_wrapping_detection": "yes"}})");

    auto wraps = [&](const char *model) { return printerconfig::flag(dir.string(), model, "support_wrapping_detection"); };
    assert(wraps("O1D"));
    assert(!wraps("N1"));
    assert(!wraps("BAD"));
    assert(!wraps("ODD"));
    assert(!wraps("NONE"));
    assert(!wraps(""));

    fs::remove_all(dir);
    std::puts("printer_config_test ok");
}
