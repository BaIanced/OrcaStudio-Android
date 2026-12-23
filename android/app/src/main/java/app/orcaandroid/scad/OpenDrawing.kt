package app.orcaandroid.scad

import org.json.JSONArray
import org.json.JSONObject

/** Which drawing of a sketch shape is edited: its outline (or profile), the loft's top outline or the sweep path. */
enum class SketchPart { SKETCH, TOP, PATH }

/**
 * The drawing open in the sketch editor, as it is kept in files/openscad/drawing.json: Android may end the app while it is
 * in the background, and nothing of the drawing is in the design before Done. [added]: the shape was only just added,
 * Cancel takes it away again. [draft]: the corners of the lines being drawn.
 */
data class OpenDrawing(val id: Int, val part: SketchPart, val added: Boolean, val sketch: Sketch, val dims: List<Dim>, val draft: List<P2> = emptyList()) {

    /** [source]: the code of the design the drawing belongs to; [decode] gives it back only for that one. */
    fun encode(source: String): String = JSONObject().put("design", source.hashCode()).put("id", id).put("part", part.name).put("added", added)
        .put("sketch", sketch.json())
        .put("dims", JSONArray().apply { dims.forEach { put(it.json()) } })
        .put("draft", JSONArray().apply { draft.forEach { put(JSONArray().put(it.x).put(it.y)) } }).toString()

    companion object {
        /** The drawing in [text] when it was made in the design with code [source]; null otherwise or when it can't be read. */
        fun decode(text: String?, source: String): OpenDrawing? = text?.let {
            runCatching {
                val j = JSONObject(it)
                if (j.getInt("design") != source.hashCode()) return null
                val dims = j.getJSONArray("dims")
                val draft = j.getJSONArray("draft")
                OpenDrawing(j.getInt("id"), SketchPart.valueOf(j.getString("part")), j.getBoolean("added"),
                    Sketch.of(j.getJSONObject("sketch"))!!, (0 until dims.length()).map { i -> Dim.of(dims.getJSONObject(i)) },
                    (0 until draft.length()).map { i -> draft.getJSONArray(i).let { p -> P2(p.getDouble(0), p.getDouble(1)) } })
            }.getOrNull()
        }
    }
}
