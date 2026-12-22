package app.orcaandroid.scad

import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The editor's design as it is kept in files/openscad: what another design about to replace it would lose.
 * [saved] is the [draftKey] of the content that also exists elsewhere (the template, file or object it was
 * loaded from, or the file it was saved to).
 */
data class ScadDraft(
    val name: String,
    /** The opened file include / use resolve against; empty: the draft itself. */
    val file: String,
    val source: String,
    /** Customizer values, as [ScadParam.encode] writes them. */
    val values: String,
    val onPlate: String? = null,
    val saved: Int? = null,
    val shapes: JSONObject? = null,
) {
    fun encode(): String = JSONObject().put("name", name).put("file", file).put("source", source).put("values", values)
        .put("onPlate", onPlate ?: "").also { j -> saved?.let { j.put("saved", it) }; shapes?.let { j.put("shapes", it) } }.toString()

    /**
     * True when replacing this design by [source] / [values] would lose work: it differs, it is not an untouched
     * template or an empty shape design, and neither [saved] nor [elsewhere] (objects on the plates) has it.
     */
    fun lostBy(source: String, values: String, elsewhere: (Int) -> Boolean = { false }): Boolean {
        val key = draftKey(this.source, this.values)
        if (this.source.isBlank() || key == draftKey(source, values) || key == saved) return false
        if (shapes != null && shapes.optJSONArray("shapes")?.length() == 0) return false
        val noValues = ScadParam.encode(emptyMap())
        if (this.values == noValues && (ScadExamples.ALL + ScadExamples.BLANK).any { it.source == this.source }) return false
        return !elsewhere(key)
    }

    companion object {
        fun decode(text: String?): ScadDraft? = text?.let {
            runCatching {
                val j = JSONObject(it)
                ScadDraft(j.getString("name"), j.optString("file"), j.getString("source"), j.optString("values"),
                    j.optString("onPlate").ifEmpty { null }, if (j.has("saved")) j.getInt("saved") else null,
                    j.optJSONObject("shapes"))
            }.getOrNull()
        }
    }
}

fun draftKey(source: String, values: String): Int = (source + "\u0000" + values).hashCode()

/** Writes to a temporary file and renames it over [file], so a kill mid-write can't truncate it. Throws on failure. */
fun writeAtomic(file: File, text: String) {
    val tmp = File(file.path + ".tmp")
    tmp.writeText(text)
    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}
