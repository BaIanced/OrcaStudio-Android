package app.orcaandroid.ui.settings

/*
 * The text of the code editor and back. libslic3r serializes the two string option types differently
 * (src-orca src/libslic3r/Config.cpp): a "string" is backslash-escaped, a "strings" entry is quoted when needed
 * and reads literally (split at ';') when it is not.
 */

/** unescape_strings_cstyle: the entries of a "strings" value, null when it is malformed. */
internal fun parseStrings(value: String): List<String>? {
    val out = mutableListOf<String>()
    if (value.isEmpty()) return out
    var i = 0
    while (true) {
        while (i < value.length && (value[i] == ' ' || value[i] == '\t')) i++
        if (i == value.length) return out
        val word = StringBuilder()
        if (value[i] == '"') {
            i++
            while (i < value.length && value[i] != '"') {
                var c = value[i++]
                if (c == '\\') {
                    if (i == value.length) return null
                    c = when (val e = value[i++]) { 'n' -> '\n'; 'r' -> '\r'; else -> e }
                }
                word.append(c)
            }
            if (i == value.length) return null
            i++
        } else {
            while (i < value.length && value[i] != ';') word.append(value[i++])
        }
        out += word.toString()
        while (i < value.length && (value[i] == ' ' || value[i] == '\t')) i++
        if (i == value.length) return out
        if (value[i++] != ';') return null
        if (i == value.length) return out.apply { add("") }
    }
}

/** escape_string_cstyle. A tab stays a tab: libslic3r reads "\t" as the letter t. */
private fun escapeString(s: String): String = s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r").replace("\"", "\\\"")

/** escape_strings_cstyle for a single entry. */
private fun quoteEntry(s: String): String =
    if (s.isEmpty() || s.any { it in " \t;\\\"\r\n" }) "\"" + escapeString(s) + "\"" else s

/** escape_strings_cstyle: the "strings" value with these [entries]. */
internal fun stringsValue(entries: List<String>): String = entries.joinToString(";") { quoteEntry(it) }

/** The single entry of a "strings" value; null when it holds several (or is malformed), which are edited raw. */
private fun singleEntry(value: String): String? = parseStrings(value)?.takeIf { it.size <= 1 }?.let { it.firstOrNull().orEmpty() }

/** What the code editor shows for [value] of an option of type [type]. */
internal fun codeText(type: String, value: String): String =
    if (type == "strings") singleEntry(value) ?: value else unescape(value)

/** The value for the edited [text]; [original] is the value the editor opened with. */
internal fun codeValue(type: String, original: String, text: String): String = when {
    type != "strings" -> escapeString(text)
    singleEntry(original) != null -> quoteEntry(text)
    else -> text
}
