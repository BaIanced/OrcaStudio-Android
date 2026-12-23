package app.orcaandroid.net

import app.orcaandroid.net.BambuCamera.CameraException
import app.orcaandroid.net.BambuCamera.CameraException.Kind
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Live view of an X1/H2/X2/P2-style Bambu printer on the LAN: H.264 over RTSP inside TLS (the desktop opens
 * rtsps://bblp:<access code>@<ip>/streaming/live/1, MediaPlayCtrl.cpp). The certificate is self-signed, as on port 6000.
 */
internal object RtspCamera {
    private const val LOGIN_USER = "bblp"

    /**
     * Streams until cancelled, which closes the connection at once; throws [CameraException] when the connection
     * can't be made or drops. The callbacks run on the reading thread.
     */
    suspend fun stream(
        host: String,
        accessCode: String,
        transport: CameraTransport.Rtsp,
        onTrack: (RtspTrack) -> Unit,
        onPicture: (AccessUnit) -> Unit,
    ): Unit = withContext(Dispatchers.IO) {
        val raw = Socket()
        var secure: Socket? = null
        var client: RtspClient? = null
        // Reads block, so a cancelled view is ended from here by closing the socket under them.
        val closer = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                    runCatching { client?.teardown() }
                    runCatching { raw.close() }
                    runCatching { secure?.close() }
                }
            }
        }
        try {
            val socket = try {
                raw.connect(InetSocketAddress(host, transport.port), 6000)
                raw.soTimeout = 15000
                if (!transport.tls) raw
                else (BambuCamera.sockets.createSocket(raw, host, transport.port, true) as javax.net.ssl.SSLSocket).also {
                    secure = it
                    it.startHandshake()
                }
            } catch (e: IOException) {
                ensureActive()
                // The printer is there but nothing listens: that is what a switched-off live view looks like.
                throw CameraException(if (refused(e)) Kind.LIVEVIEW_OFF else Kind.UNREACHABLE, e)
            }
            val scheme = if (transport.tls) "rtsps" else "rtsp"
            RtspClient(socket.getInputStream(), socket.getOutputStream(), "$scheme://$host:${transport.port}${transport.path}",
                LOGIN_USER, accessCode, transport.tls).also { client = it }.play(onTrack, onPicture)
        } catch (e: CameraException) {
            throw e
        } catch (e: RtspClient.StatusException) {
            ensureActive()
            throw CameraException(if (e.status == 401 || e.status == 403) Kind.REJECTED else Kind.BROKEN, e)
        } catch (e: IOException) {
            ensureActive()
            throw CameraException(Kind.BROKEN, e)
        } catch (e: IllegalStateException) {
            // MediaCodec's errors, from the callbacks.
            ensureActive()
            throw CameraException(Kind.BROKEN, e)
        } finally {
            closer.cancel()
        }
    }

    /** Android reports an unreachable network as a ConnectException too, so the reason is read from the text. */
    private fun refused(e: IOException) = e is ConnectException && e.message.orEmpty().let {
        it.contains("ECONNREFUSED") || it.contains("connection refused", ignoreCase = true)
    }
}
