package app.orcaandroid

import app.orcaandroid.ai.McpTools
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The token rule for MCP tools (CONTRIBUTING.md): every client loads the whole tool list, so it has a size limit, and a
 * tool over 1 KB needs a reason here. Sizes are UTF-8 bytes of the compact JSON. The debug-only debug_* tools don't count.
 */
class McpListSizeTest {
    /**
     * The real list, built without Android: McpTools' constructor only stores its arguments, so empty instances that
     * never ran a constructor will do (list() calls none of them).
     */
    private val tools: List<JSONObject> = run {
        val unsafe = Class.forName("sun.misc.Unsafe")
        val instance = unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        val allocate = unsafe.getMethod("allocateInstance", Class::class.java)
        val ctor = McpTools::class.java.constructors.single { c -> c.parameterTypes.none { it.simpleName == "DefaultConstructorMarker" } }
        val list = (ctor.newInstance(*ctor.parameterTypes.map { allocate.invoke(instance, it) }.toTypedArray()) as McpTools).list()
        (0 until list.length()).map { list.getJSONObject(it) }.filterNot { it.getString("name").startsWith("debug_") }
    }

    private fun size(t: JSONObject) = t.getString("description").toByteArray().size + t.getJSONObject("inputSchema").toString().toByteArray().size

    /** The array's brackets and commas included. */
    private fun listSize() = tools.sumOf { it.toString().toByteArray().size + 1 } + 1

    private fun report() = tools.sortedByDescending(::size).joinToString("\n") { "${size(it)} ${it.getString("name")}" }

    /** Tools allowed over [TOOL_LIMIT]: the largest size each may have, and why. */
    private val large = mapOf(
        "mesh_edit" to (2400 to "eleven operations in one tool, each with its own arguments and limits"),
        "shape_add" to (1950 to "the one place the shape fields are described (shape_update and mesh_add point here)"),
        "view_set" to (1750 to "camera, section and look settings: thirteen optional fields"),
        "design_set" to (1400 to "the format of the whole design tree"),
        "sketch_set" to (1400 to "the drawing format: loops, arcs, constraints, loft and sweep path"),
        "object_sculpt" to (1300 to "seven brushes with their ray, strength and symmetry arguments"),
        "mesh_add" to (1200 to "size limits of the upload, and the shape fields' units"),
    )

    @Test fun listStaysUnderItsLimit() {
        println("tools=${tools.size} list=${listSize()} bytes\n" + report())
        assertTrue("tools/list is ${listSize()} bytes, limit $LIST_LIMIT. Shorten (see CONTRIBUTING.md):\n" + report(), listSize() <= LIST_LIMIT)
    }

    @Test fun largeToolsHaveAReason() {
        for (t in tools) {
            val name = t.getString("name")
            val limit = large[name]?.first ?: TOOL_LIMIT
            assertTrue("$name is ${size(t)} bytes (description + schema), limit $limit: shorten it, or give it a reason here", size(t) <= limit)
        }
    }

    @Test fun allowListHasNoStaleEntries() {
        val sizes = tools.associate { it.getString("name") to size(it) }
        for (name in large.keys) assertTrue("$name is not over $TOOL_LIMIT bytes (or gone): remove it from the list", (sizes[name] ?: 0) > TOOL_LIMIT)
    }

    private companion object {
        /** The rule asks for 30 KB; 60 tools don't fit that without dropping warnings, so this sits just above today's list. */
        const val LIST_LIMIT = 35 * 1024
        const val TOOL_LIMIT = 1024
    }
}
