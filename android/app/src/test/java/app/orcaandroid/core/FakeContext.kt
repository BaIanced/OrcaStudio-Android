package app.orcaandroid.core

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import java.io.File

/** An app's private folders under [root] and its preferences in memory: enough for the classes that only store things. */
internal class FakeContext(private val root: File) : ContextWrapper(null) {
    private val prefs = mutableMapOf<String, Prefs>()

    override fun getApplicationContext(): Context = this
    override fun getFilesDir() = File(root, "files").apply { mkdirs() }
    override fun getNoBackupFilesDir() = File(root, "no_backup").apply { mkdirs() }
    override fun getCacheDir() = File(root, "cache").apply { mkdirs() }
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = prefs.getOrPut(name) { Prefs() }

    private class Prefs : SharedPreferences {
        private val data = mutableMapOf<String, Any>()
        private inline fun <reified T> value(key: String, default: T): T = if (key in data) data[key] as T else default
        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String, defValue: String?) = value(key, defValue)
        override fun getStringSet(key: String, defValues: MutableSet<String>?) = value(key, defValues)
        override fun getInt(key: String, defValue: Int) = value(key, defValue)
        override fun getLong(key: String, defValue: Long) = value(key, defValue)
        override fun getFloat(key: String, defValue: Float) = value(key, defValue)
        override fun getBoolean(key: String, defValue: Boolean) = value(key, defValue)
        override fun contains(key: String) = key in data
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val puts = mutableMapOf<String, Any?>()
            private var clear = false
            override fun putString(key: String, value: String?) = apply { puts[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?) = apply { puts[key] = values }
            override fun putInt(key: String, value: Int) = apply { puts[key] = value }
            override fun putLong(key: String, value: Long) = apply { puts[key] = value }
            override fun putFloat(key: String, value: Float) = apply { puts[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { puts[key] = value }
            override fun remove(key: String) = apply { puts[key] = null }
            override fun clear() = apply { clear = true }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clear) data.clear()
                for ((k, v) in puts) if (v == null) data.remove(k) else data[k] = v
            }
        }
    }
}
