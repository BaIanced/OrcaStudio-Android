package app.orcaandroid.ui.settings

import org.junit.Assert.assertTrue
import org.junit.Test

class PluginPageTest {
    private fun payload(message: String) = dispatchScript(message).substringAfterLast("})(")

    @Test fun plainTextIsQuoted() {
        assertTrue(payload("hello world").startsWith("{data: \"hello world\"}"))
        assertTrue(payload("done").startsWith("{data: \"done\"}"))
        assertTrue(payload("{} x").startsWith("{data: \"{} x\"}"))
    }

    @Test fun jsonIsPassedThrough() {
        assertTrue(payload("{\"a\":1}").startsWith("{data: {\"a\":1}}"))
    }
}
