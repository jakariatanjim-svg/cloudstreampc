package com.lagradost.cloudstream4.plugins

import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream4.AppPaths
import java.io.File
import java.lang.reflect.Modifier
import java.net.URLClassLoader
import java.security.MessageDigest
import java.util.jar.JarFile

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
 * Loads a plugin jar the same way the Android app loads its dex file: find the class
 * that extends [BasePlugin], create it and let it register its providers.
 *
 * Extension repositories publish two files for every extension. The `.cs3` file is a
 * dex archive and only runs on a phone; the `.jar` file is the JVM build this window
 * uses. A jar carries no manifest, so the entry class is found by looking for the
 * [CloudstreamPlugin] annotation, falling back to the first concrete plugin class.
 */
internal object PluginLoader {
    fun load(file: File): LoadedPlugin {
        if (!file.isFile) throw IllegalStateException("${file.name} is missing")

        val classes = classNames(file)
        if (classes.isEmpty()) {
            throw IllegalStateException("${file.name} is the Android build and cannot run here.")
        }

        val loader = URLClassLoader(arrayOf(file.toURI().toURL()), BasePlugin::class.java.classLoader)
        try {
            val named = manifestClassName(loader)
            val className = named?.takeIf { wanted -> classes.any { it.removeSuffix(".class").replace('/', '.') == wanted } }
                ?: findPluginClass(classes, loader)
                ?: throw IllegalStateException("${file.name} carries no plugin class")

            val instance = loader.loadClass(className).getDeclaredConstructor().newInstance() as? BasePlugin
                ?: throw IllegalStateException("$className does not extend BasePlugin")

            instance.filename = file.absolutePath
            instance.load()
            return LoadedPlugin(file, loader, instance)
        } catch (t: Throwable) {
            runCatching { loader.close() }
            throw t
        }
    }

    /** Every class entry of the archive, without the prefix the annotation check needs. */
    private fun classNames(file: File): List<String> = runCatching {
        JarFile(file).use { jar ->
            jar.entries().asSequence()
                .map { it.name }
                .filter { it.endsWith(".class") && !it.startsWith("META-INF/") }
                .toList()
        }
    }.getOrDefault(emptyList())

    private fun manifestClassName(loader: ClassLoader): String? = runCatching {
        loader.getResourceAsStream("manifest.json")
            ?.bufferedReader()
            ?.use { it.readText() }
            ?.let { desktopJson.decodeFromString(PluginManifest.serializer(), it).pluginClassName }
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    /** The class annotated as a plugin, or the first concrete [BasePlugin] in the archive. */
    private fun findPluginClass(classes: List<String>, loader: ClassLoader): String? {
        var fallback: String? = null
        for (entry in classes) {
            val name = entry.removeSuffix(".class").replace('/', '.')
            val type = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: continue
            if (!BasePlugin::class.java.isAssignableFrom(type)) continue
            if (Modifier.isAbstract(type.modifiers) || type.isInterface) continue
            if (type.isAnnotationPresent(CloudstreamPlugin::class.java)) return name
            if (fallback == null) fallback = name
        }
        return fallback
    }
}
