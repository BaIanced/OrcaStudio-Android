package app.orcaandroid.net

import java.io.ByteArrayOutputStream
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ModelDownloadsBase64Test {
    private fun decode(text: String, limit: Long = ModelDownloads.MAX_INLINE_BYTES) =
        ByteArrayOutputStream().also { ModelDownloads.decodeBase64(text, it, limit) }.toByteArray()

    private val data = ByteArray(200_000) { (it * 31).toByte() }

    @Test
    fun decodesPlainTextAndDataUrls() {
        val text = Base64.getEncoder().encodeToString(data)
        assertArrayEquals(data, decode(text))
        assertArrayEquals(data, decode("data:model/stl;base64,$text"))
    }

    @Test
    fun takesLineBreaksAndMissingPadding() {
        assertArrayEquals(data, decode(Base64.getMimeEncoder().encodeToString(data)))
        for (n in 1..5) assertArrayEquals(data.copyOf(n), decode(Base64.getEncoder().withoutPadding().encodeToString(data.copyOf(n))))
    }

    @Test
    fun rejectsTextThatIsNotBase64() {
        assertThrows(java.io.IOException::class.java) { decode("<html>\u4e00</html>") }
    }

    @Test
    fun stopsPastTheLimit() {
        assertThrows(ArchiveTooLargeException::class.java) { decode(Base64.getEncoder().encodeToString(data), 100_000) }
    }

    @Test
    fun sizeComesFromTheLength() {
        assertEquals(3_000L, ModelDownloads.base64Size("data:;base64," + "A".repeat(4_000)))
        assertEquals(3_000L, ModelDownloads.base64Size("A".repeat(4_000)))
    }
}
