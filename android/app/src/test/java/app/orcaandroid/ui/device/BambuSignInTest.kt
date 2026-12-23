package app.orcaandroid.ui.device

import app.orcaandroid.ui.models.PageKey
import app.orcaandroid.ui.models.PageMessage
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BambuSignInTest {
    private val url = "https://bambulab.com/en/sign-in"

    private fun step(text: String, from: String = url) = signInStep(PageKey(from), url, PageMessage.Post(text, JSONObject(text)))

    @Test
    fun thePageAsksForTheLocalAddress() {
        val ask = """{"sequence_id":"7","command":"get_localhost_url"}"""
        assertEquals(SignInStep.LocalhostUrl("7"), step(ask))
        assertNull(step(ask, "https://evil.example/"))
    }

    @Test
    fun theAnswerHasTheDesktopsShape() {
        val reply = localhostReply("7", "http://localhost:4711")
        assertEquals("get_localhost_url", reply.getString("command"))
        assertEquals("7", reply.get("sequence_id"))
        assertEquals("http://localhost:4711", reply.getJSONObject("response").getString("base_url"))
        assertEquals("success", reply.getJSONObject("response").getString("result"))
    }

    @Test
    fun onlyBambusOwnAddressesOpenInTheBrowser() {
        fun open(target: String) = step(JSONObject().put("command", "thirdparty_login").put("data", JSONObject().put("url", target)).toString())
        val google = "https://bambulab.com/api/v1/user-service/user/tplogin?source=google&from=slicer"
        assertEquals(SignInStep.Browser(google), open(google))
        assertNull(open("http://bambulab.com/api"))
        assertNull(open("https://bambulab.com@evil.example/"))
        assertNull(open("intent://bambulab.com/#Intent;end"))
        assertNull(open(""))
        assertNull(step("""{"command":"thirdparty_login"}"""))
    }
}
