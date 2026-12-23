package app.orcaandroid.core

import app.orcaandroid.core.FeatureLevelMigrationTest.FakePrefs
import org.junit.Assert.assertEquals
import org.junit.Test

/** [migrateSecrets]: printer connections and the AI token move to the secure file and are never lost on the way. */
class SecretsMigrationTest {
    private val old = mapOf("ai_token" to "t", "conn:Printer" to "{}", "theme" to "DARK")

    @Test fun secretsMoveAndOtherSettingsStay() {
        val prefs = FakePrefs(old)
        val secure = FakePrefs()
        migrateSecrets(prefs, secure)
        assertEquals(mapOf<String, Any>("theme" to "DARK"), prefs.data)
        assertEquals(mapOf<String, Any>("ai_token" to "t", "conn:Printer" to "{}"), secure.data)
    }

    @Test fun newerSecretIsNotOverwritten() {
        val prefs = FakePrefs(old)
        val secure = FakePrefs(mapOf("ai_token" to "new"))
        migrateSecrets(prefs, secure)
        assertEquals("new", secure.data["ai_token"])
    }

    @Test fun failedCopyKeepsTheOldSecrets() {
        val prefs = FakePrefs(old)
        migrateSecrets(prefs, FakePrefs(diskFull = true))
        assertEquals(old, prefs.data)
    }
}
