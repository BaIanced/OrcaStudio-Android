package app.orcaandroid.ui

import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.Vec3
import app.orcaandroid.core.Volume
import app.orcaandroid.core.VolumeType
import app.orcaandroid.scad.D3
import app.orcaandroid.scad.ScadDesign
import app.orcaandroid.scad.Shape
import app.orcaandroid.scad.ShapeDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which object on the plates an OpenSCAD design replaces when it is rendered again. */
class PlacedObjectTest {
    private val design = ScadDesign("box.scad", "cube(1);", emptyMap()).encode()
    private fun objects(vararg o: Pair<String, Boolean>) = o.mapIndexed { i, (name, own) ->
        SceneObject(i, name, 12, emptyMap(), emptyList(), emptyList(), emptyList(), false, if (own) design else "")
    }

    @Test fun aModelOfTheUsersWithTheSameNameIsLeftAlone() {
        assertNull(placedObject(objects("box.stl" to false), "box.stl", null))
        assertNull(placedObject(objects("box.stl" to false), "box.stl", 0))
        assertEquals(0, placedObject(objects("box.stl" to true, "box.stl" to false), "box.stl", null))
    }

    @Test fun aDesignReadFromAProjectIsNotAsPlaced() {
        fun box(id: Int, h: Double, x: Double) = Shape(id, Shape.Kind.BOX, "B$id", D3(10.0, 10.0, h), D3(x, 0.0, 2.0))
        val pieces = ShapeDesign(listOf(box(1, 10.0, 0.0), box(2, 30.0, 20.0)), nextId = 3).pieces().mapIndexed { i, p -> p to i }
        // [up]: the 3MF loader centres each mesh, so its offset is half its height further up.
        fun volumes(up: List<Float>) = pieces.map { (p, i) ->
            Volume(i, "B", VolumeType.PART, emptyMap(), Vec3(p.matrix[3].toFloat(), p.matrix[7].toFloat(), p.matrix[11].toFloat() + up[i]), Vec3(1f, 1f, 1f))
        }
        assertTrue(asPlaced(volumes(listOf(0f, 0f)), pieces))
        assertFalse(asPlaced(volumes(listOf(5f, 15f)), pieces))
        // One part moved in Prepare: still the meshes as placed.
        assertTrue(asPlaced(volumes(listOf(0f, 4f)), pieces))
        assertTrue(asPlaced(volumes(listOf(0f, 0f)), emptyList()))
    }

    @Test fun theOneTheEditorWasOpenedOnComesFirst() {
        val two = objects("box.stl" to true, "box.stl" to true)
        assertEquals(0, placedObject(two, "box.stl", 0))
        assertEquals(1, placedObject(two, "box.stl", null))
        // Deleted since: the one that is left.
        assertEquals(0, placedObject(two.take(1), "box.stl", 1))
        assertNull(placedObject(two, null, null))
        assertNull(placedObject(two, "lid.stl", 0))
    }
}
