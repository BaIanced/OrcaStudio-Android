package app.orcaandroid.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.orcaandroid.R
import app.orcaandroid.core.Translator

/**
 * Where a setting lives in this app (More > section > label). MoreScreen takes the label from here too, so
 * messages that point at a setting always show its current name; move the setting by changing [section] only.
 */
enum class SettingPath(val section: Int, val label: Int) {
    MIXED_TEMPS(R.string.printers_and_presets, R.string.allow_mixed_temps);

    @Composable
    fun text(): String = "${stringResource(R.string.more)} > ${stringResource(section)} > ${stringResource(label)}"
}

/** OrcaSlicer's sentence that sends the user to its Preferences dialog (Print.cpp, check_multi_filament_valid); the pages it names change between versions. */
private val UPSTREAM_MIXED_TEMPS_HINT =
    Regex("If you still want to print, you can enable the option in Preferences / [^.]*Remove mixed temperature restriction\\.")

/** What [message] says before and after that sentence; null without it. */
internal fun aroundMixedTempsHint(message: String): Pair<String, String>? = UPSTREAM_MIXED_TEMPS_HINT.find(message)?.let {
    message.substring(0, it.range.first).trim() to message.substring(it.range.last + 1).trim()
}

/**
 * An engine error as shown to the user: translated, with the pointers to OrcaSlicer's desktop Preferences
 * replaced by this app's own setting location.
 */
@Composable
fun engineErrorText(message: String, translator: Translator): String {
    val (before, after) = aroundMixedTempsHint(message) ?: return translator.tr(message)
    return translator.tr(before) + " " + stringResource(R.string.mixed_temps_hint, SettingPath.MIXED_TEMPS.text()) +
        if (after.isEmpty()) "" else " " + translator.tr(after)
}
