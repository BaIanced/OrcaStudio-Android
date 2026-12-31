package app.orcaandroid.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.orcaandroid.R
import app.orcaandroid.core.ViewDefaults
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The light after an arrow key on the ball: left / right turn it, up / down raise and lower it. Null where the key does nothing, at the
 * highest and the lowest light too, so a D-pad goes on from there.
 */
internal fun lightStep(key: Key, azimuth: Float, elevation: Float): Pair<Float, Float>? {
    val range = ViewDefaults.LIGHT_ELEVATIONS
    fun turned(by: Float) = (azimuth + by).let { if (it > 180f) it - 360f else if (it <= -180f) it + 360f else it }
    return when (key) {
        Key.DirectionLeft -> turned(15f) to elevation
        Key.DirectionRight -> turned(-15f) to elevation
        Key.DirectionUp -> (elevation + 5f).coerceIn(range).takeIf { it != elevation }?.let { azimuth to it }
        Key.DirectionDown -> (elevation - 5f).coerceIn(range).takeIf { it != elevation }?.let { azimuth to it }
        else -> null
    }
}

/**
 * Light direction on a lit ball seen from above the bed (right = +X, up = +Y): the dot is where the key light stands,
 * the rim is the lowest elevation and the centre straight overhead. Drag anywhere on the ball; the scene follows live.
 */
@Composable
fun LightPanel(azimuth: Float, elevation: Float, onLight: (Float, Float) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val loEl = ViewDefaults.LIGHT_ELEVATIONS.start
    val hiEl = ViewDefaults.LIGHT_ELEVATIONS.endInclusive
    val onLightState = androidx.compose.runtime.rememberUpdatedState(onLight)
    Surface(modifier, shape = RoundedCornerShape(12.dp), tonalElevation = 6.dp, shadowElevation = 4.dp) {
        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.light_direction), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp))
                IconButton(onClick = { onLight(ViewDefaults.LIGHT_AZIMUTH, ViewDefaults.LIGHT_ELEVATION) }) { Icon(Icons.Default.Restore, stringResource(R.string.reset)) }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, stringResource(R.string.close)) }
            }
            val dot = MaterialTheme.colorScheme.primary
            val name = stringResource(R.string.light_direction)
            var focused by remember { mutableStateOf(false) }
            Canvas(Modifier.size(140.dp).onFocusChanged { focused = it.isFocused }
                .then(if (focused) Modifier.border(2.dp, dot, CircleShape) else Modifier)
                .onKeyEvent { e ->
                    val next = if (e.type == KeyEventType.KeyDown) lightStep(e.key, azimuth, elevation) else null
                    if (next != null) onLight(next.first, next.second)
                    next != null
                }.focusable().semantics {
                    contentDescription = name
                    stateDescription = "${azimuth.roundToInt()}°, ${elevation.roundToInt()}°"
                }.pointerInput(Unit) {
                // Keyed on Unit: a light change mid-drag must not restart the gesture; the latest callback is read per event.
                fun set(p: Offset) {
                    val r = size.width / 2f
                    val dx = p.x - r
                    val dy = r - p.y
                    val t = (hypot(dx, dy) / r).coerceAtMost(1f)
                    val az = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
                    onLightState.value(az, hiEl - t * (hiEl - loEl))
                }
                detectDragGestures(onDragStart = { set(it) }) { change, _ -> change.consume(); set(change.position) }
            }) {
                val r = size.width / 2f
                drawCircle(Brush.radialGradient(listOf(Color(0xFFEEEEEE), Color(0xFF444444)), center = center, radius = r))
                // Ring marks the lowest allowed elevation, where the light skims the bed.
                drawCircle(Color.White.copy(alpha = 0.5f), radius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
                val t = (hiEl - elevation) / (hiEl - loEl)
                val a = Math.toRadians(azimuth.toDouble())
                val p = Offset(center.x + (cos(a) * t * r).toFloat(), center.y - (sin(a) * t * r).toFloat())
                drawCircle(Color.White, radius = 11f, center = p)
                drawCircle(dot, radius = 8f, center = p)
            }
        }
    }
}
