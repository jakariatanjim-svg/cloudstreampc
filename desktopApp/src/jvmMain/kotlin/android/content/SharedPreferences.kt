package android.content

/**
 * The key/value store extensions use for their own settings. The interface matches the
 * Android one so compiled extension code links against it; the desktop implementation
 * lives in [DesktopPreferences] and writes a properties file in the data folder.
 */
interface SharedPreferences {
    fun getAll(): Map<String, *>

    fun getString(key: String?, defValue: String?): String?

    @Suppress("UNCHECKED_CAST")
    fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>?

    fun getInt(key: String?, defValue: Int): Int

    fun getLong(key: String?, defValue: Long): Long

    fun getFloat(key: String?, defValue: Float): Float

    fun getBoolean(key: String?, defValue: Boolean): Boolean

    fun contains(key: String?): Boolean

    fun edit(): Editor

    fun registerOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener?)

    fun unregisterOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener?)

    interface Editor {
        fun putString(key: String?, value: String?): Editor

        fun putStringSet(key: String?, values: MutableSet<String>?): Editor

        fun putInt(key: String?, value: Int): Editor

        fun putLong(key: String?, value: Long): Editor

        fun putFloat(key: String?, value: Float): Editor

        fun putBoolean(key: String?, value: Boolean): Editor

        fun remove(key: String?): Editor

        fun clear(): Editor

        fun commit(): Boolean

        fun apply()
    }

    fun interface OnSharedPreferenceChangeListener {
        fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?)
    }
}
