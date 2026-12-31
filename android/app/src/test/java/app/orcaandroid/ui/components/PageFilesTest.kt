package app.orcaandroid.ui.components

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** File inputs of web pages: which types the picker shows, and one answer per question whatever happens meanwhile. */
class PageFilesTest {
    private val endings = mapOf("png" to "image/png", "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "mp4" to "video/mp4",
        "stl" to "model/stl", "pdf" to "application/pdf")

    private fun types(vararg accept: String) = pickerTypes(arrayOf(*accept), endings::get, endings.values::contains).toList()
    private val all = listOf("*/*")

    @Test
    fun picturesAreFiltered() {
        assertEquals(listOf("image/png", "image/jpeg"), types("image/png", "image/jpeg"))
        assertEquals(listOf("image/*"), types("image/*"))
        assertEquals(listOf("image/*", "video/mp4"), types("image/*", ".mp4"))
        // The endings and types of one page often name the same kind twice.
        assertEquals(listOf("image/png", "image/jpeg"), types(".PNG", ".jpg", ".jpeg", " image/png ; q=0.9"))
        // The whole attribute in one text.
        assertEquals(listOf("image/png", "image/jpeg"), types("image/png, .jpg"))
    }

    @Test
    fun aTypeNoFileHasShowsAllOfItsKind() {
        assertEquals(listOf("image/*"), types("image/jpg"))
        assertEquals(listOf("image/png", "image/*"), types("image/png", "image/x-unknown"))
        assertEquals(listOf("image/*"), types("image"))
    }

    @Test
    fun everythingElseShowsAllFiles() {
        assertEquals(all, types())
        // WebView's list for an input without accept.
        assertEquals(all, types(""))
        assertEquals(all, types("*/*"))
        assertEquals(all, types(".3mf"))
        assertEquals(all, types(".stl"))
        assertEquals(all, types("application/pdf"))
        assertEquals(all, types("image/png", ".step"))
        assertEquals(all, types(".", ","))
    }

    @Test
    fun onlyFilesOfOtherAppsReachThePage() {
        val own = "app.orcaandroid"
        assertTrue(fromPicker("content", "com.android.providers.media.documents", own))
        assertTrue(fromPicker("content", "app.orcaandroidx.files", own))
        assertFalse(fromPicker("file", "", own))
        assertFalse(fromPicker("file", null, own))
        assertFalse(fromPicker(null, null, own))
        assertFalse(fromPicker("content", null, own))
        assertFalse(fromPicker("content", "app.orcaandroid.files", own))
        assertFalse(fromPicker("content", "0@app.orcaandroid.files", own))
    }

    /** What the page was told, one entry per call. */
    private val told = ArrayList<String>()
    private var opened = 0
    private val question = FileQuestion<Array<String>>()
    private fun ask(name: String, picker: Boolean = true) =
        question.ask({ told += "$name:${it?.joinToString("+") ?: "nothing"}" }) { opened++; picker }

    @Test
    fun filesAndCancel() {
        ask("a")
        assertTrue(question.picked(arrayOf("1", "2")))
        ask("b")
        assertTrue(question.picked(null))
        assertEquals(listOf("a:1+2", "b:nothing"), told)
        // A picker that reports twice.
        assertTrue(question.picked(null))
        assertEquals(2, told.size)
    }

    @Test
    fun aSecondQuestionGetsNothingAndTheFirstItsFiles() {
        ask("a")
        ask("b")
        assertEquals(1, opened)
        assertEquals(listOf("b:nothing"), told)
        question.picked(arrayOf("1"))
        assertEquals(listOf("b:nothing", "a:1"), told)
    }

    @Test
    fun filesForAPageThatIsGoneReachNobody() {
        ask("a")
        question.leave()
        assertEquals(listOf("a:nothing"), told)
        // The next page can't get what is picked for the last one.
        ask("b")
        assertFalse(question.picked(arrayOf("1")))
        assertEquals(listOf("a:nothing", "b:nothing"), told)
        ask("c")
        question.picked(arrayOf("2"))
        assertEquals("c:2", told.last())
    }

    @Test
    fun aResultAfterTheAppStartedAgain() {
        assertFalse(question.picked(arrayOf("1")))
        assertTrue(question.picked(null))
        assertTrue(told.isEmpty())
        ask("a")
        assertEquals(1, opened)
    }

    @Test
    fun withoutAPicker() {
        ask("a", picker = false)
        assertEquals(listOf("a:nothing"), told)
        ask("b")
        question.picked(arrayOf("1"))
        assertEquals("b:1", told.last())
    }

    /** Any order of events: never two answers, and none is owed once the picker is closed or the page gone. */
    @Test
    fun oneAnswerPerQuestionInAnyOrder() {
        val random = Random(7)
        repeat(2000) {
            told.clear()
            val q = FileQuestion<Array<String>>()
            var asked = 0
            repeat(12) {
                when (random.nextInt(5)) {
                    0, 1 -> { val name = "${asked++}"; q.ask({ told += name }) { random.nextInt(4) > 0 } }
                    2 -> { q.picked(arrayOf("f")); assertEquals(asked, told.size) }
                    3 -> { q.picked(null); assertEquals(asked, told.size) }
                    else -> { q.leave(); assertEquals(asked, told.size) }
                }
                assertTrue(told.size >= asked - 1)
            }
            q.leave()
            assertArrayEquals((0 until asked).map { it.toString() }.sorted().toTypedArray(), told.sorted().toTypedArray())
        }
    }
}
