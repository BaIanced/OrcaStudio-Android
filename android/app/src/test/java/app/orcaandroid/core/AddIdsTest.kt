package app.orcaandroid.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ids an edit sends with its numbers ([addIds]); core/tests/find_again_test.cpp is the other half. */
class AddIdsTest {
    private val scene = Scene(ids = listOf(ObjectIds(1, listOf(11), listOf(21)), ObjectIds(2, listOf(12, 13), listOf(22, 23)), ObjectIds(3, listOf(14), listOf(24))))

    private fun ids(vararg pairs: Pair<String, Any?>): String {
        val sent = addIds(args(*pairs), scene)
        pairs.forEach { (key, value) -> assertEquals(key, args(key to value).get(key).toString(), sent.get(key).toString()) }
        return sent.optJSONObject("ids")?.let { JSONObject(it.toString()) }?.let { o -> o.keys().asSequence().sorted().joinToString(" ") { "$it=${o.get(it)}" } }.orEmpty()
    }

    @Test fun anObjectItsCopyAndItsPart() {
        assertEquals("object=3", ids("object" to 2))
        assertEquals("instance=13 object=2", ids("object" to 1, "instance" to 1))
        assertEquals("instance=13 object=2 volume=23", ids("object" to 1, "instance" to 1, "volume" to 1))
        assertEquals("object=2 src=22 tool=23", ids("object" to 1, "src" to 0, "tool" to 1, "op" to "union"))
    }

    @Test fun noPartOrAllObjects() {
        assertEquals("instance=11 object=1", ids("object" to 0, "instance" to 0, "volume" to -1))
        assertEquals("", ids("object" to -1))
    }

    @Test fun lists() {
        assertEquals("objects=[1,3]", ids("objects" to listOf(0, 2), "key" to "extruder", "value" to "2"))
        assertEquals("items=[[1,11],[2,13]]", ids("items" to listOf(listOf(0, 0), listOf(1, 1)), "dx" to 1.5f))
    }

    /** Pauses and color changes are "items" too; taken for copies, Apply failed with a cast error (r752). */
    @Test fun itemsThatAreNoCopies() {
        assertEquals("", ids("plate" to 0, "items" to listOf(mapOf("z" to 5f, "type" to "pause"))))
        assertEquals("", ids("plate" to 0, "items" to listOf(mapOf("z" to 5f, "type" to "pause"), mapOf("z" to 9f, "type" to "color"))))
        assertEquals("", ids("plate" to 0, "items" to emptyList<Any>())) // the last one removed: the engine would say "gone"
    }

    /** What the scene does not have keeps its number: the engine says itself that it is wrong. A list goes with all its ids or none. */
    @Test fun numbersTheSceneDoesNotHave() {
        assertEquals("", ids("object" to 3))
        assertEquals("object=1", ids("object" to 0, "instance" to 4))
        assertEquals("", ids("objects" to listOf(0, 9)))
        assertEquals("", ids("items" to listOf(listOf(0, 0), listOf(1, 2))))
        assertEquals("", ids("plate" to 1))
    }

    @Test fun aGoneObjectIsNoErrorToShow() {
        val gone = runCatching { JSONObject("""{"error":"The object is gone","gone":true}""").throwIfError() }.exceptionOrNull()
        assertTrue(gone is kotlinx.coroutines.CancellationException)
        assertFalse(runCatching { JSONObject("""{"error":"Invalid object index"}""").throwIfError() }.exceptionOrNull() is kotlinx.coroutines.CancellationException)
    }

    /** The engine takes "ids" off every call, so an argument of that name would never arrive (removing a filament slot failed so). */
    @Test fun noCallHasIdsOfItsOwn() {
        val source = java.io.File("src/main/java/app/orcaandroid/core/Engine.kt").readText()
        assertFalse(Regex("\"ids\"\\s+to\\b").containsMatchIn(source))
    }
}
