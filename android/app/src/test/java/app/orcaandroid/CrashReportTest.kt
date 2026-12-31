package app.orcaandroid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import kotlin.random.Random

class CrashReportTest {
    private fun varint(v: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var x = v
        while (x and 0x7f.toLong().inv() != 0L) {
            out.write(((x and 0x7f) or 0x80).toInt())
            x = x ushr 7
        }
        out.write(x.toInt())
        return out.toByteArray()
    }

    private fun num(field: Int, v: Long) = varint(field.toLong() shl 3) + varint(v)
    private fun msg(field: Int, vararg parts: ByteArray): ByteArray {
        val body = parts.fold(ByteArray(0), ByteArray::plus)
        return varint((field.toLong() shl 3) or 2) + varint(body.size.toLong()) + body
    }
    private fun str(field: Int, s: String) = msg(field, s.toByteArray())

    private val tombstone = num(6, 42) +
        msg(10, num(1, 11), str(2, "SIGSEGV"), num(3, 1), str(4, "SEGV_MAPERR"), num(8, 1), num(9, 0x10)) +
        str(14, "assertion failed reading /storage/emulated/0/Download/My secret vase.stl: bad") +
        msg(16, num(1, 7), msg(2, str(2, "other"), msg(4, str(6, "/system/lib64/libc.so")))) +
        msg(16, num(1, 42), msg(2, num(1, 42), str(2, "SliceThread"),
            msg(4, num(1, 0x1234), str(4, "Slic3r::Print::process()"), num(5, 88), str(6, "/data/app/~~abc==/x/lib/arm64/liborca_jni.so"), str(8, "0123abcd")),
            msg(4, num(1, 0x20), str(6, "/storage/emulated/0/private.bin")))) +
        msg(18, str(1, "main log with secrets"))

    @Test fun tombstoneNamesSignalLibraryAndOffset() {
        val s = Tombstone.summary(tombstone)!!
        assertTrue(s, "Signal 11 (SIGSEGV), code SEGV_MAPERR, fault address 0x10" in s)
        assertTrue(s, "Thread: SliceThread" in s)
        assertTrue(s, "#00 pc 0000000000001234  liborca_jni.so (Slic3r::Print::process()+88) (BuildId: 0123abcd)" in s)
        assertTrue(s, "#01 pc 0000000000000020  <other>" in s)
        assertFalse(s, "secrets" in s || "libc.so" in s || "private" in s)
        assertFalse(CrashReport.redact(s), "vase" in CrashReport.redact(s))
    }

    @Test fun tombstoneCutOffKeepsWhatIsThere() {
        for (n in 0..tombstone.size) Tombstone.summary(tombstone.copyOf(n))
        val cut = String(tombstone, Charsets.ISO_8859_1).indexOf("SliceThread") + 40
        val s = Tombstone.summary(tombstone.copyOf(cut))!!
        assertTrue(s, "SIGSEGV" in s && "Thread: SliceThread" in s)
    }

    @Test fun tombstoneGarbageGivesNothing() {
        assertNull(Tombstone.summary(ByteArray(0)))
        assertNull(Tombstone.summary("not a tombstone at all".toByteArray()))
        assertNull(Tombstone.summary(ByteArray(4096) { -1 }))
        val random = Random(1)
        repeat(500) { assertNull(Tombstone.summary(random.nextBytes(random.nextInt(600)))) }
    }

    @Test fun traceIsCapped() {
        assertEquals(1000, CrashReport.readCapped(ByteArray(200_000).inputStream(), 1000).size)
        assertEquals(10, CrashReport.readCapped(ByteArray(10).inputStream(), 1000).size)
    }

