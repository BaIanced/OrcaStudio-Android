package app.orcaandroid.net

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.view.Surface
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shows the stream on [surface] until cancelled; [onSize] gets the picture's size with the first picture, on a background thread. */
internal suspend fun RtspCamera.show(host: String, accessCode: String, transport: CameraTransport.Rtsp, surface: Surface, onSize: (Int, Int) -> Unit) =
    withContext(Dispatchers.IO) {
        val decoder = RtspDecoder(surface, onSize)
        try {
            stream(host, accessCode, transport, decoder::track, decoder::picture)
        } finally {
            decoder.release()
        }
    }

/** Decodes H.264 pictures onto a surface. Not thread-safe. */
private class RtspDecoder(private val surface: Surface, private val onSize: (Int, Int) -> Unit) {
    private var codec: MediaCodec? = null
    private var sps: ByteArray? = null
    private var pps: ByteArray? = null
    private var waitForKey = true
    private val info = MediaCodec.BufferInfo()

    fun track(t: RtspTrack) {
        sps = t.sps
        pps = t.pps
    }

    fun picture(u: AccessUnit) {
        u.nal(NAL_SPS)?.let { sps = it }
        u.nal(NAL_PPS)?.let { pps = it }
        // Decoding can only start at a picture that needs no earlier one.
        if (waitForKey && !u.isKey && u.nal(NAL_SPS) == null) return
        val c = codec ?: start(sps ?: return, pps ?: return)
        val data = u.annexB()
        var index = -1
        for (attempt in 0 until 25) {
            drain(c)
            index = c.dequeueInputBuffer(20_000)
            if (index >= 0) break
        }
        val buffer = if (index >= 0) c.getInputBuffer(index) else null
        if (buffer == null || buffer.capacity() < data.size) {
            // The pictures after a skipped one build on it, so go on at the next full one.
            if (index >= 0) c.queueInputBuffer(index, 0, 0, u.timeUs, 0)
            waitForKey = true
            return
        }
        buffer.clear()
        buffer.put(data)
        c.queueInputBuffer(index, 0, data.size, u.timeUs, 0)
        waitForKey = false
        drain(c)
    }

    private fun start(sps: ByteArray, pps: ByteArray): MediaCodec {
        // The real size comes from the parameter sets; the decoder reports it with its first picture.
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 1920, 1080).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(AccessUnit.START_CODE + sps))
            setByteBuffer("csd-1", ByteBuffer.wrap(AccessUnit.START_CODE + pps))
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 2 * 1024 * 1024)
            if (Build.VERSION.SDK_INT >= 30) setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        }
        val c = try {
            MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        } catch (e: IllegalArgumentException) {
            throw IllegalStateException(e)
        }
        codec = c
        try {
            c.configure(format, surface, null, 0)
        } catch (e: IllegalArgumentException) {
            // Also thrown when the surface is gone.
            throw IllegalStateException(e)
        }
        c.start()
        return c
    }

    private fun drain(c: MediaCodec) {
        while (true) {
            val i = c.dequeueOutputBuffer(info, 0)
            when {
                i >= 0 -> c.releaseOutputBuffer(i, info.size > 0)
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> size(c.outputFormat)
                i == MediaCodec.INFO_TRY_AGAIN_LATER -> return
            }
        }
    }

    private fun size(f: MediaFormat) {
        fun span(from: String, to: String, whole: String) =
            if (f.containsKey(from) && f.containsKey(to)) f.getInteger(to) - f.getInteger(from) + 1 else f.getInteger(whole)
        val w = span("crop-left", "crop-right", MediaFormat.KEY_WIDTH)
        val h = span("crop-top", "crop-bottom", MediaFormat.KEY_HEIGHT)
        if (w > 0 && h > 0) onSize(w, h)
    }

    fun release() {
        codec?.let { c ->
            runCatching { c.stop() }
            runCatching { c.release() }
        }
        codec = null
    }
}
