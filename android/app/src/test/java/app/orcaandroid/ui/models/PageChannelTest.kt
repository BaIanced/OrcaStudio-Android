package app.orcaandroid.ui.models

import app.orcaandroid.ui.device.SignInStep
import app.orcaandroid.ui.device.signInStep
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageChannelTest {
    private fun head(kind: String, n: Int, vararg more: Pair<String, Any>) =
        JSONObject().put("k", kind).put("n", n).apply { more.forEach { put(it.first, it.second) } }.toString()

    private fun PageFrames.whole(kind: String, body: String, vararg more: Pair<String, Any>): PageMessage? {
        val first = add(head(kind, body.length, *more))
        return if (body.isEmpty()) first else add(body)
    }

    private fun post(text: String) = PageMessage.Post(text, JSONObject(text))

    @Test
    fun aCommandInOnePiece() {
        val read = PageFrames(100).whole("post", """{"command":"x"}""") as PageMessage.Post
        assertEquals("x", read.json.getString("command"))
        assertEquals("""{"command":"x"}""", read.text)
    }

    @Test
    fun aBodyInPiecesIsPutTogether() {
        val frames = PageFrames(1000)
        val body = "data:x;base64,Zm9v größer 🙂 end"
        assertNull(frames.add(head("blob", body.length, "url" to "blob:u", "name" to "a.stl")))
        val pieces = listOf(body.substring(0, 7), body.substring(7, 20), body.substring(20))
        assertNull(frames.add(pieces[0]))
        assertNull(frames.add(pieces[1]))
        val read = frames.add(pieces[2]) as PageMessage.Blob
        assertEquals(body, read.data)
        assertEquals("blob:u", read.url)
        assertEquals("a.stl", read.name)
    }

    @Test
    fun anOversizedBodyIsReadPastAndReported() {
        val frames = PageFrames(10)
        assertNull(frames.add(head("post", 20)))
        assertNull(frames.add("x".repeat(10)))
        assertEquals(PageMessage.TooLarge, frames.add("x".repeat(10)))
        val blob = frames.whole("blob", "y".repeat(11), "url" to "blob:u") as PageMessage.BlobFailed
        assertTrue(blob.big)
        assertEquals("blob:u", blob.url)
        assertTrue(frames.whole("post", "{}") is PageMessage.Post)
    }

    @Test
    fun aBodyThereIsNoMemoryForIsTooLarge() {
        val frames = PageFrames(Int.MAX_VALUE)
        assertNull(frames.add(head("post", Int.MAX_VALUE - 1)))
        // Threw OutOfMemoryError here, on a thread where that ended the app.
        assertNull(frames.add("x"))
        assertNull(frames.add("x"))
    }

    @Test
    fun commandsOfAPageThatMaySendNoneAreNotKept() {
        val frames = PageFrames(100, posts = false)
        assertEquals(PageMessage.TooLarge, frames.whole("post", "{}"))
        assertTrue(frames.whole("blob", "data", "url" to "blob:u") is PageMessage.Blob)
    }

    @Test
    fun messagesWithoutABodyAndNonsense() {
        val frames = PageFrames(100)
        assertEquals(PageMessage.TooLarge, frames.whole("large", ""))
        assertFalse((frames.whole("fail", "", "url" to "blob:u", "big" to false) as PageMessage.BlobFailed).big)
        assertEquals("div.ad", (frames.whole("picked", "", "selector" to "div.ad", "label" to "div") as PageMessage.Picked).selector)
        assertNull(frames.add("not a head"))
        assertNull(frames.add("""{"k":"post"}"""))
        assertNull(frames.whole("post", "not json"))
        assertNull(frames.whole("other", "{}"))
        assertNull(frames.add(head("post", 2)))
        assertNull(frames.add("{}extra"))
        assertTrue(frames.whole("post", "{}") is PageMessage.Post)
    }

    @Test
    fun commandsNeedTheSitesOwnPage() {
        val hosts = listOf("makerworld.com")
        val own = PageKey("https://makerworld.com/en")
        val other = PageKey("https://evil.example/")
        assertTrue(post("{}").allowedOn(own, hosts))
        assertFalse(post("{}").allowedOn(other, hosts))
        assertFalse(PageMessage.TooLarge.allowedOn(other, hosts))
        assertTrue(PageMessage.Blob("blob:u", "d", "").allowedOn(other, hosts))
    }

    @Test
    fun signInOnlyFromBambusOwnPage() {
        val url = "https://bambulab.com/en/sign-in"
        val page = PageKey(url)
        val ticket = post("""{"command":"user_ticket_login","data":{"ticket":"t1"}}""")
        assertEquals(SignInStep.Ticket("t1"), signInStep(page, url, ticket))
        assertEquals(SignInStep.Ticket("t1"), signInStep(PageKey("https://www.bambulab.cn/"), url, ticket))
        assertNull(signInStep(PageKey("https://evil.example/"), url, ticket))
        assertNull(signInStep(PageKey("http://bambulab.com/"), url, ticket))
        assertNull(signInStep(page, "https://bambulab.com.evil.example/", ticket))
        assertNull(signInStep(page, null, ticket))
        assertNull(signInStep(page, url, post("""{"command":"user_ticket_login","data":{}}""")))
        assertNull(signInStep(page, url, post("""{"command":"other"}""")))
        assertNull(signInStep(page, url, PageMessage.TooLarge))
        val user = """{"command":"user_login","data":{}}"""
        assertEquals(SignInStep.UserInfo(user), signInStep(page, url, post(user)))
    }

    @Test
    fun theScriptIsFilledIn() {
        val page = PageKey("https://makerworld.com/")
        val js = bridgeJs(page)
        assertFalse(Regex("__(API|ORIGIN|TOKEN|MAX_CHARS|CHUNK)__").containsMatchIn(js))
        assertTrue(js.contains(page.token))
        assertTrue(js.contains("__orcaReadBlob"))
        assertFalse(js.contains("orcaNative"))
        assertTrue(js.contains("delete window.showSaveFilePicker"))
    }
}
