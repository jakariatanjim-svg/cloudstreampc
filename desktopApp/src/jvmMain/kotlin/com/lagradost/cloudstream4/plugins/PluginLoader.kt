package com.lagradost.cloudstream4.plugins

import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream4.AppPaths
import java.io.File
import java.net.URLClassLoader
import java.security.MessageDigest

/** Where extension files live inside the portable data folder. */
internal object PluginFiles {
    val root: File get() = File(AppPaths.dataDir, "extensions")
    val stateFile: File get() = File(root, "state.json")

    fun folderFor(repositoryUrl: String): File = File(root, "repo-${shortHash(repositoryUrl)}")

    fun fileFor(repositoryUrl: String, internalName: String): File {
        val safeName = internalName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "plugin" }
        return File(folderFor(repositoryUrl), "$safeName.jar")
    }

    fun shortHash(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(12)
}

internal class LoadedPlugin(
    val file: File,
    val loader: URLClassLoader,
    val instance: BasePlugin,
)

/**
 * Loads a plugin jar the same way the Android app loads its dex file: read the
 * manifest from inside the archive, instantiate the entry class and let it
 * register its providers.
 */
internal object PluginLoader {
    fun load(file: File): LoadedPlugin {
        if (!file.isFile) throw IllegalStateException("${file.name} is missing")

        val loader = URLClassLoader(arrayOf(file.toURI().toURL()), BasePlugin::class.java.classLoader)
        val manifestText = loader.getResourceAsStream("manifest.json")
            ?.bufferedReader()
            ?.use { it.readText() }
            ?: run {
                loader.close()
                throw IllegalStateException("${file.name} has no manifest.json")
            }

        val manifest = desktopJson.decodeFromString(PluginManifest.serializer(), manifestText)
        val className = manifest.pluginClassName
            ?: run {
                loader.close()
                throw IllegalStateException("${file.name} has no plugin class")
            }

        val instance = loader.loadClass(className).getDeclaredConstructor().newInstance() as? BasePlugin
            ?: run {
                loader.close()
                throw IllegalStateException("$className does not extend BasePlugin")
            }

        instance.filename = file.absolutePath
        instance.load()
        return LoadedPlugin(file, loader, instance)
    }
}
