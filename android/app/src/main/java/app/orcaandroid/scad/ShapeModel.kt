package app.orcaandroid.scad

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Three numbers (mm or degrees). */
data class D3(val x: Double = 0.0, val y: Double = 0.0, val z: Double = 0.0) {
    operator fun get(i: Int) = when (i) { 0 -> x; 1 -> y; else -> z }
    fun with(i: Int, v: Double) = when (i) { 0 -> copy(x = v); 1 -> copy(y = v); else -> copy(z = v) }
    operator fun plus(o: D3) = D3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: D3) = D3(x - o.x, y - o.y, z - o.z)
    fun json() = JSONArray().put(x).put(y).put(z)

    companion object {
        fun of(a: JSONArray?, def: D3 = D3()) = if (a == null || a.length() < 3) def else D3(a.optDouble(0), a.optDouble(1), a.optDouble(2))
    }
}

/** Axis-aligned bounds of a shape in its parent's frame. */
data class Bounds(val min: D3, val max: D3) {
    val size get() = max - min
    val center get() = D3((min.x + max.x) / 2, (min.y + max.y) / 2, (min.z + max.z) / 2)
    fun union(o: Bounds) = Bounds(D3(min(min.x, o.min.x), min(min.y, o.min.y), min(min.z, o.min.z)),
        D3(max(max.x, o.max.x), max(max.y, o.max.y), max(max.z, o.max.z)))
    /** Scaled by [k] (> 0) about the origin. */
    fun times(k: Double) = Bounds(D3(min.x * k, min.y * k, min.z * k), D3(max.x * k, max.y * k, max.z * k))

    companion object {
        fun of(points: List<D3>) = Bounds(
            D3(points.minOf { it.x }, points.minOf { it.y }, points.minOf { it.z }),
            D3(points.maxOf { it.x }, points.maxOf { it.y }, points.maxOf { it.z }),
        )
    }
}

/** Copies of a shape: in a row ([step] apart) or around a circle (about [center], over [angle] degrees). */
data class Repeat(
    val circular: Boolean = false,
    val count: Int = 3,
    val step: D3 = D3(25.0, 0.0, 0.0),
    val angle: Double = 360.0,
    val center: D3 = D3(),
) {
    fun json(): JSONObject = JSONObject().put("circular", circular).put("count", count).put("step", step.json())
        .put("angle", angle).put("center", center.json())

    /** The repeat of a shape whose place is given [by] further along: a circle's centre goes along, a row's step stays. */
    fun moved(by: D3) = if (circular) copy(center = center + by) else this

    /** Degrees between two circular copies: a full turn spreads them evenly, an arc ends on its last one. */
    val angleStep get() = if (angle % 360.0 == 0.0) angle / count else angle / max(1, count - 1)

    companion object {
        fun of(o: JSONObject?) = o?.let {
            Repeat(it.optBoolean("circular"), it.optInt("count", 3).coerceIn(1, 500), D3.of(it.optJSONArray("step")),
                it.optDouble("angle", 360.0), D3.of(it.optJSONArray("center")))
        }
    }
}

/**
 * One shape of a shape-builder design, Tinkercad style: a primitive sized by its bounding box, or a
 * group of shapes. [pos] is the centre of the bottom of the box (x, y) and its bottom (z), in the
 * parent's frame; rotation turns about the box centre (OpenSCAD order: X, then Y, then Z). A hole
 * cuts the solids of its own group (the design itself is the outermost group).
 */
data class Shape(
    val id: Int,
    val kind: Kind,
    val name: String,
    val size: D3,
    val pos: D3 = D3(),
    val rot: D3 = D3(),
    val hole: Boolean = false,
    val mirror: D3 = D3(),
    /** Kind specific: SIDES, TOP (cone top diameter / bottom), WALL / TUBE (mm), RADIUS (mm). */
    val extra: Map<String, Double> = emptyMap(),
    val text: String = "",
    /** A MESH shape's model file (absolute path; OpenSCAD import()). */
    val file: String = "",
    val repeat: Repeat? = null,
    /** The drawing a SKETCH shape extrudes (or revolves, extra REVOLVE = 1). */
    val sketch: Sketch? = null,
    /** An extruded sketch's top outline (same frame as [sketch]): the sides loft from one to the other. */
    val top: Sketch? = null,
    /** An extruded sketch's path seen from above: the drawing is swept along it as a profile instead (see [Sweep]). */
    val path: Sketch? = null,
    /** Field ("size.x", "pos.z", "rot.y", "radius", ...) -> name of the [Dim] that drives it. */
    val bind: Map<String, String> = emptyMap(),
    val children: List<Shape> = emptyList(),
    /** Filament (1-based) a top-level solid prints with in the Build workspace; 0 = the object's. */
    val filament: Int = 0,
    /** A MESH shape's push / pulls on flat regions of its model, in the order they were made. */
    val faces: List<FaceOp> = emptyList(),
) {
    enum class Kind(val key: String) {
        BOX("box"), ROUNDED_BOX("rounded_box"), CYLINDER("cylinder"), PRISM("prism"), CONE("cone"), PYRAMID("pyramid"),
        SPHERE("sphere"), DOME("dome"), TORUS("torus"), TUBE("tube"), WEDGE("wedge"), TEXT("text"), SKETCH("sketch"), MESH("mesh"), GROUP("group");

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: BOX
        }
    }

    val isGroup get() = kind == Kind.GROUP

    fun x(key: String, def: Double) = extra[key] ?: def

    /** Names of the sliders its fields and the sides of its drawings ([sketch], [top], [path]) follow. */
    fun dimNames(): List<String> = bind.values + listOfNotNull(sketch, top, path).flatMap { sk -> sk.cons.mapNotNull { it.dim } }

    /** With [f] applied to each of its drawings ([sketch], [top], [path]). */
    fun mapDrawings(f: (Sketch) -> Sketch): Shape = copy(sketch = sketch?.let(f), top = top?.let(f), path = path?.let(f))

    /** With the sliders its fields and drawings follow renamed by [names] (old -> new). */
    fun renamedDims(names: Map<String, String>): Shape = copy(bind = bind.mapValues { names[it.value] ?: it.value })
        .mapDrawings { sk -> sk.copy(cons = sk.cons.map { c -> c.copy(dim = c.dim?.let { names[it] ?: it }) }) }

    fun json(): JSONObject = JSONObject()
        .put("id", id).put("kind", kind.key).put("name", name)
        .put("size", size.json()).put("pos", pos.json()).put("rot", rot.json())
        .apply {
            if (hole) put("hole", true)
            if (mirror != D3()) put("mirror", mirror.json())
            if (extra.isNotEmpty()) put("extra", JSONObject(extra))
            if (text.isNotEmpty()) put("text", text)
            if (file.isNotEmpty()) put("file", file)
            repeat?.let { put("repeat", it.json()) }
            sketch?.let { put("sketch", it.json()) }
            top?.let { put("top", it.json()) }
            path?.let { put("path", it.json()) }
            if (bind.isNotEmpty()) put("bind", JSONObject(bind))
            if (children.isNotEmpty()) put("children", JSONArray().apply { children.forEach { put(it.json()) } })
            if (filament > 0) put("filament", filament)
            if (faces.isNotEmpty()) put("faces", JSONArray().apply { faces.forEach { put(it.json()) } })
        }

    /** Every shape in this subtree, depth first. */
    fun all(): Sequence<Shape> = sequenceOf(this) + children.asSequence().flatMap { it.all() }

    companion object {
        const val SIDES = "sides"
        const val TOP = "top"
        const val WALL = "wall"
        const val TUBE = "tube"
        const val RADIUS = "radius"
        const val REVOLVE = "revolve"
        const val ANGLE = "angle"
        /** A revolved sketch's rise per turn (mm; > 0 makes a coil, ANGLE then up to [MAX_COIL]), an extruded one's twist (°). */
        const val PITCH = "pitch"
        const val TWIST = "twist"
        const val MAX_COIL = 3600.0
        /** Rounded (or with CHAMFER = 1 chamfered) edges, mm; a sketch rounds its outline's corners. */
        const val EDGE = "edge"
        const val CHAMFER = "chamfer"
        /** Hollow with this wall (mm); OPEN = 1 leaves the top open. */
        const val SHELL = "shell"
        const val OPEN = "open"
        /** A group's Blend joins radius (mm): where its shapes meet (and hole rims) is rounded, in the Build workspace. */
        const val BLEND = "blend"
        /** A group with HULL = 1 is the convex hull of its solids (holes still cut it); it takes the place of Blend joins. */
        const val HULL = "hull"
        /**
         * A group's size in % (default 100): its shapes scaled evenly about the group's own origin (bottom centre), so a
         * slider bound to it resizes a whole part. Even only: turned shapes and circular copies would skew otherwise.
         */
        const val SCALE = "scale"
        /** A MESH shape's own bounds (mm) as read from its file: min x / y / z, max x / y / z. */
        val MESH_BOUNDS = listOf("mx0", "my0", "mz0", "mx1", "my1", "mz1")
        /** The file's own bounds while face ops have grown [MESH_BOUNDS] past them (same order). */
        val FILE_BOUNDS = listOf("fx0", "fy0", "fz0", "fx1", "fy1", "fz1")

        /** Kinds whose edges can be rounded / chamfered, and kinds that can be hollowed. */
        val EDGED = setOf(Kind.BOX, Kind.CYLINDER, Kind.PRISM, Kind.CONE, Kind.PYRAMID, Kind.WEDGE, Kind.SKETCH)
        val SHELLED = setOf(Kind.BOX, Kind.ROUNDED_BOX, Kind.CYLINDER, Kind.PRISM, Kind.CONE, Kind.PYRAMID, Kind.SPHERE,
            Kind.DOME, Kind.WEDGE, Kind.SKETCH)

        fun of(o: JSONObject): Shape = Shape(
            id = o.optInt("id"),
            kind = Kind.of(o.optString("kind")),
            name = o.optString("name"),
            size = D3.of(o.optJSONArray("size"), D3(20.0, 20.0, 20.0)),
            pos = D3.of(o.optJSONArray("pos")),
            rot = D3.of(o.optJSONArray("rot")),
            hole = o.optBoolean("hole"),
            mirror = D3.of(o.optJSONArray("mirror")),
            extra = o.optJSONObject("extra")?.let { e -> e.keys().asSequence().associateWith { e.optDouble(it) } } ?: emptyMap(),
            text = o.optString("text"),
            file = o.optString("file"),
            repeat = Repeat.of(o.optJSONObject("repeat")),
            sketch = Sketch.of(o.optJSONObject("sketch")),
            top = Sketch.of(o.optJSONObject("top")),
            path = Sketch.of(o.optJSONObject("path")),
            bind = o.optJSONObject("bind")?.let { b -> b.keys().asSequence().associateWith { b.optString(it) } } ?: emptyMap(),
            children = o.optJSONArray("children")?.let { a -> (0 until a.length()).map { of(a.getJSONObject(it)) } } ?: emptyList(),
            filament = o.optInt("filament").coerceAtLeast(0),
            faces = o.optJSONArray("faces")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map(FaceOp::of) } ?: emptyList(),
        )
    }
}

