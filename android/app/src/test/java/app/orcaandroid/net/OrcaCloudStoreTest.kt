package app.orcaandroid.net

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class OrcaCloudStoreTest {
    private val dir: File = Files.createTempDirectory("orca-session").toFile()

    @After fun clean() { dir.deleteRecursively() }

    @Test fun aSessionReplacesTheOneBefore() {
        val file = File(dir, "cloud/session.sec")
        replaceSession(file, byteArrayOf(1))
        replaceSession(file, byteArrayOf(2, 3))
        assertArrayEquals(byteArrayOf(2, 3), file.readBytes())
        assertEquals(listOf("session.sec"), file.parentFile!!.list()!!.toList())
    }

    @Test fun aFailedWriteThrowsAndLeavesNoCopy() {
        // A folder with something in it can't be replaced by a file.
        val file = File(dir, "session.sec").apply { mkdirs() }
        File(file, "x").writeText("x")
        assertThrows(IOException::class.java) { replaceSession(file, byteArrayOf(1)) }
        assertFalse(File(dir, "session.sec.tmp").exists())
        // No folder to write to.
        val blocked = File(dir, "blocked").apply { writeText("x") }
        assertThrows(IOException::class.java) { replaceSession(File(blocked, "session.sec"), byteArrayOf(1)) }
    }

    @Test fun aFailedWriteIsNoSignIn() {
        var adopted = false
        val write = { throw IOException("disk full") }
        assertThrows(IOException::class.java) { keepSession(signIn = true, write) { adopted = true } }
        assertFalse(adopted)
        // The old refresh token is used up: the new session is all there is.
        keepSession(signIn = false, write) { adopted = true }
        assertEquals(true, adopted)
    }
}
