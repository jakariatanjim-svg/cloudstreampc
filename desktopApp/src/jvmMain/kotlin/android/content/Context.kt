package android.content

/**
 * The part of the Android context extension code reaches for: its settings files and
 * the package name it reports to a site. There is no activity, no resources and no
 * system service behind it, so those stay empty.
 */
open class Context {
    private val files = mutableMapOf<String, SharedPreferences>()

    open fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
        synchronized(files) { files.getOrPut(name ?: "default") { DesktopPreferences(name ?: "default") } }

    open fun getPackageName(): String = "com.lagradost.cloudstream3"

    open fun getApplicationContext(): Context = this

    open fun getString(resId: Int): String = ""

    open fun getSystemService(name: String?): Any? = null

    open fun getFilesDir(): java.io.File? = null

    open fun getCacheDir(): java.io.File? = null

    companion object {
        const val MODE_PRIVATE: Int = 0
        const val MODE_WORLD_READABLE: Int = 1
        const val MODE_WORLD_WRITEABLE: Int = 2
        const val MODE_MULTI_PROCESS: Int = 4
        const val MODE_APPEND: Int = 32768
    }
}