/** A named number that drives shape fields; it becomes a Customizer slider in the generated code. */
data class Dim(val name: String, val value: Double, val min: Double, val max: Double, val step: Double = 1.0) {
    fun json(): JSONObject = JSONObject().put("name", name).put("value", value).put("min", min).put("max", max).put("step", step)

    companion object {
        fun of(o: JSONObject) = Dim(o.optString("name"), o.optDouble("value"), o.optDouble("min", 0.0), o.optDouble("max", 100.0), o.optDouble("step", 1.0))

        /**
         * An OpenSCAD name made from [label] that isn't [taken] yet, case kept ("Box 1 width" -> Box_1_width); a taken name
         * gets a numeric suffix ("W" -> W_2, then W_3 when W_2 is taken too). A reserved name ([RESERVED]: "PI" would replace
         * the constant the prelude's sides() uses, a keyword would not parse) counts as taken ("PI" -> PI_2).
         */
        fun ident(label: String, taken: (String) -> Boolean): String {
            val base = label.trim().replace(Regex("[^A-Za-z0-9_]+"), "_").trim('_')
                .let { if (it.isEmpty() || it[0].isDigit()) "d_$it" else it }
            var name = base
            var i = 2
            while (name in RESERVED || taken(name)) name = base + "_" + i++
            return name
        }

        /** Names a global slider variable must not take: the constant the prelude uses and OpenSCAD's keywords and literals, and the loop variable of a repeat. */
        val RESERVED = setOf("PI", "module", "function", "if", "else", "for", "let", "each", "true", "false", "undef",
            "include", "use", "echo", "assert", "intersection_for", "i")

        /** A new slider for a length of [v] mm (or a position / angle when [signed]; an edge or wall, in 0.1 mm steps, when [small]). */
        fun forLength(name: String, v: Double, signed: Boolean = false, angle: Boolean = false, small: Boolean = false) =
            if (small) Dim(name, v, 0.0, maxOf(10.0, Math.ceil(v * 2)), 0.1)
            else Dim(name, v, if (signed) minOf(v, -100.0) else 0.0, if (angle) maxOf(360.0, v) else maxOf(100.0, Math.ceil(v * 2 / 10) * 10), 1.0)
    }
}

/**
 * A design built from shapes, kept as JSON with the object (see [ScadDesign.shapes]) and turned into
 * OpenSCAD code ([toScad]) that the editor renders like any other design.
 */
data class ShapeDesign(val shapes: List<Shape> = emptyList(), val dims: List<Dim> = emptyList(), val nextId: Int = 1) {

    fun json(): JSONObject = JSONObject()
        .put("version", 1)
        .put("shapes", JSONArray().apply { shapes.forEach { put(it.json()) } })
        .put("dims", JSONArray().apply { dims.forEach { put(it.json()) } })
        .put("nextId", nextId)

    fun encode(): String = json().toString()

    /**
     * Still the lossless wrap [ScadController.editMesh] made of a plain mesh object: every shape a top-level MESH shape that
     * stands where its volume stood (the position and size the file's bounds give), unturned, unmirrored, with no repeat,
     * binding or push / pull, and no shape added in the builder (a hole shape of another kind, a group). Freezing such a
     * design back to a mesh loses nothing, so the room does not ask first (docs/design/FOCUS-ROOM.md section 5).
     */
    fun isPlainWrap(): Boolean = shapes.isNotEmpty() && shapes.all { s ->
        val b = Shape.MESH_BOUNDS.map { s.extra[it] }
        if (s.kind != Shape.Kind.MESH || s.children.isNotEmpty() || s.repeat != null || s.faces.isNotEmpty() || s.bind.isNotEmpty() ||
            s.rot != D3() || s.mirror != D3() || b.any { it == null }) return@all false
        val v = b.map { it!! }
        val x0 = v[0]; val y0 = v[1]; val z0 = v[2]; val x1 = v[3]; val y1 = v[4]; val z1 = v[5]
        fun near(a: Double, c: Double) = abs(a - c) < 0.005
        near(s.size.x, max(0.01, x1 - x0)) && near(s.size.y, max(0.01, y1 - y0)) && near(s.size.z, max(0.01, z1 - z0)) &&
            near(s.pos.x, (x0 + x1) / 2) && near(s.pos.y, (y0 + y1) / 2) && near(s.pos.z, z0)
    }

    fun find(id: Int): Shape? = shapes.asSequence().flatMap { it.all() }.firstOrNull { it.id == id }

    /** The groups that hold [id], outermost first, then the shape itself; empty when there is none. */
    fun pathTo(id: Int): List<Shape> {
        fun path(list: List<Shape>): List<Shape>? {
            for (s in list) {
                if (s.id == id) return listOf(s)
                path(s.children)?.let { return listOf(s) + it }
            }
            return null
        }
        return path(shapes).orEmpty()
    }

    /** The top-level shape that holds [id] (itself when it is top level). */
    fun topOf(id: Int): Shape? = shapes.firstOrNull { top -> top.all().any { it.id == id } }

    /** Replaces the shape with [id] wherever it is. */
    fun update(id: Int, f: (Shape) -> Shape): ShapeDesign = copy(shapes = shapes.map { it.updated(id, f) })

    private fun Shape.updated(id: Int, f: (Shape) -> Shape): Shape =
        if (this.id == id) f(this) else if (children.isEmpty()) this else copy(children = children.map { it.updated(id, f) })

    /** The design without shape [id]; a group left with nothing in it goes too, and so does a group that held only such groups. */
    fun without(id: Int): ShapeDesign {
        fun prune(list: List<Shape>): List<Shape> = list.filter { it.id != id }
            .map { if (it.isGroup) it.copy(children = prune(it.children)) else it }
            .filter { !it.isGroup || it.children.isNotEmpty() }
        return copy(shapes = prune(shapes))
    }

    fun dim(name: String) = dims.firstOrNull { it.name == name }

    /** [f] applied to every shape, groups' children included. */
    fun mapShapes(f: (Shape) -> Shape): ShapeDesign {
        fun m(s: Shape): Shape = f(if (s.children.isEmpty()) s else s.copy(children = s.children.map(::m)))
        return copy(shapes = shapes.map(::m))
    }

    /**
     * Copies of the top-level shapes in [ids], [offset] away from the originals (new ids from [nextId]), and the ids of the
     * copies; null when none of [ids] is a top-level shape. Every slider a copied shape is bound to (or a sketch side follows)
     * is copied too, under a fresh name, so moving the copy's sliders leaves the original alone. A slider shared by several
     * of the copied shapes is copied once and the copies share that one. A moved axis that followed a slider leaves it, at
     * its moved value (the slider and the original stay).
     */
    fun duplicated(ids: Collection<Int>, offset: D3): Pair<ShapeDesign, List<Int>>? {
        val moved = (0..2).filter { abs(offset[it]) > 1e-9 }
        val tops = shapes.filter { it.id in ids }.map { top ->
            if (moved.isEmpty()) top else {
                val now = pos(top)
                top.copy(pos = moved.fold(top.pos) { p, i -> p.with(i, now[i] + offset[i]) }, bind = top.bind - moved.map { "pos.${"xyz"[it]}" }.toSet(),
                    repeat = top.repeat?.moved(offset))
            }
        }
        if (tops.isEmpty()) return null
        val used = tops.flatMap { top -> top.all().flatMap { it.dimNames() } }
            .filter { dim(it) != null }.distinct()
        val names = dims.mapTo(HashSet()) { it.name }
        val renamed = used.associateWith { old -> Dim.ident(old) { it in names }.also { names += it } }
        var next = nextId
        fun fix(s: Shape): Shape = s.renamedDims(renamed).copy(id = next++, children = s.children.map(::fix))
        val copies = tops.map(::fix)
        val newDims = renamed.map { (old, new) -> dim(old)!!.copy(name = new) }
        return copy(shapes = shapes + copies, dims = dims + newDims, nextId = next) to copies.map { it.id }
    }

    /**
     * The design with the sliders [next]: drawings (outline, loft top, sweep path) with a side length that follows a
     * changed slider are solved again, the sketches' boxes kept to the same scale.
     */
    fun withDims(next: List<Dim>): ShapeDesign {
        val changed = next.filter { n -> dim(n.name)?.value != n.value }.map { it.name }.toSet()
        val d = copy(dims = next)
        if (changed.isEmpty()) return d
        fun follows(sk: Sketch?) = sk != null && sk.cons.any { it.dim in changed }
        return d.mapShapes { s ->
            if (!follows(s.sketch) && !follows(s.top) && !follows(s.path)) return@mapShapes s
            val solved = s.mapDrawings { if (follows(it)) it.solve({ n -> d.dim(n)?.value }) else it }
            val sk = solved.sketch
            // The box follows the outline and the path; the top outline is drawn in the outline's box.
            if (sk == null || !follows(s.sketch) && !follows(s.path)) solved else fitSketch(solved.copy(sketch = s.sketch), sk, keepScale = true, rot = d.rot(s))
        }
    }

    /** The value a field has now: its dimension's value when bound. */
    fun value(s: Shape, field: String, raw: Double): Double = s.bind[field]?.let { dim(it)?.value } ?: raw

    /** Height of [s] whose middle it turns and flips about: its size, or a group's children's top. */
    fun height(s: Shape): Double = if (s.isGroup) (s.children.maxOfOrNull { bounds(it).max.z } ?: 0.0) * scaleOf(s) else size(s).z

    /** A group's [Shape.SCALE] as a factor (1 = 100 %, at least 0.01); 1 for other shapes. */
    fun scaleOf(s: Shape): Double = if (!s.isGroup) 1.0 else max(0.01, value(s, Shape.SCALE, s.x(Shape.SCALE, 100.0)) / 100)

