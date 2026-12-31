package app.orcaandroid.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity

/** True while an on-screen keyboard takes room from the app (not a floating one or a hardware keyboard). */
@Composable
fun keyboardOpen(): Boolean {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    // Derived: the keyboard's slide changes the inset on every frame, the answer only once.
    val open by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    return open
}
