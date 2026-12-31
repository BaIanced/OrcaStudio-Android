package app.orcaandroid.render

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Random

/** The one pass over the scene mesh against a plain reading of each vertex. */
class MeshFactsTest {
    private fun mesh(vertices: List<FloatArray>): FloatData {
        val buffer = FloatData.directFloats(vertices.size * 8)
        vertices.forEach { v -> buffer.put(v) }
        // Left at its end, as the buffer the renderer uploaded may be.
        return FloatData(buffer, 8)
    }

    private fun vertex(x: Float, y: Float, z: Float, id: Int, type: Int) = floatArrayOf(x, y, z, 0f, 0f, 1f, id.toFloat(), type.toFloat())

    @Test fun boundsPerCopyAndFootprint() {
        // Copies whose triangles come in runs, are taken up again later, and share runs with modifiers; over one batch of vertices.
        val r = Random(7)
        val types = intArrayOf(0, 100, 131, 99, 1, 2, 3, 4)
        val ids = intArrayOf(0, 1, 4096, 4097, -2, -1000, -1003)
        val vertices = ArrayList<FloatArray>()
        while (vertices.size < 10_000) {
            val id = ids[r.nextInt(ids.size)]; val type = types[r.nextInt(types.size)]
            repeat(3 * (1 + r.nextInt(40))) { vertices += vertex(r.nextFloat() * 300 - 50, r.nextFloat() * 300 - 80, r.nextFloat() * 90, id, type) }
        }
        val facts = MeshFacts.of(mesh(vertices))
        val drawn = vertices.filter { it[7] == 0f || it[7] >= 99f }.groupBy { it[6].toInt() }
        assertEquals(drawn.keys, facts.copies.keys)
        for ((id, vs) in drawn) {
            val want = FloatArray(6) { k -> if (k < 3) vs.minOf { it[k] } else vs.maxOf { it[k - 3] } }
            assertArrayEquals("copy $id", want, facts.copies[id], 0f)
        }
        val all = floatArrayOf(vertices.minOf { it[0] }, vertices.minOf { it[1] }, vertices.maxOf { it[0] }, vertices.maxOf { it[1] })
        assertArrayEquals(all, facts.footprint, 0f)
    }

    /** Build workspace, a hole between two selected shapes: it has an id of its own and must not count as selected with them. */
    @Test fun aHoleBetweenTwoSelectedShapesIsNotSelected() {
        val facts = MeshFacts.of(mesh(listOf(-1000 to 100, -1001 to 1, -1002 to 101).flatMap { (id, type) -> List(3) { vertex(1f, 2f, 3f, id, type) } }))
        assertEquals(setOf(-1000, -1002), facts.copies.keys)
        assertArrayEquals(floatArrayOf(-1002f, -1002f, -1000f, -1000f), selectedRanges(floatArrayOf(-1000f, -1002f), facts.ids), 0f)
    }

    @Test fun translucentPassOnlyForWhatItDraws() {
        // The types uPass 1 of MESH_FS keeps: not a part (0, 100+), and under 5 or 98 / 99.
        fun of(vararg types: Int) = MeshFacts.of(mesh(types.flatMap { t -> List(3) { vertex(1f, 2f, 3f, 0, t) } })).translucent
        assertEquals(false, of(0, 100, 131))
        for (t in listOf(1, 2, 3, 4, 98, 99)) assertEquals("type $t", true, of(100, t, 100))
    }

    @Test fun emptyMesh() {
        val facts = MeshFacts.of(mesh(emptyList()))
        assertEquals(false, facts.translucent)
        assertNull(facts.footprint)
        assertEquals(0, facts.copies.size)
    }

    @Test fun clearPassesOnlyForFilamentsInUse() {
        val materials = listOf(FilamentMaterial.BASIC, FilamentMaterial.TRANSLUCENT, FilamentMaterial.SILK)
        assertEquals(0b010, clearFilaments(materials))
        fun part(vararg types: Int) = MeshFacts.of(mesh(types.flatMap { t -> List(3) { vertex(1f, 2f, 3f, 0, t) } })).filaments
        fun paint(vararg types: Int) = MeshFacts.paintedFilaments(mesh(types.flatMap { t -> List(3) { vertex(1f, 2f, 3f, 0, t) } }))
        assertEquals(0b101, part(100, 102, 99, 0, 1))
        assertEquals(0b010, part(101))
        // Support, seam and fuzzy skin paint are no filaments.
        assertEquals(0b110, paint(5, 6, 9, 11, 12))
        assertEquals(1 shl 31, part(100 + 40))
        assertEquals(1 shl 31, paint(10 + 31))
        assertEquals(0, clearFilaments(materials) and part(100, 102))
    }
}