    /** A group's children's bounds, scaled by the group: its box in its own frame. */
    private fun groupBox(g: Shape): Bounds? = g.children.map { bounds(it) }.reduceOrNull { a, b -> a.union(b) }?.times(scaleOf(g))

    /** Bounds of [s] in its parent's frame, copies included. */
    fun bounds(s: Shape): Bounds {
        val local: Bounds
        val height: Double
        if (s.isGroup) {
            local = groupBox(s) ?: Bounds(D3(), D3())
            height = local.max.z
        } else {
            val sz = size(s)
            local = Bounds(D3(-sz.x / 2, -sz.y / 2, 0.0), D3(sz.x / 2, sz.y / 2, sz.z))
            height = sz.z
        }
        val r = rot(s)
        val p = pos(s)
        val pivot = D3(0.0, 0.0, height / 2)
        val corners = (0 until 8).map { i ->
            val c = D3(if (i and 1 == 0) local.min.x else local.max.x, if (i and 2 == 0) local.min.y else local.max.y,
                if (i and 4 == 0) local.min.z else local.max.z)
            rotate(flip(c - pivot, s.mirror), r) + pivot + p
        }
        var b = Bounds.of(corners)
        s.repeat?.let { rep ->
            var all = b
            for (i in 1 until rep.count) {
                val copy = if (rep.circular) {
                    Bounds.of((0 until 8).map { k ->
                        val c = D3(if (k and 1 == 0) b.min.x else b.max.x, if (k and 2 == 0) b.min.y else b.max.y, if (k and 4 == 0) b.min.z else b.max.z)
                        rotate(c - rep.center, D3(0.0, 0.0, rep.angleStep * i)) + rep.center
                    })
                } else Bounds(b.min + D3(rep.step.x * i, rep.step.y * i, rep.step.z * i), b.max + D3(rep.step.x * i, rep.step.y * i, rep.step.z * i))
                all = all.union(copy)
            }
            b = all
        }
        return b
    }

    fun size(s: Shape) = D3(value(s, "size.x", s.size.x), value(s, "size.y", s.size.y), value(s, "size.z", s.size.z))
    fun pos(s: Shape) = D3(value(s, "pos.x", s.pos.x), value(s, "pos.y", s.pos.y), value(s, "pos.z", s.pos.z))
    fun rot(s: Shape) = D3(value(s, "rot.x", s.rot.x), value(s, "rot.y", s.rot.y), value(s, "rot.z", s.rot.z))

    // --- OpenSCAD -------------------------------------------------------------------------------

    /** The design as OpenSCAD code: dimensions as Customizer sliders, then one block per shape. */
    fun toScad(): String = buildString {
        appendLine("// Made with the shape builder. Edit the shapes, or use \"Edit as code\" to change this text.")
        if (dims.isNotEmpty()) {
            appendLine()
            appendLine("/* [Dimensions] */")
            dims.forEach { d -> appendLine("${d.name} = ${n(d.value)}; // [${n(d.min)}:${n(d.step)}:${n(d.max)}]") }
        }
        appendLine()
        prelude(this, shapes)
        appendLine()
        group(this, shapes, "")
    }

    /** The hidden settings and helpers the code starts with (the rounded box module only when [shapes] use it). */
    private fun prelude(out: StringBuilder, shapes: List<Shape>) = with(out) {
        val detail = app.orcaandroid.core.Tuning["model.detail"]
        appendLine("/* [Hidden] */")
        appendLine("\$fs = 0.4;")
        appendLine("\$fa = 4;")
        appendLine("// Sides for a round shape of diameter d: the shapes scale a 1 mm primitive, so \$fs alone would give too few.")
        appendLine("function sides(d) = max(12, min(${(180 * detail).toInt().coerceAtMost(720)}, ceil(PI * d / ${"%.4f".format(java.util.Locale.ROOT, 0.8f / detail)})));")
        if (shapes.any { s -> s.all().any { it.kind == Shape.Kind.ROUNDED_BOX } }) {
            appendLine()
            appendLine("// A box with all edges rounded by r (hull of eight balls).")
            appendLine("module rounded_box(s, r) {")
            appendLine("    q = max(0.01, min(r, min(s) / 2 - 0.01));")
            appendLine("    hull() for (x = [-1, 1], y = [-1, 1], z = [0, 1])")
            appendLine("        translate([x * (s[0] / 2 - q), y * (s[1] / 2 - q), q + z * (s[2] - 2 * q)]) sphere(r = q);")
            appendLine("}")
        }
        if (shapes.any { s -> s.all().any(::coiled) }) {
            appendLine()
            appendLine("// Profile p ([radius, height] points, counter-clockwise) scaled by sx / sz, swept angle degrees round Z")
            appendLine("// while rising pitch mm a turn (at least the profile's height h past one turn, so turns don't overlap).")
            appendLine("module coil(p, sx, sz, h, angle, pitch, fn) {")
            appendLine("    n = len(p);")
            appendLine("    s = max(3, ceil(fn * angle / 360));")
            appendLine("    rise = angle > 360 ? max(pitch, h + 0.01) : pitch;")
            appendLine("    pts = [for (i = [0:s]) let(a = angle * i / s) for (q = p)")
            appendLine("        [max(0.01, q[0] * sx) * cos(a), max(0.01, q[0] * sx) * sin(a), q[1] * sz + rise * a / 360]];")
            appendLine("    polyhedron(pts, concat([[for (j = [n - 1:-1:0]) j]], [[for (j = [0:n - 1]) s * n + j]],")
            appendLine("        [for (i = [0:s - 1], j = [0:n - 1]) [i * n + j, i * n + (j + 1) % n, (i + 1) * n + (j + 1) % n, (i + 1) * n + j]]),")
            appendLine("        convexity = 10);")
            appendLine("}")
        }
        if (shapes.any { sh -> sh.all().any { swept(it) != null } }) {
            appendLine()
            Sweep.MODULE.forEach(::appendLine)
        }
        if (shapes.any { sh -> sh.all().any { lofted(it) != null } }) {
            appendLine()
            appendLine("// Outline a lofted to b (same point count, counter-clockwise) scaled by sx / sy over height h, the top")
            appendLine("// turned twist degrees (clockwise, like linear_extrude) and scaled by top.")
            appendLine("module loft(a, b, sx, sy, h, twist, top) {")
            appendLine("    n = len(a);")
            appendLine("    m = max(1, ceil(abs(twist) / 5));")
            appendLine("    pts = [for (i = [0:m]) let(t = i / m, k = 1 + (top - 1) * t, c = cos(-twist * t), s = sin(-twist * t))")
            appendLine("        for (j = [0:n - 1]) let(x = (a[j][0] + (b[j][0] - a[j][0]) * t) * k * sx, y = (a[j][1] + (b[j][1] - a[j][1]) * t) * k * sy)")
            appendLine("            [x * c - y * s, x * s + y * c, h * t]];")
            appendLine("    polyhedron(pts, concat([[for (j = [0:n - 1]) j]], [[for (j = [n - 1:-1:0]) m * n + j]],")
            appendLine("        [for (i = [0:m - 1], j = [0:n - 1]) [i * n + j, (i + 1) * n + j, (i + 1) * n + (j + 1) % n, i * n + (j + 1) % n]]),")
            appendLine("        convexity = 10);")
            appendLine("}")
        }
    }

    /**
     * An extruded sketch with a top outline: its solid outlines and the top's, paired in order, each pair resampled to
     * the same number of points (counter-clockwise, starting nearest the +x side of its centre) so the sides join point
     * to point. Null when nothing lofts.
     */
    private fun lofted(s: Shape): Pair<List<List<P2>>, List<List<P2>>>? {
        if (s.kind != Shape.Kind.SKETCH || s.x(Shape.REVOLVE, 0.0) != 0.0 || s.path != null) return null
        fun solids(sk: Sketch?) = sk?.loops?.filter { !it.hole && it.pts.size >= 2 }?.map { l ->
            l.polygon().let { if (Sketch.area(it) < 0) it.reversed() else it } }?.filter { it.size >= 3 } ?: emptyList()
        val a = solids(s.sketch)
        val b = solids(s.top)
        if (a.isEmpty() || b.isEmpty()) return null
        val pairs = a.zip(b) { p, q -> max(48, max(p.size, q.size)).coerceAtMost(360).let { k -> Sketch.resample(p, k) to Sketch.resample(q, k) } }
        return pairs.map { it.first } to pairs.map { it.second }
    }

    /** An extruded sketch swept along its path, or null. */
    private fun swept(s: Shape): Sweep? = if (s.kind != Shape.Kind.SKETCH || s.x(Shape.REVOLVE, 0.0) != 0.0) null
        else s.path?.let { p -> s.sketch?.let { Sweep.of(it, p) } }

    /** A revolved sketch that rises as it turns (a coil, spring or thread), drawn by the prelude's coil module. */
    private fun coiled(s: Shape) = s.kind == Shape.Kind.SKETCH && s.x(Shape.REVOLVE, 0.0) != 0.0 && value(s, Shape.PITCH, s.x(Shape.PITCH, 0.0)) > 0

    // --- Build workspace: one Orca volume per shape ------------------------------------------------

    /**
     * One Orca volume of the design: a top-level shape (a group as one mesh) or one copy of a repeated one.
     * [scad] draws it in its own frame (centred on x / y, standing on z = 0; a group's children where they sit in
     * the group), [matrix] (row-major 4 x 4) puts that frame where the design has it. Moving, turning or mirroring a
     * shape only changes [matrix], so equal [scad] means the same mesh. A hole is a negative volume: Orca cuts it
     * from every part of the object when slicing, as the design's outermost group does in [toScad]. [filament] is the
     * top-level shape's (0 = the object's; a hole has none); it leaves [scad] alone, so a colour change keeps the mesh.
     */
    data class Piece(val shapeId: Int, val copy: Int, val hole: Boolean, val scad: String, val matrix: List<Double>, val filament: Int = 0)

