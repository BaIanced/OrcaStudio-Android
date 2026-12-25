package app.orcaandroid.ui

import android.content.Context
import android.view.DragEvent
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.orcaandroid.R

/** Dragged text, not files. */
private val TEXT_TYPES = setOf("text/plain", "text/html", "text/vnd.android.intent")

/**
 * Whether a drag with these clip types may carry files. Only the types are known until the drop: a file has its own type
 * (often application/octet-stream) and usually "text/uri-list", dragged text has nothing but [TEXT_TYPES].
 */
internal fun carriesFiles(mimeTypes: List<String>): Boolean = mimeTypes.any { it.lowercase() !in TEXT_TYPES }

/**
 * A see-through view over the whole window that takes file drags from other windows; touches pass through it. It takes
 * part in no other drag, so those reach the views below as before. [over]: a file drag is above it. [drop] returns
 * whether it took the files.
 */
internal fun fileDropView(context: Context, over: (Boolean) -> Unit, drop: (DragEvent) -> Boolean) = View(context).apply {
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    setOnDragListener { _, event ->
        when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> event.clipDescription?.let { d ->
                carriesFiles(List(d.mimeTypeCount) { d.getMimeType(it) })
            } == true
            DragEvent.ACTION_DRAG_ENTERED -> { over(true); true }
            DragEvent.ACTION_DRAG_EXITED, DragEvent.ACTION_DRAG_ENDED -> { over(false); true }
            DragEvent.ACTION_DROP -> { over(false); drop(event) }
            else -> true
        }
    }
}

/** Shown while files are dragged over the window. Takes no input. */
@Composable
internal fun FileDropHighlight() {
    val color = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize().background(color.copy(alpha = 0.12f)).border(3.dp, color), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer, shadowElevation = 6.dp) {
            Text(stringResource(R.string.drop_files_hint), Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                style = MaterialTheme.typography.titleMedium)
        }
    }
}
