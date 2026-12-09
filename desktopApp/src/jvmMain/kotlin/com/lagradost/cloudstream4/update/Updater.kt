package com.lagradost.cloudstream4.update

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream4.AppPaths
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Checks the project's releases on GitHub. The installer already updates in place with
 * the same AppId, so this only has to fetch the new setup and hand over to it.
 */
object Updater {
    private const val REPO = "jakariatanjim-svg/cloudstreampc"
    private const val SETUP_SUFFIX = "-portable-setup.exe"

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object Latest : State
        data class Available(val version: String, val page: String, val asset: String) : State
        data class Failed(val reason: String) : State
        data class Downloading(val version: String) : State
        data class Ready(val version: String, val file: File) : State
    }

    var state by mutableStateOf<State>(State.Idle)
        private set

    suspend fun check(current: String) {
        state = State.Checking

        val found = withContext(Dispatchers.IO) { runCatching { latest() } }
        state = found.fold(
            onSuccess = { release ->
                when {
                    release == null -> State.Failed("No release has been published yet.")
                    newer(release.version, current) -> State.Available(release.version, release.page, release.asset)
                    else -> State.Latest
                }
            },
            onFailure = { State.Failed(it.message ?: it::class.simpleName.orEmpty()) }
        )
    }

    suspend fun download(available: State.Available) {
        state = State.Downloading(available.version)

        val result = withContext(Dispatchers.IO) {
            runCatching {
                val folder = File(AppPaths.dataDir, "update").apply { mkdirs() }
                val target = File(folder, "cloudstreampc-${available.version}-setup.exe")

                val connection = (URI.create(available.asset).toURL().openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    setRequestProperty("User-Agent", "cloudstreampc")
                    setRequestProperty("Accept", "application/octet-stream")
                }

                try {
                    if (connection.responseCode !in 200..299) error("GitHub answered ${connection.responseCode}.")
                    connection.inputStream.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                } finally {
                    connection.disconnect()
                }

                target
            }
        }

        state = result.fold(
            onSuccess = { State.Ready(available.version, it) },
            onFailure = { State.Failed(it.message ?: it::class.simpleName.orEmpty()) }
        )
    }

    /**
     * Starts the downloaded setup in its silent mode and leaves, so the installer can
     * replace the files it needs. The data folder is untouched by the installer.
     */
    fun install(file: File) {
        runCatching {
            ProcessBuilder(file.absolutePath, "/SILENT", "/CLOSEAPPLICATIONS", "/NORESTART").start()
        }
        kotlin.system.exitProcess(0)
    }

    private fun latest(): Release? {
        val connection = (URI.create("https://api.github.com/repos/$REPO/releases/latest")
            .toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "cloudstreampc")
        }

        try {
            if (connection.responseCode != 200) return null

            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val root = Json.parseToJsonElement(body).jsonObject

            val version = root["tag_name"]?.jsonPrimitive?.contentOrNull?.removePrefix("v") ?: return null
            val page = root["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val asset = root["assets"]?.jsonArray
                ?.mapNotNull { it.jsonObject }
                ?.firstOrNull { it["name"]?.jsonPrimitive?.contentOrNull?.endsWith(SETUP_SUFFIX) == true }
                ?.get("browser_download_url")?.jsonPrimitive?.contentOrNull
                ?: return null

            return Release(version, page, asset)
        } finally {
            connection.disconnect()
        }
    }

    private data class Release(val version: String, val page: String, val asset: String)

    /** "1.10" is newer than "1.9", which comparing the strings alone would get wrong. */
    internal fun newer(candidate: String, current: String): Boolean {
        val left = numbers(candidate)
        val right = numbers(current)

        for (index in 0 until maxOf(left.size, right.size)) {
            val a = left.getOrElse(index) { 0 }
            val b = right.getOrElse(index) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun numbers(version: String): List<Int> = version
        .removePrefix("v")
        .split('.', '-')
        .map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
}