    /** The design as Orca volumes, top-level shapes in order, a repeated shape's copies one after another. */
    fun pieces(): List<Piece> = shapes.flatMap { top ->
        val s = resolved(top)
        val scad = if (s.isGroup && s.x(Shape.BLEND, 0.0) > 0 && s.x(Shape.HULL, 0.0) == 0.0) blendCode(s) else buildString {
            prelude(this, listOf(s))
            appendLine()
            val k = scaleOf(s)
            if (!s.isGroup) appendLine(body(s))
            else if (k == 1.0) group(this, s.children, "", s.x(Shape.HULL, 0.0) != 0.0)
            else {
                // The group's scale goes in the code, not the matrix: the Build gizmos take piece matrices as rigid.
                appendLine("scale(${factor(k)}) {")
                group(this, s.children, "    ", s.x(Shape.HULL, 0.0) != 0.0)
                appendLine("}")
            }
        }
        val own = placement(s)
        copies(s).mapIndexed { i, c -> Piece(top.id, i, s.hole, scad, mul(c, own).toList(), if (s.hole) 0 else s.filament) }
    }

    /**
     * A blended group's piece "code": [BLEND_TAG], then {radius, parts} for the engine's blendSolids (OCCT), or "!" and
     * the name of the first shape it can't take. Still a string, so piece caching and reuse work as for OpenSCAD code.
     */
    private fun blendCode(g: Shape): String {
        val parts = JSONArray()
        // A scaled group blends at the same scale: its radius grows with its shapes.
        val bad = blendParts(g.children, scaling(scaleOf(g)), false, parts)
        return BLEND_TAG + (if (bad != null) "!$bad" else JSONObject().put("radius", g.x(Shape.BLEND, 0.0) * scaleOf(g)).put("parts", parts).toString())
    }

    /**
     * Adds every copy of [kids]' shapes (resolved), placed by [frame] (turn, flip, move and an even scale from scaled
     * groups) in the blended group's frame, to [out]; returns the name of the first one OCCT can't take: other kinds,
     * many-sided cylinders / cones, hollow shapes, or a group with holes of its own (they cut only that group, which a
     * flat list can't say). Each part's matrix is rigid: the scale goes into its size and edge.
     */
    private fun blendParts(kids: List<Shape>, frame: DoubleArray, hole: Boolean, out: JSONArray): String? {
        for (c in kids) {
            val own = placement(c)
            for (copy in copies(c)) {
                val ms = mul(frame, mul(copy, own))
                if (c.isGroup) {
                    if (c.children.any { it.hole }) return c.name
                    blendParts(c.children, mul(ms, scaling(scaleOf(c))), hole || c.hole, out)?.let { return it }
                    continue
                }
                val k = sqrt(ms[0] * ms[0] + ms[4] * ms[4] + ms[8] * ms[8])
                val m = DoubleArray(16) { i -> if (i % 4 < 3 && i < 12) ms[i] / k else ms[i] }
                val kind = when (c.kind) {
                    Shape.Kind.BOX, Shape.Kind.ROUNDED_BOX -> "box"
                    Shape.Kind.CYLINDER, Shape.Kind.CONE -> c.kind.key.takeIf { c.x(Shape.SIDES, 0.0) < 3 }
                    Shape.Kind.SPHERE -> "sphere"
                    else -> null
                }
                if (kind == null || (c.kind in Shape.SHELLED && c.x(Shape.SHELL, 0.0) > 0)) return c.name
                val edge = k * when (c.kind) {
                    Shape.Kind.ROUNDED_BOX -> min(c.x(Shape.RADIUS, 2.0), min(c.size.x, min(c.size.y, c.size.z)) / 2 - 0.01)
                    in Shape.EDGED -> c.x(Shape.EDGE, 0.0)
                    else -> 0.0
                }
                out.put(JSONObject().put("kind", kind).put("size", D3(c.size.x * k, c.size.y * k, c.size.z * k).json()).put("hole", hole || c.hole)
                    .put("m", JSONArray(m.toList())).apply {
                        if (c.kind == Shape.Kind.CONE) put("top", c.x(Shape.TOP, 0.0))
                        if (edge > 0) put("round", edge).put("chamfer", c.kind != Shape.Kind.ROUNDED_BOX && c.x(Shape.CHAMFER, 0.0) != 0.0)
                    })
            }
        }
        return null
    }

    /**
     * Merge bake: top-level group [id] replaced by a MESH shape of [file], the group's piece code rendered alone (holes
     * in it cut); [b] = the file's bounds in the group's frame ([Shape.MESH_BOUNDS] order). The mesh lands where the
     * group was and keeps its turn, mirror, repeat, hole and filament; bindings go (a mesh has no sliders).
     */
    fun merged(id: Int, file: String, b: List<Double>): ShapeDesign {
        val g = shapes.firstOrNull { it.id == id && it.isGroup } ?: return this
        val size = D3(max(0.01, b[3] - b[0]), max(0.01, b[4] - b[1]), max(0.01, b[5] - b[2]))
        val h = height(g)
        val r = rot(g)
        // Group: x -> p + h/2 + R F (x - h/2). Mesh (its body moves x by -t, t = box centre x / y and bottom):
        // x -> p' + h'/2 + R F (x - t - h'/2). Equal for every x when p' = p + h/2 - h'/2 + R F (t + h'/2 - h/2).
        val t = D3((b[0] + b[3]) / 2, (b[1] + b[4]) / 2, b[2] + size.z / 2 - h / 2)
        val pos = pos(g) + D3(0.0, 0.0, h / 2 - size.z / 2) + rotate(flip(t, g.mirror), r)
        val mesh = Shape(id, Shape.Kind.MESH, g.name, size, pos, r, g.hole, g.mirror, extra = Shape.MESH_BOUNDS.zip(b).toMap(),
            file = file, repeat = g.repeat, filament = g.filament)
        return copy(shapes = shapes.map { if (it.id == id) mesh else it })
    }

    /**
     * Build workspace pick inside a group: the shapes at design point [p] on [piece], outermost first (the piece's
     * shape, then the child under [p], its child, ...). A point on a surface lies in several boxes: solids win over
     * holes, then the smallest box. Empty when [piece]'s shape is gone.
     */
    fun pathAt(piece: Piece, p: D3): List<Int> = hitAt(piece, p).map { it.first }

    /** [pathAt] with the copy of each shape on the path that holds the point (0 for a shape without a repeat). */
    fun hitAt(piece: Piece, p: D3): List<Pair<Int, Int>> {
        val top = shapes.firstOrNull { it.id == piece.shapeId }?.let(::resolved) ?: return emptyList()
        val out = arrayListOf(top.id to piece.copy)
        // A scaled group's children sit in its frame scaled down: undo the scale at each group.
        fun into(g: Shape, l: D3) = scaleOf(g).let { k -> D3(l.x / k, l.y / k, l.z / k) }
        var q = into(top, inverse(piece.matrix.toDoubleArray(), p))
        var kids = if (top.isGroup) top.children else emptyList()
        while (kids.isNotEmpty()) {
            var best: Triple<Pair<Shape, Int>, D3, Double>? = null
            for (c in kids) {
                val box = if (c.isGroup) groupBox(c) ?: continue
                    else Bounds(D3(-c.size.x / 2, -c.size.y / 2, 0.0), D3(c.size.x / 2, c.size.y / 2, c.size.z))
                val own = placement(c)
                for ((k, m) in copies(c).withIndex()) {
                    val l = inverse(mul(m, own), q)
                    val e = 0.01
                    if ((0..2).any { l[it] < box.min[it] - e || l[it] > box.max[it] + e }) continue
                    val vol = (0..2).fold(1.0) { acc, i -> acc * (box.max[i] - box.min[i]) }
                    val b = best
                    if (b == null || (b.first.first.hole && !c.hole) || (b.first.first.hole == c.hole && vol < b.third)) best = Triple(c to k, l, vol)
                }
            }
            val (ck, l) = best ?: break
            out += ck.first.id to ck.second
            q = into(ck.first, l)
            kids = if (ck.first.isGroup) ck.first.children else emptyList()
        }
        return out
    }

    /**
     * Design-frame direction [v] in the frame shape [id] moves in (its parent group's; groups turn and flip their
     * children). A repeated group counts as copy [copy] of its id (else its first), as in [parentFrame].
     */
    fun toParent(id: Int, v: D3, copy: Map<Int, Int> = emptyMap()): D3 {
        val m = parentFrame(id, copy)
        // The turn and flip are orthonormal, times an even scale k: the inverse is the transpose over k squared.
        val kk = m[0] * m[0] + m[4] * m[4] + m[8] * m[8]
        return D3((0..2).sumOf { m[it * 4] * v[it] } / kk, (0..2).sumOf { m[it * 4 + 1] * v[it] } / kk, (0..2).sumOf { m[it * 4 + 2] * v[it] } / kk)
    }

    /**
     * Where the frame shape [id] lives in (its parent group's) lies in the design: row-major 4 x 4, turn, flip, move and
     * the scaled groups' even scale ([scaleOf]). The identity for a top-level shape; a repeated group counts as copy
     * [copy] of its id, else its first.
     */
    fun parentFrame(id: Int, copy: Map<Int, Int> = emptyMap()): DoubleArray = pathTo(id).dropLast(1).fold(translation(D3())) { acc, g ->
        val r = resolved(g)
        val c = copies(r).let { it.getOrNull(copy[g.id] ?: 0) ?: it.first() }
        mul(acc, mul(mul(c, placement(r)), scaling(scaleOf(r))))
    }

    /**
     * After shape [id] changed (from [before]): each group holding it, innermost first, whose height changed moved so
     * its children stay where they were. A group turns and flips about its middle (half its height): a taller group
     * would otherwise swing its turned children. Returns the new pos of each group that has to move.
     */
    fun groupShifts(before: ShapeDesign, id: Int): List<Pair<Int, D3>> {
        var d = this
        val out = ArrayList<Pair<Int, D3>>()
        for (g in pathTo(id).dropLast(1).reversed()) {
            val old = before.find(g.id) ?: continue
            val now = d.find(g.id) ?: continue
            val k = (d.height(now) - before.height(old)) / 2
            if (abs(k) < 1e-9) continue
            val pos = d.pos(now) + d.heldShift(now, k)
            if ((0..2).all { abs(pos[it] - pos(now)[it]) < 1e-9 }) continue
            out += g.id to pos
            d = d.update(g.id) { it.copy(pos = pos) }
        }
        return out
    }

