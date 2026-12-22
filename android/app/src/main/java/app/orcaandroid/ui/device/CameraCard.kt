package app.orcaandroid.ui.device

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.MediaStore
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.orcaandroid.R
import app.orcaandroid.net.BambuCamera
import app.orcaandroid.net.HostType
import app.orcaandroid.net.PrintHost
import app.orcaandroid.net.PrinterConnection
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.withContext

/** The printer's camera: Bambu's video stream, still pictures for Moonraker and PrusaLink. */
@Composable
internal fun CameraCard(connection: PrinterConnection) {
    if (connection.type == HostType.MOONRAKER || connection.type == HostType.PRUSALINK) SnapshotCameraCard(connection)
    else BambuCameraCard(connection)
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
private fun BambuCameraCard(connection: PrinterConnection) {
    var live by remember { mutableStateOf(false) }
    var frame by remember { mutableStateOf<Bitmap?>(null) }
    var failure by remember { mutableStateOf<BambuCamera.CameraException.Kind?>(null) }

    // Leaving the tab (or the card) leaves composition and cancels the stream.
    LaunchedEffect(live, connection.url, connection.apiKey) {
        if (!live) return@LaunchedEffect
        failure = null
        val host = connection.url.substringAfter("://").substringBefore('/').substringBefore(':')
        BambuCamera.frames(host, connection.apiKey)
            .catch { e ->
                failure = (e as? BambuCamera.CameraException)?.kind ?: BambuCamera.CameraException.Kind.BROKEN
                live = false
            }
            .collect { frame = it }
    }

    val message = failure?.let {
        when (it) {
            BambuCamera.CameraException.Kind.UNREACHABLE -> R.string.camera_unreachable
            BambuCamera.CameraException.Kind.REJECTED -> R.string.camera_rejected
            BambuCamera.CameraException.Kind.BROKEN -> R.string.camera_broken
        }
    }
    CameraPanel(live, frame, message, Modifier) { live = !live }
}

@Composable
private fun CameraPanel(live: Boolean, frame: Bitmap?, failure: Int?, pictureModifier: Modifier, onToggle: () -> Unit) {
    val context = LocalContext.current
    PanelCard(stringResource(R.string.device_camera)) {
        frame?.let { bmp ->
            Image(bmp.asImageBitmap(), null, pictureModifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height), contentScale = ContentScale.Fit)
        }
        failure?.let {
            Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (frame == null && failure == null) Text(stringResource(R.string.camera_hint), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onToggle) { Text(stringResource(if (live) R.string.camera_stop else R.string.camera_start)) }
            frame?.let { bmp ->
                OutlinedButton(onClick = {
                    val ok = runCatching { saveSnapshot(context, bmp) }.isSuccess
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
