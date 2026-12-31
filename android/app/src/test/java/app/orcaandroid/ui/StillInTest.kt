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

/** What a delete takes when an earlier one still waited behind a slice as it was asked for ([stillIn]). */
class StillInTest {
    private val v = Vec3(0f, 0f, 0f)
    private data class O(val name: String, val copies: List<Float> = listOf(0f), val parts: Int = 1)
    private fun scene(vararg objects: O) = Scene(objects = objects.mapIndexed { i, o ->
        SceneObject(i, o.name, 12, emptyMap(), List(o.parts) { Volume(it, "p$it", VolumeType.PART, emptyMap(), v, v) },
            o.copies.mapIndexed { c, x -> Instance(c, 0, Vec3(x, 0f, 0f), v, v, v, v, v) }, emptyList(), false)
    })
    private val before = scene(O("A"), O("B"), O("C"))

    /** Delete tapped twice on A while a slice runs: B, which has A's number afterwards, stays. */
    @Test fun aSecondDeleteOfTheSameObjectTakesNothing() = assertNull(Selection(0).stillIn(scene(O("B"), O("C")), before))

    @Test fun anotherObjectIsFoundUnderItsNewNumber() = assertEquals(Selection(0), Selection(1).stillIn(scene(O("B"), O("C")), before))

    @Test fun nothingInBetweenChangesNothing() {
        assertEquals(Selection(1), Selection(1).stillIn(before, before))
        assertEquals(Selection(1, 0, 0), Selection(1, 0, 0).stillIn(before, before))
    }

    @Test fun oneMoreAndOneLessObjectIsNoticed() = assertNull(Selection(0).stillIn(scene(O("B"), O("C"), O("D")), before))

    @Test fun copiesAreToldApartByTheirPlace() {
        val three = scene(O("A", listOf(0f, 10f, 20f)))
        val two = scene(O("A", listOf(0f, 20f)))
        assertNull(Selection(0, 1).stillIn(two, three))
        assertEquals(Selection(0, 1), Selection(0, 2).stillIn(two, three))
    }

    @Test fun aPartOfAnObjectWithOtherPartsNowIsLeftAlone() =
        assertNull(Selection(0, 0, 1).stillIn(scene(O("A", parts = 2)), scene(O("A", parts = 3))))
}