    /** How far turned / flipped group [g] moves so its children stay put when its middle rises by [k]: p' = p + (R F - I) (0, 0, k). */
    private fun heldShift(g: Shape, k: Double): D3 {
        // x -> p + h/2 + R F (x - h/2) stays put for k = (h' - h) / 2.
        val m = matrix(rot(g))
        val fz = if (g.mirror.z != 0.0) -1.0 else 1.0
        return D3(m[0][2] * fz * k, m[1][2] * fz * k, m[2][2] * fz * k - k)
    }

    /**
     * After any number of shapes changed (from [before], a slider several of them follow): every group, innermost first, whose
     * children got taller or lower moved so the other children stay where they were ([groupShifts] does the groups of one
     * shape). A group's own scale is no such change, and an axis of its position that follows a slider stays on the slider.
     * The groups in [except] are left alone.
     */
    fun childrenHeld(before: ShapeDesign, except: Set<Int> = emptySet()): ShapeDesign {
        var d = this
        fun hold(s: Shape) {
            if (!s.isGroup) return
            s.children.forEach(::hold)
            val old = before.find(s.id)
            val now = d.find(s.id)
            if (s.id in except || old == null || now == null) return
            val k = (d.height(now) / d.scaleOf(now) - before.height(old) / before.scaleOf(old)) * d.scaleOf(now) / 2
            if (abs(k) < 1e-9) return
            val shift = d.heldShift(now, k)
            val pos = (0..2).fold(now.pos) { p, i -> if (now.bind["pos.${"xyz"[i]}"]?.let { d.dim(it) } != null) p else p.with(i, p[i] + shift[i]) }
            d = d.update(s.id) { it.copy(pos = pos) }
        }
        shapes.forEach(::hold)
        return d
    }

    // --- Push / pull ------------------------------------------------------------------------------------

    /**
     * MESH shape [id] with face ops [faces]: its bounds grow to hold the pushes at the same scale, and its box moves so
     * the model's untouched parts stay where they are (turned and mirrored too).
     */
    fun withFaces(id: Int, faces: List<FaceOp>): ShapeDesign = update(id) { s ->
        if (s.kind != Shape.Kind.MESH) return@update s
        val old = Shape.MESH_BOUNDS.map { s.x(it, 0.0) }
        val file = Shape.FILE_BOUNDS.map { s.extra[it] }.takeIf { b -> b.all { it != null } }?.map { it!! } ?: old
        val nb = FaceOps.bounds(file, faces)
        val sz = size(s)
        fun ext(b: List<Double>, i: Int) = max(0.01, b[i + 3] - b[i])
        val k = D3(sz.x / ext(old, 0), sz.y / ext(old, 1), sz.z / ext(old, 2))
        val size = D3(k.x * ext(nb, 0), k.y * ext(nb, 1), k.z * ext(nb, 2))
        // A file point p sits at R(k (p - c) - h / 2) + pos + h / 2 (c = bounds' bottom centre, R = turn x flip): solve pos.
        val shift = D3(k.x * ((nb[0] + nb[3]) - (old[0] + old[3])) / 2, k.y * ((nb[1] + nb[4]) - (old[1] + old[4])) / 2,
            k.z * (nb[2] - old[2]) + (size.z - sz.z) / 2)
        val pos = pos(s) + D3(0.0, 0.0, (sz.z - size.z) / 2) + rotate(flip(shift, s.mirror), rot(s))
        val extra = s.extra - Shape.MESH_BOUNDS.toSet() - Shape.FILE_BOUNDS.toSet() + Shape.MESH_BOUNDS.zip(nb) +
            (if (faces.isEmpty()) emptyList() else Shape.FILE_BOUNDS.zip(file))
        fun moved(a: D3, b: D3, f: String) = (0..2).filter { abs(a[it] - b[it]) > 1e-9 }.map { "$f.${"xyz"[it]}" }
        s.copy(faces = faces, size = size, pos = pos, extra = extra, bind = s.bind - (moved(sz, size, "size") + moved(pos(s), pos, "pos")).toSet())
    }

    /** MESH shape [s]'s file point [p] in its parent's frame (copies aside). */
    fun meshToParent(s: Shape, p: D3): D3 {
        val r = resolved(s)
        val b = Shape.MESH_BOUNDS.map { r.x(it, 0.0) }
        val k = D3(r.size.x / max(0.01, b[3] - b[0]), r.size.y / max(0.01, b[4] - b[1]), r.size.z / max(0.01, b[5] - b[2]))
        val l = D3(k.x * (p.x - (b[0] + b[3]) / 2), k.y * (p.y - (b[1] + b[4]) / 2), k.z * (p.z - b[2]))
        val m = placement(r)
        return D3((0..2).sumOf { m[it] * l[it] } + m[3], (0..2).sumOf { m[4 + it] * l[it] } + m[7], (0..2).sumOf { m[8 + it] * l[it] } + m[11])
    }

    /** The inverse of [meshToParent]: point [q] in [s]'s parent frame as a point of its model file. */
    fun parentToMesh(s: Shape, q: D3): D3 {
        val r = resolved(s)
        val b = Shape.MESH_BOUNDS.map { r.x(it, 0.0) }
        val l = inverse(placement(r), q)
        return D3(l.x * max(0.01, b[3] - b[0]) / r.size.x + (b[0] + b[3]) / 2, l.y * max(0.01, b[4] - b[1]) / r.size.y + (b[1] + b[4]) / 2,
            l.z * max(0.01, b[5] - b[2]) / r.size.z + b[2])
    }

    /**
     * Design point [p] as a point of MESH shape [id]'s model file, in the copies [copy] of its groups and of itself (as
     * [hitAt] gives them; else the first). Null when [id] is gone.
     */
    fun designToMesh(id: Int, p: D3, copy: Map<Int, Int> = emptyMap()): D3? {
        val s = find(id)?.let(::resolved) ?: return null
        val m = parentFrame(id, copy)
        // The frame's turn and flip are orthonormal, times an even scale k: the inverse is the transpose over k squared.
        val kk = m[0] * m[0] + m[4] * m[4] + m[8] * m[8]
        val d = D3(p.x - m[3], p.y - m[7], p.z - m[11])
        val q = D3((0..2).sumOf { m[it * 4] * d[it] } / kk, (0..2).sumOf { m[it * 4 + 1] * d[it] } / kk, (0..2).sumOf { m[it * 4 + 2] * d[it] } / kk)
        return parentToMesh(s, inverse(copies(s).let { it.getOrNull(copy[id] ?: 0) ?: it.first() }, q))
    }

    /** The inverse of [designToMesh]: MESH shape [id]'s file point [p] in the design. */
    fun meshToDesign(id: Int, p: D3, copy: Map<Int, Int> = emptyMap()): D3? {
        val s = find(id)?.let(::resolved) ?: return null
        val c = copies(s).let { it.getOrNull(copy[id] ?: 0) ?: it.first() }
        return transform(parentFrame(id, copy), transform(c, meshToParent(s, p)))
    }

    /** Design point [p] in [piece]'s own frame: the frame its rendered mesh is in (its shape's box, before the placement). */
    fun toPiece(piece: Piece, p: D3): D3 = inverse(piece.matrix.toDoubleArray(), p)

    /** The inverse of [toPiece]. */
    fun fromPiece(piece: Piece, l: D3): D3 = transform(piece.matrix.toDoubleArray(), l)

    /**
     * Push / pull on a top-level shape that is not a MESH (a box, a sketch's extrusion, ...): the side of shape [id]'s box
     * that flat face [op] (in the shape's own frame, [toPiece]) lies on, as axis * 2 + 1 for the + side (+ 0 for the - side),
     * or null when the face is not on a side of the box (a slope, a step) or [id] is a group or a MESH.
     */
    fun boxSide(id: Int, op: FaceOp, tol: Double = 0.05): Int? {
        val s = shapes.firstOrNull { it.id == id }?.takeIf { !it.isGroup && it.kind != Shape.Kind.MESH } ?: return null
        val sz = size(s)
        val axis = (0..2).firstOrNull { abs(abs(op.normal[it]) - 1.0) < 1e-3 } ?: return null
        val plus = op.normal[axis] > 0
        // The box: x and y about the middle, z from 0 (the bottom) up ([hitAt] uses the same).
        val bound = if (axis == 2) (if (plus) sz.z else 0.0) else (if (plus) 0.5 else -0.5) * sz[axis]
        return if (abs(op.origin[axis] - bound) < tol) axis * 2 + (if (plus) 1 else 0) else null
    }

    /**
     * Push / pull on box side [side] ([boxSide]) of top-level shape [id]: the box grows [delta] mm out of that side (shrinks
     * when < 0, down to 0.5 mm) and the opposite side stays where it is (turned and flipped too). The new size and pos, and
     * the growth made; null when [id] is gone.
     */
    fun sidePushed(id: Int, side: Int, delta: Double): Triple<D3, D3, Double>? {
        val s = shapes.firstOrNull { it.id == id }?.let(::resolved) ?: return null
        val axis = side / 2
        val plus = side % 2 == 1
        val g = max(delta, 0.5 - s.size[axis])
        val size = s.size.with(axis, s.size[axis] + g)
        fun turned(v: D3) = rotate(flip(v, s.mirror), s.rot)
        val pos = if (axis < 2) s.pos + turned(D3().with(axis, if (plus) g / 2 else -g / 2))
        else {
            // The shape turns about its middle (half its height): solve pos so the side that stays doesn't move.
            val c = D3(0.0, 0.0, -g / 2)
            if (plus) s.pos + c - turned(c) else s.pos + c + turned(c)
        }
        return Triple(size, pos, g)
    }

    /** Point [p] through row-major 4 x 4 [m]. */
    private fun transform(m: DoubleArray, p: D3) =
        D3((0..2).sumOf { m[it] * p[it] } + m[3], (0..2).sumOf { m[4 + it] * p[it] } + m[7], (0..2).sumOf { m[8 + it] * p[it] } + m[11])

    /** Point [p] through the inverse of rigid row-major 4 x 4 [m] (turn, flip and move only). */
    private fun inverse(m: DoubleArray, p: D3): D3 {
        val d = D3(p.x - m[3], p.y - m[7], p.z - m[11])
        return D3((0..2).sumOf { m[it * 4] * d[it] }, (0..2).sumOf { m[it * 4 + 1] * d[it] }, (0..2).sumOf { m[it * 4 + 2] * d[it] })
    }

