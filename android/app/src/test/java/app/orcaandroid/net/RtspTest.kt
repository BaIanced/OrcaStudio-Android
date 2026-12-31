package app.orcaandroid.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pieces of the RTSP live view: which transport, the login, the stream description and the pictures. */
class RtspTest {
    // Only the model part of a serial number is real.
    private val x1c = "00M000000000000"
    private val p1s = "01P000000000000"
    private val unknown = "ZZZ000000000000"

    @Test fun reportedUrlDecidesTheTransport() {
        val report = BambuCameraReport("rtsps://192.0.2.1/streaming/live/1")
        assertEquals(CameraTransport.Rtsp(true, 322, "/streaming/live/1"), CameraTransport.choose(report, unknown))
        assertEquals(CameraTransport.Rtsp(true, 322, "/streaming/live/1"), CameraTransport.choose(report, p1s))
        assertEquals(CameraTransport.Rtsp(true, 1322, "/live/2"), CameraTransport.choose(BambuCameraReport("rtsps://192.0.2.1:1322/live/2"), unknown))
        assertEquals(CameraTransport.Rtsp(false, 554, "/streaming/live/1"), CameraTransport.choose(BambuCameraReport("rtsp://192.0.2.1/streaming/live/1"), unknown))
        assertEquals(CameraTransport.Off, CameraTransport.choose(BambuCameraReport("disable", "local"), x1c))
    }

    @Test fun liveviewFieldComesNext() {
        assertEquals(CameraTransport.Jpeg, CameraTransport.choose(BambuCameraReport(null, "local"), unknown))
        assertEquals(CameraTransport.Off, CameraTransport.choose(BambuCameraReport("", "disabled"), p1s))
        assertEquals(CameraTransport.Rtsp(), CameraTransport.choose(BambuCameraReport("", "rtsps"), unknown))
    }

    @Test fun modelDecidesWithoutAReport() {
        assertEquals(CameraTransport.Rtsp(), CameraTransport.choose(null, x1c))
        assertEquals(CameraTransport.Jpeg, CameraTransport.choose(null, p1s))
        assertEquals(CameraTransport.Jpeg, CameraTransport.choose(BambuCameraReport(), "030000000000000"))
        assertEquals(CameraTransport.Jpeg, CameraTransport.choose(BambuCameraReport("", "none"), "039000000000000"))
        assertEquals(CameraTransport.Rtsp(guessed = true), CameraTransport.choose(null, unknown))
        assertEquals(CameraTransport.Rtsp(guessed = true), CameraTransport.choose(null, ""))
    }

    @Test fun cameraIsReadFromTheReport() {
        val r = BambuReport()
        r.apply("""{"print":{"gcode_state":"IDLE"}}""")
        assertNull(r.status().camera)
        r.apply("""{"print":{"ipcam":{"liveview":{"local":"none"},"rtsp_url":"rtsps://192.0.2.1/streaming/live/1"}}}""")
        assertEquals(BambuCameraReport("rtsps://192.0.2.1/streaming/live/1", "none"), r.status().camera)
        // A partial report keeps the rest.
        r.apply("""{"print":{"ipcam":{"ipcam_record":"enable"}}}""")
        assertEquals(BambuCameraReport("rtsps://192.0.2.1/streaming/live/1", "none"), r.status().camera)
        r.apply("""{"print":{"ipcam":{"rtsp_url":"disable"}}}""")
        assertEquals("disable", r.status().camera?.rtspUrl)
    }

