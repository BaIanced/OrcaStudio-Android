package app.orcaandroid.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.Composable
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
    val gcode = rememberLauncherForActivityResult(CreateNamedDocument()) { it?.let(files::saveGcode) }
    val archive = rememberLauncherForActivityResult(CreateNamedDocument()) { it?.let(files::saveGcode3mf) }
    return androidx.compose.runtime.remember(gcode, archive) { SliceSavers(gcode::launch, archive::launch) }
}
