package app.orcaandroid.ui.components

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import kotlinx.coroutines.flow.first

/**
 * On a TV, the text field in [field] opens the on-screen keyboard when OK is pressed (or on a mouse click), not when
 * it gets focus: that keyboard takes the D-pad, so passing a field would mean closing it with Back every time.
 * Keys of a real keyboard reach the field either way. [field] applies the modifier to the text field and calls
 * `done` on the keyboard's Done, which closes it. Phones and tablets keep Compose's behaviour.
 * (KeyboardOptions.showKeyboardOnFocus does this for state-based text fields only.)
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun KeyboardOnOk(field: @Composable (modifier: Modifier, done: () -> Unit) -> Unit) {
    val uiMode = LocalConfiguration.current.uiMode and Configuration.UI_MODE_TYPE_MASK
    if (uiMode != Configuration.UI_MODE_TYPE_TELEVISION) return field(Modifier) {}
    val keyboard = LocalSoftwareKeyboardController.current
    val inputMode = LocalInputModeManager.current
    var asked by remember { mutableStateOf(false) }
    // The field asks for its keyboard on focus; the request is held here until there is a reason to show it.
    val interceptor = remember(inputMode) {
        PlatformTextInputInterceptor { request, next ->
            snapshotFlow { asked || inputMode.inputMode == InputMode.Touch }.first { it }
            asked = true  // also after a mouse click, so that OK shows it again once it was closed with Back
            next.startInputMethod(request)
        }
    }
    val modifier = Modifier
        .onFocusChanged { if (!it.isFocused) asked = false }
        .onPreviewKeyEvent {
            if (it.key != Key.DirectionCenter) return@onPreviewKeyEvent false
            if (it.type == KeyEventType.KeyDown) {
                // Already asked for: it was closed with Back or Done.
                if (asked) keyboard?.show() else asked = true
            }
            true
        }
    InterceptPlatformTextInput(interceptor) { field(modifier) { keyboard?.hide() } }
}
