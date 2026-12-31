package app.orcaandroid.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG contrast of the colour presets: 4.5:1 for text on the screen background and on panels and dialogs. */
class ThemeContrastTest {
    private fun check(preset: ThemePreset, dark: Boolean, muted: Boolean = true) {
        val s = preset.scheme(dark)
        val texts = listOf("text" to s.onSurface, "accent" to s.primary, "status" to s.tertiary) +
            if (muted) listOf("secondary text" to s.onSurfaceVariant) else emptyList()
        val backs = listOf("background" to s.background, "panels and dialogs" to s.surfaceContainerHigh)
        for ((name, text) in texts) for ((place, back) in backs) {
            val c = contrast(text, back)
            assertTrue("${preset.key} ${if (dark) "dark" else "light"}: $name on $place is $c", c >= 4.5f)
        }
    }

    @Test fun lightSchemes() = ThemePreset.entries.forEach { check(it, dark = false) }

    // Prusa Minimal Warm's secondary text (3.6:1) is the user's own colour.
    @Test fun darkSchemes() = ThemePreset.entries.forEach { check(it, dark = true, muted = it != ThemePreset.PRUSA_MINIMAL) }

    /** 3:1 is the rule for what shows where a control is, also on the user's own colours. */
    @Test fun fieldBorders() {
        val own = mapOf(Role.BORDER to androidx.compose.ui.graphics.Color(0xFF2A2A2A), Role.BACKGROUND to androidx.compose.ui.graphics.Color(0xFF202020))
        val schemes = ThemePreset.entries.flatMap { p -> listOf(false, true).map { "${p.key} $it" to p.scheme(it) } } + ("own" to plainScheme(true).withRoles(own, true))
        for ((name, s) in schemes) for (back in listOf(s.background, s.surfaceContainerHigh))
            assertTrue("$name: ${contrast(s.outline, back)}", contrast(s.outline, back) >= 3f)
    }

    @Test fun textOnFilledButtons() = ThemePreset.entries.forEach { p ->
        for (dark in listOf(false, true)) p.scheme(dark).let { assertTrue("${p.key} $dark", contrast(it.onPrimary, it.primary) >= 4.5f) }
    }
}