    @Test fun anrKeepsMainAndTheLockHolder() {
        val trace = """
            |----- pid 1 -----
            |"Signal Catcher" daemon prio=10 tid=2 Runnable
            |  at x.Y.z(Y.kt:1)
            |
            |"main" prio=5 tid=1 Blocked
            |  | group="main" sCount=1
            |  at app.orcaandroid.Foo.bar(Foo.kt:12)
            |  - waiting to lock <0x1> (a java.lang.Object) held by thread 12
            |  native: #00 pc 0001  /apex/com.android.runtime/lib64/bionic/libc.so (syscall+32)
            |
            |"worker" prio=5 tid=12 Sleeping
            |  at app.orcaandroid.Foo.hold(Foo.kt:20)
            |""".trimMargin()
        val s = AnrTrace.mainThread(trace)!!
        assertTrue(s, "Foo.bar" in s && "Foo.hold" in s && "pc 0001  libc.so (syscall+32)" in s)
        assertFalse(s, "Signal Catcher" in s || "sCount" in s)
        assertNull(AnrTrace.mainThread("garbage"))
    }

    @Test fun redactTakesOutPrivateData() {
        val text = listOf(
            "java.io.FileNotFoundException: /storage/emulated/0/Download/My secret vase.stl: open failed",
            "could not open benchy_of_bob.3mf",
            "connect to 192.168.1.50:8883 and fe80::1a2b:3cff:fe4d:5e6f failed",
            "Unable to resolve host \"bobs-printer\": http://bob:pw@host/api?apikey=abc",
            "access code: 12345678, serial=01P00A123456789, user bob@example.com",
            "token eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9",
            "code 87654321 at content://com.android.providers/document/secret",
        ).joinToString("\n")
        val s = CrashReport.redact(text)
        for (secret in listOf("vase", "benchy", "192.168", "fe4d", "bobs", "pw@", "12345678", "01P00A", "example.com", "eyJhb", "87654321", "document"))
            assertFalse("$secret in $s", secret in s)
        assertTrue(s, "open failed" in s)
    }

    @Test fun redactFindsLabelsInsideLongerNames() {
        val s = CrashReport.redact(listOf(
            """org.json.JSONException: Value {"dev_access_code":"madeup1","dev_name":"x"} of type org.json.JSONObject""",
            """body {\"access_code\":\"madeup2\",\"n\":1}""",
            "printhost_password=hunter2; printhost_apikey = K3Y, printhost_user: bob",
            "https_ticket=t1cket refresh_token: 'r3fresh'",
        ).joinToString("\n"))
        for (secret in listOf("madeup1", "madeup2", "hunter2", "K3Y", "bob", "t1cket", "r3fresh")) assertFalse("$secret in $s", secret in s)
        assertTrue(s, "of type org.json.JSONObject" in s && """\"n\":1""" in s)
    }

    @Test fun redactKeepsFrames() {
        val frames = "java.lang.IllegalStateException: boom\n\tat app.orcaandroid.ui.Foo.step(Foo.kt:12)\n" +
            "#00 pc 0000000000001234  liborca_jni.so (_ZN6Slic3r5Print7processEPNSt6__ndk113unordered_mapE+88)"
        assertEquals(frames, CrashReport.redact(frames))
    }

    @Test fun headerHasBuildDeviceAndAndroid() {
        assertEquals("Orca-Android 0.2.0-r7 (build 7)\nDevice: Maker M1\nAndroid: 15 (API 35)\n\n",
            CrashReport.header("0.2.0-r7", 7, "Maker M1", "15 (API 35)"))
    }

    @Test fun issueUrlEncodesTheFields() {
        val url = CrashReport.issueUrl("https://github.com/o/r/", "0.2.0-r7", "Maker A&B #1+", "15 (API 35)")
        assertTrue(url, url.startsWith("https://github.com/o/r/issues/new?template=bug_report.yml&build=0.2.0-r7&device="))
        assertFalse(url, ' ' in url || '+' in url || '#' in url)
        assertEquals("Maker A&B #1+, Android 15 (API 35)", URLDecoder.decode(url.substringAfter("&device="), "UTF-8"))
    }
}