    /** [s] with the fields bound to a dimension set to its value and no bindings left (children too). */
    private fun resolved(s: Shape): Shape = s.copy(
        size = size(s), pos = pos(s), rot = rot(s),
        extra = s.extra + s.bind.filter { (field, d) -> '.' !in field && dim(d) != null }.mapValues { dim(it.value)!!.value },
        bind = emptyMap(), children = s.children.map(::resolved),
    )

    /** Where [shape] (resolved) puts its own frame in its parent's, as [shape] writes it: turned and flipped about its middle. */
    private fun placement(s: Shape): DoubleArray {
        val h = height(s)
        val p = s.pos
        val m = matrix(s.rot)
        val f = D3(if (s.mirror.x != 0.0) -1.0 else 1.0, if (s.mirror.y != 0.0) -1.0 else 1.0, if (s.mirror.z != 0.0) -1.0 else 1.0)
        val turn = DoubleArray(16).also { r ->
            for (i in 0..2) for (j in 0..2) r[i * 4 + j] = m[i][j] * f[j]
            r[15] = 1.0
        }
        return mul(mul(translation(D3(p.x, p.y, p.z + h / 2)), turn), translation(D3(0.0, 0.0, -h / 2)))
    }

    /** The transforms of [s]'s copies (just the identity without a repeat), as [shape] writes them. */
    private fun copies(s: Shape): List<DoubleArray> {
        val r = s.repeat?.takeIf { it.count > 1 } ?: return listOf(translation(D3()))
        return (0 until r.count).map { i ->
            if (!r.circular) translation(D3(r.step.x * i, r.step.y * i, r.step.z * i))
            else {
                val m = matrix(D3(0.0, 0.0, r.angleStep * i))
                val turn = DoubleArray(16).also { t -> for (a in 0..2) for (b in 0..2) t[a * 4 + b] = m[a][b]; t[15] = 1.0 }
                mul(mul(translation(D3(r.center.x, r.center.y, 0.0)), turn), translation(D3(-r.center.x, -r.center.y, 0.0)))
            }
        }
    }

    /** [hull]: the solids are wrapped in one hull() (a group's Hull option); its holes still cut the hull. */
    private fun group(out: StringBuilder, kids: List<Shape>, indent: String, hull: Boolean = false) {
        val solids = kids.filter { !it.hole }
        val holes = kids.filter { it.hole }
        if (holes.isEmpty() && !hull) { solids.forEach { shape(out, it, indent) }; return }
        val inner = if (holes.isEmpty()) indent else "$indent    "
        if (holes.isNotEmpty()) out.appendLine("${indent}difference() {")
        if (solids.size == 1 && !hull) shape(out, solids[0], inner)
        else {
            out.appendLine("$inner${if (hull) "hull" else "union"}() {")
            solids.forEach { shape(out, it, "$inner    ") }
            out.appendLine("$inner}")
        }
        holes.forEach { shape(out, it, inner) }
        if (holes.isNotEmpty()) out.appendLine("$indent}")
    }

    private fun shape(out: StringBuilder, s: Shape, indent: String) {
        out.appendLine("$indent// ${s.name.replace('\n', ' ')}${if (s.hole) " (hole)" else ""}")
        var ind = indent
        s.repeat?.takeIf { it.count > 1 }?.let { r ->
            if (r.circular) {
                val c = r.center
                out.appendLine("${ind}for (i = [0 : ${r.count - 1}]) translate([${n(c.x)}, ${n(c.y)}, 0]) rotate([0, 0, i * ${n(r.angleStep)}]) translate([${n(-c.x)}, ${n(-c.y)}, 0])")
            } else {
                out.appendLine("${ind}for (i = [0 : ${r.count - 1}]) translate(i * [${n(r.step.x)}, ${n(r.step.y)}, ${n(r.step.z)}])")
            }
            ind += "    "
        }
        // A group's scale: a factor, or "<slider> / 100" when bound (its height then follows the slider in the code too).
        val k = if (!s.isGroup) null else f(s, Shape.SCALE, s.x(Shape.SCALE, 100.0)).let { v ->
            val num = v.toDoubleOrNull()
            if (num == null) "$v / 100" else if (num == 100.0) null else factor(max(0.01, num / 100))
        }
        val h = if (!s.isGroup) f(s, "size.z", s.size.z)
            else if (k != null && k.toDoubleOrNull() == null) "${n(height(s) / scaleOf(s))} * $k" else n(height(s))
        val rotated = s.rot != D3() || s.bind.keys.any { it.startsWith("rot.") }
        val pivot = rotated || s.mirror.z != 0.0
        out.append("${ind}translate([${f(s, "pos.x", s.pos.x)}, ${f(s, "pos.y", s.pos.y)}, ${f(s, "pos.z", s.pos.z)}${if (pivot) " + $h / 2" else ""}])")
        if (rotated) out.append(" rotate([${f(s, "rot.x", s.rot.x)}, ${f(s, "rot.y", s.rot.y)}, ${f(s, "rot.z", s.rot.z)}])")
        if (s.mirror.x != 0.0) out.append(" mirror([1, 0, 0])")
        if (s.mirror.y != 0.0) out.append(" mirror([0, 1, 0])")
        if (s.mirror.z != 0.0) out.append(" mirror([0, 0, 1])")
        if (pivot) out.append(" translate([0, 0, -${if (' ' in h) "($h)" else h} / 2])")
        if (k != null) out.append(" scale($k)")
        if (s.isGroup) {
            out.appendLine(" {")
            group(out, s.children, "$ind    ", s.x(Shape.HULL, 0.0) != 0.0)
            out.appendLine("$ind}")
        } else {
            out.appendLine()
            out.appendLine("$ind    ${body(s)}")
        }
    }

    /** A solid's code: its primitive, edges rounded / chamfered and hollowed when asked. */
    private fun body(s: Shape): String {
        val w = f(s, "size.x", s.size.x)
        val d = f(s, "size.y", s.size.y)
        val h = f(s, "size.z", s.size.z)
        val sketch = s.kind == Shape.Kind.SKETCH
        val revolve = sketch && s.x(Shape.REVOLVE, 0.0) != 0.0
        // A ball edge grows the shrunk shape back by twice its radius: more than half the smallest side would overgrow the box.
        val e = f(s, Shape.EDGE, s.x(Shape.EDGE, 0.0)).takeIf { s.kind in Shape.EDGED && value(s, Shape.EDGE, s.x(Shape.EDGE, 0.0)) > 0 }
            ?.let { if (sketch) it else clampEdge(it, w, d, h) }
        val chamfer = s.x(Shape.CHAMFER, 0.0) != 0.0
        val t = f(s, Shape.SHELL, s.x(Shape.SHELL, 0.0)).takeIf { s.kind in Shape.SHELLED && !revolve && value(s, Shape.SHELL, s.x(Shape.SHELL, 0.0)) > 0 }
        // A sketch rounds its outline in 2D; other shapes are shrunk by the edge and grown back with a ball (or a
        // double pyramid for a chamfer), exact for boxes and cylinders, close for the others.
        fun solid(w: String, d: String, h: String, inset: String?, e: String?): String =
            if (e == null || sketch) primitive(s, w, d, h, e, chamfer, inset)
            else {
                val tool = if (chamfer) "hull() { cylinder(h = $e, r1 = $e, r2 = 0, \$fn = 4); mirror([0, 0, 1]) cylinder(h = $e, r1 = $e, r2 = 0, \$fn = 4); }"
                else "sphere(r = $e, \$fn = sides(2 * $e));"
                "translate([0, 0, $e]) minkowski() { ${primitive(s, minus(w, e, 2.0), minus(d, e, 2.0), minus(h, e, 2.0))} $tool }"
            }
        if (t == null) return solid(w, d, h, null, e)
        // The cavity: the same shape smaller by the wall (a sketch's outline inset by it), open top reaching past the top.
        // Its edges are smaller by the wall (a chamfer by (2 - sqrt 2) x wall) so the wall stays even round them.
        val open = s.x(Shape.OPEN, 0.0) != 0.0
        if (sketch) return "difference() { ${solid(w, d, h, null, e)} translate([0, 0, $t]) " +
            "${solid(w, d, if (open) minus(h, t, 1.0, 0.01) else minus(h, t, 2.0), t, e)} }"
        val cw = minus(w, t, 2.0)
        val cd = minus(d, t, 2.0)
        // Clamped to the cavity too: a chamfer's inner edge shrinks by less than the wall.
        val ie = e?.let { edge(it, t, if (chamfer) 2 - sqrt(2.0) else 1.0) }?.let { clampEdge(it, cw, cd, minus(h, t, 2.0)) }
        // A round or pointed top can't be reached past: the closed cavity is carried straight up from its middle instead,
        // the column as wide as the cavity is there (a sphere's widest, a dome's at sqrt(3) / 2, a cone's and pyramid's half).
        val waist = if (!open) null else when (s.kind) {
            Shape.Kind.SPHERE -> 1.0
            Shape.Kind.DOME -> sqrt(0.75)
            Shape.Kind.CONE -> 0.5.takeIf { s.x(Shape.TOP, 0.0) <= 0.0 }
            Shape.Kind.PYRAMID -> 0.5
            else -> null
        }
        if (waist != null) {
            val ch = minus(h, t, 2.0)
            val mid = times(ch, 0.5)
            val kw = times(cw, waist)
            val kd = times(cd, waist)
            val column = if (s.kind == Shape.Kind.PYRAMID) "translate([${neg(times(kw, 0.5))}, ${neg(times(kd, 0.5))}, $mid]) cube([$kw, $kd, $h]);"
            else {
                val sides = s.x(Shape.SIDES, 0.0).toInt()
                val fn = if (s.kind == Shape.Kind.CONE && sides >= 3) "$sides" else if (s.kind == Shape.Kind.CONE) "sides(max($cw, $cd))"
                    else "sides(max($cw, $cd, $ch))"
                "translate([0, 0, $mid]) scale([$kw, $kd, 1]) cylinder(h = $h, d = 1, \$fn = $fn);"
            }
            return "difference() { ${solid(w, d, h, null, e)} translate([0, 0, $t]) union() { ${solid(cw, cd, ch, null, ie)} $column } }"
        }
        // An open top's cavity reaches past the top by its own edge (a rounded box's by its radius), so its rounded rim
        // doesn't leave a lip.
        val rim = ie ?: if (s.kind == Shape.Kind.ROUNDED_BOX) f(s, Shape.RADIUS, s.x(Shape.RADIUS, 2.0)) else null
        val ih = if (open) minus(h, t, 1.0, 0.01).let { if (rim == null) it else plus(it, rim) } else minus(h, t, 2.0)
        return "difference() { ${solid(w, d, h, null, e)} translate([0, 0, $t]) ${solid(cw, cd, ih, null, ie)} }"
    }

