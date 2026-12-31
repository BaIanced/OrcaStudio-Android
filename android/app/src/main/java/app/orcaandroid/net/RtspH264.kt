package app.orcaandroid.net

import java.io.ByteArrayOutputStream
import java.util.Base64

/** The H.264 track of a stream's SDP description. */
internal class RtspTrack(val payloadType: Int, val clockRate: Int, val control: String, val sps: ByteArray?, val pps: ByteArray?) {
    companion object {
        /** The first H.264 video track in [sdp], or null. */
        fun parse(sdp: String): RtspTrack? {
            // Each media section starts at its "m=" line.
            val sections = ArrayList<MutableList<String>>()
            for (line in sdp.lines().map { it.trim() }) {
                if (line.startsWith("m=")) sections += mutableListOf(line) else sections.lastOrNull()?.add(line)
            }
            return sections.filter { it[0].startsWith("m=video") }.firstNotNullOfOrNull(::track)
        }

        private fun track(lines: List<String>): RtspTrack? {
            fun attribute(name: String) = lines.filter { it.startsWith("a=$name:") }.map { it.substringAfter(':').trim() }
            val (type, rate) = attribute("rtpmap").firstNotNullOfOrNull { map ->
                val codec = map.substringAfter(' ', "").trim().split('/')
                val type = map.substringBefore(' ').toIntOrNull()
                if (type == null || !codec[0].equals("H264", ignoreCase = true)) null
                else type to (codec.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 } ?: 90_000)
            } ?: return null
            val sets = attribute("fmtp").firstOrNull { it.substringBefore(' ') == type.toString() }.orEmpty().substringAfter(' ', "").split(';')
                .map { it.trim() }.firstOrNull { it.startsWith("sprop-parameter-sets=", ignoreCase = true) }.orEmpty().substringAfter('=', "").split(',')
                .mapNotNull { set -> runCatching { Base64.getDecoder().decode(set.trim()) }.getOrNull()?.takeIf { it.isNotEmpty() } }
            return RtspTrack(type, rate, attribute("control").firstOrNull().orEmpty(),
                sets.firstOrNull { nalType(it[0]) == NAL_SPS }, sets.firstOrNull { nalType(it[0]) == NAL_PPS })
        }
    }
}

internal const val NAL_IDR = 5
internal const val NAL_SPS = 7
internal const val NAL_PPS = 8
internal fun nalType(first: Byte) = first.toInt() and 0x1F

/** One picture: its NAL units, and the time from the RTP clock. [afterLoss]: a picture right before it was lost. */
internal class AccessUnit(val nals: List<ByteArray>, val timeUs: Long, val afterLoss: Boolean = false) {
    val isKey get() = nals.any { nalType(it[0]) == NAL_IDR }
    fun nal(type: Int) = nals.firstOrNull { nalType(it[0]) == type }

    /** Annex B: every NAL unit behind a start code, as MediaCodec takes it. */
    fun annexB(): ByteArray = ByteArrayOutputStream(nals.sumOf { it.size + 4 }).apply { nals.forEach { write(START_CODE); write(it) } }.toByteArray()

    companion object {
        val START_CODE = byteArrayOf(0, 0, 0, 1)
    }
}

/**
 * Which pictures the decoder leaves out: most of them only change the one before, so decoding starts at a full one and goes on at
 * the next full one after a gap. For a lost picture that wait has an end, as a camera may send full ones rarely: moving with
 * smears is better than a still picture then.
 */
internal class PictureGate {
    private var waiting = true
    private var untilUs: Long? = null

    fun skips(u: AccessUnit): Boolean {
        if (u.afterLoss && !waiting) { waiting = true; untilUs = u.timeUs + MAX_WAIT_US }
        return waiting && !u.isKey && u.nal(NAL_SPS) == null && untilUs.let { it == null || u.timeUs < it }
    }

    /** The picture that was not skipped went in. */
    fun decoded() { waiting = false; untilUs = null }

    /** It did not: the pictures after it build on it. */
    fun missed() { waiting = true; untilUs = null }

    private companion object { const val MAX_WAIT_US = 3_000_000L }
}

/**
 * Puts pictures together from RTP packets (RFC 6184, packetization mode 1: single NAL units, STAP-A, FU-A).
 * A picture that misses a packet is dropped.
 */
internal class H264Depacketizer(private val payloadType: Int, private val clockRate: Int, private val onPicture: (AccessUnit) -> Unit) {
    private val nals = ArrayList<ByteArray>()
    private var size = 0
    private var fragment: ByteArrayOutputStream? = null
    private var damaged = false
    private var lost = false
    private var lastSeq = -1
    private var lastStamp = 0L
    private var ticks = 0L

    fun packet(p: ByteArray) {
        if (p.size < 12 || (p[0].toInt() shr 6) and 3 != 2 || (p[1].toInt() and 0x7F) != payloadType) return
        var start = 12 + (p[0].toInt() and 0xF) * 4
        if (p[0].toInt() and 0x10 != 0) {
            if (p.size < start + 4) return
            start += 4 + u16(p, start + 2) * 4
        }
        val end = if (p[0].toInt() and 0x20 != 0) p.size - (p[p.size - 1].toInt() and 0xFF) else p.size
        val seq = u16(p, 2)
        val stamp = (u16(p, 4).toLong() shl 16) or u16(p, 6).toLong()
        val gap = lastSeq >= 0 && seq != ((lastSeq + 1) and 0xFFFF)
        if (lastSeq < 0) lastStamp = stamp
        lastSeq = seq
        // The lost packet can belong to the picture before or to this one, so both count as damaged.
        if (gap) damaged = true
        if (stamp != lastStamp) {
            finish()
            // The 32-bit clock wraps; the signed difference carries on across it.
            ticks += (stamp - lastStamp).toInt()
            lastStamp = stamp
            damaged = gap
        }
        if (start < end) payload(p, start, end)
        if (p[1].toInt() and 0x80 != 0) finish()
    }

    private fun payload(p: ByteArray, start: Int, end: Int) {
        when (nalType(p[start])) {
            in 1..23 -> add(p.copyOfRange(start, end))
            24 -> {
                var at = start + 1
                while (at + 2 <= end) {
                    val length = u16(p, at)
                    at += 2
                    if (length == 0 || at + length > end) { damaged = true; return }
                    add(p.copyOfRange(at, at + length))
                    at += length
                }
            }
            28 -> {
                if (end - start < 2) { damaged = true; return }
                val header = p[start + 1].toInt()
                if (header and 0x80 != 0) {
                    fragment = ByteArrayOutputStream().apply { write((p[start].toInt() and 0xE0) or (header and 0x1F)) }
                }
                val f = fragment
                if (f == null || size + f.size() + end - start > MAX_PICTURE) { damaged = true; fragment = null; return }
                f.write(p, start + 2, end - start - 2)
                if (header and 0x40 != 0) { fragment = null; add(f.toByteArray()) }
            }
            else -> damaged = true
        }
    }

    private fun add(nal: ByteArray) {
        if (size + nal.size > MAX_PICTURE) { damaged = true; return }
        size += nal.size
        nals += nal
    }

    private fun finish() {
        if (damaged || fragment != null) lost = true
        else if (nals.isNotEmpty()) {
            onPicture(AccessUnit(nals.toList(), ticks * 1_000_000 / clockRate, lost))
            lost = false
        }
        nals.clear()
        size = 0
        fragment = null
        damaged = false
    }

    private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)

    private companion object {
        const val MAX_PICTURE = 8_000_000
    }
}
