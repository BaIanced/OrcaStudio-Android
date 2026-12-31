package app.orcaandroid.ui.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageSafetyTest {
    private var time = 100_000L
    private val gate = DownloadGate { time }
    private val site = "https://example.com"

    @Test
    fun asksWithoutATap() = assertEquals(DownloadGate.Answer.ASK, gate.request(site))

    @Test
    fun aTapAllowsOneDownload() {
        gate.tapped(site)
        time += 8_000
        assertEquals(DownloadGate.Answer.START, gate.request(site))
        assertEquals(DownloadGate.Answer.ASK, gate.request(site))
    }

    @Test
    fun aSlowFileIsAskedAboutNotDropped() {
        gate.tapped(site)
        time += DownloadGate.WINDOW_MS + 1
        assertEquals(DownloadGate.Answer.ASK, gate.request(site))
    }

    @Test
    fun aTapDoesNotCarryOverToAnotherSite() {
        gate.tapped(site)
        assertEquals(DownloadGate.Answer.ASK, gate.request("https://other.example"))
    }

    @Test
    fun aNoSilencesThePageUntilTheNextTap() {
        gate.declined()
        assertEquals(DownloadGate.Answer.REFUSE, gate.request(site))
        gate.tapped(site)
        assertEquals(DownloadGate.Answer.START, gate.request(site))
    }

    @Test
    fun originIsWhatThePageSees() {
        assertEquals("https://example.com", PageKey.originOf("https://Example.com/a?b#c"))
        assertEquals("http://example.com:8080", PageKey.originOf("http://user:pw@example.com:8080"))
        assertEquals("https://evil.example", PageKey.originOf("https://makerworld.com@evil.example/"))
        assertEquals("https://evil.example", PageKey.originOf("https://evil.example\\@makerworld.com/"))
        assertEquals("about://", PageKey.originOf("about:blank"))
        assertEquals("about://", PageKey.originOf(null))
    }

    @Test
    fun onlyTheSitesOwnHttpsPagesSendCommands() {
        val hosts = listOf("makerworld.com")
        assertTrue(PageKey("https://makerworld.com/en").mayPost(hosts))
        assertTrue(PageKey("https://www.makerworld.com/en").mayPost(hosts))
        assertFalse(PageKey("http://makerworld.com/en").mayPost(hosts))
        assertFalse(PageKey("https://notmakerworld.com/").mayPost(hosts))
        assertFalse(PageKey("https://makerworld.com.evil.example/").mayPost(hosts))
        assertFalse(PageKey("https://makerworld.com/en").mayPost(emptyList()))
    }

    @Test
    fun modelPopUpsOnMakerWorldOnly() {
        assertEquals("https://makerworld.com/de/models/123", modelPopupPage("https://makerworld.com/de?from=home&modelid=123#x"))
        assertEquals("https://www.makerworld.com/en/models/7", modelPopupPage("https://www.makerworld.com/?modelid=7"))
        for (url in listOf("https://makerworld.com/en", "https://makerworld.com/en?modelid=", "https://makerworld.com/en?modelid=1;x",
            "https://evil-makerworld.com/en?modelid=1", "https://makerworld.com.evil.example/en?modelid=1", "http://makerworld.com/en?modelid=1",
            // No query to ask Android for: it threw here, which closed the app.
            "about:blank", "blob:https://makerworld.com/1?modelid=1", "data:text/html,?modelid=1", "", null)) assertNull(url, modelPopupPage(url))
    }

    @Test
    fun everyPageGetsItsOwnKey() {
        val a = PageKey(site)
        assertNotEquals(a.token, PageKey(site).token)
        val js = bridgeJs(a)
        assertTrue(js.contains(a.token))
        assertFalse(Regex("__(ORIGIN|TOKEN|MAX_CHARS)__").containsMatchIn(js))
    }
}
