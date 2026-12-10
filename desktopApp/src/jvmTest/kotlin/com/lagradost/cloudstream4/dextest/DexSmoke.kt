package com.lagradost.cloudstream4.dextest

import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream4.AppPaths
import com.lagradost.cloudstream4.plugins.PluginLoader
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import kotlin.system.exitProcess

/**
 * Downloads a published phone extension, converts its Dalvik code and loads it, then
 * prints the providers it registered. Run with `./gradlew :desktopApp:dexSmoke` and a
 * list of URLs, so the translator can be checked without touching a user's machine.
 *
 * Anything that fails prints its exception and makes the run fail, which is what the
 * check workflow reads.
 */
fun main(args: Array<String>) {
    AppPaths.prepare()

    val urls = args.filter { it.isNotBlank() }.ifEmpty { DEFAULTS }
    val sources = if (urls.size == 1 && urls.first().contains(',')) {
        urls.first().split(',').map { it.trim() }.filter { it.isNotBlank() }
    } else {
        urls
    }

    var failures = 0
    sources.forEach { url ->
        val name = url.substringAfterLast('/').ifBlank { "extension.cs3" }
        println("== $name")
        val file = File(AppPaths.tempDir, name)
        try {
            download(url, file)
            val plugin = PluginLoader.load(file)
            val providers = APIHolder.allProviders.toList()
            println("loaded ${plugin.instance.javaClass.name}")
            println("providers now registered: ${providers.size}")
            providers.forEach { println("   - ${it.name} (${it.mainUrl})") }
        } catch (t: Throwable) {
            failures++
            println("FAILED ${t::class.simpleName}: ${t.message}")
            t.printStackTrace()
        }
    }

    if (failures > 0) {
        println("$failures of ${sources.size} extension(s) could not be loaded.")
        exitProcess(1)
    }
    println("All ${sources.size} extension(s) loaded.")
}

/** One extension published by the project and one by a community repository. */
private val DEFAULTS = listOf(
    "https://raw.githubusercontent.com/recloudstream/extensions/builds/DailymotionProvider.cs3",
    "https://raw.githubusercontent.com/SaurabhKaperwan/CSX/builds/Bollyflix.cs3",
)

private fun download(url: String, target: File) {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    connection.connectTimeout = 30_000
    connection.readTimeout = 60_000
    connection.setRequestProperty("User-Agent", "CloudStream/1.0 (Windows)")
    try {
        val code = connection.responseCode
        if (code !in 200..299) throw IllegalStateException("$url answered $code")
        target.parentFile?.mkdirs()
        connection.inputStream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
    } finally {
        connection.disconnect()
    }
}