    /** A group's scale factor in code: [n]'s 0.001 is 4 % off at 1.25 %. */
    private fun factor(k: Double) = if (k < 1) FaceOps.fine(k) else n(k)

    /** [a] x [k]: a number when [a] is one, else an expression. */
    private fun times(a: String, k: Double): String = a.toDoubleOrNull()?.let { n(it * k) } ?: if (k == 1.0) a else "$a * ${n(k)}"

    /** -[a]: a number when [a] is one, else an expression. */
    private fun neg(a: String): String = a.toDoubleOrNull()?.let { n(-it) } ?: "-($a)"

    /**
     * Edge [e] of a [w] x [d] x [h] shape at most half its smallest side (less a hair, so something is left to grow
     * back), and at least 0.01: a number when all are numbers, else an expression.
     */
    private fun clampEdge(e: String, w: String, d: String, h: String): String {
        val v = listOf(e, w, d, h).map { it.toDoubleOrNull() ?: return "max(0.01, min($e, min($w, $d, $h) / 2 - 0.01))" }
        return n(max(0.01, min(v[0], min(v[1], min(v[2], v[3])) / 2 - 0.01)))
    }

    /** The edge [e] less [k] x [t]; null (sharp) when that leaves nothing, an expression when either is a slider. */
    private fun edge(e: String, t: String, k: Double): String? {
        val x = e.toDoubleOrNull()
        val y = t.toDoubleOrNull()
        return if (x != null && y != null) (x - k * y).takeIf { it > 0.01 }?.let(::n)
        else "max(0.01, $e - ${n(k)} * $t)"
    }

    private fun plus(a: String, b: String): String {
        val x = a.toDoubleOrNull()
        val y = b.toDoubleOrNull()
        return if (x != null && y != null) n(x + y) else "$a + $b"
    }

    /** [a] - [k] * [b] + [add], at least 0.01: a number when both are numbers, else an expression. */
    private fun minus(a: String, b: String, k: Double, add: Double = 0.0): String {
        val x = a.toDoubleOrNull()
        val y = b.toDoubleOrNull()
        return if (x != null && y != null) n(max(0.01, x - k * y + add))
        else "max(0.01, $a - ${n(k)} * $b${if (add != 0.0) " + ${n(add)}" else ""})"
    }

    /**
     * The primitive centred on x / y, standing on z = 0, filling a [w] x [d] x [h] box. A sketch also rounds
     * (or chamfers) its outline's corners by [edge] and insets the outline by [inset].
     */
    private fun primitive(s: Shape, w: String, d: String, h: String, edge: String? = null, chamfer: Boolean = false,
                          inset: String? = null): String {
        val sides = s.x(Shape.SIDES, 0.0).toInt()
        val fn = if (sides >= 3) ", \$fn = $sides" else ", \$fn = sides(max($w, $d))"
        val round = "\$fn = sides(max($w, $d, $h))"
        return when (s.kind) {
            Shape.Kind.BOX -> "translate([-$w / 2, -$d / 2, 0]) cube([$w, $d, $h]);"
            Shape.Kind.ROUNDED_BOX -> "rounded_box([$w, $d, $h], ${f(s, Shape.RADIUS, s.x(Shape.RADIUS, 2.0))});"
            Shape.Kind.CYLINDER, Shape.Kind.PRISM -> "scale([$w, $d, $h]) cylinder(h = 1, d = 1$fn);"
            Shape.Kind.CONE -> "scale([$w, $d, $h]) cylinder(h = 1, d1 = 1, d2 = ${n(s.x(Shape.TOP, 0.0).coerceIn(0.0, 1.0))}$fn);"
            Shape.Kind.PYRAMID -> "scale([$w, $d, $h]) rotate([0, 0, 45]) cylinder(h = 1, d1 = sqrt(2), d2 = 0, \$fn = 4);"
            Shape.Kind.SPHERE -> "translate([0, 0, $h / 2]) scale([$w, $d, $h]) sphere(d = 1, $round);"
            Shape.Kind.DOME -> "scale([$w / 2, $d / 2, $h]) intersection() { sphere(r = 1, $round); translate([-1, -1, 0]) cube([2, 2, 1]); }"
            Shape.Kind.TORUS -> {
                val t = f(s, Shape.TUBE, s.x(Shape.TUBE, 5.0))
                "scale([1, $d / $w, 1]) rotate_extrude(\$fn = sides($w)) translate([($w - min($t, $w / 2)) / 2, $h / 2]) scale([min($t, $w / 2) / 2, $h / 2]) circle(r = 1, \$fn = sides(max(min($t, $w / 2), $h)));"
            }
            Shape.Kind.TUBE -> {
                val t = f(s, Shape.WALL, s.x(Shape.WALL, 2.0))
                "difference() { scale([$w, $d, 1]) cylinder(h = $h, d = 1$fn); translate([0, 0, -0.01]) " +
                    "scale([max(0.01, $w - 2 * $t), max(0.01, $d - 2 * $t), 1]) cylinder(h = $h + 0.02, d = 1$fn); }"
            }
            Shape.Kind.WEDGE -> "scale([$w, $d, $h]) rotate([90, 0, 0]) linear_extrude(1, center = true) polygon([[-0.5, 0], [0.5, 0], [-0.5, 1]]);"
            // Placeholders are empty statements (";"), so a transform in front of them still has its child.
            Shape.Kind.TEXT -> if (s.text.isBlank()) "; // (no text)" else
                "resize([$w, $d, $h]) ${textBody(s.text)}"
            Shape.Kind.SKETCH -> sketch(s, w, d, h, edge, chamfer, inset)
            Shape.Kind.MESH -> {
                val b = Shape.MESH_BOUNDS.map { s.x(it, 0.0) }
                if (s.file.isBlank()) "; // (no model file)"
                else {
                    val e = D3(max(0.01, b[3] - b[0]), max(0.01, b[4] - b[1]), max(0.01, b[5] - b[2]))
                    // A model in metres or inches is a few hundredths across: 0.0254 written as 0.025 made it 1.6 % too big.
                    fun c(i: Int, v: Double) = if (e[i] < 1) FaceOps.fine(v) else n(v)
                    "scale([$w / ${c(0, e.x)}, $d / ${c(1, e.y)}, $h / ${c(2, e.z)}]) " +
                        "translate([${c(0, -(b[0] + b[3]) / 2)}, ${c(1, -(b[1] + b[4]) / 2)}, ${c(2, -b[2])}]) " +
                        FaceOps.scad("import(${quote(s.file)}, convexity = 10);", s.faces)
                }
            }
            Shape.Kind.GROUP -> ""
        }
    }

    /**
     * A sketch extruded up [h] (its outline scaled to [w] x [d]), or revolved about Z (profile x = radius, y = height).
     * Corners are rounded / chamfered by [edge] and the outline inset by [inset] after scaling, so both are in mm.
     */
    private fun sketch(s: Shape, w: String, d: String, h: String, edge: String?, chamfer: Boolean, inset: String?): String {
        // Block comments: a hollow sketch puts this inside a one-line difference() { ... }, which a // would cut short.
        val sk = s.sketch ?: return "; /* (no sketch) */"
        val (lo, hi) = sk.bounds() ?: return "; /* (empty sketch) */"
        fun mods(code: String): String {
            var c = code
            // Convex corners rounded by offset(r) after a shrink, concave ones by a grow first; a chamfer cuts convex ones.
            if (edge != null) c = if (chamfer) "offset(delta = $edge, chamfer = true) offset(delta = -$edge) $c"
            else "offset(r = $edge) offset(delta = -$edge) offset(r = -$edge) offset(delta = $edge) $c"
            if (inset != null) c = "offset(delta = -$inset) $c"
            return c
        }
        if (s.x(Shape.REVOLVE, 0.0) != 0.0) {
            val r = max(0.01, hi.x)
            val nh = max(0.01, hi.y - lo.y)
            if (coiled(s)) {
                // A polyhedron per outline (no 2D offset reaches it, so no rounded corners or inset here), holes cut.
                val angle = value(s, Shape.ANGLE, s.x(Shape.ANGLE, 360.0)).coerceIn(1.0, Shape.MAX_COIL)
                fun coil(l: Loop): String {
                    val p = l.polygon().map { P2(it.x, it.y - lo.y) }.let { if (Sketch.area(it) < 0) it.reversed() else it }
                    return "coil(${p.joinToString(", ", "[", "]") { "[${n(it.x)}, ${n(it.y)}]" }}, $w / ${n(2 * r)}, $h / ${n(nh)}, $h, " +
                        "${n(angle)}, ${f(s, Shape.PITCH, s.x(Shape.PITCH, 0.0))}, sides(max($w, $d)));"
                }
                val solids = sk.loops.filter { !it.hole && it.pts.size >= 2 }.map(::coil)
                val holes = sk.loops.filter { it.hole && it.pts.size >= 2 }.map(::coil)
                if (solids.isEmpty()) return "cube(0.01);"
                val joined = if (solids.size == 1) solids[0] else "union() { ${solids.joinToString(" ")} }"
                return "scale([1, $d / $w, 1]) " + if (holes.isEmpty()) joined else "difference() { $joined ${holes.joinToString(" ")} }"
            }
            val angle = value(s, Shape.ANGLE, s.x(Shape.ANGLE, 360.0)).coerceIn(1.0, 360.0)
            // The profile is scaled to the box before rounding, so the edge stays in mm; depth follows by a y scale.
            return "scale([1, $d / $w, 1]) rotate_extrude(${if (angle < 360.0) "angle = ${n(angle)}, " else ""}\$fn = sides(max($w, $d))) " +
                "intersection() { square([$w / 2 + 1, $h + 1]); ${mods("scale([$w / ${n(2 * r)}, $h / ${n(nh)}]) ${sk.toScad(P2(0.0, -lo.y))}")} }"
        }
        val top = s.x(Shape.TOP, 1.0).coerceAtLeast(0.0)
        val twist = if (value(s, Shape.TWIST, s.x(Shape.TWIST, 0.0)) != 0.0) ", twist = ${f(s, Shape.TWIST, s.x(Shape.TWIST, 0.0))}" else ""
        val c = (lo + hi) * 0.5
        // The drawing as a profile along the path (a polyhedron like the loft: no rounded corners or inset).
        swept(s)?.let { return it.toScad(w, d, h) }
        lofted(s)?.let { (bottom, upper) ->
            // Each solid outline lofts to the top one at its position (no 2D offset reaches it: no rounded corners or inset).
            val tw = f(s, Shape.TWIST, s.x(Shape.TWIST, 0.0))
            fun pts(p: List<P2>) = p.joinToString(", ", "[", "]") { "[${n(it.x - c.x)}, ${n(it.y - c.y)}]" }
            val sx = "$w / ${n(max(0.01, hi.x - lo.x))}"
            val sy = "$d / ${n(max(0.01, hi.y - lo.y))}"
            val parts = bottom.zip(upper) { a, b -> "loft(${pts(a)}, ${pts(b)}, $sx, $sy, $h, $tw, ${n(top)});" }
            val solid = if (parts.size == 1) parts[0] else "union() { ${parts.joinToString(" ")} }"
            // The base's holes don't loft: each is cut straight up (scaled and turned like the top), a little past both ends.
            val holes = sk.loops.filter { it.hole && it.pts.size >= 2 }.map { it.polygon() }.filter { it.size >= 3 }.map {
                "translate([0, 0, -0.01]) linear_extrude($h + 0.02${if (top != 1.0) ", scale = ${n(top)}" else ""}$twist) " +
                    "scale([$sx, $sy]) polygon(${pts(it)});"
            }
            return if (holes.isEmpty()) solid else "difference() { $solid ${holes.joinToString(" ")} }"
        }
        return "linear_extrude($h${if (top != 1.0) ", scale = ${n(top)}" else ""}$twist) " +
            mods("scale([$w / ${n(max(0.01, hi.x - lo.x))}, $d / ${n(max(0.01, hi.y - lo.y))}]) ${sk.toScad(P2(-c.x, -c.y))}")
    }

