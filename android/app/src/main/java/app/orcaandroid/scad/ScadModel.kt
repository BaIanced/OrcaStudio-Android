package app.orcaandroid.scad

import app.orcaandroid.core.SceneObject
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One Customizer parameter, from OpenSCAD's parameter JSON (src/io/export_param.cc). */
data class ScadParam(
    val name: String,
    val caption: String,
    val group: String,
    val kind: Kind,
    /** Double, List<Double>, Boolean or String, as [kind]. */
    val initial: Any,
    val min: Double? = null,
    val max: Double? = null,
    val step: Double? = null,
    /** Label to value for a drop-down. */
    val options: List<Pair<String, Any>> = emptyList(),
    val maxLength: Int? = null,
) {
    enum class Kind { NUMBER, VECTOR, BOOLEAN, STRING, CHOICE }

    /**
     * Decimals to show [v] with: what the step implies (0.25 -> 2), and those [v] has itself (up to 4): OpenSCAD gives a number
     * without a range step 1, and any number can be typed beside a slider.
     */
    fun decimals(v: Double): Int = maxOf(step?.let(::places) ?: 2, places(v).coerceAtMost(4))

    private fun places(v: Double) = java.math.BigDecimal.valueOf(v).toPlainString().substringAfter('.', "").trimEnd('0').length

    /**
     * [v] as [decode] gives it (numbers and vectors are still text) as a value of this parameter's type; null when it is
     * none (the parameter changed its type since).
     */
    fun read(v: Any): Any? = when (initial) {
        is Double -> v as? Double ?: (v as? String)?.toDoubleOrNull()?.takeIf { it.isFinite() }
        is List<*> -> (v as? List<*> ?: (v as? String)?.takeIf { it.startsWith("[") && it.endsWith("]") }
            ?.removeSurrounding("[", "]")?.split(',')?.mapNotNull { it.trim().toDoubleOrNull() })?.takeIf { it.size == initial.size }
        is Boolean -> v as? Boolean
        else -> v as? String
    }

    companion object {
        /** The [values] whose parameter is still in [params], each in its parameter's type ([read]). */
        fun keep(values: Map<String, Any>, params: List<ScadParam>): Map<String, Any> =
            params.mapNotNull { p -> values[p.name]?.let(p::read)?.let { p.name to it } }.toMap()

        fun parse(json: JSONObject?): List<ScadParam> {
            val list = json?.optJSONArray("parameters") ?: return emptyList()
            return (0 until list.length()).mapNotNull { i -> runCatching { one(list.getJSONObject(i)) }.getOrNull() }
        }

        private fun one(o: JSONObject): ScadParam {
            val type = o.optString("type")
            val raw = o.get("initial")
            val options = o.optJSONArray("options")?.let { a ->
                (0 until a.length()).map { j -> a.getJSONObject(j).let { it.optString("name") to value(it.get("value")) } }
            }.orEmpty()
            val kind = when {
                options.isNotEmpty() -> Kind.CHOICE
                type == "boolean" -> Kind.BOOLEAN
                type == "string" -> Kind.STRING
                raw is JSONArray -> Kind.VECTOR
                else -> Kind.NUMBER
            }
            return ScadParam(
                name = o.getString("name"),
                caption = o.optString("caption"),
                group = o.optString("group"),
                kind = kind,
                initial = value(raw),
                min = o.optDouble("min").takeUnless { it.isNaN() },
                max = o.optDouble("max").takeUnless { it.isNaN() },
                step = o.optDouble("step").takeUnless { it.isNaN() },
                options = options,
                maxLength = o.optInt("maxLength", -1).takeIf { it > 0 },
            )
        }

        private fun value(v: Any): Any = when (v) {
            is Boolean -> v
            is Number -> v.toDouble()
            is JSONArray -> (0 until v.length()).map { v.getDouble(it) }
            else -> v.toString()
        }

        /**
         * The flat JSON object scad_render takes (bridge apply_params): ptree reads every value as
         * text, so vectors go as "[a, b, c]" like OpenSCAD's own parameter sets.
         */
        fun encode(values: Map<String, Any>): String = JSONObject().apply {
            values.forEach { (k, v) ->
                put(k, when (v) {
                    is List<*> -> v.joinToString(", ", "[", "]") { format(it as Double) }
                    is Double -> format(v)
                    else -> v
                })
            }
        }.toString()

        fun format(d: Double): String =
            if (d == Math.rint(d) && kotlin.math.abs(d) < 1e15) d.toLong().toString() else d.toString()

        /** What [encode] wrote. A number or a vector stays text, as a text parameter may hold "5" or "[1]" too: [keep] sorts that out. */
        fun decode(json: String?): Map<String, Any> {
            val o = runCatching { JSONObject(json ?: return emptyMap()) }.getOrNull() ?: return emptyMap()
            return o.keys().asSequence().associateWith { k ->
                when (val v = o.get(k)) {
                    is Boolean -> v
                    is Number -> v.toDouble()
                    else -> v.toString()
                }
            }
        }
    }
}

