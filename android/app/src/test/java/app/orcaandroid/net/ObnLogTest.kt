package app.orcaandroid.net

import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ObnLogTest {
    private fun log(lines: Int): File = File.createTempFile("obn", ".log").apply {
        deleteOnExit()
        writeText((1..lines).joinToString("") { "line $it\n" })
    }

    @Test fun aLongLogKeepsItsLastWholeLines() {
        val f = log(1000)
        trimLog(f, max = 1000, keep = 100)
        val left = f.readLines()
        assertEquals("line 1000", left.last())
        assertEquals((1000 - left.size + 1..1000).map { "line $it" }, left)
        assertTrue("${f.length()} bytes", f.length() in 80..100)
    }

    /** obn has the file open all along. */
    @Test fun whatIsWrittenNextComesAfterTheKeptLines() {
        val f = log(1000)
        FileOutputStream(f, true).use { obn ->
            trimLog(f, max = 1000, keep = 100)
            obn.write("line 1001\n".toByteArray())
        }
        assertEquals(listOf("line 1000", "line 1001"), f.readLines().takeLast(2))
        assertTrue("${f.length()} bytes", f.length() < 120)
    }

    @Test fun aShortLogStaysAsItIs() {
        val f = log(10)
        val before = f.readText()
        trimLog(f, max = f.length(), keep = 5)
        assertEquals(before, f.readText())
        trimLog(File(f.path + ".missing"))
    }
}
