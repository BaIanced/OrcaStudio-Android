package app.orcaandroid.net

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * Finds Creality printers as the desktop does (CrealityHostDiscovery.cpp, cxmdns.cpp): asked for all service types, they answer with
 * a type of their own, "_Creality-543324280CDB19._udp.local.". NsdManager cannot search for that: the name is part of the type.
 */
internal object CrealityMdns {
    private const val ASK_EVERY_MS = 5_000L
    private const val PTR = 12
    private val ALL_TYPES = listOf("_services", "_dns-sd", "_udp", "local")

    /** Asks until [running] ends, and hands on each answer (also repeated ones) as name and address. */
    fun scan(running: () -> Boolean, found: (name: String, address: String) -> Unit) {
        // On a port of our own, so the answers come straight back to it.
        DatagramSocket().use { socket ->
            socket.soTimeout = 1_000
            val query = query()
            val buf = ByteArray(9_000)
            var asked = 0L
            while (running()) {
                val now = System.nanoTime() / 1_000_000
                if (asked == 0L || now - asked >= ASK_EVERY_MS) {
                    asked = now
                    // No network yet: ask again later.
                    try { socket.send(DatagramPacket(query, query.size, InetAddress.getByName("224.0.0.251"), 5353)) } catch (_: IOException) {}
                }
                val packet = DatagramPacket(buf, buf.size)
                try { socket.receive(packet) } catch (_: SocketTimeoutException) { continue }
                val address = packet.address.hostAddress ?: continue
                printerIn(buf, packet.length)?.let { found(it, address) }
            }
        }
    }

    /** The PTR question for all service types; the top bit of the class asks for a direct answer. */
    fun query(): ByteArray = ByteArrayOutputStream().apply {
        write(byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        ALL_TYPES.forEach { write(it.length); write(it.toByteArray()) }
        write(byteArrayOf(0, 0, PTR.toByte(), 0x80.toByte(), 1))
    }.toByteArray()

    /** The name of the Creality printer that sent this answer ("Creality DB19", after the end of its id), else null. */
    fun printerIn(packet: ByteArray, length: Int): String? = try {
        Reader(packet, length).run {
            // An answer (the top bit of the flags), and to the ID 0 the query has.
            if (u16() != 0 || u16() and 0x8000 == 0) return null
            val questions = u16()
            val answers = u16()
            at = 12
            repeat(questions) { name(); at += 4 }
            var printer: String? = null
            for (i in 0 until answers) {
                val asked = name()
                val type = u16()
                at += 6
                val end = u16().let { at + it }
                if (type == PTR && asked.map(String::lowercase) == ALL_TYPES)
                    printer = name().firstOrNull()?.removePrefix("_")?.takeIf { it.startsWith("creality", ignoreCase = true) } ?: printer
                at = end
            }
            printer?.let { "Creality " + it.substringAfterLast('-', "").takeLast(4) }?.trim()
        }
    } catch (_: IndexOutOfBoundsException) {
        null
    }

    private class Reader(private val data: ByteArray, private val length: Int) {
        var at = 0

        fun u8(): Int {
            if (at >= length) throw IndexOutOfBoundsException()
            return data[at++].toInt() and 0xFF
        }

        fun u16() = (u8() shl 8) or u8()

        /** The labels of the name here; pointers to earlier names are followed, a loop of them is an error. */
        fun name(): List<String> {
            val labels = ArrayList<String>()
            var after = -1
            var jumps = 0
            while (true) {
                val n = u8()
                if (n == 0) break
                if (n and 0xC0 == 0xC0) {
                    val to = ((n and 0x3F) shl 8) or u8()
                    if (after < 0) after = at
                    if (++jumps > 16) throw IndexOutOfBoundsException()
                    at = to
                } else {
                    if (at + n > length) throw IndexOutOfBoundsException()
                    labels += String(data, at, n)
                    at += n
                }
            }
            if (after >= 0) at = after
            return labels
        }
    }
}