    /** The example of RFC 2617 section 3.5, with and without qop. */
    @Test fun digestMatchesRfc2617() {
        val nonce = "dcd98b7102dd2f0e8b11d0f600bfb0c093"
        fun header(extra: String) = RtspAuth.of(listOf("Digest realm=\"testrealm@host.com\", ${extra}nonce=\"$nonce\", opaque=\"5ccc\""),
            "Mufasa", "Circle Of Life", false)!!.header("GET", "/dir/index.html", "0a4f113b")
        val qop = header("qop=\"auth,auth-int\", ")
        assertTrue(qop, qop.contains("response=\"6629fae49393a05397450978507c4ef1\"") && qop.contains("nc=00000001") && qop.contains("opaque=\"5ccc\""))
        val plain = header("")
        assertTrue(plain, plain.contains("response=\"670fd8c2df070c60b045671b8b24ff02\"") && !plain.contains("cnonce"))
    }

    /** The example of RFC 7616 section 3.9.1. */
    @Test fun digestMatchesRfc7616Sha256() {
        val header = RtspAuth.of(listOf("Digest realm=\"http-auth@example.org\", qop=\"auth, auth-int\", algorithm=SHA-256, " +
            "nonce=\"7ypf/xlj9XXwfDPEoM4URrv/xwf94BcCAzFZH4GiTo0v\""), "Mufasa", "Circle of Life", false)!!
            .header("GET", "/dir/index.html", "f2/wE4q74E6zIJEtWaHKaf5wv/H5QzzpXusqGemxURZJ")
        assertTrue(header, header.contains("response=\"753927fa0e85d155564e2e272a28d1802ca10daf4496794697cf8db5856cb6c1\""))
    }

    @Test fun basicOnlyOnAnEncryptedConnection() {
        assertNull(RtspAuth.of(listOf("Basic realm=\"x\""), "u", "p", false))
        assertEquals("Basic dTpw", RtspAuth.of(listOf("Basic realm=\"x\""), "u", "p", true)!!.header("DESCRIBE", "x"))
        assertTrue(RtspAuth.of(listOf("Basic realm=\"x\"", "Digest realm=\"x\", nonce=\"1\""), "u", "p", true)!!.header("DESCRIBE", "x").startsWith("Digest"))
        assertNull(RtspAuth.of(listOf("Digest realm=\"x\", nonce=\"1\", algorithm=UNKNOWN"), "u", "p", true))
    }

    @Test fun trackFromSdp() {
        val t = RtspTrack.parse("v=0\r\na=control:*\r\nm=audio 0 RTP/AVP 97\r\na=rtpmap:97 MPEG4-GENERIC/16000\r\na=control:track2\r\n" +
            "m=video 0 RTP/AVP 96\r\na=rtpmap:96 H264/90000\r\na=fmtp:96 packetization-mode=1;profile-level-id=640028;sprop-parameter-sets=Z2QAKA==,aO4=\r\na=control:track1\r\n")!!
        assertEquals(96, t.payloadType)
        assertEquals(90_000, t.clockRate)
        assertEquals("track1", t.control)
        assertArrayEquals(byteArrayOf(0x67, 0x64, 0, 0x28), t.sps)
        assertArrayEquals(byteArrayOf(0x68, 0xEE.toByte()), t.pps)
        assertNull(RtspTrack.parse("v=0\r\nm=video 0 RTP/AVP 96\r\na=rtpmap:96 H265/90000\r\n"))
        assertNull(RtspTrack.parse("m=video 0 RTP/AVP 96\r\na=rtpmap:96 H264/90000\r\n")!!.sps)
    }

