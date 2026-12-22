package app.orcaandroid.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrcaSignInTest {
    private val page = "https://cloud.orcaslicer.com/orcaslicer-login?lang=en"
    private val login = """{"command":"user_login","data":{"token":"t"}}"""
    private val ask = """{"command":"get_login_cmd","data":{}}"""

    @Test
    fun aKeyedCommandOnTheSignInOrigin() {
        assertEquals("user_login", orcaCommand(login, true, page, false)?.optString("command"))
        assertNotNull(orcaCommand(ask, true, page, true))
    }

    @Test
    fun withoutTheKeyOnlyTheConfigQuestion() {
        assertNotNull(orcaCommand(ask, false, page, false))
        assertNull(orcaCommand(ask, false, page, true))
        for (command in listOf("user_login", "thirdparty_login", "new_webpage", "get_localhost_url"))
            assertNull(orcaCommand("""{"command":"$command"}""", false, page, false))
    }

    @Test
    fun otherPagesAreIgnored() {
        for (url in listOf("https://orcaslicer.com/", "https://auth.orcaslicer.com/", "http://cloud.orcaslicer.com/",
            "https://cloud.orcaslicer.com.evil.example/", "https://cloud.orcaslicer.com:8443/", "http://localhost:41172/callback", null)) {
            assertNull(orcaCommand(login, true, url, false))
            assertNull(orcaCommand(ask, false, url, false))
        }
    }

    @Test
    fun nonsenseAndHugeMessagesAreRefused() {
        assertNull(orcaCommand("not json", true, page, false))
        assertNull(orcaCommand("""{"command":"user_login","x":"${"a".repeat(300_000)}"}""", true, page, false))
    }

    @Test
    fun theKeyScriptRunsOnTheSignInOriginOnly() {
        val js = orcaKeyJs("k-1")
        assertTrue(js.contains("k-1"))
        assertTrue(js.contains("cloud.orcaslicer.com"))
    }
}
