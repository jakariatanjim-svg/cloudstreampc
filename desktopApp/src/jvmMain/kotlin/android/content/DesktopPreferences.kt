package android.content

import com.lagradost.cloudstream4.AppPaths
import java.io.File
import java.util.Properties

/**
 * A settings file per name, kept in the data folder. Values are written when the
 * extension commits or applies an edit, so a restart keeps whatever it saved.
 */
internal class DesktopPreferences(private val name: String) : SharedPreferences {
    private val file: File get() = File(File(AppPaths.dataDir, "prefs"), "$name.properties")
    private val values = Properties()
    private val listeners = mutableListOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    init {
        runCatching {
            if (file.isFile) file.inputStream().use { values.load(it) }
        }
    }

    @Synchronized
    private fun persist() {
        runCatching {
            file.parentFile?.mkdirs()
            file.outputStream().use { values.store(it, null) }
        }
    }

    override fun getAll(): Map<String, *> = values.entries.associate { it.key.toString() to it.value }

    override fun getString(key: String?, defValue: String?): String? =
        key?.let { values.getProperty(it) } ?: defValue

    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
        val stored = key?.let { values.getProperty(it) } ?: return defValues
        return stored.split("\n").filter { it.isNotEmpty() }.toMutableSet()
    }

    override fun getInt(key: String?, defValue: Int): Int =
        key?.let { values.getProperty(it)?.toIntOrNull() } ?: defValue

    override fun getLong(key: String?, defValue: Long): Long =
        key?.let { values.getProperty(it)?.toLongOrNull() } ?: defValue

    override fun getFloat(key: String?, defValue: Float): Float =
        key?.let { values.getProperty(it)?.toFloatOrNull() } ?: defValue

    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        key?.let { values.getProperty(it)?.toBooleanStrictOrNull() } ?: defValue

    override fun contains(key: String?): Boolean = key != null && values.containsKey(key)

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) {
        if (listener != null) listeners.add(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener?
    ) {
        if (listener != null) listeners.remove(listener)
    }

    private inner class Editor : SharedPreferences.Editor {
        private val pending = mutableMapOf<String, String?>()

        override fun putString(key: String?, value: String?): SharedPreferences.Editor = put(key, value)

        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor =
            put(key, values?.joinToString("\n"))

        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = put(key, value.toString())

        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = put(key, value.toString())

        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = put(key, value.toString())

        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = put(key, value.toString())

        private fun put(key: String?, value: String?): SharedPreferences.Editor {
            if (key != null) pending[key] = value
            return this
        }

        override fun remove(key: String?): SharedPreferences.Editor {
            if (key != null) pending[key] = null
            return this
        }

        override fun clear(): SharedPreferences.Editor {
            pending.clear()
            return this
        }

        override fun commit(): Boolean {
            apply()
            return true
        }

        override fun apply() {
            val changed = pending.keys.toList()
            pending.forEach { (key, value) -> if (value == null) values.remove(key) else values.setProperty(key, value) }
            pending.clear()
            persist()
            changed.forEach { key ->
                listeners.forEach { listener -> runCatching { listener.onSharedPreferenceChanged(this@DesktopPreferences, key) } }
            }
        }
    }
}
