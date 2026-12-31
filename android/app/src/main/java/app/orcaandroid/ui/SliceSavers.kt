package app.orcaandroid.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf

/** Opens the system's file dialog for the shown slice result, with a suggested file name. */
class SliceSavers(val gcode: (String) -> Unit, val archive: (String) -> Unit)

/** Set for the whole app by AppScaffold. */
val LocalSliceSavers = staticCompositionLocalOf<SliceSavers> { error("SliceSavers not provided") }

/**
 * Must stay composed while the file dialog is open. The Save buttons do not: they go with the slice result, for example when it is
 * sliced again meanwhile. The dialog's answer would then reach nobody and its empty file would stay.
 */
@Composable
internal fun rememberSliceSavers(files: FileController): SliceSavers {
    // What the dialog was opened for. Saved like the dialog's answer, which can come to a new process.
    val plate = rememberSaveable { mutableIntStateOf(0) }
    val gcode = rememberLauncherForActivityResult(CreateNamedDocument()) { uri -> uri?.let { files.saveGcode(it, plate.intValue) } }
    val archive = rememberLauncherForActivityResult(CreateNamedDocument()) { uri -> uri?.let { files.saveGcode3mf(it, plate.intValue) } }
    return remember(gcode, archive) {
        SliceSavers({ plate.intValue = files.shownPlate; gcode.launch(it) }, { plate.intValue = files.shownPlate; archive.launch(it) })
    }
}
