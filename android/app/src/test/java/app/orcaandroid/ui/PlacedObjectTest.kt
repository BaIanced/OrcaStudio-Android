package app.orcaandroid.ui

import app.orcaandroid.core.SceneObject
import app.orcaandroid.scad.ScadDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
