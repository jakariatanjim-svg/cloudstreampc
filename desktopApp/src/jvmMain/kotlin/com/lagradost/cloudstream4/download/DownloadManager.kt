package com.lagradost.cloudstream4.download

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lagradost.cloudstream4.AppPaths
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** What a provider hands over when the user asks to keep a stream. */
data class DownloadRequest(
    val provider: String,
    val titleUrl: String,
    val title: String,
    val posterUrl: String?,
    val episodeLabel: String,
    val url: String,
    val referer: String = "",
    val headers: Map<String, String> = emptyMap(),
    val quality: Int = 0,
)

enum class DownloadState { Queued, Running, Done, Failed, Canceled }

@Serializable
data class DownloadItem(
    val id: String,
    val provider: String = "",
    val titleUrl: String = "",
    val title: String,
    val posterUrl: String? = null,
    val episodeLabel: String = "",
    val url: String,
    val referer: String = "",
    val headers: Map<String, String> = emptyMap(),
    val file: String,
    val state: String = DownloadState.Queued.name,
    val bytes: Long = 0,
    val total: Long = 0,
    val error: String? = null,
    val createdAt: Long = 0,
) {
    val status: DownloadState
        get() = runCatching { DownloadState.valueOf(state) }.getOrDefault(DownloadState.Queued)

    val path: File
        get() = File(AppPaths.downloadsDir, file)

    val fraction: Float
        get() = if (total <= 0) 0f else (bytes.toDouble() / total).toFloat().coerceIn(0f, 1f)
}

@Serializable
private data class DownloadFile(val items: List<DownloadItem> = emptyList())

/**
 * Downloads run one at a time in the background: a stream is fetched to a temporary
 * file, then moved into place, so a half written episode never looks finished.
 */
object DownloadManager {
    private const val INDEX = "downloads.json"

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private var started = false

    var items by mutableStateOf<List<DownloadItem>>(emptyList())
        private set

    init {
        items = runCatching {
            val file = File(AppPaths.dataDir, INDEX)
            if (file.isFile) json.decodeFromString<DownloadFile>(file.readText()).items else emptyList()
        }.getOrDefault(emptyList())

        // Anything left mid-flight by a previous run goes back to the queue.
        items = items.map {
            if (it.status == DownloadState.Running) it.copy(state = DownloadState.Queued.name) else it
        }
    }

    fun start(request: DownloadRequest) {
        val name = fileName(request)
        val item = DownloadItem(
            id = UUID.randomUUID().toString(),
            provider = request.provider,
            titleUrl = request.titleUrl,
            title = request.title,
            posterUrl = request.posterUrl,
            episodeLabel = request.episodeLabel,
            url = request.url,
            referer = request.referer,
            headers = request.headers,
            file = name,
            createdAt = System.currentTimeMillis(),
        )

        update { list -> list.filterNot { it.file == name } + item }
        pump()
    }

    fun retry(id: String) {
        update { list -> list.map { if (it.id == id) it.copy(state = DownloadState.Queued.name, error = null) else it } }
        pump()
    }

    fun cancel(id: String) {
        update { list ->
            list.map {
                when {
                    it.id != id -> it
                    it.status == DownloadState.Done -> it
                    else -> it.copy(state = DownloadState.Canceled.name)
                }
            }
        }
    }

    fun remove(id: String) {
        val item = items.firstOrNull { it.id == id } ?: return
        runCatching { item.path.delete() }
        update { list -> list.filterNot { it.id == id } }
    }

    private fun pump() {
        synchronized(lock) {
            if (started) return
            started = true
        }

        worker.launch {
            while (true) {
                val next = items.firstOrNull { it.status == DownloadState.Queued }
                if (next == null) {
                    synchronized(lock) { started = false }
                    // A request may have arrived between the check and the flag.
                    if (items.any { it.status == DownloadState.Queued }) pump()
                    return@launch
                }
                fetch(next)
            }
        }
    }

    private fun fetch(item: DownloadItem) {
        update { list -> list.map { if (it.id == item.id) it.copy(state = DownloadState.Running.name) else it } }

        val target = item.path
        val partial = File(target.parentFile, "${target.name}.part")

        val result = runCatching {
            AppPaths.downloadsDir.mkdirs()
            val connection = (URI.create(item.url).toURL().openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                if (item.referer.isNotBlank()) setRequestProperty("Referer", item.referer)
                item.headers.forEach { (key, value) -> setRequestProperty(key, value) }
            }

            try {
                if (connection.responseCode !in 200..299) {
                    error("The server answered ${connection.responseCode}.")
                }

                val total = connection.contentLengthLong
                update { list -> list.map { if (it.id == item.id) it.copy(total = total) else it } }

                connection.inputStream.use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var written = 0L
                        var lastTick = 0L

                        while (true) {
                            if (currentState(item.id) == DownloadState.Canceled) {
                                error("Canceled.")
                            }

                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            written += read

                            val now = System.currentTimeMillis()
                            if (now - lastTick > 400) {
                                lastTick = now
                                progress(item.id, written, total)
                            }
                        }
                        progress(item.id, written, total)
                    }
                }
            } finally {
                connection.disconnect()
            }

            if (!partial.renameTo(target)) {
                partial.copyTo(target, overwrite = true)
                partial.delete()
            }
            target
        }

        result.fold(
            onSuccess = {
                update { list ->
                    list.map {
                        if (it.id == item.id) {
                            val size = it.path.length()
                            it.copy(state = DownloadState.Done.name, bytes = size, total = size, error = null)
                        } else it
                    }
                }
            },
            onFailure = { throwable ->
                runCatching { partial.delete() }
                val canceled = currentState(item.id) == DownloadState.Canceled
                update { list ->
                    list.map {
                        if (it.id == item.id) {
                            it.copy(
                                state = if (canceled) DownloadState.Canceled.name else DownloadState.Failed.name,
                                error = if (canceled) null else throwable.message ?: throwable::class.simpleName
                            )
                        } else it
                    }
                }
            }
        )
    }

    private fun currentState(id: String): DownloadState =
        items.firstOrNull { it.id == id }?.status ?: DownloadState.Canceled

    /** Ticks are frequent, so the index is left alone until the state actually changes. */
    private fun progress(id: String, bytes: Long, total: Long) {
        items = items.map {
            if (it.id == id) it.copy(bytes = bytes, total = if (total > 0) total else it.total) else it
        }
    }

    private fun update(change: (List<DownloadItem>) -> List<DownloadItem>) {
        val next = change(items)
        items = next
        save(next)
    }

    private fun save(list: List<DownloadItem>) {
        runCatching {
            AppPaths.dataDir.mkdirs()
            val target = File(AppPaths.dataDir, INDEX)
            val temp = File(target.parentFile, "$INDEX.tmp")
            temp.writeText(json.encodeToString(DownloadFile(list)))
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }
    }

    private fun fileName(request: DownloadRequest): String {
        val label = listOf(request.title, request.episodeLabel)
            .filter { it.isNotBlank() }
            .joinToString(" - ")
            .replace(Regex("[\\\\/:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(90)
            .ifBlank { "download" }

        val quality = request.quality.takeIf { it > 0 }?.let { " ${it}p" }.orEmpty()
        val extension = extensionOf(request.url)
        return "$label$quality.$extension"
    }

    private fun extensionOf(url: String): String {
        val path = url.substringBefore('?').substringBefore('#')
        val name = path.substringAfterLast('/')
        val extension = name.substringAfterLast('.', "")
        return extension.takeIf { it.length in 2..4 && it.all(Char::isLetterOrDigit) } ?: "mp4"
    }
}
