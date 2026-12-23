package app.orcaandroid.core

import android.content.SharedPreferences
import app.orcaandroid.ui.FeatureLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** [migrateFeatureLevelPrefs]: a new install starts on Standard and is asked once; an existing one keeps Everything and is not asked. */
class FeatureLevelMigrationTest {
    /** A map-backed SharedPreferences that counts how often it was written. */
    internal class FakePrefs(initial: Map<String, Any> = emptyMap(), private val diskFull: Boolean = false) : SharedPreferences {
        val data = initial.toMutableMap()
        var writes = 0
        override fun getAll(): MutableMap<String, *> = data
        override fun getString(key: String, defValue: String?) = data[key] as? String ?: defValue
        override fun getStringSet(key: String, defValues: MutableSet<String>?) = defValues
        override fun getInt(key: String, defValue: Int) = data[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long) = data[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float) = data[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean) = data[key] as? Boolean ?: defValue
        override fun contains(key: String) = key in data
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            val puts = mutableMapOf<String, Any?>()
            var clear = false
            override fun putString(key: String, value: String?) = apply { puts[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?) = apply { puts[key] = values }
            override fun putInt(key: String, value: Int) = apply { puts[key] = value }
            override fun putLong(key: String, value: Long) = apply { puts[key] = value }
            override fun putFloat(key: String, value: Float) = apply { puts[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { puts[key] = value }
            override fun remove(key: String) = apply { puts[key] = null }
            override fun clear() = apply { clear = true }
            override fun commit(): Boolean { if (diskFull) return false; apply(); return true }
            override fun apply() {
                writes++
                if (clear) data.clear()
                for ((k, v) in puts) if (v == null) data.remove(k) else data[k] = v
            }
        }
    }

    @Test fun emptyPrefsAreANewInstallOnStandardAndNotYetAsked() {
        val p = FakePrefs()
        migrateFeatureLevelPrefs(p)
        assertEquals("STANDARD", p.data["feature_level"])
        assertFalse(p.contains("feature_level_asked"))
        assertEquals(FeatureLevel.STANDARD, readFeatureLevel(p))
    }

    @Test fun prefsWithAnyKeyAreAnExistingInstallOnEverythingAndAsked() {
        val p = FakePrefs(mapOf("theme" to "DARK"))
        migrateFeatureLevelPrefs(p)
        assertEquals("EVERYTHING", p.data["feature_level"])
        assertEquals(true, p.data["feature_level_asked"])
        assertEquals("DARK", p.data["theme"])
    }

    @Test fun prefsHoldingOnlyTheAiTokenAreAnExistingInstall() {
        val p = FakePrefs(mapOf("ai_token" to "x"))
        migrateFeatureLevelPrefs(p)
        assertEquals(FeatureLevel.EVERYTHING, readFeatureLevel(p))
        assertEquals(true, p.data["feature_level_asked"])
    }

    @Test fun anExistingLevelIsNotWrittenAgain() {
        val p = FakePrefs(mapOf("feature_level" to "SIMPLE", "feature_level_asked" to false))
        migrateFeatureLevelPrefs(p)
        assertEquals(0, p.writes)
        assertEquals("SIMPLE", p.data["feature_level"])
        assertEquals(false, p.data["feature_level_asked"])
    }

    @Test fun runningTwiceWritesNothingTheSecondTime() {
        val p = FakePrefs()
        migrateFeatureLevelPrefs(p)
        val writes = p.writes
        assertTrue(writes > 0)
        migrateFeatureLevelPrefs(p)
        assertEquals(writes, p.writes)
        assertEquals("STANDARD", p.data["feature_level"])
        assertNull(p.data["feature_level_asked"])
    }

    @Test fun anUnknownStoredValueReadsAsEverything() {
        assertEquals(FeatureLevel.EVERYTHING, readFeatureLevel(FakePrefs(mapOf("feature_level" to "EXPERT"))))
        assertEquals(FeatureLevel.EVERYTHING, readFeatureLevel(FakePrefs(mapOf("feature_level" to 3))))
        assertEquals(FeatureLevel.EVERYTHING, readFeatureLevel(FakePrefs()))
        assertEquals(FeatureLevel.SIMPLE, readFeatureLevel(FakePrefs(mapOf("feature_level" to "SIMPLE"))))
    }
}