/**
 * The OpenSCAD design an object on the plate was rendered from. Kept in the object's
 * ModelObject::module_name ("openscad:" + compact JSON), which the 3MF stores per object, so a
 * reopened project can be edited again. Compact JSON escapes newlines, which XML attributes would
 * otherwise turn into spaces.
 */
data class ScadDesign(
    val name: String,
    val source: String,
    val values: Map<String, Any>,
    /** Local include<> / use<> files, by path relative to the main file's folder (see [ScadDeps]). */
    val files: Map<String, String> = emptyMap(),
    /** The shape-builder design the source was generated from (null for hand-written code). */
    val shapes: ShapeDesign? = null,
    /**
     * The object's parts and holes are [ShapeDesign.pieces] in that order (empty pieces left out), placed in the
     * design's own frame; false = one mesh of the whole design, centred by the loader.
     */
    val pieces: Boolean = false,
) {
    fun encode(): String = PREFIX + JSONObject()
        .put("name", name)
        .put("source", source)
        .put("values", ScadParam.encode(values))
        .apply { if (files.isNotEmpty()) put("files", JSONObject(files)) }
        .apply { shapes?.let { put("shapes", it.json()) } }
        .apply { if (pieces) put("pieces", true) }
        .toString()

    /**
     * Writes the main source and its [files] under [root] so include<> resolves as it did where the
     * design was made; returns the main file. Paths leaving the main folder ("../lib.scad") get as
     * many folder levels above the main file as they need.
     */
    fun unpack(root: File): File {
        val up = files.keys.maxOfOrNull { k -> k.split('/').takeWhile { it == ".." }.size } ?: 0
        val mainDir = (1..up).fold(root) { d, i -> File(d, "d$i") }
        val main = File(mainDir, name.substringAfterLast('/').ifEmpty { "design.scad" })
        root.deleteRecursively()
        mainDir.mkdirs()
        main.writeText(source)
        for ((rel, text) in files) {
            val f = File(mainDir, rel).canonicalFile
            if (!f.path.startsWith(root.canonicalPath + File.separator)) continue
            f.parentFile?.mkdirs()
            f.writeText(text)
        }
        return main
    }

    companion object {
        private const val PREFIX = "openscad:"

        fun of(obj: SceneObject?): ScadDesign? {
            val module = obj?.module?.takeIf { it.startsWith(PREFIX) } ?: return null
            val o = runCatching { JSONObject(module.substring(PREFIX.length)) }.getOrNull() ?: return null
            val files = o.optJSONObject("files")?.let { f -> f.keys().asSequence().associateWith { f.optString(it) } } ?: emptyMap()
            val shapes = o.optJSONObject("shapes")?.let { runCatching { ShapeDesign.of(it) }.getOrNull() }
            return ScadDesign(o.optString("name").ifEmpty { obj.name }, o.optString("source"), ScadParam.decode(o.optString("values")), files, shapes,
                o.optBoolean("pieces"))
        }
    }
}

/**
 * The local files a design pulls in with include<> / use<>, so they can travel inside the project.
 * OpenSCAD looks next to the including file first, then in the library path (find_valid_path in
 * src/core/parsersettings.cc); only the first kind is collected, library files (MCAD) stay out.
 * Data files for import() / surface() are not collected.
 */
object ScadDeps {
    private val INCLUDE = Regex("""\b(?:include|use)\s*<([^>\n]+)>""")
    private const val MAX_BYTES = 2 shl 20

    fun collect(source: String, mainFile: String): Map<String, String> {
        val base = File(mainFile).absoluteFile.parentFile ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        val seen = HashSet<String>()
        var total = 0
        fun scan(text: String, dir: File) {
            for (m in INCLUDE.findAll(stripComments(text))) {
                val ref = m.groupValues[1].trim()
                if (ref.isEmpty() || File(ref).isAbsolute) continue
                val f = File(dir, ref).canonicalFile
                if (!f.isFile || !seen.add(f.path)) continue
                total += f.length().toInt()
                if (total > MAX_BYTES) return
                val content = runCatching { f.readText() }.getOrNull() ?: continue
                out[f.relativeTo(base.canonicalFile).invariantSeparatorsPath] = content
                scan(content, f.parentFile!!)
            }
        }
        scan(source, base)
        return out
    }

    private fun stripComments(s: String) =
        s.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("""//[^\n]*"""), "")
}

