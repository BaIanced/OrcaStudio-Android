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

    @Test fun aFolderMovedAsideComesBack() {
        // The app was closed between the two renames.
        val system = folder("system", ".BBL.old/a.json" to "1", ".BBL.new/a.json" to "2", ".Voron.old/a.json" to "1", "Voron/a.json" to "2")
        restoreReplaced(system)
        assertEquals(mapOf("BBL/a.json" to "1", "Voron/a.json" to "2"), files(system))
        // Also when the next update comes first, and fails.
        val again = folder("again", ".BBL.old/a.json" to "1")
        assertThrows(IOException::class.java) { replaceFolder(File(tmp.root, "missing"), File(again, "BBL")) }
        assertEquals(mapOf("BBL/a.json" to "1"), files(again))
        restoreReplaced(File(tmp.root, "none"))
    }

    @Test fun aCopyThatFailsLeavesTheOldFolder() {
        val target = folder("system/BBL", "machine/a.json" to "1")
        assertThrows(IOException::class.java) { replaceFolder(File(tmp.root, "missing"), target) }
        assertEquals(mapOf("machine/a.json" to "1"), files(target))
        assertEquals(listOf("BBL"), target.parentFile!!.list()!!.toList())
    }
}
