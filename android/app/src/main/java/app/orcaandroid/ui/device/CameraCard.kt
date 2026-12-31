package app.orcaandroid.ui.device

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.os.Build
import android.provider.MediaStore
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.orcaandroid.R
import app.orcaandroid.net.BambuCamera
import app.orcaandroid.net.BambuCameraReport
import app.orcaandroid.net.CameraTransport
import app.orcaandroid.net.HostType
import app.orcaandroid.net.PrintHost
import app.orcaandroid.net.PrinterConnection
import app.orcaandroid.net.RtspCamera
import app.orcaandroid.net.show
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/** The printer's camera: Bambu's video stream ([camera]: what the printer reports about it), still pictures for Moonraker and PrusaLink. */
@Composable
internal fun CameraCard(connection: PrinterConnection, camera: BambuCameraReport? = null) {
    if (connection.type == HostType.MOONRAKER || connection.type == HostType.PRUSALINK) SnapshotCameraCard(connection)
    else BambuCameraCard(connection, camera)
}

/**
 * Still pictures every two seconds while switched on and the card is visible. Nothing is shown when
 * the printer reports no camera.
 */
@Composable
private fun SnapshotCameraCard(connection: PrinterConnection) {
    val host = remember(connection) { PrintHost.create(connection) }
    var live by remember(connection) { mutableStateOf(false) }
    var frame by remember(connection) { mutableStateOf<Bitmap?>(null) }
    var failure by remember(connection) { mutableStateOf<Int?>(null) }
    var present by remember(connection) { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current

    // One question up front, so a printer without a camera gets no card. An unreachable one keeps it.
    LaunchedEffect(connection) {
        present = withContext(Dispatchers.IO) { runCatching { host.cameraSnapshot() != null }.getOrDefault(true) }
    }
    LaunchedEffect(live, connection, owner) {
        if (!live) return@LaunchedEffect
        failure = null
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (live) {
                try {
                    val picture = withContext(Dispatchers.IO) {
                        val bytes = host.cameraSnapshot() ?: return@withContext null
                        // Empty: the camera has no picture yet.
                        if (bytes.isEmpty()) return@withContext Result.success(null)
                        Result.success(BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IOException("Not a picture"))
                    }
                    if (picture == null) {
                        present = false
                        live = false
                    } else picture.getOrNull()?.let { frame = it }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Whatever a printer or proxy sends back must not take the app down.
                    failure = if (e is ConnectException || e is UnknownHostException || e is NoRouteToHostException) R.string.camera_unreachable
                    else R.string.camera_broken
                    live = false
                }
                delay(2_000)
            }
        }
    }

    if (present) CameraPanel(live, frame, failure, Modifier.heightIn(max = 240.dp)) { live = !live }
}

/**
 * Live view of a Bambu printer's camera over the LAN. It only connects while the view is switched on
 * and this card is on screen: the printer serves one stream at a time and the picture is large.
 */
@Composable
private fun BambuCameraCard(connection: PrinterConnection, camera: BambuCameraReport?) {
    var live by remember { mutableStateOf(false) }
    var frame by remember { mutableStateOf<Bitmap?>(null) }
    var failure by remember { mutableStateOf<BambuCamera.CameraException.Kind?>(null) }
    // Read when the view starts; a report that arrives later does not restart a running stream.
    val report by rememberUpdatedState(camera)
    // Why RTSP failed on a printer of unknown model, which then gets the JPEG stream.
    var rtspFailure by remember { mutableStateOf<BambuCamera.CameraException.Kind?>(null) }
    val video = remember { VideoView() }
    var showVideo by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current

    fun stop(why: BambuCamera.CameraException.Kind?) {
        // The last picture stays, as with the JPEG stream.
        video.picture()?.let { frame = it }
        failure = why
        live = false
    }

    // Leaving the tab (or the card) leaves composition and cancels the stream.
    LaunchedEffect(live, connection.url, connection.apiKey, rtspFailure) {
        showVideo = false
        if (!live) return@LaunchedEffect
        failure = null
        val host = connection.url.substringAfter("://").substringBefore('/').substringBefore(':')
        val transport = if (rtspFailure != null) CameraTransport.Jpeg else CameraTransport.choose(report, connection.serial)
        if (transport == CameraTransport.Off) {
            stop(BambuCamera.CameraException.Kind.LIVEVIEW_OFF)
            return@LaunchedEffect
        }
        if (transport is CameraTransport.Rtsp) {
            video.size = null
            showVideo = true
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    // The surface can go and come back while the card stays.
                    snapshotFlow { video.surface }.collectLatest { texture ->
                        if (texture == null) return@collectLatest
                        video.drawOn(texture) { surface -> RtspCamera.show(host, connection.apiKey, transport, surface) { w, h -> video.size = w to h } }
                    }
                } catch (e: BambuCamera.CameraException) {
                    val closed = e.kind == BambuCamera.CameraException.Kind.LIVEVIEW_OFF || e.kind == BambuCamera.CameraException.Kind.UNREACHABLE
                    if (transport.guessed && closed) rtspFailure = e.kind else stop(e.kind)
                }
            }
            return@LaunchedEffect
        }
        // Not in the background, as the other streams.
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            BambuCamera.frames(host, connection.apiKey)
                .catch { e ->
                    val kind = (e as? BambuCamera.CameraException)?.kind ?: BambuCamera.CameraException.Kind.BROKEN
                    failure = if (kind == BambuCamera.CameraException.Kind.UNREACHABLE) rtspFailure ?: kind else kind
                    live = false
                }
                .collect { frame = it }
        }
    }

    val message = failure?.let {
        when (it) {
            BambuCamera.CameraException.Kind.UNREACHABLE -> R.string.camera_unreachable
            BambuCamera.CameraException.Kind.REJECTED -> R.string.camera_rejected
            BambuCamera.CameraException.Kind.LIVEVIEW_OFF -> R.string.camera_liveview_off
            BambuCamera.CameraException.Kind.BROKEN -> R.string.camera_broken
        }
    }
    CameraPanel(live, frame, message, Modifier, video.takeIf { live && showVideo }) {
        if (live) stop(null)
        else {
            rtspFailure = null
            live = true
        }
    }
}

