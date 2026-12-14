// Android stand-in for src/slic3r/GUI/format.hpp: only the std::string overloads of Slic3r::GUI::format
// that the GUI-free plugin sources use; the wxString helpers are left out.
#ifndef slic3r_GUI_format_hpp_
#define slic3r_GUI_format_hpp_

#include <libslic3r/format.hpp>

#include <string>
#include <utility>

namespace Slic3r {
namespace GUI {

template<typename... TArgs>
inline std::string format(const char* fmt, TArgs&&... args)
{
    return Slic3r::format(fmt, std::forward<TArgs>(args)...);
}
template<typename... TArgs>
inline std::string format(const std::string& fmt, TArgs&&... args)
{
    return Slic3r::format(fmt, std::forward<TArgs>(args)...);
}

} // namespace GUI
} // namespace Slic3r

#endif /* slic3r_GUI_format_hpp_ */
