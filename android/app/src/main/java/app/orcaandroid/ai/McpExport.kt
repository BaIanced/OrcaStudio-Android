package app.orcaandroid.ai

/** Pure helpers of the export_gcode tool, kept apart so JVM tests can reach them. */
internal object McpExport {
    /** A plain file name ending in .gcode (added when missing); null when it could leave the folder or is empty. */
    fun safeGcodeName(raw: String): String? {
        val n = raw.trim()
        if (n.isEmpty() || n.length > 120) return null
        if (n.startsWith(".") || n.any { it == '/' || it == '\\' || it == ':' || it.isISOControl() }) return null
        val full = if (n.endsWith(".gcode", ignoreCase = true)) n else "$n.gcode"
        return full.takeIf { it.length > ".gcode".length }
    }

    /** The app's own name for the file, made a plain one: a project or object name can hold "/" or start with a dot. */
    fun defaultGcodeName(raw: String): String {
        val base = (if (raw.endsWith(".gcode", ignoreCase = true)) raw.dropLast(".gcode".length) else raw)
            .map { if (it == '/' || it == '\\' || it == ':' || it.isISOControl()) '_' else it }.joinToString("")
            .trimStart('.', ' ').trim()
        // Cut in the middle: the end tells the plates apart.
        val short = if (base.length <= 110) base else base.take(90) + "_" + base.takeLast(19)
        return short.ifEmpty { "plate" } + ".gcode"
    }
}
