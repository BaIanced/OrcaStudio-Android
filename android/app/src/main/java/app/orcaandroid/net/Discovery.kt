package app.orcaandroid.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

/** A printer found on the local network. */
data class DiscoveredPrinter(val name: String, val type: HostType, val address: String, val serial: String = "")

/** The address of a found service as the connection takes it: an IPv6 address needs brackets in front of a port. */
internal fun hostAndPort(host: String, port: Int) = (if (':' in host) "[$host]" else host) + if (port == 80) "" else ":$port"

/**
 * Finds printers on the LAN: Moonraker, OctoPrint and PrusaLink via mDNS/DNS-SD, Bambu Lab
 * printers via their SSDP announcements (UDP 2021), Creality printers via [CrealityMdns]. Emits each printer once while collected.
 */
class Discovery(private val context: Context) {

    fun scan(): Flow<DiscoveredPrinter> = callbackFlow {
        // Each part may be missing or refused by the system (it throws then): the others still search, and nothing leaves the flow.
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        val seen = java.util.Collections.synchronizedSet(HashSet<String>())
        fun emit(p: DiscoveredPrinter) {
            if (seen.add("${p.type}:${p.address}")) trySend(p)
        }

        // Before Android 14 only one resolve may run at a time: a second printer found meanwhile fails (already active), so ask again.
        fun resolve(found: NsdServiceInfo, type: HostType, retries: Int) {
            val listener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    if (retries > 0) launch {
                        delay(RESOLVE_RETRY_MS)
                        resolve(found, type, retries - 1)
                    }
                }
                override fun onServiceResolved(info: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    val host = info.host?.hostAddress ?: return
                    emit(DiscoveredPrinter(info.serviceName, type, hostAndPort(host, info.port)))
                }
            }
            @Suppress("DEPRECATION")
            runCatching { nsd?.resolveService(found, listener) }
        }

        val listeners = SERVICES.map { (service, type) ->
            object : NsdManager.DiscoveryListener {
                override fun onServiceFound(info: NsdServiceInfo) = resolve(info, type, RESOLVE_RETRIES)
                override fun onDiscoveryStarted(serviceType: String) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onServiceLost(info: NsdServiceInfo) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            }.also { runCatching { nsd?.discoverServices(service, NsdManager.PROTOCOL_DNS_SD, it) } }
        }

        // Bambu printers broadcast SSDP NOTIFY messages every few seconds.
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicast = runCatching { wifi?.createMulticastLock("orca-discovery")?.apply { setReferenceCounted(false); acquire() } }.getOrNull()
        val running = java.util.concurrent.atomic.AtomicBoolean(true)
        val ssdp = thread(name = "bambu-ssdp", isDaemon = true) {
            runCatching {
                DatagramSocket(null).use { socket ->
                    socket.reuseAddress = true
                    socket.broadcast = true
                    socket.soTimeout = 1_000
                    socket.bind(InetSocketAddress(2021))
                    val buf = ByteArray(2048)
                    while (running.get()) {
                        val packet = DatagramPacket(buf, buf.size)
                        try {
                            socket.receive(packet)
                        } catch (_: SocketTimeoutException) {
                            continue
                        }
                        val headers = String(packet.data, 0, packet.length).lines()
                            .mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.substring(0, it).trim().lowercase() to l.substring(it + 1).trim() } }
                            .toMap()
                        if (headers["nt"]?.contains("bambulab", ignoreCase = true) != true) continue
                        val ip = headers["location"] ?: packet.address.hostAddress ?: continue
                        emit(DiscoveredPrinter(headers["devname.bambu.com"] ?: "Bambu Lab", HostType.BAMBU, ip, headers["usn"].orEmpty()))
                    }
                }
            }
        }

        val creality = thread(name = "creality-mdns", isDaemon = true) {
            runCatching { CrealityMdns.scan(running::get) { name, address -> emit(DiscoveredPrinter(name, HostType.CREALITY, address)) } }
        }

        awaitClose {
            running.set(false)
            listeners.forEach { runCatching { nsd?.stopServiceDiscovery(it) } }
            runCatching { multicast?.release() }
            ssdp.interrupt()
            creality.interrupt()
        }
    }

    private companion object {
        const val RESOLVE_RETRY_MS = 500L
        const val RESOLVE_RETRIES = 20

        val SERVICES = listOf(
            "_moonraker._tcp." to HostType.MOONRAKER,
            "_octoprint._tcp." to HostType.OCTOPRINT,
            "_prusa-link._tcp." to HostType.PRUSALINK,
        )
    }
}