    @Test fun picturesFromSingleAggregatedAndFragmentedPackets() {
        val out = ArrayList<AccessUnit>()
        val d = H264Depacketizer(96, 90_000, out::add)
        val sps = byteArrayOf(0x67, 1, 2)
        val pps = byteArrayOf(0x68, 3)
        val idr = ByteArray(3000) { it.toByte() }.also { it[0] = 0x65 }
        var seq = 65_534
        fun next() = seq.also { seq = (seq + 1) and 0xFFFF }
        // The clock wraps between the two pictures, the sequence number inside the first.
        d.packet(Rtp.packet(next(), 0xFFFFFFFFL - 1499, false, Rtp.stapA(sps, pps)))
        Rtp.fuA(idr, 1000).let { parts -> parts.forEachIndexed { i, p -> d.packet(Rtp.packet(next(), 0xFFFFFFFFL - 1499, i == parts.size - 1, p)) } }
        d.packet(Rtp.packet(next(), 1500, true, byteArrayOf(0x41, 9)))
        assertEquals(2, out.size)
        assertEquals(3, out[0].nals.size)
        assertArrayEquals(sps, out[0].nal(NAL_SPS))
        assertArrayEquals(pps, out[0].nal(NAL_PPS))
        assertArrayEquals(idr, out[0].nal(NAL_IDR))
        assertTrue(out[0].isKey)
        assertFalse(out[1].isKey)
        assertEquals(33_333L, out[1].timeUs - out[0].timeUs)
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x41, 9), out[1].annexB())
    }

    @Test fun missingMarkerEndsAtTheNextTimestamp() {
        val out = ArrayList<AccessUnit>()
        val d = H264Depacketizer(96, 90_000, out::add)
        d.packet(Rtp.packet(1, 0, false, byteArrayOf(0x65, 1)))
        assertEquals(0, out.size)
        d.packet(Rtp.packet(2, 3000, false, byteArrayOf(0x41, 2)))
        assertEquals(1, out.size)
    }

    @Test fun damagedPicturesAreDropped() {
        val out = ArrayList<AccessUnit>()
        val d = H264Depacketizer(96, 90_000, out::add)
        val parts = Rtp.fuA(ByteArray(3000) { 7 }.also { it[0] = 0x65 }, 1000)
        d.packet(Rtp.packet(1, 0, false, parts[0]))
        d.packet(Rtp.packet(3, 0, true, parts[2]))
        d.packet(Rtp.packet(4, 3000, true, byteArrayOf(24, 0, 9, 1)))
        // Another payload type, a short packet and nonsense do no harm.
        d.packet(Rtp.packet(5, 6000, true, byteArrayOf(0x41, 1), type = 97))
        d.packet(byteArrayOf(1, 2, 3))
        d.packet(ByteArray(12) { 0xFF.toByte() })
        assertEquals(0, out.size)
        d.packet(Rtp.packet(5, 6000, true, byteArrayOf(0x41, 1)))
        assertEquals(1, out.size)
    }

    /** One picture every 100 ms. */
    private fun gate(vararg pictures: String): String {
        val gate = PictureGate()
        return pictures.mapIndexed { i, p ->
            val nal = byteArrayOf(if ('K' in p) 0x65 else 0x41, 1)
            if (gate.skips(AccessUnit(listOf(nal), i * 100_000L, afterLoss = '!' in p))) "-" else "x".also { gate.decoded() }
        }.joinToString("")
    }

    /** K: a full picture, p: one that changes the one before, !: after a lost one. */
    @Test fun aLostPictureHoldsTheViewUntilTheNextFullOne() {
        assertEquals("--xx", gate("p", "p", "K", "p"))
        assertEquals("xx--xx", gate("K", "p", "p!", "p", "K", "p"))
        // A full one needs no earlier one.
        assertEquals("xxx", gate("K", "K!", "p"))
        // None comes for 3 s: on with what there is.
        assertEquals("x" + "-".repeat(30) + "xx", gate("K", "p!", *Array(31) { "p" }))
        // At the start it waits as long as it takes.
        assertEquals("-".repeat(40), gate(*Array(40) { "p" }))
    }

    @Test fun aLossIsToldWithTheNextPicture() {
        val out = ArrayList<AccessUnit>()
        val d = H264Depacketizer(96, 90_000, out::add)
        d.packet(Rtp.packet(1, 0, true, byteArrayOf(0x65, 1)))
        d.packet(Rtp.packet(2, 3000, true, byteArrayOf(0x41, 1)))
        // Packet 3 is missing: the picture it was part of goes, or the one after it.
        d.packet(Rtp.packet(4, 9000, true, byteArrayOf(0x41, 2)))
        d.packet(Rtp.packet(5, 12000, true, byteArrayOf(0x41, 3)))
        d.packet(Rtp.packet(6, 15000, true, byteArrayOf(0x41, 4)))
        assertEquals(listOf("1 false", "1 false", "3 true", "4 false"), out.map { "${it.nals[0][1]} ${it.afterLoss}" })
    }

    /** Lost, repeated and swapped packets cost pictures, but none comes out changed; altered ones do no harm. Fixed seed. */
    @Test fun brokenPacketsNeverChangeAPicture() {
        val random = java.util.Random(10)
        val sent = (0 until 40).map { n ->
            val nal = ByteArray(200 + random.nextInt(3000)).also { random.nextBytes(it); it[0] = if (n % 8 == 0) 0x65 else 0x41 }
            if (n % 8 == 0) listOf(byteArrayOf(0x67, n.toByte()), byteArrayOf(0x68, 3), nal) else listOf(nal)
        }
        var seq = 65_500
        val packets = sent.flatMapIndexed { n, nals ->
            val parts = (if (nals.size > 1) listOf(Rtp.stapA(nals[0], nals[1])) else emptyList()) + Rtp.fuA(nals.last(), 400)
            parts.mapIndexed { i, p -> Rtp.packet(seq and 0xFFFF, n * 3000L, i == parts.size - 1, p).also { seq++ } }
        }
        val pictures = sent.map { AccessUnit(it, 0).annexB().toList() }.toSet()
        fun run(list: List<ByteArray>) = ArrayList<AccessUnit>().also { out -> H264Depacketizer(96, 90_000, out::add).run { list.forEach(::packet) } }
        assertEquals(sent.size, run(packets).size)
        repeat(300) {
            val list = packets.toMutableList()
            repeat(1 + random.nextInt(4)) {
                // The first packet stays: nothing before it tells that one is missing.
                val at = 1 + random.nextInt(list.size - 2)
                when (random.nextInt(3)) {
                    0 -> list.removeAt(at)
                    1 -> list.add(at, list[at])
                    else -> java.util.Collections.swap(list, at, at + 1)
                }
            }
            for (u in run(list)) assertTrue("a changed picture", u.annexB().toList() in pictures)
            // Cut and altered bytes: anything may come out, but no exception.
            run(packets.map { p ->
                val cut = if (random.nextInt(10) == 0) p.copyOf(random.nextInt(p.size + 1)) else p.copyOf()
                if (cut.isNotEmpty() && random.nextInt(5) == 0) cut[random.nextInt(minOf(cut.size, 20))] = random.nextInt(256).toByte()
                cut
            })
        }
    }
}

/** RTP packets as a camera sends them. */
internal object Rtp {
    fun packet(seq: Int, stamp: Long, marker: Boolean, payload: ByteArray, type: Int = 96): ByteArray =
        byteArrayOf(0x80.toByte(), (type or if (marker) 0x80 else 0).toByte(), (seq shr 8).toByte(), seq.toByte(),
            (stamp shr 24).toByte(), (stamp shr 16).toByte(), (stamp shr 8).toByte(), stamp.toByte(), 0, 0, 0, 1) + payload

    fun stapA(vararg nals: ByteArray): ByteArray =
        nals.fold(byteArrayOf(0x78)) { all, n -> all + byteArrayOf((n.size shr 8).toByte(), n.size.toByte()) + n }

    fun fuA(nal: ByteArray, size: Int): List<ByteArray> {
        val chunks = nal.drop(1).chunked(size)
        return chunks.mapIndexed { i, c ->
            val flags = (if (i == 0) 0x80 else 0) or (if (i == chunks.size - 1) 0x40 else 0)
            byteArrayOf(((nal[0].toInt() and 0x60) or 28).toByte(), (flags or (nal[0].toInt() and 0x1F)).toByte()) + c.toByteArray()
        }
    }
}
