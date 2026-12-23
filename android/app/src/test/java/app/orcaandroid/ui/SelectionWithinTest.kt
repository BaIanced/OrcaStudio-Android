package app.orcaandroid.ui

import app.orcaandroid.core.Instance
import app.orcaandroid.core.Scene
import app.orcaandroid.core.SceneObject
import app.orcaandroid.core.Vec3
import app.orcaandroid.core.Volume
import app.orcaandroid.core.VolumeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SelectionWithinTest {
    private val v = Vec3(0f, 0f, 0f)
    private fun obj(index: Int, copies: Int, parts: Int) = SceneObject(
        index, "o$index", 12, emptyMap(), List(parts) { Volume(it, "p$it", VolumeType.PART, emptyMap(), v, v) },
        List(copies) { Instance(it, 0, v, v, v, v, v, v) }, emptyList(), false,
    )
    private val scene = Scene(objects = listOf(obj(0, 2, 1), obj(1, 1, 3)))

    @Test fun whatIsStillThereStays() {
        assertEquals(Selection(0, 1), Selection(0, 1).within(scene))
        assertEquals(Selection(1, 0, 2), Selection(1, 0, 2).within(scene))
    }

    @Test fun aRemovedCopyGivesTheLastOne() = assertEquals(Selection(0, 1), Selection(0, 2).within(scene))

    @Test fun aRemovedPartGivesTheObject() = assertEquals(Selection(1), Selection(1, 0, 3).within(scene))

    @Test fun aRemovedObjectIsNotSelected() = assertNull(Selection(2).within(scene))
}
