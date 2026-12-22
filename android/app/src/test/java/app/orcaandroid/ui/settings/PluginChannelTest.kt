package app.orcaandroid.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginChannelTest {
    @Test
    fun messageHasKindAndBodyUpToTheLimit() {
        assertEquals('s' to "{}", pluginMessage("s{}"))
        assertEquals('r' to "", pluginMessage("r"))
        assertNull(pluginMessage(null))
        assertNull(pluginMessage(""))
        assertEquals(MAX_PLUGIN_MESSAGE_CHARS, pluginMessage("m" + "a".repeat(MAX_PLUGIN_MESSAGE_CHARS))?.second?.length)
        assertNull(pluginMessage("m" + "a".repeat(MAX_PLUGIN_MESSAGE_CHARS + 1)))
    }

    @Test
    fun onlyTheLoadedDocumentGetsAPort() {
        assertTrue(pluginPortAllowed("about:blank"))
        assertTrue(pluginPortAllowed("data:text/html;charset=utf-8;base64,"))
        assertFalse(pluginPortAllowed("https://example.com/about:blank"))
        assertFalse(pluginPortAllowed("http://example.com"))
        assertFalse(pluginPortAllowed("file:///sdcard/a.html"))
    }

    @Test
    fun scriptAsksForTheKeyAndTheLimit() {
        val script = pluginScript("k-1", CONFIG_HOST_JS)
        assertTrue(script.contains("key = \"k-1\""))
        assertTrue(script.contains("e.data !== key"))
        assertTrue(script.contains("text.length > $MAX_PLUGIN_MESSAGE_CHARS"))
        assertTrue(script.contains(CONFIG_HOST_JS))
    }

    @Test
    fun scriptComesBeforeThePageButAfterTheDoctype() {
        assertEquals("<!DOCTYPE html>\n<!-- <head> -->\n<html lang=\"en\">\n<script>x</script><head></head>",
            pluginDocument("<!DOCTYPE html>\n<!-- <head> -->\n<html lang=\"en\">\n<head></head>", "x"))
        assertEquals("<script>x</script><script>early()</script>", pluginDocument("<script>early()</script>", "x"))
        assertEquals("<script>x</script>", pluginDocument("", "x"))
    }
}
