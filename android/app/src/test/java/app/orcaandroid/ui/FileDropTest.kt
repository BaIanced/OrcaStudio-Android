package app.orcaandroid.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileDropTest {
    @Test fun filesAreAccepted() {
        assertTrue(carriesFiles(listOf("application/octet-stream")))
        assertTrue(carriesFiles(listOf("model/stl", "text/uri-list")))
        assertTrue(carriesFiles(listOf("application/zip")))
        assertTrue(carriesFiles(listOf("application/vnd.ms-package.3dmanufacturing-3dmodel+xml")))
        // A file the file manager calls plain text (G-code) still comes with a URI.
        assertTrue(carriesFiles(listOf("text/plain", "text/uri-list")))
        // Several files of different types.
        assertTrue(carriesFiles(listOf("text/plain", "model/stl")))
    }

    @Test fun draggedTextIsRefused() {
        assertFalse(carriesFiles(listOf("text/plain")))
        assertFalse(carriesFiles(listOf("text/plain", "text/html")))
        assertFalse(carriesFiles(listOf("TEXT/PLAIN")))
        assertFalse(carriesFiles(listOf("text/vnd.android.intent")))
        assertFalse(carriesFiles(emptyList()))
    }
}
