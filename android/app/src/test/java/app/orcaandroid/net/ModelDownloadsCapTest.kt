package app.orcaandroid.net

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ModelDownloadsCapTest {
    @Test
    fun copiesAFileUpToTheLimit() {
        val data = ByteArray(100_000) { it.toByte() }
        val out = ByteArrayOutputStream()
        ModelDownloads.copyCapped(data.inputStream(), out, 100_000)
        assertArrayEquals(data, out.toByteArray())
    }

    @Test
    fun stopsPastTheLimit() {
        val out = ByteArrayOutputStream()
        assertThrows(ArchiveTooLargeException::class.java) {
            ModelDownloads.copyCapped(ByteArray(200_000).inputStream(), out, 65_536)
        }
        assertEquals(65_536, out.size())
    }
}
