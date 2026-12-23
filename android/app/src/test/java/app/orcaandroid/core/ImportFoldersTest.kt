package app.orcaandroid.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportFoldersTest {
    @Test
    fun filesOfTheSameNameGetFoldersOfTheirOwn() {
        assertEquals(listOf("", "", "same-2", "same-3", ""), foldersForNames(listOf("part.stl", "lid.stl", "part.stl", "part.stl", "Part.stl")))
        assertEquals(emptyList<String>(), foldersForNames(emptyList()))
    }
}