/** The view an RTSP stream is decoded onto. Main thread only. */
private class VideoView {
    var surface by mutableStateOf<SurfaceTexture?>(null)
    private var drawnOn: SurfaceTexture? = null

    /**
     * Runs [decode] on [texture], which Android takes back with the view: it has to outlast the decoder, or its last picture
     * fails and the card says that the camera is broken.
     */
    suspend fun drawOn(texture: SurfaceTexture, decode: suspend (Surface) -> Unit) {
        val target = Surface(texture)
        drawnOn = texture
        try {
            decode(target)
        } finally {
            target.release()
            drawnOn = null
            if (surface !== texture) texture.release()
        }
    }

    /** The stream's picture size, from its first picture on. */
    var size by mutableStateOf<Pair<Int, Int>?>(null)
    private var view: TextureView? = null

    /** The picture on screen in the stream's own size, or null before the first one. */
    fun picture(): Bitmap? {
        val (w, h) = size ?: return null
        return view?.takeIf { it.isAvailable }?.getBitmap(w, h)
    }

    @Composable
    fun Content(modifier: Modifier) {
        val (w, h) = size ?: (16 to 9)
        AndroidView(
            factory = { context ->
                TextureView(context).also {
                    view = it
                    it.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) { surface = texture }
                        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {}
                        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {}
                        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                            if (surface === texture) surface = null
                            // False: not released by the view, but by [drawOn] once the decoder has stopped.
                            return drawnOn !== texture
                        }
                    }
                }
            },
            modifier = modifier.fillMaxWidth().aspectRatio(w.toFloat() / h),
            onRelease = { if (view === it) view = null },
        )
    }
}

@Composable
private fun CameraPanel(
    live: Boolean, frame: Bitmap?, failure: Int?, pictureModifier: Modifier, video: VideoView? = null, onToggle: () -> Unit,
) {
    val context = LocalContext.current
    PanelCard(stringResource(R.string.device_camera)) {
        if (video != null) video.Content(pictureModifier)
        else frame?.let { bmp ->
            Image(bmp.asImageBitmap(), null, pictureModifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height), contentScale = ContentScale.Fit)
        }
        failure?.let {
            Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (frame == null && failure == null && video == null) Text(stringResource(R.string.camera_hint), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onToggle) { Text(stringResource(if (live) R.string.camera_stop else R.string.camera_start)) }
            val hasPicture = if (video != null) video.size != null else frame != null
            if (hasPicture) {
                OutlinedButton(onClick = {
                    val ok = runCatching { saveSnapshot(context, (if (video != null) video.picture() else frame) ?: error("no picture")) }.isSuccess
                    Toast.makeText(context, if (ok) R.string.camera_saved else R.string.camera_save_failed, Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.camera_snapshot)) }
            }
        }
    }
}

private fun saveSnapshot(context: android.content.Context, bmp: Bitmap) {
    val name = "printer-" + java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT).format(java.util.Date()) + ".jpg"
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Download")
    }
    val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("insert failed")
    context.contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
}
