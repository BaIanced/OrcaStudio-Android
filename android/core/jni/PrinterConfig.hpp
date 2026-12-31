#pragma once

// What a Bambu printer model can do, from resources/printers/<model id>.json. No libslic3r here: see tests/printer_config_test.cpp.

#include <fstream>
#include <string>

#include <nlohmann/json.hpp>

namespace printerconfig {

/// A yes/no entry of the model's file, read as the desktop does (DevConfigUtil.h, get_value_from_config); false when the file or the entry is missing.
inline bool flag(const std::string &resources_dir, const std::string &model_id, const std::string &key)
{
    std::ifstream file(resources_dir + "/printers/" + model_id + ".json");
    if (model_id.empty() || !file)
        return false;
    try {
        const nlohmann::json config = nlohmann::json::parse(file);
        return config.at("00.00.00.00").at(key).get<bool>();
    } catch (const nlohmann::json::exception &) {
        return false;
    }
}

} // namespace printerconfig
