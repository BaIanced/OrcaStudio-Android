package app.orcaandroid.net

import java.net.InetAddress
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import org.junit.Assert.assertFalse
import org.junit.Test

/** What the MQTT client does with a packet no printer sends. */
class MqttClientTest {
    /** The header of a 256 MB packet: taking that much memory for it ended the app. */
    @Test
    fun aHugePacketEndsTheConnection() {
        FakeBambuPrinter.context.serverSocketFactory.createServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            thread(isDaemon = true) {
                runCatching {
                    val s = server.accept() as SSLSocket
                    s.inputStream.read(ByteArray(1024))
                    s.outputStream.write(byteArrayOf(0x20, 2, 0, 0, 0x30, -1, -1, -1, 0x7F))
                    s.outputStream.flush()
                    Thread.sleep(10_000)
                }
            }
            val client = MqttClient("127.0.0.1", server.localPort, "id", "u", "p") { _, _ -> }
            client.connect()
            val until = System.nanoTime() + 3_000_000_000L
            while (client.isConnected && System.nanoTime() < until) Thread.sleep(20)
            assertFalse(client.isConnected)
            client.close()
        }
    }
}
