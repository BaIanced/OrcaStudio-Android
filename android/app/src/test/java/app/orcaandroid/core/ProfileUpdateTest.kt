package app.orcaandroid.core

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProfileUpdateTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun folder(name: String, vararg files: Pair<String, String>) = File(tmp.root, name).apply {
        mkdirs()
        files.forEach { (path, text) -> File(this, path).apply { parentFile!!.mkdirs(); writeText(text) } }
    }

    private fun files(dir: File) = dir.walk().filter { it.isFile }.associate { it.relativeTo(dir).invariantSeparatorsPath to it.readText() }

    @Test fun offlineIsNotUpToDate() {
        val offline = Result.failure<String>(java.net.UnknownHostException("host"))
        assertThrows(java.net.UnknownHostException::class.java) { arrived(listOf(offline, Result.failure(java.net.SocketTimeoutException()))) }
        assertEquals(listOf("2.1"), arrived(listOf(offline, Result.success("2.1"))))
        // A vendor the repository doesn't have (any more) has no update.
        assertEquals(emptyList<String>(), arrived(listOf(offline, Result.failure(OrcaException("HTTP 404")))))
        assertEquals(emptyList<String>(), arrived(emptyList<Result<String>>()))
    }

    @Test fun theNewFolderReplacesTheOldOne() {
        val from = folder("staging", "machine/a.json" to "2", "b.json" to "2")
        val target = folder("system/BBL", "machine/a.json" to "1", "gone.json" to "1")
        replaceFolder(from, target)
        assertEquals(mapOf("machine/a.json" to "2", "b.json" to "2"), files(target))
        assertEquals(listOf("BBL"), target.parentFile!!.list()!!.toList())
        // Also where there was none.
        replaceFolder(from, File(target.parentFile, "Other"))
        assertEquals(files(from), files(File(target.parentFile, "Other")))
    }

    @Test fun aCopyThatFailsLeavesTheOldFolder() {
        val target = folder("system/BBL", "machine/a.json" to "1")
        assertThrows(IOException::class.java) { replaceFolder(File(tmp.root, "missing"), target) }
        assertEquals(mapOf("machine/a.json" to "1"), files(target))
        assertEquals(listOf("BBL"), target.parentFile!!.list()!!.toList())
    }
}