    /** A field's code: the bound dimension's name, else the number. */
    private fun f(s: Shape, field: String, raw: Double) = s.bind[field]?.takeIf { dim(it) != null } ?: n(raw)

    companion object {
        private fun quote(t: String) = "\"" + t.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\""

        /** A text shape's code before it is resized to its box: the text at OpenSCAD's size 10, centred on x / y, extruded 1 mm. */
        fun textBody(t: String) = "linear_extrude(1) text(${quote(t)}, size = 10, halign = \"center\", valign = \"center\");"

        /** Starts a Blend joins piece's code ([blendCode]) instead of OpenSCAD. */
        const val BLEND_TAG = "// blend joins\n"

        fun decode(json: String?): ShapeDesign? = runCatching { of(JSONObject(json ?: return null)) }.getOrNull()

        fun of(o: JSONObject) = ShapeDesign(
            shapes = o.optJSONArray("shapes")?.let { a -> (0 until a.length()).map { Shape.of(a.getJSONObject(it)) } } ?: emptyList(),
            dims = o.optJSONArray("dims")?.let { a -> (0 until a.length()).map { Dim.of(a.getJSONObject(it)) } } ?: emptyList(),
            nextId = o.optInt("nextId", 1),
        ).let { d -> d.copy(nextId = max(d.nextId, (d.shapes.flatMap { it.all().toList() }.maxOfOrNull { it.id } ?: 0) + 1)) }

        /** Rounded to 0.001, no trailing zeros ("20", "2.5", "-0.125"). */
        fun n(v: Double): String {
            val r = Math.round(v * 1000.0) / 1000.0
            return if (r == Math.rint(r) && kotlin.math.abs(r) < 1e15) r.toLong().toString()
            else java.math.BigDecimal.valueOf(r).stripTrailingZeros().toPlainString()
        }

        /** OpenSCAD's rotate([a, b, c]): about X, then Y, then Z. */
        fun rotate(p: D3, deg: D3): D3 {
            var (x, y, z) = Triple(p.x, p.y, p.z)
            if (deg.x != 0.0) { val a = Math.toRadians(deg.x); val c = cos(a); val s = sin(a); val ny = y * c - z * s; z = y * s + z * c; y = ny }
            if (deg.y != 0.0) { val a = Math.toRadians(deg.y); val c = cos(a); val s = sin(a); val nx = x * c + z * s; z = -x * s + z * c; x = nx }
            if (deg.z != 0.0) { val a = Math.toRadians(deg.z); val c = cos(a); val s = sin(a); val nx = x * c - y * s; y = x * s + y * c; x = nx }
            return D3(x, y, z)
        }

        /** [p] through OpenSCAD's mirror() of the axes set in [m]. */
        /** A row-major 4 x 4 translation by [d]. */
        fun translation(d: D3) = DoubleArray(16).also { t -> t[0] = 1.0; t[5] = 1.0; t[10] = 1.0; t[15] = 1.0; t[3] = d.x; t[7] = d.y; t[11] = d.z }

        /** A row-major 4 x 4 even scale by [k]. */
        fun scaling(k: Double) = DoubleArray(16).also { t -> t[0] = k; t[5] = k; t[10] = k; t[15] = 1.0 }

        /** [a] x [b], both row-major 4 x 4. */
        fun mul(a: DoubleArray, b: DoubleArray) = DoubleArray(16) { k ->
            val i = k / 4
            val j = k % 4
            (0..3).sumOf { a[i * 4 + it] * b[it * 4 + j] }
        }

        fun flip(p: D3, m: D3) = D3(if (m.x != 0.0) -p.x else p.x, if (m.y != 0.0) -p.y else p.y, if (m.z != 0.0) -p.z else p.z)

        /** rotate([a, b, c]) as a row-major matrix (Rz * Ry * Rx). */
        fun matrix(deg: D3): Array<DoubleArray> {
            val ex = rotate(D3(1.0, 0.0, 0.0), deg)
            val ey = rotate(D3(0.0, 1.0, 0.0), deg)
            val ez = rotate(D3(0.0, 0.0, 1.0), deg)
            return Array(3) { i -> doubleArrayOf(ex[i], ey[i], ez[i]) }
        }

        /** The rotate([a, b, c]) angles of rotation matrix [m], each in -180..180. */
        fun angles(m: Array<DoubleArray>): D3 {
            val sy = -m[2][0].coerceIn(-1.0, 1.0)
            val b = Math.asin(sy)
            // Gimbal lock (b = ±90°): only a - c (or a + c) counts; put it all in c.
            val (a, c) = if (kotlin.math.abs(sy) > 1 - 1e-9) 0.0 to kotlin.math.atan2(-m[0][1], m[1][1])
                else kotlin.math.atan2(m[2][1], m[2][2]) to kotlin.math.atan2(m[1][0], m[0][0])
            fun deg(r: Double) = Math.round(Math.toDegrees(r) * 1e6) / 1e6 + 0.0
            return D3(deg(a), deg(b), deg(c))
        }

        /**
         * Sketch shape [s] with the drawing [sketch]: its box takes the drawing's size, 1:1 (or, with
         * [keepScale], at the box's current scale), and the unchanged part of the drawing stays in place. [rot]: the turn it
         * has now ([ShapeDesign.rot]); its own is out of date when a slider drives it.
         */
        fun fitSketch(s: Shape, sketch: Sketch, keepScale: Boolean = false, rot: D3 = s.rot): Shape {
            val (lo, hi) = sketch.bounds() ?: return s.copy(sketch = sketch)
            val old = s.sketch?.bounds()
            val revolve = s.x(Shape.REVOLVE, 0.0) != 0.0
            // A sweep's box is the swept solid's, 1:1.
            if (!revolve) s.path?.let { Sweep.of(sketch, it) }?.let { return s.copy(sketch = sketch, size = it.size) }
            fun box(lo: P2, hi: P2) = if (revolve) D3(2 * max(0.5, hi.x), 2 * max(0.5, hi.x), max(0.5, hi.y - lo.y))
                else D3(max(0.5, hi.x - lo.x), max(0.5, hi.y - lo.y), s.size.z)
            val now = box(lo, hi)
            val k = if (keepScale && old != null) box(old.first, old.second).let { b -> D3(s.size.x / b.x, s.size.y / b.y, s.size.z / b.z) }
                else D3(1.0, 1.0, 1.0)
            if (revolve) return s.copy(sketch = sketch, size = D3(now.x * k.x, now.y * k.y, now.z * k.z))
            var pos = s.pos
            if (old != null) {
                // The box centre follows the drawing's centre, the way the shape is mirrored and turned.
                val shift = D3((lo.x + hi.x - old.first.x - old.second.x) / 2 * k.x, (lo.y + hi.y - old.first.y - old.second.y) / 2 * k.y, 0.0)
                pos += rotate(flip(shift, s.mirror), rot)
            }
            return s.copy(sketch = sketch, pos = pos, size = D3(now.x * k.x, now.y * k.y, s.size.z))
        }

        /** A new shape of [kind] with a default size, standing on the workplane at [at]. */
        fun create(kind: Shape.Kind, id: Int, name: String, at: D3 = D3()): Shape = when (kind) {
            Shape.Kind.TEXT -> Shape(id, kind, name, D3(40.0, 12.0, 3.0), at, text = "Text")
            Shape.Kind.TORUS -> Shape(id, kind, name, D3(30.0, 30.0, 8.0), at, extra = mapOf(Shape.TUBE to 8.0))
            Shape.Kind.TUBE -> Shape(id, kind, name, D3(20.0, 20.0, 20.0), at, extra = mapOf(Shape.WALL to 2.0))
            Shape.Kind.ROUNDED_BOX -> Shape(id, kind, name, D3(20.0, 20.0, 20.0), at, extra = mapOf(Shape.RADIUS to 3.0))
            Shape.Kind.PRISM -> Shape(id, kind, name, D3(20.0, 20.0, 20.0), at, extra = mapOf(Shape.SIDES to 6.0))
            Shape.Kind.CONE -> Shape(id, kind, name, D3(20.0, 20.0, 20.0), at, extra = mapOf(Shape.TOP to 0.0))
            Shape.Kind.DOME -> Shape(id, kind, name, D3(20.0, 20.0, 10.0), at)
            Shape.Kind.SKETCH -> Shape(id, kind, name, D3(20.0, 20.0, 10.0), at, sketch = Sketch.START)
            else -> Shape(id, kind, name, D3(20.0, 20.0, 20.0), at)
        }
    }
}
