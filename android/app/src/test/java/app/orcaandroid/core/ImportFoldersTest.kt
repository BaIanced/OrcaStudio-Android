package app.orcaandroid.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportFoldersTest {
    @Test
    fun filesOfTheSameNameGetFoldersOfTheirOwn() {
        assertEquals(listOf("", "", "same-2", "same-3", ""), foldersForNames(listOf("part.stl", "lid.stl", "part.stl", "part.stl", "Part.stl")))
        assertEquals(emptyList<String>(), foldersForNames(emptyList()))
    }

    @get:org.junit.Rule val tmp = org.junit.rules.TemporaryFolder()

    @Test
    fun oldDownloadsGoButNotTheOnesARecentFilePointsAt() {
        val dir = tmp.newFolder("downloads")
        fun file(name: String, time: Long) = java.io.File(dir, name).apply { parentFile!!.mkdirs(); writeText("x"); setLastModified(time) }
        val now = 1_700_000_000_000L
        val recent = file("recent.3mf", now - 5000)
        file("old.stl", now - 5000)
        file("sub/old.stl", now - 5000)
        file("new.stl", now + 5000)
        pruneOld(dir, now, setOf(recent.path))
        assertEquals(setOf("recent.3mf", "new.stl"), dir.list()!!.toSet())
        pruneOld(dir, now)
        assertEquals(listOf("new.stl"), dir.list()!!.toList())
        // No folder yet: nothing to do.
        pruneOld(java.io.File(dir, "none"), now)
    }
}
