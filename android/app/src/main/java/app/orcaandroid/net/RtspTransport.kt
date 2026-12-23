package app.orcaandroid.net

import java.net.URI

/** The camera part of a printer's report (its "ipcam" object); null fields were not reported. */
data class BambuCameraReport(
    /** `ipcam.rtsp_url`: "rtsps://<ip>/streaming/live/1", or "disable" while the live view is switched off. */
    val rtspUrl: String? = null,
    /** `ipcam.liveview.local`: "local" (JPEG stream), "rtsps", "rtsp", "disabled" or "none". */
    val liveviewLocal: String? = null,
)

/** How a Bambu printer serves its live view on the LAN. */
internal sealed interface CameraTransport {
    /** The printer says its LAN live view is switched off. */
    data object Off : CameraTransport

    /** JPEG pictures over TLS on port 6000 ([BambuCamera]): the P1 and A1 series and the A2L. */
    data object Jpeg : CameraTransport

    /**
     * H.264 over RTSP ([RtspCamera]): the X1, H2, X2 and P2 series. [guessed]: neither the report nor the
     * serial number says so, and a closed port means the printer may still have the JPEG stream.
     */
    data class Rtsp(val tls: Boolean = true, val port: Int = RTSPS_PORT, val path: String = LIVE_PATH, val guessed: Boolean = false) : CameraTransport

    companion object {
        /** rtsp_url usually names no port; the printers listen here. */
        const val RTSPS_PORT = 322
        private const val RTSP_PORT = 554
        private const val LIVE_PATH = "/streaming/live/1"

        /**
         * As the desktop decides it (DeviceManager.cpp: `ipcam.liveview.local`, overridden by `ipcam.rtsp_url`),
         * else by the model in the [serial] number. The address always is the one the user typed, as on the desktop.
         */
        fun choose(report: BambuCameraReport?, serial: String): CameraTransport {
            val url = report?.rtspUrl?.trim().orEmpty()
            when {
                url == "disable" -> return Off
                url.startsWith("rtsps", ignoreCase = true) -> return fromUrl(url, true)
                url.startsWith("rtsp", ignoreCase = true) -> return fromUrl(url, false)
            }
            when (report?.liveviewLocal) {
                "disabled" -> return Off
                "local" -> return Jpeg
                "rtsps" -> return Rtsp()
                "rtsp" -> return Rtsp(tls = false, port = RTSP_PORT)
            }
            return when (PrinterModel.hasRtspCamera(serial)) {
                true -> Rtsp()
                false -> Jpeg
                null -> Rtsp(guessed = true)
            }
        }

        private fun fromUrl(url: String, tls: Boolean): Rtsp {
            val uri = runCatching { URI(url) }.getOrNull()
            return Rtsp(tls, uri?.port?.takeIf { it in 1..65535 } ?: if (tls) RTSPS_PORT else RTSP_PORT,
                uri?.rawPath?.takeIf { it.length > 1 } ?: LIVE_PATH)
        }
    }
}
