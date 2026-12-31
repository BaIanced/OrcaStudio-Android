package app.orcaandroid.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingPathTest {
    private fun hint(pages: String) = "If you still want to print, you can enable the option in Preferences / $pages / Remove mixed temperature restriction."

    @Test fun theDesktopsPreferencesPathIsFound() {
        // Print.cpp at the current pin, and as it was before.
        for (pages in listOf("Behaviour / Prepare", "Control / Slicing"))
            assertEquals("Selected nozzle temperatures are incompatible. Damage may occur." to "",
                aroundMixedTempsHint("Selected nozzle temperatures are incompatible. Damage may occur. " + hint(pages)))
        assertEquals("A." to "B.", aroundMixedTempsHint("A. ${hint("Behaviour / Prepare")} B."))
    }

    @Test fun otherMessagesHaveNone() = assertNull(aroundMixedTempsHint("Invalid recommended nozzle temperature range."))
}
