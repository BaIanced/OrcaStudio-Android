package app.orcaandroid.update

import org.junit.Assert.*
import org.junit.Test

class UpdateLogicTest {
    @Test fun dailyCheck() {
        val day = 24L * 3600_000
        assertFalse(UpdateLogic.checkDue(10 * day, 10 * day - 1000))
        assertTrue(UpdateLogic.checkDue(10 * day, 9 * day - 1))
        assertTrue(UpdateLogic.checkDue(10 * day, 11 * day))
    }

    @Test fun aReleaseWithoutSumsDoesNotHideALaterOne() {
        fun release(run: Int, sums: Boolean) = """{"tag_name":"android-v1-r$run","body":"","assets":[{"name":"a.apk","browser_download_url":"u"}""" +
            (if (sums) """,{"name":"SHA256SUMS.txt","browser_download_url":"s"}""" else "") + "]}"
        val found = UpdateLogic.newestRelease("[${release(5, false)},${release(6, true)}]", true)!!
        assertEquals(6, found.run)
        assertEquals("s", found.sumsUrl)
    }

    @Test fun tagParse() {
        assertEquals(594, UpdateLogic.runFromTag("android-v0.1.2-r594"))
        assertNull(UpdateLogic.runFromTag("v1"))
        assertEquals(0, UpdateLogic.runFromVersionName("0.1.2"))
        assertEquals(7, UpdateLogic.runFromVersionName("0.1.2-r7"))
    }
    @Test fun pick() {
        val l = listOf(
            UpdateLogic.Candidate("android-v0.1.2-r5", false, true),
            UpdateLogic.Candidate("android-v0.1.2-r9", true, true),
            UpdateLogic.Candidate("android-v0.1.2-r7", false, false))
        assertEquals("android-v0.1.2-r7", UpdateLogic.pickNewest(l, true)!!.tag)
        assertEquals("android-v0.1.2-r7", UpdateLogic.pickNewest(l, false)!!.tag)
    }
    @Test fun newer() {
        assertFalse(UpdateLogic.isNewer(10, 0))
        assertTrue(UpdateLogic.isNewer(10, 9))
        assertFalse(UpdateLogic.isNewer(9, 9))
    }
    @Test fun sums() {
        val h = "a".repeat(64)
        assertEquals(mapOf("x.apk" to h), UpdateLogic.parseSums("$h  ./x.apk\n"))
    }
    @Test fun localBuildIsNeverOffered() {
        val run = UpdateLogic.runFromVersionName("0.1.2")
        assertEquals(0, run)
        assertFalse(UpdateLogic.isNewer(Int.MAX_VALUE, run))
    }
    @Test fun missingSums() {
        assertNull(UpdateLogic.expectedSum(null, "x.apk"))
        assertNull(UpdateLogic.expectedSum("", "x.apk"))
        assertNull(UpdateLogic.expectedSum("${"a".repeat(64)}  ./other.apk\n", "x.apk"))
    }
    @Test fun corruptSums() {
        assertNull(UpdateLogic.expectedSum("${"a".repeat(63)}  ./x.apk\n", "x.apk"))
        assertNull(UpdateLogic.expectedSum("${"g".repeat(64)}  ./x.apk\n", "x.apk"))
        assertNull(UpdateLogic.expectedSum("<html>Not Found</html>", "x.apk"))
        assertEquals("ab".repeat(32), UpdateLogic.expectedSum("junk\r\n${"AB".repeat(32)}  ./x.apk\r\n", "x.apk"))
    }
    private fun release(run: Int, assets: List<String>, pre: Boolean = true, draft: Boolean = false) =
        """{"tag_name":"android-v0.1.2-r$run","draft":$draft,"prerelease":$pre,"body":null,"html_url":"h","assets":[""" +
            assets.joinToString(",") { """{"name":"$it","size":5,"browser_download_url":"https://github.com/r$run/$it"}""" } + "]}"
    @Test fun releases() {
        val json = "[" + listOf(
            release(9, listOf("a.apk"), draft = true),
            release(8, listOf("SHA256SUMS.txt")),
            release(6, listOf("a.apk"), pre = false),
            release(7, listOf("size-report.json", "a.apk", "SHA256SUMS.txt")),
            """{"tag_name":"v1","assets":[]}""").joinToString(",") + "]"
        assertEquals(UpdateInfo("android-v0.1.2-r7", "0.1.2-r7", 7, "https://github.com/r7/a.apk", "a.apk", 5,
            "https://github.com/r7/SHA256SUMS.txt", "", "h", true), UpdateLogic.newestRelease(json, true))
        val stable = UpdateLogic.newestRelease(json, false)!!
        assertEquals(6, stable.run)
        assertNull(stable.sumsUrl)
        assertNull(UpdateLogic.newestRelease("[]", true))
    }
    @Test fun hosts() {
        fun ok(s: String) = UpdateLogic.allowedUrl(java.net.URL(s))
        assertTrue(ok("https://api.github.com/repos"))
        assertTrue(ok("https://github.com/a/b.apk"))
        assertTrue(ok("https://release-assets.githubusercontent.com/x?y=z"))
        assertFalse(ok("http://github.com/a/b.apk"))
        assertFalse(ok("https://github.com.example.org/a"))
        assertFalse(ok("https://github.com@example.org/a"))
        assertFalse(ok("https://evilgithubusercontent.com/a"))
    }
}
