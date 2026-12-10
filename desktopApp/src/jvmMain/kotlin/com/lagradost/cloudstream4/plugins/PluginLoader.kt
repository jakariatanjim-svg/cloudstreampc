package com.lagradost.cloudstream4.plugins

import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream4.AppPaths
import com.lagradost.cloudstream4.plugins.dex.DalvikTranslator
import java.io.File
import java.lang.reflect.Modifier
import java.net.URLClassLoader
import java.security.MessageDigest
import java.util.jar.JarFile

/** Where extension files live inside the portable data folder. */
internal object PluginFiles {
    val root: File get() = File(AppPaths.dataDir, "extensions")
    val stateFile: File get() = File(root, "state.json")

    /** The jar an Android extension was converted into, kept so it is only converted once. */
    val cache: File get() = File(root, "cache")

    fun folderFor(repositoryUrl: String): File = File(root, "repo-${shortHash(repositoryUrl)}")

    fun fileFor(repositoryUrl: String, internalName: String): File {
        val safeName = internalName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "plugin" }
        return File(folderFor(repositoryUrl), "$safeName.jar")
    }

    fun translatedFor(file: File): File =
        File(cache, "${file.nameWithoutExtension}-${file.length()}-jvm.jar")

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
 * Loads a plugin the same way the Android app loads its dex file: find the class that
 * extends [BasePlugin], create it and let it register its providers.
 *
 * Two kinds of file arrive here. A repository can publish a jar, which is loaded as it
 * is. The older `.cs3` file carries Dalvik bytecode instead, and is translated into a
 * jar first (see [DalvikTranslator]). Either way the entry class is found by the
 * [CloudstreamPlugin] annotation, falling back to the first concrete plugin class,
 * because a jar carries no manifest of its own.
 */
internal object PluginLoader {
    fun load(file: File): LoadedPlugin {
        if (!file.isFile) throw IllegalStateException("${file.name} is missing")

        val manifest = readManifest(file)
        val jar = if (hasClasses(file)) file else translate(file)
        val classes = classNames(jar)
        if (classes.isEmpty()) throw IllegalStateException("${file.name} carries no classes")

        val loader = URLClassLoader(arrayOf(jar.toURI().toURL()), BasePlugin::class.java.classLoader)
        try {
            val named = manifest?.pluginClassName
                ?.takeIf { wanted -> classes.any { it == entryName(wanted) } }
            val className = named ?: findPluginClass(classes, loader)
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

    /** True when the file already holds JVM classes, which is the case for a published jar. */
    private fun hasClasses(file: File): Boolean = classNames(file).isNotEmpty()

    /**
     * Converts an Android extension once and keeps the jar beside the data folder, keyed
     * by the source length so a new download always produces a new conversion.
     */
    private fun translate(file: File): File {
        val target = PluginFiles.translatedFor(file)
        if (target.isFile && target.length() > 0L && target.lastModified() >= file.lastModified()) {
            return target
        }

        return try {
            val result = DalvikTranslator.translate(file, target)
            if (result.failedMethods.isNotEmpty()) {
                println(
                    "[extensions] ${file.name}: ${result.failedMethods.size} method(s) could not be " +
                        "translated, first is ${result.failedMethods.first()}"
                )
            }
            target
        } catch (t: Throwable) {
            runCatching { target.delete() }
            throw IllegalStateException(
                "Could not convert the Android build of ${file.name}: ${t.message ?: t::class.simpleName}",
                t
            )
        }
    }

    private fun readManifest(file: File): PluginManifest? = runCatching {
        JarFile(file).use { jar ->
            jar.getEntry("manifest.json")?.let { entry ->
                jar.getInputStream(entry).bufferedReader().use { reader ->
                    desktopJson.decodeFromString(PluginManifest.serializer(), reader.readText())
                }
            }
        }
    }.getOrNull()

    /** Every class entry of the archive, as JVM names. */
    private fun classNames(file: File): List<String> = runCatching {
        JarFile(file).use { jar ->
            jar.entries().asSequence()
                .map { it.name }
                .filter { it.endsWith(".class") && !it.startsWith("META-INF/") }
                .map { entryName(it) }
                .toList()
        }
    }.getOrDefault(emptyList())

    private fun entryName(entry: String): String = entry.removeSuffix(".class").replace('/', '.')

    /** The class annotated as a plugin, or the first concrete [BasePlugin] in the archive. */
    private fun findPluginClass(classes: List<String>, loader: ClassLoader): String? {
        var fallback: String? = null
        for (name in classes) {
            val type = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: continue
            if (!BasePlugin::class.java.isAssignableFrom(type)) continue
            if (Modifier.isAbstract(type.modifiers) || type.isInterface) continue
            if (type.isAnnotationPresent(CloudstreamPlugin::class.java)) return name
            if (fallback == null) fallback = name
        }
        return fallback
    }
}
