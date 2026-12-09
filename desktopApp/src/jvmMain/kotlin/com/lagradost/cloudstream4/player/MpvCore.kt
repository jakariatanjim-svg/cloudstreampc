package com.lagradost.cloudstream4.player

import com.lagradost.cloudstream4.AppPaths
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.DoubleByReference
import java.io.File

/**
 * The handful of libmpv entry points the app needs. Everything else, decoding and
 * audio output included, happens inside the engine.
 */
internal interface LibMpv : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(handle: Pointer): Int
    fun mpv_set_option_string(handle: Pointer, name: String, value: String): Int
    fun mpv_command_string(handle: Pointer, command: String): Int
    fun mpv_get_property(handle: Pointer, name: String, format: Int, data: DoubleByReference): Int
    fun mpv_get_property_string(handle: Pointer, name: String): Pointer?
    fun mpv_free(data: Pointer)
    fun mpv_terminate_destroy(handle: Pointer)
}

/**
 * Finds and loads libmpv. The engine travels with the install, so nothing has to be
 * installed on the machine; the player folder in data/ is there for a manual update.
 */
object MpvCore {
    private const val LIBRARY = "libmpv-2"
    private const val DLL = "libmpv-2.dll"
    private const val FORMAT_DOUBLE = 5

    private val folders = listOf(
        File(AppPaths.installDir, "mpv"),
        File(AppPaths.dataDir, "players"),
    )

    /** Folder the engine was found in, or null when the install is missing it. */
    val folder: File? by lazy { folders.firstOrNull { File(it, DLL).isFile } }

    internal val lib: LibMpv? by lazy {
        folder?.let { dir ->
            val previous = System.getProperty("jna.library.path").orEmpty()
            val path = if (previous.isBlank()) dir.absolutePath
            else dir.absolutePath + File.pathSeparator + previous
            System.setProperty("jna.library.path", path)
        }
        runCatching { Native.load(LIBRARY, LibMpv::class.java) as LibMpv }.getOrNull()
    }

    fun getDouble(handle: Pointer, name: String): Double? {
        val library = lib ?: return null
        val value = DoubleByReference()
        val code = library.mpv_get_property(handle, name, FORMAT_DOUBLE, value)
        return if (code >= 0) value.value else null
    }

    fun getString(handle: Pointer, name: String): String? {
        val library = lib ?: return null
        val text = library.mpv_get_property_string(handle, name) ?: return null
        return try {
            text.getString(0)
        } finally {
            library.mpv_free(text)
        }
    }
}
